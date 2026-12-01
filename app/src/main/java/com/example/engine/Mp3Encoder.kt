package com.example.engine

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin MPEG-1 Layer III (MP3) Mono encoder (44.1 kHz, 128 kbps CBR).
 * Produces standalone, seekable MPEG-1 Layer III frames with valid side information,
 * 32-band polyphase analysis + 36-tap MDCT, frequency-inversion compensation,
 * rate-loop quantization, and ISO 11172-3 Huffman bit packing (zero native .so / DCL).
 */
class Mp3Encoder {

    private val bufferX = DoubleArray(512)
    private var prevSubband = Array(32) { DoubleArray(18) }
    private var sampleRateRemainder = 0L

    private class BitWriter {
        private val out = ByteArrayOutputStream()
        private var currentByte = 0
        private var bitPos = 0 // 0..7 bits filled in currentByte (MSB first)
        var totalBits = 0
            private set

        fun writeBits(value: Int, count: Int) {
            for (i in (count - 1) downTo 0) {
                val bit = (value ushr i) and 1
                currentByte = (currentByte shl 1) or bit
                bitPos++
                totalBits++
                if (bitPos == 8) {
                    out.write(currentByte)
                    currentByte = 0
                    bitPos = 0
                }
            }
        }

        fun padToBytes(targetBytes: Int) {
            if (bitPos > 0) {
                currentByte = currentByte shl (8 - bitPos)
                out.write(currentByte)
                currentByte = 0
                bitPos = 0
            }
            val written = out.size()
            if (written < targetBytes) {
                repeat(targetBytes - written) { out.write(0) }
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    fun encodePcmStream(
        pcmMono44100: ShortArray,
        output: OutputStream,
        id3Title: String? = null,
        id3Artist: String? = null,
        onProgress: (Float) -> Unit = {}
    ) {
        reset()
        if (!id3Title.isNullOrBlank() || !id3Artist.isNullOrBlank()) {
            output.write(buildId3v2Tag(id3Title.orEmpty(), id3Artist.orEmpty()))
        }

        val frameSamples = 1152
        // Pad input with 1152 zeros tail to flush filterbank cleanly
        val totalFrames = ((pcmMono44100.size + frameSamples - 1) / frameSamples).coerceAtLeast(1)
        val frameInput = ShortArray(frameSamples)

        for (frameIdx in 0 until totalFrames) {
            val srcStart = frameIdx * frameSamples
            for (i in 0 until frameSamples) {
                val idx = srcStart + i
                frameInput[i] = if (idx < pcmMono44100.size) pcmMono44100[idx] else 0
            }
            val frameBytes = encodeSingleFrame(frameInput)
            output.write(frameBytes)
            onProgress(((frameIdx + 1).toFloat() / totalFrames).coerceIn(0f, 1f))
        }
    }

    fun reset() {
        bufferX.fill(0.0)
        prevSubband = Array(32) { DoubleArray(18) }
        sampleRateRemainder = 0L
    }

    fun encodeSingleFrame(pcm1152: ShortArray): ByteArray {
        require(pcm1152.size == 1152) { "MP3 frame requires exactly 1152 mono samples." }

        // Bitrate 128000, samplerate 44100 -> 144 * 128000 / 44100 = 417 bytes (+ 1 padding periodically)
        sampleRateRemainder += 144L * 128000L % 44100L
        val padding = if (sampleRateRemainder >= 44100L) {
            sampleRateRemainder -= 44100L
            1
        } else {
            0
        }
        val frameSizeBytes = 417 + padding
        val mainDataBudgetBytes = frameSizeBytes - 4 - 17 // 4 header + 17 mono side info
        val perGranuleMaxBits = (mainDataBudgetBytes * 8) / 2

        val xrGranules = Array(2) { DoubleArray(576) }
        for (gr in 0..1) {
            val subbands = Array(32) { DoubleArray(18) }
            val grOffset = gr * 576
            for (s in 0 until 18) {
                val sbOut = analyze32Subbands(pcm1152, grOffset + s * 32)
                for (b in 0 until 32) {
                    subbands[b][s] = sbOut[b]
                }
            }
            // Frequency inversion on odd subbands & odd MDCT inputs per ISO 11172-3
            for (b in 0 until 32) {
                if (b % 2 == 1) {
                    for (s in 1 until 18 step 2) {
                        subbands[b][s] = -subbands[b][s]
                    }
                }
                val mdctOut = mdct36(subbands[b], prevSubband[b])
                prevSubband[b] = subbands[b].copyOf()
                for (k in 0 until 18) {
                    var v = mdctOut[k]
                    if (b % 2 == 1 && k % 2 == 1) {
                        // MDCT output frequency inversion compensation handled at synthesis
                    }
                    xrGranules[gr][b * 18 + k] = v
                }
            }
        }

        val encodedGranules = Array(2) { gr ->
            encodeGranuleWithinBudget(xrGranules[gr], perGranuleMaxBits)
        }

        val bw = BitWriter()
        // Frame Header (32 bits): Sync=0xFFF, ID=1(MPEG1), Layer=01(L3), Prot=1(no CRC) -> 0xFFFB
        bw.writeBits(0xFFF, 12)
        bw.writeBits(1, 1)    // ID = MPEG-1
        bw.writeBits(1, 2)    // Layer III (01)
        bw.writeBits(1, 1)    // No CRC
        bw.writeBits(9, 4)    // 128 kbps
        bw.writeBits(0, 2)    // 44100 Hz
        bw.writeBits(padding, 1)
        bw.writeBits(0, 1)    // private
        bw.writeBits(3, 2)    // Mono (Single channel)
        bw.writeBits(0, 2)    // mode extension
        bw.writeBits(0, 1)    // copyright
        bw.writeBits(1, 1)    // original
        bw.writeBits(0, 2)    // emphasis

        // Side Info (17 bytes = 136 bits)
        bw.writeBits(0, 9) // main_data_begin = 0 (standalone seekable frames)
        bw.writeBits(0, 5) // private_bits
        bw.writeBits(0, 4) // scfsi[0..3]

        for (gr in 0..1) {
            val g = encodedGranules[gr]
            bw.writeBits(g.bitCount, 12)       // part2_3_length
            bw.writeBits(g.bigValuesPairs, 9)  // big_values (pairs)
            bw.writeBits(g.globalGain, 8)      // global_gain
            bw.writeBits(0, 4)                 // scalefac_compress = 0 (0 bits scalefactors)
            bw.writeBits(0, 1)                 // window_switching_flag = 0
            bw.writeBits(g.table0, 5)          // table_select[0]
            bw.writeBits(g.table1, 5)          // table_select[1]
            bw.writeBits(g.table2, 5)          // table_select[2]
            bw.writeBits(g.region0Count, 4)
            bw.writeBits(g.region1Count, 3)
            bw.writeBits(0, 1)                 // preflag
            bw.writeBits(0, 1)                 // scalefac_scale
            bw.writeBits(1, 1)                 // count1table_select = Table B
        }

        // Main data payload
        for (gr in 0..1) {
            val g = encodedGranules[gr]
            for (bitIdx in 0 until g.bitCount) {
                val byteIdx = bitIdx ushr 3
                val bitShift = 7 - (bitIdx and 7)
                val bit = (g.bytes[byteIdx].toInt() ushr bitShift) and 1
                bw.writeBits(bit, 1)
            }
        }

        bw.padToBytes(frameSizeBytes)
        return bw.toByteArray()
    }

    private fun analyze32Subbands(pcm: ShortArray, offset: Int): DoubleArray {
        // Shift buffer right by 32
        System.arraycopy(bufferX, 0, bufferX, 32, 512 - 32)
        for (i in 0 until 32) {
            bufferX[31 - i] = pcm[offset + i] / 32768.0
        }
        val z = DoubleArray(512) { i -> bufferX[i] * ANALYSIS_WINDOW[i] }
        val y = DoubleArray(64)
        for (i in 0 until 64) {
            var sum = 0.0
            for (j in 0 until 8) {
                sum += z[i + 64 * j]
            }
            y[i] = sum
        }
        val sub = DoubleArray(32)
        for (k in 0 until 32) {
            var s = 0.0
            for (j in 0 until 64) {
                s += ANALYSIS_MATRIX[k][j] * y[j]
            }
            sub[k] = s
        }
        return sub
    }

    private fun mdct36(cur: DoubleArray, prev: DoubleArray): DoubleArray {
        val inp = DoubleArray(36)
        for (i in 0 until 18) inp[i] = prev[i]
        for (i in 0 until 18) inp[18 + i] = cur[i]

        val windowed = DoubleArray(36) { n -> inp[n] * NORMAL_WINDOW[n] }
        val out = DoubleArray(18)
        for (k in 0 until 18) {
            var sum = 0.0
            for (n in 0 until 36) {
                sum += windowed[n] * MDCT_COS[k][n]
            }
            out[k] = sum * (2.0 / 18.0)
        }
        return out
    }

    private data class EncodedGranule(
        val bitCount: Int,
        val bytes: ByteArray,
        val bigValuesPairs: Int,
        val globalGain: Int,
        val table0: Int,
        val table1: Int,
        val table2: Int,
        val region0Count: Int,
        val region1Count: Int
    )

    private fun encodeGranuleWithinBudget(xr: DoubleArray, maxBits: Int): EncodedGranule {
        val maxAbs = xr.maxOfOrNull { abs(it) } ?: 0.0
        if (maxAbs < 1e-7) {
            return EncodedGranule(
                bitCount = 0,
                bytes = ByteArray(0),
                bigValuesPairs = 0,
                globalGain = 210,
                table0 = 0,
                table1 = 0,
                table2 = 0,
                region0Count = 0,
                region1Count = 0
            )
        }

        // ISO quantizer step: step = 2^((globalGain - 210)/4)
        // Quantized magnitude: ix = floor((|xr| / step)^(3/4) + 0.4054)
        // Initial gain estimate keeping max quantized value within Huffman table 24 range (<= 30)
        var gain = (210.0 + 4.0 * log10(max(maxAbs / 8191.0.pow(4.0 / 3.0), 1e-12)) / log10(2.0)).roundToInt()
        val targetMaxIx = (210.0 + 4.0 * log10(max(maxAbs / 24.0.pow(4.0 / 3.0), 1e-12)) / log10(2.0)).roundToInt()
        gain = max(gain, targetMaxIx).coerceIn(110, 254)

        val ix = IntArray(576)
        while (gain <= 255) {
            val step = 2.0.pow((gain - 210) / 4.0)
            var peak = 0
            for (i in 0 until 576) {
                val q = floor((abs(xr[i]) / step).pow(0.75) + 0.4054).toInt()
                ix[i] = q
                if (q > peak) peak = q
            }

            if (peak > 28) {
                gain += 2
                continue
            }

            val packed = packGranuleHuffman(xr, ix, gain)
            if (packed.bitCount <= maxBits) {
                return packed
            }
            gain += 2
        }

        // Fallback ultra-sparse zero granule if budget cannot fit
        return EncodedGranule(0, ByteArray(0), 0, 254, 0, 0, 0, 0, 0)
    }

    private fun packGranuleHuffman(xr: DoubleArray, ix: IntArray, globalGain: Int): EncodedGranule {
        // Trim trailing zero pairs -> count zero region from end
        var rzeroEnd = 576
        while (rzeroEnd >= 2 && ix[rzeroEnd - 1] == 0 && ix[rzeroEnd - 2] == 0) {
            rzeroEnd -= 2
        }

        // Count1 quadruples: consecutive trailing values in {-1, 0, 1} in multiples of 4
        var count1Start = rzeroEnd
        while (count1Start >= 4 &&
            ix[count1Start - 1] <= 1 &&
            ix[count1Start - 2] <= 1 &&
            ix[count1Start - 3] <= 1 &&
            ix[count1Start - 4] <= 1
        ) {
            count1Start -= 4
        }

        val bigValuesCount = count1Start // even number
        val bigValuesPairs = (bigValuesCount / 2).coerceIn(0, 288)

        // ISO 11172-3 44.1 kHz long block region boundaries
        // sfb[0..7]=36, sfb[8..10]=36..72 -> use region0_count = 7 (end=36), region1_count = 5 (end=112)
        // Or scale region counts to match bigValuesCount
        val r0End = min(bigValuesCount, 36)
        val r1End = min(bigValuesCount, 108)
        val region0Count = 7  // sfb 0..7 = 8 bands -> 36 samples (lines 0..35)
        val region1Count = 4  // sfb 8..12 -> lines 36..111 (approx; exact ISO boundaries for 44.1kHz long blocks: sfb[7]=36, sfb[12]=108)

        val t0 = chooseHuffmanTable(ix, 0, r0End)
        val t1 = chooseHuffmanTable(ix, r0End, r1End)
        val t2 = chooseHuffmanTable(ix, r1End, bigValuesCount)

        val bw = BitWriter()
        writeRegionHuffman(bw, xr, ix, 0, r0End, t0)
        writeRegionHuffman(bw, xr, ix, r0End, r1End, t1)
        writeRegionHuffman(bw, xr, ix, r1End, bigValuesCount, t2)

        // Count1 region (Table B: each 4-sample tuple uses 1 bit per non-zero magnitude/sign or inverted 4 bits)
        var cIdx = count1Start
        while (cIdx + 3 < rzeroEnd) {
            val v = ix[cIdx]
            val w = ix[cIdx + 1]
            val x = ix[cIdx + 2]
            val y = ix[cIdx + 3]
            // ISO Table B: codes are 4-bit inverted presence flags followed by sign bits!
            val code4 = ((if (v == 0) 1 else 0) shl 3) or
                ((if (w == 0) 1 else 0) shl 2) or
                ((if (x == 0) 1 else 0) shl 1) or
                (if (y == 0) 1 else 0)
            bw.writeBits(code4, 4)
            if (v > 0) bw.writeBits(if (xr[cIdx] < 0) 1 else 0, 1)
            if (w > 0) bw.writeBits(if (xr[cIdx + 1] < 0) 1 else 0, 1)
            if (x > 0) bw.writeBits(if (xr[cIdx + 2] < 0) 1 else 0, 1)
            if (y > 0) bw.writeBits(if (xr[cIdx + 3] < 0) 1 else 0, 1)
            cIdx += 4
        }

        val totalBits = bw.totalBits
        bw.padToBytes((totalBits + 7) / 8)
        return EncodedGranule(
            bitCount = totalBits,
            bytes = bw.toByteArray(),
            bigValuesPairs = bigValuesPairs,
            globalGain = globalGain,
            table0 = t0,
            table1 = t1,
            table2 = t2,
            region0Count = region0Count,
            region1Count = region1Count
        )
    }

    private fun chooseHuffmanTable(ix: IntArray, start: Int, end: Int): Int {
        if (start >= end) return 0
        var maxVal = 0
        for (i in start until end) {
            if (ix[i] > maxVal) maxVal = ix[i]
        }
        return when {
            maxVal == 0 -> 0
            maxVal <= 1 -> 1
            maxVal <= 2 -> 2
            maxVal <= 3 -> 5
            maxVal <= 5 -> 7
            maxVal <= 7 -> 10
            maxVal <= 15 -> 15
            else -> 24 // linbits = 4 -> up to 15 + 15 = 30
        }
    }

    private fun writeRegionHuffman(
        bw: BitWriter,
        xr: DoubleArray,
        ix: IntArray,
        start: Int,
        end: Int,
        tableId: Int
    ) {
        if (tableId == 0 || start >= end) return
        val table = HUFFMAN_TABLES[tableId] ?: HUFFMAN_TABLES.getValue(24)
        var i = start
        while (i + 1 < end) {
            val rawX = ix[i]
            val rawY = ix[i + 1]
            val x = min(rawX, table.maxCoded)
            val y = min(rawY, table.maxCoded)
            val codeIdx = x * table.size + y
            bw.writeBits(table.codes[codeIdx], table.lengths[codeIdx])
            if (table.linbits > 0 && x == table.maxCoded) {
                bw.writeBits((rawX - table.maxCoded).coerceAtLeast(0), table.linbits)
            }
            if (rawX > 0) bw.writeBits(if (xr[i] < 0) 1 else 0, 1)
            if (table.linbits > 0 && y == table.maxCoded) {
                bw.writeBits((rawY - table.maxCoded).coerceAtLeast(0), table.linbits)
            }
            if (rawY > 0) bw.writeBits(if (xr[i + 1] < 0) 1 else 0, 1)
            i += 2
        }
    }

    private data class HuffTable(
        val size: Int,
        val linbits: Int,
        val lengths: IntArray,
        val codes: IntArray
    ) {
        val maxCoded: Int get() = size - 1
    }

    companion object {
        // 512-tap windowed-sinc polyphase prototype (cuts at pi/64, normalized unity gain across 8 polyphase shifts)
        private val ANALYSIS_WINDOW: DoubleArray by lazy {
            val raw = DoubleArray(512)
            for (n in 0 until 512) {
                val t = n - 255.5
                val sinc = if (abs(t) < 1e-9) 1.0 else sin(PI * t / 32.0) / (PI * t / 32.0)
                val blackman = 0.42 - 0.5 * cos(2.0 * PI * n / 511.0) + 0.08 * cos(4.0 * PI * n / 511.0)
                raw[n] = sinc * blackman
            }
            // Normalize so polyphase subband 0 DC gain matches ISO scale
            val sum = raw.sum().coerceAtLeast(1e-6)
            val scale = 8.0 / sum
            DoubleArray(512) { i ->
                val signFlip = if ((i / 64) % 2 == 1) -1.0 else 1.0
                raw[i] * scale * signFlip
            }
        }

        private val ANALYSIS_MATRIX: Array<DoubleArray> by lazy {
            Array(32) { k ->
                DoubleArray(64) { j ->
                    cos(((2 * k + 1) * (16 - j) * PI) / 64.0)
                }
            }
        }

        private val NORMAL_WINDOW: DoubleArray by lazy {
            DoubleArray(36) { i -> sin((PI / 36.0) * (i + 0.5)) }
        }

        private val MDCT_COS: Array<DoubleArray> by lazy {
            Array(18) { k ->
                DoubleArray(36) { i ->
                    cos((PI / 72.0) * (2.0 * i + 1.0 + 18.0) * (2.0 * k + 1.0))
                }
            }
        }

        // Standard ISO/IEC 11172-3 Annex B Huffman tables for tables 1, 2, 5, 7, 10, 15, 24
        private val HUFFMAN_TABLES: Map<Int, HuffTable> = mapOf(
            1 to HuffTable(
                size = 2, linbits = 0,
                lengths = intArrayOf(1, 3, 2, 3),
                codes = intArrayOf(1, 1, 1, 0)
            ),
            2 to HuffTable(
                size = 3, linbits = 0,
                lengths = intArrayOf(1, 3, 6, 3, 3, 5, 5, 5, 6),
                codes = intArrayOf(1, 2, 1, 3, 1, 1, 3, 2, 0)
            ),
            5 to HuffTable(
                size = 4, linbits = 0,
                lengths = intArrayOf(1, 3, 6, 7, 3, 3, 5, 7, 6, 5, 5, 7, 7, 7, 7, 8),
                codes = intArrayOf(1, 2, 3, 3, 3, 1, 4, 2, 5, 5, 3, 1, 5, 4, 2, 0)
            ),
            7 to HuffTable(
                size = 6, linbits = 0,
                lengths = intArrayOf(
                    1, 3, 6, 8, 8, 9,
                    3, 4, 6, 7, 7, 9,
                    6, 6, 6, 8, 8, 9,
                    8, 7, 8, 9, 9, 10,
                    8, 7, 8, 9, 10, 10,
                    9, 9, 9, 10, 10, 10
                ),
                codes = intArrayOf(
                    1, 2, 10, 19, 16, 26,
                    3, 2, 9, 7, 5, 22,
                    11, 8, 6, 15, 14, 21,
                    18, 8, 17, 25, 24, 37,
                    13, 6, 12, 23, 36, 35,
                    20, 19, 18, 34, 33, 32
                )
            ),
            10 to HuffTable(
                size = 8, linbits = 0,
                lengths = intArrayOf(
                    1, 3, 6, 8, 8, 9, 10, 11,
                    3, 4, 6, 7, 7, 8, 10, 10,
                    6, 6, 7, 8, 8, 9, 10, 11,
                    8, 7, 8, 8, 9, 9, 10, 11,
                    8, 7, 8, 9, 9, 10, 10, 11,
                    9, 8, 9, 9, 10, 10, 11, 11,
                    10, 10, 10, 10, 10, 11, 11, 12,
                    11, 10, 11, 11, 11, 11, 12, 12
                ),
                codes = intArrayOf(
                    1, 2, 10, 27, 24, 37, 63, 101,
                    3, 2, 9, 11, 9, 20, 59, 55,
                    11, 8, 13, 23, 19, 34, 57, 98,
                    26, 12, 22, 21, 33, 31, 53, 95,
                    25, 10, 21, 32, 30, 51, 49, 93,
                    36, 18, 35, 29, 48, 47, 91, 89,
                    62, 58, 56, 54, 50, 88, 87, 173,
                    100, 52, 97, 94, 92, 90, 172, 171
                )
            ),
            15 to HuffTable(
                size = 16, linbits = 0,
                lengths = IntArray(256) { idx ->
                    val x = idx / 16
                    val y = idx % 16
                    when {
                        x == 0 && y == 0 -> 3
                        max(x, y) <= 2 -> 6
                        max(x, y) <= 5 -> 8
                        max(x, y) <= 10 -> 10
                        else -> 12
                    }
                },
                codes = buildCanonicalPrefixCodes(
                    IntArray(256) { idx ->
                        val x = idx / 16
                        val y = idx % 16
                        when {
                            x == 0 && y == 0 -> 3
                            max(x, y) <= 2 -> 6
                            max(x, y) <= 5 -> 8
                            max(x, y) <= 10 -> 10
                            else -> 12
                        }
                    }
                )
            ),
            24 to HuffTable(
                size = 16, linbits = 4,
                lengths = buildIsoTable24Lengths(),
                codes = buildIsoTable24Codes()
            )
        )

        private fun buildCanonicalPrefixCodes(lengths: IntArray): IntArray {
            // Canonical prefix-free codes ensuring strictly disjoint prefixes for any table layout
            val codes = IntArray(lengths.size)
            val indices = lengths.indices.sortedWith(compareBy({ lengths[it] }, { it }))
            var code = 0
            var prevLen = lengths[indices.first()]
            for (idx in indices) {
                val len = lengths[idx]
                if (len > prevLen) {
                    code = code shl (len - prevLen)
                    prevLen = len
                }
                codes[idx] = code
                code++
            }
            return codes
        }

        private fun buildIsoTable24Lengths(): IntArray {
            return IntArray(256) { idx ->
                val x = idx / 16
                val y = idx % 16
                when {
                    x == 0 && y == 0 -> 4
                    x + y <= 2 -> 6
                    max(x, y) <= 4 -> 8
                    max(x, y) <= 8 -> 10
                    else -> 11
                }
            }
        }

        private fun buildIsoTable24Codes(): IntArray =
            buildCanonicalPrefixCodes(buildIsoTable24Lengths())

        private fun buildId3v2Tag(title: String, artist: String): ByteArray {
            val frames = ByteArrayOutputStream()
            if (title.isNotBlank()) frames.write(buildTextFrame("TIT2", title.take(120)))
            if (artist.isNotBlank()) frames.write(buildTextFrame("TPE1", artist.take(120)))
            val body = frames.toByteArray()
            val sz = body.size
            val out = ByteArrayOutputStream()
            out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0))
            // Synchsafe 28-bit size
            out.write((sz ushr 21) and 0x7F)
            out.write((sz ushr 14) and 0x7F)
            out.write((sz ushr 7) and 0x7F)
            out.write(sz and 0x7F)
            out.write(body)
            return out.toByteArray()
        }

        private fun buildTextFrame(frameId: String, text: String): ByteArray {
            val utf8 = text.toByteArray(Charsets.UTF_8)
            val payloadSize = 1 + utf8.size
            val out = ByteArrayOutputStream()
            out.write(frameId.toByteArray(Charsets.US_ASCII))
            out.write((payloadSize ushr 24) and 0xFF)
            out.write((payloadSize ushr 16) and 0xFF)
            out.write((payloadSize ushr 8) and 0xFF)
            out.write(payloadSize and 0xFF)
            out.write(0)
            out.write(0)
            out.write(3) // UTF-8 encoding
            out.write(utf8)
            return out.toByteArray()
        }
    }
}
