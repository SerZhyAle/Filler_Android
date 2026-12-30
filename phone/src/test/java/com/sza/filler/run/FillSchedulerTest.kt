package com.sza.filler.run

import androidx.work.ExistingWorkPolicy
import com.sza.filler.data.schedule.FillSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for serialized Run All chaining and cancellation in [FillScheduler] (FILLER-0233). */
class FillSchedulerTest {

    private data class UniqueCall(
        val name: String,
        val policy: ExistingWorkPolicy,
        val spec: FillWorkSpec,
    )

    private data class ChainCall(
        val name: String,
        val policy: ExistingWorkPolicy,
        val specs: List<FillWorkSpec>,
    )

    private class RecordingDriver : ScheduledWorkDriver {
        val uniqueCalls = mutableListOf<UniqueCall>()
        val chainCalls = mutableListOf<ChainCall>()
        val cancelledTags = mutableListOf<String>()
        val cancelledUnique = mutableListOf<String>()
        var runningTags: Set<String> = emptySet()

        override fun enqueueUnique(name: String, policy: ExistingWorkPolicy, spec: FillWorkSpec) {
            uniqueCalls += UniqueCall(name, policy, spec)
        }

        override fun enqueueUniqueChain(name: String, policy: ExistingWorkPolicy, specs: List<FillWorkSpec>) {
            chainCalls += ChainCall(name, policy, specs)
        }

        override fun cancelByTag(tag: String) {
            cancelledTags += tag
        }

        override fun cancelUnique(name: String) {
            cancelledUnique += name
        }

        override fun isRunningByTag(tag: String): Boolean = tag in runningTags
    }

    @Test
    fun `runAllNow enqueues enabled schedules as a single sequential unique chain with KEEP policy`() {
        val driver = RecordingDriver()
        val scheduler = FillScheduler(driver) {}
        val schedules = listOf(
            sampleSchedule(id = "first", enabled = true, revision = 11L),
            sampleSchedule(id = "disabled", enabled = false, revision = 12L),
            sampleSchedule(id = "second", enabled = true, revision = 13L),
        )

        val queued = scheduler.runAllNow(schedules)

        assertEquals(2, queued)
        assertTrue(driver.uniqueCalls.isEmpty())
        assertEquals(1, driver.chainCalls.size)
        val chain = driver.chainCalls.single()
        assertEquals(FillScheduler.RUN_ALL_WORK_NAME, chain.name)
        assertEquals(ExistingWorkPolicy.KEEP, chain.policy)
        assertEquals(listOf("first", "second"), chain.specs.map { it.scheduleId })
        assertEquals(listOf(11L, 13L), chain.specs.map { it.revision })
        assertTrue(chain.specs.all { it.manualTrigger && it.due == 0L && it.initialDelayMs == 0L })
        assertEquals(
            setOf("fill-schedule-first", FillScheduler.RUN_ALL_WORK_NAME),
            chain.specs[0].tags,
        )
        assertEquals(
            setOf("fill-schedule-second", FillScheduler.RUN_ALL_WORK_NAME),
            chain.specs[1].tags,
        )
    }

    @Test
    fun `runAllNow returns zero and enqueues nothing when no schedule is enabled`() {
        val driver = RecordingDriver()
        val scheduler = FillScheduler(driver) {}

        val queued = scheduler.runAllNow(
            listOf(
                sampleSchedule(id = "off-1", enabled = false),
                sampleSchedule(id = "off-2", enabled = false),
            ),
        )

        assertEquals(0, queued)
        assertTrue(driver.uniqueCalls.isEmpty())
        assertTrue(driver.chainCalls.isEmpty())
    }

    @Test
    fun `runNow enqueues one immediate manual work item under per-schedule unique name`() {
        val driver = RecordingDriver()
        val scheduler = FillScheduler(driver) {}

        scheduler.runNow(sampleSchedule(id = "solo", enabled = true, revision = 42L))

        assertTrue(driver.chainCalls.isEmpty())
        assertEquals(1, driver.uniqueCalls.size)
        val call = driver.uniqueCalls.single()
        assertEquals("fill-schedule-solo-run-now", call.name)
        assertEquals(ExistingWorkPolicy.KEEP, call.policy)
        assertEquals("solo", call.spec.scheduleId)
        assertEquals(42L, call.spec.revision)
        assertTrue(call.spec.manualTrigger)
        assertEquals(setOf("fill-schedule-solo"), call.spec.tags)
    }

    @Test
    fun `cancelAll cancels the Run All unique chain and every schedule tag`() {
        val driver = RecordingDriver()
        var idleNotificationCancels = 0
        val scheduler = FillScheduler(driver) { idleNotificationCancels++ }

        scheduler.cancelAll(
            listOf(
                sampleSchedule(id = "a", enabled = true),
                sampleSchedule(id = "b", enabled = false),
            ),
        )

        assertEquals(listOf(FillScheduler.RUN_ALL_WORK_NAME), driver.cancelledUnique)
        assertEquals(listOf("fill-schedule-a", "fill-schedule-b"), driver.cancelledTags)
        assertEquals(2, idleNotificationCancels)
    }

    private fun sampleSchedule(
        id: String,
        enabled: Boolean = true,
        revision: Long = 1L,
    ) = FillSchedule(
        id = id,
        location = "filler://test/$id",
        folderName = "Downloads",
        volumeName = "Internal storage",
        startTimeHour = 9,
        startTimeMinute = 0,
        intervalHours = 24,
        intervalMinutes = 0,
        enabled = enabled,
        revision = revision,
    )
}
