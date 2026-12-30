package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.ChapterHeading
import com.example.data.local.ChapterMediaBlock
import com.example.data.local.ChapterMediaType
import com.example.data.local.encodeChapterHeadingsJson
import com.example.data.local.encodeChapterMediaBlocksJson
import com.example.data.local.encodePdfWordBoxesJson
import com.example.data.local.parseChapterHeadingsJson
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.data.remote.GeminiReaderService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ConvertedBookBundle(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val remoteCoverUrl: String? = null
)

data class BookUpdateCheckResult(
    val newChapters: List<ChapterEntity>,
    val updatedCoverImagePath: String?,
    val updatedCoverColorHex: String?,
    val checkedAtMillis: Long
)

class DocumentConversionEngine(private val context: Context) {

    internal val appContext: Context
        get() = context.applicationContext

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val mediaHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val booksDir: File
        get() = File(context.filesDir, "books").apply { mkdirs() }

    private val coversDir: File
        get() = File(context.filesDir, "covers").apply { mkdirs() }

    private fun bookMediaDir(bookId: String): File =
        File(context.filesDir, "book_media/$bookId").apply { mkdirs() }

    suspend fun importFromUri(uri: Uri): Result<ConvertedBookBundle> = withContext(Dispatchers.IO) {
        var localFile: File? = null
        try {
            val fileName = resolveFileName(uri) ?: "documento_${System.currentTimeMillis()}"
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()

            val format = ExtendedFormatsParser.detectDocumentFormat(fileName, mime)

            val bookId = "bk_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val destFile = File(booksDir, "${bookId}.${format.lowercase()}")
            localFile = destFile

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).buffered(32 * 1024).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: return@withContext Result.failure(IllegalStateException("Não foi possível abrir o arquivo selecionado."))

            val fallbackTitle = fileName
                .replace(Regex("\\.fb2\\.zip$", RegexOption.IGNORE_CASE), "")
                .substringBeforeLast('.')
                .ifBlank { "Livro Importado" }
            val bundle = when (format) {
                "EPUB" -> parseEpub(bookId, destFile, fallbackTitle)
                "PDF" -> parsePdf(bookId, destFile, fallbackTitle)
                "MOBI" -> parseMobi(bookId, destFile, fallbackTitle)
                "FB2", "DOCX", "ODT", "RTF", "HTML", "MD", "CBZ" ->
                    parseExtendedFormat(bookId, destFile, format, fallbackTitle)
                else -> parseTxt(bookId, destFile, fallbackTitle)
            }
            Result.success(bundle)
        } catch (e: kotlinx.coroutines.CancellationException) {
            runCatching { localFile?.delete() }
            throw e
        } catch (t: Throwable) {
            runCatching { localFile?.delete() }
            if (t is OutOfMemoryError) {
                runCatching { System.gc() }
            }
            Result.failure(if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Erro ao abrir arquivo."))
        }
    }

    private val fanficScraperRegistry by lazy {
        FanficScraperRegistry.createDefault(
            context = context,
            fetchHtml = { targetUrl -> fetchHtml(targetUrl) },
            fetchRawJson = { targetUrl -> fetchRawJson(targetUrl) }
        )
    }

    private fun isKnownFanficDomain(url: String): Boolean {
        val low = url.lowercase()
        return low.contains("archiveofourown.org") ||
            low.contains("fanfiction.net") ||
            low.contains("fictionpress.com") ||
            low.contains("spiritfanfiction.com") ||
            low.contains("spiritfanfics.com") ||
            low.contains("fanfiction.com.br") ||
            low.contains("wattpad.com") ||
            low.contains("royalroad.com") ||
            low.contains("scribblehub.com")
    }

    private suspend fun buildBookBundleFromFanficWork(
        bookId: String,
        normalizedUrl: String,
        work: FanficWork,
        autoUpdateOverride: Boolean?,
        deferPostProcessing: Boolean = false,
        onStage: (String) -> Unit = {}
    ): ConvertedBookBundle? {
        onStage("Preparando capítulos (${work.chapters.size})...")
        val chapters = mutableListOf<ChapterEntity>()
        work.chapters.forEachIndexed { _, fc ->
            currentCoroutineContext().ensureActive()
            val parsed = htmlToReadableTextHeadingsAndMedia(
                html = fc.contentHtml,
                bookId = bookId,
                chapterKey = "fic_${chapters.size}",
                zipEntryLookup = null,
                zipHtmlDir = "",
                baseUrl = fc.sourceUrl.ifBlank { normalizedUrl },
                downloadRemoteImages = !deferPostProcessing
            )
            val cleanedText = stripTrailingArticleNoise(parsed.text)
            if (cleanedText.length > 20) {
                val chIdx = chapters.size
                chapters.add(
                    ChapterEntity(
                        id = "${bookId}_$chIdx",
                        bookId = bookId,
                        chapterIndex = chIdx,
                        title = fc.title.trim().ifBlank { "Capítulo ${chIdx + 1}" }.take(140),
                        contentText = cleanedText,
                        sourceUrl = fc.sourceUrl.ifBlank { normalizedUrl },
                        headingsJson = encodeChapterHeadingsJson(parsed.headings),
                        mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                    )
                )
            }
        }
        if (chapters.isEmpty()) return null

        val title = work.title.trim().ifBlank { work.siteName.ifBlank { "Fanfic" } }
        val author = work.author.trim().ifBlank { work.siteName.ifBlank { "Web" } }
        val collectionTag = if (isKnownFanficDomain(normalizedUrl) || chapters.size > 1) "Fanfics" else "Artigos Web"
        val autoUpdate = autoUpdateOverride ?: true

        var (coverImagePath, sampledHex) = if (!deferPostProcessing && !work.coverUrl.isNullOrBlank()) {
            onStage("Baixando capa...")
            downloadCoverAndSampleColor(bookId, work.coverUrl)
        } else {
            null to null
        }
        if (coverImagePath == null) {
            val (smartPath, smartHex) = SmartCoverGenerator(context).generateCover(
                bookId = bookId,
                title = title,
                author = author,
                format = "WEB",
                collectionTag = collectionTag
            )
            coverImagePath = smartPath
            sampledHex = sampledHex ?: smartHex
        }
        val coverColorHex = sampledHex ?: pickCoverColor(title)

        val book = BookEntity(
            id = bookId,
            title = title.take(200),
            author = author.take(120),
            format = "WEB",
            localFilePath = null,
            coverColorHex = coverColorHex,
            coverImagePath = coverImagePath,
            sourceUrl = normalizedUrl,
            collectionTag = collectionTag,
            totalChapters = chapters.size,
            pdfReflowEnabled = true,
            isOfflineAvailable = true,
            autoUpdateChapters = autoUpdate,
            lastCheckedAtMillis = System.currentTimeMillis(),
            newChaptersCount = 0,
            lastReadAtMillis = System.currentTimeMillis()
        )
        if (deferPostProcessing) {
            return ConvertedBookBundle(
                book = book,
                chapters = chapters,
                remoteCoverUrl = work.coverUrl?.takeIf { it.isNotBlank() }
            )
        }
        onStage("Gerando arquivo offline...")
        val epubFile = File(booksDir, "$bookId.epub")
        BookExportEngine(context).writeEpubToFile(book, chapters, epubFile)
        return ConvertedBookBundle(
            book = book.copy(localFilePath = epubFile.absolutePath),
            chapters = chapters,
            remoteCoverUrl = work.coverUrl?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun fetchRemoteCoverForBook(bookId: String, coverUrl: String): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
            if (coverUrl.isBlank()) return@withContext null to null
            downloadCoverAndSampleColor(bookId, coverUrl)
        }

    suspend fun buildOfflineEpubForBook(book: BookEntity, chapters: List<ChapterEntity>): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val epubFile = File(booksDir, "${book.id}.epub")
                BookExportEngine(context).writeEpubToFile(book, chapters, epubFile)
                epubFile.absolutePath
            }.getOrNull()
        }

    suspend fun importFromWebUrl(
        rawUrl: String,
        autoUpdateOverride: Boolean? = null,
        deferPostProcessing: Boolean = false,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> },
        onStage: (String) -> Unit = {}
    ): Result<ConvertedBookBundle> = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = normalizeInputUrl(rawUrl)
            val bookId = "web_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            if (isKnownFanficDomain(normalizedUrl)) {
                val fanficWork = runCatching {
                    fanficScraperRegistry.extractAllChapters(normalizedUrl, onProgress)
                }.getOrNull()
                currentCoroutineContext().ensureActive()
                if (fanficWork != null && fanficWork.chapters.isNotEmpty()) {
                    val bundle = buildBookBundleFromFanficWork(
                        bookId = bookId,
                        normalizedUrl = normalizedUrl,
                        work = fanficWork,
                        autoUpdateOverride = autoUpdateOverride,
                        deferPostProcessing = deferPostProcessing,
                        onStage = onStage
                    )
                    if (bundle != null) {
                        return@withContext Result.success(bundle)
                    }
                }
            }

            val effectiveUrl = maybeUpgradeAo3FullWorkUrl(normalizedUrl)
            val html = fetchHtml(effectiveUrl)
            currentCoroutineContext().ensureActive()
            val siteName = extractSiteNameFromHtml(html, normalizedUrl)
            val rawTitle = extractHtmlTitle(html)
            val rawAuthor = extractHtmlAuthor(html)
            val (cleanTitle, cleanAuthor) = cleanWebTitleAndAuthor(
                rawTitle = rawTitle,
                rawAuthor = rawAuthor,
                url = normalizedUrl
            )
            val title = cleanTitle.ifBlank { siteName }
            val isFic = isFanficOrSerial(normalizedUrl, html)
            val resolvedAuthorFallback = cleanAuthor.ifBlank { siteName }

            if (isFic) {
                val canonInitial = canonicalUrlForDedup(effectiveUrl)
                val genericScraper = GenericTocFanficScraper(
                    fetchHtml = { target ->
                        if (canonicalUrlForDedup(target) == canonInitial) html else fetchHtml(target)
                    }
                )
                val genericWork = runCatching {
                    genericScraper.extractAllChapters(effectiveUrl, onProgress)
                }.getOrNull()
                currentCoroutineContext().ensureActive()
                if (genericWork != null && genericWork.chapters.isNotEmpty()) {
                    val bundle = buildBookBundleFromFanficWork(
                        bookId = bookId,
                        normalizedUrl = normalizedUrl,
                        work = genericWork,
                        autoUpdateOverride = autoUpdateOverride,
                        deferPostProcessing = deferPostProcessing,
                        onStage = onStage
                    )
                    if (bundle != null) {
                        return@withContext Result.success(bundle)
                    }
                }
            }

            val extractedChapters = extractMultiChaptersIfPresent(
                bookId = bookId,
                baseUrl = effectiveUrl,
                initialHtml = html,
                isFicHint = isFic
            )

            val attributionHeader = buildWebAttributionHeader(siteName, cleanAuthor)

            val chapters = if (extractedChapters.isNotEmpty()) {
                extractedChapters
            } else {
                val parsed = extractMainArticleTextAndMedia(
                    html = html,
                    bookId = bookId,
                    chapterKey = "article",
                    baseUrl = effectiveUrl
                )
                val cleanedArticleText = stripTrailingArticleNoise(parsed.text)
                if (cleanedArticleText.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("Não foi possível extrair texto legível deste link.")
                    )
                }
                if (isFic) {
                    val chTitle = extractHeadingFromHtml(html).ifBlank { title }.ifBlank { "Capítulo 1" }
                    listOf(
                        ChapterEntity(
                            id = "${bookId}_0",
                            bookId = bookId,
                            chapterIndex = 0,
                            title = chTitle.take(140),
                            contentText = cleanedArticleText,
                            sourceUrl = normalizedUrl,
                            headingsJson = encodeChapterHeadingsJson(parsed.headings),
                            mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                        )
                    )
                } else {
                    val textWithMeta = if (attributionHeader.isNotBlank()) {
                        "$attributionHeader\n\n$cleanedArticleText"
                    } else {
                        cleanedArticleText
                    }
                    val offsetShift = textWithMeta.length - cleanedArticleText.length
                    val shiftedHeadings = parsed.headings.map { it.copy(charOffset = it.charOffset + offsetShift) }
                    val shiftedMedia = parsed.mediaBlocks.map {
                        it.copy(
                            anchorCharStart = it.anchorCharStart + offsetShift,
                            anchorCharEnd = it.anchorCharEnd + offsetShift
                        )
                    }
                    splitTextWithHeadingsAndMediaIntoChapters(
                        text = textWithMeta,
                        headings = shiftedHeadings,
                        mediaBlocks = shiftedMedia,
                        defaultPrefix = "Parte",
                        maxCharsPerChapter = 36_000
                    ).mapIndexed { idx, slice ->
                        ChapterEntity(
                            id = "${bookId}_$idx",
                            bookId = bookId,
                            chapterIndex = idx,
                            title = if (idx == 0) title.take(140) else slice.title,
                            contentText = slice.content,
                            sourceUrl = normalizedUrl,
                            headingsJson = encodeChapterHeadingsJson(slice.headings),
                            mediaBlocksJson = encodeChapterMediaBlocksJson(slice.mediaBlocks)
                        )
                    }
                }
            }

            val resolvedIsSerial = isFic || (chapters.size > 1 && chapters.any { !it.sourceUrl.isNullOrBlank() && canonicalUrlForDedup(it.sourceUrl!!) != canonicalUrlForDedup(normalizedUrl) })
            val autoUpdate = autoUpdateOverride ?: resolvedIsSerial
            val collectionTag = if (resolvedIsSerial) "Fanfics" else "Artigos Web"

            val coverUrl = extractCoverUrl(html, effectiveUrl)
            var (coverImagePath, sampledHex) = if (!deferPostProcessing && !coverUrl.isNullOrBlank()) {
                onStage("Baixando capa...")
                downloadCoverAndSampleColor(bookId, coverUrl)
            } else {
                null to null
            }
            if (coverImagePath == null) {
                val (smartPath, smartHex) = SmartCoverGenerator(context).generateCover(
                    bookId = bookId,
                    title = title,
                    author = resolvedAuthorFallback,
                    format = "WEB",
                    collectionTag = collectionTag
                )
                coverImagePath = smartPath
                sampledHex = sampledHex ?: smartHex
            }
            val coverColorHex = sampledHex ?: pickCoverColor(title)

            val book = BookEntity(
                id = bookId,
                title = title.take(200),
                author = resolvedAuthorFallback.take(120),
                format = "WEB",
                localFilePath = null,
                coverColorHex = coverColorHex,
                coverImagePath = coverImagePath,
                sourceUrl = normalizedUrl,
                collectionTag = collectionTag,
                totalChapters = chapters.size,
                pdfReflowEnabled = true,
                isOfflineAvailable = true,
                autoUpdateChapters = autoUpdate,
                lastCheckedAtMillis = System.currentTimeMillis(),
                newChaptersCount = 0,
                lastReadAtMillis = System.currentTimeMillis()
            )

            if (deferPostProcessing) {
                return@withContext Result.success(
                    ConvertedBookBundle(
                        book = book,
                        chapters = chapters,
                        remoteCoverUrl = coverUrl?.takeIf { it.isNotBlank() }
                    )
                )
            }
            onStage("Gerando arquivo offline...")
            val epubFile = File(booksDir, "$bookId.epub")
            BookExportEngine(context).writeEpubToFile(book, chapters, epubFile)
            val savedBook = book.copy(localFilePath = epubFile.absolutePath)

            Result.success(
                ConvertedBookBundle(
                    book = savedBook,
                    chapters = chapters,
                    remoteCoverUrl = coverUrl?.takeIf { it.isNotBlank() }
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun generateSmartCoverForBook(book: BookEntity, styleSeed: Int? = null): Pair<String?, String?> =
        SmartCoverGenerator(context).generateCover(
            bookId = book.id,
            title = book.title,
            author = book.author,
            format = book.format,
            collectionTag = book.collectionTag,
            styleSeed = styleSeed
        )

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

            val existingUrls = existingChapters.mapNotNull { it.sourceUrl?.trim()?.let(::canonicalUrlForDedup) }.toSet()
            val existingTitles = existingChapters.map { it.title.trim().lowercase() }.toSet()
            val discovered = mutableListOf<ChapterEntity>()

            if (isKnownFanficDomain(baseUrl)) {
                val scraped = runCatching { fanficScraperRegistry.extractAllChapters(baseUrl) }.getOrNull()
                if (scraped != null && scraped.chapters.size > existingChapters.size) {
                    val unseen = scraped.chapters.filterIndexed { idx, fc ->
                        val canon = canonicalUrlForDedup(fc.sourceUrl)
                        val titleKey = fc.title.trim().lowercase()
                        val seenByUrl = canon.isNotBlank() &&
                            canon != canonicalUrlForDedup(effectiveUrl) &&
                            canon in existingUrls
                        val seenByTitle = titleKey.isNotBlank() && titleKey in existingTitles
                        if (existingUrls.all { it == canonicalUrlForDedup(effectiveUrl) } && idx < existingChapters.size) {
                            false
                        } else {
                            !seenByUrl && !seenByTitle && idx >= existingChapters.size
                        }
                    }
                    unseen.forEach { fc ->
                        val nextIdx = existingChapters.size + discovered.size
                        val parsed = htmlToReadableTextHeadingsAndMedia(
                            html = fc.contentHtml,
                            bookId = book.id,
                            chapterKey = "upd_$nextIdx",
                            zipEntryLookup = null,
                            zipHtmlDir = "",
                            baseUrl = fc.sourceUrl.ifBlank { baseUrl }
                        )
                        val cleanedText = stripTrailingArticleNoise(parsed.text)
                        if (cleanedText.length > 20) {
                            discovered.add(
                                ChapterEntity(
                                    id = "${book.id}_$nextIdx",
                                    bookId = book.id,
                                    chapterIndex = nextIdx,
                                    title = fc.title.trim().ifBlank { "Capítulo ${nextIdx + 1}" }.take(140),
                                    contentText = cleanedText,
                                    sourceUrl = fc.sourceUrl.ifBlank { baseUrl },
                                    headingsJson = encodeChapterHeadingsJson(parsed.headings),
                                    mediaBlocksJson = encodeChapterMediaBlocksJson(parsed.mediaBlocks)
                                )
                            )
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
                        return@withContext Result.success(
                            BookUpdateCheckResult(
                                newChapters = discovered,
                                updatedCoverImagePath = updatedCoverPath,
                                updatedCoverColorHex = updatedCoverHex,
                                checkedAtMillis = checkedAt
                            )
                        )
                    }
                }
            }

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
                val tocLinks = collectAllTocLinksWithPlatformSupport(html, effectiveUrl)
                if (tocLinks.isNotEmpty()) {
                    val unseenLinks = tocLinks.filterNot { canonicalUrlForDedup(it) in existingUrls }
                    val candidateLinks = if (existingUrls.isEmpty() && tocLinks.size > existingChapters.size) {
                        tocLinks.drop(existingChapters.size)
                    } else {
                        unseenLinks
                    }
                    candidateLinks.take(150).forEach { chUrl ->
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
                                .ifBlank { cleanWebTitleAndAuthor(extractHtmlTitle(chHtml), "", chUrl).first }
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
                    val visited = existingUrls.toMutableSet().apply { add(canonicalUrlForDedup(cursorUrl)) }
                    var safety = 0
                    while (safety < 80) {
                        safety++
                        val pageHtml = if (cursorUrl == effectiveUrl) html else fetchHtml(cursorUrl)
                        val nextUrl = extractNextChapterUrl(pageHtml, cursorUrl) ?: break
                        if (!visited.add(canonicalUrlForDedup(nextUrl))) break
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

    private fun availableHeapBytes(): Long {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        return (rt.maxMemory() - used).coerceAtLeast(0L)
    }

    private fun hasComfortableHeapForBytes(neededBytes: Long): Boolean {
        return availableHeapBytes() > neededBytes * 5 + 32L * 1024L * 1024L
    }

    private fun readFilePrefixSafely(file: File, maxBytes: Long): ByteArray? {
        val length = file.length()
        if (length <= 0L) return null
        val targetLen = minOf(length, maxBytes).toInt()
        if (targetLen <= 0 || !hasComfortableHeapForBytes(targetLen.toLong())) return null
        return runCatching {
            val bytes = ByteArray(targetLen)
            var offset = 0
            file.inputStream().buffered(8192).use { input ->
                while (offset < targetLen) {
                    val read = input.read(bytes, offset, targetLen - offset)
                    if (read <= 0) break
                    offset += read
                }
            }
            if (offset == targetLen) bytes else bytes.copyOf(offset)
        }.getOrNull()
    }

    internal fun parseEpub(bookId: String, epubFile: File, fallbackTitle: String): ConvertedBookBundle {
        EpubArchiveAdapter.open(epubFile).use { archive ->
            val zipLookup: (String) -> ByteArray? = { rawRelPath ->
                archive.readBytes(rawRelPath, maxBytes = 6L * 1024L * 1024L)
            }

            val containerXml = archive.readText("META-INF/container.xml", maxBytes = 512L * 1024L)
            val opfPath = parseContainerOpfPathRobust(containerXml)?.let { archive.resolveActualPath(it) }
                ?: archive.allPaths.firstOrNull { it.endsWith(".opf", ignoreCase = true) }

            val opfDir = opfPath?.substringBeforeLast('/', "")?.let { if (it.isEmpty()) "" else "$it/" } ?: ""
            val opfXml = opfPath?.let { archive.readText(it, maxBytes = 4L * 1024L * 1024L) }.orEmpty()

            val opfMeta = if (opfXml.isNotBlank()) parseOpfMetadataRobust(opfXml) else null
            val title = opfMeta?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val author = opfMeta?.author?.takeIf { it.isNotBlank() } ?: "Autor desconhecido"

            val resolvedSpinePaths = ArrayList<String>()
            val resolvedImageSpinePaths = HashSet<String>()
            val seenSpineActual = HashSet<String>()

            if (opfMeta != null) {
                for (href in opfMeta.spineHrefs) {
                    val pathOnly = href.substringBefore('#').substringBefore('?')
                    val actual = archive.resolveActualPath(opfDir + pathOnly)
                        ?: archive.resolveActualPath(pathOnly)
                    if (actual != null && seenSpineActual.add(actual)) {
                        resolvedSpinePaths.add(actual)
                        if (href in opfMeta.spineImageHrefs) {
                            resolvedImageSpinePaths.add(actual)
                        }
                    }
                }
            }

            if (resolvedSpinePaths.isEmpty()) {
                val htmlLike = archive.allPaths
                    .filter { p ->
                        val low = p.lowercase()
                        (low.endsWith(".xhtml") || low.endsWith(".html") ||
                            low.endsWith(".htm") || low.endsWith(".xht") || low.endsWith(".svg")) &&
                            !low.endsWith("nav.xhtml") && !low.endsWith("toc.xhtml")
                    }
                    .sorted()
                htmlLike.forEach { rawP ->
                    val actual = archive.resolveActualPath(rawP) ?: rawP
                    if (seenSpineActual.add(actual)) resolvedSpinePaths.add(actual)
                }
            }

            if (resolvedSpinePaths.isEmpty()) {
                val imagePages = archive.allPaths
                    .filter { p ->
                        val low = p.lowercase()
                        (low.endsWith(".jpg") || low.endsWith(".jpeg") ||
                            low.endsWith(".png") || low.endsWith(".webp")) &&
                            !low.contains("cover") && !low.contains("capa")
                    }
                    .sorted()
                imagePages.forEach { rawP ->
                    val actual = archive.resolveActualPath(rawP) ?: rawP
                    if (seenSpineActual.add(actual)) {
                        resolvedSpinePaths.add(actual)
                        resolvedImageSpinePaths.add(actual)
                    }
                }
            }

            val navActualPath = opfMeta?.navHref?.let {
                archive.resolveActualPath(opfDir + it) ?: archive.resolveActualPath(it)
            }
            val ncxActualPath = opfMeta?.tocNcxHref?.let {
                archive.resolveActualPath(opfDir + it) ?: archive.resolveActualPath(it)
            } ?: archive.allPaths.firstOrNull { it.endsWith(".ncx", ignoreCase = true) }

            val tocEntries = buildList {
                if (navActualPath != null) {
                    val navDir = navActualPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                    addAll(parseTocEntriesRobust(archive.readText(navActualPath, 2L * 1024L * 1024L), navDir, isNavHtml = true))
                }
                if (isEmpty() && ncxActualPath != null) {
                    val ncxDir = ncxActualPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                    addAll(parseTocEntriesRobust(archive.readText(ncxActualPath, 2L * 1024L * 1024L), ncxDir, isNavHtml = false))
                }
            }

            val tocTitleByActualPath = HashMap<String, String>()
            val tocAnchorsByActualPath = HashMap<String, MutableList<EpubTocEntry>>()
            for (entry in tocEntries) {
                val actual = archive.resolveActualPath(entry.zipPath) ?: continue
                if (entry.fragmentId.isNullOrBlank()) {
                    tocTitleByActualPath.putIfAbsent(actual, entry.label)
                } else {
                    tocAnchorsByActualPath.getOrPut(actual) { mutableListOf() }.add(entry)
                    tocTitleByActualPath.putIfAbsent(actual, entry.label)
                }
            }

            data class SpineWorkUnit(
                val zipPath: String,
                val tocTitle: String?,
                var preloadedHtml: String? = null,
                val isImageOnly: Boolean = false
            )

            val workUnits = ArrayList<SpineWorkUnit>(resolvedSpinePaths.size)
            val allowFragmentSlicing = resolvedSpinePaths.size <= 3 && availableHeapBytes() > 48L * 1024L * 1024L
            for (path in resolvedSpinePaths) {
                val isImgOnly = path in resolvedImageSpinePaths
                if (isImgOnly) {
                    workUnits.add(SpineWorkUnit(zipPath = path, tocTitle = tocTitleByActualPath[path], isImageOnly = true))
                    continue
                }
                val anchors = tocAnchorsByActualPath[path].orEmpty()
                if (allowFragmentSlicing && anchors.size >= 2) {
                    val raw = archive.readText(path, maxBytes = 5L * 1024L * 1024L)
                    val slices = sliceHtmlByFragmentAnchors(raw, anchors)
                    if (slices.size >= 2) {
                        slices.forEach { (sliceTitle, sliceHtml) ->
                            workUnits.add(SpineWorkUnit(zipPath = path, tocTitle = sliceTitle, preloadedHtml = sliceHtml))
                        }
                    } else {
                        workUnits.add(SpineWorkUnit(zipPath = path, tocTitle = tocTitleByActualPath[path], preloadedHtml = raw))
                    }
                } else {
                    workUnits.add(SpineWorkUnit(zipPath = path, tocTitle = tocTitleByActualPath[path]))
                }
            }

            val sampleSnippets = workUnits.take(6).map { unit ->
                if (unit.isImageOnly) ""
                else (unit.preloadedHtml ?: archive.readText(unit.zipPath, maxBytes = 48_000L)).take(6_000)
            }
            val isLikelyPdfEpub = opfMeta != null && isLikelyPdfConvertedEpub(
                opfMeta = opfMeta,
                resolvedSpinePaths = resolvedSpinePaths,
                sampleHtmlSnippets = sampleSnippets
            )

            val rawPages = ArrayList<ParsedEpubPageRaw>(workUnits.size.coerceAtMost(1800))
            var firstExtractedImagePath: String? = null
            var extractedBookImagesCount = 0
            val maxChaptersPerBook = 1800
            val maxImagesPerBook = 250
            var truncatedByHeap = false

            for ((idx, unit) in workUnits.withIndex()) {
                if (rawPages.size >= maxChaptersPerBook) break
                val preloaded = unit.preloadedHtml
                unit.preloadedHtml = null

                val freeHeap = availableHeapBytes()
                if (freeHeap < 20L * 1024L * 1024L && rawPages.isNotEmpty()) {
                    runCatching { System.gc() }
                    if (availableHeapBytes() < 16L * 1024L * 1024L) {
                        truncatedByHeap = true
                        break
                    }
                }

                val entryTextCap = if (freeHeap < 80L * 1024L * 1024L) 2L * 1024L * 1024L else 6L * 1024L * 1024L
                val rawHtml = if (unit.isImageOnly) {
                    val fileName = unit.zipPath.substringAfterLast('/')
                    "<img src=\"$fileName\" alt=\"Página ${idx + 1}\"/>"
                } else {
                    preloaded ?: archive.readText(unit.zipPath, maxBytes = entryTextCap)
                }
                if (rawHtml.isEmpty()) continue

                try {
                    val workingHtml = if (isLikelyPdfEpub && !unit.isImageOnly) {
                        normalizePdfConvertedHtmlPrePass(rawHtml)
                    } else {
                        rawHtml
                    }
                    val htmlDir = unit.zipPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                    val extractedTitle = extractHeadingFromHtml(workingHtml.take(20_000))
                    val remainingImageBudget = if (availableHeapBytes() < 40L * 1024L * 1024L) {
                        0
                    } else {
                        (maxImagesPerBook - extractedBookImagesCount).coerceIn(0, 16)
                    }
                    val parsed = htmlToReadableTextHeadingsAndMedia(
                        html = workingHtml,
                        bookId = bookId,
                        chapterKey = "ch$idx",
                        zipEntryLookup = zipLookup,
                        zipHtmlDir = htmlDir,
                        baseUrl = null,
                        maxImagesToExtract = remainingImageBudget,
                        isPdfOrOcr = isLikelyPdfEpub
                    )
                    extractedBookImagesCount += parsed.mediaBlocks.count { !it.localImagePath.isNullOrBlank() }
                    if (firstExtractedImagePath == null) {
                        firstExtractedImagePath = parsed.mediaBlocks.firstOrNull { !it.localImagePath.isNullOrBlank() }?.localImagePath
                    }
                    val safeExtractedTitle = extractedTitle
                        .replace(Regex("\\[\\[?GLOW_[A-Za-z0-9_:]*\\]\\]?", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("(?i)\\[/?glow(?:[=_:\\s][^\\]]*)?\\]"), "")
                        .trim()
                    val cleanText = if (parsed.text.isNotBlank()) {
                        parsed.text
                    } else {
                        normalizeAndOrganizeBookText(
                            parsed.mediaBlocks.joinToString("\n\n") { it.caption },
                            isPdfOrOcr = isLikelyPdfEpub
                        )
                    }
                    val remappedMedia = remapMediaBlocksToText(cleanText, parsed.mediaBlocks)
                    val detectedHeadings = mergeHeadings(
                        parsed.headings,
                        extractSubchapterHeadings(
                            cleanText,
                            chapterTitle = unit.tocTitle?.takeIf { it.isNotBlank() } ?: safeExtractedTitle
                        )
                    )
                    val minAcceptLen = if (isLikelyPdfEpub) 2 else 12
                    if (cleanText.length >= minAcceptLen || remappedMedia.isNotEmpty()) {
                        rawPages.add(
                            ParsedEpubPageRaw(
                                spineIndex = idx,
                                zipPath = unit.zipPath,
                                pageTitle = safeExtractedTitle,
                                tocTitle = unit.tocTitle?.takeIf { it.isNotBlank() },
                                text = cleanText,
                                headings = detectedHeadings,
                                mediaBlocks = remappedMedia
                            )
                        )
                    }
                } catch (_: OutOfMemoryError) {
                    runCatching { System.gc() }
                    if (rawPages.isNotEmpty()) {
                        truncatedByHeap = true
                        break
                    }
                } catch (err: Throwable) {
                    Log.w("DocumentConversionEngine", "Skipped problematic EPUB entry ${unit.zipPath}", err)
                }
            }
            if (truncatedByHeap && rawPages.size < maxChaptersPerBook) {
                rawPages.add(
                    ParsedEpubPageRaw(
                        spineIndex = rawPages.size,
                        zipPath = "",
                        pageTitle = "Aviso de Memória",
                        tocTitle = "Aviso de Memória",
                        text = "Este livro é muito grande para carregar todos os capítulos de uma só vez. Os primeiros ${rawPages.size} capítulos foram salvos com segurança.",
                        headings = emptyList(),
                        mediaBlocks = emptyList()
                    )
                )
            }

            val cleanedPages: MutableList<ParsedEpubPageRaw> = if (isLikelyPdfEpub && rawPages.size >= 4) {
                val repeating = detectRepeatingPdfHeadersFooters(rawPages.map { it.text })
                if (repeating.isEmpty()) {
                    rawPages
                } else {
                    val strippedList = rawPages.mapNotNull { page ->
                        val stripped = stripRunningHeaderFooterFromText(page.text, repeating)
                        val updated = if (stripped == page.text) {
                            page
                        } else {
                            page.copy(
                                text = stripped,
                                headings = extractSubchapterHeadings(stripped, page.tocTitle ?: page.pageTitle),
                                mediaBlocks = remapMediaBlocksToText(stripped, page.mediaBlocks)
                            )
                        }
                        updated.takeIf { it.text.isNotBlank() || it.mediaBlocks.isNotEmpty() }
                    }.toMutableList()
                    rawPages.clear()
                    strippedList
                }
            } else {
                rawPages
            }

            val textLengths = cleanedPages.map { it.text.length }.sorted()
            val medianPageLen = textLengths.getOrNull(textLengths.size / 2) ?: 0
            val imageHeavyPages = cleanedPages.count { it.mediaBlocks.isNotEmpty() && it.text.length < 180 }
            val mostlyImageScans = cleanedPages.isNotEmpty() && imageHeavyPages > cleanedPages.size / 2
            val shouldCoalesce = isLikelyPdfEpub &&
                cleanedPages.size >= 6 &&
                medianPageLen in 1..2200 &&
                !mostlyImageScans

            val coalescedChapters = ArrayDeque(
                coalescePdfEpubPages(
                    bookId = bookId,
                    pages = cleanedPages,
                    maxMergedChars = 55_000,
                    shouldCoalesce = shouldCoalesce
                )
            )
            cleanedPages.clear()

            val chapters = ArrayList<ChapterEntity>(coalescedChapters.size)
            val majorHeadingProbeRegex = Regex(
                """(?im)^(?:cap[ií]tulo|chapter|parte|part|livro|book)\s+[0-9ivxlcdm]+\b"""
            )
            while (coalescedChapters.isNotEmpty() && chapters.size < maxChaptersPerBook) {
                val ch = coalescedChapters.removeFirst()
                val majorHeadingCount = if (ch.contentText.length > 36_000) {
                    majorHeadingProbeRegex.findAll(ch.contentText).take(3).count()
                } else {
                    0
                }
                val shouldSplitChapter = ch.contentText.length > 72_000 ||
                    (ch.contentText.length > 36_000 && majorHeadingCount >= 2)
                if (shouldSplitChapter) {
                    val chHeadings = parseChapterHeadingsJson(ch.headingsJson)
                    val chMedia = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                    val slices = splitTextWithHeadingsAndMediaIntoChapters(
                        text = ch.contentText,
                        headings = chHeadings,
                        mediaBlocks = chMedia,
                        defaultPrefix = ch.title.ifBlank { "Capítulo" },
                        maxCharsPerChapter = 52_000
                    )
                    for (slice in slices) {
                        if (chapters.size >= maxChaptersPerBook) break
                        val chIdx = chapters.size
                        chapters.add(
                            ChapterEntity(
                                id = "${bookId}_$chIdx",
                                bookId = bookId,
                                chapterIndex = chIdx,
                                title = slice.title.ifBlank { "Capítulo ${chIdx + 1}" }.take(140),
                                contentText = slice.content,
                                headingsJson = encodeChapterHeadingsJson(slice.headings),
                                mediaBlocksJson = encodeChapterMediaBlocksJson(slice.mediaBlocks)
                            )
                        )
                    }
                } else {
                    val chIdx = chapters.size
                    chapters.add(
                        ch.copy(
                            id = "${bookId}_$chIdx",
                            chapterIndex = chIdx
                        )
                    )
                }
            }

            var coverImagePath: String? = null
            var sampledHex: String? = null
            val candidateCoverBytes = runCatching {
                opfMeta?.coverHref?.let { href ->
                    val resolved = normalizeZipPathStatic(opfDir + href)
                    zipLookup(resolved) ?: zipLookup(href)
                } ?: archive.allPaths
                    .filter { k ->
                        val low = k.lowercase()
                        (low.endsWith(".jpg") || low.endsWith(".jpeg") ||
                            low.endsWith(".png") || low.endsWith(".webp")) &&
                            archive.entrySizeHint(k) in 1L..(5L * 1024L * 1024L)
                    }
                    .sortedByDescending { k ->
                        val bonus = if (k.contains("cover", ignoreCase = true) || k.contains("capa", ignoreCase = true)) 10_000_000L else 0L
                        bonus + archive.entrySizeHint(k).coerceAtLeast(0L)
                    }
                    .firstOrNull()
                    ?.let { archive.readBytes(it, maxBytes = 5L * 1024L * 1024L) }
            }.getOrNull()

            if (candidateCoverBytes != null) {
                val (cPath, cHex) = saveCoverBytesAndSampleColor(bookId, candidateCoverBytes)
                coverImagePath = cPath
                sampledHex = cHex
            } else if (firstExtractedImagePath != null) {
                runCatching {
                    val f = File(firstExtractedImagePath!!)
                    if (f.exists() && f.length() in 1L..(3L * 1024L * 1024L)) {
                        val bytes = f.readBytes()
                        val (cPath, cHex) = saveCoverBytesAndSampleColor(bookId, bytes)
                        coverImagePath = cPath
                        sampledHex = cHex
                    }
                }
            }
            if (coverImagePath == null) {
                val (smartPath, smartHex) = SmartCoverGenerator(context).generateCover(
                    bookId = bookId,
                    title = title,
                    author = author,
                    format = "EPUB",
                    collectionTag = "eBooks"
                )
                coverImagePath = smartPath
                sampledHex = sampledHex ?: smartHex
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
        val fileLen = pdfFile.length()
        val maxBudgetBytes = when {
            fileLen > 24L * 1024L * 1024L -> 3L * 1024L * 1024L
            availableHeapBytes() < 96L * 1024L * 1024L -> 4L * 1024L * 1024L
            else -> 6L * 1024L * 1024L
        }
        val maxExtractPages = 2000
        val (extractedPages, pdfOutlines) = if (fileLen > 0L) {
            runCatching {
                PdfLayoutExtractor.extractPagesAndOutlinesFromFile(
                    pdfFile = pdfFile,
                    maxPageBudgetBytes = maxBudgetBytes,
                    maxOutlineBudgetBytes = maxBudgetBytes,
                    maxPages = maxExtractPages
                )
            }.getOrElse {
                if (it is OutOfMemoryError) System.gc()
                Log.w("DocumentConversionEngine", "Safe PDF extraction fallback", it)
                emptyList<ExtractedPdfPage>() to emptyList()
            }
        } else {
            emptyList<ExtractedPdfPage>() to emptyList()
        }
        val totalRendererPages = countAndRenderPdfCover(bookId, pdfFile)
        val coverPath = totalRendererPages.second
        val coverHex = totalRendererPages.third
        val pageCount = maxOf(totalRendererPages.first, extractedPages.size, 1).coerceAtMost(2000)
        val outlinesByPage = pdfOutlines.groupBy { it.pageIndex }
        val maxBoxLimit = if (availableHeapBytes() < 48L * 1024L * 1024L) 520 else 950

        val extractedByPage = extractedPages.associateBy { it.pageIndex }
        val normalizedPageTexts = HashMap<Int, String>(extractedByPage.size)
        extractedByPage.forEach { (pageIdx, ex) ->
            val rawClean = ex.cleanText.takeIf { it.isNotBlank() }
                ?.let { normalizeAndOrganizeBookText(it, isPdfOrOcr = true) }
                ?.takeIf { !PdfLayoutExtractor.isLikelyGarbledPdfText(it) }
            if (!rawClean.isNullOrBlank()) {
                normalizedPageTexts[pageIdx] = rawClean
            }
        }
        val runningNoise = detectRepeatingPdfHeadersFooters(
            pageTexts = extractedPages.map { it.cleanText } + normalizedPageTexts.values,
            bookTitleHint = fallbackTitle
        )
        val initialChapters = (0 until pageCount).map { pageIdx ->
            val extracted = extractedByPage[pageIdx]
            val rawNormalized = normalizedPageTexts[pageIdx]
            val rawPageText = rawNormalized?.let { txt ->
                if (runningNoise.isEmpty()) txt
                else stripRunningHeaderFooterFromText(txt, runningNoise).ifBlank { txt }
            }
            val pageText = rawPageText?.takeIf { it.isNotBlank() }
                ?: "Página ${pageIdx + 1} (digitalizada ou sem camada de texto). Use o menu 'OCR' acima para extrair o texto em Português ou outro idioma, ou converta para Reflow."
            val outlineBookmarks = outlinesByPage[pageIdx].orEmpty()
            val outlineHeadings = outlineBookmarks.map { bm ->
                ChapterHeading(title = bm.title, charOffset = 0, level = bm.level)
            }
            val textHeadings = if (rawPageText != null) {
                extractSubchapterHeadings(
                    text = pageText,
                    chapterTitle = outlineBookmarks.firstOrNull()?.title.orEmpty(),
                    bookTitleHint = fallbackTitle,
                    repeatingNoise = runningNoise
                )
            } else emptyList()
            val pageHeadings = mergeHeadings(outlineHeadings, textHeadings)
            val outlinePrimaryTitle = outlineBookmarks.firstOrNull { it.level == 1 }?.title
                ?: outlineBookmarks.firstOrNull()?.title
            val textPrimaryTitle = textHeadings.firstOrNull {
                it.level == 1 && it.charOffset < 750 &&
                    !isLikelyBookRunningHeader(it.title, fallbackTitle, runningNoise)
            }?.title ?: textHeadings.firstOrNull {
                it.level <= 2 && it.charOffset < 360 &&
                    !isLikelyBookRunningHeader(it.title, fallbackTitle, runningNoise)
            }?.title
            val detectedTitle = outlinePrimaryTitle ?: textPrimaryTitle
            val boundedBoxes = extracted?.wordBoxes?.takeIf { it.isNotEmpty() }?.let { rawBoxes ->
                val limited = rawBoxes.take(maxBoxLimit)
                if (rawPageText != null && rawPageText != extracted.cleanText) {
                    val preserveCalibrated = limited.all { it.calibrated && !it.needsOcrUpgrade }
                    OcrPdfEngine.alignOcrBoxesToChapterText(limited, pageText, markCalibrated = preserveCalibrated)
                } else {
                    limited
                }
            }
            ChapterEntity(
                id = "${bookId}_$pageIdx",
                bookId = bookId,
                chapterIndex = pageIdx,
                title = detectedTitle?.take(120) ?: "Página ${pageIdx + 1}",
                contentText = pageText,
                headingsJson = encodeChapterHeadingsJson(pageHeadings),
                pdfWordBoxesJson = boundedBoxes?.let { encodePdfWordBoxesJson(it) },
                pdfPageIndex = pageIdx
            )
        }
        val chapters = propagatePdfContinuationTitlesAndCrossPageHyphens(
            chapters = enrichPdfChaptersWithPrintedToc(
                chapters = initialChapters,
                bookTitleHint = fallbackTitle,
                repeatingNoise = runningNoise
            ),
            bookTitleHint = fallbackTitle,
            repeatingNoise = runningNoise
        )

        val resolvedCoverPath = coverPath ?: SmartCoverGenerator(context).generateCover(
            bookId = bookId,
            title = fallbackTitle,
            author = "Documento PDF",
            format = "PDF",
            collectionTag = "PDFs"
        ).first
        val book = BookEntity(
            id = bookId,
            title = fallbackTitle.take(200),
            author = "Documento PDF",
            format = "PDF",
            localFilePath = pdfFile.absolutePath,
            coverColorHex = coverHex ?: pickCoverColor(fallbackTitle),
            coverImagePath = resolvedCoverPath,
            collectionTag = "PDFs",
            totalChapters = chapters.size,
            pdfReflowEnabled = false,
            isOfflineAvailable = true
        )
        return ConvertedBookBundle(book, chapters)
    }

    suspend fun repairPdfChaptersFromOutlinesIfNeeded(
        book: BookEntity,
        existingChapters: List<ChapterEntity>
    ): List<ChapterEntity>? = withContext(Dispatchers.IO) {
        if (!book.format.equals("PDF", ignoreCase = true) || existingChapters.size < 4) return@withContext null
        if (existingChapters.size > 400 && !hasComfortableHeapForBytes(64L * 1024L * 1024L)) {
            return@withContext null
        }
        val pdfFile = book.localFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }

        val runningNoise = detectRepeatingPdfHeadersFooters(
            pageTexts = existingChapters.map { it.contentText },
            bookTitleHint = book.title
        )
        val normalizedTitleCounts = existingChapters
            .map { baseTitleBeforeContinuation(it.title).lowercase().trim() }
            .filter { it.isNotEmpty() && !GENERIC_PAGE_TITLE_REGEX.matches(it) }
            .groupingBy { it }
            .eachCount()
        val repeatedTitleKeys = normalizedTitleCounts.filterValues { it >= 3 }.keys

        val missingTextPageIndices = if (pdfFile != null) {
            existingChapters.mapNotNull { ch ->
                val pageIdx = if (ch.pdfPageIndex >= 0) ch.pdfPageIndex else ch.chapterIndex
                val txt = ch.contentText
                val isPlaceholderOrGarbled = txt.isBlank() ||
                    OcrPdfEngine.isScannedPlaceholderText(txt) ||
                    PdfLayoutExtractor.isLikelyGarbledPdfText(txt)
                if (isPlaceholderOrGarbled) pageIdx else null
            }.toSet()
        } else {
            emptySet()
        }

        val needsRepair = missingTextPageIndices.isNotEmpty() || existingChapters.any { ch ->
            val t = ch.title.trim()
            val base = baseTitleBeforeContinuation(t).lowercase().trim()
            GENERIC_PAGE_TITLE_REGEX.matches(t) ||
                CONTINUATION_PAGE_TITLE_REGEX.matches(t) ||
                base in repeatedTitleKeys ||
                isLikelyBookRunningHeader(t, book.title, runningNoise)
        }
        if (!needsRepair) {
            return@withContext null
        }

        val repairedPagesByIdx: Map<Int, ExtractedPdfPage> = if (pdfFile != null && missingTextPageIndices.isNotEmpty()) {
            runCatching {
                PdfLayoutExtractor.extractPagesFromFile(
                    pdfFile = pdfFile,
                    maxPages = maxOf(existingChapters.size, 2000).coerceAtMost(2000),
                    pageIndices = if (missingTextPageIndices.size * 4 < existingChapters.size) {
                        missingTextPageIndices
                    } else {
                        null
                    }
                ).associateBy { it.pageIndex }
            }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val repairedNormalizedByIdx = HashMap<Int, String>(repairedPagesByIdx.size)
        repairedPagesByIdx.forEach { (pIdx, ex) ->
            val norm = ex.cleanText.takeIf { it.isNotBlank() }
                ?.let { normalizeAndOrganizeBookText(it, isPdfOrOcr = true) }
                ?.takeIf { !PdfLayoutExtractor.isLikelyGarbledPdfText(it) }
            if (!norm.isNullOrBlank()) repairedNormalizedByIdx[pIdx] = norm
        }

        val effectiveRunningNoise = if (repairedNormalizedByIdx.isNotEmpty()) {
            detectRepeatingPdfHeadersFooters(
                pageTexts = existingChapters.map { ch ->
                    val pIdx = if (ch.pdfPageIndex >= 0) ch.pdfPageIndex else ch.chapterIndex
                    repairedNormalizedByIdx[pIdx] ?: ch.contentText
                },
                bookTitleHint = book.title
            )
        } else {
            runningNoise
        }

        val outlines = if (pdfFile != null) {
            val outlineBudget = if (hasComfortableHeapForBytes(64L * 1024L * 1024L)) {
                6L * 1024L * 1024L
            } else {
                3L * 1024L * 1024L
            }
            runCatching {
                PdfLayoutExtractor.extractOutlinesFromFile(pdfFile, maxBudgetBytes = outlineBudget)
            }.getOrDefault(emptyList())
        } else emptyList()
        val outlinesByPage = outlines.groupBy { it.pageIndex }
        val maxBoxLimit = if (availableHeapBytes() < 48L * 1024L * 1024L) 520 else 950

        var changedAny = false
        val outlineAndTextUpdated = existingChapters.map { ch ->
            val pageIdx = if (ch.pdfPageIndex >= 0) ch.pdfPageIndex else ch.chapterIndex
            val pageOutlines = outlinesByPage[pageIdx].orEmpty()
            val outlineHeadings = pageOutlines.map { bm ->
                ChapterHeading(title = bm.title, charOffset = 0, level = bm.level)
            }
            val extractedPage = repairedPagesByIdx[pageIdx]
            val recoveredText = repairedNormalizedByIdx[pageIdx]
            val usedRecoveredText = recoveredText != null && pageIdx in missingTextPageIndices
            val baseText = if (usedRecoveredText) recoveredText else ch.contentText
            val cleanedText = if (effectiveRunningNoise.isNotEmpty()) {
                stripRunningHeaderFooterFromText(baseText, effectiveRunningNoise).ifBlank { baseText }
            } else {
                baseText
            }
            val currentHeadings = parseChapterHeadingsJson(ch.headingsJson)
                .filterNot { isLikelyBookRunningHeader(it.title, book.title, effectiveRunningNoise) }
            val extractedFresh = extractSubchapterHeadings(
                text = cleanedText,
                chapterTitle = outlineHeadings.firstOrNull()?.title.orEmpty(),
                bookTitleHint = book.title,
                repeatingNoise = effectiveRunningNoise
            ).filterNot { isLikelyBookRunningHeader(it.title, book.title, effectiveRunningNoise) }

            val mergedHeadings = mergeHeadings(
                outlineHeadings,
                if (extractedFresh.isNotEmpty()) extractedFresh else currentHeadings
            )
            val candidateTitle = pageOutlines.firstOrNull { it.level == 1 }?.title
                ?: pageOutlines.firstOrNull()?.title
                ?: mergedHeadings.firstOrNull {
                    it.level == 1 && it.charOffset < 750 &&
                        !isLikelyBookRunningHeader(it.title, book.title, effectiveRunningNoise)
                }?.title
                ?: mergedHeadings.firstOrNull {
                    it.level <= 2 && it.charOffset < 360 &&
                        !isLikelyBookRunningHeader(it.title, book.title, effectiveRunningNoise)
                }?.title

            val curTitleTrim = ch.title.trim()
            val curBaseLower = baseTitleBeforeContinuation(curTitleTrim).lowercase().trim()
            val isBadOrPlaceholderTitle = GENERIC_PAGE_TITLE_REGEX.matches(curTitleTrim) ||
                CONTINUATION_PAGE_TITLE_REGEX.matches(curTitleTrim) ||
                curBaseLower in repeatedTitleKeys ||
                isLikelyBookRunningHeader(curTitleTrim, book.title, effectiveRunningNoise)

            val fallbackPageTitle = "Página ${pageIdx + 1}"
            val newTitle = if (isBadOrPlaceholderTitle) {
                candidateTitle?.take(120) ?: fallbackPageTitle
            } else {
                ch.title
            }
            val newHeadingsJson = encodeChapterHeadingsJson(mergedHeadings)
            val newBoxesJson = when {
                usedRecoveredText && extractedPage != null && extractedPage.wordBoxes.isNotEmpty() -> {
                    val limited = extractedPage.wordBoxes.take(maxBoxLimit)
                    val aligned = if (cleanedText != extractedPage.cleanText) {
                        OcrPdfEngine.alignOcrBoxesToChapterText(limited, cleanedText, markCalibrated = false)
                    } else {
                        limited
                    }
                    encodePdfWordBoxesJson(aligned)
                }
                cleanedText != ch.contentText && !ch.pdfWordBoxesJson.isNullOrBlank() -> {
                    val parsed = com.example.data.local.parsePdfWordBoxesJson(ch.pdfWordBoxesJson)
                    val preserveCalibrated = parsed.isNotEmpty() && parsed.all { it.calibrated && !it.needsOcrUpgrade }
                    encodePdfWordBoxesJson(OcrPdfEngine.alignOcrBoxesToChapterText(parsed, cleanedText, markCalibrated = preserveCalibrated))
                }
                else -> ch.pdfWordBoxesJson
            }
            if (newTitle != ch.title || newHeadingsJson != ch.headingsJson || cleanedText != ch.contentText || newBoxesJson != ch.pdfWordBoxesJson) {
                changedAny = true
                ch.copy(
                    title = newTitle,
                    contentText = cleanedText,
                    headingsJson = newHeadingsJson,
                    pdfWordBoxesJson = newBoxesJson
                )
            } else {
                ch
            }
        }
        val finalUpdated = propagatePdfContinuationTitlesAndCrossPageHyphens(
            chapters = enrichPdfChaptersWithPrintedToc(
                chapters = outlineAndTextUpdated,
                bookTitleHint = book.title,
                repeatingNoise = runningNoise
            ),
            bookTitleHint = book.title,
            repeatingNoise = runningNoise
        )
        if (finalUpdated != existingChapters) {
            changedAny = true
        }
        return@withContext if (changedAny) finalUpdated else null
    }

    suspend fun convertPdfToEpubBundle(
        book: BookEntity,
        existingChapters: List<ChapterEntity>,
        geminiService: GeminiReaderService,
        ocrLanguage: String = "Português",
        useOfflineOcr: Boolean = true,
        useAiForScannedPages: Boolean = false,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<ConvertedBookBundle> = withContext(Dispatchers.IO) {
        try {
            val pdfFile = book.localFilePath?.let { File(it) }?.takeIf { it.exists() }
                ?: return@withContext Result.failure(IllegalStateException("Arquivo PDF original não encontrado."))

            val extractedPages = if (pdfFile.length() > 0) {
                runCatching {
                    val maxPdfBytes = if (hasComfortableHeapForBytes(64L * 1024L * 1024L)) {
                        6L * 1024L * 1024L
                    } else {
                        3L * 1024L * 1024L
                    }
                    PdfLayoutExtractor.extractPagesFromFile(pdfFile, maxBudgetBytes = maxPdfBytes, maxPages = 2000)
                }.getOrDefault(emptyList()).associateBy { it.pageIndex }
            } else {
                emptyMap()
            }

            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val convertedPages = mutableListOf<ChapterEntity>()
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val total = renderer.pageCount.coerceAtMost(1000)
                    for (pageIdx in 0 until total) {
                        onProgress(pageIdx + 1, total)
                        val existing = existingChapters.firstOrNull { it.pdfPageIndex == pageIdx }
                            ?: existingChapters.getOrNull(pageIdx)
                        val extracted = extractedPages[pageIdx]
                        var pageText = existing?.contentText
                            ?.takeIf {
                                !it.startsWith("Página ${pageIdx + 1} (digitalizada") &&
                                    it.length > 25 &&
                                    !PdfLayoutExtractor.isLikelyGarbledPdfText(it)
                            }
                            ?: extracted?.cleanText?.takeIf { !PdfLayoutExtractor.isLikelyGarbledPdfText(it) }.orEmpty()
                        var wordBoxes = extracted?.wordBoxes.orEmpty()
                        if (wordBoxes.isEmpty() && existing != null) {
                            wordBoxes = com.example.data.local.parsePdfWordBoxesJson(existing.pdfWordBoxesJson)
                        }

                        val needsRenderForOcr = pageText.length < 30 && (useOfflineOcr || useAiForScannedPages)
                        val hasImageObjects = extracted?.hasImageObjects == true
                        val needsRenderForMedia = hasImageObjects || pageText.length < 30

                        var savedPageImagePath: String? = null
                        if (needsRenderForOcr || needsRenderForMedia) {
                            val rendered = runCatching {
                                renderer.openPage(pageIdx).use { page ->
                                    val bmp = Bitmap.createBitmap(
                                        (page.width * 1.2f).toInt().coerceIn(480, 1100),
                                        (page.height * 1.2f).toInt().coerceIn(640, 1500),
                                        Bitmap.Config.ARGB_8888
                                    )
                                    bmp.eraseColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    bmp
                                }
                            }.getOrNull()

                            if (rendered != null) {
                                try {
                                    if (pageText.length < 30 && useOfflineOcr) {
                                        val offlineRes = OcrPdfEngine.recognizePdfPage(rendered, ocrLanguage).getOrNull()
                                        if (offlineRes != null && offlineRes.cleanText.isNotBlank()) {
                                            pageText = offlineRes.cleanText
                                            if (offlineRes.wordBoxes.isNotEmpty()) {
                                                wordBoxes = offlineRes.wordBoxes
                                            }
                                        }
                                    }
                                    if (pageText.length < 25 && useAiForScannedPages) {
                                        val aiRes = geminiService.extractPdfPageStructured(rendered, ocrLanguage).getOrNull()
                                        if (aiRes != null && aiRes.cleanText.isNotBlank()) {
                                            pageText = aiRes.cleanText
                                            if (aiRes.wordBoxes.isNotEmpty()) {
                                                wordBoxes = aiRes.wordBoxes
                                            }
                                        }
                                    }
                                    if (hasImageObjects || pageText.length < 180) {
                                        val figFile = File(bookMediaDir(book.id), "pdf_page_${pageIdx}_fig.jpg")
                                        FileOutputStream(figFile).use { out ->
                                            rendered.compress(Bitmap.CompressFormat.JPEG, 82, out)
                                        }
                                        savedPageImagePath = figFile.absolutePath
                                    }
                                } finally {
                                    rendered.recycle()
                                }
                            }
                        }

                        var reflowed = normalizeAndOrganizeBookText(
                            pageText.ifBlank { "Página ${pageIdx + 1}" },
                            isPdfOrOcr = true
                        )
                        val mediaBlocks = mutableListOf<ChapterMediaBlock>()
                        if (!savedPageImagePath.isNullOrBlank()) {
                            val label = "[Figura 1: Ilustração da página ${pageIdx + 1}]"
                            val anchorStart = if (reflowed.isBlank() || reflowed == "Página ${pageIdx + 1}") {
                                reflowed = label
                                0
                            } else {
                                reflowed = "$reflowed\n\n$label"
                                reflowed.length - label.length
                            }
                            mediaBlocks.add(
                                ChapterMediaBlock(
                                    id = "${book.id}_p${pageIdx}_img0",
                                    type = ChapterMediaType.IMAGE,
                                    anchorCharStart = anchorStart,
                                    anchorCharEnd = anchorStart + label.length,
                                    localImagePath = savedPageImagePath,
                                    caption = "Ilustração da página ${pageIdx + 1}",
                                    altText = "Figura extraída da página ${pageIdx + 1} do PDF"
                                )
                            )
                        }

                        val pageHeadings = extractSubchapterHeadings(reflowed, existing?.title.orEmpty())
                        convertedPages.add(
                            ChapterEntity(
                                id = "${book.id}_$pageIdx",
                                bookId = book.id,
                                chapterIndex = pageIdx,
                                title = existing?.title?.takeIf { !it.startsWith("Visualização PDF") }
                                    ?: pageHeadings.firstOrNull { it.charOffset < 120 }?.title?.take(120)
                                    ?: "Página ${pageIdx + 1}",
                                contentText = reflowed,
                                headingsJson = encodeChapterHeadingsJson(pageHeadings),
                                mediaBlocksJson = encodeChapterMediaBlocksJson(mediaBlocks),
                                pdfWordBoxesJson = encodePdfWordBoxesJson(wordBoxes.take(950)),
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

    private fun safePdfCoverMarkerKey(bookId: String): String =
        bookId.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "book" }

    private fun pdfCoverAttemptFile(bookId: String): File =
        File(coversDir, "${safePdfCoverMarkerKey(bookId)}.pdf_cover_attempt")

    private fun pdfCoverQuarantineFile(bookId: String): File =
        File(coversDir, "${safePdfCoverMarkerKey(bookId)}.pdf_cover_quarantined")

    fun isPdfCoverQuarantined(bookId: String): Boolean {
        val quarantine = pdfCoverQuarantineFile(bookId)
        if (quarantine.exists()) {
            val content = runCatching { quarantine.readText().trim() }.getOrDefault("")
            if (content.startsWith("v2_")) {
                return true
            }
            // Clear stale pre-v2 quarantine caused by earlier RGB_565 PdfRenderer pixel-format rejection.
            runCatching { quarantine.delete() }
        }
        val attempt = pdfCoverAttemptFile(bookId)
        if (attempt.exists()) {
            // Prior launch terminated abruptly inside native PdfRenderer for this book.
            runCatching { quarantine.writeText("v2_native:${System.currentTimeMillis()}") }
            runCatching { attempt.delete() }
            return true
        }
        return false
    }

    fun markPdfCoverQuarantined(bookId: String) {
        runCatching { pdfCoverQuarantineFile(bookId).writeText("v2_err:${System.currentTimeMillis()}") }
        runCatching { pdfCoverAttemptFile(bookId).delete() }
    }

    fun generateSmartFallbackCover(book: BookEntity): Pair<String, String>? {
        return runCatching {
            val (path, hex) = SmartCoverGenerator(context).generateCover(
                bookId = book.id,
                title = book.title,
                author = book.author,
                format = book.format,
                collectionTag = book.collectionTag
            )
            if (path.isNullOrBlank()) null else path to (hex ?: book.coverColorHex)
        }.getOrNull()
    }

    fun ensurePdfCoverRendered(book: BookEntity): Pair<String, String>? {
        if (isPdfCoverQuarantined(book.id)) return null
        val localPath = book.localFilePath ?: return null
        val pdfFile = File(localPath)
        if (!pdfFile.exists() || !pdfFile.canRead() || pdfFile.length() <= 0L) return null
        val (_, renderedPath, hex) = countAndRenderPdfCover(book.id, pdfFile)
        if (renderedPath.isNullOrBlank()) {
            markPdfCoverQuarantined(book.id)
            return null
        }
        return renderedPath to (hex ?: book.coverColorHex)
    }

    private fun isBitmapMostlyBlankWhite(bmp: Bitmap): Boolean {
        val w = bmp.width.coerceAtLeast(1)
        val h = bmp.height.coerceAtLeast(1)
        val stepX = maxOf(1, w / 16)
        val stepY = maxOf(1, h / 20)
        var total = 0
        var nearWhite = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bmp.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                if (r > 246 && g > 246 && b > 246) nearWhite++
                total++
                x += stepX
            }
            y += stepY
        }
        return total > 0 && (nearWhite.toFloat() / total.toFloat()) > 0.985f
    }

    private fun isValidPdfHeader(pdfFile: File): Boolean {
        if (!pdfFile.exists() || !pdfFile.canRead() || pdfFile.length() < 16L) return false
        return runCatching {
            pdfFile.inputStream().use { ins ->
                val buf = ByteArray(1024)
                val read = ins.read(buf)
                if (read <= 0) return@use false
                val head = String(buf, 0, read, Charsets.ISO_8859_1)
                head.contains("%PDF-")
            }
        }.getOrDefault(false)
    }

    private fun renderPdfPageToBitmap(page: PdfRenderer.Page): Bitmap {
        val srcW = page.width.coerceAtLeast(1)
        val srcH = page.height.coerceAtLeast(1)
        val maxTargetDim = 720f
        val minTargetDim = 320f
        val scaleDown = minOf(maxTargetDim / srcW, maxTargetDim / srcH)
        val scale = if (maxOf(srcW, srcH) * scaleDown < minTargetDim) {
            minTargetDim / maxOf(srcW, srcH)
        } else {
            scaleDown
        }
        val outW = (srcW * scale).toInt().coerceIn(200, 720)
        val outH = (srcH * scale).toInt().coerceIn(200, 960)
        val created = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        created.eraseColor(Color.WHITE)
        page.render(created, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return created
    }

    private fun countAndRenderPdfCover(bookId: String, pdfFile: File): Triple<Int, String?, String?> {
        if (isPdfCoverQuarantined(bookId) || !isValidPdfHeader(pdfFile)) {
            return Triple(0, null, null)
        }
        val attempt = pdfCoverAttemptFile(bookId)
        runCatching {
            FileOutputStream(attempt).use { fos ->
                fos.write(System.currentTimeMillis().toString().toByteArray())
                fos.flush()
                runCatching { fos.fd.sync() }
            }
        }
        var succeeded = false
        return try {
            runCatching {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val pageCount = renderer.pageCount
                        if (pageCount <= 0) return@runCatching Triple(0, null, null)
                        var bmp = renderer.openPage(0).use { page -> renderPdfPageToBitmap(page) }
                        if (isBitmapMostlyBlankWhite(bmp) && pageCount > 1) {
                            val page1Bmp = runCatching {
                                renderer.openPage(1).use { page -> renderPdfPageToBitmap(page) }
                            }.getOrNull()
                            if (page1Bmp != null) {
                                if (!isBitmapMostlyBlankWhite(page1Bmp)) {
                                    bmp.recycle()
                                    bmp = page1Bmp
                                } else {
                                    page1Bmp.recycle()
                                }
                            }
                        }
                        try {
                            coversDir.listFiles()?.forEach { old ->
                                if (old.name.startsWith("${bookId}_cover")) {
                                    runCatching { old.delete() }
                                }
                            }
                            val dest = File(coversDir, "${bookId}_cover_${System.currentTimeMillis()}.jpg")
                            FileOutputStream(dest).use { out ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                            }
                            val hex = extractDominantHexFromBitmap(bmp)
                            succeeded = true
                            Triple(pageCount, dest.absolutePath, hex)
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }.getOrDefault(Triple(0, null, null))
        } finally {
            runCatching { attempt.delete() }
            if (!succeeded) {
                markPdfCoverQuarantined(bookId)
            }
        }
    }

    private fun parseMobi(bookId: String, mobiFile: File, fallbackTitle: String): ConvertedBookBundle {
        val mobiMaxBytes = 12L * 1024L * 1024L
        val extractedText = if (mobiFile.length() in 1L..mobiMaxBytes && hasComfortableHeapForBytes(mobiFile.length())) {
            val prefix = readFilePrefixSafely(mobiFile, mobiMaxBytes)
            if (prefix != null) runCatching { decodePalmDocMobi(prefix) }.getOrNull().orEmpty() else ""
        } else {
            ""
        }
        val cleanText = if (extractedText.contains("<html", ignoreCase = true) || extractedText.contains("<p", ignoreCase = true)) {
            if (extractedText.length <= 280_000) {
                htmlToReadableText(extractedText)
            } else {
                buildString {
                    var cursor = 0
                    val step = 160_000
                    while (cursor < extractedText.length) {
                        var end = (cursor + step).coerceAtMost(extractedText.length)
                        if (end < extractedText.length) {
                            val tagEnd = extractedText.indexOf("</p>", startIndex = end, ignoreCase = true)
                            if (tagEnd in end..(end + 12_000)) end = tagEnd + 4
                        }
                        val piece = htmlToReadableText(extractedText.substring(cursor, end))
                        if (piece.isNotBlank()) {
                            if (isNotEmpty()) append("\n\n")
                            append(piece)
                        }
                        cursor = end
                    }
                }
            }
        } else {
            extractedText.trim()
        }

        val finalText = if (cleanText.length > 25) {
            cleanText
        } else if (mobiFile.length() > mobiMaxBytes) {
            "Este arquivo MOBI excede o limite de leitura direta em memória (12 MB). Para livros muito grandes, utilize o formato EPUB ou TXT."
        } else {
            "Este arquivo MOBI utiliza compressão proprietária (HUFF/CDIC) ou DRM. Tente exportar ou converter para EPUB/TXT sem DRM."
        }

        val chapters = mutableListOf<ChapterEntity>()
        val chunkLimit = 140_000
        var offset = 0
        val maxChapters = 2500
        while (offset < finalText.length && chapters.size < maxChapters) {
            var end = (offset + chunkLimit).coerceAtMost(finalText.length)
            if (end < finalText.length) {
                val paraBreak = finalText.lastIndexOf("\n\n", startIndex = end)
                if (paraBreak > offset + 20_000) {
                    end = paraBreak + 2
                }
            }
            val slice = finalText.substring(offset, end)
            val organized = normalizeAndOrganizeBookText(slice)
            val split = splitTextIntoChapters(
                organized,
                defaultPrefix = "Capítulo",
                maxCharsPerChapter = 12_000
            )
            for ((rawTitle, chBody) in split) {
                if (chapters.size >= maxChapters) break
                if (chBody.isBlank()) continue
                val chIdx = chapters.size
                val resolvedTitle = if (rawTitle.startsWith("Capítulo ")) "Capítulo ${chIdx + 1}" else rawTitle
                chapters.add(
                    ChapterEntity(
                        id = "${bookId}_$chIdx",
                        bookId = bookId,
                        chapterIndex = chIdx,
                        title = resolvedTitle.take(140),
                        contentText = chBody,
                        headingsJson = encodeChapterHeadingsJson(extractSubchapterHeadings(chBody, resolvedTitle))
                    )
                )
            }
            offset = end
        }
        if (chapters.isEmpty()) {
            chapters.add(
                ChapterEntity(
                    id = "${bookId}_0",
                    bookId = bookId,
                    chapterIndex = 0,
                    title = "Capítulo 1",
                    contentText = "Arquivo MOBI sem conteúdo legível."
                )
            )
        }

        val (smartCoverPath, smartHex) = SmartCoverGenerator(context).generateCover(
            bookId = bookId,
            title = fallbackTitle,
            author = "eBook MOBI",
            format = "MOBI",
            collectionTag = "eBooks"
        )
        val book = BookEntity(
            id = bookId,
            title = fallbackTitle.take(200),
            author = "eBook MOBI",
            format = "MOBI",
            localFilePath = mobiFile.absolutePath,
            coverColorHex = smartHex ?: pickCoverColor(fallbackTitle),
            coverImagePath = smartCoverPath,
            collectionTag = "eBooks",
            totalChapters = chapters.size,
            pdfReflowEnabled = true,
            isOfflineAvailable = true
        )
        return ConvertedBookBundle(book, chapters)
    }

    private fun parseTxt(bookId: String, txtFile: File, fallbackTitle: String): ConvertedBookBundle {
        val chapters = mutableListOf<ChapterEntity>()
        val maxTotalChars = 15_000_000
        val maxChapters = 2500
        val targetChunkChars = 120_000
        val hardChunkChars = 180_000

        val chunkBuffer = StringBuilder(targetChunkChars + 4096)
        var totalCharsRead = 0

        fun flushChunkToChapters() {
            val rawChunk = chunkBuffer.toString().trim()
            chunkBuffer.setLength(0)
            if (rawChunk.isEmpty() || chapters.size >= maxChapters) return
            val organized = normalizeAndOrganizeBookText(rawChunk)
            if (organized.isBlank()) return
            val split = splitTextIntoChapters(
                organized,
                defaultPrefix = "Parte",
                maxCharsPerChapter = 12_000
            )
            for ((rawTitle, chBody) in split) {
                if (chapters.size >= maxChapters) break
                if (chBody.isBlank()) continue
                val chIdx = chapters.size
                val resolvedTitle = if (rawTitle.startsWith("Parte ")) "Parte ${chIdx + 1}" else rawTitle
                chapters.add(
                    ChapterEntity(
                        id = "${bookId}_$chIdx",
                        bookId = bookId,
                        chapterIndex = chIdx,
                        title = resolvedTitle.take(140),
                        contentText = chBody,
                        headingsJson = encodeChapterHeadingsJson(extractSubchapterHeadings(chBody, resolvedTitle))
                    )
                )
            }
        }

        txtFile.bufferedReader(Charsets.UTF_8).use { reader ->
            val charBuf = CharArray(16_384)
            while (totalCharsRead < maxTotalChars && chapters.size < maxChapters) {
                val n = reader.read(charBuf)
                if (n <= 0) break
                val take = n.coerceAtMost(maxTotalChars - totalCharsRead)
                chunkBuffer.append(charBuf, 0, take)
                totalCharsRead += take

                val hasSpaceBreak = chunkBuffer.length >= targetChunkChars &&
                    (chunkBuffer.indexOf("\n\n", startIndex = targetChunkChars - 4096) >= 0)
                if (hasSpaceBreak || chunkBuffer.length >= hardChunkChars) {
                    val splitAt = if (chunkBuffer.length >= hardChunkChars) {
                        val lastPara = chunkBuffer.lastIndexOf("\n\n")
                        if (lastPara >= 40_000) {
                            lastPara + 2
                        } else {
                            val lastLine = chunkBuffer.lastIndexOf("\n")
                            if (lastLine >= 40_000) lastLine + 1 else chunkBuffer.length
                        }
                    } else {
                        val para = chunkBuffer.indexOf("\n\n", startIndex = targetChunkChars - 4096)
                        if (para > 0) para + 2 else chunkBuffer.length
                    }
                    if (splitAt >= chunkBuffer.length) {
                        flushChunkToChapters()
                    } else {
                        val tail = chunkBuffer.substring(splitAt)
                        chunkBuffer.setLength(splitAt)
                        flushChunkToChapters()
                        chunkBuffer.append(tail)
                    }
                }
            }
        }
        flushChunkToChapters()

        if (chapters.isEmpty()) {
            chapters.add(
                ChapterEntity(
                    id = "${bookId}_0",
                    bookId = bookId,
                    chapterIndex = 0,
                    title = "Parte 1",
                    contentText = "Arquivo de texto vazio."
                )
            )
        }

        val (smartCoverPath, smartHex) = SmartCoverGenerator(context).generateCover(
            bookId = bookId,
            title = fallbackTitle,
            author = "Texto Simples",
            format = "TXT",
            collectionTag = "Documentos"
        )
        val book = BookEntity(
            id = bookId,
            title = fallbackTitle.take(200),
            author = "Texto Simples",
            format = "TXT",
            localFilePath = txtFile.absolutePath,
            coverColorHex = smartHex ?: pickCoverColor(fallbackTitle),
            coverImagePath = smartCoverPath,
            collectionTag = "Documentos",
            totalChapters = chapters.size,
            pdfReflowEnabled = true,
            isOfflineAvailable = true
        )
        return ConvertedBookBundle(book, chapters)
    }

    private fun parseExtendedFormat(
        bookId: String,
        localFile: File,
        format: String,
        fallbackTitle: String
    ): ConvertedBookBundle {
        val parsed = when (format) {
            "FB2" -> ExtendedFormatsParser.parseFb2File(localFile, fallbackTitle)
            "DOCX" -> ExtendedFormatsParser.parseDocx(localFile, fallbackTitle)
            "ODT" -> ExtendedFormatsParser.parseOdt(localFile, fallbackTitle)
            "RTF" -> ExtendedFormatsParser.parseRtf(
                readFilePrefixSafely(localFile, 16L * 1024L * 1024L) ?: ByteArray(0),
                fallbackTitle
            )
            "HTML" -> ExtendedFormatsParser.parseHtml(localFile.readText(Charsets.UTF_8), fallbackTitle)
            "MD" -> ExtendedFormatsParser.parseMarkdown(localFile.readText(Charsets.UTF_8), fallbackTitle)
            "CBZ" -> ExtendedFormatsParser.parseCbz(
                file = localFile,
                bookId = bookId,
                mediaDir = bookMediaDir(bookId),
                coversDir = coversDir,
                fallbackTitle = fallbackTitle
            )
            else -> error("Formato não suportado: $format")
        }

        val chapters = parsed.chapters.mapIndexed { idx, ch ->
            val headings = ch.headings.ifEmpty {
                if (ch.contentText.isNotBlank()) extractSubchapterHeadings(ch.contentText, ch.title) else emptyList()
            }
            ChapterEntity(
                id = "${bookId}_$idx",
                bookId = bookId,
                chapterIndex = idx,
                title = ch.title.take(140).ifBlank { "Capítulo ${idx + 1}" },
                contentText = ch.contentText,
                headingsJson = encodeChapterHeadingsJson(headings),
                mediaBlocksJson = encodeChapterMediaBlocksJson(ch.mediaBlocks)
            )
        }.ifEmpty {
            listOf(
                ChapterEntity(
                    id = "${bookId}_0",
                    bookId = bookId,
                    chapterIndex = 0,
                    title = "Capítulo 1",
                    contentText = "Arquivo $format sem conteúdo legível."
                )
            )
        }

        var coverPath = parsed.coverImagePath
        if (coverPath == null && parsed.coverBytes != null && parsed.coverBytes.isNotEmpty()) {
            val saved = File(coversDir, "${bookId}_cover.${parsed.coverExtension}")
            runCatching {
                saved.writeBytes(parsed.coverBytes)
                coverPath = saved.absolutePath
            }
        }
        var coverHex = pickCoverColor(parsed.title)
        if (coverPath == null) {
            val (smartCoverPath, smartHex) = SmartCoverGenerator(context).generateCover(
                bookId = bookId,
                title = parsed.title,
                author = parsed.author,
                format = format,
                collectionTag = parsed.collectionTag
            )
            coverPath = smartCoverPath
            if (!smartHex.isNullOrBlank()) coverHex = smartHex
        }

        val book = BookEntity(
            id = bookId,
            title = parsed.title.take(200),
            author = parsed.author.take(160),
            format = format,
            localFilePath = localFile.absolutePath,
            coverColorHex = coverHex,
            coverImagePath = coverPath,
            collectionTag = parsed.collectionTag,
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

        val out = ByteArrayOutputStream(minOf(data.size * 2, 4 * 1024 * 1024))
        val maxDecodedTotalBytes = 10 * 1024 * 1024
        for (i in 1..textRecordCount) {
            if (out.size() >= maxDecodedTotalBytes) break
            val start = recordOffsets[i]
            val end = if (i + 1 < numRecords) recordOffsets[i + 1] else data.size
            if (start < 0 || end <= start || end > data.size) continue
            val chunk = data.copyOfRange(start, end)
            when (compression) {
                1 -> out.write(chunk)
                2 -> out.write(decompressPalmDocLz77Static(chunk))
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

    private fun normalizeInputUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun maybeUpgradeAo3FullWorkUrl(url: String): String {
        if (!url.contains("archiveofourown.org/works/", ignoreCase = true)) return url
        val workId = Regex("/works/(\\d+)").find(url)?.groupValues?.getOrNull(1)
        return if (workId != null) {
            "https://archiveofourown.org/works/$workId?view_full_work=true&view_adult=true"
        } else if (!url.contains("view_full_work=")) {
            val sep = if ('?' in url) "&" else "?"
            "${url}${sep}view_full_work=true&view_adult=true"
        } else {
            url
        }
    }

    private fun fetchHtml(url: String): String {
        val normalized = normalizeInputUrl(url)
        val candidates = buildList {
            add(normalized)
            if (normalized.contains("www.fanfiction.net/s/", ignoreCase = true)) {
                add(normalized.replace("www.fanfiction.net", "m.fanfiction.net", ignoreCase = true))
            }
        }
        var lastError: Throwable? = null
        for (candidateUrl in candidates) {
            val res = runCatching {
                val reqBuilder = Request.Builder()
                    .url(candidateUrl)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7")
                if (candidateUrl.contains("archiveofourown.org", ignoreCase = true)) {
                    reqBuilder.header("Cookie", "view_adult=true")
                }
                httpClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Falha ao acessar o link (HTTP ${response.code}).")
                    }
                    response.body?.string() ?: error("A página retornou conteúdo vazio.")
                }
            }
            if (res.isSuccess) return res.getOrThrow()
            lastError = res.exceptionOrNull()
        }
        throw lastError ?: IllegalStateException("Falha ao acessar o link.")
    }

    private fun fetchRawJson(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "application/json,text/html,*/*")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun isFanficOrSerial(url: String, html: String): Boolean {
        val lowUrl = url.lowercase()
        if (lowUrl.contains("archiveofourown.org") ||
            lowUrl.contains("fanfiction.net") ||
            lowUrl.contains("fictionpress.com") ||
            lowUrl.contains("spiritfanfiction.com") ||
            lowUrl.contains("spiritfanfics.com") ||
            lowUrl.contains("fanfiction.com.br") ||
            lowUrl.contains("wattpad.com") ||
            lowUrl.contains("royalroad.com") ||
            lowUrl.contains("scribblehub.com")
        ) return true

        return html.contains("selected_id", ignoreCase = true) ||
            html.contains("chap_select", ignoreCase = true) ||
            html.contains("listagem-capitulos", ignoreCase = true) ||
            html.contains("id=\"chapters\"", ignoreCase = true) ||
            Regex("<a[^>]*rel=[\"']?next[\"']?", RegexOption.IGNORE_CASE).containsMatchIn(html)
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
            val bytes = mediaHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null to null
                val bodyBytes = resp.body?.bytes() ?: return@runCatching null to null
                if (bodyBytes.size > 4 * 1024 * 1024) return@runCatching null to null
                bodyBytes
            }
            val decoded = SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 480, 640) ?: return@runCatching null to null
            val maxDim = 480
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
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            val hex = extractDominantHexFromBitmap(scaled)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            destFile.absolutePath to hex
        }.getOrDefault(null to null)
    }

    private fun saveCoverBytesAndSampleColor(bookId: String, bytes: ByteArray): Pair<String?, String?> {
        return runCatching {
            val decoded = SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 480, 640) ?: return@runCatching null to null
            val maxDim = 480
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
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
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
        var bestColor = Color.rgb(27, 34, 56)

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                if (Color.alpha(pixel) >= 180) {
                    Color.colorToHSV(pixel, hsv)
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
            Color.red(bestColor),
            Color.green(bestColor),
            Color.blue(bestColor)
        )
    }

    private fun collectAllTocLinksWithPlatformSupport(initialHtml: String, baseUrl: String): List<String> {
        val urls = linkedSetOf<String>()
        urls.addAll(extractTocChapterUrls(initialHtml, baseUrl))

        if (urls.size < 2 && baseUrl.contains("archiveofourown.org/works/", ignoreCase = true)) {
            val workId = Regex("/works/(\\d+)").find(baseUrl)?.groupValues?.getOrNull(1)
            if (workId != null) {
                val navHtml = runCatching {
                    fetchHtml("https://archiveofourown.org/works/$workId/navigate")
                }.getOrNull()
                if (!navHtml.isNullOrBlank()) {
                    urls.addAll(extractTocChapterUrls(navHtml, baseUrl))
                }
            }
        }

        if (baseUrl.contains("scribblehub.com/series/", ignoreCase = true)) {
            val seriesBase = baseUrl.substringBefore('?')
            for (page in 1..4) {
                val tocHtml = runCatching { fetchHtml("$seriesBase?toc=$page") }.getOrNull() ?: break
                val beforeSize = urls.size
                urls.addAll(extractTocChapterUrls(tocHtml, seriesBase))
                if (urls.size == beforeSize) break
            }
        }

        return urls.toList()
    }

    private fun extractMultiChaptersIfPresent(
        bookId: String,
        baseUrl: String,
        initialHtml: String,
        isFicHint: Boolean
    ): List<ChapterEntity> {
        val inline = extractInlineFicChapters(bookId, initialHtml, baseUrl)
        val tocUrls = collectAllTocLinksWithPlatformSupport(initialHtml, baseUrl)

        if (inline.size >= 2 && inline.size >= tocUrls.size) {
            return inline
        }

        if (tocUrls.size >= 2) {
            val collected = mutableListOf<ChapterEntity>()
            val seenCanonUrls = mutableSetOf<String>()
            val baseCanon = canonicalUrlForDedup(baseUrl)
            tocUrls.take(150).forEach { rawChUrl ->
                val chUrl = if (rawChUrl.contains("archiveofourown.org/works/", true) && !rawChUrl.contains("view_adult=")) {
                    rawChUrl + (if ('?' in rawChUrl) "&" else "?") + "view_adult=true"
                } else {
                    rawChUrl
                }
                val canon = canonicalUrlForDedup(chUrl)
                if (!seenCanonUrls.add(canon)) return@forEach

                runCatching {
                    val chHtml = if (canon == baseCanon) initialHtml else fetchHtml(chUrl)
                    val idx = collected.size
                    val parsed = extractMainArticleTextAndMedia(
                        html = chHtml,
                        bookId = bookId,
                        chapterKey = "toc_$idx",
                        baseUrl = chUrl
                    )
                    if (parsed.text.length > 40) {
                        val rawHeading = extractHeadingFromHtml(chHtml)
                        val title = rawHeading
                            .ifBlank { cleanWebTitleAndAuthor(extractHtmlTitle(chHtml), "", chUrl).first }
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

        val firstNext = extractNextChapterUrl(initialHtml, baseUrl)
        if (firstNext != null && (isFicHint || canonicalUrlForDedup(firstNext) != canonicalUrlForDedup(baseUrl))) {
            val collected = mutableListOf<ChapterEntity>()
            val visited = mutableSetOf(canonicalUrlForDedup(baseUrl))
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
            while (nextUrl != null && collected.size < 120 && visited.add(canonicalUrlForDedup(nextUrl))) {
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

        if (inline.isNotEmpty()) return inline
        return emptyList()
    }

    private fun extractInlineFicChapters(bookId: String, html: String, baseUrl: String): List<ChapterEntity> {
        val chapterOpenRegex = Regex("<div[^>]*id=[\"']chapter-\\d+[\"'][^>]*>", RegexOption.IGNORE_CASE)
        val openMatches = chapterOpenRegex.findAll(html).toList()
        if (openMatches.isEmpty()) return emptyList()
        val result = mutableListOf<ChapterEntity>()
        openMatches.forEach { openMatch ->
            val blockHtml = extractBalancedElementInnerHtml(html, openMatch.range.first, "div")
                ?: return@forEach
            val idx = result.size
            val title = extractHeadingFromHtml(blockHtml).ifBlank { "Capítulo ${idx + 1}" }
            val cleanedBlock = stripWebBoilerplate(blockHtml)
            val userstuff = Regex("<div[^>]*class=[\"'][^\"']*userstuff[^\"']*[\"'][^>]*>", RegexOption.IGNORE_CASE)
                .find(cleanedBlock)
                ?.let { extractBalancedElementInnerHtml(cleanedBlock, it.range.first, "div") }
                ?: cleanedBlock
            val parsed = htmlToReadableTextHeadingsAndMedia(
                html = userstuff,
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

    private fun extractTocChapterUrls(html: String, baseUrl: String): List<String> =
        extractTocChapterUrlsFromHtml(html, baseUrl)

    private fun extractNextChapterUrl(html: String, baseUrl: String): String? =
        extractNextChapterUrlFromHtml(html, baseUrl)

    private fun extractHtmlTitle(html: String): String =
        extractRawHtmlTitle(html)

    private fun extractHtmlAuthor(html: String): String =
        extractAuthorFromHtml(html)

    private fun extractHeadingFromHtml(html: String): String {
        val h = Regex("<h[1-3][^>]*>(.*?)</h[1-3]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
            .map { m ->
                decodeHtmlEntities(m.groupValues[1].replace(Regex("<[^>]+>"), " "))
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .firstOrNull { candidate ->
                candidate.isNotBlank() &&
                    !candidate.equals("Chapter Text", true) &&
                    !candidate.equals("Work Text", true) &&
                    !candidate.equals("Notes:", true) &&
                    !candidate.equals("Summary:", true)
            }
            .orEmpty()
            .replace(Regex("\\[\\[?GLOW_[A-Za-z0-9_:]*\\]\\]?", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(?i)\\[/?glow(?:[=_:\\s][^\\]]*)?\\]"), "")
            .trim()
        return com.example.ui.screens.cleanChapterDisplayTitle(h).take(120)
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
        val mainSlice = extractMainArticleHtmlSlice(html)
        return htmlToReadableTextHeadingsAndMedia(
            html = mainSlice,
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
        baseUrl: String?,
        maxImagesToExtract: Int = 24,
        isPdfOrOcr: Boolean = false,
        downloadRemoteImages: Boolean = true
    ): HtmlExtractedContent {
        var working = stripBlockLinear(
            stripBlockLinear(
                stripBlockLinear(html, "<script", "</script>"),
                "<style",
                "</style>"
            ),
            "<!--",
            "-->"
        )

        val pendingMedia = mutableListOf<PendingMediaItem>()
        var figureCounter = 1
        var tableCounter = 1
        var extractedImageCount = 0

        fun extractInnerTagLinear(src: String, tagName: String): String {
            val openIdx = src.indexOf("<$tagName", ignoreCase = true)
            if (openIdx < 0) return ""
            val gtIdx = src.indexOf('>', startIndex = openIdx)
            if (gtIdx < 0) return ""
            val closeIdx = src.indexOf("</$tagName>", startIndex = gtIdx + 1, ignoreCase = true)
            if (closeIdx <= gtIdx) return ""
            return stripTagsClean(src.substring(gtIdx + 1, closeIdx))
        }

        working = replaceBlockLinear(working, "<table", "</table>", maxBlockLen = 180_000) { tableHtml ->
            val caption = extractInnerTagLinear(tableHtml, "caption")

            val headers = mutableListOf<String>()
            val rows = mutableListOf<List<String>>()
            var trCursor = 0
            while (trCursor < tableHtml.length && rows.size < 40) {
                val trOpen = tableHtml.indexOf("<tr", startIndex = trCursor, ignoreCase = true)
                if (trOpen < 0) break
                val trGt = tableHtml.indexOf('>', trOpen)
                if (trGt < 0) break
                val trClose = tableHtml.indexOf("</tr>", startIndex = trGt + 1, ignoreCase = true)
                val trEnd = if (trClose >= 0) trClose else tableHtml.length
                val trHtml = tableHtml.substring(trGt + 1, trEnd)
                val thCells = extractTableCellsLinear(trHtml, "th")
                val tdCells = extractTableCellsLinear(trHtml, "td")
                if (thCells.isNotEmpty() && headers.isEmpty()) {
                    headers.addAll(thCells)
                } else if (tdCells.isNotEmpty()) {
                    rows.add(tdCells)
                } else if (thCells.isNotEmpty()) {
                    rows.add(thCells)
                }
                trCursor = if (trClose >= 0) trClose + 5 else tableHtml.length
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

        if (bookId.isNotBlank() && maxImagesToExtract > 0) {
            working = replaceBlockLinear(working, "<figure", "</figure>", maxBlockLen = 120_000) { figHtml ->
                val imgTag = Regex("<(?:img|image)\\b[^>]*>", RegexOption.IGNORE_CASE).find(figHtml)?.value
                val caption = extractInnerTagLinear(figHtml, "figcaption")
                if (imgTag == null) {
                    if (caption.isNotBlank()) "\n\n$caption\n\n" else ""
                } else if (extractedImageCount >= maxImagesToExtract) {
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
                        baseUrl = baseUrl,
                        downloadRemoteImages = downloadRemoteImages
                    )
                    if (savedPath != null) extractedImageCount++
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
                if (extractedImageCount >= maxImagesToExtract) {
                    return@replace ""
                }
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
                        baseUrl = baseUrl,
                        downloadRemoteImages = downloadRemoteImages
                    )
                    if (savedPath != null) extractedImageCount++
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

        val markedHeadings = markHeadingsLinear(working)

        val withBreaks = markedHeadings
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n[[GLOW_BR]]\n")
            .replace(Regex("</(p|div|pre|h1|h2|h3|h4|h5|h6|li|blockquote|section|article|tr)>", RegexOption.IGNORE_CASE), "\n\n[[GLOW_P]]\n\n")
            .replace(Regex("<(p|div|blockquote|section|article|li)\\b[^>]*>", RegexOption.IGNORE_CASE), "\n\n[[GLOW_P]]\n\n")
            .replace(
                Regex(
                    "</?(?:span|b|strong|i|em|u|s|strike|del|ins|mark|small|big|sub|sup|font|a|abbr|acronym|bdi|bdo|cite|code|dfn|kbd|q|samp|time|var|wbr|ruby|rt|rp)\\b[^>]*>",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(Regex("<[^>]+>"), " ")

        val decoded = decodeHtmlEntities(withBreaks)
            .replace('\u00A0', ' ')
            .replace("\u00AD", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val rawBlocks = decoded.split(Regex("\\[\\[GLOW_P\\]\\]"))
        val rebuilt = StringBuilder()
        for (rawBlock in rawBlocks) {
            val cleanedBlock = repairInlineBrokenHyphenation(
                rawBlock
                    .replace(Regex("-\\s*\\n\\s*"), "")
                    .replace(Regex("[ \\t\\x0B\\f\\n]+"), " ")
                    .replace("[[GLOW_BR]]", "\n")
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")
                    .trim()
            )
            if (cleanedBlock.isNotEmpty()) {
                if (rebuilt.isNotEmpty()) rebuilt.append("\n\n")
                rebuilt.append(cleanedBlock)
            }
        }
        val normalized = rebuilt.toString()
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        val headingMarkerRegex = Regex("\\[\\[GLOW_H([1-4]):(.*?)\\]\\]")
        val mediaMarkerRegex = Regex("\\[\\[GLOW_MEDIA:(\\d+)\\]\\]")
        val rawParagraphs = normalized.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        val paragraphs = mutableListOf<String>()
        for (p in rawParagraphs) {
            val prev = paragraphs.lastOrNull()
            val isSpecial = headingMarkerRegex.containsMatchIn(p) || mediaMarkerRegex.containsMatchIn(p)
            val prevSpecial = prev == null || headingMarkerRegex.containsMatchIn(prev) || mediaMarkerRegex.containsMatchIn(prev)
            if (!isSpecial && !prevSpecial && shouldMergeBrokenParagraphs(prev!!, p)) {
                paragraphs[paragraphs.lastIndex] = mergeTwoLinesSmartly(prev, p)
            } else {
                paragraphs.add(p)
            }
        }

        val sb = StringBuilder()
        val headings = mutableListOf<ChapterHeading>()
        val mediaBlocks = mutableListOf<ChapterMediaBlock>()

        for (p in paragraphs) {
            var blockText = p
            val headingMatches = headingMarkerRegex.findAll(blockText).toList()
            if (headingMatches.isNotEmpty()) {
                for (hMatch in headingMatches) {
                    val level = hMatch.groupValues[1].toIntOrNull() ?: 2
                    val title = hMatch.groupValues[2].trim()
                    if (title.isNotEmpty()) {
                        headings.add(ChapterHeading(title = title, charOffset = sb.length, level = level))
                    }
                }
                blockText = headingMarkerRegex.replace(blockText) { m ->
                    val title = m.groupValues[2].trim()
                    if (title.isNotEmpty()) "\n\n$title\n\n" else ""
                }.trim()
            }

            val mediaMatches = mediaMarkerRegex.findAll(blockText).toList()
            if (mediaMatches.isNotEmpty()) {
                for (m in mediaMatches) {
                    val mediaIdx = m.groupValues[1].toIntOrNull()
                    val item = mediaIdx?.let { pendingMedia.getOrNull(it) }
                    if (item != null) {
                        val anchorStart = sb.length
                        val placeholder = item.placeholderText
                        val anchorEnd = anchorStart + placeholder.length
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
                }
                blockText = mediaMarkerRegex.replace(blockText) { m ->
                    val mediaIdx = m.groupValues[1].toIntOrNull()
                    val item = mediaIdx?.let { pendingMedia.getOrNull(it) }
                    item?.placeholderText ?: ""
                }.trim()
            }

            val sanitized = blockText
                .replace(Regex("\\[\\[?GLOW_[^\\]]*\\]\\]?", RegexOption.IGNORE_CASE), "")
                .replace(Regex("(?i)\\[/?glow(?:[=_:\\s][^\\]]*)?\\]"), "")
                .trim()

            if (sanitized.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(sanitized)
            }
        }
        val finalText = normalizeAndOrganizeBookText(sb.toString().trim(), isPdfOrOcr = isPdfOrOcr)
        val remappedMedia = remapMediaBlocksToText(finalText, mediaBlocks)
        val finalHeadings = mergeHeadings(
            headings,
            extractSubchapterHeadings(finalText, headings.firstOrNull { it.level == 1 }?.title.orEmpty())
        )
        return HtmlExtractedContent(
            text = finalText,
            headings = finalHeadings,
            mediaBlocks = remappedMedia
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

    private fun extractTableCellsLinear(trHtml: String, cellTag: String): List<String> {
        val cells = mutableListOf<String>()
        var cursor = 0
        val openToken = "<$cellTag"
        val closeToken = "</$cellTag>"
        while (cursor < trHtml.length) {
            val open = trHtml.indexOf(openToken, startIndex = cursor, ignoreCase = true)
            if (open < 0) break
            val nextCh = trHtml.getOrNull(open + openToken.length)
            if (nextCh != null && nextCh != '>' && !nextCh.isWhitespace()) {
                cursor = open + openToken.length
                continue
            }
            val gt = trHtml.indexOf('>', open)
            if (gt < 0) break
            val close = trHtml.indexOf(closeToken, startIndex = gt + 1, ignoreCase = true)
            val end = if (close >= 0) close else trHtml.length
            cells.add(stripTagsClean(trHtml.substring(gt + 1, end)))
            cursor = if (close >= 0) close + closeToken.length else trHtml.length
        }
        return cells
    }

    private fun markHeadingsLinear(input: String): String {
        val sb = StringBuilder(input.length)
        var cursor = 0
        while (cursor < input.length) {
            val idx = input.indexOf("<h", startIndex = cursor, ignoreCase = true)
            if (idx < 0 || idx + 3 >= input.length) {
                sb.append(input, cursor, input.length)
                break
            }
            val levelCh = input[idx + 2]
            val after = input[idx + 3]
            if (levelCh !in '1'..'4' || (after != '>' && !after.isWhitespace())) {
                sb.append(input, cursor, idx + 2)
                cursor = idx + 2
                continue
            }
            val gt = input.indexOf('>', idx + 3)
            if (gt < 0) {
                sb.append(input, cursor, input.length)
                break
            }
            val closeTag = "</h$levelCh>"
            val close = input.indexOf(closeTag, startIndex = gt + 1, ignoreCase = true)
            if (close < 0 || close - gt > 2048) {
                sb.append(input, cursor, gt + 1)
                cursor = gt + 1
                continue
            }
            sb.append(input, cursor, idx)
            val innerText = decodeHtmlEntities(input.substring(gt + 1, close).replace(Regex("<[^>]+>"), " "))
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(120)
            if (innerText.isBlank()) {
                sb.append("\n\n")
            } else {
                sb.append("\n\n[[GLOW_H").append(levelCh).append(':').append(innerText).append("]]\n\n")
            }
            cursor = close + closeTag.length
        }
        return sb.toString()
    }

    private fun resolveAndSaveHtmlImage(
        src: String?,
        bookId: String,
        chapterKey: String,
        index: Int,
        zipEntryLookup: ((String) -> ByteArray?)?,
        zipHtmlDir: String,
        baseUrl: String?,
        downloadRemoteImages: Boolean = true
    ): String? {
        if (src.isNullOrBlank()) return null
        return runCatching {
            val bytes: ByteArray? = when {
                src.startsWith("data:image", ignoreCase = true) -> {
                    val b64 = src.substringAfter("base64,", "")
                    if (b64.isNotBlank() && b64.length <= 3 * 1024 * 1024) {
                        Base64.decode(b64, Base64.DEFAULT)
                    } else {
                        null
                    }
                }
                zipEntryLookup != null -> {
                    val cleanSrc = urlDecodeSafe(src).replace('\\', '/').substringBefore('#').substringBefore('?')
                    val resolved = normalizeZipPathStatic(zipHtmlDir + cleanSrc)
                    zipEntryLookup(resolved) ?: zipEntryLookup(cleanSrc)
                }
                baseUrl != null && downloadRemoteImages -> {
                    val absUrl = resolveAbsoluteUrl(baseUrl, src) ?: return@runCatching null
                    val req = Request.Builder()
                        .url(absUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15)")
                        .build()
                    mediaHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) null
                        else resp.body?.bytes()?.takeIf { it.size in 128..(4 * 1024 * 1024) }
                    }
                }
                else -> null
            }
            if (bytes == null || bytes.isEmpty()) return@runCatching null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth in 1 until 24 || opts.outHeight in 1 until 24) return@runCatching null

            val decoded = SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 720, 720) ?: return@runCatching null
            val maxDim = 720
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
                outBmp.compress(Bitmap.CompressFormat.JPEG, 84, out)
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
            val title = rawChapters.firstOrNull()?.first ?: defaultPrefix.ifBlank { "Capítulo 1" }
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

    private fun decodeHtmlEntities(input: String): String =
        decodeHtmlEntitiesStatic(input)

    private fun splitTextIntoChapters(
        text: String,
        defaultPrefix: String,
        maxCharsPerChapter: Int
    ): List<Pair<String, String>> {
        val cleanPrefix = defaultPrefix.trim().ifBlank { "Capítulo" }
        val paragraphs = text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return listOf(cleanPrefix to text)

        val chapterHeadingRegex = Regex(
            "^(cap[ií]tulo|chapter|parte|part|se[çc][ãa]o|liv[ro]+)\\s+([0-9ivxlcdm]+.*)?$",
            RegexOption.IGNORE_CASE
        )

        val chapters = mutableListOf<Pair<String, String>>()
        var currentTitle = cleanPrefix
        var splitCounter = 0
        val currentBody = StringBuilder()

        for (p in paragraphs) {
            val isHeading = p.length < 80 && chapterHeadingRegex.matches(p.lines().first().trim())
            if ((isHeading && currentBody.isNotEmpty()) || currentBody.length + p.length > maxCharsPerChapter) {
                if (currentBody.isNotEmpty()) {
                    chapters.add(currentTitle to currentBody.toString().trim())
                    currentBody.clear()
                    if (isHeading) {
                        currentTitle = p.lines().first().trim()
                        continue
                    } else {
                        splitCounter++
                        currentTitle = "$cleanPrefix — Parte ${splitCounter + 1}"
                    }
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
        return if (chapters.isEmpty()) listOf(cleanPrefix to text) else chapters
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

    companion object {

        fun decodeHtmlEntitiesStatic(input: String): String {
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

        fun canonicalUrlForDedup(url: String): String {
            val noFrag = url.substringBefore('#').trim()
            val cleanedQuery = if ('?' in noFrag) {
                val base = noFrag.substringBefore('?')
                val keptParams = noFrag.substringAfter('?').split('&').filter { param ->
                    val k = param.substringBefore('=').lowercase()
                    k != "view_full_work" && k != "view_adult"
                }
                if (keptParams.isEmpty()) base else "$base?${keptParams.joinToString("&")}"
            } else {
                noFrag
            }
            return cleanedQuery.trimEnd('/')
        }

        fun stripBlockLinear(input: String, openPrefix: String, closeTag: String, replacement: String = ""): String {
            if (input.isEmpty()) return input
            var cursor = 0
            val sb = StringBuilder(input.length)
            val isComment = openPrefix == "<!--"
            while (cursor < input.length) {
                val start = input.indexOf(openPrefix, startIndex = cursor, ignoreCase = !isComment)
                if (start < 0) {
                    sb.append(input, cursor, input.length)
                    break
                }
                val contentStart = if (isComment) {
                    start + openPrefix.length
                } else {
                    val nextCh = input.getOrNull(start + openPrefix.length)
                    if (nextCh != null && nextCh != '>' && !nextCh.isWhitespace()) {
                        sb.append(input, cursor, start + openPrefix.length)
                        cursor = start + openPrefix.length
                        continue
                    }
                    val gt = input.indexOf('>', start + openPrefix.length)
                    if (gt < 0) {
                        sb.append(input, cursor, start)
                        if (replacement.isNotEmpty()) sb.append(replacement)
                        break
                    }
                    gt + 1
                }
                sb.append(input, cursor, start)
                if (replacement.isNotEmpty()) sb.append(replacement)
                val close = input.indexOf(closeTag, startIndex = contentStart, ignoreCase = !isComment)
                if (close < 0) {
                    break
                }
                cursor = close + closeTag.length
            }
            return sb.toString()
        }

        fun replaceBlockLinear(
            input: String,
            openPrefix: String,
            closeTag: String,
            maxBlockLen: Int = 200_000,
            transform: (innerHtml: String) -> String
        ): String {
            if (input.isEmpty()) return input
            var cursor = 0
            val sb = StringBuilder(input.length)
            while (cursor < input.length) {
                val start = input.indexOf(openPrefix, startIndex = cursor, ignoreCase = true)
                if (start < 0) {
                    sb.append(input, cursor, input.length)
                    break
                }
                val nextCh = input.getOrNull(start + openPrefix.length)
                if (nextCh != null && nextCh != '>' && !nextCh.isWhitespace()) {
                    sb.append(input, cursor, start + openPrefix.length)
                    cursor = start + openPrefix.length
                    continue
                }
                val gt = input.indexOf('>', start + openPrefix.length)
                if (gt < 0) {
                    sb.append(input, cursor, input.length)
                    break
                }
                val close = input.indexOf(closeTag, startIndex = gt + 1, ignoreCase = true)
                if (close < 0 || close - gt > maxBlockLen) {
                    sb.append(input, cursor, gt + 1)
                    cursor = gt + 1
                    continue
                }
                sb.append(input, cursor, start)
                sb.append(transform(input.substring(gt + 1, close)))
                cursor = close + closeTag.length
            }
            return sb.toString()
        }

        fun decompressPalmDocLz77Static(src: ByteArray): ByteArray {
            if (src.isEmpty()) return ByteArray(0)
            var out = ByteArray(maxOf(src.size * 2, 4096))
            var size = 0
            val maxRecordBytes = 1024 * 1024

            fun ensureCapacity(extra: Int) {
                val needed = size + extra
                if (needed <= out.size) return
                var newCap = out.size * 2
                while (newCap < needed) {
                    newCap *= 2
                }
                out = out.copyOf(newCap.coerceAtMost(maxRecordBytes))
            }

            var i = 0
            while (i < src.size && size < maxRecordBytes) {
                val c = src[i++].toInt() and 0xFF
                when {
                    c == 0 -> {
                        ensureCapacity(1)
                        if (size < out.size) out[size++] = 0
                    }
                    c in 1..8 -> {
                        val count = c.coerceAtMost(src.size - i).coerceAtMost(maxRecordBytes - size)
                        ensureCapacity(count)
                        val copyLen = count.coerceAtMost(out.size - size)
                        if (copyLen > 0) {
                            System.arraycopy(src, i, out, size, copyLen)
                            size += copyLen
                        }
                        i += c.coerceAtMost(src.size - i)
                    }
                    c in 0x09..0x7F -> {
                        ensureCapacity(1)
                        if (size < out.size) out[size++] = c.toByte()
                    }
                    c in 0x80..0xBF -> {
                        if (i >= src.size) break
                        val next = src[i++].toInt() and 0xFF
                        val combined = (c shl 8) or next
                        val distance = (combined shr 3) and 0x7FF
                        val length = (combined and 0x07) + 3
                        if (distance in 1..size) {
                            val clampedLen = length.coerceAtMost(maxRecordBytes - size)
                            ensureCapacity(clampedLen)
                            val actualLen = clampedLen.coerceAtMost(out.size - size)
                            var pos = size - distance
                            for (k in 0 until actualLen) {
                                out[size++] = out[pos++]
                            }
                        }
                    }
                    else -> {
                        ensureCapacity(2)
                        if (size < out.size) out[size++] = ' '.code.toByte()
                        if (size < out.size) out[size++] = (c xor 0x80).toByte()
                    }
                }
            }
            return out.copyOf(size)
        }

        fun stripWebBoilerplate(html: String): String {
            var out = html
            for ((openTag, closeTag) in listOf(
                "<script" to "</script>",
                "<style" to "</style>",
                "<noscript" to "</noscript>",
                "<svg" to "</svg>",
                "<nav" to "</nav>",
                "<footer" to "</footer>",
                "<aside" to "</aside>",
                "<header" to "</header>",
                "<form" to "</form>",
                "<select" to "</select>",
                "<button" to "</button>",
                "<!--" to "-->"
            )) {
                out = stripBlockLinear(out, openTag, closeTag, replacement = " ")
            }

            val junkClassOrIdRegex = Regex(
                "<(div|section|ul|ol)\\b[^>]*(?:(?:id|class)=[\"'][^\"']*(?:sidebar|navbar|nav-links|breadcrumb|share|sharing|social|comment|comments|disqus|kudos|feedback|cookie|consent|gdpr|popup|modal|advert|adsense|ad-slot|ad-container|sponsor|related-posts|related|recommend|trending|read-more|leia-mais|veja-tambem|mais-lidas|subscribe|newsletter|paywall|author-bio|bio-box|tags-list|topics|taboola|outbrain|pagination|pager|chapter-nav|chapter_nav|actions|landmark|promo|banner|toolbar|copyright)[^\"']*[\"']|role=[\"'](?:navigation|banner|complementary|contentinfo)[\"'])[^>]*>",
                RegexOption.IGNORE_CASE
            )
            var guard = 0
            while (guard < 45) {
                guard++
                val m = junkClassOrIdRegex.find(out) ?: break
                val tag = m.groupValues[1].lowercase()
                val endIdx = findBalancedElementEndIndex(out, m.range.first, tag) ?: (m.range.last + 1)
                out = out.removeRange(m.range.first, endIdx.coerceAtMost(out.length))
            }
            return out
        }

        fun stripTrailingArticleNoise(text: String): String {
            val noiseLineRegex = Regex(
                "^(?:leia\\s+mais|veja\\s+tamb[ée]m|saiba\\s+mais|mais\\s+lidas|compartilhe|siga-?nos|assine\\s+(?:nossa|a)\\s+newsletter|publicidade|continua\\s+depois\\s+da\\s+publicidade|todos\\s+os\\s+direitos\\s+reservados|curta\\s+e\\s+compartilhe|ver\\s+coment[áa]rios|deixe\\s+(?:um|seu)\\s+coment[áa]rio).*$",
                RegexOption.IGNORE_CASE
            )
            val cleanedParas = text.split(Regex("\\n\\s*\\n"))
                .map { it.trim() }
                .filter { para ->
                    para.isNotEmpty() && !noiseLineRegex.matches(para)
                }
            return cleanedParas.joinToString("\n\n").trim()
        }

        fun extractSiteNameFromHtml(html: String, url: String): String {
            val ogSite = Regex(
                "<meta[^>]*property=[\"']og:site_name[\"'][^>]*content=[\"']([^\"']+)[\"']",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    "<meta[^>]*content=[\"']([^\"']+)[\"'][^>]*property=[\"']og:site_name[\"']",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    "<meta[^>]*name=[\"']application-name[\"'][^>]*content=[\"']([^\"']+)[\"']",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)
            if (!ogSite.isNullOrBlank()) return decodeHtmlEntitiesStatic(ogSite).trim()

            val host = url.substringAfter("://", url)
                .substringBefore("/")
                .lowercase()
                .removePrefix("www.")
                .removePrefix("m.")
            return when {
                host.contains("archiveofourown.org") -> "Archive of Our Own"
                host.contains("fanfiction.net") -> "FanFiction.Net"
                host.contains("fanfiction.com.br") -> "Nyah! Fanfiction"
                host.contains("spiritfanfic") -> "Spirit Fanfics"
                host.contains("wattpad.com") -> "Wattpad"
                host.contains("royalroad.com") -> "Royal Road"
                host.contains("scribblehub.com") -> "Scribble Hub"
                host.contains("wikipedia.org") -> "Wikipédia"
                host.contains("medium.com") -> "Medium"
                else -> host.substringBefore('.').replaceFirstChar { it.uppercase() }.ifBlank { host }
            }
        }

        fun buildWebAttributionHeader(siteName: String, author: String): String {
            val cleanSite = siteName.trim()
            val cleanAuthor = author.trim()
            if (cleanSite.isBlank() && cleanAuthor.isBlank()) return ""
            return buildString {
                if (cleanSite.isNotBlank()) append("Publicado por ").append(cleanSite)
                if (cleanAuthor.isNotBlank() && !cleanAuthor.equals(cleanSite, ignoreCase = true)) {
                    if (isNotEmpty()) append('\n')
                    append("Por ").append(cleanAuthor)
                }
            }
        }

        private fun findBalancedElementEndIndex(html: String, openTagStartIndex: Int, tagName: String): Int? {
            val tag = tagName.lowercase()
            val openEnd = html.indexOf('>', openTagStartIndex).takeIf { it >= 0 } ?: return null
            if (openEnd > openTagStartIndex && html[openEnd - 1] == '/') return openEnd + 1

            var depth = 1
            var cursor = openEnd + 1
            val tokenRegex = Regex("<(/?)$tag(?:\\s|>|/)", RegexOption.IGNORE_CASE)
            while (cursor < html.length) {
                val m = tokenRegex.find(html, cursor) ?: return null
                val isClose = m.groupValues[1] == "/"
                if (isClose) {
                    depth--
                    val tagCloseEnd = html.indexOf('>', m.range.first).takeIf { it >= 0 } ?: return m.range.last + 1
                    if (depth <= 0) return tagCloseEnd + 1
                    cursor = tagCloseEnd + 1
                } else {
                    val gt = html.indexOf('>', m.range.first).takeIf { it >= 0 } ?: return null
                    val selfClosing = gt > m.range.first && html[gt - 1] == '/'
                    if (!selfClosing) depth++
                    cursor = gt + 1
                }
            }
            return null
        }

        fun extractBalancedElementInnerHtml(html: String, openTagStartIndex: Int, tagName: String): String? {
            val openEnd = html.indexOf('>', openTagStartIndex).takeIf { it >= 0 } ?: return null
            val closeOuterEnd = findBalancedElementEndIndex(html, openTagStartIndex, tagName) ?: return null
            val closeStart = html.lastIndexOf("</", closeOuterEnd - 1, ignoreCase = true)
            if (closeStart <= openEnd) return null
            return html.substring(openEnd + 1, closeStart)
        }

        fun extractMainArticleHtmlSlice(html: String): String {
            val preCleaned = stripWebBoilerplate(html)

            val containerOpenRegexes = listOf(
                Regex("<div[^>]*id=[\"']?(?:storytext|storytextp|chapter-content|texto-capitulo|fic-content|chp_raw)[\"']?[^>]*>", RegexOption.IGNORE_CASE),
                Regex("<div[^>]*class=[\"'][^\"']*(?:userstuff|chapter-inner|texto-hist|texto-capitulo|chp_raw|entry-content|post-content|article-content|article-body|story-content|reading-content|mw-parser-output)[^\"']*[\"'][^>]*>", RegexOption.IGNORE_CASE),
                Regex("<article[^>]*>", RegexOption.IGNORE_CASE),
                Regex("<main[^>]*>", RegexOption.IGNORE_CASE)
            )
            for (openRegex in containerOpenRegexes) {
                val matches = openRegex.findAll(preCleaned).toList()
                val best = matches.mapNotNull { m ->
                    val tag = m.value.substring(1).takeWhile { it.isLetterOrDigit() }.lowercase()
                    val inner = extractBalancedElementInnerHtml(preCleaned, m.range.first, tag) ?: return@mapNotNull null
                    val plainLen = inner.replace(Regex("<[^>]+>"), "").trim().length
                    if (plainLen >= 180) inner to plainLen else null
                }.maxByOrNull { it.second }
                if (best != null) {
                    return best.first
                }
            }

            val divMatches = Regex("<(div|section)\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(preCleaned).take(60).toList()
            var bestScore = 0
            var bestSlice: String? = null
            for (m in divMatches) {
                val tag = m.groupValues[1].lowercase()
                val inner = extractBalancedElementInnerHtml(preCleaned, m.range.first, tag) ?: continue
                if (inner.length !in 200..450_000) continue
                val pTextLen = Regex("<p[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE)
                    .findAll(inner)
                    .sumOf { it.groupValues[1].replace(Regex("<[^>]+>"), "").trim().length }
                val linkCount = Regex("<a\\b", RegexOption.IGNORE_CASE).findAll(inner).count()
                val score = pTextLen - (linkCount * 45)
                if (score > bestScore && pTextLen >= 220) {
                    bestScore = score
                    bestSlice = inner
                }
            }
            return bestSlice ?: preCleaned
        }

        fun extractRawHtmlTitle(html: String): String {
            val h1Title = Regex("<h1[^>]*class=[\"'][^\"']*(?:title|heading|entry-title|work)[^\"']*[\"'][^>]*>([\\s\\S]*?)</h1>", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), " ")
                ?.let { decodeHtmlEntitiesStatic(it).replace(Regex("\\s+"), " ").trim() }
            if (!h1Title.isNullOrBlank()) return h1Title

            val ogTitle = Regex(
                "<meta[^>]*property=[\"']og:title[\"'][^>]*content=[\"']([^\"']+)[\"']",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    "<meta[^>]*content=[\"']([^\"']+)[\"'][^>]*property=[\"']og:title[\"']",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)
            if (!ogTitle.isNullOrBlank()) return decodeHtmlEntitiesStatic(ogTitle).trim()

            val titleTag = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.getOrNull(1)
            return decodeHtmlEntitiesStatic(titleTag.orEmpty()).replace(Regex("\\s+"), " ").trim()
        }

        fun extractAuthorFromHtml(html: String): String {
            val metaNames = listOf("author", "parsely-author", "byl", "dc.creator", "twitter:creator")
            for (metaName in metaNames) {
                val m = Regex(
                    "<meta[^>]*(?:name|property)=[\"']${Regex.escape(metaName)}[\"'][^>]*content=[\"']([^\"']+)[\"']",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)
                    ?: Regex(
                        "<meta[^>]*content=[\"']([^\"']+)[\"'][^>]*(?:name|property)=[\"']${Regex.escape(metaName)}[\"']",
                        RegexOption.IGNORE_CASE
                    ).find(html)?.groupValues?.getOrNull(1)
                val cleanM = m?.let { decodeHtmlEntitiesStatic(it).trim() }?.takeIf {
                    it.isNotBlank() && !it.startsWith("http", ignoreCase = true)
                }
                if (!cleanM.isNullOrBlank()) return cleanM
            }

            val relAuthor = Regex(
                "<a[^>]*rel=[\"']author[\"'][^>]*>(.*?)</a>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(html)?.groupValues?.getOrNull(1)
            if (!relAuthor.isNullOrBlank()) {
                return decodeHtmlEntitiesStatic(relAuthor.replace(Regex("<[^>]+>"), " "))
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }

            val classAuthor = Regex(
                "<(?:span|a|div|p)[^>]*(?:class=[\"'][^\"']*(?:author-name|byline|entry-author|story-author)[^\"']*[\"']|itemprop=[\"']author[\"'])[^>]*>(.*?)</(?:span|a|div|p)>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(html)?.groupValues?.getOrNull(1)
            if (!classAuthor.isNullOrBlank()) {
                val cleaned = decodeHtmlEntitiesStatic(classAuthor.replace(Regex("<[^>]+>"), " "))
                    .replace(Regex("\\s+"), " ")
                    .removePrefix("Por ")
                    .removePrefix("By ")
                    .trim()
                if (cleaned.length in 2..80) return cleaned
            }

            val bylineAuthor = Regex(
                "<a[^>]*href=[\"'][^\"']*(?:/users/|/perfil/|/u/)[^\"']*[\"'][^>]*>(.*?)</a>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(html)?.groupValues?.getOrNull(1)
            if (!bylineAuthor.isNullOrBlank()) {
                return decodeHtmlEntitiesStatic(bylineAuthor.replace(Regex("<[^>]+>"), " "))
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }

            val jsonLdAuthor = Regex("\"author\"\\s*:\\s*\\[?\\s*\\{[^}]*\"name\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
                ?: Regex("\"author\"\\s*:\\s*\"([^\"]{2,70})\"", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)
            if (!jsonLdAuthor.isNullOrBlank()) return decodeHtmlEntitiesStatic(jsonLdAuthor).trim()

            return ""
        }

        fun cleanWebTitleAndAuthor(rawTitle: String, rawAuthor: String, url: String): Pair<String, String> {
            var title = rawTitle.replace(Regex("\\s+"), " ").trim()
            var author = rawAuthor.replace(Regex("\\s+"), " ").trim()

            val siteSuffixes = listOf(
                " - Archive of Our Own",
                " | Archive of Our Own",
                " [Archive of Our Own]",
                " | FanFiction",
                " - FanFiction.Net",
                " - Spirit Fanfics",
                " - Spirit Fanfictions",
                " - Wattpad",
                " | Royal Road",
                " - Scribble Hub"
            )
            siteSuffixes.forEach { suffix ->
                if (title.endsWith(suffix, ignoreCase = true)) {
                    title = title.dropLast(suffix.length).trim()
                }
            }

            if (url.contains("archiveofourown.org", ignoreCase = true) || title.contains(" - ")) {
                val parts = title.split(" - ").map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size >= 3 && url.contains("archiveofourown.org", ignoreCase = true)) {
                    val storyTitle = parts.first()
                    val secondIsChapter = parts[1].matches(
                        Regex("^(?:Chapter|Cap[ií]tulo)\\s+\\d+.*$", RegexOption.IGNORE_CASE)
                    )
                    val candidateAuthor = if (secondIsChapter) parts[2] else parts[1]
                    title = storyTitle
                    if (author.isBlank() && candidateAuthor.isNotBlank()) author = candidateAuthor
                } else if (parts.size == 2 && url.contains("archiveofourown.org", ignoreCase = true)) {
                    title = parts[0]
                    if (author.isBlank() && !parts[1].startsWith("Chapter ", ignoreCase = true)) {
                        author = parts[1]
                    }
                }
            }

            if (url.contains("fanfiction.net", ignoreCase = true)) {
                title = title
                    .replace(Regex(",\\s*a\\s+.+?\\sfanfic$", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("\\s+Chapter\\s+\\d+(?::[^,]+)?$", RegexOption.IGNORE_CASE), "")
                    .trim()
            }

            if (title.contains(" | ") && title.substringAfterLast(" | ").length < 28) {
                title = title.substringBeforeLast(" | ").trim()
            }
            return title to author
        }

        private fun resolveAbsoluteUrlStatic(baseUrl: String, candidate: String): String? =
            runCatching { URI(baseUrl).resolve(candidate.trim()).toString() }.getOrNull()

        fun extractTocChapterUrlsFromHtml(html: String, baseUrl: String): List<String> {
            val urls = linkedSetOf<String>()
            val seenCanon = mutableSetOf<String>()
            fun addUrl(candidate: String?) {
                val clean = candidate?.substringBefore('#')?.trim()?.takeIf { it.isNotBlank() } ?: return
                if (seenCanon.add(canonicalUrlForDedup(clean))) {
                    urls.add(clean)
                }
            }

            val baseUri = runCatching { URI(baseUrl) }.getOrNull()
            val rrMatch = Regex("window\\.chapters\\s*=\\s*(\\[[\\s\\S]*?\\]);", RegexOption.IGNORE_CASE).find(html)
            if (rrMatch != null) {
                runCatching {
                    val arr = org.json.JSONArray(rrMatch.groupValues[1])
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val u = obj.optString("url")
                        if (u.isNotBlank()) addUrl(resolveAbsoluteUrlStatic(baseUrl, u))
                    }
                }
                if (urls.size >= 2) return urls.toList()
            }

            val selectMatches = Regex(
                "<select[^>]*(?:(?:id|name)\\s*=\\s*[\"']?(?:selected_id|chap_select|chapter[-_]select|chapter|capitulos)[\"']?|class\\s*=\\s*[\"'][^\"']*(?:chapter|selected_id|chap)[^\"']*[\"'])[^>]*>([\\s\\S]*?)</select>",
                RegexOption.IGNORE_CASE
            ).findAll(html).toList()
            for (selectMatch in selectMatches) {
                val selectHtml = selectMatch.groupValues[1]
                val rawValues = Regex("<option[^>]*value\\s*=\\s*[\"']?([^\"'\\s>]+)[\"']?", RegexOption.IGNORE_CASE)
                    .findAll(selectHtml).map { it.groupValues[1].trim() }.toList()
                for (valStr in rawValues) {
                    if (valStr.startsWith("http") || valStr.startsWith("/")) {
                        addUrl(resolveAbsoluteUrlStatic(baseUrl, valStr))
                    } else if (valStr.all { it.isDigit() } && valStr.isNotEmpty() && baseUri != null) {
                        val path = baseUri.path.orEmpty()
                        if (baseUrl.contains("archiveofourown.org", true) && path.contains("/works/")) {
                            val workId = Regex("/works/(\\d+)").find(path)?.groupValues?.getOrNull(1)
                            if (workId != null) {
                                addUrl("https://archiveofourown.org/works/$workId/chapters/$valStr?view_adult=true")
                            }
                        } else if ((baseUrl.contains("fanfiction.net", true) || baseUrl.contains("fictionpress.com", true)) && path.contains("/s/")) {
                            val storyId = Regex("/s/(\\d+)").find(path)?.groupValues?.getOrNull(1)
                            val host = baseUri.host ?: "www.fanfiction.net"
                            if (storyId != null) {
                                addUrl("https://$host/s/$storyId/$valStr")
                            }
                        }
                    }
                }
                if (urls.size >= 2) return urls.toList()
            }

            val tocBlockRegex = Regex(
                "<(ul|ol|div|table)[^>]*(?:id|class)=[\"'][^\"']*(?:chapter-list|chapter index|chapters|toc|capitulos|listagem-capitulos|indice|part-list|story-parts|table-of-contents)[^\"']*[\"'][^>]*>",
                RegexOption.IGNORE_CASE
            )
            tocBlockRegex.findAll(html).forEach { m ->
                val tag = m.groupValues[1].lowercase()
                val inner = extractBalancedElementInnerHtml(html, m.range.first, tag) ?: return@forEach
                Regex("<a[^>]*href=[\"']([^\"'#]+)[\"']", RegexOption.IGNORE_CASE).findAll(inner).forEach { a ->
                    addUrl(resolveAbsoluteUrlStatic(baseUrl, decodeHtmlEntitiesStatic(a.groupValues[1])))
                }
            }
            if (urls.size >= 2) return urls.toList()

            val patternRegex = Regex(
                "<a[^>]*href=[\"']([^\"'#]*(?:/works/\\d+/chapters/\\d+|/historia/[^\"']+/capitulo[^\"']*|/fiction/\\d+/[^\"']+/chapter/\\d+|/read/\\d+/[^\"']*chapter[^\"']*|/chapter-\\d+[^\"']*))[\"']",
                RegexOption.IGNORE_CASE
            )
            patternRegex.findAll(html).forEach { a ->
                addUrl(resolveAbsoluteUrlStatic(baseUrl, decodeHtmlEntitiesStatic(a.groupValues[1])))
            }
            return urls.toList()
        }

        fun extractNextChapterUrlFromHtml(html: String, baseUrl: String): String? {
            val relNext = Regex(
                "<a[^>]*rel=[\"']next[\"'][^>]*href=[\"']([^\"']+)[\"']",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    "<a[^>]*href=[\"']([^\"']+)[\"'][^>]*rel=[\"']next[\"']",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)
            if (!relNext.isNullOrBlank()) {
                return resolveAbsoluteUrlStatic(baseUrl, decodeHtmlEntitiesStatic(relNext))?.substringBefore('#')
            }

            val textNext = Regex(
                "<a[^>]*href=[\"']([^\"'#]+)[\"'][^>]*>\\s*(?:Próximo Capítulo|Pr[oó]ximo|Capítulo Seguinte|Next Chapter|Next|Seguinte)\\s*(?:→|»|>)?\\s*</a>",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
            if (!textNext.isNullOrBlank()) {
                return resolveAbsoluteUrlStatic(baseUrl, decodeHtmlEntitiesStatic(textNext))?.substringBefore('#')
            }
            return null
        }

        private val DANGLING_HEADING_CONNECTORS = setOf(
            "de", "da", "do", "dos", "das", "em", "no", "na", "nos", "nas",
            "pelo", "pela", "pelos", "pelas", "neste", "nesta", "nesse", "nessa",
            "deste", "desta", "desse", "dessa", "este", "esta", "esse", "essa",
            "seu", "sua", "seus", "suas", "nosso", "nossa", "meu", "minha",
            "e", "ou", "o", "a", "os", "as", "à", "às", "ao", "aos",
            "para", "com", "por", "que", "um", "uma", "é", "são", "como", "entre", "sobre",
            "the", "and", "of", "in", "to", "for", "with", "that", "is", "are", "as", "on", "at", "by"
        )

        private val INLINE_HYPHEN_BREAK_REGEX = Regex(
            """(\p{L}{2,})-[ \t]+(?!(?:e|ou|a|o|à|às|ao|aos|os|as|em|de|do|da|dos|das|que|para|com|por|no|na|nos|nas|se|me|te|lhe|lhes|nos|vos|lo|la|los|las|um|uma|cujo|cuja)\b)(\p{Ll}{2,})"""
        )
        private val GLOW_BRACKET_MARKER_REGEX = Regex("\\[\\[?GLOW_[^\\]]*\\]\\]?", RegexOption.IGNORE_CASE)
        private val GLOW_TAG_MARKER_REGEX = Regex("(?i)\\[/?glow(?:[=_:\\s][^\\]]*)?\\]")
        private val MULTI_HSPACE_REGEX = Regex("[ \\t]+")
        private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")
        private val PDF_PAGE_NUMBER_LINE_REGEX = Regex("^(?:p[áa]g(?:ina)?\\.?\\s*)?\\d{1,4}$", RegexOption.IGNORE_CASE)
        private val GENERIC_PAGE_TITLE_REGEX = Regex("^Página\\s+\\d+$", RegexOption.IGNORE_CASE)
        private val CONTINUATION_PAGE_TITLE_REGEX = Regex("^.+\\s+•\\s+Pág\\.\\s+\\d+$")
        private val CROSS_PAGE_TAIL_HYPHEN_REGEX = Regex("""(?s)^(.*?\s)(\p{L}{2,})-$""")
        private val CROSS_PAGE_HEAD_CONT_REGEX = Regex("""(?s)^(\p{Ll}{2,})([,.;:!?)]?)(.*)$""")

        internal fun repairInlineBrokenHyphenation(text: String): String {
            if (text.isEmpty()) return ""
            val cleanSoft = text.replace("\u00AD", "")
            if (!cleanSoft.contains('-')) return cleanSoft
            return INLINE_HYPHEN_BREAK_REGEX.replace(cleanSoft) { m -> "${m.groupValues[1]}${m.groupValues[2]}" }
        }

        private fun baseTitleBeforeContinuation(title: String): String {
            val t = title.trim()
            val idx = t.indexOf(" • Pág.")
            return if (idx > 0) t.substring(0, idx).trim() else t
        }

        internal fun isLikelyBookRunningHeader(
            candidate: String,
            bookTitleHint: String = "",
            repeatingNoise: Set<String> = emptySet()
        ): Boolean {
            val trimmed = candidate.trim()
            if (trimmed.isEmpty()) return false
            val base = baseTitleBeforeContinuation(trimmed)
            val sig = base.replace(Regex("""\s+"""), " ").replace(Regex("""\d+"""), "#")
            val looseBase = base.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

            if (base in repeatingNoise || sig in repeatingNoise) return true
            if (looseBase.length >= 4 && repeatingNoise.any {
                    it.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim() == looseBase
                }
            ) {
                return true
            }

            // Broken trailing hyphen on an ALL-CAPS running header (e.g. "TERAPIA COGNITIVO-")
            val letters = base.filter { it.isLetter() }
            if (base.endsWith("-") && letters.length >= 4 && letters.all { it.isUpperCase() }) {
                return true
            }

            // Duplicated running-header echo glued together (e.g. "TERAPIA COGNITIVO-TERAPIA COGNITIVO-")
            if (base.length >= 16) {
                val compact = base.uppercase().replace(Regex("""\s+"""), " ").trim()
                val probe = compact.take(10)
                val secondHit = compact.indexOf(probe, startIndex = 6)
                if (secondHit in 8 until compact.length - 6) {
                    return true
                }
            }

            val cleanBook = bookTitleHint.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
            if (cleanBook.length >= 6 && looseBase.length >= 6) {
                val structuralStart = Regex(
                    "^(?:cap[ií]tulo|chapter|cap\\.?|parte|part|introdu[çc][ãa]o|apresenta[çc][ãa]o|sum[áa]rio|conte[úu]do|pref[áa]cio|conclus[ãa]o|pr[oó]logo|ep[ií]logo|ap[êe]ndice|anexo)\\b",
                    RegexOption.IGNORE_CASE
                ).containsMatchIn(base)
                if (!structuralStart) {
                    if (looseBase == cleanBook || (cleanBook.contains(looseBase) && looseBase.length >= 10 && letters.all { it.isUpperCase() })) {
                        return true
                    }
                    val bookTokens = cleanBook.split(' ').filter { it.length >= 4 }.toSet()
                    val candTokens = looseBase.split(' ').filter { it.length >= 4 }
                    if (bookTokens.isNotEmpty() && candTokens.size >= 2) {
                        val overlap = candTokens.count { it in bookTokens }
                        if (overlap == candTokens.size || (overlap >= 2 && overlap.toFloat() / candTokens.size.toFloat() >= 0.7f && letters.all { it.isUpperCase() })) {
                            return true
                        }
                    }
                }
            }
            return false
        }

        internal fun propagatePdfContinuationTitlesAndCrossPageHyphens(
            chapters: List<ChapterEntity>,
            bookTitleHint: String = "",
            repeatingNoise: Set<String> = emptySet()
        ): List<ChapterEntity> {
            if (chapters.isEmpty()) return chapters
            val out = chapters.toMutableList()

            // Repair cross-page hyphenated word endings (e.g. "...as de-" + "mandas..." -> "...as" + "demandas...")
            for (i in 0 until out.lastIndex) {
                val cur = out[i]
                val next = out[i + 1]
                val curTrimEnd = cur.contentText.trimEnd()
                val nextTrimStart = next.contentText.trimStart()
                if (curTrimEnd.endsWith("-")) {
                    val tailMatch = CROSS_PAGE_TAIL_HYPHEN_REGEX.matchEntire(curTrimEnd)
                    val headMatch = CROSS_PAGE_HEAD_CONT_REGEX.matchEntire(nextTrimStart)
                    if (tailMatch != null && headMatch != null) {
                        val newCurText = tailMatch.groupValues[1].trimEnd()
                        val joinedWord = tailMatch.groupValues[2] + headMatch.groupValues[1] + headMatch.groupValues[2]
                        val newNextText = joinedWord + headMatch.groupValues[3]
                        if (newCurText.isNotEmpty() && newNextText.isNotEmpty()) {
                            val newCurBoxesJson = cur.pdfWordBoxesJson?.let { rawJson ->
                                val parsed = com.example.data.local.parsePdfWordBoxesJson(rawJson)
                                val preserveCalibrated = parsed.isNotEmpty() && parsed.all { it.calibrated && !it.needsOcrUpgrade }
                                encodePdfWordBoxesJson(OcrPdfEngine.alignOcrBoxesToChapterText(parsed, newCurText, markCalibrated = preserveCalibrated))
                            }
                            val newNextBoxesJson = next.pdfWordBoxesJson?.let { rawJson ->
                                val parsed = com.example.data.local.parsePdfWordBoxesJson(rawJson)
                                val preserveCalibrated = parsed.isNotEmpty() && parsed.all { it.calibrated && !it.needsOcrUpgrade }
                                encodePdfWordBoxesJson(OcrPdfEngine.alignOcrBoxesToChapterText(parsed, newNextText, markCalibrated = preserveCalibrated))
                            }
                            out[i] = cur.copy(contentText = newCurText, pdfWordBoxesJson = newCurBoxesJson ?: cur.pdfWordBoxesJson)
                            out[i + 1] = next.copy(contentText = newNextText, pdfWordBoxesJson = newNextBoxesJson ?: next.pdfWordBoxesJson)
                        }
                    }
                }
            }

            // Promote any genuine level-1 chapter heading on placeholder/continuation pages, then propagate cleanly
            var activeChapterTitle: String? = null
            for (i in out.indices) {
                val ch = out[i]
                val t = ch.title.trim()
                val isGeneric = GENERIC_PAGE_TITLE_REGEX.matches(t)
                val isAlreadyContinuation = CONTINUATION_PAGE_TITLE_REGEX.matches(t)
                val isHeaderNoise = isLikelyBookRunningHeader(t, bookTitleHint, repeatingNoise)
                val promotedHeading = if (isGeneric || isAlreadyContinuation || isHeaderNoise) {
                    parseChapterHeadingsJson(ch.headingsJson)
                        .firstOrNull {
                            it.level == 1 && it.charOffset < 750 &&
                                !isLikelyBookRunningHeader(it.title, bookTitleHint, repeatingNoise)
                        }?.title?.take(120)
                } else null

                if (promotedHeading != null) {
                    out[i] = ch.copy(title = promotedHeading)
                    activeChapterTitle = promotedHeading
                } else if (!isGeneric && !isAlreadyContinuation && !isHeaderNoise && t.isNotBlank()) {
                    activeChapterTitle = t
                } else if ((isGeneric || isHeaderNoise || isAlreadyContinuation) && activeChapterTitle != null) {
                    val pageNum = (if (ch.pdfPageIndex >= 0) ch.pdfPageIndex else ch.chapterIndex) + 1
                    val baseTitle = activeChapterTitle!!.take(86)
                    val targetTitle = "$baseTitle • Pág. $pageNum"
                    if (ch.title != targetTitle) {
                        out[i] = ch.copy(title = targetTitle)
                    }
                } else if (isHeaderNoise) {
                    val pageNum = (if (ch.pdfPageIndex >= 0) ch.pdfPageIndex else ch.chapterIndex) + 1
                    out[i] = ch.copy(title = "Página $pageNum")
                }
            }
            return out
        }

        internal fun looksLikeStandaloneHeading(line: String, nextLine: String? = null): Boolean {
            val trimmed = line.trim()
            if (trimmed.length !in 3..95) return false
            if (trimmed.startsWith("[") || trimmed.startsWith("—") || trimmed.startsWith("–") ||
                trimmed.startsWith("- ") || trimmed.startsWith("•") ||
                trimmed.startsWith("\"") || trimmed.startsWith("«")
            ) return false
            if (trimmed.startsWith("#")) return true
            val lastCh = trimmed.lastOrNull() ?: return false
            if (lastCh == ',' || lastCh == ';') return false

            if (Regex(
                    "^(?:cap[ií]tulo|chapter|cap\\.?|parte|part|livro|book|se[çc][ãa]o|section|subcap[ií]tulo|pr[oó]logo|ep[ií]logo|introdu[çc][ãa]o|conclus[ãa]o|pref[áa]cio|sum[áa]rio|conte[úu]do|apresenta[çc][ãa]o|agradecimentos|bibliografia|refer[êe]ncias|ap[êe]ndice|anexo)\\b",
                    RegexOption.IGNORE_CASE
                ).containsMatchIn(trimmed) && (trimmed.length <= 72 || !trimmed.endsWith("."))
            ) {
                return true
            }

            val letters = trimmed.filter { it.isLetter() }
            if (letters.length >= 4 && letters.all { it.isUpperCase() } && lastCh !in setOf('.', '!', '?', '…')) {
                return true
            }

            if (lastCh in setOf('.', '!', '?', '…', '-', '–', '—', ':')) return false
            val firstWordChar = trimmed.firstOrNull { it.isLetterOrDigit() } ?: return false
            if (firstWordChar.isLowerCase()) return false
            val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.size !in 1..8 || trimmed.length > 68) return false

            val lastToken = words.last().trim { !it.isLetterOrDigit() }.lowercase()
            if (lastToken in DANGLING_HEADING_CONNECTORS) return false

            if (nextLine != null) {
                val nextFirst = nextLine.trimStart().firstOrNull { it.isLetterOrDigit() } ?: return false
                if (nextFirst.isLowerCase()) return false
            }
            return true
        }

        private fun splitGluedInlineHeadingPrefix(paragraph: String): String {
            if (paragraph.length < 18 || paragraph.startsWith("[")) return paragraph
            var working = paragraph
            var hadCapsSplit = false
            val inlineCapsPrefix = Regex(
                """^([A-ZÁÉÍÓÚÂÊÔÃÕÇ]{2,}(?:\s+(?:[A-ZÁÉÍÓÚÂÊÔÃÕÇ]{2,}|DE|DA|DO|DOS|DAS|E|A|O|EM|NO|NA|À|AO|POR|COM|PARA)){1,6})\s+(?=[A-ZÁÉÍÓÚÂÊÔÃÕÇ]\p{Ll}{2,})"""
            ).find(working)
            if (inlineCapsPrefix != null) {
                val head = inlineCapsPrefix.groupValues[1].trim()
                val lettersOnly = head.count { it.isLetter() }
                val rest = working.substring(inlineCapsPrefix.range.last + 1).trimStart()
                if (lettersOnly >= 10 && rest.length >= 12) {
                    working = "$head\n\n$rest"
                    hadCapsSplit = true
                }
            }

            val targetChunk = if (hadCapsSplit) working.substringAfter("\n\n") else working
            val gluedTitlePrefix = Regex(
                """^([A-ZÁÉÍÓÚÂÊÔÃÕÇ][^\n.!?;:]{3,60}?)\s+((?:Foram|Foi|São|É|Há|Existem|Segundo|Embora|Portanto|Entretanto|Contudo|Todavia|Neste|Nesta|Nesses|Nesse|Nessa|Este|Esta|Esse|Essa|Quando|Enquanto)\s+\p{Ll}{2,}.{10,})$"""
            ).find(targetChunk)
            if (gluedTitlePrefix != null) {
                val candidateHeading = gluedTitlePrefix.groupValues[1].trim()
                val body = gluedTitlePrefix.groupValues[2].trim()
                if (looksLikeStandaloneHeading(candidateHeading, body)) {
                    val words = candidateHeading.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    val lastWord = words.lastOrNull().orEmpty()
                    if (words.size in 2..7 && lastWord.firstOrNull()?.isLowerCase() == true) {
                        val replacement = "$candidateHeading\n\n$body"
                        working = if (hadCapsSplit) {
                            "${working.substringBefore("\n\n")}\n\n$replacement"
                        } else {
                            replacement
                        }
                    }
                }
            }
            return working
        }

        private fun shouldMergeBrokenParagraphs(prev: String, next: String): Boolean {
            if (prev.isBlank() || next.isBlank()) return false
            if (prev.startsWith("[") || next.startsWith("[") || next.startsWith("#")) return false
            if (prev.length > 500 || prev.isEmpty()) return false
            val trimmedNext = next.trimStart()
            if (trimmedNext.startsWith("—") || trimmedNext.startsWith("–") ||
                trimmedNext.startsWith("- ") || trimmedNext.startsWith("•") ||
                trimmedNext.startsWith("\"") || trimmedNext.startsWith("«")
            ) return false
            if (Regex("^(?:cap[ií]tulo|chapter|parte|se[çc][ãa]o|livro|\\d+\\.)\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmedNext)) {
                return false
            }
            if (looksLikeStandaloneHeading(prev, next) || looksLikeStandaloneHeading(next, null)) {
                return false
            }

            val lastChar = prev.trimEnd().lastOrNull() ?: return false
            if (lastChar == '-') return true
            val endsCleanSentence = lastChar in setOf('.', '!', '?', ':', ';', '»', '"', '\'', ')', ']', '—', '…')
            if (endsCleanSentence) return false

            val firstNext = trimmedNext.firstOrNull { it.isLetterOrDigit() } ?: return false
            if (firstNext.isLowerCase() || lastChar == ',') return true
            val lastToken = prev.trimEnd().split(Regex("\\s+")).lastOrNull()?.trim { !it.isLetterOrDigit() }?.lowercase().orEmpty()
            return lastToken in DANGLING_HEADING_CONNECTORS || prev.trimEnd().length in 52..72
        }

        private fun mergeTwoLinesSmartly(prev: String, next: String): String {
            val left = prev.trimEnd()
            val right = next.trimStart()
            return if (left.endsWith("-") && left.length >= 2 && left[left.length - 2].isLetter() &&
                right.firstOrNull()?.isLowerCase() == true
            ) {
                left.dropLast(1) + right
            } else {
                "$left $right"
            }
        }

        fun normalizeAndOrganizeBookText(rawText: String, isPdfOrOcr: Boolean = false): String {
            val preCleaned = repairInlineBrokenHyphenation(
                rawText
                    .replace('\u00A0', ' ')
                    .replace("\u00AD", "")
                    .replace("\r\n", "\n")
                    .replace('\r', '\n')
                    .trim()
            )
            if (preCleaned.isEmpty()) return ""

            val rawLines = preCleaned.lines()
            val cleanedParagraphs = mutableListOf<String>()
            val currentBlock = mutableListOf<String>()

            fun flushCurrentBlock() {
                if (currentBlock.isEmpty()) return
                val merged = StringBuilder()
                for (line in currentBlock) {
                    val trimmed = repairInlineBrokenHyphenation(MULTI_HSPACE_REGEX.replace(line, " ").trim())
                    if (trimmed.isEmpty()) continue
                    if (merged.isEmpty()) {
                        merged.append(trimmed)
                    } else if (merged.endsWith("-") &&
                        merged.length >= 2 &&
                        merged[merged.length - 2].isLetter() &&
                        trimmed.firstOrNull()?.isLowerCase() == true
                    ) {
                        merged.deleteCharAt(merged.length - 1)
                        merged.append(trimmed)
                    } else if (trimmed.startsWith("[Figura ") || trimmed.startsWith("[Tabela ") ||
                        trimmed.startsWith("—") || trimmed.startsWith("–") || trimmed.startsWith("- ")
                    ) {
                        merged.append('\n').append(trimmed)
                    } else {
                        val prevText = merged.toString()
                        val prevLines = prevText.lines()
                        val prevTail = prevLines.lastOrNull().orEmpty()
                        if (looksLikeStandaloneHeading(prevTail, trimmed) || looksLikeStandaloneHeading(trimmed, null)) {
                            cleanedParagraphs.add(prevText.trim())
                            merged.clear()
                            merged.append(trimmed)
                        } else {
                            merged.append(' ').append(trimmed)
                        }
                    }
                }
                if (merged.isNotEmpty()) {
                    cleanedParagraphs.add(merged.toString().trim())
                }
                currentBlock.clear()
            }

            for (rawLine in rawLines) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) {
                    flushCurrentBlock()
                    continue
                }
                if (isPdfOrOcr && PDF_PAGE_NUMBER_LINE_REGEX.matches(trimmed)) {
                    continue
                }
                if (trimmed.startsWith("[Figura ") || trimmed.startsWith("[Tabela ")) {
                    flushCurrentBlock()
                    cleanedParagraphs.add(trimmed)
                    continue
                }
                currentBlock.add(rawLine)
            }
            flushCurrentBlock()

            val expandedParagraphs = ArrayList<String>(cleanedParagraphs.size + 4)
            for (p in cleanedParagraphs) {
                val split = splitGluedInlineHeadingPrefix(p)
                if (split.contains("\n\n")) {
                    split.split("\n\n").filter { it.isNotBlank() }.forEach { expandedParagraphs.add(it.trim()) }
                } else {
                    expandedParagraphs.add(p)
                }
            }

            val repaired = mutableListOf<String>()
            for (p in expandedParagraphs) {
                val prev = repaired.lastOrNull()
                if (prev != null && shouldMergeBrokenParagraphs(prev, p)) {
                    if (isPdfOrOcr || p.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() == true || prev.trimEnd().endsWith("-")) {
                        repaired[repaired.lastIndex] = mergeTwoLinesSmartly(prev, p)
                        continue
                    }
                }
                repaired.add(p)
            }

            val joined = repairInlineBrokenHyphenation(
                MULTI_NEWLINE_REGEX.replace(
                    GLOW_TAG_MARKER_REGEX.replace(
                        GLOW_BRACKET_MARKER_REGEX.replace(repaired.joinToString("\n\n"), ""),
                        ""
                    ),
                    "\n\n"
                ).trim()
            )
            return if (isPdfOrOcr) {
                com.example.ui.screens.repairSpacedUppercaseDropCaps(joined)
            } else {
                joined
            }
        }

        private fun normalizeSpacedTitleLine(raw: String): String {
            val cleaned = com.example.ui.screens.cleanChapterDisplayTitle(raw)
            val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.size < 4) return cleaned
            val out = mutableListOf<String>()
            var idx = 0
            while (idx < tokens.size) {
                var end = idx
                while (end < tokens.size && tokens[end].length == 1 && tokens[end][0].isLetter() && tokens[end][0].isUpperCase()) {
                    end++
                }
                val runLen = end - idx
                if (runLen >= 3) {
                    out.add(tokens.subList(idx, end).joinToString(""))
                    idx = end
                } else {
                    out.add(tokens[idx])
                    idx++
                }
            }
            return out.joinToString(" ").trim()
        }

        fun enrichPdfChaptersWithPrintedToc(
            chapters: List<ChapterEntity>,
            bookTitleHint: String = "",
            repeatingNoise: Set<String> = emptySet()
        ): List<ChapterEntity> {
            if (chapters.size < 6) return chapters
            val genericPageRegex = Regex("^Página\\s+\\d+$", RegexOption.IGNORE_CASE)
            fun isReplaceableTitle(title: String): Boolean {
                val t = title.trim()
                return genericPageRegex.matches(t) ||
                    CONTINUATION_PAGE_TITLE_REGEX.matches(t) ||
                    isLikelyBookRunningHeader(t, bookTitleHint, repeatingNoise)
            }
            val genuineTitledCount = chapters.count { !isReplaceableTitle(it.title) }
            if (genuineTitledCount >= maxOf(6, chapters.size / 5)) return chapters

            val tocKeywords = Regex("(sum[áa]rio|conte[úu]do|[íi]ndice|table of contents|contents)", RegexOption.IGNORE_CASE)
            val tocEntryRegex = Regex("^(.{3,95}?)\\s*(?:\\.{2,}|_{2,}|\\s{2,})\\s*(\\d{1,4})\\s*$")
            val compactTocRegex = Regex("^((?:cap[ií]tulo|chapter|cap\\.?|parte|part|se[çc][ãa]o|ap[êe]ndice|\\d+\\.?).{2,85}?)\\s+(\\d{1,4})\\s*$", RegexOption.IGNORE_CASE)
            val insideTocSingleSpaceRegex = Regex("^([\\p{L}\\d][\\p{L}\\p{N}\\s,:;()\\-–—'\"/&]{2,86}?)\\s+(\\d{1,4})\\s*$")

            val parsedEntries = mutableListOf<Pair<String, Int>>()
            val tocPageIndices = HashSet<Int>()
            var insideToc = false
            val scanLimit = minOf(chapters.size, 28)
            for (i in 0 until scanLimit) {
                val txt = chapters[i].contentText
                if (txt.isBlank()) continue
                val firstLines = txt.lineSequence().take(6).joinToString(" ") { normalizeSpacedTitleLine(it) }
                val pageLooksLikeTocHeader = tocKeywords.containsMatchIn(firstLines)
                if (pageLooksLikeTocHeader) {
                    insideToc = true
                    tocPageIndices.add(i)
                }
                if (!insideToc && i > 12) continue

                var matchesOnPage = 0
                for (rawLine in txt.lineSequence()) {
                    val line = normalizeSpacedTitleLine(rawLine)
                    if (line.length < 5 || line.length > 115) continue
                    val m = tocEntryRegex.matchEntire(line)
                        ?: compactTocRegex.matchEntire(line)
                        ?: if (insideToc && !line.endsWith(".") && line.count { it == ' ' } <= 11) {
                            insideTocSingleSpaceRegex.matchEntire(line)
                        } else null
                    if (m != null) {
                        val entryTitle = m.groupValues[1].trim().trimEnd('.', '·', '-', '–', ' ')
                        val printedPage = m.groupValues[2].toIntOrNull() ?: continue
                        if (entryTitle.length >= 3 && printedPage in 1..chapters.size + 40 &&
                            !genericPageRegex.matches(entryTitle) &&
                            !isLikelyBookRunningHeader(entryTitle, bookTitleHint, repeatingNoise) &&
                            !entryTitle.endsWith(".")
                        ) {
                            parsedEntries.add(entryTitle to printedPage)
                            matchesOnPage++
                        }
                    }
                }
                if (matchesOnPage >= 1) {
                    tocPageIndices.add(i)
                }
                if (insideToc && !pageLooksLikeTocHeader && matchesOnPage == 0 && parsedEntries.size >= 3) {
                    break
                }
            }

            if (parsedEntries.size < 2) return chapters

            // Calibrate physical chapterIndex offset against printed page numbers using actual chapter pages (excluding TOC pages)
            var detectedOffset = 0
            for ((tocTitle, printedPage) in parsedEntries.take(8)) {
                val cleanKey = tocTitle.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
                if (cleanKey.length < 6) continue
                val needlePrefix = cleanKey.take(24)
                val matchIdx = chapters.indexOfFirst { ch ->
                    val idx = ch.chapterIndex
                    if (idx in tocPageIndices) return@indexOfFirst false
                    if (idx < printedPage - 2 || idx > chapters.lastIndex) return@indexOfFirst false
                    val headText = ch.contentText.lineSequence()
                        .take(12)
                        .joinToString(" ") { normalizeSpacedTitleLine(it) }
                        .take(450)
                        .lowercase()
                        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                    headText.contains(needlePrefix)
                }
                if (matchIdx >= 0) {
                    detectedOffset = (matchIdx - (printedPage - 1)).coerceIn(-10, 40)
                    break
                }
            }

            val tocByChapterIdx = LinkedHashMap<Int, String>()
            for ((tocTitle, printedPage) in parsedEntries) {
                val targetIdx = (printedPage - 1 + detectedOffset)
                if (targetIdx in chapters.indices) {
                    tocByChapterIdx.putIfAbsent(targetIdx, tocTitle.take(120))
                }
            }
            if (tocByChapterIdx.isEmpty()) return chapters

            return chapters.map { ch ->
                val tocTitle = tocByChapterIdx[ch.chapterIndex]
                if (tocTitle != null && isReplaceableTitle(ch.title)) {
                    val existing = parseChapterHeadingsJson(ch.headingsJson)
                        .filterNot { isLikelyBookRunningHeader(it.title, bookTitleHint, repeatingNoise) }
                    val merged = mergeHeadings(listOf(ChapterHeading(tocTitle, 0, 1)), existing)
                    ch.copy(
                        title = tocTitle,
                        headingsJson = encodeChapterHeadingsJson(merged)
                    )
                } else ch
            }
        }

        fun extractSubchapterHeadings(
            text: String,
            chapterTitle: String = "",
            bookTitleHint: String = "",
            repeatingNoise: Set<String> = emptySet()
        ): List<ChapterHeading> {
            if (text.isBlank()) return emptyList()
            val out = mutableListOf<ChapterHeading>()
            var offset = 0
            val lines = text.split('\n')

            val cleanChTitle = chapterTitle.trim()
            val isFrontOrBackMatter = Regex(
                "^(?:agradecimentos|dedicat[óo]ria|sum[áa]rio|conte[úu]do|[íi]ndice|refer[êe]ncias|bibliografia|ficha catalogr[áa]fica|sobre os autores|cr[ée]ditos|ep[íi]grafe)(?:\\b|$)",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(cleanChTitle)

            val markdownRegex = Regex("^(#{1,4})\\s+(.+)$")
            val standaloneChapterRegex = Regex("^(?:cap[ií]tulo|chapter|cap\\.?|parte|part|livro|book|se[çc][ãa]o|ap[êe]ndice|anexo)\\s+[0-9ivxlcdm]+\\.?$", RegexOption.IGNORE_CASE)
            val level1Regex = Regex("^(?:cap[ií]tulo|chapter|cap\\.|livro|book|parte|part|pr[oó]logo|ep[ií]logo|introdu[çc][ãa]o|conclus[ãa]o|pref[áa]cio|sum[áa]rio|conte[úu]do|apresenta[çc][ãa]o|agradecimentos|bibliografia|refer[êe]ncias|ap[êe]ndice|anexo)(?:\\s+[0-9ivxlcdm]+.*|[\\s.:\\-–—]+.*)?$", RegexOption.IGNORE_CASE)
            val numberedSubRegex = Regex("^(\\d+(?:\\.\\d+){0,3})\\.?\\s+([A-ZÁÉÍÓÚÂÊÔÃÕÇ].{2,88})$")
            val level2Regex = Regex("^(?:se[çc][ãa]o|section|subcap[ií]tulo|cena|ato|t[oó]pico|ap[êe]ndice|anexo)\\s+[0-9ivxlcdm]+.*$", RegexOption.IGNORE_CASE)

            // Detect tight numbered-list / printed-TOC regions so list items (e.g. "9. Problemas...") aren't misclassified as subchapters
            val singleLevelLineIndices = BooleanArray(lines.size)
            for (idx in lines.indices) {
                val cand = normalizeSpacedTitleLine(lines[idx])
                val m = numberedSubRegex.matchEntire(cand)
                if (m != null && !m.groupValues[1].contains('.')) {
                    singleLevelLineIndices[idx] = true
                }
            }
            val insideTocOrTightList = BooleanArray(lines.size)
            var prevNumLineIdx = -1
            var gapChars = 0
            val cluster = mutableListOf<Int>()
            for (idx in lines.indices) {
                if (singleLevelLineIndices[idx]) {
                    if (prevNumLineIdx >= 0 && gapChars <= 220) {
                        cluster.add(idx)
                    } else {
                        if (cluster.size >= 3) cluster.forEach { insideTocOrTightList[it] = true }
                        cluster.clear()
                        cluster.add(idx)
                    }
                    prevNumLineIdx = idx
                    gapChars = 0
                } else {
                    gapChars += lines[idx].trim().length
                }
            }
            if (cluster.size >= 3) cluster.forEach { insideTocOrTightList[it] = true }

            var i = 0
            while (i < lines.size) {
                val rawLine = lines[i]
                val trimmed = normalizeSpacedTitleLine(rawLine)
                if (trimmed.length in 3..98 &&
                    !trimmed.startsWith("[") &&
                    !trimmed.endsWith(",") &&
                    !trimmed.endsWith(";") &&
                    !isLikelyBookRunningHeader(trimmed, bookTitleHint, repeatingNoise)
                ) {
                    val mdMatch = markdownRegex.matchEntire(trimmed)
                    if (mdMatch != null) {
                        val lvl = mdMatch.groupValues[1].length.coerceIn(1, 3)
                        val title = mdMatch.groupValues[2].trim()
                        if (title.isNotEmpty() && !isLikelyBookRunningHeader(title, bookTitleHint, repeatingNoise)) {
                            out.add(ChapterHeading(title = title, charOffset = offset, level = lvl))
                        }
                    } else if (standaloneChapterRegex.matches(trimmed)) {
                        var combined = trimmed.trimEnd('.')
                        var j = i + 1
                        while (j < lines.size && j <= i + 2) {
                            val nextTrimmed = normalizeSpacedTitleLine(lines[j])
                            if (nextTrimmed.isNotBlank()) {
                                if (nextTrimmed.length in 3..90 &&
                                    !nextTrimmed.endsWith(",") &&
                                    !nextTrimmed.endsWith(";") &&
                                    !standaloneChapterRegex.matches(nextTrimmed) &&
                                    !isLikelyBookRunningHeader(nextTrimmed, bookTitleHint, repeatingNoise)
                                ) {
                                    combined = "$combined — $nextTrimmed"
                                }
                                break
                            }
                            j++
                        }
                        out.add(ChapterHeading(title = combined.take(120), charOffset = offset, level = 1))
                    } else if (level1Regex.matches(trimmed) && (trimmed.length <= 72 || !trimmed.endsWith("."))) {
                        out.add(ChapterHeading(title = trimmed.take(120), charOffset = offset, level = 1))
                    } else {
                        val numMatch = numberedSubRegex.matchEntire(trimmed)
                        if (numMatch != null && !trimmed.endsWith(".")) {
                            val numToken = numMatch.groupValues[1]
                            val dots = numToken.count { it == '.' }
                            val lvl = when {
                                dots == 0 -> 2
                                dots == 1 -> 2
                                else -> 3
                            }
                            val allowSingleLevel = dots > 0 || (
                                !isFrontOrBackMatter &&
                                    !insideTocOrTightList[i] &&
                                    trimmed.length in 6..72 &&
                                    (numToken.toIntOrNull()?.let { it in 1..40 } == true)
                                )
                            if (allowSingleLevel) {
                                out.add(ChapterHeading(title = trimmed.take(120), charOffset = offset, level = lvl))
                            }
                        } else if (level2Regex.matches(trimmed)) {
                            out.add(ChapterHeading(title = trimmed.take(120), charOffset = offset, level = 2))
                        } else if (trimmed.length in 5..55 &&
                            trimmed.count { it.isLetter() } >= 4 &&
                            trimmed.filter { it.isLetter() }.all { it.isUpperCase() } &&
                            trimmed.lastOrNull() !in setOf('.', '!', '?', ',', '-', '–', '—', ':')
                        ) {
                            out.add(ChapterHeading(title = trimmed, charOffset = offset, level = 2))
                        } else if (!isFrontOrBackMatter && looksLikeStandaloneHeading(trimmed, lines.drop(i + 1).firstOrNull { it.isNotBlank() })) {
                            val titleWords = trimmed.split(Regex("\\s+")).size
                            if (titleWords in 2..8 && trimmed.length in 8..68) {
                                out.add(ChapterHeading(title = trimmed, charOffset = offset, level = 3))
                            }
                        }
                    }
                }
                offset += rawLine.length + 1
                i++
            }
            return out
        }

        fun mergeHeadings(
            primary: List<ChapterHeading>,
            secondary: List<ChapterHeading>
        ): List<ChapterHeading> {
            return (primary + secondary)
                .distinctBy { it.title.trim().lowercase() to (it.charOffset / 40) }
                .sortedBy { it.charOffset }
        }

        fun remapMediaBlocksToText(
            text: String,
            blocks: List<ChapterMediaBlock>
        ): List<ChapterMediaBlock> {
            if (blocks.isEmpty()) return emptyList()
            var searchFrom = 0
            return blocks.map { block ->
                val needle = if (block.type == ChapterMediaType.TABLE) "[Tabela" else "[Figura"
                val foundStart = text.indexOf(needle, startIndex = searchFrom).takeIf { it >= 0 }
                    ?: text.indexOf(needle).takeIf { it >= 0 }
                    ?: block.anchorCharStart.coerceIn(0, text.length)
                val foundEnd = text.indexOf(']', startIndex = foundStart).takeIf { it >= 0 }
                    ?.plus(1)
                    ?: block.anchorCharEnd.coerceIn(foundStart, text.length)
                searchFrom = foundEnd.coerceAtMost(text.length)
                block.copy(anchorCharStart = foundStart, anchorCharEnd = foundEnd)
            }
        }
    }
}
