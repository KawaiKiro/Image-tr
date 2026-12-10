package com.mangatranslate.app.ocr.paddle

import com.mangatranslate.app.model.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DbPostProcessorTest {
    private val w = 100
    private val h = 60

    private fun map(fill: (x: Int, y: Int) -> Float) = FloatArray(w * h) { fill(it % w, it / w) }
    private fun inside(x: Int, y: Int, l: Int, t: Int, r: Int, b: Int) = x in l until r && y in t until b

    @Test fun `a text blob becomes one box widened by the unclip distance`() {
        // 20x8 덩어리: 넓이 160, 둘레 56 → 160 * 1.6 / 56 = 4.57 만큼 사방으로 넓힌다.
        val found = DbPostProcessor.boxes(map { x, y -> if (inside(x, y, 40, 20, 60, 28)) 0.9f else 0f }, w, h, 1f, 1f)
        assertEquals(1, found.size)
        val b = found[0].box
        assertTrue("left ${b.left}", b.left in 34..36)
        assertTrue("top ${b.top}", b.top in 14..16)
        assertTrue("right ${b.right}", b.right in 64..67)
        assertTrue("bottom ${b.bottom}", b.bottom in 32..35)
        assertEquals(0.9f, found[0].score, 0.02f)
    }

    @Test fun `boxes are scaled back to the original image`() {
        val found = DbPostProcessor.boxes(map { x, y -> if (inside(x, y, 40, 20, 60, 28)) 0.9f else 0f }, w, h, 2f, 3f)
        val b = found.single().box
        assertTrue("left ${b.left}", b.left in 68..72)
        assertTrue("top ${b.top}", b.top in 42..48)
        assertTrue("right ${b.right}", b.right in 128..134)
        assertTrue("bottom ${b.bottom}", b.bottom in 96..105)
    }

    @Test fun `separate blobs give separate boxes`() {
        val found = DbPostProcessor.boxes(
            map { x, y -> if (inside(x, y, 10, 10, 30, 18) || inside(x, y, 60, 40, 90, 50)) 0.9f else 0f }, w, h, 1f, 1f,
        )
        assertEquals(2, found.size)
    }

    @Test fun `a faint blob is not text`() {
        // 문턱(0.3)은 넘지만 평균 확률이 0.5 에 못 미친다.
        val found = DbPostProcessor.boxes(map { x, y -> if (inside(x, y, 40, 20, 60, 28)) 0.4f else 0f }, w, h, 1f, 1f)
        assertEquals(emptyList<Detected>(), found)
    }

    @Test fun `a speck is ignored`() {
        val found = DbPostProcessor.boxes(map { x, y -> if (x == 50 && y == 30) 0.95f else 0f }, w, h, 1f, 1f)
        assertEquals(emptyList<Detected>(), found)
    }

    @Test fun `a box near the edge stays inside the image`() {
        val found = DbPostProcessor.boxes(map { x, y -> if (inside(x, y, 0, 0, 20, 8)) 0.9f else 0f }, w, h, 1f, 1f)
        val b = found.single().box
        assertEquals(0, b.left)
        assertEquals(0, b.top)
        assertTrue(b.right <= w && b.bottom <= h)
    }

    @Test fun `pieces one pixel apart are joined`() {
        // 글자 사이가 한 칸 끊겨도 한 줄로 본다(2x2 팽창).
        val found = DbPostProcessor.boxes(
            map { x, y -> if (inside(x, y, 20, 20, 39, 28) || inside(x, y, 40, 20, 60, 28)) 0.9f else 0f }, w, h, 1f, 1f,
        )
        assertEquals(1, found.size)
    }

    @Test fun `an empty map has no boxes`() {
        assertEquals(emptyList<Detected>(), DbPostProcessor.boxes(FloatArray(w * h), w, h, 1f, 1f))
        assertEquals(Box(0, 0, 0, 0), Box(0, 0, 0, 0)) // 모델 타입이 테스트 경로에 있는지 확인용
    }
}
