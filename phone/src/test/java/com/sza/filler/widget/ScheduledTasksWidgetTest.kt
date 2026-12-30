package com.sza.filler.widget

import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleData
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.domain.filler.ScheduledFillOutcome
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
        assertFalse(summary.lastRunStopped)
    }

    @Test
    fun `summarizeWidgetStatus distinguishes a clean stopped run from an error`() {
        val summary = summarizeWidgetStatus(
            FillScheduleData(
                schedules = listOf(
                    sampleSchedule(id = "1", enabled = true, lastRunAt = 4_000L, lastRunStatus = "STOPPED: FILL_STOPPED"),
                ),
                masterEnabled = true,
                paused = false,
            ),
        )

        assertEquals(4_000L, summary.lastRunAt)
        assertFalse(summary.lastRunOk)
        assertFalse(summary.lastRunSkipped)
        assertTrue(summary.lastRunStopped)
        assertEquals(ScheduledFillOutcome.STOPPED, summary.lastRunOutcome)
    }

    @Test
    fun `summarizeWidgetStatus distinguishes a skipped run from an error and captures running state`() {
        val data = FillScheduleData(
            schedules = listOf(
                sampleSchedule(id = "1", enabled = true, lastRunAt = 2_000L, lastRunStatus = "ERROR: write failed"),
                sampleSchedule(id = "2", enabled = true, lastRunAt = 6_000L, lastRunStatus = "SKIPPED: FILL_BUSY"),
            ),
            masterEnabled = true,
            paused = false,
        )

        val idleSummary = summarizeWidgetStatus(data, isRunning = false)
        assertEquals(6_000L, idleSummary.lastRunAt)
        assertEquals(ScheduledFillOutcome.SKIPPED, idleSummary.lastRunOutcome)
        assertTrue(idleSummary.lastRunSkipped)
        assertFalse(idleSummary.lastRunOk)
        assertFalse(idleSummary.lastRunStopped)
        assertFalse(idleSummary.running)

        val runningSummary = summarizeWidgetStatus(data, isRunning = true)
        assertTrue(runningSummary.running)
        assertEquals(ScheduledFillOutcome.SKIPPED, runningSummary.lastRunOutcome)
    }

    @Test
    fun `formatWidgetLastStatus maps running, OK, skipped, stopped, error, and empty states distinctly`() {
        fun render(summary: WidgetStatusSummary): String = formatWidgetLastStatus(
            summary = summary,
            formatTime = { "09:26" },
            runningLabel = "Running..",
            formatOk = { "Last: OK $it" },
            formatSkipped = { "Last: skipped $it" },
            formatStopped = { "Last: stopped $it" },
            formatError = { "Last: error $it" },
        )

        assertEquals(
            "No runs yet",
            render(WidgetStatusSummary(activeCount = 1, lastRunAt = null, lastRunOutcome = null, paused = false)),
        )
        assertEquals(
            "Running..",
            render(
                WidgetStatusSummary(
                    activeCount = 2,
                    lastRunAt = 1_000L,
                    lastRunOutcome = ScheduledFillOutcome.ERROR,
                    paused = false,
                    running = true,
                ),
            ),
        )
        assertEquals(
            "Last: OK 09:26",
            render(WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.OK, paused = false)),
        )
        assertEquals(
            "Last: skipped 09:26",
            render(WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.SKIPPED, paused = false)),
        )
        assertEquals(
            "Last: stopped 09:26",
            render(WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.STOPPED, paused = false)),
        )
        assertEquals(
            "Last: error 09:26",
            render(WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.ERROR, paused = false)),
        )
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
    fun `selectUpcomingSchedules returns empty list when master disabled or limit is zero`() {
        val data = FillScheduleData(
            schedules = listOf(sampleSchedule(id = "1", enabled = true, nextRunAt = 1_000L)),
            masterEnabled = false,
        )

        assertTrue(selectUpcomingSchedules(data, now = 500L).isEmpty())
        assertTrue(selectUpcomingSchedules(data.copy(masterEnabled = true), now = 500L, limit = 0).isEmpty())
    }

    @Test
    fun `formatWidgetHeaderCount shows paused label and count only when active schedules are paused`() {
        val activeSummary = WidgetStatusSummary(activeCount = 2, lastRunAt = null, lastRunOutcome = null, paused = false)
        val pausedSummary = WidgetStatusSummary(activeCount = 2, lastRunAt = null, lastRunOutcome = null, paused = true)
        val pausedZeroSummary = WidgetStatusSummary(activeCount = 0, lastRunAt = null, lastRunOutcome = null, paused = true)

        assertEquals(
            "2 active",
            formatWidgetHeaderCount(activeSummary, { "$it active" }, { "Paused ($it)" }),
        )
        assertEquals(
            "Paused (2)",
            formatWidgetHeaderCount(pausedSummary, { "$it active" }, { "Paused ($it)" }),
        )
        assertEquals(
            "0 active",
            formatWidgetHeaderCount(pausedZeroSummary, { "$it active" }, { "Paused ($it)" }),
        )
    }

    @Test
    fun `summarizeWidgetStatus clears paused when schedules are empty or master disabled`() {
        val emptyPaused = summarizeWidgetStatus(
            FillScheduleData(schedules = emptyList(), masterEnabled = true, paused = true),
        )
        assertEquals(0, emptyPaused.activeCount)
        assertFalse(emptyPaused.paused)
        assertFalse(emptyPaused.isEffectivelyPaused)

        val disabledPaused = summarizeWidgetStatus(
            FillScheduleData(
                schedules = listOf(sampleSchedule(id = "1", enabled = true)),
                masterEnabled = false,
                paused = true,
            ),
        )
        assertEquals(0, disabledPaused.activeCount)
        assertFalse(disabledPaused.paused)
        assertFalse(disabledPaused.isEffectivelyPaused)
    }

    @Test
    fun `widget action enablement disables Run All while paused, running, or empty and disables Pause toggle when empty`() {
        val active = WidgetStatusSummary(activeCount = 2, lastRunAt = null, lastRunOutcome = null, paused = false)
        val running = WidgetStatusSummary(activeCount = 2, lastRunAt = null, lastRunOutcome = null, paused = false, running = true)
        val paused = WidgetStatusSummary(activeCount = 2, lastRunAt = null, lastRunOutcome = null, paused = true)
        val empty = WidgetStatusSummary(activeCount = 0, lastRunAt = null, lastRunOutcome = null, paused = false)
        val emptyPaused = WidgetStatusSummary(activeCount = 0, lastRunAt = null, lastRunOutcome = null, paused = true)

        assertTrue(isWidgetRunAllEnabled(active))
        assertTrue(isWidgetPauseToggleEnabled(active))

        assertFalse(isWidgetRunAllEnabled(running))
        assertTrue(isWidgetPauseToggleEnabled(running))

        assertFalse(isWidgetRunAllEnabled(paused))
        assertTrue(isWidgetPauseToggleEnabled(paused))

        assertFalse(isWidgetRunAllEnabled(empty))
        assertFalse(isWidgetPauseToggleEnabled(empty))

        assertFalse(isWidgetRunAllEnabled(emptyPaused))
        assertFalse(isWidgetPauseToggleEnabled(emptyPaused))
    }

    @Test
    fun `resolveWidgetLastStatusTone distinguishes running, OK, warning, error, and no-runs states`() {
        assertEquals(
            WidgetLastStatusTone.NONE,
            resolveWidgetLastStatusTone(
                WidgetStatusSummary(activeCount = 1, lastRunAt = null, lastRunOutcome = null, paused = false),
            ),
        )
        assertEquals(
            WidgetLastStatusTone.RUNNING,
            resolveWidgetLastStatusTone(
                WidgetStatusSummary(
                    activeCount = 1,
                    lastRunAt = 1_000L,
                    lastRunOutcome = ScheduledFillOutcome.ERROR,
                    paused = false,
                    running = true,
                ),
            ),
        )
        assertEquals(
            WidgetLastStatusTone.OK,
            resolveWidgetLastStatusTone(
                WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.OK, paused = false),
            ),
        )
        assertEquals(
            WidgetLastStatusTone.WARNING,
            resolveWidgetLastStatusTone(
                WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.SKIPPED, paused = false),
            ),
        )
        assertEquals(
            WidgetLastStatusTone.WARNING,
            resolveWidgetLastStatusTone(
                WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.STOPPED, paused = false),
            ),
        )
        assertEquals(
            WidgetLastStatusTone.ERROR,
            resolveWidgetLastStatusTone(
                WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = ScheduledFillOutcome.ERROR, paused = false),
            ),
        )
        assertEquals(
            WidgetLastStatusTone.ERROR,
            resolveWidgetLastStatusTone(
                WidgetStatusSummary(activeCount = 1, lastRunAt = 1_000L, lastRunOutcome = null, paused = false),
            ),
        )
    }

    @Test
    fun `resolveWidgetSizeTier caps upcoming rows across 2x1, 3x1, and taller widget heights`() {
        val compact2x1 = resolveWidgetSizeTier(40)
        assertFalse(compact2x1.showLastStatus)
        assertFalse(compact2x1.showListArea)
        assertEquals(0, compact2x1.maxUpcomingRows)

        val short3x1 = resolveWidgetSizeTier(103)
        assertTrue(short3x1.showLastStatus)
        assertFalse(short3x1.showListArea)
        assertEquals(0, short3x1.maxUpcomingRows)

        val compact3x2 = resolveWidgetSizeTier(140)
        assertTrue(compact3x2.showLastStatus)
        assertTrue(compact3x2.showListArea)
        assertEquals(1, compact3x2.maxUpcomingRows)

        val standard3x2 = resolveWidgetSizeTier(223)
        assertTrue(standard3x2.showListArea)
        assertEquals(2, standard3x2.maxUpcomingRows)

        val tall4x3 = resolveWidgetSizeTier(260)
        assertTrue(tall4x3.showListArea)
        assertEquals(MAX_UPCOMING_WIDGET_ITEMS, tall4x3.maxUpcomingRows)

        val unknown = resolveWidgetSizeTier(0)
        assertTrue(unknown.showListArea)
        assertEquals(MAX_UPCOMING_WIDGET_ITEMS, unknown.maxUpcomingRows)
    }

    @Test
    fun `widgetSizeTiersForFontScale and resolveWidgetSizeTier shrink row cap at large font scale`() {
        assertEquals(WIDGET_SIZE_TIERS, widgetSizeTiersForFontScale(1.0f))

        val scaled = widgetSizeTiersForFontScale(2.0f)
        assertEquals(listOf(40, 105, 195, 281, 367), scaled.map { it.minHeightDp })

        val twoByOneScaled = resolveWidgetSizeTier(103, fontScale = 2.0f)
        assertFalse(twoByOneScaled.showLastStatus)
        assertFalse(twoByOneScaled.showListArea)

        val threeByTwoScaled = resolveWidgetSizeTier(223, fontScale = 2.0f)
        assertTrue(threeByTwoScaled.showListArea)
        assertEquals(1, threeByTwoScaled.maxUpcomingRows)

        val fourByThreeScaled = resolveWidgetSizeTier(330, fontScale = 2.0f)
        assertTrue(fourByThreeScaled.showListArea)
        assertEquals(2, fourByThreeScaled.maxUpcomingRows)
    }

    @Test
    fun `isNarrowWidgetWidth and useCompactWidgetLayout route narrow 2x1 to compact layout while keeping 3x1 and 2x2 on normal layout`() {
        assertFalse(isNarrowWidgetWidth(0))
        assertTrue(isNarrowWidgetWidth(180))
        assertTrue(isNarrowWidgetWidth(219))
        assertFalse(isNarrowWidgetWidth(220))
        assertFalse(isNarrowWidgetWidth(294))

        val headerOnly = WidgetSizeTier(minHeightDp = 40, showLastStatus = false, showListArea = false, maxUpcomingRows = 0)
        val statusOnly = WidgetSizeTier(minHeightDp = 84, showLastStatus = true, showListArea = false, maxUpcomingRows = 0)
        val withList = WidgetSizeTier(minHeightDp = 136, showLastStatus = true, showListArea = true, maxUpcomingRows = 1)

        assertTrue(useCompactWidgetLayout(headerOnly, narrowWidth = true))
        assertTrue(useCompactWidgetLayout(headerOnly, narrowWidth = false))
        assertTrue(useCompactWidgetLayout(statusOnly, narrowWidth = true))
        assertFalse(useCompactWidgetLayout(statusOnly, narrowWidth = false))
        assertFalse(useCompactWidgetLayout(withList, narrowWidth = true))
        assertFalse(useCompactWidgetLayout(withList, narrowWidth = false))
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
