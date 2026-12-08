package com.yinyang.browser.security

import android.net.Uri
import com.yinyang.browser.data.SearchEngines
import com.yinyang.browser.web.InternalPages

object UrlUtils {
    private val TRACKING_PARAMS = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
        "fbclid", "gclid", "dclid", "msclkid", "mc_eid", "igshid", "yclid",
        "_hsenc", "_hsmi", "mkt_tok", "ref_src", "twclid"
    )
    private val HOST_LIKE = Regex("^([\\w-]+\\.)+[a-zA-Z]{2,}(:\\d+)?([/?#].*)?$")
    private val LOCAL_LIKE = Regex("^(localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?([/?#].*)?$")
    private val BLOCKED_SCHEMES = listOf("javascript:", "data:", "file:", "content:", "intent:", "blob:")

    /** Converte o que foi digitado em uma URL navegável ou numa busca. Retorna null se for bloqueado. */
    fun fromInput(raw: String): String? {
        val input = raw.trim()
        if (input.isEmpty()) return null
        val lower = input.lowercase()
        InternalPages.resolve(input)?.let { return it }
        if (BLOCKED_SCHEMES.any { lower.startsWith(it) }) return null
        if (lower.startsWith("http://") || lower.startsWith("https://")) return input
        if (!input.contains(' ') && (HOST_LIKE.matches(input) || LOCAL_LIKE.matches(input))) {
            return if (LOCAL_LIKE.matches(input)) "http://$input" else "https://$input"
        }
        return SearchEngines.current().searchFor(input)
    }

    fun host(url: String?): String? = try {
        if (url.isNullOrEmpty()) null else Uri.parse(url).host?.lowercase()
    } catch (e: Exception) { null }

    private val SECOND_LEVEL = setOf("co", "com", "org", "net", "gov", "edu", "ac")

    /** Aproximação do "mesmo site": últimos dois rótulos (três em casos como exemplo.co.uk). */
    fun siteOf(host: String?): String {
        val h = host?.lowercase()?.removePrefix("www.") ?: return ""
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val take = if (parts.last().length == 2 && parts[parts.size - 2] in SECOND_LEVEL) 3 else 2
        return parts.takeLast(take).joinToString(".")
    }

    fun isHttps(url: String?) = url?.startsWith("https://", ignoreCase = true) == true
    fun isHttp(url: String?) = url?.startsWith("http://", ignoreCase = true) == true

    fun upgradeToHttps(url: String) = if (isHttp(url)) "https://" + url.substring(7) else url

    /** Remove parâmetros de rastreamento (utm_*, fbclid, gclid...). Devolve a mesma string se nada mudou. */
    fun stripTracking(url: String): String {
        return try {
            val uri = Uri.parse(url)
            if (uri.isOpaque) return url
            val names = uri.queryParameterNames
            if (names.none { it.lowercase() in TRACKING_PARAMS }) return url
            val builder = uri.buildUpon().clearQuery()
            for (name in names) {
                if (name.lowercase() in TRACKING_PARAMS) continue
                for (value in uri.getQueryParameters(name)) builder.appendQueryParameter(name, value)
            }
            builder.build().toString()
        } catch (e: Exception) { url }
    }

    fun displayHost(url: String?): String {
        if (url.isNullOrEmpty()) return ""
        if (InternalPages.isForum(url)) return InternalPages.FORUM_LABEL
        return host(url)?.removePrefix("www.") ?: url
    }

    fun firstLetter(title: String?, url: String?): String {
        val s = (title?.takeIf { it.isNotBlank() } ?: displayHost(url)).trim()
        return if (s.isEmpty()) "☯" else s.substring(0, 1).uppercase()
    }
}
