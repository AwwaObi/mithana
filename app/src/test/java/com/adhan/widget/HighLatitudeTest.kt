package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Places where the sun doesn't rise or set on some days must not crash the calculation. */
class HighLatitudeTest {
    private val places = listOf(
        Triple(69.6492, 18.9553, "Europe/Oslo"),         // Tromsø
        Triple(78.2232, 15.6267, "Arctic/Longyearbyen"), // Longyearbyen
        Triple(-77.85, 166.67, "Antarctica/McMurdo"),    // McMurdo, southern polar day and night
    )
    private val days = listOf(LocalDate.of(2026, 6, 21), LocalDate.of(2026, 12, 21), LocalDate.of(2026, 3, 20), LocalDate.of(2026, 10, 26))

    @Test fun polarDaysAndNightsGiveOrderedTimesWithinTheDay() {
        for ((lat, lng, zone) in places) for (day in days) {
            val z = ZoneId.of(zone)
            val t = PrayerCalculator.compute(day, lat, lng, z, CalcMethod.UMM_AL_QURA, hanafi = false, ramadan = false)
            val dayStart = day.atStartOfDay(z).toInstant().toEpochMilli()
            for (i in 1 until t.size) assertTrue("$zone $day: out of order ${t.toList()}", t[i] >= t[i - 1])
            assertTrue("$zone $day: before the day", t[0] >= dayStart - 3 * 3_600_000L)
            assertTrue("$zone $day: after the day", t[5] <= dayStart + 27 * 3_600_000L)
        }
    }

    @Test fun londonMidsummerFajrIsApproximate() {
        // The sun stays above 18.5° below the horizon all night: Fajr comes from a share of the night.
        val london = ZoneId.of("Europe/London")
        val day = LocalDate.of(2026, 6, 21)
        assertEquals(
            PrayerCalculator.Approximation.TWILIGHT,
            PrayerCalculator.approximation(day, 51.5074, -0.1278, london, CalcMethod.UMM_AL_QURA, false),
        )
        assertTrue(PrayerCalculator.isApproximate(day, 51.5074, -0.1278, london, CalcMethod.UMM_AL_QURA, false))
        // In winter the angle is reached: nothing approximate.
        assertFalse(PrayerCalculator.isApproximate(LocalDate.of(2026, 12, 21), 51.5074, -0.1278, london, CalcMethod.UMM_AL_QURA, false))
        assertEquals(
            PrayerCalculator.Approximation.NONE,
            PrayerCalculator.approximation(day, 24.7136, 46.6753, ZoneId.of("Asia/Riyadh"), CalcMethod.UMM_AL_QURA, false),
        )
        assertEquals(
            PrayerCalculator.Approximation.NEAREST_LATITUDE,
            PrayerCalculator.approximation(day, 69.6492, 18.9553, ZoneId.of("Europe/Oslo"), CalcMethod.UMM_AL_QURA, false),
        )
    }

    @Test fun approximateOnlyWhenNeeded() {
        val tromso = ZoneId.of("Europe/Oslo")
        assertTrue(PrayerCalculator.isApproximate(LocalDate.of(2026, 6, 21), 69.6492, 18.9553, tromso, CalcMethod.UMM_AL_QURA, false))
        assertTrue(PrayerCalculator.isApproximate(LocalDate.of(2026, 12, 21), 69.6492, 18.9553, tromso, CalcMethod.UMM_AL_QURA, false))
        val riyadh = ZoneId.of("Asia/Riyadh")
        assertFalse(PrayerCalculator.isApproximate(LocalDate.of(2026, 6, 21), 24.7136, 46.6753, riyadh, CalcMethod.UMM_AL_QURA, false))
    }

    @Test fun riyadhIsUnchanged() {
        // Riyadh, 26 Oct 2026, as shown in the app: Fajr 4:38, sunrise 5:57, Maghrib 5:17 pm.
        val z = ZoneId.of("Asia/Riyadh")
        val t = PrayerCalculator.compute(LocalDate.of(2026, 10, 26), 24.7136, 46.6753, z, CalcMethod.UMM_AL_QURA, false, false)
        fun hm(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z).toLocalTime().toString()
        assertEquals("04:38", hm(t[0]))
        assertEquals("05:57", hm(t[1]))
        assertEquals("17:17", hm(t[4]))
    }
}
