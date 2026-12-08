package com.yinyang.browser.share

import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.yinyang.browser.data.Prefs
import com.yinyang.browser.web.BrowserHost
import com.yinyang.browser.web.BrowserTab
import org.json.JSONObject

/**
 * Ponte entre as páginas e a captura de tela do app. O site só consegue pedir; nada é capturado
 * sem duas confirmações do usuário (a do navegador e a do Android), e só em páginas HTTPS, no
 * quadro principal da aba que está na tela.
 */
object ScreenShareBridge {
    const val NAME = "yyScreen"
    private var shim: String? = null

    fun script(context: Context): String = shim
        ?: context.assets.open("scripts/screenshare.js").bufferedReader().use { it.readText() }.also { shim = it }

    fun hasDocumentStartScript() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    fun install(webView: WebView, tab: BrowserTab, host: BrowserHost) {
        if (!Prefs.screenShare) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        val listener = WebViewCompat.WebMessageListener { _, message, sourceOrigin, isMainFrame, replyProxy ->
            onMessage(tab, host, message, sourceOrigin, isMainFrame, replyProxy)
        }
        try {
            WebViewCompat.addWebMessageListener(webView, NAME, setOf("*"), listener)
            if (hasDocumentStartScript()) {
                WebViewCompat.addDocumentStartJavaScript(webView, script(webView.context), setOf("*"))
            }
        } catch (_: Exception) { }
    }

    private fun onMessage(
        tab: BrowserTab, host: BrowserHost, message: WebMessageCompat,
        sourceOrigin: Uri, isMainFrame: Boolean, reply: JavaScriptReplyProxy
    ) {
        if (!isMainFrame || sourceOrigin.scheme != "https") return
        val text = message.data ?: return
        if (text.length > 200) return
        val o = try { JSONObject(text) } catch (_: Exception) { return }
        when (o.optString("t")) {
            "start" -> {
                if (!Prefs.screenShare) { ScreenShare.deny(reply); return }
                host.onScreenShareRequested(tab, sourceOrigin.host ?: "este site", o.optInt("fps", 12), reply)
            }
            "stop" -> if (ScreenShare.tabId == tab.id) ScreenShare.stop(false)
        }
    }
}
