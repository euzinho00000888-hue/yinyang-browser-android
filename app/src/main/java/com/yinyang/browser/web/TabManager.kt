package com.yinyang.browser.web

import android.app.Activity
import android.os.Bundle
import android.webkit.WebView
import com.yinyang.browser.data.Prefs
import com.yinyang.browser.security.UrlUtils
import com.yinyang.browser.share.ScreenShare
import com.yinyang.browser.share.ScreenShareBridge
import org.json.JSONArray
import org.json.JSONObject

class TabManager(private val activity: Activity, private val host: BrowserHost) {
    val tabs = ArrayList<BrowserTab>()
    var current: BrowserTab? = null
        private set
    private var nextId = 1L

    fun create(url: String? = null, isPrivate: Boolean = false): BrowserTab {
        val wv = WebViewFactory.create(activity, isPrivate)
        return register(wv, isPrivate, url)
    }

    /** Aba criada pelo próprio WebView (window.open com gesto do usuário). */
    fun createFor(parent: BrowserTab): BrowserTab {
        val wv = WebViewFactory.create(activity, parent.isPrivate)
        return register(wv, parent.isPrivate, null)
    }

    private fun register(wv: WebView, isPrivate: Boolean, url: String?): BrowserTab {
        val tab = BrowserTab(nextId++, wv, isPrivate)
        wv.webViewClient = YYWebViewClient(tab, host)
        wv.webChromeClient = YYChromeClient(tab, host)
        wv.setDownloadListener { u, ua, cd, mime, _ -> host.onDownload(tab, u, ua, cd, mime) }
        ScreenShareBridge.install(wv, tab, host)
        tabs.add(tab)
        if (!url.isNullOrEmpty()) load(tab, url)
        return tab
    }

    fun load(tab: BrowserTab, url: String) {
        tab.url = url
        tab.host = UrlUtils.host(url).orEmpty()
        com.yinyang.browser.security.SitePolicy.applyJs(tab, tab.host)
        val headers = HashMap<String, String>()
        if (Prefs.sendDnt) { headers["DNT"] = "1"; headers["Sec-GPC"] = "1" }
        tab.webView.loadUrl(url, headers)
    }

    fun select(tab: BrowserTab) {
        current = tab
        tabs.forEach { t -> t.webView.visibility = if (t === tab) android.view.View.VISIBLE else android.view.View.GONE }
        if (tab.webView.visibility == android.view.View.VISIBLE) tab.webView.onResume()
        // A aba que está compartilhando a tela não pode ser pausada, senão a chamada trava.
        tabs.filter { it !== tab && it.id != ScreenShare.tabId }.forEach { it.webView.onPause() }
    }

    /** Fecha a aba. Retorna a aba que deve ficar ativa (ou null se não restou nenhuma). */
    fun close(tab: BrowserTab): BrowserTab? {
        val index = tabs.indexOf(tab)
        if (index < 0) return current
        if (ScreenShare.tabId == tab.id) ScreenShare.stop(false)
        tabs.removeAt(index)
        (tab.webView.parent as? android.view.ViewGroup)?.removeView(tab.webView)
        tab.webView.stopLoading()
        tab.webView.destroy()
        if (tab.isPrivate && tabs.none { it.isPrivate }) {
            if (WebViewFactory.privateProfileSupported()) {
                try {
                    androidx.webkit.ProfileStore.getInstance().deleteProfile(WebViewFactory.PRIVATE_PROFILE)
                } catch (_: Exception) { }
            }
        }
        if (current === tab) {
            current = if (tabs.isEmpty()) null else tabs[minOf(index, tabs.size - 1)]
        }
        return current
    }

    fun privateCount() = tabs.count { it.isPrivate }

    fun saveState() {
        if (!Prefs.restoreTabs) { Prefs.putString(Prefs.SAVED_TABS, null); return }
        val arr = JSONArray()
        tabs.filter { !it.isPrivate && it.url.isNotEmpty() }.forEach { arr.put(it.url) }
        val cur = current
        val obj = JSONObject().put("urls", arr).put("active", if (cur != null && !cur.isPrivate) cur.url else "")
        Prefs.putString(Prefs.SAVED_TABS, obj.toString())
    }

    fun restoreSaved(): Pair<List<String>, String>? {
        val raw = Prefs.getString(Prefs.SAVED_TABS) ?: return null
        return try {
            val o = JSONObject(raw)
            val a = o.getJSONArray("urls")
            val urls = (0 until a.length()).map { a.getString(it) }
            if (urls.isEmpty()) null else Pair(urls, o.optString("active"))
        } catch (_: Exception) { null }
    }

    fun destroyAll() {
        tabs.toList().forEach { it.webView.destroy() }
        tabs.clear()
    }
}
