package io.github.kursatkaankara.localllm

import android.app.Application
import io.github.kursatkaankara.localllm.data.ChatStore
import io.github.kursatkaankara.localllm.data.ModelStore
import io.github.kursatkaankara.localllm.data.SettingsStore
import io.github.kursatkaankara.localllm.llm.LlmEngine

class LocalLlmApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var models: ModelStore
        private set
    lateinit var chats: ChatStore
        private set
    lateinit var engine: LlmEngine
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        models = ModelStore(this).also { it.cleanup() }
        chats = ChatStore(this)
        engine = LlmEngine(this)
    }
}
