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

    /** Times for any place (the travel widget uses this for the second city). */
    fun timesFor(ctx: Context, date: LocalDate, loc: LocationInfo): LongArray =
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
        val t = timesFor(ctx, date)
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

/** The iqama delay after each adhan, per prayer; starts at [PrayerRepo.DEFAULT_IQAMA_MINUTES]. */
object IqamaPrefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("iqama", Context.MODE_PRIVATE)
    fun minutes(ctx: Context, i: Int): Int = sp(ctx).getInt("m$i", PrayerRepo.DEFAULT_IQAMA_MINUTES[i])
    fun setMinutes(ctx: Context, i: Int, v: Int) = sp(ctx).edit().putInt("m$i", v).apply()
    fun isEstimated(ctx: Context, i: Int) = !sp(ctx).contains("m$i")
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

    private fun noonMillis(date: LocalDate, zone: ZoneId) =
        date.plusDays(offset.toLong()).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    fun isRamadan(date: LocalDate, zone: ZoneId): Boolean {
        val cal = Calendar.getInstance(locale)
        cal.timeZone = TimeZone.getTimeZone(zone.id)
        cal.timeInMillis = noonMillis(date, zone)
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
