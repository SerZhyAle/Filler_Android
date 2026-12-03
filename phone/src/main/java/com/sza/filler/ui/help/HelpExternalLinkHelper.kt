package com.sza.filler.ui.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.util.showBoundToHost

/**
 * Confirms before handing an external website or documentation link to the system browser.
 *
 * Filler declares zero network permissions (`INTERNET` absent, `ACCESS_NETWORK_STATE` removed),
 * so external links always ask the user and delegate to `ACTION_VIEW` with a safe fallback toast
 * when no browser is installed.
 */
object HelpExternalLinkHelper {

    private const val TAG = "HelpExternalLink"

    fun confirmAndOpen(activity: FragmentActivity, url: String) {
        if (url.isBlank()) return
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.help_external_link_title)
            .setMessage(R.string.help_external_link_message)
            .setPositiveButton(R.string.help_action_open) { _, _ -> openInBrowser(activity, url) }
            .setNegativeButton(android.R.string.cancel, null)
            .showBoundToHost(activity)
    }

    private fun openInBrowser(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            AppLog.w(TAG, "No application opens $url", e)
            Toast.makeText(context, url, Toast.LENGTH_LONG).show()
        }
    }
}
