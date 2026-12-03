package com.sza.filler.wear.ui.settings

import com.sza.filler.companion.WearDataLayerPaths
import com.sza.filler.wear.domain.model.PhoneCompanionState
import com.sza.filler.wear.domain.model.WearOpenUrlOnPhoneOutcome
import com.sza.filler.wear.domain.repository.PhoneCompanionRepository
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/settings/PhoneAppInstallViewModel.kt,
// S4011; FILLER-0089). Deliberate differences:
// - plain controller/state holder without Hilt @HiltViewModel;
// - adds openOnPhone() alongside installOnPhone() for when PhoneCompanionState.PRESENT.

private const val SUBSCRIPTION_TIMEOUT_MS = 5_000L

/**
 * State holder for the companion phone actions on watch About (`Install on phone` when phone capability
 * is absent; `Open on phone` when phone capability is present, `S4011`).
 */
class PhoneAppInstallController(
    private val companionRepository: PhoneCompanionRepository,
    private val openUrlOnPhoneRepository: WearOpenUrlOnPhoneRepository,
    private val scope: CoroutineScope,
    val isPlayInstall: Boolean,
) {
    init {
        companionRepository.refresh()
    }

    val companionState: StateFlow<PhoneCompanionState> = companionRepository.state

    val isInstallOfferAvailable: StateFlow<Boolean> = companionRepository.state
        .map { it == PhoneCompanionState.ABSENT }
        .stateIn(scope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), false)

    val isOpenOnPhoneAvailable: StateFlow<Boolean> = companionRepository.state
        .map { it == PhoneCompanionState.PRESENT }
        .stateIn(scope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), false)

    private val mutableOutcome = MutableStateFlow<WearOpenUrlOnPhoneOutcome?>(null)
    val outcome: StateFlow<WearOpenUrlOnPhoneOutcome?> = mutableOutcome.asStateFlow()

    private var busy = false

    fun refresh() {
        companionRepository.refresh()
    }

    fun installOnPhone() {
        launchCompanionUri(WearDataLayerPaths.MARKET_PLAY_URI)
    }

    fun openOnPhone() {
        launchCompanionUri(WearDataLayerPaths.PHONE_LAUNCH_URI)
    }

    private fun launchCompanionUri(uri: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                mutableOutcome.value = openUrlOnPhoneRepository.openOnPhone(uri)
            } finally {
                busy = false
            }
        }
    }
}
