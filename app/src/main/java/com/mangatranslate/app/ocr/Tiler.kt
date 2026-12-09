package com.mangatranslate.app.ocr

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import kotlin.math.max
import kotlin.math.min

/** 세로로 긴 이미지를 겹치는 조각으로 나눠 읽고, 읽은 결과를 다시 합친다. */
object Tiler {
    const val MAX_TILE = 2000
    const val OVERLAP = 300
    const val STRIP_RATIO = 3
    private const val SAME_BLOCK_OVERLAP = 0.5

    /**
     * 이미지를 어떻게 나눠 읽을지 정한다.
     * 보통 비율의 페이지는 크기와 상관없이 통째로 읽는다. 나누면 경계에 걸친 말풍선이 잘리기 때문이다.
     * 세로가 가로의 [STRIP_RATIO] 배를 넘는 긴 이미지만 페이지 모양의 조각으로 나눈다.
     */
    fun plan(width: Int, height: Int): List<IntRange> {
        if (width <= 0 || height <= 0) return emptyList()
        if (height <= width.toLong() * STRIP_RATIO) return listOf(0 until height)
        return tiles(height, tile = width * 2, overlap = width * 3 / 10)
    }

    fun tiles(imageHeight: Int, tile: Int = MAX_TILE, overlap: Int = OVERLAP): List<IntRange> {
        if (imageHeight <= 0) return emptyList()
        val step = (tile - overlap).coerceAtLeast(1)
        val out = mutableListOf<IntRange>()
        var start = 0
        while (true) {
            val end = min(start + tile, imageHeight) - 1
            out.add(start..end)
            if (end == imageHeight - 1) return out
            start += step
        }
    }

    /**
     * [perTile] 은 (조각의 top, 조각 좌표로 읽은 블록).
     * 겹침 구간에서 같은 글이 두 번 읽히면 더 넓게 읽힌 쪽만 남긴다.
     */
    fun merge(perTile: List<Pair<Int, List<OcrBlock>>>): List<OcrBlock> {
        val kept = mutableListOf<OcrBlock>()
        for ((top, blocks) in perTile) for (block in blocks) {
            val moved = block.copy(box = block.box.copy(top = block.box.top + top, bottom = block.box.bottom + top))
            val twin = kept.indexOfFirst { sameBlock(it.box, moved.box) }
            when {
                twin < 0 -> kept.add(moved)
                area(moved.box) > area(kept[twin].box) -> kept[twin] = moved
            }
        }
        return kept
    }

    private fun area(b: Box): Long = b.width.toLong() * b.height

    private fun sameBlock(a: Box, b: Box): Boolean {
        val w = min(a.right, b.right) - max(a.left, b.left)
        val h = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (w <= 0 || h <= 0) return false
        val smaller = min(area(a), area(b))
        return smaller > 0 && w.toLong() * h > smaller * SAME_BLOCK_OVERLAP
    }
}
