package com.sza.filler.ui.common.input

import com.sza.filler.R

// Ported from FastMediaSorter (ui/common/input/InputHelpRegistry.kt, S0230, S0508, S0289; FILLER-0087, FILLER-0238).
// Deliberate differences:
// - scoped to Filler's four UiSurface values (MAIN, SCHEDULED_OPS, SETTINGS, DIALOG);
// - includes explicit keyboard, D-pad/TV, gamepad, and mouse rows matching BaseActivity dispatch;
// - uses plain novice-friendly label "Side Back" instead of technical "XButton1".

/**
 * Central registry of shortcut and input-control help entries per [UiSurface].
 *
 * Every key label follows `INPUT-CHORD` rule 5: Latin modifiers in the order
 * `Ctrl`, `Shift`, `Alt`, `Win` and canonical key names (`Up`, `Down`, `Left`, `Right`,
 * `Enter`, `Esc`, `Tab`, `F1`), never arrow glyphs or translated key names.
 */
object InputHelpRegistry {

    private val MAIN: List<InputHelpEntry.Section> = listOf(
        InputHelpEntry.Section(
            titleRes = R.string.kbm_help_section_screen,
            entries = listOf(
                entry("Up / Down / Left / Right", R.string.kbm_help_main_controls),
                entry("Left / Right", R.string.kbm_help_main_reserve),
                entry("Enter / Space", R.string.kbm_help_nav_activate),
            ),
        ),
    )

    private val SCHEDULED_OPS: List<InputHelpEntry.Section> = listOf(
        InputHelpEntry.Section(
            titleRes = R.string.kbm_help_section_screen,
            entries = listOf(
                entry("Up / Down / Left / Right", R.string.kbm_help_schedule_controls),
                entry("Enter / Space", R.string.kbm_help_nav_activate),
            ),
        ),
    )

    private val SETTINGS: List<InputHelpEntry.Section> = listOf(
        InputHelpEntry.Section(
            titleRes = R.string.kbm_help_section_screen,
            entries = listOf(
                entry("Up / Down", R.string.kbm_help_settings_rows),
                entry("Enter / Space", R.string.kbm_help_settings_activate),
            ),
        ),
    )

    private val DIALOG: List<InputHelpEntry.Section> = listOf(
        InputHelpEntry.Section(
            titleRes = R.string.kbm_help_section_dialog,
            entries = listOf(
                entry("Up / Down / Left / Right", R.string.kbm_help_dialog_arrows),
                entry("Enter / Space", R.string.kbm_help_dialog_confirm),
                entry("Esc / Back", R.string.kbm_help_dialog_cancel),
            ),
        ),
    )

    private val GAMEPAD: List<InputHelpEntry.Section> = listOf(
        InputHelpEntry.Section(
            titleRes = R.string.kbm_help_section_gamepad,
            entries = listOf(
                entry("LeftStick / D-pad", R.string.kbm_help_gamepad_left_stick),
                entry("RightStick", R.string.kbm_help_gamepad_right_stick),
                entry("L1 / R1", R.string.kbm_help_gamepad_shoulders),
            ),
        ),
    )

    private val MOUSE: List<InputHelpEntry.Section> = listOf(
        InputHelpEntry.Section(
            titleRes = R.string.kbm_help_section_mouse,
            entries = listOf(
                entry("Wheel", R.string.kbm_help_mouse_wheel),
                entry("Side Back", R.string.kbm_help_mouse_back),
                entry("RightClick", R.string.kbm_help_mouse_context),
            ),
        ),
    )

    private val GLOBAL: List<InputHelpEntry.Section> = listOf(
        InputHelpEntry.Section(
            titleRes = R.string.kbm_help_section_global,
            entries = listOf(
                entry("F1", R.string.kbm_help_global_f1),
                entry("Tab / Shift+Tab", R.string.kbm_help_global_tab),
                entry("Esc / Back", R.string.kbm_help_global_back),
            ),
        ),
    )

    /** Returns the input help sections for [surface] followed by gamepad, mouse, and global rows. */
    fun get(surface: UiSurface): List<InputHelpEntry.Section> {
        val primary = when (surface) {
            UiSurface.MAIN -> MAIN
            UiSurface.SCHEDULED_OPS -> SCHEDULED_OPS
            UiSurface.SETTINGS -> SETTINGS
            UiSurface.DIALOG -> DIALOG
        }
        return primary + GAMEPAD + MOUSE + GLOBAL
    }

    private fun entry(keys: String, descriptionRes: Int) =
        InputHelpEntry(keys = keys, descriptionRes = descriptionRes)
}
