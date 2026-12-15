package com.mangatranslate.app.text

import com.mangatranslate.app.model.Box
import com.mangatranslate.app.model.OcrBlock
import com.mangatranslate.app.model.SourceLang.EN
import com.mangatranslate.app.model.SourceLang.JA
import com.mangatranslate.app.model.SourceLang.ZH
import org.junit.Assert.assertEquals
import org.junit.Test

class RegionGrouperTest {
    private fun block(l: Int, t: Int, r: Int, b: Int, vararg lines: String, lh: Int = 20) =
        OcrBlock(Box(l, t, r, b), lines.toList(), lh)

    @Test fun `blocks half a line apart become one region`() {
        val regions = RegionGrouper.group(
            listOf(block(100, 100, 200, 140, "HELLO"), block(110, 150, 190, 190, "THERE")), EN,
        )
        assertEquals(1, regions.size)
        assertEquals(Box(100, 100, 200, 190), regions[0].box)
        assertEquals(listOf("HELLO", "THERE"), regions[0].lines)
        assertEquals(20, regions[0].lineHeight)
    }

    @Test fun `blocks two lines apart stay separate`() {
        val regions = RegionGrouper.group(
            listOf(block(100, 100, 200, 140, "HELLO"), block(110, 180, 190, 220, "THERE")), EN,
        )
        assertEquals(2, regions.size)
    }

    @Test fun `merging is transitive and keeps top-to-bottom line order`() {
        val regions = RegionGrouper.group(
            listOf(
                block(100, 190, 200, 230, "THREE"),
                block(100, 100, 200, 140, "ONE"),
                block(100, 145, 200, 185, "TWO"),
            ),
            EN,
        )
        assertEquals(1, regions.size)
        assertEquals(listOf("ONE", "TWO", "THREE"), regions[0].lines)
    }

    @Test fun `regions without letters or digits are dropped`() {
        val regions = RegionGrouper.group(
            listOf(block(0, 0, 50, 20, "..."), block(300, 300, 350, 320, "—"), block(600, 600, 700, 640, "?!")), EN,
        )
        assertEquals(emptyList<Any>(), regions)
    }

    @Test fun `a single stray letter is noise in english but text in japanese`() {
        val stray = listOf(block(0, 0, 20, 20, "l"))
        assertEquals(0, RegionGrouper.group(stray, EN).size)
        assertEquals(1, RegionGrouper.group(listOf(block(0, 0, 20, 20, "え")), JA).size)
    }

    @Test fun `english reads rows top to bottom and left to right`() {
        val regions = RegionGrouper.group(
            listOf(
                block(10, 300, 110, 350, "BOTTOM"),
                block(300, 10, 400, 60, "RIGHT TOP"),
                block(10, 20, 110, 70, "LEFT TOP"),
            ),
            EN,
        )
        assertEquals(listOf("LEFT TOP", "RIGHT TOP", "BOTTOM"), regions.map { it.lines.single() })
    }

    @Test fun `japanese reads rows top to bottom and right to left`() {
        val regions = RegionGrouper.group(
            listOf(
                block(10, 300, 110, 350, "した"),
                block(10, 20, 110, 70, "ひだり"),
                block(300, 10, 400, 60, "みぎ"),
            ),
            JA,
        )
        assertEquals(listOf("みぎ", "ひだり", "した"), regions.map { it.lines.single() })
    }

    @Test fun `site names and addresses are credits, not dialogue`() {
        for (credit in listOf("ichigo.moe gemini-flash", "www.example.com", "https://x.y/z", "READ AT MANGA-SITE.NET", "@some_artist")) {
            assertEquals("for $credit", emptyList<Any>(), RegionGrouper.group(listOf(block(0, 0, 300, 30, credit)), EN))
        }
    }

    @Test fun `ordinary sentences with dots are still dialogue`() {
        for (line in listOf("WAIT.WHAT?", "MR.KIM IS HERE.", "NO.535", "I...I CAN'T.", "E-MAIL ME AT ONCE")) {
            assertEquals("for $line", 1, RegionGrouper.group(listOf(block(0, 0, 300, 30, line)), EN).size)
        }
    }

    @Test fun `chinese vertical columns are read right to left whatever their length`() {
        // 세로 글줄 세 개(폭 40). 마지막(왼쪽) 줄은 두 글자뿐이라 위쪽에 짧게 걸려 있다.
        val regions = RegionGrouper.group(
            listOf(
                block(100, 50, 140, 130, "了。", lh = 30),
                block(190, 50, 230, 400, "我們打算把她", lh = 30),
                block(145, 50, 185, 380, "交給魔王審問", lh = 30),
            ),
            ZH,
        )
        assertEquals(1, regions.size)
        assertEquals(listOf("我們打算把她", "交給魔王審問", "了。"), regions[0].lines)
    }

    @Test fun `chinese horizontal lines are read top to bottom`() {
        val regions = RegionGrouper.group(
            listOf(
                block(100, 140, 360, 180, "就对她心软了？", lh = 30),
                block(100, 60, 260, 100, "别告诉我", lh = 30),
                block(100, 100, 380, 140, "你因为同样是人类", lh = 30),
            ),
            ZH,
        )
        assertEquals(listOf("别告诉我", "你因为同样是人类", "就对她心软了？"), regions.single().lines)
    }

    @Test fun `a single chinese character is dialogue`() {
        assertEquals(1, RegionGrouper.group(listOf(block(0, 0, 40, 40, "啊")), ZH).size)
    }

    @Test fun `no blocks give no regions`() {
        assertEquals(emptyList<Any>(), RegionGrouper.group(emptyList(), EN))
    }
}
