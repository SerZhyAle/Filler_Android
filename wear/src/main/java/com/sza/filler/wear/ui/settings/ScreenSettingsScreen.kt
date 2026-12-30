package com.sza.filler.wear.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import com.sza.filler.wear.ui.icons.Language
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.filler.wear.R
import com.sza.filler.wear.core.util.WearLanguageCatalog
import com.sza.filler.wear.data.preferences.WatchPreferencesRepository
import com.sza.filler.wear.domain.model.WearBackgroundMode
import com.sza.filler.wear.ui.common.WEAR_SCREEN_TITLE_TOP_PADDING
import com.sza.filler.wear.ui.common.WearHeadingBackdrop
import com.sza.filler.wear.ui.common.WearLocalAppBackground
import com.sza.filler.wear.ui.common.WearPositionIndicator
import com.sza.filler.wear.ui.common.WearSettingsItem
import com.sza.filler.wear.ui.common.WearSettingsRow
import com.sza.filler.wear.ui.common.packSettingsRows
import com.sza.filler.wear.ui.navigation.WearRoutes
import com.sza.ui.wear.StandardWearChip
import com.sza.ui.wear.StandardWearToggleChip
import com.sza.ui.wear.WearColorScheme
import com.sza.ui.wear.WearListColumn
import com.sza.ui.wear.WearScreenScaffold
import com.sza.ui.wear.rememberWearListState

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/settings/ScreenSettingsScreen.kt,
// S1949, S2093, S2522, S3023, S3362). Deliberate differences:
// - backed by WatchPreferencesRepository directly without Hilt ViewModel;
// - omits FastMediaSorter-only media/file grid view modes and phone-photo wallpaper modes;
// - adds a Language row navigating to LanguageSettingsScreen (Follow system + 13 portfolio locales, FILLER-0088);
// - FILLER-0248: adds top battery-bar clearance on screen title, translucent WearHeadingBackdrop behind title and
//   section captions over branded waves, and contrast-aware WearPositionIndicator.

private val TITLE_BOTTOM_PADDING = 8.dp
private const val CHIPS_PER_ROW = 1

@Composable
fun ScreenSettingsScreen(
    preferences: WatchPreferencesRepository,
    onOpenLanguagePicker: () -> Unit,
    onSettingsSyncRequested: () -> Unit = {},
    listState: ScalingLazyListState = rememberWearListState(positionKey = WearRoutes.SCREEN_SETTINGS),
) {
    val keepScreenAwake by preferences.keepScreenAwake.collectAsStateWithLifecycle()
    val backgroundMode by preferences.backgroundMode.collectAsStateWithLifecycle()
    val colorScheme by preferences.colorScheme.collectAsStateWithLifecycle()
    val appLanguageTag by preferences.appLanguageTag.collectAsStateWithLifecycle()
    val syncWithPhone by preferences.syncWithPhone.collectAsStateWithLifecycle()

    val keepAwakeLabel = stringResource(R.string.screen_settings_keep_awake)
    val syncWithPhoneLabel = stringResource(R.string.wear_setting_sync_with_phone)
    val backgroundLabel = stringResource(R.string.wear_setting_background_mode)
    val colorSchemeLabel = stringResource(R.string.wear_setting_color_scheme)
    val languageLabel = stringResource(R.string.wear_setting_language)
    val currentLanguageDisplay = appLanguageTag?.let(WearLanguageCatalog::endonymFor)
        ?: stringResource(R.string.wear_language_follow_system)

    val keepAwakeItems = listOf(
        WearSettingsItem(fullWidth = true) { narrow ->
            StandardWearToggleChip(
                label = keepAwakeLabel,
                checked = keepScreenAwake,
                onCheckedChange = preferences::setKeepScreenAwake,
                narrow = narrow,
            )
        },
        WearSettingsItem(fullWidth = true) { narrow ->
            StandardWearToggleChip(
                label = syncWithPhoneLabel,
                checked = syncWithPhone,
                onCheckedChange = { enabled ->
                    preferences.setSyncWithPhone(enabled)
                    if (enabled) onSettingsSyncRequested()
                },
                narrow = narrow,
            )
        },
    )
    val backgroundItems = WearBackgroundMode.entries.map { mode ->
        WearSettingsItem(fullWidth = true) { _ ->
            BackgroundModeRow(
                mode = mode,
                groupLabel = backgroundLabel,
                selected = backgroundMode == mode,
                onSelect = { preferences.setBackgroundMode(mode) },
            )
        }
    }
    val colorSchemeItems = WearColorScheme.entries.map { scheme ->
        WearSettingsItem(fullWidth = true) { narrow ->
            ColorSchemeRow(
                scheme = scheme,
                groupLabel = colorSchemeLabel,
                selected = colorScheme == scheme,
                onSelect = {
                    preferences.setColorScheme(scheme)
                    onSettingsSyncRequested()
                },
                narrow = narrow,
            )
        }
    }

    WearScreenScaffold(
        contentPadding = PaddingValues(0.dp),
        scrollState = listState,
        positionIndicator = { WearPositionIndicator(listState) },
        backgroundContent = { WearLocalAppBackground() },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearListColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
            ) {
                item {
                    WearHeadingBackdrop(
                        modifier = Modifier.padding(
                            top = WEAR_SCREEN_TITLE_TOP_PADDING,
                            bottom = TITLE_BOTTOM_PADDING,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.screen_settings_title),
                            style = MaterialTheme.typography.title2,
                            color = MaterialTheme.colors.onBackground,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                items(packSettingsRows(keepAwakeItems, CHIPS_PER_ROW)) { row -> WearSettingsRow(row) }
                item {
                    StandardWearChip(
                        label = languageLabel,
                        secondaryLabel = currentLanguageDisplay,
                        onClick = onOpenLanguagePicker,
                        primary = false,
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                            )
                        },
                    )
                }
                item { GroupCaption(text = backgroundLabel) }
                items(packSettingsRows(backgroundItems, CHIPS_PER_ROW)) { row -> WearSettingsRow(row) }
                item { GroupCaption(text = colorSchemeLabel) }
                items(packSettingsRows(colorSchemeItems, CHIPS_PER_ROW)) { row -> WearSettingsRow(row) }
            }
        }
    }
}

@Composable
private fun GroupCaption(text: String) {
    WearHeadingBackdrop(
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.caption1.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colors.onBackground,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BackgroundModeRow(
    mode: WearBackgroundMode,
    groupLabel: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val label = stringResource(backgroundLabelResFor(mode))
    StandardWearToggleChip(
        label = label,
        checked = selected,
        onCheckedChange = { if (!selected) onSelect() },
        radio = true,
        accessibilityLabel = "$groupLabel: $label",
    )
}

@Composable
private fun ColorSchemeRow(
    scheme: WearColorScheme,
    groupLabel: String,
    selected: Boolean,
    onSelect: () -> Unit,
    narrow: Boolean = false,
) {
    val label = stringResource(colorSchemeLabelResFor(scheme))
    StandardWearToggleChip(
        label = label,
        checked = selected,
        onCheckedChange = { if (!selected) onSelect() },
        radio = true,
        accessibilityLabel = "$groupLabel: $label",
        narrow = narrow,
    )
}

private fun colorSchemeLabelResFor(scheme: WearColorScheme): Int = when (scheme) {
    WearColorScheme.DARK -> R.string.wear_color_scheme_dark
    WearColorScheme.LIGHT -> R.string.wear_color_scheme_light
    WearColorScheme.DARK_GREEN -> R.string.wear_color_scheme_dark_green
    WearColorScheme.DARK_BLUE -> R.string.wear_color_scheme_dark_blue
    WearColorScheme.DARK_RED -> R.string.wear_color_scheme_dark_red
    WearColorScheme.LIGHT_GREEN -> R.string.wear_color_scheme_light_green
    WearColorScheme.LIGHT_BLUE -> R.string.wear_color_scheme_light_blue
    WearColorScheme.LIGHT_RED -> R.string.wear_color_scheme_light_red
}

private fun backgroundLabelResFor(mode: WearBackgroundMode): Int = when (mode) {
    WearBackgroundMode.BRANDED_ANIMATION -> R.string.wear_background_mode_animation
    WearBackgroundMode.BRANDED_STILL -> R.string.wear_background_mode_still
    WearBackgroundMode.NONE -> R.string.wear_background_mode_none
}
