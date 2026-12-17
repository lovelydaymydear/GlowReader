package com.example.engine.kitten

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import java.io.File
import java.io.FileOutputStream

/**
 * Real espeak-ng phonemizer through piper-phonemize.
 * Kitten TTS 2 was trained on espeak-ng IPA for non-English languages, so using the
 * same engine gives the model the phonemes it expects instead of approximating them.
 *
 * Extracts `espeak-ng-data` atomically with a completeness check before invoking the
 * native initializer, because `PiperPhonemizeInitialize` latches `std::call_once` for
 * the lifetime of the process.
 */
object EspeakPhonemizer {

    private const val TAG = "EspeakPhonemizer"
    private const val ASSET_ROOT = "espeak-ng-data"
    private const val DATA_PARENT_NAME = "kitten-espeak-v1"
    private const val READY_MARKER = ".ready"

    private val REQUIRED_FILES = listOf(
        "phontab",
        "phonindex",
        "phondata",
        "intonations",
        "pt_dict",
        "lang/roa/pt-BR"
    )

    @Volatile private var initialized = false
    @Volatile private var failed = false
    private val initLock = Any()

    fun ensureInitialized(context: Context): Boolean {
        if (initialized) return true
        if (failed) return false
        synchronized(initLock) {
            if (initialized) return true
            if (failed) return false
            val appCtx = context.applicationContext
            val dataParent = runCatching { prepareEspeakDataParent(appCtx) }
                .onFailure { Log.e(TAG, "Failed to extract espeak-ng-data from assets", it) }
                .getOrNull()
                ?: findExistingCompleteParent(appCtx)

            if (dataParent == null) {
                Log.e(TAG, "espeak-ng-data is unavailable or incomplete; skipping native init")
                return false
            }

            val ok = runCatching {
                val res = piperPhonemizeInitialize(dataParent.absolutePath)
                when {
                    res > 0 -> {
                        Log.i(TAG, "espeak-ng initialized (sr=$res, data=${dataParent.absolutePath})")
                        true
                    }
                    res == 0 -> {
                        // PiperPhonemizeInitialize uses std::call_once and returns 0 on subsequent calls.
                        val probe = piperPhonemizeText("a", "pt-br")
                        val usable = probe != null
                        probe?.close()
                        if (!usable) Log.e(TAG, "espeak-ng already latched in failed state (res=0)")
                        usable
                    }
                    else -> {
                        Log.e(TAG, "piperPhonemizeInitialize failed with code $res (data=${dataParent.absolutePath})")
                        false
                    }
                }
            }.onFailure {
                Log.e(TAG, "Native piper-phonemize initialization threw", it)
            }.getOrDefault(false)

            if (ok) initialized = true else failed = true
            return ok
        }
    }

    /** Returns IPA text phonemized by espeak-ng, or null if the native library failed. */
    fun phonemize(text: String, voice: String = "pt-br"): String? {
        if (text.isBlank()) return ""
        if (!initialized) return null
        return runCatching {
            val result = piperPhonemizeText(text, voice)
                ?: run {
                    Log.w(TAG, "piperPhonemizeText returned null for voice=$voice len=${text.length}")
                    return@runCatching null
                }
            try {
                val count = result.numSentences
                if (count <= 0) return@runCatching ""
                val parts = ArrayList<String>(count)
                for (i in 0 until count) {
                    val cps = result.getPhonemes(i)
                    if (cps.isEmpty()) continue
                    val decoded = String(cps, 0, cps.size).trim()
                    if (decoded.isNotEmpty()) parts.add(decoded)
                }
                parts.joinToString(" ")
            } finally {
                result.close()
            }
        }.onFailure {
            Log.w(TAG, "piperPhonemizeText failed for voice=$voice", it)
        }.getOrNull()
    }

    private fun prepareEspeakDataParent(context: Context): File? {
        val parentDir = File(context.filesDir, DATA_PARENT_NAME)
        val dataDir = File(parentDir, ASSET_ROOT)
        val marker = File(parentDir, READY_MARKER)
        if (marker.isFile && hasCompleteData(dataDir)) {
            return parentDir
        }

        val assetManager = context.assets
        val topEntries = assetManager.list(ASSET_ROOT)
        if (topEntries.isNullOrEmpty()) {
            Log.w(TAG, "Asset directory '$ASSET_ROOT' is missing or empty")
            return null
        }

        val stagingParent = File(context.filesDir, "$DATA_PARENT_NAME.staging")
        if (stagingParent.exists()) stagingParent.deleteRecursively()
        val stagingData = File(stagingParent, ASSET_ROOT)
        stagingData.mkdirs()

        try {
            extractAssetTree(assetManager, ASSET_ROOT, stagingData)
            if (!hasCompleteData(stagingData)) {
                Log.e(TAG, "Extracted espeak-ng-data is missing required files")
                stagingParent.deleteRecursively()
                return null
            }
            File(stagingParent, READY_MARKER).writeText("1")
            if (parentDir.exists()) parentDir.deleteRecursively()
            if (!stagingParent.renameTo(parentDir)) {
                stagingParent.copyRecursively(parentDir, overwrite = true)
                stagingParent.deleteRecursively()
            }
            return if (hasCompleteData(dataDir)) parentDir else null
        } catch (t: Throwable) {
            runCatching { stagingParent.deleteRecursively() }
            throw t
        }
    }

    private fun extractAssetTree(assets: AssetManager, assetPath: String, destDir: File) {
        val entries = assets.list(assetPath) ?: return
        for (entry in entries) {
            val childAsset = "$assetPath/$entry"
            val subEntries = assets.list(childAsset)
            val target = File(destDir, entry)
            if (!subEntries.isNullOrEmpty()) {
                target.mkdirs()
                extractAssetTree(assets, childAsset, target)
            } else {
                assets.open(childAsset).use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    private fun findExistingCompleteParent(context: Context): File? {
        val legacyNested = File(context.filesDir, ASSET_ROOT)
        if (hasCompleteData(File(legacyNested, ASSET_ROOT))) return legacyNested
        if (hasCompleteData(legacyNested)) return legacyNested
        return null
    }

    private fun hasCompleteData(espeakDir: File): Boolean {
        if (!espeakDir.isDirectory) return false
        return REQUIRED_FILES.all { rel ->
            val f = File(espeakDir, rel)
            f.isFile && f.length() > 0L
        }
    }
}
