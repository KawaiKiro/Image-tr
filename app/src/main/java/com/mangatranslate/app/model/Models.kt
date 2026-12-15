package com.mangatranslate.app.model

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

/** 원문 언어. [deepl] 은 DeepL 의 source_lang 값. */
@Serializable
enum class SourceLang(val deepl: String) { EN("EN"), JA("JA"), ZH("ZH") }

/** 이미지 픽셀 좌표의 사각형. right/bottom 은 포함하지 않는 끝. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    fun union(o: Box): Box =
        Box(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))

    /** 사방으로 [px] 만큼 넓히되 이미지(0..maxW, 0..maxH) 밖으로 나가지 않는다. */
    fun inflate(px: Int, maxW: Int, maxH: Int): Box =
        Box(max(0, left - px), max(0, top - px), min(maxW, right + px), min(maxH, bottom + px))

    /** 겹치면 0, 아니면 가장 가까운 변 사이의 거리(가로·세로 간격 중 큰 쪽). */
    fun gapTo(o: Box): Int {
        val dx = max(0, max(o.left - right, left - o.right))
        val dy = max(0, max(o.top - bottom, top - o.bottom))
        return max(dx, dy)
    }
}

/** 글자 인식기가 돌려준 한 덩어리. [lineHeight] 는 한 줄의 굵기(가로쓰기는 높이, 세로쓰기는 폭). */
data class OcrBlock(val box: Box, val lines: List<String>, val lineHeight: Int)

/** 말풍선 하나로 묶인 글. [lineHeight] 는 묶인 블록들의 대표 줄 굵기. */
data class TextRegion(val box: Box, val lines: List<String>, val lineHeight: Int = 0)

/** 번역문을 그려 넣을 자리. */
data class Placement(val box: Box, val text: String, val lineHeight: Int = 0)

/** 한 장이 실패한 이유. */
@Serializable
enum class FailReason { UNREADABLE, OCR, INVALID_KEY, QUOTA, NETWORK, BAD_RESPONSE, RENDER, SAVE }
