package com.sza.filler.ui.common.backgroundop

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

// Ported from FastMediaSorter (ui/common/backgroundop/BackgroundOperationTrackManagerTest.kt, S1398; FILLER-0082).
// Deliberate differences:
// - tests ScheduledFillWorkState and stopActiveRun() cancellation callback for ScheduledFillWorker runs.

class BackgroundOperationTrackManagerTest {

    @Test
    fun `inactive work maps to Hidden`() = runTest {
        val state = ScheduledFillWorkState(isActive = false)
        assertEquals(BackgroundOperationBarState.Hidden, BackgroundOperationTrackManager(flowOf(state)).barState().first())
    }

    @Test
    fun `active work with an unknown total maps to Indeterminate`() = runTest {
        val state = ScheduledFillWorkState(
            isActive = true,
            scheduleId = "s1",
            folderName = "Download",
            volumeName = "Internal storage",
            writtenBytes = 512L,
            plannedBytes = 0L,
        )
        assertEquals(BackgroundOperationBarState.Indeterminate, BackgroundOperationTrackManager(flowOf(state)).barState().first())
    }

    @Test
    fun `active work with a known total maps to the same percent formula`() = runTest {
        val completed = 250L
        val total = 1000L
        val state = ScheduledFillWorkState(
            isActive = true,
            scheduleId = "s1",
            folderName = "Download",
            volumeName = "Internal storage",
            writtenBytes = completed,
            plannedBytes = total,
            remainingMillis = 12_000L,
        )

        val expected = transferBytePercentOrNull(
            completedOperationBytes = completed,
            totalOperationBytes = total,
        )
        assertEquals(
            BackgroundOperationBarState.Determinate(
                percent = checkNotNull(expected),
                scheduleId = "s1",
                folderName = "Download",
                volumeName = "Internal storage",
                writtenBytes = completed,
                plannedBytes = total,
                remainingMillis = 12_000L,
            ),
            BackgroundOperationTrackManager(flowOf(state)).barState().first(),
        )
    }

    @Test
    fun `stopActiveRun invokes stop callback and resets state to Hidden`() = runTest {
        var stoppedScheduleId: String? = null
        val manager = BackgroundOperationTrackManager(onStopSchedule = { stoppedScheduleId = it })
        manager.onRunStarted("sched-42", "Download", "Internal storage", plannedBytes = 1024L)

        manager.stopActiveRun()

        assertEquals("sched-42", stoppedScheduleId)
        assertEquals(BackgroundOperationBarState.Hidden, manager.barState().first())
    }
}
