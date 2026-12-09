package com.example

import android.app.Application
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class LuminaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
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
                File(filesDir, "last_crash.txt").writeText(report.take(16_000))
                Log.e("LuminaApplication", "Uncaught exception recorded: ${throwable.message}", throwable)
            }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }
}
