package com.sza.filler.ui.filler

import android.graphics.Typeface
import android.os.Looper
import android.text.format.Formatter
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.sza.filler.R
import com.sza.filler.data.filler.ManualRunHistoryStore
import com.sza.filler.data.filler.ManualRunOutcome
import com.sza.filler.data.filler.ManualRunRecord
import com.sza.filler.databinding.ActivityFillerBinding
import com.sza.filler.databinding.DialogFillerRunHistoryBinding
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.FillerTarget
import com.sza.filler.domain.model.StorageVolumeInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

// UI regression tests for Run history safety/hierarchy and top-placed interrupted-fill recovery card (FILLER-0226).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HistoryAndRecoveryUiTest {

    @Test
    fun portraitRecoveryWarningCardSitsAtTopAndShowsSizeAndFolder() = checkRecoveryCard()

    @Test
    @Config(qualifiers = "land")
    fun landscapeRecoveryWarningCardSitsAtTopAndShowsSizeAndFolder() = checkRecoveryCard()

    @Test
    fun historyDialogBodyMatchesDialogTitlePaddingAndRowHasBoldHeader() {
        Robolectric.buildActivity(FillerActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val store = ManualRunHistoryStore(activity)
            val manager = FillerRunHistoryDialogManager(activity, store)

            val expectedPadding = resolveDimensionPixelSize(activity, androidx.appcompat.R.attr.dialogPreferredPadding)
            val body = DialogFillerRunHistoryBinding.inflate(LayoutInflater.from(activity))
            assertEquals(expectedPadding, body.root.paddingStart)
            assertEquals(expectedPadding, body.root.paddingEnd)

            val record = ManualRunRecord(
                startedAt = 1_735_000_000_000L,
                folderName = "TestFill",
                volumeName = "Internal shared storage",
                writtenBytes = 500_000_000L,
                durationMillis = 10_000L,
                outcome = ManualRunOutcome.DONE,
            )
            val row = manager.toRow(record)
            assertTrue(row.header.contains(activity.getString(R.string.filler_history_outcome_done)))
            assertEquals(activity.getString(R.string.filler_location, "TestFill", "Internal shared storage"), row.place)
            assertTrue(row.stats.contains(formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, 500_000_000L))))

            val itemView = LayoutInflater.from(activity).inflate(R.layout.item_filler_run_history, null)
            val headerView = itemView.findViewById<TextView>(R.id.tvManualHistoryHeader)
            assertNotNull(headerView.typeface)
            assertTrue(headerView.typeface.style and Typeface.BOLD != 0)
        }
    }

    @Test
    fun historyClearAsksDestructiveConfirmationBeforeErasing() {
        ShadowDialog.reset()
        Robolectric.buildActivity(FillerActivity::class.java).create().start().resume().use { controller ->
            val activity = controller.get()
            val store = ManualRunHistoryStore(activity)
            val record = ManualRunRecord(
                startedAt = 1_735_000_000_000L,
                folderName = "TestFill",
                volumeName = "Internal shared storage",
                writtenBytes = 250_000_000L,
                durationMillis = 5_000L,
                outcome = ManualRunOutcome.DONE,
            )
            runBlocking {
                store.clear()
                store.add(record)
            }

            FillerRunHistoryDialogManager(activity, store).show()
            val historyDialog = waitForAlertDialog(expectedCount = 1)
            val clearButton = historyDialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            assertNotNull(clearButton)
            assertEquals(View.VISIBLE, clearButton.visibility)
            assertEquals(
                ContextCompat.getColor(activity, R.color.delete_button),
                clearButton.backgroundTintList?.defaultColor,
            )

            clearButton.performClick()
            val confirmDialog = waitForAlertDialog(expectedCount = 2)
            assertTrue(historyDialog.isShowing)
            assertTrue(isDestructiveTheme(confirmDialog))
            assertEquals(1, runBlocking { store.records().size })

            confirmDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(confirmDialog.isShowing)
            assertTrue(historyDialog.isShowing)
            assertEquals(1, runBlocking { store.records().size })

            clearButton.performClick()
            val secondConfirm = waitForAlertDialog(expectedCount = 3)
            secondConfirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            waitUntil { runBlocking { store.records().isEmpty() } }
            waitUntil { clearButton.visibility == View.GONE }

            val emptyView = historyDialog.findViewById<TextView>(R.id.tvManualHistoryEmpty)
            val listView = historyDialog.findViewById<RecyclerView>(R.id.rvManualHistory)
            assertEquals(View.VISIBLE, emptyView?.visibility)
            assertEquals(View.GONE, listView?.visibility)
            assertEquals(View.GONE, clearButton.visibility)
        }
    }

    private fun checkRecoveryCard() {
        Robolectric.buildActivity(FillerActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val binding = ActivityFillerBinding.bind(activity.findViewById(R.id.fillerRoot))
            val manager = FillerScreenManager(activity, binding)

            val card = binding.fillerCleanupGroup
            assertTrue(card is MaterialCardView)
            val container = card.parent as ViewGroup
            val cardIndex = container.indexOfChild(card)
            val introIndex = container.indexOfChild(binding.txtFillerIntro)
            assertTrue("Warning card must sit above the intro and disabled controls", cardIndex in 0 until introIndex)

            val pickedPlace = FillerPlace(
                target = FillerTarget("content://example/tree/primary%3ATestFill", StorageVolumeInfo.PRIMARY_VOLUME_ID),
                volumeName = "Internal storage",
                folderName = "TestFill",
                isAppFolder = false,
            )
            val leftoverBytes = 1_500_000_000L
            manager.render(
                FillerUiState(
                    place = pickedPlace,
                    accessible = true,
                    availableBytes = 5_000_000_000L,
                    pending = pickedPlace,
                    pendingAccessible = true,
                    pendingAvailableBytes = 5_000_000_000L,
                    pendingWrittenBytes = leftoverBytes,
                ),
            )
            assertEquals(View.VISIBLE, card.visibility)
            assertEquals(activity.getString(R.string.filler_pending_title), binding.txtFillerCleanupTitle.text.toString())
            val expectedSize = formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, leftoverBytes))
            val expectedPlace = activity.getString(
                R.string.filler_location,
                "TestFill",
                activity.getString(R.string.filler_volume_internal),
            )
            val statusText = binding.txtFillerCleanupStatus.text.toString()
            assertTrue("Expected leftover size in '$statusText'", statusText.contains(expectedSize))
            assertTrue("Expected folder and volume in '$statusText'", statusText.contains(expectedPlace))
            assertEquals(View.VISIBLE, binding.btnFillerRetryCleanup.visibility)
            assertTrue(binding.btnFillerRetryCleanup.isEnabled)
            assertEquals(View.VISIBLE, binding.btnFillerResume.visibility)
            assertFalse(binding.btnFillerStart.isEnabled)

            val appPlace = FillerPlace(
                target = FillerTarget("filler://app-downloads", StorageVolumeInfo.PRIMARY_VOLUME_ID),
                volumeName = "Internal storage",
                folderName = "/storage/emulated/0/Android/data/com.sza.filler/files/Download",
                isAppFolder = true,
            )
            manager.render(
                FillerUiState(
                    place = appPlace,
                    accessible = true,
                    availableBytes = 5_000_000_000L,
                    pending = appPlace,
                    pendingAccessible = true,
                    pendingWrittenBytes = 0L,
                ),
            )
            val appFolderLabel = activity.getString(
                R.string.filler_location_app_folder,
                activity.getString(R.string.filler_volume_internal),
            )
            assertEquals(
                activity.getString(R.string.filler_pending_resume, appFolderLabel),
                binding.txtFillerCleanupStatus.text.toString(),
            )

            val disconnectedPlace = FillerPlace(
                target = FillerTarget("content://example/tree/1234-5678%3A", "1234-5678"),
                volumeName = "1234-5678",
                folderName = "1234-5678",
                isAppFolder = false,
            )
            manager.render(
                FillerUiState(
                    pending = disconnectedPlace,
                    pendingAccessible = false,
                    pendingWrittenBytes = 0L,
                ),
            )
            assertEquals(
                activity.getString(R.string.filler_pending_cleanup, "1234-5678"),
                binding.txtFillerCleanupStatus.text.toString(),
            )
            assertEquals(View.GONE, binding.btnFillerResume.visibility)
            assertEquals(View.VISIBLE, binding.btnFillerRetryCleanup.visibility)
        }
    }

    private fun resolveDimensionPixelSize(activity: FillerActivity, attrRes: Int): Int {
        val value = TypedValue()
        assertTrue(activity.theme.resolveAttribute(attrRes, value, true))
        return TypedValue.complexToDimensionPixelSize(value.data, activity.resources.displayMetrics)
    }

    private fun isDestructiveTheme(dialog: AlertDialog): Boolean {
        val value = TypedValue()
        return dialog.context.theme.resolveAttribute(R.attr.dialogDestructive, value, true) &&
            value.type == TypedValue.TYPE_INT_BOOLEAN &&
            value.data != 0
    }

    private fun waitForAlertDialog(expectedCount: Int): AlertDialog {
        waitUntil { ShadowDialog.getShownDialogs().size >= expectedCount }
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun waitUntil(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + WAIT_TIMEOUT_MS
        while (!predicate() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(POLL_MS)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition did not become true within ${WAIT_TIMEOUT_MS}ms", predicate())
    }

    private companion object {
        const val WAIT_TIMEOUT_MS = 2_000L
        const val POLL_MS = 10L
    }
}
