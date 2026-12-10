package com.mangatranslate.app.ocr.paddle

import com.mangatranslate.app.model.Box
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class Detected(val box: Box, val score: Float)

/**
 * 글자 검출 모델(DB)의 확률 지도에서 글줄 상자를 뽑는다.
 * 만화의 대사는 거의 수평이라, 기울어진 사각형 대신 축에 맞춘 상자만 구한다.
 */
object DbPostProcessor {
    const val THRESH = 0.3f
    const val BOX_THRESH = 0.5f
    const val UNCLIP_RATIO = 1.6f
    const val MIN_SIDE = 3

    /** [scaleX], [scaleY] 는 지도 좌표를 원본 이미지 좌표로 바꾸는 배율. */
    fun boxes(prob: FloatArray, width: Int, height: Int, scaleX: Float, scaleY: Float): List<Detected> {
        val mask = dilate(BooleanArray(width * height) { prob[it] > THRESH }, width, height)
        val seen = BooleanArray(width * height)
        val stack = IntArray(width * height)
        val out = ArrayList<Detected>()

        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            // 이어진 덩어리 하나를 훑으며 상자와 점수를 구한다.
            var l = width; var t = height; var r = -1; var b = -1
            var sum = 0f; var count = 0
            var top = 0
            stack[top++] = start
            seen[start] = true
            while (top > 0) {
                val i = stack[--top]
                val x = i % width
                val y = i / width
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
                if (prob[i] > THRESH) { sum += prob[i]; count++ }
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
                    val n = ny * width + nx
                    if (mask[n] && !seen[n]) { seen[n] = true; stack[top++] = n }
                }
            }
            val bw = r - l + 1
            val bh = b - t + 1
            if (min(bw, bh) < MIN_SIDE || count == 0) continue
            val score = sum / count
            if (score < BOX_THRESH) continue

            // 검출 모델은 글자보다 안쪽으로 줄어든 영역을 내놓는다. 넓이/둘레 비율만큼 다시 넓힌다.
            val d = bw * bh * UNCLIP_RATIO / (2f * (bw + bh))
            out.add(
                Detected(
                    Box(
                        floor(max(0f, l - d) * scaleX).toInt(),
                        floor(max(0f, t - d) * scaleY).toInt(),
                        ceil(min(width.toFloat(), r + 1 + d) * scaleX).toInt(),
                        ceil(min(height.toFloat(), b + 1 + d) * scaleY).toInt(),
                    ),
                    score,
                ),
            )
        }
        return out
    }

    /** 2x2 팽창: 글자 사이가 한 칸 끊긴 줄을 잇는다. */
    private fun dilate(src: BooleanArray, width: Int, height: Int): BooleanArray {
        val out = BooleanArray(src.size)
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            out[i] = src[i] ||
                (x > 0 && src[i - 1]) ||
                (y > 0 && src[i - width]) ||
                (x > 0 && y > 0 && src[i - width - 1])
        }
        return out
    }
}
