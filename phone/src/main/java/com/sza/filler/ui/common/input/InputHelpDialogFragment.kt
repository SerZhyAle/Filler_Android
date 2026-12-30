package com.sza.filler.ui.common.input

import android.app.Dialog
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.divider.MaterialDivider
import com.sza.filler.R
import com.sza.filler.about.FillerProductLinks
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.ui.help.HelpExternalLinkHelper

// Ported from FastMediaSorter (ui/common/input/InputHelpDialogFragment.kt; FILLER-0087, FILLER-0238).
// Deliberate differences:
// - external documentation link opens through HelpExternalLinkHelper with confirmation (zero INTERNET permission);
// - omits FastMediaSorter MediaExchangePortalLinks section (not applicable to Filler);
// - rebalances key/description columns and adds a title divider, vertical fading edge, and resting scrollbar cue.

/**
 * Shared shortcut and control overview dialog opened from [com.sza.filler.ui.help.HelpPageActivity]
 * or as a fallback when a surface has no bundled help page.
 */
// help-surface: InputHelpDialogFragment
class InputHelpDialogFragment : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val surfaceName = arguments?.getString(ARG_SURFACE) ?: UiSurface.MAIN.name
        val surface = runCatching { UiSurface.valueOf(surfaceName) }.getOrDefault(UiSurface.MAIN)
        val sections = InputHelpRegistry.get(surface)
        val density = ctx.resources.displayMetrics.density
        val padHorizontal = (PADDING_HORIZONTAL_DP * density).toInt()
        val padVertical = (PADDING_VERTICAL_DP * density).toInt()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
            setPadding(padHorizontal, padVertical, padHorizontal, padVertical)
        }

        val scroll = ScrollView(ctx).apply {
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength((SCROLL_FADE_LENGTH_DP * density).toInt())
            isScrollbarFadingEnabled = false
            isVerticalScrollBarEnabled = true
            addView(root)
        }

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                MaterialDivider(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        topMargin = (DIVIDER_TOP_MARGIN_DP * density).toInt()
                    }
                },
            )
            addView(
                scroll,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        if (sections.isEmpty()) {
            root.addView(TextView(ctx).apply {
                text = ctx.getString(R.string.kbm_help_empty)
            })
        } else {
            sections.forEachIndexed { index, section ->
                val topPad = if (index == 0) 0 else (SECTION_TOP_DP * density).toInt()
                val header = TextView(ctx).apply {
                    setText(section.titleRes)
                    setTypeface(typeface, Typeface.BOLD)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, SECTION_TITLE_SP)
                    setPadding(0, topPad, 0, (SECTION_BOTTOM_DP * density).toInt())
                }
                root.addView(header)
                for (entry in section.entries) {
                    root.addView(buildRow(entry, density))
                }
            }
        }

        root.addView(
            buildLink(R.string.kbm_help_open_docs, topPaddingDp = LINK_TOP_PADDING_DP, density = density) {
                val lang = normalizeSiteLanguage(LocaleHelper.getLanguage(ctx))
                val url = FillerProductLinks.documentation(lang)
                HelpExternalLinkHelper.confirmAndOpen(requireActivity(), url)
            },
        )

        // help-surface: InputHelpDialogFragment
        return MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.kbm_help_title)
            .setView(container)
            .setPositiveButton(R.string.ok) { dialog, _ -> dialog.dismiss() }
            .create()
            .also { created ->
                created.setOnKeyListener { dialogInterface, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_ESCAPE) {
                        dialogInterface.dismiss()
                        true
                    } else {
                        false
                    }
                }
            }
    }

    private fun buildLink(
        @StringRes textRes: Int,
        topPaddingDp: Int,
        density: Float,
        onClick: () -> Unit,
    ): TextView = TextView(requireContext()).apply {
        setPadding(0, (topPaddingDp * density).toInt(), 0, 0)
        setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary))
        setText(textRes)
        isFocusable = true
        isClickable = true
        setBackgroundResource(selectableBackgroundRes())
        var lastClickAt = 0L
        setOnClickListener {
            val now = SystemClock.uptimeMillis()
            if (now - lastClickAt >= DEBOUNCE_MS) {
                lastClickAt = now
                onClick()
            }
        }
    }

    private fun selectableBackgroundRes(): Int {
        val outValue = TypedValue()
        requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
        return outValue.resourceId
    }

    private fun buildRow(entry: InputHelpEntry, density: Float): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (ROW_PADDING_VERTICAL_DP * density).toInt(), 0, (ROW_PADDING_VERTICAL_DP * density).toInt())
        }
        val keys = TextView(ctx).apply {
            text = entry.keys
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, KEY_TEXT_SP)
            textDirection = View.TEXT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, KEYS_COLUMN_WEIGHT)
        }
        val desc = TextView(ctx).apply {
            setText(entry.descriptionRes)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, ROW_TEXT_SP)
            setPaddingRelative((DESCRIPTION_START_PADDING_DP * density).toInt(), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, DESCRIPTION_COLUMN_WEIGHT)
        }
        row.addView(keys)
        row.addView(desc)
        return row
    }

    private fun normalizeSiteLanguage(language: String): String {
        val lower = language.lowercase()
        return if (lower.startsWith("zh")) "zh" else lower.substringBefore('-')
    }

    companion object {
        private const val TAG = "input_help_dialog"
        private const val ARG_SURFACE = "surface"
        private const val PADDING_HORIZONTAL_DP = 16
        private const val PADDING_VERTICAL_DP = 12
        private const val DIVIDER_TOP_MARGIN_DP = 8
        private const val SCROLL_FADE_LENGTH_DP = 16
        private const val SECTION_TOP_DP = 10
        private const val SECTION_BOTTOM_DP = 4
        private const val SECTION_TITLE_SP = 16f
        private const val ROW_PADDING_VERTICAL_DP = 3
        private const val KEY_TEXT_SP = 12f
        private const val ROW_TEXT_SP = 13f
        private const val DESCRIPTION_START_PADDING_DP = 10
        private const val LINK_TOP_PADDING_DP = 16
        private const val KEYS_COLUMN_WEIGHT = 0.85f
        private const val DESCRIPTION_COLUMN_WEIGHT = 1.45f
        private const val DEBOUNCE_MS = 600L

        /** Show the shortcuts sheet for [surface]. */
        fun show(fm: FragmentManager, surface: UiSurface) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            // help-surface: InputHelpDialogFragment
            InputHelpDialogFragment().apply {
                arguments = Bundle().apply { putString(ARG_SURFACE, surface.name) }
            }.show(fm, TAG)
        }
    }
}
