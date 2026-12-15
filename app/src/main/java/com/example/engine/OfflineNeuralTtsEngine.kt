package com.example.engine

import android.content.Context
import android.net.Uri
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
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
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

data class NeuralEngineUiState(
    val isKokoroBaseReady: Boolean = false,
    val isPocketBaseReady: Boolean = false,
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
    private val kokoroDir: File get() = File(rootDir, "kokoro_v1").apply { mkdirs() }
    private val pocketDir: File get() = File(rootDir, "pocket_v1").apply { mkdirs() }
    private val pocketPromptsDir: File get() = File(rootDir, "pocket_prompts").apply { mkdirs() }
    private val piperDir: File get() = File(rootDir, "piper_v1").apply { mkdirs() }
    private val clonesDir: File get() = File(rootDir, "clones").apply { mkdirs() }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val ttsMutex = Mutex()
    private val synthesisMutex = Mutex()
    private val downloadMutex = Mutex()
    private val ttsCache = LinkedHashMap<String, OfflineTts>(4, 0.75f, true)

    private val _state = MutableStateFlow(NeuralEngineUiState())
    val state: StateFlow<NeuralEngineUiState> = _state.asStateFlow()

    init {
        refreshLocalInventory()
    }

    fun setClonedVoicesFromPrefs(voices: List<ClonedVoiceProfile>) {
        _state.update { it.copy(clonedVoices = voices) }
    }

    fun refreshLocalInventory() {
        val kokoroReady = hasValidKokoroBase(kokoroDir)
        val pocketReady = hasValidPocketBase(pocketDir)

        val downloaded = buildSet {
            OfflineNeuralVoiceCatalog.ALL_VOICES.forEach { preset ->
                if (isVoiceDownloaded(preset, kokoroReady, pocketReady)) {
                    add(preset.id)
                }
            }
        }
        val totalBytes = calculateDirBytes(rootDir)
        _state.update {
            it.copy(
                isKokoroBaseReady = kokoroReady,
                isPocketBaseReady = pocketReady,
                downloadedVoiceIds = downloaded,
                storageUsedMb = (totalBytes / (1024f * 1024f))
            )
        }
    }

    fun isVoiceReadyForSynthesis(voiceOrCloneId: String?): Boolean {
        if (voiceOrCloneId.isNullOrBlank()) return false
        val cloned = _state.value.clonedVoices.firstOrNull { it.id == voiceOrCloneId }
        if (cloned != null) {
            val langPrefix = cloned.languageCode.substringBefore('-').lowercase()
            val sampleExists = cloned.sampleAudioPath.isNotBlank() && File(cloned.sampleAudioPath).exists()
            if (langPrefix == "en" && sampleExists && hasValidPocketBase(pocketDir)) {
                return true
            }
            if (isVoiceReadyForSynthesis(cloned.baseVoiceId)) return true
            return resolveAnyDownloadedPreset(cloned.languageCode, isFemale = cloned.medianF0Hz >= 162f) != null
        }
        val preset = resolvePresetOrLegacyAlias(voiceOrCloneId) ?: return false
        return isVoiceDownloaded(preset, hasValidKokoroBase(kokoroDir), hasValidPocketBase(pocketDir))
    }

    private fun resolvePresetOrLegacyAlias(voiceId: String?): NeuralVoicePreset? {
        if (voiceId.isNullOrBlank()) return null
        OfflineNeuralVoiceCatalog.findVoice(voiceId)?.let { return it }
        return when (voiceId) {
            "kokoro:em_santa" -> OfflineNeuralVoiceCatalog.findVoice("kokoro:em_alex")
            "pocket:alba_pt", "pocket:azelma_en" -> OfflineNeuralVoiceCatalog.findVoice("pocket:alba_casual")
            "pocket:marius_pt", "pocket:jean_en" -> OfflineNeuralVoiceCatalog.findVoice("pocket:bill_boerst")
            else -> null
        }
    }

    private fun isVoiceDownloaded(
        preset: NeuralVoicePreset,
        kokoroReady: Boolean,
        pocketReady: Boolean
    ): Boolean {
        return when {
            preset.isKokoroBacked -> kokoroReady
            preset.isPiperBacked -> hasValidPiperDir(File(piperDir, safeFileBase(preset.id)))
            preset.isPocketBacked -> {
                val promptName = safeFileBase(preset.id) + ".wav"
                val promptFile = File(pocketPromptsDir, promptName)
                pocketReady && promptFile.exists() && promptFile.length() > 4096L
            }
            else -> false
        }
    }

    private fun hasValidKokoroBase(dir: File): Boolean {
        val model = findModelFile(dir, "model.int8.onnx", "model.onnx") ?: return false
        val voices = File(dir, "voices.bin")
        val tokens = File(dir, "tokens.txt")
        val espeak = findEspeakDataDir(dir)
        return model.length() > 10_000_000L &&
            voices.exists() && voices.length() > 1024L &&
            tokens.exists() && tokens.length() > 50L &&
            espeak != null
    }

    private fun hasValidPocketBase(dir: File): Boolean {
        val lmFlow = findModelFile(dir, "lm_flow.int8.onnx", "lm_flow.onnx") ?: return false
        val lmMain = findModelFile(dir, "lm_main.int8.onnx", "lm_main.onnx") ?: return false
        val encoder = findModelFile(dir, "encoder.onnx", "encoder.int8.onnx") ?: return false
        val decoder = findModelFile(dir, "decoder.int8.onnx", "decoder.onnx") ?: return false
        val cond = findModelFile(dir, "text_conditioner.onnx", "text_conditioner.int8.onnx") ?: return false
        val vocab = File(dir, "vocab.json")
        val scores = File(dir, "token_scores.json")
        return lmFlow.length() > 1_000_000L &&
            lmMain.length() > 5_000_000L &&
            encoder.length() > 1_000_000L &&
            decoder.length() > 1_000_000L &&
            cond.length() > 100_000L &&
            vocab.exists() && scores.exists()
    }

    private fun hasValidPiperDir(dir: File): Boolean {
        if (!dir.exists()) return false
        val onnx = dir.listFiles()?.firstOrNull {
            it.isFile && it.name.endsWith(".onnx") && it.length() > 2_000_000L
        } ?: return false
        val tokens = File(dir, "tokens.txt")
        val espeak = findEspeakDataDir(dir)
        return onnx.exists() && tokens.exists() && tokens.length() > 20L && espeak != null
    }

    private fun findModelFile(dir: File, vararg names: String): File? {
        for (n in names) {
            val f = File(dir, n)
            if (f.exists() && f.isFile && f.length() > 0L) return f
        }
        return null
    }

    private fun findEspeakDataDir(dir: File): File? {
        val local = File(dir, "espeak-ng-data")
        if (local.isDirectory && File(local, "phontab").exists()) return local
        val nested = dir.walkTopDown().maxDepth(2)
            .firstOrNull { it.isDirectory && it.name == "espeak-ng-data" && File(it, "phontab").exists() }
        if (nested != null) return nested
        val shared = File(kokoroDir, "espeak-ng-data")
        if (shared.isDirectory && File(shared, "phontab").exists()) return shared
        return null
    }

    private fun safeFileBase(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9._-]"), "_")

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
                ensureKokoroBaseInstalledLocked(progressStart = 0.02f, progressEnd = 0.99f)
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                refreshLocalInventory()
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Kokoro multi-lang archive download failed", e)
                val msg = e.localizedMessage ?: "Falha ao baixar Kokoro-82M Multi-Lang."
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = msg)
                }
                Result.failure(e)
            }
        }
    }

    suspend fun downloadPocketBaseModel(): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = OfflineNeuralVoiceCatalog.POCKET_BASE_MODEL_ID,
                        activeDownloadProgress = 0.02f,
                        lastError = null
                    )
                }
                ensurePocketBaseInstalledLocked(progressStart = 0.02f, progressEnd = 0.99f)
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                refreshLocalInventory()
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Pocket TTS archive download failed", e)
                val msg = e.localizedMessage ?: "Falha ao baixar Pocket TTS (Kyutai)."
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = msg)
                }
                Result.failure(e)
            }
        }
    }

    suspend fun downloadVoicePack(voiceId: String): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val preset = resolvePresetOrLegacyAlias(voiceId)
                ?: return@withContext Result.failure(IllegalArgumentException("Voz neural não encontrada."))
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = voiceId,
                        activeDownloadProgress = 0.02f,
                        lastError = null
                    )
                }
                when {
                    preset.isKokoroBacked -> {
                        ensureKokoroBaseInstalledLocked(progressStart = 0.02f, progressEnd = 0.98f)
                    }
                    preset.isPiperBacked -> {
                        val archiveName = preset.piperArchiveName ?: error("Pacote Piper ausente.")
                        val targetDir = File(piperDir, safeFileBase(preset.id))
                        if (!hasValidPiperDir(targetDir)) {
                            downloadAndExtractTarBz2(
                                url = OfflineNeuralVoiceCatalog.piperArchiveUrl(archiveName),
                                destDir = targetDir,
                                progressStart = 0.02f,
                                progressEnd = 0.99f
                            )
                            // Free stale cached instance if any
                            ttsMutex.withLock {
                                ttsCache.remove("piper:${preset.id}")?.let { runCatching { it.free() } }
                            }
                        }
                    }
                    preset.isPocketBacked -> {
                        val needPocketBase = !hasValidPocketBase(pocketDir)
                        if (needPocketBase) {
                            ensurePocketBaseInstalledLocked(progressStart = 0.02f, progressEnd = 0.88f)
                        }
                        val promptPath = preset.pocketPromptPath ?: error("Prompt Pocket ausente.")
                        val destWav = File(pocketPromptsDir, "${safeFileBase(preset.id)}.wav")
                        if (!destWav.exists() || destWav.length() < 4096L) {
                            val baseFrac = if (needPocketBase) 0.88f else 0.05f
                            try {
                                downloadFileTo(OfflineNeuralVoiceCatalog.kyutaiPromptUrl(promptPath), destWav) { frac ->
                                    _state.update { it.copy(activeDownloadProgress = baseFrac + frac * (0.99f - baseFrac)) }
                                }
                            } catch (netErr: Exception) {
                                // Fallback to bundled test_wavs/bria.wav if HuggingFace prompt fails
                                val fallbackBria = File(pocketDir, "test_wavs/bria.wav")
                                if (fallbackBria.exists() && fallbackBria.length() > 4096L) {
                                    fallbackBria.copyTo(destWav, overwrite = true)
                                } else {
                                    throw netErr
                                }
                            }
                        }
                    }
                }
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                refreshLocalInventory()
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Voice download failed ($voiceId)", e)
                val msg = e.localizedMessage ?: "Erro ao baixar pacote de voz offline."
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = msg)
                }
                Result.failure(e)
            }
        }
    }

    private suspend fun ensureKokoroBaseInstalledLocked(progressStart: Float, progressEnd: Float) {
        if (hasValidKokoroBase(kokoroDir)) return
        ttsMutex.withLock {
            val keysToEvict = ttsCache.keys.filter { it.startsWith("kokoro:") }
            keysToEvict.forEach { k -> ttsCache.remove(k)?.let { runCatching { it.free() } } }
        }
        downloadAndExtractTarBz2(
            url = OfflineNeuralVoiceCatalog.KOKORO_ARCHIVE_URL,
            destDir = kokoroDir,
            progressStart = progressStart,
            progressEnd = progressEnd
        )
    }

    private suspend fun ensurePocketBaseInstalledLocked(progressStart: Float, progressEnd: Float) {
        if (hasValidPocketBase(pocketDir)) return
        ttsMutex.withLock {
            ttsCache.remove("pocket:base")?.let { runCatching { it.free() } }
        }
        downloadAndExtractTarBz2(
            url = OfflineNeuralVoiceCatalog.POCKET_ARCHIVE_URL,
            destDir = pocketDir,
            progressStart = progressStart,
            progressEnd = progressEnd
        )
    }

    suspend fun deleteVoicePack(voiceId: String) = withContext(Dispatchers.IO) {
        val preset = resolvePresetOrLegacyAlias(voiceId) ?: return@withContext
        when {
            preset.isPiperBacked -> {
                ttsMutex.withLock {
                    ttsCache.remove("piper:${preset.id}")?.let { runCatching { it.free() } }
                }
                runCatching { File(piperDir, safeFileBase(preset.id)).deleteRecursively() }
            }
            preset.isPocketBacked -> {
                runCatching { File(pocketPromptsDir, "${safeFileBase(preset.id)}.wav").delete() }
            }
            preset.isKokoroBacked -> {
                // Kokoro multi-lang shares the unified base package; removing one notifies inventory cleanly
                // without breaking sibling Kokoro speakers unless base itself is removed.
            }
        }
        refreshLocalInventory()
    }

    suspend fun deleteKokoroBaseModel() = withContext(Dispatchers.IO) {
        ttsMutex.withLock {
            val keys = ttsCache.keys.filter { it.startsWith("kokoro:") }
            keys.forEach { k -> ttsCache.remove(k)?.let { runCatching { it.free() } } }
        }
        runCatching { kokoroDir.deleteRecursively() }
        kokoroDir.mkdirs()
        refreshLocalInventory()
    }

    suspend fun deletePocketBaseModel() = withContext(Dispatchers.IO) {
        ttsMutex.withLock {
            ttsCache.remove("pocket:base")?.let { runCatching { it.free() } }
        }
        runCatching { pocketDir.deleteRecursively() }
        runCatching { pocketPromptsDir.deleteRecursively() }
        pocketDir.mkdirs()
        pocketPromptsDir.mkdirs()
        refreshLocalInventory()
    }

    suspend fun cloneVoiceFromAudioUri(
        voiceName: String,
        languageCode: String,
        sourceUri: Uri,
        referenceText: String = ""
    ): Result<ClonedVoiceProfile> = withContext(Dispatchers.IO) {
        val decoded = VoiceCloningAnalyzer.decodeAudioUriToMono24k(appContext, sourceUri)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Não foi possível decodificar o áudio selecionado. Tente WAV, MP3 ou M4A.")
            )
        createClonedProfileFromSamples(
            voiceName = voiceName,
            languageCode = languageCode,
            samples24k = decoded.first,
            referenceText = referenceText
        )
    }

    suspend fun cloneVoiceFromSamples(
        voiceName: String,
        languageCode: String,
        samples24k: FloatArray,
        referenceText: String = ""
    ): Result<ClonedVoiceProfile> = withContext(Dispatchers.IO) {
        val cleaned = VoiceCloningAnalyzer.preprocessReferenceAudioForCloning(
            samples = samples24k,
            srcRate = VoiceCloningAnalyzer.TARGET_SAMPLE_RATE
        )
        createClonedProfileFromSamples(
            voiceName = voiceName,
            languageCode = languageCode,
            samples24k = cleaned,
            referenceText = referenceText
        )
    }

    private fun createClonedProfileFromSamples(
        voiceName: String,
        languageCode: String,
        samples24k: FloatArray,
        referenceText: String = ""
    ): Result<ClonedVoiceProfile> {
        if (samples24k.size < VoiceCloningAnalyzer.TARGET_SAMPLE_RATE / 2) {
            return Result.failure(IllegalArgumentException("Amostra muito curta (mínimo 1 segundo de fala limpa)."))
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
        val basePreset = resolveAnyDownloadedPreset(languageCode, isFemale = isLikelyFemale)
            ?: OfflineNeuralVoiceCatalog.ALL_VOICES
                .filter { it.languageCode.substringBefore('-').equals(langPrefix, ignoreCase = true) }
                .sortedByDescending {
                    val genderMatch = if (isLikelyFemale) it.gender.contains("Feminina", ignoreCase = true)
                    else it.gender.contains("Masculina", ignoreCase = true)
                    val engineBonus = when {
                        langPrefix == "en" && it.isPocketBacked -> 4
                        it.isKokoroBacked -> 3
                        else -> 1
                    }
                    (if (genderMatch) 4 else 0) + engineBonus
                }
                .firstOrNull()
            ?: OfflineNeuralVoiceCatalog.ALL_VOICES.first()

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
            referenceText = referenceText.trim().take(240),
            styleEmbedding256 = emptyList()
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
                val rawText = text.trim()
                if (rawText.isEmpty()) {
                    return@withContext Result.success(ByteArray(0) to 0L)
                }

                val clonedProfile = _state.value.clonedVoices.firstOrNull { it.id == voiceOrCloneId }
                val langCode = clonedProfile?.languageCode
                    ?: resolvePresetOrLegacyAlias(voiceOrCloneId)?.languageCode
                    ?: "pt-BR"
                val langPrefix = langCode.substringBefore('-').lowercase()

                // Pre-inference text normalization
                val normalizedText = prepareTextForInference(rawText, langPrefix)
                if (normalizedText.isEmpty()) {
                    return@withContext Result.success(ByteArray(0) to 0L)
                }

                // True zero-shot English Pocket TTS cloning when a cloned EN voice + Pocket base exist
                if (clonedProfile != null && langPrefix == "en" && hasValidPocketBase(pocketDir)) {
                    val sampleFile = File(clonedProfile.sampleAudioPath)
                    if (sampleFile.exists() && sampleFile.length() > 1024L) {
                        val refFloats24k = loadWavAsPreprocessed24k(sampleFile)
                        if (refFloats24k != null && refFloats24k.isNotEmpty()) {
                            return@withContext runPocketSynthesisPipeline(
                                normalizedText = normalizedText,
                                referenceAudio24k = refFloats24k,
                                referenceText = clonedProfile.referenceText,
                                speed = (speechRate * clonedProfile.cadenceRate).coerceIn(0.65f, 1.85f),
                                userPitch = pitch
                            )
                        }
                    }
                }

                val effectivePreset = if (clonedProfile != null) {
                    val isFem = clonedProfile.medianF0Hz >= 162f
                    resolvePresetOrLegacyAlias(clonedProfile.baseVoiceId)
                        ?.takeIf { isVoiceDownloaded(it, hasValidKokoroBase(kokoroDir), hasValidPocketBase(pocketDir)) }
                        ?: resolveAnyDownloadedPreset(clonedProfile.languageCode, isFemale = isFem)
                        ?: resolvePresetOrLegacyAlias(clonedProfile.baseVoiceId)
                } else {
                    resolvePresetOrLegacyAlias(voiceOrCloneId)
                } ?: return@withContext Result.failure(
                    IllegalStateException("Voz neural não encontrada: $voiceOrCloneId")
                )

                val clauses = OfflineNeuralPhonemizer.splitNeuralClauses(normalizedText, maxChars = 260)
                if (clauses.isEmpty()) return@withContext Result.success(ByteArray(0) to 0L)

                val effectiveRate = (speechRate * (clonedProfile?.cadenceRate ?: 1.0f)).coerceIn(0.60f, 2.0f)

                if (effectivePreset.isPocketBacked && clonedProfile == null) {
                    val promptWav = File(pocketPromptsDir, "${safeFileBase(effectivePreset.id)}.wav")
                    val fallbackBria = File(pocketDir, "test_wavs/bria.wav")
                    val refFile = when {
                        promptWav.exists() && promptWav.length() > 2048L -> promptWav
                        fallbackBria.exists() && fallbackBria.length() > 2048L -> fallbackBria
                        else -> error("Áudio de referência Pocket TTS não baixado para ${effectivePreset.displayName}.")
                    }
                    val refFloats24k = loadWavAsPreprocessed24k(refFile)
                        ?: error("Falha ao carregar áudio de referência Kyutai Pocket.")
                    return@withContext runPocketSynthesisPipeline(
                        normalizedText = normalizedText,
                        referenceAudio24k = refFloats24k,
                        referenceText = "",
                        speed = effectiveRate,
                        userPitch = pitch
                    )
                }

                val tts = when {
                    effectivePreset.isKokoroBacked -> getOrCreateKokoroTts(effectivePreset.kokoroLang)
                    effectivePreset.isPiperBacked -> getOrCreatePiperTts(effectivePreset)
                    else -> error("Modelo offline não suportado: ${effectivePreset.id}")
                }

                val sid = if (effectivePreset.isKokoroBacked) {
                    val maxSid = (tts.numSpeakers() - 1).coerceAtLeast(0)
                    effectivePreset.kokoroSid.coerceIn(0, maxSid)
                } else 0

                val nativeRate = tts.sampleRate().takeIf { it > 0 } ?: 24_000
                val allFloats = ArrayList<Float>(clauses.size * nativeRate * 2)

                for (clause in clauses) {
                    val generated = tts.generate(text = clause, sid = sid, speed = effectiveRate)
                    val chunk = generated.samples
                    if (chunk.isNotEmpty()) {
                        for (s in chunk) allFloats.add(s)
                        val pauseSamples = (nativeRate * 0.09f).roundToInt()
                        repeat(pauseSamples) { allFloats.add(0f) }
                    }
                }

                if (allFloats.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Áudio neural vazio gerado."))
                }

                var monoFloat = allFloats.toFloatArray()
                // Only apply timbre/pitch shaping for user clones or explicit user pitch slider change.
                // Preset voices keep 100% pure model output!
                val pitchMul = if (clonedProfile != null) {
                    (pitch * clonedProfile.pitchRatio).coerceIn(0.72f, 1.42f)
                } else {
                    pitch.coerceIn(0.72f, 1.42f)
                }
                val needsShaping = clonedProfile != null || abs(pitchMul - 1.0f) >= 0.025f
                if (needsShaping) {
                    val brightness = clonedProfile?.brightnessTilt ?: 0.5f
                    monoFloat = VoiceCloningAnalyzer.applyZeroShotTimbreShaping(
                        pcm = monoFloat,
                        sampleRate = nativeRate,
                        pitchRatio = pitchMul,
                        brightnessTilt = brightness
                    )
                }

                Result.success(finalizeNativeFloatToTrimmed48kPcm(monoFloat, nativeRate))
            } catch (e: Exception) {
                Log.e(TAG, "Offline neural synthesis failed ($voiceOrCloneId)", e)
                Result.failure(e)
            }
        }
    }

    private suspend fun runPocketSynthesisPipeline(
        normalizedText: String,
        referenceAudio24k: FloatArray,
        referenceText: String,
        speed: Float,
        userPitch: Float
    ): Result<Pair<ByteArray, Long>> {
        val tts = getOrCreatePocketTts()
        val nativeRate = tts.sampleRate().takeIf { it > 0 } ?: 24_000
        val clauses = OfflineNeuralPhonemizer.splitNeuralClauses(normalizedText, maxChars = 220)
        if (clauses.isEmpty()) return Result.success(ByteArray(0) to 0L)

        val allFloats = ArrayList<Float>(clauses.size * nativeRate * 2)
        val genCfg = GenerationConfig(
            silenceScale = 0.2f,
            speed = speed.coerceIn(0.65f, 1.85f),
            sid = 0,
            referenceAudio = referenceAudio24k,
            referenceSampleRate = VoiceCloningAnalyzer.TARGET_SAMPLE_RATE,
            referenceText = referenceText.trim(),
            numSteps = 5
        )
        for (clause in clauses) {
            val generated = tts.generateWithConfig(text = clause, config = genCfg)
            val chunk = generated.samples
            if (chunk.isNotEmpty()) {
                for (s in chunk) allFloats.add(s)
                val pauseSamples = (nativeRate * 0.08f).roundToInt()
                repeat(pauseSamples) { allFloats.add(0f) }
            }
        }
        if (allFloats.isEmpty()) {
            return Result.failure(IllegalStateException("Áudio Pocket TTS vazio gerado."))
        }
        var monoFloat = allFloats.toFloatArray()
        if (abs(userPitch - 1.0f) >= 0.025f) {
            monoFloat = VoiceCloningAnalyzer.applyZeroShotTimbreShaping(
                pcm = monoFloat,
                sampleRate = nativeRate,
                pitchRatio = userPitch.coerceIn(0.72f, 1.42f),
                brightnessTilt = 0.5f
            )
        }
        return Result.success(finalizeNativeFloatToTrimmed48kPcm(monoFloat, nativeRate))
    }

    private fun finalizeNativeFloatToTrimmed48kPcm(
        nativeFloat: FloatArray,
        nativeRate: Int
    ): Pair<ByteArray, Long> {
        val normalized = normalizeOutputGain(nativeFloat)
        val resampled48k = VoiceCloningAnalyzer.resampleCubicMono(normalized, nativeRate, 48_000)
        val pcmBytes = ByteArray(resampled48k.size * 2)
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in resampled48k.indices) {
            val s = (resampled48k[i].coerceIn(-0.99f, 0.99f) * 32767f).roundToInt().toShort()
            bb.putShort(i * 2, s)
        }
        return trimPcmSilenceWithOffset(pcmBytes, 48_000)
    }

    private fun normalizeOutputGain(samples: FloatArray): FloatArray {
        if (samples.isEmpty()) return samples
        var peak = 0f
        for (v in samples) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        if (peak <= 0.01f) return samples
        val gain = if (peak > 0.96f) 0.92f / peak else if (peak < 0.45f) (0.78f / peak).coerceAtMost(2.5f) else 1f
        if (abs(gain - 1f) < 0.04f) return samples
        return FloatArray(samples.size) { i -> (samples[i] * gain).coerceIn(-0.97f, 0.97f) }
    }

    private fun prepareTextForInference(rawText: String, langPrefix: String): String {
        return when (langPrefix) {
            "pt" -> PortuguesePhonemizer.normalizePortugueseTextForTts(rawText)
            "en" -> MultilingualPhonemizer.normalizeEnglishTextForTts(rawText)
            else -> rawText
                .replace(Regex("(^|\\n)\\s*[—–-]\\s+"), "$1")
                .replace(Regex("\\s+[—–]\\s+"), ", ")
                .replace('—', ',')
                .replace('–', ',')
                .replace('“', '"')
                .replace('”', '"')
                .replace('’', '\'')
                .replace('‘', '\'')
                .replace("...", "…")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }

    private fun resolveAnyDownloadedPreset(languageCode: String, isFemale: Boolean = true): NeuralVoicePreset? {
        val ready = _state.value.downloadedVoiceIds
        val prefix = languageCode.substringBefore('-').lowercase()
        return OfflineNeuralVoiceCatalog.ALL_VOICES
            .filter { it.id in ready && it.languageCode.substringBefore('-').equals(prefix, ignoreCase = true) }
            .sortedByDescending {
                val genderMatch = if (isFemale) it.gender.contains("Feminina", ignoreCase = true)
                else it.gender.contains("Masculina", ignoreCase = true)
                (if (genderMatch) 4 else 0) + (if (it.isKokoroBacked) 2 else 1)
            }
            .firstOrNull()
            ?: OfflineNeuralVoiceCatalog.ALL_VOICES.firstOrNull { it.id in ready }
    }

    private suspend fun getOrCreateKokoroTts(kokoroLang: String): OfflineTts = ttsMutex.withLock {
        val normLang = kokoroLang.ifBlank { "pt-br" }.lowercase()
        val cacheKey = "kokoro:$normLang"
        ttsCache[cacheKey]?.let { return it }

        if (!hasValidKokoroBase(kokoroDir)) {
            error("Base Kokoro-82M ainda não foi baixada.")
        }

        val modelFile = findModelFile(kokoroDir, "model.int8.onnx", "model.onnx")!!
        val voicesFile = File(kokoroDir, "voices.bin")
        val tokensFile = File(kokoroDir, "tokens.txt")
        val espeakDir = findEspeakDataDir(kokoroDir)
            ?: error("Diretório espeak-ng-data ausente no pacote Kokoro.")

        // Pass ONLY language-matched lexicons so English words ("no", "do", "me", "para")
        // never override Portuguese G2P via espeak-ng!
        val lexiconFiles = when (normLang) {
            "en-us" -> listOf("lexicon-us-en.txt")
            "en-gb" -> listOf("lexicon-gb-en.txt")
            "zh", "cmn" -> listOf("lexicon-zh.txt")
            else -> emptyList()
        }.mapNotNull { name ->
            File(kokoroDir, name).takeIf { it.exists() && it.length() > 0L }?.absolutePath
        }.joinToString(",")

        val dictDir = if (normLang == "zh" || normLang == "cmn") {
            File(kokoroDir, "dict").takeIf { it.isDirectory }?.absolutePath.orEmpty()
        } else ""

        val ruleFsts = if (normLang == "zh" || normLang == "cmn") {
            listOf("phone-zh.fst", "date-zh.fst", "number-zh.fst")
                .mapNotNull { name -> File(kokoroDir, name).takeIf { it.exists() }?.absolutePath }
                .joinToString(",")
        } else ""

        evictCacheIfFull()

        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = modelFile.absolutePath,
                    voices = voicesFile.absolutePath,
                    tokens = tokensFile.absolutePath,
                    dataDir = espeakDir.absolutePath,
                    lexicon = lexiconFiles,
                    lang = normLang,
                    dictDir = dictDir,
                    lengthScale = 1.0f
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu"
            ),
            ruleFsts = ruleFsts,
            maxNumSentences = 1,
            silenceScale = 0.25f
        )

        val instance = OfflineTts(assetManager = null, config = config)
        ttsCache[cacheKey] = instance
        instance
    }

    private suspend fun getOrCreatePiperTts(preset: NeuralVoicePreset): OfflineTts = ttsMutex.withLock {
        val cacheKey = "piper:${preset.id}"
        ttsCache[cacheKey]?.let { return it }

        val dir = File(piperDir, safeFileBase(preset.id))
        if (!hasValidPiperDir(dir)) {
            error("Pacote de voz '${preset.displayName}' ainda não foi baixado.")
        }

        val onnxFile = dir.listFiles()?.firstOrNull {
            it.isFile && it.name.endsWith(".onnx") && it.length() > 2_000_000L
        } ?: error("Arquivo .onnx ausente em ${dir.name}")
        val tokensFile = File(dir, "tokens.txt")
        val espeakDir = findEspeakDataDir(dir)
            ?: error("Diretório espeak-ng-data ausente em ${dir.name}")
        val lexiconFile = File(dir, "lexicon.txt").takeIf { it.exists() && it.length() > 0L }

        evictCacheIfFull()

        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = onnxFile.absolutePath,
                    lexicon = lexiconFile?.absolutePath.orEmpty(),
                    tokens = tokensFile.absolutePath,
                    dataDir = espeakDir.absolutePath,
                    noiseScale = 0.667f,
                    noiseScaleW = 0.8f,
                    lengthScale = 1.0f
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu"
            ),
            maxNumSentences = 1,
            silenceScale = 0.25f
        )

        val instance = OfflineTts(assetManager = null, config = config)
        ttsCache[cacheKey] = instance
        instance
    }

    private suspend fun getOrCreatePocketTts(): OfflineTts = ttsMutex.withLock {
        val cacheKey = "pocket:base"
        ttsCache[cacheKey]?.let { return it }

        if (!hasValidPocketBase(pocketDir)) {
            error("Base Kyutai Pocket TTS ainda não foi baixada.")
        }

        val lmFlow = findModelFile(pocketDir, "lm_flow.int8.onnx", "lm_flow.onnx")!!
        val lmMain = findModelFile(pocketDir, "lm_main.int8.onnx", "lm_main.onnx")!!
        val encoder = findModelFile(pocketDir, "encoder.onnx", "encoder.int8.onnx")!!
        val decoder = findModelFile(pocketDir, "decoder.int8.onnx", "decoder.onnx")!!
        val cond = findModelFile(pocketDir, "text_conditioner.onnx", "text_conditioner.int8.onnx")!!
        val vocab = File(pocketDir, "vocab.json")
        val scores = File(pocketDir, "token_scores.json")

        evictCacheIfFull()

        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                pocket = OfflineTtsPocketModelConfig(
                    lmFlow = lmFlow.absolutePath,
                    lmMain = lmMain.absolutePath,
                    encoder = encoder.absolutePath,
                    decoder = decoder.absolutePath,
                    textConditioner = cond.absolutePath,
                    vocabJson = vocab.absolutePath,
                    tokenScoresJson = scores.absolutePath
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu"
            ),
            maxNumSentences = 1,
            silenceScale = 0.2f
        )

        val instance = OfflineTts(assetManager = null, config = config)
        ttsCache[cacheKey] = instance
        instance
    }

    private fun evictCacheIfFull() {
        while (ttsCache.size >= 2) {
            val eldestKey = ttsCache.keys.firstOrNull() ?: break
            ttsCache.remove(eldestKey)?.let { old -> runCatching { old.free() } }
        }
    }

    private fun loadWavAsPreprocessed24k(wavFile: File): FloatArray? {
        return runCatching {
            val bytes = wavFile.readBytes()
            val wav = AudioExportEngine.parseWavPcm(bytes) ?: return@runCatching null
            if (wav.samples.isEmpty() || wav.sampleRate <= 0) return@runCatching null
            val mono = AudioExportEngine.downmixToMono(wav.samples, wav.channels)
            val floats = FloatArray(mono.size) { i -> mono[i] / 32768f }
            VoiceCloningAnalyzer.preprocessReferenceAudioForCloning(
                samples = floats,
                srcRate = wav.sampleRate,
                targetSampleRate = VoiceCloningAnalyzer.TARGET_SAMPLE_RATE
            )
        }.getOrNull()
    }

    private fun downloadAndExtractTarBz2(
        url: String,
        destDir: File,
        progressStart: Float,
        progressEnd: Float
    ) {
        val archiveFile = File(destDir.parentFile, "${destDir.name}.tar.bz2")
        val downloadSpan = (progressEnd - progressStart) * 0.80f
        downloadFileTo(url, archiveFile) { frac ->
            _state.update { it.copy(activeDownloadProgress = progressStart + frac * downloadSpan) }
        }

        _state.update { it.copy(activeDownloadProgress = progressStart + downloadSpan + 0.02f) }
        val stagingDir = File(destDir.parentFile, "${destDir.name}.staging")
        if (stagingDir.exists()) stagingDir.deleteRecursively()
        stagingDir.mkdirs()

        try {
            BufferedInputStream(FileInputStream(archiveFile), 65_536).use { rawIn ->
                BZip2CompressorInputStream(rawIn, true).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val stagingCanonical = stagingDir.canonicalPath
                        val buffer = ByteArray(32_768)
                        while (true) {
                            val entry = tarIn.nextEntry ?: break
                            val rawName = entry.name.replace('\\', '/').trimStart('/')
                            if (rawName.isBlank()) continue
                            val firstSlash = rawName.indexOf('/')
                            val stripped = if (firstSlash > 0) rawName.substring(firstSlash + 1) else rawName
                            if (stripped.isBlank() || stripped == ".") continue

                            val outFile = File(stagingDir, stripped)
                            val outCanonical = outFile.canonicalPath
                            if (!outCanonical.startsWith("$stagingCanonical${File.separator}") && outCanonical != stagingCanonical) {
                                continue // ZipSlip guard
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val read = tarIn.read(buffer)
                                        if (read <= 0) break
                                        fos.write(buffer, 0, read)
                                    }
                                    fos.flush()
                                }
                            }
                        }
                    }
                }
            }
            if (destDir.exists()) destDir.deleteRecursively()
            if (!stagingDir.renameTo(destDir)) {
                stagingDir.copyRecursively(destDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            _state.update { it.copy(activeDownloadProgress = progressEnd) }
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            throw e
        } finally {
            runCatching { archiveFile.delete() }
        }
    }

    private fun downloadFileTo(url: String, dest: File, onProgress: (Float) -> Unit) {
        dest.parentFile?.mkdirs()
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
        dest.parentFile?.mkdirs()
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
