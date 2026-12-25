package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test

/** The weather's coordinates leave the phone at one decimal: the Data Safety form says «approximate». */
class WeatherRepoTest {
    @Test
    fun coordinatesAreRoundedToOneDecimal() {
        assertEquals("21.4", WeatherRepo.coord(21.4225))
        assertEquals("39.8", WeatherRepo.coord(39.8262))
        assertEquals("-6.2", WeatherRepo.coord(-6.2088))
        assertEquals("0.0", WeatherRepo.coord(0.04))
    }

    @Test
    fun requestCarriesOnlyOneDecimalCoordinates() {
        val url = WeatherRepo.url(LocationInfo("Makkah", 21.4225, 39.8262, java.time.ZoneId.of("Asia/Riyadh")))
        val lat = Regex("[?&]latitude=([^&]*)").find(url)!!.groupValues[1]
        val lng = Regex("[?&]longitude=([^&]*)").find(url)!!.groupValues[1]
        assertEquals("21.4", lat)
        assertEquals("39.8", lng)
    }

    @Test
    fun snowShowersAreSnow() {
        assertEquals(WeatherRepo.label(73), WeatherRepo.label(85))
        assertEquals(WeatherRepo.label(73), WeatherRepo.label(86))
    }
}
