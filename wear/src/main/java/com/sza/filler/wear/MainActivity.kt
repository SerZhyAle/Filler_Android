package com.sza.filler.wear

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.sza.filler.wear.core.util.WearLocaleManager
import com.sza.filler.wear.data.preferences.WatchPreferencesRepository
import com.sza.filler.wear.data.wear.WatchSettingsSyncClient
import com.sza.filler.wear.data.wear.WearLogReportSender
import com.sza.filler.wear.domain.model.WearAnimationPalette
import com.sza.filler.wear.domain.model.WearBackground
import com.sza.filler.wear.domain.model.WearGeometryMode
import com.sza.filler.wear.domain.repository.PhoneCompanionRepository
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import com.sza.filler.wear.ui.WatchFillerController
import com.sza.filler.wear.ui.brand.BrandFrameGuard
import com.sza.filler.wear.ui.brand.BrandFrameScreen
import com.sza.filler.wear.ui.common.KeepScreenOnEffect
import com.sza.filler.wear.ui.common.LocalWearGeometryMode
import com.sza.filler.wear.ui.common.LocalWearListPositions
import com.sza.filler.wear.ui.common.LocalWearRotaryFocusStack
import com.sza.filler.wear.ui.common.LocalWearWallpaperState
import com.sza.filler.wear.ui.common.WearListPositionStore
import com.sza.filler.wear.ui.common.WearRotaryFocusStack
import com.sza.filler.wear.ui.common.WearWallpaperState
import com.sza.filler.wear.ui.filler.WatchFillerScreen
import com.sza.filler.wear.ui.navigation.WearRoutes
import com.sza.filler.wear.ui.settings.AboutSettingsScreen
import com.sza.filler.wear.ui.settings.LanguageSettingsScreen
import com.sza.filler.wear.ui.settings.ScreenSettingsScreen
import com.sza.filler.wear.ui.theme.WearAppTheme

/**
 * Watch launcher entry rebuilt on FastMediaSorter's Compose for Wear OS stack (FILLER-0088):
 * hosts [BrandFrameScreen] once per process start, [WearAppTheme] with all 8 colour schemes,
 * [WearWallpaperState] (`WaveParticleBackground` / `BrandedStill` / `None`), [KeepScreenOnEffect],
 * rotary focus stacking, and [SwipeDismissableNavHost] across Main Filler, Screen Settings, Language
 * picker, and About. The fill run itself continues in [com.sza.filler.wear.run.FillerRunService].
 */
class MainActivity : ComponentActivity() {

    private enum class PendingRunAction {
        START,
        RESUME,
    }

    private val wearApp: FillerWearApplication
        get() = application as FillerWearApplication

    private var pendingRunAction: PendingRunAction? = null

    /** The run starts whatever the answer: the permission only lets its progress line be shown. */
    // help-surface: SystemNotificationPermission
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        when (pendingRunAction) {
            PendingRunAction.RESUME -> wearApp.controller.resume()
            PendingRunAction.START, null -> wearApp.controller.start()
        }
        pendingRunAction = null
    }

    override fun attachBaseContext(newBase: Context) {
        val savedTag = WatchPreferencesRepository.readStoredLanguageTag(newBase)
        super.attachBaseContext(WearLocaleManager.wrapContext(newBase, savedTag))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // FILLER-0094 (port of FastMediaSorter S4950): the launch theme's splash picture is for the starting
        // window only. The theme has to be replaced before the window is created, or the icon would stay behind
        // the app UI.
        setTheme(R.style.Theme_FillerWear)
        super.onCreate(savedInstanceState)
        val app = wearApp
        setContent {
            WatchFillerAppRoot(
                controller = app.controller,
                preferences = app.preferences,
                listPositions = app.listPositions,
                phoneCompanionRepository = app.phoneCompanionRepository,
                openUrlOnPhoneRepository = app.openUrlOnPhoneRepository,
                logReportSender = app.logReportClient,
                settingsSyncClient = app.settingsSyncClient,
                onRequestStart = { launchRunWithPermissionCheck(PendingRunAction.START) },
                onRequestResume = { launchRunWithPermissionCheck(PendingRunAction.RESUME) },
                onExitApp = { moveTaskToBack(true) },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        wearApp.controller.refresh()
    }

    private fun launchRunWithPermissionCheck(action: PendingRunAction) {
        if (needsNotificationPermission()) {
            pendingRunAction = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            when (action) {
                PendingRunAction.START -> wearApp.controller.start()
                PendingRunAction.RESUME -> wearApp.controller.resume()
            }
        }
    }

    private fun needsNotificationPermission(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
}

@Composable
private fun WatchFillerAppRoot(
    controller: WatchFillerController,
    preferences: WatchPreferencesRepository,
    listPositions: WearListPositionStore,
    phoneCompanionRepository: PhoneCompanionRepository,
    openUrlOnPhoneRepository: WearOpenUrlOnPhoneRepository,
    logReportSender: WearLogReportSender,
    settingsSyncClient: WatchSettingsSyncClient,
    onRequestStart: () -> Unit,
    onRequestResume: () -> Unit,
    onExitApp: () -> Unit,
) {
    val rotaryFocus = remember { WearRotaryFocusStack() }
    val colorScheme by preferences.colorScheme.collectAsStateWithLifecycle()
    val backgroundMode by preferences.backgroundMode.collectAsStateWithLifecycle()
    val keepScreenAwake by preferences.keepScreenAwake.collectAsStateWithLifecycle()
    val fillerState by controller.state.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    var showBrandFrame by remember { mutableStateOf(!BrandFrameGuard.hasShownThisProcess) }

    CompositionLocalProvider(
        LocalWearListPositions provides listPositions,
        LocalWearRotaryFocusStack provides rotaryFocus,
        LocalWearGeometryMode provides WearGeometryMode.STORE,
        LocalWearWallpaperState provides WearWallpaperState(
            background = WearBackground.fromMode(backgroundMode),
            palette = WearAnimationPalette.forScheme(colorScheme),
            showsWallpaper = true,
            isResumed = isResumed,
        ),
    ) {
        WearAppTheme(scheme = colorScheme) {
            KeepScreenOnEffect(enabled = keepScreenAwake)

            if (showBrandFrame) {
                BrandFrameScreen(onTimeout = { showBrandFrame = false })
            } else {
                val navController = rememberSwipeDismissableNavController()
                val currentBackStackEntry by navController.currentBackStackEntryFlow.collectAsStateWithLifecycle(
                    initialValue = null,
                )
                val currentRoute = currentBackStackEntry?.destination?.route

                BackHandler(enabled = currentRoute == WearRoutes.MAIN) {
                    onExitApp()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                ) {
                    SwipeDismissableNavHost(
                        navController = navController,
                        startDestination = WearRoutes.MAIN,
                    ) {
                        composable(WearRoutes.MAIN) {
                            WatchFillerScreen(
                                state = fillerState,
                                onStepReserve = controller::stepReserve,
                                onChooseReserve = controller::chooseReserve,
                                onRequestStart = onRequestStart,
                                onRequestResume = onRequestResume,
                                onCancelRun = controller::cancel,
                                onRetryCleanup = controller::retryCleanup,
                                onRefresh = controller::refresh,
                                onOpenSettings = { navController.navigate(WearRoutes.SCREEN_SETTINGS) },
                                onOpenAbout = { navController.navigate(WearRoutes.ABOUT) },
                                onExitApp = onExitApp,
                            )
                        }
                        composable(WearRoutes.SCREEN_SETTINGS) {
                            ScreenSettingsScreen(
                                preferences = preferences,
                                onOpenLanguagePicker = { navController.navigate(WearRoutes.LANGUAGE_SETTINGS) },
                                onSettingsSyncRequested = settingsSyncClient::pushCurrentSettingsAsync,
                            )
                        }
                        composable(WearRoutes.LANGUAGE_SETTINGS) {
                            LanguageSettingsScreen(
                                preferences = preferences,
                                onDone = { navController.popBackStack() },
                                onLanguageSynced = settingsSyncClient::pushCurrentSettingsAsync,
                            )
                        }
                        composable(WearRoutes.ABOUT) {
                            AboutSettingsScreen(
                                phoneCompanionRepository = phoneCompanionRepository,
                                openUrlOnPhoneRepository = openUrlOnPhoneRepository,
                                logReportSender = logReportSender,
                                onClose = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}
