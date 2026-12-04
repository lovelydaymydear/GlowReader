package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class NotesExportFormat(
    val extension: String,
    val mimeType: String,
    val labelPt: String
) {
    PDF("pdf", "application/pdf", "PDF (Documento Visual)"),
    EPUB("epub", "application/epub+zip", "EPUB (Livro Digital)"),
    MARKDOWN("md", "text/markdown", "Markdown (.md)"),
    TXT("txt", "text/plain", "Texto Simples (.txt)")
}

enum class EpisodeExportFormat(
    val extension: String,
    val mimeType: String,
    val labelPt: String
) {
    TXT("txt", "text/plain", "Texto (.txt)"),
    MARKDOWN("md", "text/markdown", "Markdown (.md)"),
    HTML("html", "text/html", "Web (.html)")
}

class BookExportEngine(private val context: Context) {

    suspend fun exportNotesBundleToUri(
        highlights: List<HighlightEntity>,
        bookmarks: List<BookmarkEntity>,
        bookTitlesById: Map<String, String>,
        format: NotesExportFormat,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (highlights.isEmpty() && bookmarks.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Nenhuma nota ou marcação selecionada."))
            }
            when (format) {
                NotesExportFormat.MARKDOWN -> {
                    val md = buildNotesMarkdown(highlights, bookmarks, bookTitlesById)
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        out.write(md.toByteArray(Charsets.UTF_8))
                    } ?: return@withContext Result.failure(IllegalStateException("Não foi possível gravar o Markdown."))
                }
                NotesExportFormat.TXT -> {
                    val txt = buildNotesPlainText(highlights, bookmarks, bookTitlesById)
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        out.write(txt.toByteArray(Charsets.UTF_8))
                    } ?: return@withContext Result.failure(IllegalStateException("Não foi possível gravar o TXT."))
                }
                NotesExportFormat.EPUB -> {
                    val groupedBooks = (highlights.map { it.bookId } + bookmarks.map { it.bookId }).distinct()
                    val syntheticChapters = groupedBooks.mapIndexed { idx, bookId ->
                        val title = bookTitlesById[bookId]
                            ?: highlights.firstOrNull { it.bookId == bookId }?.bookTitle
                            ?: "Caderno de Notas"
                        val bHls = highlights.filter { it.bookId == bookId }
                        val bBms = bookmarks.filter { it.bookId == bookId }
                        val body = buildNotesPlainText(bHls, bBms, bookTitlesById)
                        ChapterEntity(
                            id = "notes_ep_$idx",
                            bookId = "notes_export",
                            chapterIndex = idx,
                            title = title,
                            contentText = body
                        )
                    }
                    val syntheticBook = BookEntity(
                        id = "notes_export",
                        title = if (groupedBooks.size == 1) {
                            "Notas — ${syntheticChapters.first().title}"
                        } else {
                            "Notas e Marcações (${highlights.size + bookmarks.size})"
                        },
                        author = "GlowReader",
                        format = "EPUB",
                        totalChapters = syntheticChapters.size
                    )
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        writeEpubStream(syntheticBook, syntheticChapters, out)
                    } ?: return@withContext Result.failure(IllegalStateException("Não foi possível gravar o EPUB."))
                }
                NotesExportFormat.PDF -> {
                    val txt = buildNotesPlainText(highlights, bookmarks, bookTitlesById)
                    val title = if (bookTitlesById.size == 1) {
                        "Notas — ${bookTitlesById.values.first()}"
                    } else {
                        "Caderno de Notas e Marcações"
                    }
                    val syntheticBook = BookEntity(
                        id = "notes_pdf",
                        title = title,
                        author = "GlowReader • ${highlights.size} destaques, ${bookmarks.size} marcadores",
                        format = "PDF",
                        totalChapters = 1
                    )
                    val syntheticChapter = ChapterEntity(
                        id = "notes_pdf_ch",
                        bookId = "notes_pdf",
                        chapterIndex = 0,
                        title = "Notas e Marcações Selecionadas",
                        contentText = txt
                    )
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        writePdfStream(syntheticBook, listOf(syntheticChapter), emptyList(), out)
                    } ?: return@withContext Result.failure(IllegalStateException("Não foi possível gravar o PDF."))
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        fun buildNotesMarkdown(
            highlights: List<HighlightEntity>,
            bookmarks: List<BookmarkEntity>,
            bookTitlesById: Map<String, String> = emptyMap()
        ): String = buildString {
            val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
            appendLine("# Notas e Marcações — GlowReader")
            appendLine("_Exportado em ${dateStr}_")
            appendLine()

            val allBookIds = (highlights.map { it.bookId } + bookmarks.map { it.bookId }).distinct()
            for (bookId in allBookIds) {
                val bookTitle = bookTitlesById[bookId]
                    ?: highlights.firstOrNull { it.bookId == bookId }?.bookTitle
                    ?: "Livro"
                appendLine("## $bookTitle")
                appendLine()
                val bookHls = highlights.filter { it.bookId == bookId }
                if (bookHls.isNotEmpty()) {
                    appendLine("### Destaques e Anotações")
                    bookHls.forEach { hl ->
                        appendLine("- **${hl.chapterTitle}**")
                        appendLine("  > ${hl.selectedText.replace("\n", " ")}")
                        if (hl.noteText.isNotBlank()) {
                            appendLine("  - **Nota:** ${hl.noteText.trim()}")
                        }
                    }
                    appendLine()
                }
                val bookBms = bookmarks.filter { it.bookId == bookId }
                if (bookBms.isNotEmpty()) {
                    appendLine("### Marcadores de Página")
                    bookBms.forEach { bm ->
                        val tag = if (bm.smart) " [IA]" else ""
                        appendLine("- **${bm.title}**$tag (Cap. ${bm.chapterIndex + 1})")
                        if (bm.snippet.isNotBlank()) {
                            appendLine("  > ${bm.snippet.replace("\n", " ")}")
                        }
                    }
                    appendLine()
                }
            }
        }.trim()

        fun buildNotesPlainText(
            highlights: List<HighlightEntity>,
            bookmarks: List<BookmarkEntity>,
            bookTitlesById: Map<String, String> = emptyMap()
        ): String = buildString {
            val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
            appendLine("NOTAS E MARCAÇÕES — GLOWREADER")
            appendLine("Exportado em $dateStr")
            appendLine("==================================================")
            appendLine()

            val allBookIds = (highlights.map { it.bookId } + bookmarks.map { it.bookId }).distinct()
            for (bookId in allBookIds) {
                val bookTitle = bookTitlesById[bookId]
                    ?: highlights.firstOrNull { it.bookId == bookId }?.bookTitle
                    ?: "Livro"
                appendLine("LIVRO: $bookTitle")
                appendLine("--------------------------------------------------")
                val bookHls = highlights.filter { it.bookId == bookId }
                bookHls.forEachIndexed { i, hl ->
                    appendLine("[${i + 1}] ${hl.chapterTitle}")
                    appendLine("\"${hl.selectedText.trim()}\"")
                    if (hl.noteText.isNotBlank()) {
                        appendLine("Nota: ${hl.noteText.trim()}")
                    }
                    appendLine()
                }
                val bookBms = bookmarks.filter { it.bookId == bookId }
                bookBms.forEach { bm ->
                    appendLine("[Marcador Cap. ${bm.chapterIndex + 1}] ${bm.title}")
                    if (bm.snippet.isNotBlank()) {
                        appendLine(bm.snippet.trim())
                    }
                    appendLine()
                }
            }
        }.trim()

        fun sanitizeEpisodeFileName(raw: String): String {
            return raw.replace(Regex("[\\\\/:*?\"<>|\\n\\r]+"), " ")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
                .take(80)
        }

        fun buildBookMarkdown(
            book: BookEntity,
            chapters: List<ChapterEntity>
        ): String = buildString {
            val sorted = chapters.sortedBy { it.chapterIndex }
            appendLine("# ${book.title}")
            appendLine("_Por ${book.author} • ${sorted.size} episódio(s)_")
            if (!book.sourceUrl.isNullOrBlank()) {
                appendLine("_Fonte: ${book.sourceUrl}_")
            }
            appendLine()
            if (sorted.size > 1) {
                appendLine("## Índice de Episódios")
                sorted.forEachIndexed { idx, ch ->
                    appendLine("${idx + 1}. ${ch.title}")
                }
                appendLine()
            }
            appendLine("---")
            appendLine()
            sorted.forEachIndexed { idx, ch ->
                appendLine("## ${ch.title}")
                appendLine()
                appendLine(ch.contentText.trim())
                if (idx < sorted.lastIndex) {
                    appendLine()
                    appendLine("---")
                    appendLine()
                }
            }
        }.trim()

        fun buildBookPlainText(
            book: BookEntity,
            chapters: List<ChapterEntity>
        ): String = buildString {
            val sorted = chapters.sortedBy { it.chapterIndex }
            appendLine(book.title.uppercase(Locale.getDefault()))
            appendLine("Por ${book.author} • ${sorted.size} episódio(s)")
            if (!book.sourceUrl.isNullOrBlank()) {
                appendLine("Fonte: ${book.sourceUrl}")
            }
            appendLine("==================================================")
            appendLine()
            if (sorted.size > 1) {
                appendLine("ÍNDICE DE EPISÓDIOS")
                sorted.forEachIndexed { idx, ch ->
                    appendLine("  ${String.format(Locale.US, "%03d", idx + 1)}. ${ch.title}")
                }
                appendLine("--------------------------------------------------")
                appendLine()
            }
            sorted.forEachIndexed { idx, ch ->
                appendLine("=== ${ch.title} ===")
                appendLine()
                appendLine(ch.contentText.trim())
                if (idx < sorted.lastIndex) {
                    appendLine()
                    appendLine("==================================================")
                    appendLine()
                }
            }
        }.trim()

        fun buildSingleEpisodeContent(
            book: BookEntity,
            chapter: ChapterEntity,
            episodeNumber: Int,
            totalEpisodes: Int,
            format: EpisodeExportFormat
        ): String {
            return when (format) {
                EpisodeExportFormat.MARKDOWN -> buildString {
                    appendLine("# ${chapter.title}")
                    appendLine("_${book.title} — ${book.author} (Episódio $episodeNumber de $totalEpisodes)_")
                    appendLine()
                    appendLine("---")
                    appendLine()
                    appendLine(chapter.contentText.trim())
                }.trim()

                EpisodeExportFormat.TXT -> buildString {
                    appendLine(book.title)
                    appendLine("Por ${book.author}")
                    appendLine("Episódio $episodeNumber de $totalEpisodes: ${chapter.title}")
                    appendLine("--------------------------------------------------")
                    appendLine()
                    appendLine(chapter.contentText.trim())
                }.trim()

                EpisodeExportFormat.HTML -> buildString {
                    val safeTitle = chapter.title
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                    val safeBook = book.title
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                    val safeAuthor = book.author
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                    appendLine("<!DOCTYPE html>")
                    appendLine("<html lang=\"pt-BR\">")
                    appendLine("<head>")
                    appendLine("  <meta charset=\"UTF-8\"/>")
                    appendLine("  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\"/>")
                    appendLine("  <title>$safeTitle — $safeBook</title>")
                    appendLine("  <style>body{font-family:Georgia,serif;max-width:740px;margin:32px auto;padding:0 18px;line-height:1.7;color:#1e2430;}h1{font-size:1.5em;margin-bottom:4px;}.meta{color:#5c667a;font-size:0.9em;margin-bottom:24px;}p{margin:0 0 1em;}</style>")
                    appendLine("</head>")
                    appendLine("<body>")
                    appendLine("  <h1>$safeTitle</h1>")
                    appendLine("  <div class=\"meta\">$safeBook • Por $safeAuthor (Episódio $episodeNumber de $totalEpisodes)</div>")
                    chapter.contentText
                        .split(Regex("\\n\\s*\\n"))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { para ->
                            val esc = para
                                .replace("&", "&amp;")
                                .replace("<", "&lt;")
                                .replace(">", "&gt;")
                                .replace("\n", "<br/>")
                            appendLine("  <p>$esc</p>")
                        }
                    appendLine("</body>")
                    appendLine("</html>")
                }.trim()
            }
        }

        fun buildEpisodesIndexContent(
            book: BookEntity,
            chapters: List<ChapterEntity>,
            format: EpisodeExportFormat
        ): String {
            val sorted = chapters.sortedBy { it.chapterIndex }
            return when (format) {
                EpisodeExportFormat.MARKDOWN -> buildString {
                    appendLine("# ${book.title} — Índice de Episódios")
                    appendLine("**Autor:** ${book.author}")
                    appendLine("**Total:** ${sorted.size} episódio(s)")
                    if (!book.sourceUrl.isNullOrBlank()) appendLine("**Fonte:** ${book.sourceUrl}")
                    appendLine()
                    sorted.forEachIndexed { idx, ch ->
                        appendLine("${idx + 1}. ${ch.title}")
                    }
                }.trim()

                EpisodeExportFormat.TXT -> buildString {
                    appendLine("ÍNDICE — ${book.title}")
                    appendLine("Autor: ${book.author}")
                    appendLine("Total: ${sorted.size} episódio(s)")
                    if (!book.sourceUrl.isNullOrBlank()) appendLine("Fonte: ${book.sourceUrl}")
                    appendLine("==================================================")
                    appendLine()
                    sorted.forEachIndexed { idx, ch ->
                        appendLine("${String.format(Locale.US, "%03d", idx + 1)} - ${ch.title}")
                    }
                }.trim()

                EpisodeExportFormat.HTML -> buildString {
                    val safeBook = book.title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    val safeAuthor = book.author.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    appendLine("<!DOCTYPE html><html lang=\"pt-BR\"><head><meta charset=\"UTF-8\"/><title>Índice — $safeBook</title></head>")
                    appendLine("<body style=\"font-family:sans-serif;max-width:720px;margin:32px auto;padding:0 16px;\">")
                    appendLine("<h1>$safeBook</h1><p>Por $safeAuthor • ${sorted.size} episódio(s)</p><ol>")
                    sorted.forEach { ch ->
                        val escTitle = ch.title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        appendLine("<li>$escTitle</li>")
                    }
                    appendLine("</ol></body></html>")
                }.trim()
            }
        }
    }

    private val exportsDir: File
        get() = File(context.filesDir, "exports").apply { mkdirs() }

    suspend fun exportEpubToUri(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                writeEpubStream(book, chapters, out)
            } ?: return@withContext Result.failure(IllegalStateException("Não foi possível gravar o arquivo EPUB."))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportPdfToUri(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        highlights: List<HighlightEntity>,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                writePdfStream(book, chapters, highlights, out)
            } ?: return@withContext Result.failure(IllegalStateException("Não foi possível gravar o arquivo PDF."))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportBookTextToUri(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        format: EpisodeExportFormat,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (chapters.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Nenhum episódio disponível para exportar."))
            }
            val content = when (format) {
                EpisodeExportFormat.MARKDOWN -> buildBookMarkdown(book, chapters)
                EpisodeExportFormat.TXT -> buildBookPlainText(book, chapters)
                EpisodeExportFormat.HTML -> {
                    val sorted = chapters.sortedBy { it.chapterIndex }
                    buildSingleEpisodeContent(
                        book = book,
                        chapter = ChapterEntity(
                            id = "${book.id}_full",
                            bookId = book.id,
                            chapterIndex = 0,
                            title = book.title,
                            contentText = sorted.joinToString("\n\n==================================================\n\n") { ch ->
                                "${ch.title}\n\n${ch.contentText.trim()}"
                            }
                        ),
                        episodeNumber = 1,
                        totalEpisodes = sorted.size,
                        format = EpisodeExportFormat.HTML
                    )
                }
            }
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            } ?: return@withContext Result.failure(IllegalStateException("Não foi possível gravar o arquivo."))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportAllEpisodesToTree(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        format: EpisodeExportFormat,
        treeUri: Uri,
        onProgress: (completed: Int, total: Int, currentTitle: String) -> Unit = { _, _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val sorted = chapters.sortedBy { it.chapterIndex }
            if (sorted.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Nenhum episódio disponível para exportar."))
            }
            val treeDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

            val safeBookName = sanitizeEpisodeFileName(book.title).ifBlank { "Obra" }
            val indexName = "000 - Índice ($safeBookName).${format.extension}"
            val indexDocUri = android.provider.DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                format.mimeType,
                indexName
            )
            if (indexDocUri != null) {
                context.contentResolver.openOutputStream(indexDocUri)?.use { out ->
                    out.write(buildEpisodesIndexContent(book, sorted, format).toByteArray(Charsets.UTF_8))
                }
            }

            var exportedCount = 0
            sorted.forEachIndexed { idx, ch ->
                onProgress(idx, sorted.size, ch.title)
                val safeChapTitle = sanitizeEpisodeFileName(ch.title).ifBlank { "Episodio_${idx + 1}" }
                val prefix = String.format(Locale.US, "%03d - ", idx + 1)
                val fileName = "$prefix$safeChapTitle.${format.extension}"

                val docUri = android.provider.DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    format.mimeType,
                    fileName
                ) ?: return@withContext Result.failure(
                    IllegalStateException("Não foi possível criar '$fileName' na pasta selecionada.")
                )

                val body = buildSingleEpisodeContent(
                    book = book,
                    chapter = ch,
                    episodeNumber = idx + 1,
                    totalEpisodes = sorted.size,
                    format = format
                )
                context.contentResolver.openOutputStream(docUri)?.use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                } ?: return@withContext Result.failure(
                    IllegalStateException("Falha ao gravar '$fileName'.")
                )
                exportedCount++
            }
            onProgress(sorted.size, sorted.size, "")
            Result.success(exportedCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportForExternalReader(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        preferPdf: Boolean
    ): Result<Intent> = withContext(Dispatchers.IO) {
        try {
            val safeName = book.title.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim()
                .replace(" ", "_").ifBlank { "livro_lumina" }

            val file: File
            val mimeType: String

            if (preferPdf && !book.localFilePath.isNullOrBlank() && book.format == "PDF" && File(book.localFilePath).exists()) {
                file = File(book.localFilePath)
                mimeType = "application/pdf"
            } else if (preferPdf) {
                file = File(exportsDir, "$safeName.pdf")
                FileOutputStream(file).use { out -> writePdfStream(book, chapters, emptyList(), out) }
                mimeType = "application/pdf"
            } else {
                file = File(exportsDir, "$safeName.epub")
                writeEpubToFile(book, chapters, file)
                mimeType = "application/epub+zip"
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(viewIntent, "Abrir com leitor de e-book externo")
            Result.success(chooser)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun writeEpubToFile(book: BookEntity, chapters: List<ChapterEntity>, outFile: File) {
        FileOutputStream(outFile).use { out ->
            writeEpubStream(book, chapters, out)
        }
    }

    private fun writeEpubStream(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        outputStream: OutputStream
    ) {
        val bookUid = "urn:uuid:${UUID.nameUUIDFromBytes(book.id.toByteArray())}"
        ZipOutputStream(outputStream).use { zos ->
            // 1. mimetype MUST be stored uncompressed as the first ZIP entry per EPUB spec
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                crc = CRC32().apply { update(mimeBytes) }.value
            }
            zos.putNextEntry(mimeEntry)
            zos.write(mimeBytes)
            zos.closeEntry()

            // 2. META-INF/container.xml
            writeZipText(
                zos,
                "META-INF/container.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent()
            )

            val mediaManifestItems = mutableListOf<String>()
            val addedMediaPaths = mutableMapOf<String, String>() // localFilePath -> zipHref

            val coverFile = book.coverImagePath?.let { File(it) }?.takeIf { it.exists() }
            if (coverFile != null) {
                val coverHref = "media/cover.jpg"
                writeZipBytes(zos, "OEBPS/$coverHref", coverFile.readBytes())
                addedMediaPaths[coverFile.absolutePath] = coverHref
                mediaManifestItems.add(
                    "<item id=\"cover-img\" href=\"$coverHref\" media-type=\"image/jpeg\" properties=\"cover-image\"/>"
                )
            }

            // 3. Chapter XHTML files (preserving figures, images, and tables)
            chapters.forEachIndexed { idx, ch ->
                val mediaBlocks = com.example.data.local.parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                    .sortedBy { it.anchorCharStart }

                val bodyXmlBuilder = StringBuilder()
                val rawText = ch.contentText
                var cursor = 0
                for (mb in mediaBlocks) {
                    val start = mb.anchorCharStart.coerceIn(cursor, rawText.length)
                    val end = mb.anchorCharEnd.coerceIn(start, rawText.length)
                    if (start > cursor) {
                        appendPlainParagraphsXml(rawText.substring(cursor, start), bodyXmlBuilder)
                    }
                    when (mb.type) {
                        com.example.data.local.ChapterMediaType.TABLE -> {
                            bodyXmlBuilder.append("<table>")
                            if (mb.caption.isNotBlank()) {
                                bodyXmlBuilder.append("<caption>${escapeXml(mb.caption)}</caption>")
                            }
                            if (mb.tableHeaders.isNotEmpty()) {
                                bodyXmlBuilder.append("<thead><tr>")
                                mb.tableHeaders.forEach { h -> bodyXmlBuilder.append("<th>${escapeXml(h)}</th>") }
                                bodyXmlBuilder.append("</tr></thead>")
                            }
                            if (mb.tableRows.isNotEmpty()) {
                                bodyXmlBuilder.append("<tbody>")
                                mb.tableRows.forEach { row ->
                                    bodyXmlBuilder.append("<tr>")
                                    row.forEach { cell -> bodyXmlBuilder.append("<td>${escapeXml(cell)}</td>") }
                                    bodyXmlBuilder.append("</tr>")
                                }
                                bodyXmlBuilder.append("</tbody>")
                            }
                            bodyXmlBuilder.append("</table>\n")
                        }
                        com.example.data.local.ChapterMediaType.IMAGE,
                        com.example.data.local.ChapterMediaType.FIGURE -> {
                            val imgFile = mb.localImagePath?.let { File(it) }?.takeIf { it.exists() }
                            if (imgFile != null) {
                                val zipHref = addedMediaPaths.getOrPut(imgFile.absolutePath) {
                                    val href = "media/img_${addedMediaPaths.size}_${imgFile.name}"
                                    writeZipBytes(zos, "OEBPS/$href", imgFile.readBytes())
                                    val itemId = "img_${addedMediaPaths.size}"
                                    val mediaType = if (imgFile.extension.equals("png", true)) "image/png" else "image/jpeg"
                                    mediaManifestItems.add("<item id=\"$itemId\" href=\"$href\" media-type=\"$mediaType\"/>")
                                    href
                                }
                                bodyXmlBuilder.append("<figure>")
                                bodyXmlBuilder.append("<img src=\"${escapeXml(zipHref)}\" alt=\"${escapeXml(mb.altText.ifBlank { mb.caption })}\"/>")
                                val cap = mb.aiDescription?.takeIf { it.isNotBlank() } ?: mb.caption
                                if (cap.isNotBlank()) {
                                    bodyXmlBuilder.append("<figcaption>${escapeXml(cap)}</figcaption>")
                                }
                                bodyXmlBuilder.append("</figure>\n")
                            } else {
                                val fallbackCap = mb.aiDescription?.takeIf { it.isNotBlank() } ?: mb.caption
                                if (fallbackCap.isNotBlank()) {
                                    bodyXmlBuilder.append("<p><em>${escapeXml(fallbackCap)}</em></p>\n")
                                }
                            }
                        }
                    }
                    cursor = end
                }
                if (cursor < rawText.length) {
                    appendPlainParagraphsXml(rawText.substring(cursor), bodyXmlBuilder)
                }

                val xhtml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE html>
                    <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="pt">
                    <head>
                      <meta charset="utf-8"/>
                      <title>${escapeXml(ch.title)}</title>
                      <style>body{font-family:serif;line-height:1.6;margin:1.5em;}h1{font-size:1.4em;margin-bottom:1em;}figure{margin:1.2em 0;text-align:center;}img{max-width:100%;height:auto;}figcaption{font-size:0.9em;color:#555;margin-top:0.4em;}table{border-collapse:collapse;width:100%;margin:1em 0;font-size:0.9em;}th,td{border:1px solid #999;padding:6px;text-align:left;}th{background:#eee;}</style>
                    </head>
                    <body>
                      <h1>${escapeXml(ch.title)}</h1>
                      $bodyXmlBuilder
                    </body>
                    </html>
                """.trimIndent()
                writeZipText(zos, "OEBPS/chapter_$idx.xhtml", xhtml)
            }

            // 4. OEBPS/content.opf
            val chapterManifestItems = chapters.indices.joinToString("\n    ") { idx ->
                "<item id=\"ch$idx\" href=\"chapter_$idx.xhtml\" media-type=\"application/xhtml+xml\"/>"
            }
            val mediaManifestXml = if (mediaManifestItems.isNotEmpty()) {
                "\n    " + mediaManifestItems.joinToString("\n    ")
            } else ""
            val spineItems = chapters.indices.joinToString("\n    ") { idx ->
                "<itemref idref=\"ch$idx\"/>"
            }
            val opf = """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" unique-identifier="BookId" version="2.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>${escapeXml(book.title)}</dc:title>
                    <dc:creator>${escapeXml(book.author)}</dc:creator>
                    <dc:language>pt-BR</dc:language>
                    <dc:identifier id="BookId">$bookUid</dc:identifier>
                  </metadata>
                  <manifest>
                    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                    $chapterManifestItems$mediaManifestXml
                  </manifest>
                  <spine toc="ncx">
                    $spineItems
                  </spine>
                </package>
            """.trimIndent()
            writeZipText(zos, "OEBPS/content.opf", opf)

            // 5. OEBPS/toc.ncx
            val navPoints = chapters.mapIndexed { idx, ch ->
                """
                <navPoint id="navPoint-${idx + 1}" playOrder="${idx + 1}">
                  <navLabel><text>${escapeXml(ch.title)}</text></navLabel>
                  <content src="chapter_$idx.xhtml"/>
                </navPoint>
                """.trimIndent()
            }.joinToString("\n    ")
            val ncx = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                  <head>
                    <meta name="dtb:uid" content="$bookUid"/>
                  </head>
                  <docTitle><text>${escapeXml(book.title)}</text></docTitle>
                  <navMap>
                    $navPoints
                  </navMap>
                </ncx>
            """.trimIndent()
            writeZipText(zos, "OEBPS/toc.ncx", ncx)
        }
    }

    private fun appendPlainParagraphsXml(slice: String, out: StringBuilder) {
        slice.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { p ->
                out.append("<p>${escapeXml(p).replace("\n", "<br/>")}</p>\n")
            }
    }

    private fun writePdfStream(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        highlights: List<HighlightEntity>,
        outputStream: OutputStream
    ) {
        val pageWidth = 595
        val pageHeight = 842
        val marginH = 48f
        val marginV = 54f
        val contentWidth = (pageWidth - marginH * 2).toInt()
        val maxContentBottom = pageHeight - marginV

        val doc = PdfDocument()
        var pageNum = 1

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B2238")
            textSize = 24f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#555555")
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val chapterTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B2238")
            textSize = 16f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222222")
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
        val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4F566B")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 9f
        }

        // Cover / Title Page
        val coverPage = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
        coverPage.canvas.drawText(book.title, marginH, 180f, titlePaint)
        coverPage.canvas.drawText("Por ${book.author}", marginH, 215f, subtitlePaint)
        coverPage.canvas.drawText("Exportado por GlowReader • ${chapters.size} capítulo(s)", marginH, 245f, footerPaint)
        doc.finishPage(coverPage)

        // Chapters
        for (chapter in chapters) {
            var currentPage = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
            var canvas = currentPage.canvas
            var y = marginV

            fun ensureSpace(neededHeight: Float) {
                if (y + neededHeight > maxContentBottom) {
                    canvas.drawText("${book.title} — Pág. ${pageNum - 1}", marginH, pageHeight - 24f, footerPaint)
                    doc.finishPage(currentPage)
                    currentPage = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
                    canvas = currentPage.canvas
                    y = marginV
                }
            }

            val chLayout = StaticLayout.Builder.obtain(
                chapter.title, 0, chapter.title.length, chapterTitlePaint, contentWidth
            ).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            canvas.save()
            canvas.translate(marginH, y)
            chLayout.draw(canvas)
            canvas.restore()
            y += chLayout.height + 16f

            val mediaBlocks = com.example.data.local.parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
                .sortedBy { it.anchorCharStart }

            fun drawPlainSlice(slice: String) {
                val paragraphs = slice.split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() }
                for (para in paragraphs) {
                    val trimmed = para.trim()
                    val layout = StaticLayout.Builder.obtain(trimmed, 0, trimmed.length, bodyPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(4f, 1.15f)
                        .build()
                    ensureSpace(layout.height.toFloat())
                    canvas.save()
                    canvas.translate(marginH, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 10f
                }
            }

            var cursor = 0
            for (mb in mediaBlocks) {
                val start = mb.anchorCharStart.coerceIn(cursor, chapter.contentText.length)
                val end = mb.anchorCharEnd.coerceIn(start, chapter.contentText.length)
                if (start > cursor) {
                    drawPlainSlice(chapter.contentText.substring(cursor, start))
                }
                if (mb.type == com.example.data.local.ChapterMediaType.TABLE) {
                    val tableText = buildString {
                        if (mb.caption.isNotBlank()) appendLine(mb.caption)
                        if (mb.tableHeaders.isNotEmpty()) appendLine(mb.tableHeaders.joinToString(" | "))
                        mb.tableRows.take(16).forEach { row -> appendLine(row.joinToString(" | ")) }
                    }.trim()
                    if (tableText.isNotEmpty()) {
                        val layout = StaticLayout.Builder.obtain(tableText, 0, tableText.length, captionPaint, contentWidth - 16)
                            .setLineSpacing(3f, 1.15f).build()
                        ensureSpace(layout.height + 16f)
                        val boxPaint = Paint().apply {
                            color = Color.parseColor("#F1F4FA")
                            style = Paint.Style.FILL
                        }
                        canvas.drawRoundRect(marginH, y, pageWidth - marginH, y + layout.height + 12f, 8f, 8f, boxPaint)
                        canvas.save()
                        canvas.translate(marginH + 8f, y + 6f)
                        layout.draw(canvas)
                        canvas.restore()
                        y += layout.height + 20f
                    }
                } else {
                    val imgFile = mb.localImagePath?.let { File(it) }?.takeIf { it.exists() }
                    val bmp = imgFile?.let { SafeBitmapDecoder.decodeSampledBitmapFromFile(it.absolutePath, 1024, 1024) }
                    if (bmp != null) {
                        val maxW = contentWidth.toFloat()
                        val maxH = 260f
                        val scale = minOf(maxW / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1))
                        val drawW = bmp.width * scale
                        val drawH = bmp.height * scale
                        ensureSpace(drawH + 26f)
                        val left = marginH + (contentWidth - drawW) / 2f
                        canvas.drawBitmap(
                            bmp,
                            null,
                            android.graphics.RectF(left, y, left + drawW, y + drawH),
                            null
                        )
                        bmp.recycle()
                        y += drawH + 6f
                    }
                    val cap = (mb.aiDescription?.takeIf { it.isNotBlank() } ?: mb.caption).trim()
                    if (cap.isNotEmpty()) {
                        val capLayout = StaticLayout.Builder.obtain(cap, 0, cap.length, captionPaint, contentWidth).build()
                        ensureSpace(capLayout.height.toFloat())
                        canvas.save()
                        canvas.translate(marginH, y)
                        capLayout.draw(canvas)
                        canvas.restore()
                        y += capLayout.height + 12f
                    }
                }
                cursor = end
            }
            if (cursor < chapter.contentText.length) {
                drawPlainSlice(chapter.contentText.substring(cursor))
            }

            canvas.drawText("${book.title} — Pág. ${pageNum - 1}", marginH, pageHeight - 24f, footerPaint)
            doc.finishPage(currentPage)
        }

        // Highlights & Notes Appendix if present
        if (highlights.isNotEmpty()) {
            var notesPage = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
            var canvas = notesPage.canvas
            var y = marginV
            canvas.drawText("Destaques e Notas", marginH, y, chapterTitlePaint)
            y += 28f

            for (hl in highlights) {
                val entryText = buildString {
                    append("\"${hl.selectedText}\"")
                    if (hl.noteText.isNotBlank()) append("\nNota: ${hl.noteText}")
                }
                val layout = StaticLayout.Builder.obtain(entryText, 0, entryText.length, bodyPaint, contentWidth)
                    .setLineSpacing(3f, 1.1f).build()
                if (y + layout.height > maxContentBottom) {
                    doc.finishPage(notesPage)
                    notesPage = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
                    canvas = notesPage.canvas
                    y = marginV
                }
                canvas.save()
                canvas.translate(marginH, y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + 14f
            }
            doc.finishPage(notesPage)
        }

        doc.writeTo(outputStream)
        doc.close()
    }

    private fun writeZipBytes(zos: ZipOutputStream, entryName: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun writeZipText(zos: ZipOutputStream, entryName: String, content: String) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun escapeXml(s: String): String {
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
