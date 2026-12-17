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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Coordinates batch offline audio synthesis, single-file audio export, per-chapter folder export,
 * and shared BatchDownloadState token ownership on an app-wide background scope with notification progress.
 */
internal class BatchAudioExportCoordinator(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val dao: ReaderDao,
    private val ttsManager: TtsAudiobookManager,
    private val audioExportEngine: AudioExportEngine,
    private val emitMessage: suspend (String) -> Unit
) {
    private val _state = MutableStateFlow(BatchDownloadState())
    val state: StateFlow<BatchDownloadState> = _state.asStateFlow()

    private val jobTokenCounter = AtomicLong(0L)
    @Volatile
    private var activeToken: Long = 0L
    @Volatile
    private var activeJob: Job? = null
    @Volatile
    private var activeNotifTaskId: String? = null

    fun beginExternalTask(initialState: BatchDownloadState): Long {
        activeJob?.cancel()
        activeNotifTaskId?.let { DownloadNotificationBridge.completeTask(appContext, it) }
        activeNotifTaskId = null
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token
        _state.value = initialState
        return token
    }

    fun attachExternalJob(token: Long, job: Job) {
        if (activeToken == token) {
            activeJob = job
        }
    }

    fun updateExternalTaskIfActive(token: Long, nextState: BatchDownloadState) {
        if (activeToken == token) {
            _state.value = nextState
        }
    }

    fun finishExternalTask(token: Long) {
        if (activeToken == token) {
            activeJob = null
            _state.value = BatchDownloadState()
        }
    }

    fun cancelAll() {
        jobTokenCounter.incrementAndGet()
        activeToken = 0L
        activeJob?.cancel()
        activeJob = null
        activeNotifTaskId?.let { DownloadNotificationBridge.completeTask(appContext, it) }
        activeNotifTaskId = null
        _state.value = BatchDownloadState()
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

        activeJob?.cancel()
        activeNotifTaskId?.let { DownloadNotificationBridge.completeTask(appContext, it) }
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token
        val taskId = "audio_batch:${bookId.ifBlank { "book" }}"
        activeNotifTaskId = taskId
        val notifTitle = if (bookTitle.isNotBlank()) "Áudio: $bookTitle" else "Baixando audiolivro"

        val job = DownloadNotificationBridge.downloadScope.launch {
            var successCount = 0
            var failedCount = 0
            var firstError: String? = null
            try {
                targets.forEachIndexed { idx, ch ->
                    if (activeToken != token) return@launch
                    _state.value = BatchDownloadState(
                        isDownloading = true,
                        completedCount = idx,
                        totalCount = targets.size,
                        currentChapterTitle = ch.title,
                        downloadingBookId = bookId.takeIf { it.isNotBlank() },
                        downloadingBookTitle = bookTitle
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
                            withContext(Dispatchers.IO) {
                                dao.upsertChapter(
                                    ch.copy(
                                        audioFilePath = audioPath,
                                        wordTimingsJson = timingsJson
                                    )
                                )
                            }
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
                            "Áudio offline do capítulo baixado com destaque sincronizado!"
                        } else {
                            "$successCount de ${targets.size} capítulos baixados para ouvir offline!"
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
            } finally {
                if (activeToken == token) {
                    activeJob = null
                    _state.value = BatchDownloadState()
                    if (activeNotifTaskId == taskId) {
                        DownloadNotificationBridge.completeTask(appContext, taskId)
                        activeNotifTaskId = null
                    }
                }
            }
        }
        if (activeToken == token) {
            activeJob = job
        }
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

        activeJob?.cancel()
        activeNotifTaskId?.let { DownloadNotificationBridge.completeTask(appContext, it) }
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token
        val taskId = "audio_export:${book.id}"
        activeNotifTaskId = taskId
        val notifTitle = "Exportando ${format.extension.uppercase()}: ${book.title}"

        val job = DownloadNotificationBridge.downloadScope.launch {
            try {
                val wavFiles = mutableListOf<File>()
                var failedCount = 0
                var firstError: String? = null
                targets.forEachIndexed { idx, ch ->
                    if (activeToken != token) return@launch
                    val existingFile = ch.audioFilePath?.let { File(it) }?.takeIf { AudioExportEngine.isValidWavFile(it) }
                    if (existingFile != null) {
                        wavFiles.add(existingFile)
                    } else {
                        _state.value = BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando: ${ch.title}",
                            downloadingBookId = book.id,
                            downloadingBookTitle = book.title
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
                        val res = ttsManager.downloadChapterAudiobook(ch.id, ch.contentText, mediaRanges)
                        res.onSuccess { (audioPath, timingsJson) ->
                            val audioFile = File(audioPath)
                            if (!AudioExportEngine.isValidWavFile(audioFile)) {
                                failedCount++
                                if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                            } else {
                                withContext(Dispatchers.IO) {
                                    dao.upsertChapter(ch.copy(audioFilePath = audioPath, wordTimingsJson = timingsJson))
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
                    return@launch
                }

                if (activeToken == token) {
                    _state.value = BatchDownloadState(
                        isDownloading = true,
                        completedCount = targets.size,
                        totalCount = targets.size,
                        currentChapterTitle = "Convertendo para ${format.extension.uppercase()}...",
                        downloadingBookId = book.id,
                        downloadingBookTitle = book.title
                    )
                    DownloadNotificationBridge.updateTask(
                        context = appContext,
                        taskId = taskId,
                        title = notifTitle,
                        detail = "Convertendo para ${format.extension.uppercase()}...",
                        progress = 0.9f,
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
            } finally {
                if (activeToken == token) {
                    activeJob = null
                    _state.value = BatchDownloadState()
                    if (activeNotifTaskId == taskId) {
                        DownloadNotificationBridge.completeTask(appContext, taskId)
                        activeNotifTaskId = null
                    }
                }
            }
        }
        if (activeToken == token) {
            activeJob = job
        }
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

        activeJob?.cancel()
        activeNotifTaskId?.let { DownloadNotificationBridge.completeTask(appContext, it) }
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token
        val taskId = "audio_folder:${book.id}"
        activeNotifTaskId = taskId
        val notifTitle = "Salvando ${format.extension.uppercase()}: ${book.title}"

        val job = DownloadNotificationBridge.downloadScope.launch {
            try {
                val chapterWavPairs = mutableListOf<Triple<Int, String, File>>()
                var failedCount = 0
                var firstError: String? = null
                targets.forEachIndexed { idx, ch ->
                    if (activeToken != token) return@launch
                    val existingFile = ch.audioFilePath?.let { File(it) }?.takeIf { AudioExportEngine.isValidWavFile(it) }
                    if (existingFile != null) {
                        chapterWavPairs.add(Triple(ch.chapterIndex, ch.title, existingFile))
                    } else {
                        _state.value = BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando: ${ch.title}",
                            downloadingBookId = book.id,
                            downloadingBookTitle = book.title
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
                        val res = ttsManager.downloadChapterAudiobook(ch.id, ch.contentText, mediaRanges)
                        res.onSuccess { (audioPath, timingsJson) ->
                            val audioFile = File(audioPath)
                            if (!AudioExportEngine.isValidWavFile(audioFile)) {
                                failedCount++
                                if (firstError == null) firstError = "Arquivo de áudio inválido para '${ch.title}'."
                            } else {
                                withContext(Dispatchers.IO) {
                                    dao.upsertChapter(ch.copy(audioFilePath = audioPath, wordTimingsJson = timingsJson))
                                }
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
                    return@launch
                }

                val res = audioExportEngine.exportChaptersIndividuallyToTree(
                    chapters = chapterWavPairs,
                    format = format,
                    treeUri = treeUri,
                    bookTitle = book.title,
                    author = book.author,
                    onProgress = { done, total, chTitle ->
                        if (activeToken == token) {
                            _state.value = BatchDownloadState(
                                isDownloading = true,
                                completedCount = done,
                                totalCount = total,
                                currentChapterTitle = if (chTitle.isNotBlank()) "Salvando: $chTitle" else "Finalizando...",
                                downloadingBookId = book.id,
                                downloadingBookTitle = book.title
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
            } finally {
                if (activeToken == token) {
                    activeJob = null
                    _state.value = BatchDownloadState()
                    if (activeNotifTaskId == taskId) {
                        DownloadNotificationBridge.completeTask(appContext, taskId)
                        activeNotifTaskId = null
                    }
                }
            }
        }
        if (activeToken == token) {
            activeJob = job
        }
    }
}
