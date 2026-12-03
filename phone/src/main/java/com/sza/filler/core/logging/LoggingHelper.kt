package com.sza.filler.core.logging

import android.content.Context
import android.os.Build
import android.util.Log
import com.sza.filler.BuildConfig
import com.sza.filler.core.debug.StrictModeHelper
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// Ported from FastMediaSorter (core/logging/LoggingHelper.kt, S1203, S1253, S1805, S1806, S2343, S4385; FILLER-0084).
// Deliberate differences:
// - uses lightweight internal AppLog facade instead of Timber;
// - omits FastMediaSorter's DebugLogMirrorPrefs folder mirror, SecretMasker (Filler holds no credentials/servers),
//   Glide error compaction, and ProcessExitDiagnosticsManager;
// - uses "filler_" / "filler_crash_" prefixes and the "filler-log-io" background executor thread name.

/**
 * Asynchronous ring-buffered session and uncaught-crash file logger.
 *
 * Keeps bounded pools under app-private `logs/`:
 * - 10 session logs (`filler_*.log`, 5 MB max per file)
 * - 10 crash reports (`filler_crash_*.log`)
 * - 10 watch log reports (`watch_log_*.txt`) and 10 watch system info reports (`watch_sysinfo_*.txt`)
 */
object LoggingHelper {

    @Volatile
    private var fileLogger: FileLogger? = null

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var crashHandlerInstalled = false

    internal const val LOG_DIR_NAME = "logs"

    /**
     * How many files of one kind the log directory keeps (DIAGNOSTIC-REPORT rule 4, S4385).
     */
    const val MAX_LOG_FILES = 10

    const val MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024L

    const val LOG_FILE_PREFIX = "filler_"
    const val LOG_FILE_SUFFIX = ".log"
    const val CRASH_FILE_PREFIX = "filler_crash_"

    const val WATCH_LOG_PREFIX = "watch_log_"
    const val WATCH_LOG_SUFFIX = ".txt"
    const val WATCH_SYSTEM_INFO_PREFIX = "watch_sysinfo_"
    const val WATCH_SYSTEM_INFO_SUFFIX = ".txt"

    /** Returns the directory the app writes its log files into. Does not create the directory. */
    fun getLogsDirectory(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, LOG_DIR_NAME)

    /** Returns all phone session and crash log files newest first. */
    fun getLogFiles(context: Context? = appContext): List<File> {
        val logger = fileLogger
        if (logger != null) return logger.getLogFiles()
        val ctx = context ?: return emptyList()
        return listLogFiles(getLogsDirectory(ctx), LOG_FILE_PREFIX, LOG_FILE_SUFFIX)
    }

    /**
     * Everything in the log directory worth handing to the user: phone session/crash logs plus
     * watch reports (`watch_log_*.txt`, `watch_sysinfo_*.txt`), newest first (S1806).
     */
    fun getExportableLogFiles(context: Context): List<File> {
        val dir = getLogsDirectory(context)
        val phoneLogs = getLogFiles(context)
        val watchLogs = listLogFiles(dir, WATCH_LOG_PREFIX, WATCH_LOG_SUFFIX)
        val watchSysInfo = listLogFiles(dir, WATCH_SYSTEM_INFO_PREFIX, WATCH_SYSTEM_INFO_SUFFIX)
        return (phoneLogs + watchLogs + watchSysInfo)
            .distinctBy { it.absolutePath }
            .sortedByDescending { it.lastModified() }
    }

    private fun listLogFiles(directory: File, namePrefix: String, nameSuffix: String): List<File> =
        try {
            directory.listFiles { file ->
                file.isFile && file.name.startsWith(namePrefix) && file.name.endsWith(nameSuffix)
            }?.sortedByDescending { it.lastModified() }.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }

    /**
     * Deletes the oldest files named [namePrefix]..[nameSuffix] in [directory], keeping [keep] newest (S1805).
     */
    fun pruneLogFiles(
        directory: File,
        namePrefix: String,
        nameSuffix: String,
        keep: Int = MAX_LOG_FILES,
    ) {
        listLogFiles(directory, namePrefix, nameSuffix).drop(keep).forEach { file -> file.delete() }
    }

    /**
     * Session rotation: runs before the next session file is opened, leaving one slot free so the
     * pool settles at [MAX_LOG_FILES]. Excludes [CRASH_FILE_PREFIX] so a crash loop cannot evict
     * session logs and session rotation cannot evict crash reports (S4385).
     */
    internal fun pruneSessionLogs(directory: File) {
        listLogFiles(directory, LOG_FILE_PREFIX, LOG_FILE_SUFFIX)
            .filterNot { it.name.startsWith(CRASH_FILE_PREFIX) }
            .drop(MAX_LOG_FILES - 1)
            .forEach { file -> file.delete() }
    }

    /**
     * Install a global uncaught exception handler that writes crash reports synchronously and flushes
     * the current session log before yielding to the previous handler. Safe to call repeatedly (S2343).
     */
    fun installCrashHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                fileLogger?.writeCrashSynchronously(thread, throwable)
            } finally {
                // A failure while writing the report must not cost the system handler.
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    /** Persist a fatal crash report directly without delegating to the uncaught-exception chain. */
    fun persistFatalCrash(thread: Thread, throwable: Throwable) {
        fileLogger?.writeCrashSynchronously(thread, throwable)
    }

    /** Returns true if crash report files from any previous session exist on disk. */
    fun hasPreviousCrash(context: Context? = appContext): Boolean {
        val logger = fileLogger
        if (logger != null) return logger.hasCrashFiles()
        val ctx = context ?: return false
        return listLogFiles(getLogsDirectory(ctx), CRASH_FILE_PREFIX, LOG_FILE_SUFFIX).isNotEmpty()
    }

    /** Newest uncaught-crash log file, or null if none. */
    fun getLatestCrashFile(context: Context? = appContext): File? =
        getLogFiles(context).firstOrNull {
            it.name.startsWith(CRASH_FILE_PREFIX) && it.name.endsWith(LOG_FILE_SUFFIX)
        }

    /**
     * Initialize logging for the process.
     *
     * Robolectric unit tests (`Build.FINGERPRINT == "robolectric"`, S1253) keep logcat-only mode
     * and skip creating the `filler-log-io` file writer thread.
     */
    fun initialize(context: Context) {
        val startupContext = context.applicationContext ?: context
        appContext = startupContext
        if (Build.FINGERPRINT == "robolectric") {
            fileLogger = null
            return
        }
        if (fileLogger != null) return
        val minPriority = if (BuildConfig.DEBUG) Log.VERBOSE else Log.WARN
        fileLogger = FileLogger(startupContext, minPriority = minPriority)
    }

    /** Emits a log entry to Logcat and, when active, queues it for the file logger. */
    fun log(priority: Int, tag: String?, message: String, throwable: Throwable? = null) {
        val safeTag = tag ?: DEFAULT_LOG_TAG
        if (BuildConfig.DEBUG || priority >= Log.WARN) {
            val formatted = if (throwable != null) {
                "$message\n${Log.getStackTraceString(throwable)}"
            } else {
                message
            }
            Log.println(priority, safeTag, formatted)
        }
        fileLogger?.log(priority, safeTag, message, throwable)
    }

    internal fun resetForTesting() {
        fileLogger?.shutdown()
        fileLogger = null
        appContext = null
        crashHandlerInstalled = false
    }

    private const val DEFAULT_LOG_TAG = "Filler"

    private class FileLogger(
        context: Context,
        private val minPriority: Int = Log.VERBOSE,
    ) {
        private val logDir: File = getLogsDirectory(context)
        private val dateFormat = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        }
        private val fileNameFormat = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        }

        private val logIoExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "filler-log-io").apply { isDaemon = true }
        }

        private val pendingWrites = AtomicInteger(0)
        private val droppedWrites = AtomicInteger(0)

        @Volatile
        private var currentLogFile: File? = null

        @Volatile
        private var printWriter: PrintWriter? = null

        init {
            StrictModeHelper.allowDiskIO {
                try {
                    if (!logDir.exists()) {
                        logDir.mkdirs()
                    }
                } catch (e: Exception) {
                    Log.e("FileLogger", "Failed to initialize log directory", e)
                }
            }
        }

        private fun formatTs(d: Date): String = dateFormat.get()!!.format(d)

        private fun formatFileName(d: Date): String = fileNameFormat.get()!!.format(d)

        fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (priority < minPriority) return
            val timestamp = formatTs(Date())
            if (pendingWrites.incrementAndGet() > MAX_PENDING_WRITES) {
                pendingWrites.decrementAndGet()
                droppedWrites.incrementAndGet()
                return
            }
            try {
                logIoExecutor.execute {
                    try {
                        writeEntry(timestamp, priority, tag, message, t)
                    } finally {
                        pendingWrites.decrementAndGet()
                    }
                }
            } catch (_: RejectedExecutionException) {
                pendingWrites.decrementAndGet()
                droppedWrites.incrementAndGet()
            }
        }

        private fun writeEntry(timestamp: String, priority: Int, tag: String?, message: String, t: Throwable?) {
            StrictModeHelper.allowDiskIO {
                try {
                    val priorityChar = when (priority) {
                        Log.VERBOSE -> 'V'
                        Log.DEBUG -> 'D'
                        Log.INFO -> 'I'
                        Log.WARN -> 'W'
                        Log.ERROR -> 'E'
                        Log.ASSERT -> 'A'
                        else -> '?'
                    }
                    synchronized(this) {
                        ensureOpenSessionFile()
                        reportDroppedWrites(timestamp)
                        if (priority == Log.WARN) {
                            var logLine = "$timestamp $priorityChar/${tag ?: DEFAULT_LOG_TAG}: $message"
                            if (t != null) {
                                logLine += " [${t.javaClass.simpleName}: ${t.message}]"
                            }
                            printWriter?.println(logLine)
                        } else {
                            printWriter?.println("$timestamp $priorityChar/${tag ?: DEFAULT_LOG_TAG}: $message")
                            t?.let { throwable ->
                                printWriter?.println(Log.getStackTraceString(throwable))
                            }
                        }
                        printWriter?.flush()
                    }
                } catch (_: Exception) {
                    // Never allow logging failure to crash the app.
                }
            }
        }

        private fun reportDroppedWrites(timestamp: String) {
            val dropped = droppedWrites.getAndSet(0)
            if (dropped > 0) {
                printWriter?.println("$timestamp W/FileLogger: dropped $dropped entries - log queue full")
            }
        }

        private fun ensureOpenSessionFile() {
            if (printWriter == null) {
                pruneSessionLogs(logDir)
                openNewLogFile()
                return
            }
            currentLogFile?.let { file ->
                if (file.exists() && file.length() > MAX_FILE_SIZE_BYTES) {
                    closeCurrentFile()
                    pruneSessionLogs(logDir)
                    openNewLogFile()
                }
            }
        }

        private fun flushPendingWrites() {
            val drained = try {
                logIoExecutor.submit { }
            } catch (_: RejectedExecutionException) {
                return
            }
            try {
                drained.get(FLUSH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            } catch (_: Exception) {
                drained.cancel(true)
            }
        }

        private fun openNewLogFile() {
            if (!logDir.exists()) logDir.mkdirs()
            val fileName = "$LOG_FILE_PREFIX${formatFileName(Date())}$LOG_FILE_SUFFIX"
            currentLogFile = File(logDir, fileName)
            printWriter = PrintWriter(OutputStreamWriter(FileOutputStream(currentLogFile, true), Charsets.UTF_8), true)
            printWriter?.println("=== Log started: ${formatTs(Date())} ===")
            printWriter?.println("=== App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ===")
            printWriter?.flush()
        }

        private fun closeCurrentFile() {
            try {
                printWriter?.println("=== Log closed: ${formatTs(Date())} ===")
                printWriter?.close()
            } catch (_: Exception) {
                // Ignore close failure
            }
            printWriter = null
        }

        fun writeCrashSynchronously(thread: Thread, throwable: Throwable) {
            try {
                flushPendingWrites()
                if (!logDir.exists()) logDir.mkdirs()
                val now = Date()
                val timestamp = formatTs(now)
                val crashFile = File(logDir, "$CRASH_FILE_PREFIX${formatFileName(now)}$LOG_FILE_SUFFIX")

                PrintWriter(OutputStreamWriter(FileOutputStream(crashFile, false), Charsets.UTF_8), true).use { pw ->
                    pw.println("=== CRASH REPORT: $timestamp ===")
                    pw.println("=== App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ===")
                    @Suppress("DEPRECATION")
                    val threadId = thread.id
                    pw.println("=== Thread: ${thread.name} [id=$threadId] ===")
                    pw.println("=== ${throwable.javaClass.name}: ${throwable.message} ===")
                    pw.println(Log.getStackTraceString(throwable))
                    pw.println("=== END CRASH REPORT ===")
                }

                pruneLogFiles(logDir, CRASH_FILE_PREFIX, LOG_FILE_SUFFIX, MAX_LOG_FILES)

                synchronized(this) {
                    printWriter?.apply {
                        println("$timestamp E/CrashHandler: *** FATAL CRASH *** ${throwable.javaClass.simpleName}: ${throwable.message}")
                        println(Log.getStackTraceString(throwable))
                        flush()
                    }
                }
            } catch (_: Exception) {
                // Never interfere with crash flow.
            }
        }

        fun hasCrashFiles(): Boolean =
            listLogFiles(logDir, CRASH_FILE_PREFIX, LOG_FILE_SUFFIX).isNotEmpty()

        fun getLogFiles(): List<File> = listLogFiles(logDir, LOG_FILE_PREFIX, LOG_FILE_SUFFIX)

        fun shutdown() {
            logIoExecutor.shutdownNow()
            synchronized(this) {
                closeCurrentFile()
            }
        }

        private companion object {
            const val MAX_PENDING_WRITES = 4096
            const val FLUSH_TIMEOUT_SECONDS = 2L
        }
    }
}
