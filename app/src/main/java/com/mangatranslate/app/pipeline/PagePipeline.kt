package com.mangatranslate.app.pipeline

import android.graphics.Bitmap
import android.net.Uri
import com.mangatranslate.app.image.ImageLoader
import com.mangatranslate.app.model.FailReason
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.ocr.OcrEngine
import com.mangatranslate.app.render.PageRenderer
import com.mangatranslate.app.text.RegionGrouper
import com.mangatranslate.app.translate.TranslateException
import com.mangatranslate.app.translate.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 완성된 이미지를 저장하고 그 주소를 돌려준다. */
fun interface PageSaver {
    suspend fun save(bitmap: Bitmap, outDir: String, name: String): Uri
}

sealed interface PageResult {
    data class Done(val output: Uri) : PageResult
    /** 글자를 찾지 못해 원본을 그대로 복사해 저장했다. */
    data class NoText(val output: Uri) : PageResult
    data class Failed(val reason: FailReason, val detail: String? = null) : PageResult
}

/** 이미지 한 장: 읽기 → 글자 인식 → 묶기 → 번역 → 그리기 → 저장. */
class PagePipeline(
    private val loader: ImageLoader,
    private val ocr: OcrEngine,
    private val translator: Translator,
    private val renderer: PageRenderer,
    private val saver: PageSaver,
) {
    /** 어느 단계에서 왜 멈췄는지. */
    private class StageFailure(val reason: FailReason, cause: Throwable) : Exception(cause)

    suspend fun run(source: Uri, lang: SourceLang, outDir: String, index: Int): PageResult {
        val bitmap = loader.load(source) ?: return PageResult.Failed(FailReason.UNREADABLE)
        val name = "%03d_ko".format(index + 1)
        return try {
            val regions = stage(FailReason.OCR) { RegionGrouper.group(ocr.read(bitmap, lang), lang) }
            // 번역기가 스스로 밝힌 실패(TranslateException)는 그대로 두고, 그 밖의 뜻밖의 오류만 이 단계의 실패로 바꾼다.
            val placements = stage(FailReason.BAD_RESPONSE) { TranslationPlanner.plan(regions, lang, translator) }
            if (placements.isEmpty()) {
                PageResult.NoText(stage(FailReason.SAVE) { saver.save(bitmap, outDir, name) })
            } else {
                val rendered = stage(FailReason.RENDER) {
                    withContext(Dispatchers.Default) { renderer.render(bitmap, placements) }
                }
                try {
                    PageResult.Done(stage(FailReason.SAVE) { saver.save(rendered, outDir, name) })
                } finally {
                    rendered.recycle()
                }
            }
        } catch (e: StageFailure) {
            PageResult.Failed(e.reason, describe(e.cause ?: e))
        } catch (e: TranslateException) {
            val reason = when (e) {
                is TranslateException.InvalidKey -> FailReason.INVALID_KEY
                is TranslateException.QuotaExceeded -> FailReason.QUOTA
                is TranslateException.Network -> FailReason.NETWORK
                is TranslateException.BadResponse -> FailReason.BAD_RESPONSE
            }
            PageResult.Failed(reason, describe(e.cause ?: e))
        } finally {
            bitmap.recycle()
        }
    }

    /** [block] 이 던진 것을 "이 단계에서 실패" 로 바꾼다. 취소는 그대로 흘려보낸다. */
    private inline fun <T> stage(reason: FailReason, block: () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: TranslateException) {
            throw e
        } catch (e: Exception) {
            throw StageFailure(reason, e)
        } catch (e: OutOfMemoryError) {
            throw StageFailure(reason, e)
        }

    private fun describe(e: Throwable): String =
        "${e::class.java.simpleName}: ${e.message.orEmpty()}".take(MAX_DETAIL)

    private companion object {
        const val MAX_DETAIL = 200
    }
}
