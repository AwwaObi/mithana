package com.adhan.widget

import org.junit.Assert.assertTrue
import org.junit.Test

class SkyColorsTest {
    @Test fun placeFollowsSunThenMoon() {
        assertTrue(SkyColors.place(SunProgress.Cycle(day = true, fraction = 0.5f, known = true)) == 0.25f)
        assertTrue(SkyColors.place(SunProgress.Cycle(day = false, fraction = 0.5f, known = true)) == 0.75f)
    }
}
