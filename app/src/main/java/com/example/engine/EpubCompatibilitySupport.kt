package com.example.engine

import com.example.data.local.ChapterEntity
import com.example.data.local.ChapterHeading
import com.example.data.local.ChapterMediaBlock
import com.example.data.local.encodeChapterHeadingsJson
import com.example.data.local.encodeChapterMediaBlocksJson
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.StringReader
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

internal data class RobustOpfMetadata(
    val title: String,
    val author: String,
    val spineHrefs: List<String>,
    val spineImageHrefs: Set<String>,
    val coverHref: String?,
    val tocNcxHref: String?,
    val navHref: String?,
    val generatorHint: String,
    val isPrePaginated: Boolean
)

internal data class EpubTocEntry(
    val zipPath: String,
    val fragmentId: String?,
    val label: String
)

internal data class ParsedEpubPageRaw(
    val spineIndex: Int,
    val zipPath: String,
    val pageTitle: String,
    val tocTitle: String?,
    val text: String,
    val headings: List<ChapterHeading>,
    val mediaBlocks: List<ChapterMediaBlock>
)

internal class EpubArchiveAdapter private constructor(
    private val zipFile: ZipFile?,
    private val inMemoryEntries: Map<String, ByteArray>?,
    private val extractedTempDir: File? = null,
    private val extractedFilesByEntry: Map<String, File>? = null
) : Closeable {

    val allPaths: List<String>
    private val exactMap = HashMap<String, String>()
    private val lowerMap = HashMap<String, String>()
    private val decodedLowerMap = HashMap<String, String>()
    private val baseLowerMap = HashMap<String, String>()

    init {
        val rawNames = when {
            zipFile != null -> zipFile.entries().asSequence()
                .filter { !it.isDirectory }
                .map { it.name }
                .toList()
            extractedFilesByEntry != null -> extractedFilesByEntry.keys.toList()
            else -> inMemoryEntries?.keys?.toList().orEmpty()
        }
        val normalizedNames = ArrayList<String>(rawNames.size)
        for (raw in rawNames) {
            val slashNorm = normalizeZipPathStatic(raw)
            normalizedNames.add(slashNorm)
            exactMap.putIfAbsent(raw, raw)
            exactMap.putIfAbsent(slashNorm, raw)
            lowerMap.putIfAbsent(raw.lowercase(), raw)
            lowerMap.putIfAbsent(slashNorm.lowercase(), raw)
            val decodedLower = normalizeZipPathStatic(urlDecodeSafe(raw)).lowercase()
            decodedLowerMap.putIfAbsent(decodedLower, raw)
            val baseLower = slashNorm.substringAfterLast('/').lowercase()
            if (baseLower.isNotBlank()) {
                baseLowerMap.putIfAbsent(baseLower, raw)
            }
            val decodedBaseLower = decodedLower.substringAfterLast('/')
            if (decodedBaseLower.isNotBlank()) {
                baseLowerMap.putIfAbsent(decodedBaseLower, raw)
            }
        }
        allPaths = normalizedNames
    }

    fun resolveActualPath(rawRelPath: String): String? {
        val noFrag = rawRelPath.substringBefore('#').substringBefore('?').trim()
        if (noFrag.isEmpty()) return null
        val norm = normalizeZipPathStatic(noFrag)
        val decodedNorm = normalizeZipPathStatic(urlDecodeSafe(noFrag))
        val normLow = norm.lowercase()
        val decodedLow = decodedNorm.lowercase()

        exactMap[noFrag]?.let { return it }
        exactMap[norm]?.let { return it }
        exactMap[decodedNorm]?.let { return it }
        lowerMap[noFrag.lowercase()]?.let { return it }
        lowerMap[normLow]?.let { return it }
        decodedLowerMap[normLow]?.let { return it }
        decodedLowerMap[decodedLow]?.let { return it }

        val suffix = "/${normLow.trimStart('/')}"
        allPaths.firstOrNull { "/${it.lowercase()}".endsWith(suffix) }?.let { matched ->
            return exactMap[matched] ?: matched
        }
        val decodedSuffix = "/${decodedLow.trimStart('/')}"
        allPaths.firstOrNull { "/${urlDecodeSafe(it).lowercase()}".endsWith(decodedSuffix) }?.let { matched ->
            return exactMap[matched] ?: matched
        }

        val baseLow = decodedLow.substringAfterLast('/')
        if (baseLow.isNotBlank()) {
            baseLowerMap[baseLow]?.let { return it }
        }
        return null
    }

    fun readBytes(rawRelPath: String, maxBytes: Long = 24L * 1024L * 1024L): ByteArray? {
        val actualKey = resolveActualPath(rawRelPath) ?: return null
        if (extractedFilesByEntry != null) {
            val f = extractedFilesByEntry[actualKey] ?: return null
            if (!f.exists() || f.length() > maxBytes) return null
            return runCatching { f.readBytes() }.getOrNull()
        }
        if (inMemoryEntries != null) {
            return inMemoryEntries[actualKey]?.takeIf { it.size.toLong() <= maxBytes }
        }
        val zf = zipFile ?: return null
        val entry: ZipEntry = runCatching { zf.getEntry(actualKey) }.getOrNull() ?: return null
        if (entry.size > maxBytes) return null
        return runCatching {
            zf.getInputStream(entry).use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return@runCatching null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    fun readText(rawRelPath: String, maxBytes: Long = 32L * 1024L * 1024L): String {
        val bytes = readBytes(rawRelPath, maxBytes) ?: return ""
        return decodeXmlOrHtmlBytes(bytes)
    }

    fun entrySizeHint(rawPath: String): Long {
        val actual = resolveActualPath(rawPath) ?: return 0L
        if (extractedFilesByEntry != null) return extractedFilesByEntry[actual]?.length() ?: 0L
        if (inMemoryEntries != null) return inMemoryEntries[actual]?.size?.toLong() ?: 0L
        return runCatching { zipFile?.getEntry(actual)?.size ?: 0L }.getOrDefault(0L)
    }

    override fun close() {
        runCatching { zipFile?.close() }
        runCatching { extractedTempDir?.deleteRecursively() }
    }

    companion object {
        fun open(epubFile: File): EpubArchiveAdapter {
            val zfResult = runCatching { ZipFile(epubFile) }
            if (zfResult.isSuccess) {
                return EpubArchiveAdapter(zfResult.getOrNull(), null)
            }
            // Fallback for malformed ZIP central directories: stream into a scoped temp folder on disk (<64 KB RAM)
            val tempRootParent = epubFile.parentFile ?: runCatching { File(System.getProperty("java.io.tmpdir") ?: ".") }.getOrNull()
            val tempDir = tempRootParent?.let { File(it, ".epub_tmp_${System.nanoTime()}").apply { mkdirs() } }
            if (tempDir != null && tempDir.exists() && tempDir.isDirectory) {
                val canonicalRoot = runCatching { tempDir.canonicalPath }.getOrNull()
                val diskEntries = LinkedHashMap<String, File>()
                val maxEntries = 5000
                val maxSingleEntryBytes = 12L * 1024L * 1024L
                var entryIdx = 0
                val diskOk = runCatching {
                    ZipInputStream(BufferedInputStream(FileInputStream(epubFile), 16 * 1024)).use { zis ->
                        val buf = ByteArray(16 * 1024)
                        while (entryIdx < maxEntries) {
                            val entry = runCatching { zis.nextEntry }.getOrNull() ?: break
                            if (!entry.isDirectory && entry.name.isNotBlank()) {
                                val norm = normalizeZipPathStatic(entry.name)
                                if (norm.isNotBlank() && !norm.startsWith("..")) {
                                    val dest = File(tempDir, "e_${entryIdx++}")
                                    val destCanonical = runCatching { dest.canonicalPath }.getOrNull()
                                    if (canonicalRoot != null && destCanonical != null && destCanonical.startsWith(canonicalRoot)) {
                                        var written = 0L
                                        var overflow = false
                                        dest.outputStream().buffered(8192).use { out ->
                                            while (true) {
                                                val read = zis.read(buf)
                                                if (read <= 0) break
                                                written += read
                                                if (written > maxSingleEntryBytes) {
                                                    overflow = true
                                                    break
                                                }
                                                out.write(buf, 0, read)
                                            }
                                        }
                                        if (!overflow && written > 0L) {
                                            diskEntries[entry.name] = dest
                                        } else {
                                            runCatching { dest.delete() }
                                        }
                                    }
                                }
                            }
                            runCatching { zis.closeEntry() }
                        }
                    }
                    true
                }.getOrDefault(false)
                if (diskOk && diskEntries.isNotEmpty()) {
                    return EpubArchiveAdapter(
                        zipFile = null,
                        inMemoryEntries = null,
                        extractedTempDir = tempDir,
                        extractedFilesByEntry = diskEntries
                    )
                }
                runCatching { tempDir.deleteRecursively() }
            }

            // Last-resort strictly capped in-memory fallback (max 12 MB total) for tiny archives
            val map = LinkedHashMap<String, ByteArray>()
            val maxTotalBytes = 12L * 1024L * 1024L
            var totalBytes = 0L
            runCatching {
                ZipInputStream(BufferedInputStream(FileInputStream(epubFile))).use { zis ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val entry = runCatching { zis.nextEntry }.getOrNull() ?: break
                        if (!entry.isDirectory && entry.name.isNotBlank()) {
                            val out = ByteArrayOutputStream()
                            var entryTotal = 0L
                            var overflow = false
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                entryTotal += read
                                if (entryTotal > 6L * 1024L * 1024L || totalBytes + entryTotal > maxTotalBytes) {
                                    overflow = true
                                    break
                                }
                                out.write(buf, 0, read)
                            }
                            if (!overflow) {
                                val arr = out.toByteArray()
                                totalBytes += arr.size
                                map[entry.name] = arr
                            }
                        }
                        runCatching { zis.closeEntry() }
                    }
                }
            }
            return EpubArchiveAdapter(null, map)
        }
    }
}

internal fun urlDecodeSafe(raw: String): String {
    if ('%' !in raw) return raw
    return runCatching {
        URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
    }.getOrDefault(raw)
}

internal fun normalizeZipPathStatic(path: String): String {
    val unified = path.replace('\\', '/').substringBefore('#').substringBefore('?')
    val parts = unified.split('/').filter { it.isNotEmpty() && it != "." }
    val stack = ArrayList<String>(parts.size)
    for (p in parts) {
        if (p == "..") {
            if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        } else {
            stack.add(p)
        }
    }
    return stack.joinToString("/")
}

internal fun decodeXmlOrHtmlBytes(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
        return bytes.copyOfRange(3, bytes.size).toString(Charsets.UTF_8)
    }
    if (bytes.size >= 2) {
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16LE)
        }
        if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16BE)
        }
    }

    val headerAscii = bytes.copyOfRange(0, minOf(bytes.size, 1024)).toString(Charsets.ISO_8859_1)
    val declaredCharset = Regex(
        """(?:encoding|charset)\s*=\s*["']?\s*([A-Za-z0-9_.\-]+)""",
        RegexOption.IGNORE_CASE
    ).find(headerAscii)?.groupValues?.getOrNull(1)?.trim()

    if (!declaredCharset.isNullOrBlank() &&
        !declaredCharset.equals("utf-8", ignoreCase = true) &&
        !declaredCharset.equals("utf8", ignoreCase = true)
    ) {
        val resolved = runCatching { Charset.forName(declaredCharset) }.getOrNull()
        if (resolved != null) {
            return bytes.toString(resolved).removePrefix("\uFEFF")
        }
    }

    val utf8 = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
    val replacementCount = utf8.count { it == '\uFFFD' }
    if (replacementCount > maxOf(2, utf8.length / 80)) {
        val win1252 = runCatching { Charset.forName("windows-1252") }.getOrNull() ?: Charsets.ISO_8859_1
        return bytes.toString(win1252).removePrefix("\uFEFF")
    }
    return utf8
}

internal fun parseContainerOpfPathRobust(xml: String): String? {
    val clean = xml.removePrefix("\uFEFF").trim()
    if (clean.isEmpty()) return null
    val pullRes = runCatching {
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(clean))
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.equals("rootfile", ignoreCase = true)) {
                val path = parser.getAttributeValue(null, "full-path")
                if (!path.isNullOrBlank()) return@runCatching path.trim()
            }
            event = parser.next()
        }
        null
    }.getOrNull()
    if (!pullRes.isNullOrBlank()) return urlDecodeSafe(pullRes)

    val regexMatch = Regex(
        """<rootfile\b[^>]*\bfull-path\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    ).find(clean)?.groupValues?.getOrNull(1)?.trim()
    return regexMatch?.takeIf { it.isNotBlank() }?.let { urlDecodeSafe(it) }
}

private val DOC_ITEM_EXTENSIONS = setOf("html", "xhtml", "htm", "xht", "xml", "svg")
private val IMAGE_ITEM_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

internal fun parseOpfMetadataRobust(xml: String): RobustOpfMetadata {
    val clean = xml.removePrefix("\uFEFF").trim()
    var title = ""
    var author = ""
    var coverMetaId: String? = null
    var coverHref: String? = null
    var tocAttrId: String? = null
    var tocNcxHref: String? = null
    var navHref: String? = null
    val generatorTokens = StringBuilder()
    var isPrePaginated = false

    val docManifest = LinkedHashMap<String, String>()
    val imgManifest = LinkedHashMap<String, String>()
    val allManifestHrefs = LinkedHashMap<String, String>()
    val allManifestMediaTypes = LinkedHashMap<String, String>()
    val spineIds = ArrayList<String>()

    fun recordManifestItem(id: String, rawHref: String, mediaType: String, properties: String) {
        val cleanHref = urlDecodeSafe(rawHref.trim())
        val pathOnly = cleanHref.substringBefore('#').substringBefore('?')
        val ext = pathOnly.substringAfterLast('.', "").lowercase()
        allManifestHrefs[id] = cleanHref
        allManifestMediaTypes[id] = mediaType.lowercase()

        if (properties.contains("nav", ignoreCase = true)) {
            navHref = cleanHref
        }
        if (mediaType.contains("dtbncx", ignoreCase = true) || ext == "ncx") {
            tocNcxHref = cleanHref
        }
        if (properties.contains("cover-image", ignoreCase = true) ||
            (mediaType.startsWith("image/", ignoreCase = true) && id.contains("cover", ignoreCase = true))
        ) {
            coverHref = cleanHref
        }

        val isNcx = mediaType.contains("dtbncx", ignoreCase = true) || ext == "ncx"
        val isNavOnly = properties.contains("nav", ignoreCase = true) &&
            pathOnly.lowercase().let { it.endsWith("nav.xhtml") || it.endsWith("toc.xhtml") }
        val isDocType = !isNcx && !isNavOnly && (
            mediaType.contains("html", ignoreCase = true) ||
                mediaType.contains("xhtml", ignoreCase = true) ||
                mediaType.contains("svg+xml", ignoreCase = true) ||
                (mediaType.contains("xml", ignoreCase = true) && ext !in setOf("opf", "ncx")) ||
                ext in DOC_ITEM_EXTENSIONS
            )
        val isImgType = mediaType.startsWith("image/", ignoreCase = true) && ext in IMAGE_ITEM_EXTENSIONS

        if (isDocType) {
            docManifest[id] = cleanHref
        } else if (isImgType || ext in IMAGE_ITEM_EXTENSIONS) {
            imgManifest[id] = cleanHref
        }
    }

    val pullOk = runCatching {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        val parser = factory.newPullParser()
        parser.setInput(StringReader(clean))
        var event = parser.eventType
        var currentTag = ""
        var currentMetaProp = ""
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name.lowercase()
                    when (currentTag) {
                        "spine" -> {
                            tocAttrId = parser.getAttributeValue(null, "toc")?.takeIf { it.isNotBlank() }
                        }
                        "meta" -> {
                            val metaName = parser.getAttributeValue(null, "name").orEmpty()
                            val metaContent = parser.getAttributeValue(null, "content").orEmpty()
                            val metaProp = parser.getAttributeValue(null, "property").orEmpty()
                            currentMetaProp = metaProp.lowercase()
                            if (metaName.equals("cover", ignoreCase = true) && metaContent.isNotBlank()) {
                                coverMetaId = metaContent
                            }
                            if (metaName.equals("generator", ignoreCase = true) ||
                                metaName.contains("producer", ignoreCase = true) ||
                                metaName.contains("creator", ignoreCase = true)
                            ) {
                                generatorTokens.append(' ').append(metaContent)
                            }
                            if (metaProp.contains("rendition:layout", ignoreCase = true) &&
                                metaContent.contains("pre-paginated", ignoreCase = true)
                            ) {
                                isPrePaginated = true
                            }
                        }
                        "item" -> {
                            val id = parser.getAttributeValue(null, "id").orEmpty()
                            val href = parser.getAttributeValue(null, "href").orEmpty()
                            val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                            val properties = parser.getAttributeValue(null, "properties").orEmpty()
                            if (id.isNotBlank() && href.isNotBlank()) {
                                recordManifestItem(id, href, mediaType, properties)
                            }
                        }
                        "itemref" -> {
                            val idref = parser.getAttributeValue(null, "idref")
                            if (!idref.isNullOrBlank()) spineIds.add(idref)
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotBlank()) {
                        if (currentTag == "title" && title.isBlank()) title = text
                        if (currentTag == "creator" && author.isBlank()) author = text
                        if (currentTag == "contributor" || currentTag == "publisher" || currentTag == "source" || currentTag == "description") {
                            generatorTokens.append(' ').append(text)
                        }
                        if (currentTag == "meta" && currentMetaProp.contains("rendition:layout") &&
                            text.contains("pre-paginated", ignoreCase = true)
                        ) {
                            isPrePaginated = true
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    currentTag = ""
                    currentMetaProp = ""
                }
            }
            event = parser.next()
        }
    }.isSuccess

    if (!pullOk || (docManifest.isEmpty() && imgManifest.isEmpty())) {
        // Regex recovery for malformed XML (unescaped & or broken closing tags from online converters)
        if (title.isBlank()) {
            title = Regex("""<(?:dc:)?title\b[^>]*>([^<]+)</(?:dc:)?title>""", RegexOption.IGNORE_CASE)
                .find(clean)?.groupValues?.getOrNull(1)?.let { DocumentConversionEngine.decodeHtmlEntitiesStatic(it).trim() }.orEmpty()
        }
        if (author.isBlank()) {
            author = Regex("""<(?:dc:)?creator\b[^>]*>([^<]+)</(?:dc:)?creator>""", RegexOption.IGNORE_CASE)
                .find(clean)?.groupValues?.getOrNull(1)?.let { DocumentConversionEngine.decodeHtmlEntitiesStatic(it).trim() }.orEmpty()
        }
        val itemRegex = Regex("""<item\b([^>]+)/?>""", RegexOption.IGNORE_CASE)
        for (m in itemRegex.findAll(clean)) {
            val attrs = m.groupValues[1]
            val id = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1).orEmpty()
            val href = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1).orEmpty()
            val mt = Regex("""\bmedia-type\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1).orEmpty()
            val props = Regex("""\bproperties\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1).orEmpty()
            if (id.isNotBlank() && href.isNotBlank()) {
                recordManifestItem(id, href, mt, props)
            }
        }
        if (spineIds.isEmpty()) {
            Regex("""<itemref\b[^>]*\bidref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(clean)
                .forEach { spineIds.add(it.groupValues[1]) }
        }
        if (coverMetaId == null) {
            coverMetaId = Regex("""<meta\b[^>]*\bname\s*=\s*["']cover["'][^>]*\bcontent\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(clean)?.groupValues?.getOrNull(1)
        }
    }

    if (coverHref == null && coverMetaId != null) {
        coverHref = allManifestHrefs[coverMetaId]
    }
    if (tocNcxHref == null && tocAttrId != null) {
        tocNcxHref = allManifestHrefs[tocAttrId]
    }
    if (!isPrePaginated && clean.contains("pre-paginated", ignoreCase = true)) {
        isPrePaginated = true
    }

    val spineHrefs = ArrayList<String>()
    val spineImageHrefs = LinkedHashSet<String>()
    for (idRef in spineIds) {
        val docHref = docManifest[idRef]
        if (docHref != null) {
            spineHrefs.add(docHref)
        } else {
            val imgHref = imgManifest[idRef]
            if (imgHref != null) {
                spineHrefs.add(imgHref)
                spineImageHrefs.add(imgHref)
            }
        }
    }
    if (spineHrefs.isEmpty() && docManifest.isNotEmpty()) {
        spineHrefs.addAll(docManifest.values)
    }

    return RobustOpfMetadata(
        title = DocumentConversionEngine.decodeHtmlEntitiesStatic(title).trim(),
        author = DocumentConversionEngine.decodeHtmlEntitiesStatic(author).trim(),
        spineHrefs = spineHrefs,
        spineImageHrefs = spineImageHrefs,
        coverHref = coverHref,
        tocNcxHref = tocNcxHref,
        navHref = navHref,
        generatorHint = generatorTokens.toString().lowercase(),
        isPrePaginated = isPrePaginated
    )
}

internal fun parseTocEntriesRobust(
    tocXml: String,
    tocDir: String,
    isNavHtml: Boolean
): List<EpubTocEntry> {
    if (tocXml.isBlank()) return emptyList()
    val out = ArrayList<EpubTocEntry>()
    val clean = tocXml.removePrefix("\uFEFF")

    if (!isNavHtml) {
        // 1) Try XmlPullParser first (handles huge/nested NCX safely without regex backtracking)
        val pullEntries = runCatching {
            val list = ArrayList<EpubTocEntry>()
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(clean))
            var event = parser.eventType
            val labelStack = ArrayDeque<StringBuilder>()
            val srcStack = ArrayDeque<String>()
            var inNavLabelText = false
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name?.lowercase().orEmpty()
                        if (tag == "navpoint") {
                            labelStack.addLast(StringBuilder())
                            srcStack.addLast("")
                        } else if (tag == "text" && labelStack.isNotEmpty()) {
                            inNavLabelText = true
                        } else if (tag == "content" && srcStack.isNotEmpty()) {
                            val src = parser.getAttributeValue(null, "src").orEmpty()
                            if (src.isNotBlank() && srcStack.last().isEmpty()) {
                                srcStack.removeLast()
                                srcStack.addLast(src)
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inNavLabelText && labelStack.isNotEmpty()) {
                            labelStack.last().append(parser.text.orEmpty())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name?.lowercase().orEmpty()
                        if (tag == "text") {
                            inNavLabelText = false
                        } else if (tag == "navpoint" && labelStack.isNotEmpty() && srcStack.isNotEmpty()) {
                            val labelRaw = labelStack.removeLast().toString()
                            val rawSrc = urlDecodeSafe(srcStack.removeLast().trim())
                            val label = DocumentConversionEngine.decodeHtmlEntitiesStatic(labelRaw)
                                .replace(Regex("\\s+"), " ").trim()
                            val pathPart = normalizeZipPathStatic(tocDir + rawSrc.substringBefore('#'))
                            val fragPart = rawSrc.substringAfter('#', "").takeIf { it.isNotBlank() }
                            if (label.isNotBlank() && pathPart.isNotBlank()) {
                                list.add(EpubTocEntry(zipPath = pathPart, fragmentId = fragPart, label = label.take(140)))
                            }
                        }
                    }
                }
                event = parser.next()
            }
            list
        }.getOrNull()
        if (!pullEntries.isNullOrEmpty()) {
            out.addAll(pullEntries)
        } else {
            // 2) Linear non-backtracking scanner for malformed NCX XML
            var cursor = 0
            val contentSrcRegex = Regex("""<content\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            val textOpenRegex = Regex("""<text\b[^>]*>""", RegexOption.IGNORE_CASE)
            while (cursor < clean.length && out.size < 4000) {
                val npStart = clean.indexOf("<navPoint", startIndex = cursor, ignoreCase = true)
                if (npStart < 0) break
                val npTagEnd = clean.indexOf('>', startIndex = npStart)
                if (npTagEnd < 0) break
                val nextNp = clean.indexOf("<navPoint", startIndex = npTagEnd + 1, ignoreCase = true)
                val npClose = clean.indexOf("</navPoint>", startIndex = npTagEnd + 1, ignoreCase = true)
                val sliceEnd = listOfNotNull(
                    nextNp.takeIf { it >= 0 },
                    npClose.takeIf { it >= 0 },
                    (npTagEnd + 4096).coerceAtMost(clean.length)
                ).minOrNull() ?: clean.length
                val chunk = clean.substring(npTagEnd + 1, sliceEnd)
                val srcMatch = contentSrcRegex.find(chunk)
                if (srcMatch != null) {
                    val labelOpen = textOpenRegex.find(chunk)
                    val labelRaw = if (labelOpen != null) {
                        val tStart = labelOpen.range.last + 1
                        val tClose = chunk.indexOf("</text>", startIndex = tStart, ignoreCase = true)
                        if (tClose > tStart) chunk.substring(tStart, tClose) else ""
                    } else ""
                    val label = DocumentConversionEngine.decodeHtmlEntitiesStatic(
                        labelRaw.replace(Regex("<[^>]+>"), " ")
                    ).replace(Regex("\\s+"), " ").trim()
                    val rawSrc = urlDecodeSafe(srcMatch.groupValues[1].trim())
                    val pathPart = normalizeZipPathStatic(tocDir + rawSrc.substringBefore('#'))
                    val fragPart = rawSrc.substringAfter('#', "").takeIf { it.isNotBlank() }
                    if (label.isNotBlank() && pathPart.isNotBlank()) {
                        out.add(EpubTocEntry(zipPath = pathPart, fragmentId = fragPart, label = label.take(140)))
                    }
                }
                cursor = (npTagEnd + 1).coerceAtLeast(cursor + 1)
            }
        }
    }

    if (out.isEmpty()) {
        // Bounded linear <a href="...">...</a> scan (zero backtracking regex)
        val hrefRegex = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        var cursor = 0
        while (cursor < clean.length && out.size < 4000) {
            val aStart = clean.indexOf("<a", startIndex = cursor, ignoreCase = true)
            if (aStart < 0) break
            val nextCh = clean.getOrNull(aStart + 2)
            if (nextCh != null && !nextCh.isWhitespace() && nextCh != '>') {
                cursor = aStart + 2
                continue
            }
            val aGt = clean.indexOf('>', startIndex = aStart)
            if (aGt < 0) break
            val aClose = clean.indexOf("</a>", startIndex = aGt + 1, ignoreCase = true)
            if (aClose < 0 || aClose - aGt > 2048) {
                cursor = aGt + 1
                continue
            }
            val openAttrs = clean.substring(aStart + 2, aGt)
            val rawHref = hrefRegex.find(openAttrs)?.groupValues?.getOrNull(1)?.trim()?.let { urlDecodeSafe(it) }.orEmpty()
            if (rawHref.isNotBlank() &&
                !rawHref.startsWith("http", ignoreCase = true) &&
                !rawHref.startsWith("mailto:", ignoreCase = true)
            ) {
                val inner = clean.substring(aGt + 1, aClose)
                val label = DocumentConversionEngine.decodeHtmlEntitiesStatic(
                    inner.replace(Regex("<[^>]+>"), " ")
                ).replace(Regex("\\s+"), " ").trim()
                val pathPart = normalizeZipPathStatic(tocDir + rawHref.substringBefore('#'))
                val fragPart = rawHref.substringAfter('#', "").takeIf { it.isNotBlank() }
                if (label.isNotBlank() && pathPart.isNotBlank()) {
                    out.add(EpubTocEntry(zipPath = pathPart, fragmentId = fragPart, label = label.take(140)))
                }
            }
            cursor = aClose + 4
        }
    }

    return out
}

internal fun isLikelyPdfConvertedEpub(
    opfMeta: RobustOpfMetadata,
    resolvedSpinePaths: List<String>,
    sampleHtmlSnippets: List<String>
): Boolean {
    if (opfMeta.isPrePaginated) return true
    if (opfMeta.spineImageHrefs.isNotEmpty()) return true
    val gen = opfMeta.generatorHint
    val pdfKeywords = listOf(
        "pdf", "calibre", "pdftohtml", "pdf2html", "abbyy", "finereader",
        "adobe", "ilovepdf", "convertio", "zamzar", "cloudconvert",
        "online2pdf", "poppler", "pymupdf", "mupdf", "ghostscript",
        "libreoffice", "acrobat", "foxit", "nitro", "pdftron"
    )
    if (pdfKeywords.any { it in gen }) return true

    val pageFileCount = resolvedSpinePaths.count { p ->
        val name = p.substringAfterLast('/').lowercase()
        Regex("""(?:page|pag|pagina|p|split|index_split|slide)[_\-]?\d+""").containsMatchIn(name)
    }
    if (resolvedSpinePaths.size >= 8 && pageFileCount >= resolvedSpinePaths.size / 2) return true

    val htmlJoined = sampleHtmlSnippets.joinToString("\n")
    if (htmlJoined.contains("pdf2html", ignoreCase = true) ||
        htmlJoined.contains("class=\"pf ", ignoreCase = true) ||
        htmlJoined.contains("class=\"pc ", ignoreCase = true) ||
        htmlJoined.contains("pdftohtml", ignoreCase = true) ||
        htmlJoined.contains("mbppagebreak", ignoreCase = true) ||
        Regex("""class\s*=\s*["'][^"']*\bft0?\d+\b""", RegexOption.IGNORE_CASE).containsMatchIn(htmlJoined)
    ) {
        return true
    }

    if (resolvedSpinePaths.size >= 20) {
        val avgHtmlSize = sampleHtmlSnippets.filter { it.isNotEmpty() }.map { it.length }.average()
        if (!avgHtmlSize.isNaN() && avgHtmlSize < 4500.0) return true
    }
    return false
}

internal fun normalizePdfConvertedHtmlPrePass(rawHtml: String): String {
    if (rawHtml.isEmpty()) return rawHtml
    var out = rawHtml
    // Drop pdf2htmlEX phantom glyph spacer spans (class="_ _0") that split words arbitrarily
    out = out.replace(
        Regex("""<span\b[^>]*class\s*=\s*["'][^"']*\b_\s+_\d+\b[^"']*["'][^>]*>\s*</span>""", RegexOption.IGNORE_CASE),
        " "
    )
    // Add line separators between SVG <text> blocks so SVG fixed-layout text pages remain readable
    if (out.contains("<svg", ignoreCase = true) && out.contains("<text", ignoreCase = true)) {
        out = out.replace(Regex("""</text>""", RegexOption.IGNORE_CASE), "</text>\n<br/>\n")
    }
    // Recover CSS background-image: url(...) on fixed-layout / scanned PDF pages with no <img>/<image>
    val hasDirectImg = Regex("""<(?:img|image)\b""", RegexOption.IGNORE_CASE).containsMatchIn(out)
    if (!hasDirectImg && out.contains("background-image", ignoreCase = true)) {
        val urls = Regex(
            """background-image\s*:\s*url\(\s*['"]?([^'")\s]+\.(?:jpg|jpeg|png|webp))['"]?\s*\)""",
            RegexOption.IGNORE_CASE
        ).findAll(out).map { it.groupValues[1] }.distinct().take(6).toList()
        if (urls.isNotEmpty()) {
            val injected = urls.joinToString("\n") { u -> "<img src=\"$u\" alt=\"Página do livro\"/>" }
            out = "$out\n$injected"
        }
    }
    return out
}

internal fun sliceHtmlByFragmentAnchors(
    rawHtml: String,
    anchors: List<EpubTocEntry>
): List<Pair<String, String>> {
    val distinctAnchors = anchors
        .filter { !it.fragmentId.isNullOrBlank() }
        .distinctBy { it.fragmentId }
    if (distinctAnchors.size < 2 || rawHtml.length < 18_000) return emptyList()

    // Single linear O(N) scan across id="..." / name="..." attributes instead of N regex scans over giant HTML
    val labelByFragLower = HashMap<String, String>(distinctAnchors.size)
    distinctAnchors.forEach { a ->
        val frag = a.fragmentId?.trim().orEmpty()
        if (frag.isNotEmpty()) labelByFragLower.putIfAbsent(frag.lowercase(), a.label)
    }

    val attrRegex = Regex("""\b(?:id|name)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    val offsets = ArrayList<Pair<Int, String>>(distinctAnchors.size)
    val matchedFrags = HashSet<String>()
    for (m in attrRegex.findAll(rawHtml)) {
        val valLower = m.groupValues[1].trim().lowercase()
        val label = labelByFragLower[valLower] ?: continue
        if (!matchedFrags.add(valLower)) continue
        val tagStart = rawHtml.lastIndexOf('<', startIndex = m.range.first).coerceAtLeast(0)
        offsets.add(tagStart to label)
        if (offsets.size >= distinctAnchors.size) break
    }
    if (offsets.size < 2) return emptyList()

    val sorted = offsets.sortedBy { it.first }
    val result = ArrayList<Pair<String, String>>(sorted.size + 1)
    if (sorted.first().first > 600) {
        val preamble = rawHtml.substring(0, sorted.first().first)
        if (preamble.replace(Regex("<[^>]+>"), "").trim().length > 80) {
            result.add("Abertura" to preamble)
        }
    }
    for (i in sorted.indices) {
        val start = sorted[i].first
        val end = if (i + 1 < sorted.size) sorted[i + 1].first else rawHtml.length
        if (end > start + 20) {
            result.add(sorted[i].second to rawHtml.substring(start, end))
        }
    }
    return result
}

private fun runningHeaderFooterSignature(rawLine: String): String {
    val t = rawLine.trim().replace(Regex("""\s+"""), " ")
    if (t.isEmpty()) return ""
    return t.replace(Regex("""\d+"""), "#")
}

private fun normalizeLooseHeaderKey(raw: String): String {
    return raw.lowercase()
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
}

internal fun detectRepeatingPdfHeadersFooters(
    pageTexts: List<String>,
    bookTitleHint: String = ""
): Set<String> {
    if (pageTexts.size < 4) return emptySet()
    val firstCounts = HashMap<String, Int>()
    val lastCounts = HashMap<String, Int>()
    val looseCounts = HashMap<String, Int>()
    for (txt in pageTexts) {
        val lines = txt.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) continue
        val topCandidates = lines.take(2)
        val bottomCandidates = lines.takeLast(2)
        val seenTopOnPage = HashSet<String>()
        for (line in topCandidates) {
            val sig = runningHeaderFooterSignature(line)
            if (sig.length in 2..110 && !sig.startsWith("[")) {
                if (seenTopOnPage.add(sig)) {
                    firstCounts[sig] = (firstCounts[sig] ?: 0) + 1
                }
                val loose = normalizeLooseHeaderKey(line)
                if (loose.length >= 4) {
                    looseCounts[loose] = (looseCounts[loose] ?: 0) + 1
                }
            }
        }
        val seenBotOnPage = HashSet<String>()
        for (line in bottomCandidates) {
            val sig = runningHeaderFooterSignature(line)
            if (sig.length in 2..110 && !sig.startsWith("[")) {
                if (seenBotOnPage.add(sig)) {
                    lastCounts[sig] = (lastCounts[sig] ?: 0) + 1
                }
            }
        }
    }
    val minRepeats = if (pageTexts.size >= 8) {
        maxOf(3, (pageTexts.size * 0.16).toInt())
    } else {
        minOf(pageTexts.size, maxOf(3, (pageTexts.size * 0.25).toInt()))
    }
    val noise = HashSet<String>()
    firstCounts.forEach { (sig, count) -> if (count >= minRepeats) noise.add(sig) }
    lastCounts.forEach { (sig, count) -> if (count >= minRepeats) noise.add(sig) }

    val cleanBookKey = normalizeLooseHeaderKey(bookTitleHint)
    val bookTokens = cleanBookKey.split(' ').filter { it.length >= 4 }.toSet()
    if (bookTokens.isNotEmpty()) {
        looseCounts.forEach { (loose, count) ->
            if (count >= 2) {
                val candTokens = loose.split(' ').filter { it.length >= 4 }
                val overlap = candTokens.count { it in bookTokens }
                val echoesTitle = (cleanBookKey.contains(loose) && loose.length >= 8) ||
                    (candTokens.isNotEmpty() && overlap >= 2 && overlap.toFloat() / candTokens.size.toFloat() >= 0.6f)
                if (echoesTitle) {
                    firstCounts.keys.filter { normalizeLooseHeaderKey(it) == loose }.forEach { noise.add(it) }
                }
            }
        }
    }
    return noise
}

internal fun stripRunningHeaderFooterFromText(
    text: String,
    repeatingLines: Set<String>
): String {
    if (repeatingLines.isEmpty() || text.isBlank()) return text
    val looseNoise = repeatingLines.mapNotNull {
        normalizeLooseHeaderKey(it).takeIf { k -> k.length >= 4 }
    }.toHashSet()
    val lines = text.lines().toMutableList()
    var changed = false
    var strippedTop = 0
    while (lines.isNotEmpty() && strippedTop < 3) {
        val first = lines.first().trim()
        val firstSig = runningHeaderFooterSignature(first)
        val firstLoose = normalizeLooseHeaderKey(first)
        val matchesNoise = first.isEmpty() ||
            first in repeatingLines ||
            firstSig in repeatingLines ||
            (firstLoose.isNotEmpty() && firstLoose in looseNoise)
        if (matchesNoise) {
            lines.removeAt(0)
            if (first.isNotEmpty()) strippedTop++
            changed = true
        } else break
    }
    var strippedBottom = 0
    while (lines.isNotEmpty() && strippedBottom < 3) {
        val last = lines.last().trim()
        val lastSig = runningHeaderFooterSignature(last)
        val lastLoose = normalizeLooseHeaderKey(last)
        val matchesNoise = last.isEmpty() ||
            last in repeatingLines ||
            lastSig in repeatingLines ||
            (lastLoose.isNotEmpty() && lastLoose in looseNoise)
        if (matchesNoise) {
            lines.removeAt(lines.lastIndex)
            if (last.isNotEmpty()) strippedBottom++
            changed = true
        } else break
    }
    return if (changed) lines.joinToString("\n").trim() else text
}

private val PDF_CHAPTER_START_REGEX = Regex(
    """^(?:cap[ií]tulo|chapter|cap\.?|parte|part|livro|book|se[çc][ãa]o|section|pr[oó]logo|ep[ií]logo|introdu[çc][ãa]o|pref[áa]cio|sum[áa]rio|ap[êe]ndice|anexo|conclus[ãa]o)(?:\s+[0-9ivxlcdm]+.*)?$""",
    RegexOption.IGNORE_CASE
)

private fun stripDuplicateTitleAndShiftOffsets(
    title: String,
    rawContent: String,
    headings: List<ChapterHeading>,
    mediaBlocks: List<ChapterMediaBlock>
): Triple<String, List<ChapterHeading>, List<ChapterMediaBlock>> {
    val trimStart = com.example.ui.screens.computeLeadingDuplicateTitleEndOffset(title, rawContent)
    if (trimStart <= 0 || trimStart >= rawContent.length - 4) {
        return Triple(rawContent, headings, mediaBlocks)
    }
    if (mediaBlocks.any { it.anchorCharStart < trimStart }) {
        return Triple(rawContent, headings, mediaBlocks)
    }
    val shiftedText = rawContent.substring(trimStart)
    val shiftedHeadings = headings.mapNotNull { h ->
        val newOff = h.charOffset - trimStart
        if (newOff >= 0) h.copy(charOffset = newOff) else null
    }
    val shiftedMedia = mediaBlocks.map { m ->
        m.copy(
            anchorCharStart = (m.anchorCharStart - trimStart).coerceAtLeast(0),
            anchorCharEnd = (m.anchorCharEnd - trimStart).coerceAtLeast(0)
        )
    }
    return Triple(shiftedText, shiftedHeadings, shiftedMedia)
}

internal fun coalescePdfEpubPages(
    bookId: String,
    pages: List<ParsedEpubPageRaw>,
    maxMergedChars: Int = 55_000,
    shouldCoalesce: Boolean
): List<ChapterEntity> {
    if (pages.isEmpty()) return emptyList()
    if (!shouldCoalesce) {
        return pages.mapIndexed { idx, p ->
            val resolvedTitle = com.example.ui.screens.cleanChapterDisplayTitle(
                (p.tocTitle ?: p.pageTitle).ifBlank { "Capítulo ${idx + 1}" }
            ).take(140)
            val cleanedPageText = DocumentConversionEngine.repairInlineBrokenHyphenation(p.text)
            val (bodyText, bodyHeadings, bodyMedia) = stripDuplicateTitleAndShiftOffsets(
                title = resolvedTitle,
                rawContent = cleanedPageText,
                headings = p.headings,
                mediaBlocks = p.mediaBlocks
            )
            ChapterEntity(
                id = "${bookId}_$idx",
                bookId = bookId,
                chapterIndex = idx,
                title = resolvedTitle,
                contentText = bodyText,
                headingsJson = encodeChapterHeadingsJson(bodyHeadings),
                mediaBlocksJson = encodeChapterMediaBlocksJson(bodyMedia)
            )
        }
    }

    val chapters = ArrayList<ChapterEntity>()
    val bufText = StringBuilder()
    val bufHeadings = ArrayList<ChapterHeading>()
    val bufMedia = ArrayList<ChapterMediaBlock>()
    var currentTitle = ""
    var pageInGroup = 0

    fun flushBuffer() {
        val rawContent = DocumentConversionEngine.repairInlineBrokenHyphenation(bufText.toString().trim())
        if (rawContent.isNotEmpty() || bufMedia.isNotEmpty()) {
            val chIdx = chapters.size
            val resolvedTitle = com.example.ui.screens.cleanChapterDisplayTitle(
                currentTitle.ifBlank { "Capítulo ${chIdx + 1}" }
            ).take(140)
            val (content, outHeadings, outMedia) = stripDuplicateTitleAndShiftOffsets(
                title = resolvedTitle,
                rawContent = rawContent,
                headings = bufHeadings,
                mediaBlocks = bufMedia
            )
            chapters.add(
                ChapterEntity(
                    id = "${bookId}_$chIdx",
                    bookId = bookId,
                    chapterIndex = chIdx,
                    title = resolvedTitle,
                    contentText = content,
                    headingsJson = encodeChapterHeadingsJson(outHeadings),
                    mediaBlocksJson = encodeChapterMediaBlocksJson(outMedia)
                )
            )
        }
        bufText.clear()
        bufHeadings.clear()
        bufMedia.clear()
        currentTitle = ""
        pageInGroup = 0
    }

    for (page in pages) {
        val firstLine = page.text.lines().firstOrNull { it.trim().isNotEmpty() }?.trim().orEmpty()
        val cleanToc = page.tocTitle?.takeIf { it.isNotBlank() }?.let { com.example.ui.screens.cleanChapterDisplayTitle(it) }
        val cleanPageTitle = page.pageTitle.takeIf { it.isNotBlank() && !it.startsWith("Capítulo ") }
            ?.let { com.example.ui.screens.cleanChapterDisplayTitle(it) }
        val trimmedBuf = bufText.toString().trim()
        val bufEndsWithSentencePunct = trimmedBuf.lastOrNull() in setOf('.', '!', '?', '…', '»', '"')
        val bufNonBlankLines = trimmedBuf.lines().count { it.isNotBlank() }
        val bufIsStubOpener = bufMedia.isEmpty() &&
            trimmedBuf.length < 180 &&
            !bufEndsWithSentencePunct &&
            bufNonBlankLines <= 3
        val hasTocBoundary = !bufIsStubOpener &&
            !cleanToc.isNullOrBlank() &&
            !cleanToc.equals(currentTitle, ignoreCase = true) &&
            pageInGroup > 0
        val cleanPageHeading = page.pageTitle.trim()
        val hasHeadingBoundary = !bufIsStubOpener &&
            bufText.length > 40 &&
            (
                (firstLine.length in 3..80 && PDF_CHAPTER_START_REGEX.matches(firstLine) && !firstLine.endsWith(",")) ||
                    (cleanPageHeading.isNotBlank() && PDF_CHAPTER_START_REGEX.matches(cleanPageHeading) && !cleanPageHeading.equals(currentTitle, ignoreCase = true))
                )
        val sameNamedTocSection = !cleanToc.isNullOrBlank() && cleanToc.equals(currentTitle, ignoreCase = true)
        val effectiveCap = if (sameNamedTocSection) maxOf(maxMergedChars, 75_000) else maxMergedChars
        val hitsSizeBudget = bufText.length + page.text.length > effectiveCap && bufText.length > 1500

        if (bufText.isNotEmpty() && (hasTocBoundary || hasHeadingBoundary || hitsSizeBudget)) {
            flushBuffer()
        }

        if (currentTitle.isBlank()) {
            currentTitle = (cleanToc
                ?: cleanPageTitle
                ?: firstLine.takeIf { it.length in 3..75 && PDF_CHAPTER_START_REGEX.matches(it) }
                ?: "").trim()
        } else if (bufIsStubOpener && !cleanToc.isNullOrBlank() && cleanToc.length > currentTitle.length) {
            currentTitle = cleanToc
        }

        val pageOffsetShift: Int
        if (bufText.isEmpty()) {
            pageOffsetShift = 0
            bufText.append(page.text)
        } else if (page.text.isNotEmpty()) {
            val existingStr = bufText.toString()
            val lastPara = existingStr.substringAfterLast("\n\n").trimEnd()
            val firstPara = page.text.substringBefore("\n\n").trimStart()
            val shouldJoinInline = shouldJoinBrokenPdfPageBoundary(lastPara, firstPara)
            if (shouldJoinInline && lastPara.endsWith("-") && lastPara.length >= 2 &&
                lastPara[lastPara.length - 2].isLetter() && firstPara.firstOrNull()?.isLowerCase() == true
            ) {
                // De-hyphenate directly across PDF page break
                while (bufText.isNotEmpty() && bufText[bufText.length - 1].isWhitespace()) {
                    bufText.deleteCharAt(bufText.length - 1)
                }
                if (bufText.isNotEmpty() && bufText[bufText.length - 1] == '-') {
                    bufText.deleteCharAt(bufText.length - 1)
                }
                pageOffsetShift = bufText.length
                bufText.append(page.text)
            } else if (shouldJoinInline) {
                bufText.append(' ')
                pageOffsetShift = bufText.length
                bufText.append(page.text)
            } else {
                bufText.append("\n\n")
                pageOffsetShift = bufText.length
                bufText.append(page.text)
            }
        } else {
            pageOffsetShift = bufText.length
        }

        page.headings.forEach { h ->
            bufHeadings.add(h.copy(charOffset = (h.charOffset + pageOffsetShift).coerceAtLeast(0)))
        }
        page.mediaBlocks.forEach { m ->
            bufMedia.add(
                m.copy(
                    anchorCharStart = (m.anchorCharStart + pageOffsetShift).coerceAtLeast(0),
                    anchorCharEnd = (m.anchorCharEnd + pageOffsetShift).coerceAtLeast(0)
                )
            )
        }
        pageInGroup++
    }
    flushBuffer()
    return chapters
}

private fun shouldJoinBrokenPdfPageBoundary(prevTail: String, nextHead: String): Boolean {
    if (prevTail.isBlank() || nextHead.isBlank()) return false
    if (prevTail.startsWith("[") || nextHead.startsWith("[") || nextHead.startsWith("#")) return false
    val trimmedNext = nextHead.trimStart()
    if (trimmedNext.startsWith("—") || trimmedNext.startsWith("–") ||
        trimmedNext.startsWith("- ") || trimmedNext.startsWith("•") ||
        trimmedNext.startsWith("\"") || trimmedNext.startsWith("«")
    ) return false
    if (PDF_CHAPTER_START_REGEX.matches(trimmedNext.lines().first().trim())) return false
    val lastCh = prevTail.trimEnd().lastOrNull() ?: return false
    if (lastCh == '-') return true
    if (lastCh in setOf('.', '!', '?', ':', ';', '»', '"', '\'', ')', ']', '—', '…')) return false
    val firstLetter = trimmedNext.firstOrNull { it.isLetterOrDigit() } ?: return false
    return firstLetter.isLowerCase() || lastCh == ','
}
