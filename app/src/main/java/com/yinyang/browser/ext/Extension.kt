package com.yinyang.browser.ext

data class Extension(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val author: String,
    val matches: List<String>,
    val excludes: List<String>,
    val runAt: String,
    val css: String,
    val js: String,
    val builtIn: Boolean,
    val defaultEnabled: Boolean,
    val userScript: Boolean = false
) {
    companion object {
        const val DOCUMENT_START = "document_start"
        const val DOCUMENT_END = "document_end"
    }
}
