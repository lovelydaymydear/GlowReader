package com.example.engine

import com.example.data.local.PdfWordBox
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class ExtractedPdfPage(
    val pageIndex: Int,
    val cleanText: String,
    val wordBoxes: List<PdfWordBox>,
    val hasImageObjects: Boolean
)

/**
 * Pure-Kotlin PDF content & layout extractor supporting:
 * - Indirect object table resolution (including /ToUnicode CMaps and /Pages -> /Page tree traversal)
 * - FlateDecode stream decompression
 * - /ToUnicode bfchar & bfrange hex mapping + UTF-16BE + WinAnsi fallback
 * - Text matrix tracking (cm, Tm, Td, TD, T*, TL, Tj, ', ", TJ) -> normalized [0..1] PdfWordBox bounds
 * - Smart paragraph & column/table line reconstruction per page
 */
object PdfLayoutExtractor {

    private data class PdfObjectInfo(
        val objNum: Int,
        val header: String,
        val streamStart: Int = -1,
        val streamEnd: Int = -1
    ) {
        val hasStream: Boolean get() = streamStart >= 0 && streamEnd > streamStart
        fun sliceStream(pdfBytes: ByteArray): ByteArray? {
            if (!hasStream) return null
            val safeStart = streamStart.coerceIn(0, pdfBytes.size)
            val safeEnd = streamEnd.coerceIn(safeStart, pdfBytes.size)
            if (safeEnd <= safeStart || (safeEnd - safeStart) > 4 * 1024 * 1024) return null
            return pdfBytes.copyOfRange(safeStart, safeEnd)
        }
    }

    private data class TextRun(
        val text: String,
        val xPt: Float,
        val yPt: Float, // bottom-up PDF user space
        val fontSizePt: Float,
        val approxWidthPt: Float
    )

    fun extractPages(pdfBytes: ByteArray, maxPages: Int = 220): List<ExtractedPdfPage> {
        if (pdfBytes.isEmpty()) return emptyList()
        val rawText = String(pdfBytes, Charsets.ISO_8859_1)
        val objects = parseIndirectObjects(rawText, pdfBytes.size)

        // Collect only CMaps explicitly referenced by /ToUnicode (never inflate images/fonts)
        val toUnicodeObjIds = LinkedHashSet<Int>()
        val toUniRegex = Regex("/ToUnicode\\s+(\\d+)\\s+\\d+\\s+R")
        objects.values.forEach { obj ->
            toUniRegex.findAll(obj.header).forEach { m ->
                m.groupValues[1].toIntOrNull()?.let { toUnicodeObjIds.add(it) }
            }
        }

        val cmapsByObj = mutableMapOf<Int, Map<Int, String>>()
        val fallbackCMap = mutableMapOf<Int, String>()

        for (cmapObjId in toUnicodeObjIds) {
            val obj = objects[cmapObjId] ?: continue
            val rawStream = obj.sliceStream(pdfBytes) ?: continue
            val streamBytes = tryInflate(rawStream, maxOutputBytes = 512 * 1024) ?: rawStream
            val sText = String(streamBytes, Charsets.ISO_8859_1)
            if (sText.contains("beginbfchar") || sText.contains("beginbfrange")) {
                val parsed = parseCMap(sText)
                if (parsed.isNotEmpty()) {
                    cmapsByObj[obj.objNum] = parsed
                    if (fallbackCMap.size < 4096) {
                        parsed.forEach { (k, v) -> fallbackCMap.putIfAbsent(k, v) }
                    }
                }
            }
        }

        // Resolve page objects in reading order from /Type /Catalog -> /Pages -> /Kids
        val pageObjs = resolveOrderedPageObjects(objects)

        if (pageObjs.isNotEmpty()) {
            val pages = mutableListOf<ExtractedPdfPage>()
            for ((idx, pageObj) in pageObjs.take(maxPages).withIndex()) {
                val pageExtracted = extractSinglePageFromObject(
                    pageIndex = idx,
                    pageObj = pageObj,
                    objects = objects,
                    pdfBytes = pdfBytes,
                    cmapsByObj = cmapsByObj,
                    fallbackCMap = fallbackCMap
                )
                pages.add(pageExtracted)
            }
            if (pages.any { it.cleanText.isNotBlank() }) {
                return pages
            }
        }

        // Fallback: scan only small non-image/non-font streams containing BT/ET
        val fallbackPages = mutableListOf<ExtractedPdfPage>()
        val streamObjects = objects.values
            .filter {
                it.hasStream &&
                    !it.header.contains("/Image", ignoreCase = true) &&
                    !it.header.contains("/DCTDecode", ignoreCase = true) &&
                    !it.header.contains("/JPXDecode", ignoreCase = true) &&
                    !it.header.contains("/JBIG2Decode", ignoreCase = true) &&
                    !it.header.contains("/CCITTFaxDecode", ignoreCase = true) &&
                    !it.header.contains("/Length1", ignoreCase = true)
            }
            .sortedBy { it.objNum }

        var pageIdx = 0
        for (obj in streamObjects) {
            if (pageIdx >= maxPages) break
            val raw = obj.sliceStream(pdfBytes) ?: continue
            val contentBytes = tryInflate(raw, maxOutputBytes = 1024 * 1024) ?: raw
            val contentStr = String(contentBytes, Charsets.ISO_8859_1)
            if (!contentStr.contains("BT") || (!contentStr.contains("Tj") && !contentStr.contains("TJ"))) continue
            val built = buildPageFromContentStreams(
                pageIndex = pageIdx,
                streams = listOf(contentStr),
                mediaBox = FloatArray(4).apply { this[0] = 0f; this[1] = 0f; this[2] = 595f; this[3] = 842f },
                cmap = fallbackCMap
            )
            if (built.cleanText.isNotBlank()) {
                fallbackPages.add(built)
                pageIdx++
            }
        }
        return fallbackPages
    }

    private fun parseIndirectObjects(rawText: String, totalBytes: Int): Map<Int, PdfObjectInfo> {
        val map = LinkedHashMap<Int, PdfObjectInfo>()
        val objHeaderRegex = Regex("(?:^|\\r|\\n)\\s*(\\d+)\\s+(\\d+)\\s+obj\\b")

        var prevObjNum = -1
        var prevBodyStart = -1

        fun finalizePrevious(nextStart: Int) {
            if (prevObjNum < 0 || prevBodyStart < 0) return
            val objNum = prevObjNum
            val bodyStart = prevBodyStart
            val rawEndObj = rawText.indexOf("endobj", startIndex = bodyStart)
            val endObjIdx = if (rawEndObj in bodyStart until nextStart) rawEndObj else nextStart
            val scanLimit = min(endObjIdx, bodyStart + 16384)
            val headerProbe = rawText.substring(bodyStart, scanLimit)
            val streamKeywordIdx = findStreamKeyword(headerProbe)
            if (streamKeywordIdx >= 0) {
                val dictPart = headerProbe.substring(0, streamKeywordIdx).trim()
                val isHeavyBinaryStream = dictPart.contains("/Subtype /Image", ignoreCase = true) ||
                    dictPart.contains("/Subtype/Image", ignoreCase = true) ||
                    dictPart.contains("/DCTDecode", ignoreCase = true) ||
                    dictPart.contains("/JPXDecode", ignoreCase = true) ||
                    dictPart.contains("/JBIG2Decode", ignoreCase = true) ||
                    dictPart.contains("/CCITTFaxDecode", ignoreCase = true) ||
                    dictPart.contains("/Length1", ignoreCase = true)
                if (isHeavyBinaryStream) {
                    map[objNum] = PdfObjectInfo(objNum, dictPart)
                    return
                }
                var dataStartInSlice = streamKeywordIdx + "stream".length
                if (dataStartInSlice < headerProbe.length && headerProbe[dataStartInSlice] == '\r') dataStartInSlice++
                if (dataStartInSlice < headerProbe.length && headerProbe[dataStartInSlice] == '\n') dataStartInSlice++
                val absStart = bodyStart + dataStartInSlice
                val endStreamIdx = rawText.lastIndexOf("endstream", startIndex = (endObjIdx - 1).coerceAtLeast(absStart))
                var absEnd = if (endStreamIdx >= absStart && endStreamIdx <= endObjIdx) {
                    endStreamIdx
                } else {
                    endObjIdx
                }
                if (absEnd > absStart && rawText[absEnd - 1] == '\n') absEnd--
                if (absEnd > absStart && rawText[absEnd - 1] == '\r') absEnd--
                map[objNum] = PdfObjectInfo(
                    objNum = objNum,
                    header = dictPart,
                    streamStart = absStart.coerceIn(0, totalBytes),
                    streamEnd = absEnd.coerceIn(0, totalBytes)
                )
            } else {
                val dictPart = if (endObjIdx - bodyStart <= 16384) {
                    rawText.substring(bodyStart, endObjIdx).trim()
                } else {
                    headerProbe.trim()
                }
                map[objNum] = PdfObjectInfo(objNum, dictPart)
            }
        }

        val maxObjects = 45_000
        for (m in objHeaderRegex.findAll(rawText)) {
            if (map.size >= maxObjects) break
            val curObjNum = m.groupValues[1].toIntOrNull() ?: continue
            finalizePrevious(m.range.first)
            prevObjNum = curObjNum
            prevBodyStart = m.range.last + 1
        }
        finalizePrevious(rawText.length)
        return map
    }

    private fun findStreamKeyword(slice: String): Int {
        var idx = 0
        while (idx < slice.length) {
            val found = slice.indexOf("stream", startIndex = idx)
            if (found < 0) return -1
            val prevOk = found == 0 || !slice[found - 1].isLetterOrDigit()
            val after = found + "stream".length
            val nextOk = after < slice.length && (slice[after] == '\r' || slice[after] == '\n')
            if (prevOk && nextOk) return found
            idx = found + 6
        }
        return -1
    }

    private fun resolveOrderedPageObjects(objects: Map<Int, PdfObjectInfo>): List<PdfObjectInfo> {
        val catalog = objects.values.firstOrNull {
            Regex("/Type\\s*/Catalog\\b").containsMatchIn(it.header)
        }
        val rootPagesNum = catalog?.let {
            Regex("/Pages\\s+(\\d+)\\s+\\d+\\s+R").find(it.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
        } ?: objects.values.firstOrNull {
            Regex("/Type\\s*/Pages\\b").containsMatchIn(it.header)
        }?.objNum

        val ordered = mutableListOf<PdfObjectInfo>()
        val visited = mutableSetOf<Int>()

        fun extractBracketBodyAfterKey(text: String, key: String): String? {
            val kIdx = text.indexOf(key)
            if (kIdx < 0) return null
            val open = text.indexOf('[', startIndex = kIdx + key.length)
            if (open < 0 || open - (kIdx + key.length) > 16) return null
            val close = text.indexOf(']', startIndex = open + 1)
            if (close <= open) return null
            return text.substring(open + 1, close)
        }

        fun traverse(objNum: Int) {
            if (!visited.add(objNum) || visited.size > 10_000) return
            val obj = objects[objNum] ?: return
            val isPagesNode = Regex("/Type\\s*/Pages\\b").containsMatchIn(obj.header) ||
                obj.header.contains("/Kids")
            if (isPagesNode && obj.header.contains("/Kids")) {
                val kidsMatch = extractBracketBodyAfterKey(obj.header, "/Kids").orEmpty()
                Regex("(\\d+)\\s+\\d+\\s+R").findAll(kidsMatch).forEach { ref ->
                    ref.groupValues[1].toIntOrNull()?.let { traverse(it) }
                }
            } else if (Regex("/Type\\s*/Page\\b").containsMatchIn(obj.header) ||
                obj.header.contains("/Contents")
            ) {
                ordered.add(obj)
            }
        }

        if (rootPagesNum != null) {
            traverse(rootPagesNum)
        }
        if (ordered.isEmpty()) {
            return objects.values.filter {
                Regex("/Type\\s*/Page\\b").containsMatchIn(it.header) &&
                    !Regex("/Type\\s*/Pages\\b").containsMatchIn(it.header)
            }.sortedBy { it.objNum }
        }
        return ordered
    }

    private fun extractSinglePageFromObject(
        pageIndex: Int,
        pageObj: PdfObjectInfo,
        objects: Map<Int, PdfObjectInfo>,
        pdfBytes: ByteArray,
        cmapsByObj: Map<Int, Map<Int, String>>,
        fallbackCMap: Map<Int, String>
    ): ExtractedPdfPage {
        val mediaBox = parseMediaBox(pageObj.header, objects) ?: floatArrayOf(0f, 0f, 595f, 842f)

        // Collect CMaps linked from this page's /Resources -> /Font
        val pageCMap = LinkedHashMap<Int, String>()
        val resourceFontRefs = collectFontRefsFromObject(pageObj, objects)
        resourceFontRefs.forEach { fontObjNum ->
            val fontObj = objects[fontObjNum] ?: return@forEach
            val toUniRef = Regex("/ToUnicode\\s+(\\d+)\\s+\\d+\\s+R")
                .find(fontObj.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (toUniRef != null) {
                cmapsByObj[toUniRef]?.let { pageCMap.putAll(it) }
            }
        }
        val activeCMap = if (pageCMap.isNotEmpty()) pageCMap else fallbackCMap

        // Resolve /Contents streams
        val streamRefs = mutableListOf<Int>()
        val contentsIdx = pageObj.header.indexOf("/Contents")
        val arrayBody = if (contentsIdx >= 0) {
            val open = pageObj.header.indexOf('[', startIndex = contentsIdx + 9)
            if (open >= 0 && open - (contentsIdx + 9) <= 16) {
                val close = pageObj.header.indexOf(']', startIndex = open + 1)
                if (close > open) pageObj.header.substring(open + 1, close) else null
            } else null
        } else null
        if (arrayBody != null) {
            Regex("(\\d+)\\s+\\d+\\s+R").findAll(arrayBody).forEach { m ->
                m.groupValues[1].toIntOrNull()?.let { streamRefs.add(it) }
            }
        } else {
            Regex("/Contents\\s+(\\d+)\\s+\\d+\\s+R").find(pageObj.header)?.let { m ->
                m.groupValues[1].toIntOrNull()?.let { streamRefs.add(it) }
            }
        }

        val streams = streamRefs.mapNotNull { refId ->
            val raw = objects[refId]?.sliceStream(pdfBytes) ?: return@mapNotNull null
            val bytes = tryInflate(raw, maxOutputBytes = 1024 * 1024) ?: raw
            String(bytes, Charsets.ISO_8859_1)
        }

        return buildPageFromContentStreams(pageIndex, streams, mediaBox, activeCMap)
    }

    private fun collectFontRefsFromObject(
        pageObj: PdfObjectInfo,
        objects: Map<Int, PdfObjectInfo>
    ): List<Int> {
        val visited = mutableSetOf<Int>()
        val fontRefs = mutableListOf<Int>()

        fun extractDictAfterKey(text: String, key: String): String? {
            val kIdx = text.indexOf(key)
            if (kIdx < 0) return null
            val open = text.indexOf("<<", startIndex = kIdx + key.length)
            if (open < 0 || open - (kIdx + key.length) > 16) return null
            var depth = 1
            var i = open + 2
            while (i + 1 < text.length && depth > 0) {
                if (text[i] == '<' && text[i + 1] == '<') {
                    depth++; i += 2
                } else if (text[i] == '>' && text[i + 1] == '>') {
                    depth--; i += 2
                } else {
                    i++
                }
            }
            return if (depth == 0) text.substring(open + 2, i - 2) else null
        }

        fun scanText(text: String, depth: Int) {
            if (depth > 3) return
            val fontDictBody = extractDictAfterKey(text, "/Font")
            if (fontDictBody != null) {
                Regex("(\\d+)\\s+\\d+\\s+R").findAll(fontDictBody).forEach { m ->
                    m.groupValues[1].toIntOrNull()?.let { fontRefs.add(it) }
                }
            }
            val fontObjRef = Regex("/Font\\s+(\\d+)\\s+\\d+\\s+R").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (fontObjRef != null && visited.add(fontObjRef)) {
                objects[fontObjRef]?.header?.let { h ->
                    Regex("(\\d+)\\s+\\d+\\s+R").findAll(h).forEach { m ->
                        m.groupValues[1].toIntOrNull()?.let { fontRefs.add(it) }
                    }
                }
            }
            val resRef = Regex("/Resources\\s+(\\d+)\\s+\\d+\\s+R").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (resRef != null && visited.add(resRef)) {
                objects[resRef]?.header?.let { scanText(it, depth + 1) }
            }
        }

        scanText(pageObj.header, 0)
        return fontRefs.distinct()
    }

    private fun parseMediaBox(header: String, objects: Map<Int, PdfObjectInfo>): FloatArray? {
        val boxRegex = Regex("/(?:CropBox|MediaBox)\\s*\\[\\s*([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)\\s*\\]")
        boxRegex.find(header)?.let { m ->
            val x1 = m.groupValues[1].toFloatOrNull() ?: 0f
            val y1 = m.groupValues[2].toFloatOrNull() ?: 0f
            val x2 = m.groupValues[3].toFloatOrNull() ?: 595f
            val y2 = m.groupValues[4].toFloatOrNull() ?: 842f
            if (x2 > x1 && y2 > y1) return floatArrayOf(x1, y1, x2, y2)
        }
        val parentRef = Regex("/Parent\\s+(\\d+)\\s+\\d+\\s+R").find(header)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (parentRef != null) {
            val parent = objects[parentRef]
            if (parent != null) {
                boxRegex.find(parent.header)?.let { m ->
                    val x1 = m.groupValues[1].toFloatOrNull() ?: 0f
                    val y1 = m.groupValues[2].toFloatOrNull() ?: 0f
                    val x2 = m.groupValues[3].toFloatOrNull() ?: 595f
                    val y2 = m.groupValues[4].toFloatOrNull() ?: 842f
                    if (x2 > x1 && y2 > y1) return floatArrayOf(x1, y1, x2, y2)
                }
            }
        }
        return null
    }

    private fun buildPageFromContentStreams(
        pageIndex: Int,
        streams: List<String>,
        mediaBox: FloatArray,
        cmap: Map<Int, String>
    ): ExtractedPdfPage {
        if (streams.isEmpty()) {
            return ExtractedPdfPage(pageIndex, "", emptyList(), hasImageObjects = false)
        }

        val combinedStream = streams.joinToString("\n")
        val hasImages = Regex("\\sDo\\b").containsMatchIn(combinedStream)

        val runs = parseTextRunsFromContentStream(combinedStream, cmap)
        if (runs.isEmpty()) {
            return ExtractedPdfPage(pageIndex, "", emptyList(), hasImageObjects = hasImages)
        }

        val boxLeft = mediaBox[0]
        val boxBottom = mediaBox[1]
        val boxWidth = (mediaBox[2] - mediaBox[0]).coerceAtLeast(100f)
        val boxHeight = (mediaBox[3] - mediaBox[1]).coerceAtLeast(100f)

        // Group runs into visual horizontal lines (PDF y goes bottom -> top)
        val sortedByY = runs.sortedWith(compareByDescending<TextRun> { it.yPt }.thenBy { it.xPt })
        val lines = mutableListOf<MutableList<TextRun>>()
        for (run in sortedByY) {
            val tolerance = max(4.5f, run.fontSizePt * 0.48f)
            val targetLine = lines.lastOrNull()?.let { prevLine ->
                val avgY = prevLine.map { it.yPt }.average().toFloat()
                if (abs(run.yPt - avgY) <= tolerance) prevLine else null
            }
            if (targetLine != null) {
                targetLine.add(run)
            } else {
                lines.add(mutableListOf(run))
            }
        }

        val sb = StringBuilder()
        val wordBoxes = mutableListOf<PdfWordBox>()
        var prevLineY: Float? = null
        var prevLineFont = 11f

        for (lineRuns in lines) {
            val orderedRuns = lineRuns.sortedBy { it.xPt }
            val avgY = orderedRuns.map { it.yPt }.average().toFloat()
            val avgFont = orderedRuns.map { it.fontSizePt }.average().toFloat().coerceIn(7f, 42f)

            if (sb.isNotEmpty() && prevLineY != null) {
                val dy = prevLineY - avgY
                val isParagraphGap = dy > prevLineFont * 1.65f
                sb.append(if (isParagraphGap) "\n\n" else "\n")
            }

            // Reconstruct line text preserving word spaces between spaced fragments & tabular gaps
            val lineWordPairs = mutableListOf<Pair<String, FloatArray>>() // word -> [leftNorm, topNorm, rightNorm, bottomNorm]
            val lineTextBuilder = StringBuilder()
            var lastEndX: Float? = null

            for (run in orderedRuns) {
                val cleaned = run.text.replace('\u0000', ' ').replace(Regex("[\\r\\t]+"), " ")
                if (cleaned.isEmpty()) continue

                if (lastEndX != null) {
                    val gap = run.xPt - lastEndX
                    val needsTabSpacer = gap > max(20f, run.fontSizePt * 1.45f)
                    val needsSpace = gap > max(2.2f, run.fontSizePt * 0.22f)
                    if (needsTabSpacer && lineTextBuilder.isNotEmpty() && !lineTextBuilder.endsWith(" ")) {
                        lineTextBuilder.append("  ")
                    } else if (needsSpace && lineTextBuilder.isNotEmpty() && !lineTextBuilder.endsWith(" ")) {
                        lineTextBuilder.append(' ')
                    }
                }

                val runStartInLine = lineTextBuilder.length
                lineTextBuilder.append(cleaned)
                val runLen = cleaned.length.coerceAtLeast(1)

                val runLeftNorm = ((run.xPt - boxLeft) / boxWidth).coerceIn(0f, 0.98f)
                val runWidthNorm = (run.approxWidthPt / boxWidth).coerceIn(0.01f, 1f - runLeftNorm)
                val topPt = run.yPt + run.fontSizePt * 0.88f
                val bottomPt = run.yPt - run.fontSizePt * 0.24f
                val topNorm = (1f - ((topPt - boxBottom) / boxHeight)).coerceIn(0f, 0.98f)
                val bottomNorm = (1f - ((bottomPt - boxBottom) / boxHeight)).coerceIn(topNorm + 0.008f, 1f)

                Regex("\\S+").findAll(cleaned).forEach { m ->
                    val fracStart = m.range.first.toFloat() / runLen
                    val fracEnd = (m.range.last + 1).toFloat() / runLen
                    val wLeft = (runLeftNorm + runWidthNorm * fracStart).coerceIn(0f, 0.98f)
                    val wRight = (runLeftNorm + runWidthNorm * fracEnd).coerceIn(wLeft + 0.004f, 1f)
                    val wordStartIdx = runStartInLine + m.range.first
                    val wordEndIdx = runStartInLine + m.range.last + 1
                    lineWordPairs.add(
                        m.value to floatArrayOf(wLeft, topNorm, wRight, bottomNorm, wordStartIdx.toFloat(), wordEndIdx.toFloat())
                    )
                }

                lastEndX = run.xPt + run.approxWidthPt
            }

            val rawLine = lineTextBuilder.toString().trim()
            if (rawLine.isNotBlank()) {
                val leadingTrimmed = lineTextBuilder.indexOf(rawLine).coerceAtLeast(0)
                val lineOffsetInChapter = sb.length
                sb.append(rawLine)
                lineWordPairs.forEach { (word, coords) ->
                    val ws = (coords[4].toInt() - leadingTrimmed).coerceAtLeast(0)
                    val we = (coords[5].toInt() - leadingTrimmed).coerceIn(ws, rawLine.length)
                    if (we > ws) {
                        wordBoxes.add(
                            PdfWordBox(
                                text = word,
                                leftNorm = coords[0],
                                topNorm = coords[1],
                                rightNorm = coords[2],
                                bottomNorm = coords[3],
                                chapterCharStart = lineOffsetInChapter + ws,
                                chapterCharEnd = lineOffsetInChapter + we
                            )
                        )
                    }
                }
                prevLineY = avgY
                prevLineFont = avgFont
            }
        }

        return ExtractedPdfPage(
            pageIndex = pageIndex,
            cleanText = sb.toString().trim(),
            wordBoxes = wordBoxes,
            hasImageObjects = hasImages
        )
    }

    private fun parseTextRunsFromContentStream(
        content: String,
        cmap: Map<Int, String>
    ): List<TextRun> {
        val tokens = tokenizeContentStream(content)
        val runs = mutableListOf<TextRun>()

        // Graphics CTM stack
        val ctmStack = ArrayDeque<FloatArray>()
        var ctm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)

        // Text state
        var inText = false
        var tm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        var tlm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        var fontSize = 11f
        var leading = 14f

        val operands = mutableListOf<String>()

        fun num(idxFromEnd: Int): Float =
            operands.getOrNull(operands.size - 1 - idxFromEnd)?.toFloatOrNull() ?: 0f

        for (tok in tokens) {
            when (tok) {
                "q" -> {
                    ctmStack.addLast(ctm.copyOf())
                    operands.clear()
                }
                "Q" -> {
                    if (ctmStack.isNotEmpty()) ctm = ctmStack.removeLast()
                    operands.clear()
                }
                "cm" -> {
                    if (operands.size >= 6) {
                        val m = floatArrayOf(num(5), num(4), num(3), num(2), num(1), num(0))
                        ctm = multiplyMatrices(m, ctm)
                    }
                    operands.clear()
                }
                "BT" -> {
                    inText = true
                    tm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
                    tlm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
                    operands.clear()
                }
                "ET" -> {
                    inText = false
                    operands.clear()
                }
                "Tf" -> {
                    if (operands.size >= 2) {
                        fontSize = abs(num(0)).takeIf { it in 4f..96f } ?: fontSize
                    }
                    operands.clear()
                }
                "TL" -> {
                    if (operands.isNotEmpty()) leading = num(0)
                    operands.clear()
                }
                "Tm" -> {
                    if (operands.size >= 6) {
                        tm = floatArrayOf(num(5), num(4), num(3), num(2), num(1), num(0))
                        tlm = tm.copyOf()
                    }
                    operands.clear()
                }
                "Td" -> {
                    if (operands.size >= 2) {
                        val tx = num(1)
                        val ty = num(0)
                        val tr = floatArrayOf(1f, 0f, 0f, 1f, tx, ty)
                        tlm = multiplyMatrices(tr, tlm)
                        tm = tlm.copyOf()
                    }
                    operands.clear()
                }
                "TD" -> {
                    if (operands.size >= 2) {
                        val tx = num(1)
                        val ty = num(0)
                        leading = -ty
                        val tr = floatArrayOf(1f, 0f, 0f, 1f, tx, ty)
                        tlm = multiplyMatrices(tr, tlm)
                        tm = tlm.copyOf()
                    }
                    operands.clear()
                }
                "T*" -> {
                    val tr = floatArrayOf(1f, 0f, 0f, 1f, 0f, -leading)
                    tlm = multiplyMatrices(tr, tlm)
                    tm = tlm.copyOf()
                    operands.clear()
                }
                "Tj", "'", "\"" -> {
                    if (inText && operands.isNotEmpty()) {
                        if (tok == "'" || tok == "\"") {
                            val tr = floatArrayOf(1f, 0f, 0f, 1f, 0f, -leading)
                            tlm = multiplyMatrices(tr, tlm)
                            tm = tlm.copyOf()
                        }
                        val decoded = decodePdfTextOperand(operands.last(), cmap)
                        if (decoded.isNotEmpty()) {
                            val combined = multiplyMatrices(tm, ctm)
                            val effScale = max(abs(combined[0]), abs(combined[3])).coerceAtLeast(1f)
                            val effFont = (fontSize * effScale).coerceIn(6f, 64f)
                            val widthPt = decoded.length * effFont * 0.48f
                            runs.add(
                                TextRun(
                                    text = decoded,
                                    xPt = combined[4],
                                    yPt = combined[5],
                                    fontSizePt = effFont,
                                    approxWidthPt = widthPt
                                )
                            )
                            tm[4] += widthPt / max(1f, abs(ctm[0]))
                        }
                    }
                    operands.clear()
                }
                "TJ" -> {
                    if (inText && operands.isNotEmpty()) {
                        val rawArr = operands.last()
                        val sb = StringBuilder()
                        var kerningOffsetPts = 0f
                        val combined = multiplyMatrices(tm, ctm)
                        val effScale = max(abs(combined[0]), abs(combined[3])).coerceAtLeast(1f)
                        val effFont = (fontSize * effScale).coerceIn(6f, 64f)

                        for (part in tokenizeTjArray(rawArr)) {
                            if (part.startsWith("(") || part.startsWith("<")) {
                                sb.append(decodePdfTextOperand(part, cmap))
                            } else {
                                val kern = part.toFloatOrNull() ?: 0f
                                if (kern <= -215f && sb.isNotEmpty() && !sb.endsWith(" ")) {
                                    sb.append(' ')
                                }
                                kerningOffsetPts += (-kern / 1000f) * effFont
                            }
                        }
                        val decoded = sb.toString()
                        if (decoded.isNotEmpty()) {
                            val widthPt = (decoded.length * effFont * 0.48f + kerningOffsetPts).coerceAtLeast(effFont * 0.4f)
                            runs.add(
                                TextRun(
                                    text = decoded,
                                    xPt = combined[4],
                                    yPt = combined[5],
                                    fontSizePt = effFont,
                                    approxWidthPt = widthPt
                                )
                            )
                            tm[4] += widthPt / max(1f, abs(ctm[0]))
                        }
                    }
                    operands.clear()
                }
                else -> {
                    // Any PDF operator (lower/uppercase letters without string/number/array prefix) resets operands unless it looks like an operand
                    val isOperator = tok.firstOrNull()?.isLetter() == true &&
                        tok != "true" && tok != "false" && tok != "null"
                    if (isOperator) {
                        operands.clear()
                    } else {
                        operands.add(tok)
                    }
                }
            }
        }
        return runs
    }

    private fun tokenizeContentStream(s: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            when {
                ch.isWhitespace() -> i++
                ch == '%' -> {
                    while (i < n && s[i] != '\n' && s[i] != '\r') i++
                }
                ch == '(' -> {
                    val start = i++
                    var depth = 1
                    while (i < n && depth > 0) {
                        val c = s[i]
                        if (c == '\\') {
                            i += 2
                        } else {
                            if (c == '(') depth++
                            else if (c == ')') depth--
                            i++
                        }
                    }
                    out.add(s.substring(start, i))
                }
                ch == '<' -> {
                    if (i + 1 < n && s[i + 1] == '<') {
                        out.add("<<")
                        i += 2
                    } else {
                        val start = i++
                        while (i < n && s[i] != '>') i++
                        if (i < n) i++
                        out.add(s.substring(start, i))
                    }
                }
                ch == '>' -> {
                    if (i + 1 < n && s[i + 1] == '>') i += 2 else i++
                }
                ch == '[' -> {
                    val start = i++
                    var depth = 1
                    while (i < n && depth > 0) {
                        val c = s[i]
                        when {
                            c == '(' -> {
                                i++
                                var pDepth = 1
                                while (i < n && pDepth > 0) {
                                    if (s[i] == '\\') i += 2
                                    else {
                                        if (s[i] == '(') pDepth++ else if (s[i] == ')') pDepth--
                                        i++
                                    }
                                }
                            }
                            c == '<' -> {
                                i++
                                while (i < n && s[i] != '>') i++
                                if (i < n) i++
                            }
                            c == '[' -> { depth++; i++ }
                            c == ']' -> { depth--; i++ }
                            else -> i++
                        }
                    }
                    out.add(s.substring(start, i))
                }
                else -> {
                    val start = i++
                    while (i < n && !s[i].isWhitespace() && s[i] !in charArrayOf('(', ')', '<', '>', '[', ']', '%', '/')) {
                        i++
                    }
                    out.add(s.substring(start, i))
                }
            }
        }
        return out
    }

    private fun tokenizeTjArray(rawArr: String): List<String> {
        val inner = rawArr.removePrefix("[").removeSuffix("]")
        return tokenizeContentStream(inner)
    }

    private fun decodePdfTextOperand(token: String, cmap: Map<Int, String>): String {
        if (token.startsWith("(") && token.endsWith(")")) {
            val inner = token.substring(1, token.length - 1)
            val bytes = parseLiteralPdfStringBytes(inner)
            if (cmap.isNotEmpty() && bytes.size >= 2 && bytes.size % 2 == 0) {
                val mapped = StringBuilder()
                var hits = 0
                for (i in bytes.indices step 2) {
                    val code = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                    val ch = cmap[code]
                    if (ch != null) {
                        mapped.append(ch)
                        hits++
                    }
                }
                if (hits > 0 && hits * 2 >= bytes.size / 2) {
                    return mapped.toString()
                }
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            val cp1252 = runCatching { String(bytes, Charset.forName("windows-1252")) }
                .getOrElse { String(bytes, Charsets.ISO_8859_1) }
            if (cmap.isNotEmpty() && cp1252.any { !it.isLetterOrDigit() && it !in " .,;:!?-()\"'/%+\n" }) {
                val singleMapped = buildString {
                    for (b in bytes) {
                        val c = b.toInt() and 0xFF
                        append(cmap[c] ?: c.toChar().toString())
                    }
                }
                if (singleMapped.count { it.isLetterOrDigit() } > cp1252.count { it.isLetterOrDigit() }) {
                    return singleMapped
                }
            }
            return cp1252
        }

        if (token.startsWith("<") && token.endsWith(">")) {
            val hex = token.substring(1, token.length - 1).replace(Regex("\\s+"), "")
            if (hex.isEmpty()) return ""
            val paddedHex = if (hex.length % 2 == 1) "${hex}0" else hex
            val bytes = ByteArray(paddedHex.length / 2) { idx ->
                paddedHex.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            if (cmap.isNotEmpty()) {
                // Try 2-byte codes first (common in CID Type0 / Identity-H fonts)
                if (bytes.size % 2 == 0) {
                    val twoByteSb = StringBuilder()
                    var hits = 0
                    for (i in bytes.indices step 2) {
                        val code = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                        val mapped = cmap[code]
                        if (mapped != null) {
                            twoByteSb.append(mapped)
                            hits++
                        } else if (code in 32..126) {
                            twoByteSb.append(code.toChar())
                        }
                    }
                    if (hits > 0) return twoByteSb.toString()
                }
                // Try 1-byte codes
                val oneByteSb = StringBuilder()
                var hits1 = 0
                for (b in bytes) {
                    val code = b.toInt() and 0xFF
                    val mapped = cmap[code]
                    if (mapped != null) {
                        oneByteSb.append(mapped)
                        hits1++
                    } else if (code in 32..255) {
                        oneByteSb.append(code.toChar())
                    }
                }
                if (hits1 > 0) return oneByteSb.toString()
            }
            return String(bytes, Charsets.ISO_8859_1)
        }

        return ""
    }

    private fun parseLiteralPdfStringBytes(inner: String): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < inner.length) {
            val c = inner[i]
            if (c == '\\' && i + 1 < inner.length) {
                when (val next = inner[i + 1]) {
                    'n' -> { out.write('\n'.code); i += 2 }
                    'r' -> { out.write('\r'.code); i += 2 }
                    't' -> { out.write(' '.code); i += 2 }
                    'b' -> { i += 2 }
                    'f' -> { i += 2 }
                    '(', ')', '\\' -> { out.write(next.code); i += 2 }
                    '\r', '\n' -> {
                        i += 2
                        if (next == '\r' && i < inner.length && inner[i] == '\n') i++
                    }
                    in '0'..'7' -> {
                        var oct = ""
                        var j = i + 1
                        while (j < inner.length && oct.length < 3 && inner[j] in '0'..'7') {
                            oct += inner[j]
                            j++
                        }
                        out.write(oct.toIntOrNull(8) ?: 32)
                        i = j
                    }
                    else -> { out.write(next.code); i += 2 }
                }
            } else {
                out.write(c.code and 0xFF)
                i++
            }
        }
        return out.toByteArray()
    }

    private fun parseCMap(cmapText: String): Map<Int, String> {
        val map = HashMap<Int, String>()

        fun forEachMarkerBlock(startTag: String, endTag: String, onBlock: (String) -> Unit) {
            var cursor = 0
            while (cursor < cmapText.length) {
                val s = cmapText.indexOf(startTag, startIndex = cursor)
                if (s < 0) break
                val e = cmapText.indexOf(endTag, startIndex = s + startTag.length)
                if (e < 0) break
                onBlock(cmapText.substring(s + startTag.length, e))
                cursor = e + endTag.length
            }
        }

        val pairRegex = Regex("<([0-9a-fA-F]+)>\\s+<([0-9a-fA-F]+)>")
        forEachMarkerBlock("beginbfchar", "endbfchar") { block ->
            pairRegex.findAll(block).forEach { pair ->
                val src = pair.groupValues[1].toIntOrNull(16) ?: return@forEach
                val dst = hexToUtf16String(pair.groupValues[2])
                if (dst.isNotEmpty()) map[src] = dst
            }
        }

        val lineRegex = Regex("<([0-9a-fA-F]+)>\\s+<([0-9a-fA-F]+)>\\s+(?:<([0-9a-fA-F]+)>|\\[([^\\]]*)\\])")
        forEachMarkerBlock("beginbfrange", "endbfrange") { block ->
            lineRegex.findAll(block).forEach { entry ->
                val startCode = entry.groupValues[1].toIntOrNull(16) ?: return@forEach
                val endCode = entry.groupValues[2].toIntOrNull(16) ?: return@forEach
                val singleDst = entry.groupValues[3]
                val listDst = entry.groupValues[4]
                if (endCode < startCode || endCode - startCode > 512) return@forEach

                if (singleDst.isNotBlank()) {
                    var dstVal = singleDst.toIntOrNull(16) ?: return@forEach
                    for (code in startCode..endCode) {
                        val unicode = if (dstVal <= 0xFFFF) dstVal.toChar().toString() else ""
                        if (unicode.isNotEmpty()) map[code] = unicode
                        dstVal++
                    }
                } else if (listDst.isNotBlank()) {
                    val items = Regex("<([0-9a-fA-F]+)>").findAll(listDst).map { it.groupValues[1] }.toList()
                    items.forEachIndexed { offset, hex ->
                        val code = startCode + offset
                        if (code <= endCode) {
                            val unicode = hexToUtf16String(hex)
                            if (unicode.isNotEmpty()) map[code] = unicode
                        }
                    }
                }
            }
        }
        return map
    }

    private fun hexToUtf16String(hexRaw: String): String {
        val hex = hexRaw.replace(Regex("\\s+"), "")
        if (hex.isEmpty()) return ""
        val padded = if (hex.length % 2 == 1) "0$hex" else hex
        val bytes = ByteArray(padded.length / 2) { i ->
            padded.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return if (bytes.size >= 2 && bytes.size % 2 == 0) {
            String(bytes, Charsets.UTF_16BE).trim('\u0000')
        } else {
            val code = hex.toIntOrNull(16) ?: return ""
            code.toChar().toString()
        }
    }

    private fun multiplyMatrices(a: FloatArray, b: FloatArray): FloatArray {
        return floatArrayOf(
            a[0] * b[0] + a[1] * b[2],
            a[0] * b[1] + a[1] * b[3],
            a[2] * b[0] + a[3] * b[2],
            a[2] * b[1] + a[3] * b[3],
            a[4] * b[0] + a[5] * b[2] + b[4],
            a[4] * b[1] + a[5] * b[3] + b[5]
        )
    }

    private fun tryInflate(compressed: ByteArray, maxOutputBytes: Int = 1024 * 1024): ByteArray? {
        return try {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val buffer = ByteArray(4096)
            val output = ByteArrayOutputStream()
            var totalOut = 0
            try {
                while (!inflater.finished() && totalOut < maxOutputBytes) {
                    val count = inflater.inflate(buffer)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        val take = count.coerceAtMost(maxOutputBytes - totalOut)
                        output.write(buffer, 0, take)
                        totalOut += take
                        if (totalOut >= maxOutputBytes) break
                    }
                }
            } finally {
                inflater.end()
            }
            output.toByteArray().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }
}
