package com.sza.filler.ui.schedule

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sza.filler.databinding.ItemScheduledRunHistoryBinding

// Ported from FastMediaSorter (ui/scheduledops/ScheduledRunHistoryAdapter.kt, S4478; FILLER-0085).

/**
 * One displayed run of a schedule.
 *
 * @property startedAt the run's start in epoch milliseconds, identifying the row.
 * @property headline time, outcome and plain-language summary in the interface language.
 * @property details the technical text behind the "Details" button, or null when absent.
 */
data class ScheduledRunHistoryRow(
    val startedAt: Long,
    val headline: String,
    val details: String?,
)

/** Lists a schedule's recorded runs, one row each, with a "Details" button when technical details exist. */
class ScheduledRunHistoryAdapter(
    private val onDetails: (String) -> Unit,
) : ListAdapter<ScheduledRunHistoryRow, ScheduledRunHistoryAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemScheduledRunHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val b: ItemScheduledRunHistoryBinding) : RecyclerView.ViewHolder(b.root) {

        fun bind(row: ScheduledRunHistoryRow) {
            b.tvRunHeadline.text = row.headline
            val details = row.details
            b.btnRunDetails.isVisible = details != null
            b.btnRunDetails.setOnClickListener { details?.let(onDetails) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ScheduledRunHistoryRow>() {
        override fun areItemsTheSame(old: ScheduledRunHistoryRow, new: ScheduledRunHistoryRow) =
            old.startedAt == new.startedAt

        override fun areContentsTheSame(old: ScheduledRunHistoryRow, new: ScheduledRunHistoryRow) = old == new
    }
}
