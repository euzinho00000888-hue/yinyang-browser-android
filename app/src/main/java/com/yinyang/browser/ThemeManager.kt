package com.yinyang.browser

import androidx.appcompat.app.AppCompatDelegate
import com.yinyang.browser.data.Prefs
import java.util.Calendar

/** Yin = claro, Yang = escuro, Equilíbrio = alterna sozinho conforme a hora do dia. */
object ThemeManager {
    fun apply() {
        val mode = when (Prefs.theme) {
            "yin" -> AppCompatDelegate.MODE_NIGHT_NO
            "yang" -> AppCompatDelegate.MODE_NIGHT_YES
            "balance" -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                if (hour in 6..17) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
            }
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }
}
