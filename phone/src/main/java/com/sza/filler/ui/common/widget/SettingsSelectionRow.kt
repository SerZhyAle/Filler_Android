package com.sza.filler.ui.common.widget

import android.content.Context
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.res.use
import androidx.core.view.updateLayoutParams
import com.sza.filler.R
import com.sza.filler.databinding.ViewSettingsSelectionRowBinding
import com.sza.filler.utils.widestUnbreakableRunPx
import kotlin.math.ceil

// Ported from FastMediaSorter (ui/common/widget/SettingsSelectionRow.kt, S0644, S1565, S4711, S4788, S5359; FILLER-0084, FILLER-0119, FILLER-0193).

/**
 * Canonical reusable clickable selection row for settings screens.
 *
 * Layout: optional leading icon, text group (title + inline helper, value, subtitle below),
 * optional trailing slot, and trailing chevron. Deliberate difference: navigation mode keeps the chevron rather
 * than upstream's forward arrow, so every row that opens something carries one glyph (FILLER-0158).
 */
class SettingsSelectionRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr), LabelColumnRow, HelpableRow {

    private val binding = ViewSettingsSelectionRowBinding.inflate(LayoutInflater.from(context), this)

    private val iconView: ImageView = binding.ssrIcon
    private val titleView: TextView = binding.ssrTitle
    private val subtitleView: TextView = binding.ssrSubtitle
    private val valueView: TextView = binding.ssrValue
    private val helpIcon: ImageButton = binding.ssrIconHelp
    private val helpSlot: View = binding.ssrHelpSlot
    private val help = HelpRowDelegate(helpIcon, "SettingsSelectionRow", helpSlot)
    private val chevronView: ImageView = binding.ssrChevron
    private val trailingSlot: FrameLayout = binding.ssrTrailingSlot
    private val helpTarget = HelpTargetPlacer(this, helpIcon, helpSlot) { listOf(trailingSlot) }

    private var rowClickListener: ((View) -> Unit)? = null
    private var hugContentRequested = false

    /** Whether the trailing chevron stays pinned to the row's end edge regardless of value width. */
    private var pinChevronEnd = false
    private var textGroupHugged: Boolean? = null
    private var labelColumnWidthPx = 0
    private var valueStacked = false

    override val isHelpVisible: Boolean
        get() = help.isHelpVisible

    init {
        orientation = HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        minimumHeight = resources.getDimensionPixelSize(R.dimen.button_height)
        isClickable = true
        isFocusable = true
        if (background == null) {
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
        }
        bindRowClick()
        applyAttributes(attrs, defStyleAttr)
        help.syncVisibility()
    }

    fun setTitle(text: CharSequence) {
        titleView.text = text
        contentDescription = text
    }

    fun setTitle(@StringRes resId: Int) {
        setTitle(context.getText(resId))
    }

    fun setValue(text: CharSequence?) {
        if (text.isNullOrEmpty()) {
            valueView.text = ""
            valueView.visibility = View.GONE
        } else {
            valueView.text = text
            valueView.visibility = View.VISIBLE
        }
    }

    fun setSubtitle(text: CharSequence?) {
        if (text.isNullOrEmpty()) {
            subtitleView.text = ""
            subtitleView.visibility = View.GONE
        } else {
            subtitleView.text = text
            subtitleView.visibility = View.VISIBLE
        }
        applyTextGroupWidth()
    }

    fun setSubtitle(@StringRes resId: Int) {
        setSubtitle(context.getText(resId))
    }

    fun setIcon(icon: Drawable?) {
        iconView.setImageDrawable(icon)
        iconView.visibility = if (icon == null) View.GONE else View.VISIBLE
    }

    fun setIcon(@DrawableRes resId: Int) {
        iconView.setImageResource(resId)
        iconView.visibility = View.VISIBLE
    }

    override fun setHelp(@StringRes titleRes: Int, @StringRes messageRes: Int) {
        help.setHelp(titleRes, messageRes)
    }

    override fun setHelpVisible(visible: Boolean) {
        help.setHelpVisible(visible)
    }

    fun setChevronVisible(visible: Boolean) {
        chevronView.visibility = if (visible) View.VISIBLE else View.GONE
    }

    /** Pins the trailing chevron to the end edge while caption and value stay adjacent at the start. */
    fun setPinChevronEnd(enabled: Boolean) {
        pinChevronEnd = enabled
        applyTextGroupWidth()
    }

    /** Navigation chevrons line up at the row's end edge; the row keeps the compact inline height. */
    fun setNavigationMode(enabled: Boolean) {
        if (enabled) {
            chevronView.visibility = View.VISIBLE
            minimumHeight = resources.getDimensionPixelSize(R.dimen.touch_target_min_height)
            setPinChevronEnd(true)
        }
    }

    fun setOnRowClickListener(listener: ((View) -> Unit)?) {
        rowClickListener = listener
    }

    fun setTrailingControl(view: View?) {
        trailingSlot.removeAllViews()
        if (view == null) {
            trailingSlot.visibility = View.GONE
            return
        }
        (view.parent as? ViewGroup)?.removeView(view)
        trailingSlot.addView(view)
        trailingSlot.visibility = View.VISIBLE
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        help.setEnabled(enabled)
        titleView.isEnabled = enabled
        subtitleView.isEnabled = enabled
        valueView.isEnabled = enabled
        alpha = if (enabled) 1f else 0.5f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            setValueStacked(shouldStackValue(widthMeasureSpec))
        }
        if (textGroupHugged == true) capHuggedTextGroup(widthMeasureSpec)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        // The help target needs the full 48 dp inside the row bounds (S5185 ADR-5).
        val floor = helpTarget.heightFloor()
        if (measuredHeight < floor) {
            setMeasuredDimension(measuredWidth, resolveSize(floor, heightMeasureSpec))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        helpTarget.place()
    }

    private fun capHuggedTextGroup(widthMeasureSpec: Int) {
        val group = binding.ssrTextGroup
        val params = group.layoutParams as LayoutParams
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            params.width = LayoutParams.WRAP_CONTENT
            return
        }
        val unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val available = MeasureSpec.getSize(widthMeasureSpec) - paddingStart - paddingEnd -
            params.marginStart - params.marginEnd - widthBesideTextGroup()
        params.width = LayoutParams.WRAP_CONTENT
        group.measure(unbounded, unbounded)
        if (group.measuredWidth > available) {
            params.width = available.coerceAtLeast(0)
        }
    }

    private fun widthBesideTextGroup(): Int {
        val group = binding.ssrTextGroup
        val unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var used = 0
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child === group || child.visibility == View.GONE) continue
            val childParams = child.layoutParams as LayoutParams
            val width = if (childParams.width >= 0) {
                childParams.width
            } else {
                child.measure(unbounded, unbounded)
                child.measuredWidth
            }
            used += width + childParams.marginStart + childParams.marginEnd
        }
        return used
    }

    private fun shouldStackValue(widthMeasureSpec: Int): Boolean {
        if (valueView.visibility == View.GONE || labelColumnWidthPx > 0) return false
        val gap = resources.getDimensionPixelSize(R.dimen.settings_value_gap)
        val content = MeasureSpec.getSize(widthMeasureSpec) - paddingStart - paddingEnd
        val besideRoom = content - widthBesideTextGroup() - measureTitleClusterNaturalWidth() - gap
        val text = valueView.text ?: ""
        val natural = ceil(valueView.paint.measureText(text, 0, text.length)).toInt() +
            valueView.compoundPaddingLeft + valueView.compoundPaddingRight
        return SettingsValueStackPolicy.shouldStack(content, besideRoom, natural, valueView.widestUnbreakableRunPx())
    }

    private fun setValueStacked(stacked: Boolean) {
        if (stacked == valueStacked) return
        valueStacked = stacked
        binding.ssrTitleLine.orientation = if (stacked) VERTICAL else HORIZONTAL
        valueView.updateLayoutParams<LayoutParams> {
            marginStart = if (stacked) 0 else resources.getDimensionPixelSize(R.dimen.settings_value_gap)
        }
        applyTextGroupWidth()
        binding.ssrTitleLineSpacer.visibility = if (textGroupHugged == true || stacked) View.GONE else View.VISIBLE
    }

    private fun bindRowClick() {
        setOnClickListener { view ->
            if (!isEnabled) return@setOnClickListener
            rowClickListener?.invoke(view)
        }
    }

    private fun applyAttributes(attrs: AttributeSet?, defStyleAttr: Int) {
        if (attrs == null) return
        context.obtainStyledAttributes(attrs, R.styleable.SettingsSelectionRow, defStyleAttr, 0).use { typedArray ->
            setTitle(typedArray.getText(R.styleable.SettingsSelectionRow_ssr_title) ?: "")
            setValue(typedArray.getText(R.styleable.SettingsSelectionRow_ssr_value))
            setSubtitle(typedArray.getText(R.styleable.SettingsSelectionRow_ssr_subtitle))
            val iconRes = typedArray.getResourceId(R.styleable.SettingsSelectionRow_ssr_icon, 0)
            if (iconRes != 0) setIcon(iconRes)
            if (typedArray.getBoolean(R.styleable.SettingsSelectionRow_ssr_switchAligned, false)) alignIconWithSwitch()
            help.setPayload(
                typedArray.getText(R.styleable.SettingsSelectionRow_ssr_helpTitle),
                typedArray.getText(R.styleable.SettingsSelectionRow_ssr_helpMessage),
            )
            val showHelp = typedArray.getBoolean(R.styleable.SettingsSelectionRow_ssr_showHelp, false)
            help.applyInitialVisibility(showHelp)
            val showChevron = typedArray.getBoolean(R.styleable.SettingsSelectionRow_ssr_showChevron, true)
            chevronView.visibility = if (showChevron) View.VISIBLE else View.GONE
            pinChevronEnd = typedArray.getBoolean(R.styleable.SettingsSelectionRow_ssr_pinChevronEnd, false)
            if (subtitleView.visibility == View.GONE) {
                collapseContentToLeft()
            }
            if (typedArray.getBoolean(R.styleable.SettingsSelectionRow_ssr_inline, false)) {
                applyInlineLayout()
            }
            if (typedArray.getBoolean(R.styleable.SettingsSelectionRow_ssr_navMode, false)) {
                setNavigationMode(true)
            }
        }
    }

    /** Centres the icon in the switch column, so titles line up with a sibling SettingsToggleRow (FILLER-0251). */
    private fun alignIconWithSwitch() {
        iconView.updateLayoutParams<LayoutParams> {
            width = resources.getDimensionPixelSize(R.dimen.settings_leading_slot_width)
            marginEnd = resources.getDimensionPixelSize(R.dimen.settings_switch_margin_end)
        }
    }

    private fun applyInlineLayout() {
        minimumHeight = resources.getDimensionPixelSize(R.dimen.touch_target_min_height)
        collapseContentToLeft()
    }

    private fun iconSlotWidth(): Int = if (iconView.visibility == View.VISIBLE) {
        val params = iconView.layoutParams as LayoutParams
        params.width + params.marginEnd
    } else {
        0
    }

    private fun measureTitleClusterNaturalWidth(): Int {
        val unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        titleView.measure(unbounded, unbounded)
        var width = titleView.measuredWidth
        if (helpSlot.visibility == View.VISIBLE) {
            width += resources.getDimensionPixelSize(R.dimen.settings_help_icon_size) +
                resources.getDimensionPixelSize(R.dimen.settings_help_icon_margin)
        }
        return width
    }

    override fun measureLabelNaturalWidth(): Int = iconSlotWidth() + measureTitleClusterNaturalWidth()

    override fun measureTrailingNaturalWidth(): Int {
        val unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var width = resources.getDimensionPixelSize(R.dimen.margin_medium)
        if (valueView.visibility != View.GONE) {
            valueView.measure(unbounded, unbounded)
            width += resources.getDimensionPixelSize(R.dimen.settings_value_gap) +
                valueView.measuredWidth
        }
        if (chevronView.visibility != View.GONE) {
            width += resources.getDimensionPixelSize(R.dimen.settings_help_icon_size) +
                resources.getDimensionPixelSize(R.dimen.settings_help_icon_margin)
        }
        return width
    }

    override fun applyLabelColumnWidth(widthPx: Int) {
        val column = widthPx > 0
        labelColumnWidthPx = widthPx
        titleView.maxLines = if (column) 1 else Int.MAX_VALUE
        titleView.ellipsize = if (column) TextUtils.TruncateAt.END else null
        val clusterWidth = (widthPx - iconSlotWidth()).coerceAtLeast(0)
        binding.ssrTitleCluster.updateLayoutParams<LayoutParams> {
            width = if (column) clusterWidth else LayoutParams.WRAP_CONTENT
            weight = 0f
            marginEnd = if (column) resources.getDimensionPixelSize(R.dimen.margin_medium) else 0
        }
    }

    private fun collapseContentToLeft() {
        hugContentRequested = true
        applyTextGroupWidth()
    }

    private fun applyTextGroupWidth() {
        val hug = hugContentRequested && !pinChevronEnd && subtitleView.visibility == View.GONE && !valueStacked
        if (hug == textGroupHugged) return
        textGroupHugged = hug
        binding.ssrTextGroup.updateLayoutParams<LayoutParams> {
            width = if (hug) LayoutParams.WRAP_CONTENT else 0
            weight = if (hug) 0f else 1f
        }
        binding.ssrTitleLine.updateLayoutParams<ViewGroup.LayoutParams> {
            width = if (hug) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        }
        binding.ssrTitleLineSpacer.visibility = if (hug || valueStacked) View.GONE else View.VISIBLE
    }
}
