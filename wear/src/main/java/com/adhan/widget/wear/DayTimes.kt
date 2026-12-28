package com.adhan.widget.wear

import android.content.Context
import android.content.SharedPreferences
import com.adhan.widget.CalcMethod
import com.adhan.widget.PrayerCalculator
import com.adhan.widget.SharedTimes
import com.adhan.widget.WatchFace
import com.adhan.widget.WatchPlan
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
 * The phone's settings as last synced to the watch (see [SyncService]). Before the first sync,
 * or with no city chosen on the phone, the times are Makkah's, and the app says to open Mithana on the phone.
 */
object WearSettings {
    const val MODE_BOTH = 0
    const val MODE_WATCH = 1
    const val MODE_PHONE = 2

    private val MAKKAH = Place(21.4225, 39.8262, ZoneId.of("Asia/Riyadh"), method = null)

    fun sp(ctx: Context) = ctx.getSharedPreferences("wear", Context.MODE_PRIVATE)

    fun synced(ctx: Context) = sp(ctx).contains("lat_s")

    /** Whether a city is chosen on the phone; until then what it sends is only its default one. */
    internal const val PLACED = "placed"

    /** The place is the user's own. */
    fun hasPlace(ctx: Context) = synced(ctx) && sp(ctx).getBoolean(PLACED, true)

    fun place(ctx: Context): Place {
        val p = sp(ctx)
        if (!hasPlace(ctx)) return MAKKAH
        return Place(
            lat = p.getString("lat_s", null)?.toDoubleOrNull() ?: 0.0,
            lng = p.getString("lng_s", null)?.toDoubleOrNull() ?: 0.0,
            zone = runCatching { ZoneId.of(p.getString("zone", null)) }.getOrDefault(ZoneId.systemDefault()),
            method = p.getString("method", null)?.let { n -> CalcMethod.entries.firstOrNull { it.name == n } },
            hijriOffset = p.getInt("hijri_offset", 0),
            adjust = p.getString("adjust", "")!!.split(',').mapNotNull { it.trim().toIntOrNull() },
        )
    }

    /** Whose midnight changes the date: the phone's place, or the watch's own until it is known. */
    fun zone(ctx: Context): ZoneId = if (hasPlace(ctx)) place(ctx).zone else ZoneId.systemDefault()

    fun use24h(ctx: Context): Boolean =
        if (synced(ctx)) sp(ctx).getBoolean("h24", false) else android.text.format.DateFormat.is24HourFormat(ctx)

    fun hijriOffset(ctx: Context) = sp(ctx).getInt("hijri_offset", 0)

    fun arabicDigits(ctx: Context) = sp(ctx).getBoolean("arabic_digits", false)

    /** Whether the watch itself alerts for prayer [i]: the phone's adhan is on for it and the choice isn't «phone only». */
    fun alertOn(ctx: Context, i: Int): Boolean {
        val p = sp(ctx)
        return p.getBoolean("alerts", false) && p.getInt("mode", MODE_BOTH) != MODE_PHONE &&
            p.getString("prayers", "")!!.getOrNull(i) == '1'
    }

    /** Anything at all alerts here, so exact alarms and notifications are needed. */
    fun anyAlert(ctx: Context) = (0..5).any { alertOn(ctx, it) } ||
        !muted(ctx) && ((0..5).any { reminder(ctx, it) > 0 || iqama(ctx, it) } || WatchPlan.NUDGES.any { nudge(ctx, it) })

    /** No alerts from the watch: no place from the phone yet, or the phone's choice is «phone only». */
    fun muted(ctx: Context) = !hasPlace(ctx) || sp(ctx).getInt("mode", MODE_BOTH) == MODE_PHONE

    // ---- The method and minutes: one setting with the phone ([SharedTimes]) ----

    /** They can be changed here: the phone's app is one that takes the change. */
    fun canSetTimes(ctx: Context) = hasPlace(ctx) && sp(ctx).contains(SharedTimes.SEEN)

    fun setMethod(ctx: Context, m: CalcMethod?) = changeTimes(ctx) { if (m == null) remove("method") else putString("method", m.name) }

    fun setMinutes(ctx: Context, minutes: List<Int>) = changeTimes(ctx) { putString("adjust", minutes.joinToString(",")) }

    private fun changeTimes(ctx: Context, change: SharedPreferences.Editor.() -> Unit) {
        val p = sp(ctx)
        p.edit().apply(change)
            .putLong(CHANGED, SharedTimes.stamp(System.currentTimeMillis(), maxOf(p.getLong(SharedTimes.SEEN, 0L), p.getLong(CHANGED, 0L))))
            // The minutes belong to the city they were set in, whatever the phone's is by the time it hears.
            .putString("own_lat", p.getString("lat_s", null)).putString("own_lng", p.getString("lng_s", null))
            .apply()
    }

    /** When the phone's place last became another city. */
    internal const val PLACE_CHANGED = "place_changed_at"

    /** Another city, not the same one moved a little (as on the phone). */
    internal fun otherCity(from: Place, lat: Double, lng: Double): Boolean {
        val meters = FloatArray(1)
        android.location.Location.distanceBetween(from.lat, from.lng, lat, lng, meters)
        return meters[0] > 50_000f
    }

    /** When the change that still waits for the phone was made. */
    internal const val CHANGED = "own_times"

    /** The change the phone hasn't seen yet, if any. */
    fun waitingChange(ctx: Context): SharedTimes.Change? {
        val p = sp(ctx)
        val at = p.getLong(CHANGED, 0L)
        if (!canSetTimes(ctx) || !SharedTimes.waiting(at, p.getLong(SharedTimes.SEEN, 0L))) return null
        val minutes = place(ctx).adjust
        return SharedTimes.Change(
            at, p.getString("method", null) ?: "", (0..5).map { minutes.getOrElse(it) { 0 } },
            p.getString("own_lat", null)?.toDoubleOrNull() ?: return null, p.getString("own_lng", null)?.toDoubleOrNull() ?: return null,
        )
    }

    // ---- The alerts besides the adhan: as on the phone until chosen here ----

    private const val REMINDER = "w_reminder"
    private const val IQAMA = "w_iqama"
    private fun nudgeKey(kind: Int) = "w_nudge_$kind"

    private fun ints(ctx: Context, key: String) = sp(ctx).getString(key, "")!!.split(',').mapNotNull { it.toIntOrNull() }

    /** Minutes before every adhan chosen on the watch (0 = none); null = as on the phone. */
    fun reminderChoice(ctx: Context): Int? = sp(ctx).getInt(REMINDER, -1).takeIf { it >= 0 }
    fun setReminder(ctx: Context, minutes: Int?) =
        sp(ctx).edit().apply { if (minutes == null) remove(REMINDER) else putInt(REMINDER, minutes) }.apply()

    fun phoneReminder(ctx: Context, i: Int) = ints(ctx, "reminders").getOrElse(i) { 0 }
    fun reminder(ctx: Context, i: Int): Int =
        if (i == PrayerCalculator.SUNRISE) 0 else reminderChoice(ctx) ?: phoneReminder(ctx, i)

    fun phoneIqama(ctx: Context, i: Int) =
        sp(ctx).getBoolean("iqama_alert", false) && sp(ctx).getBoolean("alerts", false) && sp(ctx).getString("prayers", "")!!.getOrNull(i) == '1'
    fun iqamaOn(ctx: Context) = sp(ctx).getBoolean(IQAMA, (0..5).any { phoneIqama(ctx, it) })
    fun setIqama(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(IQAMA, on).apply()
    fun iqama(ctx: Context, i: Int): Boolean =
        i != PrayerCalculator.SUNRISE && if (sp(ctx).contains(IQAMA)) iqamaOn(ctx) else phoneIqama(ctx, i)
    fun iqamaMinutes(ctx: Context, i: Int) = ints(ctx, "iqama_minutes").getOrElse(i) { DEFAULT_IQAMA[i] }
    private val DEFAULT_IQAMA = intArrayOf(25, 0, 20, 20, 10, 20)

    fun phoneNudge(ctx: Context, kind: Int) = kind in ints(ctx, "nudges")
    fun nudge(ctx: Context, kind: Int) = sp(ctx).getBoolean(nudgeKey(kind), phoneNudge(ctx, kind))
    fun setNudge(ctx: Context, kind: Int, on: Boolean) = sp(ctx).edit().putBoolean(nudgeKey(kind), on).apply()
    /** The phone's minutes, one for each of [WatchPlan.NUDGES]. */
    fun nudgeMinutes(ctx: Context, kind: Int) =
        ints(ctx, "nudge_minutes").getOrElse(WatchPlan.NUDGES.indexOf(kind)) { WatchPlan.defaultMinutes(kind) }

    /** Something here was chosen apart from the phone. */
    fun hasOwnChoices(ctx: Context) = ownKeys().any { sp(ctx).contains(it) }
    fun followPhone(ctx: Context) = sp(ctx).edit().apply { ownKeys().forEach { remove(it) } }.apply()
    private fun ownKeys() = WatchPlan.NUDGES.map(::nudgeKey) + REMINDER + IQAMA

    fun choices(ctx: Context) = if (muted(ctx)) WatchPlan.Choices(adhan = { false }) else WatchPlan.Choices(
        adhan = { alertOn(ctx, it) },
        reminder = { reminder(ctx, it) },
        iqama = { iqama(ctx, it) },
        iqamaMinutes = { iqamaMinutes(ctx, it) },
        nudge = { nudge(ctx, it) },
        nudgeMinutes = { nudgeMinutes(ctx, it) },
    )

    /** The phone gives this alert too (its notification reaches a watch near it that can't alert on time). */
    fun phoneGives(ctx: Context, e: WatchPlan.Event) = when (e.type) {
        WatchPlan.Type.ADHAN -> true
        WatchPlan.Type.REMINDER -> phoneReminder(ctx, e.id) > 0
        WatchPlan.Type.IQAMA -> phoneIqama(ctx, e.id)
        WatchPlan.Type.NUDGE -> phoneNudge(ctx, e.id)
    }

    // ---- The watch's own ----

    /** How strong the vibration is: 0 light, 1 regular, 2 strong. */
    fun strength(ctx: Context) = sp(ctx).getInt("w_strength", 1).coerceIn(0, 2)
    fun setStrength(ctx: Context, v: Int) = sp(ctx).edit().putInt("w_strength", v).apply()

    /** The screen the app opens on: star, list or grid. */
    fun firstScreen(ctx: Context) = sp(ctx).getInt("w_first", 0).coerceIn(0, 2)
    fun setFirstScreen(ctx: Context, v: Int) = sp(ctx).edit().putInt("w_first", v).apply()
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

        /** How far time [i] can be moved on [date], as on the phone: never past the times next to it. */
        fun minutesRange(date: LocalDate, i: Int, p: Place): IntRange {
            val raw = rawFor(date, p)
            val m = IntArray(raw.size) { p.adjust.getOrElse(it) { 0 } }
            val prevIsha = compute(date.minusDays(1), p)[PrayerCalculator.ISHA]
            val nextFajr = compute(date.plusDays(1), p)[PrayerCalculator.FAJR]
            val r = PrayerCalculator.adjustRange(i, raw, m, prevIsha, nextFajr)
            return minOf(r.first, m[i])..maxOf(r.last, m[i])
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

        /** The waits from [now] on, for the tile, the watch face and the star ([WatchFace.spans]). */
        fun spans(ctx: Context, now: Long, iqama: Boolean): List<WatchFace.Span> =
            WatchFace.spans(days(now, WearSettings.place(ctx)), now, if (iqama) { i -> WearSettings.iqamaMinutes(ctx, i) } else null)

        /** Yesterday to tomorrow, for the alerts ([WatchPlan]). */
        fun days(nowMs: Long, p: Place): List<Pair<LocalDate, LongArray>> {
            val today = Instant.ofEpochMilli(nowMs).atZone(p.zone).toLocalDate()
            return (-1L..2L).map { today.plusDays(it) }.map { it to compute(it, p) }
        }

        /**
         * Prayer times from [nowMs] on (yesterday's after-midnight Isha, as on the phone, then today's
         * and tomorrow's) in order, no two at the same moment ([WatchPlan.coming]).
         */
        fun upcoming(nowMs: Long, p: Place): List<Triple<Int, Long, LocalDate>> {
            val today = Instant.ofEpochMilli(nowMs).atZone(p.zone).toLocalDate()
            return WatchPlan.coming((-1L..1L).map { today.plusDays(it) }.map { it to compute(it, p) }, nowMs)
        }
    }
}
