package com.sza.filler.ui.common.widget

import android.content.Context
import android.util.AttributeSet
import com.google.android.material.textfield.TextInputEditText

// Ported from FastMediaSorter (ui/common/widget/SafeSelectionTextInputEditText.kt, S2572; FILLER-0084).

/**
 * A [TextInputEditText] whose caret arithmetic survives programmatic clear-text taps (`S2572`).
 */
class SafeSelectionTextInputEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : TextInputEditText(context, attrs) {

    init {
        movementMethod = SafeSelectionMovementMethod.INSTANCE
    }
}
