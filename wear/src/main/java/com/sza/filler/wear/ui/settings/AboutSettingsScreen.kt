package com.sza.filler.wear.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.filler.about.FillerProductLinks
import com.sza.filler.wear.BuildConfig
import com.sza.filler.wear.R
import com.sza.filler.wear.data.wear.WearLogReportSender
import com.sza.filler.wear.domain.model.PhoneCompanionState
import com.sza.filler.wear.domain.repository.PhoneCompanionRepository
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import com.sza.filler.wear.ui.common.WearHeadingBackdrop
import com.sza.filler.wear.ui.common.WearLinkRow
import com.sza.filler.wear.ui.common.WearLocalAppBackground
import com.sza.filler.wear.ui.common.WearPositionIndicator
import com.sza.filler.wear.ui.navigation.WearRoutes
import com.sza.ui.wear.StandardWearCard
import com.sza.ui.wear.StandardWearChip
import com.sza.ui.wear.WEAR_LIST_NO_ANCHOR
import com.sza.ui.wear.WearListColumn
import com.sza.ui.wear.WearScreenScaffold
import com.sza.ui.wear.rememberWearListState

// Ported from FastMediaSorter (wear/src/main/java/com/sza/fastmediasorter/wear/ui/settings/AboutSettingsScreen.kt,
// S1802, S2496, S3362, S4011, S4948, S4949; FILLER-0089). Deliberate differences:
// - backed by PhoneAppInstallController + WatchAboutController without Hilt ViewModels;
// - replaces FastMediaSorter web portal / watch face items with Filler's localized Website,
//   Documentation, Privacy, Source, companion Open/Install on phone, and Send logs to phone rows,
//   while keeping URL text visible when unpaired (ABOUT-PAGE 1.1 rules 1-7);
// - formatUrlForWrap is applied inside the link labels instead of separate AboutUrlLine slots;
// - FILLER-0248: wraps header in WearHeadingBackdrop over branded waves and uses WearPositionIndicator.

/** List position of the send-logs item; the companion row, when shown, precedes it. */
private const val SEND_LOGS_INDEX = 7
private const val SEND_LOGS_INDEX_WITH_COMPANION = 8

/**
 * Full Watch About screen inside [WearScreenScaffold] displaying app icon, localized app name,
 * `Version X.Y (build N)`, author credit, localized external links opening on the paired phone via
 * `RemoteActivityHelper` (and readable on unpaired watches), `Open on phone` / `Install on phone`
 * companion action, and `Send logs to phone`.
 */
@Composable
fun AboutSettingsScreen(
    phoneCompanionRepository: PhoneCompanionRepository,
    openUrlOnPhoneRepository: WearOpenUrlOnPhoneRepository,
    logReportSender: WearLogReportSender,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fromPlay = remember(context) { FillerProductLinks.installedFromPlay(context) }
    val installController = remember(phoneCompanionRepository, openUrlOnPhoneRepository, scope, fromPlay) {
        PhoneAppInstallController(
            companionRepository = phoneCompanionRepository,
            openUrlOnPhoneRepository = openUrlOnPhoneRepository,
            scope = scope,
            isPlayInstall = fromPlay,
        )
    }
    val aboutController = remember(openUrlOnPhoneRepository, logReportSender, scope) {
        WatchAboutController(
            openUrlOnPhoneRepository = openUrlOnPhoneRepository,
            logReportSender = logReportSender,
            scope = scope,
        )
    }

    LaunchedEffect(installController) {
        installController.refresh()
    }

    val listState = rememberWearListState(
        initialCenterItemIndex = WEAR_LIST_NO_ANCHOR,
        positionKey = WearRoutes.ABOUT,
    )
    val companionState by installController.companionState.collectAsStateWithLifecycle()
    val companionOutcome by installController.outcome.collectAsStateWithLifecycle()
    val linkOutcomes by aboutController.linkOutcomes.collectAsStateWithLifecycle()
    val logReportState by aboutController.logReportState.collectAsStateWithLifecycle()

    val (versionName, versionCode) = remember(context) {
        @Suppress("DEPRECATION")
        val pkg = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val name = pkg?.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
        val code = pkg?.let { PackageInfoCompat.getLongVersionCode(it) } ?: BuildConfig.VERSION_CODE.toLong()
        name to code
    }
    val language = remember(context) {
        FillerProductLinks.siteLanguage(context.resources.configuration.locales[0])
    }
    val websiteUrl = remember(language) { FillerProductLinks.productPage(language) }
    val docsUrl = remember(language) { FillerProductLinks.documentation(language) }
    val privacyUrl = remember(language) { FillerProductLinks.privacyPolicy(language) }
    val sourceUrl = FillerProductLinks.REPOSITORY
    val companionAddress = remember(fromPlay, language) {
        FillerProductLinks.companionPage(fromPlay, language)
    }

    // The reply lands under the chip, on the curved bottom edge: centre its item so it is readable.
    val companionRowShown = companionState == PhoneCompanionState.PRESENT ||
        companionState == PhoneCompanionState.ABSENT
    LaunchedEffect(logReportState) {
        if (logReportState is WearLogReportState.Finished) {
            withFrameNanos { }
            listState.animateScrollToItem(
                if (companionRowShown) SEND_LOGS_INDEX_WITH_COMPANION else SEND_LOGS_INDEX,
            )
        }
    }

    WearScreenScaffold(
        contentPadding = PaddingValues(0.dp),
        scrollState = listState,
        positionIndicator = { WearPositionIndicator(listState) },
        backgroundContent = { WearLocalAppBackground() },
    ) {
        WearListColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                WearHeadingBackdrop(
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_storage),
                            contentDescription = null,
                            tint = MaterialTheme.colors.primary,
                            modifier = Modifier.size(20.dp),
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
            }
            item {
                StandardWearCard {
                    AboutLine(stringResource(R.string.filler_intro))
                    AboutLine(
                        if (versionCode > 0L) {
                            stringResource(R.string.filler_about_version_build, versionName, versionCode)
                        } else {
                            stringResource(R.string.filler_about_version, versionName)
                        },
                    )
                    AboutLine(
                        stringResource(
                            R.string.filler_about_author,
                            stringResource(R.string.filler_about_author_name),
                        ),
                    )
                    AboutLine(stringResource(R.string.filler_about_site))
                }
            }
            item {
                WearLinkRow(
                    label = stringResource(R.string.filler_about_product_page, "\n" + formatUrlForWrap(websiteUrl)),
                    labelDescription = stringResource(R.string.filler_about_product_page, websiteUrl),
                    onClick = { aboutController.openLinkOnPhone(WatchAboutLinkId.WEBSITE, websiteUrl) },
                    message = linkOutcomes[WatchAboutLinkId.WEBSITE]?.let {
                        stringResource(WatchAboutController.linkOutcomeMessageRes(it))
                    },
                )
            }
            item {
                WearLinkRow(
                    label = stringResource(R.string.filler_about_documentation, "\n" + formatUrlForWrap(docsUrl)),
                    labelDescription = stringResource(R.string.filler_about_documentation, docsUrl),
                    onClick = { aboutController.openLinkOnPhone(WatchAboutLinkId.DOCUMENTATION, docsUrl) },
                    message = linkOutcomes[WatchAboutLinkId.DOCUMENTATION]?.let {
                        stringResource(WatchAboutController.linkOutcomeMessageRes(it))
                    },
                )
            }
            item {
                WearLinkRow(
                    label = stringResource(R.string.filler_about_privacy, "\n" + formatUrlForWrap(privacyUrl)),
                    labelDescription = stringResource(R.string.filler_about_privacy, privacyUrl),
                    onClick = { aboutController.openLinkOnPhone(WatchAboutLinkId.PRIVACY, privacyUrl) },
                    message = linkOutcomes[WatchAboutLinkId.PRIVACY]?.let {
                        stringResource(WatchAboutController.linkOutcomeMessageRes(it))
                    },
                )
            }
            item {
                WearLinkRow(
                    label = stringResource(R.string.filler_about_source, "\n" + formatUrlForWrap(sourceUrl)),
                    labelDescription = stringResource(R.string.filler_about_source, sourceUrl),
                    onClick = { aboutController.openLinkOnPhone(WatchAboutLinkId.SOURCE, sourceUrl) },
                    message = linkOutcomes[WatchAboutLinkId.SOURCE]?.let {
                        stringResource(WatchAboutController.linkOutcomeMessageRes(it))
                    },
                )
            }
            item {
                StandardWearCard {
                    val mention = stringResource(R.string.filler_about_phone_app)
                    AboutLine(
                        text = "$mention\n${formatUrlForWrap(companionAddress)}",
                        modifier = Modifier.semantics { contentDescription = "$mention\n$companionAddress" },
                    )
                }
            }
            if (companionState == PhoneCompanionState.PRESENT) {
                item {
                    WearLinkRow(
                        label = stringResource(R.string.about_open_on_phone),
                        onClick = installController::openOnPhone,
                        message = companionOutcome?.let {
                            stringResource(WatchAboutController.linkOutcomeMessageRes(it))
                        },
                    )
                }
            } else if (companionState == PhoneCompanionState.ABSENT) {
                item {
                    WearLinkRow(
                        label = stringResource(R.string.about_install_on_phone),
                        onClick = installController::installOnPhone,
                        message = companionOutcome?.let {
                            stringResource(WatchAboutController.linkOutcomeMessageRes(it))
                        },
                    )
                }
            }
            item {
                SendLogsRow(
                    state = logReportState,
                    onSend = aboutController::sendLogReport,
                )
            }
            item {
                StandardWearChip(
                    label = stringResource(R.string.filler_about_close),
                    onClick = onClose,
                    primary = false,
                )
            }
        }
    }
}

@Composable
private fun AboutLine(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.caption2,
        color = MaterialTheme.colors.onSurface,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** Zero-width break points after URL delimiters and before `#` and dots, so a round screen wraps between segments. */
private fun formatUrlForWrap(url: String): String = url.replace(URL_BREAK_REGEX, "\u200B")

private val URL_BREAK_REGEX = Regex("(?<=://)(?!\\z)|(?<=[^:/]/)(?!\\z)|(?<=[?&])(?!\\z)|(?=#)|(?<=[^/])(?=\\.)")

@Composable
private fun SendLogsRow(
    state: WearLogReportState,
    onSend: () -> Unit,
) {
    val sending = state is WearLogReportState.Sending
    val label = if (sending) {
        stringResource(R.string.about_send_logs_sending)
    } else {
        stringResource(R.string.about_send_logs)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Chip(
            onClick = { if (!sending) onSend() },
            enabled = !sending,
            label = {
                Text(
                    text = label,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            colors = ChipDefaults.secondaryChipColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        val messageRes = (state as? WearLogReportState.Finished)?.outcome?.let {
            WatchAboutController.logReportOutcomeMessageRes(it)
        }
        if (messageRes != null) {
            Text(
                text = stringResource(messageRes),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurfaceVariant,
            )
        }
    }
}
