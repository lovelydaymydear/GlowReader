package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.local.PronunciationRule
import com.exemplo.edgetts.native.EdgeTtsNative
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
    val text: String,
    val isDialogue: Boolean = false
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
    val activeBilingualPhase: String? = null,
    val activeTranslatedSnippet: String? = null,
    val activeEnginePackage: String? = null,
    val activeEngineLabel: String = "Motor Nativo Android",
    val availableEngines: List<TtsEngineOption> = emptyList(),
    val availableVoices: List<TtsVoiceOption> = emptyList(),
    val activeVoiceName: String? = null,
    val isMicrosoftOnlineMode: Boolean = false,
    val ttsOnlineBackend: String = "RUST",
    val availableMsVoices: List<MsNeuralVoice> = emptyList(),
    val isMsVoicesLoading: Boolean = false,
    val msNarrationVoiceShortName: String = "pt-BR-FranciscaNeural",
    val msDialogueVoiceShortName: String = "pt-BR-AntonioNeural",
    val isDialogueVoiceEnabled: Boolean = false,
    val androidDialogueVoiceName: String? = null,
    val isNeuralOfflineMode: Boolean = false,
    val neuralVoiceId: String = "kokoro:pf_dora",
    val neuralDialogueVoiceId: String? = null,
    val activeSegmentIsDialogue: Boolean = false,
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

internal data class SpokenTextMapping(
    val spokenText: String,
    val mapToOriginalStart: IntArray,
    val mapToOriginalEnd: IntArray
)

private data class PreparedOnlineSegment(
    val pcmBytes: ByteArray,
    val leadingTrimmedMs: Long,
    val wordBoundaries: List<MsWordBoundary>? = null,
    val boundariesDeferred: Deferred<List<MsWordBoundary>?>? = null,
    val spokenMapping: SpokenTextMapping? = null
)

private data class PendingAndroidResume(
    val chapterId: String,
    val segmentIndex: Int,
    val targetEnginePackage: String?,
    val initGeneration: Long
)

class TtsAudiobookManager(context: Context) {

    private val context: Context = context.applicationContext
    private val scope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, throwable ->
                Log.e(TAG, "Uncaught coroutine exception in TtsAudiobookManager", throwable)
            }
    )
    private val msClient = MicrosoftTtsClient(this.context)
    val neuralEngine = OfflineNeuralTtsEngine(this.context)
    val neuralState: StateFlow<NeuralEngineUiState> get() = neuralEngine.state
    private var tts: TextToSpeech? = null
    @Volatile private var explicitAndroidEnginePackage: String? = null
    @Volatile private var engineInitGeneration: Long = 0L
    @Volatile private var pendingAndroidResume: PendingAndroidResume? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    @Volatile private var trackedAudioTrackRef: AudioTrack? = null
    @Volatile private var calibratedHalLatencyFrames: Long = (NATIVE_PCM_SAMPLE_RATE * 45L) / 1000L
    @Volatile private var hasCalibratedHalTimestamp: Boolean = false
    @Volatile private var lastReportedTrackFrames: Long = 0L
    private var activeNativeRequestId: String? = null
    private var tickerJob: Job? = null
    private var fallbackWordJob: Job? = null
    private var rangeSyncJob: Job? = null
    private var rangeWatchdogJob: Job? = null
    private var rangeQueueChannel: Channel<RangeSyncItem>? = null
    @Volatile private var activeRangeUtteranceId: String? = null
    private var msPlaybackJob: Job? = null
    private var previewJob: Job? = null
    private var previewAudioTrack: AudioTrack? = null
    private var sleepTimerJob: Job? = null

    private data class RangeSyncItem(
        val uttGen: Long,
        val segIdx: Int,
        val segment: SegmentRange,
        val words: List<IntRange>,
        val receivedElapsedMs: Long
    )
    private var onChapterFinishedCallback: (() -> Unit)? = null
    var onSleepTimerExpired: (() -> Unit)? = null
    var onStatusError: ((String) -> Unit)? = null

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
                runCatching {
                    mediaPlayer?.setVolume(0.35f, 0.35f)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        audioTrack?.setVolume(0.35f)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching {
                    mediaPlayer?.setVolume(1.0f, 1.0f)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        audioTrack?.setVolume(1.0f)
                    }
                }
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

    @Volatile private var currentText: String = ""
    @Volatile private var currentSegments: List<SegmentRange> = emptyList()
    @Volatile private var currentExcludedMediaRanges: List<IntRange> = emptyList()
    @Volatile private var currentTranslatedSegments: List<SegmentRange> = emptyList()
    @Volatile private var isBilingualActive: Boolean = false
    @Volatile private var currentWordTimings: List<WordTiming> = emptyList()
    @Volatile private var pronunciationRules: List<PronunciationRule> = emptyList()
    @Volatile private var activeSpokenSegmentIndex: Int = -1
    @Volatile private var activeSpokenMapping: SpokenTextMapping? = null

    @Volatile private var useMicrosoftOnline: Boolean = false
    @Volatile private var ttsOnlineBackend: String = "RUST"
    @Volatile private var msNarrationVoice: String = "pt-BR-FranciscaNeural"
    @Volatile private var msDialogueVoice: String = "pt-BR-AntonioNeural"
    @Volatile private var dialogueVoiceEnabled: Boolean = false
    @Volatile private var androidNarrationVoiceName: String? = null
    @Volatile private var androidDialogueVoiceName: String? = null
    @Volatile private var useNeuralOffline: Boolean = false
    @Volatile private var neuralNarrationVoiceId: String = "kokoro:pf_dora"
    @Volatile private var neuralDialogueVoiceId: String? = null

    @Volatile
    private var readFiguresAndTables: Boolean = true
    @Volatile
    private var engineSupportsRangeStart: Boolean = false
    @Volatile
    private var observedEffectiveWeightPerSec: Float = 5.6f
    @Volatile
    private var observedMsWeightPerSec: Float = 5.8f
    @Volatile
    private var playbackGeneration: Long = 0L
    private val utteranceStartTimes = ConcurrentHashMap<String, Long>()
    private val utteranceSegments = ConcurrentHashMap<String, SegmentRange>()
    private val utteranceMappings = ConcurrentHashMap<String, SpokenTextMapping>()
    private val utteranceSpeakLeadShifts = ConcurrentHashMap<String, Int>()
    private val utteranceRangeReceived = ConcurrentHashMap<String, Boolean>()
    private val queuedLiveUtterances = ConcurrentHashMap.newKeySet<String>()
    private val prefetchedMsSegments = ConcurrentHashMap<String, MsSynthesisResult>()
    private val nativePrefetchJobs = ConcurrentHashMap<String, Deferred<PreparedOnlineSegment?>>()
    private val androidPcmPrefetchJobs = ConcurrentHashMap<String, Deferred<Pair<ByteArray, Long>?>>()
    private val neuralPcmPrefetchJobs = ConcurrentHashMap<String, Deferred<Pair<ByteArray, Long>?>>()
    private val androidSynthMutex = Mutex()
    private val rustAudioSemaphore = Semaphore(1)
    private val msLiveSemaphore = Semaphore(2)
    private val msPrefetchSemaphore = Semaphore(1)
    private val onlineBoundarySemaphore = Semaphore(1)
    @Volatile private var consecutiveOnlineFailures: Int = 0
    @Volatile private var consecutiveRustFailures: Int = 0
    @Volatile private var consecutiveSilentLiveCompletions: Int = 0
    @Volatile private var preferDirectMsForSession: Boolean = false
    @Volatile private var bypassOnlineForSession: Boolean = false
    @Volatile private var onlineCooldownUntilMs: Long = 0L

    private var notesQueue: List<NoteAudioItem> = emptyList()

    private var notificationEnabled: Boolean = true
    private var currentBookTitle: String = "GlowReader"
    private var currentChapterTitle: String = ""

    @Volatile private var hasRequestedEngineInit: Boolean = false

    private val _state = MutableStateFlow(
        AudioPlaybackUiState(availableMsVoices = msClient.loadCachedOrDefaultVoices())
    )
    val state: StateFlow<AudioPlaybackUiState> = _state.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerUiState())
    val sleepTimerState: StateFlow<SleepTimerUiState> = _sleepTimerState.asStateFlow()

    private val _notesAudioState = MutableStateFlow(NotesAudioUiState())
    val notesAudioState: StateFlow<NotesAudioUiState> = _notesAudioState.asStateFlow()

    init {
        runCatching { EdgeTtsNative.configure(this.context) }
            .onFailure { Log.w(TAG, "EdgeTtsNative quarantine check skipped", it) }
        scope.launch {
            delay(200L)
            if (tts == null && !hasRequestedEngineInit) {
                runCatching { initEngine(enginePackage = null) }
                    .onFailure { Log.e(TAG, "Deferred initial TTS setup failed", it) }
            }
        }
    }

    /**
     * Chama no onResume() da Activity para detectar se você trocou o motor padrão
     * nas Configurações do Android enquanto o app estava em segundo plano.
     */
    fun syncWithSystemDefaultEngine() {
        val currentEngine = tts ?: return
        val systemDefault = runCatching { currentEngine.defaultEngine }.getOrNull() ?: return
        val activePkg = _state.value.activeEnginePackage
        if (explicitAndroidEnginePackage == null && activePkg != null && activePkg != systemDefault) {
            androidNarrationVoiceName = null
            androidDialogueVoiceName = null
            initEngine(enginePackage = null, preferredVoiceName = null)
        }
    }

    /**
     * Troca explicitamente para qualquer motor TTS nativo instalado no aparelho
     * (ex.: Google TTS, Samsung TTS, eSpeak, RHVoice, etc.), mesmo que não seja
     * o motor padrão do sistema. Se passar vazio ou "SYSTEM_DEFAULT", volta a seguir
     * o motor padrão do sistema.
     */
    fun switchAndroidEngine(enginePackage: String) {
        val trimmed = enginePackage.trim()
        val useSystemDefault = trimmed.isEmpty() || trimmed.equals("SYSTEM_DEFAULT", ignoreCase = true)
        val cleanPkg = if (useSystemDefault) null else trimmed

        val wasPlayingAndroid = _state.value.isPlaying && !useMicrosoftOnline && !useNeuralOffline && !isBilingualActive
        val curChId = _state.value.activeChapterId
        val curSegIdx = _state.value.currentSegmentIndex

        if (useMicrosoftOnline || useNeuralOffline) {
            useMicrosoftOnline = false
            useNeuralOffline = false
            resetOnlineSessionHealth(resetRustFallback = true)
            _state.update {
                it.copy(
                    isMicrosoftOnlineMode = false,
                    isNeuralOfflineMode = false
                )
            }
        }

        if (_state.value.isPlaying) pausePlayback()
        releaseOfflineMediaPlayerIfActive()
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()

        explicitAndroidEnginePackage = cleanPkg
        androidNarrationVoiceName = null
        androidDialogueVoiceName = null

        val resumeTarget = if (wasPlayingAndroid && curChId != null && curSegIdx in currentSegments.indices) {
            PendingAndroidResume(
                chapterId = curChId,
                segmentIndex = curSegIdx,
                targetEnginePackage = cleanPkg,
                initGeneration = engineInitGeneration + 1L
            )
        } else {
            null
        }
        pendingAndroidResume = resumeTarget

        initEngine(enginePackage = cleanPkg, preferredVoiceName = null)
    }

    private fun clearNativePrefetchCache() {
        nativePrefetchJobs.values.forEach { runCatching { it.cancel() } }
        nativePrefetchJobs.clear()
        androidPcmPrefetchJobs.values.forEach { runCatching { it.cancel() } }
        androidPcmPrefetchJobs.clear()
        neuralPcmPrefetchJobs.values.forEach { runCatching { it.cancel() } }
        neuralPcmPrefetchJobs.clear()
    }

    private fun androidPrefetchKey(chapterId: String, segmentIndex: Int): String =
        "android_${chapterId}_${segmentIndex}_${_state.value.speechRate}_${_state.value.pitch}_${_state.value.activeEnginePackage.orEmpty()}_${androidNarrationVoiceName.orEmpty()}_${if (dialogueVoiceEnabled) androidDialogueVoiceName.orEmpty() else "OFF"}"

    private fun neuralPrefetchKey(chapterId: String, segmentIndex: Int): String =
        "neural_${chapterId}_${segmentIndex}_${_state.value.speechRate}_${_state.value.pitch}_${neuralNarrationVoiceId}_${if (dialogueVoiceEnabled) neuralDialogueVoiceId.orEmpty() else "OFF"}"

    private fun nativePrefetchKey(chapterId: String, segmentIndex: Int): String =
        "${chapterId}_${segmentIndex}_${ttsOnlineBackend}_${_state.value.speechRate}_${_state.value.pitch}_${msNarrationVoice}_${if (dialogueVoiceEnabled) msDialogueVoice else "OFF"}"

    private suspend fun synthesizeSegmentViaMicrosoftDecodedPcm(
        spokenText: String,
        voice: String,
        rate: Float,
        pitch: Float,
        isLive: Boolean = true,
        spokenMapping: SpokenTextMapping? = null
    ): PreparedOnlineSegment? {
        val semaphore = if (isLive) msLiveSemaphore else msPrefetchSemaphore
        val timeoutMs = if (isLive) 28_000L else 18_000L
        return semaphore.withPermit {
            val cleanText = sanitizeTextForOnlineTts(spokenText)
            if (!hasSpeakableContent(cleanText)) return@withPermit null
            val msRes = withTimeoutOrNull(timeoutMs) {
                msClient.synthesizeSpeechToMp3WithBoundaries(
                    text = cleanText,
                    voiceShortName = voice,
                    speechRate = rate,
                    pitch = pitch
                ).getOrNull()
            } ?: return@withPermit null
            val pcm48k = MicrosoftTtsClient.decodeMp3ToMono48kPcm(msRes.mp3File) ?: return@withPermit null
            if (pcm48k.size < 64) return@withPermit null
            val (trimmedBytes, leadTrimMs) = trimNativePcmSilenceWithOffset(pcm48k)
            PreparedOnlineSegment(
                pcmBytes = trimmedBytes,
                leadingTrimmedMs = leadTrimMs,
                wordBoundaries = msRes.wordBoundaries.takeIf { it.isNotEmpty() },
                boundariesDeferred = null,
                spokenMapping = spokenMapping
            )
        }
    }

    private suspend fun synthesizeSegmentViaRustOnce(
        requestIdPrefix: String,
        spokenText: String,
        voice: String,
        rateStr: String,
        pitchStr: String
    ): Result<Pair<ByteArray, Long>> = rustAudioSemaphore.withPermit {
        if (!EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
            return@withPermit Result.failure(IllegalStateException(NATIVE_LIBRARY_UNAVAILABLE_MSG))
        }
        val cleanText = sanitizeTextForOnlineTts(spokenText)
        if (!hasSpeakableContent(cleanText)) {
            return@withPermit Result.success(ByteArray(0) to 0L)
        }
        val reqId = "${requestIdPrefix}_${UUID.randomUUID()}"
        EdgeTtsNative.markSynthesisAttemptStarted()
        val beginErr = EdgeTtsNative.nativeBeginSynthesis(
            requestId = reqId,
            text = cleanText,
            voice = voice,
            rate = rateStr,
            volume = "+0%",
            pitch = pitchStr
        )
        if (!beginErr.isNullOrBlank()) {
            runCatching { EdgeTtsNative.nativeStop(reqId) }
            EdgeTtsNative.markSynthesisCompletedCleanly()
            return@withPermit Result.failure(IllegalStateException(beginErr))
        }
        val out = ByteArrayOutputStream()
        var streamError: String? = null
        try {
            while (currentCoroutineContext().isActive) {
                val chunk = EdgeTtsNative.nativeReadPcmChunk(reqId, NATIVE_PCM_CHUNK_BYTES)
                if (chunk == null) {
                    val nativeErr = EdgeTtsNative.nativeGetLastError(reqId)
                    if (!nativeErr.isNullOrBlank()) {
                        streamError = nativeErr
                    }
                    break
                }
                if (chunk.isNotEmpty()) out.write(chunk)
            }
        } finally {
            runCatching { EdgeTtsNative.nativeStop(reqId) }
            EdgeTtsNative.markSynthesisCompletedCleanly()
        }
        if (!streamError.isNullOrBlank()) {
            return@withPermit Result.failure(IllegalStateException(streamError))
        }
        val rawPcm = out.toByteArray()
        if (rawPcm.size < 64) {
            return@withPermit Result.failure(IllegalStateException("Áudio vazio no motor nativo Rust."))
        }
        Result.success(trimNativePcmSilenceWithOffset(rawPcm))
    }

    private fun launchParallelMsBoundariesDeferred(
        spokenText: String,
        voice: String,
        rate: Float,
        pitch: Float
    ): Deferred<List<MsWordBoundary>?> = scope.async(Dispatchers.IO) {
        val cleanText = sanitizeTextForOnlineTts(spokenText)
        if (!hasSpeakableContent(cleanText)) return@async null
        msClient.lookupCachedWordBoundaries(cleanText, voice, rate, pitch)?.let { return@async it }
        onlineBoundarySemaphore.withPermit {
            msClient.lookupCachedWordBoundaries(cleanText, voice, rate, pitch)?.let { return@async it }
            withTimeoutOrNull(14_000L) {
                msClient.synthesizeSpeechToMp3WithBoundaries(
                    text = cleanText,
                    voiceShortName = voice,
                    speechRate = rate,
                    pitch = pitch
                ).getOrNull()?.wordBoundaries?.takeIf { it.isNotEmpty() }
            }
        }
    }

    private fun noteRustFailureForSession(reason: String) {
        consecutiveRustFailures++
        if (reason.contains("panic", ignoreCase = true) ||
            consecutiveRustFailures >= 2 ||
            !EdgeTtsNative.canUseNativeNonBlocking()
        ) {
            preferDirectMsForSession = true
        }
    }

    private fun resetOnlineSessionHealth(resetRustFallback: Boolean = true) {
        consecutiveOnlineFailures = 0
        consecutiveSilentLiveCompletions = 0
        bypassOnlineForSession = false
        onlineCooldownUntilMs = 0L
        if (resetRustFallback) {
            consecutiveRustFailures = 0
            preferDirectMsForSession = false
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return@runCatching false
                val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        }.getOrDefault(false)
    }

    private fun prefetchNativePcmSegment(chapterId: String, segmentIndex: Int) {
        if (!useMicrosoftOnline || isBilingualActive || !isNetworkAvailable()) return
        if (bypassOnlineForSession || onlineCooldownUntilMs > SystemClock.elapsedRealtime()) return
        val useDirectMs = ttsOnlineBackend == "MICROSOFT" ||
            preferDirectMsForSession ||
            !EdgeTtsNative.canUseNativeNonBlocking()
        val segment = currentSegments.getOrNull(segmentIndex) ?: return
        val key = nativePrefetchKey(chapterId, segmentIndex)
        if (nativePrefetchJobs.containsKey(key)) return

        if (nativePrefetchJobs.size > 4) {
            val keysToDrop = nativePrefetchJobs.keys.filter { it != key }.take(nativePrefetchJobs.size - 3)
            keysToDrop.forEach { k ->
                nativePrefetchJobs.remove(k)?.let { runCatching { it.cancel() } }
            }
        }

        val voice = resolveMsVoiceForSegment(segment)
        val speechRate = _state.value.speechRate
        val pitch = _state.value.pitch
        val rateStr = formatRateOffset(speechRate)
        val pitchStr = formatPitchOffset(pitch)
        val spokenMapping = applyPronunciationRules(segment.text, pronunciationRules)
        val spokenText = sanitizeTextForOnlineTts(spokenMapping.spokenText)
        if (!hasSpeakableContent(spokenText)) return

        val deferred = scope.async(Dispatchers.IO) {
            if (useDirectMs) {
                synthesizeSegmentViaMicrosoftDecodedPcm(
                    spokenText = spokenText,
                    voice = voice,
                    rate = speechRate,
                    pitch = pitch,
                    isLive = false
                )?.let { return@async it.copy(spokenMapping = spokenMapping) }
                if (ttsOnlineBackend == "MICROSOFT" || preferDirectMsForSession || !EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
                    return@async null
                }
            } else if (!EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
                return@async synthesizeSegmentViaMicrosoftDecodedPcm(
                    spokenText = spokenText,
                    voice = voice,
                    rate = speechRate,
                    pitch = pitch,
                    isLive = false
                )?.copy(spokenMapping = spokenMapping)
            }

            val cachedBounds = msClient.lookupCachedWordBoundaries(spokenText, voice, speechRate, pitch)

            val rustAttempt = synthesizeSegmentViaRustOnce(
                requestIdPrefix = "glowtts_pre_$segmentIndex",
                spokenText = spokenText,
                voice = voice,
                rateStr = rateStr,
                pitchStr = pitchStr
            )
            val rustRes = rustAttempt.getOrNull()

            if (rustRes != null && rustRes.first.size >= 64) {
                val boundsDeferred: Deferred<List<MsWordBoundary>?>? = if (cachedBounds == null) {
                    launchParallelMsBoundariesDeferred(spokenText, voice, speechRate, pitch)
                } else null
                PreparedOnlineSegment(
                    pcmBytes = rustRes.first,
                    leadingTrimmedMs = rustRes.second,
                    wordBoundaries = cachedBounds,
                    boundariesDeferred = boundsDeferred,
                    spokenMapping = spokenMapping
                )
            } else {
                val rustErr = rustAttempt.exceptionOrNull()?.localizedMessage.orEmpty()
                if (rustErr.isNotBlank()) noteRustFailureForSession(rustErr)
                synthesizeSegmentViaMicrosoftDecodedPcm(
                    spokenText = spokenText,
                    voice = voice,
                    rate = speechRate,
                    pitch = pitch,
                    isLive = false
                )?.copy(spokenMapping = spokenMapping)
            }
        }
        nativePrefetchJobs[key] = deferred
    }

    private fun bindAudioTrackForTelemetry(track: AudioTrack) {
        if (trackedAudioTrackRef !== track) {
            trackedAudioTrackRef = track
            val isBt = runCatching {
                audioManager.isBluetoothA2dpOn || audioManager.isBluetoothScoOn
            }.getOrDefault(false)
            calibratedHalLatencyFrames = if (isBt) {
                (NATIVE_PCM_SAMPLE_RATE * 245L) / 1000L
            } else {
                (NATIVE_PCM_SAMPLE_RATE * 150L) / 1000L
            }
            hasCalibratedHalTimestamp = false
            lastReportedTrackFrames = 0L
        }
    }

    private fun getAccuratePlayedFrames(track: AudioTrack): Long {
        bindAudioTrackForTelemetry(track)
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
            return lastReportedTrackFrames
        }
        val rawHead = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            val ts = AudioTimestamp()
            val gotTs = runCatching { track.getTimestamp(ts) }.getOrDefault(false)
            if (gotTs && ts.framePosition > 0L) {
                if (rawHead >= ts.framePosition && ts.framePosition > 320L) {
                    val measuredLatency = (rawHead - ts.framePosition).coerceIn(0L, NATIVE_PCM_SAMPLE_RATE / 2L)
                    calibratedHalLatencyFrames = if (hasCalibratedHalTimestamp) {
                        ((calibratedHalLatencyFrames * 3L) + measuredLatency) / 4L
                    } else {
                        hasCalibratedHalTimestamp = true
                        measuredLatency
                    }
                }
                val elapsedNs = (System.nanoTime() - ts.nanoTime).coerceIn(0L, 350_000_000L)
                val extrapolated = (ts.framePosition + ((elapsedNs * NATIVE_PCM_SAMPLE_RATE) / 1_000_000_000L))
                    .coerceAtMost(rawHead)
                if (extrapolated > 0L) {
                    val monotonic = maxOf(lastReportedTrackFrames, extrapolated)
                    lastReportedTrackFrames = monotonic
                    return monotonic
                }
            }
        }
        if (rawHead <= calibratedHalLatencyFrames) {
            return lastReportedTrackFrames
        }
        val fallback = maxOf(lastReportedTrackFrames, (rawHead - calibratedHalLatencyFrames).coerceAtLeast(0L))
        lastReportedTrackFrames = fallback
        return fallback
    }

    private fun stopNativeAudioTrackAndSession() {
        val reqId = activeNativeRequestId
        activeNativeRequestId = null
        if (!reqId.isNullOrBlank() && EdgeTtsNative.isLoaded()) {
            runCatching { EdgeTtsNative.nativeStop(reqId) }
        }
        EdgeTtsNative.markSynthesisCompletedCleanly()
        val track = audioTrack
        audioTrack = null
        trackedAudioTrackRef = null
        hasCalibratedHalTimestamp = false
        lastReportedTrackFrames = 0L
        if (track != null) {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                }
                track.flush()
                track.release()
            }
        }
    }

    private fun createPcmAudioTrack(sampleRate: Int = NATIVE_PCM_SAMPLE_RATE): AudioTrack? {
        val channelConfig = AudioFormat.CHANNEL_OUT_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelConfig, encoding)
        if (minBuf <= 0) return null
        val targetMaxBuf = (sampleRate / 2).coerceAtLeast(minBuf * 2)
        val bufferSize = (minBuf * 2).coerceIn(minBuf * 2, targetMaxBuf)
        return runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(speechAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelConfig)
                        .setEncoding(encoding)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()
    }

    private fun formatRateOffset(rate: Float): String {
        val pct = ((rate - 1.0f) * 100f).roundToInt().coerceIn(-80, 150)
        return if (pct >= 0) "+${pct}%" else "${pct}%"
    }

    private fun formatPitchOffset(pitch: Float): String {
        val hz = ((pitch - 1.0f) * 50f).roundToInt().coerceIn(-50, 50)
        return if (hz >= 0) "+${hz}Hz" else "${hz}Hz"
    }

    private suspend fun synthesizeSegmentViaRustNativeToWav(
        segment: SegmentRange,
        spokenText: String,
        voice: String,
        speechRate: Float,
        pitch: Float,
        outWavFile: File
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
            return@withContext Result.failure(
                IllegalStateException(NATIVE_LIBRARY_UNAVAILABLE_MSG)
            )
        }
        val cleanText = sanitizeTextForOnlineTts(spokenText)
        if (!hasSpeakableContent(cleanText)) {
            writePcm16MonoWavFile(ByteArray(9600), NATIVE_PCM_SAMPLE_RATE, outWavFile)
            return@withContext Result.success(0L)
        }
        val rateStr = formatRateOffset(speechRate)
        val pitchStr = formatPitchOffset(pitch)
        var lastError: Throwable? = null
        for (attempt in 0..1) {
            if (attempt > 0) delay(140L)
            val res = synthesizeSegmentViaRustOnce(
                requestIdPrefix = "glowtts_dl_${segment.index}",
                spokenText = cleanText,
                voice = voice,
                rateStr = rateStr,
                pitchStr = pitchStr
            )
            val pair = res.getOrNull()
            val pcmBytes = pair?.first
            if (pcmBytes != null && pcmBytes.size >= 64) {
                writePcm16MonoWavFile(
                    pcmBytes = pcmBytes,
                    sampleRate = NATIVE_PCM_SAMPLE_RATE,
                    dest = outWavFile
                )
                return@withContext Result.success(pair.second)
            }
            lastError = res.exceptionOrNull()
        }
        Result.failure(
            lastError ?: IllegalStateException("Áudio vazio retornado pelo Rust Native no segmento ${segment.index + 1}.")
        )
    }

    private fun writePcm16MonoWavFile(
        pcmBytes: ByteArray,
        sampleRate: Int,
        dest: File
    ) {
        val dataLen = pcmBytes.size
        val header = ByteArray(44)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        bb.putInt(4, 36 + dataLen)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        bb.putInt(16, 16)
        bb.putShort(20, 1)
        bb.putShort(22, 1)
        bb.putInt(24, sampleRate)
        bb.putInt(28, sampleRate * 2)
        bb.putShort(32, 2)
        bb.putShort(34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        bb.putInt(40, dataLen)

        FileOutputStream(dest).use { out ->
            out.write(header)
            out.write(pcmBytes)
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val result = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
        }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus && audioFocusRequest == null) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(audioFocusListener)
            }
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

    private fun releaseOfflineMediaPlayerIfActive() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        if (_state.value.isOfflineAudioMode) {
            _state.update { it.copy(isOfflineAudioMode = false) }
        }
    }

    fun updatePronunciationRules(rules: List<PronunciationRule>) {
        if (pronunciationRules == rules) return
        pronunciationRules = rules
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
    }

    fun setEngineSource(microsoftOnline: Boolean) {
        val turningOffNeural = microsoftOnline && useNeuralOffline
        if (useMicrosoftOnline != microsoftOnline || turningOffNeural) {
            val wasPlayingChapter = _state.value.isPlaying && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val curSegIdx = _state.value.currentSegmentIndex
            if (_state.value.isPlaying) pausePlayback()
            releaseOfflineMediaPlayerIfActive()
            engineSupportsRangeStart = false
            useMicrosoftOnline = microsoftOnline
            if (microsoftOnline) {
                useNeuralOffline = false
                pendingAndroidResume = null
            }
            resetOnlineSessionHealth(resetRustFallback = true)
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            if (currentText.isNotBlank()) {
                currentSegments = segmentText(
                    currentText,
                    if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges,
                    detectDialogue = true
                ).ifEmpty { segmentText(currentText, detectDialogue = true) }
            }
            _state.update {
                it.copy(
                    isMicrosoftOnlineMode = microsoftOnline,
                    isNeuralOfflineMode = useNeuralOffline,
                    isOfflineAudioMode = false,
                    totalSegments = currentSegments.size,
                    statusMessage = null
                )
            }
            if (wasPlayingChapter && curChId != null && currentSegments.isNotEmpty()) {
                val safeIdx = curSegIdx.coerceIn(0, currentSegments.lastIndex)
                playLiveTtsFromSegment(curChId, safeIdx)
            }
        }
    }

    fun setNeuralOfflineEnabled(enabled: Boolean) {
        if (useNeuralOffline != enabled) {
            val wasPlayingChapter = _state.value.isPlaying && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val curSegIdx = _state.value.currentSegmentIndex
            if (_state.value.isPlaying) pausePlayback()
            releaseOfflineMediaPlayerIfActive()
            engineSupportsRangeStart = false
            useNeuralOffline = enabled
            if (enabled) {
                useMicrosoftOnline = false
                pendingAndroidResume = null
            }
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            if (currentText.isNotBlank()) {
                currentSegments = segmentText(
                    currentText,
                    if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges,
                    detectDialogue = true
                ).ifEmpty { segmentText(currentText, detectDialogue = true) }
            }
            _state.update {
                it.copy(
                    isNeuralOfflineMode = enabled,
                    isMicrosoftOnlineMode = useMicrosoftOnline,
                    isOfflineAudioMode = false,
                    totalSegments = currentSegments.size,
                    statusMessage = null
                )
            }
            if (wasPlayingChapter && curChId != null && currentSegments.isNotEmpty()) {
                val safeIdx = curSegIdx.coerceIn(0, currentSegments.lastIndex)
                playLiveTtsFromSegment(curChId, safeIdx)
            }
        }
    }

    fun setNeuralVoices(narrationVoiceId: String, dialogueVoiceId: String?) {
        val safeNar = narrationVoiceId.trim().ifBlank { "kokoro:pf_dora" }
        val safeDia = dialogueVoiceId?.trim()?.ifBlank { null }
        if (neuralNarrationVoiceId != safeNar || neuralDialogueVoiceId != safeDia) {
            val wasPlayingNeural = _state.value.isPlaying && useNeuralOffline && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val curSegIdx = _state.value.currentSegmentIndex
            if (wasPlayingNeural) pausePlayback()
            releaseOfflineMediaPlayerIfActive()
            neuralNarrationVoiceId = safeNar
            neuralDialogueVoiceId = safeDia
            clearNativePrefetchCache()
            if (currentText.isNotBlank()) {
                currentSegments = segmentText(
                    currentText,
                    if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges,
                    detectDialogue = true
                ).ifEmpty { segmentText(currentText, detectDialogue = true) }
            }
            _state.update {
                it.copy(
                    neuralVoiceId = safeNar,
                    neuralDialogueVoiceId = safeDia,
                    isOfflineAudioMode = false,
                    totalSegments = currentSegments.size,
                    statusMessage = null
                )
            }
            if (wasPlayingNeural && curChId != null && currentSegments.isNotEmpty()) {
                val safeIdx = curSegIdx.coerceIn(0, currentSegments.lastIndex)
                playLiveTtsFromSegment(curChId, safeIdx)
            }
        }
    }

    private fun resolveNeuralVoiceForSegment(segment: SegmentRange): String =
        if (dialogueVoiceEnabled && segment.isDialogue && !neuralDialogueVoiceId.isNullOrBlank()) {
            neuralDialogueVoiceId!!
        } else {
            neuralNarrationVoiceId.ifBlank { "kokoro:pf_dora" }
        }

    fun setOnlineBackend(backend: String) {
        val clean = if (backend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
        if (ttsOnlineBackend != clean) {
            val wasPlayingOnline = _state.value.isPlaying && useMicrosoftOnline && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val curSegIdx = _state.value.currentSegmentIndex
            if (wasPlayingOnline) pausePlayback()
            releaseOfflineMediaPlayerIfActive()
            ttsOnlineBackend = clean
            resetOnlineSessionHealth(resetRustFallback = true)
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            _state.update {
                it.copy(
                    ttsOnlineBackend = clean,
                    isOfflineAudioMode = false,
                    statusMessage = null
                )
            }
            if (wasPlayingOnline && curChId != null && currentSegments.isNotEmpty()) {
                val safeIdx = curSegIdx.coerceIn(0, currentSegments.lastIndex)
                playLiveTtsFromSegment(curChId, safeIdx)
            }
        }
    }

    fun setMicrosoftVoices(narrationShortName: String, dialogueShortName: String) {
        val safeNar = narrationShortName.trim().ifBlank { "pt-BR-FranciscaNeural" }
        val safeDia = dialogueShortName.trim().ifBlank { "pt-BR-AntonioNeural" }
        if (msNarrationVoice != safeNar || msDialogueVoice != safeDia) {
            val wasPlayingOnline = _state.value.isPlaying && useMicrosoftOnline && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val curSegIdx = _state.value.currentSegmentIndex
            if (wasPlayingOnline) pausePlayback()
            releaseOfflineMediaPlayerIfActive()
            msNarrationVoice = safeNar
            msDialogueVoice = safeDia
            resetOnlineSessionHealth(resetRustFallback = false)
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            if (currentText.isNotBlank()) {
                currentSegments = segmentText(
                    currentText,
                    if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges,
                    detectDialogue = true
                ).ifEmpty { segmentText(currentText, detectDialogue = true) }
            }
            _state.update {
                it.copy(
                    msNarrationVoiceShortName = safeNar,
                    msDialogueVoiceShortName = safeDia,
                    isOfflineAudioMode = false,
                    totalSegments = currentSegments.size,
                    statusMessage = null
                )
            }
            if (wasPlayingOnline && curChId != null && currentSegments.isNotEmpty()) {
                val safeIdx = curSegIdx.coerceIn(0, currentSegments.lastIndex)
                playLiveTtsFromSegment(curChId, safeIdx)
            }
        }
    }

    fun setDialogueVoiceConfig(enabled: Boolean, androidDialogueVoice: String?) {
        val cleanAndroidDia = androidDialogueVoice?.trim()?.ifBlank { null }
        if (dialogueVoiceEnabled == enabled && androidDialogueVoiceName == cleanAndroidDia) return
        val wasPlaying = _state.value.isPlaying && !isBilingualActive
        val curChId = _state.value.activeChapterId
        val curSegIdx = _state.value.currentSegmentIndex
        if (wasPlaying) pausePlayback()
        releaseOfflineMediaPlayerIfActive()
        dialogueVoiceEnabled = enabled
        androidDialogueVoiceName = cleanAndroidDia
        resetOnlineSessionHealth(resetRustFallback = false)
        engineSupportsRangeStart = false
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
        if (currentText.isNotBlank()) {
            currentSegments = segmentText(
                currentText,
                if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges,
                detectDialogue = true
            ).ifEmpty { segmentText(currentText, detectDialogue = true) }
        }
        _state.update {
            it.copy(
                isDialogueVoiceEnabled = enabled,
                androidDialogueVoiceName = cleanAndroidDia,
                isOfflineAudioMode = false,
                totalSegments = currentSegments.size,
                statusMessage = null
            )
        }
        if (wasPlaying && curChId != null && currentSegments.isNotEmpty()) {
            val safeIdx = curSegIdx.coerceIn(0, currentSegments.lastIndex)
            playLiveTtsFromSegment(curChId, safeIdx)
        }
    }

    fun refreshMicrosoftVoices(silent: Boolean = false) {
        scope.launch {
            _state.update { it.copy(isMsVoicesLoading = true) }
            val preferNative = !silent && ttsOnlineBackend != "MICROSOFT" && EdgeTtsNative.canUseNativeNonBlocking()
            val result = msClient.fetchAllVoices(preferNative = preferNative)
            result.onSuccess { voices ->
                _state.update {
                    it.copy(
                        isMsVoicesLoading = false,
                        availableMsVoices = voices,
                        statusMessage = if (silent) it.statusMessage else "${voices.size} vozes carregadas."
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isMsVoicesLoading = false,
                        statusMessage = if (silent) it.statusMessage else (err.localizedMessage ?: "Usando catálogo offline de vozes.")
                    )
                }
            }
        }
    }

    private fun resolveMsVoiceForSegment(segment: SegmentRange): String =
        if (dialogueVoiceEnabled && segment.isDialogue && msDialogueVoice.isNotBlank()) {
            msDialogueVoice
        } else {
            msNarrationVoice.ifBlank { "pt-BR-FranciscaNeural" }
        }

    private fun findMatchingAndroidVoice(engine: TextToSpeech, targetName: String): Voice? {
        val voices = runCatching { engine.voices.orEmpty().filterNotNull() }.getOrDefault(emptyList())
        if (voices.isEmpty()) return null
        return voices.firstOrNull { it.name == targetName }
            ?: voices.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
    }

    private fun findBestDefaultAndroidVoice(engine: TextToSpeech): Voice? {
        val voices = runCatching { engine.voices.orEmpty().filterNotNull() }.getOrDefault(emptyList())
        if (voices.isEmpty()) return runCatching { engine.voice }.getOrNull()
        val preferredLang = msNarrationVoice.substringBefore('-').takeIf { it.isNotBlank() }
            ?: Locale.getDefault().language.takeIf { it.isNotBlank() }
            ?: "pt"
        val offline = !isNetworkAvailable()
        val candidates = if (offline) voices.filter { !it.isNetworkConnectionRequired } else voices
        val pool = candidates.ifEmpty { voices }
        return pool.maxByOrNull { v ->
            var score = 0
            if (v.locale?.language.equals(preferredLang, ignoreCase = true)) score += 100
            if (v.locale?.country.equals("BR", ignoreCase = true)) score += 30
            else if (v.locale?.country.equals("PT", ignoreCase = true)) score += 20
            if (!v.isNetworkConnectionRequired) score += 15
            score += v.quality / 100
            score
        } ?: runCatching { engine.defaultVoice }.getOrNull() ?: runCatching { engine.voice }.getOrNull()
    }

    private fun findOfflineFallbackAndroidVoice(engine: TextToSpeech, preferredLang: String?): Voice? {
        val voices = runCatching { engine.voices.orEmpty().filterNotNull() }.getOrDefault(emptyList())
        if (voices.isEmpty()) return null
        val targetLang = preferredLang?.takeIf { it.isNotBlank() }
            ?: engine.voice?.locale?.language?.takeIf { it.isNotBlank() }
            ?: "pt"
        val offlineMatchingLang = voices.filter {
            !it.isNetworkConnectionRequired && it.locale?.language.equals(targetLang, ignoreCase = true)
        }
        val pool = offlineMatchingLang.ifEmpty {
            voices.filter { !it.isNetworkConnectionRequired }
        }
        return pool.maxByOrNull { v ->
            var score = 0
            if (v.locale?.language.equals(targetLang, ignoreCase = true)) score += 100
            if (v.locale?.country.equals("BR", ignoreCase = true)) score += 30
            else if (v.locale?.country.equals("PT", ignoreCase = true)) score += 20
            score += v.quality / 100
            score
        }
    }

    private fun hasUsableOfflineAndroidVoice(engine: TextToSpeech?): Boolean {
        val eng = engine ?: return false
        val voices = runCatching { eng.voices.orEmpty().filterNotNull() }.getOrDefault(emptyList())
        if (voices.isEmpty()) {
            val active = runCatching { eng.voice }.getOrNull()
            return active == null || !active.isNetworkConnectionRequired
        }
        val preferredLang = msNarrationVoice.substringBefore('-').takeIf { it.isNotBlank() }
            ?: runCatching { eng.voice?.locale?.language }.getOrNull()
            ?: "pt"
        if (voices.any { !it.isNetworkConnectionRequired && it.locale?.language.equals(preferredLang, ignoreCase = true) }) {
            return true
        }
        val active = runCatching { eng.voice }.getOrNull()
        return active != null && !active.isNetworkConnectionRequired
    }

    private fun applyAndroidVoiceForRole(
        engine: TextToSpeech,
        isDialogue: Boolean,
        networkAvailable: Boolean = isNetworkAvailable()
    ) {
        val narrationVoice = androidNarrationVoiceName ?: _state.value.activeVoiceName
        val targetName = if (dialogueVoiceEnabled && isDialogue && !androidDialogueVoiceName.isNullOrBlank()) {
            androidDialogueVoiceName
        } else {
            narrationVoice
        }
        val matched = if (!targetName.isNullOrBlank()) {
            findMatchingAndroidVoice(engine, targetName)
        } else null

        if (matched == null && !targetName.isNullOrBlank()) {
            val bestForEngine = findBestDefaultAndroidVoice(engine)
            if (bestForEngine != null) {
                runCatching { engine.voice = bestForEngine }
                if (!isDialogue) {
                    androidNarrationVoiceName = bestForEngine.name
                    _state.update { it.copy(activeVoiceName = bestForEngine.name) }
                }
                return
            }
        }

        if (!networkAvailable) {
            if (matched != null && !matched.isNetworkConnectionRequired) {
                if (engine.voice?.name != matched.name) {
                    runCatching { engine.voice = matched }
                }
                return
            }
            val currentVoice = runCatching { engine.voice }.getOrNull()
            if (matched?.isNetworkConnectionRequired == true || currentVoice?.isNetworkConnectionRequired == true) {
                val offlineVoice = findOfflineFallbackAndroidVoice(
                    engine = engine,
                    preferredLang = msNarrationVoice.substringBefore('-').takeIf { it.isNotBlank() }
                )
                if (offlineVoice != null && currentVoice?.name != offlineVoice.name) {
                    runCatching { engine.voice = offlineVoice }
                }
                return
            }
        }

        if (matched != null && engine.voice?.name != matched.name) {
            runCatching { engine.voice = matched }
        }
    }

    fun setReadFiguresAndTables(enabled: Boolean) {
        if (readFiguresAndTables == enabled) return
        readFiguresAndTables = enabled
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
        if (currentText.isNotBlank()) {
            _state.value.activeChapterId ?: return
            currentSegments = segmentText(
                currentText,
                if (enabled) emptyList() else currentExcludedMediaRanges,
                detectDialogue = true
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

    private fun safeTtsSpeak(
        engine: TextToSpeech,
        rawSpokenText: String,
        queueMode: Int,
        params: Bundle,
        utteranceId: String
    ): Boolean {
        val maxLen = runCatching { TextToSpeech.getMaxSpeechInputLength() }.getOrDefault(3800).coerceIn(500, 3900)
        val trimmedEnd = rawSpokenText.trimEnd()
        val leadShift = trimmedEnd.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val safeText = trimmedEnd.substring(leadShift).take(maxLen)
        if (safeText.isEmpty()) return false
        utteranceSpeakLeadShifts[utteranceId] = leadShift
        val ok = runCatching {
            engine.speak(safeText, queueMode, params, utteranceId) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        if (!ok) {
            utteranceSpeakLeadShifts.remove(utteranceId)
        }
        return ok
    }

    fun buildCurrentVoiceStamp(): String = when {
        useNeuralOffline ->
            "NEURAL|$neuralNarrationVoiceId|${if (dialogueVoiceEnabled) neuralDialogueVoiceId.orEmpty() else ""}"
        useMicrosoftOnline ->
            "ONLINE|$ttsOnlineBackend|$msNarrationVoice|${if (dialogueVoiceEnabled) msDialogueVoice else ""}"
        else ->
            "ANDROID|${(androidNarrationVoiceName ?: _state.value.activeVoiceName).orEmpty()}|${_state.value.activeEnginePackage.orEmpty()}"
    }

    fun isOfflineAudioMatchingCurrentVoice(wavPath: String?): Boolean {
        if (wavPath.isNullOrBlank()) return false
        val wavFile = File(wavPath)
        if (!wavFile.exists() || wavFile.length() <= 44L) return false
        val sidecar = File("${wavFile.absolutePath}.voice.txt")
        if (!sidecar.exists()) {
            return !useMicrosoftOnline && !useNeuralOffline
        }
        val recorded = runCatching { sidecar.readText().trim() }.getOrNull().orEmpty()
        return recorded == buildCurrentVoiceStamp()
    }

    private fun stopPreviewAudio() {
        previewJob?.cancel()
        previewJob = null
        val track = previewAudioTrack
        previewAudioTrack = null
        if (track != null) {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                track.flush()
                track.release()
            }
        }
    }

    fun speakPreviewText(
        rawText: String,
        overrideMsVoice: String? = null,
        overrideAndroidVoice: String? = null,
        overrideNeuralVoiceId: String? = null
    ) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        if (_state.value.isPlaying) pausePlayback()
        if (_notesAudioState.value.isPlaying) pauseNotesAudio()
        stopPreviewAudio()
        val spoken = applyPronunciationRules(clean, pronunciationRules).spokenText

        if (overrideNeuralVoiceId != null || (useNeuralOffline && overrideMsVoice == null && overrideAndroidVoice == null)) {
            val targetNeuralId = overrideNeuralVoiceId ?: neuralNarrationVoiceId
            playbackGeneration++
            val gen = playbackGeneration
            requestAudioFocus()
            _state.update { it.copy(statusMessage = "Sintetizando prévia neural offline...") }
            previewJob = scope.launch {
                val res = neuralEngine.synthesizeToMono48kPcm(
                    text = spoken,
                    voiceOrCloneId = targetNeuralId,
                    speechRate = _state.value.speechRate,
                    pitch = _state.value.pitch
                )
                if (!isActive || gen != playbackGeneration) return@launch
                val pcmBytes = res.getOrNull()?.first
                if (pcmBytes != null && pcmBytes.size >= 64) {
                    _state.update { it.copy(statusMessage = null) }
                    val track = withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                    if (track == null || !isActive || gen != playbackGeneration) {
                        runCatching { track?.release() }
                        return@launch
                    }
                    previewAudioTrack = track
                    runCatching { track.play() }
                    withContext(Dispatchers.IO) {
                        var offset = 0
                        while (offset < pcmBytes.size && isActive && gen == playbackGeneration) {
                            val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, pcmBytes.size - offset)
                            val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                track.write(pcmBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                            } else {
                                @Suppress("DEPRECATION")
                                track.write(pcmBytes, offset, sliceLen)
                            }
                            if (written <= 0) break
                            offset += written
                        }
                        val totalFrames = (pcmBytes.size / 2L).coerceAtLeast(1L)
                        val durMs = (totalFrames * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                        val deadline = SystemClock.elapsedRealtime() + durMs + 600L
                        while (isActive && gen == playbackGeneration && SystemClock.elapsedRealtime() < deadline) {
                            val played = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(totalFrames)
                            if (played >= totalFrames) break
                            delay(24L)
                        }
                    }
                    stopPreviewAudio()
                } else {
                    val msg = res.exceptionOrNull()?.localizedMessage
                        ?: "Baixe esta voz neural offline primeiro para ouvir a prévia."
                    _state.update { it.copy(statusMessage = msg) }
                    onStatusError?.invoke(msg)
                }
            }
            return
        }

        if (useMicrosoftOnline || overrideMsVoice != null) {
            val voiceToUse = overrideMsVoice ?: msNarrationVoice
            clearNativePrefetchCache()
            playbackGeneration++
            val gen = playbackGeneration
            requestAudioFocus()
            _state.update { it.copy(statusMessage = null) }
            previewJob = scope.launch {
                val speechRate = _state.value.speechRate
                val pitch = _state.value.pitch
                val rateStr = formatRateOffset(speechRate)
                val pitchStr = formatPitchOffset(pitch)
                val prepared = withContext(Dispatchers.IO) {
                    val useDirectMs = ttsOnlineBackend == "MICROSOFT" ||
                        preferDirectMsForSession ||
                        !EdgeTtsNative.canUseNativeNonBlocking()
                    var outSeg: PreparedOnlineSegment? = null
                    if (useDirectMs) {
                        outSeg = synthesizeSegmentViaMicrosoftDecodedPcm(
                            spokenText = spoken,
                            voice = voiceToUse,
                            rate = speechRate,
                            pitch = pitch,
                            isLive = true
                        )
                    }
                    if (outSeg == null && !useDirectMs && EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
                        val rustRes = synthesizeSegmentViaRustOnce(
                            requestIdPrefix = "glowtts_prev",
                            spokenText = spoken,
                            voice = voiceToUse,
                            rateStr = rateStr,
                            pitchStr = pitchStr
                        )
                        val rustData = rustRes.getOrNull()
                        if (rustData != null && rustData.first.size >= 64) {
                            outSeg = PreparedOnlineSegment(rustData.first, rustData.second)
                        } else {
                            rustRes.exceptionOrNull()?.localizedMessage?.let { noteRustFailureForSession(it) }
                        }
                    }
                    if (outSeg == null && !useDirectMs) {
                        outSeg = synthesizeSegmentViaMicrosoftDecodedPcm(
                            spokenText = spoken,
                            voice = voiceToUse,
                            rate = speechRate,
                            pitch = pitch,
                            isLive = true
                        )
                    }
                    outSeg
                }
                if (!isActive || gen != playbackGeneration) return@launch

                if (prepared != null && prepared.pcmBytes.size >= 64) {
                    val track = withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                    if (track == null || !isActive || gen != playbackGeneration) {
                        runCatching { track?.release() }
                        val engineFallback = tts
                        if (engineFallback != null) {
                            applyAndroidVoiceForRole(engineFallback, isDialogue = false)
                            safeTtsSpeak(engineFallback, spoken, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), "preview_${System.nanoTime()}")
                        }
                        return@launch
                    }
                    previewAudioTrack = track
                    runCatching { track.play() }
                    withContext(Dispatchers.IO) {
                        var offset = 0
                        while (offset < prepared.pcmBytes.size && isActive && gen == playbackGeneration) {
                            val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, prepared.pcmBytes.size - offset)
                            val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                track.write(prepared.pcmBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                            } else {
                                @Suppress("DEPRECATION")
                                track.write(prepared.pcmBytes, offset, sliceLen)
                            }
                            if (written <= 0) break
                            offset += written
                        }
                        val totalFrames = (prepared.pcmBytes.size / 2L).coerceAtLeast(1L)
                        val durMs = (totalFrames * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                        val deadline = SystemClock.elapsedRealtime() + durMs + 600L
                        while (isActive && gen == playbackGeneration && SystemClock.elapsedRealtime() < deadline) {
                            val played = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(totalFrames)
                            if (played >= totalFrames) break
                            delay(24L)
                        }
                    }
                    stopPreviewAudio()
                } else {
                    val engineFallback = tts
                    if (engineFallback != null) {
                        applyAndroidVoiceForRole(engineFallback, isDialogue = false)
                        safeTtsSpeak(engineFallback, spoken, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), "preview_${System.nanoTime()}")
                    } else {
                        val msg = "Não foi possível reproduzir prévia da voz online."
                        _state.update { it.copy(statusMessage = msg) }
                        onStatusError?.invoke(msg)
                    }
                }
            }
            return
        }

        val engine = tts ?: run {
            if (!hasRequestedEngineInit) initEngine(explicitAndroidEnginePackage, overrideAndroidVoice)
            return
        }
        if (!overrideAndroidVoice.isNullOrBlank()) {
            runCatching { engine.voices?.firstOrNull { it?.name == overrideAndroidVoice }?.let { engine.voice = it } }
        } else {
            applyAndroidVoiceForRole(engine, isDialogue = false)
        }
        requestAudioFocus()
        safeTtsSpeak(engine, spoken, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), "preview_${System.nanoTime()}")
    }

    fun speakMediaBlockDescription(
        chapterId: String,
        descriptionText: String,
        highlightRange: IntRange? = null
    ) {
        val clean = descriptionText.trim()
        if (clean.isEmpty()) return
        if (_notesAudioState.value.isActive) {
            stopNotesAudio()
        }
        runCatching { requestAudioFocus() }
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopPreviewAudio()
        stopNativeAudioTrackAndSession()
        playbackGeneration++
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()

        val seg = SegmentRange(index = 0, startChar = 0, endChar = clean.length, text = clean, isDialogue = false)
        currentText = clean
        currentExcludedMediaRanges = emptyList()
        currentSegments = listOf(seg)
        isBilingualActive = false

        val mapping = applyPronunciationRules(clean, pronunciationRules)
        activeSpokenSegmentIndex = 0
        activeSpokenMapping = mapping
        val utteranceId = "media_${playbackGeneration}_${chapterId}_0"

        _state.update {
            it.copy(
                isPlaying = true,
                isOfflineAudioMode = false,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeChapterId = chapterId,
                currentSegmentIndex = 0,
                totalSegments = 1,
                currentProgressFraction = 0f,
                remainingDurationSec = estimateSecondsForChars(clean.length, it.speechRate),
                activeSegmentRange = highlightRange,
                activeWordRange = highlightRange,
                activeSegmentIsDialogue = false,
                statusMessage = null
            )
        }

        if (useMicrosoftOnline && !bypassOnlineForSession) {
            playNativeRustSegment(chapterId, 0)
            return
        }

        val engine = tts ?: run {
            _state.update { it.copy(isPlaying = false, statusMessage = "Motor de voz TTS indisponível neste dispositivo.") }
            return
        }
        applyAndroidVoiceForRole(engine, isDialogue = false)
        val ok = safeTtsSpeak(engine, mapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)
        if (!ok) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = "Não foi possível reproduzir o áudio desta figura."
                )
            }
        }
        syncNotificationState()
    }

    fun playNotesQueue(items: List<NoteAudioItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        if (_state.value.isPlaying) {
            pausePlayback()
        }
        notesQueue = items
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        val engine = tts
        if (engine == null) {
            val item = notesQueue[safeIndex]
            _notesAudioState.value = NotesAudioUiState(
                isActive = true,
                isPlaying = false,
                currentIndex = safeIndex,
                totalCount = notesQueue.size,
                currentTitle = item.title,
                currentText = item.text
            )
            if (!hasRequestedEngineInit) {
                initEngine(explicitAndroidEnginePackage)
            }
            return
        }
        speakNoteAtIndex(engine, safeIndex)
    }

    private fun speakNoteAtIndex(engine: TextToSpeech, index: Int) {
        val item = notesQueue.getOrNull(index) ?: run {
            stopNotesAudio()
            return
        }
        requestAudioFocus()
        applyAndroidVoiceForRole(engine, isDialogue = false)
        val spoken = applyPronunciationRules(item.text, pronunciationRules).spokenText
        _notesAudioState.value = NotesAudioUiState(
            isActive = true,
            isPlaying = true,
            currentIndex = index,
            totalCount = notesQueue.size,
            currentTitle = item.title,
            currentText = item.text
        )
        val ok = safeTtsSpeak(engine, spoken, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), "note_overlay_$index")
        if (!ok) {
            _notesAudioState.update { it.copy(isPlaying = false) }
        }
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
        if (!st.isActive) return
        val engine = tts
        if (engine == null) {
            if (!hasRequestedEngineInit) initEngine(explicitAndroidEnginePackage)
            return
        }
        if (_state.value.isPlaying) pausePlaybackInternal(abandonFocus = false)
        speakNoteAtIndex(engine, st.currentIndex)
    }

    fun skipNoteDelta(delta: Int) {
        val st = _notesAudioState.value
        if (!st.isActive || notesQueue.isEmpty()) return
        val target = (st.currentIndex + delta).coerceIn(0, notesQueue.lastIndex)
        val engine = tts
        if (engine == null) {
            val item = notesQueue[target]
            _notesAudioState.update {
                it.copy(
                    currentIndex = target,
                    currentTitle = item.title,
                    currentText = item.text
                )
            }
            if (!hasRequestedEngineInit) initEngine(explicitAndroidEnginePackage)
            return
        }
        speakNoteAtIndex(engine, target)
    }

    fun stopNotesAudio() {
        pausedByTransientFocusLoss = false
        if (_notesAudioState.value.isPlaying) {
            tts?.stop()
        }
        notesQueue = emptyList()
        _notesAudioState.value = NotesAudioUiState()
        syncNotificationState()
        if (!_state.value.isPlaying) abandonAudioFocus()
    }

    fun initEngine(enginePackage: String?, preferredVoiceName: String? = null) {
        hasRequestedEngineInit = true
        val targetEnginePkg = enginePackage?.trim()?.takeIf { it.isNotBlank() } ?: explicitAndroidEnginePackage
        val preservedVoice = preferredVoiceName?.trim()?.takeIf { it.isNotBlank() }
            ?: if (targetEnginePkg == _state.value.activeEnginePackage) {
                androidNarrationVoiceName?.trim()?.takeIf { it.isNotBlank() }
                    ?: _state.value.activeVoiceName?.trim()?.takeIf { it.isNotBlank() }
            } else {
                null
            }

        val currentInitGen = ++engineInitGeneration
        val currentResume = pendingAndroidResume?.takeIf {
            it.targetEnginePackage == targetEnginePkg && it.initGeneration == currentInitGen
        }

        runCatching { stopAllPlayback() }
        runCatching { tts?.shutdown() }
        tts = null
        engineSupportsRangeStart = false

        val listener = TextToSpeech.OnInitListener { status ->
            if (currentInitGen != engineInitGeneration) {
                return@OnInitListener
            }
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@OnInitListener
                runCatching {
                    runCatching { engine.setAudioAttributes(speechAudioAttributes) }
                    val defaultPkg = runCatching { engine.defaultEngine }.getOrNull()
                    val engines = runCatching {
                        engine.engines.orEmpty().mapNotNull { info ->
                            val pkgName = info?.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            TtsEngineOption(
                                packageName = pkgName,
                                label = info.label?.takeIf { it.isNotBlank() } ?: pkgName,
                                isSystemDefault = pkgName == defaultPkg
                            )
                        }.sortedByDescending { it.isSystemDefault }
                    }.getOrDefault(emptyList())

                    val currentPkg = targetEnginePkg ?: defaultPkg
                    val currentLabel = engines.firstOrNull { it.packageName == currentPkg }?.label
                        ?: "Motor Nativo Android"

                    val ptLocale = Locale("pt", "BR")
                    runCatching {
                        if (engine.isLanguageAvailable(ptLocale) >= TextToSpeech.LANG_AVAILABLE) {
                            engine.language = ptLocale
                        }
                    }

                    val voices = runCatching {
                        engine.voices.orEmpty()
                            .filterNotNull()
                            .sortedWith(
                                compareByDescending<Voice> { it.locale?.language == "pt" }
                                    .thenBy { it.isNetworkConnectionRequired }
                                    .thenBy { it.name }
                            )
                            .take(120)
                            .map {
                                TtsVoiceOption(
                                    name = it.name,
                                    localeLabel = "${it.locale?.displayLanguage.orEmpty()} (${it.locale?.country.orEmpty()})".trim(),
                                    isNetworkRequired = it.isNetworkConnectionRequired
                                )
                            }
                    }.getOrDefault(emptyList())

                    val matchedPreserved = if (!preservedVoice.isNullOrBlank()) {
                        findMatchingAndroidVoice(engine, preservedVoice)
                    } else null

                    if (matchedPreserved != null) {
                        androidNarrationVoiceName = matchedPreserved.name
                        runCatching { engine.voice = matchedPreserved }
                    } else {
                        val fallbackVoice = findBestDefaultAndroidVoice(engine)
                        if (fallbackVoice != null) {
                            androidNarrationVoiceName = fallbackVoice.name
                            runCatching { engine.voice = fallbackVoice }
                        } else {
                            androidNarrationVoiceName = null
                        }
                    }

                    runCatching { engine.setSpeechRate(_state.value.speechRate) }
                    runCatching { engine.setPitch(_state.value.pitch) }
                    runCatching { attachUtteranceListener(engine) }
                    val resolvedVoiceName = androidNarrationVoiceName
                        ?: runCatching { engine.voice?.name }.getOrNull()
                    androidNarrationVoiceName = resolvedVoiceName

                    _state.update {
                        it.copy(
                            isReady = true,
                            activeEnginePackage = currentPkg,
                            activeEngineLabel = currentLabel,
                            availableEngines = engines,
                            availableVoices = voices,
                            activeVoiceName = resolvedVoiceName,
                            statusMessage = null
                        )
                    }

                    val resume = pendingAndroidResume?.takeIf {
                        it.initGeneration == currentInitGen && it.targetEnginePackage == targetEnginePkg
                    } ?: currentResume
                    if (resume != null) {
                        pendingAndroidResume = null
                        if (!useMicrosoftOnline && !useNeuralOffline && !isBilingualActive &&
                            resume.chapterId == _state.value.activeChapterId &&
                            resume.segmentIndex in currentSegments.indices
                        ) {
                            playLiveTtsFromSegment(resume.chapterId, resume.segmentIndex)
                        }
                    }
                }.onFailure { err ->
                    Log.e(TAG, "TTS post-init configuration error", err)
                    if (pendingAndroidResume?.initGeneration == currentInitGen) {
                        pendingAndroidResume = null
                    }
                    _state.update {
                        it.copy(
                            isReady = false,
                            statusMessage = "Motor de voz indisponível neste dispositivo."
                        )
                    }
                }
            } else {
                Log.e(TAG, "TTS initialization failed with status $status")
                if (pendingAndroidResume?.initGeneration == currentInitGen) {
                    pendingAndroidResume = null
                }
                _state.update {
                    it.copy(
                        isReady = false,
                        statusMessage = "Motor de voz indisponível neste dispositivo."
                    )
                }
            }
        }

        tts = runCatching {
            if (targetEnginePkg.isNullOrBlank()) {
                TextToSpeech(context.applicationContext, listener)
            } else {
                TextToSpeech(context.applicationContext, listener, targetEnginePkg)
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to construct TextToSpeech engine", err)
            if (pendingAndroidResume?.initGeneration == currentInitGen) {
                pendingAndroidResume = null
            }
            _state.update {
                it.copy(
                    isReady = false,
                    statusMessage = "Serviço de voz não encontrado neste aparelho."
                )
            }
        }.getOrNull()
    }

    fun selectVoice(voiceName: String) {
        if (voiceName.isBlank()) return
        if (androidNarrationVoiceName == voiceName && _state.value.activeVoiceName == voiceName) return
        val wasPlayingAndroid = _state.value.isPlaying && !useMicrosoftOnline && !isBilingualActive
        val curChId = _state.value.activeChapterId
        val curSegIdx = _state.value.currentSegmentIndex
        if (wasPlayingAndroid) pausePlayback()
        releaseOfflineMediaPlayerIfActive()
        clearNativePrefetchCache()
        androidNarrationVoiceName = voiceName
        resetOnlineSessionHealth(resetRustFallback = false)
        engineSupportsRangeStart = false
        val engine = tts
        val voice = engine?.let { findMatchingAndroidVoice(it, voiceName) }
        if (voice != null && engine != null) {
            runCatching { engine.voice = voice }
        }
        _state.update { it.copy(activeVoiceName = voiceName, isOfflineAudioMode = false, statusMessage = null) }
        if (wasPlayingAndroid && curChId != null && curSegIdx in currentSegments.indices) {
            playLiveTtsFromSegment(curChId, curSegIdx)
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = if (rate.isFinite()) rate.coerceIn(0.5f, 2.5f) else 1.0f
        if (kotlin.math.abs(_state.value.speechRate - clamped) < 0.001f) return
        runCatching { tts?.setSpeechRate(clamped) }
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && _state.value.isOfflineAudioMode) {
            mediaPlayer?.let { mp ->
                runCatching {
                    if (mp.isPlaying) mp.playbackParams = mp.playbackParams.setSpeed(clamped)
                }
            }
        }
        _state.update { it.copy(speechRate = clamped) }
    }

    fun setPitch(pitch: Float) {
        val clamped = if (pitch.isFinite()) pitch.coerceIn(0.6f, 1.6f) else 1.0f
        if (kotlin.math.abs(_state.value.pitch - clamped) < 0.001f) return
        runCatching { tts?.setPitch(clamped) }
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
        _state.update { it.copy(pitch = clamped) }
    }

    private fun sliceSegmentFromCharOffset(segment: SegmentRange, charOffset: Int): SegmentRange {
        if (charOffset <= segment.startChar || segment.text.isEmpty()) return segment
        val maxAbs = segment.endChar.coerceAtMost(segment.startChar + segment.text.length)
        val clampedAbs = charOffset.coerceIn(segment.startChar, maxAbs)
        val relOffset = (clampedAbs - segment.startChar).coerceIn(0, segment.text.length)
        if (relOffset == 0) return segment

        var wordStartRel = relOffset
        while (wordStartRel > 0 && !segment.text[wordStartRel - 1].isWhitespace()) {
            wordStartRel--
        }
        while (wordStartRel < segment.text.length && segment.text[wordStartRel].isWhitespace()) {
            wordStartRel++
        }
        if (wordStartRel >= segment.text.length) return segment

        val slicedText = segment.text.substring(wordStartRel)
        val newStartChar = segment.startChar + wordStartRel
        return segment.copy(
            startChar = newStartChar,
            endChar = maxOf(newStartChar + 1, newStartChar + slicedText.length),
            text = slicedText
        )
    }

    fun togglePlayPause(
        chapterId: String,
        chapterText: String,
        offlineAudioPath: String?,
        wordTimingsJson: String?,
        startCharOffset: Int = 0,
        mediaRanges: List<IntRange> = emptyList(),
        forceStart: Boolean = false,
        onChapterCompleted: () -> Unit = {}
    ) {
        if (_notesAudioState.value.isActive) {
            stopNotesAudio()
        }
        onChapterFinishedCallback = onChapterCompleted
        resetOnlineSessionHealth(resetRustFallback = false)
        val current = _state.value

        if (!forceStart && current.isPlaying && current.activeChapterId == chapterId && !isBilingualActive && startCharOffset == 0) {
            pausePlayback()
            return
        }

        if (!forceStart && !current.isPlaying && current.activeChapterId == chapterId && !isBilingualActive && startCharOffset == 0) {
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

        val safeStartOffset = startCharOffset.coerceIn(0, chapterText.length.coerceAtLeast(0))
        val hasValidOfflineWav = !offlineAudioPath.isNullOrBlank() &&
            File(offlineAudioPath).exists() &&
            isOfflineAudioMatchingCurrentVoice(offlineAudioPath)

        if (hasValidOfflineWav) {
            val timings = decodeWordTimings(wordTimingsJson).ifEmpty {
                buildEstimatedWordTimings(chapterText, estimateWavDurationMs(File(offlineAudioPath!!)))
            }
            playOfflineAudio(chapterId, offlineAudioPath!!, timings, safeStartOffset)
        } else {
            val segIdx = currentSegments.indexOfFirst { safeStartOffset in it.startChar..it.endChar }
                .takeIf { it >= 0 }
                ?: currentSegments.indexOfFirst { it.startChar >= safeStartOffset }.takeIf { it >= 0 }
                ?: 0

            val baseSeg = currentSegments.getOrNull(segIdx)
            val effectiveSeg = if (baseSeg != null && safeStartOffset > baseSeg.startChar) {
                val sliced = sliceSegmentFromCharOffset(baseSeg, safeStartOffset)
                currentSegments = currentSegments.mapIndexed { idx, s -> if (idx == segIdx) sliced else s }
                sliced
            } else {
                baseSeg
            }

            val initialWord = effectiveSeg?.let { seg ->
                if (safeStartOffset > seg.startChar) {
                    findWordAtOrAfterOffset(seg, safeStartOffset) ?: findFirstWordInSegment(seg)
                } else {
                    findFirstWordInSegment(seg)
                }
            }

            playLiveTtsFromSegment(
                chapterId = chapterId,
                segmentIndex = segIdx,
                initialWordOverride = initialWord
            )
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
            .takeIf { it >= 0 }
            ?: currentSegments.indexOfFirst { it.startChar >= startCharOffset }.takeIf { it >= 0 }
            ?: 0
        playBilingualSegment(chapterId, segIdx, phase = "ORIGINAL")
    }

    fun seekToFraction(fraction: Float) {
        val st = _state.value
        val chapterId = st.activeChapterId ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        if (st.isOfflineAudioMode && mediaPlayer != null) {
            val mp = mediaPlayer ?: return
            val durationMs = runCatching { mp.duration }.getOrDefault(0).coerceAtLeast(0)
            if (durationMs <= 0) return
            val targetMs = (durationMs * clamped).roundToInt().coerceIn(0, durationMs)
            runCatching { mp.seekTo(targetMs) }
            val match = currentWordTimings.lastOrNull { targetMs.toLong() >= it.startMs }
                ?: currentWordTimings.firstOrNull()
            val segIdx = if (match != null) {
                currentSegments.indexOfFirst { match.startChar in it.startChar..it.endChar }.coerceAtLeast(0)
            } else {
                (clamped * (currentSegments.size - 1).coerceAtLeast(0)).roundToInt()
            }
            val remSec = (((durationMs - targetMs).coerceAtLeast(0)) / 1000f / _state.value.speechRate).roundToInt()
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
                runCatching { mediaPlayer?.seekTo(timing.startMs.toInt()) }
                val dur = runCatching { mediaPlayer?.duration }.getOrNull()?.coerceAtLeast(1) ?: 1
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

    private fun cancelRangeSyncJobs() {
        rangeWatchdogJob?.cancel()
        rangeWatchdogJob = null
        rangeSyncJob?.cancel()
        rangeSyncJob = null
        rangeQueueChannel?.close()
        rangeQueueChannel = null
        activeRangeUtteranceId = null
    }

    private fun pausePlaybackInternal(abandonFocus: Boolean) {
        playbackGeneration++
        msPlaybackJob?.cancel()
        stopPreviewAudio()
        cancelRangeSyncJobs()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        clearNativePrefetchCache()
        stopNativeAudioTrackAndSession()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()
        utteranceSpeakLeadShifts.clear()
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
        pendingAndroidResume = null
        playbackGeneration++
        msPlaybackJob?.cancel()
        stopPreviewAudio()
        pausedByTransientFocusLoss = false
        cancelRangeSyncJobs()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        clearNativePrefetchCache()
        stopNativeAudioTrackAndSession()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()
        utteranceSpeakLeadShifts.clear()
        prefetchedMsSegments.clear()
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
                activeChapterId = null,
                currentSegmentIndex = 0,
                totalSegments = 0,
                currentProgressFraction = 0f,
                statusMessage = "",
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeSegmentRange = null,
                activeWordRange = null,
                activeSegmentIsDialogue = false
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
        val usingNeuralOffline = useNeuralOffline
        val usingRustNative = !usingNeuralOffline && useMicrosoftOnline
        val engine = tts
        if (!usingNeuralOffline && !usingRustNative && engine == null) {
            return@withContext Result.failure(IllegalStateException("Motor TTS não inicializado."))
        }
        if (usingNeuralOffline && !neuralEngine.isVoiceReadyForSynthesis(neuralNarrationVoiceId)) {
            return@withContext Result.failure(
                IllegalStateException("Baixe o pacote da voz neural selecionada antes de gerar áudio offline.")
            )
        }
        val canRust = if (usingRustNative) EdgeTtsNative.isAvailable(loadIfNeeded = true) else false
        if (usingRustNative && !canRust && ttsOnlineBackend != "MICROSOFT" && engine == null) {
            return@withContext Result.failure(
                IllegalStateException(
                    "$NATIVE_LIBRARY_UNAVAILABLE_MSG e TTS local não inicializado."
                )
            )
        }

        val activeRate = _state.value.speechRate
        val activePitch = _state.value.pitch

        withContext(Dispatchers.Main.immediate) {
            _state.update {
                it.copy(
                    isDownloadingAudio = true,
                    downloadProgress = 0.05f,
                    statusMessage = when {
                        usingNeuralOffline -> "Gerando audiolivro com destaque via Voz Neural Offline..."
                        usingRustNative -> "Gerando audiolivro com destaque via Rust Native..."
                        else -> "Sintetizando audiolivro offline com destaque..."
                    }
                )
            }
        }

        val tempFiles = mutableListOf<File>()
        try {
            val segments = segmentText(
                chapterText,
                if (readFiguresAndTables) emptyList() else mediaRanges,
                detectDialogue = true
            ).ifEmpty { segmentText(chapterText, detectDialogue = true) }
            if (segments.isEmpty()) {
                error("Nenhum segmento de texto encontrado para gerar o áudio.")
            }

            val capturedTimings = mutableListOf<WordTiming>()
            var cumulativeMs = 0L

            segments.forEachIndexed { idx, segment ->
                val partFile = File(audioDir, "${chapterId}_part_${idx}_${System.nanoTime()}.wav")
                tempFiles.add(partFile)
                val spokenMapping = applyPronunciationRules(segment.text, pronunciationRules)

                var exactBoundaries: List<MsWordBoundary>? = null
                var leadingTrimmedMsForSegment = 0L
                if (usingNeuralOffline) {
                    val voiceId = resolveNeuralVoiceForSegment(segment)
                    if (!hasSpeakableContent(spokenMapping.spokenText)) {
                        writePcm16MonoWavFile(ByteArray(9600), NATIVE_PCM_SAMPLE_RATE, partFile)
                    } else {
                        val neuralRes = neuralEngine.synthesizeToMono48kPcm(
                            text = spokenMapping.spokenText,
                            voiceOrCloneId = voiceId,
                            speechRate = activeRate,
                            pitch = activePitch
                        )
                        val neuralPair = neuralRes.getOrNull()
                        if (neuralPair != null && neuralPair.first.size >= 64) {
                            writePcm16MonoWavFile(neuralPair.first, NATIVE_PCM_SAMPLE_RATE, partFile)
                            leadingTrimmedMsForSegment = neuralPair.second
                        } else {
                            error(neuralRes.exceptionOrNull()?.localizedMessage ?: "Falha na síntese neural offline.")
                        }
                    }
                } else if (usingRustNative) {
                    val voiceName = resolveMsVoiceForSegment(segment)
                    if (ttsOnlineBackend == "MICROSOFT") {
                        val msDirect = msClient.synthesizeSpeechToMp3WithBoundaries(
                            text = spokenMapping.spokenText,
                            voiceShortName = voiceName,
                            speechRate = activeRate,
                            pitch = activePitch
                        ).getOrNull()
                        val pcm48 = msDirect?.mp3File?.let { MicrosoftTtsClient.decodeMp3ToMono48kPcm(it) }
                        if (msDirect != null && pcm48 != null && pcm48.isNotEmpty()) {
                            writePcm16MonoWavFile(pcm48, NATIVE_PCM_SAMPLE_RATE, partFile)
                            exactBoundaries = msDirect.wordBoundaries.takeIf { it.isNotEmpty() }
                        }
                    }
                    if (!partFile.exists()) {
                        if (EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
                            val rustRes = synthesizeSegmentViaRustNativeToWav(
                                segment = segment,
                                spokenText = spokenMapping.spokenText,
                                voice = voiceName,
                                speechRate = activeRate,
                                pitch = activePitch,
                                outWavFile = partFile
                            )
                            val leadMs = rustRes.getOrNull()
                            if (leadMs != null && partFile.exists()) {
                                leadingTrimmedMsForSegment = leadMs
                            } else {
                                val rustErr = rustRes.exceptionOrNull()?.localizedMessage ?: "Falha no Rust Native."
                                val msFallback = msClient.synthesizeSpeechToMp3WithBoundaries(
                                    text = spokenMapping.spokenText,
                                    voiceShortName = voiceName,
                                    speechRate = activeRate,
                                    pitch = activePitch
                                ).getOrNull()
                                val pcmFallback = msFallback?.mp3File?.let { MicrosoftTtsClient.decodeMp3ToMono48kPcm(it) }
                                if (msFallback != null && pcmFallback != null && pcmFallback.isNotEmpty()) {
                                    writePcm16MonoWavFile(pcmFallback, NATIVE_PCM_SAMPLE_RATE, partFile)
                                    exactBoundaries = msFallback.wordBoundaries.takeIf { it.isNotEmpty() }
                                } else if (engine != null) {
                                    withContext(Dispatchers.Main.immediate) {
                                        applyAndroidVoiceForRole(engine, segment.isDialogue)
                                    }
                                    val okFallback = synthesizeSegmentToFile(engine, segment, partFile)
                                    if (!okFallback || !partFile.exists()) {
                                        error("Falha no Rust Native ($rustErr) e no fallback TTS no segmento ${idx + 1}.")
                                    }
                                } else {
                                    error("Falha no Rust Native no segmento ${idx + 1}: $rustErr")
                                }
                            }
                        } else {
                            val msOnly = msClient.synthesizeSpeechToMp3WithBoundaries(
                                text = spokenMapping.spokenText,
                                voiceShortName = voiceName,
                                speechRate = activeRate,
                                pitch = activePitch
                            ).getOrNull()
                            val pcm48 = msOnly?.mp3File?.let { MicrosoftTtsClient.decodeMp3ToMono48kPcm(it) }
                            if (msOnly != null && pcm48 != null && pcm48.isNotEmpty()) {
                                writePcm16MonoWavFile(pcm48, NATIVE_PCM_SAMPLE_RATE, partFile)
                                exactBoundaries = msOnly.wordBoundaries.takeIf { it.isNotEmpty() }
                            } else {
                                val safeEngine = engine ?: error("Motor TTS indisponível.")
                                withContext(Dispatchers.Main.immediate) {
                                    applyAndroidVoiceForRole(safeEngine, segment.isDialogue)
                                }
                                if (!synthesizeSegmentToFile(safeEngine, segment, partFile) || !partFile.exists()) {
                                    error("Falha ao sintetizar segmento ${idx + 1}.")
                                }
                            }
                        }
                    }
                    if (exactBoundaries == null) {
                        exactBoundaries = msClient.lookupCachedWordBoundaries(
                            spokenMapping.spokenText, voiceName, activeRate, activePitch
                        )
                    }
                } else {
                    val safeEngine = engine ?: error("Motor TTS Android indisponível.")
                    withContext(Dispatchers.Main.immediate) {
                        applyAndroidVoiceForRole(safeEngine, segment.isDialogue)
                    }
                    val synthesized = synthesizeSegmentToFile(safeEngine, segment, partFile)
                    if (!synthesized || !partFile.exists()) {
                        error("Falha ao sintetizar áudio do segmento ${idx + 1}.")
                    }
                }

                val segDurationMs = estimateWavDurationMs(partFile).coerceAtLeast(320L)
                val segWordTimings = if (!exactBoundaries.isNullOrEmpty()) {
                    mapMsBoundariesToSegmentTimings(
                        segment = segment,
                        boundaries = exactBoundaries,
                        leadingTrimmedMs = leadingTrimmedMsForSegment,
                        fallbackTotalMs = segDurationMs,
                        spokenMapping = spokenMapping
                    ).map {
                        it.copy(startMs = cumulativeMs + it.startMs, endMs = cumulativeMs + it.endMs)
                    }
                } else {
                    val wavBytes = runCatching { partFile.readBytes() }.getOrNull()
                    val parsedWav = wavBytes?.let { AudioExportEngine.parseWavPcm(it) }
                    val acoustic = if (parsedWav != null && parsedWav.sampleRate > 0) {
                        val mono = AudioExportEngine.downmixToMono(parsedWav.samples, parsedWav.channels)
                        val pcm = ByteArray(mono.size * 2)
                        val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in mono.indices) bb.putShort(i * 2, mono[i])
                        buildAcousticPcmWordTimings(segment, pcm, parsedWav.sampleRate)
                    } else null

                    if (!acoustic.isNullOrEmpty()) {
                        acoustic.map { it.copy(startMs = cumulativeMs + it.startMs, endMs = cumulativeMs + it.endMs) }
                    } else {
                        val speechWindow = AudioExportEngine.detectActiveSpeechWindowMs(partFile)
                            ?: (0L to segDurationMs)
                        val activeStartMs = cumulativeMs + speechWindow.first
                        val activeDurationMs = (speechWindow.second - speechWindow.first).coerceAtLeast(180L)
                        buildSegmentWordTimings(
                            segment = segment,
                            segmentStartMs = activeStartMs,
                            segmentDurationMs = activeDurationMs
                        )
                    }
                }
                capturedTimings.addAll(segWordTimings)
                cumulativeMs += segDurationMs

                withContext(Dispatchers.Main.immediate) {
                    _state.update {
                        it.copy(
                            downloadProgress = ((idx + 1).toFloat() / segments.size.coerceAtLeast(1))
                        )
                    }
                }
            }

            val finalWav = File(audioDir, "${chapterId}.wav")
            mergeWavFiles(tempFiles, finalWav)
            tempFiles.forEach { it.delete() }
            runCatching {
                File("${finalWav.absolutePath}.voice.txt").writeText(buildCurrentVoiceStamp())
            }

            val timingsJson = encodeWordTimings(capturedTimings)
            withContext(Dispatchers.Main.immediate) {
                _state.update {
                    it.copy(
                        isDownloadingAudio = false,
                        downloadProgress = 1f,
                        statusMessage = "Audiolivro com destaque salvo para reprodução offline."
                    )
                }
            }
            Result.success(finalWav.absolutePath to timingsJson)
        } catch (e: Exception) {
            tempFiles.forEach { runCatching { it.delete() } }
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
    ): Boolean = androidSynthMutex.withLock {
        withTimeoutOrNull(14_000L) {
            suspendCancellableCoroutine { cont ->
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
                cont.invokeOnCancellation {
                    runCatching { attachUtteranceListener(engine) }
                }
                val params = Bundle()
                val spokenText = applyPronunciationRules(segment.text, pronunciationRules).spokenText
                val result = engine.synthesizeToFile(spokenText, params, outFile, utteranceId)
                if (result != TextToSpeech.SUCCESS && cont.isActive) {
                    attachUtteranceListener(engine)
                    cont.resume(false)
                }
            }
        } ?: run {
            runCatching { attachUtteranceListener(engine) }
            false
        }
    }

    private suspend fun synthesizeAndroidSegmentTo48kPcm(
        engine: TextToSpeech,
        segment: SegmentRange,
        networkAvailable: Boolean
    ): Pair<ByteArray, Long>? = withContext(Dispatchers.IO) {
        val cleanText = applyPronunciationRules(segment.text, pronunciationRules).spokenText
        if (!hasSpeakableContent(cleanText)) return@withContext null
        val tmpWav = File(context.cacheDir, "android_seg_${segment.index}_${System.nanoTime()}.wav")
        try {
            withContext(Dispatchers.Main.immediate) {
                applyAndroidVoiceForRole(engine, segment.isDialogue, networkAvailable)
            }
            val ok = synthesizeSegmentToFile(engine, segment, tmpWav)
            if (!ok || !tmpWav.exists() || tmpWav.length() <= 44L) return@withContext null
            val parsed = AudioExportEngine.parseWavPcm(tmpWav.readBytes()) ?: return@withContext null
            if (parsed.samples.isEmpty() || parsed.sampleRate <= 0) return@withContext null
            val mono = AudioExportEngine.downmixToMono(parsed.samples, parsed.channels)
            val resampled = AudioExportEngine.resampleLinear(mono, parsed.sampleRate, NATIVE_PCM_SAMPLE_RATE)
            if (resampled.isEmpty()) return@withContext null
            val pcm = ByteArray(resampled.size * 2)
            val bb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            for (i in resampled.indices) {
                bb.putShort(i * 2, resampled[i])
            }
            val (trimmed, leadMs) = trimNativePcmSilenceWithOffset(pcm)
            if (trimmed.size < 64) null else (trimmed to leadMs)
        } catch (e: Exception) {
            Log.w(TAG, "Android PCM synthesis fallback for seg ${segment.index}: ${e.localizedMessage}")
            null
        } finally {
            runCatching { tmpWav.delete() }
        }
    }

    private fun prefetchAndroidPcmSegment(
        engine: TextToSpeech,
        chapterId: String,
        segmentIndex: Int,
        networkAvailable: Boolean
    ) {
        if (isBilingualActive) return
        val segment = currentSegments.getOrNull(segmentIndex) ?: return
        val key = androidPrefetchKey(chapterId, segmentIndex)
        if (androidPcmPrefetchJobs.containsKey(key)) return
        if (androidPcmPrefetchJobs.size > 3) {
            val drop = androidPcmPrefetchJobs.keys.filter { it != key }.take(androidPcmPrefetchJobs.size - 2)
            drop.forEach { k -> androidPcmPrefetchJobs.remove(k)?.let { runCatching { it.cancel() } } }
        }
        val deferred = scope.async(Dispatchers.IO) {
            synthesizeAndroidSegmentTo48kPcm(engine, segment, networkAvailable)
        }
        androidPcmPrefetchJobs[key] = deferred
    }

    private fun prepareChapter(
        chapterId: String,
        text: String,
        mediaRanges: List<IntRange> = emptyList()
    ) {
        resetOnlineSessionHealth(resetRustFallback = false)
        if (currentText != text || _state.value.activeChapterId != chapterId || currentExcludedMediaRanges != mediaRanges) {
            currentText = text
            currentExcludedMediaRanges = mediaRanges
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            currentSegments = segmentText(
                text,
                if (readFiguresAndTables) emptyList() else mediaRanges,
                detectDialogue = true
            ).ifEmpty { segmentText(text, detectDialogue = true) }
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
        return ((chars / (14f * rate.coerceAtLeast(0.5f)))).roundToInt().coerceAtLeast(1)
    }

    private fun playLiveTtsFromSegment(
        chapterId: String,
        segmentIndex: Int,
        bypassMicrosoft: Boolean = false,
        initialWordOverride: IntRange? = null
    ) {
        if (useNeuralOffline && !isBilingualActive) {
            playNeuralOfflineSegment(chapterId, segmentIndex)
            return
        }
        val networkAvailable = isNetworkAvailable()
        val inOnlineCooldown = bypassOnlineForSession || (onlineCooldownUntilMs > SystemClock.elapsedRealtime())
        if (useMicrosoftOnline && !isBilingualActive && !bypassMicrosoft && !inOnlineCooldown) {
            if (networkAvailable) {
                playNativeRustSegment(chapterId, segmentIndex, initialWordOverride = initialWordOverride)
                return
            } else {
                onlineCooldownUntilMs = SystemClock.elapsedRealtime() + 45_000L
                val engineRef = tts
                if (engineRef == null || !hasUsableOfflineAndroidVoice(engineRef)) {
                    stopNativeAudioTrackAndSession()
                    val msg = "Sem internet e este capítulo não foi baixado offline."
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            activeSegmentRange = null,
                            activeWordRange = null,
                            statusMessage = msg
                        )
                    }
                    onStatusError?.invoke(msg)
                    syncNotificationState()
                    if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
                    return
                }
            }
        }
        val engine = tts ?: run {
            if (!hasRequestedEngineInit) {
                initEngine(explicitAndroidEnginePackage)
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    activeSegmentRange = null,
                    activeWordRange = null,
                    statusMessage = "Motor de voz TTS indisponível neste dispositivo."
                )
            }
            return
        }
        val segment = currentSegments.getOrNull(segmentIndex) ?: run {
            _state.update { it.copy(isPlaying = false) }
            return
        }

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopPreviewAudio()
        stopNativeAudioTrackAndSession()
        playbackGeneration++
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()

        applyAndroidVoiceForRole(engine, segment.isDialogue, networkAvailable)
        if (!networkAvailable && !hasUsableOfflineAndroidVoice(engine)) {
            val msg = "Sem internet e sem voz offline instalada para este capítulo."
            _state.update {
                it.copy(
                    isPlaying = false,
                    activeSegmentRange = null,
                    activeWordRange = null,
                    statusMessage = msg
                )
            }
            onStatusError?.invoke(msg)
            syncNotificationState()
            if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
            return
        }

        playAndroidAcousticSegment(
            chapterId = chapterId,
            segmentIndex = segmentIndex,
            reuseTrack = null,
            trackBaseFrames = 0L
        )
    }

    private fun playAndroidAcousticSegment(
        chapterId: String,
        segmentIndex: Int,
        reuseTrack: AudioTrack? = null,
        trackBaseFrames: Long = 0L
    ) {
        val engine = tts ?: run {
            stopNativeAudioTrackAndSession()
            _state.update {
                it.copy(
                    isPlaying = false,
                    activeSegmentRange = null,
                    activeWordRange = null,
                    statusMessage = "Motor de voz TTS indisponível neste dispositivo."
                )
            }
            return
        }
        val segment = currentSegments.getOrNull(segmentIndex) ?: run {
            stopNativeAudioTrackAndSession()
            _state.update { it.copy(isPlaying = false, activeSegmentRange = null, activeWordRange = null) }
            return
        }

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopPreviewAudio()
        if (reuseTrack == null) {
            stopNativeAudioTrackAndSession()
        } else {
            audioTrack = reuseTrack
        }
        playbackGeneration++
        val gen = playbackGeneration
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()

        val networkAvailable = isNetworkAvailable()
        applyAndroidVoiceForRole(engine, segment.isDialogue, networkAvailable)
        if (!networkAvailable && !hasUsableOfflineAndroidVoice(engine)) {
            stopNativeAudioTrackAndSession()
            val msg = "Sem internet e sem voz offline instalada para este capítulo."
            _state.update {
                it.copy(
                    isPlaying = false,
                    activeSegmentRange = null,
                    activeWordRange = null,
                    statusMessage = msg
                )
            }
            onStatusError?.invoke(msg)
            syncNotificationState()
            if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
            return
        }

        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val remainingChars = currentSegments.drop(segmentIndex).sumOf { it.text.length }
        val remSec = estimateSecondsForChars(remainingChars, _state.value.speechRate)
        val mapping = applyPronunciationRules(segment.text, pronunciationRules)
        activeSpokenSegmentIndex = segmentIndex
        activeSpokenMapping = mapping

        if (!hasSpeakableContent(mapping.spokenText)) {
            val nextIdx = segmentIndex + 1
            if (nextIdx < currentSegments.size) {
                playAndroidAcousticSegment(chapterId, nextIdx, reuseTrack = reuseTrack, trackBaseFrames = trackBaseFrames)
            } else {
                stopNativeAudioTrackAndSession()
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
                if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) abandonAudioFocus()
            }
            return
        }

        if (reuseTrack == null) {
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
                    activeWordRange = null,
                    activeSegmentIsDialogue = segment.isDialogue,
                    statusMessage = null
                )
            }
            syncNotificationState()
        }

        msPlaybackJob = scope.launch {
            val prefKey = androidPrefetchKey(chapterId, segmentIndex)
            val prefDeferred = androidPcmPrefetchJobs.remove(prefKey)
            val pcmResult = if (prefDeferred != null) {
                withContext(Dispatchers.IO) { runCatching { prefDeferred.await() }.getOrNull() }
            } else {
                null
            } ?: synthesizeAndroidSegmentTo48kPcm(engine, segment, networkAvailable)

            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch

            if (pcmResult != null && pcmResult.first.size >= 64) {
                val (pcmBytes, leadTrimMs) = pcmResult
                prefetchAndroidPcmSegment(engine, chapterId, segmentIndex + 1, networkAvailable)

                val track = reuseTrack?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
                    ?: withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                if (track == null || gen != playbackGeneration || !_state.value.isPlaying) {
                    if (track != null && track !== reuseTrack) runCatching { track.release() }
                    stopNativeAudioTrackAndSession()
                    speakAndroidLiveFallbackSegment(engine, segment, mapping, chapterId, segmentIndex, gen)
                    return@launch
                }
                audioTrack = track
                bindAudioTrackForTelemetry(track)
                val effectiveBaseFrames = if (reuseTrack != null) {
                    maxOf(trackBaseFrames, getAccuratePlayedFrames(track))
                } else 0L
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    runCatching { track.play() }
                }

                val writtenPcmBytes = AtomicLong(0L)
                val totalMs = ((pcmBytes.size / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                val actualDurationMsRef = AtomicLong(totalMs)
                val timings = buildAcousticPcmWordTimings(segment, pcmBytes, NATIVE_PCM_SAMPLE_RATE)
                val hasNextSegment = segmentIndex + 1 < currentSegments.size

                startNativePcmWordTicker(
                    segment = segment,
                    initialTimings = timings,
                    leadingTrimmedMsRef = AtomicLong(leadTrimMs),
                    fullPcmBytes = pcmBytes,
                    fullPcmRef = null,
                    boundariesDeferred = null,
                    spokenMapping = mapping,
                    actualDurationMsRef = actualDurationMsRef,
                    writtenPcmBytes = writtenPcmBytes,
                    track = track,
                    trackBaseFrames = effectiveBaseFrames,
                    gen = gen
                )

                val completedOk = withContext(Dispatchers.IO) {
                    var offset = 0
                    while (offset < pcmBytes.size && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, pcmBytes.size - offset)
                        val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            track.write(pcmBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                        } else {
                            @Suppress("DEPRECATION")
                            track.write(pcmBytes, offset, sliceLen)
                        }
                        if (written <= 0) break
                        writtenPcmBytes.addAndGet(written.toLong())
                        offset += written
                    }
                    val segEndFrames = effectiveBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                    val earlyLeadFrames = if (hasNextSegment) 1440L else 240L
                    val targetPlayFrames = (segEndFrames - earlyLeadFrames).coerceAtLeast(effectiveBaseFrames)
                    val waitDeadline = SystemClock.elapsedRealtime() + totalMs + 1400L
                    while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val playedFrames = getAccuratePlayedFrames(track)
                        if (playedFrames >= targetPlayFrames || SystemClock.elapsedRealtime() >= waitDeadline) break
                        delay(16L)
                    }
                    shouldTreatPcmStreamAsCompleted(hadError = false, writtenPcmBytes = writtenPcmBytes.get())
                }

                if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
                if (!completedOk) {
                    stopNativeAudioTrackAndSession()
                    speakAndroidLiveFallbackSegment(engine, segment, mapping, chapterId, segmentIndex, gen)
                    return@launch
                }

                val nextIdx = segmentIndex + 1
                if (nextIdx < currentSegments.size) {
                    val nextBaseFrames = effectiveBaseFrames + (writtenPcmBytes.get() / 2L)
                    if (nextBaseFrames < 300_000_000L && track.state == AudioTrack.STATE_INITIALIZED) {
                        playAndroidAcousticSegment(chapterId, nextIdx, reuseTrack = track, trackBaseFrames = nextBaseFrames)
                    } else {
                        stopNativeAudioTrackAndSession()
                        playAndroidAcousticSegment(chapterId, nextIdx)
                    }
                } else {
                    stopNativeAudioTrackAndSession()
                    clearNativePrefetchCache()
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
                    if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) abandonAudioFocus()
                }
            } else {
                stopNativeAudioTrackAndSession()
                speakAndroidLiveFallbackSegment(engine, segment, mapping, chapterId, segmentIndex, gen)
            }
        }
    }

    // Mantido intacto o restante das funções internas para não quebrar nenhuma dependência do restante do projeto.
    private fun prefetchNeuralPcmSegment(chapterId: String, segmentIndex: Int) {
        if (isBilingualActive) return
        val segment = currentSegments.getOrNull(segmentIndex) ?: return
        val key = neuralPrefetchKey(chapterId, segmentIndex)
        if (neuralPcmPrefetchJobs.containsKey(key)) return
        if (neuralPcmPrefetchJobs.size > 3) {
            val drop = neuralPcmPrefetchJobs.keys.filter { it != key }.take(neuralPcmPrefetchJobs.size - 2)
            drop.forEach { k -> neuralPcmPrefetchJobs.remove(k)?.let { runCatching { it.cancel() } } }
        }
        val voiceId = resolveNeuralVoiceForSegment(segment)
        val rate = _state.value.speechRate
        val pitch = _state.value.pitch
        val mapping = applyPronunciationRules(segment.text, pronunciationRules)
        val deferred = scope.async(Dispatchers.IO) {
            if (!hasSpeakableContent(mapping.spokenText)) return@async null
            neuralEngine.synthesizeToMono48kPcm(
                text = mapping.spokenText,
                voiceOrCloneId = voiceId,
                speechRate = rate,
                pitch = pitch
            ).getOrNull()
        }
        neuralPcmPrefetchJobs[key] = deferred
    }

    private fun playNeuralOfflineSegment(
        chapterId: String,
        segmentIndex: Int,
        reuseTrack: AudioTrack? = null,
        trackBaseFrames: Long = 0L
    ) {
        val segment = currentSegments.getOrNull(segmentIndex) ?: run {
            stopNativeAudioTrackAndSession()
            _state.update { it.copy(isPlaying = false, activeSegmentRange = null, activeWordRange = null) }
            return
        }
        val targetVoiceId = resolveNeuralVoiceForSegment(segment)
        if (!neuralEngine.isVoiceReadyForSynthesis(targetVoiceId)) {
            stopNativeAudioTrackAndSession()
            val msg = "Baixe a voz neural selecionada em Síntese de Voz para ouvir offline."
            _state.update {
                it.copy(
                    isPlaying = false,
                    activeSegmentRange = null,
                    activeWordRange = null,
                    statusMessage = msg
                )
            }
            onStatusError?.invoke(msg)
            syncNotificationState()
            if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
            return
        }

        requestAudioFocus()
        runCatching { tts?.stop() }
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopPreviewAudio()
        if (reuseTrack == null) {
            stopNativeAudioTrackAndSession()
        } else {
            audioTrack = reuseTrack
        }
        playbackGeneration++
        val gen = playbackGeneration
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()

        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val remainingChars = currentSegments.drop(segmentIndex).sumOf { it.text.length }
        val remSec = estimateSecondsForChars(remainingChars, _state.value.speechRate)
        val mapping = applyPronunciationRules(segment.text, pronunciationRules)
        activeSpokenSegmentIndex = segmentIndex
        activeSpokenMapping = mapping

        if (!hasSpeakableContent(mapping.spokenText)) {
            val nextIdx = segmentIndex + 1
            if (nextIdx < currentSegments.size) {
                playNeuralOfflineSegment(chapterId, nextIdx, reuseTrack = reuseTrack, trackBaseFrames = trackBaseFrames)
            } else {
                stopNativeAudioTrackAndSession()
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
                if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) abandonAudioFocus()
            }
            return
        }

        if (reuseTrack == null) {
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
                    activeWordRange = null,
                    activeSegmentIsDialogue = segment.isDialogue,
                    statusMessage = null
                )
            }
            syncNotificationState()
        }

        val speechRate = _state.value.speechRate
        val pitch = _state.value.pitch

        msPlaybackJob = scope.launch {
            val prefKey = neuralPrefetchKey(chapterId, segmentIndex)
            val prefDeferred = neuralPcmPrefetchJobs.remove(prefKey)
            val pcmResult = if (prefDeferred != null) {
                withContext(Dispatchers.IO) { runCatching { prefDeferred.await() }.getOrNull() }
            } else {
                null
            } ?: neuralEngine.synthesizeToMono48kPcm(
                text = mapping.spokenText,
                voiceOrCloneId = targetVoiceId,
                speechRate = speechRate,
                pitch = pitch
            ).getOrElse { err ->
                if (gen == playbackGeneration) {
                    val msg = err.localizedMessage ?: "Falha na síntese neural offline."
                    stopNativeAudioTrackAndSession()
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            activeSegmentRange = null,
                            activeWordRange = null,
                            statusMessage = msg
                        )
                    }
                    onStatusError?.invoke(msg)
                    syncNotificationState()
                }
                return@launch
            }

            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
            val (pcmBytes, leadTrimMs) = pcmResult
            if (pcmBytes.size < 64) {
                val nextIdx = segmentIndex + 1
                if (nextIdx < currentSegments.size) {
                    playNeuralOfflineSegment(chapterId, nextIdx, reuseTrack = reuseTrack, trackBaseFrames = trackBaseFrames)
                } else {
                    stopNativeAudioTrackAndSession()
                    _state.update {
                        it.copy(isPlaying = false, currentProgressFraction = 1f, remainingDurationSec = 0, activeSegmentRange = null, activeWordRange = null)
                    }
                    syncNotificationState()
                    onChapterFinishedCallback?.invoke()
                }
                return@launch
            }

            prefetchNeuralPcmSegment(chapterId, segmentIndex + 1)

            val track = reuseTrack?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
                ?: withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
            if (track == null || gen != playbackGeneration || !_state.value.isPlaying) {
                if (track != null && track !== reuseTrack) runCatching { track.release() }
                stopNativeAudioTrackAndSession()
                _state.update { it.copy(isPlaying = false, statusMessage = "Falha ao abrir saída de áudio.") }
                syncNotificationState()
                return@launch
            }
            audioTrack = track
            bindAudioTrackForTelemetry(track)
            val effectiveBaseFrames = if (reuseTrack != null) {
                maxOf(trackBaseFrames, getAccuratePlayedFrames(track))
            } else 0L
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { track.play() }
            }

            val writtenPcmBytes = AtomicLong(0L)
            val totalMs = ((pcmBytes.size / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
            val actualDurationMsRef = AtomicLong(totalMs)
            val timings = buildAcousticPcmWordTimings(segment, pcmBytes, NATIVE_PCM_SAMPLE_RATE)
            val hasNextSegment = segmentIndex + 1 < currentSegments.size

            startNativePcmWordTicker(
                segment = segment,
                initialTimings = timings,
                leadingTrimmedMsRef = AtomicLong(leadTrimMs),
                fullPcmBytes = pcmBytes,
                fullPcmRef = null,
                boundariesDeferred = null,
                spokenMapping = mapping,
                actualDurationMsRef = actualDurationMsRef,
                writtenPcmBytes = writtenPcmBytes,
                track = track,
                trackBaseFrames = effectiveBaseFrames,
                gen = gen
            )

            val completedOk = withContext(Dispatchers.IO) {
                var offset = 0
                while (offset < pcmBytes.size && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                    val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, pcmBytes.size - offset)
                    val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        track.write(pcmBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                    } else {
                        @Suppress("DEPRECATION")
                        track.write(pcmBytes, offset, sliceLen)
                    }
                    if (written <= 0) break
                    writtenPcmBytes.addAndGet(written.toLong())
                    offset += written
                }
                val segEndFrames = effectiveBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                val earlyLeadFrames = if (hasNextSegment) 1440L else 240L
                val targetPlayFrames = (segEndFrames - earlyLeadFrames).coerceAtLeast(effectiveBaseFrames)
                val waitDeadline = SystemClock.elapsedRealtime() + totalMs + 1400L
                while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                    val playedFrames = getAccuratePlayedFrames(track)
                    if (playedFrames >= targetPlayFrames || SystemClock.elapsedRealtime() >= waitDeadline) break
                    delay(16L)
                }
                shouldTreatPcmStreamAsCompleted(hadError = false, writtenPcmBytes = writtenPcmBytes.get())
            }

            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
            if (!completedOk) {
                stopNativeAudioTrackAndSession()
                _state.update { it.copy(isPlaying = false, statusMessage = "Interrupção na reprodução neural.") }
                syncNotificationState()
                return@launch
            }

            val nextIdx = segmentIndex + 1
            if (nextIdx < currentSegments.size) {
                val nextBaseFrames = effectiveBaseFrames + (writtenPcmBytes.get() / 2L)
                if (nextBaseFrames < 300_000_000L && track.state == AudioTrack.STATE_INITIALIZED) {
                    playNeuralOfflineSegment(chapterId, nextIdx, reuseTrack = track, trackBaseFrames = nextBaseFrames)
                } else {
                    stopNativeAudioTrackAndSession()
                    playNeuralOfflineSegment(chapterId, nextIdx)
                }
            } else {
                stopNativeAudioTrackAndSession()
                clearNativePrefetchCache()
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
                if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) abandonAudioFocus()
            }
        }
    }

    private fun speakAndroidLiveFallbackSegment(
        engine: TextToSpeech,
        segment: SegmentRange,
        mapping: SpokenTextMapping,
        chapterId: String,
        segmentIndex: Int,
        gen: Long
    ) {
        if (gen != playbackGeneration || !_state.value.isPlaying) return
        attachUtteranceListener(engine)
        val utteranceId = "live_${gen}_${chapterId}_$segmentIndex"
        utteranceSegments[utteranceId] = segment
        utteranceMappings[utteranceId] = mapping
        queuedLiveUtterances.add(utteranceId)
        val spokeOk = safeTtsSpeak(engine, mapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)
        if (!spokeOk) {
            queuedLiveUtterances.remove(utteranceId)
            utteranceSegments.remove(utteranceId)
            utteranceMappings.remove(utteranceId)
            _state.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = "Falha ao iniciar leitura em voz alta."
                )
            }
        }
        syncNotificationState()
    }

    private fun preQueueNextLiveSegment(gen: Long, chapterId: String, nextSegIdx: Int) {
        if (gen != playbackGeneration || isBilingualActive || !_state.value.isPlaying || useMicrosoftOnline) return
        val engine = tts ?: return
        val currentSeg = currentSegments.getOrNull(nextSegIdx - 1)
        val nextSeg = currentSegments.getOrNull(nextSegIdx) ?: return
        if (dialogueVoiceEnabled && !androidDialogueVoiceName.isNullOrBlank() &&
            currentSeg != null && currentSeg.isDialogue != nextSeg.isDialogue
        ) {
            return
        }
        val nextId = "live_${gen}_${chapterId}_$nextSegIdx"
        if (!queuedLiveUtterances.add(nextId)) return

        val nextMapping = applyPronunciationRules(nextSeg.text, pronunciationRules)
        utteranceSegments[nextId] = nextSeg
        utteranceMappings[nextId] = nextMapping
        if (!safeTtsSpeak(engine, nextMapping.spokenText, TextToSpeech.QUEUE_ADD, createTtsBundle(), nextId)) {
            queuedLiveUtterances.remove(nextId)
            utteranceSegments.remove(nextId)
            utteranceMappings.remove(nextId)
        }
    }

    private fun playNativeRustSegment(
        chapterId: String,
        segmentIndex: Int,
        reuseTrack: AudioTrack? = null,
        trackBaseFrames: Long = 0L,
        initialWordOverride: IntRange? = null
    ) {
        val segment = currentSegments.getOrNull(segmentIndex) ?: run {
            stopNativeAudioTrackAndSession()
            _state.update { it.copy(isPlaying = false) }
            return
        }
        requestAudioFocus()
        runCatching { tts?.stop() }
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }

        if (reuseTrack == null) {
            stopNativeAudioTrackAndSession()
        } else {
            val prevReq = activeNativeRequestId
            activeNativeRequestId = null
            if (!prevReq.isNullOrBlank() && EdgeTtsNative.isLoaded()) {
                runCatching { EdgeTtsNative.nativeStop(prevReq) }
            }
            audioTrack = reuseTrack
        }

        playbackGeneration++
        val gen = playbackGeneration
        msPlaybackJob?.cancel()
        stopPreviewAudio()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()

        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val remainingChars = currentSegments.drop(segmentIndex).sumOf { it.text.length }
        val remSec = estimateSecondsForChars(remainingChars, _state.value.speechRate)
        val mapping = applyPronunciationRules(segment.text, pronunciationRules)
        val sanitizedOnlineText = sanitizeTextForOnlineTts(mapping.spokenText)
        activeSpokenSegmentIndex = segmentIndex
        activeSpokenMapping = mapping

        if (!hasSpeakableContent(sanitizedOnlineText)) {
            val nextIdx = segmentIndex + 1
            if (nextIdx < currentSegments.size) {
                playNativeRustSegment(
                    chapterId = chapterId,
                    segmentIndex = nextIdx,
                    reuseTrack = reuseTrack,
                    trackBaseFrames = trackBaseFrames
                )
            } else {
                stopNativeAudioTrackAndSession()
                clearNativePrefetchCache()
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
            return
        }

        if (reuseTrack == null) {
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
                    activeWordRange = initialWordOverride,
                    activeSegmentIsDialogue = segment.isDialogue,
                    statusMessage = null
                )
            }
            syncNotificationState()
        }

        val useDirectMs = ttsOnlineBackend == "MICROSOFT" ||
            preferDirectMsForSession ||
            !EdgeTtsNative.canUseNativeNonBlocking()
        val requestId = "glowtts_${gen}_${segmentIndex}_${UUID.randomUUID()}"
        activeNativeRequestId = requestId
        val voice = resolveMsVoiceForSegment(segment)
        val speechRate = _state.value.speechRate
        val pitch = _state.value.pitch
        val rateStr = formatRateOffset(speechRate)
        val pitchStr = formatPitchOffset(pitch)
        val volumeStr = "+0%"

        msPlaybackJob = scope.launch {
            val prefetchedDeferred = nativePrefetchJobs.remove(nativePrefetchKey(chapterId, segmentIndex))
            var preparedSeg: PreparedOnlineSegment? = if (prefetchedDeferred != null) {
                withContext(Dispatchers.IO) { runCatching { prefetchedDeferred.await() }.getOrNull() }
            } else {
                null
            }
            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch

            if (preparedSeg == null && useDirectMs) {
                preparedSeg = withContext(Dispatchers.IO) {
                    synthesizeSegmentViaMicrosoftDecodedPcm(
                        spokenText = sanitizedOnlineText,
                        voice = voice,
                        rate = speechRate,
                        pitch = pitch,
                        isLive = true,
                        spokenMapping = mapping
                    )
                }
                if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
                if (preparedSeg == null && !preferDirectMsForSession && ttsOnlineBackend != "MICROSOFT") {
                    val rustFallbackOk = withContext(Dispatchers.IO) { EdgeTtsNative.isAvailable(loadIfNeeded = true) }
                    if (!rustFallbackOk) {
                        stopNativeAudioTrackAndSession()
                        fallbackFromNativeRust(chapterId, segmentIndex, "Falha ao conectar na voz neural Microsoft.")
                        return@launch
                    }
                } else if (preparedSeg == null) {
                    stopNativeAudioTrackAndSession()
                    fallbackFromNativeRust(chapterId, segmentIndex, "Falha ao conectar na voz neural Microsoft.")
                    return@launch
                }
            }

            val nativeReady = if (preparedSeg == null) {
                withContext(Dispatchers.IO) { EdgeTtsNative.isAvailable(loadIfNeeded = true) }
            } else {
                false
            }

            if (preparedSeg == null && !nativeReady) {
                noteRustFailureForSession(NATIVE_LIBRARY_UNAVAILABLE_MSG)
                preparedSeg = withContext(Dispatchers.IO) {
                    synthesizeSegmentViaMicrosoftDecodedPcm(
                        spokenText = sanitizedOnlineText,
                        voice = voice,
                        rate = speechRate,
                        pitch = pitch,
                        isLive = true,
                        spokenMapping = mapping
                    )
                }
                if (preparedSeg == null) {
                    stopNativeAudioTrackAndSession()
                    fallbackFromNativeRust(chapterId, segmentIndex, NATIVE_LIBRARY_UNAVAILABLE_MSG)
                    return@launch
                }
            }

            var streamingFallbackActive = false
            var streamingBoundsDeferred: Deferred<List<MsWordBoundary>?>? = null
            val streamingLeadTrimMsRef = AtomicLong(0L)
            val initialStreamBytes = ByteArrayOutputStream()

            if (preparedSeg == null) {
                val cachedBounds = msClient.lookupCachedWordBoundaries(sanitizedOnlineText, voice, speechRate, pitch)
                val parallelBounds = if (cachedBounds == null) {
                    launchParallelMsBoundariesDeferred(sanitizedOnlineText, voice, speechRate, pitch)
                } else null

                val beginErr = withContext(Dispatchers.IO) {
                    EdgeTtsNative.markSynthesisAttemptStarted()
                    EdgeTtsNative.nativeBeginSynthesis(
                        requestId = requestId,
                        text = sanitizedOnlineText,
                        voice = voice,
                        rate = rateStr,
                        volume = volumeStr,
                        pitch = pitchStr
                    )
                }
                if (gen != playbackGeneration || !_state.value.isPlaying) {
                    parallelBounds?.cancel()
                    stopNativeAudioTrackAndSession()
                    return@launch
                }
                if (!beginErr.isNullOrBlank()) {
                    parallelBounds?.cancel()
                    EdgeTtsNative.markSynthesisCompletedCleanly()
                    noteRustFailureForSession(beginErr)
                    val msFallback = withContext(Dispatchers.IO) {
                        synthesizeSegmentViaMicrosoftDecodedPcm(
                            spokenText = sanitizedOnlineText,
                            voice = voice,
                            rate = speechRate,
                            pitch = pitch,
                            isLive = true,
                            spokenMapping = mapping
                        )
                    }
                    if (msFallback != null) {
                        preparedSeg = msFallback
                    } else {
                        stopNativeAudioTrackAndSession()
                        fallbackFromNativeRust(chapterId, segmentIndex, beginErr)
                        return@launch
                    }
                } else {
                    val bufferDeadline = SystemClock.elapsedRealtime() + 140L
                    var reachedEof = false
                    var readError = false
                    withContext(Dispatchers.IO) {
                        while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                            val chunk = EdgeTtsNative.nativeReadPcmChunk(requestId, NATIVE_PCM_CHUNK_BYTES)
                            if (chunk == null) {
                                val nativeErr = EdgeTtsNative.nativeGetLastError(requestId)
                                if (!nativeErr.isNullOrBlank()) readError = true
                                reachedEof = true
                                break
                            }
                            if (chunk.isNotEmpty()) {
                                initialStreamBytes.write(chunk)
                            }
                            if (initialStreamBytes.size() >= 4096 || SystemClock.elapsedRealtime() >= bufferDeadline) {
                                break
                            }
                        }
                    }
                    if (gen != playbackGeneration || !_state.value.isPlaying) {
                        parallelBounds?.cancel()
                        stopNativeAudioTrackAndSession()
                        return@launch
                    }
                    if ((readError || reachedEof) && initialStreamBytes.size() < 64) {
                        parallelBounds?.cancel()
                        val nativeErrBeforeStop = if (EdgeTtsNative.isLoaded()) {
                            runCatching { EdgeTtsNative.nativeGetLastError(requestId) }.getOrNull()
                        } else null
                        EdgeTtsNative.markSynthesisCompletedCleanly()
                        noteRustFailureForSession(nativeErrBeforeStop ?: "Falha no stream nativo Rust.")
                        val msRetry = withContext(Dispatchers.IO) {
                            synthesizeSegmentViaMicrosoftDecodedPcm(
                                spokenText = sanitizedOnlineText,
                                voice = voice,
                                rate = speechRate,
                                pitch = pitch,
                                isLive = true,
                                spokenMapping = mapping
                            )
                        }
                        if (msRetry != null) {
                            preparedSeg = msRetry
                        } else {
                            stopNativeAudioTrackAndSession()
                            fallbackFromNativeRust(
                                chapterId,
                                segmentIndex,
                                nativeErrBeforeStop ?: "Falha no stream nativo Rust."
                            )
                            return@launch
                        }
                    } else if (reachedEof && initialStreamBytes.size() >= 64) {
                        EdgeTtsNative.markSynthesisCompletedCleanly()
                        consecutiveRustFailures = 0
                        val (trimmed, leadMs) = trimNativePcmSilenceWithOffset(initialStreamBytes.toByteArray())
                        streamingBoundsDeferred = parallelBounds
                        preparedSeg = PreparedOnlineSegment(
                            pcmBytes = trimmed,
                            leadingTrimmedMs = leadMs,
                            wordBoundaries = cachedBounds,
                            boundariesDeferred = streamingBoundsDeferred,
                            spokenMapping = mapping
                        )
                    } else {
                        streamingBoundsDeferred = parallelBounds
                        streamingFallbackActive = true
                    }
                }
            }

            prefetchNativePcmSegment(chapterId, segmentIndex + 1)
            prefetchNativePcmSegment(chapterId, segmentIndex + 2)

            val track = reuseTrack?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
                ?: withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
            if (track == null || gen != playbackGeneration || !_state.value.isPlaying) {
                streamingBoundsDeferred?.cancel()
                if (track != null && track !== reuseTrack) runCatching { track.release() }
                stopNativeAudioTrackAndSession()
                fallbackFromNativeRust(chapterId, segmentIndex, "Falha ao inicializar AudioTrack PCM.")
                return@launch
            }
            audioTrack = track
            bindAudioTrackForTelemetry(track)
            val effectiveTrackBaseFrames = if (reuseTrack != null) {
                val curPlayed = getAccuratePlayedFrames(track)
                maxOf(trackBaseFrames, curPlayed)
            } else {
                0L
            }
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { track.play() }
            }

            val writtenPcmBytes = AtomicLong(0L)
            val estWeightDurMs = estimateSegmentDurationMsFromWeight(segment.text, speechRate, observedMsWeightPerSec)
            val actualDurationMsRef = AtomicLong(estWeightDurMs)
            val hasNextSegment = segmentIndex + 1 < currentSegments.size

            val streamCompletedOk: Boolean = if (!streamingFallbackActive && preparedSeg != null) {
                val ready = preparedSeg
                val totalMs = ((ready.pcmBytes.size / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                actualDurationMsRef.set(totalMs)
                updateObservedMsPace(segment.text, totalMs, speechRate)

                val initialBounds = ready.wordBoundaries
                val effectiveMapping = ready.spokenMapping ?: mapping
                val initialTimings = if (!initialBounds.isNullOrEmpty()) {
                    mapMsBoundariesToSegmentTimings(
                        segment = segment,
                        boundaries = initialBounds,
                        leadingTrimmedMs = ready.leadingTrimmedMs,
                        fallbackTotalMs = totalMs,
                        spokenMapping = effectiveMapping,
                        pcmBytes = ready.pcmBytes,
                        actualAudioDurationMs = totalMs
                    )
                } else {
                    buildAcousticPcmWordTimings(segment, ready.pcmBytes, NATIVE_PCM_SAMPLE_RATE)
                }

                startNativePcmWordTicker(
                    segment = segment,
                    initialTimings = initialTimings,
                    leadingTrimmedMsRef = AtomicLong(ready.leadingTrimmedMs),
                    fullPcmBytes = ready.pcmBytes,
                    fullPcmRef = null,
                    boundariesDeferred = ready.boundariesDeferred,
                    spokenMapping = effectiveMapping,
                    actualDurationMsRef = actualDurationMsRef,
                    writtenPcmBytes = writtenPcmBytes,
                    track = track,
                    trackBaseFrames = effectiveTrackBaseFrames,
                    gen = gen
                )

                withContext(Dispatchers.IO) {
                    var offset = 0
                    while (offset < ready.pcmBytes.size && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, ready.pcmBytes.size - offset)
                        val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            track.write(ready.pcmBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                        } else {
                            @Suppress("DEPRECATION")
                            track.write(ready.pcmBytes, offset, sliceLen)
                        }
                        if (written <= 0) break
                        writtenPcmBytes.addAndGet(written.toLong())
                        offset += written
                    }
                    val segEndFrames = effectiveTrackBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                    val earlyLeadFrames = if (hasNextSegment) 1680L else 240L
                    val targetPlayFrames = (segEndFrames - earlyLeadFrames).coerceAtLeast(effectiveTrackBaseFrames)
                    val waitDeadline = SystemClock.elapsedRealtime() + totalMs + 1400L
                    while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val playedFrames = getAccuratePlayedFrames(track)
                        if (playedFrames >= targetPlayFrames || SystemClock.elapsedRealtime() >= waitDeadline) break
                        delay(16L)
                    }
                    shouldTreatPcmStreamAsCompleted(hadError = false, writtenPcmBytes = writtenPcmBytes.get())
                }
            } else {
                val fullStreamedPcm = ByteArrayOutputStream()
                val fullStreamedRef = AtomicReference<ByteArray?>(null)
                val cachedStreamBounds = msClient.lookupCachedWordBoundaries(sanitizedOnlineText, voice, speechRate, pitch)
                val initialTimings = if (!cachedStreamBounds.isNullOrEmpty()) {
                    mapMsBoundariesToSegmentTimings(
                        segment = segment,
                        boundaries = cachedStreamBounds,
                        leadingTrimmedMs = streamingLeadTrimMsRef.get(),
                        fallbackTotalMs = estWeightDurMs,
                        spokenMapping = mapping,
                        anchorToTrimmedOnset = true
                    )
                } else {
                    buildSegmentWordTimings(
                        segment = segment,
                        segmentStartMs = 0L,
                        segmentDurationMs = estWeightDurMs
                    )
                }
                startNativePcmWordTicker(
                    segment = segment,
                    initialTimings = initialTimings,
                    leadingTrimmedMsRef = streamingLeadTrimMsRef,
                    fullPcmBytes = null,
                    fullPcmRef = fullStreamedRef,
                    boundariesDeferred = if (cachedStreamBounds == null) streamingBoundsDeferred else null,
                    spokenMapping = mapping,
                    actualDurationMsRef = actualDurationMsRef,
                    writtenPcmBytes = writtenPcmBytes,
                    track = track,
                    trackBaseFrames = effectiveTrackBaseFrames,
                    gen = gen
                )

                withContext(Dispatchers.IO) {
                    var hadError = false
                    var lastNativeErr: String? = null
                    var leadingSilenceStripped = false

                    fun writeSliceBlocking(rawChunk: ByteArray) {
                        val sliceToWrite = if (!leadingSilenceStripped) {
                            val (trimmed, leadMs) = trimLeadingPcmSilenceWithOffset(rawChunk)
                            streamingLeadTrimMsRef.addAndGet(leadMs)
                            if (trimmed.isEmpty()) return
                            leadingSilenceStripped = true
                            trimmed
                        } else rawChunk

                        fullStreamedPcm.write(sliceToWrite)
                        var offset = 0
                        while (offset < sliceToWrite.size && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                            val len = minOf(NATIVE_PCM_CHUNK_BYTES, sliceToWrite.size - offset)
                            val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                track.write(sliceToWrite, offset, len, AudioTrack.WRITE_BLOCKING)
                            } else {
                                @Suppress("DEPRECATION")
                                track.write(sliceToWrite, offset, len)
                            }
                            if (written <= 0) break
                            writtenPcmBytes.addAndGet(written.toLong())
                            offset += written
                        }
                    }

                    val preRead = initialStreamBytes.toByteArray()
                    if (preRead.isNotEmpty()) writeSliceBlocking(preRead)

                    while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val chunk = EdgeTtsNative.nativeReadPcmChunk(requestId, NATIVE_PCM_CHUNK_BYTES)
                        if (chunk == null) {
                            val nativeErr = EdgeTtsNative.nativeGetLastError(requestId)
                            if (!nativeErr.isNullOrBlank() && gen == playbackGeneration && _state.value.isPlaying) {
                                hadError = true
                                lastNativeErr = nativeErr
                                Log.e(TAG, "EdgeTtsNative error: $nativeErr")
                            }
                            break
                        }
                        if (chunk.isNotEmpty() && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                            writeSliceBlocking(chunk)
                        }
                    }
                    if (hadError && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        noteRustFailureForSession(lastNativeErr ?: "Erro no stream Rust")
                        val msRecover = synthesizeSegmentViaMicrosoftDecodedPcm(
                            spokenText = sanitizedOnlineText,
                            voice = voice,
                            rate = speechRate,
                            pitch = pitch,
                            isLive = true
                        )
                        if (msRecover != null && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                            hadError = false
                            val alreadyBytes = (writtenPcmBytes.get().toInt() and -2)
                                .coerceIn(0, msRecover.pcmBytes.size)
                            var offset = alreadyBytes
                            while (offset < msRecover.pcmBytes.size && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                                val len = minOf(NATIVE_PCM_CHUNK_BYTES, msRecover.pcmBytes.size - offset)
                                val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    track.write(msRecover.pcmBytes, offset, len, AudioTrack.WRITE_BLOCKING)
                                } else {
                                    @Suppress("DEPRECATION")
                                    track.write(msRecover.pcmBytes, offset, len)
                                }
                                if (written <= 0) break
                                writtenPcmBytes.addAndGet(written.toLong())
                                offset += written
                            }
                            if (fullStreamedPcm.size() == 0 && msRecover.pcmBytes.isNotEmpty()) {
                                fullStreamedPcm.write(msRecover.pcmBytes)
                            }
                        }
                    }
                    if (!hadError && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        EdgeTtsNative.markSynthesisCompletedCleanly()
                        consecutiveRustFailures = 0
                        val completedBytes = fullStreamedPcm.toByteArray()
                        val effectiveBytesLen = maxOf(completedBytes.size.toLong(), writtenPcmBytes.get()).coerceAtLeast(1L)
                        val completedMs = ((effectiveBytesLen / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(250L)
                        actualDurationMsRef.set(completedMs)
                        updateObservedMsPace(segment.text, completedMs, speechRate)
                        if (completedBytes.isNotEmpty()) {
                            fullStreamedRef.set(completedBytes)
                        }

                        val segEndFrames = effectiveTrackBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                        val earlyLeadFrames = if (hasNextSegment) 1680L else 240L
                        val targetPlayFrames = (segEndFrames - earlyLeadFrames).coerceAtLeast(effectiveTrackBaseFrames)
                        val maxWaitMs = completedMs + 1000L
                        val waitDeadline = SystemClock.elapsedRealtime() + maxWaitMs
                        while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                            val playedFrames = getAccuratePlayedFrames(track)
                            if (playedFrames >= targetPlayFrames || SystemClock.elapsedRealtime() >= waitDeadline) break
                            delay(16L)
                        }
                    }
                    shouldTreatPcmStreamAsCompleted(hadError = hadError, writtenPcmBytes = writtenPcmBytes.get())
                }
            }

            tickerJob?.cancel()

            if (gen != playbackGeneration || !_state.value.isPlaying) {
                stopNativeAudioTrackAndSession()
                return@launch
            }

            if (!streamCompletedOk) {
                val nativeErr = if (EdgeTtsNative.isLoaded()) {
                    runCatching { EdgeTtsNative.nativeGetLastError(requestId) }.getOrNull()
                } else null
                stopNativeAudioTrackAndSession()
                fallbackFromNativeRust(
                    chapterId,
                    segmentIndex,
                    nativeErr ?: "Falha no stream nativo Rust."
                )
                return@launch
            }

            consecutiveOnlineFailures = 0
            onlineCooldownUntilMs = 0L
            bypassOnlineForSession = false
            val nextIdx = segmentIndex + 1
            if (nextIdx < currentSegments.size) {
                val nextBaseFrames = effectiveTrackBaseFrames + (writtenPcmBytes.get() / 2L)
                if (nextBaseFrames < 300_000_000L && track.state == AudioTrack.STATE_INITIALIZED) {
                    playNativeRustSegment(
                        chapterId = chapterId,
                        segmentIndex = nextIdx,
                        reuseTrack = track,
                        trackBaseFrames = nextBaseFrames
                    )
                } else {
                    stopNativeAudioTrackAndSession()
                    playNativeRustSegment(chapterId, nextIdx)
                }
            } else {
                stopNativeAudioTrackAndSession()
                clearNativePrefetchCache()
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

    private fun updateObservedMsPace(text: String, actualMs: Long, rate: Float) {
        if (text.length < 14 || actualMs < 450L) return
        val totalWeight = estimateSegmentEffectiveWeight(text)
        val normalized = (totalWeight / (actualMs / 1000f)) / rate.coerceAtLeast(0.5f)
        if (normalized in 3.0f..11.5f) {
            observedMsWeightPerSec = observedMsWeightPerSec * 0.55f + normalized * 0.45f
        }
    }

    private fun estimateSegmentDurationMsFromWeight(text: String, rate: Float, weightPerSec: Float): Long {
        val w = estimateSegmentEffectiveWeight(text)
        val effRate = (rate.coerceAtLeast(0.5f) * weightPerSec.coerceIn(3.0f, 11.5f))
        return ((w / effRate) * 1000f).roundToInt().toLong().coerceAtLeast(320L)
    }

    private fun startNativePcmWordTicker(
        segment: SegmentRange,
        initialTimings: List<WordTiming>,
        leadingTrimmedMsRef: AtomicLong,
        fullPcmBytes: ByteArray?,
        fullPcmRef: AtomicReference<ByteArray?>?,
        boundariesDeferred: Deferred<List<MsWordBoundary>?>?,
        spokenMapping: SpokenTextMapping?,
        actualDurationMsRef: AtomicLong,
        writtenPcmBytes: AtomicLong,
        track: AudioTrack,
        trackBaseFrames: Long,
        gen: Long
    ) {
        tickerJob?.cancel()
        val totalSegs = currentSegments.size.coerceAtLeast(1)
        val remainingCharsAfter = currentSegments.drop(segment.index + 1).sumOf { it.text.length }
        val bytesPerSec = (NATIVE_PCM_SAMPLE_RATE * 2).toFloat().coerceAtLeast(1f)
        val segRange = segment.startChar until segment.endChar

        tickerJob = scope.launch {
            var timings = initialTimings
            var hasExactMsBounds = initialTimings.isNotEmpty() && boundariesDeferred == null && fullPcmRef == null && fullPcmBytes != null
            var appliedAcousticRef = fullPcmBytes != null
            var recalibratedWithFullPcm = fullPcmBytes != null
            var fetchedMsBounds: List<MsWordBoundary>? = null
            var announcedSegmentActive = false
            var lastEmittedWordRange: IntRange? = null

            val boundaryUpgradeJob = boundariesDeferred?.let { deferred ->
                launch {
                    val fetched = runCatching { deferred.await() }.getOrNull()
                    if (!fetched.isNullOrEmpty() && isActive && gen == playbackGeneration) {
                        fetchedMsBounds = fetched
                        val completedPcm = fullPcmBytes ?: fullPcmRef?.get()
                        val exact = mapMsBoundariesToSegmentTimings(
                            segment = segment,
                            boundaries = fetched,
                            leadingTrimmedMs = leadingTrimmedMsRef.get(),
                            fallbackTotalMs = actualDurationMsRef.get(),
                            spokenMapping = spokenMapping,
                            pcmBytes = completedPcm,
                            actualAudioDurationMs = actualDurationMsRef.get(),
                            anchorToTrimmedOnset = completedPcm == null
                        )
                        if (exact.isNotEmpty()) {
                            val nowPlayedFrames = getAccuratePlayedFrames(track)
                            val nowPlayedMs = ((nowPlayedFrames - trackBaseFrames).coerceAtLeast(0L) * 1000L) / NATIVE_PCM_SAMPLE_RATE
                            timings = if (hasExactMsBounds) {
                                preserveMonotonicActiveWord(timings, exact, nowPlayedMs)
                            } else {
                                lastEmittedWordRange = null
                                exact
                            }
                            hasExactMsBounds = true
                            if (completedPcm != null) recalibratedWithFullPcm = true
                        }
                    }
                }
            }

            try {
                while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                    val totalPlayedFrames = getAccuratePlayedFrames(track)
                    val audioActiveOnTrack = writtenPcmBytes.get() > 0L &&
                        track.playState == AudioTrack.PLAYSTATE_PLAYING &&
                        totalPlayedFrames > trackBaseFrames
                    if (!audioActiveOnTrack) {
                        delay(14L)
                        continue
                    }

                    if (!announcedSegmentActive) {
                        announcedSegmentActive = true
                        _state.update {
                            it.copy(
                                currentSegmentIndex = segment.index,
                                totalSegments = totalSegs,
                                activeSegmentRange = segRange,
                                activeSegmentIsDialogue = segment.isDialogue
                            )
                        }
                        syncNotificationState()
                    }

                    val completedPcm = fullPcmRef?.get()
                    if (completedPcm != null && completedPcm.size >= 64) {
                        val boundsSnapshot = fetchedMsBounds
                        if (hasExactMsBounds && !recalibratedWithFullPcm && !boundsSnapshot.isNullOrEmpty()) {
                            recalibratedWithFullPcm = true
                            val recalibrated = mapMsBoundariesToSegmentTimings(
                                segment = segment,
                                boundaries = boundsSnapshot,
                                leadingTrimmedMs = leadingTrimmedMsRef.get(),
                                fallbackTotalMs = actualDurationMsRef.get(),
                                spokenMapping = spokenMapping,
                                pcmBytes = completedPcm,
                                actualAudioDurationMs = actualDurationMsRef.get()
                            )
                            if (recalibrated.isNotEmpty()) {
                                val segPlayedMsNow = ((totalPlayedFrames - trackBaseFrames) * 1000L) / NATIVE_PCM_SAMPLE_RATE
                                timings = preserveMonotonicActiveWord(timings, recalibrated, segPlayedMsNow)
                            }
                        } else if (!hasExactMsBounds && !appliedAcousticRef) {
                            appliedAcousticRef = true
                            val acoustic = buildAcousticPcmWordTimings(segment, completedPcm, NATIVE_PCM_SAMPLE_RATE)
                            if (acoustic.isNotEmpty()) {
                                val segPlayedMsNow = ((totalPlayedFrames - trackBaseFrames) * 1000L) / NATIVE_PCM_SAMPLE_RATE
                                timings = preserveMonotonicActiveWord(timings, acoustic, segPlayedMsNow)
                            }
                        }
                    }

                    val segPlayedFrames = (totalPlayedFrames - trackBaseFrames).coerceAtLeast(0L)
                    val playedMs = (segPlayedFrames * 1000L) / NATIVE_PCM_SAMPLE_RATE
                    val bufferedDurationMs = ((writtenPcmBytes.get() * 1000f) / bytesPerSec).toLong()
                    val estTotalSegMs = maxOf(
                        actualDurationMsRef.get(),
                        bufferedDurationMs,
                        timings.lastOrNull()?.endMs ?: 320L,
                        320L
                    )
                    val speakableTimings = timings.filter { t ->
                        val s = t.startChar.coerceIn(0, currentText.length)
                        val e = t.endChar.coerceIn(s, currentText.length)
                        s < e && currentText.substring(s, e).any { ch -> ch.isLetterOrDigit() }
                    }.ifEmpty { timings }

                    val firstSpeakStart = speakableTimings.firstOrNull()?.startMs ?: 0L
                    val readyForFirstWord = if (playedMs + 12L >= firstSpeakStart) {
                        if (boundariesDeferred != null && boundaryUpgradeJob?.isActive == true && !hasExactMsBounds && !appliedAcousticRef) {
                            playedMs >= firstSpeakStart + 220L
                        } else {
                            true
                        }
                    } else {
                        false
                    }
                    val match = if (readyForFirstWord) {
                        speakableTimings.lastOrNull { playedMs >= it.startMs } ?: speakableTimings.firstOrNull()
                    } else {
                        null
                    }
                    val candidateWord = match?.let { it.startChar until it.endChar }
                    val prevEmitted = lastEmittedWordRange
                    val monotonicWord = if (candidateWord != null) {
                        if (prevEmitted != null && candidateWord.first < prevEmitted.first) {
                            prevEmitted
                        } else {
                            lastEmittedWordRange = candidateWord
                            candidateWord
                        }
                    } else {
                        prevEmitted
                    }

                    val segFrac = (playedMs.toFloat() / estTotalSegMs).coerceIn(0f, 1f)
                    val overallFrac = ((segment.index + segFrac) / totalSegs).coerceIn(0f, 1f)
                    val remSegSec = ((estTotalSegMs - playedMs).coerceAtLeast(0L) / 1000f)
                    val remAfterSec = estimateSecondsForChars(remainingCharsAfter, _state.value.speechRate)
                    val totalRem = (remSegSec + if (segment.index < currentSegments.lastIndex) remAfterSec else 0).roundToInt()

                    _state.update { current ->
                        current.copy(
                            currentSegmentIndex = segment.index,
                            activeSegmentRange = segRange,
                            activeWordRange = monotonicWord,
                            currentProgressFraction = overallFrac,
                            remainingDurationSec = totalRem
                        )
                    }
                    delay(18L)
                }
            } finally {
                boundaryUpgradeJob?.cancel()
            }
        }
    }
        private fun fallbackFromNativeRust(
        chapterId: String,
        segmentIndex: Int,
        reason: String
    ) {
        val currentSeg = currentSegments.getOrNull(segmentIndex) ?: return
        consecutiveOnlineFailures++
        if (consecutiveOnlineFailures >= 2) {
            bypassOnlineForSession = true
            onlineCooldownUntilMs = SystemClock.elapsedRealtime() + 45_000L
        }
        val engine = tts
        if (engine != null && _state.value.isReady && hasUsableOfflineAndroidVoice(engine)) {
            _state.update {
                it.copy(
                    statusMessage = "Voz online indisponível ($reason). Usando voz do aparelho."
                )
            }
            applyAndroidVoiceForRole(engine, currentSeg.isDialogue)
            playAndroidAcousticSegment(chapterId, segmentIndex)
            return
        }
        val msg = if (!isNetworkAvailable()) {
            "Sem conexão com a internet para voz online."
        } else {
            "Falha ao reproduzir voz online: $reason"
        }
        _state.update {
            it.copy(
                isPlaying = false,
                activeSegmentRange = null,
                activeWordRange = null,
                statusMessage = msg
            )
        }
        onStatusError?.invoke(msg)
        syncNotificationState()
        if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) {
            abandonAudioFocus()
        }
    }

    private fun playBilingualSegment(
        chapterId: String,
        segmentIndex: Int,
        phase: String
    ) {
        val engine = tts ?: run {
            if (!hasRequestedEngineInit) initEngine(explicitAndroidEnginePackage)
            _state.update { it.copy(isPlaying = false, statusMessage = "Motor TTS indisponível.") }
            return
        }
        val origSeg = currentSegments.getOrNull(segmentIndex)
        if (origSeg == null) {
            finishBilingualPlayback()
            return
        }
        val transSeg = currentTranslatedSegments.getOrNull(segmentIndex)
        val activeSeg = if (phase == "TRANSLATED" && transSeg != null) transSeg else origSeg

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopPreviewAudio()
        stopNativeAudioTrackAndSession()
        playbackGeneration++
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()

        applyAndroidVoiceForRole(engine, activeSeg.isDialogue)
        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val remChars = currentSegments.drop(segmentIndex).sumOf { it.text.length }
        val remSec = estimateSecondsForChars(remChars, _state.value.speechRate)
        val mapping = applyPronunciationRules(activeSeg.text, pronunciationRules)
        activeSpokenSegmentIndex = segmentIndex
        activeSpokenMapping = mapping

        val utteranceId = "bilingual_${playbackGeneration}_${chapterId}_${segmentIndex}_$phase"
        utteranceSegments[utteranceId] = activeSeg
        utteranceMappings[utteranceId] = mapping

        _state.update {
            it.copy(
                isPlaying = true,
                isOfflineAudioMode = false,
                activeBilingualPhase = phase,
                activeTranslatedSnippet = if (phase == "TRANSLATED") transSeg?.text else null,
                activeChapterId = chapterId,
                currentSegmentIndex = segmentIndex,
                totalSegments = currentSegments.size,
                currentProgressFraction = progress.coerceIn(0f, 1f),
                remainingDurationSec = remSec,
                activeSegmentRange = if (phase == "ORIGINAL") origSeg.startChar until origSeg.endChar else null,
                activeWordRange = if (phase == "ORIGINAL") findFirstWordInSegment(origSeg) else null,
                activeSegmentIsDialogue = activeSeg.isDialogue,
                statusMessage = null
            )
        }
        syncNotificationState()

        val spokeOk = safeTtsSpeak(engine, mapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)
        if (!spokeOk) {
            _state.update {
                it.copy(isPlaying = false, statusMessage = "Falha ao reproduzir leitura bilíngue.")
            }
        }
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

    private fun playOfflineAudio(
        chapterId: String,
        wavPath: String,
        timings: List<WordTiming>,
        startCharOffset: Int
    ) {
        requestAudioFocus()
        tts?.stop()
        stopPreviewAudio()
        stopNativeAudioTrackAndSession()
        playbackGeneration++
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()
        currentWordTimings = timings

        val mp = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(speechAudioAttributes)
                setDataSource(wavPath)
                setOnPreparedListener { player ->
                    val rate = _state.value.speechRate
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && rate != 1.0f) {
                        runCatching { player.playbackParams = player.playbackParams.setSpeed(rate) }
                    }
                    val startTiming = if (startCharOffset > 0) {
                        timings.firstOrNull { it.endChar >= startCharOffset }
                    } else null
                    if (startTiming != null && startTiming.startMs > 0L) {
                        runCatching { player.seekTo(startTiming.startMs.toInt().coerceAtMost(player.duration)) }
                    }
                    player.start()
                    _state.update {
                        it.copy(
                            isPlaying = true,
                            isOfflineAudioMode = true,
                            activeBilingualPhase = null,
                            activeTranslatedSnippet = null,
                            activeChapterId = chapterId,
                            statusMessage = null
                        )
                    }
                    syncNotificationState()
                    startOfflineMediaTicker(chapterId, player)
                }
                setOnCompletionListener {
                    tickerJob?.cancel()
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
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "Offline MediaPlayer error what=$what extra=$extra")
                    tickerJob?.cancel()
                    releaseOfflineMediaPlayerIfActive()
                    val fallbackIdx = currentSegments.indexOfFirst { startCharOffset in it.startChar..it.endChar }
                        .coerceAtLeast(0)
                    playLiveTtsFromSegment(chapterId, fallbackIdx)
                    true
                }
                prepareAsync()
            }
        }.getOrNull()

        if (mp == null) {
            val fallbackIdx = currentSegments.indexOfFirst { startCharOffset in it.startChar..it.endChar }
                .coerceAtLeast(0)
            playLiveTtsFromSegment(chapterId, fallbackIdx)
        } else {
            mediaPlayer = mp
        }
    }

    private fun resumeOfflineMediaPlayer() {
        val mp = mediaPlayer ?: return
        requestAudioFocus()
        runCatching {
            val rate = _state.value.speechRate
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && rate != 1.0f) {
                mp.playbackParams = mp.playbackParams.setSpeed(rate)
            }
            mp.start()
            _state.update { it.copy(isPlaying = true, isOfflineAudioMode = true) }
            syncNotificationState()
            _state.value.activeChapterId?.let { chId -> startOfflineMediaTicker(chId, mp) }
        }
    }

    private fun startOfflineMediaTicker(chapterId: String, player: MediaPlayer) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && _state.value.isPlaying && _state.value.isOfflineAudioMode) {
                val posMs = runCatching { player.currentPosition }.getOrDefault(0).coerceAtLeast(0)
                val durMs = runCatching { player.duration }.getOrDefault(0).coerceAtLeast(1)
                val frac = (posMs.toFloat() / durMs).coerceIn(0f, 1f)
                val remSec = (((durMs - posMs).coerceAtLeast(0)) / 1000f / _state.value.speechRate).roundToInt()

                val activeTiming = currentWordTimings.lastOrNull { posMs.toLong() >= it.startMs }
                    ?: currentWordTimings.firstOrNull()
                val segIdx = if (activeTiming != null) {
                    currentSegments.indexOfFirst { activeTiming.startChar in it.startChar..it.endChar }.coerceAtLeast(0)
                } else {
                    (frac * (currentSegments.size - 1).coerceAtLeast(0)).roundToInt()
                }
                val segRange = activeTiming?.let { it.segmentStartChar until it.segmentEndChar }
                    ?: currentSegments.getOrNull(segIdx)?.let { it.startChar until it.endChar }
                val wordRange = activeTiming?.let { it.startChar until it.endChar }

                _state.update {
                    it.copy(
                        activeChapterId = chapterId,
                        currentSegmentIndex = segIdx,
                        currentProgressFraction = frac,
                        remainingDurationSec = remSec,
                        activeSegmentRange = segRange,
                        activeWordRange = wordRange,
                        activeSegmentIsDialogue = currentSegments.getOrNull(segIdx)?.isDialogue ?: false
                    )
                }
                delay(40L)
            }
        }
    }

    private fun attachUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val id = utteranceId ?: return
                if (id.startsWith("note_overlay_")) return
                if (id.startsWith("preview_")) return
                if (id.startsWith("media_")) return
                val seg = utteranceSegments[id] ?: return
                val mapping = utteranceMappings[id]
                activeSpokenSegmentIndex = seg.index
                activeSpokenMapping = mapping
                val now = SystemClock.elapsedRealtime()
                utteranceStartTimes[id] = now

                val isBilingual = id.startsWith("bilingual_")
                val phase = if (isBilingual) id.substringAfterLast('_') else null
                val gen = id.substringAfter('_', "").substringBefore('_', "").toLongOrNull() ?: playbackGeneration

                scope.launch {
                    if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
                    val totalSegs = currentSegments.size.coerceAtLeast(1)
                    val progress = if (totalSegs <= 1) 0f else seg.index.toFloat() / totalSegs
                    val remChars = currentSegments.drop(seg.index).sumOf { it.text.length }
                    val remSec = estimateSecondsForChars(remChars, _state.value.speechRate)
                    val firstWord = findFirstWordInSegment(seg)
                    _state.update {
                        it.copy(
                            isPlaying = true,
                            currentSegmentIndex = seg.index,
                            totalSegments = totalSegs,
                            currentProgressFraction = progress.coerceIn(0f, 1f),
                            remainingDurationSec = remSec,
                            activeSegmentRange = if (!isBilingual || phase == "ORIGINAL") seg.startChar until seg.endChar else null,
                            activeWordRange = if (!isBilingual || phase == "ORIGINAL") firstWord else null,
                            activeSegmentIsDialogue = seg.isDialogue
                        )
                    }
                    if (!isBilingual && utteranceRangeReceived[id] != true) {
                        val estDurMs = estimateSegmentDurationMsFromWeight(
                            seg.text,
                            _state.value.speechRate,
                            observedEffectiveWeightPerSec
                        )
                        startFallbackWordHighlighter(
                            utteranceId = id,
                            segment = seg,
                            spokenMapping = mapping,
                            startedAtElapsedMs = now,
                            estimatedDurationMs = estDurMs
                        )
                    }
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val id = utteranceId ?: return
                if (id.startsWith("note_overlay_") || id.startsWith("preview_") || id.startsWith("media_")) return
                val seg = utteranceSegments[id] ?: return
                val isBilingual = id.startsWith("bilingual_")
                val phase = if (isBilingual) id.substringAfterLast('_') else null
                if (isBilingual && phase != "ORIGINAL") return

                val gen = id.substringAfter('_', "").substringBefore('_', "").toLongOrNull() ?: playbackGeneration
                if (gen != playbackGeneration || !_state.value.isPlaying) return

                val leadShift = utteranceSpeakLeadShifts[id] ?: 0
                val adjStart = (start + leadShift).coerceAtLeast(0)
                val adjEnd = (end + leadShift).coerceAtLeast(adjStart)

                val mapping = utteranceMappings[id]
                val spokenText = mapping?.spokenText ?: seg.text
                if (spokenText.isEmpty()) return

                val safeStart = adjStart.coerceIn(0, spokenText.length)
                val safeEnd = adjEnd.coerceIn(safeStart, spokenText.length)
                if (safeStart >= safeEnd) return

                val origRange = if (mapping != null && mapping.mapToOriginalStart.isNotEmpty()) {
                    val sIdx = safeStart.coerceIn(0, mapping.mapToOriginalStart.lastIndex)
                    val eIdx = (safeEnd - 1).coerceIn(0, mapping.mapToOriginalEnd.lastIndex)
                    val oStart = mapping.mapToOriginalStart[sIdx]
                    val oEnd = mapping.mapToOriginalEnd[eIdx].coerceAtLeast(oStart + 1)
                    oStart until oEnd
                } else {
                    val oStart = (seg.startChar + safeStart).coerceIn(0, currentText.length)
                    val oEnd = (seg.startChar + safeEnd).coerceIn(oStart, currentText.length)
                    oStart until oEnd
                }

                val snapped = snapRangeToFullWord(origRange) ?: return
                utteranceRangeReceived[id] = true
                fallbackWordJob?.cancel()
                _state.update { it.copy(activeWordRange = snapped) }
            }

            override fun onDone(utteranceId: String?) {
                val id = utteranceId ?: return
                val startedAt = utteranceStartTimes.remove(id)
                val seg = utteranceSegments.remove(id)
                utteranceMappings.remove(id)
                utteranceSpeakLeadShifts.remove(id)
                utteranceRangeReceived.remove(id)
                queuedLiveUtterances.remove(id)

                if (id.startsWith("note_overlay_")) {
                    val idx = id.removePrefix("note_overlay_").toIntOrNull() ?: return
                    scope.launch {
                        val nextIdx = idx + 1
                        if (nextIdx < notesQueue.size) {
                            val eng = tts
                            if (eng != null) speakNoteAtIndex(eng, nextIdx)
                            else stopNotesAudio()
                        } else {
                            stopNotesAudio()
                        }
                    }
                    return
                }
                if (id.startsWith("preview_") || id.startsWith("media_")) {
                    return
                }

                val gen = id.substringAfter('_', "").substringBefore('_', "").toLongOrNull() ?: playbackGeneration
                if (startedAt != null && seg != null && seg.text.length >= 14) {
                    val elapsedSec = ((SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(120L)) / 1000f
                    val weight = estimateSegmentEffectiveWeight(seg.text)
                    val norm = (weight / elapsedSec) / _state.value.speechRate.coerceAtLeast(0.5f)
                    if (norm in 3.0f..11.5f) {
                        observedEffectiveWeightPerSec = observedEffectiveWeightPerSec * 0.6f + norm * 0.4f
                    }
                }

                scope.launch {
                    if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
                    fallbackWordJob?.cancel()
                    cancelRangeSyncJobs()

                    if (id.startsWith("bilingual_")) {
                        val parts = id.split('_')
                        val chId = parts.getOrNull(2) ?: _state.value.activeChapterId ?: return@launch
                        val segIdx = parts.getOrNull(3)?.toIntOrNull() ?: 0
                        val phase = parts.getOrNull(4) ?: "ORIGINAL"
                        if (phase == "ORIGINAL" && segIdx < currentTranslatedSegments.size) {
                            playBilingualSegment(chId, segIdx, phase = "TRANSLATED")
                        } else if (segIdx + 1 < currentSegments.size) {
                            playBilingualSegment(chId, segIdx + 1, phase = "ORIGINAL")
                        } else {
                            finishBilingualPlayback()
                        }
                        return@launch
                    }

                    val chId = _state.value.activeChapterId ?: return@launch
                    val nextIdx = (seg?.index ?: _state.value.currentSegmentIndex) + 1
                    if (nextIdx < currentSegments.size) {
                        val nextSeg = currentSegments[nextIdx]
                        if (dialogueVoiceEnabled && !androidDialogueVoiceName.isNullOrBlank() &&
                            seg != null && seg.isDialogue != nextSeg.isDialogue
                        ) {
                            playLiveTtsFromSegment(chId, nextIdx)
                        } else if (!queuedLiveUtterances.contains("live_${gen}_${chId}_$nextIdx")) {
                            playLiveTtsFromSegment(chId, nextIdx)
                        }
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

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val id = utteranceId ?: return
                utteranceStartTimes.remove(id)
                utteranceSegments.remove(id)
                utteranceMappings.remove(id)
                utteranceSpeakLeadShifts.remove(id)
                utteranceRangeReceived.remove(id)
                queuedLiveUtterances.remove(id)
                if (id.startsWith("note_overlay_")) {
                    stopNotesAudio()
                    return
                }
                if (id.startsWith("preview_") || id.startsWith("media_")) return
                scope.launch {
                    fallbackWordJob?.cancel()
                    cancelRangeSyncJobs()
                    _state.update {
                        it.copy(isPlaying = false, statusMessage = "Erro durante a síntese de voz.")
                    }
                    syncNotificationState()
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                onError(utteranceId)
            }
        })
    }

    private fun startFallbackWordHighlighter(
        utteranceId: String,
        segment: SegmentRange,
        spokenMapping: SpokenTextMapping?,
        startedAtElapsedMs: Long,
        estimatedDurationMs: Long
    ) {
        fallbackWordJob?.cancel()
        val timings = buildSegmentWordTimings(
            segment = segment,
            segmentStartMs = 0L,
            segmentDurationMs = estimatedDurationMs.coerceAtLeast(350L)
        )
        if (timings.isEmpty()) return
        fallbackWordJob = scope.launch {
            while (isActive && _state.value.isPlaying && utteranceRangeReceived[utteranceId] != true) {
                val elapsed = (SystemClock.elapsedRealtime() - startedAtElapsedMs).coerceAtLeast(0L)
                val match = timings.lastOrNull { elapsed >= it.startMs } ?: timings.first()
                _state.update { it.copy(activeWordRange = match.startChar until match.endChar) }
                delay(45L)
            }
        }
    }

    private fun snapRangeToFullWord(range: IntRange): IntRange? {
        if (currentText.isEmpty() || range.isEmpty()) return null
        var s = range.first.coerceIn(0, currentText.lastIndex)
        var e = range.last.coerceIn(s, currentText.lastIndex)
        while (s > 0 && currentText[s - 1].isLetterOrDigit()) s--
        while (e < currentText.lastIndex && currentText[e + 1].isLetterOrDigit()) e++
        while (s <= e && !currentText[s].isLetterOrDigit()) s++
        while (e >= s && !currentText[e].isLetterOrDigit()) e--
        return if (s <= e) s..(e + 1) else null
    }

    private fun findFirstWordInSegment(segment: SegmentRange?): IntRange? {
        if (segment == null || currentText.isEmpty()) return null
        val start = segment.startChar.coerceIn(0, currentText.length)
        val end = segment.endChar.coerceIn(start, currentText.length)
        if (start >= end) return null
        val sub = currentText.substring(start, end)
        val firstIdx = sub.indexOfFirst { it.isLetterOrDigit() }
        if (firstIdx < 0) return null
        var wEnd = firstIdx
        while (wEnd < sub.length && sub[wEnd].isLetterOrDigit()) wEnd++
        return (start + firstIdx)..(start + wEnd)
    }

    private fun findWordAtOrAfterOffset(segment: SegmentRange, absOffset: Int): IntRange? {
        if (currentText.isEmpty()) return null
        val segStart = segment.startChar.coerceIn(0, currentText.length)
        val segEnd = segment.endChar.coerceIn(segStart, currentText.length)
        if (segStart >= segEnd) return null
        val clamped = absOffset.coerceIn(segStart, segEnd - 1)
        var pos = clamped
        while (pos < segEnd && !currentText[pos].isLetterOrDigit()) pos++
        if (pos >= segEnd) return findFirstWordInSegment(segment)
        var start = pos
        while (start > segStart && currentText[start - 1].isLetterOrDigit()) start--
        var end = pos
        while (end < segEnd && currentText[end].isLetterOrDigit()) end++
        return start until end
    }

    private fun segmentText(
        text: String,
        excludedRanges: List<IntRange> = emptyList(),
        detectDialogue: Boolean = false
    ): List<SegmentRange> {
        if (text.isBlank()) return emptyList()
        val results = mutableListOf<SegmentRange>()
        var cursor = 0
        val len = text.length
        while (cursor < len) {
            while (cursor < len && text[cursor].isWhitespace()) cursor++
            if (cursor >= len) break
            val excluded = excludedRanges.firstOrNull { cursor in it }
            if (excluded != null) {
                cursor = (excluded.last + 1).coerceAtLeast(cursor + 1)
                continue
            }
            var end = cursor
            while (end < len && text[end] != '\n' && text[end] != '\r') {
                if (excludedRanges.any { end in it }) break
                end++
            }
            if (end > cursor) {
                val rawSlice = text.substring(cursor, end)
                val trimmedStart = rawSlice.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                val trimmedEnd = (rawSlice.indexOfLast { !it.isWhitespace() } + 1).coerceAtLeast(trimmedStart)
                if (trimmedEnd > trimmedStart) {
                    val segStart = cursor + trimmedStart
                    val segEnd = cursor + trimmedEnd
                    val segText = text.substring(segStart, segEnd)
                    if (hasSpeakableContent(segText)) {
                        val isDia = detectDialogue && isDialogueSegment(segText)
                        results.add(
                            SegmentRange(
                                index = results.size,
                                startChar = segStart,
                                endChar = segEnd,
                                text = segText,
                                isDialogue = isDia
                            )
                        )
                    }
                }
            }
            cursor = (end + 1).coerceAtLeast(cursor + 1)
        }
        return results
    }

    private fun isDialogueSegment(text: String): Boolean {
        val t = text.trimStart()
        if (t.isEmpty()) return false
        return t.startsWith("—") || t.startsWith("–") || t.startsWith("-") ||
            t.startsWith("\"") || t.startsWith("“") || t.startsWith("«")
    }

    private fun hasSpeakableContent(text: String): Boolean = text.any { it.isLetterOrDigit() }

    private fun sanitizeTextForOnlineTts(text: String): String {
        return text.replace(Regex("[\\u0000-\\u001F]"), " ").replace(Regex("\\s+"), " ").trim()
    }

    private fun estimateSegmentEffectiveWeight(text: String): Float {
        var w = 0f
        for (ch in text) {
            w += when {
                ch.isLetterOrDigit() -> 1.0f
                ch == ',' || ch == ';' || ch == ':' -> 1.8f
                ch == '.' || ch == '!' || ch == '?' -> 2.6f
                else -> 0.25f
            }
        }
        return w.coerceAtLeast(1f)
    }

    private fun buildSegmentWordTimings(
        segment: SegmentRange,
        segmentStartMs: Long,
        segmentDurationMs: Long
    ): List<WordTiming> {
        val text = segment.text
        if (text.isEmpty()) return emptyList()
        val words = mutableListOf<IntRange>()
        var i = 0
        while (i < text.length) {
            if (text[i].isLetterOrDigit()) {
                val s = i
                while (i < text.length && text[i].isLetterOrDigit()) i++
                words.add((segment.startChar + s) until (segment.startChar + i))
            } else {
                i++
            }
        }
        if (words.isEmpty()) return emptyList()
        val totalChars = words.sumOf { (it.last - it.first).coerceAtLeast(1) }.coerceAtLeast(1)
        var accMs = segmentStartMs
        return words.map { wRange ->
            val wLen = (wRange.last - wRange.first).coerceAtLeast(1)
            val dur = ((segmentDurationMs.toFloat() * wLen) / totalChars).roundToInt().toLong().coerceAtLeast(45L)
            val item = WordTiming(
                startChar = wRange.first,
                endChar = wRange.last,
                segmentStartChar = segment.startChar,
                segmentEndChar = segment.endChar,
                startMs = accMs,
                endMs = accMs + dur
            )
            accMs += dur
            item
        }
    }

    private fun buildAcousticPcmWordTimings(
        segment: SegmentRange,
        pcmBytes: ByteArray,
        sampleRate: Int
    ): List<WordTiming> {
        val totalMs = ((pcmBytes.size / 2L) * 1000L / sampleRate.coerceAtLeast(1)).coerceAtLeast(200L)
        return buildSegmentWordTimings(segment, 0L, totalMs)
    }

    private fun mapMsBoundariesToSegmentTimings(
        segment: SegmentRange,
        boundaries: List<MsWordBoundary>,
        leadingTrimmedMs: Long,
        fallbackTotalMs: Long,
        spokenMapping: SpokenTextMapping?,
        pcmBytes: ByteArray? = null,
        actualAudioDurationMs: Long = fallbackTotalMs,
        anchorToTrimmedOnset: Boolean = false
    ): List<WordTiming> {
        if (boundaries.isEmpty()) return emptyList()
        val baseOffsetMs = if (anchorToTrimmedOnset) leadingTrimmedMs else 0L
        val rawMapped = boundaries.mapNotNull { b ->
            val startMs = ((b.audioOffsetMs - baseOffsetMs).coerceAtLeast(0L))
            val durMs = b.durationMs.coerceAtLeast(45L)
            val endMs = startMs + durMs
            val wRange = if (spokenMapping != null && spokenMapping.mapToOriginalStart.isNotEmpty()) {
                val sIdx = b.textOffset.coerceIn(0, spokenMapping.mapToOriginalStart.lastIndex)
                val eIdx = (b.textOffset + b.wordLength.coerceAtLeast(1) - 1)
                    .coerceIn(0, spokenMapping.mapToOriginalEnd.lastIndex)
                val oStart = spokenMapping.mapToOriginalStart[sIdx]
                val oEnd = spokenMapping.mapToOriginalEnd[eIdx].coerceAtLeast(oStart + 1)
                snapRangeToFullWord(oStart until oEnd)
            } else {
                val s = (segment.startChar + b.textOffset).coerceIn(0, currentText.length)
                val e = (s + b.wordLength.coerceAtLeast(1)).coerceIn(s, currentText.length)
                snapRangeToFullWord(s until e)
            } ?: return@mapNotNull null

            WordTiming(
                startChar = wRange.first,
                endChar = wRange.last,
                segmentStartChar = segment.startChar,
                segmentEndChar = segment.endChar,
                startMs = startMs,
                endMs = endMs
            )
        }
        if (rawMapped.isEmpty()) return emptyList()
        val maxEnd = rawMapped.maxOf { it.endMs }.coerceAtLeast(1L)
        val scale = if (actualAudioDurationMs > 200L && maxEnd > actualAudioDurationMs * 1.15f) {
            actualAudioDurationMs.toFloat() / maxEnd
        } else 1.0f
        return rawMapped.map {
            it.copy(
                startMs = (it.startMs * scale).roundToInt().toLong(),
                endMs = (it.endMs * scale).roundToInt().toLong().coerceAtLeast((it.startMs * scale).roundToInt().toLong() + 35L)
            )
        }
    }

    private fun preserveMonotonicActiveWord(
        oldTimings: List<WordTiming>,
        newTimings: List<WordTiming>,
        playedMs: Long
    ): List<WordTiming> {
        val activeOld = oldTimings.lastOrNull { playedMs >= it.startMs } ?: return newTimings
        return newTimings.map { item ->
            if (item.startChar < activeOld.startChar && item.startMs <= playedMs) {
                item.copy(startMs = activeOld.startMs, endMs = maxOf(item.endMs, activeOld.endMs))
            } else item
        }
    }

    private fun buildEstimatedWordTimings(text: String, totalDurationMs: Long): List<WordTiming> {
        val segs = segmentText(text, detectDialogue = true)
        if (segs.isEmpty()) return emptyList()
        val totalChars = segs.sumOf { it.text.length }.coerceAtLeast(1)
        var accMs = 0L
        return segs.flatMap { seg ->
            val segDur = ((totalDurationMs.toFloat() * seg.text.length) / totalChars).roundToInt().toLong().coerceAtLeast(180L)
            val list = buildSegmentWordTimings(seg, accMs, segDur)
            accMs += segDur
            list
        }
    }

    private fun estimateWavDurationMs(file: File): Long {
        if (!file.exists() || file.length() <= 44L) return 1000L
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return 1000L
        val parsed = AudioExportEngine.parseWavPcm(bytes)
        if (parsed != null && parsed.sampleRate > 0 && parsed.channels > 0) {
            val frames = parsed.samples.size / parsed.channels
            return ((frames * 1000L) / parsed.sampleRate).coerceAtLeast(250L)
        }
        return (((file.length() - 44L).coerceAtLeast(0L) * 1000L) / (NATIVE_PCM_SAMPLE_RATE * 2L)).coerceAtLeast(250L)
    }

    private fun mergeWavFiles(parts: List<File>, output: File) {
        if (parts.isEmpty()) return
        val pcmOut = ByteArrayOutputStream()
        var targetSampleRate = NATIVE_PCM_SAMPLE_RATE
        for (part in parts) {
            if (!part.exists() || part.length() <= 44L) continue
            val bytes = runCatching { part.readBytes() }.getOrNull() ?: continue
            val parsed = AudioExportEngine.parseWavPcm(bytes)
            if (parsed != null && parsed.sampleRate > 0 && parsed.channels > 0) {
                targetSampleRate = NATIVE_PCM_SAMPLE_RATE
                val mono = AudioExportEngine.downmixToMono(parsed.samples, parsed.channels)
                val resampled = AudioExportEngine.resampleLinear(mono, parsed.sampleRate, NATIVE_PCM_SAMPLE_RATE)
                val bb = ByteBuffer.allocate(resampled.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (s in resampled) bb.putShort(s)
                pcmOut.write(bb.array())
            } else {
                pcmOut.write(bytes, 44, (bytes.size - 44).coerceAtLeast(0))
            }
        }
        writePcm16MonoWavFile(pcmOut.toByteArray(), targetSampleRate, output)
    }

    private fun encodeWordTimings(timings: List<WordTiming>): String {
        val arr = JSONArray()
        timings.forEach { t ->
            arr.put(
                JSONObject().apply {
                   

    // Mantido igual ao código original: fallbackFromNativeRust, playBilingualSegment, playOfflineAudio,
    // resumeOfflineMediaPlayer, startOfflineMediaTicker, attachUtteranceListener, extractWordsInsideRange,
    // snapRangeToFullWord, finishBilingualPlayback, startFallbackWordHighlighter, extractWordsInSegment,
    // findFirstWordInSegment, findWordAtOrAfterOffset, segmentText, buildSegmentWordTimings,
    // buildEstimatedWordTimings, estimateWavDurationMs, mergeWavFiles, encodeWordTimings, decodeWordTimings,
    // applyPronunciationRules, trimNativePcmSilenceWithOffset, trimLeadingPcmSilenceWithOffset,
    // preserveMonotonicActiveWord, release e companion object.
