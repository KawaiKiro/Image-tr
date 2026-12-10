package com.mangatranslate.app.ocr.paddle

import org.junit.Assert.assertEquals
import org.junit.Test

class CtcDecoderTest {
    private val dict = listOf("A", "B", "C")          // 출력 번호 1,2,3. 0 은 빈칸(blank), 4 는 띄어쓰기.
    private val classes = 5

    /** 각 시점에서 [winners] 번호가 [p] 의 확률로 이기는 출력. */
    private fun steps(vararg winners: Pair<Int, Float>): FloatArray {
        val out = FloatArray(winners.size * classes)
        winners.forEachIndexed { t, (k, p) ->
            for (c in 0 until classes) out[t * classes + c] = if (c == k) p else (1f - p) / (classes - 1)
        }
        return out
    }

    @Test fun `repeated winners collapse and blanks separate real repeats`() {
        val probs = steps(1 to 0.9f, 1 to 0.9f, 0 to 0.9f, 1 to 0.9f, 2 to 0.9f, 2 to 0.9f)
        assertEquals("AAB", CtcDecoder.decode(probs, 6, classes, dict).text)
    }

    @Test fun `the class after the dictionary is a space`() {
        val probs = steps(1 to 0.9f, 4 to 0.9f, 3 to 0.9f)
        assertEquals("A C", CtcDecoder.decode(probs, 3, classes, dict).text)
    }

    @Test fun `confidence is the mean probability of the characters kept`() {
        val probs = steps(1 to 1.0f, 0 to 0.3f, 2 to 0.5f, 2 to 0.9f)
        val d = CtcDecoder.decode(probs, 4, classes, dict)
        assertEquals("AB", d.text)
        assertEquals(0.75f, d.confidence, 0.001f)   // A 는 1.0, B 는 처음 나타난 시점의 0.5
    }

    @Test fun `only blanks give empty text with zero confidence`() {
        val d = CtcDecoder.decode(steps(0 to 0.9f, 0 to 0.8f), 2, classes, dict)
        assertEquals("", d.text)
        assertEquals(0f, d.confidence, 0f)
    }

    @Test fun `the character list keeps a space entry and drops the empty line after the last newline`() {
        assertEquals(listOf("a", "b", " "), CtcDecoder.dictionaryFrom("a\nb\n \n"))
        assertEquals(listOf("a", "b", " "), CtcDecoder.dictionaryFrom("a\r\nb\r\n "))
        assertEquals(emptyList<String>(), CtcDecoder.dictionaryFrom(""))
    }

    @Test fun `no steps give empty text`() {
        assertEquals(Decoded("", 0f), CtcDecoder.decode(FloatArray(0), 0, classes, dict))
    }
}
