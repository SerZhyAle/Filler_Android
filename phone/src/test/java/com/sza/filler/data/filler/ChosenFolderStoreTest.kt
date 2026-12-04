package com.sza.filler.data.filler

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// The kept pick of the main screen (FILLER-0097): what one instance saves, the next process's instance reads.

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChosenFolderStoreTest {

    @Test
    fun nothingIsKeptBeforeTheFirstPick() = runTest {
        assertNull(store().read())
    }

    @Test
    fun theLatestPickIsReadByAnotherInstance() = runTest {
        store().save(FIRST)
        store().save(SECOND)

        assertEquals(SECOND, store().read())
    }

    private fun store() = PreferencesChosenFolderStore(RuntimeEnvironment.getApplication())

    private companion object {
        const val FIRST = "content://com.android.externalstorage.documents/tree/primary%3AFirst"
        const val SECOND = "content://com.android.externalstorage.documents/tree/primary%3ASecond"
    }
}
