package com.sevenleo.shareaudiomobile

import android.content.Context
import android.content.SharedPreferences

object AppPreferences {
    const val NAME = "app_settings"

    private const val DARK_THEME_KEY = "DarkTheme"
    private const val DEFAULT_DARK_THEME = false

    fun settings(context: Context): SharedPreferences {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    }

    fun readDarkTheme(preferences: SharedPreferences): Boolean {
        return preferences.getBoolean(DARK_THEME_KEY, DEFAULT_DARK_THEME)
    }

    fun writeDarkTheme(preferences: SharedPreferences, isDarkTheme: Boolean) {
        preferences.edit()
            .putBoolean(DARK_THEME_KEY, isDarkTheme)
            .apply()
    }
}
