package com.sza.filler.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.RemoteViews
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.data.schedule.FillScheduleData
import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.ui.schedule.ScheduleActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

// Ported from FastMediaSorter (widget/ScheduledTasksWidgetProvider.kt, S0353, S0727, S2795, S3365; FILLER-0086).
// Deliberate differences:
// - reads FillerApplication.schedules (FillScheduleStore) and FillerApplication.scheduler (FillScheduler) instead of
//   Hilt/Room/DataStore entry points;
// - logs via AppLog instead of Timber and uses Filler's com.sza.filler.action.* broadcast actions;
// - resolves LocaleHelper.localizedContext and DateUtils.formatDateTime fresh on every refresh (S2795) and opens
//   ScheduleActivity on status/empty/row taps (S3365).

internal data class WidgetStatusSummary(
    val activeCount: Int,
    val lastRunAt: Long?,
    val lastRunOk: Boolean,
    val paused: Boolean,
)

internal fun summarizeWidgetStatus(data: FillScheduleData): WidgetStatusSummary {
    val activeCount = if (data.masterEnabled) data.schedules.count { it.enabled } else 0
    val latest = data.schedules.filter { it.lastRunAt != null }.maxByOrNull { it.lastRunAt!! }
    return WidgetStatusSummary(
        activeCount = activeCount,
        lastRunAt = latest?.lastRunAt,
        lastRunOk = latest?.lastRunStatus == ScheduledRunStatus.OK,
        paused = data.paused,
    )
}

/**
 * Home-screen AppWidget provider for Scheduled Fills (S0353).
 * Renders the active schedule count and last-run status, exposes Run All / Pause-Resume controls,
 * and hosts the resizable upcoming-schedules list served by [ScheduledTasksWidgetService].
 */
class ScheduledTasksWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // updateAppWidget reads the JSON schedule store off-thread via goAsync() so BroadcastReceiver main thread
        // never stalls (S0727).
        val pendingResult = goAsync()
        val scope = (context.applicationContext as? FillerApplication)?.applicationScope
            ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch(Dispatchers.IO) {
            try {
                for (appWidgetId in appWidgetIds) {
                    updateAppWidget(context, appWidgetManager, appWidgetId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action
        if (action != ACTION_RUN_ALL && action != ACTION_TOGGLE_PAUSE) return

        val pendingResult = goAsync()
        val scope = (context.applicationContext as? FillerApplication)?.applicationScope
            ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch(Dispatchers.IO) {
            try {
                val app = context.applicationContext as? FillerApplication ?: return@launch
                when (action) {
                    ACTION_RUN_ALL -> {
                        val snapshot = app.schedules.snapshot()
                        if (snapshot.masterEnabled && !snapshot.paused) {
                            val count = app.scheduler.runAllNow(snapshot.schedules)
                            AppLog.i(TAG, "Run All action handled (queued=$count)")
                        } else {
                            AppLog.i(TAG, "Run All action skipped (masterEnabled=${snapshot.masterEnabled}, paused=${snapshot.paused})")
                        }
                    }
                    ACTION_TOGGLE_PAUSE -> {
                        val snapshot = app.schedules.snapshot()
                        if (snapshot.paused) {
                            app.schedules.setPaused(false)
                            if (snapshot.masterEnabled) {
                                app.scheduler.queueAll(snapshot.schedules)
                            }
                            AppLog.i(TAG, "Resume All action handled")
                        } else {
                            app.schedules.setPaused(true)
                            app.scheduler.cancelAll(snapshot.schedules)
                            AppLog.i(TAG, "Pause All action handled")
                        }
                    }
                }
                ScheduledTasksWidgetRefresher.refresh(context)
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to handle widget action=$action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ScheduledWidget"
        const val ACTION_RUN_ALL = "com.sza.filler.action.SCHEDULED_RUN_ALL"
        const val ACTION_TOGGLE_PAUSE = "com.sza.filler.action.SCHEDULED_TOGGLE_PAUSE"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            // S2795: re-resolve the localized context on every refresh so in-app language changes apply immediately.
            val localizedContext = LocaleHelper.localizedContext(context, LocaleHelper.getLanguage(context))
            val views = RemoteViews(context.packageName, R.layout.widget_scheduled_tasks)

            val snapshot = try {
                val app = context.applicationContext as? FillerApplication
                if (app != null) {
                    runBlocking(Dispatchers.IO) { app.schedules.snapshot() }
                } else {
                    FillScheduleData()
                }
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to read schedule state for widget", e)
                FillScheduleData()
            }

            val summary = summarizeWidgetStatus(snapshot)

            views.setTextViewText(
                R.id.widget_scheduled_active_count,
                localizedContext.getString(R.string.widget_scheduled_active_count, summary.activeCount),
            )

            val lastAt = summary.lastRunAt
            if (lastAt != null) {
                val formattedTime = DateUtils.formatDateTime(localizedContext, lastAt, DateUtils.FORMAT_SHOW_TIME)
                val statusText = if (summary.lastRunOk) {
                    localizedContext.getString(R.string.widget_scheduled_last_ok, formattedTime)
                } else {
                    localizedContext.getString(R.string.widget_scheduled_last_error, formattedTime)
                }
                views.setTextViewText(R.id.widget_scheduled_last_status, statusText)
            } else {
                views.setTextViewText(R.id.widget_scheduled_last_status, "-")
            }

            val runAllLabel = localizedContext.getString(R.string.widget_scheduled_run_all)
            views.setTextViewText(R.id.widget_scheduled_run_all, runAllLabel)
            views.setContentDescription(R.id.widget_scheduled_run_all, runAllLabel)

            val pauseLabel = localizedContext.getString(
                if (summary.paused) R.string.widget_scheduled_resume_all else R.string.widget_scheduled_pause_all,
            )
            views.setTextViewText(R.id.widget_scheduled_toggle_pause, pauseLabel)
            views.setContentDescription(R.id.widget_scheduled_toggle_pause, pauseLabel)

            views.setTextViewText(
                R.id.widget_scheduled_empty,
                localizedContext.getString(R.string.widget_scheduled_empty),
            )

            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val runAllIntent = Intent(context, ScheduledTasksWidgetProvider::class.java)
                .setAction(ACTION_RUN_ALL)
            val runAllPending = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 1,
                runAllIntent,
                flags,
            )
            views.setOnClickPendingIntent(R.id.widget_scheduled_run_all, runAllPending)

            val togglePauseIntent = Intent(context, ScheduledTasksWidgetProvider::class.java)
                .setAction(ACTION_TOGGLE_PAUSE)
            val togglePausePending = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 2,
                togglePauseIntent,
                flags,
            )
            views.setOnClickPendingIntent(R.id.widget_scheduled_toggle_pause, togglePausePending)

            // S3365: status-area and empty-view taps open ScheduleActivity.
            val scheduleIntent = Intent(context, ScheduleActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val schedulePending = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 3,
                scheduleIntent,
                flags,
            )
            views.setOnClickPendingIntent(R.id.widget_scheduled_active_count, schedulePending)
            views.setOnClickPendingIntent(R.id.widget_scheduled_last_status, schedulePending)
            views.setOnClickPendingIntent(R.id.widget_scheduled_empty, schedulePending)

            val serviceIntent = Intent(context, ScheduledTasksWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            serviceIntent.data = Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_scheduled_list, serviceIntent)
            views.setEmptyView(R.id.widget_scheduled_list, R.id.widget_scheduled_empty)

            // S3365: row clicks route to ScheduleActivity via template PendingIntent.
            val listTemplateIntent = Intent(context, ScheduleActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val listTemplatePending = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 4,
                listTemplateIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setPendingIntentTemplate(R.id.widget_scheduled_list, listTemplatePending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
            @Suppress("DEPRECATION")
            appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_scheduled_list)
        }
    }
}
