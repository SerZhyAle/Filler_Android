package com.sza.filler.wear

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

/**
 * Guards Wear Data Layer API calls on `:phone` so devices without Google Play Services never crash
 * when settings sync runs (`FILLER-0089`).
 */
object PlayServicesPhoneWearGuard {

    fun isWearableApiAvailable(context: Context): Boolean = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }.getOrDefault(false)
}
