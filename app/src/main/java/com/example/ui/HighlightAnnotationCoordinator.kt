package com.example.ui

import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.ReaderDao
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.SmartBookmarkSuggestion
import com.example.ui.theme.HighlightMarkStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Decouples highlight range clamping, CRUD, bookmark creation, and cloud sync feedback
 * from LuminaViewModel to keep responsibilities modular and testable.
 */
internal class HighlightAnnotationCoordinator(
    private val dao: ReaderDao,
    private val prefsStore: ReaderPreferencesStore,
    private val cloudSync: CloudSyncRepository,
    private val isHighlightsSyncEnabled: () -> Boolean,
    private val isBookmarksSyncEnabled: () -> Boolean,
    private val syncCloudAction: suspend (String, suspend () -> Result<Unit>) -> Boolean,
    private val emitMessage: suspend (String) -> Unit
) {

    suspend fun addHighlight(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        preferences: ReaderPreferences,
        startOffset: Int,
        endOffset: Int,
        selectedText: String,
        noteText: String,
        colorKey: String,
        markStyle: HighlightMarkStyle,
        chapterIndex: Int?
    ) {
        val targetChIdx = chapterIndex ?: book.currentChapterIndex
        val chapter = chapters.firstOrNull { it.chapterIndex == targetChIdx }
            ?: chapters.getOrNull(book.currentChapterIndex)
            ?: return
        val (safeStart, safeEnd) = clampHighlightRange(
            startOffset = startOffset,
            endOffset = endOffset,
            contentLength = chapter.contentText.length
        )
        if (chapter.contentText.isNotEmpty() && safeEnd <= safeStart) return
        val resolvedSelected = if (safeEnd > safeStart && chapter.contentText.isNotEmpty()) {
            chapter.contentText.substring(safeStart, safeEnd).trim().ifEmpty { selectedText.trim() }
        } else {
            selectedText.trim()
        }
        val id = "hl_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val hl = HighlightEntity(
            id = id,
            bookId = book.id,
            bookTitle = book.title,
            chapterIndex = chapter.chapterIndex,
            chapterTitle = chapter.title,
            startOffset = safeStart,
            endOffset = safeEnd,
            selectedText = resolvedSelected.take(2000),
            noteText = noteText.trim().take(4000),
            colorKey = colorKey
        )
        withContext(Dispatchers.IO) { dao.upsertHighlight(hl) }
        prefsStore.setHighlightMarkStyle(id, markStyle)
        prefsStore.setDefaultHighlightStyle(markStyle)
        if (isHighlightsSyncEnabled()) {
            val synced = syncCloudAction("destaque") { cloudSync.saveHighlight(hl) }
            emitMessage(
                if (synced) "${markStyle.labelPt} salvo e sincronizado!"
                else "${markStyle.labelPt} salvo localmente (sincronização pendente)."
            )
        } else {
            emitMessage("${markStyle.labelPt} salvo offline!")
        }
    }

    suspend fun updateHighlight(
        current: HighlightEntity,
        chapters: List<ChapterEntity>,
        noteText: String,
        colorKey: String,
        markStyle: HighlightMarkStyle?,
        startOffset: Int?,
        endOffset: Int?,
        selectedText: String?
    ) {
        val chapter = chapters.firstOrNull {
            it.bookId == current.bookId && it.chapterIndex == current.chapterIndex
        } ?: withContext(Dispatchers.IO) {
            dao.getChaptersForBookSafe(current.bookId)
                .firstOrNull { it.chapterIndex == current.chapterIndex }
        }
        val contentText = chapter?.contentText
        val requestedStart = startOffset ?: current.startOffset
        val requestedEnd = endOffset ?: current.endOffset
        val (clampedStart, clampedEnd) = if (contentText != null) {
            val (s, e) = clampHighlightRange(requestedStart, requestedEnd, contentText.length)
            if (contentText.isNotEmpty() && e <= s) {
                clampHighlightRange(current.startOffset, current.endOffset, contentText.length)
            } else {
                s to e
            }
        } else {
            val s = requestedStart.coerceAtLeast(0)
            s to requestedEnd.coerceAtLeast(s)
        }
        val resolvedSelected = if (contentText != null && clampedEnd > clampedStart) {
            contentText.substring(clampedStart, clampedEnd).trim()
                .ifEmpty { selectedText?.trim() ?: current.selectedText }
        } else {
            selectedText?.trim()?.ifEmpty { current.selectedText } ?: current.selectedText
        }.take(2000)
        val cleanNote = noteText.trim().take(4000)

        withContext(Dispatchers.IO) {
            dao.upsertHighlight(
                current.copy(
                    startOffset = clampedStart,
                    endOffset = clampedEnd,
                    selectedText = resolvedSelected,
                    noteText = cleanNote,
                    colorKey = colorKey
                )
            )
        }
        if (markStyle != null) {
            prefsStore.setHighlightMarkStyle(current.id, markStyle)
        }
        if (isHighlightsSyncEnabled()) {
            val synced = syncCloudAction("atualizar destaque") {
                cloudSync.updateHighlight(
                    highlightId = current.id,
                    noteText = cleanNote,
                    colorKey = colorKey,
                    startOffset = clampedStart,
                    endOffset = clampedEnd,
                    selectedText = resolvedSelected
                )
            }
            emitMessage(
                if (synced) "Marcação atualizada."
                else "Marcação atualizada localmente (falha ao sincronizar)."
            )
        } else {
            emitMessage("Marcação atualizada.")
        }
    }

    suspend fun deleteHighlight(highlightId: String) {
        withContext(Dispatchers.IO) { dao.deleteHighlightById(highlightId) }
        prefsStore.removeHighlightMarkStyle(highlightId)
        if (isHighlightsSyncEnabled()) {
            val synced = syncCloudAction("remover destaque") { cloudSync.deleteHighlight(highlightId) }
            emitMessage(
                if (synced) "Marcação removida."
                else "Marcação removida localmente (sincronização pendente)."
            )
        } else {
            emitMessage("Marcação removida.")
        }
    }

    suspend fun deleteHighlightsInRange(
        book: BookEntity,
        allHighlights: List<HighlightEntity>,
        chapterIndex: Int,
        startOffset: Int,
        endOffset: Int
    ) {
        val safeStart = startOffset.coerceAtLeast(0)
        val safeEnd = endOffset.coerceAtLeast(safeStart)
        val targets = allHighlights.filter { hl ->
            hl.bookId == book.id &&
                hl.chapterIndex == chapterIndex &&
                hl.startOffset < safeEnd &&
                hl.endOffset > safeStart
        }
        if (targets.isEmpty()) {
            emitMessage("Nenhuma marcação encontrada neste trecho.")
            return
        }
        var allSynced = true
        targets.forEach { hl ->
            withContext(Dispatchers.IO) { dao.deleteHighlightById(hl.id) }
            prefsStore.removeHighlightMarkStyle(hl.id)
            if (isHighlightsSyncEnabled()) {
                val ok = syncCloudAction("remover destaque") { cloudSync.deleteHighlight(hl.id) }
                if (!ok) allSynced = false
            }
        }
        val countLabel = if (targets.size == 1) "Marcação removida" else "${targets.size} marcações removidas"
        val suffix = if (isHighlightsSyncEnabled() && !allSynced) " localmente (sincronização pendente)." else "."
        emitMessage("$countLabel$suffix")
    }

    suspend fun addManualBookmark(
        book: BookEntity,
        title: String,
        snippet: String,
        charOffset: Int,
        chapterIndex: Int?
    ) {
        val targetChIdx = chapterIndex ?: book.currentChapterIndex
        val id = "bm_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val bm = BookmarkEntity(
            id = id,
            bookId = book.id,
            chapterIndex = targetChIdx,
            charOffset = charOffset.coerceAtLeast(0),
            title = title.ifBlank { "Página marcada • Cap. ${targetChIdx + 1}" },
            snippet = snippet.take(500),
            smart = false
        )
        withContext(Dispatchers.IO) { dao.upsertBookmark(bm) }
        if (isBookmarksSyncEnabled()) {
            val synced = syncCloudAction("marcador") { cloudSync.saveBookmark(bm) }
            emitMessage(
                if (synced) "Marcação salva e sincronizada!"
                else "Marcação salva localmente (sincronização pendente)."
            )
        } else {
            emitMessage("Marcação salva!")
        }
    }

    suspend fun saveSmartBookmarkSuggestion(
        book: BookEntity,
        chapter: ChapterEntity,
        suggestion: SmartBookmarkSuggestion
    ) {
        val offset = chapter.contentText.indexOf(suggestion.quoteSnippet, ignoreCase = true)
            .coerceAtLeast(0)
        val id = "bms_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val bm = BookmarkEntity(
            id = id,
            bookId = book.id,
            chapterIndex = chapter.chapterIndex,
            charOffset = offset,
            title = suggestion.title.take(180),
            snippet = "${suggestion.quoteSnippet} — ${suggestion.reason}".take(580),
            smart = true
        )
        withContext(Dispatchers.IO) { dao.upsertBookmark(bm) }
        if (isBookmarksSyncEnabled()) {
            val synced = syncCloudAction("marcador inteligente") { cloudSync.saveBookmark(bm) }
            emitMessage(
                if (synced) "Marcação inteligente adicionada!"
                else "Marcação inteligente salva localmente (sincronização pendente)."
            )
        } else {
            emitMessage("Marcação inteligente adicionada!")
        }
    }

    suspend fun deleteBookmark(bookmarkId: String) {
        withContext(Dispatchers.IO) { dao.deleteBookmarkById(bookmarkId) }
        if (isBookmarksSyncEnabled()) {
            syncCloudAction("remover marcador") { cloudSync.deleteBookmark(bookmarkId) }
        }
    }

    companion object {
        fun clampHighlightRange(startOffset: Int, endOffset: Int, contentLength: Int): Pair<Int, Int> {
            val safeMax = contentLength.coerceAtLeast(0)
            val safeStart = startOffset.coerceIn(0, safeMax)
            val safeEnd = endOffset.coerceIn(safeStart, safeMax)
            return safeStart to safeEnd
        }
    }
}
