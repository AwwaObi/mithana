package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerWindowTest {
    private val h = 3_600_000L
    private val min = 60_000L
    // Fajr 4:00, sunrise 5:30, Dhuhr 12:00, Asr 15:20, Maghrib 18:00, Isha 19:30.
    private val times = longArrayOf(4 * h, 5 * h + 30 * min, 12 * h, 15 * h + 20 * min, 18 * h, 19 * h + 30 * min)
    private val nextFajr = 28 * h

    @Test fun eachPrayerEndsWhereTheNextTimeBegins() {
        assertEquals(5 * h + 30 * min, PrayerWindow.end(PrayerCalculator.FAJR, times, nextFajr))
        assertEquals(15 * h + 20 * min, PrayerWindow.end(PrayerCalculator.DHUHR, times, nextFajr))
        assertEquals(18 * h, PrayerWindow.end(PrayerCalculator.ASR, times, nextFajr))
        assertEquals(19 * h + 30 * min, PrayerWindow.end(PrayerCalculator.MAGHRIB, times, nextFajr))
    }

    @Test fun ishaEndsAtMidnight() {
        // Maghrib 18:00 to Fajr 4:00: the middle of the night is 23:00.
        assertEquals(23 * h, PrayerWindow.end(PrayerCalculator.ISHA, times, nextFajr))
    }

    @Test fun states() {
        assertTrue(PrayerWindow.state(12 * h, 15 * h, 11 * h) is PrayerWindow.State.NotYet)
        val open = PrayerWindow.state(12 * h, 15 * h, 13 * h + 30 * min) as PrayerWindow.State.Open
        assertEquals(500, open.progress)
        assertEquals(90, open.leftMinutes)
        assertTrue(PrayerWindow.state(12 * h, 15 * h, 15 * h) is PrayerWindow.State.Over)
    }
}
