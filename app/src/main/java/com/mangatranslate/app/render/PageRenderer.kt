package com.mangatranslate.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.mangatranslate.app.layout.TextFitter
import com.mangatranslate.app.layout.TextMeasurer
import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.Placement
import kotlin.math.max
import kotlin.math.roundToInt

/** 원문을 지우고 번역문을 그려 넣은 새 이미지를 만든다. */
class PageRenderer(private val typeface: Typeface) {

    fun render(src: Bitmap, placements: List<Placement>): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        // 먼저 모든 원문을 지우고, 그 위에 글을 쓴다. 이웃 말풍선의 글이 지워지지 않게 하기 위함.
        val fills = placements.map { p ->
            val area = p.box.inflate(padFor(p), src.width, src.height)
            area to sampleFill(src, area)
        }
        for ((area, fill) in fills) erase(canvas, area, fill)
        for ((i, p) in placements.withIndex()) write(canvas, p, fills[i].first, fills[i].second, src.width, src.height)
        return out
    }

    private fun padFor(p: Placement): Int = max(MIN_PAD, (p.lineHeight * PAD_FACTOR).roundToInt())

    private fun sampleFill(src: Bitmap, area: Box): Fill {
        val around = area.inflate(1, src.width, src.height)
        val pixels = IntArray(around.width * around.height)
        src.getPixels(pixels, 0, around.width, around.left, around.top, around.width, around.height)
        val local = Box(area.left - around.left, area.top - around.top, area.right - around.left, area.bottom - around.top)
        return BackgroundSampler.sample(pixels, around.width, around.height, local)
    }

    private fun erase(canvas: Canvas, area: Box, fill: Fill) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill.argb; style = Paint.Style.FILL }
        val rect = RectF(area.left.toFloat(), area.top.toFloat(), area.right.toFloat(), area.bottom.toFloat())
        if (fill.uniform) {
            canvas.drawRect(rect, paint)
        } else {
            val radius = area.height * CORNER_RATIO
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    private fun write(canvas: Canvas, p: Placement, area: Box, fill: Fill, imageW: Int, imageH: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = this@PageRenderer.typeface
            textAlign = Paint.Align.CENTER
        }
        val measurer = TextMeasurer { text, size -> paint.textSize = size; paint.measureText(text) }
        val maxSize = if (p.lineHeight > 0) p.lineHeight * SIZE_FACTOR else area.height / 3f
        val fit = TextFitter.fit(p.text, area, imageW, imageH, maxSize, measurer)
        if (fit.lines.isEmpty()) return

        paint.textSize = fit.sizePx
        val lineHeight = fit.sizePx * TextFitter.LINE_SPACING
        val fm = paint.fontMetrics
        val centerX = (fit.box.left + fit.box.right) / 2f
        val top = (fit.box.top + fit.box.bottom) / 2f - lineHeight * fit.lines.size / 2f
        val textColor = if (luminance(fill.argb) > 0.5) Color.BLACK else Color.WHITE

        for ((i, line) in fit.lines.withIndex()) {
            val baseline = top + i * lineHeight + (lineHeight - (fm.descent - fm.ascent)) / 2f - fm.ascent
            // 글자 둘레에 배경색 테두리를 둘러, 말풍선 밖으로 조금 나가도 읽히게 한다.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = fit.sizePx * OUTLINE_RATIO
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = fill.argb
            canvas.drawText(line, centerX, baseline, paint)
            paint.style = Paint.Style.FILL
            paint.color = textColor
            canvas.drawText(line, centerX, baseline, paint)
        }
    }

    private fun luminance(argb: Int): Double =
        (0.299 * Color.red(argb) + 0.587 * Color.green(argb) + 0.114 * Color.blue(argb)) / 255.0

    companion object {
        private const val MIN_PAD = 4
        private const val PAD_FACTOR = 0.3f
        private const val SIZE_FACTOR = 1.1f
        private const val CORNER_RATIO = 0.15f
        private const val OUTLINE_RATIO = 0.18f
    }
}
