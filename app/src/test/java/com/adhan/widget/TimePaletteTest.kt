package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The home palette changes at the prayer boundaries and stays readable at night. */
class TimePaletteTest {
    // Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha (arbitrary hour numbers).
    private val times = longArrayOf(5, 6, 12, 15, 18, 20)

    @Test fun phaseFollowsTheDay() {
        assertEquals(TimePalette.Phase.NIGHT, TimePalette.phase(4, times))
        assertEquals(TimePalette.Phase.DAWN, TimePalette.phase(5, times))
        assertEquals(TimePalette.Phase.MORNING, TimePalette.phase(7, times))
        assertEquals(TimePalette.Phase.MIDDAY, TimePalette.phase(13, times))
        assertEquals(TimePalette.Phase.AFTERNOON, TimePalette.phase(16, times))
        assertEquals(TimePalette.Phase.DUSK, TimePalette.phase(19, times))
        assertEquals(TimePalette.Phase.NIGHT, TimePalette.phase(20, times))
        assertEquals(TimePalette.Phase.NIGHT, TimePalette.phase(23, times))
    }

    @Test fun lightLookHoldsAtNight() {
        val night = TimePalette.current(23, times, systemDark = false, nightDark = false)
        assertFalse(night.dark)
        assertEquals(TimePalette.Phase.NIGHT, night.phase)
        assertTrue(TimePalette.current(23, times, systemDark = true, nightDark = false).dark)
    }

    @Test fun nightIsAlwaysDarkAndDawnFollowsThePhone() {
        val night = TimePalette.current(23, times, systemDark = false)
        assertTrue(night.dark)
        assertEquals(TimePalette.Phase.NIGHT, night.phase)

        val lightDawn = TimePalette.current(5, times, systemDark = false)
        assertFalse(lightDawn.dark)
        assertEquals(TimePalette.Phase.DAWN, lightDawn.phase)

        val darkDawn = TimePalette.current(5, times, systemDark = true)
        assertTrue(darkDawn.dark)
        assertEquals(TimePalette.Phase.DAWN, darkDawn.phase)
    }

    @Test fun everyPhaseHasReadableTextOnItsSurface() {
        TimePalette.Phase.entries.forEach { phase ->
            listOf(false, true).forEach { dark ->
                val p = TimePalette.colors(phase, dark)
                assertTrue("${phase.name}/$dark background", p.bg != p.text)
                assertTrue("${phase.name}/$dark surface", p.surface != p.text)
                assertTrue("${phase.name}/$dark outline", p.outline != p.text)
            }
        }
    }

    @Test fun lightPhasesShareOneWarmPaperAndInk() {
        val light = listOf(
            TimePalette.Phase.DAWN, TimePalette.Phase.MORNING, TimePalette.Phase.MIDDAY,
            TimePalette.Phase.AFTERNOON, TimePalette.Phase.DUSK,
        ).map { TimePalette.colors(it, dark = false) }
        assertEquals(1, light.map { it.bg }.distinct().size)
        assertEquals(1, light.map { it.surface }.distinct().size)
        assertEquals(1, light.map { it.surfaceAlt }.distinct().size)
        assertEquals(1, light.map { it.text }.distinct().size)
    }

    @Test fun darkPhasesShareOneCharcoalAndInk() {
        val dark = listOf(
            TimePalette.Phase.DAWN, TimePalette.Phase.MORNING, TimePalette.Phase.MIDDAY,
            TimePalette.Phase.AFTERNOON, TimePalette.Phase.DUSK,
        ).map { TimePalette.colors(it, dark = true) }
        assertEquals(1, dark.map { it.bg }.distinct().size)
        assertEquals(1, dark.map { it.surface }.distinct().size)
        assertEquals(1, dark.map { it.text }.distinct().size)
    }

    @Test fun missingTimesFallBackToMorning() {
        assertEquals(TimePalette.Phase.MORNING, TimePalette.phase(1, longArrayOf()))
        assertEquals(TimePalette.Phase.MORNING, TimePalette.phase(1, longArrayOf(0, 0, 0, 0, 0, 0)))
    }
}
