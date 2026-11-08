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
}
