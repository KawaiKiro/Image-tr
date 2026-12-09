package com.mangatranslate.app.ocr

import android.graphics.Bitmap
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang

/** 이미지에서 글자 블록을 읽는다. 좌표는 [bitmap] 픽셀 기준. */
interface OcrEngine {
    suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock>
}
