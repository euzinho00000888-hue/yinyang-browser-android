package com.yinyang.browser.security

import com.yinyang.browser.data.Prefs
import com.yinyang.browser.web.BrowserTab

/** Regras por site: no modo paranoico o JavaScript só roda nos sites que você liberar. */
object SitePolicy {
    fun jsAllowed(host: String?): Boolean {
        if (!Prefs.jsEnabled) return false
        if (!Prefs.paranoid) return true
        val h = host?.removePrefix("www.")?.lowercase() ?: return false
        return Prefs.getStringSet(Prefs.JS_ALLOW).contains(h)
    }

    fun setJsAllowed(host: String, allowed: Boolean) {
        val key = host.removePrefix("www.").lowercase()
        val set = Prefs.getStringSet(Prefs.JS_ALLOW).toMutableSet()
        if (allowed) set.add(key) else set.remove(key)
        Prefs.putStringSet(Prefs.JS_ALLOW, set)
    }

    /** Ajusta o JavaScript da aba conforme o site que vai ser carregado. */
    fun applyJs(tab: BrowserTab, host: String?) {
        val allowed = jsAllowed(host)
        if (tab.webView.settings.javaScriptEnabled != allowed) tab.webView.settings.javaScriptEnabled = allowed
    }

    /** Impede que a página descubra seu IP real por WebRTC. */
    const val WEBRTC_BLOCK =
        "(function(){try{['RTCPeerConnection','webkitRTCPeerConnection','RTCDataChannel','RTCSessionDescription']" +
        ".forEach(function(n){Object.defineProperty(window,n,{value:undefined,configurable:true});});}catch(e){}})();"

    /** Terceiro = outro "site" que não o da página atual (usado no modo paranoico). */
    fun isThirdParty(pageHost: String?, requestHost: String?): Boolean {
        if (pageHost.isNullOrEmpty() || requestHost.isNullOrEmpty()) return false
        return UrlUtils.siteOf(pageHost) != UrlUtils.siteOf(requestHost)
    }
}
