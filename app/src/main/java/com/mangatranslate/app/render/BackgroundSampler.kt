package com.mangatranslate.app.render

import com.mangatranslate.app.model.Box
import kotlin.math.abs

/** 글자를 덮을 색. [uniform] 이면 주변이 단색이라 그대로 칠해도 티가 나지 않는다. */
data class Fill(val argb: Int, val uniform: Boolean)

/** 상자 바로 바깥 둘레의 픽셀에서 배경색을 뽑는다. */
object BackgroundSampler {
    private const val TOLERANCE = 24
    private const val UNIFORM_SHARE = 0.9

    fun sample(pixels: IntArray, width: Int, height: Int, box: Box): Fill {
        var ring = ring(pixels, width, height, box.left - 1, box.top - 1, box.right, box.bottom)
        if (ring.isEmpty()) ring = ring(pixels, width, height, box.left, box.top, box.right - 1, box.bottom - 1)
        if (ring.isEmpty()) return Fill(0xFFFFFFFF.toInt(), false)

        val r = median(ring) { (it shr 16) and 0xFF }
        val g = median(ring) { (it shr 8) and 0xFF }
        val b = median(ring) { it and 0xFF }
        val near = ring.count {
            abs(((it shr 16) and 0xFF) - r) <= TOLERANCE &&
                abs(((it shr 8) and 0xFF) - g) <= TOLERANCE &&
                abs((it and 0xFF) - b) <= TOLERANCE
        }
        val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        return Fill(argb, near >= ring.size * UNIFORM_SHARE)
    }

    /** (l,t)-(r,b) 사각형의 테두리 한 줄 중 이미지 안에 있는 픽셀. */
    private fun ring(pixels: IntArray, width: Int, height: Int, l: Int, t: Int, r: Int, b: Int): List<Int> {
        val out = ArrayList<Int>()
        fun take(x: Int, y: Int) {
            if (x in 0 until width && y in 0 until height) out.add(pixels[y * width + x])
        }
        for (x in l..r) { take(x, t); if (b != t) take(x, b) }
        for (y in t + 1 until b) { take(l, y); if (r != l) take(r, y) }
        return out
    }

    private inline fun median(values: List<Int>, channel: (Int) -> Int): Int {
        val sorted = IntArray(values.size) { channel(values[it]) }.also { it.sort() }
        return sorted[sorted.size / 2]
    }
}
