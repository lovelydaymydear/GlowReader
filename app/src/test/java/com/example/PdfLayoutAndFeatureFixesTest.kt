package com.example

import com.example.data.local.PdfWordBox
import com.example.engine.OcrPdfEngine
import com.example.engine.PdfLayoutExtractor
import com.example.engine.SegmentRange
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
}
