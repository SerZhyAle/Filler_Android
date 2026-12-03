package com.sza.filler.wear.core.logging

import android.content.Context
import android.os.Build
import android.util.Log
import com.sza.filler.wear.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight watch logger writing to Logcat and [WearLogBuffer], plus synchronous last-crash
 * persistence into app-private `logs/watch_crash.log` so crash traces survive restart until sent to phone
 * (`FILLER-0089`).
 */
object WearLog {

    private const val DEFAULT_TAG = "FillerWear"
    private const val LOG_DIR_NAME = "logs"
    private const val CRASH_FILE_NAME = "watch_crash.log"
    private const val MAX_CRASH_BYTES = 16 * 1024

    @Volatile
    private var crashHandlerInstalled = false

    private val tsFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    fun initialize(context: Context) {
        if (Build.FINGERPRINT == "robolectric") return
        val crashFile = crashFile(context.applicationContext ?: context)
        runCatching {
            if (crashFile.isFile) {
                val text = crashFile.readText(Charsets.UTF_8)
                text.lineSequence()
                    .filter { it.isNotBlank() }
                    .forEach { WearLogBuffer.append(it) }
                crashFile.delete()
            }
        }
        i(DEFAULT_TAG, "Watch session started (${BuildConfig.VERSION_NAME}, build ${BuildConfig.VERSION_CODE})")
    }

    fun installCrashHandler(context: Context) {
        if (Build.FINGERPRINT == "robolectric" || crashHandlerInstalled) return
        crashHandlerInstalled = true
        val appContext = context.applicationContext ?: context
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            persistCrashSynchronously(appContext, thread, throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun d(tag: String, message: String) = record(Log.DEBUG, 'D', tag, message, null)

    fun i(tag: String, message: String) = record(Log.INFO, 'I', tag, message, null)

    fun w(tag: String, message: String, throwable: Throwable? = null) = record(Log.WARN, 'W', tag, message, throwable)

    fun e(tag: String, message: String, throwable: Throwable? = null) = record(Log.ERROR, 'E', tag, message, throwable)

    private fun record(priority: Int, letter: Char, tag: String, message: String, throwable: Throwable?) {
        val safeTag = tag.ifBlank { DEFAULT_TAG }
        val formatted = if (throwable != null) {
            "$message\n${Log.getStackTraceString(throwable)}"
        } else {
            message
        }
        if (BuildConfig.DEBUG || priority >= Log.WARN) {
            runCatching { Log.println(priority, safeTag, formatted) }
        }
        val ts = tsFormat.get()!!.format(Date())
        formatted.lineSequence().forEach { line ->
            WearLogBuffer.append("$ts $letter/$safeTag: $line")
        }
    }

    private fun persistCrashSynchronously(context: Context, thread: Thread, throwable: Throwable) {
        runCatching {
            val file = crashFile(context)
            file.parentFile?.mkdirs()
            val ts = tsFormat.get()!!.format(Date())
            val summary = buildString {
                appendLine("=== WATCH CRASH: $ts ===")
                appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Thread: ${thread.name}")
                appendLine("${throwable.javaClass.name}: ${throwable.message}")
                appendLine(Log.getStackTraceString(throwable))
            }
            val bounded = if (summary.toByteArray(Charsets.UTF_8).size > MAX_CRASH_BYTES) {
                summary.take(MAX_CRASH_BYTES / 2)
            } else {
                summary
            }
            file.writeText(bounded, Charsets.UTF_8)
            bounded.lineSequence().filter { it.isNotBlank() }.forEach { WearLogBuffer.append(it) }
        }
    }

    private fun crashFile(context: Context): File =
        File(File(context.filesDir, LOG_DIR_NAME), CRASH_FILE_NAME)
}
