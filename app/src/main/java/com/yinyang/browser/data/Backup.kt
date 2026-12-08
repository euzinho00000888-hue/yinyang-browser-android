package com.yinyang.browser.data

import android.text.Html
import com.yinyang.browser.ext.ExtensionManager
import org.json.JSONArray
import org.json.JSONObject

/** Exportação e importação de favoritos (JSON e HTML padrão), configurações e extensões criadas por você. */
object Backup {
    private const val FORMAT = 1

    // Chaves de configuração incluídas no backup. O bloqueio por biometria fica de fora de propósito.
    private val KEYS = listOf(
        Prefs.THEME, Prefs.SEARCH_ENGINE, Prefs.CUSTOM_SEARCH, Prefs.SUGGESTIONS, Prefs.ADBLOCK, Prefs.COSMETIC,
        Prefs.BLOCK_POPUPS, Prefs.HTTPS_ONLY, Prefs.BLOCK_3P_COOKIES, Prefs.STRIP_PARAMS, Prefs.SEND_DNT,
        Prefs.JS_ENABLED, Prefs.DESKTOP, Prefs.TEXT_ZOOM, Prefs.CLEAR_ON_EXIT, Prefs.BREAK_REMINDER,
        Prefs.SHOW_QUOTE, Prefs.RESTORE_TABS, Prefs.USER_BLOCKLIST, Prefs.ALLOWLIST, Prefs.EXT_ENABLED,
        Prefs.EXT_DISABLED, Prefs.PARANOID, Prefs.SCREEN_SHARE, Prefs.JS_ALLOW, Prefs.PANIC_SHAKE, Prefs.PANIC_EXIT
    )

    data class ImportResult(val settings: Int, val bookmarks: Int, val extensions: Int)

    fun exportJson(): String {
        val root = JSONObject().put("app", "yinyang-browser").put("format", FORMAT)
            .put("created", System.currentTimeMillis())
        val settings = JSONObject()
        val all = Prefs.raw.all
        for (key in KEYS) {
            val v = all[key] ?: continue
            val o = JSONObject()
            when (v) {
                is Boolean -> o.put("t", "b").put("v", v)
                is Int -> o.put("t", "i").put("v", v)
                is Long -> o.put("t", "l").put("v", v)
                is Float -> o.put("t", "f").put("v", v.toDouble())
                is String -> o.put("t", "s").put("v", v)
                is Set<*> -> o.put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                else -> continue
            }
            settings.put(key, o)
        }
        root.put("settings", settings)
        val marks = JSONArray()
        Library.bookmarks.all().forEach { marks.put(JSONObject().put("t", it.title).put("u", it.url).put("d", it.time)) }
        root.put("bookmarks", marks)
        root.put("extensions", ExtensionManager.exportUserExtensions())
        return root.toString(2)
    }

    fun importJson(text: String): ImportResult {
        val root = JSONObject(text)
        require(root.optString("app") == "yinyang-browser") { "Este arquivo não é um backup do Yin&Yang" }
        var settingsCount = 0
        val ed = Prefs.raw.edit()
        root.optJSONObject("settings")?.let { st ->
            for (key in KEYS) {
                val o = st.optJSONObject(key) ?: continue
                try {
                    when (o.getString("t")) {
                        "b" -> ed.putBoolean(key, o.getBoolean("v"))
                        "i" -> ed.putInt(key, o.getInt("v"))
                        "l" -> ed.putLong(key, o.getLong("v"))
                        "f" -> ed.putFloat(key, o.getDouble("v").toFloat())
                        "s" -> {
                            val v = o.getString("v")
                            if (key == Prefs.CUSTOM_SEARCH && v.isNotEmpty() && !SearchEngines.isValidTemplate(v)) continue
                            ed.putString(key, v)
                        }
                        "ss" -> {
                            val a = o.getJSONArray("v")
                            ed.putStringSet(key, (0 until a.length()).map { a.getString(it) }.toSet())
                        }
                        else -> continue
                    }
                    settingsCount++
                } catch (_: Exception) { }
            }
        }
        ed.apply()
        val sites = ArrayList<Site>()
        root.optJSONArray("bookmarks")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val url = o.optString("u")
                if (url.startsWith("http://") || url.startsWith("https://")) sites.add(Site(o.optString("t"), url, o.optLong("d")))
            }
        }
        val marks = Library.bookmarks.addAll(sites)
        val exts = root.optJSONArray("extensions")?.let { ExtensionManager.importUserExtensions(it) } ?: 0
        return ImportResult(settingsCount, marks, exts)
    }

    // ---------- Favoritos em HTML (formato aceito por Chrome, Firefox, Edge...) ----------
    fun exportBookmarksHtml(): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        sb.append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        sb.append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        for (s in Library.bookmarks.all()) {
            val title = Html.escapeHtml(s.title.ifBlank { s.url })
            sb.append("    <DT><A HREF=\"").append(Html.escapeHtml(s.url)).append("\" ADD_DATE=\"")
                .append(s.time / 1000).append("\">").append(title).append("</A>\n")
        }
        sb.append("</DL><p>\n")
        return sb.toString()
    }

    private val LINK = Regex("<A\\s+([^>]*?)>(.*?)</A>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val HREF = Regex("HREF\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val ADD = Regex("ADD_DATE\\s*=\\s*\"(\\d+)\"", RegexOption.IGNORE_CASE)

    fun importBookmarksHtml(text: String): Int {
        val sites = ArrayList<Site>()
        for (m in LINK.findAll(text)) {
            val attrs = m.groupValues[1]
            val url = HREF.find(attrs)?.groupValues?.get(1)?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString() } ?: continue
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            val title = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY).toString().trim()
            val time = ADD.find(attrs)?.groupValues?.get(1)?.toLongOrNull()?.times(1000) ?: System.currentTimeMillis()
            sites.add(Site(title, url, time))
        }
        return Library.bookmarks.addAll(sites)
    }
}
