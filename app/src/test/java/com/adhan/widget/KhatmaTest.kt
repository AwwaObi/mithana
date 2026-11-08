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

    @Test fun aPlanFromAPickedPageCoversTheRestOnly() {
        val start = 300
        assertEquals(start, Khatma.plan(10, 0, start).from)
        var next = start
        for (i in 0 until 10) {
            val d = Khatma.plan(10, i, start)
            assertEquals(next, d.from)
            next = d.to + 1
        }
        assertEquals(Khatma.PAGES, next)
    }

    @Test fun pagesADayTypedInSetTheDays() {
        assertEquals(31, Khatma.daysFor(20, 0))     // 604 / 20 → 31 days, the last one shorter
        val first = Khatma.planPerDay(20, 0)
        assertEquals(0, first.from)
        assertEquals(19, first.to)
        val last = Khatma.planPerDay(20, 30)
        assertEquals(600, last.from)
        assertEquals(Khatma.PAGES - 1, last.to)
        assertEquals(31, last.day)
        assertEquals(5, Khatma.planPerDay(5, 0, 100).to - 100 + 1)
        assertEquals(Khatma.planPerDay(20, 30).to, Khatma.planPerDay(20, 99).to)
    }
}
