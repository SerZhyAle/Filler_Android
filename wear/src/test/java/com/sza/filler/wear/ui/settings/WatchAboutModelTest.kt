package com.sza.filler.wear.ui.settings

import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.companion.WearLogReportRefusalReasons
import com.sza.filler.wear.R
import com.sza.filler.wear.core.logging.WearLogBuffer
import com.sza.filler.wear.data.wear.WearLogReportOutcome
import com.sza.filler.wear.data.wear.WearLogReportSender
import com.sza.filler.wear.domain.model.PhoneCompanionState
import com.sza.filler.wear.domain.model.WearOpenUrlOnPhoneOutcome
import com.sza.filler.wear.domain.model.resolvePhoneCompanionState
import com.sza.filler.wear.domain.repository.PhoneCompanionRepository
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [resolvePhoneCompanionState], [PhoneAppInstallController], [WatchAboutController],
 * and [WearLogBuffer] (FILLER-0089).
 */
class WatchAboutModelTest {

    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        WearLogBuffer.clear()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        WearLogBuffer.clear()
        scope.cancel()
    }

    @Test
    fun `resolvePhoneCompanionState covers unreachable, absent, and present states`() {
        assertEquals(
            PhoneCompanionState.PHONE_UNREACHABLE,
            resolvePhoneCompanionState(connectedNodeIds = emptySet(), capableNodeIds = setOf("n1")),
        )
        assertEquals(
            PhoneCompanionState.ABSENT,
            resolvePhoneCompanionState(connectedNodeIds = setOf("n1"), capableNodeIds = setOf("other")),
        )
        assertEquals(
            PhoneCompanionState.PRESENT,
            resolvePhoneCompanionState(connectedNodeIds = setOf("n1", "n2"), capableNodeIds = setOf("n2")),
        )
    }

    @Test
    fun `PhoneAppInstallController switches between Install and Open on phone and deduplicates taps`() = runBlocking {
        val companion = FakePhoneCompanionRepository(PhoneCompanionState.ABSENT)
        val urlGate = CompletableDeferred<WearOpenUrlOnPhoneOutcome>()
        val opener = FakeOpenUrlRepository { urlGate.await() }
        val controller = PhoneAppInstallController(
            companionRepository = companion,
            openUrlOnPhoneRepository = opener,
            scope = scope,
            isPlayInstall = true,
        )

        assertTrue(controller.isInstallOfferAvailable.first())
        assertFalse(controller.isOpenOnPhoneAvailable.first())

        controller.installOnPhone()
        controller.installOnPhone()
        assertEquals(listOf(WearDataLayerPaths.MARKET_PLAY_URI), opener.urls)
        urlGate.complete(WearOpenUrlOnPhoneOutcome.OPENED)
        assertEquals(WearOpenUrlOnPhoneOutcome.OPENED, controller.outcome.value)

        companion.mutableState.value = PhoneCompanionState.PRESENT
        assertTrue(controller.isOpenOnPhoneAvailable.first())
        assertFalse(controller.isInstallOfferAvailable.first())

        controller.openOnPhone()
        assertEquals(
            listOf(WearDataLayerPaths.MARKET_PLAY_URI, WearDataLayerPaths.PHONE_LAUNCH_URI),
            opener.urls,
        )
    }

    @Test
    fun `WatchAboutController records link outcomes and prevents duplicate sendLogs taps`() = runBlocking {
        val opener = FakeOpenUrlRepository { WearOpenUrlOnPhoneOutcome.NO_CONNECTED_PHONE }
        val sendGate = CompletableDeferred<WearLogReportOutcome>()
        var sendCalls = 0
        val sender = object : WearLogReportSender {
            override suspend fun send(): WearLogReportOutcome {
                sendCalls++
                return sendGate.await()
            }
        }
        val controller = WatchAboutController(opener, sender, scope)

        controller.openLinkOnPhone(WatchAboutLinkId.PRIVACY, "https://serzhyale.github.io/Filler_Android/privacy.html")
        assertEquals(
            WearOpenUrlOnPhoneOutcome.NO_CONNECTED_PHONE,
            controller.linkOutcomes.value[WatchAboutLinkId.PRIVACY],
        )

        controller.sendLogReport()
        controller.sendLogReport()
        assertEquals(WearLogReportState.Sending, controller.logReportState.value)
        assertEquals(1, sendCalls)

        sendGate.complete(WearLogReportOutcome.Delivered)
        assertEquals(WearLogReportState.Finished(WearLogReportOutcome.Delivered), controller.logReportState.value)
        assertEquals(R.string.about_send_logs_sent, WatchAboutController.logReportOutcomeMessageRes(WearLogReportOutcome.Delivered))
        assertEquals(
            R.string.about_send_logs_notifications_off,
            WatchAboutController.logReportOutcomeMessageRes(
                WearLogReportOutcome.PhoneRefused(WearLogReportRefusalReasons.NOTIFICATIONS_DISABLED),
            ),
        )
    }

    @Test
    fun `WearLogBuffer bounds retained bytes at 48 KiB and preserves valid UTF-8 boundaries`() {
        val multiByteLine = "Ж".repeat(400)
        repeat(100) { idx ->
            WearLogBuffer.append("$idx:$multiByteLine")
        }
        assertTrue(WearLogBuffer.sizeInBytes <= WearLogBuffer.MAX_BYTES)

        WearLogBuffer.clear()
        val oversizedUtf8 = "Я".repeat(WearLogBuffer.MAX_BYTES)
        WearLogBuffer.append(oversizedUtf8)
        val snapshot = WearLogBuffer.snapshot()
        assertTrue(snapshot.toByteArray(Charsets.UTF_8).size <= WearLogBuffer.MAX_BYTES)
        assertFalse(snapshot.contains('\uFFFD'))
    }

    private class FakePhoneCompanionRepository(initial: PhoneCompanionState) : PhoneCompanionRepository {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<PhoneCompanionState> = mutableState
        override fun refresh() = Unit
    }

    private class FakeOpenUrlRepository(
        private val responder: suspend (String) -> WearOpenUrlOnPhoneOutcome,
    ) : WearOpenUrlOnPhoneRepository {
        val urls = mutableListOf<String>()
        override suspend fun openOnPhone(url: String): WearOpenUrlOnPhoneOutcome {
            urls += url
            return responder(url)
        }
    }
}
