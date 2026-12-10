package com.mangatranslate.app.ocr.paddle

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang
import com.mangatranslate.app.ocr.OcrEngine
import com.mangatranslate.app.ocr.Tiler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PaddleModels(val detection: ByteArray, val recognition: ByteArray)

/**
 * PP-OCR 모델(글줄 검출 + 영어 글자 인식)을 ONNX Runtime 으로 기기 안에서 돌린다.
 * 이미지는 기기 밖으로 나가지 않는다. 글줄 하나가 [OcrBlock] 하나가 되고, 말풍선으로 묶는 일은 RegionGrouper 가 한다.
 */
class PaddleOcrEngine(private val loadModels: () -> PaddleModels) : OcrEngine {

    private class Sessions(val env: OrtEnvironment, val det: OrtSession, val rec: OrtSession, val dict: List<String>)

    private val sessions: Sessions by lazy {
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(min(4, Runtime.getRuntime().availableProcessors()))
        }
        val models = loadModels()
        val rec = env.createSession(models.recognition, options)
        val dict = rec.metadata.customMetadata["character"]?.let(CtcDecoder::dictionaryFrom)
            ?: error("the recognition model carries no character list")
        Sessions(env, env.createSession(models.detection, options), rec, dict)
    }

    override suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock> = withContext(Dispatchers.Default) {
        val s = sessions
        val tiles = Tiler.plan(bitmap.width, bitmap.height)
        val perTile = tiles.map { range ->
            val whole = tiles.size == 1
            val tile = if (whole) bitmap else Bitmap.createBitmap(bitmap, 0, range.first, bitmap.width, range.count())
            try {
                range.first to readTile(s, tile)
            } finally {
                if (!whole && tile !== bitmap) tile.recycle()
            }
        }
        Tiler.merge(perTile)
    }

    private suspend fun readTile(s: Sessions, image: Bitmap): List<OcrBlock> {
        val out = ArrayList<OcrBlock>()
        for (found in detect(s, image)) {
            coroutineContext.ensureActive()
            val box = found.box
            if (box.width < MIN_BOX || box.height < MIN_BOX) continue
            val read = recognize(s, image, box)
            val text = read.text.trim()
            if (text.isEmpty() || read.confidence < MIN_CONFIDENCE) continue
            out.add(OcrBlock(box, listOf(text), (box.height * GLYPH_SHARE).roundToInt()))
        }
        return out
    }

    /** 글줄 상자를 찾는다. 긴 변이 [DET_LIMIT] 을 넘으면 줄이고, 크기는 32 의 배수로 맞춘다. */
    private fun detect(s: Sessions, image: Bitmap): List<Detected> {
        val scale = min(1f, DET_LIMIT.toFloat() / max(image.width, image.height))
        val w = max(32, ((image.width * scale) / 32f).roundToInt() * 32)
        val h = max(32, ((image.height * scale) / 32f).roundToInt() * 32)
        val scaled = Bitmap.createScaledBitmap(image, w, h, true)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== image) scaled.recycle()

        val input = TensorImage.forDetection(pixels, w, h)
        return run(s, s.det, input, longArrayOf(1, 3, h.toLong(), w.toLong())) { buffer, shape ->
            val mapH = shape[shape.size - 2].toInt()
            val mapW = shape[shape.size - 1].toInt()
            val prob = FloatArray(mapW * mapH).also { buffer.get(it) }
            DbPostProcessor.boxes(prob, mapW, mapH, image.width.toFloat() / mapW, image.height.toFloat() / mapH)
        }
    }

    /** 글줄 하나를 높이 48 로 맞춰 읽는다. */
    private fun recognize(s: Sessions, image: Bitmap, box: Box): Decoded {
        val src = Rect(max(0, box.left), max(0, box.top), min(image.width, box.right), min(image.height, box.bottom))
        if (src.width() < 2 || src.height() < 2) return Decoded("", 0f)
        val w = ceil(REC_HEIGHT.toFloat() * src.width() / src.height()).toInt().coerceIn(REC_MIN_WIDTH, REC_MAX_WIDTH)
        val line = Bitmap.createBitmap(w, REC_HEIGHT, Bitmap.Config.ARGB_8888)
        Canvas(line).drawBitmap(image, src, Rect(0, 0, w, REC_HEIGHT), Paint(Paint.FILTER_BITMAP_FLAG))
        val pixels = IntArray(w * REC_HEIGHT)
        line.getPixels(pixels, 0, w, 0, 0, w, REC_HEIGHT)
        line.recycle()

        val input = TensorImage.forRecognition(pixels, w, REC_HEIGHT)
        return run(s, s.rec, input, longArrayOf(1, 3, REC_HEIGHT.toLong(), w.toLong())) { buffer, shape ->
            val steps = shape[1].toInt()
            val classes = shape[2].toInt()
            val probs = FloatArray(steps * classes).also { buffer.get(it) }
            CtcDecoder.decode(probs, steps, classes, s.dict)
        }
    }

    private inline fun <T> run(
        s: Sessions,
        session: OrtSession,
        input: FloatArray,
        shape: LongArray,
        read: (FloatBuffer, LongArray) -> T,
    ): T {
        OnnxTensor.createTensor(s.env, FloatBuffer.wrap(input), shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                val output = result[0] as OnnxTensor
                return read(output.floatBuffer, output.info.shape)
            }
        }
    }

    companion object {
        /** 검출에 쓰는 이미지의 긴 변 한도. */
        const val DET_LIMIT = 1600
        const val REC_HEIGHT = 48
        const val REC_MIN_WIDTH = 16
        const val REC_MAX_WIDTH = 1200
        const val MIN_BOX = 8
        /** 이보다 자신 없는 글줄은 버린다. 그림이나 효과음을 글로 잘못 읽은 경우가 대부분이다. */
        const val MIN_CONFIDENCE = 0.7f
        /** 검출 상자는 글자보다 넉넉하다. 실제 글자 높이는 상자 높이의 이 정도다. */
        const val GLYPH_SHARE = 0.75f

        fun fromAssets(context: Context): PaddleOcrEngine = PaddleOcrEngine {
            val assets = context.applicationContext.assets
            PaddleModels(
                assets.open("ocr/det.onnx").use { it.readBytes() },
                assets.open("ocr/rec_en.onnx").use { it.readBytes() },
            )
        }
    }
}
