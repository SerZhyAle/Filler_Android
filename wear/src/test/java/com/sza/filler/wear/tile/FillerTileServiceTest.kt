package com.sza.filler.wear.tile

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.material.CircularProgressIndicator
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.layouts.EdgeContentLayout
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import com.sza.filler.data.filler.FillerSessionJournal
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.wear.R
import com.sza.filler.wear.data.WatchFillerStorage
import com.sza.filler.wear.registerFreeBytes
import com.sza.filler.wear.runWatchTest
import com.sza.filler.wear.ui.WatchFillerOutcome
import com.sza.filler.wear.ui.WatchFillerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment

/**
 * Unit tests for [FillerTileStateResolver], [WatchTileQuickAction], [WearTileLayoutBuilder],
 * and [tileImageResourceId] (FILLER-0089, FILLER-0117).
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

        val content = idleContent()
        val ids = FillerTileStateResolver.drawableIdsOf(content)
        assertEquals(listOf(R.drawable.ic_storage), ids)
        assertEquals(R.drawable.ic_storage.toString(), FillerTileStateResolver.resourcesVersionOf(ids))
        assertEquals(FillerTileStateResolver.NO_IMAGES_VERSION, FillerTileStateResolver.resourcesVersionOf(emptyList()))
    }

    @Test
    fun `resolveMode and progressRatio cover idle, insufficient, running, pending cleanup, and unavailable`() {
        val ready = idleContent(availableBytes = 2L shl 30, totalBytes = 8L shl 30)
        assertEquals(FillerTileMode.IDLE_READY, FillerTileStateResolver.resolveMode(ready))
        assertEquals(0.25f, FillerTileStateResolver.progressRatio(ready) ?: -1f, 0.001f)

        val insufficient = idleContent(availableBytes = FILLER_RESERVE_BYTES, totalBytes = 8L shl 30)
        assertEquals(FillerTileMode.IDLE_INSUFFICIENT, FillerTileStateResolver.resolveMode(insufficient))

        val running = ready.copy(running = true, percentDone = 42)
        assertEquals(FillerTileMode.RUNNING, FillerTileStateResolver.resolveMode(running))
        assertEquals(0.42f, FillerTileStateResolver.progressRatio(running) ?: -1f, 0.001f)

        val cleanup = ready.copy(pendingCleanup = true)
        assertEquals(FillerTileMode.PENDING_CLEANUP, FillerTileStateResolver.resolveMode(cleanup))

        val unavailable = ready.copy(availableBytes = null, totalBytes = null)
        assertEquals(FillerTileMode.UNAVAILABLE, FillerTileStateResolver.resolveMode(unavailable))
        assertNull(FillerTileStateResolver.progressRatio(unavailable))
    }

    @Test
    fun `statusLine reflects running, pending cleanup, done, and unavailable states`() {
        val running = idleContent().copy(running = true, percentDone = 42)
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
    fun `idle statusLine says ready or not enough space`() {
        assertEquals(
            context.getString(R.string.wear_tile_ready),
            FillerTileStateResolver.statusLine(context, idleContent()),
        )
        assertEquals(
            context.getString(R.string.filler_result_insufficient_space),
            FillerTileStateResolver.statusLine(context, idleContent(availableBytes = FILLER_RESERVE_BYTES)),
        )
    }

    @Test
    fun `WatchTileQuickAction round-trips wire values through Intent extras`() {
        val fillIntent = Intent().putExtra(
            WatchTileQuickAction.EXTRA_TILE_QUICK_ACTION,
            WatchTileQuickAction.CONFIRM_FILL.wireValue,
        )
        assertEquals(WatchTileQuickAction.CONFIRM_FILL, WatchTileQuickAction.fromIntent(fillIntent))

        val cleanupIntent = Intent().putExtra(
            WatchTileQuickAction.EXTRA_TILE_QUICK_ACTION,
            WatchTileQuickAction.CONFIRM_CLEANUP.wireValue,
        )
        assertEquals(WatchTileQuickAction.CONFIRM_CLEANUP, WatchTileQuickAction.fromIntent(cleanupIntent))

        assertNull(WatchTileQuickAction.fromIntent(Intent()))
        assertNull(WatchTileQuickAction.fromWireValue("unknown"))
    }

    @Test
    fun `WearTileLayoutBuilder renders idle ready tile with progress arc and Fill plus Open actions`() {
        val layout = WearTileLayoutBuilder(context).build(idleContent(), deviceParams)
        val root = layout.root as LayoutElementBuilders.Box
        val edge = requireNotNull(EdgeContentLayout.fromLayoutElement(root.contents.single()))
        assertNotNull(edge.edgeContent?.let(CircularProgressIndicator::fromLayoutElement))

        val clickables = collectClickables(root)
        val fillClick = clickables[FillerTileClickIds.FILL_CONFIRM]
        val openClick = clickables[FillerTileClickIds.OPEN_FILLER]
        assertNotNull(fillClick)
        assertNotNull(openClick)

        val fillLaunch = fillClick?.onClick as ActionBuilders.LaunchAction
        val extra = fillLaunch.androidActivity?.keyToExtraMapping
            ?.get(WatchTileQuickAction.EXTRA_TILE_QUICK_ACTION) as? ActionBuilders.AndroidStringExtra
        assertEquals(WatchTileQuickAction.CONFIRM_FILL.wireValue, extra?.value)
    }

    @Test
    fun `a compact screen keeps only the Fill chip beside the tile's own open tap`() {
        val compactParams = DeviceParametersBuilders.DeviceParameters.Builder()
            .setScreenWidthDp(192)
            .setScreenHeightDp(192)
            .setScreenDensity(2.0f)
            .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
            .build()
        val layout = WearTileLayoutBuilder(context).build(idleContent(), compactParams)
        val clickables = collectClickables(layout.root as LayoutElementBuilders.Box)

        assertNotNull(clickables[FillerTileClickIds.FILL_CONFIRM])
        assertNull(clickables[FillerTileClickIds.OPEN_FILLER])
        assertNotNull(clickables[FillerTileClickIds.TILE_ROOT])
    }

    @Test
    fun `WearTileLayoutBuilder renders running tile with direct Stop LoadAction`() {
        val running = idleContent().copy(running = true, percentDone = 65)
        val layout = WearTileLayoutBuilder(context).build(running, deviceParams)
        val root = layout.root as LayoutElementBuilders.Box
        val edge = requireNotNull(EdgeContentLayout.fromLayoutElement(root.contents.single()))
        assertNotNull(edge.edgeContent?.let(CircularProgressIndicator::fromLayoutElement))

        val clickables = collectClickables(root)
        val stopClick = clickables[FillerTileClickIds.STOP_FILL]
        assertNotNull(stopClick)
        assertTrue(stopClick?.onClick is ActionBuilders.LoadAction)
        assertNull(clickables[FillerTileClickIds.FILL_CONFIRM])
    }

    @Test
    fun `WearTileLayoutBuilder renders cleanup needed tile with Clean up confirmation action`() {
        val cleanup = idleContent().copy(pendingCleanup = true)
        val layout = WearTileLayoutBuilder(context).build(cleanup, deviceParams)
        val root = layout.root as LayoutElementBuilders.Box
        val clickables = collectClickables(root)

        val cleanupClick = clickables[FillerTileClickIds.CLEANUP_CONFIRM]
        assertNotNull(cleanupClick)
        val launch = cleanupClick?.onClick as ActionBuilders.LaunchAction
        val extra = launch.androidActivity?.keyToExtraMapping
            ?.get(WatchTileQuickAction.EXTRA_TILE_QUICK_ACTION) as? ActionBuilders.AndroidStringExtra
        assertEquals(WatchTileQuickAction.CONFIRM_CLEANUP.wireValue, extra?.value)
    }

    @Test
    fun `WearTileLayoutBuilder renders unavailable storage tile with PrimaryLayout and Open action`() {
        val unavailable = idleContent(availableBytes = null, totalBytes = null)
        val layout = WearTileLayoutBuilder(context).build(unavailable, deviceParams)
        val root = layout.root as LayoutElementBuilders.Box
        val primary = requireNotNull(PrimaryLayout.fromLayoutElement(root.contents.single()))
        assertNotNull(primary.primaryChipContent)

        val clickables = collectClickables(root)
        assertNotNull(clickables[FillerTileClickIds.OPEN_FILLER])
        assertNull(clickables[FillerTileClickIds.FILL_CONFIRM])
        assertNull(clickables[FillerTileClickIds.STOP_FILL])
    }

    @Test
    fun `resolveTileContent measures live free storage while running and falls back when unavailable`() = runWatchTest {
        val downloads = requireNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)).canonicalFile
        ShadowEnvironment.setExternalStorageState(downloads, Environment.MEDIA_MOUNTED)
        val initialFree = 2L shl 30
        val liveFree = 1L shl 30
        registerFreeBytes(downloads, liveFree)
        val journalScope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val journal = FillerSessionJournal(context, journalScope)
            val storage = WatchFillerStorage(context, journal)
            val location = requireNotNull(storage.defaultLocation())
            val place = requireNotNull(storage.place(location))
            val runningState = WatchFillerState(
                place = place,
                accessible = true,
                availableBytes = initialFree,
                totalBytes = initialFree,
                running = true,
                plannedBytes = 100L shl 20,
                writtenBytes = 10L shl 20,
                measured = true,
            )

            val liveContent = resolveTileContent(runningState, storage) { false }
            assertEquals(liveFree, liveContent.availableBytes)
            assertEquals(10, liveContent.percentDone)
            assertTrue(liveContent.running)

            ShadowEnvironment.setExternalStorageState(downloads, Environment.MEDIA_UNMOUNTED)
            val fallbackContent = resolveTileContent(runningState, storage) { false }
            assertEquals(initialFree, fallbackContent.availableBytes)
        } finally {
            journalScope.cancel()
        }
    }

    private fun idleContent(
        availableBytes: Long? = 2L shl 30,
        totalBytes: Long? = 8L shl 30,
    ): FillerTileContent = FillerTileContent(
        availableBytes = availableBytes,
        totalBytes = totalBytes,
        reserveBytes = FILLER_RESERVE_BYTES,
        running = false,
        percentDone = 0,
        pendingCleanup = false,
        lastOutcome = null,
        lastWrittenBytes = 0L,
    )

    private fun collectClickables(element: LayoutElementBuilders.LayoutElement?): Map<String, ModifiersBuilders.Clickable> {
        val found = linkedMapOf<String, ModifiersBuilders.Clickable>()
        fun visit(node: LayoutElementBuilders.LayoutElement?) {
            when (node) {
                null -> Unit
                is CompactChip -> {
                    found[node.clickable.id] = node.clickable
                }
                is EdgeContentLayout -> {
                    visit(node.primaryLabelTextContent)
                    visit(node.content)
                    visit(node.secondaryLabelTextContent)
                }
                is PrimaryLayout -> {
                    visit(node.primaryLabelTextContent)
                    visit(node.content)
                    visit(node.secondaryLabelTextContent)
                    visit(node.primaryChipContent)
                }
                is LayoutElementBuilders.Box -> {
                    node.modifiers?.clickable?.let { found[it.id] = it }
                    node.contents.forEach { visit(it) }
                }
                is LayoutElementBuilders.Column -> {
                    node.modifiers?.clickable?.let { found[it.id] = it }
                    node.contents.forEach { visit(it) }
                }
                is LayoutElementBuilders.Row -> {
                    node.modifiers?.clickable?.let { found[it.id] = it }
                    node.contents.forEach { visit(it) }
                }
            }
        }
        visit(element)
        return found
    }
}
