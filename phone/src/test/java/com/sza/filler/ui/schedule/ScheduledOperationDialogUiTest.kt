package com.sza.filler.ui.schedule

import android.os.Looper
import android.text.TextUtils
import android.text.format.Formatter
import android.view.Gravity
import android.widget.AutoCompleteTextView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.sza.filler.R
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.ui.common.widget.SettingsToggleRow
import com.sza.filler.ui.filler.FillerUiState
import com.sza.filler.ui.filler.formatNonBreakingFileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

// UI regression tests for schedule editor alignment, reserve stop labels, unified toggle rows, and interval picker (FILLER-0266).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduledOperationDialogUiTest {

    @Test
    fun portraitScheduleDialogAlignsButtonsShowsStopLabelsAndUsesToggleRows() = checkScheduleDialog()

    @Test
    @Config(qualifiers = "land")
    fun landscapeScheduleDialogAlignsButtonsShowsStopLabelsAndUsesToggleRows() = checkScheduleDialog()

    @Test
    fun intervalPickerBuilderAddsHeadersAccessibilityDescriptionsAndMinimumNote() {
        Robolectric.buildActivity(ScheduleActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val views = buildIntervalPickerViews(activity, currentHours = 2, currentMinutes = 75)

            assertEquals(activity.getString(R.string.scheduled_ops_hours_hint), views.hoursHeader.text.toString())
            assertEquals(activity.getString(R.string.scheduled_ops_minutes_hint), views.minutesHeader.text.toString())
            assertEquals(
                activity.getString(R.string.scheduled_ops_hours_hint),
                views.hoursPicker.contentDescription.toString(),
            )
            assertEquals(
                activity.getString(R.string.scheduled_ops_minutes_hint),
                views.minutesPicker.contentDescription.toString(),
            )
            assertEquals(2, views.hoursPicker.value)
            assertEquals(59, views.minutesPicker.value)
            assertEquals(0, views.hoursPicker.minValue)
            assertEquals(FillScheduleSlots.MAX_INTERVAL_HOURS, views.hoursPicker.maxValue)
            assertEquals(0, views.minutesPicker.minValue)
            assertEquals(59, views.minutesPicker.maxValue)
            assertEquals(
                activity.getString(R.string.scheduled_ops_interval_corrected_15),
                views.minIntervalNote.text.toString(),
            )

            val wheelsRow = views.container.getChildAt(0) as LinearLayout
            val hoursCol = wheelsRow.getChildAt(0) as LinearLayout
            val minutesCol = wheelsRow.getChildAt(1) as LinearLayout
            assertTrue(hoursCol.getChildAt(0) === views.hoursHeader)
            assertTrue(hoursCol.getChildAt(1) === views.hoursPicker)
            assertTrue(minutesCol.getChildAt(0) === views.minutesHeader)
            assertTrue(minutesCol.getChildAt(1) === views.minutesPicker)
            assertTrue(views.container.getChildAt(1) === views.minIntervalNote)
        }
    }

    private fun checkScheduleDialog() {
        ShadowDialog.reset()
        Robolectric.buildActivity(ScheduleActivity::class.java).create().start().resume().use { controller ->
            val activity = controller.get()
            val dialog = ScheduledOperationDialog(
                context = activity,
                options = emptyList(),
                onPickLocalFolder = {},
                onSave = {},
            )
            try {
                dialog.show()
                shadowOf(Looper.getMainLooper()).idle()

                assertEquals(
                    activity.getString(R.string.scheduled_ops_add_title),
                    dialog.findViewById<TextView>(R.id.tvDialogTitle).text.toString(),
                )
                assertEquals(
                    activity.getString(R.string.scheduled_ops_source),
                    dialog.findViewById<TextView>(R.id.tvSourceLabel).text.toString(),
                )
                val dropdownTemplate = activity.layoutInflater.inflate(
                    R.layout.item_schedule_folder_dropdown,
                    null,
                ) as TextView
                val expectedRowMinHeight = activity.resources.getDimensionPixelSize(R.dimen.list_item_height)
                assertEquals(android.R.id.text1, dropdownTemplate.id)
                assertEquals(2, dropdownTemplate.maxLines)
                assertEquals(TextUtils.TruncateAt.END, dropdownTemplate.ellipsize)
                assertEquals(expectedRowMinHeight, dropdownTemplate.minHeight)

                val actvSource = dialog.findViewById<AutoCompleteTextView>(R.id.actvSource)
                val adapter = actvSource.adapter
                assertNotNull(adapter)
                val firstRow = adapter.getView(0, null, FrameLayout(activity)) as TextView
                assertEquals(activity.getString(R.string.scheduled_ops_local_folder), firstRow.text.toString())
                assertEquals(2, firstRow.maxLines)
                assertEquals(TextUtils.TruncateAt.END, firstRow.ellipsize)
                assertEquals(expectedRowMinHeight, firstRow.minHeight)

                val stops = FillerUiState.RESERVE_CHOICES_BYTES
                assertEquals(
                    formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, stops.first())),
                    dialog.findViewById<TextView>(R.id.txtReserveMin).text.toString(),
                )
                assertEquals(
                    formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, stops[stops.size / 2])),
                    dialog.findViewById<TextView>(R.id.txtReserveMid).text.toString(),
                )
                assertEquals(
                    formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, stops.last())),
                    dialog.findViewById<TextView>(R.id.txtReserveMax).text.toString(),
                )

                val silentRow = dialog.findViewById<SettingsToggleRow>(R.id.switchSilentMode)
                val chargingRow = dialog.findViewById<SettingsToggleRow>(R.id.switchOnlyWhileCharging)
                val batteryRow = dialog.findViewById<SettingsToggleRow>(R.id.switchSkipOnLowBattery)
                assertNotNull(silentRow)
                assertNotNull(chargingRow)
                assertNotNull(batteryRow)
                assertFalse(silentRow.isChecked)
                assertTrue(chargingRow.isChecked)
                assertFalse(batteryRow.isChecked)

                val expectedHeight = activity.resources.getDimensionPixelSize(R.dimen.dialog_action_button_min_height)
                val btnPickTime = dialog.findViewById<MaterialButton>(R.id.btnPickTime)
                val btnPickInterval = dialog.findViewById<MaterialButton>(R.id.btnPickInterval)
                val timeRow = btnPickTime.parent as LinearLayout
                val intervalRow = btnPickInterval.parent as LinearLayout
                val colon = timeRow.getChildAt(1) as TextView

                assertFalse(timeRow.isBaselineAligned)
                assertFalse(intervalRow.isBaselineAligned)
                assertEquals(Gravity.BOTTOM, timeRow.gravity and Gravity.VERTICAL_GRAVITY_MASK)
                assertEquals(Gravity.BOTTOM, intervalRow.gravity and Gravity.VERTICAL_GRAVITY_MASK)
                assertEquals(Gravity.BOTTOM, (btnPickTime.layoutParams as LinearLayout.LayoutParams).gravity)
                assertEquals(Gravity.BOTTOM, (btnPickInterval.layoutParams as LinearLayout.LayoutParams).gravity)
                assertEquals(expectedHeight, btnPickTime.minimumHeight)
                assertEquals(expectedHeight, btnPickInterval.minimumHeight)
                assertEquals(expectedHeight, colon.layoutParams.height)
                assertEquals(Gravity.CENTER, colon.gravity)
                assertEquals(
                    activity.getString(R.string.scheduled_ops_repeat_every),
                    btnPickInterval.contentDescription.toString(),
                )

                btnPickInterval.performClick()
                shadowOf(Looper.getMainLooper()).idle()
                val intervalDialog = ShadowDialog.getLatestDialog() as AlertDialog
                assertEquals(
                    activity.getString(R.string.scheduled_ops_repeat_every),
                    intervalDialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text.toString(),
                )
                intervalDialog.dismiss()
            } finally {
                dialog.dismiss()
            }
        }
    }
}
