package com.mangatranslate.app.ocr.paddle

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.model.TextRegion
import com.mangatranslate.app.text.RegionGrouper
import com.mangatranslate.app.text.TextCleaner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 앱에 들어가는 실제 모델 파일로, 만화처럼 그린 페이지의 글을 읽어 본다. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class PaddleOcrEngineTest {
    private val engine = PaddleOcrEngine {
        PaddleModels(File("src/main/assets/ocr/det.onnx").readBytes(), File("src/main/assets/ocr/rec_en.onnx").readBytes())
    }
    private val font: Typeface = Typeface.createFromFile(File("src/main/res/font/comic_ko.ttf"))

    private val darkBubble = Box(60, 60, 380, 420)
    private val lightBubble = Box(520, 80, 840, 400)
    private val smallBubble = Box(400, 480, 520, 560)

    /** 줄무늬 그림 위에: 반투명 어두운 말풍선(흰 글자+검은 테두리), 흰 말풍선(검은 글자), 작은 말풍선. */
    private fun page(withText: Boolean = true): Bitmap {
        val bmp = Bitmap.createBitmap(900, 640, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (x in 0 until 900 step 30) {
            p.color = if ((x / 30) % 2 == 0) Color.rgb(226, 190, 170) else Color.rgb(205, 170, 190)
            c.drawRect(x.toFloat(), 0f, x + 30f, 640f, p)
        }
        fun bubble(b: Box, color: Int) {
            p.style = Paint.Style.FILL
            p.color = color
            c.drawRoundRect(RectF(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()), 60f, 60f, p)
        }
        fun lines(b: Box, size: Float, fill: Int, outline: Int?, vararg text: String) {
            if (!withText) return
            p.typeface = font
            p.textSize = size
            p.textAlign = Paint.Align.CENTER
            val step = size * 1.25f
            var y = (b.top + b.bottom) / 2f - step * text.size / 2f + size
            for (line in text) {
                if (outline != null) {
                    p.style = Paint.Style.STROKE; p.strokeWidth = size * 0.18f; p.color = outline
                    c.drawText(line, (b.left + b.right) / 2f, y, p)
                }
                p.style = Paint.Style.FILL; p.color = fill
                c.drawText(line, (b.left + b.right) / 2f, y, p)
                y += step
            }
        }
        bubble(darkBubble, Color.argb(200, 70, 60, 70))
        lines(darkBubble, 30f, Color.WHITE, Color.BLACK, "WE PLAN", "TO HAND", "ERIS OVER", "TO THE", "DEMON", "KING FOR", "INTERROGATION,")
        bubble(lightBubble, Color.WHITE)
        lines(lightBubble, 34f, Color.BLACK, null, "DON'T", "TELL ME", "YOU'VE", "GONE", "SOFT", "ON HER?")
        bubble(smallBubble, Color.WHITE)
        lines(smallBubble, 34f, Color.BLACK, null, "NO.")
        return bmp
    }

    private fun regions(bitmap: Bitmap): List<TextRegion> =
        RegionGrouper.group(runBlocking { engine.read(bitmap, SourceLang.EN) }, SourceLang.EN)

    private fun TextRegion.sentence() = TextCleaner.clean(lines, SourceLang.EN)
    private fun Box.contains(o: Box, slack: Int = 12) =
        o.left >= left - slack && o.top >= top - slack && o.right <= right + slack && o.bottom <= bottom + slack

    @Test fun `every bubble is read as one sentence in the right place`() {
        val found = regions(page())

        val dark = found.single { darkBubble.contains(it.box) }
        val light = found.single { lightBubble.contains(it.box) }
        val small = found.single { smallBubble.contains(it.box) }
        assertEquals("We plan to hand eris over to the demon king for interrogation,", dark.sentence())
        assertEquals("Don't tell me you've gone soft on her?", light.sentence())
        assertEquals("No.", small.sentence())
        assertEquals("nothing but the three bubbles should be read", 3, found.size)
    }

    @Test fun `the region hugs the text so the renderer erases the right area`() {
        val dark = regions(page()).single { darkBubble.contains(it.box) }
        // 일곱 줄(줄 간격 37.5px)의 글은 높이 약 260px, 가장 긴 줄은 폭 약 250px 이다.
        assertTrue("height ${dark.box.height}", dark.box.height in 240..310)
        assertTrue("width ${dark.box.width}", dark.box.width in 220..320)
        assertTrue("lineHeight ${dark.lineHeight}", dark.lineHeight in 22..38)
    }

    @Test fun `a page with artwork but no lettering has no text`() {
        assertEquals(emptyList<TextRegion>(), regions(page(withText = false)))
    }

    @Test fun `the models packaged in the app are found and loaded`() {
        val packaged = PaddleOcrEngine.fromAssets(org.robolectric.RuntimeEnvironment.getApplication())
        val blocks = runBlocking { packaged.read(page(), SourceLang.EN) }
        assertEquals(3, RegionGrouper.group(blocks, SourceLang.EN).size)
    }

    @Test fun `reading the same page twice gives the same result`() {
        val bitmap = page()
        assertEquals(regions(bitmap), regions(bitmap))
    }
}
