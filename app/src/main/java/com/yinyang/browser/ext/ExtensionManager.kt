package com.yinyang.browser.ext

import android.content.Context
import android.net.Uri
import com.yinyang.browser.data.Prefs
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Sistema de extensões do Yin&Yang. WebView não roda extensões do Chrome, então usamos pacotes
 * próprios (manifest.json + content.js/content.css, ou .zip/.yyext) e userscripts (.user.js).
 */
object ExtensionManager {
    private const val MAX_FILE = 1_000_000
    private lateinit var appContext: Context
    private var cache: List<Extension>? = null

    fun init(context: Context) { appContext = context.applicationContext }

    private val userDir: File get() = File(appContext.filesDir, "extensions").apply { mkdirs() }

    @Synchronized fun all(): List<Extension> {
        cache?.let { return it }
        val list = ArrayList<Extension>()
        try {
            appContext.assets.list("extensions")?.sorted()?.forEach { dir ->
                readAsset(dir)?.let { list.add(it) }
            }
        } catch (_: Exception) { }
        userDir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }?.forEach { dir ->
            readDir(dir)?.let { list.add(it) }
        }
        cache = list
        return list
    }

    private fun readAsset(dir: String): Extension? = try {
        val base = "extensions/$dir"
        val manifest = JSONObject(appContext.assets.open("$base/manifest.json").bufferedReader().readText())
        fun file(name: String) = if (name.isEmpty()) "" else try {
            appContext.assets.open("$base/$name").bufferedReader().readText()
        } catch (_: Exception) { "" }
        build(manifest, file(manifest.optString("css")), file(manifest.optString("js")), true, false)
    } catch (_: Exception) { null }

    private fun readDir(dir: File): Extension? = try {
        val manifest = JSONObject(File(dir, "manifest.json").readText())
        fun file(name: String) = if (name.isEmpty()) "" else File(dir, File(name).name).takeIf { it.exists() }?.readText().orEmpty()
        build(manifest, file(manifest.optString("css")), file(manifest.optString("js")), false, manifest.optBoolean("user_script"))
    } catch (_: Exception) { null }

    private fun build(m: JSONObject, css: String, js: String, builtIn: Boolean, userScript: Boolean): Extension {
        fun list(key: String): List<String> {
            val a = m.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).map { a.getString(it) }
        }
        return Extension(
            id = m.getString("id"),
            name = m.optString("name", m.getString("id")),
            description = m.optString("description"),
            version = m.optString("version", "1.0"),
            author = m.optString("author", "—"),
            matches = list("matches").ifEmpty { listOf("<all_urls>") },
            excludes = list("excludes"),
            runAt = m.optString("run_at", Extension.DOCUMENT_END),
            css = css, js = js, builtIn = builtIn,
            defaultEnabled = m.optBoolean("default_enabled", false),
            userScript = userScript
        )
    }

    // ---------- Ativação ----------
    fun isEnabled(ext: Extension): Boolean {
        if (Prefs.getStringSet(Prefs.EXT_ENABLED).contains(ext.id)) return true
        if (Prefs.getStringSet(Prefs.EXT_DISABLED).contains(ext.id)) return false
        return ext.defaultEnabled
    }

    fun setEnabled(ext: Extension, enabled: Boolean) {
        val on = Prefs.getStringSet(Prefs.EXT_ENABLED).toMutableSet()
        val off = Prefs.getStringSet(Prefs.EXT_DISABLED).toMutableSet()
        if (enabled) { on.add(ext.id); off.remove(ext.id) } else { off.add(ext.id); on.remove(ext.id) }
        Prefs.putStringSet(Prefs.EXT_ENABLED, on)
        Prefs.putStringSet(Prefs.EXT_DISABLED, off)
    }

    // ---------- Correspondência de URLs ----------
    fun matchesUrl(pattern: String, url: String): Boolean {
        if (pattern == "<all_urls>") return url.startsWith("http://") || url.startsWith("https://")
        val quoted = Regex.escape(pattern).replace("*", "\\E.*\\Q")
        var regex = quoted
        // "*://*.exemplo.com/*" deve casar também exemplo.com
        regex = regex.replace("://\\E.*\\Q.", "://\\E(.*\\.)?\\Q")
        return try { Regex("^$regex$", RegexOption.IGNORE_CASE).matches(url) } catch (_: Exception) { false }
    }

    fun appliesTo(ext: Extension, url: String): Boolean =
        ext.matches.any { matchesUrl(it, url) } && ext.excludes.none { matchesUrl(it, url) }

    /** Scripts prontos para evaluateJavascript, para a URL e o momento de execução. */
    fun scriptsFor(url: String, runAt: String): List<String> {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return emptyList()
        return all().filter { it.runAt == runAt && isEnabled(it) && appliesTo(it, url) }.map { buildInjection(it) }
    }

    fun activeFor(url: String): List<Extension> =
        all().filter { isEnabled(it) && appliesTo(it, url) }

    fun buildInjection(ext: Extension): String {
        val guard = "__yy_ext_" + ext.id.replace(Regex("[^A-Za-z0-9_]"), "_")
        val sb = StringBuilder()
        sb.append("(function(){if(window.").append(guard).append(")return;window.").append(guard).append("=1;try{")
        if (ext.css.isNotBlank()) {
            sb.append("var s=document.createElement('style');s.setAttribute('data-yy-ext',")
                .append(JSONObject.quote(ext.id)).append(");s.textContent=")
                .append(JSONObject.quote(ext.css))
                .append(";(document.head||document.documentElement).appendChild(s);")
        }
        if (ext.js.isNotBlank()) sb.append("\n").append(ext.js).append("\n")
        sb.append("}catch(e){console.warn('[Yin&Yang ext ").append(ext.id).append("]',e);}})();")
        return sb.toString()
    }

    // ---------- Instalação / remoção ----------
    private fun sanitizeId(id: String) = id.lowercase().replace(Regex("[^a-z0-9._-]"), "-").take(60).ifEmpty { "ext" }

    private fun write(dir: File, manifest: JSONObject, css: String, js: String) {
        dir.mkdirs()
        if (css.isNotEmpty()) { File(dir, "content.css").writeText(css); manifest.put("css", "content.css") }
        if (js.isNotEmpty()) { File(dir, "content.js").writeText(js); manifest.put("js", "content.js") }
        File(dir, "manifest.json").writeText(manifest.toString(2))
        invalidate()
    }

    @Synchronized fun invalidate() { cache = null }

    fun installUserScript(text: String, fallbackName: String): Extension {
        val ext = UserScriptParser.parse(text.take(MAX_FILE), fallbackName)
        val m = JSONObject()
            .put("id", ext.id).put("name", ext.name).put("description", ext.description)
            .put("version", ext.version).put("author", ext.author)
            .put("matches", JSONArray(ext.matches)).put("excludes", JSONArray(ext.excludes))
            .put("run_at", ext.runAt).put("user_script", true).put("default_enabled", true)
        write(File(userDir, sanitizeId(ext.id)), m, "", ext.js)
        return ext
    }

    fun installFromFields(name: String, matches: String, css: String, js: String): Extension {
        val id = "custom-" + sanitizeId(name) + "-" + System.currentTimeMillis().toString(16)
        val patterns = matches.split('\n', ',', ' ').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("<all_urls>") }
        val m = JSONObject()
            .put("id", id).put("name", name.ifBlank { "Minha extensão" })
            .put("description", "Extensão criada no próprio navegador").put("version", "1.0").put("author", "Você")
            .put("matches", JSONArray(patterns)).put("run_at", Extension.DOCUMENT_END).put("default_enabled", true)
        write(File(userDir, id), m, css.take(MAX_FILE), js.take(MAX_FILE))
        return all().first { it.id == id }
    }

    /** Instala um pacote .zip/.yyext (manifest.json + arquivos de conteúdo). */
    fun installFromZip(uri: Uri): Extension {
        val files = HashMap<String, ByteArray>()
        appContext.contentResolver.openInputStream(uri)!!.use { input ->
            ZipInputStream(input).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (++count > 20) throw IllegalArgumentException("Pacote com arquivos demais")
                    val name = File(entry.name).name // evita path traversal
                    if (!(name.endsWith(".json") || name.endsWith(".js") || name.endsWith(".css"))) continue
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_FILE) throw IllegalArgumentException("Arquivo grande demais: $name")
                        out.write(buf, 0, n)
                    }
                    files[name] = out.toByteArray()
                }
            }
        }
        val manifestBytes = files["manifest.json"] ?: throw IllegalArgumentException("manifest.json não encontrado")
        val manifest = JSONObject(String(manifestBytes))
        val id = sanitizeId(manifest.getString("id"))
        manifest.put("id", id)
        manifest.put("default_enabled", true)
        val css = files[File(manifest.optString("css")).name]?.let { String(it) }.orEmpty()
        val js = files[File(manifest.optString("js")).name]?.let { String(it) }.orEmpty()
        write(File(userDir, id), manifest, css, js)
        return all().first { it.id == id }
    }

    /** Extensões criadas/importadas por você, em formato de backup (manifest + css + js). */
    fun exportUserExtensions(): JSONArray {
        val arr = JSONArray()
        userDir.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            try {
                val manifest = File(dir, "manifest.json").readText()
                val css = File(dir, "content.css").takeIf { it.exists() }?.readText().orEmpty()
                val js = File(dir, "content.js").takeIf { it.exists() }?.readText().orEmpty()
                arr.put(JSONObject().put("manifest", manifest).put("css", css).put("js", js))
            } catch (_: Exception) { }
        }
        return arr
    }

    fun importUserExtensions(arr: JSONArray): Int {
        var count = 0
        for (i in 0 until arr.length()) {
            try {
                val o = arr.getJSONObject(i)
                val manifest = JSONObject(o.getString("manifest"))
                val id = sanitizeId(manifest.getString("id"))
                manifest.put("id", id)
                write(File(userDir, id), manifest, o.optString("css").take(MAX_FILE), o.optString("js").take(MAX_FILE))
                count++
            } catch (_: Exception) { }
        }
        return count
    }

    fun remove(ext: Extension) {
        if (ext.builtIn) return
        userDir.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            val id = try { JSONObject(File(dir, "manifest.json").readText()).optString("id") } catch (_: Exception) { "" }
            if (id == ext.id) dir.deleteRecursively()
        }
        invalidate()
    }
}
