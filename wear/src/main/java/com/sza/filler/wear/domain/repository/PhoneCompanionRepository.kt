package com.sza.filler.wear.domain.repository

import com.sza.filler.wear.domain.model.PhoneCompanionState
import kotlinx.coroutines.flow.StateFlow

/** Observes whether a paired phone has `Filler` installed (`S4011`, `FILLER-0089`). */
interface PhoneCompanionRepository {
    val state: StateFlow<PhoneCompanionState>
    fun refresh()
}
