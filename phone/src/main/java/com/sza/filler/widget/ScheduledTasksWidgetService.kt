package com.sza.filler.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.data.schedule.FillScheduleData
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.withResolvedPlaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

// Ported from FastMediaSorter (widget/ScheduledTasksWidgetService.kt, S0353, S2795; FILLER-0086).
// Deliberate differences:
// - reads FillerApplication.schedules (FillScheduleStore) instead of Hilt ScheduledOperationRepository;
// - shows schedule folder name (falling back to volume name) because Filler has only fill operations;
// - formats next-run date+time per refresh using LocaleHelper.localizedContext and DateUtils.formatDateTime.

internal const val MAX_UPCOMING_WIDGET_ITEMS = 3

internal data class UpcomingWidgetRow(
    val title: String,
    val nextRunAt: Long,
)

internal fun selectUpcomingSchedules(
    data: FillScheduleData,
    now: Long,
    limit: Int = MAX_UPCOMING_WIDGET_ITEMS,
): List<UpcomingWidgetRow> {
    if (!data.masterEnabled) return emptyList()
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
                title = schedule.folderName.ifBlank { schedule.volumeName },
                nextRunAt = nextAt,
            )
        }
        .sortedBy { it.nextRunAt }
        .take(limit)
        .toList()
}

/** Service providing data for the Scheduled Tasks widget upcoming list (S0353). */
class ScheduledTasksWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ScheduledTasksRemoteViewsFactory(applicationContext)
}

class ScheduledTasksRemoteViewsFactory(
    private val context: Context,
) : RemoteViewsService.RemoteViewsFactory {

    private data class UpcomingItem(
        val title: String,
        val nextRunText: String,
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
            val upcoming = selectUpcomingSchedules(snapshot, System.currentTimeMillis())
            items = upcoming.map { row ->
                val formattedNext = DateUtils.formatDateTime(
                    localizedContext,
                    row.nextRunAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
                )
                UpcomingItem(
                    title = row.title,
                    nextRunText = localizedContext.getString(R.string.widget_scheduled_next_run, formattedNext),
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
        val views = RemoteViews(context.packageName, R.layout.widget_scheduled_tasks_item)
        if (position >= items.size) return views
        val item = items[position]
        views.setTextViewText(R.id.widget_scheduled_item_type, item.title)
        views.setTextViewText(R.id.widget_scheduled_item_next, item.nextRunText)
        views.setOnClickFillInIntent(R.id.widget_scheduled_item_root, Intent())
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = true

    private companion object {
        const val TAG = "ScheduledWidgetSvc"
    }
}
