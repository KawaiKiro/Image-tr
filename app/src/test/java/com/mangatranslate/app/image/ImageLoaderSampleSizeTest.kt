package com.mangatranslate.app.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageLoaderSampleSizeTest {
    @Test fun `ordinary pages are read at full size`() {
        assertEquals(1, ImageLoader.sampleSizeFor(1600L * 2400))
        assertEquals(1, ImageLoader.sampleSizeFor(ImageLoader.MAX_PIXELS))
    }

    @Test fun `huge images are shrunk until they fit in memory`() {
        val pixels = 8000L * 20000
        val sample = ImageLoader.sampleSizeFor(pixels)
        assertEquals(2, sample)
        assertTrue(pixels / (sample.toLong() * sample) <= ImageLoader.MAX_PIXELS)
        assertEquals(4, ImageLoader.sampleSizeFor(20000L * 30000))
    }
}
