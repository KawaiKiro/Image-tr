package com.mangatranslate.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BoxTest {
    @Test fun `gap between side-by-side boxes is the horizontal distance`() {
        assertEquals(5, Box(0, 0, 10, 10).gapTo(Box(15, 0, 20, 10)))
    }

    @Test fun `gap between stacked boxes is the vertical distance`() {
        assertEquals(7, Box(0, 0, 10, 10).gapTo(Box(0, 17, 10, 30)))
    }

    @Test fun `gap between overlapping boxes is zero`() {
        assertEquals(0, Box(0, 0, 10, 10).gapTo(Box(5, 5, 20, 20)))
    }

    @Test fun `inflate is clipped to the image`() {
        assertEquals(Box(0, 0, 12, 12), Box(5, 5, 10, 10).inflate(8, 12, 12))
    }

    @Test fun `union wraps both boxes`() {
        assertEquals(Box(0, 2, 30, 40), Box(0, 10, 10, 40).union(Box(5, 2, 30, 20)))
    }

    @Test fun `width and height come from the edges`() {
        val b = Box(3, 4, 13, 24)
        assertEquals(10, b.width)
        assertEquals(20, b.height)
    }
}
