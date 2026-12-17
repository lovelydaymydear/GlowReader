package com.example.engine

import java.util.Locale

/**
 * Generates the v2 Sec-MS-GEC token required by the Microsoft Edge Read Aloud TTS WebSocket.
 * Port of the reference algorithm from edge-tts (drm.py / generate_sec_ms_gec_v2).
 */
@OptIn(ExperimentalUnsignedTypes::class)
internal object SecMsGecToken {

    const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"

    private const val WIN_EPOCH = 11_644_473_600.0

    private val SHA256_INITIAL = uintArrayOf(
        0x6A09E667u, 0xBB67AE85u, 0x3C6EF372u, 0xA54FF53Au,
        0x510E527Fu, 0x9B05688Cu, 0x1F83D9ABu, 0x5BE0CD19u
    )
    private val SHA256_STATE = uintArrayOf(
        0xFD9FBEA2u, 0x91243CE7u, 0xBE499094u, 0xCD2E1E0Au,
        0x6C006F49u, 0x04BD35ABu, 0xFEB0A7E4u, 0x03EFFBD2u
    )
    private val SHA256_SCHEDULE = uintArrayOf(
        0xEB24BF9Eu, 0x1558691Fu, 0xA0C09EE2u, 0x0CFA32BAu,
        0xA622EE8Cu, 0xD1DD9491u, 0xC0DD25A0u, 0xF9E70AB6u,
        0xF0C31573u, 0x7058CE4Eu, 0x7188E606u, 0x00E5AB33u,
        0xD258B060u, 0x72766564u
    )
    private val SHA256_ROUND_CONSTANTS = uintArrayOf(
        0x428A2F98u, 0x71374491u, 0xB5C0FBCFu, 0xE9B5DBA5u,
        0x3956C25Bu, 0x59F111F1u, 0x923F82A4u, 0xAB1C5ED5u,
        0xD807AA98u, 0x12835B01u, 0x243185BEu, 0x550C7DC3u,
        0x72BE5D74u, 0x80DEB1FEu, 0x9BDC06A7u, 0xC19BF174u,
        0xE49B69C1u, 0xEFBE4786u, 0x0FC19DC6u, 0x240CA1CCu,
        0x2DE92C6Fu, 0x4A7484AAu, 0x5CB0A9DCu, 0x76F988DAu,
        0x983E5152u, 0xA831C66Du, 0xB00327C8u, 0xBF597FC7u,
        0xC6E00BF3u, 0xD5A79147u, 0x06CA6351u, 0x14292967u,
        0x27B70A85u, 0x2E1B2138u, 0x4D2C6DFCu, 0x53380D13u,
        0x650A7354u, 0x766A0ABBu, 0x81C2C92Eu, 0x92722C85u,
        0xA2BFE8A1u, 0xA81A664Bu, 0xC24B8B70u, 0xC76C51A3u,
        0xD192E819u, 0xD6990624u, 0xF40E3585u, 0x106AA070u,
        0x19A4C116u, 0x1E376C08u, 0x2748774Cu, 0x34B0BCB5u,
        0x391C0CB3u, 0x4ED8AA4Au, 0x5B9CCA4Fu, 0x682E6FF3u,
        0x748F82EEu, 0x78A5636Fu, 0x84C87814u, 0x8CC70208u,
        0x90BEFFFAu, 0xA4506CEBu, 0xBEF9A3F7u, 0xC67178F2u
    )
    private const val SHA256_ADJUSTMENT = 0xC9DC06A7u
    private val SHA256_BLOCK_CONSTANTS = UIntArray(SHA256_ROUND_CONSTANTS.size) { idx ->
        when {
            idx < 14 -> SHA256_ROUND_CONSTANTS[idx]
            idx == 14 -> SHA256_ADJUSTMENT
            else -> SHA256_ROUND_CONSTANTS[idx]
        }
    }
    private const val SHA256_SIGMA0_ADJUSTMENT = 0x059C0B80u
    private const val SHA256_SIGMA1_ADJUSTMENT = 0x000B92C0u

    private val CS64_COEFFICIENTS = arrayOf(
        0xE82E91B1u to 0xB32700D0u,
        0x44DE24C6u to 0x88DFF51Du,
        0x3BEB65BCu to 0x29514038u,
        0xC89C5933u to 0xB328CBDFu,
        0x8D1EC211u to 0xD405B4D5u,
        0x314EF5D5u to 0x26E55F3Cu,
        0xE92491B1u to 0x607801C6u,
        0xF0A5B9D5u to 0x82B2C1FBu,
        0x06064CF3u to 0xFA51A3DAu,
        0xDA79FA60u to 0x207CC464u,
        0xBED20560u to 0x3C3C74F3u,
        0x89F9C9F8u to 0xD2D14B61u,
        0x35FA38C6u to 0xBB04A2C1u,
        0xCB49E3C6u to 0xC5626167u
    )
    private const val CS64_FACTOR = 0x82893933u
    private const val CS64_ADJUSTMENT0 = 0xF2F90B1Au
    private const val CS64_ADJUSTMENT1 = 0x0B1A0000u

    fun generate(unixTimestampSeconds: Double = System.currentTimeMillis() / 1000.0): String {
        var ticks = unixTimestampSeconds + WIN_EPOCH
        ticks -= ticks % 300.0
        ticks *= 1e7
        val str = String.format(Locale.US, "%.0f", ticks) + TRUSTED_CLIENT_TOKEN
        val data = str.toByteArray(Charsets.US_ASCII)
        val digest = sha256Digest(data)
        val (w0, w1) = cs64Digest(data, digest)
        val cs64Bytes = ByteArray(8)
        putLeUInt(cs64Bytes, 0, w0)
        putLeUInt(cs64Bytes, 4, w1)
        return hexUpper(cs64Bytes) + "-" + hexUpper(digest)
    }

    private fun putLeUInt(dest: ByteArray, offset: Int, value: UInt) {
        dest[offset] = (value and 0xFFu).toByte()
        dest[offset + 1] = ((value shr 8) and 0xFFu).toByte()
        dest[offset + 2] = ((value shr 16) and 0xFFu).toByte()
        dest[offset + 3] = ((value shr 24) and 0xFFu).toByte()
    }

    private fun leUInt(bytes: ByteArray, offset: Int): UInt =
        (bytes[offset].toUInt() and 0xFFu) or
            ((bytes[offset + 1].toUInt() and 0xFFu) shl 8) or
            ((bytes[offset + 2].toUInt() and 0xFFu) shl 16) or
            ((bytes[offset + 3].toUInt() and 0xFFu) shl 24)

    private fun beUInt(bytes: ByteArray, offset: Int): UInt =
        ((bytes[offset].toUInt() and 0xFFu) shl 24) or
            ((bytes[offset + 1].toUInt() and 0xFFu) shl 16) or
            ((bytes[offset + 2].toUInt() and 0xFFu) shl 8) or
            (bytes[offset + 3].toUInt() and 0xFFu)

    private fun hexUpper(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789ABCDEF"[v ushr 4])
            sb.append("0123456789ABCDEF"[v and 0x0F])
        }
        return sb.toString()
    }

    private fun rol16(value: UInt): UInt = (value shl 16) or (value shr 16)
    private fun rotr(value: UInt, bits: Int): UInt = (value shr bits) or (value shl (32 - bits))

    private fun wordsLe4Even(data: ByteArray): List<UInt> {
        val paddedLen = ((data.size + 3) / 4) * 4
        if (paddedLen == 0) return emptyList()
        val out = ArrayList<UInt>(paddedLen / 4 + 1)
        for (i in 0 until paddedLen step 4) {
            var w = 0u
            for (b in 0 until 4) {
                val idx = i + b
                if (idx < data.size) w = w or ((data[idx].toUInt() and 0xFFu) shl (8 * b))
            }
            out.add(w)
        }
        if (out.size % 2 == 1) out.add(0u)
        return out
    }

    private fun sigma0(value: UInt): UInt =
        (value shr 7) xor (value shl 25) xor (value shr 18) xor (value shl 14) xor (value shr 3)

    private fun sigma1(value: UInt): UInt =
        (value shr 17) xor (value shl 15) xor (value shr 19) xor (value shl 13) xor (value shr 10)

    private fun sha256Rounds(state: UIntArray, words: List<UInt>, firstRound: Int = 0): UIntArray {
        var a = state[0]; var b = state[1]; var c = state[2]; var d = state[3]
        var e = state[4]; var f = state[5]; var g = state[6]; var h = state[7]
        val constants = if (firstRound == 14) SHA256_BLOCK_CONSTANTS else SHA256_ROUND_CONSTANTS
        val aligned = minOf(64, ((firstRound + 7) / 8) * 8)
        for (index in firstRound until aligned) {
            val t1 = h + (rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)) +
                (g xor (e and (f xor g))) + constants[index] + words[index]
            val t2 = (rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)) + ((a and b) or (c and (a or b)))
            val newA = t1 + t2
            h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = newA
        }
        for (index in aligned until 64 step 8) {
            var t1 = h + (rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)) +
                (g xor (e and (f xor g))) + constants[index] + words[index]
            d += t1
            h = t1 + (rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)) + ((a and b) or (c and (a or b)))

            t1 = g + (rotr(d, 6) xor rotr(d, 11) xor rotr(d, 25)) +
                (f xor (d and (e xor f))) + constants[index + 1] + words[index + 1]
            c += t1
            g = t1 + (rotr(h, 2) xor rotr(h, 13) xor rotr(h, 22)) + ((h and a) or (b and (h or a)))

            t1 = f + (rotr(c, 6) xor rotr(c, 11) xor rotr(c, 25)) +
                (e xor (c and (d xor e))) + constants[index + 2] + words[index + 2]
            b += t1
            f = t1 + (rotr(g, 2) xor rotr(g, 13) xor rotr(g, 22)) + ((g and h) or (a and (g or h)))

            t1 = e + (rotr(b, 6) xor rotr(b, 11) xor rotr(b, 25)) +
                (d xor (b and (c xor d))) + constants[index + 3] + words[index + 3]
            a += t1
            e = t1 + (rotr(f, 2) xor rotr(f, 13) xor rotr(f, 22)) + ((f and g) or (h and (f or g)))

            t1 = d + (rotr(a, 6) xor rotr(a, 11) xor rotr(a, 25)) +
                (c xor (a and (b xor c))) + constants[index + 4] + words[index + 4]
            h += t1
            d = t1 + (rotr(e, 2) xor rotr(e, 13) xor rotr(e, 22)) + ((e and f) or (g and (e or f)))

            t1 = c + (rotr(h, 6) xor rotr(h, 11) xor rotr(h, 25)) +
                (b xor (h and (a xor b))) + constants[index + 5] + words[index + 5]
            g += t1
            c = t1 + (rotr(d, 2) xor rotr(d, 13) xor rotr(d, 22)) + ((d and e) or (f and (d or e)))

            t1 = b + (rotr(g, 6) xor rotr(g, 11) xor rotr(g, 25)) +
                (a xor (g and (h xor a))) + constants[index + 6] + words[index + 6]
            f += t1
            b = t1 + (rotr(c, 2) xor rotr(c, 13) xor rotr(c, 22)) + ((c and d) or (e and (c or d)))

            t1 = a + (rotr(f, 6) xor rotr(f, 11) xor rotr(f, 25)) +
                (h xor (f and (g xor h))) + constants[index + 7] + words[index + 7]
            e += t1
            a = t1 + (rotr(b, 2) xor rotr(b, 13) xor rotr(b, 22)) + ((b and c) or (d and (b or c)))
        }
        return uintArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expandSha256Schedule(words: MutableList<UInt>, firstWord: Int = 16) {
        for (index in firstWord until 64) {
            val x = words[index - 2]
            val y = words[index - 15]
            val s1 = sigma1(x)
            val s0 = sigma0(y)
            words.add(s1 + words[index - 7] + s0 + words[index - 16])
        }
    }

    private fun sha256Init(data: ByteArray): UIntArray {
        val words = ArrayList<UInt>(64)
        repeat(14) { words.add(0u) }
        words.add(
            ((data[0].toUInt() and 0xFFu) shl 16) or
                ((data[1].toUInt() and 0xFFu) shl 8) or
                (data[2].toUInt() and 0xFFu)
        )
        words.add(beUInt(data, 3))
        for (index in 16 until 30) {
            var value = SHA256_SCHEDULE[index - 16]
            if (index - 2 >= 14) {
                value += if (index == 16) sigma1(words[index - 2]) xor SHA256_SIGMA1_ADJUSTMENT
                else sigma1(words[index - 2])
            }
            if (index - 7 >= 14) value += words[index - 7]
            if (index - 15 >= 14) {
                value += if (index == 29) sigma0(words[index - 15]) xor SHA256_SIGMA0_ADJUSTMENT
                else sigma0(words[index - 15])
            }
            words.add(value)
        }
        words.add(
            sigma1(words[28]) + words[23] + sigma0(words[15]) + words[14] +
                SHA256_ADJUSTMENT - SHA256_ROUND_CONSTANTS[14]
        )
        expandSha256Schedule(words, 31)
        val working = sha256Rounds(SHA256_STATE, words, 14)
        return UIntArray(8) { idx -> SHA256_INITIAL[idx] + working[idx] }
    }

    private fun sha256Digest(data: ByteArray): ByteArray {
        if (data.size < 7) error("Token salt must contain at least seven bytes")
        val length = 57 + data.size
        val zeros = (((55 - length) % 64) + 64) % 64
        val tail = ByteArray(data.size - 7 + 1 + zeros + 8)
        System.arraycopy(data, 7, tail, 0, data.size - 7)
        tail[data.size - 7] = 0x80.toByte()
        val bitLen = length.toLong() * 8L
        val lenOffset = tail.size - 8
        for (i in 0 until 8) {
            tail[lenOffset + i] = ((bitLen ushr (56 - i * 8)) and 0xFFL).toByte()
        }
        var state = sha256Init(data.copyOfRange(0, 7))
        var offset = 0
        while (offset < tail.size) {
            val words = ArrayList<UInt>(64)
            for (i in 0 until 16) words.add(beUInt(tail, offset + i * 4))
            expandSha256Schedule(words, 16)
            val working = sha256Rounds(state, words, 0)
            state = UIntArray(8) { idx -> state[idx] + working[idx] }
            offset += 64
        }
        val out = ByteArray(32)
        for (i in 0 until 8) {
            val v = state[i]
            out[i * 4] = ((v shr 24) and 0xFFu).toByte()
            out[i * 4 + 1] = ((v shr 16) and 0xFFu).toByte()
            out[i * 4 + 2] = ((v shr 8) and 0xFFu).toByte()
            out[i * 4 + 3] = (v and 0xFFu).toByte()
        }
        return out
    }

    private fun cs64Digest(data: ByteArray, digest: ByteArray): Pair<UInt, UInt> {
        val keyA = leUInt(digest, 0) or 1u
        val keyB = leUInt(digest, 4) or 1u
        val factors = arrayOf(keyA * CS64_FACTOR, keyB * CS64_FACTOR)
        val terms = ArrayList<UInt>(64)
        val offsets = ArrayList<UInt>(64)
        for (index in CS64_COEFFICIENTS.indices) {
            terms.add(CS64_COEFFICIENTS[index].first * factors[index % 2])
            offsets.add(CS64_COEFFICIENTS[index].second)
        }
        val withZero = ByteArray(data.size + 1)
        withZero[0] = 0
        System.arraycopy(data, 0, withZero, 1, data.size)
        val words = wordsLe4Even(withZero)
        for ((index, word) in words.withIndex()) {
            var term = word * (if (index % 2 == 0) keyA else keyB)
            var offset = rol16(word) * (if (index % 2 == 0) 0xEF0569FBu else 0xC31713DBu)
            if (index == 0) {
                term += CS64_ADJUSTMENT0 * factors[0]
                offset += CS64_ADJUSTMENT1
            }
            terms.add(term)
            offsets.add(offset)
        }
        var swapAcc = 0u
        var swapLast = 0u
        var state = 0u
        var acc = 0u
        var index = 0
        while (index < terms.size) {
            val x = terms[index]
            val y = terms[index + 1]
            var t = rol16(offsets[index] + x)
            var q = t * 0x76F50F34u
            swapAcc += (rol16(q) * 0xC3EFEA97u + q)
            t = rol16(offsets[index + 1] + y)
            q = t * 0x1881CE3Cu
            swapLast = rol16(q) * 0x35BD1EC9u + q
            swapAcc += swapLast

            state = state * keyA + x
            state = rol16(state) * 0xCF98B111u
            state = rol16(state) * 0x87085B9Fu
            state = rol16(state) * 0x12CEB96Du
            state = rol16(state) * 0x257E1D83u
            acc += state
            t = state * keyB + y
            t = rol16(t) * 0xA27416F5u
            t = rol16(t) * 0xD38396FFu
            state = rol16(rol16(t) * 0x7C932B89u) * 0xBFA49F69u
            acc += state
            index += 2
        }
        return (swapLast xor state) to (swapAcc xor acc)
    }
}
