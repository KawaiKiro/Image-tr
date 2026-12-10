package com.mangatranslate.app.ocr.paddle

/**
 * ARGB 픽셀을 모델 입력(면 단위로 늘어놓은 실수 배열)으로 바꾼다.
 * PaddleOCR 모델은 파랑-초록-빨강 순서의 면을 기대한다.
 */
object TensorImage {
    private val DET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val DET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    fun forDetection(pixels: IntArray, width: Int, height: Int): FloatArray =
        planes(pixels, width, height) { value, plane -> (value / 255f - DET_MEAN[plane]) / DET_STD[plane] }

    fun forRecognition(pixels: IntArray, width: Int, height: Int): FloatArray =
        planes(pixels, width, height) { value, _ -> value / 255f * 2f - 1f }

    private inline fun planes(pixels: IntArray, width: Int, height: Int, norm: (value: Int, plane: Int) -> Float): FloatArray {
        val area = width * height
        val out = FloatArray(3 * area)
        for (i in 0 until area) {
            val p = pixels[i]
            out[i] = norm(p and 0xFF, 0)                    // B
            out[area + i] = norm((p shr 8) and 0xFF, 1)     // G
            out[2 * area + i] = norm((p shr 16) and 0xFF, 2) // R
        }
        return out
    }
}
