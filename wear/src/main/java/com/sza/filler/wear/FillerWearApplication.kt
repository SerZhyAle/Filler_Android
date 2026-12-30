package com.sza.filler.wear

import android.app.Application
import com.sza.filler.data.filler.FillerSessionJournal
import com.sza.filler.domain.filler.FillerEngine
import com.sza.filler.wear.core.logging.WearLog
import com.sza.filler.wear.data.WatchFillerStorage
import com.sza.filler.wear.data.power.WearPowerStateObserver
import com.sza.filler.wear.data.preferences.WatchPreferencesRepository
import com.sza.filler.wear.data.repository.PhoneCompanionRepositoryImpl
import com.sza.filler.wear.data.repository.WearOpenUrlOnPhoneRepositoryImpl
import com.sza.filler.wear.data.wear.WatchSettingsSyncClient
import com.sza.filler.wear.data.wear.WearLogReportClient
import com.sza.filler.wear.domain.repository.PhoneCompanionRepository
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import com.sza.filler.wear.ui.WatchFillerController
import com.sza.ui.wear.WearListPositionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Holds the process-wide journal, storage adapter, engine, flow controller, preferences repository,
 * list position store, power observer, and Wear Data Layer companion bridge without Hilt (FILLER-0088, FILLER-0089).
 */
class FillerWearApplication : Application() {
    /** Lives as long as the process; main-thread confined, as the controller requires. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Background scope for Wear Data Layer listeners and settings sync. */
    val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val journal: FillerSessionJournal by lazy { FillerSessionJournal(this, applicationScope) }

    val storage: WatchFillerStorage by lazy { WatchFillerStorage(this, journal) }

    val engine: FillerEngine by lazy { FillerEngine(storage, journal) }

    val controller: WatchFillerController by lazy {
        WatchFillerController(this, engine, storage, applicationScope)
    }

    val preferences: WatchPreferencesRepository by lazy { WatchPreferencesRepository(this) }

    val listPositions: WearListPositionStore by lazy { WearListPositionStore() }

    val powerStateObserver: WearPowerStateObserver by lazy { WearPowerStateObserver(this) }

    val phoneCompanionRepository: PhoneCompanionRepository by lazy {
        PhoneCompanionRepositoryImpl(this, ioScope)
    }

    val openUrlOnPhoneRepository: WearOpenUrlOnPhoneRepository by lazy {
        WearOpenUrlOnPhoneRepositoryImpl(this)
    }

    val logReportClient: WearLogReportClient by lazy {
        WearLogReportClient(this)
    }

    val settingsSyncClient: WatchSettingsSyncClient by lazy {
        WatchSettingsSyncClient(this, preferences, ioScope)
    }

    override fun onCreate() {
        super.onCreate()
        WearLog.installCrashHandler(this)
        WatchPreferencesRepository.preload(this)
        ioScope.launch { WearLog.initialize(this@FillerWearApplication) }
        registerActivityLifecycleCallbacks(powerStateObserver)
    }
}
