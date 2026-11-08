package com.adhan.widget

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyColorsTest {
    @Test fun dayWrapsAroundSmoothly() {
        assertArrayEquals(SkyColors.at(0f), SkyColors.at(1f))
        assertArrayEquals(SkyColors.at(0.25f), SkyColors.at(1.25f))
    }

    @Test fun midnightIsDarkerThanMidday() {
        val noon = SkyColors.at(0.25f).map { SkyColors.luminance(it) }.average()
        val midnight = SkyColors.at(0.75f).map { SkyColors.luminance(it) }.average()
        assertTrue("noon=$noon midnight=$midnight", midnight < noon)
    }

    @Test fun whiteTextStaysReadableAllDay() {
        // White on the part of the card where the text is keeps at least 7:1 (high contrast).
        for (i in 0..100) {
            val c = SkyColors.at(i / 100f)
            val l = (SkyColors.luminance(c[0]) + SkyColors.luminance(c[1])) / 2
            val contrast = 1.05 / (l + 0.05)
            assertTrue("at ${i / 100f}: $contrast", contrast >= 7.0)
        }
    }

    @Test fun colourChangesGraduallyThroughTheDay() {
        for (i in 0 until 200) {
            val a = SkyColors.at(i / 200f)[1]
            val b = SkyColors.at((i + 1) / 200f)[1]
            val step = listOf(16, 8, 0).maxOf { s -> kotlin.math.abs((a shr s and 255) - (b shr s and 255)) }
            assertTrue("jump of $step at ${i / 200f}", step <= 12)
        }
    }

    @Test fun placeFollowsSunThenMoon() {
        assertTrue(SkyColors.place(SunProgress.Cycle(day = true, fraction = 0.5f, known = true)) == 0.25f)
        assertTrue(SkyColors.place(SunProgress.Cycle(day = false, fraction = 0.5f, known = true)) == 0.75f)
    }
}
