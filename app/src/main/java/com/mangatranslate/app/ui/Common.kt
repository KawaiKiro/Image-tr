package com.mangatranslate.app.ui

import androidx.annotation.StringRes
import com.mangatranslate.app.R
import com.mangatranslate.app.model.FailReason
import com.mangatranslate.app.model.SourceLang
import java.text.SimpleDateFormat
import java.util.Locale

@StringRes
fun FailReason.message(): Int = when (this) {
    FailReason.UNREADABLE -> R.string.fail_unreadable
    FailReason.OCR -> R.string.fail_ocr
    FailReason.RENDER -> R.string.fail_render
    FailReason.SAVE -> R.string.fail_save
    FailReason.INVALID_KEY -> R.string.fail_invalid_key
    FailReason.QUOTA -> R.string.fail_quota
    FailReason.NETWORK -> R.string.fail_network
    FailReason.BAD_RESPONSE -> R.string.fail_bad_response
}

@StringRes
fun SourceLang.label(): Int = when (this) {
    SourceLang.EN -> R.string.lang_en
    SourceLang.JA -> R.string.lang_ja
    SourceLang.ZH -> R.string.lang_zh
}

/** 묶음 id(`yyyyMMdd_HHmmss`)를 읽기 좋은 날짜로 바꾼다. 형식이 다르면 그대로 돌려준다. */
fun sessionTitle(id: String): String = runCatching {
    val date = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(id)!!
    SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(date)
}.getOrDefault(id)
