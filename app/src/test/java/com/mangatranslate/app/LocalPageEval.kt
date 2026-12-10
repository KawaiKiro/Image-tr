package com.mangatranslate.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import com.mangatranslate.app.model.Placement
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.ocr.paddle.PaddleModels
import com.mangatranslate.app.ocr.paddle.PaddleOcrEngine
import com.mangatranslate.app.render.PageRenderer
import com.mangatranslate.app.text.RegionGrouper
import com.mangatranslate.app.text.TextCleaner
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 개발용 도구. 실제 만화 이미지 한 장을 앱의 처리 과정(인식 → 묶기 → 다듬기 → 그리기)에 통과시켜
 * 읽힌 글을 출력하고, 번역문 자리에 임시 글을 넣은 결과를 build/eval/ 에 저장한다.
 * 환경변수 OCR_EVAL_IMAGE 에 이미지 경로를 줄 때만 실행된다. 이미지는 저장소에 넣지 않는다.
 *
 *   OCR_EVAL_IMAGE=/path/page.jpg ./gradlew :app:testDebugUnitTest --tests '*LocalPageEval' --rerun
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LocalPageEval {
    @Test fun `read and redraw one real page`() {
        val path = System.getenv("OCR_EVAL_IMAGE")
        assumeTrue("set OCR_EVAL_IMAGE to run", !path.isNullOrBlank())
        val lang = if (System.getenv("OCR_EVAL_LANG") == "JA") SourceLang.JA else SourceLang.EN
        val bitmap = BitmapFactory.decodeFile(path)!!.copy(Bitmap.Config.ARGB_8888, false)
        val engine = PaddleOcrEngine {
            PaddleModels(File("src/main/assets/ocr/det.onnx").readBytes(), File("src/main/assets/ocr/rec_en.onnx").readBytes())
        }

        val started = System.currentTimeMillis()
        val blocks = runBlocking { engine.read(bitmap, lang) }
        val regions = RegionGrouper.group(blocks, lang)
        val report = StringBuilder("image ${bitmap.width}x${bitmap.height}, ${blocks.size} lines, ${regions.size} regions, ${System.currentTimeMillis() - started} ms\n")
        val placements = regions.map { region ->
            val sentence = TextCleaner.clean(region.lines, lang)
            report.append("${region.box} lh=${region.lineHeight} | $sentence\n")
            // 한국어 번역은 보통 영어 원문보다 짧다. 비슷한 길이의 임시 글로 자리를 본다.
            val filler = "번역된 문장이 여기에 들어갑니다 ".repeat(8).take((sentence.length * 0.6).toInt().coerceAtLeast(2)).trim()
            Placement(region.box, filler, region.lineHeight)
        }
        val out = File("build/eval").apply { mkdirs() }
        File(out, "report.txt").writeText(report.toString())
        val rendered = PageRenderer(Typeface.createFromFile(File("src/main/res/font/comic_ko.ttf"))).render(bitmap, placements)
        File(out, "out.png").outputStream().use { rendered.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
