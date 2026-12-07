package com.example.ui.screens

import com.example.data.local.ChapterEntity
import com.example.data.local.ChapterHeading
import com.example.data.local.ChapterMediaBlock
import com.example.data.local.parseChapterMediaBlocksJson

internal sealed interface ContinuousReaderRow {
    val stableKey: String
    val chapterListIdx: Int
    val chapter: ChapterEntity
    val approxCharOffset: Int

    data class Header(
        override val stableKey: String,
        override val chapterListIdx: Int,
        override val chapter: ChapterEntity
    ) : ContinuousReaderRow {
        override val approxCharOffset: Int get() = 0
    }

    data class TextChunk(
        override val stableKey: String,
        override val chapterListIdx: Int,
        override val chapter: ChapterEntity,
        val fullText: String,
        val isTranslated: Boolean,
        val startOffset: Int,
        val endOffset: Int
    ) : ContinuousReaderRow {
        override val approxCharOffset: Int get() = startOffset
    }

    data class MediaBlockRow(
        override val stableKey: String,
        override val chapterListIdx: Int,
        override val chapter: ChapterEntity,
        val fullText: String,
        val mediaIndex: Int,
        val block: ChapterMediaBlock
    ) : ContinuousReaderRow {
        override val approxCharOffset: Int get() = block.anchorCharStart.coerceAtLeast(0)
    }

    data class Divider(
        override val stableKey: String,
        override val chapterListIdx: Int,
        override val chapter: ChapterEntity
    ) : ContinuousReaderRow {
        override val approxCharOffset: Int get() = chapter.contentText.length
    }
}

internal data class SafeHeadingSpan(
    val start: Int,
    val end: Int,
    val level: Int,
    val applyParagraphStyle: Boolean
)

internal fun buildSafeHeadingSpans(
    text: String,
    headings: List<ChapterHeading>
): List<SafeHeadingSpan> {
    if (text.isEmpty() || headings.isEmpty()) return emptyList()
    val sorted = headings.sortedWith(compareBy<ChapterHeading> { it.charOffset }.thenBy { it.level })
    val out = ArrayList<SafeHeadingSpan>(sorted.size)
    var minNextStart = 0
    for (h in sorted) {
        val hStart = h.charOffset.coerceIn(0, text.length)
        if (hStart < minNextStart || hStart >= text.length) continue
        val nl = text.indexOf('\n', hStart)
        val lineEnd = (if (nl < 0) text.length else nl).coerceIn(hStart, text.length)
        if (lineEnd <= hStart) continue
        val isAtLineStart = hStart == 0 || text[hStart - 1] == '\n'
        out.add(
            SafeHeadingSpan(
                start = hStart,
                end = lineEnd,
                level = h.level,
                applyParagraphStyle = isAtLineStart
            )
        )
        minNextStart = (lineEnd + 1).coerceAtMost(text.length)
    }
    return out
}

internal fun countWordsFast(text: String): Int {
    if (text.isEmpty()) return 0
    var count = 0
    var inWord = false
    for (i in text.indices) {
        if (text[i].isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            inWord = true
            count++
        }
    }
    return count
}

internal fun buildContinuousReaderRows(
    chapters: List<ChapterEntity>,
    showTranslatedChapter: Boolean,
    maxTextChunkChars: Int = 2200,
    mediaProvider: (ChapterEntity) -> List<ChapterMediaBlock> = { parseChapterMediaBlocksJson(it.mediaBlocksJson) }
): List<ContinuousReaderRow> {
    if (chapters.isEmpty()) return emptyList()
    val rows = ArrayList<ContinuousReaderRow>(chapters.size * 3)
    val safeChunkLimit = maxTextChunkChars.coerceAtLeast(400)

    chapters.forEachIndexed { chListIdx, ch ->
        val translated = ch.translatedText
        val isTranslated = showTranslatedChapter && !translated.isNullOrBlank()
        val chText = if (isTranslated) translated.orEmpty() else ch.contentText

        rows.add(
            ContinuousReaderRow.Header(
                stableKey = "hdr_${ch.id}_$chListIdx",
                chapterListIdx = chListIdx,
                chapter = ch
            )
        )

        val mediaBlocks = if (isTranslated) {
            emptyList()
        } else {
            mediaProvider(ch).sortedBy { it.anchorCharStart }
        }

        fun appendSubChunks(sliceStart: Int, sliceEnd: Int) {
            if (sliceEnd <= sliceStart) return
            var cursor = sliceStart
            while (cursor < sliceEnd) {
                val proposedEnd = (cursor + safeChunkLimit).coerceAtMost(sliceEnd)
                var cut = proposedEnd
                if (proposedEnd < sliceEnd) {
                    val doubleBreak = chText.lastIndexOf("\n\n", startIndex = proposedEnd)
                    if (doubleBreak >= cursor + 240) {
                        cut = (doubleBreak + 2).coerceAtMost(sliceEnd)
                    } else {
                        val singleBreak = chText.lastIndexOf('\n', startIndex = proposedEnd)
                        if (singleBreak >= cursor + 240) {
                            cut = (singleBreak + 1).coerceAtMost(sliceEnd)
                        } else {
                            val spaceBreak = chText.lastIndexOf(' ', startIndex = proposedEnd)
                            if (spaceBreak >= cursor + 240) {
                                cut = (spaceBreak + 1).coerceAtMost(sliceEnd)
                            }
                        }
                    }
                }
                if (cut <= cursor) {
                    cut = proposedEnd.coerceAtLeast(cursor + 1).coerceAtMost(sliceEnd)
                }
                var nonBlank = false
                for (k in cursor until cut) {
                    if (!chText[k].isWhitespace()) {
                        nonBlank = true
                        break
                    }
                }
                if (nonBlank) {
                    rows.add(
                        ContinuousReaderRow.TextChunk(
                            stableKey = "txt_${ch.id}_${chListIdx}_${cursor}_$cut",
                            chapterListIdx = chListIdx,
                            chapter = ch,
                            fullText = chText,
                            isTranslated = isTranslated,
                            startOffset = cursor,
                            endOffset = cut
                        )
                    )
                }
                cursor = cut
            }
        }

        if (mediaBlocks.isEmpty()) {
            appendSubChunks(0, chText.length)
        } else {
            var cursor = 0
            mediaBlocks.forEachIndexed { mIdx, block ->
                val bStart = block.anchorCharStart.coerceIn(cursor, chText.length)
                val bEnd = block.anchorCharEnd.coerceIn(bStart, chText.length)
                if (bStart > cursor) {
                    appendSubChunks(cursor, bStart)
                }
                rows.add(
                    ContinuousReaderRow.MediaBlockRow(
                        stableKey = "med_${ch.id}_${chListIdx}_${block.id}_$mIdx",
                        chapterListIdx = chListIdx,
                        chapter = ch,
                        fullText = chText,
                        mediaIndex = mIdx,
                        block = block
                    )
                )
                cursor = bEnd.coerceAtLeast(bStart)
            }
            if (cursor < chText.length) {
                appendSubChunks(cursor, chText.length)
            }
        }

        if (chListIdx < chapters.lastIndex) {
            rows.add(
                ContinuousReaderRow.Divider(
                    stableKey = "div_${ch.id}_$chListIdx",
                    chapterListIdx = chListIdx,
                    chapter = ch
                )
            )
        }
    }
    return rows
}

internal fun findContinuousRowIndexForChapter(
    rows: List<ContinuousReaderRow>,
    chapterIndex: Int,
    charOffset: Int = 0
): Int {
    if (rows.isEmpty()) return 0
    val firstForChapter = rows.indexOfFirst { it.chapter.chapterIndex == chapterIndex }
    val resolvedStart = if (firstForChapter >= 0) {
        firstForChapter
    } else {
        rows.indexOfFirst { it.chapter.chapterIndex >= chapterIndex }
            .takeIf { it >= 0 } ?: rows.lastIndex
    }
    if (charOffset <= 0) return resolvedStart

    var bestIdx = resolvedStart
    for (i in resolvedStart until rows.size) {
        val row = rows[i]
        if (row.chapter.chapterIndex != chapterIndex) break
        when (row) {
            is ContinuousReaderRow.TextChunk -> {
                if (charOffset in row.startOffset until row.endOffset) return i
                if (row.startOffset <= charOffset) bestIdx = i
            }
            is ContinuousReaderRow.MediaBlockRow -> {
                val s = row.block.anchorCharStart
                val e = row.block.anchorCharEnd.coerceAtLeast(s + 1)
                if (charOffset in s until e) return i
                if (s <= charOffset) bestIdx = i
            }
            else -> Unit
        }
    }
    return bestIdx
}

internal fun findContinuousRowIndexForAudio(
    rows: List<ContinuousReaderRow>,
    chapterId: String,
    audioCharOffset: Int?
): Int {
    if (rows.isEmpty()) return -1
    val firstForId = rows.indexOfFirst { it.chapter.id == chapterId }
    if (firstForId < 0) return -1
    if (audioCharOffset == null || audioCharOffset < 0) return firstForId
    var bestIdx = firstForId
    for (i in firstForId until rows.size) {
        val row = rows[i]
        if (row.chapter.id != chapterId) break
        when (row) {
            is ContinuousReaderRow.TextChunk -> {
                if (audioCharOffset in row.startOffset until row.endOffset) return i
                if (row.startOffset <= audioCharOffset) bestIdx = i
            }
            is ContinuousReaderRow.MediaBlockRow -> {
                val s = row.block.anchorCharStart
                val e = row.block.anchorCharEnd.coerceAtLeast(s + 1)
                if (audioCharOffset in s until e) return i
                if (s <= audioCharOffset) bestIdx = i
            }
            else -> Unit
        }
    }
    return bestIdx
}
