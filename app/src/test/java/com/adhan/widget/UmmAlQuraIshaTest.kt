package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId

/** Umm al-Qura: Isha is 90 minutes after Maghrib, and 120 in Ramadan. No other method has the Ramadan half hour. */
@RunWith(RobolectricTestRunner::class)  // the Hijri calendar is Android's
class UmmAlQuraIshaTest {
    private val riyadh = ZoneId.of("Asia/Riyadh")

    private fun minutesAfterMaghrib(date: LocalDate, ramadan: Boolean, method: CalcMethod = CalcMethod.UMM_AL_QURA): Long {
        val t = PrayerCalculator.compute(date, 24.7136, 46.6753, riyadh, method, hanafi = false, ramadan = ramadan)
        return (t[PrayerCalculator.ISHA] - t[PrayerCalculator.MAGHRIB]) / 60_000L
    }

    @Test fun ninetyMinutesThroughTheYear() {
        for (month in 1..12) assertEquals("month $month", 90L, minutesAfterMaghrib(LocalDate.of(2026, month, 10), ramadan = false))
    }

    @Test fun twoHoursInRamadan() {
        assertEquals(120L, minutesAfterMaghrib(LocalDate.of(2026, 2, 20), ramadan = true))
        assertEquals(120L, minutesAfterMaghrib(LocalDate.of(2026, 3, 18), ramadan = true))
    }

    /** From the date itself, as the app asks: the first of Ramadan 1447 is 18 February 2026, the first of Shawwal 20 March. */
    @Test fun theAppTurnsItOnWithTheHijriMonth() {
        assertEquals(8, Hijri.parts(LocalDate.of(2026, 2, 17), riyadh).month)
        assertEquals(9, Hijri.parts(LocalDate.of(2026, 2, 18), riyadh).month)
        assertEquals(9, Hijri.parts(LocalDate.of(2026, 3, 19), riyadh).month)
        assertEquals(10, Hijri.parts(LocalDate.of(2026, 3, 20), riyadh).month)
    }

    @Test fun otherMethodsAreTheSameInRamadan() {
        for (m in CalcMethod.entries.filter { it != CalcMethod.UMM_AL_QURA }) {
            val day = LocalDate.of(2026, 3, 1)
            assertEquals(m.name, minutesAfterMaghrib(day, ramadan = false, m), minutesAfterMaghrib(day, ramadan = true, m))
        }
    }
}
