package com.yinyang.browser.web

import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.yinyang.browser.data.Prefs

class YYChromeClient(private val tab: BrowserTab, private val host: BrowserHost) : WebChromeClient() {

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        tab.progress = newProgress
        host.onTabUpdated(tab)
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        tab.title = title.orEmpty()
        host.onTabUpdated(tab)
    }

    override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
        tab.favicon = icon
        host.onTabUpdated(tab)
    }

    override fun onShowCustomView(view: View, callback: CustomViewCallback) = host.showFullscreen(view, callback)
    override fun onHideCustomView() = host.hideFullscreen()

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        if (!isUserGesture && Prefs.blockPopups) {
            tab.popupsBlocked++
            host.onTabUpdated(tab)
            return false
        }
        val child = host.createChildTab(tab)
        val transport = resultMsg.obj as WebView.WebViewTransport
        transport.webView = child.webView
        resultMsg.sendToTarget()
        return true
    }

    override fun onCloseWindow(window: WebView) {
        host.closeTab(tab)
    }

    override fun onPermissionRequest(request: PermissionRequest) = host.onPermissionRequested(tab, request)

    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
        host.onGeolocationRequested(tab, origin, callback)

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams
    ): Boolean = host.chooseFiles(filePathCallback, fileChooserParams)
}
