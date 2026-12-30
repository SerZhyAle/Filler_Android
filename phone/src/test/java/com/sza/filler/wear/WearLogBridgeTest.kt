package com.sza.filler.wear

import android.content.Context
import com.sza.core.diagnostics.WearLogReportCodec
import com.sza.core.diagnostics.WearLogReportParseResult
import com.sza.core.diagnostics.WearLogReportPayload
import com.sza.core.diagnostics.WearLogReportRefusalReasons
import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.companion.WearSettingsSyncCodec
import com.sza.filler.companion.WearSettingsSyncPayload
import com.sza.filler.companion.WearThemeMapper
import com.sza.filler.core.logging.LogExportHelper
import com.sza.filler.core.logging.LoggingHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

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

    @Test
    fun `WearLogReportCodec accepts old minimal payloads and rejects missing version or invalid UTF-8`() {
        val minimalOld = """{"requestId":"old-1","formatVersion":1,"logText":"ok","legacyExtra":"ignored"}"""
        val parsed = WearLogReportCodec.parse(minimalOld.toByteArray(Charsets.UTF_8)) as WearLogReportParseResult.Parsed
        assertEquals("old-1", parsed.payload.requestId)
        assertEquals("ok", parsed.payload.logText)
        assertEquals("", parsed.payload.appVersionName)
        assertEquals(0L, parsed.payload.appVersionCode)
        assertEquals(0L, parsed.payload.capturedAtEpochMillis)

        val missingVersion = """{"requestId":"old-2","logText":"ok"}"""
        assertEquals(
            WearLogReportParseResult.UnsupportedVersion(0),
            WearLogReportCodec.parse(missingVersion.toByteArray(Charsets.UTF_8)),
        )

        val invalidUtf8 = byteArrayOf(0x7B, 0xFF.toByte(), 0x7D)
        assertEquals(WearLogReportParseResult.Malformed, WearLogReportCodec.parse(invalidUtf8))
    }

    @Test
    fun `WearLogReportReceiver to LogExportHelper redacts watch credentials in exported ZIP`() = runBlocking {
        val secret = "WatchTokenSecret77"
        val receiver = WearLogReportReceiver(
            context = context,
            canNotify = { true },
            postNotification = { _, _ -> },
            sendAck = { _, _ -> },
        )
        val payload = WearLogReportPayload(
            requestId = "req-redact",
            appVersionName = "2.61.1201.055",
            appVersionCode = 261120105L,
            deviceModel = "Galaxy Watch",
            androidRelease = "14",
            capturedAtEpochMillis = 1_700_000_323_456L,
            logText = "sync token=$secret path=/data/user/0/com.sza.filler/files/watch.log",
        )
        receiver.handle("node-1", WearLogReportCodec.serialize(payload))

        val files = LoggingHelper.getExportableLogFiles(context)
        val out = ByteArrayOutputStream()
        LogExportHelper.writeArchiveToStream(context, out, files)
        val watchEntry = readZipEntries(out.toByteArray()).entries.single { (name, _) ->
            name.startsWith(LoggingHelper.WATCH_LOG_PREFIX)
        }.value
        assertFalse(watchEntry.contains(secret))
        assertTrue(watchEntry.contains("[REDACTED]"))
        assertTrue(watchEntry.contains("<APP_DATA>"))
    }

    private fun readZipEntries(bytes: ByteArray): LinkedHashMap<String, String> {
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }
        return entries
    }
}
