package com.exemplo.edgetts.native

import android.content.Context
import android.os.Build
import android.os.Looper
import android.util.Log
import com.example.BuildConfig
import java.io.File

object EdgeTtsNative {
    private const val TAG = "EdgeTtsNative"
    private const val LOAD_LOCK_FILE = "glowtts_native_load.lock"
    private const val VOICE_LIST_LOCK_FILE = "glowtts_native_list.lock"
    private const val QUARANTINE_FILE = "glowtts_native_quarantined.txt"
    private const val SYNTH_STREAK_FILE = "glowtts_native_synth_streak.txt"
    private const val MAX_CONSECUTIVE_SYNTH_CRASHES = 3

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var configured = false

    @Volatile
    private var isLoaded = false

    @Volatile
    private var isQuarantined = false

    @Volatile
    private var loadError: Throwable? = null

    private val loadLock = Any()

    @Suppress("DEPRECATION")
    private fun buildStamp(): String {
        val updateTime = runCatching {
            val ctx = appContext ?: return@runCatching 0L
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        return "v2:${BuildConfig.VERSION_CODE}:$updateTime:$abi"
    }

    fun configure(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        if (configured) return
        synchronized(loadLock) {
            if (configured) return
            configured = true
            runCatching {
                val stamp = buildStamp()
                val quarantineFile = File(ctx.filesDir, QUARANTINE_FILE)
                if (quarantineFile.exists() && quarantineFile.readText().trim() == stamp) {
                    isQuarantined = true
                    loadError = IllegalStateException(
                        "Motor nativo Rust em quarentena automática após falha nativa anterior."
                    )
                    return@runCatching
                }

                val staleLoadLock = File(ctx.filesDir, LOAD_LOCK_FILE)
                val staleListLock = File(ctx.filesDir, VOICE_LIST_LOCK_FILE)
                val staleSynthFile = File(ctx.filesDir, SYNTH_STREAK_FILE)

                if (staleLoadLock.exists() || staleListLock.exists()) {
                    Log.w(TAG, "Detected uncleaned native lock from prior crash; quarantining glowtts_native for $stamp")
                    quarantineFile.writeText(stamp)
                    staleLoadLock.delete()
                    staleListLock.delete()
                    staleSynthFile.delete()
                    isQuarantined = true
                    loadError = IllegalStateException(
                        "Motor nativo Rust desativado após encerramento inesperado anterior."
                    )
                    return@runCatching
                }

                if (staleSynthFile.exists()) {
                    val streak = staleSynthFile.readText().trim().toIntOrNull() ?: 0
                    if (streak >= MAX_CONSECUTIVE_SYNTH_CRASHES) {
                        quarantineFile.writeText(stamp)
                        staleSynthFile.delete()
                        isQuarantined = true
                        loadError = IllegalStateException(
                            "Motor nativo Rust desativado após falhas repetidas na síntese."
                        )
                    }
                }
            }
        }
    }

    fun markQuarantinedForSession(reason: String) {
        isQuarantined = true
        loadError = IllegalStateException(reason)
    }

    fun clearQuarantine(context: Context? = appContext) {
        synchronized(loadLock) {
            isQuarantined = false
            loadError = null
            context?.applicationContext?.filesDir?.let { dir ->
                runCatching { File(dir, LOAD_LOCK_FILE).delete() }
                runCatching { File(dir, VOICE_LIST_LOCK_FILE).delete() }
                runCatching { File(dir, QUARANTINE_FILE).delete() }
                runCatching { File(dir, SYNTH_STREAK_FILE).delete() }
            }
        }
    }

    fun isLoaded(): Boolean = isLoaded && !isQuarantined

    fun isQuarantined(): Boolean = isQuarantined

    @Volatile
    private var cachedBinaryPresence: Boolean? = null

    fun hasNativeLibraryBinary(): Boolean {
        if (isLoaded) return true
        cachedBinaryPresence?.let { return it }
        val ctx = appContext ?: return false
        val found = runCatching {
            val nativeDir = ctx.applicationInfo?.nativeLibraryDir
            val directFileExists = !nativeDir.isNullOrBlank() &&
                File(nativeDir, "libglowtts_native.so").exists()
            if (directFileExists) {
                true
            } else {
                val baseDexCl = ctx.classLoader as? dalvik.system.BaseDexClassLoader
                val libPath = baseDexCl?.findLibrary("glowtts_native")
                !libPath.isNullOrBlank()
            }
        }.getOrDefault(false)
        cachedBinaryPresence = found
        return found
    }

    /**
     * Checks native readiness for UI indicators WITHOUT invoking System.loadLibrary().
     */
    fun canUseNativeNonBlocking(): Boolean {
        if (isQuarantined) return false
        return isLoaded || hasNativeLibraryBinary()
    }

    fun isAvailable(loadIfNeeded: Boolean = false): Boolean {
        if (isQuarantined) return false
        if (isLoaded) return true
        if (!loadIfNeeded) return false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            // Never trigger native .so initialization synchronously on the Main thread.
            return false
        }
        return tryLoadLibrary()
    }

    fun tryLoadLibrary(): Boolean {
        if (isQuarantined) return false
        if (isLoaded) return true
        synchronized(loadLock) {
            if (isQuarantined) return false
            if (isLoaded) return true
            val dir = appContext?.filesDir
            val lockFile = dir?.let { File(it, LOAD_LOCK_FILE) }
            try {
                lockFile?.writeText("${System.currentTimeMillis()}:${buildStamp()}")
                System.loadLibrary("glowtts_native")
                isLoaded = true
                cachedBinaryPresence = true
                loadError = null
                return true
            } catch (t: Throwable) {
                loadError = t
                isLoaded = false
                if (t is UnsatisfiedLinkError) {
                    cachedBinaryPresence = false
                }
                Log.w(TAG, "Failed to load glowtts_native: ${t.message}")
                return false
            } finally {
                runCatching { lockFile?.delete() }
            }
        }
    }

    fun ensureLoaded() {
        if (!tryLoadLibrary()) {
            throw IllegalStateException(
                "Falha ao carregar libglowtts_native.so: ${loadError?.message ?: "desconhecido"}",
                loadError
            )
        }
    }

    fun safeListVoices(): Result<String> {
        if (!tryLoadLibrary()) {
            return Result.failure(
                IllegalStateException(loadError?.message ?: "libglowtts_native.so indisponível")
            )
        }
        val dir = appContext?.filesDir
        val lockFile = dir?.let { File(it, VOICE_LIST_LOCK_FILE) }
        return try {
            lockFile?.writeText("${System.currentTimeMillis()}:${buildStamp()}")
            val raw = nativeListVoices()
            if (raw.isBlank() || raw.startsWith("ERROR:", ignoreCase = true)) {
                Result.failure(IllegalStateException(raw.ifBlank { "Resposta vazia de nativeListVoices()" }))
            } else {
                Result.success(raw)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { lockFile?.delete() }
        }
    }

    fun markSynthesisAttemptStarted() {
        val dir = appContext?.filesDir ?: return
        runCatching {
            val f = File(dir, SYNTH_STREAK_FILE)
            val current = f.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
            f.writeText((current + 1).toString())
        }
    }

    fun markSynthesisCompletedCleanly() {
        val dir = appContext?.filesDir ?: return
        runCatching {
            File(dir, SYNTH_STREAK_FILE).delete()
        }
    }

    fun loadErrorSummary(): String? = loadError?.message

    external fun nativeListVoices(): String

    external fun nativeBeginSynthesis(
        requestId: String,
        text: String,
        voice: String,
        rate: String,
        volume: String,
        pitch: String
    ): String?

    external fun nativeReadPcmChunk(
        requestId: String,
        maxBytes: Int
    ): ByteArray?

    external fun nativeGetLastError(
        requestId: String
    ): String?

    external fun nativeStop(
        requestId: String
    )
}
