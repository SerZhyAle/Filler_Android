package com.sza.filler.wear.tile

import android.content.Context
import android.text.format.Formatter
import com.sza.filler.wear.R
import com.sza.filler.wear.ui.WatchFillerOutcome
import com.sza.filler.wear.ui.filler.keepUnitsTogether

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
 * Visual and action mode rendered by [WearTileLayoutBuilder] (FILLER-0117).
 */
enum class FillerTileMode {
    IDLE_READY,
    IDLE_INSUFFICIENT,
    RUNNING,
    PENDING_CLEANUP,
    UNAVAILABLE,
}

/**
 * Pure formatting, mode resolution, and resource-key derivation helpers for [FillerTileService] and
 * [WearTileLayoutBuilder] so tile presentation rules can be unit-tested without starting a system Tile renderer.
 */
object FillerTileStateResolver {

    const val NO_IMAGES_VERSION = "none"

    fun resolveMode(content: FillerTileContent): FillerTileMode = when {
        content.running -> FillerTileMode.RUNNING
        content.pendingCleanup -> FillerTileMode.PENDING_CLEANUP
        content.availableBytes == null -> FillerTileMode.UNAVAILABLE
        content.availableBytes > content.reserveBytes -> FillerTileMode.IDLE_READY
        else -> FillerTileMode.IDLE_INSUFFICIENT
    }

    /**
     * Normalized 0..1 progress arc value: active fill progress while running, free/total storage ratio
     * when measured, or null when storage capacity cannot be shown on an arc.
     */
    fun progressRatio(content: FillerTileContent): Float? {
        if (content.running) {
            return content.percentDone.coerceIn(0, 100) / 100f
        }
        val available = content.availableBytes ?: return null
        val total = content.totalBytes ?: return null
        if (total <= 0L) return null
        return (available.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun drawableIdsOf(content: FillerTileContent): List<Int> =
        if (content.availableBytes != null || content.running || content.pendingCleanup || content.lastOutcome != null) {
            listOf(R.drawable.ic_storage)
        } else {
            listOf(R.drawable.ic_storage)
        }

    fun resourcesVersionOf(drawableIds: List<Int>): String =
        if (drawableIds.isEmpty()) NO_IMAGES_VERSION else drawableIds.distinct().sorted().joinToString(separator = "-")

    /** Each number stays on one line with its unit, so a wrap only falls between the values (FILLER-0253). */
    fun freeSpaceLine(context: Context, content: FillerTileContent): String {
        val available = content.availableBytes
        val total = content.totalBytes
        return when {
            available != null && total != null -> context.getString(
                R.string.filler_storage_summary,
                formatSize(context, available),
                formatSize(context, total),
            )
            available != null -> context.getString(
                R.string.filler_free_space,
                formatSize(context, available),
            )
            else -> context.getString(R.string.wear_tile_storage_unavailable)
        }
    }

    private fun formatSize(context: Context, bytes: Long): String =
        keepUnitsTogether(Formatter.formatShortFileSize(context, bytes))

    fun statusLine(context: Context, content: FillerTileContent): String = when {
        content.running -> context.getString(R.string.wear_tile_running, content.percentDone)
        content.pendingCleanup -> context.getString(R.string.wear_tile_pending_cleanup)
        content.lastOutcome == WatchFillerOutcome.DONE -> context.getString(
            R.string.filler_result_done,
            formatSize(context, content.lastWrittenBytes),
        )
        content.lastOutcome == WatchFillerOutcome.INSUFFICIENT_SPACE ->
            context.getString(R.string.filler_result_insufficient_space)
        content.availableBytes == null -> context.getString(R.string.wear_tile_storage_unavailable)
        content.availableBytes > content.reserveBytes -> context.getString(R.string.wear_tile_ready)
        else -> context.getString(R.string.filler_result_insufficient_space)
    }
}
