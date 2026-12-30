package com.sza.filler.ui.dialog

import android.app.Dialog
import android.graphics.Rect
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.filler.R
import com.sza.filler.core.util.LocaleHelper
import com.sza.filler.databinding.DialogSearchableLanguagePickerBinding
import com.sza.filler.databinding.ItemSearchableLanguageBinding
import com.sza.filler.ui.help.DialogHelpEntryManager
import java.util.Locale

// Ported from FastMediaSorter (ui/dialog/SearchableLanguagePickerDialog.kt, S1190, S1214, S4708; FILLER-0084, FILLER-0119).
// Deliberate differences:
// - restricted to UI_LANGUAGE mode (Filler has no translation/OCR language lists);
// - handles Escape dismiss directly on the Dialog without FastMediaSorter's DialogKeyboardDelegate.

internal fun languageSearchKeys(item: UiLanguageItem, locale: Locale = Locale.getDefault()): List<String> {
    val englishName = if (item.code == LocaleHelper.FOLLOW_SYSTEM_LANGUAGE) {
        ""
    } else {
        Locale.forLanguageTag(item.code).getDisplayLanguage(Locale.ENGLISH)
    }
    return listOf(item.localizedName, item.nativeName, item.code, englishName)
        .filter { it.isNotBlank() }
        .map { it.lowercase(locale) }
        .distinct()
}

private const val MAX_DIALOG_CARD_AND_INSETS_DP = 580f

internal fun computeLanguagePickerDialogWidthPx(screenWidthPx: Int, density: Float): Int {
    if (screenWidthPx <= 0 || density <= 0f) return screenWidthPx.coerceAtLeast(0)
    val maxWidthPx = (density * MAX_DIALOG_CARD_AND_INSETS_DP).toInt()
    return minOf(screenWidthPx, maxWidthPx)
}

internal fun computeLanguagePickerMaxHeightPx(
    visibleHeightPx: Int,
    verticalWindowInsetsPx: Int,
    maxScrollCapPx: Int,
): Int {
    if (visibleHeightPx <= 0) return maxScrollCapPx.coerceAtLeast(0)
    val availableCardPx = (visibleHeightPx - verticalWindowInsetsPx.coerceAtLeast(0))
        .coerceAtLeast(1)
    return if (maxScrollCapPx > 0) minOf(availableCardPx, maxScrollCapPx) else availableCardPx
}

/**
 * Searchable 13-language interface picker. Delivers the chosen code via FragmentResult (`S1214`)
 * and suppresses initial soft-keyboard popups so the full 13-language list stays visible (`S4708`).
 */
// help-surface: SearchableLanguagePickerDialog
class SearchableLanguagePickerDialog : DialogFragment() {

    private var _binding: DialogSearchableLanguagePickerBinding? = null
    private val binding get() = _binding!!

    private var selectedCode: String = LocaleHelper.FOLLOW_SYSTEM_LANGUAGE
    private var requestKey: String = RESULT_KEY
    private lateinit var languageAdapter: LanguageAdapter
    private var boundsObserverTarget: View? = null
    private var globalLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = requireArguments()
        selectedCode = args.getString(ARG_SELECTED_CODE, LocaleHelper.FOLLOW_SYSTEM_LANGUAGE)
        requestKey = args.getString(ARG_REQUEST_KEY) ?: RESULT_KEY
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogSearchableLanguagePickerBinding.inflate(layoutInflater)
        setupViews()
        // help-surface: SearchableLanguagePickerDialog
        return MaterialAlertDialogBuilder(requireContext())
            .setView(binding.root)
            .create()
            .also { created ->
                @Suppress("DEPRECATION")
                created.window?.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                )
                created.setOnKeyListener { dialogInterface, keyCode, event ->
                    when {
                        event.action == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_ESCAPE -> {
                            dialogInterface.dismiss()
                            true
                        }
                        event.action == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_F1 -> {
                            DialogHelpEntryManager.openHelp(created, TAG)
                            true
                        }
                        else -> keyCode == KeyEvent.KEYCODE_F1
                    }
                }
            }
    }

    private fun setupViews() {
        binding.tvLanguagePickerTitle.setText(R.string.settings_language)
        ViewCompat.setAccessibilityHeading(binding.tvLanguagePickerTitle, true)
        val languages = UiLanguagePickerItems.build(requireContext())

        languageAdapter = LanguageAdapter(
            selectedCode = selectedCode,
            onClick = { language ->
                setFragmentResult(requestKey, bundleOf(RESULT_LANGUAGE_CODE to language.code))
                dismiss()
            },
        )

        val listLayoutManager = LinearLayoutManager(requireContext())
        binding.recyclerLanguages.apply {
            layoutManager = listLayoutManager
            adapter = languageAdapter
            isFocusable = true
        }
        languageAdapter.submit(languages)
        val selectedIndex = languages.indexOfFirst { it.code == selectedCode }
        if (selectedIndex > 0) {
            listLayoutManager.scrollToPositionWithOffset(selectedIndex, 0)
        }

        binding.editLanguageSearch.doOnTextChanged { text, _, _, _ ->
            languageAdapter.filter(text?.toString().orEmpty()) { isEmpty ->
                _binding?.tvLanguageEmpty?.isVisible = isEmpty
            }
        }
        binding.editLanguageSearch.post {
            _binding?.editLanguageSearch?.requestFocus()
        }
    }

    override fun onStart() {
        super.onStart()
        applyDialogWidthAndBounds()
        attachBoundsListeners()
        dialog?.let { DialogHelpEntryManager.installButton(it, TAG) }
    }

    override fun onStop() {
        detachBoundsListeners()
        super.onStop()
    }

    override fun onDestroyView() {
        detachBoundsListeners()
        super.onDestroyView()
        _binding = null
    }

    private fun applyDialogWidthAndBounds() {
        val dialogWindow = dialog?.window ?: return
        val metrics = resources.displayMetrics
        val targetWidth = computeLanguagePickerDialogWidthPx(metrics.widthPixels, metrics.density)
        dialogWindow.setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        updateDialogHeightBounds()
    }

    private fun attachBoundsListeners() {
        detachBoundsListeners()
        val dialogDecor = dialog?.window?.decorView
        val hostDecor = activity?.window?.decorView ?: dialogDecor ?: return
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            updateDialogHeightBounds()
        }
        hostDecor.viewTreeObserver.addOnGlobalLayoutListener(listener)
        boundsObserverTarget = hostDecor
        globalLayoutListener = listener
        if (dialogDecor != null) {
            ViewCompat.setOnApplyWindowInsetsListener(dialogDecor) { _, insets ->
                updateDialogHeightBounds()
                insets
            }
        }
    }

    private fun detachBoundsListeners() {
        val listener = globalLayoutListener
        val target = boundsObserverTarget
        if (listener != null && target != null && target.viewTreeObserver.isAlive) {
            target.viewTreeObserver.removeOnGlobalLayoutListener(listener)
        }
        globalLayoutListener = null
        boundsObserverTarget = null
        dialog?.window?.decorView?.let { ViewCompat.setOnApplyWindowInsetsListener(it, null) }
    }

    private fun updateDialogHeightBounds() {
        val currentBinding = _binding ?: return
        val dialogDecor = dialog?.window?.decorView
        val hostDecor = activity?.window?.decorView ?: dialogDecor ?: return
        val visibleRect = Rect()
        hostDecor.getWindowVisibleDisplayFrame(visibleRect)
        val rectHeight = visibleRect.height()
        val hostInsets = ViewCompat.getRootWindowInsets(hostDecor)
        val dialogInsets = dialogDecor?.let { ViewCompat.getRootWindowInsets(it) }
        val insetHeight = computeInsetHeightPx(hostDecor.height, hostInsets, dialogInsets)
        val availableHeightPx = when {
            rectHeight > 0 && insetHeight > 0 -> minOf(rectHeight, insetHeight)
            rectHeight > 0 -> rectHeight
            else -> insetHeight
        }
        val bgPadding = Rect()
        dialogDecor?.background?.getPadding(bgPadding)
        val verticalInsetsPx = bgPadding.top + bgPadding.bottom
        val maxScrollCapPx = resources.getDimensionPixelSize(R.dimen.dialog_scroll_max_height)
        currentBinding.languagePickerRoot.maxHeightPx = computeLanguagePickerMaxHeightPx(
            visibleHeightPx = availableHeightPx,
            verticalWindowInsetsPx = verticalInsetsPx,
            maxScrollCapPx = maxScrollCapPx,
        )
    }

    private fun computeInsetHeightPx(
        hostHeightPx: Int,
        hostInsets: WindowInsetsCompat?,
        dialogInsets: WindowInsetsCompat?,
    ): Int {
        if (hostHeightPx <= 0 || hostInsets == null) return 0
        val sysBars = hostInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        )
        val hostImeBottom = hostInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val dialogImeBottom = dialogInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        val effectiveBottom = maxOf(sysBars.bottom, hostImeBottom, dialogImeBottom)
        return (hostHeightPx - sysBars.top - effectiveBottom).coerceAtLeast(0)
    }

    companion object {
        const val TAG = "SearchableLanguagePickerDialog"
        const val RESULT_KEY = "language_picker_result"
        const val RESULT_LANGUAGE_CODE = "result_language_code"

        private const val ARG_SELECTED_CODE = "arg_selected_code"
        private const val ARG_REQUEST_KEY = "arg_request_key"

        fun newInstanceForUiLanguage(
            selectedCode: String,
            requestKey: String = RESULT_KEY,
        ): SearchableLanguagePickerDialog = SearchableLanguagePickerDialog().apply {
            arguments = bundleOf(
                ARG_SELECTED_CODE to selectedCode,
                ARG_REQUEST_KEY to requestKey,
            )
        }
    }

    private object LanguageDiffCallback : DiffUtil.ItemCallback<UiLanguageItem>() {
        override fun areItemsTheSame(oldItem: UiLanguageItem, newItem: UiLanguageItem): Boolean =
            oldItem.code == newItem.code

        override fun areContentsTheSame(oldItem: UiLanguageItem, newItem: UiLanguageItem): Boolean =
            oldItem == newItem
    }

    private class LanguageAdapter(
        private val selectedCode: String,
        private val onClick: (UiLanguageItem) -> Unit,
    ) : ListAdapter<UiLanguageItem, LanguageAdapter.LanguageViewHolder>(LanguageDiffCallback) {

        private var allItems: List<UiLanguageItem> = emptyList()
        private var searchKeys: Map<String, List<String>> = emptyMap()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LanguageViewHolder {
            val binding = ItemSearchableLanguageBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
            return LanguageViewHolder(binding, onClick)
        }

        override fun onBindViewHolder(holder: LanguageViewHolder, position: Int) {
            val item = getItem(position)
            holder.bind(item, item.code == selectedCode)
        }

        fun submit(items: List<UiLanguageItem>) {
            allItems = items
            searchKeys = items.associate { item -> item.code to languageSearchKeys(item) }
            submitList(items)
        }

        fun filter(query: String, onFiltered: (isEmpty: Boolean) -> Unit) {
            val normalizedQuery = query.trim().lowercase(Locale.getDefault())
            val filtered = if (normalizedQuery.isEmpty()) {
                allItems
            } else {
                allItems.filter { item ->
                    searchKeys[item.code].orEmpty().any { key -> key.contains(normalizedQuery) }
                }
            }
            submitList(filtered) { onFiltered(filtered.isEmpty()) }
        }

        private class LanguageViewHolder(
            private val binding: ItemSearchableLanguageBinding,
            private val onClick: (UiLanguageItem) -> Unit,
        ) : RecyclerView.ViewHolder(binding.root) {

            fun bind(item: UiLanguageItem, selected: Boolean) {
                val name = item.displayName()
                binding.tvLanguageName.text = if (item.glyph.isBlank()) name else "${item.glyph} $name"
                binding.root.isSelected = selected
                binding.root.isActivated = selected
                binding.ivLanguageSelected.isVisible = selected
                binding.root.contentDescription = if (selected) {
                    "$name, ${binding.root.context.getString(R.string.settings_selected_label)}"
                } else {
                    name
                }
                binding.root.setOnClickListener { onClick(item) }
                binding.root.setOnKeyListener { _, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_UP && keyCode in confirmKeyCodes) {
                        onClick(item)
                        true
                    } else {
                        false
                    }
                }
            }

            private fun UiLanguageItem.displayName(): String =
                if (localizedName.equals(nativeName, ignoreCase = true)) {
                    localizedName
                } else {
                    "$localizedName ($nativeName)"
                }

            companion object {
                private val confirmKeyCodes = setOf(
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_SPACE,
                )
            }
        }
    }
}
