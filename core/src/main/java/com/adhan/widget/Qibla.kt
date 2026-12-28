package com.adhan.widget

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The way to the Kaaba, for the phone's and the watch's compasses. */
object Qibla {
    const val KAABA_LAT = 21.422487
    const val KAABA_LNG = 39.826206

    /** Initial great-circle bearing (degrees from true north). */
    fun bearingTo(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lng2 - lng1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return ((Math.toDegrees(atan2(y, x)) + 360) % 360).toFloat()
    }

    fun from(lat: Double, lng: Double): Float = bearingTo(lat, lng, KAABA_LAT, KAABA_LNG)

    /** How far to turn from [heading] to [bearing], the short way: right is above zero, left below. */
    fun turn(bearing: Float, heading: Float): Float = ((bearing - heading + 540f) % 360f) - 180f
}
