package com.mangatranslate.app.pipeline

import android.net.Uri
import com.mangatranslate.app.image.ImageLoader
import com.mangatranslate.app.image.ImageSaver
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

sealed interface PageResult {
    data class Done(val output: Uri) : PageResult
    /** 글자를 찾지 못해 원본을 그대로 복사해 저장했다. */
    data class NoText(val output: Uri) : PageResult
    data class Failed(val reason: FailReason) : PageResult
}

/** 이미지 한 장: 읽기 → 글자 인식 → 묶기 → 번역 → 그리기 → 저장. */
class PagePipeline(
    private val loader: ImageLoader,
    private val ocr: OcrEngine,
    private val translator: Translator,
    private val renderer: PageRenderer,
    private val saver: ImageSaver,
) {
    suspend fun run(source: Uri, lang: SourceLang, outDir: String, index: Int): PageResult {
        val bitmap = loader.load(source) ?: return PageResult.Failed(FailReason.UNREADABLE)
        val name = "%03d_ko".format(index + 1)
        return try {
            val regions = RegionGrouper.group(ocr.read(bitmap, lang), lang)
            val placements = TranslationPlanner.plan(regions, lang, translator)
            if (placements.isEmpty()) {
                PageResult.NoText(saver.save(bitmap, outDir, name))
            } else {
                val rendered = withContext(Dispatchers.Default) { renderer.render(bitmap, placements) }
                try {
                    PageResult.Done(saver.save(rendered, outDir, name))
                } finally {
                    rendered.recycle()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TranslateException) {
            PageResult.Failed(
                when (e) {
                    is TranslateException.InvalidKey -> FailReason.INVALID_KEY
                    is TranslateException.QuotaExceeded -> FailReason.QUOTA
                    is TranslateException.Network -> FailReason.NETWORK
                    is TranslateException.BadResponse -> FailReason.BAD_RESPONSE
                },
            )
        } catch (e: Exception) {
            PageResult.Failed(FailReason.UNREADABLE)
        } catch (e: OutOfMemoryError) {
            PageResult.Failed(FailReason.UNREADABLE)
        } finally {
            bitmap.recycle()
        }
    }
}
