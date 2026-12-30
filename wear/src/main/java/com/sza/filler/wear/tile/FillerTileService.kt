package com.sza.filler.wear.tile

import android.content.Context
import android.util.Log
import com.sza.filler.wear.FillerWearApplication
import com.sza.filler.wear.data.WatchFillerStorage
import com.sza.filler.wear.ui.WatchFillerState

/**
 * Quick-access Wear OS carousel tile displaying watch storage free space, progress arc, run state,
 * and context-aware actions (Fill, Stop, Clean up, Open) (FILLER-0089, FILLER-0117).
 */
class FillerTileService : BaseWearTileService() {

    override suspend fun handleTileAction(clickableId: String) {
        if (clickableId == FillerTileClickIds.STOP_FILL) {
            (application as FillerWearApplication).controller.cancel()
        }
    }

    override suspend fun loadTileContent(): FillerTileContent {
        val app = application as FillerWearApplication
        return resolveTileContent(
            state = app.controller.state.value,
            storage = app.storage,
            hasPendingSessions = { app.engine.pendingSessions().isNotEmpty() },
        )
    }

    companion object {
        private const val TAG = "FillerTileService"

        /** Requests an asynchronous Wear Tile refresh; safe to call from background services or unit tests. */
        fun requestUpdate(context: Context) {
            runCatching {
                getUpdater(context.applicationContext).requestUpdate(FillerTileService::class.java)
            }.onFailure { error ->
                Log.d(TAG, "Tile update request skipped", error)
            }
        }
    }
}

/**
 * Resolves [FillerTileContent] from the current controller snapshot while always measuring live
 * watch free/total storage on [storage] (even while a fill is running), falling back to [state]
 * only when live measurement is unavailable (FILLER-0252).
 */
internal suspend fun resolveTileContent(
    state: WatchFillerState,
    storage: WatchFillerStorage,
    hasPendingSessions: suspend () -> Boolean,
): FillerTileContent {
    val place = state.place ?: storage.defaultLocation()?.let { storage.place(it) }
    val available = place?.let { storage.availableBytes(it.target) } ?: state.availableBytes
    val total = place?.let { storage.totalBytes(it.target) } ?: state.totalBytes
    val pendingCleanup = state.pending || hasPendingSessions()
    return FillerTileContent(
        availableBytes = available,
        totalBytes = total,
        reserveBytes = state.reserveBytes,
        running = state.running,
        percentDone = state.percentDone,
        pendingCleanup = pendingCleanup,
        lastOutcome = state.outcome,
        lastWrittenBytes = state.writtenBytes,
    )
}
