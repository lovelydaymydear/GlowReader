package com.example.engine

/**
 * Rule- and lexicon-backed grapheme-to-IPA phonemizers for English, Spanish, French, Italian,
 * German, and Japanese so Kokoro-82M, Parler/Piper, and Pocket voices receive authentic IPA tokens
 * rather than raw orthography.
 */
internal object MultilingualPhonemizer {

    // ==================== ENGLISH (Misaki / eSpeak-NG compatible IPA) ====================

    fun normalizeEnglishTextForTts(raw: String): String = normalizeEnglishTextMapped(raw).text

    fun normalizeEnglishTextMapped(raw: String): MappedText {
        var s = MappedText.identity(raw)
            .replaceChar('—', ',')
            .replaceChar('–', ',')
            .replaceChar('“', '"')
            .replaceChar('”', '"')
            .replaceChar('’', '\'')
            .replaceChar('‘', '\'')
            .replaceLiteral("...", "…")
            .replace(Regex("\\bMr\\.")) { "mister" }
            .replace(Regex("\\bMrs\\.")) { "misses" }
            .replace(Regex("\\bMs\\.")) { "miz" }
            .replace(Regex("\\bDr\\.")) { "doctor" }
            .replace(Regex("\\bProf\\.")) { "professor" }
            .replace(Regex("\\bvs\\.", RegexOption.IGNORE_CASE)) { "versus" }
            .replace(Regex("\\betc\\.", RegexOption.IGNORE_CASE)) { "et cetera" }

        s = s.replace(Regex("\\$\\s*(\\d{1,6})(?:\\.(\\d{1,2}))?")) { m ->
            val dollars = m.groupValues[1].toIntOrNull() ?: 0
            val centsStr = m.groupValues.getOrNull(2).orEmpty()
            val dWord = if (dollars == 1) "dollar" else "dollars"
            val base = "${enIntToWords(dollars)} $dWord"
            if (centsStr.isNotEmpty()) {
                val cents = centsStr.padEnd(2, '0').take(2).toIntOrNull() ?: 0
                if (cents > 0) "$base and ${enIntToWords(cents)} ${if (cents == 1) "cent" else "cents"}" else base
            } else base
        }
        s = s.replace(Regex("(\\d{1,4})\\s*%")) { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            "${enIntToWords(n)} percent"
        }
        s = s.replace(Regex("\\b(\\d{1,6})\\b")) { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            enIntToWords(n)
        }
        return s.replace(Regex("\\s+")) { " " }.trim()
    }

    private fun enIntToWords(n: Int): String {
        if (n == 0) return "zero"
        if (n < 0) return "minus ${enIntToWords(-n)}"
        val units = arrayOf("", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
        val teens = arrayOf("ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
        val tens = arrayOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
        fun under1000(v: Int): String {
            if (v == 0) return ""
            val h = v / 100
            val rem = v % 100
            val hPart = if (h > 0) "${units[h]} hundred" else ""
            val rPart = when {
                rem == 0 -> ""
                rem < 10 -> units[rem]
                rem in 10..19 -> teens[rem - 10]
                else -> {
                    val d = rem / 10
                    val u = rem % 10
                    if (u == 0) tens[d] else "${tens[d]} ${units[u]}"
                }
            }
            return listOf(hPart, rPart).filter { it.isNotEmpty() }.joinToString(" ")
        }
        val th = n / 1000
        val rest = n % 1000
        return when {
            th == 0 -> under1000(rest)
            rest == 0 -> "${under1000(th)} thousand"
            else -> "${under1000(th)} thousand ${under1000(rest)}"
        }
    }

    private val EN_LEXICON: Map<String, String> = mapOf(
        // Function words & pronouns
        "the" to "ðə", "a" to "ə", "an" to "æn", "and" to "ænd", "or" to "ɔːɹ", "but" to "bʌt",
        "of" to "ʌv", "to" to "tuː", "in" to "ɪn", "on" to "ɑːn", "at" to "æt", "by" to "baɪ",
        "for" to "fɔːɹ", "with" to "wɪθ", "from" to "fɹʌm", "as" to "æz", "into" to "ˈɪntuː",
        "is" to "ɪz", "am" to "æm", "are" to "ɑːɹ", "was" to "wʌz", "were" to "wɜːɹ", "be" to "biː",
        "been" to "bɪn", "being" to "ˈbiːɪŋ", "have" to "hæv", "has" to "hæz", "had" to "hæd",
        "do" to "duː", "does" to "dʌz", "did" to "dɪd", "done" to "dʌn",
        "will" to "wɪl", "would" to "wʊd", "can" to "kæn", "could" to "kʊd",
        "shall" to "ʃæl", "should" to "ʃʊd", "may" to "meɪ", "might" to "maɪt", "must" to "mʌst",
        "i" to "aɪ", "you" to "juː", "your" to "jʊɹ", "he" to "hiː", "him" to "hɪm", "his" to "hɪz",
        "she" to "ʃiː", "her" to "hɜːɹ", "it" to "ɪt", "its" to "ɪts", "we" to "wiː", "us" to "ʌs",
        "our" to "aʊɚ", "they" to "ðeɪ", "them" to "ðɛm", "their" to "ðɛɹ",
        "my" to "maɪ", "me" to "miː", "mine" to "maɪn", "this" to "ðɪs", "that" to "ðæt",
        "these" to "ðiːz", "those" to "ðoʊz", "there" to "ðɛɹ", "here" to "hɪɹ",
        "what" to "wʌt", "which" to "wɪtʃ", "who" to "huː", "whom" to "huːm", "whose" to "huːz",
        "when" to "wɛn", "where" to "wɛɹ", "why" to "waɪ", "how" to "haʊ",
        "if" to "ɪf", "then" to "ðɛn", "than" to "ðæn", "so" to "soʊ", "no" to "noʊ", "not" to "nɑːt",
        "yes" to "jɛs", "all" to "ɔːl", "some" to "sʌm", "any" to "ˈɛni", "many" to "ˈmɛni",
        "much" to "mʌtʃ", "more" to "mɔːɹ", "most" to "moʊst", "other" to "ˈʌðɚ", "another" to "əˈnʌðɚ",
        "every" to "ˈɛvɹi", "each" to "iːtʃ", "very" to "ˈvɛɹi", "only" to "ˈoʊnli", "just" to "ʤʌst",
        "also" to "ˈɔːlsoʊ", "too" to "tuː", "now" to "naʊ", "still" to "stɪl", "even" to "ˈiːvən",
        "about" to "əˈbaʊt", "over" to "ˈoʊvɚ", "under" to "ˈʌndɚ", "above" to "əˈbʌv", "below" to "bɪˈloʊ",
        "after" to "ˈæftɚ", "before" to "bɪˈfɔːɹ", "between" to "bɪˈtwiːn", "through" to "θɹuː",
        "during" to "ˈdʊɹɪŋ", "without" to "wɪˈðaʊt", "within" to "wɪˈðɪn", "against" to "əˈɡɛnst",
        "because" to "bɪˈkɔːz", "while" to "waɪl", "though" to "ðoʊ", "although" to "ɔːlˈðoʊ",
        // Common book / narration / irregular words
        "hello" to "həˈloʊ", "world" to "ˈwɜːɹld", "book" to "ˈbʊk", "books" to "ˈbʊks",
        "read" to "ˈɹiːd", "reading" to "ˈɹiːdɪŋ", "chapter" to "ˈtʃæptɚ", "page" to "ˈpeɪʤ",
        "story" to "ˈstɔːɹi", "word" to "ˈwɜːɹd", "words" to "ˈwɜːɹdz", "voice" to "ˈvɔɪs",
        "text" to "ˈtɛkst", "audio" to "ˈɔːdioʊ", "sound" to "ˈsaʊnd", "language" to "ˈlæŋɡwɪʤ",
        "english" to "ˈɪŋɡlɪʃ", "one" to "ˈwʌn", "two" to "ˈtuː", "three" to "ˈθɹiː",
        "four" to "ˈfɔːɹ", "five" to "ˈfaɪv", "six" to "ˈsɪks", "seven" to "ˈsɛvən",
        "eight" to "ˈeɪt", "nine" to "ˈnaɪn", "ten" to "ˈtɛn", "hundred" to "ˈhʌndɹəd",
        "thousand" to "ˈθaʊzənd", "first" to "ˈfɜːɹst", "second" to "ˈsɛkənd", "third" to "ˈθɜːɹd",
        "time" to "ˈtaɪm", "day" to "ˈdeɪ", "night" to "ˈnaɪt", "year" to "ˈjɪɹ", "years" to "ˈjɪɹz",
        "life" to "ˈlaɪf", "love" to "ˈlʌv", "heart" to "ˈhɑːɹt", "mind" to "ˈmaɪnd",
        "head" to "ˈhɛd", "hand" to "ˈhænd", "eye" to "ˈaɪ", "eyes" to "ˈaɪz", "face" to "ˈfeɪs",
        "man" to "ˈmæn", "men" to "ˈmɛn", "woman" to "ˈwʊmən", "women" to "ˈwɪmɪn",
        "child" to "ˈtʃaɪld", "children" to "ˈtʃɪldɹən", "people" to "ˈpiːpəl", "person" to "ˈpɜːɹsən",
        "friend" to "ˈfɹɛnd", "family" to "ˈfæməli", "house" to "ˈhaʊs", "home" to "ˈhoʊm",
        "place" to "ˈpleɪs", "way" to "ˈweɪ", "thing" to "ˈθɪŋ", "things" to "ˈθɪŋz",
        "water" to "ˈwɔːtɚ", "light" to "ˈlaɪt", "work" to "ˈwɜːɹk", "worldwide" to "ˌwɜːɹldˈwaɪd",
        "good" to "ˈɡʊd", "great" to "ˈɡɹeɪt", "new" to "ˈnuː", "old" to "ˈoʊld", "little" to "ˈlɪtəl",
        "big" to "ˈbɪɡ", "small" to "ˈsmɔːl", "long" to "ˈlɔːŋ", "high" to "ˈhaɪ", "right" to "ˈɹaɪt",
        "left" to "ˈlɛft", "own" to "ˈoʊn", "same" to "ˈseɪm", "different" to "ˈdɪfɹənt",
        "important" to "ɪmˈpɔːɹtənt", "possible" to "ˈpɑːsəbəl", "never" to "ˈnɛvɚ", "always" to "ˈɔːlweɪz",
        "often" to "ˈɔːfən", "sometimes" to "ˈsʌmtaɪmz", "today" to "təˈdeɪ", "tomorrow" to "təˈmɑːɹoʊ",
        "yesterday" to "ˈjɛstɚdeɪ", "said" to "ˈsɛd", "says" to "ˈsɛz", "say" to "ˈseɪ",
        "know" to "ˈnoʊ", "knew" to "ˈnuː", "known" to "ˈnoʊn", "think" to "ˈθɪŋk", "thought" to "ˈθɔːt",
        "see" to "ˈsiː", "saw" to "ˈsɔː", "seen" to "ˈsiːn", "look" to "ˈlʊk", "feel" to "ˈfiːl",
        "felt" to "ˈfɛlt", "find" to "ˈfaɪnd", "found" to "ˈfaʊnd", "give" to "ˈɡɪv", "gave" to "ˈɡeɪv",
        "take" to "ˈteɪk", "took" to "ˈtʊk", "make" to "ˈmeɪk", "made" to "ˈmeɪd",
        "come" to "ˈkʌm", "came" to "ˈkeɪm", "go" to "ˈɡoʊ", "went" to "ˈwɛnt", "gone" to "ˈɡɔːn",
        "get" to "ˈɡɛt", "got" to "ˈɡɑːt", "want" to "ˈwɑːnt", "need" to "ˈniːd",
        "use" to "ˈjuːz", "used" to "ˈjuːzd", "tell" to "ˈtɛl", "told" to "ˈtoʊld",
        "ask" to "ˈæsk", "seem" to "ˈsiːm", "try" to "ˈtɹaɪ", "leave" to "ˈliːv", "call" to "ˈkɔːl",
        "live" to "ˈlɪv", "believe" to "bɪˈliːv", "understand" to "ˌʌndɚˈstænd",
        "enough" to "ɪˈnʌf", "almost" to "ˈɔːlmoʊst", "around" to "əˈɹaʊnd", "together" to "təˈɡɛðɚ",
        "please" to "ˈpliːz", "thank" to "ˈθæŋk", "thanks" to "ˈθæŋks", "welcome" to "ˈwɛlkəm",
        "percent" to "pɚˈsɛnt", "dollar" to "ˈdɑːlɚ", "dollars" to "ˈdɑːlɚz"
    )

    fun englishTokenToIpa(rawToken: String, isBritish: Boolean): String {
        val leadPunct = rawToken.takeWhile { !it.isLetterOrDigit() }
        val trailPunct = rawToken.takeLastWhile { !it.isLetterOrDigit() }
        val middle = rawToken.drop(leadPunct.length).dropLast(trailPunct.length)
        if (middle.isEmpty()) return rawToken
        val parts = middle.split('-').filter { it.isNotEmpty() }
        val converted = parts.joinToString(" ") { p ->
            val ipa = englishWordToIpa(p)
            if (isBritish) adaptEnglishToBritish(ipa) else ipa
        }
        return leadPunct + converted + trailPunct
    }

    private fun adaptEnglishToBritish(ipa: String): String {
        return ipa
            .replace("ɚ", "ə")
            .replace("ɔːɹ", "ɔː")
            .replace("ɑːɹ", "ɑː")
            .replace("ɜːɹ", "ɜː")
            .replace("ɪɹ", "ɪə")
            .replace("ɛɹ", "ɛə")
            .replace("oʊ", "əʊ")
    }

    private fun englishWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase().replace("'", "")
        if (w.isEmpty()) return ""
        EN_LEXICON[w]?.let { return it }

        // Inflection lookup for known stems
        if (w.endsWith("ing") && w.length > 5) {
            val stem = w.dropLast(3)
            (EN_LEXICON[stem] ?: EN_LEXICON[stem + "e"])?.let { return "${it}ɪŋ" }
        }
        if (w.endsWith("ly") && w.length > 4) {
            EN_LEXICON[w.dropLast(2)]?.let { return "${it}li" }
        }
        if (w.endsWith("s") && !w.endsWith("ss") && w.length > 3) {
            EN_LEXICON[w.dropLast(1)]?.let { base ->
                val tail = if (base.last() in "sʃzʒʧʤ") "ɪz" else if (base.last() in "ptkfθ") "s" else "z"
                return base + tail
            }
        }

        // Magic silent-e check for single-syllable / stem-final VCe words
        val hasSilentE = w.length >= 4 && w.endsWith("e") && !w.endsWith("ee") && !w.endsWith("le") &&
            w[w.length - 2] !in "aeiouy" && w[w.length - 3] in "aeiou" &&
            (w.length < 4 || w[w.length - 4] !in "aeiou")
        val limit = if (hasSilentE) w.length - 1 else w.length

        val sb = StringBuilder(w.length * 2)
        var i = 0
        var insertedStress = false
        while (i < limit) {
            val ch = w[i]
            val next = w.getOrNull(i + 1)
            val isLongSilentEVowel = hasSilentE && i == w.length - 3
            when {
                w.startsWith("tion", i) -> { sb.append("ʃən"); i += 4 }
                w.startsWith("sion", i) -> { sb.append("ʒən"); i += 4 }
                w.startsWith("ture", i) -> { sb.append("tʃɚ"); i += 4 }
                w.startsWith("ough", i) -> { sb.append("oʊ"); i += 4 }
                w.startsWith("igh", i) -> { sb.append("aɪ"); i += 3 }
                w.startsWith("tch", i) -> { sb.append("ʧ"); i += 3 }
                w.startsWith("dge", i) -> { sb.append("ʤ"); i += 3 }
                i == 0 && w.startsWith("kn", i) -> { sb.append('n'); i += 2 }
                i == 0 && w.startsWith("wr", i) -> { sb.append('ɹ'); i += 2 }
                i == 0 && w.startsWith("gn", i) -> { sb.append('n'); i += 2 }
                w.startsWith("qu", i) -> { sb.append("kw"); i += 2 }
                w.startsWith("wh", i) -> { sb.append('w'); i += 2 }
                w.startsWith("ph", i) -> { sb.append('f'); i += 2 }
                w.startsWith("th", i) -> {
                    sb.append(if (i == 0 && (w.startsWith("the") || w.startsWith("thi") || w.startsWith("tho"))) 'ð' else 'θ')
                    i += 2
                }
                w.startsWith("sh", i) -> { sb.append('ʃ'); i += 2 }
                w.startsWith("ch", i) -> { sb.append("ʧ"); i += 2 }
                w.startsWith("ck", i) -> { sb.append('k'); i += 2 }
                w.startsWith("ng", i) -> { sb.append('ŋ'); i += 2 }
                // R-controlled vowels
                i + 1 < limit && w.startsWith("ar", i) -> { sb.append("ɑːɹ"); i += 2 }
                i + 1 < limit && (w.startsWith("er", i) || w.startsWith("ir", i) || w.startsWith("ur", i)) -> {
                    sb.append(if (i + 2 >= limit) "ɚ" else "ɜːɹ"); i += 2
                }
                i + 1 < limit && w.startsWith("or", i) -> { sb.append("ɔːɹ"); i += 2 }
                // Vowel digraphs
                i + 1 < limit && (w.startsWith("ee", i) || w.startsWith("ea", i)) -> { sb.append("iː"); i += 2 }
                i + 1 < limit && w.startsWith("oo", i) -> {
                    sb.append(if (next == 'o' && w.getOrNull(i + 2) in listOf('k', 'd')) "ʊ" else "uː"); i += 2
                }
                i + 1 < limit && w.startsWith("oa", i) -> { sb.append("oʊ"); i += 2 }
                i + 1 < limit && (w.startsWith("ou", i) || w.startsWith("ow", i)) -> { sb.append("aʊ"); i += 2 }
                i + 1 < limit && (w.startsWith("ai", i) || w.startsWith("ay", i)) -> { sb.append("eɪ"); i += 2 }
                i + 1 < limit && (w.startsWith("au", i) || w.startsWith("aw", i)) -> { sb.append("ɔː"); i += 2 }
                i + 1 < limit && (w.startsWith("oi", i) || w.startsWith("oy", i)) -> { sb.append("ɔɪ"); i += 2 }
                i + 1 < limit && (w.startsWith("ei", i) || w.startsWith("ey", i)) -> { sb.append("eɪ"); i += 2 }
                i + 1 < limit && w.startsWith("ie", i) -> { sb.append("iː"); i += 2 }
                // Consonants
                ch == 'c' && next in listOf('e', 'i', 'y') -> { sb.append('s'); i++ }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 'g' && next in listOf('e', 'i', 'y') -> { sb.append('ʤ'); i++ }
                ch == 'g' -> { sb.append('ɡ'); i++ }
                ch == 'j' -> { sb.append('ʤ'); i++ }
                ch == 'q' -> { sb.append('k'); i++ }
                ch == 'r' -> { sb.append('ɹ'); i++ }
                ch == 'x' -> { sb.append("ks"); i++ }
                ch == 'y' && i == 0 -> { sb.append('j'); i++ }
                ch == 'y' -> { sb.append(if (i == limit - 1 && limit > 2) 'i' else "aɪ"); i++ }
                // Single vowels
                ch == 'a' -> { sb.append(if (isLongSilentEVowel) "eɪ" else "æ"); i++ }
                ch == 'e' -> { sb.append(if (isLongSilentEVowel) "iː" else "ɛ"); i++ }
                ch == 'i' -> { sb.append(if (isLongSilentEVowel) "aɪ" else "ɪ"); i++ }
                ch == 'o' -> { sb.append(if (isLongSilentEVowel) "oʊ" else "ɑː"); i++ }
                ch == 'u' -> { sb.append(if (isLongSilentEVowel) "uː" else "ʌ"); i++ }
                else -> { sb.append(ch); i++ }
            }
            if (!insertedStress && sb.any { it in "æɛɪɑʌɔʊeoaɪiːuːɜɚ" }) {
                insertedStress = true
            }
        }
        val rawIpa = sb.toString()
        return if (w.length > 2 && !rawIpa.startsWith('ˈ')) "ˈ$rawIpa" else rawIpa
    }

    // ==================== SPANISH (es-ES / es-MX / es-AR) ====================

    fun spanishTokenToIpa(rawToken: String, isCastilian: Boolean): String {
        val leadPunct = rawToken.takeWhile { !it.isLetterOrDigit() }
        val trailPunct = rawToken.takeLastWhile { !it.isLetterOrDigit() }
        val middle = rawToken.drop(leadPunct.length).dropLast(trailPunct.length)
        if (middle.isEmpty()) return rawToken
        return leadPunct + spanishWordToIpa(middle, isCastilian) + trailPunct
    }

    private fun spanishWordToIpa(rawWord: String, isCastilian: Boolean): String {
        val w = rawWord.lowercase()
        if (w.isEmpty()) return ""
        val stressIdx = findSpanishStressedVowelIndex(w)
        val sb = StringBuilder(w.length * 2)
        var i = 0
        var stressInserted = false
        while (i < w.length) {
            val ch = w[i]
            val prev = w.getOrNull(i - 1)
            val next = w.getOrNull(i + 1)
            val next2 = w.getOrNull(i + 2)
            val isStressed = (i == stressIdx)
            fun markStress() {
                if (!stressInserted && isStressed) {
                    sb.append('\u0001')
                    stressInserted = true
                }
            }
            when {
                w.startsWith("ch", i) -> { sb.append("tʃ"); i += 2 }
                w.startsWith("ll", i) -> { sb.append('ʝ'); i += 2 }
                w.startsWith("rr", i) -> { sb.append('r'); i += 2 }
                w.startsWith("qu", i) && next2 in listOf('e', 'i', 'é', 'í') -> { sb.append('k'); i += 2 }
                w.startsWith("gü", i) && next2 in listOf('e', 'i', 'é', 'í') -> { sb.append("ɡw"); i += 2 }
                w.startsWith("gu", i) && next2 in listOf('e', 'i', 'é', 'í') -> { sb.append('ɡ'); i += 2 }
                ch == 'ñ' -> { sb.append('ɲ'); i++ }
                ch == 'j' -> { sb.append('x'); i++ }
                ch == 'g' && next in listOf('e', 'i', 'é', 'í') -> { sb.append('x'); i++ }
                ch == 'g' -> { sb.append('ɡ'); i++ }
                ch == 'c' && next in listOf('e', 'i', 'é', 'í') -> {
                    sb.append(if (isCastilian) 'θ' else 's'); i++
                }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 'z' -> { sb.append(if (isCastilian) 'θ' else 's'); i++ }
                ch == 'h' -> i++
                ch == 'v' -> { sb.append('b'); i++ }
                ch == 'x' -> { sb.append(if (w.startsWith("méxic")) 'x' else "ks"); i++ }
                ch == 'y' && (next == null || !next.isEsVowel()) -> { markStress(); sb.append('i'); i++ }
                ch == 'y' -> { sb.append('ʝ'); i++ }
                ch == 'r' -> {
                    val strong = i == 0 || prev in listOf('n', 'l', 's')
                    sb.append(if (strong) 'r' else 'ɾ')
                    i++
                }
                ch == 'á' -> { markStress(); sb.append('a'); i++ }
                ch == 'é' -> { markStress(); sb.append('e'); i++ }
                ch == 'í' -> { markStress(); sb.append('i'); i++ }
                ch == 'ó' -> { markStress(); sb.append('o'); i++ }
                ch == 'ú' || ch == 'ü' -> { markStress(); sb.append('u'); i++ }
                ch in "aeiou" -> { markStress(); sb.append(ch); i++ }
                else -> { sb.append(ch); i++ }
            }
        }
        placeSimpleOnsetStress(sb, vowels = "aeiou")
        return sb.toString()
    }

    private fun findSpanishStressedVowelIndex(w: String): Int {
        for (i in w.indices) {
            if (w[i] in "áéíóú") return i
        }
        val nuclei = ArrayList<Int>(6)
        for (i in w.indices) {
            val ch = w[i]
            val prev = w.getOrNull(i - 1)
            val next = w.getOrNull(i + 1)
            val silentU = ch == 'u' && (prev == 'q' || prev == 'g') && next in listOf('e', 'i', 'é', 'í')
            if (ch.isEsVowel() && !silentU) {
                val isDiphthongGlide = (ch == 'i' || ch == 'u') && (prev.isEsVowel() || next.isEsVowel())
                if (!isDiphthongGlide || nuclei.isEmpty()) {
                    nuclei.add(i)
                }
            }
        }
        if (nuclei.size <= 1) {
            return if (w in setOf("el", "la", "los", "las", "un", "una", "de", "del", "en", "y", "o", "a", "que", "se", "me", "te", "le", "su", "mi", "tu", "con", "por", "sin")) -1
            else nuclei.firstOrNull() ?: -1
        }
        val last = w.last()
        val isOxytone = last !in "aeiouns"
        return if (isOxytone) nuclei.last() else nuclei[nuclei.size - 2]
    }

    private fun Char?.isEsVowel(): Boolean = this != null && this in "aeiouáéíóúü"

    // ==================== FRENCH (fr-FR) ====================

    private val FR_LEXICON: Map<String, String> = mapOf(
        "le" to "lə", "la" to "la", "les" to "le", "un" to "œ̃", "une" to "yn", "des" to "de",
        "du" to "dy", "de" to "də", "et" to "e", "est" to "ɛ", "sont" to "sɔ̃", "en" to "ɑ̃",
        "dans" to "dɑ̃", "pour" to "puʁ", "pas" to "pa", "plus" to "ply", "que" to "kə", "qui" to "ki",
        "avec" to "avɛk", "sans" to "sɑ̃", "sur" to "syʁ", "sous" to "su", "tout" to "tu", "tous" to "tus",
        "mais" to "mɛ", "ou" to "u", "où" to "u", "je" to "ʒə", "tu" to "ty", "il" to "il", "elle" to "ɛl",
        "nous" to "nu", "vous" to "vu", "ils" to "il", "elles" to "ɛl", "ce" to "sə", "cette" to "sɛt",
        "ces" to "se", "mon" to "mɔ̃", "ton" to "tɔ̃", "son" to "sɔ̃", "ma" to "ma", "mes" to "me",
        "bonjour" to "bɔ̃ˈʒuʁ", "merci" to "mɛʁˈsi", "oui" to "wi", "non" to "nɔ̃", "bien" to "bjɛ̃",
        "très" to "tʁɛ", "être" to "ˈɛtʁ", "avoir" to "aˈvwaʁ", "faire" to "ˈfɛʁ", "dire" to "ˈdiʁ",
        "monde" to "ˈmɔ̃d", "livre" to "ˈlivʁ", "voix" to "ˈvwa", "cœur" to "ˈkœʁ", "temps" to "ˈtɑ̃",
        "homme" to "ˈɔm", "femme" to "ˈfam", "histoire" to "isˈtwaʁ", "français" to "fʁɑ̃ˈsɛ"
    )

    fun frenchTokenToIpa(rawToken: String): String {
        val leadPunct = rawToken.takeWhile { !it.isLetterOrDigit() }
        val trailPunct = rawToken.takeLastWhile { !it.isLetterOrDigit() }
        val middle = rawToken.drop(leadPunct.length).dropLast(trailPunct.length)
        if (middle.isEmpty()) return rawToken
        return leadPunct + frenchWordToIpa(middle) + trailPunct
    }

    private fun frenchWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        FR_LEXICON[w]?.let { return it }
        val sb = StringBuilder(w.length * 2)
        var i = 0
        while (i < w.length) {
            val ch = w[i]
            val next = w.getOrNull(i + 1)
            val next2 = w.getOrNull(i + 2)
            val isEnd = (i == w.lastIndex)
            when {
                w.startsWith("eau", i) -> { sb.append('o'); i += 3 }
                w.startsWith("oin", i) && (next2 == null || i + 3 >= w.length || w[i + 3] !in "aeiouyàâéèêëîïôùûü") -> {
                    sb.append("wɛ̃"); i += 3
                }
                (w.startsWith("ain", i) || w.startsWith("ein", i)) &&
                    (i + 3 >= w.length || w[i + 3] !in "aeiouyàâéèêëîïôùûü") -> {
                    sb.append("ɛ̃"); i += 3
                }
                w.startsWith("ent", i) && i == w.length - 3 && w.length >= 6 -> {
                    // Silent 3rd-person plural verb ending fallback skipped at end
                    i += 3
                }
                w.startsWith("ch", i) -> { sb.append('ʃ'); i += 2 }
                w.startsWith("gn", i) -> { sb.append('ɲ'); i += 2 }
                w.startsWith("ph", i) -> { sb.append('f'); i += 2 }
                w.startsWith("qu", i) -> { sb.append('k'); i += 2 }
                w.startsWith("gu", i) && next2 in listOf('e', 'i', 'é', 'è', 'ê') -> { sb.append('ɡ'); i += 2 }
                w.startsWith("ou", i) -> { sb.append('u'); i += 2 }
                w.startsWith("oi", i) -> { sb.append("wa"); i += 2 }
                w.startsWith("au", i) -> { sb.append('o'); i += 2 }
                w.startsWith("eu", i) || w.startsWith("œu", i) -> { sb.append('ø'); i += 2 }
                w.startsWith("ai", i) || w.startsWith("ei", i) -> { sb.append('ɛ'); i += 2 }
                (ch == 'a' || ch == 'e') && (next == 'n' || next == 'm') &&
                    next2 != next && (next2 == null || next2 !in "aeiouyàâéèêëîïôùûü") -> {
                    sb.append("ɑ̃"); i += 2
                }
                ch == 'o' && (next == 'n' || next == 'm') &&
                    next2 != next && (next2 == null || next2 !in "aeiouyàâéèêëîïôùûü") -> {
                    sb.append("ɔ̃"); i += 2
                }
                (ch == 'i' || ch == 'y') && (next == 'n' || next == 'm') &&
                    next2 != next && (next2 == null || next2 !in "aeiouyàâéèêëîïôùûü") -> {
                    sb.append("ɛ̃"); i += 2
                }
                ch == 'u' && (next == 'n' || next == 'm') &&
                    next2 != next && (next2 == null || next2 !in "aeiouyàâéèêëîïôùûü") -> {
                    sb.append("œ̃"); i += 2
                }
                ch == 'e' && (next == 'r' || next == 'z') && i + 2 == w.length && w.length >= 4 -> {
                    sb.append('e'); i += 2
                }
                isEnd && ch in listOf('e', 's', 't', 'd', 'p', 'x', 'z') && w.length > 2 -> {
                    i++
                }
                ch == 'h' -> i++
                ch == 'ç' -> { sb.append('s'); i++ }
                ch == 'c' && next in listOf('e', 'i', 'y', 'é', 'è', 'ê') -> { sb.append('s'); i++ }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 'g' && next in listOf('e', 'i', 'y', 'é', 'è', 'ê') -> { sb.append('ʒ'); i++ }
                ch == 'g' -> { sb.append('ɡ'); i++ }
                ch == 'j' -> { sb.append('ʒ'); i++ }
                ch == 'r' -> { sb.append('ʁ'); i++ }
                ch == 's' && i > 0 && next != null && w[i - 1] in "aeiouyàâéèêëîïôùûü" && next in "aeiouyàâéèêëîïôùûü" -> {
                    sb.append('z'); i++
                }
                ch == 'é' -> { sb.append('e'); i++ }
                ch == 'è' || ch == 'ê' || ch == 'ë' -> { sb.append('ɛ'); i++ }
                ch == 'à' || ch == 'â' -> { sb.append('a'); i++ }
                ch == 'ô' -> { sb.append('o'); i++ }
                ch == 'u' || ch == 'ù' || ch == 'û' -> { sb.append('y'); i++ }
                ch == 'î' || ch == 'ï' -> { sb.append('i'); i++ }
                ch == 'e' -> { sb.append('ə'); i++ }
                else -> { sb.append(ch); i++ }
            }
        }
        return sb.toString()
    }

    // ==================== ITALIAN (it-IT) ====================

    fun italianTokenToIpa(rawToken: String): String {
        val leadPunct = rawToken.takeWhile { !it.isLetterOrDigit() }
        val trailPunct = rawToken.takeLastWhile { !it.isLetterOrDigit() }
        val middle = rawToken.drop(leadPunct.length).dropLast(trailPunct.length)
        if (middle.isEmpty()) return rawToken
        return leadPunct + italianWordToIpa(middle) + trailPunct
    }

    private fun italianWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        val sb = StringBuilder(w.length * 2)
        var i = 0
        while (i < w.length) {
            val ch = w[i]
            val next = w.getOrNull(i + 1)
            val next2 = w.getOrNull(i + 2)
            when {
                w.startsWith("gli", i) -> { sb.append("ʎi"); i += 3 }
                w.startsWith("gn", i) -> { sb.append('ɲ'); i += 2 }
                w.startsWith("sc", i) && next2 in listOf('e', 'i', 'è', 'é', 'ì') -> { sb.append('ʃ'); i += 2 }
                w.startsWith("ch", i) -> { sb.append('k'); i += 2 }
                w.startsWith("gh", i) -> { sb.append('ɡ'); i += 2 }
                w.startsWith("qu", i) -> { sb.append("kw"); i += 2 }
                w.startsWith("rr", i) -> { sb.append('r'); i += 2 }
                ch == 'c' && next in listOf('e', 'i', 'è', 'é', 'ì') -> { sb.append("ʧ"); i++ }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 'g' && next in listOf('e', 'i', 'è', 'é', 'ì') -> { sb.append("ʤ"); i++ }
                ch == 'g' -> { sb.append('ɡ'); i++ }
                ch == 'h' -> i++
                ch == 'r' -> { sb.append('ɾ'); i++ }
                ch == 'z' -> { sb.append("ts"); i++ }
                ch == 'è' -> { sb.append("\u0001ɛ"); i++ }
                ch == 'é' -> { sb.append("\u0001e"); i++ }
                ch == 'ò' -> { sb.append("\u0001ɔ"); i++ }
                ch == 'ó' -> { sb.append("\u0001o"); i++ }
                ch == 'à' -> { sb.append("\u0001a"); i++ }
                ch == 'ì' -> { sb.append("\u0001i"); i++ }
                ch == 'ù' -> { sb.append("\u0001u"); i++ }
                else -> { sb.append(ch); i++ }
            }
        }
        if (!sb.contains('\u0001')) {
            // Penultimate vowel stress fallback
            val vowelIndices = sb.indices.filter { sb[it] in "aeɛioɔu" }
            if (vowelIndices.size >= 2) {
                sb.insert(vowelIndices[vowelIndices.size - 2], '\u0001')
            } else if (vowelIndices.size == 1 && w.length > 2) {
                sb.insert(vowelIndices[0], '\u0001')
            }
        }
        placeSimpleOnsetStress(sb, vowels = "aeɛioɔu")
        return sb.toString()
    }

    // ==================== GERMAN (de-DE) ====================

    fun germanTokenToIpa(rawToken: String): String {
        val leadPunct = rawToken.takeWhile { !it.isLetterOrDigit() }
        val trailPunct = rawToken.takeLastWhile { !it.isLetterOrDigit() }
        val middle = rawToken.drop(leadPunct.length).dropLast(trailPunct.length)
        if (middle.isEmpty()) return rawToken
        return leadPunct + germanWordToIpa(middle) + trailPunct
    }

    private fun germanWordToIpa(rawWord: String): String {
        val w = rawWord.lowercase()
        val sb = StringBuilder(w.length * 2)
        var i = 0
        var stressPlaced = false
        while (i < w.length) {
            val ch = w[i]
            val prev = w.getOrNull(i - 1)
            val next = w.getOrNull(i + 1)
            when {
                // Longest multi-graphemes first: tsch before sch before ch!
                w.startsWith("tsch", i) -> { sb.append("ʧ"); i += 4 }
                w.startsWith("sch", i) -> { sb.append('ʃ'); i += 3 }
                w.startsWith("chs", i) -> { sb.append("ks"); i += 3 }
                w.startsWith("ch", i) -> {
                    val front = prev in listOf('e', 'i', 'ä', 'ö', 'ü', 'y')
                    sb.append(if (front) 'ç' else 'x')
                    i += 2
                }
                i == 0 && (w.startsWith("sp", i) || w.startsWith("st", i)) -> {
                    sb.append('ʃ').append(w[i + 1]); i += 2
                }
                w.startsWith("qu", i) -> { sb.append("kv"); i += 2 }
                w.startsWith("ph", i) -> { sb.append('f'); i += 2 }
                w.startsWith("ck", i) -> { sb.append('k'); i += 2 }
                w.startsWith("tz", i) -> { sb.append("ts"); i += 2 }
                w.startsWith("ss", i) -> { sb.append('s'); i += 2 }
                w.startsWith("ig", i) && i + 2 == w.length && w.length >= 4 -> {
                    sb.append("ɪç"); i += 2
                }
                w.startsWith("er", i) && i + 2 == w.length && w.length >= 4 -> {
                    sb.append('ɐ'); i += 2
                }
                w.startsWith("ei", i) || w.startsWith("ai", i) -> { sb.append("aɪ"); i += 2 }
                w.startsWith("ie", i) -> { sb.append("iː"); i += 2 }
                w.startsWith("eu", i) || w.startsWith("äu", i) -> { sb.append("ɔʏ"); i += 2 }
                w.startsWith("au", i) -> { sb.append("aʊ"); i += 2 }
                ch == 'ä' -> { sb.append('ɛ'); i++ }
                ch == 'ö' -> { sb.append('ø'); i++ }
                ch == 'ü' -> { sb.append('y'); i++ }
                ch == 'ß' -> { sb.append('s'); i++ }
                ch == 'w' -> { sb.append('v'); i++ }
                ch == 'v' -> { sb.append('f'); i++ }
                ch == 'z' -> { sb.append("ts"); i++ }
                ch == 'c' && next in listOf('e', 'i', 'ä', 'ö') -> { sb.append("ts"); i++ }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 's' && (next != null && next in "aeiouäöüy") -> { sb.append('z'); i++ }
                ch == 'r' -> { sb.append('ʁ'); i++ }
                ch == 'h' && prev != null && prev in "aeiouäöüy" -> i++ // lengthening silent h
                else -> { sb.append(ch); i++ }
            }
            if (!stressPlaced && sb.isNotEmpty() && sb[sb.length - 1] in "aeiouɛøyaɪɔʏʊ") {
                stressPlaced = true
            }
        }
        val out = sb.toString()
        return if (w.length > 2 && !out.startsWith('ˈ')) "ˈ$out" else out
    }

    // ==================== JAPANESE (ja-JP Hiragana + Katakana) ====================

    private val JA_DIGRAPHS: Map<String, String> = mapOf(
        "きゃ" to "kja", "きゅ" to "kjɯ", "きょ" to "kjo", "キャ" to "kja", "キュ" to "kjɯ", "キョ" to "kjo",
        "しゃ" to "ɕa", "しゅ" to "ɕɯ", "しょ" to "ɕo", "シャ" to "ɕa", "シュ" to "ɕɯ", "ショ" to "ɕo",
        "ちゃ" to "tɕa", "ちゅ" to "tɕɯ", "ちょ" to "tɕo", "チャ" to "tɕa", "チュ" to "tɕɯ", "チョ" to "tɕo",
        "にゃ" to "ɲa", "にゅ" to "ɲɯ", "にょ" to "ɲo", "ニャ" to "ɲa", "ニュ" to "ɲɯ", "ニョ" to "ɲo",
        "ひゃ" to "ça", "ひゅ" to "çɯ", "ひょ" to "ço", "ヒャ" to "ça", "ヒュ" to "çɯ", "ヒョ" to "ço",
        "みゃ" to "mja", "みゅ" to "mjɯ", "みょ" to "mjo", "ミャ" to "mja", "ミュ" to "mjɯ", "ミョ" to "mjo",
        "りゃ" to "ɾja", "りゅ" to "ɾjɯ", "りょ" to "ɾjo", "リャ" to "ɾja", "リュ" to "ɾjɯ", "リョ" to "ɾjo",
        "ぎゃ" to "ɡja", "ぎゅ" to "ɡjɯ", "ぎょ" to "ɡjo", "ギャ" to "ɡja", "ギュ" to "ɡjɯ", "ギョ" to "ɡjo",
        "じゃ" to "dʑa", "じゅ" to "dʑɯ", "じょ" to "dʑo", "ジャ" to "dʑa", "ジュ" to "dʑɯ", "ジョ" to "dʑo",
        "びゃ" to "bja", "びゅ" to "bjɯ", "びょ" to "bjo", "ビャ" to "bja", "ビュ" to "bjɯ", "ビョ" to "bjo",
        "ぴゃ" to "pja", "ぴゅ" to "pjɯ", "ぴょ" to "pjo", "ピャ" to "pja", "ピュ" to "pjɯ", "ピョ" to "pjo"
    )

    private val JA_KANA: Map<Char, String> = mapOf(
        'あ' to "a", 'ア' to "a", 'い' to "i", 'イ' to "i", 'う' to "ɯ", 'ウ' to "ɯ", 'え' to "e", 'エ' to "e", 'お' to "o", 'オ' to "o",
        'か' to "ka", 'カ' to "ka", 'き' to "ki", 'キ' to "ki", 'く' to "kɯ", 'ク' to "kɯ", 'け' to "ke", 'ケ' to "ke", 'こ' to "ko", 'コ' to "ko",
        'が' to "ɡa", 'ガ' to "ɡa", 'ぎ' to "ɡi", 'ギ' to "ɡi", 'ぐ' to "ɡɯ", 'グ' to "ɡɯ", 'げ' to "ɡe", 'ゲ' to "ɡe", 'ご' to "ɡo", 'ゴ' to "ɡo",
        'さ' to "sa", 'サ' to "sa", 'し' to "ɕi", 'シ' to "ɕi", 'す' to "sɯ", 'ス' to "sɯ", 'せ' to "se", 'セ' to "se", 'そ' to "so", 'ソ' to "so",
        'ざ' to "dza", 'ザ' to "dza", 'じ' to "dʑi", 'ジ' to "dʑi", 'ず' to "dzɯ", 'ズ' to "dzɯ", 'ぜ' to "dze", 'ゼ' to "dze", 'ぞ' to "dzo", 'ゾ' to "dzo",
        'た' to "ta", 'タ' to "ta", 'ち' to "tɕi", 'チ' to "tɕi", 'つ' to "tsɯ", 'ツ' to "tsɯ", 'て' to "te", 'テ' to "te", 'と' to "to", 'ト' to "to",
        'だ' to "da", 'ダ' to "da", 'ぢ' to "dʑi", 'ヂ' to "dʑi", 'づ' to "dzɯ", 'ヅ' to "dzɯ", 'で' to "de", 'デ' to "de", 'ど' to "do", 'ド' to "do",
        'な' to "na", 'ナ' to "na", 'に' to "ni", 'ニ' to "ni", 'ぬ' to "nɯ", 'ヌ' to "nɯ", 'ね' to "ne", 'ネ' to "ne", 'の' to "no", 'ノ' to "no",
        'は' to "ha", 'ハ' to "ha", 'ひ' to "çi", 'ヒ' to "çi", 'ふ' to "ɸɯ", 'フ' to "ɸɯ", 'へ' to "he", 'ヘ' to "he", 'ほ' to "ho", 'ホ' to "ho",
        'ば' to "ba", 'バ' to "ba", 'び' to "bi", 'ビ' to "bi", 'ぶ' to "bɯ", 'ブ' to "bɯ", 'べ' to "be", 'ベ' to "be", 'ぼ' to "bo", 'ボ' to "bo",
        'ぱ' to "pa", 'パ' to "pa", 'ぴ' to "pi", 'ピ' to "pi", 'ぷ' to "pɯ", 'プ' to "pɯ", 'ぺ' to "pe", 'ペ' to "pe", 'ぽ' to "po", 'ポ' to "po",
        'ま' to "ma", 'マ' to "ma", 'み' to "mi", 'ミ' to "mi", 'む' to "mɯ", 'ム' to "mɯ", 'め' to "me", 'メ' to "me", 'も' to "mo", 'モ' to "mo",
        'や' to "ja", 'ヤ' to "ja", 'ゆ' to "jɯ", 'ユ' to "jɯ", 'よ' to "jo", 'ヨ' to "jo",
        'ら' to "ɾa", 'ラ' to "ɾa", 'り' to "ɾi", 'リ' to "ɾi", 'る' to "ɾɯ", 'ル' to "ɾɯ", 'れ' to "ɾe", 'レ' to "ɾe", 'ろ' to "ɾo", 'ロ' to "ɾo",
        'わ' to "wa", 'ワ' to "wa", 'を' to "o", 'ヲ' to "o", 'ん' to "ɴ", 'ン' to "ɴ",
        'ー' to "ː", '。' to ".", '、' to ",", '！' to "!", '？' to "?"
    )

    fun japaneseKanaToIpa(rawWord: String): String {
        val sb = StringBuilder(rawWord.length * 2)
        var i = 0
        while (i < rawWord.length) {
            val ch = rawWord[i]
            if (ch == 'っ' || ch == 'ッ') {
                sb.append('ʔ')
                i++
                continue
            }
            if (i + 1 < rawWord.length) {
                val pair = rawWord.substring(i, i + 2)
                val di = JA_DIGRAPHS[pair]
                if (di != null) {
                    sb.append(di)
                    i += 2
                    continue
                }
            }
            sb.append(JA_KANA[ch] ?: ch.toString())
            i++
        }
        return sb.toString()
    }

    private fun placeSimpleOnsetStress(sb: StringBuilder, vowels: String) {
        val markerIdx = sb.indexOf('\u0001')
        if (markerIdx < 0) return
        sb.deleteCharAt(markerIdx)
        var onset = markerIdx
        if (onset > 0 && sb[onset - 1] !in vowels && sb[onset - 1] != 'ˈ') {
            onset--
            if (onset > 0 && sb[onset] in "ɾrlw" && sb[onset - 1] in "pbtdkɡfv") {
                onset--
            }
        }
        sb.insert(onset, 'ˈ')
    }
}
