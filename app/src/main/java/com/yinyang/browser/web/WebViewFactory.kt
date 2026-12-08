package com.yinyang.browser.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.yinyang.browser.R
import com.yinyang.browser.data.Prefs

object WebViewFactory {
    const val PRIVATE_PROFILE = "YangPrivate"

    private var baseUa: String? = null

    private fun baseUserAgent(context: Context): String {
        baseUa?.let { return it }
        val ua = WebSettings.getDefaultUserAgent(context)
            .replace("; wv", "")
            .replace(Regex("Version/\\d+\\.\\d+ "), "")
        baseUa = ua
        return ua
    }

    fun mobileUserAgent(context: Context) = baseUserAgent(context)

    fun desktopUserAgent(context: Context): String {
        val chrome = Regex("Chrome/([\\d.]+)").find(baseUserAgent(context))?.groupValues?.get(1) ?: "120.0.0.0"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome Safari/537.36"
    }

    /** Abas privadas usam um perfil isolado (cookies/armazenamento separados) quando o WebView suporta. */
    fun privateProfileSupported() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    @SuppressLint("SetJavaScriptEnabled")
    fun create(context: Context, isPrivate: Boolean): WebView {
        val wv = WebView(context)
        if (isPrivate && privateProfileSupported()) {
            try { WebViewCompat.setProfile(wv, PRIVATE_PROFILE) } catch (_: Exception) { }
        }
        wv.setBackgroundColor(context.getColor(R.color.yy_background))
        wv.isFocusableInTouchMode = true
        with(wv.settings) {
            javaScriptEnabled = Prefs.jsEnabled && !Prefs.paranoid
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = Prefs.textZoom
            setGeolocationEnabled(!Prefs.paranoid)
            cacheMode = if (isPrivate) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            userAgentString = if (Prefs.desktop) desktopUserAgent(context) else mobileUserAgent(context)
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, !Prefs.block3pCookies)
        return wv
    }

    fun applyDesktop(context: Context, tab: BrowserTab, desktop: Boolean) {
        tab.desktop = desktop
        with(tab.webView.settings) {
            userAgentString = if (desktop) desktopUserAgent(context) else mobileUserAgent(context)
            useWideViewPort = true
            loadWithOverviewMode = desktop
        }
    }
}
