package com.example

import com.example.data.local.ChapterEntity
import com.example.data.local.TranslationDisplayMode
import com.example.ui.screens.ContinuousReaderRow
import com.example.ui.screens.alignBilingualParagraphs
import com.example.ui.screens.buildContinuousReaderRows
import com.example.ui.screens.findContinuousRowIndexForAudio
import com.example.ui.screens.findContinuousRowIndexForChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BilingualDisplayTest {

    @Test
    fun alignBilingualParagraphs_oneToOne_preservesExactOriginalOffsets() {
        val original = "First paragraph here.\n\nSecond paragraph has more text.\n\nThird paragraph ends."
        val translated = "Primeiro parágrafo aqui.\n\nSegundo parágrafo tem mais texto.\n\nTerceiro parágrafo termina."

        val pairs = alignBilingualParagraphs(original, translated)

        assertEquals(3, pairs.size)
        pairs.forEach { pair ->
            assertEquals(pair.originalText, original.substring(pair.originalStartOffset, pair.originalEndOffset))
        }
        assertEquals("First paragraph here.", pairs[0].originalText)
        assertEquals("Primeiro parágrafo aqui.", pairs[0].translatedText)
        assertEquals("Second paragraph has more text.", pairs[1].originalText)
        assertEquals("Segundo parágrafo tem mais texto.", pairs[1].translatedText)
        assertEquals("Third paragraph ends.", pairs[2].originalText)
        assertEquals("Terceiro parágrafo termina.", pairs[2].translatedText)
    }

    @Test
    fun alignBilingualParagraphs_respectsBodyStartOffset() {
        val original = "Capítulo 1\n\nOpening line.\n\nClosing line."
        val bodyStart = original.indexOf("Opening line.")
        val translated = "Linha inicial.\n\nLinha final."

        val pairs = alignBilingualParagraphs(original, translated, originalStartOffset = bodyStart)

        assertEquals(2, pairs.size)
        assertEquals(bodyStart, pairs[0].originalStartOffset)
        assertEquals("Opening line.", original.substring(pairs[0].originalStartOffset, pairs[0].originalEndOffset))
        assertEquals("Linha inicial.", pairs[0].translatedText)
        assertEquals("Closing line.", original.substring(pairs[1].originalStartOffset, pairs[1].originalEndOffset))
        assertEquals("Linha final.", pairs[1].translatedText)
    }

    @Test
    fun alignBilingualParagraphs_handlesSingleNewlinePdfText() {
        val original = "Line one from PDF.\nLine two from PDF.\nLine three from PDF."
        val translated = "Linha um do PDF.\nLinha dois do PDF.\nLinha três do PDF."

        val pairs = alignBilingualParagraphs(original, translated)

        assertEquals(3, pairs.size)
        assertEquals("Line two from PDF.", pairs[1].originalText)
        assertEquals("Linha dois do PDF.", pairs[1].translatedText)
    }

    @Test
    fun alignBilingualParagraphs_handlesMismatchedCountsLosslessly() {
        val originalMore = "Para A.\n\nPara B.\n\nPara C.\n\nPara D."
        val translatedFewer = "Bloco 1.\n\nBloco 2."
        val pairsFewerTrans = alignBilingualParagraphs(originalMore, translatedFewer)
        assertEquals(2, pairsFewerTrans.size)
        assertTrue(pairsFewerTrans[0].originalText.contains("Para A."))
        assertTrue(pairsFewerTrans[0].originalText.contains("Para B."))
        assertEquals("Bloco 1.", pairsFewerTrans[0].translatedText)
        assertTrue(pairsFewerTrans[1].originalText.contains("Para D."))
        assertEquals("Bloco 2.", pairsFewerTrans[1].translatedText)
        pairsFewerTrans.forEach { pair ->
            assertEquals(pair.originalText, originalMore.substring(pair.originalStartOffset, pair.originalEndOffset))
        }

        val originalFewer = "Solo orig A.\n\nSolo orig B."
        val translatedMore = "Tr 1.\n\nTr 2.\n\nTr 3.\n\nTr 4."
        val pairsMoreTrans = alignBilingualParagraphs(originalFewer, translatedMore)
        assertEquals(2, pairsMoreTrans.size)
        assertTrue(pairsMoreTrans[0].translatedText.contains("Tr 1."))
        assertTrue(pairsMoreTrans[0].translatedText.contains("Tr 2."))
        assertTrue(pairsMoreTrans[1].translatedText.contains("Tr 3."))
        assertTrue(pairsMoreTrans[1].translatedText.contains("Tr 4."))
    }

    @Test
    fun alignBilingualParagraphs_blankTranslationRetainsOriginal() {
        val original = "Alpha.\n\nBeta."
        val pairs = alignBilingualParagraphs(original, "")
        assertEquals(2, pairs.size)
        assertEquals("Alpha.", pairs[0].originalText)
        assertEquals("", pairs[0].translatedText)
        assertEquals("Beta.", pairs[1].originalText)
    }

    @Test
    fun continuousRows_bilingualModeEmitsOriginalAndTranslationAndSupportsAudioLookup() {
        val chapters = listOf(
            ChapterEntity(
                id = "c1",
                bookId = "b1",
                chapterIndex = 0,
                title = "Chapter 1",
                contentText = "First sentence.\n\nSecond sentence far down.",
                translatedText = "Primeira frase.\n\nSegunda frase mais abaixo.",
                translatedLanguage = "Português"
            ),
            ChapterEntity(
                id = "c2",
                bookId = "b1",
                chapterIndex = 1,
                title = "Chapter 2",
                contentText = "Untranslated chapter body."
            )
        )

        val rows = buildContinuousReaderRows(
            chapters = chapters,
            showTranslatedChapter = false,
            translationDisplayMode = TranslationDisplayMode.BILINGUAL
        )

        val bilingualBlocks = rows.filterIsInstance<ContinuousReaderRow.BilingualBlock>()
        assertEquals(2, bilingualBlocks.size)
        assertEquals("First sentence.", bilingualBlocks[0].originalFullText.substring(bilingualBlocks[0].startOffset, bilingualBlocks[0].endOffset))
        assertEquals("Primeira frase.", bilingualBlocks[0].translatedText)
        assertEquals("Second sentence far down.", bilingualBlocks[1].originalFullText.substring(bilingualBlocks[1].startOffset, bilingualBlocks[1].endOffset))
        assertEquals("Segunda frase mais abaixo.", bilingualBlocks[1].translatedText)

        // Second chapter has no translation, so it falls back cleanly to TextChunk.
        val c2Chunks = rows.filterIsInstance<ContinuousReaderRow.TextChunk>().filter { it.chapter.id == "c2" }
        assertEquals(1, c2Chunks.size)

        val targetOffset = chapters[0].contentText.indexOf("Second sentence")
        val rowForOffset = findContinuousRowIndexForChapter(rows, chapterIndex = 0, charOffset = targetOffset)
        assertTrue(rows[rowForOffset] is ContinuousReaderRow.BilingualBlock)
        assertEquals(1, (rows[rowForOffset] as ContinuousReaderRow.BilingualBlock).pairIndex)

        val audioRowIdx = findContinuousRowIndexForAudio(rows, chapterId = "c1", audioCharOffset = targetOffset)
        assertEquals(rowForOffset, audioRowIdx)
    }
}
