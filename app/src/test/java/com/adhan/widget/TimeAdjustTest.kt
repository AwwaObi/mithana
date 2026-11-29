package com.adhan.widget

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The user's own minutes per time, and the reminder before a prayer's time ends. */
class TimeAdjustTest {
    private val min = 60_000L
    // A day's six times in minutes from midnight: 4:30, 5:50, 11:50, 15:15, 17:40, 19:10.
    private val raw = longArrayOf(270, 350, 710, 915, 1060, 1150).map { it * min }.toLongArray()

    @Test fun noMinutesKeepsTheTimes() {
        assertArrayEquals(raw, PrayerCalculator.adjust(raw, IntArray(6)))
    }

    @Test fun eachTimeMovesByItsOwnMinutes() {
        val out = PrayerCalculator.adjust(raw, intArrayOf(-3, 0, 5, 0, 0, 30))
        assertEquals(raw[0] - 3 * min, out[0])
        assertEquals(raw[1], out[1])
        assertEquals(raw[2] + 5 * min, out[2])
        assertEquals(raw[5] + 30 * min, out[5])
    }

    @Test fun theDaysOrderAlwaysHolds() {
        // Dhuhr pushed far past Asr: Asr then comes a minute after it, never before.
        val out = PrayerCalculator.adjust(raw, intArrayOf(0, 0, 300, 0, 0, 0))
        for (i in 1 until out.size) assertTrue("time $i", out[i] > out[i - 1])
    }

    @Test fun theRangeStopsShortOfTheNeighbours() {
        val prevIsha = raw[5] - 24 * 60 * min
        val nextFajr = raw[0] + 24 * 60 * min
        val dhuhr = PrayerCalculator.adjustRange(2, raw, IntArray(6), prevIsha, nextFajr)
        // From a minute after sunrise to a minute before Asr.
        assertEquals((raw[1] - raw[2]) / min + 1, dhuhr.first.toLong())
        assertEquals((raw[3] - raw[2]) / min - 1, dhuhr.last.toLong())
        // A neighbour already moved counts as moved.
        val moved = PrayerCalculator.adjustRange(2, raw, intArrayOf(0, 0, 0, -60, 0, 0), prevIsha, nextFajr)
        assertEquals((raw[3] - 60 * min - raw[2]) / min - 1, moved.last.toLong())
        // Isha may go up to a minute before tomorrow's Fajr; Fajr down to a minute after last night's Isha.
        assertEquals((nextFajr - raw[5]) / min - 1, PrayerCalculator.adjustRange(5, raw, IntArray(6), prevIsha, nextFajr).last.toLong())
        assertEquals((prevIsha - raw[0]) / min + 1, PrayerCalculator.adjustRange(0, raw, IntArray(6), prevIsha, nextFajr).first.toLong())
    }

    @Test fun theEndReminderComesBeforeTheEnd() {
        // Dhuhr 11:50 to Asr 15:15, 20 minutes before: 14:55.
        assertEquals(raw[3] - 20 * min, PrayerCheck.endAlertAt(raw[2], raw[3], 20))
        // A time shorter than that (Maghrib to Isha, 90 minutes, 60 before): not in its first half.
        assertEquals(raw[4] + 45 * min, PrayerCheck.endAlertAt(raw[4], raw[4] + 90 * min, 60))
    }

    @Test fun ishaStaysBeforeTheNextFajr() {
        // A short night: Isha 23:00 + 90 would pass tomorrow's Fajr at 0:10 (24:10).
        val night = longArrayOf(10, 200, 780, 1040, 1290, 1380).map { it * min }.toLongArray()
        val nextFajr = (24 * 60 + 10) * min
        val out = PrayerCalculator.adjust(night, intArrayOf(0, 0, 0, 0, 0, 90), nextFajr)
        assertEquals(nextFajr - min, out[5])
        // Without the bound (no next day given) it would have passed it.
        assertTrue(PrayerCalculator.adjust(night, intArrayOf(0, 0, 0, 0, 0, 90))[5] > nextFajr)
    }

    @Test fun theNextDayIsWorkedOutOnlyNearItsFajr() {
        var asked = false
        // Isha 19:10 + 30: far from tomorrow's Fajr, so the next day is never computed.
        TimeAdjust.withMinutes(raw, intArrayOf(0, 0, 0, 0, 0, 30)) { asked = true; raw[0] + 24 * 60 * min }
        assertTrue(!asked)
        val night = longArrayOf(10, 200, 780, 1040, 1290, 1380).map { it * min }.toLongArray()
        val out = TimeAdjust.withMinutes(night, intArrayOf(0, 0, 0, 0, 0, 90)) { asked = true; (24 * 60 + 10) * min }
        assertTrue(asked)
        assertEquals((24 * 60 + 9) * min, out[5])
    }

    @Test fun aNearbyPointIsTheSameCity() {
        // Riyadh centre to a point ~3 km away: same city; Riyadh to Jeddah: not.
        assertTrue(TimeAdjust.distanceKm(24.7136, 46.6753, 24.74, 46.66) <= TimeAdjust.SAME_CITY_KM)
        assertTrue(TimeAdjust.distanceKm(24.7136, 46.6753, 21.5433, 39.1728) > TimeAdjust.SAME_CITY_KM)
    }

    @Test fun aPrayersOwnAdhanTakesTheGeneralLength() {
        val full = AlertPrefs.LENGTH_FULL
        val short = AlertPrefs.LENGTH_SHORT
        // Dhuhr with no length of its own: the general adhan's.
        assertEquals(full, AlertPrefs.lengthFor(PrayerCalculator.DHUHR, null, full, short))
        // Fajr keeps the older global setting, so an update doesn't change it.
        assertEquals(short, AlertPrefs.lengthFor(PrayerCalculator.FAJR, null, full, short))
        // A length chosen for the prayer itself always wins.
        assertEquals(short, AlertPrefs.lengthFor(PrayerCalculator.DHUHR, short, full, short))
        assertEquals(full, AlertPrefs.lengthFor(AlertPrefs.MAIN, null, null, full))
    }

    @Test fun ishaEndsAtTheMiddleOfTheNight() {
        val nextFajr = raw[0] + 24 * 60 * min
        val end = PrayerWindow.end(PrayerCalculator.ISHA, raw, nextFajr)
        assertEquals(raw[4] + (nextFajr - raw[4]) / 2, end)
    }
}
