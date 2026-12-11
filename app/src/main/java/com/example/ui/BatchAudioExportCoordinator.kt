package com.example.ui

import android.net.Uri
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.ReaderDao
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.engine.AudioExportEngine
import com.example.engine.AudioExportFormat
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

/**
 * Coordinates batch offline audio synthesis, single-file audio export, per-chapter folder export,
 * and shared BatchDownloadState token ownership so cancelled tasks never overwrite or clear a newer task.
 */
internal class BatchAudioExportCoordinator(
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

    fun beginExternalTask(initialState: BatchDownloadState): Long {
        activeJob?.cancel()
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
        _state.value = BatchDownloadState()
    }

    fun downloadChaptersAudio(chapters: List<ChapterEntity>, chapterIndices: List<Int>) {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return

        activeJob?.cancel()
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token

        val job = scope.launch {
            var successCount = 0
            try {
                targets.forEachIndexed { idx, ch ->
                    if (activeToken != token) return@launch
                    _state.value = BatchDownloadState(
                        isDownloading = true,
                        completedCount = idx,
                        totalCount = targets.size,
                        currentChapterTitle = ch.title
                    )
                    val mediaRanges = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                        .map { it.anchorCharStart..it.anchorCharEnd }
                    val res = ttsManager.downloadChapterAudiobook(ch.id, ch.contentText, mediaRanges)
                    res.onSuccess { (audioPath, timingsJson) ->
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
                }
                if (activeToken == token) {
                    if (successCount > 0) {
                        val msg = if (targets.size == 1) {
                            "Áudio offline do capítulo baixado com destaque sincronizado!"
                        } else {
                            "$successCount de ${targets.size} capítulos baixados para ouvir offline!"
                        }
                        emitMessage(msg)
                    } else {
                        emitMessage("Não foi possível baixar o áudio.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (activeToken == token) {
                    activeJob = null
                    _state.value = BatchDownloadState()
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
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token

        val job = scope.launch {
            try {
                val wavFiles = mutableListOf<File>()
                targets.forEachIndexed { idx, ch ->
                    if (activeToken != token) return@launch
                    val existingFile = ch.audioFilePath?.let { File(it) }?.takeIf { it.exists() }
                    if (existingFile != null) {
                        wavFiles.add(existingFile)
                    } else {
                        _state.value = BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando: ${ch.title}"
                        )
                        val mediaRanges = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                            .map { it.anchorCharStart..it.anchorCharEnd }
                        val res = ttsManager.downloadChapterAudiobook(ch.id, ch.contentText, mediaRanges)
                        res.onSuccess { (audioPath, timingsJson) ->
                            withContext(Dispatchers.IO) {
                                dao.upsertChapter(ch.copy(audioFilePath = audioPath, wordTimingsJson = timingsJson))
                            }
                            wavFiles.add(File(audioPath))
                        }
                    }
                }

                if (wavFiles.isEmpty()) {
                    if (activeToken == token) {
                        emitMessage("Não foi possível gerar o áudio para exportação.")
                    }
                    return@launch
                }

                if (activeToken == token) {
                    _state.value = BatchDownloadState(
                        isDownloading = true,
                        completedCount = targets.size,
                        totalCount = targets.size,
                        currentChapterTitle = "Convertendo para ${format.extension.uppercase()}..."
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
                        emitMessage("Áudio exportado em ${format.extension.uppercase()} com sucesso!")
                    }.onFailure { err ->
                        emitMessage(err.localizedMessage ?: "Falha ao exportar áudio.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (activeToken == token) {
                    activeJob = null
                    _state.value = BatchDownloadState()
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
        val token = jobTokenCounter.incrementAndGet()
        activeToken = token

        val job = scope.launch {
            try {
                val chapterWavPairs = mutableListOf<Triple<Int, String, File>>()
                targets.forEachIndexed { idx, ch ->
                    if (activeToken != token) return@launch
                    val existingFile = ch.audioFilePath?.let { File(it) }?.takeIf { it.exists() }
                    if (existingFile != null) {
                        chapterWavPairs.add(Triple(ch.chapterIndex, ch.title, existingFile))
                    } else {
                        _state.value = BatchDownloadState(
                            isDownloading = true,
                            completedCount = idx,
                            totalCount = targets.size,
                            currentChapterTitle = "Sintetizando: ${ch.title}"
                        )
                        val mediaRanges = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                            .map { it.anchorCharStart..it.anchorCharEnd }
                        val res = ttsManager.downloadChapterAudiobook(ch.id, ch.contentText, mediaRanges)
                        res.onSuccess { (audioPath, timingsJson) ->
                            withContext(Dispatchers.IO) {
                                dao.upsertChapter(ch.copy(audioFilePath = audioPath, wordTimingsJson = timingsJson))
                            }
                            chapterWavPairs.add(Triple(ch.chapterIndex, ch.title, File(audioPath)))
                        }
                    }
                }

                if (chapterWavPairs.isEmpty()) {
                    if (activeToken == token) {
                        emitMessage("Nenhum áudio pôde ser sintetizado.")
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
                                currentChapterTitle = if (chTitle.isNotBlank()) "Salvando: $chTitle" else "Finalizando..."
                            )
                        }
                    }
                )
                if (activeToken == token) {
                    res.onSuccess { count ->
                        emitMessage("$count capítulo(s) salvos em ${format.extension.uppercase()} com o título de cada capítulo!")
                    }.onFailure { err ->
                        emitMessage(err.localizedMessage ?: "Falha ao exportar capítulos para a pasta.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (activeToken == token) {
                    activeJob = null
                    _state.value = BatchDownloadState()
                }
            }
        }
        if (activeToken == token) {
            activeJob = job
        }
    }
}
