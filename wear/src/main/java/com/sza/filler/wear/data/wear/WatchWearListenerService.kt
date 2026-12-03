package com.sza.filler.wear.data.wear

import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.companion.WearSettingsSyncCodec
import com.sza.filler.companion.WearSettingsSyncPayload
import com.sza.filler.companion.WearThemeMapper
import com.sza.filler.wear.FillerWearApplication
import com.sza.filler.wear.core.logging.WearLog
import com.sza.filler.wear.core.util.WearLocaleManager
import com.sza.filler.wear.domain.model.WearColorScheme
import com.sza.filler.wear.tile.FillerTileService
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/data/wear/WatchWearListenerService.kt,
// S1862, S2915, S4011; FILLER-0089). Deliberate differences:
// - removes Hilt/media/SOS/exchange branches and listens only to phone companion capability and /filler/settings sync;
// - extracts DataEventBuffer bytes synchronously before launching on the process-lifetime scope.

/**
 * Receives companion capability changes and `/filler/settings` DataItem updates from the paired phone.
 */
class WatchWearListenerService : WearableListenerService() {

    private val wearApp: FillerWearApplication
        get() = application as FillerWearApplication

    override fun onCapabilityChanged(capabilityInfo: CapabilityInfo) {
        if (capabilityInfo.name != WearDataLayerPaths.CAPABILITY_PHONE_COMPANION) return
        wearApp.phoneCompanionRepository.refresh()
    }

    override fun onDataChanged(events: DataEventBuffer) {
        val settingsPayloads = mutableListOf<ByteArray>()
        try {
            for (event in events) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                if (event.dataItem.uri.path != WearDataLayerPaths.SETTINGS_SYNC) continue
                val bytes = DataMapItem.fromDataItem(event.dataItem)
                    .dataMap
                    .getByteArray(WearDataLayerPaths.SETTINGS_SYNC_PAYLOAD_KEY)
                    ?: continue
                settingsPayloads += bytes
            }
        } finally {
            events.release()
        }

        if (settingsPayloads.isEmpty()) return
        val app = wearApp
        app.ioScope.launch {
            settingsPayloads.forEach { bytes ->
                applyPhoneSettingsIfNewer(app, bytes)
            }
        }
    }

    private fun applyPhoneSettingsIfNewer(app: FillerWearApplication, bytes: ByteArray) {
        val prefs = app.preferences
        if (!prefs.syncWithPhone.value) return
        val payload = WearSettingsSyncCodec.decode(bytes) ?: return
        if (payload.sourceDevice != WearDataLayerPaths.SOURCE_PHONE) return
        if (payload.updatedAtEpochMillis <= prefs.lastAppliedSyncEpochMillis()) return

        prefs.recordAppliedSyncEpochMillis(payload.updatedAtEpochMillis)

        WearThemeMapper.phoneModeToWatchSchemeName(payload.colorScheme)?.let { schemeName ->
            val scheme = WearColorScheme.fromNameOrDefault(schemeName)
            if (prefs.colorScheme.value != scheme) {
                prefs.setColorScheme(scheme)
            }
        }

        val incomingTag = payload.languageTag
        if (incomingTag != null) {
            val normalizedTag = if (incomingTag == WearSettingsSyncPayload.SYSTEM_LANGUAGE_TAG) {
                null
            } else {
                WearLocaleManager.resolveSupportedTag(app, incomingTag)
            }
            if (incomingTag == WearSettingsSyncPayload.SYSTEM_LANGUAGE_TAG || normalizedTag != null) {
                if (prefs.appLanguageTag.value != normalizedTag) {
                    prefs.setAppLanguageTag(normalizedTag)
                    WearLocaleManager.applyLocale(app, normalizedTag)
                }
            }
        }

        FillerTileService.requestUpdate(app)
        WearLog.i(TAG, "Applied phone settings sync at ${payload.updatedAtEpochMillis}")
    }

    private companion object {
        const val TAG = "WatchWearListener"
    }
}
