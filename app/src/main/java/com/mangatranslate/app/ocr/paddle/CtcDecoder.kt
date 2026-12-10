package com.mangatranslate.app.ocr.paddle

data class Decoded(val text: String, val confidence: Float)

/** 글자 인식 모델의 출력(시점마다 각 글자의 확률)을 문자열로 바꾼다. */
object CtcDecoder {
    /**
     * 모델에 들어 있는 글자 목록(한 줄에 한 글자)을 읽는다.
     * 띄어쓰기 한 칸짜리 줄도 글자이므로 지우지 않는다. 마지막 줄바꿈 뒤의 빈 줄만 버린다.
     */
    fun dictionaryFrom(metadata: String): List<String> {
        val lines = metadata.split("\n").map { it.removeSuffix("\r") }
        return if (lines.last().isEmpty()) lines.dropLast(1) else lines
    }

    /**
     * [probs] 는 [steps] x [classes] 를 한 줄로 편 것.
     * 0 번은 빈칸(blank), 1..dict.size 는 [dict] 의 글자, 그 다음 번호는 띄어쓰기다.
     * 같은 번호가 이어지면 한 글자로 치고, 사이에 빈칸이 끼면 같은 글자가 두 번 나온 것으로 친다.
     */
    fun decode(probs: FloatArray, steps: Int, classes: Int, dict: List<String>): Decoded {
        val text = StringBuilder()
        var sum = 0f
        var kept = 0
        var previous = 0
        for (t in 0 until steps) {
            val base = t * classes
            var best = 0
            var bestProb = probs[base]
            for (c in 1 until classes) {
                val p = probs[base + c]
                if (p > bestProb) {
                    bestProb = p
                    best = c
                }
            }
            if (best != 0 && best != previous) {
                text.append(if (best - 1 < dict.size) dict[best - 1] else " ")
                sum += bestProb
                kept++
            }
            previous = best
        }
        return Decoded(text.toString(), if (kept == 0) 0f else sum / kept)
    }
}
