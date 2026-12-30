package com.sza.filler.data.schedule

import com.sza.filler.domain.filler.ScheduledFillOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

// Slot arithmetic and afterRun tests (ported from FMS_A ScheduledOperation.kt, S4075, S4522; FILLER-0085).
class FillScheduleSlotsTest {
    private val zone = ZoneId.of("Europe/Kyiv")
    private val baseDate = LocalDate.of(2026, 11, 14)

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(date, java.time.LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun schedule(
        startHour: Int = 3,
        startMinute: Int = 0,
        intervalHours: Int = 24,
        intervalMinutes: Int = 0,
        nextRunAt: Long? = null,
        lastRunAt: Long? = null,
        lastSuccessAt: Long? = null,
        lastRunStatus: String? = null,
    ) = FillSchedule(
        id = "s",
        location = "loc",
        folderName = "Card",
        volumeName = "SD card",
        startTimeHour = startHour,
        startTimeMinute = startMinute,
        intervalHours = intervalHours,
        intervalMinutes = intervalMinutes,
        nextRunAt = nextRunAt,
        lastRunAt = lastRunAt,
        lastSuccessAt = lastSuccessAt,
        lastRunStatus = lastRunStatus,
        revision = 1L,
    )

    @Test
    fun `computeNextRunAt returns today when anchor is still ahead and next day when passed`() {
        assertEquals(
            at(baseDate, 3, 0),
            FillScheduleSlots.computeNextRunAt(3, 0, 24, 0, at(baseDate, 2, 0), zone),
        )
        assertEquals(
            at(baseDate.plusDays(1), 3, 0),
            FillScheduleSlots.computeNextRunAt(3, 0, 24, 0, at(baseDate, 3, 0), zone),
        )
        assertEquals(
            at(baseDate.plusDays(1), 3, 0),
            FillScheduleSlots.computeNextRunAt(3, 0, 24, 0, at(baseDate, 4, 0), zone),
        )
    }

    @Test
    fun `sub-day interval steps by exact hours and minutes with 15-minute floor`() {
        assertEquals(MIN_SCHEDULED_INTERVAL_MS, FillScheduleSlots.scheduledIntervalMs(0, 0))
        assertEquals(MIN_SCHEDULED_INTERVAL_MS, FillScheduleSlots.scheduledIntervalMs(0, 5))
        assertEquals(90L * 60_000L, FillScheduleSlots.scheduledIntervalMs(1, 30))

        // Anchor 08:00, every 1h 30m, now 09:40 -> next is 11:00
        assertEquals(
            at(baseDate, 11, 0),
            FillScheduleSlots.computeNextRunAt(8, 0, 1, 30, at(baseDate, 9, 40), zone),
        )
    }

    @Test
    fun `resolveEffectiveInterval aligns 0h 0m to 1h and sub-15m to 15m and matches preview`() {
        val zeroAdjusted = FillScheduleSlots.resolveEffectiveInterval(0, 0)
        assertEquals(
            FillScheduleSlots.EffectiveInterval(1, 0, FillScheduleSlots.IntervalAdjustment.ZERO_TO_ONE_HOUR),
            zeroAdjusted,
        )
        assertEquals(
            at(baseDate, 10, 8),
            FillScheduleSlots.computeNextRunAt(
                9,
                8,
                zeroAdjusted.hours,
                zeroAdjusted.minutes,
                at(baseDate, 9, 8) + 1_000L,
                zone,
            ),
        )

        val underMin = FillScheduleSlots.resolveEffectiveInterval(0, 5)
        assertEquals(
            FillScheduleSlots.EffectiveInterval(0, 15, FillScheduleSlots.IntervalAdjustment.BELOW_MIN_TO_FIFTEEN_MINUTES),
            underMin,
        )
        assertEquals(
            FillScheduleSlots.EffectiveInterval(0, 15, FillScheduleSlots.IntervalAdjustment.NONE),
            FillScheduleSlots.resolveEffectiveInterval(0, 15),
        )
        assertEquals(
            FillScheduleSlots.EffectiveInterval(1, 5, FillScheduleSlots.IntervalAdjustment.NONE),
            FillScheduleSlots.resolveEffectiveInterval(1, 5),
        )
        assertEquals(
            FillScheduleSlots.EffectiveInterval(1, 0, FillScheduleSlots.IntervalAdjustment.ZERO_TO_ONE_HOUR),
            FillScheduleSlots.resolveEffectiveInterval(-2, -10),
        )
        assertEquals(
            FillScheduleSlots.EffectiveInterval(
                FillScheduleSlots.MAX_INTERVAL_HOURS,
                59,
                FillScheduleSlots.IntervalAdjustment.NONE,
            ),
            FillScheduleSlots.resolveEffectiveInterval(9999, 75),
        )
    }

    @Test
    fun `computeNextRunAfter preserves future slot on manual Run Now and steps whole days from fired slot`() {
        val futureSlot = at(baseDate.plusDays(5), 3, 0)
        val weekly = schedule(intervalHours = 7 * 24, nextRunAt = futureSlot)

        // Manual Run Now at day+1 must not shift day+5 slot
        assertEquals(futureSlot, FillScheduleSlots.computeNextRunAfter(weekly, at(baseDate.plusDays(1), 12), zone))

        // Fired on day+5 -> next is day+12
        assertEquals(
            at(baseDate.plusDays(12), 3, 0),
            FillScheduleSlots.computeNextRunAfter(weekly, at(baseDate.plusDays(5), 3, 1), zone),
        )
    }

    @Test
    fun `whole-day slot across spring-forward DST gap stays on expected date`() {
        val gapDay = LocalDate.of(2026, 3, 29)
        val night = schedule(startHour = 3, startMinute = 30, intervalHours = 24, nextRunAt = at(gapDay.minusDays(1), 3, 30))

        val slot = FillScheduleSlots.nextSlot(night, at(gapDay, 0), zone)

        assertEquals(gapDay, java.time.Instant.ofEpochMilli(slot).atZone(zone).toLocalDate())
    }

    @Test
    fun `afterRun updates lastSuccessAt only on OK and keeps it across subsequent SKIPPED and ERROR runs`() {
        val t1Start = at(baseDate, 3, 0)
        val t1End = at(baseDate, 3, 2)
        val s1 = schedule().afterRun(ScheduledFillOutcome.OK, null, t1Start, t1End, zone)
        assertEquals(t1End, s1.lastRunAt)
        assertEquals(t1Start, s1.lastSuccessAt)
        assertEquals(ScheduledRunStatus.OK, s1.lastRunStatus)
        assertFalse(ScheduledRunStatus.needsAttention(s1.lastRunStatus))

        val t2Start = at(baseDate.plusDays(1), 3, 0)
        val t2End = at(baseDate.plusDays(1), 3, 1)
        val s2 = s1.afterRun(ScheduledFillOutcome.SKIPPED, "No free space", t2Start, t2End, zone)
        assertEquals(t2End, s2.lastRunAt)
        assertEquals(t1Start, s2.lastSuccessAt)
        assertTrue(ScheduledRunStatus.needsAttention(s2.lastRunStatus))
        assertTrue(ScheduledRunStatus.isSkipped(s2.lastRunStatus))

        val t3Start = at(baseDate.plusDays(2), 3, 0)
        val t3End = at(baseDate.plusDays(2), 3, 1)
        val s3 = s2.afterRun(ScheduledFillOutcome.STOPPED, "FILL_STOPPED", t3Start, t3End, zone)
        assertEquals(t3End, s3.lastRunAt)
        assertEquals(t1Start, s3.lastSuccessAt)
        assertTrue(ScheduledRunStatus.needsAttention(s3.lastRunStatus))
        assertTrue(ScheduledRunStatus.isStopped(s3.lastRunStatus))
        assertFalse(ScheduledRunStatus.isSkipped(s3.lastRunStatus))

        val t4Start = at(baseDate.plusDays(3), 3, 0)
        val t4End = at(baseDate.plusDays(3), 3, 1)
        val s4 = s3.afterRun(ScheduledFillOutcome.ERROR, "Write failed", t4Start, t4End, zone)
        assertEquals(t4End, s4.lastRunAt)
        assertEquals(t1Start, s4.lastSuccessAt)
        assertTrue(ScheduledRunStatus.needsAttention(s4.lastRunStatus))
        assertFalse(ScheduledRunStatus.isSkipped(s4.lastRunStatus))
        assertFalse(ScheduledRunStatus.isStopped(s4.lastRunStatus))
    }

    @Test
    fun `lastSuccessfulMarkerAt falls back to legacy OK lastRunAt only when lastRunStatus is OK`() {
        assertEquals(1234L, schedule(lastRunAt = 1234L, lastRunStatus = ScheduledRunStatus.OK).lastSuccessfulMarkerAt)
        assertNull(schedule(lastRunAt = 1234L, lastRunStatus = "ERROR: fail").lastSuccessfulMarkerAt)
    }

    private val newYork = ZoneId.of("America/New_York")
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun atZone(targetZone: ZoneId, year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(LocalDate.of(year, month, day), java.time.LocalTime.of(hour, minute))
            .atZone(targetZone)
            .toInstant()
            .toEpochMilli()

    @Test
    fun `realignedToClock brings daily slot back when clock is set back a day`() {
        val op = schedule(
            startHour = 8,
            startMinute = 39,
            intervalHours = 24,
            nextRunAt = atZone(newYork, 2026, 10, 15, 8, 39),
        )

        val aligned = op.realignedToClock(atZone(newYork, 2026, 10, 14, 7, 40), newYork)

        assertEquals(atZone(newYork, 2026, 10, 14, 8, 39), aligned.nextRunAt)
    }

    @Test
    fun `realignedToClock leaves overdue slot when clock is set forward`() {
        val slot = atZone(newYork, 2026, 10, 14, 6, 34)
        val op = schedule(startHour = 6, startMinute = 34, intervalHours = 24, nextRunAt = slot)

        assertEquals(slot, op.realignedToClock(atZone(newYork, 2026, 10, 14, 7, 35), newYork).nextRunAt)
    }

    @Test
    fun `realignedToClock keeps weekly slot on its weekday and leaves untouched slot alone`() {
        val weekly = schedule(
            startHour = 3,
            startMinute = 0,
            intervalHours = 168,
            nextRunAt = atZone(newYork, 2026, 10, 26, 3),
        )
        assertEquals(
            atZone(newYork, 2026, 10, 12, 3),
            weekly.realignedToClock(atZone(newYork, 2026, 10, 8, 12), newYork).nextRunAt,
        )

        val untouchedSlot = atZone(newYork, 2026, 10, 15, 3)
        val untouched = schedule(startHour = 3, startMinute = 0, intervalHours = 168, nextRunAt = untouchedSlot)
        assertEquals(untouchedSlot, untouched.realignedToClock(atZone(newYork, 2026, 10, 9, 18), newYork).nextRunAt)
    }

    @Test
    fun `realignedToClock realigns sub-day slot and preserves HH MM across DST gap`() {
        val subDay = schedule(
            startHour = 3,
            startMinute = 0,
            intervalHours = 6,
            nextRunAt = atZone(newYork, 2026, 10, 15, 9),
        )
        assertEquals(
            atZone(newYork, 2026, 10, 14, 9),
            subDay.realignedToClock(atZone(newYork, 2026, 10, 14, 7, 40), newYork).nextRunAt,
        )

        val dstOp = schedule(
            startHour = 2,
            startMinute = 30,
            intervalHours = 24,
            nextRunAt = atZone(newYork, 2026, 3, 10, 2, 30),
        )
        assertEquals(
            atZone(newYork, 2026, 3, 7, 2, 30),
            dstOp.realignedToClock(atZone(newYork, 2026, 3, 6, 12), newYork).nextRunAt,
        )
    }

    @Test
    fun `movedFromZone carries daily, weekly, and sub-day slots to target zone and keeps due slot`() {
        val daily = schedule(
            startHour = 8,
            startMinute = 41,
            intervalHours = 24,
            nextRunAt = atZone(berlin, 2026, 12, 10, 8, 41),
        )
        assertEquals(
            atZone(newYork, 2026, 12, 10, 8, 41),
            daily.movedFromZone(berlin, atZone(newYork, 2026, 12, 10, 1), newYork).nextRunAt,
        )

        val weekly = schedule(
            startHour = 8,
            startMinute = 41,
            intervalHours = 168,
            nextRunAt = atZone(berlin, 2026, 12, 14, 8, 41),
        )
        assertEquals(
            atZone(newYork, 2026, 12, 14, 8, 41),
            weekly.movedFromZone(berlin, atZone(newYork, 2026, 12, 10, 12), newYork).nextRunAt,
        )

        val subDay = schedule(
            startHour = 8,
            startMinute = 41,
            intervalHours = 6,
            nextRunAt = atZone(berlin, 2026, 12, 10, 14, 41),
        )
        assertEquals(
            atZone(newYork, 2026, 12, 10, 8, 41),
            subDay.movedFromZone(berlin, atZone(newYork, 2026, 12, 10, 7), newYork).nextRunAt,
        )

        val dueSlot = atZone(berlin, 2026, 12, 10, 8, 41)
        val due = schedule(startHour = 8, startMinute = 41, intervalHours = 24, nextRunAt = dueSlot)
        assertEquals(dueSlot, due.movedFromZone(berlin, atZone(newYork, 2026, 12, 10, 9), newYork).nextRunAt)
    }
}
