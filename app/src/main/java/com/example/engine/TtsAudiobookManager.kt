package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.local.PronunciationRule
import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import com.exemplo.edgetts.native.EdgeTtsNative
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
import java.util.concurrent.atomic.AtomicInteger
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

internal object TranslationVoiceResolver {
    fun languageCodeFromLabel(targetLang: String): String {
        val norm = targetLang.trim().lowercase()
        return when {
            norm.startsWith("portugu") || norm == "pt" || norm.startsWith("pt-") -> "pt"
            norm.startsWith("ingl") || norm.startsWith("engl") || norm == "en" || norm.startsWith("en-") -> "en"
            norm.startsWith("espanh") || norm.startsWith("span") || norm == "es" || norm.startsWith("es-") -> "es"
            norm.startsWith("franc") || norm.startsWith("fren") || norm == "fr" || norm.startsWith("fr-") -> "fr"
            norm.startsWith("alem") || norm.startsWith("germ") || norm == "de" || norm.startsWith("de-") -> "de"
            norm.startsWith("ital") || norm == "it" || norm.startsWith("it-") -> "it"
            norm.startsWith("japon") || norm.startsWith("japan") || norm == "ja" || norm.startsWith("ja-") -> "ja"
            norm.startsWith("chin") || norm == "zh" || norm.startsWith("zh-") -> "zh"
            norm.startsWith("core") || norm.startsWith("kor") || norm == "ko" -> "ko"
            norm.startsWith("russ") || norm == "ru" -> "ru"
            else -> "pt"
        }
    }

    fun defaultMsVoiceForLanguage(langCode: String): String = when (langCode.lowercase()) {
        "pt" -> "pt-BR-FranciscaNeural"
        "en" -> "en-US-JennyNeural"
        "es" -> "es-ES-ElviraNeural"
        "fr" -> "fr-FR-DeniseNeural"
        "de" -> "de-DE-KatjaNeural"
        "it" -> "it-IT-ElsaNeural"
        "ja" -> "ja-JP-NanamiNeural"
        "zh" -> "zh-CN-XiaoxiaoNeural"
        "ko" -> "ko-KR-SunHiNeural"
        "ru" -> "ru-RU-SvetlanaNeural"
        else -> "pt-BR-FranciscaNeural"
    }

    fun detectLanguageFromTextOrFallback(textHint: String?, targetLangLabel: String): String {
        val sample = textHint.orEmpty()
        if (sample.isNotBlank()) {
            val looksPortuguese = Regex("\\b(não|que|uma|com|por|para|como|mais|seu|sua|você|está|isso)\\b", RegexOption.IGNORE_CASE)
                .findAll(sample).count() >= 2
            val looksEnglish = Regex("\\b(the|and|with|that|from|this|have|will|would|their)\\b", RegexOption.IGNORE_CASE)
                .findAll(sample).count() >= 2
            val looksSpanish = Regex("\\b(el|la|los|las|que|una|con|por|para|como|pero|más)\\b", RegexOption.IGNORE_CASE)
                .findAll(sample).count() >= 2
            when {
                looksPortuguese -> return "pt"
                looksEnglish -> return "en"
                looksSpanish -> return "es"
            }
        }
        return languageCodeFromLabel(targetLangLabel)
    }

    fun resolveMsVoice(
        autoVoice: Boolean,
        manualVoiceShortName: String?,
        fallbackNarrationVoice: String,
        targetLangLabel: String,
        availableVoices: List<MsNeuralVoice> = emptyList(),
        textHint: String? = null
    ): String {
        val cleanFallback = fallbackNarrationVoice.ifBlank { "pt-BR-FranciscaNeural" }
        val cleanManual = manualVoiceShortName?.trim()?.takeIf { it.isNotEmpty() }
        if (!autoVoice) {
            return cleanManual ?: cleanFallback
        }
        val langCode = detectLanguageFromTextOrFallback(textHint, targetLangLabel)
        val isMultilingual = cleanFallback.contains("Multilingual", ignoreCase = true)
        val currentLocalePrefix = cleanFallback.substringBefore('-').lowercase()
        if (isMultilingual || currentLocalePrefix == langCode) {
            return cleanFallback
        }
        val matched = availableVoices.firstOrNull { v ->
            v.shortName.substringBefore('-').equals(langCode, ignoreCase = true)
        }?.shortName
        return matched ?: defaultMsVoiceForLanguage(langCode)
    }

    fun resolveNeuralVoice(
        autoVoice: Boolean,
        manualVoiceId: String?,
        fallbackNarrationVoiceId: String,
        targetLangLabel: String,
        isVoiceReady: (String) -> Boolean,
        textHint: String? = null
    ): String {
        val cleanFallback = fallbackNarrationVoiceId.ifBlank { "paradee:pf_dora" }
        val cleanManual = manualVoiceId?.trim()?.takeIf { it.isNotEmpty() }
        if (!autoVoice) {
            return cleanManual ?: cleanFallback
        }
        val langCode = detectLanguageFromTextOrFallback(textHint, targetLangLabel)
        val fallbackPreset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(cleanFallback)
        if (fallbackPreset?.languageCode?.substringBefore('-').equals(langCode, ignoreCase = true)) {
            return cleanFallback
        }
        val readyMatch = OfflineNeuralVoiceCatalog.ALL_VOICES.firstOrNull { preset ->
            preset.languageCode.substringBefore('-').equals(langCode, ignoreCase = true) &&
                isVoiceReady(preset.id)
        }?.id
        return readyMatch ?: cleanFallback
    }

    fun defaultMsDialogueVoiceForLanguage(langCode: String): String = when (langCode.lowercase()) {
        "pt" -> "pt-BR-AntonioNeural"
        "en" -> "en-US-GuyNeural"
        "es" -> "es-ES-AlvaroNeural"
        "fr" -> "fr-FR-HenriNeural"
        "de" -> "de-DE-ConradNeural"
        "it" -> "it-IT-DiegoNeural"
        "ja" -> "ja-JP-KeitaNeural"
        "zh" -> "zh-CN-YunxiNeural"
        "ko" -> "ko-KR-InJoonNeural"
        "ru" -> "ru-RU-DmitryNeural"
        else -> "pt-BR-AntonioNeural"
    }

    fun resolveMsDialogueVoice(
        autoVoice: Boolean,
        dialogueEnabled: Boolean,
        manualDialogueShortName: String?,
        fallbackDialogueVoice: String,
        effectiveNarrationVoice: String,
        targetLangLabel: String,
        availableVoices: List<MsNeuralVoice> = emptyList(),
        textHint: String? = null
    ): String {
        val cleanNarration = effectiveNarrationVoice.ifBlank { "pt-BR-FranciscaNeural" }
        if (!dialogueEnabled) return cleanNarration
        val cleanManual = manualDialogueShortName?.trim()?.takeIf { it.isNotEmpty() }
        if (!autoVoice && cleanManual != null) {
            return cleanManual
        }
        val langCode = detectLanguageFromTextOrFallback(textHint, targetLangLabel)
        val cleanFallback = fallbackDialogueVoice.trim()
        val fallbackMatchesLang = cleanFallback.isNotEmpty() && (
            cleanFallback.contains("Multilingual", ignoreCase = true) ||
                cleanFallback.substringBefore('-').equals(langCode, ignoreCase = true)
            )
        if (fallbackMatchesLang && !cleanFallback.equals(cleanNarration, ignoreCase = true)) {
            return cleanFallback
        }
        val narGender = availableVoices.firstOrNull {
            it.shortName.equals(cleanNarration, ignoreCase = true)
        }?.gender
        val langCandidates = availableVoices.filter { v ->
            v.shortName.substringBefore('-').equals(langCode, ignoreCase = true) &&
                !v.shortName.equals(cleanNarration, ignoreCase = true)
        }
        val pickedCandidate = if (!narGender.isNullOrBlank()) {
            langCandidates.firstOrNull { !it.gender.equals(narGender, ignoreCase = true) }
                ?: langCandidates.firstOrNull()
        } else {
            langCandidates.firstOrNull()
        }
        if (pickedCandidate != null) return pickedCandidate.shortName

        val defaultDia = defaultMsDialogueVoiceForLanguage(langCode)
        if (!defaultDia.equals(cleanNarration, ignoreCase = true)) return defaultDia
        val defaultNar = defaultMsVoiceForLanguage(langCode)
        if (!defaultNar.equals(cleanNarration, ignoreCase = true)) return defaultNar
        return cleanFallback.ifBlank { cleanNarration }
    }

    fun resolveNeuralDialogueVoice(
        autoVoice: Boolean,
        dialogueEnabled: Boolean,
        manualDialogueVoiceId: String?,
        fallbackDialogueVoiceId: String?,
        effectiveNarrationVoiceId: String,
        targetLangLabel: String,
        isVoiceReady: (String) -> Boolean,
        textHint: String? = null
    ): String {
        val cleanNarration = effectiveNarrationVoiceId.ifBlank { "paradee:pf_dora" }
        if (!dialogueEnabled) return cleanNarration
        val cleanManual = manualDialogueVoiceId?.trim()?.takeIf { it.isNotEmpty() }
        if (!autoVoice && cleanManual != null) {
            return cleanManual
        }
        val langCode = detectLanguageFromTextOrFallback(textHint, targetLangLabel)
        val cleanFallback = fallbackDialogueVoiceId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanFallback != null && !cleanFallback.equals(cleanNarration, ignoreCase = true)) {
            val preset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(cleanFallback)
            if (preset?.languageCode?.substringBefore('-').equals(langCode, ignoreCase = true) &&
                isVoiceReady(cleanFallback)
            ) {
                return cleanFallback
            }
        }
        val narPreset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(cleanNarration)
        val candidates = OfflineNeuralVoiceCatalog.ALL_VOICES.filter { preset ->
            preset.languageCode.substringBefore('-').equals(langCode, ignoreCase = true) &&
                !preset.id.equals(cleanNarration, ignoreCase = true) &&
                isVoiceReady(preset.id)
        }
        val picked = if (narPreset != null) {
            candidates.firstOrNull { !it.gender.equals(narPreset.gender, ignoreCase = true) }
                ?: candidates.firstOrNull()
        } else {
            candidates.firstOrNull()
        }
        return picked?.id ?: cleanNarration
    }
}

internal data class BilingualDownloadEntry(
    val segment: SegmentRange,
    val isTranslation: Boolean
)

internal fun interleaveBilingualDownloadEntries(
    originalSegments: List<SegmentRange>,
    translatedSegments: List<SegmentRange>
): List<BilingualDownloadEntry> {
    if (originalSegments.isEmpty()) return translatedSegments.map { BilingualDownloadEntry(it, isTranslation = true) }
    if (translatedSegments.isEmpty()) return originalSegments.map { BilingualDownloadEntry(it, isTranslation = false) }
    val out = ArrayList<BilingualDownloadEntry>(originalSegments.size + translatedSegments.size)
    val origCount = originalSegments.size
    val transCount = translatedSegments.size
    if (origCount == transCount) {
        for (i in 0 until origCount) {
            out.add(BilingualDownloadEntry(originalSegments[i], isTranslation = false))
            out.add(BilingualDownloadEntry(translatedSegments[i], isTranslation = true))
        }
    } else {
        var transCursor = 0
        for (i in 0 until origCount) {
            out.add(BilingualDownloadEntry(originalSegments[i], isTranslation = false))
            val targetTransEnd = (((i + 1).toDouble() / origCount) * transCount)
                .roundToInt()
                .coerceIn(transCursor, transCount)
            while (transCursor < targetTransEnd) {
                out.add(BilingualDownloadEntry(translatedSegments[transCursor], isTranslation = true))
                transCursor++
            }
        }
        while (transCursor < transCount) {
            out.add(BilingualDownloadEntry(translatedSegments[transCursor], isTranslation = true))
            transCursor++
        }
    }
    return out
}

data class AudioPlaybackUiState(
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isOfflineAudioMode: Boolean = false,
    val isDownloadingAudio: Boolean = false,
    val downloadProgress: Float = 0f,
    val activeChapterId: String? = null,
    val activeSegmentRange: IntRange? = null,
    val activeWordRange: IntRange? = null,
    val currentSegmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val currentProgressFraction: Float = 0f,
    val elapsedDurationSec: Int = 0,
    val totalDurationSec: Int = 0,
    val remainingDurationSec: Int = 0,
    val activeBilingualPhase: String? = null,
    val activeTranslatedSnippet: String? = null,
    val activeTranslatedWordRange: IntRange? = null,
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
    val neuralVoiceId: String = "paradee:pf_dora",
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

private sealed interface PrefetchSegmentMeta {
    data class Online(
        val leadingTrimmedMs: Long,
        val wordBoundaries: List<MsWordBoundary>?,
        val boundariesDeferred: Deferred<List<MsWordBoundary>?>?,
        val spokenMapping: SpokenTextMapping?
    ) : PrefetchSegmentMeta

    data class PcmOnly(val leadingTrimmedMs: Long) : PrefetchSegmentMeta
}

class TtsAudiobookManager(context: Context) {

    private val context: Context = context.applicationContext
    internal val appContext: Context get() = context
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
    private class IsolatedTtsSlot(
        val mutex: Mutex = Mutex(),
        @Volatile var engine: TextToSpeech? = null,
        @Volatile var pkg: String? = null
    )

    private var tts: TextToSpeech? = null
    private var downloadTts: TextToSpeech? = null
    private var downloadTtsPkg: String? = null
    private val downloadTtsMutex = Mutex()
    private val prefetchTtsSlots = Array(2) { IsolatedTtsSlot() }
    private val prefetchSlotCursor = AtomicInteger(0)
    private val enginesRejectingSecondaryPrefetch = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var pendingAndroidIdlePreload: (() -> Unit)? = null
    @Volatile private var pendingResumeChapterId: String? = null
    @Volatile private var pendingResumeCharOffset: Int? = null
    @Volatile private var isInitializingSystemEngine: Boolean = false
    @Volatile private var initializingEnginePackage: String? = null
    private val segmentMeasuredDurationsMs = ConcurrentHashMap<Int, Long>()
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
    private var notesAudioJob: Job? = null
    private var notesAudioTrack: AudioTrack? = null
    @Volatile private var notesPlaybackGeneration: Long = 0L
    private var sleepTimerJob: Job? = null
    private var liveStallWatchdogJob: Job? = null
    private var preloadChapterJob: Job? = null
    private val utteranceErrorRetries = ConcurrentHashMap<Int, Int>()
    private val engineSynthFailureCounts = ConcurrentHashMap<String, Int>()
    private val powerManager: PowerManager by lazy {
        this.context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }
    private var playbackWakeLock: PowerManager.WakeLock? = null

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
    @Volatile private var baseSegments: List<SegmentRange> = emptyList()
    @Volatile private var currentSegments: List<SegmentRange> = emptyList()
    @Volatile private var currentExcludedMediaRanges: List<IntRange> = emptyList()
    @Volatile private var currentRestrictedCharRanges: List<IntRange> = emptyList()
    @Volatile private var currentTranslatedText: String = ""
    @Volatile private var currentTranslatedSegments: List<SegmentRange> = emptyList()
    @Volatile private var isBilingualActive: Boolean = false
    @Volatile private var activeLiveUtteranceId: String? = null
    @Volatile private var lastLiveRangeAtMs: Long = 0L
    @Volatile private var currentWordTimings: List<WordTiming> = emptyList()
    @Volatile private var pronunciationRules: List<PronunciationRule> = emptyList()
    @Volatile private var skippedTtsWords: List<String> = emptyList()
    @Volatile private var activeSpokenSegmentIndex: Int = -1
    @Volatile private var activeSpokenMapping: SpokenTextMapping? = null
    @Volatile private var observedCharsPerSec: Float = 14.2f
    @Volatile private var bilingualAutoVoice: Boolean = true
    @Volatile private var translatedMsVoice: String? = null
    @Volatile private var translatedAndroidVoice: String? = null
    @Volatile private var translatedNeuralVoice: String? = null
    @Volatile private var translatedDialogueVoiceEnabled: Boolean = false
    @Volatile private var translatedMsDialogueVoice: String? = null
    @Volatile private var translatedAndroidDialogueVoice: String? = null
    @Volatile private var translatedNeuralDialogueVoice: String? = null
    @Volatile private var isTranslationTrackActive: Boolean = false
    @Volatile private var currentTranslationTargetLang: String = "Português"

    @Volatile private var useMicrosoftOnline: Boolean = false
    @Volatile private var ttsOnlineBackend: String = "RUST"
    @Volatile private var msNarrationVoice: String = "pt-BR-FranciscaNeural"
    @Volatile private var msDialogueVoice: String = "pt-BR-AntonioNeural"
    @Volatile private var dialogueVoiceEnabled: Boolean = false
    @Volatile private var androidNarrationVoiceName: String? = null
    @Volatile private var androidDialogueVoiceName: String? = null
    @Volatile private var useNeuralOffline: Boolean = false
    @Volatile private var neuralNarrationVoiceId: String = "paradee:pf_dora"
    @Volatile private var neuralDialogueVoiceId: String? = null
    @Volatile private var voiceQuality: TtsVoiceQuality = TtsVoiceQuality.BALANCED
    @Volatile private var expressiveness: TtsExpressiveness = TtsExpressiveness.DEFAULT
    @Volatile private var sentencePauseMs: Int = 160
    @Volatile private var languageShadowingPauseMs: Int = 0
    @Volatile private var languageOriginalSpeechRateMul: Float = 1.0f
    @Volatile private var languageTranslationSpeechRateMul: Float = 1.0f
    @Volatile private var languageBilingualCyclePattern: BilingualCyclePattern = BilingualCyclePattern.ORIG_TRANS
    @Volatile private var languageSentenceRepeatCount: Int = 1
    @Volatile private var bilingualCycleStepIndex: Int = 0
    @Volatile private var preloadChaptersEnabled: Boolean = true
    @Volatile private var prefetchThreadsOverride: Int = 0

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
    private val chapterPrefetchCoordinator = OrderedChapterPrefetchCoordinator<PrefetchSegmentMeta>(
        scope = scope,
        spillDir = File(this.context.cacheDir, "tts_live_prefetch")
    )
    private val recentAudioCache = RecentAudioSegmentCache(
        cacheDir = File(this.context.cacheDir, "tts_recent_segments")
    )
    private data class PendingNextChapter(
        val chapterId: String,
        val chapterText: String,
        val mediaRanges: List<IntRange>,
        val chapterTitle: String = ""
    )
    @Volatile private var pendingNextChapter: PendingNextChapter? = null
    @Volatile private var cancelledPreloadChapterId: String? = null
    @Volatile private var isTransitioningChapter: Boolean = false
    @Volatile private var isExternalPlaybackPending: Boolean = false
    @Volatile private var lastPlaybackWakeLockAcquireMs: Long = 0L
    private var nextChapterPreloadJob: Job? = null
    private val voiceConfigEpoch = AtomicLong(0L)
    private val androidLiveSynthPriorityCount = AtomicInteger(0)
    private val enginesWithoutSynthToFileAtMs = ConcurrentHashMap<String, Long>()
    private val androidEngineRecoveryAtMs = AtomicLong(0L)
    @Volatile private var androidEngineRecoveryInFlight: Boolean = false

    internal data class BookClockSnapshot(
        val bookId: String,
        val chapterIds: List<String>,
        val chapterWords: List<Int>,
        val indexById: Map<String, Int>
    )

    @Volatile private var bookClockSnapshot: BookClockSnapshot? = null

    fun updateBookClockSnapshot(bookId: String, chapterWordCounts: List<Pair<String, Int>>) {
        if (bookId.isBlank() || chapterWordCounts.isEmpty()) {
            bookClockSnapshot = null
            return
        }
        val ids = ArrayList<String>(chapterWordCounts.size)
        val words = ArrayList<Int>(chapterWordCounts.size)
        val indexMap = HashMap<String, Int>(chapterWordCounts.size)
        chapterWordCounts.forEachIndexed { idx, (chId, wc) ->
            ids.add(chId)
            words.add(wc.coerceAtLeast(1))
            indexMap[chId] = idx
        }
        bookClockSnapshot = BookClockSnapshot(bookId, ids, words, indexMap)
        if (_state.value.isPlaying || _state.value.isBuffering || isExternalPlaybackPending) {
            syncNotificationState(forceNotify = true)
        }
    }

    private fun isEngineMarkedWithoutSynthToFile(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val at = enginesWithoutSynthToFileAtMs[pkg] ?: return false
        // Transient failures (busy engine, timeout) must not disable file synthesis forever.
        if (SystemClock.elapsedRealtime() - at > 180_000L) {
            enginesWithoutSynthToFileAtMs.remove(pkg)
            return false
        }
        return true
    }

    private fun markEngineWithoutSynthToFile(pkg: String?) {
        if (pkg.isNullOrBlank()) return
        enginesWithoutSynthToFileAtMs[pkg] = SystemClock.elapsedRealtime()
    }

    private enum class SynthToFileResult { OK, REJECTED, FAILED }
    private val androidSynthMutex = Mutex()
    private val rustAudioSemaphore = Semaphore(1)
    private val msLiveSemaphore = Semaphore(2)
    private val msPrefetchSemaphore = Semaphore(4)
    private val onlineBoundarySemaphore = Semaphore(1)
    private val activeChapterDownloadId = AtomicLong(0L)
    @Volatile private var chapterDownloadCancelRequested: Boolean = false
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
    private var currentCoverImagePath: String? = null
    private var currentCoverColorHex: String? = null
    private var currentCoverSignature: String = ""
    private var coverArtLoadJob: Job? = null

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

    private fun pauseChapterPrefetch() {
        preloadChapterJob?.cancel()
        preloadChapterJob = null
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = null
        chapterPrefetchCoordinator.pause()
        DownloadNotificationBridge.finishPreloadProgress(context)
    }

    private fun clearNativePrefetchCache() {
        voiceConfigEpoch.incrementAndGet()
        preloadChapterJob?.cancel()
        preloadChapterJob = null
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = null
        pendingNextChapter = null
        segmentMeasuredDurationsMs.clear()
        chapterPrefetchCoordinator.clearAll()
        recentAudioCache.clear()
        DownloadNotificationBridge.finishPreloadProgress(context)
    }

    private fun resolveActiveCharOffset(): Int {
        val st = _state.value
        val activeRange = st.activeWordRange ?: st.activeSegmentRange
        return resolveResumeCharOffset(
            activeChapterId = st.activeChapterId,
            pendingResumeChapterId = pendingResumeChapterId,
            pendingResumeCharOffset = pendingResumeCharOffset,
            activeRangeStart = activeRange?.first,
            fallbackSegmentStart = currentSegments.getOrNull(st.currentSegmentIndex)?.startChar
        )
    }

    private fun findSegmentIndexForCharOffset(charOffset: Int): Int {
        if (currentSegments.isEmpty()) return 0
        val safeOff = charOffset.coerceAtLeast(0)
        return currentSegments.indexOfFirst { safeOff in it.startChar..it.endChar }
            .takeIf { it >= 0 }
            ?: currentSegments.indexOfFirst { it.startChar >= safeOff }.takeIf { it >= 0 }
            ?: currentSegments.lastIndex
    }

    private fun buildSegmentsForChapter(
        text: String,
        excludedForSegmentation: List<IntRange>,
        restrictedCharRanges: List<IntRange>
    ): List<SegmentRange> {
        if (restrictedCharRanges.isNotEmpty()) {
            val out = mutableListOf<SegmentRange>()
            for (range in restrictedCharRanges) {
                val startIdx = range.first.coerceIn(0, text.length)
                val endExclusive = (range.last + 1).coerceIn(startIdx, text.length)
                if (endExclusive <= startIdx) continue
                val slice = text.substring(startIdx, endExclusive)
                if (slice.isBlank()) continue
                val relativeExcluded = excludedForSegmentation.mapNotNull { mr ->
                    val s = maxOf(mr.first, startIdx) - startIdx
                    val e = minOf(mr.last, endExclusive - 1) - startIdx
                    if (e >= s) s..e else null
                }
                val sliceSegs = segmentText(
                    slice,
                    relativeExcluded,
                    detectDialogue = true
                ).ifEmpty { segmentText(slice, detectDialogue = true) }
                sliceSegs.forEach { seg ->
                    out.add(
                        seg.copy(
                            index = out.size,
                            startChar = startIdx + seg.startChar,
                            endChar = startIdx + seg.endChar
                        )
                    )
                }
            }
            if (out.isNotEmpty()) return out
        }
        return segmentText(
            text,
            excludedForSegmentation,
            detectDialogue = true
        ).ifEmpty { segmentText(text, detectDialogue = true) }
    }

    private fun resegmentCurrentChapter() {
        if (currentText.isNotBlank()) {
            val excludedForSegmentation = if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges
            currentSegments = buildSegmentsForChapter(
                text = currentText,
                excludedForSegmentation = excludedForSegmentation,
                restrictedCharRanges = currentRestrictedCharRanges
            )
            baseSegments = currentSegments
        }
    }

    private fun restartForVoiceOrSettingChange(
        shouldRestart: Boolean,
        chapterId: String?,
        charOffset: Int,
        resegment: Boolean = true,
        applyUpdate: () -> Unit
    ) {
        val prevTransition = isTransitioningChapter
        val wasPlayingNotes = _notesAudioState.value.isPlaying && notesQueue.isNotEmpty()
        val activeNoteIdx = _notesAudioState.value.currentIndex
        if (shouldRestart) {
            isTransitioningChapter = true
        }
        try {
            if (shouldRestart) {
                pausePlaybackInternal(abandonFocus = false)
            }
            if (wasPlayingNotes) {
                stopNotesPcmPlayback()
                runCatching { tts?.stop() }
            } else if (_notesAudioState.value.isActive) {
                stopNotesPcmPlayback()
            }
            releaseOfflineMediaPlayerIfActive()
            applyUpdate()
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            if (resegment) {
                resegmentCurrentChapter()
            }
            if (shouldRestart && chapterId != null && currentSegments.isNotEmpty()) {
                val targetSegIdx = findSegmentIndexForCharOffset(charOffset)
                playLiveTtsFromSegment(chapterId, targetSegIdx)
            } else if (wasPlayingNotes && notesQueue.isNotEmpty()) {
                speakNoteAtIndex(activeNoteIdx)
            }
        } finally {
            isTransitioningChapter = prevTransition
            syncNotificationState(forceNotify = true)
        }
    }

    private fun pausePrefetchPreservingNextChapter(finishedChapterId: String) {
        preloadChapterJob?.cancel()
        preloadChapterJob = null
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = null
        val nextId = pendingNextChapter?.chapterId
        if (nextId != null && nextId != finishedChapterId) {
            chapterPrefetchCoordinator.pruneExceptChapters(setOf(nextId), pauseIfNotInKeep = false)
        } else {
            chapterPrefetchCoordinator.clearAll()
        }
    }

    private fun preparePrefetchForChapterSwitch(newChapterId: String) {
        preloadChapterJob?.cancel()
        preloadChapterJob = null
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = null
        if (cancelledPreloadChapterId != null && cancelledPreloadChapterId != newChapterId) {
            cancelledPreloadChapterId = null
        }
        val currentNext = pendingNextChapter
        if (currentNext?.chapterId == newChapterId) {
            pendingNextChapter = null
        }
        val keep = buildSet {
            add(newChapterId)
            pendingNextChapter?.chapterId?.let { add(it) }
        }
        val prevCoordChapter = chapterPrefetchCoordinator.currentChapterId()
        chapterPrefetchCoordinator.pruneExceptChapters(keep, pauseIfNotInKeep = true)
        if (prevCoordChapter != null && prevCoordChapter !in keep) {
            DownloadNotificationBridge.finishPreloadProgress(context)
        }
    }

    private fun resolvePreloadDisplayTitle(chapterId: String, chapterTitle: String): String {
        val clean = chapterTitle.trim()
        if (clean.isNotBlank()) return clean
        val pending = pendingNextChapter
        if (pending?.chapterId == chapterId && pending.chapterTitle.isNotBlank()) {
            return pending.chapterTitle.trim()
        }
        if (_state.value.activeChapterId == chapterId && currentChapterTitle.isNotBlank()) {
            return currentChapterTitle.trim()
        }
        return "Capítulo atual"
    }

    private fun buildPreloadProgressCallbacks(
        chapterId: String,
        chapterTitle: String,
        isNextChapter: Boolean,
        trackNotification: Boolean
    ): Pair<((Int, Int, Int) -> Unit)?, ((Int, Int, Boolean) -> Unit)?> {
        if (!trackNotification) return null to null
        val resolvedTitle = resolvePreloadDisplayTitle(chapterId, chapterTitle)
        val onProgress: (Int, Int, Int) -> Unit = { done, total, bufferedAhead ->
            DownloadNotificationBridge.updatePreloadProgress(
                context = context,
                chapterTitle = resolvedTitle,
                completed = done,
                total = total,
                isNextChapter = isNextChapter,
                forceNotify = (done == 0 || done >= total),
                bufferedAhead = bufferedAhead,
                onCancel = { cancelActivePreload(chapterId) }
            )
        }
        val onStopped: (Int, Int, Boolean) -> Unit = { done, total, finished ->
            val activeCoordChapter = chapterPrefetchCoordinator.currentChapterId()
            val switchedToAnotherRunning = activeCoordChapter != null &&
                activeCoordChapter != chapterId &&
                chapterPrefetchCoordinator.isRunning()
            if (!switchedToAnotherRunning) {
                DownloadNotificationBridge.finishPreloadProgress(
                    context = context,
                    chapterTitle = resolvedTitle,
                    completed = done,
                    total = total,
                    showCompletedNotice = (finished && total > 0),
                    isNextChapter = isNextChapter
                )
            }
        }
        return onProgress to onStopped
    }

    fun cancelActivePreload(chapterId: String? = null) {
        val targetId = chapterId ?: chapterPrefetchCoordinator.currentChapterId()
        if (!targetId.isNullOrBlank()) {
            cancelledPreloadChapterId = targetId
        }
        preloadChapterJob?.cancel()
        preloadChapterJob = null
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = null
        if (pendingNextChapter?.chapterId == targetId) {
            pendingNextChapter = null
        }
        if (targetId == null || chapterPrefetchCoordinator.currentChapterId() == targetId || !_state.value.isPlaying) {
            chapterPrefetchCoordinator.pause()
        }
        DownloadNotificationBridge.finishPreloadProgress(context)
    }

    private fun recentSegmentCacheKey(
        sessionTag: String,
        chapterId: String,
        segment: SegmentRange,
        spokenText: String
    ): String = "$sessionTag|$chapterId|${segment.index}|${segment.isDialogue}|${segment.text.hashCode()}|${spokenText.hashCode()}"

    private fun saveRecentAudioAsync(key: String, pcmBytes: ByteArray, leadingTrimmedMs: Long) {
        if (pcmBytes.size < 64) return
        val copy = pcmBytes.copyOf()
        scope.launch(Dispatchers.IO) {
            recentAudioCache.put(key, copy, leadingTrimmedMs)
        }
    }

    private fun applyLivePrefetchTuning(
        base: PrefetchEngineProfile,
        kind: PrefetchEngineKind,
        stopAtHorizon: Boolean,
        maxAheadOverride: Int?
    ): PrefetchEngineProfile {
        var tuned = base
        if (stopAtHorizon) {
            val horizon = maxAheadOverride ?: base.idlePreloadSegments
            tuned = tuned.copy(maxAheadSegments = horizon.coerceAtLeast(1))
        } else if (!preloadChaptersEnabled) {
            tuned = tuned.copy(maxAheadSegments = 1)
        }
        if (_state.value.isDownloadingAudio) {
            tuned = when (kind) {
                PrefetchEngineKind.ONLINE_MICROSOFT -> tuned.copy(
                    workerConcurrency = minOf(tuned.workerConcurrency, 2),
                    maxAheadSegments = minOf(tuned.maxAheadSegments, 6)
                )
                PrefetchEngineKind.ANDROID_EXTERNAL_FILE -> tuned.copy(
                    workerConcurrency = 1,
                    maxAheadSegments = minOf(tuned.maxAheadSegments, 2)
                )
                else -> tuned.copy(
                    maxAheadSegments = minOf(tuned.maxAheadSegments, 2)
                )
            }
        }
        return tuned
    }

    private fun androidPrefetchSessionTag(): String {
        val effNar = androidNarrationVoiceName.orEmpty()
        val effDia = if (dialogueVoiceEnabled) androidDialogueVoiceName.orEmpty() else "OFF"
        val trackPrefix = if (isTranslationTrackActive) "trans_${currentTranslationTargetLang}_" else ""
        return "android_${trackPrefix}${_state.value.activeEnginePackage.orEmpty()}_${_state.value.speechRate}_${_state.value.pitch}_${effNar}_${effDia}"
    }

    private fun neuralPrefetchSessionTag(): String {
        val effNarration = resolveEffectiveNeuralNarrationVoice(isTranslation = false)
        val effDialogue = if (dialogueVoiceEnabled) {
            neuralDialogueVoiceId.orEmpty()
        } else {
            "OFF"
        }
        val trackPrefix = if (isTranslationTrackActive) "trans_${currentTranslationTargetLang}_" else ""
        return "neural_v2_${trackPrefix}${_state.value.speechRate}_${_state.value.pitch}_${effNarration}_${effDialogue}_${voiceQuality.name}_${expressiveness.name}_${sentencePauseMs}"
    }

    private fun nativePrefetchSessionTag(): String {
        val effNarration = resolveEffectiveMsNarrationVoice(isTranslation = false)
        val effDialogue = if (dialogueVoiceEnabled) {
            msDialogueVoice
        } else {
            "OFF"
        }
        val trackPrefix = if (isTranslationTrackActive) "trans_${currentTranslationTargetLang}_" else ""
        return "online_${trackPrefix}${ttsOnlineBackend}_${_state.value.speechRate}_${_state.value.pitch}_${effNarration}_${effDialogue}"
    }

    private fun androidPrefetchKey(chapterId: String, segmentIndex: Int): String =
        "${androidPrefetchSessionTag()}_${chapterId}_$segmentIndex"

    private fun neuralPrefetchKey(chapterId: String, segmentIndex: Int): String =
        "${neuralPrefetchSessionTag()}_${chapterId}_$segmentIndex"

    private fun nativePrefetchKey(chapterId: String, segmentIndex: Int): String =
        "${nativePrefetchSessionTag()}_${chapterId}_$segmentIndex"

    private suspend fun synthesizeSegmentViaMicrosoftDecodedPcm(
        spokenText: String,
        voice: String,
        rate: Float,
        pitch: Float,
        isLive: Boolean = true,
        spokenMapping: SpokenTextMapping? = null
    ): PreparedOnlineSegment? {
        val cleanText = sanitizeTextForOnlineTts(spokenText)
        if (!hasSpeakableContent(cleanText)) return null
        val semaphore = if (isLive) msLiveSemaphore else msPrefetchSemaphore
        val timeoutMs = if (isLive) 28_000L else 18_000L
        // Release the network concurrency permit before running MediaCodec MP3 decoding so
        // upcoming WebSocket fetches overlap with local decoding and silence trimming.
        val msRes = semaphore.withPermit {
            withTimeoutOrNull(timeoutMs) {
                msClient.synthesizeSpeechToMp3WithBoundaries(
                    text = cleanText,
                    voiceShortName = voice,
                    speechRate = rate,
                    pitch = pitch
                ).getOrNull()
            }
        } ?: return null
        val pcm48k = MicrosoftTtsClient.decodeMp3ToMono48kPcm(msRes.mp3File) ?: return null
        if (pcm48k.size < 64) return null
        val (trimmedBytes, leadTrimMs) = trimNativePcmSilenceWithOffset(pcm48k)
        return PreparedOnlineSegment(
            pcmBytes = trimmedBytes,
            leadingTrimmedMs = leadTrimMs,
            wordBoundaries = msRes.wordBoundaries.takeIf { it.isNotEmpty() },
            boundariesDeferred = null,
            spokenMapping = spokenMapping
        )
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

    private fun scheduleOnlinePrefetchWindow(
        chapterId: String,
        fromIndex: Int,
        segmentsOverride: List<SegmentRange>? = null,
        stopAtHorizon: Boolean = false,
        maxAheadOverride: Int? = null,
        protectedChapterId: String? = null,
        allowWhilePlayingChapterId: String? = null,
        chapterTitle: String = "",
        isNextChapter: Boolean = false
    ) {
        if (!useMicrosoftOnline || isBilingualActive || !isNetworkAvailable()) return
        if (bypassOnlineForSession || onlineCooldownUntilMs > SystemClock.elapsedRealtime()) return
        val isPreloadCancelled = cancelledPreloadChapterId == chapterId
        if (stopAtHorizon && isPreloadCancelled) return
        val segments = segmentsOverride ?: currentSegments
        if (segments.isEmpty()) return

        val sessionTag = nativePrefetchSessionTag()
        if (!stopAtHorizon && (fromIndex >= segments.size ||
                chapterPrefetchCoordinator.isRangeBufferedOrSkipped(chapterId, fromIndex, segments.size) {
                    "${sessionTag}_${chapterId}_$it"
                })
        ) {
            if (preloadChaptersEnabled && !isPreloadCancelled) maybeStartPendingNextChapterPrefetch(chapterId)
            return
        }
        if (fromIndex >= segments.size) return

        // Direct Microsoft WebSocket (v2 Sec-MS-GEC token) is the primary path; Rust stays as fallback
        // and remains serialized by rustAudioSemaphore when invoked.
        val baseProfile = PrefetchEngineProfiles.forEngine(
            PrefetchEngineKind.ONLINE_MICROSOFT,
            userThreadOverride = prefetchThreadsOverride
        )
        val rawProfile = applyLivePrefetchTuning(baseProfile, PrefetchEngineKind.ONLINE_MICROSOFT, stopAtHorizon, maxAheadOverride)
        val profile = if (!stopAtHorizon && isPreloadCancelled) {
            rawProfile.copy(maxAheadSegments = 1)
        } else {
            rawProfile
        }
        val (onProgressCb, onStoppedCb) = buildPreloadProgressCallbacks(
            chapterId = chapterId,
            chapterTitle = chapterTitle,
            isNextChapter = isNextChapter,
            trackNotification = preloadChaptersEnabled && !isPreloadCancelled
        )
        val speechRate = _state.value.speechRate
        val pitch = _state.value.pitch
        val rateStr = formatRateOffset(speechRate)
        val pitchStr = formatPitchOffset(pitch)
        val backendSnapshot = ttsOnlineBackend
        val rulesSnapshot = pronunciationRules
        val epochSnapshot = voiceConfigEpoch.get()
        val msNarrationSnapshot = resolveEffectiveMsNarrationVoice(isTranslation = false)
        val dialogueEnabledSnapshot = dialogueVoiceEnabled
        val msDialogueSnapshot = msDialogueVoice

        chapterPrefetchCoordinator.startOrAdvance(
            chapterId = chapterId,
            nextIndex = fromIndex,
            totalSegments = segments.size,
            profile = profile,
            sessionTag = sessionTag,
            stopAtHorizon = stopAtHorizon,
            protectedChapterId = protectedChapterId,
            onChapterBuffered = if (!stopAtHorizon && preloadChaptersEnabled && !isPreloadCancelled) {
                { maybeStartPendingNextChapterPrefetch(chapterId) }
            } else null,
            onProgress = onProgressCb,
            onStopped = onStoppedCb,
            keyForIndex = { idx -> "${sessionTag}_${chapterId}_$idx" },
            shouldContinue = {
                val st = _state.value
                val playbackAllowed = when {
                    allowWhilePlayingChapterId != null ->
                        preloadChaptersEnabled && cancelledPreloadChapterId != chapterId && !st.isDownloadingAudio &&
                            (!st.isPlaying || st.activeChapterId == chapterId || st.activeChapterId == allowWhilePlayingChapterId)
                    stopAtHorizon ->
                        preloadChaptersEnabled && cancelledPreloadChapterId != chapterId &&
                            (!st.isPlaying || st.activeChapterId == chapterId)
                    else ->
                        st.isPlaying && st.activeChapterId == chapterId
                }
                playbackAllowed &&
                    voiceConfigEpoch.get() == epochSnapshot &&
                    nativePrefetchSessionTag() == sessionTag &&
                    useMicrosoftOnline &&
                    !isBilingualActive &&
                    !bypassOnlineForSession &&
                    onlineCooldownUntilMs <= SystemClock.elapsedRealtime() &&
                    isNetworkAvailable()
            },
            synthesize = { idx ->
                if (voiceConfigEpoch.get() != epochSnapshot || nativePrefetchSessionTag() != sessionTag) {
                    return@startOrAdvance null
                }
                val segment = segments.getOrNull(idx) ?: return@startOrAdvance null
                val voice = resolveMsVoiceForSegment(segment, dialogueEnabledSnapshot, msNarrationSnapshot, msDialogueSnapshot)
                val baseMapping = applyPronunciationRules(segment.text, rulesSnapshot)
                val spokenMapping = sanitizeOnlineTextWithMapping(baseMapping)
                val spokenText = spokenMapping.spokenText
                if (!hasSpeakableContent(spokenText)) return@startOrAdvance null

                val recentKey = recentSegmentCacheKey(sessionTag, chapterId, segment, spokenText)
                val recentHit = recentAudioCache.get(recentKey)
                if (recentHit != null) {
                    val cachedBounds = msClient.lookupCachedWordBoundaries(spokenText, voice, speechRate, pitch)
                    // Avoid firing a duplicate full-sentence WebSocket request during prefetch when
                    // the PCM is already cached; live playback uses cached boundaries or acoustic sync.
                    return@startOrAdvance SynthesizedSegment(
                        pcmBytes = recentHit.pcmBytes,
                        metadata = PrefetchSegmentMeta.Online(
                            leadingTrimmedMs = recentHit.leadingTrimmedMs,
                            wordBoundaries = cachedBounds,
                            boundariesDeferred = null,
                            spokenMapping = spokenMapping
                        )
                    )
                }

                val direct = synthesizeSegmentViaMicrosoftDecodedPcm(
                    spokenText = spokenText,
                    voice = voice,
                    rate = speechRate,
                    pitch = pitch,
                    isLive = false,
                    spokenMapping = spokenMapping
                )
                if (voiceConfigEpoch.get() != epochSnapshot || nativePrefetchSessionTag() != sessionTag) {
                    return@startOrAdvance null
                }
                val prepared = direct ?: run {
                    if (backendSnapshot == "MICROSOFT" || preferDirectMsForSession || !EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
                        return@run null
                    }
                    val cachedBounds = msClient.lookupCachedWordBoundaries(spokenText, voice, speechRate, pitch)
                    val rustAttempt = synthesizeSegmentViaRustOnce(
                        requestIdPrefix = "glowtts_pre_$idx",
                        spokenText = spokenText,
                        voice = voice,
                        rateStr = rateStr,
                        pitchStr = pitchStr
                    )
                    val rustRes = rustAttempt.getOrNull()
                    if (rustRes != null && rustRes.first.size >= 64) {
                        val boundsDeferred = if (cachedBounds == null) {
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
                        null
                    }
                }
                if (voiceConfigEpoch.get() != epochSnapshot || nativePrefetchSessionTag() != sessionTag) {
                    return@startOrAdvance null
                }
                prepared?.let { seg ->
                    saveRecentAudioAsync(recentKey, seg.pcmBytes, seg.leadingTrimmedMs)
                    SynthesizedSegment(
                        pcmBytes = seg.pcmBytes,
                        metadata = PrefetchSegmentMeta.Online(
                            leadingTrimmedMs = seg.leadingTrimmedMs,
                            wordBoundaries = seg.wordBoundaries,
                            boundariesDeferred = seg.boundariesDeferred,
                            spokenMapping = seg.spokenMapping
                        )
                    )
                }
            }
        )
    }

    private fun bindAudioTrackForTelemetry(track: AudioTrack) {
        if (trackedAudioTrackRef !== track) {
            trackedAudioTrackRef = track
            val isBt = runCatching {
                audioManager.isBluetoothA2dpOn || audioManager.isBluetoothScoOn
            }.getOrDefault(false)
            calibratedHalLatencyFrames = if (isBt) {
                (NATIVE_PCM_SAMPLE_RATE * 320L) / 1000L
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
                    val measuredLatency = (rawHead - ts.framePosition).coerceIn(0L, NATIVE_PCM_SAMPLE_RATE.toLong())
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
        // Do not advance lastReportedTrackFrames while AudioFlinger is still priming its HAL/BT pipeline.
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

    private fun acquirePlaybackWakeLock() {
        runCatching {
            val wl = playbackWakeLock ?: powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "GlowReader::TtsPlaybackWakeLock"
            ).apply {
                setReferenceCounted(false)
                playbackWakeLock = this
            }
            val now = SystemClock.elapsedRealtime()
            if (!wl.isHeld || now - lastPlaybackWakeLockAcquireMs >= 60L * 60L * 1000L) {
                wl.acquire(4L * 60L * 60L * 1000L)
                lastPlaybackWakeLockAcquireMs = now
            }
        }
    }

    private fun releasePlaybackWakeLock() {
        lastPlaybackWakeLockAcquireMs = 0L
        runCatching {
            playbackWakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        acquirePlaybackWakeLock()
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
        releasePlaybackWakeLock()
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

    fun updateSkippedTtsWords(words: List<String>) {
        val cleaned = words.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (skippedTtsWords == cleaned) return
        skippedTtsWords = cleaned
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
    }

    fun updateBilingualVoiceConfig(
        autoVoice: Boolean,
        translatedMsVoiceShortName: String,
        translatedAndroidVoiceName: String,
        translatedNeuralVoiceId: String = "",
        translatedDialogueEnabled: Boolean = dialogueVoiceEnabled,
        translatedMsDialogueVoiceShortName: String = "",
        translatedAndroidDialogueVoiceName: String = "",
        translatedNeuralDialogueVoiceId: String = ""
    ) {
        val cleanMs = translatedMsVoiceShortName.trim().takeIf { it.isNotEmpty() }
        val cleanAndroid = translatedAndroidVoiceName.trim().takeIf { it.isNotEmpty() }
        val cleanNeural = translatedNeuralVoiceId.trim().takeIf { it.isNotEmpty() }
        val cleanMsDia = translatedMsDialogueVoiceShortName.trim().takeIf { it.isNotEmpty() }
        val cleanAndroidDia = translatedAndroidDialogueVoiceName.trim().takeIf { it.isNotEmpty() }
        val cleanNeuralDia = translatedNeuralDialogueVoiceId.trim().takeIf { it.isNotEmpty() }
        val changed = bilingualAutoVoice != autoVoice ||
            translatedMsVoice != cleanMs ||
            translatedAndroidVoice != cleanAndroid ||
            translatedNeuralVoice != cleanNeural ||
            translatedDialogueVoiceEnabled != translatedDialogueEnabled ||
            translatedMsDialogueVoice != cleanMsDia ||
            translatedAndroidDialogueVoice != cleanAndroidDia ||
            translatedNeuralDialogueVoice != cleanNeuralDia
        val dialogueChanged = translatedDialogueVoiceEnabled != translatedDialogueEnabled ||
            translatedMsDialogueVoice != cleanMsDia ||
            translatedAndroidDialogueVoice != cleanAndroidDia ||
            translatedNeuralDialogueVoice != cleanNeuralDia
        bilingualAutoVoice = autoVoice
        translatedMsVoice = cleanMs
        translatedAndroidVoice = cleanAndroid
        translatedNeuralVoice = cleanNeural
        translatedDialogueVoiceEnabled = translatedDialogueEnabled
        translatedMsDialogueVoice = cleanMsDia
        translatedAndroidDialogueVoice = cleanAndroidDia
        translatedNeuralDialogueVoice = cleanNeuralDia
        if (changed) {
            voiceConfigEpoch.incrementAndGet()
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            if (_state.value.isPlaying && isBilingualActive) {
                val curChId = _state.value.activeChapterId
                val segIdx = _state.value.currentSegmentIndex
                if (!curChId.isNullOrBlank()) {
                    val curPhase = _state.value.activeBilingualPhase ?: "ORIGINAL"
                    playBilingualSegment(curChId, segIdx, curPhase)
                }
            }
        }
    }

    fun switchTtsSource(
        microsoftOnline: Boolean,
        neuralOffline: Boolean,
        onlineBackend: String? = null,
        systemEnginePackage: String? = null,
        preferredAndroidVoice: String? = null,
        forceReinitSystemEngine: Boolean = false,
        resetDialogueVoice: Boolean = false,
        dialogueVoiceEnabledOverride: Boolean? = null,
        initSystemEngineIfNeeded: Boolean = true
    ) {
        val targetNeural = neuralOffline
        val targetOnline = !neuralOffline && microsoftOnline
        val targetBackend = onlineBackend?.let {
            if (it.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
        } ?: ttsOnlineBackend
        val targetPkgResolved = systemEnginePackage?.trim()?.takeIf { it.isNotBlank() }
            ?: _state.value.activeEnginePackage

        val sameModeAndBackend = useNeuralOffline == targetNeural &&
            useMicrosoftOnline == targetOnline &&
            ttsOnlineBackend == targetBackend
        val sameDialogueReset = !resetDialogueVoice || androidDialogueVoiceName == null
        val sameDialogueEnabled = dialogueVoiceEnabledOverride == null ||
            dialogueVoiceEnabled == dialogueVoiceEnabledOverride
        if (sameModeAndBackend && sameDialogueReset && sameDialogueEnabled && !forceReinitSystemEngine) {
            if (targetNeural || targetOnline || !initSystemEngineIfNeeded) {
                return
            }
            val systemReadyOrInitializing = (tts != null && _state.value.isReady &&
                (targetPkgResolved.isNullOrBlank() || targetPkgResolved == _state.value.activeEnginePackage)) ||
                (isInitializingSystemEngine && targetPkgResolved == initializingEnginePackage)
            if (systemReadyOrInitializing) {
                return
            }
        }

        val prevTransition = isTransitioningChapter
        val curChId = _state.value.activeChapterId
        val wasPlayingChapter = (_state.value.isPlaying && !isBilingualActive) ||
            (pendingResumeChapterId != null && pendingResumeChapterId == curChId)
        val wasPlayingNotes = _notesAudioState.value.isPlaying && notesQueue.isNotEmpty()
        val activeNoteIdx = _notesAudioState.value.currentIndex
        val savedOffset = resolveActiveCharOffset()

        if (wasPlayingChapter) {
            isTransitioningChapter = true
        }
        try {
            if (wasPlayingChapter) {
                pausePlaybackInternal(abandonFocus = false)
            }
            if (wasPlayingNotes) {
                stopNotesPcmPlayback()
                runCatching { tts?.stop() }
            } else if (_notesAudioState.value.isActive) {
                stopNotesPcmPlayback()
            }
            releaseOfflineMediaPlayerIfActive()

            engineSupportsRangeStart = false
            useNeuralOffline = targetNeural
            useMicrosoftOnline = targetOnline
            ttsOnlineBackend = targetBackend
            if (dialogueVoiceEnabledOverride != null) {
                dialogueVoiceEnabled = dialogueVoiceEnabledOverride
            }
            if (resetDialogueVoice) {
                androidDialogueVoiceName = null
            }
            resetOnlineSessionHealth(resetRustFallback = true)
            clearNativePrefetchCache()
            prefetchedMsSegments.clear()
            resegmentCurrentChapter()

            val targetSegIdx = if (curChId != null && currentSegments.isNotEmpty()) {
                findSegmentIndexForCharOffset(savedOffset)
            } else {
                0
            }
            _state.update {
                it.copy(
                    isNeuralOfflineMode = targetNeural,
                    isMicrosoftOnlineMode = targetOnline,
                    ttsOnlineBackend = targetBackend,
                    isOfflineAudioMode = false,
                    statusMessage = null,
                    totalSegments = currentSegments.size,
                    currentSegmentIndex = if (curChId != null && currentSegments.isNotEmpty()) {
                        targetSegIdx
                    } else {
                        it.currentSegmentIndex
                    }
                )
            }

            if (!targetNeural && !targetOnline) {
                val needInit = initSystemEngineIfNeeded && (
                    forceReinitSystemEngine ||
                        tts == null ||
                        !_state.value.isReady ||
                        (!targetPkgResolved.isNullOrBlank() && targetPkgResolved != _state.value.activeEnginePackage)
                    )
                if (needInit) {
                    val resumeCh = if (wasPlayingChapter && curChId != null) curChId else null
                    val resumeOff = if (resumeCh != null) savedOffset else null
                    pendingResumeChapterId = resumeCh
                    pendingResumeCharOffset = resumeOff
                    initEngine(
                        enginePackage = targetPkgResolved,
                        preferredVoiceName = preferredAndroidVoice,
                        resumeChapterId = resumeCh,
                        resumeCharOffset = resumeOff
                    )
                } else {
                    pendingResumeChapterId = null
                    pendingResumeCharOffset = null
                    if (wasPlayingChapter && curChId != null && currentSegments.isNotEmpty()) {
                        playLiveTtsFromSegment(curChId, targetSegIdx)
                    } else if (wasPlayingNotes && notesQueue.isNotEmpty()) {
                        speakNoteAtIndex(activeNoteIdx)
                    }
                }
            } else {
                pendingResumeChapterId = null
                pendingResumeCharOffset = null
                if (wasPlayingChapter && curChId != null && currentSegments.isNotEmpty()) {
                    playLiveTtsFromSegment(curChId, targetSegIdx)
                } else if (wasPlayingNotes && notesQueue.isNotEmpty()) {
                    speakNoteAtIndex(activeNoteIdx)
                }
            }
        } finally {
            isTransitioningChapter = prevTransition
            syncNotificationState(forceNotify = true)
        }
    }

    fun setEngineSource(microsoftOnline: Boolean) {
        val turningOffNeural = microsoftOnline && useNeuralOffline
        if (useMicrosoftOnline != microsoftOnline || turningOffNeural) {
            val wasPlayingChapter = _state.value.isPlaying && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val savedOffset = resolveActiveCharOffset()
            restartForVoiceOrSettingChange(
                shouldRestart = wasPlayingChapter,
                chapterId = curChId,
                charOffset = savedOffset,
                resegment = true
            ) {
                engineSupportsRangeStart = false
                useMicrosoftOnline = microsoftOnline
                if (microsoftOnline) useNeuralOffline = false
                resetOnlineSessionHealth(resetRustFallback = true)
                _state.update {
                    it.copy(
                        isMicrosoftOnlineMode = microsoftOnline,
                        isNeuralOfflineMode = useNeuralOffline,
                        isOfflineAudioMode = false,
                        statusMessage = null
                    )
                }
            }
            _state.update { it.copy(totalSegments = currentSegments.size) }
        }
    }

    fun setNeuralOfflineEnabled(enabled: Boolean) {
        if (useNeuralOffline != enabled) {
            val wasPlayingChapter = _state.value.isPlaying && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val savedOffset = resolveActiveCharOffset()
            restartForVoiceOrSettingChange(
                shouldRestart = wasPlayingChapter,
                chapterId = curChId,
                charOffset = savedOffset,
                resegment = true
            ) {
                engineSupportsRangeStart = false
                useNeuralOffline = enabled
                if (enabled) useMicrosoftOnline = false
                _state.update {
                    it.copy(
                        isNeuralOfflineMode = enabled,
                        isMicrosoftOnlineMode = useMicrosoftOnline,
                        isOfflineAudioMode = false,
                        statusMessage = null
                    )
                }
            }
            _state.update { it.copy(totalSegments = currentSegments.size) }
        }
    }

    fun setNeuralVoices(narrationVoiceId: String, dialogueVoiceId: String?) {
        val safeNar = narrationVoiceId.trim().ifBlank { "paradee:pf_dora" }
        val safeDia = dialogueVoiceId?.trim()?.ifBlank { null }
        if (neuralNarrationVoiceId != safeNar || neuralDialogueVoiceId != safeDia) {
            val wasPlayingNeural = _state.value.isPlaying && useNeuralOffline && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val savedOffset = resolveActiveCharOffset()
            restartForVoiceOrSettingChange(
                shouldRestart = wasPlayingNeural,
                chapterId = curChId,
                charOffset = savedOffset,
                resegment = true
            ) {
                neuralNarrationVoiceId = safeNar
                neuralDialogueVoiceId = safeDia
                _state.update {
                    it.copy(
                        neuralVoiceId = safeNar,
                        neuralDialogueVoiceId = safeDia,
                        isOfflineAudioMode = false,
                        statusMessage = null
                    )
                }
            }
            _state.update { it.copy(totalSegments = currentSegments.size) }
        }
    }

    fun setVoiceQuality(quality: TtsVoiceQuality) {
        if (voiceQuality != quality) {
            voiceQuality = quality
            clearNativePrefetchCache()
        }
    }

    fun setExpressiveness(mode: TtsExpressiveness) {
        if (expressiveness != mode) {
            expressiveness = mode
            clearNativePrefetchCache()
        }
    }

    fun setSentencePauseMs(pauseMs: Int) {
        val clamped = pauseMs.coerceIn(50, 800)
        if (sentencePauseMs != clamped) {
            sentencePauseMs = clamped
            clearNativePrefetchCache()
        }
    }

    fun updateLanguageLearningAudioConfig(
        shadowingPauseMs: Int,
        originalRateMul: Float,
        translationRateMul: Float,
        cyclePatternId: String,
        sentenceRepeatCount: Int
    ) {
        languageShadowingPauseMs = shadowingPauseMs.coerceIn(0, 8000)
        languageOriginalSpeechRateMul = originalRateMul.coerceIn(0.6f, 1.4f)
        languageTranslationSpeechRateMul = translationRateMul.coerceIn(0.7f, 1.6f)
        languageBilingualCyclePattern = BilingualCyclePattern.fromId(cyclePatternId)
        languageSentenceRepeatCount = sentenceRepeatCount.coerceIn(1, 5)
    }

    private fun resolveBilingualSteps(hasTranslation: Boolean): List<BilingualCycleStep> =
        LanguageLearningEngine.expandBilingualCycleSteps(
            pattern = languageBilingualCyclePattern,
            sentenceRepeatCount = languageSentenceRepeatCount,
            hasTranslation = hasTranslation
        )

    private fun resolveEffectiveBilingualSpeechRate(step: BilingualCycleStep): Float {
        val langMul = if (step.phase == BilingualPhaseKind.TRANSLATION) {
            languageTranslationSpeechRateMul
        } else {
            languageOriginalSpeechRateMul
        }
        return (_state.value.speechRate * langMul * step.speedFactor).coerceIn(0.5f, 2.5f)
    }

    private suspend fun advanceBilingualCycle(
        chapterId: String,
        segmentIndex: Int,
        gen: Long,
        completedStep: BilingualCycleStep,
        hasTranslation: Boolean
    ) {
        if (gen != playbackGeneration || !_state.value.isPlaying) return
        val pauseMs = if (completedStep.phase == BilingualPhaseKind.ORIGINAL) {
            languageShadowingPauseMs.toLong()
        } else {
            0L
        }
        if (pauseMs > 0L) {
            delay(pauseMs)
            if (gen != playbackGeneration || !_state.value.isPlaying) return
        }
        val steps = resolveBilingualSteps(hasTranslation)
        val nextStepIdx = bilingualCycleStepIndex + 1
        if (nextStepIdx < steps.size) {
            val nextStep = steps[nextStepIdx]
            val nextPhase = if (nextStep.phase == BilingualPhaseKind.TRANSLATION) "TRANSLATION" else "ORIGINAL"
            playBilingualSegment(
                chapterId = chapterId,
                segmentIndex = segmentIndex,
                phase = nextPhase,
                cycleStepIndex = nextStepIdx
            )
        } else {
            val nextIdx = segmentIndex + 1
            if (nextIdx < currentSegments.size) {
                playBilingualSegment(
                    chapterId = chapterId,
                    segmentIndex = nextIdx,
                    phase = "ORIGINAL",
                    cycleStepIndex = 0
                )
            } else {
                finishBilingualPlayback()
            }
        }
    }

    fun setPreloadChaptersEnabled(enabled: Boolean) {
        preloadChaptersEnabled = enabled
        if (enabled) {
            cancelledPreloadChapterId = null
        } else {
            preloadChapterJob?.cancel()
            preloadChapterJob = null
            nextChapterPreloadJob?.cancel()
            nextChapterPreloadJob = null
            pendingNextChapter = null
            chapterPrefetchCoordinator.pause()
            DownloadNotificationBridge.finishPreloadProgress(context)
        }
    }

    fun setPrefetchThreads(threads: Int) {
        val safe = threads.coerceIn(0, 4)
        if (prefetchThreadsOverride == safe) return
        prefetchThreadsOverride = safe
        if (preloadChaptersEnabled && _state.value.isPlaying) {
            resumeActiveChapterPreload(currentChapterTitle)
        }
    }

    fun resumeActiveChapterPreload(chapterTitle: String = "") {
        val st = _state.value
        val activeId = st.activeChapterId ?: return
        if (!preloadChaptersEnabled || !st.isPlaying || st.isOfflineAudioMode || isBilingualActive) return
        if (cancelledPreloadChapterId == activeId) {
            cancelledPreloadChapterId = null
        }
        if (chapterTitle.isNotBlank()) {
            currentChapterTitle = chapterTitle
        }
        val nextIdx = (st.currentSegmentIndex + 1).coerceAtLeast(0)
        if (currentSegments.isEmpty() || nextIdx >= currentSegments.size) {
            maybeStartPendingNextChapterPrefetch(activeId)
            return
        }
        when {
            useNeuralOffline -> scheduleNeuralPrefetchWindow(
                chapterId = activeId,
                fromIndex = nextIdx,
                chapterTitle = chapterTitle
            )
            useMicrosoftOnline -> scheduleOnlinePrefetchWindow(
                chapterId = activeId,
                fromIndex = nextIdx,
                chapterTitle = chapterTitle
            )
            else -> {
                val eng = tts ?: return
                scheduleAndroidPrefetchWindow(
                    engine = eng,
                    chapterId = activeId,
                    fromIndex = nextIdx,
                    networkAvailable = isNetworkAvailable(),
                    chapterTitle = chapterTitle
                )
            }
        }
    }

    /**
     * Registers the chapter/page that follows the currently playing one so workers automatically
     * start buffering its opening segments once the current chapter finishes buffering.
     */
    fun queueNextChapterPreload(
        chapterId: String,
        chapterText: String,
        mediaRanges: List<IntRange> = emptyList(),
        chapterTitle: String = ""
    ) {
        if (!preloadChaptersEnabled || chapterText.isBlank() || isBilingualActive) {
            pendingNextChapter = null
            return
        }
        val next = PendingNextChapter(chapterId, chapterText, mediaRanges, chapterTitle)
        pendingNextChapter = next
        val st = _state.value
        if (st.isPlaying) {
            val activeId = st.activeChapterId
            if (activeId != null && activeId != chapterId && currentSegments.isNotEmpty()) {
                val activeTag = when {
                    useNeuralOffline -> neuralPrefetchSessionTag()
                    useMicrosoftOnline -> nativePrefetchSessionTag()
                    else -> androidPrefetchSessionTag()
                }
                val nextIdx = (st.currentSegmentIndex + 1).coerceAtLeast(0)
                if (nextIdx >= currentSegments.size ||
                    chapterPrefetchCoordinator.isRangeBufferedOrSkipped(activeId, nextIdx, currentSegments.size) {
                        "${activeTag}_${activeId}_$it"
                    }
                ) {
                    maybeStartPendingNextChapterPrefetch(activeId)
                }
            }
        }
    }

    private fun maybeStartPendingNextChapterPrefetch(currentChapterId: String) {
        if (!preloadChaptersEnabled || isBilingualActive || _state.value.isDownloadingAudio) return
        val next = pendingNextChapter ?: return
        if (next.chapterId == currentChapterId || cancelledPreloadChapterId == next.chapterId) return
        if (chapterPrefetchCoordinator.currentChapterId() == next.chapterId && chapterPrefetchCoordinator.isRunning()) return
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = scope.launch(Dispatchers.IO) {
            val segments = segmentText(
                next.chapterText,
                if (readFiguresAndTables) emptyList() else next.mediaRanges,
                detectDialogue = true
            ).ifEmpty { segmentText(next.chapterText, detectDialogue = true) }
            val st = _state.value
            if (segments.isEmpty() || !isActive || !preloadChaptersEnabled || st.isDownloadingAudio) return@launch
            if (cancelledPreloadChapterId == next.chapterId) return@launch
            if (st.isPlaying && st.activeChapterId != currentChapterId) return@launch
            val nextHorizon = 12
            when {
                useNeuralOffline -> scheduleNeuralPrefetchWindow(
                    chapterId = next.chapterId,
                    fromIndex = 0,
                    segmentsOverride = segments,
                    stopAtHorizon = true,
                    maxAheadOverride = nextHorizon,
                    protectedChapterId = currentChapterId,
                    allowWhilePlayingChapterId = currentChapterId,
                    chapterTitle = next.chapterTitle,
                    isNextChapter = true
                )
                useMicrosoftOnline -> scheduleOnlinePrefetchWindow(
                    chapterId = next.chapterId,
                    fromIndex = 0,
                    segmentsOverride = segments,
                    stopAtHorizon = true,
                    maxAheadOverride = nextHorizon,
                    protectedChapterId = currentChapterId,
                    allowWhilePlayingChapterId = currentChapterId,
                    chapterTitle = next.chapterTitle,
                    isNextChapter = true
                )
                else -> {
                    val eng = tts ?: return@launch
                    scheduleAndroidPrefetchWindow(
                        engine = eng,
                        chapterId = next.chapterId,
                        fromIndex = 0,
                        networkAvailable = isNetworkAvailable(),
                        segmentsOverride = segments,
                        stopAtHorizon = true,
                        maxAheadOverride = nextHorizon,
                        protectedChapterId = currentChapterId,
                        allowWhilePlayingChapterId = currentChapterId,
                        chapterTitle = next.chapterTitle,
                        isNextChapter = true
                    )
                }
            }
        }
    }

    fun preloadChapterSegments(
        chapterId: String,
        chapterText: String,
        mediaRanges: List<IntRange> = emptyList(),
        chapterTitle: String = "",
        fromUserToggle: Boolean = false,
        startCharOffset: Int = 0
    ) {
        if (!preloadChaptersEnabled || chapterText.isBlank() || isBilingualActive) return
        if (cancelledPreloadChapterId == chapterId) {
            cancelledPreloadChapterId = null
        }
        // Do not disturb the active chapter's continuous generation while playback is running;
        // if triggered by toggling preload ON, kick off continuous prefetch for the active chapter.
        if (_state.value.isPlaying) {
            if (fromUserToggle) {
                resumeActiveChapterPreload(chapterTitle)
            }
            return
        }
        preloadChapterJob?.cancel()
        preloadChapterJob = scope.launch(Dispatchers.IO) {
            val segments = segmentText(
                chapterText,
                if (readFiguresAndTables) emptyList() else mediaRanges,
                detectDialogue = true
            ).ifEmpty { segmentText(chapterText, detectDialogue = true) }
            if (segments.isEmpty() || !isActive || _state.value.isPlaying || !preloadChaptersEnabled) return@launch
            val fromIndex = when {
                _state.value.activeChapterId == chapterId && currentSegments.size == segments.size && startCharOffset <= 0 ->
                    _state.value.currentSegmentIndex.coerceIn(0, segments.lastIndex)
                startCharOffset > 0 ->
                    segments.indexOfFirst { it.endChar > startCharOffset }.let { if (it >= 0) it else 0 }
                else -> 0
            }
            val remaining = (segments.size - fromIndex).coerceAtLeast(0)
            if (remaining <= 0) return@launch
            val maxAhead = if (fromUserToggle) minOf(remaining, 24) else null
            if (fromUserToggle) {
                val (sessionTag, targetCount) = when {
                    useNeuralOffline -> {
                        val base = PrefetchEngineProfiles.forEngine(
                            PrefetchEngineKind.NEURAL_OFFLINE,
                            userThreadOverride = prefetchThreadsOverride
                        )
                        neuralPrefetchSessionTag() to minOf(remaining, maxAhead ?: base.idlePreloadSegments)
                    }
                    useMicrosoftOnline -> {
                        val base = PrefetchEngineProfiles.forEngine(
                            PrefetchEngineKind.ONLINE_MICROSOFT,
                            userThreadOverride = prefetchThreadsOverride
                        )
                        nativePrefetchSessionTag() to minOf(remaining, maxAhead ?: base.idlePreloadSegments)
                    }
                    else -> {
                        val base = PrefetchEngineProfiles.forEngine(
                            PrefetchEngineKind.ANDROID_EXTERNAL_FILE,
                            userThreadOverride = prefetchThreadsOverride
                        )
                        androidPrefetchSessionTag() to minOf(remaining, maxAhead ?: base.idlePreloadSegments)
                    }
                }
                if (targetCount > 0 && (fromIndex until (fromIndex + targetCount)).all {
                        chapterPrefetchCoordinator.hasBuffered("${sessionTag}_${chapterId}_$it")
                    }
                ) {
                    DownloadNotificationBridge.finishPreloadProgress(
                        context = context,
                        chapterTitle = resolvePreloadDisplayTitle(chapterId, chapterTitle),
                        completed = targetCount,
                        total = targetCount,
                        showCompletedNotice = true,
                        isNextChapter = false
                    )
                    return@launch
                }
            }
            when {
                useNeuralOffline -> scheduleNeuralPrefetchWindow(
                    chapterId = chapterId,
                    fromIndex = fromIndex,
                    segmentsOverride = segments,
                    stopAtHorizon = true,
                    maxAheadOverride = maxAhead,
                    chapterTitle = chapterTitle
                )
                useMicrosoftOnline -> scheduleOnlinePrefetchWindow(
                    chapterId = chapterId,
                    fromIndex = fromIndex,
                    segmentsOverride = segments,
                    stopAtHorizon = true,
                    maxAheadOverride = maxAhead,
                    chapterTitle = chapterTitle
                )
                else -> {
                    val eng = tts
                    if (eng == null) {
                        pendingAndroidIdlePreload = {
                            preloadChapterSegments(
                                chapterId = chapterId,
                                chapterText = chapterText,
                                mediaRanges = mediaRanges,
                                chapterTitle = chapterTitle,
                                fromUserToggle = fromUserToggle,
                                startCharOffset = startCharOffset
                            )
                        }
                        if (fromUserToggle && !hasRequestedEngineInit) {
                            withContext(Dispatchers.Main.immediate) {
                                initEngine(_state.value.activeEnginePackage)
                            }
                        }
                        return@launch
                    }
                    scheduleAndroidPrefetchWindow(
                        engine = eng,
                        chapterId = chapterId,
                        fromIndex = fromIndex,
                        networkAvailable = isNetworkAvailable(),
                        segmentsOverride = segments,
                        stopAtHorizon = true,
                        maxAheadOverride = maxAhead,
                        chapterTitle = chapterTitle
                    )
                }
            }
        }
    }

    private fun resolveEffectiveNeuralNarrationVoice(
        isTranslation: Boolean = false,
        textHint: String? = null
    ): String = if (!isTranslation) {
        neuralNarrationVoiceId.ifBlank { "paradee:pf_dora" }
    } else {
        TranslationVoiceResolver.resolveNeuralVoice(
            autoVoice = bilingualAutoVoice,
            manualVoiceId = translatedNeuralVoice,
            fallbackNarrationVoiceId = neuralNarrationVoiceId,
            targetLangLabel = currentTranslationTargetLang,
            isVoiceReady = { id -> neuralEngine.isVoiceReadyForSynthesis(id) },
            textHint = textHint
        )
    }

    private fun resolveEffectiveNeuralDialogueVoice(
        isTranslation: Boolean = false,
        narrationVoice: String = resolveEffectiveNeuralNarrationVoice(isTranslation),
        textHint: String? = null
    ): String? = if (!isTranslation) {
        neuralDialogueVoiceId
    } else {
        TranslationVoiceResolver.resolveNeuralDialogueVoice(
            autoVoice = bilingualAutoVoice,
            dialogueEnabled = translatedDialogueVoiceEnabled,
            manualDialogueVoiceId = translatedNeuralDialogueVoice,
            fallbackDialogueVoiceId = neuralDialogueVoiceId,
            effectiveNarrationVoiceId = narrationVoice,
            targetLangLabel = currentTranslationTargetLang,
            isVoiceReady = { id -> neuralEngine.isVoiceReadyForSynthesis(id) },
            textHint = textHint
        )
    }

    private fun resolveNeuralVoiceForSegment(
        segment: SegmentRange,
        dialogueEnabled: Boolean = dialogueVoiceEnabled,
        narrationVoice: String = resolveEffectiveNeuralNarrationVoice(isTranslation = false),
        dialogueVoice: String? = resolveEffectiveNeuralDialogueVoice(isTranslation = false, narrationVoice = narrationVoice)
    ): String =
        if (dialogueEnabled && segment.isDialogue && !dialogueVoice.isNullOrBlank()) {
            dialogueVoice
        } else {
            narrationVoice.ifBlank { "paradee:pf_dora" }
        }

    fun setOnlineBackend(backend: String) {
        val clean = if (backend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
        if (ttsOnlineBackend != clean) {
            val wasPlayingOnline = _state.value.isPlaying && useMicrosoftOnline && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val savedOffset = resolveActiveCharOffset()
            restartForVoiceOrSettingChange(
                shouldRestart = wasPlayingOnline,
                chapterId = curChId,
                charOffset = savedOffset,
                resegment = false
            ) {
                ttsOnlineBackend = clean
                resetOnlineSessionHealth(resetRustFallback = true)
                _state.update {
                    it.copy(
                        ttsOnlineBackend = clean,
                        isOfflineAudioMode = false,
                        statusMessage = null
                    )
                }
            }
        }
    }

    fun setMicrosoftVoices(narrationShortName: String, dialogueShortName: String) {
        val safeNar = narrationShortName.trim().ifBlank { "pt-BR-FranciscaNeural" }
        val safeDia = dialogueShortName.trim().ifBlank { "pt-BR-AntonioNeural" }
        if (msNarrationVoice != safeNar || msDialogueVoice != safeDia) {
            val wasPlayingOnline = _state.value.isPlaying && useMicrosoftOnline && !isBilingualActive
            val curChId = _state.value.activeChapterId
            val savedOffset = resolveActiveCharOffset()
            restartForVoiceOrSettingChange(
                shouldRestart = wasPlayingOnline,
                chapterId = curChId,
                charOffset = savedOffset,
                resegment = true
            ) {
                msNarrationVoice = safeNar
                msDialogueVoice = safeDia
                resetOnlineSessionHealth(resetRustFallback = false)
                _state.update {
                    it.copy(
                        msNarrationVoiceShortName = safeNar,
                        msDialogueVoiceShortName = safeDia,
                        isOfflineAudioMode = false,
                        statusMessage = null
                    )
                }
            }
            _state.update { it.copy(totalSegments = currentSegments.size) }
        }
    }

    fun setDialogueVoiceConfig(enabled: Boolean, androidDialogueVoice: String?) {
        val cleanAndroidDia = androidDialogueVoice?.trim()?.ifBlank { null }
        if (dialogueVoiceEnabled == enabled && androidDialogueVoiceName == cleanAndroidDia) return
        val wasPlaying = _state.value.isPlaying && !isBilingualActive
        val curChId = _state.value.activeChapterId
        val savedOffset = resolveActiveCharOffset()
        restartForVoiceOrSettingChange(
            shouldRestart = wasPlaying,
            chapterId = curChId,
            charOffset = savedOffset,
            resegment = true
        ) {
            dialogueVoiceEnabled = enabled
            androidDialogueVoiceName = cleanAndroidDia
            resetOnlineSessionHealth(resetRustFallback = false)
            engineSupportsRangeStart = false
            _state.update {
                it.copy(
                    isDialogueVoiceEnabled = enabled,
                    androidDialogueVoiceName = cleanAndroidDia,
                    isOfflineAudioMode = false,
                    statusMessage = null
                )
            }
        }
        _state.update { it.copy(totalSegments = currentSegments.size) }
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

    private fun resolveEffectiveMsNarrationVoice(
        isTranslation: Boolean = false,
        textHint: String? = null
    ): String = if (!isTranslation) {
        msNarrationVoice.ifBlank { "pt-BR-FranciscaNeural" }
    } else {
        TranslationVoiceResolver.resolveMsVoice(
            autoVoice = bilingualAutoVoice,
            manualVoiceShortName = translatedMsVoice,
            fallbackNarrationVoice = msNarrationVoice,
            targetLangLabel = currentTranslationTargetLang,
            availableVoices = _state.value.availableMsVoices,
            textHint = textHint
        )
    }

    private fun resolveEffectiveMsDialogueVoice(
        isTranslation: Boolean = false,
        narrationVoice: String = resolveEffectiveMsNarrationVoice(isTranslation),
        textHint: String? = null
    ): String = if (!isTranslation) {
        msDialogueVoice
    } else {
        TranslationVoiceResolver.resolveMsDialogueVoice(
            autoVoice = bilingualAutoVoice,
            dialogueEnabled = translatedDialogueVoiceEnabled,
            manualDialogueShortName = translatedMsDialogueVoice,
            fallbackDialogueVoice = msDialogueVoice,
            effectiveNarrationVoice = narrationVoice,
            targetLangLabel = currentTranslationTargetLang,
            availableVoices = _state.value.availableMsVoices,
            textHint = textHint
        )
    }

    private fun resolveMsVoiceForSegment(
        segment: SegmentRange,
        dialogueEnabled: Boolean = dialogueVoiceEnabled,
        narrationVoice: String = resolveEffectiveMsNarrationVoice(isTranslation = false),
        dialogueVoice: String = resolveEffectiveMsDialogueVoice(isTranslation = false, narrationVoice = narrationVoice)
    ): String =
        if (dialogueEnabled && segment.isDialogue && dialogueVoice.isNotBlank()) {
            dialogueVoice
        } else {
            narrationVoice.ifBlank { "pt-BR-FranciscaNeural" }
        }

    private fun findMatchingAndroidVoice(engine: TextToSpeech, targetName: String): Voice? {
        val voices = runCatching { engine.voices.orEmpty().filterNotNull() }.getOrDefault(emptyList())
        if (voices.isEmpty()) return null
        return voices.firstOrNull { it.name == targetName }
            ?: voices.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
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
            // Many 3rd-party offline TTS engines do not populate Voice metadata at all.
            val active = runCatching { eng.voice }.getOrNull()
            return active == null || !active.isNetworkConnectionRequired
        }
        val active = runCatching { eng.voice }.getOrNull()
        if (active != null && !active.isNetworkConnectionRequired) {
            return true
        }
        val preferredLang = active?.locale?.language?.takeIf { it.isNotBlank() }
            ?: "pt"
        if (voices.any { !it.isNetworkConnectionRequired && it.locale?.language.equals(preferredLang, ignoreCase = true) }) {
            return true
        }
        return voices.any { !it.isNetworkConnectionRequired }
    }

    private fun resolveEffectiveAndroidNarrationVoice(
        engine: TextToSpeech,
        isTranslation: Boolean = false,
        textHint: String? = null
    ): String? {
        val baseVoice = androidNarrationVoiceName ?: _state.value.activeVoiceName
        if (!isTranslation) return baseVoice
        val cleanManual = translatedAndroidVoice?.trim()?.takeIf { it.isNotEmpty() }
        if (!bilingualAutoVoice) {
            return cleanManual ?: baseVoice
        }
        val langCode = TranslationVoiceResolver.detectLanguageFromTextOrFallback(textHint, currentTranslationTargetLang)
        val baseMatched = baseVoice?.let { findMatchingAndroidVoice(engine, it) } ?: runCatching { engine.voice }.getOrNull()
        if (baseMatched?.locale?.language.equals(langCode, ignoreCase = true)) {
            return baseMatched?.name ?: baseVoice
        }
        val altVoice = runCatching { engine.voices.orEmpty().filterNotNull() }.getOrDefault(emptyList())
            .firstOrNull { it.locale?.language.equals(langCode, ignoreCase = true) }
        return altVoice?.name ?: baseVoice
    }

    private fun resolveEffectiveAndroidDialogueVoice(
        engine: TextToSpeech,
        isTranslation: Boolean = false,
        narrationVoice: String? = resolveEffectiveAndroidNarrationVoice(engine, isTranslation),
        textHint: String? = null
    ): String? {
        if (!isTranslation) return androidDialogueVoiceName
        if (!translatedDialogueVoiceEnabled) return null
        val cleanManual = translatedAndroidDialogueVoice?.trim()?.takeIf { it.isNotEmpty() }
        if (!bilingualAutoVoice && cleanManual != null) {
            return cleanManual
        }
        val langCode = TranslationVoiceResolver.detectLanguageFromTextOrFallback(textHint, currentTranslationTargetLang)
        val fallbackDia = androidDialogueVoiceName
        val fallbackVoiceObj = fallbackDia?.let { findMatchingAndroidVoice(engine, it) }
        if (fallbackVoiceObj != null &&
            fallbackVoiceObj.locale?.language.equals(langCode, ignoreCase = true) &&
            !fallbackVoiceObj.name.equals(narrationVoice, ignoreCase = true)
        ) {
            return fallbackVoiceObj.name
        }
        val voices = runCatching { engine.voices.orEmpty().filterNotNull() }.getOrDefault(emptyList())
        val langMatch = voices.firstOrNull {
            it.locale?.language.equals(langCode, ignoreCase = true) &&
                !it.name.equals(narrationVoice, ignoreCase = true)
        }
        return langMatch?.name ?: fallbackDia
    }

    private fun applyAndroidVoiceForRole(
        engine: TextToSpeech,
        isDialogue: Boolean,
        networkAvailable: Boolean = isNetworkAvailable(),
        narrationVoiceOverride: String? = null,
        dialogueVoiceOverride: String? = null,
        dialogueEnabledOverride: Boolean? = null
    ) {
        val narrationVoice = narrationVoiceOverride ?: resolveEffectiveAndroidNarrationVoice(engine, isTranslation = false)
        val effDialogueEnabled = dialogueEnabledOverride ?: dialogueVoiceEnabled
        val effDialogueVoice = dialogueVoiceOverride ?: resolveEffectiveAndroidDialogueVoice(
            engine = engine,
            isTranslation = false,
            narrationVoice = narrationVoice
        )
        val targetName = if (effDialogueEnabled && isDialogue && !effDialogueVoice.isNullOrBlank()) {
            effDialogueVoice
        } else {
            narrationVoice
        }
        val matched = if (!targetName.isNullOrBlank()) {
            findMatchingAndroidVoice(engine, targetName)
        } else null

        if (!networkAvailable) {
            if (matched != null && !matched.isNetworkConnectionRequired) {
                if (runCatching { engine.voice?.name }.getOrNull() != matched.name) {
                    runCatching { engine.voice = matched }
                }
                return
            }
            val currentVoice = runCatching { engine.voice }.getOrNull()
            if (matched?.isNetworkConnectionRequired == true || currentVoice?.isNetworkConnectionRequired == true) {
                val offlineVoice = findOfflineFallbackAndroidVoice(
                    engine = engine,
                    preferredLang = currentVoice?.locale?.language?.takeIf { it.isNotBlank() } ?: "pt"
                )
                if (offlineVoice != null && currentVoice?.name != offlineVoice.name) {
                    runCatching { engine.voice = offlineVoice }
                }
                return
            }
        }

        if (matched != null && runCatching { engine.voice?.name }.getOrNull() != matched.name) {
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
        // Keep the foreground service alive while actively playing; TtsPlaybackService will use a
        // minimal notification during playback and stop once paused if the user disabled controls.
        syncNotificationState(forceNotify = true)
    }

    fun setPendingChapterTransition(pending: Boolean) {
        if (isExternalPlaybackPending == pending) return
        isExternalPlaybackPending = pending
        syncNotificationState(forceNotify = true)
    }

    fun refreshNotifications() {
        syncNotificationState(forceNotify = true)
        DownloadNotificationBridge.refreshPreloadNotificationIfActive(context)
    }

    fun updateNotificationMetadata(
        bookTitle: String,
        chapterTitle: String,
        coverImagePath: String? = null,
        coverColorHex: String? = null,
        preserveCoverIfUnspecified: Boolean = false
    ) {
        if (bookTitle.isNotBlank()) currentBookTitle = bookTitle
        if (chapterTitle.isNotBlank()) currentChapterTitle = chapterTitle
        if (!preserveCoverIfUnspecified) {
            currentCoverImagePath = coverImagePath?.takeIf { it.isNotBlank() }
            currentCoverColorHex = coverColorHex?.takeIf { it.isNotBlank() }
        }
        val sig = "${currentCoverImagePath.orEmpty()}|${currentCoverColorHex.orEmpty()}|$currentBookTitle"
        if (sig != currentCoverSignature) {
            currentCoverSignature = sig
            TtsNotificationBridge.coverImagePath = currentCoverImagePath
            TtsNotificationBridge.coverColorHex = currentCoverColorHex
            TtsNotificationBridge.coverSignature = sig
            // Immediately replace stale cover artwork with quick monogram fallback for the new book,
            // then asynchronously swap in the decoded file cover if one exists.
            TtsNotificationBridge.coverBitmap = NotificationArtworkRenderer.renderMonogramCover(
                bookTitle = currentBookTitle,
                coverColorHex = currentCoverColorHex
            )
            coverArtLoadJob?.cancel()
            val targetPath = currentCoverImagePath
            val targetHex = currentCoverColorHex
            val targetTitle = currentBookTitle
            if (!targetPath.isNullOrBlank()) {
                coverArtLoadJob = scope.launch(Dispatchers.IO) {
                    val bmp = NotificationArtworkRenderer.loadCoverArtworkForNotification(
                        bookTitle = targetTitle,
                        coverImagePath = targetPath,
                        coverColorHex = targetHex
                    )
                    if (isActive && currentCoverSignature == sig) {
                        TtsNotificationBridge.coverBitmap = bmp
                        TtsNotificationBridge.coverSignature = "$sig|decoded"
                        if (_state.value.isPlaying || _state.value.isBuffering || isExternalPlaybackPending || TtsNotificationBridge.hasShownSessionNotification) {
                            syncNotificationState(forceNotify = true)
                        }
                    }
                }
            }
        }
        if (_state.value.isPlaying || _state.value.isBuffering || isExternalPlaybackPending || TtsNotificationBridge.hasShownSessionNotification) {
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

    private fun notifyChapterCompletedAndSync() {
        isTransitioningChapter = true
        try {
            onChapterFinishedCallback?.invoke()
        } finally {
            isTransitioningChapter = false
        }
        syncNotificationState(forceNotify = true)
        if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying && !isExternalPlaybackPending) {
            abandonAudioFocus()
        }
    }

    private fun syncNotificationState(forceNotify: Boolean = false) {
        val st = _state.value
        val noteSt = _notesAudioState.value
        val playing = st.isPlaying || noteSt.isPlaying
        val buffering = st.isBuffering && st.isPlaying && !noteSt.isPlaying
        val chapterLabel = if (noteSt.isActive && noteSt.isPlaying) {
            "Nota: ${noteSt.currentTitle}"
        } else {
            currentChapterTitle
        }
        val chTotalSec = st.totalDurationSec.coerceAtLeast(st.elapsedDurationSec + st.remainingDurationSec).coerceAtLeast(0)
        val (bookElapsedSec, bookTotalSec) = computeBookClockSec(
            snapshot = bookClockSnapshot,
            activeChapterId = st.activeChapterId,
            chElapsedSec = st.elapsedDurationSec,
            chTotalSec = chTotalSec,
            speechRate = st.speechRate
        )
        val extra = when {
            noteSt.isActive && noteSt.isPlaying -> "${noteSt.currentIndex + 1}/${noteSt.totalCount}"
            _sleepTimerState.value.mode == SleepTimerMode.MINUTES -> {
                val mins = (_sleepTimerState.value.remainingSeconds + 59) / 60
                "Timer ${mins}m"
            }
            _sleepTimerState.value.mode == SleepTimerMode.CHAPTERS -> {
                "Timer ${_sleepTimerState.value.remainingChapters} cap."
            }
            bookTotalSec > 0 -> {
                "${formatMusicClockDuration(bookElapsedSec)} / ${formatMusicClockDuration(bookTotalSec)}"
            }
            else -> ""
        }
        val elapsedMs = if (noteSt.isPlaying) 0L else bookElapsedSec.coerceAtLeast(0) * 1000L
        val totalMs = if (noteSt.isPlaying) 0L else bookTotalSec.coerceAtLeast(0) * 1000L
        TtsNotificationBridge.syncPlayback(
            context = context,
            enabled = notificationEnabled,
            playing = playing,
            book = currentBookTitle,
            chapter = chapterLabel,
            extra = extra,
            elapsedMs = elapsedMs,
            totalMs = totalMs,
            speed = st.speechRate,
            keepForeground = isTransitioningChapter || isExternalPlaybackPending,
            isBuffering = buffering,
            forceNotify = forceNotify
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

    @Volatile
    private var preferLiveVoiceOnMismatch: Boolean = true

    fun setPreferLiveVoiceOnMismatch(enabled: Boolean) {
        preferLiveVoiceOnMismatch = enabled
    }

    fun currentVoiceSignature(): VoiceSignature = when {
        useNeuralOffline -> {
            val activeDia = if (dialogueVoiceEnabled) neuralDialogueVoiceId.orEmpty() else ""
            val preset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(neuralNarrationVoiceId)
            val engineLabel = when {
                preset?.isParadeeBacked == true -> "Paradee-8M"
                else -> "Neural offline"
            }
            val displayName = preset?.displayName?.ifBlank { null }
                ?: OfflineAudioMetadataStore.parseLegacyVoiceStamp("NEURAL|$neuralNarrationVoiceId|$activeDia").second
            val key = "NEURAL|$neuralNarrationVoiceId|$activeDia"
            VoiceSignature(
                voiceKey = key,
                displayName = displayName,
                engineLabel = engineLabel,
                stamp = buildCurrentVoiceStamp()
            )
        }
        useMicrosoftOnline -> {
            val dia = if (dialogueVoiceEnabled) msDialogueVoice else ""
            val key = "ONLINE|$msNarrationVoice|$dia"
            val engineLabel = if (ttsOnlineBackend == "MICROSOFT") "Online (Microsoft)" else "Online (Rust)"
            VoiceSignature(
                voiceKey = key,
                displayName = OfflineAudioMetadataStore.prettyOnlineVoiceName(msNarrationVoice),
                engineLabel = engineLabel,
                stamp = buildCurrentVoiceStamp()
            )
        }
        else -> {
            val voiceName = (androidNarrationVoiceName ?: _state.value.activeVoiceName).orEmpty()
            val pretty = voiceName.substringBefore("-local").substringBefore("-network")
                .ifBlank { "Voz do dispositivo" }
            val key = "ANDROID|$voiceName"
            VoiceSignature(
                voiceKey = key,
                displayName = pretty,
                engineLabel = "TTS local",
                stamp = buildCurrentVoiceStamp()
            )
        }
    }

    fun buildCurrentVoiceStamp(): String = when {
        useNeuralOffline -> {
            val activeDia = if (dialogueVoiceEnabled) neuralDialogueVoiceId.orEmpty() else ""
            "NEURAL|$neuralNarrationVoiceId|$activeDia|${voiceQuality.name}|${expressiveness.name}|${sentencePauseMs}"
        }
        useMicrosoftOnline ->
            "ONLINE|$ttsOnlineBackend|$msNarrationVoice|${if (dialogueVoiceEnabled) msDialogueVoice else ""}|${sentencePauseMs}"
        else ->
            "ANDROID|${(androidNarrationVoiceName ?: _state.value.activeVoiceName).orEmpty()}|${_state.value.activeEnginePackage.orEmpty()}|${sentencePauseMs}"
    }

    fun isOfflineAudioMatchingCurrentVoice(
        wavPath: String?,
        respectMismatchPreference: Boolean = false
    ): Boolean {
        if (wavPath.isNullOrBlank()) return false
        val wavFile = File(wavPath)
        if (!AudioExportEngine.isValidAudioFile(wavFile)) return false
        if (respectMismatchPreference && !preferLiveVoiceOnMismatch) return true
        val meta = OfflineAudioMetadataStore.readMeta("", wavFile.absolutePath)
        val curSig = currentVoiceSignature()
        if (meta != null && meta.voiceKey.isNotBlank()) {
            return OfflineAudioMetadataStore.doesVoiceMatch(meta, curSig.voiceKey, curSig.stamp)
        }
        val sidecar = File("${wavFile.absolutePath}.voice.txt")
        if (!sidecar.exists()) {
            return !useMicrosoftOnline && !useNeuralOffline
        }
        val recorded = runCatching { sidecar.readText().trim() }.getOrNull().orEmpty()
        val current = curSig.stamp
        if (recorded == current) return true
        // Allow reusing already-downloaded online audio when switching between RUST and MICROSOFT
        // backends as long as narration/dialogue voices and pause match.
        if (recorded.startsWith("ONLINE|") && current.startsWith("ONLINE|")) {
            val recParts = recorded.split('|')
            val curParts = current.split('|')
            if (recParts.size >= 4 && curParts.size >= 4 &&
                recParts[2] == curParts[2] && recParts[3] == curParts[3]
            ) {
                return true
            }
        }
        return false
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
            val previewPreset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(targetNeuralId)
            val isParadeePreview = previewPreset?.isParadeeBacked == true
            playbackGeneration++
            val gen = playbackGeneration
            requestAudioFocus()
            _state.update { it.copy(statusMessage = "Sintetizando prévia neural offline...") }
            previewJob = scope.launch {
                if (isParadeePreview) {
                    val track = withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                    if (track == null || !isActive || gen != playbackGeneration) {
                        runCatching { track?.release() }
                        return@launch
                    }
                    previewAudioTrack = track
                    val writtenPreviewBytes = AtomicLong(0L)
                    val streamRes = neuralEngine.synthesizeStreamingToMono48kPcm(
                        text = spoken,
                        voiceOrCloneId = targetNeuralId,
                        speechRate = _state.value.speechRate,
                        pitch = _state.value.pitch,
                        voiceQuality = voiceQuality,
                        expressiveness = expressiveness,
                        sentencePauseMs = sentencePauseMs
                    ) { chunkBytes, _ ->
                        if (!isActive || gen != playbackGeneration) throw CancellationException("Preview cancelled")
                        if (writtenPreviewBytes.get() == 0L) {
                            _state.update { it.copy(statusMessage = null) }
                            runCatching { track.play() }
                        }
                        var offset = 0
                        while (offset < chunkBytes.size && isActive && gen == playbackGeneration) {
                            val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, chunkBytes.size - offset)
                            val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                track.write(chunkBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                            } else {
                                @Suppress("DEPRECATION")
                                track.write(chunkBytes, offset, sliceLen)
                            }
                            if (written <= 0) break
                            writtenPreviewBytes.addAndGet(written.toLong())
                            offset += written
                        }
                    }
                    if (!isActive || gen != playbackGeneration) return@launch
                    if (streamRes.isSuccess && writtenPreviewBytes.get() >= 64L) {
                        withContext(Dispatchers.IO) {
                            val totalFrames = (writtenPreviewBytes.get() / 2L).coerceAtLeast(1L)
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
                        val msg = streamRes.exceptionOrNull()?.localizedMessage
                            ?: "Baixe esta voz neural offline primeiro para ouvir a prévia."
                        _state.update { it.copy(statusMessage = msg) }
                        onStatusError?.invoke(msg)
                        stopPreviewAudio()
                    }
                    return@launch
                }

                val res = neuralEngine.synthesizeToMono48kPcm(
                    text = spoken,
                    voiceOrCloneId = targetNeuralId,
                    speechRate = _state.value.speechRate,
                    pitch = _state.value.pitch,
                    voiceQuality = voiceQuality,
                    expressiveness = expressiveness,
                    sentencePauseMs = sentencePauseMs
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
                    val useDirectMs = true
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
            if (!hasRequestedEngineInit) initEngine(null, overrideAndroidVoice)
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
                activeTranslatedWordRange = null,
                activeChapterId = chapterId,
                currentSegmentIndex = 0,
                totalSegments = 1,
                currentProgressFraction = 0f,
                elapsedDurationSec = 0,
                totalDurationSec = estimateSecondsForChars(clean.length, it.speechRate),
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

    internal enum class NotesVoiceEngineRoute { NEURAL_OFFLINE, MICROSOFT_ONLINE, ANDROID_SYSTEM }

    internal fun resolveNotesVoiceRoute(
        neuralEnabled: Boolean = useNeuralOffline,
        microsoftOnlineEnabled: Boolean = useMicrosoftOnline
    ): NotesVoiceEngineRoute = resolveNotesVoiceRouteStatic(neuralEnabled, microsoftOnlineEnabled)

    private fun stopNotesPcmPlayback() {
        notesPlaybackGeneration++
        notesAudioJob?.cancel()
        notesAudioJob = null
        val track = notesAudioTrack
        notesAudioTrack = null
        if (track != null) {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                track.flush()
                track.release()
            }
        }
    }

    fun playNotesQueue(items: List<NoteAudioItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        if (_state.value.isPlaying) {
            pausePlayback()
        }
        stopPreviewAudio()
        notesQueue = items
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        speakNoteAtIndex(safeIndex)
    }

    private fun advanceOrFinishNotesAfterItem(finishedIndex: Int, expectedGen: Long) {
        if (expectedGen != notesPlaybackGeneration) return
        val st = _notesAudioState.value
        if (!st.isActive || !st.isPlaying) return
        val nextIdx = finishedIndex + 1
        if (nextIdx < notesQueue.size) {
            speakNoteAtIndex(nextIdx)
        } else {
            stopNotesPcmPlayback()
            _notesAudioState.update { it.copy(isPlaying = false) }
            syncNotificationState()
            if (!_state.value.isPlaying) abandonAudioFocus()
        }
    }

    private fun speakNoteViaAndroidTts(index: Int, expectedGen: Long, spoken: String): Boolean {
        val engine = tts
        if (engine == null) {
            if (!hasRequestedEngineInit) {
                initEngine(null)
            }
            _notesAudioState.update { it.copy(isPlaying = false) }
            syncNotificationState()
            return false
        }
        applyAndroidVoiceForRole(engine, isDialogue = false)
        runCatching { engine.setSpeechRate(_state.value.speechRate) }
        runCatching { engine.setPitch(_state.value.pitch) }
        val ok = safeTtsSpeak(
            engine,
            spoken,
            TextToSpeech.QUEUE_FLUSH,
            createTtsBundle(),
            "note_overlay_${expectedGen}_$index"
        )
        if (!ok) {
            _notesAudioState.update { it.copy(isPlaying = false) }
            syncNotificationState()
        }
        return ok
    }

    private fun speakNoteAtIndex(index: Int) {
        val item = notesQueue.getOrNull(index) ?: run {
            stopNotesAudio()
            return
        }
        stopNotesPcmPlayback()
        runCatching { tts?.stop() }
        requestAudioFocus()
        val gen = notesPlaybackGeneration
        val spoken = applyPronunciationRules(item.text, pronunciationRules).spokenText.trim()
        _notesAudioState.value = NotesAudioUiState(
            isActive = true,
            isPlaying = true,
            currentIndex = index,
            totalCount = notesQueue.size,
            currentTitle = item.title,
            currentText = item.text
        )
        syncNotificationState()

        if (spoken.isEmpty()) {
            advanceOrFinishNotesAfterItem(index, gen)
            return
        }

        when (resolveNotesVoiceRoute()) {
            NotesVoiceEngineRoute.NEURAL_OFFLINE -> {
                val targetNeuralId = neuralNarrationVoiceId.ifBlank { "paradee:pf_dora" }
                val preset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(targetNeuralId)
                val isParadeeBacked = preset?.isParadeeBacked == true
                notesAudioJob = scope.launch {
                    if (isParadeeBacked) {
                        val track = withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                        if (track == null || !isActive || gen != notesPlaybackGeneration) {
                            runCatching { track?.release() }
                            if (gen == notesPlaybackGeneration && _notesAudioState.value.isPlaying) {
                                speakNoteViaAndroidTts(index, gen, spoken)
                            }
                            return@launch
                        }
                        notesAudioTrack = track
                        val writtenBytes = AtomicLong(0L)
                        val streamRes = neuralEngine.synthesizeStreamingToMono48kPcm(
                            text = spoken,
                            voiceOrCloneId = targetNeuralId,
                            speechRate = _state.value.speechRate,
                            pitch = _state.value.pitch,
                            voiceQuality = voiceQuality,
                            expressiveness = expressiveness,
                            sentencePauseMs = sentencePauseMs
                        ) { chunkBytes, _ ->
                            if (!isActive || gen != notesPlaybackGeneration) {
                                throw CancellationException("Note playback cancelled")
                            }
                            if (writtenBytes.get() == 0L) {
                                runCatching { track.play() }
                            }
                            var offset = 0
                            while (offset < chunkBytes.size && isActive && gen == notesPlaybackGeneration) {
                                val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, chunkBytes.size - offset)
                                val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    track.write(chunkBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                                } else {
                                    @Suppress("DEPRECATION")
                                    track.write(chunkBytes, offset, sliceLen)
                                }
                                if (written <= 0) break
                                writtenBytes.addAndGet(written.toLong())
                                offset += written
                            }
                        }
                        if (!isActive || gen != notesPlaybackGeneration) return@launch
                        if (streamRes.isSuccess && writtenBytes.get() >= 64L) {
                            withContext(Dispatchers.IO) {
                                val totalFrames = (writtenBytes.get() / 2L).coerceAtLeast(1L)
                                val durMs = (totalFrames * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                                val deadline = SystemClock.elapsedRealtime() + durMs + 600L
                                while (isActive && gen == notesPlaybackGeneration && SystemClock.elapsedRealtime() < deadline) {
                                    val played = runCatching {
                                        track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                                    }.getOrDefault(totalFrames)
                                    if (played >= totalFrames) break
                                    delay(24L)
                                }
                            }
                            if (isActive && gen == notesPlaybackGeneration) {
                                advanceOrFinishNotesAfterItem(index, gen)
                            }
                        } else {
                            val msg = streamRes.exceptionOrNull()?.localizedMessage
                                ?: "Baixe a voz neural offline para reproduzir a nota."
                            onStatusError?.invoke(msg)
                            speakNoteViaAndroidTts(index, gen, spoken)
                        }
                    } else {
                        val res = neuralEngine.synthesizeToMono48kPcm(
                            text = spoken,
                            voiceOrCloneId = targetNeuralId,
                            speechRate = _state.value.speechRate,
                            pitch = _state.value.pitch,
                            voiceQuality = voiceQuality,
                            expressiveness = expressiveness,
                            sentencePauseMs = sentencePauseMs
                        )
                        if (!isActive || gen != notesPlaybackGeneration) return@launch
                        val pcmBytes = res.getOrNull()?.first
                        if (pcmBytes != null && pcmBytes.size >= 64) {
                            val track = withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                            if (track == null || !isActive || gen != notesPlaybackGeneration) {
                                runCatching { track?.release() }
                                if (gen == notesPlaybackGeneration && _notesAudioState.value.isPlaying) {
                                    speakNoteViaAndroidTts(index, gen, spoken)
                                }
                                return@launch
                            }
                            notesAudioTrack = track
                            runCatching { track.play() }
                            withContext(Dispatchers.IO) {
                                var offset = 0
                                while (offset < pcmBytes.size && isActive && gen == notesPlaybackGeneration) {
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
                                while (isActive && gen == notesPlaybackGeneration && SystemClock.elapsedRealtime() < deadline) {
                                    val played = runCatching {
                                        track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                                    }.getOrDefault(totalFrames)
                                    if (played >= totalFrames) break
                                    delay(24L)
                                }
                            }
                            if (isActive && gen == notesPlaybackGeneration) {
                                advanceOrFinishNotesAfterItem(index, gen)
                            }
                        } else {
                            val msg = res.exceptionOrNull()?.localizedMessage
                                ?: "Baixe a voz neural offline para reproduzir a nota."
                            onStatusError?.invoke(msg)
                            speakNoteViaAndroidTts(index, gen, spoken)
                        }
                    }
                }
            }

            NotesVoiceEngineRoute.MICROSOFT_ONLINE -> {
                val voiceToUse = msNarrationVoice.ifBlank { "pt-BR-FranciscaNeural" }
                val speechRate = _state.value.speechRate
                val pitch = _state.value.pitch
                val useDirectMs = ttsOnlineBackend == "MICROSOFT"
                notesAudioJob = scope.launch {
                    val prepared = withContext(Dispatchers.IO) {
                        var outSeg: PreparedOnlineSegment? = null
                        if (!useDirectMs && EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
                            val rustRes = synthesizeSegmentViaRustOnce(
                                requestIdPrefix = "glownote",
                                spokenText = spoken,
                                voice = voiceToUse,
                                rateStr = formatRateOffset(speechRate),
                                pitchStr = formatPitchOffset(pitch)
                            )
                            val rustData = rustRes.getOrNull()
                            if (rustData != null && rustData.first.size >= 64) {
                                outSeg = PreparedOnlineSegment(rustData.first, rustData.second)
                            }
                        }
                        if (outSeg == null) {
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
                    if (!isActive || gen != notesPlaybackGeneration) return@launch
                    if (prepared != null && prepared.pcmBytes.size >= 64) {
                        val track = withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                        if (track == null || !isActive || gen != notesPlaybackGeneration) {
                            runCatching { track?.release() }
                            if (gen == notesPlaybackGeneration && _notesAudioState.value.isPlaying) {
                                speakNoteViaAndroidTts(index, gen, spoken)
                            }
                            return@launch
                        }
                        notesAudioTrack = track
                        runCatching { track.play() }
                        withContext(Dispatchers.IO) {
                            var offset = 0
                            while (offset < prepared.pcmBytes.size && isActive && gen == notesPlaybackGeneration) {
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
                            while (isActive && gen == notesPlaybackGeneration && SystemClock.elapsedRealtime() < deadline) {
                                val played = runCatching {
                                    track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                                }.getOrDefault(totalFrames)
                                if (played >= totalFrames) break
                                delay(24L)
                            }
                        }
                        if (isActive && gen == notesPlaybackGeneration) {
                            advanceOrFinishNotesAfterItem(index, gen)
                        }
                    } else {
                        speakNoteViaAndroidTts(index, gen, spoken)
                    }
                }
            }

            NotesVoiceEngineRoute.ANDROID_SYSTEM -> {
                speakNoteViaAndroidTts(index, gen, spoken)
            }
        }
    }

    fun pauseNotesAudio() {
        pausedByTransientFocusLoss = false
        pauseNotesAudioInternal(abandonFocus = true)
    }

    private fun pauseNotesAudioInternal(abandonFocus: Boolean) {
        if (_notesAudioState.value.isPlaying) {
            stopNotesPcmPlayback()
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
        if (_state.value.isPlaying) pausePlaybackInternal(abandonFocus = false)
        speakNoteAtIndex(st.currentIndex)
    }

    fun skipNoteDelta(delta: Int) {
        val st = _notesAudioState.value
        if (!st.isActive || notesQueue.isEmpty()) return
        val target = (st.currentIndex + delta).coerceIn(0, notesQueue.lastIndex)
        speakNoteAtIndex(target)
    }

    fun stopNotesAudio() {
        pausedByTransientFocusLoss = false
        stopNotesPcmPlayback()
        if (_notesAudioState.value.isPlaying) {
            tts?.stop()
        }
        notesQueue = emptyList()
        _notesAudioState.value = NotesAudioUiState()
        syncNotificationState()
        if (!_state.value.isPlaying) abandonAudioFocus()
    }

    private fun queryAllInstalledTtsEngines(
        engine: TextToSpeech,
        defaultPkg: String?
    ): List<TtsEngineOption> {
        val byPkg = LinkedHashMap<String, TtsEngineOption>()
        runCatching {
            engine.engines.orEmpty().forEach { info ->
                val pkg = info?.name?.takeIf { it.isNotBlank() } ?: return@forEach
                val label = info.label?.takeIf { it.isNotBlank() } ?: pkg
                byPkg[pkg] = TtsEngineOption(
                    packageName = pkg,
                    label = label,
                    isSystemDefault = pkg == defaultPkg
                )
            }
        }
        runCatching {
            val pm = context.packageManager
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, 0)
            }
            resolved.forEach { ri ->
                val pkg = ri.serviceInfo?.packageName?.takeIf { it.isNotBlank() } ?: return@forEach
                if (!byPkg.containsKey(pkg)) {
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: pkg
                    byPkg[pkg] = TtsEngineOption(
                        packageName = pkg,
                        label = label,
                        isSystemDefault = pkg == defaultPkg
                    )
                }
            }
        }
        return byPkg.values.sortedWith(
            compareByDescending<TtsEngineOption> { it.isSystemDefault }.thenBy { it.label.lowercase() }
        )
    }

    fun initEngine(
        enginePackage: String?,
        preferredVoiceName: String? = null,
        resumeChapterId: String? = null,
        resumeCharOffset: Int? = null
    ) {
        hasRequestedEngineInit = true
        if (resumeChapterId != null && resumeCharOffset != null) {
            pendingResumeChapterId = resumeChapterId
            pendingResumeCharOffset = resumeCharOffset
        }
        _state.update { it.copy(isReady = false) }
        val targetPkg = enginePackage?.trim()?.takeIf { it.isNotBlank() }
        isInitializingSystemEngine = true
        initializingEnginePackage = targetPkg
        val previousPkg = _state.value.activeEnginePackage
        val samePackageAsBefore = targetPkg == null || targetPkg == previousPkg
        val preservedVoice = preferredVoiceName?.trim()?.takeIf { it.isNotBlank() }
            ?: if (samePackageAsBefore) {
                androidNarrationVoiceName?.trim()?.takeIf { it.isNotBlank() }
                    ?: _state.value.activeVoiceName?.trim()?.takeIf { it.isNotBlank() }
            } else {
                null
            }

        if (!samePackageAsBefore) {
            androidNarrationVoiceName = null
            androidDialogueVoiceName = null
            releasePrefetchTtsPoolSync()
        }
        targetPkg?.let {
            enginesWithoutSynthToFileAtMs.remove(it)
            enginesRejectingSecondaryPrefetch.remove(it)
        }

        runCatching { pausePlaybackInternal(abandonFocus = false) }
        releaseOfflineMediaPlayerIfActive()
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
        runCatching { tts?.shutdown() }
        tts = null
        engineSupportsRangeStart = false

        val createdEngineHolder = arrayOfNulls<TextToSpeech>(1)
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = createdEngineHolder[0] ?: tts ?: return@OnInitListener
                runCatching {
                    runCatching { engine.setAudioAttributes(speechAudioAttributes) }
                    val defaultPkg = runCatching { engine.defaultEngine }.getOrNull()
                    val engines = queryAllInstalledTtsEngines(engine, defaultPkg)

                    val currentPkg = targetPkg ?: defaultPkg
                    val currentLabel = engines.firstOrNull { it.packageName == currentPkg }?.label
                        ?: currentPkg
                        ?: "Motor Nativo Android"

                    if (preservedVoice.isNullOrBlank()) {
                        val ptBr = Locale("pt", "BR")
                        val ptAny = Locale("pt")
                        runCatching {
                            when {
                                engine.isLanguageAvailable(ptBr) >= TextToSpeech.LANG_AVAILABLE -> engine.language = ptBr
                                engine.isLanguageAvailable(ptAny) >= TextToSpeech.LANG_AVAILABLE -> engine.language = ptAny
                            }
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

                    if (!preservedVoice.isNullOrBlank()) {
                        val matched = findMatchingAndroidVoice(engine, preservedVoice)
                        if (matched != null) {
                            androidNarrationVoiceName = matched.name
                            runCatching { engine.voice = matched }
                        } else {
                            androidNarrationVoiceName = null
                        }
                    } else {
                        androidNarrationVoiceName = runCatching { engine.voice?.name }.getOrNull()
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
                            isOfflineAudioMode = false,
                            activeEnginePackage = currentPkg,
                            activeEngineLabel = currentLabel,
                            availableEngines = engines,
                            availableVoices = voices,
                            activeVoiceName = resolvedVoiceName,
                            statusMessage = null
                        )
                    }
                    if (createdEngineHolder[0] !== tts) {
                        return@OnInitListener
                    }
                    isInitializingSystemEngine = false
                    initializingEnginePackage = null
                    val deferredPreload = pendingAndroidIdlePreload
                    pendingAndroidIdlePreload = null
                    if (deferredPreload != null && preloadChaptersEnabled && !useMicrosoftOnline && !useNeuralOffline) {
                        scope.launch { deferredPreload.invoke() }
                    }
                    val rChId = pendingResumeChapterId
                    val rOffset = pendingResumeCharOffset
                    if (!useMicrosoftOnline && !useNeuralOffline &&
                        rChId != null && rOffset != null &&
                        _state.value.activeChapterId == rChId &&
                        currentSegments.isNotEmpty()
                    ) {
                        pendingResumeChapterId = null
                        pendingResumeCharOffset = null
                        scope.launch(Dispatchers.Main.immediate) {
                            if (!useMicrosoftOnline && !useNeuralOffline &&
                                _state.value.activeChapterId == rChId &&
                                currentSegments.isNotEmpty()
                            ) {
                                val targetSegIdx = findSegmentIndexForCharOffset(rOffset)
                                playLiveTtsFromSegment(rChId, targetSegIdx)
                            }
                        }
                    } else if (_notesAudioState.value.isPlaying && notesQueue.isNotEmpty() && !useMicrosoftOnline && !useNeuralOffline) {
                        speakNoteAtIndex(_notesAudioState.value.currentIndex)
                    }
                }.onFailure { err ->
                    if (createdEngineHolder[0] === tts || tts == null) {
                        isInitializingSystemEngine = false
                        initializingEnginePackage = null
                    }
                    Log.e(TAG, "TTS post-init configuration error", err)
                    _state.update {
                        it.copy(
                            isReady = false,
                            activeEnginePackage = targetPkg ?: it.activeEnginePackage,
                            statusMessage = "Motor de voz indisponível neste dispositivo."
                        )
                    }
                }
            } else {
                if (createdEngineHolder[0] === tts || tts == null) {
                    isInitializingSystemEngine = false
                    initializingEnginePackage = null
                }
                Log.e(TAG, "TTS initialization failed with status $status (pkg=$targetPkg)")
                _state.update {
                    it.copy(
                        isReady = false,
                        activeEnginePackage = targetPkg ?: it.activeEnginePackage,
                        statusMessage = "O motor TTS selecionado não respondeu (código $status)."
                    )
                }
            }
        }

        val createdEngine = runCatching {
            if (targetPkg == null) {
                TextToSpeech(context.applicationContext, listener)
            } else {
                TextToSpeech(context.applicationContext, listener, targetPkg)
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to construct TextToSpeech engine", err)
            _state.update {
                it.copy(
                    isReady = false,
                    statusMessage = "Serviço de voz não encontrado neste aparelho."
                )
            }
        }.getOrNull()
        createdEngineHolder[0] = createdEngine
        tts = createdEngine
    }

    fun selectVoice(voiceName: String) {
        if (voiceName.isBlank()) return
        if (androidNarrationVoiceName == voiceName && _state.value.activeVoiceName == voiceName) return
        val wasPlayingAndroid = _state.value.isPlaying && !useMicrosoftOnline && !useNeuralOffline && !isBilingualActive
        val curChId = _state.value.activeChapterId
        val savedOffset = resolveActiveCharOffset()
        restartForVoiceOrSettingChange(
            shouldRestart = wasPlayingAndroid,
            chapterId = curChId,
            charOffset = savedOffset,
            resegment = false
        ) {
            androidNarrationVoiceName = voiceName
            resetOnlineSessionHealth(resetRustFallback = false)
            engineSupportsRangeStart = false
            val engine = tts
            val voice = engine?.let { findMatchingAndroidVoice(it, voiceName) }
            if (voice != null && engine != null) {
                runCatching { engine.voice = voice }
            }
            _state.update { it.copy(activeVoiceName = voiceName, isOfflineAudioMode = false, statusMessage = null) }
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = if (rate.isFinite()) rate.coerceIn(0.5f, 2.5f) else 1.0f
        if (kotlin.math.abs(_state.value.speechRate - clamped) < 0.001f) return
        runCatching { tts?.setSpeechRate(clamped) }
        prefetchTtsSlots.forEach { slot -> runCatching { slot.engine?.setSpeechRate(clamped) } }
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
        syncNotificationState(forceNotify = true)
        if (_notesAudioState.value.isPlaying && notesQueue.isNotEmpty() && (useNeuralOffline || useMicrosoftOnline)) {
            speakNoteAtIndex(_notesAudioState.value.currentIndex)
        }
    }

    fun setPitch(pitch: Float) {
        val clamped = if (pitch.isFinite()) pitch.coerceIn(0.6f, 1.6f) else 1.0f
        if (kotlin.math.abs(_state.value.pitch - clamped) < 0.001f) return
        runCatching { tts?.setPitch(clamped) }
        prefetchTtsSlots.forEach { slot -> runCatching { slot.engine?.setPitch(clamped) } }
        clearNativePrefetchCache()
        prefetchedMsSegments.clear()
        _state.update { it.copy(pitch = clamped) }
        if (_notesAudioState.value.isPlaying && notesQueue.isNotEmpty() && (useNeuralOffline || useMicrosoftOnline)) {
            speakNoteAtIndex(_notesAudioState.value.currentIndex)
        }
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
        restrictedCharRanges: List<IntRange> = emptyList(),
        forceStart: Boolean = false,
        isTranslation: Boolean = false,
        translationTargetLang: String = "Português",
        onChapterCompleted: () -> Unit = {}
    ) {
        if (_notesAudioState.value.isActive) {
            stopNotesAudio()
        }
        onChapterFinishedCallback = onChapterCompleted
        resetOnlineSessionHealth(resetRustFallback = false)
        val current = _state.value
        val normalizedRestricted = normalizeRestrictedCharRanges(restrictedCharRanges, chapterText.length)
        val sameTranslationTrack = isTranslation == isTranslationTrackActive &&
            translationTargetLang == currentTranslationTargetLang

        val isDefaultRestrictedOffset = normalizedRestricted.isNotEmpty() &&
            startCharOffset == normalizedRestricted.first().first
        val isImplicitResumeOrPauseOffset = startCharOffset == 0 || isDefaultRestrictedOffset

        if (!forceStart && current.isPlaying && current.activeChapterId == chapterId && !isBilingualActive && isImplicitResumeOrPauseOffset && normalizedRestricted == currentRestrictedCharRanges && sameTranslationTrack) {
            pausePlayback()
            return
        }

        if (!forceStart && !current.isPlaying && current.activeChapterId == chapterId && !isBilingualActive && isImplicitResumeOrPauseOffset && normalizedRestricted == currentRestrictedCharRanges && sameTranslationTrack) {
            if (normalizedRestricted.isEmpty() && current.isOfflineAudioMode && mediaPlayer != null && !offlineAudioPath.isNullOrBlank() && File(offlineAudioPath).exists()) {
                resumeOfflineMediaPlayer()
                return
            }
            if (shouldResumeAtCurrentSegment(
                    segmentCount = currentSegments.size,
                    currentSegmentIndex = current.currentSegmentIndex,
                    hasActiveSegmentRange = current.activeSegmentRange != null
                )
            ) {
                playLiveTtsFromSegment(chapterId, current.currentSegmentIndex)
                return
            }
        }

        isBilingualActive = false
        isTranslationTrackActive = isTranslation
        currentTranslationTargetLang = translationTargetLang
        currentTranslatedSegments = emptyList()
        val restrictedChangedInSameChapter = current.activeChapterId == chapterId &&
            normalizedRestricted != currentRestrictedCharRanges
        val isJumpInSameChapter = (startCharOffset > 0 || forceStart || restrictedChangedInSameChapter) &&
            current.activeChapterId == chapterId
        if (isJumpInSameChapter) {
            // Always restore clean unsliced segments before jumping so earlier offsets remain reachable.
            if (baseSegments.isNotEmpty() && !restrictedChangedInSameChapter) {
                currentSegments = baseSegments
            }
            resetInFlightPlaybackForTransition(stopTts = true, clearPrefetchMemory = restrictedChangedInSameChapter)
            mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        }
        prepareChapter(chapterId, chapterText, mediaRanges, normalizedRestricted)

        val safeStartOffset = startCharOffset.coerceIn(0, chapterText.length.coerceAtLeast(0))
        val hasValidOfflineWav = normalizedRestricted.isEmpty() &&
            !offlineAudioPath.isNullOrBlank() &&
            File(offlineAudioPath).exists() &&
            isOfflineAudioMatchingCurrentVoice(offlineAudioPath, respectMismatchPreference = true)

        if (hasValidOfflineWav) {
            val timings = decodeWordTimings(wordTimingsJson).ifEmpty {
                buildEstimatedWordTimings(chapterText, estimateWavDurationMs(File(offlineAudioPath!!)))
            }
            playOfflineAudio(chapterId, offlineAudioPath!!, timings, safeStartOffset)
        } else {
            releaseOfflineMediaPlayerIfActive()
            // Match exact segment using unsliced baseSegments first.
            val sourceSegs = if (baseSegments.isNotEmpty()) baseSegments else currentSegments
            val segIdx = sourceSegs.indexOfFirst { safeStartOffset in it.startChar until it.endChar }
                .takeIf { it >= 0 }
                ?: sourceSegs.indexOfFirst { safeStartOffset in it.startChar..it.endChar }.takeIf { it >= 0 }
                ?: sourceSegs.indexOfFirst { it.startChar >= safeStartOffset }.takeIf { it >= 0 }
                ?: 0

            val baseSeg = sourceSegs.getOrNull(segIdx)
            val effectiveSeg = if (baseSeg != null && safeStartOffset > baseSeg.startChar) {
                val sliced = sliceSegmentFromCharOffset(baseSeg, safeStartOffset)
                currentSegments = sourceSegs.mapIndexed { idx, s -> if (idx == segIdx) sliced else s }
                chapterPrefetchCoordinator.invalidateSegment(chapterId, segIdx)
                sliced
            } else {
                currentSegments = sourceSegs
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
        restrictedCharRanges: List<IntRange> = emptyList(),
        forceStart: Boolean = false,
        translationTargetLang: String = "Português",
        onChapterCompleted: () -> Unit = {}
    ) {
        if (_notesAudioState.value.isActive) {
            stopNotesAudio()
        }
        onChapterFinishedCallback = onChapterCompleted
        val current = _state.value
        val normalizedRestricted = normalizeRestrictedCharRanges(restrictedCharRanges, originalText.length)
        val isDefaultRestrictedOffset = normalizedRestricted.isNotEmpty() &&
            startCharOffset == normalizedRestricted.first().first
        val isImplicitResumeOrPauseOffset = startCharOffset == 0 || isDefaultRestrictedOffset
        val sameTargetLang = currentTranslationTargetLang == translationTargetLang

        if (!forceStart && current.isPlaying && current.activeChapterId == chapterId && isBilingualActive &&
            isImplicitResumeOrPauseOffset && normalizedRestricted == currentRestrictedCharRanges && sameTargetLang
        ) {
            pausePlayback()
            return
        }

        if (!forceStart && !current.isPlaying && current.activeChapterId == chapterId && isBilingualActive &&
            isImplicitResumeOrPauseOffset && normalizedRestricted == currentRestrictedCharRanges && sameTargetLang &&
            currentTranslatedText == translatedText &&
            shouldResumeAtCurrentSegment(
                segmentCount = currentSegments.size,
                currentSegmentIndex = current.currentSegmentIndex,
                hasActiveSegmentRange = current.activeSegmentRange != null
            )
        ) {
            val resumePhase = current.activeBilingualPhase ?: "ORIGINAL"
            playBilingualSegment(
                chapterId = chapterId,
                segmentIndex = current.currentSegmentIndex,
                phase = resumePhase,
                cycleStepIndex = bilingualCycleStepIndex
            )
            return
        }

        val restrictedChangedInSameChapter = current.activeChapterId == chapterId &&
            normalizedRestricted != currentRestrictedCharRanges
        if (current.activeChapterId == chapterId && (startCharOffset > 0 || forceStart || restrictedChangedInSameChapter)) {
            resetInFlightPlaybackForTransition(stopTts = true, clearPrefetchMemory = restrictedChangedInSameChapter)
        }
        releaseOfflineMediaPlayerIfActive()
        isBilingualActive = true
        isTranslationTrackActive = false
        currentTranslationTargetLang = translationTargetLang
        currentTranslatedText = translatedText
        prepareChapter(chapterId, originalText, mediaRanges, normalizedRestricted)
        val fullTransSegs = segmentText(translatedText, forTranslation = true)
        currentTranslatedSegments = if (normalizedRestricted.isEmpty()) {
            alignTranslatedSegmentsToOriginal(currentSegments, fullTransSegs)
        } else {
            val fullOrigSegs = segmentText(
                originalText,
                if (readFiguresAndTables) emptyList() else mediaRanges,
                detectDialogue = true
            ).ifEmpty { segmentText(originalText, detectDialogue = true) }
            val alignedFullTrans = alignTranslatedSegmentsToOriginal(fullOrigSegs, fullTransSegs)
            if (fullOrigSegs.isEmpty() || alignedFullTrans.isEmpty()) {
                fullTransSegs
            } else {
                currentSegments.mapIndexed { idx, seg ->
                    val midChar = (seg.startChar + seg.endChar) / 2
                    val origIdx = fullOrigSegs.indexOfFirst { midChar in it.startChar..it.endChar }
                        .takeIf { it >= 0 }
                        ?: ((midChar.toDouble() / originalText.length.coerceAtLeast(1)) * fullOrigSegs.size).toInt()
                            .coerceIn(0, fullOrigSegs.lastIndex)
                    alignedFullTrans[origIdx.coerceIn(0, alignedFullTrans.lastIndex)].copy(index = idx)
                }
            }
        }

        val segIdx = currentSegments.indexOfFirst { startCharOffset in it.startChar until it.endChar }
            .takeIf { it >= 0 }
            ?: currentSegments.indexOfFirst { startCharOffset in it.startChar..it.endChar }.takeIf { it >= 0 }
            ?: currentSegments.indexOfFirst { it.startChar >= startCharOffset }.takeIf { it >= 0 }
            ?: 0
        playBilingualSegment(chapterId, segIdx, phase = "ORIGINAL")
    }

    /**
     * Clears any active excerpt/paragraph restriction without jumping to the next chapter.
     * Expands segments back to the full chapter and seamlessly continues (or positions paused state)
     * from the current word offset or immediately after the completed repeated slice.
     */
    fun expandRestrictedRangesToFullChapter(
        expectedChapterId: String? = null,
        completedEndOffset: Int? = null,
        offlineAudioPath: String? = null,
        wordTimingsJson: String? = null
    ): Boolean {
        val st = _state.value
        val activeId = st.activeChapterId ?: return false
        if (expectedChapterId != null && activeId != expectedChapterId) return false
        if (currentRestrictedCharRanges.isEmpty() || currentText.isBlank()) return false

        val wasPlaying = st.isPlaying
        val wasBilingual = isBilingualActive
        val previousPhase = st.activeBilingualPhase ?: "ORIGINAL"
        val previousStepIdx = bilingualCycleStepIndex
        val anchorOffset = if (completedEndOffset != null && !wasPlaying) {
            completedEndOffset.coerceIn(0, currentText.length)
        } else {
            resolveActiveCharOffset().coerceIn(0, currentText.length)
        }

        playbackGeneration++
        cancelLiveStallWatchdog()
        activeLiveUtteranceId = null
        lastLiveRangeAtMs = 0L
        msPlaybackJob?.cancel()
        stopPreviewAudio()
        cancelRangeSyncJobs()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        stopNativeAudioTrackAndSession()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()
        utteranceSpeakLeadShifts.clear()
        utteranceErrorRetries.clear()
        prefetchedMsSegments.clear()
        if (wasPlaying) {
            runCatching { tts?.stop() }
        }
        voiceConfigEpoch.incrementAndGet()
        val keepOther = pendingNextChapter?.chapterId?.takeIf { it != activeId }?.let { setOf(it) } ?: emptySet()
        chapterPrefetchCoordinator.pruneExceptChapters(keepOther, pauseIfNotInKeep = true)

        currentRestrictedCharRanges = emptyList()
        val excludedForSegmentation = if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges
        val fullOrigSegs = buildSegmentsForChapter(
            text = currentText,
            excludedForSegmentation = excludedForSegmentation,
            restrictedCharRanges = emptyList()
        )
        if (fullOrigSegs.isEmpty()) return false

        baseSegments = fullOrigSegs
        currentSegments = fullOrigSegs
        segmentMeasuredDurationsMs.clear()

        if (wasBilingual && currentTranslatedText.isNotBlank()) {
            val fullTransSegs = segmentText(currentTranslatedText, forTranslation = true)
            currentTranslatedSegments = alignTranslatedSegmentsToOriginal(fullOrigSegs, fullTransSegs)
        }

        val isPostCompletedAdvance = completedEndOffset != null && !wasPlaying
        val hasRemainingAfterOffset = fullOrigSegs.any { it.endChar > anchorOffset }
        if (isPostCompletedAdvance && !hasRemainingAfterOffset) {
            val (_, finTot, _) = computePlaybackClockSec(
                segmentIndex = fullOrigSegs.lastIndex,
                segPlayedMs = 0L,
                segTotalMs = 0L,
                rate = st.speechRate,
                multiplier = if (wasBilingual) 2 else 1
            )
            _state.update {
                it.copy(
                    currentSegmentIndex = fullOrigSegs.lastIndex,
                    totalSegments = fullOrigSegs.size,
                    currentProgressFraction = 1f,
                    elapsedDurationSec = finTot,
                    totalDurationSec = finTot,
                    remainingDurationSec = 0,
                    activeSegmentRange = null,
                    activeWordRange = null,
                    activeTranslatedWordRange = null
                )
            }
            syncNotificationState()
            return true
        }

        var targetIdx = if (isPostCompletedAdvance) {
            fullOrigSegs.indexOfFirst { it.endChar > anchorOffset }.takeIf { it >= 0 } ?: 0
        } else {
            fullOrigSegs.indexOfFirst { anchorOffset in it.startChar until it.endChar }
                .takeIf { it >= 0 }
                ?: fullOrigSegs.indexOfFirst { it.endChar > anchorOffset }.takeIf { it >= 0 }
                ?: 0
        }

        val canUseOfflineWav = !wasBilingual && !isTranslationTrackActive &&
            !offlineAudioPath.isNullOrBlank() && File(offlineAudioPath).exists() &&
            isOfflineAudioMatchingCurrentVoice(offlineAudioPath, respectMismatchPreference = true)

        var targetSeg = fullOrigSegs[targetIdx]
        if (!canUseOfflineWav && !wasBilingual && anchorOffset > targetSeg.startChar && anchorOffset < targetSeg.endChar) {
            val sliced = sliceSegmentFromCharOffset(targetSeg, anchorOffset)
            if (hasSpeakableContent(sliced.text)) {
                currentSegments = fullOrigSegs.mapIndexed { idx, s -> if (idx == targetIdx) sliced else s }
                targetSeg = sliced
            } else if (targetIdx + 1 < fullOrigSegs.size) {
                targetIdx += 1
                targetSeg = fullOrigSegs[targetIdx]
            } else if (!wasPlaying) {
                val (_, finTot, _) = computePlaybackClockSec(
                    segmentIndex = fullOrigSegs.lastIndex,
                    segPlayedMs = 0L,
                    segTotalMs = 0L,
                    rate = st.speechRate
                )
                _state.update {
                    it.copy(
                        currentSegmentIndex = fullOrigSegs.lastIndex,
                        totalSegments = fullOrigSegs.size,
                        currentProgressFraction = 1f,
                        elapsedDurationSec = finTot,
                        totalDurationSec = finTot,
                        remainingDurationSec = 0,
                        activeSegmentRange = null,
                        activeWordRange = null
                    )
                }
                syncNotificationState()
                return true
            }
        }

        val initWord = if (!wasBilingual) {
            if (anchorOffset > targetSeg.startChar && anchorOffset < targetSeg.endChar) {
                findWordAtOrAfterOffset(targetSeg, anchorOffset) ?: findFirstWordInSegment(targetSeg)
            } else {
                findFirstWordInSegment(targetSeg)
            }
        } else if (previousPhase == "ORIGINAL") {
            findFirstWordInSegment(targetSeg)
        } else {
            null
        }

        if (!wasPlaying) {
            val (elSec, totSec, remSec) = computePlaybackClockSec(
                segmentIndex = targetIdx,
                segPlayedMs = 0L,
                segTotalMs = 0L,
                rate = st.speechRate,
                multiplier = if (wasBilingual) 2 else 1
            )
            val progress = if (currentSegments.size <= 1) 0f
            else (targetIdx.toFloat() / currentSegments.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            _state.update {
                it.copy(
                    currentSegmentIndex = targetIdx,
                    totalSegments = currentSegments.size,
                    currentProgressFraction = progress,
                    elapsedDurationSec = elSec,
                    totalDurationSec = totSec,
                    remainingDurationSec = remSec,
                    activeSegmentRange = targetSeg.startChar until targetSeg.endChar,
                    activeWordRange = initWord,
                    activeTranslatedWordRange = if (wasBilingual && previousPhase == "TRANSLATION") it.activeTranslatedWordRange else null,
                    activeSegmentIsDialogue = targetSeg.isDialogue
                )
            }
            syncNotificationState()
            return true
        }

        if (canUseOfflineWav) {
            val wavFile = File(offlineAudioPath!!)
            val timings = decodeWordTimings(wordTimingsJson).ifEmpty {
                buildEstimatedWordTimings(currentText, estimateWavDurationMs(wavFile))
            }
            playOfflineAudio(activeId, wavFile.absolutePath, timings, anchorOffset)
        } else if (wasBilingual) {
            playBilingualSegment(
                chapterId = activeId,
                segmentIndex = targetIdx,
                phase = previousPhase,
                cycleStepIndex = previousStepIdx
            )
        } else {
            playLiveTtsFromSegment(
                chapterId = activeId,
                segmentIndex = targetIdx,
                initialWordOverride = initWord
            )
        }
        return true
    }

    fun hasRestrictedCharRanges(): Boolean = currentRestrictedCharRanges.isNotEmpty()

    private fun resetInFlightPlaybackForTransition(
        stopTts: Boolean,
        clearPrefetchMemory: Boolean = false
    ) {
        playbackGeneration++
        cancelLiveStallWatchdog()
        activeLiveUtteranceId = null
        lastLiveRangeAtMs = 0L
        msPlaybackJob?.cancel()
        stopPreviewAudio()
        cancelRangeSyncJobs()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        stopNativeAudioTrackAndSession()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()
        utteranceSpeakLeadShifts.clear()
        utteranceErrorRetries.clear()
        if (clearPrefetchMemory) {
            prefetchedMsSegments.clear()
        }
        if (stopTts) {
            runCatching { tts?.stop() }
        }
    }

    /**
     * Updates restricted character ranges for the currently active chapter while playback is paused,
     * so saving a new paragraph repeat rule immediately replaces any previous slice.
     */
    fun applyRestrictedRangesWhilePaused(
        chapterId: String,
        chapterText: String,
        mediaRanges: List<IntRange> = emptyList(),
        restrictedCharRanges: List<IntRange>,
        isTranslation: Boolean = false,
        translationTargetLang: String = currentTranslationTargetLang
    ): Boolean {
        val st = _state.value
        if (st.isPlaying || st.activeChapterId != chapterId) return false
        if (isBilingualActive && isTranslation) return false
        val normalized = normalizeRestrictedCharRanges(restrictedCharRanges, chapterText.length)
        if (normalized == currentRestrictedCharRanges &&
            currentText == chapterText &&
            isTranslationTrackActive == isTranslation &&
            currentTranslationTargetLang == translationTargetLang
        ) {
            return false
        }
        resetInFlightPlaybackForTransition(stopTts = false, clearPrefetchMemory = true)
        isTranslationTrackActive = isTranslation
        currentTranslationTargetLang = translationTargetLang
        prepareChapter(chapterId, chapterText, mediaRanges, normalized)
        val firstSeg = currentSegments.firstOrNull()
        val initWord = firstSeg?.let { findFirstWordInSegment(it) }
        val (elSec, totSec, remSec) = computePlaybackClockSec(
            segmentIndex = 0,
            segPlayedMs = 0L,
            segTotalMs = 0L,
            rate = st.speechRate,
            multiplier = if (isBilingualActive) 2 else 1
        )
        _state.update {
            it.copy(
                currentSegmentIndex = 0,
                totalSegments = currentSegments.size,
                currentProgressFraction = 0f,
                elapsedDurationSec = elSec,
                totalDurationSec = totSec,
                remainingDurationSec = remSec,
                activeSegmentRange = firstSeg?.let { s -> s.startChar until s.endChar },
                activeWordRange = initWord,
                activeSegmentIsDialogue = firstSeg?.isDialogue ?: false
            )
        }
        syncNotificationState()
        return true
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
            val rate = _state.value.speechRate.coerceAtLeast(0.5f)
            val totalSec = ((durationMs / 1000f) / rate).roundToInt().coerceAtLeast(1)
            val elapsedSec = ((targetMs / 1000f) / rate).roundToInt().coerceIn(0, totalSec)
            val remSec = (totalSec - elapsedSec).coerceAtLeast(0)
            _state.update {
                it.copy(
                    currentSegmentIndex = segIdx,
                    currentProgressFraction = clamped,
                    elapsedDurationSec = elapsedSec,
                    totalDurationSec = totalSec,
                    remainingDurationSec = remSec,
                    activeSegmentRange = match?.let { m -> m.segmentStartChar until m.segmentEndChar },
                    activeWordRange = match?.let { m -> m.startChar until m.endChar }
                )
            }
            syncNotificationState()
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
                ?: currentWordTimings.lastOrNull { it.startChar <= targetSeg.endChar }
                ?: currentWordTimings.lastOrNull()
            val dur = runCatching { mediaPlayer?.duration }.getOrNull()?.coerceAtLeast(1) ?: 1
            val fallbackFrac = (targetIdx.toFloat() / currentSegments.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            val targetMs = timing?.startMs ?: (dur * fallbackFrac).toLong()
            runCatching { mediaPlayer?.seekTo(targetMs.toInt()) }
            val rate = _state.value.speechRate.coerceAtLeast(0.5f)
            val totalSec = ((dur / 1000f) / rate).roundToInt().coerceAtLeast(1)
            val elapsedSec = ((targetMs / 1000f) / rate).roundToInt().coerceIn(0, totalSec)
            val remSec = (totalSec - elapsedSec).coerceAtLeast(0)
            _state.update {
                it.copy(
                    currentSegmentIndex = targetIdx,
                    currentProgressFraction = (targetMs.toFloat() / dur).coerceIn(0f, 1f),
                    elapsedDurationSec = elapsedSec,
                    totalDurationSec = totalSec,
                    remainingDurationSec = remSec,
                    activeSegmentRange = targetSeg.startChar until targetSeg.endChar,
                    activeWordRange = timing?.let { t -> t.startChar until t.endChar }
                )
            }
            syncNotificationState()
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
        pendingResumeChapterId = null
        pendingResumeCharOffset = null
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

    private fun cancelLiveStallWatchdog() {
        liveStallWatchdogJob?.cancel()
        liveStallWatchdogJob = null
    }

    private fun pausePlaybackInternal(abandonFocus: Boolean) {
        playbackGeneration++
        cancelLiveStallWatchdog()
        msPlaybackJob?.cancel()
        stopPreviewAudio()
        cancelRangeSyncJobs()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        pauseChapterPrefetch()
        stopNativeAudioTrackAndSession()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()
        utteranceSpeakLeadShifts.clear()
        utteranceErrorRetries.clear()
        tts?.stop()
        mediaPlayer?.let {
            runCatching { if (it.isPlaying) it.pause() }
        }
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
        syncNotificationState()
        if (abandonFocus && !_notesAudioState.value.isPlaying) {
            abandonAudioFocus()
        } else {
            releasePlaybackWakeLock()
        }
    }

    fun stopAllPlayback() {
        playbackGeneration++
        pendingResumeChapterId = null
        pendingResumeCharOffset = null
        cancelLiveStallWatchdog()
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
        utteranceErrorRetries.clear()
        prefetchedMsSegments.clear()
        tts?.stop()
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        isBilingualActive = false
        isTranslationTrackActive = false
        stopNotesPcmPlayback()
        notesQueue = emptyList()
        _notesAudioState.value = NotesAudioUiState()
        segmentMeasuredDurationsMs.clear()
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isOfflineAudioMode = false,
                activeChapterId = null,
                currentSegmentIndex = 0,
                totalSegments = 0,
                currentProgressFraction = 0f,
                elapsedDurationSec = 0,
                totalDurationSec = 0,
                remainingDurationSec = 0,
                statusMessage = "",
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeTranslatedWordRange = null,
                activeSegmentRange = null,
                activeWordRange = null,
                activeSegmentIsDialogue = false
            )
        }
        abandonAudioFocus()
        TtsNotificationBridge.dismiss(context)
    }

    val isBilingualPlaybackActive: Boolean
        get() = isBilingualActive

    val isTranslationTrackPlaybackActive: Boolean
        get() = isTranslationTrackActive

    fun stopPlaybackAndClearTrack() {
        playbackGeneration++
        pendingResumeChapterId = null
        pendingResumeCharOffset = null
        cancelLiveStallWatchdog()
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
        utteranceErrorRetries.clear()
        prefetchedMsSegments.clear()
        runCatching { tts?.stop() }
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        isBilingualActive = false
        isTranslationTrackActive = false
        currentTranslatedText = ""
        currentTranslatedSegments = emptyList()
        currentRestrictedCharRanges = emptyList()
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isOfflineAudioMode = false,
                activeChapterId = null,
                currentSegmentIndex = 0,
                totalSegments = 0,
                currentProgressFraction = 0f,
                elapsedDurationSec = 0,
                totalDurationSec = 0,
                remainingDurationSec = 0,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeTranslatedWordRange = null,
                activeSegmentRange = null,
                activeWordRange = null,
                activeSegmentIsDialogue = false
            )
        }
        syncNotificationState()
        if (!_notesAudioState.value.isPlaying) {
            abandonAudioFocus()
        }
    }

    private data class DownloadedSegmentPart(
        val index: Int,
        val segment: SegmentRange,
        val partFile: File,
        val spokenMapping: SpokenTextMapping,
        val exactBoundaries: List<MsWordBoundary>?,
        val leadingTrimmedMs: Long,
        val acousticMapping: SpokenTextMapping? = null,
        val kittenTimings: List<com.example.engine.kitten.KittenWordTiming>? = null,
        val durationMs: Long = 0L,
        val precomputedAcousticTimings: List<WordTiming>? = null
    )

    private suspend fun createInitializedTtsInstance(
        targetPkg: String?,
        timeoutMs: Long = 12_000L
    ): TextToSpeech? = withTimeoutOrNull(timeoutMs) {
        // TextToSpeech must be created and driven on the main thread with a Looper.
        // Creating it from Dispatchers.IO makes several third-party engines fail to answer.
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { cont ->
                var createdEngine: TextToSpeech? = null
                var pendingStatus: Int? = null
                var finished = false
                fun finishInit(status: Int, engine: TextToSpeech?) {
                    if (finished || !cont.isActive) return
                    finished = true
                    if (status == TextToSpeech.SUCCESS && engine != null) {
                        runCatching {
                            if (engine.voice == null) engine.language = Locale("pt", "BR")
                        }
                        cont.resume(engine)
                    } else {
                        runCatching { engine?.shutdown() }
                        cont.resume(null)
                    }
                }
                val listener = TextToSpeech.OnInitListener { status ->
                    val eng = createdEngine
                    if (eng == null) {
                        pendingStatus = status
                    } else {
                        finishInit(status, eng)
                    }
                }
                createdEngine = runCatching {
                    if (targetPkg.isNullOrBlank()) {
                        TextToSpeech(context.applicationContext, listener)
                    } else {
                        TextToSpeech(context.applicationContext, listener, targetPkg)
                    }
                }.getOrNull()
                val pending = pendingStatus
                if (createdEngine == null) {
                    if (!finished && cont.isActive) cont.resume(null)
                } else if (pending != null) {
                    finishInit(pending, createdEngine)
                }
                cont.invokeOnCancellation {
                    if (!finished) runCatching { createdEngine?.shutdown() }
                }
            }
        }
    }

    private suspend fun ensureIsolatedDownloadTts(targetPkg: String?): TextToSpeech? {
        val existing = downloadTts
        if (existing != null && downloadTtsPkg == targetPkg) return existing
        releaseIsolatedDownloadTts()
        downloadTtsPkg = targetPkg
        val created = createInitializedTtsInstance(targetPkg, timeoutMs = 12_000L)
        downloadTts = created
        if (created == null) downloadTtsPkg = null
        return created
    }

    private suspend fun ensurePrefetchTtsSlotLocked(slot: IsolatedTtsSlot, targetPkg: String?): TextToSpeech? {
        val existing = slot.engine
        if (existing != null && slot.pkg == targetPkg) return existing
        slot.engine = null
        slot.pkg = null
        if (existing != null) {
            withContext(Dispatchers.Main.immediate) { runCatching { existing.shutdown() } }
        }
        val created = createInitializedTtsInstance(targetPkg, timeoutMs = 9_000L) ?: return null
        withContext(Dispatchers.Main.immediate) {
            runCatching { created.setSpeechRate(_state.value.speechRate) }
            runCatching { created.setPitch(_state.value.pitch) }
        }
        slot.engine = created
        slot.pkg = targetPkg
        return created
    }

    private fun releasePrefetchTtsPoolSync() {
        for (slot in prefetchTtsSlots) {
            val old = slot.engine
            slot.engine = null
            slot.pkg = null
            if (old != null) {
                runCatching { old.shutdown() }
            }
        }
    }

    suspend fun releaseBackgroundDownloadEngine() {
        runCatching { downloadTtsMutex.withLock { releaseIsolatedDownloadTts() } }
    }

    /**
     * Immediately marks any active chapter audiobook download as cancelled in UI state
     * and aborts an in-flight isolated Android TTS synthesis call so the UI never stays
     * stuck showing "Cancelar" while background work unwinds.
     */
    fun cancelActiveChapterDownload(cancelledMessage: String = "Download de áudio cancelado.") {
        chapterDownloadCancelRequested = true
        activeChapterDownloadId.incrementAndGet()
        runCatching { downloadTts?.stop() }
        _state.update {
            if (!it.isDownloadingAudio) it
            else it.copy(
                isDownloadingAudio = false,
                downloadProgress = 0f,
                statusMessage = if (it.isPlaying) it.statusMessage else cancelledMessage
            )
        }
    }

    private suspend fun releaseIsolatedDownloadTts() {
        val old = downloadTts
        downloadTts = null
        downloadTtsPkg = null
        if (old != null) {
            withContext(Dispatchers.Main.immediate) {
                runCatching { old.shutdown() }
            }
        }
    }

    private fun splitTextForExternalDownload(spokenText: String, maxLen: Int = 220): List<String> {
        val clean = spokenText.trim()
        if (clean.length <= maxLen) return listOf(clean)
        val out = mutableListOf<String>()
        var remaining = clean
        while (remaining.length > maxLen) {
            val slice = remaining.substring(0, maxLen)
            val breakIdx = maxOf(
                slice.lastIndexOf('.'),
                slice.lastIndexOf('!'),
                slice.lastIndexOf('?'),
                slice.lastIndexOf(';'),
                slice.lastIndexOf(','),
                slice.lastIndexOf(' ')
            )
            val cut = if (breakIdx >= maxLen / 3) breakIdx + 1 else maxLen
            out.add(remaining.substring(0, cut).trim())
            remaining = remaining.substring(cut).trimStart()
        }
        if (remaining.isNotEmpty()) out.add(remaining)
        return out.filter { it.isNotEmpty() }
    }

    private suspend fun synthesizeSingleChunkWithEngine(
        engineToUse: TextToSpeech,
        useIsolated: Boolean,
        chunkText: String,
        outFile: File,
        utterancePrefix: String,
        speechRate: Float = 1.0f
    ): Boolean {
        val timeoutMs = (((chunkText.length * 130.0) / speechRate.coerceAtLeast(0.5f)).toLong() + 20_000L)
            .coerceIn(25_000L, 180_000L)
        suspend fun runAttempt(usePfd: Boolean): Boolean {
            if (outFile.exists()) outFile.delete()
            return withTimeoutOrNull(timeoutMs) {
                withContext(Dispatchers.Main.immediate) {
                suspendCancellableCoroutine { cont ->
                    val utteranceId = "${utterancePrefix}_${if (usePfd) "pfd" else "file"}_${System.nanoTime()}"
                    engineToUse.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) {
                            if (id == utteranceId && cont.isActive) {
                                if (!useIsolated) attachUtteranceListener(engineToUse)
                                cont.resume(outFile.exists() && outFile.length() > 44L)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            if (id == utteranceId && cont.isActive) {
                                if (!useIsolated) attachUtteranceListener(engineToUse)
                                cont.resume(false)
                            }
                        }

                        override fun onError(id: String?, errorCode: Int) {
                            if (id == utteranceId && cont.isActive) {
                                if (!useIsolated) attachUtteranceListener(engineToUse)
                                cont.resume(false)
                            }
                        }
                    })
                    var openedPfd: ParcelFileDescriptor? = null
                    cont.invokeOnCancellation {
                        runCatching { openedPfd?.close() }
                        if (!useIsolated) runCatching { attachUtteranceListener(engineToUse) }
                    }
                    val params = Bundle()
                    val result = if (usePfd && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching {
                            outFile.parentFile?.mkdirs()
                            val pfd = ParcelFileDescriptor.open(
                                outFile,
                                ParcelFileDescriptor.MODE_CREATE or
                                    ParcelFileDescriptor.MODE_TRUNCATE or
                                    ParcelFileDescriptor.MODE_READ_WRITE
                            )
                            openedPfd = pfd
                            engineToUse.synthesizeToFile(chunkText, params, pfd, utteranceId)
                        }.getOrDefault(TextToSpeech.ERROR)
                    } else {
                        runCatching {
                            engineToUse.synthesizeToFile(chunkText, params, outFile, utteranceId)
                        }.getOrDefault(TextToSpeech.ERROR)
                    }
                    if (result != TextToSpeech.SUCCESS && cont.isActive) {
                        runCatching { openedPfd?.close() }
                        if (!useIsolated) attachUtteranceListener(engineToUse)
                        cont.resume(false)
                    }
                }
                }
            } ?: run {
                if (!useIsolated) runCatching { attachUtteranceListener(engineToUse) }
                false
            }
        }

        if (runAttempt(usePfd = false) && outFile.exists() && outFile.length() > 44L) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (runAttempt(usePfd = true) && outFile.exists() && outFile.length() > 44L) return true
        }
        return false
    }

    private suspend fun synthesizeSegmentWithDedicatedBackgroundTts(
        targetPkg: String?,
        segment: SegmentRange,
        outFile: File,
        speechRate: Float,
        pitch: Float,
        fallbackEngine: TextToSpeech?,
        forTranslation: Boolean = false
    ): Boolean = downloadTtsMutex.withLock {
        val waitStartMs = SystemClock.elapsedRealtime()
        while (androidLiveSynthPriorityCount.get() > 0 && SystemClock.elapsedRealtime() - waitStartMs < 4_000L) {
            currentCoroutineContext().ensureActive()
            delay(35L)
        }
        val isolated = ensureIsolatedDownloadTts(targetPkg)
        val candidates = listOfNotNull(
            isolated?.let { it to true },
            fallbackEngine?.takeIf { it !== isolated }?.let { it to false }
        )
        if (candidates.isEmpty()) return@withLock false
        val spokenText = applyPronunciationRules(segment.text, pronunciationRules).spokenText
        val chunks = splitTextForExternalDownload(spokenText, maxLen = 220)

        for ((engineToUse, useIsolated) in candidates) {
            if (useIsolated && engineToUse !== isolated) continue
            withContext(Dispatchers.Main.immediate) {
                runCatching {
                    engineToUse.setSpeechRate(speechRate)
                    engineToUse.setPitch(pitch)
                }
                if (forTranslation) {
                    val narName = resolveEffectiveAndroidNarrationVoice(
                        engine = engineToUse,
                        isTranslation = true,
                        textHint = segment.text
                    )
                    val resolvedName = if (translatedDialogueVoiceEnabled && segment.isDialogue) {
                        resolveEffectiveAndroidDialogueVoice(
                            engine = engineToUse,
                            isTranslation = true,
                            narrationVoice = narName,
                            textHint = segment.text
                        ) ?: narName
                    } else {
                        narName
                    }
                    val chosenVoice = resolvedName?.let { findMatchingAndroidVoice(engineToUse, it) }
                    if (chosenVoice != null) {
                        runCatching { engineToUse.voice = chosenVoice }
                    } else {
                        applyAndroidVoiceForRole(engineToUse, segment.isDialogue)
                    }
                } else {
                    applyAndroidVoiceForRole(engineToUse, segment.isDialogue)
                }
            }
            if (chunks.size <= 1) {
                val ok = synthesizeSingleChunkWithEngine(
                    engineToUse = engineToUse,
                    useIsolated = useIsolated,
                    chunkText = chunks.firstOrNull().orEmpty(),
                    outFile = outFile,
                    utterancePrefix = "bg_synth_${segment.index}",
                    speechRate = speechRate
                )
                if (ok) return@withLock true
            } else {
                val subFiles = mutableListOf<File>()
                var allOk = true
                for ((cIdx, chunk) in chunks.withIndex()) {
                    val sub = File(outFile.parentFile, "${outFile.nameWithoutExtension}_c$cIdx.wav")
                    subFiles.add(sub)
                    val ok = synthesizeSingleChunkWithEngine(
                        engineToUse = engineToUse,
                        useIsolated = useIsolated,
                        chunkText = chunk,
                        outFile = sub,
                        utterancePrefix = "bg_synth_${segment.index}_c$cIdx",
                        speechRate = speechRate
                    )
                    if (!ok) {
                        allOk = false
                        break
                    }
                }
                if (allOk && subFiles.isNotEmpty()) {
                    mergeWavFiles(subFiles, outFile, pauseMs = 0)
                    subFiles.forEach { runCatching { it.delete() } }
                    if (outFile.exists() && outFile.length() > 44L) return@withLock true
                } else {
                    subFiles.forEach { runCatching { it.delete() } }
                }
            }
        }
        if (isolated != null) {
            // Drop the extra binder after a failed run; stale isolated connections make
            // third-party engines stop answering on the next attempt.
            releaseIsolatedDownloadTts()
        }
        false
    }

    private fun resolveMsVoiceForDownload(segment: SegmentRange, isTranslation: Boolean): String {
        if (!isTranslation) return resolveMsVoiceForSegment(segment)
        val nar = resolveEffectiveMsNarrationVoice(isTranslation = true, textHint = segment.text)
        return if (translatedDialogueVoiceEnabled && segment.isDialogue) {
            resolveEffectiveMsDialogueVoice(
                isTranslation = true,
                narrationVoice = nar,
                textHint = segment.text
            )
        } else {
            nar
        }
    }

    private fun resolveNeuralVoiceForDownload(segment: SegmentRange, isTranslation: Boolean): String {
        if (!isTranslation) return resolveNeuralVoiceForSegment(segment)
        val nar = resolveEffectiveNeuralNarrationVoice(isTranslation = true, textHint = segment.text)
        return if (translatedDialogueVoiceEnabled && segment.isDialogue) {
            resolveEffectiveNeuralDialogueVoice(
                isTranslation = true,
                narrationVoice = nar,
                textHint = segment.text
            ) ?: nar
        } else {
            nar
        }
    }

    suspend fun downloadChapterAudiobook(
        chapterId: String,
        chapterText: String,
        mediaRanges: List<IntRange> = emptyList(),
        onProgress: (Float) -> Unit = {},
        forTranslation: Boolean = false,
        outputFileStemOverride: String? = null,
        bilingualPairedText: String? = null
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val usingNeuralOffline = useNeuralOffline
        val usingRustNative = !usingNeuralOffline && useMicrosoftOnline
        val engine = tts
        val activeEnginePkg = _state.value.activeEnginePackage
        val isBilingualDownload = !bilingualPairedText.isNullOrBlank()
        if (!usingNeuralOffline && !usingRustNative && engine == null) {
            return@withContext Result.failure(IllegalStateException("Motor TTS não inicializado."))
        }
        val requiredNeuralCheckVoice = neuralNarrationVoiceId
        if (usingNeuralOffline && !neuralEngine.isVoiceReadyForSynthesis(requiredNeuralCheckVoice)) {
            return@withContext Result.failure(
                IllegalStateException("Baixe o pacote da voz neural selecionada antes de gerar áudio offline.")
            )
        }
        if (usingNeuralOffline && isBilingualDownload) {
            val transCheckVoice = resolveEffectiveNeuralNarrationVoice(isTranslation = true, textHint = bilingualPairedText)
            if (!neuralEngine.isVoiceReadyForSynthesis(transCheckVoice)) {
                return@withContext Result.failure(
                    IllegalStateException("Baixe o pacote da voz neural de tradução selecionada antes de gerar áudio bilíngue.")
                )
            }
        }
        val canRust = if (usingRustNative) EdgeTtsNative.isAvailable(loadIfNeeded = true) else false
        if (usingRustNative && !canRust && ttsOnlineBackend != "MICROSOFT" && engine == null) {
            return@withContext Result.failure(
                IllegalStateException(
                    "$NATIVE_LIBRARY_UNAVAILABLE_MSG e TTS local não inicializado."
                )
            )
        }

        val myDownloadId = activeChapterDownloadId.incrementAndGet()
        chapterDownloadCancelRequested = false
        val activeRate = _state.value.speechRate
        val activePitch = _state.value.pitch

        withContext(Dispatchers.Main.immediate) {
            if (activeChapterDownloadId.get() == myDownloadId) {
                _state.update {
                    it.copy(
                        isDownloadingAudio = true,
                        downloadProgress = 0.05f,
                        statusMessage = if (it.isPlaying) {
                            it.statusMessage
                        } else {
                            when {
                                isBilingualDownload -> "Gerando áudio bilíngue (Original + Tradução)..."
                                forTranslation -> "Gerando áudio da tradução..."
                                usingNeuralOffline -> "Gerando audiolivro com destaque via Voz Neural Offline..."
                                usingRustNative -> "Gerando audiolivro com destaque via Voz Online..."
                                else -> "Sintetizando audiolivro offline com destaque..."
                            }
                        }
                    )
                }
            }
        }
        onProgress(0.05f)

        val tempFiles = java.util.Collections.synchronizedList(mutableListOf<File>())
        try {
            currentCoroutineContext().ensureActive()
            val synthEntries: List<BilingualDownloadEntry> = if (isBilingualDownload) {
                val origSegs = segmentText(
                    chapterText,
                    if (readFiguresAndTables) emptyList() else mediaRanges,
                    detectDialogue = true,
                    forTranslation = false
                ).ifEmpty { segmentText(chapterText, detectDialogue = true, forTranslation = false) }
                val transSegs = segmentText(
                    bilingualPairedText!!,
                    emptyList(),
                    detectDialogue = true,
                    forTranslation = true
                )
                interleaveBilingualDownloadEntries(origSegs, transSegs)
            } else {
                val segs = segmentText(
                    chapterText,
                    if (forTranslation || readFiguresAndTables) emptyList() else mediaRanges,
                    detectDialogue = true,
                    forTranslation = false
                ).ifEmpty { segmentText(chapterText, detectDialogue = true, forTranslation = false) }
                segs.map { BilingualDownloadEntry(it, isTranslation = false) }
            }
            if (synthEntries.isEmpty()) {
                error("Nenhum texto encontrado neste capítulo/página. Se for PDF digitalizado, execute o OCR primeiro.")
            }

            val totalSegs = synthEntries.size.coerceAtLeast(1)
            val completedSegs = AtomicInteger(0)

            suspend fun reportSegDone() {
                if (activeChapterDownloadId.get() != myDownloadId || chapterDownloadCancelRequested) return
                val frac = (completedSegs.incrementAndGet().toFloat() / totalSegs).coerceIn(0f, 1f)
                onProgress(frac)
                withContext(Dispatchers.Main.immediate) {
                    if (activeChapterDownloadId.get() == myDownloadId && !chapterDownloadCancelRequested) {
                        _state.update { it.copy(downloadProgress = frac) }
                    }
                }
            }

            val fileStem = outputFileStemOverride?.takeIf { it.isNotBlank() } ?: chapterId
            val synthesizedParts: List<DownloadedSegmentPart> = if (usingRustNative) {
                val parallelSemaphore = Semaphore(if (_state.value.isPlaying) 2 else 8)
                coroutineScope {
                    synthEntries.mapIndexed { idx, entry ->
                        val segment = entry.segment
                        val segIsTranslation = entry.isTranslation
                        async(Dispatchers.IO) {
                            currentCoroutineContext().ensureActive()
                            val partFile = File(audioDir, "${fileStem}_part_${idx}_${System.nanoTime()}.wav")
                            tempFiles.add(partFile)
                            val spokenMapping = applyPronunciationRules(segment.text, pronunciationRules)
                            var exactBoundaries: List<MsWordBoundary>? = null
                            var leadingTrimmedMsForSegment = 0L
                            var segDurationMsKnown = 0L

                            if (!hasSpeakableContent(spokenMapping.spokenText)) {
                                writePcm16MonoWavFile(ByteArray(4800), AudioExportEngine.TARGET_VOICE_SAMPLE_RATE, partFile)
                                segDurationMsKnown = 100L
                            } else {
                                val voiceName = resolveMsVoiceForDownload(segment, segIsTranslation)
                                // Release the network semaphore before MediaCodec MP3 decoding so
                                // subsequent WebSocket fetches overlap with local audio decoding.
                                val msDirect = parallelSemaphore.withPermit {
                                    currentCoroutineContext().ensureActive()
                                    msClient.synthesizeSpeechToMp3WithBoundaries(
                                        text = spokenMapping.spokenText,
                                        voiceShortName = voiceName,
                                        speechRate = activeRate,
                                        pitch = activePitch
                                    ).getOrNull()
                                }
                                currentCoroutineContext().ensureActive()
                                val pcm24Shorts = msDirect?.mp3File?.let {
                                    MicrosoftTtsClient.decodeMp3ToMonoShorts(
                                        it,
                                        AudioExportEngine.TARGET_VOICE_SAMPLE_RATE
                                    )
                                }
                                if (msDirect != null && pcm24Shorts != null && pcm24Shorts.isNotEmpty()) {
                                    val pcm24Bytes = ByteArray(pcm24Shorts.size * 2)
                                    ByteBuffer.wrap(pcm24Bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm24Shorts)
                                    writePcm16MonoWavFile(pcm24Bytes, AudioExportEngine.TARGET_VOICE_SAMPLE_RATE, partFile)
                                    segDurationMsKnown = (pcm24Shorts.size * 1000L) / AudioExportEngine.TARGET_VOICE_SAMPLE_RATE
                                    exactBoundaries = msDirect.wordBoundaries.takeIf { it.isNotEmpty() }
                                } else if (canRust) {
                                    val rustRes = synthesizeSegmentViaRustNativeToWav(
                                        segment = segment,
                                        spokenText = spokenMapping.spokenText,
                                        voice = voiceName,
                                        speechRate = activeRate,
                                        pitch = activePitch,
                                        outWavFile = partFile
                                    )
                                    currentCoroutineContext().ensureActive()
                                    val leadMs = rustRes.getOrNull()
                                    if (leadMs != null && partFile.exists()) {
                                        leadingTrimmedMsForSegment = leadMs
                                    } else {
                                        val okBg = synthesizeSegmentWithDedicatedBackgroundTts(
                                            targetPkg = activeEnginePkg,
                                            segment = segment,
                                            outFile = partFile,
                                            speechRate = activeRate,
                                            pitch = activePitch,
                                            fallbackEngine = if (_state.value.isPlaying) null else engine,
                                            forTranslation = segIsTranslation
                                        )
                                        if (!okBg || !partFile.exists()) {
                                            val rustErr = rustRes.exceptionOrNull()?.localizedMessage ?: "Falha na voz online."
                                            error("Falha ao sintetizar segmento ${idx + 1}: $rustErr")
                                        }
                                    }
                                } else {
                                    val okBg = synthesizeSegmentWithDedicatedBackgroundTts(
                                        targetPkg = activeEnginePkg,
                                        segment = segment,
                                        outFile = partFile,
                                        speechRate = activeRate,
                                        pitch = activePitch,
                                        fallbackEngine = if (_state.value.isPlaying) null else engine,
                                        forTranslation = segIsTranslation
                                    )
                                    if (!okBg || !partFile.exists()) {
                                        error("Falha ao sintetizar segmento ${idx + 1}.")
                                    }
                                }
                                if (exactBoundaries == null) {
                                    exactBoundaries = msClient.lookupCachedWordBoundaries(
                                        spokenMapping.spokenText, voiceName, activeRate, activePitch
                                    )
                                }
                            }
                            currentCoroutineContext().ensureActive()
                            reportSegDone()
                            DownloadedSegmentPart(
                                index = idx,
                                segment = segment,
                                partFile = partFile,
                                spokenMapping = spokenMapping,
                                exactBoundaries = exactBoundaries,
                                leadingTrimmedMs = leadingTrimmedMsForSegment,
                                durationMs = segDurationMsKnown
                            )
                        }
                    }.awaitAll().sortedBy { it.index }
                }
            } else {
                synthEntries.mapIndexed { idx, entry ->
                    val segment = entry.segment
                    val segIsTranslation = entry.isTranslation
                    currentCoroutineContext().ensureActive()
                    val partFile = File(audioDir, "${fileStem}_part_${idx}_${System.nanoTime()}.wav")
                    tempFiles.add(partFile)
                    val spokenMapping = applyPronunciationRules(segment.text, pronunciationRules)
                    var leadingTrimmedMsForSegment = 0L
                    var segDurationMsKnown = 0L
                    var precomputedAcoustic: List<WordTiming>? = null
                    var kittenTimingsForSegment: List<com.example.engine.kitten.KittenWordTiming>? = null
                    val targetNeuralVoice = if (usingNeuralOffline) {
                        resolveNeuralVoiceForDownload(segment, segIsTranslation)
                    } else ""
                    val neuralTimingMappingForSegment = if (usingNeuralOffline) {
                        neuralTimingMapping(spokenMapping, targetNeuralVoice)
                    } else null

                    if (usingNeuralOffline) {
                        val voiceId = targetNeuralVoice
                        if (!hasSpeakableContent(spokenMapping.spokenText)) {
                            writePcm16MonoWavFile(ByteArray(4800), AudioExportEngine.TARGET_VOICE_SAMPLE_RATE, partFile)
                            segDurationMsKnown = 100L
                        } else {
                            val neuralRes = neuralEngine.synthesizeToMono48kPcm(
                                text = spokenMapping.spokenText,
                                voiceOrCloneId = voiceId,
                                speechRate = activeRate,
                                pitch = activePitch,
                                voiceQuality = voiceQuality,
                                expressiveness = expressiveness,
                                sentencePauseMs = sentencePauseMs,
                                isBackgroundDownload = true
                            )
                            val neuralPair = neuralRes.getOrNull()
                            if (neuralPair != null && neuralPair.first.size >= 64) {
                                val pcm24Shorts = AudioExportEngine.downsample48kBytesTo24kShorts(neuralPair.first)
                                val pcm24Bytes = ByteArray(pcm24Shorts.size * 2)
                                ByteBuffer.wrap(pcm24Bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm24Shorts)
                                writePcm16MonoWavFile(pcm24Bytes, AudioExportEngine.TARGET_VOICE_SAMPLE_RATE, partFile)
                                segDurationMsKnown = (pcm24Shorts.size * 1000L) / AudioExportEngine.TARGET_VOICE_SAMPLE_RATE
                                leadingTrimmedMsForSegment = neuralPair.second
                                if (OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(voiceId)?.isKittenBacked == true &&
                                    neuralTimingMappingForSegment != null
                                ) {
                                    kittenTimingsForSegment = neuralEngine.takeKittenWordTimings(
                                        neuralTimingMappingForSegment.spokenText,
                                        voiceId,
                                        activeRate,
                                        activePitch
                                    )
                                }
                                if (kittenTimingsForSegment.isNullOrEmpty()) {
                                    precomputedAcoustic = buildAcousticPcmWordTimings(
                                        segment = segment,
                                        pcmBytes = pcm24Bytes,
                                        sampleRate = AudioExportEngine.TARGET_VOICE_SAMPLE_RATE,
                                        spokenMapping = neuralTimingMappingForSegment ?: spokenMapping
                                    ).takeIf { it.isNotEmpty() }
                                }
                            } else {
                                error(neuralRes.exceptionOrNull()?.localizedMessage ?: "Falha na síntese neural offline.")
                            }
                        }
                    } else {
                        if (!hasSpeakableContent(spokenMapping.spokenText)) {
                            writePcm16MonoWavFile(ByteArray(4800), AudioExportEngine.TARGET_VOICE_SAMPLE_RATE, partFile)
                            segDurationMsKnown = 100L
                        } else {
                            val synthesized = synthesizeSegmentWithDedicatedBackgroundTts(
                                targetPkg = activeEnginePkg,
                                segment = segment,
                                outFile = partFile,
                                speechRate = activeRate,
                                pitch = activePitch,
                                fallbackEngine = if (_state.value.isPlaying) null else engine,
                                forTranslation = segIsTranslation
                            )
                            if (!synthesized || !partFile.exists()) {
                                error("O motor '${_state.value.activeEngineLabel}' não retornou áudio gravável no segmento ${idx + 1}.")
                            }
                        }
                    }
                    reportSegDone()
                    DownloadedSegmentPart(
                        index = idx,
                        segment = segment,
                        partFile = partFile,
                        spokenMapping = spokenMapping,
                        exactBoundaries = null,
                        leadingTrimmedMs = leadingTrimmedMsForSegment,
                        acousticMapping = neuralTimingMappingForSegment,
                        kittenTimings = kittenTimingsForSegment,
                        durationMs = segDurationMsKnown,
                        precomputedAcousticTimings = precomputedAcoustic
                    )
                }
            }

            val interPartPauseMs = sentencePauseMs.coerceIn(50, 800).toLong()
            val capturedTimings = mutableListOf<WordTiming>()
            var cumulativeMs = 0L
            for ((partPos, part) in synthesizedParts.withIndex()) {
                val segDurationMs = (if (part.durationMs > 0L) part.durationMs else estimateWavDurationMs(part.partFile))
                    .coerceAtLeast(320L)
                val segWordTimings = if (!part.exactBoundaries.isNullOrEmpty()) {
                    mapMsBoundariesToSegmentTimings(
                        segment = part.segment,
                        boundaries = part.exactBoundaries,
                        leadingTrimmedMs = part.leadingTrimmedMs,
                        fallbackTotalMs = segDurationMs,
                        spokenMapping = part.spokenMapping
                    ).map {
                        it.copy(startMs = cumulativeMs + it.startMs, endMs = cumulativeMs + it.endMs)
                    }
                } else if (!part.kittenTimings.isNullOrEmpty() && part.acousticMapping != null) {
                    val mapping = part.acousticMapping
                    val mapLen = mapping.spokenText.length
                    part.kittenTimings.mapNotNull { t ->
                        if (mapLen <= 0) return@mapNotNull null
                        val s = t.startChar.coerceIn(0, mapLen - 1)
                        val e = (t.endChar - 1).coerceIn(s, mapLen - 1)
                        val origStart = mapping.mapToOriginalStart.getOrElse(s) { 0 }
                        val origEnd = mapping.mapToOriginalEnd.getOrElse(e) { origStart + 1 }
                            .coerceAtLeast(origStart + 1)
                        WordTiming(
                            startChar = (part.segment.startChar + origStart).coerceAtMost(part.segment.endChar),
                            endChar = (part.segment.startChar + origEnd)
                                .coerceIn(part.segment.startChar + origStart + 1, part.segment.endChar),
                            segmentStartChar = part.segment.startChar,
                            segmentEndChar = part.segment.endChar,
                            startMs = cumulativeMs + t.startMs,
                            endMs = cumulativeMs + maxOf(t.endMs, t.startMs + 15L)
                        )
                    }
                } else if (!part.precomputedAcousticTimings.isNullOrEmpty()) {
                    part.precomputedAcousticTimings.map {
                        it.copy(startMs = cumulativeMs + it.startMs, endMs = cumulativeMs + it.endMs)
                    }
                } else {
                    val wavBytes = runCatching { part.partFile.readBytes() }.getOrNull()
                    val parsedWav = wavBytes?.let { AudioExportEngine.parseWavPcm(it) }
                    val acoustic = if (parsedWav != null && parsedWav.sampleRate > 0) {
                        val mono = AudioExportEngine.downmixToMono(parsedWav.samples, parsedWav.channels)
                        val pcm = ByteArray(mono.size * 2)
                        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(mono)
                        buildAcousticPcmWordTimings(part.segment, pcm, parsedWav.sampleRate, part.acousticMapping ?: part.spokenMapping)
                    } else null

                    if (!acoustic.isNullOrEmpty()) {
                        acoustic.map { it.copy(startMs = cumulativeMs + it.startMs, endMs = cumulativeMs + it.endMs) }
                    } else {
                        val speechWindow = AudioExportEngine.detectActiveSpeechWindowMs(part.partFile)
                            ?: (0L to segDurationMs)
                        val activeStartMs = cumulativeMs + speechWindow.first
                        val activeDurationMs = (speechWindow.second - speechWindow.first).coerceAtLeast(180L)
                        buildSegmentWordTimings(
                            segment = part.segment,
                            segmentStartMs = activeStartMs,
                            segmentDurationMs = activeDurationMs
                        )
                    }
                }
                capturedTimings.addAll(segWordTimings)
                cumulativeMs += segDurationMs + if (partPos < synthesizedParts.lastIndex) interPartPauseMs else 0L
            }

            val orderedPartFiles = synthesizedParts.map { it.partFile }
            val invalidPart = synthesizedParts.firstOrNull { !isValidWavFile(it.partFile) }
            if (invalidPart != null) {
                error("Falha ao sintetizar o segmento ${invalidPart.index + 1}: áudio WAV ausente ou inválido.")
            }

            // Merge directly into a primitive 24 kHz mono ShortArray (zero Short boxing) and encode to
            // compact 64 kbps AAC-LC .m4a (~92% smaller than 48 kHz WAV). Fall back to 24 kHz WAV if needed.
            val targetCacheRate = AudioExportEngine.TARGET_VOICE_SAMPLE_RATE
            val merged24kPcm = mergeWavPartsToMonoShorts(orderedPartFiles, targetCacheRate, interPartPauseMs.toInt())
            val finalM4a = File(audioDir, "${fileStem}.m4a")
            val staleWav = File(audioDir, "${fileStem}.wav")
            val m4aEncodedOk = AudioExportEngine.encodePcmToM4aFile(
                pcmMono = merged24kPcm,
                sampleRate = targetCacheRate,
                outFile = finalM4a,
                bitrate = AudioExportEngine.VOICE_AAC_BITRATE
            )
            val finalAudioFile: File = if (m4aEncodedOk && AudioExportEngine.isValidM4aFile(finalM4a)) {
                OfflineAudioMetadataStore.deleteAudioAndSidecars(staleWav.absolutePath)
                finalM4a
            } else {
                runCatching { finalM4a.delete() }
                writePcm16MonoShortsToWavFile(merged24kPcm, targetCacheRate, staleWav)
                if (!isValidWavFile(staleWav)) {
                    error("Falha ao gerar o audiolivro: o arquivo de áudio final está inválido ou vazio.")
                }
                staleWav
            }
            orderedPartFiles.forEach { it.delete() }
            val voiceSig = currentVoiceSignature()
            runCatching {
                File("${finalAudioFile.absolutePath}.voice.txt").writeText(voiceSig.stamp)
                OfflineAudioMetadataStore.writeMeta(
                    OfflineAudioMeta(
                        chapterId = chapterId,
                        audioFilePath = finalAudioFile.absolutePath,
                        voiceKey = voiceSig.voiceKey,
                        voiceDisplayName = voiceSig.displayName,
                        engineLabel = voiceSig.engineLabel,
                        downloadedAtMs = System.currentTimeMillis(),
                        sizeBytes = finalAudioFile.length().coerceAtLeast(0L)
                    )
                )
            }

            val timingsJson = encodeWordTimings(capturedTimings)
            withContext(Dispatchers.Main.immediate) {
                if (activeChapterDownloadId.get() == myDownloadId) {
                    _state.update {
                        it.copy(
                            isDownloadingAudio = false,
                            downloadProgress = 1f,
                            statusMessage = if (it.isPlaying) {
                                it.statusMessage
                            } else {
                                "Audiolivro com destaque salvo em formato compacto."
                            }
                        )
                    }
                }
            }
            onProgress(1f)
            // Keep isolated download TTS binding warm across consecutive chapters in a batch;
            // BatchAudioExportCoordinator calls releaseBackgroundDownloadEngine() when the queue drains.
            Result.success(finalAudioFile.absolutePath to timingsJson)
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                runCatching { downloadTtsMutex.withLock { releaseIsolatedDownloadTts() } }
                tempFiles.forEach { runCatching { it.delete() } }
                if (activeChapterDownloadId.get() == myDownloadId) {
                    withContext(Dispatchers.Main.immediate) {
                        _state.update {
                            it.copy(
                                isDownloadingAudio = false,
                                downloadProgress = 0f,
                                statusMessage = if (it.isPlaying) it.statusMessage else "Download de áudio cancelado."
                            )
                        }
                    }
                }
            }
            throw e
        } catch (e: Exception) {
            withContext(NonCancellable) {
                runCatching { downloadTtsMutex.withLock { releaseIsolatedDownloadTts() } }
                tempFiles.forEach { runCatching { it.delete() } }
            }
            Log.e(TAG, "Failed to synthesize offline audiobook", e)
            if (activeChapterDownloadId.get() == myDownloadId) {
                withContext(Dispatchers.Main.immediate) {
                    _state.update {
                        it.copy(
                            isDownloadingAudio = false,
                            downloadProgress = 0f,
                            statusMessage = if (it.isPlaying) {
                                it.statusMessage
                            } else {
                                e.localizedMessage ?: "Erro ao baixar áudio."
                            }
                        )
                    }
                }
            }
            Result.failure(e)
        }
    }

    private suspend fun synthesizeSegmentToFileUnlocked(
        engine: TextToSpeech,
        segment: SegmentRange,
        outFile: File,
        networkAvailable: Boolean,
        restoreLiveListener: Boolean,
        rateOverride: Float? = null,
        pitchOverride: Float? = null,
        narrationVoiceOverride: String? = null,
        dialogueVoiceOverride: String? = null,
        dialogueEnabledOverride: Boolean? = null
    ): SynthToFileResult {
        val spokenText = applyPronunciationRules(segment.text, pronunciationRules).spokenText
        val effRate = (rateOverride ?: _state.value.speechRate).coerceAtLeast(0.5f)
        val effPitch = pitchOverride ?: _state.value.pitch
        // File synthesis normally takes at least as long as speaking the text. A fixed 14s timeout
        // made long segments fail and permanently marked real engines as not supporting files.
        val timeoutMs = (((spokenText.length * 130.0) / effRate).toLong() + 20_000L)
            .coerceIn(25_000L, 180_000L)
        fun maybeRestoreListener() {
            if (restoreLiveListener) {
                runCatching { attachUtteranceListener(engine) }
            }
        }
        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main.immediate) {
                if (!restoreLiveListener) {
                    runCatching { engine.setSpeechRate(effRate) }
                    runCatching { engine.setPitch(effPitch) }
                }
                // Apply role voice while caller holds the engine's mutex so concurrent calls never swap voices mid-utterance.
                applyAndroidVoiceForRole(
                    engine = engine,
                    isDialogue = segment.isDialogue,
                    networkAvailable = networkAvailable,
                    narrationVoiceOverride = narrationVoiceOverride,
                    dialogueVoiceOverride = dialogueVoiceOverride,
                    dialogueEnabledOverride = dialogueEnabledOverride
                )
                suspendCancellableCoroutine { cont ->
                    val utteranceId = "synth_${segment.index}_${System.nanoTime()}"
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) {
                            if (id == utteranceId && cont.isActive) {
                                maybeRestoreListener()
                                cont.resume(SynthToFileResult.OK)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            if (id == utteranceId && cont.isActive) {
                                maybeRestoreListener()
                                cont.resume(SynthToFileResult.FAILED)
                            }
                        }

                        override fun onError(id: String?, errorCode: Int) {
                            if (id == utteranceId && cont.isActive) {
                                maybeRestoreListener()
                                cont.resume(SynthToFileResult.FAILED)
                            }
                        }
                    })
                    cont.invokeOnCancellation {
                        maybeRestoreListener()
                    }
                    val params = Bundle()
                    val result = runCatching {
                        engine.synthesizeToFile(spokenText, params, outFile, utteranceId)
                    }.getOrDefault(TextToSpeech.ERROR)
                    if (result != TextToSpeech.SUCCESS && cont.isActive) {
                        maybeRestoreListener()
                        cont.resume(SynthToFileResult.REJECTED)
                    }
                }
            }
        } ?: run {
            maybeRestoreListener()
            SynthToFileResult.FAILED
        }
    }

    private suspend fun synthesizeAndroidSegmentTo48kPcm(
        engine: TextToSpeech,
        segment: SegmentRange,
        networkAvailable: Boolean,
        isPrefetch: Boolean = false,
        rateOverride: Float? = null,
        pitchOverride: Float? = null,
        narrationVoiceOverride: String? = null,
        dialogueVoiceOverride: String? = null,
        dialogueEnabledOverride: Boolean? = null
    ): Pair<ByteArray, Long>? = withContext(Dispatchers.IO) {
        val cleanText = applyPronunciationRules(segment.text, pronunciationRules).spokenText
        if (!hasSpeakableContent(cleanText)) return@withContext null
        val activePkg = _state.value.activeEnginePackage
        if (isEngineMarkedWithoutSynthToFile(activePkg)) return@withContext null

        val useIsolatedPool = isPrefetch && (activePkg == null || activePkg !in enginesRejectingSecondaryPrefetch)
        if (!isPrefetch) {
            androidLiveSynthPriorityCount.incrementAndGet()
        }
        val tmpWav = File(context.cacheDir, "android_seg_${segment.index}_${System.nanoTime()}.wav")

        try {
            var synthResult: SynthToFileResult? = null
            var triedIsolated = false
            if (useIsolatedPool) {
                val startIdx = (prefetchSlotCursor.getAndIncrement() and Int.MAX_VALUE) % prefetchTtsSlots.size
                var chosenSlot: IsolatedTtsSlot? = null
                for (offset in prefetchTtsSlots.indices) {
                    val candidate = prefetchTtsSlots[(startIdx + offset) % prefetchTtsSlots.size]
                    if (candidate.mutex.tryLock()) {
                        chosenSlot = candidate
                        break
                    }
                }
                if (chosenSlot == null) {
                    val fallbackSlot = prefetchTtsSlots[startIdx]
                    fallbackSlot.mutex.lock()
                    chosenSlot = fallbackSlot
                }
                try {
                    val slotEngine = ensurePrefetchTtsSlotLocked(chosenSlot, activePkg)
                    if (slotEngine != null) {
                        triedIsolated = true
                        synthResult = synthesizeSegmentToFileUnlocked(
                            engine = slotEngine,
                            segment = segment,
                            outFile = tmpWav,
                            networkAvailable = networkAvailable,
                            restoreLiveListener = false,
                            rateOverride = rateOverride,
                            pitchOverride = pitchOverride,
                            narrationVoiceOverride = narrationVoiceOverride,
                            dialogueVoiceOverride = dialogueVoiceOverride,
                            dialogueEnabledOverride = dialogueEnabledOverride
                        )
                    }
                } finally {
                    chosenSlot.mutex.unlock()
                }
                if (triedIsolated && synthResult == SynthToFileResult.REJECTED && activePkg != null) {
                    enginesRejectingSecondaryPrefetch.add(activePkg)
                    synthResult = null
                }
            }

            if (synthResult == null) {
                if (isPrefetch) {
                    while (androidLiveSynthPriorityCount.get() > 0) {
                        currentCoroutineContext().ensureActive()
                        delay(20L)
                    }
                }
                synthResult = androidSynthMutex.withLock {
                    synthesizeSegmentToFileUnlocked(
                        engine = engine,
                        segment = segment,
                        outFile = tmpWav,
                        networkAvailable = networkAvailable,
                        restoreLiveListener = true,
                        rateOverride = rateOverride,
                        pitchOverride = pitchOverride,
                        narrationVoiceOverride = narrationVoiceOverride,
                        dialogueVoiceOverride = dialogueVoiceOverride,
                        dialogueEnabledOverride = dialogueEnabledOverride
                    )
                }
            }

            if (synthResult != SynthToFileResult.OK || !tmpWav.exists() || tmpWav.length() <= 44L) {
                if (!triedIsolated || synthResult != SynthToFileResult.REJECTED) {
                    activePkg?.let { pkg ->
                        val fails = (engineSynthFailureCounts[pkg] ?: 0) + 1
                        engineSynthFailureCounts[pkg] = fails
                        val threshold = if (synthResult == SynthToFileResult.REJECTED) 3 else 5
                        if (fails >= threshold) markEngineWithoutSynthToFile(pkg)
                    }
                }
                return@withContext null
            }
            val parsed = AudioExportEngine.parseWavPcm(tmpWav.readBytes())
            if (parsed == null || parsed.samples.isEmpty() || parsed.sampleRate <= 0) {
                activePkg?.let { pkg ->
                    val fails = (engineSynthFailureCounts[pkg] ?: 0) + 1
                    engineSynthFailureCounts[pkg] = fails
                    if (fails >= 4) markEngineWithoutSynthToFile(pkg)
                }
                return@withContext null
            }
            activePkg?.let {
                engineSynthFailureCounts.remove(it)
                enginesWithoutSynthToFileAtMs.remove(it)
            }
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Android PCM synthesis fallback for seg ${segment.index}: ${e.localizedMessage}")
            null
        } finally {
            runCatching { tmpWav.delete() }
            if (!isPrefetch) {
                androidLiveSynthPriorityCount.decrementAndGet()
            }
        }
    }

    private fun scheduleAndroidPrefetchWindow(
        engine: TextToSpeech,
        chapterId: String,
        fromIndex: Int,
        networkAvailable: Boolean,
        segmentsOverride: List<SegmentRange>? = null,
        stopAtHorizon: Boolean = false,
        maxAheadOverride: Int? = null,
        protectedChapterId: String? = null,
        allowWhilePlayingChapterId: String? = null,
        chapterTitle: String = "",
        isNextChapter: Boolean = false
    ) {
        if (isBilingualActive || useMicrosoftOnline || useNeuralOffline) return
        val activePkg = _state.value.activeEnginePackage
        if (isEngineMarkedWithoutSynthToFile(activePkg)) return
        val isPreloadCancelled = cancelledPreloadChapterId == chapterId
        if (stopAtHorizon && isPreloadCancelled) return
        val segments = segmentsOverride ?: currentSegments
        if (segments.isEmpty()) return

        val sessionTag = androidPrefetchSessionTag()
        if (!stopAtHorizon && (fromIndex >= segments.size ||
                chapterPrefetchCoordinator.isRangeBufferedOrSkipped(chapterId, fromIndex, segments.size) {
                    "${sessionTag}_${chapterId}_$it"
                })
        ) {
            if (preloadChaptersEnabled && !isPreloadCancelled) maybeStartPendingNextChapterPrefetch(chapterId)
            return
        }
        if (fromIndex >= segments.size) return

        val baseProfile = PrefetchEngineProfiles.forEngine(
            PrefetchEngineKind.ANDROID_EXTERNAL_FILE,
            userThreadOverride = prefetchThreadsOverride
        )
        val rawProfile = applyLivePrefetchTuning(baseProfile, PrefetchEngineKind.ANDROID_EXTERNAL_FILE, stopAtHorizon, maxAheadOverride)
        val profile = if (!stopAtHorizon && isPreloadCancelled) {
            rawProfile.copy(maxAheadSegments = 1)
        } else {
            rawProfile
        }
        val (onProgressCb, onStoppedCb) = buildPreloadProgressCallbacks(
            chapterId = chapterId,
            chapterTitle = chapterTitle,
            isNextChapter = isNextChapter,
            trackNotification = preloadChaptersEnabled && !isPreloadCancelled
        )
        val rulesSnapshot = pronunciationRules
        val epochSnapshot = voiceConfigEpoch.get()
        val rateSnapshot = _state.value.speechRate
        val pitchSnapshot = _state.value.pitch
        val narrationVoiceSnapshot = androidNarrationVoiceName ?: _state.value.activeVoiceName
        val dialogueEnabledSnapshot = dialogueVoiceEnabled
        val dialogueVoiceSnapshot = androidDialogueVoiceName

        chapterPrefetchCoordinator.startOrAdvance(
            chapterId = chapterId,
            nextIndex = fromIndex,
            totalSegments = segments.size,
            profile = profile,
            sessionTag = sessionTag,
            stopAtHorizon = stopAtHorizon,
            protectedChapterId = protectedChapterId,
            onChapterBuffered = if (!stopAtHorizon && preloadChaptersEnabled && !isPreloadCancelled) {
                { maybeStartPendingNextChapterPrefetch(chapterId) }
            } else null,
            onProgress = onProgressCb,
            onStopped = onStoppedCb,
            keyForIndex = { idx -> "${sessionTag}_${chapterId}_$idx" },
            shouldContinue = {
                val st = _state.value
                val playbackAllowed = when {
                    allowWhilePlayingChapterId != null ->
                        preloadChaptersEnabled && cancelledPreloadChapterId != chapterId && !st.isDownloadingAudio &&
                            (!st.isPlaying || st.activeChapterId == chapterId || st.activeChapterId == allowWhilePlayingChapterId)
                    stopAtHorizon ->
                        preloadChaptersEnabled && cancelledPreloadChapterId != chapterId &&
                            (!st.isPlaying || st.activeChapterId == chapterId)
                    else ->
                        st.isPlaying && st.activeChapterId == chapterId
                }
                playbackAllowed &&
                    voiceConfigEpoch.get() == epochSnapshot &&
                    androidPrefetchSessionTag() == sessionTag &&
                    tts === engine &&
                    !isBilingualActive &&
                    !useMicrosoftOnline &&
                    !useNeuralOffline &&
                    !isEngineMarkedWithoutSynthToFile(st.activeEnginePackage)
            },
            synthesize = { idx ->
                if (voiceConfigEpoch.get() != epochSnapshot || androidPrefetchSessionTag() != sessionTag) {
                    return@startOrAdvance null
                }
                val segment = segments.getOrNull(idx) ?: return@startOrAdvance null
                val spoken = applyPronunciationRules(segment.text, rulesSnapshot).spokenText
                val recentKey = recentSegmentCacheKey(sessionTag, chapterId, segment, spoken)
                recentAudioCache.get(recentKey)?.let { cached ->
                    return@startOrAdvance SynthesizedSegment(cached.pcmBytes, PrefetchSegmentMeta.PcmOnly(cached.leadingTrimmedMs))
                }
                val res = synthesizeAndroidSegmentTo48kPcm(
                    engine = engine,
                    segment = segment,
                    networkAvailable = networkAvailable || isNetworkAvailable(),
                    isPrefetch = true,
                    rateOverride = rateSnapshot,
                    pitchOverride = pitchSnapshot,
                    narrationVoiceOverride = narrationVoiceSnapshot,
                    dialogueVoiceOverride = dialogueVoiceSnapshot,
                    dialogueEnabledOverride = dialogueEnabledSnapshot
                ) ?: return@startOrAdvance null
                if (voiceConfigEpoch.get() != epochSnapshot || androidPrefetchSessionTag() != sessionTag) {
                    return@startOrAdvance null
                }
                saveRecentAudioAsync(recentKey, res.first, res.second)
                SynthesizedSegment(res.first, PrefetchSegmentMeta.PcmOnly(res.second))
            }
        )
    }

    private fun normalizeRestrictedCharRanges(
        ranges: List<IntRange>,
        textLength: Int
    ): List<IntRange> {
        if (ranges.isEmpty() || textLength <= 0) return emptyList()
        return ranges.mapNotNull { r ->
            val s = r.first.coerceIn(0, textLength)
            val e = r.last.coerceIn(s - 1, textLength - 1)
            if (e >= s) s..e else null
        }.sortedBy { it.first }
    }

    private fun prepareChapter(
        chapterId: String,
        text: String,
        mediaRanges: List<IntRange> = emptyList(),
        restrictedCharRanges: List<IntRange> = emptyList()
    ) {
        resetOnlineSessionHealth(resetRustFallback = false)
        if (
            currentText != text ||
            _state.value.activeChapterId != chapterId ||
            currentExcludedMediaRanges != mediaRanges ||
            currentRestrictedCharRanges != restrictedCharRanges
        ) {
            val restrictedChangedOnSameChapter = _state.value.activeChapterId == chapterId &&
                currentRestrictedCharRanges != restrictedCharRanges
            if (_state.value.activeChapterId != chapterId) {
                pendingResumeChapterId = null
                pendingResumeCharOffset = null
            }
            currentText = text
            currentExcludedMediaRanges = mediaRanges
            currentRestrictedCharRanges = restrictedCharRanges
            segmentMeasuredDurationsMs.clear()
            if (restrictedChangedOnSameChapter) {
                voiceConfigEpoch.incrementAndGet()
                val keepOther = pendingNextChapter?.chapterId?.takeIf { it != chapterId }?.let { setOf(it) } ?: emptySet()
                chapterPrefetchCoordinator.pruneExceptChapters(keepOther, pauseIfNotInKeep = true)
            } else {
                preparePrefetchForChapterSwitch(chapterId)
            }
            prefetchedMsSegments.clear()
            val excludedForSegmentation = if (readFiguresAndTables) emptyList() else mediaRanges
            currentSegments = buildSegmentsForChapter(
                text = text,
                excludedForSegmentation = excludedForSegmentation,
                restrictedCharRanges = restrictedCharRanges
            )
            baseSegments = currentSegments
            val totalChars = currentSegments.sumOf { it.text.length }
            val estSec = estimateSecondsForChars(totalChars, _state.value.speechRate)
            _state.update {
                it.copy(
                    activeChapterId = chapterId,
                    totalSegments = currentSegments.size,
                    currentSegmentIndex = 0,
                    currentProgressFraction = 0f,
                    elapsedDurationSec = 0,
                    totalDurationSec = estSec,
                    remainingDurationSec = estSec
                )
            }
        }
    }

    private fun estimateSecondsForChars(chars: Int, rate: Float): Int {
        val cps = observedCharsPerSec.coerceIn(10.5f, 20.5f)
        val pauseOverheadFactor = 1f + ((sentencePauseMs.coerceIn(0, 800) / 1000f) * 0.011f)
        return ((chars / (cps * rate.coerceAtLeast(0.5f))) * pauseOverheadFactor).roundToInt().coerceAtLeast(1)
    }

    private fun estimateSecondsForText(text: String, rate: Float, pauseMs: Int): Int {
        if (text.isBlank()) return 1
        val cps = observedCharsPerSec.coerceIn(10.5f, 20.5f)
        val baseSec = text.length / (cps * rate.coerceAtLeast(0.5f))
        val sentences = text.count { it == '.' || it == '!' || it == '?' }
        val pauseSec = (sentences * pauseMs.coerceIn(0, 800)) / 1000f
        return (baseSec + pauseSec).roundToInt().coerceAtLeast(1)
    }

    private fun computePlaybackClockSec(
        segmentIndex: Int,
        segPlayedMs: Long,
        segTotalMs: Long,
        rate: Float,
        multiplier: Int = 1
    ): Triple<Int, Int, Int> {
        if (currentSegments.isEmpty()) return Triple(0, 0, 0)
        var elapsedBeforeMs = 0L
        var measuredCpsSum = 0.0
        var measuredCpsCount = 0
        for (i in 0 until currentSegments.size) {
            val m = segmentMeasuredDurationsMs[i]
            if (m != null && m > 400L && currentSegments[i].text.length >= 25) {
                val segCps = (currentSegments[i].text.length * 1000.0) / m.toDouble()
                val normalizedCps = segCps / rate.coerceAtLeast(0.5f)
                if (normalizedCps in 8.0..26.0) {
                    measuredCpsSum += normalizedCps
                    measuredCpsCount++
                }
            }
        }
        if (measuredCpsCount > 0) {
            val blended = ((measuredCpsSum / measuredCpsCount) * 0.65 + observedCharsPerSec * 0.35).toFloat()
            observedCharsPerSec = blended.coerceIn(10.5f, 20.5f)
        }
        for (i in 0 until segmentIndex.coerceAtMost(currentSegments.size)) {
            elapsedBeforeMs += segmentMeasuredDurationsMs[i]
                ?: (estimateSecondsForChars(currentSegments[i].text.length * multiplier, rate) * 1000L)
        }
        val curSeg = currentSegments.getOrNull(segmentIndex)
        val defaultSegMs = if (curSeg != null) {
            estimateSecondsForChars(curSeg.text.length * multiplier, rate) * 1000L
        } else {
            320L
        }
        val effectiveSegTotalMs = maxOf(segTotalMs, segPlayedMs, defaultSegMs, 320L)
        val clampedSegPlayedMs = segPlayedMs.coerceIn(0L, effectiveSegTotalMs)
        var remainingAfterMs = 0L
        for (i in (segmentIndex + 1) until currentSegments.size) {
            remainingAfterMs += segmentMeasuredDurationsMs[i]
                ?: (estimateSecondsForChars(currentSegments[i].text.length * multiplier, rate) * 1000L)
        }
        val totalMs = (elapsedBeforeMs + effectiveSegTotalMs + remainingAfterMs).coerceAtLeast(1000L)
        val elapsedMs = (elapsedBeforeMs + clampedSegPlayedMs).coerceIn(0L, totalMs)
        val remMs = (totalMs - elapsedMs).coerceAtLeast(0L)
        val totalSec = (totalMs / 1000.0).roundToInt().coerceAtLeast(1)
        val elapsedSec = (elapsedMs / 1000.0).roundToInt().coerceIn(0, totalSec)
        val remSec = (remMs / 1000.0).roundToInt().coerceAtLeast(0)
        return Triple(elapsedSec, totalSec, remSec)
    }

    /**
     * Recreates the Android TextToSpeech binding when a third-party engine stops answering.
     * TextToSpeech has no disconnect callback, so after the engine process is killed or its
     * binder goes stale the old instance keeps returning errors forever.
     */
    private fun recoverAndroidEngineAndRestart(chapterId: String, segmentIndex: Int): Boolean {
        if (androidEngineRecoveryInFlight) return false
        val now = SystemClock.elapsedRealtime()
        val last = androidEngineRecoveryAtMs.get()
        if (now - last < 20_000L) return false
        if (!androidEngineRecoveryAtMs.compareAndSet(last, now)) return false
        androidEngineRecoveryInFlight = true
        val targetSeg = segmentIndex.coerceIn(0, (currentSegments.size - 1).coerceAtLeast(0))
        val pkg = _state.value.activeEnginePackage
        val voice = androidNarrationVoiceName ?: _state.value.activeVoiceName
        Log.w(TAG, "Reconectando motor TTS ($pkg) após falhas consecutivas")
        initEngine(pkg, voice)
        scope.launch {
            try {
                var waited = 0L
                while (waited < 8_000L && !_state.value.isReady) {
                    delay(150L)
                    waited += 150L
                }
                if (_state.value.isReady && !useMicrosoftOnline && !useNeuralOffline &&
                    _state.value.activeChapterId == chapterId
                ) {
                    _state.update { it.copy(isPlaying = true, statusMessage = null) }
                    playLiveTtsFromSegment(chapterId, targetSeg)
                } else if (!_state.value.isReady) {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            statusMessage = "O motor de voz externo não respondeu. Reconecte ou escolha outro motor."
                        )
                    }
                }
            } finally {
                androidEngineRecoveryInFlight = false
            }
        }
        return true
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
        val segment = currentSegments.getOrNull(segmentIndex) ?: run {
            _state.update { it.copy(isPlaying = false) }
            return
        }
        val engine = tts ?: run {
            val totalSegs = currentSegments.size.coerceAtLeast(1)
            val progress = if (totalSegs <= 1) 0f else (segmentIndex.toFloat() / totalSegs).coerceIn(0f, 1f)
            val (elSec, totSec, calcRemSec) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
            _state.update {
                it.copy(
                    isPlaying = false,
                    currentSegmentIndex = segmentIndex,
                    totalSegments = currentSegments.size,
                    currentProgressFraction = progress,
                    elapsedDurationSec = elSec,
                    totalDurationSec = totSec,
                    remainingDurationSec = calcRemSec,
                    activeSegmentRange = segment.startChar until segment.endChar,
                    activeWordRange = initialWordOverride ?: findFirstWordInSegment(segment),
                    statusMessage = "Motor de voz TTS indisponível neste dispositivo."
                )
            }
            return
        }

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopPreviewAudio()
        stopNativeAudioTrackAndSession()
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

        applyAndroidVoiceForRole(engine, segment.isDialogue, networkAvailable)
        if (!networkAvailable && !hasUsableOfflineAndroidVoice(engine)) {
            val msg = "Sem internet e sem voz offline instalada para este capítulo."
            _state.update {
                it.copy(
                    isPlaying = false,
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
                val (_, finTot, _) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        currentProgressFraction = 1f,
                        elapsedDurationSec = finTot,
                        totalDurationSec = finTot,
                        remainingDurationSec = 0,
                        activeSegmentRange = null,
                        activeWordRange = null
                    )
                }
                notifyChapterCompletedAndSync()
            }
            return
        }

        if (reuseTrack == null) {
            val (elSec, totSec, calcRemSec) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
            _state.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = true,
                    isOfflineAudioMode = false,
                    activeBilingualPhase = null,
                    activeTranslatedSnippet = null,
                    activeTranslatedWordRange = null,
                    activeChapterId = chapterId,
                    currentSegmentIndex = segmentIndex,
                    totalSegments = currentSegments.size,
                    currentProgressFraction = progress.coerceIn(0f, 1f),
                    elapsedDurationSec = elSec,
                    totalDurationSec = totSec,
                    remainingDurationSec = calcRemSec,
                    activeSegmentRange = segment.startChar until segment.endChar,
                    activeWordRange = null,
                    activeSegmentIsDialogue = segment.isDialogue,
                    statusMessage = null
                )
            }
            syncNotificationState(forceNotify = true)
        }

        val activePkg = _state.value.activeEnginePackage
        if (isEngineMarkedWithoutSynthToFile(activePkg)) {
            pauseChapterPrefetch()
            stopNativeAudioTrackAndSession()
            speakAndroidLiveFallbackSegment(engine, segment, mapping, chapterId, segmentIndex, gen)
            return
        }

        msPlaybackJob = scope.launch {
            val prefKey = androidPrefetchKey(chapterId, segmentIndex)
            val recentKey = recentSegmentCacheKey(androidPrefetchSessionTag(), chapterId, segment, mapping.spokenText)
            val prefEntry = withContext(Dispatchers.IO) {
                runCatching { chapterPrefetchCoordinator.takeOrAwait(prefKey) }.getOrNull()
            }
            val recentHit = if (prefEntry == null) {
                withContext(Dispatchers.IO) { recentAudioCache.get(recentKey) }
            } else null
            if (preloadChaptersEnabled && prefEntry == null && recentHit == null &&
                gen == playbackGeneration && _state.value.isPlaying &&
                (activePkg == null || activePkg !in enginesRejectingSecondaryPrefetch)
            ) {
                // Start prefetching ahead immediately on the isolated TTS slot pool while the live
                // segment synthesizes on the primary engine instance.
                scheduleAndroidPrefetchWindow(engine, chapterId, segmentIndex + 1, networkAvailable)
            }
            val pcmResult = prefEntry?.let { entry ->
                val lead = (entry.metadata as? PrefetchSegmentMeta.PcmOnly)?.leadingTrimmedMs ?: 0L
                entry.pcmBytes to lead
            } ?: recentHit?.let { it.pcmBytes to it.leadingTrimmedMs }
                ?: synthesizeAndroidSegmentTo48kPcm(engine, segment, networkAvailable, isPrefetch = false)

            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch

            if (pcmResult != null && pcmResult.first.size >= 64) {
                val (pcmBytes, leadTrimMs) = pcmResult
                if (recentHit == null) saveRecentAudioAsync(recentKey, pcmBytes, leadTrimMs)
                scheduleAndroidPrefetchWindow(engine, chapterId, segmentIndex + 1, networkAvailable)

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
                val timings = buildAcousticPcmWordTimings(segment, pcmBytes, NATIVE_PCM_SAMPLE_RATE, mapping)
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
                    gen = gen,
                    acousticMapping = mapping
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
                    val earlyLeadFrames = if (hasNextSegment) 480L else 160L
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
                segmentMeasuredDurationsMs[segmentIndex] = totalMs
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
                    pausePrefetchPreservingNextChapter(chapterId)
                    val (_, finTot, _) = computePlaybackClockSec(segmentIndex, totalMs, totalMs, _state.value.speechRate)
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            currentProgressFraction = 1f,
                            elapsedDurationSec = finTot,
                            totalDurationSec = finTot,
                            remainingDurationSec = 0,
                            activeSegmentRange = null,
                            activeWordRange = null
                        )
                    }
                    notifyChapterCompletedAndSync()
                }
            } else {
                if (isEngineMarkedWithoutSynthToFile(_state.value.activeEnginePackage)) {
                    pauseChapterPrefetch()
                }
                stopNativeAudioTrackAndSession()
                speakAndroidLiveFallbackSegment(engine, segment, mapping, chapterId, segmentIndex, gen)
            }
        }
    }

    /**
     * Combines pronunciation rules (original -> spoken) with the engine's own
     * normalization (spoken -> expanded inference text, e.g. "21" -> "vinte e um")
     * so acoustic word timings map back onto the displayed words.
     */
    private fun neuralTimingMapping(
        pronunciationMapping: SpokenTextMapping,
        voiceId: String
    ): SpokenTextMapping {
        if (pronunciationMapping.spokenText.isEmpty()) return pronunciationMapping
        val inference = runCatching {
            neuralEngine.inferenceTextMapping(pronunciationMapping.spokenText, voiceId)
        }.getOrNull() ?: return pronunciationMapping
        return composeSpokenMappings(pronunciationMapping, inference)
    }

    /** Keeps generating upcoming neural segments in order while the current one plays. */
    private fun scheduleNeuralPrefetchWindow(
        chapterId: String,
        fromIndex: Int,
        segmentsOverride: List<SegmentRange>? = null,
        stopAtHorizon: Boolean = false,
        maxAheadOverride: Int? = null,
        protectedChapterId: String? = null,
        allowWhilePlayingChapterId: String? = null,
        chapterTitle: String = "",
        isNextChapter: Boolean = false
    ) {
        if (isBilingualActive || !useNeuralOffline) return
        val isPreloadCancelled = cancelledPreloadChapterId == chapterId
        if (stopAtHorizon && isPreloadCancelled) return
        val segments = segmentsOverride ?: currentSegments
        if (segments.isEmpty()) return

        val sessionTag = neuralPrefetchSessionTag()
        if (!stopAtHorizon && (fromIndex >= segments.size ||
                chapterPrefetchCoordinator.isRangeBufferedOrSkipped(chapterId, fromIndex, segments.size) {
                    "${sessionTag}_${chapterId}_$it"
                })
        ) {
            if (preloadChaptersEnabled && !isPreloadCancelled) maybeStartPendingNextChapterPrefetch(chapterId)
            return
        }
        if (fromIndex >= segments.size) return

        val hasDistinctDialogue = dialogueVoiceEnabled &&
            neuralEngine.hasDistinctSynthesisLock(neuralNarrationVoiceId, neuralDialogueVoiceId)
        val baseProfile = PrefetchEngineProfiles.forEngine(
            PrefetchEngineKind.NEURAL_OFFLINE,
            hasDistinctDialogueModel = hasDistinctDialogue,
            userThreadOverride = prefetchThreadsOverride
        )
        val rawProfile = applyLivePrefetchTuning(baseProfile, PrefetchEngineKind.NEURAL_OFFLINE, stopAtHorizon, maxAheadOverride)
        val profile = if (!stopAtHorizon && isPreloadCancelled) {
            rawProfile.copy(maxAheadSegments = 1)
        } else {
            rawProfile
        }
        val (onProgressCb, onStoppedCb) = buildPreloadProgressCallbacks(
            chapterId = chapterId,
            chapterTitle = chapterTitle,
            isNextChapter = isNextChapter,
            trackNotification = preloadChaptersEnabled && !isPreloadCancelled
        )
        val rate = _state.value.speechRate
        val pitch = _state.value.pitch
        val qualitySnapshot = voiceQuality
        val exprSnapshot = expressiveness
        val pauseSnapshot = sentencePauseMs
        val rulesSnapshot = pronunciationRules
        val epochSnapshot = voiceConfigEpoch.get()
        val narrationVoiceSnapshot = resolveEffectiveNeuralNarrationVoice(isTranslation = false)
        val dialogueEnabledSnapshot = dialogueVoiceEnabled
        val dialogueVoiceSnapshot = resolveEffectiveNeuralDialogueVoice(
            isTranslation = false,
            narrationVoice = narrationVoiceSnapshot
        )

        chapterPrefetchCoordinator.startOrAdvance(
            chapterId = chapterId,
            nextIndex = fromIndex,
            totalSegments = segments.size,
            profile = profile,
            sessionTag = sessionTag,
            stopAtHorizon = stopAtHorizon,
            protectedChapterId = protectedChapterId,
            onChapterBuffered = if (!stopAtHorizon && preloadChaptersEnabled && !isPreloadCancelled) {
                { maybeStartPendingNextChapterPrefetch(chapterId) }
            } else null,
            onProgress = onProgressCb,
            onStopped = onStoppedCb,
            keyForIndex = { idx -> "${sessionTag}_${chapterId}_$idx" },
            shouldContinue = {
                val st = _state.value
                val playbackAllowed = when {
                    allowWhilePlayingChapterId != null ->
                        preloadChaptersEnabled && cancelledPreloadChapterId != chapterId && !st.isDownloadingAudio &&
                            (!st.isPlaying || st.activeChapterId == chapterId || st.activeChapterId == allowWhilePlayingChapterId)
                    stopAtHorizon ->
                        preloadChaptersEnabled && cancelledPreloadChapterId != chapterId &&
                            (!st.isPlaying || st.activeChapterId == chapterId)
                    else ->
                        st.isPlaying && st.activeChapterId == chapterId
                }
                playbackAllowed &&
                    voiceConfigEpoch.get() == epochSnapshot &&
                    neuralPrefetchSessionTag() == sessionTag &&
                    useNeuralOffline &&
                    !isBilingualActive
            },
            synthesize = { idx ->
                if (voiceConfigEpoch.get() != epochSnapshot || neuralPrefetchSessionTag() != sessionTag) {
                    return@startOrAdvance null
                }
                val segment = segments.getOrNull(idx) ?: return@startOrAdvance null
                val voiceId = resolveNeuralVoiceForSegment(segment, dialogueEnabledSnapshot, narrationVoiceSnapshot, dialogueVoiceSnapshot)
                if (!neuralEngine.isVoiceReadyForSynthesis(voiceId)) return@startOrAdvance null
                val mapping = applyPronunciationRules(segment.text, rulesSnapshot)
                if (!hasSpeakableContent(mapping.spokenText)) return@startOrAdvance null
                val recentKey = recentSegmentCacheKey(sessionTag, chapterId, segment, mapping.spokenText)
                recentAudioCache.get(recentKey)?.let { cached ->
                    return@startOrAdvance SynthesizedSegment(cached.pcmBytes, PrefetchSegmentMeta.PcmOnly(cached.leadingTrimmedMs))
                }
                val res = neuralEngine.synthesizeToMono48kPcm(
                    text = mapping.spokenText,
                    voiceOrCloneId = voiceId,
                    speechRate = rate,
                    pitch = pitch,
                    voiceQuality = qualitySnapshot,
                    expressiveness = exprSnapshot,
                    sentencePauseMs = pauseSnapshot,
                    isBackgroundDownload = false,
                    isPrefetch = true
                ).getOrNull() ?: return@startOrAdvance null
                if (voiceConfigEpoch.get() != epochSnapshot || neuralPrefetchSessionTag() != sessionTag) {
                    return@startOrAdvance null
                }
                saveRecentAudioAsync(recentKey, res.first, res.second)
                SynthesizedSegment(res.first, PrefetchSegmentMeta.PcmOnly(res.second))
            }
        )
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
                val (_, finTot, _) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        currentProgressFraction = 1f,
                        elapsedDurationSec = finTot,
                        totalDurationSec = finTot,
                        remainingDurationSec = 0,
                        activeSegmentRange = null,
                        activeWordRange = null
                    )
                }
                notifyChapterCompletedAndSync()
            }
            return
        }

        if (reuseTrack == null) {
            val (elSec, totSec, calcRemSec) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
            _state.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = true,
                    isOfflineAudioMode = false,
                    activeBilingualPhase = null,
                    activeTranslatedSnippet = null,
                    activeTranslatedWordRange = null,
                    activeChapterId = chapterId,
                    currentSegmentIndex = segmentIndex,
                    totalSegments = currentSegments.size,
                    currentProgressFraction = progress.coerceIn(0f, 1f),
                    elapsedDurationSec = elSec,
                    totalDurationSec = totSec,
                    remainingDurationSec = calcRemSec,
                    activeSegmentRange = segment.startChar until segment.endChar,
                    activeWordRange = null,
                    activeSegmentIsDialogue = segment.isDialogue,
                    statusMessage = null
                )
            }
            syncNotificationState(forceNotify = true)
        }

        val speechRate = _state.value.speechRate
        val pitch = _state.value.pitch

        msPlaybackJob = scope.launch {
            val prefKey = neuralPrefetchKey(chapterId, segmentIndex)
            val recentKey = recentSegmentCacheKey(neuralPrefetchSessionTag(), chapterId, segment, mapping.spokenText)
            val resolvedVoicePreset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(targetVoiceId)
            val isStreamingNeuralVoice = resolvedVoicePreset?.isParadeeBacked == true
            // For streaming neural engines (Paradee-8M), wait briefly when a
            // prefetch is already in flight so nearly-finished work is reused instead of discarded.
            val prefEntry = withContext(Dispatchers.IO) {
                runCatching {
                    chapterPrefetchCoordinator.takeOrAwait(
                        key = prefKey,
                        cancelIfInFlight = isStreamingNeuralVoice,
                        maxAwaitIfInFlightMs = if (isStreamingNeuralVoice && preloadChaptersEnabled) 1500L else 0L
                    )
                }.getOrNull()
            }
            val recentHit = if (prefEntry == null) {
                withContext(Dispatchers.IO) { recentAudioCache.get(recentKey) }
            } else null
            val prefetchedPcm = prefEntry?.let { entry ->
                val lead = (entry.metadata as? PrefetchSegmentMeta.PcmOnly)?.leadingTrimmedMs ?: 0L
                entry.pcmBytes to lead
            } ?: recentHit?.let { it.pcmBytes to it.leadingTrimmedMs }
            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
            if (prefetchedPcm != null) {
                if (recentHit == null) saveRecentAudioAsync(recentKey, prefetchedPcm.first, prefetchedPcm.second)
                // Keep the continuous look-ahead workers advancing right away on a buffer hit.
                scheduleNeuralPrefetchWindow(chapterId, segmentIndex + 1)
            } else if (!isStreamingNeuralVoice && preloadChaptersEnabled && dialogueVoiceEnabled &&
                neuralEngine.hasDistinctSynthesisLock(neuralNarrationVoiceId, neuralDialogueVoiceId)
            ) {
                scheduleNeuralPrefetchWindow(chapterId, segmentIndex + 1)
            }

            val isKokoroLiveStream = prefetchedPcm == null && isStreamingNeuralVoice
            val timingMapping = neuralTimingMapping(mapping, targetVoiceId)

            if (isKokoroLiveStream) {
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
                val streamLeadTrimRef = AtomicLong(0L)
                val estSegDurMs = estimateSegmentDurationMsFromWeight(segment.text, speechRate, 5.2f)
                    .toLong()
                    .coerceAtLeast(240L)
                val actualDurationMsRef = AtomicLong(estSegDurMs)
                val fullStreamedPcm = ByteArrayOutputStream()
                val fullStreamedRef = AtomicReference<ByteArray?>(null)
                val hasNextSegment = segmentIndex + 1 < currentSegments.size
                val progressiveTimingsRef = AtomicReference<List<WordTiming>?>(null)
                val accumulatedTimings = ArrayList<WordTiming>()
                var streamedAudioMs = 0L

                startNativePcmWordTicker(
                    segment = segment,
                    initialTimings = buildSegmentWordTimings(segment, 0L, estSegDurMs),
                    leadingTrimmedMsRef = streamLeadTrimRef,
                    fullPcmBytes = null,
                    fullPcmRef = fullStreamedRef,
                    boundariesDeferred = null,
                    spokenMapping = mapping,
                    actualDurationMsRef = actualDurationMsRef,
                    writtenPcmBytes = writtenPcmBytes,
                    track = track,
                    trackBaseFrames = effectiveBaseFrames,
                    gen = gen,
                    progressiveTimingsRef = progressiveTimingsRef,
                    acousticMapping = timingMapping
                )
                val spokenLen = mapping.spokenText.length

                var firstChunk = true
                val streamResult = neuralEngine.synthesizeStreamingToMono48kPcm(
                    text = mapping.spokenText,
                    voiceOrCloneId = targetVoiceId,
                    speechRate = speechRate,
                    pitch = pitch,
                    voiceQuality = voiceQuality,
                    expressiveness = expressiveness,
                    sentencePauseMs = sentencePauseMs,
                    onClauseTiming = { inStart, inEnd, _, totalChunkMs, clausePcm48k ->
                        if (spokenLen > 0 && inStart >= 0 && inEnd > inStart) {
                            val safeStart = inStart.coerceIn(0, spokenLen - 1)
                            val safeEnd = inEnd.coerceIn(safeStart + 1, spokenLen)
                            // mapping.mapToOriginalStart/End are already 0-based relative to segment.text.
                            val relStart = mapping.mapToOriginalStart[safeStart].coerceIn(0, segment.text.length)
                            val relEnd = mapping.mapToOriginalEnd[safeEnd - 1]
                                .coerceAtLeast(relStart + 1)
                                .coerceIn(relStart, segment.text.length)
                            if (relEnd > relStart) {
                                val clauseOrigText = segment.text.substring(relStart, relEnd)
                                val clauseSeg = SegmentRange(
                                    index = segment.index,
                                    startChar = segment.startChar + relStart,
                                    endChar = segment.startChar + relEnd,
                                    text = clauseOrigText,
                                    isDialogue = segment.isDialogue
                                )
                                // Slice timingMapping for this clause when available so expanded numbers/abbreviations map accurately.
                                val clauseMapping = if (
                                    timingMapping.spokenText.isNotEmpty() &&
                                    timingMapping.mapToOriginalStart.size >= timingMapping.spokenText.length &&
                                    timingMapping.mapToOriginalEnd.size >= timingMapping.spokenText.length
                                ) {
                                    val tLen = timingMapping.spokenText.length
                                    val tFirst = (0 until tLen).firstOrNull { timingMapping.mapToOriginalEnd[it] > relStart }
                                    val tLast = (tLen - 1 downTo 0).firstOrNull { timingMapping.mapToOriginalStart[it] < relEnd }
                                    if (tFirst != null && tLast != null && tLast >= tFirst) {
                                        val subText = timingMapping.spokenText.substring(tFirst, tLast + 1)
                                        val subStart = IntArray(subText.length) { k ->
                                            (timingMapping.mapToOriginalStart[tFirst + k] - relStart).coerceIn(0, clauseOrigText.length)
                                        }
                                        val subEnd = IntArray(subText.length) { k ->
                                            (timingMapping.mapToOriginalEnd[tFirst + k] - relStart)
                                                .coerceAtLeast(subStart[k] + 1)
                                                .coerceIn(subStart[k], clauseOrigText.length)
                                        }
                                        SpokenTextMapping(subText, subStart, subEnd)
                                    } else null
                                } else null

                                val clauseTimings = buildAcousticPcmWordTimings(
                                    segment = clauseSeg,
                                    pcmBytes = clausePcm48k,
                                    sampleRate = NATIVE_PCM_SAMPLE_RATE,
                                    spokenMapping = clauseMapping
                                )
                                if (clauseTimings.isNotEmpty()) {
                                    val shifted = clauseTimings.map { wt ->
                                        wt.copy(
                                            segmentStartChar = segment.startChar,
                                            segmentEndChar = segment.endChar,
                                            startMs = streamedAudioMs + wt.startMs,
                                            endMs = streamedAudioMs + wt.endMs
                                        )
                                    }
                                    accumulatedTimings.addAll(shifted)
                                    progressiveTimingsRef.set(ArrayList(accumulatedTimings))
                                }
                            }
                        }
                        streamedAudioMs += totalChunkMs
                    }
                ) { chunkBytes, leadTrimMs ->
                    if (!isActive || gen != playbackGeneration || !_state.value.isPlaying) {
                        throw CancellationException("Playback cancelled")
                    }
                    if (firstChunk) {
                        firstChunk = false
                        streamLeadTrimRef.set(leadTrimMs)
                        // Start decoding upcoming segments as soon as audio begins, so they
                        // are ready before this segment ends.
                        scheduleNeuralPrefetchWindow(chapterId, segmentIndex + 1)
                    }
                    fullStreamedPcm.write(chunkBytes)
                    var offset = 0
                    while (offset < chunkBytes.size && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, chunkBytes.size - offset)
                        val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            track.write(chunkBytes, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                        } else {
                            @Suppress("DEPRECATION")
                            track.write(chunkBytes, offset, sliceLen)
                        }
                        if (written <= 0) break
                        writtenPcmBytes.addAndGet(written.toLong())
                        offset += written
                    }
                }

                if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
                if (streamResult.isFailure) {
                    val msg = streamResult.exceptionOrNull()?.localizedMessage ?: "Falha na síntese neural offline."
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
                    return@launch
                }

                val streamedBytes = fullStreamedPcm.toByteArray()
                if (streamedBytes.size < 64) {
                    val nextIdx = segmentIndex + 1
                    if (nextIdx < currentSegments.size) {
                        playNeuralOfflineSegment(chapterId, nextIdx, reuseTrack = track, trackBaseFrames = effectiveBaseFrames)
                    } else {
                        stopNativeAudioTrackAndSession()
                        val (_, finTot, _) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                currentProgressFraction = 1f,
                                elapsedDurationSec = finTot,
                                totalDurationSec = finTot,
                                remainingDurationSec = 0,
                                activeSegmentRange = null,
                                activeWordRange = null
                            )
                        }
                        notifyChapterCompletedAndSync()
                    }
                    return@launch
                }

                saveRecentAudioAsync(recentKey, streamedBytes, streamLeadTrimRef.get())
                // Synthesis mutex is now free while AudioTrack finishes draining this segment: keep workers running!
                scheduleNeuralPrefetchWindow(chapterId, segmentIndex + 1)

                val totalMs = ((streamedBytes.size / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                actualDurationMsRef.set(totalMs)
                fullStreamedRef.set(streamedBytes)

                val completedOk = withContext(Dispatchers.IO) {
                    val segEndFrames = effectiveBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                    val earlyLeadFrames = if (hasNextSegment) 480L else 160L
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
                segmentMeasuredDurationsMs[segmentIndex] = totalMs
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
                    pausePrefetchPreservingNextChapter(chapterId)
                    val (_, finTot, _) = computePlaybackClockSec(segmentIndex, totalMs, totalMs, _state.value.speechRate)
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            currentProgressFraction = 1f,
                            elapsedDurationSec = finTot,
                            totalDurationSec = finTot,
                            remainingDurationSec = 0,
                            activeSegmentRange = null,
                            activeWordRange = null
                        )
                    }
                    notifyChapterCompletedAndSync()
                }
                return@launch
            }

            val pcmResult = prefetchedPcm ?: neuralEngine.synthesizeToMono48kPcm(
                text = mapping.spokenText,
                voiceOrCloneId = targetVoiceId,
                speechRate = speechRate,
                pitch = pitch,
                voiceQuality = voiceQuality,
                expressiveness = expressiveness,
                sentencePauseMs = sentencePauseMs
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
                    val (_, finTot, _) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            currentProgressFraction = 1f,
                            elapsedDurationSec = finTot,
                            totalDurationSec = finTot,
                            remainingDurationSec = 0,
                            activeSegmentRange = null,
                            activeWordRange = null
                        )
                    }
                    notifyChapterCompletedAndSync()
                }
                return@launch
            }

            if (prefetchedPcm == null) saveRecentAudioAsync(recentKey, pcmBytes, leadTrimMs)
            scheduleNeuralPrefetchWindow(chapterId, segmentIndex + 1)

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
            val kittenWordTimings = if (resolvedVoicePreset?.isKittenBacked == true) {
                neuralEngine.takeKittenWordTimings(timingMapping.spokenText, targetVoiceId, speechRate, pitch)
            } else emptyList()
            val timings = if (kittenWordTimings.isNotEmpty()) {
                val mapLen = timingMapping.spokenText.length
                kittenWordTimings.mapNotNull { t ->
                    if (mapLen <= 0) return@mapNotNull null
                    val s = t.startChar.coerceIn(0, mapLen - 1)
                    val e = (t.endChar - 1).coerceIn(s, mapLen - 1)
                    val origStart = timingMapping.mapToOriginalStart.getOrElse(s) { 0 }
                    val origEnd = timingMapping.mapToOriginalEnd.getOrElse(e) { origStart + 1 }
                        .coerceAtLeast(origStart + 1)
                    WordTiming(
                        startChar = (segment.startChar + origStart).coerceAtMost(segment.endChar),
                        endChar = (segment.startChar + origEnd).coerceIn(segment.startChar + origStart + 1, segment.endChar),
                        segmentStartChar = segment.startChar,
                        segmentEndChar = segment.endChar,
                        startMs = t.startMs,
                        endMs = maxOf(t.endMs, t.startMs + 15L)
                    )
                }
            } else {
                buildAcousticPcmWordTimings(segment, pcmBytes, NATIVE_PCM_SAMPLE_RATE, timingMapping)
            }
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
                gen = gen,
                acousticMapping = timingMapping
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
                val earlyLeadFrames = if (hasNextSegment) 480L else 160L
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
            segmentMeasuredDurationsMs[segmentIndex] = totalMs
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
                pausePrefetchPreservingNextChapter(chapterId)
                val (_, finTot, _) = computePlaybackClockSec(segmentIndex, totalMs, totalMs, _state.value.speechRate)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        currentProgressFraction = 1f,
                        elapsedDurationSec = finTot,
                        totalDurationSec = finTot,
                        remainingDurationSec = 0,
                        activeSegmentRange = null,
                        activeWordRange = null
                    )
                }
                notifyChapterCompletedAndSync()
            }
        }
    }

    private fun scheduleLiveStallWatchdog(
        engine: TextToSpeech,
        segment: SegmentRange,
        chapterId: String,
        segmentIndex: Int,
        gen: Long,
        utteranceId: String,
        fromOnStart: Boolean = false
    ) {
        cancelLiveStallWatchdog()
        val expectedMs = (estimateSecondsForChars(segment.text.length, _state.value.speechRate) * 1000L)
            .coerceAtLeast(3_500L)
        val initialDelayMs = if (fromOnStart) {
            maxOf((expectedMs * 1.65f).toLong() + 10_000L, 16_000L)
        } else {
            maxOf((expectedMs * 1.65f).toLong() + 12_000L, 18_000L)
        }
        liveStallWatchdogJob = scope.launch {
            delay(initialDelayMs)
            while (isActive && gen == playbackGeneration && _state.value.isPlaying && !isBilingualActive) {
                if (activeLiveUtteranceId != utteranceId) return@launch
                val lastRange = lastLiveRangeAtMs
                val now = SystemClock.elapsedRealtime()
                if (utteranceRangeReceived[utteranceId] == true && lastRange > 0L && (now - lastRange) < 12_000L) {
                    delay(8_000L)
                    continue
                }
                val nextIdx = segmentIndex + 1
                attachUtteranceListener(engine)
                if (nextIdx < currentSegments.size) {
                    playLiveTtsFromSegment(chapterId, nextIdx)
                } else {
                    cancelRangeSyncJobs()
                    val (_, finTot, _) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            currentProgressFraction = 1f,
                            elapsedDurationSec = finTot,
                            totalDurationSec = finTot,
                            remainingDurationSec = 0,
                            activeSegmentRange = null,
                            activeWordRange = null
                        )
                    }
                    notifyChapterCompletedAndSync()
                }
                return@launch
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
        activeLiveUtteranceId = utteranceId
        lastLiveRangeAtMs = 0L
        utteranceSegments[utteranceId] = segment
        utteranceMappings[utteranceId] = mapping
        queuedLiveUtterances.add(utteranceId)
        val spokeOk = safeTtsSpeak(engine, mapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)
        if (!spokeOk) {
            if (activeLiveUtteranceId == utteranceId) activeLiveUtteranceId = null
            queuedLiveUtterances.remove(utteranceId)
            utteranceSegments.remove(utteranceId)
            utteranceMappings.remove(utteranceId)
            cancelLiveStallWatchdog()
            if (recoverAndroidEngineAndRestart(chapterId, segmentIndex)) {
                syncNotificationState()
                return
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = "Falha ao iniciar leitura em voz alta."
                )
            }
        } else {
            scheduleLiveStallWatchdog(engine, segment, chapterId, segmentIndex, gen, utteranceId, fromOnStart = false)
            preQueueLiveFallbackWindow(gen, chapterId, segmentIndex + 1)
        }
        syncNotificationState()
    }

    private fun preQueueLiveFallbackWindow(gen: Long, chapterId: String, fromSegIdx: Int) {
        val baseAhead = PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_LIVE_FALLBACK).maxAheadSegments
        val maxAhead = if (preloadChaptersEnabled) maxOf(baseAhead, 14) else baseAhead
        for (offset in 0 until maxAhead) {
            if (!preQueueNextLiveSegment(gen, chapterId, fromSegIdx + offset)) break
        }
    }

    private fun preQueueNextLiveSegment(gen: Long, chapterId: String, nextSegIdx: Int): Boolean {
        if (gen != playbackGeneration || isBilingualActive || !_state.value.isPlaying || useMicrosoftOnline) return false
        val engine = tts ?: return false
        val currentSeg = currentSegments.getOrNull(nextSegIdx - 1)
        val nextSeg = currentSegments.getOrNull(nextSegIdx) ?: return false
        val effDialogueEnabled = dialogueVoiceEnabled
        val hasEffDiaVoice = effDialogueEnabled && !androidDialogueVoiceName.isNullOrBlank()
        if (hasEffDiaVoice && currentSeg != null && currentSeg.isDialogue != nextSeg.isDialogue) {
            return false
        }
        val nextId = "live_${gen}_${chapterId}_$nextSegIdx"
        if (!queuedLiveUtterances.add(nextId)) return true

        val nextMapping = applyPronunciationRules(nextSeg.text, pronunciationRules)
        utteranceSegments[nextId] = nextSeg
        utteranceMappings[nextId] = nextMapping
        if (!safeTtsSpeak(engine, nextMapping.spokenText, TextToSpeech.QUEUE_ADD, createTtsBundle(), nextId)) {
            queuedLiveUtterances.remove(nextId)
            utteranceSegments.remove(nextId)
            utteranceMappings.remove(nextId)
            return false
        }
        return true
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
        val mapping = sanitizeOnlineTextWithMapping(applyPronunciationRules(segment.text, pronunciationRules))
        val sanitizedOnlineText = mapping.spokenText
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
                pausePrefetchPreservingNextChapter(chapterId)
                val (_, finTot, _) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        currentProgressFraction = 1f,
                        elapsedDurationSec = finTot,
                        totalDurationSec = finTot,
                        remainingDurationSec = 0,
                        activeSegmentRange = null,
                        activeWordRange = null
                    )
                }
                notifyChapterCompletedAndSync()
            }
            return
        }

        val initialWord = initialWordOverride

        if (reuseTrack == null) {
            val (elSec, totSec, calcRemSec) = computePlaybackClockSec(segmentIndex, 0L, 0L, _state.value.speechRate)
            _state.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = true,
                    isOfflineAudioMode = false,
                    activeBilingualPhase = null,
                    activeTranslatedSnippet = null,
                    activeTranslatedWordRange = null,
                    activeChapterId = chapterId,
                    currentSegmentIndex = segmentIndex,
                    totalSegments = currentSegments.size,
                    currentProgressFraction = progress.coerceIn(0f, 1f),
                    elapsedDurationSec = elSec,
                    totalDurationSec = totSec,
                    remainingDurationSec = calcRemSec,
                    activeSegmentRange = segment.startChar until segment.endChar,
                    activeWordRange = null,
                    activeSegmentIsDialogue = segment.isDialogue,
                    statusMessage = null
                )
            }
            syncNotificationState(forceNotify = true)
        }

        val useDirectMs = true
        val requestId = "glowtts_${gen}_${segmentIndex}_${UUID.randomUUID()}"
        activeNativeRequestId = requestId
        val voice = resolveMsVoiceForSegment(segment)
        val speechRate = _state.value.speechRate
        val pitch = _state.value.pitch
        val rateStr = formatRateOffset(speechRate)
        val pitchStr = formatPitchOffset(pitch)
        val volumeStr = "+0%"

        msPlaybackJob = scope.launch {
            val prefKey = nativePrefetchKey(chapterId, segmentIndex)
            val recentKey = recentSegmentCacheKey(nativePrefetchSessionTag(), chapterId, segment, sanitizedOnlineText)
            val prefEntry = withContext(Dispatchers.IO) {
                runCatching { chapterPrefetchCoordinator.takeOrAwait(prefKey) }.getOrNull()
            }
            var fromRecentCache = false
            var preparedSeg: PreparedOnlineSegment? = prefEntry?.let { entry ->
                val meta = entry.metadata as? PrefetchSegmentMeta.Online
                PreparedOnlineSegment(
                    pcmBytes = entry.pcmBytes,
                    leadingTrimmedMs = meta?.leadingTrimmedMs ?: 0L,
                    wordBoundaries = meta?.wordBoundaries,
                    boundariesDeferred = meta?.boundariesDeferred,
                    spokenMapping = meta?.spokenMapping
                )
            }
            if (preparedSeg == null) {
                val recentHit = withContext(Dispatchers.IO) { recentAudioCache.get(recentKey) }
                if (recentHit != null) {
                    fromRecentCache = true
                    val cachedBounds = msClient.lookupCachedWordBoundaries(sanitizedOnlineText, voice, speechRate, pitch)
                    val boundsDeferred = if (cachedBounds == null) {
                        launchParallelMsBoundariesDeferred(sanitizedOnlineText, voice, speechRate, pitch)
                    } else null
                    preparedSeg = PreparedOnlineSegment(
                        pcmBytes = recentHit.pcmBytes,
                        leadingTrimmedMs = recentHit.leadingTrimmedMs,
                        wordBoundaries = cachedBounds,
                        boundariesDeferred = boundsDeferred,
                        spokenMapping = mapping
                    )
                }
            }
            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch
            // Keep online workers generating upcoming segments right away, even during a cold-start miss.
            scheduleOnlinePrefetchWindow(chapterId, segmentIndex + 1)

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
                if (preparedSeg != null && !fromRecentCache) {
                    saveRecentAudioAsync(recentKey, preparedSeg.pcmBytes, preparedSeg.leadingTrimmedMs)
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
                } else {
                    saveRecentAudioAsync(recentKey, preparedSeg.pcmBytes, preparedSeg.leadingTrimmedMs)
                }
            }

            var streamingFallbackActive = false
            var streamingBoundsDeferred: Deferred<List<MsWordBoundary>?>? = null
            val streamingLeadTrimMsRef = AtomicLong(0L)
            val initialStreamBytes = ByteArrayOutputStream()

            if (preparedSeg == null) {
                val cachedBounds = msClient.lookupCachedWordBoundaries(sanitizedOnlineText, voice, speechRate, pitch)
                // Launch word boundary fetch immediately in parallel with Rust synthesis so sync arrives right as audio starts.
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
                    buildAcousticPcmWordTimings(segment, ready.pcmBytes, NATIVE_PCM_SAMPLE_RATE, effectiveMapping)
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
                    val earlyLeadFrames = if (hasNextSegment) 480L else 160L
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
                    gen = gen,
                    acousticMapping = mapping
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
                            saveRecentAudioAsync(recentKey, completedBytes, streamingLeadTrimMsRef.get())
                        }

                        val segEndFrames = effectiveTrackBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                        val earlyLeadFrames = if (hasNextSegment) 480L else 160L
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
            val finalSegDurMs = maxOf(actualDurationMsRef.get(), ((writtenPcmBytes.get() / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE)).coerceAtLeast(180L)
            segmentMeasuredDurationsMs[segmentIndex] = finalSegDurMs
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
                pausePrefetchPreservingNextChapter(chapterId)
                val (_, finTot, _) = computePlaybackClockSec(segmentIndex, finalSegDurMs, finalSegDurMs, _state.value.speechRate)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        currentProgressFraction = 1f,
                        elapsedDurationSec = finTot,
                        totalDurationSec = finTot,
                        remainingDurationSec = 0,
                        activeSegmentRange = null,
                        activeWordRange = null
                    )
                }
                notifyChapterCompletedAndSync()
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
        gen: Long,
        progressiveTimingsRef: AtomicReference<List<WordTiming>?>? = null,
        acousticMapping: SpokenTextMapping? = null
    ) {
        tickerJob?.cancel()
        val totalSegs = currentSegments.size.coerceAtLeast(1)
        val remainingCharsAfter = currentSegments.drop(segment.index + 1).sumOf { it.text.length }
        val bytesPerSec = (NATIVE_PCM_SAMPLE_RATE * 2).toFloat().coerceAtLeast(1f)
        val segRange = segment.startChar until segment.endChar
        val fallbackFirstWord = findFirstWordInSegment(segment)

        tickerJob = scope.launch {
            var timings = initialTimings
            var hasExactMsBounds = initialTimings.isNotEmpty() && boundariesDeferred == null && fullPcmRef == null && fullPcmBytes != null
            var appliedAcousticRef = fullPcmBytes != null
            var appliedProgressiveRef = false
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
                                // Replace uncalibrated linear guess cleanly so highlights align immediately with real audio.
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
                                isBuffering = false,
                                currentSegmentIndex = segment.index,
                                totalSegments = totalSegs,
                                activeSegmentRange = segRange,
                                activeSegmentIsDialogue = segment.isDialogue
                            )
                        }
                        syncNotificationState(forceNotify = true)
                    }

                    val progressiveTimings = progressiveTimingsRef?.get()
                    if (!progressiveTimings.isNullOrEmpty()) {
                        if (!appliedProgressiveRef) {
                            appliedProgressiveRef = true
                            lastEmittedWordRange = null
                        }
                        timings = progressiveTimings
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
                        } else if (!hasExactMsBounds && !appliedAcousticRef && !appliedProgressiveRef) {
                            appliedAcousticRef = true
                            val acoustic = buildAcousticPcmWordTimings(segment, completedPcm, NATIVE_PCM_SAMPLE_RATE, acousticMapping)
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
                    segmentMeasuredDurationsMs[segment.index] = estTotalSegMs
                    val (elapsedClockSec, totalClockSec, totalRem) = computePlaybackClockSec(
                        segmentIndex = segment.index,
                        segPlayedMs = playedMs,
                        segTotalMs = estTotalSegMs,
                        rate = _state.value.speechRate
                    )

                    _state.update { current ->
                        current.copy(
                            currentSegmentIndex = segment.index,
                            activeSegmentRange = segRange,
                            activeWordRange = monotonicWord,
                            currentProgressFraction = overallFrac,
                            elapsedDurationSec = elapsedClockSec,
                            totalDurationSec = totalClockSec,
                            remainingDurationSec = totalRem
                        )
                    }
                    syncNotificationState()
                    delay(18L)
                }
            } finally {
                boundaryUpgradeJob?.cancel()
            }
        }
    }

    private fun fallbackFromNativeRust(chapterId: String, segmentIndex: Int, reason: String) {
        consecutiveOnlineFailures++
        val networkAvailable = isNetworkAvailable()
        val engineRef = tts
        if (!networkAvailable) {
            onlineCooldownUntilMs = SystemClock.elapsedRealtime() + 45_000L
        }
        if (engineRef != null && (networkAvailable || hasUsableOfflineAndroidVoice(engineRef))) {
            if (!networkAvailable) {
                val msg = "Sem internet: reproduzindo o próximo trecho com voz offline do aparelho."
                _state.update { it.copy(statusMessage = msg) }
                onStatusError?.invoke(msg)
            } else if (consecutiveOnlineFailures >= 3) {
                onlineCooldownUntilMs = SystemClock.elapsedRealtime() + 45_000L
                val msg = "Sem resposta das vozes online ($reason). Usando voz do aparelho temporariamente."
                _state.update { it.copy(statusMessage = msg) }
                onStatusError?.invoke(msg)
            } else {
                Log.w(TAG, "Online TTS hiccup on seg $segmentIndex ($consecutiveOnlineFailures/3): $reason")
            }
            playLiveTtsFromSegment(chapterId, segmentIndex, bypassMicrosoft = true)
        } else {
            val finalMsg = if (!networkAvailable) {
                "Sem internet e este capítulo não foi baixado offline."
            } else {
                reason
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    activeSegmentRange = null,
                    activeWordRange = null,
                    statusMessage = finalMsg
                )
            }
            onStatusError?.invoke(finalMsg)
            syncNotificationState()
            if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
        }
    }

    private fun playBilingualSegment(
        chapterId: String,
        segmentIndex: Int,
        phase: String,
        bypassPcmEngines: Boolean = false,
        cycleStepIndex: Int = if (phase == "TRANSLATION") 1 else 0
    ) {
        val origSeg = currentSegments.getOrNull(segmentIndex) ?: return
        val transSeg = currentTranslatedSegments.getOrNull(segmentIndex)
        val hasTranslation = transSeg != null
        val cycleSteps = resolveBilingualSteps(hasTranslation)
        val safeStepIndex = cycleStepIndex.coerceIn(0, cycleSteps.lastIndex)
        bilingualCycleStepIndex = safeStepIndex
        val activeStep = cycleSteps[safeStepIndex]

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopPreviewAudio()
        stopNativeAudioTrackAndSession()
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        cancelRangeSyncJobs()
        runCatching { tts?.stop() }
        playbackGeneration++
        val gen = playbackGeneration

        val effectivePhase = if (activeStep.phase == BilingualPhaseKind.TRANSLATION && transSeg != null) {
            "TRANSLATION"
        } else {
            "ORIGINAL"
        }
        val effectiveSpeechRate = resolveEffectiveBilingualSpeechRate(activeStep)
        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val (elSec, totSec, calcRemSec) = computePlaybackClockSec(
            segmentIndex = segmentIndex,
            segPlayedMs = 0L,
            segTotalMs = 0L,
            rate = _state.value.speechRate,
            multiplier = 2
        )

        val spokenMapping = if (effectivePhase == "ORIGINAL") {
            applyPronunciationRules(origSeg.text, pronunciationRules)
        } else {
            applyPronunciationRules(transSeg!!.text, pronunciationRules)
        }
        if (effectivePhase == "ORIGINAL") {
            activeSpokenSegmentIndex = segmentIndex
            activeSpokenMapping = spokenMapping
        }

        val isTransDialogue = (transSeg?.isDialogue == true) || origSeg.isDialogue
        val localTransSeg = transSeg?.let {
            SegmentRange(
                index = segmentIndex,
                startChar = 0,
                endChar = it.text.length,
                text = it.text,
                isDialogue = isTransDialogue
            )
        }
        val activeLocalTargetSeg = if (effectivePhase == "TRANSLATION" && localTransSeg != null) localTransSeg else origSeg
        val activeSourceText = if (effectivePhase == "TRANSLATION" && transSeg != null) transSeg.text else currentText
        val initialOrigWord = if (effectivePhase == "ORIGINAL") findFirstWordInSegment(origSeg) else null
        val initialTransWord = if (effectivePhase == "TRANSLATION" && localTransSeg != null) {
            findSpeakableWordSlices(localTransSeg.text).firstOrNull()?.range
        } else {
            null
        }
        _state.update {
            it.copy(
                isPlaying = true,
                isOfflineAudioMode = false,
                activeBilingualPhase = effectivePhase,
                activeTranslatedSnippet = transSeg?.text,
                activeChapterId = chapterId,
                currentSegmentIndex = segmentIndex,
                totalSegments = currentSegments.size,
                currentProgressFraction = progress.coerceIn(0f, 1f),
                elapsedDurationSec = elSec,
                totalDurationSec = totSec,
                remainingDurationSec = calcRemSec,
                activeSegmentRange = origSeg.startChar until origSeg.endChar,
                activeWordRange = initialOrigWord,
                activeTranslatedWordRange = initialTransWord,
                activeSegmentIsDialogue = if (effectivePhase == "TRANSLATION") isTransDialogue else origSeg.isDialogue,
                statusMessage = null
            )
        }
        syncNotificationState()

        val networkAvailable = isNetworkAvailable()
        val inOnlineCooldown = bypassOnlineForSession || (onlineCooldownUntilMs > SystemClock.elapsedRealtime())
        val canUseOnlinePcm = !bypassPcmEngines && useMicrosoftOnline && !useNeuralOffline && networkAvailable && !inOnlineCooldown
        val canUseNeuralPcm = !bypassPcmEngines && useNeuralOffline

        if (canUseNeuralPcm || canUseOnlinePcm) {
            val speechRate = effectiveSpeechRate
            val pitch = _state.value.pitch
            val spokenText = if (canUseOnlinePcm) {
                sanitizeOnlineTextWithMapping(spokenMapping).spokenText
            } else {
                spokenMapping.spokenText
            }
            if (!hasSpeakableContent(spokenText)) {
                scope.launch {
                    advanceBilingualCycle(chapterId, segmentIndex, gen, activeStep, hasTranslation)
                }
                return
            }

            msPlaybackJob = scope.launch {
                var preparedOnline: PreparedOnlineSegment? = null
                var neuralLeadTrimMs = 0L
                val pcmBytes: ByteArray? = if (canUseNeuralPcm) {
                    val targetNeuralId = if (effectivePhase == "TRANSLATION") {
                        val narId = resolveEffectiveNeuralNarrationVoice(isTranslation = true, textHint = transSeg?.text)
                        if (translatedDialogueVoiceEnabled && isTransDialogue) {
                            resolveEffectiveNeuralDialogueVoice(
                                isTranslation = true,
                                narrationVoice = narId,
                                textHint = transSeg?.text
                            ) ?: narId
                        } else {
                            narId
                        }
                    } else {
                        resolveNeuralVoiceForSegment(origSeg)
                    }
                    if (!neuralEngine.isVoiceReadyForSynthesis(targetNeuralId)) {
                        val msg = "Baixe a voz neural selecionada em Síntese de Voz para ouvir offline."
                        _state.update { it.copy(isPlaying = false, statusMessage = msg) }
                        onStatusError?.invoke(msg)
                        syncNotificationState()
                        if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
                        return@launch
                    }
                    val neuralRes = neuralEngine.synthesizeToMono48kPcm(
                        text = spokenText,
                        voiceOrCloneId = targetNeuralId,
                        speechRate = speechRate,
                        pitch = pitch,
                        voiceQuality = voiceQuality,
                        expressiveness = expressiveness,
                        sentencePauseMs = sentencePauseMs
                    ).getOrNull()
                    neuralLeadTrimMs = neuralRes?.second ?: 0L
                    neuralRes?.first
                } else {
                    val targetMsVoice = if (effectivePhase == "TRANSLATION") {
                        val narVoice = resolveEffectiveMsNarrationVoice(isTranslation = true, textHint = transSeg?.text)
                        if (translatedDialogueVoiceEnabled && isTransDialogue) {
                            resolveEffectiveMsDialogueVoice(
                                isTranslation = true,
                                narrationVoice = narVoice,
                                textHint = transSeg?.text
                            )
                        } else {
                            narVoice
                        }
                    } else {
                        resolveMsVoiceForSegment(origSeg)
                    }
                    preparedOnline = withContext(Dispatchers.IO) {
                        synthesizeSegmentViaMicrosoftDecodedPcm(
                            spokenText = spokenText,
                            voice = targetMsVoice,
                            rate = speechRate,
                            pitch = pitch,
                            isLive = true,
                            spokenMapping = spokenMapping
                        )
                    }
                    preparedOnline?.pcmBytes
                }

                if (!isActive || gen != playbackGeneration || !_state.value.isPlaying) return@launch
                if (pcmBytes == null || pcmBytes.size < 64) {
                    if (tts != null) {
                        playBilingualSegment(chapterId, segmentIndex, effectivePhase, bypassPcmEngines = true, cycleStepIndex = safeStepIndex)
                    } else {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                statusMessage = "Não foi possível sintetizar este trecho bilíngue."
                            )
                        }
                        syncNotificationState()
                    }
                    return@launch
                }

                val totalFrames = (pcmBytes.size / 2L).coerceAtLeast(1L)
                val durMs = (totalFrames * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                val exactBounds = preparedOnline?.wordBoundaries
                val leadTrimMs = preparedOnline?.leadingTrimmedMs ?: neuralLeadTrimMs
                val bilingualTimings: List<WordTiming> = withContext(Dispatchers.Default) {
                    val mappedExact = if (!exactBounds.isNullOrEmpty()) {
                        mapMsBoundariesToSegmentTimings(
                            segment = activeLocalTargetSeg,
                            boundaries = exactBounds,
                            leadingTrimmedMs = leadTrimMs,
                            fallbackTotalMs = durMs,
                            spokenMapping = spokenMapping,
                            pcmBytes = pcmBytes,
                            actualAudioDurationMs = durMs
                        )
                    } else {
                        emptyList()
                    }
                    val acoustic = if (mappedExact.isEmpty()) {
                        buildAcousticPcmWordTimings(
                            segment = activeLocalTargetSeg,
                            pcmBytes = pcmBytes,
                            sampleRate = NATIVE_PCM_SAMPLE_RATE,
                            spokenMapping = spokenMapping
                        )
                    } else {
                        emptyList()
                    }
                    val resolved = mappedExact.ifEmpty { acoustic }.ifEmpty {
                        buildSegmentWordTimings(activeLocalTargetSeg, 0L, durMs)
                    }
                    resolved.filter { t ->
                        val s = t.startChar.coerceIn(0, activeSourceText.length)
                        val e = t.endChar.coerceIn(s, activeSourceText.length)
                        s < e && activeSourceText.substring(s, e).any { ch -> ch.isLetterOrDigit() }
                    }.ifEmpty { resolved }
                }

                val track = withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
                if (track == null || !isActive || gen != playbackGeneration || !_state.value.isPlaying) {
                    runCatching { track?.release() }
                    if (tts != null && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        playBilingualSegment(chapterId, segmentIndex, effectivePhase, bypassPcmEngines = true, cycleStepIndex = safeStepIndex)
                    }
                    return@launch
                }
                audioTrack = track
                runCatching { track.play() }

                val totalSegs = currentSegments.size.coerceAtLeast(1)
                val wordSyncJob = launch(Dispatchers.Main) {
                    var lastEmitted: IntRange? = null
                    while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val playedFrames = runCatching {
                            track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                        }.getOrDefault(0L).coerceIn(0L, totalFrames)
                        val playedMs = (playedFrames * 1000L) / NATIVE_PCM_SAMPLE_RATE
                        val match = bilingualTimings.lastOrNull { playedMs >= it.startMs }
                            ?: bilingualTimings.firstOrNull()
                        val candidate = match?.let { it.startChar until it.endChar }
                        val monotonic = when {
                            candidate == null -> lastEmitted
                            lastEmitted != null && candidate.first < lastEmitted!!.first -> lastEmitted
                            else -> {
                                lastEmitted = candidate
                                candidate
                            }
                        }
                        val phaseFrac = (playedMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                        val overallFrac = if (effectivePhase == "ORIGINAL") {
                            ((segmentIndex + phaseFrac * 0.5f) / totalSegs).coerceIn(0f, 1f)
                        } else {
                            ((segmentIndex + 0.5f + phaseFrac * 0.5f) / totalSegs).coerceIn(0f, 1f)
                        }
                        _state.update { cur ->
                            if (effectivePhase == "ORIGINAL") {
                                cur.copy(
                                    activeWordRange = monotonic,
                                    activeTranslatedWordRange = null,
                                    currentProgressFraction = overallFrac
                                )
                            } else {
                                cur.copy(
                                    activeWordRange = null,
                                    activeTranslatedWordRange = monotonic,
                                    currentProgressFraction = overallFrac
                                )
                            }
                        }
                        if (playedFrames >= totalFrames) break
                        delay(20L)
                    }
                }

                try {
                    withContext(Dispatchers.IO) {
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
                            offset += written
                        }
                        val deadline = SystemClock.elapsedRealtime() + durMs + 600L
                        while (isActive && gen == playbackGeneration && _state.value.isPlaying && SystemClock.elapsedRealtime() < deadline) {
                            val played = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(totalFrames)
                            if (played >= totalFrames) break
                            delay(24L)
                        }
                    }
                } finally {
                    wordSyncJob.cancel()
                }
                if (!isActive || gen != playbackGeneration || !_state.value.isPlaying) return@launch
                advanceBilingualCycle(chapterId, segmentIndex, gen, activeStep, hasTranslation)
            }
            return
        }

        val engine = tts ?: run {
            _state.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = "Motor de voz TTS indisponível neste dispositivo."
                )
            }
            return
        }

        if (effectivePhase == "TRANSLATION" && transSeg != null) {
            val narVoiceName = resolveEffectiveAndroidNarrationVoice(
                engine = engine,
                isTranslation = true,
                textHint = transSeg.text
            )
            val resolvedVoiceName = if (translatedDialogueVoiceEnabled && isTransDialogue) {
                resolveEffectiveAndroidDialogueVoice(
                    engine = engine,
                    isTranslation = true,
                    narrationVoice = narVoiceName,
                    textHint = transSeg.text
                ) ?: narVoiceName
            } else {
                narVoiceName
            }
            val chosenVoice = resolvedVoiceName?.let { findMatchingAndroidVoice(engine, it) }
            if (chosenVoice != null) {
                runCatching { engine.voice = chosenVoice }
            } else {
                applyAndroidVoiceForRole(engine, isDialogue = isTransDialogue)
            }
        } else {
            applyAndroidVoiceForRole(engine, isDialogue = origSeg.isDialogue)
        }

        runCatching { engine.setSpeechRate(effectiveSpeechRate) }
        attachUtteranceListener(engine)
        if (effectivePhase == "ORIGINAL") {
            val utteranceId = "bil_orig_${gen}_${chapterId}_$segmentIndex"
            utteranceSegments[utteranceId] = origSeg
            utteranceMappings[utteranceId] = spokenMapping
            if (!safeTtsSpeak(engine, spokenMapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)) {
                _state.update { it.copy(isPlaying = false) }
            }
        } else {
            val utteranceId = "bil_trans_${gen}_${chapterId}_$segmentIndex"
            if (localTransSeg != null) {
                utteranceSegments[utteranceId] = localTransSeg
                utteranceMappings[utteranceId] = spokenMapping
            }
            if (!safeTtsSpeak(engine, spokenMapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)) {
                _state.update { it.copy(isPlaying = false) }
            }
        }
    }

    private fun playOfflineAudio(
        chapterId: String,
        wavPath: String,
        timings: List<WordTiming>,
        startCharOffset: Int
    ) {
        requestAudioFocus()
        runCatching { tts?.stop() }
        stopNativeAudioTrackAndSession()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        currentWordTimings = timings

        runCatching {
            mediaPlayer?.setOnCompletionListener(null)
            mediaPlayer?.release()
        }
        mediaPlayer = null
        val preparedMp = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(speechAudioAttributes)
                setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(wavPath)
                prepare()
            }
        }.getOrNull()

        if (preparedMp == null) {
            mediaPlayer = null
            val segIdx = currentSegments.indexOfFirst { startCharOffset in it.startChar..it.endChar }
                .takeIf { it >= 0 }
                ?: currentSegments.indexOfFirst { it.startChar >= startCharOffset }.takeIf { it >= 0 }
                ?: 0
            playLiveTtsFromSegment(chapterId, segIdx)
            return
        }

        val mp = preparedMp
        mediaPlayer = mp

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                mp.playbackParams = mp.playbackParams.setSpeed(_state.value.speechRate)
            }
        }

        val matchedTiming = timings.lastOrNull { it.startChar <= startCharOffset }
            ?: timings.firstOrNull { it.startChar >= startCharOffset }
        val seekTargetMs = matchedTiming?.startMs ?: 0L
        if (seekTargetMs > 0L) {
            runCatching { mp.seekTo(seekTargetMs.toInt()) }
        }

        mp.setOnCompletionListener {
            tickerJob?.cancel()
            val finTotal = ((mp.duration.coerceAtLeast(1) / 1000f) / _state.value.speechRate.coerceAtLeast(0.5f)).roundToInt().coerceAtLeast(1)
            _state.update {
                it.copy(
                    isPlaying = false,
                    currentProgressFraction = 1f,
                    elapsedDurationSec = finTotal,
                    totalDurationSec = finTotal,
                    remainingDurationSec = 0,
                    activeWordRange = null,
                    activeSegmentRange = null
                )
            }
            notifyChapterCompletedAndSync()
        }

        val startedOk = runCatching { mp.start(); true }.getOrDefault(false)
        if (!startedOk) {
            runCatching { mp.release() }
            mediaPlayer = null
            _state.update { it.copy(isPlaying = false) }
            syncNotificationState()
            return
        }
        val totalMs = mp.duration.coerceAtLeast(1)
        val rate = _state.value.speechRate.coerceAtLeast(0.5f)
        val initialTotalSec = ((totalMs / 1000f) / rate).roundToInt().coerceAtLeast(1)
        val initialElapsedSec = ((seekTargetMs / 1000f) / rate).roundToInt().coerceIn(0, initialTotalSec)
        val initialRem = (initialTotalSec - initialElapsedSec).coerceAtLeast(0)
        val initialSegIdx = matchedTiming?.let { m ->
            currentSegments.indexOfFirst { m.startChar in it.startChar..it.endChar }.coerceAtLeast(0)
        } ?: 0
        _state.update {
            it.copy(
                isPlaying = true,
                isBuffering = false,
                isOfflineAudioMode = true,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeTranslatedWordRange = null,
                activeChapterId = chapterId,
                currentSegmentIndex = initialSegIdx,
                totalSegments = currentSegments.size,
                currentProgressFraction = (seekTargetMs.toFloat() / totalMs).coerceIn(0f, 1f),
                elapsedDurationSec = initialElapsedSec,
                totalDurationSec = initialTotalSec,
                remainingDurationSec = initialRem,
                activeSegmentRange = matchedTiming?.let { m -> m.segmentStartChar until m.segmentEndChar },
                activeWordRange = matchedTiming?.let { m -> m.startChar until m.endChar }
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
        val started = runCatching { mp.start(); true }.getOrDefault(false)
        if (!started) {
            _state.update { it.copy(isPlaying = false, statusMessage = "Não foi possível retomar o áudio offline.") }
            syncNotificationState()
            return
        }
        _state.update { it.copy(isPlaying = true) }
        syncNotificationState()
        startOfflineMediaTicker(mp)
    }

    private fun startOfflineMediaTicker(mp: MediaPlayer) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && runCatching { mp.isPlaying }.getOrDefault(false)) {
                val posMs = runCatching { mp.currentPosition.toLong() }.getOrNull() ?: break
                val durMs = runCatching { mp.duration.coerceAtLeast(1).toLong() }.getOrNull() ?: break
                val rate = _state.value.speechRate.coerceAtLeast(0.5f)
                val totalSec = ((durMs / 1000f) / rate).roundToInt().coerceAtLeast(1)
                val elapsedSec = ((posMs / 1000f) / rate).roundToInt().coerceIn(0, totalSec)
                val remSec = (totalSec - elapsedSec).coerceAtLeast(0)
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
                            elapsedDurationSec = elapsedSec,
                            totalDurationSec = totalSec,
                            remainingDurationSec = remSec,
                            activeSegmentRange = match.segmentStartChar until match.segmentEndChar,
                            activeWordRange = match.startChar until match.endChar
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            currentProgressFraction = (posMs.toFloat() / durMs).coerceIn(0f, 1f),
                            elapsedDurationSec = elapsedSec,
                            totalDurationSec = totalSec,
                            remainingDurationSec = remSec
                        )
                    }
                }
                syncNotificationState()
                delay(25L)
            }
        }
    }

    private fun attachUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                runCatching {
                    if (utteranceId == null) return
                    utteranceStartTimes[utteranceId] = SystemClock.elapsedRealtime()
                    utteranceRangeReceived[utteranceId] = false
                    val isBilOrig = utteranceId.startsWith("bil_orig_")
                    val isBilTrans = utteranceId.startsWith("bil_trans_")
                    val isLive = utteranceId.startsWith("live_")
                    if (!isLive && !isBilOrig && !isBilTrans) return

                    val seg = utteranceSegments[utteranceId] ?: run {
                        val segIdx = utteranceId.substringAfterLast('_').toIntOrNull()
                        if (segIdx != null) {
                            if (isBilTrans) currentTranslatedSegments.getOrNull(segIdx)?.let {
                                SegmentRange(segIdx, 0, it.text.length, it.text, it.isDialogue)
                            } else currentSegments.getOrNull(segIdx)
                        } else null
                    } ?: return

                    val parts = utteranceId.split('_')
                    val uttGen = parts.getOrNull(if (isBilOrig || isBilTrans) 2 else 1)?.toLongOrNull() ?: playbackGeneration

                    scope.launch {
                        if (!_state.value.isPlaying || uttGen != playbackGeneration) return@launch
                        activeSpokenSegmentIndex = seg.index
                        activeSpokenMapping = utteranceMappings[utteranceId]

                        val (elSec, totSec, calcRemSec) = computePlaybackClockSec(seg.index, 0L, 0L, _state.value.speechRate)
                        val totalSegs = currentSegments.size.coerceAtLeast(1)

                        val segRange = if (isBilTrans) {
                            currentSegments.getOrNull(seg.index)?.let { it.startChar until it.endChar }
                                ?: (seg.startChar until seg.endChar)
                        } else {
                            seg.startChar until seg.endChar
                        }
                        val alreadyHasRange = utteranceRangeReceived[utteranceId] == true
                        _state.update {
                            if (isBilTrans) {
                                val keepingTrans = it.activeTranslatedWordRange?.takeIf { wr -> wr.first in 0 until seg.endChar }
                                it.copy(
                                    isBuffering = false,
                                    currentSegmentIndex = seg.index,
                                    totalSegments = currentSegments.size,
                                    activeSegmentRange = segRange,
                                    activeWordRange = null,
                                    activeTranslatedWordRange = if (alreadyHasRange) it.activeTranslatedWordRange else keepingTrans
                                )
                            } else {
                                val keepingExisting = it.activeWordRange?.takeIf { wr -> wr.first in segRange }
                                it.copy(
                                    isBuffering = false,
                                    currentSegmentIndex = seg.index,
                                    totalSegments = currentSegments.size,
                                    currentProgressFraction = (seg.index.toFloat() / totalSegs).coerceIn(0f, 1f),
                                    elapsedDurationSec = elSec,
                                    totalDurationSec = totSec,
                                    remainingDurationSec = calcRemSec,
                                    activeSegmentRange = segRange,
                                    activeWordRange = if (alreadyHasRange) it.activeWordRange else keepingExisting,
                                    activeTranslatedWordRange = null
                                )
                            }
                        }
                        syncNotificationState(forceNotify = true)

                        if (isLive) {
                            activeLiveUtteranceId = utteranceId
                            lastLiveRangeAtMs = 0L
                            val chId = _state.value.activeChapterId
                            if (chId != null) {
                                scheduleLiveStallWatchdog(
                                    engine = engine,
                                    segment = seg,
                                    chapterId = chId,
                                    segmentIndex = seg.index,
                                    gen = uttGen,
                                    utteranceId = utteranceId,
                                    fromOnStart = true
                                )
                                preQueueLiveFallbackWindow(uttGen, chId, seg.index + 1)
                            }
                        }
                        if (!alreadyHasRange && utteranceRangeReceived[utteranceId] != true) {
                            startFallbackWordHighlighter(
                                segment = seg,
                                utteranceId = utteranceId,
                                uttGen = uttGen,
                                waitForRangeWatchdog = engineSupportsRangeStart,
                                isTranslatedSnippet = isBilTrans,
                                sourceTextOverride = if (isBilTrans) seg.text else null
                            )
                        }
                    }
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                runCatching {
                    if (utteranceId == null) return
                    val isBilOrig = utteranceId.startsWith("bil_orig_")
                    val isBilTrans = utteranceId.startsWith("bil_trans_")
                    val isLive = utteranceId.startsWith("live_")
                    if (!isLive && !isBilOrig && !isBilTrans) return

                    val parts = utteranceId.split('_')
                    val uttGen = parts.getOrNull(if (isBilOrig || isBilTrans) 2 else 1)?.toLongOrNull() ?: playbackGeneration
                    if (uttGen != playbackGeneration) return

                    if (isLive) {
                        lastLiveRangeAtMs = SystemClock.elapsedRealtime()
                    }
                    utteranceRangeReceived[utteranceId] = true
                    engineSupportsRangeStart = true
                    fallbackWordJob?.cancel()
                    fallbackWordJob = null

                    val segIdx = utteranceId.substringAfterLast('_').toIntOrNull() ?: return
                    val segment = utteranceSegments[utteranceId] ?: if (isBilTrans) {
                        currentTranslatedSegments.getOrNull(segIdx)?.let {
                            SegmentRange(segIdx, 0, it.text.length, it.text, it.isDialogue)
                        }
                    } else {
                        currentSegments.getOrNull(segIdx)
                    } ?: return
                    val targetSourceText = if (isBilTrans) segment.text else currentText

                    val mapping = utteranceMappings[utteranceId]
                        ?: if (segIdx == activeSpokenSegmentIndex) activeSpokenMapping else null
                    val leadShift = utteranceSpeakLeadShifts[utteranceId] ?: 0
                    val shiftedStart = (start + leadShift).coerceAtLeast(0)
                    val shiftedEnd = (end + leadShift).coerceAtLeast(shiftedStart + 1)
                    val (relStart, relEnd) = if (mapping != null && mapping.mapToOriginalStart.isNotEmpty()) {
                        val sIdx = shiftedStart.coerceIn(0, mapping.mapToOriginalStart.lastIndex)
                        val eIdx = (shiftedEnd - 1).coerceIn(sIdx, mapping.mapToOriginalEnd.lastIndex)
                        mapping.mapToOriginalStart[sIdx] to mapping.mapToOriginalEnd[eIdx]
                    } else {
                        shiftedStart to shiftedEnd
                    }

                    val rawSubWords = extractWordsInsideRange(targetSourceText, segment, relStart, relEnd)
                    val totalSegs = currentSegments.size.coerceAtLeast(1)
                    val segLen = (segment.endChar - segment.startChar).coerceAtLeast(1)
                    val allSegWords = if (isBilTrans) {
                        findSpeakableWordSlices(segment.text).map { it.range }
                    } else {
                        extractWordsInSegment(segment)
                    }
                    val wordsToEmit: List<IntRange> = if (rawSubWords.isNotEmpty()) {
                        rawSubWords
                    } else {
                        listOfNotNull(snapRangeToFullWord(targetSourceText, segment, relStart, relEnd))
                    }
                    if (wordsToEmit.isEmpty()) return

                    val receivedAtMs = SystemClock.elapsedRealtime()
                    scope.launch {
                        if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
                        if (activeRangeUtteranceId != utteranceId || rangeQueueChannel == null || rangeSyncJob?.isActive != true) {
                            cancelRangeSyncJobs()
                            activeRangeUtteranceId = utteranceId
                            val ch = Channel<RangeSyncItem>(Channel.UNLIMITED)
                            rangeQueueChannel = ch
                            rangeSyncJob = launch {
                                for (item in ch) {
                                    if (!isActive || item.uttGen != playbackGeneration || !_state.value.isPlaying) break
                                    val rate = _state.value.speechRate.coerceAtLeast(0.5f)
                                    val wps = observedEffectiveWeightPerSec.coerceIn(3.2f, 10.5f)
                                    val isBt = runCatching {
                                        audioManager.isBluetoothA2dpOn || audioManager.isBluetoothScoOn
                                    }.getOrDefault(false)
                                    val outputLeadMs = if (isBt) 300L else 115L
                                    val anchorMs = item.receivedElapsedMs + outputLeadMs
                                    var cumMs = 0L
                                    val iSegLen = (item.segment.endChar - item.segment.startChar).coerceAtLeast(1)

                                    var wIdx = 0
                                    for (wRange in item.words) {
                                        if (!isActive || item.uttGen != playbackGeneration || !_state.value.isPlaying) break
                                        if (wIdx > 0 && !ch.isEmpty) break
                                        val targetEpoch = anchorMs + cumMs
                                        val waitMs = (targetEpoch - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                                        if (waitMs > 0L) delay(waitMs)
                                        if (!isActive || item.uttGen != playbackGeneration || !_state.value.isPlaying) break

                                        val withinSegFrac = ((wRange.first - item.segment.startChar).toFloat() / iSegLen).coerceIn(0f, 1f)
                                        _state.update {
                                            if (isBilTrans) {
                                                val origSegRange = currentSegments.getOrNull(item.segIdx)?.let { s -> s.startChar until s.endChar }
                                                    ?: it.activeSegmentRange
                                                it.copy(
                                                    currentSegmentIndex = item.segIdx,
                                                    currentProgressFraction = ((item.segIdx + 0.5f + withinSegFrac * 0.5f) / totalSegs).coerceIn(0f, 1f),
                                                    activeSegmentRange = origSegRange,
                                                    activeWordRange = null,
                                                    activeTranslatedWordRange = wRange
                                                )
                                            } else {
                                                it.copy(
                                                    currentSegmentIndex = item.segIdx,
                                                    currentProgressFraction = ((item.segIdx + if (isBilOrig) withinSegFrac * 0.5f else withinSegFrac) / totalSegs).coerceIn(0f, 1f),
                                                    activeSegmentRange = item.segment.startChar until item.segment.endChar,
                                                    activeWordRange = wRange,
                                                    activeTranslatedWordRange = null
                                                )
                                            }
                                        }
                                        if (item.words.size > 1) {
                                            val wTxt = targetSourceText.substring(
                                                wRange.first.coerceIn(0, targetSourceText.length),
                                                (wRange.last + 1).coerceIn(0, targetSourceText.length)
                                            )
                                            val durMs = ((estimateWordEffectiveWeight(wTxt) / (wps * rate)) * 1000f)
                                                .roundToInt().toLong().coerceIn(70L, 800L)
                                            cumMs += durMs
                                        }
                                        wIdx++
                                    }
                                }
                            }
                        }

                        rangeQueueChannel?.trySend(
                            RangeSyncItem(
                                uttGen = uttGen,
                                segIdx = segIdx,
                                segment = segment,
                                words = wordsToEmit,
                                receivedElapsedMs = receivedAtMs
                            )
                        )

                        rangeWatchdogJob?.cancel()
                        val lastEmittedChar = wordsToEmit.last().last
                        val trailingWords = allSegWords.filter { it.first > lastEmittedChar }
                        if (trailingWords.isNotEmpty()) {
                            rangeWatchdogJob = launch {
                                val rate = _state.value.speechRate.coerceAtLeast(0.5f)
                                val wps = observedEffectiveWeightPerSec.coerceIn(3.2f, 10.5f)
                                val isBtWatchdog = runCatching {
                                    audioManager.isBluetoothA2dpOn || audioManager.isBluetoothScoOn
                                }.getOrDefault(false)
                                val watchdogLeadMs = if (isBtWatchdog) 300L else 115L
                                val emittedDurMs = wordsToEmit.sumOf { wRange ->
                                    val wTxt = targetSourceText.substring(
                                        wRange.first.coerceIn(0, targetSourceText.length),
                                        (wRange.last + 1).coerceIn(0, targetSourceText.length)
                                    )
                                    ((estimateWordEffectiveWeight(wTxt) / (wps * rate)) * 1000f)
                                        .roundToInt().toLong().coerceIn(70L, 800L)
                                }
                                val waitGrace = (watchdogLeadMs + emittedDurMs + (190f / rate).toLong().coerceIn(90L, 280L))
                                delay(waitGrace)
                                if (!isActive || uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
                                if (activeRangeUtteranceId != utteranceId) return@launch
                                var nextEpoch = SystemClock.elapsedRealtime()
                                for (tw in trailingWords) {
                                    if (!isActive || uttGen != playbackGeneration || !_state.value.isPlaying) break
                                    val wWait = (nextEpoch - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                                    if (wWait > 0L) delay(wWait)
                                    if (!isActive || uttGen != playbackGeneration || !_state.value.isPlaying) break
                                    val twFrac = ((tw.first - segment.startChar).toFloat() / segLen).coerceIn(0f, 1f)
                                    _state.update {
                                        if (isBilTrans) {
                                            val origSegRange = currentSegments.getOrNull(segIdx)?.let { s -> s.startChar until s.endChar }
                                                ?: it.activeSegmentRange
                                            it.copy(
                                                currentSegmentIndex = segIdx,
                                                currentProgressFraction = ((segIdx + 0.5f + twFrac * 0.5f) / totalSegs).coerceIn(0f, 1f),
                                                activeSegmentRange = origSegRange,
                                                activeWordRange = null,
                                                activeTranslatedWordRange = tw
                                            )
                                        } else {
                                            it.copy(
                                                currentSegmentIndex = segIdx,
                                                currentProgressFraction = ((segIdx + if (isBilOrig) twFrac * 0.5f else twFrac) / totalSegs).coerceIn(0f, 1f),
                                                activeSegmentRange = segment.startChar until segment.endChar,
                                                activeWordRange = tw,
                                                activeTranslatedWordRange = null
                                            )
                                        }
                                    }
                                    val wTxt = targetSourceText.substring(
                                        tw.first.coerceIn(0, targetSourceText.length),
                                        (tw.last + 1).coerceIn(0, targetSourceText.length)
                                    )
                                    val durMs = ((estimateWordEffectiveWeight(wTxt) / (wps * rate)) * 1000f)
                                        .roundToInt().toLong().coerceIn(75L, 850L)
                                    nextEpoch += durMs
                                }
                            }
                        }
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                runCatching {
                    if (utteranceId == null) return
                    val startedAt = utteranceStartTimes.remove(utteranceId)
                    val finishedSeg = utteranceSegments.remove(utteranceId)
                    utteranceMappings.remove(utteranceId)
                    utteranceSpeakLeadShifts.remove(utteranceId)
                    val hadRange = utteranceRangeReceived.remove(utteranceId) == true
                    queuedLiveUtterances.remove(utteranceId)

                    val elapsedMs = startedAt?.let { (SystemClock.elapsedRealtime() - it).coerceAtLeast(0L) } ?: -1L
                    val suspiciousSilent = finishedSeg != null && isSuspiciousSilentTtsCompletion(
                        hadRangeStart = hadRange,
                        textLength = finishedSeg.text.length,
                        hasSpeakable = hasSpeakableContent(finishedSeg.text),
                        elapsedMs = elapsedMs
                    )

                    if (!suspiciousSilent && startedAt != null && finishedSeg != null && finishedSeg.text.length >= 12 && elapsedMs >= 200L) {
                        segmentMeasuredDurationsMs[finishedSeg.index] = elapsedMs
                        val elapsedSec = (elapsedMs / 1000f - 0.14f).coerceAtLeast(0.25f)
                        val rate = _state.value.speechRate.coerceAtLeast(0.5f)
                        val totalWeight = estimateSegmentEffectiveWeight(finishedSeg.text)
                        val normalizedWps = (totalWeight / elapsedSec) / rate
                        if (normalizedWps in 3.2f..10.5f) {
                            observedEffectiveWeightPerSec = observedEffectiveWeightPerSec * 0.60f + normalizedWps * 0.40f
                        }
                    }

                    if (utteranceId.startsWith("preview_")) return
                    if (utteranceId.startsWith("media_")) {
                        val parts = utteranceId.split('_')
                        val uttGen = parts.getOrNull(1)?.toLongOrNull() ?: playbackGeneration
                        scope.launch {
                            if (uttGen != playbackGeneration) return@launch
                            val totalMediaSec = estimateSecondsForChars(currentText.length, _state.value.speechRate)
                            _state.update {
                                it.copy(
                                    isPlaying = false,
                                    currentProgressFraction = 1f,
                                    elapsedDurationSec = totalMediaSec,
                                    totalDurationSec = totalMediaSec,
                                    remainingDurationSec = 0,
                                    activeSegmentRange = null,
                                    activeWordRange = null
                                )
                            }
                            syncNotificationState()
                            if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) {
                                abandonAudioFocus()
                            }
                        }
                        return
                    }
                    if (utteranceId.startsWith("note_overlay_")) {
                        val suffix = utteranceId.removePrefix("note_overlay_")
                        val parts = suffix.split('_')
                        val noteGen = if (parts.size >= 2) parts[0].toLongOrNull() else notesPlaybackGeneration
                        val idx = parts.lastOrNull()?.toIntOrNull() ?: return
                        scope.launch {
                            if (noteGen != null && noteGen == notesPlaybackGeneration && _notesAudioState.value.isPlaying) {
                                advanceOrFinishNotesAfterItem(idx, noteGen)
                            }
                        }
                        return
                    }

                    val isBilOrig = utteranceId.startsWith("bil_orig_")
                    val isLive = utteranceId.startsWith("live_")
                    val parts = utteranceId.split('_')
                    val uttGen = parts.getOrNull(if (isBilOrig || utteranceId.startsWith("bil_trans_")) 2 else 1)?.toLongOrNull() ?: playbackGeneration

                    val segIdx = utteranceId.substringAfterLast('_').toIntOrNull() ?: return
                    val chapterId = _state.value.activeChapterId ?: return

                    when {
                        isLive -> {
                            scope.launch {
                                if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
                                cancelLiveStallWatchdog()
                                fallbackWordJob?.cancel()
                                if (suspiciousSilent) {
                                    consecutiveSilentLiveCompletions++
                                    if (consecutiveSilentLiveCompletions >= 4 || !isNetworkAvailable()) {
                                        if (recoverAndroidEngineAndRestart(chapterId, segIdx)) return@launch
                                        cancelRangeSyncJobs()
                                        queuedLiveUtterances.clear()
                                        playbackGeneration++
                                        runCatching { engine.stop() }
                                        val msg = if (!isNetworkAvailable()) {
                                            "Sem internet e sem áudio offline disponível para este capítulo."
                                        } else {
                                            "Voz do aparelho sem resposta de áudio neste trecho."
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
                                        if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
                                        return@launch
                                    }
                                } else {
                                    consecutiveSilentLiveCompletions = 0
                                    utteranceErrorRetries.remove(segIdx)
                                }
                                val nextIdx = segIdx + 1
                                if (nextIdx < currentSegments.size) {
                                    val expectedNextId = "live_${uttGen}_${chapterId}_$nextIdx"
                                    if (!queuedLiveUtterances.contains(expectedNextId)) {
                                        val extraPause = (sentencePauseMs - 60).coerceAtLeast(0).toLong()
                                        if (extraPause > 0L) delay(extraPause)
                                        if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
                                        val keepBypass = useMicrosoftOnline &&
                                            (!isNetworkAvailable() || consecutiveOnlineFailures > 0 || onlineCooldownUntilMs > SystemClock.elapsedRealtime())
                                        playLiveTtsFromSegment(chapterId, nextIdx, bypassMicrosoft = keepBypass)
                                    }
                                } else {
                                    cancelRangeSyncJobs()
                                    val (_, finTot, _) = computePlaybackClockSec(segIdx, elapsedMs, elapsedMs, _state.value.speechRate)
                                    _state.update {
                                        it.copy(
                                            isPlaying = false,
                                            currentProgressFraction = 1f,
                                            elapsedDurationSec = finTot,
                                            totalDurationSec = finTot,
                                            remainingDurationSec = 0,
                                            activeSegmentRange = null,
                                            activeWordRange = null
                                        )
                                    }
                                    notifyChapterCompletedAndSync()
                                }
                            }
                        }
                        isBilOrig -> {
                            scope.launch {
                                if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
                                cancelLiveStallWatchdog()
                                fallbackWordJob?.cancel()
                                if (suspiciousSilent) {
                                    consecutiveSilentLiveCompletions++
                                    if (consecutiveSilentLiveCompletions >= 4 || !isNetworkAvailable()) {
                                        cancelRangeSyncJobs()
                                        queuedLiveUtterances.clear()
                                        playbackGeneration++
                                        runCatching { engine.stop() }
                                        val msg = if (!isNetworkAvailable()) {
                                            "Sem internet e sem áudio offline disponível para este capítulo."
                                        } else {
                                            "Voz do aparelho sem resposta de áudio neste trecho."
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
                                        if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
                                        return@launch
                                    }
                                } else {
                                    consecutiveSilentLiveCompletions = 0
                                }
                                val hasTrans = currentTranslatedSegments.getOrNull(segIdx) != null
                                val steps = resolveBilingualSteps(hasTrans)
                                val completedStep = steps.getOrElse(bilingualCycleStepIndex) {
                                    BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 1.0f, "Original")
                                }
                                advanceBilingualCycle(chapterId, segIdx, uttGen, completedStep, hasTrans)
                            }
                        }
                        utteranceId.startsWith("bil_trans_") -> {
                            scope.launch {
                                if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
                                cancelLiveStallWatchdog()
                                fallbackWordJob?.cancel()
                                val hasTrans = currentTranslatedSegments.getOrNull(segIdx) != null
                                val steps = resolveBilingualSteps(hasTrans)
                                val completedStep = steps.getOrElse(bilingualCycleStepIndex) {
                                    BilingualCycleStep(BilingualPhaseKind.TRANSLATION, 1.0f, "Tradução")
                                }
                                advanceBilingualCycle(chapterId, segIdx, uttGen, completedStep, hasTrans)
                            }
                        }
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                runCatching { handleUtteranceError(utteranceId) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                runCatching { handleUtteranceError(utteranceId) }
            }

            private fun handleUtteranceError(utteranceId: String?) {
                utteranceId?.let {
                    utteranceStartTimes.remove(it)
                    utteranceSegments.remove(it)
                    utteranceMappings.remove(it)
                    utteranceSpeakLeadShifts.remove(it)
                    queuedLiveUtterances.remove(it)
                }
                cancelLiveStallWatchdog()
                cancelRangeSyncJobs()
                fallbackWordJob?.cancel()
                scope.launch {
                    if (utteranceId?.startsWith("note_overlay_") == true) {
                        val parts = utteranceId.removePrefix("note_overlay_").split('_')
                        val noteGen = if (parts.size >= 2) parts[0].toLongOrNull() else notesPlaybackGeneration
                        if (noteGen == notesPlaybackGeneration) {
                            _notesAudioState.update { it.copy(isPlaying = false) }
                            syncNotificationState()
                            if (!_state.value.isPlaying) abandonAudioFocus()
                        }
                        return@launch
                    }
                    if (utteranceId?.startsWith("preview_") == true) return@launch

                    val isLive = utteranceId?.startsWith("live_") == true
                    val isBilOrig = utteranceId?.startsWith("bil_orig_") == true
                    val isBilTrans = utteranceId?.startsWith("bil_trans_") == true
                    val segIdx = utteranceId?.substringAfterLast('_')?.toIntOrNull()
                    val chId = _state.value.activeChapterId
                    val parts = utteranceId?.split('_').orEmpty()
                    val uttGen = parts.getOrNull(if (isBilOrig || isBilTrans) 2 else 1)?.toLongOrNull() ?: playbackGeneration
                    val activeGen = playbackGeneration
                    if (uttGen != activeGen) return@launch

                    if ((isBilOrig || isBilTrans) && segIdx != null && chId != null && _state.value.isPlaying) {
                        val retries = utteranceErrorRetries[segIdx] ?: 0
                        if (retries < 2) {
                            utteranceErrorRetries[segIdx] = retries + 1
                            delay(240L)
                            if (activeGen == playbackGeneration && _state.value.isPlaying && isBilingualActive) {
                                val phaseStr = if (isBilTrans) "TRANSLATION" else "ORIGINAL"
                                if (retries == 0) {
                                    playBilingualSegment(chId, segIdx, phase = phaseStr, cycleStepIndex = bilingualCycleStepIndex)
                                    return@launch
                                } else if (segIdx + 1 < currentSegments.size) {
                                    playBilingualSegment(chId, segIdx + 1, phase = "ORIGINAL", cycleStepIndex = 0)
                                    return@launch
                                }
                            }
                        }
                    }

                    if (isLive && segIdx != null && chId != null && _state.value.isPlaying) {
                        val retries = utteranceErrorRetries[segIdx] ?: 0
                        if (retries < 2) {
                            utteranceErrorRetries[segIdx] = retries + 1
                            delay(240L)
                            if (activeGen == playbackGeneration && _state.value.isPlaying) {
                                val targetIdx = if (retries == 0) segIdx else segIdx + 1
                                if (targetIdx < currentSegments.size) {
                                    playLiveTtsFromSegment(chId, targetIdx)
                                    return@launch
                                }
                            }
                        }
                        if (activeGen == playbackGeneration && _state.value.isPlaying &&
                            recoverAndroidEngineAndRestart(chId, segIdx)
                        ) {
                            return@launch
                        }
                    }

                    _state.update {
                        it.copy(
                            isPlaying = false,
                            statusMessage = "Síntese externa interrompida neste trecho."
                        )
                    }
                    syncNotificationState()
                    if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) {
                        abandonAudioFocus()
                    }
                }
            }
        })
    }

    private fun extractWordsInsideRange(
        text: String,
        segment: SegmentRange,
        rawRelStart: Int,
        rawRelEnd: Int
    ): List<IntRange> {
        if (text.isEmpty() || segment.endChar <= segment.startChar) return emptyList()
        val maxEnd = segment.endChar.coerceAtMost(text.length)
        val minStart = segment.startChar.coerceIn(0, maxEnd)
        if (maxEnd <= minStart) return emptyList()

        val absS = (minStart + rawRelStart).coerceIn(minStart, maxEnd - 1)
        val absE = (minStart + maxOf(rawRelEnd, rawRelStart + 1)).coerceIn(absS + 1, maxEnd)
        val slices = findSpeakableWordSlices(text.substring(absS, absE), baseOffset = absS)
        return slices.mapNotNull { slice ->
            var ws = slice.range.first
            var we = slice.range.last + 1
            while (ws > minStart && (text[ws - 1].isLetterOrDigit() || isInternalWordConnector(text, ws - 1))) ws--
            while (we < maxEnd && (text[we].isLetterOrDigit() || isInternalWordConnector(text, we))) we++
            while (ws < we && (isTtsWhitespaceOrInvisible(text[ws]) || !text[ws].isLetterOrDigit())) ws++
            while (we > ws && (isTtsWhitespaceOrInvisible(text[we - 1]) || !text[we - 1].isLetterOrDigit())) we--
            if (we > ws) ws until we else null
        }.distinct()
    }

    private fun snapRangeToFullWord(
        text: String,
        segment: SegmentRange,
        rawRelStart: Int,
        rawRelEnd: Int
    ): IntRange? {
        if (text.isEmpty() || segment.endChar <= segment.startChar) return null
        val maxEnd = segment.endChar.coerceAtMost(text.length)
        val minStart = segment.startChar.coerceIn(0, maxEnd)
        if (maxEnd <= minStart) return null

        var s = (minStart + rawRelStart).coerceIn(minStart, maxEnd - 1)
        var e = (minStart + maxOf(rawRelEnd, rawRelStart + 1)).coerceIn(s + 1, maxEnd)

        while (s < maxEnd && (isTtsWhitespaceOrInvisible(text[s]) || !text[s].isLetterOrDigit())) s++
        if (s >= maxEnd || isTtsWhitespaceOrInvisible(text[s]) || !text[s].isLetterOrDigit()) return null
        if (e <= s) e = (s + 1).coerceAtMost(maxEnd)

        while (s > minStart && (text[s - 1].isLetterOrDigit() || isInternalWordConnector(text, s - 1))) {
            s--
        }
        while (e < maxEnd && (text[e].isLetterOrDigit() || isInternalWordConnector(text, e))) {
            e++
        }
        while (s < e && !text[s].isLetterOrDigit()) s++
        while (e > s && !text[e - 1].isLetterOrDigit()) e--
        return if (e > s) s until e else null
    }

    private fun finishBilingualPlayback() {
        cancelRangeSyncJobs()
        fallbackWordJob?.cancel()
        val (_, finTot, _) = computePlaybackClockSec(
            segmentIndex = (currentSegments.size - 1).coerceAtLeast(0),
            segPlayedMs = 0L,
            segTotalMs = 0L,
            rate = _state.value.speechRate,
            multiplier = 2
        )
        _state.update {
            it.copy(
                isPlaying = false,
                activeBilingualPhase = null,
                activeTranslatedSnippet = null,
                activeTranslatedWordRange = null,
                currentProgressFraction = 1f,
                elapsedDurationSec = finTot,
                totalDurationSec = finTot,
                remainingDurationSec = 0,
                activeSegmentRange = null,
                activeWordRange = null
            )
        }
        notifyChapterCompletedAndSync()
    }

    private fun startFallbackWordHighlighter(
        segment: SegmentRange,
        utteranceId: String,
        uttGen: Long,
        waitForRangeWatchdog: Boolean = false,
        isTranslatedSnippet: Boolean = false,
        sourceTextOverride: String? = null
    ) {
        if (utteranceRangeReceived[utteranceId] == true) return
        fallbackWordJob?.cancel()
        val srcText = sourceTextOverride ?: currentText
        val words = if (sourceTextOverride != null) {
            findSpeakableWordSlices(segment.text).mapNotNull { slice ->
                var ws = slice.range.first
                var we = slice.range.last + 1
                while (ws < we && srcText.getOrNull(ws)?.isLetterOrDigit() != true) ws++
                while (we > ws && srcText.getOrNull(we - 1)?.isLetterOrDigit() != true) we--
                if (we > ws) ws until we else slice.range
            }
        } else {
            extractWordsInSegment(segment)
        }
        if (words.isEmpty()) return
        val wps = observedEffectiveWeightPerSec.coerceIn(3.0f, 11.0f)

        val job = scope.launch {
            if (utteranceRangeReceived[utteranceId] == true) return@launch
            val startTimeMs = utteranceStartTimes[utteranceId] ?: SystemClock.elapsedRealtime()
            val rate = _state.value.speechRate.coerceAtLeast(0.5f)
            val isBt = runCatching {
                audioManager.isBluetoothA2dpOn || audioManager.isBluetoothScoOn
            }.getOrDefault(false)
            val audioPipelineLatencyMs = if (isBt) 300L else 120L
            val graceWaitMs = if (waitForRangeWatchdog) 340L else audioPipelineLatencyMs

            val targetStartOffsetsMs = LongArray(words.size)
            var cursorMs = 0L
            for (idx in words.indices) {
                targetStartOffsetsMs[idx] = cursorMs
                val r = words[idx]
                val s = r.first.coerceIn(0, srcText.length)
                val e = (r.last + 1).coerceIn(s, srcText.length)
                val wordStr = srcText.substring(s, e)
                val effWeight = estimateWordEffectiveWeight(wordStr)
                val wordDurMs = ((effWeight / (wps * rate)) * 1000f).toLong().coerceIn(70L, 1100L)
                cursorMs += wordDurMs
            }

            delay(graceWaitMs)
            if (utteranceRangeReceived[utteranceId] == true) return@launch
            val speechAnchorMs = maxOf(
                startTimeMs + audioPipelineLatencyMs,
                SystemClock.elapsedRealtime() - 45L
            )
            val totalSegs = currentSegments.size.coerceAtLeast(1)

            for (idx in words.indices) {
                if (!isActive || !_state.value.isPlaying || uttGen != playbackGeneration) break
                if (utteranceRangeReceived[utteranceId] == true) break
                val wordRange = words[idx]
                val desiredEpoch = speechAnchorMs + targetStartOffsetsMs[idx]
                val now = SystemClock.elapsedRealtime()
                val nextDesiredEpoch = if (idx < words.lastIndex) speechAnchorMs + targetStartOffsetsMs[idx + 1] else Long.MAX_VALUE

                if (idx == words.lastIndex || nextDesiredEpoch > now) {
                    val waitBeforeWord = (desiredEpoch - now).coerceAtLeast(0L)
                    if (waitBeforeWord > 0L) delay(waitBeforeWord)
                    if (!isActive || !_state.value.isPlaying || uttGen != playbackGeneration) break
                    if (utteranceRangeReceived[utteranceId] == true) break

                    val withinSegFrac = (idx.toFloat() / words.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val segPlayedNowMs = (SystemClock.elapsedRealtime() - speechAnchorMs).coerceAtLeast(0L)
                    val estSegTotalMs = targetStartOffsetsMs.lastOrNull()?.plus(260L) ?: 320L
                    val (elSec, totSec, calcRemSec) = computePlaybackClockSec(
                        segmentIndex = segment.index,
                        segPlayedMs = segPlayedNowMs,
                        segTotalMs = estSegTotalMs,
                        rate = rate
                    )
                    _state.update {
                        if (isTranslatedSnippet) {
                            it.copy(
                                activeWordRange = null,
                                activeTranslatedWordRange = wordRange,
                                currentProgressFraction = ((segment.index + 0.5f + withinSegFrac * 0.5f) / totalSegs).coerceIn(0f, 1f),
                                elapsedDurationSec = elSec,
                                totalDurationSec = totSec,
                                remainingDurationSec = calcRemSec
                            )
                        } else {
                            val fracScale = if (it.activeBilingualPhase == "ORIGINAL") withinSegFrac * 0.5f else withinSegFrac
                            it.copy(
                                activeWordRange = wordRange,
                                activeTranslatedWordRange = null,
                                currentProgressFraction = ((segment.index + fracScale) / totalSegs).coerceIn(0f, 1f),
                                elapsedDurationSec = elSec,
                                totalDurationSec = totSec,
                                remainingDurationSec = calcRemSec
                            )
                        }
                    }
                    syncNotificationState()
                }
            }
        }
        fallbackWordJob = job
        if (utteranceRangeReceived[utteranceId] == true) {
            job.cancel()
            if (fallbackWordJob === job) fallbackWordJob = null
        }
    }

    private fun extractWordsInSegment(segment: SegmentRange): List<IntRange> {
        return findSpeakableWordSlices(segment.text, baseOffset = segment.startChar).mapNotNull { slice ->
            var ws = slice.range.first
            var we = slice.range.last + 1
            val segStart = segment.startChar
            val segEnd = segment.endChar
            while (ws < we && !currentText.getOrNull(ws)?.isLetterOrDigit().let { it == true }) {
                if (ws < segEnd) ws++ else break
            }
            while (we > ws && !currentText.getOrNull(we - 1)?.isLetterOrDigit().let { it == true }) {
                if (we > segStart) we-- else break
            }
            if (we > ws) ws until we else slice.range
        }
    }

    private fun findFirstWordInSegment(segment: SegmentRange): IntRange? {
        return extractWordsInSegment(segment).firstOrNull()
    }

    private fun findWordAtOrAfterOffset(segment: SegmentRange, charOffset: Int): IntRange? {
        val words = extractWordsInSegment(segment)
        if (words.isEmpty()) return null
        return words.firstOrNull { charOffset in it }
            ?: words.firstOrNull { it.first >= charOffset }
            ?: words.lastOrNull()
    }

    fun segmentText(
        text: String,
        excludedRanges: List<IntRange> = emptyList(),
        detectDialogue: Boolean = true,
        forTranslation: Boolean = false
    ): List<SegmentRange> {
        val rawSegments = buildCoalescedParagraphSegments(
            text = text,
            excludedRanges = excludedRanges,
            softChunkChars = 320,
            hardChunkChars = 440
        )
        val effDialogueEnabled = if (forTranslation) translatedDialogueVoiceEnabled else dialogueVoiceEnabled
        val hasDistinctDialogueVoice = if (forTranslation) {
            when {
                useNeuralOffline -> {
                    val nar = resolveEffectiveNeuralNarrationVoice(isTranslation = true)
                    val dia = resolveEffectiveNeuralDialogueVoice(isTranslation = true, narrationVoice = nar)
                    !dia.isNullOrBlank() && dia != nar
                }
                useMicrosoftOnline -> {
                    val nar = resolveEffectiveMsNarrationVoice(isTranslation = true)
                    val dia = resolveEffectiveMsDialogueVoice(isTranslation = true, narrationVoice = nar)
                    dia.isNotBlank() && dia != nar
                }
                else -> {
                    if (!bilingualAutoVoice) {
                        val nar = translatedAndroidVoice?.takeIf { it.isNotBlank() }
                            ?: androidNarrationVoiceName
                            ?: _state.value.activeVoiceName
                        val dia = translatedAndroidDialogueVoice?.takeIf { it.isNotBlank() }
                            ?: androidDialogueVoiceName
                        !dia.isNullOrBlank() && dia != nar
                    } else {
                        val engineRef = tts
                        if (engineRef != null) {
                            val nar = resolveEffectiveAndroidNarrationVoice(engineRef, isTranslation = true)
                            val dia = resolveEffectiveAndroidDialogueVoice(engineRef, isTranslation = true, narrationVoice = nar)
                            !dia.isNullOrBlank() && dia != nar
                        } else {
                            !androidDialogueVoiceName.isNullOrBlank()
                        }
                    }
                }
            }
        } else {
            when {
                useNeuralOffline ->
                    !neuralDialogueVoiceId.isNullOrBlank() && neuralDialogueVoiceId != neuralNarrationVoiceId
                useMicrosoftOnline ->
                    msDialogueVoice.isNotBlank() && msDialogueVoice != msNarrationVoice
                else ->
                    !androidDialogueVoiceName.isNullOrBlank() &&
                        androidDialogueVoiceName != (androidNarrationVoiceName ?: _state.value.activeVoiceName)
            }
        }
        val shouldSplitDialogue = detectDialogue && effDialogueEnabled && hasDistinctDialogueVoice
        return if (shouldSplitDialogue) splitSegmentsWithDialogue(rawSegments, text) else rawSegments
    }

    private fun buildSegmentWordTimings(
        segment: SegmentRange,
        segmentStartMs: Long,
        segmentDurationMs: Long
    ): List<WordTiming> {
        val wordSlices = findSpeakableWordSlices(segment.text)
        if (wordSlices.isEmpty()) return emptyList()
        val weights = wordSlices.map { slice -> estimateWordEffectiveWeight(slice.value) }
        val totalWeight = weights.sum().coerceAtLeast(1f)
        var cursorMs = segmentStartMs
        return wordSlices.mapIndexed { idx, slice ->
            val duration = if (idx == wordSlices.lastIndex) {
                (segmentStartMs + segmentDurationMs - cursorMs).coerceAtLeast(50L)
            } else {
                (segmentDurationMs * (weights[idx] / totalWeight)).roundToInt().toLong().coerceAtLeast(50L)
            }
            var ws = slice.range.first
            var we = slice.range.last + 1
            while (ws < we && !segment.text[ws].isLetterOrDigit()) ws++
            while (we > ws && !segment.text[we - 1].isLetterOrDigit()) we--
            if (we <= ws) {
                ws = slice.range.first
                we = slice.range.last + 1
            }
            val wt = WordTiming(
                startChar = segment.startChar + ws,
                endChar = segment.startChar + we,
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
        val sec = AudioExportEngine.readAudioDurationSecondsFast(wavFile.absolutePath)
        return if (sec > 0f) (sec * 1000f).toLong().coerceAtLeast(300L) else 2000L
    }

    private fun isValidWavFile(file: File): Boolean = AudioExportEngine.isValidWavFile(file)

    private fun mergeWavPartsToMonoShorts(parts: List<File>, targetRate: Int, pauseMs: Int = 0): ShortArray {
        if (parts.isEmpty()) return ShortArray(0)
        val pauseSamples = ((targetRate.toLong() * pauseMs.coerceIn(0, 1000)) / 1000L).toInt()
        val chunks = ArrayList<ShortArray>(parts.size)
        var totalSamples = 0

        for ((idx, part) in parts.withIndex()) {
            val raw = runCatching { part.readBytes() }.getOrNull() ?: continue
            val parsed = AudioExportEngine.parseWavPcm(raw) ?: continue
            val mono = AudioExportEngine.downmixToMono(parsed.samples, parsed.channels)
            val resampled = AudioExportEngine.resampleLinear(mono, parsed.sampleRate, targetRate)
            if (resampled.isNotEmpty()) {
                chunks.add(resampled)
                totalSamples += resampled.size
                if (pauseSamples > 0 && idx < parts.lastIndex) {
                    totalSamples += pauseSamples
                }
            }
        }
        if (totalSamples == 0) return ShortArray(0)
        val out = ShortArray(totalSamples)
        var cursor = 0
        for ((idx, chunk) in chunks.withIndex()) {
            System.arraycopy(chunk, 0, out, cursor, chunk.size)
            cursor += chunk.size
            if (pauseSamples > 0 && idx < chunks.lastIndex) {
                cursor += pauseSamples
            }
        }
        return out
    }

    private fun writePcm16MonoShortsToWavFile(samples: ShortArray, sampleRate: Int, dest: File) {
        val dataLen = samples.size * 2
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

        val pcmBytes = ByteArray(dataLen)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)
        FileOutputStream(dest).use { out ->
            out.write(header)
            out.write(pcmBytes)
        }
    }

    private fun mergeWavFiles(parts: List<File>, dest: File, pauseMs: Int = 0) {
        if (parts.isEmpty()) return
        if (parts.size == 1) {
            parts.first().copyTo(dest, overwrite = true)
            return
        }
        val firstDecoded = AudioExportEngine.parseWavPcm(parts.first().readBytes()) ?: run {
            parts.first().copyTo(dest, overwrite = true)
            return
        }
        val combined = mergeWavPartsToMonoShorts(parts, firstDecoded.sampleRate, pauseMs)
        writePcm16MonoShortsToWavFile(combined, firstDecoded.sampleRate, dest)
    }

    private fun encodeWordTimings(list: List<WordTiming>): String {
        if (list.isEmpty()) return ""
        val sb = StringBuilder(list.size * 24 + 3)
        sb.append("v2|")
        for (i in list.indices) {
            val w = list[i]
            if (i > 0) sb.append(';')
            sb.append(w.startChar).append(',')
                .append(w.endChar).append(',')
                .append(w.segmentStartChar).append(',')
                .append(w.segmentEndChar).append(',')
                .append(w.startMs).append(',')
                .append(w.endMs)
        }
        return sb.toString()
    }

    private fun decodeWordTimings(json: String?): List<WordTiming> {
        if (json.isNullOrBlank()) return emptyList()
        if (json.startsWith("v2|")) {
            val body = json.substring(3)
            if (body.isEmpty()) return emptyList()
            val out = ArrayList<WordTiming>(body.length / 22 + 1)
            var pos = 0
            val len = body.length
            while (pos < len) {
                var end = body.indexOf(';', pos)
                if (end < 0) end = len
                val entry = body.substring(pos, end)
                val parts = entry.split(',')
                if (parts.size == 6) {
                    val s = parts[0].toIntOrNull()
                    val e = parts[1].toIntOrNull()
                    val ss = parts[2].toIntOrNull()
                    val se = parts[3].toIntOrNull()
                    val ms0 = parts[4].toLongOrNull()
                    val ms1 = parts[5].toLongOrNull()
                    if (s != null && e != null && ss != null && se != null && ms0 != null && ms1 != null) {
                        out.add(WordTiming(s, e, ss, se, ms0, ms1))
                    }
                }
                pos = end + 1
            }
            return out
        }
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
        if (original.isEmpty()) {
            return SpokenTextMapping(original, IntArray(0), IntArray(0))
        }

        val sortedRules = rules
            .filter { it.original.isNotBlank() && it.replacement.isNotBlank() }
            .sortedByDescending { it.original.length }

        val matches = mutableListOf<Triple<Int, Int, String>>()
        val occupied = BooleanArray(original.length)

        // Strip skipped words/phrases without removing visible text so highlights stay aligned.
        val sortedSkips = skippedTtsWords
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }
        for (skip in sortedSkips) {
            val isWordLike = skip.first().isLetterOrDigit() && skip.last().isLetterOrDigit()
            val pattern = if (isWordLike) {
                "(?<![\\p{L}\\p{N}_])${Regex.escape(skip)}(?![\\p{L}\\p{N}_])"
            } else {
                Regex.escape(skip)
            }
            val foundMatches = runCatching { Regex(pattern, setOf(RegexOption.IGNORE_CASE)).findAll(original).toList() }
                .getOrDefault(emptyList())
            for (m in foundMatches) {
                val start = m.range.first
                val end = m.range.last + 1
                var overlaps = false
                for (i in start until end) {
                    if (occupied[i]) { overlaps = true; break }
                }
                if (!overlaps) {
                    for (i in start until end) occupied[i] = true
                    matches.add(Triple(start, end, " "))
                }
            }
        }

        for (rule in sortedRules) {
            val isWordLike = rule.original.first().isLetterOrDigit() && rule.original.last().isLetterOrDigit()
            val pattern = if (isWordLike) {
                "(?<![\\p{L}\\p{N}_])${Regex.escape(rule.original)}(?![\\p{L}\\p{N}_])"
            } else {
                Regex.escape(rule.original)
            }
            val options = if (rule.matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            val foundMatches = runCatching { Regex(pattern, options).findAll(original).toList() }.getOrDefault(emptyList())
            for (m in foundMatches) {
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

        val dropCapRegex = Regex("""(?<![\p{L}\p{N}])([BCDFGHJKLMNPQRSTVWXZI])\s+([A-ZÁÉÍÓÚÂÊÔÃÕÇ]{2,})""")
        for (m in dropCapRegex.findAll(original)) {
            val lead = m.groupValues[1]
            val tail = m.groupValues[2]
            if (lead == "I") {
                if (tail.length < 4) continue
                val prefixWindow = original.substring((m.range.first - 16).coerceAtLeast(0), m.range.first).lowercase()
                val looksLikeRomanContext = prefixWindow.endsWith("capítulo ") ||
                    prefixWindow.endsWith("capitulo ") ||
                    prefixWindow.endsWith("parte ") ||
                    prefixWindow.endsWith("livro ") ||
                    prefixWindow.endsWith("seção ") ||
                    prefixWindow.endsWith("secao ") ||
                    prefixWindow.endsWith("anexo ")
                if (looksLikeRomanContext) continue
            }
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
                matches.add(Triple(start, end, "$lead$tail"))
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

    private fun trimNativePcmSilenceWithOffset(pcmBytes: ByteArray): Pair<ByteArray, Long> {
        val totalSamples = pcmBytes.size / 2
        val minSamples = (NATIVE_PCM_SAMPLE_RATE * 25) / 1000
        if (totalSamples <= minSamples) return pcmBytes to 0L

        val windowSamples = (NATIVE_PCM_SAMPLE_RATE * 5) / 1000
        val numWindows = totalSamples / windowSamples
        if (numWindows <= 2) return pcmBytes to 0L

        var firstActiveWin = -1
        var lastActiveWin = -1
        for (w in 0 until numWindows) {
            val baseSample = w * windowSamples
            var sumSq = 0.0
            var peak = 0
            for (s in 0 until windowSamples) {
                val byteIdx = (baseSample + s) * 2
                val lo = pcmBytes[byteIdx].toInt() and 0xFF
                val hi = pcmBytes[byteIdx + 1].toInt()
                val sample = (hi shl 8) or lo
                val a = abs(sample)
                if (a > peak) peak = a
                sumSq += sample.toDouble() * sample.toDouble()
            }
            val rms = sqrt(sumSq / windowSamples)
            if (rms >= 120.0 || peak >= 240) {
                if (firstActiveWin == -1) firstActiveWin = w
                lastActiveWin = w
            }
        }
        if (firstActiveWin == -1) return pcmBytes to 0L

        val leadPadSamples = (NATIVE_PCM_SAMPLE_RATE * 8) / 1000
        val tailPadSamples = (NATIVE_PCM_SAMPLE_RATE * 20) / 1000
        val startSample = (firstActiveWin * windowSamples - leadPadSamples).coerceIn(0, totalSamples - 1)
        val endSample = ((lastActiveWin + 1) * windowSamples + tailPadSamples).coerceIn(startSample + 1, totalSamples)

        val trimmed = pcmBytes.copyOfRange(startSample * 2, endSample * 2)
        val leadTrimMs = (startSample * 1000L) / NATIVE_PCM_SAMPLE_RATE
        return trimmed to leadTrimMs
    }

    private fun trimLeadingPcmSilenceWithOffset(chunk: ByteArray): Pair<ByteArray, Long> {
        val totalSamples = chunk.size / 2
        if (totalSamples < 8) return chunk to 0L
        val windowSamples = (NATIVE_PCM_SAMPLE_RATE * 5) / 1000
        val numWindows = totalSamples / windowSamples
        if (numWindows == 0) return chunk to 0L

        var firstActiveWin = -1
        for (w in 0 until numWindows) {
            val baseSample = w * windowSamples
            var sumSq = 0.0
            var peak = 0
            for (s in 0 until windowSamples) {
                val byteIdx = (baseSample + s) * 2
                val lo = chunk[byteIdx].toInt() and 0xFF
                val hi = chunk[byteIdx + 1].toInt()
                val sample = (hi shl 8) or lo
                val a = abs(sample)
                if (a > peak) peak = a
                sumSq += sample.toDouble() * sample.toDouble()
            }
            val rms = sqrt(sumSq / windowSamples)
            if (rms >= 120.0 || peak >= 240) {
                firstActiveWin = w
                break
            }
        }
        if (firstActiveWin == -1) {
            val allMs = (totalSamples * 1000L) / NATIVE_PCM_SAMPLE_RATE
            return ByteArray(0) to allMs
        }
        val leadPadSamples = (NATIVE_PCM_SAMPLE_RATE * 8) / 1000
        val startSample = (firstActiveWin * windowSamples - leadPadSamples).coerceIn(0, totalSamples - 1)
        val trimmed = if (startSample == 0) chunk else chunk.copyOfRange(startSample * 2, totalSamples * 2)
        val leadTrimMs = (startSample * 1000L) / NATIVE_PCM_SAMPLE_RATE
        return trimmed to leadTrimMs
    }

    private fun preserveMonotonicActiveWord(
        previous: List<WordTiming>,
        updated: List<WordTiming>,
        playedMs: Long
    ): List<WordTiming> {
        if (previous.isEmpty() || updated.isEmpty()) return updated
        val prevActiveIdx = previous.indexOfLast { playedMs >= it.startMs }.coerceAtLeast(0)
        val prevEndChar = previous.getOrNull(prevActiveIdx)?.endChar ?: return updated
        val updatedActiveIdx = updated.indexOfLast { playedMs >= it.startMs }.coerceAtLeast(0)
        val updatedEndChar = updated.getOrNull(updatedActiveIdx)?.endChar ?: return updated
        if (updatedEndChar >= prevEndChar) return updated

        val targetIdx = updated.indexOfFirst { it.endChar >= prevEndChar }
            .takeIf { it >= 0 }
            ?: prevActiveIdx.coerceIn(0, updated.lastIndex)

        val mutable = updated.toMutableList()
        val anchorStartMs = (playedMs - 15L).coerceAtLeast(0L)
        for (i in 0..targetIdx) {
            val cur = mutable[i]
            if (cur.startMs > anchorStartMs) {
                val dur = (cur.endMs - cur.startMs).coerceAtLeast(45L)
                val newStart = if (i == targetIdx) anchorStartMs else (anchorStartMs - (targetIdx - i) * 10L).coerceAtLeast(0L)
                mutable[i] = cur.copy(startMs = newStart, endMs = maxOf(cur.endMs, newStart + dur))
            }
        }
        for (i in 1 until mutable.size) {
            val prev = mutable[i - 1]
            val cur = mutable[i]
            if (cur.startMs <= prev.startMs) {
                val shiftedStart = prev.startMs + 20L
                mutable[i] = cur.copy(startMs = shiftedStart, endMs = maxOf(cur.endMs, shiftedStart + 40L))
            }
        }
        return mutable
    }

    fun release() {
        sleepTimerJob?.cancel()
        isTransitioningChapter = false
        isExternalPlaybackPending = false
        stopAllPlayback()
        DownloadNotificationBridge.finishPreloadProgress(context)
        tts?.shutdown()
        tts = null
        downloadTts?.shutdown()
        downloadTts = null
        releasePrefetchTtsPoolSync()
    }

    companion object {
        private const val TAG = "TtsAudiobookManager"

        private const val NATIVE_PCM_SAMPLE_RATE = 48000
        private const val NATIVE_PCM_CHUNK_BYTES = 16384
        private const val NATIVE_LIBRARY_UNAVAILABLE_MSG = "Biblioteca nativa Rust indisponível."

        internal fun alignTranslatedSegmentsToOriginal(
            originalSegments: List<SegmentRange>,
            translatedSegments: List<SegmentRange>
        ): List<SegmentRange> {
            val oCount = originalSegments.size
            val tCount = translatedSegments.size
            if (oCount == 0 || tCount == 0) return emptyList()
            if (oCount == tCount) {
                return translatedSegments.mapIndexed { idx, seg -> seg.copy(index = idx) }
            }
            return List(oCount) { i ->
                val startT = (i * tCount) / oCount
                val endT = ((i + 1) * tCount) / oCount
                if (endT > startT) {
                    val slice = translatedSegments.subList(startT, endT)
                    if (slice.size == 1) {
                        slice[0].copy(index = i)
                    } else {
                        SegmentRange(
                            index = i,
                            startChar = slice.first().startChar,
                            endChar = slice.last().endChar,
                            text = slice.joinToString(" ") { it.text },
                            isDialogue = slice.any { it.isDialogue }
                        )
                    }
                } else {
                    val fallbackIdx = (((i + 0.5) / oCount) * tCount).toInt().coerceIn(0, tCount - 1)
                    translatedSegments[fallbackIdx].copy(index = i)
                }
            }
        }

        internal fun shouldResumeAtCurrentSegment(
            segmentCount: Int,
            currentSegmentIndex: Int,
            hasActiveSegmentRange: Boolean
        ): Boolean = segmentCount > 0 &&
            currentSegmentIndex in 0 until segmentCount &&
            (hasActiveSegmentRange || currentSegmentIndex > 0)

        internal fun resolveResumeCharOffset(
            activeChapterId: String?,
            pendingResumeChapterId: String?,
            pendingResumeCharOffset: Int?,
            activeRangeStart: Int?,
            fallbackSegmentStart: Int?
        ): Int {
            if (pendingResumeChapterId != null &&
                pendingResumeChapterId == activeChapterId &&
                pendingResumeCharOffset != null
            ) {
                return pendingResumeCharOffset.coerceAtLeast(0)
            }
            if (activeRangeStart != null) return activeRangeStart.coerceAtLeast(0)
            return (fallbackSegmentStart ?: 0).coerceAtLeast(0)
        }

        internal fun resolveNotesVoiceRouteStatic(
            neuralEnabled: Boolean,
            microsoftOnlineEnabled: Boolean
        ): NotesVoiceEngineRoute = when {
            neuralEnabled -> NotesVoiceEngineRoute.NEURAL_OFFLINE
            microsoftOnlineEnabled -> NotesVoiceEngineRoute.MICROSOFT_ONLINE
            else -> NotesVoiceEngineRoute.ANDROID_SYSTEM
        }

        internal fun computeBookClockSec(
            snapshot: BookClockSnapshot?,
            activeChapterId: String?,
            chElapsedSec: Int,
            chTotalSec: Int,
            speechRate: Float
        ): Pair<Int, Int> {
            val safeRate = if (speechRate.isFinite()) speechRate.coerceIn(0.5f, 3.0f) else 1.0f
            val safeChElapsed = chElapsedSec.coerceAtLeast(0)
            val safeChTotal = chTotalSec.coerceAtLeast(safeChElapsed)
            if (snapshot == null || activeChapterId.isNullOrBlank() || snapshot.chapterIds.size <= 1) {
                return safeChElapsed to safeChTotal
            }
            val activeIdx = snapshot.indexById[activeChapterId] ?: return safeChElapsed to safeChTotal
            var pastWords = 0
            var futureWords = 0
            for (i in snapshot.chapterWords.indices) {
                when {
                    i < activeIdx -> pastWords += snapshot.chapterWords[i]
                    i > activeIdx -> futureWords += snapshot.chapterWords[i]
                }
            }
            val activeWords = snapshot.chapterWords[activeIdx].coerceAtLeast(1)
            val effectiveChTotal = if (safeChTotal > 0) {
                safeChTotal
            } else {
                (activeWords / (2.583f * safeRate)).roundToInt().coerceAtLeast(1)
            }
            val pastSec = (pastWords / (2.583f * safeRate)).roundToInt().coerceAtLeast(0)
            val futureSec = (futureWords / (2.583f * safeRate)).roundToInt().coerceAtLeast(0)
            val bookTotal = (pastSec + effectiveChTotal + futureSec).coerceAtLeast(pastSec + safeChElapsed)
            val bookElapsed = (pastSec + safeChElapsed).coerceIn(0, bookTotal)
            return bookElapsed to bookTotal
        }

        fun formatMusicClockDuration(totalSeconds: Int): String {
            val safe = totalSeconds.coerceAtLeast(0)
            val hrs = safe / 3600
            val mins = (safe % 3600) / 60
            val secs = safe % 60
            return if (hrs > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
            } else {
                String.format(Locale.US, "%02d:%02d", mins, secs)
            }
        }

        private val NON_BREAKING_ABBREVIATIONS = setOf(
            "dr", "dra", "sr", "sra", "srta", "prof", "profa", "mr", "mrs", "ms", "st",
            "rev", "pe", "eng", "adv", "me", "phd", "cap", "caps", "pag", "pág", "pags", "págs",
            "p", "pp", "vol", "vols", "ed", "eds", "fig", "figs", "tab", "tabs", "obs",
            "art", "arts", "inc", "par", "sec", "n", "no", "nº", "nr", "ref", "ex", "exs",
            "ap", "apud", "cf", "op", "cit", "trad", "org", "orgs", "coord", "etc", "al",
            "aprox", "approx", "max", "máx", "min", "mín", "tel", "cep", "av", "alm", "gen",
            "cel", "maj", "ten", "sgt", "gov", "pres", "dep", "sen", "jan", "fev", "mar",
            "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez", "seg", "ter",
            "qua", "qui", "sex", "sáb", "sab", "dom", "ltda", "cia", "corp", "jr", "vs",
            "eg", "ie", "v", "u"
        )

        private fun isSentencePeriodBoundary(text: String, periodIdx: Int, paraStart: Int, paraEnd: Int): Boolean {
            if (periodIdx < paraStart || periodIdx >= paraEnd) return false
            if (text[periodIdx] != '.') return true
            if (periodIdx + 1 < paraEnd && text[periodIdx + 1] == '.') {
                return false
            }
            if (periodIdx > paraStart && text[periodIdx - 1].isDigit() &&
                periodIdx + 1 < paraEnd && text[periodIdx + 1].isDigit()
            ) {
                return false
            }
            if (periodIdx + 1 < paraEnd) {
                val nextCh = text[periodIdx + 1]
                if (!nextCh.isWhitespace() &&
                    nextCh != '"' && nextCh != '”' && nextCh != '\'' && nextCh != '’' &&
                    nextCh != ')' && nextCh != ']' && nextCh != '»'
                ) {
                    return false
                }
            }

            var look = periodIdx + 1
            while (look < paraEnd && (text[look] == '"' || text[look] == '”' || text[look] == '\'' || text[look] == '’' ||
                    text[look] == ')' || text[look] == ']' || text[look] == '»')
            ) {
                look++
            }
            while (look < paraEnd && text[look].isWhitespace()) look++
            if (look >= paraEnd) return true

            val nextTokenChar = text[look]
            if (nextTokenChar.isLowerCase() || nextTokenChar == ',' || nextTokenChar == ';' || nextTokenChar == ':' ||
                nextTokenChar == '—' || nextTokenChar == '–'
            ) {
                return false
            }

            var tokStart = periodIdx
            while (tokStart > paraStart && (text[tokStart - 1].isLetterOrDigit() || text[tokStart - 1] == '.')) {
                tokStart--
            }
            val tokenBeforeDot = text.substring(tokStart, periodIdx)
            if (tokenBeforeDot.isEmpty()) return false

            if (tokenBeforeDot.contains('.')) {
                return false
            }
            val lettersOnly = tokenBeforeDot.lowercase(Locale.ROOT)
            if (tokenBeforeDot.length == 1 && tokenBeforeDot[0].isLetter()) {
                return false
            }
            if (lettersOnly in NON_BREAKING_ABBREVIATIONS) {
                return false
            }
            if (tokenBeforeDot.all { it.isDigit() } && tokenBeforeDot.length <= 3) {
                val prefixBetween = text.substring(paraStart, tokStart)
                if (prefixBetween.isBlank()) {
                    return false
                }
            }
            return true
        }

        fun buildCoalescedParagraphSegments(
            text: String,
            excludedRanges: List<IntRange> = emptyList(),
            softChunkChars: Int = 320,
            hardChunkChars: Int = 440
        ): List<SegmentRange> {
            if (text.isBlank()) return emptyList()
            val out = mutableListOf<SegmentRange>()

            fun isRangeExcluded(start: Int, end: Int): Boolean =
                excludedRanges.any { ex -> start < ex.last + 1 && end > ex.first }

            fun emitTrimmedSpan(rawStart: Int, rawEnd: Int) {
                if (rawEnd <= rawStart) return
                var s = rawStart
                var e = rawEnd
                while (s < e && text[s].isWhitespace()) s++
                while (e > s && text[e - 1].isWhitespace()) e--
                if (e <= s) return
                if (isRangeExcluded(s, e)) return
                val slice = text.substring(s, e)
                if (slice.length <= 480) {
                    out.add(SegmentRange(out.size, s, e, slice))
                } else {
                    val splitPoints = Regex("[:;]\\s+|—\\s+").findAll(slice)
                        .map { it.range.last + 1 }
                        .toList()
                    if (splitPoints.isEmpty()) {
                        out.add(SegmentRange(out.size, s, e, slice))
                    } else {
                        var cursor = 0
                        for (pt in splitPoints) {
                            val candidateLen = pt - cursor
                            val remainingLen = slice.length - pt
                            if (candidateLen >= 90 && remainingLen >= 60) {
                                val sub = text.substring(s + cursor, s + pt).trim()
                                if (sub.isNotEmpty()) {
                                    val lead = text.substring(s + cursor, s + pt).indexOf(sub.first())
                                    val subS = s + cursor + lead
                                    val subE = subS + sub.length
                                    if (!isRangeExcluded(subS, subE)) {
                                        out.add(SegmentRange(out.size, subS, subE, sub))
                                    }
                                }
                                cursor = pt
                            }
                        }
                        val tailRaw = text.substring(s + cursor, e)
                        val tail = tailRaw.trim()
                        if (tail.isNotEmpty()) {
                            val lead = tailRaw.indexOf(tail.first())
                            val subS = s + cursor + lead
                            val subE = subS + tail.length
                            if (!isRangeExcluded(subS, subE)) {
                                out.add(SegmentRange(out.size, subS, subE, tail))
                            }
                        }
                    }
                }
            }

            var paraStart = 0
            val len = text.length
            while (paraStart < len) {
                val nlIdx = text.indexOf('\n', paraStart)
                val paraEnd = if (nlIdx >= 0) nlIdx else len

                val sentences = mutableListOf<IntRange>()
                var curStart = paraStart
                var i = paraStart
                while (i < paraEnd) {
                    val ch = text[i]
                    val isTerminalChar = ch == '.' || ch == '!' || ch == '?' || ch == '…'
                    if (isTerminalChar && isSentencePeriodBoundary(text, i, paraStart, paraEnd)) {
                        var endPos = i + 1
                        while (endPos < paraEnd && (text[endPos] == '.' || text[endPos] == '!' || text[endPos] == '?' || text[endPos] == '…')) {
                            endPos++
                        }
                        while (endPos < paraEnd && (text[endPos] == '"' || text[endPos] == '”' || text[endPos] == '\'' || text[endPos] == '’' ||
                                text[endPos] == ')' || text[endPos] == ']' || text[endPos] == '»')
                        ) {
                            endPos++
                        }
                        sentences.add(curStart until endPos)
                        curStart = endPos
                        i = endPos
                        continue
                    }
                    i++
                }
                if (curStart < paraEnd) {
                    sentences.add(curStart until paraEnd)
                }

                fun subtractExcluded(rangeStart: Int, rangeEnd: Int): List<Pair<Int, Int>> {
                    if (excludedRanges.isEmpty()) return listOf(rangeStart to rangeEnd)
                    var slices = mutableListOf(rangeStart to rangeEnd)
                    for (ex in excludedRanges) {
                        val exStart = ex.first
                        val exEnd = ex.last + 1
                        if (exEnd <= rangeStart || exStart >= rangeEnd) continue
                        val next = mutableListOf<Pair<Int, Int>>()
                        for ((curS, curE) in slices) {
                            if (exEnd <= curS || exStart >= curE) {
                                next.add(curS to curE)
                            } else {
                                if (exStart > curS) next.add(curS to exStart)
                                if (exEnd < curE) next.add(exEnd to curE)
                            }
                        }
                        slices = next
                        if (slices.isEmpty()) break
                    }
                    return slices
                }

                var batchStart = -1
                var batchEnd = -1
                for (sentRange in sentences) {
                    for ((rawS, rawE) in subtractExcluded(sentRange.first, sentRange.last + 1)) {
                        var s = rawS
                        var e = rawE
                        while (s < e && text[s].isWhitespace()) s++
                        while (e > s && text[e - 1].isWhitespace()) e--
                        if (e <= s) continue

                        if (batchStart < 0) {
                            batchStart = s
                            batchEnd = e
                        } else {
                            val mergedLen = e - batchStart
                            val bridgesExcluded = isRangeExcluded(batchStart, e)
                            if (!bridgesExcluded && (mergedLen <= softChunkChars || (batchEnd - batchStart < 120 && mergedLen <= hardChunkChars))) {
                                batchEnd = e
                            } else {
                                emitTrimmedSpan(batchStart, batchEnd)
                                batchStart = s
                                batchEnd = e
                            }
                        }
                    }
                }
                if (batchStart >= 0) {
                    emitTrimmedSpan(batchStart, batchEnd)
                }

                paraStart = if (nlIdx >= 0) nlIdx + 1 else len
            }
            return out
        }

        fun sanitizeTextForOnlineTts(raw: String): String =
            sanitizeOnlineTextWithMapping(SpokenTextMapping(raw, IntArray(raw.length) { it }, IntArray(raw.length) { it + 1 })).spokenText

        internal fun sanitizeOnlineTextWithMapping(mapping: SpokenTextMapping): SpokenTextMapping {
            val raw = mapping.spokenText
            if (raw.isBlank()) return SpokenTextMapping("", IntArray(0), IntArray(0))
            val sanitized = MappedText.identity(raw)
                .replace(Regex("""[\u0000\uFFFD\p{Cc}&&[^\n\r\t]]"""), "")
                .replace(Regex("""[\r\t<>]"""), " ")
                .replace(Regex("""\.\s+\.\s+\."""), "…")
                .replace(Regex("""(?<!\.)\.{2}(?!\.)"""), ".")
                .replace(Regex("[ \t]+"), " ")
                .trim()
            return composeSpokenMappings(mapping, sanitized.toSpokenMapping())
        }

        fun hasSpeakableContent(text: String): Boolean =
            text.any { it.isLetterOrDigit() }

        fun splitSegmentsWithDialogue(
            segments: List<SegmentRange>,
            fullText: String
        ): List<SegmentRange> {
            if (segments.isEmpty()) return emptyList()
            val out = mutableListOf<SegmentRange>()
            val pairedQuoteRegex = Regex("""["“«][^"”»]*[\p{L}\p{N}][^"”»]*["”»]""")
            val openerChars = charArrayOf('"', '“', '«')
            val closerFor: (Char) -> Char = { open ->
                when (open) {
                    '“' -> '”'
                    '«' -> '»'
                    else -> '"'
                }
            }

            fun addPart(s: Int, e: Int, isDia: Boolean) {
                if (e <= s) return
                val raw = fullText.substring(s, e)
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return
                val lead = raw.indexOf(trimmed.first())
                val actualS = s + lead
                val actualE = actualS + trimmed.length
                out.add(SegmentRange(out.size, actualS, actualE, trimmed, isDialogue = isDia))
            }

            fun nextParagraphEnd(offset: Int): Int {
                val nl = fullText.indexOf('\n', offset)
                return if (nl >= 0) nl else fullText.length
            }

            var openQuoteChar: Char? = null
            var prevSegEnd = 0

            fun emitWithQuoteTracking(segStart: Int, segEnd: Int, forcedDialogue: Boolean? = null) {
                if (segEnd <= segStart) return
                if (forcedDialogue == true) {
                    addPart(segStart, segEnd, isDia = true)
                    return
                }
                val slice = fullText.substring(segStart, segEnd)
                if (openQuoteChar != null) {
                    val expectedCloser = closerFor(openQuoteChar!!)
                    val closePos = slice.indexOf(expectedCloser)
                    if (closePos >= 0) {
                        addPart(segStart, segStart + closePos + 1, isDia = true)
                        openQuoteChar = null
                        emitWithQuoteTracking(segStart + closePos + 1, segEnd, forcedDialogue = null)
                    } else {
                        addPart(segStart, segEnd, isDia = true)
                    }
                    return
                }

                val quoteMatches = pairedQuoteRegex.findAll(slice).toList()
                var cursor = 0
                for (m in quoteMatches) {
                    if (m.range.first > cursor) {
                        addPart(segStart + cursor, segStart + m.range.first, isDia = false)
                    }
                    addPart(segStart + m.range.first, segStart + m.range.last + 1, isDia = true)
                    cursor = m.range.last + 1
                }

                val tail = slice.substring(cursor)
                val openIdxInTail = tail.indexOfAny(openerChars)
                if (openIdxInTail >= 0) {
                    val opener = tail[openIdxInTail]
                    val absOpenPos = segStart + cursor + openIdxInTail
                    val expectedCloser = closerFor(opener)
                    val paraEnd = nextParagraphEnd(absOpenPos)
                    val restInPara = fullText.substring(absOpenPos + 1, paraEnd)
                    val hasCloserInSamePara = restInPara.indexOf(expectedCloser) >= 0
                    val nextParaEnd = nextParagraphEnd((paraEnd + 1).coerceAtMost(fullText.length))
                    val hasCloserInNextPara = !hasCloserInSamePara &&
                        paraEnd < fullText.length &&
                        fullText.substring(paraEnd + 1, nextParaEnd).let { nextPara ->
                            val closeP = nextPara.indexOf(expectedCloser)
                            val openP = nextPara.indexOfAny(openerChars)
                            closeP >= 0 && (openP < 0 || closeP < openP)
                        }
                    if (hasCloserInSamePara || hasCloserInNextPara) {
                        if (openIdxInTail > 0) {
                            addPart(segStart + cursor, absOpenPos, isDia = false)
                        }
                        addPart(absOpenPos, segEnd, isDia = true)
                        openQuoteChar = opener
                        return
                    }
                }
                if (cursor < slice.length) {
                    addPart(segStart + cursor, segEnd, isDia = false)
                }
            }

            val midSegmentDashStartRegex = Regex("""(?:(?<=[.!?…:»"”\n])\s*|\A\s*)[—–―]""")
            val internalDashTurnRegex = Regex("""\s+[—–―]\s*|[—–―]\s+""")

            for (seg in segments) {
                if (seg.startChar > prevSegEnd && fullText.substring(prevSegEnd, seg.startChar).contains('\n')) {
                    if (openQuoteChar != null) {
                        val expectedCloser = closerFor(openQuoteChar!!)
                        val paraEnd = nextParagraphEnd(seg.startChar)
                        val curSlice = fullText.substring(seg.startChar, paraEnd)
                        val closePos = curSlice.indexOf(expectedCloser)
                        val openPos = curSlice.indexOfAny(openerChars)
                        if (closePos < 0 || (openPos in 0 until closePos)) {
                            openQuoteChar = null
                        }
                    }
                }
                prevSegEnd = seg.endChar

                val txt = seg.text
                val base = seg.startChar
                val trimmedLead = txt.trimStart()
                val startsWithDash = trimmedLead.startsWith("—") ||
                    trimmedLead.startsWith("–") ||
                    trimmedLead.startsWith("―")

                val dashLoopChars = charArrayOf('—', '–', '―')
                fun nextDashTurnState(
                    chunkStart: Int,
                    match: MatchResult,
                    currentDialogue: Boolean
                ): Pair<Int, Boolean> {
                    val dashOffsetInMatch = match.value.indexOfAny(dashLoopChars).coerceAtLeast(0)
                    val dashAbsPos = match.range.first + dashOffsetInMatch
                    if (!currentDialogue) {
                        // Returning from inline narration ("disse ele — e não pare.") back to dialogue:
                        // keep the opening dash with the resumed dialogue turn.
                        return dashAbsPos to true
                    }
                    val beforeEndPunct = txt.substring(chunkStart, match.range.first).trimEnd().lastOrNull()
                    val afterFirstChar = txt.substring(match.range.last + 1).trimStart().firstOrNull()
                    val endsSentence = beforeEndPunct == '.' || beforeEndPunct == '!' || beforeEndPunct == '?' || beforeEndPunct == '…'
                    // If a full sentence ended and a new capitalized speech turn begins after "—", keep it dialogue.
                    return if (endsSentence && afterFirstChar?.isUpperCase() == true) {
                        dashAbsPos to true
                    } else {
                        (match.range.last + 1) to false
                    }
                }

                if (startsWithDash) {
                    val leadShift = txt.length - trimmedLead.length
                    var curPos = leadShift
                    var curIsDialogue = true
                    while (curPos < txt.length) {
                        val nextTurn = internalDashTurnRegex.find(txt, startIndex = curPos + 1)
                        if (nextTurn == null || nextTurn.range.first <= curPos) {
                            emitWithQuoteTracking(
                                segStart = base + curPos,
                                segEnd = seg.endChar,
                                forcedDialogue = if (curIsDialogue) true else null
                            )
                            break
                        } else {
                            emitWithQuoteTracking(
                                segStart = base + curPos,
                                segEnd = base + nextTurn.range.first,
                                forcedDialogue = if (curIsDialogue) true else null
                            )
                            val (nextPos, nextIsDia) = nextDashTurnState(curPos, nextTurn, curIsDialogue)
                            curPos = nextPos
                            curIsDialogue = nextIsDia
                        }
                    }
                    continue
                }

                val inlineDashMatch = midSegmentDashStartRegex.find(txt, startIndex = 1)
                if (inlineDashMatch != null) {
                    val dashAt = inlineDashMatch.range.last
                    emitWithQuoteTracking(base, base + dashAt, forcedDialogue = null)
                    var curPos = dashAt
                    var curIsDialogue = true
                    while (curPos < txt.length) {
                        val nextTurn = internalDashTurnRegex.find(txt, startIndex = curPos + 1)
                        if (nextTurn == null || nextTurn.range.first <= curPos) {
                            emitWithQuoteTracking(
                                segStart = base + curPos,
                                segEnd = seg.endChar,
                                forcedDialogue = if (curIsDialogue) true else null
                            )
                            break
                        } else {
                            emitWithQuoteTracking(
                                segStart = base + curPos,
                                segEnd = base + nextTurn.range.first,
                                forcedDialogue = if (curIsDialogue) true else null
                            )
                            val (nextPos, nextIsDia) = nextDashTurnState(curPos, nextTurn, curIsDialogue)
                            curPos = nextPos
                            curIsDialogue = nextIsDia
                        }
                    }
                    continue
                }

                emitWithQuoteTracking(seg.startChar, seg.endChar, forcedDialogue = null)
            }
            return out
        }

        private val VOWEL_CHARS = setOf(
            'a', 'e', 'i', 'o', 'u', 'y',
            'á', 'à', 'â', 'ã', 'é', 'ê', 'í', 'ó', 'ô', 'õ', 'ú', 'ü',
            'A', 'E', 'I', 'O', 'U', 'Y',
            'Á', 'À', 'Â', 'Ã', 'É', 'Ê', 'Í', 'Ó', 'Ô', 'Õ', 'Ú', 'Ü'
        )

        fun estimateWordSyllableWeight(word: String): Float {
            val clean = word.trim { !it.isLetterOrDigit() }
            if (clean.isEmpty()) return 0.7f
            if (clean.all { it.isDigit() }) {
                return (clean.length * 1.6f).coerceIn(1.2f, 8.0f)
            }
            var clusters = 0
            var prevVowel = false
            for (ch in clean) {
                val isV = ch in VOWEL_CHARS
                if (isV && !prevVowel) clusters++
                prevVowel = isV
            }
            val consonantAdjustment = (clean.length - clusters).coerceAtLeast(0) * 0.14f
            return (clusters.coerceAtLeast(1) + consonantAdjustment).coerceIn(0.9f, 9.0f)
        }

        fun estimateWordEffectiveWeight(word: String): Float {
            val base = estimateWordSyllableWeight(word)
            val strippedQuotes = word.trimEnd('"', '”', '’', '\'', ')', ']', '»')
            val lastCh = strippedQuotes.lastOrNull()
            val pauseWeight = when {
                strippedQuotes.endsWith("...") || strippedQuotes.endsWith("…") -> 1.45f
                lastCh == '.' || lastCh == '!' || lastCh == '?' -> 1.35f
                lastCh == ',' || lastCh == ';' || lastCh == ':' || lastCh == '—' || lastCh == '–' -> 0.75f
                else -> 0.15f
            }
            return base + pauseWeight
        }

        fun estimateSegmentEffectiveWeight(text: String): Float {
            val words = Regex("\\S+").findAll(text).toList()
            if (words.isEmpty()) return 1f
            return words.sumOf { estimateWordEffectiveWeight(it.value).toDouble() }
                .toFloat()
                .coerceAtLeast(1f)
        }

        private val COMBINING_DIACRITICS_REGEX = Regex("\\p{M}+")

        private fun normalizeTokenForBoundaryMatch(raw: String): String {
            if (raw.isBlank()) return ""
            val nfd = Normalizer.normalize(raw, Normalizer.Form.NFD)
            val stripped = COMBINING_DIACRITICS_REGEX.replace(nfd, "")
            val sb = StringBuilder(stripped.length)
            for (ch in stripped) {
                if (ch.isLetterOrDigit()) sb.append(ch.lowercaseChar())
            }
            return sb.toString()
        }

        fun detectFirstSpeechOnsetMs(
            pcmBytes: ByteArray,
            sampleRate: Int = NATIVE_PCM_SAMPLE_RATE
        ): Long {
            val totalSamples = pcmBytes.size / 2
            val windowSamples = ((sampleRate.coerceAtLeast(8000)) * 5) / 1000
            if (windowSamples <= 0 || totalSamples < windowSamples) return 0L
            val numWindows = totalSamples / windowSamples
            for (w in 0 until numWindows) {
                val baseSample = w * windowSamples
                var sumSq = 0.0
                var peak = 0
                for (s in 0 until windowSamples) {
                    val idx = (baseSample + s) * 2
                    val lo = pcmBytes[idx].toInt() and 0xFF
                    val hi = pcmBytes[idx + 1].toInt()
                    val sample = (hi shl 8) or lo
                    val a = abs(sample)
                    if (a > peak) peak = a
                    sumSq += sample.toDouble() * sample.toDouble()
                }
                val rms = sqrt(sumSq / windowSamples)
                if (rms >= 110.0 || peak >= 220) {
                    return ((w * windowSamples) * 1000L) / sampleRate
                }
            }
            return 0L
        }

        internal fun isTtsWhitespaceOrInvisible(ch: Char): Boolean {
            return ch.isWhitespace() ||
                ch == '\u00A0' || ch == '\u2007' || ch == '\u202F' ||
                ch == '\u200B' || ch == '\u200C' || ch == '\u200D' ||
                ch == '\uFEFF' || ch == '\u00AD'
        }

        internal fun isInternalWordConnector(text: String, idx: Int): Boolean {
            if (idx <= 0 || idx + 1 >= text.length) return false
            val ch = text[idx]
            if (ch != '-' && ch != '\'' && ch != '’' && ch != '\u2010' && ch != '\u2011') return false
            return text[idx - 1].isLetterOrDigit() && text[idx + 1].isLetterOrDigit()
        }

        internal data class TtsWordSlice(val range: IntRange, val value: String)

        internal fun isWordSplitDelimiter(ch: Char): Boolean {
            return isTtsWhitespaceOrInvisible(ch) ||
                ch == '(' || ch == ')' || ch == '[' || ch == ']' || ch == '{' || ch == '}' ||
                ch == '—' || ch == '–' || ch == '/' || ch == '\\' || ch == '|' ||
                ch == '«' || ch == '»' || ch == '“' || ch == '”' || ch == '"'
        }

        internal fun findSpeakableWordSlices(text: String, baseOffset: Int = 0): List<TtsWordSlice> {
            if (text.isEmpty()) return emptyList()
            val out = mutableListOf<TtsWordSlice>()
            val n = text.length
            var i = 0
            while (i < n) {
                while (i < n && isWordSplitDelimiter(text[i])) i++
                if (i >= n) break
                val start = i
                while (i < n && !isWordSplitDelimiter(text[i])) i++
                var ws = start
                var we = i
                while (ws < we && !text[ws].isLetterOrDigit()) ws++
                while (we > ws && !text[we - 1].isLetterOrDigit()) we--
                if (we > ws) {
                    val token = text.substring(ws, we)
                    if (token.any { it.isLetterOrDigit() }) {
                        out.add(TtsWordSlice((baseOffset + ws) until (baseOffset + we), token))
                    }
                }
            }
            return out
        }

        /**
         * Guarantees a mapped original span never accidentally expands across multiple
         * unrelated words (e.g. from punctuation or parenthetical normalization).
         */
        internal fun clampToSingleWordIfNeeded(
            segmentText: String,
            origStartRel: Int,
            origEndRelExcl: Int,
            spokenToken: String
        ): Pair<Int, Int> {
            val len = segmentText.length
            if (len == 0) return 0 to 0
            var s = origStartRel.coerceIn(0, len - 1)
            var e = origEndRelExcl.coerceIn(s + 1, len)
            while (s < e && !segmentText[s].isLetterOrDigit()) s++
            while (e > s && !segmentText[e - 1].isLetterOrDigit()) e--
            if (e <= s) return origStartRel.coerceIn(0, len - 1) to origEndRelExcl.coerceIn(origStartRel + 1, len)
            val span = segmentText.substring(s, e)
            val hasMultiWordBreak = span.any { isWordSplitDelimiter(it) }
            if (!hasMultiWordBreak) return s to e
            val normTarget = normalizeTokenForBoundaryMatch(spokenToken)
            val innerSlices = findSpeakableWordSlices(span, baseOffset = s)
            if (innerSlices.isEmpty()) return s to e
            val matched = if (normTarget.isNotEmpty()) {
                innerSlices.firstOrNull { normalizeTokenForBoundaryMatch(it.value) == normTarget }
                    ?: innerSlices.firstOrNull {
                        val nw = normalizeTokenForBoundaryMatch(it.value)
                        nw.length >= 2 && normTarget.length >= 2 && (nw.startsWith(normTarget) || normTarget.startsWith(nw))
                    }
            } else null
            val chosen = matched ?: innerSlices.first()
            return chosen.range.first to (chosen.range.last + 1)
        }

        internal fun findBoundaryTokenSlices(text: String, baseOffset: Int = 0): List<TtsWordSlice> {
            if (text.isEmpty()) return emptyList()
            val out = mutableListOf<TtsWordSlice>()
            val n = text.length
            var i = 0
            while (i < n) {
                while (i < n && isTtsWhitespaceOrInvisible(text[i])) i++
                if (i >= n) break
                val start = i
                while (i < n && !isTtsWhitespaceOrInvisible(text[i])) i++
                val token = text.substring(start, i)
                out.add(TtsWordSlice((baseOffset + start) until (baseOffset + i), token))
            }
            return out
        }

        internal fun mapMsBoundariesToSegmentTimings(
            segment: SegmentRange,
            boundaries: List<MsWordBoundary>,
            leadingTrimmedMs: Long = 0L,
            fallbackTotalMs: Long = 0L,
            spokenMapping: SpokenTextMapping? = null,
            pcmBytes: ByteArray? = null,
            actualAudioDurationMs: Long = 0L,
            anchorToTrimmedOnset: Boolean = false
        ): List<WordTiming> {
            val matchSourceText = if (
                spokenMapping != null &&
                spokenMapping.spokenText.isNotEmpty() &&
                spokenMapping.mapToOriginalStart.size >= spokenMapping.spokenText.length &&
                spokenMapping.mapToOriginalEnd.size >= spokenMapping.spokenText.length
            ) {
                spokenMapping.spokenText
            } else {
                segment.text
            }
            val useSpokenMap = matchSourceText === spokenMapping?.spokenText && spokenMapping != null

            val wordMatches = findBoundaryTokenSlices(matchSourceText)
            if (wordMatches.isEmpty() || boundaries.isEmpty()) return emptyList()

            val cleanBounds = boundaries.mapNotNull { b ->
                val norm = normalizeTokenForBoundaryMatch(b.word)
                if (norm.isEmpty()) null else b to norm
            }
            if (cleanBounds.isEmpty()) return emptyList()

            val firstBoundStartMs = cleanBounds.first().first.startMs
            val lastBoundEndMs = cleanBounds.last().first.endMs
            val actualOnsetMs = if (pcmBytes != null && pcmBytes.size >= 64) {
                detectFirstSpeechOnsetMs(pcmBytes, NATIVE_PCM_SAMPLE_RATE)
            } else {
                -1L
            }
            val effectiveDurationMs = when {
                actualAudioDurationMs > 0L -> actualAudioDurationMs
                pcmBytes != null && pcmBytes.size >= 64 -> ((pcmBytes.size / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE)
                else -> fallbackTotalMs
            }.coerceAtLeast(180L)

            // Edge/Microsoft WordBoundary timestamps are already calibrated to 1.0x real speech cadence.
            // Scaling by trailing PCM duration would stretch/compress every word whenever MP3 has end silence.
            fun adjustBoundaryMs(rawMs: Long): Long {
                val anchored = if (actualOnsetMs >= 0L) {
                    (actualOnsetMs + (rawMs - firstBoundStartMs)).coerceAtLeast(0L)
                } else if (anchorToTrimmedOnset && leadingTrimmedMs > 0L) {
                    (10L + (rawMs - firstBoundStartMs)).coerceAtLeast(0L)
                } else {
                    (rawMs - leadingTrimmedMs).coerceAtLeast(0L)
                }
                return if (actualAudioDurationMs > 0L || (pcmBytes != null && pcmBytes.size >= 64)) {
                    anchored.coerceAtMost(effectiveDurationMs.coerceAtLeast(1L))
                } else {
                    anchored
                }
            }

            val totalMsHint = maxOf(
                effectiveDurationMs,
                adjustBoundaryMs(lastBoundEndMs).coerceAtLeast(180L)
            )
            val wordNorms = wordMatches.map { normalizeTokenForBoundaryMatch(it.value) }
            val matchedStarts = LongArray(wordMatches.size) { -1L }
            val matchedEnds = LongArray(wordMatches.size) { -1L }

            var bCursor = 0
            var wCursor = 0
            while (wCursor < wordMatches.size && bCursor < cleanBounds.size) {
                val wNorm = wordNorms[wCursor]
                if (wNorm.isEmpty()) {
                    wCursor++
                    continue
                }

                val maxLookB = minOf(bCursor + 8, cleanBounds.lastIndex)
                var chosenBStart = -1
                var chosenBEnd = -1

                for (tryB in bCursor..maxLookB) {
                    val (_, bNorm) = cleanBounds[tryB]
                    val exactOrLongContains = bNorm == wNorm ||
                        (minOf(wNorm.length, bNorm.length) >= 4 && (bNorm.contains(wNorm) || wNorm.contains(bNorm)))
                    val cleanSplitPrefix = bNorm.length >= 2 && wNorm.length > bNorm.length && wNorm.startsWith(bNorm)
                    if (exactOrLongContains || cleanSplitPrefix) {
                        var candidateEnd = tryB
                        var assembled = bNorm
                        if (wNorm.length > bNorm.length) {
                            var probe = tryB + 1
                            while (probe < cleanBounds.size && assembled.length < wNorm.length) {
                                val nextNorm = cleanBounds[probe].second
                                if (wNorm.startsWith(assembled + nextNorm)) {
                                    assembled += nextNorm
                                    candidateEnd = probe
                                    probe++
                                } else {
                                    break
                                }
                            }
                        }
                        if (exactOrLongContains || assembled.length * 10 >= wNorm.length * 7) {
                            chosenBStart = tryB
                            chosenBEnd = candidateEnd
                            break
                        }
                    }
                }

                // When TTS expands digits, abbreviations, or symbols (e.g. "1979" -> 5 words, "Dr." -> "Doutor",
                // "%" -> "por cento"), anchor onto the next matching text word up to 12 boundaries ahead so sync never drifts.
                if (chosenBStart < 0 && wCursor + 1 < wordMatches.size) {
                    val anchorWindowEnd = minOf(bCursor + 12, cleanBounds.lastIndex)
                    val nextW = (wCursor + 1..minOf(wCursor + 3, wordMatches.lastIndex))
                        .firstOrNull { wordNorms[it].any { ch -> ch.isLetterOrDigit() } }
                    if (nextW != null) {
                        val nextWNorm = wordNorms[nextW]
                        val anchorB = (bCursor + 1..anchorWindowEnd).firstOrNull { probeB ->
                            val bNorm = cleanBounds[probeB].second
                            bNorm == nextWNorm ||
                                (nextWNorm.length >= 4 && bNorm.length >= 4 &&
                                    (bNorm.contains(nextWNorm) || nextWNorm.contains(bNorm)))
                        }
                        if (anchorB != null && anchorB > bCursor) {
                            chosenBStart = bCursor
                            chosenBEnd = anchorB - 1
                        }
                    }
                }

                if (chosenBStart >= 0) {
                    val rawStart = adjustBoundaryMs(cleanBounds[chosenBStart].first.startMs)
                    val rawEnd = adjustBoundaryMs(cleanBounds[chosenBEnd].first.endMs).coerceAtLeast(rawStart + 45L)
                    matchedStarts[wCursor] = rawStart
                    matchedEnds[wCursor] = rawEnd
                    bCursor = chosenBEnd + 1
                    wCursor++
                    continue
                }

                var matchedAheadWord = -1
                val curBNorm = cleanBounds[bCursor].second
                for (tryW in (wCursor + 1)..minOf(wCursor + 4, wordMatches.lastIndex)) {
                    val aheadNorm = wordNorms[tryW]
                    if (aheadNorm.isNotEmpty() && (
                            aheadNorm == curBNorm ||
                                (aheadNorm.length >= 4 && curBNorm.length >= 4 &&
                                    (aheadNorm.contains(curBNorm) || curBNorm.contains(aheadNorm)))
                            )
                    ) {
                        matchedAheadWord = tryW
                        break
                    }
                }
                if (matchedAheadWord >= 0) {
                    val rawStart = adjustBoundaryMs(cleanBounds[bCursor].first.startMs)
                    val rawEnd = adjustBoundaryMs(cleanBounds[bCursor].first.endMs).coerceAtLeast(rawStart + 45L)
                    matchedStarts[matchedAheadWord] = rawStart
                    matchedEnds[matchedAheadWord] = rawEnd
                    bCursor++
                    wCursor = matchedAheadWord + 1
                } else {
                    matchedStarts[wCursor] = adjustBoundaryMs(cleanBounds[bCursor].first.startMs)
                    matchedEnds[wCursor] = adjustBoundaryMs(cleanBounds[bCursor].first.endMs).coerceAtLeast(matchedStarts[wCursor] + 45L)
                    bCursor++
                    wCursor++
                }
            }

            for (i in wordMatches.indices) {
                if (matchedStarts[i] < 0L) {
                    val prevEnd = (0 until i).lastOrNull { matchedEnds[it] >= 0L }?.let { matchedEnds[it] } ?: 0L
                    val nextIdx = (i + 1 until wordMatches.size).firstOrNull { matchedStarts[it] >= 0L }
                    val nextStart = nextIdx?.let { matchedStarts[it] } ?: totalMsHint
                    val gapCount = ((nextIdx ?: wordMatches.size) - i).coerceAtLeast(1)
                    val slice = ((nextStart - prevEnd).coerceAtLeast(45L)) / gapCount
                    matchedStarts[i] = prevEnd
                    matchedEnds[i] = (prevEnd + slice).coerceAtLeast(prevEnd + 40L)
                }
            }

            val result = ArrayList<WordTiming>(wordMatches.size)
            var prevStart = -1L
            for (i in wordMatches.indices) {
                val m = wordMatches[i]
                val sMs = maxOf(matchedStarts[i], if (prevStart >= 0L) prevStart + 1L else 0L)
                val eMs = maxOf(matchedEnds[i], sMs + 45L)
                prevStart = sMs
                val rawOrigFirst = if (useSpokenMap && spokenMapping != null) {
                    spokenMapping.mapToOriginalStart[m.range.first]
                } else {
                    m.range.first
                }
                val rawOrigLastExclusive = if (useSpokenMap && spokenMapping != null) {
                    spokenMapping.mapToOriginalEnd[m.range.last]
                } else {
                    m.range.last + 1
                }
                val (origFirst, safeOrigEnd) = clampToSingleWordIfNeeded(
                    segment.text,
                    rawOrigFirst,
                    maxOf(rawOrigLastExclusive, rawOrigFirst + 1),
                    m.value
                )
                result.add(
                    WordTiming(
                        startChar = segment.startChar + origFirst,
                        endChar = segment.startChar + safeOrigEnd,
                        segmentStartChar = segment.startChar,
                        segmentEndChar = segment.endChar,
                        startMs = sMs,
                        endMs = eMs
                    )
                )
            }
            return result
        }

        private data class AcousticBurst(val startFrame: Int, val endFrame: Int) {
            val frameCount: Int get() = (endFrame - startFrame).coerceAtLeast(1)
            val startMs: Long get() = startFrame * 10L
            val endMs: Long get() = endFrame * 10L
        }

        internal fun buildAcousticPcmWordTimings(
            segment: SegmentRange,
            pcmBytes: ByteArray,
            sampleRate: Int = NATIVE_PCM_SAMPLE_RATE,
            spokenMapping: SpokenTextMapping? = null
        ): List<WordTiming> {
            val validMap = spokenMapping != null &&
                spokenMapping.spokenText.isNotEmpty() &&
                spokenMapping.mapToOriginalStart.size >= spokenMapping.spokenText.length &&
                spokenMapping.mapToOriginalEnd.size >= spokenMapping.spokenText.length
            val matchText = if (validMap) spokenMapping!!.spokenText else segment.text
            val wordMatches = findSpeakableWordSlices(matchText)
            if (wordMatches.isEmpty()) return emptyList()
            val spokenMap = if (validMap) spokenMapping else null
            val mapLen = spokenMap?.spokenText?.length ?: 0

            fun wordSliceInOriginal(m: TtsWordSlice): IntRange {
                if (spokenMap == null || mapLen == 0) {
                    val (cs, ce) = clampToSingleWordIfNeeded(segment.text, m.range.first, m.range.last + 1, m.value)
                    return cs until maxOf(ce, cs + 1)
                }
                val first = m.range.first.coerceIn(0, mapLen - 1)
                val last = m.range.last.coerceIn(0, mapLen - 1)
                val rawStart = spokenMap.mapToOriginalStart[first]
                val rawEndExcl = spokenMap.mapToOriginalEnd[last].coerceAtLeast(rawStart + 1)
                val (cs, ce) = clampToSingleWordIfNeeded(segment.text, rawStart, rawEndExcl, m.value)
                return cs until maxOf(ce, cs + 1)
            }

            val safeRate = sampleRate.coerceAtLeast(8000)
            val totalSamples = pcmBytes.size / 2
            val totalAudioMs = ((totalSamples * 1000L) / safeRate).coerceAtLeast(180L)

            val frameSamples = (safeRate / 100).coerceAtLeast(80)
            val numFrames = totalSamples / frameSamples
            if (numFrames < 6 || wordMatches.size == 1) {
                val weights = wordMatches.map { estimateWordEffectiveWeight(it.value) }
                val sumW = weights.sum().coerceAtLeast(1f)
                var curMs = 0L
                return wordMatches.mapIndexed { idx, m ->
                    val dur = if (idx == wordMatches.lastIndex) {
                        (totalAudioMs - curMs).coerceAtLeast(45L)
                    } else {
                        ((totalAudioMs * (weights[idx] / sumW))).roundToInt().toLong().coerceAtLeast(45L)
                    }
                    val origRange = wordSliceInOriginal(m)
                    WordTiming(
                        startChar = segment.startChar + origRange.first,
                        endChar = (segment.startChar + origRange.last + 1).coerceAtMost(segment.endChar),
                        segmentStartChar = segment.startChar,
                        segmentEndChar = segment.endChar,
                        startMs = curMs,
                        endMs = curMs + dur
                    ).also { curMs += dur }
                }
            }

            val rms = DoubleArray(numFrames)
            for (f in 0 until numFrames) {
                val baseSample = f * frameSamples
                var sumSq = 0.0
                for (s in 0 until frameSamples) {
                    val idx = (baseSample + s) * 2
                    val lo = pcmBytes[idx].toInt() and 0xFF
                    val hi = pcmBytes[idx + 1].toInt()
                    val sample = (hi shl 8) or lo
                    sumSq += sample.toDouble() * sample.toDouble()
                }
                rms[f] = sqrt(sumSq / frameSamples)
            }

            val sortedRms = rms.copyOf().apply { sort() }
            val floor = sortedRms[(numFrames * 0.15f).toInt().coerceIn(0, numFrames - 1)]
            val peak = sortedRms[(numFrames * 0.95f).toInt().coerceIn(0, numFrames - 1)]
            val threshold = maxOf(floor * 2.4, peak * 0.065, 160.0)

            val isSpeech = BooleanArray(numFrames) { rms[it] >= threshold }

            for (f in 1 until numFrames - 1) {
                if (isSpeech[f] && !isSpeech[f - 1] && !isSpeech[f + 1]) {
                    isSpeech[f] = false
                }
            }
            var fIdx = 0
            while (fIdx < numFrames) {
                if (!isSpeech[fIdx]) {
                    val gapStart = fIdx
                    while (fIdx < numFrames && !isSpeech[fIdx]) fIdx++
                    val gapLen = fIdx - gapStart
                    // Bridge short voiceless stop closures (/p/, /t/, /k/ ~40-60ms) so single words
                    // are not split into false bursts and mistaken for clause pauses.
                    if (gapStart > 0 && fIdx < numFrames && gapLen <= 6) {
                        for (k in gapStart until fIdx) isSpeech[k] = true
                    }
                } else {
                    fIdx++
                }
            }

            val bursts = mutableListOf<AcousticBurst>()
            var bScan = 0
            while (bScan < numFrames) {
                if (isSpeech[bScan]) {
                    val bStart = bScan
                    while (bScan < numFrames && isSpeech[bScan]) bScan++
                    bursts.add(AcousticBurst(bStart, bScan))
                } else {
                    bScan++
                }
            }

            if (bursts.isEmpty()) {
                val weights = wordMatches.map { estimateWordEffectiveWeight(it.value) }
                val sumW = weights.sum().coerceAtLeast(1f)
                var curMs = 0L
                return wordMatches.mapIndexed { idx, m ->
                    val dur = if (idx == wordMatches.lastIndex) {
                        (totalAudioMs - curMs).coerceAtLeast(45L)
                    } else {
                        ((totalAudioMs * (weights[idx] / sumW))).roundToInt().toLong().coerceAtLeast(45L)
                    }
                    val origRange = wordSliceInOriginal(m)
                    WordTiming(
                        startChar = segment.startChar + origRange.first,
                        endChar = (segment.startChar + origRange.last + 1).coerceAtMost(segment.endChar),
                        segmentStartChar = segment.startChar,
                        segmentEndChar = segment.endChar,
                        startMs = curMs,
                        endMs = curMs + dur
                    ).also { curMs += dur }
                }
            }

            data class InternalPause(val burstAfterIdx: Int, val gapFrames: Int)
            val majorPauses = (0 until bursts.lastIndex).mapNotNull { i ->
                val gap = bursts[i + 1].startFrame - bursts[i].endFrame
                if (gap >= 9) InternalPause(i + 1, gap) else null
            }

            // Distinguish strong sentence breaks from soft comma/dash pauses and ignore single
            // PDF line-wrap '\n' characters (only blank lines with 2+ newlines imply a pause).
            data class TextPauseCue(val wordIdx: Int, val isStrong: Boolean)
            val pauseCues = mutableListOf<TextPauseCue>()
            for (idx in 0 until wordMatches.lastIndex) {
                val gapStart = (wordMatches[idx].range.last + 1).coerceIn(0, matchText.length)
                val gapEnd = wordMatches[idx + 1].range.first.coerceIn(gapStart, matchText.length)
                if (gapEnd <= gapStart) continue
                var hasStrong = false
                var hasSoft = false
                var newlineCount = 0
                for (cIdx in gapStart until gapEnd) {
                    when (matchText[cIdx]) {
                        '.', '!', '?', '…', ';', ':' -> hasStrong = true
                        ',', '—', '–' -> hasSoft = true
                        '\n' -> newlineCount++
                    }
                }
                if (newlineCount >= 2) hasStrong = true
                if (hasStrong || hasSoft) {
                    pauseCues.add(TextPauseCue(idx, isStrong = hasStrong))
                }
            }

            val wordWeights = DoubleArray(wordMatches.size) { idx ->
                val raw = wordMatches[idx].value
                if (raw.none { it.isLetterOrDigit() }) 0.08
                else estimateWordSyllableWeight(raw).toDouble()
            }

            val resultStartMs = LongArray(wordMatches.size)
            val resultEndMs = LongArray(wordMatches.size)

            fun mapRangeAcrossBurstSublist(
                wordStartIdx: Int,
                wordEndIdxInclusive: Int,
                burstStartIdx: Int,
                burstEndIdxInclusive: Int
            ) {
                if (wordStartIdx > wordEndIdxInclusive) return
                val subBursts = bursts.subList(burstStartIdx, burstEndIdxInclusive + 1)
                val totalVoicedFrames = subBursts.sumOf { it.frameCount }.coerceAtLeast(1)

                fun frameOffsetToMs(voicedPos: Double): Long {
                    val clamped = voicedPos.coerceIn(0.0, totalVoicedFrames.toDouble())
                    var acc = 0.0
                    for (b in subBursts) {
                        val nextAcc = acc + b.frameCount
                        if (clamped <= nextAcc || b === subBursts.last()) {
                            val local = (clamped - acc).coerceIn(0.0, b.frameCount.toDouble())
                            return b.startMs + (local * 10.0).roundToInt().toLong()
                        }
                        acc = nextAcc
                    }
                    return subBursts.last().endMs
                }

                var subWeightSum = 0.0
                for (w in wordStartIdx..wordEndIdxInclusive) subWeightSum += wordWeights[w]
                subWeightSum = subWeightSum.coerceAtLeast(0.1)

                var cumW = 0.0
                for (w in wordStartIdx..wordEndIdxInclusive) {
                    val sFrac = cumW / subWeightSum
                    cumW += wordWeights[w]
                    val eFrac = cumW / subWeightSum
                    val sMs = frameOffsetToMs(sFrac * totalVoicedFrames)
                    val eMs = maxOf(sMs + 45L, frameOffsetToMs(eFrac * totalVoicedFrames))
                    resultStartMs[w] = sMs
                    resultEndMs[w] = eMs
                }
            }

            val totalWeight = wordWeights.sum().coerceAtLeast(0.1)
            val totalVoiced = bursts.sumOf { it.frameCount }.coerceAtLeast(1)

            val matchedBreaks = mutableListOf<Pair<Int, Int>>()
            if (pauseCues.isNotEmpty() && majorPauses.isNotEmpty()) {
                val burstCumVoiced = DoubleArray(bursts.size)
                var bv = 0.0
                for (i in bursts.indices) {
                    bv += bursts[i].frameCount
                    burstCumVoiced[i] = bv / totalVoiced
                }
                val cueFracs = DoubleArray(pauseCues.size)
                val cumWordW = DoubleArray(wordMatches.size)
                var ww = 0.0
                for (i in wordMatches.indices) {
                    ww += wordWeights[i]
                    cumWordW[i] = ww / totalWeight
                }
                for (c in pauseCues.indices) {
                    cueFracs[c] = cumWordW[pauseCues[c].wordIdx]
                }
                val maxGapFrames = majorPauses.maxOf { it.gapFrames }.coerceAtLeast(1).toDouble()
                val cCount = pauseCues.size
                val pCount = majorPauses.size
                val maxDiff = 0.22

                // Monotonic weighted DP so a fast comma without a real pause never steals a
                // distant sentence pause and throws off subsequent words.
                val dpScore = Array(cCount + 1) { DoubleArray(pCount + 1) }
                val dpTake = Array(cCount + 1) { BooleanArray(pCount + 1) }
                val dpPrevC = Array(cCount + 1) { IntArray(pCount + 1) { -1 } }
                val dpPrevP = Array(cCount + 1) { IntArray(pCount + 1) { -1 } }

                for (ci in 1..cCount) {
                    val cue = pauseCues[ci - 1]
                    val targetFrac = cueFracs[ci - 1]
                    for (pi in 1..pCount) {
                        // Skip cue
                        var best = dpScore[ci - 1][pi]
                        var bestTake = false
                        var prevC = ci - 1
                        var prevP = pi
                        // Skip acoustic pause
                        if (dpScore[ci][pi - 1] > best) {
                            best = dpScore[ci][pi - 1]
                            bestTake = false
                            prevC = ci
                            prevP = pi - 1
                        }
                        // Match cue[ci - 1] with majorPauses[pi - 1]
                        val pause = majorPauses[pi - 1]
                        val lastBurstBefore = pause.burstAfterIdx - 1
                        val diff = abs(burstCumVoiced[lastBurstBefore] - targetFrac)
                        if (diff <= maxDiff) {
                            val durNorm = (pause.gapFrames.toDouble() / maxGapFrames).coerceIn(0.0, 1.0)
                            val baseBonus = if (cue.isStrong) 1.35 + durNorm * 0.65 else 0.90 + (1.0 - abs(durNorm - 0.5)) * 0.25
                            val pairReward = baseBonus - (diff * 3.8)
                            if (pairReward > 0.0) {
                                val cand = dpScore[ci - 1][pi - 1] + pairReward
                                if (cand > best) {
                                    best = cand
                                    bestTake = true
                                    prevC = ci - 1
                                    prevP = pi - 1
                                }
                            }
                        }
                        dpScore[ci][pi] = best
                        dpTake[ci][pi] = bestTake
                        dpPrevC[ci][pi] = prevC
                        dpPrevP[ci][pi] = prevP
                    }
                }

                var rc = cCount
                var rp = pCount
                val rev = mutableListOf<Pair<Int, Int>>()
                while (rc > 0 && rp > 0) {
                    if (dpTake[rc][rp]) {
                        rev.add(pauseCues[rc - 1].wordIdx to (majorPauses[rp - 1].burstAfterIdx - 1))
                    }
                    val nc = dpPrevC[rc][rp]
                    val np = dpPrevP[rc][rp]
                    rc = nc
                    rp = np
                }
                rev.reverse()
                matchedBreaks.addAll(rev)
            }

            if (matchedBreaks.isEmpty()) {
                mapRangeAcrossBurstSublist(0, wordMatches.lastIndex, 0, bursts.lastIndex)
            } else {
                var curWord = 0
                var curBurst = 0
                for ((clauseEndWord, clauseEndBurst) in matchedBreaks) {
                    if (clauseEndWord >= curWord && clauseEndBurst >= curBurst) {
                        mapRangeAcrossBurstSublist(curWord, clauseEndWord, curBurst, clauseEndBurst)
                        curWord = clauseEndWord + 1
                        curBurst = (clauseEndBurst + 1).coerceAtMost(bursts.lastIndex)
                    }
                }
                if (curWord <= wordMatches.lastIndex) {
                    mapRangeAcrossBurstSublist(curWord, wordMatches.lastIndex, curBurst, bursts.lastIndex)
                }
            }

            val output = ArrayList<WordTiming>(wordMatches.size)
            var prevStart = -1L
            for (i in wordMatches.indices) {
                val m = wordMatches[i]
                val sMs = maxOf(resultStartMs[i], if (prevStart >= 0L) prevStart + 1L else 0L)
                val eMs = maxOf(resultEndMs[i], sMs + 45L)
                prevStart = sMs
                val origRange = wordSliceInOriginal(m)
                output.add(
                    WordTiming(
                        startChar = segment.startChar + origRange.first,
                        endChar = (segment.startChar + origRange.last + 1).coerceAtMost(segment.endChar),
                        segmentStartChar = segment.startChar,
                        segmentEndChar = segment.endChar,
                        startMs = sMs,
                        endMs = eMs
                    )
                )
            }
            return output
        }

        @Volatile
        private var instance: TtsAudiobookManager? = null

        fun getInstance(context: Context): TtsAudiobookManager =
            instance ?: synchronized(this) {
                instance ?: TtsAudiobookManager(context.applicationContext).also { instance = it }
            }
    }
}

internal fun shouldTreatPcmStreamAsCompleted(
    hadError: Boolean,
    writtenPcmBytes: Long
): Boolean = !hadError && writtenPcmBytes >= 64L

internal fun isSuspiciousSilentTtsCompletion(
    hadRangeStart: Boolean,
    textLength: Int,
    hasSpeakable: Boolean,
    elapsedMs: Long
): Boolean {
    if (hadRangeStart) return false
    if (!hasSpeakable || textLength < 14) return false
    return elapsedMs in 0L..120L
}

