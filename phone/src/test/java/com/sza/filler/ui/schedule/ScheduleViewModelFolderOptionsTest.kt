package com.sza.filler.ui.schedule

import android.content.Context
import com.sza.filler.R
import com.sza.filler.data.filler.ChosenFolderStore
import com.sza.filler.data.schedule.FillSchedule
import com.sza.filler.data.schedule.FillScheduleStore
import com.sza.filler.domain.filler.FillerEngine
import com.sza.filler.domain.filler.FillerFile
import com.sza.filler.domain.filler.FillerJournal
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.FillerSession
import com.sza.filler.domain.filler.FillerStorage
import com.sza.filler.domain.filler.FillerTarget
import com.sza.filler.domain.filler.FillerTargetResolver
import com.sza.filler.domain.filler.RunScheduledFillUseCase
import com.sza.filler.run.FillScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

// The folders the add-schedule dialog offers; its first one is where a new schedule starts (FILLER-0097, owner
// decision of 2026-12-03): the main screen's pick while it can be filled, otherwise app-owned Downloads.

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduleViewModelFolderOptionsTest {
    private val storage = FakeStorage()
    private val chosenFolder = FakeChosenFolder()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(context: Context, store: FillScheduleStore) = ScheduleViewModel(
        store = store,
        scheduler = FillScheduler(context),
        resolver = storage,
        scheduledFill = RunScheduledFillUseCase(FillerEngine(storage, IdleJournal()), storage, storage),
        chosenFolder = chosenFolder,
    )

    @Test
    fun theMainScreenPickStandsFirstSoANewScheduleStartsOnIt() = runTest {
        val context = RuntimeEnvironment.getApplication()
        chosenFolder.location = PICKED

        val options = viewModel(context, FillScheduleStore(context, TestScope(testScheduler)))
            .knownFolderOptions(context)

        assertEquals(listOf(PICKED, DEFAULT), options.map { it.location })
        assertEquals(context.getString(R.string.filler_location, "Fill", "Memory card"), options.first().label)
    }

    @Test
    fun withoutAPickANewScheduleStartsOnTheAppFolder() = runTest {
        val context = RuntimeEnvironment.getApplication()

        val options = viewModel(context, FillScheduleStore(context, TestScope(testScheduler)))
            .knownFolderOptions(context)

        assertEquals(listOf(DEFAULT), options.map { it.location })
    }

    @Test
    fun aPickThatCannotBeFilledIsNotOffered() = runTest {
        val context = RuntimeEnvironment.getApplication()
        chosenFolder.location = PICKED
        storage.revoked += PICKED

        val options = viewModel(context, FillScheduleStore(context, TestScope(testScheduler)))
            .knownFolderOptions(context)

        assertEquals(listOf(DEFAULT), options.map { it.location })
    }

    @Test
    fun aPickThatASavedScheduleAlsoUsesAppearsOnceAndStaysFirst() = runTest {
        val context = RuntimeEnvironment.getApplication()
        chosenFolder.location = PICKED
        val store = FillScheduleStore(context, TestScope(testScheduler))
        store.save(
            FillSchedule(
                id = "s1",
                location = PICKED,
                folderName = "Fill",
                volumeName = "Memory card",
                startTimeHour = 3,
                startTimeMinute = 0,
                intervalHours = 24,
                intervalMinutes = 0,
            ),
        )

        val options = viewModel(context, store).knownFolderOptions(context)

        assertEquals(listOf(PICKED, DEFAULT), options.map { it.location })
    }

    private class FakeChosenFolder : ChosenFolderStore {
        var location: String? = null
        override suspend fun read(): String? = location
        override suspend fun save(location: String) {
            this.location = location
        }
    }

    /** App-owned Downloads and one picked folder, both writable until a grant is revoked. */
    private class FakeStorage : FillerStorage, FillerTargetResolver {
        val revoked = mutableSetOf<String>()
        private val places = mapOf(
            DEFAULT to FillerPlace(FillerTarget(DEFAULT, "primary"), "Internal storage", "Download"),
            PICKED to FillerPlace(FillerTarget(PICKED, "card"), "Memory card", "Fill"),
        )

        override suspend fun defaultLocation(): String = DEFAULT
        override suspend fun grant(location: String) = true
        override suspend fun place(location: String): FillerPlace? = places[location]
        override suspend fun validate(target: FillerTarget) = target.location !in revoked
        override suspend fun availableBytes(target: FillerTarget): Long = 0
        override suspend fun create(session: FillerSession, index: Int) = FillerFile("$index")
        override suspend fun append(file: FillerFile, count: Int) = Unit
        override suspend fun cleanup(session: FillerSession) = true
        override suspend fun discardPendingCreate(session: FillerSession) = true
    }

    private class IdleJournal : FillerJournal {
        override suspend fun pendingSessions(): List<FillerSession> = emptyList()
        override suspend fun begin(target: FillerTarget) = FillerSession(UUID.randomUUID().toString(), target)
        override suspend fun prepareCreate(session: FillerSession, index: Int) = Unit
        override suspend fun recordCreated(session: FillerSession, index: Int, file: FillerFile) = Unit
        override suspend fun finish(session: FillerSession) = Unit
        override suspend fun resumeIndex(session: FillerSession): Int = 0
    }

    private companion object {
        const val DEFAULT = "filler://default"
        const val PICKED = "filler://picked"
    }
}
