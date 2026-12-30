package com.sza.filler.ui.common

import com.sza.filler.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaceTextsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun theAppFolderIsNamedWithoutItsPath() {
        assertEquals(
            context.getString(R.string.filler_location_app_folder, "Phone"),
            context.placeLabel(APP_PATH, "Phone"),
        )
        assertEquals(
            context.getString(R.string.filler_location_app_folder, "Phone"),
            context.placeTitle(APP_PATH, "Phone"),
        )
        assertEquals(
            context.getString(R.string.widget_scheduled_app_folder),
            context.widgetPlaceTitle(APP_PATH, "Phone"),
        )
        assertEquals(
            context.getString(R.string.schedule_delete_message_app_folder, "Phone"),
            context.scheduleDeleteMessage(APP_PATH, "Phone"),
        )
    }

    @Test
    fun aPickedFolderKeepsItsName() {
        assertEquals(context.getString(R.string.filler_location, "Fill", "Card"), context.placeLabel("Fill", "Card"))
        assertEquals("Fill", context.placeTitle("Fill", "Card"))
        assertEquals("Fill", context.widgetPlaceTitle("Fill", "Card"))
    }

    @Test
    fun scheduleConfirmSummaryIncludesAllActiveGuards() {
        val base = context.scheduleTimingSummary(9, 8, 1, 0)
        val charging = context.getString(R.string.scheduled_ops_only_while_charging)
        val lowBattery = context.getString(R.string.scheduled_ops_skip_on_low_battery)

        assertEquals(
            base,
            context.scheduleConfirmSummary(9, 8, 1, 0, onlyWhileCharging = false, skipOnLowBattery = false),
        )
        assertEquals(
            "$base · $charging",
            context.scheduleConfirmSummary(9, 8, 1, 0, onlyWhileCharging = true, skipOnLowBattery = false),
        )
        assertEquals(
            "$base · $lowBattery",
            context.scheduleConfirmSummary(9, 8, 1, 0, onlyWhileCharging = false, skipOnLowBattery = true),
        )
        assertEquals(
            "$base · $charging · $lowBattery",
            context.scheduleConfirmSummary(9, 8, 1, 0, onlyWhileCharging = true, skipOnLowBattery = true),
        )
    }

    private companion object {
        const val APP_PATH = "/storage/emulated/0/Android/data/com.sza.filler/files/Download"
    }
}
