package com.mangatranslate.app.ocr

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.SourceLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlockBuilderTest {
    @Test fun `horizontal lines keep their order and use the median line height`() {
        val block = BlockBuilder.build(
            Box(0, 0, 200, 90),
            listOf(
                RawLine(Box(0, 0, 200, 20), "ONE"),
                RawLine(Box(0, 30, 200, 54), "TWO"),
                RawLine(Box(0, 60, 200, 90), "THREE"),
            ),
            SourceLang.EN,
        )!!
        assertEquals(listOf("ONE", "TWO", "THREE"), block.lines)
        assertEquals(24, block.lineHeight)
        assertEquals(Box(0, 0, 200, 90), block.box)
    }

    @Test fun `vertical japanese columns are read right to left and use the column width`() {
        val block = BlockBuilder.build(
            Box(0, 0, 100, 300),
            listOf(
                RawLine(Box(0, 0, 30, 300), "ひだり"),
                RawLine(Box(70, 0, 100, 280), "みぎ"),
                RawLine(Box(35, 0, 65, 290), "まんなか"),
            ),
            SourceLang.JA,
        )!!
        assertEquals(listOf("みぎ", "まんなか", "ひだり"), block.lines)
        assertEquals(30, block.lineHeight)
    }

    @Test fun `horizontal japanese lines are left as they came`() {
        val block = BlockBuilder.build(
            Box(0, 0, 300, 70),
            listOf(RawLine(Box(0, 0, 300, 30), "うえ"), RawLine(Box(0, 40, 300, 70), "した")),
            SourceLang.JA,
        )!!
        assertEquals(listOf("うえ", "した"), block.lines)
        assertEquals(30, block.lineHeight)
    }

    @Test fun `a block without lines is dropped`() {
        assertNull(BlockBuilder.build(Box(0, 0, 10, 10), emptyList(), SourceLang.EN))
    }
}
