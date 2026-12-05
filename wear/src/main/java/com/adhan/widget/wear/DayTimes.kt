package com.adhan.widget.wear

import android.content.Context
import com.adhan.widget.CalcMethod
import com.adhan.widget.PrayerCalculator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/** Where the times are computed for, with the phone's method and Hijri offset. */
data class Place(
    val lat: Double, val lng: Double, val zone: ZoneId, val method: CalcMethod?, val hijriOffset: Int = 0,
    /** The phone's own minutes per time ([PrayerCalculator.adjust]); empty = none. */
    val adjust: List<Int> = emptyList(),
)

/**
 * The phone's settings as last synced to the watch (see [SyncService]). Before the first sync
 * the times are Makkah's, and the app says to open Mithana on the phone.
 */
object WearSettings {
    const val MODE_BOTH = 0
    const val MODE_WATCH = 1
    const val MODE_PHONE = 2

    private val MAKKAH = Place(21.4225, 39.8262, ZoneId.of("Asia/Riyadh"), method = null)

    fun sp(ctx: Context) = ctx.getSharedPreferences("wear", Context.MODE_PRIVATE)

    fun synced(ctx: Context) = sp(ctx).contains("lat_s")

    fun place(ctx: Context): Place {
        val p = sp(ctx)
        if (!p.contains("lat_s")) return MAKKAH
        return Place(
            lat = p.getString("lat_s", null)?.toDoubleOrNull() ?: 0.0,
            lng = p.getString("lng_s", null)?.toDoubleOrNull() ?: 0.0,
            zone = runCatching { ZoneId.of(p.getString("zone", null)) }.getOrDefault(ZoneId.systemDefault()),
            method = p.getString("method", null)?.let { n -> CalcMethod.entries.firstOrNull { it.name == n } },
            hijriOffset = p.getInt("hijri_offset", 0),
            adjust = p.getString("adjust", "")!!.split(',').mapNotNull { it.trim().toIntOrNull() },
        )
    }

    fun use24h(ctx: Context): Boolean =
        if (synced(ctx)) sp(ctx).getBoolean("h24", false) else android.text.format.DateFormat.is24HourFormat(ctx)

    fun arabicDigits(ctx: Context) = sp(ctx).getBoolean("arabic_digits", false)

    /** Whether the watch itself alerts for prayer [i]: the phone's adhan is on for it and the choice isn't «phone only». */
    fun alertOn(ctx: Context, i: Int): Boolean {
        val p = sp(ctx)
        return p.getBoolean("alerts", false) && p.getInt("mode", MODE_BOTH) != MODE_PHONE &&
            p.getString("prayers", "")!!.getOrNull(i) == '1'
    }

    fun anyAlert(ctx: Context) = (0..5).any { alertOn(ctx, it) }
}

/** The six times to show and which prayer comes next ([times] are tomorrow's after Isha). */
class DayTimes(val times: LongArray, val next: Int, val zone: ZoneId, val date: LocalDate, private val nowMs: Long) {
    /** Already come: shown faded. By time, so sunrise still to come before Dhuhr stays clear. */
    fun past(i: Int) = times[i] <= nowMs

    companion object {
        fun at(nowMs: Long, p: Place): DayTimes {
            val today = Instant.ofEpochMilli(nowMs).atZone(p.zone).toLocalDate()
            // Yesterday's table first, as on the phone: far north, Isha can come after midnight.
            val yesterday = today.minusDays(1)
            val y = compute(yesterday, p)
            val yNext = y.indices.firstOrNull { it != PrayerCalculator.SUNRISE && y[it] > nowMs }
            if (yNext != null) return DayTimes(y, yNext, p.zone, yesterday, nowMs)
            var date = today
            var t = compute(date, p)
            // Sunrise is not a prayer: the next one is never it (as on the phone).
            var next = t.indices.firstOrNull { it != PrayerCalculator.SUNRISE && t[it] > nowMs } ?: -1
            if (next < 0) {
                date = today.plusDays(1)
                t = compute(date, p)
                next = PrayerCalculator.FAJR
            }
            return DayTimes(t, next, p.zone, date, nowMs)
        }

        fun compute(date: LocalDate, p: Place): LongArray {
            val raw = rawFor(date, p)
            if (p.adjust.none { it != 0 }) return raw
            val m = p.adjust.toIntArray()
            // Isha stays before the next day's (adjusted) Fajr, as on the phone; that day is worked
            // out only when Isha comes near it.
            val out = PrayerCalculator.adjust(raw, m)
            val fajrMin = (m.getOrNull(PrayerCalculator.FAJR) ?: 0) * 60_000L
            if (out[PrayerCalculator.ISHA] < raw[PrayerCalculator.FAJR] + fajrMin + NEAR_NEXT_FAJR) return out
            return PrayerCalculator.adjust(raw, m, rawFor(date.plusDays(1), p)[PrayerCalculator.FAJR] + fajrMin)
        }

        /** A day after this Fajr, less two hours: a clock change moves the next Fajr by an hour. */
        private const val NEAR_NEXT_FAJR = 22 * 3_600_000L

        private fun rawFor(date: LocalDate, p: Place): LongArray {
            val zoneId = p.zone.id
            val method = p.method ?: CalcMethod.forZone(zoneId)
            val ramadan = runCatching {
                HijrahDate.from(date.plusDays(p.hijriOffset.toLong())).get(ChronoField.MONTH_OF_YEAR) == 9
            }.getOrDefault(false)
            return PrayerCalculator.compute(date, p.lat, p.lng, p.zone, method, CalcMethod.hanafi(p.method, zoneId), ramadan)
        }

        /**
         * Prayer times from [nowMs] on (yesterday's after-midnight Isha, as on the phone, then today's
         * and tomorrow's) in order; sunrise only [withSunrise].
         */
        fun upcoming(nowMs: Long, p: Place, withSunrise: Boolean = false): List<Triple<Int, Long, LocalDate>> {
            val today = Instant.ofEpochMilli(nowMs).atZone(p.zone).toLocalDate()
            return (-1L..1L).flatMap { d ->
                val date = today.plusDays(d)
                val t = compute(date, p)
                t.indices.filter { withSunrise || it != PrayerCalculator.SUNRISE }.map { Triple(it, t[it], date) }
            }.filter { it.second > nowMs }.sortedBy { it.second }
        }
    }
}
