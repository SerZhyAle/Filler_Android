package com.sza.filler.wear.tile

import android.content.Context
import androidx.wear.protolayout.DeviceParametersBuilders
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.wear.R
import com.sza.filler.wear.ui.WatchFillerOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Unit tests for [FillerTileStateResolver], [WearTileLayoutBuilder], and [tileImageResourceId] (FILLER-0089).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FillerTileServiceTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val deviceParams: DeviceParametersBuilders.DeviceParameters =
        DeviceParametersBuilders.DeviceParameters.Builder()
            .setScreenWidthDp(225)
            .setScreenHeightDp(225)
            .setScreenDensity(2.0f)
            .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
            .build()

    @Test
    fun `tileImageResourceId and resourcesVersionOf produce stable keys matching ic_storage`() {
        val id = tileImageResourceId(R.drawable.ic_storage)
        assertEquals("drawable_${R.drawable.ic_storage}", id)

        val content = FillerTileContent(
            availableBytes = 2L shl 30,
            totalBytes = 8L shl 30,
            reserveBytes = FILLER_RESERVE_BYTES,
            running = false,
            percentDone = 0,
            pendingCleanup = false,
            lastOutcome = null,
            lastWrittenBytes = 0L,
        )
        val ids = FillerTileStateResolver.drawableIdsOf(content)
        assertEquals(listOf(R.drawable.ic_storage), ids)
        assertEquals(R.drawable.ic_storage.toString(), FillerTileStateResolver.resourcesVersionOf(ids))
        assertEquals(FillerTileStateResolver.NO_IMAGES_VERSION, FillerTileStateResolver.resourcesVersionOf(emptyList()))
    }

    @Test
    fun `statusLine reflects running, pending cleanup, done, and idle states`() {
        val running = FillerTileContent(
            availableBytes = 2L shl 30,
            totalBytes = 8L shl 30,
            reserveBytes = FILLER_RESERVE_BYTES,
            running = true,
            percentDone = 42,
            pendingCleanup = false,
            lastOutcome = null,
            lastWrittenBytes = 0L,
        )
        assertTrue(FillerTileStateResolver.statusLine(context, running).contains("42%"))

        val pending = running.copy(running = false, pendingCleanup = true)
        assertEquals(
            context.getString(R.string.wear_tile_pending_cleanup),
            FillerTileStateResolver.statusLine(context, pending),
        )

        val done = pending.copy(pendingCleanup = false, lastOutcome = WatchFillerOutcome.DONE, lastWrittenBytes = 100L shl 20)
        assertTrue(FillerTileStateResolver.statusLine(context, done).isNotBlank())

        val unavailable = done.copy(availableBytes = null, totalBytes = null, lastOutcome = null)
        assertEquals(
            context.getString(R.string.wear_tile_storage_unavailable),
            FillerTileStateResolver.freeSpaceLine(context, unavailable),
        )
    }

    @Test
    fun `WearTileLayoutBuilder builds non-null ProtoLayout root across idle and running states`() {
        val builder = WearTileLayoutBuilder(context)
        val idleLayout = builder.build(
            FillerTileContent(
                availableBytes = 2L shl 30,
                totalBytes = 8L shl 30,
                reserveBytes = FILLER_RESERVE_BYTES,
                running = false,
                percentDone = 0,
                pendingCleanup = false,
                lastOutcome = null,
                lastWrittenBytes = 0L,
            ),
            deviceParams,
        )
        assertNotNull(idleLayout.root)

        val runningLayout = builder.build(
            FillerTileContent(
                availableBytes = 1L shl 30,
                totalBytes = 8L shl 30,
                reserveBytes = FILLER_RESERVE_BYTES,
                running = true,
                percentDone = 75,
                pendingCleanup = false,
                lastOutcome = null,
                lastWrittenBytes = 0L,
            ),
            deviceParams,
        )
        assertNotNull(runningLayout.root)
    }
}
