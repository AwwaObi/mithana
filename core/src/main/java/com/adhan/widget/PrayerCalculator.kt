package com.adhan.widget

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * The common calculation methods (the angles PrayTimes.org lists). Umm al-Qura is the official
 * Saudi one: Fajr at 18.5°, Isha 90 minutes after Maghrib, 120 in Ramadan.
 * [ishaMinutes] > 0 means Isha is a fixed interval after Maghrib instead of a sun angle.
 * [arName] is the Arabic name; the phone app shows it translated (`label` there).
 */
enum class CalcMethod(val arName: String, val fajrAngle: Double, val ishaAngle: Double, val ishaMinutes: Int) {
    UMM_AL_QURA("تقويم أم القرى", 18.5, 0.0, 90),
    MWL("رابطة العالم الإسلامي", 18.0, 17.0, 0),
    EGYPT("الهيئة المصرية العامة للمساحة", 19.5, 17.5, 0),
    KARACHI("جامعة العلوم الإسلامية بكراتشي", 18.0, 18.0, 0),
    ISNA("الجمعية الإسلامية لأمريكا الشمالية (ISNA)", 15.0, 15.0, 0),
    GULF("منطقة الخليج", 19.5, 0.0, 90),
    KUWAIT("الكويت", 18.0, 17.5, 0),
    QATAR("قطر", 18.0, 0.0, 90),
    SINGAPORE("سنغافورة وماليزيا وإندونيسيا", 20.0, 18.0, 0),
    MOROCCO("المملكة المغربية", 19.0, 17.0, 0),
    FRANCE("اتحاد المنظمات الإسلامية في فرنسا (١٢°)", 12.0, 12.0, 0),
    RUSSIA("الإدارة الدينية لمسلمي روسيا", 16.0, 15.0, 0);

    companion object {
        /**
         * The usual method where the phone's (or the chosen city's) time zone is, so a new user
         * anywhere starts with the times of their mosques; [MWL] where none is set.
         */
        fun forZone(zone: String): CalcMethod = when {
            zone == "Asia/Riyadh" -> UMM_AL_QURA
            zone in setOf("Asia/Dubai", "Asia/Muscat", "Asia/Bahrain") -> GULF
            zone == "Asia/Kuwait" -> KUWAIT
            zone == "Asia/Qatar" -> QATAR
            zone in setOf("Africa/Cairo", "Africa/Khartoum", "Africa/Tripoli") -> EGYPT
            zone in HANAFI_ZONES -> KARACHI
            zone in setOf(
                "Asia/Singapore", "Asia/Kuala_Lumpur", "Asia/Kuching", "Asia/Brunei",
                "Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura", "Asia/Pontianak",
            ) -> SINGAPORE
            zone == "Africa/Casablanca" || zone == "Africa/El_Aaiun" -> MOROCCO
            zone.startsWith("America/") || zone.startsWith("US/") || zone.startsWith("Canada/") -> ISNA
            else -> MWL
        }

        /** Where Asr is usually by the Hanafi way (twice the shadow). */
        val HANAFI_ZONES = setOf("Asia/Karachi", "Asia/Kolkata", "Asia/Calcutta", "Asia/Dhaka", "Asia/Kabul")

        /**
         * Asr as the country's own table has it: by the Hanafi way only with the Karachi method, or
         * automatically where that is the usual way. A method chosen by hand keeps its own Asr, so
         * Umm al-Qura stays Umm al-Qura's when travelling. [chosen] null = automatic.
         */
        fun hanafi(chosen: CalcMethod?, zone: String): Boolean =
            if (chosen != null) chosen == KARACHI else zone in HANAFI_ZONES
    }
}

/**
 * Offline prayer-time calculation (same astronomy as PrayTimes.org).
 * Times are returned as epoch millis, rounded to the nearest minute.
 */
object PrayerCalculator {
    const val FAJR = 0
    const val SUNRISE = 1
    const val DHUHR = 2
    const val ASR = 3
    const val MAGHRIB = 4
    const val ISHA = 5

    private const val RISE_SET_ANGLE = 0.833

    fun compute(
        date: LocalDate,
        lat: Double,
        lng: Double,
        zone: ZoneId,
        method: CalcMethod,
        hanafi: Boolean,
        ramadan: Boolean,
    ): LongArray {
        var hours = hours(date, lat, lng, zone, method, hanafi, ramadan)
        // Polar day or night, or days when the sun barely rises: some times don't exist (NaN) or
        // come out of order. Use the times of the nearest latitude where they all do (48.5°).
        if (!usable(hours) && abs(lat) > FALLBACK_LATITUDE) {
            hours = hours(date, lat.coerceIn(-FALLBACK_LATITUDE, FALLBACK_LATITUDE), lng, zone, method, hanafi, ramadan)
        }
        // Never expected below 48.5°: keep the day's middle for a missing time rather than crash.
        for (i in hours.indices) if (!hours[i].isFinite()) hours[i] = hours[DHUHR].takeIf { it.isFinite() } ?: 12.0
        val offset = date.atTime(12, 0).atZone(zone).offset
        val base = date.atStartOfDay().toEpochSecond(offset) * 1000L
        return hours.map { base + (it * 60.0).roundToLong() * 60_000L }.toLongArray()
    }

    /**
     * The day's [times] moved by the user's own [minutes] (one per time, as in the times; earlier
     * when negative), to match a mosque's table. The day's order always holds: a time never comes
     * at or before the one before it (it is then a minute after that one). With [nextFajr] (the
     * next day's adjusted Fajr), Isha also stays a minute before it: a short night (high latitudes
     * in summer) may not have room for minutes chosen on a long one.
     */
    fun adjust(times: LongArray, minutes: IntArray, nextFajr: Long? = null): LongArray {
        val out = LongArray(times.size) { times[it] + (minutes.getOrNull(it) ?: 0) * 60_000L }
        for (i in 1 until out.size) if (out[i] <= out[i - 1]) out[i] = out[i - 1] + 60_000L
        val last = out.size - 1
        if (nextFajr != null && last > 0 && out[last] >= nextFajr) {
            out[last] = maxOf(nextFajr - 60_000L, out[last - 1] + 60_000L)
        }
        return out
    }

    /**
     * How far (in minutes, as a range) time [i] may be moved on a day whose times are [raw] and the
     * other times moved by [minutes]: never reaching the time before it or the one after it (Fajr
     * after the day before's Isha [prevIsha], Isha before the next day's Fajr [nextFajr]).
     */
    fun adjustRange(i: Int, raw: LongArray, minutes: IntArray, prevIsha: Long, nextFajr: Long): IntRange {
        fun at(k: Int) = raw[k] + (minutes.getOrNull(k) ?: 0) * 60_000L
        val before = if (i == 0) prevIsha else at(i - 1)
        val after = if (i == raw.size - 1) nextFajr else at(i + 1)
        val lo = Math.floorDiv(before - raw[i], 60_000L).toInt() + 1
        val hi = -Math.floorDiv(raw[i] - after, 60_000L).toInt() - 1
        return if (lo <= hi) lo..hi else 0..0
    }

    /** Above this latitude some days have no sunrise/sunset or twilight angle (see [compute]). */
    const val FALLBACK_LATITUDE = 48.5

    /** Every time exists and they follow each other in the day's order. */
    private fun usable(h: DoubleArray) = h.all { it.isFinite() } && (1 until h.size).all { h[it] > h[it - 1] }

    /** How the day's times were found when the usual way doesn't work there. */
    enum class Approximation {
        NONE,
        /** Times of the nearest latitude where they all exist (48.5°), see [compute]. */
        NEAREST_LATITUDE,
        /** The sun doesn't reach the Fajr (or Isha) angle tonight: that time is a share of the night. */
        TWILIGHT,
    }

    fun approximation(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, method: CalcMethod, ramadan: Boolean): Approximation {
        if (abs(lat) > FALLBACK_LATITUDE && !usable(hours(date, lat, lng, zone, method, false, ramadan))) {
            return Approximation.NEAREST_LATITUDE
        }
        val jd = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15.0 * 24.0)
        val fajrMissing = sunAngleTime(jd, lat, method.fajrAngle, 5.0 / 24, ccw = true).isNaN()
        val ishaMissing = method.ishaMinutes <= 0 && sunAngleTime(jd, lat, method.ishaAngle, 18.0 / 24, ccw = false).isNaN()
        return if (fajrMissing || ishaMissing) Approximation.TWILIGHT else Approximation.NONE
    }

    /** Whether some of the times shown for this place and day are approximate (see [Approximation]). */
    fun isApproximate(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, method: CalcMethod, ramadan: Boolean): Boolean =
        approximation(date, lat, lng, zone, method, ramadan) != Approximation.NONE

    /** The six times as hours of the local day (may be NaN where the sun doesn't reach an angle). */
    private fun hours(
        date: LocalDate,
        lat: Double,
        lng: Double,
        zone: ZoneId,
        method: CalcMethod,
        hanafi: Boolean,
        ramadan: Boolean,
    ): DoubleArray {
        val offset = date.atTime(12, 0).atZone(zone).offset
        val tz = offset.totalSeconds / 3600.0
        val jd = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15.0 * 24.0)
        val shift = tz - lng / 15.0

        var fajr = sunAngleTime(jd, lat, method.fajrAngle, 5.0 / 24, ccw = true) + shift
        val sunrise = sunAngleTime(jd, lat, RISE_SET_ANGLE, 6.0 / 24, ccw = true) + shift
        val dhuhr = midDay(jd, 12.0 / 24) + shift
        val asr = asrTime(jd, lat, if (hanafi) 2.0 else 1.0, 13.0 / 24) + shift
        val sunset = sunAngleTime(jd, lat, RISE_SET_ANGLE, 18.0 / 24, ccw = false) + shift
        val maghrib = sunset

        val night = fixHour(sunrise - sunset)
        if (fajr.isNaN()) fajr = sunrise - night * method.fajrAngle / 60.0

        var isha = if (method.ishaMinutes > 0) {
            val extra = if (ramadan && method == CalcMethod.UMM_AL_QURA) 30 else 0
            maghrib + (method.ishaMinutes + extra) / 60.0
        } else {
            sunAngleTime(jd, lat, method.ishaAngle, 18.0 / 24, ccw = false) + shift
        }
        if (isha.isNaN()) isha = sunset + night * method.ishaAngle / 60.0
        return doubleArrayOf(fajr, sunrise, dhuhr, asr, maghrib, isha)
    }

    // ---- astronomy ----

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    /** Returns [declination, equation of time]. */
    private fun sunPosition(jd: Double): DoubleArray {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g))
        val e = 23.439 - 0.00000036 * d
        val ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15.0
        val eqt = q / 15.0 - fixHour(ra)
        val decl = darcsin(dsin(e) * dsin(l))
        return doubleArrayOf(decl, eqt)
    }

    private fun midDay(jd: Double, t: Double): Double = fixHour(12 - sunPosition(jd + t)[1])

    private fun sunAngleTime(jd: Double, lat: Double, angle: Double, t: Double, ccw: Boolean): Double {
        val decl = sunPosition(jd + t)[0]
        val noon = midDay(jd, t)
        val tt = darccos((-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))) / 15.0
        return noon + if (ccw) -tt else tt
    }

    private fun asrTime(jd: Double, lat: Double, factor: Double, t: Double): Double {
        val decl = sunPosition(jd + t)[0]
        val angle = -darccot(factor + dtan(abs(lat - decl)))
        return sunAngleTime(jd, lat, angle, t, ccw = false)
    }

    private fun dsin(d: Double) = sin(Math.toRadians(d))
    private fun dcos(d: Double) = cos(Math.toRadians(d))
    private fun dtan(d: Double) = tan(Math.toRadians(d))
    private fun darcsin(x: Double) = Math.toDegrees(asin(x))
    private fun darccos(x: Double) = Math.toDegrees(acos(x))
    private fun darctan2(y: Double, x: Double) = Math.toDegrees(atan2(y, x))
    private fun darccot(x: Double) = Math.toDegrees(atan(1 / x))
    private fun fixAngle(a: Double) = a - 360.0 * floor(a / 360.0)
    private fun fixHour(a: Double) = a - 24.0 * floor(a / 24.0)
}
