package com.example.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

data class NeuralEngineUiState(
    val isKokoroBaseReady: Boolean = false,
    val downloadedVoiceIds: Set<String> = emptySet(),
    val activeDownloadId: String? = null,
    val activeDownloadProgress: Float = 0f,
    val clonedVoices: List<ClonedVoiceProfile> = emptyList(),
    val storageUsedMb: Float = 0f,
    val lastError: String? = null
)

class OfflineNeuralTtsEngine(context: Context) {

    private val appContext: Context = context.applicationContext
    private val rootDir: File get() = File(appContext.filesDir, "neural_tts").apply { mkdirs() }
    private val kokoroDir: File get() = File(rootDir, "kokoro").apply { mkdirs() }
    private val kokoroVoicesDir: File get() = File(kokoroDir, "voices").apply { mkdirs() }
    private val piperDir: File get() = File(rootDir, "piper").apply { mkdirs() }
    private val clonesDir: File get() = File(rootDir, "clones").apply { mkdirs() }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val ortEnv: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val sessionMutex = Mutex()
    private val synthesisMutex = Mutex()
    private val downloadMutex = Mutex()
    private val sessionCache = LinkedHashMap<String, OrtSession>(4, 0.75f, true)
    private val kokoroVocabCache = mutableMapOf<String, Long>()
    private val piperMapCache = mutableMapOf<String, Pair<Int, Map<String, IntArray>>>()

    private val _state = MutableStateFlow(NeuralEngineUiState())
    val state: StateFlow<NeuralEngineUiState> = _state.asStateFlow()

    init {
        refreshLocalInventory()
    }

    fun resolveCompatibleVoiceId(rawId: String): String {
        val clean = rawId.trim()
        return when {
            clean.isBlank() -> "kokoro:pf_dora"
            clean == "kokoro-pf-dora" -> "kokoro:pf_dora"
            clean == "kokoro-pm-alex" -> "kokoro:pm_alex"
            clean == "kokoro-pm-santa" -> "kokoro:pm_alex"
            clean.startsWith("kokoro-en-af-") -> "kokoro:af_heart"
            clean.startsWith("kokoro-en-bf-") -> "kokoro:bf_isabella"
            clean.startsWith("kokoro-en-am-") -> "kokoro:am_puck"
            clean.startsWith("kokoro-en-bm-") -> "kokoro:bm_fable"
            else -> clean
        }
    }

    private fun resolvePhonemizerCode(preset: NeuralVoicePreset, fallbackLanguageCode: String): String {
        val explicit = runCatching {
            val field = preset.javaClass.declaredFields.firstOrNull {
                it.name == "phonemizerLang" || it.name == "vozEspeak" || it.name == "phonemizerVoice"
            }
            if (field != null) {
                field.isAccessible = true
                field.get(preset)?.toString()?.trim()?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        }.getOrNull()

        if (!explicit.isNullOrBlank()) return explicit
        if (preset.kokoroSpeakerKey == "pf_dora" || preset.kokoroSpeakerKey == "pm_alex") {
            return "pt-br"
        }
        return fallbackLanguageCode
    }

    private fun expectedBytesForPreset(preset: NeuralVoicePreset): Long? = runCatching {
        val field = preset.javaClass.declaredFields.firstOrNull {
            it.name == "expectedBytes" || it.name == "bytes"
        } ?: return@runCatching null
        field.isAccessible = true
        (field.get(preset) as? Number)?.toLong()?.takeIf { it > 0L }
    }.getOrNull()

    private fun expectedSha256ForPreset(preset: NeuralVoicePreset): String? = runCatching {
        val field = preset.javaClass.declaredFields.firstOrNull { it.name == "sha256" }
            ?: return@runCatching null
        field.isAccessible = true
        field.get(preset)?.toString()?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun setClonedVoicesFromPrefs(voices: List<ClonedVoiceProfile>) {
        _state.update { it.copy(clonedVoices = voices) }
    }

    fun refreshLocalInventory() {
        val kokoroModel = File(kokoroDir, "model_quantized.onnx")
        val kokoroTokenizer = File(kokoroDir, "tokenizer.json")
        val kokoroReady = kokoroModel.exists() && kokoroModel.length() > 1_000_000L &&
            kokoroTokenizer.exists() && kokoroTokenizer.length() > 100L

        val downloaded = buildSet {
            OfflineNeuralVoiceCatalog.ALL_VOICES.forEach { preset ->
                if (isVoiceDownloaded(preset, kokoroReady)) {
                    add(preset.id)
                }
            }
        }
        val totalBytes = calculateDirBytes(rootDir)
        _state.update {
            it.copy(
                isKokoroBaseReady = kokoroReady,
                downloadedVoiceIds = downloaded,
                storageUsedMb = (totalBytes / (1024f * 1024f))
            )
        }
    }

    fun isVoiceReadyForSynthesis(voiceOrCloneId: String?): Boolean {
        if (voiceOrCloneId.isNullOrBlank()) return false
        val resolvedId = resolveCompatibleVoiceId(voiceOrCloneId)
        val cloned = _state.value.clonedVoices.firstOrNull { it.id == voiceOrCloneId || it.id == resolvedId }
        if (cloned != null) {
            return isVoiceReadyForSynthesis(cloned.baseVoiceId)
        }
        val preset = OfflineNeuralVoiceCatalog.findVoice(resolvedId)
            ?: OfflineNeuralVoiceCatalog.findVoice(voiceOrCloneId)
            ?: return false
        val kokoroReady = File(kokoroDir, "model_quantized.onnx").let { it.exists() && it.length() > 1_000_000L } &&
            File(kokoroDir, "tokenizer.json").let { it.exists() && it.length() > 100L }
        return isVoiceDownloaded(preset, kokoroReady)
    }

    private fun isVoiceDownloaded(preset: NeuralVoicePreset, kokoroReady: Boolean): Boolean {
        return when {
            preset.isKokoroBacked -> {
                val key = preset.kokoroSpeakerKey ?: return false
                val bin = File(kokoroVoicesDir, "$key.bin")
                kokoroReady && bin.exists() && bin.length() >= 1024L
            }
            preset.isPiperBacked -> {
                val safeName = safePiperFileBase(preset.id)
                val onnx = File(piperDir, "$safeName.onnx")
                val cfg = File(piperDir, "$safeName.onnx.json")
                onnx.exists() && onnx.length() > 1_000_000L && cfg.exists() && cfg.length() > 100L
            }
            else -> false
        }
    }

    private fun safePiperFileBase(voiceId: String): String =
        voiceId.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private fun calculateDirBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    suspend fun downloadKokoroBaseModel(): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID,
                        activeDownloadProgress = 0.02f,
                        lastError = null
                    )
                }
                val tokFile = File(kokoroDir, "tokenizer.json")
                if (!verifyDownloadedFile(tokFile, minBytes = 100L)) {
                    runCatching { tokFile.delete() }
                    downloadFileTo(OfflineNeuralVoiceCatalog.KOKORO_TOKENIZER_URL, tokFile) { frac ->
                        _state.update { it.copy(activeDownloadProgress = frac * 0.05f) }
                    }
                    if (!verifyDownloadedFile(tokFile, minBytes = 100L)) {
                        runCatching { tokFile.delete() }
                        error("tokenizer.json inválido ou incompleto.")
                    }
                }
                val modelFile = File(kokoroDir, "model_quantized.onnx")
                if (!verifyDownloadedFile(modelFile, minBytes = 1_000_000L)) {
                    runCatching { modelFile.delete() }
                    downloadFileTo(OfflineNeuralVoiceCatalog.KOKORO_MODEL_URL, modelFile) { frac ->
                        _state.update { it.copy(activeDownloadProgress = 0.05f + frac * 0.94f) }
                    }
                    if (!verifyDownloadedFile(modelFile, minBytes = 1_000_000L)) {
                        runCatching { modelFile.delete() }
                        error("model_quantized.onnx inválido ou incompleto.")
                    }
                }
                _state.update {
                    it.copy(
                        activeDownloadId = null,
                        activeDownloadProgress = 0f,
                        lastError = null
                    )
                }
                refreshLocalInventory()
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Kokoro base download failed", e)
                val msg = e.localizedMessage ?: "Falha ao baixar modelo Kokoro-82M."
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = msg)
                }
                Result.failure(e)
            }
        }
    }

    suspend fun downloadVoicePack(voiceId: String): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val resolvedId = resolveCompatibleVoiceId(voiceId)
            val preset = OfflineNeuralVoiceCatalog.findVoice(resolvedId)
                ?: OfflineNeuralVoiceCatalog.findVoice(voiceId)
                ?: return@withContext Result.failure(IllegalArgumentException("Voz neural não encontrada."))
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = preset.id,
                        activeDownloadProgress = 0.02f,
                        lastError = null
                    )
                }
                val expectedBytes = expectedBytesForPreset(preset)
                val expectedSha256 = expectedSha256ForPreset(preset)

                if (preset.isKokoroBacked) {
                    val tokFile = File(kokoroDir, "tokenizer.json")
                    val modelFile = File(kokoroDir, "model_quantized.onnx")
                    val needBase = !verifyDownloadedFile(modelFile, minBytes = 1_000_000L) ||
                        !verifyDownloadedFile(tokFile, minBytes = 100L)
                    if (needBase) {
                        if (!verifyDownloadedFile(tokFile, minBytes = 100L)) {
                            runCatching { tokFile.delete() }
                            downloadFileTo(OfflineNeuralVoiceCatalog.KOKORO_TOKENIZER_URL, tokFile) { frac ->
                                _state.update { it.copy(activeDownloadProgress = frac * 0.04f) }
                            }
                        }
                        if (!verifyDownloadedFile(modelFile, minBytes = 1_000_000L)) {
                            runCatching { modelFile.delete() }
                            downloadFileTo(OfflineNeuralVoiceCatalog.KOKORO_MODEL_URL, modelFile) { frac ->
                                _state.update { it.copy(activeDownloadProgress = 0.04f + frac * 0.82f) }
                            }
                        }
                    }
                    val key = preset.kokoroSpeakerKey ?: error("Chave Kokoro ausente.")
                    val binFile = File(kokoroVoicesDir, "$key.bin")
                    downloadFileTo(OfflineNeuralVoiceCatalog.kokoroVoiceBinUrl(key), binFile) { frac ->
                        val baseOffset = if (needBase) 0.86f else 0.05f
                        _state.update { it.copy(activeDownloadProgress = baseOffset + frac * (1f - baseOffset)) }
                    }
                    if (!verifyDownloadedFile(
                            file = binFile,
                            minBytes = 1024L,
                            expectedBytes = expectedBytes,
                            expectedSha256 = expectedSha256
                        )
                    ) {
                        runCatching { binFile.delete() }
                        error("Arquivo de voz '${preset.displayName}' falhou na validação de integridade.")
                    }
                } else if (preset.isPiperBacked) {
                    val subPath = preset.piperSubPath ?: error("Caminho Piper ausente.")
                    val safeName = safePiperFileBase(preset.id)
                    val cfgFile = File(piperDir, "$safeName.onnx.json")
                    val onnxFile = File(piperDir, "$safeName.onnx")
                    downloadFileTo(OfflineNeuralVoiceCatalog.piperConfigUrl(subPath), cfgFile) { frac ->
                        _state.update { it.copy(activeDownloadProgress = frac * 0.06f) }
                    }
                    if (!verifyDownloadedFile(cfgFile, minBytes = 100L)) {
                        runCatching { cfgFile.delete() }
                        error("Configuração Piper inválida para '${preset.displayName}'.")
                    }
                    downloadFileTo(OfflineNeuralVoiceCatalog.piperOnnxUrl(subPath), onnxFile) { frac ->
                        _state.update { it.copy(activeDownloadProgress = 0.06f + frac * 0.93f) }
                    }
                    if (!verifyDownloadedFile(
                            file = onnxFile,
                            minBytes = 1_000_000L,
                            expectedBytes = expectedBytes,
                            expectedSha256 = expectedSha256
                        )
                    ) {
                        runCatching { onnxFile.delete() }
                        error("Modelo Piper '${preset.displayName}' falhou na validação de integridade.")
                    }
                }
                _state.update {
                    it.copy(
                        activeDownloadId = null,
                        activeDownloadProgress = 0f,
                        lastError = null
                    )
                }
                refreshLocalInventory()
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Voice download failed (${preset.id})", e)
                val msg = e.localizedMessage ?: "Erro ao baixar pacote de voz offline."
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = msg)
                }
                Result.failure(e)
            }
        }
    }

    suspend fun deleteVoicePack(voiceId: String) = withContext(Dispatchers.IO) {
        val resolvedId = resolveCompatibleVoiceId(voiceId)
        val preset = OfflineNeuralVoiceCatalog.findVoice(resolvedId)
            ?: OfflineNeuralVoiceCatalog.findVoice(voiceId)
            ?: return@withContext
        if (preset.isKokoroBacked) {
            val key = preset.kokoroSpeakerKey ?: return@withContext
            val sharedByOthers = OfflineNeuralVoiceCatalog.ALL_VOICES.any { other ->
                other.id != preset.id &&
                    other.kokoroSpeakerKey == key &&
                    File(kokoroVoicesDir, "$key.bin").exists()
            }
            if (!sharedByOthers || preset.family == NeuralTtsFamily.KOKORO) {
                runCatching { File(kokoroVoicesDir, "$key.bin").delete() }
            }
        } else if (preset.isPiperBacked) {
            val safeName = safePiperFileBase(preset.id)
            val onnx = File(piperDir, "$safeName.onnx")
            sessionMutex.withLock {
                sessionCache.remove(onnx.absolutePath)?.let { runCatching { it.close() } }
            }
            piperMapCache.remove(onnx.absolutePath)
            runCatching { onnx.delete() }
            runCatching { File(piperDir, "$safeName.onnx.json").delete() }
        }
        refreshLocalInventory()
    }

    suspend fun deleteKokoroBaseModel() = withContext(Dispatchers.IO) {
        val modelFile = File(kokoroDir, "model_quantized.onnx")
        sessionMutex.withLock {
            sessionCache.remove(modelFile.absolutePath)?.let { runCatching { it.close() } }
        }
        kokoroVocabCache.clear()
        runCatching { modelFile.delete() }
        runCatching { File(kokoroDir, "tokenizer.json").delete() }
        refreshLocalInventory()
    }

    suspend fun cloneVoiceFromAudioUri(
        voiceName: String,
        languageCode: String,
        sourceUri: Uri
    ): Result<ClonedVoiceProfile> = withContext(Dispatchers.IO) {
        val decoded = VoiceCloningAnalyzer.decodeAudioUriToMono24k(appContext, sourceUri)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Não foi possível decodificar o áudio selecionado. Tente WAV, MP3 ou M4A.")
            )
        createClonedProfileFromSamples(
            voiceName = voiceName,
            languageCode = languageCode,
            samples24k = decoded.first
        )
    }

    suspend fun cloneVoiceFromSamples(
        voiceName: String,
        languageCode: String,
        samples24k: FloatArray
    ): Result<ClonedVoiceProfile> = withContext(Dispatchers.IO) {
        createClonedProfileFromSamples(
            voiceName = voiceName,
            languageCode = languageCode,
            samples24k = samples24k
        )
    }

    private fun createClonedProfileFromSamples(
        voiceName: String,
        languageCode: String,
        samples24k: FloatArray
    ): Result<ClonedVoiceProfile> {
        if (samples24k.size < VoiceCloningAnalyzer.TARGET_SAMPLE_RATE / 2) {
            return Result.failure(IllegalArgumentException("Amostra muito curta (mínimo 1 segundo de fala)."))
        }
        val features = VoiceCloningAnalyzer.extractSpeakerAcousticFeatures(
            samples = samples24k,
            sampleRate = VoiceCloningAnalyzer.TARGET_SAMPLE_RATE
        )
        if (features.rmsEnergy < 0.004f) {
            return Result.failure(IllegalArgumentException("Áudio muito silencioso para extrair timbre vocal."))
        }

        val cloneId = "clone:${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val sampleFile = File(clonesDir, "${cloneId.replace(':', '_')}.wav")
        writeFloatMonoWav(samples24k, VoiceCloningAnalyzer.TARGET_SAMPLE_RATE, sampleFile)

        val langPrefix = languageCode.substringBefore('-').lowercase()
        val isLikelyFemale = features.medianF0Hz >= 162f
        val basePreset = OfflineNeuralVoiceCatalog.ALL_VOICES
            .filter { it.isKokoroBacked && it.languageCode.substringBefore('-').equals(langPrefix, ignoreCase = true) }
            .sortedByDescending {
                val genderMatch = if (isLikelyFemale) it.gender.contains("Feminina", ignoreCase = true)
                else it.gender.contains("Masculina", ignoreCase = true)
                (if (genderMatch) 2 else 0) + (if (it.family == NeuralTtsFamily.POCKET) 1 else 0)
            }
            .firstOrNull()
            ?: OfflineNeuralVoiceCatalog.ALL_VOICES.firstOrNull { it.isKokoroBacked }
            ?: OfflineNeuralVoiceCatalog.ALL_VOICES.first()

        val candidateBins = buildMap {
            kokoroVoicesDir.listFiles()?.filter { it.extension == "bin" && it.length() >= 1024L }?.forEach { bin ->
                val vec = readKokoroFrameZeroVector(bin)
                if (vec != null) put(bin.nameWithoutExtension, vec)
            }
        }
        val blended256 = VoiceCloningAnalyzer.blendKokoroVoiceEmbeddings(features, candidateBins)
        val prosody = VoiceCloningAnalyzer.computeCloneProsodyParams(features, basePreset)

        val profile = ClonedVoiceProfile(
            id = cloneId,
            name = voiceName.trim().ifBlank { "Voz Clonada" }.take(32),
            languageCode = languageCode.ifBlank { basePreset.languageCode },
            baseVoiceId = basePreset.id,
            sampleAudioPath = sampleFile.absolutePath,
            durationMs = features.durationMs,
            medianF0Hz = features.medianF0Hz,
            pitchRatio = prosody.pitchRatio,
            brightnessTilt = prosody.brightnessTilt,
            cadenceRate = prosody.cadenceRate,
            styleEmbedding256 = blended256
        )
        return Result.success(profile)
    }

    fun deleteSampleFileForClone(profile: ClonedVoiceProfile) {
        if (profile.sampleAudioPath.isNotBlank()) {
            runCatching { File(profile.sampleAudioPath).delete() }
        }
        refreshLocalInventory()
    }

    suspend fun synthesizeToMono48kPcm(
        text: String,
        voiceOrCloneId: String,
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f
    ): Result<Pair<ByteArray, Long>> = synthesisMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val cleanText = text.trim()
                if (cleanText.isEmpty()) {
                    return@withContext Result.success(ByteArray(0) to 0L)
                }

                val resolvedId = resolveCompatibleVoiceId(voiceOrCloneId)
                val clonedProfile = _state.value.clonedVoices.firstOrNull {
                    it.id == voiceOrCloneId || it.id == resolvedId
                }
                val effectivePreset = if (clonedProfile != null) {
                    val resolvedBaseId = resolveCompatibleVoiceId(clonedProfile.baseVoiceId)
                    OfflineNeuralVoiceCatalog.findVoice(resolvedBaseId)
                        ?: OfflineNeuralVoiceCatalog.findVoice(clonedProfile.baseVoiceId)
                        ?: resolveAnyDownloadedPreset(clonedProfile.languageCode)
                } else {
                    OfflineNeuralVoiceCatalog.findVoice(resolvedId)
                        ?: OfflineNeuralVoiceCatalog.findVoice(voiceOrCloneId)
                } ?: return@withContext Result.failure(
                    IllegalStateException("Voz neural não encontrada: $voiceOrCloneId")
                )

                val clauses = OfflineNeuralPhonemizer.splitNeuralClauses(cleanText, maxChars = 240)
                if (clauses.isEmpty()) return@withContext Result.success(ByteArray(0) to 0L)

                val effectiveRate = (speechRate * (clonedProfile?.cadenceRate ?: 1.0f)).coerceIn(0.55f, 2.2f)
                val effectivePitchMul = (pitch *
                    (clonedProfile?.pitchRatio ?: effectivePreset.prosodyPitchMul))
                    .coerceIn(0.68f, 1.48f)
                val effectiveBrightness = clonedProfile?.brightnessTilt
                    ?: (0.5f + effectivePreset.prosodyWarmth * -0.35f).coerceIn(0.15f, 0.85f)

                val nativeRate = if (effectivePreset.isKokoroBacked) 24_000 else getPiperSampleRate(effectivePreset)
                val allFloats = ArrayList<Float>(clauses.size * nativeRate * 2)

                val baseLang = clonedProfile?.languageCode ?: effectivePreset.languageCode
                val phonemizerCode = resolvePhonemizerCode(effectivePreset, baseLang)

                for (clause in clauses) {
                    val clauseFloats = if (effectivePreset.isKokoroBacked) {
                        runKokoroClause(
                            clause = clause,
                            languageCode = phonemizerCode,
                            preset = effectivePreset,
                            rate = effectiveRate,
                            customEmbedding256 = clonedProfile?.styleEmbedding256?.takeIf { it.size == 256 }
                        )
                    } else {
                        runPiperClause(
                            clause = clause,
                            languageCode = phonemizerCode,
                            preset = effectivePreset,
                            rate = effectiveRate
                        )
                    }
                    if (clauseFloats.isNotEmpty()) {
                        for (s in clauseFloats) allFloats.add(s)
                        val pauseSamples = (nativeRate * 0.09f).roundToInt()
                        repeat(pauseSamples) { allFloats.add(0f) }
                    }
                }

                if (allFloats.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Áudio neural vazio gerado."))
                }

                var monoFloat = allFloats.toFloatArray()
                if (abs(effectivePitchMul - 1.0f) >= 0.025f || clonedProfile != null || effectivePreset.prosodyWarmth > 0.01f) {
                    monoFloat = VoiceCloningAnalyzer.applyZeroShotTimbreShaping(
                        pcm = monoFloat,
                        sampleRate = nativeRate,
                        pitchRatio = effectivePitchMul,
                        brightnessTilt = effectiveBrightness
                    )
                }

                val monoShorts = ShortArray(monoFloat.size) { i ->
                    (monoFloat[i].coerceIn(-0.99f, 0.99f) * 32767f).roundToInt().toShort()
                }
                val resampled48k = AudioExportEngine.resampleLinear(monoShorts, nativeRate, 48_000)
                val pcmBytes = ByteArray(resampled48k.size * 2)
                val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in resampled48k.indices) {
                    bb.putShort(i * 2, resampled48k[i])
                }
                val (trimmed, leadMs) = trimPcmSilenceWithOffset(pcmBytes, 48_000)
                Result.success(trimmed to leadMs)
            } catch (e: Exception) {
                Log.e(TAG, "Offline neural synthesis failed ($voiceOrCloneId)", e)
                Result.failure(e)
            }
        }
    }

    private fun resolveAnyDownloadedPreset(languageCode: String): NeuralVoicePreset? {
        val ready = _state.value.downloadedVoiceIds
        val prefix = languageCode.substringBefore('-').lowercase()
        return OfflineNeuralVoiceCatalog.ALL_VOICES.firstOrNull {
            it.id in ready && it.languageCode.substringBefore('-').equals(prefix, ignoreCase = true)
        } ?: OfflineNeuralVoiceCatalog.ALL_VOICES.firstOrNull { it.id in ready }
    }

    private suspend fun getOrOpenSession(onnxFile: File): OrtSession = sessionMutex.withLock {
        val key = onnxFile.absolutePath
        sessionCache[key]?.let { return it }
        if (sessionCache.size >= 2) {
            val eldestKey = sessionCache.keys.firstOrNull()
            if (eldestKey != null) {
                sessionCache.remove(eldestKey)?.let { old -> runCatching { old.close() } }
            }
        }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val session = ortEnv.createSession(onnxFile.absolutePath, opts)
        sessionCache[key] = session
        session
    }

    private suspend fun runKokoroClause(
        clause: String,
        languageCode: String,
        preset: NeuralVoicePreset,
        rate: Float,
        customEmbedding256: List<Float>?
    ): FloatArray {
        val modelFile = File(kokoroDir, "model_quantized.onnx")
        val tokenizerFile = File(kokoroDir, "tokenizer.json")
        if (!modelFile.exists() || !tokenizerFile.exists()) {
            error("Modelo base Kokoro-82M ainda não foi baixado.")
        }
        val speakerKey = preset.kokoroSpeakerKey ?: "pf_dora"
        val binFile = File(kokoroVoicesDir, "$speakerKey.bin")
        if (customEmbedding256 == null && (!binFile.exists() || binFile.length() < 1024L)) {
            error("Pacote de voz '${preset.displayName}' não foi baixado.")
        }

        if (kokoroVocabCache.isEmpty()) {
            kokoroVocabCache.putAll(OfflineNeuralPhonemizer.loadKokoroVocab(tokenizerFile))
        }
        val tokenIds = OfflineNeuralPhonemizer.encodeForKokoro(clause, languageCode, kokoroVocabCache)
        val style256 = customEmbedding256?.toFloatArray()
            ?: readKokoroStyleVectorForLen(binFile, (tokenIds.size - 2).coerceAtLeast(0))

        val session = getOrOpenSession(modelFile)
        val inputs = mutableMapOf<String, OnnxTensor>()
        try {
            val tokenInputName = session.inputNames.firstOrNull {
                it.contains("token", ignoreCase = true) || it.contains("input", ignoreCase = true)
            } ?: "input_ids"
            val styleInputName = session.inputNames.firstOrNull {
                it.contains("style", ignoreCase = true)
            } ?: "style"
            val speedInputName = session.inputNames.firstOrNull {
                it.contains("speed", ignoreCase = true)
            } ?: "speed"

            inputs[tokenInputName] = OnnxTensor.createTensor(
                ortEnv,
                LongBuffer.wrap(tokenIds),
                longArrayOf(1L, tokenIds.size.toLong())
            )
            inputs[styleInputName] = OnnxTensor.createTensor(
                ortEnv,
                FloatBuffer.wrap(style256),
                longArrayOf(1L, 256L)
            )
            inputs[speedInputName] = OnnxTensor.createTensor(
                ortEnv,
                FloatBuffer.wrap(floatArrayOf(rate.coerceIn(0.55f, 2.2f))),
                longArrayOf(1L)
            )

            session.run(inputs).use { results ->
                val raw = results[0].value
                return extractFloatAudioArray(raw)
            }
        } finally {
            inputs.values.forEach { runCatching { it.close() } }
        }
    }

    private fun getPiperSampleRate(preset: NeuralVoicePreset): Int {
        val safeName = safePiperFileBase(preset.id)
        val cfgFile = File(piperDir, "$safeName.onnx.json")
        val key = File(piperDir, "$safeName.onnx").absolutePath
        val cached = piperMapCache[key]
        if (cached != null) return cached.first
        val loaded = OfflineNeuralPhonemizer.loadPiperPhonemeMap(cfgFile)
        piperMapCache[key] = loaded
        return loaded.first
    }

    private suspend fun runPiperClause(
        clause: String,
        languageCode: String,
        preset: NeuralVoicePreset,
        rate: Float
    ): FloatArray {
        val safeName = safePiperFileBase(preset.id)
        val onnxFile = File(piperDir, "$safeName.onnx")
        val cfgFile = File(piperDir, "$safeName.onnx.json")
        if (!onnxFile.exists() || !cfgFile.exists()) {
            error("Pacote de voz '${preset.displayName}' ainda não foi baixado.")
        }
        val key = onnxFile.absolutePath
        val (_, phonemeMap) = piperMapCache[key] ?: OfflineNeuralPhonemizer.loadPiperPhonemeMap(cfgFile).also {
            piperMapCache[key] = it
        }
        val ids = OfflineNeuralPhonemizer.encodeForPiper(clause, languageCode, phonemeMap)
        if (ids.isEmpty()) return FloatArray(0)

        val session = getOrOpenSession(onnxFile)
        val inputs = mutableMapOf<String, OnnxTensor>()
        try {
            val lengthScale = (1.0f / rate.coerceIn(0.55f, 2.2f)).coerceIn(0.45f, 1.85f)
            inputs["input"] = OnnxTensor.createTensor(
                ortEnv,
                LongBuffer.wrap(ids),
                longArrayOf(1L, ids.size.toLong())
            )
            inputs["input_lengths"] = OnnxTensor.createTensor(
                ortEnv,
                LongBuffer.wrap(longArrayOf(ids.size.toLong())),
                longArrayOf(1L)
            )
            inputs["scales"] = OnnxTensor.createTensor(
                ortEnv,
                FloatBuffer.wrap(floatArrayOf(0.667f, lengthScale, 0.8f)),
                longArrayOf(3L)
            )
            if ("sid" in session.inputNames) {
                inputs["sid"] = OnnxTensor.createTensor(
                    ortEnv,
                    LongBuffer.wrap(longArrayOf(0L)),
                    longArrayOf(1L)
                )
            }
            session.run(inputs).use { results ->
                return extractFloatAudioArray(results[0].value)
            }
        } finally {
            inputs.values.forEach { runCatching { it.close() } }
        }
    }

    private fun extractFloatAudioArray(raw: Any?): FloatArray {
        val out = ArrayList<Float>(24_000)
        fun walk(node: Any?) {
            when (node) {
                is FloatArray -> for (f in node) out.add(f)
                is DoubleArray -> for (d in node) out.add(d.toFloat())
                is Array<*> -> for (child in node) walk(child)
            }
        }
        walk(raw)
        return out.toFloatArray()
    }

    private fun readKokoroFrameZeroVector(binFile: File): FloatArray? {
        if (!binFile.exists() || binFile.length() < 1024L) return null
        return runCatching {
            val buf = ByteArray(1024)
            binFile.inputStream().use { it.read(buf) }
            val out = FloatArray(256)
            ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out)
            out
        }.getOrNull()
    }

    private fun readKokoroStyleVectorForLen(binFile: File, tokenLen: Int): FloatArray {
        val allBytes = binFile.readBytes()
        val totalFrames = (allBytes.size / 1024).coerceAtLeast(1)
        val frameIdx = tokenLen.coerceIn(0, totalFrames - 1)
        val out = FloatArray(256)
        ByteBuffer.wrap(allBytes, frameIdx * 1024, 1024)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asFloatBuffer()
            .get(out)
        return out
    }

    private fun verifyDownloadedFile(
        file: File,
        minBytes: Long = 1L,
        expectedBytes: Long? = null,
        expectedSha256: String? = null
    ): Boolean {
        if (!file.exists() || !file.isFile) return false
        val len = file.length()
        if (len < minBytes) return false
        if (expectedBytes != null && expectedBytes > 0L && abs(len - expectedBytes) > 1024L) {
            return false
        }
        if (!expectedSha256.isNullOrBlank()) {
            val actual = computeSha256Hex(file)
            if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) return false
        }
        return true
    }

    private fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(32_768)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun downloadFileTo(url: String, dest: File, onProgress: (Float) -> Unit) {
        val partFile = File(dest.parentFile, "${dest.name}.part")
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Download HTTP ${resp.code} para ${dest.name}")
            }
            val body = resp.body ?: error("Resposta vazia para ${dest.name}")
            val totalLen = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(32_768)
                    var copied = 0L
                    var lastTickMs = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (totalLen > 0L && now - lastTickMs >= 120L) {
                            lastTickMs = now
                            onProgress((copied.toFloat() / totalLen).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }
        }
        if (dest.exists()) dest.delete()
        if (!partFile.renameTo(dest)) {
            partFile.copyTo(dest, overwrite = true)
            partFile.delete()
        }
        onProgress(1f)
    }

    private fun writeFloatMonoWav(samples: FloatArray, sampleRate: Int, dest: File) {
        val pcmLen = samples.size * 2
        val header = ByteArray(44)
        val hbb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        hbb.putInt(4, 36 + pcmLen)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        hbb.putInt(16, 16)
        hbb.putShort(20, 1)
        hbb.putShort(22, 1)
        hbb.putInt(24, sampleRate)
        hbb.putInt(28, sampleRate * 2)
        hbb.putShort(32, 2)
        hbb.putShort(34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        hbb.putInt(40, pcmLen)

        val pcm = ByteArray(pcmLen)
        val pbb = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        for (i in samples.indices) {
            pbb.putShort(i * 2, (samples[i].coerceIn(-0.99f, 0.99f) * 32767f).roundToInt().toShort())
        }
        FileOutputStream(dest).use { out ->
            out.write(header)
            out.write(pcm)
        }
    }

    private fun trimPcmSilenceWithOffset(pcmBytes: ByteArray, sampleRate: Int): Pair<ByteArray, Long> {
        if (pcmBytes.size < 128) return pcmBytes to 0L
        val totalSamples = pcmBytes.size / 2
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        val threshold = 180
        var firstSpeech = -1
        var lastSpeech = -1
        for (i in 0 until totalSamples) {
            val amp = abs(bb.getShort(i * 2).toInt())
            if (amp >= threshold) {
                if (firstSpeech < 0) firstSpeech = i
                lastSpeech = i
            }
        }
        if (firstSpeech < 0 || lastSpeech <= firstSpeech) return pcmBytes to 0L
        val pad = (sampleRate * 25) / 1000
        val startSample = (firstSpeech - pad).coerceAtLeast(0)
        val endSample = (lastSpeech + pad * 2).coerceAtMost(totalSamples)
        val leadMs = (startSample.toLong() * 1000L) / sampleRate
        val trimmed = pcmBytes.copyOfRange(startSample * 2, endSample * 2)
        return trimmed to leadMs
    }

    companion object {
        private const val TAG = "OfflineNeuralTtsEngine"
    }
}
