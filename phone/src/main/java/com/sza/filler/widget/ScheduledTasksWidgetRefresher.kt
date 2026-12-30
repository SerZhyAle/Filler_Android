package com.sza.filler.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.sza.filler.FillerApplication
import com.sza.filler.core.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Ported from FastMediaSorter (widget/ScheduledTasksWidgetRefresher.kt, S0353, S0870; FILLER-0086).
// Deliberate differences:
// - adds refreshAsync() for synchronous language-switch callers on applicationScope; logs via AppLog;
// - (FILLER-0232) skips a duplicate notifyAppWidgetViewDataChanged() because updateAppWidget() handles
//   synchronous RemoteCollectionItems on API 31+ and notifies once on API 24-30.

/**
 * Pushes an immediate refresh to every placed Scheduled Tasks widget instance (S0353).
 * Called after schedule changes, completed/cancelled worker runs, boot re-queue, and interface language changes.
 * No-op when no widget is placed.
 */
object ScheduledTasksWidgetRefresher {
    private const val TAG = "ScheduledWidgetRefresh"

    // S0870: updateAppWidget() reads FillScheduleStore synchronously; force IO instead of trusting callers.
    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        try {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, ScheduledTasksWidgetProvider::class.java),
            )
            if (ids.isEmpty()) return@withContext
            for (id in ids) {
                ScheduledTasksWidgetProvider.updateAppWidget(context, manager, id)
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "ScheduledTasksWidgetRefresher: refresh failed", e)
        }
    }

    fun refreshAsync(context: Context) {
        val app = context.applicationContext as? FillerApplication ?: return
        app.applicationScope.launch(Dispatchers.IO) {
            refresh(app)
        }
    }
}
