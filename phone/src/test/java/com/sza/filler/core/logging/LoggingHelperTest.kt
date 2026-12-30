package com.sza.filler.core.logging

import android.content.Context
import android.os.Build
import com.sza.core.diagnostics.DiagnosticArchive as CoreDiagnosticArchive
import com.sza.core.diagnostics.DiagnosticBounds
import com.sza.core.diagnostics.DiagnosticEntryState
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

// Tests for LoggingHelper and LogExportHelper backed by core-diagnostics (FILLER-0084, FILLER-0260).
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
    fun `LogExportHelper formats archive filename and environment summary keys`() {
        val name = LogExportHelper.archiveFileName(versionName = "2.61.1201/01", nowEpochMillis = 1_798_371_300_000L)
        assertEquals("Filler-logs-2.61.1201_01-20261227-113500.zip", name)
        assertTrue(LogExportHelper.isArchiveName(name))
        assertFalse(LogExportHelper.isArchiveName("OtherApp-logs-2.61.1201_01-20261227-113500.zip"))

        val summary = LogExportHelper.environmentSummary(context, nowEpochMillis = 1_798_371_300_000L)
        assertTrue(summary.contains("schema_version=1\n"))
        assertTrue(summary.contains("edition=phone\n"))
        assertTrue(summary.contains("app_id="))
        assertTrue(summary.contains("generated_utc=2026-12-27T11:35:00Z\n"))
    }

    @Test
    fun `LogExportHelper writeArchiveToStream covers phone-only and paired watch logs`() {
        val session = File(tempDir, "${LoggingHelper.LOG_FILE_PREFIX}20261227_010000${LoggingHelper.LOG_FILE_SUFFIX}").apply {
            writeText("phone ok line=1\n")
        }
        val crash = File(tempDir, "${LoggingHelper.CRASH_FILE_PREFIX}20261227_010500${LoggingHelper.LOG_FILE_SUFFIX}").apply {
            writeText("crash sample\n")
        }
        val watch = File(tempDir, "${LoggingHelper.WATCH_LOG_PREFIX}20261227_020000${LoggingHelper.WATCH_LOG_SUFFIX}").apply {
            writeText("watch ok\n")
        }
        val sysinfo = File(tempDir, "${LoggingHelper.WATCH_SYSTEM_INFO_PREFIX}20261227_020100${LoggingHelper.WATCH_SYSTEM_INFO_SUFFIX}").apply {
            writeText("watch sysinfo\n")
        }

        val phoneOnlyOut = ByteArrayOutputStream()
        LogExportHelper.writeArchiveToStream(context, phoneOnlyOut, listOf(session, crash))
        val phoneOnlyEntries = readZipEntries(phoneOnlyOut.toByteArray())
        assertEquals(listOf(CoreDiagnosticArchive.ENVIRONMENT_ENTRY, session.name, crash.name), phoneOnlyEntries.keys.toList())

        val pairedOut = ByteArrayOutputStream()
        LogExportHelper.writeArchiveToStream(context, pairedOut, listOf(session, crash, watch, sysinfo))
        val pairedEntries = readZipEntries(pairedOut.toByteArray())
        assertEquals(
            listOf(CoreDiagnosticArchive.ENVIRONMENT_ENTRY, session.name, crash.name, watch.name, sysinfo.name),
            pairedEntries.keys.toList(),
        )
    }

    @Test
    fun `LogExportHelper redacts before compacting oversized logs and enforces archive cap`() {
        val secret = "SuperSecretToken99"
        val user = "jdoe_personal"
        val large = File(tempDir, "large.log").apply {
            writeText(
                "HEAD_LINE token=$secret user=C:\\Users\\$user\\Documents\\a.txt\n" +
                    ("middle-entry-padding-0123456789\n".repeat(12)) +
                    "TAIL_LINE password=$secret\n",
            )
        }
        val bounds = DiagnosticBounds(
            maxEntryBytes = 140L,
            headBytes = 64L,
            tailBytes = 48L,
            maxArchiveContentBytes = 1024L * 1024L,
        )
        val out = ByteArrayOutputStream()
        val result = LogExportHelper.writeArchiveToStream(context, out, listOf(large), bounds = bounds, untrustedPredicate = { false })
        val entryRecord = result.entries.single { it.name == "large.log" }
        assertEquals(DiagnosticEntryState.COMPACTED, entryRecord.state)

        val entries = readZipEntries(out.toByteArray())
        val content = entries.getValue("large.log")
        assertTrue(content.startsWith("HEAD_LINE token=[REDACTED]"))
        assertTrue(content.contains("[Diag] LOG COMPACTED"))
        assertTrue(content.endsWith("TAIL_LINE password=[REDACTED]\n"))
        assertFalse(content.contains(secret))
        assertFalse(content.contains(user))

        val cappedOut = ByteArrayOutputStream()
        val cappedBounds = DiagnosticBounds(
            maxEntryBytes = 140L,
            headBytes = 64L,
            tailBytes = 48L,
            maxArchiveContentBytes = 320L,
        )
        val cappedResult = LogExportHelper.writeArchiveToStream(
            context,
            cappedOut,
            listOf(large),
            bounds = cappedBounds,
            untrustedPredicate = { false },
        )
        assertEquals(DiagnosticEntryState.OMITTED_ARCHIVE_CAP, cappedResult.entries.single { it.name == "large.log" }.state)
        val cappedContent = readZipEntries(cappedOut.toByteArray()).getValue("large.log")
        assertTrue(cappedContent.contains("[Diag] LOG OMITTED | reason=archive_cap | source_bytes="))
    }

    @Test
    fun `LogExportHelper names a missing extra file in the inventory without failing the export`() {
        val present = File(tempDir, "present.log").apply { writeText("here\n") }
        val missing = File(tempDir, "missing.log")

        val out = ByteArrayOutputStream()
        val result = LogExportHelper.writeArchiveToStream(context, out, listOf(present, missing))

        assertEquals(DiagnosticEntryState.UNREADABLE, result.entries.single { it.name == "missing.log" }.state)
        assertEquals("here\n", readZipEntries(out.toByteArray()).getValue("present.log"))
    }

    @Test
    fun `LogExportHelper treats only files inside the logs directory as app managed`() {
        val logsDir = LoggingHelper.getLogsDirectory(context).apply { mkdirs() }
        val managed = File(logsDir, "managed.log").apply { writeText("short managed line\n") }
        val external = File(tempDir, "external.log").apply { writeText("short external line\n") }

        val result = LogExportHelper.writeArchiveToStream(
            context,
            ByteArrayOutputStream(),
            listOf(managed, external),
            bounds = DiagnosticBounds(maxUntrustedSourceBytes = 8L),
        )

        assertEquals(DiagnosticEntryState.INCLUDED, result.entries.single { it.name == "managed.log" }.state)
        assertEquals(
            DiagnosticEntryState.OMITTED_OVERSIZED_UNTRUSTED,
            result.entries.single { it.name == "external.log" }.state,
        )
    }

    private fun readZipEntries(bytes: ByteArray): LinkedHashMap<String, String> {
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }
        return entries
    }
}
