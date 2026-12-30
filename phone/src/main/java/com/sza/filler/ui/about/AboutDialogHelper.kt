package com.sza.filler.ui.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.about.FillerProductLinks
import com.sza.filler.core.logging.AppLog
import com.sza.filler.databinding.DialogAboutBinding
import com.sza.filler.ui.common.dialog.DialogOverflowHelper
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.ui.help.HelpOpenManager
import com.sza.filler.util.getPackageInfoCompat
import com.sza.filler.util.showBoundTo

/**
 * Shared presenter for the About dialog (`ABOUT-PAGE` 1.1; `FILLER-0075`, `FILLER-0076`, `FILLER-0084`),
 * invoked from both [com.sza.filler.ui.filler.FillerActivity] and
 * [com.sza.filler.ui.settings.SettingsActivity].
 */
object AboutDialogHelper {

    private const val TAG = "AboutDialogHelper"

    fun show(activity: FragmentActivity, helpSurfaceId: String, uiSurface: UiSurface = UiSurface.MAIN) {
        // help-surface: FillerAboutDialog
        val builder = MaterialAlertDialogBuilder(activity)
        val about = DialogAboutBinding.inflate(LayoutInflater.from(builder.context))
        val version = activity.packageManager.getPackageInfoCompat(activity.packageName, 0).versionName.orEmpty()
        about.txtAboutVersion.text = activity.getString(R.string.filler_about_version, version)
        about.txtAboutAuthor.text = activity.getString(
            R.string.filler_about_author,
            activity.getString(R.string.filler_about_author_name),
        )
        val language = FillerProductLinks.siteLanguage(activity.resources.configuration.locales[0])
        val fromPlay = FillerProductLinks.installedFromPlay(activity)
        listOf(
            about.txtAboutProductPage to FillerProductLinks.productPage(language),
            about.txtAboutDocumentation to FillerProductLinks.documentation(language),
            about.txtAboutPrivacy to FillerProductLinks.privacyPolicy(language),
            about.txtAboutLicense to FillerProductLinks.LICENSE,
            about.txtAboutSource to FillerProductLinks.REPOSITORY,
            about.txtAboutSupport to FillerProductLinks.SUPPORT,
            about.txtAboutWatchApp to FillerProductLinks.companionPage(fromPlay, language),
        ).forEach { (row, address) -> row.setOnClickListener { openLink(activity, address) } }
        DialogOverflowHelper.enablePersistentScrollCue(
            about.scrollAbout,
            activity.resources.getDimensionPixelSize(R.dimen.scroll_fade_length),
        )
        builder
            .setTitle(R.string.filler_about)
            .setView(about.root)
            .setNeutralButton(R.string.help) { _, _ -> HelpOpenManager.open(activity, helpSurfaceId, uiSurface) }
            .setPositiveButton(R.string.ok, null)
            .showBoundTo(activity)
    }

    private fun openLink(context: Context, address: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
        } catch (e: ActivityNotFoundException) {
            AppLog.w(TAG, "No application opens $address", e)
            Toast.makeText(context, address, Toast.LENGTH_LONG).show()
        }
    }
}
