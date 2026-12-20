package com.example.ui.screens

internal data class BilingualParagraphPair(
    val index: Int,
    val originalStartOffset: Int,
    val originalEndOffset: Int,
    val originalText: String,
    val translatedText: String
)

private data class IndexedBlockSpan(
    val startOffset: Int,
    val endOffset: Int,
    val text: String
)

/**
 * Aligns original and translated chapter texts into paired paragraph blocks while preserving
 * exact character offsets into [originalText] so highlights, bookmarks, and TTS word/segment
 * highlights map cleanly onto the original paragraphs.
 */
internal fun alignBilingualParagraphs(
    originalText: String,
    translatedText: String,
    originalStartOffset: Int = 0
): List<BilingualParagraphPair> {
    if (originalText.isEmpty()) return emptyList()
    val safeBase = originalStartOffset.coerceIn(0, originalText.length)
    val origBody = originalText.substring(safeBase)
    if (origBody.isBlank()) return emptyList()

    val hasDoubleBreakOrig = origBody.contains(Regex("""\n\s*\n"""))
    val hasDoubleBreakTrans = translatedText.contains(Regex("""\n\s*\n"""))
    val origBlocksByDouble = splitIndexedBlocks(originalText, safeBase, byDoubleNewline = true)
    val transBlocksByDouble = if (translatedText.isBlank()) emptyList() else splitIndexedBlocks(translatedText, 0, byDoubleNewline = true)

    val useSingleNewline = (!hasDoubleBreakOrig && origBody.contains('\n')) ||
        (!hasDoubleBreakTrans && translatedText.contains('\n') && origBlocksByDouble.size != transBlocksByDouble.size)

    val origBlocks = if (useSingleNewline) {
        splitIndexedBlocks(originalText, safeBase, byDoubleNewline = false)
    } else {
        origBlocksByDouble
    }
    if (origBlocks.isEmpty()) return emptyList()

    if (translatedText.isBlank()) {
        return origBlocks.mapIndexed { idx, block ->
            BilingualParagraphPair(
                index = idx,
                originalStartOffset = block.startOffset,
                originalEndOffset = block.endOffset,
                originalText = block.text,
                translatedText = ""
            )
        }
    }

    val transBlocks = if (useSingleNewline) {
        splitIndexedBlocks(translatedText, 0, byDoubleNewline = false)
    } else {
        transBlocksByDouble
    }

    if (transBlocks.isEmpty()) {
        val spanStart = origBlocks.first().startOffset
        val spanEnd = origBlocks.last().endOffset
        return listOf(
            BilingualParagraphPair(
                index = 0,
                originalStartOffset = spanStart,
                originalEndOffset = spanEnd,
                originalText = originalText.substring(spanStart, spanEnd),
                translatedText = translatedText.trim()
            )
        )
    }

    if (origBlocks.size == transBlocks.size) {
        return origBlocks.indices.map { i ->
            val o = origBlocks[i]
            val t = transBlocks[i]
            BilingualParagraphPair(
                index = i,
                originalStartOffset = o.startOffset,
                originalEndOffset = o.endOffset,
                originalText = o.text,
                translatedText = t.text
            )
        }
    }

    if (transBlocks.size > origBlocks.size) {
        val nOrig = origBlocks.size
        val nTrans = transBlocks.size
        return origBlocks.indices.map { i ->
            val o = origBlocks[i]
            val tStart = (i * nTrans) / nOrig
            val tEnd = (((i + 1) * nTrans) / nOrig).coerceAtLeast(tStart + 1).coerceAtMost(nTrans)
            val mergedTrans = transBlocks.subList(tStart, tEnd).joinToString("\n\n") { it.text }
            BilingualParagraphPair(
                index = i,
                originalStartOffset = o.startOffset,
                originalEndOffset = o.endOffset,
                originalText = o.text,
                translatedText = mergedTrans
            )
        }
    }

    // More original blocks than translated blocks: group original blocks proportionally
    // using contiguous substrings of [originalText] so character offsets stay exact.
    val nOrig = origBlocks.size
    val nTrans = transBlocks.size
    return transBlocks.indices.map { tIdx ->
        val oStartIdx = (tIdx * nOrig) / nTrans
        val oEndIdx = (((tIdx + 1) * nOrig) / nTrans).coerceAtLeast(oStartIdx + 1).coerceAtMost(nOrig)
        val spanStart = origBlocks[oStartIdx].startOffset
        val spanEnd = origBlocks[oEndIdx - 1].endOffset
        BilingualParagraphPair(
            index = tIdx,
            originalStartOffset = spanStart,
            originalEndOffset = spanEnd,
            originalText = originalText.substring(spanStart, spanEnd),
            translatedText = transBlocks[tIdx].text
        )
    }
}

private fun splitIndexedBlocks(
    source: String,
    startAt: Int,
    byDoubleNewline: Boolean
): List<IndexedBlockSpan> {
    val safeStart = startAt.coerceIn(0, source.length)
    val sepRegex = if (byDoubleNewline) Regex("""(?:\r?\n[ \t]*){2,}""") else Regex("""\r?\n""")
    val matches = sepRegex.findAll(source, startIndex = safeStart)
    val result = mutableListOf<IndexedBlockSpan>()
    var cursor = safeStart

    fun pushSlice(rawStart: Int, rawEnd: Int) {
        var s = rawStart.coerceIn(safeStart, source.length)
        var e = rawEnd.coerceIn(s, source.length)
        while (s < e && source[s].isWhitespace()) s++
        while (e > s && source[e - 1].isWhitespace()) e--
        if (e > s) {
            result.add(
                IndexedBlockSpan(
                    startOffset = s,
                    endOffset = e,
                    text = source.substring(s, e)
                )
            )
        }
    }

    for (m in matches) {
        pushSlice(cursor, m.range.first)
        cursor = m.range.last + 1
    }
    if (cursor < source.length) {
        pushSlice(cursor, source.length)
    }
    return result
}
