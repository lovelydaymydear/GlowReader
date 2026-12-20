package com.example

import com.example.data.local.AiProviderOption
import com.example.data.remote.GeminiReaderService
import com.example.engine.GeminiTtsClient
import com.example.engine.OnlineTranslatorFallback
import com.example.engine.PortuguesePhonemizer
import com.example.engine.SegmentRange
import com.example.engine.TtsAudiobookManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class HighlightSelectionAndGeminiTest {

    @Test
    fun parentheticalNormalization_keepsEachWordSingleWord() {
        val sample1 = "influenciar positivamente seu humor (e comportamento), tornando-se"
        val mapped1 = PortuguesePhonemizer.normalizePortugueseTextMapped(sample1)
        val slices1 = TtsAudiobookManager.findSpeakableWordSlices(mapped1.text)
        assertTrue("Expected non-empty word slices", slices1.isNotEmpty())
        for (slice in slices1) {
            val origStart = mapped1.mapToOriginalStart[slice.range.first]
            val origEnd = mapped1.mapToOriginalEnd[slice.range.last]
            val clamped = TtsAudiobookManager.clampToSingleWordIfNeeded(
                segmentText = sample1,
                origStartRel = origStart,
                origEndRelExcl = origEnd,
                spokenToken = slice.value
            )
            val origWord = sample1.substring(clamped.first, clamped.second)
            assertFalse(
                "Word '${slice.value}' mapped to multi-word span '$origWord'",
                origWord.contains(' ') || origWord.contains('(') || origWord.contains(')')
            )
        }
    }

    @Test
    fun longParenthetical_neverMergesIntoOneHighlight() {
        val sample2 = "ele automaticamente (i.e., sem conhecimento consciente) e seletivamente"
        val mapped2 = PortuguesePhonemizer.normalizePortugueseTextMapped(sample2)
        val slices2 = TtsAudiobookManager.findSpeakableWordSlices(mapped2.text)
        val words = slices2.map { slice ->
            val origStart = mapped2.mapToOriginalStart[slice.range.first]
            val origEnd = mapped2.mapToOriginalEnd[slice.range.last]
            val clamped = TtsAudiobookManager.clampToSingleWordIfNeeded(
                segmentText = sample2,
                origStartRel = origStart,
                origEndRelExcl = origEnd,
                spokenToken = slice.value
            )
            sample2.substring(clamped.first, clamped.second)
        }
        assertTrue("Should highlight 'automaticamente' by itself", words.contains("automaticamente"))
        assertTrue("Should highlight 'conhecimento' by itself", words.contains("conhecimento"))
        assertTrue("Should highlight 'consciente' by itself", words.contains("consciente"))
        assertTrue("Should never contain spaces in any word highlight: $words", words.none { it.contains(' ') })
    }

    @Test
    fun clampToSingleWordIfNeeded_splitsMultiWordSpan() {
        val text = "seu humor (e comportamento), tornando-se"
        val clamped = TtsAudiobookManager.clampToSingleWordIfNeeded(
            segmentText = text,
            origStartRel = 4,
            origEndRelExcl = 27,
            spokenToken = "comportamento"
        )
        assertEquals("comportamento", text.substring(clamped.first, clamped.second))
    }

    @Test
    fun geminiTts_trimSilence_andUpsample24kTo48k() {
        val sr = 24000
        val totalSamples = sr // 1 second
        val buf = ByteBuffer.allocate(totalSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
        // 300ms silence, 400ms tone, 300ms silence
        for (i in 0 until totalSamples) {
            val sample: Short = if (i in 7200 until 16800) {
                if (i % 2 == 0) 4000 else -4000
            } else {
                0
            }
            buf.putShort(sample)
        }
        val (trimmed, trimmedLeadMs) = GeminiTtsClient.trimPcmSilence(buf.array(), sampleRate = sr)
        assertTrue("Should trim substantial leading silence, got ${trimmedLeadMs}ms", trimmedLeadMs >= 200L)
        assertTrue("Trimmed audio should be shorter than input", trimmed.size < buf.array().size / 2 + sr / 2)

        val upsampled = GeminiTtsClient.upsample24kTo48kLinear(trimmed)
        assertEquals("2x upsample should double byte size", trimmed.size * 2, upsampled.size)
        val firstSample = ByteBuffer.wrap(upsampled).order(ByteOrder.LITTLE_ENDIAN).getShort(0)
        assertTrue("First sample should stay finite", abs(firstSample.toInt()) <= Short.MAX_VALUE)
    }

    @Test
    fun geminiTts_voiceCatalogIsValid() {
        assertTrue("Expected Gemini voice presets", GeminiTtsClient.VOICES.size >= 10)
        assertTrue("Expected Kore default voice", GeminiTtsClient.VOICES.any { it.name == "Kore" })
        assertTrue("All Gemini voices should have non-blank labels/tones", GeminiTtsClient.VOICES.all {
            it.name.isNotBlank() && it.label.isNotBlank() && it.tone.isNotBlank()
        })
        assertEquals(24_000, GeminiTtsClient.INPUT_SAMPLE_RATE)
        assertEquals(48_000, GeminiTtsClient.OUTPUT_SAMPLE_RATE)
    }

    @Test
    fun geminiDownloadBatching_mergesSentencesPreservingOffsetsAndMediaGaps() {
        val sentences = listOf(
            "Primeira frase curta do livro.",
            "Segunda frase continua a explicação.",
            "Terceira frase traz um exemplo.",
            "TABELA IGNORADA 123",
            "Quarta frase após a tabela."
        )
        val chapterText = sentences.joinToString(" ")
        var cursor = 0
        val segments = mutableListOf<SegmentRange>()
        sentences.forEachIndexed { i, s ->
            val start = chapterText.indexOf(s, cursor)
            val end = start + s.length
            cursor = end
            if (!s.startsWith("TABELA")) {
                segments.add(SegmentRange(index = segments.size, startChar = start, endChar = end, text = s))
            }
        }
        val batched = TtsAudiobookManager.groupSegmentsForGeminiDownload(
            segments = segments,
            chapterText = chapterText,
            maxCharsPerBatch = 1150
        )
        assertEquals("Should merge first 3 adjacent segments and split around skipped media", 2, batched.size)
        batched.forEachIndexed { idx, seg ->
            assertEquals(idx, seg.index)
            assertEquals(chapterText.substring(seg.startChar, seg.endChar), seg.text)
            assertFalse("Must not re-include skipped media block", seg.text.contains("TABELA IGNORADA"))
        }
    }

    @Test
    fun translatorDisplayName_coversAllEngines() {
        assertEquals("Automático", OnlineTranslatorFallback.translatorDisplayName("AUTO"))
        assertEquals("Google Tradutor", OnlineTranslatorFallback.translatorDisplayName("GOOGLE_WEB"))
        assertEquals("MyMemory", OnlineTranslatorFallback.translatorDisplayName("MYMEMORY"))
        assertEquals("LibreTranslate", OnlineTranslatorFallback.translatorDisplayName("LIBRETRANSLATE"))
        assertEquals("IA Configurada", OnlineTranslatorFallback.translatorDisplayName("AI"))
    }

    @Test
    fun geminiModels_defaultToActive3xSeriesAndFallbackCleanlyOn404() {
        assertEquals("gemini-3.5-flash-lite", AiProviderOption.GEMINI_API.defaultModel)
        assertEquals("gemini-3.5-flash-lite", AiProviderOption.FIREBASE_GEMINI.defaultModel)
        assertEquals("gemini-3.8-flash-lite-tts", GeminiTtsClient.MODEL_ID)

        val candidatesFromLegacy = GeminiReaderService.buildGeminiFallbackModels("models/gemini-2.5-flash")
        assertEquals("gemini-2.5-flash", candidatesFromLegacy.first())
        assertTrue(candidatesFromLegacy.contains("gemini-3.5-flash-lite"))
        assertTrue(candidatesFromLegacy.contains("gemini-3.6-flash"))
        assertEquals(candidatesFromLegacy.distinct().size, candidatesFromLegacy.size)

        assertTrue(GeminiReaderService.isGeminiModelUnavailableError(404, ""))
        assertTrue(
            GeminiReaderService.isGeminiModelUnavailableError(
                400,
                "This model models/gemini-2.5-flash is no longer available to new users."
            )
        )
        assertFalse(GeminiReaderService.isGeminiModelUnavailableError(429, "Quota exceeded"))
        assertFalse(GeminiReaderService.isGeminiModelUnavailableError(401, "API key invalid"))

        val ttsModels = GeminiTtsClient.FALLBACK_MODELS
        assertEquals("gemini-3.8-flash-lite-tts", ttsModels.first())
        assertTrue(ttsModels.contains("gemini-3.8-flash-tts"))
        assertEquals(ttsModels.distinct().size, ttsModels.size)

        val activeFallbacks = GeminiReaderService.buildGeminiFallbackModels("gemini-3.5-flash-lite")
        assertFalse(activeFallbacks.contains("gemini-2.5-flash"))
        assertTrue(activeFallbacks.contains("gemini-3.8-flash-lite"))

        val suggested = GeminiReaderService.extractSuggestedGeminiModel(
            "This model models/gemini-2.5-flash is no longer available to new users. Please update your code to use models/gemini-3.5-flash-lite for the latest features."
        )
        assertEquals("gemini-3.5-flash-lite", suggested)

        val listJson = """
            {
              "models": [
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash-lite-tts", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-embedding-001", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-3.8-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()
        val ranked = GeminiReaderService.parseAndRankDiscoveredGeminiModels(listJson)
        assertEquals(listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-2.5-flash"), ranked)
    }
}
