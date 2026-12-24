package com.example.engine

import com.example.data.local.PdfWordBox
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class ExtractedPdfPage(
    val pageIndex: Int,
    val cleanText: String,
    val wordBoxes: List<PdfWordBox>,
    val hasImageObjects: Boolean
)

data class PdfOutlineBookmark(
    val title: String,
    val pageIndex: Int,
    val level: Int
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

    private val OBJ_HEADER_REGEX = Regex("(?:^|\\r|\\n)\\s*(\\d+)\\s+(\\d+)\\s+obj\\b")
    private val CATALOG_TYPE_REGEX = Regex("/Type\\s*/Catalog\\b")
    private val TO_UNICODE_REF_REGEX = Regex("/ToUnicode\\s+(\\d+)\\s+\\d+\\s+R")
    private val OUTLINE_ROOT_REF_REGEX = Regex("/Outlines\\s+(\\d+)\\s+\\d+\\s+R")
    private val OUTLINE_FIRST_REGEX = Regex("/First\\s+(\\d+)\\s+\\d+\\s+R")
    private val OUTLINE_NEXT_REGEX = Regex("/Next\\s+(\\d+)\\s+\\d+\\s+R")
    private val CTRL_CHARS_REGEX = Regex("[\\x01-\\x08\\x0B\\x0C\\x0E-\\x1F]")
    private val LINE_WS_REGEX = Regex("[\\r\\t]+")
    private val WORD_TOKEN_REGEX = Regex("\\S+")

    internal fun estimatePdfStringWidthPt(
        text: String,
        fontSizePt: Float,
        charSpacePt: Float = 0f,
        wordSpacePt: Float = 0f,
        horizScaleFactor: Float = 1f
    ): Float {
        if (text.isEmpty()) return 0f
        var units = 0f
        var spaceCount = 0
        for (ch in text) {
            if (ch == ' ') spaceCount++
            units += when (ch) {
                ' ' -> 0.26f
                'i', 'l', 'I', 'j', 't', 'f', 'r', '1', '.', ',', '-', ':', ';', '\'', '!', '|',
                'í', 'ì', 'î', 'ï', 'Í' -> 0.28f
                'm', 'w', 'M', 'W', 'O', 'Q', 'G', 'D', '@', '%', 'Ó', 'Ô', 'Õ' -> 0.68f
                in 'A'..'Z' -> 0.58f
                else -> 0.48f
            }
        }
        val extraPt = (charSpacePt * text.length) + (wordSpacePt * spaceCount)
        return ((units * fontSizePt) + extraPt) * horizScaleFactor.coerceIn(0.25f, 3f)
    }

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
            if (safeEnd <= safeStart || (safeEnd - safeStart) > 3 * 1024 * 1024) return null
            return pdfBytes.copyOfRange(safeStart, safeEnd)
        }
    }

    internal data class TextRun(
        val text: String,
        val xPt: Float,
        val yPt: Float, // bottom-up PDF user space
        val fontSizePt: Float,
        val approxWidthPt: Float
    )

    private fun availableHeapBytes(): Long {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        return (rt.maxMemory() - used).coerceAtLeast(0L)
    }

    private fun readPdfBudgetBytes(
        pdfFile: java.io.File,
        maxBudgetBytes: Long
    ): ByteArray {
        if (!pdfFile.exists() || pdfFile.length() <= 0L) return ByteArray(0)
        val fileLen = pdfFile.length()
        val heapBound = (availableHeapBytes() / 6L).coerceIn(512L * 1024L, 6L * 1024L * 1024L)
        val safeBudget = minOf(maxBudgetBytes.coerceIn(512L * 1024L, 6L * 1024L * 1024L), heapBound)
        return try {
            if (fileLen <= safeBudget) {
                pdfFile.inputStream().use { input ->
                    val cap = fileLen.toInt()
                    val buf = ByteArray(cap)
                    var read = 0
                    while (read < cap) {
                        val n = input.read(buf, read, cap - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read == cap) buf else buf.copyOf(read)
                }
            } else {
                val headCap = ((safeBudget * 60L) / 100L).toInt().coerceAtMost(fileLen.toInt())
                val tailCap = (safeBudget - headCap).toInt().coerceAtLeast(256 * 1024)
                java.io.RandomAccessFile(pdfFile, "r").use { raf ->
                    val tailOffset = (fileLen - tailCap).coerceAtLeast(headCap.toLong())
                    val actualTailCap = (fileLen - tailOffset).toInt().coerceAtLeast(0)
                    val out = ByteArray(headCap + 1 + actualTailCap)
                    var hRead = 0
                    while (hRead < headCap) {
                        val n = raf.read(out, hRead, headCap - hRead)
                        if (n <= 0) break
                        hRead += n
                    }
                    out[hRead] = '\n'.code.toByte()
                    var tRead = 0
                    if (actualTailCap > 0) {
                        raf.seek(tailOffset)
                        while (tRead < actualTailCap) {
                            val n = raf.read(out, hRead + 1 + tRead, actualTailCap - tRead)
                            if (n <= 0) break
                            tRead += n
                        }
                    }
                    val total = hRead + 1 + tRead
                    if (total == out.size) out else out.copyOf(total)
                }
            }
        } catch (_: OutOfMemoryError) {
            System.gc()
            ByteArray(0)
        }
    }

    private fun parseAndUnpackObjects(pdfBytes: ByteArray): MutableMap<Int, PdfObjectInfo> {
        val rawText = String(pdfBytes, Charsets.ISO_8859_1)
        val objects = parseIndirectObjects(rawText, pdfBytes.size).toMutableMap()
        unpackObjStmObjects(objects, pdfBytes)
        return objects
    }

    fun extractPagesAndOutlinesFromFile(
        pdfFile: java.io.File,
        maxPageBudgetBytes: Long = 6L * 1024L * 1024L,
        maxOutlineBudgetBytes: Long = 6L * 1024L * 1024L,
        maxPages: Int = 2000,
        pageIndices: Set<Int>? = null
    ): Pair<List<ExtractedPdfPage>, List<PdfOutlineBookmark>> {
        if (pdfFile.exists() && pdfFile.length() > 0L) {
            val xrefResult = runCatching {
                PdfXrefReader.open(pdfFile)?.use { reader ->
                    val pages = extractPagesWithXref(reader, maxPages = maxPages, targetPageIndices = pageIndices)
                    val outlines = extractOutlinesWithXref(reader)
                    if (pages.isNotEmpty() || outlines.isNotEmpty()) pages to outlines else null
                }
            }.getOrNull()
            if (xrefResult != null) return xrefResult
        }
        val budget = maxOf(maxPageBudgetBytes, maxOutlineBudgetBytes)
        val bytes = readPdfBudgetBytes(pdfFile, budget)
        if (bytes.isEmpty()) return emptyList<ExtractedPdfPage>() to emptyList()
        return extractPagesAndOutlines(bytes, maxPages = maxPages)
    }

    fun extractSinglePageFromFile(
        pdfFile: java.io.File,
        pageIndex: Int
    ): ExtractedPdfPage? {
        if (pageIndex < 0 || !pdfFile.exists() || pdfFile.length() <= 0L) return null
        val xrefPage = runCatching {
            PdfXrefReader.open(pdfFile)?.use { reader ->
                extractPagesWithXref(reader, maxPages = pageIndex + 1, targetPageIndices = setOf(pageIndex))
                    .firstOrNull { it.pageIndex == pageIndex }
            }
        }.getOrNull()
        if (xrefPage != null) return xrefPage
        return runCatching {
            extractPagesFromFile(pdfFile, maxPages = pageIndex + 1)
                .firstOrNull { it.pageIndex == pageIndex }
        }.getOrNull()
    }

    fun extractPagesAndOutlines(
        pdfBytes: ByteArray,
        maxPages: Int = 2000
    ): Pair<List<ExtractedPdfPage>, List<PdfOutlineBookmark>> {
        if (pdfBytes.isEmpty()) return emptyList<ExtractedPdfPage>() to emptyList()
        val objects = parseAndUnpackObjects(pdfBytes)
        val pages = extractPagesWithParsedObjects(pdfBytes, objects, maxPages = maxPages)
        val outlines = extractOutlinesWithParsedObjects(objects)
        return pages to outlines
    }

    fun extractOutlinesFromFile(
        pdfFile: java.io.File,
        maxBudgetBytes: Long = 6L * 1024L * 1024L
    ): List<PdfOutlineBookmark> {
        if (pdfFile.exists() && pdfFile.length() > 0L) {
            val xrefOutlines = runCatching {
                PdfXrefReader.open(pdfFile)?.use { reader ->
                    extractOutlinesWithXref(reader)
                }
            }.getOrNull()
            if (!xrefOutlines.isNullOrEmpty()) return xrefOutlines
        }
        val bytes = readPdfBudgetBytes(pdfFile, maxBudgetBytes)
        if (bytes.isEmpty()) return emptyList()
        return extractOutlines(bytes)
    }

    fun extractOutlines(pdfBytes: ByteArray): List<PdfOutlineBookmark> {
        if (pdfBytes.isEmpty()) return emptyList()
        val objects = parseAndUnpackObjects(pdfBytes)
        return extractOutlinesWithParsedObjects(objects)
    }

    private fun extractPagesWithXref(
        reader: PdfXrefReader,
        maxPages: Int = 2000,
        targetPageIndices: Set<Int>? = null
    ): List<ExtractedPdfPage> {
        val safeMaxPages = maxPages.coerceIn(1, 2000)
        val orderedPageNums = resolveOrderedPageObjNumsXref(reader)
        if (orderedPageNums.isEmpty()) return emptyList()

        val limit = min(orderedPageNums.size, safeMaxPages)
        val cmapCache = HashMap<Int, Map<Int, String>?>()
        val fallbackCMap = LinkedHashMap<Int, String>()
        val result = ArrayList<ExtractedPdfPage>(targetPageIndices?.size ?: limit)
        val maxContentInflate = if (availableHeapBytes() < 64L * 1024L * 1024L) {
            1 * 1024 * 1024
        } else {
            4 * 1024 * 1024
        }

        val headerLookup: (Int) -> String? = { reader.readHeader(it) }

        for (pageIdx in 0 until limit) {
            if (targetPageIndices != null && pageIdx !in targetPageIndices) continue
            val pageObjNum = orderedPageNums[pageIdx]
            val pageHeader = reader.readHeader(pageObjNum) ?: continue
            val mediaBox = parseEffectivePageBoxLookup(pageHeader, headerLookup) ?: floatArrayOf(0f, 0f, 595f, 842f)
            val rotationDeg = parsePageRotationDegLookup(pageHeader, headerLookup)

            val fontCMaps = LinkedHashMap<String, Map<Int, String>>()
            val singlePageMerged = LinkedHashMap<Int, String>()
            val namedFontRefs = collectNamedFontRefsLookup(pageHeader, headerLookup)
            for ((fontKey, fontObjNum) in namedFontRefs) {
                val fontHeader = reader.readHeader(fontObjNum) ?: continue
                val toUniRef = TO_UNICODE_REF_REGEX
                    .find(fontHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
                var cmapForFont: Map<Int, String>? = null
                if (toUniRef != null) {
                    cmapForFont = if (cmapCache.containsKey(toUniRef)) {
                        cmapCache[toUniRef]
                    } else {
                        val inflated = reader.readStreamBytes(toUniRef, maxOutputBytes = 256 * 1024)
                        val parsed = inflated?.let { bytes ->
                            val sText = String(bytes, Charsets.ISO_8859_1)
                            if (sText.contains("beginbfchar") || sText.contains("beginbfrange")) {
                                parseCMap(sText).takeIf { it.isNotEmpty() }
                            } else null
                        }
                        if (parsed != null && fallbackCMap.size < 4096) {
                            parsed.forEach { (k, v) -> fallbackCMap.putIfAbsent(k, v) }
                        }
                        if (cmapCache.size < 1024) cmapCache[toUniRef] = parsed
                        parsed
                    }
                }
                if (cmapForFont.isNullOrEmpty()) {
                    cmapForFont = resolveFontEncodingFallbackMapLookup(fontHeader, headerLookup)
                }
                if (!cmapForFont.isNullOrEmpty()) {
                    if (fontKey.isNotEmpty()) fontCMaps[fontKey] = cmapForFont
                    if (singlePageMerged.isEmpty()) singlePageMerged.putAll(cmapForFont)
                }
            }
            val activeFallback = when {
                fontCMaps.size == 1 -> fontCMaps.values.first()
                singlePageMerged.isNotEmpty() -> singlePageMerged
                else -> fallbackCMap
            }

            val streamRefs = collectContentStreamRefs(pageHeader)
            val streams = streamRefs.distinct().take(16).mapNotNull { refId ->
                val bytes = try {
                    reader.readStreamBytes(refId, maxOutputBytes = maxContentInflate)
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    null
                } ?: return@mapNotNull null
                String(bytes, Charsets.ISO_8859_1)
            }

            val extracted = try {
                buildPageFromContentStreams(
                    pageIndex = pageIdx,
                    streams = streams,
                    mediaBox = mediaBox,
                    fontCMaps = fontCMaps,
                    fallbackCMap = activeFallback,
                    rotationDeg = rotationDeg
                )
            } catch (_: OutOfMemoryError) {
                System.gc()
                ExtractedPdfPage(pageIdx, "", emptyList(), hasImageObjects = false)
            }
            result.add(extracted)
        }
        return result
    }

    private fun extractOutlinesWithXref(reader: PdfXrefReader): List<PdfOutlineBookmark> {
        val rootNum = Regex("/Root\\s+(\\d+)\\s+\\d+\\s+R")
            .find(reader.trailerHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val catalogHeader = rootNum?.let { reader.readHeader(it) }
            ?.takeIf { CATALOG_TYPE_REGEX.containsMatchIn(it) }
            ?: return emptyList()

        val orderedPageNums = resolveOrderedPageObjNumsXref(reader)
        if (orderedPageNums.isEmpty()) return emptyList()
        val pageObjToIdx = HashMap<Int, Int>(orderedPageNums.size)
        orderedPageNums.forEachIndexed { idx, objNum -> pageObjToIdx[objNum] = idx }

        val objMapView = object : AbstractMap<Int, PdfObjectInfo>() {
            override val entries: Set<Map.Entry<Int, PdfObjectInfo>> get() = emptySet()
            override fun get(key: Int): PdfObjectInfo? {
                val h = reader.readHeader(key) ?: return null
                return PdfObjectInfo(key, h)
            }
            override fun containsKey(key: Int): Boolean = reader.hasObject(key)
        }

        val catalogObj = PdfObjectInfo(rootNum, catalogHeader)
        return extractOutlinesFromCatalog(catalogObj, objMapView, pageObjToIdx)
    }

    private fun resolveOrderedPageObjNumsXref(reader: PdfXrefReader): List<Int> {
        val rootNum = Regex("/Root\\s+(\\d+)\\s+\\d+\\s+R")
            .find(reader.trailerHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val catalogHeader = rootNum?.let { reader.readHeader(it) }
        val rootPagesNum = catalogHeader?.let {
            Regex("/Pages\\s+(\\d+)\\s+\\d+\\s+R").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
        } ?: return emptyList()

        val ordered = mutableListOf<Int>()
        val visited = HashSet<Int>()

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
            if (!visited.add(objNum) || visited.size > 10_000 || ordered.size >= 4000) return
            val hdr = reader.readHeader(objNum) ?: return
            val isPagesNode = Regex("/Type\\s*/Pages\\b").containsMatchIn(hdr) || hdr.contains("/Kids")
            if (isPagesNode && hdr.contains("/Kids")) {
                val kidsBody = extractBracketBodyAfterKey(hdr, "/Kids").orEmpty()
                Regex("(\\d+)\\s+\\d+\\s+R").findAll(kidsBody).forEach { ref ->
                    ref.groupValues[1].toIntOrNull()?.let { traverse(it) }
                }
            } else if (Regex("/Type\\s*/Page\\b").containsMatchIn(hdr) || hdr.contains("/Contents")) {
                ordered.add(objNum)
            }
        }

        traverse(rootPagesNum)
        return ordered
    }

    private fun extractOutlinesWithParsedObjects(objects: Map<Int, PdfObjectInfo>): List<PdfOutlineBookmark> {
        val catalog = objects.values.firstOrNull {
            CATALOG_TYPE_REGEX.containsMatchIn(it.header)
        } ?: return emptyList()

        val pageObjs = resolveOrderedPageObjects(objects)
        if (pageObjs.isEmpty()) return emptyList()
        val pageObjToIdx = HashMap<Int, Int>(pageObjs.size)
        pageObjs.forEachIndexed { idx, obj -> pageObjToIdx[obj.objNum] = idx }

        return extractOutlinesFromCatalog(catalog, objects, pageObjToIdx)
    }

    private fun extractOutlinesFromCatalog(
        catalog: PdfObjectInfo,
        objects: Map<Int, PdfObjectInfo>,
        pageObjToIdx: Map<Int, Int>
    ): List<PdfOutlineBookmark> {
        val namedDests = collectNamedDestinations(catalog, objects, pageObjToIdx)

        val outlinesRef = OUTLINE_ROOT_REF_REGEX
            .find(catalog.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val outlinesRootHeader = outlinesRef?.let { objects[it]?.header }
            ?: if (catalog.header.contains("/Outlines")) catalog.header else null
        if (outlinesRootHeader.isNullOrBlank()) return emptyList()

        val firstRef = OUTLINE_FIRST_REGEX
            .find(outlinesRootHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return emptyList()

        val result = mutableListOf<PdfOutlineBookmark>()
        val visitedNodes = HashSet<Int>()
        val seenPerPage = HashSet<Pair<Int, String>>()

        fun walkOutline(nodeObjNum: Int?, level: Int) {
            var cursor = nodeObjNum
            while (cursor != null && result.size < 1500) {
                if (!visitedNodes.add(cursor)) break
                val node = objects[cursor] ?: break
                val titleToken = extractPdfStringTokenAfterKey(node.header, "/Title")
                val decodedTitle = titleToken?.let { decodeOutlineTitleToken(it) }.orEmpty()
                if (decodedTitle.isNotBlank()) {
                    val pageIdx = resolveOutlineDestinationPageIndex(
                        nodeHeader = node.header,
                        objects = objects,
                        pageObjToIdx = pageObjToIdx,
                        namedDests = namedDests
                    )
                    if (pageIdx != null && pageIdx in 0 until pageObjToIdx.size) {
                        val key = pageIdx to decodedTitle.lowercase()
                        if (seenPerPage.add(key)) {
                            result.add(
                                PdfOutlineBookmark(
                                    title = decodedTitle.take(140),
                                    pageIndex = pageIdx,
                                    level = level.coerceIn(1, 3)
                                )
                            )
                        }
                    }
                }
                val childFirst = OUTLINE_FIRST_REGEX
                    .find(node.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (childFirst != null && level < 4) {
                    walkOutline(childFirst, level + 1)
                }
                cursor = OUTLINE_NEXT_REGEX
                    .find(node.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }
        }

        walkOutline(firstRef, level = 1)
        return result
    }

    fun extractPagesFromFile(
        pdfFile: java.io.File,
        maxBudgetBytes: Long = 5L * 1024L * 1024L,
        maxPages: Int = 2000,
        pageIndices: Set<Int>? = null
    ): List<ExtractedPdfPage> {
        if (pdfFile.exists() && pdfFile.length() > 0L) {
            val xrefPages = runCatching {
                PdfXrefReader.open(pdfFile)?.use { reader ->
                    extractPagesWithXref(reader, maxPages = maxPages, targetPageIndices = pageIndices)
                        .takeIf { it.isNotEmpty() }
                }
            }.getOrNull()
            if (xrefPages != null) return xrefPages
        }
        val bytes = readPdfBudgetBytes(pdfFile, maxBudgetBytes)
        if (bytes.isEmpty()) return emptyList()
        return extractPages(bytes, maxPages = maxPages)
    }

    fun extractPages(pdfBytes: ByteArray, maxPages: Int = 2000): List<ExtractedPdfPage> {
        if (pdfBytes.isEmpty()) return emptyList()
        val objects = parseAndUnpackObjects(pdfBytes)
        return extractPagesWithParsedObjects(pdfBytes, objects, maxPages = maxPages)
    }

    private fun extractPagesWithParsedObjects(
        pdfBytes: ByteArray,
        objects: Map<Int, PdfObjectInfo>,
        maxPages: Int = 2000
    ): List<ExtractedPdfPage> {
        val safeMaxPages = maxPages.coerceIn(1, 2000)

        // Collect only CMaps explicitly referenced by /ToUnicode (never inflate images/fonts)
        val toUnicodeObjIds = LinkedHashSet<Int>()
        objects.values.forEach { obj ->
            if (toUnicodeObjIds.size < 256) {
                TO_UNICODE_REF_REGEX.findAll(obj.header).forEach { m ->
                    if (toUnicodeObjIds.size < 256) {
                        m.groupValues[1].toIntOrNull()?.let { toUnicodeObjIds.add(it) }
                    }
                }
            }
        }

        val cmapsByObj = mutableMapOf<Int, Map<Int, String>>()
        val fallbackCMap = mutableMapOf<Int, String>()

        for (cmapObjId in toUnicodeObjIds) {
            val obj = objects[cmapObjId] ?: continue
            val rawStream = obj.sliceStream(pdfBytes) ?: continue
            val streamBytes = tryInflate(rawStream, maxOutputBytes = 256 * 1024) ?: rawStream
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
            val targetPages = pageObjs.take(safeMaxPages)
            val lowHeap = availableHeapBytes() < 64L * 1024L * 1024L
            val workers = if (lowHeap) 1 else Runtime.getRuntime().availableProcessors().coerceIn(1, 2)
            val pages = if (targetPages.size >= 8 && workers > 1) {
                val pool = Executors.newFixedThreadPool(workers)
                try {
                    val futures = targetPages.mapIndexed { idx, pageObj ->
                        pool.submit<ExtractedPdfPage> {
                            try {
                                extractSinglePageFromObject(
                                    pageIndex = idx,
                                    pageObj = pageObj,
                                    objects = objects,
                                    pdfBytes = pdfBytes,
                                    cmapsByObj = cmapsByObj,
                                    fallbackCMap = fallbackCMap
                                )
                            } catch (_: OutOfMemoryError) {
                                ExtractedPdfPage(idx, "", emptyList(), hasImageObjects = false)
                            }
                        }
                    }
                    futures.map { it.get() }
                } finally {
                    pool.shutdown()
                }
            } else {
                targetPages.mapIndexed { idx, pageObj ->
                    try {
                        extractSinglePageFromObject(
                            pageIndex = idx,
                            pageObj = pageObj,
                            objects = objects,
                            pdfBytes = pdfBytes,
                            cmapsByObj = cmapsByObj,
                            fallbackCMap = fallbackCMap
                        )
                    } catch (_: OutOfMemoryError) {
                        ExtractedPdfPage(idx, "", emptyList(), hasImageObjects = false)
                    }
                }
            }
            if (pages.any { it.cleanText.isNotBlank() }) {
                return pages
            }
        }

        // Fallback: scan only small non-image/non-font streams containing BT/ET
        val fallbackPages = ArrayList<ExtractedPdfPage>(min(32, safeMaxPages))
        val streamObjects = objects.values
            .filter {
                it.hasStream &&
                    !it.header.contains("/Image", ignoreCase = true) &&
                    !it.header.contains("/ObjStm", ignoreCase = true) &&
                    !it.header.contains("/DCTDecode", ignoreCase = true) &&
                    !it.header.contains("/JPXDecode", ignoreCase = true) &&
                    !it.header.contains("/JBIG2Decode", ignoreCase = true) &&
                    !it.header.contains("/CCITTFaxDecode", ignoreCase = true) &&
                    !it.header.contains("/Length1", ignoreCase = true)
            }
            .sortedBy { it.objNum }

        var pageIdx = 0
        for (obj in streamObjects) {
            if (pageIdx >= safeMaxPages) break
            val raw = obj.sliceStream(pdfBytes) ?: continue
            val contentBytes = tryInflate(raw, maxOutputBytes = 512 * 1024) ?: raw
            val contentStr = String(contentBytes, Charsets.ISO_8859_1)
            if (!contentStr.contains("BT") || (!contentStr.contains("Tj") && !contentStr.contains("TJ"))) continue
            val built = buildPageFromContentStreams(
                pageIndex = pageIdx,
                streams = listOf(contentStr),
                mediaBox = floatArrayOf(0f, 0f, 595f, 842f),
                fontCMaps = emptyMap(),
                fallbackCMap = fallbackCMap
            )
            if (built.cleanText.isNotBlank()) {
                fallbackPages.add(built)
                pageIdx++
            }
        }
        return fallbackPages
    }

    private fun unpackObjStmObjects(
        objects: MutableMap<Int, PdfObjectInfo>,
        pdfBytes: ByteArray
    ) {
        val objStms = objects.values
            .filter { it.hasStream && it.header.contains("/ObjStm", ignoreCase = true) }
            .take(64)
        for (stm in objStms) {
            if (objects.size >= 35_000) break
            val firstOffset = Regex("/First\\s+(\\d+)").find(stm.header)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: continue
            val count = Regex("/N\\s+(\\d+)").find(stm.header)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: continue
            if (firstOffset <= 0 || count <= 0 || count > 500) continue
            val raw = stm.sliceStream(pdfBytes) ?: continue
            val inflated = tryInflate(raw, maxOutputBytes = 512 * 1024) ?: continue
            if (firstOffset >= inflated.size) continue
            val headerStr = String(inflated, 0, firstOffset, Charsets.ISO_8859_1)
            val bodyStr = String(inflated, firstOffset, inflated.size - firstOffset, Charsets.ISO_8859_1)
            val nums = Regex("\\d+").findAll(headerStr).mapNotNull { it.value.toIntOrNull() }.toList()
            val pairCount = min(count, nums.size / 2)
            for (i in 0 until pairCount) {
                val objNum = nums[i * 2]
                val startOff = nums[i * 2 + 1].coerceIn(0, bodyStr.length)
                val endOff = if (i + 1 < pairCount) {
                    nums[(i + 1) * 2 + 1].coerceIn(startOff, bodyStr.length)
                } else {
                    bodyStr.length
                }
                if (endOff > startOff && !objects.containsKey(objNum)) {
                    val subHeader = bodyStr.substring(startOff, min(endOff, startOff + 8192)).trim()
                    objects[objNum] = PdfObjectInfo(objNum = objNum, header = subHeader)
                }
            }
        }
    }

    private fun parseIndirectObjects(rawText: String, totalBytes: Int): Map<Int, PdfObjectInfo> {
        val map = LinkedHashMap<Int, PdfObjectInfo>()
        val objHeaderRegex = OBJ_HEADER_REGEX

        var prevObjNum = -1
        var prevBodyStart = -1

        fun finalizePrevious(nextStart: Int) {
            if (prevObjNum < 0 || prevBodyStart < 0) return
            val objNum = prevObjNum
            val bodyStart = prevBodyStart
            val rawEndObj = rawText.indexOf("endobj", startIndex = bodyStart)
            val endObjIdx = if (rawEndObj in bodyStart until nextStart) rawEndObj else nextStart
            val scanLimit = min(endObjIdx, bodyStart + 8192)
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
                val dictPart = if (endObjIdx - bodyStart <= 8192) {
                    rawText.substring(bodyStart, endObjIdx).trim()
                } else {
                    headerProbe.trim()
                }
                map[objNum] = PdfObjectInfo(objNum, dictPart)
            }
        }

        val maxObjects = 25_000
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

    internal fun findStreamKeyword(slice: String): Int {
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
            if (!visited.add(objNum) || visited.size > 5_000) return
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
        val headerLookup: (Int) -> String? = { objects[it]?.header }
        val mediaBox = parseEffectivePageBoxLookup(pageObj.header, headerLookup) ?: floatArrayOf(0f, 0f, 595f, 842f)
        val rotationDeg = parsePageRotationDegLookup(pageObj.header, headerLookup)

        val fontCMaps = LinkedHashMap<String, Map<Int, String>>()
        val singlePageMerged = LinkedHashMap<Int, String>()
        val namedFontRefs = collectNamedFontRefsLookup(pageObj.header, headerLookup)
        for ((fontKey, fontObjNum) in namedFontRefs) {
            val fontObj = objects[fontObjNum] ?: continue
            val toUniRef = TO_UNICODE_REF_REGEX
                .find(fontObj.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
            var cmapForFont = toUniRef?.let { cmapsByObj[it] }
            if (cmapForFont.isNullOrEmpty()) {
                cmapForFont = resolveFontEncodingFallbackMapLookup(fontObj.header, headerLookup)
            }
            if (!cmapForFont.isNullOrEmpty()) {
                if (fontKey.isNotEmpty()) fontCMaps[fontKey] = cmapForFont
                if (singlePageMerged.isEmpty()) singlePageMerged.putAll(cmapForFont)
            }
        }
        val activeFallback = when {
            fontCMaps.size == 1 -> fontCMaps.values.first()
            singlePageMerged.isNotEmpty() -> singlePageMerged
            else -> fallbackCMap
        }

        val streamRefs = collectContentStreamRefs(pageObj.header)
        val streams = streamRefs.distinct().take(16).mapNotNull { refId ->
            val raw = objects[refId]?.sliceStream(pdfBytes) ?: return@mapNotNull null
            val bytes = tryInflate(raw, maxOutputBytes = 2 * 1024 * 1024) ?: raw
            String(bytes, Charsets.ISO_8859_1)
        }

        return buildPageFromContentStreams(pageIndex, streams, mediaBox, fontCMaps, activeFallback, rotationDeg)
    }

    private fun collectContentStreamRefs(pageHeader: String): List<Int> {
        val streamRefs = mutableListOf<Int>()
        val contentsIdx = pageHeader.indexOf("/Contents")
        val arrayBody = if (contentsIdx >= 0) {
            val open = pageHeader.indexOf('[', startIndex = contentsIdx + 9)
            if (open >= 0 && open - (contentsIdx + 9) <= 16) {
                val close = pageHeader.indexOf(']', startIndex = open + 1)
                if (close > open) pageHeader.substring(open + 1, close) else null
            } else null
        } else null
        if (arrayBody != null) {
            Regex("(\\d+)\\s+\\d+\\s+R").findAll(arrayBody).forEach { m ->
                m.groupValues[1].toIntOrNull()?.let { streamRefs.add(it) }
            }
        } else {
            Regex("/Contents\\s+(\\d+)\\s+\\d+\\s+R").find(pageHeader)?.let { m ->
                m.groupValues[1].toIntOrNull()?.let { streamRefs.add(it) }
            }
        }
        return streamRefs
    }

    private fun resolveFontEncodingFallbackMapLookup(
        fontHeader: String,
        lookupHeader: (Int) -> String?
    ): Map<Int, String>? {
        val encRef = Regex("/Encoding\\s+(\\d+)\\s+\\d+\\s+R")
            .find(fontHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val encHeader = encRef?.let { lookupHeader(it) } ?: fontHeader
        if (!encHeader.contains("/Differences") && !encHeader.contains("/MacRomanEncoding")) {
            return null
        }
        val map = HashMap<Int, String>()
        if (encHeader.contains("/MacRomanEncoding")) {
            val macExtra = mapOf(
                0x80 to "Ä", 0x81 to "Å", 0x82 to "Ç", 0x83 to "É", 0x84 to "Ñ", 0x85 to "Ö",
                0x86 to "Ü", 0x87 to "á", 0x88 to "à", 0x89 to "â", 0x8A to "ä", 0x8B to "ã",
                0x8C to "å", 0x8D to "ç", 0x8E to "é", 0x8F to "è", 0x90 to "ê", 0x91 to "ë",
                0x92 to "í", 0x93 to "ì", 0x94 to "î", 0x95 to "ï", 0x96 to "ñ", 0x97 to "ó",
                0x98 to "ò", 0x99 to "ô", 0x9A to "ö", 0x9B to "õ", 0x9C to "ú", 0x9D to "ù",
                0x9E to "û", 0x9F to "ü", 0xD0 to "–", 0xD1 to "—", 0xD2 to "“", 0xD3 to "”"
            )
            map.putAll(macExtra)
        }
        val diffIdx = encHeader.indexOf("/Differences")
        if (diffIdx >= 0) {
            val open = encHeader.indexOf('[', startIndex = diffIdx + 12)
            val close = if (open >= 0) encHeader.indexOf(']', startIndex = open + 1) else -1
            if (open >= 0 && close > open) {
                val body = encHeader.substring(open + 1, close)
                var code = 0
                Regex("(\\d+)|/([A-Za-z0-9._]+)").findAll(body).forEach { m ->
                    val numStr = m.groupValues[1]
                    val glyph = m.groupValues[2]
                    if (numStr.isNotEmpty()) {
                        code = numStr.toIntOrNull() ?: code
                    } else if (glyph.isNotEmpty()) {
                        resolveGlyphNameToUnicode(glyph)?.let { uni ->
                            map[code] = uni
                        }
                        code++
                    }
                }
            }
        }
        return map.takeIf { it.isNotEmpty() }
    }

    private fun resolveGlyphNameToUnicode(glyph: String): String? {
        POSTSCRIPT_GLYPH_TO_UNICODE[glyph]?.let { return it }
        if (glyph.startsWith("uni") && glyph.length == 7) {
            val cp = glyph.substring(3).toIntOrNull(16) ?: return null
            if (cp in 0x0020..0xFFFF) return cp.toChar().toString()
        }
        if (glyph.length == 1) return glyph
        return null
    }

    private fun collectNamedFontRefsLookup(
        pageHeader: String,
        lookupHeader: (Int) -> String?
    ): List<Pair<String, Int>> {
        val visited = mutableSetOf<Int>()
        val fontRefs = mutableListOf<Pair<String, Int>>()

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

        val namedRefRegex = Regex("/([A-Za-z0-9._+\\-]+)\\s+(\\d+)\\s+\\d+\\s+R")

        fun scanText(text: String, depth: Int) {
            if (depth > 3) return
            val fontDictBody = extractDictAfterKey(text, "/Font")
            if (fontDictBody != null) {
                namedRefRegex.findAll(fontDictBody).forEach { m ->
                    m.groupValues[2].toIntOrNull()?.let { objId ->
                        fontRefs.add(m.groupValues[1] to objId)
                    }
                }
            }
            val fontObjRef = Regex("/Font\\s+(\\d+)\\s+\\d+\\s+R").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (fontObjRef != null && visited.add(fontObjRef)) {
                lookupHeader(fontObjRef)?.let { h ->
                    namedRefRegex.findAll(h).forEach { m ->
                        m.groupValues[2].toIntOrNull()?.let { objId ->
                            fontRefs.add(m.groupValues[1] to objId)
                        }
                    }
                }
            }
            val resRef = Regex("/Resources\\s+(\\d+)\\s+\\d+\\s+R").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (resRef != null && visited.add(resRef)) {
                lookupHeader(resRef)?.let { scanText(it, depth + 1) }
            }
        }

        scanText(pageHeader, 0)
        return fontRefs.distinct()
    }

    private fun parseBoxInChainLookup(
        header: String,
        lookupHeader: (Int) -> String?,
        boxKeyRegex: Regex
    ): FloatArray? {
        var curHeader: String? = header
        val visited = HashSet<Int>()
        for (depth in 0 until 8) {
            val h = curHeader ?: break
            boxKeyRegex.find(h)?.let { m ->
                val x1 = m.groupValues[1].toFloatOrNull() ?: 0f
                val y1 = m.groupValues[2].toFloatOrNull() ?: 0f
                val x2 = m.groupValues[3].toFloatOrNull() ?: 595f
                val y2 = m.groupValues[4].toFloatOrNull() ?: 842f
                val left = min(x1, x2)
                val right = max(x1, x2)
                val bottom = min(y1, y2)
                val top = max(y1, y2)
                if (right > left && top > bottom) return floatArrayOf(left, bottom, right, top)
            }
            val parentRef = Regex("/Parent\\s+(\\d+)\\s+\\d+\\s+R").find(h)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (parentRef == null || !visited.add(parentRef)) break
            curHeader = lookupHeader(parentRef)
        }
        return null
    }

    private fun parseEffectivePageBoxLookup(header: String, lookupHeader: (Int) -> String?): FloatArray? {
        val cropRegex = Regex("/CropBox\\s*\\[\\s*([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)\\s*\\]")
        val mediaRegex = Regex("/MediaBox\\s*\\[\\s*([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)\\s+([-\\d.]+)\\s*\\]")
        return parseBoxInChainLookup(header, lookupHeader, cropRegex) ?: parseBoxInChainLookup(header, lookupHeader, mediaRegex)
    }

    private fun parsePageRotationDegLookup(header: String, lookupHeader: (Int) -> String?): Int {
        val rotRegex = Regex("/Rotate\\s+(-?\\d+)\\b")
        var curHeader: String? = header
        val visited = HashSet<Int>()
        for (depth in 0 until 8) {
            val h = curHeader ?: break
            rotRegex.find(h)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { raw ->
                val norm = ((raw % 360) + 360) % 360
                return when {
                    norm in 45..134 -> 90
                    norm in 135..224 -> 180
                    norm in 225..314 -> 270
                    else -> 0
                }
            }
            val parentRef = Regex("/Parent\\s+(\\d+)\\s+\\d+\\s+R").find(h)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (parentRef == null || !visited.add(parentRef)) break
            curHeader = lookupHeader(parentRef)
        }
        return 0
    }

    private fun rotateNormalizedRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        rotationDeg: Int
    ): FloatArray {
        val l = left.coerceIn(0f, 1f)
        val t = top.coerceIn(0f, 1f)
        val r = right.coerceIn(l, 1f)
        val b = bottom.coerceIn(t, 1f)
        return when (rotationDeg) {
            90 -> floatArrayOf(1f - b, l, 1f - t, r)
            180 -> floatArrayOf(1f - r, 1f - b, 1f - l, 1f - t)
            270 -> floatArrayOf(t, 1f - r, b, 1f - l)
            else -> floatArrayOf(l, t, r, b)
        }
    }

    private fun buildPageFromContentStreams(
        pageIndex: Int,
        streams: List<String>,
        mediaBox: FloatArray,
        fontCMaps: Map<String, Map<Int, String>>,
        fallbackCMap: Map<Int, String>,
        rotationDeg: Int = 0
    ): ExtractedPdfPage {
        if (streams.isEmpty()) {
            return ExtractedPdfPage(pageIndex, "", emptyList(), hasImageObjects = false)
        }

        val combinedStream = streams.joinToString("\n")
        val hasImages = Regex("\\sDo\\b").containsMatchIn(combinedStream)

        val rawRuns = parseTextRunsFromContentStream(combinedStream, fontCMaps, fallbackCMap)
        if (rawRuns.isEmpty()) {
            return ExtractedPdfPage(pageIndex, "", emptyList(), hasImageObjects = hasImages)
        }

        val boxLeft = mediaBox[0]
        val boxBottom = mediaBox[1]
        val boxWidth = (mediaBox[2] - mediaBox[0]).coerceAtLeast(100f)
        val boxHeight = (mediaBox[3] - mediaBox[1]).coerceAtLeast(100f)

        // Exclude invisible bleed/printer slug text outside the visible CropBox/MediaBox
        val visibleRuns = rawRuns.filter { run ->
            val runRight = run.xPt + run.approxWidthPt
            val runTop = run.yPt + run.fontSizePt
            val runBot = run.yPt - run.fontSizePt * 0.5f
            runRight >= boxLeft - 6f && run.xPt <= mediaBox[2] + 6f &&
                runTop >= boxBottom - 6f && runBot <= mediaBox[3] + 6f
        }.ifEmpty { rawRuns }

        val displayRuns = if (rotationDeg == 0) {
            visibleRuns
        } else {
            val dispW = if (rotationDeg == 90 || rotationDeg == 270) boxHeight else boxWidth
            val dispH = if (rotationDeg == 90 || rotationDeg == 270) boxWidth else boxHeight
            visibleRuns.map { run ->
                val u0 = ((run.xPt - boxLeft) / boxWidth).coerceIn(0f, 1f)
                val u1 = (((run.xPt + run.approxWidthPt) - boxLeft) / boxWidth).coerceIn(u0, 1f)
                val vTop = (1f - (((run.yPt + run.fontSizePt * 0.88f) - boxBottom) / boxHeight)).coerceIn(0f, 1f)
                val vBot = (1f - (((run.yPt - run.fontSizePt * 0.24f) - boxBottom) / boxHeight)).coerceIn(vTop, 1f)
                val rot = rotateNormalizedRect(u0, vTop, u1, vBot, rotationDeg)
                val newXPt = rot[0] * dispW
                val newBaselineY = (1f - rot[3]) * dispH + run.fontSizePt * 0.24f
                run.copy(
                    xPt = newXPt,
                    yPt = newBaselineY,
                    approxWidthPt = ((rot[2] - rot[0]) * dispW).coerceAtLeast(run.fontSizePt * 0.2f)
                )
            }
        }
        val activeLeft = if (rotationDeg == 0) boxLeft else 0f
        val activeBottom = if (rotationDeg == 0) boxBottom else 0f
        val activeWidth = if (rotationDeg == 90 || rotationDeg == 270) boxHeight else boxWidth
        val activeHeight = if (rotationDeg == 90 || rotationDeg == 270) boxWidth else boxHeight

        val maxBoxesForPage = if (availableHeapBytes() < 48L * 1024L * 1024L) 520 else 950
        val lines = orderRunsInReadingFlow(
            displayRuns = displayRuns,
            activeLeft = activeLeft,
            activeWidth = activeWidth
        )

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
                val prevEndsHyphen = sb.endsWith("-")
                val prevLastNonWs = (sb.length - 1 downTo 0).firstOrNull { !sb[it].isWhitespace() }?.let { sb[it] }
                val prevEndsSentence = prevLastNonWs != null && prevLastNonWs in setOf('.', '!', '?', ':', '…', '»', '"', '\'', ')')
                val jumpedToNewColumn = dy < -prevLineFont * 2.5f
                val isParagraphGap = when {
                    prevEndsHyphen -> false
                    jumpedToNewColumn -> prevEndsSentence
                    prevEndsSentence -> dy > prevLineFont * 1.65f
                    else -> dy > prevLineFont * 2.0f
                }
                sb.append(if (isParagraphGap) "\n\n" else "\n")
            }

            data class CoalescedChunk(
                var text: String,
                val leftPt: Float,
                var rightPt: Float,
                var topPt: Float,
                var bottomPt: Float,
                var fontSizePt: Float,
                var spacerBefore: String = ""
            )

            val coalescedChunks = mutableListOf<CoalescedChunk>()
            for (run in orderedRuns) {
                val cleaned = run.text
                    .replace('\u0000', ' ')
                    .replace(CTRL_CHARS_REGEX, "")
                    .replace(LINE_WS_REGEX, " ")
                if (cleaned.isBlank()) continue

                val runRightPt = run.xPt + run.approxWidthPt
                val runTopPt = run.yPt + run.fontSizePt * 0.88f
                val runBottomPt = run.yPt - run.fontSizePt * 0.24f
                val prev = coalescedChunks.lastOrNull()
                if (prev == null) {
                    coalescedChunks.add(
                        CoalescedChunk(
                            text = cleaned,
                            leftPt = run.xPt,
                            rightPt = runRightPt,
                            topPt = runTopPt,
                            bottomPt = runBottomPt,
                            fontSizePt = run.fontSizePt
                        )
                    )
                } else {
                    val gap = run.xPt - prev.rightPt
                    val needsTabSpacer = gap > max(20f, run.fontSizePt * 1.45f)
                    val needsSpace = gap > max(2.8f, run.fontSizePt * 0.28f)
                    val endsOrStartsWithSpace = prev.text.lastOrNull()?.isWhitespace() == true ||
                        cleaned.firstOrNull()?.isWhitespace() == true
                    if (!needsSpace && !needsTabSpacer && !endsOrStartsWithSpace) {
                        prev.text += cleaned
                        prev.rightPt = max(prev.rightPt, runRightPt)
                        prev.topPt = max(prev.topPt, runTopPt)
                        prev.bottomPt = minOf(prev.bottomPt, runBottomPt)
                        prev.fontSizePt = max(prev.fontSizePt, run.fontSizePt)
                    } else {
                        val spacer = when {
                            needsTabSpacer && !endsOrStartsWithSpace -> "  "
                            needsSpace && !endsOrStartsWithSpace -> " "
                            else -> ""
                        }
                        coalescedChunks.add(
                            CoalescedChunk(
                                text = cleaned,
                                leftPt = run.xPt,
                                rightPt = runRightPt,
                                topPt = runTopPt,
                                bottomPt = runBottomPt,
                                fontSizePt = run.fontSizePt,
                                spacerBefore = spacer
                            )
                        )
                    }
                }
            }

            val lineWordPairs = mutableListOf<Pair<String, FloatArray>>()
            val lineTextBuilder = StringBuilder()

            for (chunk in coalescedChunks) {
                if (chunk.spacerBefore.isNotEmpty() && lineTextBuilder.isNotEmpty() && !lineTextBuilder.endsWith(" ")) {
                    lineTextBuilder.append(chunk.spacerBefore)
                }
                val chunkStartInLine = lineTextBuilder.length
                lineTextBuilder.append(chunk.text)
                val chunkLen = chunk.text.length.coerceAtLeast(1)

                if (wordBoxes.size < maxBoxesForPage) {
                    val runLeftNorm = ((chunk.leftPt - activeLeft) / activeWidth).coerceIn(0f, 0.98f)
                    val runWidthNorm = ((chunk.rightPt - chunk.leftPt) / activeWidth).coerceIn(0.008f, 1f - runLeftNorm)
                    val topNorm = (1f - ((chunk.topPt - activeBottom) / activeHeight)).coerceIn(0f, 0.98f)
                    val bottomNorm = (1f - ((chunk.bottomPt - activeBottom) / activeHeight)).coerceIn(topNorm + 0.008f, 1f)

                    val totalEstW = estimatePdfStringWidthPt(chunk.text, chunk.fontSizePt)
                        .coerceAtLeast(0.01f)
                    WORD_TOKEN_REGEX.findAll(chunk.text).forEach { m ->
                        if (wordBoxes.size + lineWordPairs.size < maxBoxesForPage) {
                            val prefixW = if (m.range.first > 0) {
                                estimatePdfStringWidthPt(chunk.text.substring(0, m.range.first), chunk.fontSizePt)
                            } else 0f
                            val wordW = estimatePdfStringWidthPt(m.value, chunk.fontSizePt)
                            val fracStart = (prefixW / totalEstW).coerceIn(0f, 0.99f)
                            val fracEnd = ((prefixW + wordW) / totalEstW).coerceIn(fracStart + 0.004f, 1f)
                            val wLeft = (runLeftNorm + runWidthNorm * fracStart).coerceIn(0f, 0.98f)
                            val wRight = (runLeftNorm + runWidthNorm * fracEnd).coerceIn(wLeft + 0.004f, 1f)
                            val wordStartIdx = chunkStartInLine + m.range.first
                            val wordEndIdx = chunkStartInLine + m.range.last + 1
                            lineWordPairs.add(
                                m.value to floatArrayOf(wLeft, topNorm, wRight, bottomNorm, wordStartIdx.toFloat(), wordEndIdx.toFloat())
                            )
                        }
                    }
                }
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
                                chapterCharEnd = lineOffsetInChapter + we,
                                calibrated = false
                            )
                        )
                    }
                }
                prevLineY = avgY
                prevLineFont = avgFont
            }
        }

        val collapsedText = collapseSpacedGlyphRuns(sb.toString().trim())
        val extractedText = com.example.ui.screens.repairSpacedUppercaseDropCaps(collapsedText)
        if (extractedText.isBlank() || isLikelyGarbledPdfText(extractedText)) {
            return ExtractedPdfPage(
                pageIndex = pageIndex,
                cleanText = "",
                wordBoxes = emptyList(),
                hasImageObjects = hasImages
            )
        }
        val alignedWordBoxes = if (extractedText != sb.toString().trim()) {
            OcrPdfEngine.alignOcrBoxesToChapterText(wordBoxes, extractedText, markCalibrated = false)
        } else {
            wordBoxes
        }
        return ExtractedPdfPage(
            pageIndex = pageIndex,
            cleanText = extractedText,
            wordBoxes = alignedWordBoxes,
            hasImageObjects = hasImages
        )
    }

    internal fun orderRunsInReadingFlow(
        displayRuns: List<TextRun>,
        activeLeft: Float,
        activeWidth: Float
    ): List<List<TextRun>> {
        val nonBlankRuns = displayRuns.filter { run ->
            run.text.any { ch -> !ch.isWhitespace() && ch != '\u0000' }
        }
        if (nonBlankRuns.isEmpty()) return emptyList()
        val sortedByY = nonBlankRuns.sortedWith(compareByDescending<TextRun> { it.yPt }.thenBy { it.xPt })
        val yRows = mutableListOf<MutableList<TextRun>>()
        for (run in sortedByY) {
            val tolerance = max(4.5f, run.fontSizePt * 0.48f)
            val targetLine = yRows.lastOrNull()?.let { prevLine ->
                val avgY = prevLine.map { it.yPt }.average().toFloat()
                if (abs(run.yPt - avgY) <= tolerance) prevLine else null
            }
            if (targetLine != null) {
                targetLine.add(run)
            } else {
                yRows.add(mutableListOf(run))
            }
        }

        data class RunSegment(
            val runs: List<TextRun>,
            val yPt: Float,
            val fontSizePt: Float,
            val leftPt: Float,
            val rightPt: Float,
            val topPt: Float,
            val bottomPt: Float,
            var columnSide: Int = 0
        )

        val segments = mutableListOf<RunSegment>()
        for (row in yRows) {
            val ordered = row.sortedBy { it.xPt }
            val currentGroup = mutableListOf<TextRun>()
            var groupRight = 0f

            fun flushGroup() {
                if (currentGroup.isEmpty()) return
                val avgY = currentGroup.map { it.yPt }.average().toFloat()
                val avgFont = currentGroup.map { it.fontSizePt }.average().toFloat().coerceIn(7f, 42f)
                val l = currentGroup.minOf { it.xPt }
                val r = currentGroup.maxOf { it.xPt + it.approxWidthPt }
                val t = currentGroup.maxOf { it.yPt + it.fontSizePt * 0.88f }
                val b = currentGroup.minOf { it.yPt - it.fontSizePt * 0.24f }
                segments.add(RunSegment(currentGroup.toList(), avgY, avgFont, l, r, t, b))
                currentGroup.clear()
            }

            for (run in ordered) {
                val runRight = run.xPt + run.approxWidthPt
                if (currentGroup.isEmpty()) {
                    currentGroup.add(run)
                    groupRight = runRight
                } else {
                    val gap = run.xPt - groupRight
                    val minFont = min(run.fontSizePt, currentGroup.last().fontSizePt)
                    val colSplitGap = max(6.5f, minFont * 0.68f)
                    if (gap > colSplitGap) {
                        flushGroup()
                        currentGroup.add(run)
                        groupRight = runRight
                    } else {
                        currentGroup.add(run)
                        groupRight = max(groupRight, runRight)
                    }
                }
            }
            flushGroup()
        }

        val items = segments.map { seg ->
            OcrPdfEngine.TwoColumnSpanItem(
                payload = seg,
                left = seg.leftPt - activeLeft,
                top = -seg.topPt,
                right = seg.rightPt - activeLeft,
                bottom = -seg.bottomPt,
                height = (seg.topPt - seg.bottomPt).coerceAtLeast(seg.fontSizePt)
            )
        }
        val orderedSegments = OcrPdfEngine.orderRectItemsInTwoColumnFlow(items, activeWidth) { seg, side ->
            seg.columnSide = side
        }

        // Re-join segments on the same Y-baseline if they share the same column assignment (e.g. single-column tables)
        val mergedLines = mutableListOf<MutableList<TextRun>>()
        var prevSeg: RunSegment? = null
        for (seg in orderedSegments) {
            val prev = prevSeg
            val tol = max(4.5f, seg.fontSizePt * 0.48f)
            val maxJoinGap = if (prev != null) {
                max(6.5f, min(seg.fontSizePt, prev.fontSizePt) * 0.68f)
            } else 6.5f
            val horizGap = if (prev != null) seg.leftPt - prev.rightPt else Float.MAX_VALUE
            val sameBaseline = prev != null &&
                prev.columnSide == seg.columnSide &&
                abs(seg.yPt - prev.yPt) <= tol &&
                horizGap >= -seg.fontSizePt * 0.6f &&
                horizGap <= maxJoinGap
            if (sameBaseline && mergedLines.isNotEmpty()) {
                mergedLines.last().addAll(seg.runs)
            } else {
                mergedLines.add(seg.runs.toMutableList())
            }
            prevSeg = seg
        }
        return mergedLines
    }

    private fun parseTextRunsFromContentStream(
        content: String,
        fontCMaps: Map<String, Map<Int, String>>,
        fallbackCMap: Map<Int, String>
    ): List<TextRun> {
        val runs = ArrayList<TextRun>(min(content.length / 16 + 16, 4000))

        val ctmStack = ArrayDeque<FloatArray>()
        val stateStack = ArrayDeque<FloatArray>()
        var ctm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)

        var inText = false
        var tm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        var tlm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        var fontSize = 11f
        var leading = 14f
        var charSpace = 0f
        var wordSpace = 0f
        var horizScale = 100f
        var activeFontName: String? = null

        val operands = mutableListOf<String>()

        fun num(idxFromEnd: Int): Float =
            operands.getOrNull(operands.size - 1 - idxFromEnd)?.toFloatOrNull() ?: 0f

        fun advanceTmByWidthPt(widthUserPt: Float, combined: FloatArray) {
            val scaleX = hypot(combined[0], combined[1]).coerceAtLeast(0.01f)
            val dt = widthUserPt / scaleX
            tm = multiplyMatrices(floatArrayOf(1f, 0f, 0f, 1f, dt, 0f), tm)
        }

        forEachContentStreamToken(content) { tok ->
            if (runs.size >= 10_000) return@forEachContentStreamToken false
            when (tok) {
                "q" -> {
                    if (ctmStack.size < 64) {
                        ctmStack.addLast(ctm.copyOf())
                        stateStack.addLast(floatArrayOf(charSpace, wordSpace, horizScale, leading, fontSize))
                    }
                    operands.clear()
                }
                "Q" -> {
                    if (ctmStack.isNotEmpty()) ctm = ctmStack.removeLast()
                    if (stateStack.isNotEmpty()) {
                        val st = stateStack.removeLast()
                        charSpace = st[0]; wordSpace = st[1]; horizScale = st[2]; leading = st[3]; fontSize = st[4]
                    }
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
                "Tc" -> {
                    if (operands.isNotEmpty()) charSpace = num(0)
                    operands.clear()
                }
                "Tw" -> {
                    if (operands.isNotEmpty()) wordSpace = num(0)
                    operands.clear()
                }
                "Tz" -> {
                    if (operands.isNotEmpty()) horizScale = num(0).coerceIn(10f, 300f)
                    operands.clear()
                }
                "Tf" -> {
                    if (operands.size >= 2) {
                        val fName = operands[operands.size - 2].trimStart('/')
                        if (fName.isNotBlank()) activeFontName = fName
                        fontSize = abs(num(0)).takeIf { it in 0.01f..500f } ?: fontSize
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
                        if (tok == "\"") {
                            if (operands.size >= 3) {
                                wordSpace = num(2)
                                charSpace = num(1)
                            }
                            val tr = floatArrayOf(1f, 0f, 0f, 1f, 0f, -leading)
                            tlm = multiplyMatrices(tr, tlm)
                            tm = tlm.copyOf()
                        } else if (tok == "'") {
                            val tr = floatArrayOf(1f, 0f, 0f, 1f, 0f, -leading)
                            tlm = multiplyMatrices(tr, tlm)
                            tm = tlm.copyOf()
                        }
                        val activeMap = activeFontName?.let { fontCMaps[it] } ?: fallbackCMap
                        val decoded = decodePdfTextOperand(operands.last(), activeMap)
                        if (decoded.isNotEmpty()) {
                            val combined = multiplyMatrices(tm, ctm)
                            val effScaleY = hypot(combined[2], combined[3]).coerceAtLeast(0.01f)
                            val effFont = (fontSize * effScaleY).coerceIn(5f, 72f)
                            val hz = (horizScale / 100f).coerceIn(0.25f, 3f)
                            val widthPt = estimatePdfStringWidthPt(
                                text = decoded,
                                fontSizePt = effFont,
                                charSpacePt = charSpace * effScaleY,
                                wordSpacePt = wordSpace * effScaleY,
                                horizScaleFactor = hz
                            ).coerceAtLeast(effFont * 0.25f)
                            runs.add(
                                TextRun(
                                    text = decoded,
                                    xPt = combined[4],
                                    yPt = combined[5],
                                    fontSizePt = effFont,
                                    approxWidthPt = widthPt
                                )
                            )
                            advanceTmByWidthPt(widthPt, combined)
                        }
                    }
                    operands.clear()
                }
                "TJ" -> {
                    if (inText && operands.isNotEmpty()) {
                        val rawArr = operands.last()
                        val partSb = StringBuilder()
                        var kerningOffsetPts = 0f
                        val activeMap = activeFontName?.let { fontCMaps[it] } ?: fallbackCMap
                        val hz = (horizScale / 100f).coerceIn(0.25f, 3f)

                        fun flushPiece(extraKernPts: Float) {
                            val combined = multiplyMatrices(tm, ctm)
                            val effScaleY = hypot(combined[2], combined[3]).coerceAtLeast(0.01f)
                            val effFont = (fontSize * effScaleY).coerceIn(5f, 72f)
                            val pieceText = partSb.toString()
                            if (pieceText.isNotEmpty()) {
                                val baseW = estimatePdfStringWidthPt(
                                    text = pieceText,
                                    fontSizePt = effFont,
                                    charSpacePt = charSpace * effScaleY,
                                    wordSpacePt = wordSpace * effScaleY,
                                    horizScaleFactor = hz
                                )
                                val widthPt = (baseW + kerningOffsetPts).coerceAtLeast(effFont * 0.25f)
                                runs.add(
                                    TextRun(
                                        text = pieceText,
                                        xPt = combined[4],
                                        yPt = combined[5],
                                        fontSizePt = effFont,
                                        approxWidthPt = widthPt
                                    )
                                )
                                advanceTmByWidthPt(widthPt + extraKernPts * (effFont / fontSize.coerceAtLeast(1f)), combined)
                                partSb.clear()
                            } else if (extraKernPts != 0f) {
                                advanceTmByWidthPt(extraKernPts * (effFont / fontSize.coerceAtLeast(1f)), combined)
                            }
                            kerningOffsetPts = 0f
                        }

                        for (part in tokenizeTjArray(rawArr)) {
                            if (runs.size >= 10_000) break
                            if (part.startsWith("(") || part.startsWith("<")) {
                                partSb.append(decodePdfTextOperand(part, activeMap))
                            } else {
                                val kern = part.toFloatOrNull() ?: 0f
                                val kernShiftUnscaled = (-kern / 1000f) * fontSize * hz
                                if (kern <= -240f) {
                                    flushPiece(kernShiftUnscaled)
                                } else {
                                    val combined = multiplyMatrices(tm, ctm)
                                    val effScaleY = hypot(combined[2], combined[3]).coerceAtLeast(0.01f)
                                    kerningOffsetPts += kernShiftUnscaled * effScaleY
                                }
                            }
                        }
                        if (partSb.isNotEmpty()) {
                            flushPiece(0f)
                        }
                    }
                    operands.clear()
                }
                else -> {
                    val isOperator = tok.firstOrNull()?.isLetter() == true &&
                        tok != "true" && tok != "false" && tok != "null"
                    if (isOperator) {
                        operands.clear()
                    } else if (operands.size < 32) {
                        operands.add(tok)
                    }
                }
            }
            true
        }
        return runs
    }

    private inline fun forEachContentStreamToken(s: String, onToken: (String) -> Boolean) {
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
                    if (!onToken(s.substring(start, i.coerceAtMost(n)))) return
                }
                ch == '<' -> {
                    if (i + 1 < n && s[i + 1] == '<') {
                        if (!onToken("<<")) return
                        i += 2
                    } else {
                        val start = i++
                        while (i < n && s[i] != '>') i++
                        if (i < n) i++
                        if (!onToken(s.substring(start, i.coerceAtMost(n)))) return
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
                    if (!onToken(s.substring(start, i.coerceAtMost(n)))) return
                }
                else -> {
                    val start = i++
                    while (i < n && !s[i].isWhitespace() && s[i] !in CONTENT_DELIMITERS) {
                        i++
                    }
                    if (!onToken(s.substring(start, i.coerceAtMost(n)))) return
                }
            }
        }
    }

    private val CONTENT_DELIMITERS = charArrayOf('(', ')', '<', '>', '[', ']', '%', '/')

    private fun tokenizeTjArray(rawArr: String): List<String> {
        val inner = rawArr.removePrefix("[").removeSuffix("]")
        val out = ArrayList<String>(16)
        forEachContentStreamToken(inner) { tok ->
            out.add(tok)
            out.size < 4096
        }
        return out
    }

    private fun sanitizeDecodedPdfString(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch == '\t' || ch == '\n' || ch == '\r' || ch.code >= 32) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun decodePdfTextOperand(token: String, cmap: Map<Int, String>): String {
        if (token.startsWith("(") && token.endsWith(")")) {
            val inner = token.substring(1, token.length - 1)
            val bytes = parseLiteralPdfStringBytes(inner)
            val hasTwoByteKeys = cmap.keys.any { it > 0xFF }
            if (cmap.isNotEmpty() && hasTwoByteKeys && bytes.size >= 2 && bytes.size % 2 == 0) {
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
                    return sanitizeDecodedPdfString(mapped.toString())
                }
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return sanitizeDecodedPdfString(String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE))
            }
            // Apply 1-byte /Differences or single-byte CMap first when available
            if (cmap.isNotEmpty() && cmap.keys.any { it in 0..255 }) {
                val singleMapped = StringBuilder()
                var hits1 = 0
                for (b in bytes) {
                    val code = b.toInt() and 0xFF
                    val mapped = cmap[code]
                    if (mapped != null) {
                        singleMapped.append(mapped)
                        hits1++
                    } else if (code >= 32) {
                        singleMapped.append(code.toChar())
                    }
                }
                if (hits1 > 0) return sanitizeDecodedPdfString(singleMapped.toString())
            }
            val cp1252 = runCatching { String(bytes, Charset.forName("windows-1252")) }
                .getOrElse { String(bytes, Charsets.ISO_8859_1) }
            // Guard against raw 2-byte big-endian UTF-16 or CID glyph IDs (\u0000A\u0000B...)
            val nullBytes = bytes.count { it.toInt() == 0 }
            if (bytes.size >= 4 && nullBytes * 3 >= bytes.size) {
                val utf16 = runCatching { String(bytes, Charsets.UTF_16BE) }.getOrNull().orEmpty()
                val cleaned16 = sanitizeDecodedPdfString(utf16)
                if (cleaned16.count { it.isLetterOrDigit() } >= 2 && !isLikelyGarbledPdfText(cleaned16)) {
                    return cleaned16
                }
                return ""
            }
            return sanitizeDecodedPdfString(cp1252)
        }

        if (token.startsWith("<") && token.endsWith(">")) {
            val hex = token.substring(1, token.length - 1).replace(Regex("\\s+"), "")
            if (hex.isEmpty()) return ""
            val paddedHex = if (hex.length % 2 == 1) "${hex}0" else hex
            val bytes = ByteArray(paddedHex.length / 2) { idx ->
                paddedHex.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return sanitizeDecodedPdfString(String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE))
            }
            if (cmap.isNotEmpty()) {
                if (bytes.size % 2 == 0) {
                    val totalGlyphs = (bytes.size / 2).coerceAtLeast(1)
                    val twoByteSb = StringBuilder()
                    var hits = 0
                    for (i in bytes.indices step 2) {
                        val code = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                        val mapped = cmap[code]
                        if (mapped != null) {
                            twoByteSb.append(mapped)
                            hits++
                        } else if (code == 3) {
                            twoByteSb.append(' ')
                        }
                    }
                    if (hits > 0 && hits * 3 >= totalGlyphs) {
                        return sanitizeDecodedPdfString(twoByteSb.toString())
                    }
                }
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
                if (hits1 > 0 && hits1 * 3 >= bytes.size.coerceAtLeast(1)) {
                    return sanitizeDecodedPdfString(oneByteSb.toString())
                }
            }
            // Without CMap: reject raw Identity-H glyph-index binary blobs (\u0000\u001D...)
            val evenZeroCount = (0 until bytes.size step 2).count { bytes[it].toInt() == 0 }
            if (bytes.size >= 4 && bytes.size % 2 == 0 && evenZeroCount * 2 >= bytes.size / 2) {
                return ""
            }
            val iso = sanitizeDecodedPdfString(String(bytes, Charsets.ISO_8859_1))
            val printableLetters = iso.count { it.isLetterOrDigit() || it.isWhitespace() || it in ".,;:!?-()" }
            return if (iso.isNotEmpty() && printableLetters * 4 >= iso.length * 3) iso else ""
        }

        return ""
    }

    fun isLikelyGarbledPdfText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val tokens = Regex("\\S+").findAll(trimmed).map { it.value }.toList()
        if (tokens.isEmpty()) return true
        val nonWsCount = trimmed.count { !it.isWhitespace() }.coerceAtLeast(1)
        val weirdControlOrRepl = trimmed.count {
            it == '\uFFFD' || (it.code < 32 && it != '\n' && it != '\t' && it != '\r')
        }
        if (weirdControlOrRepl * 10 >= nonWsCount) return true

        val letterCount = trimmed.count { it.isLetter() }
        val symbolOnlyTokens = tokens.count { tok -> tok.none { it.isLetterOrDigit() } }
        if (tokens.size >= 10 && symbolOnlyTokens * 2 >= tokens.size && letterCount < tokens.size) {
            return true
        }

        if (tokens.size >= 8) {
            val singleCharTokens = tokens.count { tok -> tok.length == 1 }
            val realMultiWords = tokens.count { tok -> tok.count { it.isLetter() } >= 4 }
            if (singleCharTokens * 100 >= tokens.size * 48 && realMultiWords * 5 < tokens.size) {
                return true
            }
        }

        if (letterCount >= 28) {
            val vowels = trimmed.count {
                it.lowercaseChar() in "aeiouyáéíóúâêôãõàüäëïö"
            }
            // Normal Portuguese/English/Spanish/French/German/Italian prose has ~35-50% vowels
            if (vowels * 100 < letterCount * 14) {
                return true
            }
        }
        return false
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

    internal fun tryInflate(compressed: ByteArray, maxOutputBytes: Int = 512 * 1024): ByteArray? {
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

    private val POSTSCRIPT_GLYPH_TO_UNICODE = mapOf(
        "space" to " ",
        "exclam" to "!",
        "quotedbl" to "\"",
        "numbersign" to "#",
        "dollar" to "$",
        "percent" to "%",
        "ampersand" to "&",
        "quotesingle" to "'",
        "quoteright" to "’",
        "quoteleft" to "‘",
        "quotedblleft" to "“",
        "quotedblright" to "”",
        "parenleft" to "(",
        "parenright" to ")",
        "comma" to ",",
        "hyphen" to "-",
        "endash" to "–",
        "emdash" to "—",
        "period" to ".",
        "slash" to "/",
        "colon" to ":",
        "semicolon" to ";",
        "question" to "?",
        "at" to "@",
        "aacute" to "á",
        "agrave" to "à",
        "acircumflex" to "â",
        "atilde" to "ã",
        "adieresis" to "ä",
        "Aacute" to "Á",
        "Agrave" to "À",
        "Acircumflex" to "Â",
        "Atilde" to "Ã",
        "ccedilla" to "ç",
        "Ccedilla" to "Ç",
        "eacute" to "é",
        "egrave" to "è",
        "ecircumflex" to "ê",
        "edieresis" to "ë",
        "Eacute" to "É",
        "Ecircumflex" to "Ê",
        "iacute" to "í",
        "igrave" to "ì",
        "icircumflex" to "î",
        "idieresis" to "ï",
        "Iacute" to "Í",
        "ntilde" to "ñ",
        "Ntilde" to "Ñ",
        "oacute" to "ó",
        "ograve" to "ò",
        "ocircumflex" to "ô",
        "otilde" to "õ",
        "odieresis" to "ö",
        "Oacute" to "Ó",
        "Ocircumflex" to "Ô",
        "Otilde" to "Õ",
        "uacute" to "ú",
        "ugrave" to "ù",
        "ucircumflex" to "û",
        "udieresis" to "ü",
        "Uacute" to "Ú",
        "fi" to "fi",
        "fl" to "fl",
        "ff" to "ff",
        "ffi" to "ffi",
        "ffl" to "ffl",
        "bullet" to "•",
        "ellipsis" to "…"
    )

    internal fun collapseSpacedGlyphRuns(input: String): String {
        if (input.length < 7) return input
        return input.replace(
            Regex("""(?<![\p{L}\p{N}])(\p{Lu}(?:\s+\p{Lu}){3,})(?![\p{L}\p{N}])""")
        ) { m ->
            m.value.filter { !it.isWhitespace() }
        }
    }

    private fun extractPdfStringTokenAfterKey(header: String, key: String): String? {
        val kIdx = Regex("${Regex.escape(key)}(?=[\\s(<])").find(header)?.range?.first ?: return null
        var i = kIdx + key.length
        while (i < header.length && header[i].isWhitespace()) i++
        if (i >= header.length) return null
        return when (header[i]) {
            '(' -> {
                val start = i++
                var depth = 1
                while (i < header.length && depth > 0) {
                    val c = header[i]
                    if (c == '\\') {
                        i += 2
                    } else {
                        if (c == '(') depth++ else if (c == ')') depth--
                        i++
                    }
                }
                header.substring(start, i.coerceAtMost(header.length))
            }
            '<' -> {
                val start = i++
                while (i < header.length && header[i] != '>') i++
                if (i < header.length) i++
                header.substring(start, i.coerceAtMost(header.length))
            }
            else -> null
        }
    }

    private fun decodeOutlineTitleToken(token: String): String {
        val decoded = when {
            token.startsWith("(") && token.endsWith(")") && token.length >= 2 -> {
                val bytes = parseLiteralPdfStringBytes(token.substring(1, token.length - 1))
                when {
                    bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                        String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                    bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                        String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
                    else -> runCatching { String(bytes, Charset.forName("windows-1252")) }
                        .getOrElse { String(bytes, Charsets.ISO_8859_1) }
                }
            }
            token.startsWith("<") && token.endsWith(">") && token.length >= 2 -> {
                val hex = token.substring(1, token.length - 1).replace(Regex("\\s+"), "")
                val padded = if (hex.length % 2 == 1) "${hex}0" else hex
                val bytes = ByteArray(padded.length / 2) { idx ->
                    padded.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
                }
                if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                } else {
                    String(bytes, Charset.forName("windows-1252"))
                }
            }
            else -> ""
        }
        val clean = sanitizeDecodedPdfString(decoded)
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return com.example.ui.screens.repairSpacedUppercaseDropCaps(collapseSpacedGlyphRuns(clean))
    }

    private fun collectNamedDestinations(
        catalog: PdfObjectInfo,
        objects: Map<Int, PdfObjectInfo>,
        pageObjToIdx: Map<Int, Int>
    ): Map<String, Int> {
        val result = HashMap<String, Int>()

        val destsObjId = Regex("/Dests\\s+(\\d+)\\s+\\d+\\s+R")
            .find(catalog.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (destsObjId != null) {
            objects[destsObjId]?.header?.let { h ->
                Regex("/([^\\s/\\[\\]<>()]+)\\s*\\[\\s*(\\d+)\\s+\\d+\\s+R").findAll(h).forEach { m ->
                    val pageIdx = m.groupValues[2].toIntOrNull()?.let { pageObjToIdx[it] }
                    if (pageIdx != null) result[m.groupValues[1]] = pageIdx
                }
                Regex("/([^\\s/\\[\\]<>()]+)\\s+(\\d+)\\s+\\d+\\s+R").findAll(h).forEach { m ->
                    val targetObj = m.groupValues[2].toIntOrNull()?.let { objects[it] }
                    val pageObj = targetObj?.header?.let {
                        Regex("\\[\\s*(\\d+)\\s+\\d+\\s+R").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    }
                    val pageIdx = pageObj?.let { pageObjToIdx[it] }
                    if (pageIdx != null) result[m.groupValues[1]] = pageIdx
                }
            }
        }

        val namesDictId = Regex("/Names\\s+(\\d+)\\s+\\d+\\s+R")
            .find(catalog.header)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val namesRootHeader = namesDictId?.let { objects[it]?.header } ?: catalog.header
        val destsTreeId = Regex("/Dests\\s+(\\d+)\\s+\\d+\\s+R")
            .find(namesRootHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()

        if (destsTreeId != null && destsTreeId != destsObjId) {
            val visited = HashSet<Int>()
            val queue = ArrayDeque<Int>()
            queue.add(destsTreeId)
            while (queue.isNotEmpty() && visited.size < 96) {
                val id = queue.removeFirst()
                if (!visited.add(id)) continue
                val nodeHeader = objects[id]?.header ?: continue
                Regex("/Kids\\s*\\[([^\\]]*)\\]").find(nodeHeader)?.groupValues?.getOrNull(1)?.let { kids ->
                    Regex("(\\d+)\\s+\\d+\\s+R").findAll(kids).forEach { m ->
                        m.groupValues[1].toIntOrNull()?.let { queue.add(it) }
                    }
                }
                Regex("\\(([^)]{1,120})\\)\\s*\\[\\s*(\\d+)\\s+\\d+\\s+R").findAll(nodeHeader).forEach { m ->
                    val pageIdx = m.groupValues[2].toIntOrNull()?.let { pageObjToIdx[it] }
                    if (pageIdx != null) result[m.groupValues[1]] = pageIdx
                }
                Regex("\\(([^)]{1,120})\\)\\s+(\\d+)\\s+\\d+\\s+R").findAll(nodeHeader).forEach { m ->
                    val destObj = m.groupValues[2].toIntOrNull()?.let { objects[it] }
                    val pageObj = destObj?.header?.let {
                        Regex("\\[\\s*(\\d+)\\s+\\d+\\s+R").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    }
                    val pageIdx = pageObj?.let { pageObjToIdx[it] }
                    if (pageIdx != null) result[m.groupValues[1]] = pageIdx
                }
            }
        }
        return result
    }

    private fun resolveOutlineDestinationPageIndex(
        nodeHeader: String,
        objects: Map<Int, PdfObjectInfo>,
        pageObjToIdx: Map<Int, Int>,
        namedDests: Map<String, Int>
    ): Int? {
        fun resolveSpec(specContainer: String): Int? {
            Regex("/(?:Dest|D)\\s*\\[\\s*(\\d+)\\s+\\d+\\s+R").find(specContainer)?.groupValues?.getOrNull(1)
                ?.toIntOrNull()?.let { objNum -> pageObjToIdx[objNum] }?.let { return it }

            Regex("/(?:Dest|D)\\s+(\\d+)\\s+\\d+\\s+R").find(specContainer)?.groupValues?.getOrNull(1)
                ?.toIntOrNull()?.let { destObjId ->
                    val destHeader = objects[destObjId]?.header
                    val pageNum = destHeader?.let {
                        Regex("\\[\\s*(\\d+)\\s+\\d+\\s+R").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    }
                    pageNum?.let { pageObjToIdx[it] }?.let { return it }
                }

            val namedParen = extractPdfStringTokenAfterKey(specContainer, "/Dest")
                ?: extractPdfStringTokenAfterKey(specContainer, "/D")
            if (namedParen != null) {
                val key = decodeOutlineTitleToken(namedParen)
                namedDests[key]?.let { return it }
                val rawInner = if (namedParen.startsWith("(") && namedParen.endsWith(")")) {
                    namedParen.substring(1, namedParen.length - 1)
                } else namedParen
                namedDests[rawInner]?.let { return it }
            }

            Regex("/(?:Dest|D)\\s*/([^\\s/\\[\\]<>()]+)").find(specContainer)?.groupValues?.getOrNull(1)
                ?.let { key -> namedDests[key]?.let { return it } }

            return null
        }

        resolveSpec(nodeHeader)?.let { return it }

        val actionRef = Regex("/A\\s+(\\d+)\\s+\\d+\\s+R")
            .find(nodeHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (actionRef != null) {
            objects[actionRef]?.header?.let { actionHeader ->
                resolveSpec(actionHeader)?.let { return it }
            }
        }
        return null
    }
}
