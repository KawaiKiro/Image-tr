package com.mangatranslate.app.text

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.model.TextRegion
import kotlin.math.abs
import kotlin.math.min

/** 인식 블록을 말풍선 단위로 묶고, 잡음을 버리고, 읽는 순서로 늘어놓는다. */
object RegionGrouper {
    private const val MERGE_FACTOR = 0.6
    private const val VERTICAL_RATIO = 1.5

    fun group(blocks: List<OcrBlock>, lang: SourceLang): List<TextRegion> {
        val regions = cluster(blocks).map { toRegion(it, lang) }.filter { isText(it, lang) }
        return rows(regions).flatMap { row -> inRow(row, lang) }
    }

    private fun close(a: OcrBlock, b: OcrBlock): Boolean =
        a.box.gapTo(b.box) <= MERGE_FACTOR * min(a.lineHeight, b.lineHeight)

    /** 가까운 블록끼리 이어진 덩어리(연결 요소)를 구한다. */
    private fun cluster(blocks: List<OcrBlock>): List<List<OcrBlock>> {
        val parent = IntArray(blocks.size) { it }
        fun find(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            parent[i] = r
            return r
        }
        for (i in blocks.indices) for (j in i + 1 until blocks.size) {
            if (close(blocks[i], blocks[j])) parent[find(i)] = find(j)
        }
        return blocks.indices.groupBy { find(it) }.values.map { ids -> ids.map { blocks[it] } }
    }

    private fun toRegion(group: List<OcrBlock>, lang: SourceLang): TextRegion {
        val parts = group.map { TextRegion(it.box, it.lines, it.lineHeight) }
        val ordered = if (lang == SourceLang.ZH && mostlyColumns(group)) {
            // 세로쓰기: 줄의 길이와 상관없이 오른쪽 줄부터 읽는다.
            parts.sortedWith(compareByDescending<TextRegion> { it.box.right }.thenBy { it.box.top })
        } else {
            rows(parts).flatMap { inRow(it, lang) }
        }
        val box = ordered.map { it.box }.reduce(Box::union)
        return TextRegion(box, ordered.flatMap { it.lines }, group.sumOf { it.lineHeight } / group.size)
    }

    /** 사이트 이름·주소·계정처럼 번역할 대사가 아닌 표기. */
    private val credit = Regex(
        """(https?://|www\.|(^|\s)@\w{3,}|[\w-]+\.(com|net|org|moe|io|co|jp|kr|me|xyz|info|tv|gg|cc|to|site|app|dev|blog|art|club|online)\b)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * 글줄 하나가 블록 하나로 오는 인식기(PP-OCR)에서, 세로로 긴 글줄이 절반을 넘으면 세로쓰기로 본다.
     * 한 글자짜리 줄은 정사각형에 가까워 어느 쪽으로도 세지 않는다.
     */
    private fun mostlyColumns(group: List<OcrBlock>): Boolean =
        group.count { it.box.height >= VERTICAL_RATIO * it.box.width } * 2 > group.size

    private fun isText(r: TextRegion, lang: SourceLang): Boolean {
        if (r.lines.any { credit.containsMatchIn(it) }) return false
        val count = r.lines.sumOf { line -> line.count { it.isLetterOrDigit() } }
        return if (lang == SourceLang.EN) count >= 2 else count >= 1
    }

    private fun centerY(b: Box) = (b.top + b.bottom) / 2

    /** 세로 중심이 줄대의 첫 영역 높이의 절반 이내면 같은 줄대로 본다. */
    private fun rows(regions: List<TextRegion>): List<List<TextRegion>> {
        val rows = mutableListOf<MutableList<TextRegion>>()
        for (r in regions.sortedBy { centerY(it.box) }) {
            val row = rows.lastOrNull()
            val anchor = row?.first()
            if (anchor != null && abs(centerY(r.box) - centerY(anchor.box)) <= anchor.box.height / 2) {
                row.add(r)
            } else {
                rows.add(mutableListOf(r))
            }
        }
        return rows
    }

    private fun inRow(row: List<TextRegion>, lang: SourceLang): List<TextRegion> =
        if (lang == SourceLang.JA) row.sortedByDescending { it.box.right } else row.sortedBy { it.box.left }
}
