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

    @Test fun everyPhaseHasTextUnlikeItsBackground() {
        TimePalette.Phase.entries.forEach { phase ->
            listOf(false, true).forEach { dark ->
                val p = TimePalette.colors(phase, dark)
                assertTrue("${phase.name}/$dark background", p.bg != p.text)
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
        assertEquals(1, light.map { it.text }.distinct().size)
    }

    @Test fun darkPhasesShareOneCharcoalAndInk() {
        val dark = listOf(
            TimePalette.Phase.DAWN, TimePalette.Phase.MORNING, TimePalette.Phase.MIDDAY,
            TimePalette.Phase.AFTERNOON, TimePalette.Phase.DUSK,
        ).map { TimePalette.colors(it, dark = true) }
        assertEquals(1, dark.map { it.bg }.distinct().size)
        assertEquals(1, dark.map { it.text }.distinct().size)
    }

    /** One gold at every hour: only its shade moves, and it reads on its ground. */
    @Test fun everyHoursAccentIsAShadeOfTheGold() {
        fun lin(v: Int) = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        fun light(c: Int) = 0.2126 * lin(c shr 16 and 255) + 0.7152 * lin(c shr 8 and 255) + 0.0722 * lin(c and 255)
        for (phase in TimePalette.Phase.entries) for (dark in listOf(false, true)) {
            val p = TimePalette.colors(phase, dark)
            val r = p.primary shr 16 and 255
            val g = p.primary shr 8 and 255
            val b = p.primary and 255
            assertTrue("${phase.name}/$dark is gold", r > g && g > b)
            assertTrue("${phase.name}/$dark hue", 60.0 * (g - b) / (r - b) in 28.0..46.0)
            val (a, z) = listOf(light(p.primary), light(p.bg)).sorted()
            assertTrue("${phase.name}/$dark reads", (z + 0.05) / (a + 0.05) >= 4.5)
        }
    }

    @Test fun missingTimesFallBackToMorning() {
        assertEquals(TimePalette.Phase.MORNING, TimePalette.phase(1, longArrayOf()))
        assertEquals(TimePalette.Phase.MORNING, TimePalette.phase(1, longArrayOf(0, 0, 0, 0, 0, 0)))
    }
}
