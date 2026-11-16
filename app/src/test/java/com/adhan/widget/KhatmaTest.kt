package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private fun readUpTo(last: Int) = BooleanArray(Khatma.PAGES) { it <= last }
    private val month = { i: Int -> Khatma.plan(30, i) }

    @Test fun anUnreadDayKeepsThePlanThere() {
        // Day 1 (pages 1–21) read to page 10 only; on day 3 the plan waits on day 1.
        assertEquals(0, Khatma.waitingOn(2, 30, readUpTo(9), 0, month))
        // Everything up to today's share read: nothing to wait on.
        assertNull(Khatma.waitingOn(2, 30, readUpTo(Khatma.plan(30, 1).to), 0, month))
        // On the same day nothing waits, read or not.
        assertNull(Khatma.waitingOn(0, 30, readUpTo(-1), 0, month))
    }

    @Test fun movingToTodayLeavesMissedPagesWithoutWaiting() {
        val today = Khatma.plan(30, 2)
        // «انتقل لورد اليوم» on day 3: pages before today's share are settled, and stay unread.
        assertNull(Khatma.waitingOn(2, 30, readUpTo(9), today.from, month))
        assertEquals(today.from - 10, Khatma.unread(readUpTo(9), 0, today.from - 1))
        assertEquals(10, Khatma.firstUnread(readUpTo(9), 0, today.from - 1))
        // Today's share then left unread too: on day 4 the plan waits on day 3, not day 1.
        assertEquals(2, Khatma.waitingOn(3, 30, readUpTo(9), today.from, month))
    }

    @Test fun pagesReadOutOfOrderAreKeptApart() {
        val read = readUpTo(19)
        read[300] = true  // Surat al-Kahf read in the widget, say
        assertEquals(20, Khatma.firstUnread(read, 0, Khatma.PAGES - 1))
        assertEquals(Khatma.PAGES - 21, Khatma.unread(read, 0, Khatma.PAGES - 1))
    }

    @Test fun onlyReadingOnCounts() {
        assertTrue(Khatma.follows(292, 293))  // the first page after starting at 293 (counted from 292)
        assertTrue(Khatma.follows(40, 41))
        assertTrue(Khatma.follows(40, 42))    // two pages side by side
        assertTrue(Khatma.follows(40, 39))    // a look back
        assertFalse(Khatma.follows(40, 293))  // a jump to another sura
        assertFalse(Khatma.follows(40, 30))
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
