package com.sza.filler.ui.filler

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateUtils
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.ReplacementSpan
import android.view.View
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.os.ConfigurationCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.databinding.ActivityFillerBinding
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.ReserveLabelFormatter
import com.sza.filler.domain.model.StorageVolumeInfo
import com.sza.filler.util.showBoundToHost
import java.util.Locale
import kotlin.math.roundToInt

// Ported from FastMediaSorter release 48 (ui/filler/FillerScreenManager.kt, S4521). Deliberate differences:
// - the dialog is bound to the hosting activity lifecycle via showBoundToHost(context) (FILLER-0082);
// - the negative button reads this app's own `cancel` string, so it follows the per-app language (FILLER-0152);
// - the reserve control and the confirmation line for a lowered reserve (owner order of 2026-11-13, S0005):
//   the slider set up in init and drawn by renderReserveSlider, and the extra paragraph in confirmStart. Their
//   shape follows the source's later, unshipped reserve slider;
// - the percent and time-left line under the written bytes (S0009), from the source's working tree (S4556, not in
//   release 48): the txtFillerEstimate text in renderRun and secondsFor;
// - the storage bar with its legend, the write-speed line of the run view and the duration and average speed under
//   the result (owner approval of 2026-12-15, FILLER-0114): renderGauge, txtFillerSpeed in renderRun and
//   runStatsFor. The watch screen shows its own speed; the source phone screen has none of these;
// - the run view's keep-open line and the resume offer of a fill that a closed app left unfinished (owner decision of
//   2026-11-16, S0049): the txtFillerKeepOpen text of the run group and, in renderCleanup, the connected-storage
//   offer with the resume button next to the deletion one. The source has neither.
// - the Fill options block, the pass line of the run view and the passes and flash-wear note of the confirmation
//   (owner approval of 2026-12-15, FILLER-0116): renderOptions, amountLabel and passesNote. The source has none.
// - active-run focus and post-run visibility (FILLER-0153): hides pre-run controls (intro, folder buttons, pre-run
//   free space, history) while running so Stop stays above the fold on tablet landscape, disables Use app folder
//   when already active, and scrolls the top-placed result banner into view on run start or new outcome.
// - novice clarity (FILLER-0154): renders a friendly label for the default app folder on the main screen and start
//   confirmation, draws matching color swatches inside the gauge legend while hiding the duplicate kept-free line,
//   and shows min/mid/max range labels under the reserve slider.
// - resume confirmation (FILLER-0225): confirmResume asks the user to confirm the actual remaining byte count and
//   effective reserve before continuing an interrupted session, reusing FillerConfirmDialog.
// - main screen polish (FILLER-0222): keeps a non-numeric caption above the reserve slider when the gauge legend is
//   visible, uses non-breaking spaces inside formatted sizes so number and unit stay on one line, and removes the
//   extra trailing space after each middle-dot legend separator before the swatch gap.
// - custom fill clarity (FILLER-0223): updates the storage bar and legend to reflect the chosen fill limit, restores
//   the numeric reserve label whenever a capped fill leaves more than the reserve free, wraps the custom amount input
//   in a Material floating-label TextInputLayout, and reports approximate remaining free space in the confirmation dialog.
// - Fill options controls and zero-amount error styling (FILLER-0264): expand/collapse chevron icon and accessibility
//   expand/collapse actions on btnFillerOptions, stop labels under the Passes and Fill amount sliders matching the
//   reserve slider, and Material error styling on tilFillerCustomAmount (without duplicating txtFillerAmountNote).
// - recovery card clarity (FILLER-0226): surfaces interrupted-fill recovery in a top-placed warning card naming both
//   the leftover folder/volume and approximate leftover byte size when measured, scrolling it into view when shown.
// - confirmation warnings and multi-pass text (FILLER-0265): theme-aware warning styling (leading bar + colorError
//   text) on flash-wear and lowered-reserve paragraphs, multi-pass opening with per-pass and combined total size,
//   localized zero-byte unit via filler_size_bytes, and completed pass count on the multi-pass completion banner.
// - clean decimal labels for the seven binary reserve presets via ReserveLabelFormatter (FILLER-0272).

/** Draws [FillerUiState] into the screen and owns the start confirmation; holds no operation state. */
class FillerScreenManager(
    private val context: Context,
    private val binding: ActivityFillerBinding,
) {
    private val reserveChoices = FillerUiState.RESERVE_CHOICES_BYTES
    private var wasRunning = false
    private var wasPending = false
    private var lastShownResult: String? = null
    private var lastOptionsExpanded: Boolean? = null

    init {
        binding.sliderFillerReserve.valueTo = reserveChoices.lastIndex.toFloat()
        binding.sliderFillerReserve.setLabelFormatter { stop -> reserveSize(reserveChoices[stop.toInt()]) }
        binding.txtFillerReserveMin.text = reserveSize(reserveChoices.first())
        binding.txtFillerReserveMid.text = reserveSize(reserveChoices[reserveChoices.size / 2])
        binding.txtFillerReserveMax.text = reserveSize(reserveChoices.last())
        val locale = ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: Locale.getDefault()
        binding.sliderFillerPasses.valueTo = FillerUiState.MAX_PASSES.toFloat()
        binding.txtFillerPassesMin.text = formatStopNumber(1, locale)
        binding.txtFillerPassesMid.text = formatStopNumber(2, locale)
        binding.txtFillerPassesMax.text = formatStopNumber(FillerUiState.MAX_PASSES, locale)
        binding.sliderFillerAmount.valueTo = AMOUNT_ALL_STOP.toFloat()
        binding.sliderFillerAmount.setLabelFormatter { stop -> amountLabel(stop.toInt()) }
        listOf(
            binding.txtFillerAmount0,
            binding.txtFillerAmount1,
            binding.txtFillerAmount2,
            binding.txtFillerAmount3,
            binding.txtFillerAmount4,
            binding.txtFillerAmount5,
        ).forEachIndexed { stop, view -> view.text = amountLabel(stop) }
        installOptionsAccessibility()
        updateOptionsCue()
    }

    fun render(state: FillerUiState) {
        val place = state.place
        binding.txtFillerIntro.isVisible = !state.running
        binding.txtFillerLocation.text = place?.let {
            if (state.usingAppFolder) {
                context.getString(R.string.filler_location_app_folder, volumeLabel(it))
            } else {
                context.getString(R.string.filler_location, it.folderName, volumeLabel(it))
            }
        } ?: context.getString(R.string.filler_no_folder)
        binding.txtFillerFreeSpace.isVisible = place != null && !state.running
        binding.txtFillerFreeSpace.text = state.availableBytes?.let {
            context.getString(R.string.filler_free_space, size(it))
        } ?: context.getString(R.string.filler_free_space_unknown)
        renderGauge(state)
        renderReserveSlider(state)
        renderOptions(state)
        binding.btnFillerChooseFolder.isVisible = !state.running
        binding.btnFillerChooseFolder.isEnabled = state.canChangeFolder
        binding.btnFillerUseAppFolder.isVisible = !state.running
        binding.btnFillerUseAppFolder.isEnabled = state.canUseAppFolder
        binding.btnFillerStart.isVisible = !state.running
        binding.btnFillerStart.isEnabled = state.canStart
        binding.btnFillerHistory.isVisible = !state.running
        renderRun(state)
        renderCleanup(state)
        val resultText = formatResultText(state)
        binding.txtFillerResult.isVisible = resultText != null
        if (resultText != null) {
            binding.txtFillerResult.text = resultText
        }
        val pendingVisible = state.pending != null && !state.running
        if (state.running && !wasRunning) {
            binding.fillerScroll.post {
                if (binding.fillerScroll.isAttachedToWindow) binding.fillerScroll.scrollTo(0, 0)
            }
        } else if ((pendingVisible && !wasPending) || (resultText != null && resultText != lastShownResult)) {
            binding.fillerScroll.post {
                if (binding.fillerScroll.isAttachedToWindow) binding.fillerScroll.smoothScrollTo(0, 0)
            }
        }
        wasRunning = state.running
        wasPending = pendingVisible
        lastShownResult = resultText
    }

    /**
     * The storage bar and its legend, drawn before a run only: total, used, the part the fill would write and the part
     * kept free, each marked with its bar color swatch. When the bar is shown and its kept-free figure matches the
     * reserve slider, the line above the slider becomes a concise non-numeric caption to avoid repeating the figure;
     * when unmeasured, running, or capped so more than the reserve remains free, the line keeps the numeric reserve readout.
     */
    private fun renderGauge(state: FillerUiState) {
        val parts = if (state.running) {
            null
        } else {
            GaugeSegments.of(state.totalBytes, state.availableBytes, state.reserveBytes, state.fillLimitBytes)
        }
        binding.fillerGauge.isVisible = parts != null
        binding.txtFillerGaugeLegend.isVisible = parts != null
        binding.txtFillerReserve.isVisible = true
        binding.txtFillerReserve.text = if (parts != null && parts.kept == state.reserveBytes) {
            context.getString(R.string.filler_reserve_slider_description)
        } else {
            context.getString(R.string.filler_reserve, reserveSize(state.reserveBytes))
        }
        binding.fillerGauge.setSegments(parts)
        parts?.let { binding.txtFillerGaugeLegend.text = buildGaugeLegend(it, state.reserveBytes) }
    }

    private fun buildGaugeLegend(parts: GaugeSegments, reserveBytes: Long): CharSequence {
        val density = context.resources.displayMetrics.density
        val swatchSize = (SWATCH_SIZE_DP * density).roundToInt().coerceAtLeast(1)
        val swatchGap = (SWATCH_GAP_DP * density).roundToInt().coerceAtLeast(1)
        val keptText = if (parts.kept == reserveBytes) reserveSize(parts.kept) else size(parts.kept)
        val builder = SpannableStringBuilder()
        builder.append(context.getString(R.string.filler_gauge_total, size(parts.total)))
        appendLegendSegment(builder, binding.fillerGauge.usedColor, swatchSize, swatchGap, context.getString(R.string.filler_gauge_used, size(parts.used)))
        appendLegendSegment(builder, binding.fillerGauge.fillColor, swatchSize, swatchGap, context.getString(R.string.filler_gauge_fill, size(parts.fill)))
        appendLegendSegment(builder, binding.fillerGauge.keptColor, swatchSize, swatchGap, context.getString(R.string.filler_gauge_kept, keptText))
        return builder
    }

    private fun appendLegendSegment(
        builder: SpannableStringBuilder,
        color: Int,
        swatchSize: Int,
        swatchGap: Int,
        label: String,
    ) {
        builder.append(LEGEND_SEPARATOR)
        val start = builder.length
        builder.append("\u00A0")
        builder.setSpan(ColorSwatchSpan(color, swatchSize, swatchGap), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        builder.append(label)
    }

    internal fun formatResultText(state: FillerUiState): String? {
        val message = state.outcome?.let(::messageFor) ?: return null
        if (state.running) return null
        val completedPasses = state.lastRun?.completedPasses ?: 0
        val line = if (state.outcome == FillerOutcome.DONE && completedPasses > 1) {
            context.getString(R.string.filler_result_done_passes, size(state.writtenBytes), completedPasses)
        } else {
            context.getString(message, size(state.writtenBytes))
        }
        return listOfNotNull(line, runStatsFor(state)).joinToString("\n")
    }

    /** Duration and average speed of the run that just ended; the written amount joins them where the line above lacks it. */
    private fun runStatsFor(state: FillerUiState): String? {
        val run = state.lastRun ?: return null
        val duration = formatDuration(run.durationMillis)
        val speed = speedText(run.averageBytesPerSecond)
        return if (state.outcome == FillerOutcome.DONE) {
            context.getString(R.string.filler_run_stats_time, duration, speed)
        } else {
            context.getString(R.string.filler_run_stats, size(run.writtenBytes), duration, speed)
        }
    }

    private fun formatDuration(millis: Long): String =
        DateUtils.formatElapsedTime((millis + MILLIS_PER_SECOND / 2) / MILLIS_PER_SECOND)

    private fun speedText(bytesPerSecond: Long?): String =
        bytesPerSecond?.let { context.getString(R.string.filler_speed_value, size(it)) }
            ?: context.getString(R.string.filler_speed_none)

    fun confirmStart(state: FillerUiState, onConfirmed: () -> Unit) {
        val place = state.place ?: return
        showFillConfirmDialog(
            place = place,
            isAppFolder = state.usingAppFolder,
            plannedBytes = state.passPlanBytes,
            remainingFreeBytes = state.passRemainingFreeBytes,
            passCount = state.passCount,
            positiveLabel = R.string.filler_confirm_positive,
            onConfirmed = onConfirmed,
        )
    }

    /** Confirms the remaining byte count and effective remaining free space before resuming an interrupted run (FILLER-0225, FILLER-0223). */
    fun confirmResume(state: FillerUiState, onConfirmed: () -> Unit) {
        val pending = state.pending ?: return
        if (!state.canResume) return
        showFillConfirmDialog(
            place = pending,
            isAppFolder = pending.isAppFolder,
            plannedBytes = state.resumeRemainingBytes,
            remainingFreeBytes = state.resumeRemainingFreeBytes,
            passCount = 1,
            positiveLabel = R.string.filler_resume,
            onConfirmed = onConfirmed,
        )
    }

    private fun showFillConfirmDialog(
        place: FillerPlace,
        isAppFolder: Boolean,
        plannedBytes: Long,
        remainingFreeBytes: Long,
        passCount: Int,
        @StringRes positiveLabel: Int,
        onConfirmed: () -> Unit,
    ) {
        val message = buildConfirmMessage(place, isAppFolder, plannedBytes, remainingFreeBytes, passCount)
        // help-surface: FillerConfirmDialog
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.filler_confirm_title)
            .setMessage(message)
            .setPositiveButton(positiveLabel) { _, _ -> onConfirmed() }
            .setNegativeButton(R.string.cancel, null)
            .showBoundToHost(context)
    }

    /** Builds the confirmation text with unstyled summary and theme-aware warning spans (FILLER-0265). */
    internal fun buildConfirmMessage(
        place: FillerPlace,
        isAppFolder: Boolean,
        plannedBytes: Long,
        remainingFreeBytes: Long,
        passCount: Int,
    ): CharSequence {
        val summary = if (passCount > 1) {
            val totalPlanned = combinedPassBytes(plannedBytes, passCount)
            if (isAppFolder) {
                context.getString(
                    R.string.filler_confirm_message_app_folder_multipass,
                    passCount,
                    size(plannedBytes),
                    size(totalPlanned),
                    volumeLabel(place),
                    reserveSize(remainingFreeBytes),
                )
            } else {
                context.getString(
                    R.string.filler_confirm_message_multipass,
                    passCount,
                    size(plannedBytes),
                    size(totalPlanned),
                    place.folderName,
                    volumeLabel(place),
                    reserveSize(remainingFreeBytes),
                )
            }
        } else if (isAppFolder) {
            context.getString(
                R.string.filler_confirm_message_app_folder,
                size(plannedBytes),
                volumeLabel(place),
                reserveSize(remainingFreeBytes),
            )
        } else {
            context.getString(
                R.string.filler_confirm_message,
                size(plannedBytes),
                place.folderName,
                volumeLabel(place),
                reserveSize(remainingFreeBytes),
            )
        }
        val warnings = buildList {
            if (passCount > 1) add(context.getString(R.string.filler_confirm_wear))
            if (remainingFreeBytes < FILLER_RESERVE_BYTES) {
                add(context.getString(R.string.filler_confirm_reserve_lowered, reserveSize(FILLER_RESERVE_BYTES)))
            }
        }
        val builder = SpannableStringBuilder(summary)
        if (warnings.isEmpty()) return builder
        val warningColor = MaterialColors.getColor(
            context,
            androidx.appcompat.R.attr.colorError,
            ContextCompat.getColor(context, R.color.m3_error),
        )
        val density = context.resources.displayMetrics.density
        val stripeWidth = (WARNING_STRIPE_DP * density).roundToInt().coerceAtLeast(1)
        val gapWidth = (WARNING_GAP_DP * density).roundToInt().coerceAtLeast(1)
        for (warning in warnings) {
            builder.append("\n\n")
            val start = builder.length
            builder.append(warning)
            val end = builder.length
            builder.setSpan(ForegroundColorSpan(warningColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            builder.setSpan(
                WarningBarSpan(warningColor, stripeWidth, gapWidth),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return builder
    }

    /** Set without a user gesture, so the activity's listener, which forwards user moves only, stays quiet. */
    private fun renderReserveSlider(state: FillerUiState) {
        val slider = binding.sliderFillerReserve
        slider.isVisible = !state.running
        binding.layoutFillerReserveLabels.isVisible = !state.running
        val stop = reserveChoices.indexOf(state.reserveBytes).takeIf { it >= 0 } ?: reserveChoices.lastIndex
        if (slider.value.toInt() != stop) slider.value = stop.toFloat()
    }

    /** Whether the Fill options block is open; a view-only choice, so it lives here and not in the run state. */
    var optionsExpanded = false

    private fun installOptionsAccessibility() {
        ViewCompat.setAccessibilityDelegate(
            binding.btnFillerOptions,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.addAction(
                        if (optionsExpanded) {
                            AccessibilityNodeInfoCompat.ACTION_COLLAPSE
                        } else {
                            AccessibilityNodeInfoCompat.ACTION_EXPAND
                        },
                    )
                }

                override fun performAccessibilityAction(
                    host: View,
                    action: Int,
                    args: Bundle?,
                ): Boolean {
                    val toggle = (action == AccessibilityNodeInfoCompat.ACTION_EXPAND && !optionsExpanded) ||
                        (action == AccessibilityNodeInfoCompat.ACTION_COLLAPSE && optionsExpanded)
                    if (toggle) return host.performClick()
                    return super.performAccessibilityAction(host, action, args)
                }
            },
        )
    }

    private fun updateOptionsCue() {
        if (lastOptionsExpanded == optionsExpanded) return
        lastOptionsExpanded = optionsExpanded
        binding.btnFillerOptions.setIconResource(optionsIconRes(optionsExpanded))
        binding.btnFillerOptions.isActivated = optionsExpanded
    }

    /**
     * The Fill options block (FILLER-0116): pass count, amount per pass and the line that names a capped or an invalid
     * amount. Sliders and the custom field are set without a user gesture, so the activity's listeners stay quiet.
     */
    private fun renderOptions(state: FillerUiState) {
        binding.btnFillerOptions.isVisible = !state.running
        binding.fillerOptionsGroup.isVisible = optionsExpanded && !state.running
        updateOptionsCue()
        binding.txtFillerPasses.text = context.getString(R.string.filler_passes, state.passCount)
        if (binding.sliderFillerPasses.value.toInt() != state.passCount) {
            binding.sliderFillerPasses.value = state.passCount.toFloat()
        }
        val limit = state.fillLimitBytes
        val presetIndex = limit?.let { FillerUiState.FILL_LIMIT_PRESETS_BYTES.indexOf(it) }
        val stop = when {
            limit == null -> AMOUNT_ALL_STOP
            presetIndex != null && presetIndex >= 0 -> presetIndex
            else -> AMOUNT_CUSTOM_STOP
        }
        if (binding.sliderFillerAmount.value.toInt() != stop && !customChosen) {
            binding.sliderFillerAmount.value = stop.toFloat()
        }
        val custom = customChosen || stop == AMOUNT_CUSTOM_STOP
        binding.tilFillerCustomAmount.isVisible = custom
        binding.txtFillerAmount.text = when {
            custom -> context.getString(R.string.filler_amount_custom)
            limit == null -> context.getString(R.string.filler_amount_all)
            else -> context.getString(R.string.filler_amount_value, size(limit))
        }
        val free = ((state.availableBytes ?: 0) - state.reserveBytes).coerceAtLeast(0)
        val invalid = limit == 0L
        if (invalid) {
            val errorText = context.getString(R.string.filler_amount_invalid)
            if (binding.tilFillerCustomAmount.error?.toString() != errorText) {
                binding.tilFillerCustomAmount.error = errorText
            }
        } else if (binding.tilFillerCustomAmount.error != null || binding.tilFillerCustomAmount.isErrorEnabled) {
            binding.tilFillerCustomAmount.error = null
            binding.tilFillerCustomAmount.isErrorEnabled = false
        }
        val note = if (!invalid && limit != null && free > 0 && limit > free) {
            context.getString(R.string.filler_amount_capped, size(free))
        } else {
            null
        }
        binding.txtFillerAmountNote.isVisible = note != null
        binding.txtFillerAmountNote.text = note
    }

    /** True once the user picked the Custom stop, so the field stays open while its text is still empty. */
    var customChosen = false

    /** The limit a stop of the amount slider stands for; null is all free space. */
    fun limitForStop(stop: Int, customLimit: () -> Long): Long? = when (stop) {
        AMOUNT_ALL_STOP -> null
        AMOUNT_CUSTOM_STOP -> customLimit()
        else -> FillerUiState.FILL_LIMIT_PRESETS_BYTES[stop]
    }

    fun isCustomStop(stop: Int): Boolean = stop == AMOUNT_CUSTOM_STOP

    /** The amount slider's stop label: the presets, Custom, All - "all free space" sits at the full end (FILLER-0158). */
    fun amountLabel(stop: Int): String = when (stop) {
        AMOUNT_ALL_STOP -> context.getString(R.string.filler_amount_label_all)
        AMOUNT_CUSTOM_STOP -> context.getString(R.string.filler_amount_label_custom)
        else -> size(FillerUiState.FILL_LIMIT_PRESETS_BYTES[stop])
    }

    private fun renderRun(state: FillerUiState) {
        binding.fillerRunGroup.isVisible = state.running
        if (!state.running) return
        val planned = state.plannedBytes.coerceAtLeast(1)
        binding.progressFiller.max = PROGRESS_SCALE
        binding.progressFiller.setProgressCompat((state.writtenBytes * PROGRESS_SCALE / planned).toInt(), true)
        val progress = context.getString(R.string.filler_progress, size(state.writtenBytes), size(state.plannedBytes))
        binding.txtFillerProgress.text = if (state.passCount > 1 && state.currentPass > 0) {
            context.getString(R.string.filler_pass_progress, state.currentPass, state.passCount) + "\n" + progress
        } else {
            progress
        }
        binding.txtFillerEstimate.text = state.remainingMillis?.let {
            context.getString(R.string.filler_estimate, state.percentDone, DateUtils.formatElapsedTime(secondsFor(it)))
        } ?: context.getString(R.string.filler_estimate_calculating, state.percentDone)
        binding.txtFillerSpeed.text = state.bytesPerSecond?.let {
            context.getString(R.string.filler_speed_line, speedText(it))
        } ?: context.getString(R.string.filler_speed_calculating)
    }

    /** Rounded up, so the last second shows 00:01 and the line never reads 00:00 while bytes are still going. */
    private fun secondsFor(millis: Long): Long = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND

    private fun renderCleanup(state: FillerUiState) {
        val pending = state.pending
        binding.fillerCleanupGroup.isVisible = pending != null && !state.running
        pending?.let {
            val where = pendingPlaceLabel(it)
            // A connected storage offers to fill the rest; a disconnected one has only the deletion left (S0049).
            binding.txtFillerCleanupStatus.text = when {
                state.pendingAccessible && state.pendingWrittenBytes > 0L ->
                    context.getString(R.string.filler_pending_resume_sized, size(state.pendingWrittenBytes), where)
                state.pendingAccessible ->
                    context.getString(R.string.filler_pending_resume, where)
                else ->
                    context.getString(R.string.filler_pending_cleanup, where)
            }
        }
        binding.btnFillerResume.isVisible = state.canResume
        binding.btnFillerRetryCleanup.isEnabled = state.canChangeFolder
    }

    internal fun pendingPlaceLabel(place: FillerPlace): String = when {
        place.isAppFolder -> context.getString(R.string.filler_location_app_folder, volumeLabel(place))
        place.folderName.isBlank() ||
            place.folderName.equals(place.volumeName, ignoreCase = true) ||
            place.folderName.equals(place.target.volumeId, ignoreCase = true) -> volumeLabel(place)
        else -> context.getString(R.string.filler_location, place.folderName, volumeLabel(place))
    }

    /** An unnamed or unmounted primary volume carries its raw id as a name; say it in the app's language. */
    private fun volumeLabel(place: FillerPlace): String =
        if (place.target.volumeId.equals(StorageVolumeInfo.PRIMARY_VOLUME_ID, ignoreCase = true)) {
            context.getString(R.string.filler_volume_internal)
        } else {
            place.volumeName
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

    private fun size(bytes: Long): String = formatDisplayFileSize(
        bytes = bytes,
        zeroBytesText = { context.getString(R.string.filler_size_bytes, 0) },
        platformFormat = { Formatter.formatShortFileSize(context, it) },
    )

    private fun reserveSize(bytes: Long): String =
        ReserveLabelFormatter.format(context, bytes) { size(it) }

    internal companion object {
        const val PROGRESS_SCALE = 1000
        val AMOUNT_CUSTOM_STOP = FillerUiState.FILL_LIMIT_PRESETS_BYTES.size
        val AMOUNT_ALL_STOP = AMOUNT_CUSTOM_STOP + 1
        const val MILLIS_PER_SECOND = 1000L
        const val SWATCH_SIZE_DP = 10f
        const val SWATCH_GAP_DP = 4f
        const val WARNING_STRIPE_DP = 3f
        const val WARNING_GAP_DP = 8f
        const val LEGEND_SEPARATOR = " \u00B7"

        fun optionsIconRes(expanded: Boolean): Int =
            if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more

        fun formatStopNumber(stop: Int, locale: Locale): String = String.format(locale, "%d", stop)
    }
}

/** Draws a small rounded color square inline before a legend label, matching a [StorageGaugeView] segment. */
private class ColorSwatchSpan(
    private val color: Int,
    private val sizePx: Int,
    private val gapPx: Int,
) : ReplacementSpan() {
    private val rect = RectF()

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?,
    ): Int = sizePx + gapPx * 2

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        val savedColor = paint.color
        val savedStyle = paint.style
        val centerY = y + (paint.ascent() + paint.descent()) / 2f
        val half = sizePx / 2f
        val radius = sizePx * CORNER_RATIO
        // Centred between two equal gaps, so the square stays apart from its label in left-to-right and right-to-left text.
        rect.set(x + gapPx, centerY - half, x + gapPx + sizePx, centerY + half)
        paint.color = color
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.color = savedColor
        paint.style = savedStyle
    }

    private companion object {
        const val CORNER_RATIO = 0.25f
    }
}

/** Draws a subtle leading vertical bar beside a warning paragraph on API 24+ in both LTR and RTL text (FILLER-0265). */
internal class WarningBarSpan(
    private val color: Int,
    private val stripeWidthPx: Int,
    private val gapWidthPx: Int,
) : LeadingMarginSpan {
    override fun getLeadingMargin(first: Boolean): Int = stripeWidthPx + gapWidthPx

    override fun drawLeadingMargin(
        canvas: Canvas,
        paint: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout,
    ) {
        val savedStyle = paint.style
        val savedColor = paint.color
        paint.style = Paint.Style.FILL
        paint.color = color
        val left = if (dir >= 0) x.toFloat() else (x - stripeWidthPx).toFloat()
        val right = if (dir >= 0) (x + stripeWidthPx).toFloat() else x.toFloat()
        canvas.drawRect(left, top.toFloat(), right, bottom.toFloat(), paint)
        paint.style = savedStyle
        paint.color = savedColor
    }
}

/** Keeps the formatted number and its size unit together on one line (FILLER-0222). */
internal fun formatNonBreakingFileSize(formatted: String): String = formatted.replace(' ', '\u00A0')

/** Formats byte counts using a localized zero-byte resource and non-breaking spaces (FILLER-0265). */
internal fun formatDisplayFileSize(
    bytes: Long,
    zeroBytesText: () -> String,
    platformFormat: (Long) -> String,
): String = formatNonBreakingFileSize(
    if (bytes == 0L) zeroBytesText() else platformFormat(bytes),
)

/** Overflow-safe combined byte estimate for multi-pass confirmation text (FILLER-0265). */
internal fun combinedPassBytes(perPassBytes: Long, passCount: Int): Long {
    if (passCount <= 1 || perPassBytes <= 0L) return perPassBytes.coerceAtLeast(0L)
    val maxPerPass = Long.MAX_VALUE / passCount
    return if (perPassBytes >= maxPerPass) Long.MAX_VALUE else perPassBytes * passCount
}
