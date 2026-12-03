package com.sza.filler.wear.data.wear

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

/**
 * Guards all Wear Data Layer / `RemoteActivityHelper` calls so standalone watches or AOSP emulators
 * without Google Play Services degrade cleanly without crashes (`FILLER-0089`).
 */
object PlayServicesWearGuard {

    fun isWearableApiAvailable(context: Context): Boolean = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }.getOrDefault(false)
}
