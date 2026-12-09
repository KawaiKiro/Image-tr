package com.mangatranslate.app.image

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ImageLoaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()
    private val loader = ImageLoader(context)

    /** 왼쪽 위만 빨갛고 나머지는 흰 그림. 회전 여부를 알아볼 수 있다. */
    private fun picture(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            for (y in 0 until height / 2) for (x in 0 until width / 2) setPixel(x, y, Color.RED)
        }

    private fun encode(bitmap: Bitmap, format: Bitmap.CompressFormat): ByteArray =
        ByteArrayOutputStream().also { bitmap.compress(format, 100, it) }.toByteArray()

    /** 사진 선택기가 주는 주소처럼, 열 때마다 새 스트림을 주는 주소를 만든다. */
    private fun picked(name: String, bytes: ByteArray): Uri {
        val uri = Uri.parse("content://media/picker/0/$name")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(bytes) }
        return uri
    }

    @Test fun `an ordinary png is loaded at its full size`() = runBlocking {
        val uri = picked("page.png", encode(picture(300, 200), Bitmap.CompressFormat.PNG))

        val loaded = loader.load(uri)

        assertNotNull("a readable image must load", loaded)
        assertEquals(300, loaded!!.width)
        assertEquals(200, loaded.height)
        assertEquals(Color.RED, loaded.getPixel(10, 10))
        assertEquals(Color.WHITE, loaded.getPixel(290, 190))
    }

    @Test fun `an ordinary jpeg is loaded at its full size`() = runBlocking {
        val uri = picked("page.jpg", encode(picture(320, 480), Bitmap.CompressFormat.JPEG))

        val loaded = loader.load(uri)

        assertNotNull("a readable image must load", loaded)
        assertEquals(320, loaded!!.width)
        assertEquals(480, loaded.height)
    }

    @Test fun `a photo stored sideways is turned upright`() = runBlocking {
        val file = File(tmp.root, "sideways.jpg")
        file.writeBytes(encode(picture(300, 200), Bitmap.CompressFormat.JPEG))
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val uri = picked("sideways.jpg", file.readBytes())

        val loaded = loader.load(uri)

        assertNotNull(loaded)
        assertEquals(200, loaded!!.width)
        assertEquals(300, loaded.height)
        // 시계 방향으로 90도 돌리면 왼쪽 위의 빨간 칸이 오른쪽 위로 간다.
        val topRight = loaded.getPixel(190, 10)
        assertEquals(true, Color.red(topRight) > 200 && Color.green(topRight) < 80)
    }

    @Test fun `bytes that are not an image give null`() = runBlocking {
        assertNull(loader.load(picked("broken.jpg", "not an image at all".toByteArray())))
    }

    @Test fun `an address that cannot be opened gives null`() = runBlocking {
        assertNull(loader.load(Uri.parse("content://media/picker/0/missing.jpg")))
    }
}
