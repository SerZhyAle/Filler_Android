package com.sza.filler.wear.domain.repository

import com.sza.filler.wear.domain.model.WearOpenUrlOnPhoneOutcome

/** Opens an address or companion URI on the paired phone via `RemoteActivityHelper` (`S2496`, `FILLER-0089`). */
interface WearOpenUrlOnPhoneRepository {
    suspend fun openOnPhone(url: String): WearOpenUrlOnPhoneOutcome
}
