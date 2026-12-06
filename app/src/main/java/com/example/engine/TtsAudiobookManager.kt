package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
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
import com.exemplo.edgetts.native.EdgeTtsNative
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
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
    val availableMsVoices: List<MsNeuralVoice> = emptyList(),
    val isMsVoicesLoading: Boolean = false,
    val msNarrationVoiceShortName: String = "pt-BR-FranciscaNeural",
    val msDialogueVoiceShortName: String = "pt-BR-AntonioNeural",
    val isDialogueVoiceEnabled: Boolean = false,
    val androidDialogueVoiceName: String? = null,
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

private data class SpokenTextMapping(
    val spokenText: String,
    val mapToOriginalStart: IntArray,
    val mapToOriginalEnd: IntArray
)

class TtsAudiobookManager(context: Context) {

    private val context: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val msClient = MicrosoftTtsClient(this.context)
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var activeNativeRequestId: String? = null
    private var tickerJob: Job? = null
    private var fallbackWordJob: Job? = null
    private var rangeSyncJob: Job? = null
    private var msPlaybackJob: Job? = null
    private var sleepTimerJob: Job? = null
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
    @Volatile private var msNarrationVoice: String = "pt-BR-FranciscaNeural"
    @Volatile private var msDialogueVoice: String = "pt-BR-AntonioNeural"
    @Volatile private var dialogueVoiceEnabled: Boolean = false
    @Volatile private var androidNarrationVoiceName: String? = null
    @Volatile private var androidDialogueVoiceName: String? = null

    @Volatile
    private var readFiguresAndTables: Boolean = true
    @Volatile
    private var engineSupportsRangeStart: Boolean = false
    @Volatile
    private var observedSyllablesPerSec: Float = 5.4f
    @Volatile
    private var playbackGeneration: Long = 0L
    private val utteranceStartTimes = ConcurrentHashMap<String, Long>()
    private val utteranceSegments = ConcurrentHashMap<String, SegmentRange>()
    private val utteranceMappings = ConcurrentHashMap<String, SpokenTextMapping>()
    private val queuedLiveUtterances = ConcurrentHashMap.newKeySet<String>()
    private val prefetchedMsSegments = ConcurrentHashMap<String, MsSynthesisResult>()
    private val nativePrefetchJobs = ConcurrentHashMap<String, Deferred<ByteArray?>>()

    private var notesQueue: List<NoteAudioItem> = emptyList()

    private var notificationEnabled: Boolean = true
    private var currentBookTitle: String = "GlowReader"
    private var currentChapterTitle: String = ""

    private val _state = MutableStateFlow(
        AudioPlaybackUiState(availableMsVoices = msClient.loadCachedOrDefaultVoices())
    )
    val state: StateFlow<AudioPlaybackUiState> = _state.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerUiState())
    val sleepTimerState: StateFlow<SleepTimerUiState> = _sleepTimerState.asStateFlow()

    private val _notesAudioState = MutableStateFlow(NotesAudioUiState())
    val notesAudioState: StateFlow<NotesAudioUiState> = _notesAudioState.asStateFlow()

    init {
        initEngine(enginePackage = null)
        refreshMicrosoftVoices(silent = true)
    }

    private fun clearNativePrefetchCache() {
        nativePrefetchJobs.values.forEach { runCatching { it.cancel() } }
        nativePrefetchJobs.clear()
    }

    private fun nativePrefetchKey(chapterId: String, segmentIndex: Int): String =
        "${chapterId}_${segmentIndex}_${_state.value.speechRate}_${_state.value.pitch}_$msNarrationVoice:$msDialogueVoice"

    private fun prefetchNativePcmSegment(chapterId: String, segmentIndex: Int) {
        if (!useMicrosoftOnline || isBilingualActive || !EdgeTtsNative.isAvailable()) return
        val segment = currentSegments.getOrNull(segmentIndex) ?: return
        val key = nativePrefetchKey(chapterId, segmentIndex)
        if (nativePrefetchJobs.containsKey(key)) return

        // Keep cache bounded so only near-future segments reside in RAM
        if (nativePrefetchJobs.size > 4) {
            val keysToDrop = nativePrefetchJobs.keys.filter { it != key }.take(nativePrefetchJobs.size - 2)
            keysToDrop.forEach { k ->
                nativePrefetchJobs.remove(k)?.let { runCatching { it.cancel() } }
            }
        }

        val voice = resolveMsVoiceForSegment(segment)
        val rateStr = formatRateOffset(_state.value.speechRate)
        val pitchStr = formatPitchOffset(_state.value.pitch)
        val spokenText = applyPronunciationRules(segment.text, pronunciationRules).spokenText

        val deferred = scope.async(Dispatchers.IO) {
            val reqId = "glowtts_pre_${segmentIndex}_${UUID.randomUUID()}"
            val beginErr = EdgeTtsNative.nativeBeginSynthesis(
                requestId = reqId,
                text = spokenText,
                voice = voice,
                rate = rateStr,
                volume = "+0%",
                pitch = pitchStr
            )
            if (!beginErr.isNullOrBlank()) {
                runCatching { EdgeTtsNative.nativeStop(reqId) }
                return@async null
            }
            val out = ByteArrayOutputStream()
            var failed = false
            try {
                while (isActive) {
                    val chunk = EdgeTtsNative.nativeReadPcmChunk(reqId, NATIVE_PCM_CHUNK_BYTES)
                    if (chunk == null) {
                        val nativeErr = EdgeTtsNative.nativeGetLastError(reqId)
                        if (!nativeErr.isNullOrBlank()) failed = true
                        break
                    }
                    if (chunk.isNotEmpty()) out.write(chunk)
                }
            } finally {
                runCatching { EdgeTtsNative.nativeStop(reqId) }
            }
            if (failed || out.size() < 4) null else trimNativePcmSilence(out.toByteArray())
        }
        nativePrefetchJobs[key] = deferred
    }

    private fun trimNativePcmSilence(pcmBytes: ByteArray): ByteArray {
        val sampleCount = pcmBytes.size / 2
        if (sampleCount < 960) return pcmBytes
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        var peak = 0
        for (i in 0 until sampleCount step 4) {
            val amp = kotlin.math.abs(bb.getShort(i * 2).toInt())
            if (amp > peak) peak = amp
        }
        if (peak < 150) return pcmBytes
        val threshold = (peak * 0.035f).toInt().coerceIn(110, 520)

        var firstActive = 0
        while (firstActive < sampleCount && kotlin.math.abs(bb.getShort(firstActive * 2).toInt()) < threshold) {
            firstActive++
        }
        var lastActive = sampleCount - 1
        while (lastActive > firstActive && kotlin.math.abs(bb.getShort(lastActive * 2).toInt()) < threshold) {
            lastActive--
        }

        // Preserve slight natural breath (~18ms lead, ~65ms tail at 48kHz)
        val leadSamples = (NATIVE_PCM_SAMPLE_RATE * 18) / 1000
        val tailSamples = (NATIVE_PCM_SAMPLE_RATE * 65) / 1000
        val startSample = (firstActive - leadSamples).coerceAtLeast(0)
        val endSample = (lastActive + tailSamples).coerceAtMost(sampleCount)
        if (endSample <= startSample + 32) return pcmBytes
        return pcmBytes.copyOfRange(startSample * 2, endSample * 2)
    }

    private fun detectActivePcmWindowMs(pcmBytes: ByteArray): Pair<Long, Long> {
        val sampleCount = pcmBytes.size / 2
        val totalMs = ((sampleCount.toLong() * 1000L) / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(100L)
        if (sampleCount < NATIVE_PCM_SAMPLE_RATE / 50) return 0L to totalMs
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        val bucketSamples = (NATIVE_PCM_SAMPLE_RATE / 100).coerceAtLeast(64)
        val numBuckets = (sampleCount + bucketSamples - 1) / bucketSamples
        val bucketPeaks = IntArray(numBuckets)
        var maxPeak = 0
        for (b in 0 until numBuckets) {
            val s = b * bucketSamples
            val e = (s + bucketSamples).coerceAtMost(sampleCount)
            var p = 0
            for (i in s until e) {
                val v = kotlin.math.abs(bb.getShort(i * 2).toInt())
                if (v > p) p = v
            }
            bucketPeaks[b] = p
            if (p > maxPeak) maxPeak = p
        }
        if (maxPeak < 120) return 0L to totalMs
        val thresh = (maxPeak * 0.045f).toInt().coerceIn(120, 750)
        var firstB = 0
        while (firstB < numBuckets && bucketPeaks[firstB] < thresh) firstB++
        var lastB = numBuckets - 1
        while (lastB > firstB && bucketPeaks[lastB] < thresh) lastB--
        val sMs = ((firstB * 10L) - 10L).coerceIn(0L, (totalMs - 80L).coerceAtLeast(0L))
        val eMs = (((lastB + 1) * 10L) + 15L).coerceIn((sMs + 80L).coerceAtMost(totalMs), totalMs)
        return sMs to eMs
    }

    private fun stopNativeAudioTrackAndSession() {
        val reqId = activeNativeRequestId
        activeNativeRequestId = null
        if (!reqId.isNullOrBlank() && EdgeTtsNative.isAvailable()) {
            runCatching { EdgeTtsNative.nativeStop(reqId) }
        }
        val track = audioTrack
        audioTrack = null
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
        val bufferSize = (minBuf * 2).coerceAtLeast(sampleRate * 2)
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
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!EdgeTtsNative.isAvailable()) {
            return@withContext Result.failure(
                IllegalStateException(NATIVE_LIBRARY_UNAVAILABLE_MSG)
            )
        }
        val requestId = "glowtts_dl_${segment.index}_${UUID.randomUUID()}"
        val rateStr = formatRateOffset(speechRate)
        val pitchStr = formatPitchOffset(pitch)
        val beginErr = EdgeTtsNative.nativeBeginSynthesis(
            requestId = requestId,
            text = spokenText,
            voice = voice,
            rate = rateStr,
            volume = "+0%",
            pitch = pitchStr
        )
        if (!beginErr.isNullOrBlank()) {
            runCatching { EdgeTtsNative.nativeStop(requestId) }
            return@withContext Result.failure(IllegalStateException(beginErr))
        }

        val pcmBuffer = ByteArrayOutputStream()
        var streamError: String? = null
        try {
            while (isActive) {
                val chunk = EdgeTtsNative.nativeReadPcmChunk(requestId, NATIVE_PCM_CHUNK_BYTES)
                if (chunk == null) {
                    val nativeErr = EdgeTtsNative.nativeGetLastError(requestId)
                    if (!nativeErr.isNullOrBlank()) {
                        streamError = nativeErr
                    }
                    break
                }
                if (chunk.isNotEmpty()) {
                    pcmBuffer.write(chunk)
                }
            }
        } finally {
            runCatching { EdgeTtsNative.nativeStop(requestId) }
        }

        if (!streamError.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException(streamError))
        }

        val pcmBytes = pcmBuffer.toByteArray()
        if (pcmBytes.size < 2) {
            return@withContext Result.failure(
                IllegalStateException("Áudio vazio retornado pelo Rust Native no segmento ${segment.index + 1}.")
            )
        }

        writePcm16MonoWavFile(
            pcmBytes = pcmBytes,
            sampleRate = NATIVE_PCM_SAMPLE_RATE,
            dest = outWavFile
        )
        Result.success(Unit)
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
        bb.putShort(20, 1) // PCM
        bb.putShort(22, 1) // Mono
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

    fun updatePronunciationRules(rules: List<PronunciationRule>) {
        pronunciationRules = rules
    }

    fun setEngineSource(microsoftOnline: Boolean) {
        if (useMicrosoftOnline != microsoftOnline) {
            pausePlayback()
            useMicrosoftOnline = microsoftOnline
            prefetchedMsSegments.clear()
            _state.update {
                it.copy(
                    isMicrosoftOnlineMode = microsoftOnline,
                    statusMessage = if (microsoftOnline) "Rust Native TTS ativo." else null
                )
            }
            if (microsoftOnline && _state.value.availableMsVoices.size <= MicrosoftTtsClient.DEFAULT_NEURAL_VOICES.size) {
                refreshMicrosoftVoices(silent = true)
            }
        }
    }

    fun setMicrosoftVoices(narrationShortName: String, dialogueShortName: String) {
        val safeNar = narrationShortName.trim().ifBlank { "pt-BR-FranciscaNeural" }
        val safeDia = dialogueShortName.trim().ifBlank { "pt-BR-AntonioNeural" }
        if (msNarrationVoice != safeNar || msDialogueVoice != safeDia) {
            msNarrationVoice = safeNar
            msDialogueVoice = safeDia
            prefetchedMsSegments.clear()
            _state.update {
                it.copy(
                    msNarrationVoiceShortName = safeNar,
                    msDialogueVoiceShortName = safeDia
                )
            }
        }
    }

    fun setDialogueVoiceConfig(enabled: Boolean, androidDialogueVoice: String?) {
        dialogueVoiceEnabled = enabled
        androidDialogueVoiceName = androidDialogueVoice?.trim()?.ifBlank { null }
        prefetchedMsSegments.clear()
        _state.update {
            it.copy(
                isDialogueVoiceEnabled = enabled,
                androidDialogueVoiceName = androidDialogueVoiceName
            )
        }
        if (currentText.isNotBlank()) {
            currentSegments = segmentText(
                currentText,
                if (readFiguresAndTables) emptyList() else currentExcludedMediaRanges,
                detectDialogue = true
            )
            _state.update { it.copy(totalSegments = currentSegments.size) }
        }
    }

    fun refreshMicrosoftVoices(silent: Boolean = false) {
        scope.launch {
            _state.update { it.copy(isMsVoicesLoading = true) }
            val result = msClient.fetchAllVoices()
            result.onSuccess { voices ->
                _state.update {
                    it.copy(
                        isMsVoicesLoading = false,
                        availableMsVoices = voices,
                        statusMessage = if (silent) it.statusMessage else "${voices.size} vozes Rust Native carregadas."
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
        if (dialogueVoiceEnabled && segment.isDialogue) msDialogueVoice else msNarrationVoice

    private fun applyAndroidVoiceForRole(engine: TextToSpeech, isDialogue: Boolean) {
        val targetName = if (dialogueVoiceEnabled && isDialogue && !androidDialogueVoiceName.isNullOrBlank()) {
            androidDialogueVoiceName
        } else {
            androidNarrationVoiceName ?: _state.value.activeVoiceName
        }
        if (!targetName.isNullOrBlank() && runCatching { engine.voice?.name }.getOrNull() != targetName) {
            runCatching {
                engine.voices?.firstOrNull { it?.name == targetName }?.let { engine.voice = it }
            }
        }
    }

    fun setReadFiguresAndTables(enabled: Boolean) {
        readFiguresAndTables = enabled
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
        val safeText = rawSpokenText.trim().take(maxLen)
        if (safeText.isEmpty()) return false
        return runCatching {
            engine.speak(safeText, queueMode, params, utteranceId) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
    }

    fun speakPreviewText(
        rawText: String,
        overrideMsVoice: String? = null,
        overrideAndroidVoice: String? = null
    ) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        if (_state.value.isPlaying) pausePlayback()
        if (_notesAudioState.value.isPlaying) pauseNotesAudio()
        val spoken = applyPronunciationRules(clean, pronunciationRules).spokenText

        if (useMicrosoftOnline || overrideMsVoice != null) {
            val voiceToUse = overrideMsVoice ?: msNarrationVoice
            msPlaybackJob?.cancel()
            playbackGeneration++
            val gen = playbackGeneration
            requestAudioFocus()
            msPlaybackJob = scope.launch {
                val previewWav = File(audioDir, "preview_${System.nanoTime()}.wav")
                val dummySeg = SegmentRange(0, 0, clean.length, clean, isDialogue = false)
                val res = synthesizeSegmentViaRustNativeToWav(
                    segment = dummySeg,
                    spokenText = spoken,
                    voice = voiceToUse,
                    speechRate = _state.value.speechRate,
                    pitch = _state.value.pitch,
                    outWavFile = previewWav
                )
                if (gen != playbackGeneration) {
                    previewWav.delete()
                    return@launch
                }
                res.onSuccess {
                    runCatching { mediaPlayer?.release() }
                    val mp = runCatching {
                        MediaPlayer().apply {
                            setAudioAttributes(speechAudioAttributes)
                            setDataSource(previewWav.absolutePath)
                            prepare()
                            setOnCompletionListener {
                                previewWav.delete()
                                runCatching { release() }
                            }
                            setOnErrorListener { _, what, extra ->
                                previewWav.delete()
                                val msg = "Erro ao reproduzir prévia Rust Native ($what/$extra)."
                                _state.update { it.copy(statusMessage = msg) }
                                onStatusError?.invoke(msg)
                                runCatching { release() }
                                true
                            }
                            start()
                        }
                    }.getOrNull()
                    mediaPlayer = mp
                    if (mp == null) {
                        previewWav.delete()
                        val msg = "Não foi possível reproduzir prévia da voz Rust Native."
                        _state.update { it.copy(statusMessage = msg) }
                        onStatusError?.invoke(msg)
                    }
                }.onFailure { err ->
                    previewWav.delete()
                    val msg = err.localizedMessage ?: "Falha na prévia Rust Native."
                    _state.update { it.copy(statusMessage = msg) }
                    onStatusError?.invoke(msg)
                }
            }
            return
        }

        val engine = tts ?: return
        if (!overrideAndroidVoice.isNullOrBlank()) {
            runCatching { engine.voices?.firstOrNull { it?.name == overrideAndroidVoice }?.let { engine.voice = it } }
        } else {
            applyAndroidVoiceForRole(engine, isDialogue = false)
        }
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
        stopNativeAudioTrackAndSession()
        playbackGeneration++
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        rangeSyncJob?.cancel()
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

        if (useMicrosoftOnline) {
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
        val engine = tts ?: return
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
        if (_notesAudioState.value.isPlaying) {
            tts?.stop()
        }
        notesQueue = emptyList()
        _notesAudioState.value = NotesAudioUiState()
        syncNotificationState()
        if (!_state.value.isPlaying) abandonAudioFocus()
    }

    fun initEngine(enginePackage: String?, preferredVoiceName: String? = null) {
        runCatching { stopAllPlayback() }
        runCatching { tts?.shutdown() }
        tts = null
        engineSupportsRangeStart = false

        val listener = TextToSpeech.OnInitListener { status ->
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

                    val currentPkg = enginePackage ?: defaultPkg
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

                    if (!preferredVoiceName.isNullOrBlank()) {
                        androidNarrationVoiceName = preferredVoiceName
                        runCatching {
                            engine.voices?.firstOrNull { it?.name == preferredVoiceName }?.let { engine.voice = it }
                        }
                    }

                    runCatching { engine.setSpeechRate(_state.value.speechRate) }
                    runCatching { engine.setPitch(_state.value.pitch) }
                    runCatching { attachUtteranceListener(engine) }
                    val resolvedVoiceName = androidNarrationVoiceName ?: runCatching { engine.voice?.name }.getOrNull()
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
                }.onFailure { err ->
                    Log.e(TAG, "TTS post-init configuration error", err)
                    _state.update {
                        it.copy(
                            isReady = false,
                            statusMessage = "Motor de voz indisponível neste dispositivo."
                        )
                    }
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

        tts = runCatching {
            if (enginePackage.isNullOrBlank()) {
                TextToSpeech(context.applicationContext, listener)
            } else {
                TextToSpeech(context.applicationContext, listener, enginePackage)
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
    }

    fun selectVoice(voiceName: String) {
        val engine = tts ?: return
        val voice = engine.voices?.firstOrNull { it.name == voiceName } ?: return
        androidNarrationVoiceName = voice.name
        engine.voice = voice
        _state.update { it.copy(activeVoiceName = voice.name) }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.5f)
        tts?.setSpeechRate(clamped)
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
        val clamped = pitch.coerceIn(0.6f, 1.6f)
        tts?.setPitch(clamped)
        prefetchedMsSegments.clear()
        _state.update { it.copy(pitch = clamped) }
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
        val current = _state.value

        if (!forceStart && current.isPlaying && current.activeChapterId == chapterId && !isBilingualActive) {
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

        if (!offlineAudioPath.isNullOrBlank() && File(offlineAudioPath).exists()) {
            val timings = decodeWordTimings(wordTimingsJson).ifEmpty {
                buildEstimatedWordTimings(chapterText, estimateWavDurationMs(File(offlineAudioPath)))
            }
            playOfflineAudio(chapterId, offlineAudioPath, timings, startCharOffset)
        } else {
            val segIdx = currentSegments.indexOfFirst { startCharOffset in it.startChar..it.endChar }
                .takeIf { it >= 0 }
                ?: currentSegments.indexOfFirst { it.startChar >= startCharOffset }.takeIf { it >= 0 }
                ?: 0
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

    private fun pausePlaybackInternal(abandonFocus: Boolean) {
        playbackGeneration++
        msPlaybackJob?.cancel()
        rangeSyncJob?.cancel()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        clearNativePrefetchCache()
        stopNativeAudioTrackAndSession()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()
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
        playbackGeneration++
        msPlaybackJob?.cancel()
        pausedByTransientFocusLoss = false
        rangeSyncJob?.cancel()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        clearNativePrefetchCache()
        stopNativeAudioTrackAndSession()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()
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
        val usingRustNative = useMicrosoftOnline
        val engine = tts
        if (!usingRustNative && engine == null) {
            return@withContext Result.failure(IllegalStateException("Motor TTS não inicializado."))
        }
        if (usingRustNative && !EdgeTtsNative.isAvailable() && engine == null) {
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
                    statusMessage = if (usingRustNative) {
                        "Gerando audiolivro com destaque via Rust Native..."
                    } else {
                        "Sintetizando audiolivro offline com destaque..."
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

                if (usingRustNative && EdgeTtsNative.isAvailable()) {
                    val voiceName = resolveMsVoiceForSegment(segment)
                    val rustRes = synthesizeSegmentViaRustNativeToWav(
                        segment = segment,
                        spokenText = spokenMapping.spokenText,
                        voice = voiceName,
                        speechRate = activeRate,
                        pitch = activePitch,
                        outWavFile = partFile
                    )
                    if (rustRes.isFailure || !partFile.exists()) {
                        val rustErr = rustRes.exceptionOrNull()?.localizedMessage ?: "Falha no Rust Native."
                        if (engine != null) {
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
                val speechWindow = AudioExportEngine.detectActiveSpeechWindowMs(partFile)
                    ?: (0L to segDurationMs)
                val activeStartMs = cumulativeMs + speechWindow.first
                val activeDurationMs = (speechWindow.second - speechWindow.first).coerceAtLeast(180L)
                capturedTimings.addAll(
                    buildSegmentWordTimings(
                        segment = segment,
                        segmentStartMs = activeStartMs,
                        segmentDurationMs = activeDurationMs
                    )
                )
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
        bypassMicrosoft: Boolean = false
    ) {
        if (useMicrosoftOnline && !isBilingualActive && !bypassMicrosoft) {
            playNativeRustSegment(chapterId, segmentIndex)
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
        val segment = currentSegments.getOrNull(segmentIndex) ?: run {
            _state.update { it.copy(isPlaying = false) }
            return
        }

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopNativeAudioTrackAndSession()
        playbackGeneration++
        val gen = playbackGeneration
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        rangeSyncJob?.cancel()
        queuedLiveUtterances.clear()
        utteranceStartTimes.clear()
        utteranceSegments.clear()
        utteranceMappings.clear()

        applyAndroidVoiceForRole(engine, segment.isDialogue)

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
                activeWordRange = findFirstWordInSegment(segment),
                activeSegmentIsDialogue = segment.isDialogue,
                statusMessage = null
            )
        }

        val mapping = applyPronunciationRules(segment.text, pronunciationRules)
        activeSpokenSegmentIndex = segmentIndex
        activeSpokenMapping = mapping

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
        trackBaseFrames: Long = 0L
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
            if (!prevReq.isNullOrBlank() && EdgeTtsNative.isAvailable()) {
                runCatching { EdgeTtsNative.nativeStop(prevReq) }
            }
            audioTrack = reuseTrack
        }

        playbackGeneration++
        val gen = playbackGeneration
        msPlaybackJob?.cancel()
        tickerJob?.cancel()
        fallbackWordJob?.cancel()
        rangeSyncJob?.cancel()

        val progress = if (currentSegments.size <= 1) 0f
        else segmentIndex.toFloat() / currentSegments.size.coerceAtLeast(1)
        val remainingChars = currentSegments.drop(segmentIndex).sumOf { it.text.length }
        val remSec = estimateSecondsForChars(remainingChars, _state.value.speechRate)
        val mapping = applyPronunciationRules(segment.text, pronunciationRules)
        activeSpokenSegmentIndex = segmentIndex
        activeSpokenMapping = mapping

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
                activeWordRange = findFirstWordInSegment(segment),
                activeSegmentIsDialogue = segment.isDialogue,
                statusMessage = null
            )
        }
        syncNotificationState()

        if (!EdgeTtsNative.isAvailable()) {
            stopNativeAudioTrackAndSession()
            fallbackFromNativeRust(
                chapterId = chapterId,
                segmentIndex = segmentIndex,
                reason = NATIVE_LIBRARY_UNAVAILABLE_MSG
            )
            return
        }

        val requestId = "glowtts_${gen}_${segmentIndex}_${UUID.randomUUID()}"
        activeNativeRequestId = requestId
        val voice = resolveMsVoiceForSegment(segment)
        val rateStr = formatRateOffset(_state.value.speechRate)
        val pitchStr = formatPitchOffset(_state.value.pitch)
        val volumeStr = "+0%"

        msPlaybackJob = scope.launch {
            // Immediately warm up next 3 segments in background for gapless playback
            prefetchNativePcmSegment(chapterId, segmentIndex + 1)
            prefetchNativePcmSegment(chapterId, segmentIndex + 2)
            prefetchNativePcmSegment(chapterId, segmentIndex + 3)

            val prefetchedDeferred = nativePrefetchJobs.remove(nativePrefetchKey(chapterId, segmentIndex))
            val prebufferedPcm = if (prefetchedDeferred != null) {
                withContext(Dispatchers.IO) { runCatching { prefetchedDeferred.await() }.getOrNull() }
            } else {
                null
            }
            if (gen != playbackGeneration || !_state.value.isPlaying) return@launch

            val track = reuseTrack?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
                ?: withContext(Dispatchers.IO) { createPcmAudioTrack(NATIVE_PCM_SAMPLE_RATE) }
            if (track == null || gen != playbackGeneration || !_state.value.isPlaying) {
                if (track != null && track !== reuseTrack) runCatching { track.release() }
                stopNativeAudioTrackAndSession()
                fallbackFromNativeRust(chapterId, segmentIndex, "Falha ao inicializar AudioTrack PCM.")
                return@launch
            }
            audioTrack = track
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { track.play() }
            }

            val writtenPcmBytes = AtomicLong(0L)
            val actualDurationMsRef = AtomicLong(
                (estimateSecondsForChars(segment.text.length, _state.value.speechRate) * 1000L).coerceAtLeast(350L)
            )
            val hasNextSegment = segmentIndex + 1 < currentSegments.size

            val streamCompletedOk: Boolean = if (prebufferedPcm != null && prebufferedPcm.size >= 4) {
                val totalMs = ((prebufferedPcm.size / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(180L)
                actualDurationMsRef.set(totalMs)
                val (winStartMs, winEndMs) = detectActivePcmWindowMs(prebufferedPcm)
                val accurateTimings = buildSegmentWordTimings(
                    segment = segment,
                    segmentStartMs = winStartMs,
                    segmentDurationMs = (winEndMs - winStartMs).coerceAtLeast(140L)
                )
                startNativePcmWordTicker(
                    segment = segment,
                    initialTimings = accurateTimings,
                    actualDurationMsRef = actualDurationMsRef,
                    writtenPcmBytes = writtenPcmBytes,
                    track = track,
                    trackBaseFrames = trackBaseFrames,
                    gen = gen
                )

                withContext(Dispatchers.IO) {
                    var offset = 0
                    while (offset < prebufferedPcm.size && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val sliceLen = minOf(NATIVE_PCM_CHUNK_BYTES, prebufferedPcm.size - offset)
                        val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            track.write(prebufferedPcm, offset, sliceLen, AudioTrack.WRITE_BLOCKING)
                        } else {
                            @Suppress("DEPRECATION")
                            track.write(prebufferedPcm, offset, sliceLen)
                        }
                        if (written <= 0) break
                        writtenPcmBytes.addAndGet(written.toLong())
                        offset += written
                    }
                    val segEndFrames = trackBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                    // Leave ~45ms (2160 frames at 48kHz) when chaining so next segment feeds ring buffer gaplessly
                    val earlyLeadFrames = if (hasNextSegment) 2160L else 240L
                    val targetPlayFrames = (segEndFrames - earlyLeadFrames).coerceAtLeast(trackBaseFrames)
                    val waitDeadline = SystemClock.elapsedRealtime() + totalMs + 1200L
                    while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val playedFrames = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
                        if (playedFrames >= targetPlayFrames || SystemClock.elapsedRealtime() >= waitDeadline) break
                        delay(16L)
                    }
                    true
                }
            } else {
                val beginErr = withContext(Dispatchers.IO) {
                    EdgeTtsNative.nativeBeginSynthesis(
                        requestId = requestId,
                        text = mapping.spokenText,
                        voice = voice,
                        rate = rateStr,
                        volume = volumeStr,
                        pitch = pitchStr
                    )
                }
                if (gen != playbackGeneration || !_state.value.isPlaying) {
                    stopNativeAudioTrackAndSession()
                    return@launch
                }
                if (!beginErr.isNullOrBlank()) {
                    stopNativeAudioTrackAndSession()
                    fallbackFromNativeRust(chapterId, segmentIndex, beginErr)
                    return@launch
                }

                val wordTimings = buildSegmentWordTimings(
                    segment = segment,
                    segmentStartMs = 0L,
                    segmentDurationMs = actualDurationMsRef.get()
                )
                startNativePcmWordTicker(
                    segment = segment,
                    initialTimings = wordTimings,
                    actualDurationMsRef = actualDurationMsRef,
                    writtenPcmBytes = writtenPcmBytes,
                    track = track,
                    trackBaseFrames = trackBaseFrames,
                    gen = gen
                )

                withContext(Dispatchers.IO) {
                    var hadError = false
                    var leadingSilenceStripped = false
                    while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val chunk = EdgeTtsNative.nativeReadPcmChunk(requestId, NATIVE_PCM_CHUNK_BYTES)
                        if (chunk == null) {
                            val nativeErr = EdgeTtsNative.nativeGetLastError(requestId)
                            if (!nativeErr.isNullOrBlank() && gen == playbackGeneration && _state.value.isPlaying) {
                                hadError = true
                                Log.e(TAG, "EdgeTtsNative error: $nativeErr")
                            }
                            break
                        }
                        if (chunk.isNotEmpty() && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                            val sliceToWrite = if (!leadingSilenceStripped) {
                                val trimmed = trimLeadingPcmSilence(chunk)
                                if (trimmed.isEmpty()) continue
                                leadingSilenceStripped = true
                                trimmed
                            } else chunk

                            val written = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                track.write(sliceToWrite, 0, sliceToWrite.size, AudioTrack.WRITE_BLOCKING)
                            } else {
                                @Suppress("DEPRECATION")
                                track.write(sliceToWrite, 0, sliceToWrite.size)
                            }
                            if (written > 0) {
                                val totalWritten = writtenPcmBytes.addAndGet(written.toLong())
                                actualDurationMsRef.set(((totalWritten / 2L) * 1000L / NATIVE_PCM_SAMPLE_RATE).coerceAtLeast(250L))
                            }
                        }
                    }
                    if (!hadError && isActive && gen == playbackGeneration && _state.value.isPlaying) {
                        val segEndFrames = trackBaseFrames + (writtenPcmBytes.get() / 2L).coerceAtLeast(1L)
                        val earlyLeadFrames = if (hasNextSegment) 2160L else 240L
                        val targetPlayFrames = (segEndFrames - earlyLeadFrames).coerceAtLeast(trackBaseFrames)
                        val bytesPerSec = (NATIVE_PCM_SAMPLE_RATE * 2).coerceAtLeast(1)
                        val maxWaitMs = ((writtenPcmBytes.get() * 1000L) / bytesPerSec).coerceAtLeast(150L) + 900L
                        val waitDeadline = SystemClock.elapsedRealtime() + maxWaitMs
                        while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                            val playedFrames = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
                            if (playedFrames >= targetPlayFrames || SystemClock.elapsedRealtime() >= waitDeadline) break
                            delay(16L)
                        }
                    }
                    !hadError
                }
            }

            tickerJob?.cancel()

            if (gen != playbackGeneration || !_state.value.isPlaying) {
                stopNativeAudioTrackAndSession()
                return@launch
            }

            if (!streamCompletedOk) {
                stopNativeAudioTrackAndSession()
                val nativeErr = EdgeTtsNative.nativeGetLastError(requestId) ?: "Falha no stream nativo Rust."
                fallbackFromNativeRust(chapterId, segmentIndex, nativeErr)
                return@launch
            }

            val nextIdx = segmentIndex + 1
            if (nextIdx < currentSegments.size) {
                val nextBaseFrames = trackBaseFrames + (writtenPcmBytes.get() / 2L)
                // Prevent 32-bit playbackHeadPosition wraparound only on multi-hour sessions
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

    private fun trimLeadingPcmSilence(chunk: ByteArray): ByteArray {
        val count = chunk.size / 2
        if (count == 0) return ByteArray(0)
        val bb = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN)
        var firstNonSilent = 0
        while (firstNonSilent < count && kotlin.math.abs(bb.getShort(firstNonSilent * 2).toInt()) < 180) {
            firstNonSilent++
        }
        if (firstNonSilent >= count) return ByteArray(0)
        val leadSamples = (NATIVE_PCM_SAMPLE_RATE * 15) / 1000
        val keepFrom = (firstNonSilent - leadSamples).coerceAtLeast(0)
        return if (keepFrom <= 0) chunk else chunk.copyOfRange(keepFrom * 2, count * 2)
    }

    private fun startNativePcmWordTicker(
        segment: SegmentRange,
        initialTimings: List<WordTiming>,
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

        tickerJob = scope.launch {
            var timings = initialTimings
            var lastRebuiltDurMs = actualDurationMsRef.get()
            while (isActive && gen == playbackGeneration && _state.value.isPlaying) {
                val totalPlayedFrames = runCatching {
                    track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                }.getOrDefault(trackBaseFrames)
                val segPlayedFrames = (totalPlayedFrames - trackBaseFrames).coerceAtLeast(0L)
                val playedMs = (segPlayedFrames * 1000L) / NATIVE_PCM_SAMPLE_RATE
                val bufferedDurationMs = ((writtenPcmBytes.get() * 1000f) / bytesPerSec).toLong()
                val estTotalSegMs = maxOf(
                    actualDurationMsRef.get(),
                    bufferedDurationMs,
                    320L
                )
                if (timings.isEmpty() || kotlin.math.abs(estTotalSegMs - lastRebuiltDurMs) > 350L) {
                    timings = buildSegmentWordTimings(segment, 0L, estTotalSegMs)
                    lastRebuiltDurMs = estTotalSegMs
                }
                val match = timings.lastOrNull { playedMs >= it.startMs } ?: timings.firstOrNull()
                val segFrac = (playedMs.toFloat() / estTotalSegMs).coerceIn(0f, 1f)
                val overallFrac = ((segment.index + segFrac) / totalSegs).coerceIn(0f, 1f)
                val remSegSec = ((estTotalSegMs - playedMs).coerceAtLeast(0L) / 1000f)
                val remAfterSec = estimateSecondsForChars(remainingCharsAfter, _state.value.speechRate)
                val totalRem = (remSegSec + if (segment.index < currentSegments.lastIndex) remAfterSec else 0).roundToInt()

                if (match != null) {
                    _state.update {
                        it.copy(
                            activeWordRange = match.startChar until match.endChar,
                            currentProgressFraction = overallFrac,
                            remainingDurationSec = totalRem
                        )
                    }
                }
                delay(20L)
            }
        }
    }

    private fun fallbackFromNativeRust(chapterId: String, segmentIndex: Int, reason: String) {
        if (tts != null) {
            onStatusError?.invoke("Motor nativo indisponível ($reason). Usando voz do aparelho.")
            playLiveTtsFromSegment(chapterId, segmentIndex, bypassMicrosoft = true)
        } else {
            _state.update {
                it.copy(
                    isPlaying = false,
                    statusMessage = reason
                )
            }
            onStatusError?.invoke(reason)
            syncNotificationState()
            if (!_notesAudioState.value.isPlaying) abandonAudioFocus()
        }
    }

    private fun playBilingualSegment(chapterId: String, segmentIndex: Int, phase: String) {
        val engine = tts ?: return
        val origSeg = currentSegments.getOrNull(segmentIndex) ?: return
        val transSeg = currentTranslatedSegments.getOrNull(segmentIndex)

        requestAudioFocus()
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.pause() } }
        stopNativeAudioTrackAndSession()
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
            val utteranceId = "bil_orig_${playbackGeneration}_${chapterId}_$segmentIndex"
            utteranceSegments[utteranceId] = origSeg
            utteranceMappings[utteranceId] = mapping
            if (!safeTtsSpeak(engine, mapping.spokenText, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)) {
                _state.update { it.copy(isPlaying = false) }
            }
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
            if (!safeTtsSpeak(engine, spokenTrans, TextToSpeech.QUEUE_FLUSH, createTtsBundle(), utteranceId)) {
                _state.update { it.copy(isPlaying = false) }
            }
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
        runCatching { tts?.stop() }
        stopNativeAudioTrackAndSession()
        fallbackWordJob?.cancel()
        tickerJob?.cancel()
        currentWordTimings = timings

        runCatching {
            mediaPlayer?.release()
        }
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

        val seekTargetMs = timings.firstOrNull { it.startChar >= startCharOffset }?.startMs ?: 0L
        if (seekTargetMs > 0L) {
            runCatching { mp.seekTo(seekTargetMs.toInt()) }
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

        val startedOk = runCatching { mp.start(); true }.getOrDefault(false)
        if (!startedOk) {
            runCatching { mp.release() }
            mediaPlayer = null
            _state.update { it.copy(isPlaying = false) }
            syncNotificationState()
            return
        }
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
                    val isBilOrig = utteranceId.startsWith("bil_orig_")
                    val isLive = utteranceId.startsWith("live_")
                    if (!isLive && !isBilOrig) return

                    val seg = utteranceSegments[utteranceId] ?: run {
                        val segIdx = utteranceId.substringAfterLast('_').toIntOrNull()
                        if (segIdx != null) currentSegments.getOrNull(segIdx) else null
                    } ?: return

                    val parts = utteranceId.split('_')
                    val uttGen = parts.getOrNull(if (isBilOrig) 2 else 1)?.toLongOrNull() ?: playbackGeneration

                    scope.launch {
                        if (!_state.value.isPlaying || uttGen != playbackGeneration) return@launch
                        activeSpokenSegmentIndex = seg.index
                        activeSpokenMapping = utteranceMappings[utteranceId]

                        val remainingChars = currentSegments.drop(seg.index).sumOf { it.text.length }
                        val remSec = estimateSecondsForChars(remainingChars, _state.value.speechRate)
                        val totalSegs = currentSegments.size.coerceAtLeast(1)

                        val segRange = seg.startChar until seg.endChar
                        _state.update {
                            val enteringNewSeg = it.activeSegmentRange != segRange
                            it.copy(
                                currentSegmentIndex = seg.index,
                                totalSegments = currentSegments.size,
                                currentProgressFraction = (seg.index.toFloat() / totalSegs).coerceIn(0f, 1f),
                                remainingDurationSec = remSec,
                                activeSegmentRange = segRange,
                                activeWordRange = if (enteringNewSeg || !engineSupportsRangeStart) findFirstWordInSegment(seg) else it.activeWordRange
                            )
                        }

                        if (isLive) {
                            val chId = _state.value.activeChapterId
                            if (chId != null) {
                                preQueueNextLiveSegment(uttGen, chId, seg.index + 1)
                                preQueueNextLiveSegment(uttGen, chId, seg.index + 2)
                            }
                        }
                        if (!engineSupportsRangeStart) {
                            startFallbackWordHighlighter(seg, utteranceId, uttGen)
                        }
                    }
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                runCatching {
                    if (utteranceId == null) return
                    val isBilOrig = utteranceId.startsWith("bil_orig_")
                    val isLive = utteranceId.startsWith("live_")
                    if (!isLive && !isBilOrig) return

                    val parts = utteranceId.split('_')
                    val uttGen = parts.getOrNull(if (isBilOrig) 2 else 1)?.toLongOrNull() ?: playbackGeneration
                    if (uttGen != playbackGeneration) return

                    engineSupportsRangeStart = true
                    fallbackWordJob?.cancel()

                    val segIdx = utteranceId.substringAfterLast('_').toIntOrNull() ?: return
                    val segment = utteranceSegments[utteranceId] ?: currentSegments.getOrNull(segIdx) ?: return

                    val mapping = utteranceMappings[utteranceId]
                        ?: if (segIdx == activeSpokenSegmentIndex) activeSpokenMapping else null
                    val (relStart, relEnd) = if (mapping != null && mapping.mapToOriginalStart.isNotEmpty()) {
                        val sIdx = start.coerceIn(0, mapping.mapToOriginalStart.lastIndex)
                        val eIdx = (end - 1).coerceIn(sIdx, mapping.mapToOriginalEnd.lastIndex)
                        mapping.mapToOriginalStart[sIdx] to mapping.mapToOriginalEnd[eIdx]
                    } else {
                        start to end
                    }

                    val snapped = snapRangeToFullWord(currentText, segment, relStart, relEnd)
                    if (snapped != null) {
                        val segLen = (segment.endChar - segment.startChar).coerceAtLeast(1)
                        val withinSegFrac = ((snapped.first - segment.startChar).toFloat() / segLen).coerceIn(0f, 1f)
                        val totalSegs = currentSegments.size.coerceAtLeast(1)
                        val overallFrac = ((segIdx + withinSegFrac) / totalSegs).coerceIn(0f, 1f)
                        scope.launch {
                            if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
                            rangeSyncJob?.cancel()
                            _state.update {
                                it.copy(
                                    currentSegmentIndex = segIdx,
                                    currentProgressFraction = overallFrac,
                                    activeSegmentRange = segment.startChar until segment.endChar,
                                    activeWordRange = snapped
                                )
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
                    queuedLiveUtterances.remove(utteranceId)

                    if (startedAt != null && finishedSeg != null && finishedSeg.text.length >= 12) {
                        val elapsedSec = ((SystemClock.elapsedRealtime() - startedAt) / 1000f - 0.14f).coerceAtLeast(0.25f)
                        val rate = _state.value.speechRate.coerceAtLeast(0.5f)
                        val totalSyl = Regex("\\S+").findAll(finishedSeg.text)
                            .sumOf { estimateWordSyllableWeight(it.value).toDouble() }
                            .toFloat()
                        val normalizedSps = (totalSyl / elapsedSec) / rate
                        if (normalizedSps in 2.6f..11.5f) {
                            observedSyllablesPerSec = observedSyllablesPerSec * 0.60f + normalizedSps * 0.40f
                        }
                    }

                    if (utteranceId.startsWith("preview_")) return
                    if (utteranceId.startsWith("media_")) {
                        val parts = utteranceId.split('_')
                        val uttGen = parts.getOrNull(1)?.toLongOrNull() ?: playbackGeneration
                        scope.launch {
                            if (uttGen != playbackGeneration) return@launch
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
                            if (!_state.value.isPlaying && !_notesAudioState.value.isPlaying) {
                                abandonAudioFocus()
                            }
                        }
                        return
                    }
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
                                fallbackWordJob?.cancel()
                                val nextIdx = segIdx + 1
                                if (nextIdx < currentSegments.size) {
                                    val expectedNextId = "live_${uttGen}_${chapterId}_$nextIdx"
                                    if (!queuedLiveUtterances.contains(expectedNextId)) {
                                        playLiveTtsFromSegment(chapterId, nextIdx)
                                    }
                                } else {
                                    rangeSyncJob?.cancel()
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
                        isBilOrig -> {
                            scope.launch {
                                if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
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
                                if (uttGen != playbackGeneration || !_state.value.isPlaying) return@launch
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
                    queuedLiveUtterances.remove(it)
                }
                rangeSyncJob?.cancel()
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

        while (s < maxEnd && text[s].isWhitespace()) s++
        if (s >= maxEnd) return null
        if (e <= s) e = (s + 1).coerceAtMost(maxEnd)

        while (s > minStart && (text[s - 1].isLetterOrDigit() || text[s - 1] == '-' || text[s - 1] == '\'')) {
            s--
        }
        while (e < maxEnd && (text[e].isLetterOrDigit() || text[e] == '-' || text[e] == '\'')) {
            e++
        }
        return if (e > s) s until e else null
    }

    private fun finishBilingualPlayback() {
        rangeSyncJob?.cancel()
        fallbackWordJob?.cancel()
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

    private fun startFallbackWordHighlighter(
        segment: SegmentRange,
        utteranceId: String,
        uttGen: Long
    ) {
        fallbackWordJob?.cancel()
        val words = extractWordsInSegment(segment)
        if (words.isEmpty()) return
        val sps = observedSyllablesPerSec.coerceIn(3.0f, 10.0f)

        fallbackWordJob = scope.launch {
            val startTimeMs = utteranceStartTimes[utteranceId] ?: SystemClock.elapsedRealtime()
            val rate = _state.value.speechRate.coerceAtLeast(0.5f)
            val graceWaitMs = if (engineSupportsRangeStart) 480L else (105f / rate).toLong().coerceIn(40L, 150L)

            val targetStartOffsetsMs = LongArray(words.size)
            var cursorMs = 0L
            for (idx in words.indices) {
                targetStartOffsetsMs[idx] = cursorMs
                val r = words[idx]
                val s = r.first.coerceIn(0, currentText.length)
                val e = (r.last + 1).coerceIn(s, currentText.length)
                val wordStr = currentText.substring(s, e)
                val sylWeight = estimateWordSyllableWeight(wordStr)
                val punctPauseMs = when {
                    wordStr.endsWith(".") || wordStr.endsWith("!") || wordStr.endsWith("?") -> 220f
                    wordStr.endsWith(",") || wordStr.endsWith(";") || wordStr.endsWith(":") || wordStr.endsWith("—") -> 135f
                    else -> 22f
                }
                val wordDurMs = (((sylWeight / sps) * 1000f + punctPauseMs) / rate).toLong().coerceIn(85L, 1050L)
                cursorMs += wordDurMs
            }

            delay(graceWaitMs)
            val speechAnchorMs = startTimeMs + (55f / rate).toLong().coerceIn(20L, 85L)
            val totalSegs = currentSegments.size.coerceAtLeast(1)

            for (idx in words.indices) {
                if (!isActive || !_state.value.isPlaying || uttGen != playbackGeneration) break
                val wordRange = words[idx]
                val desiredEpoch = speechAnchorMs + targetStartOffsetsMs[idx]
                val now = SystemClock.elapsedRealtime()
                val nextDesiredEpoch = if (idx < words.lastIndex) speechAnchorMs + targetStartOffsetsMs[idx + 1] else Long.MAX_VALUE

                if (idx == words.lastIndex || nextDesiredEpoch > now) {
                    val waitBeforeWord = (desiredEpoch - now).coerceAtLeast(0L)
                    if (waitBeforeWord > 0L) delay(waitBeforeWord)
                    if (!isActive || !_state.value.isPlaying || uttGen != playbackGeneration) break

                    val withinSegFrac = (idx.toFloat() / words.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                    _state.update {
                        it.copy(
                            activeWordRange = wordRange,
                            currentProgressFraction = ((segment.index + withinSegFrac) / totalSegs).coerceIn(0f, 1f)
                        )
                    }
                }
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

    fun segmentText(
        text: String,
        excludedRanges: List<IntRange> = emptyList(),
        detectDialogue: Boolean = true
    ): List<SegmentRange> {
        if (text.isBlank()) return emptyList()
        val rawSegments = mutableListOf<SegmentRange>()
        val sentenceRegex = Regex("[^.!?\\n]+(?:[.!?]+|\\n|$)")

        fun tryEmitSlice(sliceStart: Int, sliceEnd: Int) {
            if (sliceEnd <= sliceStart) return
            val raw = text.substring(sliceStart, sliceEnd)
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return
            val leadingOffset = raw.indexOf(trimmed.first())
            val start = sliceStart + leadingOffset
            val end = start + trimmed.length
            val isExcluded = excludedRanges.any { ex ->
                start < ex.last + 1 && end > ex.first
            }
            if (!isExcluded) {
                rawSegments.add(SegmentRange(rawSegments.size, start, end, trimmed))
            }
        }

        for (match in sentenceRegex.findAll(text)) {
            val raw = match.value
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val leadingOffset = raw.indexOf(trimmed.first())
            val sStart = match.range.first + leadingOffset
            val sEnd = sStart + trimmed.length

            if (trimmed.length <= 480) {
                tryEmitSlice(sStart, sEnd)
            } else {
                val splitPoints = Regex("[:;]\\s+|—\\s+").findAll(trimmed)
                    .map { it.range.last + 1 }
                    .toList()
                if (splitPoints.isEmpty()) {
                    tryEmitSlice(sStart, sEnd)
                } else {
                    var cursor = 0
                    for (pt in splitPoints) {
                        val candidateLen = pt - cursor
                        val remainingLen = trimmed.length - pt
                        if (candidateLen >= 90 && remainingLen >= 60) {
                            tryEmitSlice(sStart + cursor, sStart + pt)
                            cursor = pt
                        }
                    }
                    tryEmitSlice(sStart + cursor, sEnd)
                }
            }
        }
        val hasDistinctDialogueVoice = if (useMicrosoftOnline) {
            msDialogueVoice.isNotBlank() && msDialogueVoice != msNarrationVoice
        } else {
            !androidDialogueVoiceName.isNullOrBlank() &&
                androidDialogueVoiceName != (androidNarrationVoiceName ?: _state.value.activeVoiceName)
        }
        val shouldSplitDialogue = detectDialogue && dialogueVoiceEnabled && hasDistinctDialogueVoice
        return if (shouldSplitDialogue) splitSegmentsWithDialogue(rawSegments, text) else rawSegments
    }

    private fun buildSegmentWordTimings(
        segment: SegmentRange,
        segmentStartMs: Long,
        segmentDurationMs: Long
    ): List<WordTiming> {
        val wordMatches = Regex("\\S+").findAll(segment.text).toList()
        if (wordMatches.isEmpty()) return emptyList()
        val weights = wordMatches.map { match ->
            val w = match.value
            val syl = estimateWordSyllableWeight(w)
            val punctBonus = when {
                w.endsWith(".") || w.endsWith("!") || w.endsWith("?") -> 1.15f
                w.endsWith(",") || w.endsWith(";") || w.endsWith(":") || w.endsWith("—") -> 0.65f
                else -> 0.15f
            }
            (syl + punctBonus).coerceAtLeast(0.8f)
        }
        val totalWeight = weights.sum().coerceAtLeast(1f)
        var cursorMs = segmentStartMs
        return wordMatches.mapIndexed { idx, match ->
            val duration = if (idx == wordMatches.lastIndex) {
                (segmentStartMs + segmentDurationMs - cursorMs).coerceAtLeast(50L)
            } else {
                (segmentDurationMs * (weights[idx] / totalWeight)).roundToInt().toLong().coerceAtLeast(50L)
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
        bb.putShort(20, 1)
        bb.putShort(22, 1)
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
        private const val NATIVE_PCM_SAMPLE_RATE = 48000
        private const val NATIVE_PCM_CHUNK_BYTES = 16384
        private const val NATIVE_LIBRARY_UNAVAILABLE_MSG = "Biblioteca nativa Rust indisponível."

        fun splitSegmentsWithDialogue(
            segments: List<SegmentRange>,
            fullText: String
        ): List<SegmentRange> {
            if (segments.isEmpty()) return emptyList()
            val out = mutableListOf<SegmentRange>()
            val quoteRegex = Regex("""["“«][^"”»]{2,}["”»]""")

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

            for (seg in segments) {
                val txt = seg.text
                val base = seg.startChar
                val trimmedLead = txt.trimStart()
                if (trimmedLead.startsWith("—") || trimmedLead.startsWith("–")) {
                    val secondDash = Regex("""\s+[—–]\s+""").find(txt, startIndex = 1)
                    if (secondDash != null && secondDash.range.first > 1 && secondDash.range.last + 1 < txt.length) {
                        addPart(base, base + secondDash.range.first, isDia = true)
                        addPart(base + secondDash.range.last + 1, seg.endChar, isDia = false)
                    } else {
                        addPart(seg.startChar, seg.endChar, isDia = true)
                    }
                    continue
                }

                val quoteMatches = quoteRegex.findAll(txt).toList()
                if (quoteMatches.isEmpty()) {
                    addPart(seg.startChar, seg.endChar, isDia = false)
                } else {
                    var cursor = 0
                    for (m in quoteMatches) {
                        if (m.range.first > cursor) {
                            addPart(base + cursor, base + m.range.first, isDia = false)
                        }
                        addPart(base + m.range.first, base + m.range.last + 1, isDia = true)
                        cursor = m.range.last + 1
                    }
                    if (cursor < txt.length) {
                        addPart(base + cursor, seg.endChar, isDia = false)
                    }
                }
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

        @Volatile
        private var instance: TtsAudiobookManager? = null

        fun getInstance(context: Context): TtsAudiobookManager =
            instance ?: synchronized(this) {
                instance ?: TtsAudiobookManager(context.applicationContext).also { instance = it }
            }
    }
}
