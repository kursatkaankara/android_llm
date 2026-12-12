package io.github.kursatkaankara.localllm.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kursatkaankara.localllm.LocalLlmApp
import io.github.kursatkaankara.localllm.R
import io.github.kursatkaankara.localllm.data.AppSettings
import io.github.kursatkaankara.localllm.data.ChatMessage
import io.github.kursatkaankara.localllm.data.Conversation
import io.github.kursatkaankara.localllm.data.InvalidModelException
import io.github.kursatkaankara.localllm.data.ModelEntry
import io.github.kursatkaankara.localllm.data.NotEnoughSpaceException
import io.github.kursatkaankara.localllm.data.Role
import io.github.kursatkaankara.localllm.llm.EngineState
import io.github.kursatkaankara.localllm.llm.GenerationEvent
import io.github.kursatkaankara.localllm.llm.PromptMessage
import io.github.kursatkaankara.localllm.llm.StopReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Text of the answer that is currently being generated. */
data class Streaming(
    val text: String = "",
    /** True while the prompt is evaluated, before the first token arrives. */
    val processingPrompt: Boolean = true,
)

/** A one-off message for the snackbar. */
data class Notice(@StringRes val text: Int, val arg: String? = null)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LocalLlmApp
    private val settingsStore = app.settings
    private val modelStore = app.models
    private val chatStore = app.chats
    private val engine = app.engine

    val settings: StateFlow<AppSettings> = settingsStore.settings
    val engineState: StateFlow<EngineState> = engine.state

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    private val _current = MutableStateFlow(Conversation())
    val current: StateFlow<Conversation> = _current.asStateFlow()

    private val _streaming = MutableStateFlow<Streaming?>(null)
    val streaming: StateFlow<Streaming?> = _streaming.asStateFlow()

    private val _models = MutableStateFlow<List<ModelEntry>>(emptyList())
    val models: StateFlow<List<ModelEntry>> = _models.asStateFlow()

    private val _importProgress = MutableStateFlow<Float?>(null)
    val importProgress: StateFlow<Float?> = _importProgress.asStateFlow()

    private val _notices = Channel<Notice>(Channel.BUFFERED)
    val notices = _notices.receiveAsFlow()

    private var generationJob: Job? = null
    private var importJob: Job? = null

    val systemInfo: String get() = engine.systemInfo

    init {
        viewModelScope.launch {
            val (convs, models) = withContext(Dispatchers.IO) { chatStore.loadAll() to modelStore.list() }
            _conversations.value = convs
            _models.value = models
            // Load the last used model (or the only/bundled one) right away.
            if (engine.state.value is EngineState.Empty) {
                val pick = modelStore.find(settings.value.selectedModelId)
                    ?: models.firstOrNull { it.bundled }
                    ?: models.singleOrNull()
                if (pick != null) loadModel(pick)
            }
        }
    }

    // ---------------------------------------------------------------- chat

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _streaming.value != null) return
        val conv = _current.value
        val updated = conv.copy(
            title = conv.title.ifEmpty { trimmed.lineSequence().first().take(48) },
            messages = conv.messages + ChatMessage(Role.USER, trimmed),
            updatedAt = System.currentTimeMillis(),
        )
        setCurrent(updated)
        generate()
    }

    fun regenerate() {
        if (_streaming.value != null) return
        val conv = _current.value
        val messages = conv.messages.dropLastWhile { it.role == Role.ASSISTANT }
        if (messages.isEmpty()) return
        setCurrent(conv.copy(messages = messages))
        generate()
    }

    fun stop() {
        engine.stop()
    }

    private fun generate() {
        generationJob = viewModelScope.launch {
            if (!ensureRuntimeSettings()) return@launch
            val conv = _current.value
            val prompt = conv.messages.map {
                PromptMessage(if (it.role == Role.USER) "user" else "assistant", stripThinking(it.content))
            }
            val text = StringBuilder()
            _streaming.value = Streaming()
            var finished: GenerationEvent.Finished? = null
            try {
                engine.generate(prompt, systemPrompt(), settings.value).collect { ev ->
                    when (ev) {
                        is GenerationEvent.PromptProcessed -> _streaming.value = Streaming(text.toString(), false)
                        is GenerationEvent.Text -> {
                            text.append(ev.text)
                            _streaming.value = Streaming(text.toString(), false)
                        }
                        is GenerationEvent.Finished -> finished = ev
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _notices.trySend(Notice(R.string.error_generation, t.message))
            } finally {
                val result = finished
                val answer = text.toString().trim()
                if (answer.isNotEmpty()) {
                    val stats = result?.let {
                        app.getString(R.string.stats_format, it.generatedTokens, String.format(Locale.US, "%.1f", it.tokensPerSecond))
                    }
                    val latest = _current.value
                    if (latest.id == conv.id) {
                        setCurrent(latest.copy(
                            messages = latest.messages + ChatMessage(Role.ASSISTANT, answer, stats),
                            updatedAt = System.currentTimeMillis(),
                        ))
                    }
                }
                _streaming.value = null
                when (result?.reason) {
                    StopReason.CONTEXT_FULL -> _notices.trySend(Notice(R.string.notice_context_full))
                    StopReason.PROMPT_TOO_LONG -> _notices.trySend(Notice(R.string.notice_prompt_too_long))
                    StopReason.ERROR -> _notices.trySend(Notice(R.string.error_generation, null))
                    else -> Unit
                }
            }
        }
    }

    /** Re-creates the native context when context size / threads / mmap were changed. */
    private suspend fun ensureRuntimeSettings(): Boolean {
        val state = engine.state.value
        if (state !is EngineState.Ready) {
            _notices.trySend(Notice(R.string.notice_no_model))
            return false
        }
        if (state.runtimeKey != settings.value.runtimeKey()) {
            return engine.load(state.model, settings.value)
        }
        return true
    }

    fun newChat() {
        if (_streaming.value != null) stop()
        _current.value = Conversation()
    }

    fun openChat(id: String) {
        if (_streaming.value != null) stop()
        _conversations.value.firstOrNull { it.id == id }?.let { _current.value = it }
    }

    fun deleteChat(id: String) {
        if (_current.value.id == id) newChat()
        _conversations.value = _conversations.value.filterNot { it.id == id }
        viewModelScope.launch(Dispatchers.IO) { chatStore.delete(id) }
    }

    fun deleteAllChats() {
        newChat()
        _conversations.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) { chatStore.deleteAll() }
    }

    private fun setCurrent(c: Conversation) {
        _current.value = c
        _conversations.value = (listOf(c) + _conversations.value.filterNot { it.id == c.id })
            .sortedByDescending { it.updatedAt }
        viewModelScope.launch(Dispatchers.IO) { chatStore.save(c) }
    }

    private fun systemPrompt(): String =
        settings.value.systemPrompt.ifBlank { app.getString(R.string.default_system_prompt) }

    // ---------------------------------------------------------------- models

    fun loadModel(entry: ModelEntry) {
        if (_streaming.value != null) stop()
        settingsStore.update { it.copy(selectedModelId = entry.id) }
        viewModelScope.launch {
            generationJob?.join()
            engine.load(entry, settings.value)
        }
    }

    fun cancelLoading() = engine.cancelLoading()

    fun unloadModel() {
        if (_streaming.value != null) stop()
        viewModelScope.launch {
            generationJob?.join()
            engine.unload()
        }
    }

    fun importModel(uri: Uri) {
        if (importJob?.isActive == true) return
        importJob = viewModelScope.launch {
            _importProgress.value = 0f
            try {
                val entry = modelStore.import(uri) { p -> _importProgress.value = p }
                refreshModels()
                _notices.trySend(Notice(R.string.notice_imported, entry.displayName))
                if (engine.state.value !is EngineState.Ready) loadModel(entry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidModelException) {
                _notices.trySend(Notice(R.string.error_not_gguf))
            } catch (e: NotEnoughSpaceException) {
                _notices.trySend(Notice(R.string.error_no_space))
            } catch (t: Throwable) {
                _notices.trySend(Notice(R.string.error_import, t.message))
            } finally {
                _importProgress.value = null
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    fun deleteModel(entry: ModelEntry) {
        viewModelScope.launch {
            val state = engine.state.value
            if (state is EngineState.Ready && state.model.id == entry.id) {
                if (_streaming.value != null) stop()
                generationJob?.join()
                engine.unload()
            }
            withContext(Dispatchers.IO) { modelStore.delete(entry) }
            if (settings.value.selectedModelId == entry.id) settingsStore.update { it.copy(selectedModelId = null) }
            refreshModels()
        }
    }

    private suspend fun refreshModels() {
        _models.value = withContext(Dispatchers.IO) { modelStore.list() }
    }

    // ---------------------------------------------------------------- settings

    fun updateSettings(transform: (AppSettings) -> AppSettings) = settingsStore.update(transform)

    fun resetSettings() = settingsStore.update { AppSettings(selectedModelId = it.selectedModelId) }

    /** Called when leaving the settings screen: apply context/thread changes now. */
    fun applyRuntimeSettings() {
        val state = engine.state.value
        if (state is EngineState.Ready && state.runtimeKey != settings.value.runtimeKey() && _streaming.value == null) {
            viewModelScope.launch { engine.load(state.model, settings.value) }
        }
    }

    companion object {
        private val THINK_BLOCK = Regex("(?s)<think>.*?</think>\\s*")

        /** Reasoning models' thoughts are not fed back into the conversation. */
        fun stripThinking(text: String) = text.replace(THINK_BLOCK, "").trim()
    }
}
