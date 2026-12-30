package com.sza.filler.ui.schedule

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.data.filler.ChosenFolderStore
import com.sza.filler.data.schedule.FillHistoryEntry
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleData
import com.sza.filler.data.schedule.FillScheduleSlots
import com.sza.filler.data.schedule.FillScheduleStore
import com.sza.filler.data.schedule.withResolvedPlaces
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.FillerTargetResolver
import com.sza.filler.domain.filler.RunScheduledFillUseCase
import com.sza.filler.run.FillScheduler
import com.sza.filler.ui.common.placeLabel
import com.sza.filler.widget.ScheduledTasksWidgetRefresher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

// Ported in structure from FastMediaSorter (ui/scheduledops/ScheduledOperationsViewModel.kt, S1009, S3365, S4522;
// FILLER-0085). Deliberate differences:
// - backed by FillScheduleStore and FillScheduler instead of Hilt Room repositories;
// - hosts ScheduledOpDialogSession so an open modal editor survives rotation and SAF OpenDocumentTree recreation;
// - the folder dropdown starts with the folder picked on the main screen, so a new schedule starts on it, and with
//   app-owned Downloads when that pick is absent or cannot be filled (owner decision of 2026-12-03, FILLER-0097).
//   The source offers its media resources and never receives the Filler screen's pick.

/** Folder option offered in [ScheduledOperationDialog]'s exposed dropdown. */
data class FolderOption(
    val location: String,
    val label: String,
)

/** Validated editor draft passed from [ScheduledOperationDialog] to [ScheduledOperationsDialogManager.confirmFill]. */
data class FillScheduleDraft(
    val editingId: String?,
    val location: String,
    val startTimeHour: Int,
    val startTimeMinute: Int,
    val intervalHours: Int,
    val intervalMinutes: Int,
    val reserveBytes: Long,
    val silentMode: Boolean,
    val onlyWhileCharging: Boolean = false,
    val skipOnLowBattery: Boolean = false,
)

class ScheduleViewModel(
    private val store: FillScheduleStore,
    private val scheduler: FillScheduler,
    private val resolver: FillerTargetResolver,
    private val scheduledFill: RunScheduledFillUseCase,
    private val chosenFolder: ChosenFolderStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onSchedulesChanged: suspend () -> Unit = {},
) : ViewModel() {

    private val refreshTrigger = MutableStateFlow(0)
    private val mutableData = MutableStateFlow(FillScheduleData())
    val data: StateFlow<FillScheduleData> = mutableData.asStateFlow()

    private val mutableLoaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = mutableLoaded.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                store.loaded,
                store.data,
                LocaleHelper.languageRevision,
                refreshTrigger,
            ) { isLoaded, rawData, _, _ -> isLoaded to rawData }
                .collectLatest { (isLoaded, rawData) ->
                    if (!isLoaded) return@collectLatest
                    mutableData.value = rawData.withResolvedPlaces(resolver::place)
                    mutableLoaded.value = true
                }
        }
    }

    /** Re-resolves schedule volume labels (e.g. after returning from System Settings). */
    fun refreshDisplayLabels() {
        refreshTrigger.update { it + 1 }
    }

    /**
     * The open create/edit modal dialog session, kept here so it outlives configuration changes and
     * SAF `OpenDocumentTree` activity recreation (`S1009`). Null while no dialog is open.
     */
    var dialogSession: ScheduledOpDialogSession? = null

    private var observedEmpty: Boolean? = null

    /** A SAF result delivered before the recreated screen could take it waits for the reopened dialog. */
    fun deferFolderPick(uri: Uri?) {
        if (uri != null) dialogSession?.pendingPickedUri = uri
    }

    /**
     * Ported from FastMediaSorter `reconcileTarget()` (`S3365`): turns master switch on when schedules go
     * empty -> non-empty, or off when the last schedule is removed; returns null on initial load or no transition
     * so a manual toggle flip is never reverted.
     */
    fun reconcileTarget(): Boolean? {
        if (!loaded.value) return null
        val snapshot = data.value
        val isEmpty = snapshot.schedules.isEmpty()
        val previous = observedEmpty
        observedEmpty = isEmpty
        return if (previous == null || previous == isEmpty) {
            null
        } else {
            (!isEmpty).takeIf { it != snapshot.masterEnabled }
        }
    }

    /**
     * The dropdown's folders, and the first one is where a new schedule starts: the main screen's pick while it can
     * be filled, then app-owned Downloads, then the folders of the saved schedules.
     */
    suspend fun knownFolderOptions(context: Context): List<FolderOption> {
        val options = LinkedHashMap<String, FolderOption>()
        listOfNotNull(chosenFolder.read(), resolver.defaultLocation()).forEach { loc ->
            scheduledFill.usablePlace(loc)?.let { place ->
                options[loc] = FolderOption(
                    location = loc,
                    label = context.placeLabel(place.folderName, place.volumeName),
                )
            }
        }
        store.schedules().forEach { schedule ->
            if (!options.containsKey(schedule.location)) {
                val resolved = resolver.place(schedule.location)
                options[schedule.location] = FolderOption(
                    location = schedule.location,
                    label = context.placeLabel(
                        resolved?.folderName ?: schedule.folderName,
                        resolved?.volumeName ?: schedule.volumeName,
                    ),
                )
            }
        }
        return options.values.toList()
    }

    suspend fun usablePlace(location: String): FillerPlace? = scheduledFill.usablePlace(location)

    suspend fun grantAndResolvePlace(location: String): FillerPlace? {
        resolver.grant(location)
        return scheduledFill.usablePlace(location)
    }

    suspend fun historyFor(scheduleId: String): List<FillHistoryEntry> = store.historyFor(scheduleId)

    fun saveSchedule(draft: FillScheduleDraft, place: FillerPlace) {
        viewModelScope.launch {
            val now = clock()
            val previous = draft.editingId?.let { store.schedule(it) }
            val nextRunAt = FillScheduleSlots.computeNextRunAt(
                draft.startTimeHour,
                draft.startTimeMinute,
                draft.intervalHours,
                draft.intervalMinutes,
                now,
            )
            val schedule = FillSchedule(
                id = draft.editingId ?: UUID.randomUUID().toString(),
                location = draft.location,
                folderName = place.folderName,
                volumeName = place.volumeName,
                startTimeHour = draft.startTimeHour,
                startTimeMinute = draft.startTimeMinute,
                intervalHours = draft.intervalHours,
                intervalMinutes = draft.intervalMinutes,
                enabled = previous?.enabled ?: true,
                silentMode = draft.silentMode,
                onlyWhileCharging = draft.onlyWhileCharging,
                skipOnLowBattery = draft.skipOnLowBattery,
                reserveBytes = draft.reserveBytes,
                lastRunAt = previous?.lastRunAt,
                lastSuccessAt = previous?.lastSuccessAt,
                lastRunStatus = previous?.lastRunStatus,
                nextRunAt = nextRunAt,
                revision = now,
            )
            store.save(schedule)
            if (schedule.enabled && store.isMasterEnabled() && !store.isPaused()) {
                scheduler.replace(schedule)
            } else {
                scheduler.cancel(schedule.id)
            }
            onSchedulesChanged()
        }
    }

    fun setMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            store.setMasterEnabled(enabled)
            val saved = store.schedules()
            if (enabled && !store.isPaused()) scheduler.queueAll(saved) else scheduler.cancelAll(saved)
            onSchedulesChanged()
        }
    }

    fun setPaused(paused: Boolean) {
        viewModelScope.launch {
            store.setPaused(paused)
            val saved = store.schedules()
            if (paused || !store.isMasterEnabled()) scheduler.cancelAll(saved) else scheduler.queueAll(saved)
            onSchedulesChanged()
        }
    }

    fun toggleEnabled(schedule: FillSchedule) {
        viewModelScope.launch {
            val changed = schedule.copy(enabled = !schedule.enabled, revision = clock())
            store.save(changed)
            if (changed.enabled && store.isMasterEnabled() && !store.isPaused()) {
                scheduler.replace(changed)
            } else {
                scheduler.cancel(changed.id)
            }
            onSchedulesChanged()
        }
    }

    fun runNow(schedule: FillSchedule) {
        scheduler.runNow(schedule)
    }

    fun runAllNow(onQueued: (Int) -> Unit) {
        viewModelScope.launch {
            val count = scheduler.runAllNow(store.schedules())
            onQueued(count)
            onSchedulesChanged()
        }
    }

    fun delete(scheduleId: String) {
        viewModelScope.launch {
            scheduler.cancel(scheduleId)
            store.delete(scheduleId)
            if (store.schedules().isEmpty() && store.isPaused()) store.setPaused(false)
            onSchedulesChanged()
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            val saved = store.schedules()
            scheduler.cancelAll(saved)
            store.deleteAll()
            if (store.isPaused()) store.setPaused(false)
            onSchedulesChanged()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            store.clearHistory()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as FillerApplication
                ScheduleViewModel(
                    store = app.schedules,
                    scheduler = app.scheduler,
                    resolver = app.storage,
                    scheduledFill = app.scheduledFill,
                    chosenFolder = app.chosenFolder,
                    onSchedulesChanged = { ScheduledTasksWidgetRefresher.refresh(app) },
                )
            }
        }
    }
}
