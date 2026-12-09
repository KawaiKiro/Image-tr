package com.mangatranslate.app.data

import android.content.Context
import com.mangatranslate.app.model.SourceLang

/** 마지막으로 고른 원문 언어와 정렬 방식을 기억한다. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var lang: SourceLang
        get() = runCatching { SourceLang.valueOf(prefs.getString(KEY_LANG, null) ?: "") }.getOrDefault(SourceLang.EN)
        set(value) = prefs.edit().putString(KEY_LANG, value.name).apply()

    var sortByName: Boolean
        get() = prefs.getBoolean(KEY_SORT, true)
        set(value) = prefs.edit().putBoolean(KEY_SORT, value).apply()

    private companion object {
        const val KEY_LANG = "source_lang"
        const val KEY_SORT = "sort_by_name"
    }
}
