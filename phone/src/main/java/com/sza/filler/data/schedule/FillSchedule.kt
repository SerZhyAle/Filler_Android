package com.sza.filler.data.schedule

import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

// Ported from FastMediaSorter (domain/model/ScheduledOperation.kt and ScheduledRunRecord.kt, S4075, S4211, S4478,
// S4522; FILLER-0085). Deliberate differences:
// - Filler-only model (no operationType, targetResourceId, fileTypeMask, timeFilter, fileConditions, or watchMessage),
//   carrying per-schedule [reserveBytes] (FILLER-RESERVE 0.1) and [revision] for WorkManager slot identity;
// - uses java.time.ZoneId so slot arithmetic stays DST-safe and pure-JVM testable.

/** Minimum honoured gap between scheduled runs - WorkManager-friendly 15-minute floor. */
const val MIN_SCHEDULED_INTERVAL_MS: Long = 15L * 60L * 1000L

private const val MS_PER_DAY: Long = 24L * 60L * 60L * 1000L

/** The persisted `lastRunStatus` families; the adapter and worker read them through here. */
object ScheduledRunStatus {
    const val OK = "OK"
    const val SKIPPED_PREFIX = "SKIPPED"
    const val ERROR_PREFIX = "ERROR"

    fun format(outcome: ScheduledFillOutcome, reason: String?): String = when (outcome) {
        ScheduledFillOutcome.OK -> OK
        ScheduledFillOutcome.SKIPPED -> "$SKIPPED_PREFIX: ${reason.orEmpty()}"
        ScheduledFillOutcome.ERROR -> "$ERROR_PREFIX: ${reason.orEmpty()}"
    }

    /** True for a status the schedule card marks with the status badge until a run succeeds. */
    fun needsAttention(status: String?): Boolean =
        status != null && (status.startsWith(ERROR_PREFIX) || status.startsWith(SKIPPED_PREFIX))

    /** True for a status that records a skipped run, which the card draws apart from a failure. */
    fun isSkipped(status: String?): Boolean = status?.startsWith(SKIPPED_PREFIX) == true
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
 * @property detailMessage English technical detail shown behind the "Details" button (`S4493`).
 * @property note observation about execution (e.g. foreground promotion fallback), shown in Details.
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

    private fun nextWholeDaySlot(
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
