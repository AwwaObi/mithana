package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class EventsTest {
    /** A made-up calendar: 30-day months from 1 Ramadan on [start]. */
    private fun cal(start: LocalDate) = { d: LocalDate ->
        val n = (d.toEpochDay() - start.toEpochDay()).toInt()
        val m = ((8 + n / 30) % 12) + 1
        m to (n % 30 + 1)
    }

    @Test fun theYearsOccasionsInOrder() {
        val start = LocalDate.of(2027, 2, 8)
        val e = EventsFragment.upcoming(start, cal(start))
        assertEquals("بداية رمضان", e.first().name)
        assertEquals(start, e.first().date)
        assertEquals(start.plusDays(30), e.first { it.name == "عيد الفطر" }.date)
        assertEquals(start.plusDays(90 + 8), e.first { it.name == "يوم عرفة" }.date)
    }

    @Test fun whiteDaysSkipRamadan() {
        val start = LocalDate.of(2027, 2, 8)
        // In Ramadan the 13th is passed over; the next are Shawwal's.
        assertEquals(start.plusDays(30 + 12), EventsFragment.nextWhiteDays(start, cal(start)))
    }

    @Test fun mondayAndThursdaySkipRamadanTheEidsAndTashriq() {
        val start = LocalDate.of(2027, 2, 8)  // a Monday, 1 Ramadan
        // Shawwal's first is a Wednesday here: the Thursday after it.
        assertEquals(LocalDate.of(2027, 3, 11), EventsFragment.nextMondayOrThursday(start, cal(start)))
        // From Eid al-Adha (a Tuesday here), Thursday is a day of Tashriq: the Monday after.
        assertEquals(LocalDate.of(2027, 5, 24), EventsFragment.nextMondayOrThursday(start.plusDays(99), cal(start)))
        // Any other day: the first of the two.
        assertEquals(LocalDate.of(2027, 3, 15), EventsFragment.nextMondayOrThursday(LocalDate.of(2027, 3, 12), cal(start)))
    }

    @Test fun oneDayLeftHasItsOwnWord() {
        assertEquals("يوم متبقٍ", EventsFragment.leftText(1))
        assertEquals("يومان متبقيان", EventsFragment.leftText(2))
        for (n in listOf(3, 10, 103)) assertEquals("أيام متبقية", EventsFragment.leftText(n))
        for (n in listOf(11, 100, 354)) assertEquals("يومًا متبقيًا", EventsFragment.leftText(n))
    }
}
