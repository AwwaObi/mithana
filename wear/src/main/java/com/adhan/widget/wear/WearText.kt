package com.adhan.widget.wear

import android.content.Context
import android.icu.text.SimpleDateFormat
import android.icu.util.TimeZone
import android.icu.util.ULocale
import com.adhan.widget.PrayerCalculator
import com.adhan.widget.WatchFace
import com.adhan.widget.WatchPlan
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** Text shared by the screens, the tile, the complications and the alert. */
object WearText {
    /** The prayer's name; Dhuhr is «الجمعة» on Fridays, as on the phone. */
    fun name(ctx: Context, i: Int, date: LocalDate): String =
        if (i == PrayerCalculator.DHUHR && date.dayOfWeek == DayOfWeek.FRIDAY) ctx.getString(R.string.jumuah)
        else ctx.getString(PRAYER_NAMES[i])

    /** «4:54» and its «ص/م» (AM/PM in other languages, null in 24-hour mode), in the phone's digits. */
    fun time(ctx: Context, ms: Long, zone: ZoneId): Pair<String, String?> {
        val h24 = WearSettings.use24h(ctx)
        val locale = ctx.resources.configuration.locales[0]
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        val number = t.format(DateTimeFormatter.ofPattern(if (h24) "H:mm" else "h:mm", Locale.ROOT))
        val suffix = when {
            h24 -> null
            locale.language == "ar" -> if (t.hour < 12) "ص" else "م"
            else -> t.format(DateTimeFormatter.ofPattern("a", locale))
        }
        return digits(ctx, number) to suffix
    }

    fun timeLine(ctx: Context, ms: Long, zone: ZoneId): String = time(ctx, ms, zone).let { (n, s) -> if (s == null) n else "$n $s" }

    /** What a wait is for: «الظهر», or «إقامة الظهر». */
    fun spanName(ctx: Context, s: WatchFace.Span): String =
        name(ctx, s.prayer, s.date).let { if (s.iqama) ctx.getString(R.string.iqama_of, it) else it }

    /** «0:35» left until [at], the minute under way counted whole. */
    fun left(ctx: Context, at: Long, now: Long): String {
        val minutes = ((at - now + 59_999L) / 60_000L).coerceAtLeast(0L)
        return digits(ctx, "%d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60))
    }

    fun today(ctx: Context, now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(WearSettings.zone(ctx)).toLocalDate()

    /** The Umm al-Qura date with the phone's days added, in the calendar's own [pattern] letters. */
    fun hijri(ctx: Context, date: LocalDate, pattern: String): String {
        val language = ctx.resources.configuration.locales[0].language
        val format = SimpleDateFormat(pattern, ULocale("$language@calendar=islamic-umalqura;numbers=latn"))
        format.timeZone = TimeZone.GMT_ZONE
        val noon = date.plusDays(WearSettings.hijriOffset(ctx).toLong()).toEpochDay() * 86_400_000L + 43_200_000L
        return digits(ctx, format.format(Date(noon)))
    }

    /** The month in the few letters a watch face has room for. */
    fun hijriMonthShort(ctx: Context, date: LocalDate): String {
        if (ctx.resources.configuration.locales[0].language != "ar") return hijri(ctx, date, "MMM")
        val number = hijri(ctx, date, "M").map { Character.digit(it, 10) }.fold(0) { n, d -> n * 10 + d }
        return digits(ctx, HIJRI_SHORT[number - 1])
    }

    private val HIJRI_SHORT = listOf("محرم", "صفر", "ربيع 1", "ربيع 2", "جمادى 1", "جمادى 2", "رجب", "شعبان", "رمضان", "شوال", "القعدة", "الحجة")

    fun gregorian(ctx: Context, date: LocalDate, pattern: String): String =
        digits(ctx, date.format(DateTimeFormatter.ofPattern(pattern, ctx.resources.configuration.locales[0])))

    /** «10 دقائق» */
    fun minutes(ctx: Context, m: Int): String = ctx.resources.getQuantityString(R.plurals.minutes, m, digits(ctx, "$m"))

    fun nudgeName(ctx: Context, kind: Int): String = ctx.getString(
        when (kind) {
            WatchPlan.MORNING -> R.string.morning_adhkar
            WatchPlan.EVENING -> R.string.evening_adhkar
            WatchPlan.DUHA -> R.string.duha
            WatchPlan.WITR -> R.string.witr
            WatchPlan.LAST_THIRD -> R.string.last_third
            WatchPlan.KAHF -> R.string.kahf
            else -> R.string.friday_hour
        },
    )

    /** An alert's title; a reminder says the minutes really left at [now]. */
    fun alertTitle(ctx: Context, e: WatchPlan.Event, now: Long): String = when (e.type) {
        WatchPlan.Type.ADHAN ->
            if (e.id == PrayerCalculator.SUNRISE) ctx.getString(R.string.sunrise_title)
            else ctx.getString(R.string.adhan_title, name(ctx, e.id, e.date))
        WatchPlan.Type.REMINDER -> {
            val left = ((e.prayerAt - now + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
            ctx.getString(R.string.reminder_title, minutes(ctx, left), name(ctx, e.id, e.date))
        }
        WatchPlan.Type.IQAMA -> ctx.getString(R.string.iqama_title, name(ctx, e.id, e.date))
        WatchPlan.Type.NUDGE -> nudgeName(ctx, e.id)
    }

    /** The line under it; null = the time. */
    fun alertText(ctx: Context, e: WatchPlan.Event): String? = if (e.type != WatchPlan.Type.NUDGE) null else when (e.id) {
        WatchPlan.DUHA -> ctx.getString(R.string.duha_text)
        WatchPlan.WITR -> ctx.getString(R.string.witr_text)
        WatchPlan.LAST_THIRD -> ctx.getString(R.string.last_third_text)
        WatchPlan.KAHF -> ctx.getString(R.string.kahf_text)
        WatchPlan.FRIDAY_HOUR -> ctx.getString(R.string.friday_hour_text)
        else -> null
    }

    /** [s] with Arabic-Indic digits when that is the phone's choice. */
    fun digits(ctx: Context, s: String): String {
        if (!WearSettings.arabicDigits(ctx)) return s
        return buildString { for (c in s) append(if (c in '0'..'9') '٠' + (c - '0') else c) }
    }
}
