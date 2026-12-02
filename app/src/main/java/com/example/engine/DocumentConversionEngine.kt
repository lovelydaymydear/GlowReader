package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.ChapterHeading
import com.example.data.local.ChapterMediaBlock
import com.example.data.local.ChapterMediaType
import com.example.data.local.encodeChapterHeadingsJson
import com.example.data.local.encodeChapterMediaBlocksJson
import com.example.data.local.encodePdfWordBoxesJson
import com.example.data.remote.GeminiReaderService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class ConvertedBookBundle(
    val book: BookEntity,
    val chapters: List<ChapterEntity>
)

data class BookUpdateCheckResult(
    val newChapters: List<ChapterEntity>,
    val updatedCoverImagePath: String?,
    val updatedCoverColorHex: String?,
    val checkedAtMillis: Long
)

class DocumentConversionEngine(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val booksDir: File
        get() = File(context.filesDir, "books").apply { mkdirs() }

    private val coversDir: File
        get() = File(context.filesDir, "covers").apply { mkdirs() }

    private fun bookMediaDir(bookId: String): File =
        File(context.filesDir, "book_media/$bookId").apply { mkdirs() }

    suspend fun importFromUri(uri: Uri): Result<ConvertedBookBundle> = withContext(Dispatchers.IO) {
        try {
            val fileName = resolveFileName(uri) ?: "documento_${System.currentTimeMillis()}"
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val ext = fileName.substringAfterLast('.', "").lowercase()

            val format = when {
                ext == "epub" || mime.contains("epub") -> "EPUB"
                ext == "pdf" || mime.contains("pdf") -> "PDF"
                ext == "mobi" || ext == "prc" || mime.contains("mobi") -> "MOBI"
                else -> "TXT"
            }

            val bookId = "bk_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val localFile = File(booksDir, "${bookId}.${format.lowercase()}")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(localFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Não foi possível abrir o arquivo selecionado."))

            val fallbackTitle = fileName.substringBeforeLast('.').ifBlank { "Livro Importado" }
            val bundle = when (format) {
                "EPUB" -> parseEpub(bookId, localFile, fallbackTitle)
                "PDF" -> parsePdf(bookId, localFile, fallbackTitle)
                "MOBI" -> parseMobi(bookId, localFile, fallbackTitle)
                else -> parseTxt(bookId, localFile, fallbackTitle)
            }
            Result.success(bundle)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Erro ao abrir arquivo."))
        }
    }

    suspend fun importFromWebUrl(
        rawUrl: String,
        autoUpdateOverride: Boolean? = null
    ): Result<ConvertedBookBundle> = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = normalizeInputUrl(rawUrl)
            val effectiveUrl = maybeUpgradeAo3FullWorkUrl(normalizedUrl)
            val html = fetchHtml(effectiveUrl)

            val bookId = "web_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val title = extractHtmlTitle(html).ifBlank {
                normalizedUrl.removePrefix("https://").removePrefix("http://").substringBefore("/")
            }
            val author = extractHtmlAuthor(html).ifBlank {
                normalizedUrl.substringAfter("://").substringBefore("/")
            }

            val isFic = isFanficOrSerial(normalizedUrl, html)

            val coverUrl = extractCoverUrl(html, effectiveUrl)
            val (coverImagePath, sampledHex) = if (!coverUrl.isNullOrBlank()) {
                downloadCoverAndSampleColor(bookId, coverUrl)
            } else {
                null to null
            }
            val coverColorHex = sampledHex ?: pickCoverColor(title)

            val extractedChapters = extractMultiChaptersIfPresent(
                bookId = bookId,
                baseUrl = effectiveUrl,
                initialHtml = html,
                isFicHint = isFic
            )

            val chapters = if (extractedChapters.isNotEmpty()) {
                extractedChapters
            } else {
                val parsed = extractMainArticleTextAndMedia(
                    html = html,
                    bookId = bookId,
                    chapterKey = "article",
                    baseUrl = effectiveUrl
                )
                if (parsed.text.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("Não foi possível extrair texto legível deste link.")
                    )
                }
                splitTextWithHeadingsAndMediaIntoChapters(
                    text = parsed.text,
                    headings = parsed.headings,
                    mediaBlocks = parsed.mediaBlocks,
                    defaultPrefix = "Seção",
                    maxCharsPerChapter = 4500
                ).mapIndexed { idx, slice ->
                    ChapterEntity(
                        id = "${bookId}_$idx",
                        bookId = bookId,
                        chapterIndex = idx,
                        title = slice.title,
                        contentText = slice.content,
                        sourceUrl = normalizedUrl,
                        headingsJson = encodeChapterHeadingsJson(slice.headings),
                        mediaBlocksJson = encodeChapterMediaBlocksJson(slice.mediaBlocks)
                    )
                }
            }

            val resolvedIsSerial = isFic || chapters.size > 1 && chapters.any { !it.sourceUrl.isNullOrBlank() && it.sourceUrl != normalizedUrl }
            val autoUpdate = autoUpdateOverride ?: resolvedIsSerial

            val book = BookEntity(
                id = bookId,
                title = title.take(200),
                author = author.take(120),
                format = "WEB",
                localFilePath = null,
                coverColorHex = coverColorHex,
                coverImagePath = coverImagePath,
                sourceUrl = normalizedUrl,
                collectionTag = if (resolvedIsSerial) "Fanfics" else "Artigos Web",
                totalChapters = chapters.size,
                pdfReflowEnabled = true,
                isOfflineAvailable = true,
                autoUpdateChapters = autoUpdate,
                lastCheckedAtMillis = System.currentTimeMillis(),
                newChaptersCount = 0,
                lastReadAtMillis = System.currentTimeMillis()
            )

            val epubFile = File(booksDir, "$bookId.epub")
            BookExportEngine(context).writeEpubToFile(book, chapters, epubFile)
            val savedBook = book.copy(localFilePath = epubFile.absolutePath)

            Result.success(ConvertedBookBundle(savedBook, chapters))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchNewChaptersForBook(
        book: BookEntity,
        existingChapters: List<ChapterEntity>
    ): Result<BookUpdateCheckResult> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = book.sourceUrl?.trim()?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(IllegalStateException("Este livro não possui link de origem."))

            val checkedAt = System.currentTimeMillis()
            val effectiveUrl = maybeUpgradeAo3FullWorkUrl(baseUrl)
            val html = fetchHtml(effectiveUrl)

            var updatedCoverPath = book.coverImagePath
            var updatedCoverHex: String? = null
            if (updatedCoverPath.isNullOrBlank() || !File(updatedCoverPath).exists()) {
                val coverUrl = extractCoverUrl(html, effectiveUrl)
                if (!coverUrl.isNullOrBlank()) {
                    val (path, hex) = downloadCoverAndSampleColor(book.id, coverUrl)
                    updatedCoverPath = path
                    updatedCoverHex = hex
                }
            }

            val existingUrls = existingChapters.mapNotNull { it.sourceUrl?.trim() }.toSet()
            val existingTitles = existingChapters.map { it.title.trim().lowercase() }.toSet()
            val discovered = mutableListOf<ChapterEntity>()

            val inlineFicChapters = extractInlineFicChapters(book.id, html, effectiveUrl)
            if (inlineFicChapters.size > existingChapters.size) {
                inlineFicChapters.drop(existingChapters.size).forEachIndexed { offset, ch ->
                    val nextIdx = existingChapters.size + offset
                    discovered.add(
                        ch.copy(
                            id = "${book.id}_$nextIdx",
                            chapterIndex = nextIdx
                        )
                    )
                }
            } else {
                val tocLinks = extractTocChapterUrls(html, effectiveUrl)
                if (tocLinks.isNotEmpty()) {
                    val unseenLinks = tocLinks.filterNot { it in existingUrls }
                    val candidateLinks = if (existingUrls.isEmpty() && tocLinks.size > existingChapters.size) {
                        tocLinks.drop(existingChapters.size)
                    } else {
                        unseenLinks
                    }
                    candidateLinks.take(40).forEach { chUrl ->
                        runCatching {
                            val chHtml = fetchHtml(chUrl)
                            val nextIdx = existingChapters.size + discovered.size
                            val parsed = extractMainArticleTextAndMedia(
                                html = chHtml,
                                bookId = book.id,
                                chapterKey = "upd_$nextIdx",
                                baseUrl = chUrl
                            )
                            val rawTitle = extractHeadingFromHtml(chHtml)
                                .ifBlank { extractHtmlTitle(chHtml) }
                                .ifBlank { "Capítulo ${nextIdx + 1}" }
                            if (parsed.text.length > 40 && rawTitle.trim().lowercase() !in existingTitles) {
                                discovered.add(
                                    ChapterEntity(
                                        id = "${book.id}_$nextIdx",
                                        bookId = book.id,
                                        chapterIndex = nextIdx,
                                        title = rawTitle.take(140),
                                        contentText = parsed.text,
                                        sourceUrl = chUrl,
                                        headingsJson = encodeChapterHeadingsJson(parsed.headings),
                                        mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                                    )
                                )
                            }
                        }
                    }
                } else {
                    var cursorUrl = existingChapters.lastOrNull()?.sourceUrl ?: effectiveUrl
                    val visited = existingUrls.toMutableSet().apply { add(cursorUrl) }
                    var safety = 0
                    while (safety < 25) {
                        safety++
                        val pageHtml = if (cursorUrl == effectiveUrl) html else fetchHtml(cursorUrl)
                        val nextUrl = extractNextChapterUrl(pageHtml, cursorUrl) ?: break
                        if (!visited.add(nextUrl)) break
                        val nextHtml = fetchHtml(nextUrl)
                        val nextIdx = existingChapters.size + discovered.size
                        val parsed = extractMainArticleTextAndMedia(
                            html = nextHtml,
                            bookId = book.id,
                            chapterKey = "upd_$nextIdx",
                            baseUrl = nextUrl
                        )
                        if (parsed.text.length > 40) {
                            val chTitle = extractHeadingFromHtml(nextHtml)
                                .ifBlank { "Capítulo ${nextIdx + 1}" }
                            discovered.add(
                                ChapterEntity(
                                    id = "${book.id}_$nextIdx",
                                    bookId = book.id,
                                    chapterIndex = nextIdx,
                                    title = chTitle.take(140),
                                    contentText = parsed.text,
                                    sourceUrl = nextUrl,
                                    headingsJson = encodeChapterHeadingsJson(parsed.headings),
                                    mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                                )
                            )
                        }
                        cursorUrl = nextUrl
                    }
                }
            }

            if (discovered.isNotEmpty()) {
                val combined = existingChapters + discovered
                val epubFile = File(booksDir, "${book.id}.epub")
                BookExportEngine(context).writeEpubToFile(
                    book.copy(
                        totalChapters = combined.size,
                        coverImagePath = updatedCoverPath,
                        coverColorHex = updatedCoverHex ?: book.coverColorHex
                    ),
                    combined,
                    epubFile
                )
            }

            Result.success(
                BookUpdateCheckResult(
                    newChapters = discovered,
                    updatedCoverImagePath = updatedCoverPath,
                    updatedCoverColorHex = updatedCoverHex,
                    checkedAtMillis = checkedAt
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseEpub(bookId: String, epubFile: File, fallbackTitle: String): ConvertedBookBundle {
        ZipFile(epubFile).use { zip ->
            val entryList = zip.entries().asSequence()
                .filter { !it.isDirectory }
                .toList()
            val entryByName = entryList.associateBy { it.name }

            fun readEntryBytes(entry: ZipEntry?, maxBytes: Long = 24L * 1024L * 1024L): ByteArray? {
                if (entry == null || entry.size > maxBytes) return null
                return runCatching {
                    zip.getInputStream(entry).use { stream ->
                        val buffer = ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = stream.read(chunk)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) return@runCatching null
                            buffer.write(chunk, 0, read)
                        }
                        buffer.toByteArray()
                    }
                }.getOrNull()
            }

            val zipLookup: (String) -> ByteArray? = { rawRelPath ->
                val clean = rawRelPath.substringBefore('#').substringBefore('?')
                val normalized = normalizeZipPath(clean)
                val matched = entryByName[normalized]
                    ?: entryByName[clean]
                    ?: entryList.firstOrNull {
                        it.name.equals(normalized, ignoreCase = true) ||
                            it.name.endsWith("/$clean", ignoreCase = true) ||
                            it.name.equals(clean, ignoreCase = true)
                    }
                readEntryBytes(matched)
            }

            val containerEntry = entryByName["META-INF/container.xml"]
                ?: entryList.firstOrNull { it.name.equals("META-INF/container.xml", ignoreCase = true) }
            val containerXml = readEntryBytes(containerEntry, maxBytes = 1024L * 1024L)?.toString(Charsets.UTF_8)
            val opfPath = containerXml?.let { parseContainerOpfPath(it) }
                ?: entryList.firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }?.name

            val opfDir = opfPath?.substringBeforeLast('/', "")?.let { if (it.isEmpty()) "" else "$it/" } ?: ""
            val opfEntry = opfPath?.let { p ->
                entryByName[p] ?: entryList.firstOrNull { it.name.equals(p, ignoreCase = true) }
            }
            val opfXml = readEntryBytes(opfEntry, maxBytes = 4L * 1024L * 1024L)?.toString(Charsets.UTF_8)

            var title = fallbackTitle
            var author = "Autor desconhecido"
            val spinePaths = mutableListOf<String>()
            var opfCoverHref: String? = null

            if (opfXml != null) {
                val parsedOpf = parseOpf(opfXml)
                if (parsedOpf.title.isNotBlank()) title = parsedOpf.title
                if (parsedOpf.author.isNotBlank()) author = parsedOpf.author
                opfCoverHref = parsedOpf.coverHref
                parsedOpf.spineHrefs.forEach { href ->
                    val resolved = normalizeZipPath(opfDir + href)
                    val matched = entryByName[resolved]?.name
                        ?: entryList.firstOrNull { it.name.equals(resolved, ignoreCase = true) }?.name
                    if (matched != null) {
                        spinePaths.add(matched)
                    }
                }
            }

            if (spinePaths.isEmpty()) {
                spinePaths.addAll(
                    entryList
                        .map { it.name }
                        .filter {
                            it.endsWith(".xhtml", true) ||
                                it.endsWith(".html", true) ||
                                it.endsWith(".htm", true)
                        }
                        .sorted()
                )
            }

            val chapters = mutableListOf<ChapterEntity>()
            var firstExtractedImagePath: String? = null
            spinePaths.forEachIndexed { idx, path ->
                val rawHtml = readEntryBytes(entryByName[path], maxBytes = 10L * 1024L * 1024L)
                    ?.toString(Charsets.UTF_8)
                    .orEmpty()
                if (rawHtml.isNotEmpty()) {
                    val htmlDir = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                    val extractedTitle = extractHeadingFromHtml(rawHtml)
                    val parsed = htmlToReadableTextHeadingsAndMedia(
                        html = rawHtml,
                        bookId = bookId,
                        chapterKey = "ch$idx",
                        zipEntryLookup = zipLookup,
                        zipHtmlDir = htmlDir,
                        baseUrl = null
                    )
                    if (firstExtractedImagePath == null) {
                        firstExtractedImagePath = parsed.mediaBlocks.firstOrNull { !it.localImagePath.isNullOrBlank() }?.localImagePath
                    }
                    if (parsed.text.length > 20 || parsed.mediaBlocks.isNotEmpty()) {
                        val chIdx = chapters.size
                        chapters.add(
                            ChapterEntity(
                                id = "${bookId}_$chIdx",
                                bookId = bookId,
                                chapterIndex = chIdx,
                                title = extractedTitle.ifBlank { "Capítulo ${chIdx + 1}" },
                                contentText = parsed.text.ifBlank { parsed.mediaBlocks.joinToString("\n\n") { it.caption } },
                                headingsJson = encodeChapterHeadingsJson(parsed.headings),
                                mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                            )
                        )
                    }
                }
            }

            var coverImagePath: String? = null
            var sampledHex: String? = null
            val candidateCoverBytes = opfCoverHref?.let { href ->
                val resolved = normalizeZipPath(opfDir + href)
                zipLookup(resolved) ?: zipLookup(href)
            } ?: entryList
                .filter { entry ->
                    val k = entry.name
                    k.endsWith(".jpg", true) || k.endsWith(".jpeg", true) ||
                        k.endsWith(".png", true) || k.endsWith(".webp", true)
                }
                .sortedByDescending { entry ->
                    val k = entry.name
                    val bonus = if (k.contains("cover", ignoreCase = true) || k.contains("capa", ignoreCase = true)) 10_000_000L else 0L
                    bonus + entry.size.coerceAtLeast(0L)
                }
                .firstOrNull()
                ?.let { readEntryBytes(it, maxBytes = 10L * 1024L * 1024L) }

            if (candidateCoverBytes != null) {
                val (cPath, cHex) = saveCoverBytesAndSampleColor(bookId, candidateCoverBytes)
                coverImagePath = cPath
                sampledHex = cHex
            } else if (firstExtractedImagePath != null) {
                runCatching {
                    val bytes = File(firstExtractedImagePath!!).readBytes()
                    val (cPath, cHex) = saveCoverBytesAndSampleColor(bookId, bytes)
                    coverImagePath = cPath
                    sampledHex = cHex
                }
            }

            if (chapters.isEmpty()) {
                chapters.add(
                    ChapterEntity(
                        id = "${bookId}_0",
                        bookId = bookId,
                        chapterIndex = 0,
                        title = title,
                        contentText = "Não foi possível extrair texto deste ePub (pode estar protegido por DRM ou conter apenas imagens)."
                    )
                )
            }

            val book = BookEntity(
                id = bookId,
                title = title.take(200),
                author = author.take(120),
                format = "EPUB",
                localFilePath = epubFile.absolutePath,
                coverColorHex = sampledHex ?: pickCoverColor(title),
                coverImagePath = coverImagePath,
                collectionTag = "eBooks",
                totalChapters = chapters.size,
                pdfReflowEnabled = true,
                isOfflineAvailable = true
            )
            return ConvertedBookBundle(book, chapters)
        }
    }

    private fun parsePdf(bookId: String, pdfFile: File, fallbackTitle: String): ConvertedBookBundle {
        val extractedPages = if (pdfFile.length() in 1..(35L * 1024 * 1024)) {
            runCatching { PdfLayoutExtractor.extractPages(pdfFile.readBytes(), maxPages = 220) }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val totalRendererPages = countAndRenderPdfCover(bookId, pdfFile)
        val coverPath = totalRendererPages.second
        val coverHex = totalRendererPages.third
        val pageCount = maxOf(totalRendererPages.first, extractedPages.size, 1).coerceAtMost(240)

        val extractedByPage = extractedPages.associateBy { it.pageIndex }
        val chapters = (0 until pageCount).map { pageIdx ->
            val extracted = extractedByPage[pageIdx]
            val pageText = extracted?.cleanText?.takeIf { it.isNotBlank() }
                ?: "Página ${pageIdx + 1} (digitalizada ou com codificação personalizada). Use 'OCR + Destaques IA' no topo para reconhecer palavras e destacar diretamente nesta página."
            ChapterEntity(
                id = "${bookId}_$pageIdx",
                bookId = bookId,
                chapterIndex = pageIdx,
                title = "Página ${pageIdx + 1}",
                contentText = pageText,
                pdfWordBoxesJson = extracted?.wordBoxes?.let { encodePdfWordBoxesJson(it) },
                pdfPageIndex = pageIdx
            )
        }

        val book = BookEntity(
            id = bookId,
            title = fallbackTitle.take(200),
            author = "Documento PDF",
            format = "PDF",
            localFilePath = pdfFile.absolutePath,
            coverColorHex = coverHex ?: pickCoverColor(fallbackTitle),
            coverImagePath = coverPath,
            collectionTag = "PDFs",
            totalChapters = chapters.size,
            pdfReflowEnabled = false,
            isOfflineAvailable = true
        )
        return ConvertedBookBundle(book, chapters)
    }

    suspend fun convertPdfToEpubBundle(
        book: BookEntity,
        existingChapters: List<ChapterEntity>,
        geminiService: GeminiReaderService,
        useAiForScannedPages: Boolean = true,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<ConvertedBookBundle> = withContext(Dispatchers.IO) {
        try {
            val pdfFile = book.localFilePath?.let { File(it) }?.takeIf { it.exists() }
                ?: return@withContext Result.failure(IllegalStateException("Arquivo PDF original não encontrado."))

            val extractedPages = if (pdfFile.length() in 1..(35L * 1024 * 1024)) {
                runCatching { PdfLayoutExtractor.extractPages(pdfFile.readBytes(), maxPages = 200) }
                    .getOrDefault(emptyList())
                    .associateBy { it.pageIndex }
            } else {
                emptyMap()
            }

            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val convertedPages = mutableListOf<ChapterEntity>()
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val total = renderer.pageCount.coerceAtMost(150)
                    for (pageIdx in 0 until total) {
                        onProgress(pageIdx + 1, total)
                        val existing = existingChapters.firstOrNull { it.pdfPageIndex == pageIdx }
                            ?: existingChapters.getOrNull(pageIdx)
                        val extracted = extractedPages[pageIdx]
                        var pageText = existing?.contentText
                            ?.takeIf { !it.startsWith("Página ${pageIdx + 1} (digitalizada") && it.length > 25 }
                            ?: extracted?.cleanText.orEmpty()
                        var wordBoxes = extracted?.wordBoxes.orEmpty()
                        if (wordBoxes.isEmpty() && existing != null) {
                            wordBoxes = com.example.data.local.parsePdfWordBoxesJson(existing.pdfWordBoxesJson)
                        }

                        if (pageText.length < 25 && useAiForScannedPages) {
                            val page = renderer.openPage(pageIdx)
                            val bmp = Bitmap.createBitmap(
                                (page.width * 1.35f).toInt().coerceIn(500, 1400),
                                (page.height * 1.35f).toInt().coerceIn(650, 1900),
                                Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()

                            val aiRes = geminiService.extractPdfPageStructured(bmp).getOrNull()
                            bmp.recycle()
                            if (aiRes != null && aiRes.cleanText.isNotBlank()) {
                                pageText = aiRes.cleanText
                                if (aiRes.wordBoxes.isNotEmpty()) {
                                    wordBoxes = aiRes.wordBoxes
                                }
                            }
                        }

                        val reflowed = normalizePdfReflowParagraphs(
                            pageText.ifBlank { "Página ${pageIdx + 1}" }
                        )
                        convertedPages.add(
                            ChapterEntity(
                                id = "${book.id}_$pageIdx",
                                bookId = book.id,
                                chapterIndex = pageIdx,
                                title = existing?.title?.takeIf { !it.startsWith("Visualização PDF") }
                                    ?: "Página ${pageIdx + 1}",
                                contentText = reflowed,
                                pdfWordBoxesJson = encodePdfWordBoxesJson(wordBoxes),
                                pdfPageIndex = pageIdx
                            )
                        )
                    }
                }
            }

            if (convertedPages.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Nenhuma página pôde ser convertida para EPUB."))
            }

            val epubFile = File(booksDir, "${book.id}_converted.epub")
            val updatedBook = book.copy(
                format = "EPUB",
                localFilePath = epubFile.absolutePath,
                collectionTag = "eBooks",
                totalChapters = convertedPages.size,
                pdfReflowEnabled = true,
                isOfflineAvailable = true
            )
            BookExportEngine(context).writeEpubToFile(updatedBook, convertedPages, epubFile)
            Result.success(ConvertedBookBundle(updatedBook, convertedPages))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun normalizePdfReflowParagraphs(raw: String): String {
        val blocks = raw.split(Regex("\\n\\s*\\n"))
        return blocks.joinToString("\n\n") { block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val merged = StringBuilder()
            for (line in lines) {
                if (merged.isEmpty()) {
                    merged.append(line)
                } else if (merged.endsWith("-")) {
                    merged.deleteCharAt(merged.length - 1)
                    merged.append(line)
                } else if (line.contains("  ")) {
                    merged.append('\n').append(line)
                } else {
                    merged.append(' ').append(line)
                }
            }
            merged.toString()
        }.trim()
    }

    private fun countAndRenderPdfCover(bookId: String, pdfFile: File): Triple<Int, String?, String?> {
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val pageCount = renderer.pageCount
                    if (pageCount <= 0) return@runCatching Triple(0, null, null)
                    val page = renderer.openPage(0)
                    val bmp = Bitmap.createBitmap(
                        page.width.coerceIn(300, 720),
                        page.height.coerceIn(400, 960),
                        Bitmap.Config.ARGB_8888
                    )
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()

                    val dest = File(coversDir, "${bookId}_cover.jpg")
                    FileOutputStream(dest).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                    }
                    val hex = extractDominantHexFromBitmap(bmp)
                    bmp.recycle()
                    Triple(pageCount, dest.absolutePath, hex)
                }
            }
        }.getOrDefault(Triple(0, null, null))
    }

    private fun parseMobi(bookId: String, mobiFile: File, fallbackTitle: String): ConvertedBookBundle {
        val extractedText = if (mobiFile.length() in 1..(40L * 1024 * 1024)) {
            runCatching { decodePalmDocMobi(mobiFile.readBytes()) }.getOrNull().orEmpty()
        } else {
            ""
        }
        val cleanText = if (extractedText.contains("<html", ignoreCase = true) || extractedText.contains("<p", ignoreCase = true)) {
            htmlToReadableText(extractedText)
        } else {
            extractedText.trim()
        }

        val finalText = if (cleanText.length > 25) {
            cleanText
        } else if (mobiFile.length() > 40L * 1024 * 1024) {
            "Este arquivo MOBI excede o limite de leitura direta em memória (40 MB). Para livros muito grandes, utilize o formato EPUB."
        } else {
            "Este arquivo MOBI utiliza compressão proprietária (HUFF/CDIC) ou DRM. Tente exportar ou converter para EPUB/TXT sem DRM."
        }

        val rawChapters = splitTextIntoChapters(finalText, defaultPrefix = "Capítulo", maxCharsPerChapter = 4500)
        val chapters = rawChapters.mapIndexed { idx, (chTitle, chBody) ->
            ChapterEntity(
                id = "${bookId}_$idx",
                bookId = bookId,
                chapterIndex = idx,
                title = chTitle,
                contentText = chBody
            )
        }

        val book = BookEntity(
            id = bookId,
            title = fallbackTitle.take(200),
            author = "eBook MOBI",
            format = "MOBI",
            localFilePath = mobiFile.absolutePath,
            coverColorHex = pickCoverColor(fallbackTitle),
            collectionTag = "eBooks",
            totalChapters = chapters.size,
            pdfReflowEnabled = true,
            isOfflineAvailable = true
        )
        return ConvertedBookBundle(book, chapters)
    }

    private fun parseTxt(bookId: String, txtFile: File, fallbackTitle: String): ConvertedBookBundle {
        val maxTxtChars = 6_000_000
        val text = txtFile.bufferedReader(Charsets.UTF_8).use { reader ->
            val sb = StringBuilder()
            val buf = CharArray(8192)
            while (sb.length < maxTxtChars) {
                val read = reader.read(buf)
                if (read <= 0) break
                val takeCount = read.coerceAtMost(maxTxtChars - sb.length)
                sb.append(buf, 0, takeCount)
            }
            sb.toString()
        }.replace("\r\n", "\n").trim()
        val split = splitTextIntoChapters(
            text.ifBlank { "Arquivo de texto vazio." },
            defaultPrefix = "Parte",
            maxCharsPerChapter = 4200
        )
        val chapters = split.mapIndexed { idx, (chTitle, chBody) ->
            ChapterEntity(
                id = "${bookId}_$idx",
                bookId = bookId,
                chapterIndex = idx,
                title = chTitle,
                contentText = chBody
            )
        }
        val book = BookEntity(
            id = bookId,
            title = fallbackTitle.take(200),
            author = "Texto Simples",
            format = "TXT",
            localFilePath = txtFile.absolutePath,
            coverColorHex = pickCoverColor(fallbackTitle),
            collectionTag = "Documentos",
            totalChapters = chapters.size,
            pdfReflowEnabled = true,
            isOfflineAvailable = true
        )
        return ConvertedBookBundle(book, chapters)
    }

    private fun decodePalmDocMobi(data: ByteArray): String {
        if (data.size < 84) return ""
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val numRecords = buf.getShort(76).toInt() and 0xFFFF
        if (numRecords < 2 || 78 + numRecords * 8 > data.size) return ""

        val recordOffsets = IntArray(numRecords)
        for (i in 0 until numRecords) {
            recordOffsets[i] = buf.getInt(78 + i * 8)
        }

        val rec0Start = recordOffsets[0]
        val rec0End = recordOffsets[1]
        if (rec0Start < 0 || rec0End <= rec0Start || rec0End > data.size) return ""

        val compression = buf.getShort(rec0Start).toInt() and 0xFFFF
        val textRecordCount = (buf.getShort(rec0Start + 8).toInt() and 0xFFFF)
            .coerceAtMost(numRecords - 1)

        val out = ByteArrayOutputStream()
        for (i in 1..textRecordCount) {
            val start = recordOffsets[i]
            val end = if (i + 1 < numRecords) recordOffsets[i + 1] else data.size
            if (start < 0 || end <= start || end > data.size) continue
            val chunk = data.copyOfRange(start, end)
            when (compression) {
                1 -> out.write(chunk)
                2 -> out.write(decompressPalmDocLz77(chunk))
                else -> return ""
            }
        }
        val rawBytes = out.toByteArray()
        val utf8 = rawBytes.toString(Charsets.UTF_8)
        return if (utf8.count { it == '\uFFFD' } > utf8.length / 20) {
            rawBytes.toString(Charset.forName("windows-1252"))
        } else {
            utf8
        }
    }

    private fun decompressPalmDocLz77(src: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < src.size) {
            val c = src[i++].toInt() and 0xFF
            when {
                c == 0 -> out.write(0)
                c in 1..8 -> {
                    val count = c.coerceAtMost(src.size - i)
                    out.write(src, i, count)
                    i += count
                }
                c in 0x09..0x7F -> out.write(c)
                c in 0x80..0xBF -> {
                    if (i >= src.size) break
                    val next = src[i++].toInt() and 0xFF
                    val combined = (c shl 8) or next
                    val distance = (combined shr 3) and 0x7FF
                    val length = (combined and 0x07) + 3
                    val current = out.toByteArray()
                    var pos = current.size - distance
                    if (pos >= 0 && distance > 0) {
                        repeat(length) {
                            val b = if (pos < current.size) {
                                current[pos]
                            } else {
                                out.toByteArray()[pos]
                            }
                            out.write(b.toInt())
                            pos++
                        }
                    }
                }
                else -> {
                    out.write(' '.code)
                    out.write(c xor 0x80)
                }
            }
        }
        return out.toByteArray()
    }

    private data class OpfMetadata(
        val title: String,
        val author: String,
        val spineHrefs: List<String>,
        val coverHref: String?
    )

    private fun parseContainerOpfPath(xml: String): String? {
        return try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "rootfile") {
                    val path = parser.getAttributeValue(null, "full-path")
                    if (!path.isNullOrBlank()) return path
                }
                event = parser.next()
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun parseOpf(xml: String): OpfMetadata {
        var title = ""
        var author = ""
        var coverMetaId: String? = null
        var coverHref: String? = null
        val manifest = mutableMapOf<String, String>()
        val allManifestHrefs = mutableMapOf<String, String>()
        val spineIds = mutableListOf<String>()

        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            var currentTag = ""
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.lowercase()
                        when (currentTag) {
                            "meta" -> {
                                val metaName = parser.getAttributeValue(null, "name").orEmpty()
                                val metaContent = parser.getAttributeValue(null, "content").orEmpty()
                                if (metaName.equals("cover", ignoreCase = true) && metaContent.isNotBlank()) {
                                    coverMetaId = metaContent
                                }
                            }
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id")
                                val href = parser.getAttributeValue(null, "href")
                                val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                                val properties = parser.getAttributeValue(null, "properties").orEmpty()
                                if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                                    allManifestHrefs[id] = href
                                    if (properties.contains("cover-image", ignoreCase = true) ||
                                        (mediaType.startsWith("image/", ignoreCase = true) &&
                                            id.contains("cover", ignoreCase = true))
                                    ) {
                                        coverHref = href
                                    }
                                    if (mediaType.contains("html") || href.endsWith("html", true)) {
                                        manifest[id] = href
                                    }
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
                        }
                    }
                    XmlPullParser.END_TAG -> currentTag = ""
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }

        if (coverHref == null && coverMetaId != null) {
            coverHref = allManifestHrefs[coverMetaId]
        }

        return OpfMetadata(
            title = title,
            author = author,
            spineHrefs = spineIds.mapNotNull { manifest[it] },
            coverHref = coverHref
        )
    }

    private fun normalizeZipPath(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        val stack = mutableListOf<String>()
        for (p in parts) {
            if (p == "..") {
                if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
            } else {
                stack.add(p)
            }
        }
        return stack.joinToString("/")
    }

    private fun normalizeInputUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun maybeUpgradeAo3FullWorkUrl(url: String): String {
        return if (url.contains("archiveofourown.org/works/", ignoreCase = true) && !url.contains("view_full_work=")) {
            val sep = if ('?' in url) "&" else "?"
            "${url}${sep}view_full_work=true&view_adult=true"
        } else {
            url
        }
    }

    private fun fetchHtml(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Mobile Safari/537.36"
            )
            .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7")
            .build()

        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Falha ao acessar o link (HTTP ${response.code}).")
            }
            response.body?.string() ?: error("A página retornou conteúdo vazio.")
        }
    }

    private fun isFanficOrSerial(url: String, html: String): Boolean {
        val lowUrl = url.lowercase()
        if (lowUrl.contains("archiveofourown.org") ||
            lowUrl.contains("fanfiction.net") ||
            lowUrl.contains("spiritfanfiction.com") ||
            lowUrl.contains("wattpad.com") ||
            lowUrl.contains("royalroad.com") ||
            lowUrl.contains("scribblehub.com")
        ) return true

        return html.contains("id=\"selected_id\"", ignoreCase = true) ||
            html.contains("id=\"chap_select\"", ignoreCase = true) ||
            html.contains("id=\"chapters\"", ignoreCase = true) ||
            Regex("<a[^>]*rel=[\"']next[\"']", RegexOption.IGNORE_CASE).containsMatchIn(html)
    }

    private fun extractCoverUrl(html: String, baseUrl: String): String? {
        val patterns = listOf(
            Regex("<meta[^>]*property=[\"']og:image[\"'][^>]*content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE),
            Regex("<meta[^>]*content=[\"']([^\"']+)[\"'][^>]*property=[\"']og:image[\"']", RegexOption.IGNORE_CASE),
            Regex("<meta[^>]*name=[\"']twitter:image[\"'][^>]*content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE),
            Regex("<link[^>]*rel=[\"']image_src[\"'][^>]*href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE),
            Regex("<img[^>]*(?:class|id)=[\"'][^\"']*cover[^\"']*[\"'][^>]*src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE),
            Regex("<img[^>]*src=[\"']([^\"']+)[\"'][^>]*(?:class|id)=[\"'][^\"']*cover[^\"']*[\"']", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val raw = regex.find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!raw.isNullOrBlank() && !raw.startsWith("data:")) {
                val resolved = resolveAbsoluteUrl(baseUrl, decodeHtmlEntities(raw))
                if (!resolved.isNullOrBlank()) return resolved
            }
        }
        return null
    }

    private fun resolveAbsoluteUrl(baseUrl: String, candidate: String): String? {
        return runCatching {
            URI(baseUrl).resolve(candidate.trim()).toString()
        }.getOrNull()
    }

    private fun downloadCoverAndSampleColor(bookId: String, imageUrl: String): Pair<String?, String?> {
        return runCatching {
            val request = Request.Builder()
                .url(imageUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Mobile Safari/537.36"
                )
                .build()
            val bytes = httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null to null
                val bodyBytes = resp.body?.bytes() ?: return@runCatching null to null
                if (bodyBytes.size > 5 * 1024 * 1024) return@runCatching null to null
                bodyBytes
            }
            val decoded = SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 600, 600) ?: return@runCatching null to null
            val maxDim = 600
            val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * ratio).toInt().coerceAtLeast(1),
                    (decoded.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }

            val destFile = File(coversDir, "${bookId}_cover.jpg")
            FileOutputStream(destFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            val hex = extractDominantHexFromBitmap(scaled)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            destFile.absolutePath to hex
        }.getOrDefault(null to null)
    }

    private fun saveCoverBytesAndSampleColor(bookId: String, bytes: ByteArray): Pair<String?, String?> {
        return runCatching {
            val decoded = SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 600, 600) ?: return@runCatching null to null
            val maxDim = 600
            val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * ratio).toInt().coerceAtLeast(1),
                    (decoded.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
            val destFile = File(coversDir, "${bookId}_cover.jpg")
            FileOutputStream(destFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            val hex = extractDominantHexFromBitmap(scaled)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            destFile.absolutePath to hex
        }.getOrDefault(null to null)
    }

    private fun extractDominantHexFromBitmap(bitmap: Bitmap): String? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)
        val hsv = FloatArray(3)
        var bestScore = -1f
        var bestColor = android.graphics.Color.rgb(27, 34, 56)

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                if (android.graphics.Color.alpha(pixel) >= 180) {
                    android.graphics.Color.colorToHSV(pixel, hsv)
                    val sat = hsv[1]
                    val valB = hsv[2]
                    if (valB in 0.14f..0.96f) {
                        val score = sat * 1.4f + (1f - kotlin.math.abs(valB - 0.55f)) * 0.5f
                        if (score > bestScore) {
                            bestScore = score
                            bestColor = pixel
                        }
                    }
                }
                x += stepX
            }
            y += stepY
        }
        return String.format(
            "#%02X%02X%02X",
            android.graphics.Color.red(bestColor),
            android.graphics.Color.green(bestColor),
            android.graphics.Color.blue(bestColor)
        )
    }

    private fun extractMultiChaptersIfPresent(
        bookId: String,
        baseUrl: String,
        initialHtml: String,
        isFicHint: Boolean
    ): List<ChapterEntity> {
        val inline = extractInlineFicChapters(bookId, initialHtml, baseUrl)
        if (inline.size >= 2 || (isFicHint && inline.isNotEmpty())) {
            return inline
        }

        val tocUrls = extractTocChapterUrls(initialHtml, baseUrl)
        if (tocUrls.size >= 2) {
            val collected = mutableListOf<ChapterEntity>()
            tocUrls.take(60).forEach { chUrl ->
                runCatching {
                    val chHtml = if (chUrl == baseUrl) initialHtml else fetchHtml(chUrl)
                    val idx = collected.size
                    val parsed = extractMainArticleTextAndMedia(
                        html = chHtml,
                        bookId = bookId,
                        chapterKey = "toc_$idx",
                        baseUrl = chUrl
                    )
                    if (parsed.text.length > 40) {
                        val title = extractHeadingFromHtml(chHtml)
                            .ifBlank { extractHtmlTitle(chHtml) }
                            .ifBlank { "Capítulo ${idx + 1}" }
                        collected.add(
                            ChapterEntity(
                                id = "${bookId}_$idx",
                                bookId = bookId,
                                chapterIndex = idx,
                                title = title.take(140),
                                contentText = parsed.text,
                                sourceUrl = chUrl,
                                headingsJson = encodeChapterHeadingsJson(parsed.headings),
                                mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                            )
                        )
                    }
                }
            }
            if (collected.isNotEmpty()) return collected
        }

        if (isFicHint) {
            val firstNext = extractNextChapterUrl(initialHtml, baseUrl)
            if (firstNext != null) {
                val collected = mutableListOf<ChapterEntity>()
                val visited = mutableSetOf(baseUrl)
                val firstParsed = extractMainArticleTextAndMedia(
                    html = initialHtml,
                    bookId = bookId,
                    chapterKey = "serial_0",
                    baseUrl = baseUrl
                )
                if (firstParsed.text.length > 40) {
                    val firstTitle = extractHeadingFromHtml(initialHtml).ifBlank { "Capítulo 1" }
                    collected.add(
                        ChapterEntity(
                            id = "${bookId}_0",
                            bookId = bookId,
                            chapterIndex = 0,
                            title = firstTitle.take(140),
                            contentText = firstParsed.text,
                            sourceUrl = baseUrl,
                            headingsJson = encodeChapterHeadingsJson(firstParsed.headings),
                            mediaBlocksJson = encodeChapterMediaBlocksJson(firstParsed.mediaBlocks)
                        )
                    )
                }
                var nextUrl: String? = firstNext
                while (nextUrl != null && collected.size < 40 && visited.add(nextUrl)) {
                    val pageHtml = runCatching { fetchHtml(nextUrl!!) }.getOrNull() ?: break
                    val idx = collected.size
                    val parsed = extractMainArticleTextAndMedia(
                        html = pageHtml,
                        bookId = bookId,
                        chapterKey = "serial_$idx",
                        baseUrl = nextUrl
                    )
                    if (parsed.text.length > 40) {
                        val chTitle = extractHeadingFromHtml(pageHtml).ifBlank { "Capítulo ${idx + 1}" }
                        collected.add(
                            ChapterEntity(
                                id = "${bookId}_$idx",
                                bookId = bookId,
                                chapterIndex = idx,
                                title = chTitle.take(140),
                                contentText = parsed.text,
                                sourceUrl = nextUrl,
                                headingsJson = encodeChapterHeadingsJson(parsed.headings),
                                mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                            )
                        )
                    }
                    nextUrl = extractNextChapterUrl(pageHtml, nextUrl!!)
                }
                if (collected.isNotEmpty()) return collected
            }
        }

        return emptyList()
    }

    private fun extractInlineFicChapters(bookId: String, html: String, baseUrl: String): List<ChapterEntity> {
        val chapterBlockRegex = Regex(
            "<div[^>]*id=[\"']chapter-\\d+[\"'][^>]*>([\\s\\S]*?)(?=<div[^>]*id=[\"']chapter-\\d+[\"']|<div[^>]*id=[\"']feedback[\"']|$)",
            RegexOption.IGNORE_CASE
        )
        val blocks = chapterBlockRegex.findAll(html).toList()
        if (blocks.isEmpty()) return emptyList()
        val result = mutableListOf<ChapterEntity>()
        blocks.forEach { match ->
            val blockHtml = match.groupValues[1]
            val idx = result.size
            val title = extractHeadingFromHtml(blockHtml).ifBlank { "Capítulo ${idx + 1}" }
            val parsed = htmlToReadableTextHeadingsAndMedia(
                html = blockHtml,
                bookId = bookId,
                chapterKey = "fic_$idx",
                zipEntryLookup = null,
                zipHtmlDir = "",
                baseUrl = baseUrl
            )
            if (parsed.text.length > 40) {
                result.add(
                    ChapterEntity(
                        id = "${bookId}_$idx",
                        bookId = bookId,
                        chapterIndex = idx,
                        title = title.take(140),
                        contentText = parsed.text,
                        sourceUrl = baseUrl,
                        headingsJson = encodeChapterHeadingsJson(parsed.headings),
                        mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                    )
                )
            }
        }
        return result
    }

    private fun extractTocChapterUrls(html: String, baseUrl: String): List<String> {
        val urls = linkedSetOf<String>()
        val baseUri = runCatching { URI(baseUrl) }.getOrNull()

        val selectMatch = Regex(
            "<select[^>]*id=[\"'](?:selected_id|chap_select)[\"'][^>]*>([\\s\\S]*?)</select>",
            RegexOption.IGNORE_CASE
        ).find(html)
        if (selectMatch != null) {
            val selectHtml = selectMatch.groupValues[1]
            val optRegex = Regex("<option[^>]*value=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            val rawValues = optRegex.findAll(selectHtml).map { it.groupValues[1].trim() }.toList()
            for (valStr in rawValues) {
                if (valStr.startsWith("http") || valStr.startsWith("/")) {
                    resolveAbsoluteUrl(baseUrl, valStr)?.let { urls.add(it) }
                } else if (valStr.all { it.isDigit() } && baseUri != null) {
                    val path = baseUri.path.orEmpty()
                    if (baseUrl.contains("archiveofourown.org") && path.contains("/works/")) {
                        val workId = Regex("/works/(\\d+)").find(path)?.groupValues?.getOrNull(1)
                        if (workId != null) {
                            urls.add("https://archiveofourown.org/works/$workId/chapters/$valStr?view_adult=true")
                        }
                    } else if (baseUrl.contains("fanfiction.net") && path.contains("/s/")) {
                        val storyId = Regex("/s/(\\d+)").find(path)?.groupValues?.getOrNull(1)
                        if (storyId != null) {
                            urls.add("https://www.fanfiction.net/s/$storyId/$valStr")
                        }
                    }
                }
            }
            if (urls.size >= 2) return urls.toList()
        }

        val tocBlockRegex = Regex(
            "<(?:ul|ol|div|table)[^>]*(?:id|class)=[\"'][^\"']*(?:chapter-list|chapters|toc|capitulos|indice)[^\"']*[\"'][^>]*>([\\s\\S]*?)</(?:ul|ol|div|table)>",
            RegexOption.IGNORE_CASE
        )
        tocBlockRegex.findAll(html).forEach { m ->
            val inner = m.groupValues[1]
            Regex("<a[^>]*href=[\"']([^\"'#]+)[\"']", RegexOption.IGNORE_CASE).findAll(inner).forEach { a ->
                resolveAbsoluteUrl(baseUrl, decodeHtmlEntities(a.groupValues[1]))?.let { urls.add(it) }
            }
        }
        return urls.toList()
    }

    private fun extractNextChapterUrl(html: String, baseUrl: String): String? {
        val relNext = Regex(
            "<a[^>]*rel=[\"']next[\"'][^>]*href=[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
            ?: Regex(
                "<a[^>]*href=[\"']([^\"']+)[\"'][^>]*rel=[\"']next[\"']",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
        if (!relNext.isNullOrBlank()) {
            return resolveAbsoluteUrl(baseUrl, decodeHtmlEntities(relNext))
        }

        val textNext = Regex(
            "<a[^>]*href=[\"']([^\"'#]+)[\"'][^>]*>\\s*(?:Próximo Capítulo|Pr[oó]ximo|Next Chapter|Next|Seguinte)\\s*(?:→|»|>)?\\s*</a>",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        if (!textNext.isNullOrBlank()) {
            return resolveAbsoluteUrl(baseUrl, decodeHtmlEntities(textNext))
        }
        return null
    }

    private fun extractHtmlTitle(html: String): String {
        val ogTitle = Regex(
            "<meta[^>]*property=[\"']og:title[\"'][^>]*content=[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        if (!ogTitle.isNullOrBlank()) return decodeHtmlEntities(ogTitle).trim()

        val titleTag = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
        return decodeHtmlEntities(titleTag.orEmpty()).replace(Regex("\\s+"), " ").trim()
    }

    private fun extractHtmlAuthor(html: String): String {
        val authorMeta = Regex(
            "<meta[^>]*name=[\"']author[\"'][^>]*content=[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        if (!authorMeta.isNullOrBlank()) return decodeHtmlEntities(authorMeta).trim()

        val relAuthor = Regex(
            "<a[^>]*rel=[\"']author[\"'][^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.groupValues?.getOrNull(1)
        return decodeHtmlEntities(relAuthor.orEmpty().replace(Regex("<[^>]+>"), " ")).trim()
    }

    private fun extractHeadingFromHtml(html: String): String {
        val h = Regex("<h[1-3][^>]*>(.*?)</h[1-3]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1).orEmpty()
        return decodeHtmlEntities(h.replace(Regex("<[^>]+>"), " "))
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
    }

    private data class HtmlExtractedContent(
        val text: String,
        val headings: List<ChapterHeading>,
        val mediaBlocks: List<ChapterMediaBlock>
    )

    private data class SplitChapterSlice(
        val title: String,
        val content: String,
        val headings: List<ChapterHeading>,
        val mediaBlocks: List<ChapterMediaBlock>
    )

    private data class PendingMediaItem(
        val type: ChapterMediaType,
        val placeholderText: String,
        val localImagePath: String?,
        val caption: String,
        val altText: String,
        val tableHeaders: List<String>,
        val tableRows: List<List<String>>
    )

    private fun extractMainArticleTextAndMedia(
        html: String,
        bookId: String,
        chapterKey: String,
        baseUrl: String?
    ): HtmlExtractedContent {
        var cleaned = html
            .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<nav[^>]*>[\\s\\S]*?</nav>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<footer[^>]*>[\\s\\S]*?</footer>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<aside[^>]*>[\\s\\S]*?</aside>", RegexOption.IGNORE_CASE), " ")

        val containerRegexes = listOf(
            Regex("<div[^>]*id=[\"']storytext[\"'][^>]*>([\\s\\S]*?)</div>", RegexOption.IGNORE_CASE),
            Regex("<div[^>]*class=[\"'][^\"']*userstuff[^\"']*[\"'][^>]*>([\\s\\S]*?)</div>", RegexOption.IGNORE_CASE),
            Regex("<article[^>]*>([\\s\\S]*?)</article>", RegexOption.IGNORE_CASE),
            Regex("<main[^>]*>([\\s\\S]*?)</main>", RegexOption.IGNORE_CASE)
        )
        for (regex in containerRegexes) {
            val match = regex.find(cleaned)
            if (match != null && match.groupValues[1].length > 250) {
                cleaned = match.groupValues[1]
                break
            }
        }
        return htmlToReadableTextHeadingsAndMedia(
            html = cleaned,
            bookId = bookId,
            chapterKey = chapterKey,
            zipEntryLookup = null,
            zipHtmlDir = "",
            baseUrl = baseUrl
        )
    }

    private fun htmlToReadableText(html: String): String =
        htmlToReadableTextHeadingsAndMedia(
            html = html,
            bookId = "",
            chapterKey = "plain",
            zipEntryLookup = null,
            zipHtmlDir = "",
            baseUrl = null
        ).text

    private fun htmlToReadableTextHeadingsAndMedia(
        html: String,
        bookId: String,
        chapterKey: String,
        zipEntryLookup: ((String) -> ByteArray?)?,
        zipHtmlDir: String,
        baseUrl: String?
    ): HtmlExtractedContent {
        var working = html
            .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<!--([\\s\\S]*?)-->"), "")

        val pendingMedia = mutableListOf<PendingMediaItem>()
        var figureCounter = 1
        var tableCounter = 1

        val tableRegex = Regex("<table[^>]*>([\\s\\S]*?)</table>", RegexOption.IGNORE_CASE)
        working = tableRegex.replace(working) { match ->
            val tableHtml = match.groupValues[1]
            val caption = Regex("<caption[^>]*>([\\s\\S]*?)</caption>", RegexOption.IGNORE_CASE)
                .find(tableHtml)?.groupValues?.getOrNull(1)
                ?.let { stripTagsClean(it) }.orEmpty()

            val headers = mutableListOf<String>()
            val rows = mutableListOf<List<String>>()
            Regex("<tr[^>]*>([\\s\\S]*?)</tr>", RegexOption.IGNORE_CASE).findAll(tableHtml).forEach { trMatch ->
                val trHtml = trMatch.groupValues[1]
                val thCells = Regex("<th[^>]*>([\\s\\S]*?)</th>", RegexOption.IGNORE_CASE)
                    .findAll(trHtml).map { stripTagsClean(it.groupValues[1]) }.toList()
                val tdCells = Regex("<td[^>]*>([\\s\\S]*?)</td>", RegexOption.IGNORE_CASE)
                    .findAll(trHtml).map { stripTagsClean(it.groupValues[1]) }.toList()
                if (thCells.isNotEmpty() && headers.isEmpty()) {
                    headers.addAll(thCells)
                } else if (tdCells.isNotEmpty()) {
                    rows.add(tdCells)
                } else if (thCells.isNotEmpty()) {
                    rows.add(thCells)
                }
            }

            if (headers.isEmpty() && rows.isEmpty()) {
                ""
            } else {
                val idx = pendingMedia.size
                val tNum = tableCounter++
                val speechText = buildTableSpeechSummary(tNum, caption, headers, rows)
                pendingMedia.add(
                    PendingMediaItem(
                        type = ChapterMediaType.TABLE,
                        placeholderText = speechText,
                        localImagePath = null,
                        caption = caption.ifBlank { "Tabela $tNum" },
                        altText = "",
                        tableHeaders = headers,
                        tableRows = rows
                    )
                )
                "\n\n[[GLOW_MEDIA:$idx]]\n\n"
            }
        }

        if (bookId.isNotBlank()) {
            val figureRegex = Regex("<figure[^>]*>([\\s\\S]*?)</figure>", RegexOption.IGNORE_CASE)
            working = figureRegex.replace(working) { match ->
                val figHtml = match.groupValues[1]
                val imgTag = Regex("<(?:img|image)\\b[^>]*>", RegexOption.IGNORE_CASE).find(figHtml)?.value
                val caption = Regex("<figcaption[^>]*>([\\s\\S]*?)</figcaption>", RegexOption.IGNORE_CASE)
                    .find(figHtml)?.groupValues?.getOrNull(1)?.let { stripTagsClean(it) }.orEmpty()
                if (imgTag == null) {
                    if (caption.isNotBlank()) "\n\n$caption\n\n" else ""
                } else {
                    val src = extractImgSrc(imgTag)
                    val alt = extractHtmlAttr(imgTag, "alt").orEmpty()
                    val savedPath = resolveAndSaveHtmlImage(
                        src = src,
                        bookId = bookId,
                        chapterKey = chapterKey,
                        index = pendingMedia.size,
                        zipEntryLookup = zipEntryLookup,
                        zipHtmlDir = zipHtmlDir,
                        baseUrl = baseUrl
                    )
                    if (savedPath == null && caption.isBlank() && alt.isBlank()) {
                        ""
                    } else {
                        val fNum = figureCounter++
                        val label = caption.ifBlank { alt }.ifBlank { "Ilustração do texto" }
                        val idx = pendingMedia.size
                        pendingMedia.add(
                            PendingMediaItem(
                                type = ChapterMediaType.FIGURE,
                                placeholderText = "[Figura $fNum: $label]",
                                localImagePath = savedPath,
                                caption = caption.ifBlank { alt },
                                altText = alt,
                                tableHeaders = emptyList(),
                                tableRows = emptyList()
                            )
                        )
                        "\n\n[[GLOW_MEDIA:$idx]]\n\n"
                    }
                }
            }

            val imgRegex = Regex("<(?:img|image)\\b[^>]*>", RegexOption.IGNORE_CASE)
            working = imgRegex.replace(working) { match ->
                val tag = match.value
                val src = extractImgSrc(tag)
                val alt = extractHtmlAttr(tag, "alt") ?: extractHtmlAttr(tag, "title").orEmpty()
                val widthAttr = extractHtmlAttr(tag, "width")?.filter { it.isDigit() }?.toIntOrNull()
                val heightAttr = extractHtmlAttr(tag, "height")?.filter { it.isDigit() }?.toIntOrNull()
                if ((widthAttr != null && widthAttr < 16) || (heightAttr != null && heightAttr < 16)) {
                    ""
                } else {
                    val savedPath = resolveAndSaveHtmlImage(
                        src = src,
                        bookId = bookId,
                        chapterKey = chapterKey,
                        index = pendingMedia.size,
                        zipEntryLookup = zipEntryLookup,
                        zipHtmlDir = zipHtmlDir,
                        baseUrl = baseUrl
                    )
                    if (savedPath == null && alt.isBlank()) {
                        ""
                    } else {
                        val fNum = figureCounter++
                        val label = alt.ifBlank { "Figura do livro" }
                        val idx = pendingMedia.size
                        pendingMedia.add(
                            PendingMediaItem(
                                type = ChapterMediaType.IMAGE,
                                placeholderText = "[Figura $fNum: $label]",
                                localImagePath = savedPath,
                                caption = alt,
                                altText = alt,
                                tableHeaders = emptyList(),
                                tableRows = emptyList()
                            )
                        )
                        "\n\n[[GLOW_MEDIA:$idx]]\n\n"
                    }
                }
            }
        }

        val headingRegex = Regex("<h([1-4])[^>]*>([\\s\\S]*?)</h\\1>", RegexOption.IGNORE_CASE)
        val markedHeadings = headingRegex.replace(working) { match ->
            val level = match.groupValues[1].toIntOrNull() ?: 2
            val innerText = decodeHtmlEntities(match.groupValues[2].replace(Regex("<[^>]+>"), " "))
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(120)
            if (innerText.isBlank()) "\n\n"
            else "\n\n[[GLOW_H$level:$innerText]]\n\n"
        }

        val withBreaks = markedHeadings
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n[[GLOW_BR]]\n")
            .replace(Regex("</(p|div|h1|h2|h3|h4|h5|h6|li|blockquote|section|article|tr)>", RegexOption.IGNORE_CASE), "\n\n[[GLOW_P]]\n\n")
            .replace(Regex("<(p|div|blockquote|section|article|li)\\b[^>]*>", RegexOption.IGNORE_CASE), "\n\n[[GLOW_P]]\n\n")
            .replace(Regex("<[^>]+>"), " ")

        val decoded = decodeHtmlEntities(withBreaks)
            .replace('\u00A0', ' ')
            .replace("\u00AD", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val rawBlocks = decoded.split(Regex("\\[\\[GLOW_P\\]\\]"))
        val rebuilt = StringBuilder()
        for (rawBlock in rawBlocks) {
            val cleanedBlock = rawBlock
                .replace(Regex("-\\s*\\n\\s*"), "")
                .replace(Regex("[ \\t\\x0B\\f\\n]+"), " ")
                .replace("[[GLOW_BR]]", "\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
                .trim()
            if (cleanedBlock.isNotEmpty()) {
                if (rebuilt.isNotEmpty()) rebuilt.append("\n\n")
                rebuilt.append(cleanedBlock)
            }
        }
        val normalized = rebuilt.toString()
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        val headingMarkerRegex = Regex("^\\[\\[GLOW_H([1-4]):(.*?)\\]\\]$")
        val mediaMarkerRegex = Regex("\\[\\[GLOW_MEDIA:(\\d+)\\]\\]")
        val sb = StringBuilder()
        val headings = mutableListOf<ChapterHeading>()
        val mediaBlocks = mutableListOf<ChapterMediaBlock>()
        val paragraphs = normalized.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }

        for (p in paragraphs) {
            val hMatch = headingMarkerRegex.matchEntire(p)
            if (hMatch != null) {
                val level = hMatch.groupValues[1].toIntOrNull() ?: 2
                val title = hMatch.groupValues[2].trim()
                if (title.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append("\n\n")
                    val offset = sb.length
                    sb.append(title)
                    headings.add(ChapterHeading(title = title, charOffset = offset, level = level))
                }
                continue
            }

            if (sb.isNotEmpty()) sb.append("\n\n")
            var cursor = 0
            val matches = mediaMarkerRegex.findAll(p).toList()
            if (matches.isEmpty()) {
                sb.append(p)
            } else {
                for (m in matches) {
                    val before = p.substring(cursor, m.range.first).trim()
                    if (before.isNotEmpty()) {
                        sb.append(before).append("\n\n")
                    }
                    val mediaIdx = m.groupValues[1].toIntOrNull()
                    val item = mediaIdx?.let { pendingMedia.getOrNull(it) }
                    if (item != null) {
                        val anchorStart = sb.length
                        sb.append(item.placeholderText)
                        val anchorEnd = sb.length
                        mediaBlocks.add(
                            ChapterMediaBlock(
                                id = "${chapterKey}_m$mediaIdx",
                                type = item.type,
                                anchorCharStart = anchorStart,
                                anchorCharEnd = anchorEnd,
                                localImagePath = item.localImagePath,
                                caption = item.caption,
                                altText = item.altText,
                                tableHeaders = item.tableHeaders,
                                tableRows = item.tableRows
                            )
                        )
                    }
                    cursor = m.range.last + 1
                }
                val after = p.substring(cursor).trim()
                if (after.isNotEmpty()) {
                    sb.append("\n\n").append(after)
                }
            }
        }
        return HtmlExtractedContent(
            text = sb.toString().trim(),
            headings = headings,
            mediaBlocks = mediaBlocks
        )
    }

    private fun buildTableSpeechSummary(
        tableNum: Int,
        caption: String,
        headers: List<String>,
        rows: List<List<String>>
    ): String {
        val sb = StringBuilder()
        sb.append("[Tabela $tableNum")
        if (caption.isNotBlank()) sb.append(" — $caption")
        sb.append(": ")
        if (headers.isNotEmpty()) {
            sb.append("Colunas: ").append(headers.joinToString(", ")).append(". ")
        }
        rows.take(12).forEachIndexed { rIdx, row ->
            val rowDesc = if (headers.isNotEmpty() && headers.size == row.size) {
                row.mapIndexed { cIdx, cell -> "${headers[cIdx]}: $cell" }.joinToString(", ")
            } else {
                row.joinToString(", ")
            }
            if (rowDesc.isNotBlank()) {
                sb.append("Linha ${rIdx + 1}: $rowDesc. ")
            }
        }
        if (rows.size > 12) {
            sb.append("Mais ${rows.size - 12} linhas.")
        }
        sb.append("]")
        return sb.toString()
    }

    private fun stripTagsClean(raw: String): String =
        decodeHtmlEntities(raw.replace(Regex("<[^>]+>"), " "))
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun extractImgSrc(tag: String): String? =
        extractHtmlAttr(tag, "src")
            ?: extractHtmlAttr(tag, "data-src")
            ?: extractHtmlAttr(tag, "xlink:href")
            ?: extractHtmlAttr(tag, "href")

    private fun extractHtmlAttr(tag: String, attrName: String): String? {
        val regex = Regex(
            "(?:^|\\s)${Regex.escape(attrName)}\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
            RegexOption.IGNORE_CASE
        )
        val match = regex.find(tag) ?: return null
        val raw = match.groupValues[1].ifBlank { match.groupValues[2] }.ifBlank { match.groupValues[3] }
        return decodeHtmlEntities(raw).trim().takeIf { it.isNotBlank() }
    }

    private fun resolveAndSaveHtmlImage(
        src: String?,
        bookId: String,
        chapterKey: String,
        index: Int,
        zipEntryLookup: ((String) -> ByteArray?)?,
        zipHtmlDir: String,
        baseUrl: String?
    ): String? {
        if (src.isNullOrBlank()) return null
        return runCatching {
            val bytes: ByteArray? = when {
                src.startsWith("data:image", ignoreCase = true) -> {
                    val b64 = src.substringAfter("base64,", "")
                    if (b64.isNotBlank()) Base64.decode(b64, Base64.DEFAULT) else null
                }
                zipEntryLookup != null -> {
                    val cleanSrc = src.substringBefore('#').substringBefore('?')
                    val resolved = normalizeZipPath(zipHtmlDir + cleanSrc)
                    zipEntryLookup(resolved) ?: zipEntryLookup(cleanSrc)
                }
                baseUrl != null -> {
                    val absUrl = resolveAbsoluteUrl(baseUrl, src) ?: return@runCatching null
                    val req = Request.Builder()
                        .url(absUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15)")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) null
                        else resp.body?.bytes()?.takeIf { it.size in 128..(6 * 1024 * 1024) }
                    }
                }
                else -> null
            }
            if (bytes == null || bytes.isEmpty()) return@runCatching null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth in 1 until 24 || opts.outHeight in 1 until 24) return@runCatching null

            val decoded = SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 1280, 1280) ?: return@runCatching null
            val maxDim = 1280
            val outBmp = if (decoded.width > maxDim || decoded.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * ratio).toInt().coerceAtLeast(1),
                    (decoded.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
            val dest = File(bookMediaDir(bookId), "${chapterKey}_img_${index}.jpg")
            FileOutputStream(dest).use { out ->
                outBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            if (outBmp !== decoded) outBmp.recycle()
            decoded.recycle()
            dest.absolutePath
        }.getOrNull()
    }

    private fun splitTextWithHeadingsAndMediaIntoChapters(
        text: String,
        headings: List<ChapterHeading>,
        mediaBlocks: List<ChapterMediaBlock>,
        defaultPrefix: String,
        maxCharsPerChapter: Int
    ): List<SplitChapterSlice> {
        val rawChapters = splitTextIntoChapters(text, defaultPrefix, maxCharsPerChapter)
        if (rawChapters.size <= 1) {
            val title = rawChapters.firstOrNull()?.first ?: "$defaultPrefix 1"
            return listOf(SplitChapterSlice(title, text, headings, mediaBlocks))
        }
        var searchCursor = 0
        return rawChapters.map { (chTitle, chBody) ->
            val foundStart = text.indexOf(chBody.take(80), startIndex = searchCursor)
                .takeIf { it >= 0 } ?: searchCursor
            val foundEnd = (foundStart + chBody.length).coerceAtMost(text.length)
            searchCursor = foundEnd

            val localHeadings = headings.mapNotNull { h ->
                if (h.charOffset in foundStart until foundEnd) {
                    h.copy(charOffset = (h.charOffset - foundStart).coerceAtLeast(0))
                } else null
            }
            val localMedia = mediaBlocks.mapNotNull { m ->
                if (m.anchorCharStart in foundStart until foundEnd) {
                    m.copy(
                        anchorCharStart = (m.anchorCharStart - foundStart).coerceAtLeast(0),
                        anchorCharEnd = (m.anchorCharEnd - foundStart).coerceAtLeast(0)
                    )
                } else null
            }
            SplitChapterSlice(chTitle, chBody, localHeadings, localMedia)
        }
    }

    private fun decodeHtmlEntities(input: String): String {
        var result = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "...")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&aacute;", "á").replace("&Aacute;", "Á")
            .replace("&agrave;", "à").replace("&Agrave;", "À")
            .replace("&acirc;", "â").replace("&Acirc;", "Â")
            .replace("&atilde;", "ã").replace("&Atilde;", "Ã")
            .replace("&eacute;", "é").replace("&Eacute;", "É")
            .replace("&ecirc;", "ê").replace("&Ecirc;", "Ê")
            .replace("&iacute;", "í").replace("&Iacute;", "Í")
            .replace("&oacute;", "ó").replace("&Oacute;", "Ó")
            .replace("&ocirc;", "ô").replace("&Ocirc;", "Ô")
            .replace("&otilde;", "õ").replace("&Otilde;", "Õ")
            .replace("&uacute;", "ú").replace("&Uacute;", "Ú")
            .replace("&ccedil;", "ç").replace("&Ccedil;", "Ç")

        result = Regex("&#(\\d+);").replace(result) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
        }
        result = Regex("&#x([0-9a-fA-F]+);").replace(result) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: ""
        }
        return result
    }

    private fun splitTextIntoChapters(
        text: String,
        defaultPrefix: String,
        maxCharsPerChapter: Int
    ): List<Pair<String, String>> {
        val paragraphs = text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return listOf("$defaultPrefix 1" to text)

        val chapterHeadingRegex = Regex(
            "^(cap[ií]tulo|chapter|parte|part|se[çc][ãa]o|liv[ro]+)\\s+([0-9ivxlcdm]+.*)?$",
            RegexOption.IGNORE_CASE
        )

        val chapters = mutableListOf<Pair<String, String>>()
        var currentTitle = "$defaultPrefix 1"
        val currentBody = StringBuilder()

        for (p in paragraphs) {
            val isHeading = p.length < 80 && chapterHeadingRegex.matches(p.lines().first().trim())
            if ((isHeading && currentBody.isNotEmpty()) || currentBody.length + p.length > maxCharsPerChapter) {
                if (currentBody.isNotEmpty()) {
                    chapters.add(currentTitle to currentBody.toString().trim())
                    currentBody.clear()
                    currentTitle = if (isHeading) p.lines().first().trim() else "$defaultPrefix ${chapters.size + 1}"
                    if (isHeading) continue
                } else if (isHeading) {
                    currentTitle = p.lines().first().trim()
                    continue
                }
            }
            if (currentBody.isNotEmpty()) currentBody.append("\n\n")
            currentBody.append(p)
        }

        if (currentBody.isNotEmpty()) {
            chapters.add(currentTitle to currentBody.toString().trim())
        }
        return chapters
    }

    private fun resolveFileName(uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }

    private fun pickCoverColor(title: String): String {
        val palette = listOf("#1B2238", "#2E4A3E", "#6B2D26", "#3D2B56", "#234966", "#5C4024")
        val index = (title.hashCode() and 0x7FFFFFFF) % palette.size
        return palette[index]
    }

    fun createStarterPortugueseBook(): ConvertedBookBundle {
        val bookId = "classic_dom_casmurro_pt"
        val book = BookEntity(
            id = bookId,
            title = "Dom Casmurro",
            author = "Machado de Assis",
            format = "EPUB",
            coverColorHex = "#1B2238",
            collectionTag = "Clássicos",
            totalChapters = 3,
            isOfflineAvailable = true
        )
        val chapters = listOf(
            ChapterEntity(
                id = "${bookId}_0",
                bookId = bookId,
                chapterIndex = 0,
                title = "Capítulo I — Do Título",
                contentText = """
                    Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro, que eu conheço de vista e de chapéu. Cumprimentou-me, sentou-se ao pé de mim, falou da Lua e dos ministros, e acabou recitando-me versos.
                    
                    A viagem era curta, e os versos pode ser que não fossem inteiramente maus. Sucedeu, porém, que, como eu estava cansado, fechei os olhos três ou quatro vezes; tanto bastou para que ele interrompesse a leitura e metesse os versos no bolso.
                    
                    — Continue, disse eu acordando.
                    — Já acabei, murmurou ele.
                    — São muito bonitos.
                    
                    Vi-lhe fazer um gesto para tirá-los outra vez do bolso, mas não passou do gesto; estava amuado. No dia seguinte entrou a dizer de mim nomes feios, e acabou alcunhando-me Dom Casmurro. Os vizinhos, que não gostam dos meus hábitos reclusos e calados, deram curso à alcunha, que afinal pegou.
                """.trimIndent()
            ),
            ChapterEntity(
                id = "${bookId}_1",
                bookId = bookId,
                chapterIndex = 1,
                title = "Capítulo II — Do Livro",
                contentText = """
                    Agora que expliquei o título, passo a escrever o livro. Antes disso, porém, digamos os motivos que me põem a pena na mão.
                    
                    Vivo só, com um criado. A casa em que moro é própria; fi-la construir de propósito, levado de um desejo tão particular que me vexa imprimi-lo, mas vá lá. Um dia, há bastantes anos, lembrou-me reproduzir no Engenho Novo a casa em que me criei na antiga Rua de Matacavalos, dando-lhe o mesmo aspecto e economia daquela outra, que desapareceu.
                    
                    O meu fim evidente era atar as duas pontas da vida, e restaurar na velhice a adolescência. Pois, senhor, não consegui recompor o que foi nem o que fui. Em tudo, se o rosto é igual, a fisionomia é diferente. Se só me faltassem os outros, vá; um homem consola-se mais ou menos das pessoas que perde; mas falto eu mesmo, e esta lacuna é tudo.
                """.trimIndent()
            ),
            ChapterEntity(
                id = "${bookId}_2",
                bookId = bookId,
                chapterIndex = 2,
                title = "Capítulo III — A Denúncia",
                contentText = """
                    Ia a entrar na sala de visitas, quando ouvi proferir o meu nome e escondi-me atrás da porta. A casa era a da Rua de Matacavalos, o mês novembro, o ano é que é um tanto remoto, mas eu não hesitei em ouvir a conversa entre minha mãe e José Dias.
                    
                    — Dona Glória, a senhora persiste na ideia de meter o nosso Bentinho no seminário? É mais que tempo, e já agora pode haver uma dificuldade.
                    — Que dificuldade?
                    — Uma grande dificuldade. Bentinho e Capitu estão muito pegados um ao outro.
                    
                    Fiquei atordoado. Até aquele momento, eu nunca tinha pensado no sentido profundo daquela amizade de infância, nem imaginava que os olhos de ressaca de Capitu pudessem despertar tamanho alvoroço na casa tranquila onde crescemos juntos.
                """.trimIndent()
            )
        )
        return ConvertedBookBundle(book, chapters)
    }
}
