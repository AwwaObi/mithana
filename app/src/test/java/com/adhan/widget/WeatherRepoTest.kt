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
}
