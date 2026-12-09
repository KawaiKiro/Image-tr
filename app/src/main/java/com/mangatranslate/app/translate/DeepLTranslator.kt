package com.mangatranslate.app.translate

import com.mangatranslate.app.model.SourceLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** DeepL API 로 한국어 번역을 한다. 이미지가 아니라 읽어낸 글자만 보낸다. */
class DeepLTranslator(
    apiKey: String,
    private val client: OkHttpClient,
    baseUrlOverride: String? = null,
    private val backoffMs: (attempt: Int) -> Long = { 1000L shl it },
) : Translator {
    private val key = apiKey.trim()
    private val baseUrl = baseUrlOverride ?: baseUrlFor(key)

    override suspend fun translate(texts: List<String>, source: SourceLang, context: String): List<String> =
        texts.chunked(MAX_TEXTS_PER_REQUEST).flatMap { chunk -> translateChunk(chunk, source, context) }

    suspend fun usage(): Usage {
        val body = send(Request.Builder().url("$baseUrl/v2/usage").get())
        return parse("usage") {
            val obj = Json.parseToJsonElement(body).jsonObject
            Usage(obj.getValue("character_count").jsonPrimitive.long, obj.getValue("character_limit").jsonPrimitive.long)
        }
    }

    private suspend fun translateChunk(texts: List<String>, source: SourceLang, context: String): List<String> {
        val payload: JsonObject = buildJsonObject {
            put("text", JsonArray(texts.map { JsonPrimitive(it) }))
            put("source_lang", source.deepl)
            put("target_lang", TARGET_LANG)
            // 품질 우선 모델을 요청한다. 그 언어 쌍에 없으면 DeepL 이 기본 모델로 번역한다.
            put("model_type", MODEL_TYPE)
            if (context.isNotEmpty()) put("context", context)
        }
        val body = send(
            Request.Builder().url("$baseUrl/v2/translate").post(payload.toString().toRequestBody(JSON_TYPE)),
        )
        val translated = parse("translations") {
            Json.parseToJsonElement(body).jsonObject.getValue("translations").jsonArray
                .map { it.jsonObject.getValue("text").jsonPrimitive.content }
        }
        if (translated.size != texts.size) {
            throw TranslateException.BadResponse("asked for ${texts.size} translations, got ${translated.size}")
        }
        return translated
    }

    private inline fun <T> parse(what: String, block: () -> T): T =
        try {
            block()
        } catch (e: Exception) {
            throw TranslateException.BadResponse("could not read $what")
        }

    /** 요청을 보내 본문을 돌려준다. 429 와 5xx, 연결 실패는 [MAX_RETRIES] 번까지 다시 시도한다. */
    private suspend fun send(builder: Request.Builder): String = withContext(Dispatchers.IO) {
        val request = builder.header("Authorization", "DeepL-Auth-Key $key").build()
        var attempt = 0
        while (true) {
            var failure: Throwable? = null
            try {
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    when {
                        response.isSuccessful -> return@withContext response.body?.string().orEmpty()
                        code == 403 -> throw TranslateException.InvalidKey()
                        code == 456 -> throw TranslateException.QuotaExceeded()
                        code == 429 || code >= 500 -> Unit
                        else -> {
                            // DeepL 이 왜 거절했는지(본문의 message)를 함께 남긴다.
                            val said = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                            throw TranslateException.BadResponse("HTTP $code ${said.take(MAX_ERROR_BODY)}".trim())
                        }
                    }
                }
            } catch (e: IOException) {
                failure = e
            }
            if (attempt >= MAX_RETRIES) throw TranslateException.Network(failure)
            delay(backoffMs(attempt))
            attempt++
        }
        @Suppress("UNREACHABLE_CODE")
        ""
    }

    companion object {
        private const val TARGET_LANG = "KO"
        private const val MODEL_TYPE = "prefer_quality_optimized"
        private const val MAX_TEXTS_PER_REQUEST = 50
        private const val MAX_RETRIES = 3
        private const val MAX_ERROR_BODY = 160
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        /** 무료 키는 `:fx` 로 끝나며 전용 주소를 쓴다. */
        fun baseUrlFor(key: String): String =
            if (key.trim().endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
    }
}
