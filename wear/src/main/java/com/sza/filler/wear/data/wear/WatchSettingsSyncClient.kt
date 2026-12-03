package com.sza.filler.wear.data.wear

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.companion.WearSettingsSyncCodec
import com.sza.filler.companion.WearSettingsSyncPayload
import com.sza.filler.wear.core.logging.WearLog
import com.sza.filler.wear.data.preferences.WatchPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Pushes watch colour-scheme and language changes onto the `/filler/settings` DataItem when
 * [WatchPreferencesRepository.syncWithPhone] is enabled (`FILLER-0089`).
 */
class WatchSettingsSyncClient(
    private val context: Context,
    private val preferences: WatchPreferencesRepository,
    private val scope: CoroutineScope,
) {

    fun pushCurrentSettingsAsync() {
        if (!preferences.syncWithPhone.value) return
        scope.launch {
            pushCurrentSettings()
        }
    }

    suspend fun pushCurrentSettings() = withContext(Dispatchers.IO) {
        if (!preferences.syncWithPhone.value) return@withContext
        if (!PlayServicesWearGuard.isWearableApiAvailable(context)) return@withContext
        try {
            val payload = WearSettingsSyncPayload(
                colorScheme = preferences.colorScheme.value.name,
                languageTag = preferences.appLanguageTag.value ?: WearSettingsSyncPayload.SYSTEM_LANGUAGE_TAG,
                updatedAtEpochMillis = System.currentTimeMillis(),
                sourceDevice = WearDataLayerPaths.SOURCE_WATCH,
            )
            val request = PutDataMapRequest.create(WearDataLayerPaths.SETTINGS_SYNC).apply {
                dataMap.putByteArray(
                    WearDataLayerPaths.SETTINGS_SYNC_PAYLOAD_KEY,
                    WearSettingsSyncCodec.encode(payload),
                )
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).await()
            WearLog.d(TAG, "Pushed settings sync (${payload.colorScheme}, '${payload.languageTag}')")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WearLog.w(TAG, "Watch settings sync push skipped", e)
        }
    }

    private companion object {
        const val TAG = "WatchSettingsSync"
    }
}
