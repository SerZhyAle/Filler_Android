package com.sza.filler.wear

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.sza.filler.FillerApplication
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.companion.WearSettingsSyncCodec
import com.sza.filler.companion.WearSettingsSyncPayload
import com.sza.filler.companion.WearThemeMapper
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.ui.theme.ColorThemePrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Pushes phone colour-scheme and language selections onto `/filler/settings` over the Wear Data Layer,
 * degrading silently on phones without Google Play Services or a paired watch (`FILLER-0089`).
 */
object PhoneWearSettingsSyncClient {

    private const val TAG = "PhoneWearSync"
    private const val PREFS_NAME = "phone_wear_sync_prefs"
    private const val KEY_LAST_SYNC_EPOCH = "last_watch_sync_epoch"

    fun pushCurrentSettingsAsync(context: Context) {
        val appContext = context.applicationContext
        val app = appContext as? FillerApplication ?: return
        app.applicationScope.launch {
            pushCurrentSettings(appContext)
        }
    }

    suspend fun pushCurrentSettings(context: Context) = withContext(Dispatchers.IO) {
        if (!PlayServicesPhoneWearGuard.isWearableApiAvailable(context)) return@withContext
        try {
            val colorScheme = WearThemeMapper.phoneModeToWatchSchemeName(ColorThemePrefs.getMode(context))
            val languageTag = if (LocaleHelper.isFollowingSystemLanguage(context)) {
                WearSettingsSyncPayload.SYSTEM_LANGUAGE_TAG
            } else {
                LocaleHelper.getLanguage(context)
            }
            val payload = WearSettingsSyncPayload(
                colorScheme = colorScheme,
                languageTag = languageTag,
                updatedAtEpochMillis = System.currentTimeMillis(),
                sourceDevice = WearDataLayerPaths.SOURCE_PHONE,
            )
            val request = PutDataMapRequest.create(WearDataLayerPaths.SETTINGS_SYNC).apply {
                dataMap.putByteArray(
                    WearDataLayerPaths.SETTINGS_SYNC_PAYLOAD_KEY,
                    WearSettingsSyncCodec.encode(payload),
                )
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).await()
            AppLog.d(TAG, "Pushed phone settings sync ($colorScheme, '$languageTag')")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Phone settings sync push skipped", e)
        }
    }

    fun lastAppliedWatchSyncEpochMillis(context: Context): Long =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SYNC_EPOCH, 0L)

    fun recordAppliedWatchSyncEpochMillis(context: Context, epochMillis: Long) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SYNC_EPOCH, epochMillis)
            .apply()
    }
}
