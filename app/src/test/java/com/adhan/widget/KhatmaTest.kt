package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class KhatmaTest {
    @Test fun aMonthIsAboutTwentyPagesADayAndCoversAll() {
        val first = Khatma.plan(30, 0)
        assertEquals(0, first.from)
        assertEquals(20, first.to)  // pages 1 to 21
        var next = 0
        for (i in 0 until 30) {
            val d = Khatma.plan(30, i)
            assertEquals(next, d.from)  // no page skipped or read twice
            next = d.to + 1
        }
        assertEquals(Khatma.PAGES, next)
    }

    @Test fun lateDaysStayOnTheLastShare() {
        assertEquals(Khatma.plan(7, 6).to, Khatma.plan(7, 40).to)
    }
}
