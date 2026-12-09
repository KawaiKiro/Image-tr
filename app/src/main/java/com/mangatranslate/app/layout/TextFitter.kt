package com.mangatranslate.app.layout

import com.mangatranslate.app.model.Box
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

fun interface TextMeasurer { fun width(text: String, sizePx: Float): Float }

/** [box] 는 글을 넣을 최종 상자(넓혀졌을 수 있음). */
data class FitResult(val sizePx: Float, val lines: List<String>, val box: Box)

/** 번역문을 상자 안에 들어가는 가장 큰 글자 크기와 줄바꿈으로 맞춘다. */
object TextFitter {
    const val MIN_SIZE = 14f
    const val LINE_SPACING = 1.25f
    const val MAX_WIDEN = 1.3f
    private const val PRECISION = 0.25f

    fun fit(text: String, box: Box, imageW: Int, imageH: Int, maxSizePx: Float, m: TextMeasurer): FitResult {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return FitResult(maxSizePx, emptyList(), box)
        val floor = min(MIN_SIZE, maxSizePx)

        largestFit(words, box, floor, maxSizePx, m)?.let { return it }

        val wide = widen(box, imageW)
        largestFit(words, wide, floor, maxSizePx, m)?.let { return it }
        return FitResult(floor, wrap(words, wide.width.toFloat(), floor, m), wide)
    }

    private fun widen(box: Box, imageW: Int): Box {
        val extra = ((box.width * (MAX_WIDEN - 1f)) / 2f).roundToInt()
        return Box(max(0, box.left - extra), box.top, min(imageW, box.right + extra), box.bottom)
    }

    /** [lo]..[hi] 에서 상자에 들어가는 가장 큰 크기. [lo] 로도 안 들어가면 null. */
    private fun largestFit(words: List<String>, box: Box, lo: Float, hi: Float, m: TextMeasurer): FitResult? {
        fun attempt(size: Float): FitResult? {
            val lines = wrap(words, box.width.toFloat(), size, m)
            val fitsWidth = lines.all { m.width(it, size) <= box.width }
            val fitsHeight = lines.size * size * LINE_SPACING <= box.height
            return if (fitsWidth && fitsHeight) FitResult(size, lines, box) else null
        }
        attempt(hi)?.let { return it }
        var best = attempt(lo) ?: return null
        var low = lo
        var high = hi
        while (high - low > PRECISION) {
            val mid = (low + high) / 2f
            val r = attempt(mid)
            if (r != null) {
                best = r
                low = mid
            } else {
                high = mid
            }
        }
        return best
    }

    /** 낱말 단위로 줄을 채우고, 한 줄보다 긴 낱말만 글자 단위로 자른다. */
    private fun wrap(words: List<String>, width: Float, size: Float, m: TextMeasurer): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val joined = if (current.isEmpty()) word else "$current $word"
            if (m.width(joined, size) <= width) {
                current = joined
                continue
            }
            if (current.isNotEmpty()) lines.add(current)
            current = ""
            var rest = word
            while (m.width(rest, size) > width && rest.length > 1) {
                var n = 1
                while (n < rest.length && m.width(rest.substring(0, n + 1), size) <= width) n++
                lines.add(rest.substring(0, n))
                rest = rest.substring(n)
            }
            current = rest
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }
}
