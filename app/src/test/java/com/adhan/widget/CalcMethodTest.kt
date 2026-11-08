package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CalcMethodTest {
    @Test fun eachPlaceStartsWithItsUsualMethod() {
        assertEquals(CalcMethod.UMM_AL_QURA, CalcMethod.forZone("Asia/Riyadh"))
        assertEquals(CalcMethod.EGYPT, CalcMethod.forZone("Africa/Cairo"))
        assertEquals(CalcMethod.KARACHI, CalcMethod.forZone("Asia/Karachi"))
        assertEquals(CalcMethod.ISNA, CalcMethod.forZone("America/New_York"))
        assertEquals(CalcMethod.SINGAPORE, CalcMethod.forZone("Asia/Jakarta"))
        assertEquals(CalcMethod.MWL, CalcMethod.forZone("Europe/London"))
    }

    @Test fun anglesMoveFajrAndIsha() {
        val day = LocalDate.of(2026, 3, 20)
        val z = ZoneId.of("Africa/Cairo")
        val egypt = PrayerCalculator.compute(day, 30.0444, 31.2357, z, CalcMethod.EGYPT, hanafi = false, ramadan = false)
        val isna = PrayerCalculator.compute(day, 30.0444, 31.2357, z, CalcMethod.ISNA, hanafi = false, ramadan = false)
        // A deeper Fajr angle (19.5° against 15°) is earlier; a deeper Isha angle later.
        assertTrue(egypt[PrayerCalculator.FAJR] < isna[PrayerCalculator.FAJR])
        assertTrue(egypt[PrayerCalculator.ISHA] > isna[PrayerCalculator.ISHA])
        // Sunrise, Dhuhr and Maghrib don't depend on the method.
        for (i in listOf(PrayerCalculator.SUNRISE, PrayerCalculator.DHUHR, PrayerCalculator.MAGHRIB)) assertEquals(egypt[i], isna[i])
    }

    @Test fun hanafiAsrIsLater() {
        val day = LocalDate.of(2026, 3, 20)
        val z = ZoneId.of("Asia/Karachi")
        val m = PrayerCalculator.compute(day, 24.8607, 67.0011, z, CalcMethod.KARACHI, hanafi = false, ramadan = false)
        val h = PrayerCalculator.compute(day, 24.8607, 67.0011, z, CalcMethod.KARACHI, hanafi = true, ramadan = false)
        assertTrue(h[PrayerCalculator.ASR] > m[PrayerCalculator.ASR])
    }
}
