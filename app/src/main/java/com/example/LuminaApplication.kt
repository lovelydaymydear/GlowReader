package com.example

import android.app.Application
import android.content.Context
import android.util.Log
import com.exemplo.edgetts.native.EdgeTtsNative
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class LuminaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { evaluateStartupHealth(this) }
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val report = buildString {
                    appendLine("Thread: ${thread.name} (id=${thread.id})")
                    appendLine("Timestamp: ${System.currentTimeMillis()}")
                    appendLine(sw.toString())
                }
                File(filesDir, LAST_CRASH_FILE).writeText(report.take(16_000))
                Log.e("LuminaApplication", "Uncaught exception recorded: ${throwable.message}", throwable)
            }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    companion object {
        private const val STARTUP_PENDING_FILE = "startup_in_progress.flag"
        private const val STARTUP_STREAK_FILE = "startup_crash_streak.txt"
        private const val LAST_CRASH_FILE = "last_crash.txt"

        @Volatile
        var isSafeStartupMode: Boolean = false
            private set

        @Volatile
        var recentCrashSummary: String? = null
            private set

        private fun evaluateStartupHealth(context: Context) {
            val dir = context.filesDir ?: return
            val pendingFile = File(dir, STARTUP_PENDING_FILE)
            val streakFile = File(dir, STARTUP_STREAK_FILE)
            val crashFile = File(dir, LAST_CRASH_FILE)

            if (pendingFile.exists()) {
                val nextStreak = (streakFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0) + 1
                streakFile.writeText(nextStreak.toString())
                if (nextStreak >= 2) {
                    isSafeStartupMode = true
                    EdgeTtsNative.markQuarantinedForSession(
                        "Motor nativo em quarentena no modo de recuperação de inicialização."
                    )
                    Log.w("LuminaApplication", "Safe startup mode activated (streak=$nextStreak)")
                }
            }
            pendingFile.writeText(System.currentTimeMillis().toString())

            if (crashFile.exists() && System.currentTimeMillis() - crashFile.lastModified() < 15 * 60 * 1000L) {
                recentCrashSummary = crashFile.readText().lineSequence().take(6).joinToString("\n").take(450)
            }
        }

        fun markStartupHealthy(context: Context) {
            runCatching {
                val dir = context.applicationContext.filesDir ?: return
                File(dir, STARTUP_PENDING_FILE).delete()
                File(dir, STARTUP_STREAK_FILE).delete()
            }
        }

        fun clearRecentCrashSummary(context: Context) {
            recentCrashSummary = null
            runCatching {
                File(context.applicationContext.filesDir, LAST_CRASH_FILE).delete()
            }
        }
    }
}
