package com.sza.filler.ui.help

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.ui.common.input.InputHelpDialogFragment
import com.sza.filler.ui.common.input.UiSurface
import org.json.JSONException
import java.io.IOException

// Ported from FastMediaSorter (ui/common/help/HelpOpenManager.kt, CONTEXT-HELP rule 3; S0028, FILLER-0087).
// Deliberate differences:
// - falls back to InputHelpDialogFragment when a surface has no bundled page;
// - logs via AppLog instead of Timber.

/**
 * The one entry every F1 key and every `?` button calls (`CONTEXT-HELP` rule 3):
 * one surface id resolves to one offline HTML help page or shortcut sheet.
 */
object HelpOpenManager {

    private const val TAG = "FillerHelp"

    private val lock = Any()

    @Volatile
    private var resolver: HelpTargetResolver? = null

    fun open(
        activity: FragmentActivity,
        surfaceId: String,
        uiSurface: UiSurface? = null,
        elementAnchor: String? = null,
    ): Boolean {
        val language = LocaleHelper.getLanguage(activity)
        val target = resolverOrNull(activity)?.resolve(surfaceId, language, elementAnchor)
        return if (target != null) {
            activity.startActivity(HelpPageActivity.intent(activity, target.assetUrl, target.siteUrl, uiSurface?.name))
            true
        } else if (uiSurface != null) {
            InputHelpDialogFragment.show(activity.supportFragmentManager, uiSurface)
            true
        } else {
            false
        }
    }

    /** True when the help map gives [surfaceId] a page that ships in the package. */
    fun hasHelp(context: Context, surfaceId: String): Boolean =
        resolverOrNull(context)?.hasPage(surfaceId) == true

    /** Opens the page of [surfaceId] and returns true, or opens nothing and returns false. */
    fun openIfPresent(activity: FragmentActivity, surfaceId: String, uiSurface: UiSurface?): Boolean {
        if (!hasHelp(activity, surfaceId)) return false
        return open(activity, surfaceId, uiSurface)
    }

    // A failed read is not cached: the next request retries instead of pinning "no help" for the process.
    private fun resolverOrNull(context: Context): HelpTargetResolver? =
        resolver ?: synchronized(lock) {
            resolver ?: loadResolver(context)?.also { resolver = it }
        }

    private fun loadResolver(context: Context): HelpTargetResolver? =
        try {
            HelpTargetResolver.fromAssets(context.applicationContext.assets)
        } catch (e: IOException) {
            AppLog.w(TAG, "Help map: bundled map unreadable", e)
            null
        } catch (e: JSONException) {
            AppLog.w(TAG, "Help map: bundled map malformed", e)
            null
        }
}
