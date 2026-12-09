package com.mangatranslate.app.image

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.mangatranslate.app.pipeline.PageSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** 번역본을 새 파일로 저장한다. 원본은 건드리지 않는다. */
class ImageSaver(private val context: Context) : PageSaver {

    /** `Pictures/MangaTranslate/<outDir>/<name>.jpg` 로 저장하고 그 주소를 돌려준다. */
    override suspend fun save(bitmap: Bitmap, outDir: String, name: String): Uri = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveToGallery(bitmap, outDir, name)
        else saveToAppFolder(bitmap, outDir, name)
    }

    private fun saveToGallery(bitmap: Bitmap, outDir: String, name: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER/$outDir")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("could not create the output image")
        try {
            resolver.openOutputStream(uri)?.use { write(bitmap, it) } ?: throw IOException("could not open the output image")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    /** 안드로이드 9 이하: 저장소 권한 없이 쓸 수 있는 앱 전용 사진 폴더에 저장한다. */
    private fun saveToAppFolder(bitmap: Bitmap, outDir: String, name: String): Uri {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "$FOLDER/$outDir")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("could not create ${dir.path}")
        val file = File(dir, "$name.jpg")
        file.outputStream().use { write(bitmap, it) }
        return Uri.fromFile(file)
    }

    private fun write(bitmap: Bitmap, out: java.io.OutputStream) {
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) throw IOException("could not encode the image")
    }

    companion object {
        const val FOLDER = "MangaTranslate"
        const val JPEG_QUALITY = 92
    }
}
