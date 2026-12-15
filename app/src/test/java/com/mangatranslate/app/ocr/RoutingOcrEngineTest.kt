package com.mangatranslate.app.ocr

import android.graphics.Bitmap
import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoutingOcrEngineTest {
    private val bitmap: Bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    private class Fake(val name: String, val failure: Throwable? = null) : OcrEngine {
        var calls = 0
        override suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock> {
            calls++
            failure?.let { throw it }
            return listOf(OcrBlock(Box(0, 0, 1, 1), listOf(name), 1))
        }
    }

    private fun read(engine: RoutingOcrEngine, lang: SourceLang) =
        runBlocking { engine.read(bitmap, lang) }.single().lines.single()

    @Test fun `english pages go to the english engine`() {
        val en = Fake("en"); val ja = Fake("ja"); val fb = Fake("fallback")
        val engine = RoutingOcrEngine(en, ja, Fake("zh"), fb)
        assertEquals("en", read(engine, SourceLang.EN))
        assertEquals(0, ja.calls + fb.calls)
        assertNull(engine.englishFailure)
    }

    @Test fun `japanese pages go to the japanese engine`() {
        val en = Fake("en"); val ja = Fake("ja"); val fb = Fake("fallback")
        assertEquals("ja", read(RoutingOcrEngine(en, ja, Fake("zh"), fb), SourceLang.JA))
        assertEquals(0, en.calls + fb.calls)
    }

    @Test fun `when the english engine breaks the fallback reads the page and the cause is kept`() {
        val fb = Fake("fallback")
        val engine = RoutingOcrEngine(Fake("en", IllegalStateException("model missing")), Fake("ja"), Fake("zh"), fb)
        assertEquals("fallback", read(engine, SourceLang.EN))
        assertTrue("was ${engine.englishFailure}", engine.englishFailure!!.contains("model missing"))
    }

    @Test fun `a missing native library also falls back`() {
        val engine = RoutingOcrEngine(Fake("en", UnsatisfiedLinkError("libonnxruntime.so")), Fake("ja"), Fake("zh"), Fake("fallback"))
        assertEquals("fallback", read(engine, SourceLang.EN))
        assertTrue(engine.englishFailure!!.contains("libonnxruntime"))
    }

    @Test fun `after one failure the broken engine is not tried again`() {
        val en = Fake("en", IllegalStateException("x"))
        val engine = RoutingOcrEngine(en, Fake("ja"), Fake("zh"), Fake("fallback"))
        read(engine, SourceLang.EN)
        read(engine, SourceLang.EN)
        assertEquals(1, en.calls)
    }

    @Test fun `cancelling is passed on and not treated as a broken engine`() {
        val fb = Fake("fallback")
        val engine = RoutingOcrEngine(Fake("en", CancellationException("stop")), Fake("ja"), Fake("zh"), fb)
        try {
            read(engine, SourceLang.EN)
            fail("expected cancellation")
        } catch (e: CancellationException) {
            assertEquals(0, fb.calls)
            assertNull(engine.englishFailure)
        }
    }

    @Test fun `chinese pages go to the chinese engine`() {
        val en = Fake("en"); val ja = Fake("ja"); val zh = Fake("zh"); val fb = Fake("fallback")
        assertEquals("zh", read(RoutingOcrEngine(en, ja, zh, fb), SourceLang.ZH))
        assertEquals(0, en.calls + ja.calls + fb.calls)
    }

    @Test fun `a chinese failure is reported, not papered over by the english fallback`() {
        val fb = Fake("fallback")
        val engine = RoutingOcrEngine(Fake("en"), Fake("ja"), Fake("zh", IllegalStateException("rec_ch missing")), fb)
        try {
            read(engine, SourceLang.ZH)
            fail("expected the failure to reach the caller")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("rec_ch missing"))
        }
        assertEquals(0, fb.calls)
        // 영어 인식에는 영향을 주지 않는다.
        assertEquals("en", read(engine, SourceLang.EN))
        assertNull(engine.englishFailure)
    }
}
