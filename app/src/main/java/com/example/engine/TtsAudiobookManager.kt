package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.local.PronunciationRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class TtsEngineOption(
    val packageName: String,
    val label: String,
    val isSystemDefault: Boolean
)

data class TtsVoiceOption(
    val name: String,
    val localeLabel: String,
    val isNetworkRequired: Boolean
)

data class SegmentRange(
    val index: Int,
    val startChar: Int,
    val endChar: Int,
    val text: String
)

data class WordTiming(
    val startChar: Int,
    val endChar: Int,
    val segmentStartChar: Int,
    val segmentEndChar: Int,
    val startMs: Long,
    val endMs: Long
)

data class AudioPlaybackUiState(
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val isOfflineAudioMode: Boolean = false,
    val isDownloadingAudio: Boolean = false,
    val downloadProgress: Float = 0f,
    val activeChapterId: String? = null,
    val activeSegmentRange: IntRange? = null,
    val activeWordRange: IntRange? = null,
    val currentSegmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val currentProgressFraction: Float = 0f,
    val remainingDurationSec: Int = 0,
    val activeBilingualPhase: String? = null, // null, "ORIGINAL", or "TRANSLATION"
    val activeTranslatedSnippet: String? = null,
    val activeEnginePackage: String? = null,
    val activeEngineLabel: String = "Motor Nativo Android",
    val availableEngines: List<TtsEngineOption> = emptyList(),
    val availableVoices: List<TtsVoiceOption> = emptyList(),
    val activeVoiceName: String? = null,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val statusMessage: String? = null
)

enum class SleepTimerMode { OFF, MINUTES, CHAPTERS }

data class SleepTimerUiState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val remainingSeconds: Int = 0,
    val targetMinutes: Int = 0,
    val remainingChapters: Int = 0,
    val targetChapters: Int = 0
) {
    val isActive: Boolean get() = mode != SleepTimerMode.OFF
}

data class NoteAudioItem(
    val id: String,
    val title: String,
    val text: String
)

data class NotesAudioUiState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentTitle: String = "",
    val currentText: String = ""
)

private data class SpokenTextMapping(
    val spokenText: String,
    val mapToOriginalStart: IntArray,
    val mapToOriginalEnd: IntArray
)

class TtsAudiobookManager(context: Context) {

    private val context: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private var fallbackWordJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var onChapterFinishedCallback: (() -> Unit)? = null
    var onSleepTimerExpired: (() -> Unit)? = null

    private val audioDir: File
        get() = File(this.context.filesDir, "audiobooks").apply { mkdirs() }

    private val speechAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
    private val audioManager: AudioManager by lazy {
        this.context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var pausedByTransientFocusLoss: Boolean = false

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                scope.launch {
                    if (_state.value.isPlaying) {
                        pausedByTransientFocusLoss = true
                        pausePlaybackInternal(abandonFocus = false)
                    } else if (_notesAudioState.value.isPlaying) {
                        pausedByTransientFocusLoss = true
                        pauseNotesAudioInternal(abandonFocus = false)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching { mediaPlayer?.setVolume(0.35f, 0.35f) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    scope.launch { resumeAfterTransientFocusGain() }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                scope.launch {
                    pausePlayback()
                    pauseNotesAudio()
                }
            }
        }
    }

    private var currentText: String = ""
    private var currentSegments: List<SegmentRange> = emptyList()
    private var currentExcludedMediaRanges: List<IntRange> = emptyList()
    private var currentTranslatedSegments: List<SegmentRange> = emptyList()
    private var isBilingualActive: Boolean = false
    private var currentWordTimings: List<WordTiming> = emptyList()
    private var pronunciationRules: List<PronunciationRule> = emptyList()
    private var activeSpokenSegmentIndex: Int = -1
    private var activeSpokenMapping: SpokenTextMapping? = null

    @Volatile
    private var readFiguresAndTables: Boolean = true
    @Volatile
    private var engineSupportsRangeStart: Boolean = false
    @Volatile
    private var observedCharsPerSec: Float = 13.8f
    private val utteranceStartTimes = ConcurrentHashMap<String, Long>()
    private val utteranceSegments = ConcurrentHashMap<String, SegmentRange>()

    private var notesQueue: List<NoteAudioItem> = emptyList()

    private var notificationEnabled: Boolean = true
    private var currentBookTitle: String = "GlowReader"
    private var currentChapterTitle: String = ""

    private val _state = MutableStateFlow(AudioPlaybackUiState())
    val state: StateFlow<AudioPlaybackUiState> = _state.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerUiState())
    val sleepTimerState: StateFlow<SleepTimerUiState> = _sleepTimerState.asStateFlow()

    private val _notesAudioState = MutableStateFlow(NotesAudioUiState())
    val notesAudioState: StateFlow<NotesAudioUiState> = _notesAudioState.asStateFlow()

    init {
        initEngine(enginePackage = null)
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(speechAudioAttributes)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus && audioFocusRequest == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
        hasAudioFocus = false
    }

    private fun resumeAfterTransientFocusGain() {
        val noteSt = _notesAudioState.value
        if (noteSt.isActive && !noteSt.isPlaying) {
            resumeNotesAudio()
            return
        }
        val st = _state.value
        val chId = st.activeChapterId ?: return
        if (st.isPlaying) return
        if (st.isOfflineAudioMode && mediaPlayer != null) {
            resumeOfflineMediaPlayer()
        } else if (currentSegments.isNotEmpty()) {
            val idx = st.currentSegmentIndex.coerceIn(0, currentSegments.lastIndex)
            if (isBilingualActive) {
                playBilingualSegment(chId, idx, phase = "ORIGINAL")
            } else {
                playLiveTtsFromSegment(chId, idx)
            }
        }
    }

    fun updatePronunciationRules(rules: List<PronunciationRule>) {
        pronunciationRules = rules
    }

    fun setReadFiguresAndTables(enabled: Boolean) {
        readFiguresAndTables = enabled
        if (currentText.isNotBlank()) {
            val chId = _state.value.activeChapterId ?: return
            currentSegments = segmentText(
                currentText,
                if (enabled) emptyList() else currentExcludedMediaRanges
            )
            _state.update { it.copy(totalSegments = currentSegments.size) }
        }
    }

    fun setNotificationConfig(enabled: Boolean) {
        notificationEnabled = enabled
        if (!enabled) {
            TtsNotificationBridge.dismiss(context)
        } else {
            syncNotificationState()
        }
    }

    fun updateNotificationMetadata(bookTitle: String, chapterTitle: String) {
        if (bookTitle.isNotBlank()) currentBookTitle = bookTitle
        if (chapterTitle.isNotBlank()) currentChapterTitle = chapterTitle
        if (_state.value.isPlaying) {
            syncNotificationState()
        }
    }

    fun setNotificationControls(
        onPlayPause: () -> Unit,
        onPrevious: () -> Unit,
        onNext: () -> Unit,
        onStop: () -> Unit
    ) {
        TtsNotificationBridge.onPlayPause = onPlayPause
        TtsNotificationBridge.onPrevious = onPrevious
        TtsNotificationBridge.onNext = onNext
        TtsNotificationBridge.onStop = onStop
    }

    private fun syncNotificationState() {
        val st = _state.value
        val noteSt = _notesAudioState.value
        val playing = st.isPlaying || noteSt.isPlaying
        val chapterLabel = if (noteSt.isActive && noteSt.isPlaying) {
            "Nota: ${noteSt.currentTitle}"
        } else {
            currentChapterTitle
        }
        val extra = when {
            noteSt.isActive && noteSt.isPlaying -> "${noteSt.currentIndex + 1}/${noteSt.totalCount}"
            _sleepTimerState.value.mode == SleepTimerMode.MINUTES -> {
                val mins = (_sleepTimerState.value.remainingSeconds + 59) / 60
                "Timer ${mins}m"
            }
            _sleepTimerState.value.mode == SleepTimerMode.CHAPTERS -> {
                "Timer ${_sleepTimerState.value.remainingChapters} cap."
            }
            else -> ""
        }
        TtsNotificationBridge.syncPlayback(
            context = context,
            enabled = notificationEnabled,
            playing = playing,
            book = currentBookTitle,
            chapter = chapterLabel,
            extra = extra
        )
    }

    private fun createTtsBundle(): Bundle = Bundle().apply {
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
    }

    fun startSleepTimerMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(1, 240)
        sleepTimerJob?.cancel()
        _sleepTimerState.value = SleepTimerUiState(
            mode = SleepTimerMode.MINUTES,
            remainingSeconds = safeMinutes * 60,
            targetMinutes = safeMinutes
        )
        syncNotificationState()
        sleepTimerJob = scope.launch {
            while (isActive && _sleepTimerState.value.mode == SleepTimerMode.MINUTES) {
                delay(1000L)
                val nextSec = (_sleepTimerState.value.remainingSeconds - 1).coerceAtLeast(0)
                if (nextSec <= 0) {
                    _sleepTimerState.value = SleepTimerUiState()
                    pausePlayback()
                    pauseNotesAudio()
                    onSleepTimerExpired?.invoke()
                    break
                } else {
                    _sleepTimerState.update { it.copy(remainingSeconds = nextSec) }
                }
            }
        }
    }

    fun startSleepTimerChapters(chapters: Int) {
        val safeChapters = chapters.coerceIn(1, 20)
        sleepTimerJob?.cancel()
        _sleepTimerState.value = SleepTimerUiState(
            mode = SleepTimerMode.CHAPTERS,
            remainingChapters = safeChapters,
            targetChapters = safeChapters
        )
        syncNotificationState()
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerState.value = SleepTimerUiState()
        syncNotificationState()
    }

    fun notifyChapterCompletedForSleepTimer(): Boolean {
        val timer = _sleepTimerState.value
        if (timer.mode != SleepTimerMode.CHAPTERS) return false
        val remaining = timer.remainingChapters - 1
        return if (remaining <= 0) {
            _sleepTimerState.value = SleepTimerUiState()
            pausePlayback()
            onSleepTimerExpired?.invoke()
            true
        } else {
            _sleepTimerState.update { it.copy(remainingChapters = remaining) }
            syncNotificationState()
            false
        }
    }

    fun speakPreviewText(rawText: String) {
        val engine = tts ?: return
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        if (_state.value.isPlaying) pausePlayback()
        if (_notesAudioState.value.isPlaying) pauseNotesAudio()
        val spoken = applyPronunciationRules(clean, pronunciationRules).spokenText
        engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, Bundle(), "preview_${System.nanoTime()}")
    }

    fun playNotesQueue(items: List<NoteAudioItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        val engine = tts ?: return
        // Pause main book playback without modifying activeChapterId, currentSegmentIndex, or scroll state
        if (_state.value.isPlaying) {
            pausePlayback()
        }
        notesQueue = items
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        speakNoteAtIndex(engine, safeIndex)
    }

    private fun speakNoteAtIndex(engine: TextToSpeech, index: Int) {
        val item = notesQueue.getOrNull(index) ?: run {
            stopNotesAudio()
            return
        }
        requestAudioFocus()
        val spoken = applyPronunciationRules(item.text, pronunciationRules).spokenText
        _notesAudioState.value = NotesAudioUiState(
            isActive = true,
            isPlaying = true,
            currentIndex = index,
            totalCount = notesQueue.size,
            currentTitle = item.title,
            currentText = item.text
        )
        engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), "note_overlay_$index")
        syncNotificationState()
    }

    fun pauseNotesAudio() {
        pausedByTransientFocusLoss = false
        pauseNotesAudioInternal(abandonFocus = true)
    }

    private fun pauseNotesAudioInternal(abandonFocus: Boolean) {
        if (_notesAudioState.value.isPlaying) {
            tts?.stop()
            _notesAudioState.update { it.copy(isPlaying = false) }
            syncNotificationState()
        }
        if (abandonFocus && !_state.value.isPlaying) {
            abandonAudioFocus()
        }
    }

    fun resumeNotesAudio() {
        val st = _notesAudioState.value
        val engine = tts ?: return
        if (!st.isActive) return
        if (_state.value.isPlaying) pausePlaybackInternal(abandonFocus = false)
        speakNoteAtIndex(engine, st.currentIndex)
    }

    fun skipNoteDelta(delta: Int) {
        val st = _notesAudioState.value
        val engine = tts ?: return
        if (!st.isActive || notesQueue.isEmpty()) return
        val target = (st.currentIndex + delta).coerceIn(0, notesQueue.lastIndex)
        speakNoteAtIndex(engine, target)
    }

    fun stopNotesAudio() {
        pausedByTransientFocusLoss = false
        if (_notesAudioState.value.isActive) {
            if (_notesAudioState.value.isPlaying) {
                tts?.stop()
            }
            notesQueue = emptyList()
            _notesAudioState.value = NotesAudioUiState()
            syncNotificationState()
            if (!_state.value.isPlaying) abandonAudioFocus()
        }
    }

    fun initEngine(enginePackage: String?, preferredVoiceName: String? = null) {
        stopAllPlayback()
        tts?.shutdown()
        tts = null
        engineSupportsRangeStart = false

        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@OnInitListener
                runCatching { engine.setAudioAttributes(speechAudioAttributes) }
                val defaultPkg = engine.defaultEngine
                val engines = engine.engines.map { info ->
                    TtsEngineOption(
                        packageName = info.name,
                        label = info.label.ifBlank { info.name },
                        isSystemDefault = info.name == defaultPkg
                    )
                }.sortedByDescending { it.isSystemDefault }

                val currentPkg = enginePackage ?: defaultPkg
                val currentLabel = engines.firstOrNull { it.packageName == currentPkg }?.label
                    ?: "Motor Nativo Android"

                val ptLocale = Locale("pt", "BR")
                if (engine.isLanguageAvailable(ptLocale) >= TextToSpeech.LANG_AVAILABLE) {
                    engine.language = ptLocale
                }

                val voices = runCatching {
                    engine.voices.orEmpty()
                        .sortedWith(
                            compareByDescending<Voice> { it.locale.language == "pt" }
                                .thenBy { it.isNetworkConnectionRequired }
                                .thenBy { it.name }
                        )
                        .take(30)
                        .map {
                            TtsVoiceOption(
                                name = it.name,
                                localeLabel = "${it.locale.displayLanguage} (${it.locale.country})".trim(),
                                isNetworkRequired = it.isNetworkConnectionRequired
                            )
                        }
                }.getOrDefault(emptyList())

                if (!preferredVoiceName.isNullOrBlank()) {
                    runCatching {
                        engine.voices?.firstOrNull { it.name == preferredVoiceName }?.let { engine.voice = it }
                    }
                }

                engine.setSpeechRate(_state.value.speechRate)
                engine.setPitch(_state.value.pitch)
                attachUtteranceListener(engine)

                _state.update {
                    it.copy(
                        isReady = true,
                        activeEnginePackage = currentPkg,
                        activeEngineLabel = currentLabel,
                        availableEngines = engines,
                        availableVoices = voices,
                        activeVoiceName = engine.voice?.name,
                        statusMessage = null
                    )
                }
            } else {
                Log.e(TAG, "TTS initialization failed with status $status")
                _state.update {
                    it.copy(
                        isReady = false,
                        statusMessage = "Motor de voz indisponível neste dispositivo."
                    )
                }
            }
        }

        tts = if (enginePackage.isNullOrBlank()) {
            TextToSpeech(context.applicationContext, listener)
        } else {
            TextToSpeech(context.applicationContext, listener, enginePackage)
        }
    }

    fun selectVoice(voiceName: String) {
        val engine = tts ?: return
        val voice = engine.voices?.firstOrNull { it.name == voiceName } ?: return
        engine.voice = voice
        _state.update { it.copy(activeVoiceName = voice.name) }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.5f)
        tts?.setSpeechRate(clamped)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            mediaPlayer?.let { mp ->
                runCatching {
                    if (mp.isPlaying) mp.playbackParams = mp.playbackParams.setSpeed(clamped)
                }
            }
        }
        _state.update { it.copy(speechRate = clamped) }
    }

    fun setPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.6f, 1.6f)
        tts?.setPitch(clamped)
        _state.update { it.copy(pitch = clamped) }
    }

    fun togglePlayPause(
        chapterId: String,
        chapterText: String,
        offlineAudioPath: String?,
        wordTimingsJson: String?,
        startCharOffset: Int = 0,
        mediaRanges: List<IntRange> = emptyList(),
        onChapterCompleted: () -> Unit = {}
    ) {
        if (_notesAudioState.value.isActive) {
            stopNotesAudio()
        }
        onChapterFinishedCallback = onChapterCompleted
        val current = _state.value

        if (current.isPlaying && current.activeChapterId == chapterId && !isBilingualActive) {
            pausePlayback()
            return
        }

        // Resume cleanly from paused position when triggered with startCharOffset == 0
        if (!current.isPlaying && current.activeChapterId == chapterId && !isBilingualActive && startCharOffset == 0) {
            if (current.isOfflineAudioMode && mediaPlayer != null && !offlineAudioPath.isNullOrBlank() && File(offlineAudioPath).exists()) {
                resumeOfflineMediaPlayer()
                return
            }
            if (currentSegments.isNotEmpty() && current.activeSegmentRange != null && current.currentSegmentIndex in currentSegments.indices) {
                playLiveTtsFromSegment(chapterId, current.currentSegmentIndex)
                return
            }
        }

        isBilingualActive = false
        currentTranslatedSegments = emptyList()
        prepareChapter(chapterId, chapterText, mediaRanges)

        if (!offlineAudioPath.isNullOrBlank() && File(offlineAudioPath).exists()) {
            val timings = decodeWordTimings(wordTimingsJson).ifEmpty {
                buildEstimatedWordTimings(chapterText, estimateWavDurationMs(File(offlineAudioPath)))
            }
            playOfflineAudio(chapterId, offlineAudioPath, timings, startCharOffset)
        } else {
            val segIdx = currentSegments.indexOfFirst { startCharOffset in it.startChar..it.endChar }
                .takeIf { it >= 0 } ?: 0
            playLiveTtsFromSegment(chapterId, segIdx)
        }
    }

    fun togglePlayBilingual(
        chapterId: String,
        originalText: String,
        translatedText: String,
        startCharOffset: Int = 0,
        mediaRanges: List<IntRange> = emptyList(),
        onChapterCompleted: () -> Unit = {}
    ) {
        onChapterFinishedCallback = onChapterCompleted
        val current = _state.value

        if (current.isPlaying && current.activeChapterId == chapterId && isBilingualActive) {
            pausePlayback()
            return
        }

        isBilingualActive = true
        prepareChapter(chapterId, originalText, mediaRanges)
        currentTranslatedSegments = segmentText(translatedText)

        val segIdx = currentSegments.indexOfFirst { startCharOffset in it.startChar..it.endChar }
            .takeIf { it >= 0 } ?: 0
        playBilingualSegment(chapterId, segIdx, phase = "ORIGINAL")
    }

    fun seekToFraction(fraction: Float) {
        val st = _state.value
        val chapterId = st.activeChapterId ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        if (st.isOfflineAudioMode && mediaPlayer != null) {
            val mp = mediaPlayer ?: return
            val targetMs = (mp.duration * clamped).roundToInt().coerceIn(0, mp.duration.coerceAtLeast(0))
            mp.seekTo(targetMs)
            val match = currentWordTimings.lastOrNull { targetMs.toLong() >= it.startMs }
                ?: currentWordTimings.firstOrNull()
            val segIdx = if (match != null) {
                currentSegments.indexOfFirst { match.startChar in it.startChar..it.endChar }.coerceAtLeast(0)
            } else {
                (clamped * (currentSegments.size - 1).coerceAtLeast(0)).roundToInt()
            }
            val remSec = (((mp.duration - targetMs).coerceAtLeast(0)) / 1000f / _state.value.speechRate).roundToInt()
            _state.update {
                it.copy(
                    currentSegmentIndex = segIdx,
                    currentProgressFraction = clamped,
                    remainingDurationSec = remSec,
                    activeSegmentRange = match?.let { m -> m.segmentStartChar until m.segmentEndChar },
                    activeWordRange = match?.let { m -> m.startChar until m.endChar }
                )
            }
        } else if (currentSegments.isNotEmpty()) {
            val targetIdx = (clamped * (currentSegments.size - 1).coerceAtLeast(0)).roundToInt()
                .coerceIn(0, currentSegments.lastIndex)
            if (isBilingualActive) {
                playBilingualSegment(chapterId, targetIdx, phase = "ORIGINAL")
            } else {
                playLiveTtsFromSegment(chapterId, targetIdx)
            }
        }
    }

    fun skipSegment(delta: Int) {
        val st = _state.value
        val chapterId = st.activeChapterId ?: return
        if (st.isOfflineAudioMode && mediaPlayer != null) {
            val targetIdx = (st.currentSegmentIndex + delta).coerceIn(0, (currentSegments.size - 1).coerceAtLeast(0))
            val targetSeg = currentSegments.getOrNull(targetIdx) ?: return
            val timing = currentWordTimings.firstOrNull { it.startChar >= targetSeg.startChar }
            if (timing != null) {
                mediaPlayer?.seekTo(timing.startMs.toInt())
                val dur = mediaPlayer?.duration?.coerceAtLeast(1) ?: 1
                val remSec = (((dur - timing.startMs).coerceAtLeast(0)) / 1000f / _state.value.speechRate).roundToInt()
                _state.update {
                    it.copy(
                        currentSegmentIndex = targetIdx,
                        currentProgressFraction = (timing.startMs.toFloat() / dur).coerceIn(0f, 1f),
                        remainingDurationSec = remSec,
                        activeSegmentRange = targetSeg.startChar until targetSeg.endChar,
                        activeWordRange = timing.startChar until timing.endChar
                    )
                }
            }
        } else if (st.isPlaying || currentSegments.isNotEmpty()) {
            val targetIdx = (st.currentSegmentIndex + delta).coerceIn(0, (currentSegments.size - 1).coerceAtLeast(0))
            if (isBilingualActive) {
                playBilingualSegment(chapterId, targetIdx, phase = "ORIGINAL")
            } else {
                playLiveTtsFromSegment(chapterId, targetIdx)
            }
        }
    }

    fun pausePlayback() {
        pausedByTransientFocusLoss = false
        pausePlaybackInternal(abandonFocus = true)
    }

    private fun pausePlaybackInternal(abandonFocus: Boolean) {
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        tts?.stop()
        mediaPlayer?.let {
            runCatching { if (it.isPlaying) it.pause() }
        }
        _state.update { it.copy(isPlaying = false) }
        syncNotificationState()
        if (abandonFocus && !_notesAudioState.value.isPlaying) {
            abandonAudioFocus()
        }
    }

    fun stopAllPlayback() {
        pausedByTransientFocusLoss = false
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        tts?.stop()
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        isBilingualActive = false
        notesQueue = emptyList()
        _notesAudioState.value = NotesAudioUiState()
        _state.update {
            it.copy(
                isPlaying = false,
                isOfflineAudioMode = false,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeSegmentRange = null,
                activeWordRange = null
            )
        }
        abandonAudioFocus()
        TtsNotificationBridge.dismiss(context)
    }

    suspend fun downloadChapterAudiobook(
        chapterId: String,
        chapterText: String,
        mediaRanges: List<IntRange> = emptyList()
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val engine = tts ?: return@withContext Result.failure(IllegalStateException("Motor TTS não inicializado."))
        withContext(Dispatchers.Main.immediate) {
            _state.update {
                it.copy(
                    isDownloadingAudio = true,
                    downloadProgress = 0.05f,
                    statusMessage = "Sintetizando audiolivro offline..."
                )
            }
        }

        try {
            val segments = segmentText(
                chapterText,
                if (readFiguresAndTables) emptyList() else mediaRanges
            ).ifEmpty { segmentText(chapterText) }
            val tempFiles = mutableListOf<File>()
            val capturedTimings = mutableListOf<WordTiming>()
            var cumulativeMs = 0L

            segments.forEachIndexed { idx, segment ->
                val partFile = File(audioDir, "${chapterId}_part_$idx.wav")
                val synthesized = synthesizeSegmentToFile(engine, segment, partFile)
                if (!synthesized || !partFile.exists()) {
                    error("Falha ao sintetizar áudio do segmento ${idx + 1}.")
                }
                tempFiles.add(partFile)
                val segDurationMs = estimateWavDurationMs(partFile).coerceAtLeast(350L)
                capturedTimings.addAll(
                    buildSegmentWordTimings(
                        segment = segment,
                        segmentStartMs = cumulativeMs,
                        segmentDurationMs = segDurationMs
                    )
                )
                cumulativeMs += segDurationMs
                withContext(Dispatchers.Main.immediate) {
                    _state.update {
                        it.copy(downloadProgress = ((idx + 1).toFloat() / segments.size.coerceAtLeast(1)))
                    }
                }
            }

            val finalWav = File(audioDir, "${chapterId}.wav")
            mergeWavFiles(tempFiles, finalWav)
            tempFiles.forEach { it.delete() }

            val timingsJson = encodeWordTimings(capturedTimings)
            withContext(Dispatchers.Main.immediate) {
                _state.update {
                    it.copy(
                        isDownloadingAudio = false,
                        downloadProgress = 1f,
                        statusMessage = "Audiolivro salvo para reprodução offline."
                    )
                }
            }
            Result.success(finalWav.absolutePath to timingsJson)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to synthesize offline audiobook", e)
            withContext(Dispatchers.Main.immediate) {
                _state.update {
                    it.copy(
                        isDownloadingAudio = false,
                        downloadProgress = 0f,
                        statusMessage = e.localizedMessage ?: "Erro ao baixar áudio."
                    )
                }
            }
            Result.failure(e)
        }
    }

    private suspend fun synthesizeSegmentToFile(
        engine: TextToSpeech,
        segment: SegmentRange,
        outFile: File
    ): Boolean = suspendCancellableCoroutine { cont ->
        val utteranceId = "synth_${segment.index}_${System.nanoTime()}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == utteranceId && cont.isActive) {
                    attachUtteranceListener(engine)
                    cont.resume(true)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId && cont.isActive) {
                    attachUtteranceListener(engine)
                    cont.resume(false)
                }
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && cont.isActive) {
                    attachUtteranceListener(engine)
                    cont.resume(false)
                }
            }
        })
        val params = Bundle()
        val spokenText = applyPronunciationRules(segment.text, pronunciationRules).spokenText
        val result = engine.synthesizeToFile(spokenText, params, outFile, utteranceId)
        if (result != TextToSpeech.SUCCESS && cont.isActive) {
            attachUtteranceListener(engine)
            cont.resume(false)
        }
    }

    private fun prepareChapter(
        chapterId: String,
        text: String,
        mediaRanges: List<IntRange> = emptyList()
    ) {
        if (currentText != text || _state.value.activeChapterId != chapterId || currentExcludedMediaRanges != mediaRanges) {
            currentText = text
            currentExcludedMediaRanges = mediaRanges
            currentSegments = segmentText(
                text,
                if (readFiguresAndTables) emptyList() else mediaRanges
            ).ifEmpty { segmentText(text) }
            val totalChars = currentSegments.sumOf { it.text.length }
            val estSec = estimateSecondsForChars(totalChars, _state.value.speechRate)
            _state.update {
                it.copy(
                    activeChapterId = chapterId,
                    totalSegments = currentSegments.size,
                    currentSegmentIndex = 0,
                    currentProgressFraction = 0f,
                    remainingDurationSec = estSec
                )
            }
        }
    }

    private fun estimateSecondsForChars(chars: Int, rate: Float): Int {
        // ~14 chars/sec at 1.0x speech rate
        return ((chars / (14f * rate.coerceAtLeast(0.5f)))).roundToInt().coerceAtLeast(1)
    }

    private fun playLiveTtsFromSegment(chapterId: String, segmentIndex: Int) {
        val engine = tts ?: return
        val segment = currentSegments.getOrNull(segmentIndex) ?: return

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        tickerJob?.cancel()
        fallbackWordJob?.cancel()

        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val remainingChars = currentSegments.drop(segmentIndex).sumOf { it.text.length }
        val remSec = estimateSecondsForChars(remainingChars, _state.value.speechRate)

        _state.update {
            it.copy(
                isPlaying = true,
                isOfflineAudioMode = false,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeChapterId = chapterId,
                currentSegmentIndex = segmentIndex,
                totalSegments = currentSegments.size,
                currentProgressFraction = progress.coerceIn(0f, 1f),
                remainingDurationSec = remSec,
                activeSegmentRange = segment.startChar until segment.endChar,
                activeWordRange = findFirstWordInSegment(segment)
            )
        }

        val mapping = applyPronunciationRules(segment.text, pronunciationRules)
        activeSpokenSegmentIndex = segmentIndex
        activeSpokenMapping = mapping

        val utteranceId = "live_${chapterId}_$segmentIndex"
        utteranceSegments[utteranceId] = segment
        engine.speak(mapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)
        syncNotificationState()
    }

    private fun playBilingualSegment(chapterId: String, segmentIndex: Int, phase: String) {
        val engine = tts ?: return
        val origSeg = currentSegments.getOrNull(segmentIndex) ?: return
        val transSeg = currentTranslatedSegments.getOrNull(segmentIndex)

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        tickerJob?.cancel()
        fallbackWordJob?.cancel()

        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val remainingChars = currentSegments.drop(segmentIndex).sumOf { it.text.length } * 2
        val remSec = estimateSecondsForChars(remainingChars, _state.value.speechRate)

        if (phase == "ORIGINAL" || transSeg == null) {
            _state.update {
                it.copy(
                    isPlaying = true,
                    isOfflineAudioMode = false,
                    activeBilingualPhase = "ORIGINAL",
                    activeTranslatedSnippet = transSeg?.text,
                    activeChapterId = chapterId,
                    currentSegmentIndex = segmentIndex,
                    totalSegments = currentSegments.size,
                    currentProgressFraction = progress.coerceIn(0f, 1f),
                    remainingDurationSec = remSec,
                    activeSegmentRange = origSeg.startChar until origSeg.endChar,
                    activeWordRange = findFirstWordInSegment(origSeg)
                )
            }
            val mapping = applyPronunciationRules(origSeg.text, pronunciationRules)
            activeSpokenSegmentIndex = segmentIndex
            activeSpokenMapping = mapping
            val utteranceId = "bil_orig_${chapterId}_$segmentIndex"
            utteranceSegments[utteranceId] = origSeg
            engine.speak(mapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)
        } else {
            _state.update {
                it.copy(
                    isPlaying = true,
                    isOfflineAudioMode = false,
                    activeBilingualPhase = "TRANSLATION",
                    activeTranslatedSnippet = transSeg.text,
                    activeChapterId = chapterId,
                    currentSegmentIndex = segmentIndex,
                    totalSegments = currentSegments.size,
                    currentProgressFraction = progress.coerceIn(0f, 1f),
                    remainingDurationSec = remSec,
                    activeSegmentRange = origSeg.startChar until origSeg.endChar,
                    activeWordRange = null
                )
            }
            val spokenTrans = applyPronunciationRules(transSeg.text, pronunciationRules).spokenText
            val utteranceId = "bil_trans_${chapterId}_$segmentIndex"
            engine.speak(spokenTrans, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)
        }
        syncNotificationState()
    }

    private fun playOfflineAudio(
        chapterId: String,
        wavPath: String,
        timings: List<WordTiming>,
        startCharOffset: Int
    ) {
        requestAudioFocus()
        tts?.stop()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        currentWordTimings = timings

        runCatching {
            mediaPlayer?.release()
        }
        val mp = MediaPlayer().apply {
            setAudioAttributes(speechAudioAttributes)
            setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            setDataSource(wavPath)
            prepare()
        }
        mediaPlayer = mp

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                mp.playbackParams = mp.playbackParams.setSpeed(_state.value.speechRate)
            }
        }

        val seekTargetMs = timings.firstOrNull { it.startChar >= startCharOffset }?.startMs ?: 0L
        if (seekTargetMs > 0L) {
            mp.seekTo(seekTargetMs.toInt())
        }

        mp.setOnCompletionListener {
            tickerJob?.cancel()
            _state.update {
                it.copy(
                    isPlaying = false,
                    currentProgressFraction = 1f,
                    remainingDurationSec = 0,
                    activeWordRange = null,
                    activeSegmentRange = null
                )
            }
            syncNotificationState()
            onChapterFinishedCallback?.invoke()
        }

        mp.start()
        val totalMs = mp.duration.coerceAtLeast(1)
        val initialRem = (((totalMs - seekTargetMs).coerceAtLeast(0L)) / 1000f / _state.value.speechRate).roundToInt()
        _state.update {
            it.copy(
                isPlaying = true,
                isOfflineAudioMode = true,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeChapterId = chapterId,
                totalSegments = currentSegments.size,
                currentProgressFraction = (seekTargetMs.toFloat() / totalMs).coerceIn(0f, 1f),
                remainingDurationSec = initialRem
            )
        }
        syncNotificationState()
        startOfflineMediaTicker(mp)
    }

    private fun resumeOfflineMediaPlayer() {
        val mp = mediaPlayer ?: return
        requestAudioFocus()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                mp.playbackParams = mp.playbackParams.setSpeed(_state.value.speechRate)
            }
        }
        mp.start()
        _state.update { it.copy(isPlaying = true) }
        syncNotificationState()
        startOfflineMediaTicker(mp)
    }

    private fun startOfflineMediaTicker(mp: MediaPlayer) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && runCatching { mp.isPlaying }.getOrDefault(false)) {
                val posMs = mp.currentPosition.toLong()
                val durMs = mp.duration.coerceAtLeast(1).toLong()
                val remSec = (((durMs - posMs).coerceAtLeast(0L)) / 1000f / _state.value.speechRate).roundToInt()
                val match = currentWordTimings.lastOrNull { posMs >= it.startMs }
                    ?: currentWordTimings.firstOrNull()
                if (match != null) {
                    val segIdx = currentSegments.indexOfFirst {
                        match.startChar in it.startChar..it.endChar
                    }.coerceAtLeast(0)
                    _state.update {
                        it.copy(
                            currentSegmentIndex = segIdx,
                            currentProgressFraction = (posMs.toFloat() / durMs).coerceIn(0f, 1f),
                            remainingDurationSec = remSec,
                            activeSegmentRange = match.segmentStartChar until match.segmentEndChar,
                            activeWordRange = match.startChar until match.endChar
                        )
                    }
                }
                delay(40L)
            }
        }
    }

    private fun attachUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId == null) return
                utteranceStartTimes[utteranceId] = SystemClock.elapsedRealtime()
                val isBilOrig = utteranceId.startsWith("bil_orig_")
                val isLive = utteranceId.startsWith("live_")
                if (!isLive && !isBilOrig) return

                val seg = utteranceSegments[utteranceId] ?: run {
                    val segIdx = utteranceId.substringAfterLast('_').toIntOrNull()
                    if (segIdx != null) currentSegments.getOrNull(segIdx) else null
                } ?: return

                scope.launch {
                    if (!_state.value.isPlaying) return@launch
                    _state.update {
                        it.copy(
                            activeSegmentRange = seg.startChar until seg.endChar,
                            activeWordRange = findFirstWordInSegment(seg)
                        )
                    }
                    startFallbackWordHighlighter(seg, utteranceId)
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (utteranceId == null) return
                val isBilOrig = utteranceId.startsWith("bil_orig_")
                val isLive = utteranceId.startsWith("live_")
                if (!isLive && !isBilOrig) return

                engineSupportsRangeStart = true
                fallbackWordJob?.cancel()

                val segIdx = utteranceId.substringAfterLast('_').toIntOrNull() ?: return
                val segment = utteranceSegments[utteranceId] ?: currentSegments.getOrNull(segIdx) ?: return

                val mapping = if (segIdx == activeSpokenSegmentIndex) activeSpokenMapping else null
                val (relStart, relEnd) = if (mapping != null && mapping.mapToOriginalStart.isNotEmpty()) {
                    val sIdx = start.coerceIn(0, mapping.mapToOriginalStart.lastIndex)
                    val eIdx = (end - 1).coerceIn(sIdx, mapping.mapToOriginalEnd.lastIndex)
                    mapping.mapToOriginalStart[sIdx] to mapping.mapToOriginalEnd[eIdx]
                } else {
                    start to end
                }

                var absStart = (segment.startChar + relStart).coerceIn(segment.startChar, segment.endChar)
                var absEnd = (segment.startChar + relEnd).coerceIn(absStart, segment.endChar)
                while (absStart < absEnd && absStart < currentText.length && currentText[absStart].isWhitespace()) {
                    absStart++
                }
                while (absEnd > absStart && (absEnd - 1) < currentText.length && currentText[absEnd - 1].isWhitespace()) {
                    absEnd--
                }

                if (absEnd > absStart) {
                    val segLen = (segment.endChar - segment.startChar).coerceAtLeast(1)
                    val withinSegFrac = ((absStart - segment.startChar).toFloat() / segLen).coerceIn(0f, 1f)
                    val totalSegs = currentSegments.size.coerceAtLeast(1)
                    val overallFrac = ((segIdx + withinSegFrac) / totalSegs).coerceIn(0f, 1f)
                    scope.launch {
                        _state.update {
                            it.copy(
                                currentSegmentIndex = segIdx,
                                currentProgressFraction = overallFrac,
                                activeSegmentRange = segment.startChar until segment.endChar,
                                activeWordRange = absStart until absEnd
                            )
                        }
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == null) return
                val startedAt = utteranceStartTimes.remove(utteranceId)
                val finishedSeg = utteranceSegments.remove(utteranceId)
                if (startedAt != null && finishedSeg != null && finishedSeg.text.length >= 12) {
                    val elapsedSec = ((SystemClock.elapsedRealtime() - startedAt) / 1000f).coerceAtLeast(0.25f)
                    val rate = _state.value.speechRate.coerceAtLeast(0.5f)
                    val normalizedCps = (finishedSeg.text.length / elapsedSec) / rate
                    if (normalizedCps in 5.5f..30f) {
                        observedCharsPerSec = observedCharsPerSec * 0.65f + normalizedCps * 0.35f
                    }
                }

                if (utteranceId.startsWith("preview_")) return
                if (utteranceId.startsWith("note_overlay_")) {
                    val idx = utteranceId.removePrefix("note_overlay_").toIntOrNull() ?: return
                    scope.launch {
                        val engineRef = tts
                        val nextIdx = idx + 1
                        if (engineRef != null && nextIdx < notesQueue.size && _notesAudioState.value.isActive) {
                            speakNoteAtIndex(engineRef, nextIdx)
                        } else {
                            _notesAudioState.update { it.copy(isPlaying = false) }
                            syncNotificationState()
                            if (!_state.value.isPlaying) abandonAudioFocus()
                        }
                    }
                    return
                }

                val segIdx = utteranceId.substringAfterLast('_').toIntOrNull() ?: return
                val chapterId = _state.value.activeChapterId ?: return

                when {
                    utteranceId.startsWith("live_") -> {
                        scope.launch {
                            fallbackWordJob?.cancel()
                            val nextIdx = segIdx + 1
                            if (nextIdx < currentSegments.size) {
                                playLiveTtsFromSegment(chapterId, nextIdx)
                            } else {
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        currentProgressFraction = 1f,
                                        remainingDurationSec = 0,
                                        activeSegmentRange = null,
                                        activeWordRange = null
                                    )
                                }
                                syncNotificationState()
                                onChapterFinishedCallback?.invoke()
                                if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) {
                                    abandonAudioFocus()
                                }
                            }
                        }
                    }
                    utteranceId.startsWith("bil_orig_") -> {
                        scope.launch {
                            fallbackWordJob?.cancel()
                            if (currentTranslatedSegments.getOrNull(segIdx) != null) {
                                playBilingualSegment(chapterId, segIdx, phase = "TRANSLATION")
                            } else {
                                val nextIdx = segIdx + 1
                                if (nextIdx < currentSegments.size) {
                                    playBilingualSegment(chapterId, nextIdx, phase = "ORIGINAL")
                                } else {
                                    finishBilingualPlayback()
                                }
                            }
                        }
                    }
                    utteranceId.startsWith("bil_trans_") -> {
                        scope.launch {
                            val nextIdx = segIdx + 1
                            if (nextIdx < currentSegments.size) {
                                playBilingualSegment(chapterId, nextIdx, phase = "ORIGINAL")
                            } else {
                                finishBilingualPlayback()
                            }
                        }
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleUtteranceError(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleUtteranceError(utteranceId)
            }

            private fun handleUtteranceError(utteranceId: String?) {
                utteranceId?.let {
                    utteranceStartTimes.remove(it)
                    utteranceSegments.remove(it)
                }
                fallbackWordJob?.cancel()
                scope.launch {
                    if (utteranceId?.startsWith("note_overlay_") == true) {
                        _notesAudioState.update { it.copy(isPlaying = false) }
                    } else if (utteranceId?.startsWith("preview_") != true) {
                        _state.update { it.copy(isPlaying = false) }
                    }
                    syncNotificationState()
                    if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) {
                        abandonAudioFocus()
                    }
                }
            }
        })
    }

    private fun finishBilingualPlayback() {
        _state.update {
            it.copy(
                isPlaying = false,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                currentProgressFraction = 1f,
                remainingDurationSec = 0,
                activeSegmentRange = null,
                activeWordRange = null
            )
        }
        syncNotificationState()
        onChapterFinishedCallback?.invoke()
        if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) {
            abandonAudioFocus()
        }
    }

    private fun startFallbackWordHighlighter(segment: SegmentRange, utteranceId: String) {
        fallbackWordJob?.cancel()
        val words = extractWordsInSegment(segment)
        if (words.isEmpty()) return
        val cps = observedCharsPerSec.coerceIn(7f, 24f)
        fallbackWordJob = scope.launch {
            val startTimeMs = utteranceStartTimes[utteranceId] ?: SystemClock.elapsedRealtime()
            val graceMs = if (engineSupportsRangeStart) 520L else 170L
            delay(graceMs)

            var cumulativeEstimatedMs = 0L
            for ((idx, wordRange) in words.withIndex()) {
                if (!isActive || !_state.value.isPlaying) break
                val rate = _state.value.speechRate.coerceAtLeast(0.5f)
                val wordStr = currentText.substring(
                    wordRange.first.coerceIn(0, currentText.length),
                    (wordRange.last + 1).coerceIn(wordRange.first.coerceIn(0, currentText.length), currentText.length)
                )
                val charCount = wordStr.length.coerceAtLeast(1)
                val punctPauseMs = when {
                    wordStr.endsWith(".") || wordStr.endsWith("!") || wordStr.endsWith("?") -> 210f
                    wordStr.endsWith(",") || wordStr.endsWith(";") || wordStr.endsWith(":") || wordStr.endsWith("—") -> 130f
                    else -> 25f
                }
                val msPerWord = (((charCount / cps) * 1000f + punctPauseMs) / rate).toLong().coerceIn(75L, 900L)

                val nextCumulativeMs = cumulativeEstimatedMs + msPerWord
                val elapsedSinceOnStart = SystemClock.elapsedRealtime() - startTimeMs
                // Skip past words that were already spoken during the initial grace window
                if (idx == 0 || nextCumulativeMs > elapsedSinceOnStart || idx == words.lastIndex) {
                    val withinSegFrac = (idx.toFloat() / words.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val totalSegs = currentSegments.size.coerceAtLeast(1)
                    val segIdx = _state.value.currentSegmentIndex
                    _state.update {
                        it.copy(
                            activeWordRange = wordRange,
                            currentProgressFraction = ((segIdx + withinSegFrac) / totalSegs).coerceIn(0f, 1f)
                        )
                    }
                    val sleepMs = (nextCumulativeMs - (SystemClock.elapsedRealtime() - startTimeMs)).coerceAtLeast(65L)
                    delay(sleepMs)
                }
                cumulativeEstimatedMs = nextCumulativeMs
            }
        }
    }

    private fun extractWordsInSegment(segment: SegmentRange): List<IntRange> {
        val wordRegex = Regex("\\S+")
        return wordRegex.findAll(segment.text).map { match ->
            (segment.startChar + match.range.first) until (segment.startChar + match.range.last + 1)
        }.toList()
    }

    private fun findFirstWordInSegment(segment: SegmentRange): IntRange? {
        val m = Regex("\\S+").find(segment.text) ?: return null
        return (segment.startChar + m.range.first) until (segment.startChar + m.range.last + 1)
    }

    fun segmentText(text: String, excludedRanges: List<IntRange> = emptyList()): List<SegmentRange> {
        if (text.isBlank()) return emptyList()
        val segments = mutableListOf<SegmentRange>()
        val sentenceRegex = Regex("[^.!?\\n]+(?:[.!?]+|\\n|$)")
        for (match in sentenceRegex.findAll(text)) {
            val raw = match.value
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val leadingOffset = raw.indexOf(trimmed.first())
            val start = match.range.first + leadingOffset
            val end = start + trimmed.length
            val isExcluded = excludedRanges.any { ex ->
                start < ex.last + 1 && end > ex.first
            }
            if (!isExcluded) {
                segments.add(SegmentRange(segments.size, start, end, trimmed))
            }
        }
        return segments
    }

    private fun buildSegmentWordTimings(
        segment: SegmentRange,
        segmentStartMs: Long,
        segmentDurationMs: Long
    ): List<WordTiming> {
        val wordMatches = Regex("\\S+").findAll(segment.text).toList()
        if (wordMatches.isEmpty()) return emptyList()
        val totalWeight = wordMatches.sumOf { it.value.length + 2 }.coerceAtLeast(1)
        var cursorMs = segmentStartMs
        return wordMatches.mapIndexed { idx, match ->
            val weight = match.value.length + 2
            val duration = if (idx == wordMatches.lastIndex) {
                (segmentStartMs + segmentDurationMs - cursorMs).coerceAtLeast(60L)
            } else {
                (segmentDurationMs * weight / totalWeight).coerceAtLeast(60L)
            }
            val wt = WordTiming(
                startChar = segment.startChar + match.range.first,
                endChar = segment.startChar + match.range.last + 1,
                segmentStartChar = segment.startChar,
                segmentEndChar = segment.endChar,
                startMs = cursorMs,
                endMs = cursorMs + duration
            )
            cursorMs += duration
            wt
        }
    }

    private fun buildEstimatedWordTimings(text: String, totalDurationMs: Long): List<WordTiming> {
        val segments = segmentText(text)
        val totalChars = segments.sumOf { it.text.length }.coerceAtLeast(1)
        var cursor = 0L
        return segments.flatMap { seg ->
            val segDur = (totalDurationMs * seg.text.length / totalChars).coerceAtLeast(250L)
            val list = buildSegmentWordTimings(seg, cursor, segDur)
            cursor += segDur
            list
        }
    }

    private fun estimateWavDurationMs(wavFile: File): Long {
        if (!wavFile.exists() || wavFile.length() <= 44) return 2000L
        return try {
            val decoded = AudioExportEngine.parseWavPcm(wavFile.readBytes())
            if (decoded != null && decoded.sampleRate > 0 && decoded.channels > 0) {
                val frames = decoded.samples.size / decoded.channels
                ((frames * 1000L) / decoded.sampleRate).coerceAtLeast(300L)
            } else {
                2000L
            }
        } catch (_: Exception) {
            2000L
        }
    }

    private fun mergeWavFiles(parts: List<File>, dest: File) {
        if (parts.isEmpty()) return
        if (parts.size == 1) {
            parts.first().copyTo(dest, overwrite = true)
            return
        }
        val firstDecoded = AudioExportEngine.parseWavPcm(parts.first().readBytes()) ?: run {
            parts.first().copyTo(dest, overwrite = true)
            return
        }
        val targetRate = firstDecoded.sampleRate
        val combined = mutableListOf<Short>()

        for (part in parts) {
            val parsed = AudioExportEngine.parseWavPcm(part.readBytes()) ?: continue
            val mono = AudioExportEngine.downmixToMono(parsed.samples, parsed.channels)
            val resampled = AudioExportEngine.resampleLinear(mono, parsed.sampleRate, targetRate)
            for (s in resampled) combined.add(s)
        }

        val dataLen = combined.size * 2
        val header = ByteArray(44)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        bb.putInt(4, 36 + dataLen)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        bb.putInt(16, 16)
        bb.putShort(20, 1) // PCM
        bb.putShort(22, 1) // Mono
        bb.putInt(24, targetRate)
        bb.putInt(28, targetRate * 2)
        bb.putShort(32, 2)
        bb.putShort(34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        bb.putInt(40, dataLen)

        val pcmBytes = ByteArray(dataLen)
        val pcmBb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        combined.forEachIndexed { idx, s -> pcmBb.putShort(idx * 2, s) }

        FileOutputStream(dest).use { out ->
            out.write(header)
            out.write(pcmBytes)
        }
    }

    private fun encodeWordTimings(list: List<WordTiming>): String {
        val arr = JSONArray()
        for (w in list) {
            arr.put(
                JSONObject().apply {
                    put("s", w.startChar)
                    put("e", w.endChar)
                    put("ss", w.segmentStartChar)
                    put("se", w.segmentEndChar)
                    put("ms0", w.startMs)
                    put("ms1", w.endMs)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeWordTimings(json: String?): List<WordTiming> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        WordTiming(
                            startChar = obj.getInt("s"),
                            endChar = obj.getInt("e"),
                            segmentStartChar = obj.getInt("ss"),
                            segmentEndChar = obj.getInt("se"),
                            startMs = obj.getLong("ms0"),
                            endMs = obj.getLong("ms1")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun applyPronunciationRules(
        original: String,
        rules: List<PronunciationRule>
    ): SpokenTextMapping {
        if (original.isEmpty() || rules.isEmpty()) {
            val starts = IntArray(original.length) { it }
            val ends = IntArray(original.length) { it + 1 }
            return SpokenTextMapping(original, starts, ends)
        }

        val sortedRules = rules
            .filter { it.original.isNotBlank() && it.replacement.isNotBlank() }
            .sortedByDescending { it.original.length }

        if (sortedRules.isEmpty()) {
            val starts = IntArray(original.length) { it }
            val ends = IntArray(original.length) { it + 1 }
            return SpokenTextMapping(original, starts, ends)
        }

        val matches = mutableListOf<Triple<Int, Int, String>>()
        val occupied = BooleanArray(original.length)

        for (rule in sortedRules) {
            val isWordLike = rule.original.first().isLetterOrDigit() && rule.original.last().isLetterOrDigit()
            val pattern = if (isWordLike) {
                "(?<![\\p{L}\\p{N}_])${Regex.escape(rule.original)}(?![\\p{L}\\p{N}_])"
            } else {
                Regex.escape(rule.original)
            }
            val options = if (rule.matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            for (m in Regex(pattern, options).findAll(original)) {
                val start = m.range.first
                val end = m.range.last + 1
                var overlaps = false
                for (i in start until end) {
                    if (occupied[i]) {
                        overlaps = true
                        break
                    }
                }
                if (!overlaps) {
                    for (i in start until end) occupied[i] = true
                    matches.add(Triple(start, end, rule.replacement))
                }
            }
        }

        if (matches.isEmpty()) {
            val starts = IntArray(original.length) { it }
            val ends = IntArray(original.length) { it + 1 }
            return SpokenTextMapping(original, starts, ends)
        }

        matches.sortBy { it.first }
        val sb = StringBuilder()
        val startsList = mutableListOf<Int>()
        val endsList = mutableListOf<Int>()

        var cursor = 0
        for ((mStart, mEnd, repl) in matches) {
            while (cursor < mStart) {
                sb.append(original[cursor])
                startsList.add(cursor)
                endsList.add(cursor + 1)
                cursor++
            }
            sb.append(repl)
            repeat(repl.length) {
                startsList.add(mStart)
                endsList.add(mEnd)
            }
            cursor = mEnd
        }
        while (cursor < original.length) {
            sb.append(original[cursor])
            startsList.add(cursor)
            endsList.add(cursor + 1)
            cursor++
        }

        return SpokenTextMapping(
            spokenText = sb.toString(),
            mapToOriginalStart = startsList.toIntArray(),
            mapToOriginalEnd = endsList.toIntArray()
        )
    }

    fun release() {
        sleepTimerJob?.cancel()
        stopAllPlayback()
        tts?.shutdown()
        tts = null
    }

    companion object {
        private const val TAG = "TtsAudiobookManager"

        @Volatile
        private var instance: TtsAudiobookManager? = null

        fun getInstance(context: Context): TtsAudiobookManager =
            instance ?: synchronized(this) {
                instance ?: TtsAudiobookManager(context.applicationContext).also { instance = it }
            }
    }
}
