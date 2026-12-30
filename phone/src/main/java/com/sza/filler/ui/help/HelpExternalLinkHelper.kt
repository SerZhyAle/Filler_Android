package com.sza.filler.ui.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.text.BidiFormatter
import androidx.core.text.TextDirectionHeuristicsCompat
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.util.showBoundToHost
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Confirms before handing an external website or documentation link to the system browser.
 *
 * Filler declares zero network permissions (`INTERNET` absent, `ACCESS_NETWORK_STATE` removed),
 * so external links always ask the user and delegate to `ACTION_VIEW` with a safe fallback toast
 * when no browser is installed.
 */
object HelpExternalLinkHelper {

    private const val TAG = "HelpExternalLink"
    private const val MAX_DESTINATION_LENGTH = 64
    private const val TRUNCATION_SUFFIX = ".."

    fun confirmAndOpen(activity: FragmentActivity, url: String) {
        if (url.isBlank()) return
        val baseMessage = activity.getString(R.string.help_external_link_message)
        val destination = formatDestination(url)
        val message = if (destination != null) {
            val wrapped = BidiFormatter.getInstance()
                .unicodeWrap(destination, TextDirectionHeuristicsCompat.LTR)
            "$baseMessage\n\n$wrapped"
        } else {
            baseMessage
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.help_external_link_title)
            .setMessage(message)
            .setPositiveButton(R.string.help_action_open) { _, _ -> openInBrowser(activity, url) }
            .setNegativeButton(R.string.cancel, null)
            .showBoundToHost(activity)
    }

    /**
     * Formats an external URL into a compact destination (host, optional non-default port, and
     * trimmed path without query or fragment) so confirmation dialogs show where the link leads.
     * Uses `java.net.URI` so user-info prefixes cannot mask the real host.
     */
    internal fun formatDestination(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return truncate(stripHttpScheme(trimmed))
        }
        if (uri.isOpaque) {
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return truncate(trimmed)
            val target = uri.schemeSpecificPart.orEmpty().substringBefore('?').substringBefore('#').trim()
            return if (target.isNotEmpty()) truncate("$scheme:$target") else null
        }
        val rawHost = uri.host?.takeIf { it.isNotBlank() }
            ?: return truncate(stripHttpScheme(trimmed))
        val host = rawHost.lowercase(Locale.ROOT)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val port = uri.port
        val authority = if (port != -1 && !isDefaultPort(scheme, port)) "$host:$port" else host
        val path = uri.path.orEmpty().trimEnd('/')
        if (path.isEmpty()) return authority
        val combined = "$authority$path"
        if (combined.length <= MAX_DESTINATION_LENGTH) return combined
        // Preserve the full host even when it alone approaches the display limit.
        if (authority.length >= MAX_DESTINATION_LENGTH - 4) return authority
        val remaining = MAX_DESTINATION_LENGTH - authority.length - TRUNCATION_SUFFIX.length
        return "$authority${path.take(remaining)}$TRUNCATION_SUFFIX"
    }

    private fun isDefaultPort(scheme: String?, port: Int): Boolean =
        (scheme == "http" && port == 80) || (scheme == "https" && port == 443)

    private fun stripHttpScheme(value: String): String = when {
        value.startsWith("https://", ignoreCase = true) -> value.substring(8)
        value.startsWith("http://", ignoreCase = true) -> value.substring(7)
        else -> value
    }

    private fun truncate(value: String): String =
        if (value.length <= MAX_DESTINATION_LENGTH) value
        else value.take(MAX_DESTINATION_LENGTH - TRUNCATION_SUFFIX.length) + TRUNCATION_SUFFIX

    private fun openInBrowser(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            AppLog.w(TAG, "No application opens $url", e)
            Toast.makeText(context, url, Toast.LENGTH_LONG).show()
        }
    }
}
