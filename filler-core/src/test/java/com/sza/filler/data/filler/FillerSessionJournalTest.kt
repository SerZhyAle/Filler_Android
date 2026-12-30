package com.sza.filler.data.filler

import com.sza.filler.domain.filler.FILLER_MIN_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerEngine
import com.sza.filler.domain.filler.FillerFile
import com.sza.filler.domain.filler.FillerResult
import com.sza.filler.domain.filler.FillerSession
import com.sza.filler.domain.filler.FillerStorage
import com.sza.filler.domain.filler.FillerTarget
import com.sza.filler.domain.filler.UnreadableJournalException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FillerSessionJournalTest {
    private val context = RuntimeEnvironment.getApplication()
    private val target = FillerTarget("content://local/tree", "primary")
    private val journalScope = CoroutineScope(Dispatchers.Unconfined)
    private lateinit var journal: FillerSessionJournal

    @Before
    fun setUp() {
        File(context.noBackupFilesDir, JOURNAL_FILE).delete()
        File(context.noBackupFilesDir, "$JOURNAL_FILE.bak").delete()
        File(context.noBackupFilesDir, "$JOURNAL_FILE.new").delete()
        journal = journalOf()
    }

    @Test
    fun `pending create survives a new journal instance`() = runTest {
        val session = journal.begin(target)
        journal.setDirectory(session, "content://local/session")
        journal.prepareCreate(session, INDEX)

        val reopened = journalOf()
        val entry = reopened.entry(session)
        assertEquals(listOf(session), reopened.pendingSessions())
        assertEquals(INDEX, entry.pendingIndex)
        assertEquals("content://local/session", entry.directory)
        assertTrue(entry.files.isEmpty())
    }

    @Test
    fun `record and cleanup survive reopen and finish only when empty`() = runTest {
        val session = journal.begin(target)
        journal.setDirectory(session, "content://local/session")
        journal.prepareCreate(session, INDEX)
        journal.recordCreated(session, INDEX, FillerFile("content://local/file"))
        val reopened = journalOf()

        assertEquals(listOf("content://local/file"), reopened.entry(session).files)
        assertNull(reopened.entry(session).pendingIndex)
        assertTrue(runCatching { reopened.finish(session) }.isFailure)
        reopened.forgetFile(session, "content://local/file")
        reopened.setDirectory(session, null)
        reopened.finish(session)
        assertTrue(journalOf().pendingSessions().isEmpty())
    }

    @Test
    fun `interrupted atomic update restores the previous record`() = runTest {
        val session = journal.begin(target)
        val path = File(context.noBackupFilesDir, JOURNAL_FILE)
        val backup = File(context.noBackupFilesDir, "$JOURNAL_FILE.bak")
        backup.writeBytes(path.readBytes())
        path.writeText("interrupted")

        val reopened = journalOf()
        assertEquals(listOf(session), reopened.pendingSessions())
        assertNull(reopened.entry(session).pendingIndex)
    }

    @Test
    fun `corrupt journal keeps cleanup pending and blocks storage until restored`() = runBlocking {
        val session = journal.begin(target)
        val path = File(context.noBackupFilesDir, JOURNAL_FILE)
        val original = path.readBytes()
        journal.finish(session)
        assertFalse(journal.hasPending.value)
        val engine = FillerEngine(UnexpectedStorage, journal)
        val inputs = listOf(
            """{"broken":""".toByteArray(),
            byteArrayOf(0, -1, -2, -119, 80, 78, 71, 1, 2),
            "[{}]".toByteArray(),
        )

        for (bytes in inputs) {
            path.writeBytes(bytes)
            assertTrue(engine.pendingSessions().isEmpty())
            assertTrue(engine.pendingSessions().isEmpty())
            assertEquals(FillerResult.PendingCleanup, engine.run(target, FILLER_MIN_RESERVE_BYTES))
            assertEquals(FillerResult.PendingCleanup, engine.resume(session, FILLER_MIN_RESERVE_BYTES))
            assertFalse(engine.retryCleanup(session))
            assertTrue(runCatching { journal.begin(target) }.exceptionOrNull() is UnreadableJournalException)
            assertTrue(journal.hasPending.value)
            assertArrayEquals(bytes, path.readBytes())
        }

        path.writeBytes(original)
        assertEquals(listOf(session), engine.pendingSessions())
    }

    @Test
    fun `invalid journal is not replaced by an empty one`() = runTest {
        val path = File(context.noBackupFilesDir, JOURNAL_FILE)
        path.writeText("not a journal")

        assertTrue(runCatching { journal.pendingSessions() }.isFailure)
        assertTrue(runCatching { journal.begin(target) }.isFailure)
        assertEquals("not a journal", path.readText())
    }

    @Test
    fun `mismatched creation cannot be recorded`() = runTest {
        val session = journal.begin(target)
        journal.prepareCreate(session, INDEX)

        assertTrue(runCatching { journal.recordCreated(session, OTHER_INDEX, FillerFile("untrusted")) }.isFailure)
        assertEquals(INDEX, journal.entry(session).pendingIndex)
        assertFalse(journal.entry(session).files.contains("untrusted"))
    }

    @Test
    fun `hasPending turns true when a session begins`() = runTest {
        journal.begin(target)

        assertTrue(journal.hasPending.value)
    }

    @Test
    fun `hasPending turns false after a clean finish`() = runTest {
        val session = journal.begin(target)
        journal.finish(session)

        assertFalse(journal.hasPending.value)
    }

    // Real time on purpose: the first read runs on the IO dispatcher, which virtual test time cannot wait for.
    @Test
    fun `a reopened journal reports the pending session it finds on disk`() = runBlocking {
        journal.begin(target)

        val reopened = journalOf()
        assertTrue(withTimeout(TIMEOUT_MS) { reopened.hasPending.first { it } })
    }

    @Test
    fun `an unreadable journal reports pending cleanup`() = runBlocking {
        File(context.noBackupFilesDir, JOURNAL_FILE).writeText("not a journal")

        val reopened = journalOf()
        assertTrue(withTimeout(TIMEOUT_MS) { reopened.hasPending.first { it } })
    }

    @Test
    fun `reserve and fill limit survive journal reopen and legacy entries decode with nulls`() = runTest {
        val reserve = 250L shl 20
        val limit = 150_000_000L
        val session = journal.begin(target, reserve, limit)

        val reopened = journalOf()
        val restored = reopened.pendingSessions().single()
        assertEquals(session, restored)
        assertEquals(reserve, restored.reserveBytes)
        assertEquals(limit, restored.limitBytes)
        assertEquals(restored, reopened.entryOrNull(restored)?.session)
        assertNull(reopened.entryOrNull(FillerSession("missing", target)))

        // Legacy v1 entry without reserveBytes or limitBytes must continue to decode losslessly.
        val path = File(context.noBackupFilesDir, JOURNAL_FILE)
        path.writeText(
            """[{"id":"legacy-1","location":"content://local/tree","volume":"primary","directory":null,"pending":null,"files":[]}]""",
        )
        val legacy = journalOf().pendingSessions().single()
        assertEquals("legacy-1", legacy.id)
        assertNull(legacy.reserveBytes)
        assertNull(legacy.limitBytes)
    }

    @After
    fun tearDown() = runBlocking { journalScope.coroutineContext.job.cancelAndJoin() }

    private fun journalOf() = FillerSessionJournal(context, journalScope)

    private object UnexpectedStorage : FillerStorage {
        override suspend fun validate(target: FillerTarget): Boolean = error("Unexpected validation")
        override suspend fun availableBytes(target: FillerTarget): Long? = error("Unexpected measurement")
        override suspend fun create(session: FillerSession, index: Int): FillerFile = error("Unexpected create")
        override suspend fun append(file: FillerFile, count: Int): Unit = error("Unexpected write")
        override suspend fun cleanup(session: FillerSession): Boolean = error("Unexpected deletion")
        override suspend fun discardPendingCreate(session: FillerSession): Boolean = error("Unexpected discard")
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val JOURNAL_FILE = "filler-sessions.json"
        const val INDEX = 1
        const val OTHER_INDEX = 2
    }
}
