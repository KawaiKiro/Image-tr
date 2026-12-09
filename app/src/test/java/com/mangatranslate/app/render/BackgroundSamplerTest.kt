package com.mangatranslate.app.render

import com.mangatranslate.app.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundSamplerTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    private fun image(w: Int, h: Int, color: (x: Int, y: Int) -> Int) = IntArray(w * h) { color(it % w, it / w) }

    @Test fun `white bubble with dark text inside is uniform white`() {
        val box = Box(5, 5, 15, 15)
        val px = image(20, 20) { x, y -> if (x in 7..12 && y in 7..12) black else white }
        assertEquals(Fill(white, true), BackgroundSampler.sample(px, 20, 20, box))
    }

    @Test fun `black background is uniform black`() {
        val px = image(20, 20) { x, y -> if (x in 7..12 && y in 7..12) white else black }
        assertEquals(Fill(black, true), BackgroundSampler.sample(px, 20, 20, Box(5, 5, 15, 15)))
    }

    @Test fun `slight shading still counts as uniform`() {
        val px = image(20, 20) { x, _ -> val g = 240 + x % 10; (0xFF shl 24) or (g shl 16) or (g shl 8) or g }
        assertTrue(BackgroundSampler.sample(px, 20, 20, Box(5, 5, 15, 15)).uniform)
    }

    @Test fun `a border split between two colours is not uniform`() {
        val px = image(20, 20) { x, _ -> if (x < 10) red else blue }
        val fill = BackgroundSampler.sample(px, 20, 20, Box(5, 5, 15, 15))
        assertFalse(fill.uniform)
        assertEquals(0xFF, fill.argb ushr 24)
    }

    @Test fun `colour is the per-channel median of the border`() {
        // 둘레의 위쪽 3줄만 검정, 나머지는 흰색 → 중앙값은 흰색이지만 단색은 아니다.
        val px = image(20, 20) { _, y -> if (y < 5) black else white }
        val fill = BackgroundSampler.sample(px, 20, 20, Box(5, 5, 15, 15))
        assertEquals(white, fill.argb)
        assertFalse(fill.uniform)
    }

    @Test fun `a box touching the image edge samples only what exists`() {
        val px = image(20, 20) { _, _ -> white }
        assertEquals(Fill(white, true), BackgroundSampler.sample(px, 20, 20, Box(0, 0, 10, 10)))
    }

    @Test fun `a box covering the whole image falls back to its own edge`() {
        val px = image(8, 8) { _, _ -> white }
        assertEquals(Fill(white, true), BackgroundSampler.sample(px, 8, 8, Box(0, 0, 8, 8)))
    }
}
