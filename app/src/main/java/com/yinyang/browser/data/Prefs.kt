package com.yinyang.browser.data

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/** Acesso tipado às configurações. As chaves batem com res/xml/preferences.xml. */
object Prefs {
    const val THEME = "pref_theme"
    const val SEARCH_ENGINE = "pref_search_engine"
    const val CUSTOM_SEARCH = "pref_custom_search_url"
    const val SUGGESTIONS = "pref_suggestions"
    const val ADBLOCK = "pref_adblock"
    const val COSMETIC = "pref_cosmetic"
    const val BLOCK_POPUPS = "pref_block_popups"
    const val HTTPS_ONLY = "pref_https_only"
    const val BLOCK_3P_COOKIES = "pref_block_3p_cookies"
    const val STRIP_PARAMS = "pref_strip_params"
    const val SEND_DNT = "pref_send_dnt"
    const val APP_LOCK = "pref_app_lock"
    const val JS_ENABLED = "pref_js"
    const val DESKTOP = "pref_desktop"
    const val TEXT_ZOOM = "pref_text_zoom"
    const val CLEAR_ON_EXIT = "pref_clear_on_exit"
    const val BREAK_REMINDER = "pref_break_reminder"
    const val SHOW_QUOTE = "pref_home_quote"
    const val RESTORE_TABS = "pref_restore_tabs"
    const val USER_BLOCKLIST = "pref_user_blocklist"
    const val ALLOWLIST = "pref_allowlist_sites"
    const val STAT_BLOCKED = "stat_blocked_total"
    const val STAT_ALLOWED = "stat_allowed_total"
    const val EXT_ENABLED = "ext_enabled_ids"
    const val EXT_DISABLED = "ext_disabled_ids"
    const val SAVED_TABS = "saved_tabs"
    const val SCREEN_SHARE = "pref_screen_share"
    const val PARANOID = "pref_paranoid"
    const val JS_ALLOW = "pref_js_allow_sites"
    const val PANIC_SHAKE = "pref_panic_shake"
    const val PANIC_EXIT = "pref_panic_exit"

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
    }

    val raw: SharedPreferences get() = sp

    val theme: String get() = sp.getString(THEME, "system") ?: "system"
    val searchEngine: String get() = sp.getString(SEARCH_ENGINE, "ddg") ?: "ddg"
    val customSearchUrl: String get() = sp.getString(CUSTOM_SEARCH, "") ?: ""
    val suggestions: Boolean get() = sp.getBoolean(SUGGESTIONS, true)
    val adBlock: Boolean get() = sp.getBoolean(ADBLOCK, true)
    val cosmetic: Boolean get() = sp.getBoolean(COSMETIC, true)
    val blockPopups: Boolean get() = sp.getBoolean(BLOCK_POPUPS, true)
    val httpsOnly: Boolean get() = sp.getBoolean(HTTPS_ONLY, true)
    val block3pCookies: Boolean get() = sp.getBoolean(BLOCK_3P_COOKIES, true)
    val stripParams: Boolean get() = sp.getBoolean(STRIP_PARAMS, true)
    val sendDnt: Boolean get() = sp.getBoolean(SEND_DNT, true)
    val appLock: Boolean get() = sp.getBoolean(APP_LOCK, false)
    val jsEnabled: Boolean get() = sp.getBoolean(JS_ENABLED, true)
    val desktop: Boolean get() = sp.getBoolean(DESKTOP, false)
    val textZoom: Int get() = sp.getInt(TEXT_ZOOM, 100)
    val clearOnExit: Boolean get() = sp.getBoolean(CLEAR_ON_EXIT, false)
    val breakReminderMinutes: Int get() = (sp.getString(BREAK_REMINDER, "0") ?: "0").toIntOrNull() ?: 0
    val showQuote: Boolean get() = sp.getBoolean(SHOW_QUOTE, true)
    val restoreTabs: Boolean get() = sp.getBoolean(RESTORE_TABS, true)
    val screenShare: Boolean get() = sp.getBoolean(SCREEN_SHARE, true)
    val paranoid: Boolean get() = sp.getBoolean(PARANOID, false)
    val panicShake: Boolean get() = sp.getBoolean(PANIC_SHAKE, false)
    val panicExit: Boolean get() = sp.getBoolean(PANIC_EXIT, true)
    val userBlocklist: String get() = sp.getString(USER_BLOCKLIST, "") ?: ""

    fun getStringSet(key: String): Set<String> = sp.getStringSet(key, emptySet())?.toSet() ?: emptySet()
    fun putStringSet(key: String, value: Set<String>) { sp.edit().putStringSet(key, value.toSet()).apply() }
    fun getLong(key: String): Long = sp.getLong(key, 0L)
    fun putLong(key: String, value: Long) { sp.edit().putLong(key, value).apply() }
    fun getString(key: String): String? = sp.getString(key, null)
    fun putString(key: String, value: String?) { sp.edit().putString(key, value).apply() }
}
