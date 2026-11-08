package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FastingTest {
    private val wednesday = LocalDate.of(2026, 11, 4)
    private val monday = LocalDate.of(2026, 11, 2)

    @Test fun specialDays() {
        assertEquals(listOf("يوم عرفة"), Fasting.reasons(wednesday, 12, 9))
        assertEquals(listOf("عاشوراء"), Fasting.reasons(wednesday, 1, 10))
        assertEquals(listOf("من الأيام البيض"), Fasting.reasons(wednesday, 5, 14))
        assertEquals(listOf("الاثنين"), Fasting.reasons(monday, 5, 3))
    }

    @Test fun neverOnForbiddenDaysOrInRamadan() {
        assertTrue(Fasting.reasons(monday, 10, 1).isEmpty())   // Eid al-Fitr, even on a Monday
        assertTrue(Fasting.reasons(monday, 12, 10).isEmpty())  // Eid al-Adha
        assertTrue(Fasting.reasons(monday, 12, 13).isEmpty())  // Tashriq, though it is the 13th
        assertTrue(Fasting.reasons(monday, 9, 14).isEmpty())   // Ramadan
    }

    @Test fun suhoorAndIftarOnlyInRamadan() {
        val h = 3_600_000L
        val times = longArrayOf(4 * h, 5 * h, 12 * h, 15 * h, 18 * h, 19 * h)
        val on = { k: Int -> k == Nudges.SUHOOR || k == Nudges.IFTAR }
        assertTrue(Nudges.plan(listOf(monday to times), on, { 45 }).isEmpty())
        val e = Nudges.plan(listOf(monday to times), on, { 45 }, ramadan = { true })
        assertEquals(listOf(4 * h - 45 * 60_000L, 18 * h), e.map { it.at })
    }
}
