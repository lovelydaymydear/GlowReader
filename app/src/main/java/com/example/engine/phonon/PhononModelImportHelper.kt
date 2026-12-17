package com.example.engine.phonon

import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale

enum class PhononPickedFileKind {
    CONFIG,
    TOKENIZER,
    WEIGHTS_Q8,
    WEIGHTS_Q4_UNSUPPORTED,
    WEIGHTS_SAFETENSORS,
    DEFAULT_VOICE,
    VOICE_FILE,
    IGNORED_METADATA,
    UNKNOWN
}

data class PhononImportPlan(
    val targetKey: String,
    val languages: Set<String>,
    val useBundledMultilingualMetadata: Boolean,
    val detectedRepoLabel: String
)

/**
 * Pure validation, classification and integrity helpers for Phonon checkpoint directories and
 * local browser-downloaded model imports (no Hugging Face token required).
 */
object PhononModelImportHelper {

    const val BUNDLED_MULTILINGUAL_ASSET_DIR = "phonon/multilingual"
    const val MULTILINGUAL_REPO = "gradium/phonon-40m-multilingual"
    val MULTILINGUAL_DEFAULT_LANGS: Set<String> = setOf("en", "fr", "de", "pt", "es")

    private const val MIN_CONFIG_BYTES = 100L
    private const val MIN_TOKENIZER_BYTES = 10_000L
    private const val MIN_GGUF_WEIGHTS_BYTES = 40_000_000L
    private const val MIN_SAFETENSORS_WEIGHTS_BYTES = 60_000_000L
    private const val MIN_VOICE_BYTES = 512L
    private const val MAX_VOICE_BYTES = 20_000_000L
    private const val MAX_SAFETENSORS_HEADER_BYTES = 16_000_000L

    /** Git-LFS pointer blob SHA-1s for the official gradium/phonon-40m-multilingual checkpoint. */
    private val MULTILINGUAL_WEIGHT_OIDS: Set<String> = setOf(
        "a1ba95bd7fac66d3b22b3320e9a618669ae35c3a", // model.q8.gguf (74,553,568 bytes)
        "fa40b36b8f9881486a8e716577b360786a36fa4b"  // model.safetensors (121,713,400 bytes)
    )

    /** Git-LFS pointer blob SHA-1s of other official Gradium checkpoints -> (repo, lang). */
    private val KNOWN_OTHER_WEIGHT_OIDS: Map<String, Pair<String, String>> = mapOf(
        "b0098ec184f0b79d4046ea894c581f029d79f892" to ("gradium/phonon-40m-pt" to "pt"),
        "ef3e8ebfe567579295d69cfaf9391366da97920b" to ("gradium/phonon-40m-pt" to "pt"),
        "51b338f2e40bfa4cc491daca6d26a47128fca919" to ("gradium/phonon-31m-en" to "en"),
        "e102fa26aabb63655db03cdc74e2dfbab8666757" to ("gradium/phonon-31m-en" to "en"),
        "bf7b2b17c7111bbd84f41f99e0d858f0c5092602" to ("gradium/phonon-40m-en" to "en"),
        "2d2ed27d614e1f6121bff5bc1e313afb2188048e" to ("gradium/phonon-40m-en" to "en"),
        "fd94c2a6200fd7143c1c2b73e64f71caba6e9de3" to ("gradium/phonon-40m-es" to "es"),
        "9a79689d6b2ab2d6c5338e166aa62c80f4a37742" to ("gradium/phonon-40m-es" to "es"),
        "3fffdf616f6482406ffc1692041634b1956aadc1" to ("gradium/phonon-40m-fr" to "fr"),
        "c5a2eff1f527283b2de3fc23f1dcc9547fe336af" to ("gradium/phonon-40m-fr" to "fr"),
        "b0af5fa44d43974eebfe59b30877f1eade57d722" to ("gradium/phonon-40m-de" to "de"),
        "78039779c0e0b05dce7c0e03a0304ae6cd2001d4" to ("gradium/phonon-40m-de" to "de")
    )

    private val DUPLICATE_SUFFIX_REGEX = Regex("""(\s*\(\d+\)|\s*-\d+)$""")

    private val IGNORED_BASENAMES = setOf(
        "generation_config.json",
        "processor_config.json",
        "tokenizer_config.json",
        "tokenizer.5.0.0.json",
        "tokenizer.model",
        "chat_template.jinja",
        "readme.md",
        "license",
        ".gitattributes"
    )

    /** Normalizes a picked filename by stripping duplicate browser suffixes like ` (1)`. */
    fun normalizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
        val lower = base.lowercase(Locale.US)
        val dotIdx = lower.lastIndexOf('.')
        if (dotIdx <= 0) return DUPLICATE_SUFFIX_REGEX.replace(lower, "").trim()
        val stem = lower.substring(0, dotIdx)
        val ext = lower.substring(dotIdx)
        val cleanStem = DUPLICATE_SUFFIX_REGEX.replace(stem, "").trim()
        return "$cleanStem$ext"
    }

    fun classifyPickedFile(rawName: String, sizeBytes: Long): PhononPickedFileKind {
        val normalized = normalizeFileName(rawName)
        if (normalized in IGNORED_BASENAMES) return PhononPickedFileKind.IGNORED_METADATA
        if (normalized.endsWith(".json")) {
            return when {
                normalized == "generation_config.json" ||
                    normalized.startsWith("generation_config_") ||
                    normalized == "processor_config.json" ||
                    normalized.startsWith("processor_config_") ||
                    normalized == "tokenizer_config.json" ||
                    normalized.startsWith("tokenizer_config_") ||
                    normalized.startsWith("tokenizer.5.0.0") -> PhononPickedFileKind.IGNORED_METADATA
                normalized == "config.json" || normalized.startsWith("config_") -> PhononPickedFileKind.CONFIG
                normalized == "tokenizer.json" || normalized.startsWith("tokenizer_") -> PhononPickedFileKind.TOKENIZER
                else -> PhononPickedFileKind.UNKNOWN
            }
        }
        if (normalized.endsWith(".gguf")) {
            return if ("q4" in normalized) {
                PhononPickedFileKind.WEIGHTS_Q4_UNSUPPORTED
            } else {
                PhononPickedFileKind.WEIGHTS_Q8
            }
        }
        if (normalized.endsWith(".safetensors")) {
            return when {
                normalized == "model.safetensors" || sizeBytes >= MIN_SAFETENSORS_WEIGHTS_BYTES ->
                    PhononPickedFileKind.WEIGHTS_SAFETENSORS
                normalized == "default-voice.safetensors" || normalized == "default_voice.safetensors" ->
                    PhononPickedFileKind.DEFAULT_VOICE
                sizeBytes <= 0L || sizeBytes in MIN_VOICE_BYTES..MAX_VOICE_BYTES ->
                    PhononPickedFileKind.VOICE_FILE
                else -> PhononPickedFileKind.UNKNOWN
            }
        }
        if (normalized.endsWith(".model") || normalized.endsWith(".jinja") || normalized.endsWith(".md")) {
            return PhononPickedFileKind.IGNORED_METADATA
        }
        return PhononPickedFileKind.UNKNOWN
    }

    /**
     * Checks whether [dir] contains a complete CPU checkpoint readable by `libptts_ffi.so`:
     * `config.json`, `tokenizer.json`, and either `model.q8.gguf` or `model.safetensors`.
     * `default-voice.safetensors` is optional because voices load from `voices/` or `addVoice`.
     */
    fun isValidCheckpointDir(dir: File): Boolean {
        if (!dir.isDirectory) return false
        val config = File(dir, "config.json")
        val tokenizer = File(dir, "tokenizer.json")
        if (!config.isFile || config.length() <= MIN_CONFIG_BYTES) return false
        if (!tokenizer.isFile || tokenizer.length() <= MIN_TOKENIZER_BYTES) return false
        val q8 = File(dir, "model.q8.gguf")
        val st = File(dir, "model.safetensors")
        val hasQ8 = q8.isFile && q8.length() >= MIN_GGUF_WEIGHTS_BYTES
        val hasSt = st.isFile && st.length() >= MIN_SAFETENSORS_WEIGHTS_BYTES
        return hasQ8 || hasSt
    }

    fun hasValidGgufHeader(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            val header = ByteArray(4)
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(header)
            }
            header[0] == 'G'.code.toByte() &&
                header[1] == 'G'.code.toByte() &&
                header[2] == 'U'.code.toByte() &&
                header[3] == 'F'.code.toByte()
        }.getOrDefault(false)
    }

    fun hasValidSafetensorsHeader(file: File): Boolean {
        val len = file.length()
        if (!file.isFile || len < 16L) return false
        return runCatching {
            val prefix = ByteArray(8)
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(prefix)
            }
            val headerLen = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN).long
            headerLen in 2L..MAX_SAFETENSORS_HEADER_BYTES && (8L + headerLen) <= len
        }.getOrDefault(false)
    }

    fun isValidConfigJson(file: File): Boolean {
        if (!file.isFile || file.length() !in MIN_CONFIG_BYTES..2_000_000L) return false
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            obj.has("flow_lm") && obj.has("mimi") && obj.has("languages")
        }.getOrDefault(false)
    }

    fun isValidTokenizerJson(file: File): Boolean {
        if (!file.isFile || file.length() <= MIN_TOKENIZER_BYTES) return false
        return runCatching {
            val head = ByteArray(2048)
            val n = file.inputStream().use { it.read(head) }
            if (n <= 0) return false
            val text = String(head, 0, n, Charsets.UTF_8).trimStart()
            text.startsWith("{") && ("\"version\"" in text || "\"model\"" in text || "\"normalizer\"" in text)
        }.getOrDefault(false)
    }

    fun readConfigLanguages(configFile: File): Set<String> {
        if (!configFile.isFile) return emptySet()
        return runCatching {
            val obj = JSONObject(configFile.readText(Charsets.UTF_8))
            val arr = obj.optJSONArray("languages") ?: return emptySet()
            buildSet {
                for (i in 0 until arr.length()) {
                    val code = arr.optString(i, "").trim().lowercase(Locale.US)
                    if (code.isNotEmpty()) add(code)
                }
            }
        }.getOrDefault(emptySet())
    }

    /** Computes the Git blob SHA-1 of a standard Git-LFS pointer file for `(sha256Hex, sizeBytes)`. */
    fun computeGitLfsPointerOid(sha256Hex: String, sizeBytes: Long): String {
        val cleanHex = sha256Hex.trim().lowercase(Locale.US)
        val pointer = "version https://git-lfs.github.com/spec/v1\noid sha256:$cleanHex\nsize $sizeBytes\n"
            .toByteArray(Charsets.US_ASCII)
        val header = "blob ${pointer.size}\u0000".toByteArray(Charsets.US_ASCII)
        val md = MessageDigest.getInstance("SHA-1")
        md.update(header)
        md.update(pointer)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun isKnownMultilingualWeightsOid(lfsPointerOid: String): Boolean =
        lfsPointerOid.lowercase(Locale.US) in MULTILINGUAL_WEIGHT_OIDS

    fun knownOtherRepoForWeightsOid(lfsPointerOid: String): Pair<String, String>? =
        KNOWN_OTHER_WEIGHT_OIDS[lfsPointerOid.lowercase(Locale.US)]

    /**
     * Resolves how an imported weight file should be paired with config/tokenizer and where it
     * should be installed (`multilingual` vs single language code like `pt`), rejecting mismatched
     * checkpoint pairs before installation.
     */
    fun resolveImportPlan(
        weightsLfsOid: String,
        suppliedConfigLanguages: Set<String>?,
        hasSuppliedTokenizer: Boolean,
        multilingualKey: String
    ): Result<PhononImportPlan> {
        val hasConfig = suppliedConfigLanguages != null
        val isMultiOid = isKnownMultilingualWeightsOid(weightsLfsOid)
        val otherRepo = knownOtherRepoForWeightsOid(weightsLfsOid)

        if (hasConfig xor hasSuppliedTokenizer) {
            return Result.failure(
                IllegalArgumentException(
                    "Selecione config.json e tokenizer.json juntos da mesma página, ou selecione apenas model.q8.gguf do $MULTILINGUAL_REPO (que já vem configurado no app)."
                )
            )
        }

        if (hasConfig && hasSuppliedTokenizer) {
            val langs = suppliedConfigLanguages.orEmpty()
            if (langs.isEmpty()) {
                return Result.failure(
                    IllegalArgumentException("O config.json selecionado não lista os idiomas do modelo.")
                )
            }
            if (isMultiOid && langs.size == 1) {
                return Result.failure(
                    IllegalArgumentException(
                        "Os pesos são do $MULTILINGUAL_REPO, mas o config.json é de apenas 1 idioma (${langs.first().uppercase(Locale.US)}). Selecione apenas o model.q8.gguf para usar a configuração multilíngue já integrada no app."
                    )
                )
            }
            if (otherRepo != null && (langs.size > 1 || otherRepo.second !in langs)) {
                return Result.failure(
                    IllegalArgumentException(
                        "Os pesos são de ${otherRepo.first}, mas o config.json/tokenizer.json selecionado é de outro modelo (${langs.sorted().joinToString("/") { it.uppercase(Locale.US) }}). Use os arquivos da mesma página no Hugging Face."
                    )
                )
            }
            val targetKey = if (langs.size > 1) multilingualKey else langs.first()
            val label = when {
                isMultiOid -> MULTILINGUAL_REPO
                otherRepo != null -> otherRepo.first
                langs.size > 1 -> "Phonon Multilíngue (${langs.sorted().joinToString("/") { it.uppercase(Locale.US) }})"
                else -> "Phonon ${langs.first().uppercase(Locale.US)}"
            }
            return Result.success(
                PhononImportPlan(
                    targetKey = targetKey,
                    languages = langs,
                    useBundledMultilingualMetadata = false,
                    detectedRepoLabel = label
                )
            )
        }

        // No config/tokenizer selected by the user: only pair with bundled multilingual metadata
        // when the weights strictly match the bundled gradium/phonon-40m-multilingual checkpoint.
        if (isMultiOid) {
            return Result.success(
                PhononImportPlan(
                    targetKey = multilingualKey,
                    languages = MULTILINGUAL_DEFAULT_LANGS,
                    useBundledMultilingualMetadata = true,
                    detectedRepoLabel = MULTILINGUAL_REPO
                )
            )
        }
        if (otherRepo != null) {
            return Result.failure(
                IllegalArgumentException(
                    "Esses pesos são de ${otherRepo.first}, e não do Phonon Multilíngue integrado. Selecione também o config.json e o tokenizer.json da mesma página, ou baixe model.q8.gguf de $MULTILINGUAL_REPO."
                )
            )
        }
        return Result.failure(
            IllegalArgumentException(
                "Não foi possível confirmar se este arquivo de pesos corresponde à configuração multilíngue integrada. Selecione também o config.json e o tokenizer.json da mesma página no Hugging Face, ou baixe model.q8.gguf de $MULTILINGUAL_REPO."
            )
        )
    }

    /** Formats a short user-facing MB string without locale surprises. */
    fun formatMb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
