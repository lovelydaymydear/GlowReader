package com.example.engine

import android.graphics.Bitmap
import com.example.data.local.PdfWordBox
import com.example.data.remote.PdfAiStructuredPage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * Offline multi-language OCR engine backed by ML Kit Text Recognition.
 * Accurately recognizes Portuguese, English, Spanish, French, German, and Italian
 * with normalized per-word bounding boxes for PDF highlighting and TTS sync.
 */
object OcrPdfEngine {

    val supportedLanguages = listOf(
        "Português",
        "Inglês",
        "Espanhol",
        "Francês",
        "Alemão",
        "Italiano"
    )

    suspend fun recognizePdfPage(
        bitmap: Bitmap,
        language: String = "Português"
    ): Result<PdfAiStructuredPage> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext Result.failure(IllegalArgumentException("Imagem da página inválida para OCR."))
        }

        runCatching {
            val visionText = recognizeBitmapAsync(bitmap)
            buildStructuredExtract(
                visionText = visionText,
                bitmapWidth = bitmap.width.toFloat().coerceAtLeast(1f),
                bitmapHeight = bitmap.height.toFloat().coerceAtLeast(1f),
                language = language
            )
        }
    }

    private suspend fun recognizeBitmapAsync(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    runCatching { recognizer.close() }
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    runCatching { recognizer.close() }
                    if (cont.isActive) cont.cancel(err)
                }
        }

    private fun buildStructuredExtract(
        visionText: Text,
        bitmapWidth: Float,
        bitmapHeight: Float,
        language: String
    ): PdfAiStructuredPage {
        val rawBlocks = visionText.textBlocks
        if (rawBlocks.isEmpty()) {
            return PdfAiStructuredPage(
                cleanText = "",
                wordBoxes = emptyList()
            )
        }

        val lineEntries = extractSplitOcrLines(rawBlocks, bitmapWidth, bitmapHeight)
        val orderedLines = orderPositionedLinesInTwoColumnFlow(lineEntries, bitmapWidth)

        val textBuilder = StringBuilder()
        val wordBoxes = mutableListOf<PdfWordBox>()
        var prevEntry: OcrLineEntry? = null

        for (entry in orderedLines) {
            if (textBuilder.isNotEmpty() && prevEntry != null) {
                val prev = prevEntry
                val lineHeight = max(prev.heightPx, entry.heightPx).coerceAtLeast(10f)
                val dy = entry.topPx - prev.topPx
                val jumpedColumn = prev.columnSide != entry.columnSide || dy < -lineHeight * 1.8f
                val prevEndsHyphen = prev.endsWithHyphen && entry.startsLowerCase && !jumpedColumn
                val isParagraphBreak = when {
                    prevEndsHyphen -> false
                    jumpedColumn -> {
                        val lastCh = textBuilder.lastOrNull { !it.isWhitespace() }
                        lastCh == null || lastCh in setOf('.', '!', '?', ':', '…', '»', '"', '\'', ')')
                    }
                    entry.blockIndex != prev.blockIndex -> true
                    dy > lineHeight * 1.6f -> true
                    else -> false
                }
                if (prevEndsHyphen && textBuilder.endsWith('\u0000')) {
                    // keep sentinel to strip trailing hyphen right before next word
                } else {
                    if (textBuilder.endsWith('\u0000')) {
                        textBuilder.deleteCharAt(textBuilder.length - 1)
                    }
                    textBuilder.append(if (isParagraphBreak) "\n\n" else "\n")
                }
            }

            val elements = entry.elements
            for ((elemIdx, element) in elements.withIndex()) {
                var token = element.text.trim()
                if (token.isEmpty()) continue

                val isLastOnLine = elemIdx == elements.lastIndex
                val shouldJoinHyphen = isLastOnLine && entry.endsWithHyphen
                if (shouldJoinHyphen) {
                    token = token.dropLast(1)
                }

                if (textBuilder.isNotEmpty()) {
                    val lastCh = textBuilder[textBuilder.length - 1]
                    if (lastCh == '\u0000') {
                        textBuilder.deleteCharAt(textBuilder.length - 1)
                    } else if (lastCh != '\n' && !token.matches(Regex("^[,.;:!?%\\)\\]]$"))) {
                        textBuilder.append(' ')
                    }
                }

                val charStart = textBuilder.length
                textBuilder.append(token)
                val charEnd = textBuilder.length

                val rect = element.boundingBox
                if (rect != null && charEnd > charStart) {
                    val leftNorm = (rect.left / bitmapWidth).coerceIn(0f, 1f)
                    val topNorm = (rect.top / bitmapHeight).coerceIn(0f, 1f)
                    val rightNorm = (max(rect.right, rect.left + 2) / bitmapWidth).coerceIn(leftNorm, 1f)
                    val bottomNorm = (max(rect.bottom, rect.top + 2) / bitmapHeight).coerceIn(topNorm, 1f)
                    wordBoxes.add(
                        PdfWordBox(
                            text = token,
                            leftNorm = leftNorm,
                            topNorm = topNorm,
                            rightNorm = rightNorm,
                            bottomNorm = bottomNorm,
                            chapterCharStart = charStart,
                            chapterCharEnd = charEnd,
                            calibrated = true
                        )
                    )
                }

                if (shouldJoinHyphen) {
                    textBuilder.append('\u0000')
                }
            }
            prevEntry = entry
        }

        val cleaned = textBuilder.toString()
            .replace("\u0000", "")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (cleaned.isBlank()) {
            return PdfAiStructuredPage(cleanText = "", wordBoxes = emptyList())
        }

        val alignedBoxes = alignWordBoxesToCleanedText(wordBoxes, cleaned)
        return PdfAiStructuredPage(
            cleanText = cleaned,
            wordBoxes = alignedBoxes
        )
    }

    private data class OcrLineEntry(
        val blockIndex: Int,
        val elements: List<Text.Element>,
        val leftPx: Float,
        val topPx: Float,
        val rightPx: Float,
        val bottomPx: Float,
        val endsWithHyphen: Boolean,
        val startsLowerCase: Boolean,
        var columnSide: Int = 0
    ) {
        val heightPx: Float get() = (bottomPx - topPx).coerceAtLeast(8f)
    }

    internal data class TwoColumnSpanItem<T>(
        val payload: T,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val height: Float
    )

    internal fun <T> orderRectItemsInTwoColumnFlow(
        items: List<TwoColumnSpanItem<T>>,
        pageWidth: Float,
        onAssignedSide: ((T, Int) -> Unit)? = null
    ): List<T> {
        if (items.size < 2) return items.map { it.payload }
        val minX = items.minOf { it.left }
        val maxX = items.maxOf { it.right }
        val contentSpan = (maxX - minX).coerceAtLeast(pageWidth * 0.4f)
        val sortedByY = items.sortedWith(compareBy<TwoColumnSpanItem<T>> { it.top }.thenBy { it.left })

        // Group into horizontal Y-rows so items sharing a row are evaluated together against candidate gutters.
        val yRows = mutableListOf<MutableList<TwoColumnSpanItem<T>>>()
        for (item in sortedByY) {
            val prevRow = yRows.lastOrNull()
            val tol = max(6f, item.height * 0.55f)
            if (prevRow != null) {
                val prevMidY = prevRow.map { (it.top + it.bottom) * 0.5f }.average().toFloat()
                val curMidY = (item.top + item.bottom) * 0.5f
                if (kotlin.math.abs(curMidY - prevMidY) <= tol) {
                    prevRow.add(item)
                    continue
                }
            }
            yRows.add(mutableListOf(item))
        }

        // Find the best vertical gutter in 38%..62% of the content width
        val midPage = pageWidth * 0.5f
        val candidates = (0..12).map { i -> minX + contentSpan * (0.38f + i * 0.02f) } + listOf(midPage)
        var bestGutter = midPage
        var bestScore = Int.MIN_VALUE
        var bestDualRows = 0
        for (g in candidates) {
            val margin = max(4f, contentSpan * 0.01f)
            var dualRows = 0
            var cleanItems = 0
            var crossPenalty = 0
            for (row in yRows) {
                val hasLeft = row.any { it.right <= g + margin }
                val hasRight = row.any { it.left >= g - margin }
                val crosses = row.count { it.left < g - margin && it.right > g + margin }
                if (hasLeft && hasRight && crosses == 0) {
                    dualRows++
                }
                cleanItems += row.count { it.right <= g + margin || it.left >= g - margin }
                crossPenalty += crosses
            }
            val score = dualRows * 6 + cleanItems - crossPenalty * 2
            if (score > bestScore || (score == bestScore && dualRows > bestDualRows)) {
                bestScore = score
                bestGutter = g
                bestDualRows = dualRows
            }
        }

        if (bestDualRows < 2) {
            return sortedByY.map { it.payload }
        }

        val margin = max(4f, contentSpan * 0.01f)
        val result = mutableListOf<T>()
        val bandRows = mutableListOf<List<TwoColumnSpanItem<T>>>()

        fun flushBand() {
            if (bandRows.isEmpty()) return
            val allInBand = bandRows.flatten()
            val leftItems = allInBand.filter { it.right <= bestGutter + margin }
            val rightItems = allInBand.filter { it.left >= bestGutter - margin && it !in leftItems }
            val distinctLeftRows = leftItems.map { ((it.top + it.bottom) * 0.5f / max(8f, it.height * 0.7f)).toInt() }.distinct().size
            val distinctRightRows = rightItems.map { ((it.top + it.bottom) * 0.5f / max(8f, it.height * 0.7f)).toInt() }.distinct().size
            val leftMinY = leftItems.minOfOrNull { it.top } ?: Float.MAX_VALUE
            val leftMaxY = leftItems.maxOfOrNull { it.bottom } ?: Float.MIN_VALUE
            val rightMinY = rightItems.minOfOrNull { it.top } ?: Float.MAX_VALUE
            val rightMaxY = rightItems.maxOfOrNull { it.bottom } ?: Float.MIN_VALUE
            val overlapY = minOf(leftMaxY, rightMaxY) > maxOf(leftMinY, rightMinY)

            if (distinctLeftRows >= 2 && distinctRightRows >= 2 && overlapY) {
                leftItems.sortedWith(compareBy<TwoColumnSpanItem<T>> { it.top }.thenBy { it.left }).forEach {
                    onAssignedSide?.invoke(it.payload, 1)
                    result.add(it.payload)
                }
                rightItems.sortedWith(compareBy<TwoColumnSpanItem<T>> { it.top }.thenBy { it.left }).forEach {
                    onAssignedSide?.invoke(it.payload, 2)
                    result.add(it.payload)
                }
            } else {
                bandRows.forEach { row ->
                    row.sortedBy { it.left }.forEach {
                        onAssignedSide?.invoke(it.payload, 0)
                        result.add(it.payload)
                    }
                }
            }
            bandRows.clear()
        }

        for (row in yRows) {
            val hasCrossing = row.any { it.left < bestGutter - margin && it.right > bestGutter + margin }
            if (hasCrossing) {
                flushBand()
                row.sortedBy { it.left }.forEach {
                    onAssignedSide?.invoke(it.payload, 0)
                    result.add(it.payload)
                }
            } else {
                bandRows.add(row)
            }
        }
        flushBand()
        return result
    }

    private fun extractSplitOcrLines(
        blocks: List<Text.TextBlock>,
        pageWidth: Float,
        pageHeight: Float
    ): List<OcrLineEntry> {
        val entries = mutableListOf<OcrLineEntry>()
        val midX = pageWidth * 0.5f
        for ((blockIdx, block) in blocks.withIndex()) {
            for (line in block.lines) {
                val sortedElems = line.elements
                    .filter { it.text.isNotBlank() && it.boundingBox != null }
                    .sortedBy { it.boundingBox!!.left }
                if (sortedElems.isEmpty()) continue
                val lineBox = line.boundingBox
                val lineH = ((lineBox?.bottom ?: 0) - (lineBox?.top ?: 0)).toFloat().coerceAtLeast(10f)
                val gutterSplitGap = max(pageWidth * 0.035f, lineH * 1.9f)

                val subLines = mutableListOf<MutableList<Text.Element>>()
                for (elem in sortedElems) {
                    val curGroup = subLines.lastOrNull()
                    if (curGroup == null) {
                        subLines.add(mutableListOf(elem))
                    } else {
                        val prevRight = curGroup.last().boundingBox!!.right.toFloat()
                        val curLeft = elem.boundingBox!!.left.toFloat()
                        val gap = curLeft - prevRight
                        val crossesMid = prevRight <= midX + pageWidth * 0.08f && curLeft >= midX - pageWidth * 0.08f
                        if (gap > gutterSplitGap && crossesMid) {
                            subLines.add(mutableListOf(elem))
                        } else {
                            curGroup.add(elem)
                        }
                    }
                }

                for (sub in subLines) {
                    val l = sub.minOf { it.boundingBox!!.left }.toFloat()
                    val t = sub.minOf { it.boundingBox!!.top }.toFloat()
                    val r = sub.maxOf { it.boundingBox!!.right }.toFloat()
                    val b = sub.maxOf { it.boundingBox!!.bottom }.toFloat()
                    val lastText = sub.last().text.trim()
                    val endsHyphen = lastText.length >= 2 && (lastText.endsWith("-") || lastText.endsWith("\u00AD"))
                    val firstChar = sub.first().text.trim().firstOrNull()
                    entries.add(
                        OcrLineEntry(
                            blockIndex = blockIdx,
                            elements = sub,
                            leftPx = l,
                            topPx = t.coerceIn(0f, pageHeight),
                            rightPx = r,
                            bottomPx = b.coerceIn(t, pageHeight),
                            endsWithHyphen = endsHyphen,
                            startsLowerCase = firstChar?.isLowerCase() == true
                        )
                    )
                }
            }
        }
        return entries
    }

    private fun orderPositionedLinesInTwoColumnFlow(
        lines: List<OcrLineEntry>,
        pageWidth: Float
    ): List<OcrLineEntry> {
        val wrapped = lines.map { entry ->
            TwoColumnSpanItem(
                payload = entry,
                left = entry.leftPx,
                top = entry.topPx,
                right = entry.rightPx,
                bottom = entry.bottomPx,
                height = entry.heightPx
            )
        }
        return orderRectItemsInTwoColumnFlow(wrapped, pageWidth) { entry, side ->
            entry.columnSide = side
        }
    }

    private val ALIGN_WORD_REGEX = Regex("""[\p{L}\p{N}]+(?:['’\-\u2010\u2011][\p{L}\p{N}]+)*""")

    fun isScannedPlaceholderText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.contains("(digitalizada ou sem camada de texto)", ignoreCase = true)) return true
        return trimmed.length < 48 && Regex("^Página\\s+\\d+\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
    }

    fun needsPdfBoxCalibration(boxes: List<PdfWordBox>, chapterText: String): Boolean {
        val trimmed = chapterText.trim()
        if (trimmed.isEmpty() || isScannedPlaceholderText(trimmed)) return false
        if (boxes.isEmpty()) return true
        if (boxes.any { !it.calibrated || it.needsOcrUpgrade }) return true

        val allExpectedWords = ALIGN_WORD_REGEX.findAll(trimmed).toList()
        if (allExpectedWords.size < 3) return false
        if (boxes.size < (allExpectedWords.size * 0.78f).toInt().coerceAtLeast(2)) return true

        val sampleBoxes = if (boxes.size <= 60) boxes else {
            val step = (boxes.size / 60).coerceAtLeast(1)
            boxes.filterIndexed { idx, _ -> idx % step == 0 }.take(60)
        }
        var validCount = 0
        for (b in sampleBoxes) {
            if (b.rightNorm <= b.leftNorm || b.bottomNorm <= b.topNorm) continue
            if (b.chapterCharStart < 0 || b.chapterCharEnd > chapterText.length || b.chapterCharEnd <= b.chapterCharStart) {
                continue
            }
            val sliceNorm = normalizeForBoxAlignment(chapterText.substring(b.chapterCharStart, b.chapterCharEnd))
            val boxNorm = normalizeForBoxAlignment(b.text)
            if (boxNorm.isEmpty() || sliceNorm == boxNorm || (boxNorm.length >= 3 && (sliceNorm.startsWith(boxNorm) || boxNorm.startsWith(sliceNorm)))) {
                validCount++
            }
        }
        return validCount.toFloat() / sampleBoxes.size.coerceAtLeast(1) < 0.85f
    }

    fun alignOcrBoxesToChapterText(
        boxes: List<PdfWordBox>,
        chapterText: String,
        markCalibrated: Boolean = true
    ): List<PdfWordBox> {
        if (boxes.isEmpty() || chapterText.isEmpty()) return emptyList()
        val rawAlignMatches = ALIGN_WORD_REGEX.findAll(chapterText).toList()
        if (rawAlignMatches.isEmpty()) return alignWordBoxesToCleanedText(boxes, chapterText, markCalibrated)

        val tokenNorms = rawAlignMatches.map { normalizeForBoxAlignment(it.value) }
        val boxNorms = boxes.map { normalizeForBoxAlignment(it.text) }
        var tokenCursor = 0
        var lastMatchedTokenIdx = -1
        var lastMatchedNorm = ""
        val aligned = ArrayList<PdfWordBox>(boxes.size)

        fun nextNonEmptyBoxNorm(fromIdx: Int): String? {
            for (k in fromIdx until boxNorms.size) {
                if (boxNorms[k].isNotEmpty()) return boxNorms[k]
            }
            return null
        }

        for (i in boxes.indices) {
            val box = boxes[i]
            val boxNorm = boxNorms[i]
            if (boxNorm.isEmpty()) continue

            // Continuation piece of a line-break hyphenated word (e.g. "estraté-" + "gias" -> "estratégias").
            val nextTokenMatchesExactly = tokenCursor <= rawAlignMatches.lastIndex && tokenNorms[tokenCursor] == boxNorm
            if (lastMatchedTokenIdx >= 0 &&
                !nextTokenMatchesExactly &&
                boxNorm.length >= 2 &&
                lastMatchedNorm.length > boxNorm.length &&
                lastMatchedNorm.endsWith(boxNorm)
            ) {
                val range = rawAlignMatches[lastMatchedTokenIdx].range
                aligned.add(
                    box.copy(
                        chapterCharStart = range.first,
                        chapterCharEnd = (range.last + 1).coerceAtMost(chapterText.length),
                        calibrated = markCalibrated,
                        needsOcrUpgrade = !markCalibrated
                    )
                )
                continue
            }

            var matchedIdx = -1
            val nearMax = minOf(tokenCursor + 6, rawAlignMatches.lastIndex)
            for (probe in tokenCursor..nearMax) {
                val tNorm = tokenNorms[probe]
                val safePrefixMatch = tNorm.length >= 4 && boxNorm.length >= 4 &&
                    minOf(tNorm.length, boxNorm.length) * 10 >= maxOf(tNorm.length, boxNorm.length) * 5 &&
                    (tNorm.startsWith(boxNorm) || boxNorm.startsWith(tNorm))
                if (tNorm == boxNorm || safePrefixMatch) {
                    matchedIdx = probe
                    break
                }
            }
            if (matchedIdx < 0 && tokenCursor <= nearMax) {
                for (probe in tokenCursor..nearMax) {
                    val tNorm = tokenNorms[probe]
                    if (boxNorm.length >= 5 && tNorm.length >= 5 && (tNorm.contains(boxNorm) || boxNorm.contains(tNorm))) {
                        matchedIdx = probe
                        break
                    }
                }
            }
            // Recovery lookahead when an unindexed embedded figure/table was skipped by native text extraction
            if (matchedIdx < 0 && nearMax + 1 <= rawAlignMatches.lastIndex) {
                val farMax = minOf(tokenCursor + 36, rawAlignMatches.lastIndex)
                val nextBoxNorm = nextNonEmptyBoxNorm(i + 1)
                for (probe in (nearMax + 1)..farMax) {
                    val tNorm = tokenNorms[probe]
                    val exactMatch = tNorm == boxNorm && boxNorm.length >= 2
                    val nextAnchorMatches = nextBoxNorm != null &&
                        probe + 1 <= rawAlignMatches.lastIndex &&
                        tokenNorms[probe + 1] == nextBoxNorm
                    if (exactMatch && (boxNorm.length >= 7 || nextAnchorMatches)) {
                        matchedIdx = probe
                        break
                    }
                }
            }

            if (matchedIdx >= 0) {
                val range = rawAlignMatches[matchedIdx].range
                aligned.add(
                    box.copy(
                        chapterCharStart = range.first,
                        chapterCharEnd = (range.last + 1).coerceAtMost(chapterText.length),
                        calibrated = markCalibrated,
                        needsOcrUpgrade = !markCalibrated
                    )
                )
                lastMatchedTokenIdx = matchedIdx
                lastMatchedNorm = tokenNorms[matchedIdx]
                tokenCursor = matchedIdx + 1
            }
            // NOTE: Unmatched boxes (e.g., OCR words inside an embedded figure/table bitmap not present in chapterText)
            // are intentionally omitted instead of retaining raw uncalibrated offsets that collide with body text.
        }
        return aligned
    }

    internal fun normalizeForBoxAlignment(raw: String): String {
        val decomposed = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt() && ch.isLetterOrDigit()) {
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }

    internal fun boxMatchesExpectedSlice(boxText: String, chapterText: String, startOffset: Int, endOffset: Int): Boolean {
        if (chapterText.isEmpty() || startOffset < 0 || endOffset > chapterText.length || endOffset <= startOffset) {
            return true
        }
        val boxNorm = normalizeForBoxAlignment(boxText)
        if (boxNorm.isEmpty()) return true
        val safeS = (startOffset - 2).coerceAtLeast(0)
        val safeE = (endOffset + 2).coerceAtMost(chapterText.length)
        val sliceNorm = normalizeForBoxAlignment(chapterText.substring(safeS, safeE))
        if (sliceNorm.isEmpty()) return true
        if (sliceNorm == boxNorm || sliceNorm.contains(boxNorm) || boxNorm.contains(sliceNorm)) return true
        val strictSlice = normalizeForBoxAlignment(chapterText.substring(startOffset, endOffset))
        if (strictSlice.length >= 2 && boxNorm.length >= 2) {
            if (strictSlice.startsWith(boxNorm) || boxNorm.startsWith(strictSlice)) return true
        }
        return false
    }

    private fun alignWordBoxesToCleanedText(
        boxes: List<PdfWordBox>,
        cleanedText: String,
        markCalibrated: Boolean = true
    ): List<PdfWordBox> {
        if (boxes.isEmpty()) return emptyList()
        var cursor = 0
        return boxes.map { box ->
            val maxLook = minOf(cursor + 12, cleanedText.length)
            val idx = cleanedText.indexOf(box.text, startIndex = cursor)
            if (idx in cursor..maxLook) {
                cursor = (idx + box.text.length).coerceAtMost(cleanedText.length)
                box.copy(
                    chapterCharStart = idx,
                    chapterCharEnd = cursor,
                    calibrated = markCalibrated,
                    needsOcrUpgrade = !markCalibrated
                )
            } else {
                val safeStart = box.chapterCharStart.coerceIn(0, cleanedText.length)
                val safeEnd = box.chapterCharEnd.coerceIn(safeStart, cleanedText.length)
                cursor = safeEnd
                box.copy(
                    chapterCharStart = safeStart,
                    chapterCharEnd = safeEnd,
                    calibrated = markCalibrated,
                    needsOcrUpgrade = !markCalibrated
                )
            }
        }
    }
}
