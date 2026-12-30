package com.sza.filler.ui.schedule

import android.content.Context
import com.sza.filler.R
import com.sza.filler.data.schedule.FillHistoryEntry
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.ScheduledRunNote
import com.sza.filler.domain.filler.ScheduledFillReason

/**
 * Formats the localized Details dialog body for a [FillHistoryEntry] (`FILLER-0228`).
 *
 * Resolves delayed-start notes and structured or legacy foreground-service refusal notes into the
 * active UI language, and suppresses legacy built-in English `detailMessage` restatements of
 * structured [ScheduledFillReason] values so non-English users never see raw English prose.
 */
object ScheduledRunDetailsFormatter {
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val LEGACY_NOT_LOCAL_SUFFIX = "' is not on a local storage device"
    private const val LEGACY_UNAVAILABLE_SUFFIX = "' is not connected or not writable"

    fun format(context: Context, entry: FillHistoryEntry): String? = format(
        entry = entry,
        formatLate = { minutes -> context.getString(R.string.schedule_history_late, minutes) },
        formatForegroundRefused = { cause ->
            context.getString(R.string.schedule_history_foreground_refused, cause)
        },
        formatReason = { reason ->
            context.getString(ScheduledRunReasonText.of(reason, entry.outcome))
        },
    )

    internal fun format(
        entry: FillHistoryEntry,
        formatLate: (Int) -> String,
        formatForegroundRefused: (String) -> String,
        formatReason: (ScheduledFillReason) -> String,
    ): String? {
        val lateNote = if (entry.dueAt > 0 && entry.startedAt - entry.dueAt > FillScheduleSlots.LATE_AFTER_MILLIS) {
            val lateMinutes = ((entry.startedAt - entry.dueAt) / MILLIS_PER_MINUTE).toInt()
            formatLate(lateMinutes)
        } else {
            null
        }
        val detailText = resolveDetailMessage(entry, formatReason)
        val noteText = entry.note?.let { resolveNote(it, formatForegroundRefused) }
        return listOfNotNull(lateNote, detailText, noteText)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
            .ifEmpty { null }
    }

    private fun resolveDetailMessage(
        entry: FillHistoryEntry,
        formatReason: (ScheduledFillReason) -> String,
    ): String? {
        val raw = entry.detailMessage?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val legacyReason = legacyReasonFor(raw)
        if (legacyReason != null) {
            // The row headline already shows the localized reason; only fall back here when reason is missing.
            return if (entry.reason == null) formatReason(legacyReason) else null
        }
        return raw
    }

    private fun resolveNote(
        rawNote: String,
        formatForegroundRefused: (String) -> String,
    ): String? {
        val trimmed = rawNote.trim()
        if (trimmed.isEmpty()) return null
        val cause = ScheduledRunNote.foregroundRefusedCause(trimmed) ?: return trimmed
        return formatForegroundRefused(cause.ifEmpty { "IllegalStateException" })
    }

    internal fun legacyReasonFor(message: String): ScheduledFillReason? = when {
        message == "Storage filler is already running" -> ScheduledFillReason.FILL_BUSY
        message == "No free space above the reserve" -> ScheduledFillReason.FILL_NO_FREE_SPACE
        message == "Free space could not be measured" -> ScheduledFillReason.FILL_MEASUREMENT_UNAVAILABLE
        message == "Temporary files from a fill are still on the storage" ->
            ScheduledFillReason.FILL_CLEANUP_PENDING
        message == "Writing failed; temporary files deleted" -> ScheduledFillReason.FILL_WRITE_FAILED
        message == "Skipped: the phone reported a low battery" -> ScheduledFillReason.FILL_BATTERY_LOW
        message == "Stopped before the end; the engine deleted what it wrote" ->
            ScheduledFillReason.FILL_STOPPED
        message.startsWith("'") && message.endsWith(LEGACY_NOT_LOCAL_SUFFIX) ->
            ScheduledFillReason.FILL_NOT_LOCAL
        message.startsWith("'") && message.endsWith(LEGACY_UNAVAILABLE_SUFFIX) ->
            ScheduledFillReason.FILL_STORAGE_UNAVAILABLE
        else -> null
    }
}
