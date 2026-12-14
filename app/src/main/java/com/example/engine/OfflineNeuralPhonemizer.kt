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

    private val ptAbbreviations = mapOf(
        "dr." to "doutor",
        "dra." to "doutora",
        "sr." to "senhor",
        "sra." to "senhora",
        "srta." to "senhorita",
        "prof." to "professor",
        "profa." to "professora",
        "cap." to "capítulo",
        "pág." to "página",
        "págs." to "páginas",
        "vol." to "volume",
        "ex." to "exemplo",
        "obs." to "observação",
        "n." to "número",
        "nº" to "número",
        "etc." to "etecetera"
    )

    private val ptNumberWords = mapOf(
        "0" to "zero", "1" to "um", "2" to "dois", "3" to "três", "4" to "quatro",
        "5" to "cinco", "6" to "seis", "7" to "sete", "8" to "oito", "9" to "nove",
        "10" to "dez", "11" to "onze", "12" to "doze", "13" to "treze", "14" to "quatorze",
        "15" to "quinze", "16" to "dezesseis", "17" to "dezessete", "18" to "dezoito", "19" to "dezenove",
        "20" to "vinte", "30" to "trinta", "40" to "quarenta", "50" to "cinquenta",
        "60" to "sessenta", "70" to "setenta", "80" to "oitenta", "90" to "noventa",
        "100" to "cem", "1000" to "mil"
    )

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
        val ids = ArrayList<Long>(ipa.length + 2)
        ids.add(0L)

        var i = 0
        while (i < ipa.length && ids.size < MAX_KOKORO_PHONEME_TOKENS) {
            val cp = ipa.codePointAt(i)
            val charStr = String(Character.toChars(cp))
            val directId = vocab[charStr]
            if (directId != null && directId > 0L) {
                ids.add(directId)
            } else {
                // Tenta decompor NFD e casar caracteres base presentes no vocabulário
                val decomposed = Normalizer.normalize(charStr, Normalizer.Form.NFD)
                var matchedAny = false
                for (ch in decomposed) {
                    if (ch.category == Char.NON_SPACING_MARK) continue
                    val fId = vocab[ch.toString()]
                    if (fId != null && fId > 0L) {
                        ids.add(fId)
                        matchedAny = true
                    }
                }
                if (!matchedAny && charStr == " ") {
                    vocab[" "]?.takeIf { it > 0L }?.let { ids.add(it) }
                }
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

        var i = 0
        while (i < ipa.length) {
            val cp = ipa.codePointAt(i)
            val sym = String(Character.toChars(cp))
            val mapped = phonemeIdMap[sym] ?: if (sym == " ") spaceIds else null
            if (mapped != null) {
                mapped.forEach { out.add(it.toLong()) }
                pad.forEach { out.add(it.toLong()) }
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

    private fun normalizeInputText(rawText: String, prefix: String): String {
        var out = rawText
            .replace('—', ',')
            .replace('–', ',')
            .replace('“', '"')
            .replace('”', '"')
            .replace('’', '\'')
            .replace(Regex("\\s+"), " ")
            .trim()

        if (prefix == "pt") {
            out = out.replace(Regex("(?i)\\b(dr\\.|dra\\.|sr\\.|sra\\.|srta\\.|prof\\.|profa\\.|cap\\.|pág\\.|págs\\.|vol\\.|ex\\.|obs\\.|n\\.|nº|etc\\.)")) { match ->
                ptAbbreviations[match.value.lowercase()] ?: match.value
            }
            out = out.replace(Regex("\\b\\d+\\b")) { match ->
                ptNumberWords[match.value] ?: match.value.map { ch ->
                    ptNumberWords[ch.toString()] ?: ch.toString()
                }.joinToString(" ")
            }
            out = out.replace("%", " por cento")
        }
        return out
    }

    fun textToIpa(rawText: String, languageCode: String): String {
        val prefix = languageCode.substringBefore('-').lowercase()
        val clean = normalizeInputText(rawText, prefix)
        if (clean.isEmpty()) return ""

        val tokens = clean.split(' ')
        return tokens.joinToString(" ") { word ->
            when (prefix) {
                "pt" -> portugueseWordToIpa(
                    rawWord = word,
                    isPortugal = languageCode.equals("pt-PT", ignoreCase = true)
                )
                "es" -> spanishWordToIpa(word)
                "fr" -> frenchWordToIpa(word)
                "it" -> italianWordToIpa(word)
                "de" -> germanWordToIpa(word)
                "ja" -> japaneseKanaToIpa(word)
                else -> englishOrGeneralWordToIpa(word)
            }
        }
    }

    private fun portugueseWordToIpa(rawWord: String, isPortugal: Boolean): String {
        val w = rawWord.lowercase()
        val leadPunct = w.takeWhile { !it.isLetterOrDigit() }
        val trailPunct = w.takeLastWhile { !it.isLetterOrDigit() }
        val core = w.drop(leadPunct.length).dropLast(trailPunct.length)
        if (core.isEmpty()) return rawWord

        val stressedVowelIndex = findPortugueseStressedVowelIndex(core)
        val sb = StringBuilder(leadPunct)
        var i = 0
        while (i < core.length) {
            val ch = core[i]
            val next = core.getOrNull(i + 1)
            val prev = core.getOrNull(i - 1)
            val stressPrefix = if (i == stressedVowelIndex) "ˈ" else ""

            when {
                core.startsWith("ch", i) -> { sb.append('ʃ'); i += 2 }
                core.startsWith("lh", i) -> { sb.append('ʎ'); i += 2 }
                core.startsWith("nh", i) -> { sb.append('ɲ'); i += 2 }
                core.startsWith("rr", i) -> { sb.append('ʁ'); i += 2 }
                core.startsWith("ss", i) -> { sb.append('s'); i += 2 }
                core.startsWith("qu", i) -> {
                    val afterQu = core.getOrNull(i + 2)
                    if (afterQu in listOf('e', 'i', 'é', 'ê', 'í')) {
                        sb.append('k'); i += 2
                    } else {
                        sb.append("kw"); i += 2
                    }
                }
                core.startsWith("gu", i) -> {
                    val afterGu = core.getOrNull(i + 2)
                    if (afterGu in listOf('e', 'i', 'é', 'ê', 'í')) {
                        sb.append('ɡ'); i += 2
                    } else {
                        sb.append("ɡw"); i += 2
                    }
                }
                core.startsWith("ão", i) -> { sb.append("${stressPrefix}aw"); i += 2 }
                core.startsWith("ãe", i) -> { sb.append("${stressPrefix}aj"); i += 2 }
                core.startsWith("õe", i) -> { sb.append("${stressPrefix}oj"); i += 2 }
                ch == 'ç' -> { sb.append('s'); i++ }
                ch == 'c' && next in listOf('e', 'i', 'é', 'ê', 'í') -> { sb.append('s'); i++ }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 'g' && next in listOf('e', 'i', 'é', 'ê', 'í') -> { sb.append('ʒ'); i++ }
                ch == 'g' -> { sb.append('ɡ'); i++ }
                ch == 'j' -> { sb.append('ʒ'); i++ }
                ch == 'h' -> { i++ }
                ch == 'r' && (i == 0 || prev == 'n' || prev == 'l' || prev == 's') -> { sb.append('ʁ'); i++ }
                ch == 'r' -> { sb.append('ɾ'); i++ }
                ch == 's' && i > 0 && i < core.lastIndex && prev.isPtVowel() && next.isPtVowel() -> {
                    sb.append('z'); i++
                }
                ch == 's' && i == core.lastIndex && isPortugal -> { sb.append('ʃ'); i++ }
                ch == 'z' && i == core.lastIndex && isPortugal -> { sb.append('ʃ'); i++ }
                ch == 'z' && i == core.lastIndex -> { sb.append('s'); i++ }
                ch == 'x' -> {
                    when {
                        i == 0 && next.isPtVowel() -> sb.append('ʃ')
                        core.startsWith("ex", i) && i == 0 && core.getOrNull(2).isPtVowel() -> sb.append('z')
                        else -> sb.append('ʃ')
                    }
                    i++
                }
                ch == 't' && !isPortugal && next in listOf('i', 'í') && i >= core.lastIndex - 1 -> {
                    sb.append("tʃ"); i++
                }
                ch == 'd' && !isPortugal && next in listOf('i', 'í') && i >= core.lastIndex - 1 -> {
                    sb.append("dʒ"); i++
                }
                ch == 'l' && !isPortugal && (next == null || !next.isPtVowel()) -> { sb.append('w'); i++ }
                ch == 'á' || ch == 'à' -> { sb.append("${stressPrefix}a"); i++ }
                ch == 'â' || ch == 'ã' -> { sb.append("${stressPrefix}a"); i++ }
                ch == 'é' || ch == 'ê' -> { sb.append("${stressPrefix}e"); i++ }
                ch == 'í' -> { sb.append("${stressPrefix}i"); i++ }
                ch == 'ó' || ch == 'ô' || ch == 'õ' -> { sb.append("${stressPrefix}o"); i++ }
                ch == 'ú' -> { sb.append("${stressPrefix}u"); i++ }
                ch in "aeiou" && i == stressedVowelIndex -> { sb.append("${stressPrefix}$ch"); i++ }
                ch in listOf('m', 'n') && (next == null || !next.isPtVowel()) && prev.isPtVowel() -> {
                    i++
                }
                else -> { sb.append(ch); i++ }
            }
        }
        sb.append(trailPunct)
        return sb.toString()
    }

    private fun findPortugueseStressedVowelIndex(word: String): Int {
        val accentedIndices = word.indices.filter { word[it] in "áàâãéêíóôõú" }
        if (accentedIndices.isNotEmpty()) return accentedIndices.last()

        val vowelIndices = word.indices.filter { word[it] in "aeiou" }
        if (vowelIndices.isEmpty()) return -1
        if (vowelIndices.size == 1) return vowelIndices.first()

        val endsWithOxytoneEnding = word.endsWith("r") ||
            word.endsWith("l") ||
            word.endsWith("z") ||
            word.endsWith("im") ||
            word.endsWith("ins") ||
            word.endsWith("um") ||
            word.endsWith("uns")

        return if (endsWithOxytoneEnding) {
            vowelIndices.last()
        } else {
            vowelIndices[vowelIndices.size - 2]
        }
    }

    private fun Char?.isPtVowel(): Boolean =
        this != null && this in "aeiouáàâãéêíóôõú"

    private fun spanishWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        val sb = StringBuilder()
        var i = 0
        while (i < w.length) {
            val ch = w[i]
            val next = w.getOrNull(i + 1)
            when {
                w.startsWith("ch", i) -> { sb.append("tʃ"); i += 2 }
                w.startsWith("ll", i) -> { sb.append('ʝ'); i += 2 }
                w.startsWith("rr", i) -> { sb.append('r'); i += 2 }
                w.startsWith("qu", i) -> { sb.append('k'); i += 2 }
                ch == 'ñ' -> { sb.append('ɲ'); i++ }
                ch == 'j' -> { sb.append('x'); i++ }
                ch == 'g' && next in listOf('e', 'i', 'é', 'í') -> { sb.append('x'); i++ }
                ch == 'c' && next in listOf('e', 'i', 'é', 'í') -> { sb.append('θ'); i++ }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 'z' -> { sb.append('θ'); i++ }
                ch == 'h' -> i++
                ch == 'v' -> { sb.append('b'); i++ }
                ch == 'á' -> { sb.append("ˈa"); i++ }
                ch == 'é' -> { sb.append("ˈe"); i++ }
                ch == 'í' -> { sb.append("ˈi"); i++ }
                ch == 'ó' -> { sb.append("ˈo"); i++ }
                ch == 'ú' || ch == 'ü' -> { sb.append("ˈu"); i++ }
                else -> { sb.append(ch); i++ }
            }
        }
        return sb.toString()
    }

    private fun frenchWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        return w.replace("ch", "ʃ")
            .replace("gn", "ɲ")
            .replace("ou", "u")
            .replace("oi", "wa")
            .replace("eau", "o")
            .replace("au", "o")
            .replace("é", "e")
            .replace("è", "ɛ")
            .replace("ê", "ɛ")
            .replace("à", "a")
            .replace("ç", "s")
            .replace("j", "ʒ")
            .replace("r", "ʁ")
    }

    private fun italianWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        return w.replace("gli", "ʎi")
            .replace("gn", "ɲ")
            .replace("sci", "ʃi")
            .replace("sce", "ʃe")
            .replace("ch", "k")
            .replace("gh", "ɡ")
            .replace("ci", "tʃi")
            .replace("ce", "tʃe")
            .replace("gi", "dʒi")
            .replace("ge", "dʒe")
            .replace("z", "ts")
    }

    private fun germanWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        return w.replace("sch", "ʃ")
            .replace("ch", "x")
            .replace("tsch", "tʃ")
            .replace("ei", "aɪ")
            .replace("ie", "iː")
            .replace("eu", "ɔʏ")
            .replace("äu", "ɔʏ")
            .replace("ä", "ɛ")
            .replace("ö", "ø")
            .replace("ü", "y")
            .replace("ß", "s")
            .replace("j", "j")
            .replace("w", "v")
            .replace("v", "f")
            .replace("z", "ts")
    }

    private fun japaneseKanaToIpa(rawWord: String): String {
        val sb = StringBuilder()
        for (ch in rawWord) {
            val mapped = when (ch) {
                'あ', 'ア' -> "a"
                'い', 'イ' -> "i"
                'う', 'ウ' -> "ɯ"
                'え', 'エ' -> "e"
                'お', 'オ' -> "o"
                'か', 'カ' -> "ka"
                'き', 'キ' -> "ki"
                'く', 'ク' -> "kɯ"
                'け', 'ケ' -> "ke"
                'こ', 'コ' -> "ko"
                'さ', 'サ' -> "sa"
                'し', 'シ' -> "ɕi"
                'す', 'ス' -> "sɯ"
                'せ', 'セ' -> "se"
                'そ', 'ソ' -> "so"
                'た', 'タ' -> "ta"
                'ち', 'チ' -> "tɕi"
                'つ', 'ツ' -> "tsɯ"
                'て', 'テ' -> "te"
                'と', 'ト' -> "to"
                'な', 'ナ' -> "na"
                'に', 'ニ' -> "ni"
                'ぬ', 'ヌ' -> "nɯ"
                'ね', 'ネ' -> "ne"
                'の', 'ノ' -> "no"
                'は', 'ハ' -> "ha"
                'ひ', 'ヒ' -> "çi"
                'ふ', 'フ' -> "ɸɯ"
                'へ', 'ヘ' -> "he"
                'ほ', 'ホ' -> "ho"
                'ま', 'マ' -> "ma"
                'み', 'ミ' -> "mi"
                'む', 'ム' -> "mɯ"
                'め', 'メ' -> "me"
                'も', 'モ' -> "mo"
                'ら', 'ラ' -> "ɾa"
                'り', 'リ' -> "ɾi"
                'る', 'ル' -> "ɾɯ"
                'れ', 'レ' -> "ɾe"
                'ろ', 'ロ' -> "ɾo"
                'わ', 'ワ' -> "wa"
                'を', 'ヲ' -> "o"
                'ん', 'ン' -> "ɴ"
                '。' -> "."
                '、' -> ","
                else -> ch.toString()
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun englishOrGeneralWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        val sb = StringBuilder()
        var i = 0
        while (i < w.length) {
            when {
                w.startsWith("tion", i) -> { sb.append("ʃən"); i += 4 }
                w.startsWith("sion", i) -> { sb.append("ʒən"); i += 4 }
                w.startsWith("th", i) -> { sb.append('θ'); i += 2 }
                w.startsWith("sh", i) -> { sb.append('ʃ'); i += 2 }
                w.startsWith("ch", i) -> { sb.append("tʃ"); i += 2 }
                w.startsWith("ph", i) -> { sb.append('f'); i += 2 }
                w.startsWith("ng", i) -> { sb.append('ŋ'); i += 2 }
                w.startsWith("qu", i) -> { sb.append("kw"); i += 2 }
                w.startsWith("ee", i) -> { sb.append("iː"); i += 2 }
                w.startsWith("oo", i) -> { sb.append("uː"); i += 2 }
                w[i] == 'c' && w.getOrNull(i + 1) in listOf('e', 'i', 'y') -> { sb.append('s'); i++ }
                w[i] == 'c' -> { sb.append('k'); i++ }
                w[i] == 'j' -> { sb.append("dʒ"); i++ }
                w[i] == 'r' -> { sb.append('ɹ'); i++ }
                w[i] == 'y' -> { sb.append('j'); i++ }
                else -> { sb.append(w[i]); i++ }
            }
        }
        return sb.toString()
    }
}
