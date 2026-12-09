package com.mangatranslate.app.translate

import com.mangatranslate.app.model.SourceLang

/** 번역 서비스. 구현을 바꿔 끼울 수 있도록 앱의 나머지는 이 인터페이스만 안다. */
interface Translator {
    /**
     * [texts] 를 한국어로 옮긴다. 결과 크기는 [texts] 와 같고 순서도 같다.
     * [context] 는 번역되지 않는 참고용 주변 글이다.
     * @throws TranslateException
     */
    suspend fun translate(texts: List<String>, source: SourceLang, context: String): List<String>
}

data class Usage(val used: Long, val limit: Long)

sealed class TranslateException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidKey : TranslateException("DeepL rejected the API key")
    class QuotaExceeded : TranslateException("DeepL character quota exceeded")
    class Network(cause: Throwable? = null) : TranslateException("DeepL could not be reached", cause)
    class BadResponse(detail: String) : TranslateException("Unexpected DeepL response: $detail")
}
