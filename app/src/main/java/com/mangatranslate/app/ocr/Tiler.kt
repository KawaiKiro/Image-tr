package com.mangatranslate.app.ocr

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import kotlin.math.max
import kotlin.math.min

/** 세로로 긴 이미지를 겹치는 조각으로 나눠 읽고, 읽은 결과를 다시 합친다. */
object Tiler {
    const val MAX_TILE = 2000
    const val OVERLAP = 300
    private const val SAME_BLOCK_OVERLAP = 0.5

    fun tiles(imageHeight: Int): List<IntRange> {
        if (imageHeight <= 0) return emptyList()
        val out = mutableListOf<IntRange>()
        var start = 0
        while (true) {
            val end = min(start + MAX_TILE, imageHeight) - 1
            out.add(start..end)
            if (end == imageHeight - 1) return out
            start += MAX_TILE - OVERLAP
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
