package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PrayerStatsTest {
    private val today = LocalDate.of(2026, 11, 2)

    @Test fun streakCountsWholeDaysEndingToday() {
        // All five on the last 4 days, today included; a gap before that.
        val s = PrayerStats.summarise(today) { d, _ -> !d.isBefore(today.minusDays(3)) }
        assertEquals(4, s.streak)
        assertEquals(listOf(0, 0, 0, 5, 5, 5, 5), s.week)
        assertEquals(20, s.total)
    }

    @Test fun anUnfinishedTodayDoesNotBreakTheStreak() {
        // Today only Fajr so far; the two days before complete.
        val s = PrayerStats.summarise(today) { d, p ->
            if (d == today) p == PrayerCalculator.FAJR else !d.isBefore(today.minusDays(2))
        }
        assertEquals(2, s.streak)
        assertEquals(1, s.week.last())
    }

    @Test fun eachPrayerIsCountedOverTheMonth() {
        // Fajr missed every other day, the rest always prayed.
        val s = PrayerStats.summarise(today) { d, p -> p != PrayerCalculator.FAJR || d.toEpochDay() % 2 == 0L }
        assertEquals(30, s.perPrayer[1])
        assertEquals(15, s.perPrayer[0])
    }
}
