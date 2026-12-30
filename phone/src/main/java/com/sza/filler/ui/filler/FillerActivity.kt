package com.sza.filler.ui.filler

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.MenuItemCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.slider.Slider
import com.sza.filler.FillerApplication
import com.sza.filler.R
import com.sza.filler.core.ui.BaseActivity
import com.sza.filler.core.ui.FillerAppSettings
import com.sza.filler.core.ui.KeepScreenAwakePolicy
import com.sza.filler.databinding.ActivityFillerBinding
import com.sza.filler.ui.about.AboutDialogHelper
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.help.HelpOpenManager
import com.sza.filler.ui.help.HelpToolbarEntryManager
import com.sza.filler.ui.schedule.ScheduleActivity
import com.sza.filler.ui.settings.SettingsActivity
import com.sza.filler.utils.applySystemBarInsetPadding
import com.sza.filler.utils.collectOnLifecycle
import kotlinx.coroutines.launch

// Ported from FastMediaSorter release 48 (ui/filler/FillerActivity.kt, S4521; BaseActivity host restored in FILLER-0082).
// Deliberate differences:
// - extends BaseActivity<ActivityFillerBinding> without Hilt (managers are resolved through FillerApplication);
// - overrides keepScreenAwakeFor so an active on-screen manual fill (running without a foreground service, FILLER-0049)
//   keeps FLAG_KEEP_SCREEN_ON active even when OS Battery Saver is enabled (mirroring upstream playback override, S2536);
// - the source registers no help page for this screen (help map form "none"); this app gives it a bundled offline
//   HTML help page (form "page", FILLER-0087; CONTEXT-HELP rule 4 allows no "none" for a main window), opened by
//   the "?" action of the toolbar and by F1 through HelpOpenManager;
// - the Run history button under Start opens the manual fills kept on the phone (FILLER-0114);
// - the Schedules action of the toolbar opens the scheduled fill (S0025), the Settings action opens SettingsActivity
//   (language picker, colour theme, keep-awake, notification status, diagnostic logs, About; FILLER-0084), and the
//   About action opens this app's About window (ABOUT-PAGE, FILLER-0075).

/** The Filler screen: view wiring only, the run lives in [FillerViewModel]. */
class FillerActivity : BaseActivity<ActivityFillerBinding>() {

    private val viewModel: FillerViewModel by viewModels { FillerViewModel.Factory }

    private lateinit var screen: FillerScreenManager

    private var reserveListener: Slider.OnChangeListener? = null

    /** True until Start has taken the first focus once; a recreated screen keeps the focus the user left. */
    private var initialFocusPending = false

    // help-surface: SystemFolderPicker
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.onFolderPicked(it.toString()) }
    }

    override fun getViewBinding(): ActivityFillerBinding = ActivityFillerBinding.inflate(layoutInflater)

    override fun onCreate(savedInstanceState: Bundle?) {
        initialFocusPending = savedInstanceState == null
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            (application as? FillerApplication)?.let { app ->
                app.applicationScope.launch { app.queueSchedules() }
            }
        }
    }

    override fun setupViews() {
        binding.root.applySystemBarInsetPadding()
        installHelpAction()
        screen = FillerScreenManager(this, binding)
        binding.btnFillerChooseFolder.setOnClickListener { folderPicker.launch(null) }
        binding.btnFillerUseAppFolder.setOnClickListener {
            viewModel.useAppFolder()
        }
        binding.btnFillerStart.setOnClickListener { screen.confirmStart(viewModel.state.value, viewModel::start) }
        val manualRuns = (application as FillerApplication).manualRuns
        binding.btnFillerHistory.setOnClickListener { FillerRunHistoryDialogManager(this, manualRuns).show() }
        binding.btnFillerCancel.setOnClickListener { viewModel.cancel() }
        binding.btnFillerResume.setOnClickListener { screen.confirmResume(viewModel.state.value, viewModel::resume) }
        binding.btnFillerRetryCleanup.setOnClickListener { viewModel.retryCleanup() }
        val listener = Slider.OnChangeListener { _, stop, fromUser ->
            if (fromUser) FillerUiState.RESERVE_CHOICES_BYTES.getOrNull(stop.toInt())?.let(viewModel::chooseReserve)
        }
        binding.sliderFillerReserve.addOnChangeListener(listener)
        reserveListener = listener
        setupFillOptions()
    }

    /** The Fill options block (FILLER-0116): its toggle, the pass and amount sliders and the custom GB field. */
    private fun setupFillOptions() {
        binding.btnFillerOptions.setOnClickListener {
            screen.optionsExpanded = !screen.optionsExpanded
            screen.render(viewModel.state.value)
        }
        binding.sliderFillerPasses.addOnChangeListener { _, value, fromUser ->
            if (fromUser) viewModel.choosePasses(value.toInt())
        }
        binding.sliderFillerAmount.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            val stop = value.toInt()
            screen.customChosen = screen.isCustomStop(stop)
            viewModel.chooseFillLimit(screen.limitForStop(stop, ::customLimit))
        }
        // Hint the numeric keyboard without installing a filter that silently turns "0,05" into "005".
        binding.editFillerCustomAmount.setRawInputType(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED,
        )
        binding.editFillerCustomAmount.doAfterTextChanged {
            if (screen.customChosen) viewModel.chooseFillLimit(customLimit())
        }
    }

    private fun customLimit(): Long = FillerUiState.customLimitBytes(binding.editFillerCustomAmount.text.toString())

    override fun observeData() {
        collectOnLifecycle(viewModel.state) { state ->
            screen.render(state)
            refreshKeepScreenAwake()
            focusStartOnce(state)
        }
    }

    override fun onDestroy() {
        // Before super, which nulls the binding this listener is read off.
        reserveListener?.let { binding.sliderFillerReserve.removeOnChangeListener(it) }
        reserveListener = null
        super.onDestroy()
    }

    override fun keepScreenAwakeFor(settings: FillerAppSettings): Boolean =
        KeepScreenAwakePolicy.shouldKeepScreenAwake(
            preventSleep = settings.preventSleep,
            level = keepScreenAwakeManager.powerPolicyLevel(),
            activeManualFillOnScreen = viewModel.state.value.running,
        )

    override fun getInitialFocusView(): View = binding.btnFillerStart

    override fun getMouseScrollTargetView(): View = binding.fillerScroll

    override fun getHelpSurfaceId(): String = HELP_SURFACE_ID

    override fun getInputHelpSurface(): UiSurface = UiSurface.MAIN

    override fun getFocusedHelpAnchor(focused: View?): String? = when (focused?.id) {
        R.id.txtFillerLocation -> "place"
        R.id.btnFillerChooseFolder -> "choose-folder"
        R.id.btnFillerUseAppFolder -> "use-app-folder"
        R.id.txtFillerFreeSpace -> "free-space"
        R.id.sliderFillerReserve -> "reserve"
        R.id.btnFillerOptions, R.id.sliderFillerPasses, R.id.sliderFillerAmount, R.id.editFillerCustomAmount ->
            "fill-options"
        R.id.btnFillerStart -> "start"
        R.id.btnFillerHistory -> "history"
        R.id.txtFillerProgress, R.id.txtFillerSpeed -> "progress"
        R.id.txtFillerKeepOpen -> "keep-open"
        R.id.btnFillerCancel -> "stop"
        R.id.btnFillerResume -> "resume"
        R.id.btnFillerRetryCleanup -> "cleanup"
        R.id.txtFillerResult -> "result"
        R.id.action_schedules -> "schedules"
        R.id.action_settings -> "settings"
        R.id.action_about -> "about"
        else -> null
    }

    /** F1 on a hardware keyboard opens the same help as the toolbar action, at the focused element's anchor. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_F1 && openScreenHelp()) return true
        return super.onKeyDown(keyCode, event)
    }

    /** The help action stands only where the map gives this screen help; its tooltip names the key where one exists. */
    private fun installHelpAction() {
        binding.toolbar.inflateMenu(R.menu.menu_filler_schedule)
        var lastHelpOpenAt = 0L
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_schedules -> {
                    startActivity(Intent(this, ScheduleActivity::class.java))
                    true
                }
                R.id.action_settings -> {
                    startActivity(SettingsActivity.createIntent(this))
                    true
                }
                R.id.action_about -> {
                    AboutDialogHelper.show(this, HELP_SURFACE_ID, UiSurface.MAIN)
                    true
                }
                R.id.action_help -> {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastHelpOpenAt >= HELP_DOUBLE_TAP_WINDOW_MS) {
                        lastHelpOpenAt = now
                        HelpOpenManager.open(this, HELP_SURFACE_ID, UiSurface.MAIN)
                    } else {
                        true
                    }
                }
                else -> false
            }
        }
        if (!HelpOpenManager.hasHelp(this, HELP_SURFACE_ID)) return
        binding.toolbar.inflateMenu(R.menu.menu_filler_help)
        HelpToolbarEntryManager.tintHelpAction(binding.toolbar)
        val hasKeyboard = resources.configuration.keyboard != Configuration.KEYBOARD_NOKEYS
        binding.toolbar.menu.findItem(R.id.action_help)?.let { item ->
            val tooltip = getString(if (hasKeyboard) R.string.help_with_key else R.string.help)
            MenuItemCompat.setTooltipText(item, tooltip)
        }
    }

    /** Start is the obvious next action once the default place is measured; a disabled button cannot hold focus. */
    private fun focusStartOnce(state: FillerUiState) {
        if (initialFocusPending && state.canStart) {
            initialFocusPending = false
            binding.btnFillerStart.requestFocus()
        }
    }

    companion object {
        /** The row of this screen in the help map (assets/help/help-map.json). */
        const val HELP_SURFACE_ID = "FillerActivity"
        private const val HELP_DOUBLE_TAP_WINDOW_MS = 600L

        fun createIntent(context: Context): Intent = Intent(context, FillerActivity::class.java)
    }
}
