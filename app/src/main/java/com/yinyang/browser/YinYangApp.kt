package com.yinyang.browser

import android.app.Application
import com.yinyang.browser.data.Library
import com.yinyang.browser.data.Prefs
import com.yinyang.browser.downloads.Downloader
import com.yinyang.browser.ext.ExtensionManager
import com.yinyang.browser.security.AdBlocker
import com.yinyang.browser.share.ScreenShare

class YinYangApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Library.init(this)
        ExtensionManager.init(this)
        Downloader.init(this)
        ScreenShare.init(this)
        ThemeManager.apply()
        AdBlocker.load(this)
    }
}
