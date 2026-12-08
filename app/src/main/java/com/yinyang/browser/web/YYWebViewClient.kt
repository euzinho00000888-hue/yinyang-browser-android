package com.yinyang.browser.web

import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.yinyang.browser.data.Library
import com.yinyang.browser.data.Prefs
import com.yinyang.browser.data.Site
import com.yinyang.browser.ext.Extension
import com.yinyang.browser.ext.ExtensionManager
import com.yinyang.browser.security.AdBlocker
import com.yinyang.browser.security.SitePolicy
import com.yinyang.browser.share.ScreenShare
import com.yinyang.browser.share.ScreenShareBridge
import com.yinyang.browser.security.UrlUtils

class YYWebViewClient(private val tab: BrowserTab, private val host: BrowserHost) : WebViewClient() {

    private val privacyScript =
        "(function(){try{Object.defineProperty(navigator,'doNotTrack',{get:function(){return '1'}});" +
        "Object.defineProperty(navigator,'globalPrivacyControl',{get:function(){return true}});}catch(e){}})();"

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url
        val scheme = uri.scheme?.lowercase() ?: return true
        when (scheme) {
            "http", "https" -> {
                var url = uri.toString()
                if (request.isForMainFrame) {
                    SitePolicy.applyJs(tab, uri.host)
                    if (Prefs.stripParams) {
                        val clean = UrlUtils.stripTracking(url)
                        if (clean != url) { view.loadUrl(clean); return true }
                    }
                    val h = uri.host?.lowercase().orEmpty()
                    if (scheme == "http" && Prefs.httpsOnly && h !in tab.httpAllowed && !isLocal(h)) {
                        tab.upgradedFrom = url
                        url = UrlUtils.upgradeToHttps(url)
                        view.loadUrl(url)
                        return true
                    }
                }
                return false
            }
            "yinyang", "browser" -> { handleInternal(view, uri); return true }
            "mailto", "tel", "sms", "geo" -> { host.openExternal(uri); return true }
            else -> { host.toast("Yang bloqueou um link para outro app (${scheme}:)"); return true }
        }
    }

    private fun isLocal(h: String) = h == "localhost" || h.startsWith("192.168.") || h.startsWith("10.") || h == "127.0.0.1"

    private fun handleInternal(view: WebView, uri: Uri) {
        when (uri.host) {
            "foruns", "forums" -> view.loadUrl(InternalPages.FORUM_URL)
            "home" -> { tab.url = ""; view.loadUrl("about:blank"); host.onTabUpdated(tab) }
            "allow-http" -> uri.getQueryParameter("u")?.let { u ->
                UrlUtils.host(u)?.let { tab.httpAllowed.add(it) }
                view.loadUrl(u)
            }
            "proceed-ssl" -> uri.getQueryParameter("u")?.let { u ->
                UrlUtils.host(u)?.let { tab.sslBypass.add(it) }
                view.loadUrl(u)
            }
        }
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        InternalPages.intercept(view.context, request.url)?.let { return it }
        if (request.isForMainFrame) return null
        if (tab.host == InternalPages.HOST) return null
        val reqHost = request.url.host
        val pageHost = tab.host
        if (AdBlocker.isSiteAllowed(pageHost)) return null
        if (Prefs.paranoid && SitePolicy.isThirdParty(pageHost, reqHost)) {
            tab.blocked.incrementAndGet()
            AdBlocker.blockedTotal.incrementAndGet()
            return AdBlocker.emptyResponse()
        }
        if (!Prefs.adBlock) return null
        if (reqHost != null && reqHost != pageHost && AdBlocker.isBlockedHost(reqHost)) {
            tab.blocked.incrementAndGet()
            AdBlocker.blockedTotal.incrementAndGet()
            return AdBlocker.emptyResponse()
        }
        AdBlocker.allowedTotal.incrementAndGet()
        return null
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        val old = tab.host
        tab.url = if (url == "about:blank") "" else url
        tab.host = UrlUtils.host(url).orEmpty()
        tab.loading = true
        tab.quickStyles.clear()
        // Outra página na mesma aba: o stream antigo morreu, então a captura também para.
        if (ScreenShare.active && ScreenShare.tabId == tab.id) ScreenShare.stop(false)
        tab.favicon = favicon ?: tab.favicon
        if (tab.host != old) { tab.blocked.set(0); tab.popupsBlocked = 0 }
        host.onTabUpdated(tab)
        if (url.startsWith("http")) {
            SitePolicy.applyJs(tab, tab.host)
            if (Prefs.paranoid) view.evaluateJavascript(SitePolicy.WEBRTC_BLOCK, null)
            if (Prefs.screenShare && !ScreenShareBridge.hasDocumentStartScript()) {
                view.evaluateJavascript(ScreenShareBridge.script(view.context), null)
            }
            if (Prefs.sendDnt) view.evaluateJavascript(privacyScript, null)
            ExtensionManager.scriptsFor(url, Extension.DOCUMENT_START).forEach { view.evaluateJavascript(it, null) }
        }
    }

    override fun onPageFinished(view: WebView, url: String) {
        tab.loading = false
        tab.title = view.title.orEmpty()
        if (url.startsWith("http")) {
            if (InternalPages.isForum(url)) { host.onTabUpdated(tab); return }
            if (Prefs.adBlock && Prefs.cosmetic && !AdBlocker.isSiteAllowed(tab.host)) {
                view.evaluateJavascript(AdBlocker.cosmeticScript(), null)
            }
            ExtensionManager.scriptsFor(url, Extension.DOCUMENT_START).forEach { view.evaluateJavascript(it, null) }
            ExtensionManager.scriptsFor(url, Extension.DOCUMENT_END).forEach { view.evaluateJavascript(it, null) }
            if (!tab.isPrivate && !url.startsWith("data:")) {
                Library.history.add(Site(tab.title.ifBlank { UrlUtils.displayHost(url) }, url, System.currentTimeMillis()))
            }
        }
        host.onTabUpdated(tab)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
        if (!url.startsWith("data:") && url != "about:blank") {
            tab.url = url
            tab.host = UrlUtils.host(url).orEmpty()
        }
        host.onTabUpdated(tab)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (!request.isForMainFrame) return
        val failing = request.url.toString()
        val upgraded = tab.upgradedFrom
        val html = if (upgraded != null && UrlUtils.host(upgraded) == request.url.host && UrlUtils.isHttps(failing)) {
            tab.upgradedFrom = null
            ErrorPages.httpFallback(upgraded, request.url.host.orEmpty())
        } else {
            val desc = if (Build.VERSION.SDK_INT >= 23) error.description.toString() else "Erro de rede"
            ErrorPages.network(failing, desc)
        }
        view.loadDataWithBaseURL(failing, html, "text/html", "utf-8", failing)
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        val errHost = UrlUtils.host(error.url).orEmpty()
        if (errHost in tab.sslBypass) { handler.proceed(); return }
        handler.cancel()
        if (errHost == tab.host || tab.host.isEmpty()) {
            val reason = when (error.primaryError) {
                SslError.SSL_EXPIRED -> "expirado"
                SslError.SSL_IDMISMATCH -> "nome não confere"
                SslError.SSL_UNTRUSTED -> "emissor desconhecido"
                SslError.SSL_NOTYETVALID -> "ainda não válido"
                else -> "inválido"
            }
            view.loadDataWithBaseURL(error.url, ErrorPages.ssl(error.url, errHost, reason), "text/html", "utf-8", error.url)
        }
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        host.toast("A aba travou e foi fechada para proteger o navegador.")
        host.closeTab(tab)
        return true
    }
}
