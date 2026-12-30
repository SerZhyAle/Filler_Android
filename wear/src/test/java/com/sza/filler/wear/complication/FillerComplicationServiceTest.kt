package com.sza.filler.wear.complication

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import com.sza.filler.wear.MainActivity
import com.sza.filler.wear.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Unit tests for [FillerComplicationFormatter] covering SHORT_TEXT, RANGED_VALUE, preview data,
 * and storage/run states (FILLER-0117).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FillerComplicationServiceTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun tapPendingIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        101,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @Test
    fun `idle state formats free space, ranged percentage, and tap action for SHORT_TEXT and RANGED_VALUE`() {
        val content = FillerComplicationContent(
            availableBytes = 2_000_000_000L,
            totalBytes = 8_000_000_000L,
            running = false,
            percentDone = 0,
            pendingCleanup = false,
        )
        val tap = tapPendingIntent()

        val shortData = FillerComplicationFormatter.buildComplicationData(
            context = context,
            type = ComplicationType.SHORT_TEXT,
            content = content,
            tapAction = tap,
        ) as ShortTextComplicationData
        assertTrue(shortData.text.getTextAt(context.resources, Instant.EPOCH).isNotBlank())
        assertEquals(
            context.getString(R.string.wear_complication_free_title),
            shortData.title?.getTextAt(context.resources, Instant.EPOCH)?.toString(),
        )
        assertNotNull(shortData.monochromaticImage)
        assertEquals(tap, shortData.tapAction)

        val rangedData = FillerComplicationFormatter.buildComplicationData(
            context = context,
            type = ComplicationType.RANGED_VALUE,
            content = content,
            tapAction = tap,
        ) as RangedValueComplicationData
        assertEquals(0f, rangedData.min, 0.001f)
        assertEquals(100f, rangedData.max, 0.001f)
        assertEquals(25f, rangedData.value, 0.1f)
        assertEquals(tap, rangedData.tapAction)
        assertNotNull(rangedData.monochromaticImage)
    }

    @Test
    fun `compactSize drops the space and the byte letter after a Latin prefix only`() {
        assertEquals("4.9G", FillerComplicationFormatter.compactSize("4.9 GB"))
        assertEquals("900M", FillerComplicationFormatter.compactSize("900\u00A0MB"))
        assertEquals("512B", FillerComplicationFormatter.compactSize("512 B"))
        assertEquals("4,9\u0413\u0411", FillerComplicationFormatter.compactSize("4,9 \u0413\u0411"))
    }

    @Test
    fun `running state reports live fill percentage for text and ranged value`() {
        val running = FillerComplicationContent(
            availableBytes = 1_000_000_000L,
            totalBytes = 8_000_000_000L,
            running = true,
            percentDone = 73,
            pendingCleanup = false,
        )
        val presentation = FillerComplicationFormatter.format(context, running)
        assertEquals("73%", presentation.shortText)
        assertEquals(context.getString(R.string.wear_complication_filling_title), presentation.title)
        assertEquals(73f, presentation.rangedValue, 0.001f)
    }

    @Test
    fun `pending cleanup and unavailable states format cleanly without crashing`() {
        val cleanup = FillerComplicationContent(
            availableBytes = 1_500_000_000L,
            totalBytes = 8_000_000_000L,
            running = false,
            percentDone = 0,
            pendingCleanup = true,
        )
        val cleanupPresentation = FillerComplicationFormatter.format(context, cleanup)
        assertEquals(context.getString(R.string.wear_complication_cleanup_title), cleanupPresentation.title)
        assertEquals(
            context.getString(R.string.wear_complication_cd_cleanup),
            cleanupPresentation.contentDescription,
        )

        val unavailable = FillerComplicationContent(
            availableBytes = null,
            totalBytes = null,
            running = false,
            percentDone = 0,
            pendingCleanup = false,
        )
        val unavailablePresentation = FillerComplicationFormatter.format(context, unavailable)
        assertEquals(FillerComplicationFormatter.UNAVAILABLE_SHORT_TEXT, unavailablePresentation.shortText)
        assertEquals(0f, unavailablePresentation.rangedValue, 0.001f)
        assertEquals(
            context.getString(R.string.wear_complication_cd_unavailable),
            unavailablePresentation.contentDescription,
        )
    }

    @Test
    fun `preview content builds SHORT_TEXT and RANGED_VALUE and returns null for unsupported types`() {
        val preview = FillerComplicationFormatter.previewContent()
        assertNotNull(
            FillerComplicationFormatter.buildComplicationData(
                context = context,
                type = ComplicationType.SHORT_TEXT,
                content = preview,
                tapAction = null,
            ),
        )
        assertNotNull(
            FillerComplicationFormatter.buildComplicationData(
                context = context,
                type = ComplicationType.RANGED_VALUE,
                content = preview,
                tapAction = null,
            ),
        )
        assertNull(
            FillerComplicationFormatter.buildComplicationData(
                context = context,
                type = ComplicationType.LONG_TEXT,
                content = preview,
                tapAction = null,
            ),
        )
    }
}
