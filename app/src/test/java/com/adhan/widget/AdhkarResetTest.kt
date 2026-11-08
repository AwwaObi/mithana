package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class AdhkarResetTest {
    private val h = 3_600_000L
    private val day = 24 * h
    // Fajr 5, sunrise 6, Dhuhr 12, Asr 15, Maghrib 18, Isha 19.
    private val today = longArrayOf(5 * h, 6 * h, 12 * h, 15 * h, 18 * h, 19 * h).map { it + day }.toLongArray()
    private val yesterday = today.map { it - day }.toLongArray()

    @Test fun morningAndEveningStartOverAtFajrAndAsr() {
        assertEquals(today[0], AdhkarReset.since(0, today, yesterday, day + 10 * h))
        assertEquals(today[3], AdhkarReset.since(0, today, yesterday, day + 16 * h))
        // After midnight and before Fajr: still the evening's.
        assertEquals(yesterday[3], AdhkarReset.since(0, today, yesterday, day + 2 * h))
    }

    @Test fun afterPrayerStartsOverAtEveryPrayer() {
        assertEquals(today[2], AdhkarReset.since(1, today, yesterday, day + 13 * h))
        assertEquals(today[4], AdhkarReset.since(1, today, yesterday, day + 18 * h + 1))
        assertEquals(yesterday[5], AdhkarReset.since(1, today, yesterday, day + 1 * h))
    }

    @Test fun theRestStartOverAtFajr() {
        assertEquals(today[0], AdhkarReset.since(2, today, yesterday, day + 23 * h))
        assertEquals(yesterday[0], AdhkarReset.since(3, today, yesterday, day + 4 * h))
    }
}
