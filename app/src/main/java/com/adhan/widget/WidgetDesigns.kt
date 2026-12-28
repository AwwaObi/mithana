package com.adhan.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import com.adhan.widget.WidgetRenderer.RamadanPhase
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.min

/*
 * The designs with a layout of their own (Ramadan, Friday, the qibla, the week…), each built whole here.
 */

private val HIJRI_DAY_IDS = intArrayOf(
    R.id.hijri_day_0, R.id.hijri_day_1, R.id.hijri_day_2, R.id.hijri_day_3,
    R.id.hijri_day_4, R.id.hijri_day_5, R.id.hijri_day_6, R.id.hijri_day_7,
    R.id.hijri_day_8, R.id.hijri_day_9, R.id.hijri_day_10, R.id.hijri_day_11,
    R.id.hijri_day_12, R.id.hijri_day_13,
)

/** How far [now] is from [start] to [end], out of 1000. */
private fun WidgetRenderer.fraction(now: Long, start: Long, end: Long): Int =
    (((now - start).toDouble() / (end - start).coerceAtLeast(1)) * 1000).toInt().coerceIn(0, 1000)

internal fun WidgetRenderer.buildRamadan(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_ramadan_wide)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp, minH = 130)
    columnRule(rv, R.id.ramadan_rule, style)
    val loc = AppPrefs.location(ctx)
    val today = LocalDate.now(loc.zoneId)
    val now = System.currentTimeMillis()
    val times = PrayerRepo.timesFor(ctx, today)
    val open = homeTap(ctx, style)
    val fajr = times[PrayerCalculator.FAJR]
    val maghrib = times[PrayerCalculator.MAGHRIB]
    // Three parts of the day, each on its own: before Fajr (today's fast not begun), the fast,
    // and after Maghrib (tomorrow's fast ahead, so the last evening of Sha'ban counts too).
    val phase = ramadanPhase(now, fajr, maghrib)
    val ramadan = if (phase == RamadanPhase.EVENING) Hijri.isRamadan(today.plusDays(1), loc.zoneId)
        else Hijri.isRamadan(today, loc.zoneId)
    var target = maghrib
    var label = t("باقي للإفطار")
    var suhoor = fajr
    var iftar = maghrib
    var progress = 0
    if (ramadan) {
        when (phase) {
            RamadanPhase.BEFORE_FAJR -> {
                val lastMaghrib = PrayerRepo.timesFor(ctx, today.minusDays(1))[PrayerCalculator.MAGHRIB]
                target = fajr
                label = t("باقي للسحور")
                progress = fraction(now, lastMaghrib, fajr)
            }
            RamadanPhase.FASTING -> progress = fraction(now, fajr, maghrib)
            RamadanPhase.EVENING -> {
                val tomorrow = PrayerRepo.timesFor(ctx, today.plusDays(1))
                target = tomorrow[PrayerCalculator.FAJR]
                suhoor = target
                iftar = tomorrow[PrayerCalculator.MAGHRIB]
                label = t("باقي للسحور")
                progress = fraction(now, maghrib, target)
            }
        }
    } else {
        val next = PrayerRepo.next(ctx)
        target = next.millis
        label = t("الصلاة القادمة")
        progress = 0
    }
    if (target <= now) target = now + 1000
    rv.setChronometer(R.id.ramadan_countdown, SystemClock.elapsedRealtime() + (target - now), null, true)
    rv.setChronometerCountDown(R.id.ramadan_countdown, true)
    rv.setTextViewText(R.id.ramadan_city, cityText(ctx, style))
    rv.setTextViewText(R.id.ramadan_title, t("رمضان"))
    rv.setTextViewText(R.id.ramadan_sub, if (ramadan) t("السحور والإفطار") else t("ليس اليوم من رمضان"))
    rv.setTextViewText(R.id.ramadan_suhoor, convertDigits(PrayerRepo.formatTime(ctx, suhoor, style.showAmPm), style.digits))
    rv.setTextViewText(R.id.ramadan_iftar, convertDigits(PrayerRepo.formatTime(ctx, iftar, style.showAmPm), style.digits))
    rv.setTextViewText(R.id.ramadan_label, label)
    rv.setTextViewText(R.id.ramadan_suhoor_label, t("السحور"))
    rv.setTextViewText(R.id.ramadan_iftar_label, t("الإفطار"))
    rv.setTextViewText(R.id.ramadan_hint, convertDigits(Hijri.format(today, loc.zoneId, withYear = false), style.digits))
    rv.setTextColor(R.id.ramadan_title, style.textColor)
    rv.setInt(R.id.ramadan_moon, "setColorFilter", style.accentColor)
    rv.setTextColor(R.id.ramadan_city, style.textColor)
    rv.setTextColor(R.id.ramadan_sub, style.textColor)
    rv.setTextColor(R.id.ramadan_label, style.textColor)
    rv.setTextColor(R.id.ramadan_countdown, style.numbersColor())
    rv.setTextColor(R.id.ramadan_suhoor, style.accentColor)
    rv.setTextColor(R.id.ramadan_iftar, style.accentColor)
    rv.setTextColor(R.id.ramadan_hint, style.textColor)
    bar(rv, R.id.ramadan_progress, progress, style)
    rv.setTextColor(R.id.ramadan_suhoor_label, style.textColor)
    rv.setTextColor(R.id.ramadan_iftar_label, style.textColor)
    rv.setViewVisibility(R.id.ramadan_city, if (cityText(ctx, style).isNotEmpty()) View.VISIBLE else View.GONE)
    rv.setViewVisibility(R.id.ramadan_hint, if (style.showHijri) View.VISIBLE else View.GONE)
    rv.setOnClickPendingIntent(android.R.id.background, open)
    return rv
}

internal fun WidgetRenderer.buildFriday(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_friday)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    val loc = AppPrefs.location(ctx)
    val today = LocalDate.now(loc.zoneId)
    val now = System.currentTimeMillis()
    var days = (5 - today.dayOfWeek.value + 7) % 7
    var targetDate = today.plusDays(days.toLong())
    var targetTimes = PrayerRepo.timesFor(ctx, targetDate)
    if (days == 0 && now >= targetTimes[PrayerCalculator.DHUHR]) {
        targetDate = today.plusDays(7)
        targetTimes = PrayerRepo.timesFor(ctx, targetDate)
        days = 7
    }
    val dhuhr = targetTimes[PrayerCalculator.DHUHR]
    val target = if (dhuhr <= now) now + 1000 else dhuhr
    val open = homeTap(ctx, style)
    rv.setChronometer(R.id.friday_countdown, SystemClock.elapsedRealtime() + (target - now), null, true)
    rv.setChronometerCountDown(R.id.friday_countdown, true)
    // Two matching columns: a small label, a large value, a small line in each.
    val live = target - now <= 24 * 3_600_000L
    val fridayTitle = if (days == 0) t("الجمعة") else t("الجمعة القادمة")
    rv.setTextViewText(R.id.friday_title, fridayTitle + weatherSuffix(ctx, style))
    rv.setTextViewText(R.id.friday_date, convertDigits(Hijri.format(targetDate, loc.zoneId, withYear = false), style.digits))
    rv.setViewVisibility(R.id.friday_date, if (style.showHijri) View.VISIBLE else View.GONE)
    rv.setTextViewText(R.id.friday_label, t("باقي للجمعة"))
    rv.setTextViewText(
        R.id.friday_days,
        convertDigits(
            when (days) {
                1 -> t("غدًا")
                2 -> t("يومان")
                else -> t("{0} أيام", days)
            },
            style.digits,
        ),
    )
    rv.setTextViewText(
        R.id.friday_time,
        t("الخطبة {0}", convertDigits(PrayerRepo.formatTime(ctx, dhuhr, style.showAmPm), style.digits)),
    )
    // «سنن الجمعة»: a button to the sunan page (below).
    val arrow = if (L.direction == View.LAYOUT_DIRECTION_RTL) "  ‹" else "  ›"
    rv.setTextViewText(R.id.friday_hint, t("سنن الجمعة") + arrow)
    rv.setTextColor(R.id.friday_title, style.textColor)
    rv.setTextColor(R.id.friday_date, style.textColor)
    rv.setTextColor(R.id.friday_label, style.textColor)
    rv.setTextColor(R.id.friday_days, style.accentColor)
    rv.setTextColor(R.id.friday_countdown, style.accentColor)
    rv.setTextColor(R.id.friday_time, style.numbersColor())
    rv.setInt(R.id.friday_rule, "setBackgroundColor", ColorUtils.setAlphaComponent(style.textColor, 0x40))
    // The last day: the live countdown in the days' place.
    rv.setViewVisibility(R.id.friday_countdown, if (live) View.VISIBLE else View.GONE)
    rv.setViewVisibility(R.id.friday_days, if (live) View.GONE else View.VISIBLE)
    // Back first: a home screen may reuse the views of a smaller drawing that hid them.
    rv.setViewVisibility(R.id.friday_hint_tap, View.VISIBLE)
    rv.setViewVisibility(R.id.friday_time, View.VISIBLE)
    // Laid out once as the home screen will; each change below is made to that copy too, so it
    // is only measured again, never inflated again.
    runCatching {
        val root = WidgetText.layOut(ctx, rv, wDp, hDp, style) as android.view.ViewGroup
        // The weather goes from the title when the two don't fit its half of the width.
        val title = root.findViewById<android.widget.TextView>(R.id.friday_title)
        val layout = title?.layout
        if (weatherSuffix(ctx, style).isNotEmpty() && layout != null && (layout.lineCount > 1 || layout.getEllipsisCount(0) > 0)) {
            rv.setTextViewText(R.id.friday_title, fridayTitle)
            title.text = fridayTitle
        }
        // A line that doesn't fit the height goes (the small lines first), never the large values.
        for (id in listOf(R.id.friday_hint_tap, R.id.friday_time)) {
            if (contentFits(root)) break
            rv.setViewVisibility(id, View.GONE)
            root.findViewById<View>(id)?.visibility = View.GONE
        }
    }
    rv.setOnClickPendingIntent(android.R.id.background, open)
    // The button opens the sunan page, whatever the widget-tap setting, and looks it: a small
    // tile of the widget's corner shape, its text in the action colour, an arrow onward.
    rv.setInt(R.id.friday_hint, "setBackgroundResource", style.chipBg())
    // A background may bring padding of its own (the cut tile's nine-patch): the button's
    // inner spacing set again, the same with cut and rounded corners.
    val density = ctx.resources.displayMetrics.density
    fun px(dp: Int) = (dp * density).toInt()
    rv.setViewPadding(R.id.friday_hint, px(10), px(3), px(10), px(3))
    rv.setTextColor(R.id.friday_hint, style.numbersColor())
    // On the larger area round it, so it is easy to hit.
    rv.setOnClickPendingIntent(
        R.id.friday_hint_tap,
        PendingIntent.getActivity(
            // Its own request code: the daily-sunnah widget's (7) opens the page at the top.
            ctx, 9,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_SUNAN)
                .putExtra(MainActivity.EXTRA_SUNAN_GROUP, SunnahGuide.FRIDAY_GROUP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ),
    )
    return rv
}

/** Whether the content of [root] (laid out by [WidgetText.layOut]) fits its height, its background aside. */
private fun WidgetRenderer.contentFits(root: android.view.ViewGroup): Boolean = runCatching {
    (0 until root.childCount).map { root.getChildAt(it) }
        .filter { it !is android.widget.ImageView && it.visibility != View.GONE }
        .all { c ->
            c.measure(
                View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            c.measuredHeight <= root.height
        }
}.getOrDefault(true)

internal fun WidgetRenderer.buildQibla(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_qibla)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    val loc = AppPrefs.location(ctx)
    val bearing = QiblaFragment.bearingTo(loc.lat, loc.lng, QiblaFragment.KAABA_LAT, QiblaFragment.KAABA_LNG)
    val km = QiblaFragment.distanceKm(loc.lat, loc.lng, QiblaFragment.KAABA_LAT, QiblaFragment.KAABA_LNG)
    val next = PrayerRepo.next(ctx)
    val open = homeTap(ctx, style)
    rv.setTextViewText(R.id.qibla_bearing, "\u2066${convertDigits(Math.round(bearing).toString(), style.digits)}°\u2069")
    rv.setTextViewText(R.id.qibla_city, cityText(ctx, style))
    rv.setViewVisibility(R.id.qibla_city, if (cityText(ctx, style).isEmpty()) View.GONE else View.VISIBLE)
    rv.setTextViewText(R.id.qibla_distance, t("{0} كم إلى مكة", convertDigits(grouped(Math.round(km).toInt()), style.digits)))
    rv.setTextViewText(
        R.id.qibla_next,
        "${PrayerRepo.name(next.index, next.date)} ${convertDigits(PrayerRepo.formatTime(ctx, next.millis, style.showAmPm), style.digits)}",
    )
    rv.setTextColor(R.id.qibla_bearing, style.accentColor)
    rv.setTextColor(R.id.qibla_city, style.textColor)
    rv.setTextColor(R.id.qibla_distance, style.textColor)
    rv.setTextColor(R.id.qibla_next, style.textColor)
    rv.setViewVisibility(R.id.qibla_next, View.VISIBLE)
    rv.setInt(R.id.qibla_icon, "setColorFilter", style.accentColor)
    rv.setOnClickPendingIntent(android.R.id.background, open)
    return rv
}

internal fun WidgetRenderer.buildAyah(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_ayah)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp)
    val loc = AppPrefs.location(ctx)
    val entry = AyahOfDay.at(ctx, LocalDate.now(loc.zoneId), textOffset(ctx, style))
    val open = homeTap(ctx, style)
    rv.setTextViewText(R.id.ayah_label, t("آية اليوم") + weatherSuffix(ctx, style))
    rv.setTextViewText(R.id.ayah_text, entry?.text ?: t("افتح التطبيق لتحميل آية اليوم"))
    rv.setTextViewText(
        R.id.ayah_ref,
        entry?.let { "${it.sura} · ${convertDigits(it.ayah.toString(), style.digits)}" }.orEmpty(),
    )
    rv.setTextColor(R.id.ayah_label, style.accentColor)
    rv.setTextColor(R.id.ayah_text, style.textColor)
    rv.setTextColor(R.id.ayah_ref, style.textColor)
    rv.setOnClickPendingIntent(android.R.id.background, open)
    nextTextTap(ctx, style, rv, R.id.ayah_text)
    return rv
}

internal fun WidgetRenderer.buildWeek(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_week)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    val loc = AppPrefs.location(ctx)
    val today = LocalDate.now(loc.zoneId)
    val open = homeTap(ctx, style)
    val dayIds = intArrayOf(
        R.id.week_d0, R.id.week_d1, R.id.week_d2, R.id.week_d3,
        R.id.week_d4, R.id.week_d5, R.id.week_d6,
    )
    val fajrIds = intArrayOf(
        R.id.week_f0, R.id.week_f1, R.id.week_f2, R.id.week_f3,
        R.id.week_f4, R.id.week_f5, R.id.week_f6,
    )
    val maghribIds = intArrayOf(
        R.id.week_m0, R.id.week_m1, R.id.week_m2, R.id.week_m3,
        R.id.week_m4, R.id.week_m5, R.id.week_m6,
    )
    rv.setTextViewText(R.id.week_title, t("هذا الأسبوع") + weatherSuffix(ctx, style))
    rv.setTextColor(R.id.week_title, style.accentColor)
    rv.setTextViewText(R.id.week_h0, t("الأيام"))
    rv.setTextViewText(R.id.week_h1, t("الفجر"))
    rv.setTextViewText(R.id.week_h2, t("المغرب"))
    listOf(R.id.week_h0, R.id.week_h1, R.id.week_h2).forEach {
        rv.setTextColor(it, style.textColor)
    }
    for (i in 0..6) {
        val date = today.plusDays(i.toLong())
        val times = PrayerRepo.timesFor(ctx, date)
        val isToday = i == 0
        val isFriday = date.dayOfWeek == java.time.DayOfWeek.FRIDAY
        rv.setTextViewText(dayIds[i], PrayerRepo.dayName(date))
        rv.setTextViewText(fajrIds[i], convertDigits(PrayerRepo.formatTime(ctx, times[PrayerCalculator.FAJR], style.showAmPm), style.digits))
        rv.setTextViewText(maghribIds[i], convertDigits(PrayerRepo.formatTime(ctx, times[PrayerCalculator.MAGHRIB], style.showAmPm), style.digits))
        val color = when {
            isToday -> style.accentColor
            isFriday -> style.accentColor
            else -> style.textColor
        }
        rv.setTextColor(dayIds[i], color)
        rv.setTextColor(fajrIds[i], if (isToday || isFriday) color else style.numbersColor())
        rv.setTextColor(maghribIds[i], if (isToday || isFriday) color else style.numbersColor())
    }
    rv.setOnClickPendingIntent(android.R.id.background, open)
    return rv
}

internal fun WidgetRenderer.buildDayProgress(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_day_progress_wide)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    columnRule(rv, R.id.day_rule, style)
    val now = System.currentTimeMillis()
    val next = PrayerRepo.next(ctx)
    val start = PrayerRepo.previousMillis(ctx, next)
    val target = next.millis
    val progress = (((now - start).toDouble() / (target - start).coerceAtLeast(1)) * 1000).toInt().coerceIn(0, 1000)
    val open = homeTap(ctx, style)
    rv.setTextViewText(R.id.day_label, t("باقي على {0}", PrayerRepo.name(next.index, next.date)))
    rv.setTextViewText(R.id.day_next, PrayerRepo.name(next.index, next.date))
    rv.setTextViewText(R.id.day_time, convertDigits(PrayerRepo.formatTime(ctx, target, style.showAmPm), style.digits))
    rv.setTextViewText(R.id.day_city, cityText(ctx, style))
    rv.setViewVisibility(R.id.day_city, if (cityText(ctx, style).isEmpty()) View.GONE else View.VISIBLE)
    rv.setTextColor(R.id.day_label, style.textColor)
    rv.setTextColor(R.id.day_next, style.textColor)
    rv.setTextColor(R.id.day_time, style.accentColor)
    rv.setTextColor(R.id.day_countdown, style.numbersColor())
    rv.setTextColor(R.id.day_city, style.textColor)
    rv.setChronometer(R.id.day_countdown, SystemClock.elapsedRealtime() + (target - now), null, true)
    rv.setChronometerCountDown(R.id.day_countdown, true)
    bar(rv, R.id.day_progress, progress, style)
    rv.setOnClickPendingIntent(android.R.id.background, open)
    return rv
}

internal fun WidgetRenderer.buildSeason(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_season)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp)
    val loc = AppPrefs.location(ctx)
    val today = LocalDate.now(loc.zoneId)
    val now = System.currentTimeMillis()
    val times = PrayerRepo.timesFor(ctx, today)
    val parts = Hijri.parts(today, loc.zoneId)
    var title = t("دعاء اليوم")
    var sub = t("دعاء قصير")
    var body = t("اللهم أعني على ذكرك وشكرك وحسن عبادتك")
    // null: the Hijri date, turned off.
    var hint = if (style.showHijri) Hijri.format(today, loc.zoneId, withYear = false) else null
    val eid = (parts.month == 10 && parts.day == 1) || (parts.month == 12 && parts.day == 10)
    val laylat = inLastTen(now, times[PrayerCalculator.MAGHRIB], today, loc.zoneId)
    // The night around now (the Maghrib and Fajr either side of it); none in the daytime.
    val night = when {
        now < times[PrayerCalculator.FAJR] ->
            PrayerRepo.timesFor(ctx, today.minusDays(1))[PrayerCalculator.MAGHRIB] to times[PrayerCalculator.FAJR]
        now >= times[PrayerCalculator.MAGHRIB] ->
            times[PrayerCalculator.MAGHRIB] to PrayerRepo.timesFor(ctx, today.plusDays(1))[PrayerCalculator.FAJR]
        else -> null
    }
    val inLastThird = night != null && inLastThird(now, night.first, night.second)
    val fast = fastNote(ctx, loc, today)
    val golden = now in (times[PrayerCalculator.MAGHRIB] - 3_600_000) until times[PrayerCalculator.MAGHRIB]
    when {
        eid -> {
            title = t("عيد مبارك")
            sub = t("تقبل الله منا ومنكم")
            body = t("الله أكبر الله أكبر، لا إله إلا الله، والله أكبر الله أكبر، ولله الحمد")
            hint = t("كل عام وأنتم بخير")
        }
        laylat -> {
            title = t("ليلة القدر")
            sub = t("العشر الأواخر")
            body = t("اللهم إنك عفو تحب العفو فاعف عنا")
            hint = t("اللهم بلغنا ليلة القدر")
        }
        inLastThird -> {
            title = t("الثلث الأخير")
            sub = t("وقت الدعاء والاستغفار")
            body = t("اللهم أنت ربي لا إله إلا أنت، خلقتني وأنا عبدك")
            hint = t("ينتهي بالفجر")
        }
        golden -> {
            title = t("الساعة الذهبية")
            sub = t("قبل المغرب")
            body = t("دعاء قبل المغرب: اللهم إني أسألك من فضلك ورحمتك")
            hint = convertDigits(PrayerRepo.formatTime(ctx, times[PrayerCalculator.MAGHRIB], style.showAmPm), style.digits)
        }
        fast != null -> {
            val evening = fast.first
            title = if (evening) t("صيام غدًا") else t("صيام اليوم")
            sub = fast.second
            body = if (evening) t("تذكّر نيّة الصيام والسحور") else t("تقبّل الله صيامك")
            if (style.showHijri) hint = Hijri.format(if (evening) today.plusDays(1) else today, loc.zoneId, withYear = false)
        }
        now >= times[PrayerCalculator.ISHA] || now < times[PrayerCalculator.FAJR] -> {
            title = t("أذكار النوم")
            sub = t("قبل النوم")
            body = t("آية الكرسي · المعوذات · أذكار النوم")
            hint = t("نومًا هنيئًا")
        }
    }
    rv.setTextViewText(R.id.season_title, title)
    rv.setTextViewText(R.id.season_sub, sub + weatherSuffix(ctx, style))
    // Tapped: the widget adhkar after the season's own text, until the day ends.
    val tapped = textOffset(ctx, style)
    val adhkar = WidgetDhikr.list(ctx)
    if (tapped > 0 && adhkar.isNotEmpty()) {
        body = adhkar[Math.floorMod(today.toEpochDay() + tapped - 1, adhkar.size.toLong()).toInt()].text
    }
    rv.setTextViewText(R.id.season_body, body)
    rv.setViewVisibility(R.id.season_hint, if (hint != null) View.VISIBLE else View.GONE)
    rv.setTextViewText(R.id.season_hint, convertDigits(hint.orEmpty(), style.digits))
    rv.setTextColor(R.id.season_title, style.accentColor)
    rv.setTextColor(R.id.season_sub, style.textColor)
    rv.setTextColor(R.id.season_body, style.textColor)
    rv.setTextColor(R.id.season_hint, style.textColor)
    val open = homeTap(ctx, style)
    rv.setOnClickPendingIntent(android.R.id.background, open)
    nextTextTap(ctx, style, rv, R.id.season_body)
    return rv
}

internal fun WidgetRenderer.buildParents(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_parents)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp)
    rv.setTextViewText(R.id.parents_hint, t("صدقة اليوم · دعوة لهما") + weatherSuffix(ctx, style))
    rv.setTextViewText(R.id.parents_title, ctx.getString(R.string.ui_117))
    rv.setTextColor(R.id.parents_title, style.accentColor)
    rv.setTextColor(R.id.parents_body, style.textColor)
    rv.setTextColor(R.id.parents_hint, style.textColor)
    parentsDua(ctx, textOffset(ctx, style))?.let { rv.setTextViewText(R.id.parents_body, it) }
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    nextTextTap(ctx, style, rv, R.id.parents_body)
    return rv
}

internal fun WidgetRenderer.buildQuranProgress(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_quran_progress)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    val prefs = ctx.getSharedPreferences("quran", Context.MODE_PRIVATE)
    val last = prefs.getInt("lastAyah", -1)
    val total = 6236
    val read = (last + 1).coerceIn(0, total)
    val permille = (read * 1000L / total).toInt()
    val percent = read * 100 / total
    val sura = if (last >= 0) QuranIndex.suraOf(ctx, last)?.name else null
    val today = PrayerRepo.today(ctx)
    val wird = Khatma.today(ctx, today)
    if (wird != null) {
        // A khatma plan: today's pages and what is left of them; the tap opens the Mushaf there.
        val left = Khatma.left(ctx, wird)
        val done = (Khatma.from(ctx) + Khatma.readCount(ctx)).coerceIn(0, Khatma.PAGES)
        rv.setTextViewText(R.id.quran_title, convertDigits(t("ورد اليوم ({0} من {1})", wird.day, wird.days), style.digits) + weatherSuffix(ctx, style))
        rv.setTextViewText(
            R.id.quran_percent,
            if (left == 0) "✓" else "\u2066" + convertDigits("${wird.from + 1}–${wird.to + 1}", style.digits) + "\u2069",
        )
        rv.setTextViewText(
            R.id.quran_sura,
            when {
                left == 0 -> t("تم ورد اليوم · تقبّل الله")
                countsFew(left) -> convertDigits(t("باقي {0} صفحات · اضغط لتكمل", left), style.digits)
                else -> convertDigits(t("باقي {0} صفحة · اضغط لتكمل", left), style.digits)
            },
        )
        bar(rv, R.id.quran_progress, done * 1000 / Khatma.PAGES, style)
    } else {
        rv.setTextViewText(R.id.quran_title, t("الختمة") + weatherSuffix(ctx, style))
        rv.setTextViewText(R.id.quran_percent, convertDigits(t("{0}٪", percent), style.digits))
        rv.setTextViewText(R.id.quran_sura, sura?.let { t("وصلت إلى {0}", it) } ?: t("لم تبدأ بعد"))
        bar(rv, R.id.quran_progress, permille, style)
    }
    rv.setTextColor(R.id.quran_title, style.accentColor)
    rv.setTextColor(R.id.quran_percent, style.numbersColor())
    rv.setTextColor(R.id.quran_sura, style.textColor)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(
            ctx, style,
            page = PendingIntent.getActivity(
                ctx, 8,
                Intent(ctx, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_TAB, if (wird != null) MainActivity.TAB_WIRD else MainActivity.TAB_QURAN),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ),
    )
    return rv
}

internal fun WidgetRenderer.buildDhikrCounter(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_dhikr_counter)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    rv.setTextViewText(R.id.counter_count, convertDigits(style.dhikrCount.toString(), style.digits))
    rv.setTextViewText(R.id.counter_hint, t("اضغط للتسبيح") + weatherSuffix(ctx, style))
    rv.setTextColor(R.id.counter_title, style.accentColor)
    rv.setTextColor(R.id.counter_count, style.numbersColor())
    rv.setTextColor(R.id.counter_hint, style.textColor)
    rv.setViewVisibility(R.id.counter_hint, View.VISIBLE)
    rv.setTextViewText(R.id.counter_title, ctx.getString(R.string.ui_111))
    rv.setTextViewText(R.id.counter_inc, t("+ تسبيح"))
    // The button takes the widget's accent and corner shape (Android 12+, where it can be coloured).
    if (Build.VERSION.SDK_INT >= 31) {
        val accent = style.accentColor or 0xFF000000.toInt()
        rv.setInt(R.id.counter_inc, "setBackgroundResource", if (style.cut) R.drawable.widget_button_cut else R.drawable.widget_pill_bg)
        rv.setColorStateList(R.id.counter_inc, "setBackgroundTintList", android.content.res.ColorStateList.valueOf(accent))
        val (white, black) = 0xFFFFFFFF.toInt() to 0xFF000000.toInt()
        rv.setTextColor(R.id.counter_inc, if (ColorUtils.calculateContrast(white, accent) >= ColorUtils.calculateContrast(black, accent)) white else black)
    }
    val intent = Intent(ctx, PrayerWidgetProvider::class.java)
        .setAction(PrayerWidgetProvider.ACTION_DHIKR_COUNT)
        .putExtra(PrayerWidgetProvider.EXTRA_ID, style.widgetId)
    val pi = PendingIntent.getBroadcast(
        ctx, style.widgetId, intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    rv.setOnClickPendingIntent(R.id.counter_inc, pi)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

internal fun WidgetRenderer.buildPrayerLog(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_prayer_log)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp)
    // After midnight and before Fajr, still the evening's: its Isha is logged on its own day.
    val today = Sunnah.day(ctx)
    val ids = intArrayOf(R.id.plog0, R.id.plog1, R.id.plog2, R.id.plog3, R.id.plog4)
    val indices = intArrayOf(
        PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR,
        PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA,
    )
    rv.setTextViewText(R.id.plog_title, t("سجل الصلوات"))
    rv.setTextColor(R.id.plog_title, style.accentColor)
    rv.setTextViewText(R.id.plog_date, convertDigits(Hijri.format(today, AppPrefs.location(ctx).zoneId, withYear = false), style.digits))
    rv.setTextColor(R.id.plog_date, style.textColor)
    rv.setViewVisibility(R.id.plog_date, if (style.showHijri) View.VISIBLE else View.GONE)
    rv.setTextViewText(R.id.plog_hint, t("اضغط على الصلاة لتسجيلها") + weatherSuffix(ctx, style))
    rv.setTextColor(R.id.plog_hint, style.textColor)
    for (i in indices.indices) {
        val idx = indices[i]
        val checked = PrayerLog.isChecked(ctx, today, idx)
        rv.setTextViewText(ids[i], (if (checked) "✓ " else "") + PrayerRepo.name(idx, today))
        rv.setTextColor(ids[i], if (checked) style.textColor else style.textColor)
        cellTile(rv, ids[i], style, checked, style.chipBg())
        val pi = PendingIntent.getBroadcast(
            ctx, style.widgetId * 10 + i,
            Intent(ctx, PrayerWidgetProvider::class.java)
                .setAction(PrayerWidgetProvider.ACTION_TOGGLE_PRAYER)
                .putExtra(PrayerWidgetProvider.EXTRA_ID, style.widgetId)
                .putExtra(PrayerWidgetProvider.EXTRA_PRAYER, idx),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.setOnClickPendingIntent(ids[i], pi)
    }
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

internal fun WidgetRenderer.buildSunnah(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_sunnah)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    val today = Sunnah.day(ctx)
    val current = Sunnah.current(ctx)
    rv.setTextViewText(R.id.sunnah_title, t("السنن الرواتب"))
    rv.setTextColor(R.id.sunnah_title, style.accentColor)
    rv.setTextViewText(
        R.id.sunnah_count,
        convertDigits(Sunnah.progressText(ctx, today), style.digits),
    )
    rv.setTextColor(R.id.sunnah_count, style.numbersColor())
    rv.setTextViewText(
        R.id.sunnah_now,
        when {
            current == null -> t("صلّيت رواتب اليوم كلها")
            current.now -> t("الآن: {0} · {1}", Sunnah.name(current.item, current.date), Sunnah.detail(current.item))
            else -> t("التالية: {0} · {1}", Sunnah.name(current.item, current.date),
                convertDigits(PrayerRepo.formatTime(ctx, current.startsAt, style.showAmPm), style.digits))
        } + weatherSuffix(ctx, style),
    )
    rv.setTextColor(R.id.sunnah_now, style.textColor)
    val ids = intArrayOf(R.id.sunnah0, R.id.sunnah1, R.id.sunnah2, R.id.sunnah3, R.id.sunnah4, R.id.sunnah5)
    // The rawatib, then the other sunnah of the hour (Duha, before Maghrib, Witr).
    val items = Sunnah.items(today) + Sunnah.currentExtra(ctx)
    // Narrow tiles (six across a 4-cell widget): the prayer on one line, the count under it,
    // instead of the count wrapping alone in some tiles.
    val shown = items.size.coerceAtMost(ids.size).coerceAtLeast(1)
    val twoLines = (wDp - 24f) / shown < 64f
    for (i in ids.indices) {
        val item = items.getOrNull(i)
        if (item == null) {
            rv.setViewVisibility(ids[i], View.GONE)
            continue
        }
        val done = Sunnah.isDone(ctx, today, item)
        val due = current?.now == true && current.item === item
        rv.setViewVisibility(ids[i], View.VISIBLE)
        rv.setTextViewText(ids[i], (if (done) "✓ " else "") + convertDigits(Sunnah.short(item, today, twoLines), style.digits))
        // A long name («بعد المغرب») can itself take two lines in a narrow tile: room for the count under it.
        rv.setInt(ids[i], "setMaxLines", if (twoLines) 3 else 2)
        rv.setTextColor(ids[i], if (due) style.accentColor else style.textColor)
        cellTile(rv, ids[i], style, done, style.chipBg())
        rv.setOnClickPendingIntent(
            ids[i],
            PendingIntent.getBroadcast(
                ctx, style.widgetId * 10 + i,
                Intent(ctx, PrayerWidgetProvider::class.java)
                    .setAction(PrayerWidgetProvider.ACTION_TOGGLE_SUNNAH)
                    .putExtra(PrayerWidgetProvider.EXTRA_ID, style.widgetId)
                    .putExtra(PrayerWidgetProvider.EXTRA_PRAYER, item.key),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
    }
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

internal fun WidgetRenderer.buildDailySunnah(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_daily_sunnah)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp)
    val s = runCatching { SunnahGuide.ofDay(ctx, PrayerRepo.today(ctx), textOffset(ctx, style)) }.getOrNull()
    rv.setTextViewText(R.id.daily_label, t("من هدي النبي ﷺ") + weatherSuffix(ctx, style))
    rv.setTextViewText(R.id.daily_title, s?.let { t(it.title) }.orEmpty())
    rv.setTextViewText(R.id.daily_text, s?.hadith?.text.orEmpty())
    rv.setTextViewText(
        R.id.daily_ref,
        s?.let { convertDigits(Hadiths.narratorLine(it.hadith) + " · " + Hadiths.reference(it.hadith), style.digits) }.orEmpty(),
    )
    rv.setTextColor(R.id.daily_label, style.accentColor)
    rv.setTextColor(R.id.daily_title, style.textColor)
    rv.setTextColor(R.id.daily_text, style.textColor)
    rv.setTextColor(R.id.daily_ref, style.textColor)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(
            ctx, style,
            page = PendingIntent.getActivity(
                // -7: no other activity PendingIntent uses it (7 is the Quran player's session activity).
                ctx, -7, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_SUNAN),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ),
    )
    nextTextTap(ctx, style, rv, R.id.daily_title, R.id.daily_text, R.id.daily_ref)
    return rv
}

internal fun WidgetRenderer.buildWeekStats(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_week_stats)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    // The days as the prayers are logged: the evening's until Fajr.
    val count = PrayerLog.weekCount(ctx, Sunnah.day(ctx))
    val total = 35
    rv.setTextViewText(R.id.stats_count, "\u2066${convertDigits(count.toString(), style.digits)} / ${convertDigits(total.toString(), style.digits)}\u2069")
    rv.setTextViewText(R.id.stats_hint, t("سجّل صلواتك من ويدجت السجل") + weatherSuffix(ctx, style))
    rv.setTextColor(R.id.stats_title, style.accentColor)
    rv.setTextColor(R.id.stats_count, style.numbersColor())
    rv.setTextColor(R.id.stats_hint, style.textColor)
    rv.setViewVisibility(R.id.stats_hint, View.VISIBLE)
    rv.setTextViewText(R.id.stats_title, t("هذا الأسبوع"))
    bar(rv, R.id.stats_progress, (count * 1000 / total).coerceIn(0, 1000), style)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

internal fun WidgetRenderer.buildWorld(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_world_wide)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp)
    columnRule(rv, R.id.world_rule0, style)
    columnRule(rv, R.id.world_rule1, style)
    val loc = AppPrefs.location(ctx)
    // The same rule as the prayer times: the app's 24-hour choice first, then ص/م if asked.
    val now = System.currentTimeMillis()
    fun clock(zone: java.time.ZoneId): String =
        convertDigits(PrayerRepo.formatTime(ctx, now, zone, style.showAmPm), style.digits)
    rv.setTextViewText(R.id.world_title, t("الساعة العالمية") + weatherSuffix(ctx, style))
    val (first, second) = worldCities(ctx, style)
    rv.setTextViewText(R.id.world_makkah_label, first.first)
    rv.setTextViewText(R.id.world_makkah, clock(first.second))
    rv.setTextViewText(R.id.world_madinah_label, second.first)
    rv.setTextViewText(R.id.world_madinah, clock(second.second))
    // Its clock still says whose it is.
    rv.setTextViewText(R.id.world_local_label, if (style.showCity) loc.name else t("مدينتك"))
    rv.setTextViewText(R.id.world_local, clock(loc.zoneId))
    rv.setTextColor(R.id.world_title, style.accentColor)
    rv.setTextColor(R.id.world_makkah_label, style.textColor)
    rv.setTextColor(R.id.world_madinah_label, style.textColor)
    rv.setTextColor(R.id.world_local_label, style.textColor)
    rv.setTextColor(R.id.world_makkah, style.numbersColor())
    rv.setTextColor(R.id.world_madinah, style.numbersColor())
    rv.setTextColor(R.id.world_local, style.accentColor)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

internal fun WidgetRenderer.buildTravel(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_travel_wide)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, style, wDp, hDp, minH = 130)
    columnRule(rv, R.id.travel_rule, style)
    val now = System.currentTimeMillis()
    val home = AppPrefs.location(ctx)
    val away = AppPrefs.travel(ctx)
    val nh = PrayerRepo.next(ctx, now, home)
    rv.setTextViewText(R.id.travel_title, t("مدينتان"))
    rv.setTextViewText(R.id.travel_home, home.name)
    rv.setTextViewText(R.id.travel_home_prayer, PrayerRepo.name(nh.index, nh.date))
    rv.setTextViewText(R.id.travel_home_time, convertDigits(PrayerRepo.formatTime(ctx, nh.millis, home.zoneId, style.showAmPm), style.digits))
    if (away == null) {
        rv.setTextViewText(R.id.travel_away, t("أضف مدينة السفر من الإعدادات"))
        rv.setTextViewText(R.id.travel_away_prayer, "")
        rv.setTextViewText(R.id.travel_away_time, "")
        rv.setTextViewText(R.id.travel_hint, t("الإعدادات ← مدينة السفر") + weatherSuffix(ctx, style))
        rv.setOnClickPendingIntent(
            android.R.id.background,
            homeTap(ctx, style),
        )
    } else {
        val na = PrayerRepo.next(ctx, now, away)
        rv.setTextViewText(R.id.travel_away, away.name)
        rv.setTextViewText(R.id.travel_away_prayer, PrayerRepo.name(na.index, na.date))
        rv.setTextViewText(R.id.travel_away_time, convertDigits(PrayerRepo.formatTime(ctx, na.millis, away.zoneId, style.showAmPm), style.digits))
        rv.setTextViewText(R.id.travel_hint, t("اضغط للتبديل بين المدينتين") + weatherSuffix(ctx, style))
        val pi = PendingIntent.getBroadcast(
            ctx, style.widgetId * 100 + 3,
            Intent(ctx, PrayerWidgetProvider::class.java)
                .setAction(PrayerWidgetProvider.ACTION_SWAP_TRAVEL)
                .putExtra(PrayerWidgetProvider.EXTRA_ID, style.widgetId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.setOnClickPendingIntent(android.R.id.background, pi)
    }
    rv.setTextColor(R.id.travel_title, style.accentColor)
    rv.setTextColor(R.id.travel_home, style.textColor)
    rv.setTextColor(R.id.travel_away, style.textColor)
    rv.setTextColor(R.id.travel_home_prayer, style.textColor)
    rv.setTextColor(R.id.travel_away_prayer, style.textColor)
    rv.setTextColor(R.id.travel_home_time, style.numbersColor())
    rv.setTextColor(R.id.travel_away_time, style.numbersColor())
    rv.setTextColor(R.id.travel_hint, style.textColor)
    rv.setViewVisibility(R.id.travel_hint, View.VISIBLE)
    return rv
}

internal fun WidgetRenderer.buildWeather(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val report = WeatherRepo.cached(ctx)
    // A plain style's old blue, never picked by the user in this design: the app's teal instead.
    val wstyle = if (style.accentColor != WidgetStyle.OLD_BLUE) style
        else style.copy(accentColor = (if (ColorUtils.calculateLuminance(style.textColor) < 0.4) Presets.MITHANA_LIGHT else Presets.MITHANA_DARK).accentColor)
    val rv = RemoteViews(ctx.packageName, R.layout.widget_weather_wide)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, wstyle, imageFile, wDp, hDp))
    ornamentStrip(ctx, rv, wstyle, wDp, hDp)
    columnRule(rv, R.id.weather_rule, wstyle)
    val loc = AppPrefs.location(ctx)
    val next = PrayerRepo.next(ctx)
    rv.setTextViewText(R.id.weather_title, t("الطقس"))
    rv.setTextViewText(R.id.weather_temp, report?.let { "\u2066${convertDigits(it.temp.toString(), style.digits)}°\u2069" } ?: "—°")
    rv.setTextViewText(R.id.weather_label, report?.label ?: t("جارٍ التحديث"))
    if (report != null) rv.setImageViewResource(R.id.weather_icon, WeatherRepo.icon(ctx, report.code))
    rv.setViewVisibility(R.id.weather_icon, if (report != null) View.VISIBLE else View.GONE)
    rv.setTextViewText(R.id.weather_city, loc.name)
    rv.setViewVisibility(R.id.weather_city, if (style.showCity) View.VISIBLE else View.GONE)
    val nextTime = convertDigits(PrayerRepo.formatTime(ctx, next.millis, style.showAmPm), style.digits)
    rv.setTextViewText(R.id.weather_next, PrayerRepo.name(next.index, next.date))
    rv.setTextViewText(R.id.weather_next_time, nextTime)
    rv.setTextColor(R.id.weather_next_time, wstyle.numbersColor())
    rv.setTextColor(R.id.weather_title, wstyle.accentColor)
    rv.setTextColor(R.id.weather_temp, wstyle.numbersColor())
    rv.setTextColor(R.id.weather_label, wstyle.textColor)
    rv.setTextColor(R.id.weather_city, wstyle.textColor)
    rv.setTextColor(R.id.weather_next, wstyle.textColor)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

internal fun WidgetRenderer.buildMosque(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    // One of the two Holy Mosques: its photo behind, and who leads the next prayer there.
    // Over the photo the text is white with a black edge, so it reads on bright and dark parts alike.
    val haram = Imams.haramOf(AppPrefs.mosqueName(ctx))
    val rv = RemoteViews(ctx.packageName, if (haram != null) R.layout.widget_mosque_haram else R.layout.widget_mosque_wide)
    rv.setImageViewBitmap(
        R.id.bg,
        if (haram != null) BackgroundRenderer.photo(ctx, style, Imams.photo(ctx, haram), wDp, hDp)
        else BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp),
    )
    val loc = AppPrefs.location(ctx)
    val today = LocalDate.now(loc.zoneId)
    val times = PrayerRepo.timesFor(ctx, today)
    val next = PrayerRepo.next(ctx)
    val nextTimes = PrayerRepo.timesFor(ctx, next.date)
    val iqama = PrayerRepo.iqamaMillis(
        next.index, nextTimes[next.index], next.date,
        PrayerRepo.iqamaMinutes(ctx),
    )
    val name = AppPrefs.mosqueName(ctx)
    val friday = today.dayOfWeek == java.time.DayOfWeek.FRIDAY
    rv.setTextViewText(R.id.mosque_title, name.ifBlank { t("المسجد") })
    rv.setTextViewText(R.id.mosque_next, PrayerRepo.name(next.index, next.date))
    rv.setTextViewText(R.id.mosque_time, convertDigits(PrayerRepo.formatTime(ctx, next.millis, style.showAmPm), style.digits))
    if (haram == null) {
        ornamentStrip(ctx, rv, style, wDp, hDp)
        columnRule(rv, R.id.mosque_rule, style)
        rv.setTextViewText(R.id.mosque_iqama_label, t("الإقامة"))
        rv.setTextViewText(
            R.id.mosque_iqama,
            iqama?.let { convertDigits(PrayerRepo.formatTime(ctx, it, style.showAmPm), style.digits) } ?: "—",
        )
        rv.setTextColor(R.id.mosque_iqama_label, style.textColor)
    } else {
        rv.setTextViewText(
            R.id.mosque_iqama,
            iqama?.let { t("الإقامة {0}", convertDigits(PrayerRepo.formatTime(ctx, it, style.showAmPm), style.digits)) }
                ?: t("لا إقامة لهذه الصلاة"),
        )
    }
    if (haram != null) Imams.refreshFromWidget(ctx)  // the widget and its previews alike
    val imam = haram?.let { Imams.imam(ctx, it, next.date, next.index) }
    rv.setTextViewText(
        R.id.mosque_hint,
        when {
            imam != null -> t("الإمام: {0}", imam)
            name.isBlank() -> t("أضف اسم المسجد من الإعدادات")
            friday -> t("الخطبة {0}", convertDigits(PrayerRepo.formatTime(ctx, times[PrayerCalculator.DHUHR], style.showAmPm), style.digits))
            else -> t("أوقات الإقامة من إعدادات التنبيهات")
        } + weatherSuffix(ctx, style),
    )
    rv.setViewVisibility(R.id.mosque_hint, View.VISIBLE)
    // The whole day's imams under it, the next prayer's marked.
    val imams = if (haram != null && style.showImams && hDp >= 170) {
        listOf(PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR, PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA)
            .mapNotNull { i ->
                Imams.imam(ctx, haram, next.date, i)?.let { (if (i != next.index) "" else if (L.rtl) "◂ " else "▸ ") + PrayerRepo.name(i, next.date) + "  " + it }
            }
    } else emptyList()
    rv.setViewVisibility(R.id.mosque_imams, if (imams.isEmpty()) View.GONE else View.VISIBLE)
    // The list already names the next prayer's imam: the line above keeps only the weather.
    if (imams.isNotEmpty()) {
        val weather = if (style.showWeather) weatherText(ctx, style) else null
        rv.setViewVisibility(R.id.mosque_hint, if (weather == null) View.GONE else View.VISIBLE)
        rv.setTextViewText(R.id.mosque_hint, weather.orEmpty())
    }
    rv.setTextViewText(R.id.mosque_imams, imams.joinToString("\n"))
    rv.setTextColor(R.id.mosque_imams, if (haram != null) 0xFFFFFFFF.toInt() else style.textColor)
    // On the darkened photo the text is light whatever the chosen colours.
    val light = 0xFFFFFFFF.toInt()
    rv.setTextColor(R.id.mosque_title, if (haram != null) light else style.accentColor)
    rv.setTextColor(R.id.mosque_next, if (haram != null) light else style.textColor)
    rv.setTextColor(R.id.mosque_time, if (haram != null) light else style.numbersColor())
    rv.setTextColor(R.id.mosque_iqama, if (haram != null) light else style.numbersColor())
    rv.setTextColor(R.id.mosque_hint, if (haram != null) light else style.textColor)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

internal fun WidgetRenderer.buildHorizontal(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_horizontal)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
    val loc = AppPrefs.location(ctx)
    val today = LocalDate.now(loc.zoneId)
    val times = PrayerRepo.timesFor(ctx, today)
    val next = PrayerRepo.next(ctx)
    val now = System.currentTimeMillis()
    val nameIds = intArrayOf(R.id.h0_name, R.id.h1_name, R.id.h2_name, R.id.h3_name, R.id.h4_name, R.id.h5_name)
    val timeIds = intArrayOf(R.id.h0_time, R.id.h1_time, R.id.h2_time, R.id.h3_time, R.id.h4_time, R.id.h5_time)
    val title = if (style.showHijri) t("اليوم · {0}", Hijri.format(today, loc.zoneId, withYear = false)) else t("اليوم")
    rv.setTextViewText(R.id.h_title, convertDigits(title, style.digits) + weatherSuffix(ctx, style))
    rv.setTextColor(R.id.h_title, style.accentColor)
    for (i in 0..5) {
        val (millis, highlight) = dayCell(i, times, next, today, style.highlight)
        rv.setTextViewText(nameIds[i], PrayerRepo.name(i, today))
        rv.setTextViewText(timeIds[i], convertDigits(PrayerRepo.formatTime(ctx, millis, style.showAmPm), style.digits))
        rv.setTextColor(nameIds[i], if (highlight) style.accentColor else style.textColor)
        rv.setTextColor(timeIds[i], if (highlight) style.accentColor else style.numbersColor())
    }
    rv.setViewVisibility(R.id.h1_cell, if (style.showSunrise) View.VISIBLE else View.GONE)
    val from = times[PrayerCalculator.FAJR]
    val to = times[PrayerCalculator.ISHA]
    val progress = (((now - from).toDouble() / (to - from).coerceAtLeast(1)) * 1000).toInt().coerceIn(0, 1000)
    bar(rv, R.id.h_progress, progress, style)
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

/** Naqsh is one picture over the widget's background, drawn by [NaqshRenderer]. */
internal fun WidgetRenderer.buildNaqsh(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.widget_naqsh)
    val art = NaqshRenderer.render(ctx, style, wDp, hDp)
    // The ornament leaves the clock and the day clear (masked by the drawn letters themselves).
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp, inkMask = art, masked = true))
    rv.setImageViewBitmap(R.id.naqsh_canvas, art)
    rv.setContentDescription(
        R.id.naqsh_canvas,
        "${PrayerRepo.dayName(LocalDate.now(AppPrefs.location(ctx).zoneId))} · " +
            t("الصلاة القادمة {0}", PrayerRepo.name(PrayerRepo.next(ctx).index, PrayerRepo.next(ctx).date)),
    )
    rv.setOnClickPendingIntent(
        android.R.id.background,
        homeTap(ctx, style),
    )
    return rv
}

/** Date focused widget inspired by a compact Hijri month calendar. */
internal fun WidgetRenderer.buildMonthStrip(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
    val font = FontCatalog.byKey(fontKey(ctx, style))
    val layout = if (style.layout == WidgetStyle.LAYOUT_CALENDAR_SUMMARY) R.layout.widget_calendar_summary
        else font?.layouts?.getOrNull(11) ?: R.layout.widget_hijri_calendar
    val rv = RemoteViews(ctx.packageName, layout)
    rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))

    val loc = AppPrefs.location(ctx)
    val today = LocalDate.now(loc.zoneId)
    val position = if (style.showHijri) Hijri.monthPosition(today, loc.zoneId) else null
    val day = position?.day ?: today.dayOfMonth
    val monthLength = position?.length ?: today.lengthOfMonth()
    val monthName = position?.monthName ?: DateTimeFormatter.ofPattern("MMMM", L.locale).format(today)
    val startDay = monthStripStart(day, monthLength)
    val scale = min(style.textScale / 100f, min((wDp - 24f) / 280f, (hDp - 30f) / 90f))
        .coerceIn(0.68f, 1.25f)
    val calendarScale = scale * style.sizeCalendar / 100f
    // A taller widget: the day and the month grow into it (the row of days is as wide as it gets).
    val tall = (min(hDp / (if (style.layout == WidgetStyle.LAYOUT_CALENDAR_SUMMARY) 260f else 170f), wDp / 260f)).coerceIn(1f, 1.5f)

    fun setText(id: Int, value: String, emphasis: Boolean = false) = rv.setTextViewText(
        id, styled(convertDigits(value, style.digits), style, emphasis, phoneFont = font == null),
    )
    fun textSize(id: Int, size: Float) = rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, size * calendarScale)

    setText(R.id.hijri_weekday, PrayerRepo.dayName(today) + weatherSuffix(ctx, style), emphasis = true)
    setText(R.id.hijri_month, monthName, emphasis = true)
    rv.setTextColor(R.id.hijri_weekday, style.textColor)
    val dark = style.isDark()
    rv.setInt(R.id.hijri_weekday, "setBackgroundResource", if (dark) R.drawable.widget_calendar_weekday_frame else R.drawable.widget_calendar_weekday_frame_day)
    rv.setTextColor(R.id.hijri_month, style.textColor)
    textSize(R.id.hijri_weekday, 24f * tall)
    textSize(R.id.hijri_month, 19f * tall)

    val showGregorian = style.showGregorian && style.showHijri
    rv.setViewVisibility(R.id.hijri_gregorian, if (showGregorian) View.VISIBLE else View.GONE)
    if (showGregorian) {
        setText(R.id.hijri_gregorian, PrayerRepo.gregorian(today))
        rv.setTextColor(R.id.hijri_gregorian, ColorUtils.setAlphaComponent(style.textColor, 0xB3))
        textSize(R.id.hijri_gregorian, 11f)
    }

    for (i in HIJRI_DAY_IDS.indices) {
        val id = HIJRI_DAY_IDS[i]
        val dateNumber = startDay + i
        val current = dateNumber == day
        setText(id, dateNumber.toString(), emphasis = current)
        rv.setTextColor(id, if (current) style.accentColor else ColorUtils.setAlphaComponent(style.textColor, 0xCC))
        rv.setInt(id, "setBackgroundResource", if (!current) 0 else if (dark) R.drawable.widget_calendar_today else R.drawable.widget_calendar_today_day)
        textSize(id, 13f)
    }
    if (style.layout == WidgetStyle.LAYOUT_CALENDAR_SUMMARY) {
        val times = PrayerRepo.timesFor(ctx, today)
        val ids = intArrayOf(R.id.summary_fajr_name, R.id.summary_sunrise_name, R.id.summary_dhuhr_name, R.id.summary_asr_name, R.id.summary_maghrib_name, R.id.summary_isha_name)
        val timeIds = intArrayOf(R.id.summary_fajr_time, R.id.summary_sunrise_time, R.id.summary_dhuhr_time, R.id.summary_asr_time, R.id.summary_maghrib_time, R.id.summary_isha_time)
        val next = PrayerRepo.next(ctx, System.currentTimeMillis())
        // Up to the calendar half's own limit, so the two halves grow together.
        val general = min(style.textScale / 100f, 1.25f)
        ids.forEachIndexed { i, id ->
            setText(id, PrayerRepo.name(i, today))
            val (millis, active) = dayCell(i, times, next, today, style.highlight)
            setText(timeIds[i], PrayerRepo.formatTime(ctx, millis, style.showAmPm))
            rv.setTextColor(id, if (active) style.accentColor else style.textColor)
            rv.setTextColor(timeIds[i], if (active) style.accentColor else style.numbersColor())
            rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, 10f * tall * 1.1f * general * style.sizeNames / 100f)
            rv.setTextViewTextSize(timeIds[i], TypedValue.COMPLEX_UNIT_SP, 11f * tall * 1.1f * general * style.sizeTimes / 100f)
        }
        rv.setViewVisibility(R.id.summary_sunrise_cell, if (style.showSunrise) View.VISIBLE else View.GONE)
    }
    // A tap opens the app, or this widget's settings (as every other design).
    rv.setOnClickPendingIntent(android.R.id.background, homeTap(ctx, style))
    fitWidths(ctx, rv, wDp, hDp, sameLine = false, style = style)
    WidgetText.keepWhole(ctx, rv, style, wDp, hDp)
    return rv
}

/**
 * A tap on the text itself ([ids]) shows the next one, whatever the widget-tap setting; the
 * rest of the widget keeps its own tap. Placed widgets only (the editor's preview has no id).
 */
private fun WidgetRenderer.nextTextTap(ctx: Context, style: WidgetStyle, rv: RemoteViews, vararg ids: Int) {
    if (style.widgetId <= 0) return
    val pi = PendingIntent.getBroadcast(
        ctx, style.widgetId * 100 + 4,
        Intent(ctx, PrayerWidgetProvider::class.java)
            .setAction(PrayerWidgetProvider.ACTION_NEXT_TEXT)
            .putExtra(PrayerWidgetProvider.EXTRA_ID, style.widgetId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    // No content description: a screen reader keeps reading the text itself (and offers the tap).
    ids.forEach { rv.setOnClickPendingIntent(it, pi) }
}

@Volatile private var parentsDuas: List<String>? = null

/**
 * The Quran's duas for parents (assets/widget_parents.txt, taken word for word from the bundled
 * Uthmani text), in the Hafs font's marks; [offset] 0 is the widget's own first one.
 */
private fun WidgetRenderer.parentsDua(ctx: Context, offset: Int): String? {
    val all = parentsDuas ?: runCatching {
        ctx.assets.open("widget_parents.txt").bufferedReader().readLines()
            .mapNotNull { line -> line.split('\t').firstOrNull()?.takeIf { it.isNotBlank() }?.let { HafsText.convert(it) } }
    }.getOrDefault(emptyList()).also { parentsDuas = it }
    if (all.isEmpty()) return null
    return all[Math.floorMod(offset, all.size)]
}
