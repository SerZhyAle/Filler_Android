package com.sza.filler.ui.schedule

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.sza.filler.R
import com.sza.filler.core.orientation.isShortLandscape
import com.sza.filler.core.orientation.isWideLayout
import com.sza.filler.core.util.AppDateTimeFormatter
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.databinding.DialogScheduledOperationBinding
import com.sza.filler.domain.filler.FILLER_MIN_RESERVE_BYTES
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.ui.common.dialog.DialogOverflowHelper
import com.sza.filler.ui.common.dialog.DialogWindowSizer
import com.sza.filler.ui.common.placeLabel
import com.sza.filler.ui.filler.FillerUiState
import com.sza.filler.ui.filler.formatNonBreakingFileSize
import com.sza.filler.ui.help.DialogHelpEntryManager
import com.sza.filler.util.showBoundToHost
import java.util.Calendar
import kotlin.math.ceil

// Ported from FastMediaSorter (ui/scheduledops/ScheduledOperationDialog.kt, FILL_FREE_SPACE fields only; S1009,
// S4522, S5341; FILLER-0085, FILLER-0120). Deliberate differences:
// - Filler-only form (folder dropdown + SAF Local folder picker, HH:MM start time, Hours:Minutes interval + live
//   next-run preview, per-schedule FILLER-RESERVE slider, and Silent Mode toggle; omits AUTO_SORT_RULES and other
//   FastMediaSorter operation types);
// - onSave passes FillScheduleDraft to the host, which checks writability and shows confirmation before saving.
// - no bg_rename_dialog window background: the dialog keeps this app's own theme background (FILLER-0194).
// - uses MaterialTimePicker (themed and localized by the app's Material 3 theme and locale) and syncs floor-adjusted
//   interval inputs back into the form before confirmation (FILLER-0229).
// - shows reserve slider stop labels, unified SettingsToggleRow options, and a labeled "Repeat every" interval picker
//   with a 15-minute minimum note (FILLER-0266).
// - uses a two-line folder dropdown row layout (FILLER-0267).
// - adapts title/hint scaling, stacks landscape time/interval columns on narrow large-font windows, keeps
//   persistent scroll cues, and falls back to vertical single-line action buttons when cramped (FILLER-0274).

class ScheduledOperationDialog(
    context: Context,
    private val options: List<FolderOption>,
    private val existing: FillSchedule? = null,
    private val onPickLocalFolder: () -> Unit,
    private val onSave: (FillScheduleDraft) -> Unit,
    // help-surface: ScheduleEditorDialog
) : Dialog(context) {

    private lateinit var b: DialogScheduledOperationBinding

    private var selectedLocation: String? = null
    private var selectedLabel: String? = null
    private var stagedFolderPath: String? = null
    private var stagedFolderLabel: String? = null
    private var sourceTouched = false
    private var selectedReserveBytes: Long = FILLER_RESERVE_BYTES
    private var suppressPreviewUpdates = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = DialogScheduledOperationBinding.inflate(layoutInflater)
        setContentView(b.root)
        val wideLayout = context.isWideLayout()
        val height = if (wideLayout) {
            DialogWindowSizer.resolveBoundedHeightPx(context, WIDE_HEIGHT_FRACTION)
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        DialogWindowSizer.applyTo(this, height, wide = wideLayout)
        adaptForFontScaleAndViewport(wideLayout)

        setupDropdown()
        setupReserveSlider()
        setupNextRunPreview()
        populateInitialValues()
        setupTimePicker()
        setupIntervalPicker()
        setupSaveButtonState()

        b.btnCancel.setOnClickListener { dismiss() }
        b.btnSave.setOnClickListener { trySaveFill() }
    }

    override fun onStart() {
        super.onStart()
        DialogHelpEntryManager.attach(this, HELP_SURFACE_ID)
    }

    private fun adaptForFontScaleAndViewport(wideLayout: Boolean) {
        val resources = context.resources
        DialogOverflowHelper.enablePersistentScrollCue(
            b.scrollScheduleForm,
            resources.getDimensionPixelSize(R.dimen.scroll_fade_length),
        )
        val config = resources.configuration
        val isLargeFont = config.fontScale > LARGE_FONT_SCALE_THRESHOLD
        val isShortLandscape = config.isShortLandscape()
        if (isLargeFont) {
            val titleDp = if (isShortLandscape) SHORT_LANDSCAPE_TITLE_DP else LARGE_FONT_TITLE_DP
            b.tvDialogTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, titleDp)
            listOf(b.tilStartHour, b.tilStartMinute, b.tilIntervalHours, b.tilIntervalMinutes).forEach { field ->
                field.setHintTextAppearance(R.style.TextAppearance_Filler_InputHint_LargeFont)
            }
            val row = b.layoutTimeAndIntervalRow
            val startCol = b.layoutStartTimeColumn
            val intervalCol = b.layoutIntervalColumn
            if (row != null && startCol != null && intervalCol != null) {
                val dialogWidthPx = DialogWindowSizer.resolveWidthPx(resources, wide = wideLayout)
                val minTwoColPx = (TWO_COLUMN_LARGE_FONT_MIN_WIDTH_DP * resources.displayMetrics.density).toInt()
                if (dialogWidthPx < minTwoColPx) {
                    row.orientation = LinearLayout.VERTICAL
                    startCol.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                    intervalCol.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginStart = 0
                    }
                }
            }
        }
        setupAdaptiveActionButtons()
    }

    private fun setupAdaptiveActionButtons() {
        val row = b.layoutActionButtons
        val cancelBtn = b.btnCancel
        val saveBtn = b.btnSave
        val normalGap = context.resources.getDimensionPixelSize(R.dimen.dialog_action_button_gap)
        val compactGap = context.resources.getDimensionPixelSize(R.dimen.dialog_button_bar_gap)
        val defaultMaxSpCancel = (cancelBtn.textSize / context.resources.displayMetrics.scaledDensity).toInt()
        val defaultMaxSpSave = (saveBtn.textSize / context.resources.displayMetrics.scaledDensity).toInt()
        var appliedState = -1
        var appliedAutoSize = false

        fun applyLayoutIfNeeded() {
            val available = row.width - row.paddingLeft - row.paddingRight
            if (available <= 0) return
            val cancelNeed = measureSingleLineButtonWidth(cancelBtn)
            val saveNeed = measureSingleLineButtonWidth(saveBtn)
            val desiredState = when {
                cancelNeed + normalGap + saveNeed <= available -> ACTION_BAR_HORIZONTAL_NORMAL
                cancelNeed + compactGap + saveNeed <= available -> ACTION_BAR_HORIZONTAL_COMPACT
                else -> ACTION_BAR_VERTICAL_STACK
            }
            val needAutoSize = desiredState == ACTION_BAR_VERTICAL_STACK &&
                (cancelNeed > available || saveNeed > available)
            if (desiredState == appliedState && needAutoSize == appliedAutoSize) return
            appliedState = desiredState
            appliedAutoSize = needAutoSize

            when (desiredState) {
                ACTION_BAR_HORIZONTAL_NORMAL, ACTION_BAR_HORIZONTAL_COMPACT -> {
                    val gap = if (desiredState == ACTION_BAR_HORIZONTAL_NORMAL) normalGap else compactGap
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.END
                    if (row.getChildAt(0) !== cancelBtn || row.getChildAt(1) !== saveBtn) {
                        row.removeAllViews()
                        row.addView(cancelBtn)
                        row.addView(saveBtn)
                    }
                    cancelBtn.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                    saveBtn.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginStart = gap
                    }
                    TextViewCompat.setAutoSizeTextTypeWithDefaults(cancelBtn, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE)
                    TextViewCompat.setAutoSizeTextTypeWithDefaults(saveBtn, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE)
                }
                else -> {
                    row.orientation = LinearLayout.VERTICAL
                    row.gravity = Gravity.END
                    if (row.getChildAt(0) !== saveBtn || row.getChildAt(1) !== cancelBtn) {
                        row.removeAllViews()
                        row.addView(saveBtn)
                        row.addView(cancelBtn)
                    }
                    saveBtn.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                    cancelBtn.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        topMargin = compactGap
                    }
                    if (needAutoSize) {
                        applyUniformAutoSize(cancelBtn, defaultMaxSpCancel)
                        applyUniformAutoSize(saveBtn, defaultMaxSpSave)
                    } else {
                        TextViewCompat.setAutoSizeTextTypeWithDefaults(cancelBtn, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE)
                        TextViewCompat.setAutoSizeTextTypeWithDefaults(saveBtn, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE)
                    }
                }
            }
        }

        row.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft || appliedState == -1) {
                row.post {
                    if (row.isAttachedToWindow) applyLayoutIfNeeded()
                }
            }
        }
    }

    private fun measureSingleLineButtonWidth(button: MaterialButton): Int {
        val label = button.text?.toString().orEmpty()
        val textWidth = ceil(button.paint.measureText(label)).toInt()
        return maxOf(textWidth + button.compoundPaddingLeft + button.compoundPaddingRight, button.minimumWidth)
    }

    private fun applyUniformAutoSize(button: MaterialButton, maxSp: Int) {
        if (maxSp > ACTION_BUTTON_MIN_SP) {
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                button,
                ACTION_BUTTON_MIN_SP,
                maxSp,
                1,
                TypedValue.COMPLEX_UNIT_SP,
            )
        }
    }

    private fun setupDropdown() {
        val localFolderLabel = context.getString(R.string.scheduled_ops_local_folder)
        val sourceNames = listOf(localFolderLabel) + options.map { it.label }
        b.actvSource.setAdapter(ArrayAdapter(context, R.layout.item_schedule_folder_dropdown, sourceNames))
        b.actvSource.setOnItemClickListener { _, _, pos, _ ->
            if (pos == 0) {
                b.actvSource.setText(selectedLabel.orEmpty(), false)
                onPickLocalFolder()
            } else {
                val picked = options.getOrNull(pos - 1)
                stagedFolderPath = null
                stagedFolderLabel = null
                selectedLocation = picked?.location
                selectedLabel = picked?.label
                b.actvSource.setText(picked?.label.orEmpty(), false)
                updateSaveButtonState()
            }
        }
    }

    private fun setupReserveSlider() {
        val stops = FillerUiState.RESERVE_CHOICES_BYTES
        b.sliderReserve.valueFrom = 0f
        b.sliderReserve.valueTo = stops.lastIndex.toFloat()
        b.sliderReserve.stepSize = 1f
        b.sliderReserve.setLabelFormatter { stop ->
            val index = stop.toInt().coerceIn(0, stops.lastIndex)
            formatReserveSize(stops[index])
        }
        b.txtReserveMin.text = formatReserveSize(stops.first())
        b.txtReserveMid.text = formatReserveSize(stops[stops.size / 2])
        b.txtReserveMax.text = formatReserveSize(stops.last())
        b.sliderReserve.addOnChangeListener(
            Slider.OnChangeListener { _, stop, fromUser ->
                if (fromUser) {
                    val index = stop.toInt().coerceIn(0, stops.lastIndex)
                    selectedReserveBytes = stops[index]
                    renderReserveLabel()
                }
            },
        )
    }

    private fun populateInitialValues() {
        val op = existing
        if (op == null) {
            val defaultOption = options.firstOrNull()
            selectedLocation = defaultOption?.location
            selectedLabel = defaultOption?.label
            b.actvSource.setText(defaultOption?.label.orEmpty(), false)
            val now = Calendar.getInstance()
            b.etStartHour.setText(now.get(Calendar.HOUR_OF_DAY).toString())
            b.etStartMinute.setText(now.get(Calendar.MINUTE).toString().padStart(2, '0'))
            b.etIntervalHours.setText(FillScheduleSlots.DEFAULT_INTERVAL_HOURS.toString())
            b.etIntervalMinutes.setText(FillScheduleSlots.DEFAULT_INTERVAL_MINUTES.toString().padStart(2, '0'))
            selectedReserveBytes = FILLER_RESERVE_BYTES
            b.switchSilentMode.isChecked = false
            b.switchOnlyWhileCharging.isChecked = true
            b.switchSkipOnLowBattery.isChecked = false
        } else {
            b.tvDialogTitle.setText(R.string.schedule_edit)
            val existingOption = options.firstOrNull { it.location == op.location }
            val fallbackLabel = context.placeLabel(op.folderName, op.volumeName)
            selectedLocation = op.location
            selectedLabel = existingOption?.label ?: fallbackLabel
            b.actvSource.setText(selectedLabel.orEmpty(), false)
            b.etStartHour.setText(op.startTimeHour.toString())
            b.etStartMinute.setText(op.startTimeMinute.toString().padStart(2, '0'))
            b.etIntervalHours.setText(op.intervalHours.toString())
            b.etIntervalMinutes.setText(op.intervalMinutes.toString().padStart(2, '0'))
            selectedReserveBytes = nearestReserveStop(op.reserveBytes)
            b.switchSilentMode.isChecked = op.silentMode
            b.switchOnlyWhileCharging.isChecked = op.onlyWhileCharging
            b.switchSkipOnLowBattery.isChecked = op.skipOnLowBattery
        }
        applyReserveSelection()
        updateNextRunPreview()
    }

    private fun nearestReserveStop(bytes: Long): Long {
        val stops = FillerUiState.RESERVE_CHOICES_BYTES
        if (bytes in stops) return bytes
        val clamped = bytes.coerceAtLeast(FILLER_MIN_RESERVE_BYTES)
        return stops.minByOrNull { kotlin.math.abs(it - clamped) } ?: FILLER_RESERVE_BYTES
    }

    private fun applyReserveSelection() {
        val stops = FillerUiState.RESERVE_CHOICES_BYTES
        val index = stops.indexOf(selectedReserveBytes).takeIf { it >= 0 } ?: stops.lastIndex
        selectedReserveBytes = stops[index]
        if (b.sliderReserve.value.toInt() != index) {
            b.sliderReserve.value = index.toFloat()
        }
        renderReserveLabel()
    }

    private fun renderReserveLabel() {
        b.tvReserveLabel.text = context.getString(
            R.string.filler_reserve,
            formatReserveSize(selectedReserveBytes),
        )
    }

    private fun formatReserveSize(bytes: Long): String =
        formatNonBreakingFileSize(Formatter.formatShortFileSize(context, bytes))

    override fun onSaveInstanceState(): Bundle = super.onSaveInstanceState().apply {
        putString(STATE_SELECTED_LOCATION, selectedLocation)
        putString(STATE_SELECTED_LABEL, selectedLabel)
        putString(STATE_STAGED_PATH, stagedFolderPath)
        putString(STATE_STAGED_LABEL, stagedFolderLabel)
        putLong(STATE_RESERVE_BYTES, selectedReserveBytes)
        putBoolean(STATE_SILENT_MODE, b.switchSilentMode.isChecked)
        putBoolean(STATE_ONLY_CHARGING, b.switchOnlyWhileCharging.isChecked)
        putBoolean(STATE_SKIP_LOW_BATTERY, b.switchSkipOnLowBattery.isChecked)
        putBoolean(STATE_SOURCE_TOUCHED, sourceTouched)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        selectedLocation = savedInstanceState.getString(STATE_SELECTED_LOCATION)
        selectedLabel = savedInstanceState.getString(STATE_SELECTED_LABEL)
        stagedFolderPath = savedInstanceState.getString(STATE_STAGED_PATH)
        stagedFolderLabel = savedInstanceState.getString(STATE_STAGED_LABEL)
        selectedReserveBytes = nearestReserveStop(savedInstanceState.getLong(STATE_RESERVE_BYTES, FILLER_RESERVE_BYTES))
        b.switchSilentMode.isChecked = savedInstanceState.getBoolean(STATE_SILENT_MODE, false)
        b.switchOnlyWhileCharging.isChecked = savedInstanceState.getBoolean(STATE_ONLY_CHARGING, false)
        b.switchSkipOnLowBattery.isChecked = savedInstanceState.getBoolean(STATE_SKIP_LOW_BATTERY, false)
        sourceTouched = savedInstanceState.getBoolean(STATE_SOURCE_TOUCHED, false)
        (stagedFolderLabel ?: selectedLabel)?.let { label ->
            b.actvSource.setText(label, false)
        }
        applyReserveSelection()
        updateNextRunPreview()
        updateSaveButtonState()
    }

    fun onLocalFolderPicked(location: String, place: FillerPlace) {
        val label = context.placeLabel(place.folderName, place.volumeName)
        stagedFolderPath = location
        stagedFolderLabel = label
        selectedLocation = location
        selectedLabel = label
        b.actvSource.setText(label, false)
        updateSaveButtonState()
    }

    private fun setupSaveButtonState() {
        b.actvSource.doAfterTextChanged {
            if (b.actvSource.hasFocus()) sourceTouched = true
            updateSaveButtonState()
        }
        val previous = b.actvSource.onFocusChangeListener
        b.actvSource.setOnFocusChangeListener { v, hasFocus ->
            previous?.onFocusChange(v, hasFocus)
            if (!hasFocus) {
                sourceTouched = true
                updateSaveButtonState()
            }
        }
        updateSaveButtonState()
    }

    private fun updateSaveButtonState() {
        val hasLocation = !selectedLocation.isNullOrBlank() && !b.actvSource.text.isNullOrBlank()
        b.tilSource.error = if (!hasLocation && sourceTouched) {
            context.getString(R.string.scheduled_ops_error_source_required)
        } else {
            null
        }
        b.btnSave.isEnabled = hasLocation
    }

    private fun setupTimePicker() {
        val existingPicker = context.findFragmentActivity()
            ?.supportFragmentManager
            ?.findFragmentByTag(TIME_PICKER_TAG) as? MaterialTimePicker // help-surface: SystemTimePicker
        existingPicker?.let(::attachTimePickerListener)

        b.btnPickTime.setOnClickListener {
            val fragmentManager = context.findFragmentActivity()?.supportFragmentManager ?: return@setOnClickListener
            if (fragmentManager.isStateSaved || fragmentManager.findFragmentByTag(TIME_PICKER_TAG) != null) {
                return@setOnClickListener
            }
            val hour = b.etStartHour.text.toString().toIntOrNull()?.coerceIn(0, 23)
                ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val minute = b.etStartMinute.text.toString().toIntOrNull()?.coerceIn(0, 59)
                ?: Calendar.getInstance().get(Calendar.MINUTE)
            val timeFormat = if (AppDateTimeFormatter.use24HourClock(context)) {
                TimeFormat.CLOCK_24H
            } else {
                TimeFormat.CLOCK_12H
            }
            // help-surface: SystemTimePicker
            val picker = MaterialTimePicker.Builder()
                .setTimeFormat(timeFormat)
                .setHour(hour)
                .setMinute(minute)
                .setTitleText(R.string.scheduled_ops_starting_from)
                .setPositiveButtonText(R.string.ok)
                .setNegativeButtonText(R.string.cancel)
                .build()
            attachTimePickerListener(picker)
            picker.show(fragmentManager, TIME_PICKER_TAG)
        }
    }

    // help-surface: SystemTimePicker
    private fun attachTimePickerListener(picker: MaterialTimePicker) {
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener {
            b.etStartHour.setText(picker.hour.toString())
            b.etStartMinute.setText(picker.minute.toString().padStart(2, '0'))
        }
    }

    private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findFragmentActivity()
        else -> null
    }

    private fun setupIntervalPicker() {
        b.btnPickInterval.setOnClickListener {
            val currentHours = b.etIntervalHours.text.toString().toIntOrNull()
                ?: FillScheduleSlots.DEFAULT_INTERVAL_HOURS
            val currentMinutes = b.etIntervalMinutes.text.toString().toIntOrNull()
                ?: FillScheduleSlots.DEFAULT_INTERVAL_MINUTES

            val pickerViews = buildIntervalPickerViews(context, currentHours, currentMinutes)

            // help-surface: ScheduleIntervalDialog
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.scheduled_ops_repeat_every)
                .setView(pickerViews.container)
                .setPositiveButton(R.string.ok) { _, _ ->
                    b.etIntervalHours.setText(pickerViews.hoursPicker.value.toString())
                    b.etIntervalMinutes.setText(pickerViews.minutesPicker.value.toString().padStart(2, '0'))
                }
                .setNegativeButton(R.string.cancel, null)
                .showBoundToHost(context)
        }
    }

    private fun setupNextRunPreview() {
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (!suppressPreviewUpdates) updateNextRunPreview()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        b.etStartHour.addTextChangedListener(watcher)
        b.etStartMinute.addTextChangedListener(watcher)
        b.etIntervalHours.addTextChangedListener(watcher)
        b.etIntervalMinutes.addTextChangedListener(watcher)
    }

    private fun updateNextRunPreview() {
        val startHour = b.etStartHour.text.toString().toIntOrNull()?.coerceIn(0, 23) ?: return
        val startMinute = b.etStartMinute.text.toString().toIntOrNull()?.coerceIn(0, 59) ?: return
        val rawHours = b.etIntervalHours.text.toString().toIntOrNull() ?: 0
        val rawMinutes = b.etIntervalMinutes.text.toString().toIntOrNull() ?: 0
        val effective = FillScheduleSlots.resolveEffectiveInterval(rawHours, rawMinutes)

        val nextRunAt = FillScheduleSlots.computeNextRunAt(
            startHour,
            startMinute,
            effective.hours,
            effective.minutes,
            System.currentTimeMillis(),
        )
        val label = context.getString(R.string.scheduled_ops_next_run)
        val nextRunText = AppDateTimeFormatter.formatDateTimeWithWeekday(context, nextRunAt)
        b.tvNextRun.text = "$label $nextRunText"
        b.tvNextRun.visibility = View.VISIBLE
    }

    /** Enforces the interval floor, syncing adjusted values back into the form and notifying the user. */
    private fun readIntervalWithFloor(): Pair<Int, Int> {
        val rawHoursText = b.etIntervalHours.text.toString()
        val rawMinutesText = b.etIntervalMinutes.text.toString()
        val rawHours = rawHoursText.toIntOrNull() ?: 0
        val rawMinutes = rawMinutesText.toIntOrNull() ?: 0
        val effective = FillScheduleSlots.resolveEffectiveInterval(rawHours, rawMinutes)
        when (effective.adjustment) {
            FillScheduleSlots.IntervalAdjustment.ZERO_TO_ONE_HOUR ->
                Toast.makeText(context, R.string.scheduled_ops_interval_corrected_1h, Toast.LENGTH_SHORT).show()
            FillScheduleSlots.IntervalAdjustment.BELOW_MIN_TO_FIFTEEN_MINUTES ->
                Toast.makeText(context, R.string.scheduled_ops_interval_corrected_15, Toast.LENGTH_SHORT).show()
            FillScheduleSlots.IntervalAdjustment.NONE -> Unit
        }
        val formattedHours = effective.hours.toString()
        val formattedMinutes = effective.minutes.toString().padStart(2, '0')
        if (effective.adjustment != FillScheduleSlots.IntervalAdjustment.NONE ||
            rawHoursText != formattedHours ||
            rawMinutesText != formattedMinutes
        ) {
            suppressPreviewUpdates = true
            try {
                b.etIntervalHours.setText(formattedHours)
                b.etIntervalMinutes.setText(formattedMinutes)
            } finally {
                suppressPreviewUpdates = false
            }
            updateNextRunPreview()
        }
        return effective.hours to effective.minutes
    }

    private fun trySaveFill() {
        val location = stagedFolderPath ?: selectedLocation
        if (location.isNullOrBlank()) {
            sourceTouched = true
            updateSaveButtonState()
            Toast.makeText(context, R.string.scheduled_ops_error_source_required, Toast.LENGTH_SHORT).show()
            return
        }
        val startHour = b.etStartHour.text.toString().toIntOrNull()?.coerceIn(0, 23) ?: 0
        val startMinute = b.etStartMinute.text.toString().toIntOrNull()?.coerceIn(0, 59) ?: 0
        val (intervalHours, intervalMinutes) = readIntervalWithFloor()
        onSave(
            FillScheduleDraft(
                editingId = existing?.id,
                location = location,
                startTimeHour = startHour,
                startTimeMinute = startMinute,
                intervalHours = intervalHours,
                intervalMinutes = intervalMinutes,
                reserveBytes = selectedReserveBytes,
                silentMode = b.switchSilentMode.isChecked,
                onlyWhileCharging = b.switchOnlyWhileCharging.isChecked,
                skipOnLowBattery = b.switchSkipOnLowBattery.isChecked,
            ),
        )
    }

    private companion object {
        const val HELP_SURFACE_ID = "ScheduleEditorDialog"
        const val TIME_PICKER_TAG = "sched_fill_time_picker"
        const val WIDE_HEIGHT_FRACTION = 0.94
        const val LARGE_FONT_SCALE_THRESHOLD = 1.3f
        const val LARGE_FONT_TITLE_DP = 26f
        const val SHORT_LANDSCAPE_TITLE_DP = 22f
        const val TWO_COLUMN_LARGE_FONT_MIN_WIDTH_DP = 720
        const val ACTION_BUTTON_MIN_SP = 12
        const val ACTION_BAR_HORIZONTAL_NORMAL = 0
        const val ACTION_BAR_HORIZONTAL_COMPACT = 1
        const val ACTION_BAR_VERTICAL_STACK = 2
        const val STATE_SELECTED_LOCATION = "sched_fill_selected_location"
        const val STATE_SELECTED_LABEL = "sched_fill_selected_label"
        const val STATE_STAGED_PATH = "sched_fill_staged_path"
        const val STATE_STAGED_LABEL = "sched_fill_staged_label"
        const val STATE_RESERVE_BYTES = "sched_fill_reserve_bytes"
        const val STATE_SILENT_MODE = "sched_fill_silent_mode"
        const val STATE_ONLY_CHARGING = "sched_fill_only_charging"
        const val STATE_SKIP_LOW_BATTERY = "sched_fill_skip_low_battery"
        const val STATE_SOURCE_TOUCHED = "sched_fill_source_touched"
    }
}

private const val INTERVAL_PICKER_PADDING_DP = 24
private const val INTERVAL_PICKER_TOP_PADDING_DP = 12
private const val INTERVAL_PICKER_NOTE_TOP_MARGIN_DP = 8

internal data class IntervalPickerViews(
    val container: LinearLayout,
    val hoursHeader: TextView,
    val minutesHeader: TextView,
    val hoursPicker: NumberPicker,
    val minutesPicker: NumberPicker,
    val minIntervalNote: TextView,
)

/** Builds the labeled Hours/Minutes interval picker content and 15-minute minimum note (FILLER-0266). */
internal fun buildIntervalPickerViews(
    context: Context,
    currentHours: Int,
    currentMinutes: Int,
): IntervalPickerViews {
    val density = context.resources.displayMetrics.density
    val horizontalPad = (INTERVAL_PICKER_PADDING_DP * density).toInt()
    val topPad = (INTERVAL_PICKER_TOP_PADDING_DP * density).toInt()
    val noteTopMargin = (INTERVAL_PICKER_NOTE_TOP_MARGIN_DP * density).toInt()
    val secondaryColor = MaterialColors.getColor(
        context,
        com.google.android.material.R.attr.colorOnSurfaceVariant,
        ContextCompat.getColor(context, R.color.text_color_secondary),
    )

    val hoursLabel = context.getString(R.string.scheduled_ops_hours_hint)
    val minutesLabel = context.getString(R.string.scheduled_ops_minutes_hint)

    val hoursHeader = TextView(context).apply {
        text = hoursLabel
        gravity = Gravity.CENTER_HORIZONTAL
        TextViewCompat.setTextAppearance(this, R.style.TextAppearance_Filler_Item_Subtitle)
        setTextColor(secondaryColor)
    }
    val minutesHeader = TextView(context).apply {
        text = minutesLabel
        gravity = Gravity.CENTER_HORIZONTAL
        TextViewCompat.setTextAppearance(this, R.style.TextAppearance_Filler_Item_Subtitle)
        setTextColor(secondaryColor)
    }
    val hoursPicker = NumberPicker(context).apply {
        minValue = 0
        maxValue = FillScheduleSlots.MAX_INTERVAL_HOURS
        value = currentHours.coerceIn(0, FillScheduleSlots.MAX_INTERVAL_HOURS)
        wrapSelectorWheel = false
        contentDescription = hoursLabel
    }
    val minutesPicker = NumberPicker(context).apply {
        minValue = 0
        maxValue = 59
        value = currentMinutes.coerceIn(0, 59)
        wrapSelectorWheel = true
        contentDescription = minutesLabel
    }
    val hoursColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(hoursHeader, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(hoursPicker, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
    val minutesColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(minutesHeader, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(minutesPicker, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
    val wheelsRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false
        addView(hoursColumn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(minutesColumn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }
    val minIntervalNote = TextView(context).apply {
        text = context.getString(R.string.scheduled_ops_interval_corrected_15)
        gravity = Gravity.CENTER_HORIZONTAL
        TextViewCompat.setTextAppearance(this, R.style.TextAppearance_Filler_Item_Detail)
        setTextColor(secondaryColor)
    }
    val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(horizontalPad, topPad, horizontalPad, 0)
        addView(wheelsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(
            minIntervalNote,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = noteTopMargin
            },
        )
    }
    return IntervalPickerViews(container, hoursHeader, minutesHeader, hoursPicker, minutesPicker, minIntervalNote)
}
