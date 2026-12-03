package com.sza.filler.ui.common.backgroundop

// Ported from FastMediaSorter (ui/common/backgroundop/BackgroundOperationBarState.kt, S1398; FILLER-0082).
// Deliberate differences:
// - carries optional schedule metadata, written/planned byte counts, and remainingMillis so the
//   phone background-operation bar can display live MB/GB written, % / ETA, and Stop for an active
//   ScheduledFillWorker run (scheduled slot or Run now).

/**
 * What the background-operation bar renders right now.
 */
sealed interface BackgroundOperationBarState {

    /** No background operation is running - the bar is not drawn. */
    data object Hidden : BackgroundOperationBarState

    /** An operation is running while its total is still unknown, so no share can be shown. */
    data object Indeterminate : BackgroundOperationBarState

    /** An operation is running with a known total. */
    data class Determinate(
        val percent: Int,
        val scheduleId: String = "",
        val folderName: String = "",
        val volumeName: String = "",
        val writtenBytes: Long = 0L,
        val plannedBytes: Long = 0L,
        val remainingMillis: Long? = null,
    ) : BackgroundOperationBarState
}
