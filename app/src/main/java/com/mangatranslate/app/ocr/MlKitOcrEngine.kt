package com.mangatranslate.app.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang
import kotlinx.coroutines.tasks.await

/** 기기 안에서 도는 ML Kit 글자 인식. 이미지는 기기 밖으로 나가지 않는다. */
class MlKitOcrEngine : OcrEngine {
    private val latin: TextRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val japanese: TextRecognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }

    override suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock> {
        val recognizer = if (lang == SourceLang.JA) japanese else latin
        val tiles = Tiler.plan(bitmap.width, bitmap.height)
        val perTile = tiles.map { range ->
            val whole = tiles.size == 1
            val tile = if (whole) bitmap else Bitmap.createBitmap(bitmap, 0, range.first, bitmap.width, range.count())
            try {
                val text = recognizer.process(InputImage.fromBitmap(tile, 0)).await()
                range.first to text.textBlocks.mapNotNull { toBlock(it, lang) }
            } finally {
                if (!whole && tile !== bitmap) tile.recycle()
            }
        }
        return Tiler.merge(perTile)
    }

    private fun toBlock(block: Text.TextBlock, lang: SourceLang): OcrBlock? {
        val box = block.boundingBox?.toBox() ?: return null
        val lines = block.lines.mapNotNull { line -> line.boundingBox?.let { RawLine(it.toBox(), line.text) } }
        return BlockBuilder.build(box, lines, lang)
    }

    private fun Rect.toBox() = Box(left, top, right, bottom)
}
