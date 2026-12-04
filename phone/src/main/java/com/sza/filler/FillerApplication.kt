package com.sza.filler

import android.app.Application
import android.content.Context
import com.sza.filler.core.input.TvKeyRouter
import com.sza.filler.core.logging.LoggingHelper
import com.sza.filler.core.ui.KeepScreenAwakeManager
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.data.filler.AppFillerStorage
import com.sza.filler.data.filler.ChosenFolderStore
import com.sza.filler.data.filler.FillerSessionJournal
import com.sza.filler.data.filler.LocalFillerStorage
import com.sza.filler.data.filler.PreferencesChosenFolderStore
import com.sza.filler.data.repository.PlatformStorageVolumeSource
import com.sza.filler.data.schedule.FillScheduleStore
import com.sza.filler.domain.filler.FillerEngine
import com.sza.filler.domain.filler.RunScheduledFillUseCase
import com.sza.filler.run.FillScheduler
import com.sza.filler.ui.common.backgroundop.BackgroundOperationTrackManager
import com.sza.filler.ui.theme.ColorThemePrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext

/**
 * Holds the one journal, storage adapter and engine of the process. The source gets them from Hilt as
 * singletons; this app has no dependency injection, so the application object is where they are built once.
 * The scheduled fill (S0025) runs through the same engine and journal as the screen, so the two cannot differ
 * in what they write or delete.
 */
class FillerApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(base))
        LoggingHelper.initialize(this)
        LoggingHelper.installCrashHandler()
    }

    override fun onCreate() {
        super.onCreate()
        LocaleHelper.restoreForAppCompat(this)
        ColorThemePrefs.applySavedMode(this)
    }
    /** Lives as long as the process, like the source's application scope the journal reads itself in. */
    val applicationScope = CoroutineScope(SupervisorJob())

    val journal: FillerSessionJournal by lazy { FillerSessionJournal(this, applicationScope) }

    val storage: LocalFillerStorage by lazy {
        val volumes = PlatformStorageVolumeSource(this)
        LocalFillerStorage(this, volumes, journal, AppFillerStorage(this, volumes, journal))
    }

    val engine: FillerEngine by lazy { FillerEngine(storage, journal) }

    /** The folder picked on the main screen, read again after a restart and offered to a new schedule. */
    val chosenFolder: ChosenFolderStore by lazy { PreferencesChosenFolderStore(this) }

    val schedules: FillScheduleStore by lazy { FillScheduleStore(this, applicationScope) }

    val scheduler: FillScheduler by lazy { FillScheduler(this) }

    /** The run of one slot: the engine's verdict as a schedule result, bounded by the schedule's reserve. */
    val scheduledFill: RunScheduledFillUseCase by lazy { RunScheduledFillUseCase(engine, storage, storage) }

    /** Shared key router for TV remotes, keyboards, media buttons and hardware keys (FILLER-0082). */
    val tvKeyRouter: TvKeyRouter by lazy { TvKeyRouter() }

    /** Shared keep-screen-awake preference and OS Battery Saver policy manager (FILLER-0082). */
    val keepScreenAwakeManager: KeepScreenAwakeManager by lazy { KeepScreenAwakeManager(this) }

    /** Shared tracker for active background scheduled-fill runs displayed across phone screens (FILLER-0082). */
    val backgroundOperationTrackManager: BackgroundOperationTrackManager by lazy {
        BackgroundOperationTrackManager(
            onStopSchedule = { scheduleId -> scheduler.cancel(scheduleId) },
        )
    }

    /** Queues the next slot of every switched-on schedule when master-enabled and not globally paused. */
    suspend fun queueSchedules() {
        if (!schedules.isMasterEnabled() || schedules.isPaused()) return
        val saved = schedules.schedules()
        withContext(Dispatchers.Default) { scheduler.queueAll(saved) }
    }
}
