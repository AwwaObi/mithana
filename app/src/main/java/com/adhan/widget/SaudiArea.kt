package com.adhan.widget

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Whether a place is in Saudi Arabia, where Umm al-Qura is the official time (elsewhere the app
 * only says the times follow its method). A simplified outline of the country's borders and
 * coasts, plus anywhere within 25 km of one of its governorates, so towns on the coast and
 * islands (Farasan, Al-Khobar) count while Manama, Doha, Kuwait, Dubai or Amman don't.
 */
object SaudiArea {
    /** Longitude, latitude pairs, around the country from the Gulf of Aqaba. */
    private val BORDER = doubleArrayOf(
        34.95, 29.36, 36.07, 29.19, 36.75, 29.87, 37.5, 29.98, 37.75, 30.35, 38.0, 30.5, 37.0, 31.5,
        38.9, 32.0, 39.2, 32.16, 40.4, 31.95, 41.45, 31.37, 42.1, 31.1, 44.7, 29.18, 46.55, 29.1,
        47.45, 29.0, 48.0, 28.6, 48.45, 28.5, 48.8, 27.7, 49.3, 27.3, 49.65, 26.95, 50.1, 26.55,
        50.15, 26.1, 50.05, 25.75, 50.25, 25.4, 50.5, 25.0, 50.8, 24.75, 51.1, 24.55, 51.6, 24.25,
        52.6, 22.95, 55.15, 22.7, 55.65, 22.0, 55.0, 20.0, 52.0, 19.0, 49.1, 18.6, 48.2, 18.15,
        47.6, 17.45, 47.0, 16.95, 46.3, 17.25, 45.4, 17.35, 44.2, 17.4, 43.4, 17.55, 43.2, 17.25,
        43.0, 16.65, 42.75, 16.35, 42.6, 16.6, 42.45, 16.95, 42.0, 17.9, 41.5, 18.6, 40.8, 19.6,
        40.2, 20.2, 39.6, 20.8, 39.05, 21.6, 38.7, 22.8, 38.2, 23.8, 37.9, 24.2, 37.4, 24.9,
        36.9, 25.6, 36.3, 26.3, 35.6, 27.0, 35.15, 27.8, 34.65, 28.1, 34.8, 28.8,
    )

    private const val NEAR_KM = 25.0

    fun contains(lat: Double, lng: Double): Boolean =
        insideBorder(lat, lng) || Governorates.all.any { km(lat, lng, it.lat, it.lng) <= NEAR_KM }

    /** Inside the outline (ray casting). */
    fun insideBorder(lat: Double, lng: Double): Boolean {
        var inside = false
        val n = BORDER.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = BORDER[2 * i]
            val yi = BORDER[2 * i + 1]
            val xj = BORDER[2 * j]
            val yj = BORDER[2 * j + 1]
            if ((yi > lat) != (yj > lat) && lng < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    private fun km(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = Math.toRadians(1.0)
        val a = sin((lat2 - lat1) * r / 2).pow(2) + cos(lat1 * r) * cos(lat2 * r) * sin((lng2 - lng1) * r / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(a))
    }
}
