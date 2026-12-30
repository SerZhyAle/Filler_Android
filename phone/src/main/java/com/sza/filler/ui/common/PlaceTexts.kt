package com.sza.filler.ui.common

import android.content.Context
import com.sza.filler.R
import com.sza.filler.core.util.AppDateTimeFormatter

// How a saved place is named on screen (FILLER-0171). Stored schedules and history records keep only the folder and
// volume names. The app folder's name is its absolute directory path, while a picked folder's name is one path
// segment (or the volume name), so a leading separator identifies the app folder, in records written before too.

private fun isAppFolderName(folderName: String): Boolean = folderName.startsWith("/")

fun Context.placeLabel(folderName: String, volumeName: String): String =
    if (isAppFolderName(folderName)) {
        getString(R.string.filler_location_app_folder, volumeName)
    } else {
        getString(R.string.filler_location, folderName, volumeName)
    }

fun Context.scheduleDeleteMessage(folderName: String, volumeName: String): String =
    if (isAppFolderName(folderName)) {
        getString(R.string.schedule_delete_message_app_folder, volumeName)
    } else {
        getString(R.string.schedule_delete_message, folderName, volumeName)
    }

fun Context.scheduleConfirmMessage(folderName: String, volumeName: String, reserve: String): String =
    if (isAppFolderName(folderName)) {
        getString(R.string.scheduled_ops_fill_confirm_message_app_folder, volumeName, reserve)
    } else {
        getString(R.string.scheduled_ops_fill_confirm_message, folderName, volumeName, reserve)
    }

fun Context.scheduleNotificationText(folderName: String): String =
    if (isAppFolderName(folderName)) {
        getString(R.string.schedule_notification_text_app_folder)
    } else {
        getString(R.string.schedule_notification_text, folderName)
    }

fun Context.scheduleRunNowText(folderName: String): String =
    if (isAppFolderName(folderName)) {
        getString(R.string.schedule_run_now_started_app_folder)
    } else {
        getString(R.string.schedule_run_now_started, folderName)
    }

/** The one-line title of a widget row: the folder, or the app folder's label. */
fun Context.placeTitle(folderName: String, volumeName: String): String =
    if (isAppFolderName(folderName)) {
        getString(R.string.filler_location_app_folder, volumeName)
    } else {
        folderName.ifBlank { volumeName }
    }

/** Concise widget row title: localized "App folder" without volume suffix, or the picked folder name (FILLER-0234). */
fun Context.widgetPlaceTitle(folderName: String, volumeName: String): String =
    if (isAppFolderName(folderName)) {
        getString(R.string.widget_scheduled_app_folder)
    } else {
        folderName.ifBlank { volumeName }
    }

/** Localized repeat interval label (`1h`, `1h 30m`, `15m`) shared by cards and confirmation dialogs. */
fun Context.formatScheduleInterval(hours: Int, minutes: Int): String = when {
    hours > 0 && minutes > 0 -> getString(R.string.scheduled_op_interval_hm, hours, minutes)
    hours > 0 -> getString(R.string.scheduled_op_interval_h, hours)
    else -> getString(R.string.scheduled_op_interval_m, minutes)
}

/** Localized start-time and repeat-interval summary (`At 09:08 · Every 1h`) using the app's resolved clock format. */
fun Context.scheduleTimingSummary(
    startHour: Int,
    startMinute: Int,
    intervalHours: Int,
    intervalMinutes: Int,
): String {
    val timeText = AppDateTimeFormatter.formatClockTime(this, startHour, startMinute)
    val intervalText = formatScheduleInterval(intervalHours, intervalMinutes)
    return getString(R.string.scheduled_op_schedule_summary, timeText, intervalText)
}

/**
 * Localized start-time, repeat-interval, and active charging/battery guard summary for save confirmation
 * (for example `At 09:08 · Every 1h · Only while charging · Skip on low battery`; FILLER-0267).
 */
fun Context.scheduleConfirmSummary(
    startHour: Int,
    startMinute: Int,
    intervalHours: Int,
    intervalMinutes: Int,
    onlyWhileCharging: Boolean,
    skipOnLowBattery: Boolean,
): String = buildList {
    add(scheduleTimingSummary(startHour, startMinute, intervalHours, intervalMinutes))
    if (onlyWhileCharging) add(getString(R.string.scheduled_ops_only_while_charging))
    if (skipOnLowBattery) add(getString(R.string.scheduled_ops_skip_on_low_battery))
}.joinToString(" · ")
