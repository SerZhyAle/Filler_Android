package com.sza.filler.widget

import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleData
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.ScheduledRunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for Scheduled Tasks home-screen widget status, upcoming sorting, and actions (FILLER-0086). */
class ScheduledTasksWidgetTest {

    @Test
    fun `summarizeWidgetStatus counts enabled schedules when master enabled and picks latest status`() {
        val data = FillScheduleData(
            schedules = listOf(
                sampleSchedule(id = "1", enabled = true, lastRunAt = 1_000L, lastRunStatus = ScheduledRunStatus.OK),
                sampleSchedule(id = "2", enabled = false, lastRunAt = 3_000L, lastRunStatus = "ERROR: failed"),
                sampleSchedule(id = "3", enabled = true, lastRunAt = 2_000L, lastRunStatus = "SKIPPED: busy"),
            ),
            masterEnabled = true,
            paused = true,
        )

        val summary = summarizeWidgetStatus(data)

        assertEquals(2, summary.activeCount)
        assertEquals(3_000L, summary.lastRunAt)
        assertFalse(summary.lastRunOk)
        assertTrue(summary.paused)
    }

    @Test
    fun `summarizeWidgetStatus reports zero active when master disabled and OK when latest run succeeded`() {
        val data = FillScheduleData(
            schedules = listOf(
                sampleSchedule(id = "1", enabled = true, lastRunAt = 1_000L, lastRunStatus = "ERROR: fail"),
                sampleSchedule(id = "2", enabled = true, lastRunAt = 5_000L, lastRunStatus = ScheduledRunStatus.OK),
            ),
            masterEnabled = false,
            paused = false,
        )

        val summary = summarizeWidgetStatus(data)

        assertEquals(0, summary.activeCount)
        assertEquals(5_000L, summary.lastRunAt)
        assertTrue(summary.lastRunOk)
        assertFalse(summary.paused)
    }

    @Test
    fun `summarizeWidgetStatus returns null lastRunAt when no runs recorded`() {
        val summary = summarizeWidgetStatus(
            FillScheduleData(
                schedules = listOf(sampleSchedule(id = "1", enabled = true)),
                masterEnabled = true,
                paused = false,
            ),
        )

        assertEquals(1, summary.activeCount)
        assertNull(summary.lastRunAt)
        assertFalse(summary.lastRunOk)
    }

    @Test
    fun `selectUpcomingSchedules filters enabled, sorts ascending, caps at 3, and falls back to volumeName`() {
        val now = 1_700_000_000_000L
        val computedFallback = FillScheduleSlots.computeNextRunAt(12, 0, 24, 0, now)
        val data = FillScheduleData(
            schedules = listOf(
                sampleSchedule(id = "1", folderName = "Later", enabled = true, nextRunAt = now + 90_000L),
                sampleSchedule(id = "2", folderName = "Disabled", enabled = false, nextRunAt = now + 10_000L),
                sampleSchedule(id = "3", folderName = "", volumeName = "SD card", enabled = true, nextRunAt = now + 20_000L),
                sampleSchedule(id = "4", folderName = "Soonest", enabled = true, nextRunAt = now + 5_000L),
                sampleSchedule(id = "5", folderName = "Third", enabled = true, nextRunAt = now + 50_000L),
                sampleSchedule(
                    id = "6",
                    folderName = "Computed",
                    enabled = true,
                    startTimeHour = 12,
                    startTimeMinute = 0,
                    intervalHours = 24,
                    intervalMinutes = 0,
                    nextRunAt = null,
                ),
            ),
            masterEnabled = true,
        )

        val rows = selectUpcomingSchedules(data, now)

        assertEquals(3, rows.size)
        assertEquals("Soonest", rows[0].title)
        assertEquals(now + 5_000L, rows[0].nextRunAt)
        assertEquals("SD card", rows[1].title)
        assertEquals(now + 20_000L, rows[1].nextRunAt)
        assertEquals("Third", rows[2].title)
        assertEquals(now + 50_000L, rows[2].nextRunAt)

        val computedRows = selectUpcomingSchedules(
            FillScheduleData(
                schedules = listOf(data.schedules.last()),
                masterEnabled = true,
            ),
            now,
        )
        assertEquals(listOf(UpcomingWidgetRow("Computed", computedFallback)), computedRows)
    }

    @Test
    fun `selectUpcomingSchedules returns empty list when master disabled`() {
        val data = FillScheduleData(
            schedules = listOf(sampleSchedule(id = "1", enabled = true, nextRunAt = 1_000L)),
            masterEnabled = false,
        )

        assertTrue(selectUpcomingSchedules(data, now = 500L).isEmpty())
    }

    @Test
    fun `widget broadcast action constants stay under Filler package namespace`() {
        assertEquals("com.sza.filler.action.SCHEDULED_RUN_ALL", ScheduledTasksWidgetProvider.ACTION_RUN_ALL)
        assertEquals("com.sza.filler.action.SCHEDULED_TOGGLE_PAUSE", ScheduledTasksWidgetProvider.ACTION_TOGGLE_PAUSE)
    }

    private fun sampleSchedule(
        id: String,
        folderName: String = "Downloads",
        volumeName: String = "Internal storage",
        startTimeHour: Int = 9,
        startTimeMinute: Int = 0,
        intervalHours: Int = 24,
        intervalMinutes: Int = 0,
        enabled: Boolean = true,
        lastRunAt: Long? = null,
        lastRunStatus: String? = null,
        nextRunAt: Long? = null,
    ) = FillSchedule(
        id = id,
        location = "filler://test/$id",
        folderName = folderName,
        volumeName = volumeName,
        startTimeHour = startTimeHour,
        startTimeMinute = startTimeMinute,
        intervalHours = intervalHours,
        intervalMinutes = intervalMinutes,
        enabled = enabled,
        lastRunAt = lastRunAt,
        lastRunStatus = lastRunStatus,
        nextRunAt = nextRunAt,
    )
}
