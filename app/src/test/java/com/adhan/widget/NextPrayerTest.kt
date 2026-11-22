package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Far north in summer: the 21st's Isha comes after midnight, before the 22nd's Fajr. */
class NextPrayerTest {
    private val d21 = LocalDate.of(2026, 6, 21)
    private val d22 = LocalDate.of(2026, 6, 22)
    private val d23 = LocalDate.of(2026, 6, 23)

    private fun at(day: LocalDate, h: Int, m: Int, plusDays: Long = 0) =
        LocalDateTime.of(day.plusDays(plusDays), java.time.LocalTime.of(h, m)).toInstant(ZoneOffset.UTC).toEpochMilli()

    /** Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha; Isha on the next calendar day. */
    private fun table(day: LocalDate) = longArrayOf(
        at(day, 2, 0), at(day, 3, 0), at(day, 13, 30), at(day, 18, 0), at(day, 23, 30), at(day, 1, 8, plusDays = 1),
    )

    private val days = listOf(d21 to table(d21), d22 to table(d22), d23 to table(d23))

    @Test fun afterMidnightIshaComesBeforeFajr() {
        val n = PrayerRepo.nextFrom(days, at(d22, 0, 30))!!
        assertEquals(PrayerCalculator.ISHA, n.index)
        assertEquals(d21, n.date)
        assertEquals(at(d22, 1, 8), n.millis)
    }

    @Test fun afterThatIshaFajrIsNext() {
        val n = PrayerRepo.nextFrom(days, at(d22, 1, 30))!!
        assertEquals(PrayerCalculator.FAJR, n.index)
        assertEquals(d22, n.date)
    }

    @Test fun sunriseIsSkipped() {
        assertEquals(PrayerCalculator.DHUHR, PrayerRepo.nextFrom(days, at(d22, 2, 30))!!.index)
    }

    @Test fun iqamaOfIshaAfterMidnight() {
        val w = PrayerRepo.iqamaFrom(listOf(d21 to table(d21), d22 to table(d22)), at(d22, 1, 15), PrayerRepo.DEFAULT_IQAMA_MINUTES)!!
        assertEquals(PrayerCalculator.ISHA, w.index)
        assertEquals(at(d22, 1, 8), w.adhan)
    }

    @Test fun noIqamaBetweenPrayers() {
        assertNull(PrayerRepo.iqamaFrom(listOf(d21 to table(d21), d22 to table(d22)), at(d22, 10, 0), PrayerRepo.DEFAULT_IQAMA_MINUTES))
    }
}
