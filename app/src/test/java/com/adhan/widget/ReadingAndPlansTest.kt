package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pages read with two side by side (M33), a plan longer than the pages left (M30), counts at their limit (M34), old weather (M37). */
class ReadingAndPlansTest {
    // ---- M33 ----

    @Test fun onePageAtATimeCountsTheOneLeftBehind() {
        assertEquals(4..4, ReadingLog.pagesRead(4, 4, 5, 5))
    }

    @Test fun twoPagesTurnedTogetherCountBoth() {
        assertEquals(0..1, ReadingLog.pagesRead(0, 1, 2, 3))
        assertEquals(2..3, ReadingLog.pagesRead(2, 3, 4, 5))
    }

    @Test fun aPageThatRunsOnCountsAsBefore() {
        // A screen from the end of page 5 into 6, then 6 into 7: page 6 counts once 7 shows, and 5
        // with it. It was left out before (6..6), taking the screen before to have counted it: with
        // more than a page on each screen that one had not, and most pages were never counted.
        assertEquals(5..6, ReadingLog.pagesRead(5, 6, 6, 7))
        assertEquals(5..5, ReadingLog.pagesRead(5, 5, 5, 6))
        assertEquals(5..5, ReadingLog.pagesRead(5, 6, 6, 6))
    }

    @Test fun aScreenOfSeveralPagesCountsThemAll() {
        assertEquals(5..7, ReadingLog.pagesRead(5, 7, 7, 10))
        assertEquals(5..7, ReadingLog.pagesRead(5, 7, 8, 10))
        // Page 7 goes on past the new screen.
        assertEquals(5..6, ReadingLog.pagesRead(5, 7, 7, 7))
    }

    @Test fun jumpsAndGoingBackCountNothing() {
        assertTrue(ReadingLog.pagesRead(4, 4, 10, 10).isEmpty())
        assertTrue(ReadingLog.pagesRead(5, 5, 4, 4).isEmpty())
        assertTrue(ReadingLog.pagesRead(-1, -1, 0, 1).isEmpty())
        assertTrue(ReadingLog.pagesRead(5, 7, 9, 11).isEmpty())
        assertTrue(ReadingLog.pagesRead(7, 10, 5, 7).isEmpty())
        // The same screen, told again.
        assertTrue(ReadingLog.pagesRead(5, 7, 5, 7).isEmpty())
    }

    @Test fun theLastPageCountsWhenReadingReachesIt() {
        assertEquals(602..603, ReadingLog.pagesRead(602, 602, 603, 603))
        assertEquals(602..603, ReadingLog.pagesRead(602, 602, 602, 603))
        assertEquals(600..603, ReadingLog.pagesRead(600, 601, 602, 603))
        // Not when jumped to.
        assertTrue(ReadingLog.pagesRead(10, 10, 603, 603).isEmpty())
    }

    // ---- M30 ----

    @Test fun planTakesNoMoreDaysThanPagesLeft() {
        assertEquals(365, Khatma.maxDays(0))
        assertEquals(1, Khatma.maxDays(603))
        assertEquals(14, Khatma.maxDays(590))
    }

    @Test fun planAtItsLongestReadsEachPageOnce() {
        val from = 598
        val days = Khatma.maxDays(from)
        val pages = (0 until days).flatMap { Khatma.plan(days, it, from).let { d -> (d.from..d.to).toList() } }
        assertEquals((598..603).toList(), pages)
    }

    // ---- M34 ----

    @Test fun countAtItsLimitSaysItMayBeMore() {
        assertEquals("+", PrayerStats.more(PrayerStats.MAX_STREAK))
        assertEquals("", PrayerStats.more(PrayerStats.MAX_STREAK - 1))
        assertEquals("+", ReadingLog.more(60))
        assertEquals("", ReadingLog.more(59))
    }

    // ---- M37 ----

    @Test fun oldOrFutureWeatherIsNotShown() {
        val now = 1_800_000_000_000L
        assertTrue(WeatherRepo.showable(now - 10 * 60_000L, now))
        assertTrue(WeatherRepo.showable(now - 2 * 3_600_000L, now))
        assertFalse(WeatherRepo.showable(now - 4 * 3_600_000L, now))
        assertFalse(WeatherRepo.showable(now + 3_600_000L, now))  // made while the clock was ahead
        assertFalse(WeatherRepo.showable(0L, now))
    }
}
