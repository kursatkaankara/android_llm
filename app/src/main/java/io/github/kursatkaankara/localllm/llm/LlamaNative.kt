package io.github.kursatkaankara.localllm.llm

/** Receives model loading progress in [0, 1]. Return false to cancel loading. */
fun interface LoadProgressListener {
    fun onProgress(progress: Float): Boolean
}

/**
 * JNI bindings to the llama.cpp based engine (app/src/main/cpp).
 *
 * Handles are raw native pointers. All calls except [abort] must be made from
 * the same thread (see [LlmEngine]). Text is passed as UTF-8 byte arrays.
 */
object LlamaNative {
    const val STATUS_OK = 1
    const val STATUS_END_OF_TURN = 0
    const val STATUS_CONTEXT_FULL = -1
    const val STATUS_ABORTED = -2
    const val STATUS_DECODE_FAILED = -3
    const val STATUS_TOKENIZE_FAILED = -4
    const val STATUS_PROMPT_TOO_LONG = -5

    init {
        System.loadLibrary("localllm")
    }

    @JvmStatic external fun backendInit(nativeLibDir: String)
    @JvmStatic external fun systemInfo(): String

    @JvmStatic external fun loadModel(path: String, useMmap: Boolean, listener: LoadProgressListener?): Long
    @JvmStatic external fun loadModelFd(fd: Int, offset: Long, useMmap: Boolean, listener: LoadProgressListener?): Long
    @JvmStatic external fun freeModel(model: Long)

    /** [description, name, nCtxTrain, sizeBytes, nParams, architecture] as UTF-8. */
    @JvmStatic external fun modelInfo(model: Long): Array<ByteArray>
    @JvmStatic external fun formatChat(model: Long, roles: Array<String>, contents: Array<ByteArray>, addAssistant: Boolean): ByteArray?
    @JvmStatic external fun countTokens(model: Long, text: ByteArray): Int

    @JvmStatic external fun createSession(model: Long, nCtx: Int, nThreads: Int, nBatch: Int): Long
    @JvmStatic external fun freeSession(session: Long)
    @JvmStatic external fun setSampling(
        session: Long,
        temperature: Float,
        topP: Float,
        topK: Int,
        minP: Float,
        repeatPenalty: Float,
        repeatLastN: Int,
        seed: Int,
    )

    /** Returns the number of prompt tokens (> 0) or a negative status. */
    @JvmStatic external fun ingest(session: Long, prompt: ByteArray): Int
    @JvmStatic external fun promptReused(session: Long): Int

    /** Next piece of text, or null when generation stopped (see [lastStatus]). */
    @JvmStatic external fun next(session: Long): ByteArray?
    @JvmStatic external fun lastStatus(session: Long): Int

    /** Thread-safe. */
    @JvmStatic external fun abort(session: Long)
    @JvmStatic external fun resetSession(session: Long)
    @JvmStatic external fun contextSize(session: Long): Int
    @JvmStatic external fun contextUsed(session: Long): Int
}
