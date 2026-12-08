package com.yinyang.browser.web

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader

/** Páginas internas servidas dos assets do app (hoje: Yin Yang Fóruns em browser://foruns). */
object InternalPages {
    const val HOST = "appassets.androidplatform.net"
    const val FORUM_URL = "https://$HOST/assets/foruns/index.html"
    const val FORUM_LABEL = "browser://foruns"
    private const val FORUM_PREFIX = "/assets/foruns/"

    @Volatile private var loader: WebViewAssetLoader? = null

    /** Atende só a pasta dos fóruns; qualquer outro caminho desse host não existe. */
    fun intercept(context: Context, uri: Uri): WebResourceResponse? {
        if (!uri.scheme.equals("https", true) || !uri.host.equals(HOST, true)) return null
        val path = uri.path ?: return null
        val l = loader ?: WebViewAssetLoader.Builder()
            .setDomain(HOST)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
            .build().also { loader = it }
        if (!path.startsWith(FORUM_PREFIX) || path.contains("..")) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
        }
        return l.shouldInterceptRequest(uri)
    }

    /** Converte browser://foruns (ou yinyang://foruns) na URL real; null se não for endereço interno. */
    fun resolve(input: String): String? {
        val s = input.trim().lowercase().trimEnd('/')
        return if (s == "browser://foruns" || s == "yinyang://foruns" || s == "browser://forums") FORUM_URL else null
    }

    fun isForum(url: String?): Boolean =
        url != null && url.startsWith("https://$HOST$FORUM_PREFIX", ignoreCase = true)
}
