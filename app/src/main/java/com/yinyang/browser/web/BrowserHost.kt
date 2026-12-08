package com.yinyang.browser.web

import android.net.Uri
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.webkit.JavaScriptReplyProxy

/** O que a UI precisa oferecer para o WebView funcionar (implementado pela MainActivity). */
interface BrowserHost {
    fun onTabUpdated(tab: BrowserTab)
    fun createChildTab(parent: BrowserTab): BrowserTab
    fun closeTab(tab: BrowserTab)
    fun showFullscreen(view: View, callback: WebChromeClient.CustomViewCallback)
    fun hideFullscreen()
    fun onPermissionRequested(tab: BrowserTab, request: PermissionRequest)
    fun onGeolocationRequested(tab: BrowserTab, origin: String, callback: GeolocationPermissions.Callback)
    fun chooseFiles(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean
    fun onDownload(tab: BrowserTab, url: String, userAgent: String?, contentDisposition: String?, mime: String?)
    fun openExternal(uri: Uri)
    fun onScreenShareRequested(tab: BrowserTab, origin: String, fps: Int, reply: JavaScriptReplyProxy)
    fun toast(message: String)
}
