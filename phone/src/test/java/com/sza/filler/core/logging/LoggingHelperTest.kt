package com.sza.filler.core.logging

import android.content.Context
import android.os.Build
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

// Tests for LoggingHelper, DiagnosticArchive, and LogExportHelper (FILLER-0084).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoggingHelperTest {

    private lateinit var context: Context
    private lateinit var tempDir: File
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Before
    fun setUp() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        context = RuntimeEnvironment.getApplication()
        LoggingHelper.resetForTesting()
        tempDir = File(context.cacheDir, "logging-helper-test-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        LoggingHelper.resetForTesting()
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        tempDir.deleteRecursively()
        LoggingHelper.getLogsDirectory(context).deleteRecursively()
    }

    @Test
    fun `pruneSessionLogs keeps 9 newest sessions and preserves crash and watch files`() {
        repeat(12) { idx ->
            File(tempDir, "${LoggingHelper.LOG_FILE_PREFIX}20261201_00000$idx${LoggingHelper.LOG_FILE_SUFFIX}").apply {
                writeText("session-$idx")
                setLastModified(1_000L + idx)
            }
        }
        val crash = File(tempDir, "${LoggingHelper.CRASH_FILE_PREFIX}20261201_000000${LoggingHelper.LOG_FILE_SUFFIX}").apply {
            writeText("crash")
            setLastModified(100L)
        }
        val watch = File(tempDir, "${LoggingHelper.WATCH_LOG_PREFIX}20261201_000000${LoggingHelper.WATCH_LOG_SUFFIX}").apply {
            writeText("watch")
            setLastModified(100L)
        }

        LoggingHelper.pruneSessionLogs(tempDir)

        val remainingSessions = tempDir.listFiles { f ->
            f.name.startsWith(LoggingHelper.LOG_FILE_PREFIX) && !f.name.startsWith(LoggingHelper.CRASH_FILE_PREFIX)
        }.orEmpty()
        assertEquals(LoggingHelper.MAX_LOG_FILES - 1, remainingSessions.size)
        assertTrue(crash.exists())
        assertTrue(watch.exists())
    }

    @Test
    fun `pruneLogFiles bounds crash and watch pools independently`() {
        repeat(13) { idx ->
            File(tempDir, "${LoggingHelper.CRASH_FILE_PREFIX}$idx${LoggingHelper.LOG_FILE_SUFFIX}").apply {
                writeText("crash-$idx")
                setLastModified(2_000L + idx)
            }
        }
        LoggingHelper.pruneLogFiles(tempDir, LoggingHelper.CRASH_FILE_PREFIX, LoggingHelper.LOG_FILE_SUFFIX)
        val remaining = tempDir.listFiles { f -> f.name.startsWith(LoggingHelper.CRASH_FILE_PREFIX) }.orEmpty()
        assertEquals(LoggingHelper.MAX_LOG_FILES, remaining.size)
    }

    @Test
    fun `getExportableLogFiles merges phone logs and watch reports newest first`() {
        val logDir = LoggingHelper.getLogsDirectory(context).apply { mkdirs() }
        val session = File(logDir, "${LoggingHelper.LOG_FILE_PREFIX}20261201_010000${LoggingHelper.LOG_FILE_SUFFIX}").apply {
            writeText("s")
            setLastModified(1_000L)
        }
        val watch = File(logDir, "${LoggingHelper.WATCH_LOG_PREFIX}20261201_020000${LoggingHelper.WATCH_LOG_SUFFIX}").apply {
            writeText("w")
            setLastModified(3_000L)
        }
        val sysinfo = File(logDir, "${LoggingHelper.WATCH_SYSTEM_INFO_PREFIX}20261201_015000${LoggingHelper.WATCH_SYSTEM_INFO_SUFFIX}").apply {
            writeText("i")
            setLastModified(2_000L)
        }

        val exported = LoggingHelper.getExportableLogFiles(context)
        assertEquals(listOf(watch, sysinfo, session).map { it.name }, exported.map { it.name })
        assertFalse(LoggingHelper.hasPreviousCrash(context))
    }

    @Test
    fun `installCrashHandler is idempotent even when called repeatedly`() {
        LoggingHelper.installCrashHandler()
        val first = Thread.getDefaultUncaughtExceptionHandler()
        assertNotNull(first)
        LoggingHelper.installCrashHandler()
        val second = Thread.getDefaultUncaughtExceptionHandler()
        assertSame(first, second)
    }

    @Test
    fun `initialize skips file logger under Robolectric fingerprint guard`() {
        assertEquals("robolectric", Build.FINGERPRINT)
        LoggingHelper.initialize(context)
        LoggingHelper.log(android.util.Log.INFO, "Test", "hello")
        val logDir = LoggingHelper.getLogsDirectory(context)
        assertFalse(logDir.exists())
    }

    @Test
    fun `DiagnosticArchive formats filename and environment summary keys`() {
        val name = DiagnosticArchive.fileName(versionName = "2.61.1201/01")
        assertTrue(name.startsWith("Filler-logs-2.61.1201_01-"))
        assertTrue(name.endsWith(".zip"))
        assertTrue(DiagnosticArchive.isArchiveName(name))

        val summary = DiagnosticArchive.environmentSummary(context)
        assertTrue(summary.contains("schema_version=1\n"))
        assertTrue(summary.contains("edition=phone\n"))
        assertTrue(summary.contains("app_id="))
    }

    @Test
    fun `LogExportHelper writeBounded preserves small files and truncates oversized files with marker`() {
        val small = File(tempDir, "small.log").apply { writeText("abc123") }
        val smallOut = ByteArrayOutputStream()
        LogExportHelper.writeBounded(small, smallOut, ceilingBytes = 100L, headBytes = 10L, tailBytes = 20L)
        assertEquals("abc123", smallOut.toString(Charsets.UTF_8.name()))

        val large = File(tempDir, "large.log").apply { writeText("HEAD_CONTENT_" + "x".repeat(200) + "_TAIL_CONTENT") }
        val largeOut = ByteArrayOutputStream()
        LogExportHelper.writeBounded(large, largeOut, ceilingBytes = 50L, headBytes = 12L, tailBytes = 12L)
        val result = largeOut.toString(Charsets.UTF_8.name())
        assertTrue(result.startsWith("HEAD_CONTENT"))
        assertTrue(result.contains("[Diag] LOG TRUNCATED"))
        // The 12 kept tail bytes are the last 12 characters of the file.
        assertTrue(result.endsWith("TAIL_CONTENT"))
    }
}
