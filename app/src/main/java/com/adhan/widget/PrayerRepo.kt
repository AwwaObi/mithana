package com.adhan.widget

import android.annotation.SuppressLint
import android.content.Context
import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

object PrayerRepo {
    private val NAMES = arrayOf(t("الفجر"), t("الشروق"), t("الظهر"), t("العصر"), t("المغرب"), t("العشاء"))

    data class Next(val index: Int, val millis: Long, val date: LocalDate)

    fun name(index: Int, date: LocalDate): String =
        if (index == PrayerCalculator.DHUHR && date.dayOfWeek == DayOfWeek.FRIDAY) t("الجمعة") else NAMES[index]

    fun today(ctx: Context): LocalDate = LocalDate.now(AppPrefs.location(ctx).zoneId)

    fun timesFor(ctx: Context, date: LocalDate): LongArray =
        timesFor(ctx, date, AppPrefs.location(ctx))

    /**
     * Times for any place (the travel widget uses this for the second city). The user's own
     * minutes ([TimeAdjust]) apply to the app's own city only: they match its mosque's table.
     */
    fun timesFor(ctx: Context, date: LocalDate, loc: LocationInfo): LongArray {
        val raw = rawTimesFor(ctx, date, loc)
        val home = AppPrefs.location(ctx)
        if (loc.lat != home.lat || loc.lng != home.lng || !TimeAdjust.active(ctx)) return raw
        return TimeAdjust.apply(ctx, raw) { rawTimesFor(ctx, date.plusDays(1), loc)[PrayerCalculator.FAJR] }
    }

    /** The calculated times, without the user's own minutes (the sky follows the real sun). */
    fun rawTimesFor(ctx: Context, date: LocalDate, loc: LocationInfo = AppPrefs.location(ctx)): LongArray =
        PrayerCalculator.compute(
            date, loc.lat, loc.lng, loc.zoneId,
            CalcPrefs.method(ctx, loc), hanafi = CalcPrefs.hanafi(ctx, loc),
            ramadan = Hijri.isRamadan(date, loc.zoneId),
        )

    /**
     * Today's sunrise and sunset (sunset = Maghrib in the Umm al-Qura method), or null if the sun
     * doesn't rise and set normally on [date] at this place.
     */
    fun sunTimes(ctx: Context, date: LocalDate): Pair<Long, Long>? = runCatching {
        val t = rawTimesFor(ctx, date)
        val rise = t[PrayerCalculator.SUNRISE]
        val set = t[PrayerCalculator.MAGHRIB]
        if (set > rise && set - rise < 24 * 3_600_000L) rise to set else null
    }.getOrNull()

    /** The next prayer (sunrise is skipped, it is not a prayer). */
    fun next(ctx: Context, now: Long = System.currentTimeMillis()): Next =
        next(ctx, now, AppPrefs.location(ctx))

    /** The next prayer in [loc], used by the second-city widget. */
    fun next(ctx: Context, now: Long, loc: LocationInfo): Next {
        val today = LocalDate.now(loc.zoneId)
        // Yesterday's table too: far north, Isha can come after midnight (and after the next
        // day's Fajr would be looked for), so the nearest time after now wins, whatever its day.
        val days = (-1L..1L).map { today.plusDays(it) }.map { it to timesFor(ctx, it, loc) }
        return nextFrom(days, now) ?: Next(PrayerCalculator.FAJR, days.last().second[PrayerCalculator.FAJR], days.last().first)
    }

    /** The nearest prayer (sunrise skipped) after [now] among the [days]' tables, or null. */
    fun nextFrom(days: List<Pair<LocalDate, LongArray>>, now: Long): Next? {
        var best: Next? = null
        for ((date, times) in days) for (i in times.indices) {
            if (i == PrayerCalculator.SUNRISE || times[i] <= now) continue
            if (best == null || times[i] < best.millis) best = Next(i, times[i], date)
        }
        return best
    }

    /**
     * The app's language for dates and times (ص / م and Arabic month names, or English), always
     * with Latin digits; the digits setting and widgets convert them if asked.
     */
    val AR: Locale get() = L.locale

    /**
     * Default iqama delay in minutes after each adhan (index 1, sunrise, has none): Fajr 25,
     * Dhuhr 20, Asr 20, Maghrib 10, Isha 20. Common intervals, not an official rule for every
     * mosque (the Ministry has set other intervals at times, e.g. during Hajj); each one can be
     * changed in the alerts settings to match one's own mosque.
     */
    val DEFAULT_IQAMA_MINUTES = intArrayOf(25, 0, 20, 20, 10, 20)

    /** The iqama delays chosen in the app (the defaults until changed). */
    fun iqamaMinutes(ctx: Context): IntArray = IntArray(6) { IqamaPrefs.minutes(ctx, it) }

    /**
     * Iqama time from the adhan time, or null for sunrise, for Friday's Dhuhr (Jumu'ah follows
     * the khutbah) and for an index that isn't a prayer.
     */
    fun iqamaMillis(index: Int, adhan: Long, date: LocalDate, minutes: IntArray = DEFAULT_IQAMA_MINUTES): Long? {
        if (index !in 0..5 || index == PrayerCalculator.SUNRISE) return null
        if (index == PrayerCalculator.DHUHR && date.dayOfWeek == DayOfWeek.FRIDAY) return null
        return adhan + minutes[index] * 60_000L
    }

    /** A prayer whose adhan has passed but whose iqama hasn't yet. */
    data class IqamaWindow(val index: Int, val adhan: Long, val iqama: Long)

    fun currentIqama(ctx: Context, now: Long = System.currentTimeMillis()): IqamaWindow? {
        val today = today(ctx)
        // Yesterday's too: its Isha may fall after midnight.
        val days = listOf(today.minusDays(1), today).map { it to timesFor(ctx, it) }
        return iqamaFrom(days, now, iqamaMinutes(ctx))
    }

    /** The latest prayer among the [days]' tables whose adhan has passed and iqama hasn't. */
    fun iqamaFrom(days: List<Pair<LocalDate, LongArray>>, now: Long, minutes: IntArray): IqamaWindow? {
        var best: IqamaWindow? = null
        for ((date, times) in days) for (i in times.indices) {
            val iqama = iqamaMillis(i, times[i], date, minutes) ?: continue
            if (now >= times[i] && now < iqama && (best == null || times[i] > best.adhan)) best = IqamaWindow(i, times[i], iqama)
        }
        return best
    }

    /** The prayer before [next] (sunrise skipped), for the progress bar between prayers. */
    fun previousMillis(ctx: Context, next: Next): Long {
        val times = timesFor(ctx, next.date)
        val prev = (next.index - 1 downTo 0).firstOrNull { it != PrayerCalculator.SUNRISE }
        return if (prev != null) times[prev] else timesFor(ctx, next.date.minusDays(1))[PrayerCalculator.ISHA]
    }

    fun formatTime(ctx: Context, millis: Long, withAmPm: Boolean = false): String =
        formatTime(ctx, millis, AppPrefs.location(ctx).zoneId, withAmPm)

    /** Time in an explicit zone, for the travel city. */
    fun formatTime(ctx: Context, millis: Long, zone: ZoneId, withAmPm: Boolean = false): String {
        val pattern = when {
            AppPrefs.use24h(ctx) -> "HH:mm"
            withAmPm -> "h:mm a"
            else -> "h:mm"
        }
        return L.digits(DateTimeFormatter.ofPattern(pattern, AR).format(Instant.ofEpochMilli(millis).atZone(zone)))
    }

    fun dayName(date: LocalDate): String = DateTimeFormatter.ofPattern("EEEE", AR).format(date)

    /** e.g. "24 أكتوبر (10)" — the month's number follows its name. */
    fun gregorian(date: LocalDate): String = DateTimeFormatter.ofPattern("d MMMM (M)", AR).format(date)
}

/**
 * The user's own minutes added to each calculated time (index as the times; earlier when
 * negative), to match their mosque. No fixed limit: only the neighbouring times bound it
 * ([PrayerCalculator.adjustRange]), and [PrayerCalculator.adjust] keeps the day's order.
 * They belong to the city they were set in (its mosque): in another city (a new one, or the
 * travel city swapped in) they rest, and come back with that city.
 */
object TimeAdjust {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("time_adjust", Context.MODE_PRIVATE)
    /** The six times' minutes for the app's city now (none in another city than theirs), read once. */
    fun all(ctx: Context): IntArray {
        val m = saved(ctx)
        return if (m.all { it == 0 }) m else AppPrefs.location(ctx).let { at(ctx, it.lat, it.lng) }
    }

    /** The minutes that apply with the app's city at [lat], [lng]: the saved ones in their own city, none in another. */
    internal fun at(ctx: Context, lat: Double, lng: Double): IntArray =
        if (setFor(ctx, lat, lng)) saved(ctx) else IntArray(6)

    private fun saved(ctx: Context): IntArray = sp(ctx).let { p -> IntArray(6) { p.getInt("m$it", 0) } }

    /** Time [i]'s minutes for the app's city now. */
    fun minutes(ctx: Context, i: Int): Int = all(ctx)[i]
    fun any(ctx: Context) = all(ctx).any { it != 0 }

    /** Places this close count as the same city (a new «موقعي الحالي» at home moves the point a little). */
    internal const val SAME_CITY_KM = 15.0

    /** Whether the city at [lat], [lng] is the one they were set for (minutes saved before that was kept: yes). */
    private fun setFor(ctx: Context, lat: Double, lng: Double): Boolean {
        val ownLat = sp(ctx).getString("lat", null)?.toDoubleOrNull() ?: return true
        val ownLng = sp(ctx).getString("lng", null)?.toDoubleOrNull() ?: return true
        return distanceKm(ownLat, ownLng, lat, lng) <= SAME_CITY_KM
    }

    internal fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2).let { it * it }
        return 2 * 6371.0 * Math.asin(Math.sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Minutes that apply now (saved, and the app is in their city). */
    fun active(ctx: Context) = any(ctx)

    /**
     * [raw] with the minutes, Isha kept before the next day's Fajr ([nextRawFajr], unmoved). That
     * day is worked out only when Isha comes near it (within two hours of a day after this Fajr: a clock change moves the next one by an hour).
     */
    fun apply(ctx: Context, raw: LongArray, nextRawFajr: () -> Long): LongArray {
        val m = all(ctx)
        if (m.all { it == 0 }) return raw
        return withMinutes(raw, m, nextRawFajr)
    }

    /** [raw] moved by [m], Isha bounded by the next day's Fajr only when it comes near it. */
    internal fun withMinutes(raw: LongArray, m: IntArray, nextRawFajr: () -> Long): LongArray {
        val out = PrayerCalculator.adjust(raw, m)
        val fajrMin = m[PrayerCalculator.FAJR] * 60_000L
        if (out[PrayerCalculator.ISHA] < raw[PrayerCalculator.FAJR] + fajrMin + 22 * 3_600_000L) return out
        return PrayerCalculator.adjust(raw, m, nextRawFajr() + fajrMin)
    }

    /**
     * Saves [v] minutes for time [i] and moves everything that follows the times. In another city
     * than the saved minutes' one, these start afresh for this city.
     */
    fun set(ctx: Context, i: Int, v: Int) {
        val home = AppPrefs.location(ctx)
        val e = sp(ctx).edit()
        if (!setFor(ctx, home.lat, home.lng)) e.clear()
        e.putString("lat", home.lat.toString()).putString("lng", home.lng.toString())
        if (v == 0) e.remove("m$i") else e.putInt("m$i", v)
        e.apply()
        changed(ctx)
    }

    fun reset(ctx: Context) {
        sp(ctx).edit().clear().apply()
        changed(ctx)
    }

    /** All six as changed on the watch, in the city at [lat], [lng]; the phone in another city by now keeps its own. */
    internal fun take(ctx: Context, minutes: List<Int>, lat: Double, lng: Double) {
        val home = AppPrefs.location(ctx)
        if (minutes.size != 6 || distanceKm(lat, lng, home.lat, home.lng) > SAME_CITY_KM) return
        if (minutes == all(ctx).toList()) return
        val e = sp(ctx).edit().clear()
        if (minutes.any { it != 0 }) e.putString("lat", home.lat.toString()).putString("lng", home.lng.toString())
        minutes.forEachIndexed { i, v -> if (v != 0) e.putInt("m$i", v) }
        e.apply()
    }

    /** The range time [i] may take today (see [PrayerCalculator.adjustRange]). */
    fun range(ctx: Context, i: Int): IntRange {
        return rangeOf(i, all(ctx), PrayerRepo.today(ctx)) { PrayerRepo.rawTimesFor(ctx, it) }
    }

    /** [range] on [today] with the minutes [m] over the unmoved times [rawOf] (also of a place not chosen yet). */
    internal fun rangeOf(i: Int, m: IntArray, today: LocalDate, rawOf: (LocalDate) -> LongArray): IntRange {
        val raw = rawOf(today)
        // Last night's Isha as the app uses it (bounded by this Fajr on a short night).
        val prevIsha = withMinutes(rawOf(today.minusDays(1)), m) { raw[PrayerCalculator.FAJR] }[PrayerCalculator.ISHA]
        val nextFajr = PrayerCalculator.adjust(rawOf(today.plusDays(1)), m)[PrayerCalculator.FAJR]
        val r = PrayerCalculator.adjustRange(i, raw, m, prevIsha, nextFajr)
        // A value saved on a longer day stays reachable (adjust() keeps the order anyway).
        return minOf(r.first, m[i])..maxOf(r.last, m[i])
    }

    private fun changed(ctx: Context) {
        WearLink.timesChanged(ctx)
        PrayerWidgetProvider.timesChanged(ctx)
        AlertScheduler.scheduleNext(ctx)  // tells the watch too
    }
}

/** The iqama delay after each adhan, per prayer; starts at [PrayerRepo.DEFAULT_IQAMA_MINUTES]. */
object IqamaPrefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("iqama", Context.MODE_PRIVATE)
    fun minutes(ctx: Context, i: Int): Int = sp(ctx).getInt("m$i", PrayerRepo.DEFAULT_IQAMA_MINUTES[i])
    fun setMinutes(ctx: Context, i: Int, v: Int) = sp(ctx).edit().putInt("m$i", v).apply()
    fun isDefault(ctx: Context) = (0..5).all { minutes(ctx, it) == PrayerRepo.DEFAULT_IQAMA_MINUTES[it] }
    fun reset(ctx: Context) = sp(ctx).edit().clear().apply()
}

/**
 * Hijri date using the Umm al-Qura calendar built into Android, moved by the user's [offset] (-2..2
 * days) where the moon is sighted a day earlier or later than Umm al-Qura.
 */
@SuppressLint("SimpleDateFormat")
object Hijri {
    private val locale get() = ULocale((if (L.lang == "in") "id" else L.lang) + "@calendar=islamic-umalqura")

    /** Days added to the Umm al-Qura date; read at start and when changed in the settings. */
    @Volatile
    var offset = 0
        private set

    fun load(ctx: Context) {
        offset = ctx.getSharedPreferences("app", Context.MODE_PRIVATE).getInt("hijri_offset", 0).coerceIn(-2, 2)
    }

    fun setOffset(ctx: Context, days: Int) {
        offset = days.coerceIn(-2, 2)
        ctx.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putInt("hijri_offset", offset).apply()
        WearLink.push(ctx)  // the watch reads the offset too (Ramadan's Isha)
    }

    private fun noonMillis(date: LocalDate, zone: ZoneId, days: Int = offset) =
        date.plusDays(days.toLong()).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    /** [days]: the offset to read it with (the saved one, unless a change is being previewed). */
    fun isRamadan(date: LocalDate, zone: ZoneId, days: Int = offset): Boolean {
        val cal = Calendar.getInstance(locale)
        cal.timeZone = TimeZone.getTimeZone(zone.id)
        cal.timeInMillis = noonMillis(date, zone, days)
        return cal.get(Calendar.MONTH) == 8
    }

    /** Hijri day and month numbers, for seasonal cards. */
    data class Parts(val day: Int, val month: Int, val monthName: String)

    fun parts(date: LocalDate, zone: ZoneId): Parts {
        val cal = Calendar.getInstance(locale)
        cal.timeZone = TimeZone.getTimeZone(zone.id)
        cal.timeInMillis = noonMillis(date, zone)
        val monthName = SimpleDateFormat("MMMM", locale).apply {
            timeZone = TimeZone.getTimeZone(zone.id)
        }.format(Date(noonMillis(date, zone)))
        return Parts(cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1, monthName)
    }

    /** Hijri month and day of many dates in a row: one calendar for all of them. */
    fun monthDays(zone: ZoneId): (LocalDate) -> Pair<Int, Int> {
        val cal = Calendar.getInstance(locale)
        cal.timeZone = TimeZone.getTimeZone(zone.id)
        return { date ->
            cal.timeInMillis = noonMillis(date, zone)
            (cal.get(Calendar.MONTH) + 1) to cal.get(Calendar.DAY_OF_MONTH)
        }
    }

    /** [withYear] false gives the short form used on small widgets, e.g. "13 جمادى الأولى". */
    fun format(date: LocalDate, zone: ZoneId, withYear: Boolean = true): String {
        // The month's number follows its name, e.g. "14 جمادى الأولى (5) 1448 هـ".
        val fmt = SimpleDateFormat(if (withYear) "d MMMM (M) y" else "d MMMM (M)", locale)
        fmt.timeZone = TimeZone.getTimeZone(zone.id)
        val text = fmt.format(Date(noonMillis(date, zone)))
        return if (withYear) t("{0} هـ", text) else text
    }

    /** The Hijri year alone, in the chosen digits, e.g. "1448". */
    fun year(date: LocalDate, zone: ZoneId): String {
        val cal = Calendar.getInstance(locale)
        cal.timeZone = TimeZone.getTimeZone(zone.id)
        cal.timeInMillis = noonMillis(date, zone)
        return L.digits(cal.get(Calendar.YEAR).toString())
    }

    data class MonthPosition(val day: Int, val monthName: String, val length: Int)

    /** Calendar details used by the month-strip widget. */
    fun monthPosition(date: LocalDate, zone: ZoneId): MonthPosition {
        val cal = Calendar.getInstance(locale)
        cal.timeZone = TimeZone.getTimeZone(zone.id)
        cal.timeInMillis = noonMillis(date, zone)
        val monthName = SimpleDateFormat("MMMM", locale).apply {
            timeZone = TimeZone.getTimeZone(zone.id)
        }.format(Date(noonMillis(date, zone)))
        return MonthPosition(cal.get(Calendar.DAY_OF_MONTH), monthName, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
    }

    /** e.g. "الجمعة · 2 جمادى الأولى 1448 هـ" */
    fun header(date: LocalDate, zone: ZoneId): String = "${PrayerRepo.dayName(date)} · ${format(date, zone)}"
}
