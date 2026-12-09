package com.mangatranslate.app.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 고른 이미지를 읽는다. 원본 파일은 읽기만 한다. */
class ImageLoader(private val context: Context) {

    /** 읽을 수 없으면 null. EXIF 회전을 적용하고, 너무 크면 줄여 읽는다. */
    suspend fun load(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // 크기만 읽을 때 decodeStream 은 언제나 null 을 돌려준다. 성공 여부는 outWidth/outHeight 로 판단한다.
            val stream = open(uri) ?: return@withContext null
            stream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSizeFor(bounds.outWidth.toLong() * bounds.outHeight)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = open(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@withContext null
            upright(decoded, orientationOf(uri))
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    private fun open(uri: Uri) = context.contentResolver.openInputStream(uri)

    private fun orientationOf(uri: Uri): Int =
        open(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

    private fun upright(bitmap: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return bitmap
        }
        val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        if (turned !== bitmap) bitmap.recycle()
        return turned
    }

    companion object {
        const val MAX_PIXELS = 40_000_000L

        /** 픽셀 수가 [MAX_PIXELS] 이하가 되는 가장 작은 2의 거듭제곱 축소 배율. */
        fun sampleSizeFor(pixels: Long): Int {
            var sample = 1
            while (pixels / (sample.toLong() * sample) > MAX_PIXELS) sample *= 2
            return sample
        }
    }
}
