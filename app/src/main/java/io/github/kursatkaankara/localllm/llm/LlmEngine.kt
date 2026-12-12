package io.github.kursatkaankara.localllm.llm

import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.kursatkaankara.localllm.data.AppSettings
import io.github.kursatkaankara.localllm.data.ModelEntry
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

data class ModelInfo(
    val description: String,
    val name: String,
    val nCtxTrain: Int,
    val sizeBytes: Long,
    val nParams: Long,
    val architecture: String,
)

enum class LoadError { LIBRARY, MODEL, CONTEXT, CANCELLED }

sealed interface EngineState {
    data object Empty : EngineState
    data class Loading(val model: ModelEntry, val progress: Float) : EngineState
    data class Ready(
        val model: ModelEntry,
        val info: ModelInfo,
        val contextSize: Int,
        val runtimeKey: Triple<Int, Int, Boolean>,
    ) : EngineState
    data class Failed(val model: ModelEntry?, val error: LoadError, val detail: String? = null) : EngineState
}

enum class StopReason { END_OF_TURN, MAX_TOKENS, CONTEXT_FULL, STOPPED, PROMPT_TOO_LONG, ERROR }

sealed interface GenerationEvent {
    data class PromptProcessed(val promptTokens: Int, val reusedTokens: Int, val millis: Long) : GenerationEvent
    data class Text(val text: String) : GenerationEvent
    data class Finished(val reason: StopReason, val generatedTokens: Int, val tokensPerSecond: Double) : GenerationEvent
}

data class PromptMessage(val role: String, val content: String)

/**
 * Owns the native model + context. Every native call runs on one dedicated
 * thread, because llama.cpp contexts are not thread-safe.
 */
class LlmEngine(private val context: Context) {
    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(null, r, "llm-engine", 16L * 1024 * 1024)
    }.asCoroutineDispatcher()

    private val lock = Any()
    @Volatile private var modelHandle = 0L
    @Volatile private var sessionHandle = 0L
    @Volatile private var stopRequested = false
    @Volatile private var cancelLoad = false
    private var backendReady = false

    private val _state = MutableStateFlow<EngineState>(EngineState.Empty)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile var systemInfo: String = ""
        private set

    private fun ensureBackend() {
        if (!backendReady) {
            LlamaNative.backendInit(context.applicationInfo.nativeLibraryDir)
            systemInfo = LlamaNative.systemInfo()
            Log.i(TAG, "Backends: $systemInfo")
            backendReady = true
        }
    }

    suspend fun load(entry: ModelEntry, settings: AppSettings): Boolean = withContext(dispatcher) {
        releaseInternal()
        cancelLoad = false
        _state.value = EngineState.Loading(entry, 0f)
        try {
            ensureBackend()
        } catch (t: Throwable) {
            Log.e(TAG, "Native library failed to load", t)
            _state.value = EngineState.Failed(entry, LoadError.LIBRARY, t.message)
            return@withContext false
        }
        try {
            val listener = LoadProgressListener { p ->
                _state.value = EngineState.Loading(entry, p)
                !cancelLoad
            }
            val model = if (entry.bundled) {
                context.assets.openFd(entry.location).use { afd ->
                    LlamaNative.loadModelFd(afd.parcelFileDescriptor.fd, afd.startOffset, settings.useMmap, listener)
                }
            } else {
                LlamaNative.loadModel(entry.location, settings.useMmap, listener)
            }
            if (model == 0L) {
                _state.value = EngineState.Failed(entry, if (cancelLoad) LoadError.CANCELLED else LoadError.MODEL)
                return@withContext false
            }
            val session = LlamaNative.createSession(model, settings.contextSize, settings.threads, BATCH_SIZE)
            if (session == 0L) {
                LlamaNative.freeModel(model)
                _state.value = EngineState.Failed(entry, LoadError.CONTEXT)
                return@withContext false
            }
            synchronized(lock) {
                modelHandle = model
                sessionHandle = session
            }
            val info = parseInfo(LlamaNative.modelInfo(model))
            _state.value = EngineState.Ready(entry, info, LlamaNative.contextSize(session), settings.runtimeKey())
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Model load failed", t)
            releaseInternal()
            _state.value = EngineState.Failed(entry, LoadError.MODEL, t.message)
            false
        }
    }

    fun cancelLoading() {
        cancelLoad = true
    }

    suspend fun unload() = withContext(dispatcher) {
        releaseInternal()
        _state.value = EngineState.Empty
    }

    /** Stops a running generation (or prompt evaluation) as soon as possible. */
    fun stop() {
        stopRequested = true
        synchronized(lock) {
            if (sessionHandle != 0L) LlamaNative.abort(sessionHandle)
        }
    }

    /**
     * Streams the assistant's answer for [messages] (oldest first, last one from the user).
     * Old messages are dropped if the conversation no longer fits into the context.
     */
    fun generate(messages: List<PromptMessage>, systemPrompt: String, settings: AppSettings): Flow<GenerationEvent> = flow {
        val model = modelHandle
        val session = sessionHandle
        if (model == 0L || session == 0L) {
            emit(GenerationEvent.Finished(StopReason.ERROR, 0, 0.0))
            return@flow
        }
        stopRequested = false
        LlamaNative.setSampling(
            session,
            settings.temperature,
            settings.topP,
            settings.topK,
            settings.minP,
            settings.repeatPenalty,
            64,
            -1,
        )

        val nCtx = LlamaNative.contextSize(session)
        val reserve = minOf(settings.maxTokens, nCtx / 4).coerceAtLeast(32)
        val prompt = buildPrompt(model, messages, systemPrompt, nCtx - reserve)
        if (prompt == null) {
            emit(GenerationEvent.Finished(StopReason.ERROR, 0, 0.0))
            return@flow
        }

        val t0 = SystemClock.elapsedRealtime()
        val n = LlamaNative.ingest(session, prompt)
        if (n <= 0) {
            emit(GenerationEvent.Finished(mapStatus(n), 0, 0.0))
            return@flow
        }
        val t1 = SystemClock.elapsedRealtime()
        emit(GenerationEvent.PromptProcessed(n, LlamaNative.promptReused(session), t1 - t0))

        var generated = 0
        var reason = StopReason.ERROR
        while (true) {
            if (stopRequested) {
                reason = StopReason.STOPPED
                break
            }
            if (generated >= settings.maxTokens) {
                reason = StopReason.MAX_TOKENS
                break
            }
            val bytes = LlamaNative.next(session)
            if (bytes == null) {
                reason = mapStatus(LlamaNative.lastStatus(session))
                break
            }
            generated++
            if (bytes.isNotEmpty()) emit(GenerationEvent.Text(String(bytes, Charsets.UTF_8)))
        }
        val seconds = (SystemClock.elapsedRealtime() - t1) / 1000.0
        emit(GenerationEvent.Finished(reason, generated, if (seconds > 0) generated / seconds else 0.0))
    }.flowOn(dispatcher)

    private fun buildPrompt(model: Long, messages: List<PromptMessage>, systemPrompt: String, budget: Int): ByteArray? {
        var history = messages
        while (true) {
            val all = buildList {
                if (systemPrompt.isNotBlank()) add(PromptMessage("system", systemPrompt))
                addAll(history)
            }
            val bytes = LlamaNative.formatChat(
                model,
                all.map { it.role }.toTypedArray(),
                all.map { it.content.toByteArray(Charsets.UTF_8) }.toTypedArray(),
                true,
            ) ?: return null
            if (history.size <= 1 || LlamaNative.countTokens(model, bytes) <= budget) return bytes
            // Forget the oldest exchange; the conversation must start with a user turn.
            history = history.drop(1).dropWhile { it.role != "user" }.ifEmpty { listOf(messages.last()) }
        }
    }

    private fun releaseInternal() {
        val (model, session) = synchronized(lock) {
            val handles = modelHandle to sessionHandle
            modelHandle = 0L
            sessionHandle = 0L
            handles
        }
        if (session != 0L) LlamaNative.freeSession(session)
        if (model != 0L) LlamaNative.freeModel(model)
    }

    private fun parseInfo(raw: Array<ByteArray>): ModelInfo {
        val s = raw.map { String(it, Charsets.UTF_8) }
        return ModelInfo(
            description = s.getOrElse(0) { "" },
            name = s.getOrElse(1) { "" },
            nCtxTrain = s.getOrNull(2)?.toIntOrNull() ?: 0,
            sizeBytes = s.getOrNull(3)?.toLongOrNull() ?: 0L,
            nParams = s.getOrNull(4)?.toLongOrNull() ?: 0L,
            architecture = s.getOrElse(5) { "" },
        )
    }

    private fun mapStatus(status: Int): StopReason = when (status) {
        LlamaNative.STATUS_END_OF_TURN -> StopReason.END_OF_TURN
        LlamaNative.STATUS_CONTEXT_FULL -> StopReason.CONTEXT_FULL
        LlamaNative.STATUS_ABORTED -> StopReason.STOPPED
        LlamaNative.STATUS_PROMPT_TOO_LONG -> StopReason.PROMPT_TOO_LONG
        else -> StopReason.ERROR
    }

    companion object {
        private const val TAG = "LlmEngine"
        private const val BATCH_SIZE = 256
    }
}
