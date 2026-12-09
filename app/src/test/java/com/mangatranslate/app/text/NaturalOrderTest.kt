package com.mangatranslate.app.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderTest {
    @Test fun `numbers inside names are compared by value`() {
        assertEquals(
            listOf("1.jpg", "2.jpg", "10.jpg", "100.jpg"),
            listOf("10.jpg", "100.jpg", "2.jpg", "1.jpg").sortedWith(NaturalOrder),
        )
        assertEquals(
            listOf("page_9.png", "page_10.png", "page_11.png"),
            listOf("page_10.png", "page_11.png", "page_9.png").sortedWith(NaturalOrder),
        )
    }

    @Test fun `chapter then page numbers both count`() {
        assertEquals(
            listOf("ch2_p3", "ch2_p12", "ch10_p1"),
            listOf("ch10_p1", "ch2_p12", "ch2_p3").sortedWith(NaturalOrder),
        )
    }

    @Test fun `letter case is ignored`() {
        assertTrue(NaturalOrder.compare("a2.JPG", "A10.jpg") < 0)
    }

    @Test fun `leading zeros do not change the value and very long numbers do not overflow`() {
        assertTrue(NaturalOrder.compare("007", "8") < 0)
        assertTrue(NaturalOrder.compare("99999999999999999999998", "99999999999999999999999") < 0)
    }

    @Test fun `a name that is a prefix of another comes first`() {
        assertTrue(NaturalOrder.compare("page", "page1") < 0)
        assertEquals(0, NaturalOrder.compare("same.jpg", "same.jpg"))
    }
}
