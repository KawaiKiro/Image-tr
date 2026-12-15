package com.mangatranslate.app.translate

import com.mangatranslate.app.model.SourceLang
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class DeepLTranslatorTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { runCatching { server.shutdown() } }

    private fun translator(key: String = "abc:fx") = DeepLTranslator(
        apiKey = key,
        client = OkHttpClient(),
        baseUrlOverride = server.url("/").toString().trimEnd('/'),
        backoffMs = { 0L },
    )

    /** 요청이 오지 않았으면 끝없이 기다리지 않고 실패한다. */
    private fun takeRequest(): RecordedRequest =
        server.takeRequest(2, java.util.concurrent.TimeUnit.SECONDS) ?: throw AssertionError("no request was sent")

    private fun ok(vararg texts: String) = MockResponse().setBody(
        """{"translations":[${texts.joinToString(",") { """{"detected_source_language":"EN","text":"$it"}""" }}]}""",
    )

    private inline fun <reified T : TranslateException> expect(block: () -> Unit) {
        try {
            block()
            fail("expected ${T::class.simpleName}")
        } catch (e: TranslateException) {
            assertTrue("got ${e::class.simpleName}", e is T)
        }
    }

    @Test fun `free keys go to the free host and others to the pro host`() {
        assertEquals("https://api-free.deepl.com", DeepLTranslator.baseUrlFor("abc:fx"))
        assertEquals("https://api.deepl.com", DeepLTranslator.baseUrlFor("abc"))
        assertEquals("https://api-free.deepl.com", DeepLTranslator.baseUrlFor("  abc:fx\n"))
    }

    @Test fun `request carries the trimmed key, languages, texts and context`() = runBlocking {
        server.enqueue(ok("안녕", "잘 가"))

        val result = translator(" abc:fx\n").translate(listOf("Hello", "Bye"), SourceLang.EN, "Hello\nBye")

        assertEquals(listOf("안녕", "잘 가"), result)
        val req = takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v2/translate", req.path)
        assertEquals("DeepL-Auth-Key abc:fx", req.getHeader("Authorization"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(listOf("Hello", "Bye"), body["text"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("EN", body["source_lang"]!!.jsonPrimitive.content)
        assertEquals("KO", body["target_lang"]!!.jsonPrimitive.content)
        assertEquals("Hello\nBye", body["context"]!!.jsonPrimitive.content)
    }

    @Test fun `asks for the quality model and lets DeepL fall back when it is unavailable`() = runBlocking {
        server.enqueue(ok("안녕"))
        translator().translate(listOf("Hello"), SourceLang.EN, "")
        val body = Json.parseToJsonElement(takeRequest().body.readUtf8()).jsonObject
        assertEquals("prefer_quality_optimized", body["model_type"]!!.jsonPrimitive.content)
    }

    @Test fun `japanese source is sent as JA`() = runBlocking {
        server.enqueue(ok("안녕"))
        translator().translate(listOf("こんにちは"), SourceLang.JA, "")
        val body = Json.parseToJsonElement(takeRequest().body.readUtf8()).jsonObject
        assertEquals("JA", body["source_lang"]!!.jsonPrimitive.content)
    }

    @Test fun `chinese source is sent as ZH`() = runBlocking {
        server.enqueue(ok("안녕"))
        translator().translate(listOf("你好"), SourceLang.ZH, "")
        val body = Json.parseToJsonElement(takeRequest().body.readUtf8()).jsonObject
        assertEquals("ZH", body["source_lang"]!!.jsonPrimitive.content)
        assertEquals("KO", body["target_lang"]!!.jsonPrimitive.content)
    }

    @Test fun `more than fifty texts are sent in chunks and come back in order`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val texts = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["text"]!!.jsonArray
                return ok(*texts.map { "T-" + it.jsonPrimitive.content }.toTypedArray())
            }
        }
        val input = (1..120).map { "s$it" }

        val result = translator().translate(input, SourceLang.EN, "")

        assertEquals(input.map { "T-$it" }, result)
        assertEquals(3, server.requestCount)
    }

    @Test fun `403 means the key is invalid and is not retried`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))
        expect<TranslateException.InvalidKey> { translator().translate(listOf("a"), SourceLang.EN, "") }
        assertEquals(1, server.requestCount)
    }

    @Test fun `456 means the quota is used up and is not retried`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(456))
        expect<TranslateException.QuotaExceeded> { translator().translate(listOf("a"), SourceLang.EN, "") }
        assertEquals(1, server.requestCount)
    }

    @Test fun `429 is retried until it succeeds`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(ok("가"))
        assertEquals(listOf("가"), translator().translate(listOf("a"), SourceLang.EN, ""))
        assertEquals(3, server.requestCount)
    }

    @Test fun `a server error gives up after three retries`() = runBlocking {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(500)) }
        expect<TranslateException.Network> { translator().translate(listOf("a"), SourceLang.EN, "") }
        assertEquals(4, server.requestCount)
    }

    @Test fun `an unreachable server is a network failure`() = runBlocking {
        val t = translator()
        server.shutdown()
        expect<TranslateException.Network> { t.translate(listOf("a"), SourceLang.EN, "") }
    }

    @Test fun `a different number of translations is a bad response`() = runBlocking {
        server.enqueue(ok("하나"))
        expect<TranslateException.BadResponse> { translator().translate(listOf("a", "b"), SourceLang.EN, "") }
    }

    @Test fun `a body that is not the expected json is a bad response`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>oops</html>"))
        expect<TranslateException.BadResponse> { translator().translate(listOf("a"), SourceLang.EN, "") }
    }

    @Test fun `a rejected request says what DeepL answered`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"message":"Value for 'model_type' not supported."}"""))
        try {
            translator().translate(listOf("a"), SourceLang.EN, "")
            fail("expected BadResponse")
        } catch (e: TranslateException) {
            assertTrue(e is TranslateException.BadResponse)
            assertTrue("message was ${e.message}", e.message!!.contains("HTTP 400"))
            assertTrue("message was ${e.message}", e.message!!.contains("model_type"))
        }
        assertEquals(1, server.requestCount)
    }

    @Test fun `no texts means no request`() = runBlocking {
        assertEquals(emptyList<String>(), translator().translate(emptyList(), SourceLang.EN, ""))
        assertEquals(0, server.requestCount)
    }

    @Test fun `usage reads the character count and limit`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"character_count":5,"character_limit":500000}"""))
        assertEquals(Usage(5, 500000), translator().usage())
        val req = takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/v2/usage", req.path)
        assertEquals("DeepL-Auth-Key abc:fx", req.getHeader("Authorization"))
    }
}
