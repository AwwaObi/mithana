package com.adhan.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When no new fix comes, an old one is used only if it is recent and close enough. */
class LocationFallbackTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    @Test fun recentAndCloseEnough() {
        assertTrue(MainActivity.lastIsUsable(now, now - hour, 50f))
        assertTrue("no accuracy given", MainActivity.lastIsUsable(now, now - 20 * hour, null))
    }

    @Test fun tooOldTooRoughOrFromTheFuture() {
        assertFalse(MainActivity.lastIsUsable(now, now - 30 * hour, 50f))
        assertFalse(MainActivity.lastIsUsable(now, now - hour, 25_000f))
        assertFalse(MainActivity.lastIsUsable(now, now + hour, 50f))
    }
}
