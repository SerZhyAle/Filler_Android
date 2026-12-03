package com.sza.filler.ui.common.widget

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.TypedArray
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.KeyEvent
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
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.google.android.material.materialswitch.MaterialSwitch
import com.sza.filler.R

// Ported from FastMediaSorter (ui/common/widget/SettingsToggleRow.kt; BOOLEAN-OPTION 2.3; FILLER-0084).
// Deliberate differences:
// - binds to com.sza.filler.R and adds Space-key toggle handling alongside Switch accessibility semantics.

/**
 * Canonical reusable switch/toggle row for settings screens.
 *
 * Layout: switch (leftmost), optional icon, text group (title + inline helper, subtitle below),
 * optional trailing slot. Tapping anywhere on the row or pressing Space/Enter/DPAD_CENTER toggles it.
 */
class SettingsToggleRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr), HelpableRow {

    private val switchView: MaterialSwitch
    private val iconView: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private val help: HelpRowDelegate
    private val trailingSlot: FrameLayout
    private val textGroup: LinearLayout
    private val titleLineSpacer: View
    private val helpTarget: HelpTargetPlacer

    private var checkedChangeListener: ((Boolean) -> Unit)? = null

    var isChecked: Boolean
        get() = switchView.isChecked
        set(value) {
            switchView.isChecked = value
        }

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
        LayoutInflater.from(context).inflate(R.layout.view_settings_toggle_row, this, true)

        switchView = findViewById(R.id.str_switch)
        iconView = findViewById(R.id.str_icon)
        titleView = findViewById(R.id.str_title)
        subtitleView = findViewById(R.id.str_subtitle)
        val helpButton = findViewById<ImageButton>(R.id.str_iconHelp)
        val helpSlot = findViewById<View>(R.id.str_helpSlot)
        help = HelpRowDelegate(helpButton, "SettingsToggleRow", helpSlot)
        trailingSlot = findViewById(R.id.str_trailingSlot)
        helpTarget = HelpTargetPlacer(this, helpButton, helpSlot) { listOf(trailingSlot) }
        textGroup = findViewById(R.id.str_textGroup)
        titleLineSpacer = findViewById(R.id.str_titleLineSpacer)

        bindRowClicks()
        bindAccessibility()
        applyAttributes(attrs, defStyleAttr)
        help.syncVisibility()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val floor = helpTarget.heightFloor()
        if (measuredHeight < floor) {
            setMeasuredDimension(measuredWidth, resolveSize(floor, heightMeasureSpec))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        helpTarget.place()
    }

    fun setTitle(text: CharSequence) {
        titleView.text = text
        contentDescription = text
    }

    fun setTitle(@StringRes resId: Int) {
        setTitle(context.getText(resId))
    }

    fun setSubtitle(text: CharSequence?) {
        if (text.isNullOrEmpty()) {
            subtitleView.text = ""
            subtitleView.visibility = View.GONE
        } else {
            subtitleView.text = text
            subtitleView.visibility = View.VISIBLE
        }
    }

    fun setSubtitle(@StringRes resId: Int) {
        setSubtitle(context.getText(resId))
    }

    fun setIcon(icon: Drawable?) {
        iconView.imageTintList = null
        iconView.clearColorFilter()
        iconView.setImageDrawable(icon)
        iconView.visibility = if (icon == null) View.GONE else View.VISIBLE
    }

    fun setIcon(@DrawableRes resId: Int) {
        val typedValue = TypedValue()
        context.theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurfaceVariant, typedValue, true)
        iconView.imageTintList = ColorStateList.valueOf(typedValue.data)
        iconView.setImageResource(resId)
        iconView.visibility = View.VISIBLE
    }

    override fun setHelp(@StringRes titleRes: Int, @StringRes messageRes: Int) {
        help.setHelp(titleRes, messageRes)
    }

    override fun setHelpVisible(visible: Boolean) {
        help.setHelpVisible(visible)
    }

    fun setOnCheckedChangeListener(listener: ((Boolean) -> Unit)?) {
        checkedChangeListener = listener
    }

    fun setCheckedSilently(value: Boolean) {
        val listener = checkedChangeListener
        checkedChangeListener = null
        switchView.isChecked = value
        checkedChangeListener = listener
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        switchView.isEnabled = enabled
        iconView.isEnabled = enabled
        help.setEnabled(enabled)
        titleView.isEnabled = enabled
        subtitleView.isEnabled = enabled
        alpha = if (enabled) 1f else 0.5f
    }

    fun setHugsTextContent(hug: Boolean) {
        val textGroupParams = textGroup.layoutParams as LayoutParams
        textGroupParams.width = if (hug) LayoutParams.WRAP_CONTENT else 0
        textGroupParams.weight = if (hug) 0f else 1f
        textGroup.layoutParams = textGroupParams

        val spacerParams = titleLineSpacer.layoutParams as LayoutParams
        spacerParams.weight = if (hug) 0f else 1f
        titleLineSpacer.layoutParams = spacerParams

        val subtitleParams = subtitleView.layoutParams as LayoutParams
        subtitleParams.width = if (hug) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT
        subtitleView.layoutParams = subtitleParams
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

    private fun bindRowClicks() {
        setOnClickListener {
            if (!isEnabled) return@setOnClickListener
            switchView.isChecked = !switchView.isChecked
        }
        setOnKeyListener { view, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_SPACE) {
                false
            } else {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) view.performClick()
                true
            }
        }
        switchView.setOnCheckedChangeListener { _, value ->
            checkedChangeListener?.invoke(value)
        }
    }

    private fun bindAccessibility() {
        ViewCompat.setAccessibilityDelegate(
            this,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.Switch::class.java.name
                    info.isCheckable = true
                    info.isChecked = switchView.isChecked
                }
            },
        )
    }

    private fun applyAttributes(attrs: AttributeSet?, defStyleAttr: Int) {
        if (attrs == null) return
        context.obtainStyledAttributes(attrs, R.styleable.SettingsToggleRow, defStyleAttr, 0).use { typedArray ->
            val title = typedArray.getText(R.styleable.SettingsToggleRow_str_title) ?: ""
            setTitle(title)
            setSubtitle(typedArray.getText(R.styleable.SettingsToggleRow_str_subtitle))
            help.setPayload(
                typedArray.getText(R.styleable.SettingsToggleRow_str_helpTitle),
                typedArray.getText(R.styleable.SettingsToggleRow_str_helpMessage),
            )
            help.applyInitialVisibility(typedArray.getBoolean(R.styleable.SettingsToggleRow_str_showHelp, false))
            val initiallyChecked = typedArray.getBoolean(R.styleable.SettingsToggleRow_str_checked, false)
            switchView.isChecked = initiallyChecked
            val iconRes = typedArray.getResourceId(R.styleable.SettingsToggleRow_str_icon, 0)
            if (iconRes != 0) setIcon(iconRes)
            applyTextSize(titleView, typedArray, R.styleable.SettingsToggleRow_str_titleTextSize)
            applyTextSize(subtitleView, typedArray, R.styleable.SettingsToggleRow_str_subtitleTextSize)
        }
    }

    private fun applyTextSize(view: TextView, typedArray: TypedArray, index: Int) {
        if (typedArray.hasValue(index)) {
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, typedArray.getDimension(index, view.textSize))
        }
    }
}
