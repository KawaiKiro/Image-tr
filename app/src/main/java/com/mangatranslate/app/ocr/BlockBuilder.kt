package com.mangatranslate.app.ocr

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang

/** 글자 인식기가 준 한 줄. */
data class RawLine(val box: Box, val text: String)

/** 인식기의 블록을 앱의 [OcrBlock] 으로 바꾼다. 세로쓰기 일본어는 오른쪽 줄부터 읽는다. */
object BlockBuilder {
    private const val VERTICAL_RATIO = 1.5

    fun build(blockBox: Box, lines: List<RawLine>, lang: SourceLang): OcrBlock? {
        if (lines.isEmpty()) return null
        val vertical = lang == SourceLang.JA &&
            lines.count { it.box.height > it.box.width * VERTICAL_RATIO } * 2 > lines.size
        val ordered = if (vertical) lines.sortedByDescending { it.box.left + it.box.right } else lines
        val thickness = lines.map { if (vertical) it.box.width else it.box.height }.sorted()
        return OcrBlock(blockBox, ordered.map { it.text }, thickness[thickness.size / 2])
    }
}
