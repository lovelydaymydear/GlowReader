package com.exemplo.edgetts.native

object EdgeTtsNative {
    @Volatile
    private var isLoaded = false

    @Volatile
    private var loadError: Throwable? = null

    init {
        try {
            System.loadLibrary("glowtts_native")
            isLoaded = true
        } catch (t: Throwable) {
            loadError = t
            isLoaded = false
        }
    }

    fun ensureLoaded() {
        if (!isLoaded) {
            throw IllegalStateException(
                "Falha ao carregar libglowtts_native.so: ${loadError?.message ?: "desconhecido"}",
                loadError
            )
        }
    }

    fun isAvailable(): Boolean = isLoaded

    fun loadErrorSummary(): String? = loadError?.message

    external fun nativeListVoices(): String

    external fun nativeBeginSynthesis(
        requestId: String,
        text: String,
        voice: String,
        rate: String,
        volume: String,
        pitch: String
    ): String?

    external fun nativeReadPcmChunk(
        requestId: String,
        maxBytes: Int
    ): ByteArray?

    external fun nativeGetLastError(
        requestId: String
    ): String?

    external fun nativeStop(
        requestId: String
    )
}
