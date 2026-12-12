package io.github.kursatkaankara.localllm.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    /** Empty = use the localized default system prompt. */
    val systemPrompt: String = "",
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val maxTokens: Int = 1024,
    val contextSize: Int = 4096,
    val threads: Int = defaultThreads(),
    val useMmap: Boolean = true,
    val selectedModelId: String? = null,
) {
    /** Settings that require re-creating the native context when changed. */
    fun runtimeKey() = Triple(contextSize, threads, useMmap)

    companion object {
        fun defaultThreads(): Int {
            val cores = Runtime.getRuntime().availableProcessors()
            // Phones mix big and little cores; using only ~half of them is usually fastest.
            return when {
                cores >= 8 -> 4
                cores >= 4 -> cores / 2 + 1
                else -> cores.coerceAtLeast(1)
            }
        }

        val CONTEXT_SIZES = listOf(1024, 2048, 4096, 8192, 16384, 32768)
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = state.asStateFlow()

    val current: AppSettings get() = state.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(state.value)
        write(next)
        state.value = next
    }

    private fun read(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            systemPrompt = prefs.getString("systemPrompt", d.systemPrompt) ?: d.systemPrompt,
            temperature = prefs.getFloat("temperature", d.temperature),
            topP = prefs.getFloat("topP", d.topP),
            topK = prefs.getInt("topK", d.topK),
            minP = prefs.getFloat("minP", d.minP),
            repeatPenalty = prefs.getFloat("repeatPenalty", d.repeatPenalty),
            maxTokens = prefs.getInt("maxTokens", d.maxTokens),
            contextSize = prefs.getInt("contextSize", d.contextSize),
            threads = prefs.getInt("threads", d.threads),
            useMmap = prefs.getBoolean("useMmap", d.useMmap),
            selectedModelId = prefs.getString("selectedModelId", null),
        )
    }

    private fun write(s: AppSettings) {
        prefs.edit()
            .putString("systemPrompt", s.systemPrompt)
            .putFloat("temperature", s.temperature)
            .putFloat("topP", s.topP)
            .putInt("topK", s.topK)
            .putFloat("minP", s.minP)
            .putFloat("repeatPenalty", s.repeatPenalty)
            .putInt("maxTokens", s.maxTokens)
            .putInt("contextSize", s.contextSize)
            .putInt("threads", s.threads)
            .putBoolean("useMmap", s.useMmap)
            .putString("selectedModelId", s.selectedModelId)
            .apply()
    }
}
