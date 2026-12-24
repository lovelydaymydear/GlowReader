package com.example

import com.example.data.local.ChapterEntity
import com.example.data.local.ChapterHeading
import com.example.data.local.HighlightEntity
import com.example.data.local.PdfWordBox
import com.example.data.local.encodeChapterHeadingsJson
import com.example.data.local.encodePdfWordBoxesJson
import com.example.data.local.parseChapterHeadingsJson
import com.example.data.local.parsePdfWordBoxesJson
import com.example.engine.applyChapterTextEdit
import com.example.engine.findChapterTextMatchRanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChapterTextEditHelperTest {

    @Test
    fun singleOccurrenceEdit_replacesOnlySelectedSpanAndShiftsDownstreamOffsets() {
        val text = "O gato correu. Outro gato dormiu depois."
        val firstStart = text.indexOf("gato")
        val firstEnd = firstStart + "gato".length
        val secondStart = text.indexOf("gato", startIndex = firstEnd)
        val secondEnd = secondStart + "gato".length
        val chapter = ChapterEntity(
            id = "b1_0",
            bookId = "b1",
            chapterIndex = 0,
            title = "Cap 1",
            contentText = text,
            headingsJson = encodeChapterHeadingsJson(listOf(ChapterHeading("Fim", secondStart, 2))),
            pdfWordBoxesJson = encodePdfWordBoxesJson(
                listOf(
                    PdfWordBox("gato", 0.1f, 0.1f, 0.2f, 0.15f, firstStart, firstEnd),
                    PdfWordBox("gato", 0.3f, 0.2f, 0.4f, 0.25f, secondStart, secondEnd)
                )
            )
        )
        val downstreamHl = HighlightEntity(
            id = "hl1",
            bookId = "b1",
            bookTitle = "Livro",
            chapterIndex = 0,
            chapterTitle = "Cap 1",
            startOffset = secondStart,
            endOffset = secondEnd,
            selectedText = "gato",
            noteText = "",
            colorKey = "AMBER"
        )

        val result = applyChapterTextEdit(
            chapter = chapter,
            highlights = listOf(downstreamHl),
            startOffset = firstStart,
            endOffset = firstEnd,
            replacement = "cachorro",
            applyToAllOccurrences = false
        )

        assertNotNull(result)
        result!!
        assertEquals("O cachorro correu. Outro gato dormiu depois.", result.updatedChapter.contentText)
        assertEquals(1, result.occurrenceCount)

        val newSecondStart = result.updatedChapter.contentText.indexOf("gato")
        assertEquals(1, result.updatedHighlights.size)
        assertEquals(newSecondStart, result.updatedHighlights.first().startOffset)
        assertEquals("gato", result.updatedHighlights.first().selectedText)

        val headings = parseChapterHeadingsJson(result.updatedChapter.headingsJson)
        assertEquals(newSecondStart, headings.first().charOffset)

        val boxes = parsePdfWordBoxesJson(result.updatedChapter.pdfWordBoxesJson)
        assertEquals(2, boxes.size)
        assertEquals("cachorro", boxes[0].text)
        assertEquals("gato", boxes[1].text)
        assertEquals(newSecondStart, boxes[1].chapterCharStart)
    }

    @Test
    fun singleOccurrenceRemoval_removesAdjacentSpaceAndContainedHighlight() {
        val text = "Texto com erro aqui e depois mais texto."
        val errStart = text.indexOf("erro")
        val errEnd = errStart + "erro".length
        val afterStart = text.indexOf("depois")
        val afterEnd = afterStart + "depois".length
        val chapter = ChapterEntity(
            id = "b1_0",
            bookId = "b1",
            chapterIndex = 0,
            title = "Cap 1",
            contentText = text
        )
        val removedHl = HighlightEntity(
            id = "hl_removed",
            bookId = "b1",
            bookTitle = "Livro",
            chapterIndex = 0,
            chapterTitle = "Cap 1",
            startOffset = errStart,
            endOffset = errEnd,
            selectedText = "erro",
            noteText = "",
            colorKey = "ROSE"
        )
        val laterHl = HighlightEntity(
            id = "hl_later",
            bookId = "b1",
            bookTitle = "Livro",
            chapterIndex = 0,
            chapterTitle = "Cap 1",
            startOffset = afterStart,
            endOffset = afterEnd,
            selectedText = "depois",
            noteText = "",
            colorKey = "CYAN"
        )

        val result = applyChapterTextEdit(
            chapter = chapter,
            highlights = listOf(removedHl, laterHl),
            startOffset = errStart,
            endOffset = errEnd,
            replacement = "",
            applyToAllOccurrences = false
        )

        assertNotNull(result)
        result!!
        assertEquals("Texto com aqui e depois mais texto.", result.updatedChapter.contentText)
        assertEquals(listOf("hl_removed"), result.removedHighlightIds)
        assertEquals(1, result.updatedHighlights.size)
        val expectedLaterStart = result.updatedChapter.contentText.indexOf("depois")
        assertEquals(expectedLaterStart, result.updatedHighlights.first().startOffset)
        assertEquals("depois", result.updatedHighlights.first().selectedText)
    }

    @Test
    fun chapterWideEdit_respectsWholeWordBoundariesForSingleWord() {
        val text = "O desenvolvimento de ideias e de projetos avançou."
        val firstDeStart = text.indexOf(" de ") + 1
        val firstDeEnd = firstDeStart + 2
        val matches = findChapterTextMatchRanges(text, "de")
        assertEquals(2, matches.size)

        val chapter = ChapterEntity(
            id = "b1_0",
            bookId = "b1",
            chapterIndex = 0,
            title = "Cap 1",
            contentText = text
        )
        val result = applyChapterTextEdit(
            chapter = chapter,
            highlights = emptyList(),
            startOffset = firstDeStart,
            endOffset = firstDeEnd,
            replacement = "sobre",
            applyToAllOccurrences = true
        )

        assertNotNull(result)
        result!!
        assertEquals(2, result.occurrenceCount)
        assertEquals("O desenvolvimento sobre ideias e sobre projetos avançou.", result.updatedChapter.contentText)
        assertTrue(result.updatedChapter.contentText.contains("desenvolvimento"))
    }

    @Test
    fun translatedTextEdit_updatesOnlyTranslatedTextLeavingOriginalUntouched() {
        val chapter = ChapterEntity(
            id = "b1_0",
            bookId = "b1",
            chapterIndex = 0,
            title = "Cap 1",
            contentText = "Original English sentence.",
            translatedText = "Frase original errada em português.",
            translatedLanguage = "pt"
        )
        val errStart = chapter.translatedText!!.indexOf("errada")
        val errEnd = errStart + "errada".length

        val result = applyChapterTextEdit(
            chapter = chapter,
            highlights = emptyList(),
            startOffset = errStart,
            endOffset = errEnd,
            replacement = "corrigida",
            applyToAllOccurrences = false,
            editTranslatedText = true
        )

        assertNotNull(result)
        result!!
        assertEquals("Original English sentence.", result.updatedChapter.contentText)
        assertEquals("Frase original corrigida em português.", result.updatedChapter.translatedText)
    }
}
