package com.sza.filler.data.schedule

import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

// Ported from FastMediaSorter (domain/model/ScheduledOperation.kt and ScheduledRunRecord.kt, S4075, S4211, S4478,
// S4522, S5452; FILLER-0085, FILLER-0120). Deliberate differences:
// - Filler-only model (no operationType, targetResourceId, fileTypeMask, timeFilter, fileConditions, watchMessage,
//   or sinceLastWindowStart since Filler has no TimeFilter.SINCE_LAST), carrying per-schedule [reserveBytes]
//   (FILLER-RESERVE 0.1) and [revision] for WorkManager slot identity;
// - uses java.time.ZoneId so slot arithmetic, realignedToClock, and movedFromZone stay DST-safe and pure-JVM testable.

/** Minimum honoured gap between scheduled runs - WorkManager-friendly 15-minute floor. */
const val MIN_SCHEDULED_INTERVAL_MS: Long = 15L * 60L * 1000L

private const val MS_PER_DAY: Long = 24L * 60L * 60L * 1000L

/** The persisted `lastRunStatus` families; the adapter and worker read them through here. */
object ScheduledRunStatus {
    const val OK = "OK"
    const val SKIPPED_PREFIX = "SKIPPED"
    const val STOPPED_PREFIX = "STOPPED"
    const val ERROR_PREFIX = "ERROR"

    fun format(outcome: ScheduledFillOutcome, reason: String?): String = when (outcome) {
        ScheduledFillOutcome.OK -> OK
        ScheduledFillOutcome.SKIPPED -> "$SKIPPED_PREFIX: ${reason.orEmpty()}"
        ScheduledFillOutcome.STOPPED -> "$STOPPED_PREFIX: ${reason.orEmpty()}"
        ScheduledFillOutcome.ERROR -> "$ERROR_PREFIX: ${reason.orEmpty()}"
    }

    /** True for a status the schedule card marks with the status badge until a run succeeds. */
    fun needsAttention(status: String?): Boolean =
        status != null && (
            status.startsWith(ERROR_PREFIX) ||
                status.startsWith(SKIPPED_PREFIX) ||
                status.startsWith(STOPPED_PREFIX)
            )

    /** True for a status that records a skipped run, which the card draws apart from a failure. */
    fun isSkipped(status: String?): Boolean = status?.startsWith(SKIPPED_PREFIX) == true

    /** True for a status that records a cleanly stopped run, which the card draws apart from a failure. */
    fun isStopped(status: String?): Boolean = status?.startsWith(STOPPED_PREFIX) == true

    /** Resolves a persisted `lastRunStatus` string to its [ScheduledFillOutcome]. */
    fun outcomeOf(status: String?): ScheduledFillOutcome = when {
        status == OK -> ScheduledFillOutcome.OK
        isSkipped(status) -> ScheduledFillOutcome.SKIPPED
        isStopped(status) -> ScheduledFillOutcome.STOPPED
        else -> ScheduledFillOutcome.ERROR
    }
}

/** Structured execution notes stored in [FillHistoryEntry.note] and localized at display time (`FILLER-0228`). */
object ScheduledRunNote {
    const val FOREGROUND_REFUSED_PREFIX = "FOREGROUND_REFUSED:"
    private const val LEGACY_FOREGROUND_REFUSED_PREFIX = "Foreground service could not start:"

    fun foregroundRefused(cause: String): String = "$FOREGROUND_REFUSED_PREFIX$cause"

    /** Extracts the refusal cause from a structured or legacy English foreground-refusal note, or null. */
    fun foregroundRefusedCause(note: String): String? = when {
        note.startsWith(FOREGROUND_REFUSED_PREFIX) ->
            note.removePrefix(FOREGROUND_REFUSED_PREFIX).trim()
        note.startsWith(LEGACY_FOREGROUND_REFUSED_PREFIX) ->
            note.removePrefix(LEGACY_FOREGROUND_REFUSED_PREFIX).trim()
        else -> null
    }
}

/**
 * A saved scheduled fill. [location] is the folder address the Filler writes to, [folderName] and [volumeName] are
 * the names the person saw when saving it. Supports flexible [intervalHours]:[intervalMinutes] intervals,
 * per-schedule [reserveBytes], [silentMode], and separated [lastRunAt] / [lastSuccessAt] timestamps (`S4075`).
 */
data class FillSchedule(
    val id: String,
    val location: String,
    val folderName: String,
    val volumeName: String,
    val startTimeHour: Int,
    val startTimeMinute: Int,
    val intervalHours: Int,
    val intervalMinutes: Int,
    val enabled: Boolean = true,
    val silentMode: Boolean = false,
    val reserveBytes: Long = FILLER_RESERVE_BYTES,
    /** FILLER-0115: an unattended slot waits for the charger. Off for every schedule saved before it existed. */
    val onlyWhileCharging: Boolean = false,
    /** FILLER-0115: an unattended slot is skipped while the phone reports a low battery. */
    val skipOnLowBattery: Boolean = false,
    val lastRunAt: Long? = null,
    val lastSuccessAt: Long? = null,
    val lastRunStatus: String? = null,
    val nextRunAt: Long? = null,
    /** Changes on every user edit, so a slot queued for an older version of the schedule is recognised and dropped. */
    val revision: Long = 0L,
) {
    /**
     * Kept apart from [lastRunAt]: a failed or skipped run must never overwrite when the schedule last worked
     * (`S4075`). Legacy rows whose only success was stored in [lastRunAt] with status `OK` keep that fallback.
     */
    val lastSuccessfulMarkerAt: Long?
        get() = lastSuccessAt ?: lastRunAt?.takeIf { lastRunStatus == ScheduledRunStatus.OK }
}

/**
 * One attempt of a schedule, whatever its outcome (`S4211`, `S4478`).
 *
 * @property reason the code behind the localized summary sentence; null when ended without one.
 * @property detailMessage optional unstructured technical detail shown behind the "Details" button (`S4493`).
 * @property note structured execution observation (see [ScheduledRunNote]), localized in Details.
 */
data class FillHistoryEntry(
    val scheduleId: String,
    val folderName: String,
    val volumeName: String,
    val dueAt: Long,
    val startedAt: Long,
    val finishedAt: Long = startedAt,
    val outcome: ScheduledFillOutcome,
    val reason: ScheduledFillReason?,
    val writtenBytes: Long,
    val detailMessage: String? = null,
    val note: String? = null,
)

/** Applies a finished run to the stored schedule (`S4075`). */
fun FillSchedule.afterRun(
    outcome: ScheduledFillOutcome,
    reasonText: String?,
    startedAt: Long,
    finishedAt: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): FillSchedule = copy(
    lastRunAt = finishedAt,
    lastRunStatus = ScheduledRunStatus.format(outcome, reasonText),
    lastSuccessAt = if (outcome == ScheduledFillOutcome.OK) startedAt else lastSuccessfulMarkerAt,
    nextRunAt = FillScheduleSlots.computeNextRunAfter(this, finishedAt, zone),
)

/**
 * The schedule with its stored slot checked against a clock that may have been moved.
 *
 * - A due or overdue slot stays, so a clock set forward past it runs it exactly once.
 * - A slot within one interval of [now] is on schedule and stays.
 * - A slot further ahead - the clock was set back - gives way to the earliest future point of its own
 *   grid. The configured time of a sub-day schedule can legitimately be many intervals away, and
 *   [FillScheduleSlots.computeNextRunAt] returns that same moment, so it is not moved.
 */
fun FillSchedule.realignedToClock(
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): FillSchedule {
    val intervalMs = FillScheduleSlots.scheduledIntervalMs(intervalHours, intervalMinutes)
    val slot = nextRunAt?.takeIf { it - now > intervalMs } ?: return this
    val earliest = if (intervalMs % MS_PER_DAY == 0L) {
        FillScheduleSlots.earliestWholeDaySlot(slot, startTimeHour, startTimeMinute, intervalMs, now, zone)
    } else {
        FillScheduleSlots.computeNextRunAt(startTimeHour, startTimeMinute, intervalHours, intervalMinutes, now, zone)
    }
    return if (earliest < slot) copy(nextRunAt = earliest) else this
}

/**
 * The schedule with its pending slot carried from [slotZone], the zone it was computed in, to
 * [targetZone], so the run happens at the time of day the card shows (`S5452`).
 *
 * - A due or overdue slot stays: that moment has passed in every zone and still owes one run.
 * - A daily schedule takes the next configured HH:MM.
 * - A multi-day schedule keeps the calendar day it had, so a weekly one stays on its weekday.
 * - Any other interval keeps its grid as read on a wall clock and takes the soonest future point.
 */
fun FillSchedule.movedFromZone(
    slotZone: ZoneId,
    now: Long,
    targetZone: ZoneId = ZoneId.systemDefault(),
): FillSchedule {
    val slot = nextRunAt?.takeIf { it > now } ?: return this
    val intervalMs = FillScheduleSlots.scheduledIntervalMs(intervalHours, intervalMinutes)
    val sameReading = FillScheduleSlots.sameWallClockReading(slot, slotZone, targetZone)
    val moved = when {
        intervalMs == MS_PER_DAY -> FillScheduleSlots.computeNextRunAt(
            startTimeHour,
            startTimeMinute,
            intervalHours,
            intervalMinutes,
            now,
            targetZone,
        )
        intervalMs % MS_PER_DAY == 0L -> {
            val sameDay = FillScheduleSlots.atWallClock(sameReading, startTimeHour, startTimeMinute, targetZone)
            if (sameDay > now) {
                sameDay
            } else {
                FillScheduleSlots.nextWholeDaySlot(
                    sameDay,
                    startTimeHour,
                    startTimeMinute,
                    intervalMs,
                    now,
                    targetZone,
                )
            }
        }
        else -> now + 1 + (sameReading - now - 1).mod(intervalMs)
    }
    return copy(nextRunAt = moved)
}

/**
 * Re-resolves stored schedule folder and volume labels for display using the active locale, keeping the
 * persisted strings as fallback when a location cannot currently be resolved (e.g. unmounted storage).
 */
suspend fun FillScheduleData.withResolvedPlaces(
    resolvePlace: suspend (String) -> FillerPlace?,
): FillScheduleData {
    if (schedules.isEmpty()) return this
    val resolvedByLocation = LinkedHashMap<String, FillerPlace?>()
    val placesByScheduleId = LinkedHashMap<String, FillerPlace>(schedules.size)
    val localizedSchedules = schedules.map { schedule ->
        val place = if (resolvedByLocation.containsKey(schedule.location)) {
            resolvedByLocation[schedule.location]
        } else {
            resolvePlace(schedule.location).also { resolvedByLocation[schedule.location] = it }
        }
        if (place != null) {
            placesByScheduleId[schedule.id] = place
            schedule.copy(folderName = place.folderName, volumeName = place.volumeName)
        } else {
            schedule
        }
    }
    val localizedHistory = if (history.isEmpty() || placesByScheduleId.isEmpty()) {
        history
    } else {
        history.map { entry ->
            val place = placesByScheduleId[entry.scheduleId]
            if (place != null) {
                entry.copy(folderName = place.folderName, volumeName = place.volumeName)
            } else {
                entry
            }
        }
    }
    return copy(schedules = localizedSchedules, history = localizedHistory)
}

/** Slot arithmetic ported from FastMediaSorter `ScheduledOperation.kt`. */
object FillScheduleSlots {
    const val MIN_INTERVAL_MINUTES = 15
    const val MAX_INTERVAL_HOURS = 1440
    const val DEFAULT_INTERVAL_HOURS = 24
    const val DEFAULT_INTERVAL_MINUTES = 0

    /** A slot later than this after its due time is reported as delayed by the system. */
    const val LATE_AFTER_MILLIS = 15L * 60 * 1000

    enum class IntervalAdjustment {
        NONE,
        ZERO_TO_ONE_HOUR,
        BELOW_MIN_TO_FIFTEEN_MINUTES,
    }

    data class EffectiveInterval(
        val hours: Int,
        val minutes: Int,
        val adjustment: IntervalAdjustment = IntervalAdjustment.NONE,
    )

    /**
     * Single source of truth for the schedule editor preview and save-time floor guard:
     * clamps raw inputs to valid bounds, maps `0h 0m` to `1h 0m`, and maps `0h 1m..14m` to `0h 15m`.
     */
    fun resolveEffectiveInterval(rawHours: Int, rawMinutes: Int): EffectiveInterval {
        val clampedHours = rawHours.coerceIn(0, MAX_INTERVAL_HOURS)
        val clampedMinutes = rawMinutes.coerceIn(0, 59)
        return when {
            clampedHours == 0 && clampedMinutes == 0 ->
                EffectiveInterval(1, 0, IntervalAdjustment.ZERO_TO_ONE_HOUR)
            clampedHours == 0 && clampedMinutes < MIN_INTERVAL_MINUTES ->
                EffectiveInterval(0, MIN_INTERVAL_MINUTES, IntervalAdjustment.BELOW_MIN_TO_FIFTEEN_MINUTES)
            else ->
                EffectiveInterval(clampedHours, clampedMinutes, IntervalAdjustment.NONE)
        }
    }

    /** The configured gap in milliseconds, never below [MIN_SCHEDULED_INTERVAL_MS]. */
    fun scheduledIntervalMs(intervalHours: Int, intervalMinutes: Int): Long =
        ((intervalHours.toLong() * 3600L + intervalMinutes.toLong() * 60L) * 1000L)
            .coerceAtLeast(MIN_SCHEDULED_INTERVAL_MS)

    /**
     * Soonest future moment for a daily HH:MM anchor advanced by whole interval steps.
     * Single source of truth for both the editor preview and initial scheduling.
     */
    fun computeNextRunAt(
        startHour: Int,
        startMinute: Int,
        intervalHours: Int,
        intervalMinutes: Int,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val h = startHour.coerceIn(0, 23)
        val m = startMinute.coerceIn(0, 59)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val anchor = today.atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
        val intervalMs = scheduledIntervalMs(intervalHours, intervalMinutes)
        return when {
            anchor > now -> anchor
            intervalMs % MS_PER_DAY == 0L -> nextWholeDaySlot(anchor, h, m, intervalMs, now, zone)
            else -> anchor + ((now - anchor) / intervalMs + 1) * intervalMs
        }
    }

    /**
     * The slot that follows a run, placed on the grid of the slot that just fired:
     * - a slot still in the future stays so a manual "Run now" does not shift the regular cadence;
     * - a whole-day interval continues from the fired slot, re-anchored to HH:MM across DST changes;
     * - anything else, or a schedule with no slot yet, falls back to [computeNextRunAt].
     */
    fun computeNextRunAfter(
        schedule: FillSchedule,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val intervalMs = scheduledIntervalMs(schedule.intervalHours, schedule.intervalMinutes)
        val slot = schedule.nextRunAt
        return when {
            slot == null || intervalMs % MS_PER_DAY != 0L -> computeNextRunAt(
                schedule.startTimeHour,
                schedule.startTimeMinute,
                schedule.intervalHours,
                schedule.intervalMinutes,
                now,
                zone,
            )
            slot > now -> slot
            else -> nextWholeDaySlot(slot, schedule.startTimeHour, schedule.startTimeMinute, intervalMs, now, zone)
        }
    }

    /** Convenience wrapper for scheduling the next WorkManager slot of [schedule] after [now]. */
    fun nextSlot(schedule: FillSchedule, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        computeNextRunAfter(schedule, now, zone)

    /** The moment whose date and time in [targetZone] read as those of [ms] do in [slotZone]. */
    internal fun sameWallClockReading(ms: Long, slotZone: ZoneId, targetZone: ZoneId): Long {
        val there = Instant.ofEpochMilli(ms).atZone(slotZone)
        return there.toLocalDate()
            .atTime(LocalTime.of(there.hour, there.minute))
            .atZone(targetZone)
            .toInstant()
            .toEpochMilli()
    }

    /** The configured HH:MM on the day of [dayMs] in [zone]. */
    internal fun atWallClock(dayMs: Long, startHour: Int, startMinute: Int, zone: ZoneId): Long =
        Instant.ofEpochMilli(dayMs)
            .atZone(zone)
            .toLocalDate()
            .atTime(LocalTime.of(startHour.coerceIn(0, 23), startMinute.coerceIn(0, 59)))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    /**
     * Walks back from the day of [slot] in whole-day steps of [intervalMs] and returns the earliest
     * configured HH:MM still strictly after [now], or [slot] when no earlier one exists.
     */
    internal fun earliestWholeDaySlot(
        slot: Long,
        startHour: Int,
        startMinute: Int,
        intervalMs: Long,
        now: Long,
        zone: ZoneId,
    ): Long {
        val days = (intervalMs / MS_PER_DAY).coerceAtLeast(1L)
        var cursorDate = Instant.ofEpochMilli(slot).atZone(zone).toLocalDate()
        val time = LocalTime.of(startHour.coerceIn(0, 23), startMinute.coerceIn(0, 59))
        var earliest = slot
        while (true) {
            cursorDate = cursorDate.minusDays(days)
            val candidate = cursorDate.atTime(time).atZone(zone).toInstant().toEpochMilli()
            if (candidate <= now) break
            earliest = candidate
        }
        return earliest
    }

    internal fun nextWholeDaySlot(
        fromMs: Long,
        startHour: Int,
        startMinute: Int,
        intervalMs: Long,
        now: Long,
        zone: ZoneId,
    ): Long {
        val days = (intervalMs / MS_PER_DAY).coerceAtLeast(1L)
        var cursorDate = Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate()
        val time = LocalTime.of(startHour.coerceIn(0, 23), startMinute.coerceIn(0, 59))
        var candidate: Long
        do {
            cursorDate = cursorDate.plusDays(days)
            candidate = cursorDate.atTime(time).atZone(zone).toInstant().toEpochMilli()
        } while (candidate <= now)
        return candidate
    }
}
