package com.sza.filler.ui.filler

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.databinding.ActivityFillerBinding
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.util.showBoundToHost

// Ported from FastMediaSorter release 48 (ui/filler/FillerScreenManager.kt, S4521). Deliberate differences:
// - the dialog is bound to the hosting activity lifecycle via showBoundToHost(context) (FILLER-0082);
// - the negative button reads the platform's android.R.string.cancel, translated in every locale, instead of
//   the source's shared string;
// - the reserve control and the confirmation line for a lowered reserve (owner order of 2026-11-13, S0005):
//   the slider set up in init and drawn by renderReserveSlider, and the extra paragraph in confirmStart. Their
//   shape follows the source's later, unshipped reserve slider;
// - the percent and time-left line under the written bytes (S0009), from the source's working tree (S4556, not in
//   release 48): the txtFillerEstimate text in renderRun and secondsFor;
// - the run view's keep-open line and the resume offer of a fill that a closed app left unfinished (owner decision of
//   2026-11-16, S0049): the txtFillerKeepOpen text of the run group and, in renderCleanup, the connected-storage
//   offer with the resume button next to the deletion one. The source has neither.

/** Draws [FillerUiState] into the screen and owns the start confirmation; holds no operation state. */
class FillerScreenManager(
    private val context: Context,
    private val binding: ActivityFillerBinding,
) {
    private val reserveChoices = FillerUiState.RESERVE_CHOICES_BYTES

    init {
        binding.sliderFillerReserve.valueTo = reserveChoices.lastIndex.toFloat()
        binding.sliderFillerReserve.setLabelFormatter { stop -> size(reserveChoices[stop.toInt()]) }
    }

    fun render(state: FillerUiState) {
        val place = state.place
        binding.txtFillerLocation.text = place?.let {
            context.getString(R.string.filler_location, it.folderName, it.volumeName)
        } ?: context.getString(R.string.filler_no_folder)
        binding.txtFillerFreeSpace.isVisible = place != null
        binding.txtFillerFreeSpace.text = state.availableBytes?.let {
            context.getString(R.string.filler_free_space, size(it))
        } ?: context.getString(R.string.filler_free_space_unknown)
        binding.txtFillerReserve.text = context.getString(R.string.filler_reserve, size(state.reserveBytes))
        renderReserveSlider(state)
        binding.btnFillerChooseFolder.isEnabled = state.canChangeFolder
        binding.btnFillerUseAppFolder.isEnabled = state.canChangeFolder
        binding.btnFillerStart.isVisible = !state.running
        binding.btnFillerStart.isEnabled = state.canStart
        renderRun(state)
        renderCleanup(state)
        val message = state.outcome?.let(::messageFor)
        binding.txtFillerResult.isVisible = message != null && !state.running
        message?.let { binding.txtFillerResult.text = context.getString(it, size(state.writtenBytes)) }
    }

    fun confirmStart(state: FillerUiState, onConfirmed: () -> Unit) {
        val place = state.place ?: return
        val planned = (state.availableBytes ?: 0) - state.reserveBytes
        val message = context.getString(
            R.string.filler_confirm_message,
            size(planned),
            place.folderName,
            place.volumeName,
            size(state.reserveBytes),
        )
        val loweredNote = if (state.reserveBytes < FILLER_RESERVE_BYTES) {
            context.getString(R.string.filler_confirm_reserve_lowered, size(FILLER_RESERVE_BYTES))
        } else {
            null
        }
        Log.d("Probe", "FILLER-0033: start confirmation shown, its answers in the product style")
        // help-surface: FillerConfirmDialog
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.filler_confirm_title)
            .setMessage(listOfNotNull(message, loweredNote).joinToString("\n\n"))
            .setPositiveButton(R.string.filler_confirm_positive) { _, _ -> onConfirmed() }
            .setNegativeButton(android.R.string.cancel, null)
            .showBoundToHost(context)
    }

    /** Set without a user gesture, so the activity's listener, which forwards user moves only, stays quiet. */
    private fun renderReserveSlider(state: FillerUiState) {
        val slider = binding.sliderFillerReserve
        slider.isVisible = !state.running
        val stop = reserveChoices.indexOf(state.reserveBytes).takeIf { it >= 0 } ?: reserveChoices.lastIndex
        if (slider.value.toInt() != stop) slider.value = stop.toFloat()
    }

    private fun renderRun(state: FillerUiState) {
        binding.fillerRunGroup.isVisible = state.running
        if (!state.running) return
        val planned = state.plannedBytes.coerceAtLeast(1)
        binding.progressFiller.max = PROGRESS_SCALE
        binding.progressFiller.setProgressCompat((state.writtenBytes * PROGRESS_SCALE / planned).toInt(), true)
        binding.txtFillerProgress.text =
            context.getString(R.string.filler_progress, size(state.writtenBytes), size(state.plannedBytes))
        binding.txtFillerEstimate.text = state.remainingMillis?.let {
            context.getString(R.string.filler_estimate, state.percentDone, DateUtils.formatElapsedTime(secondsFor(it)))
        } ?: context.getString(R.string.filler_estimate_calculating, state.percentDone)
    }

    /** Rounded up, so the last second shows 00:01 and the line never reads 00:00 while bytes are still going. */
    private fun secondsFor(millis: Long): Long = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND

    private fun renderCleanup(state: FillerUiState) {
        val pending = state.pending
        binding.fillerCleanupGroup.isVisible = pending != null && !state.running
        pending?.let {
            // A connected storage offers to fill the rest; a disconnected one has only the deletion left (S0049).
            binding.txtFillerCleanupStatus.text = if (state.pendingAccessible) {
                context.getString(R.string.filler_pending_resume, it.volumeName)
            } else {
                context.getString(R.string.filler_pending_cleanup, it.volumeName)
            }
        }
        binding.btnFillerResume.isVisible = state.canResume
        binding.btnFillerRetryCleanup.isEnabled = state.canChangeFolder
    }

    @StringRes
    private fun messageFor(outcome: FillerOutcome): Int = when (outcome) {
        FillerOutcome.DONE -> R.string.filler_result_done
        FillerOutcome.CANCELLED -> R.string.filler_result_cancelled
        FillerOutcome.FAILED -> R.string.filler_result_failed
        FillerOutcome.CLEANUP_INCOMPLETE -> R.string.filler_result_cleanup_incomplete
        FillerOutcome.CLEANUP_DONE -> R.string.filler_result_cleanup_done
        FillerOutcome.NOT_LOCAL -> R.string.filler_result_not_local
        FillerOutcome.NO_ACCESS -> R.string.filler_result_no_access
        FillerOutcome.MEASUREMENT_UNAVAILABLE -> R.string.filler_result_measurement_unavailable
        FillerOutcome.INSUFFICIENT_SPACE -> R.string.filler_result_insufficient_space
        FillerOutcome.BUSY -> R.string.filler_result_busy
    }

    private fun size(bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

    private companion object {
        const val PROGRESS_SCALE = 1000
        const val MILLIS_PER_SECOND = 1000L
    }
}
