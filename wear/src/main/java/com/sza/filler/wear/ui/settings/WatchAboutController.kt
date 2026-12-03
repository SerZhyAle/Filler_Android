package com.sza.filler.wear.ui.settings

import com.sza.filler.companion.WearLogReportRefusalReasons
import com.sza.filler.wear.R
import com.sza.filler.wear.data.wear.WearLogReportOutcome
import com.sza.filler.wear.data.wear.WearLogReportSender
import com.sza.filler.wear.domain.model.WearOpenUrlOnPhoneOutcome
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** External link rows displayed in [AboutSettingsScreen] (`FILLER-0089`). */
enum class WatchAboutLinkId {
    WEBSITE,
    DOCUMENTATION,
    PRIVACY,
    SOURCE,
}

/** UI state of the watch diagnostic log transfer action (`S1802`). */
sealed interface WearLogReportState {
    data object Idle : WearLogReportState
    data object Sending : WearLogReportState
    data class Finished(val outcome: WearLogReportOutcome) : WearLogReportState
}

/**
 * State holder for [AboutSettingsScreen] managing companion URL launches (`S2496`, `S3362`) and
 * watch log submission to the paired phone (`S1802`) without Hilt.
 */
class WatchAboutController(
    private val openUrlOnPhoneRepository: WearOpenUrlOnPhoneRepository,
    private val logReportSender: WearLogReportSender,
    private val scope: CoroutineScope,
) {
    private val mutableLinkOutcomes = MutableStateFlow<Map<WatchAboutLinkId, WearOpenUrlOnPhoneOutcome>>(emptyMap())
    val linkOutcomes: StateFlow<Map<WatchAboutLinkId, WearOpenUrlOnPhoneOutcome>> = mutableLinkOutcomes.asStateFlow()

    private val mutableLogReportState = MutableStateFlow<WearLogReportState>(WearLogReportState.Idle)
    val logReportState: StateFlow<WearLogReportState> = mutableLogReportState.asStateFlow()

    private var linkBusy = false

    fun openLinkOnPhone(linkId: WatchAboutLinkId, url: String) {
        if (linkBusy) return
        linkBusy = true
        scope.launch {
            try {
                val outcome = openUrlOnPhoneRepository.openOnPhone(url)
                mutableLinkOutcomes.update { it + (linkId to outcome) }
            } finally {
                linkBusy = false
            }
        }
    }

    fun sendLogReport() {
        if (mutableLogReportState.value is WearLogReportState.Sending) return
        mutableLogReportState.value = WearLogReportState.Sending
        scope.launch {
            val outcome = logReportSender.send()
            mutableLogReportState.value = WearLogReportState.Finished(outcome)
        }
    }

    companion object {
        fun linkOutcomeMessageRes(outcome: WearOpenUrlOnPhoneOutcome): Int = when (outcome) {
            WearOpenUrlOnPhoneOutcome.OPENED -> R.string.about_open_link_opened
            WearOpenUrlOnPhoneOutcome.NO_CONNECTED_PHONE -> R.string.about_open_link_no_phone
            WearOpenUrlOnPhoneOutcome.FAILED -> R.string.about_open_link_failed
        }

        fun logReportOutcomeMessageRes(outcome: WearLogReportOutcome): Int = when (outcome) {
            is WearLogReportOutcome.Delivered -> R.string.about_send_logs_sent
            is WearLogReportOutcome.NoConnectedPhone -> R.string.about_send_logs_no_phone
            is WearLogReportOutcome.PhoneDidNotAnswer -> R.string.about_send_logs_no_answer
            is WearLogReportOutcome.PhoneRefused ->
                if (outcome.reason == WearLogReportRefusalReasons.NOTIFICATIONS_DISABLED) {
                    R.string.about_send_logs_notifications_off
                } else {
                    R.string.about_send_logs_refused
                }
        }
    }
}
