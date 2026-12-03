package com.sza.filler.wear.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.concurrent.futures.await
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.sza.filler.wear.core.logging.WearLog
import com.sza.filler.wear.data.wear.PlayServicesWearGuard
import com.sza.filler.wear.domain.model.WearOpenUrlOnPhoneOutcome
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/data/repository/WearOpenUrlOnPhoneRepositoryImpl.kt,
// S2496; FILLER-0089). Deliberate differences:
// - removes Hilt @Singleton/@Inject and adds PlayServicesWearGuard for non-GMS watches/emulators;
// - supports both https:// links and market:// / filler:// companion URIs.

/**
 * Sends `ACTION_VIEW` intents to connected phones through Wear OS `RemoteActivityHelper`.
 */
class WearOpenUrlOnPhoneRepositoryImpl(
    private val context: Context,
) : WearOpenUrlOnPhoneRepository {

    override suspend fun openOnPhone(url: String): WearOpenUrlOnPhoneOutcome = withContext(Dispatchers.IO) {
        if (!PlayServicesWearGuard.isWearableApiAvailable(context)) {
            return@withContext WearOpenUrlOnPhoneOutcome.NO_CONNECTED_PHONE
        }
        val nodes = connectedNodes()
        if (nodes.isEmpty()) {
            WearOpenUrlOnPhoneOutcome.NO_CONNECTED_PHONE
        } else {
            sendToAny(nodes, url)
        }
    }

    private suspend fun connectedNodes(): List<Node> = try {
        Wearable.getNodeClient(context).connectedNodes.await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        WearLog.w(TAG, "Open URL on phone: connected node lookup failed", e)
        emptyList()
    }

    private suspend fun sendToAny(nodes: List<Node>, url: String): WearOpenUrlOnPhoneOutcome {
        val helper = RemoteActivityHelper(context)
        val intent = Intent(Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setData(Uri.parse(url))
        val results = nodes.map { node ->
            try {
                helper.startRemoteActivity(intent, node.id).await()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                WearLog.w(TAG, "Open URL on phone: node ${node.id} refused", e)
                false
            }
        }
        return if (results.any { it }) {
            WearOpenUrlOnPhoneOutcome.OPENED
        } else {
            WearOpenUrlOnPhoneOutcome.FAILED
        }
    }

    private companion object {
        const val TAG = "WearOpenUrlOnPhoneRepo"
    }
}
