package com.sza.filler.ui.common.widget

import android.view.View
import android.widget.ImageButton
import android.widget.Toast
import androidx.annotation.StringRes
import com.sza.filler.core.logging.AppLog

// Ported from FastMediaSorter (ui/common/widget/HelpableRow.kt; FILLER-0084).
// Deliberate differences:
// - logs via AppLog.w instead of Timber.w and presents inline row help via Toast when configured,
//   keeping SettingsActivity's help layer as the single dialog-free CONTEXT-HELP surface.

interface HelpableRow {

    val isHelpVisible: Boolean

    fun setHelp(@StringRes titleRes: Int, @StringRes messageRes: Int)

    fun setHelpVisible(visible: Boolean)
}

interface LabelColumnRow {

    fun measureLabelNaturalWidth(): Int

    fun measureTrailingNaturalWidth(): Int

    fun applyLabelColumnWidth(widthPx: Int)
}

class HelpRowDelegate(
    private val helpIcon: ImageButton,
    private val logTag: String,
    private val slot: View? = null,
    private val onVisibilityChanged: ((Boolean) -> Unit)? = null,
) {

    private var helpTitleText: CharSequence? = null
    private var helpMessageText: CharSequence? = null

    val isHelpVisible: Boolean
        get() = helpIcon.visibility == View.VISIBLE

    init {
        helpIcon.setOnClickListener {
            val title = helpTitleText
            val message = helpMessageText
            if (title.isNullOrEmpty() || message.isNullOrEmpty()) {
                AppLog.w(logTag, "Help requested without payload")
                return@setOnClickListener
            }
            Toast.makeText(helpIcon.context, "$title: $message", Toast.LENGTH_LONG).show()
        }
    }

    fun setPayload(title: CharSequence?, message: CharSequence?) {
        helpTitleText = title
        helpMessageText = message
    }

    fun setHelp(@StringRes titleRes: Int, @StringRes messageRes: Int) {
        val context = helpIcon.context
        helpTitleText = context.getText(titleRes)
        helpMessageText = context.getText(messageRes)
        setHelpVisible(true)
    }

    fun setHelpVisible(visible: Boolean) {
        applyVisibility(if (visible && hasPayload()) View.VISIBLE else View.GONE)
        helpIcon.contentDescription = helpTitleText?.toString().orEmpty()
    }

    fun applyInitialVisibility(showHelp: Boolean) {
        applyVisibility(if (showHelp && hasPayload()) View.VISIBLE else View.GONE)
    }

    fun syncVisibility() {
        applyVisibility(if (hasPayload()) helpIcon.visibility else View.GONE)
        helpIcon.contentDescription = helpTitleText?.toString().orEmpty()
    }

    private fun applyVisibility(visibility: Int) {
        helpIcon.visibility = visibility
        slot?.visibility = visibility
        onVisibilityChanged?.invoke(visibility == View.VISIBLE)
    }

    fun setEnabled(enabled: Boolean) {
        helpIcon.isEnabled = enabled
    }

    private fun hasPayload(): Boolean =
        !helpTitleText.isNullOrEmpty() && !helpMessageText.isNullOrEmpty()
}
