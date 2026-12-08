package com.yinyang.browser.data

import java.net.URLEncoder

data class SearchEngine(val id: String, val name: String, val searchUrl: String, val homeUrl: String) {
    fun searchFor(query: String): String =
        searchUrl.replace("%s", URLEncoder.encode(query, "UTF-8"))
}

object SearchEngines {
    val all = listOf(
        SearchEngine("ddg", "DuckDuckGo", "https://duckduckgo.com/?q=%s", "https://duckduckgo.com"),
        SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q=%s", "https://search.brave.com"),
        SearchEngine("startpage", "Startpage", "https://www.startpage.com/do/search?q=%s", "https://www.startpage.com"),
        SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s", "https://www.ecosia.org"),
        SearchEngine("qwant", "Qwant", "https://www.qwant.com/?q=%s", "https://www.qwant.com"),
        SearchEngine("google", "Google", "https://www.google.com/search?q=%s", "https://www.google.com"),
        SearchEngine("bing", "Bing", "https://www.bing.com/search?q=%s", "https://www.bing.com")
    )

    /** Um modelo válido começa com http(s):// e contém %s no lugar do termo buscado. */
    fun isValidTemplate(template: String): Boolean {
        val t = template.trim()
        return (t.startsWith("https://") || t.startsWith("http://")) && t.contains("%s") && t.length > 12
    }

    fun custom(): SearchEngine? {
        val t = Prefs.customSearchUrl.trim()
        if (!isValidTemplate(t)) return null
        val origin = Regex("^(https?://[^/?#]+)").find(t)?.value ?: t
        return SearchEngine("custom", "Personalizado", t, origin)
    }

    /** Lista para as configurações (inclui o personalizado, se configurado). */
    fun options(): List<SearchEngine> = all + listOfNotNull(custom())

    fun current(): SearchEngine {
        if (Prefs.searchEngine == "custom") custom()?.let { return it }
        return all.firstOrNull { it.id == Prefs.searchEngine } ?: all.first()
    }
}
