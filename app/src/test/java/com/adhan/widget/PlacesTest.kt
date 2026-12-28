package com.adhan.widget

import android.app.Application
import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.TimeZone

/** Home and the travel city keep their own zones on a trip, and wrongly saved ones are put right. */
@RunWith(RobolectricTestRunner::class)
class PlacesTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val global get() = app.getSharedPreferences("global", Context.MODE_PRIVATE)
    private val phoneZone = TimeZone.getDefault()
    private val london = City("London", 51.5072, -0.1275, "Europe/London")

    private fun phoneIn(zone: String) = TimeZone.setDefault(TimeZone.getTimeZone(zone))

    private fun save(prefix: String, lat: Double, lng: Double, zone: String) {
        global.edit().putString(prefix + "city", "T").putString(prefix + "lat", "$lat").putString(prefix + "lng", "$lng")
            .putString(prefix + "zone", zone).commit()
    }

    @Before fun setUp() {
        phoneIn("Asia/Riyadh")
        Cities.loadWorld(app)
    }

    @After fun tearDown() = TimeZone.setDefault(phoneZone)

    @Test fun aGpsHomeKeepsItsZoneThroughATrip() {
        AppPrefs.setLocation(app, "Home", 24.80, 46.70, null)
        AppPrefs.setTravel(app, london)

        phoneIn("Europe/London")
        assertTrue(AppPrefs.swapTravel(app))
        assertEquals("Europe/London", AppPrefs.location(app).zoneId.id)
        assertEquals("Asia/Riyadh", AppPrefs.travel(app)!!.zoneId.id)

        phoneIn("Asia/Riyadh")
        assertTrue(AppPrefs.swapTravel(app))
        val home = AppPrefs.location(app)
        assertEquals("Home", home.name)
        assertEquals("Asia/Riyadh", home.zoneId.id)
        assertEquals(CalcMethod.UMM_AL_QURA, CalcMethod.forZone(home.zoneId.id))
        assertEquals("Europe/London", AppPrefs.travel(app)!!.zoneId.id)

        phoneIn("Europe/London")
        assertTrue(AppPrefs.swapTravel(app))
        assertEquals("Europe/London", AppPrefs.location(app).zoneId.id)
        assertEquals("Asia/Riyadh", AppPrefs.travel(app)!!.zoneId.id)
    }

    @Test fun aHomeFoundBeforeItsZoneWasKeptIsStillRightAway() {
        AppPrefs.setLocation(app, "Home", 24.80, 46.70, null)
        global.edit().remove("found_zone").commit()
        phoneIn("Europe/London")
        assertEquals("Asia/Riyadh", AppPrefs.homeCity(app).zone)
    }

    @Test fun withoutATravelCityNothingIsSwapped() {
        AppPrefs.setLocation(app, "Home", 24.80, 46.70, null)
        assertFalse(AppPrefs.swapTravel(app))
        assertEquals("Home", AppPrefs.location(app).name)
    }

    @Test fun onlyAZoneThatCannotBeRightIsPutRight() {
        save("", 24.80, 46.70, "Europe/London")
        save("travel_", 51.5072, -0.1275, "Asia/Riyadh")
        AppPrefs.fitZones(app)
        assertEquals("Asia/Riyadh", global.getString("zone", null))
        assertEquals("Europe/London", global.getString("travel_zone", null))

        // Near a border, a zone of the same country, a zone no listed city has, far from any listed city.
        assertEquals("Asia/Bahrain", Cities.fittingZone(26.42, 50.09, "Asia/Bahrain"))
        assertEquals("Europe/Berlin", Cities.fittingZone(50.94, 6.96, "Europe/Berlin"))
        assertEquals("Pacific/Guam", Cities.fittingZone(24.80, 46.70, "Pacific/Guam"))
        assertEquals("Europe/London", Cities.fittingZone(0.0, 0.0, "Europe/London"))
    }

    @Test fun aListedCityHasItsOwnClockAndASavedOneIsPutRight() {
        val july = java.time.LocalDateTime.of(2027, 7, 1, 12, 0)
        val january = java.time.LocalDateTime.of(2027, 1, 1, 12, 0)
        fun hours(c: City) = listOf(january, july).map { java.time.ZoneId.of(c.zone).rules.getOffset(it).totalSeconds / 3600 }
        // Where, the zone once listed, hours from UTC in January and July. Calgary has none: Alberta stopped changing its
        // clocks in 2026, so its hours depend on how new the JDK's time-zone data is; its zone is checked by name instead.
        val right = listOf<Triple<Pair<Double, Double>, String, List<Int>?>>(
            Triple(32.7792 to -96.8089, "America/Denver", listOf(-6, -5)),  // Dallas
            Triple(51.0475 to -114.0625, "America/Creston", null),  // Calgary
            Triple(31.7394 to -106.4869, "America/Phoenix", listOf(-7, -6)),  // El Paso
            Triple(-16.6806 to -49.2564, "America/Campo_Grande", listOf(-3, -3)),  // Goiânia
            Triple(55.7908 to 49.1144, "Europe/Ulyanovsk", listOf(3, 3)),  // Kazan
            Triple(56.3269 to 44.0075, "Europe/Ulyanovsk", listOf(3, 3)),  // Nizhny Novgorod
            Triple(46.4842 to 30.7325, "Europe/Simferopol", listOf(2, 3)),  // Odesa
            Triple(-3.6967 to 128.1783, "Asia/Makassar", listOf(9, 9)),  // Ambon
            Triple(-5.8961 to 22.4167, "Africa/Kinshasa", listOf(2, 2)),  // Kananga
            Triple(0.5153 to 25.1911, "Africa/Kinshasa", listOf(2, 2)),  // Kisangani
            Triple(-6.4167 to 20.8, "Africa/Kinshasa", listOf(2, 2)),  // Tshikapa
        )
        for ((at, old, clock) in right) {
            val city = Cities.list.single { it.lat == at.first && it.lng == at.second }
            if (clock == null) assertEquals(city.name, "America/Edmonton", city.zone) else assertEquals(city.name, clock, hours(city))
            save("", city.lat, city.lng, old)
            assertTrue(city.name, AppPrefs.fitZones(app))
            assertEquals(city.zone, global.getString("zone", null))
            assertFalse("once", AppPrefs.fitZones(app))
        }
    }

    @Test fun aCorrectedPlaceMovesOnceForHomeAndTravel() {
        val ranyah = Cities.list.single { it.name == t("رنية") }
        save("", 21.2539, 41.8675, "Asia/Riyadh")
        save("travel_", 21.2539, 41.8675, "Asia/Riyadh")
        assertTrue(AppPrefs.moveCorrected(app))
        for (p in listOf(AppPrefs.location(app), AppPrefs.travel(app)!!)) {
            assertEquals(ranyah.lat, p.lat, 0.0)
            assertEquals(ranyah.lng, p.lng, 0.0)
            assertEquals(ranyah.name, p.name)
        }
        assertFalse("once", AppPrefs.moveCorrected(app))
        // A place found nearby by GPS is the user's own.
        assertNull(Cities.corrected(21.2540, 41.8675))
    }

    @Test fun theZoneAPlaceWasFoundInStaysOutOfACopyWithoutThePlace() {
        AppPrefs.setLocation(app, "Home", 24.80, 46.70, null)
        Backup.flush(app, listOf("global"))  // a copy reads the files there are on disk
        assertTrue(Backup.export(app, withPlace = true).contains("\"found_zone\""))
        assertFalse(Backup.export(app, withPlace = false).contains("\"found_zone\""))
    }
}
