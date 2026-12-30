package com.sza.filler.data.filler

import android.os.Environment
import com.sza.filler.data.repository.StorageVolumeSource
import com.sza.filler.domain.model.StorageVolumeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import java.io.File

// Ported from FastMediaSorter release 48 (test/java/com/sza/fastmediasorter/data/filler/AppFillerStorageTest.kt,
// S4521). Deliberate difference: a hand-written StorageVolumeSource that reports no volumes replaces the
// source's mockk stub (every { volumes.listVolumes() } returns emptyList()), so this app carries no mocking
// library.

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppFillerStorageTest {
    private val context = RuntimeEnvironment.getApplication()
    private val volumes = object : StorageVolumeSource {
        override fun listVolumes(): List<StorageVolumeInfo> = emptyList()
        override fun mountPathFor(volumeId: String): String? = null
    }
    private val journalScope = CoroutineScope(Dispatchers.Unconfined)
    private lateinit var journal: FillerSessionJournal
    private lateinit var storage: AppFillerStorage

    @Before
    fun setUp() {
        File(context.noBackupFilesDir, "filler-sessions.json").delete()
        File(context.noBackupFilesDir, "filler-sessions.json.bak").delete()
        File(context.noBackupFilesDir, "filler-sessions.json.new").delete()
        // Robolectric reports no state for a directory nobody declared, so the volume a device would
        // report as mounted is declared here; AppFillerStorage asks about the canonical path.
        val downloads = requireNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS))
        ShadowEnvironment.setExternalStorageState(downloads.canonicalFile, Environment.MEDIA_MOUNTED)
        journal = journalOf()
        storage = AppFillerStorage(context, volumes, journal)
    }

    @Test
    fun `default location can be used without a document grant`() = runTest {
        assertNotNull(storage.defaultLocation())
        val place = requireNotNull(storage.place())
        assertEquals(storage.defaultLocation(), place.target.location)
        assertTrue(place.isAppFolder)
        assertTrue(storage.validate(place.target))
    }

    @Test
    fun `interrupted create is cleaned and unrelated file is preserved`() = runTest {
        val target = requireNotNull(storage.place()).target
        val session = journal.begin(target)
        journal.prepareCreate(session, 0)
        val file = storage.create(session, 0)
        storage.append(file, 8)
        val directory = File(requireNotNull(journal.entry(session).directory))
        val foreign = File(directory, "user-file.txt")
        foreign.writeText("keep")

        assertFalse(storage.cleanup(session))
        assertTrue(foreign.exists())
        assertFalse(File(requireNotNull(android.net.Uri.parse(file.id).path)).exists())
        assertEquals(null, journal.entry(session).pendingIndex)

        foreign.delete()
        assertTrue(storage.cleanup(session))
        journal.finish(session)
        assertTrue(journal.pendingSessions().isEmpty())
    }

    @Test
    fun `writtenBytes sums recorded owned files and ignores unrelated files`() = runTest {
        val target = requireNotNull(storage.place()).target
        val session = journal.begin(target, reserveBytes = 100L shl 20, limitBytes = 150_000_000L)
        journal.prepareCreate(session, 0)
        val first = storage.create(session, 0)
        journal.recordCreated(session, 0, first)
        storage.append(first, 128)
        journal.prepareCreate(session, 1)
        val second = storage.create(session, 1)
        journal.recordCreated(session, 1, second)
        storage.append(second, 256)
        val directory = File(requireNotNull(journal.entry(session).directory))
        File(directory, "user-file.txt").writeText("ignored")

        assertEquals(384L, storage.writtenBytes(session))
    }

    @After
    fun tearDown() = runBlocking { journalScope.coroutineContext.job.cancelAndJoin() }

    private fun journalOf() = FillerSessionJournal(context, journalScope)
}
