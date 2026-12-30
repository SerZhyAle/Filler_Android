package com.sza.filler.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.text.BidiFormatter
import androidx.core.text.TextDirectionHeuristicsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.logging.LogExportHelper
import com.sza.filler.core.logging.LoggingHelper
import com.sza.filler.core.ui.BaseActivity
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.databinding.ActivitySettingsBinding
import com.sza.filler.ui.about.AboutDialogHelper
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.dialog.SearchableLanguagePickerDialog
import com.sza.filler.ui.dialog.UiLanguagePickerItems
import com.sza.filler.ui.help.HelpOpenManager
import com.sza.filler.ui.help.HelpToolbarEntryManager
import com.sza.filler.ui.theme.ColorThemePickerAdapter
import com.sza.filler.ui.theme.ColorThemePrefs
import com.sza.filler.util.appNotificationSettingsIntent
import com.sza.filler.util.getPackageInfoCompat
import com.sza.filler.util.showBoundTo
import com.sza.filler.utils.applySystemBarInsetPadding
import com.sza.filler.wear.PhoneWearSettingsSyncClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// Ported from FastMediaSorter (ui/settings/SettingsActivity.kt + GeneralSettingsFragment; FILLER-0084).
// Deliberate differences:
// - flat single screen exposing Filler's 6 phone settings (Interface Language, Color Theme,
//   Keep Screen Awake, Notification & Scheduled-Fill Permission Status, Diagnostic Logs, About),
//   omitting FastMediaSorter media/network/cloud/credentials tabs (`SETTINGS-NAVIGATION` section 2.3).

/**
 * Phone Settings screen exposing interface language, colour theme, keep-screen-awake,
 * notification permission status, local diagnostic log export, and About.
 */
class SettingsActivity : BaseActivity<ActivitySettingsBinding>() {

    private val saveLogsLauncher =
        // help-surface: SystemSaveLogsPicker
        registerForActivityResult(ActivityResultContracts.CreateDocument(ZIP_MIME_TYPE)) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val result = LogExportHelper.writeZipToUri(this@SettingsActivity, uri)
                showExportFeedback(result)
            }
        }

    override fun getViewBinding(): ActivitySettingsBinding = ActivitySettingsBinding.inflate(layoutInflater)

    override fun setupViews() {
        binding.root.applySystemBarInsetPadding()
        installToolbar()
        bindLanguageResultListener()

        binding.rowSettingsLanguage.setOnRowClickListener { openLanguagePicker() }
        binding.rowSettingsTheme.setOnRowClickListener { showThemePicker() }
        binding.rowSettingsKeepAwake.setCheckedSilently(keepScreenAwakeManager.isPreventSleepEnabled())
        binding.rowSettingsKeepAwake.setOnCheckedChangeListener { checked ->
            keepScreenAwakeManager.setPreventSleep(checked)
        }
        binding.rowSettingsNotifications.setOnRowClickListener { openNotificationSettings() }
        binding.rowSettingsLogs.setOnRowClickListener { shareLogs() }
        binding.btnSettingsShareLogs.setOnClickListener { shareLogs() }
        binding.btnSettingsSaveLogs.setOnClickListener { saveLogs() }
        binding.rowSettingsAbout.setOnRowClickListener { AboutDialogHelper.show(this, HELP_SURFACE_ID, UiSurface.SETTINGS) }

        refreshAllRows()
    }

    override fun observeData() = Unit

    override fun onResumeWithViews() {
        refreshAllRows()
    }

    override fun getInitialFocusView(): View = binding.rowSettingsLanguage

    override fun getMouseScrollTargetView(): View = binding.settingsScroll

    override fun getHelpSurfaceId(): String = HELP_SURFACE_ID

    override fun getInputHelpSurface(): UiSurface = UiSurface.SETTINGS

    override fun getFocusedHelpAnchor(focused: View?): String? = when (focused?.id) {
        R.id.rowSettingsLanguage -> "language"
        R.id.rowSettingsTheme -> "theme"
        R.id.rowSettingsKeepAwake -> "keep-awake"
        R.id.rowSettingsNotifications -> "notifications"
        R.id.rowSettingsLogs, R.id.btnSettingsShareLogs, R.id.btnSettingsSaveLogs -> "logs"
        R.id.rowSettingsAbout -> "about"
        else -> null
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_F1 &&
            HelpOpenManager.open(this, HELP_SURFACE_ID, UiSurface.SETTINGS, getFocusedHelpAnchor(currentFocus))
        ) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun installToolbar() {
        binding.toolbar.setUpNavigation(this)
        HelpToolbarEntryManager.install(
            toolbar = binding.toolbar,
            activity = this,
            surfaceId = HELP_SURFACE_ID,
            uiSurface = UiSurface.SETTINGS,
        )
    }

    private fun bindLanguageResultListener() {
        supportFragmentManager.setFragmentResultListener(
            SearchableLanguagePickerDialog.RESULT_KEY,
            this,
        ) { _, bundle ->
            val code = bundle.getString(SearchableLanguagePickerDialog.RESULT_LANGUAGE_CODE) ?: return@setFragmentResultListener
            if (code != UiLanguagePickerItems.selectionCode(this)) {
                LocaleHelper.applyLanguageLive(this, code)
                PhoneWearSettingsSyncClient.pushCurrentSettingsAsync(this)
            }
        }
    }

    private fun refreshAllRows() {
        val selectedCode = UiLanguagePickerItems.selectionCode(this)
        binding.rowSettingsLanguage.setValue(UiLanguagePickerItems.label(this, selectedCode))

        val currentTheme = ColorThemePrefs.getMode(this)
        val themeIndex = ColorThemePrefs.ALL_MODES.indexOf(currentTheme).coerceAtLeast(0)
        val themeLabels = resources.getStringArray(R.array.color_theme_options)
        binding.rowSettingsTheme.setValue(themeLabels.getOrElse(themeIndex) { currentTheme })

        binding.rowSettingsKeepAwake.setCheckedSilently(keepScreenAwakeManager.isPreventSleepEnabled())

        val notificationsAllowed = areNotificationsAllowed()
        binding.rowSettingsNotifications.setValue(
            getString(if (notificationsAllowed) R.string.settings_notifications_allowed else R.string.settings_notifications_off),
        )

        val pkgInfo = packageManager.getPackageInfoCompat(packageName, 0)
        val versionName = pkgInfo.versionName.orEmpty()
        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
        val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        binding.rowSettingsAbout.setSubtitle(
            formatAboutVersionSubtitle(
                template = getString(R.string.settings_about_version_build),
                versionName = versionName,
                versionCode = versionCode,
                isRtl = isRtl,
            ),
        )

        lifecycleScope.launch {
            val hasCrash = withContext(Dispatchers.IO) { LoggingHelper.hasPreviousCrash(this@SettingsActivity) }
            if (!isDestroyed) {
                binding.rowSettingsLogs.setSubtitle(
                    getString(if (hasCrash) R.string.settings_logs_crash_detected else R.string.settings_logs_subtitle),
                )
            }
        }
    }

    private fun openLanguagePicker() {
        if (supportFragmentManager.findFragmentByTag(SearchableLanguagePickerDialog.TAG) != null) return
        val selected = UiLanguagePickerItems.selectionCode(this)
        SearchableLanguagePickerDialog.newInstanceForUiLanguage(selected)
            .show(supportFragmentManager, SearchableLanguagePickerDialog.TAG)
    }

    private fun showThemePicker() {
        val currentMode = ColorThemePrefs.getMode(this)
        val currentIndex = ColorThemePrefs.ALL_MODES.indexOf(currentMode).coerceAtLeast(0)
        // help-surface: FillerThemeDialog
        val builder = MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Filler_MaterialAlertDialog_Picker)
        val rows = ColorThemePickerAdapter(builder.context, resources.getStringArray(R.array.color_theme_options))
        builder
            .setTitle(R.string.filler_theme)
            .setSingleChoiceItems(rows, currentIndex) { dialog, which ->
                val chosen = ColorThemePrefs.ALL_MODES.getOrElse(which) { ColorThemePrefs.DEFAULT }
                dialog.dismiss()
                if (chosen != currentMode) {
                    ColorThemePrefs.setMode(this, chosen)
                    ColorThemePrefs.applyMode(chosen)
                    PhoneWearSettingsSyncClient.pushCurrentSettingsAsync(this)
                    recreate()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .showBoundTo(this)
    }

    private fun areNotificationsAllowed(): Boolean {
        val systemEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return systemEnabled
        val runtimeGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        return systemEnabled && runtimeGranted
    }

    private fun openNotificationSettings() {
        try {
            startActivity(appNotificationSettingsIntent(this))
        } catch (_: ActivityNotFoundException) {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null),
            )
            try {
                startActivity(fallback)
            } catch (e: ActivityNotFoundException) {
                AppLog.w(TAG, "No system notification settings activity available", e)
            }
        }
    }

    private fun shareLogs() {
        lifecycleScope.launch {
            val result = LogExportHelper.exportLogs(this@SettingsActivity)
            if (result !is LogExportHelper.ExportResult.Success) {
                showExportFeedback(result)
            }
        }
    }

    private fun saveLogs() {
        lifecycleScope.launch {
            val hasLogs = withContext(Dispatchers.IO) {
                LoggingHelper.getExportableLogFiles(this@SettingsActivity).isNotEmpty()
            }
            if (!hasLogs) {
                showExportFeedback(LogExportHelper.ExportResult.NoLogs)
                return@launch
            }
            saveLogsLauncher.launch(LogExportHelper.archiveFileName())
        }
    }

    private fun showExportFeedback(result: LogExportHelper.ExportResult) {
        val message = when (result) {
            LogExportHelper.ExportResult.Success -> return
            LogExportHelper.ExportResult.SaveSuccess -> getString(R.string.settings_logs_saved)
            LogExportHelper.ExportResult.NoLogs -> getString(R.string.settings_logs_empty)
            is LogExportHelper.ExportResult.Error -> result.message
        }
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
    }

    companion object {
        const val HELP_SURFACE_ID = "SettingsActivity"
        private const val TAG = "SettingsActivity"
        private const val ZIP_MIME_TYPE = "application/zip"

        fun createIntent(context: Context): Intent = Intent(context, SettingsActivity::class.java)
    }
}

/**
 * Formats the About row version subtitle with Western ASCII digits regardless of active locale
 * and isolates the LTR version run when rendered inside an RTL layout.
 */
internal fun formatAboutVersionSubtitle(
    template: String,
    versionName: String,
    versionCode: Long,
    isRtl: Boolean,
): String {
    val formatted = String.format(Locale.ROOT, template, versionName, versionCode)
    return BidiFormatter.getInstance(isRtl).unicodeWrap(formatted, TextDirectionHeuristicsCompat.LTR)
}
