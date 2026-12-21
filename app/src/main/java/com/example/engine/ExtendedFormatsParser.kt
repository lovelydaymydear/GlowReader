package com.example.engine

import com.example.data.local.ChapterHeading
import com.example.data.local.ChapterMediaBlock
import com.example.data.local.ChapterMediaType
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

data class ParsedExtendedChapter(
    val title: String,
    val contentText: String,
    val headings: List<ChapterHeading> = emptyList(),
    val mediaBlocks: List<ChapterMediaBlock> = emptyList()
)

data class ParsedExtendedDocument(
    val title: String,
    val author: String,
    val collectionTag: String,
    val chapters: List<ParsedExtendedChapter>,
    val coverBytes: ByteArray? = null,
    val coverExtension: String = "jpg",
    val coverImagePath: String? = null
)

object ExtendedFormatsParser {

    private const val MAX_ENTRY_BYTES = 25L * 1024L * 1024L
    private const val MAX_CBZ_PAGES = 1000
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")
    private val WINDOWS_1252: Charset = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)

    fun detectDocumentFormat(fileName: String, mimeType: String): String {
        val nameLow = fileName.trim().lowercase(Locale.ROOT)
        val mime = mimeType.trim().lowercase(Locale.ROOT)
        val ext = nameLow.substringAfterLast('.', "")
        return when {
            nameLow.endsWith(".fb2.zip") || ext == "fb2" || mime.contains("fictionbook") -> "FB2"
            ext == "epub" || mime.contains("epub") -> "EPUB"
            ext == "pdf" || mime.contains("pdf") -> "PDF"
            ext == "mobi" || ext == "prc" || ext == "azw" || ext == "azw3" || ext == "kf8" ||
                mime.contains("mobipocket") || mime.contains("kindle") -> "MOBI"
            ext == "docx" || mime.contains("wordprocessingml.document") -> "DOCX"
            ext == "odt" || mime.contains("opendocument.text") -> "ODT"
            ext == "rtf" || mime.contains("rtf") -> "RTF"
            ext == "cbz" || mime.contains("comicbook+zip") || mime.contains("x-cbz") -> "CBZ"
            ext == "md" || ext == "markdown" || mime.contains("markdown") -> "MD"
            ext == "html" || ext == "htm" || ext == "xhtml" ||
                mime.contains("text/html") || mime.contains("application/xhtml") -> "HTML"
            else -> "TXT"
        }
    }

    fun parseMarkdown(rawText: String, fallbackTitle: String): ParsedExtendedDocument {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
        var body = normalized
        var metaTitle: String? = null
        var metaAuthor: String? = null

        // Parse simple YAML frontmatter if present
        if (body.startsWith("---\n")) {
            val endIdx = body.indexOf("\n---\n", startIndex = 4)
            if (endIdx > 4) {
                val fm = body.substring(4, endIdx)
                fm.lineSequence().forEach { line ->
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val k = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                        val v = line.substring(colon + 1).trim().trim('"', '\'')
                        when (k) {
                            "title" -> if (v.isNotEmpty()) metaTitle = v
                            "author" -> if (v.isNotEmpty()) metaAuthor = v
                        }
                    }
                }
                body = body.substring(endIdx + 5)
            }
        }

        val sections = mutableListOf<Pair<String, StringBuilder>>()
        val headingsPerSection = mutableListOf<MutableList<ChapterHeading>>()
        var currentTitle = ""
        var currentSb = StringBuilder()
        var currentHeadings = mutableListOf<ChapterHeading>()
        var inCodeFence = false

        fun flushSection() {
            val txt = currentSb.toString().trim()
            if (txt.isNotEmpty()) {
                val t = currentTitle.ifBlank { if (sections.isEmpty()) fallbackTitle else "Seção ${sections.size + 1}" }
                sections.add(t to StringBuilder(txt))
                headingsPerSection.add(currentHeadings)
            }
            currentSb = StringBuilder()
            currentHeadings = mutableListOf()
        }

        val hRegex = Regex("^(#{1,6})\\s+(.+?)\\s*#*$")
        body.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCodeFence = !inCodeFence
                return@forEach
            }
            if (inCodeFence) {
                if (trimmed.isNotEmpty()) {
                    currentSb.append(rawLine).append('\n')
                }
                return@forEach
            }
            val hm = hRegex.matchEntire(trimmed)
            if (hm != null) {
                val level = hm.groupValues[1].length
                val headingText = stripInlineMarkdown(hm.groupValues[2]).trim()
                if (level == 1 && metaTitle == null) metaTitle = headingText
                if (level <= 2 && currentSb.length >= 200) {
                    flushSection()
                    currentTitle = headingText
                } else {
                    if (currentTitle.isEmpty() && level <= 2) currentTitle = headingText
                    if (currentSb.isNotEmpty() && !currentSb.endsWith("\n\n")) {
                        if (!currentSb.endsWith("\n")) currentSb.append('\n')
                        currentSb.append('\n')
                    }
                    val offset = currentSb.length
                    currentHeadings.add(ChapterHeading(title = headingText.take(120), charOffset = offset, level = level.coerceIn(1, 3)))
                    currentSb.append(headingText).append("\n\n")
                }
                return@forEach
            }
            if (trimmed.isEmpty()) {
                if (currentSb.isNotEmpty() && !currentSb.endsWith("\n\n")) {
                    if (!currentSb.endsWith("\n")) currentSb.append('\n')
                    currentSb.append('\n')
                }
                return@forEach
            }
            if (Regex("^(-{3,}|\\*{3,}|_{3,})$").matches(trimmed)) {
                return@forEach
            }
            val cleanedLine = when {
                trimmed.startsWith("> ") -> stripInlineMarkdown(trimmed.removePrefix("> "))
                Regex("^[-*+]\\s+").containsMatchIn(trimmed) -> "• " + stripInlineMarkdown(trimmed.replaceFirst(Regex("^[-*+]\\s+"), ""))
                else -> stripInlineMarkdown(trimmed)
            }
            if (cleanedLine.isNotBlank()) {
                currentSb.append(cleanedLine).append('\n')
            }
        }
        flushSection()

        val chapters = if (sections.isEmpty()) {
            listOf(ParsedExtendedChapter(title = fallbackTitle, contentText = "Documento Markdown vazio."))
        } else {
            sections.mapIndexed { idx, (t, sb) ->
                val text = sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
                ParsedExtendedChapter(
                    title = t.take(140),
                    contentText = text,
                    headings = headingsPerSection.getOrElse(idx) { emptyList() }
                )
            }
        }

        return ParsedExtendedDocument(
            title = (metaTitle ?: fallbackTitle).take(200),
            author = (metaAuthor ?: "Markdown").take(160),
            collectionTag = "Documentos",
            chapters = chapters
        )
    }

    private fun stripInlineMarkdown(input: String): String {
        return input
            .replace(Regex("!\\[([^\\]]*)\\]\\([^)]+\\)"), "$1")
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\*\\*\\*(.+?)\\*\\*\\*"), "$1")
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            .replace(Regex("__(.+?)__"), "$1")
            .replace(Regex("(?<!\\*)\\*(?!\\*)(.+?)(?<!\\*)\\*(?!\\*)"), "$1")
            .replace(Regex("~~(.+?)~~"), "$1")
            .replace(Regex("\\\\([*_`\\[\\]()#+-])"), "$1")
            .trim()
    }

    fun parseHtml(rawHtml: String, fallbackTitle: String): ParsedExtendedDocument {
        val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(rawHtml)?.groupValues?.get(1)?.let { decodeHtmlEntities(it).trim() }
        val authorMatch = Regex(
            "<meta[^>]+name=[\"']author[\"'][^>]+content=[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE
        ).find(rawHtml)?.groupValues?.get(1)?.let { decodeHtmlEntities(it).trim() }
            ?: Regex(
                "<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+name=[\"']author[\"']",
                RegexOption.IGNORE_CASE
            ).find(rawHtml)?.groupValues?.get(1)?.let { decodeHtmlEntities(it).trim() }

        var cleaned = rawHtml
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<head[^>]*>.*?</head>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<(h[1-3])[^>]*>(.*?)</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) { m ->
                val lvl = m.groupValues[1].drop(1)
                val inner = decodeHtmlEntities(m.groupValues[2].replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
                if (inner.isNotEmpty()) "\n\n[[GLOW_H$lvl]]$inner[[/GLOW_H]]\n\n" else "\n\n"
            }
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "\n• ")
            .replace(Regex("</?(p|div|section|article|blockquote|tr|li|ul|ol|header|footer|main)[^>]*>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<[^>]+>"), "")

        cleaned = decodeHtmlEntities(cleaned)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("[ \\t\\xA0]+"), " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

        val chapters = splitMarkedHeadingsIntoChapters(cleaned, fallbackTitle)
        return ParsedExtendedDocument(
            title = (titleMatch?.takeIf { it.isNotBlank() } ?: fallbackTitle).take(200),
            author = (authorMatch?.takeIf { it.isNotBlank() } ?: "Documento HTML").take(160),
            collectionTag = "Documentos",
            chapters = chapters
        )
    }

    fun parseFb2File(file: File, fallbackTitle: String): ParsedExtendedDocument {
        val nameLow = file.name.lowercase(Locale.ROOT)
        val xmlBytes = if (nameLow.endsWith(".zip") || isZipHeader(file)) {
            ZipFile(file).use { zip ->
                val fb2Entry = zip.entries().asSequence().firstOrNull { !it.isDirectory && it.name.lowercase(Locale.ROOT).endsWith(".fb2") }
                    ?: zip.entries().asSequence().firstOrNull { !it.isDirectory }
                    ?: return ParsedExtendedDocument(fallbackTitle, "FB2", "eBooks", listOf(ParsedExtendedChapter("Capítulo 1", "Arquivo FB2 vazio.")))
                readZipEntryLimited(zip, fb2Entry)
            }
        } else {
            file.readBytes().let { if (it.size > MAX_ENTRY_BYTES) it.copyOf(MAX_ENTRY_BYTES.toInt()) else it }
        }
        val charset = detectXmlCharset(xmlBytes)
        return parseFb2(String(xmlBytes, charset), fallbackTitle)
    }

    fun parseFb2(xmlText: String, fallbackTitle: String): ParsedExtendedDocument {
        return runCatching {
            val doc = safeDocumentBuilder().parse(ByteArrayInputStream(xmlText.toByteArray(Charsets.UTF_8)))
            val root = doc.documentElement
            val titleInfo = firstChildByLocalName(firstChildByLocalName(root, "description"), "title-info")
            val bookTitle = childTextByLocalName(titleInfo, "book-title").ifBlank { fallbackTitle }
            val authorEl = firstChildByLocalName(titleInfo, "author")
            val author = listOf(
                childTextByLocalName(authorEl, "first-name"),
                childTextByLocalName(authorEl, "middle-name"),
                childTextByLocalName(authorEl, "last-name")
            ).filter { it.isNotBlank() }.joinToString(" ").ifBlank {
                childTextByLocalName(authorEl, "nickname").ifBlank { "eBook FB2" }
            }

            // Cover binary extraction
            val coverRef = firstChildByLocalName(titleInfo, "coverpage")
                ?.let { firstChildByLocalName(it, "image") }
                ?.let { img ->
                    img.getAttribute("l:href").ifBlank { img.getAttribute("xlink:href") }.ifBlank { img.getAttribute("href") }
                }?.removePrefix("#").orEmpty()

            var coverBytes: ByteArray? = null
            var coverExt = "jpg"
            if (coverRef.isNotEmpty()) {
                val binaries = root.getElementsByTagNameNS("*", "binary")
                for (i in 0 until binaries.length) {
                    val b = binaries.item(i) as? Element ?: continue
                    if (b.getAttribute("id") == coverRef) {
                        val ct = b.getAttribute("content-type").lowercase(Locale.ROOT)
                        coverExt = if (ct.contains("png")) "png" else "jpg"
                        val b64 = b.textContent.replace(Regex("\\s+"), "")
                        coverBytes = decodeBase64Pure(b64)
                        break
                    }
                }
            }

            val chapters = mutableListOf<ParsedExtendedChapter>()
            val bodies = childElementsByLocalName(root, "body")
            bodies.forEach { bodyEl ->
                val sections = childElementsByLocalName(bodyEl, "section")
                if (sections.isEmpty()) {
                    val bodyText = extractFb2ContainerText(bodyEl).trim()
                    if (bodyText.isNotEmpty()) {
                        chapters.add(ParsedExtendedChapter(title = bookTitle.take(140), contentText = bodyText))
                    }
                } else {
                    sections.forEach { sec ->
                        collectFb2Section(sec, chapters)
                    }
                }
            }

            ParsedExtendedDocument(
                title = bookTitle.take(200),
                author = author.take(160),
                collectionTag = "eBooks",
                chapters = chapters.ifEmpty {
                    listOf(ParsedExtendedChapter("Capítulo 1", "Arquivo FB2 sem texto legível."))
                },
                coverBytes = coverBytes,
                coverExtension = coverExt
            )
        }.getOrElse {
            parseHtml(xmlText, fallbackTitle).copy(author = "eBook FB2", collectionTag = "eBooks")
        }
    }

    private fun collectFb2Section(sectionEl: Element, out: MutableList<ParsedExtendedChapter>) {
        val nested = childElementsByLocalName(sectionEl, "section")
        val titleEl = firstChildByLocalName(sectionEl, "title")
        val secTitle = titleEl?.let { extractFb2ContainerText(it).replace(Regex("\\s+"), " ").trim() }.orEmpty()
        if (nested.isNotEmpty()) {
            val directSb = StringBuilder()
            val children = sectionEl.childNodes
            for (i in 0 until children.length) {
                val n = children.item(i) as? Element ?: continue
                val ln = localNameOf(n)
                if (ln != "section" && ln != "title") {
                    val piece = extractFb2NodeText(n).trim()
                    if (piece.isNotEmpty()) {
                        if (directSb.isNotEmpty()) directSb.append("\n\n")
                        directSb.append(piece)
                    }
                }
            }
            if (directSb.isNotEmpty()) {
                out.add(ParsedExtendedChapter(secTitle.ifBlank { "Capítulo ${out.size + 1}" }.take(140), directSb.toString()))
            }
            nested.forEach { collectFb2Section(it, out) }
            return
        }
        val sb = StringBuilder()
        val children = sectionEl.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i) as? Element ?: continue
            if (localNameOf(n) == "title") continue
            val piece = extractFb2NodeText(n).trim()
            if (piece.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(piece)
            }
        }
        val txt = sb.toString().trim()
        if (txt.isNotEmpty()) {
            out.add(ParsedExtendedChapter(secTitle.ifBlank { "Capítulo ${out.size + 1}" }.take(140), txt))
        }
    }

    private fun extractFb2ContainerText(el: Element): String {
        val sb = StringBuilder()
        val children = el.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            val piece = when (node.nodeType) {
                Node.ELEMENT_NODE -> extractFb2NodeText(node as Element)
                Node.TEXT_NODE -> node.textContent
                else -> ""
            }.trim()
            if (piece.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(piece)
            }
        }
        return sb.toString()
    }

    private fun extractFb2NodeText(el: Element): String = when (localNameOf(el)) {
        "empty-line" -> ""
        "poem", "stanza", "cite", "epigraph", "annotation", "title" -> extractFb2ContainerText(el)
        "p", "v", "subtitle", "text-author" -> el.textContent.replace(Regex("\\s+"), " ").trim()
        else -> el.textContent.replace(Regex("\\s+"), " ").trim()
    }

    fun parseDocx(file: File, fallbackTitle: String): ParsedExtendedDocument {
        return ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml")
                ?: error("Arquivo DOCX inválido (word/document.xml ausente).")
            val docBytes = readZipEntryLimited(zip, docEntry)
            val docXml = safeDocumentBuilder().parse(ByteArrayInputStream(docBytes))

            var title = fallbackTitle
            var author = "Documento DOCX"
            zip.getEntry("docProps/core.xml")?.let { coreEntry ->
                runCatching {
                    val coreXml = safeDocumentBuilder().parse(ByteArrayInputStream(readZipEntryLimited(zip, coreEntry)))
                    val coreRoot = coreXml.documentElement
                    val dcTitle = childTextByLocalName(coreRoot, "title")
                    val dcCreator = childTextByLocalName(coreRoot, "creator")
                    if (dcTitle.isNotBlank()) title = dcTitle
                    if (dcCreator.isNotBlank()) author = dcCreator
                }
            }

            val sb = StringBuilder()
            val body = firstChildByLocalName(docXml.documentElement, "body") ?: docXml.documentElement
            val nodes = body.childNodes
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                when (localNameOf(el)) {
                    "p" -> {
                        val headingLvl = detectDocxHeadingLevel(el)
                        val pText = extractDocxParagraphText(el).trim()
                        if (pText.isNotEmpty()) {
                            if (sb.isNotEmpty()) sb.append("\n\n")
                            if (headingLvl != null) {
                                sb.append("[[GLOW_H$headingLvl]]$pText[[/GLOW_H]]")
                            } else {
                                sb.append(pText)
                            }
                        }
                    }
                    "tbl" -> {
                        val rows = childElementsByLocalName(el, "tr")
                        rows.forEach { tr ->
                            val cells = childElementsByLocalName(tr, "tc").map { tc ->
                                childElementsByLocalName(tc, "p").joinToString(" ") { extractDocxParagraphText(it).trim() }
                                    .replace(Regex("\\s+"), " ").trim()
                            }.filter { it.isNotEmpty() }
                            if (cells.isNotEmpty()) {
                                if (sb.isNotEmpty()) sb.append("\n\n")
                                sb.append(cells.joinToString(" | "))
                            }
                        }
                    }
                }
            }

            val chapters = splitMarkedHeadingsIntoChapters(sb.toString(), title)
            ParsedExtendedDocument(
                title = title.take(200),
                author = author.take(160),
                collectionTag = "Documentos",
                chapters = chapters
            )
        }
    }

    private fun detectDocxHeadingLevel(pEl: Element): Int? {
        val pPr = firstChildByLocalName(pEl, "pPr") ?: return null
        val pStyle = firstChildByLocalName(pPr, "pStyle") ?: return null
        val valAttr = pStyle.getAttribute("w:val").ifBlank { pStyle.getAttribute("val") }.lowercase(Locale.ROOT)
        return when {
            valAttr.contains("title") || valAttr == "heading1" || valAttr == "ttulo1" || valAttr == "titulo1" || valAttr == "1" -> 1
            valAttr == "heading2" || valAttr == "ttulo2" || valAttr == "titulo2" || valAttr == "2" -> 2
            valAttr == "heading3" || valAttr == "ttulo3" || valAttr == "titulo3" || valAttr == "3" -> 3
            valAttr.startsWith("heading") -> 2
            else -> null
        }
    }

    private fun extractDocxParagraphText(pEl: Element): String {
        val sb = StringBuilder()
        fun walk(node: Node) {
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                when (localNameOf(el)) {
                    "t" -> sb.append(el.textContent)
                    "tab" -> sb.append(" ")
                    "br", "cr" -> sb.append("\n")
                    else -> {
                        val children = el.childNodes
                        for (i in 0 until children.length) walk(children.item(i))
                    }
                }
            }
        }
        walk(pEl)
        return sb.toString().replace(Regex("[ \\t]+"), " ").replace(Regex(" ?\\n ?"), "\n")
    }

    fun parseOdt(file: File, fallbackTitle: String): ParsedExtendedDocument {
        return ZipFile(file).use { zip ->
            val contentEntry = zip.getEntry("content.xml")
                ?: error("Arquivo ODT inválido (content.xml ausente).")
            val docXml = safeDocumentBuilder().parse(ByteArrayInputStream(readZipEntryLimited(zip, contentEntry)))

            var title = fallbackTitle
            var author = "Documento ODT"
            zip.getEntry("meta.xml")?.let { metaEntry ->
                runCatching {
                    val metaDoc = safeDocumentBuilder().parse(ByteArrayInputStream(readZipEntryLimited(zip, metaEntry)))
                    val metaRoot = firstChildByLocalName(metaDoc.documentElement, "meta") ?: metaDoc.documentElement
                    val dcTitle = childTextByLocalName(metaRoot, "title")
                    val creator = childTextByLocalName(metaRoot, "initial-creator").ifBlank { childTextByLocalName(metaRoot, "creator") }
                    if (dcTitle.isNotBlank()) title = dcTitle
                    if (creator.isNotBlank()) author = creator
                }
            }

            val officeBody = firstChildByLocalName(docXml.documentElement, "body")
            val textRoot = firstChildByLocalName(officeBody, "text") ?: docXml.documentElement
            val sb = StringBuilder()

            fun walkOdt(container: Element) {
                val children = container.childNodes
                for (i in 0 until children.length) {
                    val el = children.item(i) as? Element ?: continue
                    when (localNameOf(el)) {
                        "h" -> {
                            val lvl = el.getAttribute("text:outline-level").toIntOrNull()?.coerceIn(1, 3) ?: 2
                            val txt = extractOdtInlineText(el).trim()
                            if (txt.isNotEmpty()) {
                                if (sb.isNotEmpty()) sb.append("\n\n")
                                sb.append("[[GLOW_H$lvl]]$txt[[/GLOW_H]]")
                            }
                        }
                        "p" -> {
                            val txt = extractOdtInlineText(el).trim()
                            if (txt.isNotEmpty()) {
                                if (sb.isNotEmpty()) sb.append("\n\n")
                                sb.append(txt)
                            }
                        }
                        "list", "list-item", "section" -> walkOdt(el)
                    }
                }
            }
            walkOdt(textRoot)

            ParsedExtendedDocument(
                title = title.take(200),
                author = author.take(160),
                collectionTag = "Documentos",
                chapters = splitMarkedHeadingsIntoChapters(sb.toString(), title)
            )
        }
    }

    private fun extractOdtInlineText(node: Node): String {
        val sb = StringBuilder()
        fun walk(n: Node) {
            when (n.nodeType) {
                Node.TEXT_NODE -> sb.append(n.textContent)
                Node.ELEMENT_NODE -> {
                    val el = n as Element
                    when (localNameOf(el)) {
                        "s" -> {
                            val c = el.getAttribute("text:c").toIntOrNull()?.coerceIn(1, 10) ?: 1
                            repeat(c) { sb.append(' ') }
                        }
                        "tab" -> sb.append(' ')
                        "line-break" -> sb.append('\n')
                        else -> {
                            val ch = el.childNodes
                            for (i in 0 until ch.length) walk(ch.item(i))
                        }
                    }
                }
            }
        }
        walk(node)
        return sb.toString().replace(Regex("[ \\t]+"), " ")
    }

    fun parseRtf(rawBytes: ByteArray, fallbackTitle: String): ParsedExtendedDocument {
        val text = String(rawBytes, Charsets.ISO_8859_1)
        val out = StringBuilder(text.length / 2)
        val skipDestinations = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "footer", "headerl", "headerr", "footerl", "footerr", "listtable", "listoverridetable", "revtbl", "rsidtbl", "generator", "xmlnstbl", "mmathPr")

        data class RtfState(val skip: Boolean, val uc: Int)
        val stack = ArrayDeque<RtfState>()
        var skip = false
        var uc = 1
        var i = 0
        val len = text.length

        while (i < len) {
            val c = text[i]
            when (c) {
                '{' -> {
                    stack.addLast(RtfState(skip, uc))
                    i++
                }
                '}' -> {
                    if (stack.isNotEmpty()) {
                        val st = stack.removeLast()
                        skip = st.skip
                        uc = st.uc
                    }
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= len) break
                    val next = text[i]
                    when (next) {
                        '*' -> {
                            skip = true
                            i++
                        }
                        '\\', '{', '}' -> {
                            if (!skip) out.append(next)
                            i++
                        }
                        '\n', '\r' -> {
                            if (!skip) out.append('\n')
                            i++
                        }
                        '~' -> {
                            if (!skip) out.append(' ')
                            i++
                        }
                        '\'' -> {
                            if (i + 2 < len) {
                                val hex = text.substring(i + 1, i + 3)
                                val byteVal = hex.toIntOrNull(16)
                                if (byteVal != null && !skip) {
                                    out.append(String(byteArrayOf(byteVal.toByte()), WINDOWS_1252))
                                }
                                i += 3
                            } else {
                                i++
                            }
                        }
                        '-', '_' -> {
                            if (!skip && next == '_') out.append('-')
                            i++
                        }
                        else -> {
                            val wordStart = i
                            while (i < len && text[i].isLetter()) i++
                            val word = text.substring(wordStart, i)
                            val numStart = i
                            if (i < len && (text[i] == '-' || text[i].isDigit())) {
                                i++
                                while (i < len && text[i].isDigit()) i++
                            }
                            val numStr = if (i > numStart) text.substring(numStart, i) else null
                            if (i < len && text[i] == ' ') i++

                            if (word in skipDestinations) {
                                skip = true
                            } else if (!skip) {
                                when (word) {
                                    "par", "pard" -> if (word == "par") out.append("\n\n")
                                    "line" -> out.append('\n')
                                    "tab" -> out.append(' ')
                                    "emdash" -> out.append('—')
                                    "endash" -> out.append('–')
                                    "lquote" -> out.append('‘')
                                    "rquote" -> out.append('’')
                                    "ldblquote" -> out.append('“')
                                    "rdblquote" -> out.append('”')
                                    "bullet" -> out.append('•')
                                    "uc" -> uc = numStr?.toIntOrNull()?.coerceIn(0, 6) ?: 1
                                    "u" -> {
                                        val code = numStr?.toIntOrNull()
                                        if (code != null) {
                                            val cp = if (code < 0) code + 65536 else code
                                            out.append(cp.toChar())
                                            // skip fallback chars
                                            var skipped = 0
                                            while (skipped < uc && i < len) {
                                                if (text[i] == '\\' && i + 3 < len && text[i + 1] == '\'') {
                                                    i += 4
                                                } else if (text[i] == '{' || text[i] == '}') {
                                                    break
                                                } else {
                                                    i++
                                                }
                                                skipped++
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (!skip) out.append(c)
                    i++
                }
            }
        }

        val cleaned = out.toString()
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        val chapters = chunkPlainTextIntoChapters(cleaned.ifBlank { "Arquivo RTF sem texto legível." }, fallbackTitle)
        return ParsedExtendedDocument(
            title = fallbackTitle.take(200),
            author = "Documento RTF",
            collectionTag = "Documentos",
            chapters = chapters
        )
    }

    fun parseCbz(
        file: File,
        bookId: String,
        mediaDir: File,
        coversDir: File,
        fallbackTitle: String
    ): ParsedExtendedDocument {
        mediaDir.mkdirs()
        coversDir.mkdirs()
        val chapters = mutableListOf<ParsedExtendedChapter>()
        var coverPath: String? = null

        ZipFile(file).use { zip ->
            val imageEntries = zip.entries().asSequence()
                .filter { entry ->
                    !entry.isDirectory &&
                        !entry.name.startsWith("__MACOSX") &&
                        entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in IMAGE_EXTENSIONS
                }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
                .take(MAX_CBZ_PAGES)
                .toList()

            imageEntries.forEachIndexed { idx, entry ->
                val ext = entry.name.substringAfterLast('.', "jpg").lowercase(Locale.ROOT)
                val outFile = File(mediaDir, "page_${String.format(Locale.US, "%04d", idx + 1)}.$ext")
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var copied = 0L
                        while (copied < MAX_ENTRY_BYTES) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            copied += n
                        }
                    }
                }
                if (idx == 0) {
                    val cFile = File(coversDir, "${bookId}_cbz.$ext")
                    runCatching {
                        outFile.copyTo(cFile, overwrite = true)
                        coverPath = cFile.absolutePath
                    }
                }
                val label = "Página ${idx + 1}"
                val block = ChapterMediaBlock(
                    id = "${bookId}_cbz_$idx",
                    type = ChapterMediaType.IMAGE,
                    anchorCharStart = 0,
                    anchorCharEnd = 0,
                    localImagePath = outFile.absolutePath,
                    caption = label,
                    altText = label
                )
                chapters.add(
                    ParsedExtendedChapter(
                        title = label,
                        contentText = "",
                        mediaBlocks = listOf(block)
                    )
                )
            }
        }

        return ParsedExtendedDocument(
            title = fallbackTitle.take(200),
            author = "Quadrinho CBZ",
            collectionTag = "Quadrinhos",
            chapters = chapters.ifEmpty {
                listOf(ParsedExtendedChapter("Página 1", "Nenhuma imagem encontrada no arquivo CBZ."))
            },
            coverImagePath = coverPath
        )
    }

    fun naturalCompare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val la = a.lowercase(Locale.ROOT)
        val lb = b.lowercase(Locale.ROOT)
        while (ia < la.length && ib < lb.length) {
            val ca = la[ia]
            val cb = lb[ib]
            if (ca.isDigit() && cb.isDigit()) {
                val sa = ia
                val sb = ib
                while (ia < la.length && la[ia].isDigit()) ia++
                while (ib < lb.length && lb[ib].isDigit()) ib++
                val na = la.substring(sa, ia).trimStart('0').ifEmpty { "0" }
                val nb = lb.substring(sb, ib).trimStart('0').ifEmpty { "0" }
                if (na.length != nb.length) return na.length - nb.length
                val cmp = na.compareTo(nb)
                if (cmp != 0) return cmp
            } else {
                if (ca != cb) return ca - cb
                ia++
                ib++
            }
        }
        return la.length - lb.length
    }

    private fun splitMarkedHeadingsIntoChapters(raw: String, fallbackTitle: String): List<ParsedExtendedChapter> {
        val markerRegex = Regex("\\[\\[GLOW_H([1-3])\\]\\](.*?)\\[\\[/GLOW_H\\]\\]")
        val chapters = mutableListOf<ParsedExtendedChapter>()
        var currentTitle = ""
        val currentSb = StringBuilder()
        var currentHeadings = mutableListOf<ChapterHeading>()

        fun flush() {
            val body = currentSb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
            if (body.isNotEmpty()) {
                val t = currentTitle.ifBlank { if (chapters.isEmpty()) fallbackTitle else "Seção ${chapters.size + 1}" }
                chapters.add(ParsedExtendedChapter(t.take(140), body, currentHeadings))
            }
            currentSb.setLength(0)
            currentHeadings = mutableListOf()
        }

        raw.split("\n\n").forEach { block ->
            val trimmed = block.trim()
            if (trimmed.isEmpty()) return@forEach
            val hm = markerRegex.matchEntire(trimmed)
            if (hm != null) {
                val lvl = hm.groupValues[1].toIntOrNull() ?: 2
                val heading = hm.groupValues[2].trim()
                if (lvl <= 2 && currentSb.length >= 250) {
                    flush()
                    currentTitle = heading
                } else {
                    if (currentTitle.isEmpty() && lvl <= 2) currentTitle = heading
                    if (currentSb.isNotEmpty()) currentSb.append("\n\n")
                    currentHeadings.add(ChapterHeading(heading.take(120), currentSb.length, lvl))
                    currentSb.append(heading)
                }
            } else {
                val cleaned = markerRegex.replace(trimmed) { it.groupValues[2].trim() }
                if (currentSb.isNotEmpty()) currentSb.append("\n\n")
                currentSb.append(cleaned)
            }
        }
        flush()

        if (chapters.size == 1 && chapters[0].contentText.length > 24_000) {
            return chunkPlainTextIntoChapters(chapters[0].contentText, chapters[0].title)
        }
        return chapters.ifEmpty {
            listOf(ParsedExtendedChapter(fallbackTitle.take(140), "Documento sem texto legível."))
        }
    }

    private fun chunkPlainTextIntoChapters(text: String, fallbackTitle: String, maxChars: Int = 14_000): List<ParsedExtendedChapter> {
        if (text.length <= maxChars) {
            return listOf(ParsedExtendedChapter(fallbackTitle.take(140), text))
        }
        val out = mutableListOf<ParsedExtendedChapter>()
        var offset = 0
        while (offset < text.length && out.size < 1500) {
            var end = (offset + maxChars).coerceAtMost(text.length)
            if (end < text.length) {
                val breakIdx = text.lastIndexOf("\n\n", startIndex = end)
                if (breakIdx > offset + 2000) end = breakIdx + 2
            }
            val chunk = text.substring(offset, end).trim()
            if (chunk.isNotEmpty()) {
                out.add(ParsedExtendedChapter("Parte ${out.size + 1}", chunk))
            }
            offset = end
        }
        return out
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace(Regex("&#x([0-9a-fA-F]+);")) { m ->
                m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
            }
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
    }

    private fun safeDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        isExpandEntityReferences = false
    }.newDocumentBuilder()

    private fun localNameOf(el: Element): String =
        (el.localName ?: el.tagName.substringAfter(':')).lowercase(Locale.ROOT)

    private fun firstChildByLocalName(parent: Node?, name: String): Element? {
        if (parent == null) return null
        val target = name.lowercase(Locale.ROOT)
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i) as? Element ?: continue
            if (localNameOf(n) == target) return n
        }
        return null
    }

    private fun childElementsByLocalName(parent: Node?, name: String): List<Element> {
        if (parent == null) return emptyList()
        val target = name.lowercase(Locale.ROOT)
        val out = mutableListOf<Element>()
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i) as? Element ?: continue
            if (localNameOf(n) == target) out.add(n)
        }
        return out
    }

    private fun childTextByLocalName(parent: Node?, name: String): String =
        firstChildByLocalName(parent, name)?.textContent?.replace(Regex("\\s+"), " ")?.trim().orEmpty()

    private fun detectXmlCharset(bytes: ByteArray): Charset {
        val header = String(bytes.copyOf(minOf(bytes.size, 256)), Charsets.ISO_8859_1)
        val enc = Regex("encoding=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)
        if (!enc.isNullOrBlank()) {
            return runCatching { Charset.forName(enc) }.getOrDefault(Charsets.UTF_8)
        }
        return Charsets.UTF_8
    }

    private fun isZipHeader(file: File): Boolean = runCatching {
        file.inputStream().use {
            val b = ByteArray(2)
            it.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()
        }
    }.getOrDefault(false)

    private fun readZipEntryLimited(zip: ZipFile, entry: java.util.zip.ZipEntry): ByteArray {
        val out = ByteArrayOutputStream()
        zip.getInputStream(entry).use { input ->
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (total < MAX_ENTRY_BYTES) {
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                total += n
            }
        }
        return out.toByteArray()
    }

    private fun decodeBase64Pure(input: String): ByteArray? = runCatching {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val clean = input.filter { it != '=' && it !in "\r\n \t" }
        val out = ByteArrayOutputStream((clean.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            val idx = alphabet.indexOf(ch)
            if (idx < 0) continue
            buffer = (buffer shl 6) or idx
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        out.toByteArray()
    }.getOrNull()
}
