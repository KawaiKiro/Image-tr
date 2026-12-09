package com.mangatranslate.app.layout

import com.mangatranslate.app.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFitterTest {
    /** 글자 하나의 폭이 글자 크기와 같은 측정기. */
    private val mono = TextMeasurer { text, size -> text.length * size }

    private fun fit(text: String, box: Box, max: Float, imageW: Int = 1000, imageH: Int = 1000) =
        TextFitter.fit(text, box, imageW, imageH, max, mono)

    @Test fun `short text in a roomy box uses the largest allowed size on one line`() {
        val r = fit("안녕", Box(0, 0, 400, 200), 30f)
        assertEquals(30f, r.sizePx, 0f)
        assertEquals(listOf("안녕"), r.lines)
        assertEquals(Box(0, 0, 400, 200), r.box)
    }

    @Test fun `lines break at spaces first`() {
        val r = fit("aaa bbb ccc", Box(0, 0, 70, 1000), 10f)
        assertEquals(10f, r.sizePx, 0f)
        assertEquals(listOf("aaa bbb", "ccc"), r.lines)
    }

    @Test fun `a word wider than the box is cut by character`() {
        val r = fit("abcdefghij", Box(0, 0, 40, 1000), 10f)
        assertEquals(listOf("abcd", "efgh", "ij"), r.lines)
    }

    @Test fun `picks the largest size whose lines fit the height`() {
        val r = fit("aaaa bbbb", Box(0, 0, 100, 50), 40f)
        assertEquals(listOf("aaaa", "bbbb"), r.lines)
        assertTrue("size was ${r.sizePx}", r.sizePx in 19.5f..20f)
        assertTrue(r.lines.all { mono.width(it, r.sizePx) <= 100f })
        assertTrue(r.lines.size * r.sizePx * TextFitter.LINE_SPACING <= 50f)
    }

    @Test fun `never grows past the allowed size even when that is below the minimum`() {
        val r = fit("ab", Box(0, 0, 100, 100), 10f)
        assertEquals(10f, r.sizePx, 0f)
    }

    @Test fun `widens the box around its centre when the minimum size does not fit`() {
        val r = fit("aaaaaaaa", Box(100, 0, 200, 20), 40f)
        assertEquals(Box(85, 0, 215, 20), r.box)
        assertEquals(listOf("aaaaaaaa"), r.lines)
        assertTrue("size was ${r.sizePx}", r.sizePx in 15.5f..16f)
    }

    @Test fun `a widened box stays inside the image`() {
        val r = fit("aaaaaaaa", Box(0, 0, 100, 20), 40f, imageW = 110)
        assertEquals(Box(0, 0, 110, 20), r.box)
    }

    @Test fun `text that cannot fit is returned at the minimum size and not cut`() {
        val text = "aaaaaaaaaa bbbbbbbbbb"
        val r = fit(text, Box(100, 0, 200, 40), 40f)
        assertEquals(TextFitter.MIN_SIZE, r.sizePx, 0f)
        assertEquals(Box(85, 0, 215, 40), r.box)
        assertEquals(text.replace(" ", ""), r.lines.joinToString("").replace(" ", ""))
    }

    @Test fun `empty text has no lines`() {
        assertEquals(emptyList<String>(), fit("  ", Box(0, 0, 100, 100), 20f).lines)
    }
}
