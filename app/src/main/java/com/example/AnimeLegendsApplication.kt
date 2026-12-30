package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AnimeLegendsApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        installCrashLogger(applicationContext)
    }

    private fun installCrashLogger(appContext: Context) {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashReport(appContext, thread, throwable)
            } catch (writeErr: Throwable) {
                Log.e(TAG, "Failed to persist crash report", writeErr)
            } finally {
                // Always delegate so we never swallow a fatal exception.
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    companion object {
        private const val TAG = "AnimeLegendsCrash"
        private const val CRASH_FILE_NAME = "last_crash.txt"
        private const val TEMP_CRASH_FILE_NAME = "last_crash.tmp"
        private const val MAX_REPORT_CHARS = 16_000

        fun readLastCrash(context: Context): String? {
            return runCatching {
                val file = File(context.filesDir, CRASH_FILE_NAME)
                if (file.exists() && file.length() > 0L) {
                    file.readText(Charsets.UTF_8).take(MAX_REPORT_CHARS)
                } else {
                    null
                }
            }.getOrNull()
        }

        fun clearLastCrash(context: Context) {
            runCatching {
                val file = File(context.filesDir, CRASH_FILE_NAME)
                if (file.exists()) {
                    file.delete()
                }
            }
        }

        internal fun writeCrashReport(context: Context, thread: Thread, throwable: Throwable) {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
            val sw = StringWriter()
            PrintWriter(sw).use { pw ->
                throwable.printStackTrace(pw)
            }
            val stackTrace = sw.toString()

            val memLine = runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    val info = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    val availMb = info.availMem / (1024L * 1024L)
                    val totalMb = info.totalMem / (1024L * 1024L)
                    "RAM: ${availMb}MB avail / ${totalMb}MB total (lowMemory=${info.lowMemory})"
                } else {
                    "RAM: unavailable"
                }
            }.getOrDefault("RAM: unavailable")

            val report = buildString {
                appendLine("=== ANIME LEGENDS CRASH REPORT ===")
                appendLine("Time: $timestamp")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                appendLine(memLine)
                appendLine("Thread: ${thread.name} (id=${thread.id})")
                appendLine("Exception: ${throwable::class.java.name}: ${throwable.message}")
                appendLine("--- Stack Trace ---")
                append(stackTrace)
            }.take(MAX_REPORT_CHARS)

            val tempFile = File(context.filesDir, TEMP_CRASH_FILE_NAME)
            val targetFile = File(context.filesDir, CRASH_FILE_NAME)
            tempFile.writeText(report, Charsets.UTF_8)
            if (!tempFile.renameTo(targetFile)) {
                targetFile.writeText(report, Charsets.UTF_8)
                tempFile.delete()
            }
        }
    }
}
