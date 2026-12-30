package com.sza.filler.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.sza.filler.wear.core.util.WearLocaleManager
import com.sza.filler.wear.data.preferences.WatchPreferencesRepository
import com.sza.filler.wear.data.wear.WatchSettingsSyncClient
import com.sza.filler.wear.data.wear.WearLogReportSender
import com.sza.filler.wear.domain.model.WearBackground
import com.sza.filler.wear.domain.repository.PhoneCompanionRepository
import com.sza.filler.wear.domain.repository.WearOpenUrlOnPhoneRepository
import com.sza.filler.wear.run.FillerRunService
import com.sza.filler.wear.tile.WatchTileQuickAction
import com.sza.filler.wear.ui.WatchFillerController
import com.sza.filler.wear.ui.common.KeepScreenOnEffect
import com.sza.filler.wear.ui.common.LocalWearWallpaperState
import com.sza.filler.wear.ui.common.WearWallpaperState
import com.sza.filler.wear.ui.filler.WatchFillerScreen
import com.sza.filler.wear.ui.navigation.WearRoutes
import com.sza.filler.wear.ui.settings.AboutSettingsScreen
import com.sza.filler.wear.ui.settings.LanguageSettingsScreen
import com.sza.filler.wear.ui.settings.ScreenSettingsScreen
import com.sza.ui.wear.LocalWearGeometryMode
import com.sza.ui.wear.LocalWearListPositions
import com.sza.ui.wear.LocalWearRotaryFocusStack
import com.sza.ui.wear.WearAppTheme
import com.sza.ui.wear.WearGeometryMode
import com.sza.ui.wear.WearListPositionStore
import com.sza.ui.wear.WearRotaryFocusStack
import com.sza.ui.wear.backdrop.AdaptiveDrawableIcon
import com.sza.ui.wear.backdrop.BrandFrameDefaults
import com.sza.ui.wear.backdrop.BrandFrameGuard
import com.sza.ui.wear.backdrop.BrandFrameScreen
import com.sza.ui.wear.backdrop.WearAnimationPalette

/**
 * Watch launcher entry rebuilt on FastMediaSorter's Compose for Wear OS stack (FILLER-0088):
 * hosts [BrandFrameScreen] once per process start, [WearAppTheme] with all 8 colour schemes,
 * [WearWallpaperState] (`WaveParticleBackground` / `BrandedStill` / `None`), [KeepScreenOnEffect],
 * rotary focus stacking, and [SwipeDismissableNavHost] across Main Filler, Screen Settings, Language
 * picker, and About. The fill run itself continues in [com.sza.filler.wear.run.FillerRunService].
 */
internal data class WatchTileQuickActionRequest(
    val action: WatchTileQuickAction,
    val token: Int,
)

/**
 * Monotonic single-slot queue for Wear tile quick actions (FILLER-0259): each incoming intent
 * gets a strictly increasing token so repeated warm intents with the same action re-trigger
 * Compose effects, and consuming an older token never clears a newer arrival.
 */
internal class PendingQuickActionQueue {
    private var nextToken = 0
    var current by mutableStateOf<WatchTileQuickActionRequest?>(null)
        private set

    fun enqueue(action: WatchTileQuickAction): WatchTileQuickActionRequest {
        nextToken += 1
        val request = WatchTileQuickActionRequest(action = action, token = nextToken)
        current = request
        return request
    }

    fun consume(token: Int) {
        if (current?.token == token) {
            current = null
        }
    }
}

class MainActivity : ComponentActivity() {

    private enum class PendingRunAction {
        START,
        RESUME,
    }

    private val wearApp: FillerWearApplication
        get() = application as FillerWearApplication

    private var pendingRunAction: PendingRunAction? = null
    private val quickActionQueue = PendingQuickActionQueue()
    private var openActiveRunToken by mutableIntStateOf(0)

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
        val wrapped = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val savedTag = WatchPreferencesRepository.readStoredLanguageTag(newBase)
            WearLocaleManager.wrapContext(newBase, savedTag)
        } else {
            newBase
        }
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // FILLER-0094 (port of FastMediaSorter S4950): the launch theme's splash picture is for the starting
        // window only. The theme has to be replaced before the window is created, or the icon would stay behind
        // the app UI.
        setTheme(R.style.Theme_FillerWear)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            enqueueIntent(intent)
        }
        val app = wearApp
        setContent {
            WatchFillerAppRoot(
                controller = app.controller,
                preferences = app.preferences,
                listPositions = app.listPositions,
                phoneCompanionRepositoryProvider = { app.phoneCompanionRepository },
                openUrlOnPhoneRepositoryProvider = { app.openUrlOnPhoneRepository },
                logReportSenderProvider = { app.logReportClient },
                settingsSyncClientProvider = { app.settingsSyncClient },
                pendingQuickActionProvider = { quickActionQueue.current },
                openActiveRunTokenProvider = { openActiveRunToken },
                onConsumeQuickAction = quickActionQueue::consume,
                onRequestStart = { launchRunWithPermissionCheck(PendingRunAction.START) },
                onRequestResume = { launchRunWithPermissionCheck(PendingRunAction.RESUME) },
                onExitApp = { moveTaskToBack(true) },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        enqueueIntent(intent)
    }

    private fun enqueueIntent(intent: Intent?) {
        WatchTileQuickAction.fromIntent(intent)?.let { action ->
            quickActionQueue.enqueue(action)
        }
        if (intent?.getBooleanExtra(FillerRunService.EXTRA_OPEN_ACTIVE_RUN, false) == true) {
            openActiveRunToken += 1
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
    phoneCompanionRepositoryProvider: () -> PhoneCompanionRepository,
    openUrlOnPhoneRepositoryProvider: () -> WearOpenUrlOnPhoneRepository,
    logReportSenderProvider: () -> WearLogReportSender,
    settingsSyncClientProvider: () -> WatchSettingsSyncClient,
    pendingQuickActionProvider: () -> WatchTileQuickActionRequest?,
    openActiveRunTokenProvider: () -> Int,
    onConsumeQuickAction: (Int) -> Unit,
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
    val pendingQuickActionRequest = pendingQuickActionProvider()
    val openActiveRunToken = openActiveRunTokenProvider()

    var showBrandFrame by remember {
        if (pendingQuickActionRequest != null || openActiveRunToken > 0) {
            BrandFrameGuard.markShown()
        }
        mutableStateOf(
            !BrandFrameGuard.hasShownThisProcess && pendingQuickActionRequest == null && openActiveRunToken == 0,
        )
    }

    LaunchedEffect(pendingQuickActionRequest, openActiveRunToken) {
        if ((pendingQuickActionRequest != null || openActiveRunToken > 0) && showBrandFrame) {
            BrandFrameGuard.markShown()
            showBrandFrame = false
        }
    }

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
                BrandFrameScreen(
                    wordmark = stringResource(R.string.app_name),
                    slogan = stringResource(R.string.wear_brand_slogan),
                    contentGap = 12.dp,
                    sloganStyle = MaterialTheme.typography.caption1,
                    guard = BrandFrameGuard,
                    onTimeout = { showBrandFrame = false },
                ) {
                    AdaptiveDrawableIcon(
                        drawableResId = R.mipmap.ic_launcher,
                        fallback = {
                            Box(
                                modifier = Modifier
                                    .size(BrandFrameDefaults.LogoSize)
                                    .clip(CircleShape)
                                    .background(colorResource(R.color.ic_launcher_background)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_launcher_foreground),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        },
                    )
                }
            } else {
                val navController = rememberSwipeDismissableNavController()
                val currentBackStackEntry by navController.currentBackStackEntryFlow.collectAsStateWithLifecycle(
                    initialValue = null,
                )
                val currentRoute = currentBackStackEntry?.destination?.route

                LaunchedEffect(pendingQuickActionRequest, openActiveRunToken) {
                    if (pendingQuickActionRequest != null || openActiveRunToken > 0) {
                        navController.popBackStack(WearRoutes.MAIN, inclusive = false)
                    }
                }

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
                            val quickActionRequest = pendingQuickActionProvider()
                            val activeRunToken = openActiveRunTokenProvider()
                            WatchFillerScreen(
                                state = fillerState,
                                pendingQuickAction = quickActionRequest?.action,
                                pendingQuickActionToken = quickActionRequest?.token ?: 0,
                                openActiveRunToken = activeRunToken,
                                onConsumeQuickAction = onConsumeQuickAction,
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
                                onSettingsSyncRequested = { settingsSyncClientProvider().pushCurrentSettingsAsync() },
                            )
                        }
                        composable(WearRoutes.LANGUAGE_SETTINGS) {
                            LanguageSettingsScreen(
                                preferences = preferences,
                                onDone = { navController.popBackStack() },
                                onLanguageSynced = { settingsSyncClientProvider().pushCurrentSettingsAsync() },
                            )
                        }
                        composable(WearRoutes.ABOUT) {
                            val phoneCompanionRepository = remember(phoneCompanionRepositoryProvider) {
                                phoneCompanionRepositoryProvider()
                            }
                            val openUrlOnPhoneRepository = remember(openUrlOnPhoneRepositoryProvider) {
                                openUrlOnPhoneRepositoryProvider()
                            }
                            val logReportSender = remember(logReportSenderProvider) {
                                logReportSenderProvider()
                            }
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
