package com.example.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.LuminaApplication
import com.example.ui.screens.countWordsFast
import com.example.data.local.AiProviderOption
import com.example.data.local.AudioNarrationMode
import com.example.data.local.AudiobookPlayerLayout
import com.example.data.local.BookEntity
import com.example.data.local.BookReadingMetaEntity
import com.example.data.local.BookVoiceProfile
import com.example.data.local.BookmarkEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.PronunciationRule
import com.example.data.local.ReaderDao
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReaderReadingMode
import com.example.data.local.ReaderTextAlign
import com.example.data.local.ReadingReminderEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.OfflineAudioDownloadMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import com.example.data.local.UserAiSettings
import com.example.data.local.VocabCardEntity
import com.example.data.local.encodeChapterMediaBlocksJson
import com.example.data.local.encodePdfWordBoxesJson
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.data.local.toHabitRecord
import com.example.data.remote.CloudBook
import com.example.data.remote.CloudBookReadingMeta
import com.example.data.remote.CloudBookmark
import com.example.data.remote.CloudHighlight
import com.example.data.remote.CloudReadingReminder
import com.example.data.remote.CloudReadingSession
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.DictionaryLookupResult
import com.example.data.remote.GeminiReaderService
import com.example.data.remote.SmartBookmarkSuggestion
import com.example.data.remote.SmartChapterInsight
import com.example.data.remote.DeleteAccountResult
import com.example.data.remote.SmartIndexEntry
import com.example.data.remote.WebDavConfig
import com.example.data.remote.WebDavConfigStore
import com.example.data.remote.WebDavSyncClient
import com.example.data.remote.WebDavUiState
import com.example.data.remote.WebDavUrlValidator
import com.example.data.remote.friendlyFirestoreSyncMessage
import com.example.data.remote.shouldTryRestFallback
import com.example.engine.AudioExportEngine
import com.example.engine.AudioExportFormat
import com.example.engine.AudioPlaybackUiState
import com.example.engine.BookReadingStatus
import com.example.engine.ChapterRepeatEngine
import com.example.engine.ChapterRepeatScope
import com.example.engine.ChapterRepeatState
import com.example.engine.ChapterRepeatTransition
import com.example.engine.LanguageLearningEngine
import com.example.engine.OfflineAudioMeta
import com.example.engine.OfflineAudioMetadataStore
import com.example.engine.ParagraphRepeatEngine
import com.example.engine.ParagraphRepeatState
import com.example.engine.SrsRating
import com.example.engine.VocabStatus
import com.example.engine.ParagraphRepeatTransition
import com.example.engine.ReadingGoalUnit
import com.example.engine.ReadingHabitEngine
import com.example.engine.ReadingReminderScheduler
import com.example.engine.VoiceSignature
import com.example.engine.BookExportEngine
import com.example.engine.CoverUrlResolver
import com.example.engine.DocumentConversionEngine
import com.example.engine.NeuralEngineUiState
import com.example.engine.NoteAudioItem
import com.example.engine.NotesAudioUiState
import com.example.engine.NotesExportFormat
import com.example.engine.OfflineNeuralVoiceCatalog
import com.example.engine.OnlineTranslatorFallback
import com.example.engine.SleepTimerUiState
import com.example.engine.TtsAudiobookManager
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.CustomHighlightColor
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.UiFontOption
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

sealed interface AiTaskState<out T> {
    data object Idle : AiTaskState<Nothing>
    data object Loading : AiTaskState<Nothing>
    data class Streaming(val partialText: String) : AiTaskState<Nothing>
    data class Success<T>(val data: T) : AiTaskState<T>
    data class Error(val message: String) : AiTaskState<Nothing>
}

data class BookTranslationTask(
    val bookId: String,
    val bookTitle: String,
    val targetLang: String,
    val engine: String,
    val done: Int,
    val total: Int,
    val failedChapters: Int = 0,
    val partialChapters: Int = 0
)

enum class AppSnackbarAction {
    UNDO_READER_TEXT_EDIT
}

sealed interface AppEvent {
    data class ShowMessage(
        val text: String,
        val actionLabel: String? = null,
        val action: AppSnackbarAction? = null
    ) : AppEvent
    data class LaunchIntent(val intent: Intent) : AppEvent
    data class OpenBookInReader(val bookId: String) : AppEvent
}

private sealed interface ReaderTextUndoEntry {
    val bookId: String
    val summary: String

    data class ChapterEdit(
        override val bookId: String,
        override val summary: String,
        val previousChapter: ChapterEntity,
        val previousHighlights: List<HighlightEntity>
    ) : ReaderTextUndoEntry

    data class SkippedTtsWord(
        override val bookId: String,
        override val summary: String,
        val word: String
    ) : ReaderTextUndoEntry
}

data class ChapterSearchMatch(
    val id: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val matchOffset: Int,
    val snippet: String,
    val matchStartInSnippet: Int,
    val matchLength: Int
)

data class PendingScrollTarget(
    val chapterIndex: Int,
    val charOffset: Int,
    val ratio: Float,
    val nonce: Long = System.nanoTime()
)

data class GeminiChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val isStreaming: Boolean = false
)

data class BatchDownloadState(
    val isDownloading: Boolean = false,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val currentChapterTitle: String = "",
    val downloadingBookId: String? = null,
    val downloadingBookTitle: String = "",
    val downloadingChapterId: String? = null,
    val queuedCount: Int = 0,
    val pausedTask: com.example.engine.ResumableBatchChapterTask? = null,
    val lastCancelledMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class LuminaViewModel(
    private val currentUserId: String?,
    private val dao: ReaderDao,
    private val cloudSync: CloudSyncRepository,
    private val prefsStore: ReaderPreferencesStore,
    private val conversionEngine: DocumentConversionEngine,
    private val exportEngine: BookExportEngine,
    private val audioExportEngine: AudioExportEngine,
    private val ttsManager: TtsAudiobookManager,
    private val geminiService: GeminiReaderService
) : ViewModel() {

    companion object {
        private const val TAG = "LuminaViewModel"

        fun clampHighlightRange(startOffset: Int, endOffset: Int, contentLength: Int): Pair<Int, Int> =
            HighlightAnnotationCoordinator.clampHighlightRange(startOffset, endOffset, contentLength)
    }

    private val isCloudSyncEnabled: Boolean
        get() = !currentUserId.isNullOrBlank()

    private val canSyncBooks: Boolean
        get() = isCloudSyncEnabled && preferences.value.cloudSyncBooksEnabled

    private val canSyncProgress: Boolean
        get() = isCloudSyncEnabled && preferences.value.cloudSyncProgressEnabled

    private val canSyncHighlights: Boolean
        get() = isCloudSyncEnabled && preferences.value.cloudSyncHighlightsEnabled

    private val canSyncHistory: Boolean
        get() = isCloudSyncEnabled && preferences.value.cloudSyncHistoryEnabled

    private val canSyncSettings: Boolean
        get() = isCloudSyncEnabled && preferences.value.cloudSyncSettingsEnabled

    private var booksSyncJob: Job? = null
    private var highlightsSyncJob: Job? = null
    private var bookmarksSyncJob: Job? = null
    private var readingSessionsSyncJob: Job? = null
    private var readingMetaSyncJob: Job? = null
    private var readingRemindersSyncJob: Job? = null
    private var appSettingsSyncJob: Job? = null
    private var appSettingsPushJob: Job? = null
    @Volatile private var lastSyncedSettingsJson: String? = null
    @Volatile private var initialRemoteSettingsChecked: Boolean = false
    private val backupMetaPrefs by lazy {
        ttsManager.appContext.getSharedPreferences("glowreader_backup_meta", android.content.Context.MODE_PRIVATE)
    }
    private val _lastBackupInfo = MutableStateFlow<com.example.data.local.SettingsBackupCodec.LastBackupInfo?>(null)
    val lastBackupInfo: StateFlow<com.example.data.local.SettingsBackupCodec.LastBackupInfo?> = _lastBackupInfo.asStateFlow()
    private val _pendingSettingsConflict = MutableStateFlow<com.example.data.local.SettingsBackupCodec.PendingSettingsConflict?>(null)
    val pendingSettingsConflict: StateFlow<com.example.data.local.SettingsBackupCodec.PendingSettingsConflict?> = _pendingSettingsConflict.asStateFlow()
    private val _readerForegroundActive = MutableStateFlow(false)
    private var habitTrackerJob: Job? = null
    private var habitCloudPushCounter: Int = 0
    private var lastTrackedChapterKey: String? = null

    private val _events = MutableSharedFlow<AppEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<AppEvent> = _events.asSharedFlow()

    private val highlightCoordinator by lazy {
        HighlightAnnotationCoordinator(
            dao = dao,
            prefsStore = prefsStore,
            cloudSync = cloudSync,
            isHighlightsSyncEnabled = { canSyncHighlights },
            isBookmarksSyncEnabled = { canSyncProgress },
            syncCloudAction = { label, block -> syncCloudAction(label, block) },
            emitMessage = { msg -> _events.emit(AppEvent.ShowMessage(msg)) }
        )
    }

    private val batchAudioCoordinator by lazy {
        BatchAudioExportCoordinator(
            appContext = ttsManager.appContext,
            scope = viewModelScope,
            dao = dao,
            ttsManager = ttsManager,
            audioExportEngine = audioExportEngine,
            emitMessage = { msg -> _events.tryEmit(AppEvent.ShowMessage(msg)) },
            onChapterAudioUpdated = { chapterId, audioPath, timingsJson ->
                chapterAudioOverlay.update { it + (chapterId to (audioPath to timingsJson)) }
                viewModelScope.launch(Dispatchers.IO) {
                    val meta = OfflineAudioMetadataStore.readMeta(chapterId, audioPath)
                    if (meta != null) {
                        _offlineAudioMetaByChapterId.update { it + (chapterId to meta) }
                    }
                    refreshTotalOfflineStorageBytes()
                }
            }
        )
    }

    private val _liveTranslationModeOverride =
        MutableStateFlow<Pair<TranslationDisplayMode, AudioNarrationMode>?>(null)

    val preferences: StateFlow<ReaderPreferences> = combine(
        prefsStore.preferences.catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Preferences flow error", err)
            emit(prefsStore.readBootPreferences())
        },
        _liveTranslationModeOverride
    ) { prefs, override ->
        if (override == null) {
            prefs
        } else {
            prefs.copy(
                translationDisplayMode = override.first,
                audioNarrationMode = override.second
            )
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        runCatching { prefsStore.readBootPreferences() }.getOrDefault(ReaderPreferences())
    )

    private val _isBooksLoaded = MutableStateFlow(false)
    val isBooksLoaded: StateFlow<Boolean> = _isBooksLoaded.asStateFlow()

    val books: StateFlow<List<BookEntity>> = dao.observeBooks()
        .onEach { _isBooksLoaded.value = true }
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Books flow error", err)
            _isBooksLoaded.value = true
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allHighlights: StateFlow<List<HighlightEntity>> = dao.observeAllHighlights()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Highlights flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allBookmarks: StateFlow<List<BookmarkEntity>> = dao.observeAllBookmarks()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Bookmarks flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allVocabCards: StateFlow<List<VocabCardEntity>> = dao.observeAllVocabCards()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Vocab cards flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _grammarExplanationState = MutableStateFlow<AiTaskState<String>>(AiTaskState.Idle)
    val grammarExplanationState: StateFlow<AiTaskState<String>> = _grammarExplanationState.asStateFlow()

    val readingSessions: StateFlow<List<ReadingSessionEntity>> = dao.observeAllReadingSessions()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Reading sessions flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val bookReadingMetaList: StateFlow<List<BookReadingMetaEntity>> = dao.observeAllBookReadingMeta()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Book reading meta flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val readingReminders: StateFlow<List<ReadingReminderEntity>> = dao.observeAllReadingReminders()
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Reading reminders flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val audioState: StateFlow<AudioPlaybackUiState> = ttsManager.state
    val neuralEngineState: StateFlow<NeuralEngineUiState> = ttsManager.neuralState
    val sleepTimerState: StateFlow<SleepTimerUiState> = ttsManager.sleepTimerState
    val notesAudioState: StateFlow<NotesAudioUiState> = ttsManager.notesAudioState

    private val _chapterRepeatState = MutableStateFlow(ChapterRepeatState())
    val chapterRepeatState: StateFlow<ChapterRepeatState> = _chapterRepeatState.asStateFlow()

    private val _paragraphRepeatState = MutableStateFlow(ParagraphRepeatState())
    val paragraphRepeatState: StateFlow<ParagraphRepeatState> = _paragraphRepeatState.asStateFlow()

    private val fileImportMutex = Mutex()
    private val webImportMutex = Mutex()

    private val _sleepTimerExpiredEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sleepTimerExpiredEvent: SharedFlow<Unit> = _sleepTimerExpiredEvent.asSharedFlow()

    private val _activeBookId = MutableStateFlow<String?>(null)
    val activeBookId: StateFlow<String?> = _activeBookId.asStateFlow()

    val activeBook: StateFlow<BookEntity?> = _activeBookId
        .flatMapLatest { id -> if (id == null) flowOf(null) else dao.observeBook(id) }
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Active book flow error", err)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @Volatile
    private var preloadedBookChapters: Pair<String, List<ChapterEntity>>? = null

    private val chapterAudioOverlay = MutableStateFlow<Map<String, Pair<String?, String?>>>(emptyMap())
    private val _offlineAudioMetaByChapterId = MutableStateFlow<Map<String, OfflineAudioMeta>>(emptyMap())
    val offlineAudioMetaByChapterId: StateFlow<Map<String, OfflineAudioMeta>> = _offlineAudioMetaByChapterId.asStateFlow()
    private val _totalOfflineAudioBytes = MutableStateFlow(0L)
    val totalOfflineAudioBytes: StateFlow<Long> = _totalOfflineAudioBytes.asStateFlow()

    private val _isLoadingChapters = MutableStateFlow(false)
    val isLoadingChapters: StateFlow<Boolean> = _isLoadingChapters.asStateFlow()

    val activeChapters: StateFlow<List<ChapterEntity>> = combine(
        _activeBookId
            .flatMapLatest { id ->
                if (id == null) {
                    _isLoadingChapters.value = false
                    flowOf(emptyList())
                } else {
                    flow {
                        val cached = preloadedBookChapters?.takeIf { it.first == id }?.second
                        if (!cached.isNullOrEmpty()) {
                            emit(cached)
                            _isLoadingChapters.value = false
                        } else {
                            _isLoadingChapters.value = true
                        }
                        var skipFirstDbReload = !cached.isNullOrEmpty()
                        dao.observeChapterChangeToken(id)
                            .distinctUntilChanged()
                            .conflate()
                            .collect {
                                if (skipFirstDbReload) {
                                    skipFirstDbReload = false
                                    return@collect
                                }
                                val loaded = try {
                                    dao.getChaptersForBookSafe(id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    Log.e(TAG, "Failed to load chapters for book $id", t)
                                    emptyList()
                                }
                                preloadedBookChapters = id to loaded
                                _isLoadingChapters.value = false
                                emit(loaded)
                                if (loaded.isNotEmpty() && chapterAudioOverlay.value.isNotEmpty()) {
                                    val persistedById = loaded.associateBy({ it.id }, { it.audioFilePath })
                                    chapterAudioOverlay.update { current ->
                                        current.filterNot { (chId, pair) -> persistedById[chId] == pair.first }
                                    }
                                }
                                if (loaded.size > 60) {
                                    delay(600L)
                                }
                            }
                    }.flowOn(Dispatchers.IO)
                }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                Log.e(TAG, "Active chapters flow error", err)
                _isLoadingChapters.value = false
                emit(emptyList())
            },
        chapterAudioOverlay
    ) { chapters, overlay ->
        if (overlay.isEmpty() || chapters.isEmpty()) {
            chapters
        } else {
            chapters.map { ch ->
                val updated = overlay[ch.id]
                if (updated != null && (ch.audioFilePath != updated.first || ch.wordTimingsJson != updated.second)) {
                    ch.copy(audioFilePath = updated.first, wordTimingsJson = updated.second)
                } else {
                    ch
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeBookBookmarks: StateFlow<List<BookmarkEntity>> = _activeBookId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observeBookBookmarks(id) }
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Active bookmarks flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeChapterHighlights: StateFlow<List<HighlightEntity>> = combine(
        activeBook,
        _activeBookId
    ) { book, id ->
        if (book == null || id == null) null else id to book.currentChapterIndex
    }.flatMapLatest { pair ->
        if (pair == null) flowOf(emptyList())
        else dao.observeChapterHighlights(pair.first, pair.second)
    }.catch { err ->
        if (err is CancellationException) throw err
        Log.e(TAG, "Active chapter highlights flow error", err)
        emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeBookHighlights: StateFlow<List<HighlightEntity>> = _activeBookId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observeBookHighlights(id) }
        .catch { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "Active book highlights flow error", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private data class WebImportTaskState(
        val progress: Pair<Int, Int>? = null,
        val stageText: String? = null,
        val updatedAtNanos: Long = System.nanoTime()
    )

    private val activeBlockingImports = java.util.concurrent.atomic.AtomicInteger(0)
    private val activeWebImports = MutableStateFlow<Map<String, WebImportTaskState>>(emptyMap())

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _webImportProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val webImportProgress: StateFlow<Pair<Int, Int>?> = _webImportProgress.asStateFlow()

    private val _webImportStageText = MutableStateFlow<String?>(null)
    val webImportStageText: StateFlow<String?> = _webImportStageText.asStateFlow()

    private val _lastAddedBookEvent = MutableStateFlow<Pair<String, Long>?>(null)
    val lastAddedBookEvent: StateFlow<Pair<String, Long>?> = _lastAddedBookEvent.asStateFlow()

    private fun syncImportUiState() {
        val webMap = activeWebImports.value
        val latest = webMap.values.maxByOrNull { it.updatedAtNanos }
        _isImporting.value = activeBlockingImports.get() > 0 || webMap.isNotEmpty()
        _webImportProgress.value = latest?.progress
        _webImportStageText.value = latest?.stageText
    }

    private fun beginBlockingImport() {
        activeBlockingImports.incrementAndGet()
        syncImportUiState()
    }

    private fun endBlockingImport() {
        activeBlockingImports.updateAndGet { (it - 1).coerceAtLeast(0) }
        syncImportUiState()
    }

    private fun updateWebImportTask(taskId: String, progress: Pair<Int, Int>? = null, stageText: String? = null, keepPreviousProgress: Boolean = false) {
        activeWebImports.update { current ->
            val prev = current[taskId]
            current + (taskId to WebImportTaskState(
                progress = if (keepPreviousProgress) prev?.progress else progress,
                stageText = stageText,
                updatedAtNanos = System.nanoTime()
            ))
        }
        syncImportUiState()
    }

    private fun finishWebImportTask(taskId: String) {
        activeWebImports.update { it - taskId }
        syncImportUiState()
    }

    private val _cloudSyncError = MutableStateFlow<String?>(null)
    val cloudSyncError: StateFlow<String?> = _cloudSyncError.asStateFlow()

    private val _isCloudSyncing = MutableStateFlow(false)
    val isCloudSyncing: StateFlow<Boolean> = _isCloudSyncing.asStateFlow()

    private val _isDeletingAccount = MutableStateFlow(false)
    val isDeletingAccount: StateFlow<Boolean> = _isDeletingAccount.asStateFlow()

    private val webDavConfigStore by lazy { WebDavConfigStore(ttsManager.appContext) }
    private val webDavClient by lazy { WebDavSyncClient() }
    private val _webDavState = MutableStateFlow(loadInitialWebDavState())
    val webDavState: StateFlow<WebDavUiState> = _webDavState.asStateFlow()

    private fun loadInitialWebDavState(): WebDavUiState {
        val saved = runCatching { webDavConfigStore.load() }.getOrNull()
        val lastSync = runCatching { webDavConfigStore.loadLastSyncAt() }.getOrNull()
        loadInitialLastBackupInfo(lastSync)
        return WebDavUiState(
            configured = saved != null,
            serverUrl = saved?.serverUrl.orEmpty(),
            username = saved?.username.orEmpty(),
            remoteFileName = saved?.remoteFileName ?: WebDavConfig.DEFAULT_FILE_NAME,
            lastSyncAtMillis = lastSync
        )
    }

    private fun loadInitialLastBackupInfo(webDavFallbackAt: Long?) {
        runCatching {
            val ts = backupMetaPrefs.getLong("last_ts", 0L)
            val bytes = backupMetaPrefs.getLong("last_bytes", 0L)
            val channel = backupMetaPrefs.getString("last_channel", "").orEmpty()
            if (ts > 0L && channel.isNotBlank()) {
                _lastBackupInfo.value = com.example.data.local.SettingsBackupCodec.LastBackupInfo(
                    timestampMillis = ts,
                    sizeBytes = bytes.coerceAtLeast(0L),
                    channel = channel
                )
            } else if (webDavFallbackAt != null && webDavFallbackAt > 0L) {
                _lastBackupInfo.value = com.example.data.local.SettingsBackupCodec.LastBackupInfo(
                    timestampMillis = webDavFallbackAt,
                    sizeBytes = 0L,
                    channel = "WebDAV"
                )
            }
        }
    }

    private fun recordLastBackupInfo(channel: String, sizeBytes: Long, timestampMillis: Long = System.currentTimeMillis()) {
        val info = com.example.data.local.SettingsBackupCodec.LastBackupInfo(
            timestampMillis = timestampMillis,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            channel = channel
        )
        _lastBackupInfo.value = info
        runCatching {
            backupMetaPrefs.edit()
                .putLong("last_ts", info.timestampMillis)
                .putLong("last_bytes", info.sizeBytes)
                .putString("last_channel", info.channel)
                .apply()
        }
    }

    private val _readerTextUndoStack = MutableStateFlow<List<ReaderTextUndoEntry>>(emptyList())
    val canUndoReaderTextEdit: StateFlow<Boolean> = combine(_readerTextUndoStack, _activeBookId) { stack, bookId ->
        stack.any { entry -> bookId == null || entry.bookId == bookId || entry is ReaderTextUndoEntry.SkippedTtsWord }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val lastReaderTextUndoLabel: StateFlow<String?> = combine(_readerTextUndoStack, _activeBookId) { stack, bookId ->
        stack.lastOrNull { entry -> bookId == null || entry.bookId == bookId || entry is ReaderTextUndoEntry.SkippedTtsWord }?.summary
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _smartInsightState = MutableStateFlow<AiTaskState<SmartChapterInsight>>(AiTaskState.Idle)
    val smartInsightState: StateFlow<AiTaskState<SmartChapterInsight>> = _smartInsightState.asStateFlow()

    private val _translationState = MutableStateFlow<AiTaskState<String>>(AiTaskState.Idle)
    val translationState: StateFlow<AiTaskState<String>> = _translationState.asStateFlow()

    private val _dictionaryState = MutableStateFlow<AiTaskState<DictionaryLookupResult>>(AiTaskState.Idle)
    val dictionaryState: StateFlow<AiTaskState<DictionaryLookupResult>> = _dictionaryState.asStateFlow()

    private val _smartIndexState = MutableStateFlow<AiTaskState<List<SmartIndexEntry>>>(AiTaskState.Idle)
    val smartIndexState: StateFlow<AiTaskState<List<SmartIndexEntry>>> = _smartIndexState.asStateFlow()

    private val _isCheckingUpdates = MutableStateFlow(false)
    val isCheckingUpdates: StateFlow<Boolean> = _isCheckingUpdates.asStateFlow()

    private val _showTranslatedChapter = MutableStateFlow(false)
    val showTranslatedChapter: StateFlow<Boolean> = _showTranslatedChapter.asStateFlow()

    private val _pendingPdfModeChoiceBookId = MutableStateFlow<String?>(null)
    val pendingPdfModeChoiceBookId: StateFlow<String?> = _pendingPdfModeChoiceBookId.asStateFlow()

    private val _bookSearchQuery = MutableStateFlow("")
    val bookSearchQuery: StateFlow<String> = _bookSearchQuery.asStateFlow()

    val bookSearchResults: StateFlow<List<ChapterSearchMatch>> = combine(
        _bookSearchQuery,
        activeChapters
    ) { query, chapters ->
        val trimmed = query.trim()
        if (trimmed.length < 2 || chapters.isEmpty()) {
            emptyList()
        } else {
            buildList {
                for (ch in chapters) {
                    val content = ch.contentText
                    var index = content.indexOf(trimmed, ignoreCase = true)
                    var countInChapter = 0
                    while (index >= 0 && size < 60 && countInChapter < 15) {
                        val snippetStart = (index - 45).coerceAtLeast(0)
                        val snippetEnd = (index + trimmed.length + 75).coerceAtMost(content.length)
                        val prefix = if (snippetStart > 0) "…" else ""
                        val suffix = if (snippetEnd < content.length) "…" else ""
                        val rawSlice = content.substring(snippetStart, snippetEnd).replace('\n', ' ')
                        val snippet = "$prefix$rawSlice$suffix"
                        val matchStart = prefix.length + (index - snippetStart)
                        add(
                            ChapterSearchMatch(
                                id = "${ch.id}_$index",
                                chapterIndex = ch.chapterIndex,
                                chapterTitle = ch.title,
                                matchOffset = index,
                                snippet = snippet,
                                matchStartInSnippet = matchStart.coerceIn(0, snippet.length),
                                matchLength = trimmed.length.coerceAtMost((snippet.length - matchStart).coerceAtLeast(0))
                            )
                        )
                        countInChapter++
                        index = content.indexOf(trimmed, startIndex = index + trimmed.length, ignoreCase = true)
                    }
                    if (size >= 60) break
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _pendingScrollRatio = MutableStateFlow<Float?>(null)
    val pendingScrollRatio: StateFlow<Float?> = _pendingScrollRatio.asStateFlow()

    private val _pendingScrollTarget = MutableStateFlow<PendingScrollTarget?>(null)
    val pendingScrollTarget: StateFlow<PendingScrollTarget?> = _pendingScrollTarget.asStateFlow()

    private val _geminiChatMessages = MutableStateFlow<List<GeminiChatMessage>>(emptyList())
    val geminiChatMessages: StateFlow<List<GeminiChatMessage>> = _geminiChatMessages.asStateFlow()

    val batchDownloadState: StateFlow<BatchDownloadState>
        get() = batchAudioCoordinator.state
    private var autoOrganizeJob: Job? = null
    private var pdfRepairJob: Job? = null
    private val organizedBookIds = mutableSetOf<String>()
    private val hygieneCheckedBookIds = mutableSetOf<String>()
    private val repairedPdfOutlineBookIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private val _aiTestState = MutableStateFlow<AiTaskState<String>>(AiTaskState.Idle)
    val aiTestState: StateFlow<AiTaskState<String>> = _aiTestState.asStateFlow()

    private val _describingMediaId = MutableStateFlow<String?>(null)
    val describingMediaId: StateFlow<String?> = _describingMediaId.asStateFlow()

    private val _isConvertingPdfToEpub = MutableStateFlow(false)
    val isConvertingPdfToEpub: StateFlow<Boolean> = _isConvertingPdfToEpub.asStateFlow()

    private val _isRepairingReflow = MutableStateFlow(false)
    val isRepairingReflow: StateFlow<Boolean> = _isRepairingReflow.asStateFlow()

    private val _bookTranslationsById = MutableStateFlow<Map<String, BookTranslationTask>>(emptyMap())
    val bookTranslationsById: StateFlow<Map<String, BookTranslationTask>> = _bookTranslationsById.asStateFlow()
    val bookTranslationProgress: StateFlow<Pair<Int, Int>?> = combine(_bookTranslationsById, _activeBookId) { map, bookId ->
        val task = if (bookId != null) map[bookId] else null
        task?.let { it.done to it.total }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val activeBackgroundBookTranslations: StateFlow<List<BookTranslationTask>> = combine(_bookTranslationsById, _activeBookId) { map, bookId ->
        map.values.filter { it.bookId != bookId }.sortedBy { it.bookTitle.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val bookTranslationJobs = ConcurrentHashMap<String, Job>()
    private val chapterTranslationJobs = ConcurrentHashMap<String, Job>()
    private val chapterTranslationStatesById = ConcurrentHashMap<String, AiTaskState<String>>()

    private fun updateChapterTranslationState(chapterId: String, bookId: String, state: AiTaskState<String>) {
        if (state is AiTaskState.Idle) {
            chapterTranslationStatesById.remove(chapterId)
        } else {
            chapterTranslationStatesById[chapterId] = state
        }
        val activeBook = activeBook.value
        val activeChapter = if (activeBook?.id == bookId) {
            activeChapters.value.firstOrNull { it.chapterIndex == activeBook.currentChapterIndex }
                ?: activeChapters.value.getOrNull(activeBook.currentChapterIndex)
        } else {
            null
        }
        if (activeBook?.id == bookId && activeChapter?.id == chapterId) {
            _translationState.value = state
        }
    }

    init {
        runCatching {
            seedStarterIfEmpty()
            setupTtsCallbacksAndMetadata()
            refreshTotalOfflineStorageBytesAsync()
            startReadingHabitTracker()
            rescheduleSavedRemindersOnStartup()
            startHomeWidgetObserver()
            if (!LuminaApplication.isSafeStartupMode) {
                maybeAutoCheckFicsOnStartup()
                repairMissingPdfCoversOnStartup()
                purgeExpiredOfflineAudioIfConfigured()
            } else {
                Log.w(TAG, "SafeStartupMode active: skipping background auto-checks and cover repair.")
            }
        }.onFailure { err ->
            Log.e(TAG, "Safe init guard caught error", err)
        }
    }

    private fun applyPrefsToTtsManager(
        prefs: ReaderPreferences,
        previous: ReaderPreferences? = null,
        initAndroidIfNeeded: Boolean = false
    ) {
        if (previous == null || previous.ttsSpeechRate != prefs.ttsSpeechRate) {
            ttsManager.setSpeechRate(prefs.ttsSpeechRate)
        }
        if (previous == null || previous.ttsPitch != prefs.ttsPitch) {
            ttsManager.setPitch(prefs.ttsPitch)
        }
        if (previous == null || previous.pronunciationRules != prefs.pronunciationRules) {
            ttsManager.updatePronunciationRules(prefs.pronunciationRules)
        }
        if (previous == null || previous.ttsNotificationEnabled != prefs.ttsNotificationEnabled) {
            ttsManager.setNotificationConfig(prefs.ttsNotificationEnabled)
        }
        if (previous == null || previous.ttsReadFiguresAndTables != prefs.ttsReadFiguresAndTables) {
            ttsManager.setReadFiguresAndTables(prefs.ttsReadFiguresAndTables)
        }
        if (previous == null ||
            previous.ttsDialogueVoiceEnabled != prefs.ttsDialogueVoiceEnabled ||
            previous.androidDialogueVoiceName != prefs.androidDialogueVoiceName
        ) {
            ttsManager.setDialogueVoiceConfig(prefs.ttsDialogueVoiceEnabled, prefs.androidDialogueVoiceName)
        }
        if (previous == null ||
            previous.msNarrationVoiceShortName != prefs.msNarrationVoiceShortName ||
            previous.msDialogueVoiceShortName != prefs.msDialogueVoiceShortName
        ) {
            ttsManager.setMicrosoftVoices(prefs.msNarrationVoiceShortName, prefs.msDialogueVoiceShortName)
        }
        if (previous == null ||
            previous.ttsNeuralVoiceId != prefs.ttsNeuralVoiceId ||
            previous.ttsNeuralDialogueVoiceId != prefs.ttsNeuralDialogueVoiceId
        ) {
            ttsManager.setNeuralVoices(prefs.ttsNeuralVoiceId, prefs.ttsNeuralDialogueVoiceId)
        }
        if (previous == null ||
            previous.ttsOnlineBackend != prefs.ttsOnlineBackend ||
            previous.ttsNeuralOfflineEnabled != prefs.ttsNeuralOfflineEnabled ||
            previous.ttsUseMicrosoftOnline != prefs.ttsUseMicrosoftOnline
        ) {
            ttsManager.switchTtsSource(
                microsoftOnline = if (prefs.ttsNeuralOfflineEnabled) false else prefs.ttsUseMicrosoftOnline,
                neuralOffline = prefs.ttsNeuralOfflineEnabled,
                onlineBackend = prefs.ttsOnlineBackend,
                systemEnginePackage = if (!prefs.ttsNeuralOfflineEnabled && !prefs.ttsUseMicrosoftOnline) prefs.ttsEnginePackage else null,
                preferredAndroidVoice = if (!prefs.ttsNeuralOfflineEnabled && !prefs.ttsUseMicrosoftOnline) prefs.ttsVoiceName else null,
                initSystemEngineIfNeeded = previous != null
            )
        }
        if (previous == null || previous.ttsVoiceQuality != prefs.ttsVoiceQuality) {
            ttsManager.setVoiceQuality(prefs.ttsVoiceQuality)
        }
        if (previous == null || previous.ttsExpressiveness != prefs.ttsExpressiveness) {
            ttsManager.setExpressiveness(prefs.ttsExpressiveness)
        }
        if (previous == null || previous.ttsSentencePauseMs != prefs.ttsSentencePauseMs) {
            ttsManager.setSentencePauseMs(prefs.ttsSentencePauseMs)
        }
        if (previous == null || previous.ttsPreloadChapters != prefs.ttsPreloadChapters) {
            ttsManager.setPreloadChaptersEnabled(prefs.ttsPreloadChapters)
        }
        if (previous == null || previous.ttsPrefetchThreads != prefs.ttsPrefetchThreads) {
            ttsManager.setPrefetchThreads(prefs.ttsPrefetchThreads)
        }
        if (previous == null || previous.preferLiveVoiceOnMismatch != prefs.preferLiveVoiceOnMismatch) {
            ttsManager.setPreferLiveVoiceOnMismatch(prefs.preferLiveVoiceOnMismatch)
        }
        if (previous == null || previous.skippedTtsWords != prefs.skippedTtsWords) {
            ttsManager.updateSkippedTtsWords(prefs.skippedTtsWords)
        }
        if (previous == null ||
            previous.languageShadowingPauseMs != prefs.languageShadowingPauseMs ||
            previous.languageOriginalSpeechRateMul != prefs.languageOriginalSpeechRateMul ||
            previous.languageTranslationSpeechRateMul != prefs.languageTranslationSpeechRateMul ||
            previous.languageBilingualCyclePattern != prefs.languageBilingualCyclePattern ||
            previous.languageSentenceRepeatCount != prefs.languageSentenceRepeatCount
        ) {
            ttsManager.updateLanguageLearningAudioConfig(
                shadowingPauseMs = prefs.languageShadowingPauseMs,
                originalRateMul = prefs.languageOriginalSpeechRateMul,
                translationRateMul = prefs.languageTranslationSpeechRateMul,
                cyclePatternId = prefs.languageBilingualCyclePattern,
                sentenceRepeatCount = prefs.languageSentenceRepeatCount
            )
        }
        if (previous == null ||
            previous.bilingualAutoVoice != prefs.bilingualAutoVoice ||
            previous.translatedMsVoiceShortName != prefs.translatedMsVoiceShortName ||
            previous.translatedAndroidVoiceName != prefs.translatedAndroidVoiceName ||
            previous.translatedNeuralVoiceId != prefs.translatedNeuralVoiceId ||
            previous.translatedDialogueVoiceEnabled != prefs.translatedDialogueVoiceEnabled ||
            previous.translatedMsDialogueVoiceShortName != prefs.translatedMsDialogueVoiceShortName ||
            previous.translatedAndroidDialogueVoiceName != prefs.translatedAndroidDialogueVoiceName ||
            previous.translatedNeuralDialogueVoiceId != prefs.translatedNeuralDialogueVoiceId
        ) {
            ttsManager.updateBilingualVoiceConfig(
                autoVoice = prefs.bilingualAutoVoice,
                translatedMsVoiceShortName = prefs.translatedMsVoiceShortName,
                translatedAndroidVoiceName = prefs.translatedAndroidVoiceName,
                translatedNeuralVoiceId = prefs.translatedNeuralVoiceId,
                translatedDialogueEnabled = prefs.translatedDialogueVoiceEnabled,
                translatedMsDialogueVoiceShortName = prefs.translatedMsDialogueVoiceShortName,
                translatedAndroidDialogueVoiceName = prefs.translatedAndroidDialogueVoiceName,
                translatedNeuralDialogueVoiceId = prefs.translatedNeuralDialogueVoiceId
            )
        }
        if (initAndroidIfNeeded) {
            if (!prefs.ttsEnginePackage.isNullOrBlank()) {
                ttsManager.initEngine(prefs.ttsEnginePackage, prefs.ttsVoiceName)
            } else if (!prefs.ttsVoiceName.isNullOrBlank()) {
                ttsManager.selectVoice(prefs.ttsVoiceName)
            }
        }
    }

    private fun setupTtsCallbacksAndMetadata() {
        runCatching {
            ttsManager.setNotificationControls(
                onPlayPause = {
                    val audioSt = ttsManager.state.value
                    if (audioSt.isPlaying) {
                        ttsManager.pausePlayback()
                    } else {
                        val activeIdx = audioSt.activeChapterId?.let { chId ->
                            activeChapters.value.firstOrNull { it.id == chId }?.chapterIndex
                        }
                        togglePlayCurrentChapter(chapterIndexOverride = activeIdx)
                    }
                },
                onPrevious = { skipAudioSegment(-1) },
                onNext = { skipAudioSegment(1) },
                onStop = { ttsManager.stopAllPlayback() }
            )
            ttsManager.onSleepTimerExpired = {
                viewModelScope.launch {
                    _sleepTimerExpiredEvent.emit(Unit)
                    _events.emit(AppEvent.ShowMessage("Temporizador concluído. Reprodução pausada."))
                }
            }
            ttsManager.onStatusError = { msg ->
                viewModelScope.launch {
                    _events.emit(AppEvent.ShowMessage(msg))
                }
            }
            geminiService.onGeminiActiveKeyAutoSwitched = { nextEntry ->
                viewModelScope.launch {
                    prefsStore.selectActiveGeminiApiKey(nextEntry.id)
                    _events.tryEmit(
                        AppEvent.ShowMessage(
                            "Cota atingida — alternado automaticamente para ${nextEntry.label} (${nextEntry.maskedKey()})."
                        )
                    )
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "TTS callbacks setup warning", err)
        }
        viewModelScope.launch {
            var lastAppliedPrefs: ReaderPreferences? = null
            preferences.collect { prefs ->
                runCatching {
                    val prev = lastAppliedPrefs
                    if (prev == null || prev.aiSettings != prefs.aiSettings) {
                        geminiService.userAiSettings = prefs.aiSettings
                    }
                    if (prev == null ||
                        prev.cloudSyncBooksEnabled != prefs.cloudSyncBooksEnabled ||
                        prev.cloudSyncProgressEnabled != prefs.cloudSyncProgressEnabled ||
                        prev.cloudSyncHighlightsEnabled != prefs.cloudSyncHighlightsEnabled ||
                        prev.cloudSyncHistoryEnabled != prefs.cloudSyncHistoryEnabled ||
                        prev.cloudSyncSettingsEnabled != prefs.cloudSyncSettingsEnabled
                    ) {
                        applyCloudSyncListenerStates(prefs, prev)
                    } else if (isCloudSyncEnabled && prefs.cloudSyncSettingsEnabled && initialRemoteSettingsChecked && _pendingSettingsConflict.value == null) {
                        val currentJson = prefsStore.exportSettingsJson(prefs)
                        val baseline = lastSyncedSettingsJson
                        if (baseline == null || !com.example.data.local.SettingsBackupCodec.areEquivalent(currentJson, baseline)) {
                            scheduleCloudSettingsPush(currentJson)
                        }
                    }
                    applyPrefsToTtsManager(
                        prefs = prefs,
                        previous = prev,
                        initAndroidIfNeeded = (prev == null)
                    )
                    lastAppliedPrefs = prefs
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Failed to apply preferences to TTS/AI", err)
                }
            }
        }
        viewModelScope.launch {
            var lastClockBookId = ""
            var lastClockChaptersHash = 0
            val activeAudioChapterIdFlow = ttsManager.state
                .map { it.activeChapterId }
                .distinctUntilChanged()
            combine(activeBook, activeChapters, activeAudioChapterIdFlow) { book, chapters, activeAudioChId ->
                Triple(book, chapters, activeAudioChId)
            }.collect { (book, chapters, activeAudioChId) ->
                runCatching {
                    if (book != null && chapters.isNotEmpty()) {
                        val chHash = chapters.size * 31 + chapters.first().id.hashCode() + chapters.last().contentText.length
                        if (lastClockBookId != book.id || lastClockChaptersHash != chHash) {
                            lastClockBookId = book.id
                            lastClockChaptersHash = chHash
                            val snapshot = withContext(Dispatchers.Default) {
                                chapters.sortedBy { it.chapterIndex }.map { ch ->
                                    ch.id to countWordsFast(ch.contentText).coerceAtLeast(1)
                                }
                            }
                            ttsManager.updateBookClockSnapshot(book.id, snapshot)
                        }
                    }
                    val targetChapter = if (!activeAudioChId.isNullOrBlank()) {
                        chapters.firstOrNull { it.id == activeAudioChId }
                    } else {
                        null
                    } ?: chapters.firstOrNull { it.chapterIndex == book?.currentChapterIndex }
                    ttsManager.updateNotificationMetadata(
                        bookTitle = book?.title ?: "GlowReader",
                        chapterTitle = targetChapter?.title.orEmpty(),
                        coverImagePath = book?.coverImagePath,
                        coverColorHex = book?.coverColorHex
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Failed to update TTS notification metadata", err)
                }
            }
        }
        viewModelScope.launch {
            var lastSavedBookId = ""
            var lastSavedCh = -1
            var lastSavedOff = -1
            var lastSavedMs = 0L
            var wasPlaying = false
            ttsManager.state.collect { st ->
                val book = activeBook.value
                val chapters = activeChapters.value
                val chId = st.activeChapterId
                val ch = if (book != null && chId != null) {
                    chapters.firstOrNull { it.id == chId }
                } else null
                val rawOff = (st.activeWordRange ?: st.activeSegmentRange)?.first
                val now = System.currentTimeMillis()
                val stoppedNow = wasPlaying && !st.isPlaying
                wasPlaying = st.isPlaying

                if (book != null && ch != null && rawOff != null && (st.isPlaying || stoppedNow)) {
                    val safeOff = rawOff.coerceIn(0, ch.contentText.length.coerceAtLeast(0))
                    val chChanged = book.id != lastSavedBookId || ch.chapterIndex != lastSavedCh
                    val movedEnough = kotlin.math.abs(safeOff - lastSavedOff) >= 18
                    val dueByTime = (now - lastSavedMs) >= 2400L
                    if (chChanged || stoppedNow || (movedEnough && dueByTime)) {
                        lastSavedBookId = book.id
                        lastSavedCh = ch.chapterIndex
                        lastSavedOff = safeOff
                        lastSavedMs = now
                        runCatching {
                            prefsStore.setLastListenedPosition(
                                bookId = book.id,
                                chapterIndex = ch.chapterIndex,
                                charOffset = safeOff,
                                updatedAtMillis = now
                            )
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            Log.w(TAG, "Failed to persist last listened position", err)
                        }
                    }
                }
            }
        }
    }

    private fun maybeAutoCheckFicsOnStartup() {
        viewModelScope.launch {
            runCatching {
                val prefs = prefsStore.preferences.first()
                if (prefs.autoCheckFicsOnStartup) {
                    checkAllAutoUpdateFics(silentIfNone = true)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Auto-check fics skipped on startup", err)
            }
        }
    }

    private fun applyVoiceProfileToTtsManager(profile: BookVoiceProfile) {
        ttsManager.setDialogueVoiceConfig(profile.ttsDialogueVoiceEnabled, profile.androidDialogueVoiceName)
        ttsManager.setMicrosoftVoices(profile.msNarrationVoiceShortName, profile.msDialogueVoiceShortName)
        ttsManager.setNeuralVoices(profile.ttsNeuralVoiceId, profile.ttsNeuralDialogueVoiceId)
        ttsManager.switchTtsSource(
            microsoftOnline = if (profile.ttsNeuralOfflineEnabled) false else profile.ttsUseMicrosoftOnline,
            neuralOffline = profile.ttsNeuralOfflineEnabled,
            onlineBackend = profile.ttsOnlineBackend,
            systemEnginePackage = if (!profile.ttsNeuralOfflineEnabled && !profile.ttsUseMicrosoftOnline) profile.ttsEnginePackage else null,
            preferredAndroidVoice = if (!profile.ttsNeuralOfflineEnabled && !profile.ttsUseMicrosoftOnline) profile.ttsVoiceName else null
        )
        val currentEnginePkg = ttsManager.state.value.activeEnginePackage
        if ((profile.ttsNeuralOfflineEnabled || profile.ttsUseMicrosoftOnline) &&
            !profile.ttsEnginePackage.isNullOrBlank() &&
            profile.ttsEnginePackage != currentEnginePkg
        ) {
            ttsManager.initEngine(profile.ttsEnginePackage, profile.ttsVoiceName)
        } else if (!profile.ttsVoiceName.isNullOrBlank()) {
            ttsManager.selectVoice(profile.ttsVoiceName)
        }
    }

    private suspend fun saveActiveBookVoiceProfileSnapshot(overrideTransform: (BookVoiceProfile) -> BookVoiceProfile) {
        val current = prefsStore.preferences.first()
        val targetBookId = _activeBookId.value ?: return
        val base = BookVoiceProfile(
            bookId = targetBookId,
            ttsUseMicrosoftOnline = current.ttsUseMicrosoftOnline,
            ttsOnlineBackend = current.ttsOnlineBackend,
            ttsEnginePackage = current.ttsEnginePackage,
            ttsVoiceName = current.ttsVoiceName,
            msNarrationVoiceShortName = current.msNarrationVoiceShortName,
            msDialogueVoiceShortName = current.msDialogueVoiceShortName,
            ttsDialogueVoiceEnabled = current.ttsDialogueVoiceEnabled,
            androidDialogueVoiceName = current.androidDialogueVoiceName,
            ttsNeuralOfflineEnabled = current.ttsNeuralOfflineEnabled,
            ttsNeuralVoiceId = current.ttsNeuralVoiceId,
            ttsNeuralDialogueVoiceId = current.ttsNeuralDialogueVoiceId,
            updatedAtMillis = System.currentTimeMillis()
        )
        prefsStore.saveVoiceProfileForBook(overrideTransform(base))
    }

    private fun seedStarterIfEmpty() {
        viewModelScope.launch {
            runCatching {
                val list = withContext(Dispatchers.IO) { dao.observeBooks().first() }
                if (list.isEmpty()) {
                    val starter = conversionEngine.createStarterPortugueseBook()
                    withContext(Dispatchers.IO) {
                        dao.upsertBook(starter.book)
                        starter.chapters.chunked(20).forEach { dao.upsertChapters(it) }
                    }
                    _activeBookId.value = starter.book.id
                    if (canSyncBooks) {
                        syncCloudAction("novo livro") { cloudSync.syncNewBook(starter.book) }
                    }
                } else if (_activeBookId.value == null) {
                    val initialBookId = list.first().id
                    _activeBookId.value = initialBookId
                    val prefs = prefsStore.preferences.first()
                    prefs.bookVoiceProfiles[initialBookId]?.let { savedVoice ->
                        prefsStore.applyVoiceProfileGlobally(savedVoice)
                        applyVoiceProfileToTtsManager(savedVoice)
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.e(TAG, "Failed to seed starter book", err)
            }
        }
    }

    private fun isPdfCoverNeedsRepair(book: BookEntity, includeSmartCoverUpgrade: Boolean = false): Boolean {
        if (!book.format.equals("PDF", ignoreCase = true)) return false
        if (conversionEngine.isPdfCoverQuarantined(book.id)) return false
        val localPdf = book.localFilePath ?: return false
        if (!java.io.File(localPdf).exists()) return false
        val coverPath = book.coverImagePath
        if (coverPath.isNullOrBlank()) return true
        val coverFile = java.io.File(coverPath)
        if (!coverFile.exists() || coverFile.length() < 200L) return true
        if (includeSmartCoverUpgrade && coverPath.contains("smart_cover")) return true
        return false
    }

    private fun repairMissingPdfCoversOnStartup() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                kotlinx.coroutines.delay(2500L)
                val allBooks = dao.observeBooks().first()
                for (b in allBooks) {
                    if (conversionEngine.isPdfCoverQuarantined(b.id)) {
                        val existingFile = b.coverImagePath?.let { java.io.File(it) }
                        if (existingFile == null || !existingFile.exists() || existingFile.length() < 200L) {
                            val fallback = conversionEngine.generateSmartFallbackCover(b)
                            if (fallback != null) {
                                dao.updateBookCover(b.id, fallback.first, fallback.second)
                            }
                        }
                        continue
                    }
                    if (isPdfCoverNeedsRepair(b, includeSmartCoverUpgrade = false)) {
                        val repaired = conversionEngine.ensurePdfCoverRendered(b)
                        if (repaired != null) {
                            dao.updateBookCover(b.id, repaired.first, repaired.second)
                        } else {
                            val fallback = conversionEngine.generateSmartFallbackCover(b)
                            if (fallback != null) {
                                dao.updateBookCover(b.id, fallback.first, fallback.second)
                            }
                        }
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Background PDF cover repair skipped", err)
            }
        }
    }

    private fun applyCloudSyncListenerStates(
        prefs: ReaderPreferences,
        previous: ReaderPreferences?
    ) {
        val uid = currentUserId?.takeIf { it.isNotBlank() } ?: run {
            booksSyncJob?.cancel()
            highlightsSyncJob?.cancel()
            bookmarksSyncJob?.cancel()
            readingSessionsSyncJob?.cancel()
            readingMetaSyncJob?.cancel()
            readingRemindersSyncJob?.cancel()
            appSettingsSyncJob?.cancel()
            appSettingsPushJob?.cancel()
            initialRemoteSettingsChecked = false
            lastSyncedSettingsJson = null
            _pendingSettingsConflict.value = null
            return
        }

        val syncBooksOrProgress = prefs.cloudSyncBooksEnabled || prefs.cloudSyncProgressEnabled
        if (syncBooksOrProgress) {
            if (booksSyncJob?.isActive != true) {
                booksSyncJob = viewModelScope.launch {
                    cloudSync.observeCloudBooks(uid)
                        .map<List<CloudBook>, Result<List<CloudBook>>> { Result.success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val root = firestoreError ?: error
                            Log.w(TAG, "Cloud books sync warning", root)
                            if (shouldTryRestFallback(root)) {
                                val restRes = cloudSync.fetchCloudBooksRest(uid)
                                if (restRes.isSuccess) {
                                    _cloudSyncError.value = null
                                    emit(restRes)
                                    return@catch
                                }
                                val restErr = restRes.exceptionOrNull()
                                _cloudSyncError.value = friendlyFirestoreSyncMessage(restErr ?: root)
                                emit(Result.failure(restErr ?: root))
                                return@catch
                            }
                            _cloudSyncError.value = friendlyFirestoreSyncMessage(root)
                            emit(Result.failure(root))
                        }
                        .collect { result ->
                            result.getOrNull()?.let { cloudBooks ->
                                _cloudSyncError.value = null
                                reconcileCloudBooks(cloudBooks)
                            }
                        }
                }
            }
            if (prefs.cloudSyncBooksEnabled && (previous == null || !previous.cloudSyncBooksEnabled)) {
                pushLocalBooksToCloud()
            }
        } else {
            booksSyncJob?.cancel()
            booksSyncJob = null
        }

        if (prefs.cloudSyncHighlightsEnabled) {
            if (highlightsSyncJob?.isActive != true) {
                highlightsSyncJob = viewModelScope.launch {
                    cloudSync.observeCloudHighlights(uid)
                        .map<List<CloudHighlight>, Result<List<CloudHighlight>>> { Result.success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val root = firestoreError ?: error
                            Log.w(TAG, "Cloud highlights sync warning", root)
                            if (shouldTryRestFallback(root)) {
                                val restRes = cloudSync.fetchCloudHighlightsRest(uid)
                                if (restRes.isSuccess) {
                                    _cloudSyncError.value = null
                                    emit(restRes)
                                    return@catch
                                }
                                val restErr = restRes.exceptionOrNull()
                                _cloudSyncError.value = friendlyFirestoreSyncMessage(restErr ?: root)
                                emit(Result.failure(restErr ?: root))
                                return@catch
                            }
                            _cloudSyncError.value = friendlyFirestoreSyncMessage(root)
                            emit(Result.failure(root))
                        }
                        .collect { result ->
                            result.getOrNull()?.forEach { ch ->
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        dao.upsertHighlight(
                                            HighlightEntity(
                                                id = ch.id,
                                                bookId = ch.bookId,
                                                bookTitle = ch.bookTitle,
                                                chapterIndex = ch.chapterIndex.toInt(),
                                                chapterTitle = ch.chapterTitle,
                                                startOffset = ch.startOffset.toInt(),
                                                endOffset = ch.endOffset.toInt(),
                                                selectedText = ch.selectedText,
                                                noteText = ch.noteText,
                                                colorKey = ch.colorKey,
                                                createdAtMillis = ch.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                                            )
                                        )
                                    }.onFailure { err ->
                                        if (err is CancellationException) throw err
                                        Log.w(TAG, "Failed to reconcile cloud highlight ${ch.id}", err)
                                    }
                                }
                            }
                        }
                }
            }
            if (previous == null || !previous.cloudSyncHighlightsEnabled) {
                pushLocalHighlightsToCloud()
            }
        } else {
            highlightsSyncJob?.cancel()
            highlightsSyncJob = null
        }

        if (prefs.cloudSyncProgressEnabled) {
            if (bookmarksSyncJob?.isActive != true) {
                bookmarksSyncJob = viewModelScope.launch {
                    cloudSync.observeCloudBookmarks(uid)
                        .map<List<CloudBookmark>, Result<List<CloudBookmark>>> { Result.success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val root = firestoreError ?: error
                            Log.w(TAG, "Cloud bookmarks sync warning", root)
                            if (shouldTryRestFallback(root)) {
                                val restRes = cloudSync.fetchCloudBookmarksRest(uid)
                                if (restRes.isSuccess) {
                                    _cloudSyncError.value = null
                                    emit(restRes)
                                    return@catch
                                }
                                val restErr = restRes.exceptionOrNull()
                                _cloudSyncError.value = friendlyFirestoreSyncMessage(restErr ?: root)
                                emit(Result.failure(restErr ?: root))
                                return@catch
                            }
                            _cloudSyncError.value = friendlyFirestoreSyncMessage(root)
                            emit(Result.failure(root))
                        }
                        .collect { result ->
                            result.getOrNull()?.forEach { cb ->
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        dao.upsertBookmark(
                                            BookmarkEntity(
                                                id = cb.id,
                                                bookId = cb.bookId,
                                                chapterIndex = cb.chapterIndex.toInt(),
                                                charOffset = cb.charOffset.toInt(),
                                                title = cb.title,
                                                snippet = cb.snippet,
                                                smart = cb.smart,
                                                createdAtMillis = cb.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                                            )
                                        )
                                    }.onFailure { err ->
                                        if (err is CancellationException) throw err
                                        Log.w(TAG, "Failed to reconcile cloud bookmark ${cb.id}", err)
                                    }
                                }
                            }
                        }
                }
            }
            if (previous == null || !previous.cloudSyncProgressEnabled) {
                pushLocalBookmarksToCloud()
            }
        } else {
            bookmarksSyncJob?.cancel()
            bookmarksSyncJob = null
        }

        if (prefs.cloudSyncHistoryEnabled) {
            if (readingSessionsSyncJob?.isActive != true) {
                readingSessionsSyncJob = viewModelScope.launch {
                    cloudSync.observeCloudReadingSessions(uid)
                        .catch { error ->
                            if (error is CancellationException) throw error
                            Log.w(TAG, "Cloud reading sessions sync warning", error)
                        }
                        .collect { list ->
                            withContext(Dispatchers.IO) {
                                list.forEach { cs ->
                                    runCatching {
                                        dao.upsertReadingSession(
                                            ReadingSessionEntity(
                                                id = cs.id,
                                                bookId = cs.bookId,
                                                bookTitle = cs.bookTitle,
                                                chapterIndex = cs.chapterIndex.toInt(),
                                                chapterTitle = cs.chapterTitle,
                                                mode = if (cs.mode == "AUDIO") "AUDIO" else "READ",
                                                dayKey = cs.dayKey,
                                                startedAtMillis = cs.startedAtMillis,
                                                endedAtMillis = cs.endedAtMillis,
                                                durationSeconds = cs.durationSeconds.toInt(),
                                                speechRate = cs.speechRate.toFloat(),
                                                chaptersCompletedDelta = cs.chaptersCompletedDelta.toInt()
                                            )
                                        )
                                    }
                                }
                            }
                        }
                }
            }
            if (readingMetaSyncJob?.isActive != true) {
                readingMetaSyncJob = viewModelScope.launch {
                    cloudSync.observeCloudReadingMeta(uid)
                        .catch { error ->
                            if (error is CancellationException) throw error
                            Log.w(TAG, "Cloud reading meta sync warning", error)
                        }
                        .collect { list ->
                            withContext(Dispatchers.IO) {
                                list.forEach { cm ->
                                    runCatching {
                                        dao.upsertBookReadingMeta(
                                            BookReadingMetaEntity(
                                                bookId = cm.bookId.ifBlank { cm.id },
                                                status = cm.status,
                                                startedDateKey = cm.startedDateKey,
                                                finishedDateKey = cm.finishedDateKey,
                                                targetFinishDateKey = cm.targetFinishDateKey,
                                                avgMinutesPerChapter = cm.avgMinutesPerChapter.toInt().coerceIn(3, 180),
                                                updatedAtMillis = cm.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                                            )
                                        )
                                    }
                                }
                            }
                        }
                }
            }
            if (readingRemindersSyncJob?.isActive != true) {
                readingRemindersSyncJob = viewModelScope.launch {
                    cloudSync.observeCloudReadingReminders(uid)
                        .catch { error ->
                            if (error is CancellationException) throw error
                            Log.w(TAG, "Cloud reading reminders sync warning", error)
                        }
                        .collect { list ->
                            withContext(Dispatchers.IO) {
                                val mapped = list.map { cr ->
                                    ReadingReminderEntity(
                                        id = cr.id,
                                        title = cr.title,
                                        bookId = cr.bookId,
                                        bookTitle = cr.bookTitle,
                                        hour = cr.hour.toInt().coerceIn(0, 23),
                                        minute = cr.minute.toInt().coerceIn(0, 59),
                                        daysMask = cr.daysMask.toInt() and 0b1111111,
                                        oneTimeDateKey = cr.oneTimeDateKey,
                                        autoStartAudio = cr.autoStartAudio,
                                        enabled = cr.enabled,
                                        createdAtMillis = cr.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                        updatedAtMillis = cr.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                                    )
                                }
                                mapped.forEach { dao.upsertReadingReminder(it) }
                                ReadingReminderScheduler.rescheduleAll(ttsManager.appContext, mapped)
                            }
                        }
                }
            }
            if (previous == null || !previous.cloudSyncHistoryEnabled) {
                pushLocalHistoryToCloud()
            }
        } else {
            readingSessionsSyncJob?.cancel()
            readingSessionsSyncJob = null
            readingMetaSyncJob?.cancel()
            readingMetaSyncJob = null
            readingRemindersSyncJob?.cancel()
            readingRemindersSyncJob = null
        }

        if (prefs.cloudSyncSettingsEnabled) {
            if (appSettingsSyncJob?.isActive != true) {
                appSettingsSyncJob = viewModelScope.launch {
                    cloudSync.observeCloudAppSettings(uid)
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            Log.w(TAG, "Cloud app settings sync warning", firestoreError ?: error)
                        }
                        .collect { remote ->
                            val remoteJson = remote?.payloadJson?.trim().orEmpty()
                            if (remoteJson.length >= 2) {
                                val remoteUpdatedAt = remote?.clientUpdatedAtMillis?.takeIf { it > 0L }
                                    ?: remote?.updatedAt?.toDate()?.time
                                    ?: System.currentTimeMillis()
                                handleIncomingRemoteSettings(
                                    remoteJson = remoteJson,
                                    remoteUpdatedAtMillis = remoteUpdatedAt
                                )
                                initialRemoteSettingsChecked = true
                            } else {
                                initialRemoteSettingsChecked = true
                                // First sign-in with no remote settings yet: push local settings.
                                val localJson = prefsStore.exportSettingsJson(preferences.value)
                                scheduleCloudSettingsPush(localJson)
                            }
                        }
                }
            } else if (previous == null || !previous.cloudSyncSettingsEnabled) {
                val localJson = prefsStore.exportSettingsJson(prefs)
                if (localJson != lastSyncedSettingsJson && _pendingSettingsConflict.value == null) {
                    scheduleCloudSettingsPush(localJson)
                }
            }
        } else {
            appSettingsSyncJob?.cancel()
            appSettingsSyncJob = null
            appSettingsPushJob?.cancel()
            appSettingsPushJob = null
            _pendingSettingsConflict.value = null
        }
    }

    private suspend fun handleIncomingRemoteSettings(
        remoteJson: String,
        remoteUpdatedAtMillis: Long
    ) {
        val codec = com.example.data.local.SettingsBackupCodec
        val localJson = prefsStore.exportSettingsJson(preferences.value)
        val decision = codec.decideSyncAction(
            localJson = localJson,
            remoteJson = remoteJson,
            lastSyncedBaselineJson = lastSyncedSettingsJson,
            initialRemoteChecked = initialRemoteSettingsChecked
        )
        when (decision) {
            com.example.data.local.SettingsBackupCodec.SettingsSyncDecision.NO_CHANGE -> {
                lastSyncedSettingsJson = remoteJson
                _pendingSettingsConflict.value = null
            }
            com.example.data.local.SettingsBackupCodec.SettingsSyncDecision.APPLY_REMOTE -> {
                lastSyncedSettingsJson = remoteJson
                _pendingSettingsConflict.value = null
                runCatching { prefsStore.importSettingsJson(remoteJson) }
                recordLastBackupInfo(
                    channel = "Nuvem",
                    sizeBytes = remoteJson.toByteArray(Charsets.UTF_8).size.toLong(),
                    timestampMillis = remoteUpdatedAtMillis
                )
            }
            com.example.data.local.SettingsBackupCodec.SettingsSyncDecision.PROMPT_CONFLICT -> {
                val diff = codec.computeDiffSummary(localJson, remoteJson)
                if (diff.changedCount == 0) {
                    lastSyncedSettingsJson = remoteJson
                    _pendingSettingsConflict.value = null
                } else {
                    _pendingSettingsConflict.value = com.example.data.local.SettingsBackupCodec.PendingSettingsConflict(
                        localJson = localJson,
                        remoteJson = remoteJson,
                        remoteUpdatedAtMillis = remoteUpdatedAtMillis,
                        localSizeBytes = localJson.toByteArray(Charsets.UTF_8).size.toLong(),
                        remoteSizeBytes = remoteJson.toByteArray(Charsets.UTF_8).size.toLong(),
                        diffSummary = diff
                    )
                }
            }
        }
    }

    fun keepLocalSettingsConflict() {
        val conflict = _pendingSettingsConflict.value ?: return
        _pendingSettingsConflict.value = null
        initialRemoteSettingsChecked = true
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val payloadJson = prefsStore.exportSettingsJson(preferences.value).ifBlank { conflict.localJson }
            val res = cloudSync.saveAppSettings(
                payloadJson = payloadJson,
                schemaVersion = com.example.data.local.SettingsBackupCodec.SCHEMA_VERSION,
                clientUpdatedAtMillis = now
            )
            if (res.isSuccess) {
                lastSyncedSettingsJson = payloadJson
                recordLastBackupInfo(
                    channel = "Nuvem",
                    sizeBytes = payloadJson.toByteArray(Charsets.UTF_8).size.toLong(),
                    timestampMillis = now
                )
                _events.emit(AppEvent.ShowMessage("Definições deste telemóvel mantidas e enviadas para a nuvem."))
            } else {
                _pendingSettingsConflict.value = conflict
                _events.emit(AppEvent.ShowMessage("Não foi possível enviar as definições locais para a nuvem."))
            }
        }
    }

    fun useCloudSettingsConflict() {
        val conflict = _pendingSettingsConflict.value ?: return
        _pendingSettingsConflict.value = null
        initialRemoteSettingsChecked = true
        viewModelScope.launch {
            val applied = runCatching {
                lastSyncedSettingsJson = conflict.remoteJson
                prefsStore.importSettingsJson(conflict.remoteJson)
            }.isSuccess
            if (applied) {
                recordLastBackupInfo(
                    channel = "Nuvem",
                    sizeBytes = conflict.remoteSizeBytes,
                    timestampMillis = conflict.remoteUpdatedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                )
                _events.emit(AppEvent.ShowMessage("Definições da nuvem aplicadas neste telemóvel."))
            } else {
                _pendingSettingsConflict.value = conflict
                _events.emit(AppEvent.ShowMessage("Falha ao aplicar as definições da nuvem."))
            }
        }
    }

    private fun scheduleCloudSettingsPush(payloadJson: String) {
        if (!canSyncSettings || _pendingSettingsConflict.value != null) return
        appSettingsPushJob?.cancel()
        appSettingsPushJob = viewModelScope.launch {
            delay(1_500L)
            if (!canSyncSettings || _pendingSettingsConflict.value != null) return@launch
            val now = System.currentTimeMillis()
            val res = cloudSync.saveAppSettings(
                payloadJson = payloadJson,
                schemaVersion = com.example.data.local.SettingsBackupCodec.SCHEMA_VERSION,
                clientUpdatedAtMillis = now
            )
            if (res.isSuccess) {
                lastSyncedSettingsJson = payloadJson
                recordLastBackupInfo(
                    channel = "Nuvem",
                    sizeBytes = payloadJson.toByteArray(Charsets.UTF_8).size.toLong(),
                    timestampMillis = now
                )
            }
        }
    }

    private fun pushLocalBooksToCloud() {
        if (!canSyncBooks) return
        viewModelScope.launch {
            runCatching {
                val localBooks = withContext(Dispatchers.IO) { dao.observeBooks().first() }
                for (b in localBooks) {
                    if (!canSyncBooks) break
                    syncCloudAction("livro") { cloudSync.syncNewBook(b) }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Local books cloud sync skipped/partial", err)
            }
        }
    }

    private fun pushLocalHighlightsToCloud() {
        if (!canSyncHighlights) return
        viewModelScope.launch {
            runCatching {
                val localHighlights = withContext(Dispatchers.IO) { dao.observeAllHighlights().first() }
                for (hl in localHighlights) {
                    if (!canSyncHighlights) break
                    syncCloudAction("destaque") { cloudSync.saveHighlight(hl) }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Local highlights cloud sync skipped/partial", err)
            }
        }
    }

    private fun pushLocalBookmarksToCloud() {
        if (!canSyncProgress) return
        viewModelScope.launch {
            runCatching {
                val localBookmarks = withContext(Dispatchers.IO) { dao.observeAllBookmarks().first() }
                for (bm in localBookmarks) {
                    if (!canSyncProgress) break
                    syncCloudAction("marcador") { cloudSync.saveBookmark(bm) }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Local bookmarks cloud sync skipped/partial", err)
            }
        }
    }

    private suspend fun reconcileCloudBooks(cloudBooks: List<CloudBook>) {
        val allowBooks = canSyncBooks
        val allowProgress = canSyncProgress
        if (!allowBooks && !allowProgress) return
        withContext(Dispatchers.IO) {
            for (cb in cloudBooks) {
                val local = dao.getBookById(cb.id)
                val cloudLastRead = cb.lastReadAt?.toDate()?.time ?: 0L
                if (local == null) {
                    if (allowBooks) {
                        dao.upsertBook(
                            BookEntity(
                                id = cb.id,
                                title = cb.title,
                                author = cb.author,
                                format = cb.format,
                                coverColorHex = cb.coverColorHex,
                                sourceUrl = cb.sourceUrl,
                                collectionTag = cb.collectionTag,
                                totalChapters = cb.totalChapters.toInt().coerceAtLeast(1),
                                currentChapterIndex = cb.currentChapterIndex.toInt(),
                                currentCharOffset = cb.currentCharOffset.toInt(),
                                progressPercent = if (cb.progressPercent.isFinite()) cb.progressPercent.coerceIn(0.0, 1.0) else 0.0,
                                isOfflineAvailable = false,
                                lastReadAtMillis = cloudLastRead
                            )
                        )
                    }
                } else if (allowProgress && cloudLastRead > local.lastReadAtMillis + 2000L) {
                    dao.updateProgress(
                        bookId = local.id,
                        chapterIndex = cb.currentChapterIndex.toInt().coerceIn(0, (local.totalChapters - 1).coerceAtLeast(0)),
                        charOffset = cb.currentCharOffset.toInt(),
                        progress = if (cb.progressPercent.isFinite()) cb.progressPercent.coerceIn(0.0, 1.0) else 0.0,
                        timestamp = cloudLastRead
                    )
                }
            }
        }
    }

    fun openBook(bookId: String, targetChapter: Int? = null, targetCharOffset: Int? = null) {
        viewModelScope.launch {
            if (_chapterRepeatState.value.bookId != null && _chapterRepeatState.value.bookId != bookId) {
                _chapterRepeatState.value = ChapterRepeatState()
            }
            if (_paragraphRepeatState.value.bookId != null && _paragraphRepeatState.value.bookId != bookId) {
                _paragraphRepeatState.value = ParagraphRepeatState()
            }
            val book = withContext(Dispatchers.IO) { dao.getBookById(bookId) } ?: return@launch
            var chapters = withContext(Dispatchers.IO) { dao.getChaptersForBookSafe(bookId) }
            if (chapters.isEmpty() && !book.sourceUrl.isNullOrBlank()) {
                beginBlockingImport()
                val res = try {
                    conversionEngine.importFromWebUrl(
                        rawUrl = book.sourceUrl,
                        autoUpdateOverride = book.autoUpdateChapters,
                        deferPostProcessing = true
                    )
                } finally {
                    endBlockingImport()
                }
                res.onSuccess { bundle ->
                    val updatedChapters = bundle.chapters.mapIndexed { idx, ch ->
                        ch.copy(id = "${book.id}_$idx", bookId = book.id)
                    }
                    withContext(Dispatchers.IO + NonCancellable) {
                        updatedChapters.chunked(10).forEach { dao.upsertChapters(it) }
                        dao.upsertBook(
                            book.copy(
                                totalChapters = updatedChapters.size,
                                isOfflineAvailable = true,
                                coverImagePath = bundle.book.coverImagePath ?: book.coverImagePath,
                                coverColorHex = bundle.book.coverColorHex
                            )
                        )
                    }
                    chapters = updatedChapters
                }.onFailure { err ->
                    _events.emit(AppEvent.ShowMessage("Modo nuvem: conecte-se para baixar '${book.title}' (${err.localizedMessage})."))
                }
            }

            if (book.newChaptersCount > 0) {
                withContext(Dispatchers.IO) { dao.clearNewChaptersBadge(bookId) }
            }

            runCatching {
                val isAudioCurrentlyPlaying = ttsManager.state.value.isPlaying || ttsManager.notesAudioState.value.isPlaying
                val savedBookVoice = prefsStore.preferences.first().bookVoiceProfiles[bookId]
                if (savedBookVoice != null && !isAudioCurrentlyPlaying) {
                    prefsStore.applyVoiceProfileGlobally(savedBookVoice)
                    applyVoiceProfileToTtsManager(savedBookVoice)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Failed to restore per-book voice profile for $bookId", err)
            }

            val resolvedChapterIdx: Int
            val resolvedOffset: Int
            if (targetChapter != null) {
                val matched = chapters.firstOrNull { it.chapterIndex == targetChapter }
                    ?: chapters.getOrNull(targetChapter.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))
                resolvedChapterIdx = matched?.chapterIndex ?: targetChapter.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                resolvedOffset = (targetCharOffset ?: 0).coerceAtLeast(0)
                val listPos = chapters.indexOfFirst { it.chapterIndex == resolvedChapterIdx }.takeIf { it >= 0 } ?: 0
                val progress = if (chapters.isEmpty()) 0.0 else (listPos + 1).toDouble() / chapters.size
                withContext(Dispatchers.IO) {
                    dao.updateProgress(bookId, resolvedChapterIdx, resolvedOffset, progress, System.currentTimeMillis())
                }
                if (canSyncProgress) {
                    syncCloudAction("progresso") {
                        cloudSync.updateReadingProgress(bookId, resolvedChapterIdx, resolvedOffset, progress)
                    }
                }
            } else {
                val listenedPos = runCatching {
                    prefsStore.preferences.first().lastListenedPositions[bookId]
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Failed to read last listened position for $bookId", err)
                }.getOrNull()
                val (pickedCh, pickedOff) = ReaderPreferencesStore.resolveMostRecentPosition(
                    readChapterIndex = book.currentChapterIndex,
                    readCharOffset = book.currentCharOffset,
                    readUpdatedAtMillis = book.lastReadAtMillis,
                    listened = listenedPos
                )
                val matched = chapters.firstOrNull { it.chapterIndex == pickedCh }
                    ?: chapters.getOrNull(pickedCh.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))
                resolvedChapterIdx = matched?.chapterIndex ?: pickedCh.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                resolvedOffset = pickedOff.coerceAtLeast(0)
                if (resolvedChapterIdx != book.currentChapterIndex || resolvedOffset != book.currentCharOffset) {
                    val listPos = chapters.indexOfFirst { it.chapterIndex == resolvedChapterIdx }.takeIf { it >= 0 } ?: 0
                    val progress = if (chapters.isEmpty()) 0.0 else (listPos + 1).toDouble() / chapters.size
                    withContext(Dispatchers.IO) {
                        dao.updateProgress(
                            bookId,
                            resolvedChapterIdx,
                            resolvedOffset,
                            progress,
                            maxOf(book.lastReadAtMillis, listenedPos?.updatedAtMillis ?: 0L)
                        )
                    }
                }
            }

            val targetCh = chapters.firstOrNull { it.chapterIndex == resolvedChapterIdx }
                ?: chapters.getOrNull(resolvedChapterIdx.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))
            val targetListIdx = chapters.indexOfFirst { it.chapterIndex == (targetCh?.chapterIndex ?: resolvedChapterIdx) }
                .takeIf { it >= 0 } ?: 0
            if (targetCh != null && resolvedOffset > 0 && targetCh.contentText.isNotEmpty()) {
                val ratio = (resolvedOffset.toFloat() / targetCh.contentText.length.toFloat()).coerceIn(0f, 1f)
                _pendingScrollRatio.value = ratio
                _pendingScrollTarget.value = PendingScrollTarget(targetCh.chapterIndex, resolvedOffset, ratio)
            } else if (targetChapter != null || targetListIdx > 0 || resolvedChapterIdx > 0) {
                _pendingScrollRatio.value = 0f
                _pendingScrollTarget.value = PendingScrollTarget(targetCh?.chapterIndex ?: resolvedChapterIdx, 0, 0f)
            } else {
                _pendingScrollRatio.value = null
                _pendingScrollTarget.value = null
            }

            if (_activeBookId.value != bookId) {
                _geminiChatMessages.value = emptyList()
                _bookSearchQuery.value = ""
                _smartIndexState.value = AiTaskState.Idle
            }
            preloadedBookChapters = bookId to chapters
            _activeBookId.value = bookId
            _showTranslatedChapter.value = (preferences.value.translationDisplayMode == TranslationDisplayMode.TRANSLATED)
            _smartInsightState.value = AiTaskState.Idle
            _translationState.value = targetCh?.let { chapterTranslationStatesById[it.id] } ?: AiTaskState.Idle
            _events.emit(AppEvent.OpenBookInReader(bookId))
            ensureBookStartedMeta(bookId)
            scheduleBackgroundPdfRepair(book, chapters)
            scheduleAutoBookOrganization(bookId)
            triggerPreloadForChapter(targetCh)
        }
    }

    private fun scheduleBackgroundPdfRepair(book: BookEntity, initialChapters: List<ChapterEntity>) {
        if (!book.format.equals("PDF", ignoreCase = true)) return
        pdfRepairJob?.cancel()
        pdfRepairJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (isPdfCoverNeedsRepair(book, includeSmartCoverUpgrade = true)) {
                    conversionEngine.ensurePdfCoverRendered(book)?.let { (cPath, cHex) ->
                        dao.updateBookCover(book.id, cPath, cHex)
                    }
                }
                if (repairedPdfOutlineBookIds.add(book.id)) {
                    val repaired = conversionEngine.repairPdfChaptersFromOutlinesIfNeeded(book, initialChapters)
                    if (repaired != null) {
                        val changedOnly = if (repaired.size == initialChapters.size) {
                            initialChapters.zip(repaired).mapNotNull { (old, neu) ->
                                if (old != neu) neu else null
                            }
                        } else {
                            repaired
                        }
                        if (changedOnly.isNotEmpty()) {
                            withContext(NonCancellable) {
                                changedOnly.chunked(25).forEach { dao.upsertChapters(it) }
                            }
                        }
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Background PDF repair skipped for ${book.id}", err)
            }
        }
    }

    fun updateBookSearchQuery(query: String) {
        _bookSearchQuery.value = query
    }

    fun jumpToSearchMatch(match: ChapterSearchMatch) {
        jumpToLocation(match.chapterIndex, match.matchOffset)
    }

    fun jumpToLocation(chapterIndex: Int, charOffset: Int) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        val targetChapter = chapters.firstOrNull { it.chapterIndex == chapterIndex }
            ?: chapters.getOrNull(chapterIndex)
        val resolvedChIdx = targetChapter?.chapterIndex ?: chapterIndex
        val safeCharOffset = charOffset.coerceAtLeast(0)
        val ratio = if (targetChapter != null && targetChapter.contentText.isNotEmpty()) {
            (safeCharOffset.toFloat() / targetChapter.contentText.length.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        _pendingScrollRatio.value = ratio
        _pendingScrollTarget.value = PendingScrollTarget(resolvedChIdx, safeCharOffset, ratio)
        if (resolvedChIdx != book.currentChapterIndex) {
            selectChapter(resolvedChIdx, charOffset = safeCharOffset, stopPlayback = false)
        } else {
            saveReadingPosition(resolvedChIdx, safeCharOffset)
        }
    }

    fun saveReadingPosition(chapterIndex: Int, charOffset: Int) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        if (chapters.isEmpty()) return
        val listIdx = chapters.indexOfFirst { it.chapterIndex == chapterIndex }
            .takeIf { it >= 0 }
            ?: chapterIndex.coerceIn(0, chapters.lastIndex)
        val targetChapter = chapters[listIdx]
        val chLen = targetChapter.contentText.length.coerceAtLeast(1)
        val safeOffset = charOffset.coerceIn(0, chLen)
        val withinChFraction = (safeOffset.toDouble() / chLen.toDouble()).coerceIn(0.0, 1.0)
        val progress = ((listIdx.toDouble() + withinChFraction.coerceAtLeast(0.05)) / chapters.size.toDouble())
            .coerceIn(0.0, 1.0)
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.updateProgress(book.id, targetChapter.chapterIndex, safeOffset, progress, now)
            }
            if (canSyncProgress) {
                syncCloudAction("progresso") {
                    cloudSync.updateReadingProgress(book.id, targetChapter.chapterIndex, safeOffset, progress)
                }
            }
        }
    }

    fun consumePendingScrollRatio() {
        _pendingScrollRatio.value = null
        _pendingScrollTarget.value = null
    }

    fun sendGeminiReaderMessage(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank()) return
        val book = activeBook.value ?: return
        val chapter = activeChapters.value.getOrNull(book.currentChapterIndex) ?: return

        val userMsg = GeminiChatMessage(
            id = "u_${UUID.randomUUID().toString().take(8)}",
            role = "user",
            text = trimmed
        )
        val assistantMsgId = "a_${UUID.randomUUID().toString().take(8)}"
        val historyPairs = _geminiChatMessages.value.map { it.role to it.text }

        _geminiChatMessages.update {
            it + userMsg + GeminiChatMessage(
                id = assistantMsgId,
                role = "assistant",
                text = "",
                isStreaming = true
            )
        }

        viewModelScope.launch {
            val accumulated = StringBuilder()
            try {
                geminiService.askChapterQuestionStream(
                    bookTitle = book.title,
                    chapterTitle = chapter.title,
                    chapterText = chapter.contentText,
                    history = historyPairs,
                    question = trimmed
                ).collect { chunk ->
                    accumulated.append(chunk)
                    val currentText = accumulated.toString()
                    _geminiChatMessages.update { list ->
                        list.map { msg ->
                            if (msg.id == assistantMsgId) msg.copy(text = currentText, isStreaming = true) else msg
                        }
                    }
                }
                val finalText = accumulated.toString().trim().ifBlank {
                    "Não consegui gerar uma resposta para esta pergunta."
                }
                _geminiChatMessages.update { list ->
                    list.map { msg ->
                        if (msg.id == assistantMsgId) msg.copy(text = finalText, isStreaming = false) else msg
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errMsg = "Não foi possível consultar a IA agora: ${e.localizedMessage ?: "tente novamente."}"
                _geminiChatMessages.update { list ->
                    list.map { msg ->
                        if (msg.id == assistantMsgId) msg.copy(text = errMsg, isStreaming = false) else msg
                    }
                }
            }
        }
    }

    fun regenerateGeminiReaderMessage(assistantMessageId: String) {
        val currentList = _geminiChatMessages.value
        val targetIdx = currentList.indexOfFirst { it.id == assistantMessageId && it.role == "assistant" }
        if (targetIdx < 0) return
        if (currentList[targetIdx].isStreaming) return
        val userIdx = (targetIdx - 1 downTo 0).firstOrNull { currentList[it].role == "user" } ?: return
        val question = currentList[userIdx].text.trim()
        if (question.isBlank()) return
        val book = activeBook.value ?: return
        val chapter = activeChapters.value.getOrNull(book.currentChapterIndex) ?: return

        val historyPairs = currentList.take(userIdx).map { it.role to it.text }
        _geminiChatMessages.update { list ->
            list.map { msg ->
                if (msg.id == assistantMessageId) msg.copy(text = "", isStreaming = true) else msg
            }
        }

        viewModelScope.launch {
            val accumulated = StringBuilder()
            try {
                geminiService.askChapterQuestionStream(
                    bookTitle = book.title,
                    chapterTitle = chapter.title,
                    chapterText = chapter.contentText,
                    history = historyPairs,
                    question = question
                ).collect { chunk ->
                    accumulated.append(chunk)
                    val currentText = accumulated.toString()
                    _geminiChatMessages.update { list ->
                        list.map { msg ->
                            if (msg.id == assistantMessageId) msg.copy(text = currentText, isStreaming = true) else msg
                        }
                    }
                }
                val finalText = accumulated.toString().trim().ifBlank {
                    "Não consegui gerar uma resposta para esta pergunta."
                }
                _geminiChatMessages.update { list ->
                    list.map { msg ->
                        if (msg.id == assistantMessageId) msg.copy(text = finalText, isStreaming = false) else msg
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errMsg = "Não foi possível consultar a IA agora: ${e.localizedMessage ?: "tente novamente."}"
                _geminiChatMessages.update { list ->
                    list.map { msg ->
                        if (msg.id == assistantMessageId) msg.copy(text = errMsg, isStreaming = false) else msg
                    }
                }
            }
        }
    }

    fun clearGeminiChat() {
        _geminiChatMessages.value = emptyList()
    }

    fun importFile(uri: Uri) {
        importFiles(listOf(uri))
    }

    fun importFiles(uris: List<Uri>) {
        val distinctUris = uris.distinct()
        if (distinctUris.isEmpty()) return
        val appCtx = ttsManager.appContext
        distinctUris.forEach { uri ->
            runCatching {
                appCtx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        viewModelScope.launch {
            fileImportMutex.withLock {
                val total = distinctUris.size
                val taskId = "file_import_${System.nanoTime()}"
                beginBlockingImport()
                var successCount = 0
                var failCount = 0
                var lastSavedBook: BookEntity? = null
                var lastChapters: List<ChapterEntity>? = null
                try {
                    for ((idx, uri) in distinctUris.withIndex()) {
                        if (total > 1) {
                            updateWebImportTask(
                                taskId = taskId,
                                progress = (idx + 1) to total,
                                stageText = "Importando livro ${idx + 1} de $total..."
                            )
                            val rt = Runtime.getRuntime()
                            val freeHeap = (rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())).coerceAtLeast(0L)
                            if (freeHeap < 64L * 1024L * 1024L) {
                                // Release cached chapters from previously imported books so sequential parsing stays safe.
                                if (preloadedBookChapters?.first != _activeBookId.value) {
                                    preloadedBookChapters = null
                                }
                                runCatching { System.gc() }
                            }
                        }
                        try {
                            val result = conversionEngine.importFromUri(uri)
                            result.onSuccess { bundle ->
                                val savedBook = bundle.book.copy(
                                    totalChapters = bundle.chapters.size.coerceAtLeast(1),
                                    isOfflineAvailable = true
                                )
                                withContext(Dispatchers.IO + NonCancellable) {
                                    bundle.chapters.chunked(25).forEach { batch ->
                                        dao.upsertChapters(batch)
                                    }
                                    dao.upsertBook(savedBook)
                                }
                                _lastAddedBookEvent.value = savedBook.id to System.nanoTime()
                                successCount++
                                lastSavedBook = savedBook
                                lastChapters = if (total == 1 || bundle.chapters.size <= 100) {
                                    bundle.chapters
                                } else {
                                    null
                                }
                                if (canSyncBooks) {
                                    viewModelScope.launch(Dispatchers.IO) {
                                        syncCloudAction("importação") { cloudSync.syncNewBook(savedBook) }
                                    }
                                }
                                if (total == 1 && bundle.chapters.size <= 120) {
                                    scheduleAutoBookOrganization(savedBook.id)
                                }
                            }.onFailure { err ->
                                failCount++
                                if (total == 1) {
                                    _events.emit(
                                        AppEvent.ShowMessage(
                                            err.localizedMessage ?: "Erro ao importar documento."
                                        )
                                    )
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (oom: OutOfMemoryError) {
                            failCount++
                            Log.e(TAG, "OutOfMemoryError during file import ($idx/$total)", oom)
                            if (preloadedBookChapters?.first != _activeBookId.value) {
                                preloadedBookChapters = null
                            }
                            runCatching { System.gc() }
                            if (total == 1) {
                                _events.emit(
                                    AppEvent.ShowMessage(
                                        "Memória insuficiente para processar este ficheiro grande. Tente um ficheiro menor ou convertido."
                                    )
                                )
                            }
                        } catch (t: Throwable) {
                            failCount++
                            Log.e(TAG, "Unexpected error saving imported file ($idx/$total)", t)
                            if (total == 1) {
                                _events.emit(
                                    AppEvent.ShowMessage(
                                        t.localizedMessage ?: "Erro ao importar documento grande."
                                    )
                                )
                            }
                        }
                    }

                    val singleBook = lastSavedBook
                    if (total == 1 && singleBook != null) {
                        val singleChapters = lastChapters.orEmpty()
                        if (singleChapters.isNotEmpty()) {
                            preloadedBookChapters = singleBook.id to singleChapters
                        }
                        _activeBookId.value = singleBook.id
                        _geminiChatMessages.value = emptyList()
                        _events.emit(AppEvent.ShowMessage("Livro '${singleBook.title}' importado e salvo offline!"))
                        _events.emit(AppEvent.OpenBookInReader(singleBook.id))
                        if (singleBook.format == "PDF") {
                            _pendingPdfModeChoiceBookId.value = singleBook.id
                        }
                    } else if (total > 1) {
                        if (singleBook != null && lastChapters != null) {
                            preloadedBookChapters = singleBook.id to lastChapters
                        }
                        val summary = when {
                            successCount > 0 && failCount == 0 ->
                                "$successCount livros importados e salvos offline na biblioteca!"
                            successCount > 0 ->
                                "$successCount de $total livros importados ($failCount não puderam ser abertos)."
                            else ->
                                "Não foi possível importar os arquivos selecionados."
                        }
                        _events.emit(AppEvent.ShowMessage(summary))
                    }
                } finally {
                    finishWebImportTask(taskId)
                    endBlockingImport()
                }
            }
        }
    }

    fun importCopiedText(title: String, body: String) {
        val cleanBody = body.trim()
        if (cleanBody.isBlank()) {
            viewModelScope.launch { _events.emit(AppEvent.ShowMessage("Cole algum texto antes de criar o livro.")) }
            return
        }
        val cleanTitle = title.trim().ifBlank {
            cleanBody.lineSequence().firstOrNull { it.isNotBlank() }?.take(48)?.trim().orEmpty().ifBlank { "Texto colado" }
        }
        viewModelScope.launch {
            val bookId = "txt_${System.currentTimeMillis()}"
            val book = BookEntity(
                id = bookId,
                title = cleanTitle,
                author = "Texto colado",
                format = "TXT",
                collectionTag = "Textos",
                totalChapters = 1,
                currentChapterIndex = 0,
                currentCharOffset = 0,
                progressPercent = 0.0,
                pdfReflowEnabled = true,
                isOfflineAvailable = true,
                lastReadAtMillis = System.currentTimeMillis()
            )
            val chapter = ChapterEntity(
                id = "${bookId}_0",
                bookId = bookId,
                chapterIndex = 0,
                title = cleanTitle,
                contentText = cleanBody
            )
            withContext(Dispatchers.IO) {
                dao.upsertChapter(chapter)
                dao.upsertBook(book)
            }
            _lastAddedBookEvent.value = bookId to System.nanoTime()
            _activeBookId.value = bookId
            _geminiChatMessages.value = emptyList()
            _smartIndexState.value = AiTaskState.Idle
            _events.emit(AppEvent.OpenBookInReader(bookId))
            _events.emit(AppEvent.ShowMessage("'$cleanTitle' adicionado à biblioteca e aberto!"))
            if (canSyncBooks) {
                viewModelScope.launch(Dispatchers.IO) {
                    syncCloudAction("texto colado") { cloudSync.syncNewBook(book) }
                }
            }
        }
    }

    fun importWebUrl(url: String, autoUpdate: Boolean? = null) {
        val urls = url.split(Regex("[\\r\\n]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (urls.isEmpty()) return
        if (urls.size > 1) {
            com.example.engine.DownloadNotificationBridge.downloadScope.launch {
                webImportMutex.withLock {
                    val total = urls.size
                    val batchTaskId = "web_batch_${System.nanoTime()}"
                    var okCount = 0
                    try {
                        for ((idx, singleUrl) in urls.withIndex()) {
                            updateWebImportTask(
                                taskId = batchTaskId,
                                progress = (idx + 1) to total,
                                stageText = "Baixando link ${idx + 1} de $total..."
                            )
                            val ok = runSingleWebImport(singleUrl, autoUpdate, autoOpenInReader = false)
                            if (ok) okCount++
                        }
                        _events.emit(
                            AppEvent.ShowMessage(
                                if (okCount > 0) "$okCount de $total links salvos na biblioteca!"
                                else "Não foi possível importar os links informados."
                            )
                        )
                    } finally {
                        finishWebImportTask(batchTaskId)
                    }
                }
            }
            return
        }
        val cleanUrl = urls.first()
        com.example.engine.DownloadNotificationBridge.downloadScope.launch {
            webImportMutex.withLock {
                runSingleWebImport(cleanUrl, autoUpdate, autoOpenInReader = true)
            }
        }
    }

    private suspend fun runSingleWebImport(
        cleanUrl: String,
        autoUpdate: Boolean?,
        autoOpenInReader: Boolean
    ): Boolean {
        val taskId = "web_import:${cleanUrl.hashCode()}:${System.nanoTime()}"
        val appCtx = ttsManager.appContext
        val currentJob = kotlinx.coroutines.currentCoroutineContext()[Job]
        updateWebImportTask(
            taskId = taskId,
            progress = null,
            stageText = "Conectando e analisando link..."
        )
        com.example.engine.DownloadNotificationBridge.updateTask(
            context = appCtx,
            taskId = taskId,
            title = "Baixando livro da web",
            detail = cleanUrl.take(64),
            progress = 0.05f,
            indeterminate = true,
            forceNotify = true,
            onCancel = { currentJob?.cancel() }
        )
        val result = try {
            conversionEngine.importFromWebUrl(
                rawUrl = cleanUrl,
                autoUpdateOverride = autoUpdate,
                deferPostProcessing = true,
                onProgress = { current, total ->
                    val safeTotal = total.coerceAtLeast(1)
                    val frac = (current.toFloat() / safeTotal).coerceIn(0f, 1f)
                    val stage = if (total > 0 && current >= total) {
                        "Finalizando e preparando capítulos..."
                    } else if (total > 0) {
                        "Extraindo episódio $current de $safeTotal..."
                    } else {
                        "Conectando e analisando link..."
                    }
                    updateWebImportTask(
                        taskId = taskId,
                        progress = if (total > 0) current to total else null,
                        stageText = stage
                    )
                    com.example.engine.DownloadNotificationBridge.updateTask(
                        context = appCtx,
                        taskId = taskId,
                        title = "Baixando livro da web",
                        detail = if (total > 0) "Capítulo $current de $safeTotal" else cleanUrl.take(64),
                        progress = frac,
                        indeterminate = total <= 0,
                        onCancel = { currentJob?.cancel() }
                    )
                },
                onStage = { stage ->
                    updateWebImportTask(
                        taskId = taskId,
                        progress = null,
                        stageText = stage
                    )
                }
            )
        } catch (e: CancellationException) {
            finishWebImportTask(taskId)
            com.example.engine.DownloadNotificationBridge.cancelTask(
                context = appCtx,
                taskId = taskId,
                cancelledTitle = "Download cancelado",
                cancelledDetail = "O download do livro da web foi cancelado."
            )
            _events.tryEmit(AppEvent.ShowMessage("Download do livro da web cancelado."))
            throw e
        } catch (t: Throwable) {
            finishWebImportTask(taskId)
            if (t is OutOfMemoryError) runCatching { System.gc() }
            val msg = t.localizedMessage ?: "Não foi possível importar o link."
            com.example.engine.DownloadNotificationBridge.failTask(
                context = appCtx,
                taskId = taskId,
                errorTitle = "Erro ao baixar livro",
                errorDetail = msg
            )
            if (autoOpenInReader) _events.emit(AppEvent.ShowMessage(msg))
            return false
        }
        var succeeded = false
        result.onSuccess { bundle ->
            updateWebImportTask(
                taskId = taskId,
                progress = null,
                stageText = "Salvando '${bundle.book.title.take(36)}' na biblioteca..."
            )
            withContext(Dispatchers.IO + NonCancellable) {
                bundle.chapters.chunked(20).forEach { dao.upsertChapters(it) }
                dao.upsertBook(bundle.book)
            }
            if (autoOpenInReader || bundle.chapters.size <= 100) {
                preloadedBookChapters = bundle.book.id to bundle.chapters
            }
            _lastAddedBookEvent.value = bundle.book.id to System.nanoTime()
            finishWebImportTask(taskId)
            succeeded = true

            val isUserListeningElsewhere = ttsManager.state.value.isPlaying ||
                ttsManager.notesAudioState.value.isPlaying ||
                (_activeBookId.value != null && _activeBookId.value != bundle.book.id)

            val msg = if (bundle.chapters.size > 1 && bundle.book.collectionTag == "Fanfics") {
                "Fanfic '${bundle.book.title}' adicionada com ${bundle.chapters.size} capítulos!"
            } else {
                "Livro '${bundle.book.title}' salvo offline na biblioteca!"
            }
            com.example.engine.DownloadNotificationBridge.completeTask(
                context = appCtx,
                taskId = taskId,
                completionTitle = bundle.book.title,
                completionDetail = msg
            )
            if (autoOpenInReader && !isUserListeningElsewhere) {
                _activeBookId.value = bundle.book.id
                _geminiChatMessages.value = emptyList()
                _smartIndexState.value = AiTaskState.Idle
                _events.emit(AppEvent.OpenBookInReader(bundle.book.id))
            }
            if (autoOpenInReader) {
                _events.emit(AppEvent.ShowMessage(msg))
            }

            com.example.engine.DownloadNotificationBridge.downloadScope.launch {
                var latestBook = bundle.book
                val remoteCover = bundle.remoteCoverUrl
                if (!remoteCover.isNullOrBlank()) {
                    val (coverPath, coverHex) = runCatching {
                        conversionEngine.fetchRemoteCoverForBook(bundle.book.id, remoteCover)
                    }.getOrDefault(null to null)
                    if (!coverPath.isNullOrBlank()) {
                        val resolvedHex = coverHex ?: latestBook.coverColorHex
                        latestBook = latestBook.copy(
                            coverImagePath = coverPath,
                            coverColorHex = resolvedHex
                        )
                        runCatching { dao.updateBookCover(latestBook.id, coverPath, resolvedHex) }
                    }
                }
                val epubPath = conversionEngine.buildOfflineEpubForBook(latestBook, bundle.chapters)
                if (!epubPath.isNullOrBlank()) {
                    latestBook = latestBook.copy(localFilePath = epubPath)
                    runCatching { dao.updateBookLocalFilePath(latestBook.id, epubPath) }
                }
                if (canSyncBooks) {
                    syncCloudAction("link web") { cloudSync.syncNewBook(latestBook) }
                }
                if (autoOpenInReader) {
                    scheduleAutoBookOrganization(bundle.book.id)
                }
            }
        }.onFailure { err ->
            finishWebImportTask(taskId)
            val msg = err.localizedMessage ?: "Não foi possível importar o link."
            com.example.engine.DownloadNotificationBridge.failTask(
                context = appCtx,
                taskId = taskId,
                errorTitle = "Erro ao baixar livro",
                errorDetail = msg
            )
            if (autoOpenInReader) _events.emit(AppEvent.ShowMessage(msg))
        }
        return succeeded
    }

    fun toggleAutoUpdateChapters(bookId: String, enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.updateAutoUpdateChapters(bookId, enabled) }
            _events.emit(
                AppEvent.ShowMessage(
                    if (enabled) "Atualização automática de capítulos ativada."
                    else "Atualização automática desativada."
                )
            )
        }
    }

    fun checkUpdatesForBook(bookId: String, silentIfNone: Boolean = false) {
        viewModelScope.launch {
            val book = withContext(Dispatchers.IO) { dao.getBookById(bookId) } ?: return@launch
            if (book.sourceUrl.isNullOrBlank()) {
                if (!silentIfNone) _events.emit(AppEvent.ShowMessage("Este livro não tem link web vinculado."))
                return@launch
            }
            _isCheckingUpdates.value = true
            val existing = withContext(Dispatchers.IO) { dao.getChaptersForBookSafe(bookId) }
            val res = try {
                conversionEngine.fetchNewChaptersForBook(book, existing)
            } finally {
                _isCheckingUpdates.value = false
            }
            res.onSuccess { update ->
                withContext(Dispatchers.IO) {
                    if (!update.updatedCoverImagePath.isNullOrBlank() || !update.updatedCoverColorHex.isNullOrBlank()) {
                        dao.updateBookCover(
                            bookId = book.id,
                            coverImagePath = update.updatedCoverImagePath ?: book.coverImagePath,
                            coverColorHex = update.updatedCoverColorHex ?: book.coverColorHex
                        )
                    }
                    if (update.newChapters.isNotEmpty()) {
                        update.newChapters.chunked(20).forEach { dao.upsertChapters(it) }
                        val newTotal = existing.size + update.newChapters.size
                        dao.updateNewChaptersInfo(
                            bookId = book.id,
                            totalChapters = newTotal,
                            newChaptersCount = book.newChaptersCount + update.newChapters.size,
                            lastCheckedAtMillis = update.checkedAtMillis
                        )
                    } else {
                        dao.updateNewChaptersInfo(
                            bookId = book.id,
                            totalChapters = existing.size.coerceAtLeast(1),
                            newChaptersCount = book.newChaptersCount,
                            lastCheckedAtMillis = update.checkedAtMillis
                        )
                    }
                }
                if (update.newChapters.isNotEmpty()) {
                    _events.emit(
                        AppEvent.ShowMessage(
                            "+${update.newChapters.size} novo(s) capítulo(s) adicionado(s) em '${book.title}'!"
                        )
                    )
                } else if (!silentIfNone) {
                    _events.emit(AppEvent.ShowMessage("Nenhum capítulo novo encontrado em '${book.title}'."))
                }
            }.onFailure { err ->
                if (!silentIfNone) {
                    _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao verificar atualizações."))
                }
            }
        }
    }

    fun checkAllAutoUpdateFics(silentIfNone: Boolean = false) {
        viewModelScope.launch {
            val candidates = withContext(Dispatchers.IO) {
                dao.observeBooks().first().filter { !it.sourceUrl.isNullOrBlank() && it.autoUpdateChapters }
            }
            if (candidates.isEmpty()) {
                if (!silentIfNone) _events.emit(AppEvent.ShowMessage("Nenhum livro com atualização automática ativa."))
                return@launch
            }
            _isCheckingUpdates.value = true
            var totalAdded = 0
            var updatedBooks = 0
            try {
                for (book in candidates) {
                    val existing = withContext(Dispatchers.IO) { dao.getChaptersForBookSafe(book.id) }
                    val res = conversionEngine.fetchNewChaptersForBook(book, existing)
                    res.onSuccess { update ->
                        withContext(Dispatchers.IO) {
                            if (!update.updatedCoverImagePath.isNullOrBlank() || !update.updatedCoverColorHex.isNullOrBlank()) {
                                dao.updateBookCover(
                                    bookId = book.id,
                                    coverImagePath = update.updatedCoverImagePath ?: book.coverImagePath,
                                    coverColorHex = update.updatedCoverColorHex ?: book.coverColorHex
                                )
                            }
                            if (update.newChapters.isNotEmpty()) {
                                update.newChapters.chunked(20).forEach { dao.upsertChapters(it) }
                                dao.updateNewChaptersInfo(
                                    bookId = book.id,
                                    totalChapters = existing.size + update.newChapters.size,
                                    newChaptersCount = book.newChaptersCount + update.newChapters.size,
                                    lastCheckedAtMillis = update.checkedAtMillis
                                )
                                totalAdded += update.newChapters.size
                                updatedBooks++
                            } else {
                                dao.updateNewChaptersInfo(
                                    bookId = book.id,
                                    totalChapters = existing.size.coerceAtLeast(1),
                                    newChaptersCount = book.newChaptersCount,
                                    lastCheckedAtMillis = update.checkedAtMillis
                                )
                            }
                        }
                    }
                }
            } finally {
                _isCheckingUpdates.value = false
            }
            if (totalAdded > 0) {
                _events.emit(AppEvent.ShowMessage("$totalAdded novo(s) capítulo(s) em $updatedBooks história(s)!"))
            } else if (!silentIfNone) {
                _events.emit(AppEvent.ShowMessage("Todas as fanfics e links estão atualizados."))
            }
        }
    }

    fun generateSmartIndexForActiveBook() {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        if (chapters.isEmpty()) return
        val fallbackIndex = buildDeterministicSmartIndex(chapters)
        viewModelScope.launch {
            if (preferences.value.aiSettings.provider == AiProviderOption.NONE) {
                _smartIndexState.value = AiTaskState.Success(fallbackIndex)
                return@launch
            }
            _smartIndexState.value = AiTaskState.Loading
            val res = geminiService.generateSmartIndex(book.title, chapters)
            res.onSuccess { list ->
                _smartIndexState.value = AiTaskState.Success(if (list.isNotEmpty()) list else fallbackIndex)
            }.onFailure {
                _smartIndexState.value = AiTaskState.Success(fallbackIndex)
            }
        }
    }

    fun generateSmartCover(bookId: String, styleSeed: Int? = null) {
        viewModelScope.launch {
            val book = withContext(Dispatchers.IO) { dao.getBookById(bookId) } ?: return@launch
            val seed = styleSeed ?: ((System.currentTimeMillis() and 0xFFFF).toInt())
            val (path, hex) = withContext(Dispatchers.IO) {
                conversionEngine.generateSmartCoverForBook(book, styleSeed = seed)
            }
            if (path != null) {
                withContext(Dispatchers.IO) { dao.updateBookCover(book.id, path, hex ?: book.coverColorHex) }
                _events.emit(AppEvent.ShowMessage("Capa inteligente criada para '${book.title}'!"))
            } else {
                _events.emit(AppEvent.ShowMessage("Não foi possível gerar a capa inteligente."))
            }
        }
    }

    private fun isFrontOrBackMatterHeadingTitle(title: String): Boolean =
        Regex(
            "^(?:agradecimentos|dedicat[óo]ria|sum[áa]rio|conte[úu]do|[íi]ndice|refer[êe]ncias|bibliografia|ficha catalogr[áa]fica|sobre os autores|cr[ée]ditos|ep[íi]grafe)(?:\\b|$)",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(title.trim())

    private fun cleanStoredChapterHeadings(
        chapterTitle: String,
        contentText: String,
        existingHeadings: List<com.example.data.local.ChapterHeading>
    ): List<com.example.data.local.ChapterHeading> {
        val recomputed = DocumentConversionEngine.extractSubchapterHeadings(contentText, chapterTitle)
        val filteredExisting = if (isFrontOrBackMatterHeadingTitle(chapterTitle)) {
            existingHeadings.filter { h ->
                !Regex("^\\d+\\.?\\s+").containsMatchIn(h.title.trim())
            }
        } else {
            existingHeadings
        }
        return DocumentConversionEngine.mergeHeadings(filteredExisting, recomputed)
    }

    private fun scheduleAutoBookOrganization(bookId: String) {
        autoOrganizeJob?.cancel()
        autoOrganizeJob = viewModelScope.launch {
            runCatching {
                val book = withContext(Dispatchers.IO) { dao.getBookById(bookId) } ?: return@launch
                val chapters = withContext(Dispatchers.IO) { dao.getChaptersForBookSafe(bookId) }
                if (chapters.isEmpty()) return@launch

                val deterministic = withContext(Dispatchers.Default) {
                    buildDeterministicSmartIndex(chapters)
                }
                if (_activeBookId.value == bookId) {
                    _smartIndexState.value = AiTaskState.Success(deterministic)
                }

                val totalChars = chapters.sumOf { it.contentText.length }
                if (chapters.size > 150 || totalChars > 1_800_000) return@launch

                val prefs = preferences.value
                val shouldRunFullAutoOrganize = prefs.autoOrganizeOnImport && organizedBookIds.add(bookId)
                val shouldRunHygienePass = hygieneCheckedBookIds.add(bookId)
                if (!shouldRunFullAutoOrganize && !shouldRunHygienePass) return@launch

                val inlineHyphenRegex = Regex("""\p{L}{2,}-[ \t]+\p{Ll}{2,}""")
                val gluedCapsRegex = Regex(
                    """(?m)^[A-ZÁÉÍÓÚÂÊÔÃÕÇ]{2,}(?:\s+(?:[A-ZÁÉÍÓÚÂÊÔÃÕÇ]{2,}|DE|DA|DO|DOS|DAS|E|A|O|EM|NO|NA|À|AO|POR|COM|PARA)){1,6}\s+[A-ZÁÉÍÓÚÂÊÔÃÕÇ]\p{Ll}{2,}"""
                )
                val numberedItemRegex = Regex("^\\d+\\.?\\s+")

                val highlightChapters = withContext(Dispatchers.IO) {
                    dao.observeBookHighlights(bookId).first().map { it.chapterIndex }.toSet()
                }
                val bookmarkChapters = withContext(Dispatchers.IO) {
                    dao.observeBookBookmarks(bookId).first().map { it.chapterIndex }.toSet()
                }

                val candidates = if (shouldRunFullAutoOrganize) {
                    buildList {
                        chapters.getOrNull(book.currentChapterIndex)?.let { add(it) }
                        chapters.forEach { if (it.chapterIndex != book.currentChapterIndex) add(it) }
                    }.take(18)
                } else {
                    chapters
                }

                var anyChapterUpdated = false
                for (ch in candidates) {
                    if (ch.contentText.startsWith("Página ${ch.chapterIndex + 1} (digitalizada")) continue
                    val hasUserAnnotations = (ch.chapterIndex in highlightChapters) || (ch.chapterIndex in bookmarkChapters)
                    val existingHeadings = com.example.data.local.parseChapterHeadingsJson(ch.headingsJson)
                    val isFrontMatter = isFrontOrBackMatterHeadingTitle(ch.title)
                    val hasDirtyHeadings = isFrontMatter && existingHeadings.any { numberedItemRegex.containsMatchIn(it.title.trim()) }
                    val needsTextHygiene = !hasUserAnnotations && (
                        inlineHyphenRegex.containsMatchIn(ch.contentText) ||
                            gluedCapsRegex.containsMatchIn(ch.contentText)
                        )

                    if (!shouldRunFullAutoOrganize && !needsTextHygiene && !hasDirtyHeadings) continue

                    val mediaBlocks = parseChapterMediaBlocksJson(ch.mediaBlocksJson)
                    val detText = if (!hasUserAnnotations && (shouldRunFullAutoOrganize || needsTextHygiene)) {
                        DocumentConversionEngine.normalizeAndOrganizeBookText(
                            ch.contentText,
                            isPdfOrOcr = book.format.equals("PDF", ignoreCase = true)
                        )
                    } else {
                        ch.contentText
                    }
                    val remappedMedia = if (detText != ch.contentText && mediaBlocks.isNotEmpty()) {
                        DocumentConversionEngine.remapMediaBlocksToText(detText, mediaBlocks)
                    } else {
                        mediaBlocks
                    }
                    val cleanedHeadings = cleanStoredChapterHeadings(ch.title, detText, existingHeadings)
                    val newHeadingsJson = com.example.data.local.encodeChapterHeadingsJson(cleanedHeadings)
                    val newMediaJson = if (remappedMedia != mediaBlocks) {
                        encodeChapterMediaBlocksJson(remappedMedia)
                    } else {
                        ch.mediaBlocksJson
                    }
                    if (detText != ch.contentText || newHeadingsJson != ch.headingsJson || newMediaJson != ch.mediaBlocksJson) {
                        withContext(Dispatchers.IO) {
                            dao.upsertChapter(
                                ch.copy(
                                    contentText = detText,
                                    headingsJson = newHeadingsJson,
                                    mediaBlocksJson = newMediaJson,
                                    wordTimingsJson = if (detText != ch.contentText && ch.audioFilePath == null) null else ch.wordTimingsJson
                                )
                            )
                        }
                        anyChapterUpdated = true
                    }
                }

                if (anyChapterUpdated && _activeBookId.value == bookId) {
                    val updatedChapters = withContext(Dispatchers.IO) { dao.getChaptersForBookSafe(bookId) }
                    val refreshed = withContext(Dispatchers.Default) { buildDeterministicSmartIndex(updatedChapters) }
                    _smartIndexState.value = AiTaskState.Success(refreshed)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Background book organization skipped", err)
            }
        }
    }

    private fun buildDeterministicSmartIndex(chapters: List<ChapterEntity>): List<SmartIndexEntry> {
        val entries = mutableListOf<SmartIndexEntry>()
        val isLargeBook = chapters.size > 150
        chapters.forEach { ch ->
            val firstSentence = ch.contentText
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.length > 20 && !it.startsWith("[") && !it.equals(ch.title, ignoreCase = true) }
                ?.take(120)
                .orEmpty()
            entries.add(
                SmartIndexEntry(
                    title = ch.title,
                    chapterIndex = ch.chapterIndex,
                    charOffset = 0,
                    topicSummary = firstSentence,
                    chapterTitle = ch.title,
                    subchapterTitle = "",
                    level = 1
                )
            )
            val storedHeadings = com.example.data.local.parseChapterHeadingsJson(ch.headingsJson)
            val allSub = if (isLargeBook) {
                if (isFrontOrBackMatterHeadingTitle(ch.title)) {
                    storedHeadings.filterNot { Regex("^\\d+\\.?\\s+").containsMatchIn(it.title.trim()) }
                } else {
                    storedHeadings
                }
            } else {
                cleanStoredChapterHeadings(ch.title, ch.contentText, storedHeadings)
            }
                .filter { !it.title.equals(ch.title, ignoreCase = true) }
                .take(12)
            allSub.forEach { sub ->
                entries.add(
                    SmartIndexEntry(
                        title = sub.title,
                        chapterIndex = ch.chapterIndex,
                        charOffset = sub.charOffset,
                        topicSummary = "",
                        chapterTitle = ch.title,
                        subchapterTitle = sub.title,
                        level = sub.level.coerceIn(2, 3)
                    )
                )
            }
        }
        return entries
    }

    fun updateBookCollection(bookId: String, tag: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.updateCollectionTag(bookId, tag) }
            if (canSyncBooks) {
                syncCloudAction("coleção") { cloudSync.updateBookCollection(bookId, tag) }
            }
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            if (_activeBookId.value == bookId) {
                ttsManager.stopAllPlayback()
                _activeBookId.value = null
            }
            withContext(Dispatchers.IO) {
                dao.deleteHighlightsForBook(bookId)
                dao.deleteBookmarksForBook(bookId)
                dao.deleteChaptersForBook(bookId)
                dao.deleteBookById(bookId)
            }
            if (canSyncBooks) {
                syncCloudAction("exclusão de livro") { cloudSync.deleteBook(bookId) }
            }
            _events.emit(AppEvent.ShowMessage("Livro removido da biblioteca."))
        }
    }

    fun addCustomFolder(folderName: String) {
        val clean = folderName.trim().take(32)
        if (clean.isBlank() || clean.equals("Todos", ignoreCase = true)) return
        viewModelScope.launch {
            prefsStore.addCustomFolder(clean)
            _events.emit(AppEvent.ShowMessage("Pasta \"$clean\" criada."))
        }
    }

    fun moveBooksToFolder(bookIds: Set<String>, folderName: String) {
        if (bookIds.isEmpty()) return
        val clean = folderName.trim().take(32).ifBlank { "Todos" }
        viewModelScope.launch {
            if (!clean.equals("Todos", ignoreCase = true)) {
                prefsStore.addCustomFolder(clean)
            }
            withContext(Dispatchers.IO) {
                bookIds.forEach { id -> dao.updateCollectionTag(id, clean) }
            }
            if (canSyncBooks) {
                bookIds.forEach { id ->
                    syncCloudAction("mover livros para pasta") { cloudSync.updateBookCollection(id, clean) }
                }
            }
            val label = if (bookIds.size == 1) "1 livro movido" else "${bookIds.size} livros movidos"
            _events.emit(AppEvent.ShowMessage("$label para \"$clean\"."))
        }
    }

    fun deleteBooks(bookIds: Set<String>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            val activeId = _activeBookId.value
            if (activeId != null && activeId in bookIds) {
                ttsManager.stopAllPlayback()
                _activeBookId.value = null
            }
            withContext(Dispatchers.IO) {
                bookIds.forEach { bookId ->
                    batchAudioCoordinator.deleteBookOfflineAudio(bookId)
                    dao.deleteHighlightsForBook(bookId)
                    dao.deleteBookmarksForBook(bookId)
                    dao.deleteChaptersForBook(bookId)
                    dao.deleteBookById(bookId)
                }
            }
            if (canSyncBooks) {
                bookIds.forEach { id ->
                    syncCloudAction("exclusão em lote") { cloudSync.deleteBook(id) }
                }
            }
            val label = if (bookIds.size == 1) "1 livro removido" else "${bookIds.size} livros removidos"
            _events.emit(AppEvent.ShowMessage("$label da biblioteca."))
        }
    }

    fun setBooksProgressBatch(bookIds: Set<String>, markRead: Boolean) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                bookIds.forEach { bookId ->
                    val book = dao.getBookById(bookId) ?: return@forEach
                    val targetChapter = if (markRead) (book.totalChapters - 1).coerceAtLeast(0) else 0
                    val targetProgress = if (markRead) 1.0 else 0.0
                    dao.updateProgress(
                        bookId = bookId,
                        chapterIndex = targetChapter,
                        charOffset = 0,
                        progress = targetProgress,
                        timestamp = now
                    )
                }
            }
            val msg = if (markRead) {
                if (bookIds.size == 1) "1 livro marcado como concluído." else "${bookIds.size} livros marcados como concluídos."
            } else {
                if (bookIds.size == 1) "Progresso de 1 livro zerado." else "Progresso de ${bookIds.size} livros zerado."
            }
            _events.emit(AppEvent.ShowMessage(msg))
        }
    }

    fun deleteOfflineAudioForBooks(bookIds: Set<String>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            var totalDeleted = 0
            var totalFreedBytes = 0L
            withContext(Dispatchers.IO) {
                bookIds.forEach { bookId ->
                    val (deleted, freed) = batchAudioCoordinator.deleteBookOfflineAudio(bookId)
                    totalDeleted += deleted
                    totalFreedBytes += freed
                }
            }
            if (totalDeleted == 0) {
                _events.emit(AppEvent.ShowMessage("Nenhum áudio offline encontrado nos livros selecionados."))
            } else {
                val freedMb = String.format(java.util.Locale.US, "%.1f", totalFreedBytes / (1024f * 1024f))
                _events.emit(AppEvent.ShowMessage("Áudio offline limpo ($totalDeleted cap., $freedMb MB liberados)."))
            }
        }
    }

    fun updateBookDetails(
        bookId: String,
        title: String,
        author: String,
        collectionTag: String,
        coverColorHex: String
    ) {
        val cleanTitle = title.trim().ifBlank { "Livro sem título" }
        val cleanAuthor = author.trim().ifBlank { "Autor desconhecido" }
        val cleanTag = collectionTag.trim().ifBlank { "Todos" }
        val cleanHex = coverColorHex.trim().ifBlank { "#1B2238" }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.updateBookDetails(bookId, cleanTitle, cleanAuthor, cleanTag, cleanHex)
            }
            if (canSyncBooks) {
                syncCloudAction("detalhes do livro") {
                    cloudSync.updateBookDetails(bookId, cleanTitle, cleanAuthor, cleanTag, cleanHex)
                }
            }
            _events.emit(AppEvent.ShowMessage("Detalhes do livro atualizados!"))
        }
    }

    fun selectChapter(chapterIndex: Int, charOffset: Int = 0, stopPlayback: Boolean = true) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        if (chapters.isEmpty()) return
        val listIdx = chapters.indexOfFirst { it.chapterIndex == chapterIndex }
            .takeIf { it >= 0 }
            ?: chapterIndex.coerceIn(0, chapters.lastIndex)
        val targetCh = chapters[listIdx]
        val resolvedIdx = targetCh.chapterIndex
        val safeOffset = charOffset.coerceAtLeast(0)
        val scrollRatio = if (safeOffset > 0 && targetCh.contentText.isNotEmpty()) {
            (safeOffset.toFloat() / targetCh.contentText.length.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val progress = ((listIdx + 1).toDouble() / chapters.size.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val now = System.currentTimeMillis()
        val ttsState = ttsManager.state.value
        val returningToActiveAudioChapter = ttsState.activeChapterId != null && ttsState.activeChapterId == targetCh.id
        if (shouldStopPlaybackOnChapterSelect(stopPlayback, ttsState.activeChapterId, targetCh.id, ttsState.isPlaying)) {
            ttsManager.stopAllPlayback()
        }
        if (!returningToActiveAudioChapter) {
            _showTranslatedChapter.value = (preferences.value.translationDisplayMode == TranslationDisplayMode.TRANSLATED)
            _smartInsightState.value = AiTaskState.Idle
            _translationState.value = chapterTranslationStatesById[targetCh.id] ?: AiTaskState.Idle
            if (_paragraphRepeatState.value.hasValidSelection &&
                _paragraphRepeatState.value.chapterId != targetCh.id &&
                (!ttsState.isPlaying || stopPlayback)
            ) {
                val prevParaChapterId = _paragraphRepeatState.value.chapterId
                _paragraphRepeatState.value = ParagraphRepeatState()
                if (!stopPlayback) {
                    expandTtsManagerAfterParagraphRepeatCleared(
                        chapterId = ttsState.activeChapterId ?: prevParaChapterId
                    )
                }
            }
        }
        _pendingScrollRatio.value = scrollRatio
        _pendingScrollTarget.value = PendingScrollTarget(resolvedIdx, safeOffset, scrollRatio)

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.updateProgress(book.id, resolvedIdx, safeOffset, progress, now)
            }
            recordChapterTransitionIfNeeded(book, resolvedIdx, targetCh.title, progress)
            if (canSyncProgress) {
                syncCloudAction("capítulo") {
                    cloudSync.updateReadingProgress(book.id, resolvedIdx, safeOffset, progress)
                }
            }
        }
        triggerPreloadForChapter(targetCh)
    }

    fun updateContinuousVisibleChapter(chapterIndex: Int) {
        if (_pendingScrollTarget.value != null) return
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        if (chapters.isEmpty()) return
        val listIdx = chapters.indexOfFirst { it.chapterIndex == chapterIndex }
            .takeIf { it >= 0 }
            ?: chapterIndex.coerceIn(0, chapters.lastIndex)
        val resolvedIdx = chapters[listIdx].chapterIndex
        if (resolvedIdx == book.currentChapterIndex) return
        val progress = ((listIdx + 1).toDouble() / chapters.size.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.updateProgress(book.id, resolvedIdx, 0, progress, now)
            }
            if (canSyncProgress) {
                syncCloudAction("capítulo contínuo") {
                    cloudSync.updateReadingProgress(book.id, resolvedIdx, 0, progress)
                }
            }
        }
    }

    fun togglePdfReflow(enabled: Boolean) {
        val book = activeBook.value ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.updatePdfReflowMode(book.id, enabled) }
            if (enabled && book.format.equals("PDF", ignoreCase = true) && !book.localFilePath.isNullOrBlank()) {
                val chapters = activeChapters.value
                val curChapter = chapters.firstOrNull { it.chapterIndex == book.currentChapterIndex }
                    ?: chapters.getOrNull(book.currentChapterIndex)
                val needsFastExtract = curChapter != null && (
                    curChapter.contentText.isBlank() ||
                        com.example.engine.OcrPdfEngine.isScannedPlaceholderText(curChapter.contentText) ||
                        com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(curChapter.contentText)
                    )
                if (needsFastExtract && curChapter != null) {
                    val pageIdx = if (curChapter.pdfPageIndex >= 0) curChapter.pdfPageIndex else curChapter.chapterIndex
                    val pdfFile = java.io.File(book.localFilePath)
                    val recovered = withContext(Dispatchers.IO) {
                        runCatching {
                            com.example.engine.PdfLayoutExtractor.extractSinglePageFromFile(pdfFile, pageIdx)
                                ?.takeIf { it.cleanText.isNotBlank() }
                        }.getOrNull()
                    }
                    if (recovered != null) {
                        val normalized = com.example.engine.DocumentConversionEngine
                            .normalizeAndOrganizeBookText(recovered.cleanText, isPdfOrOcr = true)
                            .takeIf { it.isNotBlank() && !com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(it) }
                        if (normalized != null) {
                            val updated = curChapter.copy(
                                contentText = normalized,
                                pdfWordBoxesJson = encodePdfWordBoxesJson(recovered.wordBoxes),
                                pdfPageIndex = pageIdx
                            )
                            withContext(Dispatchers.IO) { dao.upsertChapter(updated) }
                        }
                    }
                }
                if (chapters.isNotEmpty() && chapters.any { com.example.engine.OcrPdfEngine.isScannedPlaceholderText(it.contentText) }) {
                    repairedPdfOutlineBookIds.remove(book.id)
                    scheduleBackgroundPdfRepair(book, chapters)
                }
            }
        }
    }

    fun dismissPdfModeChoice() {
        _pendingPdfModeChoiceBookId.value = null
    }

    fun choosePdfOpenMode(bookId: String, reflowMode: Boolean, convertToEpubWithImages: Boolean = false) {
        _pendingPdfModeChoiceBookId.value = null
        viewModelScope.launch {
            if (convertToEpubWithImages) {
                withContext(Dispatchers.IO) { dao.updatePdfReflowMode(bookId, true) }
                if (_activeBookId.value == bookId) {
                    convertActivePdfToEpub(useAiForScannedPages = false)
                }
            } else {
                withContext(Dispatchers.IO) { dao.updatePdfReflowMode(bookId, reflowMode) }
            }
        }
    }

    fun extractPdfPageWithGemini(bitmap: Bitmap, pageNumber: Int, switchToReflowAfter: Boolean = false) {
        extractPdfPageOcr(
            bitmap = bitmap,
            pageNumber = pageNumber,
            ocrLanguage = preferences.value.ocrLanguage,
            useAiVision = true,
            switchToReflowAfter = switchToReflowAfter
        )
    }

    fun extractPdfPageOcr(
        bitmap: Bitmap,
        pageNumber: Int,
        ocrLanguage: String = preferences.value.ocrLanguage,
        useAiVision: Boolean = false,
        switchToReflowAfter: Boolean = false
    ) {
        val book = activeBook.value ?: return
        viewModelScope.launch {
            beginBlockingImport()
            val res = try {
                prefsStore.setOcrLanguage(ocrLanguage)
                if (useAiVision) {
                    geminiService.extractPdfPageStructured(bitmap, ocrLanguage)
                } else {
                    com.example.engine.OcrPdfEngine.recognizePdfPage(bitmap, ocrLanguage)
                }
            } finally {
                endBlockingImport()
            }
            res.onSuccess { structured ->
                val clean = structured.cleanText
                    .replace(Regex("(?i)\\[/?glow(?:[=_:\\s][^\\]]*)?\\]"), "")
                    .trim()
                if (clean.isBlank()) {
                    _events.emit(AppEvent.ShowMessage("Nenhum texto legível encontrado nesta página."))
                    return@onSuccess
                }
                val existingChapter = activeChapters.value.firstOrNull { it.pdfPageIndex == pageNumber }
                    ?: activeChapters.value.getOrNull(pageNumber)
                    ?: activeChapters.value.getOrNull(book.currentChapterIndex)
                val targetChIdx = existingChapter?.chapterIndex ?: pageNumber.coerceAtLeast(0)
                val label = if (useAiVision) "IA" else "OCR $ocrLanguage"
                val updated = ChapterEntity(
                    id = existingChapter?.id ?: "${book.id}_$targetChIdx",
                    bookId = book.id,
                    chapterIndex = targetChIdx,
                    title = "Página ${pageNumber + 1} ($label)",
                    contentText = clean,
                    pdfWordBoxesJson = encodePdfWordBoxesJson(structured.wordBoxes),
                    pdfPageIndex = pageNumber
                )
                withContext(Dispatchers.IO) {
                    dao.upsertChapter(updated)
                    if (switchToReflowAfter) {
                        dao.updatePdfReflowMode(book.id, true)
                    }
                }
                _events.emit(AppEvent.ShowMessage("OCR ($ocrLanguage) concluído: texto e palavras prontos para destaque e voz!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Erro na extração OCR."))
            }
        }
    }

    private val inFlightPdfCalibrations = java.util.Collections.synchronizedSet(HashSet<String>())
    private val completedPdfCalibrations = java.util.Collections.synchronizedSet(HashSet<String>())

    fun calibratePdfPageBoxes(
        bitmap: Bitmap,
        pageNumber: Int,
        ocrLanguage: String = preferences.value.ocrLanguage
    ) {
        val book = activeBook.value ?: return
        val existingChapter = activeChapters.value.firstOrNull { it.pdfPageIndex == pageNumber }
            ?: activeChapters.value.getOrNull(pageNumber)
            ?: return
        val cacheKey = "${existingChapter.id}_$ocrLanguage"
        if (bitmap.isRecycled || !completedPdfCalibrations.add(cacheKey)) return
        if (!inFlightPdfCalibrations.add(cacheKey)) return

        viewModelScope.launch {
            try {
                val ocrCopy = withContext(Dispatchers.Default) {
                    if (bitmap.isRecycled) null
                    else runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                } ?: run {
                    completedPdfCalibrations.remove(cacheKey)
                    return@launch
                }
                val structured = try {
                    com.example.engine.OcrPdfEngine.recognizePdfPage(ocrCopy, ocrLanguage).getOrNull()
                } finally {
                    if (!ocrCopy.isRecycled) runCatching { ocrCopy.recycle() }
                }
                if (structured == null || structured.wordBoxes.isEmpty()) {
                    completedPdfCalibrations.remove(cacheKey)
                    return@launch
                }
                val latestChapter = withContext(Dispatchers.IO) {
                    dao.getChapterById(existingChapter.id)
                } ?: existingChapter
                val isPlaceholder = com.example.engine.OcrPdfEngine.isScannedPlaceholderText(latestChapter.contentText)
                val updatedText = if (isPlaceholder && structured.cleanText.isNotBlank()) {
                    structured.cleanText
                } else {
                    latestChapter.contentText
                }
                val alignedBoxes = com.example.engine.OcrPdfEngine.alignOcrBoxesToChapterText(
                    boxes = structured.wordBoxes,
                    chapterText = updatedText
                )
                if (alignedBoxes.isEmpty()) return@launch
                val updatedTitle = if (isPlaceholder && latestChapter.title.startsWith("Página ")) {
                    "Página ${pageNumber + 1} (OCR $ocrLanguage)"
                } else {
                    latestChapter.title
                }
                withContext(Dispatchers.IO) {
                    dao.upsertChapter(
                        latestChapter.copy(
                            title = updatedTitle,
                            contentText = updatedText,
                            pdfWordBoxesJson = encodePdfWordBoxesJson(alignedBoxes),
                            pdfPageIndex = pageNumber
                        )
                    )
                }
            } catch (e: CancellationException) {
                completedPdfCalibrations.remove(cacheKey)
                throw e
            } catch (_: Throwable) {
                completedPdfCalibrations.remove(cacheKey)
            } finally {
                inFlightPdfCalibrations.remove(cacheKey)
            }
        }
    }

    fun convertActivePdfToEpub(useAiForScannedPages: Boolean = false) {
        val book = activeBook.value ?: return
        if (book.format != "PDF") return
        val chapters = activeChapters.value
        val ocrLanguage = preferences.value.ocrLanguage
        val token = batchAudioCoordinator.beginExternalTask(
            BatchDownloadState(
                isDownloading = true,
                completedCount = 0,
                totalCount = chapters.size.coerceAtLeast(1),
                currentChapterTitle = "Convertendo PDF para Reflow ($ocrLanguage)..."
            )
        )
        val job = viewModelScope.launch {
            _isConvertingPdfToEpub.value = true
            val res = try {
                conversionEngine.convertPdfToEpubBundle(
                    book = book,
                    existingChapters = chapters,
                    geminiService = geminiService,
                    ocrLanguage = ocrLanguage,
                    useOfflineOcr = true,
                    useAiForScannedPages = useAiForScannedPages,
                    onProgress = { done, total ->
                        batchAudioCoordinator.updateExternalTaskIfActive(
                            token,
                            BatchDownloadState(
                                isDownloading = true,
                                completedCount = done,
                                totalCount = total,
                                currentChapterTitle = "Convertendo pág. $done de $total para Reflow..."
                            )
                        )
                    }
                )
            } finally {
                batchAudioCoordinator.finishExternalTask(token)
                _isConvertingPdfToEpub.value = false
            }

            res.onSuccess { converted ->
                withContext(Dispatchers.IO + NonCancellable) {
                    dao.upsertBook(converted.book)
                    dao.deleteChaptersForBook(book.id)
                    converted.chapters.chunked(15).forEach { dao.upsertChapters(it) }
                }
                if (canSyncBooks) {
                    syncCloudAction("conversão PDF") { cloudSync.syncNewBook(converted.book) }
                }
                _events.emit(AppEvent.ShowMessage("PDF convertido para Reflow com ${converted.chapters.size} páginas e imagens preservadas!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao converter PDF para EPUB."))
            }
        }
        batchAudioCoordinator.attachExternalJob(token, job)
    }

    fun speakChapterMediaBlock(chapterId: String, mediaBlockId: String) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        val chapter = chapters.firstOrNull { it.id == chapterId }
            ?: chapters.firstOrNull { it.chapterIndex == book.currentChapterIndex }
            ?: return
        val blocks = parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
        val block = blocks.firstOrNull { it.id == mediaBlockId } ?: return

        val startOff = block.anchorCharStart.coerceIn(0, chapter.contentText.length)
        val endOff = block.anchorCharEnd.coerceIn(startOff, chapter.contentText.length)
        val sliceText = if (endOff > startOff) chapter.contentText.substring(startOff, endOff).trim() else ""

        if (endOff > startOff && sliceText.isNotEmpty()) {
            if (book.currentChapterIndex != chapter.chapterIndex) {
                val progress = ((chapter.chapterIndex + 1).toDouble() / chapters.size.coerceAtLeast(1)).coerceIn(0.0, 1.0)
                viewModelScope.launch {
                    withContext(Dispatchers.IO) {
                        dao.updateProgress(book.id, chapter.chapterIndex, startOff, progress, System.currentTimeMillis())
                    }
                }
            }
            if (_showTranslatedChapter.value) {
                _showTranslatedChapter.value = false
            }
            togglePlayCurrentChapter(
                startCharOffset = startOff,
                chapterIndexOverride = chapter.chapterIndex,
                forceStart = true,
                includeMediaRange = startOff until endOff
            )
            return
        }

        val spokenText = buildString {
            val aiDesc = block.aiDescription?.trim().orEmpty()
            val caption = block.caption.trim()
            val alt = block.altText.trim()
            if (block.type == com.example.data.local.ChapterMediaType.TABLE) {
                if (caption.isNotBlank()) append(caption).append(". ")
                if (block.tableHeaders.isNotEmpty()) {
                    append("Colunas: ").append(block.tableHeaders.joinToString(", ")).append(". ")
                }
                if (block.tableRows.isNotEmpty()) {
                    block.tableRows.take(20).forEachIndexed { rIdx, row ->
                        append("Linha ${rIdx + 1}: ").append(row.joinToString(", ")).append(". ")
                    }
                }
            } else {
                when {
                    aiDesc.isNotBlank() -> {
                        if (caption.isNotBlank() && !aiDesc.contains(caption, ignoreCase = true)) {
                            append(caption).append(". ")
                        }
                        append(aiDesc)
                    }
                    caption.isNotBlank() -> append(caption)
                    alt.isNotBlank() -> append(alt)
                    else -> append("Figura do livro. Use descrever com IA para ouvir detalhes visuais.")
                }
            }
        }.trim()

        ttsManager.updateNotificationMetadata(
            bookTitle = book.title,
            chapterTitle = "${chapter.title} • Figura",
            coverImagePath = book.coverImagePath,
            coverColorHex = book.coverColorHex
        )
        ttsManager.speakMediaBlockDescription(
            chapterId = chapter.id,
            descriptionText = spokenText.ifBlank { "Figura do capítulo" },
            highlightRange = null
        )
    }

    fun describeChapterMediaWithAi(chapterId: String, mediaBlockId: String) {
        val chapter = activeChapters.value.firstOrNull { it.id == chapterId } ?: return
        val blocks = parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
        val targetIdx = blocks.indexOfFirst { it.id == mediaBlockId }
        if (targetIdx < 0) return
        val block = blocks[targetIdx]
        val imgPath = block.localImagePath ?: return

        viewModelScope.launch {
            _describingMediaId.value = mediaBlockId
            val bmp = withContext(Dispatchers.IO) {
                com.example.engine.SafeBitmapDecoder.decodeSampledBitmapFromFile(imgPath, 1024, 1024)
            }
            if (bmp == null) {
                _describingMediaId.value = null
                _events.emit(AppEvent.ShowMessage("Imagem local não encontrada ou inválida."))
                return@launch
            }
            val res = try {
                geminiService.describeMediaForTts(bmp, block.caption.ifBlank { block.altText })
            } finally {
                runCatching { bmp.recycle() }
            }
            _describingMediaId.value = null

            res.onSuccess { desc ->
                val start = block.anchorCharStart.coerceIn(0, chapter.contentText.length)
                val end = block.anchorCharEnd.coerceIn(start, chapter.contentText.length)
                val replacementText = "[Figura: $desc]"
                val delta = replacementText.length - (end - start)
                val updatedContent = buildString {
                    append(chapter.contentText.substring(0, start))
                    append(replacementText)
                    append(chapter.contentText.substring(end))
                }
                val updatedBlocks = blocks.mapIndexed { idx, b ->
                    when {
                        idx == targetIdx -> b.copy(
                            aiDescription = desc,
                            anchorCharEnd = start + replacementText.length
                        )
                        idx > targetIdx -> b.copy(
                            anchorCharStart = (b.anchorCharStart + delta).coerceAtLeast(0),
                            anchorCharEnd = (b.anchorCharEnd + delta).coerceAtLeast(0)
                        )
                        else -> b
                    }
                }
                withContext(Dispatchers.IO) {
                    dao.upsertChapter(
                        chapter.copy(
                            contentText = updatedContent,
                            mediaBlocksJson = encodeChapterMediaBlocksJson(updatedBlocks),
                            audioFilePath = null,
                            wordTimingsJson = null
                        )
                    )
                }
                _events.emit(AppEvent.ShowMessage("Descrição adicionada para leitura em voz alta!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Não foi possível descrever a figura."))
            }
        }
    }

    fun repairCurrentChapterWithAi(chapterIndexOverride: Int? = null) {
        val book = activeBook.value ?: return
        val targetIdx = chapterIndexOverride ?: book.currentChapterIndex
        val chapter = activeChapters.value.firstOrNull { it.chapterIndex == targetIdx }
            ?: activeChapters.value.getOrNull(book.currentChapterIndex)
            ?: return
        val mediaBlocks = parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
            .sortedBy { it.anchorCharStart }

        viewModelScope.launch {
            _isRepairingReflow.value = true
            try {
                val tokenized = StringBuilder()
                val placeholders = mutableListOf<Pair<Int, String>>()
                val originalSpans = mutableListOf<String>()
                var cursor = 0
                mediaBlocks.forEachIndexed { idx, block ->
                    val s = block.anchorCharStart.coerceIn(cursor, chapter.contentText.length)
                    val e = block.anchorCharEnd.coerceIn(s, chapter.contentText.length)
                    if (s > cursor) {
                        tokenized.append(chapter.contentText.substring(cursor, s))
                    }
                    tokenized.append("\n\n[[M_$idx]]\n\n")
                    val spanText = chapter.contentText.substring(s, e)
                        .ifBlank { "[${block.caption.ifBlank { "Figura" }}]" }
                    originalSpans.add(spanText)
                    placeholders.add(idx to (block.caption.ifBlank { block.altText }.ifBlank { "Figura ${idx + 1}" }))
                    cursor = e
                }
                if (cursor < chapter.contentText.length) {
                    tokenized.append(chapter.contentText.substring(cursor))
                }

                val res = geminiService.repairAndOrganizeChapterWithAi(
                    chapterTitle = chapter.title,
                    chapterText = tokenized.toString(),
                    mediaPlaceholders = placeholders
                )
                res.onSuccess { repairedObj ->
                    val working = repairedObj.cleanedText
                    val updatedBlocks = mediaBlocks.toMutableList()
                    val finalContent = StringBuilder()
                    val markerRegex = Regex("\\[\\[M_(\\d+)\\]\\]")
                    var pos = 0
                    val foundIndices = mutableSetOf<Int>()
                    for (m in markerRegex.findAll(working)) {
                        val idx = m.groupValues[1].toIntOrNull()
                        finalContent.append(working.substring(pos, m.range.first))
                        if (idx != null && idx in updatedBlocks.indices) {
                            foundIndices.add(idx)
                            val anchorStart = finalContent.length
                            val spanText = originalSpans[idx]
                            finalContent.append(spanText)
                            val anchorEnd = finalContent.length
                            updatedBlocks[idx] = updatedBlocks[idx].copy(
                                anchorCharStart = anchorStart,
                                anchorCharEnd = anchorEnd
                            )
                        }
                        pos = m.range.last + 1
                    }
                    finalContent.append(working.substring(pos))

                    updatedBlocks.indices.filterNot { it in foundIndices }.forEach { idx ->
                        if (finalContent.isNotEmpty() && !finalContent.endsWith("\n")) {
                            finalContent.append("\n\n")
                        }
                        val anchorStart = finalContent.length
                        val spanText = originalSpans[idx]
                        finalContent.append(spanText)
                        val anchorEnd = finalContent.length
                        updatedBlocks[idx] = updatedBlocks[idx].copy(
                            anchorCharStart = anchorStart,
                            anchorCharEnd = anchorEnd
                        )
                    }

                    val newContent = finalContent.toString()
                        .replace(Regex("\\n{3,}"), "\n\n")
                        .trim()

                    val oldHeadings = com.example.data.local.parseChapterHeadingsJson(chapter.headingsJson)
                    val remappedHeadings = oldHeadings.mapNotNull { h ->
                        val found = newContent.indexOf(h.title, ignoreCase = true)
                        if (found >= 0) h.copy(charOffset = found) else null
                    }
                    val effectiveTitle = repairedObj.cleanedTitle.ifBlank { chapter.title }.take(140)
                    val mergedHeadings = DocumentConversionEngine.mergeHeadings(
                        remappedHeadings,
                        DocumentConversionEngine.extractSubchapterHeadings(newContent, effectiveTitle)
                    )

                    withContext(Dispatchers.IO) {
                        dao.upsertChapter(
                            chapter.copy(
                                title = effectiveTitle,
                                contentText = newContent,
                                mediaBlocksJson = encodeChapterMediaBlocksJson(updatedBlocks),
                                headingsJson = com.example.data.local.encodeChapterHeadingsJson(mergedHeadings),
                                audioFilePath = null,
                                wordTimingsJson = null
                            )
                        )
                    }
                    _events.emit(AppEvent.ShowMessage("Título, texto e objetos organizados com IA!"))
                }.onFailure { err ->
                    val detContent = DocumentConversionEngine.normalizeAndOrganizeBookText(
                        chapter.contentText,
                        isPdfOrOcr = book.format.equals("PDF", ignoreCase = true)
                    )
                    val remappedBlocks = DocumentConversionEngine.remapMediaBlocksToText(detContent, mediaBlocks)
                    val cleanedHeadings = cleanStoredChapterHeadings(
                        chapter.title,
                        detContent,
                        com.example.data.local.parseChapterHeadingsJson(chapter.headingsJson)
                    )
                    val newHeadingsJson = com.example.data.local.encodeChapterHeadingsJson(cleanedHeadings)
                    val newMediaJson = encodeChapterMediaBlocksJson(remappedBlocks)
                    if (detContent != chapter.contentText || newHeadingsJson != chapter.headingsJson) {
                        withContext(Dispatchers.IO) {
                            dao.upsertChapter(
                                chapter.copy(
                                    contentText = detContent,
                                    mediaBlocksJson = newMediaJson,
                                    headingsJson = newHeadingsJson,
                                    wordTimingsJson = if (chapter.audioFilePath == null) null else chapter.wordTimingsJson
                                )
                            )
                        }
                        _events.emit(AppEvent.ShowMessage("Hifens e parágrafos organizados localmente!"))
                    } else {
                        _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao organizar o capítulo com IA."))
                    }
                }
            } finally {
                _isRepairingReflow.value = false
            }
        }
    }

    fun addHighlight(
        startOffset: Int,
        endOffset: Int,
        selectedText: String,
        noteText: String,
        colorKey: String,
        markStyle: HighlightMarkStyle = preferences.value.defaultHighlightStyle,
        chapterIndex: Int? = null
    ) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        val prefs = preferences.value
        viewModelScope.launch {
            highlightCoordinator.addHighlight(
                book = book,
                chapters = chapters,
                preferences = prefs,
                startOffset = startOffset,
                endOffset = endOffset,
                selectedText = selectedText,
                noteText = noteText,
                colorKey = colorKey,
                markStyle = markStyle,
                chapterIndex = chapterIndex
            )
        }
    }

    fun updateHighlight(
        highlightId: String,
        noteText: String,
        colorKey: String,
        markStyle: HighlightMarkStyle? = null,
        startOffset: Int? = null,
        endOffset: Int? = null,
        selectedText: String? = null
    ) {
        viewModelScope.launch {
            val current = allHighlights.value.firstOrNull { it.id == highlightId } ?: return@launch
            highlightCoordinator.updateHighlight(
                current = current,
                chapters = activeChapters.value,
                noteText = noteText,
                colorKey = colorKey,
                markStyle = markStyle,
                startOffset = startOffset,
                endOffset = endOffset,
                selectedText = selectedText
            )
        }
    }

    fun deleteHighlight(highlightId: String) {
        viewModelScope.launch {
            highlightCoordinator.deleteHighlight(highlightId)
        }
    }

    fun deleteHighlightsInRange(chapterIndex: Int, startOffset: Int, endOffset: Int) {
        val book = activeBook.value ?: return
        val snapshot = allHighlights.value
        viewModelScope.launch {
            highlightCoordinator.deleteHighlightsInRange(
                book = book,
                allHighlights = snapshot,
                chapterIndex = chapterIndex,
                startOffset = startOffset,
                endOffset = endOffset
            )
        }
    }

    fun addManualBookmark(title: String, snippet: String, charOffset: Int, chapterIndex: Int? = null) {
        val book = activeBook.value ?: return
        viewModelScope.launch {
            highlightCoordinator.addManualBookmark(
                book = book,
                title = title,
                snippet = snippet,
                charOffset = charOffset,
                chapterIndex = chapterIndex
            )
        }
    }

    fun saveSmartBookmarkSuggestion(suggestion: SmartBookmarkSuggestion) {
        val book = activeBook.value ?: return
        val chapter = activeChapters.value.getOrNull(book.currentChapterIndex) ?: return
        viewModelScope.launch {
            highlightCoordinator.saveSmartBookmarkSuggestion(book, chapter, suggestion)
        }
    }

    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch {
            highlightCoordinator.deleteBookmark(bookmarkId)
        }
    }

    fun analyzeCurrentChapterSmart() {
        val book = activeBook.value ?: return
        val chapter = activeChapters.value.getOrNull(book.currentChapterIndex) ?: return
        viewModelScope.launch {
            _smartInsightState.value = AiTaskState.Loading
            val res = geminiService.analyzeSmartChapter(chapter.title, chapter.contentText)
            res.onSuccess { insight ->
                _smartInsightState.value = AiTaskState.Success(insight)
                val keyPointsJson = JSONArray(insight.keyPoints).toString()
                withContext(Dispatchers.IO) {
                    dao.upsertChapter(
                        chapter.copy(
                            aiSummary = insight.summary,
                            aiKeyPointsJson = keyPointsJson
                        )
                    )
                }
            }.onFailure { err ->
                _smartInsightState.value = AiTaskState.Error(
                    err.localizedMessage ?: "Falha na análise inteligente."
                )
            }
        }
    }

    fun translateCurrentChapter(targetLang: String, engineOverride: String? = null) {
        val book = activeBook.value ?: return
        val chapter = activeChapters.value.firstOrNull { it.chapterIndex == book.currentChapterIndex }
            ?: activeChapters.value.getOrNull(book.currentChapterIndex)
            ?: return
        val bookId = book.id
        val chapterId = chapter.id
        // Cancel any previous translation for this specific chapter so switching engines or retrying is instant.
        chapterTranslationJobs.remove(chapterId)?.cancel()
        val job = viewModelScope.launch {
            prefsStore.setTranslationLanguage(targetLang)
            if (engineOverride != null) {
                prefsStore.setPreferredTranslatorEngine(engineOverride)
            }
            val currentDisplayMode = preferences.value.translationDisplayMode
            val targetDisplayMode = if (currentDisplayMode == TranslationDisplayMode.ORIGINAL) {
                TranslationDisplayMode.BILINGUAL
            } else {
                currentDisplayMode
            }
            if (targetDisplayMode != currentDisplayMode) {
                val targetNarrationMode = targetDisplayMode.toNarrationMode()
                _liveTranslationModeOverride.value = targetDisplayMode to targetNarrationMode
                prefsStore.setTranslationAndNarrationModes(targetDisplayMode, targetNarrationMode)
                if (_liveTranslationModeOverride.value == (targetDisplayMode to targetNarrationMode)) {
                    _liveTranslationModeOverride.value = null
                }
            }
            _showTranslatedChapter.value = (targetDisplayMode == TranslationDisplayMode.TRANSLATED)
            updateChapterTranslationState(chapterId, bookId, AiTaskState.Loading)
            val accumulated = StringBuilder()

            val chosenEngine = OnlineTranslatorFallback.normalizeEngineKey(
                engineOverride ?: preferences.value.preferredTranslatorEngine
            )
            val aiSettings = preferences.value.aiSettings
            val hasAi = aiSettings.provider != AiProviderOption.NONE &&
                (!aiSettings.provider.requiresApiKey || aiSettings.apiKeyFor().isNotBlank())

            try {
                val tryAiOnly = chosenEngine == "AI"
                if (tryAiOnly && hasAi) {
                    geminiService.translateChapterStream(chapter.title, chapter.contentText, targetLang)
                        .collect { chunk ->
                            accumulated.append(chunk)
                            updateChapterTranslationState(chapterId, bookId, AiTaskState.Streaming(accumulated.toString()))
                        }
                    val finalText = accumulated.toString().trim()
                    if (finalText.isNotBlank()) {
                        updateChapterTranslationState(chapterId, bookId, AiTaskState.Success(finalText))
                        withContext(Dispatchers.IO) {
                            dao.upsertChapter(
                                chapter.copy(
                                    translatedText = finalText,
                                    translatedLanguage = targetLang
                                )
                            )
                        }
                        return@launch
                    } else {
                        updateChapterTranslationState(chapterId, bookId, AiTaskState.Error("A IA devolveu uma tradução vazia."))
                        return@launch
                    }
                } else if (tryAiOnly && !hasAi) {
                    updateChapterTranslationState(
                        chapterId,
                        bookId,
                        AiTaskState.Error("Configure um provedor de IA em Definições > IA ou escolha Google/Auto no tradutor.")
                    )
                    return@launch
                }

                val webRes = OnlineTranslatorFallback.translateTextDetailed(chapter.contentText, targetLang, chosenEngine)
                webRes.onSuccess { detailed ->
                    withContext(Dispatchers.IO) {
                        dao.upsertChapter(
                            chapter.copy(
                                translatedText = detailed.text,
                                translatedLanguage = targetLang
                            )
                        )
                    }
                    if (!detailed.isComplete) {
                        updateChapterTranslationState(chapterId, bookId, AiTaskState.Success(detailed.text))
                        _events.emit(
                            AppEvent.ShowMessage(
                                "Capítulo traduzido com aviso: ${detailed.failedSegments} trecho(s) não traduzido(s) pelo ${OnlineTranslatorFallback.translatorDisplayName(chosenEngine)}."
                            )
                        )
                    } else {
                        updateChapterTranslationState(chapterId, bookId, AiTaskState.Success(detailed.text))
                    }
                }.onFailure { err ->
                    updateChapterTranslationState(
                        chapterId,
                        bookId,
                        AiTaskState.Error(err.localizedMessage ?: "Não foi possível traduzir este capítulo.")
                    )
                }
            } catch (e: CancellationException) {
                if (chapterTranslationStatesById[chapterId] is AiTaskState.Loading ||
                    chapterTranslationStatesById[chapterId] is AiTaskState.Streaming
                ) {
                    updateChapterTranslationState(chapterId, bookId, AiTaskState.Idle)
                }
                throw e
            } catch (e: Exception) {
                updateChapterTranslationState(
                    chapterId,
                    bookId,
                    AiTaskState.Error(e.localizedMessage ?: "Falha na tradução do capítulo.")
                )
            } finally {
                if (chapterTranslationJobs[chapterId] === coroutineContext[Job]) {
                    chapterTranslationJobs.remove(chapterId)
                }
            }
        }
        chapterTranslationJobs[chapterId] = job
    }

    fun cancelChapterTranslation(chapterId: String? = null) {
        val targetChapterId = chapterId ?: run {
            val book = activeBook.value ?: return
            (activeChapters.value.firstOrNull { it.chapterIndex == book.currentChapterIndex }
                ?: activeChapters.value.getOrNull(book.currentChapterIndex))?.id
        } ?: return
        chapterTranslationJobs.remove(targetChapterId)?.cancel()
        val bookId = activeBook.value?.id.orEmpty()
        updateChapterTranslationState(targetChapterId, bookId, AiTaskState.Idle)
    }

    fun translateEntireBook(targetLang: String, forceRetranslate: Boolean = false) {
        val book = activeBook.value ?: return
        val bookId = book.id
        val bookTitle = book.title
        val chaptersSnapshot = activeChapters.value
        if (chaptersSnapshot.isEmpty()) return

        // Only cancel a previous run for THIS SAME book; other books keep running independently.
        bookTranslationJobs.remove(bookId)?.cancel()

        val chosenEngine = OnlineTranslatorFallback.normalizeEngineKey(
            preferences.value.preferredTranslatorEngine.let { if (it == "AI") "AUTO" else it }
        )
        val total = chaptersSnapshot.size

        val job = viewModelScope.launch {
            prefsStore.setTranslationLanguage(targetLang)
            val doneCounter = AtomicInteger(0)
            val failedCounter = AtomicInteger(0)
            val partialCounter = AtomicInteger(0)
            val lastFailureReason = java.util.concurrent.atomic.AtomicReference<String?>(null)

            fun publishProgress() {
                _bookTranslationsById.update { current ->
                    current + (
                        bookId to BookTranslationTask(
                            bookId = bookId,
                            bookTitle = bookTitle,
                            targetLang = targetLang,
                            engine = chosenEngine,
                            done = doneCounter.get(),
                            total = total,
                            failedChapters = failedCounter.get(),
                            partialChapters = partialCounter.get()
                        )
                    )
                }
            }

            publishProgress()
            val chapterSemaphore = Semaphore(2)
            try {
                coroutineScope {
                    chaptersSnapshot.map { chapter ->
                        async {
                            chapterSemaphore.withPermit {
                                val alreadyGood = !forceRetranslate &&
                                    !chapter.translatedText.isNullOrBlank() &&
                                    chapter.translatedLanguage == targetLang &&
                                    !OnlineTranslatorFallback.looksMostlyUntranslated(chapter.contentText, chapter.translatedText)

                                if (chapter.contentText.isBlank() || alreadyGood) {
                                    doneCounter.incrementAndGet()
                                    publishProgress()
                                    return@withPermit
                                }

                                val webRes = OnlineTranslatorFallback.translateTextDetailed(
                                    chapter.contentText,
                                    targetLang,
                                    chosenEngine
                                )
                                webRes.onSuccess { detailed ->
                                    withContext(Dispatchers.IO) {
                                        dao.upsertChapter(
                                            chapter.copy(
                                                translatedText = detailed.text,
                                                translatedLanguage = targetLang
                                            )
                                        )
                                    }
                                    if (!detailed.isComplete) {
                                        partialCounter.incrementAndGet()
                                        detailed.lastErrorMessage?.let { lastFailureReason.set(it) }
                                    }
                                }.onFailure { err ->
                                    failedCounter.incrementAndGet()
                                    lastFailureReason.set(err.localizedMessage ?: "erro de ligação")
                                }
                                doneCounter.incrementAndGet()
                                publishProgress()
                            }
                        }
                    }.awaitAll()
                }

                val failed = failedCounter.get()
                val partial = partialCounter.get()
                val engineLabel = OnlineTranslatorFallback.translatorDisplayName(chosenEngine)
                val msg = when {
                    failed == total -> "Falha ao traduzir «$bookTitle» com $engineLabel: ${lastFailureReason.get().orEmpty()}".trim()
                    failed > 0 || partial > 0 -> buildString {
                        append("Tradução de «$bookTitle» concluída com avisos ($total cap.): ")
                        if (failed > 0) append("$failed falharam ")
                        if (partial > 0) append("$partial com trechos por traduzir")
                        append(". Tente novamente com outro motor se desejar.")
                    }
                    else -> "Tradução completa de «$bookTitle» ($total/$total capítulos)."
                }
                _events.emit(AppEvent.ShowMessage(msg))
            } catch (e: CancellationException) {
                _events.emit(AppEvent.ShowMessage("Tradução de «$bookTitle» cancelada."))
                throw e
            } finally {
                if (bookTranslationJobs[bookId] === coroutineContext[Job]) {
                    bookTranslationJobs.remove(bookId)
                }
                _bookTranslationsById.update { it - bookId }
            }
        }
        bookTranslationJobs[bookId] = job
    }

    fun cancelBookTranslation(bookId: String? = null) {
        val targetId = bookId ?: _activeBookId.value ?: return
        bookTranslationJobs.remove(targetId)?.cancel()
        _bookTranslationsById.update { it - targetId }
    }

    fun editOrRemoveChapterRange(
        chapterIndex: Int,
        startOffset: Int,
        endOffset: Int,
        replacement: String,
        applyToAllInChapter: Boolean = false,
        editTranslatedText: Boolean = false
    ) {
        val chapter = activeChapters.value.firstOrNull { it.chapterIndex == chapterIndex }
            ?: activeChapters.value.getOrNull(chapterIndex)
            ?: return
        val chapterHighlights = activeBookHighlights.value.filter { it.chapterIndex == chapter.chapterIndex }
        val result = com.example.engine.applyChapterTextEdit(
            chapter = chapter,
            highlights = chapterHighlights,
            startOffset = startOffset,
            endOffset = endOffset,
            replacement = replacement,
            applyToAllOccurrences = applyToAllInChapter,
            editTranslatedText = editTranslatedText
        ) ?: return
        val sourceText = if (editTranslatedText) chapter.translatedText.orEmpty() else chapter.contentText
        val s = startOffset.coerceIn(0, sourceText.length)
        val e = endOffset.coerceIn(s, sourceText.length)
        val preview = sourceText.substring(s, e).trim().take(28)
        val summary = if (replacement.isEmpty()) {
            if (result.occurrenceCount > 1) "Remoção (${result.occurrenceCount}x) \"$preview\"" else "Remoção \"$preview\""
        } else {
            if (result.occurrenceCount > 1) "Edição (${result.occurrenceCount}x) \"$preview\"" else "Edição \"$preview\""
        }
        _readerTextUndoStack.update { current ->
            (current + ReaderTextUndoEntry.ChapterEdit(
                bookId = chapter.bookId,
                summary = summary,
                previousChapter = chapter,
                previousHighlights = chapterHighlights
            )).takeLast(25)
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.upsertChapter(result.updatedChapter)
                result.removedHighlightIds.forEach { hlId ->
                    dao.deleteHighlightById(hlId)
                }
                result.updatedHighlights.forEach { hl ->
                    dao.upsertHighlight(hl)
                }
            }
            ttsManager.stopAllPlayback()
            val msg = when {
                replacement.isEmpty() && result.occurrenceCount > 1 ->
                    "${result.occurrenceCount} ocorrências removidas do capítulo e da narração."
                replacement.isEmpty() ->
                    "Trecho removido do parágrafo e da narração."
                result.occurrenceCount > 1 ->
                    "${result.occurrenceCount} ocorrências atualizadas no capítulo."
                else ->
                    "Trecho atualizado com sucesso."
            }
            _events.emit(
                AppEvent.ShowMessage(
                    text = msg,
                    actionLabel = "Desfazer",
                    action = AppSnackbarAction.UNDO_READER_TEXT_EDIT
                )
            )
        }
    }

    fun undoLastReaderTextEdit() {
        val currentBookId = _activeBookId.value
        val stack = _readerTextUndoStack.value
        val targetIdx = stack.indexOfLast { entry ->
            currentBookId == null || entry.bookId == currentBookId || entry is ReaderTextUndoEntry.SkippedTtsWord
        }
        if (targetIdx < 0) return
        val entry = stack[targetIdx]
        _readerTextUndoStack.update { list ->
            if (targetIdx in list.indices) list.toMutableList().apply { removeAt(targetIdx) } else list
        }
        viewModelScope.launch {
            when (entry) {
                is ReaderTextUndoEntry.ChapterEdit -> {
                    withContext(Dispatchers.IO) {
                        dao.upsertChapter(entry.previousChapter)
                        entry.previousHighlights.forEach { hl ->
                            dao.upsertHighlight(hl)
                        }
                    }
                    ttsManager.stopAllPlayback()
                    _events.emit(AppEvent.ShowMessage("Alteração desfeita: ${entry.summary}."))
                }
                is ReaderTextUndoEntry.SkippedTtsWord -> {
                    prefsStore.removeSkippedTtsWord(entry.word)
                    _events.emit(AppEvent.ShowMessage("\"${entry.word}\" voltou a ser lida na narração."))
                }
            }
        }
    }

    fun toggleTranslationView(showTranslated: Boolean) {
        setTranslationDisplayMode(
            if (showTranslated) TranslationDisplayMode.TRANSLATED else TranslationDisplayMode.ORIGINAL
        )
    }

    private fun applySyncedTranslationModes(
        displayMode: TranslationDisplayMode,
        narrationMode: AudioNarrationMode,
        restartPlaybackIfMismatched: Boolean = true
    ) {
        val targetPair = displayMode to narrationMode
        _liveTranslationModeOverride.value = targetPair
        _showTranslatedChapter.value = (displayMode == TranslationDisplayMode.TRANSLATED)

        if (displayMode == TranslationDisplayMode.ORIGINAL) {
            val currentRepeat = _paragraphRepeatState.value
            if (currentRepeat.hasValidSelection && currentRepeat.isTranslatedText) {
                _paragraphRepeatState.value = ParagraphRepeatState()
                val audioNow = ttsManager.state.value
                val willRestartRightBelow = restartPlaybackIfMismatched &&
                    audioNow.activeChapterId == currentRepeat.chapterId &&
                    audioNow.isPlaying
                if (!willRestartRightBelow && audioNow.activeChapterId == currentRepeat.chapterId) {
                    expandTtsManagerAfterParagraphRepeatCleared(currentRepeat.chapterId)
                }
            }
        }

        viewModelScope.launch {
            prefsStore.setTranslationAndNarrationModes(displayMode, narrationMode)
            if (_liveTranslationModeOverride.value == targetPair) {
                _liveTranslationModeOverride.value = null
            }
        }

        if (!restartPlaybackIfMismatched) return

        val audioSt = ttsManager.state.value
        val activeChId = audioSt.activeChapterId ?: return
        val chapter = activeChapters.value.firstOrNull { it.id == activeChId } ?: return
        val isPlayingNow = audioSt.isPlaying
        val currentlyBilingual = audioSt.activeBilingualPhase != null || ttsManager.isBilingualPlaybackActive
        val currentlyTranslationOnly = !currentlyBilingual && ttsManager.isTranslationTrackPlaybackActive
        val modeMismatch = when (narrationMode) {
            AudioNarrationMode.ORIGINAL -> currentlyBilingual || currentlyTranslationOnly
            AudioNarrationMode.BOTH -> !currentlyBilingual
            AudioNarrationMode.TRANSLATION -> !currentlyTranslationOnly
        }
        if (!modeMismatch) return

        val activePos = audioSt.activeSegmentRange?.first ?: 0
        val mappedOffset = when {
            narrationMode == AudioNarrationMode.ORIGINAL && currentlyTranslationOnly -> {
                val transLen = chapter.translatedText?.length?.coerceAtLeast(1) ?: 1
                ((activePos.toDouble() / transLen) * chapter.contentText.length).toInt()
                    .coerceIn(0, (chapter.contentText.length - 1).coerceAtLeast(0))
            }
            narrationMode == AudioNarrationMode.TRANSLATION && !currentlyTranslationOnly -> {
                val origLen = chapter.contentText.length.coerceAtLeast(1)
                val transLen = chapter.translatedText?.length ?: 0
                if (transLen > 0) {
                    ((activePos.toDouble() / origLen) * transLen).toInt().coerceIn(0, transLen - 1)
                } else 0
            }
            else -> activePos
        }

        if (isPlayingNow) {
            if (narrationMode != AudioNarrationMode.ORIGINAL && chapter.translatedText.isNullOrBlank()) {
                ttsManager.pausePlayback()
            } else {
                togglePlayCurrentChapter(
                    startCharOffset = mappedOffset,
                    chapterIndexOverride = chapter.chapterIndex,
                    forceStart = true
                )
            }
        } else {
            // Stop stale paused track so next Play starts fresh in the newly selected mode.
            ttsManager.stopPlaybackAndClearTrack()
        }
    }

    fun setTranslationDisplayMode(mode: TranslationDisplayMode) {
        applySyncedTranslationModes(
            displayMode = mode,
            narrationMode = mode.toNarrationMode(),
            restartPlaybackIfMismatched = true
        )
    }

    fun translateQuickSelection(text: String, targetLang: String = preferences.value.translationTargetLang) {
        val clean = text.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _dictionaryState.value = AiTaskState.Loading
            val engine = preferences.value.preferredWordTranslatorEngine
            val aiSettings = preferences.value.aiSettings
            val hasAi = aiSettings.provider != AiProviderOption.NONE &&
                (!aiSettings.provider.requiresApiKey || aiSettings.apiKeyFor().isNotBlank())

            val chosenWordEngine = OnlineTranslatorFallback.normalizeEngineKey(engine)
            val resultText = if (chosenWordEngine == "AI") {
                if (!hasAi) {
                    _dictionaryState.value = AiTaskState.Error(
                        "Configure um provedor de IA em Definições > IA ou escolha Google/MyMemory/LibreTranslate para palavras."
                    )
                    return@launch
                }
                val aiRes = runCatching { geminiService.lookupWordOrPhrase(clean, clean, targetLang) }.getOrNull()
                if (aiRes != null && aiRes.isSuccess) {
                    _dictionaryState.value = AiTaskState.Success(aiRes.getOrThrow())
                    return@launch
                }
                Result.failure(aiRes?.exceptionOrNull() ?: IllegalStateException("Falha ao traduzir seleção com IA."))
            } else {
                OnlineTranslatorFallback.translateText(clean, targetLang, chosenWordEngine)
            }

            resultText.onSuccess { translated ->
                val engineLabel = OnlineTranslatorFallback.translatorDisplayName(engine)
                _dictionaryState.value = AiTaskState.Success(
                    DictionaryLookupResult(
                        term = clean,
                        partOfSpeech = "$engineLabel ($targetLang)",
                        translation = translated,
                        definitionPt = translated,
                        contextMeaning = "Original: \"$clean\"",
                        exampleSentence = ""
                    )
                )
            }.onFailure { err ->
                _dictionaryState.value = AiTaskState.Error(
                    err.localizedMessage ?: "Falha ao traduzir seleção."
                )
            }
        }
    }

    fun lookupWordOrPhrase(term: String, contextSentence: String, sourceOverride: String? = null) {
        val targetLang = preferences.value.translationTargetLang
        viewModelScope.launch {
            if (sourceOverride != null) {
                prefsStore.setPreferredDictionarySource(sourceOverride)
            }
            _dictionaryState.value = AiTaskState.Loading
            val chosenSource = sourceOverride ?: preferences.value.preferredDictionarySource
            val aiSettings = preferences.value.aiSettings
            val hasAi = aiSettings.provider != AiProviderOption.NONE &&
                (!aiSettings.provider.requiresApiKey || aiSettings.apiKeyFor().isNotBlank())

            if (chosenSource == "AI" || (chosenSource == "AUTO" && hasAi)) {
                val res = runCatching { geminiService.lookupWordOrPhrase(term, contextSentence, targetLang) }.getOrNull()
                if (res != null && res.isSuccess) {
                    _dictionaryState.value = AiTaskState.Success(res.getOrThrow())
                    return@launch
                } else if (chosenSource == "AI") {
                    _dictionaryState.value = AiTaskState.Error(
                        res?.exceptionOrNull()?.localizedMessage ?: "Configure uma IA nas opções para consultar definição por IA."
                    )
                    return@launch
                }
            }

            val fallbackRes = OnlineTranslatorFallback.lookupDefinition(
                term = term,
                contextSentence = contextSentence,
                targetLang = targetLang,
                dictionarySource = if (chosenSource == "AI") "AUTO" else chosenSource
            )
            fallbackRes.onSuccess { data ->
                _dictionaryState.value = AiTaskState.Success(data)
            }.onFailure { err ->
                _dictionaryState.value = AiTaskState.Error(
                    err.localizedMessage ?: "Erro ao consultar o dicionário."
                )
            }
        }
    }

    fun setCustomBookCoverFromUri(bookId: String, uri: Uri) {
        viewModelScope.launch {
            val book = withContext(Dispatchers.IO) { dao.getBookById(bookId) } ?: return@launch
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val appCtx = conversionEngine.appContext
                    val coversDir = java.io.File(appCtx.filesDir, "custom_covers").apply { mkdirs() }
                    val destFile = java.io.File(coversDir, "cover_${bookId}_${System.currentTimeMillis()}.jpg")
                    val bytes = appCtx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    val bmp = com.example.engine.SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 1024, 1024)
                        ?: return@runCatching null
                    destFile.outputStream().use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                    bmp.recycle()
                    destFile.absolutePath
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Failed to save custom cover from URI", err)
                }.getOrNull()
            }
            if (savedPath != null) {
                withContext(Dispatchers.IO) { dao.updateBookCover(book.id, savedPath, book.coverColorHex) }
                _events.emit(AppEvent.ShowMessage("Capa personalizada aplicada com sucesso!"))
            } else {
                _events.emit(AppEvent.ShowMessage("Não foi possível carregar a imagem do dispositivo."))
            }
        }
    }

    fun setCustomBookCoverFromUrl(bookId: String, imageUrl: String) {
        val cleanUrl = imageUrl.trim()
        if (cleanUrl.isBlank()) return
        val normalizedCheck = CoverUrlResolver.normalizeUrlInput(cleanUrl)
        if (normalizedCheck == null) {
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("URL de imagem inválida. Cole o link direto da imagem ou página."))
            }
            return
        }
        viewModelScope.launch {
            val book = withContext(Dispatchers.IO) { dao.getBookById(bookId) } ?: return@launch
            val savedResult = withContext(Dispatchers.IO) {
                runCatching {
                    val appCtx = conversionEngine.appContext
                    val coversDir = java.io.File(appCtx.filesDir, "custom_covers").apply { mkdirs() }
                    CoverUrlResolver.downloadAndSaveCover(
                        coversDir = coversDir,
                        bookId = bookId,
                        rawUrlInput = normalizedCheck,
                        fallbackHex = book.coverColorHex
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Failed to download custom cover from URL", err)
                }.getOrNull()
            }
            if (savedResult != null) {
                withContext(Dispatchers.IO) {
                    dao.updateBookCover(book.id, savedResult.coverPath, savedResult.coverColorHex)
                }
                _events.emit(AppEvent.ShowMessage("Capa aplicada com sucesso!"))
            } else {
                _events.emit(AppEvent.ShowMessage("O servidor bloqueou ou não retornou imagem válida. Tente outra imagem."))
            }
        }
    }

    fun pauseAudioPlayback() {
        ttsManager.pausePlayback()
    }

    fun clearChapterRepeat() {
        val hadChapterRepeat = _chapterRepeatState.value.isActive
        val prevPara = _paragraphRepeatState.value
        val hadParagraphRepeat = prevPara.hasValidSelection
        _chapterRepeatState.value = ChapterRepeatState()
        _paragraphRepeatState.value = ParagraphRepeatState()
        expandTtsManagerAfterParagraphRepeatCleared(
            chapterId = ttsManager.state.value.activeChapterId ?: prevPara.chapterId
        )
        val msg = when {
            hadChapterRepeat && hadParagraphRepeat -> "Repetição de capítulos e parágrafos desativada."
            hadParagraphRepeat -> "Repetição de parágrafos desativada."
            else -> "Repetição de capítulos desativada."
        }
        viewModelScope.launch {
            _events.emit(AppEvent.ShowMessage(msg))
        }
    }

    fun configureChapterRepeat(
        scope: ChapterRepeatScope,
        selectedChapterIndices: List<Int>,
        maxPasses: Int?,
        startPlaybackNow: Boolean = false,
        currentDisplayChapterIndex: Int? = null
    ) {
        val book = activeBook.value
        val chapters = activeChapters.value
        val validIndices = chapters.map { it.chapterIndex }
        if (scope == ChapterRepeatScope.OFF || chapters.isEmpty()) {
            clearChapterRepeat()
            return
        }

        val normalizedMax = maxPasses?.coerceIn(1, 99)
        val normalizedSelection = when (scope) {
            ChapterRepeatScope.OFF -> emptyList()
            ChapterRepeatScope.CURRENT_CHAPTER -> {
                val activeChIdx = ttsManager.state.value.activeChapterId?.let { chId ->
                    chapters.firstOrNull { it.id == chId }?.chapterIndex
                }
                val fallbackIdx = currentDisplayChapterIndex ?: activeChIdx ?: book?.currentChapterIndex
                listOfNotNull(fallbackIdx?.takeIf { it in validIndices } ?: validIndices.firstOrNull())
            }
            ChapterRepeatScope.SELECTED_CHAPTERS -> {
                ChapterRepeatEngine.normalizeSelection(selectedChapterIndices, validIndices)
            }
        }
        if (normalizedSelection.isEmpty()) {
            _chapterRepeatState.value = ChapterRepeatState()
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Selecione pelo menos 1 capítulo para repetir."))
            }
            return
        }

        val newState = ChapterRepeatState(
            scope = scope,
            bookId = book?.id,
            selectedChapterIndices = normalizedSelection,
            maxPasses = normalizedMax,
            currentPass = 1
        )
        if (_paragraphRepeatState.value.hasValidSelection) {
            val prevCh = _paragraphRepeatState.value.chapterId
            _paragraphRepeatState.value = ParagraphRepeatState()
            if (!startPlaybackNow) {
                expandTtsManagerAfterParagraphRepeatCleared(
                    chapterId = ttsManager.state.value.activeChapterId ?: prevCh
                )
            }
        }
        _chapterRepeatState.value = newState

        if (startPlaybackNow) {
            val activeChIdx = ttsManager.state.value.activeChapterId?.let { chId ->
                chapters.firstOrNull { it.id == chId }?.chapterIndex
            } ?: currentDisplayChapterIndex ?: book?.currentChapterIndex ?: validIndices.first()
            val startIdx = ChapterRepeatEngine.resolveInitialChapterToPlay(
                state = newState,
                currentChapterIndex = activeChIdx,
                allChapterIndices = validIndices
            )
            if (book != null && startIdx != book.currentChapterIndex) {
                val progress = ((startIdx + 1).toDouble() / chapters.size.coerceAtLeast(1)).coerceIn(0.0, 1.0)
                viewModelScope.launch(Dispatchers.IO) {
                    dao.updateProgress(book.id, startIdx, 0, progress, System.currentTimeMillis())
                }
            }
            togglePlayCurrentChapter(startCharOffset = 0, chapterIndexOverride = startIdx, forceStart = true)
        } else {
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Repetição configurada: ${newState.readableSummary()}"))
            }
        }
    }

    private fun expandTtsManagerAfterParagraphRepeatCleared(
        chapterId: String?,
        completedEndOffset: Int? = null
    ) {
        val targetChapterId = chapterId ?: ttsManager.state.value.activeChapterId ?: return
        val chapters = activeChapters.value
        val chapter = chapters.firstOrNull { it.id == targetChapterId }
        val isBilingualOrTranslated = ttsManager.isBilingualPlaybackActive || ttsManager.isTranslationTrackPlaybackActive
        val canUseOffline = !isBilingualOrTranslated &&
            chapter != null &&
            ttsManager.isOfflineAudioMatchingCurrentVoice(
                chapter.audioFilePath,
                respectMismatchPreference = true
            )
        val expanded = ttsManager.expandRestrictedRangesToFullChapter(
            expectedChapterId = targetChapterId,
            completedEndOffset = completedEndOffset,
            offlineAudioPath = if (canUseOffline) chapter?.audioFilePath else null,
            wordTimingsJson = if (canUseOffline) chapter?.wordTimingsJson else null
        )
        if (expanded &&
            ttsManager.state.value.isPlaying &&
            chapter != null &&
            !ttsManager.isBilingualPlaybackActive &&
            !ttsManager.isTranslationTrackPlaybackActive &&
            preferences.value.ttsPreloadChapters
        ) {
            val preloadTargetIdx = ChapterRepeatEngine.peekNextPreloadChapterIndex(
                state = _chapterRepeatState.value,
                currentChapterIndex = chapter.chapterIndex,
                allChapterIndices = chapters.map { it.chapterIndex }
            )
            val nextChapter = preloadTargetIdx?.let { idx ->
                chapters.firstOrNull { it.chapterIndex == idx }
            }
            if (nextChapter != null &&
                nextChapter.contentText.isNotBlank() &&
                !ttsManager.isOfflineAudioMatchingCurrentVoice(nextChapter.audioFilePath)
            ) {
                val nextMediaRanges = parseChapterMediaBlocksJson(nextChapter.mediaBlocksJson)
                    .map { it.anchorCharStart..it.anchorCharEnd }
                ttsManager.queueNextChapterPreload(
                    chapterId = nextChapter.id,
                    chapterText = nextChapter.contentText,
                    mediaRanges = nextMediaRanges,
                    chapterTitle = nextChapter.title
                )
            }
        }
    }

    fun clearParagraphRepeat() {
        val prev = _paragraphRepeatState.value
        _paragraphRepeatState.value = ParagraphRepeatState()
        expandTtsManagerAfterParagraphRepeatCleared(
            chapterId = ttsManager.state.value.activeChapterId ?: prev.chapterId
        )
        viewModelScope.launch {
            _events.emit(AppEvent.ShowMessage("Repetição de parágrafos desativada."))
        }
    }

    fun configureParagraphRepeat(
        chapterId: String,
        chapterIndex: Int,
        selectedIndices: List<Int>,
        maxPasses: Int?,
        isTranslatedText: Boolean = false,
        startPlaybackNow: Boolean = false
    ) {
        val book = activeBook.value ?: return
        val chapter = activeChapters.value.firstOrNull { it.id == chapterId }
            ?: activeChapters.value.firstOrNull { it.chapterIndex == chapterIndex }
            ?: return
        val useTranslated = isTranslatedText && !chapter.translatedText.isNullOrBlank()
        val sourceText = if (useTranslated) chapter.translatedText.orEmpty() else chapter.contentText
        val built = ParagraphRepeatEngine.buildState(
            bookId = book.id,
            chapterId = chapter.id,
            chapterIndex = chapter.chapterIndex,
            chapterText = sourceText,
            selectedIndices = selectedIndices,
            maxPasses = maxPasses,
            isTranslatedText = useTranslated
        )
        if (built == null) {
            val prev = _paragraphRepeatState.value
            _paragraphRepeatState.value = ParagraphRepeatState()
            expandTtsManagerAfterParagraphRepeatCleared(
                chapterId = ttsManager.state.value.activeChapterId ?: prev.chapterId
            )
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Selecione pelo menos 1 parágrafo para repetir."))
            }
            return
        }
        // Clear any chapter-wide repeat rule so the paragraph loop has full control.
        if (_chapterRepeatState.value.isActive) {
            _chapterRepeatState.value = ChapterRepeatState()
        }
        _paragraphRepeatState.value = built
        if (startPlaybackNow) {
            togglePlayCurrentChapter(
                startCharOffset = built.firstStartOffset(),
                chapterIndexOverride = chapter.chapterIndex,
                forceStart = true
            )
        } else {
            val audioSt = ttsManager.state.value
            if (audioSt.activeChapterId == chapter.id) {
                if (audioSt.isPlaying) {
                    togglePlayCurrentChapter(
                        startCharOffset = built.firstStartOffset(),
                        chapterIndexOverride = chapter.chapterIndex,
                        forceStart = true
                    )
                } else {
                    val mediaRanges = if (useTranslated) {
                        emptyList()
                    } else {
                        parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
                            .map { it.anchorCharStart..it.anchorCharEnd }
                    }
                    val resolvedTransLang = chapter.translatedLanguage?.takeIf { it.isNotBlank() }
                        ?: preferences.value.translationTargetLang
                    ttsManager.applyRestrictedRangesWhilePaused(
                        chapterId = chapter.id,
                        chapterText = sourceText,
                        mediaRanges = mediaRanges,
                        restrictedCharRanges = built.charRanges,
                        isTranslation = useTranslated,
                        translationTargetLang = resolvedTransLang
                    )
                }
            }
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Repetição configurada: ${built.readableSummary()}"))
            }
        }
    }

    fun repeatParagraphsFromSelection(
        chapterIndex: Int,
        startOffset: Int,
        endOffset: Int,
        isTranslatedText: Boolean = false
    ) {
        val book = activeBook.value ?: return
        val chapter = activeChapters.value.firstOrNull { it.chapterIndex == chapterIndex }
            ?: activeChapters.value.getOrNull(chapterIndex)
            ?: return
        val useTranslated = isTranslatedText && !chapter.translatedText.isNullOrBlank()
        val sourceText = if (useTranslated) chapter.translatedText.orEmpty() else chapter.contentText
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(sourceText)
        val matched = ParagraphRepeatEngine.findParagraphIndicesInRange(spans, startOffset, endOffset)
        if (matched.isEmpty()) {
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Nenhum parágrafo encontrado na seleção."))
            }
            return
        }
        configureParagraphRepeat(
            chapterId = chapter.id,
            chapterIndex = chapter.chapterIndex,
            selectedIndices = matched,
            maxPasses = null,
            isTranslatedText = useTranslated,
            startPlaybackNow = true
        )
        viewModelScope.launch {
            val built = _paragraphRepeatState.value
            if (built.hasValidSelection) {
                _events.emit(AppEvent.ShowMessage("Repetindo ${built.formatRangeLabel()} em loop (${book.title})."))
            }
        }
    }

    fun togglePlayCurrentChapter(
        startCharOffset: Int = 0,
        chapterIndexOverride: Int? = null,
        forceStart: Boolean = false,
        includeMediaRange: IntRange? = null
    ) {
        val book = activeBook.value ?: return
        val audioSt = ttsManager.state.value
        val activeAudioChIdx = audioSt.activeChapterId?.let { chId ->
            activeChapters.value.firstOrNull { it.id == chId }?.chapterIndex
        }
        val targetIdx = chapterIndexOverride ?: activeAudioChIdx ?: book.currentChapterIndex
        val chapter = activeChapters.value.firstOrNull { it.chapterIndex == targetIdx }
            ?: activeChapters.value.getOrNull(book.currentChapterIndex)
            ?: return
        val mode = preferences.value.audioNarrationMode
        val targetLang = preferences.value.translationTargetLang
        ttsManager.updateNotificationMetadata(
            bookTitle = book.title,
            chapterTitle = chapter.title,
            coverImagePath = book.coverImagePath,
            coverColorHex = book.coverColorHex
        )

        val onChapterDone: () -> Unit = {
            when (
                val paraTransition = ParagraphRepeatEngine.resolveNextOnPassCompleted(
                    state = _paragraphRepeatState.value,
                    finishedChapterId = chapter.id
                )
            ) {
                is ParagraphRepeatTransition.ReplayParagraphs -> {
                    _paragraphRepeatState.value = paraTransition.updatedState
                    togglePlayCurrentChapter(
                        startCharOffset = paraTransition.updatedState.firstStartOffset(),
                        chapterIndexOverride = chapter.chapterIndex,
                        forceStart = true
                    )
                }
                is ParagraphRepeatTransition.CompletedAllPasses -> {
                    val finishedEndOffset = _paragraphRepeatState.value.charRanges
                        .maxOfOrNull { it.last + 1 }
                    _paragraphRepeatState.value = paraTransition.updatedState
                    expandTtsManagerAfterParagraphRepeatCleared(
                        chapterId = chapter.id,
                        completedEndOffset = finishedEndOffset
                    )
                    viewModelScope.launch {
                        _events.emit(
                            AppEvent.ShowMessage(
                                "Repetição de parágrafos concluída (${paraTransition.completedPasses}x)!"
                            )
                        )
                    }
                }
                ParagraphRepeatTransition.FallThroughDefault -> {
                    val stopForTimer = ttsManager.notifyChapterCompletedForSleepTimer()
                    if (!stopForTimer) {
                        val allIndices = activeChapters.value.map { it.chapterIndex }
                        when (
                            val transition = ChapterRepeatEngine.resolveNextOnChapterCompleted(
                                state = _chapterRepeatState.value,
                                finishedChapterIndex = chapter.chapterIndex,
                                allChapterIndices = allIndices
                            )
                        ) {
                            is ChapterRepeatTransition.PlayChapter -> {
                                _chapterRepeatState.value = transition.updatedState
                                advanceToNextChapterAndContinueAudio(transition.chapterIndex)
                            }
                            is ChapterRepeatTransition.CompletedAllPasses -> {
                                _chapterRepeatState.value = transition.updatedState
                                viewModelScope.launch {
                                    _events.emit(
                                        AppEvent.ShowMessage(
                                            "Repetição concluída (${transition.completedPasses}x)!"
                                        )
                                    )
                                }
                            }
                            ChapterRepeatTransition.FallThroughDefault -> {
                                val nextIdx = chapter.chapterIndex + 1
                                if (nextIdx < activeChapters.value.size) {
                                    advanceToNextChapterAndContinueAudio(nextIdx)
                                }
                            }
                        }
                    }
                }
            }
        }

        val rawParaState = _paragraphRepeatState.value
            .takeIf { it.hasValidSelection && it.chapterId == chapter.id }
        val isExplicitJumpOutsideRepeatedSlice = rawParaState != null &&
            forceStart &&
            startCharOffset > 0 &&
            (
                (mode == AudioNarrationMode.ORIGINAL && !rawParaState.isTranslatedText) ||
                    (mode == AudioNarrationMode.TRANSLATION && rawParaState.isTranslatedText) ||
                    (mode == AudioNarrationMode.BOTH && !rawParaState.isTranslatedText)
                ) &&
            rawParaState.charRanges.none { startCharOffset in it }
        if (isExplicitJumpOutsideRepeatedSlice) {
            _paragraphRepeatState.value = ParagraphRepeatState()
        }
        val activeParaState = if (isExplicitJumpOutsideRepeatedSlice) null else rawParaState
        val activeParagraphRanges = activeParaState?.charRanges.orEmpty()
        val effectiveInitialOffset = if (activeParagraphRanges.isNotEmpty() && startCharOffset == 0) {
            activeParagraphRanges.first().first
        } else {
            startCharOffset
        }

        val allMediaRanges = parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
            .map { it.anchorCharStart..it.anchorCharEnd }
        val mediaRanges = if (includeMediaRange != null) {
            allMediaRanges.filterNot { it.first <= includeMediaRange.last && it.last >= includeMediaRange.first }
        } else {
            allMediaRanges
        }

        if (mode == AudioNarrationMode.ORIGINAL) {
            val useTranslatedOriginalMode = when {
                activeParaState != null && activeParaState.isTranslatedText && !chapter.translatedText.isNullOrBlank() -> true
                activeParaState != null && !activeParaState.isTranslatedText -> false
                else -> _showTranslatedChapter.value && !chapter.translatedText.isNullOrBlank()
            }
            val rawTextToRead = if (useTranslatedOriginalMode) {
                chapter.translatedText!!
            } else {
                chapter.contentText
            }
            val needsPdfOcrForSpeech = !useTranslatedOriginalMode &&
                book.format == "PDF" &&
                !book.localFilePath.isNullOrBlank() &&
                (
                    rawTextToRead.isBlank() ||
                        (rawTextToRead.startsWith("Página ") && rawTextToRead.contains("digitalizada")) ||
                        com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(rawTextToRead)
                    )

            if (needsPdfOcrForSpeech && !forceStart && ttsManager.state.value.isPlaying && ttsManager.state.value.activeChapterId == chapter.id) {
                ttsManager.togglePlayPause(
                    chapterId = chapter.id,
                    chapterText = rawTextToRead,
                    offlineAudioPath = null,
                    wordTimingsJson = null,
                    startCharOffset = effectiveInitialOffset,
                    mediaRanges = mediaRanges,
                    restrictedCharRanges = activeParagraphRanges,
                    forceStart = false,
                    onChapterCompleted = onChapterDone
                )
                return
            }

            if (needsPdfOcrForSpeech) {
                ttsManager.setPendingChapterTransition(true)
                viewModelScope.launch {
                    try {
                    val pageIdx = if (chapter.pdfPageIndex >= 0) chapter.pdfPageIndex else chapter.chapterIndex
                    val pdfFile = java.io.File(book.localFilePath ?: "")
                    // Fast path: try direct xref text-layer extraction before falling back to bitmap OCR
                    if (pdfFile.exists() && pdfFile.length() > 0L) {
                        val directExtracted = withContext(Dispatchers.IO) {
                            runCatching {
                                com.example.engine.PdfLayoutExtractor.extractSinglePageFromFile(pdfFile, pageIdx)
                                    ?.takeIf { it.cleanText.isNotBlank() }
                            }.getOrNull()
                        }
                        if (directExtracted != null) {
                            val directClean = com.example.engine.DocumentConversionEngine
                                .normalizeAndOrganizeBookText(directExtracted.cleanText, isPdfOrOcr = true)
                                .takeIf {
                                    it.isNotBlank() &&
                                        !com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(it)
                                }
                            if (directClean != null) {
                                val updated = chapter.copy(
                                    contentText = directClean,
                                    pdfWordBoxesJson = encodePdfWordBoxesJson(directExtracted.wordBoxes),
                                    pdfPageIndex = pageIdx
                                )
                                withContext(Dispatchers.IO) { dao.upsertChapter(updated) }
                                ttsManager.togglePlayPause(
                                    chapterId = updated.id,
                                    chapterText = directClean,
                                    offlineAudioPath = null,
                                    wordTimingsJson = null,
                                    startCharOffset = 0,
                                    mediaRanges = emptyList(),
                                    restrictedCharRanges = activeParagraphRanges,
                                    forceStart = true,
                                    onChapterCompleted = onChapterDone
                                )
                                return@launch
                            }
                        }
                    }
                    val ocrLang = preferences.value.ocrLanguage
                    beginBlockingImport()
                    _events.emit(AppEvent.ShowMessage("Extraindo texto da pág. ${pageIdx + 1} ($ocrLang) para leitura em voz..."))
                    var bmp: Bitmap? = null
                    val res = try {
                        bmp = withContext(Dispatchers.IO) {
                            runCatching {
                                if (!pdfFile.exists()) return@runCatching null
                                android.os.ParcelFileDescriptor.open(pdfFile, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                                    android.graphics.pdf.PdfRenderer(pfd).use { renderer ->
                                        if (pageIdx !in 0 until renderer.pageCount) return@runCatching null
                                        renderer.openPage(pageIdx).use { page ->
                                            val rt = Runtime.getRuntime()
                                            val freeHeap = (rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())).coerceAtLeast(0L)
                                            val maxDimLimit = if (freeHeap < 64L * 1024L * 1024L) 1200f else 1600f
                                            val rawW = (page.width * 1.8f).coerceAtLeast(1f)
                                            val rawH = (page.height * 1.8f).coerceAtLeast(1f)
                                            val capScale = minOf(1f, maxDimLimit / maxOf(rawW, rawH))
                                            val w = (rawW * capScale).toInt().coerceIn(240, maxDimLimit.toInt())
                                            val h = (rawH * capScale).toInt().coerceIn(240, maxDimLimit.toInt())
                                            try {
                                                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
                                                    bitmap.eraseColor(android.graphics.Color.WHITE)
                                                    page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                                }
                                            } catch (_: OutOfMemoryError) {
                                                System.gc()
                                                null
                                            }
                                        }
                                    }
                                }
                            }.getOrNull()
                        }
                        if (bmp == null) {
                            _events.emit(AppEvent.ShowMessage("Não foi possível renderizar esta página PDF para OCR."))
                            return@launch
                        }
                        com.example.engine.OcrPdfEngine.recognizePdfPage(bmp, ocrLang)
                    } finally {
                        bmp?.let { if (!it.isRecycled) runCatching { it.recycle() } }
                        endBlockingImport()
                    }
                    val structured = res.getOrNull()
                    val clean = structured?.cleanText
                        ?.replace(Regex("(?i)\\[/?glow(?:[=_:\\s][^\\]]*)?\\]"), "")
                        ?.trim()
                        .orEmpty()
                    if (clean.isBlank() || com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(clean)) {
                        _events.emit(AppEvent.ShowMessage("Nenhum texto legível encontrado nesta página para leitura em voz."))
                        return@launch
                    }
                    val updated = chapter.copy(
                        title = if (chapter.title.startsWith("Página ")) "Página ${pageIdx + 1} (OCR $ocrLang)" else chapter.title,
                        contentText = clean,
                        pdfWordBoxesJson = encodePdfWordBoxesJson(structured?.wordBoxes.orEmpty()),
                        pdfPageIndex = pageIdx
                    )
                    withContext(Dispatchers.IO) {
                        dao.upsertChapter(updated)
                    }
                    ttsManager.togglePlayPause(
                        chapterId = updated.id,
                        chapterText = clean,
                        offlineAudioPath = null,
                        wordTimingsJson = null,
                        startCharOffset = 0,
                        mediaRanges = emptyList(),
                        restrictedCharRanges = activeParagraphRanges,
                        forceStart = true,
                        onChapterCompleted = onChapterDone
                    )
                    } finally {
                        ttsManager.setPendingChapterTransition(false)
                    }
                }
                return
            }

            val effectiveStartOffset = if (
                effectiveInitialOffset == 0 &&
                !useTranslatedOriginalMode &&
                activeParagraphRanges.isEmpty() &&
                ttsManager.state.value.activeChapterId != chapter.id
            ) {
                com.example.ui.screens.computeLeadingDuplicateTitleEndOffset(chapter.title, rawTextToRead)
            } else {
                effectiveInitialOffset
            }
            val canUseOfflineForMedia = includeMediaRange == null || preferences.value.ttsReadFiguresAndTables
            val useOffline = !useTranslatedOriginalMode &&
                activeParagraphRanges.isEmpty() &&
                canUseOfflineForMedia &&
                ttsManager.isOfflineAudioMatchingCurrentVoice(
                    chapter.audioFilePath,
                    respectMismatchPreference = true
                )
            val resolvedTransLang = chapter.translatedLanguage?.takeIf { it.isNotBlank() }
                ?: preferences.value.translationTargetLang
            ttsManager.togglePlayPause(
                chapterId = chapter.id,
                chapterText = rawTextToRead,
                offlineAudioPath = if (useOffline) chapter.audioFilePath else null,
                wordTimingsJson = if (useOffline) chapter.wordTimingsJson else null,
                startCharOffset = effectiveStartOffset,
                mediaRanges = if (useTranslatedOriginalMode) emptyList() else mediaRanges,
                restrictedCharRanges = activeParagraphRanges,
                forceStart = forceStart,
                isTranslation = useTranslatedOriginalMode,
                translationTargetLang = resolvedTransLang,
                onChapterCompleted = onChapterDone
            )
            if (activeParagraphRanges.isEmpty()) {
                val preloadTargetIdx = ChapterRepeatEngine.peekNextPreloadChapterIndex(
                    state = _chapterRepeatState.value,
                    currentChapterIndex = chapter.chapterIndex,
                    allChapterIndices = activeChapters.value.map { it.chapterIndex }
                )
                val nextChapter = preloadTargetIdx?.let { idx ->
                    activeChapters.value.firstOrNull { it.chapterIndex == idx }
                }
                if (
                    ttsManager.state.value.isPlaying &&
                    nextChapter != null &&
                    preferences.value.ttsPreloadChapters &&
                    !useTranslatedOriginalMode &&
                    nextChapter.contentText.isNotBlank() &&
                    !ttsManager.isOfflineAudioMatchingCurrentVoice(nextChapter.audioFilePath)
                ) {
                    val nextMediaRanges = parseChapterMediaBlocksJson(nextChapter.mediaBlocksJson)
                        .map { it.anchorCharStart..it.anchorCharEnd }
                    ttsManager.queueNextChapterPreload(
                        chapterId = nextChapter.id,
                        chapterText = nextChapter.contentText,
                        mediaRanges = nextMediaRanges,
                        chapterTitle = nextChapter.title
                    )
                }
            }
            return
        }

        val isStoppingActiveTranslated = !forceStart &&
            ttsManager.state.value.isPlaying &&
            ttsManager.state.value.activeChapterId == chapter.id
        if (!isStoppingActiveTranslated) {
            ttsManager.setPendingChapterTransition(true)
        }
        viewModelScope.launch {
            try {
            var translated = chapter.translatedText
            if (translated.isNullOrBlank()) {
                val bookIdForState = chapter.bookId
                val chosenEngine = OnlineTranslatorFallback.normalizeEngineKey(preferences.value.preferredTranslatorEngine)
                updateChapterTranslationState(chapter.id, bookIdForState, AiTaskState.Loading)
                val aiSettings = preferences.value.aiSettings
                val hasAi = aiSettings.provider != AiProviderOption.NONE &&
                    (!aiSettings.provider.requiresApiKey || aiSettings.apiKeyFor().isNotBlank())
                if (chosenEngine == "AI" && hasAi) {
                    val accumulated = StringBuilder()
                    try {
                        geminiService.translateChapterStream(chapter.title, chapter.contentText, targetLang)
                            .collect { chunk ->
                                accumulated.append(chunk)
                                updateChapterTranslationState(
                                    chapter.id,
                                    bookIdForState,
                                    AiTaskState.Streaming(accumulated.toString())
                                )
                            }
                        val finalText = accumulated.toString().trim()
                        if (finalText.isNotBlank()) {
                            translated = finalText
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        updateChapterTranslationState(
                            chapter.id,
                            bookIdForState,
                            AiTaskState.Error(e.localizedMessage ?: "Falha ao traduzir com IA.")
                        )
                        _events.emit(AppEvent.ShowMessage("Não foi possível traduzir este capítulo com IA."))
                        return@launch
                    }
                } else if (chosenEngine == "AI") {
                    updateChapterTranslationState(
                        chapter.id,
                        bookIdForState,
                        AiTaskState.Error("Configure um provedor de IA ou escolha outro tradutor.")
                    )
                    _events.emit(AppEvent.ShowMessage("Configure um provedor de IA ou escolha outro tradutor."))
                    return@launch
                }
                if (translated.isNullOrBlank()) {
                    val webRes = OnlineTranslatorFallback.translateTextDetailed(
                        chapter.contentText,
                        targetLang,
                        chosenEngine
                    )
                    if (webRes.isSuccess) {
                        val detailed = webRes.getOrThrow()
                        translated = detailed.text
                        if (!detailed.isComplete) {
                            _events.emit(
                                AppEvent.ShowMessage(
                                    "Aviso: ${detailed.failedSegments} trecho(s) não foram traduzidos pelo ${OnlineTranslatorFallback.translatorDisplayName(chosenEngine)}."
                                )
                            )
                        }
                    } else {
                        updateChapterTranslationState(
                            chapter.id,
                            bookIdForState,
                            AiTaskState.Error(
                                webRes.exceptionOrNull()?.localizedMessage ?: "Erro ao traduzir para narração."
                            )
                        )
                        _events.emit(AppEvent.ShowMessage("Não foi possível traduzir este capítulo para áudio."))
                        return@launch
                    }
                }
                val resolvedTrans = translated
                if (!resolvedTrans.isNullOrBlank()) {
                    updateChapterTranslationState(chapter.id, bookIdForState, AiTaskState.Success(resolvedTrans))
                    withContext(Dispatchers.IO) {
                        dao.upsertChapter(
                            chapter.copy(
                                translatedText = resolvedTrans,
                                translatedLanguage = targetLang
                            )
                        )
                    }
                }
            }

            val safeTranslated = translated ?: return@launch
            if (mode == AudioNarrationMode.TRANSLATION) {
                val translationRestrictedRanges = when {
                    activeParaState == null -> emptyList()
                    activeParaState.isTranslatedText -> activeParagraphRanges
                    else -> ParagraphRepeatEngine.buildState(
                        bookId = book.id,
                        chapterId = chapter.id,
                        chapterIndex = chapter.chapterIndex,
                        chapterText = safeTranslated,
                        selectedIndices = activeParaState.selectedParagraphIndices,
                        maxPasses = activeParaState.maxPasses,
                        isTranslatedText = true
                    )?.charRanges.orEmpty()
                }
                val translationStartOffset = if (translationRestrictedRanges.isNotEmpty() && (startCharOffset == 0 || !activeParaState!!.isTranslatedText)) {
                    translationRestrictedRanges.first().first
                } else {
                    startCharOffset
                }
                ttsManager.togglePlayPause(
                    chapterId = chapter.id,
                    chapterText = safeTranslated,
                    offlineAudioPath = null,
                    wordTimingsJson = null,
                    startCharOffset = translationStartOffset,
                    mediaRanges = emptyList(),
                    restrictedCharRanges = translationRestrictedRanges,
                    forceStart = forceStart,
                    isTranslation = true,
                    translationTargetLang = targetLang,
                    onChapterCompleted = onChapterDone
                )
            } else {
                val bilingualRestrictedRanges = when {
                    activeParaState == null -> emptyList()
                    !activeParaState.isTranslatedText -> activeParagraphRanges
                    else -> ParagraphRepeatEngine.buildState(
                        bookId = book.id,
                        chapterId = chapter.id,
                        chapterIndex = chapter.chapterIndex,
                        chapterText = chapter.contentText,
                        selectedIndices = activeParaState.selectedParagraphIndices,
                        maxPasses = activeParaState.maxPasses,
                        isTranslatedText = false
                    )?.charRanges.orEmpty()
                }
                val bilingualStartOffset = if (bilingualRestrictedRanges.isNotEmpty() && (startCharOffset == 0 || activeParaState!!.isTranslatedText)) {
                    bilingualRestrictedRanges.first().first
                } else {
                    startCharOffset
                }
                ttsManager.togglePlayBilingual(
                    chapterId = chapter.id,
                    originalText = chapter.contentText,
                    translatedText = safeTranslated,
                    startCharOffset = bilingualStartOffset,
                    mediaRanges = mediaRanges,
                    restrictedCharRanges = bilingualRestrictedRanges,
                    forceStart = forceStart,
                    translationTargetLang = targetLang,
                    onChapterCompleted = onChapterDone
                )
            }
            } finally {
                if (!isStoppingActiveTranslated) {
                    ttsManager.setPendingChapterTransition(false)
                }
            }
        }
    }

    private fun advanceToNextChapterAndContinueAudio(nextIdx: Int) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        chapters.firstOrNull { it.chapterIndex == nextIdx } ?: return
        val progress = ((nextIdx + 1).toDouble() / chapters.size.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val now = System.currentTimeMillis()
        _showTranslatedChapter.value = (preferences.value.translationDisplayMode == TranslationDisplayMode.TRANSLATED)
        _smartInsightState.value = AiTaskState.Idle
        val nextCh = chapters.firstOrNull { it.chapterIndex == nextIdx }
        _translationState.value = nextCh?.let { chapterTranslationStatesById[it.id] } ?: AiTaskState.Idle
        // Start next chapter playback immediately so page/chapter transitions don't stall on disk or cloud sync.
        togglePlayCurrentChapter(startCharOffset = 0, chapterIndexOverride = nextIdx, forceStart = true)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.updateProgress(book.id, nextIdx, 0, progress, now)
            }
            if (canSyncProgress) {
                syncCloudAction("avanço de capítulo") {
                    cloudSync.updateReadingProgress(book.id, nextIdx, 0, progress)
                }
            }
        }
    }

    fun seekAudioToFraction(fraction: Float) {
        ttsManager.seekToFraction(fraction)
    }

    fun skipAudioSegment(delta: Int) {
        ttsManager.skipSegment(delta)
    }

    fun startSleepTimerMinutes(minutes: Int) {
        ttsManager.startSleepTimerMinutes(minutes)
        viewModelScope.launch {
            _events.emit(AppEvent.ShowMessage("Temporizador definido para $minutes min."))
        }
    }

    fun startSleepTimerChapters(chapters: Int) {
        ttsManager.startSleepTimerChapters(chapters)
        viewModelScope.launch {
            val label = if (chapters == 1) "1 capítulo" else "$chapters capítulos"
            _events.emit(AppEvent.ShowMessage("Temporizador definido para parar após $label."))
        }
    }

    fun cancelSleepTimer() {
        ttsManager.cancelSleepTimer()
        viewModelScope.launch {
            _events.emit(AppEvent.ShowMessage("Temporizador desativado."))
        }
    }

    fun listenNoteText(title: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        ttsManager.playNotesQueue(
            listOf(NoteAudioItem(id = "single_${System.nanoTime()}", title = title.ifBlank { "Nota" }, text = clean)),
            startIndex = 0
        )
    }

    fun listenHighlightNotes(startHighlightId: String? = null, chapterOnly: Boolean = false) {
        val source = if (chapterOnly) activeChapterHighlights.value else activeBookHighlights.value
        val items = source.mapNotNull { hl ->
            val spokenBody = hl.noteText.trim().ifBlank { hl.selectedText.trim() }
            if (spokenBody.isBlank()) null
            else NoteAudioItem(
                id = hl.id,
                title = "${hl.chapterTitle} • ${if (hl.noteText.isNotBlank()) "Nota" else "Destaque"}",
                text = spokenBody
            )
        }
        if (items.isEmpty()) {
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Nenhuma nota ou destaque neste trecho."))
            }
            return
        }
        val startIdx = if (startHighlightId != null) {
            items.indexOfFirst { it.id == startHighlightId }.coerceAtLeast(0)
        } else {
            0
        }
        ttsManager.playNotesQueue(items, startIdx)
    }

    fun toggleNotesAudioPlayPause() {
        if (ttsManager.notesAudioState.value.isPlaying) {
            ttsManager.pauseNotesAudio()
        } else {
            ttsManager.resumeNotesAudio()
        }
    }

    fun skipNoteAudio(delta: Int) {
        ttsManager.skipNoteDelta(delta)
    }

    fun stopNotesAudio() {
        ttsManager.stopNotesAudio()
    }

    fun stopAudioPlayback() {
        ttsManager.stopAllPlayback()
    }

    fun upsertPronunciationRule(
        original: String,
        replacement: String,
        matchCase: Boolean = false,
        editId: String? = null
    ) {
        val cleanOrig = original.trim()
        val cleanRepl = replacement.trim()
        if (cleanOrig.isEmpty() || cleanRepl.isEmpty()) return
        val rule = PronunciationRule(
            id = editId ?: "pr_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            original = cleanOrig,
            replacement = cleanRepl,
            matchCase = matchCase
        )
        viewModelScope.launch {
            prefsStore.upsertPronunciationRule(rule)
            _events.emit(AppEvent.ShowMessage("Pronúncia de '$cleanOrig' salva!"))
        }
    }

    fun removePronunciationRule(id: String) {
        viewModelScope.launch {
            prefsStore.removePronunciationRule(id)
            _events.emit(AppEvent.ShowMessage("Regra de pronúncia removida."))
        }
    }

    fun previewPronunciation(sampleText: String) {
        ttsManager.speakPreviewText(sampleText)
    }

    fun downloadCurrentChapterAudio(chapterIndexOverride: Int? = null) {
        val targetIdx = chapterIndexOverride ?: activeBook.value?.currentChapterIndex ?: return
        downloadChaptersAudio(listOf(targetIdx))
    }

    fun downloadEntireBookAudio() {
        val chapters = activeChapters.value
        if (chapters.isEmpty()) return
        downloadChaptersAudio(chapters.map { it.chapterIndex })
    }

    private fun prepareDownloadModeInputs(
        chapters: List<ChapterEntity>,
        chapterIndices: List<Int>,
        downloadMode: OfflineAudioDownloadMode
    ): Map<String, Pair<String, Boolean>>? {
        val targets = chapterIndices.distinct().sorted().mapNotNull { idx ->
            chapters.firstOrNull { it.chapterIndex == idx }
        }
        if (targets.isEmpty()) return null
        if (downloadMode == OfflineAudioDownloadMode.TRANSLATION || downloadMode == OfflineAudioDownloadMode.BILINGUAL) {
            val hasAnyTranslation = targets.any { !it.translatedText.isNullOrBlank() }
            if (!hasAnyTranslation) {
                viewModelScope.launch {
                    _events.emit(
                        AppEvent.ShowMessage(
                            "Traduza primeiro o capítulo antes de baixar o áudio em modo ${downloadMode.shortLabel}."
                        )
                    )
                }
                return null
            }
            return emptyMap()
        }
        if (downloadMode == OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET) {
            val audioState = ttsManager.state.value
            val repeatState = _paragraphRepeatState.value
            val highlights = activeBookHighlights.value
            val snippetMap = buildMap<String, Pair<String, Boolean>> {
                targets.forEach { ch ->
                    val chHighlights = highlights.filter { it.chapterIndex == ch.chapterIndex }
                    val snippet = resolveHighlightedDownloadSnippet(
                        chapter = ch,
                        paragraphRepeatState = repeatState,
                        chapterHighlights = chHighlights,
                        activeAudioSegmentRange = if (audioState.activeChapterId == ch.id) audioState.activeSegmentRange else null,
                        activeTranslatedSnippet = if (audioState.activeChapterId == ch.id) audioState.activeTranslatedSnippet else null
                    )
                    if (snippet != null && snippet.first.isNotBlank()) {
                        put(ch.id, snippet)
                    }
                }
            }
            if (snippetMap.isEmpty()) {
                viewModelScope.launch {
                    _events.emit(
                        AppEvent.ShowMessage(
                            "Selecione parágrafos para repetir, destaque um trecho ou inicie a narração para baixar em modo Destaque."
                        )
                    )
                }
                return null
            }
            return snippetMap
        }
        return emptyMap()
    }

    fun downloadChaptersAudio(
        chapterIndices: List<Int>,
        forceOverwrite: Boolean = false,
        downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL
    ) {
        val book = activeBook.value
        val chapters = activeChapters.value
        val snippetOverrides = prepareDownloadModeInputs(chapters, chapterIndices, downloadMode) ?: return
        val filteredIndices = if (downloadMode == OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET) {
            chapters.filter { it.id in snippetOverrides && it.chapterIndex in chapterIndices }.map { it.chapterIndex }
        } else {
            chapterIndices
        }
        batchAudioCoordinator.downloadChaptersAudio(
            bookId = book?.id.orEmpty(),
            bookTitle = book?.title.orEmpty(),
            chapters = chapters,
            chapterIndices = filteredIndices,
            forceOverwrite = forceOverwrite,
            downloadMode = downloadMode,
            snippetOverridesByChapterId = snippetOverrides,
            translationLangHint = preferences.value.translationTargetLang
        )
    }

    fun currentVoiceSignature(): VoiceSignature = ttsManager.currentVoiceSignature()

    fun setOfflineAudioRetentionDays(days: Int) {
        viewModelScope.launch {
            val safe = days.coerceIn(0, 365)
            prefsStore.setOfflineAudioRetentionDays(safe)
            if (safe > 0) {
                val (count, freed) = batchAudioCoordinator.purgeExpiredOfflineAudio(safe)
                refreshOfflineAudioMetadataForActiveBook()
                refreshTotalOfflineStorageBytes()
                if (count > 0) {
                    _events.emit(
                        AppEvent.ShowMessage(
                            "$count áudio(s) expirado(s) removido(s) (${OfflineAudioMetadataStore.formatBytesLabel(freed)} liberados)."
                        )
                    )
                }
            }
        }
    }

    fun setPreferLiveVoiceOnMismatch(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setPreferLiveVoiceOnMismatch(enabled)
            ttsManager.setPreferLiveVoiceOnMismatch(enabled)
        }
    }

    fun deleteChaptersOfflineAudio(chapterIndices: List<Int>) {
        val chapters = activeChapters.value
        val targets = chapterIndices.distinct().mapNotNull { idx -> chapters.firstOrNull { it.chapterIndex == idx } }
        if (targets.isEmpty()) return
        val targetIds = targets.map { it.id }.toSet()
        if (audioState.value.isOfflineAudioMode && audioState.value.activeChapterId in targetIds) {
            ttsManager.pausePlayback()
        }
        viewModelScope.launch {
            val (deleted, freed) = batchAudioCoordinator.deleteChaptersOfflineAudio(chapters, chapterIndices)
            if (deleted > 0) {
                chapterAudioOverlay.update { current ->
                    val next = current.toMutableMap()
                    targetIds.forEach { id -> next[id] = null to null }
                    next
                }
                _offlineAudioMetaByChapterId.update { it - targetIds }
                refreshTotalOfflineStorageBytes()
                val sizeLabel = OfflineAudioMetadataStore.formatBytesLabel(freed)
                _events.emit(AppEvent.ShowMessage("$deleted áudio(s) offline removido(s) ($sizeLabel liberados)."))
            }
        }
    }

    fun deleteBookOfflineAudio() {
        val book = activeBook.value ?: return
        val chapterIds = activeChapters.value.map { it.id }.toSet()
        if (audioState.value.isOfflineAudioMode && audioState.value.activeChapterId in chapterIds) {
            ttsManager.pausePlayback()
        }
        viewModelScope.launch {
            val (deleted, freed) = batchAudioCoordinator.deleteBookOfflineAudio(book.id)
            chapterAudioOverlay.update { current ->
                val next = current.toMutableMap()
                chapterIds.forEach { id -> next[id] = null to null }
                next
            }
            _offlineAudioMetaByChapterId.update { it - chapterIds }
            refreshTotalOfflineStorageBytes()
            val sizeLabel = OfflineAudioMetadataStore.formatBytesLabel(freed)
            _events.emit(
                AppEvent.ShowMessage(
                    if (deleted > 0) "Áudios offline do livro removidos ($deleted cap., $sizeLabel)."
                    else "Nenhum áudio offline salvo neste livro."
                )
            )
        }
    }

    fun deleteAllOfflineAudio() {
        if (audioState.value.isOfflineAudioMode) {
            ttsManager.pausePlayback()
        }
        viewModelScope.launch {
            val (deleted, freed) = batchAudioCoordinator.deleteAllOfflineAudio()
            val chapterIds = activeChapters.value.map { it.id }.toSet()
            chapterAudioOverlay.update { current ->
                val next = current.toMutableMap()
                chapterIds.forEach { id -> next[id] = null to null }
                next
            }
            _offlineAudioMetaByChapterId.value = emptyMap()
            _totalOfflineAudioBytes.value = 0L
            val sizeLabel = OfflineAudioMetadataStore.formatBytesLabel(freed)
            _events.emit(
                AppEvent.ShowMessage(
                    if (deleted > 0 || freed > 0L) "Todos os áudios offline foram limpos ($sizeLabel liberados)."
                    else "Nenhum áudio offline encontrado."
                )
            )
        }
    }

    fun refreshOfflineAudioMetadataForActiveBook() {
        val chapters = activeChapters.value
        viewModelScope.launch(Dispatchers.IO) {
            val map = HashMap<String, OfflineAudioMeta>()
            chapters.forEach { ch ->
                val path = ch.audioFilePath ?: return@forEach
                val meta = OfflineAudioMetadataStore.readMeta(ch.id, path)
                if (meta != null) {
                    map[ch.id] = meta
                }
            }
            _offlineAudioMetaByChapterId.value = map
            refreshTotalOfflineStorageBytes()
        }
    }

    private fun refreshTotalOfflineStorageBytesAsync() {
        viewModelScope.launch(Dispatchers.IO) { refreshTotalOfflineStorageBytes() }
    }

    private fun refreshTotalOfflineStorageBytes() {
        val dir = java.io.File(ttsManager.appContext.filesDir, "audiobooks")
        _totalOfflineAudioBytes.value = OfflineAudioMetadataStore.computeDirectoryBytes(dir)
    }

    private fun purgeExpiredOfflineAudioIfConfigured() {
        viewModelScope.launch(Dispatchers.IO) {
            val days = runCatching { prefsStore.preferences.first().offlineAudioRetentionDays }.getOrDefault(0)
            if (days > 0) {
                batchAudioCoordinator.purgeExpiredOfflineAudio(days)
            }
            refreshOfflineAudioMetadataForActiveBook()
        }
    }

    fun exportAudioChaptersToUri(
        chapterIndices: List<Int>,
        format: AudioExportFormat,
        destinationUri: Uri,
        downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL
    ) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        val snippetOverrides = prepareDownloadModeInputs(chapters, chapterIndices, downloadMode) ?: return
        val filteredIndices = if (downloadMode == OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET) {
            chapters.filter { it.id in snippetOverrides && it.chapterIndex in chapterIndices }.map { it.chapterIndex }
        } else {
            chapterIndices
        }
        batchAudioCoordinator.exportAudioChaptersToUri(
            book = book,
            chapters = chapters,
            chapterIndices = filteredIndices,
            format = format,
            destinationUri = destinationUri,
            downloadMode = downloadMode,
            snippetOverridesByChapterId = snippetOverrides,
            translationLangHint = preferences.value.translationTargetLang
        )
    }

    fun exportAudioChaptersToTreeUri(
        chapterIndices: List<Int>,
        format: AudioExportFormat,
        treeUri: Uri,
        downloadMode: OfflineAudioDownloadMode = OfflineAudioDownloadMode.ORIGINAL
    ) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        val snippetOverrides = prepareDownloadModeInputs(chapters, chapterIndices, downloadMode) ?: return
        val filteredIndices = if (downloadMode == OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET) {
            chapters.filter { it.id in snippetOverrides && it.chapterIndex in chapterIndices }.map { it.chapterIndex }
        } else {
            chapterIndices
        }
        batchAudioCoordinator.exportAudioChaptersToTreeUri(
            book = book,
            chapters = chapters,
            chapterIndices = filteredIndices,
            format = format,
            treeUri = treeUri,
            downloadMode = downloadMode,
            snippetOverridesByChapterId = snippetOverrides,
            translationLangHint = preferences.value.translationTargetLang
        )
    }

    fun cancelBatchAudioDownload() {
        batchAudioCoordinator.cancelAll()
    }

    fun cancelAndDiscardBatchAudioDownload() {
        batchAudioCoordinator.cancelAndDiscardAll()
    }

    fun resumePausedBatchAudioDownload() {
        batchAudioCoordinator.resumePausedChapters()
    }

    fun discardPausedBatchAudioDownload() {
        batchAudioCoordinator.discardPausedChapters()
    }

    fun dismissBatchDownloadCancelledMessage() {
        batchAudioCoordinator.dismissCancelledMessage()
    }

    fun switchTtsEngine(packageName: String) {
        viewModelScope.launch {
            ttsManager.switchTtsSource(
                microsoftOnline = false,
                neuralOffline = false,
                systemEnginePackage = packageName,
                preferredAndroidVoice = null,
                forceReinitSystemEngine = true,
                resetDialogueVoice = true,
                dialogueVoiceEnabledOverride = preferences.value.ttsDialogueVoiceEnabled
            )
            prefsStore.switchToSystemEngine(packageName)
            saveActiveBookVoiceProfileSnapshot {
                it.copy(
                    ttsEnginePackage = packageName,
                    ttsVoiceName = null,
                    androidDialogueVoiceName = null,
                    ttsUseMicrosoftOnline = false,
                    ttsNeuralOfflineEnabled = false
                )
            }
        }
    }

    fun selectTtsVoice(voiceName: String) {
        viewModelScope.launch {
            prefsStore.setTtsVoice(voiceName)
            ttsManager.selectVoice(voiceName)
            saveActiveBookVoiceProfileSnapshot { it.copy(ttsVoiceName = voiceName) }
        }
    }

    fun setTtsRate(rate: Float) {
        viewModelScope.launch {
            prefsStore.setTtsRate(rate)
            ttsManager.setSpeechRate(rate)
        }
    }

    fun setTtsPitch(pitch: Float) {
        viewModelScope.launch {
            prefsStore.setTtsPitch(pitch)
            ttsManager.setPitch(pitch)
        }
    }

    fun setThemeMode(mode: ReaderThemeMode) {
        viewModelScope.launch { prefsStore.setThemeMode(mode) }
    }

    fun setAccentColor(option: AccentColorOption) {
        viewModelScope.launch { prefsStore.setAccentColor(option) }
    }

    fun setReadingMode(mode: ReaderReadingMode) {
        viewModelScope.launch { prefsStore.setReadingMode(mode) }
    }

    fun setReaderLayoutStyle(style: ReaderLayoutStyle) {
        viewModelScope.launch {
            prefsStore.setReaderLayoutStyle(style)
            prefsStore.setAppNavBarCollapsed(false)
        }
    }

    fun setAppTabPosition(position: AppTabPosition) {
        viewModelScope.launch {
            prefsStore.setAppTabPosition(position)
            prefsStore.setAppNavBarCollapsed(false)
        }
    }

    fun setAppIconPack(pack: AppIconPack) {
        viewModelScope.launch { prefsStore.setAppIconPack(pack) }
    }

    fun setAppBrandIconStyle(style: com.example.ui.theme.AppBrandIconStyle) {
        viewModelScope.launch { prefsStore.setAppBrandIconStyle(style) }
    }

    fun setPlayerVisualStyle(style: PlayerVisualStyle) {
        viewModelScope.launch { prefsStore.setPlayerVisualStyle(style) }
    }

    fun setLibraryLayoutMode(mode: LibraryLayoutMode) {
        viewModelScope.launch { prefsStore.setLibraryLayoutMode(mode) }
    }

    fun setLibraryGridColumns(columns: Int) {
        viewModelScope.launch { prefsStore.setLibraryGridColumns(columns) }
    }

    fun setHomeTitle(title: String) {
        viewModelScope.launch { prefsStore.setHomeTitle(title) }
    }

    fun setShowHeroOnHome(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowHeroOnHome(show) }
    }

    fun setShowHomeStatsBar(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowHomeStatsBar(show) }
    }

    fun setShowHomeSearchBar(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowHomeSearchBar(show) }
    }

    fun setShowHomeFilterChips(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowHomeFilterChips(show) }
    }

    fun moveHomeSection(section: HomeSectionType, delta: Int) {
        val current = preferences.value.homeSectionOrder.toMutableList()
        val idx = current.indexOf(section)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, current.lastIndex)
        if (target == idx) return
        current.removeAt(idx)
        current.add(target, section)
        viewModelScope.launch { prefsStore.setHomeSectionOrder(current) }
    }

    fun resetHomeCustomization() {
        viewModelScope.launch {
            prefsStore.resetHomeCustomization()
            _events.emit(AppEvent.ShowMessage("Página inicial restaurada ao padrão."))
        }
    }

    fun setShowProgressOnCovers(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowProgressOnCovers(show) }
    }

    fun setAudiobookPlayerMode(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setAudiobookPlayerMode(enabled) }
    }

    fun setAudiobookPlayerShowText(show: Boolean) {
        viewModelScope.launch { prefsStore.setAudiobookPlayerShowText(show) }
    }

    fun setAudiobookPlayerLayout(layout: AudiobookPlayerLayout) {
        viewModelScope.launch { prefsStore.setAudiobookPlayerLayout(layout) }
    }

    fun setShowMiniPlayerOutsideReader(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowMiniPlayerOutsideReader(show) }
    }

    fun setTapWordQuickMenuEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setTapWordQuickMenuEnabled(enabled) }
    }

    fun setAutoHideTabsOnRead(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setAutoHideTabsOnRead(enabled) }
    }

    fun setAppNavBarCollapsed(collapsed: Boolean) {
        viewModelScope.launch { prefsStore.setAppNavBarCollapsed(collapsed) }
    }

    fun setRememberLastLocation(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setRememberLastLocation(enabled) }
    }

    fun saveLastAppLocation(tabName: String, bookId: String?) {
        prefsStore.saveLastAppLocationFast(tabName, bookId)
        viewModelScope.launch { prefsStore.saveLastAppLocation(tabName, bookId) }
    }

    fun saveLastBookCoverHex(hex: String?) {
        prefsStore.saveLastBookCoverHex(hex)
    }

    fun refreshNotificationsAfterPermissionGranted() {
        ttsManager.refreshNotifications()
    }

    fun setShowPageFrame(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowPageFrame(show) }
    }

    fun setDefaultHighlightStyle(style: HighlightMarkStyle) {
        viewModelScope.launch { prefsStore.setDefaultHighlightStyle(style) }
    }

    fun setHighlightOpacity(opacity: Float) {
        viewModelScope.launch { prefsStore.setHighlightOpacity(opacity) }
    }

    fun addCustomHighlightColor(name: String, hex: String) {
        val cleanHex = "#" + hex.trim().removePrefix("#").uppercase().take(6).padStart(6, '0')
        val cleanName = name.trim().ifBlank { "Cor Mista" }.take(28)
        val item = CustomHighlightColor(
            id = "mix_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = cleanName,
            hex = cleanHex
        )
        viewModelScope.launch {
            prefsStore.addCustomHighlightColor(item)
            _events.emit(AppEvent.ShowMessage("Cor '${item.name}' salva!"))
        }
    }

    fun removeCustomHighlightColor(id: String) {
        viewModelScope.launch {
            prefsStore.removeCustomHighlightColor(id)
            _events.emit(AppEvent.ShowMessage("Cor personalizada removida."))
        }
    }

    fun setTtsNotificationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setTtsNotificationEnabled(enabled)
            ttsManager.setNotificationConfig(enabled)
        }
    }

    fun setTtsReadFiguresAndTables(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setTtsReadFiguresAndTables(enabled)
            ttsManager.setReadFiguresAndTables(enabled)
        }
    }

    fun setAutoCheckFicsOnStartup(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setAutoCheckFicsOnStartup(enabled)
        }
    }

    fun setAutoOrganizeOnImport(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setAutoOrganizeOnImport(enabled)
        }
    }

    fun setUiFontOption(option: UiFontOption) {
        viewModelScope.launch { prefsStore.setUiFontOption(option) }
    }

    fun setUiFontScale(scale: Float) {
        viewModelScope.launch { prefsStore.setUiFontScale(scale) }
    }

    fun setUiIconScale(scale: Float) {
        viewModelScope.launch { prefsStore.setUiIconScale(scale) }
    }

    fun setTtsUseMicrosoftOnline(enabled: Boolean) {
        viewModelScope.launch {
            val prefs = if (!enabled) prefsStore.preferences.first() else null
            ttsManager.switchTtsSource(
                microsoftOnline = enabled,
                neuralOffline = false,
                systemEnginePackage = prefs?.ttsEnginePackage,
                preferredAndroidVoice = prefs?.ttsVoiceName
            )
            prefsStore.setTtsSourceMode(
                useOnline = enabled,
                neuralOfflineEnabled = false
            )
            saveActiveBookVoiceProfileSnapshot {
                it.copy(
                    ttsUseMicrosoftOnline = enabled,
                    ttsNeuralOfflineEnabled = false
                )
            }
        }
    }

    fun setTtsOnlineBackend(backend: String) {
        val clean = if (backend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
        viewModelScope.launch {
            ttsManager.switchTtsSource(
                microsoftOnline = true,
                neuralOffline = false,
                onlineBackend = clean
            )
            prefsStore.setTtsSourceMode(
                useOnline = true,
                onlineBackend = clean,
                neuralOfflineEnabled = false
            )
            saveActiveBookVoiceProfileSnapshot {
                it.copy(
                    ttsOnlineBackend = clean,
                    ttsUseMicrosoftOnline = true,
                    ttsNeuralOfflineEnabled = false
                )
            }
        }
    }

    fun setTtsNeuralOfflineEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val currentPrefs = prefsStore.preferences.first()
            val keepOnline = if (enabled) false else currentPrefs.ttsUseMicrosoftOnline
            ttsManager.switchTtsSource(
                microsoftOnline = keepOnline,
                neuralOffline = enabled,
                systemEnginePackage = if (!enabled && !keepOnline) currentPrefs.ttsEnginePackage else null,
                preferredAndroidVoice = if (!enabled && !keepOnline) currentPrefs.ttsVoiceName else null
            )
            prefsStore.setTtsSourceMode(
                useOnline = keepOnline,
                neuralOfflineEnabled = enabled
            )
            saveActiveBookVoiceProfileSnapshot {
                it.copy(
                    ttsNeuralOfflineEnabled = enabled,
                    ttsUseMicrosoftOnline = keepOnline
                )
            }
        }
    }

    fun setTtsVoiceQuality(quality: TtsVoiceQuality) {
        viewModelScope.launch {
            prefsStore.setTtsVoiceQuality(quality)
            ttsManager.setVoiceQuality(quality)
        }
    }

    fun setTtsExpressiveness(expressiveness: TtsExpressiveness) {
        viewModelScope.launch {
            prefsStore.setTtsExpressiveness(expressiveness)
            ttsManager.setExpressiveness(expressiveness)
        }
    }

    fun setTtsSentencePauseMs(pauseMs: Int) {
        viewModelScope.launch {
            prefsStore.setTtsSentencePauseMs(pauseMs)
            ttsManager.setSentencePauseMs(pauseMs)
        }
    }

    fun setTtsFocusLockAutoEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setTtsFocusLockAutoEnabled(enabled)
        }
    }

    fun setTtsFocusLockTimeoutSec(seconds: Int) {
        viewModelScope.launch {
            prefsStore.setTtsFocusLockTimeoutSec(seconds)
        }
    }

    fun setTtsFocusLockDimScreen(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setTtsFocusLockDimScreen(enabled)
        }
    }

    fun setKeepScreenOnWhileReading(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setKeepScreenOnWhileReading(enabled)
        }
    }

    fun setTtsPreloadChapters(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setTtsPreloadChapters(enabled)
            ttsManager.setPreloadChaptersEnabled(enabled)
            if (enabled) {
                val book = activeBook.value
                val chapters = activeChapters.value
                val playingChId = audioState.value.activeChapterId
                val currentCh = if (audioState.value.isPlaying && !playingChId.isNullOrBlank()) {
                    chapters.firstOrNull { it.id == playingChId }
                        ?: chapters.firstOrNull { it.chapterIndex == book?.currentChapterIndex }
                } else {
                    chapters.firstOrNull { it.chapterIndex == book?.currentChapterIndex }
                }
                if (audioState.value.isPlaying && currentCh != null) {
                    ttsManager.resumeActiveChapterPreload(currentCh.title)
                    val nextCh = chapters.firstOrNull { it.chapterIndex == currentCh.chapterIndex + 1 }
                    if (nextCh != null &&
                        !_showTranslatedChapter.value &&
                        nextCh.contentText.isNotBlank() &&
                        !ttsManager.isOfflineAudioMatchingCurrentVoice(nextCh.audioFilePath)
                    ) {
                        val nextMediaRanges = parseChapterMediaBlocksJson(nextCh.mediaBlocksJson)
                            .map { it.anchorCharStart..it.anchorCharEnd }
                        ttsManager.queueNextChapterPreload(
                            chapterId = nextCh.id,
                            chapterText = nextCh.contentText,
                            mediaRanges = nextMediaRanges,
                            chapterTitle = nextCh.title
                        )
                    }
                } else {
                    triggerPreloadForChapter(currentCh, ignorePrefCheck = true, fromUserToggle = true)
                }
            }
        }
    }

    fun setTtsPrefetchThreads(threads: Int) {
        viewModelScope.launch {
            val safe = threads.coerceIn(0, 4)
            prefsStore.setTtsPrefetchThreads(safe)
            ttsManager.setPrefetchThreads(safe)
        }
    }

    private fun triggerPreloadForChapter(
        chapter: ChapterEntity?,
        ignorePrefCheck: Boolean = false,
        fromUserToggle: Boolean = false
    ) {
        if (chapter == null || (!ignorePrefCheck && !preferences.value.ttsPreloadChapters)) return
        if (!_showTranslatedChapter.value && ttsManager.isOfflineAudioMatchingCurrentVoice(chapter.audioFilePath)) {
            return
        }
        val mediaRanges = parseChapterMediaBlocksJson(chapter.mediaBlocksJson)
            .map { it.anchorCharStart..it.anchorCharEnd }
        val text = if (_showTranslatedChapter.value && !chapter.translatedText.isNullOrBlank()) {
            chapter.translatedText
        } else {
            chapter.contentText
        }
        if (text.isNotBlank()) {
            val book = activeBook.value
            val startOffset = if (book != null && chapter.chapterIndex == book.currentChapterIndex) {
                book.currentCharOffset.coerceAtLeast(0)
            } else {
                0
            }
            ttsManager.preloadChapterSegments(
                chapterId = chapter.id,
                chapterText = text,
                mediaRanges = if (_showTranslatedChapter.value) emptyList() else mediaRanges,
                chapterTitle = chapter.title,
                fromUserToggle = fromUserToggle,
                startCharOffset = startOffset
            )
        }
    }

    fun setNeuralNarrationVoice(voiceId: String) {
        viewModelScope.launch {
            prefsStore.setTtsNeuralVoiceId(voiceId)
            val latest = prefsStore.preferences.first()
            ttsManager.setNeuralVoices(voiceId, latest.ttsNeuralDialogueVoiceId)
            saveActiveBookVoiceProfileSnapshot { it.copy(ttsNeuralVoiceId = voiceId) }
        }
    }

    fun setNeuralDialogueVoice(voiceId: String?) {
        viewModelScope.launch {
            prefsStore.setTtsNeuralDialogueVoiceId(voiceId)
            val latest = prefsStore.preferences.first()
            ttsManager.setNeuralVoices(latest.ttsNeuralVoiceId, voiceId)
            saveActiveBookVoiceProfileSnapshot { it.copy(ttsNeuralDialogueVoiceId = voiceId) }
        }
    }

    fun pauseNeuralDownload() {
        ttsManager.neuralEngine.cancelActiveDownload()
    }

    fun discardPartialNeuralDownload(downloadId: String) {
        viewModelScope.launch {
            ttsManager.neuralEngine.discardPartialDownload(downloadId)
            _events.emit(AppEvent.ShowMessage("Download parcial descartado."))
        }
    }

    fun downloadParadeePack(packKey: String) {
        val label = if (packKey.equals(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR, ignoreCase = true)) {
            "Paradee-8M PT-BR (Dora e Alex)"
        } else {
            "Paradee-8M Multilíngue v1.3"
        }
        com.example.engine.DownloadNotificationBridge.downloadScope.launch {
            val res = ttsManager.neuralEngine.downloadParadeePack(packKey)
            res.onSuccess {
                _events.emit(AppEvent.ShowMessage("$label instalado com sucesso!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao baixar $label."))
            }
        }
    }

    fun deleteParadeePack(packKey: String) {
        val label = if (packKey.equals(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR, ignoreCase = true)) {
            "Paradee-8M PT-BR"
        } else {
            "Paradee-8M Multilíngue v1.3"
        }
        viewModelScope.launch {
            ttsManager.neuralEngine.deleteParadeePack(packKey)
            _events.emit(AppEvent.ShowMessage("Pacote $label removido."))
        }
    }

    fun savePhononHfToken(token: String) {
        viewModelScope.launch {
            ttsManager.neuralEngine.savePhononHfToken(token)
            _events.emit(AppEvent.ShowMessage("Token do Hugging Face salvo para o Phonon."))
        }
    }

    fun importPhononModelFiles(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        com.example.engine.DownloadNotificationBridge.downloadScope.launch {
            _events.emit(AppEvent.ShowMessage("Importando arquivos do Phonon..."))
            val res = ttsManager.neuralEngine.importPhononModelFiles(uris)
            res.onSuccess { msg ->
                _events.emit(AppEvent.ShowMessage(msg))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao importar arquivos do Phonon."))
            }
        }
    }

    fun downloadPhononBaseModel() {
        com.example.engine.DownloadNotificationBridge.downloadScope.launch {
            val res = ttsManager.neuralEngine.downloadPhononBaseModel()
            res.onSuccess {
                _events.emit(AppEvent.ShowMessage("Modelo Phonon Português instalado com sucesso!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao baixar Phonon."))
            }
        }
    }

    fun deletePhononBaseModel() {
        viewModelScope.launch {
            ttsManager.neuralEngine.deletePhononBaseModel()
            _events.emit(AppEvent.ShowMessage("Modelo base Phonon removido."))
        }
    }

    fun downloadKittenBaseModel() {
        com.example.engine.DownloadNotificationBridge.downloadScope.launch {
            val res = ttsManager.neuralEngine.downloadKittenBaseModel()
            res.onSuccess {
                _events.emit(AppEvent.ShowMessage("Kitten TTS 2 Nano Português instalado com sucesso!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao baixar Kitten TTS 2 Nano."))
            }
        }
    }

    fun deleteKittenBaseModel() {
        viewModelScope.launch {
            ttsManager.neuralEngine.deleteKittenBaseModel()
            _events.emit(AppEvent.ShowMessage("Modelo base Kitten TTS 2 Nano removido."))
        }
    }

    fun downloadNeuralVoice(voiceId: String) {
        com.example.engine.DownloadNotificationBridge.downloadScope.launch {
            val res = ttsManager.neuralEngine.downloadVoicePack(voiceId)
            res.onSuccess {
                val preset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(voiceId)
                _events.emit(AppEvent.ShowMessage("Voz '${preset?.displayName ?: voiceId}' pronta offline!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Erro ao baixar voz offline."))
            }
        }
    }

    fun deleteNeuralVoice(voiceId: String) {
        viewModelScope.launch {
            ttsManager.neuralEngine.deleteVoicePack(voiceId)
            _events.emit(AppEvent.ShowMessage("Pacote de voz neural removido."))
        }
    }

    fun previewNeuralVoice(voiceId: String, displayName: String) {
        val langCode = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(voiceId)?.languageCode ?: "pt-BR"
        val sample = when (langCode.substringBefore('-').lowercase()) {
            "en" -> "Hello, I am $displayName. This is how offline neural synthesis will sound during your reading."
            "es" -> "Hola, soy $displayName. Así sonará la síntesis neuronal sin conexión durante tu lectura."
            "fr" -> "Bonjour, je suis $displayName. Voici comment la synthèse vocale hors ligne sonnera pendant votre lecture."
            "it" -> "Ciao, sono $displayName. Ecco come suonerà la sintesi vocale offline durante la lettura."
            "de" -> "Hallo, ich bin $displayName. So klingt die Offline-Sprachsynthese beim Lesen."
            "hi" -> "नमस्ते, मैं $displayName हूँ। ऑफ़लाइन न्यूरल आवाज़ आपकी पढ़ाई के दौरान ऐसी सुनाई देगी।"
            "ja" -> "こんにちは、${displayName}です。オフライン音声合成はこのように聞こえます。"
            "zh" -> "你好，我是${displayName}。离线神经语音合成将这样为您朗读。"
            else -> "Olá, eu sou $displayName. Assim soará a síntese neural offline durante sua leitura."
        }
        ttsManager.speakPreviewText(sample, overrideNeuralVoiceId = voiceId)
    }

    fun setMsNarrationVoice(shortName: String) {
        viewModelScope.launch {
            prefsStore.setMsNarrationVoice(shortName)
            val latest = prefsStore.preferences.first()
            ttsManager.setMicrosoftVoices(shortName, latest.msDialogueVoiceShortName)
            saveActiveBookVoiceProfileSnapshot { it.copy(msNarrationVoiceShortName = shortName) }
        }
    }

    fun setMsDialogueVoice(shortName: String) {
        viewModelScope.launch {
            prefsStore.setMsDialogueVoice(shortName)
            val latest = prefsStore.preferences.first()
            ttsManager.setMicrosoftVoices(latest.msNarrationVoiceShortName, shortName)
            saveActiveBookVoiceProfileSnapshot { it.copy(msDialogueVoiceShortName = shortName) }
        }
    }

    fun setTtsDialogueVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setTtsDialogueVoiceEnabled(enabled)
            val latest = prefsStore.preferences.first()
            ttsManager.setDialogueVoiceConfig(enabled, latest.androidDialogueVoiceName)
            saveActiveBookVoiceProfileSnapshot { it.copy(ttsDialogueVoiceEnabled = enabled) }
        }
    }

    fun setAndroidDialogueVoice(voiceName: String?) {
        viewModelScope.launch {
            prefsStore.setAndroidDialogueVoice(voiceName)
            val latest = prefsStore.preferences.first()
            ttsManager.setDialogueVoiceConfig(latest.ttsDialogueVoiceEnabled, voiceName)
            saveActiveBookVoiceProfileSnapshot {
                it.copy(androidDialogueVoiceName = voiceName?.takeIf { v -> v.isNotBlank() })
            }
        }
    }

    fun refreshMicrosoftVoices() {
        ttsManager.refreshMicrosoftVoices(silent = false)
    }

    fun previewTtsVoice(isDialogue: Boolean) {
        val prefs = preferences.value
        val sample = if (isDialogue) {
            "Olá! Esta é a voz escolhida para os diálogos dos personagens."
        } else {
            "Esta é a voz principal que fará a narração da história."
        }
        when {
            prefs.ttsNeuralOfflineEnabled -> {
                val neuralId = if (isDialogue) {
                    prefs.ttsNeuralDialogueVoiceId ?: prefs.ttsNeuralVoiceId
                } else {
                    prefs.ttsNeuralVoiceId
                }
                ttsManager.speakPreviewText(sample, overrideNeuralVoiceId = neuralId)
            }
            prefs.ttsUseMicrosoftOnline -> {
                val msVoice = if (isDialogue) prefs.msDialogueVoiceShortName else prefs.msNarrationVoiceShortName
                ttsManager.speakPreviewText(sample, overrideMsVoice = msVoice)
            }
            else -> {
                val androidVoice = if (isDialogue) prefs.androidDialogueVoiceName else prefs.ttsVoiceName
                ttsManager.speakPreviewText(sample, overrideAndroidVoice = androidVoice)
            }
        }
    }

    fun previewMsVoice(shortName: String, displayName: String) {
        val sample = "Olá, eu sou $displayName. Assim soará a minha voz na leitura do livro."
        ttsManager.speakPreviewText(sample, overrideMsVoice = shortName)
    }

    fun setFontOption(font: ReaderFontOption) {
        viewModelScope.launch { prefsStore.setFontOption(font) }
    }

    fun setFontSize(sizeSp: Float) {
        viewModelScope.launch { prefsStore.setFontSize(sizeSp) }
    }

    fun setLineHeight(lineHeightSp: Float) {
        viewModelScope.launch { prefsStore.setLineHeight(lineHeightSp) }
    }

    fun setLetterSpacing(letterSpacingSp: Float) {
        viewModelScope.launch { prefsStore.setLetterSpacing(letterSpacingSp) }
    }

    fun setParagraphSpacing(spacingDp: Float) {
        viewModelScope.launch { prefsStore.setParagraphSpacing(spacingDp) }
    }

    fun setHorizontalPadding(paddingDp: Float) {
        viewModelScope.launch { prefsStore.setHorizontalPadding(paddingDp) }
    }

    fun setTextAlign(align: ReaderTextAlign) {
        viewModelScope.launch { prefsStore.setTextAlign(align) }
    }

    fun setBoldText(bold: Boolean) {
        viewModelScope.launch { prefsStore.setBoldText(bold) }
    }

    fun setHyphenationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setHyphenationEnabled(enabled) }
    }

    fun setAutoScrollSpeed(speed: Float) {
        viewModelScope.launch { prefsStore.setAutoScrollSpeed(speed) }
    }

    fun setAudioNarrationMode(mode: AudioNarrationMode) {
        applySyncedTranslationModes(
            displayMode = mode.toDisplayMode(),
            narrationMode = mode,
            restartPlaybackIfMismatched = true
        )
    }

    fun setTranslationLanguage(lang: String) {
        viewModelScope.launch { prefsStore.setTranslationLanguage(lang) }
    }

    fun setPdfNaturalScrollVertical(vertical: Boolean) {
        viewModelScope.launch { prefsStore.setPdfNaturalScrollVertical(vertical) }
    }

    fun setOcrLanguage(language: String) {
        viewModelScope.launch { prefsStore.setOcrLanguage(language) }
    }

    fun setPreferredTranslatorEngine(engine: String) {
        viewModelScope.launch { prefsStore.setPreferredTranslatorEngine(engine) }
    }

    fun setPreferredWordTranslatorEngine(engine: String) {
        viewModelScope.launch { prefsStore.setPreferredWordTranslatorEngine(engine) }
    }

    fun setBilingualAutoVoice(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setBilingualAutoVoice(enabled) }
    }

    fun setTranslatedMsVoice(shortName: String) {
        viewModelScope.launch {
            prefsStore.setTranslatedMsVoice(shortName)
            if (shortName.isNotBlank()) {
                prefsStore.setBilingualAutoVoice(false)
            }
        }
    }

    fun setTranslatedAndroidVoice(voiceName: String) {
        viewModelScope.launch {
            prefsStore.setTranslatedAndroidVoice(voiceName)
            if (voiceName.isNotBlank()) {
                prefsStore.setBilingualAutoVoice(false)
            }
        }
    }

    fun setTranslatedNeuralVoice(voiceId: String) {
        viewModelScope.launch {
            prefsStore.setTranslatedNeuralVoice(voiceId)
            if (voiceId.isNotBlank()) {
                prefsStore.setBilingualAutoVoice(false)
            }
        }
    }

    fun setTranslatedDialogueVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setTranslatedDialogueVoiceEnabled(enabled) }
    }

    fun setTranslatedMsDialogueVoice(shortName: String) {
        viewModelScope.launch {
            prefsStore.setTranslatedMsDialogueVoice(shortName)
            if (shortName.isNotBlank()) {
                prefsStore.setTranslatedDialogueVoiceEnabled(true)
                prefsStore.setBilingualAutoVoice(false)
            }
        }
    }

    fun setTranslatedAndroidDialogueVoice(voiceName: String) {
        viewModelScope.launch {
            prefsStore.setTranslatedAndroidDialogueVoice(voiceName)
            if (voiceName.isNotBlank()) {
                prefsStore.setTranslatedDialogueVoiceEnabled(true)
                prefsStore.setBilingualAutoVoice(false)
            }
        }
    }

    fun setTranslatedNeuralDialogueVoice(voiceId: String) {
        viewModelScope.launch {
            prefsStore.setTranslatedNeuralDialogueVoice(voiceId)
            if (voiceId.isNotBlank()) {
                prefsStore.setTranslatedDialogueVoiceEnabled(true)
                prefsStore.setBilingualAutoVoice(false)
            }
        }
    }

    fun previewTranslationVoice(isDialogue: Boolean = false) {
        val prefs = preferences.value
        val sample = if (isDialogue) {
            when (com.example.engine.TranslationVoiceResolver.languageCodeFromLabel(prefs.translationTargetLang)) {
                "en" -> "\"Hello! This is the voice chosen for dialogue in translations.\""
                "es" -> "\"¡Hola! Esta es la voz elegida para los diálogos de la traducción.\""
                "fr" -> "« Bonjour ! Voici la voix choisie pour les dialogues des traductions. »"
                "de" -> "„Hallo! Das ist die ausgewählte Stimme für Dialoge in Übersetzungen.“"
                "it" -> "«Ciao! Questa è la voce scelta per i dialoghi delle traduzioni.»"
                else -> "— Olá! Esta é a voz escolhida para os diálogos da tradução."
            }
        } else {
            when (com.example.engine.TranslationVoiceResolver.languageCodeFromLabel(prefs.translationTargetLang)) {
                "en" -> "Hello! This is the voice selected for reading translations."
                "es" -> "Hola, esta es la voz elegida para leer las traducciones."
                "fr" -> "Bonjour, voici la voix choisie pour lire les traductions."
                "de" -> "Hallo, dies ist die ausgewählte Stimme für Übersetzungen."
                "it" -> "Ciao, questa è la voce scelta per leggere le traduzioni."
                else -> "Olá! Esta é a voz escolhida para ler as traduções."
            }
        }
        when {
            prefs.ttsNeuralOfflineEnabled -> {
                val narNeuralId = com.example.engine.TranslationVoiceResolver.resolveNeuralVoice(
                    autoVoice = prefs.bilingualAutoVoice,
                    manualVoiceId = prefs.translatedNeuralVoiceId,
                    fallbackNarrationVoiceId = prefs.ttsNeuralVoiceId,
                    targetLangLabel = prefs.translationTargetLang,
                    isVoiceReady = { it in neuralEngineState.value.downloadedVoiceIds }
                )
                val targetNeuralId = if (isDialogue) {
                    com.example.engine.TranslationVoiceResolver.resolveNeuralDialogueVoice(
                        autoVoice = prefs.bilingualAutoVoice,
                        dialogueEnabled = true,
                        manualDialogueVoiceId = prefs.translatedNeuralDialogueVoiceId,
                        fallbackDialogueVoiceId = prefs.ttsNeuralDialogueVoiceId,
                        effectiveNarrationVoiceId = narNeuralId,
                        targetLangLabel = prefs.translationTargetLang,
                        isVoiceReady = { it in neuralEngineState.value.downloadedVoiceIds }
                    )
                } else {
                    narNeuralId
                }
                ttsManager.speakPreviewText(sample, overrideNeuralVoiceId = targetNeuralId)
            }
            prefs.ttsUseMicrosoftOnline -> {
                val narMsVoice = com.example.engine.TranslationVoiceResolver.resolveMsVoice(
                    autoVoice = prefs.bilingualAutoVoice,
                    manualVoiceShortName = prefs.translatedMsVoiceShortName,
                    fallbackNarrationVoice = prefs.msNarrationVoiceShortName,
                    targetLangLabel = prefs.translationTargetLang,
                    availableVoices = ttsManager.state.value.availableMsVoices
                )
                val targetMsVoice = if (isDialogue) {
                    com.example.engine.TranslationVoiceResolver.resolveMsDialogueVoice(
                        autoVoice = prefs.bilingualAutoVoice,
                        dialogueEnabled = true,
                        manualDialogueShortName = prefs.translatedMsDialogueVoiceShortName,
                        fallbackDialogueVoice = prefs.msDialogueVoiceShortName,
                        effectiveNarrationVoice = narMsVoice,
                        targetLangLabel = prefs.translationTargetLang,
                        availableVoices = ttsManager.state.value.availableMsVoices
                    )
                } else {
                    narMsVoice
                }
                ttsManager.speakPreviewText(sample, overrideMsVoice = targetMsVoice)
            }
            else -> {
                val androidVoice = if (isDialogue) {
                    if (!prefs.bilingualAutoVoice && prefs.translatedAndroidDialogueVoiceName.isNotBlank()) {
                        prefs.translatedAndroidDialogueVoiceName
                    } else {
                        prefs.androidDialogueVoiceName ?: prefs.translatedAndroidVoiceName.ifBlank { prefs.ttsVoiceName }
                    }
                } else {
                    if (!prefs.bilingualAutoVoice && prefs.translatedAndroidVoiceName.isNotBlank()) {
                        prefs.translatedAndroidVoiceName
                    } else {
                        prefs.ttsVoiceName
                    }
                }
                ttsManager.speakPreviewText(sample, overrideAndroidVoice = androidVoice)
            }
        }
    }

    fun addSkippedTtsWord(rawWord: String) {
        val clean = rawWord.trim()
        if (clean.isEmpty()) return
        val alreadyExists = preferences.value.skippedTtsWords.any { it.equals(clean, ignoreCase = true) }
        val activeId = _activeBookId.value.orEmpty()
        viewModelScope.launch {
            prefsStore.addSkippedTtsWord(clean)
            if (!alreadyExists) {
                _readerTextUndoStack.update { current ->
                    (current + ReaderTextUndoEntry.SkippedTtsWord(
                        bookId = activeId,
                        summary = "Pular \"$clean\"",
                        word = clean
                    )).takeLast(25)
                }
            }
            _events.emit(
                AppEvent.ShowMessage(
                    text = "\"$clean\" será pulada na narração.",
                    actionLabel = if (!alreadyExists) "Desfazer" else null,
                    action = if (!alreadyExists) AppSnackbarAction.UNDO_READER_TEXT_EDIT else null
                )
            )
        }
    }

    fun removeSkippedTtsWord(rawWord: String) {
        viewModelScope.launch { prefsStore.removeSkippedTtsWord(rawWord) }
    }

    fun clearSkippedTtsWords() {
        viewModelScope.launch { prefsStore.clearSkippedTtsWords() }
    }

    fun setPreferredDictionarySource(source: String) {
        viewModelScope.launch { prefsStore.setPreferredDictionarySource(source) }
    }

    fun setCloudSyncBooksEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setCloudSyncBooksEnabled(enabled)
        }
    }

    fun setCloudSyncProgressEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setCloudSyncProgressEnabled(enabled)
        }
    }

    fun setCloudSyncHighlightsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setCloudSyncHighlightsEnabled(enabled)
        }
    }

    fun setCloudSyncHistoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setCloudSyncHistoryEnabled(enabled)
        }
    }

    fun setCloudSyncSettingsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setCloudSyncSettingsEnabled(enabled)
        }
    }

    // --- Reading History, Calendar, Goals, Rest Days & Reminders ---

    fun setReaderForegroundActive(active: Boolean) {
        _readerForegroundActive.value = active
    }

    private fun startReadingHabitTracker() {
        if (habitTrackerJob?.isActive == true) return
        habitTrackerJob = viewModelScope.launch {
            val tickSeconds = 15
            while (true) {
                delay(tickSeconds * 1000L)
                val audioSt = ttsManager.state.value
                val book = activeBook.value
                val isAudio = audioSt.isPlaying && book != null
                val isReading = !isAudio && _readerForegroundActive.value && book != null
                if (!isAudio && !isReading) continue

                val activeBookEntity = book ?: continue
                val mode = if (isAudio) ReadingHabitEngine.MODE_AUDIO else ReadingHabitEngine.MODE_READ
                val chapters = activeChapters.value
                val activeCh = if (isAudio && !audioSt.activeChapterId.isNullOrBlank()) {
                    chapters.firstOrNull { it.id == audioSt.activeChapterId }
                } else {
                    chapters.firstOrNull { it.chapterIndex == activeBookEntity.currentChapterIndex }
                }
                val chIdx = activeCh?.chapterIndex ?: activeBookEntity.currentChapterIndex
                val chTitle = activeCh?.title ?: "Capítulo ${chIdx + 1}"
                val speechRate = if (isAudio) preferences.value.ttsSpeechRate else 1.0f

                recordReadingTick(
                    book = activeBookEntity,
                    chapterIndex = chIdx,
                    chapterTitle = chTitle,
                    mode = mode,
                    deltaSeconds = tickSeconds,
                    speechRate = speechRate,
                    chaptersCompletedDelta = 0
                )
            }
        }
    }

    private suspend fun recordReadingTick(
        book: BookEntity,
        chapterIndex: Int,
        chapterTitle: String,
        mode: String,
        deltaSeconds: Int,
        speechRate: Float,
        chaptersCompletedDelta: Int
    ) {
        val now = System.currentTimeMillis()
        val dayKey = ReadingHabitEngine.formatDayKey(now)
        val savedSession = withContext(Dispatchers.IO) {
            val recent = dao.getRecentReadingSession()
            val shouldMerge = ReadingHabitEngine.shouldMergeSession(
                lastSession = recent?.toHabitRecord(),
                bookId = book.id,
                chapterIndex = chapterIndex,
                mode = mode,
                dayKey = dayKey,
                nowMillis = now
            )
            val entity = if (shouldMerge && recent != null) {
                recent.copy(
                    endedAtMillis = now,
                    durationSeconds = (recent.durationSeconds + deltaSeconds).coerceIn(0, 86400),
                    speechRate = if (mode == ReadingHabitEngine.MODE_AUDIO) speechRate else 1.0f,
                    chaptersCompletedDelta = (recent.chaptersCompletedDelta + chaptersCompletedDelta).coerceIn(0, 500)
                )
            } else {
                ReadingSessionEntity(
                    id = "ses_${now}_${book.id.take(8)}_${mode.take(1)}",
                    bookId = book.id,
                    bookTitle = book.title,
                    chapterIndex = chapterIndex,
                    chapterTitle = chapterTitle,
                    mode = mode,
                    dayKey = dayKey,
                    startedAtMillis = (now - deltaSeconds * 1000L).coerceAtLeast(0L),
                    endedAtMillis = now,
                    durationSeconds = deltaSeconds.coerceIn(0, 86400),
                    speechRate = if (mode == ReadingHabitEngine.MODE_AUDIO) speechRate else 1.0f,
                    chaptersCompletedDelta = chaptersCompletedDelta.coerceIn(0, 500)
                )
            }
            dao.upsertReadingSession(entity)
            entity
        }
        habitCloudPushCounter++
        if (canSyncHistory && (chaptersCompletedDelta > 0 || habitCloudPushCounter % 4 == 0)) {
            syncCloudAction("histórico") { cloudSync.saveReadingSession(savedSession) }
        }
    }

    private suspend fun ensureBookStartedMeta(bookId: String) {
        val todayKey = ReadingHabitEngine.formatDayKey(System.currentTimeMillis())
        val updated = withContext(Dispatchers.IO) {
            val existing = dao.getBookReadingMeta(bookId)
            if (existing == null) {
                val created = BookReadingMetaEntity(
                    bookId = bookId,
                    status = BookReadingStatus.READING.code,
                    startedDateKey = todayKey,
                    updatedAtMillis = System.currentTimeMillis()
                )
                dao.upsertBookReadingMeta(created)
                created
            } else if (existing.startedDateKey.isNullOrBlank()) {
                val patched = existing.copy(
                    startedDateKey = todayKey,
                    status = if (existing.status == BookReadingStatus.WANT_TO_READ.code) BookReadingStatus.READING.code else existing.status,
                    updatedAtMillis = System.currentTimeMillis()
                )
                dao.upsertBookReadingMeta(patched)
                patched
            } else {
                null
            }
        }
        if (updated != null && canSyncHistory) {
            syncCloudAction("status do livro") { cloudSync.saveBookReadingMeta(updated) }
        }
    }

    private suspend fun recordChapterTransitionIfNeeded(
        book: BookEntity,
        newChapterIndex: Int,
        newChapterTitle: String,
        progress: Double
    ) {
        val key = "${book.id}_$newChapterIndex"
        if (lastTrackedChapterKey != null && lastTrackedChapterKey != key && lastTrackedChapterKey!!.startsWith("${book.id}_")) {
            val isAudio = ttsManager.state.value.isPlaying
            recordReadingTick(
                book = book,
                chapterIndex = newChapterIndex,
                chapterTitle = newChapterTitle,
                mode = if (isAudio) ReadingHabitEngine.MODE_AUDIO else ReadingHabitEngine.MODE_READ,
                deltaSeconds = 0,
                speechRate = if (isAudio) preferences.value.ttsSpeechRate else 1.0f,
                chaptersCompletedDelta = 1
            )
        }
        lastTrackedChapterKey = key
        if (progress >= 0.99) {
            val todayKey = ReadingHabitEngine.formatDayKey(System.currentTimeMillis())
            val meta = withContext(Dispatchers.IO) {
                val existing = dao.getBookReadingMeta(book.id)
                if (existing?.status != BookReadingStatus.COMPLETED.code) {
                    val done = (existing ?: BookReadingMetaEntity(bookId = book.id, startedDateKey = todayKey)).copy(
                        status = BookReadingStatus.COMPLETED.code,
                        finishedDateKey = existing?.finishedDateKey ?: todayKey,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    dao.upsertBookReadingMeta(done)
                    done
                } else null
            }
            if (meta != null && canSyncHistory) {
                syncCloudAction("livro concluído") { cloudSync.saveBookReadingMeta(meta) }
            }
        }
    }

    fun syncCloudNow() {
        if (!isCloudSyncEnabled) {
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Conecte sua conta Google para sincronizar."))
            }
            return
        }
        if (_isCloudSyncing.value) return
        if (!canSyncBooks && !canSyncProgress && !canSyncHighlights && !canSyncHistory && !canSyncSettings) {
            viewModelScope.launch {
                _events.emit(AppEvent.ShowMessage("Ative pelo menos um item de sincronização nas Definições."))
            }
            return
        }

        _isCloudSyncing.value = true
        _cloudSyncError.value = null
        viewModelScope.launch {
            var hadFailure = false
            var syncedCount = 0
            try {
                val uid = currentUserId.orEmpty()
                val pingRes = cloudSync.pingCloudConnection(uid)
                if (pingRes.isFailure) {
                    val err = pingRes.exceptionOrNull()
                    _cloudSyncError.value = friendlyFirestoreSyncMessage(err)
                    _events.emit(AppEvent.ShowMessage("Não foi possível ligar aos servidores da nuvem agora."))
                    return@launch
                }
                if (cloudSync.isUsingRestFallback) {
                    pullCloudStateViaRest(uid)
                }
                if (canSyncBooks) {
                    val localBooks = withContext(Dispatchers.IO) { dao.observeBooks().first() }
                    for (b in localBooks) {
                        if (!canSyncBooks) break
                        if (syncCloudAction("livro") { cloudSync.syncNewBook(b) }) syncedCount++ else hadFailure = true
                    }
                }
                if (canSyncProgress) {
                    val localBookmarks = withContext(Dispatchers.IO) { dao.observeAllBookmarks().first() }
                    for (bm in localBookmarks) {
                        if (!canSyncProgress) break
                        if (syncCloudAction("marcador") { cloudSync.saveBookmark(bm) }) syncedCount++ else hadFailure = true
                    }
                }
                if (canSyncHighlights) {
                    val localHighlights = withContext(Dispatchers.IO) { dao.observeAllHighlights().first() }
                    for (hl in localHighlights) {
                        if (!canSyncHighlights) break
                        if (syncCloudAction("destaque") { cloudSync.saveHighlight(hl) }) syncedCount++ else hadFailure = true
                    }
                }
                if (canSyncHistory) {
                    val sessions = withContext(Dispatchers.IO) { dao.observeAllReadingSessions().first().take(120) }
                    for (s in sessions) {
                        if (!canSyncHistory) break
                        if (syncCloudAction("sessão") { cloudSync.saveReadingSession(s) }) syncedCount++ else hadFailure = true
                    }
                    val metas = withContext(Dispatchers.IO) { dao.observeAllBookReadingMeta().first() }
                    for (m in metas) {
                        if (!canSyncHistory) break
                        if (syncCloudAction("status do livro") { cloudSync.saveBookReadingMeta(m) }) syncedCount++ else hadFailure = true
                    }
                    val rems = withContext(Dispatchers.IO) { dao.observeAllReadingReminders().first() }
                    for (r in rems) {
                        if (!canSyncHistory) break
                        if (syncCloudAction("lembrete") { cloudSync.saveReadingReminder(r) }) syncedCount++ else hadFailure = true
                    }
                }
                if (canSyncSettings && _pendingSettingsConflict.value == null) {
                    val localJson = prefsStore.exportSettingsJson(preferences.value)
                    val now = System.currentTimeMillis()
                    if (syncCloudAction("definições") {
                            cloudSync.saveAppSettings(
                                payloadJson = localJson,
                                schemaVersion = com.example.data.local.SettingsBackupCodec.SCHEMA_VERSION,
                                clientUpdatedAtMillis = now
                            )
                        }
                    ) {
                        lastSyncedSettingsJson = localJson
                        recordLastBackupInfo(
                            channel = "Nuvem",
                            sizeBytes = localJson.toByteArray(Charsets.UTF_8).size.toLong(),
                            timestampMillis = now
                        )
                        syncedCount++
                    } else {
                        hadFailure = true
                    }
                }

                if (!hadFailure) {
                    _cloudSyncError.value = null
                }
                val message = when {
                    hadFailure -> "Sincronização parcial — verifique a ligação."
                    syncedCount == 0 -> "Tudo já está sincronizado na nuvem."
                    else -> "Nuvem sincronizada com sucesso."
                }
                _events.emit(AppEvent.ShowMessage(message))
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                Log.w(TAG, "Manual cloud sync failed", err)
                _cloudSyncError.value = friendlyFirestoreSyncMessage(err)
                _events.emit(AppEvent.ShowMessage("Não foi possível sincronizar agora."))
            } finally {
                _isCloudSyncing.value = false
            }
        }
    }

    private suspend fun pullCloudStateViaRest(uid: String) {
        if (canSyncBooks || canSyncProgress) {
            cloudSync.fetchCloudBooksRest(uid).getOrNull()?.let { reconcileCloudBooks(it) }
        }
        if (canSyncProgress) {
            cloudSync.fetchCloudBookmarksRest(uid).getOrNull()?.forEach { cb ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        dao.upsertBookmark(
                            BookmarkEntity(
                                id = cb.id,
                                bookId = cb.bookId,
                                chapterIndex = cb.chapterIndex.toInt(),
                                charOffset = cb.charOffset.toInt(),
                                title = cb.title,
                                snippet = cb.snippet,
                                smart = cb.smart,
                                createdAtMillis = cb.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }
        if (canSyncHighlights) {
            cloudSync.fetchCloudHighlightsRest(uid).getOrNull()?.forEach { ch ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        dao.upsertHighlight(
                            HighlightEntity(
                                id = ch.id,
                                bookId = ch.bookId,
                                bookTitle = ch.bookTitle,
                                chapterIndex = ch.chapterIndex.toInt(),
                                chapterTitle = ch.chapterTitle,
                                startOffset = ch.startOffset.toInt(),
                                endOffset = ch.endOffset.toInt(),
                                selectedText = ch.selectedText,
                                noteText = ch.noteText,
                                colorKey = ch.colorKey,
                                createdAtMillis = ch.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }
        if (canSyncHistory) {
            cloudSync.fetchCloudReadingSessionsRest(uid).getOrNull()?.let { list ->
                withContext(Dispatchers.IO) {
                    list.forEach { cs ->
                        runCatching {
                            dao.upsertReadingSession(
                                ReadingSessionEntity(
                                    id = cs.id,
                                    bookId = cs.bookId,
                                    bookTitle = cs.bookTitle,
                                    chapterIndex = cs.chapterIndex.toInt(),
                                    chapterTitle = cs.chapterTitle,
                                    mode = if (cs.mode == "AUDIO") "AUDIO" else "READ",
                                    dayKey = cs.dayKey,
                                    startedAtMillis = cs.startedAtMillis,
                                    endedAtMillis = cs.endedAtMillis,
                                    durationSeconds = cs.durationSeconds.toInt(),
                                    speechRate = cs.speechRate.toFloat(),
                                    chaptersCompletedDelta = cs.chaptersCompletedDelta.toInt()
                                )
                            )
                        }
                    }
                }
            }
            cloudSync.fetchCloudReadingMetaRest(uid).getOrNull()?.let { list ->
                withContext(Dispatchers.IO) {
                    list.forEach { cm ->
                        runCatching {
                            dao.upsertBookReadingMeta(
                                BookReadingMetaEntity(
                                    bookId = cm.bookId.ifBlank { cm.id },
                                    status = cm.status,
                                    startedDateKey = cm.startedDateKey,
                                    finishedDateKey = cm.finishedDateKey,
                                    targetFinishDateKey = cm.targetFinishDateKey,
                                    avgMinutesPerChapter = cm.avgMinutesPerChapter.toInt().coerceIn(3, 180),
                                    updatedAtMillis = cm.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
            }
            cloudSync.fetchCloudReadingRemindersRest(uid).getOrNull()?.let { list ->
                withContext(Dispatchers.IO) {
                    val mapped = list.map { cr ->
                        ReadingReminderEntity(
                            id = cr.id,
                            title = cr.title,
                            bookId = cr.bookId,
                            bookTitle = cr.bookTitle,
                            hour = cr.hour.toInt().coerceIn(0, 23),
                            minute = cr.minute.toInt().coerceIn(0, 59),
                            daysMask = cr.daysMask.toInt() and 0b1111111,
                            oneTimeDateKey = cr.oneTimeDateKey,
                            autoStartAudio = cr.autoStartAudio,
                            enabled = cr.enabled,
                            createdAtMillis = cr.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            updatedAtMillis = cr.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }
                    mapped.forEach { dao.upsertReadingReminder(it) }
                    ReadingReminderScheduler.rescheduleAll(ttsManager.appContext, mapped)
                }
            }
        }
        if (canSyncSettings) {
            cloudSync.fetchCloudAppSettingsRest(uid).getOrNull()?.let { remote ->
                val remoteJson = remote.payloadJson.trim()
                if (remoteJson.length >= 2) {
                    val remoteUpdatedAt = remote.clientUpdatedAtMillis.takeIf { it > 0L }
                        ?: remote.updatedAt?.toDate()?.time
                        ?: System.currentTimeMillis()
                    handleIncomingRemoteSettings(
                        remoteJson = remoteJson,
                        remoteUpdatedAtMillis = remoteUpdatedAt
                    )
                    initialRemoteSettingsChecked = true
                }
            }
        }
    }

    private fun pushLocalHistoryToCloud() {
        if (!canSyncHistory) return
        viewModelScope.launch {
            runCatching {
                val sessions = withContext(Dispatchers.IO) { dao.observeAllReadingSessions().first().take(120) }
                for (s in sessions) {
                    if (!canSyncHistory) break
                    syncCloudAction("sessão") { cloudSync.saveReadingSession(s) }
                }
                val metas = withContext(Dispatchers.IO) { dao.observeAllBookReadingMeta().first() }
                for (m in metas) {
                    if (!canSyncHistory) break
                    syncCloudAction("status do livro") { cloudSync.saveBookReadingMeta(m) }
                }
                val rems = withContext(Dispatchers.IO) { dao.observeAllReadingReminders().first() }
                for (r in rems) {
                    if (!canSyncHistory) break
                    syncCloudAction("lembrete") { cloudSync.saveReadingReminder(r) }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Local history cloud sync warning", err)
            }
        }
    }

    private fun rescheduleSavedRemindersOnStartup() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val enabled = dao.getAllEnabledReadingReminders()
                ReadingReminderScheduler.rescheduleAll(ttsManager.appContext, enabled)
            }
        }
    }

    fun deleteReadingSession(sessionId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.deleteReadingSessionById(sessionId) }
            if (canSyncHistory) {
                syncCloudAction("remover sessão") { cloudSync.deleteReadingSession(sessionId) }
            }
        }
    }

    fun upsertReadingReminder(reminder: ReadingReminderEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.upsertReadingReminder(reminder)
                ReadingReminderScheduler.scheduleReminder(ttsManager.appContext, reminder)
            }
            if (canSyncHistory) {
                syncCloudAction("lembrete") { cloudSync.saveReadingReminder(reminder) }
            }
            _events.emit(
                AppEvent.ShowMessage(
                    if (reminder.enabled) {
                        "Lembrete agendado para ${ReadingHabitEngine.formatTimeHm(reminder.hour, reminder.minute)}."
                    } else {
                        "Lembrete salvo (desativado)."
                    }
                )
            )
        }
    }

    fun toggleReadingReminder(reminderId: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                dao.setReadingReminderEnabled(reminderId, enabled, System.currentTimeMillis())
                val entity = dao.getReadingReminderById(reminderId)
                if (entity != null) {
                    if (enabled) ReadingReminderScheduler.scheduleReminder(ttsManager.appContext, entity)
                    else ReadingReminderScheduler.cancelReminder(ttsManager.appContext, entity.id)
                }
                entity
            }
            if (updated != null && canSyncHistory) {
                syncCloudAction("lembrete") { cloudSync.saveReadingReminder(updated) }
            }
        }
    }

    fun deleteReadingReminder(reminderId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ReadingReminderScheduler.cancelReminder(ttsManager.appContext, reminderId)
                dao.deleteReadingReminderById(reminderId)
            }
            if (canSyncHistory) {
                syncCloudAction("remover lembrete") { cloudSync.deleteReadingReminder(reminderId) }
            }
        }
    }

    fun updateBookReadingMeta(
        bookId: String,
        status: BookReadingStatus,
        targetFinishDateKey: String?
    ) {
        viewModelScope.launch {
            val todayKey = ReadingHabitEngine.formatDayKey(System.currentTimeMillis())
            val cleanTarget = targetFinishDateKey?.trim()?.takeIf { ReadingHabitEngine.parseDayKey(it) != null }
            val updated = withContext(Dispatchers.IO) {
                val existing = dao.getBookReadingMeta(bookId)
                val entity = (existing ?: BookReadingMetaEntity(bookId = bookId)).copy(
                    status = status.code,
                    startedDateKey = existing?.startedDateKey ?: if (status == BookReadingStatus.READING || status == BookReadingStatus.COMPLETED) todayKey else null,
                    finishedDateKey = if (status == BookReadingStatus.COMPLETED) (existing?.finishedDateKey ?: todayKey) else null,
                    targetFinishDateKey = cleanTarget,
                    updatedAtMillis = System.currentTimeMillis()
                )
                dao.upsertBookReadingMeta(entity)
                entity
            }
            if (canSyncHistory) {
                syncCloudAction("plano de leitura") { cloudSync.saveBookReadingMeta(updated) }
            }
            _events.emit(AppEvent.ShowMessage("Status atualizado: ${status.labelPt}."))
        }
    }

    fun updateReadingGoalAndRest(
        minutes: Int,
        chapters: Int,
        unit: ReadingGoalUnit,
        restDaysMask: Int
    ) {
        viewModelScope.launch {
            prefsStore.setReadingGoal(minutes, chapters, unit.code)
            prefsStore.setReadingRestDaysMask(restDaysMask)
            _events.emit(AppEvent.ShowMessage("Meta diária e dias de descanso atualizados."))
        }
    }

    fun toggleRestDateKey(dayKey: String) {
        viewModelScope.launch {
            prefsStore.toggleReadingRestDateKey(dayKey)
        }
    }

    fun addManualReadingSession(session: ReadingSessionEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.upsertReadingSession(session)
            }
            if (canSyncHistory) {
                syncCloudAction("sessão manual") { cloudSync.saveReadingSession(session) }
            }
            _events.emit(
                AppEvent.ShowMessage(
                    "Sessão registrada: ${ReadingHabitEngine.formatDurationPt(session.durationSeconds)} em ${session.bookTitle}."
                )
            )
        }
    }

    fun updateAnnualReadingGoalBooks(targetBooks: Int) {
        viewModelScope.launch {
            val safeTarget = targetBooks.coerceIn(1, 365)
            prefsStore.setAnnualReadingGoalBooks(safeTarget)
            _events.emit(AppEvent.ShowMessage("Desafio anual atualizado para $safeTarget livro(s)."))
        }
    }

    private suspend fun buildLocalBackupPayload(): com.example.engine.LocalBackupPayload {
        val prefs = preferences.value
        val localBooks = dao.observeBooks().first()
        return com.example.engine.LocalBackupPayload(
            version = com.example.engine.LocalBackupPayload.CURRENT_VERSION,
            exportedAtMillis = System.currentTimeMillis(),
            books = localBooks.map { b ->
                com.example.engine.LocalBackupBookProgress(
                    id = b.id,
                    title = b.title,
                    author = b.author,
                    format = b.format,
                    coverColorHex = b.coverColorHex,
                    sourceUrl = b.sourceUrl,
                    collectionTag = b.collectionTag,
                    totalChapters = b.totalChapters,
                    currentChapterIndex = b.currentChapterIndex,
                    currentCharOffset = b.currentCharOffset,
                    progressPercent = b.progressPercent,
                    lastReadAtMillis = b.lastReadAtMillis
                )
            },
            sessions = dao.observeAllReadingSessions().first(),
            bookMeta = dao.observeAllBookReadingMeta().first(),
            reminders = dao.observeAllReadingReminders().first(),
            highlights = dao.observeAllHighlights().first(),
            bookmarks = dao.observeAllBookmarks().first(),
            goalSettings = com.example.engine.LocalBackupGoalSettings(
                dailyGoalMinutes = prefs.readingDailyGoalMinutes,
                dailyGoalChapters = prefs.readingDailyGoalChapters,
                goalUnit = prefs.readingGoalUnit,
                restDaysMask = prefs.readingRestDaysMask,
                restDateKeys = prefs.readingRestDateKeys,
                annualGoalBooks = prefs.annualReadingGoalBooks
            ),
            appSettingsJson = prefsStore.exportSettingsJson(prefs)
        )
    }

    private suspend fun applyLocalBackupPayload(payload: com.example.engine.LocalBackupPayload): Int {
        var updatedBooks = 0
        payload.books.forEach { remoteBook ->
            val existing = dao.getBookById(remoteBook.id)
            if (existing != null && remoteBook.lastReadAtMillis > existing.lastReadAtMillis) {
                dao.updateProgress(
                    bookId = existing.id,
                    chapterIndex = remoteBook.currentChapterIndex.coerceIn(0, (existing.totalChapters - 1).coerceAtLeast(0)),
                    charOffset = remoteBook.currentCharOffset.coerceAtLeast(0),
                    progress = remoteBook.progressPercent.coerceIn(0.0, 1.0),
                    timestamp = remoteBook.lastReadAtMillis
                )
                if (remoteBook.collectionTag.isNotBlank() && remoteBook.collectionTag != existing.collectionTag) {
                    dao.updateCollectionTag(existing.id, remoteBook.collectionTag)
                }
                updatedBooks++
            }
        }
        payload.sessions.forEach { dao.upsertReadingSession(it) }
        payload.bookMeta.forEach { dao.upsertBookReadingMeta(it) }
        payload.reminders.forEach { dao.upsertReadingReminder(it) }
        payload.highlights.forEach { dao.upsertHighlight(it) }
        payload.bookmarks.forEach { dao.upsertBookmark(it) }
        payload.goalSettings?.let { g ->
            prefsStore.restoreReadingHabitPreferences(
                dailyGoalMinutes = g.dailyGoalMinutes,
                dailyGoalChapters = g.dailyGoalChapters,
                goalUnit = g.goalUnit,
                restDaysMask = g.restDaysMask,
                restDateKeys = g.restDateKeys,
                annualGoalBooks = g.annualGoalBooks
            )
        }
        payload.appSettingsJson?.takeIf { it.isNotBlank() }?.let { raw ->
            lastSyncedSettingsJson = raw
            prefsStore.importSettingsJson(raw)
        }
        ReadingReminderScheduler.rescheduleAll(
            ttsManager.appContext,
            dao.getAllEnabledReadingReminders()
        )
        return updatedBooks
    }

    fun exportLocalBackupToUri(destinationUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = buildLocalBackupPayload()
                    val json = com.example.engine.LocalBackupEngine.encodeToJson(payload)
                    ttsManager.appContext.contentResolver.openOutputStream(destinationUri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                        writer.write(json)
                    } ?: error("Não foi possível gravar o arquivo selecionado.")
                    payload to json.toByteArray(Charsets.UTF_8).size.toLong()
                }
            }
            result.onSuccess { (p, sizeBytes) ->
                recordLastBackupInfo(channel = "Ficheiro JSON", sizeBytes = sizeBytes)
                val settingsSuffix = if (!p.appSettingsJson.isNullOrBlank()) " e definições" else ""
                _events.emit(
                    AppEvent.ShowMessage(
                        "Backup exportado (${com.example.data.local.SettingsBackupCodec.formatByteSize(sizeBytes)}): ${p.books.size} livros, ${p.highlights.size} destaques, ${p.sessions.size} sessões$settingsSuffix."
                    )
                )
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage("Falha ao exportar backup: ${err.message ?: "erro desconhecido"}"))
            }
        }
    }

    fun importLocalBackupFromUri(sourceUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rawJson = ttsManager.appContext.contentResolver.openInputStream(sourceUri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: error("Não foi possível ler o arquivo selecionado.")
                    val payload = com.example.engine.LocalBackupEngine.decodeFromJson(rawJson).getOrThrow()
                    val updatedBooks = applyLocalBackupPayload(payload)
                    Triple(payload, updatedBooks, rawJson.toByteArray(Charsets.UTF_8).size.toLong())
                }
            }
            result.onSuccess { (p, updatedBooks, sizeBytes) ->
                _pendingSettingsConflict.value = null
                recordLastBackupInfo(channel = "Ficheiro JSON", sizeBytes = sizeBytes)
                val settingsSuffix = if (!p.appSettingsJson.isNullOrBlank()) " e definições" else ""
                _events.emit(
                    AppEvent.ShowMessage(
                        "Backup restaurado (${com.example.data.local.SettingsBackupCodec.formatByteSize(sizeBytes)}): $updatedBooks livros atualizados, ${p.highlights.size} destaques, ${p.sessions.size} sessões$settingsSuffix."
                    )
                )
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage("Backup inválido: ${err.message ?: "erro ao restaurar"}"))
            }
        }
    }

    private fun resolveWebDavConfig(
        serverUrl: String,
        username: String,
        password: String,
        fileName: String
    ): Result<WebDavConfig> = runCatching {
        val trimmedUrl = serverUrl.trim().trimEnd('/')
        val trimmedUser = username.trim()
        require(trimmedUrl.isNotBlank()) { "Informe o URL do servidor WebDAV." }
        require(trimmedUser.isNotBlank()) { "Informe o utilizador WebDAV." }
        val resolvedPassword = password.ifBlank {
            webDavConfigStore.load()?.password.orEmpty()
        }
        require(resolvedPassword.isNotBlank()) { "Informe a palavra-passe WebDAV." }
        val safeFile = WebDavUrlValidator.sanitizeFileName(fileName)
        // Validate URL format & HTTPS policy up front.
        WebDavUrlValidator.buildTargetFileUrl(trimmedUrl, safeFile).getOrThrow()
        WebDavConfig(
            serverUrl = trimmedUrl,
            username = trimmedUser,
            password = resolvedPassword,
            remoteFileName = safeFile
        )
    }

    fun testWebDavConnection(
        serverUrl: String,
        username: String,
        password: String,
        fileName: String
    ) {
        if (_webDavState.value.isSyncing) return
        val config = resolveWebDavConfig(serverUrl, username, password, fileName).getOrElse { err ->
            _webDavState.value = _webDavState.value.copy(
                lastError = err.message ?: "Configuração WebDAV inválida.",
                lastSuccessMessage = null
            )
            return
        }
        _webDavState.value = _webDavState.value.copy(
            isSyncing = true,
            lastError = null,
            lastSuccessMessage = null
        )
        viewModelScope.launch {
            val res = webDavClient.testConnection(config)
            res.onSuccess {
                _webDavState.value = _webDavState.value.copy(
                    isSyncing = false,
                    serverUrl = config.serverUrl,
                    username = config.username,
                    remoteFileName = config.remoteFileName,
                    lastError = null,
                    lastSuccessMessage = "Ligação WebDAV validada com sucesso."
                )
            }.onFailure { err ->
                _webDavState.value = _webDavState.value.copy(
                    isSyncing = false,
                    lastError = err.message ?: "Falha ao testar ligação WebDAV.",
                    lastSuccessMessage = null
                )
            }
        }
    }

    fun saveAndSyncWebDav(
        serverUrl: String,
        username: String,
        password: String,
        fileName: String
    ) {
        if (_webDavState.value.isSyncing) return
        val config = resolveWebDavConfig(serverUrl, username, password, fileName).getOrElse { err ->
            _webDavState.value = _webDavState.value.copy(
                lastError = err.message ?: "Configuração WebDAV inválida.",
                lastSuccessMessage = null
            )
            return
        }
        runCatching { webDavConfigStore.save(config) }.onFailure { err ->
            _webDavState.value = _webDavState.value.copy(
                lastError = "Não foi possível guardar credenciais: ${err.message}",
                lastSuccessMessage = null
            )
            return
        }
        _webDavState.value = _webDavState.value.copy(
            configured = true,
            serverUrl = config.serverUrl,
            username = config.username,
            remoteFileName = config.remoteFileName,
            lastError = null,
            lastSuccessMessage = null
        )
        performWebDavSync(config)
    }

    fun clearWebDavConfig() {
        runCatching { webDavConfigStore.clear() }
        _webDavState.value = WebDavUiState(lastSuccessMessage = "Configuração WebDAV removida.")
    }

    private fun performWebDavSync(config: WebDavConfig) {
        _webDavState.value = _webDavState.value.copy(
            isSyncing = true,
            lastError = null,
            lastSuccessMessage = null
        )
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val localPayload = buildLocalBackupPayload()
                    val remotePayload = webDavClient.downloadBackup(config).getOrThrow()
                    val merged = if (remotePayload != null) {
                        com.example.engine.LocalBackupEngine.mergePayloads(localPayload, remotePayload)
                    } else {
                        localPayload
                    }
                    val updatedBooks = if (remotePayload != null) applyLocalBackupPayload(merged) else 0
                    val mergedJsonBytes = com.example.engine.LocalBackupEngine.encodeToJson(merged)
                        .toByteArray(Charsets.UTF_8).size.toLong()
                    webDavClient.uploadBackup(config, merged).getOrThrow()
                    val now = System.currentTimeMillis()
                    webDavConfigStore.saveLastSyncAt(now)
                    Pair(merged to updatedBooks, now to mergedJsonBytes)
                }
            }
            res.onSuccess { (payloadInfo, metaInfo) ->
                val (merged, updatedBooks) = payloadInfo
                val (now, sizeBytes) = metaInfo
                recordLastBackupInfo(channel = "WebDAV", sizeBytes = sizeBytes, timestampMillis = now)
                val sizeLabel = com.example.data.local.SettingsBackupCodec.formatByteSize(sizeBytes)
                val msg = "Sincronizado via WebDAV ($sizeLabel): ${merged.books.size} livros ($updatedBooks atualizados), ${merged.highlights.size} destaques, ${merged.sessions.size} sessões e definições."
                _webDavState.value = _webDavState.value.copy(
                    configured = true,
                    isSyncing = false,
                    lastSyncAtMillis = now,
                    lastError = null,
                    lastSuccessMessage = msg
                )
                _events.emit(AppEvent.ShowMessage("Sincronização WebDAV concluída ($sizeLabel)."))
            }.onFailure { err ->
                _webDavState.value = _webDavState.value.copy(
                    isSyncing = false,
                    lastError = err.message ?: "Falha na sincronização WebDAV.",
                    lastSuccessMessage = null
                )
            }
        }
    }

    private fun startHomeWidgetObserver() {
        viewModelScope.launch {
            combine(books, readingSessions, preferences) { bookList, sessionsList, prefs ->
                val latestBook = bookList.maxByOrNull { it.lastReadAtMillis }
                val todayKey = ReadingHabitEngine.formatDayKey(System.currentTimeMillis())
                val goalUnit = ReadingGoalUnit.fromCode(prefs.readingGoalUnit)
                val streak = ReadingHabitEngine.computeStreakStats(
                    sessions = sessionsList.map { it.toHabitRecord() },
                    dailyGoalMinutes = prefs.readingDailyGoalMinutes,
                    dailyGoalChapters = prefs.readingDailyGoalChapters,
                    goalUnit = goalUnit,
                    restDaysMask = prefs.readingRestDaysMask,
                    restDateKeys = prefs.readingRestDateKeys,
                    todayKey = todayKey
                )
                val pct = ((latestBook?.progressPercent ?: 0.0) * 100.0).toInt().coerceIn(0, 100)
                val eta = latestBook?.let { b ->
                    ReadingHabitEngine.formatRemainingEtaPt(
                        ReadingHabitEngine.estimateRemainingMinutesForBook(
                            totalChapters = b.totalChapters,
                            currentChapterIndex = b.currentChapterIndex,
                            progressPercent = b.progressPercent
                        )
                    )
                }
                val goalValue = if (goalUnit == ReadingGoalUnit.CHAPTERS) {
                    "${streak.todayChapters} / ${prefs.readingDailyGoalChapters} cap."
                } else {
                    "${streak.todaySeconds / 60} / ${prefs.readingDailyGoalMinutes} min"
                }
                val goalStatus = when {
                    streak.isTodayGoalMet -> "Meta do dia concluída!"
                    streak.isTodayRestDay -> "Dia de folga (sequência protegida)"
                    else -> "Toque para abrir sua agenda"
                }
                com.example.widget.WidgetSnapshot(
                    lastBookId = latestBook?.id.orEmpty(),
                    lastBookTitle = latestBook?.title ?: "GlowReader",
                    lastBookSubtitle = if (latestBook != null) {
                        "Cap. ${latestBook.currentChapterIndex + 1}/${latestBook.totalChapters} • ${eta.orEmpty()}"
                    } else {
                        "Abra um livro para continuar"
                    },
                    lastBookProgressPct = pct,
                    streakDays = streak.currentStreakDays,
                    goalValueText = goalValue,
                    goalStatusText = goalStatus,
                    goalProgressPct = (streak.goalProgressFraction * 100f).toInt().coerceIn(0, 100)
                )
            }
                .distinctUntilChanged()
                .collect { snap ->
                    runCatching {
                        com.example.widget.WidgetSnapshotStore.saveAndRefresh(ttsManager.appContext, snap)
                    }
                }
        }
    }

    fun handleReminderLaunch(bookId: String?, autoStartAudio: Boolean) {
        viewModelScope.launch {
            val targetId = bookId?.takeIf { it.isNotBlank() }
                ?: activeBook.value?.id
                ?: books.value.firstOrNull()?.id
                ?: return@launch
            openBook(targetId)
            if (autoStartAudio) {
                delay(700L)
                togglePlayCurrentChapter()
            }
        }
    }

    fun deleteGoogleAccount(
        onRequiresReauth: () -> Unit = {},
        onDeleted: () -> Unit
    ) {
        if (_isDeletingAccount.value) return
        _isDeletingAccount.value = true
        viewModelScope.launch {
            try {
                booksSyncJob?.cancel()
                highlightsSyncJob?.cancel()
                bookmarksSyncJob?.cancel()
                readingSessionsSyncJob?.cancel()
                readingMetaSyncJob?.cancel()
                readingRemindersSyncJob?.cancel()
                val res = withContext(Dispatchers.IO) {
                    cloudSync.deleteUserCloudDataAndAccount()
                }
                when (res) {
                    is DeleteAccountResult.Success -> {
                        _cloudSyncError.value = null
                        _events.emit(AppEvent.ShowMessage("Conta Google eliminada com sucesso."))
                        onDeleted()
                    }
                    is DeleteAccountResult.RequiresRecentLogin -> {
                        _events.emit(
                            AppEvent.ShowMessage(
                                "Por segurança, confirme a sua conta Google para concluir a eliminação."
                            )
                        )
                        onRequiresReauth()
                    }
                    is DeleteAccountResult.Failure -> {
                        _events.emit(AppEvent.ShowMessage(res.message))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isDeletingAccount.value = false
            }
        }
    }

    fun reauthenticateAndDeleteGoogleAccount(idToken: String, onDeleted: () -> Unit) {
        if (_isDeletingAccount.value) return
        _isDeletingAccount.value = true
        viewModelScope.launch {
            try {
                val reauthRes = withContext(Dispatchers.IO) {
                    cloudSync.reauthenticateWithGoogle(idToken)
                }
                if (reauthRes.isFailure) {
                    val err = reauthRes.exceptionOrNull()
                    _events.emit(
                        AppEvent.ShowMessage(
                            err?.localizedMessage ?: "Não foi possível confirmar a sua conta Google."
                        )
                    )
                    return@launch
                }
                val res = withContext(Dispatchers.IO) {
                    cloudSync.deleteUserCloudDataAndAccount()
                }
                when (res) {
                    is DeleteAccountResult.Success -> {
                        _cloudSyncError.value = null
                        _events.emit(AppEvent.ShowMessage("Conta Google eliminada com sucesso."))
                        onDeleted()
                    }
                    is DeleteAccountResult.RequiresRecentLogin -> {
                        _events.emit(
                            AppEvent.ShowMessage(
                                "Não foi possível confirmar a sessão recente. Saia e entre novamente antes de eliminar."
                            )
                        )
                    }
                    is DeleteAccountResult.Failure -> {
                        _events.emit(AppEvent.ShowMessage(res.message))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isDeletingAccount.value = false
            }
        }
    }

    fun setAiProvider(provider: AiProviderOption) {
        viewModelScope.launch {
            prefsStore.setAiProvider(provider)
        }
    }

    fun setAiApiKey(provider: AiProviderOption, key: String) {
        viewModelScope.launch {
            prefsStore.setAiApiKey(provider, key)
        }
    }

    fun addGeminiApiKey(label: String, key: String, selectAsActive: Boolean = true) {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return
        viewModelScope.launch {
            prefsStore.addGeminiApiKey(label, cleanKey, selectAsActive)
            _events.emit(AppEvent.ShowMessage("Chave Gemini adicionada (${if (cleanKey.length > 4) "...${cleanKey.takeLast(4)}" else "••••"})."))
        }
    }

    fun selectActiveGeminiApiKey(entryId: String) {
        viewModelScope.launch {
            prefsStore.selectActiveGeminiApiKey(entryId)
        }
    }

    fun removeGeminiApiKey(entryId: String) {
        viewModelScope.launch {
            prefsStore.removeGeminiApiKey(entryId)
            _events.emit(AppEvent.ShowMessage("Chave Gemini removida."))
        }
    }

    fun setAiModelOverride(provider: AiProviderOption, model: String) {
        viewModelScope.launch {
            prefsStore.setAiModelOverride(provider, model)
        }
    }

    fun setAiCustomBaseUrl(baseUrl: String) {
        viewModelScope.launch {
            prefsStore.setAiCustomBaseUrl(baseUrl)
        }
    }

    fun testAiConnection(settings: UserAiSettings = preferences.value.aiSettings) {
        viewModelScope.launch {
            _aiTestState.value = AiTaskState.Loading
            val res = geminiService.testConnection(settings)
            res.onSuccess { msg ->
                _aiTestState.value = AiTaskState.Success(msg)
            }.onFailure { err ->
                _aiTestState.value = AiTaskState.Error(
                    err.localizedMessage ?: "Falha ao testar conexão com a IA."
                )
            }
        }
    }

    fun exportCurrentBookToEpub(destinationUri: Uri) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        viewModelScope.launch {
            val res = exportEngine.exportEpubToUri(book, chapters, destinationUri)
            res.onSuccess {
                _events.emit(AppEvent.ShowMessage("EPUB exportado com sucesso!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao exportar EPUB."))
            }
        }
    }

    fun exportCurrentBookToPdf(destinationUri: Uri) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        val highlights = activeBookHighlights.value
        viewModelScope.launch {
            val res = exportEngine.exportPdfToUri(book, chapters, highlights, destinationUri)
            res.onSuccess {
                _events.emit(AppEvent.ShowMessage("PDF exportado com sucesso!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao exportar PDF."))
            }
        }
    }

    fun exportNotesAndBookmarks(
        highlights: List<HighlightEntity>,
        bookmarks: List<BookmarkEntity>,
        format: NotesExportFormat,
        destinationUri: Uri
    ) {
        val titlesMap = books.value.associate { it.id to it.title }
        viewModelScope.launch {
            val res = exportEngine.exportNotesBundleToUri(
                highlights = highlights,
                bookmarks = bookmarks,
                bookTitlesById = titlesMap,
                format = format,
                targetUri = destinationUri
            )
            res.onSuccess {
                _events.emit(AppEvent.ShowMessage("Notas exportadas em ${format.extension.uppercase()} com sucesso!"))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao exportar notas."))
            }
        }
    }

    fun exportCurrentBookCombinedText(
        format: com.example.engine.EpisodeExportFormat,
        destinationUri: Uri,
        bookId: String? = null
    ) {
        val targetBook = if (bookId != null) {
            books.value.firstOrNull { it.id == bookId } ?: activeBook.value
        } else {
            activeBook.value
        } ?: return

        viewModelScope.launch {
            val chapters = if (targetBook.id == activeBook.value?.id && activeChapters.value.isNotEmpty()) {
                activeChapters.value
            } else {
                withContext(Dispatchers.IO) { dao.getChaptersForBookSafe(targetBook.id) }
            }
            val res = exportEngine.exportBookTextToUri(targetBook, chapters, format, destinationUri)
            res.onSuccess {
                _events.emit(
                    AppEvent.ShowMessage("Todos os ${chapters.size} episódio(s) exportados em ${format.extension.uppercase()}!")
                )
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao exportar episódios."))
            }
        }
    }

    fun exportAllEpisodesToTreeUri(
        format: com.example.engine.EpisodeExportFormat,
        treeUri: Uri,
        bookId: String? = null
    ) {
        val targetBook = if (bookId != null) {
            books.value.firstOrNull { it.id == bookId } ?: activeBook.value
        } else {
            activeBook.value
        } ?: return

        viewModelScope.launch {
            val chapters = if (targetBook.id == activeBook.value?.id && activeChapters.value.isNotEmpty()) {
                activeChapters.value
            } else {
                withContext(Dispatchers.IO) { dao.getChaptersForBookSafe(targetBook.id) }
            }
            val res = exportEngine.exportAllEpisodesToTree(
                book = targetBook,
                chapters = chapters,
                format = format,
                treeUri = treeUri
            )
            res.onSuccess { count ->
                _events.emit(
                    AppEvent.ShowMessage("$count episódio(s) salvos na pasta em ${format.extension.uppercase()}!")
                )
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Falha ao exportar episódios para a pasta."))
            }
        }
    }

    fun openInExternalReader(preferPdf: Boolean = false) {
        val book = activeBook.value ?: return
        val chapters = activeChapters.value
        viewModelScope.launch {
            val res = exportEngine.exportForExternalReader(book, chapters, preferPdf)
            res.onSuccess { intent ->
                _events.emit(AppEvent.LaunchIntent(intent))
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage(err.localizedMessage ?: "Não foi possível abrir em outro leitor."))
            }
        }
    }

    private suspend fun syncCloudAction(
        actionName: String,
        block: suspend () -> Result<Unit>
    ): Boolean {
        return try {
            val res = block()
            if (res.isSuccess) {
                _cloudSyncError.value = null
                true
            } else {
                val err = res.exceptionOrNull()
                Log.w(TAG, "Cloud sync failed ($actionName)", err)
                _cloudSyncError.value = "Sincronização ($actionName): ${friendlyFirestoreSyncMessage(err)}"
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud sync threw ($actionName)", e)
            _cloudSyncError.value = "Sincronização ($actionName): ${friendlyFirestoreSyncMessage(e)}"
            false
        }
    }

    // --- Language Learning Studio ---

    fun setLanguageHideTranslationUntilTap(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setLanguageHideTranslationUntilTap(enabled) }
    }

    fun setLanguageShadowingPauseMs(pauseMs: Int) {
        viewModelScope.launch { prefsStore.setLanguageShadowingPauseMs(pauseMs) }
    }

    fun setLanguageOriginalSpeechRateMul(multiplier: Float) {
        viewModelScope.launch { prefsStore.setLanguageOriginalSpeechRateMul(multiplier) }
    }

    fun setLanguageTranslationSpeechRateMul(multiplier: Float) {
        viewModelScope.launch { prefsStore.setLanguageTranslationSpeechRateMul(multiplier) }
    }

    fun setLanguageBilingualCyclePattern(patternId: String) {
        viewModelScope.launch { prefsStore.setLanguageBilingualCyclePattern(patternId) }
    }

    fun setLanguageSentenceRepeatCount(count: Int) {
        viewModelScope.launch { prefsStore.setLanguageSentenceRepeatCount(count) }
    }

    fun setLanguageHighlightSavedWords(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setLanguageHighlightSavedWords(enabled) }
    }

    fun saveVocabCard(
        term: String,
        translation: String = "",
        contextSentence: String = "",
        translatedContext: String = "",
        grammarNote: String = "",
        language: String? = null,
        sourceBookId: String? = activeBook.value?.id,
        sourceBookTitle: String? = activeBook.value?.title,
        sourceChapterIndex: Int = activeBook.value?.currentChapterIndex ?: 0
    ) {
        val cleanTerm = term.trim()
        if (cleanTerm.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.findVocabCardByTerm(cleanTerm)
            val now = System.currentTimeMillis()
            val card = if (existing != null) {
                existing.copy(
                    translation = translation.trim().ifBlank { existing.translation },
                    contextSentence = contextSentence.trim().ifBlank { existing.contextSentence },
                    translatedContext = translatedContext.trim().ifBlank { existing.translatedContext },
                    grammarNote = grammarNote.trim().ifBlank { existing.grammarNote },
                    sourceBookId = sourceBookId ?: existing.sourceBookId,
                    sourceBookTitle = sourceBookTitle ?: existing.sourceBookTitle,
                    sourceChapterIndex = if (sourceBookId != null) sourceChapterIndex else existing.sourceChapterIndex
                )
            } else {
                VocabCardEntity(
                    id = "vocab_${UUID.randomUUID()}",
                    term = cleanTerm,
                    translation = translation.trim(),
                    contextSentence = contextSentence.trim(),
                    translatedContext = translatedContext.trim(),
                    grammarNote = grammarNote.trim(),
                    language = language?.takeIf { it.isNotBlank() } ?: preferences.value.translationTargetLang,
                    sourceBookId = sourceBookId,
                    sourceBookTitle = sourceBookTitle,
                    sourceChapterIndex = sourceChapterIndex,
                    status = VocabStatus.LEARNING.id,
                    dueAtMillis = now,
                    createdAtMillis = now
                )
            }
            dao.upsertVocabCard(card)
            _events.emit(
                AppEvent.ShowMessage(
                    if (existing != null) "Cartão \"$cleanTerm\" atualizado em Idiomas."
                    else "\"$cleanTerm\" salvo no seu Vocabulário."
                )
            )
        }
    }

    fun reviewVocabCard(card: VocabCardEntity, rating: SrsRating) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = LanguageLearningEngine.applyReview(card, rating)
            dao.upsertVocabCard(updated)
        }
    }

    fun cycleVocabCardStatus(card: VocabCardEntity) {
        val next = when (VocabStatus.fromId(card.status)) {
            VocabStatus.LEARNING -> VocabStatus.REVIEWING
            VocabStatus.REVIEWING -> VocabStatus.MASTERED
            VocabStatus.MASTERED -> VocabStatus.LEARNING
        }
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertVocabCard(card.copy(status = next.id))
        }
    }

    fun deleteVocabCard(cardId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteVocabCardById(cardId)
            _events.emit(AppEvent.ShowMessage("Palavra removida do vocabulário."))
        }
    }

    fun speakVocabText(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        ttsManager.speakPreviewText(clean)
    }

    fun playVocabReviewAudio(cards: List<VocabCardEntity>) {
        val script = LanguageLearningEngine.buildReviewAudioScript(cards)
        if (script.isBlank()) {
            viewModelScope.launch { _events.emit(AppEvent.ShowMessage("Não há cartões para ouvir agora.")) }
            return
        }
        ttsManager.speakPreviewText(script)
    }

    fun explainGrammar(expression: String, contextSentence: String = "") {
        val clean = expression.trim()
        if (clean.isBlank()) return
        _grammarExplanationState.value = AiTaskState.Loading
        viewModelScope.launch {
            geminiService.userAiSettings = preferences.value.aiSettings
            val res = geminiService.explainGrammarOrExpression(
                expression = clean,
                contextSentence = contextSentence.trim(),
                targetLanguage = preferences.value.translationTargetLang
            )
            res.onSuccess { text ->
                _grammarExplanationState.value = AiTaskState.Success(text)
            }.onFailure { err ->
                _grammarExplanationState.value = AiTaskState.Error(
                    err.message ?: "Não foi possível explicar esta expressão agora."
                )
            }
        }
    }

    fun clearGrammarExplanation() {
        _grammarExplanationState.value = AiTaskState.Idle
    }

    fun exportVocabToUri(uri: Uri, asAnkiTsv: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val cards = allVocabCards.value
            if (cards.isEmpty()) {
                _events.emit(AppEvent.ShowMessage("Salve ao menos uma palavra antes de exportar."))
                return@launch
            }
            val payload = if (asAnkiTsv) {
                LanguageLearningEngine.exportCardsToAnkiTsv(cards)
            } else {
                LanguageLearningEngine.exportCardsToCsv(cards)
            }
            runCatching {
                ttsManager.appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                } ?: error("Não foi possível abrir o arquivo de destino.")
            }.onSuccess {
                _events.emit(
                    AppEvent.ShowMessage(
                        if (asAnkiTsv) "Vocabulário exportado para Anki (.tsv)."
                        else "Vocabulário exportado em CSV."
                    )
                )
            }.onFailure { err ->
                _events.emit(AppEvent.ShowMessage("Erro ao exportar: ${err.message}"))
            }
        }
    }

    fun jumpToVocabSource(card: VocabCardEntity, onOpenReader: () -> Unit) {
        val bookId = card.sourceBookId ?: return
        openBook(bookId)
        jumpToLocation(card.sourceChapterIndex, 0)
        onOpenReader()
    }

    override fun onCleared() {
        habitTrackerJob?.cancel()
        batchAudioCoordinator.cancelAll()
        autoOrganizeJob?.cancel()
        super.onCleared()
    }
}

internal fun shouldStopPlaybackOnChapterSelect(
    stopPlayback: Boolean,
    activeAudioChapterId: String?,
    targetChapterId: String?,
    isPlaying: Boolean
): Boolean {
    if (!stopPlayback) return false
    if (isPlaying && !activeAudioChapterId.isNullOrBlank() && activeAudioChapterId == targetChapterId) {
        return false
    }
    return true
}

