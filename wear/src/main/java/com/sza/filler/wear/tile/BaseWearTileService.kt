package com.sza.filler.wear.tile

import android.util.Log
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/tile/BaseWearTileService.kt,
// S1955, S2511, S4941; FILLER-0089, FILLER-0117). Deliberate differences:
// - removes Hilt/Dagger/Timber dependencies and uses CallbackToFutureAdapter instead of Guava SettableFuture;
// - dispatches in-place LoadAction clicks via handleTileAction on Dispatchers.Main.immediate before IO content load;
// - loads FillerTileContent on Dispatchers.IO and builds ProtoLayout trees via WearTileLayoutBuilder.

/**
 * Base [TileService] loading tile content on [Dispatchers.IO] (`S4941`), publishing deterministic
 * resource versions (`S2511`), and cancelling in-flight requests when destroyed.
 */
abstract class BaseWearTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    protected abstract suspend fun loadTileContent(): FillerTileContent

    /** Handles an in-place [androidx.wear.protolayout.ActionBuilders.LoadAction] click on the main thread. */
    protected open suspend fun handleTileAction(clickableId: String) = Unit

    protected open fun createLayoutBuilder(): WearTileLayoutBuilder = WearTileLayoutBuilder(this)

    @Suppress("TooGenericExceptionCaught")
    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> = CallbackToFutureAdapter.getFuture { completer ->
        val job = serviceScope.launch {
            try {
                val clickableId = requestParams.currentState.lastClickableId
                if (clickableId.isNotEmpty()) {
                    handleTileAction(clickableId)
                }
                val (content, layouts) = withContext(Dispatchers.IO) {
                    loadTileContent() to createLayoutBuilder()
                }
                val layout = layouts.build(content, requestParams.deviceConfiguration)
                val rootElement = layout.root
                if (rootElement == null) {
                    completer.setException(IllegalStateException("Filler tile returned a layout with no root"))
                    return@launch
                }
                val timeline = TimelineBuilders.Timeline.fromLayoutElement(rootElement)
                val drawableIds = FillerTileStateResolver.drawableIdsOf(content)
                val tile = TileBuilders.Tile.Builder()
                    .setResourcesVersion(FillerTileStateResolver.resourcesVersionOf(drawableIds))
                    .setTileTimeline(timeline)
                    .build()
                completer.set(tile)
            } catch (e: CancellationException) {
                completer.setCancelled()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "onTileRequest failed", e)
                completer.setException(e)
            }
        }
        completer.addCancellationListener({ job.cancel() }, Runnable::run)
        "filler-tile-request"
    }

    @Suppress("TooGenericExceptionCaught")
    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = CallbackToFutureAdapter.getFuture { completer ->
        val job = serviceScope.launch {
            try {
                val content = withContext(Dispatchers.IO) { loadTileContent() }
                val drawableIds = FillerTileStateResolver.drawableIdsOf(content)
                val builder = ResourceBuilders.Resources.Builder()
                    .setVersion(FillerTileStateResolver.resourcesVersionOf(drawableIds))
                drawableIds.forEach { drawableId ->
                    builder.addIdToImageMapping(
                        tileImageResourceId(drawableId),
                        ResourceBuilders.ImageResource.Builder()
                            .setAndroidResourceByResId(
                                ResourceBuilders.AndroidImageResourceByResId.Builder()
                                    .setResourceId(drawableId)
                                    .build(),
                            )
                            .build(),
                    )
                }
                completer.set(builder.build())
            } catch (e: CancellationException) {
                completer.setCancelled()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "onTileResourcesRequest failed", e)
                completer.setException(e)
            }
        }
        completer.addCancellationListener({ job.cancel() }, Runnable::run)
        "filler-tile-resources"
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "BaseWearTileService"
    }
}
