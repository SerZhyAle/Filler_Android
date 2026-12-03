package com.sza.filler.ui.common.input

import androidx.annotation.StringRes

// Ported from FastMediaSorter (ui/common/input/InputHelpEntry.kt; FILLER-0087).

/**
 * Source-of-truth entry for the [InputHelpDialogFragment] shortcut sheet.
 *
 * @param keys human-readable key or control label (e.g. `"F1"`, `"Tab / Shift+Tab"`).
 *   Kept as a plain string so labels follow `INPUT-CHORD` rule 5 consistently across all locales.
 * @param descriptionRes string resource describing the action in the user's language.
 */
data class InputHelpEntry(
    val keys: String,
    @StringRes val descriptionRes: Int,
) {
    /** Grouping header above a list of [entries]. */
    data class Section(
        @StringRes val titleRes: Int,
        val entries: List<InputHelpEntry>,
    )
}
