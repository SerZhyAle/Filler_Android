package com.sza.filler.ui.schedule

import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.sza.filler.R
import com.sza.filler.core.orientation.isWideLayout
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.databinding.DialogScheduledOperationBinding
import com.sza.filler.domain.filler.FILLER_MIN_RESERVE_BYTES
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.ui.common.dialog.DialogWindowSizer
import com.sza.filler.ui.filler.FillerUiState
import com.sza.filler.ui.help.DialogHelpEntryManager
import com.sza.filler.util.showBoundToHost
import java.util.Calendar

// Ported from FastMediaSorter (ui/scheduledops/ScheduledOperationDialog.kt, FILL_FREE_SPACE fields only; S1009,
// S4522; FILLER-0085). Deliberate differences:
// - Filler-only form (folder dropdown + SAF Local folder picker, HH:MM start time, Hours:Minutes interval + live
//   next-run preview, per-schedule FILLER-RESERVE slider, and Silent Mode toggle);
// - onSave passes FillScheduleDraft to the host, which checks writability and shows confirmation before saving.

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = DialogScheduledOperationBinding.inflate(layoutInflater)
        setContentView(b.root)
        val height = if (context.isWideLayout()) {
            (context.resources.displayMetrics.heightPixels * WIDE_HEIGHT_FRACTION).toInt()
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        DialogWindowSizer.applyTo(this, height)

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

    private fun setupDropdown() {
        val localFolderLabel = context.getString(R.string.scheduled_ops_local_folder)
        val sourceNames = listOf(localFolderLabel) + options.map { it.label }
        b.actvSource.setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, sourceNames))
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
            Formatter.formatShortFileSize(context, stops[index])
        }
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
        } else {
            b.tvDialogTitle.setText(R.string.schedule_edit)
            val existingOption = options.firstOrNull { it.location == op.location }
            val fallbackLabel = context.getString(R.string.filler_location, op.folderName, op.volumeName)
            selectedLocation = op.location
            selectedLabel = existingOption?.label ?: fallbackLabel
            b.actvSource.setText(selectedLabel.orEmpty(), false)
            b.etStartHour.setText(op.startTimeHour.toString())
            b.etStartMinute.setText(op.startTimeMinute.toString().padStart(2, '0'))
            b.etIntervalHours.setText(op.intervalHours.toString())
            b.etIntervalMinutes.setText(op.intervalMinutes.toString().padStart(2, '0'))
            selectedReserveBytes = nearestReserveStop(op.reserveBytes)
            b.switchSilentMode.isChecked = op.silentMode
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
            Formatter.formatShortFileSize(context, selectedReserveBytes),
        )
    }

    override fun onSaveInstanceState(): Bundle = super.onSaveInstanceState().apply {
        putString(STATE_SELECTED_LOCATION, selectedLocation)
        putString(STATE_SELECTED_LABEL, selectedLabel)
        putString(STATE_STAGED_PATH, stagedFolderPath)
        putString(STATE_STAGED_LABEL, stagedFolderLabel)
        putLong(STATE_RESERVE_BYTES, selectedReserveBytes)
        putBoolean(STATE_SILENT_MODE, b.switchSilentMode.isChecked)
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
        sourceTouched = savedInstanceState.getBoolean(STATE_SOURCE_TOUCHED, false)
        (stagedFolderLabel ?: selectedLabel)?.let { label ->
            b.actvSource.setText(label, false)
        }
        applyReserveSelection()
        updateNextRunPreview()
        updateSaveButtonState()
    }

    fun onLocalFolderPicked(location: String, place: FillerPlace) {
        val label = context.getString(R.string.filler_location, place.folderName, place.volumeName)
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
        b.btnPickTime.setOnClickListener {
            val hour = b.etStartHour.text.toString().toIntOrNull()?.coerceIn(0, 23)
                ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val minute = b.etStartMinute.text.toString().toIntOrNull()?.coerceIn(0, 59)
                ?: Calendar.getInstance().get(Calendar.MINUTE)
            // help-surface: SystemTimePicker
            TimePickerDialog(
                context,
                { _, h, m ->
                    b.etStartHour.setText(h.toString())
                    b.etStartMinute.setText(m.toString().padStart(2, '0'))
                },
                hour,
                minute,
                true,
            ).showBoundToHost(context)
        }
    }

    private fun setupIntervalPicker() {
        b.btnPickInterval.setOnClickListener {
            val currentHours = b.etIntervalHours.text.toString().toIntOrNull()
                ?: FillScheduleSlots.DEFAULT_INTERVAL_HOURS
            val currentMinutes = b.etIntervalMinutes.text.toString().toIntOrNull()
                ?: FillScheduleSlots.DEFAULT_INTERVAL_MINUTES

            val pickerHours = NumberPicker(context).apply {
                minValue = 0
                maxValue = FillScheduleSlots.MAX_INTERVAL_HOURS
                value = currentHours.coerceIn(0, FillScheduleSlots.MAX_INTERVAL_HOURS)
                wrapSelectorWheel = false
            }
            val pickerMinutes = NumberPicker(context).apply {
                minValue = 0
                maxValue = 59
                value = currentMinutes.coerceIn(0, 59)
                wrapSelectorWheel = true
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val pad = (PICKER_PADDING_DP * context.resources.displayMetrics.density).toInt()
                setPadding(pad, 0, pad, 0)
                addView(pickerHours, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(pickerMinutes, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }

            // help-surface: ScheduleIntervalDialog
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.scheduled_ops_col_schedule)
                .setView(row)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    b.etIntervalHours.setText(pickerHours.value.toString())
                    b.etIntervalMinutes.setText(pickerMinutes.value.toString().padStart(2, '0'))
                }
                .setNegativeButton(android.R.string.cancel, null)
                .showBoundToHost(context)
        }
    }

    private fun setupNextRunPreview() {
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = updateNextRunPreview()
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
        val intervalHours = (b.etIntervalHours.text.toString().toIntOrNull() ?: 0)
            .coerceIn(0, FillScheduleSlots.MAX_INTERVAL_HOURS)
        val intervalMinutes = (b.etIntervalMinutes.text.toString().toIntOrNull() ?: 0).coerceIn(0, 59)

        val nextRunAt = FillScheduleSlots.computeNextRunAt(
            startHour,
            startMinute,
            intervalHours,
            intervalMinutes,
            System.currentTimeMillis(),
        )
        val label = context.getString(R.string.scheduled_ops_next_run)
        val nextRunText = DateUtils.formatDateTime(
            context,
            nextRunAt,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or
                DateUtils.FORMAT_ABBREV_WEEKDAY,
        )
        b.tvNextRun.text = "$label $nextRunText"
        b.tvNextRun.visibility = View.VISIBLE
    }

    /** Enforces the 15-minute WorkManager floor, telling the user when the input was adjusted. */
    private fun readIntervalWithFloor(): Pair<Int, Int> {
        var intervalHours = (b.etIntervalHours.text.toString().toIntOrNull() ?: 0)
            .coerceIn(0, FillScheduleSlots.MAX_INTERVAL_HOURS)
        var intervalMinutes = (b.etIntervalMinutes.text.toString().toIntOrNull() ?: 0).coerceIn(0, 59)
        if (intervalHours == 0 && intervalMinutes == 0) {
            intervalHours = 1
            Toast.makeText(context, R.string.scheduled_ops_interval_corrected_1h, Toast.LENGTH_SHORT).show()
        } else if (intervalHours == 0 && intervalMinutes < FillScheduleSlots.MIN_INTERVAL_MINUTES) {
            intervalMinutes = FillScheduleSlots.MIN_INTERVAL_MINUTES
            Toast.makeText(context, R.string.scheduled_ops_interval_corrected_15, Toast.LENGTH_SHORT).show()
        }
        return intervalHours to intervalMinutes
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
            ),
        )
    }

    private companion object {
        const val HELP_SURFACE_ID = "ScheduleEditorDialog"
        const val WIDE_HEIGHT_FRACTION = 0.90
        const val PICKER_PADDING_DP = 24
        const val STATE_SELECTED_LOCATION = "sched_fill_selected_location"
        const val STATE_SELECTED_LABEL = "sched_fill_selected_label"
        const val STATE_STAGED_PATH = "sched_fill_staged_path"
        const val STATE_STAGED_LABEL = "sched_fill_staged_label"
        const val STATE_RESERVE_BYTES = "sched_fill_reserve_bytes"
        const val STATE_SILENT_MODE = "sched_fill_silent_mode"
        const val STATE_SOURCE_TOUCHED = "sched_fill_source_touched"
    }
}
