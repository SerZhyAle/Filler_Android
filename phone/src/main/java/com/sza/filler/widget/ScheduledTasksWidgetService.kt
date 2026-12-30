package com.sza.filler.widget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.content.ContextCompat
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.AppDateTimeFormatter
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleData
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.withResolvedPlaces
import com.sza.filler.ui.common.widgetPlaceTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

// Ported from FastMediaSorter (widget/ScheduledTasksWidgetService.kt, S0353, S2795; FILLER-0086).
// Deliberate differences:
// - reads FillerApplication.schedules (FillScheduleStore) instead of Hilt ScheduledOperationRepository;
// - shows schedule folder name (falling back to volume name) because Filler has only fill operations;
// - formats next-run date+time per refresh using LocaleHelper.localizedContext and AppDateTimeFormatter;
// - (FILLER-0232) dims rows and replaces the next-run timestamp with Paused while paused, and honours
//   EXTRA_MAX_ITEMS so compact widgets on API 24-30 never clip a partial row;
// - (FILLER-0234) uses concise widgetPlaceTitle ("App folder") and stacked 2-line secondary styling for next-run text.

internal const val MAX_UPCOMING_WIDGET_ITEMS = 3
internal const val EXTRA_MAX_ITEMS = "com.sza.filler.extra.WIDGET_MAX_ITEMS"

internal data class UpcomingWidgetRow(
    val title: String,
    val nextRunAt: Long,
)

internal fun selectUpcomingSchedules(
    data: FillScheduleData,
    now: Long,
    limit: Int = MAX_UPCOMING_WIDGET_ITEMS,
    titleOf: (FillSchedule) -> String = { it.folderName.ifBlank { it.volumeName } },
): List<UpcomingWidgetRow> {
    if (!data.masterEnabled || limit <= 0) return emptyList()
    return data.schedules
        .asSequence()
        .filter { it.enabled }
        .map { schedule ->
            val nextAt = schedule.nextRunAt ?: FillScheduleSlots.computeNextRunAt(
                schedule.startTimeHour,
                schedule.startTimeMinute,
                schedule.intervalHours,
                schedule.intervalMinutes,
                now,
            )
            UpcomingWidgetRow(
                title = titleOf(schedule),
                nextRunAt = nextAt,
            )
        }
        .sortedBy { it.nextRunAt }
        .take(limit)
        .toList()
}

internal fun formatUpcomingRowNextText(
    localizedContext: Context,
    nextRunAt: Long,
    paused: Boolean,
): String {
    if (paused) {
        return localizedContext.getString(R.string.schedule_item_paused)
    }
    val formattedNext = AppDateTimeFormatter.formatShortDateTime(localizedContext, nextRunAt)
    return localizedContext.getString(R.string.widget_scheduled_next_run, formattedNext)
}

internal fun buildUpcomingItemRemoteViews(
    context: Context,
    title: String,
    nextRunText: String,
    paused: Boolean,
): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_scheduled_tasks_item)
    val titleColor = ContextCompat.getColor(
        context,
        if (paused) R.color.widget_paused_text else R.color.white,
    )
    val nextColor = ContextCompat.getColor(
        context,
        if (paused) R.color.widget_paused_text else R.color.widget_secondary_text,
    )
    views.setTextViewText(R.id.widget_scheduled_item_type, title)
    views.setTextColor(R.id.widget_scheduled_item_type, titleColor)
    views.setTextViewText(R.id.widget_scheduled_item_next, nextRunText)
    views.setTextColor(R.id.widget_scheduled_item_next, nextColor)
    views.setOnClickFillInIntent(R.id.widget_scheduled_item_root, Intent())
    return views
}

/** Service providing data for the Scheduled Tasks widget upcoming list on API 24-30 (S0353). */
class ScheduledTasksWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val maxItems = intent.getIntExtra(EXTRA_MAX_ITEMS, MAX_UPCOMING_WIDGET_ITEMS)
            .coerceIn(0, MAX_UPCOMING_WIDGET_ITEMS)
        return ScheduledTasksRemoteViewsFactory(applicationContext, maxItems)
    }
}

class ScheduledTasksRemoteViewsFactory(
    private val context: Context,
    private val maxItems: Int = MAX_UPCOMING_WIDGET_ITEMS,
) : RemoteViewsService.RemoteViewsFactory {

    private data class UpcomingItem(
        val title: String,
        val nextRunText: String,
        val paused: Boolean,
    )

    private var items = listOf<UpcomingItem>()

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        loadUpcoming()
    }

    private fun loadUpcoming() {
        try {
            val app = context.applicationContext as? FillerApplication
            if (app == null) {
                items = emptyList()
                return
            }
            // S2795: re-resolved on every refresh so in-app language and clock formatting changes apply at once.
            val localizedContext = LocaleHelper.localizedContext(context, LocaleHelper.getLanguage(context))
            val snapshot = runBlocking(Dispatchers.IO) {
                app.schedules.snapshot().withResolvedPlaces(app.storage::place)
            }
            val upcoming = selectUpcomingSchedules(snapshot, System.currentTimeMillis(), limit = maxItems) {
                localizedContext.widgetPlaceTitle(it.folderName, it.volumeName)
            }
            items = upcoming.map { row ->
                UpcomingItem(
                    title = row.title,
                    nextRunText = formatUpcomingRowNextText(localizedContext, row.nextRunAt, snapshot.paused),
                    paused = snapshot.paused,
                )
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "Failed to load upcoming scheduled fills for widget", e)
            items = emptyList()
        }
    }

    override fun onDestroy() {
        items = emptyList()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews {
        if (position >= items.size) {
            return RemoteViews(context.packageName, R.layout.widget_scheduled_tasks_item)
        }
        val item = items[position]
        return buildUpcomingItemRemoteViews(
            context = context,
            title = item.title,
            nextRunText = item.nextRunText,
            paused = item.paused,
        )
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = true

    private companion object {
        const val TAG = "ScheduledWidgetSvc"
    }
}
