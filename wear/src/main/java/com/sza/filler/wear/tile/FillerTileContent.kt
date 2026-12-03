package com.sza.filler.wear.tile

import android.content.Context
import android.text.format.Formatter
import com.sza.filler.wear.R
import com.sza.filler.wear.ui.WatchFillerOutcome

/**
 * Snapshot of watch storage, reserve target, and run state rendered by [FillerTileService] (FILLER-0089).
 */
data class FillerTileContent(
    val availableBytes: Long?,
    val totalBytes: Long?,
    val reserveBytes: Long,
    val running: Boolean,
    val percentDone: Int,
    val pendingCleanup: Boolean,
    val lastOutcome: WatchFillerOutcome?,
    val lastWrittenBytes: Long,
)

/**
 * Pure formatting and resource-key derivation helpers for [FillerTileService] and [WearTileLayoutBuilder]
 * so tile presentation rules can be unit-tested without starting a system Tile renderer.
 */
object FillerTileStateResolver {

    const val NO_IMAGES_VERSION = "none"

    fun drawableIdsOf(content: FillerTileContent): List<Int> =
        if (content.availableBytes != null || content.running || content.pendingCleanup || content.lastOutcome != null) {
            listOf(R.drawable.ic_storage)
        } else {
            listOf(R.drawable.ic_storage)
        }

    fun resourcesVersionOf(drawableIds: List<Int>): String =
        if (drawableIds.isEmpty()) NO_IMAGES_VERSION else drawableIds.distinct().sorted().joinToString(separator = "-")

    fun freeSpaceLine(context: Context, content: FillerTileContent): String {
        val available = content.availableBytes
        val total = content.totalBytes
        return when {
            available != null && total != null -> context.getString(
                R.string.filler_storage_summary,
                Formatter.formatShortFileSize(context, available),
                Formatter.formatShortFileSize(context, total),
            )
            available != null -> context.getString(
                R.string.filler_free_space,
                Formatter.formatShortFileSize(context, available),
            )
            else -> context.getString(R.string.wear_tile_storage_unavailable)
        }
    }

    fun statusLine(context: Context, content: FillerTileContent): String = when {
        content.running -> context.getString(R.string.wear_tile_running, content.percentDone)
        content.pendingCleanup -> context.getString(R.string.wear_tile_pending_cleanup)
        content.lastOutcome == WatchFillerOutcome.DONE -> context.getString(
            R.string.filler_result_done,
            Formatter.formatShortFileSize(context, content.lastWrittenBytes),
        )
        content.lastOutcome == WatchFillerOutcome.INSUFFICIENT_SPACE ->
            context.getString(R.string.filler_result_insufficient_space)
        content.availableBytes == null ->
            context.getString(R.string.wear_tile_reserve_short, Formatter.formatShortFileSize(context, content.reserveBytes))
        else ->
            context.getString(R.string.wear_tile_reserve_short, Formatter.formatShortFileSize(context, content.reserveBytes))
    }
}
