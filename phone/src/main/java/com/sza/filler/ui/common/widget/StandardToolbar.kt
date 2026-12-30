package com.sza.filler.ui.common.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.util.AttributeSet
import android.view.View
import androidx.activity.ComponentActivity
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.res.use
import com.google.android.material.appbar.MaterialToolbar
import com.sza.filler.R

// Ported from FastMediaSorter (ui/common/widget/StandardToolbar.kt, S3248 / S4460; FILLER-0067 here).
// Deliberate differences:
// - places the 8 dp logo-to-title inset on the trailing edge in both LTR and RTL layouts so right-to-left locales
//   (ar, ur) also keep an 8 dp gap between the feature glyph and the title;
// - localizes the overflow button's accessibility contentDescription and tooltip from R.string.toolbar_more_options
//   in the active app locale (FILLER-0222).

/**
 * Shared toolbar styled by `Widget.Filler.Toolbar.Flat`, putting `app:stbTitleIcon` beside the title with an
 * 8 dp `toolbar_title_icon_gap` and routing back navigation through `onBackPressedDispatcher`.
 */
class StandardToolbar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.toolbarStyle,
) : MaterialToolbar(context, attrs, defStyleAttr) {

    /** The icon tint declared by this toolbar style, including for menu actions. */
    var barIconTint: ColorStateList? = null
        private set

    /**
     * True when styled as `Widget.Filler.Toolbar.Primary` (filled with `colorPrimary`).
     * Allows focus/contrast helpers to pick `colorOnPrimary` styling on primary-filled toolbars.
     */
    var usesPrimarySurface: Boolean = false
        private set

    private var localizedOverflowButton: View? = null
    private var localizedOverflowLabel: CharSequence? = null

    init {
        context.obtainStyledAttributes(attrs, R.styleable.StandardToolbar, defStyleAttr, 0).use { typedArray ->
            barIconTint = typedArray.getColorStateList(R.styleable.StandardToolbar_stbTitleIconTint)
            usesPrimarySurface = typedArray.getBoolean(R.styleable.StandardToolbar_stbPrimarySurface, false)
            val iconRes = typedArray.getResourceId(R.styleable.StandardToolbar_stbTitleIcon, 0)
            if (iconRes != 0) {
                applyTitleIcon(iconRes, barIconTint)
            }
        }
    }

    fun setUpNavigation(activity: ComponentActivity) {
        setNavigationOnClickListener { activity.onBackPressedDispatcher.onBackPressed() }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        localizeOverflowButton()
    }

    internal fun localizeOverflowButton() {
        val overflow = findViewById<View>(R.id.toolbarOverflowButton) ?: return
        val label = context.getString(R.string.toolbar_more_options)
        if (overflow === localizedOverflowButton && overflow.contentDescription == label && localizedOverflowLabel == label) {
            return
        }
        overflow.contentDescription = label
        TooltipCompat.setTooltipText(overflow, label)
        localizedOverflowButton = overflow
        localizedOverflowLabel = label
    }

    private fun applyTitleIcon(@DrawableRes iconRes: Int, tint: ColorStateList?) {
        val icon = AppCompatResources.getDrawable(context, iconRes)?.mutate() ?: return
        tint?.let { icon.setTintList(it) }
        val gap = resources.getDimensionPixelSize(R.dimen.toolbar_title_icon_gap)
        val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        logo = if (isRtl) InsetDrawable(icon, gap, 0, 0, 0) else InsetDrawable(icon, 0, 0, gap, 0)
    }
}
