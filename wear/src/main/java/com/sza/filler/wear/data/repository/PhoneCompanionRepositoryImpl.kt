package com.sza.filler.wear.data.repository

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.wear.core.logging.WearLog
import com.sza.filler.wear.data.wear.PlayServicesWearGuard
import com.sza.filler.wear.domain.model.PhoneCompanionState
import com.sza.filler.wear.domain.model.resolvePhoneCompanionState
import com.sza.filler.wear.domain.repository.PhoneCompanionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/data/repository/PhoneCompanionRepositoryImpl.kt,
// S4011; FILLER-0089). Deliberate differences:
// - removes Hilt @Singleton/@Inject and uses WearDataLayerPaths.CAPABILITY_PHONE_COMPANION;
// - guards Wearable API calls with PlayServicesWearGuard for standalone/non-GMS watches.

/**
 * Queries the Wear Data Layer for a connected phone advertising `filler_phone_companion`.
 */
class PhoneCompanionRepositoryImpl(
    private val context: Context,
    private val scope: CoroutineScope,
) : PhoneCompanionRepository {

    private val mutableState = MutableStateFlow(PhoneCompanionState.UNKNOWN)
    override val state: StateFlow<PhoneCompanionState> = mutableState.asStateFlow()

    private val requests = Channel<Unit>(Channel.CONFLATED)

    private val capabilityChanges: Flow<Unit> = callbackFlow {
        if (!PlayServicesWearGuard.isWearableApiAvailable(context)) {
            awaitClose {}
            return@callbackFlow
        }
        val client = Wearable.getCapabilityClient(context)
        val listener = CapabilityClient.OnCapabilityChangedListener { trySend(Unit) }
        runCatching {
            client.addListener(listener, WearDataLayerPaths.CAPABILITY_PHONE_COMPANION)
        }.onFailure { error ->
            WearLog.w(TAG, "Failed to add capability listener", error)
        }
        awaitClose {
            runCatching { client.removeListener(listener, WearDataLayerPaths.CAPABILITY_PHONE_COMPANION) }
        }
    }

    init {
        scope.launch {
            mutableState.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { observed ->
                    if (observed) capabilityChanges.collect { requests.trySend(Unit) }
                }
        }
        scope.launch {
            requests.receiveAsFlow().collectLatest {
                val resolved = lookup()
                if (mutableState.value != resolved) {
                    WearLog.i(TAG, "Phone companion state: ${mutableState.value} -> $resolved")
                }
                mutableState.value = resolved
            }
        }
    }

    override fun refresh() {
        requests.trySend(Unit)
    }

    private suspend fun lookup(): PhoneCompanionState {
        if (!PlayServicesWearGuard.isWearableApiAvailable(context)) {
            return PhoneCompanionState.PHONE_UNREACHABLE
        }
        return try {
            val connected = Wearable.getNodeClient(context).connectedNodes.await()
                .mapTo(mutableSetOf()) { it.id }
            val capable = Wearable.getCapabilityClient(context)
                .getCapability(WearDataLayerPaths.CAPABILITY_PHONE_COMPANION, CapabilityClient.FILTER_REACHABLE)
                .await()
                .nodes
                .mapTo(mutableSetOf()) { it.id }
            resolvePhoneCompanionState(connected, capable)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WearLog.w(TAG, "Phone companion lookup failed", e)
            PhoneCompanionState.PHONE_UNREACHABLE
        }
    }

    private companion object {
        const val TAG = "PhoneCompanionRepo"
    }
}
