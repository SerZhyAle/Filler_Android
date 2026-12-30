package com.sza.filler.ui.filler

import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.core.util.AppDateTimeFormatter
import com.sza.filler.data.filler.ManualRunHistoryStore
import com.sza.filler.data.filler.ManualRunOutcome
import com.sza.filler.data.filler.ManualRunRecord
import com.sza.filler.databinding.DialogFillerRunHistoryBinding
import com.sza.filler.databinding.ItemFillerRunHistoryBinding
import com.sza.filler.ui.common.placeLabel
import com.sza.filler.util.showBoundTo
import kotlinx.coroutines.launch

// New in this app (FILLER-0114, refined in FILLER-0226), no counterpart in FastMediaSorter's Filler.
// Renders structured manual-run rows (bold date/outcome header, place line, secondary stats line) and asks for
// destructive confirmation before erasing recorded runs.

internal data class FillerRunHistoryRow(
    val startedAt: Long,
    val header: String,
    val place: String,
    val stats: String,
)

/** Opens the Run history dialog of the main screen: the last manual fills, with a confirmed destructive Clear action. */
class FillerRunHistoryDialogManager(
    private val host: ComponentActivity,
    private val store: ManualRunHistoryStore,
) {
    fun show() {
        host.lifecycleScope.launch {
            val records = store.records()
            val body = DialogFillerRunHistoryBinding.inflate(LayoutInflater.from(host))
            val adapter = FillerRunHistoryAdapter()
            body.tvManualHistoryEmpty.isVisible = records.isEmpty()
            body.rvManualHistory.isVisible = records.isNotEmpty()
            body.rvManualHistory.layoutManager = LinearLayoutManager(host)
            body.rvManualHistory.adapter = adapter
            adapter.submitList(records.map(::toRow))
            // help-surface: FillerRunHistoryDialog
            MaterialAlertDialogBuilder(host, R.style.ThemeOverlay_Filler_MaterialAlertDialog_NeutralDestructive)
                .setTitle(R.string.filler_history)
                .setView(body.root)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.filler_history_clear, null)
                .showBoundTo(host)
                ?.let { dialog ->
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.let { clearButton ->
                        clearButton.isVisible = records.isNotEmpty()
                        clearButton.setOnClickListener { confirmClear(dialog, body, adapter) }
                    }
                }
        }
    }

    private fun confirmClear(
        historyDialog: AlertDialog,
        body: DialogFillerRunHistoryBinding,
        adapter: FillerRunHistoryAdapter,
    ) {
        // help-surface: FillerClearHistoryDialog
        MaterialAlertDialogBuilder(host, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Destructive)
            .setTitle(R.string.filler_history_clear_title)
            .setMessage(R.string.filler_history_clear_message)
            .setPositiveButton(R.string.filler_history_clear) { _, _ ->
                host.lifecycleScope.launch {
                    store.clear()
                    if (historyDialog.isShowing) {
                        adapter.submitList(emptyList())
                        body.tvManualHistoryEmpty.isVisible = true
                        body.rvManualHistory.isVisible = false
                        historyDialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isVisible = false
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .showBoundTo(host)
    }

    internal fun toRow(record: ManualRunRecord): FillerRunHistoryRow {
        val whenText = AppDateTimeFormatter.formatDateTimeWithWeekday(host, record.startedAt)
        val speed = record.averageBytesPerSecond?.let {
            host.getString(R.string.filler_speed_value, formatNonBreakingFileSize(Formatter.formatShortFileSize(host, it)))
        } ?: host.getString(R.string.filler_speed_none)
        val header = host.getString(R.string.filler_history_head, whenText, host.getString(outcomeLabel(record.outcome)))
        val place = host.placeLabel(record.folderName, record.volumeName)
        val stats = host.getString(
            R.string.filler_run_stats,
            formatNonBreakingFileSize(Formatter.formatShortFileSize(host, record.writtenBytes)),
            DateUtils.formatElapsedTime((record.durationMillis + HALF_SECOND_MILLIS) / MILLIS_PER_SECOND),
            speed,
        )
        return FillerRunHistoryRow(record.startedAt, header, place, stats)
    }

    @StringRes
    private fun outcomeLabel(outcome: ManualRunOutcome): Int = when (outcome) {
        ManualRunOutcome.DONE -> R.string.filler_history_outcome_done
        ManualRunOutcome.STOPPED -> R.string.filler_history_outcome_stopped
        ManualRunOutcome.FAILED -> R.string.filler_history_outcome_failed
        ManualRunOutcome.CLEANUP_PENDING -> R.string.filler_history_outcome_cleanup
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000L
        const val HALF_SECOND_MILLIS = 500L
    }
}

private class FillerRunHistoryAdapter :
    ListAdapter<FillerRunHistoryRow, FillerRunHistoryAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemFillerRunHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ViewHolder(private val binding: ItemFillerRunHistoryBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: FillerRunHistoryRow) {
            binding.tvManualHistoryHeader.text = row.header
            binding.tvManualHistoryPlace.text = row.place
            binding.tvManualHistoryStats.text = row.stats
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<FillerRunHistoryRow>() {
        override fun areItemsTheSame(old: FillerRunHistoryRow, new: FillerRunHistoryRow): Boolean =
            old.startedAt == new.startedAt

        override fun areContentsTheSame(old: FillerRunHistoryRow, new: FillerRunHistoryRow): Boolean = old == new
    }
}
