package com.example

import com.example.data.local.PdfWordBox
import com.example.engine.MsWordBoundary
import com.example.engine.OcrPdfEngine
import com.example.engine.PdfLayoutExtractor
import com.example.engine.SegmentRange
import com.example.engine.SpokenTextMapping
import com.example.engine.TtsAudiobookManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfLayoutAndFeatureFixesTest {

    @Test
    fun twoColumnPdfRuns_readLeftColumnBeforeRightColumnAcrossSpanningHeader() {
        val runs = listOf(
            // Full-width heading at top (PDF coordinates are bottom-up)
            PdfLayoutExtractor.TextRun("CAPITULO DOIS", xPt = 72f, yPt = 740f, fontSizePt = 16f, approxWidthPt = 420f),
            // Two-column body: right column line appears higher or at same y as left column
            PdfLayoutExtractor.TextRun("Direita linha um", xPt = 320f, yPt = 690f, fontSizePt = 11f, approxWidthPt = 190f),
            PdfLayoutExtractor.TextRun("Esquerda linha um", xPt = 72f, yPt = 690f, fontSizePt = 11f, approxWidthPt = 190f),
            PdfLayoutExtractor.TextRun("Direita linha dois", xPt = 320f, yPt = 672f, fontSizePt = 11f, approxWidthPt = 190f),
            PdfLayoutExtractor.TextRun("Esquerda linha dois", xPt = 72f, yPt = 672f, fontSizePt = 11f, approxWidthPt = 190f),
            // Full-width footer/spanning block below
            PdfLayoutExtractor.TextRun("Conclusao geral da pagina inteira.", xPt = 72f, yPt = 620f, fontSizePt = 11f, approxWidthPt = 430f)
        )

        val orderedLines = PdfLayoutExtractor.orderRunsInReadingFlow(
            displayRuns = runs,
            activeLeft = 50f,
            activeWidth = 500f
        ).map { lineRuns -> lineRuns.joinToString(" ") { it.text } }

        assertEquals(
            listOf(
                "CAPITULO DOIS",
                "Esquerda linha um",
                "Esquerda linha dois",
                "Direita linha um",
                "Direita linha dois",
                "Conclusao geral da pagina inteira."
            ),
            orderedLines
        )
    }

    @Test
    fun ocrTwoColumnFlow_groupsFullLeftColumnThenRightColumn() {
        val items = listOf(
            OcrPdfEngine.TwoColumnSpanItem("R1", left = 540f, top = 200f, right = 940f, bottom = 225f, height = 25f),
            OcrPdfEngine.TwoColumnSpanItem("L1", left = 60f, top = 200f, right = 450f, bottom = 225f, height = 25f),
            OcrPdfEngine.TwoColumnSpanItem("R2", left = 540f, top = 240f, right = 940f, bottom = 265f, height = 25f),
            OcrPdfEngine.TwoColumnSpanItem("L2", left = 60f, top = 240f, right = 450f, bottom = 265f, height = 25f),
            OcrPdfEngine.TwoColumnSpanItem("SPAN", left = 60f, top = 300f, right = 940f, bottom = 325f, height = 25f)
        )
        val sides = mutableMapOf<String, Int>()
        val ordered = OcrPdfEngine.orderRectItemsInTwoColumnFlow(items, pageWidth = 1000f) { item, side ->
            sides[item] = side
        }
        assertEquals(listOf("L1", "L2", "R1", "R2", "SPAN"), ordered)
        assertEquals(1, sides["L1"])
        assertEquals(2, sides["R1"])
        assertEquals(0, sides["SPAN"])
    }

    @Test
    fun figureOrTableOcrBoxes_areExcludedAndNeverBleedIntoBodyHighlight() {
        // Chapter body skips an embedded table bitmap whose OCR text appears between paragraph 1 and 2
        val chapterText = "Os clientes apresentam crencas centrais. Exemplo de caso ilustrativo."
        val boxes = listOf(
            PdfWordBox("Os", 0.1f, 0.1f, 0.15f, 0.12f, 0, 2),
            PdfWordBox("clientes", 0.16f, 0.1f, 0.28f, 0.12f, 3, 11),
            PdfWordBox("apresentam", 0.30f, 0.1f, 0.45f, 0.12f, 12, 22),
            PdfWordBox("crencas", 0.46f, 0.1f, 0.58f, 0.12f, 23, 30),
            PdfWordBox("centrais.", 0.59f, 0.1f, 0.72f, 0.12f, 31, 40),
            // Table words inside image box that are NOT in chapterText
            PdfWordBox("FIGURA", 0.2f, 0.3f, 0.3f, 0.32f, 41, 47),
            PdfWordBox("DESAMPARO", 0.31f, 0.3f, 0.5f, 0.32f, 48, 57),
            PdfWordBox("INCAPAZ", 0.2f, 0.35f, 0.4f, 0.37f, 58, 65),
            // Body resumes below table
            PdfWordBox("Exemplo", 0.1f, 0.6f, 0.22f, 0.62f, 41, 48),
            PdfWordBox("de", 0.23f, 0.6f, 0.28f, 0.62f, 49, 51),
            PdfWordBox("caso", 0.29f, 0.6f, 0.36f, 0.62f, 52, 56),
            PdfWordBox("ilustrativo.", 0.37f, 0.6f, 0.55f, 0.62f, 57, 69)
        )

        val aligned = OcrPdfEngine.alignOcrBoxesToChapterText(boxes, chapterText)
        val alignedWords = aligned.map { it.text }

        assertFalse("Table box words must not retain colliding body offsets", alignedWords.contains("FIGURA"))
        assertFalse("Table box words must not retain colliding body offsets", alignedWords.contains("DESAMPARO"))
        assertFalse("Table box words must not retain colliding body offsets", alignedWords.contains("INCAPAZ"))
        assertTrue(alignedWords.containsAll(listOf("Os", "clientes", "Exemplo", "ilustrativo.")))

        val exStart = chapterText.indexOf("Exemplo")
        val exEnd = chapterText.indexOf("caso") + 4
        assertFalse(OcrPdfEngine.boxMatchesExpectedSlice("DESAMPARO", chapterText, exStart, exEnd))
        assertTrue(OcrPdfEngine.boxMatchesExpectedSlice("Exemplo", chapterText, exStart, exStart + 7))
    }

    @Test
    fun pdfStreamAlignment_staysUncalibratedAndLegacyBoxesTriggerUpgrade() {
        val chapterText = "Abe é um homem divorciado, 55 anos, de origem europeia."
        val rawBoxes = listOf(
            PdfWordBox("Abe", 0.10f, 0.20f, 0.16f, 0.22f, 0, 3, calibrated = false, needsOcrUpgrade = true),
            PdfWordBox("divorciado", 0.35f, 0.20f, 0.50f, 0.22f, 15, 25, calibrated = false, needsOcrUpgrade = true)
        )
        val alignedPdfStream = OcrPdfEngine.alignOcrBoxesToChapterText(
            boxes = rawBoxes,
            chapterText = chapterText,
            markCalibrated = false
        )
        assertTrue(alignedPdfStream.isNotEmpty())
        assertTrue(alignedPdfStream.all { !it.calibrated && it.needsOcrUpgrade })
        assertTrue(OcrPdfEngine.needsPdfBoxCalibration(alignedPdfStream, chapterText))

        val legacyFalselyCalibrated = alignedPdfStream.map { it.copy(calibrated = true, needsOcrUpgrade = true) }
        assertTrue(OcrPdfEngine.needsPdfBoxCalibration(legacyFalselyCalibrated, chapterText))

        val realOcr = OcrPdfEngine.alignOcrBoxesToChapterText(
            boxes = rawBoxes,
            chapterText = chapterText,
            markCalibrated = true
        )
        assertTrue(realOcr.all { it.calibrated && !it.needsOcrUpgrade })
    }

    @Test
    fun dialogueSegmentation_separatesInlineNarrationAndMultiSentenceQuotes() {
        val text = buildString {
            append("— Continue — disse ele — e não pare agora.\n")
            append("Ele respirou fundo. — Tudo bem, vamos logo!\n")
            append("— Olá! — Bom dia! Como você está?\n")
            append("Maria sorriu: \"Hoje está claro. Amanhã viajaremos cedo.\" E fechou a janela.")
        }

        val lineRanges = mutableListOf<SegmentRange>()
        var cursor = 0
        for (line in text.split('\n')) {
            val start = text.indexOf(line, cursor)
            val end = start + line.length
            cursor = end
            lineRanges.add(SegmentRange(lineRanges.size, start, end, line))
        }

        val split = TtsAudiobookManager.splitSegmentsWithDialogue(lineRanges, text)

        val byText = split.associate { it.text to it.isDialogue }
        assertEquals(true, byText["— Continue"])
        assertEquals(false, byText["disse ele"])
        assertEquals(true, byText["— e não pare agora."])
        assertEquals(false, byText["Ele respirou fundo."])
        assertEquals(true, byText["— Tudo bem, vamos logo!"])
        assertEquals(true, byText["— Olá!"])
        assertEquals(true, byText["— Bom dia! Como você está?"])
        assertEquals(false, byText["Maria sorriu:"])
        assertEquals(true, byText["\"Hoje está claro. Amanhã viajaremos cedo.\""])
        assertEquals(false, byText["E fechou a janela."])
    }

    @Test
    fun msWordBoundaryAlignment_preservesExactPacingAndHandlesExpansions() {
        val raw = "Dr.   Silva quis dizer-lhe 50%  agora."
        val seg = SegmentRange(0, 120, 120 + raw.length, raw)
        val identity = SpokenTextMapping(
            spokenText = raw,
            mapToOriginalStart = IntArray(raw.length) { it },
            mapToOriginalEnd = IntArray(raw.length) { it + 1 }
        )
        val onlineMapping = TtsAudiobookManager.sanitizeOnlineTextWithMapping(identity)
        assertEquals("Dr. Silva quis dizer-lhe 50% agora.", onlineMapping.spokenText)

        // Trailing silence extends actualAudioDurationMs by 600ms past last spoken word:
        // timestamps must remain 1.0x relative to onset, NOT stretched toward 2400ms.
        val bounds = listOf(
            MsWordBoundary("Doutor", startMs = 120L, endMs = 360L),
            MsWordBoundary("Silva", startMs = 370L, endMs = 620L),
            MsWordBoundary("quis", startMs = 630L, endMs = 820L),
            MsWordBoundary("dizer", startMs = 830L, endMs = 1020L),
            MsWordBoundary("lhe", startMs = 1020L, endMs = 1140L),
            MsWordBoundary("cinquenta", startMs = 1150L, endMs = 1450L),
            MsWordBoundary("por", startMs = 1450L, endMs = 1580L),
            MsWordBoundary("cento", startMs = 1580L, endMs = 1780L),
            MsWordBoundary("agora", startMs = 1790L, endMs = 2050L)
        )
        val timings = TtsAudiobookManager.mapMsBoundariesToSegmentTimings(
            segment = seg,
            boundaries = bounds,
            leadingTrimmedMs = 110L,
            fallbackTotalMs = 2650L,
            spokenMapping = onlineMapping,
            pcmBytes = ByteArray(100), // near-silent stub PCM -> actualOnsetMs = 0L
            actualAudioDurationMs = 2650L
        )
        val byWord = timings.associateBy { raw.substring(it.startChar - seg.startChar, it.endChar - seg.startChar) }
        assertEquals(0L, byWord["Dr"]?.startMs)
        assertEquals(250L, byWord["Silva"]?.startMs)
        assertEquals(510L, byWord["quis"]?.startMs)
        assertEquals(710L, byWord["dizer-lhe"]?.startMs)
        assertEquals(1020L, byWord["dizer-lhe"]?.endMs)
        assertEquals(1030L, byWord["50"]?.startMs)
        assertEquals(1670L, byWord["agora"]?.startMs)
    }

    @Test
    fun notesAudioRoute_followsSelectedVoiceEngineInsteadOfLockingToAndroidTts() {
        assertEquals(
            TtsAudiobookManager.NotesVoiceEngineRoute.ANDROID_SYSTEM,
            TtsAudiobookManager.resolveNotesVoiceRouteStatic(
                neuralEnabled = false,
                microsoftOnlineEnabled = false
            )
        )
        assertEquals(
            TtsAudiobookManager.NotesVoiceEngineRoute.MICROSOFT_ONLINE,
            TtsAudiobookManager.resolveNotesVoiceRouteStatic(
                neuralEnabled = false,
                microsoftOnlineEnabled = true
            )
        )
        assertEquals(
            TtsAudiobookManager.NotesVoiceEngineRoute.NEURAL_OFFLINE,
            TtsAudiobookManager.resolveNotesVoiceRouteStatic(
                neuralEnabled = true,
                microsoftOnlineEnabled = false
            )
        )
        assertEquals(
            TtsAudiobookManager.NotesVoiceEngineRoute.NEURAL_OFFLINE,
            TtsAudiobookManager.resolveNotesVoiceRouteStatic(
                neuralEnabled = true,
                microsoftOnlineEnabled = true
            )
        )
    }
}
