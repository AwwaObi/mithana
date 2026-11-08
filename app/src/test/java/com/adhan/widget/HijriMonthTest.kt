package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.chrono.HijrahDate

/** The days of a Hijri month, with Java's own Umm al-Qura calendar standing in for the app's. */
class HijriMonthTest {
    private val month = { d: LocalDate -> HijrahDate.from(d).get(java.time.temporal.ChronoField.MONTH_OF_YEAR) }

    @Test fun ramadan1448IsTheWholeMonthFromAnyDayInIt() {
        val first = LocalDate.from(HijrahDate.of(1448, 9, 1))
        val nextFirst = LocalDate.from(HijrahDate.of(1448, 10, 1))
        val fromMiddle = HijriMonth.days(first.plusDays(14), month)
        assertEquals(first, fromMiddle.first())
        assertEquals(nextFirst.minusDays(1), fromMiddle.last())
        // The same month whichever day it is asked from, its first or its last.
        assertEquals(fromMiddle, HijriMonth.days(first, month))
        assertEquals(fromMiddle, HijriMonth.days(nextFirst.minusDays(1), month))
        assertEquals(java.time.temporal.ChronoUnit.DAYS.between(first, nextFirst).toInt(), fromMiddle.size)
    }

    @Test fun aMonthHas29Or30Days() {
        var d = LocalDate.from(HijrahDate.of(1448, 1, 1))
        repeat(12) {
            val days = HijriMonth.days(d, month)
            assertEquals("month at $d", true, days.size == 29 || days.size == 30)
            d = days.last().plusDays(1)
        }
    }
}
