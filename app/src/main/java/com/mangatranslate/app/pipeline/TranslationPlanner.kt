package com.mangatranslate.app.pipeline

import com.mangatranslate.app.model.Placement
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.model.TextRegion
import com.mangatranslate.app.text.TextCleaner
import com.mangatranslate.app.translate.TranslateException
import com.mangatranslate.app.translate.Translator

/** 한 페이지의 말풍선들을 다듬어 한 번에 번역하고, 번역문을 넣을 자리를 정한다. */
object TranslationPlanner {
    /** @throws TranslateException 번역기가 실패했거나 개수가 맞지 않을 때 */
    suspend fun plan(regions: List<TextRegion>, lang: SourceLang, t: Translator): List<Placement> {
        val sources = regions.map { it to TextCleaner.clean(it.lines, lang) }.filter { it.second.isNotEmpty() }
        if (sources.isEmpty()) return emptyList()

        val texts = sources.map { it.second }
        val translated = t.translate(texts, lang, texts.joinToString("\n"))
        if (translated.size != texts.size) {
            throw TranslateException.BadResponse("asked for ${texts.size} translations, got ${translated.size}")
        }
        return sources.zip(translated)
            .filter { (_, ko) -> ko.isNotBlank() }
            .map { (source, ko) -> Placement(source.first.box, ko.trim(), source.first.lineHeight) }
    }
}
