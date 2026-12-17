package com.example.engine

/**
 * Small growable primitive int array used while building text mappings without boxing.
 */
internal class IntList(initialCapacity: Int = 16) {
    private var data = IntArray(initialCapacity.coerceAtLeast(4))
    var size = 0
        private set

    fun add(value: Int) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = value
    }

    fun toIntArray(): IntArray = data.copyOf(size)
}

/**
 * Growable primitive float buffer that avoids boxing and per-sample GC pressure.
 */
internal class FloatAccumulator(initialCapacity: Int = 4096) {
    private var data = FloatArray(initialCapacity.coerceAtLeast(16))
    var size = 0
        private set

    fun isEmpty(): Boolean = size == 0

    fun add(value: Float) {
        ensureCapacity(size + 1)
        data[size++] = value
    }

    fun addAll(values: FloatArray, count: Int = values.size) {
        if (count <= 0) return
        ensureCapacity(size + count)
        values.copyInto(data, size, 0, count)
        size += count
    }

    fun addZeros(count: Int) {
        if (count <= 0) return
        ensureCapacity(size + count)
        java.util.Arrays.fill(data, size, size + count, 0f)
        size += count
    }

    fun toFloatArray(): FloatArray = data.copyOf(size)

    private fun ensureCapacity(required: Int) {
        if (required <= data.size) return
        var next = data.size
        while (next < required) next = maxOf(next * 2, required)
        data = data.copyOf(next)
    }
}

/**
 * Text plus a per-character map back to the source text it came from.
 * Each character at index i maps to the source range [mapToOriginalStart[i], mapToOriginalEnd[i]).
 */
internal class MappedText(
    val text: String,
    val mapToOriginalStart: IntArray,
    val mapToOriginalEnd: IntArray
) {
    companion object {
        fun identity(text: String): MappedText = MappedText(
            text = text,
            mapToOriginalStart = IntArray(text.length) { it },
            mapToOriginalEnd = IntArray(text.length) { it + 1 }
        )
    }

    fun replace(regex: Regex, transform: (MatchResult) -> String?): MappedText {
        val matches = regex.findAll(text).toList()
        if (matches.isEmpty()) return this
        val out = StringBuilder(text.length + 16)
        val starts = IntList(text.length + 16)
        val ends = IntList(text.length + 16)
        var cursor = 0
        for (m in matches) {
            val rStart = m.range.first
            val rEndExcl = m.range.last + 1
            if (rStart < cursor) continue
            while (cursor < rStart) {
                out.append(text[cursor])
                starts.add(mapToOriginalStart[cursor])
                ends.add(mapToOriginalEnd[cursor])
                cursor++
            }
            val replacement = transform(m) ?: m.value
            if (replacement == m.value) {
                for (i in rStart until rEndExcl) {
                    out.append(text[i])
                    starts.add(mapToOriginalStart[i])
                    ends.add(mapToOriginalEnd[i])
                }
            } else {
                val origStart = mapToOriginalStart[rStart]
                val origEnd = mapToOriginalEnd[rEndExcl - 1].coerceAtLeast(origStart + 1)
                for (ch in replacement) {
                    out.append(ch)
                    starts.add(origStart)
                    ends.add(origEnd)
                }
            }
            cursor = rEndExcl
        }
        while (cursor < text.length) {
            out.append(text[cursor])
            starts.add(mapToOriginalStart[cursor])
            ends.add(mapToOriginalEnd[cursor])
            cursor++
        }
        return MappedText(out.toString(), starts.toIntArray(), ends.toIntArray())
    }

    fun replace(regex: Regex, replacement: String): MappedText =
        replace(regex) { replacement }

    fun replaceLiteral(old: String, new: String): MappedText {
        if (old.isEmpty()) return this
        return replace(Regex(Regex.escape(old))) { new }
    }

    fun replaceChar(old: Char, new: Char): MappedText {
        if (old == new) return this
        return replace(Regex(Regex.escape(old.toString()))) { new.toString() }
    }

    fun trim(): MappedText {
        var start = 0
        var end = text.length
        while (start < end && text[start].isWhitespace()) start++
        while (end > start && text[end - 1].isWhitespace()) end--
        if (start == 0 && end == text.length) return this
        return MappedText(
            text = text.substring(start, end),
            mapToOriginalStart = mapToOriginalStart.copyOfRange(start, end),
            mapToOriginalEnd = mapToOriginalEnd.copyOfRange(start, end)
        )
    }

    fun shiftOriginalOffsets(offset: Int): MappedText {
        if (offset == 0) return this
        val starts = IntArray(text.length) { mapToOriginalStart[it] + offset }
        val ends = IntArray(text.length) { mapToOriginalEnd[it] + offset }
        return MappedText(text, starts, ends)
    }

    fun toSpokenMapping(): SpokenTextMapping =
        SpokenTextMapping(text, mapToOriginalStart, mapToOriginalEnd)
}

/**
 * Composes two text mappings: first maps A -> B, second maps B -> C.
 * Returns a mapping from C back to A.
 */
internal fun composeSpokenMappings(
    first: SpokenTextMapping,
    second: SpokenTextMapping
): SpokenTextMapping {
    val outLen = second.spokenText.length
    if (outLen == 0) return SpokenTextMapping("", IntArray(0), IntArray(0))
    val firstLen = first.spokenText.length
    val firstValid = firstLen > 0 &&
        first.mapToOriginalStart.size >= firstLen &&
        first.mapToOriginalEnd.size >= firstLen
    val starts = IntArray(outLen)
    val ends = IntArray(outLen)
    for (i in 0 until outLen) {
        val bStart = second.mapToOriginalStart.getOrElse(i) { 0 }.coerceIn(0, maxOf(firstLen - 1, 0))
        val bEnd = second.mapToOriginalEnd.getOrElse(i) { bStart + 1 }.coerceAtLeast(bStart + 1)
        if (!firstValid) {
            starts[i] = bStart
            ends[i] = bEnd
            continue
        }
        val safeBStart = bStart.coerceIn(0, firstLen - 1)
        val safeBEnd = (bEnd - 1).coerceIn(0, firstLen - 1)
        val origStart = first.mapToOriginalStart[safeBStart]
        val origEnd = first.mapToOriginalEnd[safeBEnd].coerceAtLeast(origStart + 1)
        starts[i] = origStart
        ends[i] = origEnd
    }
    return SpokenTextMapping(second.spokenText, starts, ends)
}
