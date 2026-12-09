package com.mangatranslate.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.Placement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class PageRendererTest {
    private val typeface: Typeface = Typeface.createFromFile(File("src/main/res/font/comic_ko.ttf"))
    private val renderer = PageRenderer(typeface)

    /** 흰 말풍선(검은 원문 3줄)과, 줄무늬 배경 위의 원문이 있는 가짜 페이지. */
    private fun page(): Bitmap {
        val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (y in 0 until 800 step 20) {
            p.color = if ((y / 20) % 2 == 0) Color.rgb(200, 60, 60) else Color.rgb(60, 60, 200)
            c.drawRect(0f, y.toFloat(), 600f, y + 20f, p)
        }
        p.color = Color.WHITE
        c.drawOval(60f, 60f, 540f, 360f, p)
        p.color = Color.BLACK
        for (i in 0 until 3) c.drawRect(170f, 150f + i * 40f, 430f, 174f + i * 40f, p)
        for (i in 0 until 2) c.drawRect(150f, 560f + i * 40f, 450f, 584f + i * 40f, p)
        return bmp
    }

    private val bubble = Placement(Box(170, 150, 430, 254), "이건 대체 무슨 일이야? 설명 좀 해 봐!", 24)
    private val overArt = Placement(Box(150, 560, 450, 624), "도망쳐!", 24)

    private fun darkPixels(b: Bitmap, box: Box): Int {
        var n = 0
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            val px = b.getPixel(x, y)
            if (Color.red(px) < 80 && Color.green(px) < 80 && Color.blue(px) < 80) n++
        }
        return n
    }

    @Test fun `source bitmap is left untouched and the result has the same size`() {
        val src = page()
        val before = src.copy(Bitmap.Config.ARGB_8888, false)
        val out = renderer.render(src, listOf(bubble, overArt))
        assertTrue(src.sameAs(before))
        assertEquals(src.width, out.width)
        assertEquals(src.height, out.height)
    }

    @Test fun `source text in a white bubble is erased and replaced by less ink`() {
        val src = page()
        val out = renderer.render(src, listOf(bubble))
        val corner = Box(170, 150, 180, 156) // 원문 막대의 왼쪽 위 모서리. 번역문은 가운데 정렬이라 여기 닿지 않는다.
        assertEquals(60, darkPixels(src, corner))
        assertEquals(0, darkPixels(out, corner))
        assertTrue("translated text should be drawn", darkPixels(out, bubble.box) > 200)
        assertTrue(darkPixels(out, bubble.box) < darkPixels(src, bubble.box))
    }

    @Test fun `text is drawn inside the bubble area only`() {
        val src = page()
        val out = renderer.render(src, listOf(bubble))
        // 말풍선 밖 줄무늬는 그대로다.
        for (y in listOf(10, 400, 700)) for (x in listOf(5, 300, 590)) assertEquals(src.getPixel(x, y), out.getPixel(x, y))
    }

    @Test fun `text over artwork is covered by a box and stays readable`() {
        val src = page()
        val out = renderer.render(src, listOf(overArt))
        val centre = Box(160, 570, 440, 614)
        assertNotEquals(src.getPixel(300, 592), out.getPixel(300, 592))
        // x=146 은 덮개 안이지만 원문 막대(150~)의 왼쪽이라, 원본에서는 줄무늬만 지나간다.
        // 덮개 안에서는 줄무늬가 보이지 않는다(한 줄을 따라 색 차이가 작다).
        val column = (centre.top until centre.bottom).map { out.getPixel(146, it) }
        assertTrue(column.maxOf { Color.red(it) } - column.minOf { Color.red(it) } < 30)
        assertTrue(column.maxOf { Color.blue(it) } - column.minOf { Color.blue(it) } < 30)
        val before = (centre.top until centre.bottom).map { src.getPixel(146, it) }
        assertTrue(before.maxOf { Color.red(it) } - before.minOf { Color.red(it) } > 100)
    }

    @Test fun `the covered source text does not show through`() {
        val out = renderer.render(page(), listOf(overArt))
        // x=162 는 원문 막대 두 개와 그 사이 줄무늬를 지난다. 덮은 뒤에는 한 가지 색이어야 한다.
        val column = (570 until 614).map { out.getPixel(162, it) }
        assertEquals(1, column.toSet().size)
    }

    @Test fun `a sample page is written for looking at`() {
        val out = renderer.render(page(), listOf(bubble, overArt))
        val file = File("build/render-samples/sample.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }
}
