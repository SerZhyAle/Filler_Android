package com.sza.filler.wear.ui.filler

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import com.sza.filler.wear.ui.icons.Restore
import androidx.compose.material.icons.rounded.Settings
import com.sza.filler.wear.ui.icons.Stop
import com.sza.filler.wear.ui.icons.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import com.sza.filler.domain.filler.FILLER_RESERVE_BYTES
import com.sza.filler.wear.R
import com.sza.filler.wear.run.FillerRunService
import com.sza.filler.wear.ui.WatchFillerOutcome
import com.sza.filler.wear.ui.WatchFillerState
import com.sza.filler.wear.ui.common.KeepScreenOnEffect
import com.sza.filler.wear.ui.common.RectangularButton
import com.sza.filler.wear.ui.common.StandardWearAlertDialog
import com.sza.filler.wear.ui.common.wearDestructiveChipColors
import com.sza.filler.wear.ui.common.StandardWearCard
import com.sza.filler.wear.ui.common.StandardWearChip
import com.sza.filler.wear.ui.common.StandardWearToggleChip
import com.sza.filler.wear.ui.common.WEAR_LIST_NO_ANCHOR
import com.sza.filler.wear.ui.common.WearDialogListColumn
import com.sza.filler.wear.ui.common.WearHeroShape
import com.sza.filler.wear.ui.common.WearListColumn
import com.sza.filler.wear.ui.common.WearScreenScaffold
import com.sza.filler.wear.ui.common.WearStateBlock
import com.sza.filler.wear.ui.common.WearStateExtraAction
import com.sza.filler.wear.ui.common.WearStateKind
import com.sza.filler.wear.ui.common.rememberWearDialogListState
import com.sza.filler.wear.ui.common.rememberWearListState
import com.sza.filler.wear.ui.navigation.WearRoutes

private val ICON_HEADER_SIZE = 22.dp
private val PROGRESS_BAR_HEIGHT = 8.dp
private val PROGRESS_BAR_RADIUS = 4.dp
private val SECTION_GAP = 6.dp
private val STEP_BUTTON_GAP = 8.dp

/**
 * Main Wear OS Filler screen built on FastMediaSorter's Compose for Wear OS scaffold, cards, chips,
 * rotary list column, and bounded alert dialogs (FILLER-0088).
 */
@Composable
fun WatchFillerScreen(
    state: WatchFillerState,
    onStepReserve: (Int) -> Unit,
    onChooseReserve: (Long) -> Unit,
    onRequestStart: () -> Unit,
    onRequestResume: () -> Unit,
    onCancelRun: () -> Unit,
    onRetryCleanup: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onExitApp: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberWearListState(
        initialCenterItemIndex = WEAR_LIST_NO_ANCHOR,
        positionKey = WearRoutes.MAIN,
    )
    var showStartConfirm by rememberSaveable { mutableStateOf(false) }
    var showCleanConfirm by rememberSaveable { mutableStateOf(false) }
    var showReservePicker by rememberSaveable { mutableStateOf(false) }
    // The idle view and the run view share one list state, so a run used to open at the position the idle list had
    // when Start was tapped: on a 192 dp round the percent and the progress bar sat above the screen (FILLER-0095,
    // W9). A run that starts while this screen shows opens at the list top; a run already going when the screen
    // opens keeps the restored position.
    var runShown by rememberSaveable { mutableStateOf(state.running) }

    LaunchedEffect(state.running) {
        if (state.running) {
            showStartConfirm = false
            showCleanConfirm = false
            showReservePicker = false
            if (!runShown) listState.scrollToItem(0)
        }
        runShown = state.running
    }

    // Hold FLAG_KEEP_SCREEN_ON during active on-screen observation of a run alongside FillerRunService.
    KeepScreenOnEffect(enabled = state.running)

    val storageUnavailableOnly = !state.running && !state.pending && state.place == null &&
        state.outcome == WatchFillerOutcome.NO_PLACE

    Box(modifier = Modifier.fillMaxSize()) {
        WearScreenScaffold(
            contentPadding = PaddingValues(0.dp),
            scrollState = if (storageUnavailableOnly) null else listState,
            positionIndicator = if (storageUnavailableOnly) null else ({ PositionIndicator(listState) }),
        ) {
            if (storageUnavailableOnly) {
                WearStateBlock(
                    kind = WearStateKind.UNAVAILABLE,
                    message = stringResource(R.string.filler_result_no_place),
                    onRetry = onRefresh,
                    onBack = onExitApp,
                    extraActions = listOf(
                        WearStateExtraAction(
                            label = stringResource(R.string.screen_settings_title),
                            onClick = onOpenSettings,
                        ),
                        WearStateExtraAction(
                            label = stringResource(R.string.filler_about),
                            onClick = {
                                logWatchAboutProbes()
                                onOpenAbout()
                            },
                        ),
                    ),
                )
            } else {
                WearListColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(SECTION_GAP),
                ) {
                    item {
                        WatchFillerHeader()
                    }
                    if (state.running) {
                        item {
                            ActiveRunCard(state = state, context = context)
                        }
                        item {
                            StandardWearChip(
                                label = stringResource(R.string.filler_cancel),
                                onClick = onCancelRun,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = null,
                                    )
                                },
                                colors = wearDestructiveChipColors(),
                            )
                        }
                    } else {
                        item {
                            StorageSummaryCard(state = state, context = context)
                        }
                        if (state.pending) {
                            item {
                                PendingRecoveryCard(canResume = state.canResume)
                            }
                            if (state.canResume) {
                                item {
                                    StandardWearChip(
                                        label = stringResource(R.string.filler_resume),
                                        onClick = onRequestResume,
                                        primary = true,
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Restore,
                                                contentDescription = null,
                                            )
                                        },
                                    )
                                }
                            }
                            item {
                                StandardWearChip(
                                    label = stringResource(R.string.filler_retry_cleanup),
                                    onClick = { showCleanConfirm = true },
                                    primary = !state.canResume,
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = null,
                                        )
                                    },
                                )
                            }
                        }
                        item {
                            ReserveControlCard(
                                state = state,
                                context = context,
                                onStepReserve = onStepReserve,
                                onOpenPresets = { showReservePicker = true },
                            )
                        }
                        item {
                            StandardWearChip(
                                label = stringResource(R.string.filler_start),
                                onClick = {
                                    if (state.canStart) showStartConfirm = true
                                },
                                primary = true,
                                enabled = state.canStart,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                        state.outcome?.let { outcome ->
                            item {
                                OutcomeCard(
                                    outcome = outcome,
                                    writtenBytes = state.writtenBytes,
                                    context = context,
                                )
                            }
                        }
                        item {
                            StandardWearChip(
                                label = stringResource(R.string.screen_settings_title),
                                onClick = onOpenSettings,
                                primary = false,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                        item {
                            StandardWearChip(
                                label = stringResource(R.string.filler_about),
                                onClick = {
                                    logWatchAboutProbes()
                                    onOpenAbout()
                                },
                                primary = false,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        StandardWearAlertDialog(
            show = showStartConfirm,
            title = stringResource(R.string.filler_confirm_title),
            message = confirmationText(context, state),
            confirmLabel = stringResource(R.string.filler_confirm_positive),
            cancelLabel = stringResource(R.string.cancel),
            isDestructive = false,
            onConfirm = {
                showStartConfirm = false
                onRequestStart()
            },
            onDismissRequest = { showStartConfirm = false },
        )

        StandardWearAlertDialog(
            show = showCleanConfirm,
            title = stringResource(R.string.filler_clean_confirm_title),
            message = stringResource(R.string.filler_clean_confirm_message),
            confirmLabel = stringResource(R.string.filler_retry_cleanup),
            cancelLabel = stringResource(R.string.cancel),
            isDestructive = true,
            onConfirm = {
                showCleanConfirm = false
                onRetryCleanup()
            },
            onDismissRequest = { showCleanConfirm = false },
        )

        if (showReservePicker) {
            ReservePresetPickerOverlay(
                selectedReserveBytes = state.reserveBytes,
                context = context,
                onSelect = { bytes ->
                    onChooseReserve(bytes)
                    showReservePicker = false
                },
                onDismiss = { showReservePicker = false },
            )
        }
    }
}

@Composable
private fun WatchFillerHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_storage),
            contentDescription = null,
            tint = MaterialTheme.colors.primary,
            modifier = Modifier.size(ICON_HEADER_SIZE),
        )
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.title2,
            color = MaterialTheme.colors.onBackground,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StorageSummaryCard(state: WatchFillerState, context: Context) {
    val place = state.place
    val locationLine = place?.let { stringResource(R.string.filler_location, it.volumeName) }
        ?: stringResource(R.string.filler_no_place)
    val spaceLine = when {
        state.availableBytes != null && state.totalBytes != null -> stringResource(
            R.string.filler_storage_summary,
            formatSize(context, state.availableBytes),
            formatSize(context, state.totalBytes),
        )
        state.availableBytes != null -> stringResource(
            R.string.filler_free_space,
            formatSize(context, state.availableBytes),
        )
        else -> stringResource(R.string.filler_free_space_unknown)
    }

    StandardWearCard(cornerShape = WearHeroShape) {
        Text(
            text = locationLine,
            style = MaterialTheme.typography.caption1,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = spaceLine,
            style = MaterialTheme.typography.title3,
            color = MaterialTheme.colors.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.filler_intro),
            style = MaterialTheme.typography.caption3,
            color = MaterialTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PendingRecoveryCard(canResume: Boolean) {
    StandardWearCard {
        Text(
            text = stringResource(
                if (canResume) R.string.filler_pending_resume else R.string.filler_pending_cleanup,
            ),
            style = MaterialTheme.typography.caption2,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReserveControlCard(
    state: WatchFillerState,
    context: Context,
    onStepReserve: (Int) -> Unit,
    onOpenPresets: () -> Unit,
) {
    val lessDescription = stringResource(R.string.filler_reserve_less)
    val moreDescription = stringResource(R.string.filler_reserve_more)

    StandardWearCard(onClick = if (!state.running) onOpenPresets else null) {
        Text(
            text = stringResource(R.string.filler_reserve, formatSize(context, state.reserveBytes)),
            style = MaterialTheme.typography.caption1,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(SECTION_GAP))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(STEP_BUTTON_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RectangularButton(
                onClick = { onStepReserve(-1) },
                enabled = state.canLowerReserve,
                colors = ButtonDefaults.secondaryButtonColors(),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = lessDescription },
            ) {
                Text(
                    text = stringResource(R.string.filler_reserve_less_glyph),
                    style = MaterialTheme.typography.title3,
                )
            }
            RectangularButton(
                onClick = {
                    Log.d("Probe", "FILLER-0077: watch reserve raise button tapped")
                    onStepReserve(1)
                },
                enabled = state.canRaiseReserve,
                colors = ButtonDefaults.secondaryButtonColors(),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = moreDescription },
            ) {
                Text(
                    text = stringResource(R.string.filler_reserve_more_glyph),
                    style = MaterialTheme.typography.title3,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.size(4.dp))
            Text(
                text = stringResource(R.string.filler_reserve_presets),
                style = MaterialTheme.typography.caption3,
                color = MaterialTheme.colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActiveRunCard(state: WatchFillerState, context: Context) {
    val fraction = if (state.plannedBytes > 0L) {
        (state.writtenBytes.toFloat() / state.plannedBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val progressLine = stringResource(
        R.string.filler_progress,
        formatSize(context, state.writtenBytes),
        formatSize(context, state.plannedBytes),
    )
    val estimateLine = state.remainingMillis?.let { remaining ->
        stringResource(
            R.string.filler_estimate,
            state.percentDone,
            DateUtils.formatElapsedTime(FillerRunService.secondsFor(remaining)),
        )
    } ?: stringResource(R.string.filler_estimate_calculating, state.percentDone)

    StandardWearCard(cornerShape = WearHeroShape) {
        Text(
            text = "${state.percentDone}%",
            style = MaterialTheme.typography.title1,
            color = MaterialTheme.colors.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PROGRESS_BAR_HEIGHT)
                .clip(RoundedCornerShape(PROGRESS_BAR_RADIUS))
                .background(MaterialTheme.colors.onSurface.copy(alpha = 0.2f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(PROGRESS_BAR_HEIGHT)
                    .clip(RoundedCornerShape(PROGRESS_BAR_RADIUS))
                    .background(MaterialTheme.colors.primary),
            )
        }
        Spacer(modifier = Modifier.height(SECTION_GAP))
        Text(
            text = progressLine,
            style = MaterialTheme.typography.caption1,
            color = MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        state.bytesPerSecond?.let { speed ->
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.filler_speed, formatSize(context, speed)),
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = estimateLine,
            style = MaterialTheme.typography.caption2,
            color = MaterialTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun OutcomeCard(
    outcome: WatchFillerOutcome,
    writtenBytes: Long,
    context: Context,
) {
    val isError = outcome in ERROR_OUTCOMES
    StandardWearCard {
        Text(
            text = stringResource(messageFor(outcome), formatSize(context, writtenBytes)),
            style = MaterialTheme.typography.caption2,
            color = if (isError) MaterialTheme.colors.error else MaterialTheme.colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReservePresetPickerOverlay(
    selectedReserveBytes: Long,
    context: Context,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val listState = rememberWearDialogListState()
    val groupLabel = stringResource(R.string.filler_reserve_presets)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colors.background)
            .pointerInput(Unit) {},
    ) {
        WearDialogListColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Text(
                    text = groupLabel,
                    style = MaterialTheme.typography.title3,
                    color = MaterialTheme.colors.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                )
            }
            items(WatchFillerState.RESERVE_CHOICES_BYTES) { choiceBytes ->
                val label = formatSize(context, choiceBytes)
                StandardWearToggleChip(
                    label = label,
                    checked = choiceBytes == selectedReserveBytes,
                    onCheckedChange = { onSelect(choiceBytes) },
                    radio = true,
                    accessibilityLabel = "$groupLabel: $label",
                )
            }
            item {
                StandardWearChip(
                    label = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    primary = false,
                )
            }
        }
        PositionIndicator(listState)
    }
}

private fun confirmationText(context: Context, state: WatchFillerState): String {
    val planned = ((state.availableBytes ?: 0L) - state.reserveBytes).coerceAtLeast(0L)
    val message = context.getString(
        R.string.filler_confirm_message,
        formatSize(context, planned),
        formatSize(context, state.reserveBytes),
    )
    val loweredNote = if (state.reserveBytes < FILLER_RESERVE_BYTES) {
        context.getString(R.string.filler_confirm_reserve_lowered, formatSize(context, FILLER_RESERVE_BYTES))
    } else {
        null
    }
    return listOfNotNull(message, loweredNote).joinToString("\n\n")
}

private fun formatSize(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes)

private fun logWatchAboutProbes() {
    Log.d("Probe", "FILLER-0075: watch About opened")
    Log.d("Probe", "FILLER-0076: watch About with the phone app mention opened")
}

private val ERROR_OUTCOMES: Set<WatchFillerOutcome> = setOf(
    WatchFillerOutcome.FAILED,
    WatchFillerOutcome.CLEANUP_INCOMPLETE,
    WatchFillerOutcome.NO_PLACE,
    WatchFillerOutcome.NO_ACCESS,
    WatchFillerOutcome.MEASUREMENT_UNAVAILABLE,
    WatchFillerOutcome.INSUFFICIENT_SPACE,
    WatchFillerOutcome.NOT_STARTED,
)

@StringRes
private fun messageFor(outcome: WatchFillerOutcome): Int = when (outcome) {
    WatchFillerOutcome.DONE -> R.string.filler_result_done
    WatchFillerOutcome.CANCELLED -> R.string.filler_result_cancelled
    WatchFillerOutcome.FAILED -> R.string.filler_result_failed
    WatchFillerOutcome.CLEANUP_INCOMPLETE -> R.string.filler_result_cleanup_incomplete
    WatchFillerOutcome.CLEANUP_DONE -> R.string.filler_result_cleanup_done
    WatchFillerOutcome.NO_PLACE -> R.string.filler_result_no_place
    WatchFillerOutcome.NO_ACCESS -> R.string.filler_result_no_access
    WatchFillerOutcome.MEASUREMENT_UNAVAILABLE -> R.string.filler_result_measurement_unavailable
    WatchFillerOutcome.INSUFFICIENT_SPACE -> R.string.filler_result_insufficient_space
    WatchFillerOutcome.BUSY -> R.string.filler_result_busy
    WatchFillerOutcome.NOT_STARTED -> R.string.filler_result_not_started
}
