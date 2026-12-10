package com.mangatranslate.app.ocr.paddle

import org.junit.Assert.assertEquals
import org.junit.Test

class TensorImageTest {
    private val red = 0xFFFF0000.toInt()
    private val teal = 0xFF008080.toInt()

    @Test fun `detection input is planar blue-green-red with the model's mean and deviation`() {
        // 2x1 그림: 빨강, 청록. 결과는 [B 면][G 면][R 면], 각 면은 행 순서.
        val t = TensorImage.forDetection(intArrayOf(red, teal), 2, 1)
        assertEquals(6, t.size)
        val g = 128f / 255f
        assertEquals((0f - 0.485f) / 0.229f, t[0], 1e-4f)   // B 면, 빨강 픽셀
        assertEquals((g - 0.485f) / 0.229f, t[1], 1e-4f)    // B 면, 청록 픽셀
        assertEquals((0f - 0.456f) / 0.224f, t[2], 1e-4f)   // G 면
        assertEquals((g - 0.456f) / 0.224f, t[3], 1e-4f)
        assertEquals((1f - 0.406f) / 0.225f, t[4], 1e-4f)   // R 면
        assertEquals((0f - 0.406f) / 0.225f, t[5], 1e-4f)
    }

    @Test fun `recognition input maps 0 to 255 onto minus one to one`() {
        val t = TensorImage.forRecognition(intArrayOf(red, teal), 2, 1)
        assertEquals(6, t.size)
        assertEquals(-1f, t[0], 1e-4f)                       // B 면, 빨강
        assertEquals(128f / 255f * 2f - 1f, t[1], 1e-4f)     // B 면, 청록
        assertEquals(1f, t[4], 1e-4f)                        // R 면, 빨강
        assertEquals(-1f, t[5], 1e-4f)
    }
}
