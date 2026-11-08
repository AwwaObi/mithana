package com.adhan.widget

import org.json.JSONArray
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId

/** The world city list (art/make_world_places.py) is usable as it is. */
class WorldCitiesTest {
    private val cities = JSONArray(File("src/main/assets/places/world.json").readText())

    @Test fun everyCityIsComplete() {
        assertTrue("too few cities: ${cities.length()}", cities.length() > 300)
        for (i in 0 until cities.length()) {
            val c = cities.getJSONObject(i)
            val en = c.getJSONObject("name").optString("en")
            assertTrue("no English name: $c", en.isNotBlank())
            assertTrue("$en: no country", c.getJSONObject("country").optString("en").isNotBlank())
            assertTrue("$en: zone ${c.getString("zone")}", runCatching { ZoneId.of(c.getString("zone")) }.isSuccess)
            assertTrue("$en: latitude", c.getDouble("lat") in -90.0..90.0)
            assertTrue("$en: longitude", c.getDouble("lng") in -180.0..180.0)
            // Saudi cities come from the governorate list instead.
            assertTrue("$en is Saudi", c.getString("cc") != "Q851")
        }
    }

    /** A wrong zone shows as an hour offset far from the sun's: 15° of longitude per hour. */
    @Test fun zonesFitTheLongitude() {
        val jan = java.time.Instant.parse("2026-01-15T12:00:00Z")
        for (i in 0 until cities.length()) {
            val c = cities.getJSONObject(i)
            val hours = ZoneId.of(c.getString("zone")).rules.getOffset(jan).totalSeconds / 3600.0
            val sun = c.getDouble("lng") / 15
            // Modulo a day: across the date line (Samoa) the offset is right a day apart.
            val off = ((hours - sun) % 24 + 24) % 24
            assertTrue("${c.getJSONObject("name").optString("en")}: ${c.getString("zone")} vs ${c.getDouble("lng")}", minOf(off, 24 - off) < 3.5)
        }
    }

    @Test fun theMainCapitalsAreThere() {
        val names = (0 until cities.length()).map { cities.getJSONObject(it).getJSONObject("name").optString("en") }.toSet()
        for (city in listOf("Cairo", "Istanbul", "Jakarta", "Karachi", "Kuala Lumpur", "Dubai", "London", "Paris")) {
            assertTrue("$city missing", city in names)
        }
    }
}
