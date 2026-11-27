package com.adhan.widget.wear

import android.content.Context
import com.adhan.widget.PrayerCalculator
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Text shared by the screens, the tile, the complication and the alert. */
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

    /** [s] with Arabic-Indic digits when that is the phone's choice. */
    fun digits(ctx: Context, s: String): String {
        if (!WearSettings.arabicDigits(ctx)) return s
        return buildString { for (c in s) append(if (c in '0'..'9') '٠' + (c - '0') else c) }
    }
}
