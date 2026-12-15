package com.mangatranslate.app.text

import com.mangatranslate.app.model.SourceLang

/** 인식된 줄들을 번역기에 보낼 한 문단으로 다듬는다. */
object TextCleaner {
    private const val CAPS_RATIO = 0.7
    private val splitWord = Regex("""\p{L}-$""")
    private val sentenceStart = Regex("""(^|[.!?]\s+)(\p{Ll})""")
    private val pronounI = Regex("""\bi\b""")
    /** 글자 인식기가 쉼표 뒤의 띄어쓰기를 놓친 자리("IS,WE"). 숫자 속 쉼표("1,000")는 건드리지 않는다. */
    private val gluedComma = Regex(""",(?=\p{L})""")

    fun clean(lines: List<String>, lang: SourceLang): String {
        val kept = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (kept.isEmpty()) return ""
        return when (lang) {
            SourceLang.JA, SourceLang.ZH -> kept.joinToString("")
            SourceLang.EN -> fixCase(gluedComma.replace(joinEnglish(kept), ", "))
        }
    }

    private fun joinEnglish(lines: List<String>): String {
        val sb = StringBuilder()
        for ((i, line) in lines.withIndex()) {
            val last = i == lines.lastIndex
            if (!last && splitWord.containsMatchIn(line)) {
                sb.append(line, 0, line.length - 1)
            } else {
                sb.append(line)
                if (!last) sb.append(' ')
            }
        }
        return sb.toString()
    }

    private fun fixCase(text: String): String {
        val letters = text.count { it.isUpperCase() || it.isLowerCase() }
        if (letters == 0) return text
        val upper = text.count { it.isUpperCase() }
        if (upper.toDouble() / letters < CAPS_RATIO) return text
        val lowered = text.lowercase()
        val sentences = sentenceStart.replace(lowered) { m ->
            m.groupValues[1] + m.groupValues[2].uppercase()
        }
        return pronounI.replace(sentences, "I")
    }
}
