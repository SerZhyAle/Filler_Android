package com.sza.filler.wear.complication

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.sza.filler.wear.FillerWearApplication
import com.sza.filler.wear.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Wear OS watch face complication data source showing remaining free watch storage (short text
 * or ranged value arc) and launching [MainActivity] on tap (FILLER-0117).
 */
class FillerComplicationService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val content = withContext(Dispatchers.IO) { loadContent() }
        return FillerComplicationFormatter.buildComplicationData(
            context = this,
            type = request.complicationType,
            content = content,
            tapAction = createLaunchPendingIntent(),
        )
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        FillerComplicationFormatter.buildComplicationData(
            context = this,
            type = type,
            content = FillerComplicationFormatter.previewContent(),
            tapAction = null,
        )

    private suspend fun loadContent(): FillerComplicationContent {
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
        return FillerComplicationContent(
            availableBytes = available,
            totalBytes = total,
            running = state.running,
            percentDone = state.percentDone,
            pendingCleanup = pendingCleanup,
        )
    }

    private fun createLaunchPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        REQUEST_OPEN_FILLER,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val TAG = "FillerComplicationSvc"
        private const val REQUEST_OPEN_FILLER = 101

        /** Requests an asynchronous watch face complication refresh; safe in background services and unit tests. */
        fun requestUpdate(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val component = ComponentName(appContext, FillerComplicationService::class.java)
                ComplicationDataSourceUpdateRequester.create(appContext, component).requestUpdateAll()
            }.onFailure { error ->
                Log.d(TAG, "Complication update request skipped", error)
            }
        }
    }
}
