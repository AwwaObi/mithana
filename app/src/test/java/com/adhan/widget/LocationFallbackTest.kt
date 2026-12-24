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

    @Test fun aFreshFixIsUsedWithoutAskingAgain() {
        assertTrue(MainActivity.isFresh(now, now - 10 * 60_000L, 800f))
        assertFalse("older than half an hour", MainActivity.isFresh(now, now - 45 * 60_000L, 50f))
        assertFalse("too rough", MainActivity.isFresh(now, now - 60_000L, 5_000f))
    }

    @Test fun arrivingInTheTravelCitySwapsTheTwo() {
        val zone = java.time.ZoneId.of("Asia/Riyadh")
        val riyadh = LocationInfo("Riyadh", 24.7136, 46.6753, zone)
        val jeddah = LocationInfo("Jeddah", 21.4858, 39.1925, zone)
        assertTrue(MainActivity.arrivedAt(jeddah, home = riyadh, 21.50, 39.20))
        assertFalse("somewhere else", MainActivity.arrivedAt(jeddah, home = riyadh, 24.47, 39.61))
        assertFalse("already home there", MainActivity.arrivedAt(jeddah, home = jeddah, 21.50, 39.20))
        assertFalse("no travel city", MainActivity.arrivedAt(null, home = riyadh, 21.50, 39.20))
    }
}
