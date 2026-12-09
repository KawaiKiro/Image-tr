package com.mangatranslate.app.data

import android.content.Context
import com.mangatranslate.app.model.SourceLang

/** 마지막으로 고른 원문 언어를 기억한다. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var lang: SourceLang
        get() = runCatching { SourceLang.valueOf(prefs.getString(KEY_LANG, null) ?: "") }.getOrDefault(SourceLang.EN)
        set(value) = prefs.edit().putString(KEY_LANG, value.name).apply()

    private companion object {
        const val KEY_LANG = "source_lang"
    }
}
