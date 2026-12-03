package com.sza.filler.ui.schedule

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.data.schedule.FillHistoryEntry
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.databinding.DialogScheduledRunHistoryBinding
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.ui.help.DialogHelpEntryManager
import com.sza.filler.util.showBoundTo
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (ui/scheduledops/helpers/ScheduledRunHistoryDialogManager.kt, S4211, S4478, S4479,
// S4493; FILLER-0085). Deliberate difference: reads per-schedule entries from ScheduleViewModel instead of a Hilt
// Room journal use case.

/** Hosts the per-schedule Run History, Last Run status badge explanation, and Details drill-down dialogs. */
class ScheduledRunHistoryDialogManager(
    private val host: ComponentActivity,
    private val viewModel: ScheduleViewModel,
) {

    fun show(scheduleId: String, scheduleLabel: String) {
        host.lifecycleScope.launch {
            val records = viewModel.historyFor(scheduleId)
            val body = DialogScheduledRunHistoryBinding.inflate(LayoutInflater.from(host))
            body.tvScheduleLabel.text = scheduleLabel
            body.tvRunHistoryEmpty.isVisible = records.isEmpty()
            body.rvRunHistory.isVisible = records.isNotEmpty()
            body.rvRunHistory.layoutManager = LinearLayoutManager(host)
            body.rvRunHistory.adapter = ScheduledRunHistoryAdapter(::showDetails).also { adapter ->
                adapter.submitList(records.map(::toRow))
            }
            // help-surface: ScheduleRunHistoryDialog
            MaterialAlertDialogBuilder(host)
                .setTitle(R.string.scheduled_ops_history_title)
                .setView(body.root)
                .setPositiveButton(R.string.close, null)
                .showBoundTo(host)
                ?.let { dialog -> DialogHelpEntryManager.attach(dialog, HISTORY_HELP_SURFACE_ID) }
        }
    }

    /**
     * S4479: explains the newest skipped or failed run on a tap/long-press of a card's status badge,
     * with a neutral button jumping straight to the schedule's full history dialog.
     */
    fun showLastRun(scheduleId: String, scheduleLabel: String, skipped: Boolean) {
        host.lifecycleScope.launch {
            val newest = viewModel.historyFor(scheduleId)
                .firstOrNull { it.outcome != ScheduledFillOutcome.OK }
            val outcome = newest?.outcome ?: if (skipped) ScheduledFillOutcome.SKIPPED else ScheduledFillOutcome.ERROR
            val sentence = newest?.let { toRow(it).headline }
                ?: host.getString(ScheduledRunReasonText.of(null, outcome))
            val message = buildString {
                append(scheduleLabel).append("\n\n").append(sentence)
                if (outcome == ScheduledFillOutcome.SKIPPED) {
                    append("\n\n").append(host.getString(R.string.scheduled_op_last_run_retry))
                }
            }
            // help-surface: ScheduleLastRunDialog
            MaterialAlertDialogBuilder(host)
                .setTitle(R.string.scheduled_op_last_run_title)
                .setMessage(message)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.scheduled_op_history) { _, _ -> show(scheduleId, scheduleLabel) }
                .showBoundTo(host)
        }
    }

    /** Technical details of a run in its own dialog; shared by the per-card journal and the Run Log panel (`S4493`). */
    fun showDetails(text: String) {
        // help-surface: ScheduleRunDetailsDialog
        MaterialAlertDialogBuilder(host)
            .setTitle(R.string.scheduled_op_history_details)
            .setMessage(text)
            .setPositiveButton(R.string.close, null)
            .showBoundTo(host)
    }

    private fun toRow(entry: FillHistoryEntry): ScheduledRunHistoryRow {
        val whenText = formatDateTime(host, entry.startedAt)
        val reason = host.getString(ScheduledRunReasonText.of(entry.reason, entry.outcome))
        val headline = when (entry.outcome) {
            ScheduledFillOutcome.OK -> host.getString(
                R.string.scheduled_op_history_line_ok,
                whenText,
                Formatter.formatShortFileSize(host, entry.writtenBytes),
            )
            ScheduledFillOutcome.SKIPPED -> host.getString(
                R.string.scheduled_op_history_line_skipped,
                whenText,
                reason,
            )
            ScheduledFillOutcome.ERROR -> host.getString(
                R.string.scheduled_op_history_line_error,
                whenText,
                reason,
            )
        }
        val lateNote = if (entry.dueAt > 0 && entry.startedAt - entry.dueAt > FillScheduleSlots.LATE_AFTER_MILLIS) {
            val lateMinutes = ((entry.startedAt - entry.dueAt) / MILLIS_PER_MINUTE).toInt()
            host.getString(R.string.schedule_history_late, lateMinutes)
        } else {
            null
        }
        val details = listOfNotNull(lateNote, entry.detailMessage, entry.note)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
            .ifEmpty { null }
        return ScheduledRunHistoryRow(entry.startedAt, headline, details)
    }

    private companion object {
        const val HISTORY_HELP_SURFACE_ID = "ScheduleRunHistoryDialog"
        const val MILLIS_PER_MINUTE = 60_000L

        fun formatDateTime(context: Context, at: Long): String = DateUtils.formatDateTime(
            context,
            at,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or
                DateUtils.FORMAT_ABBREV_WEEKDAY,
        )
    }
}
