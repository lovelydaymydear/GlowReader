package com.example.engine

import com.example.data.local.ChapterEntity
import com.example.data.local.ChapterHeading
import com.example.data.local.ChapterMediaBlock
import com.example.data.local.HighlightEntity
import com.example.data.local.PdfWordBox
import com.example.data.local.encodeChapterHeadingsJson
import com.example.data.local.encodeChapterMediaBlocksJson
import com.example.data.local.encodePdfWordBoxesJson
import com.example.data.local.parseChapterHeadingsJson
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.data.local.parsePdfWordBoxesJson

data class ChapterTextEditSpan(
    val origStart: Int,
    val origEnd: Int,
    val replacement: String
)

data class ChapterTextReplacementResult(
    val updatedChapter: ChapterEntity,
    val updatedHighlights: List<HighlightEntity>,
    val removedHighlightIds: List<String>,
    val occurrenceCount: Int
)

private val SINGLE_WORD_REGEX = Regex("""^[\p{L}\p{N}_-]+$""")

private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'

fun findChapterTextMatchRanges(text: String, targetText: String): List<IntRange> {
    if (text.isEmpty() || targetText.isEmpty()) return emptyList()
    val trimSingle = targetText.trim()
    val isSingleWord = trimSingle == targetText && SINGLE_WORD_REGEX.matches(trimSingle)
    val matches = mutableListOf<IntRange>()
    var searchFrom = 0
    while (searchFrom <= text.length - targetText.length) {
        val idx = text.indexOf(targetText, startIndex = searchFrom)
        if (idx < 0) break
        val endExclusive = idx + targetText.length
        val validBoundary = if (isSingleWord) {
            val leftOk = idx == 0 || !isWordChar(text[idx - 1])
            val rightOk = endExclusive >= text.length || !isWordChar(text[endExclusive])
            leftOk && rightOk
        } else {
            true
        }
        if (validBoundary) {
            matches += (idx until endExclusive)
            searchFrom = endExclusive.coerceAtLeast(idx + 1)
        } else {
            searchFrom = idx + 1
        }
    }
    return matches
}

private fun expandDeletionWhitespace(
    text: String,
    start: Int,
    end: Int
): Pair<Int, Int> {
    var effStart = start
    var effEnd = end
    if (effStart > 0 && effEnd < text.length && text[effStart - 1] == ' ' && text[effEnd] == ' ') {
        effEnd += 1
    } else if (effStart == 0 && effEnd < text.length && text[effEnd] == ' ') {
        effEnd += 1
    } else if (effEnd == text.length && effStart > 0 && text[effStart - 1] == ' ') {
        effStart -= 1
    }
    return effStart to effEnd
}

private fun mapOldOffsetToNew(
    oldOffset: Int,
    spans: List<ChapterTextEditSpan>,
    preferAfterEdit: Boolean
): Int {
    var delta = 0
    for (span in spans) {
        if (oldOffset < span.origStart) {
            break
        }
        if (oldOffset >= span.origEnd) {
            delta += span.replacement.length - (span.origEnd - span.origStart)
            continue
        }
        val mapped = span.origStart + delta
        return if (preferAfterEdit) mapped + span.replacement.length else mapped
    }
    return (oldOffset + delta).coerceAtLeast(0)
}

fun applyChapterTextEdit(
    chapter: ChapterEntity,
    highlights: List<HighlightEntity>,
    startOffset: Int,
    endOffset: Int,
    replacement: String,
    applyToAllOccurrences: Boolean = false,
    editTranslatedText: Boolean = false
): ChapterTextReplacementResult? {
    if (editTranslatedText) {
        val translated = chapter.translatedText ?: return null
        val safeStart = startOffset.coerceIn(0, translated.length)
        val safeEnd = endOffset.coerceIn(safeStart, translated.length)
        if (safeEnd <= safeStart) return null
        val selectedSlice = translated.substring(safeStart, safeEnd)
        val rawRanges = if (applyToAllOccurrences) {
            findChapterTextMatchRanges(translated, selectedSlice).ifEmpty { listOf(safeStart until safeEnd) }
        } else {
            listOf(safeStart until safeEnd)
        }
        val spans = rawRanges.map { r ->
            if (replacement.isEmpty()) {
                val (s, e) = expandDeletionWhitespace(translated, r.first, r.last + 1)
                ChapterTextEditSpan(s, e, "")
            } else {
                ChapterTextEditSpan(r.first, r.last + 1, replacement)
            }
        }
        val newTranslated = buildEditedText(translated, spans)
        if (newTranslated == translated) return null
        return ChapterTextReplacementResult(
            updatedChapter = chapter.copy(translatedText = newTranslated),
            updatedHighlights = emptyList(),
            removedHighlightIds = emptyList(),
            occurrenceCount = spans.size
        )
    }

    val content = chapter.contentText
    val safeStart = startOffset.coerceIn(0, content.length)
    val safeEnd = endOffset.coerceIn(safeStart, content.length)
    if (safeEnd <= safeStart) return null

    val selectedSlice = content.substring(safeStart, safeEnd)
    val rawRanges = if (applyToAllOccurrences) {
        findChapterTextMatchRanges(content, selectedSlice).ifEmpty { listOf(safeStart until safeEnd) }
    } else {
        listOf(safeStart until safeEnd)
    }

    val spans = mergeOverlappingSpans(
        rawRanges.map { r ->
            if (replacement.isEmpty()) {
                val (s, e) = expandDeletionWhitespace(content, r.first, r.last + 1)
                ChapterTextEditSpan(s, e, "")
            } else {
                ChapterTextEditSpan(r.first, r.last + 1, replacement)
            }
        }
    )

    val newText = buildEditedText(content, spans)
    if (newText == content) return null

    val remappedHeadings = parseChapterHeadingsJson(chapter.headingsJson).map { h ->
        h.copy(charOffset = mapOldOffsetToNew(h.charOffset, spans, preferAfterEdit = false).coerceIn(0, newText.length))
    }

    val remappedMedia = parseChapterMediaBlocksJson(chapter.mediaBlocksJson).map { m ->
        val newS = mapOldOffsetToNew(m.anchorCharStart, spans, preferAfterEdit = false).coerceIn(0, newText.length)
        val newE = mapOldOffsetToNew(m.anchorCharEnd, spans, preferAfterEdit = true).coerceIn(newS, newText.length)
        m.copy(anchorCharStart = newS, anchorCharEnd = newE)
    }

    val existingWordBoxes = parsePdfWordBoxesJson(chapter.pdfWordBoxesJson)
    val remappedBoxes = if (existingWordBoxes.isEmpty()) {
        emptyList()
    } else {
        remapPdfWordBoxes(existingWordBoxes, spans, newText)
    }

    val updatedHighlights = mutableListOf<HighlightEntity>()
    val removedHighlightIds = mutableListOf<String>()
    highlights.filter { it.chapterIndex == chapter.chapterIndex }.forEach { hl ->
        val newS = mapOldOffsetToNew(hl.startOffset, spans, preferAfterEdit = false).coerceIn(0, newText.length)
        val newE = mapOldOffsetToNew(hl.endOffset, spans, preferAfterEdit = true).coerceIn(newS, newText.length)
        if (newE <= newS) {
            removedHighlightIds += hl.id
        } else if (newS != hl.startOffset || newE != hl.endOffset || touchesAnySpan(hl.startOffset, hl.endOffset, spans)) {
            val updatedSlice = newText.substring(newS, newE).trim()
            if (updatedSlice.isEmpty()) {
                removedHighlightIds += hl.id
            } else {
                updatedHighlights += hl.copy(
                    startOffset = newS,
                    endOffset = newE,
                    selectedText = updatedSlice
                )
            }
        }
    }

    val updatedChapter = chapter.copy(
        contentText = newText,
        headingsJson = encodeChapterHeadingsJson(remappedHeadings),
        mediaBlocksJson = encodeChapterMediaBlocksJson(remappedMedia),
        pdfWordBoxesJson = if (chapter.pdfWordBoxesJson == null) null else encodePdfWordBoxesJson(remappedBoxes),
        audioFilePath = null,
        wordTimingsJson = null
    )

    return ChapterTextReplacementResult(
        updatedChapter = updatedChapter,
        updatedHighlights = updatedHighlights,
        removedHighlightIds = removedHighlightIds,
        occurrenceCount = spans.size
    )
}

private fun mergeOverlappingSpans(raw: List<ChapterTextEditSpan>): List<ChapterTextEditSpan> {
    if (raw.size <= 1) return raw
    val sorted = raw.sortedBy { it.origStart }
    val out = mutableListOf<ChapterTextEditSpan>()
    for (span in sorted) {
        val prev = out.lastOrNull()
        if (prev != null && span.origStart < prev.origEnd) {
            out[out.lastIndex] = ChapterTextEditSpan(
                origStart = prev.origStart,
                origEnd = maxOf(prev.origEnd, span.origEnd),
                replacement = prev.replacement
            )
        } else {
            out += span
        }
    }
    return out
}

private fun buildEditedText(
    source: String,
    spans: List<ChapterTextEditSpan>
): String = buildString(source.length) {
    var cursor = 0
    for (span in spans) {
        if (span.origStart > cursor) {
            append(source, cursor, span.origStart)
        }
        append(span.replacement)
        cursor = span.origEnd
    }
    if (cursor < source.length) {
        append(source, cursor, source.length)
    }
}

private fun touchesAnySpan(start: Int, end: Int, spans: List<ChapterTextEditSpan>): Boolean =
    spans.any { it.origStart < end && it.origEnd > start }

private fun remapPdfWordBoxes(
    boxes: List<PdfWordBox>,
    spans: List<ChapterTextEditSpan>,
    newText: String
): List<PdfWordBox> = buildList(boxes.size) {
    for (box in boxes) {
        val overlappingSpan = spans.firstOrNull { span ->
            box.chapterCharStart >= span.origStart && box.chapterCharEnd <= span.origEnd
        }
        if (overlappingSpan != null && overlappingSpan.replacement.isEmpty()) {
            continue
        }
        val newS = mapOldOffsetToNew(box.chapterCharStart, spans, preferAfterEdit = false).coerceIn(0, newText.length)
        val newE = mapOldOffsetToNew(box.chapterCharEnd, spans, preferAfterEdit = true).coerceIn(newS, newText.length)
        if (newE <= newS) continue
        val slice = newText.substring(newS, newE).trim()
        if (slice.isEmpty()) continue
        val updatedText = if (touchesAnySpan(box.chapterCharStart, box.chapterCharEnd, spans)) slice else box.text
        add(
            box.copy(
                text = updatedText,
                chapterCharStart = newS,
                chapterCharEnd = newE
            )
        )
    }
}
