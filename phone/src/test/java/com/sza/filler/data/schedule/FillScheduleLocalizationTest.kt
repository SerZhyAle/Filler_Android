package com.sza.filler.data.schedule

import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.FillerTarget
import com.sza.filler.domain.filler.ScheduledFillOutcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Pure-JVM tests for display-time schedule and history volume/folder localization (FILLER-0096). */
class FillScheduleLocalizationTest {

    @Test
    fun `withResolvedPlaces updates schedules and matching history and deduplicates location lookups`() = runTest {
        val loc1 = "content://com.android.externalstorage.documents/tree/primary%3ADocuments"
        val data = FillScheduleData(
            schedules = listOf(
                schedule(id = "s1", location = loc1, folderName = "DocsOld", volumeName = "Internal shared storage"),
                schedule(id = "s2", location = loc1, folderName = "DocsOld", volumeName = "Internal shared storage"),
            ),
            history = listOf(
                history(scheduleId = "s1", folderName = "DocsOld", volumeName = "Internal shared storage"),
                history(scheduleId = "s2", folderName = "DocsOld", volumeName = "Internal shared storage"),
            ),
        )
        var calls = 0
        val resolved = data.withResolvedPlaces { location ->
            calls++
            assertEquals(loc1, location)
            FillerPlace(
                target = FillerTarget(location, "primary"),
                volumeName = "Внутренний общий накопитель",
                folderName = "Documents",
            )
        }

        assertEquals(1, calls)
        assertEquals(listOf("Documents", "Documents"), resolved.schedules.map { it.folderName })
        assertEquals(
            listOf("Внутренний общий накопитель", "Внутренний общий накопитель"),
            resolved.schedules.map { it.volumeName },
        )
        assertEquals(
            listOf("Внутренний общий накопитель", "Внутренний общий накопитель"),
            resolved.history.map { it.volumeName },
        )
    }

    @Test
    fun `withResolvedPlaces falls back to persisted labels when storage is unmounted`() = runTest {
        val mountedLoc = "filler://app-downloads"
        val unmountedLoc = "content://com.android.externalstorage.documents/tree/ABCD-1234%3AData"
        val data = FillScheduleData(
            schedules = listOf(
                schedule(id = "mounted", location = mountedLoc, folderName = "Download", volumeName = "OldPrimary"),
                schedule(id = "unmounted", location = unmountedLoc, folderName = "Data", volumeName = "OldSD"),
            ),
            history = listOf(
                history(scheduleId = "unmounted", folderName = "Data", volumeName = "OldSD"),
            ),
        )
        val resolved = data.withResolvedPlaces { location ->
            when (location) {
                mountedLoc -> FillerPlace(
                    target = FillerTarget(location, "primary"),
                    volumeName = "Внутрішнє спільне сховище",
                    folderName = "Download",
                )
                else -> null
            }
        }

        assertEquals("Внутрішнє спільне сховище", resolved.schedules[0].volumeName)
        assertEquals("OldSD", resolved.schedules[1].volumeName)
        assertEquals("Data", resolved.schedules[1].folderName)
        assertEquals("OldSD", resolved.history[0].volumeName)
    }

    @Test
    fun `withResolvedPlaces keeps history entries of deleted schedules unchanged`() = runTest {
        val activeLoc = "filler://app-downloads"
        val data = FillScheduleData(
            schedules = listOf(
                schedule(id = "active", location = activeLoc, folderName = "Download", volumeName = "Internal"),
            ),
            history = listOf(
                history(scheduleId = "active", folderName = "Download", volumeName = "Internal"),
                history(scheduleId = "deleted", folderName = "Legacy", volumeName = "SD Card"),
            ),
        )

        val resolved = data.withResolvedPlaces { location ->
            FillerPlace(
                target = FillerTarget(location, "primary"),
                volumeName = "Внутренний общий накопитель",
                folderName = "Download",
            )
        }

        assertEquals("Внутренний общий накопитель", resolved.history[0].volumeName)
        assertEquals("Legacy", resolved.history[1].folderName)
        assertEquals("SD Card", resolved.history[1].volumeName)
    }

    @Test
    fun `withResolvedPlaces returns same instance without resolving when schedules are empty`() = runTest {
        val data = FillScheduleData(
            schedules = emptyList(),
            history = listOf(history(scheduleId = "old", folderName = "Docs", volumeName = "Internal")),
        )
        var calls = 0
        val resolved = data.withResolvedPlaces {
            calls++
            null
        }

        assertEquals(0, calls)
        assertSame(data, resolved)
    }

    private fun schedule(
        id: String,
        location: String,
        folderName: String,
        volumeName: String,
    ) = FillSchedule(
        id = id,
        location = location,
        folderName = folderName,
        volumeName = volumeName,
        startTimeHour = 3,
        startTimeMinute = 0,
        intervalHours = 24,
        intervalMinutes = 0,
    )

    private fun history(
        scheduleId: String,
        folderName: String,
        volumeName: String,
    ) = FillHistoryEntry(
        scheduleId = scheduleId,
        folderName = folderName,
        volumeName = volumeName,
        dueAt = 1_000L,
        startedAt = 1_050L,
        finishedAt = 2_000L,
        outcome = ScheduledFillOutcome.OK,
        reason = null,
        writtenBytes = 4_096L,
    )
}
