package com.example.engine

import org.json.JSONObject
import java.io.File
import java.text.Normalizer

/**
 * Pure-Kotlin multilingual grapheme-to-IPA phonemizer and tokenizer mapper for
 * Kokoro-82M ONNX (`tokenizer.json`) and Piper VITS ONNX (`.onnx.json` `phoneme_id_map`).
 */
object OfflineNeuralPhonemizer {

    private const val MAX_KOKORO_PHONEME_TOKENS = 440

    fun loadKokoroVocab(tokenizerJsonFile: File): Map<String, Long> {
        if (!tokenizerJsonFile.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(tokenizerJsonFile.readText())
            val modelObj = root.optJSONObject("model")
            val vocabObj = modelObj?.optJSONObject("vocab") ?: root.optJSONObject("vocab") ?: return@runCatching emptyMap()
            buildMap {
                val keys = vocabObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, vocabObj.optLong(k, 0L))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun loadPiperPhonemeMap(configJsonFile: File): Pair<Int, Map<String, IntArray>> {
        if (!configJsonFile.exists()) return 22050 to emptyMap()
        return runCatching {
            val root = JSONObject(configJsonFile.readText())
            val sampleRate = root.optJSONObject("audio")?.optInt("sample_rate", 22050) ?: 22050
            val idMapObj = root.optJSONObject("phoneme_id_map") ?: return@runCatching sampleRate to emptyMap()
            val parsed = buildMap {
                val keys = idMapObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val arr = idMapObj.optJSONArray(k) ?: continue
                    val ids = IntArray(arr.length()) { idx -> arr.optInt(idx, 0) }
                    put(k, ids)
                }
            }
            sampleRate to parsed
        }.getOrDefault(22050 to emptyMap())
    }

    fun encodeForKokoro(
        text: String,
        languageCode: String,
        vocab: Map<String, Long>
    ): LongArray {
        val ipa = textToIpa(text, languageCode)
        val ids = ArrayList<Long>(ipa.length + 4)
        ids.add(0L)
        var i = 0
        while (i < ipa.length && ids.size < MAX_KOKORO_PHONEME_TOKENS) {
            val cp = ipa.codePointAt(i)
            val charStr = String(Character.toChars(cp))
            val direct = vocab[charStr]
            if (direct != null && direct > 0L) {
                ids.add(direct)
            } else {
                appendKokoroFallback(charStr, vocab, ids)
            }
            i += Character.charCount(cp)
        }
        if (ids.size <= 1) {
            for (ch in text.lowercase().take(200)) {
                vocab[ch.toString()]?.takeIf { it > 0L }?.let { ids.add(it) }
            }
        }
        ids.add(0L)
        return ids.toLongArray()
    }

    private fun appendKokoroFallback(sym: String, vocab: Map<String, Long>, out: MutableList<Long>) {
        fun addIfPositive(key: String): Boolean {
            val id = vocab[key]
            return if (id != null && id > 0L) {
                out.add(id)
                true
            } else {
                false
            }
        }
        when (sym) {
            "ʧ" -> {
                addIfPositive("t")
                addIfPositive("ʃ")
            }
            "ʤ" -> {
                addIfPositive("d")
                addIfPositive("ʒ")
            }
            "\u0303" -> addIfPositive("ŋ")
            "ɡ" -> addIfPositive("g")
            "g" -> addIfPositive("ɡ")
            "ɨ" -> { if (!addIfPositive("ə") && !addIfPositive("ɪ")) addIfPositive("i") }
            "ɾ" -> addIfPositive("r")
            "ʁ" -> { if (!addIfPositive("h")) addIfPositive("r") }
            "ɹ" -> { if (!addIfPositive("ɾ")) addIfPositive("r") }
            "r" -> { if (!addIfPositive("ɾ")) addIfPositive("ɹ") }
            "θ" -> addIfPositive("s")
            "ð" -> addIfPositive("d")
            "ɲ" -> { if (addIfPositive("n")) addIfPositive("j") }
            "ʎ" -> { if (addIfPositive("l")) addIfPositive("j") }
            "y" -> addIfPositive("i")
            "ø", "œ" -> { if (!addIfPositive("ɜ")) addIfPositive("e") }
            "x", "ç" -> addIfPositive("h")
            "ʝ" -> addIfPositive("j")
            "…", "—" -> { if (!addIfPositive(",")) addIfPositive(".") }
            else -> {
                val asciiFallback = Normalizer.normalize(sym, Normalizer.Form.NFD)
                    .replace(Regex("\\p{M}+"), "")
                for (ch in asciiFallback) {
                    addIfPositive(ch.toString())
                }
            }
        }
    }

    fun encodeForPiper(
        text: String,
        languageCode: String,
        phonemeIdMap: Map<String, IntArray>
    ): LongArray {
        val ipa = textToIpa(text, languageCode)
        val bos = phonemeIdMap["^"] ?: intArrayOf(1)
        val eos = phonemeIdMap["$"] ?: intArrayOf(2)
        val pad = phonemeIdMap["_"] ?: intArrayOf(0)
        val spaceIds = phonemeIdMap[" "] ?: intArrayOf(3)

        val out = ArrayList<Long>(ipa.length * 2 + 8)
        bos.forEach { out.add(it.toLong()) }
        pad.forEach { out.add(it.toLong()) }

        fun emitMapped(mapped: IntArray) {
            mapped.forEach { out.add(it.toLong()) }
            pad.forEach { out.add(it.toLong()) }
        }

        var i = 0
        while (i < ipa.length) {
            // 1. Check 2-char precomposed nasal vowel match first when Piper config uses NFC ("ã", "õ", "ẽ", "ĩ", "ũ")
            if (i + 1 < ipa.length && ipa[i + 1] == '\u0303') {
                val pair = ipa.substring(i, i + 2)
                val exactPair = phonemeIdMap[pair]
                if (exactPair != null) {
                    emitMapped(exactPair)
                    i += 2
                    continue
                }
                val precomposedNasal = when (ipa[i]) {
                    'a', 'ɐ' -> "ã"
                    'e', 'ɛ' -> "ẽ"
                    'i' -> "ĩ"
                    'o', 'ɔ' -> "õ"
                    'u' -> "ũ"
                    else -> null
                }
                val nfcMapped = precomposedNasal?.let { phonemeIdMap[it] }
                if (nfcMapped != null && phonemeIdMap["\u0303"] == null) {
                    emitMapped(nfcMapped)
                    i += 2
                    continue
                }
            }

            // 2. Longest multi-char key in phonemeIdMap (e.g. "tʃ", "dʒ", "iː", "eɪ", "aɪ")
            var matchedMulti = false
            for (len in 3 downTo 2) {
                if (i + len <= ipa.length) {
                    val sub = ipa.substring(i, i + len)
                    val m = phonemeIdMap[sub]
                    if (m != null) {
                        emitMapped(m)
                        i += len
                        matchedMulti = true
                        break
                    }
                }
            }
            if (matchedMulti) continue

            val cp = ipa.codePointAt(i)
            val rawSym = String(Character.toChars(cp))
            val direct = phonemeIdMap[rawSym] ?: if (rawSym == " ") spaceIds else null
            if (direct != null) {
                emitMapped(direct)
            } else {
                when (rawSym) {
                    "ʧ" -> {
                        val multi = phonemeIdMap["tʃ"]
                        if (multi != null) {
                            emitMapped(multi)
                        } else {
                            phonemeIdMap["t"]?.let(::emitMapped)
                            phonemeIdMap["ʃ"]?.let(::emitMapped)
                        }
                    }
                    "ʤ" -> {
                        val multi = phonemeIdMap["dʒ"]
                        if (multi != null) {
                            emitMapped(multi)
                        } else {
                            phonemeIdMap["d"]?.let(::emitMapped)
                            phonemeIdMap["ʒ"]?.let(::emitMapped)
                        }
                    }
                    "ɡ" -> phonemeIdMap["g"]?.let(::emitMapped)
                    "g" -> phonemeIdMap["ɡ"]?.let(::emitMapped)
                    "ɐ" -> phonemeIdMap["a"]?.let(::emitMapped)
                    "ɨ" -> (phonemeIdMap["ə"] ?: phonemeIdMap["ɪ"] ?: phonemeIdMap["i"])?.let(::emitMapped)
                    "ɾ", "ɹ" -> phonemeIdMap["r"]?.let(::emitMapped)
                    "ʁ" -> (phonemeIdMap["x"] ?: phonemeIdMap["h"] ?: phonemeIdMap["r"])?.let(::emitMapped)
                    "\u0303" -> phonemeIdMap["ŋ"]?.let(::emitMapped)
                    else -> {
                        val asciiFallback = Normalizer.normalize(rawSym, Normalizer.Form.NFD)
                            .replace(Regex("\\p{M}+"), "")
                        for (ch in asciiFallback) {
                            phonemeIdMap[ch.toString()]?.let(::emitMapped)
                        }
                    }
                }
            }
            i += Character.charCount(cp)
        }
        eos.forEach { out.add(it.toLong()) }
        return out.toLongArray()
    }

    fun splitNeuralClauses(text: String, maxChars: Int = 260): List<String> {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return emptyList()
        if (normalized.length <= maxChars) return listOf(normalized)

        val clauses = mutableListOf<String>()
        val sentenceParts = normalized.split(Regex("(?<=[.!?;:…])\\s+"))
        val current = StringBuilder()
        for (part in sentenceParts) {
            if (part.length > maxChars) {
                if (current.isNotEmpty()) {
                    clauses.add(current.toString().trim())
                    current.clear()
                }
                val words = part.split(' ')
                val sub = StringBuilder()
                for (w in words) {
                    if (sub.length + w.length + 1 > maxChars && sub.isNotEmpty()) {
                        clauses.add(sub.toString().trim())
                        sub.clear()
                    }
                    if (sub.isNotEmpty()) sub.append(' ')
                    sub.append(w)
                }
                if (sub.isNotEmpty()) clauses.add(sub.toString().trim())
            } else if (current.length + part.length + 1 > maxChars && current.isNotEmpty()) {
                clauses.add(current.toString().trim())
                current.clear()
                current.append(part)
            } else {
                if (current.isNotEmpty()) current.append(' ')
                current.append(part)
            }
        }
        if (current.isNotEmpty()) clauses.add(current.toString().trim())
        return clauses.filter { it.isNotBlank() }
    }

    fun normalizePortugueseTextForTts(raw: String): String =
        PortuguesePhonemizer.normalizePortugueseTextForTts(raw)

    fun textToIpa(rawText: String, languageCode: String): String {
        val prefix = languageCode.substringBefore('-').lowercase()
        val preClean = when (prefix) {
            "pt" -> PortuguesePhonemizer.normalizePortugueseTextForTts(rawText)
            "en" -> MultilingualPhonemizer.normalizeEnglishTextForTts(rawText)
            else -> rawText
                .replace('—', ',')
                .replace('–', ',')
                .replace('“', '"')
                .replace('”', '"')
                .replace('’', '\'')
                .replace('‘', '\'')
                .replace("...", "…")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
        if (preClean.isEmpty()) return ""

        val isPortugal = languageCode.equals("pt-PT", ignoreCase = true)
        val isBritish = languageCode.equals("en-GB", ignoreCase = true)
        val isCastilian = languageCode.equals("es-ES", ignoreCase = true)

        val tokens = preClean.split(' ')
        return tokens.joinToString(" ") { word ->
            when (prefix) {
                "pt" -> PortuguesePhonemizer.tokenToIpa(word, isPortugal = isPortugal)
                "en" -> MultilingualPhonemizer.englishTokenToIpa(word, isBritish = isBritish)
                "es" -> MultilingualPhonemizer.spanishTokenToIpa(word, isCastilian = isCastilian)
                "fr" -> MultilingualPhonemizer.frenchTokenToIpa(word)
                "it" -> MultilingualPhonemizer.italianTokenToIpa(word)
                "de" -> MultilingualPhonemizer.germanTokenToIpa(word)
                "ja" -> MultilingualPhonemizer.japaneseKanaToIpa(word)
                else -> word.lowercase()
            }
        }
    }
}
