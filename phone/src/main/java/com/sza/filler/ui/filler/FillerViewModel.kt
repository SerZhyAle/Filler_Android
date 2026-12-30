package com.sza.filler.ui.filler

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.sza.filler.FillerApplication
import com.sza.filler.data.filler.ChosenFolderStore
import com.sza.filler.data.filler.ManualRunOutcome
import com.sza.filler.data.filler.ManualRunRecord
import com.sza.filler.data.filler.averageSpeed
import com.sza.filler.domain.filler.FILLER_MIN_RESERVE_BYTES
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerEngine
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.FillerProgressEstimator
import com.sza.filler.domain.filler.FillerResult
import com.sza.filler.domain.filler.FillerSession
import com.sza.filler.domain.filler.FillerStorage
import com.sza.filler.domain.filler.FillerTarget
import com.sza.filler.domain.filler.FillerTargetResolver
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

// Ported from FastMediaSorter release 48 (ui/filler/FillerViewModel.kt, S4521). Deliberate differences:
// - no Hilt: the factory below builds the view model from the engine and the adapter FillerApplication holds;
// - the source's debug lines carrying its ticket id at start and at the cleanup retry are dropped: a permanent
//   log never carries a ticket id;
// - the reserve the user may lower before a run (owner order of 2026-11-13, S0005; catalog proposal
//   FILLER-RESERVE): RESERVE_CHOICES_BYTES, chooseReserve and outcomeForReserve, the chosen reserve read by the
//   selection problem where the source compares with the constant, and the reserve set back to the default
//   when a run ends. The choices and the shape follow the source's later, unshipped reserve slider;
// - the percent and time left of a run (S0009): remainingMillis, percentDone, the estimator fed from the engine
//   progress callback and the monotonic nowMillis, taken from the source's working tree (S4556, not in
//   release 48). The source's debug line carrying its ticket id is not ported;
// - the resume of a fill that a closed app left unfinished (owner decision of 2026-11-16, S0049): pendingAccessible,
//   canResume and resume(), which continues the session the engine's resume offers, so the source's
//   cleanup-only recovery gains a Fill-the-rest offer on the phone;
// - the picked folder outlives the process (owner decision of 2026-12-03, FILLER-0097): a pick that can be filled is
//   kept in ChosenFolderStore and selected on a start with no saved state, with app-owned Downloads taking its place
//   while the grant or the volume is gone. The source starts on app-owned Downloads again.
// - the standalone phone app offers an explicit return to app-owned Downloads, remembers that choice, and tracks
//   whether that default app folder is currently active via usingAppFolder / canUseAppFolder (FILLER-0153);
// - the storage bar, the live write speed and the local manual run history (owner approval of 2026-12-15, FILLER-0114):
//   totalBytes, bytesPerSecond, lastRun and the record handed to recordRun when a run that wrote ends. The source has
//   none of them; the fill engine itself is untouched.
// - the pass count and the per-pass fill amount of a manual run (owner approval of 2026-12-15, FILLER-0116):
//   passCount, fillLimitBytes, currentPass, choosePasses, chooseFillLimit and the pass loop of start(). A resumed
//   fill finishes the interrupted pass only; scheduled fills stay at one pass over all free space.
// - resumed runs honor the interrupted session's persisted reserve and fill limit and count existing session bytes
//   in confirmation, live progress, and run summary totals (FILLER-0225).
// - RunSummary tracks completedPasses across single-pass, multi-pass, partial, and resumed runs (FILLER-0265).

/** The numbers of a finished run that the result line reports next to its outcome. */
data class RunSummary(
    val writtenBytes: Long,
    val durationMillis: Long,
    val completedPasses: Int = 1,
) {
    val averageBytesPerSecond: Long?
        get() = averageSpeed(writtenBytes, durationMillis)
}

enum class FillerOutcome {
    DONE,
    CANCELLED,
    FAILED,
    CLEANUP_INCOMPLETE,
    CLEANUP_DONE,
    NOT_LOCAL,
    NO_ACCESS,
    MEASUREMENT_UNAVAILABLE,
    INSUFFICIENT_SPACE,
    BUSY,
}

data class FillerUiState(
    val place: FillerPlace? = null,
    val accessible: Boolean = false,
    val availableBytes: Long? = null,
    val running: Boolean = false,
    val changingFolder: Boolean = false,
    val plannedBytes: Long = 0,
    val writtenBytes: Long = 0,
    /** Null until the run has been observed long enough for a time to be honest. */
    val remainingMillis: Long? = null,
    val pending: FillerPlace? = null,
    /** An unfinished fill's files can be filled again only on a storage that is connected now. */
    val pendingAccessible: Boolean = false,
    /** Free space measured on [pending]'s storage, for confirming how much Fill the rest will write (FILLER-0225). */
    val pendingAvailableBytes: Long? = null,
    /** Bytes already written on disk by [pending]'s recorded session files (FILLER-0225). */
    val pendingWrittenBytes: Long = 0,
    /** Reserve persisted when the pending session began; null for legacy journals (FILLER-0225). */
    val pendingReserveBytes: Long? = null,
    /** Per-pass fill limit persisted when the pending session began; null for all-free-space or legacy runs (FILLER-0225). */
    val pendingLimitBytes: Long? = null,
    val outcome: FillerOutcome? = null,
    val reserveBytes: Long = FILLER_RESERVE_BYTES,
    /** Capacity of the selected storage; null when it was not measured, which hides the storage bar. */
    val totalBytes: Long? = null,
    /** Rolling write speed of the run; null while it is still settling or when nothing is running. */
    val bytesPerSecond: Long? = null,
    /** What the last manual run wrote and how long it took; shown with its result until the result goes away. */
    val lastRun: RunSummary? = null,
    /** Consecutive fill-and-delete passes of the next manual run, 1 to [MAX_PASSES] (FILLER-0116). */
    val passCount: Int = 1,
    /** Cap of each pass; null fills all free space above the reserve, 0 marks an empty or zero custom amount. */
    val fillLimitBytes: Long? = null,
    /** The pass the run is writing now, counted from 1; 0 when nothing runs. */
    val currentPass: Int = 0,
    /** True when the currently selected folder is the default app-owned folder (FILLER-0153). */
    val usingAppFolder: Boolean = false,
) {
    val canStart: Boolean
        get() = canChangeFolder && pending == null && accessible && (availableBytes ?: 0) > reserveBytes &&
            fillLimitBytes != 0L

    /** What one pass writes: the free space above the reserve, cut to the chosen amount when that is smaller. */
    val passPlanBytes: Long
        get() {
            val free = ((availableBytes ?: 0) - reserveBytes).coerceAtLeast(0)
            return fillLimitBytes?.takeIf { it > 0 }?.let { minOf(it, free) } ?: free
        }

    /** Approximate free space remaining during one pass; equals [reserveBytes] on a full fill and exceeds it on a capped fill (FILLER-0223). */
    val passRemainingFreeBytes: Long
        get() = availableBytes?.let { (it - passPlanBytes).coerceAtLeast(0L) } ?: reserveBytes

    val canChangeFolder: Boolean
        get() = !running && !changingFolder

    /** Enabled only when folder switching is allowed and the default app folder is not already active (FILLER-0153). */
    val canUseAppFolder: Boolean
        get() = canChangeFolder && !usingAppFolder

    /** The stopped fill's own files are the rest the resume writes; nothing else is there to fill (S0049). */
    val canResume: Boolean
        get() = canChangeFolder && pending != null && pendingAccessible

    /** Reserve a resumed run keeps free: the session's persisted reserve, or the screen's reserve for legacy sessions. */
    val resumeReserveBytes: Long
        get() = pendingReserveBytes ?: reserveBytes

    /** Additional bytes resuming [pending] will write above [resumeReserveBytes] and within [pendingLimitBytes]. */
    val resumeRemainingBytes: Long
        get() {
            val free = ((pendingAvailableBytes ?: 0L) - resumeReserveBytes).coerceAtLeast(0L)
            val remainingCap = pendingLimitBytes?.let { (it - pendingWrittenBytes).coerceAtLeast(0L) }
            return remainingCap?.let { minOf(it, free) } ?: free
        }

    /** Approximate free space remaining while resuming [pending]; equals [resumeReserveBytes] on a full fill (FILLER-0223). */
    val resumeRemainingFreeBytes: Long
        get() = pendingAvailableBytes?.let { (it - resumeRemainingBytes).coerceAtLeast(0L) } ?: resumeReserveBytes

    /** Free space can change while a run is going, so the share is clamped rather than trusted past 100. */
    val percentDone: Int
        get() = if (plannedBytes <= 0) {
            0
        } else {
            (writtenBytes * PERCENT_FULL / plannedBytes).toInt().coerceIn(0, PERCENT_FULL)
        }

    companion object {
        private const val PERCENT_FULL = 100

        const val MAX_PASSES = 3

        private const val GB = 1_000_000_000L

        /** The amount presets the screen offers after "All free space"; GB as the platform formatter shows them. */
        val FILL_LIMIT_PRESETS_BYTES: List<Long> = listOf(1 * GB, 5 * GB, 10 * GB, 25 * GB)

        private val decimalAmount = Regex("[0-9]+([.,][0-9]*)?|[.,][0-9]+")

        /** Only plain decimal GB are valid. Zero disables Start while the entry is invalid. */
        fun customLimitBytes(input: String): Long {
            if (!decimalAmount.matches(input)) return 0
            val gigabytes = input.replace(',', '.').toDoubleOrNull() ?: return 0
            if (!gigabytes.isFinite() || gigabytes <= 0) return 0
            return (gigabytes * GB).toLong().coerceAtLeast(1)
        }

        /** The reserves the screen offers, lowest first; the engine itself accepts any value from its floor up. */
        val RESERVE_CHOICES_BYTES: List<Long> = listOf(
            FILLER_MIN_RESERVE_BYTES,
            25L shl 20,
            50L shl 20,
            100L shl 20,
            250L shl 20,
            500L shl 20,
            FILLER_RESERVE_BYTES,
        )
    }
}

/**
 * Owns the fill run so it survives rotation; leaving the screen cancels it, and the engine still
 * deletes what it wrote because its cleanup runs outside cancellation.
 */
class FillerViewModel(
    private val engine: FillerEngine,
    private val storage: FillerStorage,
    private val resolver: FillerTargetResolver,
    private val chosenFolder: ChosenFolderStore,
    private val savedState: SavedStateHandle,
    private val totalBytesOf: suspend (FillerTarget) -> Long? = { null },
    private val recordRun: suspend (ManualRunRecord) -> Unit = {},
) : ViewModel() {
    private val mutableState = MutableStateFlow(FillerUiState(changingFolder = true))
    val state: StateFlow<FillerUiState> = mutableState.asStateFlow()

    private val estimator = FillerProgressEstimator()
    private val speedWindow = WriteSpeedWindow()
    private var run: Job? = null
    private var runStartedAt = 0L
    private var runStartedMillis = 0L
    private var runPlace: FillerPlace? = null
    private var pendingSession: FillerSession? = null

    /** Bytes the finished passes of a multi-pass run wrote, so the result and the history count the whole run. */
    private var priorPassBytes = 0L

    /** Number of passes that reached [FillerOutcome.DONE] during the current run (FILLER-0265). */
    private var completedPasses = 0
    private val initialSelection = viewModelScope.launch {
        try {
            refreshPending()
            (savedState.get<String>(KEY_LOCATION) ?: startLocation())?.let { select(it) }
        } finally {
            mutableState.update { it.copy(changingFolder = false) }
        }
    }

    fun onFolderPicked(location: String) {
        viewModelScope.launch {
            initialSelection.join()
            changeFolder {
                resolver.grant(location)
                select(location, remember = true)
            }
        }
    }

    fun useAppFolder() {
        changeFolder {
            val location = resolver.defaultLocation()
            if (location == null) {
                mutableState.update { it.copy(outcome = FillerOutcome.NO_ACCESS) }
            } else {
                select(location, remember = true)
            }
        }
    }

    private fun changeFolder(change: suspend () -> Unit) {
        if (!state.value.canChangeFolder || run?.isActive == true) return
        mutableState.update { it.copy(changingFolder = true) }
        viewModelScope.launch {
            try {
                change()
            } finally {
                mutableState.update { it.copy(changingFolder = false) }
            }
        }
    }

    /** The kept pick while it can be filled, otherwise app-owned Downloads; the pick stays kept either way. */
    private suspend fun startLocation(): String? =
        chosenFolder.read()?.takeIf { usable(it) } ?: resolver.defaultLocation()

    private suspend fun usable(location: String): Boolean =
        resolver.place(location)?.let { storage.validate(it.target) } == true

    /**
     * Applies one of [FillerUiState.RESERVE_CHOICES_BYTES]; the value belongs to the next run only. Any other
     * value is ignored, so nothing below [FILLER_MIN_RESERVE_BYTES] reaches the state by this route.
     */
    fun chooseReserve(bytes: Long) {
        if (bytes !in FillerUiState.RESERVE_CHOICES_BYTES) return
        mutableState.update {
            if (it.running) {
                it
            } else {
                it.copy(reserveBytes = bytes, outcome = outcomeForReserve(it, bytes))
            }
        }
    }

    /** Sets the pass count of the next run (FILLER-0116); ignored while a run is going or out of 1..3. */
    fun choosePasses(count: Int) {
        if (count !in 1..FillerUiState.MAX_PASSES) return
        mutableState.update { if (it.running) it else it.copy(passCount = count) }
    }

    /** Sets the per-pass amount: null is all free space, 0 an invalid custom amount, otherwise bytes. */
    fun chooseFillLimit(bytes: Long?) {
        if (bytes != null && bytes < 0) return
        mutableState.update { if (it.running) it else it.copy(fillLimitBytes = bytes) }
    }

    /**
     * Runs the chosen number of passes one after another (FILLER-0116). Each pass is a whole engine run, so its files
     * are deleted before the next pass measures the space again; a stop, an error or an unfinished cleanup ends the
     * run and no further pass starts.
     */
    fun start() {
        val current = state.value
        val place = current.place
        if (!current.canStart || place == null || run?.isActive == true) return
        val passes = current.passCount
        val limit = current.fillLimitBytes
        val firstPlan = current.passPlanBytes
        beginTracking(place)
        mutableState.update {
            it.copy(
                running = true,
                plannedBytes = firstPlan,
                writtenBytes = 0,
                remainingMillis = null,
                outcome = null,
                currentPass = 1,
            )
        }
        run = viewModelScope.launch {
            var outcome = FillerOutcome.CANCELLED
            try {
                for (pass in 1..passes) {
                    val planned = if (pass == 1) {
                        firstPlan
                    } else {
                        val free = ((storage.availableBytes(place.target) ?: 0) - current.reserveBytes).coerceAtLeast(0)
                        limit?.let { minOf(it, free) } ?: free
                    }
                    estimator.reset()
                    estimator.record(0, nowMillis())
                    mutableState.update {
                        it.copy(currentPass = pass, plannedBytes = planned, writtenBytes = 0, remainingMillis = null)
                    }
                    outcome = outcomeOf(
                        engine.run(place.target, current.reserveBytes, limit) { written ->
                            val now = nowMillis()
                            estimator.record(written, now)
                            speedWindow.record(priorPassBytes + written, now)
                            mutableState.update {
                                it.copy(
                                    writtenBytes = written,
                                    remainingMillis = estimator.remainingMillis(planned),
                                    bytesPerSecond = speedWindow.bytesPerSecond(),
                                )
                            }
                        },
                    )
                    if (outcome == FillerOutcome.DONE) completedPasses = pass
                    if (outcome != FillerOutcome.DONE || pass == passes) break
                    priorPassBytes += state.value.writtenBytes
                    outcome = FillerOutcome.CANCELLED
                }
            } finally {
                withContext(NonCancellable) { finishRun(outcome) }
            }
        }
    }

    fun cancel() {
        run?.cancel()
    }

    /**
     * Fills the rest of a stopped fill with the files it left (owner decision of 2026-11-16, S0049; cap, reserve,
     * and prior-byte accounting in FILLER-0225). The continuation keeps the session's own files and ends like a
     * started fill, so everything is deleted at the end. It honors the session's persisted reserve and optional
     * fill limit (falling back to the screen's reserve for legacy journals) and counts already-written bytes in
     * live progress and summary totals.
     */
    fun resume() {
        val current = state.value
        val session = pendingSession
        if (session == null || run?.isActive == true || !current.canResume) return
        val reserve = session.reserveBytes ?: current.reserveBytes
        run = viewModelScope.launch {
            val priorWritten = engine.writtenBytes(session).coerceAtLeast(0L)
            val free = ((storage.availableBytes(session.target) ?: 0L) - reserve).coerceAtLeast(0L)
            val remainingCap = session.limitBytes?.let { (it - priorWritten).coerceAtLeast(0L) }
            val additionalPlanned = remainingCap?.let { minOf(it, free) } ?: free
            val totalPlanned = priorWritten + additionalPlanned
            beginTracking(current.pending, initialWritten = priorWritten)
            mutableState.update {
                it.copy(
                    running = true,
                    plannedBytes = totalPlanned,
                    writtenBytes = priorWritten,
                    remainingMillis = null,
                    outcome = null,
                )
            }
            var outcome = FillerOutcome.CANCELLED
            try {
                outcome = outcomeOf(
                    engine.resume(session, reserve) { totalWritten ->
                        val now = nowMillis()
                        estimator.record(totalWritten, now)
                        speedWindow.record(totalWritten, now)
                        mutableState.update {
                            it.copy(
                                writtenBytes = totalWritten,
                                remainingMillis = if (totalPlanned > priorWritten) {
                                    estimator.remainingMillis(totalPlanned)
                                } else {
                                    null
                                },
                                bytesPerSecond = speedWindow.bytesPerSecond(),
                            )
                        }
                    },
                )
                if (outcome == FillerOutcome.DONE) completedPasses = 1
            } finally {
                withContext(NonCancellable) { finishRun(outcome) }
            }
        }
    }

    fun retryCleanup() {
        val session = pendingSession ?: return
        if (!state.value.canChangeFolder || run?.isActive == true) return
        run = viewModelScope.launch {
            val cleaned = engine.retryCleanup(session)
            refreshPending()
            mutableState.update {
                it.copy(
                    outcome = if (cleaned) FillerOutcome.CLEANUP_DONE else FillerOutcome.CLEANUP_INCOMPLETE,
                    lastRun = null,
                )
            }
            state.value.place?.let { select(it.target.location) }
        }
    }

    /** A lowered reserve was chosen for this run only, so the next start screen offers the default again. */
    private suspend fun finishRun(outcome: FillerOutcome) {
        val written = priorPassBytes + state.value.writtenBytes
        priorPassBytes = 0
        val finishedPasses = completedPasses
        completedPasses = 0
        val elapsed = (nowMillis() - runStartedMillis).coerceAtLeast(0)
        refreshPending()
        val residual = pendingSession != null
        val shown = if (residual && outcome != FillerOutcome.BUSY) FillerOutcome.CLEANUP_INCOMPLETE else outcome
        state.value.place?.let { select(it.target.location) }
        val recorded = manualOutcomeOf(shown, written)
        mutableState.update {
            it.copy(
                running = false,
                currentPass = 0,
                writtenBytes = written,
                remainingMillis = null,
                bytesPerSecond = null,
                outcome = shown,
                reserveBytes = FILLER_RESERVE_BYTES,
                lastRun = if (recorded != null) RunSummary(written, elapsed, finishedPasses) else null,
            )
        }
        val where = runPlace
        if (recorded != null && where != null) {
            recordRun(ManualRunRecord(runStartedAt, where.folderName, where.volumeName, written, elapsed, recorded))
        }
    }

    /** The run's clocks and speed window start from [initialWritten]; [place] names the folder the history will list. */
    private fun beginTracking(place: FillerPlace?, initialWritten: Long = 0L) {
        val now = nowMillis()
        estimator.reset()
        estimator.record(initialWritten, now)
        speedWindow.reset()
        speedWindow.record(initialWritten, now)
        runStartedAt = System.currentTimeMillis()
        runStartedMillis = now
        runPlace = place
        priorPassBytes = 0
        completedPasses = 0
        mutableState.update { it.copy(bytesPerSecond = null, lastRun = null) }
    }

    /**
     * What a finished run is called in the history, or null when the engine refused to run (busy, no access, no
     * space) and so no manual fill took place.
     */
    private fun manualOutcomeOf(shown: FillerOutcome, written: Long): ManualRunOutcome? =
        when (shown) {
            FillerOutcome.DONE -> ManualRunOutcome.DONE
            FillerOutcome.CANCELLED -> ManualRunOutcome.STOPPED
            FillerOutcome.FAILED -> ManualRunOutcome.FAILED
            // Also what an engine refusal reports while an older leftover is pending: nothing was written then.
            FillerOutcome.CLEANUP_INCOMPLETE -> if (written > 0) ManualRunOutcome.CLEANUP_PENDING else null
            else -> null
        }

    /** Monotonic, so a wall-clock change during a long run cannot turn the estimate negative. */
    private fun nowMillis(): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

    private suspend fun select(location: String, remember: Boolean = false) {
        if (remember) {
            savedState[KEY_LOCATION] = location
            mutableState.update { it.copy(outcome = null, lastRun = null) }
        }
        val place = resolver.place(location)
        if (place == null) {
            mutableState.update {
                it.copy(
                    place = null,
                    accessible = false,
                    usingAppFolder = false,
                    availableBytes = null,
                    totalBytes = null,
                    outcome = FillerOutcome.NOT_LOCAL,
                )
            }
            return
        }
        val accessible = storage.validate(place.target)
        if (remember && accessible) chosenFolder.save(location)
        val available = if (accessible) storage.availableBytes(place.target) else null
        val total = if (accessible) totalBytesOf(place.target) else null
        val defaultLocation = resolver.defaultLocation()
        val isAppFolder = defaultLocation != null && place.target.location == defaultLocation
        mutableState.update {
            it.copy(
                place = place,
                accessible = accessible,
                usingAppFolder = isAppFolder,
                availableBytes = available,
                totalBytes = total,
                outcome = it.outcome ?: selectionProblem(accessible, available, it.reserveBytes),
            )
        }
    }

    private suspend fun refreshPending() {
        val session = engine.pendingSessions().firstOrNull()
        pendingSession = session
        val described = session?.let { resolver.place(it.target.location) }
        val accessibleStorage = session != null && storage.validate(session.target)
        val pendingAvailable = if (accessibleStorage) storage.availableBytes(session.target) else null
        val pendingWritten = if (accessibleStorage) engine.writtenBytes(session).coerceAtLeast(0L) else 0L
        mutableState.update {
            it.copy(
                pending = described ?: session?.let(::unnamedPlace),
                pendingAccessible = accessibleStorage,
                pendingAvailableBytes = pendingAvailable,
                pendingWrittenBytes = pendingWritten,
                pendingReserveBytes = session?.reserveBytes,
                pendingLimitBytes = session?.limitBytes,
            )
        }
    }

    private fun selectionProblem(accessible: Boolean, available: Long?, reserveBytes: Long): FillerOutcome? = when {
        !accessible -> FillerOutcome.NO_ACCESS
        available == null -> FillerOutcome.MEASUREMENT_UNAVAILABLE
        available <= reserveBytes -> FillerOutcome.INSUFFICIENT_SPACE
        else -> null
    }

    /** Only the no-space verdict depends on the reserve, so any other shown outcome is kept as it is. */
    private fun outcomeForReserve(current: FillerUiState, reserveBytes: Long): FillerOutcome? {
        val dependsOnReserve = current.outcome == null || current.outcome == FillerOutcome.INSUFFICIENT_SPACE
        return if (current.place != null && dependsOnReserve) {
            selectionProblem(current.accessible, current.availableBytes, reserveBytes)
        } else {
            current.outcome
        }
    }

    private fun outcomeOf(result: FillerResult): FillerOutcome = when (result) {
        FillerResult.Busy -> FillerOutcome.BUSY
        FillerResult.InvalidTarget -> FillerOutcome.NO_ACCESS
        FillerResult.MeasurementUnavailable -> FillerOutcome.MEASUREMENT_UNAVAILABLE
        FillerResult.InsufficientSpace -> FillerOutcome.INSUFFICIENT_SPACE
        FillerResult.PendingCleanup -> FillerOutcome.CLEANUP_INCOMPLETE
        is FillerResult.Finished ->
            if (result.cleanupComplete) FillerOutcome.DONE else FillerOutcome.CLEANUP_INCOMPLETE
        is FillerResult.Failed -> if (result.cleanupComplete) FillerOutcome.FAILED else FillerOutcome.CLEANUP_INCOMPLETE
    }

    /** A card that is not inserted cannot be named by the platform; its volume id is all that is left. */
    private fun unnamedPlace(session: FillerSession) =
        FillerPlace(session.target, session.target.volumeId, session.target.volumeId)

    companion object {
        private const val KEY_LOCATION = "filler_location"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as FillerApplication
                FillerViewModel(
                    app.engine,
                    app.storage,
                    app.storage,
                    app.chosenFolder,
                    createSavedStateHandle(),
                    app.storage::totalBytes,
                    app.manualRuns::add,
                )
            }
        }
    }
}
