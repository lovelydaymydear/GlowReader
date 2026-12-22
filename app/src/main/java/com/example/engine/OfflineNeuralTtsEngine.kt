package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.BuildConfig
import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import com.example.engine.kitten.KittenTtsEngine
import com.example.engine.kitten.KittenVoicePack
import com.example.engine.kitten.KittenWordTiming
import com.example.engine.paradee.ParadeeTtsEngine
import com.example.engine.paradee.ParadeeVoicePack
import com.example.engine.phonon.PhononModelImportHelper
import com.example.engine.phonon.PhononNativeSupport
import com.example.engine.phonon.PhononPickedFileKind
import com.example.engine.phonon.PhononTTS
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import android.os.SystemClock
import org.json.JSONArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class NeuralEngineUiState(
    val isKokoroBaseReady: Boolean = false,
    val isKokoroInt8Installed: Boolean = false,
    val isParadeePtBrReady: Boolean = false,
    val isParadeeMultiReady: Boolean = false,
    val paradeePtBrInstalledCount: Int = 0,
    val isKittenBaseReady: Boolean = false,
    val phononReadyLangs: Set<String> = emptySet(),
    val isPhononMultilingualReady: Boolean = false,
    val downloadedVoiceIds: Set<String> = emptySet(),
    val activeDownloadId: String? = null,
    val activeDownloadProgress: Float = 0f,
    val partialDownloadProgress: Map<String, Float> = emptyMap(),
    val hasPhononHfToken: Boolean = false,
    val storageUsedMb: Float = 0f,
    val lastError: String? = null
)

class OfflineNeuralTtsEngine(context: Context) {

    private val appContext: Context = context.applicationContext
    private val phononAuthPrefs by lazy {
        appContext.getSharedPreferences("glowreader_phonon_auth", Context.MODE_PRIVATE)
    }
    private val rootDir: File get() = File(appContext.filesDir, "neural_tts").apply { mkdirs() }
    private val kokoroDir: File get() = File(rootDir, "kokoro_v1").apply { mkdirs() }
    private val paradeeRootDir: File get() = File(rootDir, "paradee").apply { mkdirs() }
    private val paradeeEngineCache = LinkedHashMap<String, ParadeeTtsEngine>(3, 0.75f, true)
    private val piperDir: File get() = File(rootDir, "piper_v1").apply { mkdirs() }
    private val phononRootDir: File get() = File(rootDir, "phonon").apply { mkdirs() }
    private val phononTtsCache = LinkedHashMap<String, PhononTTS>(2, 0.75f, true)
    private val kittenRootDir: File get() = File(rootDir, "kitten").apply { mkdirs() }
    private val kittenEngineCache = LinkedHashMap<String, KittenTtsEngine>(2, 0.75f, true)

    private val httpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(12, 60, TimeUnit.SECONDS))
            .retryOnConnectionFailure(true)
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val ttsMutex = Mutex()
    private val synthesisMutex = Mutex()
    private val synthesisLocks = ConcurrentHashMap<String, Mutex>()
    private val downloadMutex = Mutex()
    private val kittenWordTimingsCache = ConcurrentHashMap<String, List<KittenWordTiming>>()
    private val livePlaybackPriorityCount = AtomicInteger(0)
    private val livePlaybackPriorityByLock = ConcurrentHashMap<String, AtomicInteger>()
    @Volatile
    private var activeDownloadJob: Job? = null
    private val ttsCache = LinkedHashMap<String, OfflineTts>(4, 0.75f, true)

    private val _state = MutableStateFlow(NeuralEngineUiState())
    val state: StateFlow<NeuralEngineUiState> = _state.asStateFlow()

    init {
        // Reclaim storage left over from removed Pocket TTS and voice cloning features.
        runCatching {
            File(rootDir, "pocket_v1").deleteRecursively()
            File(rootDir, "pocket_prompts").deleteRecursively()
            File(rootDir, "clones").deleteRecursively()
            rootDir.listFiles()?.filter { it.name.startsWith("pocket_lang_") }?.forEach {
                it.deleteRecursively()
            }
        }
        refreshLocalInventory()
    }

    fun refreshLocalInventory() {
        unwrapNestedModelRootIfNeeded(kokoroDir, listOf("model.int8.onnx", "model.onnx", "voices.bin"))
        val kokoroReady = hasValidKokoroBase(kokoroDir)
        val kokoroInt8 = hasKokoroInt8Model(kokoroDir)
        val paradeePtVoices = OfflineNeuralVoiceCatalog.paradeeVoicesForPack(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR)
        val paradeePtInstalledCount = paradeePtVoices.count { hasValidParadeeVoice(it) }
        val paradeePtReady = paradeePtVoices.isNotEmpty() && paradeePtInstalledCount == paradeePtVoices.size
        val paradeeMultiVoices = OfflineNeuralVoiceCatalog.paradeeVoicesForPack(OfflineNeuralVoiceCatalog.PARADEE_PACK_MULTI)
        val paradeeMultiReady = paradeeMultiVoices.isNotEmpty() && paradeeMultiVoices.all { hasValidParadeeVoice(it) }
        val kittenLang = OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG
        val kittenReady = KittenTtsEngine.isValidDir(kittenModelDir(kittenLang), kittenLang)
        val phononMultiDir = phononMultilingualDir()
        val phononMultiReady = hasValidPhononModel(phononMultiDir)
        val phononMultiLangs = if (phononMultiReady) installedPhononLanguages(phononMultiDir) else emptySet()
        val phononReadyLangs = buildSet {
            addAll(phononMultiLangs)
            OfflineNeuralVoiceCatalog.PHONON_SUPPORTED_LANGS
                .filter { hasValidPhononModel(phononModelDir(it)) }
                .forEach { add(it) }
        }

        val downloaded = buildSet {
            OfflineNeuralVoiceCatalog.ALL_VOICES.forEach { preset ->
                if (isVoiceDownloaded(preset, kokoroReady)) {
                    add(preset.id)
                }
            }
        }
        val partialDownloads = scanPartialDownloadProgress(
            kokoroReady = kokoroReady && kokoroInt8,
            kittenReady = kittenReady,
            phononReadyLangs = phononReadyLangs,
            paradeePtReady = paradeePtReady,
            paradeeMultiReady = paradeeMultiReady,
            downloadedVoiceIds = downloaded
        )
        val totalBytes = calculateDirBytes(rootDir)
        _state.update {
            it.copy(
                isKokoroBaseReady = kokoroReady,
                isKokoroInt8Installed = kokoroInt8,
                isParadeePtBrReady = paradeePtReady,
                isParadeeMultiReady = paradeeMultiReady,
                paradeePtBrInstalledCount = paradeePtInstalledCount,
                isKittenBaseReady = kittenReady,
                phononReadyLangs = phononReadyLangs,
                isPhononMultilingualReady = phononMultiReady,
                hasPhononHfToken = phononHfToken().isNotBlank(),
                downloadedVoiceIds = downloaded,
                partialDownloadProgress = partialDownloads,
                storageUsedMb = (totalBytes / (1024f * 1024f))
            )
        }
    }

    private fun scanPartialDownloadProgress(
        kokoroReady: Boolean,
        kittenReady: Boolean,
        phononReadyLangs: Set<String>,
        paradeePtReady: Boolean,
        paradeeMultiReady: Boolean,
        downloadedVoiceIds: Set<String>
    ): Map<String, Float> {
        val partials = LinkedHashMap<String, Float>()
        if (!kokoroReady) {
            partialArchiveProgress(kokoroDir)?.let { partials[OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID] = it }
        }
        val kittenLang = OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG
        if (!kittenReady) {
            val weights = listOf(
                "vocab.json" to 0.01f,
                OfflineNeuralVoiceCatalog.kittenVoicesFile(kittenLang) to 0.10f,
                OfflineNeuralVoiceCatalog.kittenModelFile(kittenLang) to 0.89f
            )
            partialStagingProgress(File(kittenRootDir, "kitten-$kittenLang.staging"), weights)?.let {
                partials[OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID] = it
            }
        }
        val phononDefault = OfflineNeuralVoiceCatalog.PHONON_DEFAULT_LANG
        if (phononDefault !in phononReadyLangs) {
            val weights = listOf(
                "config.json" to 0.02f,
                "tokenizer.json" to 0.06f,
                "model.q8.gguf" to 0.90f,
                "default-voice.safetensors" to 0.02f
            )
            partialStagingProgress(File(phononRootDir, "phonon-$phononDefault.staging"), weights)?.let {
                partials[OfflineNeuralVoiceCatalog.phononBaseModelId(phononDefault)] = it
            }
        }
        if (!paradeePtReady) {
            partialParadeeProgress(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR)?.let {
                partials[OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID] = it
            }
        }
        if (!paradeeMultiReady) {
            partialParadeeProgress(OfflineNeuralVoiceCatalog.PARADEE_PACK_MULTI)?.let {
                partials[OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID] = it
            }
        }
        OfflineNeuralVoiceCatalog.ALL_VOICES.forEach { preset ->
            if (preset.id in downloadedVoiceIds) return@forEach
            if (preset.isPiperBacked) {
                partialArchiveProgress(File(piperDir, safeFileBase(preset.id)))?.let {
                    partials[preset.id] = it
                }
            }
        }
        return partials
    }

    private fun partialArchiveProgress(destDir: File): Float? {
        val archive = File(destDir.parentFile, "${destDir.name}.tar.bz2")
        if (archive.isFile && archive.length() > 0L) return 0.80f
        val (downloaded, total) = ResumableDownloadCheckpoint.readPartialBytes(archive) ?: return null
        if (total <= 0L || downloaded <= 0L) return null
        return ((downloaded.toDouble() / total.toDouble()).toFloat() * 0.80f).coerceIn(0.01f, 0.79f)
    }

    private fun partialStagingProgress(stagingDir: File, weights: List<Pair<String, Float>>): Float? {
        if (!stagingDir.isDirectory) return null
        var sum = 0f
        var anyFound = false
        for ((name, weight) in weights) {
            val file = File(stagingDir, name)
            val part = ResumableDownloadCheckpoint.partFileForDest(file)
            if (file.isFile && file.length() > 0L && !part.exists()) {
                sum += weight
                anyFound = true
            } else {
                ResumableDownloadCheckpoint.readPartialBytes(file)?.let { (d, t) ->
                    if (t > 0L) {
                        sum += weight * (d.toFloat() / t.toFloat()).coerceIn(0f, 1f)
                        anyFound = true
                    }
                }
            }
        }
        return if (anyFound && sum > 0.005f) sum.coerceIn(0.01f, 0.99f) else null
    }

    private fun partialParadeeProgress(packKey: String): Float? {
        val dir = paradeePackDir(packKey)
        if (!dir.isDirectory) return null
        val models = OfflineNeuralVoiceCatalog.paradeeVoicesForPack(packKey)
            .mapNotNull { it.paradeeModelFile?.takeIf { f -> f.isNotBlank() } }
            .distinct()
        if (models.isEmpty()) return null
        val perModel = 1f / models.size
        var sum = 0f
        var hasPartFile = false
        var installed = 0
        for (name in models) {
            val file = File(dir, name)
            val part = ResumableDownloadCheckpoint.partFileForDest(file)
            if (file.isFile && file.length() >= ParadeeTtsEngine.MIN_MODEL_BYTES && !part.exists()) {
                sum += perModel
                installed++
            } else {
                ResumableDownloadCheckpoint.readPartialBytes(file)?.let { (d, t) ->
                    if (t > 0L) {
                        sum += perModel * (d.toFloat() / t.toFloat()).coerceIn(0f, 1f)
                        hasPartFile = true
                    }
                }
            }
        }
        if (installed == models.size) return null
        if (!hasPartFile && installed == 0) return null
        return sum.coerceIn(0.01f, 0.99f)
    }

    private fun deleteArchiveArtifacts(destDir: File) {
        val archive = File(destDir.parentFile, "${destDir.name}.tar.bz2")
        ResumableDownloadCheckpoint.deletePartAndMeta(archive)
        runCatching { archive.delete() }
        runCatching { File(destDir.parentFile, "${destDir.name}.staging").deleteRecursively() }
    }

    private fun deleteParadeePartArtifacts(dir: File) {
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { f ->
            if (f.name.endsWith(".part") || f.name.endsWith(".part.meta") || f.name.endsWith(".part.meta.tmp")) {
                runCatching { f.delete() }
            }
        }
    }

    suspend fun discardPartialDownload(downloadId: String) = withContext(Dispatchers.IO) {
        if (_state.value.activeDownloadId == downloadId) return@withContext
        when {
            downloadId == OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID -> deleteArchiveArtifacts(kokoroDir)
            downloadId == OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID -> {
                val lang = OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG
                runCatching { File(kittenRootDir, "kitten-$lang.staging").deleteRecursively() }
            }
            downloadId == OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID -> {
                deleteParadeePartArtifacts(paradeePackDir(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR))
            }
            downloadId == OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID -> {
                deleteParadeePartArtifacts(paradeePackDir(OfflineNeuralVoiceCatalog.PARADEE_PACK_MULTI))
            }
            downloadId.startsWith("__phonon_base_") -> {
                val lang = downloadId.removePrefix("__phonon_base_").removeSuffix("__").lowercase(Locale.US)
                if (lang.isNotBlank()) runCatching { File(phononRootDir, "phonon-$lang.staging").deleteRecursively() }
            }
            else -> {
                val preset = resolvePresetOrLegacyAlias(downloadId)
                if (preset != null && preset.isPiperBacked) {
                    deleteArchiveArtifacts(File(piperDir, safeFileBase(preset.id)))
                }
            }
        }
        refreshLocalInventory()
    }

    fun kokoroPrecisionTag(): String = when {
        hasKokoroInt8Model(kokoroDir) -> "int8"
        isKokoroLegacyFp32Directory(kokoroDir) -> "fp32"
        else -> "none"
    }

    fun isVoiceReadyForSynthesis(voiceOrCloneId: String?): Boolean {
        if (voiceOrCloneId.isNullOrBlank()) return false
        val preset = resolvePresetOrLegacyAlias(voiceOrCloneId) ?: return false
        return isVoiceDownloaded(preset, hasValidKokoroBase(kokoroDir))
    }

    private fun resolvePresetOrLegacyAlias(voiceId: String?): NeuralVoicePreset? =
        OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(voiceId)

    private fun isVoiceDownloaded(
        preset: NeuralVoicePreset,
        kokoroReady: Boolean
    ): Boolean {
        return when {
            preset.isKokoroBacked -> kokoroReady
            preset.isParadeeBacked -> hasValidParadeeVoice(preset)
            preset.isPiperBacked -> hasValidPiperDir(File(piperDir, safeFileBase(preset.id)))
            preset.isPhononBacked -> {
                val lang = preset.phononModelLang.lowercase()
                val modelDir = resolveInstalledPhononModelDir(lang) ?: return false
                phononVoiceFileIn(modelDir, preset).let { it.exists() && it.length() > 512L }
            }
            preset.isKittenBacked -> {
                val lang = preset.kittenModelLang.ifBlank { OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG }.lowercase()
                KittenTtsEngine.isValidDir(kittenModelDir(lang), lang)
            }
            else -> false
        }
    }

    private fun phononModelDir(langPrefix: String): File =
        File(phononRootDir, "phonon-${langPrefix.lowercase()}")

    private fun phononMultilingualDir(): File =
        phononModelDir(OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_KEY)

    private fun installedPhononLanguages(dir: File): Set<String> {
        val parsed = PhononModelImportHelper.readConfigLanguages(File(dir, "config.json"))
        return if (parsed.isNotEmpty()) parsed
        else if (dir.name == phononMultilingualDir().name) PhononModelImportHelper.MULTILINGUAL_DEFAULT_LANGS
        else emptySet()
    }

    /** Prefers a dedicated per-language Phonon checkpoint, then falls back to the shared multilingual one. */
    private fun resolveInstalledPhononModelDir(langPrefix: String): File? {
        val lang = langPrefix.lowercase()
        val dedicated = phononModelDir(lang)
        if (hasValidPhononModel(dedicated)) return dedicated
        if (lang != OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_KEY) {
            val multi = phononMultilingualDir()
            if (hasValidPhononModel(multi) && lang in installedPhononLanguages(multi)) {
                return multi
            }
        }
        return null
    }

    private fun kittenModelDir(langPrefix: String): File =
        File(kittenRootDir, "kitten-${langPrefix.lowercase()}")

    private fun paradeePackDir(packKey: String): File =
        File(paradeeRootDir, safeFileBase(packKey.lowercase()))

    private fun hasValidParadeeVoice(preset: NeuralVoicePreset): Boolean {
        val modelFile = preset.paradeeModelFile?.takeIf { it.isNotBlank() } ?: return false
        if (preset.paradeePackKey.isBlank()) return false
        return ParadeeTtsEngine.isValidModelInDir(paradeePackDir(preset.paradeePackKey), modelFile)
    }

    private fun phononVoiceFileIn(modelDir: File, preset: NeuralVoicePreset): File =
        File(modelDir, "voices/${preset.phononVoiceName}.safetensors")

    private fun phononVoiceFile(preset: NeuralVoicePreset): File {
        val dir = resolveInstalledPhononModelDir(preset.phononModelLang)
            ?: phononModelDir(preset.phononModelLang)
        return phononVoiceFileIn(dir, preset)
    }

    private fun hasValidPhononModel(dir: File): Boolean =
        PhononModelImportHelper.isValidCheckpointDir(dir)

    /** Token saved in the app takes precedence over the optional build-time PHONON_HF_TOKEN. */
    fun phononHfToken(): String {
        val stored = runCatching { phononAuthPrefs.getString("token", "") }.getOrNull().orEmpty().trim()
        if (stored.isNotBlank()) return stored
        return runCatching { BuildConfig.PHONON_HF_TOKEN }.getOrDefault("").trim()
    }

    fun savePhononHfToken(rawToken: String) {
        val clean = rawToken.trim()
            .removePrefix("Bearer ")
            .removePrefix("bearer ")
            .trim()
        runCatching { phononAuthPrefs.edit().putString("token", clean).apply() }
        _state.update { it.copy(hasPhononHfToken = phononHfToken().isNotBlank(), lastError = null) }
    }

    private fun phononAuthHeaders(langPrefix: String): Map<String, String> {
        val token = phononHfToken()
        return if (token.isNotBlank()) mapOf("Authorization" to "Bearer $token") else emptyMap()
    }

    private fun phononAuthHint(langPrefix: String): String {
        val lang = langPrefix.lowercase()
        if (!OfflineNeuralVoiceCatalog.phononRequiresToken(lang)) return ""
        if (phononAuthHeaders(lang).isNotEmpty()) {
            return " Confira se o token tem acesso ao modelo ${OfflineNeuralVoiceCatalog.phononModelRepo(lang)}, ou importe model.q8.gguf baixado no navegador (sem token)."
        }
        return " O modelo Phonon ${lang.uppercase()} (${OfflineNeuralVoiceCatalog.phononModelRepo(lang)}) é restrito no Hugging Face (CC BY-NC 4.0). Sem token: baixe model.q8.gguf no navegador em ${OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_FILES_URL} e toque em 'Importar arquivos' na seção Phonon. Ou salve um token de leitura do Hugging Face."
    }

    private fun hasValidKokoroBase(dir: File): Boolean = isValidKokoroBaseDirectory(dir)

    private fun hasValidPiperDir(dir: File): Boolean {
        if (!dir.exists()) return false
        val onnx = dir.listFiles()?.firstOrNull {
            it.isFile && it.name.endsWith(".onnx") && it.length() > 2_000_000L
        } ?: return false
        val tokens = File(dir, "tokens.txt")
        val espeak = findEspeakDataDir(dir, allowSharedKokoroFallback = true)
        return onnx.exists() && tokens.exists() && tokens.length() > 20L && espeak != null
    }

    private fun findModelFile(dir: File, vararg names: String): File? {
        for (n in names) {
            val f = File(dir, n)
            if (f.exists() && f.isFile && f.length() > 0L) return f
        }
        return null
    }

    private fun findEspeakDataDir(dir: File, allowSharedKokoroFallback: Boolean = false): File? {
        val direct = findCompleteEspeakDataDir(dir)
        if (direct != null) return direct
        if (allowSharedKokoroFallback) {
            val shared = findCompleteEspeakDataDir(kokoroDir)
            if (shared != null) return shared
        }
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

    fun cancelActiveDownload() {
        activeDownloadJob?.cancel()
    }

    private fun initialProgressForDownload(downloadId: String): Float =
        (_state.value.partialDownloadProgress[downloadId] ?: 0.02f).coerceIn(0.02f, 0.95f)

    private suspend fun handleDownloadPaused(
        downloadId: String,
        taskId: String,
        pausedTitle: String
    ) {
        _state.update {
            it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
        }
        val savedPct = withContext(NonCancellable) {
            refreshLocalInventory()
            ((_state.value.partialDownloadProgress[downloadId] ?: 0f) * 100f).roundToInt().coerceIn(0, 99)
        }
        if (savedPct > 0) {
            DownloadNotificationBridge.pauseTask(
                context = appContext,
                taskId = taskId,
                pausedTitle = pausedTitle,
                pausedDetail = "Progresso salvo em $savedPct%. Abra o app para continuar."
            )
        } else {
            DownloadNotificationBridge.completeTask(appContext, taskId)
        }
    }

    private suspend fun handleDownloadFailed(
        downloadId: String,
        taskId: String,
        errorTitle: String,
        rawMessage: String
    ): String {
        val savedPct = withContext(NonCancellable) {
            refreshLocalInventory()
            ((_state.value.partialDownloadProgress[downloadId] ?: 0f) * 100f).roundToInt().coerceIn(0, 99)
        }
        val msg = if (savedPct > 0 && !rawMessage.contains("Progresso salvo", ignoreCase = true)) {
            "$rawMessage Progresso salvo em $savedPct% — toque para continuar."
        } else {
            rawMessage
        }
        _state.update {
            it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = msg)
        }
        DownloadNotificationBridge.failTask(
            context = appContext,
            taskId = taskId,
            errorTitle = errorTitle,
            errorDetail = msg
        )
        return msg
    }

    suspend fun downloadKokoroBaseModel(): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val downloadId = OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID
            val taskId = "neural:$downloadId"
            val taskTitle = "Baixando Kokoro-82M Offline"
            val startProg = initialProgressForDownload(downloadId)
            activeDownloadJob = currentCoroutineContext()[Job]
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = downloadId,
                        activeDownloadProgress = startProg,
                        lastError = null
                    )
                }
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = taskTitle,
                    detail = if (startProg > 0.03f) "Retomando download (${(startProg * 100f).roundToInt()}%)..." else "Conectando em alta velocidade...",
                    progress = startProg,
                    forceNotify = true,
                    onCancel = { cancelActiveDownload() }
                )
                ensureKokoroBaseInstalledLocked(
                    progressStart = 0.02f,
                    progressEnd = 0.99f,
                    notifTaskId = taskId,
                    notifTitle = taskTitle,
                    requireInt8 = true
                )
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                DownloadNotificationBridge.completeTask(
                    context = appContext,
                    taskId = taskId,
                    completionTitle = "Kokoro-82M Original (INT8) pronto",
                    completionDetail = "Vozes neurais multi-idiomas quantizadas (~132 MB) instaladas."
                )
                refreshLocalInventory()
                Result.success(Unit)
            } catch (ce: CancellationException) {
                handleDownloadPaused(downloadId, taskId, "Download do Kokoro-82M pausado")
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Kokoro multi-lang archive download failed", e)
                val msg = e.localizedMessage ?: "Falha ao baixar Kokoro-82M Multi-Lang."
                handleDownloadFailed(downloadId, taskId, "Erro ao baixar Kokoro-82M", msg)
                Result.failure(e)
            } finally {
                if (activeDownloadJob == currentCoroutineContext()[Job]) {
                    activeDownloadJob = null
                }
            }
        }
    }

    suspend fun downloadPhononBaseModel(langPrefix: String = OfflineNeuralVoiceCatalog.PHONON_DEFAULT_LANG): Result<Unit> {
        val lang = langPrefix.lowercase()
        if (resolveInstalledPhononModelDir(lang) != null) {
            refreshLocalInventory()
            return Result.success(Unit)
        }
        if (OfflineNeuralVoiceCatalog.phononRequiresToken(lang) && phononHfToken().isBlank()) {
            val msg = "Os pesos do Phonon ${lang.uppercase()} (~75 MB) são restritos no Hugging Face. Sem token: toque em 'Importar' na seção Phonon para baixar model.q8.gguf no navegador e selecioná-lo (config e tokenizador multilíngue já estão integrados), ou salve um token de leitura."
            _state.update { it.copy(lastError = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        return downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val downloadId = OfflineNeuralVoiceCatalog.phononBaseModelId(lang)
            val taskId = "neural:$downloadId"
            val taskTitle = "Baixando modelo Phonon ${lang.uppercase()}"
            val startProg = initialProgressForDownload(downloadId)
            activeDownloadJob = currentCoroutineContext()[Job]
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = downloadId,
                        activeDownloadProgress = startProg,
                        lastError = null
                    )
                }
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = taskTitle,
                    detail = if (startProg > 0.03f) "Retomando download (${(startProg * 100f).roundToInt()}%)..." else "Conectando ao Hugging Face...",
                    progress = startProg,
                    forceNotify = true,
                    onCancel = { cancelActiveDownload() }
                )
                ensurePhononModelInstalledLocked(
                    langPrefix = lang,
                    progressStart = 0.02f,
                    progressEnd = 0.99f,
                    notifTaskId = taskId,
                    notifTitle = taskTitle
                )
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                DownloadNotificationBridge.completeTask(
                    context = appContext,
                    taskId = taskId,
                    completionTitle = "Phonon ${lang.uppercase()} pronto offline",
                    completionDetail = "Modelo Phonon da Gradium instalado."
                )
                refreshLocalInventory()
                Result.success(Unit)
            } catch (ce: CancellationException) {
                handleDownloadPaused(downloadId, taskId, "Download do Phonon ${lang.uppercase()} pausado")
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Phonon model download failed ($lang)", e)
                val msg = e.localizedMessage ?: "Falha ao baixar o modelo Phonon ${lang.uppercase()}."
                handleDownloadFailed(downloadId, taskId, "Erro ao baixar Phonon ${lang.uppercase()}", msg)
                Result.failure(e)
            } finally {
                if (activeDownloadJob == currentCoroutineContext()[Job]) {
                    activeDownloadJob = null
                }
            }
        }
        }
    }

    suspend fun downloadKittenBaseModel(langPrefix: String = OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val lang = langPrefix.lowercase()
            val downloadId = OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID
            val taskId = "neural:$downloadId"
            val taskTitle = "Baixando Kitten TTS 2 Nano (${lang.uppercase()})"
            val startProg = initialProgressForDownload(downloadId)
            activeDownloadJob = currentCoroutineContext()[Job]
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = downloadId,
                        activeDownloadProgress = startProg,
                        lastError = null
                    )
                }
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = taskTitle,
                    detail = if (startProg > 0.03f) "Retomando download (${(startProg * 100f).roundToInt()}%)..." else "Conectando ao Hugging Face...",
                    progress = startProg,
                    forceNotify = true,
                    onCancel = { cancelActiveDownload() }
                )
                ensureKittenModelInstalledLocked(
                    langPrefix = lang,
                    progressStart = 0.02f,
                    progressEnd = 0.99f,
                    notifTaskId = taskId,
                    notifTitle = taskTitle
                )
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                DownloadNotificationBridge.completeTask(
                    context = appContext,
                    taskId = taskId,
                    completionTitle = "Kitten TTS 2 Nano pronto offline",
                    completionDetail = "Vozes Kitten em português instaladas."
                )
                refreshLocalInventory()
                Result.success(Unit)
            } catch (ce: CancellationException) {
                handleDownloadPaused(downloadId, taskId, "Download do Kitten TTS pausado")
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Kitten model download failed ($lang)", e)
                val msg = e.localizedMessage ?: "Falha ao baixar o Kitten TTS 2 Nano."
                handleDownloadFailed(downloadId, taskId, "Erro ao baixar Kitten TTS 2 Nano", msg)
                Result.failure(e)
            } finally {
                if (activeDownloadJob == currentCoroutineContext()[Job]) {
                    activeDownloadJob = null
                }
            }
        }
    }

    private suspend fun ensureKittenModelInstalledLocked(
        langPrefix: String,
        progressStart: Float,
        progressEnd: Float,
        notifTaskId: String? = null,
        notifTitle: String = "Kitten TTS 2 Nano"
    ) {
        val lang = langPrefix.lowercase()
        val dir = kittenModelDir(lang)
        if (KittenTtsEngine.isValidDir(dir, lang)) return

        synthesisMutex.withLock {
            ttsMutex.withLock {
                kittenEngineCache.remove(lang)?.let { runCatching { it.close() } }
            }
            if (dir.exists()) dir.deleteRecursively()
        }

        val staging = File(kittenRootDir, "kitten-$lang.staging")
        staging.mkdirs()

        val files = listOf(
            "vocab.json" to 0.01f,
            OfflineNeuralVoiceCatalog.kittenVoicesFile(lang) to 0.10f,
            OfflineNeuralVoiceCatalog.kittenModelFile(lang) to 0.89f
        )
        val span = (progressEnd - progressStart).coerceAtLeast(0.01f)
        var cursor = progressStart
        for ((fileName, weight) in files) {
            currentCoroutineContext().ensureActive()
            val fileStart = cursor
            val fileEnd = fileStart + span * weight
            cursor = fileEnd
            val dest = File(staging, fileName)
            downloadFileTo(
                url = OfflineNeuralVoiceCatalog.kittenFileUrl(fileName),
                dest = dest,
                headers = emptyMap(),
                skipIfComplete = true
            ) { frac, detail ->
                val p = fileStart + (fileEnd - fileStart) * frac
                _state.update { it.copy(activeDownloadProgress = p) }
                if (notifTaskId != null) {
                    DownloadNotificationBridge.updateTask(
                        context = appContext,
                        taskId = notifTaskId,
                        title = notifTitle,
                        detail = "$fileName • $detail",
                        progress = p
                    )
                }
            }
        }
        if (!KittenTtsEngine.isValidDir(staging, lang)) {
            runCatching { staging.deleteRecursively() }
            error("Arquivos do Kitten TTS 2 Nano vieram incompletos. Tente baixar novamente.")
        }
        if (dir.exists()) dir.deleteRecursively()
        if (!staging.renameTo(dir)) {
            staging.copyRecursively(dir, overwrite = true)
            staging.deleteRecursively()
        }
        _state.update { it.copy(activeDownloadProgress = progressEnd) }
    }

    suspend fun downloadParadeePack(packKey: String): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val cleanPack = packKey.lowercase()
            val actionId = if (cleanPack == OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR) {
                OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID
            } else {
                OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID
            }
            val label = if (cleanPack == OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR) {
                "Paradee-8M PT-BR"
            } else {
                "Paradee-8M v1.3 (EN/ES/FR/HI)"
            }
            val taskId = "neural:$actionId"
            val taskTitle = "Baixando $label"
            val startProg = initialProgressForDownload(actionId)
            activeDownloadJob = currentCoroutineContext()[Job]
            try {
                _state.update {
                    it.copy(activeDownloadId = actionId, activeDownloadProgress = startProg, lastError = null)
                }
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = taskTitle,
                    detail = if (startProg > 0.03f) "Retomando download (${(startProg * 100f).roundToInt()}%)..." else "Conectando ao Hugging Face...",
                    progress = startProg,
                    forceNotify = true,
                    onCancel = { cancelActiveDownload() }
                )
                val voices = OfflineNeuralVoiceCatalog.paradeeVoicesForPack(cleanPack)
                val uniqueModels = voices.mapNotNull { v ->
                    val local = v.paradeeModelFile ?: return@mapNotNull null
                    val remote = v.paradeeRemotePath ?: "onnx/$local"
                    local to remote
                }.distinctBy { it.first }
                if (uniqueModels.isEmpty()) error("Pacote Paradee inválido: $packKey")
                ensureParadeeModelsInstalledLocked(
                    packKey = cleanPack,
                    models = uniqueModels,
                    progressStart = 0.02f,
                    progressEnd = 0.99f,
                    notifTaskId = taskId,
                    notifTitle = taskTitle
                )
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                DownloadNotificationBridge.completeTask(
                    context = appContext,
                    taskId = taskId,
                    completionTitle = "$label pronto offline",
                    completionDetail = "Sintetizador Paradee-8M instalado."
                )
                refreshLocalInventory()
                Result.success(Unit)
            } catch (ce: CancellationException) {
                handleDownloadPaused(actionId, taskId, "Download de $label pausado")
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Paradee pack download failed ($cleanPack)", e)
                val msg = e.localizedMessage ?: "Falha ao baixar $label."
                handleDownloadFailed(actionId, taskId, "Erro ao baixar $label", msg)
                Result.failure(e)
            } finally {
                if (activeDownloadJob == currentCoroutineContext()[Job]) {
                    activeDownloadJob = null
                }
            }
        }
    }

    private suspend fun ensureParadeeModelsInstalledLocked(
        packKey: String,
        models: List<Pair<String, String>>,
        progressStart: Float,
        progressEnd: Float,
        notifTaskId: String? = null,
        notifTitle: String = "Paradee-8M"
    ) {
        val dir = paradeePackDir(packKey)
        dir.mkdirs()
        val configFile = File(dir, ParadeeTtsEngine.CONFIG_FILE_NAME)
        val needConfig = !configFile.isFile || configFile.length() < ParadeeTtsEngine.MIN_CONFIG_BYTES
        val missingModels = models.filter { (localName, _) ->
            val f = File(dir, localName)
            !f.isFile || f.length() < ParadeeTtsEngine.MIN_MODEL_BYTES
        }
        if (!needConfig && missingModels.isEmpty()) return

        val span = (progressEnd - progressStart).coerceAtLeast(0.01f)
        val configWeight = if (needConfig) 0.03f else 0f
        var cursor = progressStart

        if (needConfig) {
            val fileStart = cursor
            val fileEnd = fileStart + span * configWeight
            cursor = fileEnd
            downloadParadeeFileWithDiscovery(
                packKey = packKey,
                primaryRemotePath = ParadeeTtsEngine.CONFIG_FILE_NAME,
                dest = configFile
            ) { frac, detail ->
                val p = fileStart + (fileEnd - fileStart) * frac
                _state.update { it.copy(activeDownloadProgress = p) }
                if (notifTaskId != null) {
                    DownloadNotificationBridge.updateTask(
                        appContext, notifTaskId, notifTitle, "${configFile.name} • $detail", p
                    )
                }
            }
            if (!configFile.isFile || configFile.length() < ParadeeTtsEngine.MIN_CONFIG_BYTES) {
                runCatching { configFile.delete() }
                error("Arquivo config.json do Paradee-8M veio incompleto.")
            }
        }

        val perModelSpan = if (missingModels.isNotEmpty()) (progressEnd - cursor) / missingModels.size else 0f
        for ((localName, remotePath) in missingModels) {
            currentCoroutineContext().ensureActive()
            val fileStart = cursor
            val fileEnd = fileStart + perModelSpan
            cursor = fileEnd
            val dest = File(dir, localName)
            val cacheKey = paradeeCacheKey(packKey, localName)
            ttsMutex.withLock {
                paradeeEngineCache.remove(cacheKey)?.let { runCatching { it.close() } }
            }
            downloadParadeeFileWithDiscovery(
                packKey = packKey,
                primaryRemotePath = remotePath,
                dest = dest
            ) { frac, detail ->
                val p = fileStart + (fileEnd - fileStart) * frac
                _state.update { it.copy(activeDownloadProgress = p) }
                if (notifTaskId != null) {
                    DownloadNotificationBridge.updateTask(
                        appContext, notifTaskId, notifTitle, "$localName • $detail", p
                    )
                }
            }
            if (!ParadeeTtsEngine.isValidModelInDir(dir, localName)) {
                runCatching { dest.delete() }
                error("Modelo Paradee-8M ($localName) veio incompleto ou corrompido.")
            }
        }
        _state.update { it.copy(activeDownloadProgress = progressEnd) }
    }

    private suspend fun downloadParadeeFileWithDiscovery(
        packKey: String,
        primaryRemotePath: String,
        dest: File,
        onProgress: (Float, String) -> Unit
    ) {
        val candidates = linkedSetOf(OfflineNeuralVoiceCatalog.paradeeFileUrl(packKey, primaryRemotePath))
        val targetFileName = dest.name.lowercase()
        val firstErr = try {
            downloadFileTo(candidates.first(), dest, onProgress)
            if (dest.isFile && dest.length() > 0L) return
            null
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val isNotFound = e.message?.contains("HTTP 404") == true
            if (!isNotFound && ResumableDownloadCheckpoint.readPartialBytes(dest) != null) {
                throw e
            }
            e
        }

        // Fall back to the Hugging Face tree API in case a model file lives under a different subfolder.
        runCatching {
            val req = Request.Builder()
                .url("${OfflineNeuralVoiceCatalog.paradeeTreeApiUrl(packKey)}?recursive=true")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val stem = targetFileName.removeSuffix(".onnx")
                    for (i in 0 until arr.length()) {
                        val p = arr.optJSONObject(i)?.optString("path").orEmpty()
                        val base = p.substringAfterLast('/').lowercase()
                        if (base == targetFileName ||
                            (targetFileName.endsWith(".onnx") && base.endsWith(".onnx") && base.contains(stem))
                        ) {
                            candidates.add(OfflineNeuralVoiceCatalog.paradeeFileUrl(packKey, p))
                        }
                    }
                }
            }
        }

        var lastErr: Exception? = firstErr
        for (url in candidates.drop(1)) {
            currentCoroutineContext().ensureActive()
            try {
                downloadFileTo(url, dest, onProgress)
                if (dest.isFile && dest.length() > 0L) return
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastErr = e
            }
        }
        throw (lastErr ?: IllegalStateException("Falha ao baixar ${dest.name} do Paradee-8M."))
    }

    suspend fun downloadVoicePack(voiceId: String): Result<Unit> = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val preset = resolvePresetOrLegacyAlias(voiceId)
                ?: return@withContext Result.failure(IllegalArgumentException("Voz neural não encontrada."))
            val taskId = "neural:$voiceId"
            val taskTitle = "Baixando voz: ${preset.displayName}"
            val backingPartialId = when {
                preset.isKokoroBacked -> OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID
                preset.isKittenBacked -> OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID
                preset.isParadeeBacked -> if (preset.paradeePackKey.equals(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR, ignoreCase = true)) {
                    OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID
                } else {
                    OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID
                }
                preset.isPhononBacked -> OfflineNeuralVoiceCatalog.phononBaseModelId(preset.phononModelLang)
                else -> voiceId
            }
            val startProg = maxOf(
                initialProgressForDownload(voiceId),
                initialProgressForDownload(backingPartialId)
            )
            activeDownloadJob = currentCoroutineContext()[Job]
            try {
                _state.update {
                    it.copy(
                        activeDownloadId = voiceId,
                        activeDownloadProgress = startProg,
                        lastError = null
                    )
                }
                DownloadNotificationBridge.updateTask(
                    context = appContext,
                    taskId = taskId,
                    title = taskTitle,
                    detail = if (startProg > 0.03f) "Retomando download (${(startProg * 100f).roundToInt()}%)..." else "Preparando download acelerado...",
                    progress = startProg,
                    forceNotify = true,
                    onCancel = { cancelActiveDownload() }
                )
                when {
                    preset.isPhononBacked -> {
                        val lang = preset.phononModelLang.lowercase()
                        ensurePhononModelInstalledLocked(
                            langPrefix = lang,
                            progressStart = 0.02f,
                            progressEnd = 0.86f,
                            notifTaskId = taskId,
                            notifTitle = taskTitle
                        )
                        val dest = phononVoiceFile(preset)
                        if (!dest.exists() || dest.length() <= 512L) {
                            downloadFileTo(
                                url = OfflineNeuralVoiceCatalog.phononVoiceUrl(preset),
                                dest = dest,
                                headers = emptyMap()
                            ) { frac, detail ->
                                val totalProg = 0.86f + frac * 0.13f
                                _state.update { it.copy(activeDownloadProgress = totalProg) }
                                DownloadNotificationBridge.updateTask(
                                    context = appContext,
                                    taskId = taskId,
                                    title = taskTitle,
                                    detail = detail,
                                    progress = totalProg
                                )
                            }
                        }
                    }
                    preset.isKittenBacked -> {
                        val lang = preset.kittenModelLang.ifBlank { OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG }.lowercase()
                        ensureKittenModelInstalledLocked(
                            langPrefix = lang,
                            progressStart = 0.02f,
                            progressEnd = 0.99f,
                            notifTaskId = taskId,
                            notifTitle = taskTitle
                        )
                    }
                    preset.isParadeeBacked -> {
                        val localName = preset.paradeeModelFile ?: error("Arquivo Paradee ausente.")
                        val remotePath = preset.paradeeRemotePath ?: "onnx/$localName"
                        ensureParadeeModelsInstalledLocked(
                            packKey = preset.paradeePackKey,
                            models = listOf(localName to remotePath),
                            progressStart = 0.02f,
                            progressEnd = 0.99f,
                            notifTaskId = taskId,
                            notifTitle = taskTitle
                        )
                    }
                    preset.isKokoroBacked -> {
                        ensureKokoroBaseInstalledLocked(
                            progressStart = 0.02f,
                            progressEnd = 0.98f,
                            notifTaskId = taskId,
                            notifTitle = taskTitle,
                            requireInt8 = false
                        )
                    }
                    preset.isPiperBacked -> {
                        val archiveName = preset.piperArchiveName ?: error("Pacote Piper ausente.")
                        val targetDir = File(piperDir, safeFileBase(preset.id))
                        if (!hasValidPiperDir(targetDir)) {
                            downloadAndExtractTarBz2(
                                url = OfflineNeuralVoiceCatalog.piperArchiveUrl(archiveName),
                                destDir = targetDir,
                                progressStart = 0.02f,
                                progressEnd = 0.99f,
                                notifTaskId = taskId,
                                notifTitle = taskTitle
                            )
                            ttsMutex.withLock {
                                ttsCache.remove("piper:${preset.id}")?.let { runCatching { it.free() } }
                            }
                        }
                    }
                }
                _state.update {
                    it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null)
                }
                DownloadNotificationBridge.completeTask(
                    context = appContext,
                    taskId = taskId,
                    completionTitle = "${preset.displayName} pronta offline",
                    completionDetail = "${preset.family.labelPt} disponível sem internet."
                )
                refreshLocalInventory()
                Result.success(Unit)
            } catch (ce: CancellationException) {
                val trackedId = if (preset.isPiperBacked) voiceId else backingPartialId
                handleDownloadPaused(trackedId, taskId, "Download de ${preset.displayName} pausado")
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Voice download failed ($voiceId)", e)
                val msg = e.localizedMessage ?: "Erro ao baixar pacote de voz offline."
                val trackedId = if (preset.isPiperBacked) voiceId else backingPartialId
                handleDownloadFailed(trackedId, taskId, "Erro ao baixar ${preset.displayName}", msg)
                Result.failure(e)
            } finally {
                if (activeDownloadJob == currentCoroutineContext()[Job]) {
                    activeDownloadJob = null
                }
            }
        }
    }

    private suspend fun ensureKokoroBaseInstalledLocked(
        progressStart: Float,
        progressEnd: Float,
        notifTaskId: String? = null,
        notifTitle: String = "Kokoro-82M",
        requireInt8: Boolean = false
    ) {
        unwrapNestedModelRootIfNeeded(kokoroDir, listOf("model.int8.onnx", "model.onnx", "voices.bin"))
        val alreadyReady = hasValidKokoroBase(kokoroDir) && (!requireInt8 || hasKokoroInt8Model(kokoroDir))
        if (alreadyReady) return
        synthesisMutex.withLock {
            ttsMutex.withLock {
                val keysToEvict = ttsCache.keys.filter { it.startsWith("kokoro:") }
                keysToEvict.forEach { k -> ttsCache.remove(k)?.let { runCatching { it.free() } } }
            }
            if (kokoroDir.exists()) kokoroDir.deleteRecursively()
        }
        downloadAndExtractTarBz2(
            url = OfflineNeuralVoiceCatalog.KOKORO_ARCHIVE_URL,
            destDir = kokoroDir,
            progressStart = progressStart,
            progressEnd = progressEnd,
            notifTaskId = notifTaskId,
            notifTitle = notifTitle,
            markerFiles = listOf("model.int8.onnx", "model.onnx", "voices.bin")
        )
        unwrapNestedModelRootIfNeeded(kokoroDir, listOf("model.int8.onnx", "model.onnx", "voices.bin"))
        if (!hasValidKokoroBase(kokoroDir) || (requireInt8 && !hasKokoroInt8Model(kokoroDir))) {
            runCatching { kokoroDir.deleteRecursively() }
            kokoroDir.mkdirs()
            val detail = if (requireInt8) "model.int8.onnx / voices.bin / espeak-ng-data" else "voices.bin / espeak-ng-data"
            error("Pacote Kokoro-82M Original (INT8) extraído está incompleto ou corrompido ($detail). Tente baixar novamente.")
        }
    }

    /**
     * Imports Phonon checkpoint files downloaded by the user via their browser (no HF token needed).
     * Pairs `model.q8.gguf` / `model.safetensors` from `gradium/phonon-40m-multilingual` with the
     * bundled config/tokenizer assets, or accepts a matching `(config.json, tokenizer.json, weights)`
     * triple from any official Phonon repo, as well as standalone `.safetensors` voice files.
     */
    suspend fun importPhononModelFiles(uris: List<Uri>): Result<String> {
        if (uris.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nenhum arquivo selecionado."))
        }
        return downloadMutex.withLock {
            withContext(Dispatchers.IO) {
                val staging = File(phononRootDir, "phonon-import-${System.currentTimeMillis()}.staging")
                try {
                    _state.update {
                        it.copy(
                            activeDownloadId = OfflineNeuralVoiceCatalog.PHONON_IMPORT_ACTION_ID,
                            activeDownloadProgress = 0.05f,
                            lastError = null
                        )
                    }
                    staging.mkdirs()

                    data class PickedEntry(val uri: Uri, val displayName: String, val sizeBytes: Long, val kind: PhononPickedFileKind)
                    val picked = uris.map { uri ->
                        val (name, size) = queryPickedFileMeta(uri)
                        PickedEntry(uri, name, size, PhononModelImportHelper.classifyPickedFile(name, size))
                    }

                    if (picked.any { it.kind == PhononPickedFileKind.WEIGHTS_Q4_UNSUPPORTED }) {
                        error("O arquivo model.q4k.gguf não é suportado no motor Android CPU. Baixe model.q8.gguf (~75 MB) ou model.safetensors (~122 MB).")
                    }

                    val weightsEntry = picked.firstOrNull { it.kind == PhononPickedFileKind.WEIGHTS_Q8 }
                        ?: picked.firstOrNull { it.kind == PhononPickedFileKind.WEIGHTS_SAFETENSORS }
                    val configEntry = picked.firstOrNull { it.kind == PhononPickedFileKind.CONFIG }
                    val tokenizerEntry = picked.firstOrNull { it.kind == PhononPickedFileKind.TOKENIZER }
                    val defaultVoiceEntry = picked.firstOrNull { it.kind == PhononPickedFileKind.DEFAULT_VOICE }
                    val voiceEntries = picked.filter { it.kind == PhononPickedFileKind.VOICE_FILE }

                    if (weightsEntry == null) {
                        if (voiceEntries.isNotEmpty() || defaultVoiceEntry != null) {
                            val targetDir = resolveInstalledPhononModelDir(OfflineNeuralVoiceCatalog.PHONON_DEFAULT_LANG)
                                ?: OfflineNeuralVoiceCatalog.PHONON_SUPPORTED_LANGS.firstNotNullOfOrNull { resolveInstalledPhononModelDir(it) }
                                ?: error("Instale primeiro o modelo base Phonon (model.q8.gguf, ~75 MB) antes de importar arquivos de voz.")
                            val voicesDir = File(targetDir, "voices").apply { mkdirs() }
                            var count = 0
                            defaultVoiceEntry?.let { entry ->
                                val tmp = File(staging, "default-voice.safetensors")
                                copyUriToFileWithSha256(entry.uri, tmp)
                                if (!PhononModelImportHelper.hasValidSafetensorsHeader(tmp)) {
                                    error("Arquivo ${entry.displayName} inválido.")
                                }
                                tmp.copyTo(File(targetDir, "default-voice.safetensors"), overwrite = true)
                                count++
                            }
                            voiceEntries.forEach { entry ->
                                val normalized = PhononModelImportHelper.normalizeFileName(entry.displayName)
                                val matched = OfflineNeuralVoiceCatalog.findPhononVoiceByFileName(normalized)
                                val voiceName = matched?.phononVoiceName
                                    ?: entry.displayName.substringAfterLast('/').removeSuffix(".safetensors").trim().ifBlank { "voz_$count" }
                                val tmp = File(staging, "$voiceName.safetensors")
                                copyUriToFileWithSha256(entry.uri, tmp)
                                if (!PhononModelImportHelper.hasValidSafetensorsHeader(tmp)) {
                                    error("Arquivo de voz ${entry.displayName} inválido.")
                                }
                                tmp.copyTo(File(voicesDir, "$voiceName.safetensors"), overwrite = true)
                                count++
                            }
                            _state.update { it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null) }
                            refreshLocalInventory()
                            return@withContext Result.success(
                                if (count == 1) "1 voz Phonon importada com sucesso!"
                                else "$count vozes Phonon importadas com sucesso!"
                            )
                        }
                        if (configEntry != null || tokenizerEntry != null || picked.any { it.kind == PhononPickedFileKind.IGNORED_METADATA }) {
                            error("Falta o arquivo de pesos neurais (model.q8.gguf, ~75 MB). Os arquivos JSON sozinhos não contêm as vozes. Baixe model.q8.gguf em ${OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_FILES_URL} e selecione-o aqui.")
                        }
                        error("Nenhum arquivo Phonon reconhecido. Selecione model.q8.gguf (~75 MB) ou model.safetensors (~122 MB).")
                    }

                    val weightsFileName = if (weightsEntry.kind == PhononPickedFileKind.WEIGHTS_Q8) "model.q8.gguf" else "model.safetensors"
                    val stagedWeights = File(staging, weightsFileName)
                    val (copiedBytes, sha256Hex) = copyUriToFileWithSha256(weightsEntry.uri, stagedWeights) { copied ->
                        val total = weightsEntry.sizeBytes.takeIf { it > 0L } ?: 75_000_000L
                        val frac = (0.10f + 0.72f * (copied.toFloat() / total)).coerceIn(0.10f, 0.82f)
                        _state.update { it.copy(activeDownloadProgress = frac) }
                    }

                    if (weightsEntry.kind == PhononPickedFileKind.WEIGHTS_Q8) {
                        if (copiedBytes < 40_000_000L) {
                            error("Arquivo ${weightsEntry.displayName} incompleto (${PhononModelImportHelper.formatMb(copiedBytes)}). O model.q8.gguf completo tem ~74,5 MB.")
                        }
                        if (!PhononModelImportHelper.hasValidGgufHeader(stagedWeights)) {
                            error("O arquivo ${weightsEntry.displayName} não é um GGUF válido. Baixe novamente model.q8.gguf direto do Hugging Face.")
                        }
                    } else {
                        if (copiedBytes < 60_000_000L) {
                            error("Arquivo ${weightsEntry.displayName} incompleto (${PhononModelImportHelper.formatMb(copiedBytes)}). O model.safetensors completo tem ~121,7 MB.")
                        }
                        if (!PhononModelImportHelper.hasValidSafetensorsHeader(stagedWeights)) {
                            error("O arquivo ${weightsEntry.displayName} não é um safetensors válido.")
                        }
                    }

                    var suppliedLangs: Set<String>? = null
                    val stagedConfig = File(staging, "config.json")
                    if (configEntry != null) {
                        copyUriToFileWithSha256(configEntry.uri, stagedConfig)
                        if (!PhononModelImportHelper.isValidConfigJson(stagedConfig)) {
                            error("O arquivo ${configEntry.displayName} não é um config.json válido do Phonon.")
                        }
                        suppliedLangs = PhononModelImportHelper.readConfigLanguages(stagedConfig)
                    }
                    val stagedTokenizer = File(staging, "tokenizer.json")
                    if (tokenizerEntry != null) {
                        copyUriToFileWithSha256(tokenizerEntry.uri, stagedTokenizer)
                        if (!PhononModelImportHelper.isValidTokenizerJson(stagedTokenizer)) {
                            error("O arquivo ${tokenizerEntry.displayName} não é um tokenizer.json válido do Phonon.")
                        }
                    }

                    val weightsLfsOid = PhononModelImportHelper.computeGitLfsPointerOid(sha256Hex, copiedBytes)
                    val plan = PhononModelImportHelper.resolveImportPlan(
                        weightsLfsOid = weightsLfsOid,
                        suppliedConfigLanguages = suppliedLangs,
                        hasSuppliedTokenizer = tokenizerEntry != null,
                        multilingualKey = OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_KEY
                    ).getOrElse { throw it }

                    _state.update { it.copy(activeDownloadProgress = 0.88f) }
                    if (plan.useBundledMultilingualMetadata) {
                        copyBundledPhononMultilingualAsset("config.json", stagedConfig)
                        copyBundledPhononMultilingualAsset("tokenizer.json", stagedTokenizer)
                    }

                    defaultVoiceEntry?.let { entry ->
                        val stagedDefault = File(staging, "default-voice.safetensors")
                        copyUriToFileWithSha256(entry.uri, stagedDefault)
                        if (!PhononModelImportHelper.hasValidSafetensorsHeader(stagedDefault)) {
                            runCatching { stagedDefault.delete() }
                        }
                    }

                    val stagedVoicesDir = File(staging, "voices").apply { mkdirs() }
                    val targetDir = phononModelDir(plan.targetKey)
                    // Preserve any already-downloaded voices in targetDir (and migrate pt voices if installing multilingual).
                    val preserveDirs = buildList {
                        add(File(targetDir, "voices"))
                        if (plan.targetKey == OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_KEY) {
                            plan.languages.forEach { lang -> add(File(phononModelDir(lang), "voices")) }
                        }
                    }
                    preserveDirs.filter { it.isDirectory }.forEach { dir ->
                        dir.listFiles()?.forEach { f ->
                            if (f.isFile && f.name.endsWith(".safetensors")) {
                                val out = File(stagedVoicesDir, f.name)
                                if (!out.exists()) runCatching { f.copyTo(out, overwrite = false) }
                            }
                        }
                    }

                    voiceEntries.forEachIndexed { idx, entry ->
                        val normalized = PhononModelImportHelper.normalizeFileName(entry.displayName)
                        val matched = OfflineNeuralVoiceCatalog.findPhononVoiceByFileName(normalized)
                        val voiceName = matched?.phononVoiceName
                            ?: entry.displayName.substringAfterLast('/').removeSuffix(".safetensors").trim().ifBlank { "voz_$idx" }
                        val out = File(stagedVoicesDir, "$voiceName.safetensors")
                        copyUriToFileWithSha256(entry.uri, out)
                        if (!PhononModelImportHelper.hasValidSafetensorsHeader(out)) {
                            runCatching { out.delete() }
                        }
                    }

                    if (!hasValidPhononModel(staging)) {
                        error("Os arquivos importados do Phonon estão incompletos.")
                    }

                    val lock = synthesisLocks.computeIfAbsent("phonon") { Mutex() }
                    lock.withLock {
                        ttsMutex.withLock {
                            phononTtsCache.remove(targetDir.name)?.let { runCatching { it.close() } }
                            phononTtsCache.remove(plan.targetKey)?.let { runCatching { it.close() } }
                        }
                        if (targetDir.exists()) targetDir.deleteRecursively()
                        if (!staging.renameTo(targetDir)) {
                            staging.copyRecursively(targetDir, overwrite = true)
                            staging.deleteRecursively()
                        }
                    }

                    _state.update { it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null) }
                    refreshLocalInventory()
                    val langsLabel = plan.languages.sorted().joinToString("/") { it.uppercase(Locale.US) }
                    val summary = if (plan.targetKey == OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_KEY) {
                        "Phonon Multilíngue ($langsLabel) instalado! Agora baixe qualquer voz direto no app sem token."
                    } else {
                        "Phonon $langsLabel instalado! Agora baixe as vozes desse idioma direto no app sem token."
                    }
                    Result.success(summary)
                } catch (ce: CancellationException) {
                    runCatching { staging.deleteRecursively() }
                    _state.update { it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = null) }
                    throw ce
                } catch (e: Exception) {
                    runCatching { staging.deleteRecursively() }
                    Log.e(TAG, "Phonon local import failed", e)
                    val msg = e.localizedMessage ?: "Falha ao importar arquivos do Phonon."
                    _state.update { it.copy(activeDownloadId = null, activeDownloadProgress = 0f, lastError = msg) }
                    Result.failure(e)
                }
            }
        }
    }

    private fun copyBundledPhononMultilingualAsset(fileName: String, dest: File) {
        dest.parentFile?.mkdirs()
        val assetPath = "${PhononModelImportHelper.BUNDLED_MULTILINGUAL_ASSET_DIR}/$fileName"
        appContext.assets.open(assetPath).use { input ->
            FileOutputStream(dest).use { output ->
                input.copyTo(output, bufferSize = 65_536)
            }
        }
    }

    private fun queryPickedFileMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment.orEmpty().substringAfterLast('/').substringAfterLast(':')
        var size = -1L
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return name to size
    }

    private suspend fun copyUriToFileWithSha256(
        uri: Uri,
        dest: File,
        onBytesCopied: ((Long) -> Unit)? = null
    ): Pair<Long, String> {
        dest.parentFile?.mkdirs()
        val md = MessageDigest.getInstance("SHA-256")
        var total = 0L
        var lastReportMs = 0L
        val input = appContext.contentResolver.openInputStream(uri)
            ?: error("Não foi possível ler o arquivo selecionado.")
        input.use { stream ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(131_072)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = stream.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    md.update(buf, 0, n)
                    total += n
                    if (onBytesCopied != null) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastReportMs >= 200L) {
                            lastReportMs = now
                            onBytesCopied(total)
                        }
                    }
                }
                out.flush()
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        return total to hex
    }

    private suspend fun ensurePhononModelInstalledLocked(
        langPrefix: String,
        progressStart: Float,
        progressEnd: Float,
        notifTaskId: String? = null,
        notifTitle: String = "Phonon"
    ) {
        val lang = langPrefix.lowercase()
        val dir = phononModelDir(lang)
        unwrapNestedModelRootIfNeeded(dir, listOf("config.json", "tokenizer.json", "model.q8.gguf", "model.safetensors"))
        if (resolveInstalledPhononModelDir(lang) != null) return

        val staging = File(phononRootDir, "phonon-$lang.staging")
        staging.mkdirs()

        val headers = phononAuthHeaders(lang)
        val files = listOf(
            "config.json" to 0.02f,
            "tokenizer.json" to 0.06f,
            "model.q8.gguf" to 0.90f,
            "default-voice.safetensors" to 0.02f
        )
        val span = (progressEnd - progressStart).coerceAtLeast(0.01f)
        var cursor = progressStart
        for ((fileName, weight) in files) {
            currentCoroutineContext().ensureActive()
            val fileStart = cursor
            val fileEnd = fileStart + span * weight
            cursor = fileEnd
            val dest = File(staging, fileName)
            try {
                downloadFileTo(
                    url = OfflineNeuralVoiceCatalog.phononModelFileUrl(lang, fileName),
                    dest = dest,
                    headers = headers,
                    skipIfComplete = true
                ) { frac, detail ->
                    val p = fileStart + (fileEnd - fileStart) * frac
                    _state.update { it.copy(activeDownloadProgress = p) }
                    if (notifTaskId != null) {
                        DownloadNotificationBridge.updateTask(
                            context = appContext,
                            taskId = notifTaskId,
                            title = notifTitle,
                            detail = "$fileName • $detail",
                            progress = p
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val message = e.localizedMessage.orEmpty()
                if (message.contains("401") || message.contains("403")) {
                    error("Acesso negado (${message}) ao baixar $fileName do Phonon.${phononAuthHint(lang)}")
                }
                throw e
            }
        }
        if (!hasValidPhononModel(staging)) {
            runCatching { staging.deleteRecursively() }
            error("Arquivos do modelo Phonon ${lang.uppercase()} vieram incompletos. Tente baixar novamente.")
        }
        val existingVoices = File(dir, "voices")
        val preservedVoices = File(staging, "voices").apply { mkdirs() }
        if (existingVoices.isDirectory) {
            existingVoices.listFiles()?.forEach { f ->
                runCatching { f.copyTo(File(preservedVoices, f.name), overwrite = true) }
            }
        }
        val phononLock = synthesisLocks.computeIfAbsent("phonon") { Mutex() }
        phononLock.withLock {
            ttsMutex.withLock {
                phononTtsCache.remove(dir.name)?.let { runCatching { it.close() } }
                phononTtsCache.remove(lang)?.let { runCatching { it.close() } }
            }
            if (dir.exists()) dir.deleteRecursively()
            if (!staging.renameTo(dir)) {
                staging.copyRecursively(dir, overwrite = true)
                staging.deleteRecursively()
            }
        }
        _state.update { it.copy(activeDownloadProgress = progressEnd) }
    }

    suspend fun deleteVoicePack(voiceId: String) = withContext(Dispatchers.IO) {
        val preset = resolvePresetOrLegacyAlias(voiceId) ?: return@withContext
        when {
            preset.isPhononBacked -> {
                runCatching { phononVoiceFile(preset).delete() }
                runCatching { File(phononModelDir(preset.phononModelLang), "voices/${preset.phononVoiceName}.safetensors").delete() }
                runCatching { File(phononMultilingualDir(), "voices/${preset.phononVoiceName}.safetensors").delete() }
            }
            preset.isPiperBacked -> {
                synthesisMutex.withLock {
                    ttsMutex.withLock {
                        val keys = ttsCache.keys.filter { it.startsWith("piper:${preset.id}") }
                        keys.forEach { k -> ttsCache.remove(k)?.let { runCatching { it.free() } } }
                    }
                    val target = File(piperDir, safeFileBase(preset.id))
                    runCatching { target.deleteRecursively() }
                    deleteArchiveArtifacts(target)
                }
            }
            preset.isParadeeBacked -> {
                val modelFileName = preset.paradeeModelFile
                val packKey = preset.paradeePackKey.lowercase()
                if (!modelFileName.isNullOrBlank() && packKey.isNotBlank()) {
                    val lock = synthesisLockFor(preset.id)
                    lock.withLock {
                        val cacheKey = paradeeCacheKey(packKey, modelFileName)
                        ttsMutex.withLock {
                            paradeeEngineCache.remove(cacheKey)?.let { runCatching { it.close() } }
                        }
                        val dir = paradeePackDir(packKey)
                        runCatching { File(dir, modelFileName).delete() }
                        val hasRemainingOnnx = dir.listFiles()?.any {
                            it.isFile && it.name.endsWith(".onnx", ignoreCase = true)
                        } == true
                        if (!hasRemainingOnnx) {
                            runCatching { File(dir, ParadeeTtsEngine.CONFIG_FILE_NAME).delete() }
                            if (dir.listFiles().isNullOrEmpty()) {
                                runCatching { dir.delete() }
                            }
                        }
                    }
                }
            }
            preset.isKokoroBacked -> {
                // Kokoro multi-lang shares the unified base package; removing one notifies inventory cleanly
                // without breaking sibling Kokoro speakers unless base itself is removed.
            }
            preset.isKittenBacked -> {
                // Kitten voices share one per-language package; remove it via deleteKittenBaseModel().
            }
        }
        refreshLocalInventory()
    }

    suspend fun deleteKokoroBaseModel() = withContext(Dispatchers.IO) {
        synthesisMutex.withLock {
            ttsMutex.withLock {
                val keys = ttsCache.keys.filter { it.startsWith("kokoro:") }
                keys.forEach { k -> ttsCache.remove(k)?.let { runCatching { it.free() } } }
            }
            runCatching { kokoroDir.deleteRecursively() }
            deleteArchiveArtifacts(kokoroDir)
            kokoroDir.mkdirs()
        }
        refreshLocalInventory()
    }

    suspend fun deletePhononBaseModel(langPrefix: String = OfflineNeuralVoiceCatalog.PHONON_DEFAULT_LANG) = withContext(Dispatchers.IO) {
        val lang = langPrefix.lowercase()
        val langDir = phononModelDir(lang)
        val multiDir = phononMultilingualDir()
        val deleteMulti = lang == OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_KEY ||
            (!hasValidPhononModel(langDir) && lang in installedPhononLanguages(multiDir))
        val phononLock = synthesisLocks.computeIfAbsent("phonon") { Mutex() }
        phononLock.withLock {
            ttsMutex.withLock {
                phononTtsCache.remove(langDir.name)?.let { runCatching { it.close() } }
                phononTtsCache.remove(lang)?.let { runCatching { it.close() } }
                if (deleteMulti) {
                    phononTtsCache.remove(multiDir.name)?.let { runCatching { it.close() } }
                }
            }
            runCatching { langDir.deleteRecursively() }
            runCatching { File(phononRootDir, "phonon-$lang.staging").deleteRecursively() }
            if (deleteMulti) {
                runCatching { multiDir.deleteRecursively() }
            }
        }
        refreshLocalInventory()
    }

    suspend fun deleteKittenBaseModel(langPrefix: String = OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG) = withContext(Dispatchers.IO) {
        val lang = langPrefix.lowercase()
        synthesisMutex.withLock {
            ttsMutex.withLock {
                kittenEngineCache.remove(lang)?.let { runCatching { it.close() } }
            }
            runCatching { kittenModelDir(lang).deleteRecursively() }
            runCatching { File(kittenRootDir, "kitten-$lang.staging").deleteRecursively() }
        }
        refreshLocalInventory()
    }

    suspend fun deleteParadeePack(packKey: String) = withContext(Dispatchers.IO) {
        val cleanPack = packKey.lowercase()
        val packLockKeys = OfflineNeuralVoiceCatalog.paradeeVoicesForPack(cleanPack)
            .map { resolveSynthesisLockKey(it.id) }
            .distinct()
            .sorted()
        val acquired = ArrayList<Mutex>(packLockKeys.size)
        try {
            for (key in packLockKeys) {
                val m = synthesisLocks.computeIfAbsent(key) { Mutex() }
                m.lock()
                acquired.add(m)
            }
            ttsMutex.withLock {
                val prefix = "$cleanPack:"
                val keys = paradeeEngineCache.keys.filter { it.startsWith(prefix) }
                keys.forEach { k -> paradeeEngineCache.remove(k)?.let { runCatching { it.close() } } }
            }
            runCatching { paradeePackDir(cleanPack).deleteRecursively() }
        } finally {
            acquired.asReversed().forEach { runCatching { it.unlock() } }
        }
        refreshLocalInventory()
    }

    suspend fun synthesizeToMono48kPcm(
        text: String,
        voiceOrCloneId: String,
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f,
        voiceQuality: TtsVoiceQuality = TtsVoiceQuality.BALANCED,
        expressiveness: TtsExpressiveness = TtsExpressiveness.DEFAULT,
        sentencePauseMs: Int = 160,
        isBackgroundDownload: Boolean = false,
        isPrefetch: Boolean = false
    ): Result<Pair<ByteArray, Long>> {
        val lockKey = synthesisLockKeyFor(voiceOrCloneId)
        val lockPriorityCounter = livePlaybackPriorityByLock.computeIfAbsent(lockKey) { AtomicInteger(0) }
        val isLiveRequest = !isBackgroundDownload && !isPrefetch
        if (isLiveRequest) {
            livePlaybackPriorityCount.incrementAndGet()
            lockPriorityCounter.incrementAndGet()
        } else {
            // Yield cleanly to live reader playback whenever both compete for synthesis.
            // Prefetch only yields to live playback sharing the same model lock so a distinct
            // dialogue model can prepare in parallel without stalling narration.
            yieldForLivePlayback(isBackgroundDownload, lockPriorityCounter)
        }
        val safePauseMs = sentencePauseMs.coerceIn(50, 800)
        val voiceLock = synthesisLocks.computeIfAbsent(lockKey) { Mutex() }
        return try {
                withContext(Dispatchers.IO) {
                    try {
                        val rawText = text.trim()
                        if (rawText.isEmpty()) {
                            return@withContext Result.success(ByteArray(0) to 0L)
                        }

                        val effectivePreset = resolvePresetOrLegacyAlias(voiceOrCloneId)
                            ?: return@withContext Result.failure(
                                IllegalStateException("Voz neural não encontrada: $voiceOrCloneId")
                            )
                        val langCode = effectivePreset.languageCode
                        val langPrefix = langCode.substringBefore('-').lowercase()

                        // Pre-inference text normalization
                        val normalizedText = prepareTextForInference(rawText, langPrefix)
                        if (normalizedText.isEmpty()) {
                            return@withContext Result.success(ByteArray(0) to 0L)
                        }

                        if (effectivePreset.isPhononBacked) {
                            return@withContext voiceLock.withLock {
                                runPhononSynthesisPipeline(
                                    preset = effectivePreset,
                                    text = rawText,
                                    pitch = pitch,
                                    voiceQuality = voiceQuality
                                )
                            }
                        }

                        if (effectivePreset.isKittenBacked) {
                            return@withContext voiceLock.withLock {
                                runKittenSynthesisPipeline(
                                    preset = effectivePreset,
                                    normalizedText = normalizedText,
                                    speechRate = speechRate,
                                    pitch = pitch,
                                    voiceQuality = voiceQuality
                                )
                            }
                        }

                        if (effectivePreset.isParadeeBacked) {
                            return@withContext voiceLock.withLock {
                                runParadeeSynthesisPipeline(
                                    preset = effectivePreset,
                                    normalizedText = normalizedText,
                                    speechRate = speechRate,
                                    pitch = pitch,
                                    voiceQuality = voiceQuality,
                                    expressiveness = expressiveness,
                                    sentencePauseMs = safePauseMs
                                )
                            }
                        }

                        val maxChars = if (effectivePreset.isKokoroBacked) {
                            resolveKokoroClauseMaxChars(voiceQuality)
                        } else {
                            voiceQuality.clauseMaxChars
                        }
                        val rawClauses = OfflineNeuralPhonemizer.splitNeuralClauses(normalizedText, maxChars = maxChars)
                        val clauses = if (effectivePreset.isKokoroBacked) {
                            rawClauses.mapNotNull { c -> sanitizeKokoroClauseText(c).takeIf { it.isNotEmpty() } }
                        } else {
                            rawClauses
                        }
                        if (clauses.isEmpty()) return@withContext Result.success(ByteArray(0) to 0L)

                        val effectiveRate = if (effectivePreset.isKokoroBacked) {
                            computeKokoroOriginalRate(speechRate, expressiveness)
                        } else {
                            speechRate.coerceIn(0.60f, 2.0f)
                        }

                        val tts = when {
                            effectivePreset.isKokoroBacked -> getOrCreateKokoroTts(
                                kokoroLang = effectivePreset.kokoroLang
                            )
                            effectivePreset.isPiperBacked -> getOrCreatePiperTts(
                                preset = effectivePreset,
                                expressiveness = expressiveness
                            )
                            else -> error("Modelo offline não suportado: ${effectivePreset.id}")
                        }
                        val isKokoroInt8 = effectivePreset.isKokoroBacked && hasKokoroInt8Model(kokoroDir)

                        val sid = if (effectivePreset.isKokoroBacked) {
                            val speakerCount = runCatching { tts.numSpeakers() }.getOrDefault(0)
                            if (speakerCount <= 0) {
                                error("Modelo Kokoro sem locutores válidos ($speakerCount).")
                            }
                            effectivePreset.kokoroSid.coerceIn(0, speakerCount - 1)
                        } else 0

                        val nativeRate = runCatching { tts.sampleRate() }.getOrDefault(0).takeIf { it > 0 } ?: 24_000
                        val allFloats = FloatAccumulator(clauses.size * nativeRate * 2)
                        val dynamicPauseMs = (safePauseMs * expressiveness.silenceScaleMul).roundToInt().coerceIn(50, 800)
                        val pauseSamples = ((nativeRate.toLong() * dynamicPauseMs) / 1000L).toInt().coerceAtLeast(16)

                        for ((clauseIdx, clause) in clauses.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            if (!isLiveRequest) {
                                yieldForLivePlayback(isBackgroundDownload, lockPriorityCounter)
                            }
                            // Lock only the native inference so streaming playback and prefetch
                            // can share the model fairly between clauses.
                            val rawChunk = voiceLock.withLock {
                                tts.generate(text = clause, sid = sid, speed = effectiveRate).samples
                            }
                            if (rawChunk.isNotEmpty()) {
                                val cleanedChunk = NeuralAudioDsp.applyDeHarshAndDcRemoval(
                                    samples = rawChunk,
                                    gentleDeHarsh = (effectivePreset.isKokoroBacked && isKokoroInt8) || effectivePreset.isPiperBacked
                                )
                                applySmoothEdgeFades(cleanedChunk, nativeRate, fadeMs = 8)
                                allFloats.addAll(cleanedChunk)
                                if (clauseIdx < clauses.lastIndex) {
                                    allFloats.addZeros(pauseSamples)
                                }
                            }
                        }

                        if (allFloats.isEmpty()) {
                            return@withContext Result.failure(IllegalStateException("Áudio neural vazio gerado (${effectivePreset.displayName})."))
                        }

                        var monoFloat = allFloats.toFloatArray()
                        val pitchMul = pitch.coerceIn(0.72f, 1.42f)
                        if (abs(pitchMul - 1.0f) >= 0.025f) {
                            monoFloat = NeuralAudioDsp.applyTimbreShaping(
                                pcm = monoFloat,
                                sampleRate = nativeRate,
                                pitchRatio = pitchMul,
                                brightnessTilt = 0.5f
                            )
                        }

                        Result.success(
                            finalizeNativeFloatToTrimmed48kPcm(
                                nativeFloat = monoFloat,
                                nativeRate = nativeRate,
                                voiceQuality = voiceQuality,
                                preserveDynamics = effectivePreset.isKokoroBacked,
                                forceSincResample = effectivePreset.isKokoroBacked
                            )
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Log.e(TAG, "Offline neural synthesis failed ($voiceOrCloneId)", t)
                        Result.failure(
                            if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Falha nativa no motor neural offline.", t)
                        )
                    }
                }
        } finally {
            if (isLiveRequest) {
                lockPriorityCounter.decrementAndGet()
                livePlaybackPriorityCount.decrementAndGet()
            }
        }
    }

    /**
     * Clause-by-clause streaming synthesis used by the standalone Paradee-8M engine and
     * Kokoro-82M Original. Each synthesizer runs its own ONNX session, lock, and DSP chain.
     */
    suspend fun synthesizeStreamingToMono48kPcm(
        text: String,
        voiceOrCloneId: String,
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f,
        voiceQuality: TtsVoiceQuality = TtsVoiceQuality.BALANCED,
        expressiveness: TtsExpressiveness = TtsExpressiveness.DEFAULT,
        sentencePauseMs: Int = 160,
        onClauseTiming: ((clauseStartInInput: Int, clauseEndInInput: Int, speechDurationMs: Long, totalChunkMs: Long, clausePcm48k: ByteArray) -> Unit)? = null,
        onChunk48k: suspend (pcmChunk48k: ByteArray, leadingTrimMs: Long) -> Unit
    ): Result<Unit> {
        val safePauseMs = sentencePauseMs.coerceIn(50, 800)
        // Other offline voices (Piper, Phonon, Kitten) synthesize the full segment at once.
        val streamingPreset = resolvePresetOrLegacyAlias(voiceOrCloneId)
        if (streamingPreset == null || (!streamingPreset.isKokoroBacked && !streamingPreset.isParadeeBacked)) {
            return try {
                val rawText = text.trim()
                if (rawText.isEmpty()) return Result.success(Unit)
                val single = synthesizeToMono48kPcm(
                    text = rawText,
                    voiceOrCloneId = voiceOrCloneId,
                    speechRate = speechRate,
                    pitch = pitch,
                    voiceQuality = voiceQuality,
                    expressiveness = expressiveness,
                    sentencePauseMs = sentencePauseMs,
                    isBackgroundDownload = false
                ).getOrThrow()
                if (single.first.isNotEmpty()) {
                    val leadShift = text.indexOf(rawText).coerceAtLeast(0)
                    val durMs = ((single.first.size / 2L) * 1000L / 48_000L).coerceAtLeast(1L)
                    // Publish clause timing BEFORE onChunk48k (which blocks on AudioTrack.write).
                    onClauseTiming?.invoke(
                        leadShift,
                        leadShift + rawText.length,
                        durMs,
                        durMs,
                        single.first
                    )
                    onChunk48k(single.first, single.second)
                }
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Streaming offline neural synthesis failed ($voiceOrCloneId)", t)
                Result.failure(
                    if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Falha nativa no motor neural offline.", t)
                )
            }
        }
        val lockKey = synthesisLockKeyFor(voiceOrCloneId)
        val lockPriorityCounter = livePlaybackPriorityByLock.computeIfAbsent(lockKey) { AtomicInteger(0) }
        livePlaybackPriorityCount.incrementAndGet()
        lockPriorityCounter.incrementAndGet()
        val voiceLock = synthesisLocks.computeIfAbsent(lockKey) { Mutex() }
        return try {
            withContext(Dispatchers.IO) {
                    try {
                        val rawText = text.trim()
                        if (rawText.isEmpty()) return@withContext Result.success(Unit)

                        val effectivePreset = streamingPreset
                        val langPrefix = effectivePreset.languageCode.substringBefore('-').lowercase()
                        val inferenceMapping = prepareTextMappingForInference(text, langPrefix)
                        val normalizedText = inferenceMapping.text
                        if (normalizedText.isEmpty()) return@withContext Result.success(Unit)

                        if (effectivePreset.isParadeeBacked) {
                            return@withContext runParadeeStreamingPipeline(
                                preset = effectivePreset,
                                inferenceMapping = inferenceMapping,
                                voiceLock = voiceLock,
                                speechRate = speechRate,
                                pitch = pitch,
                                expressiveness = expressiveness,
                                safePauseMs = safePauseMs,
                                onClauseTiming = onClauseTiming,
                                onChunk48k = onChunk48k
                            )
                        }

                        // Kokoro-82M Original: keep natural full sentences instead of chopping mid-sentence.
                        val maxChars = resolveKokoroClauseMaxChars(voiceQuality)
                        val clauses = OfflineNeuralPhonemizer.splitNeuralClauses(normalizedText, maxChars = maxChars)
                            .mapNotNull { c -> sanitizeKokoroClauseText(c).takeIf { it.isNotEmpty() } }
                        if (clauses.isEmpty()) return@withContext Result.success(Unit)
                        val clauseRanges = locateClauseRanges(normalizedText, clauses)

                        val effectiveRate = computeKokoroOriginalRate(speechRate, expressiveness)
                        val tts = getOrCreateKokoroTts(kokoroLang = effectivePreset.kokoroLang)
                        val isKokoroInt8 = hasKokoroInt8Model(kokoroDir)
                        val speakerCount = runCatching { tts.numSpeakers() }.getOrDefault(0)
                        if (speakerCount <= 0) {
                            error("Modelo Kokoro sem locutores válidos ($speakerCount).")
                        }
                        val sid = effectivePreset.kokoroSid.coerceIn(0, speakerCount - 1)
                        val nativeRate = runCatching { tts.sampleRate() }.getOrDefault(0).takeIf { it > 0 } ?: 24_000
                        val dynamicPauseMs = (safePauseMs * expressiveness.silenceScaleMul).roundToInt().coerceIn(50, 800)
                        val pauseSamples = ((nativeRate.toLong() * dynamicPauseMs) / 1000L).toInt().coerceAtLeast(16)
                        val pitchMul = pitch.coerceIn(0.72f, 1.42f)
                        val applyPitch = abs(pitchMul - 1.0f) >= 0.025f

                        var emittedAny = false
                        for ((clauseIdx, clause) in clauses.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            val rawChunk = voiceLock.withLock {
                                tts.generate(text = clause, sid = sid, speed = effectiveRate).samples
                            }
                            if (rawChunk.isEmpty()) continue

                            var chunkFloat = NeuralAudioDsp.applyDeHarshAndDcRemoval(
                                samples = rawChunk,
                                gentleDeHarsh = isKokoroInt8
                            )
                            applySmoothEdgeFades(chunkFloat, nativeRate, fadeMs = 8)
                            if (applyPitch) {
                                chunkFloat = NeuralAudioDsp.applyTimbreShaping(
                                    pcm = chunkFloat,
                                    sampleRate = nativeRate,
                                    pitchRatio = pitchMul,
                                    brightnessTilt = 0.5f
                                )
                            }
                            chunkFloat = NeuralAudioDsp.limitPeakOnly(chunkFloat)

                            val nativeWithPause = if (clauseIdx < clauses.lastIndex) {
                                FloatArray(chunkFloat.size + pauseSamples).also { arr ->
                                    chunkFloat.copyInto(arr, 0)
                                }
                            } else {
                                chunkFloat
                            }

                            val upsampled48k = NeuralAudioDsp.resampleSincMono(nativeWithPause, nativeRate, 48_000)
                            val rawPcm = floatMonoToPcm16Le(upsampled48k)

                            val (emitBytes, leadTrimMs) = if (!emittedAny) {
                                trimPcmSilenceWithOffset(rawPcm, 48_000)
                            } else {
                                rawPcm to 0L
                            }
                            if (emitBytes.isNotEmpty()) {
                                emittedAny = true
                                val normRange = clauseRanges.getOrNull(clauseIdx)
                                if (onClauseTiming != null && normRange != null) {
                                    val mapLen = inferenceMapping.text.length
                                    val inStart = inferenceMapping.mapToOriginalStart[normRange.first.coerceIn(0, mapLen - 1)]
                                    val inEnd = inferenceMapping.mapToOriginalEnd[normRange.last.coerceIn(0, mapLen - 1)]
                                        .coerceAtLeast(inStart + 1)
                                    val totalChunkMs = ((emitBytes.size / 2L) * 1000L / 48_000L).coerceAtLeast(1L)
                                    val speechMs = if (clauseIdx < clauses.lastIndex) {
                                        ((chunkFloat.size.toLong() * 1000L) / nativeRate - leadTrimMs).coerceIn(45L, totalChunkMs)
                                    } else {
                                        totalChunkMs
                                    }
                                    // Publish real clause timings BEFORE AudioTrack.write blocks for the clause duration.
                                    onClauseTiming.invoke(inStart, inEnd, speechMs, totalChunkMs, emitBytes)
                                }
                                onChunk48k(emitBytes, leadTrimMs)
                            }
                        }

                        if (!emittedAny) {
                            return@withContext Result.failure(IllegalStateException("Áudio neural vazio gerado (${effectivePreset.displayName})."))
                        }
                        Result.success(Unit)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Log.e(TAG, "Streaming offline neural synthesis failed ($voiceOrCloneId)", t)
                        Result.failure(
                            if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Falha nativa no motor neural offline.", t)
                        )
                    }
                }
        } finally {
            lockPriorityCounter.decrementAndGet()
            livePlaybackPriorityCount.decrementAndGet()
        }
    }

    private fun ensurePhononVoiceLoaded(instance: PhononTTS, dir: File, voiceName: String, lang: String) {
        if (voiceName.isBlank()) return
        if (voiceName !in instance.voices) {
            val voiceFile = File(dir, "voices/$voiceName.safetensors")
            if (voiceFile.isFile && voiceFile.length() > 512L) {
                instance.addVoice(voiceName, voiceFile.absolutePath)
            }
        }
        if (voiceName !in instance.voices) {
            throw IllegalStateException(
                "Voz '$voiceName' não está disponível no modelo Phonon ${lang.uppercase()}. Baixe ou reinstale a voz."
            )
        }
        instance.setVoice(voiceName)
    }

    private suspend fun getOrCreatePhononTts(langPrefix: String, voiceName: String): PhononTTS = ttsMutex.withLock {
        val lang = langPrefix.lowercase()
        val dir = resolveInstalledPhononModelDir(lang)
            ?: error("Modelo Phonon ${lang.uppercase()} ainda não foi instalado nas Vozes Neurais Offline.")
        val cacheKey = dir.name
        phononTtsCache[cacheKey]?.let { existing ->
            val ok = runCatching {
                existing.setLanguage(lang)
                ensurePhononVoiceLoaded(existing, dir, voiceName, lang)
            }.isSuccess
            if (ok) return@withLock existing
            phononTtsCache.remove(cacheKey)
            runCatching { existing.close() }
        }
        while (phononTtsCache.size >= 1) {
            val key = phononTtsCache.keys.firstOrNull() ?: break
            phononTtsCache.remove(key)?.let { runCatching { it.close() } }
        }
        val rayonThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4).toString()
        runCatching { android.system.Os.setenv("RAYON_NUM_THREADS", rayonThreads, true) }
        val instance = PhononTTS(dir.absolutePath, lang)
        try {
            ensurePhononVoiceLoaded(instance, dir, voiceName, lang)
        } catch (t: Throwable) {
            runCatching { instance.close() }
            throw t
        }
        phononTtsCache[cacheKey] = instance
        instance
    }

    private suspend fun runPhononSynthesisPipeline(
        preset: NeuralVoicePreset,
        text: String,
        pitch: Float,
        voiceQuality: TtsVoiceQuality
    ): Result<Pair<ByteArray, Long>> {
        return try {
            if (!PhononNativeSupport.isAbiSupported()) {
                return Result.failure(
                    IllegalStateException("Phonon requer Android ARM64 (arm64-v8a) ou emulador x86_64. Este aparelho não é compatível.")
                )
            }
            val tts = getOrCreatePhononTts(preset.phononModelLang, preset.phononVoiceName.orEmpty())
            val collected = FloatAccumulator(24_000 * 4)
            tts.speak(text) { pcm ->
                if (pcm.isNotEmpty()) {
                    collected.addAll(pcm)
                }
                true
            }
            if (collected.isEmpty()) {
                return Result.failure(IllegalStateException("Áudio Phonon vazio gerado (${preset.displayName})."))
            }
            var monoFloat = NeuralAudioDsp.applyDeHarshAndDcRemoval(
                samples = collected.toFloatArray(),
                gentleDeHarsh = false
            )
            val nativeRate = 24_000
            applySmoothEdgeFades(monoFloat, nativeRate, fadeMs = 8)
            val pitchMul = pitch.coerceIn(0.72f, 1.42f)
            if (abs(pitchMul - 1.0f) >= 0.025f) {
                monoFloat = NeuralAudioDsp.applyTimbreShaping(
                    pcm = monoFloat,
                    sampleRate = nativeRate,
                    pitchRatio = pitchMul,
                    brightnessTilt = 0.5f
                )
            }
            Result.success(
                finalizeNativeFloatToTrimmed48kPcm(
                    nativeFloat = monoFloat,
                    nativeRate = nativeRate,
                    voiceQuality = voiceQuality
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Phonon synthesis failed (${preset.id})", t)
            val err = when (t) {
                is UnsatisfiedLinkError -> IllegalStateException(
                    "Biblioteca nativa do Phonon (libptts_ffi.so) não está presente neste APK.",
                    t
                )
                is Exception -> t
                else -> IllegalStateException(t.localizedMessage ?: "Falha nativa no motor Phonon.", t)
            }
            Result.failure(err)
        }
    }

    private fun paradeeCacheKey(packKey: String, modelFile: String): String =
        "${packKey.lowercase()}:$modelFile"

    private suspend fun getOrCreateParadeeEngine(packKey: String, modelFile: String): ParadeeTtsEngine = ttsMutex.withLock {
        val cleanPack = packKey.lowercase()
        val dir = paradeePackDir(cleanPack)
        if (!ParadeeTtsEngine.isValidModelInDir(dir, modelFile)) {
            error("Modelo Paradee-8M ($modelFile) ainda não foi baixado nas Vozes Neurais Offline.")
        }
        val cacheKey = paradeeCacheKey(cleanPack, modelFile)
        paradeeEngineCache[cacheKey]?.let { return@withLock it }
        while (paradeeEngineCache.size >= 3) {
            val oldest = paradeeEngineCache.keys.firstOrNull() ?: break
            paradeeEngineCache.remove(oldest)?.let { runCatching { it.close() } }
        }
        val instance = ParadeeTtsEngine(
            modelFile = File(dir, modelFile),
            configFile = File(dir, ParadeeTtsEngine.CONFIG_FILE_NAME),
            context = appContext
        )
        paradeeEngineCache[cacheKey] = instance
        instance
    }

    private suspend fun runParadeeSynthesisPipeline(
        preset: NeuralVoicePreset,
        normalizedText: String,
        speechRate: Float,
        pitch: Float,
        voiceQuality: TtsVoiceQuality,
        expressiveness: TtsExpressiveness,
        sentencePauseMs: Int
    ): Result<Pair<ByteArray, Long>> {
        return try {
            val modelFile = preset.paradeeModelFile?.takeIf { it.isNotBlank() }
                ?: error("Arquivo ONNX Paradee-8M ausente para ${preset.displayName}.")
            val engine = getOrCreateParadeeEngine(preset.paradeePackKey, modelFile)
            val nativeRate = engine.sampleRate
            val dynamicPauseMs = (sentencePauseMs.coerceIn(50, 800) * expressiveness.silenceScaleMul)
                .roundToInt()
                .coerceIn(40, 800)
            val gapSamples = ((nativeRate.toLong() * dynamicPauseMs) / 1000L).toInt().coerceAtLeast(16)
            var monoFloat = engine.synthesize(
                text = normalizedText,
                lang = preset.languageCode,
                voiceKey = preset.paradeeVoiceKey.orEmpty(),
                fallbackVoiceIndex = preset.paradeeVoiceIndex,
                speed = speechRate.coerceIn(0.60f, 2.0f),
                gapSamples = gapSamples
            )
            if (monoFloat.isEmpty()) {
                return Result.failure(IllegalStateException("Áudio Paradee-8M vazio gerado (${preset.displayName})."))
            }
            val pitchMul = pitch.coerceIn(0.72f, 1.42f)
            if (abs(pitchMul - 1.0f) >= 0.025f) {
                monoFloat = NeuralAudioDsp.applyTimbreShaping(
                    pcm = monoFloat,
                    sampleRate = nativeRate,
                    pitchRatio = pitchMul,
                    brightnessTilt = 0.5f
                )
            }
            Result.success(
                finalizeNativeFloatToTrimmed48kPcm(
                    nativeFloat = monoFloat,
                    nativeRate = nativeRate,
                    voiceQuality = voiceQuality,
                    preserveDynamics = true,
                    forceSincResample = true
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Paradee-8M synthesis failed (${preset.id})", t)
            Result.failure(
                if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Falha no motor Paradee-8M.", t)
            )
        }
    }

    private suspend fun runParadeeStreamingPipeline(
        preset: NeuralVoicePreset,
        inferenceMapping: MappedText,
        voiceLock: Mutex,
        speechRate: Float,
        pitch: Float,
        expressiveness: TtsExpressiveness,
        safePauseMs: Int,
        onClauseTiming: ((clauseStartInInput: Int, clauseEndInInput: Int, speechDurationMs: Long, totalChunkMs: Long, clausePcm48k: ByteArray) -> Unit)?,
        onChunk48k: suspend (pcmChunk48k: ByteArray, leadingTrimMs: Long) -> Unit
    ): Result<Unit> {
        val modelFile = preset.paradeeModelFile?.takeIf { it.isNotBlank() }
            ?: error("Arquivo ONNX Paradee-8M ausente para ${preset.displayName}.")
        val engine = getOrCreateParadeeEngine(preset.paradeePackKey, modelFile)
        val clauses = engine.prepareStreamingClauses(inferenceMapping.text, preset.languageCode)
        if (clauses.isEmpty()) return Result.success(Unit)

        val nativeRate = engine.sampleRate
        val safeSpeed = speechRate.coerceIn(0.60f, 2.0f)
        val voiceKey = preset.paradeeVoiceKey.orEmpty()
        val dynamicPauseMs = (safePauseMs * expressiveness.silenceScaleMul).roundToInt().coerceIn(40, 800)
        val pauseSamples = ((nativeRate.toLong() * dynamicPauseMs) / 1000L).toInt().coerceAtLeast(16)
        val pitchMul = pitch.coerceIn(0.72f, 1.42f)
        val applyPitch = abs(pitchMul - 1.0f) >= 0.025f
        val mapLen = inferenceMapping.text.length

        var emittedAny = false
        for ((idx, clause) in clauses.withIndex()) {
            currentCoroutineContext().ensureActive()
            var chunkFloat = voiceLock.withLock {
                engine.synthesizeClause(
                    clause = clause,
                    voiceKey = voiceKey,
                    fallbackVoiceIndex = preset.paradeeVoiceIndex,
                    speed = safeSpeed
                )
            }
            if (chunkFloat.isEmpty()) continue
            if (applyPitch) {
                chunkFloat = NeuralAudioDsp.applyTimbreShaping(
                    pcm = chunkFloat,
                    sampleRate = nativeRate,
                    pitchRatio = pitchMul,
                    brightnessTilt = 0.5f
                )
            }
            chunkFloat = NeuralAudioDsp.limitPeakOnly(chunkFloat)
            val nativeWithPause = if (idx < clauses.lastIndex) {
                FloatArray(chunkFloat.size + pauseSamples).also { arr ->
                    chunkFloat.copyInto(arr, 0)
                }
            } else {
                chunkFloat
            }
            val upsampled48k = NeuralAudioDsp.resampleSincMono(nativeWithPause, nativeRate, 48_000)
            val rawPcm = floatMonoToPcm16Le(upsampled48k)
            val (emitBytes, leadTrimMs) = if (!emittedAny) {
                trimPcmSilenceWithOffset(rawPcm, 48_000)
            } else {
                rawPcm to 0L
            }
            if (emitBytes.isNotEmpty()) {
                emittedAny = true
                if (onClauseTiming != null && mapLen > 0) {
                    val inStart = inferenceMapping.mapToOriginalStart[clause.textRange.first.coerceIn(0, mapLen - 1)]
                    val inEnd = inferenceMapping.mapToOriginalEnd[clause.textRange.last.coerceIn(0, mapLen - 1)]
                        .coerceAtLeast(inStart + 1)
                    val totalChunkMs = ((emitBytes.size / 2L) * 1000L / 48_000L).coerceAtLeast(1L)
                    val speechMs = if (idx < clauses.lastIndex) {
                        ((chunkFloat.size.toLong() * 1000L) / nativeRate - leadTrimMs).coerceIn(45L, totalChunkMs)
                    } else {
                        totalChunkMs
                    }
                    // Publish Paradee clause timings BEFORE AudioTrack.write blocks for the clause duration.
                    onClauseTiming.invoke(inStart, inEnd, speechMs, totalChunkMs, emitBytes)
                }
                onChunk48k(emitBytes, leadTrimMs)
            }
        }
        if (!emittedAny) {
            return Result.failure(IllegalStateException("Áudio Paradee-8M vazio gerado (${preset.displayName})."))
        }
        return Result.success(Unit)
    }

    private suspend fun getOrCreateKittenEngine(langPrefix: String): KittenTtsEngine = ttsMutex.withLock {
        val lang = langPrefix.lowercase()
        val dir = kittenModelDir(lang)
        if (!KittenTtsEngine.isValidDir(dir, lang)) {
            error("Modelo Kitten TTS 2 Nano ${lang.uppercase()} ainda não foi baixado nas Vozes Neurais Offline.")
        }
        kittenEngineCache[lang]?.let { return@withLock it }
        while (kittenEngineCache.size >= 2) {
            val key = kittenEngineCache.keys.firstOrNull() ?: break
            kittenEngineCache.remove(key)?.let { runCatching { it.close() } }
        }
        val instance = KittenTtsEngine(dir, lang, appContext)
        kittenEngineCache[lang] = instance
        instance
    }

    private fun kittenTimingKey(normalizedText: String, voiceId: String, speechRate: Float, pitch: Float): String {
        val canonicalId = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(voiceId)?.id ?: voiceId
        return "$canonicalId|${normalizedText.length}|${normalizedText.hashCode()}|$speechRate|$pitch"
    }

    internal fun takeKittenWordTimings(
        normalizedText: String,
        voiceId: String,
        speechRate: Float,
        pitch: Float
    ): List<KittenWordTiming> =
        kittenWordTimingsCache.remove(kittenTimingKey(normalizedText, voiceId, speechRate, pitch)).orEmpty()

    private suspend fun runKittenSynthesisPipeline(
        preset: NeuralVoicePreset,
        normalizedText: String,
        speechRate: Float,
        pitch: Float,
        voiceQuality: TtsVoiceQuality
    ): Result<Pair<ByteArray, Long>> {
        return try {
            val lang = preset.kittenModelLang.ifBlank { OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG }
            val engine = getOrCreateKittenEngine(lang)
            val kittenResult = engine.synthesize(
                text = normalizedText,
                voiceKey = preset.kittenVoiceKey.orEmpty(),
                speed = speechRate.coerceIn(0.60f, 2.0f)
            )
            val raw = kittenResult.samples
            if (raw.isEmpty()) {
                return Result.failure(IllegalStateException("Áudio Kitten vazio gerado (${preset.displayName})."))
            }
            var monoFloat = NeuralAudioDsp.applyDeHarshAndDcRemoval(
                samples = raw,
                gentleDeHarsh = false
            )
            val nativeRate = KittenVoicePack.SAMPLE_RATE
            applySmoothEdgeFades(monoFloat, nativeRate, fadeMs = 8)
            val pitchMul = pitch.coerceIn(0.72f, 1.42f)
            if (abs(pitchMul - 1.0f) >= 0.025f) {
                monoFloat = NeuralAudioDsp.applyTimbreShaping(
                    pcm = monoFloat,
                    sampleRate = nativeRate,
                    pitchRatio = pitchMul,
                    brightnessTilt = 0.5f
                )
            }
            val finalized = finalizeNativeFloatToTrimmed48kPcm(
                nativeFloat = monoFloat,
                nativeRate = nativeRate,
                voiceQuality = voiceQuality
            )
            val leadTrimMs = finalized.second
            val adjustedTimings = kittenResult.wordTimings.map { t ->
                val s = (t.startMs - leadTrimMs).coerceAtLeast(0L)
                val e = (t.endMs - leadTrimMs).coerceAtLeast(s)
                t.copy(startMs = s, endMs = maxOf(e, s + 15L))
            }
            if (adjustedTimings.isNotEmpty()) {
                if (kittenWordTimingsCache.size > 24) kittenWordTimingsCache.clear()
                kittenWordTimingsCache[kittenTimingKey(normalizedText, preset.id, speechRate, pitch)] = adjustedTimings
            }
            Result.success(finalized)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Kitten synthesis failed (${preset.id})", t)
            Result.failure(
                if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Falha no motor Kitten TTS 2 Nano.", t)
            )
        }
    }

    private fun applySmoothEdgeFades(samples: FloatArray, sampleRate: Int, fadeMs: Int = 8) {
        if (samples.size < 32) return
        val fadeSamples = minOf(((sampleRate * fadeMs) / 1000).coerceAtLeast(16), samples.size / 6)
        for (i in 0 until fadeSamples) {
            val w = (0.5 * (1.0 - cos((PI * i) / fadeSamples))).toFloat()
            samples[i] *= w
            samples[samples.lastIndex - i] *= w
        }
    }

    private fun floatMonoToPcm16Le(samples: FloatArray): ByteArray {
        val pcmBytes = ByteArray(samples.size * 2)
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in samples.indices) {
            val raw = samples[i]
            val safe = if (raw.isFinite()) raw.coerceIn(-0.99f, 0.99f) else 0f
            bb.putShort(i * 2, (safe * 32767f).roundToInt().toShort())
        }
        return pcmBytes
    }

    private fun finalizeNativeFloatToTrimmed48kPcm(
        nativeFloat: FloatArray,
        nativeRate: Int,
        voiceQuality: TtsVoiceQuality = TtsVoiceQuality.BALANCED,
        preserveDynamics: Boolean = false,
        forceSincResample: Boolean = false,
        trimThreshold: Int = 180,
        trimLeadPadMs: Int = 25,
        trimTailPadMs: Int = 50
    ): Pair<ByteArray, Long> {
        val leveled = if (preserveDynamics) {
            NeuralAudioDsp.limitPeakOnly(nativeFloat)
        } else {
            normalizeOutputGain(nativeFloat)
        }
        val resampled48k = when {
            forceSincResample || voiceQuality == TtsVoiceQuality.HIGH || nativeRate == 24_000 ->
                NeuralAudioDsp.resampleSincMono(leveled, nativeRate, 48_000)
            else ->
                NeuralAudioDsp.resampleCubicMono(leveled, nativeRate, 48_000)
        }
        val pcmBytes = floatMonoToPcm16Le(resampled48k)
        return trimPcmSilenceWithOffset(
            pcmBytes = pcmBytes,
            sampleRate = 48_000,
            threshold = trimThreshold,
            leadPadMs = trimLeadPadMs,
            tailPadMs = trimTailPadMs
        )
    }

    private fun normalizeOutputGain(samples: FloatArray): FloatArray {
        if (samples.isEmpty()) return samples
        var peak = 0f
        var sumSq = 0.0
        var hasNonFinite = false
        for (v in samples) {
            if (!v.isFinite()) {
                hasNonFinite = true
                continue
            }
            val a = abs(v)
            if (a > peak) peak = a
            sumSq += v * v
        }
        val rms = sqrt(sumSq / samples.size.coerceAtLeast(1)).toFloat()
        if (peak <= 0.01f || rms < 0.015f) {
            return if (hasNonFinite) FloatArray(samples.size) { i -> samples[i].takeIf { it.isFinite() } ?: 0f } else samples
        }
        val gain = when {
            peak > 0.96f -> 0.92f / peak
            peak < 0.55f -> (0.76f / peak).coerceAtMost(1.45f)
            else -> 1f
        }
        if (abs(gain - 1f) < 0.04f && !hasNonFinite) return samples
        return FloatArray(samples.size) { i ->
            val v = samples[i]
            if (v.isFinite()) (v * gain).coerceIn(-0.97f, 0.97f) else 0f
        }
    }

    private fun prepareTextForInference(rawText: String, langPrefix: String): String =
        prepareTextForInferenceMapped(rawText, langPrefix).text

    internal fun prepareTextForInferenceMapped(rawText: String, langPrefix: String): MappedText {
        return when (langPrefix) {
            "pt" -> PortuguesePhonemizer.normalizePortugueseTextMapped(rawText)
            "en" -> MultilingualPhonemizer.normalizeEnglishTextMapped(rawText)
            else -> MappedText.identity(rawText)
                .replace(Regex("(^|\\n)\\s*[—–-]\\s+")) { m -> m.groupValues[1] }
                .replace(Regex("\\s+[—–]\\s+")) { ", " }
                .replaceChar('—', ',')
                .replaceChar('–', ',')
                .replaceChar('“', '"')
                .replaceChar('”', '"')
                .replaceChar('’', '\'')
                .replaceChar('‘', '\'')
                .replaceLiteral("...", "…")
                .replace(Regex("\\s+")) { " " }
                .trim()
        }
    }

    /**
     * Maps the normalized inference text back to the caller's original text.
     * Word timings computed on the spoken/normalized text can be projected onto the
     * displayed words (for example "21" spoken as "vinte e um").
     */
    internal fun inferenceTextMapping(rawText: String, voiceOrCloneId: String): SpokenTextMapping {
        val preset = resolvePresetOrLegacyAlias(voiceOrCloneId)
        if (preset?.isPhononBacked == true) {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return MappedText(trimmed, IntArray(0), IntArray(0)).toSpokenMapping()
            val leadShift = rawText.indexOf(trimmed).coerceAtLeast(0)
            return MappedText.identity(trimmed).shiftOriginalOffsets(leadShift).toSpokenMapping()
        }
        val mapped = prepareTextMappingForInference(rawText, resolveLanguageForVoice(voiceOrCloneId))
        return mapped.toSpokenMapping()
    }

    private fun prepareTextMappingForInference(rawInput: String, langPrefix: String): MappedText {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return MappedText(trimmed, IntArray(0), IntArray(0))
        val leadShift = rawInput.indexOf(trimmed).coerceAtLeast(0)
        return prepareTextForInferenceMapped(trimmed, langPrefix).shiftOriginalOffsets(leadShift)
    }

    /** Each voice family/language gets its own synthesis lock so one busy voice never blocks the others. */
    private suspend fun yieldForLivePlayback(
        isBackgroundDownload: Boolean,
        lockPriorityCounter: AtomicInteger
    ) {
        while (if (isBackgroundDownload) livePlaybackPriorityCount.get() > 0 else lockPriorityCounter.get() > 0) {
            currentCoroutineContext().ensureActive()
            delay(if (isBackgroundDownload) 35L else 20L)
        }
    }

    fun hasDistinctSynthesisLock(voiceA: String, voiceB: String?): Boolean {
        if (voiceB.isNullOrBlank()) return false
        return synthesisLockKeyFor(voiceA) != synthesisLockKeyFor(voiceB)
    }

    private fun synthesisLockKeyFor(voiceOrCloneId: String): String =
        resolveSynthesisLockKey(voiceOrCloneId)

    private fun synthesisLockFor(voiceOrCloneId: String): Mutex =
        synthesisLocks.computeIfAbsent(synthesisLockKeyFor(voiceOrCloneId)) { Mutex() }

    private fun resolveLanguageForVoice(voiceOrCloneId: String): String {
        val langCode = resolvePresetOrLegacyAlias(voiceOrCloneId)?.languageCode ?: "pt-BR"
        return langCode.substringBefore('-').lowercase()
    }

    private fun createValidatedOfflineTts(config: OfflineTtsConfig, label: String): OfflineTts {
        val instance = OfflineTts(assetManager = null, config = config)
        val ptr = readNativePtr(instance)
        if (ptr == 0L) {
            error("Falha nativa ao carregar motor neural ($label). Baixe ou reinstale o pacote.")
        }
        val sr = runCatching { instance.sampleRate() }.getOrDefault(0)
        val speakers = runCatching { instance.numSpeakers() }.getOrDefault(-1)
        if (sr <= 0 || speakers < 0) {
            runCatching { instance.free() }
            error("Configuração neural inválida para $label (sr=$sr, spk=$speakers).")
        }
        return instance
    }

    private fun readNativePtr(tts: OfflineTts): Long {
        return runCatching {
            val f = OfflineTts::class.java.getDeclaredField("ptr")
            f.isAccessible = true
            (f.get(tts) as? Long) ?: 0L
        }.getOrDefault(-1L)
    }

    private suspend fun getOrCreateKokoroTts(
        kokoroLang: String
    ): OfflineTts = ttsMutex.withLock {
        val normLang = kokoroLang.ifBlank { "pt-br" }.lowercase()
        val cacheKey = buildKokoroCacheKey(normLang)
        ttsCache[cacheKey]?.let { existing ->
            if (readNativePtr(existing) != 0L) return@withLock existing
            ttsCache.remove(cacheKey)
        }

        unwrapNestedModelRootIfNeeded(kokoroDir, listOf("model.int8.onnx", "model.onnx", "voices.bin"))
        val modelFile = selectKokoroModelFile(kokoroDir)
        if (modelFile == null || !hasValidKokoroBase(kokoroDir)) {
            refreshLocalInventory()
            error("Base Kokoro-82M Original ausente ou incompleta. Baixe o Kokoro Original INT8 nas Vozes Neurais.")
        }
        val voicesFile = File(kokoroDir, "voices.bin")
        val tokensFile = File(kokoroDir, "tokens.txt")
        val espeakDir = findEspeakDataDir(kokoroDir, allowSharedKokoroFallback = false)
            ?: error("Diretório espeak-ng-data incompleto ou ausente no pacote Kokoro.")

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

        val cores = Runtime.getRuntime().availableProcessors()
        val threads = cores.coerceIn(2, 4)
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
            silenceScale = 0.20f
        )

        val instance = createValidatedOfflineTts(config, "Kokoro:$normLang")
        ttsCache[cacheKey] = instance
        instance
    }

    private suspend fun getOrCreatePiperTts(
        preset: NeuralVoicePreset,
        expressiveness: TtsExpressiveness = TtsExpressiveness.DEFAULT
    ): OfflineTts = ttsMutex.withLock {
        val cacheKey = "piper:${preset.id}:${expressiveness.name}"
        ttsCache[cacheKey]?.let { existing ->
            if (readNativePtr(existing) != 0L) return@withLock existing
            ttsCache.remove(cacheKey)
        }

        val dir = File(piperDir, safeFileBase(preset.id))
        if (!hasValidPiperDir(dir)) {
            error("Pacote de voz '${preset.displayName}' ainda não foi baixado.")
        }

        val onnxFile = dir.listFiles()?.firstOrNull {
            it.isFile && it.name.endsWith(".onnx") && it.length() > 2_000_000L
        } ?: error("Arquivo .onnx ausente em ${dir.name}")
        val tokensFile = File(dir, "tokens.txt")
        val espeakDir = findEspeakDataDir(dir, allowSharedKokoroFallback = true)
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
                    noiseScale = expressiveness.piperNoiseScale,
                    noiseScaleW = expressiveness.piperNoiseScaleW,
                    lengthScale = 1.0f
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu"
            ),
            maxNumSentences = 1,
            silenceScale = (0.25f * expressiveness.silenceScaleMul).coerceIn(0.08f, 0.45f)
        )

        val instance = createValidatedOfflineTts(config, "Piper:${preset.displayName}")
        ttsCache[cacheKey] = instance
        instance
    }

    private fun evictCacheIfFull() {
        while (ttsCache.size >= 2) {
            val eldestKey = ttsCache.keys.firstOrNull() ?: break
            ttsCache.remove(eldestKey)?.let { old -> runCatching { old.free() } }
        }
    }

    private suspend fun downloadAndExtractTarBz2(
        url: String,
        destDir: File,
        progressStart: Float,
        progressEnd: Float,
        notifTaskId: String? = null,
        notifTitle: String = "Download neural",
        markerFiles: List<String> = emptyList()
    ) {
        val archiveFile = File(destDir.parentFile, "${destDir.name}.tar.bz2")
        val downloadSpan = (progressEnd - progressStart) * 0.80f
        val archiveAlreadyComplete = if (archiveFile.isFile && archiveFile.length() > 0L) {
            val probe = probeDownloadRangeSupport(url)
            if (!probe.reachable || probe.contentLength <= 0L || probe.contentLength == archiveFile.length()) {
                true
            } else {
                runCatching { archiveFile.delete() }
                false
            }
        } else {
            false
        }
        if (!archiveAlreadyComplete) {
            downloadFileTo(url, archiveFile) { frac, detail ->
                val p = progressStart + frac * downloadSpan
                _state.update { it.copy(activeDownloadProgress = p) }
                if (notifTaskId != null) {
                    DownloadNotificationBridge.updateTask(
                        context = appContext,
                        taskId = notifTaskId,
                        title = notifTitle,
                        detail = detail,
                        progress = p
                    )
                }
            }
        }

        currentCoroutineContext().ensureActive()
        val extractProg = progressStart + downloadSpan + 0.02f
        _state.update { it.copy(activeDownloadProgress = extractProg) }
        if (notifTaskId != null) {
            DownloadNotificationBridge.updateTask(
                context = appContext,
                taskId = notifTaskId,
                title = notifTitle,
                detail = "Extraindo arquivos do modelo offline...",
                progress = extractProg,
                forceNotify = true
            )
        }
        val stagingDir = File(destDir.parentFile, "${destDir.name}.staging")
        if (stagingDir.exists()) stagingDir.deleteRecursively()
        stagingDir.mkdirs()

        try {
            var extractedFileCount = 0
            BufferedInputStream(FileInputStream(archiveFile), 262_144).use { rawIn ->
                BZip2CompressorInputStream(rawIn, true).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val stagingCanonical = stagingDir.canonicalPath
                        val buffer = ByteArray(131_072)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val entry = tarIn.nextEntry ?: break
                            if (entry.isSymbolicLink || entry.isLink) continue
                            var rel = entry.name.replace('\\', '/').trimStart('/')
                            while (rel.startsWith("./")) {
                                rel = rel.removePrefix("./")
                            }
                            if (rel.isBlank() || rel == ".") continue

                            val outFile = File(stagingDir, rel)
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
                                extractedFileCount++
                            }
                        }
                    }
                }
            }
            if (extractedFileCount == 0) {
                error("Arquivo compactado vazio ou inválido ao extrair $notifTitle.")
            }
            unwrapNestedModelRootIfNeeded(stagingDir, markerFiles)
            if (destDir.exists()) destDir.deleteRecursively()
            if (!stagingDir.renameTo(destDir)) {
                stagingDir.copyRecursively(destDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            runCatching { archiveFile.delete() }
            ResumableDownloadCheckpoint.deletePartAndMeta(archiveFile)
            _state.update { it.copy(activeDownloadProgress = progressEnd) }
        } catch (ce: CancellationException) {
            runCatching { stagingDir.deleteRecursively() }
            // Keep completed archiveFile on disk so resuming skips downloading it again.
            throw ce
        } catch (e: Exception) {
            runCatching { stagingDir.deleteRecursively() }
            // Corrupt/truncated archive: remove so next attempt downloads a clean copy.
            runCatching { archiveFile.delete() }
            ResumableDownloadCheckpoint.deletePartAndMeta(archiveFile)
            throw e
        }
    }

    private suspend fun downloadFileTo(
        url: String,
        dest: File,
        onProgress: (Float, String) -> Unit
    ) = downloadFileTo(url, dest, emptyMap(), false, onProgress)

    private class RangeUnsupportedException(message: String) : IOException(message)

    private suspend fun <T> executeCancellable(req: Request, block: (okhttp3.Response) -> T): T {
        val call = httpClient.newCall(req)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { call.cancel() }
            }
        }
        return try {
            call.execute().use(block)
        } finally {
            handle?.dispose()
        }
    }

    private suspend fun downloadFileTo(
        url: String,
        dest: File,
        headers: Map<String, String>,
        skipIfComplete: Boolean = false,
        onProgress: (Float, String) -> Unit
    ) {
        dest.parentFile?.mkdirs()
        val partFile = ResumableDownloadCheckpoint.partFileForDest(dest)
        val metaFile = ResumableDownloadCheckpoint.metaFileForPart(partFile)
        if (skipIfComplete && dest.isFile && dest.length() > 0L && !partFile.exists()) {
            onProgress(1f, "Já baixado")
            return
        }
        if (partFile.isFile && !metaFile.isFile) {
            // Legacy orphan .part without a range checkpoint cannot be safely resumed.
            runCatching { partFile.delete() }
        }

        val probe = probeDownloadRangeSupport(url, headers)
        if (!probe.reachable) {
            throw IOException("Sem conexão com o servidor. Verifique sua internet e toque para continuar.")
        }
        if (probe.httpCode in 400..599 && probe.httpCode != 405 && probe.httpCode != 501) {
            error("Download HTTP ${probe.httpCode} para ${dest.name}")
        }
        val totalLen = probe.contentLength
        val canParallel = probe.acceptsRanges && totalLen >= 2_000_000L

        val savedCp = if (partFile.isFile) ResumableDownloadCheckpoint.load(metaFile) else null
        var validCp: ResumableDownloadCheckpoint? = null
        if (savedCp != null) {
            val serverMatches = savedCp.matchesServer(url, totalLen, probe.etag, probe.lastModified)
            val fileLengthValid = when (savedCp.mode) {
                DownloadResumeMode.PARALLEL -> totalLen > 0L && partFile.length() == totalLen
                DownloadResumeMode.SINGLE -> totalLen <= 0L || partFile.length() <= totalLen
            }
            if (serverMatches && fileLengthValid) {
                validCp = savedCp
            } else {
                ResumableDownloadCheckpoint.deletePartAndMeta(dest)
            }
        }

        if (validCp != null && validCp.isComplete() && partFile.isFile && partFile.length() == totalLen) {
            finalizeDownloadedPart(partFile, metaFile, dest, totalLen, onProgress)
            return
        }

        var parallelOk = false
        val tryParallel = canParallel && (validCp == null || validCp.mode == DownloadResumeMode.PARALLEL)
        if (tryParallel) {
            try {
                downloadParallelRangesResumable(
                    canonicalUrl = url,
                    initialResolvedUrl = probe.resolvedUrl,
                    partFile = partFile,
                    metaFile = metaFile,
                    existingCheckpoint = validCp,
                    totalLen = totalLen,
                    etag = probe.etag,
                    lastModified = probe.lastModified,
                    headers = headers,
                    onProgress = onProgress
                )
                parallelOk = partFile.isFile && partFile.length() == totalLen
            } catch (ce: CancellationException) {
                throw ce
            } catch (unsupported: RangeUnsupportedException) {
                Log.w(TAG, "Server ignored Range header for $url; restarting as single stream", unsupported)
                ResumableDownloadCheckpoint.deletePartAndMeta(dest)
                validCp = null
                parallelOk = false
            }
            // Note: IOException / network drops propagate directly with partFile + metaFile preserved.
        }

        if (!parallelOk) {
            val singleCp = validCp?.takeIf { it.mode == DownloadResumeMode.SINGLE }
            if (validCp != null && singleCp == null && partFile.isFile) {
                ResumableDownloadCheckpoint.deletePartAndMeta(dest)
            }
            downloadSingleStreamResumable(
                canonicalUrl = url,
                resolvedUrl = probe.resolvedUrl,
                partFile = partFile,
                metaFile = metaFile,
                acceptsRanges = probe.acceptsRanges,
                knownTotalLen = totalLen,
                etag = probe.etag,
                lastModified = probe.lastModified,
                headers = headers,
                onProgress = onProgress
            )
            if (totalLen > 0L && partFile.length() != totalLen) {
                error("Download incompleto (${partFile.length()} de $totalLen bytes).")
            }
        }
        finalizeDownloadedPart(partFile, metaFile, dest, totalLen, onProgress)
    }

    private fun finalizeDownloadedPart(
        partFile: File,
        metaFile: File,
        dest: File,
        totalLen: Long,
        onProgress: (Float, String) -> Unit
    ) {
        if (dest.exists()) dest.delete()
        if (!partFile.renameTo(dest)) {
            partFile.copyTo(dest, overwrite = true)
            runCatching { partFile.delete() }
        }
        runCatching { metaFile.delete() }
        runCatching { File(metaFile.parentFile, "${metaFile.name}.tmp").delete() }
        val mb = totalLen.takeIf { it > 0L }?.let { String.format(Locale.US, "%.1f MB", it / (1024f * 1024f)) } ?: "Concluído"
        onProgress(1f, mb)
    }

    /** Only sends auth headers to Hugging Face itself, never to the signed CDN redirect URL. */
    private fun Request.Builder.applyDownloadHeaders(url: String, headers: Map<String, String>) {
        if (headers.isEmpty()) return
        val host = runCatching { java.net.URI(url).host.orEmpty().lowercase() }.getOrDefault("")
        if (host == "huggingface.co" || host.endsWith(".huggingface.co")) {
            headers.forEach { (k, v) -> header(k, v) }
        }
    }

    private data class RangeProbeResult(
        val resolvedUrl: String,
        val contentLength: Long,
        val acceptsRanges: Boolean,
        val etag: String? = null,
        val lastModified: String? = null,
        val reachable: Boolean = true,
        val httpCode: Int = 200
    )

    private fun probeDownloadRangeSupport(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): RangeProbeResult {
        var reached = false
        var lastCode = 0
        val headReq = Request.Builder().url(url).apply {
            applyDownloadHeaders(url, headers)
        }.head().build()
        runCatching {
            httpClient.newCall(headReq).execute().use { resp ->
                reached = true
                lastCode = resp.code
                if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
                    val finalUrl = resp.request.url.toString()
                    val etag = resp.header("ETag")
                    val lastMod = resp.header("Last-Modified")
                    if (len > 0L) {
                        return RangeProbeResult(finalUrl, len, acceptRanges, etag, lastMod, true, resp.code)
                    }
                }
            }
        }
        val rangeProbe = Request.Builder().url(url).apply {
            applyDownloadHeaders(url, headers)
            header("Range", "bytes=0-0")
        }.build()
        return runCatching {
            httpClient.newCall(rangeProbe).execute().use { resp ->
                reached = true
                lastCode = resp.code
                val finalUrl = resp.request.url.toString()
                val etag = resp.header("ETag")
                val lastMod = resp.header("Last-Modified")
                if (resp.code == 206) {
                    val total = ResumableDownloadCheckpoint.parseContentRangeTotal(resp.header("Content-Range")) ?: -1L
                    RangeProbeResult(finalUrl, total, total > 0L, etag, lastMod, true, resp.code)
                } else {
                    val len = resp.body?.contentLength()?.takeIf { it > 0L } ?: -1L
                    RangeProbeResult(finalUrl, len, false, etag, lastMod, true, resp.code)
                }
            }
        }.getOrElse {
            RangeProbeResult(url, -1L, false, null, null, reached, lastCode)
        }
    }

    private suspend fun downloadParallelRangesResumable(
        canonicalUrl: String,
        initialResolvedUrl: String,
        partFile: File,
        metaFile: File,
        existingCheckpoint: ResumableDownloadCheckpoint?,
        totalLen: Long,
        etag: String?,
        lastModified: String?,
        headers: Map<String, String>,
        onProgress: (Float, String) -> Unit
    ) = coroutineScope {
        val connections = when {
            totalLen >= 40_000_000L -> 6
            totalLen >= 8_000_000L -> 4
            else -> 3
        }
        val baseRanges = existingCheckpoint?.ranges
            ?: ResumableDownloadCheckpoint.buildInitialParallelRanges(totalLen, connections)

        if (!partFile.isFile || partFile.length() != totalLen) {
            RandomAccessFile(partFile, "rw").use { raf -> raf.setLength(totalLen) }
        }
        val progressPerRange = AtomicLongArray(baseRanges.size)
        var initialDownloaded = 0L
        for (i in baseRanges.indices) {
            val d = baseRanges[i].clampedDownloaded
            progressPerRange.set(i, d)
            initialDownloaded += d
        }
        val downloadedBytes = AtomicLong(initialDownloaded)
        val lastTickMs = AtomicLong(0L)
        val lastMetaFlushMs = AtomicLong(0L)
        val metaLock = Any()
        val activeUrlRef = java.util.concurrent.atomic.AtomicReference(initialResolvedUrl)
        val startedAtMs = SystemClock.elapsedRealtime()

        fun flushCheckpoint(force: Boolean) {
            val now = SystemClock.elapsedRealtime()
            val prev = lastMetaFlushMs.get()
            if (!force && now - prev < 600L) return
            if (!force && !lastMetaFlushMs.compareAndSet(prev, now)) return
            synchronized(metaLock) {
                lastMetaFlushMs.set(now)
                val snapshot = baseRanges.mapIndexed { idx, r ->
                    r.copy(downloaded = progressPerRange.get(idx).coerceIn(0L, r.length))
                }
                val cp = ResumableDownloadCheckpoint(
                    canonicalUrl = canonicalUrl,
                    totalBytes = totalLen,
                    etag = etag,
                    lastModified = lastModified,
                    mode = DownloadResumeMode.PARALLEL,
                    ranges = snapshot,
                    updatedAtMs = System.currentTimeMillis()
                )
                runCatching { ResumableDownloadCheckpoint.saveAtomic(metaFile, cp) }
            }
        }

        flushCheckpoint(force = true)
        if (initialDownloaded > 0L) {
            val frac = (initialDownloaded.toFloat() / totalLen).coerceIn(0f, 1f)
            onProgress(
                frac,
                String.format(
                    Locale.US,
                    "Retomando %.1f / %.1f MB",
                    initialDownloaded / (1024f * 1024f),
                    totalLen / (1024f * 1024f)
                )
            )
        }

        try {
            val jobs = baseRanges.mapIndexedNotNull { idx, range ->
                if (range.isComplete) null
                else async(Dispatchers.IO) {
                    val maxAttempts = 3
                    var attempt = 0
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val alreadyDone = progressPerRange.get(idx).coerceIn(0L, range.length)
                        if (alreadyDone >= range.length) return@async
                        val reqStart = range.start + alreadyDone
                        val reqEnd = range.end
                        val targetUrl = activeUrlRef.get()
                        val req = Request.Builder()
                            .url(targetUrl)
                            .apply { applyDownloadHeaders(targetUrl, headers) }
                            .header("Range", "bytes=$reqStart-$reqEnd")
                            .build()
                        try {
                            val ctx = currentCoroutineContext()
                            executeCancellable(req) { resp ->
                                if (resp.code == 403 || resp.code == 410) {
                                    // Signed CDN redirect URL may have expired across a pause; refresh once.
                                    val refreshed = probeDownloadRangeSupport(canonicalUrl, headers)
                                    if (refreshed.reachable && refreshed.resolvedUrl != targetUrl) {
                                        activeUrlRef.set(refreshed.resolvedUrl)
                                        throw IOException("Link temporário expirado, renovando...")
                                    }
                                    throw IOException("Download HTTP ${resp.code}")
                                }
                                if (resp.code == 200) {
                                    throw RangeUnsupportedException("Servidor ignorou cabeçalho Range (HTTP 200)")
                                }
                                if (resp.code != 206) {
                                    throw IOException("Download HTTP ${resp.code}")
                                }
                                val crStart = ResumableDownloadCheckpoint.parseContentRangeStart(resp.header("Content-Range"))
                                if (crStart != null && crStart != reqStart) {
                                    throw IOException("Content-Range inesperado ($crStart != $reqStart)")
                                }
                                val body = resp.body ?: throw IOException("Resposta vazia")
                                val expectedBytes = reqEnd - reqStart + 1L
                                RandomAccessFile(partFile, "rw").use { raf ->
                                    raf.seek(reqStart)
                                    val buf = ByteArray(131_072)
                                    var remaining = expectedBytes
                                    body.byteStream().use { input ->
                                        while (remaining > 0L) {
                                            ctx.ensureActive()
                                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                            val read = input.read(buf, 0, toRead)
                                            if (read <= 0) break
                                            raf.write(buf, 0, read)
                                            remaining -= read
                                            progressPerRange.addAndGet(idx, read.toLong())
                                            val cur = downloadedBytes.addAndGet(read.toLong())
                                            flushCheckpoint(force = false)
                                            val now = SystemClock.elapsedRealtime()
                                            val prev = lastTickMs.get()
                                            if (now - prev >= 300L && lastTickMs.compareAndSet(prev, now)) {
                                                val frac = (cur.toFloat() / totalLen).coerceIn(0f, 1f)
                                                val elapsedSec = ((now - startedAtMs) / 1000f).coerceAtLeast(0.25f)
                                                val sessionBytes = (cur - initialDownloaded).coerceAtLeast(0L)
                                                val mbps = (sessionBytes / (1024f * 1024f)) / elapsedSec
                                                val detail = String.format(
                                                    Locale.US,
                                                    "%.1f / %.1f MB • %.1f MB/s",
                                                    cur / (1024f * 1024f),
                                                    totalLen / (1024f * 1024f),
                                                    mbps
                                                )
                                                onProgress(frac, detail)
                                            }
                                        }
                                    }
                                    if (remaining > 0L) {
                                        throw IOException("Conexão interrompida no bloco $idx ($remaining bytes faltantes)")
                                    }
                                }
                            }
                            flushCheckpoint(force = true)
                            return@async
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (unsupported: RangeUnsupportedException) {
                            throw unsupported
                        } catch (io: IOException) {
                            flushCheckpoint(force = true)
                            attempt++
                            if (attempt >= maxAttempts) throw io
                            val backoffMs = if (attempt == 1) 1_000L else 2_500L
                            delay(backoffMs)
                        }
                    }
                }
            }
            jobs.awaitAll()
            if (downloadedBytes.get() < totalLen) {
                throw IOException("Download paralelo incompleto (${downloadedBytes.get()} / $totalLen)")
            }
        } finally {
            flushCheckpoint(force = true)
        }
    }

    private suspend fun downloadSingleStreamResumable(
        canonicalUrl: String,
        resolvedUrl: String,
        partFile: File,
        metaFile: File,
        acceptsRanges: Boolean,
        knownTotalLen: Long,
        etag: String?,
        lastModified: String?,
        headers: Map<String, String>,
        onProgress: (Float, String) -> Unit,
        allowRangeRetry: Boolean = true
    ) {
        val existingLen = if (acceptsRanges && partFile.isFile && partFile.length() > 0L) {
            if (knownTotalLen > 0L && partFile.length() >= knownTotalLen) {
                knownTotalLen
            } else {
                partFile.length()
            }
        } else {
            0L
        }
        if (knownTotalLen > 0L && existingLen == knownTotalLen) return

        val startedAtMs = SystemClock.elapsedRealtime()
        val req = Request.Builder().url(resolvedUrl).apply {
            applyDownloadHeaders(resolvedUrl, headers)
            if (existingLen > 0L) {
                header("Range", "bytes=$existingLen-")
            }
        }.build()

        var copied = existingLen
        var totalLen = knownTotalLen
        var lastMetaFlushMs = 0L

        fun saveSingleMeta(force: Boolean) {
            val now = SystemClock.elapsedRealtime()
            if (!force && now - lastMetaFlushMs < 600L) return
            lastMetaFlushMs = now
            val cp = ResumableDownloadCheckpoint(
                canonicalUrl = canonicalUrl,
                totalBytes = totalLen,
                etag = etag,
                lastModified = lastModified,
                mode = DownloadResumeMode.SINGLE,
                ranges = emptyList(),
                singleDownloaded = copied,
                updatedAtMs = System.currentTimeMillis()
            )
            runCatching { ResumableDownloadCheckpoint.saveAtomic(metaFile, cp) }
        }

        try {
            var restartFromZero = false
            val ctx = currentCoroutineContext()
            executeCancellable(req) { resp ->
                if (resp.code == 416 && existingLen > 0L && allowRangeRetry) {
                    runCatching { partFile.delete() }
                    runCatching { metaFile.delete() }
                    restartFromZero = true
                    return@executeCancellable
                }
                if (!resp.isSuccessful && resp.code != 206) {
                    error("Download HTTP ${resp.code} para ${partFile.name}")
                }
                val body = resp.body ?: throw IOException("Resposta vazia para ${partFile.name}")
                val isAppending = if (existingLen > 0L && resp.code == 206) {
                    val crStart = ResumableDownloadCheckpoint.parseContentRangeStart(resp.header("Content-Range"))
                    crStart == null || crStart == existingLen
                } else {
                    false
                }
                val resumeStart = if (isAppending) existingLen else 0L
                copied = resumeStart
                totalLen = when {
                    resp.code == 206 -> ResumableDownloadCheckpoint.parseContentRangeTotal(resp.header("Content-Range"))
                        ?: body.contentLength().takeIf { it > 0L }?.let { resumeStart + it }
                        ?: knownTotalLen
                    else -> body.contentLength().takeIf { it > 0L } ?: knownTotalLen
                }
                saveSingleMeta(force = true)
                body.byteStream().use { input ->
                    FileOutputStream(partFile, isAppending).use { output ->
                        val buf = ByteArray(131_072)
                        var lastTickMs = 0L
                        while (true) {
                            ctx.ensureActive()
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            copied += read
                            saveSingleMeta(force = false)
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastTickMs >= 300L) {
                                lastTickMs = now
                                val frac = if (totalLen > 0L) (copied.toFloat() / totalLen).coerceIn(0f, 1f) else 0.35f
                                val elapsedSec = ((now - startedAtMs) / 1000f).coerceAtLeast(0.25f)
                                val sessionBytes = (copied - resumeStart).coerceAtLeast(0L)
                                val mbps = (sessionBytes / (1024f * 1024f)) / elapsedSec
                                val detail = if (totalLen > 0L) {
                                    String.format(
                                        Locale.US,
                                        "%.1f / %.1f MB • %.1f MB/s",
                                        copied / (1024f * 1024f),
                                        totalLen / (1024f * 1024f),
                                        mbps
                                    )
                                } else {
                                    String.format(Locale.US, "%.1f MB • %.1f MB/s", copied / (1024f * 1024f), mbps)
                                }
                                onProgress(frac, detail)
                            }
                        }
                        output.flush()
                        if (totalLen > 0L && copied != totalLen) {
                            throw IOException("Stream interrompido ($copied de $totalLen bytes)")
                        }
                    }
                }
            }
            if (restartFromZero) {
                downloadSingleStreamResumable(
                    canonicalUrl = canonicalUrl,
                    resolvedUrl = resolvedUrl,
                    partFile = partFile,
                    metaFile = metaFile,
                    acceptsRanges = false,
                    knownTotalLen = knownTotalLen,
                    etag = etag,
                    lastModified = lastModified,
                    headers = headers,
                    onProgress = onProgress,
                    allowRangeRetry = false
                )
            }
        } finally {
            if (partFile.isFile && copied > 0L) {
                saveSingleMeta(force = true)
            }
        }
    }

    private fun trimPcmSilenceWithOffset(
        pcmBytes: ByteArray,
        sampleRate: Int,
        threshold: Int = 180,
        leadPadMs: Int = 25,
        tailPadMs: Int = 50
    ): Pair<ByteArray, Long> {
        if (pcmBytes.size < 128) return pcmBytes to 0L
        val totalSamples = pcmBytes.size / 2
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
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
        val leadPad = (sampleRate * leadPadMs.coerceAtLeast(0)) / 1000
        val tailPad = (sampleRate * tailPadMs.coerceAtLeast(0)) / 1000
        val startSample = (firstSpeech - leadPad).coerceAtLeast(0)
        val endSample = (lastSpeech + tailPad).coerceAtMost(totalSamples)
        val leadMs = (startSample.toLong() * 1000L) / sampleRate
        val trimmed = pcmBytes.copyOfRange(startSample * 2, endSample * 2)
        return trimmed to leadMs
    }

    companion object {
        private const val TAG = "OfflineNeuralTtsEngine"
        internal const val MIN_KOKORO_MODEL_BYTES = 50_000_000L
        internal const val MIN_KOKORO_FP32_MODEL_BYTES = 180_000_000L
        private const val MIN_KOKORO_VOICES_BYTES = 20_000_000L
        private const val KOKORO_SPEAKER_TABLE_STRIDE_BYTES = 510L * 256L * 4L

        internal fun hasCompleteEspeakData(espeakDir: File): Boolean {
            if (!espeakDir.isDirectory) return false
            val required = listOf("phontab", "phonindex", "phondata", "intonations")
            if (!required.all { name -> File(espeakDir, name).let { it.isFile && it.length() > 0L } }) {
                return false
            }
            return File(espeakDir, "lang").isDirectory
        }

        internal fun findCompleteEspeakDataDir(dir: File): File? {
            val local = File(dir, "espeak-ng-data")
            if (hasCompleteEspeakData(local)) return local
            return dir.walkTopDown().maxDepth(2)
                .firstOrNull { it.isDirectory && it.name == "espeak-ng-data" && hasCompleteEspeakData(it) }
        }

        /** Prefers the quantized INT8 checkpoint (`model.int8.onnx`), falling back to legacy `model.onnx` if already installed. */
        internal fun selectKokoroModelFile(dir: File): File? {
            if (!dir.isDirectory) return null
            val int8 = File(dir, "model.int8.onnx")
            if (int8.isFile && int8.length() >= MIN_KOKORO_MODEL_BYTES) return int8
            val fp32 = File(dir, "model.onnx")
            if (fp32.isFile && fp32.length() >= MIN_KOKORO_FP32_MODEL_BYTES) return fp32
            return null
        }

        internal fun hasKokoroInt8Model(dir: File): Boolean =
            dir.isDirectory && File(dir, "model.int8.onnx").let { it.isFile && it.length() >= MIN_KOKORO_MODEL_BYTES }

        internal fun isKokoroLegacyFp32Directory(dir: File): Boolean =
            isValidKokoroBaseDirectory(dir) && !hasKokoroInt8Model(dir)

        internal fun isValidKokoroBaseDirectory(dir: File): Boolean {
            if (!dir.isDirectory) return false
            selectKokoroModelFile(dir) ?: return false
            val voices = File(dir, "voices.bin")
            val tokens = File(dir, "tokens.txt")
            val espeak = findCompleteEspeakDataDir(dir)
            val voicesValid = voices.isFile &&
                voices.length() >= MIN_KOKORO_VOICES_BYTES &&
                voices.length() % KOKORO_SPEAKER_TABLE_STRIDE_BYTES == 0L
            return voicesValid &&
                tokens.isFile && tokens.length() >= 100L &&
                espeak != null
        }

        internal fun resolveSynthesisLockKey(voiceOrCloneId: String): String {
            val preset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(voiceOrCloneId)
            return when {
                preset == null -> "voice:$voiceOrCloneId"
                preset.isParadeeBacked -> "paradee:${preset.paradeePackKey.lowercase()}:${preset.paradeeModelFile}"
                preset.isKittenBacked -> "kitten:${preset.kittenModelLang.ifBlank { OfflineNeuralVoiceCatalog.KITTEN_DEFAULT_LANG }.lowercase()}"
                preset.isPhononBacked -> "phonon"
                preset.isKokoroBacked -> "kokoro:${preset.kokoroLang}"
                preset.isPiperBacked -> "piper:${preset.id}"
                else -> "voice:${preset.id}"
            }
        }

        internal fun unwrapNestedModelRootIfNeeded(destDir: File, markerFiles: List<String>) {
            if (!destDir.isDirectory) return
            val hasTopMarker = markerFiles.isNotEmpty() && markerFiles.any { File(destDir, it).let { f -> f.isFile && f.length() > 0L } }
            if (hasTopMarker) return

            val children = destDir.listFiles().orEmpty()
            val nonHidden = children.filter { !it.name.startsWith(".") }
            val protectedDirs = setOf("espeak-ng-data", "dict", "test_wavs", "lang")

            val wrapperDir = when {
                nonHidden.size == 1 && nonHidden.first().isDirectory && nonHidden.first().name !in protectedDirs ->
                    nonHidden.first()
                markerFiles.isNotEmpty() ->
                    nonHidden.firstOrNull { sub ->
                        sub.isDirectory &&
                            sub.name !in protectedDirs &&
                            markerFiles.any { m -> File(sub, m).let { f -> f.isFile && f.length() > 0L } }
                    }
                else -> null
            } ?: return

            val nestedItems = wrapperDir.listFiles().orEmpty()
            for (item in nestedItems) {
                val target = File(destDir, item.name)
                if (target.exists()) target.deleteRecursively()
                if (!item.renameTo(target)) {
                    item.copyRecursively(target, overwrite = true)
                    item.deleteRecursively()
                }
            }
            if (wrapperDir.listFiles().isNullOrEmpty()) {
                wrapperDir.delete()
            }
        }

        internal const val KOKORO_ORIGINAL_BASE_RATE = 1.0f

        internal fun buildKokoroCacheKey(kokoroLang: String): String =
            "kokoro:${kokoroLang.ifBlank { "pt-br" }.lowercase()}"

        internal fun computeKokoroOriginalRate(
            speechRate: Float,
            expressiveness: TtsExpressiveness
        ): Float {
            val exprFactor = when (expressiveness) {
                TtsExpressiveness.MODERATE -> 0.96f
                TtsExpressiveness.DEFAULT -> 1.0f
                TtsExpressiveness.EXPRESSIVE -> 1.02f
                TtsExpressiveness.MAXIMUM -> 1.04f
            }
            return (speechRate * KOKORO_ORIGINAL_BASE_RATE * exprFactor).coerceIn(0.60f, 2.25f)
        }

        internal fun resolveKokoroClauseMaxChars(
            voiceQuality: TtsVoiceQuality
        ): Int = when (voiceQuality) {
            TtsVoiceQuality.HIGH -> 220
            TtsVoiceQuality.BALANCED -> 260
            TtsVoiceQuality.FAST -> 300
        }

        internal fun locateClauseRanges(normalizedText: String, clauses: List<String>): List<IntRange?> {
            val out = ArrayList<IntRange?>(clauses.size)
            var cursor = 0
            for (clause in clauses) {
                val probeLen = minOf(clause.length, 24)
                var idx = if (probeLen > 0) normalizedText.indexOf(clause.substring(0, probeLen), cursor) else -1
                if (idx < 0 && probeLen > 0) idx = normalizedText.indexOf(clause.substring(0, probeLen))
                if (idx < 0) {
                    val firstWord = clause.takeWhile { !it.isWhitespace() }
                    if (firstWord.isNotEmpty()) idx = normalizedText.indexOf(firstWord, cursor)
                }
                if (idx < 0) {
                    out.add(null)
                    continue
                }
                val end = (idx + clause.length).coerceAtMost(normalizedText.length)
                out.add(idx until end)
                cursor = end
            }
            return out
        }

        internal fun sanitizeKokoroClauseText(rawClause: String): String {
            val cleaned = rawClause
                .replace('\u200B', ' ')
                .replace('\uFEFF', ' ')
                .replace('—', ',')
                .replace('–', ',')
                .replace(Regex("[\\p{Cntrl}]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.isEmpty() || !cleaned.any { it.isLetterOrDigit() }) return ""
            return cleaned
        }
    }
}
