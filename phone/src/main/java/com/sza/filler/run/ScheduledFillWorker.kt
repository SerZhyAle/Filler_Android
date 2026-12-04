package com.sza.filler.run

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.data.schedule.FillHistoryEntry
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.domain.filler.FillerProgressEstimator
import com.sza.filler.domain.filler.ScheduledFillOutcome
import com.sza.filler.domain.filler.ScheduledFillReason
import com.sza.filler.domain.filler.ScheduledFillResult
import com.sza.filler.ui.schedule.ScheduleActivity
import com.sza.filler.ui.schedule.ScheduledRunReasonText
import com.sza.filler.widget.ScheduledTasksWidgetRefresher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

// Ported in its run model from FastMediaSorter (worker/ScheduledOperationsWorker.kt and the
// FILL_FREE_SPACE branch of domain/usecase/ExecuteScheduledOperationUseCase.kt, S4211, S4522; S0025 / FILLER-0085):
// promotes itself to a dataSync foreground service where allowed and records a note if refused, runs the fill
// bounded by the schedule's configured reserve (no global daily cap), updates per-schedule lastRunAt / lastSuccessAt /
// lastRunStatus / nextRunAt atomically with the history entry, posts a localized error notification unless
// silentMode is set, and queues the next slot via FillScheduler.

/** One slot of one scheduled fill. */
class ScheduledFillWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as FillerApplication
        val id = inputData.getString(KEY_SCHEDULE) ?: return Result.success()
        val schedule = app.schedules.schedule(id)
        val manualTrigger = inputData.getBoolean(KEY_MANUAL_TRIGGER, false)
        // A deleted schedule cannot run; an unattended timer slot also stops if turned off, master-disabled,
        // globally paused, or superseded by an edit.
        if (schedule == null) return Result.success()
        if (!manualTrigger && (
                !schedule.enabled ||
                    !app.schedules.isMasterEnabled() ||
                    app.schedules.isPaused() ||
                    schedule.revision != inputData.getLong(KEY_REVISION, -1L)
                )
        ) {
            return Result.success()
        }
        val due = inputData.getLong(KEY_DUE, 0L)
        val startedAt = System.currentTimeMillis()
        val place = app.scheduledFill.usablePlace(schedule.location)
        val resolvedSchedule = place?.let {
            schedule.copy(folderName = it.folderName, volumeName = it.volumeName)
        } ?: schedule
        val foregroundNote = promoteToForeground(resolvedSchedule)
        val plannedBytes = ((place?.let { app.storage.availableBytes(it.target) } ?: 0L) - resolvedSchedule.reserveBytes)
            .coerceAtLeast(0L)
        val estimator = FillerProgressEstimator()
        estimator.record(0L, nowMillis())
        app.backgroundOperationTrackManager.onRunStarted(
            scheduleId = resolvedSchedule.id,
            folderName = resolvedSchedule.folderName,
            volumeName = resolvedSchedule.volumeName,
            plannedBytes = plannedBytes,
        )
        val onProgress: (Long) -> Unit = { written ->
            estimator.record(written, nowMillis())
            val remaining = if (plannedBytes > 0L) estimator.remainingMillis(plannedBytes) else null
            app.backgroundOperationTrackManager.onProgress(
                scheduleId = resolvedSchedule.id,
                folderName = resolvedSchedule.folderName,
                volumeName = resolvedSchedule.volumeName,
                writtenBytes = written,
                plannedBytes = plannedBytes,
                remainingMillis = remaining,
            )
        }
        val result = try {
            app.scheduledFill(
                resolvedSchedule.location,
                resolvedSchedule.folderName,
                resolvedSchedule.reserveBytes,
                onProgress,
            )
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                val finishedAt = System.currentTimeMillis()
                record(app, resolvedSchedule, due, startedAt, finishedAt, STOPPED, foregroundNote)
                ScheduledTasksWidgetRefresher.refresh(app)
            }
            throw cancelled
        } finally {
            app.backgroundOperationTrackManager.onRunFinished(resolvedSchedule.id)
        }
        val finishedAt = System.currentTimeMillis()
        val updated = record(app, resolvedSchedule, due, startedAt, finishedAt, result, foregroundNote)
        ScheduledTasksWidgetRefresher.refresh(app)
        notifyErrorIfWanted(resolvedSchedule, result)
        val nextTarget = updated ?: resolvedSchedule
        if (!manualTrigger && app.schedules.isMasterEnabled() && !app.schedules.isPaused()) {
            app.scheduler.queueNext(nextTarget)
        }
        return Result.success()
    }

    private fun nowMillis(): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(null)

    private suspend fun record(
        app: FillerApplication,
        schedule: FillSchedule,
        due: Long,
        startedAt: Long,
        finishedAt: Long,
        result: ScheduledFillResult,
        foregroundNote: String?,
    ): FillSchedule? {
        val entry = FillHistoryEntry(
            scheduleId = schedule.id,
            folderName = schedule.folderName,
            volumeName = schedule.volumeName,
            dueAt = due,
            startedAt = startedAt,
            finishedAt = finishedAt,
            outcome = result.outcome,
            reason = result.reason,
            writtenBytes = result.writtenBytes,
            detailMessage = result.message,
            note = foregroundNote,
        )
        return app.schedules.recordRunResult(schedule.id, entry, finishedAt)
    }

    // Android 12 and later may refuse a foreground start from the background; the run then goes on as a plain
    // worker, recording the note so a mid-run termination can be explained in History -> Details.
    private suspend fun promoteToForeground(schedule: FillSchedule): String? = try {
        setForeground(foregroundInfo(schedule.folderName))
        null
    } catch (refused: IllegalStateException) {
        Log.w(LOG_TAG, "Scheduled fill runs without a foreground service", refused)
        "Foreground service could not start: ${refused.message ?: refused.javaClass.simpleName}"
    }

    private fun notifyErrorIfWanted(schedule: FillSchedule, result: ScheduledFillResult) {
        if (result.outcome != ScheduledFillOutcome.ERROR || schedule.silentMode) return
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val localized = LocaleHelper.localizedContext(context, LocaleHelper.getLanguage(context))
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ALERTS_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(localized.getString(R.string.scheduled_ops_notif_channel_name))
                .build(),
        )
        val label = localized.getString(R.string.filler_location, schedule.folderName, schedule.volumeName)
        val reasonText = localized.getString(ScheduledRunReasonText.of(result.reason, result.outcome))
        val text = localized.getString(R.string.scheduled_ops_notif_failed_text, label, reasonText)
        val notification = NotificationCompat.Builder(context, ALERTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_filler)
            .setContentTitle(localized.getString(R.string.scheduled_ops_notif_failed_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(buildScheduleIntent(context))
            .build()
        try {
            manager.notify(ALERT_NOTIFICATION_BASE + (schedule.id.hashCode() and ALERT_ID_MASK), notification)
        } catch (denied: SecurityException) {
            Log.w(LOG_TAG, "Failed to post scheduled-fill error notification", denied)
        }
    }

    private fun buildScheduleIntent(context: Context): PendingIntent {
        val intent = Intent(context, ScheduleActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun foregroundInfo(folderName: String?): ForegroundInfo {
        val context = applicationContext
        val localized = LocaleHelper.localizedContext(context, LocaleHelper.getLanguage(context))
        NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(localized.getString(R.string.schedule_notification_channel))
                .build(),
        )
        val text = folderName?.let { localized.getString(R.string.schedule_notification_text, it) }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_filler)
            .setContentTitle(localized.getString(R.string.schedule_notification_title))
            .setContentText(text)
            .setContentIntent(buildScheduleIntent(context))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_SCHEDULE = "schedule"
        const val KEY_REVISION = "revision"
        const val KEY_DUE = "due"
        const val KEY_MANUAL_TRIGGER = "manualTrigger"

        private const val LOG_TAG = "ScheduledFillWorker"
        private const val CHANNEL_ID = "scheduled-fill"
        private const val ALERTS_CHANNEL_ID = "scheduled-fill-alerts"
        private const val NOTIFICATION_ID = 1
        private const val ALERT_NOTIFICATION_BASE = 100
        private const val ALERT_ID_MASK = 0x0FFF

        private val STOPPED = ScheduledFillResult(
            ScheduledFillOutcome.ERROR,
            ScheduledFillReason.FILL_STOPPED,
            "Stopped before the end; the engine deleted what it wrote",
        )
    }
}
