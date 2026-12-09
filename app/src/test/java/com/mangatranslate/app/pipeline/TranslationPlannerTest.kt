package com.mangatranslate.app.pipeline

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.Placement
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.model.TextRegion
import com.mangatranslate.app.translate.TranslateException
import com.mangatranslate.app.translate.Translator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TranslationPlannerTest {
    private class FakeTranslator(val answer: (List<String>) -> List<String>) : Translator {
        data class Call(val texts: List<String>, val source: SourceLang, val context: String)
        val calls = mutableListOf<Call>()
        override suspend fun translate(texts: List<String>, source: SourceLang, context: String): List<String> {
            calls += Call(texts, source, context)
            return answer(texts)
        }
    }

    private val a = TextRegion(Box(0, 0, 100, 40), listOf("HELLO", "THERE"), 18)
    private val b = TextRegion(Box(200, 0, 300, 40), listOf("WHO ARE YOU?"), 20)
    private val c = TextRegion(Box(0, 300, 100, 340), listOf("RUN!"), 22)

    @Test fun `all bubbles of a page go to the translator in one call with the page as context`() = runBlocking {
        val t = FakeTranslator { it.map { s -> "ko:$s" } }

        TranslationPlanner.plan(listOf(a, b, c), SourceLang.EN, t)

        assertEquals(1, t.calls.size)
        assertEquals(listOf("Hello there", "Who are you?", "Run!"), t.calls[0].texts)
        assertEquals(SourceLang.EN, t.calls[0].source)
        assertEquals("Hello there\nWho are you?\nRun!", t.calls[0].context)
    }

    @Test fun `each translation lands on its own bubble`() = runBlocking {
        val t = FakeTranslator { listOf("안녕", "넌 누구야?", "뛰어!") }

        val placements = TranslationPlanner.plan(listOf(a, b, c), SourceLang.EN, t)

        assertEquals(
            listOf(Placement(a.box, "안녕", 18), Placement(b.box, "넌 누구야?", 20), Placement(c.box, "뛰어!", 22)),
            placements,
        )
    }

    @Test fun `a bubble whose cleaned text is empty is not sent and gets no placement`() = runBlocking {
        val blank = TextRegion(Box(500, 500, 520, 520), listOf("  ", ""), 10)
        val t = FakeTranslator { listOf("안녕", "뛰어!") }

        val placements = TranslationPlanner.plan(listOf(a, blank, c), SourceLang.EN, t)

        assertEquals(listOf("Hello there", "Run!"), t.calls.single().texts)
        assertEquals(listOf(a.box, c.box), placements.map { it.box })
    }

    @Test fun `a page without text never calls the translator`() = runBlocking {
        val t = FakeTranslator { emptyList() }
        assertEquals(emptyList<Placement>(), TranslationPlanner.plan(emptyList(), SourceLang.EN, t))
        assertEquals(0, t.calls.size)
    }

    @Test fun `a blank translation leaves that bubble untouched`() = runBlocking {
        val t = FakeTranslator { listOf("안녕", "  ", "뛰어!") }
        val placements = TranslationPlanner.plan(listOf(a, b, c), SourceLang.EN, t)
        assertEquals(listOf(a.box, c.box), placements.map { it.box })
    }

    @Test fun `a translator returning the wrong number of texts fails the page`() = runBlocking {
        val t = FakeTranslator { listOf("하나뿐") }
        try {
            TranslationPlanner.plan(listOf(a, b, c), SourceLang.EN, t)
            fail("expected BadResponse")
        } catch (e: TranslateException) {
            assertTrue(e is TranslateException.BadResponse)
        }
    }

    @Test fun `translator failures pass through`() = runBlocking {
        val t = FakeTranslator { throw TranslateException.QuotaExceeded() }
        try {
            TranslationPlanner.plan(listOf(a), SourceLang.EN, t)
            fail("expected QuotaExceeded")
        } catch (e: TranslateException) {
            assertTrue(e is TranslateException.QuotaExceeded)
        }
    }
}
