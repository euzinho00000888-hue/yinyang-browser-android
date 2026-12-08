package com.yinyang.browser.share

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewFeature
import java.util.concurrent.atomic.AtomicInteger

/** Estado do compartilhamento de tela em andamento (no máximo um por vez). */
object ScreenShare {
    private lateinit var appContext: Context
    private val main = Handler(Looper.getMainLooper())
    private val inFlight = AtomicInteger(0)

    @Volatile private var reply: JavaScriptReplyProxy? = null

    @Volatile var tabId: Long = -1L
        private set

    @Volatile var active: Boolean = false
        private set

    /** Verdadeiro enquanto o usuário ainda está nas telas de confirmação. */
    @Volatile var pending: Boolean = false

    var onChanged: (() -> Unit)? = null

    fun init(context: Context) { appContext = context.applicationContext }

    private val binaryOk: Boolean by lazy {
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)
    }

    fun begin(tabId: Long, reply: JavaScriptReplyProxy) {
        this.tabId = tabId
        this.reply = reply
        this.active = true
        this.pending = false
        onChanged?.invoke()
    }

    fun deny(reply: JavaScriptReplyProxy) {
        try { reply.postMessage("""{"t":"denied"}""") } catch (_: Exception) { }
    }

    fun sendInfo(w: Int, h: Int, fps: Int) = sendJson("""{"t":"info","w":$w,"h":$h,"fps":$fps}""")

    fun sendJson(json: String) {
        val r = reply ?: return
        main.post { try { r.postMessage(json) } catch (_: Exception) { } }
    }

    /** Descarta quadros quando a página não está dando conta, para não acumular fila. */
    fun sendFrame(bytes: ByteArray) {
        val r = reply ?: return
        if (inFlight.get() >= 2) return
        inFlight.incrementAndGet()
        main.post {
            try {
                if (binaryOk) r.postMessage(bytes)
                else r.postMessage("F:" + Base64.encodeToString(bytes, Base64.NO_WRAP))
            } catch (_: Exception) {
            } finally {
                inFlight.decrementAndGet()
            }
        }
    }

    /** Para a captura. Com [notifyPage], a página recebe o evento "ended" na faixa de vídeo. */
    fun stop(notifyPage: Boolean) {
        if (Looper.myLooper() == Looper.getMainLooper()) doStop(notifyPage) else main.post { doStop(notifyPage) }
    }

    private fun doStop(notifyPage: Boolean) {
        if (!active) return
        active = false
        if (notifyPage) {
            try { reply?.postMessage("""{"t":"ended"}""") } catch (_: Exception) { }
        }
        reply = null
        tabId = -1L
        try { appContext.stopService(Intent(appContext, ScreenCaptureService::class.java)) } catch (_: Exception) { }
        onChanged?.invoke()
    }
}
