package com.example.ui

import android.content.Context
import android.net.Uri
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.ReaderDao
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.engine.AudioExportEngine
import com.example.engine.AudioExportFormat
import com.example.engine.DownloadNotificationBridge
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
            val targets: List<ChapterEntity>
        ) : QueuedAudioTask()

        data class ExportToUri(
            val book: BookEntity,
            val targets: List<ChapterEntity>,
            val format: AudioExportFormat,
            val destinationUri: Uri
        ) : QueuedAudioTask()

        data class ExportToTreeUri(
            val book: BookEntity,
            val targets: List<ChapterEntity>,
            val format: AudioExportFormat,
            val treeUri: Uri
        ) : QueuedAudioTask()
    }

    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedAudioTask>()
    private var isQueueRunning = false

    private val _state = MutableStateFlow(BatchDownloadState())
    val state: StateFlow<BatchDownloadState> = _state.asStateFlow()

    private val jobTokenCounter = AtomicLong(0L)
    @Volatile
    private var activeToken: Long = 0L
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

    private fun publishState() {
        val queued = synchronized(queueLock) { pendingQueue.size }
        val ext = externalState
        val audio = audioState
        _state.value = when {
            audio.isDownloading -> audio.copy(queuedCount = queued)
            ext != null && ext.isDownloading -> ext.copy(queuedCount = queued)
            else -> BatchDownloadState(queuedCount = queued)
        }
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
        activeNotifTaskId?.let { DownloadNotificationBridge.completeTask(appContext, it) }
        activeNotifTaskId = null
        audioState = BatchDownloadState()
        _state.value = BatchDownloadState()
        DownloadNotificationBridge.downloadScope.launch {
            ttsManager.releaseBackgroundDownloadEngine()
        }
    }

    fun downloadChaptersAudio(
        bookId: String,
        bookTitle: String,
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>
    ) {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return
        val label = if (targets.size == 1) {
            "Download iniciado: ${targets.first().title}"
        } else {
            "Download iniciado (${targets.size} capítulos/páginas)."
        }
        enqueueOrStart(
            task = QueuedAudioTask.DownloadChapters(bookId, bookTitle, targets),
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

    fun exportAudioChaptersToUri(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>,
        format: AudioExportFormat,
        destinationUri: Uri
    ) {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return
        enqueueOrStart(
            task = QueuedAudioTask.ExportToUri(book, targets, format, destinationUri),
            initialState = BatchDownloadState(
                isDownloading = true,
                completedCount = 0,
                totalCount = targets.size,
                currentChapterTitle = "Preparando ${format.extension.uppercase()}: ${targets.first().title}",
                downloadingBookId = book.id,
                downloadingBookTitle = book.title,
                downloadingChapterId = targets.first().id
            ),
            startedMessage = "Exportação em ${format.extension.uppercase()} iniciada em segundo plano."
        )
    }

    fun exportAudioChaptersToTreeUri(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>,
        format: AudioExportFormat,
        treeUri: Uri
    ) {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return
        enqueueOrStart(
            task = QueuedAudioTask.ExportToTreeUri(book, targets, format, treeUri),
            initialState = BatchDownloadState(
                isDownloading = true,
                completedCount = 0,
                totalCount = targets.size,
                currentChapterTitle = "Preparando ${format.extension.uppercase()}: ${targets.first().title}",
                downloadingBookId = book.id,
                downloadingBookTitle = book.title,
                downloadingChapterId = targets.first().id
            ),
            startedMessage = "Exportação de ${targets.size} arquivos ${format.extension.uppercase()} iniciada."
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

        // Reflect active download synchronously on the calling frame before IO starts.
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

    private suspend fun runDownloadChapters(token: Long, task: QueuedAudioTask.DownloadChapters) {
        val bookId = task.bookId
        val bookTitle = task.bookTitle
        val targets = task.targets
        val taskId = "audio_batch:${bookId.ifBlank { "book" }}_$token"
        activeNotifTaskId = taskId
        val notifTitle = if (bookTitle.isNotBlank()) "Áudio: $bookTitle" else "Baixando audiolivro"

        var successCount = 0
        var failedCount = 0
        var firstError: String? = null
        try {
            targets.forEachIndexed { idx, ch ->
                if (activeToken != token) return
                updateAudioState(
                    BatchDownloadState(
                        isDownloading = true,
                        completedCount = idx,
                        totalCount = targets.size,
                        currentChapterTitle = ch.title,
                        downloadingBookId = bookId.takeIf { it.isNotBlank() },
                        downloadingBookTitle = bookTitle,
                        downloadingChapterId = ch.id
                    )
                )
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = notifTitle,
                    detail = "${ch.title} (${idx + 1}/${targets.size})",
                    progress = idx.toFloat() / targets.size.coerceAtLeast(1),
                    forceNotify = idx == 0,
                    onCancel = { cancelAll() }
                )
                val mediaRanges = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                    .map { it.anchorCharStart..it.anchorCharEnd }
                val res = ttsManager.downloadChapterAudiobook(
                    chapterId = ch.id,
                    chapterText = ch.contentText,
                    mediaRanges = mediaRanges,
                    onProgress = { segFrac ->
                        if (activeToken == token) {
                            val overall = ((idx + segFrac.coerceIn(0f, 1f)) / targets.size.coerceAtLeast(1))
                                .coerceIn(0f, 1f)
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
                    if (!AudioExportEngine.isValidWavFile(audioFile)) {
                        failedCount++
                        if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                    } else {
                        persistChapterAudio(ch.id, audioPath, timingsJson)
                        successCount++
                    }
                }.onFailure { err ->
                    failedCount++
                    if (firstError == null) {
                        firstError = err.localizedMessage ?: "Falha na síntese de '${ch.title}'."
                    }
                }
            }
            if (activeToken == token) {
                if (successCount > 0) {
                    val baseMsg = if (targets.size == 1) {
                        "Áudio offline baixado com destaque sincronizado!"
                    } else {
                        "$successCount de ${targets.size} capítulos/páginas baixados para ouvir offline!"
                    }
                    val msg = if (failedCount > 0) {
                        "$baseMsg $failedCount falharam${firstError?.let { ": $it" } ?: "."}"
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
                    val errMsg = firstError ?: "Não foi possível baixar o áudio."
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
            if (activeNotifTaskId == taskId) {
                DownloadNotificationBridge.completeTask(appContext, taskId)
                activeNotifTaskId = null
            }
            throw e
        } catch (t: Throwable) {
            if (activeToken == token) {
                DownloadNotificationBridge.failTask(
                    context = appContext,
                    taskId = taskId,
                    errorTitle = notifTitle,
                    errorDetail = t.localizedMessage ?: "Erro no download de áudio."
                )
                activeNotifTaskId = null
                emitMessage(t.localizedMessage ?: "Erro no download de áudio.")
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
        val notifTitle = "Exportando ${format.extension.uppercase()}: ${book.title}"

        try {
            val wavFiles = mutableListOf<File>()
            var failedCount = 0
            var firstError: String? = null
            targets.forEachIndexed { idx, ch ->
                if (activeToken != token) return
                val freshPath = withContext(Dispatchers.IO) {
                    dao.getChapterById(ch.id)?.audioFilePath
                } ?: ch.audioFilePath
                val existingFile = freshPath?.let { File(it) }?.takeIf { AudioExportEngine.isValidWavFile(it) }
                if (existingFile != null) {
                    wavFiles.add(existingFile)
                } else {
                    updateAudioState(
                        BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando: ${ch.title}",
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
                    val mediaRanges = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                        .map { it.anchorCharStart..it.anchorCharEnd }
                    val res = ttsManager.downloadChapterAudiobook(
                        chapterId = ch.id,
                        chapterText = ch.contentText,
                        mediaRanges = mediaRanges,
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
                        if (!AudioExportEngine.isValidWavFile(audioFile)) {
                            failedCount++
                            if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                        } else {
                            persistChapterAudio(ch.id, audioPath, timingsJson)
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
                DownloadNotificationBridge.completeTask(appContext, taskId)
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
        val notifTitle = "Salvando ${format.extension.uppercase()}: ${book.title}"

        try {
            val chapterWavPairs = mutableListOf<Triple<Int, String, File>>()
            var failedCount = 0
            var firstError: String? = null
            targets.forEachIndexed { idx, ch ->
                if (activeToken != token) return
                val freshPath = withContext(Dispatchers.IO) {
                    dao.getChapterById(ch.id)?.audioFilePath
                } ?: ch.audioFilePath
                val existingFile = freshPath?.let { File(it) }?.takeIf { AudioExportEngine.isValidWavFile(it) }
                if (existingFile != null) {
                    chapterWavPairs.add(Triple(ch.chapterIndex, ch.title, existingFile))
                } else {
                    updateAudioState(
                        BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando: ${ch.title}",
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
                    val mediaRanges = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                        .map { it.anchorCharStart..it.anchorCharEnd }
                    val res = ttsManager.downloadChapterAudiobook(
                        chapterId = ch.id,
                        chapterText = ch.contentText,
                        mediaRanges = mediaRanges,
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
                        if (!AudioExportEngine.isValidWavFile(audioFile)) {
                            failedCount++
                            if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                        } else {
                            persistChapterAudio(ch.id, audioPath, timingsJson)
                            chapterWavPairs.add(Triple(ch.chapterIndex, ch.title, audioFile))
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
                DownloadNotificationBridge.completeTask(appContext, taskId)
                activeNotifTaskId = null
            }
            throw e
        }
    }
}
