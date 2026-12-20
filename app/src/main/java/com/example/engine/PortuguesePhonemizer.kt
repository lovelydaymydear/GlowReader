package com.example.engine

/**
 * Grapheme-to-IPA phonemizer and text normalizer tuned for `espeak-ng -v pt-br` (Kokoro-82M / Piper)
 * and `espeak-ng -v pt` (Parler/Piper PT-PT), placing primary stress `'ˈ'` at the true syllable onset.
 */
internal object PortuguesePhonemizer {

    fun normalizePortugueseTextForTts(raw: String): String = normalizePortugueseTextMapped(raw).text

    fun normalizePortugueseTextMapped(raw: String): MappedText {
        var s = MappedText.identity(raw)
            .replace(Regex("(^|\\n)\\s*[—–-]\\s+")) { m -> m.groupValues[1] }
            .replace(Regex("\\s+[—–]\\s+")) { ", " }
            .replaceChar('—', ',')
            .replaceChar('–', ',')
            .replaceChar('•', ',')
            .replaceChar('▪', ',')
            .replaceChar('◦', ',')
            .replaceChar('“', '"')
            .replaceChar('”', '"')
            .replaceChar('’', '\'')
            .replaceChar('‘', '\'')
            .replaceLiteral("...", "…")
            .replaceChar('(', ',')
            .replaceChar(')', ',')
            .replace(Regex(",\\s*,+")) { "," }
            .replace(Regex(",(?=\\p{L})")) { ", " }

        // Hours / times: "14h30", "8h", "14h05", "14:30"
        s = s.replace(Regex("\\b(\\d{1,2})h(\\d{2})\\b", RegexOption.IGNORE_CASE)) { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            val min = m.groupValues[2].toIntOrNull() ?: return@replace m.value
            if (h !in 0..23 || min !in 0..59) return@replace m.value
            formatPortugueseTime(h, min)
        }
        s = s.replace(Regex("\\b(\\d{1,2})h\\b", RegexOption.IGNORE_CASE)) { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            if (h !in 0..23) return@replace m.value
            formatPortugueseTime(h, 0)
        }
        s = s.replace(Regex("\\b(\\d{1,2}):(\\d{2})\\b")) { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            val min = m.groupValues[2].toIntOrNull() ?: return@replace m.value
            if (h !in 0..23 || min !in 0..59) return@replace m.value
            formatPortugueseTime(h, min)
        }

        // Common Portuguese titles & document abbreviations
        s = s.replace(Regex("\\bV\\.\\s*Exa\\.", RegexOption.IGNORE_CASE)) { "Vossa Excelência" }
            .replace(Regex("\\bV\\.\\s*Sa\\.", RegexOption.IGNORE_CASE)) { "Vossa Senhoria" }
            .replace(Regex("\\bSrtas?\\.")) { "senhorita" }
            .replace(Regex("\\bDras?\\.")) { "doutora" }
            .replace(Regex("\\bDrs?\\.")) { "doutor" }
            .replace(Regex("\\bSras?\\.")) { "senhora" }
            .replace(Regex("\\bSrs?\\.")) { "senhor" }
            .replace(Regex("\\bProfas?\\.")) { "professora" }
            .replace(Regex("\\bProfs?\\.")) { "professor" }
            .replace(Regex("\\bEng\\.")) { "engenheiro" }
            .replace(Regex("\\bArq\\.")) { "arquiteto" }
            .replace(Regex("\\bAdv\\.")) { "advogado" }
            .replace(Regex("\\bCaps?\\.", RegexOption.IGNORE_CASE)) { "capítulo" }
            .replace(Regex("\\bPágs?\\.", RegexOption.IGNORE_CASE)) { "página" }
            .replace(Regex("\\bVols?\\.", RegexOption.IGNORE_CASE)) { "volume" }
            .replace(Regex("\\bEd\\.", RegexOption.IGNORE_CASE)) { "edição" }
            .replace(Regex("\\bFigs?\\.", RegexOption.IGNORE_CASE)) { "figura" }
            .replace(Regex("\\bTabs?\\.", RegexOption.IGNORE_CASE)) { "tabela" }
            .replace(Regex("\\bObs\\.", RegexOption.IGNORE_CASE)) { "observação" }
            .replace(Regex("\\bArt\\.", RegexOption.IGNORE_CASE)) { "artigo" }
            .replace(Regex("\\bPar\\.", RegexOption.IGNORE_CASE)) { "parágrafo" }
            .replace(Regex("\\bTel\\.", RegexOption.IGNORE_CASE)) { "telefone" }
            .replace(Regex("\\bAv\\.")) { "avenida" }
            .replace(Regex("\\b[Nn]\\.?[º°]\\s*")) { "número " }
            .replace(Regex("\\betc\\.", RegexOption.IGNORE_CASE)) { "etcétera" }

        // Slashes between short words ("e/ou", "sim/não") — replace ONLY the slash so each word keeps its own offset
        s = s.replace(Regex("(?<=\\be)/(?=ou\\b)", RegexOption.IGNORE_CASE)) { " " }
            .replace(Regex("(?<=[\\p{L}]{2})/(?=[\\p{L}]{2})")) { " ou " }

        // Common acronyms / siglas in Portuguese prose
        s = expandPortugueseAcronymsMapped(s)

        // Currency R$ 1.250,90 or R$ 19,90
        s = s.replace(Regex("R\\$\\s*(\\d{1,3}(?:\\.\\d{3})+|\\d{1,9})(?:,(\\d{1,2}))?")) { m ->
            val rawInt = m.groupValues[1].replace(".", "")
            val reais = rawInt.toLongOrNull() ?: 0L
            val centsStr = m.groupValues.getOrNull(2).orEmpty()
            val reaisWord = when {
                reais == 1L -> "real"
                reais >= 1_000_000L && reais % 1_000_000L == 0L -> "de reais"
                else -> "reais"
            }
            val base = "${ptLongToWords(reais)} $reaisWord"
            if (centsStr.isNotEmpty()) {
                val cents = centsStr.padEnd(2, '0').take(2).toLongOrNull() ?: 0L
                if (cents > 0L) {
                    val centsWord = if (cents == 1L) "centavo" else "centavos"
                    "$base e ${ptLongToWords(cents)} $centsWord"
                } else base
            } else base
        }

        // Ordinals: 1º, 2ª, 23º, 100º
        s = s.replace(Regex("\\b(\\d{1,3})([ºª°])")) { m ->
            val num = m.groupValues[1].toIntOrNull()
            val fem = m.groupValues[2] == "ª"
            if (num != null && num in 1..999) ptOrdinalToWords(num, fem) else m.value
        }

        // Percentages: 45%, 12,5%
        s = s.replace(Regex("(\\d{1,4})(?:,(\\d{1,2}))?\\s*%")) { m ->
            val n = m.groupValues[1].toLongOrNull() ?: return@replace m.value
            val dec = m.groupValues.getOrNull(2).orEmpty()
            if (dec.isEmpty()) {
                "${ptLongToWords(n)} por cento"
            } else {
                val decWords = dec.map { ch -> ptLongToWords(ch.digitToInt().toLong()) }.joinToString(" ")
                "${ptLongToWords(n)} vírgula $decWords por cento"
            }
        }

        // Measurement units right after numbers — replace only the unit so the number keeps its own highlight offset
        s = s.replace(Regex("(?<=\\d\\s{0,3})\\b(km|kg|mg|cm|mm|ml|min|seg)\\b", RegexOption.IGNORE_CASE)) { m ->
            when (m.value.lowercase()) {
                "km" -> "quilômetros"
                "kg" -> "quilogramas"
                "mg" -> "miligramas"
                "cm" -> "centímetros"
                "mm" -> "milímetros"
                "ml" -> "mililitros"
                "min" -> "minutos"
                "seg" -> "segundos"
                else -> m.value
            }
        }

        // Numbers with thousands separators (e.g. 1.000, 1.250.000, 2.340,50) or plain integers/decimals
        s = s.replace(Regex("\\b(\\d{1,3}(?:\\.\\d{3})+|\\d{1,9})(?:,(\\d{1,3}))?\\b")) { m ->
            val rawInt = m.groupValues[1].replace(".", "")
            val intPart = rawInt.toLongOrNull() ?: return@replace m.value
            val decPart = m.groupValues.getOrNull(2).orEmpty()
            if (decPart.isEmpty()) {
                ptLongToWords(intPart)
            } else {
                val decWords = decPart.map { ch -> ptLongToWords(ch.digitToInt().toLong()) }.joinToString(" ")
                "${ptLongToWords(intPart)} vírgula $decWords"
            }
        }

        return s.replace(Regex("\\s+")) { " " }
            .replace(Regex("\\s+([,;:.!?…])")) { m -> m.groupValues[1] }
            .replace(Regex(",\\s*,+")) { "," }
            .trim()
    }

    private fun formatPortugueseTime(hour: Int, minute: Int): String {
        val hourWords = when (hour) {
            0 -> "meia-noite"
            1 -> "uma hora"
            2 -> "duas horas"
            12 -> "meio-dia"
            else -> "${ptLongToWords(hour.toLong())} horas"
        }
        return if (minute <= 0) {
            hourWords
        } else {
            val minWord = if (minute == 1) "minuto" else "minutos"
            "$hourWords e ${ptLongToWords(minute.toLong())} $minWord"
        }
    }

    private fun expandPortugueseAcronymsMapped(text: MappedText): MappedText {
        val dictionary = mapOf(
            "EUA" to "Estados Unidos",
            "PDF" to "pê dê éfe",
            "EPUB" to "êpubi",
            "CPF" to "cê pê éfe",
            "RG" to "érre gê",
            "OMS" to "ó éme ésse",
            "IBGE" to "i bê gê é",
            "STF" to "ésse tê éfe",
            "UTI" to "u tê i",
            "DNA" to "dê êne á",
            "RNA" to "érre êne á",
            "PIB" to "píbi",
            "CEP" to "cépi",
            "CNH" to "cê êne agá",
            "OAB" to "ó a bê",
            "IA" to "inteligência artificial"
        )
        return text.replace(Regex("\\b[A-Z]{2,5}\\b")) { m ->
            dictionary[m.value] ?: m.value
        }
    }

    private fun ptIntToWords(n: Int): String = ptLongToWords(n.toLong())

    private fun ptLongToWords(n: Long): String {
        if (n == 0L) return "zero"
        if (n < 0L) return "menos ${ptLongToWords(-n)}"
        val units = arrayOf("", "um", "dois", "três", "quatro", "cinco", "seis", "sete", "oito", "nove")
        val teens = arrayOf("dez", "onze", "doze", "treze", "catorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove")
        val tens = arrayOf("", "", "vinte", "trinta", "quarenta", "cinquenta", "sessenta", "setenta", "oitenta", "noventa")
        val hundreds = arrayOf("", "cento", "duzentos", "trezentos", "quatrocentos", "quinhentos", "seiscentos", "setecentos", "oitocentos", "novecentos")

        fun under1000(v: Int): String {
            if (v == 0) return ""
            if (v == 100) return "cem"
            val c = v / 100
            val rem = v % 100
            val cPart = hundreds[c]
            val rPart = when {
                rem == 0 -> ""
                rem < 10 -> units[rem]
                rem in 10..19 -> teens[rem - 10]
                else -> {
                    val d = rem / 10
                    val u = rem % 10
                    if (u == 0) tens[d] else "${tens[d]} e ${units[u]}"
                }
            }
            return when {
                cPart.isEmpty() -> rPart
                rPart.isEmpty() -> cPart
                else -> "$cPart e $rPart"
            }
        }

        fun under1Million(v: Int): String {
            if (v == 0) return ""
            val thousands = v / 1000
            val rest = v % 1000
            return when {
                thousands == 0 -> under1000(rest)
                thousands == 1 -> if (rest == 0) "mil" else if (rest < 100 || rest % 100 == 0) "mil e ${under1000(rest)}" else "mil ${under1000(rest)}"
                else -> {
                    val tPart = "${under1000(thousands)} mil"
                    if (rest == 0) tPart else if (rest < 100 || rest % 100 == 0) "$tPart e ${under1000(rest)}" else "$tPart ${under1000(rest)}"
                }
            }
        }

        if (n >= 1_000_000_000L) return n.toString()
        val millions = (n / 1_000_000L).toInt()
        val belowMillion = (n % 1_000_000L).toInt()
        if (millions == 0) return under1Million(belowMillion)
        val mWord = if (millions == 1) "um milhão" else "${under1000(millions)} milhões"
        if (belowMillion == 0) return mWord
        val useConjunctionE = belowMillion < 100 ||
            (belowMillion < 1000 && belowMillion % 100 == 0) ||
            (belowMillion % 1000 == 0 && ((belowMillion / 1000) < 100 || (belowMillion / 1000) % 100 == 0))
        val sep = if (useConjunctionE) " e " else ", "
        return "$mWord$sep${under1Million(belowMillion)}"
    }

    private fun ptOrdinalToWords(n: Int, fem: Boolean): String {
        if (n !in 1..999) return ptIntToWords(n)
        val suffix = if (fem) "a" else "o"
        val unitsOrd = arrayOf(
            "", "primeir$suffix", "segund$suffix", "terceir$suffix", "quart$suffix",
            "quint$suffix", "sext$suffix", "sétim$suffix", "oitav$suffix", "non$suffix"
        )
        val tensOrd = arrayOf(
            "", "décim$suffix", "vigésim$suffix", "trigésim$suffix", "quadragésim$suffix",
            "quinquagésim$suffix", "sexagésim$suffix", "septuagésim$suffix", "octogésim$suffix", "nonagésim$suffix"
        )
        val hundredsOrd = arrayOf(
            "", "centésim$suffix", "ducentésim$suffix", "tricentésim$suffix", "quadringentésim$suffix",
            "quingentésim$suffix", "sexcentésim$suffix", "septingentésim$suffix", "octingentésim$suffix", "nongentésim$suffix"
        )
        val h = n / 100
        val t = (n % 100) / 10
        val u = n % 10
        return listOf(hundredsOrd[h], tensOrd[t], unitsOrd[u])
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    fun tokenToIpa(rawToken: String, isPortugal: Boolean): String {
        val leadPunct = rawToken.takeWhile { !it.isLetterOrDigit() }
        val trailPunct = rawToken.takeLastWhile { !it.isLetterOrDigit() }
        val middle = rawToken.drop(leadPunct.length).dropLast(trailPunct.length)
        if (middle.isEmpty()) return rawToken

        val parts = middle.split('-').filter { it.isNotEmpty() }
        val ipaParts = parts.map { part -> wordToIpa(part, isPortugal) }
        return leadPunct + ipaParts.joinToString(" ") + trailPunct
    }

    private val PT_BR_LEXICON: Map<String, String> = mapOf(
        // Unstressed clitics, prepositions, conjunctions, articles
        "o" to "u", "os" to "us", "a" to "ɐ", "as" to "ɐs", "e" to "i", "ou" to "o",
        "de" to "ʤi", "do" to "du", "da" to "dɐ", "dos" to "dus", "das" to "dɐs",
        "em" to "ẽj", "no" to "nu", "na" to "nɐ", "nos" to "nus", "nas" to "nɐs",
        "um" to "ũ", "uns" to "ũs", "uma" to "ˈũmɐ", "umas" to "ˈũmɐs",
        "com" to "kõ", "sem" to "sẽj", "por" to "poʁ", "para" to "pɐɾɐ", "pra" to "pɾɐ",
        "mas" to "mas", "que" to "ki", "se" to "si", "me" to "mi", "te" to "ʧi",
        "lhe" to "ʎi", "lhes" to "ʎis", "nem" to "nẽj",
        "ao" to "aw", "aos" to "aws", "à" to "a", "às" to "as",
        "pelo" to "ˈpelu", "pela" to "ˈpelɐ", "pelos" to "ˈpelus", "pelas" to "ˈpelɐs",
        // High-frequency stressed words, open/closed vowel contrasts, irregular x & nasal words
        "é" to "ˈɛ", "há" to "ˈa", "já" to "ˈʒa", "lá" to "ˈla", "só" to "ˈsɔ",
        "são" to "ˈsɐ̃w", "estão" to "isˈtɐ̃w", "não" to "ˈnɐ̃w", "sim" to "ˈsĩ",
        "muito" to "ˈmũjtu", "muitos" to "ˈmũjtus", "muita" to "ˈmũjtɐ", "muitas" to "ˈmũjtɐs",
        "bem" to "ˈbẽj", "tem" to "ˈtẽj", "têm" to "ˈtẽj", "vem" to "ˈvẽj", "vêm" to "ˈvẽj",
        "quem" to "ˈkẽj", "mais" to "ˈmajs", "menos" to "ˈmenus",
        "nós" to "ˈnɔs", "vós" to "ˈvɔs", "eu" to "ˈew", "tu" to "ˈtu",
        "ele" to "ˈeli", "eles" to "ˈelis", "ela" to "ˈɛlɐ", "elas" to "ˈɛlɐs",
        "você" to "voˈse", "vocês" to "voˈses", "senhor" to "seˈɲoʁ", "senhora" to "seˈɲɔɾɐ",
        "isso" to "ˈisu", "isto" to "ˈistu", "aquilo" to "aˈkilu",
        "esse" to "ˈesi", "essa" to "ˈɛsɐ", "esses" to "ˈesis", "essas" to "ˈɛsɐs",
        "este" to "ˈesʧi", "esta" to "ˈɛstɐ", "estes" to "ˈesʧis", "estas" to "ˈɛstɐs",
        "todo" to "ˈtodu", "todos" to "ˈtodus", "toda" to "ˈtodɐ", "todas" to "ˈtodɐs", "tudo" to "ˈtudu",
        "nada" to "ˈnadɐ", "algo" to "ˈawɡu", "alguém" to "awˈɡẽj", "ninguém" to "nĩˈɡẽj", "cada" to "ˈkadɐ",
        "outro" to "ˈotɾu", "outros" to "ˈotɾus", "outra" to "ˈotɾɐ", "outras" to "ˈotɾɐs",
        "pode" to "ˈpɔʤi", "podem" to "ˈpɔdẽj", "posso" to "ˈpɔsu", "pude" to "ˈpuʤi",
        "era" to "ˈɛɾɐ", "eram" to "ˈɛɾɐ̃w", "foi" to "ˈfoj", "foram" to "ˈfoɾɐ̃w",
        "está" to "isˈta", "estou" to "isˈto", "estava" to "isˈtavɐ", "estavam" to "isˈtavɐ̃w",
        "ser" to "ˈseʁ", "ter" to "ˈteʁ", "ver" to "ˈveʁ", "ir" to "ˈiʁ", "vir" to "ˈviʁ",
        "tenho" to "ˈtẽɲu", "tinha" to "ˈʧĩɲɐ", "fazer" to "faˈzeʁ", "dizer" to "ʤiˈzeʁ",
        "sabe" to "ˈsabi", "sabem" to "ˈsabẽj", "sei" to "ˈsej", "quer" to "ˈkɛʁ", "quero" to "ˈkɛɾu",
        "porque" to "poʁˈke", "aqui" to "aˈki", "ali" to "aˈli", "agora" to "aˈɡɔɾɐ",
        "hoje" to "ˈoʒi", "ontem" to "ˈõtẽj", "amanhã" to "amɐˈɲɐ̃", "sempre" to "ˈsẽpɾi",
        "nunca" to "ˈnũkɐ", "talvez" to "tawˈves", "embora" to "ẽˈbɔɾɐ",
        "também" to "tɐ̃ˈbẽj", "então" to "ẽˈtɐ̃w", "assim" to "aˈsĩ", "ainda" to "aˈĩdɐ",
        "onde" to "ˈõʤi", "quando" to "ˈkwɐ̃du", "como" to "ˈkomu", "sobre" to "ˈsobɾi",
        "entre" to "ˈẽtɾi", "depois" to "ʤiˈpojs", "antes" to "ˈɐ̃ʧis", "durante" to "duˈɾɐ̃ʧi",
        "mesmo" to "ˈmezmu", "mesma" to "ˈmezmɐ", "mesmos" to "ˈmezmus", "mesmas" to "ˈmezmɐs",
        "grande" to "ˈɡɾɐ̃ʤi", "grandes" to "ˈɡɾɐ̃ʤis", "pequeno" to "peˈkenu", "pequena" to "peˈkenɐ",
        "novo" to "ˈnovu", "nova" to "ˈnɔvɐ", "novos" to "ˈnɔvus", "novas" to "ˈnɔvɐs",
        "velho" to "ˈvɛʎu", "velha" to "ˈvɛʎɐ", "velhos" to "ˈvɛʎus", "velhas" to "ˈvɛʎɐs",
        "bom" to "ˈbõ", "boa" to "ˈboɐ", "boas" to "ˈboɐs", "bons" to "ˈbõs",
        "melhor" to "meˈʎɔʁ", "pior" to "piˈɔʁ", "maior" to "maˈjɔʁ", "menor" to "meˈnɔʁ",
        "olho" to "ˈoʎu", "olhos" to "ˈɔʎus", "cor" to "ˈkoʁ", "flor" to "ˈfloʁ",
        "amor" to "aˈmoʁ", "dor" to "ˈdoʁ", "sol" to "ˈsɔw", "voz" to "ˈvɔs", "mar" to "ˈmaʁ",
        "céu" to "ˈsɛw", "terra" to "ˈtɛʁɐ", "água" to "ˈaɡwɐ", "fogo" to "ˈfoɡu",
        "vida" to "ˈvidɐ", "tempo" to "ˈtẽpu", "mundo" to "ˈmũdu", "homem" to "ˈomẽj",
        "mulher" to "muˈʎɛʁ", "filho" to "ˈfiʎu", "filha" to "ˈfiʎɐ", "pai" to "ˈpaj", "mãe" to "ˈmɐ̃j",
        "amigo" to "aˈmiɡu", "amiga" to "aˈmiɡɐ", "coisa" to "ˈkojzɐ", "coisas" to "ˈkojzɐs",
        "gente" to "ˈʒẽʧi", "casa" to "ˈkazɐ", "dia" to "ˈʤiɐ", "dias" to "ˈʤiɐs",
        "tarde" to "ˈtaʁʤi", "noite" to "ˈnojʧi", "noites" to "ˈnojʧis", "vez" to "ˈves", "vezes" to "ˈvezis",
        "forma" to "ˈfɔʁmɐ", "parte" to "ˈpaʁʧi", "partes" to "ˈpaʁʧis", "livro" to "ˈlivɾu",
        "livros" to "ˈlivɾus", "palavra" to "pɐˈlavɾɐ", "palavras" to "pɐˈlavɾɐs",
        "capítulo" to "kaˈpitulu", "página" to "ˈpaʒinɐ", "história" to "isˈtɔɾiɐ", "memória" to "meˈmɔɾiɐ",
        "coração" to "koɾaˈsɐ̃w", "razão" to "ʁaˈzɐ̃w", "português" to "poʁtuˈɡes", "brasil" to "bɾaˈziw",
        "obrigado" to "obɾiˈɡadu", "obrigada" to "obɾiˈɡadɐ", "olá" to "oˈla",
        "pessoa" to "peˈsoɐ", "pessoas" to "peˈsoɐs", "texto" to "ˈtestu", "exemplo" to "eˈzẽplu",
        "exame" to "eˈzɐmi", "próximo" to "ˈpɾɔsimu", "máximo" to "ˈmasimu", "auxílio" to "awˈsilju",
        "táxi" to "ˈtaksi", "fixo" to "ˈfiksu", "sexo" to "ˈsɛksu", "complexo" to "kõˈplɛksu",
        "reflexão" to "ʁeflekˈsɐ̃w", "sucesso" to "suˈsɛsu", "processo" to "pɾoˈsɛsu", "acesso" to "aˈsɛsu",
        "primeiro" to "pɾiˈmejɾu", "primeira" to "pɾiˈmejɾɐ", "segundo" to "seˈɡũdu", "terceiro" to "teʁˈsejɾu",
        "papel" to "paˈpɛw", "hotel" to "oˈtɛw", "ideia" to "iˈdɛjɐ", "idéia" to "iˈdɛjɐ"
    )

    private val PT_PT_LEXICON: Map<String, String> = mapOf(
        "o" to "u", "os" to "uʃ", "a" to "ɐ", "as" to "ɐʃ", "e" to "i", "ou" to "o",
        "de" to "dɨ", "do" to "du", "da" to "dɐ", "dos" to "duʃ", "das" to "dɐʃ",
        "em" to "ɐ̃j", "no" to "nu", "na" to "nɐ", "nos" to "nuʃ", "nas" to "nɐʃ",
        "um" to "ũ", "uns" to "ũʃ", "uma" to "ˈũmɐ", "com" to "kõ", "sem" to "sɐ̃j",
        "por" to "puɾ", "para" to "pɐɾɐ", "mas" to "mɐʃ", "que" to "kɨ", "se" to "sɨ",
        "me" to "mɨ", "te" to "tɨ", "lhe" to "ʎɨ", "nem" to "nɐ̃j",
        "não" to "ˈnɐ̃w", "muito" to "ˈmũjtu", "português" to "puɾtuˈɡeʃ",
        "dia" to "ˈdiɐ", "noite" to "ˈnojtɨ", "obrigado" to "obɾiˈɡadu", "olá" to "ɔˈla",
        "bom" to "ˈbõ", "boa" to "ˈboɐ", "casa" to "ˈkazɐ", "livro" to "ˈlivɾu", "coração" to "kuɾɐˈsɐ̃w"
    )

    private const val STRESS_MARKER_TEMP = '\u0001'

    private fun wordToIpa(rawWord: String, isPortugal: Boolean): String {
        val core = rawWord.lowercase()
        if (core.isEmpty()) return rawWord
        if (isPortugal) {
            PT_PT_LEXICON[core]?.let { return it }
        } else {
            PT_BR_LEXICON[core]?.let { return it }
        }

        val stressVowelIdx = findStressedVowelIndex(core)
        val sb = StringBuilder(core.length * 2 + 2)
        var stressMarked = false

        fun markTempStressIfNeeded(pos: Int) {
            if (!stressMarked) {
                sb.insert(pos, STRESS_MARKER_TEMP)
                stressMarked = true
            }
        }

        val isVoicedConsonant: (Char?) -> Boolean = { ch ->
            ch != null && ch in "bdgvm nlrjz".replace(" ", "")
        }

        val isKsWord = core.contains("táxi") || core.contains("fix") || core.contains("anex") ||
            core.contains("tóxi") || core.contains("complex") || core.contains("reflex") ||
            core.contains("flex") || core.contains("flux") || core.contains("nexo") ||
            core.contains("sexo") || core.contains("boxe") || core.contains("oxig") ||
            core.contains("oxid") || core.contains("oxíd") || core.contains("clímax") ||
            core.contains("tórax") || core.contains("índex") || core.contains("ortodox") ||
            core.contains("axila") || core.contains("maxil")
        val isSWordForX = core.contains("máxim") || core.contains("próxim") ||
            core.contains("aproxim") || core.contains("auxil") || core.contains("auxíl") ||
            core.contains("troux") || core.contains("sintax")
        val isGueGuiWithW = core.contains("aguent") || core.contains("lingui") ||
            core.contains("pingu") || core.contains("bilíng") || core.contains("ambig")
        val isQueQuiWithW = core.contains("frequen") || core.contains("consequ") ||
            core.contains("sequên") || core.contains("sequen") || core.contains("tranquil") ||
            core.contains("cinquen") || core.contains("eloqu") || core.contains("ubíqu")

        var i = 0
        while (i < core.length) {
            val ch = core[i]
            val next = core.getOrNull(i + 1)
            val next2 = core.getOrNull(i + 2)
            val prev = core.getOrNull(i - 1)

            val isStressedHere = (i == stressVowelIdx)
            val isUnstressedFinalA = (ch == 'a') && !isStressedHere &&
                (i == core.lastIndex || (i == core.lastIndex - 1 && next == 's'))
            val isUnstressedFinalE = (ch == 'e') && !isStressedHere &&
                (i == core.lastIndex || (i == core.lastIndex - 1 && next == 's'))
            val isUnstressedFinalO = (ch == 'o') && !isStressedHere &&
                (i == core.lastIndex || (i == core.lastIndex - 1 && next == 's'))

            when {
                core.startsWith("ch", i) -> { sb.append('ʃ'); i += 2 }
                core.startsWith("lh", i) -> { sb.append('ʎ'); i += 2 }
                core.startsWith("nh", i) -> { sb.append('ɲ'); i += 2 }
                core.startsWith("rr", i) -> { sb.append('ʁ'); i += 2 }
                core.startsWith("ss", i) -> { sb.append('s'); i += 2 }
                (core.startsWith("sc", i) || core.startsWith("sç", i) || core.startsWith("xc", i)) &&
                    next2 in listOf('e', 'i', 'é', 'ê', 'í') -> {
                    sb.append('s'); i += 2
                }
                core.startsWith("qu", i) && next2 in listOf('e', 'i', 'é', 'ê', 'í') -> {
                    sb.append(if (isQueQuiWithW) "kw" else "k")
                    i += 2
                }
                core.startsWith("qu", i) && next2 != null && next2.isPtVowel() -> {
                    sb.append("kw"); i += 2
                }
                core.startsWith("gu", i) && next2 in listOf('e', 'i', 'é', 'ê', 'í') -> {
                    sb.append(if (isGueGuiWithW) "ɡw" else "ɡ")
                    i += 2
                }
                core.startsWith("gu", i) && next2 != null && next2.isPtVowel() -> {
                    sb.append("ɡw"); i += 2
                }
                // Nasal diphthongs & final verb -am
                core.startsWith("ão", i) -> {
                    val vPos = sb.length
                    sb.append("ɐ\u0303w")
                    if (isStressedHere || i + 1 == stressVowelIdx) markTempStressIfNeeded(vPos)
                    i += 2
                }
                core.startsWith("ãe", i) -> {
                    val vPos = sb.length
                    sb.append("ɐ\u0303j")
                    if (isStressedHere || i + 1 == stressVowelIdx) markTempStressIfNeeded(vPos)
                    i += 2
                }
                core.startsWith("õe", i) -> {
                    val vPos = sb.length
                    sb.append("o\u0303j")
                    if (isStressedHere || i + 1 == stressVowelIdx) markTempStressIfNeeded(vPos)
                    i += 2
                }
                core.startsWith("am", i) && i == core.lastIndex - 1 && core.length >= 4 && !isStressedHere -> {
                    sb.append("ɐ\u0303w")
                    i += 2
                }
                // Word-final -em / -ém / -ens / -éns
                (ch == 'e' || ch == 'é') && next == 'm' && (i + 1 == core.lastIndex) -> {
                    val vPos = sb.length
                    sb.append(if (isPortugal) "ɐ\u0303j" else "e\u0303j")
                    if (isStressedHere) markTempStressIfNeeded(vPos)
                    i += 2
                }
                (ch == 'e' || ch == 'é') && next == 'n' && next2 == 's' && (i + 2 == core.lastIndex) -> {
                    val vPos = sb.length
                    sb.append(if (isPortugal) "ɐ\u0303j" else "e\u0303j")
                    sb.append(if (isPortugal) 'ʃ' else 's')
                    if (isStressedHere) markTempStressIfNeeded(vPos)
                    i += 3
                }
                // Oral diphthongs
                core.startsWith("ou", i) -> {
                    val vPos = sb.length
                    sb.append('o')
                    if (isStressedHere || i + 1 == stressVowelIdx) markTempStressIfNeeded(vPos)
                    i += 2
                }
                ch in listOf('a', 'á', 'e', 'é', 'ê', 'o', 'ó', 'ô', 'u', 'ú') && next == 'i' &&
                    (next2 == null || !next2.isPtVowel()) && i + 1 != stressVowelIdx -> {
                    val vPos = sb.length
                    val base = when (ch) {
                        'á' -> "a"; 'é' -> "ɛ"; 'ê', 'e' -> "e"; 'ó' -> "ɔ"; 'ô', 'o' -> "o"; 'ú', 'u' -> "u"; else -> "a"
                    }
                    sb.append(base).append('j')
                    if (isStressedHere) markTempStressIfNeeded(vPos)
                    i += 2
                }
                ch in listOf('a', 'á', 'e', 'é', 'ê', 'i', 'í') && next == 'u' &&
                    (next2 == null || !next2.isPtVowel()) && i + 1 != stressVowelIdx -> {
                    val vPos = sb.length
                    val base = when (ch) {
                        'á' -> "a"; 'é' -> "ɛ"; 'ê', 'e' -> "e"; 'í', 'i' -> "i"; else -> "a"
                    }
                    sb.append(base).append('w')
                    if (isStressedHere) markTempStressIfNeeded(vPos)
                    i += 2
                }
                // Consonants
                ch == 'ç' -> { sb.append('s'); i++ }
                ch == 'c' && next in listOf('e', 'i', 'é', 'ê', 'í') -> { sb.append('s'); i++ }
                ch == 'c' -> { sb.append('k'); i++ }
                ch == 'g' && next in listOf('e', 'i', 'é', 'ê', 'í') -> { sb.append('ʒ'); i++ }
                ch == 'g' -> { sb.append('ɡ'); i++ }
                ch == 'j' -> { sb.append('ʒ'); i++ }
                ch == 'h' -> { i++ }
                ch == 'r' && (i == 0 || prev == 'n' || prev == 'l' || prev == 's' || (!isPortugal && (next == null || !next.isPtVowel()))) -> {
                    sb.append('ʁ'); i++
                }
                ch == 'r' -> { sb.append('ɾ'); i++ }
                ch == 's' && i > 0 && i < core.lastIndex && prev.isPtVowel() && next.isPtVowel() -> {
                    sb.append('z'); i++
                }
                ch == 's' && (next == null || !next.isPtVowel()) -> {
                    when {
                        isPortugal && isVoicedConsonant(next) -> sb.append('ʒ')
                        isPortugal -> sb.append('ʃ')
                        isVoicedConsonant(next) -> sb.append('z')
                        else -> sb.append('s')
                    }
                    i++
                }
                ch == 'z' && (next == null || !next.isPtVowel()) -> {
                    when {
                        isPortugal && isVoicedConsonant(next) -> sb.append('ʒ')
                        isPortugal -> sb.append('ʃ')
                        isVoicedConsonant(next) -> sb.append('z')
                        else -> sb.append('s')
                    }
                    i++
                }
                ch == 'x' -> {
                    when {
                        i == 1 && prev == 'e' && next != null && next.isPtVowel() -> sb.append('z')
                        isKsWord -> sb.append("ks")
                        isSWordForX -> sb.append('s')
                        next != null && !next.isPtVowel() -> sb.append('s')
                        else -> sb.append('ʃ')
                    }
                    i++
                }
                ch == 't' && !isPortugal && (
                    next in listOf('i', 'í') ||
                        (next == 'e' && (i + 1 == core.lastIndex || (i + 2 == core.lastIndex && next2 == 's')) && i + 1 != stressVowelIdx)
                    ) -> {
                    sb.append('ʧ'); i++
                }
                ch == 'd' && !isPortugal && (
                    next in listOf('i', 'í') ||
                        (next == 'e' && (i + 1 == core.lastIndex || (i + 2 == core.lastIndex && next2 == 's')) && i + 1 != stressVowelIdx)
                    ) -> {
                    sb.append('ʤ'); i++
                }
                ch == 'l' && !isPortugal && (next == null || !next.isPtVowel()) -> {
                    sb.append('w'); i++
                }
                // Nasal coda (m/n after vowel, before consonant or end of word)
                ch in listOf('m', 'n') && (next == null || !next.isPtVowel()) && prev.isPtVowel() -> {
                    if (sb.isNotEmpty() && sb[sb.length - 1] == 'a') {
                        sb[sb.length - 1] = 'ɐ'
                    }
                    sb.append('\u0303')
                    i++
                }
                // Vowels
                ch == 'á' || ch == 'à' -> { val p = sb.length; sb.append('a'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'â' -> { val p = sb.length; sb.append('ɐ'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'ã' -> { val p = sb.length; sb.append("ɐ\u0303"); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'é' -> { val p = sb.length; sb.append('ɛ'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'ê' -> { val p = sb.length; sb.append('e'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'í' -> { val p = sb.length; sb.append('i'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'ó' -> { val p = sb.length; sb.append('ɔ'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'ô' -> { val p = sb.length; sb.append('o'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'õ' -> { val p = sb.length; sb.append("o\u0303"); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'ú' -> { val p = sb.length; sb.append('u'); if (isStressedHere) markTempStressIfNeeded(p); i++ }
                ch == 'a' && isUnstressedFinalA -> {
                    sb.append('ɐ'); i++
                }
                ch == 'e' && isUnstressedFinalE -> {
                    sb.append(if (isPortugal) 'ɨ' else 'i'); i++
                }
                ch == 'o' && isUnstressedFinalO -> {
                    sb.append('u'); i++
                }
                ch == 'a' || ch == 'e' || ch == 'i' || ch == 'o' || ch == 'u' -> {
                    val p = sb.length
                    sb.append(ch)
                    if (isStressedHere) markTempStressIfNeeded(p)
                    i++
                }
                else -> { sb.append(ch); i++ }
            }
        }

        relocateStressMarkerToOnset(sb)
        return sb.toString()
    }

    /**
     * Moves the temporary marker [STRESS_MARKER_TEMP] placed immediately before the stressed vowel
     * back across its syllable onset consonant(s) (single consonant or valid Cr/Cl/kw/ɡw cluster)
     * and replaces it with IPA `'ˈ'`.
     */
    private fun relocateStressMarkerToOnset(sb: StringBuilder) {
        val markerIdx = sb.indexOf(STRESS_MARKER_TEMP)
        if (markerIdx < 0) return
        sb.deleteCharAt(markerIdx)
        if (markerIdx == 0) {
            sb.insert(0, 'ˈ')
            return
        }

        fun isIpaVowelOrTilde(c: Char): Boolean =
            c in "aɐeɛiɨoɔu\u0303"

        val c1 = sb[markerIdx - 1]
        var onsetIdx = markerIdx
        if (!isIpaVowelOrTilde(c1) && c1 != 'j' && c1 != 'ˈ') {
            // Check if c1 is 'w' (only an onset glide after k/ɡ, otherwise it's a coda glide)
            val isOnsetW = (c1 == 'w') && (markerIdx >= 2) && (sb[markerIdx - 2] == 'k' || sb[markerIdx - 2] == 'ɡ')
            if (c1 != 'w' || isOnsetW) {
                onsetIdx = markerIdx - 1
                // Check 2-consonant Portuguese onset cluster: C0 + [ɾ, l, w]
                if (onsetIdx > 0) {
                    val c0 = sb[onsetIdx - 1]
                    val validCluster = when (c1) {
                        'ɾ' -> c0 in "pbtdkɡfv"
                        'l' -> c0 in "pbkɡf"
                        'w' -> c0 in "kɡ"
                        else -> false
                    }
                    if (validCluster) {
                        onsetIdx -= 1
                    }
                }
            }
        }
        sb.insert(onsetIdx, 'ˈ')
    }

    private fun findStressedVowelIndex(word: String): Int {
        for (idx in word.indices) {
            if (word[idx] in "áàâéêíóôú") return idx
        }
        val nuclei = ArrayList<Int>(8)
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val prev = word.getOrNull(i - 1)
            val prev2 = word.getOrNull(i - 2)
            val next = word.getOrNull(i + 1)
            val isSilentU = ch == 'u' && (prev == 'q' || prev == 'g') && next in listOf('e', 'i', 'é', 'ê', 'í')
            if (ch.isPtVowel() && !isSilentU) {
                val isGlide = (ch == 'i' || ch == 'u' || (ch == 'o' && prev == 'ã') || (ch == 'e' && (prev == 'ã' || prev == 'õ'))) &&
                    prev != null && prev.isPtVowel() && !(prev == 'u' && (prev2 == 'q' || prev2 == 'g'))
                if (!isGlide) {
                    nuclei.add(i)
                }
            }
            i++
        }
        if (nuclei.isEmpty()) return -1
        if (nuclei.size == 1) {
            return if (word in setOf(
                    "o", "os", "a", "as", "e", "de", "do", "da", "dos", "das", "em",
                    "no", "na", "nos", "nas", "se", "me", "te", "lhe", "que", "com",
                    "sem", "por", "mas", "ou", "um", "uns"
                )
            ) {
                -1
            } else {
                nuclei[0]
            }
        }

        val tildeIdx = word.indexOfFirst { it == 'ã' || it == 'õ' }
        if (tildeIdx >= 0) return tildeIdx

        val trimmedS = if (word.endsWith('s') && word.length > 2) word.dropLast(1) else word
        val isOxytone = when {
            trimmedS.endsWith("em") || trimmedS.endsWith("ens") || trimmedS.endsWith("am") -> false
            trimmedS.last() in listOf('l', 'r', 'z', 'x', 'i', 'u') -> true
            trimmedS.endsWith("im") || trimmedS.endsWith("um") || trimmedS.endsWith("om") ||
                trimmedS.endsWith("in") || trimmedS.endsWith("un") || trimmedS.endsWith("on") -> true
            else -> false
        }
        return if (isOxytone) nuclei.last() else nuclei[nuclei.size - 2]
    }

    private fun Char?.isPtVowel(): Boolean =
        this != null && this in "aeiouáàâãéêíóôõú"
}
