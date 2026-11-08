package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class KhatmaWidgetTest {
    private val h = 3_600_000L

    @Test fun fiveSharesCoverTheDayOnce() {
        // A month's plan: about 20 pages a day.
        val shares = (0..4).map { KhatmaPageWidget.share(40, 59, it) }
        assertEquals((40..59).toList(), shares.flatMap { it.toList() })
        assertEquals(listOf(4, 4, 4, 4, 4), shares.map { it.count() })
    }

    @Test fun fewPagesLeaveSomeSharesEmpty() {
        val shares = (0..4).map { KhatmaPageWidget.share(0, 2, it) }
        assertEquals((0..2).toList(), shares.flatMap { it.toList() })
    }

    @Test fun theShareFollowsThePrayer() {
        val times = longArrayOf(4 * h, 5 * h, 12 * h, 15 * h, 18 * h, 19 * h)
        assertEquals(-1, KhatmaPageWidget.currentShare(times, 3 * h))
        assertEquals(0, KhatmaPageWidget.currentShare(times, 4 * h))
        assertEquals(0, KhatmaPageWidget.currentShare(times, 11 * h))
        assertEquals(1, KhatmaPageWidget.currentShare(times, 12 * h))
        assertEquals(4, KhatmaPageWidget.currentShare(times, 23 * h))
    }

    @Test fun anExcerptEndsAtASentence() {
        val text = "الجملة الأولى. الجملة الثانية طويلة جداً جداً"
        assertEquals("الجملة الأولى. …", KhatmaPageWidget.excerpt(text, 30))
        assertEquals("قصير", KhatmaPageWidget.excerpt("قصير", 30))
    }
}
