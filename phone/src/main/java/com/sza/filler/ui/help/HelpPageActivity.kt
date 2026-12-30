package com.sza.filler.ui.help

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.util.AndroidRuntimeException
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.MaterialColors
import com.sza.filler.R
import com.sza.filler.core.logging.AppLog
import com.sza.filler.core.ui.BaseActivity
import com.sza.filler.databinding.ActivityHelpPageBinding
import com.sza.filler.ui.common.input.InputHelpDialogFragment
import com.sza.filler.ui.common.input.UiSurface
import com.sza.filler.utils.HelpPageBodyLoader
import com.sza.filler.utils.getStatusBarHeightSafe
import com.sza.filler.utils.matchStatusBarIconsToHeader
import kotlinx.coroutines.launch

// Ported from FastMediaSorter (ui/common/help/HelpPageActivity.kt, S4288, FMSAND-6094; FILLER-0087, FILLER-0273).
// Deliberate differences:
// - extends Filler's BaseActivity without Hilt;
// - external links go through HelpExternalLinkHelper (zero INTERNET permission) with destination URL shown (FILLER-0268);
// - loads via HelpPageBodyLoader for anchor `#fragment` card auto-expansion in both LTR and RTL (FILLER-0268);
// - uses AppLog instead of Timber.
// - preserves titleRow's declared XML top and bottom padding across window-inset dispatches (FILLER-0274).

/**
 * Offline help page viewer (`CONTEXT-HELP` rule 12): loads a bundled `assets/help/<lang>/<page>.html`
 * page into a dynamically created hardened `WebView` (`javaScriptEnabled = false`, `blockNetworkLoads = true`,
 * `allowFileAccess = false`, `allowContentAccess = false`), supports RTL body mirroring,
 * provides a keyboard/TV/mouse shortcut sheet button, and confirms before opening browser links.
 * Without a usable WebView provider the screen shows a fallback message and website link (FMSAND-6094).
 */
class HelpPageActivity : BaseActivity<ActivityHelpPageBinding>() {

    private val assetUrl: String by lazy { intent.getStringExtra(EXTRA_ASSET_URL).orEmpty() }
    private val siteUrl: String by lazy { intent.getStringExtra(EXTRA_SITE_URL).orEmpty() }
    private val surface: UiSurface? by lazy {
        intent.getStringExtra(EXTRA_SURFACE)?.let { name -> UiSurface.entries.firstOrNull { it.name == name } }
    }

    // The header mirrors through layoutDirection; the WebView body needs <html dir="rtl"> patched in.
    private val mirrorPageBody: Boolean
        get() = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    // Null when the system WebView provider is disabled, missing or being updated.
    private var helpWebView: WebView? = null
    private var titleRowBaseTopPadding: Int = 0
    private var titleRowBaseBottomPadding: Int = 0

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            val webView = helpWebView
            if (webView?.canGoBack() == true) webView.goBack() else finish()
        }
    }

    override fun getViewBinding(): ActivityHelpPageBinding = ActivityHelpPageBinding.inflate(layoutInflater)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        matchStatusBarIconsToHeader()
        matchNavigationBarIconsToSurface()
    }

    override fun setupViews() {
        titleRowBaseTopPadding = binding.titleRow.paddingTop
        titleRowBaseBottomPadding = binding.titleRow.paddingBottom
        applyEdgeToEdgeInsets()
        setupHeader()
        onBackPressedDispatcher.addCallback(this, backCallback)
        if (!assetUrl.startsWith(HelpTargetResolver.ASSET_ROOT)) {
            AppLog.w(TAG, "Help page: refusing a non-bundled start URL")
            finish()
            return
        }
        val webView = createWebView()
        if (webView == null) {
            showWebViewUnavailable()
            return
        }
        setupWebView(webView)
        loadHelpPage(webView)
    }

    // The provider failure surfaces from the constructor, so the view cannot be declared in the layout.
    private fun createWebView(): WebView? {
        val webView = try {
            WebView(this)
        } catch (error: AndroidRuntimeException) {
            AppLog.w(TAG, "Help page: WebView provider unavailable", error)
            null
        } catch (error: UnsupportedOperationException) {
            AppLog.w(TAG, "Help page: WebView not supported on this device", error)
            null
        }
        webView?.let {
            it.isFocusable = true
            it.nextFocusUpId = binding.backButton.id
            binding.helpWebView.addView(
                it,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        helpWebView = webView
        return webView
    }

    private fun showWebViewUnavailable() {
        setLoadingVisible(false)
        binding.webUnavailableGroup.isVisible = true
        val canOpenSite = siteUrl.isNotBlank()
        binding.btnWebUnavailableOpen.isVisible = canOpenSite
        if (canOpenSite) {
            binding.btnWebUnavailableOpen.setOnClickListener { HelpExternalLinkHelper.confirmAndOpen(this, siteUrl) }
            binding.backButton.nextFocusDownId = binding.btnWebUnavailableOpen.id
            binding.btnKeyboardShortcuts.nextFocusDownId = binding.btnWebUnavailableOpen.id
            binding.btnOpenOnSite.nextFocusDownId = binding.btnWebUnavailableOpen.id
        }
    }

    override fun observeData() = Unit

    override fun getHelpSurfaceId(): String? = null

    override fun getInputHelpSurface(): UiSurface? = surface

    override fun getInitialFocusView(): View =
        helpWebView ?: if (siteUrl.isNotBlank()) binding.btnWebUnavailableOpen else binding.backButton

    override fun getMouseScrollTargetView(): View? = helpWebView

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                onBackPressedDispatcher.onBackPressed()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun setupHeader() {
        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.btnOpenOnSite.isVisible = siteUrl.isNotBlank()
        binding.btnOpenOnSite.setOnClickListener { HelpExternalLinkHelper.confirmAndOpen(this, siteUrl) }
        val shortcutsSurface = surface
        binding.btnKeyboardShortcuts.isVisible = shortcutsSurface != null
        if (shortcutsSurface != null) {
            binding.btnKeyboardShortcuts.setOnClickListener {
                InputHelpDialogFragment.show(supportFragmentManager, shortcutsSurface)
            }
        } else {
            binding.backButton.nextFocusRightId = binding.btnOpenOnSite.id
            binding.btnOpenOnSite.nextFocusLeftId = binding.backButton.id
        }
    }

    private fun setupWebView(webView: WebView) {
        webView.setBackgroundColor(MaterialColors.getColor(webView, com.google.android.material.R.attr.colorSurface))
        webView.settings.apply {
            javaScriptEnabled = false
            blockNetworkLoads = true
            allowContentAccess = false
            allowFileAccess = false
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                setLoadingVisible(true)
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                setLoadingVisible(false)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                setLoadingVisible(false)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) setLoadingVisible(false)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                val external = !url.startsWith(HelpTargetResolver.ASSET_ROOT)
                if (external) HelpExternalLinkHelper.confirmAndOpen(this@HelpPageActivity, url)
                return external
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView, title: String?) {
                val pageTitle = title?.takeUnless { it.isBlank() || it.startsWith(FILE_SCHEME) }
                binding.titleText.text = pageTitle ?: getString(R.string.help_page_title)
            }
        }
    }

    private fun loadHelpPage(webView: WebView) {
        val hasAnchor = HelpPageBodyLoader.anchorFromUrl(assetUrl) != null
        if (!mirrorPageBody && !hasAnchor) {
            webView.loadUrl(assetUrl)
            return
        }
        lifecycleScope.launch {
            val html = HelpPageBodyLoader.load(this@HelpPageActivity, assetUrl, mirrorBody = mirrorPageBody)
            if (isDestroyed) return@launch
            if (html == null) {
                webView.loadUrl(assetUrl)
                return@launch
            }
            webView.loadDataWithBaseURL(assetUrl, html, "text/html", "utf-8", assetUrl)
        }
    }

    private fun setLoadingVisible(visible: Boolean) {
        if (!isDestroyed) binding.loadingProgress.isVisible = visible
    }

    private fun matchNavigationBarIconsToSurface() {
        val surface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.WHITE)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars =
            MaterialColors.isColorLight(surface)
    }

    private fun applyEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            applyWindowInsets(insets)
            insets
        }
        val current = ViewCompat.getRootWindowInsets(binding.root)
        if (current != null) applyWindowInsets(current) else ViewCompat.requestApplyInsets(binding.root)
    }

    private fun applyWindowInsets(insets: WindowInsetsCompat) {
        val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val top = maxOf(insets.getStatusBarHeightSafe(resources), safe.top)
        binding.titleRow.setPadding(
            safe.left,
            titleRowBaseTopPadding + top,
            safe.right,
            titleRowBaseBottomPadding,
        )
        binding.webContainer.setPadding(safe.left, 0, safe.right, safe.bottom)
    }

    override fun onDestroy() {
        // BaseActivity.onDestroy nulls the binding, so detach and destroy the WebView first.
        helpWebView?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        helpWebView = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "HelpPageActivity"
        private const val EXTRA_ASSET_URL = "help_asset_url"
        private const val EXTRA_SITE_URL = "help_site_url"
        private const val EXTRA_SURFACE = "help_surface"
        private const val FILE_SCHEME = "file:"

        fun intent(context: Context, assetUrl: String, siteUrl: String, surfaceName: String?): Intent =
            Intent(context, HelpPageActivity::class.java)
                .putExtra(EXTRA_ASSET_URL, assetUrl)
                .putExtra(EXTRA_SITE_URL, siteUrl)
                .putExtra(EXTRA_SURFACE, surfaceName)
    }
}
