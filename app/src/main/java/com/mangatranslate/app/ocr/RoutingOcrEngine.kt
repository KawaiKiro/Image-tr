package com.mangatranslate.app.ocr

import android.graphics.Bitmap
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang
import kotlinx.coroutines.CancellationException

/**
 * 언어에 따라 인식기를 고른다. 일본어는 [japanese], 중국어는 [chinese], 영어는 [english].
 * 영어 인식기가 한 번이라도 망가지면(모델·라이브러리 문제) 그 뒤로는 [englishFallback] 으로 읽고,
 * 원인을 [englishFailure] 에 남겨 설정 화면에서 볼 수 있게 한다.
 */
class RoutingOcrEngine(
    private val english: OcrEngine,
    private val japanese: OcrEngine,
    private val chinese: OcrEngine,
    private val englishFallback: OcrEngine,
) : OcrEngine {
    @Volatile var englishFailure: String? = null
        private set

    override suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock> {
        if (lang == SourceLang.JA) return japanese.read(bitmap, lang)
        // 중국어는 대신 읽을 인식기가 없다. 실패하면 그대로 알려서 그 장이 "글자 읽기 실패"로 표시되게 한다.
        if (lang == SourceLang.ZH) return chinese.read(bitmap, lang)
        if (englishFailure == null) {
            try {
                return english.read(bitmap, lang)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                englishFailure = describe(e)
            } catch (e: LinkageError) {
                englishFailure = describe(e)
            }
        }
        return englishFallback.read(bitmap, lang)
    }

    private fun describe(e: Throwable) = "${e::class.java.simpleName}: ${e.message.orEmpty()}".take(200)
}
