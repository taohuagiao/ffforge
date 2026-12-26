package com.taohua.ffforge.core

import android.content.Context

enum class AppLanguage(val code: String) {
    ZH("zh"),
    EN("en");

    companion object {
        fun fromCode(code: String?): AppLanguage = entries.firstOrNull { it.code == code } ?: ZH
    }
}

/** App-wide UI language (Chinese by default, switchable to English). */
object Lang {
    private const val PREFS = "ffforge_prefs"
    private const val KEY = "language"

    @Volatile
    var current: AppLanguage = AppLanguage.ZH

    fun load(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        current = AppLanguage.fromCode(prefs.getString(KEY, null))
    }

    fun set(context: Context, language: AppLanguage) {
        current = language
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, language.code)
            .apply()
    }

    fun t(zh: String, en: String): String = if (current == AppLanguage.EN) en else zh
}
