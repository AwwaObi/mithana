package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class SunProgressTest {
    private val rise = 1_000_000L
    private val set = rise + 12 * 3_600_000L

    @Test fun beforeSunriseSitsAtStart() {
        val s = SunProgress.of(rise - 60_000, rise, set)
        assertEquals(SunProgress.Phase.BEFORE_SUNRISE, s.phase)
        assertEquals(0f, s.fraction, 0f)
    }

    @Test fun atSunriseIsZero() {
        val s = SunProgress.of(rise, rise, set)
        assertEquals(SunProgress.Phase.DAYLIGHT, s.phase)
        assertEquals(0f, s.fraction, 0f)
    }

    @Test fun middayIsHalfway() {
        val s = SunProgress.of(rise + 6 * 3_600_000L, rise, set)
        assertEquals(SunProgress.Phase.DAYLIGHT, s.phase)
        assertEquals(0.5f, s.fraction, 1e-6f)
    }

    @Test fun quarterOfTheDay() {
        assertEquals(0.25f, SunProgress.of(rise + 3 * 3_600_000L, rise, set).fraction, 1e-6f)
    }

    @Test fun afterSunsetSitsAtEnd() {
        val s = SunProgress.of(set + 1, rise, set)
        assertEquals(SunProgress.Phase.AFTER_SUNSET, s.phase)
        assertEquals(1f, s.fraction, 0f)
        assertEquals(SunProgress.Phase.AFTER_SUNSET, SunProgress.of(set, rise, set).phase)
    }

    @Test fun missingOrImpossibleTimesAreUnknown() {
        assertEquals(SunProgress.Phase.UNKNOWN, SunProgress.of(rise, null, set).phase)
        assertEquals(SunProgress.Phase.UNKNOWN, SunProgress.of(rise, rise, null).phase)
        assertEquals(SunProgress.Phase.UNKNOWN, SunProgress.of(rise, set, rise).phase)
        assertEquals(SunProgress.Phase.UNKNOWN, SunProgress.of(rise, rise, rise).phase)
    }

    @Test fun nightRunsFromSunsetToNextSunrise() {
        val next = rise + 24 * 3_600_000L
        val c = SunProgress.cycle(set + 6 * 3_600_000L, rise, set, rise - 12 * 3_600_000L, next)
        assertEquals(false, c.day)
        assertEquals(0.5f, c.fraction, 1e-6f)
    }

    @Test fun beforeSunriseIsTheEndOfLastNight() {
        val lastSet = rise - 12 * 3_600_000L
        val c = SunProgress.cycle(rise - 3 * 3_600_000L, rise, set, lastSet, null)
        assertEquals(false, c.day)
        assertEquals(0.75f, c.fraction, 1e-6f)
    }

    @Test fun dayCycleByDay() {
        val c = SunProgress.cycle(rise + 6 * 3_600_000L, rise, set, null, null)
        assertEquals(true, c.day)
        assertEquals(0.5f, c.fraction, 1e-6f)
        assertEquals(false, SunProgress.cycle(set + 1, rise, set, null, null).known)
    }
}
