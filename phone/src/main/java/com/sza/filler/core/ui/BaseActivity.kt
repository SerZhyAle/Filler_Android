package com.sza.filler.core.ui

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.FocusFinder
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.updatePadding
import androidx.viewbinding.ViewBinding
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.input.GamepadNavIntent
import com.sza.filler.core.input.GamepadNavigationTranslator
import com.sza.filler.core.input.TvKeyRouter
import com.sza.filler.core.input.TvNavAction
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.ui.common.ActivityMouseDispatchHelper
import com.sza.filler.ui.common.backgroundop.BackgroundOperationBarAttachManager
import com.sza.filler.ui.common.backgroundop.BackgroundOperationBarView
import com.sza.filler.ui.common.backgroundop.BackgroundOperationTrackManager
import com.sza.filler.ui.common.findBoundedScrollTarget
import com.sza.filler.ui.common.input.FocusTargetResolver
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.help.HelpOpenManager
import com.sza.filler.ui.theme.ColorThemePrefs
import com.sza.filler.utils.collectOnLifecycle
import com.sza.filler.utils.tvOverscanInsets
import kotlinx.coroutines.flow.Flow

// Ported from FastMediaSorter (core/ui/BaseActivity.kt, S0230, S0289, S0438, S0504, S0506, S0508, S0569,
// S0944, S0996, S1329, S1398, S1549, S2536, S3071, S3285, S4328, S5296; FILLER-0082, FILLER-0118).
// Deliberate differences:
// - no Hilt: tvKeyRouter, keepScreenAwakeManager, and backgroundOperationTrackManager are resolved
//   from FillerApplication (with standalone fallbacks for isolated tests);
// - no GmsAvailabilityChecker warning snackbar, no ProgramScreenGuardManager, no forwardBeforeContent
//   (S5223; Filler has no pre-content forwarding screens and switches language live), and no FLAG_SECURE
//   credential-screen toggle (Filler handles no GMS APIs, no sub-program off-switches, and no credentials);
// - uses android.util.Log instead of Timber;
// - setupViews() and observeData() run synchronously during onCreate() so first-frame text and
//   toolbar menus are populated immediately, while initial non-touch focus is posted to binding.root
//   once the view hierarchy is laid out; runWhenViewsReady() and onResumeWithViews() remain supported.

/**
 * Base Activity that provides common host functionality for all phone activities:
 * - Handles keep-screen-awake (`FLAG_KEEP_SCREEN_ON`) with OS Battery Saver yield (`S0438`, `S2536`)
 * - Applies saved custom colour theme overlay (`S0569`)
 * - Manages ViewBinding lifecycle (`_binding`, `rebindContentView`)
 * - Attaches the live background-operation bar (`S1398`)
 * - Provides centralised TV / keyboard / gamepad / mouse dispatch (`S0230`, `S0289`, `S0504`, `S0506`, `S0508`, `S0944`, `S0996`)
 * - Routes F1 and `R.id.action_help` to [HelpOpenManager]
 */
abstract class BaseActivity<VB : ViewBinding> : AppCompatActivity() {

    val tvKeyRouter: TvKeyRouter by lazy(LazyThreadSafetyMode.NONE) {
        (application as? FillerApplication)?.tvKeyRouter ?: TvKeyRouter()
    }

    val keepScreenAwakeManager: KeepScreenAwakeManager by lazy(LazyThreadSafetyMode.NONE) {
        (application as? FillerApplication)?.keepScreenAwakeManager ?: KeepScreenAwakeManager(applicationContext)
    }

    val backgroundOperationTrackManager: BackgroundOperationTrackManager by lazy(LazyThreadSafetyMode.NONE) {
        (application as? FillerApplication)?.backgroundOperationTrackManager ?: BackgroundOperationTrackManager()
    }

    var backgroundOperationBarView: BackgroundOperationBarView? = null
        private set

    protected val appSettings: Flow<FillerAppSettings>
        get() = keepScreenAwakeManager.settings

    private var _binding: VB? = null
    protected val binding: VB
        get() = checkNotNull(_binding) { "Binding is only valid between onCreate and onDestroy" }

    abstract fun getViewBinding(): VB
    abstract fun setupViews()
    abstract fun observeData()

    private var viewsReady = false
    private var resumePending = false
    private val pendingViewsReadyActions = ArrayDeque<() -> Unit>()
    private var appliedThemeMode: String? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }

    private val gamepadNavigationTranslator by lazy(LazyThreadSafetyMode.NONE) { GamepadNavigationTranslator() }

    private val activityMouseDispatchHelper by lazy(LazyThreadSafetyMode.NONE) {
        ActivityMouseDispatchHelper(
            rootViewProvider = { _binding?.root },
            focusedViewProvider = { currentFocus },
            scrollTargetProvider = { getMouseScrollTargetView() },
            onContextClick = { view, x, y -> onMouseContextClick(view, x, y) },
            onMiddleClick = { view -> onMouseMiddleClick(view) },
            onNavigateBack = { view -> onMouseNavigateBack(view) },
            onNavigateForward = { view -> onMouseNavigateForward(view) },
        )
    }

    protected open fun shouldEnableEdgeToEdge(): Boolean = true

    /**
     * S5296: override to false on full-bleed surfaces that apply [tvOverscanInsets] directly to
     * interactive chrome. On TV devices every other screen gets 5% overscan safe-area padding on
     * [binding.root] so controls stay out of the cropped edge band.
     */
    protected open val applyTvOverscanSafeArea: Boolean = true

    protected open fun showsBackgroundOperationBar(): Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        if (shouldEnableEdgeToEdge()) {
            enableEdgeToEdge()
        }
        super.onCreate(savedInstanceState)
        AppLog.d(TAG, "onCreate: ${this::class.simpleName}")

        appliedThemeMode = ColorThemePrefs.getMode(this)
        ColorThemePrefs.applyThemeOverlay(this)

        _binding = getViewBinding()
        setContentView(binding.root)
        applyTvOverscanSafeAreaIfNeeded(binding.root)

        lastSettingsSnapshot = keepScreenAwakeManager.settings.value
        keepScreenAwakeDecision = keepScreenAwakeFor(keepScreenAwakeManager.settings.value)
        applyKeepScreenAwake()
        collectOnLifecycle(appSettings) { settings ->
            lastSettingsSnapshot = settings
            keepScreenAwakeDecision = keepScreenAwakeFor(settings)
            applyKeepScreenAwake()
        }

        setupViews()
        observeData()
        if (showsBackgroundOperationBar()) {
            backgroundOperationBarView = BackgroundOperationBarAttachManager(this, backgroundOperationTrackManager).attach()
        }
        viewsReady = true
        while (pendingViewsReadyActions.isNotEmpty()) {
            pendingViewsReadyActions.removeFirst().invoke()
        }
        if (resumePending) {
            resumePending = false
            onResumeWithViews()
        }

        binding.root.post {
            if (_binding == null || isDestroyed) return@post
            if (shouldRequestInitialFocus()) {
                (getInitialFocusView() ?: _binding?.root)
                    ?.let { FocusTargetResolver.resolveToLeafFocusable(it) ?: it }
                    ?.requestFocus()
            }
        }
    }

    protected fun rebindContentView(): VB {
        val rebuilt = getViewBinding()
        _binding = rebuilt
        setContentView(rebuilt.root)
        applyTvOverscanSafeAreaIfNeeded(rebuilt.root)
        return rebuilt
    }

    private fun applyTvOverscanSafeAreaIfNeeded(root: View) {
        if (!applyTvOverscanSafeArea || !isTvDevice()) return
        val overscan = tvOverscanInsets(isTv = true)
        root.updatePadding(
            left = root.paddingLeft + overscan.left,
            top = root.paddingTop + overscan.top,
            right = root.paddingRight + overscan.right,
            bottom = root.paddingBottom + overscan.bottom,
        )
    }

    override fun onResume() {
        super.onResume()
        val currentThemeMode = ColorThemePrefs.getMode(this)
        if (appliedThemeMode != null && currentThemeMode != appliedThemeMode) {
            recreate()
            return
        }
        val settings = lastSettingsSnapshot ?: keepScreenAwakeManager.settings.value
        keepScreenAwakeDecision = keepScreenAwakeFor(settings)
        applyKeepScreenAwake()
        if (viewsReady) {
            onResumeWithViews()
        } else {
            resumePending = true
        }
    }

    override fun onPause() {
        super.onPause()
        resumePending = false
    }

    protected open fun onResumeWithViews() {}

    protected fun runWhenViewsReady(action: () -> Unit) {
        if (viewsReady) action() else pendingViewsReadyActions.addLast(action)
    }

    override fun onDestroy() {
        super.onDestroy()
        pendingViewsReadyActions.clear()
        backgroundOperationBarView = null
        _binding = null
        AppLog.d(TAG, "onDestroy: ${this::class.simpleName}")
    }

    /**
     * S0438 / S2536: computes whether [WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON] is held.
     * Subclasses with an active on-screen operation override this so the screen never dims mid-run.
     */
    protected open fun keepScreenAwakeFor(settings: FillerAppSettings): Boolean =
        KeepScreenAwakePolicy.shouldKeepScreenAwake(
            preventSleep = settings.preventSleep,
            level = keepScreenAwakeManager.powerPolicyLevel(),
        )

    private var keepScreenAwakeDecision: Boolean = true
    private var lastSettingsSnapshot: FillerAppSettings? = null

    protected val isKeepingScreenAwake: Boolean
        get() = keepScreenAwakeDecision

    /**
     * Re-evaluates [keepScreenAwakeFor] immediately (for example when an on-screen manual fill starts or ends).
     */
    protected fun refreshKeepScreenAwake() {
        val settings = lastSettingsSnapshot ?: keepScreenAwakeManager.settings.value
        keepScreenAwakeDecision = keepScreenAwakeFor(settings)
        applyKeepScreenAwake()
    }

    protected open fun onLayoutConfigurationChanged(newConfig: Configuration) {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        _binding?.root?.post {
            if (_binding == null || isDestroyed) return@post
            onLayoutConfigurationChanged(newConfig)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        // S0289 safety net: never route finger taps through the mouse helper.
        val isFinger = ev?.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
        if (!isFinger && _binding != null && activityMouseDispatchHelper.handleTouchEvent(ev)) {
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (_binding != null && shouldHandleGamepadNavigation() && handleGamepadNavigation(event)) {
            return true
        }
        val isFinger = event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
        // S0996: let the view under the pointer consume wheel scrolling natively first; only when
        // nothing there consumes it, fall back to the helper's manual scroll of the explicit/focused container.
        if (!isFinger && _binding != null && event.actionMasked == MotionEvent.ACTION_SCROLL) {
            val nativeConsumed = super.dispatchGenericMotionEvent(event)
            if (nativeConsumed) return true
            return activityMouseDispatchHelper.handleGenericMotionEvent(event)
        }
        if (!isFinger && _binding != null && activityMouseDispatchHelper.handleGenericMotionEvent(event)) {
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun handleGamepadNavigation(event: MotionEvent): Boolean {
        return when (val intent = gamepadNavigationTranslator.translate(event)) {
            is GamepadNavIntent.FocusMove -> moveFocusForGamepad(intent.direction)
            is GamepadNavIntent.Scroll -> {
                val container = getGamepadScrollTargetView() ?: return false
                val target = findBoundedScrollTarget(container, intent.dx, intent.dy)
                target?.scrollBy(intent.dx, intent.dy)
                target != null
            }
            null -> false
        }
    }

    private fun moveFocusForGamepad(direction: Int): Boolean {
        val root = _binding?.root as? ViewGroup ?: return false
        val current = currentFocus
        if (FocusTargetResolver.isFocusTrapContainer(current)) {
            val source = current ?: getInitialFocusView() ?: root
            val leaf = FocusTargetResolver.resolveToLeafFocusable(source)
            if (leaf != null && leaf !== current && leaf.requestFocus()) return true
        }
        val next = FocusFinder.getInstance().findNextFocus(root, current, direction)
        return next != null && next !== current && next.requestFocus()
    }

    private fun applyKeepScreenAwake() {
        if (keepScreenAwakeDecision) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // ── S0230: TV / keyboard / gamepad navigation ─────────────────────────────

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (guardContainerFocusOnDirectionalKey(event)) return true
        val action = tvKeyRouter.route(event)
        if (action != null) {
            if (onTvNavigation(action)) return true
        }
        if (handleGamepadShoulderPageJump(event)) return true
        return super.dispatchKeyEvent(event)
    }

    protected open fun getHelpSurfaceId(): String? {
        val id = this::class.java.simpleName
        return if (HelpOpenManager.hasHelp(this, id)) id else null
    }

    protected open fun getInputHelpSurface(): UiSurface? = null

    protected open fun getFocusedHelpAnchor(focused: View?): String? = null

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_F1 && openScreenHelp()) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_help && openScreenHelp()) return true
        return super.onOptionsItemSelected(item)
    }

    protected fun openScreenHelp(): Boolean {
        val surfaceId = getHelpSurfaceId() ?: return false
        return HelpOpenManager.open(this, surfaceId, getInputHelpSurface(), getFocusedHelpAnchor(currentFocus))
    }

    private fun handleGamepadShoulderPageJump(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (!shouldHandleGamepadNavigation()) return false
        val fromGamepad = (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!fromGamepad) return false
        val forward = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_R1 -> true
            KeyEvent.KEYCODE_BUTTON_L1 -> false
            else -> return false
        }
        return onGamepadPageJump(forward)
    }

    protected open fun onGamepadPageJump(forward: Boolean): Boolean {
        val container = getGamepadScrollTargetView() ?: return false
        val delta = if (forward) container.height else -container.height
        val target = findBoundedScrollTarget(container, 0, delta)
        target?.scrollBy(0, delta)
        return target != null
    }

    private fun guardContainerFocusOnDirectionalKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (!isDirectionalKey(event.keyCode)) return false
        if (!shouldGuardContainerFocus()) return false
        if (!isNonTouchInputActive()) return false
        val focused = currentFocus
        if (!FocusTargetResolver.isFocusTrapContainer(focused)) return false
        val source = focused ?: getInitialFocusView() ?: _binding?.root ?: return false
        val leaf = FocusTargetResolver.resolveToLeafFocusable(source) ?: return false
        return leaf !== focused && leaf.requestFocus()
    }

    private fun isDirectionalKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT -> true
        else -> false
    }

    protected open fun onTvNavigation(action: TvNavAction): Boolean = false

    protected open fun getInitialFocusView(): View? = null

    protected open fun getMouseScrollTargetView(): View? = null

    protected open fun shouldHandleGamepadNavigation(): Boolean = true

    protected open fun getGamepadScrollTargetView(): View? = getMouseScrollTargetView()

    protected fun activateFocusedViewOrAncestor(startView: View? = currentFocus): Boolean {
        var candidate = startView
        while (candidate != null) {
            if (candidate.performClick()) return true
            candidate = candidate.parent as? View
        }
        return false
    }

    protected open fun onMouseContextClick(view: View, x: Float, y: Float) {
        if (!view.performLongClick()) {
            _binding?.root?.performLongClick()
        }
    }

    protected open fun onMouseMiddleClick(view: View) = Unit

    protected open fun onMouseNavigateBack(view: View) {
        onBackPressedDispatcher.onBackPressed()
    }

    protected open fun onMouseNavigateForward(view: View) = Unit

    protected fun isTvDevice(): Boolean {
        val isTvUiMode = (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION
        return hasLeanback || isTvUiMode
    }

    private val hasLeanback: Boolean by lazy(LazyThreadSafetyMode.NONE) {
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    protected open fun shouldRequestInitialFocus(): Boolean = isNonTouchInputActive()

    protected fun isNonTouchInputActive(): Boolean {
        if (isTvDevice()) return true
        val notTouchMode = window?.decorView?.isInTouchMode == false
        val hasHardwareKeyboard = resources.configuration.keyboard != Configuration.KEYBOARD_NOKEYS
        return notTouchMode || hasHardwareKeyboard
    }

    protected open fun shouldGuardContainerFocus(): Boolean = true

    companion object {
        private const val TAG = "BaseActivity"
    }
}
