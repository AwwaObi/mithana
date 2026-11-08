package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Checked against published moon phases (2024). */
class MoonPhaseTest {
    private fun at(iso: String) = MoonPhase.of(Instant.parse(iso).toEpochMilli())

    @Test fun newMoonIsDark() {
        val p = at("2024-04-08T18:21:00Z")
        assertTrue("lit=${p.lit}", p.lit < 0.02)
        assertEquals("محاق", MoonPhase.name(p))
    }

    @Test fun fullMoonIsFull() {
        val p = at("2024-04-23T23:49:00Z")
        assertTrue("lit=${p.lit}", p.lit > 0.98)
        assertEquals("بدر", MoonPhase.name(p))
    }

    @Test fun firstQuarterIsHalfAndWaxing() {
        val p = at("2024-04-15T19:13:00Z")
        assertEquals(0.5, p.lit, 0.06)
        assertTrue(p.waxing)
    }

    @Test fun lastQuarterIsHalfAndWaning() {
        val p = at("2024-05-01T11:27:00Z")
        assertEquals(0.5, p.lit, 0.06)
        assertTrue(!p.waxing)
    }

    @Test fun earlyMonthIsACrescent() {
        val p = at("2024-04-11T18:00:00Z")
        assertTrue(p.waxing)
        assertEquals("هلال", MoonPhase.name(p))
    }
}
