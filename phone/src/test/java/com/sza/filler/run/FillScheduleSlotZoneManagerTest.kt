package com.sza.filler.run

import android.content.Context
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleStore
import com.sza.filler.data.schedule.realignedToClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

// Robolectric tests for FillScheduleSlotZoneManager and FillScheduleStore.updateSchedules (FILLER-0122).
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FillScheduleSlotZoneManagerTest {

    private fun at(date: LocalDate, hour: Int, minute: Int, zone: ZoneId): Long =
        LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun sampleSchedule(
        id: String,
        enabled: Boolean,
        nextRunAt: Long,
    ) = FillSchedule(
        id = id,
        location = "filler://app-downloads",
        folderName = "Downloads",
        volumeName = "Internal storage",
        startTimeHour = 9,
        startTimeMinute = 0,
        intervalHours = 24,
        intervalMinutes = 0,
        enabled = enabled,
        nextRunAt = nextRunAt,
        revision = 1L,
    )

    @Test
    fun `first run records zone without moving, zone change moves enabled and disabled slots, repeat is idempotent`() =
        runTest {
            val context = RuntimeEnvironment.getApplication()
            File(context.noBackupFilesDir, "fill-schedules.json").delete()
            context.getSharedPreferences(FillScheduleSlotZoneManager.PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit().clear().commit()

            val store = FillScheduleStore(context, TestScope(testScheduler))
            val manager = FillScheduleSlotZoneManager(context, store)

            val kyiv = ZoneId.of("Europe/Kyiv")
            val newYork = ZoneId.of("America/New_York")
            val day = LocalDate.of(2026, 12, 15)
            val kyivSlot = at(day, 9, 0, kyiv)
            val now = at(day, 2, 0, kyiv)

            store.save(sampleSchedule("enabled-1", enabled = true, nextRunAt = kyivSlot))
            store.save(sampleSchedule("disabled-1", enabled = false, nextRunAt = kyivSlot))

            // First call: no recorded zone yet -> records kyiv, does not move slots.
            assertFalse(manager.moveSlotsToCurrentZone(now = now, currentZone = kyiv))
            assertEquals(kyivSlot, store.schedule("enabled-1")?.nextRunAt)
            assertEquals(kyivSlot, store.schedule("disabled-1")?.nextRunAt)

            // Same zone again -> idempotent no-op.
            assertFalse(manager.moveSlotsToCurrentZone(now = now, currentZone = kyiv))

            // Zone changes to America/New_York -> both enabled and disabled slots move to 09:00 New York.
            val expectedNySlot = at(day, 9, 0, newYork)
            assertTrue(manager.moveSlotsToCurrentZone(now = now, currentZone = newYork))
            assertEquals(expectedNySlot, store.schedule("enabled-1")?.nextRunAt)
            assertEquals(expectedNySlot, store.schedule("disabled-1")?.nextRunAt)

            // Repeat in new zone -> idempotent no-op.
            assertFalse(manager.moveSlotsToCurrentZone(now = now, currentZone = newYork))
        }

    @Test
    fun `updateSchedules persists realigned slot when clock moves back and returns false when unchanged`() =
        runTest {
            val context = RuntimeEnvironment.getApplication()
            File(context.noBackupFilesDir, "fill-schedules.json").delete()

            val store = FillScheduleStore(context, TestScope(testScheduler))
            val zone = ZoneId.of("Europe/Kyiv")
            val day = LocalDate.of(2026, 12, 15)
            val farFutureSlot = at(day.plusDays(5), 9, 0, zone)
            val now = at(day, 8, 0, zone)

            store.save(sampleSchedule("s1", enabled = true, nextRunAt = farFutureSlot))

            val changed = store.updateSchedules { it.realignedToClock(now, zone) }
            assertTrue(changed)
            assertEquals(at(day, 9, 0, zone), store.schedule("s1")?.nextRunAt)

            val changedAgain = store.updateSchedules { it.realignedToClock(now, zone) }
            assertFalse(changedAgain)
        }
}
