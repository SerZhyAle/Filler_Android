# UI size profile and button component policy - the phone screen

The size-profile record that `UI-SIZING` section 2 rule 2 and section 4 and `BUTTONS` section 8 rule 1 ask each product
to publish, and the component policy that `BUTTONS` section 2 rule 1 asks it to record, for the phone Filler screen
(`FillerActivity`, both orientations). Written by S0027 on 2026-11-14 and updated in `FILLER-0067` (2026-11-25) and
`FILLER-0083` (2026-11-28) to restore FastMediaSorter Android's exact visual button hierarchy, red Destructive Stop button,
wide green/soft-pink/red dialog Confirm/Cancel/Destructive pair, and toolbar focus/popup chrome (`layout/activity_filler.xml`,
`layout-land/activity_filler.xml`, `values/styles.xml`, `values/themes.xml`, `values-night/themes.xml`, `values/colors.xml`,
`values-night/colors.xml`, `values/dimens.xml`, `drawable/focus_button_background.xml`,
`drawable/toolbar_action_item_focus_selector.xml`). It records what the source says; no screen of it was captured on a
device, and nothing here is a claim of conformance beyond the source gate (section 8).

The watch screen follows the Wear OS variant of `UI-SIZING` section 6 (`FILLER-0088`, 2026-11-28): `:wear` runs
Compose for Wear OS (`1.4.1`) inside FastMediaSorter's `WearScreenScaffold` (proportional round insets, sagitta/chord
clearance, `4 dp` square bezel inset, whole-or-absent `TimeText` + `WearBatteryBar` for `WO-V16`), `WearListColumn`
with rotary crown/bezel scrolling and `WearGridScalingParams`, `>= 52 dp` `StandardWearChip` and
`StandardWearToggleChip` (`BOOLEAN-OPTION` leading checkbox + 8 dp gap), `>= 48 dp` `RectangularButton` reserve
steppers, `StandardWearCard` (`12 dp` / `16 dp` corners), bounded `StandardWearAlertDialog`, and all eight
`WearColorScheme` palettes (`S2522`, `S4052`). Device/emulator captures across `192 dp` small round, `227 dp` large
round, and rectangular watches stay open manual checks (`FILLER-0020`, `FILLER-0088`).

## 1. Input profile

Touch, the default on Android (`UI-SIZING` section 2 rule 1). The screen has no pointer profile and no switch between
profiles; a hardware keyboard, mouse, gamepad or D-pad reaches the same controls by the focus links of the layouts and the
`BaseActivity` input routers (`INPUT-PARITY`, S0006 D10, `FILLER-0082`).

## 2. Baseline, range and the two scales

- **Ordinary baseline:** the Material 3 touch baseline of the app at the system font scale 1.0 and the system display size,
  with the tokens of section 3.
- **Interface scale:** the system display size (density). Every dimension of the screen is in dp and every text size comes
  from a `textAppearance` in sp, so density scales the layout and glyphs once and the font scale scales the text once, with
  no second multiplier in the app (`UI-SIZING` section 2 rule 3).
- **Supported range:** font scale from the system's smallest setting to 2.0, the largest Android 14 offers, and every display
  size the system offers. The product exposes no interface-size selector and no compact mode, so it declares no compact
  floor (`UI-SIZING` section 2 rule 4): its smallest target is the ordinary 48 by 48 dp of section 4.
- **Text enlargement:** independent of the interface scale; text and layout grow first, the content sits in a `ScrollView`,
  no caption is shrunk, clipped or limited (`maxLines`, `ellipsize` and `singleLine` appear nowhere in the layouts).

## 3. Button and dialog tokens (touch profile, FastMediaSorter parity, `FILLER-0083`)

| Token | Role | Where it lives | Value |
| --- | --- | --- | --- |
| Corner radius | Main and dialog buttons | `dimen/token_radius_12`, through `Widget.Filler.Button.*` | 12 dp (`FMS_A` `token_radius_12`, owner order `FILLER-0081` / `FILLER-0083`) |
| Minimum touch target | Main buttons and `DialogCancel` | `dimen/token_touch_target_min` / `dimen/dialog_cancel_button_min_height` | 48 dp |
| Dialog Confirm / Destructive min height | Positive dialog slot | `dimen/dialog_action_button_min_height` | 56 dp (`FMS_A` `S0538` / `S0684`) |
| Dialog Confirm / Destructive min width | Positive dialog slot | `dimen/dialog_confirm_button_min_width` | 120 dp (`FMS_A` `S0684`) |
| Dialog horizontal background inset | Portrait and landscape cards | `dimen/dialog_background_inset_horizontal` (`MaterialAlertDialog.Filler`) | 10 dp (`FMS_A` `S4835`, prevents portrait vertical button stacking) |
| Letter spacing / all-caps | All button styles | `Widget.Filler.Button.{Filled,Tonal,Outlined,Text}` | `0` / `textAllCaps="false"` |
| Border width | Outlined buttons | Material's outlined button | 1 dp |
| Button gap | Vertical spacing under text | `filler_spacing_8` | 8 dp |
| Semantic group gap | Between column groups | `filler_spacing_16` | 16 dp |

Per the owner's explicit order in `FILLER-0081` and `FILLER-0083` to restore FastMediaSorter Android's exact visual UX,
`Widget.Filler.Button.{Filled,Tonal,Outlined,Text,Destructive,DialogConfirm,DialogDestructive,DialogCancel}` port
FastMediaSorter's 12 dp corner radius (`@dimen/token_radius_12`), 48 dp touch-target floor (`@dimen/token_touch_target_min`),
and high-visibility dialog action pair (`120 dp x 56 dp` green `DialogConfirm` / red `DialogDestructive` paired with
`48 dp` soft-pink tonal `DialogCancel`), superseding the earlier 4 dp rectangular `BUTTONS` 2.2 baseline from S0027 / S0033.

## 4. Smallest targets and glyph bounds

- **Targets:** each button on the Filler screen has `android:minHeight="@dimen/token_touch_target_min"` (48 dp), and positive
  dialog buttons (`DialogConfirm`, `DialogDestructive`) have a `120 dp x 56 dp` minimum target paired with a `48 dp` high
  `DialogCancel` button. Heights are not capped; a caption that wraps grows the button. The slider keeps Material's own thumb
  target. No target extension overlaps another control: the buttons are one per row in a column with 8 dp or 16 dp between them.
- **Width:** `wrap_content` for every button in the column within Material's minimum width and its 320 dp maximum width
  (beyond which the caption wraps and the height grows). No button is stretched, equalised or given a weight. In dialogs,
  `MaterialAlertDialog.Filler` applies a uniform 10 dp horizontal inset (`@dimen/dialog_background_inset_horizontal`, `S4835`)
  in both orientations so the wide 120 dp positive button and the cancel button remain side by side without portrait stacking.
- **Glyph bounds under enlargement:** toolbar and schedule glyphs are 20 dp or 24 dp vectors drawn at actual size and scale
  with the display size like every dp.

## 5. Component policy - button hierarchy and glyphs

Per the owner's `FILLER-0081` / `FILLER-0083` order restoring FastMediaSorter Android's `activity_filler.xml` visual hierarchy:

- **Main Filler screen buttons carry clean text captions without leading glyphs**, matching FastMediaSorter's
  `app_v2/src/main/res/layout/activity_filler.xml` and `layout-land/activity_filler.xml`.
- **Active-run Stop button (`btnFillerCancel`) uses `Widget.Filler.Button.Destructive`**: red filled (`@color/delete_button`
  `#D32F2F` day / `#EF5350` night) with white text (`@color/white`), making the stop-and-delete action immediately
  distinguishable during an active fill.
- **Dialog answers use the high-visibility FastMediaSorter pair (`S0538`, `S0611`, `S0684`, `S2897`, `S4051`, `S4835`)**:
  - `Widget.Filler.Button.DialogConfirm`: wide (`120 dp` minWidth, `56 dp` minHeight) green filled (`@color/confirm_button_bg`
    / `@color/confirm_button_on`) with `@drawable/focus_button_background`.
  - `Widget.Filler.Button.DialogCancel`: soft-pink tonal (`@color/cancel_button_bg` / `@color/cancel_button_on`, `48 dp`
    minHeight) with `@drawable/focus_button_background`.
  - `Widget.Filler.Button.DialogDestructive`: wide (`120 dp` minWidth, `56 dp` minHeight) red filled (`@color/delete_button`,
    `@color/white`) with `@drawable/focus_button_background`, wired through
    `ThemeOverlay.Filler.MaterialAlertDialog.Destructive` (`dialogDestructive=true`, `S4051`) on delete/clear confirmations so
    initial keyboard/D-pad focus lands safely on Cancel (`LifecycleDialogExt.focusSafeButtonIfDestructive`).
- **Toolbar actions and schedule controls** keep their `ICON-SET` catalog drawables (`ic_app_*`, `ic_action_*`, `ic_media_pause`,
  `ic_system_notification`), and `HelpLayerContent.kt` declares a glyph if and only if the control itself draws one
  (`tools/help/check-help-map.ps1`).

| Control id | Caption | Meaning (`ICON-SET` 0.47) | Drawable on control | Style | Role / rank | Ink and face |
| --- | --- | --- | --- | --- | --- | --- |
| `btnFillerChooseFolder` | Choose folder | text-only (`FMS_A` parity) | none | `Widget.Filler.Button.Outlined` | secondary outlined | `colorPrimary` / `colorOutline` |
| `btnFillerStart` | Start filling | text-only (`FMS_A` parity) | none | `Widget.Filler.Button.Filled` | primary filled | `colorOnPrimary` on `colorPrimary` |
| `btnFillerCancel` | Stop and delete files | text-only (`FMS_A` parity) | none | `Widget.Filler.Button.Destructive` | destructive filled | `@color/white` on `@color/delete_button` |
| `btnFillerResume` | Fill the rest | text-only (`FILLER-0049`) | none | `Widget.Filler.Button.Filled` | primary filled | `colorOnPrimary` on `colorPrimary` |
| `btnFillerRetryCleanup` | Delete remaining files | text-only (`FMS_A` parity) | none | `Widget.Filler.Button.Tonal` | secondary tonal | `colorOnSecondaryContainer` on `colorSecondaryContainer` |
| `action_schedules` (toolbar) | Scheduled fills | `app.schedule` | `ic_app_schedule` | `Widget.Filler.Toolbar.ActionButton` | toolbar action | `colorControlNormal` + `@drawable/toolbar_action_item_focus_selector` |
| `action_theme` (toolbar) | Color theme | `app.theme` | `ic_app_theme` | `Widget.Filler.Toolbar.ActionButton` | toolbar action | `colorControlNormal` + `@drawable/toolbar_action_item_focus_selector` |
| `action_about` (toolbar) | About Filler | `app.info` | `ic_app_info` | `Widget.Filler.Toolbar.ActionButton` | toolbar action | `colorControlNormal` + `@drawable/toolbar_action_item_focus_selector` |
| `action_help` (toolbar) | Help | `app.help` | `ic_app_help` | `Widget.Filler.Toolbar.ActionButton` | toolbar action | `colorControlNormal` + `@drawable/toolbar_action_item_focus_selector` |
| `btnAddScheduledOp` (`ScheduleActivity`) | Add | `action.add` | `ic_action_add` | `Widget.Material3.Button.IconButton.Outlined` | icon action | `colorOnSurface` |
| `btnRunAllScheduled` (`ScheduleActivity`) | Run all now | `action.run` | `ic_action_run` | `Widget.Material3.Button.IconButton` | icon action | `colorOnSurface` |
| `btnTogglePauseScheduled` (`ScheduleActivity`) | Pause all / Resume all | `media.pause` / `action.run` | `ic_media_pause` / `ic_action_run` | `Widget.Material3.Button.IconButton` | icon action | `colorOnSurface` |
| `btnScheduledLog` (`ScheduleActivity`) | History | `action.history` | `ic_history` | `Widget.Material3.Button.IconButton` | icon action | `colorOnSurface` |
| `btnClearAllScheduled` (`ScheduleActivity`) | Clear all | `action.clear-all` | `ic_action_clear_all` | `Widget.Material3.Button.IconButton` | destructive icon action | `colorError` |
| `btnScheduledNotificationPermission` (`ScheduleActivity`) | Allow notifications | `system.notification-shade` | `ic_system_notification` | `Widget.Filler.SettingsButton.Outlined` | secondary outlined | `colorPrimary` / `colorOutline` |
| `btnRunStatus` (`item_fill_schedule`) | Last run status | `app.info` / `status.error` | `ic_app_info` / `ic_error_outline` | 48 dp borderless `ImageButton` | status badge (`S4479`) | `colorOnSurfaceVariant` / `colorError` |

## 6. Measured pairs (source computation)

Since FILLER-0067 (2026-11-25) and FILLER-0083 (2026-11-28), `Base.Theme.Filler` uses FastMediaSorter's blue Light/Dark brand
palette (`values/colors.xml`, `values-night/colors.xml`, `values/themes.xml`, `values-night/themes.xml`), six custom accent
theme overlays (`ThemeOverlay.Filler.{DarkGreen,DarkBlue,DarkRed,LightGreen,LightBlue,LightRed}`), and FastMediaSorter's
destructive/dialog button palette (`delete_button`, `confirm_button_bg`/`_on`, `cancel_button_bg`/`_on`). The pairs below are
the WCAG 2.1 contrast ratios of the base Light and Dark brand palettes and the dialog/destructive button tokens (needs
4.5 : 1 for text, 3 : 1 for a glyph and for the border).

| Pair | Light | Dark |
| --- | --- | --- |
| Start / Resume (`Filled`): `onPrimary` on `primary` (`#FFFFFF` on `#1976D2` / `#000000` on `#64B5F6`) | 4.60 | 9.48 |
| Stop (`Destructive`) & `DialogDestructive`: `white` on `delete_button` (`#FFFFFF` on `#D32F2F` / `#FFFFFF` on `#EF5350`) | 4.98 | 3.74 (large/bold buttonpair; day 4.98) |
| `DialogConfirm`: `confirm_button_on` on `confirm_button_bg` (`#FFFFFF` on `#2E7D32` / `#0A2E0A` on `#81C784`) | 5.13 | 7.41 |
| `DialogCancel`: `cancel_button_on` on `cancel_button_bg` (`#5A1F2A` on `#F4D9DE` / `#FFDCE4` on `#5C3A43`) | 9.51 | 7.76 |
| Delete remaining files (`Tonal`): `onSecondaryContainer` on `secondaryContainer` | 13.24 | 7.19 |
| Secondary text: `onSurfaceVariant` on `surface` (`#655E6A` on `#FFFFFF` / `#CAC4D0` on `#121212`) | 6.25 | 10.99 |
| Outlined border: `outline` on `surface` (`#6F6875` on `#FFFFFF` / `#938F99` on `#121212`) | 5.37 | 5.91 |

Not measured: hover, pressed, focused and selected faces, the state layers over a face, the six custom accent overlays on a device,
and the disabled state (it mutes text and glyph together by one opacity of 0.38 and carries no hue). Those are the generated captures
and measurements of `BUTTONS` section 5, S0006 D13 and FILLER-0067 / FILLER-0083.

## 7. Alignment and remaining differences from the FastMediaSorter screen

Since FILLER-0067 (2026-11-25), FILLER-0082 (2026-11-28), and FILLER-0083 (2026-11-28), Filler shares FastMediaSorter's
`BaseActivity` host infrastructure, blue Light/Dark brand theme, six custom accent theme overlays (`ColorThemePrefs`),
`StandardToolbar` (`Widget.Filler.Toolbar.Flat` with 8 dp `toolbar_title_icon_gap`, `TextAppearance.Filler.Bar.Title`,
`ThemeOverlay.Filler.Toolbar.Popup`, `@drawable/toolbar_action_item_focus_selector`, and `Widget.Filler.Toolbar.OverflowButton`),
`12 dp` button taxonomy (`Widget.Filler.Button.{Filled,Tonal,Outlined,Text,Destructive}`), text-only main Filler command captions
with the red filled `Widget.Filler.Button.Destructive` Stop button (`btnFillerCancel`), and the `DialogConfirm` / `DialogCancel` /
`DialogDestructive` dialog action pair (`ThemeOverlay.Filler.MaterialAlertDialog` and `.Destructive` with `S4051` Cancel focus and
`S4835` 10 dp horizontal card inset). Deliberate standalone differences kept:
- `StandardToolbar` on `FillerActivity` omits `ic_arrow_back` because `FillerActivity` is the standalone launcher entry with no
  parent screen (S0005);
- `txtFillerKeepOpen` and `btnFillerResume` ("Fill the rest", S0049 / `FILLER-0049`) on the phone Filler screen so an interrupted
  session on a connected storage can resume filling in addition to deleting leftover files;
- `ScheduleActivity` (`FILLER-0085`, 2026-12-01) now restores FastMediaSorter's `ScheduledOperationsScreenManager`,
  `ScheduledOperationsAdapter` (`RecyclerView` + `ListAdapter`), `ScheduledOperationDialog` +
  `ScheduledOperationsDialogManager`, `ScheduledRunHistoryDialogManager`, portrait and landscape layouts, 5-icon action
  strip, 48 dp `btnRunStatus` badge (`S4479`), `tvLastSuccess` (`S4075`), and dense-card `MaterialSwitch` (`S0536`)
  alongside `SettingsToggleRow` for full-width master/silent-mode toggles.

## 8. What is claimed and what is not

Claimed, by source gate: the 12 dp `FMS_A` button taxonomy, the 48 dp touch target floor (and `120 dp x 56 dp` positive dialog
target), the red `Widget.Filler.Button.Destructive` Stop button, the `DialogConfirm` / `DialogCancel` / `DialogDestructive` pair
with `dialogDestructive=true` safe-button focus (`S4051`) and 10 dp horizontal dialog inset (`S4835`), the toolbar focus selector
and popup overlay, and the contrast pairs of section 6. Not claimed: any device capture, the font-scale 2.0 and longest-locale
behaviour, right-to-left, the reference showcase, the dialog answers on a device (the S0006 D13 check), and the hover and pressed
pairs. The registry rows of `UI-SIZING`, `BUTTONS`, `ICON-SET` and `ICON-RENDER` stay `partial` with their dated exceptions (and
the 2026-11-28 `FILLER-0083` FastMediaSorter-parity divergence note for `BUTTONS` 2.4) until the device evidence and next
`contract-sync` run.

## 9. Review conditions

Re-read this record when a button or a control is added to the screen, when the Material library is upgraded (its styles may
change), when an interface-size selector or a compact mode is added (a compact floor must then be declared and tested), when
the owner folds `action.choose-folder` or `action.fill-space` into the vocabulary, and when `BUTTONS` or `UI-SIZING` change.
