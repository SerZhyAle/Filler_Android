package com.sza.filler.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.AppDateTimeFormatter
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.data.schedule.FillScheduleData
import com.sza.filler.data.schedule.ScheduledRunStatus
import com.sza.filler.data.schedule.withResolvedPlaces
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.ui.common.widgetPlaceTitle
import com.sza.filler.ui.schedule.ScheduleActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.math.ceil

// Ported from FastMediaSorter (widget/ScheduledTasksWidgetProvider.kt, S0353, S0727, S2795, S3365; FILLER-0086).
// Deliberate differences:
// - reads FillerApplication.schedules (FillScheduleStore) and FillerApplication.scheduler (FillScheduler) instead of
//   Hilt/Room/DataStore entry points;
// - logs via AppLog instead of Timber and uses Filler's com.sza.filler.action.* broadcast actions;
// - resolves LocaleHelper.localizedContext and AppDateTimeFormatter fresh on every refresh (S2795) and opens
//   ScheduleActivity on status/empty/row taps (S3365);
// - (FILLER-0168) Run All and Pause/Resume are icon buttons in the header row, so a 2x1 widget clips no control;
// - (FILLER-0232) manages list vs empty visibility explicitly without setEmptyView and pushes synchronous
//   RemoteCollectionItems inside responsive SizeF RemoteViews on API 31+ (with onAppWidgetOptionsChanged +
//   EXTRA_MAX_ITEMS on API 24-30), adds distinct Run All vs Resume All icons, dims inactive actions, and shows
//   paused header/row styling;
// - (FILLER-0233) maps all ScheduledFillOutcome values (OK, SKIPPED, STOPPED, ERROR) plus active running state
//   from BackgroundOperationTrackManager, dims Run All while running, and skips Run All while a fill is active;
// - (FILLER-0234) adds subtle Filler branding, dedicated compact 2x1 layout vs comfortable padded normal layout,
//   localized "No runs yet" copy, outcome-colored status icons, concise "App folder" row titles, and 2-line row height tiers;
// - (FILLER-0275) scales height breakpoints with fontScale, routes narrow (< 220dp) list-less widgets to the icon-free
//   compact layout with optional status row, hides the brand caption on header-only 2x1 rows at fontScale >= 1.5x,
//   and treats zero active schedules as neutral (not paused) even when raw persisted paused flag is true.

internal data class WidgetStatusSummary(
    val activeCount: Int,
    val lastRunAt: Long?,
    val lastRunOutcome: ScheduledFillOutcome?,
    val paused: Boolean,
    val running: Boolean = false,
) {
    val isEffectivelyPaused: Boolean get() = paused && activeCount > 0
    val lastRunOk: Boolean get() = lastRunOutcome == ScheduledFillOutcome.OK
    val lastRunSkipped: Boolean get() = lastRunOutcome == ScheduledFillOutcome.SKIPPED
    val lastRunStopped: Boolean get() = lastRunOutcome == ScheduledFillOutcome.STOPPED
}

internal data class WidgetSizeTier(
    val minHeightDp: Int,
    val showLastStatus: Boolean,
    val showListArea: Boolean,
    val maxUpcomingRows: Int,
)

internal enum class WidgetLastStatusTone {
    NONE,
    RUNNING,
    OK,
    WARNING,
    ERROR,
}

internal fun resolveWidgetLastStatusTone(summary: WidgetStatusSummary): WidgetLastStatusTone = when {
    summary.running -> WidgetLastStatusTone.RUNNING
    summary.lastRunAt == null -> WidgetLastStatusTone.NONE
    summary.lastRunOutcome == ScheduledFillOutcome.OK -> WidgetLastStatusTone.OK
    summary.lastRunOutcome == ScheduledFillOutcome.SKIPPED ||
        summary.lastRunOutcome == ScheduledFillOutcome.STOPPED -> WidgetLastStatusTone.WARNING
    else -> WidgetLastStatusTone.ERROR
}

internal const val WIDGET_ACTION_ALPHA_ENABLED = 255
internal const val WIDGET_ACTION_ALPHA_DISABLED = 96

internal const val NARROW_WIDGET_MAX_WIDTH_DP = 220
internal const val COMPACT_HIDE_BRAND_FONT_SCALE = 1.5f
private const val RESPONSIVE_NARROW_WIDTH_DP = 40f
private const val RESPONSIVE_WIDE_WIDTH_DP = 220f

internal fun isNarrowWidgetWidth(widthDp: Int): Boolean =
    widthDp in 1 until NARROW_WIDGET_MAX_WIDTH_DP

internal fun useCompactWidgetLayout(tier: WidgetSizeTier, narrowWidth: Boolean): Boolean =
    !tier.showListArea && (!tier.showLastStatus || narrowWidth)

// Height breakpoints derived from 8dp top/bottom padding (16dp) + comfortable header (44dp) + status (~22dp) +
// 8dp list gap + ~45dp per 2-line stacked upcoming row + 4dp divider:
// - 40dp (2x1): compact header-only layout (widget_scheduled_tasks_compact)
// - 84dp (3x1 ~103dp): header + last status, no list rows (82dp total, zero clipped row sliver)
// - 136dp (compact 3x2): 1 full 2-line row (135dp total)
// - 184dp (Pixel 9 3x2 ~223dp): 2 full 2-line rows (184dp total)
// - 232dp (4x3 ~330dp): all 3 rows (233dp total)
internal val WIDGET_SIZE_TIERS = listOf(
    WidgetSizeTier(minHeightDp = 40, showLastStatus = false, showListArea = false, maxUpcomingRows = 0),
    WidgetSizeTier(minHeightDp = 84, showLastStatus = true, showListArea = false, maxUpcomingRows = 0),
    WidgetSizeTier(minHeightDp = 136, showLastStatus = true, showListArea = true, maxUpcomingRows = 1),
    WidgetSizeTier(minHeightDp = 184, showLastStatus = true, showListArea = true, maxUpcomingRows = 2),
    WidgetSizeTier(
        minHeightDp = 232,
        showLastStatus = true,
        showListArea = true,
        maxUpcomingRows = MAX_UPCOMING_WIDGET_ITEMS,
    ),
)

internal fun widgetSizeTiersForFontScale(fontScale: Float): List<WidgetSizeTier> {
    val scale = fontScale.coerceIn(1.0f, 2.5f)
    if (scale <= 1.0f) return WIDGET_SIZE_TIERS
    val headerDp = maxOf(44, 13 + ceil(18f * scale).toInt())
    val statusDp = 4 + ceil(16f * scale).toInt()
    val statusOnlyMin = 16 + headerDp + statusDp + 4
    val rowDp = 14 + ceil(34f * scale).toInt()
    val oneRowMin = statusOnlyMin + 8 + rowDp
    val twoRowsMin = oneRowMin + 4 + rowDp
    val threeRowsMin = twoRowsMin + 4 + rowDp
    return listOf(
        WidgetSizeTier(minHeightDp = 40, showLastStatus = false, showListArea = false, maxUpcomingRows = 0),
        WidgetSizeTier(minHeightDp = statusOnlyMin, showLastStatus = true, showListArea = false, maxUpcomingRows = 0),
        WidgetSizeTier(minHeightDp = oneRowMin, showLastStatus = true, showListArea = true, maxUpcomingRows = 1),
        WidgetSizeTier(minHeightDp = twoRowsMin, showLastStatus = true, showListArea = true, maxUpcomingRows = 2),
        WidgetSizeTier(
            minHeightDp = threeRowsMin,
            showLastStatus = true,
            showListArea = true,
            maxUpcomingRows = MAX_UPCOMING_WIDGET_ITEMS,
        ),
    )
}

internal fun resolveWidgetSizeTier(heightDp: Int, fontScale: Float = 1.0f): WidgetSizeTier {
    val tiers = widgetSizeTiersForFontScale(fontScale)
    if (heightDp <= 0) return tiers.last()
    return tiers.lastOrNull { heightDp >= it.minHeightDp } ?: tiers.first()
}

internal fun summarizeWidgetStatus(
    data: FillScheduleData,
    isRunning: Boolean = false,
): WidgetStatusSummary {
    val activeCount = if (data.masterEnabled) data.schedules.count { it.enabled } else 0
    val latest = data.schedules.filter { it.lastRunAt != null }.maxByOrNull { it.lastRunAt!! }
    return WidgetStatusSummary(
        activeCount = activeCount,
        lastRunAt = latest?.lastRunAt,
        lastRunOutcome = latest?.let { ScheduledRunStatus.outcomeOf(it.lastRunStatus) },
        paused = data.paused && activeCount > 0,
        running = isRunning,
    )
}

internal fun formatWidgetLastStatus(
    summary: WidgetStatusSummary,
    formatTime: (Long) -> String,
    runningLabel: String,
    formatOk: (String) -> String,
    formatSkipped: (String) -> String,
    formatStopped: (String) -> String,
    formatError: (String) -> String,
    emptyLabel: String = "No runs yet",
): String {
    if (summary.running) return runningLabel
    val lastAt = summary.lastRunAt ?: return emptyLabel
    val formattedTime = formatTime(lastAt)
    return when (summary.lastRunOutcome) {
        ScheduledFillOutcome.OK -> formatOk(formattedTime)
        ScheduledFillOutcome.SKIPPED -> formatSkipped(formattedTime)
        ScheduledFillOutcome.STOPPED -> formatStopped(formattedTime)
        ScheduledFillOutcome.ERROR,
        null -> formatError(formattedTime)
    }
}

internal fun formatWidgetHeaderCount(
    summary: WidgetStatusSummary,
    formatActive: (Int) -> String,
    formatPausedCount: (Int) -> String,
): String = if (summary.isEffectivelyPaused) {
    formatPausedCount(summary.activeCount)
} else {
    formatActive(summary.activeCount)
}

internal fun isWidgetRunAllEnabled(summary: WidgetStatusSummary): Boolean =
    summary.activeCount > 0 && !summary.paused && !summary.running

internal fun isWidgetPauseToggleEnabled(summary: WidgetStatusSummary): Boolean =
    summary.activeCount > 0

/**
 * Home-screen AppWidget provider for Scheduled Fills (S0353).
 * Renders the active/paused schedule count and last-run status, exposes Run All / Pause-Resume controls,
 * and hosts the resizable upcoming-schedules list.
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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val pendingResult = goAsync()
        val scope = (context.applicationContext as? FillerApplication)?.applicationScope
            ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch(Dispatchers.IO) {
            try {
                updateAppWidget(context, appWidgetManager, appWidgetId)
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
                        val alreadyRunning = app.backgroundOperationTrackManager.workState.value.isActive
                        if (snapshot.masterEnabled && !snapshot.paused && !alreadyRunning) {
                            val count = app.scheduler.runAllNow(snapshot.schedules)
                            AppLog.i(TAG, "Run All action handled (queued=$count)")
                        } else {
                            AppLog.i(
                                TAG,
                                "Run All action skipped (masterEnabled=${snapshot.masterEnabled}, paused=${snapshot.paused}, running=$alreadyRunning)",
                            )
                        }
                    }
                    ACTION_TOGGLE_PAUSE -> {
                        val snapshot = app.schedules.snapshot()
                        if (snapshot.paused) {
                            app.schedules.setPaused(false)
                            if (snapshot.masterEnabled && snapshot.schedules.any { it.enabled }) {
                                app.scheduler.queueAll(snapshot.schedules)
                            }
                            AppLog.i(TAG, "Resume All action handled")
                        } else if (snapshot.masterEnabled && snapshot.schedules.any { it.enabled }) {
                            app.schedules.setPaused(true)
                            app.scheduler.cancelAll(snapshot.schedules)
                            AppLog.i(TAG, "Pause All action handled")
                        } else {
                            AppLog.i(TAG, "Pause All action skipped (no active schedules)")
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
            val app = context.applicationContext as? FillerApplication
            val snapshot = try {
                if (app != null) {
                    runBlocking(Dispatchers.IO) {
                        app.schedules.snapshot().withResolvedPlaces(app.storage::place)
                    }
                } else {
                    FillScheduleData()
                }
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to read schedule state for widget", e)
                FillScheduleData()
            }

            val isRunning = app?.backgroundOperationTrackManager?.workState?.value?.isActive == true
            val summary = summarizeWidgetStatus(snapshot, isRunning = isRunning)
            val allUpcoming = selectUpcomingSchedules(snapshot, System.currentTimeMillis()) {
                localizedContext.widgetPlaceTitle(it.folderName, it.volumeName)
            }

            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val runAllIntent = Intent(context, ScheduledTasksWidgetProvider::class.java)
                .setAction(ACTION_RUN_ALL)
            val runAllPending = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 1,
                runAllIntent,
                flags,
            )

            val togglePauseIntent = Intent(context, ScheduledTasksWidgetProvider::class.java)
                .setAction(ACTION_TOGGLE_PAUSE)
            val togglePausePending = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 2,
                togglePauseIntent,
                flags,
            )

            // S3365: status-area and empty-view taps open ScheduleActivity.
            val scheduleIntent = Intent(context, ScheduleActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val schedulePending = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 3,
                scheduleIntent,
                flags,
            )

            // S3365: row clicks route to ScheduleActivity via template PendingIntent.
            val listTemplateIntent = Intent(context, ScheduleActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val listTemplatePending = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 4,
                listTemplateIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

            val fontScale = context.resources.configuration.fontScale
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val responsiveViews = buildResponsiveRemoteViews(
                    context = context,
                    localizedContext = localizedContext,
                    appWidgetId = appWidgetId,
                    summary = summary,
                    allUpcoming = allUpcoming,
                    fontScale = fontScale,
                    runAllPending = runAllPending,
                    togglePausePending = togglePausePending,
                    schedulePending = schedulePending,
                    listTemplatePending = listTemplatePending,
                )
                appWidgetManager.updateAppWidget(appWidgetId, responsiveViews)
            } else {
                val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                val minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                val narrowWidth = isNarrowWidgetWidth(minWidthDp)
                val tier = resolveWidgetSizeTier(minHeightDp, fontScale)
                val views = buildTierRemoteViews(
                    context = context,
                    localizedContext = localizedContext,
                    appWidgetId = appWidgetId,
                    tier = tier,
                    narrowWidth = narrowWidth,
                    fontScale = fontScale,
                    summary = summary,
                    allUpcoming = allUpcoming,
                    runAllPending = runAllPending,
                    togglePausePending = togglePausePending,
                    schedulePending = schedulePending,
                    listTemplatePending = listTemplatePending,
                )
                appWidgetManager.updateAppWidget(appWidgetId, views)
                @Suppress("DEPRECATION")
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_scheduled_list)
            }
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun buildResponsiveRemoteViews(
            context: Context,
            localizedContext: Context,
            appWidgetId: Int,
            summary: WidgetStatusSummary,
            allUpcoming: List<UpcomingWidgetRow>,
            fontScale: Float,
            runAllPending: PendingIntent,
            togglePausePending: PendingIntent,
            schedulePending: PendingIntent,
            listTemplatePending: PendingIntent,
        ): RemoteViews {
            val tiers = widgetSizeTiersForFontScale(fontScale)
            val widthBuckets = listOf(
                RESPONSIVE_NARROW_WIDTH_DP to true,
                RESPONSIVE_WIDE_WIDTH_DP to false,
            )
            val sizeMap = LinkedHashMap<SizeF, RemoteViews>(tiers.size * widthBuckets.size)
            for ((widthDp, narrowWidth) in widthBuckets) {
                for (tier in tiers) {
                    sizeMap[SizeF(widthDp, tier.minHeightDp.toFloat())] = buildTierRemoteViews(
                        context = context,
                        localizedContext = localizedContext,
                        appWidgetId = appWidgetId,
                        tier = tier,
                        narrowWidth = narrowWidth,
                        fontScale = fontScale,
                        summary = summary,
                        allUpcoming = allUpcoming,
                        runAllPending = runAllPending,
                        togglePausePending = togglePausePending,
                        schedulePending = schedulePending,
                        listTemplatePending = listTemplatePending,
                    )
                }
            }
            return RemoteViews(sizeMap)
        }

        private fun buildTierRemoteViews(
            context: Context,
            localizedContext: Context,
            appWidgetId: Int,
            tier: WidgetSizeTier,
            narrowWidth: Boolean,
            fontScale: Float,
            summary: WidgetStatusSummary,
            allUpcoming: List<UpcomingWidgetRow>,
            runAllPending: PendingIntent,
            togglePausePending: PendingIntent,
            schedulePending: PendingIntent,
            listTemplatePending: PendingIntent,
        ): RemoteViews {
            val useCompact = useCompactWidgetLayout(tier, narrowWidth)
            val layoutId = if (useCompact) {
                R.layout.widget_scheduled_tasks_compact
            } else {
                R.layout.widget_scheduled_tasks
            }
            val views = RemoteViews(context.packageName, layoutId)
            val effectivelyPaused = summary.isEffectivelyPaused

            val headerText = formatWidgetHeaderCount(
                summary = summary,
                formatActive = { count -> localizedContext.getString(R.string.widget_scheduled_active_count, count) },
                formatPausedCount = { count -> localizedContext.getString(R.string.widget_scheduled_paused_count, count) },
            )
            views.setTextViewText(R.id.widget_scheduled_active_count, headerText)
            views.setTextColor(
                R.id.widget_scheduled_active_count,
                ContextCompat.getColor(
                    context,
                    if (effectivelyPaused) R.color.widget_paused_accent else R.color.white,
                ),
            )

            if (useCompact) {
                views.setViewVisibility(
                    R.id.widget_scheduled_brand,
                    if (!tier.showLastStatus && fontScale >= COMPACT_HIDE_BRAND_FONT_SCALE) View.GONE else View.VISIBLE,
                )
            } else {
                views.setViewVisibility(
                    R.id.widget_scheduled_brand_icon,
                    if (narrowWidth) View.GONE else View.VISIBLE,
                )
            }

            val runAllLabel = localizedContext.getString(R.string.widget_scheduled_run_all)
            views.setImageViewResource(R.id.widget_scheduled_run_all, R.drawable.widget_ic_run_all)
            views.setContentDescription(R.id.widget_scheduled_run_all, runAllLabel)
            views.setInt(
                R.id.widget_scheduled_run_all,
                "setImageAlpha",
                if (isWidgetRunAllEnabled(summary)) WIDGET_ACTION_ALPHA_ENABLED else WIDGET_ACTION_ALPHA_DISABLED,
            )

            val pauseLabel = localizedContext.getString(
                if (effectivelyPaused) R.string.widget_scheduled_resume_all else R.string.widget_scheduled_pause_all,
            )
            views.setImageViewResource(
                R.id.widget_scheduled_toggle_pause,
                if (effectivelyPaused) R.drawable.widget_ic_run else R.drawable.widget_ic_pause,
            )
            views.setContentDescription(R.id.widget_scheduled_toggle_pause, pauseLabel)
            views.setInt(
                R.id.widget_scheduled_toggle_pause,
                "setImageAlpha",
                if (isWidgetPauseToggleEnabled(summary)) WIDGET_ACTION_ALPHA_ENABLED else WIDGET_ACTION_ALPHA_DISABLED,
            )

            views.setOnClickPendingIntent(R.id.widget_scheduled_run_all, runAllPending)
            views.setOnClickPendingIntent(R.id.widget_scheduled_toggle_pause, togglePausePending)
            views.setOnClickPendingIntent(R.id.widget_scheduled_header_info, schedulePending)
            views.setOnClickPendingIntent(R.id.widget_scheduled_active_count, schedulePending)

            views.setViewVisibility(
                R.id.widget_scheduled_last_status_row,
                if (tier.showLastStatus) View.VISIBLE else View.GONE,
            )
            if (tier.showLastStatus) {
                val statusText = formatWidgetLastStatus(
                    summary = summary,
                    formatTime = { at -> AppDateTimeFormatter.formatTime(localizedContext, at) },
                    runningLabel = localizedContext.getString(R.string.widget_scheduled_running),
                    formatOk = { time -> localizedContext.getString(R.string.widget_scheduled_last_ok, time) },
                    formatSkipped = { time -> localizedContext.getString(R.string.widget_scheduled_last_skipped, time) },
                    formatStopped = { time -> localizedContext.getString(R.string.widget_scheduled_last_stopped, time) },
                    formatError = { time -> localizedContext.getString(R.string.widget_scheduled_last_error, time) },
                    emptyLabel = localizedContext.getString(R.string.widget_scheduled_last_none),
                )
                views.setTextViewText(R.id.widget_scheduled_last_status, statusText)
                val statusTone = resolveWidgetLastStatusTone(summary)
                val statusColorRes = when (statusTone) {
                    WidgetLastStatusTone.NONE -> R.color.widget_secondary_text
                    WidgetLastStatusTone.RUNNING -> R.color.widget_status_running
                    WidgetLastStatusTone.OK -> R.color.widget_status_ok
                    WidgetLastStatusTone.WARNING -> R.color.widget_paused_accent
                    WidgetLastStatusTone.ERROR -> R.color.widget_status_error
                }
                views.setTextColor(
                    R.id.widget_scheduled_last_status,
                    ContextCompat.getColor(context, statusColorRes),
                )
                val statusIconRes = when (statusTone) {
                    WidgetLastStatusTone.NONE -> null
                    WidgetLastStatusTone.RUNNING -> R.drawable.widget_ic_status_running
                    WidgetLastStatusTone.OK -> R.drawable.widget_ic_status_ok
                    WidgetLastStatusTone.WARNING -> R.drawable.widget_ic_status_warning
                    WidgetLastStatusTone.ERROR -> R.drawable.widget_ic_status_error
                }
                if (statusIconRes != null) {
                    views.setImageViewResource(R.id.widget_scheduled_last_status_icon, statusIconRes)
                    views.setViewVisibility(R.id.widget_scheduled_last_status_icon, View.VISIBLE)
                } else {
                    views.setViewVisibility(R.id.widget_scheduled_last_status_icon, View.GONE)
                }

                views.setOnClickPendingIntent(R.id.widget_scheduled_last_status_row, schedulePending)
                views.setOnClickPendingIntent(R.id.widget_scheduled_last_status, schedulePending)
            }

            if (useCompact) return views

            views.setTextViewText(
                R.id.widget_scheduled_empty,
                localizedContext.getString(R.string.widget_scheduled_empty),
            )

            views.setOnClickPendingIntent(R.id.widget_scheduled_empty, schedulePending)

            val visibleRows = allUpcoming.take(tier.maxUpcomingRows)
            if (!tier.showListArea) {
                views.setViewVisibility(R.id.widget_scheduled_list, View.GONE)
                views.setViewVisibility(R.id.widget_scheduled_empty, View.GONE)
            } else if (visibleRows.isEmpty()) {
                views.setViewVisibility(R.id.widget_scheduled_list, View.GONE)
                views.setViewVisibility(R.id.widget_scheduled_empty, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_scheduled_list, View.VISIBLE)
                views.setViewVisibility(R.id.widget_scheduled_empty, View.GONE)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                bindCollectionItems(
                    context = context,
                    localizedContext = localizedContext,
                    views = views,
                    visibleRows = if (tier.showListArea) visibleRows else emptyList(),
                    paused = effectivelyPaused,
                    listTemplatePending = listTemplatePending,
                )
            } else if (tier.showListArea && visibleRows.isNotEmpty()) {
                val serviceIntent = Intent(context, ScheduledTasksWidgetService::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    .putExtra(EXTRA_MAX_ITEMS, tier.maxUpcomingRows)
                serviceIntent.data = Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME))
                @Suppress("DEPRECATION")
                views.setRemoteAdapter(R.id.widget_scheduled_list, serviceIntent)
                views.setPendingIntentTemplate(R.id.widget_scheduled_list, listTemplatePending)
            }

            return views
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun bindCollectionItems(
            context: Context,
            localizedContext: Context,
            views: RemoteViews,
            visibleRows: List<UpcomingWidgetRow>,
            paused: Boolean,
            listTemplatePending: PendingIntent,
        ) {
            val builder = RemoteViews.RemoteCollectionItems.Builder()
                .setHasStableIds(true)
                .setViewTypeCount(1)
            visibleRows.forEachIndexed { index, row ->
                val itemViews = buildUpcomingItemRemoteViews(
                    context = context,
                    title = row.title,
                    nextRunText = formatUpcomingRowNextText(localizedContext, row.nextRunAt, paused),
                    paused = paused,
                )
                builder.addItem(index.toLong(), itemViews)
            }
            views.setRemoteAdapter(R.id.widget_scheduled_list, builder.build())
            views.setPendingIntentTemplate(R.id.widget_scheduled_list, listTemplatePending)
        }
    }
}
