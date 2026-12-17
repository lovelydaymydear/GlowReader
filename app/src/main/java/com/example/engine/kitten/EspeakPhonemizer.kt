package com.example.engine.kitten

import android.content.Context
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText

/**
 * Real espeak-ng phonemizer through piper-phonemize.
 * Kitten TTS 2 was trained on espeak-ng IPA for non-English languages, so using the
 * same engine gives the model the phonemes it expects instead of approximating them.
 */
object EspeakPhonemizer {

    @Volatile private var initialized = false
    @Volatile private var failed = false
    private val initLock = Any()

    fun ensureInitialized(context: Context): Boolean {
        if (initialized) return true
        if (failed) return false
        synchronized(initLock) {
            if (initialized) return true
            if (failed) return false
            val ok = runCatching {
                // First call returns espeak's sample rate (> 0) or -1 on failure.
                piperPhonemizeInitialize(context.applicationContext) > 0
            }.getOrDefault(false)
            if (ok) initialized = true else failed = true
            return ok
        }
    }

    /** Returns IPA text phonemized by espeak-ng, or null if the native library failed. */
    fun phonemize(text: String, voice: String = "pt-br"): String? {
        if (text.isBlank()) return ""
        if (!initialized) return null
        return runCatching {
            val result = piperPhonemizeText(text, voice)
                ?: return@runCatching ""
            try {
                result.getAllPhonemesAsStrings()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
            } finally {
                result.close()
            }
        }.getOrNull()
    }
}
