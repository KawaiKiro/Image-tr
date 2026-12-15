package com.mangatranslate.app.text

import com.mangatranslate.app.model.SourceLang.EN
import com.mangatranslate.app.model.SourceLang.JA
import com.mangatranslate.app.model.SourceLang.ZH
import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleanerTest {
    @Test fun `all-caps lines are joined and turned into sentence case`() {
        assertEquals(
            "I don't know what you mean.",
            TextCleaner.clean(listOf("I DON'T", "KNOW WHAT", "YOU MEAN."), EN),
        )
    }

    @Test fun `a word split by a line-end hyphen is glued back`() {
        assertEquals("Something is wrong", TextCleaner.clean(listOf("SOME-", "THING IS WRONG"), EN))
    }

    @Test fun `each sentence starts with a capital and the pronoun I stays capital`() {
        assertEquals(
            "Wait! I'm not done. Are you?",
            TextCleaner.clean(listOf("WAIT! i'M NOT", "DONE. ARE YOU?"), EN),
        )
    }

    @Test fun `mixed-case text keeps its capitals`() {
        assertEquals("Hello there, Mr. Kim.", TextCleaner.clean(listOf("Hello there,", "Mr. Kim."), EN))
    }

    @Test fun `blank lines are dropped`() {
        assertEquals("Ok", TextCleaner.clean(listOf("  ", "OK"), EN))
    }

    @Test fun `a trailing double dash is not treated as a split word`() {
        assertEquals("But-- I thought", TextCleaner.clean(listOf("BUT--", "I THOUGHT"), EN))
    }

    @Test fun `a comma glued to the next word gets its space back`() {
        assertEquals("Point is, we can't afford it.", TextCleaner.clean(listOf("POINT", "IS,WE", "CAN'T", "AFFORD IT."), EN))
    }

    @Test fun `a comma inside a number is left alone`() {
        assertEquals("It costs 1,000 yen, okay?", TextCleaner.clean(listOf("IT COSTS 1,000 YEN,OKAY?"), EN))
    }

    @Test fun `japanese lines are joined without spaces`() {
        assertEquals("そんなバカな！", TextCleaner.clean(listOf("そんな ", " バカな！"), JA))
    }

    @Test fun `chinese lines are joined without spaces`() {
        assertEquals("别告诉我你因为同样是人类", TextCleaner.clean(listOf("别告诉我 ", " 你因为同样是人类"), ZH))
        assertEquals("", TextCleaner.clean(listOf(" "), ZH))
    }

    @Test fun `no lines give an empty string`() {
        assertEquals("", TextCleaner.clean(emptyList(), EN))
        assertEquals("", TextCleaner.clean(listOf(" ", ""), JA))
    }
}
