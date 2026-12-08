package com.yinyang.browser.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

data class Site(val title: String, val url: String, val time: Long)

/** Lista persistida em JSON (favoritos e histórico). */
class SiteStore(private val file: File, private val max: Int) {
    private val items = ArrayList<Site>()
    private var loaded = false
    private val io = Executors.newSingleThreadExecutor()

    @Synchronized private fun ensure() {
        if (loaded) return
        loaded = true
        try {
            if (file.exists()) {
                val arr = JSONArray(file.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    items.add(Site(o.optString("t"), o.getString("u"), o.optLong("d")))
                }
            }
        } catch (_: Exception) { }
    }

    @Synchronized fun all(): List<Site> { ensure(); return items.toList() }
    @Synchronized fun contains(url: String): Boolean { ensure(); return items.any { it.url == url } }

    @Synchronized fun add(site: Site) {
        ensure()
        items.removeAll { it.url == site.url }
        items.add(0, site)
        while (items.size > max) items.removeAt(items.size - 1)
        persist()
    }

    /** Adiciona vários de uma vez (importação), sem repetir URLs já existentes. Retorna quantos entraram. */
    @Synchronized fun addAll(sites: List<Site>): Int {
        ensure()
        var added = 0
        val known = items.map { it.url }.toHashSet()
        for (s in sites) {
            if (items.size >= max) break
            if (known.add(s.url)) { items.add(s); added++ }
        }
        if (added > 0) persist()
        return added
    }

    @Synchronized fun remove(url: String) { ensure(); items.removeAll { it.url == url }; persist() }
    @Synchronized fun clear() { ensure(); items.clear(); persist() }

    private fun persist() {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("t", it.title).put("u", it.url).put("d", it.time)) }
        val text = arr.toString()
        io.execute { try { file.writeText(text) } catch (_: Exception) { } }
    }
}

object Library {
    lateinit var bookmarks: SiteStore
    lateinit var history: SiteStore

    fun init(context: Context) {
        bookmarks = SiteStore(File(context.filesDir, "bookmarks.json"), 500)
        history = SiteStore(File(context.filesDir, "history.json"), 1000)
    }
}
