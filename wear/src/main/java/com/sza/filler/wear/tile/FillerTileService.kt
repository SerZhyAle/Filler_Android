package com.sza.filler.wear.tile

import android.content.Context
import android.util.Log
import com.sza.filler.wear.FillerWearApplication

/**
 * Quick-access Wear OS carousel tile displaying watch storage free space, reserve target, and run state,
 * launching [com.sza.filler.wear.MainActivity] on a single tap (FILLER-0089).
 */
class FillerTileService : BaseWearTileService() {

    override suspend fun loadTileContent(): FillerTileContent {
        val app = application as FillerWearApplication
        val state = app.controller.state.value
        val place = state.place ?: app.storage.defaultLocation()?.let { app.storage.place(it) }
        val available = if (state.running && state.availableBytes != null) {
            state.availableBytes
        } else {
            place?.let { app.storage.availableBytes(it.target) } ?: state.availableBytes
        }
        val total = if (state.running && state.totalBytes != null) {
            state.totalBytes
        } else {
            place?.let { app.storage.totalBytes(it.target) } ?: state.totalBytes
        }
        val pendingCleanup = state.pending || app.engine.pendingSessions().isNotEmpty()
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
