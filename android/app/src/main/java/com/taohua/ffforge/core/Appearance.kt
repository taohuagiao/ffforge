package com.taohua.ffforge.core

import android.content.Context

enum class ThemeMode(val code: String) {
    AUTO("auto"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromCode(code: String?): ThemeMode = entries.firstOrNull { it.code == code } ?: AUTO

        fun next(mode: ThemeMode): ThemeMode = entries[(mode.ordinal + 1) % entries.size]
    }
}

/** App-wide appearance mode (auto follows the system; choice is persisted). */
object Appearance {
    private const val PREFS = "ffforge_prefs"
    private const val KEY = "theme"

    @Volatile
    var mode: ThemeMode = ThemeMode.AUTO

    fun load(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mode = ThemeMode.fromCode(prefs.getString(KEY, null))
    }

    fun set(context: Context, next: ThemeMode) {
        mode = next
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, next.code)
            .apply()
    }

    fun isDark(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
        ThemeMode.AUTO -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}
