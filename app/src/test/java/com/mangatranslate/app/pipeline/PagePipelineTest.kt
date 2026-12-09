package com.mangatranslate.app.pipeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import com.mangatranslate.app.image.ImageLoader
import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.FailReason
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.ocr.OcrEngine
import com.mangatranslate.app.render.PageRenderer
import com.mangatranslate.app.translate.TranslateException
import com.mangatranslate.app.translate.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** 글자 인식·번역·저장만 가짜로 바꾸고, 이미지 읽기와 그리기는 실제 코드로 한 장을 끝까지 돌린다. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class PagePipelineTest {
    private val context = RuntimeEnvironment.getApplication()
    private val renderer = PageRenderer(Typeface.createFromFile(File("src/main/res/font/comic_ko.ttf")))

    private class Saved(val bitmap: Bitmap, val outDir: String, val name: String)

    private val saved = mutableListOf<Saved>()
    private var ocrCalls = 0
    private var translateCalls = 0

    private var ocr: suspend (Bitmap) -> List<OcrBlock> =
        { listOf(OcrBlock(Box(100, 80, 300, 128), listOf("HELLO", "THERE"), 20)) }
    private var translate: suspend (List<String>) -> List<String> = { it.map { "안녕하세요" } }
    private var save: suspend (Bitmap, String, String) -> Uri = { bitmap, outDir, name ->
        // 파이프라인이 저장 뒤에 비트맵을 정리하므로 복사해 둔다.
        saved += Saved(bitmap.copy(Bitmap.Config.ARGB_8888, false), outDir, name)
        Uri.parse("content://out/$outDir/$name.jpg")
    }

    private fun pipeline() = PagePipeline(
        loader = ImageLoader(context),
        ocr = object : OcrEngine {
            override suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock> {
                ocrCalls++
                return ocr(bitmap)
            }
        },
        translator = object : Translator {
            override suspend fun translate(texts: List<String>, source: SourceLang, context: String): List<String> {
                translateCalls++
                return translate(texts)
            }
        },
        renderer = renderer,
        saver = PageSaver { bitmap, outDir, name -> save(bitmap, outDir, name) },
    )

    /** 흰 바탕에 검은 원문 두 줄이 있는 400x300 페이지. */
    private fun page(): Uri {
        val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val p = Paint().apply { color = Color.BLACK }
        c.drawRect(100f, 80f, 300f, 100f, p)
        c.drawRect(100f, 108f, 300f, 128f, p)
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val uri = Uri.parse("content://media/picker/0/page.png")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(bytes) }
        return uri
    }

    private fun run(uri: Uri = page(), index: Int = 0) =
        runBlocking { pipeline().run(uri, SourceLang.EN, "20261210_080000", index) }

    @Test fun `a page with text is read, translated, redrawn and saved under its page number`() {
        val result = run(index = 6)

        assertEquals(PageResult.Done(Uri.parse("content://out/20261210_080000/007_ko.jpg")), result)
        val out = saved.single()
        assertEquals("20261210_080000", out.outDir)
        assertEquals("007_ko", out.name)
        assertEquals(400, out.bitmap.width)
        assertEquals(300, out.bitmap.height)
        // 원문 막대의 왼쪽 위 모서리는 지워져 흰색이고, 가운데에는 번역문의 검은 획이 있다.
        assertEquals(Color.WHITE, out.bitmap.getPixel(102, 82))
        var ink = 0
        for (y in 70 until 140) for (x in 100 until 300) if (Color.red(out.bitmap.getPixel(x, y)) < 80) ink++
        assertTrue("translated text should be drawn, ink=$ink", ink in 100 until 8000)
    }

    @Test fun `a page without text is saved as it is and never sent for translation`() {
        ocr = { emptyList() }

        val result = run()

        assertEquals(PageResult.NoText(Uri.parse("content://out/20261210_080000/001_ko.jpg")), result)
        assertEquals(0, translateCalls)
        assertEquals(Color.BLACK, saved.single().bitmap.getPixel(150, 90))
    }

    @Test fun `an image that cannot be read fails before any recognition`() {
        val result = run(Uri.parse("content://media/picker/0/missing.png"))

        assertEquals(FailReason.UNREADABLE, (result as PageResult.Failed).reason)
        assertEquals(0, ocrCalls)
        assertTrue(saved.isEmpty())
    }

    @Test fun `a recognition error is reported as such with its cause`() {
        ocr = { throw IllegalStateException("model missing") }

        val result = run() as PageResult.Failed

        assertEquals(FailReason.OCR, result.reason)
        assertTrue("detail was ${result.detail}", result.detail!!.contains("model missing"))
        assertEquals(0, translateCalls)
    }

    @Test fun `translator failures keep their own reason`() {
        val cases = mapOf<TranslateException, FailReason>(
            TranslateException.InvalidKey() to FailReason.INVALID_KEY,
            TranslateException.QuotaExceeded() to FailReason.QUOTA,
            TranslateException.Network(IOException("timeout")) to FailReason.NETWORK,
            TranslateException.BadResponse("HTTP 400: Value for 'model_type' not supported") to FailReason.BAD_RESPONSE,
        )
        for ((error, reason) in cases) {
            translate = { throw error }
            val result = run() as PageResult.Failed
            assertEquals(reason, result.reason)
        }
        translate = { throw TranslateException.BadResponse("HTTP 400: Value for 'model_type' not supported") }
        assertTrue((run() as PageResult.Failed).detail!!.contains("model_type"))
        assertTrue(saved.isEmpty())
    }

    @Test fun `an unexpected error while translating fails that page instead of crashing`() {
        translate = { throw IllegalStateException("boom") }

        val result = run() as PageResult.Failed

        assertEquals(FailReason.BAD_RESPONSE, result.reason)
        assertTrue("detail was ${result.detail}", result.detail!!.contains("boom"))
        assertTrue(saved.isEmpty())
    }

    @Test fun `a save error is reported as such with its cause`() {
        save = { _, _, _ -> throw IOException("disk full") }

        val result = run() as PageResult.Failed

        assertEquals(FailReason.SAVE, result.reason)
        assertTrue("detail was ${result.detail}", result.detail!!.contains("disk full"))
    }

    @Test fun `a save error on a page without text is reported the same way`() {
        ocr = { emptyList() }
        save = { _, _, _ -> throw SecurityException("no access") }

        val result = run() as PageResult.Failed

        assertEquals(FailReason.SAVE, result.reason)
        assertTrue(result.detail!!.contains("no access"))
    }

    @Test fun `cancelling is not turned into a failed page`() {
        ocr = { throw CancellationException("stop") }
        try {
            run()
            fail("expected cancellation to propagate")
        } catch (e: CancellationException) {
            assertFalse(saved.isNotEmpty())
        }
    }
}
