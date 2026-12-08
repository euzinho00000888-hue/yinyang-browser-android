package com.yinyang.browser.ext

/** Lê o cabeçalho ==UserScript== (estilo Greasemonkey/Tampermonkey). */
object UserScriptParser {
    fun parse(text: String, fallbackName: String): Extension {
        val meta = HashMap<String, MutableList<String>>()
        var inside = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("// ==UserScript==")) { inside = true; continue }
            if (line.startsWith("// ==/UserScript==")) break
            if (!inside || !line.startsWith("// @")) continue
            val body = line.removePrefix("// @").trim()
            val key = body.substringBefore(' ').trim().lowercase()
            val value = body.substringAfter(' ', "").trim()
            meta.getOrPut(key) { ArrayList() }.add(value)
        }
        val name = meta["name"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: fallbackName
        val matches = (meta["match"].orEmpty() + meta["include"].orEmpty())
            .filter { it.isNotBlank() && !it.startsWith("/") }
            .ifEmpty { listOf("<all_urls>") }
        val runAt = if (meta["run-at"]?.firstOrNull() == "document-start") Extension.DOCUMENT_START else Extension.DOCUMENT_END
        val id = "us-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "script" } +
            "-" + (name + text.length).hashCode().toUInt().toString(16)
        // Pequeno shim de compatibilidade com o básico da API GM_*
        val shim = "var unsafeWindow=window;function GM_addStyle(c){var s=document.createElement('style');" +
            "s.textContent=c;(document.head||document.documentElement).appendChild(s);return s;}" +
            "function GM_log(){console.log.apply(console,arguments);}\n"
        return Extension(
            id = id,
            name = name,
            description = meta["description"]?.firstOrNull() ?: "Userscript importado",
            version = meta["version"]?.firstOrNull() ?: "1.0",
            author = meta["author"]?.firstOrNull() ?: "desconhecido",
            matches = matches,
            excludes = meta["exclude"].orEmpty(),
            runAt = runAt,
            css = "",
            js = shim + text,
            builtIn = false,
            defaultEnabled = true,
            userScript = true
        )
    }
}
