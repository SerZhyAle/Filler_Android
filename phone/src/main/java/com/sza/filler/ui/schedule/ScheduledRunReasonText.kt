package com.sza.filler.ui.schedule

import androidx.annotation.StringRes
import com.sza.filler.R
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason

// Ported from FastMediaSorter (ui/scheduledops/ScheduledRunReasonText.kt, S4478, S4522; FILLER-0085).

/**
 * The localized sentence shown in run history and Last Run dialogs for a [ScheduledFillReason].
 * Runs recorded without a code fall back to a neutral sentence for their outcome, never raw English logs.
 */
object ScheduledRunReasonText {

    @StringRes
    fun of(reason: ScheduledFillReason?, outcome: ScheduledFillOutcome): Int = when {
        reason != null -> textOf(reason)
        outcome == ScheduledFillOutcome.SKIPPED -> R.string.scheduled_op_reason_skipped_other
        outcome == ScheduledFillOutcome.STOPPED -> R.string.scheduled_op_reason_fill_stopped
        else -> R.string.scheduled_op_reason_error_other
    }

    @StringRes
    private fun textOf(reason: ScheduledFillReason): Int = when (reason) {
        ScheduledFillReason.FILL_BUSY -> R.string.scheduled_op_reason_fill_busy
        ScheduledFillReason.FILL_NOT_LOCAL -> R.string.scheduled_op_reason_fill_not_local
        ScheduledFillReason.FILL_STORAGE_UNAVAILABLE -> R.string.scheduled_op_reason_fill_storage_unavailable
        ScheduledFillReason.FILL_MEASUREMENT_UNAVAILABLE -> R.string.scheduled_op_reason_fill_measurement_unavailable
        ScheduledFillReason.FILL_NO_FREE_SPACE -> R.string.scheduled_op_reason_fill_no_free_space
        ScheduledFillReason.FILL_WRITE_FAILED -> R.string.scheduled_op_reason_fill_write_failed
        ScheduledFillReason.FILL_CLEANUP_PENDING -> R.string.scheduled_op_reason_fill_cleanup_pending
        ScheduledFillReason.FILL_DAILY_CAP -> R.string.scheduled_op_reason_fill_daily_cap
        ScheduledFillReason.FILL_STOPPED -> R.string.scheduled_op_reason_fill_stopped
        ScheduledFillReason.FILL_BATTERY_LOW -> R.string.scheduled_op_reason_fill_battery_low
    }
}
