package com.adhan.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «الوقت الرسمي المعتمد في المملكة» only inside Saudi Arabia. */
class SaudiAreaTest {
    @Test fun saudiCities() {
        for ((name, lat, lng) in listOf(
            Triple("Riyadh", 24.7136, 46.6753), Triple("Jeddah", 21.5433, 39.1728), Triple("Makkah", 21.4225, 39.8262),
            Triple("Dammam", 26.4207, 50.0888), Triple("Al-Khobar", 26.2794, 50.2083), Triple("Jazan", 16.8892, 42.5511),
            Triple("Farasan", 16.7022, 42.1183), Triple("Tabuk", 28.3838, 36.5550), Triple("Najran", 17.4933, 44.1277),
            Triple("Al-Khafji", 28.4211, 48.4956), Triple("Al-Qurayyat", 31.3167, 37.3667),
        )) assertTrue(name, SaudiArea.contains(lat, lng))
        assertTrue("Riyadh by the outline alone", SaudiArea.insideBorder(24.7136, 46.6753))
    }

    @Test fun neighboursAndElsewhere() {
        for ((name, lat, lng) in listOf(
            Triple("Dubai", 25.2048, 55.2708), Triple("Amman", 31.9539, 35.9106), Triple("London", 51.5074, -0.1278),
            Triple("Kuwait City", 29.3759, 47.9774), Triple("Doha", 25.2854, 51.5310), Triple("Manama", 26.2285, 50.5860),
            Triple("Abu Dhabi", 24.4539, 54.3773), Triple("Muscat", 23.5880, 58.3829), Triple("Sanaa", 15.3694, 44.1910),
            Triple("Basra", 30.5085, 47.7804), Triple("Cairo", 30.0444, 31.2357), Triple("Aqaba", 29.5321, 35.0063),
        )) assertFalse(name, SaudiArea.contains(lat, lng))
    }

    @Test fun everyGovernorateIsInside() {
        for (c in Governorates.all) assertTrue(c.name, SaudiArea.contains(c.lat, c.lng))
    }
}
