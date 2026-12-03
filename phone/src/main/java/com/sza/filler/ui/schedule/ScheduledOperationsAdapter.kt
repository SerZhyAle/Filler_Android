package com.sza.filler.ui.schedule

import android.content.Context
import android.content.res.ColorStateList
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.sza.filler.R
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.databinding.ItemFillScheduleBinding
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import java.util.Locale

// Ported from FastMediaSorter (ui/scheduledops/ScheduledOperationsAdapter.kt, S0536, S4075, S4479; FILLER-0085).

/**
 * RecyclerView [ListAdapter] for saved scheduled fills with DiffUtil updates, Space-key switch parity,
 * interactive 48 dp skip/error badge (`S4479`), dedicated `tvLastSuccess` (`S4075`), and per-card actions.
 */
class ScheduledOperationsAdapter(
    private val onToggle: (FillSchedule) -> Unit,
    private val onEdit: (FillSchedule) -> Unit,
    private val onDelete: (FillSchedule) -> Unit,
    private val onRunNow: (FillSchedule) -> Unit,
    private val onHistory: (FillSchedule) -> Unit,
    private val onRunStatus: (FillSchedule) -> Unit,
) : ListAdapter<FillSchedule, ScheduledOperationsAdapter.ViewHolder>(DiffCallback) {

    var globallyPaused: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyItemRangeChanged(0, itemCount)
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemFillScheduleBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val b: ItemFillScheduleBinding) : RecyclerView.ViewHolder(b.root) {

        fun bind(schedule: FillSchedule) {
            val ctx = b.root.context

            // Detach before isChecked: a recycled holder still carries the previous item's listener.
            b.switchEnabled.setOnCheckedChangeListener(null)
            b.switchEnabled.isChecked = schedule.enabled
            b.switchEnabled.setOnCheckedChangeListener { _, _ -> onToggle(schedule) }
            b.switchEnabled.setOnKeyListener { view, keyCode, event ->
                if (keyCode != KeyEvent.KEYCODE_SPACE) {
                    false
                } else {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) view.performClick()
                    true
                }
            }

            b.ivOpTypeIcon.setImageResource(R.drawable.ic_storage)
            b.tvSourceName.text = ctx.getString(R.string.filler_location, schedule.folderName, schedule.volumeName)

            bindRunStatus(schedule)

            val hh = String.format(Locale.US, "%02d", schedule.startTimeHour)
            val mm = String.format(Locale.US, "%02d", schedule.startTimeMinute)
            val intervalStr = buildIntervalString(ctx, schedule.intervalHours, schedule.intervalMinutes)
            val baseSummary = ctx.getString(R.string.scheduled_op_schedule_summary, "$hh:$mm", intervalStr)
            b.tvScheduleInfo.text = if (globallyPaused && schedule.enabled) {
                "$baseSummary · ${ctx.getString(R.string.schedule_item_paused)}"
            } else {
                baseSummary
            }

            val customReserve = schedule.reserveBytes != FILLER_RESERVE_BYTES
            b.tvReserveBadge.isVisible = customReserve
            if (customReserve) {
                b.tvReserveBadge.text = ctx.getString(
                    R.string.scheduled_op_reserve_badge,
                    Formatter.formatShortFileSize(ctx, schedule.reserveBytes),
                )
            }

            b.tvLastSuccess.text = schedule.lastSuccessfulMarkerAt?.let { at ->
                val formatted = DateUtils.formatDateTime(
                    ctx,
                    at,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or
                        DateUtils.FORMAT_ABBREV_WEEKDAY,
                )
                ctx.getString(R.string.scheduled_op_last_success, formatted)
            } ?: ctx.getString(R.string.scheduled_op_last_success_never)

            b.btnHistory.setOnClickListener { onHistory(schedule) }
            b.btnRunNow.setOnClickListener { onRunNow(schedule) }
            b.btnEdit.setOnClickListener { onEdit(schedule) }
            b.btnDelete.setOnClickListener { onDelete(schedule) }
        }

        private fun bindRunStatus(schedule: FillSchedule) {
            val badge = b.btnRunStatus
            val skipped = ScheduledRunStatus.isSkipped(schedule.lastRunStatus)
            badge.isVisible = ScheduledRunStatus.needsAttention(schedule.lastRunStatus)
            badge.setImageResource(if (skipped) R.drawable.ic_app_info else R.drawable.ic_error_outline)
            val tintAttr = if (skipped) {
                com.google.android.material.R.attr.colorOnSurfaceVariant
            } else {
                androidx.appcompat.R.attr.colorError
            }
            ImageViewCompat.setImageTintList(badge, ColorStateList.valueOf(MaterialColors.getColor(badge, tintAttr)))
            badge.contentDescription = badge.context.getString(
                if (skipped) R.string.scheduled_op_badge_skipped else R.string.scheduled_op_badge_error,
            )
            badge.setOnClickListener { onRunStatus(schedule) }
            badge.setOnLongClickListener {
                onRunStatus(schedule)
                true
            }
        }

        private fun buildIntervalString(ctx: Context, hours: Int, minutes: Int): String = when {
            hours > 0 && minutes > 0 -> ctx.getString(R.string.scheduled_op_interval_hm, hours, minutes)
            hours > 0 -> ctx.getString(R.string.scheduled_op_interval_h, hours)
            else -> ctx.getString(R.string.scheduled_op_interval_m, minutes)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<FillSchedule>() {
        override fun areItemsTheSame(oldItem: FillSchedule, newItem: FillSchedule) = oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: FillSchedule, newItem: FillSchedule) = oldItem == newItem
    }
}
