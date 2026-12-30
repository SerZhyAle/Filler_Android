package com.sza.filler.wear.data.wear

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.sza.core.diagnostics.WearLogReportAck
import com.sza.core.diagnostics.WearLogReportCodec
import com.sza.core.diagnostics.WearLogReportPayload
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.wear.BuildConfig
import com.sza.filler.wear.core.logging.WearLog
import com.sza.filler.wear.core.logging.WearLogBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/data/wear/WearLogReportClient.kt,
// S1802; FILLER-0089). Deliberate differences:
// - removes Hilt/Gson/Timber dependencies and uses WearLogReportCodec from com.sza.core:core-diagnostics;
// - guards Wearable API calls with PlayServicesWearGuard for standalone/non-GMS watches.

/** Outcome of sending the watch diagnostic ring buffer to the paired phone (`S1802`). */
sealed interface WearLogReportOutcome {
    data object Delivered : WearLogReportOutcome
    data object NoConnectedPhone : WearLogReportOutcome
    data object PhoneDidNotAnswer : WearLogReportOutcome
    data class PhoneRefused(val reason: String) : WearLogReportOutcome
}

/** Sends the current watch log snapshot to the paired phone and awaits its acknowledgement. */
interface WearLogReportSender {
    suspend fun send(): WearLogReportOutcome
}

/**
 * Watch half of the log-report round trip (`S1802`): registers the ack listener, sends
 * [WearLogBuffer.snapshot] on `/filler/watch/log_report`, and waits up to 10 seconds for `/filler/phone/log_report_ack`.
 */
class WearLogReportClient(
    private val context: Context,
) : WearLogReportSender {

    override suspend fun send(): WearLogReportOutcome = withContext(Dispatchers.IO) {
        if (!PlayServicesWearGuard.isWearableApiAvailable(context)) {
            return@withContext WearLogReportOutcome.NoConnectedPhone
        }
        val requestId = UUID.randomUUID().toString()
        val nodes = connectedNodes()
        if (nodes.isEmpty()) {
            return@withContext WearLogReportOutcome.NoConnectedPhone
        }

        val bytes = WearLogReportCodec.serialize(buildPayload(requestId))
        val messageClient = Wearable.getMessageClient(context)
        val ack = CompletableDeferred<WearLogReportAck>()
        val listener = ackListener(requestId, ack)

        try {
            messageClient.addListener(listener).await()

            if (!sendToAll(messageClient, nodes, bytes)) {
                return@withContext WearLogReportOutcome.NoConnectedPhone
            }

            val answer = withTimeoutOrNull(WearDataLayerPaths.WEAR_MESSAGE_ACK_TIMEOUT_MS) { ack.await() }
            when {
                answer == null -> WearLogReportOutcome.PhoneDidNotAnswer
                answer.accepted -> WearLogReportOutcome.Delivered
                else -> WearLogReportOutcome.PhoneRefused(answer.reason.orEmpty())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WearLog.w(TAG, "Log report round trip failed", e)
            WearLogReportOutcome.NoConnectedPhone
        } finally {
            runCatching { messageClient.removeListener(listener) }
        }
    }

    private fun buildPayload(requestId: String): WearLogReportPayload {
        val pkgInfo = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionName = pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
        val versionCode = pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: BuildConfig.VERSION_CODE.toLong()
        return WearLogReportPayload(
            requestId = requestId,
            appVersionName = versionName,
            appVersionCode = versionCode,
            deviceModel = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            capturedAtEpochMillis = System.currentTimeMillis(),
            logText = WearLogBuffer.snapshot(),
        )
    }

    private suspend fun connectedNodes(): List<Node> = try {
        Wearable.getNodeClient(context).connectedNodes.await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        WearLog.w(TAG, "Log report: connected node lookup failed", e)
        emptyList()
    }

    private suspend fun sendToAll(
        messageClient: MessageClient,
        nodes: List<Node>,
        bytes: ByteArray,
    ): Boolean = nodes.map { node ->
        try {
            messageClient.sendMessage(node.id, WearDataLayerPaths.LOG_REPORT_REQUEST, bytes).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WearLog.w(TAG, "Log report: send to ${node.id} failed", e)
            false
        }
    }.any { it }

    private fun ackListener(
        requestId: String,
        ack: CompletableDeferred<WearLogReportAck>,
    ) = MessageClient.OnMessageReceivedListener { event ->
        if (event.path != WearDataLayerPaths.LOG_REPORT_ACK) return@OnMessageReceivedListener
        val received = WearLogReportCodec.parseAck(event.data) ?: return@OnMessageReceivedListener
        if (received.requestId == requestId) {
            ack.complete(received)
        }
    }

    private companion object {
        const val TAG = "WearLogReportClient"
    }
}
