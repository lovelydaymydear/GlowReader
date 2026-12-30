package com.example.ui

import android.content.Context
import android.net.Uri
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.OfflineAudioDownloadMode
import com.example.data.local.ReaderDao
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.engine.AudioExportEngine
import com.example.engine.AudioExportFormat
import com.example.engine.DownloadNotificationBridge
import com.example.engine.OfflineAudioMetadataStore
import com.example.engine.ParagraphRepeatState
import com.example.engine.ResumableBatchChapterTask
import com.example.engine.TtsAudiobookManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

internal fun buildOfflineAudioStem(
    chapterId: String,
    mode: OfflineAudioDownloadMode,
    translationLanguage: String? = null
): String {
    if (mode == OfflineAudioDownloadMode.ORIGINAL) return chapterId
    val langSlug = translationLanguage.orEmpty()
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .take(18)
    return when (mode) {
        OfflineAudioDownloadMode.ORIGINAL -> chapterId
        OfflineAudioDownloadMode.TRANSLATION ->
            if (langSlug.isNotBlank()) "${chapterId}_trans_$langSlug" else "${chapterId}_trans"
        OfflineAudioDownloadMode.BILINGUAL ->
            if (langSlug.isNotBlank()) "${chapterId}_bilingual_$langSlug" else "${chapterId}_bilingual"
        OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET -> "${chapterId}_highlight"
    }
}

internal fun resolveHighlightedDownloadSnippet(
    chapter: ChapterEntity,
    paragraphRepeatState: ParagraphRepeatState?,
    chapterHighlights: List<HighlightEntity>,
    activeAudioSegmentRange: IntRange?,
    activeTranslatedSnippet: String?
): Pair<String, Boolean>? {
    if (paragraphRepeatState != null &&
        paragraphRepeatState.hasValidSelection &&
        paragraphRepeatState.chapterId == chapter.id
    ) {
        val baseText = if (paragraphRepeatState.isTranslatedText && !chapter.translatedText.isNullOrBlank()) {
            chapter.translatedText!!
        } else {
            chapter.contentText
        }
        val text = paragraphRepeatState.charRanges.mapNotNull { r ->
            val s = r.first.coerceIn(0, baseText.length)
            val e = (r.last + 1).coerceIn(s, baseText.length)
            if (e > s) baseText.substring(s, e).trim() else null
        }.filter { it.isNotBlank() }.joinToString("\n\n")
        if (text.isNotBlank()) {
            return text to paragraphRepeatState.isTranslatedText
        }
    }
    if (!activeTranslatedSnippet.isNullOrBlank()) {
        return activeTranslatedSnippet.trim() to true
    }
    if (activeAudioSegmentRange != null && chapter.contentText.isNotEmpty()) {
        val s = activeAudioSegmentRange.first.coerceIn(0, chapter.contentText.length)
        val e = (activeAudioSegmentRange.last + 1).coerceIn(s, chapter.contentText.length)
        if (e > s) {
            val slice = chapter.contentText.substring(s, e).trim()
            if (slice.isNotBlank()) return slice to false
        }
    }
    val joinedHighlights = chapterHighlights
        .filter { it.chapterIndex == chapter.chapterIndex && it.selectedText.isNotBlank() }
        .sortedBy { it.startOffset }
        .joinToString("\n\n") { it.selectedText.trim() }
    if (joinedHighlights.isNotBlank()) {
        return joinedHighlights to false
    }
    return null
}

/**
 * Coordinates batch offline audio synthesis, single-file audio export, per-chapter folder export,
 * and shared BatchDownloadState token ownership on an app-wide background scope with notification progress.
 *
 * Audio download and export requests are serialized through a FIFO queue so starting an MP3/M4A
 * export or a second chapter download never cancels an already-running download.
 */
internal class BatchAudioExportCoordinator(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val dao: ReaderDao,
    private val ttsManager: TtsAudiobookManager,
    private val audioExportEngine: AudioExportEngine,
    private val emitMessage: suspend (String) -> Unit,
    private val onChapterAudioUpdated: (chapterId: String, audioPath: String, timingsJson: String) -> Unit = { _, _, _ -> }
) {
    private sealed class QueuedAudioTask {
        data class DownloadChapters(
            val bookId: String,
            val bookTitle: String,
            val targets: List<ChapterEntity>,
            val skipExisting: Boolean = targets.size > 1,
            val forceOverwrite: Boolean = false,
            val initialCompletedOffset: Int = 0,
            val overallTotal: Int = targets.size,
            val downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL,
            val snippetOverridesByChapterId: Map<String, Pair<String, Boolean>> = emptyMap(),
            val translationLangHint: String? = null
        ) : QueuedAudioTask()

        data class ExportToUri(
            val book: BookEntity,
            val targets: List<ChapterEntity>,
            val format: AudioExportFormat,
            val destinationUri: Uri,
            val downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL,
            val snippetOverridesByChapterId: Map<String, Pair<String, Boolean>> = emptyMap(),
            val translationLangHint: String? = null
        ) : QueuedAudioTask()

        data class ExportToTreeUri(
            val book: BookEntity,
            val targets: List<ChapterEntity>,
            val format: AudioExportFormat,
            val treeUri: Uri,
            val downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL,
            val snippetOverridesByChapterId: Map<String, Pair<String, Boolean>> = emptyMap(),
            val translationLangHint: String? = null
        ) : QueuedAudioTask()
    }

    private val checkpointPrefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedAudioTask>()
    private var isQueueRunning = false

    @Volatile
    private var pausedTask: ResumableBatchChapterTask? = loadPausedTask()

    private val _state = MutableStateFlow(BatchDownloadState(pausedTask = pausedTask))
    val state: StateFlow<BatchDownloadState> = _state.asStateFlow()

    private val jobTokenCounter = AtomicLong(0L)
    @Volatile
    private var activeToken: Long = 0L
    @Volatile
    private var discardedUpToToken: Long = 0L
    @Volatile
    private var activeJob: Job? = null
    @Volatile
    private var activeNotifTaskId: String? = null

    @Volatile
    private var externalToken: Long = 0L
    @Volatile
    private var externalJob: Job? = null
    @Volatile
    private var externalState: BatchDownloadState? = null
    @Volatile
    private var audioState: BatchDownloadState = BatchDownloadState()
    @Volatile
    private var lastCancelledMessage: String? = null

    private fun loadPausedTask(): ResumableBatchChapterTask? =
        runCatching { ResumableBatchChapterTask.decode(checkpointPrefs.getString(KEY_PAUSED_CHAPTERS, null)) }.getOrNull()

    private fun savePausedTask(task: ResumableBatchChapterTask) {
        pausedTask = task
        runCatching {
            checkpointPrefs.edit().putString(KEY_PAUSED_CHAPTERS, ResumableBatchChapterTask.encode(task)).apply()
        }
    }

    private fun clearPausedTask() {
        pausedTask = null
        runCatching {
            checkpointPrefs.edit().remove(KEY_PAUSED_CHAPTERS).apply()
        }
    }

    private fun publishState() {
        val queued = synchronized(queueLock) { pendingQueue.size }
        val ext = externalState
        val audio = audioState
        val paused = pausedTask
        val cancelledMsg = lastCancelledMessage
        _state.value = when {
            audio.isDownloading -> audio.copy(queuedCount = queued, pausedTask = paused, lastCancelledMessage = null)
            ext != null && ext.isDownloading -> ext.copy(queuedCount = queued, pausedTask = paused, lastCancelledMessage = null)
            else -> BatchDownloadState(queuedCount = queued, pausedTask = paused, lastCancelledMessage = cancelledMsg)
        }
    }

    fun dismissCancelledMessage() {
        lastCancelledMessage = null
        publishState()
    }

    private fun updateAudioState(next: BatchDownloadState) {
        audioState = next
        publishState()
    }

    fun beginExternalTask(initialState: BatchDownloadState): Long {
        // Keep any active audio download running instead of cancelling it.
        externalJob?.cancel()
        val token = jobTokenCounter.incrementAndGet()
        externalToken = token
        externalState = initialState
        publishState()
        return token
    }

    fun attachExternalJob(token: Long, job: Job) {
        if (externalToken == token) {
            externalJob = job
        }
    }

    fun updateExternalTaskIfActive(token: Long, nextState: BatchDownloadState) {
        if (externalToken == token) {
            externalState = nextState
            publishState()
        }
    }

    fun finishExternalTask(token: Long) {
        if (externalToken == token) {
            externalJob = null
            externalState = null
            publishState()
        }
    }

    fun cancelAll() {
        val wasAudioRunning = audioState.isDownloading
        val wasExtRunning = externalState?.isDownloading == true
        val notifId = activeNotifTaskId
        val savedPaused = pausedTask
        val shouldShowPaused = wasAudioRunning && savedPaused != null && savedPaused.remainingChapterIndices.isNotEmpty()
        jobTokenCounter.incrementAndGet()
        activeToken = 0L
        externalToken = 0L
        synchronized(queueLock) {
            pendingQueue.clear()
            isQueueRunning = false
        }
        activeJob?.cancel()
        activeJob = null
        externalJob?.cancel()
        externalJob = null
        externalState = null
        if (shouldShowPaused) {
            lastCancelledMessage = null
            ttsManager.cancelActiveChapterDownload(
                "Download pausado (${savedPaused!!.completedChapters}/${savedPaused.totalChapters} salvos)."
            )
            if (notifId != null) {
                DownloadNotificationBridge.pauseTask(
                    context = appContext,
                    taskId = notifId,
                    pausedTitle = "Download pausado",
                    pausedDetail = "${savedPaused.completedChapters}/${savedPaused.totalChapters} concluídos. Abra o app para continuar."
                )
            }
        } else {
            ttsManager.cancelActiveChapterDownload("Download de áudio cancelado.")
            if (wasAudioRunning || wasExtRunning || notifId != null) {
                lastCancelledMessage = "Download de áudio cancelado."
                DownloadNotificationBridge.cancelTask(
                    context = appContext,
                    taskId = notifId,
                    cancelledTitle = "Download cancelado",
                    cancelledDetail = "O download de áudio foi cancelado."
                )
            }
        }
        activeNotifTaskId = null
        audioState = BatchDownloadState()
        publishState()
        if (shouldShowPaused) {
            DownloadNotificationBridge.downloadScope.launch {
                emitMessage(
                    "Download pausado (${savedPaused!!.completedChapters}/${savedPaused.totalChapters} salvos). Toque em Continuar quando quiser."
                )
            }
        } else if (wasAudioRunning || wasExtRunning) {
            DownloadNotificationBridge.downloadScope.launch {
                emitMessage("Download de áudio cancelado.")
            }
        }
        DownloadNotificationBridge.downloadScope.launch {
            ttsManager.releaseBackgroundDownloadEngine()
        }
    }

    /**
     * Truly cancels all active and queued audio downloads/exports and clears any saved
     * resume checkpoint so the job does not remain stuck as paused or resurrect after unwind.
     */
    fun cancelAndDiscardAll() {
        val wasRunning = audioState.isDownloading || externalState?.isDownloading == true || activeJob != null
        val prevBookTitle = audioState.downloadingBookTitle.ifBlank { externalState?.downloadingBookTitle.orEmpty() }
        val notifId = activeNotifTaskId
        val prevActiveToken = activeToken
        val nextBoundary = jobTokenCounter.incrementAndGet()
        discardedUpToToken = maxOf(discardedUpToToken, prevActiveToken, nextBoundary - 1L)
        clearPausedTask()
        activeToken = 0L
        externalToken = 0L
        synchronized(queueLock) {
            pendingQueue.clear()
            isQueueRunning = false
        }
        activeJob?.cancel()
        activeJob = null
        externalJob?.cancel()
        externalJob = null
        externalState = null
        activeNotifTaskId = null
        val cancelMsg = if (prevBookTitle.isNotBlank()) {
            "Download cancelado: $prevBookTitle"
        } else {
            "Download de áudio cancelado."
        }
        lastCancelledMessage = cancelMsg
        audioState = BatchDownloadState()
        ttsManager.cancelActiveChapterDownload(cancelMsg)
        publishState()
        if (notifId != null || wasRunning) {
            DownloadNotificationBridge.cancelTask(
                context = appContext,
                taskId = notifId,
                cancelledTitle = "Download cancelado",
                cancelledDetail = cancelMsg
            )
        }
        DownloadNotificationBridge.downloadScope.launch {
            emitMessage(cancelMsg)
            ttsManager.releaseBackgroundDownloadEngine()
        }
    }

    fun resumePausedChapters() {
        val saved = pausedTask ?: loadPausedTask() ?: return
        DownloadNotificationBridge.downloadScope.launch {
            val allChapters = withContext(Dispatchers.IO) {
                runCatching { dao.getChaptersForBookSafe(saved.bookId) }.getOrDefault(emptyList())
            }
            if (allChapters.isEmpty()) {
                clearPausedTask()
                publishState()
                emitMessage("Livro do download pausado não foi encontrado.")
                return@launch
            }
            val remainingTargets = saved.remainingChapterIndices.mapNotNull { idx ->
                allChapters.firstOrNull { it.chapterIndex == idx }
            }
            val alreadyDoneExtra = saved.remainingChapterIndices.size - remainingTargets.size
            if (remainingTargets.isEmpty()) {
                clearPausedTask()
                publishState()
                emitMessage("Todos os capítulos já estão baixados offline.")
                return@launch
            }
            val completedOffset = (saved.completedChapters + alreadyDoneExtra).coerceIn(0, saved.totalChapters)
            val total = maxOf(saved.totalChapters, completedOffset + remainingTargets.size)
            enqueueOrStart(
                task = QueuedAudioTask.DownloadChapters(
                    bookId = saved.bookId,
                    bookTitle = saved.bookTitle,
                    targets = remainingTargets,
                    skipExisting = true,
                    initialCompletedOffset = completedOffset,
                    overallTotal = total
                ),
                initialState = BatchDownloadState(
                    isDownloading = true,
                    completedCount = completedOffset,
                    totalCount = total,
                    currentChapterTitle = remainingTargets.first().title,
                    downloadingBookId = saved.bookId.takeIf { it.isNotBlank() },
                    downloadingBookTitle = saved.bookTitle,
                    downloadingChapterId = remainingTargets.first().id
                ),
                startedMessage = "Retomando download (${completedOffset}/${total} já concluídos)."
            )
        }
    }

    fun discardPausedChapters() {
        clearPausedTask()
        publishState()
    }

    fun downloadChaptersAudio(
        bookId: String,
        bookTitle: String,
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>,
        forceOverwrite: Boolean = false,
        downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL,
        snippetOverridesByChapterId: Map<String, Pair<String, Boolean>> = emptyMap(),
        translationLangHint: String? = null
    ) {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return
        val modeSuffix = if (downloadMode == OfflineAudioDownloadMode.ORIGINAL) "" else " (${downloadMode.shortLabel})"
        val label = when {
            forceOverwrite && targets.size == 1 -> "Rebaixando$modeSuffix com voz atual: ${targets.first().title}"
            forceOverwrite -> "Rebaixando ${targets.size} capítulos/páginas$modeSuffix com a voz atual."
            targets.size == 1 -> "Download$modeSuffix iniciado: ${targets.first().title}"
            else -> "Download$modeSuffix iniciado (${targets.size} capítulos/páginas)."
        }
        enqueueOrStart(
            task = QueuedAudioTask.DownloadChapters(
                bookId = bookId,
                bookTitle = bookTitle,
                targets = targets,
                skipExisting = downloadMode == OfflineAudioDownloadMode.ORIGINAL && !forceOverwrite && targets.size > 1,
                forceOverwrite = forceOverwrite,
                downloadMode = downloadMode,
                snippetOverridesByChapterId = snippetOverridesByChapterId,
                translationLangHint = translationLangHint
            ),
            initialState = BatchDownloadState(
                isDownloading = true,
                completedCount = 0,
                totalCount = targets.size,
                currentChapterTitle = targets.first().title,
                downloadingBookId = bookId.takeIf { it.isNotBlank() },
                downloadingBookTitle = bookTitle,
                downloadingChapterId = targets.first().id
            ),
            startedMessage = label
        )
    }

    suspend fun deleteChaptersOfflineAudio(
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val targets = chapterIndices.distinct().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        var deletedCount = 0
        var freedBytes = 0L
        targets.forEach { ch ->
            val path = dao.getChapterById(ch.id)?.audioFilePath ?: ch.audioFilePath
            if (!path.isNullOrBlank()) {
                freedBytes += OfflineAudioMetadataStore.deleteAudioAndSidecars(path)
                dao.updateChapterAudio(ch.id, null, null)
                deletedCount++
            }
        }
        deletedCount to freedBytes
    }

    suspend fun deleteBookOfflineAudio(bookId: String): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val refs = dao.getAllOfflineAudioRefs().filter { it.bookId == bookId }
        var deletedCount = 0
        var freedBytes = 0L
        refs.forEach { ref ->
            freedBytes += OfflineAudioMetadataStore.deleteAudioAndSidecars(ref.audioFilePath)
            deletedCount++
        }
        dao.clearAudioForBook(bookId)
        deletedCount to freedBytes
    }

    suspend fun deleteAllOfflineAudio(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val refs = dao.getAllOfflineAudioRefs()
        var deletedCount = 0
        var freedBytes = 0L
        refs.forEach { ref ->
            freedBytes += OfflineAudioMetadataStore.deleteAudioAndSidecars(ref.audioFilePath)
            deletedCount++
        }
        dao.clearAllChapterAudio()
        val audioDir = File(appContext.filesDir, "audiobooks")
        if (audioDir.exists() && audioDir.isDirectory) {
            audioDir.listFiles()?.forEach { f ->
                if (f.isFile && (
                        f.name.endsWith(".wav") ||
                        f.name.endsWith(".m4a") ||
                        f.name.endsWith(".mp3") ||
                        f.name.endsWith(".meta.json") ||
                        f.name.endsWith(".voice.txt")
                    )
                ) {
                    val len = f.length().coerceAtLeast(0L)
                    if (runCatching { f.delete() }.getOrDefault(false)) {
                        freedBytes += len
                    }
                }
            }
        }
        deletedCount to freedBytes
    }

    suspend fun purgeExpiredOfflineAudio(
        retentionDays: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (retentionDays <= 0) return@withContext 0 to 0L
        val refs = dao.getAllOfflineAudioRefs()
        var deletedCount = 0
        var freedBytes = 0L
        val activePaths = HashSet<String>()
        refs.forEach { ref ->
            val path = ref.audioFilePath ?: return@forEach
            val file = File(path)
            if (!file.exists() || file.length() <= 44L) {
                freedBytes += OfflineAudioMetadataStore.deleteAudioAndSidecars(path)
                dao.updateChapterAudio(ref.id, null, null)
                deletedCount++
                return@forEach
            }
            val meta = OfflineAudioMetadataStore.readMeta(ref.id, path)
            val downloadedAtMs = meta?.downloadedAtMs?.takeIf { it > 0L } ?: file.lastModified()
            if (OfflineAudioMetadataStore.isExpired(downloadedAtMs, retentionDays, nowMs)) {
                freedBytes += OfflineAudioMetadataStore.deleteAudioAndSidecars(path)
                dao.updateChapterAudio(ref.id, null, null)
                deletedCount++
            } else {
                activePaths.add(file.absolutePath)
            }
        }
        val audioDir = File(appContext.filesDir, "audiobooks")
        if (audioDir.exists() && audioDir.isDirectory) {
            audioDir.listFiles()?.forEach { f ->
                if (f.isFile &&
                    (f.name.endsWith(".wav") || f.name.endsWith(".m4a") || f.name.endsWith(".mp3")) &&
                    f.absolutePath !in activePaths
                ) {
                    if (OfflineAudioMetadataStore.isExpired(f.lastModified(), retentionDays, nowMs)) {
                        freedBytes += OfflineAudioMetadataStore.deleteAudioAndSidecars(f.absolutePath)
                    }
                }
            }
        }
        deletedCount to freedBytes
    }

    fun exportAudioChaptersToUri(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>,
        format: AudioExportFormat,
        destinationUri: Uri,
        downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL,
        snippetOverridesByChapterId: Map<String, Pair<String, Boolean>> = emptyMap(),
        translationLangHint: String? = null
    ) {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return
        val modeSuffix = if (downloadMode == OfflineAudioDownloadMode.ORIGINAL) "" else " (${downloadMode.shortLabel})"
        enqueueOrStart(
            task = QueuedAudioTask.ExportToUri(
                book = book,
                targets = targets,
                format = format,
                destinationUri = destinationUri,
                downloadMode = downloadMode,
                snippetOverridesByChapterId = snippetOverridesByChapterId,
                translationLangHint = translationLangHint
            ),
            initialState = BatchDownloadState(
                isDownloading = true,
                completedCount = 0,
                totalCount = targets.size,
                currentChapterTitle = "Preparando ${format.extension.uppercase()}$modeSuffix: ${targets.first().title}",
                downloadingBookId = book.id,
                downloadingBookTitle = book.title,
                downloadingChapterId = targets.first().id
            ),
            startedMessage = "Exportação$modeSuffix em ${format.extension.uppercase()} iniciada em segundo plano."
        )
    }

    fun exportAudioChaptersToTreeUri(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>,
        format: AudioExportFormat,
        treeUri: Uri,
        downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL,
        snippetOverridesByChapterId: Map<String, Pair<String, Boolean>> = emptyMap(),
        translationLangHint: String? = null
    ) {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return
        val modeSuffix = if (downloadMode == OfflineAudioDownloadMode.ORIGINAL) "" else " (${downloadMode.shortLabel})"
        enqueueOrStart(
            task = QueuedAudioTask.ExportToTreeUri(
                book = book,
                targets = targets,
                format = format,
                treeUri = treeUri,
                downloadMode = downloadMode,
                snippetOverridesByChapterId = snippetOverridesByChapterId,
                translationLangHint = translationLangHint
            ),
            initialState = BatchDownloadState(
                isDownloading = true,
                completedCount = 0,
                totalCount = targets.size,
                currentChapterTitle = "Preparando ${format.extension.uppercase()}$modeSuffix: ${targets.first().title}",
                downloadingBookId = book.id,
                downloadingBookTitle = book.title,
                downloadingChapterId = targets.first().id
            ),
            startedMessage = "Exportação$modeSuffix de ${targets.size} arquivos ${format.extension.uppercase()} iniciada."
        )
    }

    private fun enqueueOrStart(
        task: QueuedAudioTask,
        initialState: BatchDownloadState,
        startedMessage: String
    ) {
        var queuedPosition = 0
        var shouldStart = false
        synchronized(queueLock) {
            if (isQueueRunning) {
                pendingQueue.addLast(task)
                queuedPosition = pendingQueue.size
            } else {
                isQueueRunning = true
                shouldStart = true
            }
        }
        if (!shouldStart) {
            publishState()
            DownloadNotificationBridge.downloadScope.launch {
                val suffix = if (queuedPosition == 1) "1 item na fila" else "$queuedPosition itens na fila"
                emitMessage("Adicionado à fila de downloads ($suffix).")
            }
            return
        }

        // Clear stale cancel banner and reflect active download synchronously before IO starts.
        lastCancelledMessage = null
        updateAudioState(initialState)
        DownloadNotificationBridge.downloadScope.launch { emitMessage(startedMessage) }
        launchAudioTask(task)
    }

    private fun launchAudioTask(task: QueuedAudioTask) {
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token
        val job = DownloadNotificationBridge.downloadScope.launch {
            var currentTask: QueuedAudioTask? = task
            try {
                while (currentTask != null && activeToken == token) {
                    when (val t = currentTask) {
                        is QueuedAudioTask.DownloadChapters -> runDownloadChapters(token, t)
                        is QueuedAudioTask.ExportToUri -> runExportToUri(token, t)
                        is QueuedAudioTask.ExportToTreeUri -> runExportToTreeUri(token, t)
                    }
                    currentTask = synchronized(queueLock) {
                        if (activeToken != token) {
                            isQueueRunning = false
                            null
                        } else {
                            val next = pendingQueue.pollFirst()
                            if (next == null) isQueueRunning = false
                            next
                        }
                    }
                    publishState()
                }
            } finally {
                if (activeToken == token) {
                    synchronized(queueLock) { isQueueRunning = false }
                    activeJob = null
                    audioState = BatchDownloadState()
                    publishState()
                    activeNotifTaskId?.let { DownloadNotificationBridge.completeTask(appContext, it) }
                    activeNotifTaskId = null
                    ttsManager.releaseBackgroundDownloadEngine()
                }
            }
        }
        if (activeToken == token) {
            activeJob = job
        }
    }

    private suspend fun persistChapterAudio(chapterId: String, audioPath: String, timingsJson: String) {
        withContext(Dispatchers.IO) {
            dao.updateChapterAudio(chapterId, audioPath, timingsJson)
        }
        runCatching { onChapterAudioUpdated(chapterId, audioPath, timingsJson) }
    }

    private suspend fun synthesizeChapterForDownloadMode(
        chapter: ChapterEntity,
        mode: OfflineAudioDownloadMode,
        snippetOverridesByChapterId: Map<String, Pair<String, Boolean>>,
        translationLangHint: String?,
        onProgress: (Float) -> Unit
    ): Result<Pair<String, String>> {
        val mediaRanges = parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
            .map { it.anchorCharStart..it.anchorCharEnd }
        val resolvedLang = chapter.translatedLanguage?.takeIf { it.isNotBlank() } ?: translationLangHint
        val stem = buildOfflineAudioStem(chapter.id, mode, resolvedLang)
        return when (mode) {
            OfflineAudioDownloadMode.ORIGINAL -> ttsManager.downloadChapterAudiobook(
                chapterId = chapter.id,
                chapterText = chapter.contentText,
                mediaRanges = mediaRanges,
                onProgress = onProgress
            )
            OfflineAudioDownloadMode.TRANSLATION -> {
                val transText = chapter.translatedText?.trim().orEmpty()
                if (transText.isBlank()) {
                    Result.failure(IllegalStateException("Capítulo '${chapter.title}' ainda não foi traduzido."))
                } else {
                    ttsManager.downloadChapterAudiobook(
                        chapterId = chapter.id,
                        chapterText = transText,
                        mediaRanges = emptyList(),
                        onProgress = onProgress,
                        forTranslation = false,
                        outputFileStemOverride = stem
                    )
                }
            }
            OfflineAudioDownloadMode.BILINGUAL -> {
                val transText = chapter.translatedText?.trim().orEmpty()
                if (transText.isBlank()) {
                    Result.failure(IllegalStateException("Capítulo '${chapter.title}' ainda não foi traduzido para áudio bilíngue."))
                } else {
                    ttsManager.downloadChapterAudiobook(
                        chapterId = chapter.id,
                        chapterText = chapter.contentText,
                        mediaRanges = mediaRanges,
                        onProgress = onProgress,
                        forTranslation = false,
                        outputFileStemOverride = stem,
                        bilingualPairedText = transText
                    )
                }
            }
            OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET -> {
                val snippetPair = snippetOverridesByChapterId[chapter.id]
                if (snippetPair == null || snippetPair.first.isBlank()) {
                    Result.failure(
                        IllegalStateException("Nenhum trecho em destaque ou repetição encontrado em '${chapter.title}'.")
                    )
                } else {
                    ttsManager.downloadChapterAudiobook(
                        chapterId = chapter.id,
                        chapterText = snippetPair.first,
                        mediaRanges = emptyList(),
                        onProgress = onProgress,
                        forTranslation = snippetPair.second,
                        outputFileStemOverride = stem
                    )
                }
            }
        }
    }

    private suspend fun runDownloadChapters(token: Long, task: QueuedAudioTask.DownloadChapters) {
        val bookId = task.bookId
        val bookTitle = task.bookTitle
        val targets = task.targets
        val mode = task.downloadMode
        val isPrimaryOffline = mode == OfflineAudioDownloadMode.ORIGINAL
        val overallTotal = maxOf(task.overallTotal, task.initialCompletedOffset + targets.size, 1)
        val taskId = "audio_batch:${bookId.ifBlank { "book" }}_$token"
        activeNotifTaskId = taskId
        val modeTag = if (isPrimaryOffline) "" else " (${mode.shortLabel})"
        val notifTitle = if (bookTitle.isNotBlank()) "Áudio$modeTag: $bookTitle" else "Baixando audiolivro$modeTag"

        val remainingIndices = targets.map { it.chapterIndex }.toMutableList()
        var completedOverall = task.initialCompletedOffset.coerceAtLeast(0)
        var successCount = 0
        var skippedCount = 0
        var failedCount = 0
        var firstError: String? = null

        fun persistProgressCheckpoint() {
            if (!isPrimaryOffline || bookId.isBlank()) return
            if (remainingIndices.isEmpty()) {
                clearPausedTask()
            } else {
                savePausedTask(
                    ResumableBatchChapterTask(
                        bookId = bookId,
                        bookTitle = bookTitle,
                        remainingChapterIndices = remainingIndices.toList(),
                        completedChapters = completedOverall.coerceIn(0, overallTotal - remainingIndices.size),
                        totalChapters = overallTotal,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }
        }

        if (isPrimaryOffline && (targets.size > 1 || task.initialCompletedOffset > 0)) {
            persistProgressCheckpoint()
        }

        try {
            for ((idx, ch) in targets.withIndex()) {
                if (activeToken != token) return
                if (isPrimaryOffline && task.skipExisting && !task.forceOverwrite) {
                    val freshPath = withContext(Dispatchers.IO) {
                        dao.getChapterById(ch.id)?.audioFilePath
                    } ?: ch.audioFilePath
                    val alreadyValid = !freshPath.isNullOrBlank() &&
                        AudioExportEngine.isValidAudioFile(File(freshPath)) &&
                        ttsManager.isOfflineAudioMatchingCurrentVoice(freshPath)
                    if (alreadyValid) {
                        skippedCount++
                        completedOverall++
                        remainingIndices.remove(ch.chapterIndex)
                        if (targets.size > 1 || task.initialCompletedOffset > 0) {
                            persistProgressCheckpoint()
                        }
                        continue
                    }
                }

                val shownCompleted = completedOverall.coerceIn(0, overallTotal)
                val shownNum = (shownCompleted + 1).coerceAtMost(overallTotal)
                updateAudioState(
                    BatchDownloadState(
                        isDownloading = true,
                        completedCount = shownCompleted,
                        totalCount = overallTotal,
                        currentChapterTitle = "${ch.title}$modeTag",
                        downloadingBookId = bookId.takeIf { it.isNotBlank() },
                        downloadingBookTitle = bookTitle,
                        downloadingChapterId = ch.id
                    )
                )
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = notifTitle,
                    detail = "${ch.title} ($shownNum/$overallTotal)",
                    progress = shownCompleted.toFloat() / overallTotal.toFloat(),
                    forceNotify = idx == 0,
                    onCancel = { cancelAll() }
                )
                val res = synthesizeChapterForDownloadMode(
                    chapter = ch,
                    mode = mode,
                    snippetOverridesByChapterId = task.snippetOverridesByChapterId,
                    translationLangHint = task.translationLangHint,
                    onProgress = { segFrac ->
                        if (activeToken == token) {
                            val overall = ((shownCompleted + segFrac.coerceIn(0f, 1f)) / overallTotal.toFloat())
                                .coerceIn(0f, 1f)
                            val pct = (overall * 100f).roundToInt()
                            DownloadNotificationBridge.updateTask(
                                context = appContext,
                                taskId = taskId,
                                title = notifTitle,
                                detail = "${ch.title} ($shownNum/$overallTotal) • $pct%",
                                progress = overall,
                                onCancel = { cancelAll() }
                            )
                        }
                    }
                )
                res.onSuccess { (audioPath, timingsJson) ->
                    val audioFile = File(audioPath)
                    if (!AudioExportEngine.isValidAudioFile(audioFile)) {
                        failedCount++
                        if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                    } else {
                        if (isPrimaryOffline) {
                            persistChapterAudio(ch.id, audioPath, timingsJson)
                        }
                        successCount++
                        completedOverall++
                        remainingIndices.remove(ch.chapterIndex)
                        if (isPrimaryOffline && (targets.size > 1 || task.initialCompletedOffset > 0)) {
                            persistProgressCheckpoint()
                        }
                    }
                }.onFailure { err ->
                    failedCount++
                    if (firstError == null) {
                        firstError = err.localizedMessage ?: "Falha na síntese de '${ch.title}'."
                    }
                }
            }
            if (activeToken == token) {
                if (isPrimaryOffline) {
                    if (remainingIndices.isEmpty()) {
                        clearPausedTask()
                    } else {
                        persistProgressCheckpoint()
                    }
                }
                val doneTotal = successCount + skippedCount
                if (doneTotal > 0) {
                    val baseMsg = when {
                        !isPrimaryOffline && overallTotal == 1 -> "Áudio ${mode.shortLabel} salvo com sucesso!"
                        !isPrimaryOffline -> "$completedOverall de $overallTotal áudios (${mode.shortLabel}) salvos com sucesso!"
                        overallTotal == 1 -> "Áudio offline baixado com destaque sincronizado!"
                        skippedCount > 0 && successCount == 0 -> "Todos os $overallTotal capítulos/páginas já estavam baixados offline!"
                        else -> "$completedOverall de $overallTotal capítulos/páginas prontos para ouvir offline!"
                    }
                    val msg = if (failedCount > 0) {
                        val resumeHint = if (isPrimaryOffline && remainingIndices.isNotEmpty()) " Progresso salvo — toque em Continuar." else ""
                        "$baseMsg $failedCount falharam${firstError?.let { ": $it" } ?: "."}$resumeHint"
                    } else baseMsg
                    DownloadNotificationBridge.completeTask(
                        context = appContext,
                        taskId = taskId,
                        completionTitle = notifTitle,
                        completionDetail = msg
                    )
                    activeNotifTaskId = null
                    emitMessage(msg)
                } else {
                    val resumeHint = if (remainingIndices.isNotEmpty()) " Progresso salvo — toque em Continuar." else ""
                    val errMsg = (firstError ?: "Não foi possível baixar o áudio.") + resumeHint
                    DownloadNotificationBridge.failTask(
                        context = appContext,
                        taskId = taskId,
                        errorTitle = notifTitle,
                        errorDetail = errMsg
                    )
                    activeNotifTaskId = null
                    emitMessage(errMsg)
                }
            }
        } catch (e: CancellationException) {
            val wasDiscarded = token <= discardedUpToToken
            if (!wasDiscarded && remainingIndices.isNotEmpty() && (targets.size > 1 || task.initialCompletedOffset > 0)) {
                persistProgressCheckpoint()
            }
            if (activeNotifTaskId == taskId) {
                if (wasDiscarded) {
                    DownloadNotificationBridge.cancelTask(
                        context = appContext,
                        taskId = taskId,
                        cancelledTitle = "Download cancelado",
                        cancelledDetail = if (bookTitle.isNotBlank()) "Download cancelado: $bookTitle" else "O download de áudio foi cancelado."
                    )
                } else if (remainingIndices.isNotEmpty() && (targets.size > 1 || task.initialCompletedOffset > 0)) {
                    DownloadNotificationBridge.pauseTask(
                        context = appContext,
                        taskId = taskId,
                        pausedTitle = "Download pausado",
                        pausedDetail = "$completedOverall/$overallTotal concluídos. Abra o app para continuar."
                    )
                } else {
                    DownloadNotificationBridge.cancelTask(
                        context = appContext,
                        taskId = taskId,
                        cancelledTitle = "Download cancelado",
                        cancelledDetail = if (bookTitle.isNotBlank()) "Download cancelado: $bookTitle" else "O download de áudio foi cancelado."
                    )
                }
                activeNotifTaskId = null
            }
            throw e
        } catch (t: Throwable) {
            if (remainingIndices.isNotEmpty() && (targets.size > 1 || task.initialCompletedOffset > 0)) {
                persistProgressCheckpoint()
            }
            if (activeToken == token) {
                val hint = if (remainingIndices.isNotEmpty()) " Progresso salvo — toque em Continuar." else ""
                val msg = (t.localizedMessage ?: "Erro no download de áudio.") + hint
                DownloadNotificationBridge.failTask(
                    context = appContext,
                    taskId = taskId,
                    errorTitle = notifTitle,
                    errorDetail = msg
                )
                activeNotifTaskId = null
                emitMessage(msg)
            }
        }
    }

    private suspend fun runExportToUri(token: Long, task: QueuedAudioTask.ExportToUri) {
        val book = task.book
        val targets = task.targets
        val format = task.format
        val destinationUri = task.destinationUri
        val taskId = "audio_export:${book.id}_$token"
        activeNotifTaskId = taskId
        val mode = task.downloadMode
        val isPrimaryOffline = mode == OfflineAudioDownloadMode.ORIGINAL
        val modeTag = if (isPrimaryOffline) "" else " (${mode.shortLabel})"
        val notifTitle = "Exportando ${format.extension.uppercase()}$modeTag: ${book.title}"

        try {
            val wavFiles = mutableListOf<File>()
            var failedCount = 0
            var firstError: String? = null
            targets.forEachIndexed { idx, ch ->
                if (activeToken != token) return
                val existingFile = if (isPrimaryOffline) {
                    val freshPath = withContext(Dispatchers.IO) {
                        dao.getChapterById(ch.id)?.audioFilePath
                    } ?: ch.audioFilePath
                    freshPath?.let { File(it) }?.takeIf { AudioExportEngine.isValidAudioFile(it) }
                } else {
                    null
                }
                if (existingFile != null) {
                    wavFiles.add(existingFile)
                } else {
                    updateAudioState(
                        BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando$modeTag: ${ch.title}",
                            downloadingBookId = book.id,
                            downloadingBookTitle = book.title,
                            downloadingChapterId = ch.id
                        )
                    )
                    DownloadNotificationBridge.updateTask(
                        context = appContext,
                        taskId = taskId,
                        title = notifTitle,
                        detail = "${ch.title} (${idx + 1}/${targets.size})",
                        progress = (idx.toFloat() / (targets.size + 1).coerceAtLeast(1)),
                        forceNotify = idx == 0,
                        onCancel = { cancelAll() }
                    )
                    val res = synthesizeChapterForDownloadMode(
                        chapter = ch,
                        mode = mode,
                        snippetOverridesByChapterId = task.snippetOverridesByChapterId,
                        translationLangHint = task.translationLangHint,
                        onProgress = { segFrac ->
                            if (activeToken == token) {
                                val overall = ((idx + segFrac.coerceIn(0f, 1f)) / (targets.size + 1).coerceAtLeast(1))
                                    .coerceIn(0f, 0.9f)
                                val pct = (overall * 100f).roundToInt()
                                DownloadNotificationBridge.updateTask(
                                    context = appContext,
                                    taskId = taskId,
                                    title = notifTitle,
                                    detail = "${ch.title} (${idx + 1}/${targets.size}) • $pct%",
                                    progress = overall,
                                    onCancel = { cancelAll() }
                                )
                            }
                        }
                    )
                    res.onSuccess { (audioPath, timingsJson) ->
                        val audioFile = File(audioPath)
                        if (!AudioExportEngine.isValidAudioFile(audioFile)) {
                            failedCount++
                            if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                        } else {
                            if (isPrimaryOffline) {
                                persistChapterAudio(ch.id, audioPath, timingsJson)
                            }
                            wavFiles.add(audioFile)
                        }
                    }.onFailure { err ->
                        failedCount++
                        if (firstError == null) {
                            firstError = err.localizedMessage ?: "Falha na síntese de '${ch.title}'."
                        }
                    }
                }
            }

            if (wavFiles.isEmpty()) {
                if (activeToken == token) {
                    val errMsg = firstError ?: "Não foi possível gerar o áudio para exportação."
                    DownloadNotificationBridge.failTask(
                        context = appContext,
                        taskId = taskId,
                        errorTitle = notifTitle,
                        errorDetail = errMsg
                    )
                    activeNotifTaskId = null
                    emitMessage(errMsg)
                }
                return
            }

            if (activeToken == token) {
                updateAudioState(
                    BatchDownloadState(
                        isDownloading = true,
                        completedCount = targets.size,
                        totalCount = targets.size,
                        currentChapterTitle = "Convertendo para ${format.extension.uppercase()}...",
                        downloadingBookId = book.id,
                        downloadingBookTitle = book.title
                    )
                )
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = notifTitle,
                    detail = "Convertendo para ${format.extension.uppercase()}...",
                    progress = 0.92f,
                    onCancel = { cancelAll() }
                )
            }

            val exportTitle = if (targets.size == 1) {
                "${targets.first().title} • ${book.title}"
            } else {
                book.title
            }
            val exportRes = audioExportEngine.exportWavFilesToUri(
                wavFiles = wavFiles,
                format = format,
                targetUri = destinationUri,
                bookTitle = exportTitle,
                author = book.author
            )
            if (activeToken == token) {
                exportRes.onSuccess {
                    val failSuffix = if (failedCount > 0) {
                        " $failedCount capítulo(s) falharam${firstError?.let { ": $it" } ?: "."}"
                    } else ""
                    val msg = "Áudio exportado em ${format.extension.uppercase()} com sucesso!$failSuffix"
                    DownloadNotificationBridge.completeTask(
                        context = appContext,
                        taskId = taskId,
                        completionTitle = notifTitle,
                        completionDetail = msg
                    )
                    activeNotifTaskId = null
                    emitMessage(msg)
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Falha ao exportar áudio."
                    DownloadNotificationBridge.failTask(
                        context = appContext,
                        taskId = taskId,
                        errorTitle = notifTitle,
                        errorDetail = msg
                    )
                    activeNotifTaskId = null
                    emitMessage(msg)
                }
            }
        } catch (e: CancellationException) {
            if (activeNotifTaskId == taskId) {
                DownloadNotificationBridge.cancelTask(
                    context = appContext,
                    taskId = taskId,
                    cancelledTitle = "Exportação cancelada",
                    cancelledDetail = "Exportação de ${book.title} cancelada."
                )
                activeNotifTaskId = null
            }
            throw e
        }
    }

    private suspend fun runExportToTreeUri(token: Long, task: QueuedAudioTask.ExportToTreeUri) {
        val book = task.book
        val targets = task.targets
        val format = task.format
        val treeUri = task.treeUri
        val taskId = "audio_folder:${book.id}_$token"
        activeNotifTaskId = taskId
        val mode = task.downloadMode
        val isPrimaryOffline = mode == OfflineAudioDownloadMode.ORIGINAL
        val modeTag = if (isPrimaryOffline) "" else " (${mode.shortLabel})"
        val notifTitle = "Salvando ${format.extension.uppercase()}$modeTag: ${book.title}"

        try {
            val chapterWavPairs = mutableListOf<Triple<Int, String, File>>()
            var failedCount = 0
            var firstError: String? = null
            targets.forEachIndexed { idx, ch ->
                if (activeToken != token) return
                val existingFile = if (isPrimaryOffline) {
                    val freshPath = withContext(Dispatchers.IO) {
                        dao.getChapterById(ch.id)?.audioFilePath
                    } ?: ch.audioFilePath
                    freshPath?.let { File(it) }?.takeIf { AudioExportEngine.isValidAudioFile(it) }
                } else {
                    null
                }
                if (existingFile != null) {
                    chapterWavPairs.add(Triple(ch.chapterIndex, ch.title, existingFile))
                } else {
                    updateAudioState(
                        BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando$modeTag: ${ch.title}",
                            downloadingBookId = book.id,
                            downloadingBookTitle = book.title,
                            downloadingChapterId = ch.id
                        )
                    )
                    DownloadNotificationBridge.updateTask(
                        context = appContext,
                        taskId = taskId,
                        title = notifTitle,
                        detail = "${ch.title} (${idx + 1}/${targets.size})",
                        progress = (idx.toFloat() / (targets.size * 2).coerceAtLeast(1)),
                        forceNotify = idx == 0,
                        onCancel = { cancelAll() }
                    )
                    val res = synthesizeChapterForDownloadMode(
                        chapter = ch,
                        mode = mode,
                        snippetOverridesByChapterId = task.snippetOverridesByChapterId,
                        translationLangHint = task.translationLangHint,
                        onProgress = { segFrac ->
                            if (activeToken == token) {
                                val overall = ((idx + segFrac.coerceIn(0f, 1f)) / (targets.size * 2).coerceAtLeast(1))
                                    .coerceIn(0f, 0.5f)
                                val pct = (overall * 100f).roundToInt()
                                DownloadNotificationBridge.updateTask(
                                    context = appContext,
                                    taskId = taskId,
                                    title = notifTitle,
                                    detail = "${ch.title} (${idx + 1}/${targets.size}) • $pct%",
                                    progress = overall,
                                    onCancel = { cancelAll() }
                                )
                            }
                        }
                    )
                    res.onSuccess { (audioPath, timingsJson) ->
                        val audioFile = File(audioPath)
                        if (!AudioExportEngine.isValidAudioFile(audioFile)) {
                            failedCount++
                            if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                        } else {
                            if (isPrimaryOffline) {
                                persistChapterAudio(ch.id, audioPath, timingsJson)
                            }
                            val titleWithMode = if (isPrimaryOffline) ch.title else "${ch.title} (${mode.shortLabel})"
                            chapterWavPairs.add(Triple(ch.chapterIndex, titleWithMode, audioFile))
                        }
                    }.onFailure { err ->
                        failedCount++
                        if (firstError == null) {
                            firstError = err.localizedMessage ?: "Falha na síntese de '${ch.title}'."
                        }
                    }
                }
            }

            if (chapterWavPairs.isEmpty()) {
                if (activeToken == token) {
                    val errMsg = firstError ?: "Nenhum áudio pôde ser sintetizado."
                    DownloadNotificationBridge.failTask(
                        context = appContext,
                        taskId = taskId,
                        errorTitle = notifTitle,
                        errorDetail = errMsg
                    )
                    activeNotifTaskId = null
                    emitMessage(errMsg)
                }
                return
            }

            val res = audioExportEngine.exportChaptersIndividuallyToTree(
                chapters = chapterWavPairs,
                format = format,
                treeUri = treeUri,
                bookTitle = book.title,
                author = book.author,
                onProgress = { done, total, chTitle ->
                    if (activeToken == token) {
                        updateAudioState(
                            BatchDownloadState(
                                isDownloading = true,
                                completedCount = done,
                                totalCount = total,
                                currentChapterTitle = if (chTitle.isNotBlank()) "Salvando: $chTitle" else "Finalizando...",
                                downloadingBookId = book.id,
                                downloadingBookTitle = book.title
                            )
                        )
                        DownloadNotificationBridge.updateTask(
                            context = appContext,
                            taskId = taskId,
                            title = notifTitle,
                            detail = if (chTitle.isNotBlank()) "Salvando: $chTitle ($done/$total)" else "Finalizando...",
                            progress = 0.5f + 0.5f * (done.toFloat() / total.coerceAtLeast(1)),
                            onCancel = { cancelAll() }
                        )
                    }
                }
            )
            if (activeToken == token) {
                res.onSuccess { count ->
                    val failSuffix = if (failedCount > 0) {
                        " $failedCount capítulo(s) falharam${firstError?.let { ": $it" } ?: "."}"
                    } else ""
                    val msg = "$count capítulo(s) salvos em ${format.extension.uppercase()} com o título de cada capítulo!$failSuffix"
                    DownloadNotificationBridge.completeTask(
                        context = appContext,
                        taskId = taskId,
                        completionTitle = notifTitle,
                        completionDetail = msg
                    )
                    activeNotifTaskId = null
                    emitMessage(msg)
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Falha ao exportar capítulos para a pasta."
                    DownloadNotificationBridge.failTask(
                        context = appContext,
                        taskId = taskId,
                        errorTitle = notifTitle,
                        errorDetail = msg
                    )
                    activeNotifTaskId = null
                    emitMessage(msg)
                }
            }
        } catch (e: CancellationException) {
            if (activeNotifTaskId == taskId) {
                DownloadNotificationBridge.cancelTask(
                    context = appContext,
                    taskId = taskId,
                    cancelledTitle = "Exportação cancelada",
                    cancelledDetail = "Exportação de ${book.title} cancelada."
                )
                activeNotifTaskId = null
            }
            throw e
        }
    }

    companion object {
        private const val PREFS_NAME = "glowreader_batch_downloads"
        private const val KEY_PAUSED_CHAPTERS = "paused_chapters_task"
    }
}
