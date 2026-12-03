package com.sza.filler.ui.common.input

// Ported from FastMediaSorter (ui/common/input/UiSurface.kt, S0230; FILLER-0087).
// Deliberate differences:
// - includes only Filler's phone surfaces (MAIN, SCHEDULED_OPS, SETTINGS, DIALOG).

/**
 * Semantic UI surface profile used by [InputHelpRegistry] and [InputHelpDialogFragment]
 * to display the keyboard, TV remote, gamepad, and mouse controls relevant to the active screen.
 */
enum class UiSurface {
    /** Main Filler screen (`FillerActivity`). */
    MAIN,

    /** Scheduled operations screen (`ScheduleActivity`). */
    SCHEDULED_OPS,

    /** Settings screen (`SettingsActivity`). */
    SETTINGS,

    /** Modal dialog or picker (`Dialog` / `DialogFragment`). */
    DIALOG,
}
