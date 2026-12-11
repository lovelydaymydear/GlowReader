package com.example

import com.example.data.local.ChapterEntity
import com.example.engine.DocumentConversionEngine
import com.example.engine.MicrosoftTtsClient
import com.example.engine.MsWordBoundary
import com.example.engine.PdfLayoutExtractor
import com.example.engine.SegmentRange
import com.example.engine.SpokenTextMapping
import com.example.data.local.PdfWordBox
import com.example.engine.TtsAudiobookManager
import com.example.ui.LuminaViewModel
import com.example.ui.screens.mergePdfHighlightLineBounds
import com.example.ui.sheets.estimateChapterTtsSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderFixesTest {

    @Test
    fun microsoftSsml_usesHzPitchAndSelectedVoice() {
        val neutralSsml = MicrosoftTtsClient.buildSsml(
            text = "Teste de voz selecionado.",
            voiceShortName = "pt-BR-AntonioNeural",
            speechRate = 1.0f,
            pitch = 1.0f
        )
        assertTrue(neutralSsml.contains("<voice name='pt-BR-AntonioNeural'>"))
        assertTrue(neutralSsml.contains("pitch='+0Hz'"))
        assertFalse(neutralSsml.contains("pitch='+0%'"))

        val highPitchSsml = MicrosoftTtsClient.buildSsml(
            text = "Voz aguda",
            voiceShortName = "pt-PT-RaquelNeural",
            speechRate = 1.25f,
            pitch = 1.5f
        )
        assertTrue(highPitchSsml.contains("xml:lang='pt-PT'"))
        assertTrue(highPitchSsml.contains("pitch='+25Hz'"))
        assertTrue(highPitchSsml.contains("rate='+25%'"))
    }

    @Test
    fun mapMsBoundariesToSegmentTimings_mapsSpokenTextAndAnchorsToAudioOnset() {
        // Original: "E xemplo técnico." (length 17, drop-cap space between 'E' and 'xemplo')
        // Spoken:   "Exemplo técnico."  (length 16)
        val original = "E xemplo técnico."
        val spoken = "Exemplo técnico."
        val mapStart = IntArray(spoken.length) { idx ->
            if (idx == 0) 0 else idx + 1
        }
        val mapEnd = IntArray(spoken.length) { idx ->
            if (idx == 0) 1 else idx + 2
        }
        val mapping = SpokenTextMapping(
            spokenText = spoken,
            mapToOriginalStart = mapStart,
            mapToOriginalEnd = mapEnd
        )
        val seg = SegmentRange(
            index = 0,
            startChar = 10,
            endChar = 10 + original.length,
            text = original
        )

        // Build 48kHz mono 16-bit PCM: 120ms silence followed by active speech up to 1000ms
        val sampleRate = 48000
        val totalSamples = sampleRate // 1000ms
        val silentSamples = (sampleRate * 120) / 1000 // 120ms
        val pcmBytes = ByteArray(totalSamples * 2)
        for (i in silentSamples until (totalSamples - (sampleRate * 55) / 1000)) {
            val sample: Short = if ((i / 24) % 2 == 0) 2400 else -2400
            pcmBytes[i * 2] = (sample.toInt() and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }

        val onset = TtsAudiobookManager.detectFirstSpeechOnsetMs(pcmBytes, sampleRate)
        assertTrue("Expected onset near 120ms, got $onset", onset in 115L..125L)

        // Boundaries reported by Edge TTS before trimming/scaling (start at 40ms, end at 865ms)
        val boundaries = listOf(
            MsWordBoundary(word = "Exemplo", startMs = 40L, endMs = 420L),
            MsWordBoundary(word = "técnico", startMs = 430L, endMs = 865L)
        )

        val timings = TtsAudiobookManager.mapMsBoundariesToSegmentTimings(
            segment = seg,
            boundaries = boundaries,
            leadingTrimmedMs = 0L,
            fallbackTotalMs = 1000L,
            spokenMapping = mapping,
            pcmBytes = pcmBytes,
            actualAudioDurationMs = 1000L
        )

        assertEquals(2, timings.size)
        // Mapped back to original "E xemplo" (10..18) and "técnico." (19..27)
        assertEquals(10, timings[0].startChar)
        assertEquals(18, timings[0].endChar)
        assertEquals(19, timings[1].startChar)
        assertEquals(27, timings[1].endChar)
        // First word startMs anchored directly to the detected audio speech onset (~120ms)
        assertTrue("Expected anchored start near 120ms, got ${timings[0].startMs}", timings[0].startMs in 115L..125L)
        assertTrue(timings[1].startMs >= timings[0].endMs)
    }

    @Test
    fun pdfTextRepair_mergesIsolatedConnectorLineAndBrokenHyphensAndRespectsGlyphWidths() {
        val narrowWidth = PdfLayoutExtractor.estimatePdfStringWidthPt("iiiiii", 12f)
        val wideWidth = PdfLayoutExtractor.estimatePdfStringWidthPt("MMMMMM", 12f)
        assertTrue("Expected narrow chars ($narrowWidth) < wide chars ($wideWidth)", narrowWidth < wideWidth * 0.65f)

        val raw = "Nessas circunstâncias,\n\na\n\nmanifestação comporta-\nmental é suprimida."
        val cleaned = DocumentConversionEngine.normalizeAndOrganizeBookText(raw, isPdfOrOcr = true)
        assertFalse(cleaned.lines().any { it.trim() == "a" })
        assertTrue(cleaned.contains("comportamental"))
        assertTrue(cleaned.contains("Nessas circunstâncias, a manifestação"))
    }

    @Test
    fun propagatePdfContinuationTitlesAndCrossPageHyphens_fixesContinuationAndSplitWord() {
        val input = listOf(
            ChapterEntity(
                id = "b1_0",
                bookId = "b1",
                chapterIndex = 0,
                title = "Capítulo 18 — Regulação",
                contentText = "Para estabelecer o equilíbrio entre as de-",
                pdfPageIndex = 16
            ),
            ChapterEntity(
                id = "b1_1",
                bookId = "b1",
                chapterIndex = 1,
                title = "Página 18",
                contentText = "mandas internas e externas.",
                pdfPageIndex = 17
            ),
            ChapterEntity(
                id = "b1_2",
                bookId = "b1",
                chapterIndex = 2,
                title = "Página 19",
                contentText = "Continuação direta do capítulo.",
                pdfPageIndex = 18
            ),
            ChapterEntity(
                id = "b1_3",
                bookId = "b1",
                chapterIndex = 3,
                title = "Capítulo 19 — Síntese",
                contentText = "Início do próximo capítulo.",
                pdfPageIndex = 19
            )
        )

        val fixed = DocumentConversionEngine.propagatePdfContinuationTitlesAndCrossPageHyphens(input)

        assertEquals("Para estabelecer o equilíbrio entre as", fixed[0].contentText)
        assertTrue(fixed[1].contentText.startsWith("demandas internas"))
        assertEquals("Capítulo 18 — Regulação • Pág. 18", fixed[1].title)
        assertEquals("Capítulo 18 — Regulação • Pág. 19", fixed[2].title)
        assertEquals("Capítulo 19 — Síntese", fixed[3].title)
    }

    @Test
    fun estimateChapterTtsSeconds_handlesLargeChapterQuickly() {
        val largeText = "Esta é uma frase de leitura contínua para avaliar a velocidade de estimativa. ".repeat(2500)
        val seconds = estimateChapterTtsSeconds(largeText, speechRate = 1.0f)
        assertTrue("Expected positive duration in minutes/hours, got $seconds", seconds in 500..20000)
        val fastSeconds = estimateChapterTtsSeconds(largeText, speechRate = 2.0f)
        assertTrue(fastSeconds < seconds)
    }

    @Test
    fun clampHighlightRange_boundsNegativeExceedingInvertedAndEmptyContent() {
        assertEquals(0 to 10, LuminaViewModel.clampHighlightRange(-5, 10, 50))
        assertEquals(12 to 50, LuminaViewModel.clampHighlightRange(12, 999, 50))
        assertEquals(20 to 20, LuminaViewModel.clampHighlightRange(20, 5, 50))
        assertEquals(0 to 0, LuminaViewModel.clampHighlightRange(4, 15, 0))
    }

    @Test
    fun mergePdfHighlightLineBounds_mergesSameLineWordsAndSplitsNewLines() {
        val boxes = listOf(
            PdfWordBox("Terapia", 0.10f, 0.20f, 0.25f, 0.23f, 0, 7),
            PdfWordBox("cognitiva", 0.27f, 0.20f, 0.45f, 0.23f, 8, 17),
            PdfWordBox("aplicada", 0.10f, 0.26f, 0.30f, 0.29f, 18, 26)
        )
        val merged = mergePdfHighlightLineBounds(
            boxes = boxes,
            startOffset = 0,
            endOffset = 26,
            canvasW = 1000f,
            canvasH = 1000f
        )
        assertEquals(2, merged.size)
        assertEquals(100f, merged[0].left, 0.5f)
        assertEquals(450f, merged[0].right, 0.5f)
        assertEquals(100f, merged[1].left, 0.5f)
        assertEquals(300f, merged[1].right, 0.5f)
    }
}
