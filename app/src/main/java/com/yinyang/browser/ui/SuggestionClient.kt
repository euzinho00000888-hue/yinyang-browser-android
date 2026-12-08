package com.yinyang.browser.ui

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Sugestões de busca do DuckDuckGo (formato OpenSearch). Nunca usado em abas privadas. */
object SuggestionClient {
    fun fetch(query: String): List<String> {
        if (query.isBlank()) return emptyList()
        return try {
            val url = URL("https://duckduckgo.com/ac/?type=list&q=" + URLEncoder.encode(query, "UTF-8"))
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            conn.setRequestProperty("User-Agent", "YinYangBrowser")
            conn.inputStream.bufferedReader().use { r ->
                val arr = JSONArray(r.readText())
                val list = arr.getJSONArray(1)
                (0 until minOf(list.length(), 6)).map { list.getString(it) }
            }
        } catch (_: Exception) { emptyList() }
    }
}
