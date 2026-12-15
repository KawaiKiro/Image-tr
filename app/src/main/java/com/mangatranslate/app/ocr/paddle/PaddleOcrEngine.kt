package com.mangatranslate.app.ocr.paddle

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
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

/**
 * PP-OCR 모델(글줄 검출 + 언어별 글자 인식)을 ONNX Runtime 으로 기기 안에서 돌린다.
 * [loadModel] 은 모델 파일 이름을 받아 그 내용을 돌려준다.
 * 이미지는 기기 밖으로 나가지 않는다. 글줄 하나가 [OcrBlock] 하나가 되고, 말풍선으로 묶는 일은 RegionGrouper 가 한다.
 */
class PaddleOcrEngine(private val loadModel: (name: String) -> ByteArray) : OcrEngine {

    private class Recognizer(val session: OrtSession, val dict: List<String>)

    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val options: OrtSession.SessionOptions by lazy {
        OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(min(4, Runtime.getRuntime().availableProcessors()))
        }
    }

    /** 글줄 검출 모델. 모든 언어가 함께 쓴다. */
    private val detector: OrtSession by lazy { env.createSession(loadModel(DETECTION_MODEL), options) }

    /** 언어별 글자 인식 모델. 처음 쓰일 때 불러온다. */
    private val recognizers = HashMap<SourceLang, Recognizer>()

    private fun recognizerFor(lang: SourceLang): Recognizer = synchronized(recognizers) {
        recognizers.getOrPut(lang) {
            val name = RECOGNITION_MODELS[lang] ?: error("no recognition model for $lang")
            val session = env.createSession(loadModel(name), options)
            val dict = session.metadata.customMetadata["character"]?.let(CtcDecoder::dictionaryFrom)
                ?: error("$name carries no character list")
            Recognizer(session, dict)
        }
    }

    override suspend fun read(bitmap: Bitmap, lang: SourceLang): List<OcrBlock> = withContext(Dispatchers.Default) {
        val recognizer = recognizerFor(lang)
        val tiles = Tiler.plan(bitmap.width, bitmap.height)
        val perTile = tiles.map { range ->
            val whole = tiles.size == 1
            val tile = if (whole) bitmap else Bitmap.createBitmap(bitmap, 0, range.first, bitmap.width, range.count())
            try {
                range.first to readTile(recognizer, tile, lang)
            } finally {
                if (!whole && tile !== bitmap) tile.recycle()
            }
        }
        Tiler.merge(perTile)
    }

    private suspend fun readTile(recognizer: Recognizer, image: Bitmap, lang: SourceLang): List<OcrBlock> {
        val out = ArrayList<OcrBlock>()
        for (found in detect(image)) {
            coroutineContext.ensureActive()
            val box = found.box
            if (box.width < MIN_BOX || box.height < MIN_BOX) continue
            // 중국어의 세로 글줄은 눕혀서 읽는다. 영어 페이지의 세로로 긴 상자는 대개 효과음이라 그대로 둔다.
            val column = lang == SourceLang.ZH && box.height >= VERTICAL_RATIO * box.width
            val read = recognize(recognizer, image, box, column)
            val text = read.text.trim()
            if (text.isEmpty() || read.confidence < MIN_CONFIDENCE) continue
            val thickness = if (column) box.width else box.height
            out.add(OcrBlock(box, listOf(text), (thickness * GLYPH_SHARE).roundToInt()))
        }
        return out
    }

    /** 글줄 상자를 찾는다. 긴 변이 [DET_LIMIT] 을 넘으면 줄이고, 크기는 32 의 배수로 맞춘다. */
    private fun detect(image: Bitmap): List<Detected> {
        val scale = min(1f, DET_LIMIT.toFloat() / max(image.width, image.height))
        val w = max(32, ((image.width * scale) / 32f).roundToInt() * 32)
        val h = max(32, ((image.height * scale) / 32f).roundToInt() * 32)
        val scaled = Bitmap.createScaledBitmap(image, w, h, true)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== image) scaled.recycle()

        val input = TensorImage.forDetection(pixels, w, h)
        return run(detector, input, longArrayOf(1, 3, h.toLong(), w.toLong())) { buffer, shape ->
            val mapH = shape[shape.size - 2].toInt()
            val mapW = shape[shape.size - 1].toInt()
            val prob = FloatArray(mapW * mapH).also { buffer.get(it) }
            DbPostProcessor.boxes(prob, mapW, mapH, image.width.toFloat() / mapW, image.height.toFloat() / mapH)
        }
    }

    /**
     * 글줄 하나를 높이 48 로 맞춰 읽는다.
     * [column] 이면 세로 글줄이다. 시계 반대 방향으로 90도 돌려, 위에서 아래로 읽던 글이 왼쪽에서 오른쪽으로 가게 한다.
     */
    private fun recognize(recognizer: Recognizer, image: Bitmap, box: Box, column: Boolean): Decoded {
        val src = Rect(max(0, box.left), max(0, box.top), min(image.width, box.right), min(image.height, box.bottom))
        if (src.width() < 2 || src.height() < 2) return Decoded("", 0f)
        val lineW = if (column) src.height() else src.width()
        val lineH = if (column) src.width() else src.height()
        val w = ceil(REC_HEIGHT.toFloat() * lineW / lineH).toInt().coerceIn(REC_MIN_WIDTH, REC_MAX_WIDTH)
        val line = Bitmap.createBitmap(w, REC_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(line)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (column) {
            // 원본의 (x, y) 를 (y, 폭 - x) 로 옮긴 뒤 목표 크기에 맞춘다.
            val m = Matrix()
            m.postTranslate(-src.left.toFloat(), -src.top.toFloat())
            m.postRotate(-90f)
            m.postTranslate(0f, src.width().toFloat())
            m.postScale(w.toFloat() / src.height(), REC_HEIGHT.toFloat() / src.width())
            canvas.clipRect(0, 0, w, REC_HEIGHT)
            canvas.drawBitmap(image, m, paint)
        } else {
            canvas.drawBitmap(image, src, Rect(0, 0, w, REC_HEIGHT), paint)
        }
        val pixels = IntArray(w * REC_HEIGHT)
        line.getPixels(pixels, 0, w, 0, 0, w, REC_HEIGHT)
        line.recycle()

        val input = TensorImage.forRecognition(pixels, w, REC_HEIGHT)
        return run(recognizer.session, input, longArrayOf(1, 3, REC_HEIGHT.toLong(), w.toLong())) { buffer, shape ->
            val steps = shape[1].toInt()
            val classes = shape[2].toInt()
            val probs = FloatArray(steps * classes).also { buffer.get(it) }
            CtcDecoder.decode(probs, steps, classes, recognizer.dict)
        }
    }

    private inline fun <T> run(
        session: OrtSession,
        input: FloatArray,
        shape: LongArray,
        read: (FloatBuffer, LongArray) -> T,
    ): T {
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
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
        /** 높이가 폭의 이 배수 이상이면 세로 글줄로 본다. */
        const val VERTICAL_RATIO = 1.5f
        const val DETECTION_MODEL = "det.onnx"
        /** 중국어 모델(PP-OCRv5)은 간체와 번체를 모두 읽는다. */
        val RECOGNITION_MODELS = mapOf(SourceLang.EN to "rec_en.onnx", SourceLang.ZH to "rec_ch.onnx")

        fun fromAssets(context: Context): PaddleOcrEngine {
            val assets = context.applicationContext.assets
            return PaddleOcrEngine { name -> assets.open("ocr/$name").use { it.readBytes() } }
        }
    }
}
