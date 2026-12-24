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
        if (items.size < 2) {
            items.forEach { onAssignedSide?.invoke(it.payload, 0) }
            return items.map { it.payload }
        }
        val minX = items.minOf { it.left }
        val maxX = items.maxOf { it.right }
        val contentSpan = (maxX - minX).coerceAtLeast(pageWidth * 0.4f)
        val sortedHeights = items.map { it.height.coerceAtLeast(4f) }.sorted()
        val medianH = sortedHeights[sortedHeights.size / 2].coerceIn(6f, 40f)
        val minGutterWidth = max(6f, medianH * 0.55f)
        val minHorizontalGap = max(8f, medianH * 0.90f)
        val xPad = minOf(1.5f, minGutterWidth * 0.2f)

        val result = ArrayList<T>(items.size)
        var nextSideId = 1

        fun emitInRowOrder(region: List<TwoColumnSpanItem<T>>, side: Int) {
            val sorted = region.sortedWith(compareBy<TwoColumnSpanItem<T>> { it.top }.thenBy { it.left })
            for (item in sorted) {
                onAssignedSide?.invoke(item.payload, side)
                result.add(item.payload)
            }
        }

        fun distinctRowCount(region: List<TwoColumnSpanItem<T>>): Int {
            val step = max(6f, medianH * 0.7f)
            return region.map { (((it.top + it.bottom) * 0.5f) / step).toInt() }.distinct().size
        }

        fun groupIntoRows(region: List<TwoColumnSpanItem<T>>): List<List<TwoColumnSpanItem<T>>> {
            val sortedByY = region.sortedWith(compareBy<TwoColumnSpanItem<T>> { it.top }.thenBy { it.left })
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
            return yRows
        }

        /**
         * Finds clean vertical whitespace cuts splitting `region` into >= 2 columns.
         * Returns sorted list of column buckets left-to-right when a valid multi-column split exists.
         */
        fun tryVerticalCut(region: List<TwoColumnSpanItem<T>>): List<List<TwoColumnSpanItem<T>>>? {
            if (region.size < 4) return null
            val rMinX = region.minOf { it.left }
            val rMaxX = region.maxOf { it.right }
            val rSpan = rMaxX - rMinX
            if (rSpan < contentSpan * 0.28f) return null

            // Merge X-intervals of items in this region to locate true full-height empty gutters
            val intervals = region
                .map { (it.left - xPad) to (it.right + xPad) }
                .sortedBy { it.first }
            val merged = mutableListOf<Pair<Float, Float>>()
            for (iv in intervals) {
                val last = merged.lastOrNull()
                if (last == null || iv.first > last.second) {
                    merged.add(iv)
                } else if (iv.second > last.second) {
                    merged[merged.lastIndex] = last.first to iv.second
                }
            }
            if (merged.size < 2) return null

            val cuts = mutableListOf<Float>()
            for (i in 0 until merged.lastIndex) {
                val gap = merged[i + 1].first - merged[i].second
                if (gap >= minGutterWidth) {
                    cuts.add((merged[i].second + merged[i + 1].first) * 0.5f)
                }
            }
            if (cuts.isEmpty()) return null

            // Bucket items into columns separated by the detected gutters
            val buckets = Array(cuts.size + 1) { mutableListOf<TwoColumnSpanItem<T>>() }
            for (item in region) {
                val mid = (item.left + item.right) * 0.5f
                var idx = 0
                while (idx < cuts.size && mid > cuts[idx]) idx++
                buckets[idx].add(item)
            }
            val nonEmpty = buckets.filter { it.isNotEmpty() }
            if (nonEmpty.size < 2) return null

            // Require at least two adjacent columns to hold multi-line content with vertical overlap
            var validPair = false
            for (i in 0 until nonEmpty.lastIndex) {
                val a = nonEmpty[i]
                val b = nonEmpty[i + 1]
                val rowsA = distinctRowCount(a)
                val rowsB = distinctRowCount(b)
                val overlapY = minOf(a.maxOf { it.bottom }, b.maxOf { it.bottom }) >
                    maxOf(a.minOf { it.top }, b.minOf { it.top })
                if (rowsA >= 2 && rowsB >= 2 && overlapY) {
                    validPair = true
                    break
                }
            }
            return if (validPair) nonEmpty else null
        }

        /**
         * Handles textbook pages where a callout box or wrapped figure slightly shifts the column gutter
         * between vertical bands (e.g., upper gutter at 51% and lower gutter at 56%).
         * Accepts a split only when every row cleanly separates around the anchor gutter with no crossing items.
         */
        fun tryFlexVerticalCut(region: List<TwoColumnSpanItem<T>>): List<List<TwoColumnSpanItem<T>>>? {
            if (region.size < 6) return null
            val rMinX = region.minOf { it.left }
            val rMaxX = region.maxOf { it.right }
            val rSpan = rMaxX - rMinX
            if (rSpan < contentSpan * 0.55f) return null

            val yRows = groupIntoRows(region)
            if (yRows.size < 4) return null

            val bandTol = rSpan * 0.10f
            val flexMinGap = max(4f, medianH * 0.45f)
            var bestLeft: List<TwoColumnSpanItem<T>>? = null
            var bestRight: List<TwoColumnSpanItem<T>>? = null
            var bestDualRows = 0
            var bestShiftSum = Float.MAX_VALUE

            for (stepIdx in 0..25) {
                val anchor = rMinX + rSpan * (0.25f + stepIdx * 0.02f)
                val leftAcc = mutableListOf<TwoColumnSpanItem<T>>()
                val rightAcc = mutableListOf<TwoColumnSpanItem<T>>()
                var dualRows = 0
                var shiftSum = 0f
                var valid = true

                for (row in yRows) {
                    val sorted = row.sortedBy { it.left }
                    if (sorted.size == 1) {
                        val single = sorted[0]
                        val fitsLeft = single.right <= anchor + bandTol
                        val fitsRight = single.left >= anchor - bandTol
                        when {
                            fitsLeft && fitsRight -> {
                                if ((single.left + single.right) * 0.5f < anchor) leftAcc.add(single)
                                else rightAcc.add(single)
                            }
                            fitsLeft -> leftAcc.add(single)
                            fitsRight -> rightAcc.add(single)
                            else -> {
                                valid = false
                                break
                            }
                        }
                        continue
                    }
                    // Find a gap in this row closest to `anchor` and within `bandTol`
                    var splitIdx = -1
                    var bestDist = Float.MAX_VALUE
                    var runningMaxRight = sorted[0].right
                    for (k in 0 until sorted.lastIndex) {
                        if (sorted[k].right > runningMaxRight) runningMaxRight = sorted[k].right
                        val gapLeft = runningMaxRight
                        val gapRight = sorted[k + 1].left
                        val gap = gapRight - gapLeft
                        if (gap >= flexMinGap) {
                            val dist = when {
                                anchor < gapLeft -> gapLeft - anchor
                                anchor > gapRight -> anchor - gapRight
                                else -> 0f
                            }
                            if (dist <= bandTol && dist < bestDist) {
                                bestDist = dist
                                splitIdx = k
                            }
                        }
                    }
                    if (splitIdx < 0) {
                        // Single-side row (e.g., all segments sit on left or all on right)
                        val rowRight = sorted.maxOf { it.right }
                        val rowLeft = sorted.minOf { it.left }
                        val fitsLeft = rowRight <= anchor + bandTol
                        val fitsRight = rowLeft >= anchor - bandTol
                        when {
                            fitsLeft && fitsRight -> {
                                if ((rowLeft + rowRight) * 0.5f < anchor) leftAcc.addAll(sorted)
                                else rightAcc.addAll(sorted)
                            }
                            fitsLeft -> leftAcc.addAll(sorted)
                            fitsRight -> rightAcc.addAll(sorted)
                            else -> {
                                valid = false
                                break
                            }
                        }
                    } else {
                        for (k in 0..splitIdx) leftAcc.add(sorted[k])
                        for (k in (splitIdx + 1) until sorted.size) rightAcc.add(sorted[k])
                        dualRows++
                        shiftSum += bestDist
                    }
                }

                if (!valid || dualRows < 3 || leftAcc.size < 2 || rightAcc.size < 2) continue
                val rowsL = distinctRowCount(leftAcc)
                val rowsR = distinctRowCount(rightAcc)
                val overlapY = minOf(leftAcc.maxOf { it.bottom }, rightAcc.maxOf { it.bottom }) >
                    maxOf(leftAcc.minOf { it.top }, rightAcc.minOf { it.top })
                if (rowsL >= 2 && rowsR >= 2 && overlapY) {
                    if (dualRows > bestDualRows || (dualRows == bestDualRows && shiftSum < bestShiftSum)) {
                        bestDualRows = dualRows
                        bestShiftSum = shiftSum
                        bestLeft = leftAcc
                        bestRight = rightAcc
                    }
                }
            }
            return if (bestLeft != null && bestRight != null) listOf(bestLeft, bestRight) else null
        }

        /**
         * Finds clean horizontal whitespace cuts splitting `region` into stacked vertical bands.
         */
        fun tryHorizontalCut(region: List<TwoColumnSpanItem<T>>): List<List<TwoColumnSpanItem<T>>>? {
            if (region.size < 2) return null
            val sorted = region.sortedWith(compareBy<TwoColumnSpanItem<T>> { it.top }.thenBy { it.left })
            val bands = mutableListOf<MutableList<TwoColumnSpanItem<T>>>()
            var curBand = mutableListOf(sorted[0])
            var curMaxBottom = sorted[0].bottom
            for (i in 1 until sorted.size) {
                val item = sorted[i]
                if (item.top - curMaxBottom >= minHorizontalGap) {
                    bands.add(curBand)
                    curBand = mutableListOf(item)
                    curMaxBottom = item.bottom
                } else {
                    curBand.add(item)
                    if (item.bottom > curMaxBottom) curMaxBottom = item.bottom
                }
            }
            bands.add(curBand)
            return bands.takeIf { it.size >= 2 }
        }

        /**
         * Splits a region into Y-bands separated by items that span across the dominant column gutter,
         * used only when full-height vertical and horizontal whitespace cuts cannot separate columns.
         */
        fun trySpanRowSplit(region: List<TwoColumnSpanItem<T>>): List<List<TwoColumnSpanItem<T>>>? {
            if (region.size < 4) return null
            val yRows = groupIntoRows(region)
            if (yRows.size < 2) return null

            val rMinX = region.minOf { it.left }
            val rMaxX = region.maxOf { it.right }
            val rSpan = (rMaxX - rMinX).coerceAtLeast(1f)
            val spanThreshold = rSpan * 0.60f

            val hasWideRow = yRows.any { row -> row.any { (it.right - it.left) >= spanThreshold } }
            if (!hasWideRow) return null

            val groups = mutableListOf<MutableList<TwoColumnSpanItem<T>>>()
            var acc = mutableListOf<TwoColumnSpanItem<T>>()
            for (row in yRows) {
                val isWide = row.any { (it.right - it.left) >= spanThreshold }
                if (isWide) {
                    if (acc.isNotEmpty()) {
                        groups.add(acc)
                        acc = mutableListOf()
                    }
                    groups.add(row.toMutableList())
                } else {
                    acc.addAll(row)
                }
            }
            if (acc.isNotEmpty()) groups.add(acc)
            return groups.takeIf { it.size >= 2 }
        }

        fun solve(region: List<TwoColumnSpanItem<T>>, depth: Int, inheritedSide: Int) {
            if (region.isEmpty()) return
            if (region.size == 1 || depth > 10) {
                emitInRowOrder(region, inheritedSide)
                return
            }

            // 1. Prefer full-height vertical column cut first so columns stay intact even when paragraph gaps align
            val vCols = tryVerticalCut(region)
            if (vCols != null) {
                for (col in vCols) {
                    val colSide = nextSideId++
                    solve(col, depth + 1, colSide)
                }
                return
            }

            // 2. Next try flexible per-row vertical gutter cut (handles callout boxes shifting the gutter slightly)
            val flexCols = tryFlexVerticalCut(region)
            if (flexCols != null) {
                for (col in flexCols) {
                    val colSide = nextSideId++
                    solve(col, depth + 1, colSide)
                }
                return
            }

            // 3. Next try horizontal whitespace cut to isolate headers, footers, callout boxes, and column bands
            val hBands = tryHorizontalCut(region)
            if (hBands != null) {
                for (band in hBands) {
                    val bandHasMultiCol = band.size >= 4 && (tryVerticalCut(band) != null || tryFlexVerticalCut(band) != null)
                    val bandSide = if (bandHasMultiCol) 0 else inheritedSide
                    solve(band, depth + 1, bandSide)
                }
                return
            }

            // 4. Fallback: isolate wide spanning rows (e.g., tightly spaced title/box over multi-column text)
            val spanGroups = trySpanRowSplit(region)
            if (spanGroups != null) {
                for (grp in spanGroups) {
                    solve(grp, depth + 1, 0)
                }
                return
            }

            emitInRowOrder(region, inheritedSide)
        }

        solve(items, depth = 0, inheritedSide = 0)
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
