package com.sza.filler.wear

import android.content.Context
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.companion.WearLogReportCodec
import com.sza.filler.companion.WearLogReportParseResult
import com.sza.filler.companion.WearLogReportPayload
import com.sza.filler.companion.WearLogReportRefusalReasons
import com.sza.filler.companion.WearSettingsSyncCodec
import com.sza.filler.companion.WearSettingsSyncPayload
import com.sza.filler.companion.WearThemeMapper
import com.sza.filler.core.logging.LoggingHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Unit tests for shared companion codecs, theme sync mapping, and [WearLogReportReceiver]
 * (`watch_log_*.txt` pool integration with [LoggingHelper], FILLER-0089).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WearLogBridgeTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        LoggingHelper.resetForTesting()
        LoggingHelper.getLogsDirectory(context).deleteRecursively()
    }

    @After
    fun tearDown() {
        LoggingHelper.resetForTesting()
        LoggingHelper.getLogsDirectory(context).deleteRecursively()
    }

    @Test
    fun `WearLogReportCodec preserves special characters and rejects malformed or unsupported versions`() {
        val payload = WearLogReportPayload(
            requestId = "req-123",
            appVersionName = "2.61.1201.055",
            appVersionCode = 261120105L,
            deviceModel = "Pixel Watch 3",
            androidRelease = "14",
            capturedAtEpochMillis = 1_700_000_000_000L,
            logText = "key=value&flag=<ok>'quoted'",
        )
        val encoded = WearLogReportCodec.serialize(payload)
        val rawJson = String(encoded, Charsets.UTF_8)
        assertTrue(rawJson.contains("key=value&flag=<ok>"))

        val parsed = WearLogReportCodec.parse(encoded) as WearLogReportParseResult.Parsed
        assertEquals(payload, parsed.payload)

        assertEquals(WearLogReportParseResult.Malformed, WearLogReportCodec.parse("{not-json".toByteArray()))
        assertEquals(
            WearLogReportParseResult.UnsupportedVersion(99),
            WearLogReportCodec.parse("""{"requestId":"r1","formatVersion":99,"logText":"hi"}""".toByteArray()),
        )
    }

    @Test
    fun `WearSettingsSyncCodec round-trips and WearThemeMapper ignores AUTO`() {
        val payload = WearSettingsSyncPayload(
            colorScheme = "DARK_BLUE",
            languageTag = "uk",
            updatedAtEpochMillis = 12345L,
            sourceDevice = WearDataLayerPaths.SOURCE_PHONE,
        )
        val decoded = WearSettingsSyncCodec.decode(WearSettingsSyncCodec.encode(payload))
        assertEquals(payload, decoded)

        assertNull(WearThemeMapper.phoneModeToWatchSchemeName("AUTO"))
        assertEquals("LIGHT_GREEN", WearThemeMapper.phoneModeToWatchSchemeName("LIGHT_GREEN"))
        assertEquals("DARK_RED", WearThemeMapper.watchSchemeNameToPhoneMode("DARK_RED"))
    }

    @Test
    fun `WearLogReportReceiver writes watch log file into LoggingHelper export pool and answers ack`() = runBlocking {
        val acks = mutableListOf<ByteArray>()
        var notificationsPosted = 0
        val receiver = WearLogReportReceiver(
            context = context,
            canNotify = { true },
            postNotification = { _, _ -> notificationsPosted++ },
            sendAck = { _, bytes -> acks += bytes },
        )

        val payload = WearLogReportPayload(
            requestId = "req-ok",
            appVersionName = "2.61.1201.055",
            appVersionCode = 261120105L,
            deviceModel = "Galaxy Watch",
            androidRelease = "14",
            capturedAtEpochMillis = 1_700_000_123_456L,
            logText = "watch-line-1\nwatch-line-2",
        )
        receiver.handle("node-1", WearLogReportCodec.serialize(payload))

        val exported = LoggingHelper.getExportableLogFiles(context)
        assertEquals(1, exported.size)
        assertTrue(exported.single().name.startsWith(LoggingHelper.WATCH_LOG_PREFIX))
        assertTrue(exported.single().readText().contains("watch-line-1"))
        assertEquals(1, notificationsPosted)

        val ack = WearLogReportCodec.parseAck(acks.single())
        assertNotNull(ack)
        assertEquals("req-ok", ack!!.requestId)
        assertTrue(ack.accepted)
        assertNull(ack.reason)
    }

    @Test
    fun `WearLogReportReceiver refuses with notifications_disabled when phone notifications are off`() = runBlocking {
        val acks = mutableListOf<ByteArray>()
        val receiver = WearLogReportReceiver(
            context = context,
            canNotify = { false },
            postNotification = { _, _ -> throw AssertionError("Should not post notification") },
            sendAck = { _, bytes -> acks += bytes },
        )

        val payload = WearLogReportPayload(
            requestId = "req-muted",
            appVersionName = "2.61.1201.055",
            appVersionCode = 261120105L,
            deviceModel = "Galaxy Watch",
            androidRelease = "14",
            capturedAtEpochMillis = 1_700_000_223_456L,
            logText = "watch-line-muted",
        )
        receiver.handle("node-1", WearLogReportCodec.serialize(payload))

        assertEquals(1, LoggingHelper.getExportableLogFiles(context).size)
        val ack = WearLogReportCodec.parseAck(acks.single())!!
        assertEquals("req-muted", ack.requestId)
        assertEquals(false, ack.accepted)
        assertEquals(WearLogReportRefusalReasons.NOTIFICATIONS_DISABLED, ack.reason)
    }
}
