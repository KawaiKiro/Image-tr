package com.mangatranslate.app.ocr

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TilerTest {
    @Test fun `an image no taller than one tile is a single tile`() {
        assertEquals(listOf(0..1499), Tiler.tiles(1500))
        assertEquals(listOf(0..1999), Tiler.tiles(2000))
    }

    @Test fun `a very tall image is cut into overlapping tiles that cover it`() {
        val tiles = Tiler.tiles(10_000)
        assertEquals(0, tiles.first().first)
        assertEquals(9_999, tiles.last().last)
        assertTrue(tiles.all { it.last - it.first + 1 <= Tiler.MAX_TILE })
        tiles.zipWithNext { a, b -> assertEquals(Tiler.OVERLAP, a.last - b.first + 1) }
        assertTrue(tiles.size >= 5)
    }

    @Test fun `an ordinary page is read whole, however large`() {
        assertEquals(listOf(0..2399), Tiler.plan(1600, 2400))
        assertEquals(listOf(0..5999), Tiler.plan(4000, 6000))
        assertEquals(listOf(0..2999), Tiler.plan(1000, 3000))
    }

    @Test fun `a long strip is cut into page-shaped tiles sized from its width`() {
        val tiles = Tiler.plan(800, 12_000)
        assertEquals(0, tiles.first().first)
        assertEquals(11_999, tiles.last().last)
        assertTrue(tiles.all { it.last - it.first + 1 <= 1600 })
        tiles.zipWithNext { a, b -> assertEquals(240, a.last - b.first + 1) }
    }

    @Test fun `an image without size has no tiles`() {
        assertEquals(emptyList<IntRange>(), Tiler.plan(0, 0))
        assertEquals(emptyList<IntRange>(), Tiler.plan(100, 0))
    }

    @Test fun `an empty image has no tiles`() {
        assertEquals(emptyList<IntRange>(), Tiler.tiles(0))
    }

    @Test fun `blocks are moved back to image coordinates`() {
        val merged = Tiler.merge(listOf(1700 to listOf(OcrBlock(Box(10, 50, 100, 90), listOf("HI"), 20))))
        assertEquals(listOf(OcrBlock(Box(10, 1750, 100, 1790), listOf("HI"), 20)), merged)
    }

    @Test fun `a block read in two overlapping tiles is kept once`() {
        val merged = Tiler.merge(
            listOf(
                0 to listOf(OcrBlock(Box(10, 1800, 100, 1840), listOf("HI"), 20)),
                1700 to listOf(OcrBlock(Box(10, 100, 100, 140), listOf("HI"), 20)),
            ),
        )
        assertEquals(1, merged.size)
    }

    @Test fun `a block cut off by a tile edge loses to the complete reading`() {
        val merged = Tiler.merge(
            listOf(
                0 to listOf(OcrBlock(Box(10, 1960, 100, 2000), listOf("HEL"), 20)),
                1700 to listOf(OcrBlock(Box(10, 260, 100, 340), listOf("HELLO", "WORLD"), 20)),
            ),
        )
        assertEquals(listOf(OcrBlock(Box(10, 1960, 100, 2040), listOf("HELLO", "WORLD"), 20)), merged)
    }

    @Test fun `different blocks are all kept`() {
        val merged = Tiler.merge(
            listOf(
                0 to listOf(OcrBlock(Box(10, 10, 100, 50), listOf("A1"), 20)),
                1700 to listOf(OcrBlock(Box(10, 500, 100, 540), listOf("B2"), 20)),
            ),
        )
        assertEquals(2, merged.size)
    }
}
