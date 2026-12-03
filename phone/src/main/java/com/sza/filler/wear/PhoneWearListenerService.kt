package com.sza.filler.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.sza.filler.FillerApplication
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.companion.WearSettingsSyncCodec
import com.sza.filler.companion.WearSettingsSyncPayload
import com.sza.filler.companion.WearThemeMapper
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.core.util.UiLanguageCatalog
import com.sza.filler.ui.theme.ColorThemePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Phone-side Wear Data Layer service receiving watch diagnostic log reports (`LOG_REPORT_REQUEST`)
 * and optional watch-originated theme/language sync items (`/filler/settings`) (`FILLER-0089`).
 */
class PhoneWearListenerService : WearableListenerService() {

    private val fillerApp: FillerApplication
        get() = application as FillerApplication

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WearDataLayerPaths.LOG_REPORT_REQUEST) return
        val nodeId = event.sourceNodeId
        val data = event.data
        val app = fillerApp
        app.applicationScope.launch {
            WearLogReportReceiver(app).handle(nodeId, data)
        }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        val payloads = mutableListOf<ByteArray>()
        try {
            for (event in events) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                if (event.dataItem.uri.path != WearDataLayerPaths.SETTINGS_SYNC) continue
                val bytes = DataMapItem.fromDataItem(event.dataItem)
                    .dataMap
                    .getByteArray(WearDataLayerPaths.SETTINGS_SYNC_PAYLOAD_KEY)
                    ?: continue
                payloads += bytes
            }
        } finally {
            events.release()
        }

        if (payloads.isEmpty()) return
        val app = fillerApp
        app.applicationScope.launch {
            payloads.forEach { bytes ->
                applyWatchSettingsIfNewer(app, bytes)
            }
        }
    }

    private suspend fun applyWatchSettingsIfNewer(app: FillerApplication, bytes: ByteArray) {
        val payload = WearSettingsSyncCodec.decode(bytes) ?: return
        if (payload.sourceDevice != WearDataLayerPaths.SOURCE_WATCH) return
        if (payload.updatedAtEpochMillis <= PhoneWearSettingsSyncClient.lastAppliedWatchSyncEpochMillis(app)) return

        PhoneWearSettingsSyncClient.recordAppliedWatchSyncEpochMillis(app, payload.updatedAtEpochMillis)

        WearThemeMapper.watchSchemeNameToPhoneMode(payload.colorScheme)?.let { mode ->
            if (ColorThemePrefs.getMode(app) != mode) {
                ColorThemePrefs.setMode(app, mode)
                withContext(Dispatchers.Main) {
                    ColorThemePrefs.applyMode(mode)
                }
            }
        }

        val incomingTag = payload.languageTag
        if (incomingTag != null) {
            UiLanguageCatalog.ensureInitialized(app)
            val targetCode = if (incomingTag == WearSettingsSyncPayload.SYSTEM_LANGUAGE_TAG) {
                LocaleHelper.FOLLOW_SYSTEM_LANGUAGE
            } else {
                UiLanguageCatalog.resolveTag(incomingTag)
            }
            if (targetCode != null) {
                LocaleHelper.applyLanguageLive(app, targetCode)
            }
        }
        AppLog.i(TAG, "Applied watch settings sync at ${payload.updatedAtEpochMillis}")
    }

    private companion object {
        const val TAG = "PhoneWearListener"
    }
}
