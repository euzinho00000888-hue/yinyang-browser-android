package com.yinyang.browser.security

import android.content.Context
import android.webkit.WebResourceResponse
import com.yinyang.browser.data.Prefs
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Bloqueador de anúncios e rastreadores baseado em lista de hosts (hosts.txt, herdada do G Browser),
 * lista extra embutida, lista pessoal do usuário e filtro cosmético (CSS).
 */
object AdBlocker {
    private val hosts: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile private var userHosts: Set<String> = emptySet()
    @Volatile var loaded = false
        private set

    val blockedTotal = AtomicLong(0)
    val allowedTotal = AtomicLong(0)

    private val EXTRA = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "googletagservices.com", "adservice.google.com", "pagead2.googlesyndication.com",
        "scorecardresearch.com", "hotjar.com", "taboola.com", "outbrain.com", "criteo.com", "criteo.net",
        "adnxs.com", "amazon-adsystem.com", "pubmatic.com", "rubiconproject.com", "openx.net",
        "moatads.com", "quantserve.com", "adsrvr.org", "casalemedia.com", "smartadserver.com",
        "advertising.com", "yieldmo.com", "bidswitch.net", "3lift.com", "sharethrough.com", "ads.yahoo.com",
        "analytics.yahoo.com", "ads-twitter.com", "static.ads-twitter.com", "ads.linkedin.com",
        "px.ads.linkedin.com", "mathtag.com", "bluekai.com", "demdex.net", "everesttech.net", "krxd.net"
    )

    fun load(context: Context) {
        if (loaded) return
        Thread {
            try {
                context.assets.open("hosts.txt").bufferedReader().useLines { lines ->
                    lines.map { it.trim().lowercase() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .forEach { hosts.add(it.split(' ', '\t').last()) }
                }
            } catch (_: Exception) { }
            hosts.addAll(EXTRA)
            reloadUserList()
            blockedTotal.set(Prefs.getLong(Prefs.STAT_BLOCKED))
            allowedTotal.set(Prefs.getLong(Prefs.STAT_ALLOWED))
            loaded = true
        }.start()
    }

    fun reloadUserList() {
        userHosts = Prefs.userBlocklist.split(' ', ',', '\n', ';')
            .map { it.trim().lowercase().removePrefix("*.") }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun persistStats() {
        Prefs.putLong(Prefs.STAT_BLOCKED, blockedTotal.get())
        Prefs.putLong(Prefs.STAT_ALLOWED, allowedTotal.get())
    }

    fun resetStats() {
        blockedTotal.set(0); allowedTotal.set(0); persistStats()
    }

    /** Verifica o host e todos os domínios-pai (a.b.c.com -> b.c.com -> c.com). */
    fun isBlockedHost(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        var h = host.lowercase()
        while (true) {
            if (hosts.contains(h) || userHosts.contains(h)) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            val rest = h.substring(dot + 1)
            if (!rest.contains('.')) return false
            h = rest
        }
    }

    fun isSiteAllowed(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        val allow = Prefs.getStringSet(Prefs.ALLOWLIST)
        return allow.contains(host.removePrefix("www."))
    }

    fun setSiteAllowed(host: String, allowed: Boolean) {
        val key = host.removePrefix("www.")
        val set = Prefs.getStringSet(Prefs.ALLOWLIST).toMutableSet()
        if (allowed) set.add(key) else set.remove(key)
        Prefs.putStringSet(Prefs.ALLOWLIST, set)
    }

    fun emptyResponse() = WebResourceResponse(
        "text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0))
    )

    private const val COSMETIC_CSS =
        "ins.adsbygoogle,.adsbygoogle,[id^='google_ads_iframe'],[id^='div-gpt-ad'],[data-ad-slot]," +
        "iframe[src*='doubleclick.net'],iframe[src*='googlesyndication'],.ad-banner,.ad-slot," +
        ".advertisement,.sponsored-ad,[aria-label='Advertisement'],[aria-label='Publicidade']," +
        ".taboola,#taboola-below-article,.OUTBRAIN,.ob-widget,.trc_related_container" +
        "{display:none!important;visibility:hidden!important;height:0!important}"

    /** Script que injeta o CSS cosmético (esconde espaços vazios deixados pelos anúncios). */
    fun cosmeticScript(): String =
        "(function(){if(window.__yyCosmetic)return;window.__yyCosmetic=1;" +
        "var s=document.createElement('style');s.setAttribute('data-yy','cosmetic');" +
        "s.textContent=\"" + COSMETIC_CSS.replace("\"", "\\\"") + "\";" +
        "(document.head||document.documentElement).appendChild(s);})();"
}
