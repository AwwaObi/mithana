package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AdhanTextsTest {
    @Test fun everyPrayerHasThreeAndSunriseNone() {
        val monday = LocalDate.of(2026, 11, 2)
        val friday = LocalDate.of(2026, 11, 6)
        for (p in listOf(PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR, PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA)) {
            assertTrue(AdhanTexts.of(p, monday).size >= 3)
        }
        assertTrue(AdhanTexts.of(PrayerCalculator.SUNRISE, monday).isEmpty())
        // Friday's Dhuhr has its own texts.
        assertNotEquals(AdhanTexts.of(PrayerCalculator.DHUHR, monday), AdhanTexts.of(PrayerCalculator.DHUHR, friday))
    }

    @Test fun neverTheSameTwiceInARow() {
        var last = -1
        for (day in 0L until 200L) {
            val i = AdhanTexts.pick(3, day * 86_400_000L, last)
            assertNotEquals(last, i)
            assertTrue(i in 0..2)
            last = i
        }
    }
}
