package com.sza.filler.wear

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.android.gms.wearable.Wearable
import com.sza.filler.R
import com.sza.core.diagnostics.WearLogReportAck
import com.sza.core.diagnostics.WearLogReportCodec
import com.sza.core.diagnostics.WearLogReportParseResult
import com.sza.core.diagnostics.WearLogReportPayload
import com.sza.core.diagnostics.WearLogReportRefusalReasons
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.logging.LoggingHelper
import com.sza.filler.ui.settings.SettingsActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Ported from FastMediaSorter (app_v2/src/wearGms/java/com/sza/fastmediasorter/service/WearLogReportReceiver.kt,
// S1802, S1805; FILLER-0089). Deliberate differences:
// - removes Hilt/Gson/Timber and uses WearLogReportCodec from com.sza.core:core-diagnostics + AppLog;
// - notification tap opens SettingsActivity where Share logs / Save ZIP exports LoggingHelper.getExportableLogFiles();
// - notification/ack transport seams are constructor-injectable for unit testing;
// - the channel goes through NotificationChannelCompat, because API 24-25 have no channels (FILLER-0138).

/**
 * Receives watch diagnostic log reports over the Wear Data Layer, writes `watch_log_*.txt` into
 * [LoggingHelper.getLogsDirectory] (`FILLER-0084` export pool), posts a user notification, and
 * replies with an explicit [WearLogReportAck].
 */
class WearLogReportReceiver(
    private val context: Context,
    private val canNotify: () -> Boolean = {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    },
    private val postNotification: (WearLogReportPayload, File) -> Unit = { payload, written ->
        postWatchLogNotification(context, payload, written)
    },
    private val sendAck: suspend (nodeId: String, bytes: ByteArray) -> Unit = { nodeId, bytes ->
        if (PlayServicesPhoneWearGuard.isWearableApiAvailable(context)) {
            Wearable.getMessageClient(context)
                .sendMessage(nodeId, WearDataLayerPaths.LOG_REPORT_ACK, bytes)
                .await()
        }
    },
) {

    suspend fun handle(nodeId: String, data: ByteArray) {
        when (val parsed = WearLogReportCodec.parse(data)) {
            is WearLogReportParseResult.Malformed -> {
                AppLog.w(TAG, "Wear log report: payload could not be parsed")
                answer(nodeId, requestId = null, accepted = false, reason = WearLogReportRefusalReasons.MALFORMED)
            }

            is WearLogReportParseResult.UnsupportedVersion -> {
                AppLog.w(TAG, "Wear log report: unknown format version ${parsed.version}")
                answer(
                    nodeId = nodeId,
                    requestId = null,
                    accepted = false,
                    reason = WearLogReportRefusalReasons.UNSUPPORTED_VERSION,
                )
            }

            is WearLogReportParseResult.Parsed -> store(nodeId, parsed.payload)
        }
    }

    private suspend fun store(nodeId: String, payload: WearLogReportPayload) {
        val written = writeWatchLog(payload)
        if (written == null) {
            answer(nodeId, payload.requestId, accepted = false, reason = WearLogReportRefusalReasons.NOT_STORED)
            return
        }

        val notificationsAllowed = canNotify()
        if (notificationsAllowed) {
            postNotification(payload, written)
        }
        answer(
            nodeId = nodeId,
            requestId = payload.requestId,
            accepted = notificationsAllowed,
            reason = if (notificationsAllowed) null else WearLogReportRefusalReasons.NOTIFICATIONS_DISABLED,
        )
    }

    private suspend fun writeWatchLog(payload: WearLogReportPayload): File? = withContext(Dispatchers.IO) {
        val logsDirectory = LoggingHelper.getLogsDirectory(context)
        val written = try {
            val stamp = FILE_STAMP_FORMAT.format(Instant.ofEpochMilli(payload.capturedAtEpochMillis))
            val target = File(
                logsDirectory,
                "${LoggingHelper.WATCH_LOG_PREFIX}$stamp${LoggingHelper.WATCH_LOG_SUFFIX}",
            )
            target.parentFile?.mkdirs()
            val header = buildString {
                appendLine("device: ${payload.deviceModel} (Android ${payload.androidRelease})")
                appendLine("watch app: ${payload.appVersionName} (${payload.appVersionCode})")
                appendLine("captured: $stamp")
                appendLine()
            }
            target.writeText(header + payload.logText, Charsets.UTF_8)
            target
        } catch (e: Exception) {
            AppLog.e(TAG, "Wear log report: could not write watch log file", e)
            null
        }

        if (written != null) {
            LoggingHelper.pruneLogFiles(
                logsDirectory,
                LoggingHelper.WATCH_LOG_PREFIX,
                LoggingHelper.WATCH_LOG_SUFFIX,
            )
        }
        written
    }

    private suspend fun answer(nodeId: String, requestId: String?, accepted: Boolean, reason: String?) {
        val ack = WearLogReportAck(requestId = requestId.orEmpty(), accepted = accepted, reason = reason)
        try {
            sendAck(nodeId, WearLogReportCodec.serializeAck(ack))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Wear log report: acknowledgement could not be sent", e)
        }
    }

    companion object {
        private const val TAG = "WearLogReportReceiver"
        private const val CHANNEL_ID = "wear_log_report"
        private const val NOTIFICATION_ID = 4102

        private val FILE_STAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.US).withZone(ZoneId.systemDefault())

        @SuppressLint("MissingPermission")
        private fun postWatchLogNotification(
            context: Context,
            payload: WearLogReportPayload,
            written: File,
        ) {
            ensureChannel(context)
            val intent = SettingsActivity.createIntent(context)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_filler)
                .setContentTitle(context.getString(R.string.wear_log_report_notification_title))
                .setContentText(context.getString(R.string.wear_log_report_notification_text))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
                .onFailure { error ->
                    AppLog.i(TAG, "Wear log report notification suppressed: ${error.message}")
                }
            AppLog.i(TAG, "Wear log report: stored ${written.name} from ${payload.deviceModel}")
        }

        private fun ensureChannel(context: Context) {
            val manager = NotificationManagerCompat.from(context)
            if (manager.getNotificationChannelCompat(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.wear_log_report_channel_name))
                    .build(),
            )
        }
    }
}
