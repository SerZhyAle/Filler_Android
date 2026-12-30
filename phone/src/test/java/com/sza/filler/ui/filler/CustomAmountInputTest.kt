package com.sza.filler.ui.filler

import android.content.res.Configuration
import android.text.InputType
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout
import com.sza.filler.R
import com.sza.filler.databinding.ActivityFillerBinding
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.domain.filler.FillerPlace
import com.sza.filler.domain.filler.FillerTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CustomAmountInputTest {
    @Test
    fun portraitAmountPreservesTheWholeEntry() = checkAmountField()

    @Test
    @Config(qualifiers = "land")
    fun landscapeAmountPreservesTheWholeEntry() = checkAmountField()

    @Test
    fun portraitFillOptionsShowCueStopLabelsAndZeroError() = checkFillOptionsControls()

    @Test
    @Config(qualifiers = "land")
    fun landscapeFillOptionsShowCueStopLabelsAndZeroError() = checkFillOptionsControls()

    private fun checkFillOptionsControls() {
        assertEquals(R.drawable.ic_expand_more, FillerScreenManager.optionsIconRes(expanded = false))
        assertEquals(R.drawable.ic_expand_less, FillerScreenManager.optionsIconRes(expanded = true))
        assertEquals("2", FillerScreenManager.formatStopNumber(2, Locale.US))

        Robolectric.buildActivity(FillerActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val optionsButton = activity.findViewById<MaterialButton>(R.id.btnFillerOptions)
            val optionsGroup = activity.findViewById<View>(R.id.fillerOptionsGroup)
            assertFalse(optionsButton.isActivated)
            assertNotNull(optionsButton.icon)
            assertEquals(View.GONE, optionsGroup.visibility)
            assertTrue(hasAccessibilityAction(optionsButton, AccessibilityNodeInfoCompat.ACTION_EXPAND))
            assertFalse(hasAccessibilityAction(optionsButton, AccessibilityNodeInfoCompat.ACTION_COLLAPSE))

            optionsButton.performClick()
            assertTrue(optionsButton.isActivated)
            assertNotNull(optionsButton.icon)
            assertEquals(View.VISIBLE, optionsGroup.visibility)
            assertTrue(hasAccessibilityAction(optionsButton, AccessibilityNodeInfoCompat.ACTION_COLLAPSE))
            assertFalse(hasAccessibilityAction(optionsButton, AccessibilityNodeInfoCompat.ACTION_EXPAND))

            assertEquals("1", activity.findViewById<TextView>(R.id.txtFillerPassesMin).text.toString())
            assertEquals("2", activity.findViewById<TextView>(R.id.txtFillerPassesMid).text.toString())
            assertEquals("3", activity.findViewById<TextView>(R.id.txtFillerPassesMax).text.toString())

            val amountIds = listOf(
                R.id.txtFillerAmount0,
                R.id.txtFillerAmount1,
                R.id.txtFillerAmount2,
                R.id.txtFillerAmount3,
            )
            FillerUiState.FILL_LIMIT_PRESETS_BYTES.forEachIndexed { index, bytes ->
                val expected = formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, bytes))
                assertEquals(expected, activity.findViewById<TextView>(amountIds[index]).text.toString())
            }
            assertEquals(
                activity.getString(R.string.filler_amount_label_custom),
                activity.findViewById<TextView>(R.id.txtFillerAmount4).text.toString(),
            )
            assertEquals(
                activity.getString(R.string.filler_amount_label_all),
                activity.findViewById<TextView>(R.id.txtFillerAmount5).text.toString(),
            )

            val binding = ActivityFillerBinding.bind(activity.findViewById(R.id.fillerRoot))
            val layout = binding.tilFillerCustomAmount
            val noteView = binding.txtFillerAmountNote
            val manager = FillerScreenManager(activity, binding)
            manager.optionsExpanded = true
            manager.customChosen = true

            manager.render(FillerUiState(accessible = true, availableBytes = 10_000_000_000L, fillLimitBytes = 0L))
            assertTrue(layout.isErrorEnabled)
            assertEquals(activity.getString(R.string.filler_amount_invalid), layout.error?.toString())
            assertEquals(View.GONE, noteView.visibility)

            manager.render(
                FillerUiState(accessible = true, availableBytes = 10_000_000_000L, fillLimitBytes = 5_000_000_000L),
            )
            assertNull(layout.error)
            assertFalse(layout.isErrorEnabled)
            assertEquals(View.GONE, noteView.visibility)

            manager.render(
                FillerUiState(accessible = true, availableBytes = 2_000_000_000L, fillLimitBytes = 5_000_000_000L),
            )
            assertNull(layout.error)
            assertFalse(layout.isErrorEnabled)
            assertEquals(View.VISIBLE, noteView.visibility)
        }
    }

    private fun hasAccessibilityAction(view: View, actionId: Int): Boolean {
        val info = AccessibilityNodeInfoCompat.obtain()
        ViewCompat.onInitializeAccessibilityNodeInfo(view, info)
        return info.actionList.any { it.id == actionId }
    }

    private fun checkAmountField() {
        Robolectric.buildActivity(FillerActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val layout = activity.findViewById<TextInputLayout>(R.id.tilFillerCustomAmount)
            val field = activity.findViewById<EditText>(R.id.editFillerCustomAmount)
            assertTrue(layout.isHintEnabled)
            assertEquals(activity.getString(R.string.filler_amount_custom_hint), layout.hint?.toString())
            assertEquals(InputType.TYPE_CLASS_NUMBER, field.inputType and InputType.TYPE_MASK_CLASS)
            assertTrue(field.inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0)
            for (input in listOf("0,05", "0.05", "-5", "1e30", "1,2.3")) {
                field.text.clear()
                for (character in input) field.text.append(character)
                assertEquals(input, field.text.toString())
                assertEquals(activity.getString(R.string.filler_amount_custom_hint), layout.hint?.toString())
                field.text.replace(0, field.length(), input)
                assertEquals(input, field.text.toString())
            }
        }
    }

    @Test
    fun onlyPositiveDecimalAmountsEnableStart() {
        val ready = FillerUiState(accessible = true, availableBytes = Long.MAX_VALUE)
        for (input in listOf("", "0", "-5", "1e30", "1,2.3", "1..2", "5GB", "Infinity")) {
            val limit = FillerUiState.customLimitBytes(input)
            assertEquals(input, 0L, limit)
            assertFalse(ready.copy(fillLimitBytes = limit).canStart)
        }
        for (input in listOf("0,05", "0.05", ",05", ".05")) {
            val limit = FillerUiState.customLimitBytes(input)
            assertEquals(input, 50_000_000L, limit)
            assertTrue(ready.copy(fillLimitBytes = limit).canStart)
        }
        assertEquals(5_000_000_000L, FillerUiState.customLimitBytes("5"))
    }

    @Test
    fun confirmWarningsTotalsLocalizedZeroAndMultipassBanner() {
        assertEquals(300_000_000L, combinedPassBytes(150_000_000L, 2))
        assertEquals(Long.MAX_VALUE, combinedPassBytes(Long.MAX_VALUE / 2 + 10L, 2))
        assertEquals(150L, combinedPassBytes(150L, 1))
        assertEquals("0\u00A0Б", formatDisplayFileSize(0L, { "0 Б" }, { "0 B" }))
        assertEquals("150\u00A0МБ", formatDisplayFileSize(150_000_000L, { "0 Б" }, { "150 МБ" }))

        Robolectric.buildActivity(FillerActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val ruConfig = Configuration(activity.resources.configuration).apply {
                setLocale(Locale.forLanguageTag("ru"))
            }
            val ruZero = activity.createConfigurationContext(ruConfig).getString(R.string.filler_size_bytes, 0)
            assertEquals("0\u00A0Б", formatNonBreakingFileSize(ruZero))

            val binding = ActivityFillerBinding.bind(activity.findViewById(R.id.fillerRoot))
            val manager = FillerScreenManager(activity, binding)
            val place = FillerPlace(FillerTarget("filler://default", "primary"), "Internal", "Download", true)

            val plain = manager.buildConfirmMessage(
                place = place,
                isAppFolder = true,
                plannedBytes = 150_000_000L,
                remainingFreeBytes = FILLER_RESERVE_BYTES,
                passCount = 1,
            ) as Spanned
            assertEquals(0, plain.getSpans(0, plain.length, ForegroundColorSpan::class.java).size)
            assertEquals(0, plain.getSpans(0, plain.length, WarningBarSpan::class.java).size)

            val lowered = manager.buildConfirmMessage(
                place = place,
                isAppFolder = true,
                plannedBytes = 150_000_000L,
                remainingFreeBytes = 250L shl 20,
                passCount = 1,
            ) as Spanned
            assertEquals(1, lowered.getSpans(0, lowered.length, ForegroundColorSpan::class.java).size)
            assertEquals(1, lowered.getSpans(0, lowered.length, WarningBarSpan::class.java).size)

            val multi = manager.buildConfirmMessage(
                place = place,
                isAppFolder = false,
                plannedBytes = 150_000_000L,
                remainingFreeBytes = 250L shl 20,
                passCount = 2,
            ) as Spanned
            val firstParagraph = multi.toString().substringBefore("\n\n")
            val perPass = formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, 150_000_000L))
            val combined = formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, 300_000_000L))
            assertTrue(firstParagraph.contains(perPass))
            assertTrue(firstParagraph.contains(combined))
            assertEquals(2, multi.getSpans(0, multi.length, ForegroundColorSpan::class.java).size)
            assertEquals(2, multi.getSpans(0, multi.length, WarningBarSpan::class.java).size)

            val wearWarning = activity.getString(R.string.filler_confirm_wear)
            val colorSpans = multi.getSpans(0, multi.length, ForegroundColorSpan::class.java)
            assertTrue(
                colorSpans.any { multi.subSequence(multi.getSpanStart(it), multi.getSpanEnd(it)).toString() == wearWarning },
            )

            manager.render(
                FillerUiState(
                    outcome = FillerOutcome.DONE,
                    writtenBytes = 300_000_000L,
                    lastRun = RunSummary(300_000_000L, 12_000L, completedPasses = 2),
                ),
            )
            assertEquals(
                activity.getString(R.string.filler_result_done_passes, combined, 2),
                binding.txtFillerResult.text.toString().substringBefore("\n"),
            )

            manager.render(
                FillerUiState(
                    outcome = FillerOutcome.DONE,
                    writtenBytes = 150_000_000L,
                    lastRun = RunSummary(150_000_000L, 6_000L, completedPasses = 1),
                ),
            )
            assertEquals(
                activity.getString(R.string.filler_result_done, perPass),
                binding.txtFillerResult.text.toString().substringBefore("\n"),
            )
        }
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun reservePresetLabelsUseCleanDecimalUnits() {
        Robolectric.buildActivity(FillerActivity::class.java).create().use { controller ->
            val activity = controller.get()
            assertEquals("10\u00A0MB", activity.findViewById<TextView>(R.id.txtFillerReserveMin).text.toString())
            assertEquals("100\u00A0MB", activity.findViewById<TextView>(R.id.txtFillerReserveMid).text.toString())
            assertEquals("1\u00A0GB", activity.findViewById<TextView>(R.id.txtFillerReserveMax).text.toString())

            val binding = ActivityFillerBinding.bind(activity.findViewById(R.id.fillerRoot))
            val manager = FillerScreenManager(activity, binding)
            val lowered = 25L shl 20

            manager.render(FillerUiState(accessible = true, totalBytes = null, availableBytes = 4_000_000_000L, reserveBytes = lowered))
            assertEquals(
                activity.getString(R.string.filler_reserve, "25\u00A0MB"),
                binding.txtFillerReserve.text.toString(),
            )

            manager.render(
                FillerUiState(
                    accessible = true,
                    totalBytes = 10_000_000_000L,
                    availableBytes = 4_000_000_000L,
                    reserveBytes = lowered,
                    fillLimitBytes = null,
                ),
            )
            val legend = binding.txtFillerGaugeLegend.text.toString()
            assertTrue("Expected clean kept label in '$legend'", legend.contains("25\u00A0MB"))
            assertFalse("Unexpected binary rounding in '$legend'", legend.contains("26\u00A0MB"))

            val place = FillerPlace(FillerTarget("filler://default", "primary"), "Internal", "Download", true)
            val loweredConfirm = manager.buildConfirmMessage(
                place = place,
                isAppFolder = true,
                plannedBytes = 3_900_000_000L,
                remainingFreeBytes = lowered,
                passCount = 1,
            ).toString()
            assertTrue(loweredConfirm.contains("25\u00A0MB"))
            assertTrue(loweredConfirm.contains(activity.getString(R.string.filler_confirm_reserve_lowered, "1\u00A0GB")))
            assertFalse(loweredConfirm.contains("26\u00A0MB"))
            assertFalse(loweredConfirm.contains("1.1"))
            assertFalse(loweredConfirm.contains("1.0"))

            val cappedFree = 5_320_000_000L
            val cappedConfirm = manager.buildConfirmMessage(
                place = place,
                isAppFolder = true,
                plannedBytes = 1_000_000_000L,
                remainingFreeBytes = cappedFree,
                passCount = 1,
            ).toString()
            val expectedCapped = formatNonBreakingFileSize(Formatter.formatShortFileSize(activity, cappedFree))
            assertTrue(cappedConfirm.contains(expectedCapped))
        }
    }
}
