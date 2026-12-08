package com.yinyang.browser.web

import android.graphics.Bitmap
import android.webkit.WebView
import java.util.concurrent.atomic.AtomicInteger

class BrowserTab(val id: Long, val webView: WebView, val isPrivate: Boolean) {
    @Volatile var url: String = ""
    @Volatile var host: String = ""
    var title: String = ""
    var progress: Int = 100
    var favicon: Bitmap? = null
    var desktop: Boolean = false
    var popupsBlocked: Int = 0
    val blocked = AtomicInteger(0)
    /** Hosts em que o usuário aceitou HTTP (sem criptografia) ou ignorou erro de certificado. */
    val httpAllowed = HashSet<String>()
    val sslBypass = HashSet<String>()
    var upgradedFrom: String? = null
    /** Estilos rápidos aplicados pelo menu (escurecer, monocromo); somem ao navegar. */
    val quickStyles = HashSet<String>()
    var loading: Boolean = false

    val isHome: Boolean get() = url.isEmpty() || url == "about:blank"
}
