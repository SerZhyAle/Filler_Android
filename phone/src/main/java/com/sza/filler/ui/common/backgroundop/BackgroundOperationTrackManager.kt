package com.sza.filler.ui.common.backgroundop

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

// Ported from FastMediaSorter (ui/common/backgroundop/BackgroundOperationTrackManager.kt, S1398; FILLER-0082).
// Deliberate differences:
// - tracks active ScheduledFillWorker runs (scheduled slots and Run now) instead of
//   BrowseFileTransferCoordinator, carrying written/planned bytes and remainingMillis from
//   FillerProgressEstimator and exposing stopActiveRun() to cancel the active schedule worker.

/**
 * Snapshot of an active or idle background scheduled-fill operation.
 */
data class ScheduledFillWorkState(
    val isActive: Boolean = false,
    val scheduleId: String = "",
    val folderName: String = "",
    val volumeName: String = "",
    val writtenBytes: Long = 0L,
    val plannedBytes: Long = 0L,
    val remainingMillis: Long? = null,
)

/**
 * Computes the clamped 0..100 byte completion percentage when [totalOperationBytes] is positive,
 * or null when the total is not yet known (mirrors FastMediaSorter `transferBytePercentOrNull`).
 */
fun transferBytePercentOrNull(
    completedOperationBytes: Long,
    totalOperationBytes: Long,
): Int? {
    if (totalOperationBytes <= 0L) return null
    val clamped = completedOperationBytes.coerceIn(0L, totalOperationBytes)
    return ((clamped * 100L) / totalOperationBytes).toInt().coerceIn(0, 100)
}

/**
 * App-scoped view of "is a background scheduled fill running, and how far along".
 */
class BackgroundOperationTrackManager(
    private val externalWorkFlow: Flow<ScheduledFillWorkState>? = null,
    private val onStopSchedule: (scheduleId: String) -> Unit = {},
) {

    private val mutableWorkState = MutableStateFlow(ScheduledFillWorkState())
    val workState: StateFlow<ScheduledFillWorkState> = mutableWorkState.asStateFlow()

    fun barState(): Flow<BackgroundOperationBarState> =
        (externalWorkFlow ?: mutableWorkState)
            .map(::toBarState)
            .distinctUntilChanged()

    fun onRunStarted(
        scheduleId: String,
        folderName: String,
        volumeName: String,
        plannedBytes: Long = 0L,
    ) {
        mutableWorkState.value = ScheduledFillWorkState(
            isActive = true,
            scheduleId = scheduleId,
            folderName = folderName,
            volumeName = volumeName,
            writtenBytes = 0L,
            plannedBytes = plannedBytes.coerceAtLeast(0L),
            remainingMillis = null,
        )
    }

    fun onProgress(
        scheduleId: String,
        folderName: String,
        volumeName: String,
        writtenBytes: Long,
        plannedBytes: Long,
        remainingMillis: Long?,
    ) {
        mutableWorkState.update { current ->
            if (!current.isActive && current.scheduleId.isNotEmpty() && current.scheduleId != scheduleId) {
                current
            } else {
                ScheduledFillWorkState(
                    isActive = true,
                    scheduleId = scheduleId,
                    folderName = folderName,
                    volumeName = volumeName,
                    writtenBytes = writtenBytes.coerceAtLeast(0L),
                    plannedBytes = plannedBytes.coerceAtLeast(0L),
                    remainingMillis = remainingMillis,
                )
            }
        }
    }

    fun onRunFinished(scheduleId: String) {
        mutableWorkState.update { current ->
            if (current.scheduleId.isEmpty() || current.scheduleId == scheduleId) {
                ScheduledFillWorkState()
            } else {
                current
            }
        }
    }

    fun stopActiveRun() {
        val activeId = mutableWorkState.value.scheduleId
        if (activeId.isNotEmpty()) {
            onStopSchedule(activeId)
        }
        mutableWorkState.value = ScheduledFillWorkState()
    }

    private fun toBarState(state: ScheduledFillWorkState): BackgroundOperationBarState = when {
        !state.isActive -> BackgroundOperationBarState.Hidden
        else -> {
            val percent = transferBytePercentOrNull(
                completedOperationBytes = state.writtenBytes,
                totalOperationBytes = state.plannedBytes,
            )
            if (percent != null) {
                BackgroundOperationBarState.Determinate(
                    percent = percent,
                    scheduleId = state.scheduleId,
                    folderName = state.folderName,
                    volumeName = state.volumeName,
                    writtenBytes = state.writtenBytes,
                    plannedBytes = state.plannedBytes,
                    remainingMillis = state.remainingMillis,
                )
            } else {
                BackgroundOperationBarState.Indeterminate
            }
        }
    }
}
