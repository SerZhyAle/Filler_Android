package com.sza.filler.data.schedule

import com.sza.filler.domain.filler.FILLER_MIN_RESERVE_BYTES
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

// Robolectric tests for FillScheduleStore v2 persistence, masterEnabled/paused flags, recordRunResult,
// and lossless v1 JSON migration (Canon Invariant 10; FILLER-0085).
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FillScheduleStoreTest {

    @Test
    fun `setMasterEnabled, setPaused, deleteAll and clearHistory persist across store reads`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val storeFile = File(context.noBackupFilesDir, "fill-schedules.json")
        storeFile.delete()
        val store = FillScheduleStore(context, TestScope(testScheduler))

        assertTrue(store.isMasterEnabled())
        assertFalse(store.isPaused())
        store.setMasterEnabled(false)
        store.setPaused(true)
        assertFalse(store.isMasterEnabled())
        assertTrue(store.isPaused())

        val item = FillSchedule(
            id = "s1",
            location = "filler://app-downloads",
            folderName = "Downloads",
            volumeName = "Internal storage",
            startTimeHour = 14,
            startTimeMinute = 30,
            intervalHours = 6,
            intervalMinutes = 15,
            silentMode = true,
            reserveBytes = FILLER_MIN_RESERVE_BYTES,
            revision = 42L,
        )
        store.save(item)
        assertEquals(1, store.schedules().size)
        val loaded = store.schedule("s1")!!
        assertEquals(14, loaded.startTimeHour)
        assertEquals(30, loaded.startTimeMinute)
        assertEquals(6, loaded.intervalHours)
        assertEquals(15, loaded.intervalMinutes)
        assertTrue(loaded.silentMode)
        assertEquals(FILLER_MIN_RESERVE_BYTES, loaded.reserveBytes)

        store.recordRunResult(
            scheduleId = "s1",
            entry = FillHistoryEntry(
                scheduleId = "s1",
                folderName = "Downloads",
                volumeName = "Internal storage",
                dueAt = 1_000L,
                startedAt = 1_050L,
                finishedAt = 2_000L,
                outcome = ScheduledFillOutcome.OK,
                reason = null,
                writtenBytes = 4_096L,
            ),
            finishedAt = 2_000L,
        )
        assertEquals(1, store.historyFor("s1").size)
        assertEquals(1_050L, store.schedule("s1")?.lastSuccessAt)

        store.deleteAll()
        assertTrue(store.schedules().isEmpty())
        assertEquals(1, store.historyFor("s1").size)

        val snapshotBeforeClear = store.snapshot()
        assertEquals(0, snapshotBeforeClear.schedules.size)
        assertEquals(1, snapshotBeforeClear.history.size)
        assertFalse(snapshotBeforeClear.masterEnabled)
        assertTrue(snapshotBeforeClear.paused)

        store.clearHistory()
        assertTrue(store.data.value.history.isEmpty())
        assertTrue(store.isPaused())
        assertFalse(store.isMasterEnabled())
    }

    @Test
    fun `v1 JSON with minute, interval days, lastFillDay and legacy history migrates losslessly`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val storeFile = File(context.noBackupFilesDir, "fill-schedules.json")
        storeFile.parentFile?.mkdirs()
        storeFile.writeText(
            """
            {
              "schedules": [
                {
                  "id": "legacy-1",
                  "location": "content://tree/1",
                  "folder": "Card",
                  "volume": "SD card",
                  "minute": 195,
                  "interval": 3,
                  "firstDay": 20771,
                  "enabled": true,
                  "revision": 99
                }
              ],
              "history": [
                {
                  "schedule": "legacy-1",
                  "folder": "Card",
                  "volume": "SD card",
                  "due": 5000,
                  "started": 5100,
                  "outcome": "SKIPPED",
                  "reason": "FILL_DAILY_CAP",
                  "written": 0
                }
              ],
              "lastFillDay": 20771
            }
            """.trimIndent(),
        )

        val store = FillScheduleStore(context, TestScope(testScheduler))
        assertTrue(store.isMasterEnabled())
        assertFalse(store.isPaused())

        val migrated = store.schedule("legacy-1")!!
        assertEquals(3, migrated.startTimeHour)
        assertEquals(15, migrated.startTimeMinute)
        assertEquals(72, migrated.intervalHours)
        assertEquals(0, migrated.intervalMinutes)
        assertEquals(FILLER_RESERVE_BYTES, migrated.reserveBytes)
        assertFalse(migrated.silentMode)
        assertNull(migrated.lastSuccessAt)

        val history = store.historyFor("legacy-1")
        assertEquals(1, history.size)
        assertEquals(ScheduledFillOutcome.SKIPPED, history[0].outcome)
        assertEquals(ScheduledFillReason.FILL_DAILY_CAP, history[0].reason)
        assertEquals(5100L, history[0].finishedAt)
    }
}
