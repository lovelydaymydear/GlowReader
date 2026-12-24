package com.example.engine

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Low-memory random-access PDF indirect object reader backed by the PDF cross-reference table
 * (classic ASCII `xref` + `/Prev` chains, plus PDF 1.5+ `/Type /XRef` streams and `/ObjStm`).
 *
 * Allows extracting text, `/ToUnicode` CMaps, and outlines from large PDFs (30 MB – 500+ MB)
 * without loading the entire file or embedded JPEG/font streams into the Android heap.
 */
internal class PdfXrefReader private constructor(
    private val raf: RandomAccessFile,
    private val fileLength: Long,
    private val directOffsets: Map<Int, Long>,
    private val compressedEntries: Map<Int, CompressedObjRef>,
    val trailerHeader: String
) : Closeable {

    data class CompressedObjRef(val objStmNum: Int, val indexInStm: Int)

    data class ParsedObject(
        val objNum: Int,
        val header: String,
        val hasStream: Boolean = false
    )

    private val headerCache = object : LinkedHashMap<Int, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, String>?): Boolean = size > 1200
    }

    private val objStmCache = object : LinkedHashMap<Int, Map<Int, String>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Map<Int, String>>?): Boolean = size > 8
    }

    private val lengthCache = HashMap<Int, Int>()
    private val lock = Any()

    fun hasObject(objNum: Int): Boolean =
        directOffsets.containsKey(objNum) || compressedEntries.containsKey(objNum)

    fun allObjectNumbers(): IntArray {
        val total = directOffsets.size + compressedEntries.size
        val out = IntArray(total)
        var i = 0
        for (k in directOffsets.keys) out[i++] = k
        for (k in compressedEntries.keys) out[i++] = k
        return out
    }

    fun readHeader(objNum: Int): String? = synchronized(lock) {
        headerCache[objNum]?.let { return it }
        val loaded = loadHeaderLocked(objNum) ?: return null
        headerCache[objNum] = loaded
        return loaded
    }

    fun readStreamBytes(objNum: Int, maxOutputBytes: Int = 4 * 1024 * 1024): ByteArray? = synchronized(lock) {
        val off = directOffsets[objNum] ?: return null
        val raw = readRawStreamSliceLocked(off, maxRawBytes = 4 * 1024 * 1024) ?: return null
        val dict = raw.first
        val streamData = raw.second
        if (headerCache[objNum] == null) headerCache[objNum] = dict
        if (dict.contains("/FlateDecode", ignoreCase = true)) {
            val inflated = PdfLayoutExtractor.tryInflate(streamData, maxOutputBytes = maxOutputBytes)
            if (inflated != null) {
                val predictor = PREDICTOR_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
                if (predictor in 10..15) {
                    val columns = COLUMNS_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
                    return decodePngPredictor(inflated, columns) ?: inflated
                }
                return inflated
            }
            return null
        }
        return if (streamData.size <= maxOutputBytes) streamData else streamData.copyOf(maxOutputBytes)
    }

    fun readHeaderAndHasStream(objNum: Int): ParsedObject? = synchronized(lock) {
        val off = directOffsets[objNum]
        if (off != null) {
            val cached = headerCache[objNum]
            if (cached != null && !isImageOrHeavyBinaryDict(cached)) {
                val hasStream = cached.contains("/Length") && !cached.contains("/Type /Page")
                return ParsedObject(objNum, cached, hasStream)
            }
            val headBytes = readBytesAtLocked(off, min(8192, (fileLength - off).coerceAtLeast(0L).toInt()))
                ?: return null
            val headStr = String(headBytes, Charsets.ISO_8859_1)
            val bodyStart = skipObjHeaderPrefix(headStr)
            val endObjIdx = headStr.indexOf("endobj", startIndex = bodyStart)
            val limit = if (endObjIdx >= bodyStart) endObjIdx else headStr.length
            val probe = headStr.substring(bodyStart, limit)
            val stmIdx = PdfLayoutExtractor.findStreamKeyword(probe)
            val dict = if (stmIdx >= 0) probe.substring(0, stmIdx).trim() else probe.trim()
            headerCache[objNum] = dict
            return ParsedObject(objNum, dict, hasStream = stmIdx >= 0 && !isImageOrHeavyBinaryDict(dict))
        }
        val hdr = readHeader(objNum) ?: return null
        return ParsedObject(objNum, hdr, hasStream = false)
    }

    private fun loadHeaderLocked(objNum: Int): String? {
        val off = directOffsets[objNum]
        if (off != null) {
            if (off < 0L || off >= fileLength) return null
            val chunkSize = min(16384, (fileLength - off).coerceAtLeast(0L).toInt())
            val headBytes = readBytesAtLocked(off, chunkSize) ?: return null
            val headStr = String(headBytes, Charsets.ISO_8859_1)
            val bodyStart = skipObjHeaderPrefix(headStr)
            val endObjIdx = headStr.indexOf("endobj", startIndex = bodyStart)
            val stmIdx = PdfLayoutExtractor.findStreamKeyword(
                if (endObjIdx >= bodyStart) headStr.substring(bodyStart, endObjIdx)
                else headStr.substring(bodyStart)
            )
            val rawDict = when {
                stmIdx >= 0 -> headStr.substring(bodyStart, bodyStart + stmIdx).trim()
                endObjIdx >= bodyStart -> headStr.substring(bodyStart, endObjIdx).trim()
                else -> headStr.substring(bodyStart).trim()
            }
            if (stmIdx < 0 && endObjIdx < 0 && off + chunkSize < fileLength) {
                // Rare large non-stream dictionary (e.g., big outline or /Names dict): read up to 64 KB
                val biggerSize = min(65536, (fileLength - off).toInt())
                val biggerBytes = readBytesAtLocked(off, biggerSize) ?: return rawDict
                val bigStr = String(biggerBytes, Charsets.ISO_8859_1)
                val bStart = skipObjHeaderPrefix(bigStr)
                val bEnd = bigStr.indexOf("endobj", startIndex = bStart)
                val bStm = PdfLayoutExtractor.findStreamKeyword(
                    if (bEnd >= bStart) bigStr.substring(bStart, bEnd) else bigStr.substring(bStart)
                )
                return when {
                    bStm >= 0 -> bigStr.substring(bStart, bStart + bStm).trim()
                    bEnd >= bStart -> bigStr.substring(bStart, bEnd).trim()
                    else -> bigStr.substring(bStart).trim()
                }
            }
            return rawDict
        }

        val comp = compressedEntries[objNum] ?: return null
        val stmMap = objStmCache[comp.objStmNum] ?: run {
            val unpacked = unpackObjStmLocked(comp.objStmNum) ?: return null
            objStmCache[comp.objStmNum] = unpacked
            unpacked
        }
        return stmMap[objNum]
    }

    private fun unpackObjStmLocked(objStmNum: Int): Map<Int, String>? {
        val off = directOffsets[objStmNum] ?: return null
        val raw = readRawStreamSliceLocked(off, maxRawBytes = 2 * 1024 * 1024) ?: return null
        val dict = raw.first
        val firstOffset = FIRST_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
        val count = N_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
        if (firstOffset <= 0 || count <= 0 || count > 2000) return null
        val inflated = if (dict.contains("/FlateDecode", ignoreCase = true)) {
            PdfLayoutExtractor.tryInflate(raw.second, maxOutputBytes = 4 * 1024 * 1024) ?: return null
        } else {
            raw.second
        }
        if (firstOffset >= inflated.size) return null
        val headerStr = String(inflated, 0, firstOffset, Charsets.ISO_8859_1)
        val bodyStr = String(inflated, firstOffset, inflated.size - firstOffset, Charsets.ISO_8859_1)
        val nums = INT_TOKEN_REGEX.findAll(headerStr).mapNotNull { it.value.toIntOrNull() }.toList()
        val pairCount = min(count, nums.size / 2)
        val result = HashMap<Int, String>(pairCount * 2)
        for (i in 0 until pairCount) {
            val oNum = nums[i * 2]
            val start = nums[i * 2 + 1].coerceIn(0, bodyStr.length)
            val end = if (i + 1 < pairCount) {
                nums[(i + 1) * 2 + 1].coerceIn(start, bodyStr.length)
            } else {
                bodyStr.length
            }
            if (end > start) {
                result[oNum] = bodyStr.substring(start, min(end, start + 16384)).trim()
            }
        }
        return result
    }

    private fun readRawStreamSliceLocked(off: Long, maxRawBytes: Int): Pair<String, ByteArray>? {
        if (off < 0L || off >= fileLength) return null
        val probeLen = min(16384, (fileLength - off).toInt())
        val probeBytes = readBytesAtLocked(off, probeLen) ?: return null
        val probeStr = String(probeBytes, Charsets.ISO_8859_1)
        val bodyStart = skipObjHeaderPrefix(probeStr)
        val stmRel = PdfLayoutExtractor.findStreamKeyword(probeStr.substring(bodyStart))
        if (stmRel < 0) return null
        val dict = probeStr.substring(bodyStart, bodyStart + stmRel).trim()
        if (isImageOrHeavyBinaryDict(dict)) return null

        var dataStartRel = bodyStart + stmRel + 6
        if (dataStartRel < probeStr.length && probeStr[dataStartRel] == '\r') dataStartRel++
        if (dataStartRel < probeStr.length && probeStr[dataStartRel] == '\n') dataStartRel++
        val absDataStart = off + dataStartRel
        if (absDataStart >= fileLength) return null

        val declaredLen = resolveStreamLengthLocked(dict)
        if (declaredLen != null && declaredLen in 1..maxRawBytes && absDataStart + declaredLen <= fileLength) {
            val exactBytes = readBytesAtLocked(absDataStart, declaredLen) ?: return null
            return dict to exactBytes
        }

        // Fallback when /Length is missing or invalid: scan forward for `endstream`
        val scanCap = min(maxRawBytes, (fileLength - absDataStart).toInt())
        val fallbackBuf = readBytesAtLocked(absDataStart, scanCap) ?: return null
        val fallbackStr = String(fallbackBuf, Charsets.ISO_8859_1)
        val endIdx = fallbackStr.indexOf("endstream")
        var endPos = if (endIdx >= 0) endIdx else fallbackBuf.size
        if (endPos > 0 && fallbackBuf[endPos - 1] == '\n'.code.toByte()) endPos--
        if (endPos > 0 && fallbackBuf[endPos - 1] == '\r'.code.toByte()) endPos--
        if (endPos <= 0) return null
        return dict to fallbackBuf.copyOf(endPos)
    }

    private fun resolveStreamLengthLocked(dict: String): Int? {
        DIRECT_LENGTH_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        val refObjNum = INDIRECT_LENGTH_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return null
        lengthCache[refObjNum]?.let { return it }
        val off = directOffsets[refObjNum] ?: return null
        val lenBytes = readBytesAtLocked(off, min(128, (fileLength - off).coerceAtLeast(0L).toInt()))
            ?: return null
        val lenStr = String(lenBytes, Charsets.ISO_8859_1)
        val bodyStart = skipObjHeaderPrefix(lenStr)
        val endIdx = lenStr.indexOf("endobj", startIndex = bodyStart)
        val body = (if (endIdx >= bodyStart) lenStr.substring(bodyStart, endIdx) else lenStr.substring(bodyStart)).trim()
        val parsed = body.toIntOrNull() ?: return null
        if (lengthCache.size < 4096) lengthCache[refObjNum] = parsed
        return parsed
    }

    private fun readBytesAtLocked(offset: Long, length: Int): ByteArray? {
        if (length <= 0 || offset < 0L || offset >= fileLength) return null
        val safeLen = min(length.toLong(), fileLength - offset).toInt()
        if (safeLen <= 0) return null
        return try {
            val buf = ByteArray(safeLen)
            raf.seek(offset)
            var total = 0
            while (total < safeLen) {
                val n = raf.read(buf, total, safeLen - total)
                if (n <= 0) break
                total += n
            }
            if (total == safeLen) buf else if (total > 0) buf.copyOf(total) else null
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Exception) {
            null
        }
    }

    override fun close() {
        runCatching { raf.close() }
    }

    companion object {
        private val STARTXREF_REGEX = Regex("startxref\\s+(\\d+)")
        private val PREV_REGEX = Regex("/Prev\\s+(\\d+)")
        private val XREF_TYPE_REGEX = Regex("/Type\\s*/XRef\\b")
        private val FIRST_REGEX = Regex("/First\\s+(\\d+)")
        private val N_REGEX = Regex("/N\\s+(\\d+)")
        private val W_REGEX = Regex("/W\\s*\\[\\s*(\\d+)\\s+(\\d+)\\s+(\\d+)\\s*\\]")
        private val SIZE_REGEX = Regex("/Size\\s+(\\d+)")
        private val INDEX_REGEX = Regex("/Index\\s*\\[([^\\]]*)\\]")
        private val PREDICTOR_REGEX = Regex("/Predictor\\s+(\\d+)")
        private val COLUMNS_REGEX = Regex("/Columns\\s+(\\d+)")
        private val DIRECT_LENGTH_REGEX = Regex("/Length\\s+(\\d+)(?!\\s+\\d+\\s+R)")
        private val INDIRECT_LENGTH_REGEX = Regex("/Length\\s+(\\d+)\\s+\\d+\\s+R")
        private val INT_TOKEN_REGEX = Regex("\\d+")
        private val OBJ_PREFIX_REGEX = Regex("^\\s*\\d+\\s+\\d+\\s+obj\\b")

        private fun isImageOrHeavyBinaryDict(dict: String): Boolean {
            return dict.contains("/Subtype /Image", ignoreCase = true) ||
                dict.contains("/Subtype/Image", ignoreCase = true) ||
                dict.contains("/DCTDecode", ignoreCase = true) ||
                dict.contains("/JPXDecode", ignoreCase = true) ||
                dict.contains("/JBIG2Decode", ignoreCase = true) ||
                dict.contains("/CCITTFaxDecode", ignoreCase = true) ||
                dict.contains("/Length1", ignoreCase = true)
        }

        private fun skipObjHeaderPrefix(text: String): Int {
            val m = OBJ_PREFIX_REGEX.find(text)
            return if (m != null) m.range.last + 1 else 0
        }

        fun open(pdfFile: File): PdfXrefReader? {
            if (!pdfFile.exists() || pdfFile.length() < 64L) return null
            var raf: RandomAccessFile? = null
            return try {
                raf = RandomAccessFile(pdfFile, "r")
                val fileLen = raf.length()
                val tailLen = min(4096L, fileLen).toInt()
                val tailBuf = ByteArray(tailLen)
                raf.seek(fileLen - tailLen)
                raf.readFully(tailBuf)
                val tailStr = String(tailBuf, Charsets.ISO_8859_1)
                val startXrefOffset = STARTXREF_REGEX.findAll(tailStr)
                    .lastOrNull()?.groupValues?.getOrNull(1)?.toLongOrNull()
                    ?: run {
                        raf.close()
                        return null
                    }

                val directOffsets = HashMap<Int, Long>(1024)
                val compressedEntries = HashMap<Int, CompressedObjRef>()
                var primaryTrailer = ""
                val visitedXrefOffsets = HashSet<Long>()
                var curOffset: Long? = startXrefOffset

                var hops = 0
                while (curOffset != null && hops < 32 && curOffset in 0L until fileLen) {
                    if (!visitedXrefOffsets.add(curOffset)) break
                    hops++
                    val probeLen = min(1024L, fileLen - curOffset).toInt()
                    val probeBuf = ByteArray(probeLen)
                    raf.seek(curOffset)
                    var read = 0
                    while (read < probeLen) {
                        val n = raf.read(probeBuf, read, probeLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read <= 0) break
                    val probeStr = String(probeBuf, 0, read, Charsets.ISO_8859_1).trimStart()
                    if (probeStr.startsWith("xref")) {
                        val trailer = parseAsciiXrefSection(
                            raf = raf,
                            fileLen = fileLen,
                            xrefOffset = curOffset,
                            directOffsets = directOffsets
                        ) ?: break
                        if (primaryTrailer.isEmpty()) primaryTrailer = trailer
                        val prevOff = PREV_REGEX.find(trailer)?.groupValues?.getOrNull(1)?.toLongOrNull()
                        // Support hybrid PDFs with /XRefStm pointing to compressed object xref stream
                        val xrefStmOff = Regex("/XRefStm\\s+(\\d+)").find(trailer)?.groupValues?.getOrNull(1)?.toLongOrNull()
                        if (xrefStmOff != null && xrefStmOff in 0L until fileLen && visitedXrefOffsets.add(xrefStmOff)) {
                            parseXRefStreamSection(raf, fileLen, xrefStmOff, directOffsets, compressedEntries)
                        }
                        curOffset = prevOff
                    } else {
                        val trailer = parseXRefStreamSection(
                            raf = raf,
                            fileLen = fileLen,
                            xrefOffset = curOffset,
                            directOffsets = directOffsets,
                            compressedEntries = compressedEntries
                        ) ?: break
                        if (primaryTrailer.isEmpty()) primaryTrailer = trailer
                        curOffset = PREV_REGEX.find(trailer)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    }
                }

                if (directOffsets.isEmpty() && compressedEntries.isEmpty()) {
                    raf.close()
                    return null
                }
                PdfXrefReader(raf, fileLen, directOffsets, compressedEntries, primaryTrailer)
            } catch (_: OutOfMemoryError) {
                runCatching { raf?.close() }
                System.gc()
                null
            } catch (_: Exception) {
                runCatching { raf?.close() }
                null
            }
        }

        private fun parseAsciiXrefSection(
            raf: RandomAccessFile,
            fileLen: Long,
            xrefOffset: Long,
            directOffsets: MutableMap<Int, Long>
        ): String? {
            raf.seek(xrefOffset)
            // Stream-read line by line so even huge xref tables (100,000+ objects) use minimal memory
            val readBuf = ByteArray(64 * 1024)
            val lineOut = ByteArrayOutputStream(128)
            var filePos = xrefOffset
            var bufPos = 0
            var bufLen = 0
            var sawXrefKeyword = false
            var inTrailer = false
            val trailerSb = StringBuilder()

            fun nextLine(): String? {
                lineOut.reset()
                while (true) {
                    if (bufPos >= bufLen) {
                        if (filePos >= fileLen) {
                            return if (lineOut.size() > 0) lineOut.toString(Charsets.ISO_8859_1.name()) else null
                        }
                        val toRead = min(readBuf.size.toLong(), fileLen - filePos).toInt()
                        val n = raf.read(readBuf, 0, toRead)
                        if (n <= 0) {
                            return if (lineOut.size() > 0) lineOut.toString(Charsets.ISO_8859_1.name()) else null
                        }
                        filePos += n
                        bufPos = 0
                        bufLen = n
                    }
                    val b = readBuf[bufPos++].toInt() and 0xFF
                    if (b == '\n'.code) {
                        return lineOut.toString(Charsets.ISO_8859_1.name())
                    }
                    if (b == '\r'.code) {
                        // Peek for optional following '\n'
                        if (bufPos < bufLen && readBuf[bufPos] == '\n'.code.toByte()) {
                            bufPos++
                        } else if (bufPos >= bufLen && filePos < fileLen) {
                            val next = raf.read()
                            if (next >= 0) {
                                filePos++
                                if (next != '\n'.code) {
                                    readBuf[0] = next.toByte()
                                    bufPos = 0
                                    bufLen = 1
                                }
                            }
                        }
                        return lineOut.toString(Charsets.ISO_8859_1.name())
                    }
                    if (lineOut.size() < 2048) {
                        lineOut.write(b)
                    }
                }
            }

            var startObj = 0
            var remainingInSubsection = 0
            var linesGuard = 0
            while (linesGuard < 500_000) {
                val rawLine = nextLine() ?: break
                linesGuard++
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                if (!sawXrefKeyword) {
                    if (line.startsWith("xref")) {
                        sawXrefKeyword = true
                        val rest = line.removePrefix("xref").trim()
                        if (rest.isNotEmpty()) {
                            val parts = rest.split(Regex("\\s+"))
                            if (parts.size == 2) {
                                startObj = parts[0].toIntOrNull() ?: 0
                                remainingInSubsection = parts[1].toIntOrNull() ?: 0
                            }
                        }
                        continue
                    } else {
                        return null
                    }
                }
                if (inTrailer) {
                    trailerSb.append(line).append('\n')
                    if (line.contains("startxref") || line.contains("%%EOF") || trailerSb.length > 4096) break
                    continue
                }
                if (line.startsWith("trailer")) {
                    inTrailer = true
                    trailerSb.append(line.removePrefix("trailer")).append('\n')
                    continue
                }
                if (remainingInSubsection > 0) {
                    // Classic entry: "0000000017 00000 n"
                    val len = line.length
                    if (len >= 18) {
                        val sp1 = line.indexOf(' ')
                        val sp2 = if (sp1 > 0) line.indexOf(' ', sp1 + 1) else -1
                        if (sp1 > 0 && sp2 > sp1) {
                            val flagChar = line.getOrNull(sp2 + 1)
                            if (flagChar == 'n') {
                                val off = line.substring(0, sp1).toLongOrNull()
                                if (off != null && off in 1 until fileLen && !directOffsets.containsKey(startObj)) {
                                    directOffsets[startObj] = off
                                }
                            }
                            startObj++
                            remainingInSubsection--
                            continue
                        }
                    }
                }
                // Subsection header: "<startObj> <count>"
                val sp = line.indexOf(' ')
                if (sp > 0) {
                    val s = line.substring(0, sp).trim().toIntOrNull()
                    val c = line.substring(sp + 1).trim().toIntOrNull()
                    if (s != null && c != null && c >= 0) {
                        startObj = s
                        remainingInSubsection = c
                    }
                }
            }
            return trailerSb.toString().takeIf { sawXrefKeyword }
        }

        private fun parseXRefStreamSection(
            raf: RandomAccessFile,
            fileLen: Long,
            xrefOffset: Long,
            directOffsets: MutableMap<Int, Long>,
            compressedEntries: MutableMap<Int, CompressedObjRef>
        ): String? {
            if (xrefOffset < 0L || xrefOffset >= fileLen) return null
            val headLen = min(4096L, fileLen - xrefOffset).toInt()
            val headBuf = ByteArray(headLen)
            raf.seek(xrefOffset)
            raf.readFully(headBuf)
            val headStr = String(headBuf, Charsets.ISO_8859_1)
            val bodyStart = skipObjHeaderPrefix(headStr)
            val stmRel = PdfLayoutExtractor.findStreamKeyword(headStr.substring(bodyStart))
            if (stmRel < 0) return null
            val dict = headStr.substring(bodyStart, bodyStart + stmRel).trim()
            if (!XREF_TYPE_REGEX.containsMatchIn(dict)) return null

            val wMatch = W_REGEX.find(dict) ?: return null
            val w0 = wMatch.groupValues[1].toIntOrNull() ?: return null
            val w1 = wMatch.groupValues[2].toIntOrNull() ?: return null
            val w2 = wMatch.groupValues[3].toIntOrNull() ?: return null
            val rowSize = w0 + w1 + w2
            if (rowSize <= 0 || rowSize > 24) return null

            var dataStartRel = bodyStart + stmRel + 6
            if (dataStartRel < headStr.length && headStr[dataStartRel] == '\r') dataStartRel++
            if (dataStartRel < headStr.length && headStr[dataStartRel] == '\n') dataStartRel++
            val absStart = xrefOffset + dataStartRel

            val declaredLen = DIRECT_LENGTH_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: return null
            if (declaredLen <= 0 || declaredLen > 4 * 1024 * 1024 || absStart + declaredLen > fileLen) return null

            val raw = ByteArray(declaredLen)
            raf.seek(absStart)
            raf.readFully(raw)

            val rawDecoded = if (dict.contains("/FlateDecode", ignoreCase = true)) {
                PdfLayoutExtractor.tryInflate(raw, maxOutputBytes = 8 * 1024 * 1024) ?: return null
            } else {
                raw
            }
            val predictor = PREDICTOR_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
            val decoded = if (predictor in 10..15) {
                val columns = COLUMNS_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: rowSize
                decodePngPredictor(rawDecoded, columns) ?: rawDecoded
            } else {
                rawDecoded
            }

            val sizeVal = SIZE_REGEX.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val indexPairs = mutableListOf<Pair<Int, Int>>()
            val idxMatch = INDEX_REGEX.find(dict)?.groupValues?.getOrNull(1)
            if (idxMatch != null) {
                val nums = INT_TOKEN_REGEX.findAll(idxMatch).mapNotNull { it.value.toIntOrNull() }.toList()
                for (i in 0 until nums.size - 1 step 2) {
                    indexPairs.add(nums[i] to nums[i + 1])
                }
            } else if (sizeVal > 0) {
                indexPairs.add(0 to sizeVal)
            }

            fun readField(pos: Int, width: Int): Long {
                if (width <= 0) return 0L
                var acc = 0L
                for (k in 0 until width) {
                    acc = (acc shl 8) or (decoded[pos + k].toInt() and 0xFF).toLong()
                }
                return acc
            }

            var cursor = 0
            for ((firstObj, count) in indexPairs) {
                for (i in 0 until count) {
                    if (cursor + rowSize > decoded.size) break
                    val type = if (w0 == 0) 1L else readField(cursor, w0)
                    val f1 = readField(cursor + w0, w1)
                    val f2 = readField(cursor + w0 + w1, w2)
                    cursor += rowSize
                    val objNum = firstObj + i
                    when (type) {
                        1L -> {
                            if (f1 in 1L until fileLen && !directOffsets.containsKey(objNum) && !compressedEntries.containsKey(objNum)) {
                                directOffsets[objNum] = f1
                            }
                        }
                        2L -> {
                            if (f1 > 0L && !directOffsets.containsKey(objNum) && !compressedEntries.containsKey(objNum)) {
                                compressedEntries[objNum] = CompressedObjRef(f1.toInt(), f2.toInt())
                            }
                        }
                    }
                }
            }
            return dict
        }

        private fun decodePngPredictor(data: ByteArray, columns: Int): ByteArray? {
            if (columns <= 0) return null
            val stride = columns + 1
            if (data.size < stride) return null
            val rows = data.size / stride
            val out = ByteArray(rows * columns)
            for (r in 0 until rows) {
                val filter = data[r * stride].toInt() and 0xFF
                val srcRowStart = r * stride + 1
                val dstRowStart = r * columns
                val prevRowStart = (r - 1) * columns
                for (c in 0 until columns) {
                    val x = data[srcRowStart + c].toInt() and 0xFF
                    val a = if (c > 0) out[dstRowStart + c - 1].toInt() and 0xFF else 0
                    val b = if (r > 0) out[prevRowStart + c].toInt() and 0xFF else 0
                    val cv = if (r > 0 && c > 0) out[prevRowStart + c - 1].toInt() and 0xFF else 0
                    val reconstructed = when (filter) {
                        0 -> x
                        1 -> (x + a) and 0xFF
                        2 -> (x + b) and 0xFF
                        3 -> (x + ((a + b) / 2)) and 0xFF
                        4 -> (x + paeth(a, b, cv)) and 0xFF
                        else -> x
                    }
                    out[dstRowStart + c] = reconstructed.toByte()
                }
            }
            return out
        }

        private fun paeth(a: Int, b: Int, c: Int): Int {
            val p = a + b - c
            val pa = abs(p - a)
            val pb = abs(p - b)
            val pc = abs(p - c)
            return when {
                pa <= pb && pa <= pc -> a
                pb <= pc -> b
                else -> c
            }
        }
    }
}
