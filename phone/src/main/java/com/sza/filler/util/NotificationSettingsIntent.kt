package com.sza.filler.util

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** The intent for this app's own page in the system notification settings, on every API level the app runs on. */
fun appNotificationSettingsIntent(context: Context): Intent {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        // The page of API 24-25 answers the same action but reads the extras it had before they became public.
        intent.putExtra(PRE_O_EXTRA_PACKAGE, context.packageName)
        intent.putExtra(PRE_O_EXTRA_UID, context.applicationInfo.uid)
    }
    return intent
}

private const val PRE_O_EXTRA_PACKAGE = "app_package"
private const val PRE_O_EXTRA_UID = "app_uid"
