package com.adhan.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/** Builds the RemoteViews for a widget of a given size and style. */
object WidgetRenderer {
    enum class SizeTarget { HEADER, NEXT, COUNTDOWN, PRAYER_NAMES, PRAYER_TIMES, IQAMA, DHIKR, CALENDAR }
    enum class Kind(val label: String) {
        STRIP(t("شريط")),
        SMALL(t("صغير")),
        ROW(t("عريض")),
        LIST(t("قائمة")),
        LARGE(t("كبير")),
    }

    private val CELL = intArrayOf(R.id.p0_cell, R.id.p1_cell, R.id.p2_cell, R.id.p3_cell, R.id.p4_cell, R.id.p5_cell)
    private val NAME = intArrayOf(R.id.p0_name, R.id.p1_name, R.id.p2_name, R.id.p3_name, R.id.p4_name, R.id.p5_name)
    private val TIME = intArrayOf(R.id.p0_time, R.id.p1_time, R.id.p2_time, R.id.p3_time, R.id.p4_time, R.id.p5_time)
    private val MARKER = intArrayOf(R.id.p0_marker, R.id.p1_marker, R.id.p2_marker, R.id.p3_marker, R.id.p4_marker, R.id.p5_marker)
    private val HIJRI_DAY_IDS = intArrayOf(
        R.id.hijri_day_0, R.id.hijri_day_1, R.id.hijri_day_2, R.id.hijri_day_3,
        R.id.hijri_day_4, R.id.hijri_day_5, R.id.hijri_day_6, R.id.hijri_day_7,
        R.id.hijri_day_8, R.id.hijri_day_9, R.id.hijri_day_10, R.id.hijri_day_11,
        R.id.hijri_day_12, R.id.hijri_day_13,
    )

    /** Picks the layout from the widget's size, so resizing it on the home screen changes the look. */
    fun kindFor(style: WidgetStyle, wDp: Int, hDp: Int): Kind {
        val forced = when (style.layout) {
            WidgetStyle.LAYOUT_SMALL -> Kind.SMALL
            WidgetStyle.LAYOUT_ROW -> Kind.ROW
            WidgetStyle.LAYOUT_LIST -> Kind.LIST
            WidgetStyle.LAYOUT_STRIP -> Kind.STRIP
            WidgetStyle.LAYOUT_LARGE -> Kind.LARGE
            else -> null
        }
        // A chosen layout that doesn't suit the current size falls back to the automatic one.
        if (forced != null && suits(forced, wDp, hDp)) return forced
        return when {
            hDp < 75 -> Kind.STRIP                                // 1x1 / 2x1 / 4x1 / 5x1
            hDp < 110 -> if (wDp < 200) Kind.STRIP else Kind.ROW  // short wide
            wDp >= 270 && hDp >= 270 -> Kind.LARGE                // 4x4
            wDp >= 130 && hDp >= 230 -> Kind.LIST                 // 2x4 tall column
            wDp in 140..269 && hDp >= 170 -> Kind.LIST            // 3x3 / 4x3 / square
            wDp < 200 -> Kind.SMALL                               // 2x2
            else -> Kind.ROW                                      // 4x2 / 5x2
        }
    }

    /** Sizes (dp) at which each layout looks right: readable and not lost in empty space. */
    fun suits(kind: Kind, wDp: Int, hDp: Int) = when (kind) {
        Kind.STRIP -> hDp < 130                          // one row high
        Kind.SMALL -> wDp >= 90 && hDp >= 90
        Kind.ROW -> wDp >= 200 && hDp < 260               // wide, not too tall
        Kind.LIST -> wDp >= 100 && hDp >= 170
        Kind.LARGE -> wDp >= 250 && hDp >= 250
    }

    /** Select the launcher size that best matches the screen orientation for the editor preview. */
    fun previewSizeFor(
        sizes: List<Pair<Int, Int>>,
        screenWidthDp: Int,
        screenHeightDp: Int,
    ): Pair<Int, Int>? {
        val valid = sizes.filter { it.first > 0 && it.second > 0 }
        if (valid.isEmpty()) return null
        val fitting = valid.filter { it.first <= screenWidthDp && it.second <= screenHeightDp }
            .ifEmpty { valid }
        return if (screenWidthDp >= screenHeightDp) {
            fitting.maxWithOrNull(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
        } else {
            fitting.maxWithOrNull(compareBy<Pair<Int, Int>> { it.second }.thenBy { it.first })
        }
    }

    /** Legacy launchers receive a single RemoteViews layout sized from the classic min/max options. */
    fun supportsExactWidgetSizes(legacyCompatibility: Boolean, sdkInt: Int) =
        !legacyCompatibility && sdkInt >= 31

    /** Height (dp) of a dhikr shown as one short line, in widgets without room for more. */
    const val DHIKR_LINE = 26

    /**
     * Height (dp) a dhikr takes in [kind] at this size: a share of a big widget (a few lines), one
     * short line ([DHIKR_LINE]) in a smaller one, 0 where there is no room at all (a one-row widget).
     * Samsung's 2x2 and 4x2 are shorter than other phones', so the one-line form matters there.
     */
    fun dhikrHeight(kind: Kind, wDp: Int, hDp: Int): Int = when (kind) {
        Kind.LARGE -> when {
            wDp < 200 -> 0
            hDp >= 190 -> (hDp * 0.27f).toInt()
            hDp >= 150 -> DHIKR_LINE
            else -> 0
        }
        Kind.LIST -> when {
            hDp >= 330 -> (hDp * 0.22f).toInt()
            hDp >= 230 -> DHIKR_LINE
            else -> 0
        }
        Kind.ROW -> when {
            wDp < 250 -> 0
            hDp >= 170 -> (hDp * 0.38f).toInt()
            hDp >= 125 -> DHIKR_LINE
            else -> 0
        }
        Kind.SMALL -> when {
            wDp < 140 -> 0
            hDp >= 200 -> (hDp * 0.36f).toInt()
            hDp >= 150 -> DHIKR_LINE
            else -> 0
        }
        Kind.STRIP -> 0
    }

    /** [dhikrHeight] for a design: the seal's two rows of times come first, a dhikr only where they leave room. */
    fun dhikrHeight(layout: Int, kind: Kind, wDp: Int, hDp: Int): Int =
        if (layout == WidgetStyle.LAYOUT_M_SEAL && hDp < SEAL_DHIKR_MIN) 0 else dhikrHeight(kind, wDp, hDp)

    /** The seal's height (dp) from which a dhikr fits under its times at a readable size. */
    private const val SEAL_DHIKR_MIN = 190

    /** The design really drawn at this size: a special one that doesn't suit it gives way to the automatic one. */
    private fun drawnLayout(style: WidgetStyle, wDp: Int, hDp: Int): Int =
        style.layout.takeIf { extraLayoutSuits(it, wDp, hDp) } ?: WidgetStyle.LAYOUT_AUTO

    /** The arrangement really drawn at this size: some designs are always one of them ([kindFor] only goes by the size). */
    fun drawnKind(style: WidgetStyle, wDp: Int, hDp: Int): Kind = when (drawnLayout(style, wDp, hDp)) {
        // The timeline is a vertical composition even when the available widget is very large.
        WidgetStyle.LAYOUT_TIMELINE -> Kind.LIST
        WidgetStyle.LAYOUT_FOCUS, WidgetStyle.LAYOUT_CARDS, WidgetStyle.LAYOUT_SPLIT, WidgetStyle.LAYOUT_DHIKR -> Kind.LARGE
        WidgetStyle.LAYOUT_MINIMAL, WidgetStyle.LAYOUT_SUN, in WidgetStyle.MITHANA -> Kind.ROW
        else -> kindFor(style, wDp, hDp)
    }

    /** Designs with no dhikr, bottom line or iqama bar of their own. */
    private val NO_EXTRAS = setOf(
        WidgetStyle.LAYOUT_RAMADAN,
        WidgetStyle.LAYOUT_FRIDAY, WidgetStyle.LAYOUT_QIBLA,
        WidgetStyle.LAYOUT_AYAH, WidgetStyle.LAYOUT_WEEK,
        WidgetStyle.LAYOUT_DAY_PROGRESS, WidgetStyle.LAYOUT_SEASON,
        WidgetStyle.LAYOUT_PARENTS, WidgetStyle.LAYOUT_QURAN_PROGRESS,
        WidgetStyle.LAYOUT_DHIKR_COUNTER,
        WidgetStyle.LAYOUT_PRAYER_LOG, WidgetStyle.LAYOUT_WEEK_STATS, WidgetStyle.LAYOUT_SUNNAH,
        WidgetStyle.LAYOUT_DAILY_SUNNAH,
        WidgetStyle.LAYOUT_M_FRIEZE,
        WidgetStyle.LAYOUT_WORLD,
        WidgetStyle.LAYOUT_TRAVEL, WidgetStyle.LAYOUT_WEATHER,
        WidgetStyle.LAYOUT_MOSQUE, WidgetStyle.LAYOUT_HORIZONTAL,
        WidgetStyle.LAYOUT_NAQSH,
        WidgetStyle.LAYOUT_HIJRI_CALENDAR, WidgetStyle.LAYOUT_CALENDAR_SUMMARY,
    )

    /** Whether a widget of this style and size shows a dhikr (so it needs the 3-minute refresh). */
    fun showsDhikr(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
        // «ذكر الوقت» is a dhikr whatever its other settings.
        if (drawnLayout(style, wDp, hDp) == WidgetStyle.LAYOUT_M_DHIKR) return true
        // A bottom line set to the Hijri date, the next prayer or the weather is no dhikr: it
        // needs no 3-minute redraw.
        val isDhikr = style.footer == WidgetStyle.FOOTER_DHIKR || (style.footer == WidgetStyle.FOOTER_NONE && style.showDhikr)
        return isDhikr && showsBottomLine(style, wDp, hDp)
    }

    /** Whether the widget has its bottom line (a dhikr or what replaces it) at this size. */
    fun showsBottomLine(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
        val layout = drawnLayout(style, wDp, hDp)
        return layout !in NO_EXTRAS && layout != WidgetStyle.LAYOUT_M_DHIKR && layout != WidgetStyle.LAYOUT_M_FRIEZE &&
            (style.showDhikr || style.footer != WidgetStyle.FOOTER_NONE) &&
            dhikrHeight(layout, drawnKind(style, wDp, hDp), wDp, hDp) > 0
    }

    /**
     * Whether the bottom line is the bar between the prayer that passed and the next one, at
     * this size (it moves, so the widget is redrawn every few minutes, like a dhikr).
     */
    fun showsProgress(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
        if (style.footer != WidgetStyle.FOOTER_PROGRESS || !showsBottomLine(style, wDp, hDp)) return false
        val kind = drawnKind(style, wDp, hDp)
        return kind != Kind.STRIP && (kind != Kind.SMALL || hDp >= 150)
    }

    /**
     * Whether the design is about a bar of the time passed (the day's progress, the horizontal
     * line, Ramadan's fast), redrawn as often as «شريط التقدم» so it doesn't stand still.
     */
    fun showsMovingBar(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): Boolean = when (drawnLayout(style, wDp, hDp)) {
        WidgetStyle.LAYOUT_DAY_PROGRESS, WidgetStyle.LAYOUT_HORIZONTAL -> true
        // Outside Ramadan its bar is empty. Tomorrow too: the last evening of Sha'ban has one.
        WidgetStyle.LAYOUT_RAMADAN -> {
            val zone = AppPrefs.location(ctx).zoneId
            val today = LocalDate.now(zone)
            Hijri.isRamadan(today, zone) || Hijri.isRamadan(today.plusDays(1), zone)
        }
        else -> false
    }

    /** Whether a widget of this style and size shows the bar between an adhan and its iqama. */
    fun showsIqamaBar(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
        if (drawnLayout(style, wDp, hDp) in NO_EXTRAS) return false
        if (!style.showIqamaBar) return false
        val kind = drawnKind(style, wDp, hDp)
        return kind != Kind.STRIP && (kind != Kind.SMALL || hDp >= 150)
    }

    /** The layout setting that forces each kind. */
    val LAYOUT_OF = linkedMapOf(
        Kind.STRIP to WidgetStyle.LAYOUT_STRIP,
        Kind.SMALL to WidgetStyle.LAYOUT_SMALL,
        Kind.ROW to WidgetStyle.LAYOUT_ROW,
        Kind.LIST to WidgetStyle.LAYOUT_LIST,
        Kind.LARGE to WidgetStyle.LAYOUT_LARGE,
    )

    val EXTRA_LAYOUTS = linkedMapOf(
        WidgetStyle.LAYOUT_TIMELINE to t("خط زمني"),
        WidgetStyle.LAYOUT_FOCUS to t("الصلاة القادمة أولاً"),
        WidgetStyle.LAYOUT_CARDS to t("بطاقات الصلوات"),
        WidgetStyle.LAYOUT_SPLIT to t("تقسيم جانبي"),
        WidgetStyle.LAYOUT_DHIKR to t("الذكر أولاً"),
        WidgetStyle.LAYOUT_MINIMAL to t("موجز بلا ترويسة"),
        WidgetStyle.LAYOUT_HIJRI_CALENDAR to t("تقويم الشهر"),
        WidgetStyle.LAYOUT_CALENDAR_SUMMARY to t("موجز وتقويم الشهر"),
        WidgetStyle.LAYOUT_SUN to t("الشروق والغروب"),
        WidgetStyle.LAYOUT_RAMADAN to t("رمضان — السحور والإفطار"),
        WidgetStyle.LAYOUT_FRIDAY to t("الجمعة"),
        WidgetStyle.LAYOUT_QIBLA to t("القبلة المصغرة"),
        WidgetStyle.LAYOUT_AYAH to t("آية اليوم"),
        WidgetStyle.LAYOUT_WEEK to t("الجدول الأسبوعي"),
        WidgetStyle.LAYOUT_DAY_PROGRESS to t("تقدم اليوم"),
        WidgetStyle.LAYOUT_SEASON to t("بطاقة الموسم"),
        WidgetStyle.LAYOUT_PARENTS to t("دعاء الوالدين"),
        WidgetStyle.LAYOUT_QURAN_PROGRESS to t("تقدم المصحف"),
        WidgetStyle.LAYOUT_DHIKR_COUNTER to t("عدّاد الأذكار"),
        WidgetStyle.LAYOUT_PRAYER_LOG to t("سجل الصلوات"),
        WidgetStyle.LAYOUT_WEEK_STATS to t("إحصاء الأسبوع"),
        WidgetStyle.LAYOUT_SUNNAH to t("السنن الرواتب"),
        WidgetStyle.LAYOUT_DAILY_SUNNAH to t("من هدي النبي ﷺ"),
        WidgetStyle.LAYOUT_WORLD to t("الساعة العالمية"),
        WidgetStyle.LAYOUT_TRAVEL to t("مدينتان"),
        WidgetStyle.LAYOUT_WEATHER to t("الطقس"),
        WidgetStyle.LAYOUT_MOSQUE to t("المسجد"),
        WidgetStyle.LAYOUT_HORIZONTAL to t("خط زمني أفقي"),
        WidgetStyle.LAYOUT_NAQSH to t("نقش"),
        WidgetStyle.LAYOUT_M_BOARD to t("لوح الموجز"),
        WidgetStyle.LAYOUT_M_SEAL to t("ختم الموجز"),
        WidgetStyle.LAYOUT_M_FRIEZE to t("الإفريز"),
        WidgetStyle.LAYOUT_M_DHIKR to t("ذكر الوقت"),
    )

    fun extraLayoutSuits(layout: Int, wDp: Int, hDp: Int) = when (layout) {
        WidgetStyle.LAYOUT_TIMELINE -> wDp >= 160 && hDp >= 200
        WidgetStyle.LAYOUT_FOCUS, WidgetStyle.LAYOUT_CARDS -> wDp >= 250 && hDp >= 250
        WidgetStyle.LAYOUT_SPLIT -> wDp >= 300 && hDp >= 250
        WidgetStyle.LAYOUT_DHIKR -> wDp >= 250 && hDp >= 250
        WidgetStyle.LAYOUT_MINIMAL -> wDp >= 250 && hDp >= 120
        WidgetStyle.LAYOUT_HIJRI_CALENDAR -> wDp >= 250 && hDp >= 125
        WidgetStyle.LAYOUT_CALENDAR_SUMMARY -> wDp >= 250 && hDp >= 250
        WidgetStyle.LAYOUT_SUN -> wDp >= 250 && hDp in 110..259
        WidgetStyle.LAYOUT_RAMADAN -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_FRIDAY -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_QIBLA -> wDp >= 140 && hDp >= 140
        WidgetStyle.LAYOUT_AYAH -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_WEEK -> wDp >= 250 && hDp >= 170
        WidgetStyle.LAYOUT_DAY_PROGRESS -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_SEASON -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_PARENTS -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_QURAN_PROGRESS -> wDp >= 140 && hDp >= 140
        WidgetStyle.LAYOUT_DHIKR_COUNTER -> wDp >= 140 && hDp >= 140
        WidgetStyle.LAYOUT_PRAYER_LOG -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_WEEK_STATS -> wDp >= 140 && hDp >= 140
        WidgetStyle.LAYOUT_SUNNAH -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_DAILY_SUNNAH -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_WORLD -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_TRAVEL -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_WEATHER -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_MOSQUE -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_HORIZONTAL -> wDp >= 280 && hDp >= 110
        WidgetStyle.LAYOUT_NAQSH -> wDp >= 200 && hDp >= 100
        WidgetStyle.LAYOUT_M_BOARD, WidgetStyle.LAYOUT_M_SEAL, WidgetStyle.LAYOUT_M_DHIKR -> wDp >= 250 && hDp >= 110
        WidgetStyle.LAYOUT_M_FRIEZE -> wDp >= 250 && hDp >= 40
        else -> false
    }

    /** Text controls that correspond to content actually rendered in this layout and size. */
    fun visibleSizeTargets(style: WidgetStyle, wDp: Int, hDp: Int): Set<SizeTarget> {
        val layout = style.layout.takeIf { extraLayoutSuits(it, wDp, hDp) } ?: WidgetStyle.LAYOUT_AUTO
        if (layout == WidgetStyle.LAYOUT_HIJRI_CALENDAR) return setOf(SizeTarget.CALENDAR)
        if (layout == WidgetStyle.LAYOUT_CALENDAR_SUMMARY) return setOf(SizeTarget.CALENDAR, SizeTarget.PRAYER_NAMES, SizeTarget.PRAYER_TIMES)
        if (layout == WidgetStyle.LAYOUT_RAMADAN || layout == WidgetStyle.LAYOUT_FRIDAY ||
            layout == WidgetStyle.LAYOUT_QIBLA || layout == WidgetStyle.LAYOUT_AYAH ||
            layout == WidgetStyle.LAYOUT_WEEK || layout == WidgetStyle.LAYOUT_DAY_PROGRESS ||
            layout == WidgetStyle.LAYOUT_SEASON || layout == WidgetStyle.LAYOUT_PARENTS ||
            layout == WidgetStyle.LAYOUT_QURAN_PROGRESS || layout == WidgetStyle.LAYOUT_DHIKR_COUNTER ||
            layout == WidgetStyle.LAYOUT_PRAYER_LOG || layout == WidgetStyle.LAYOUT_WEEK_STATS ||
            layout == WidgetStyle.LAYOUT_SUNNAH || layout == WidgetStyle.LAYOUT_DAILY_SUNNAH ||
            layout == WidgetStyle.LAYOUT_WORLD || layout == WidgetStyle.LAYOUT_TRAVEL ||
            layout == WidgetStyle.LAYOUT_WEATHER || layout == WidgetStyle.LAYOUT_MOSQUE ||
            layout == WidgetStyle.LAYOUT_HORIZONTAL || layout == WidgetStyle.LAYOUT_NAQSH
        ) return emptySet()
        val kind = drawnKind(style, wDp, hDp)
        // «ذكر الوقت» is the dhikr and the next prayer: no row of times. The frieze is the row of
        // times alone (its tiles mark the next prayer; no countdown).
        val result = when (layout) {
            WidgetStyle.LAYOUT_M_DHIKR -> mutableSetOf(SizeTarget.NEXT, SizeTarget.DHIKR)
            WidgetStyle.LAYOUT_M_FRIEZE -> mutableSetOf(SizeTarget.PRAYER_NAMES, SizeTarget.PRAYER_TIMES)
            // The strip and the small square show the next prayer alone; a low row shows the times alone.
            else -> if (kind == Kind.STRIP || kind == Kind.SMALL) mutableSetOf(SizeTarget.NEXT)
            else if (kind == Kind.ROW && hDp < ROW_HEADER_MIN) mutableSetOf(SizeTarget.PRAYER_NAMES, SizeTarget.PRAYER_TIMES)
            else mutableSetOf(SizeTarget.NEXT, SizeTarget.PRAYER_NAMES, SizeTarget.PRAYER_TIMES)
        }
        if (style.showCountdown && layout != WidgetStyle.LAYOUT_M_FRIEZE && (kind != Kind.STRIP || stripCounts(style, wDp)) && (kind != Kind.ROW || layout == WidgetStyle.LAYOUT_M_DHIKR || hDp >= ROW_HEADER_MIN)) result += SizeTarget.COUNTDOWN
        val headerFits = when (kind) {
            Kind.STRIP -> false
            Kind.SMALL -> true
            Kind.ROW -> hDp >= 105
            Kind.LIST, Kind.LARGE -> true
        }
        val noHeader = layout == WidgetStyle.LAYOUT_MINIMAL || layout == WidgetStyle.LAYOUT_M_FRIEZE || layout == WidgetStyle.LAYOUT_M_DHIKR
        if (!noHeader && headerFits && ((style.showCity && !dateOnly(layout)) || style.showHijri || style.showGregorian || style.showWeather)) result += SizeTarget.HEADER
        // «شريط التقدم» writes its prayer names at the iqama's size, and has no dhikr.
        if (showsIqamaBar(style, wDp, hDp) || showsProgress(style, wDp, hDp)) result += SizeTarget.IQAMA
        // Whatever the bottom line says (a dhikr, a date, the weather), it is written at the dhikr's size.
        if ((style.showDhikr || style.footer != WidgetStyle.FOOTER_NONE) && style.footer != WidgetStyle.FOOTER_PROGRESS && layout != WidgetStyle.LAYOUT_M_FRIEZE && dhikrHeight(layout, kind, wDp, hDp) > 0) result += SizeTarget.DHIKR
        return result
    }

    /** The board and the seal have a line for the date only (no city; the weather goes on it). */
    private fun dateOnly(layout: Int) = layout == WidgetStyle.LAYOUT_M_BOARD || layout == WidgetStyle.LAYOUT_M_SEAL

    /**
     * Designs whose builders give their text fixed sizes and no weight: the general size and
     * weight are applied to them afterwards ([WidgetText.applySizeAndWeight]).
     */
    val FIXED_TEXT = setOf(
        WidgetStyle.LAYOUT_RAMADAN, WidgetStyle.LAYOUT_FRIDAY, WidgetStyle.LAYOUT_QIBLA,
        WidgetStyle.LAYOUT_AYAH, WidgetStyle.LAYOUT_WEEK, WidgetStyle.LAYOUT_DAY_PROGRESS,
        WidgetStyle.LAYOUT_SEASON, WidgetStyle.LAYOUT_PARENTS, WidgetStyle.LAYOUT_QURAN_PROGRESS,
        WidgetStyle.LAYOUT_DHIKR_COUNTER, WidgetStyle.LAYOUT_PRAYER_LOG, WidgetStyle.LAYOUT_WEEK_STATS,
        WidgetStyle.LAYOUT_SUNNAH, WidgetStyle.LAYOUT_DAILY_SUNNAH, WidgetStyle.LAYOUT_WORLD,
        WidgetStyle.LAYOUT_TRAVEL, WidgetStyle.LAYOUT_WEATHER, WidgetStyle.LAYOUT_MOSQUE,
        WidgetStyle.LAYOUT_HORIZONTAL,
    )

    /** Designs that stay live views and take the widget's font where they are laid out in the app. */
    val FONT_PASS = FIXED_TEXT + setOf(WidgetStyle.LAYOUT_HIJRI_CALENDAR, WidgetStyle.LAYOUT_CALENDAR_SUMMARY)

    /** The texts from the Quran: always in the Hafs font of their layouts, whose marks they are written in. */
    val QURAN_TEXT = setOf(R.id.ayah_text, R.id.parents_body)
    private val QURAN_DESIGNS = setOf(WidgetStyle.LAYOUT_AYAH, WidgetStyle.LAYOUT_PARENTS)

    /** The long texts that fit themselves to their box, and their designs: the general size reaches them by [applyMainTextSize]. */
    val MAIN_TEXT = setOf(R.id.ayah_text, R.id.parents_body, R.id.season_body, R.id.daily_text)
    private val MAIN_TEXT_DESIGNS = QURAN_DESIGNS + setOf(WidgetStyle.LAYOUT_SEASON, WidgetStyle.LAYOUT_DAILY_SUNNAH)

    /** Designs that show a time beside which ص/م can be written. */
    private val TIMED = setOf(
        WidgetStyle.LAYOUT_RAMADAN, WidgetStyle.LAYOUT_FRIDAY, WidgetStyle.LAYOUT_QIBLA,
        WidgetStyle.LAYOUT_WEEK, WidgetStyle.LAYOUT_DAY_PROGRESS, WidgetStyle.LAYOUT_SEASON,
        WidgetStyle.LAYOUT_SUNNAH, WidgetStyle.LAYOUT_WORLD, WidgetStyle.LAYOUT_TRAVEL,
        WidgetStyle.LAYOUT_WEATHER, WidgetStyle.LAYOUT_MOSQUE, WidgetStyle.LAYOUT_HORIZONTAL,
        WidgetStyle.LAYOUT_CALENDAR_SUMMARY,
    )

    /** Designs whose text is all in the text and accent colours: no colour of times. */
    private val NO_NUMBERS = setOf(
        WidgetStyle.LAYOUT_HIJRI_CALENDAR, WidgetStyle.LAYOUT_QIBLA, WidgetStyle.LAYOUT_AYAH, WidgetStyle.LAYOUT_SEASON,
        WidgetStyle.LAYOUT_PARENTS, WidgetStyle.LAYOUT_PRAYER_LOG, WidgetStyle.LAYOUT_NAQSH, WidgetStyle.LAYOUT_DAILY_SUNNAH,
    )

    /** Designs with no header that write the city, or the Hijri date, on a line of their own. */
    private val CITY_LINE = setOf(
        WidgetStyle.LAYOUT_RAMADAN, WidgetStyle.LAYOUT_QIBLA, WidgetStyle.LAYOUT_DAY_PROGRESS,
        WidgetStyle.LAYOUT_WEATHER, WidgetStyle.LAYOUT_WORLD,
    )
    private val HIJRI_LINE = setOf(
        WidgetStyle.LAYOUT_RAMADAN, WidgetStyle.LAYOUT_FRIDAY, WidgetStyle.LAYOUT_PRAYER_LOG, WidgetStyle.LAYOUT_HORIZONTAL,
        WidgetStyle.LAYOUT_SEASON,
    )

    /**
     * Which of the editor's general options change what this design draws at this size. Checked
     * against the drawing itself for every design at every size (2026-12-24): an option that
     * changed no pixel is false here.
     */
    data class EditorCaps(
        val font: Boolean,
        val weight: Boolean,
        val scale: Boolean,
        val numbers: Boolean,
        val accent: Boolean,
        /** The accent colours the iqama bar alone, which is there only between an adhan and its iqama. */
        val accentOnBar: Boolean,
        val amPm: Boolean,
        val hijri: Boolean,
        val gregorian: Boolean,
        /** The note of a recommended fast, beside the date. */
        val fast: Boolean,
        val city: Boolean,
        val sunrise: Boolean,
        val countdown: Boolean,
        /** The HIGHLIGHT_… choices that differ from each other here; empty where nothing is marked. */
        val highlights: List<Int>,
        val weather: Boolean,
        val footer: Boolean,
    )

    /** [mainSized]: whether this phone's widgets can take a chosen size for their [MAIN_TEXT] ([sizesMainText]). */
    fun editorCaps(style: WidgetStyle, wDp: Int, hDp: Int, mainSized: Boolean = Build.VERSION.SDK_INT !in 26..30): EditorCaps {
        val layout = style.layout.takeIf { extraLayoutSuits(it, wDp, hDp) } ?: WidgetStyle.LAYOUT_AUTO
        // What this layout has room for whatever is switched on now (a switch must stay in place
        // after it is turned off, or the part could never come back).
        val targets = visibleSizeTargets(
            // The bottom line counted as a dhikr, so its chooser stays whichever line is picked.
            style.copy(showCity = true, showHijri = true, showGregorian = true, showCountdown = true, showDhikr = true, showIqamaBar = true, footer = WidgetStyle.FOOTER_NONE),
            wDp, hDp,
        )
        val header = SizeTarget.HEADER in targets
        val times = SizeTarget.PRAYER_TIMES in targets
        val calendar = layout == WidgetStyle.LAYOUT_HIJRI_CALENDAR || layout == WidgetStyle.LAYOUT_CALENDAR_SUMMARY
        val naqsh = layout == WidgetStyle.LAYOUT_NAQSH
        // Neither a countdown (or the line in its place) nor a marked prayer is there to take the accent.
        val frieze = layout == WidgetStyle.LAYOUT_M_FRIEZE
        val noAccent = targets.isNotEmpty() && !calendar && when (drawnKind(style, wDp, hDp)) {
            Kind.STRIP -> !style.showCountdown || !stripCounts(style, wDp)
            Kind.SMALL -> !style.showCountdown
            Kind.ROW -> style.highlight == WidgetStyle.HIGHLIGHT_NONE && (frieze || hDp < ROW_HEADER_MIN)
            else -> false
        }
        val progress = showsProgress(style, wDp, hDp)
        val iqamaBar = showsIqamaBar(style, wDp, hDp)
        return EditorCaps(
            font = true,
            // Naqsh has its own weights and sizes for its clock, day and lines.
            weight = !naqsh,
            scale = !naqsh && (mainSized || layout !in MAIN_TEXT_DESIGNS),
            numbers = layout !in NO_NUMBERS,
            accent = !noAccent || progress || iqamaBar,
            accentOnBar = noAccent && !progress && iqamaBar,
            amPm = times || SizeTarget.NEXT in targets || layout in TIMED,
            hijri = header || calendar || layout in HIJRI_LINE,
            // The calendar writes the Gregorian date under a Hijri month only.
            gregorian = header || calendar && style.showHijri,
            fast = header && drawnKind(style, wDp, hDp) != Kind.SMALL,
            city = header && !dateOnly(layout) || layout in CITY_LINE,
            // «الشروق والغروب» is the sunrise itself.
            sunrise = SizeTarget.PRAYER_NAMES in targets && layout != WidgetStyle.LAYOUT_SUN || layout == WidgetStyle.LAYOUT_HORIZONTAL,
            countdown = SizeTarget.COUNTDOWN in targets,
            // Only where there are prayer cells to mark (the day tables included).
            highlights = when {
                // These day tables mark with the colour only.
                layout == WidgetStyle.LAYOUT_CALENDAR_SUMMARY || layout == WidgetStyle.LAYOUT_HORIZONTAL ->
                    listOf(WidgetStyle.HIGHLIGHT_COLOR, WidgetStyle.HIGHLIGHT_NONE)
                times ->
                    listOf(WidgetStyle.HIGHLIGHT_BOX, WidgetStyle.HIGHLIGHT_COLOR, WidgetStyle.HIGHLIGHT_NONE)
                else -> emptyList()
            },
            // The weather design is the weather; Naqsh has its own switch; the others show it in
            // their header, or a line of their own.
            weather = when {
                layout == WidgetStyle.LAYOUT_WEATHER || naqsh -> false
                layout in FIXED_TEXT || calendar -> true
                else -> header
            },
            // «ذكر الوقت» is the dhikr itself: no bottom line to choose.
            footer = SizeTarget.DHIKR in targets && layout != WidgetStyle.LAYOUT_M_DHIKR,
        )
    }

    /** The strip's name and time at base size, in dp. */
    private fun stripPair(style: WidgetStyle) = 16f * 3.6f + 8f + 14f * timeWidth(style)

    /** Whether the strip has room for the countdown too; narrower, the name and the time stand alone. */
    private fun stripCounts(style: WidgetStyle, wDp: Int) = (wDp - 28f) / (stripPair(style) + 12f + 14f * 4.4f) >= 0.55f

    enum class RamadanPhase { BEFORE_FAJR, FASTING, EVENING }

    /** Which part of the day [now] is in: before today's Fajr, the fast, or after Maghrib. */
    fun ramadanPhase(now: Long, fajr: Long, maghrib: Long): RamadanPhase = when {
        now < fajr -> RamadanPhase.BEFORE_FAJR
        now < maghrib -> RamadanPhase.FASTING
        else -> RamadanPhase.EVENING
    }

    /** Whether [now] is in the last ten of Ramadan: from the [maghrib] before its 21st day to that of its last. */
    fun inLastTen(now: Long, maghrib: Long, today: LocalDate, zone: java.time.ZoneId): Boolean {
        val parts = Hijri.parts(if (now >= maghrib) today.plusDays(1) else today, zone)
        return parts.month == 9 && parts.day >= 21
    }

    /** Whether [now] is in the last third of the night from [nightStart] (Maghrib) to [fajr]. */
    fun inLastThird(now: Long, nightStart: Long, fajr: Long): Boolean {
        if (fajr <= nightStart) return false
        return now >= fajr - (fajr - nightStart) / 3 && now < fajr
    }

    /**
     * A day table's cell [i]: the time it shows and whether it is marked as the next prayer. As
     * in the main tables, the next prayer's own time is shown when it isn't today's (after Isha,
     * tomorrow's Fajr), so the mark never sits on a time that has passed.
     */
    fun dayCell(i: Int, times: LongArray, next: PrayerRepo.Next, today: LocalDate, highlight: Int): Pair<Long, Boolean> {
        val nextCell = i == next.index
        val millis = if (nextCell && next.date != today) next.millis else times[i]
        return millis to isNextPrayerCell(i, next.index, highlight)
    }

    /** Whether [millis] falls on the day after [today] in [zone]. */
    fun isTomorrow(millis: Long, zone: java.time.ZoneId, today: LocalDate): Boolean =
        java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().isAfter(today)

    /** How far [now] is from [start] to [end], out of 1000. */
    private fun fraction(now: Long, start: Long, end: Long): Int =
        (((now - start).toDouble() / (end - start).coerceAtLeast(1)) * 1000).toInt().coerceIn(0, 1000)

    fun monthStripStart(day: Int, monthLength: Int): Int =
        (day - 6).coerceIn(1, (monthLength - 13).coerceAtLeast(1))

    fun isNextPrayerCell(cellIndex: Int, nextIndex: Int, highlight: Int) =
        cellIndex == nextIndex && highlight != WidgetStyle.HIGHLIGHT_NONE

    /** Rough rendered height of one line of text, in dp per sp. */
    private const val LINE = 1.3f

    /** Rough width of a time like "11:38" (or "11:38 م") in dp per sp. */
    private fun timeWidth(style: WidgetStyle) = if (style.showAmPm) 4.4f else 3.1f

    /**
     * The widget for this size. Its direction is set here from the app's language: the home
     * screen would otherwise lay it out in the phone's language (left to right on an English
     * phone, putting Fajr on the wrong side).
     */
    /** The next-prayer highlight and the small chips, in the widget's corner shape. */
    private fun WidgetStyle.highlightBg() = if (cut) R.drawable.cell_highlight_cut else R.drawable.cell_highlight

    /**
     * The tile behind a cell: [marked] is a wash of the widget's own accent (Android 12+; older
     * home screens keep the neutral grey), else [plain] as it is, or none.
     */
    private fun cellTile(rv: RemoteViews, id: Int, style: WidgetStyle, marked: Boolean, plain: Int) {
        rv.setInt(id, "setBackgroundResource", if (marked) style.highlightBg() else plain)
        if (Build.VERSION.SDK_INT < 31) return
        // Cleared as well as set: the home screen draws a new state over the same views.
        rv.setColorStateList(id, "setBackgroundTintList", if (marked) android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(style.accentColor, 0xFF)) else null)
    }

    /** Words on a marked tile: the accent, drawn towards the text colour so they stay readable on its wash. */
    private fun WidgetStyle.markedInk() = ColorUtils.blendARGB(accentColor, textColor, 0.35f)
    /** Whether the widget is dark by its own colours (its text light), whatever the phone's mode. */
    private fun WidgetStyle.isDark(): Boolean {
        val text = ColorUtils.calculateLuminance(textColor)
        // A plain colour background says it directly (a gold or teal text on navy is mid-tone).
        // A see-through one shows the wallpaper, so then the text alone decides.
        return if (bgType == WidgetStyle.BG_SOLID && opacity >= 50) text > ColorUtils.calculateLuminance(color1) else text > 0.5
    }

    /**
     * A tile behind a prayer: light or dark with the widget's own colours, not the phone's mode —
     * a dark widget on a light phone had white text on white tiles.
     */
    private fun WidgetStyle.chipBg(): Int {
        val dark = isDark()
        return when {
            cut && dark -> R.drawable.widget_chip_cut_dark
            cut -> R.drawable.widget_chip_cut_day
            dark -> R.drawable.widget_chip_bg_dark
            else -> R.drawable.widget_chip_bg_day
        }
    }

    /**
     * The room a widget of [wDp]×[hDp] has on the home screen, inside the small clear margin it
     * keeps there ([build]). Whether a design fits is decided on this everywhere (editor, gallery,
     * adding, drawing, redraw times), so a design shown in the editor is the one placed.
     */
    fun innerSize(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): Pair<Int, Int> {
        val inset = BackgroundRenderer.clipInsetDp(ctx, style)
        return (wDp - 2 * inset).coerceAtLeast(1) to (hDp - 2 * inset).coerceAtLeast(1)
    }

    /**
     * The name of the design a placed widget shows at [wDp]×[hDp]: the same names as the gallery
     * and the editor; today's times (in any of its forms) are «مواقيت اليوم».
     */
    fun designName(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): String =
        if (style.layout != WidgetStyle.LAYOUT_AUTO && fitsOnHome(ctx, style, style.layout, wDp, hDp))
            EXTRA_LAYOUTS[style.layout] ?: t("مواقيت اليوم")
        else t("مواقيت اليوم")

    /** Whether design [layout] fits a widget of [wDp]×[hDp] once on the home screen. */
    fun fitsOnHome(ctx: Context, style: WidgetStyle, layout: Int, wDp: Int, hDp: Int): Boolean {
        if (layout == WidgetStyle.LAYOUT_AUTO) return true
        val (w, h) = innerSize(ctx, style.copy(layout = layout), wDp, hDp)
        return extraLayoutSuits(layout, w, h)
    }

    fun build(
        ctx: Context,
        style: WidgetStyle,
        wDp: Int,
        hDp: Int,
        imageFile: File,
        /** false for previews inside the app, where the fonts work without drawing a picture. */
        forHomeScreen: Boolean = true,
        /** false when the launcher's real size may differ from [wDp]×[hDp] (no exact sizes). */
        exactSize: Boolean = true,
        /** The home screen's clear margin; the editor asks for it too, so what it shows is what is placed. */
        margin: Boolean = forHomeScreen,
        /** Shows the iqama bar as it is between an adhan and its iqama, for whoever is editing it. */
        sampleIqama: Boolean = false,
        /** Shows the note of a recommended fast on any day, for the same reason. */
        sampleFast: Boolean = false,
    ): RemoteViews {
        // On the home screen the launcher rounds the widget's corners over ours; a small clear
        // margin keeps that rounding off the drawn border and cut corners. Not in-app previews,
        // whose taps are matched to positions — but they show the design the home screen will
        // (one that only fits without the margin falls back there as it does on the home screen).
        val inset = if (margin) BackgroundRenderer.clipInsetDp(ctx, style) else 0
        val innerW = (wDp - 2 * inset).coerceAtLeast(1)
        val innerH = (hDp - 2 * inset).coerceAtLeast(1)
        @Suppress("NAME_SHADOWING")
        val style = if (!forHomeScreen) placed(ctx, style, wDp, hDp) else style
        val suits = extraLayoutSuits(style.layout, innerW, innerH)
        // An ornamented background waits until the text is placed, so the ornament can leave the
        // words clear ([WidgetOutline.maskOrnament]; a widget drawn as one picture does it first).
        // The text outline, and a chosen font on designs with no picture of their own: a widget
        // drawn as one picture has both already, Naqsh draws its own; live views get their
        // text drawn into their background picture (the home screen can't use the app's fonts, nor
        // the Quran's own, whatever the widget's font).
        val fontText = suits && (style.layout in QURAN_DESIGNS || style.layout in FONT_PASS && FontCatalog.byKey(fontKey(ctx, style)) != null)
        // And a long text of a chosen size: the launcher would fit it to its box whatever the choice.
        val sizedText = suits && exactSize && style.textScale != 100 && style.layout in MAIN_TEXT_DESIGNS
        val behind = forHomeScreen && (style.textOutline > 0 || fontText || sizedText) && style.layout != WidgetStyle.LAYOUT_NAQSH
        // The Quran's text goes into the picture whatever the size: live, a home screen shows it in the
        // phone's font, where the marks written for the Hafs font ([HafsText]) read as other marks.
        val drawnQuran = suits && style.layout in QURAN_DESIGNS
        BackgroundRenderer.deferOrnament.set(true)
        // That background picture replaces the plain one: the plain one is held back, not sent too.
        BackgroundRenderer.deferAny.set(behind)
        BackgroundRenderer.pending.set(null)
        var background: android.graphics.Bitmap? = null
        val views = try {
            buildViews(ctx, style, innerW, innerH, imageFile, forHomeScreen, sampleIqama, sampleFast).also {
                // The general size and weight for designs whose text sizes are fixed in their builder:
                // before the ornament is cleared round the words, which they move.
                if (suits && style.layout in FIXED_TEXT) WidgetText.applySizeAndWeight(ctx, it, style, innerW, innerH)
                // Not the exact size (the picture is stretched to the launcher's own): wider round the letters.
                background = WidgetOutline.maskOrnament(
                    ctx, it, style, reachDp = if (forHomeScreen && !exactSize) 12f else 6f,
                    apply = !(behind && it.layoutId != R.layout.widget_bitmap),
                )
            }
        } finally {
            BackgroundRenderer.deferOrnament.set(false)
            BackgroundRenderer.deferAny.set(false)
            BackgroundRenderer.pending.set(null)
        }
        return views.apply {
            if (behind && layoutId != R.layout.widget_bitmap) {
                // The letters go into the stretched picture only where its size is exact (the Quran's always).
                val whole = WidgetOutline.addBehind(ctx, this, style, innerW, innerH, bake = exactSize || drawnQuran, background = background)
                // Only the Haram photo's text has a shadow, and only the widget's own tap: a picture says it all.
                if (whole != null && style.layout == WidgetStyle.LAYOUT_MOSQUE) return framed(ctx, picture(ctx, whole, homeTap(ctx, style)), inset)
            }
            framed(ctx, this, inset)
        }
    }

    /** The widget as [whole]'s picture alone, opened by [open]. */
    private fun picture(ctx: Context, whole: WidgetOutline.Whole, open: PendingIntent) =
        RemoteViews(ctx.packageName, R.layout.widget_bitmap).apply {
            setViewVisibility(R.id.countdown, View.GONE)
            setViewVisibility(R.id.dhikrTap, View.GONE)
            setImageViewBitmap(R.id.image, whole.picture)
            setContentDescription(R.id.image, whole.spoken)
            setOnClickPendingIntent(android.R.id.background, open)
        }

    /** [rv] in the app's direction, [inset] dp clear of the widget's edges. */
    private fun framed(ctx: Context, rv: RemoteViews, inset: Int): RemoteViews {
        return rv.apply {
            setInt(android.R.id.background, "setLayoutDirection", L.direction)
            // Said when 0 too: a home screen may reuse the previous drawing's views, with its margin.
            val px = (inset * ctx.resources.displayMetrics.density).roundToInt()
            setViewPadding(android.R.id.background, px, px, px, px)
        }
    }

    /** [style] as the home screen draws it: a design with no room there gives way to the automatic one. */
    fun placed(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): WidgetStyle =
        // The arrangements of today's times (strip, row, list…) choose for themselves ([kindFor]).
        if (style.layout in LAYOUT_OF.values || fitsOnHome(ctx, style, style.layout, wDp, hDp)) style else style.copy(layout = WidgetStyle.LAYOUT_AUTO)

    private fun buildViews(
        ctx: Context,
        style: WidgetStyle,
        wDp: Int,
        hDp: Int,
        imageFile: File,
        forHomeScreen: Boolean,
        sampleIqama: Boolean = false,
        sampleFast: Boolean = false,
    ): RemoteViews {
        val kind = kindFor(style, wDp, hDp)
        val visualLayout = style.layout.takeIf { extraLayoutSuits(it, wDp, hDp) } ?: WidgetStyle.LAYOUT_AUTO
        if (visualLayout == WidgetStyle.LAYOUT_HIJRI_CALENDAR || visualLayout == WidgetStyle.LAYOUT_CALENDAR_SUMMARY) {
            return buildMonthStrip(ctx, style, wDp, hDp, imageFile)
        }
        if (visualLayout == WidgetStyle.LAYOUT_RAMADAN) return buildRamadan(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_FRIDAY) return buildFriday(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_QIBLA) return buildQibla(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_AYAH) return buildAyah(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_WEEK) return buildWeek(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_DAY_PROGRESS) return buildDayProgress(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_SEASON) return buildSeason(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_PARENTS) return buildParents(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_QURAN_PROGRESS) return buildQuranProgress(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_DHIKR_COUNTER) return buildDhikrCounter(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_PRAYER_LOG) return buildPrayerLog(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_WEEK_STATS) return buildWeekStats(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_SUNNAH) return buildSunnah(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_DAILY_SUNNAH) return buildDailySunnah(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_WORLD) return buildWorld(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_TRAVEL) return buildTravel(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_WEATHER) return buildWeather(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_MOSQUE) return buildMosque(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_HORIZONTAL) return buildHorizontal(ctx, style, wDp, hDp, imageFile)
        if (visualLayout == WidgetStyle.LAYOUT_NAQSH) return buildNaqsh(ctx, style, wDp, hDp, imageFile)
        val renderKind = drawnKind(style, wDp, hDp)
        val mithana = visualLayout in WidgetStyle.MITHANA
        val systemFont = when (renderKind) {
            Kind.STRIP -> R.layout.widget_strip
            Kind.SMALL -> R.layout.widget_small
            Kind.ROW -> R.layout.widget_row
            Kind.LIST -> R.layout.widget_list
            Kind.LARGE -> R.layout.widget_large
        }
        // A widget can't be handed a font, so each font has its own copy of the layouts.
        val font = FontCatalog.byKey(fontKey(ctx, style))
        val extraIndex = when (visualLayout) {
            WidgetStyle.LAYOUT_TIMELINE -> 5
            WidgetStyle.LAYOUT_FOCUS -> 6
            WidgetStyle.LAYOUT_CARDS -> 7
            WidgetStyle.LAYOUT_SPLIT -> 8
            WidgetStyle.LAYOUT_DHIKR -> 9
            WidgetStyle.LAYOUT_MINIMAL -> 10
            else -> renderKind.ordinal
        }
        val layout = when (visualLayout) {
            WidgetStyle.LAYOUT_TIMELINE -> if (font == null) R.layout.widget_timeline else font.layouts.getOrNull(extraIndex) ?: R.layout.widget_timeline
            WidgetStyle.LAYOUT_FOCUS -> if (font == null) R.layout.widget_focus else font.layouts.getOrNull(extraIndex) ?: R.layout.widget_focus
            WidgetStyle.LAYOUT_CARDS -> if (font == null) R.layout.widget_cards else font.layouts.getOrNull(extraIndex) ?: R.layout.widget_cards
            WidgetStyle.LAYOUT_SPLIT -> if (font == null) R.layout.widget_split else font.layouts.getOrNull(extraIndex) ?: R.layout.widget_split
            WidgetStyle.LAYOUT_DHIKR -> if (font == null) R.layout.widget_dhikr else font.layouts.getOrNull(extraIndex) ?: R.layout.widget_dhikr
            WidgetStyle.LAYOUT_MINIMAL -> if (font == null) R.layout.widget_minimal else font.layouts.getOrNull(extraIndex) ?: R.layout.widget_minimal
            // «تصاميم مِئذنة» have one layout each; a chosen font is set on their text when drawn (see [flatten]).
            WidgetStyle.LAYOUT_M_BOARD -> R.layout.widget_m_board
            WidgetStyle.LAYOUT_M_SEAL -> R.layout.widget_m_seal
            WidgetStyle.LAYOUT_M_FRIEZE -> R.layout.widget_m_frieze
            WidgetStyle.LAYOUT_M_DHIKR -> R.layout.widget_m_dhikr
            else -> font?.layouts?.getOrNull(extraIndex) ?: systemFont
        }
        val rv = RemoteViews(ctx.packageName, layout)
        // On Android 7 the copies' own fonts aren't loaded either ([applyMithanaFont]).
        mithanaFace.set(if ((mithana || Build.VERSION.SDK_INT < 26) && font != null) runCatching { ResourcesCompat.getFont(ctx, font.font) }.getOrNull() else null)
        rv.setImageViewBitmap(R.id.bg, BackgroundRenderer.render(ctx, style, imageFile, wDp, hDp))
        if (!mithana && (renderKind == Kind.LIST || renderKind == Kind.LARGE)) ornamentStrip(ctx, rv, style, wDp, hDp, minH = 230)

        val loc = AppPrefs.location(ctx)
        val today = LocalDate.now(loc.zoneId)
        val next = PrayerRepo.next(ctx)
        val now = System.currentTimeMillis()

        val text = style.textColor
        val subText = ColorUtils.setAlphaComponent(text, 0xB3)
        val accent = style.accentColor

        fun setText(id: Int, raw: String, emphasis: Boolean = false) =
            rv.setTextViewText(id, styled(convertDigits(raw, style.digits), style, emphasis, phoneFont = font == null))
        fun visible(id: Int, show: Boolean) = rv.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
        fun time(millis: Long) = PrayerRepo.formatTime(ctx, millis, style.showAmPm)

        // Chronometer counts down live on the home screen without waking the app every second.
        rv.setChronometer(R.id.next_countdown, SystemClock.elapsedRealtime() + (next.millis - now), null, style.showCountdown)
        rv.setChronometerCountDown(R.id.next_countdown, true)
        // Held by the side next to its label («الظهر بعد» before it): a home screen whose own
        // digits come out wider than the room measured for them (seen on One UI with Arabic-Indic
        // digits) then spills them away from the label, never over it. Absolute sides, since digits
        // alone give the text no direction of its own. Before Android 12 a text view refuses this
        // from a widget, and the whole widget with it.
        if (Build.VERSION.SDK_INT >= 31) {
            rv.setInt(
                R.id.next_countdown, "setGravity",
                (if (L.direction == View.LAYOUT_DIRECTION_RTL) android.view.Gravity.RIGHT else android.view.Gravity.LEFT) or
                    android.view.Gravity.CENTER_VERTICAL,
            )
        }
        rv.setTextColor(R.id.next_countdown, accent)
        visible(R.id.next_countdown, style.showCountdown)

        setText(R.id.header_title, loc.name, emphasis = true)
        rv.setTextColor(R.id.header_title, text)
        rv.setTextColor(R.id.header_date, subText)
        rv.setTextColor(R.id.next_label, subText)

        val nextName = PrayerRepo.name(next.index, next.date)
        val numbers = style.numbersColor()
        val sizes = mutableMapOf<Int, Float>()
        val userScale = style.textScale / 100f
        val cellCount = if (style.showSunrise) 6 else 5
        val tw = timeWidth(style)
        val fast = if (!style.showFast) null else fastNote(ctx, loc, today) ?: if (sampleFast) true to t("من الأيام البيض") else null

        // A dhikr where the widget has room for one; it takes this share of the height, and the
        // rest of the text is fitted to what is left ([hT]).
        // «ذكر الوقت» is the dhikr itself (all of its height); the frieze has no room for one.
        var dhikrH = when {
            visualLayout == WidgetStyle.LAYOUT_M_DHIKR -> hDp
            visualLayout == WidgetStyle.LAYOUT_M_FRIEZE -> 0
            style.showDhikr || style.footer != WidgetStyle.FOOTER_NONE -> dhikrHeight(visualLayout, renderKind, wDp, hDp)
            else -> 0
        }
        // The optional bottom line can be a dhikr, the Hijri date, or the next prayer.
        val maxDhikr = if (dhikrH == DHIKR_LINE) WidgetDhikr.SHORT else Int.MAX_VALUE
        var dhikr = when {
            dhikrH <= 0 -> null
            visualLayout == WidgetStyle.LAYOUT_M_DHIKR -> WidgetDhikr.at(ctx, now, Int.MAX_VALUE, style.dhikrIndex)
            style.footer == WidgetStyle.FOOTER_HIJRI ->
                WidgetDhikr.Dhikr(Hijri.format(today, loc.zoneId, withYear = false), t("التاريخ الهجري"))
            style.footer == WidgetStyle.FOOTER_NEXT ->
                WidgetDhikr.Dhikr("${nextName} ${time(next.millis)}", t("الصلاة القادمة"))
            style.footer == WidgetStyle.FOOTER_WEATHER ->
                WidgetDhikr.Dhikr(weatherText(ctx, style) ?: "🌡️ —", t("الطقس"))
            // The bar takes the iqama bar's place below, not the dhikr's box.
            style.footer == WidgetStyle.FOOTER_PROGRESS -> null
            style.footer == WidgetStyle.FOOTER_DHIKR || style.showDhikr ->
                WidgetDhikr.at(ctx, now, maxDhikr, style.dhikrIndex)
            else -> null
        }
        // Between an adhan and its iqama (not on the one-line strip, nor a very small widget).
        val window = when {
            !showsIqamaBar(style, wDp, hDp) -> null
            sampleIqama -> PrayerRepo.currentIqama(ctx, now) ?: PrayerRepo.IqamaWindow(next.index, now - 9 * 60_000, now + 11 * 60_000)
            else -> PrayerRepo.currentIqama(ctx, now)
        }
        // The wide layout keeps its countdown in the header line: when the iqama bar would leave
        // no room for that line, the dhikr waits until the iqama instead.
        if (kind == Kind.ROW && visualLayout != WidgetStyle.LAYOUT_M_DHIKR && dhikr != null && window != null && hDp - dhikrH - 26 < ROW_HEADER_MIN) dhikr = null
        if (dhikr == null) dhikrH = 0
        // «شريط التقدم»: always there, except while an iqama is awaited (its own bar shows then).
        val between = window == null && showsProgress(style, wDp, hDp)
        visible(R.id.iqama_box, window != null || between)
        // The bar's own height is set on Android 12+ (taller with the names drawn in it).
        val sizedBar = Build.VERSION.SDK_INT >= 31
        // The height the bar's box takes under the cells, with its margin (it grows with its text).
        var barDp = 26f
        if (window != null) {
            val mins = ((window.iqama - now + 59_999) / 60_000).toInt().coerceAtLeast(1)
            visible(R.id.iqama_text, true)
            setText(
                R.id.iqama_text,
                t("إقامة {0} {1} · باقي {2}", PrayerRepo.name(window.index, today), time(window.iqama), AlertPrefs.minutesText(mins)),
            )
            rv.setTextColor(R.id.iqama_text, subText)
            val sp = 12f * style.sizeIqama / 100f * style.textScale / 100f
            rv.setTextViewTextSize(R.id.iqama_text, TypedValue.COMPLEX_UNIT_SP, sp)
            // A larger line takes its extra height from the text above it.
            barDp += ((sp - 12f) * 1.3f).coerceAtLeast(0f)
            val done = ((now - window.adhan).toFloat() / (window.iqama - window.adhan).coerceAtLeast(1)).coerceIn(0f, 1f)
            if (sizedBar) {
                // Back to the plain bar's size (a home screen may reuse the views of «شريط التقدم»).
                rv.setViewLayoutHeight(R.id.iqama_bar, 5f, TypedValue.COMPLEX_UNIT_DIP)
                rv.setViewLayoutWidth(R.id.iqama_bar, android.view.ViewGroup.LayoutParams.MATCH_PARENT.toFloat(), TypedValue.COMPLEX_UNIT_PX)
            }
            rv.setImageViewBitmap(R.id.iqama_bar, iqamaBar(ctx, wDp, done, accent, text, fromRight = L.rtl))
        } else if (between) {
            val start = PrayerRepo.previousMillis(ctx, next)
            val done = ((now - start).toFloat() / (next.millis - start).coerceAtLeast(1)).coerceIn(0f, 1f)
            val prevName = previousName(ctx, next)
            val sp = 11f * style.sizeIqama / 100f * style.textScale / 100f
            if (sizedBar) {
                // The two names at the bar's ends, drawn with it in the widget's own font.
                visible(R.id.iqama_text, false)
                val face = font?.let { runCatching { ResourcesCompat.getFont(ctx, it.font) }.getOrNull() }
                val (bmp, hBar) = progressBar(
                    ctx, wDp, done, accent, subText, prevName, nextName, sp, face,
                    if (style.textOutline > 0) style.textOutline.coerceIn(1, 5) else 0, style.outlineColorFor(WidgetStyle.OUTLINE_IQAMA),
                )
                // Exactly the picture's size: fitXY would otherwise stretch the names with it.
                rv.setViewLayoutHeight(R.id.iqama_bar, hBar, TypedValue.COMPLEX_UNIT_DIP)
                rv.setViewLayoutWidth(R.id.iqama_bar, bmp.width / ctx.resources.displayMetrics.density, TypedValue.COMPLEX_UNIT_DIP)
                rv.setImageViewBitmap(R.id.iqama_bar, bmp)
                barDp = hBar + 4f
            } else {
                visible(R.id.iqama_text, true)
                setText(R.id.iqama_text, if (L.rtl) "$prevName ← $nextName" else "$prevName → $nextName")
                rv.setTextColor(R.id.iqama_text, subText)
                rv.setTextViewTextSize(R.id.iqama_text, TypedValue.COMPLEX_UNIT_SP, sp)
                rv.setImageViewBitmap(R.id.iqama_bar, iqamaBar(ctx, wDp, done, accent, text, fromRight = L.rtl))
                barDp = (sp * 1.3f + 13f).coerceAtLeast(26f)
            }
        }
        val hT = (hDp - dhikrH - if (window != null || between) barDp.toInt() else 0)
            .coerceAtLeast(40)
        visible(R.id.dhikr_box, dhikr != null)
        if (dhikr != null && visualLayout != WidgetStyle.LAYOUT_M_DHIKR) rv.setInt(R.id.dhikr_box, "setBackgroundResource", if (style.cut) R.drawable.dhikr_bg_cut else R.drawable.dhikr_bg)
        var dhikrTap: PendingIntent? = null
        if (dhikr != null) {
            setText(R.id.dhikr, dhikr.text)
            rv.setInt(R.id.dhikr, "setMaxLines", if (visualLayout == WidgetStyle.LAYOUT_M_DHIKR) 6 else if (dhikrH == DHIKR_LINE && wDp >= WIDE_DP) 1 else 4)
            rv.setTextColor(R.id.dhikr, text)
            rv.setTextViewTextSize(R.id.dhikr, TypedValue.COMPLEX_UNIT_SP, 14f * style.sizeDhikr / 100f)
            val nextDua = PendingIntent.getBroadcast(
                ctx, style.widgetId * 100 + 2,
                Intent(ctx, PrayerWidgetProvider::class.java)
                    .setAction(PrayerWidgetProvider.ACTION_NEXT_DHIKR)
                    .putExtra(PrayerWidgetProvider.EXTRA_ID, style.widgetId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // «ذكر الوقت» always shows a dhikr, whatever its bottom-line choice.
            if (visualLayout == WidgetStyle.LAYOUT_M_DHIKR || style.footer == WidgetStyle.FOOTER_NONE || style.footer == WidgetStyle.FOOTER_DHIKR) {
                rv.setOnClickPendingIntent(R.id.dhikr, nextDua)
                rv.setOnClickPendingIntent(R.id.dhikr_box, nextDua)
                dhikrTap = nextDua
            } else {
                // Said here too: a home screen may reuse the views of a drawing with a dhikr, and its tap.
                val home = homeTap(ctx, style)
                rv.setOnClickPendingIntent(R.id.dhikr, home)
                rv.setOnClickPendingIntent(R.id.dhikr_box, home)
            }
        }

        /**
         * Each layout lists its text at base size; then one scale is picked that is the
         * user's choice but never bigger than what fits the widget's height and width.
         */
        fun applyScale(base: Map<Int, Float>, natural: Float, fitH: Float, fitW: Float) {
            val scale = min(natural * userScale, min(fitH, fitW)).coerceAtLeast(0.4f)
            // A row of times narrows every size with it; its names and small lines are shorter than
            // the times and stay readable (the fitting passes below still guard the edges).
            val floor = if (renderKind == Kind.ROW) READABLE * min(1f, userScale) else 0f
            base.forEach { (id, sp) -> sizes[id] = if (id == TIME[0]) sp * scale else maxOf(sp * scale, min(sp, floor)) }
        }

        when (renderKind) {
            Kind.SMALL -> {
                // Keep enabled information visible; the final fit pass shrinks it for this size.
                val showCity = style.showCity
                val showLabel = true
                val dateParts = buildList {
                    if (style.showHijri) add(Hijri.format(today, loc.zoneId, withYear = false))
                    if (style.showGregorian) add(PrayerRepo.gregorian(today))
                    if (style.showWeather) weatherText(ctx, style)?.let { add(it) }
                }
                val showDate = dateParts.isNotEmpty()

                visible(R.id.header_title, showCity)
                visible(R.id.next_label, showLabel)
                visible(R.id.header_date, showDate)
                setText(R.id.next_label, t("الصلاة القادمة"))
                setText(R.id.next_name, nextName, emphasis = true)
                setText(R.id.next_time, time(next.millis))
                setText(R.id.header_date, dateParts.joinToString(" · "))
                rv.setTextColor(R.id.next_name, text)
                rv.setTextColor(R.id.next_time, numbers)

                val base = buildMap {
                    if (showCity) put(R.id.header_title, 12f)
                    if (showLabel) put(R.id.next_label, 11f)
                    put(R.id.next_name, 24f)
                    put(R.id.next_time, 16f)
                    if (style.showCountdown) put(R.id.next_countdown, 14f)
                    if (showDate) put(R.id.header_date, 10f)
                }
                val room = hT - 16f - 3f * (base.size - 1)
                val widest = maxOf(24f * 3.6f, 16f * tw, 14f * 4.4f)
                applyScale(
                    base,
                    natural = (min(wDp, hT) / 150f).coerceIn(0.6f, 1.35f),
                    fitH = room / (base.values.sum() * LINE),
                    fitW = (wDp - 20f) / widest,
                )
            }
            Kind.STRIP -> {
                setText(R.id.next_name, nextName, emphasis = true)
                setText(R.id.next_time, time(next.millis))
                rv.setTextColor(R.id.next_name, text)
                rv.setTextColor(R.id.next_time, numbers)
                val pairW = stripPair(style)
                val counts = style.showCountdown && stripCounts(style, wDp)
                if (!counts) visible(R.id.next_countdown, false)
                val lineW = pairW + if (counts) 12f + 14f * 4.4f else 0f
                applyScale(
                    mapOf(R.id.next_name to 16f, R.id.next_time to 14f, R.id.next_countdown to 14f),
                    natural = min(hT / 70f, wDp / 220f).coerceIn(0.6f, 1.3f),
                    fitH = (hT - 8f) / (16f * LINE),
                    fitW = (wDp - 28f) / lineW,
                )
            }
            Kind.LARGE -> {
                fillHeader(rv, style, loc, today, ::setText, ::visible, weatherText(ctx, style), fast?.let { (evening, names) -> if (evening) t("صيام غدًا: {0}", names) else t("صيام اليوم: {0}", names) })
                val hasHeader = style.showCity || style.showHijri || style.showGregorian || style.showWeather || fast != null
                val showHeader = hasHeader
                val showLabel = true
                visible(R.id.header, showHeader)
                visible(R.id.next_label, showLabel)
                setText(R.id.next_label, t("الصلاة القادمة"))
                setText(R.id.next_name, nextName, emphasis = true)
                setText(R.id.next_time, time(next.millis))
                rv.setTextColor(R.id.next_name, text)
                rv.setTextColor(R.id.next_time, accent)

                val base = buildMap {
                    put(R.id.header_title, 15f)
                    put(R.id.header_date, 11f)
                    put(R.id.next_label, 11f)
                    put(R.id.next_name, 26f)
                    put(R.id.next_time, 16f)
                    put(R.id.next_countdown, 24f)
                    put(NAME[0], 12f)
                    put(TIME[0], 15f)
                }
                // Height at scale 1: header + label + name row (the countdown is beside it) + two grid rows.
                val textH = (if (showHeader) 26f else 0f) + (if (showLabel) 11f else 0f) + 26f + 2 * (12f + 15f)
                val gaps = 26f + 14f + 3f * 3
                val cellW = (wDp - 32f) / 3
                val nextW = 26f * 3.6f + 8f + 16f * tw + if (style.showCountdown) 8f + 24f * 4.4f else 0f
                applyScale(
                    base,
                    natural = min(wDp / 330f, hT / 300f).coerceIn(0.75f, 1.35f),
                    fitH = (hT - gaps) / (textH * LINE),
                    fitW = min((wDp - 36f) / nextW, cellW / maxOf(15f * tw, 12f * 3.6f)),
                )
                val s = sizes.getValue(NAME[0]) / 12f
                fillCells(ctx, rv, style, today, next, sizes, 12f * s, 15f * s, ::setText, ::time, visualLayout)
            }
            Kind.ROW, Kind.LIST -> {
                // What the design draws (the board is a row even at a list's size), not the size's own kind.
                val list = renderKind == Kind.LIST
                if (visualLayout == WidgetStyle.LAYOUT_MINIMAL || visualLayout == WidgetStyle.LAYOUT_M_FRIEZE || visualLayout == WidgetStyle.LAYOUT_M_DHIKR) {
                    visible(R.id.header_title, false)
                    visible(R.id.header_date, false)
                } else {
                    fillHeader(rv, style, loc, today, ::setText, ::visible, weatherText(ctx, style), fast?.let { (evening, names) -> if (evening) t("صيام غدًا: {0}", names) else t("صيام اليوم: {0}", names) }, cityLine = !dateOnly(visualLayout))
                }

                if (style.showCountdown) {
                    setText(R.id.next_label, t("{0} بعد", nextName))
                } else {
                    setText(R.id.next_label, t("القادمة: {0} {1}", nextName, time(next.millis)), emphasis = true)
                    rv.setTextColor(R.id.next_label, accent)
                }
                // A 1-row-high widget only has room for the times.
                val showHeader = list || hDp >= ROW_HEADER_MIN
                if (!list) visible(R.id.header, showHeader)
                // One home-screen row high: the cells' own margins give way to the times.
                val tight = !list && !mithana && hDp < 75
                if (!list && !mithana) {
                    val pad = ((if (tight) 2 else 6) * ctx.resources.displayMetrics.density).roundToInt()
                    CELL.forEach { rv.setViewPadding(it, 0, pad, 0, pad) }
                }

                val nameSp = if (list) 14f else 12f
                val timeSp = if (list) 15f else 14f
                val base = mapOf(
                    R.id.header_title to if (list) 15f else 14f,
                    R.id.header_date to 11f,
                    R.id.next_label to if (style.showCountdown) 11f else 13f,
                    R.id.next_countdown to 16f,
                    NAME[0] to nameSp,
                    TIME[0] to timeSp,
                )
                val headerH = if (showHeader) 26f else 0f
                val fitH = if (list) {
                    (hT - 24f) / ((headerH + cellCount * timeSp) * LINE)
                } else {
                    (hT - 20f - (if (tight) 3f else 12f) - if (showHeader) 6f else 0f) / ((headerH + nameSp + timeSp) * LINE)
                }
                val fitW = if (list) {
                    (wDp - 44f) / (nameSp * 3.6f + 12f + timeSp * tw)
                } else {
                    ((wDp - 28f) / cellCount) / maxOf(timeSp * tw, nameSp * 3.6f)
                }
                applyScale(
                    base,
                    natural = (if (list) min(hT / 300f, wDp / 220f) else min(wDp / 330f, hT / 110f))
                        .coerceIn(0.7f, 1.35f),
                    fitH = fitH,
                    fitW = fitW,
                )
                fillCells(ctx, rv, style, today, next, sizes, sizes.getValue(NAME[0]), sizes.getValue(TIME[0]), ::setText, ::time, visualLayout)
            }
        }
        // A focused sun row: keep only sunrise and sunset from the six cells.
        if (visualLayout == WidgetStyle.LAYOUT_SUN) {
            val times = PrayerRepo.timesFor(ctx, today)
            listOf(0, 2, 3, 5).forEach { visible(CELL[it], false) }
            visible(CELL[1], true)
            visible(CELL[4], true)
            setText(NAME[1], t("الشروق"), next.index == 1)
            setText(TIME[1], time(times[1]), true)
            setText(NAME[4], t("الغروب"), isNextPrayerCell(4, next.index, style.highlight))
            setText(TIME[4], time(times[4]), true)
            for (i in intArrayOf(1, 4)) {
                val marked = isNextPrayerCell(i, next.index, style.highlight)
                rv.setTextColor(NAME[i], if (marked) accent else subText)
                rv.setTextColor(TIME[i], if (marked) accent else numbers)
            }
            val nameSize = sizes[NAME[0]] ?: 12f
            val timeSize = sizes[TIME[0]] ?: 14f
            sizes[NAME[1]] = nameSize
            sizes[TIME[1]] = timeSize
            sizes[NAME[4]] = nameSize
            sizes[TIME[4]] = timeSize
        }
        if (mithana) decorateMithana(ctx, rv, style, visualLayout, wDp, hDp, nextName, next.millis, sizes, ::setText, ::visible, ::time)

        // The user's size for each part comes on top of the fitted size.
        val part = buildMap {
            listOf(R.id.header_title, R.id.header_date).forEach { put(it, style.sizeHeader) }
            listOf(R.id.next_label, R.id.next_name, R.id.next_time).forEach { put(it, style.sizeNext) }
            put(R.id.next_countdown, style.sizeCountdown)
            NAME.forEach { put(it, style.sizeNames) }
            TIME.forEach { put(it, style.sizeTimes) }
        }
        sizes.forEach { (id, sp) ->
            rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp * (part[id] ?: 100) / 100f)
        }

        val open = homeTap(ctx, style)
        rv.setOnClickPendingIntent(android.R.id.background, open)
        // Preserve every enabled item if a user enlarges a text part; shrink text to fit instead.
        val stillTooBig = fitContentToHeight(ctx, rv, wDp, hDp)
        // And no text runs past the widget's sides (a big part on a narrow widget).
        fitWidths(
            ctx, rv, wDp, hDp,
            sameLine = (renderKind == Kind.LARGE && visualLayout != WidgetStyle.LAYOUT_SPLIT) || renderKind == Kind.STRIP,
            dates = if (renderKind == Kind.SMALL || renderKind == Kind.STRIP) emptyList() else
                shorterDates(
                    style, loc, today, fast?.let { (evening, _) -> if (evening) t("صيام غدًا") else t("صيام اليوم") },
                    weather = if (style.showWeather && !(style.showCity && !dateOnly(visualLayout))) weatherText(ctx, style) else null,
                )
                    .map { styled(convertDigits(it, style.digits), style, false, phoneFont = font == null) },
        )
        WidgetText.keepWhole(ctx, rv, style, wDp, hDp)
        // Drawn as a picture, the dhikr keeps its tap through an invisible area laid over it; that
        // needs Android 12 to place it, so older phones keep the live views (and the phone's font).
        if (dhikrTap != null && Build.VERSION.SDK_INT < 31) return rv
        // A dhikr of a chosen size is drawn in the app too: the launcher would fit it to its box
        // whatever the choice ([applyDhikrSize]).
        val dhikrSized = dhikr != null && style.sizeDhikr != 100
        if (!forHomeScreen || (font == null && !stillTooBig && !dhikrSized)) return rv
        WidgetOutline.maskOrnament(ctx, rv, style)
        return flatten(ctx, style, rv, wDp, hDp, next.millis - now, open, dhikrTap) ?: rv
    }

    /**
     * What «تصاميم مِئذنة» add on top of the compact row: the board's zellige strip and its
     * date-only header, the eight-point star with the next prayer (seal, dhikr of the hour), the
     * frieze's small stars, all in the widget's own colours and sized to the widget.
     */
    private fun decorateMithana(
        ctx: Context,
        rv: RemoteViews,
        style: WidgetStyle,
        layout: Int,
        wDp: Int,
        hDp: Int,
        nextName: String,
        nextMillis: Long,
        sizes: MutableMap<Int, Float>,
        setText: (Int, String, Boolean) -> Unit,
        visible: (Int, Boolean) -> Unit,
        time: (Long) -> String,
    ) {
        val accent = style.accentColor
        // The board and the seal show the date only; the city is in the app.
        visible(R.id.header_title, false)
        if (layout == WidgetStyle.LAYOUT_M_FRIEZE || layout == WidgetStyle.LAYOUT_M_DHIKR) visible(R.id.header, false)
        if (layout == WidgetStyle.LAYOUT_M_BOARD || layout == WidgetStyle.LAYOUT_M_DHIKR) {
            rv.setImageViewBitmap(R.id.m_strip, zelligeStrip(ctx, wDp, ColorUtils.setAlphaComponent(accent, 0x99)))
        }
        // The tiles take some of each cell's width: their text a little smaller, so «11:38 ص» fits.
        if (layout == WidgetStyle.LAYOUT_M_BOARD || layout == WidgetStyle.LAYOUT_M_FRIEZE) {
            TIME.forEach { id -> sizes[id]?.let { sizes[id] = it * 0.86f } }
            NAME.forEach { id -> sizes[id]?.let { sizes[id] = maxOf(it * 0.86f, min(it, READABLE)) } }
        }
        if (layout == WidgetStyle.LAYOUT_M_FRIEZE) {
            val joint = ColorUtils.setAlphaComponent(style.numbersColor(), 0x8C)
            listOf(R.id.m_joint0, R.id.m_joint1, R.id.m_joint2, R.id.m_joint3, R.id.m_joint4)
                .forEach { rv.setInt(it, "setColorFilter", joint) }
            // Without sunrise, the star after it goes too (one star between each two tiles).
            visible(R.id.m_joint1, style.showSunrise)
        }
        if (layout == WidgetStyle.LAYOUT_M_SEAL || layout == WidgetStyle.LAYOUT_M_DHIKR) {
            visible(R.id.next_label, false)
            setText(R.id.next_name, nextName, true)
            setText(R.id.next_time, time(nextMillis), true)
            // The star is as tall as the widget allows, never more than a third of its width.
            val star = minOf(hDp - 16, (wDp * 0.34f).toInt()).coerceIn(64, 150)
            // The filled seal of the atlas (2026-12-02) in the widget's accent, its text light or
            // dark to read on it.
            val onSeal = if (ColorUtils.calculateLuminance(accent) > 0.4) 0xFF08211F.toInt() else android.graphics.Color.WHITE
            rv.setTextColor(R.id.next_name, onSeal)
            rv.setTextColor(R.id.next_time, onSeal)
            rv.setTextColor(R.id.next_countdown, onSeal)
            visible(R.id.m_star_line, false)
            rv.setImageViewBitmap(R.id.m_star_fill, sealBitmap(ctx, star, accent, style.numbersColor()))
            if (Build.VERSION.SDK_INT >= 31) {
                rv.setViewLayoutWidth(R.id.m_seal, star.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
                rv.setViewLayoutHeight(R.id.m_seal, star.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            }
            val k = (if (Build.VERSION.SDK_INT >= 31) star else 96) / 96f * style.textScale / 100f
            sizes[R.id.next_name] = 15f * k
            sizes[R.id.next_time] = 13f * k
            sizes[R.id.next_countdown] = 11f * k
        }
    }

    /**
     * The dhikr fits itself to its box (between 8 and 30 sp), which used to override the size
     * chosen for it. 100% is as big as fits (up to 30 sp); more lets it grow further where there is
     * room, less makes it that much smaller than what fits. It still
     * shrinks to fit a small box. A home-screen widget whose dhikr size is changed is drawn in
     * the app for this ([build]), as the launcher can't be told.
     */
    fun applyDhikrSize(root: View, style: WidgetStyle) {
        val tv = root.findViewById<android.widget.TextView>(R.id.dhikr) ?: return
        if (androidx.core.widget.TextViewCompat.getAutoSizeTextType(tv) == androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE) return
        val pct = style.sizeDhikr
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(tv, 8, dhikrMaxSp(pct.coerceAtLeast(100)), 1, TypedValue.COMPLEX_UNIT_SP)
        if (pct >= 100) return
        // Smaller than what fills its box, whatever that is for this dhikr: a lower limit alone
        // changed nothing where the text was already under it (2026-12-24). Its box stays as it is.
        tv.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                if (r <= l || b <= t) return
                tv.removeOnLayoutChangeListener(this)
                val least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8f, tv.resources.displayMetrics)
                // The one size it may have, taken at once: setTextSize here would leave the text with no
                // layout (a second pass skips it), and the ornament would run behind its words.
                val px = maxOf(least, tv.textSize * pct / 100f).roundToInt()
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithPresetSizes(tv, intArrayOf(px), TypedValue.COMPLEX_UNIT_PX)
            }
        })
    }

    /** Whether the general size can reach [MAIN_TEXT] here: before Android 8 it doesn't fit itself, and later it has to be drawn in the app, at an exact size. */
    fun sizesMainText(ctx: Context) = Build.VERSION.SDK_INT < 26 ||
        supportsExactWidgetSizes(AppPrefs.legacyWidgetCompatibility(ctx), Build.VERSION.SDK_INT)

    /** The general size on a [MAIN_TEXT], as [applyDhikrSize]: above 100% it may grow further where there is room, below it is that much smaller than what fits. */
    private fun applyMainTextSize(ctx: Context, root: View, style: WidgetStyle) {
        val pct = style.textScale.coerceIn(50, 200)
        if (pct == 100 || !sizesMainText(ctx)) return
        val tv = MAIN_TEXT.firstNotNullOfOrNull { root.findViewById<android.widget.TextView>(it) } ?: return
        if (androidx.core.widget.TextViewCompat.getAutoSizeTextType(tv) == androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE) return
        if (pct > 100) {
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                tv,
                androidx.core.widget.TextViewCompat.getAutoSizeMinTextSize(tv),
                androidx.core.widget.TextViewCompat.getAutoSizeMaxTextSize(tv) * pct / 100,
                androidx.core.widget.TextViewCompat.getAutoSizeStepGranularity(tv).coerceAtLeast(1),
                TypedValue.COMPLEX_UNIT_PX,
            )
            return
        }
        tv.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                if (r <= l || b <= t) return
                tv.removeOnLayoutChangeListener(this)
                val least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8f, tv.resources.displayMetrics)
                // The one size it may have, taken at once: it is laid out again here.
                val px = maxOf(least, tv.textSize * pct / 100f).roundToInt()
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithPresetSizes(tv, intArrayOf(px), TypedValue.COMPLEX_UNIT_PX)
            }
        })
    }

    /** The largest the dhikr may grow, in sp, for the chosen size (percent). */
    fun dhikrMaxSp(sizePercent: Int): Int = (30 * sizePercent / 100).coerceIn(9, 90)

    /**
     * Which widget's font [applyMithanaFont] sets next: the widget being built on this thread
     * (redraws run on the main thread and in the background at once, each with its own).
     */
    private val mithanaFace = ThreadLocal<Typeface?>()

    /**
     * «تصاميم مِئذنة» have no copy per font: their text takes the widget's font where they are
     * laid out in the app (the fitting passes, the picture for the home screen, the preview).
     */
    fun applyMithanaFont(ctx: Context, root: View, style: WidgetStyle? = null, sdk: Int = Build.VERSION.SDK_INT) {
        // Everywhere the widget is laid out in the app, its dhikr also takes the chosen size, and its long text.
        if (style != null) {
            applyDhikrSize(root, style)
            applyMainTextSize(ctx, root, style)
        }
        // Android 7 takes a layout's "@font/…" for the name of a phone font and shows the phone's own
        // (font resources in layouts are of Android 8): there every design's font, and the Quran's, is set here.
        val setsAll = sdk < 26
        if (setsAll) QURAN_TEXT.firstNotNullOfOrNull { root.findViewById<android.widget.TextView>(it) }?.let { tv ->
            runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()?.let { tv.typeface = it }
        }
        val mithanaRoot = root.findViewById<View>(R.id.m_strip) != null || root.findViewById<View>(R.id.m_seal) != null ||
            root.findViewById<View>(R.id.m_joint0) != null
        // The designs with their own fixed layout (Ramadan, the calendars…) take the font the same way.
        if (!setsAll && !mithanaRoot && (style == null || style.layout !in FONT_PASS)) return
        val face = if (style != null) {
            FontCatalog.byKey(fontKey(ctx, style))?.let { runCatching { ResourcesCompat.getFont(ctx, it.font) }.getOrNull() }
        } else {
            mithanaFace.get()
        } ?: return
        fun walk(v: View) {
            if (v is android.widget.TextView) {
                if (v.id !in QURAN_TEXT) v.typeface = Typeface.create(face, v.typeface?.style ?: Typeface.NORMAL)
            } else if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
    }

    /** Width (dp) from which a one-line dhikr is kept to one line. */
    private const val WIDE_DP = 250

    /**
     * The zellige strip under a widget's title: shown while the ornament is (see
     * [BackgroundRenderer.drawsOrnament]) and the widget is at least [minH] dp tall.
     */
    private fun ornamentStrip(ctx: Context, rv: RemoteViews, style: WidgetStyle, wDp: Int, hDp: Int, minH: Int = 120) {
        val show = BackgroundRenderer.drawsOrnament(style) && hDp >= minH
        if (show) rv.setImageViewBitmap(R.id.orn_strip, starStrip(ctx, wDp - 32, ColorUtils.setAlphaComponent(style.accentColor, 0x99)))
        rv.setViewVisibility(R.id.orn_strip, if (show) View.VISIBLE else View.GONE)
    }

    /** A progress bar in the widget's own colours (Android 12+; older home screens keep the app's gold). */
    private fun bar(rv: RemoteViews, id: Int, permille: Int, style: WidgetStyle) {
        rv.setProgressBar(id, 1000, permille, false)
        if (Build.VERSION.SDK_INT < 31) return
        rv.setColorStateList(id, "setProgressTintList", android.content.res.ColorStateList.valueOf(style.numbersColor()))
        rv.setColorStateList(
            id, "setProgressBackgroundTintList",
            android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(style.textColor, 0x33)),
        )
    }

    /** The thin line between the columns of a wide layout, in the text colour. */
    private fun columnRule(rv: RemoteViews, id: Int, style: WidgetStyle) =
        rv.setInt(id, "setBackgroundColor", ColorUtils.setAlphaComponent(style.textColor, 0x40))

    /**
     * The filled eight-point seal of the approved atlas (2026-12-02), [sizeDp] square: a star in
     * [jade] edged darker, a gold petal on each point and an octagon heart. Drawn in the atlas's
     * 128 units.
     */
    private fun sealBitmap(ctx: Context, sizeDp: Int, jade: Int, gold: Int): Bitmap {
        // Capped: it travels in the widget's RemoteViews with the ornament's bitmaps, and a large
        // one can make the launcher drop the update (384 px ≈ 0.6 MB; fitCenter scales it).
        val px = (sizeDp * ctx.resources.displayMetrics.density).toInt().coerceIn(16, 384)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(px / 128f, px / 128f)
        val metal = ColorUtils.blendARGB(gold, 0xFFFFE3A3.toInt(), 0.45f)
        val edge = ColorUtils.blendARGB(jade, 0xFF0F3F3B.toInt(), 0.3f)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        fun shape(p: android.graphics.Path, inside: Int?, rim: Int, width: Float, alpha: Int = 255) {
            if (inside != null) { fill.color = inside; c.drawPath(p, fill) }
            line.color = rim; line.alpha = alpha; line.strokeWidth = width; c.drawPath(p, line)
        }
        shape(ZelligeArt.star(64f, 64f, 8, 62f, 46f), edge, edge, 1.2f)
        shape(ZelligeArt.star(64f, 64f, 8, 59.8f, 44.4f), jade, metal, 1.35f)
        val petal = ZelligeArt.svg("M64 7Q65 12 68.4 16.4Q66 17.8 64 20.6Q62 17.8 59.6 16.4Q63 12 64 7Z")
        val vein = ZelligeArt.svg("M64 11.9v5.2")
        val curls = ZelligeArt.svg("M46.5 22.2Q50.8 22.8 55.6 20.6M72.4 20.6Q77.2 22.8 81.5 22.2")
        for (i in 0 until 8) {
            c.save()
            c.rotate(45f * i, 64f, 64f)
            fill.color = metal
            c.drawPath(petal, fill)
            shape(vein, null, edge, 0.95f)
            shape(curls, null, metal, 0.9f, 204)
            c.restore()
        }
        val heart = ZelligeArt.octagon(64f, 64f, 39.8f)
        shape(heart, jade, edge, 2f)
        shape(heart, null, android.graphics.Color.WHITE, 0.7f, 122)
        return bmp
    }

    /** The ornament strip under a widget's title, 10 dp tall (see [waveStrip]). */
    private fun starStrip(ctx: Context, wDp: Int, color: Int): Bitmap = waveStrip(ctx, wDp, 10, color)

    /** The same strip, 9 dp tall, for «تصاميم مِئذنة». */
    private fun zelligeStrip(ctx: Context, wDp: Int, color: Int): Bitmap = waveStrip(ctx, wDp, 9, color)

    /**
     * The widget title strip the user drew (2026-12-02, `art/widget-strip.svg`): two waves crossing
     * each other on each side, a seed then two pearls on their humps, a leaf where they end, and an
     * eight-point star of two rounded squares in the middle. In the drawing's units (7 tall); each
     * side has as many whole humps as fit, so nothing is ever cut at the ends.
     */
    private fun waveStrip(ctx: Context, wDp: Int, hDp: Int, color: Int): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val w = (wDp.coerceAtLeast(40) * d).toInt()
        val h = (hDp * d).toInt().coerceAtLeast(4)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = h / 7f
        c.scale(s, s)
        val width = w / s
        val cx = width / 2
        c.translate(0f, 3.5f)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val hump = 7.812f
        val leaf = 4.53f
        // As many whole humps as fit (none on a very narrow strip, where only the star and, if
        // they fit, the leaves show), so nothing runs past the ends.
        val humps = ((cx - 5.1f - leaf - 1f) / hump).toInt().coerceAtLeast(0)
        val leaves = cx >= 5.1f + leaf + 0.5f
        val length = humps * hump
        val leafPath = android.graphics.Path().apply {
            moveTo(0f, 0f)
            cubicTo(1.08f, -0.01f, 1.42f, -0.82f, 2.42f, -0.82f)
            cubicTo(3.32f, -0.82f, 4.02f, -0.23f, 4.39f, -0.08f)
            quadTo(4.53f, 0f, 4.39f, 0.08f)
            cubicTo(4.02f, 0.23f, 3.32f, 0.82f, 2.42f, 0.82f)
            cubicTo(1.42f, 0.82f, 1.08f, 0.01f, 0f, 0f)
            close()
        }
        for (side in intArrayOf(1, -1)) {
            c.save()
            c.translate(cx + side * 5.1f, 0f)
            c.scale(side.toFloat(), 1f)
            line.strokeWidth = 0.74f
            for (first in floatArrayOf(1f, -1f)) {
                val wave = android.graphics.Path().apply { moveTo(0f, 0f) }
                for (i in 0 until humps) {
                    val x = i * hump
                    val y = if (i % 2 == 0) first else -first
                    wave.cubicTo(x + 1.302f, 0.97f * y, x + 2.604f, 1.94f * y, x + 3.906f, 1.94f * y)
                    wave.cubicTo(x + 5.208f, 1.94f * y, x + 6.51f, 0.97f * y, x + hump, 0f)
                }
                if (humps > 0) c.drawPath(wave, line)
            }
            for (i in 0 until humps) {
                val x = 3.906f + i * hump
                if (i % 3 == 0) c.drawOval(x - 0.97f, -0.57f, x + 0.97f, 0.57f, fill) else c.drawCircle(x, 0f, 0.51f, fill)
            }
            c.translate(length, 0f)
            if (leaves) c.drawPath(leafPath, fill)
            c.restore()
        }
        // The star: two rounded squares a quarter turn apart, a small turned square at its heart.
        line.strokeWidth = 0.58f
        val square = android.graphics.RectF(-2.04f, -2.04f, 2.04f, 2.04f)
        c.translate(cx, 0f)
        c.drawRoundRect(square, 0.34f, 0.34f, line)
        c.rotate(45f)
        c.drawRoundRect(square, 0.34f, 0.34f, line)
        c.drawRoundRect(android.graphics.RectF(-0.66f, -0.66f, 0.66f, 0.66f), 0.23f, 0.23f, fill)
        return bmp
    }

    /** Height (dp) the wide layout needs to show its header line, with the countdown. */
    private const val ROW_HEADER_MIN = 105

    /** The smallest size (sp) the small lines are drawn at, where they fit. */
    private const val READABLE = 9f

    /**
     * The wait from adhan to iqama as a thin rounded bar: [done] (0..1) filled in [fill] from the
     * start side (the right in Arabic and Urdu, [fromRight]), the rest a faint track of [ink].
     */
    private fun iqamaBar(ctx: Context, wDp: Int, done: Float, fill: Int, ink: Int, fromRight: Boolean): android.graphics.Bitmap {
        val d = ctx.resources.displayMetrics.density
        val w = ((wDp - 32) * d).toInt().coerceAtLeast(8)
        val h = (5 * d).toInt().coerceAtLeast(2)
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val r = h / 2f
        p.color = ColorUtils.setAlphaComponent(ink, 0x40)
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, p)
        p.color = fill
        val filled = (w * done).coerceAtLeast(h.toFloat())
        if (fromRight) c.drawRoundRect(w - filled, 0f, w.toFloat(), h.toFloat(), r, r, p)
        else c.drawRoundRect(0f, 0f, filled, h.toFloat(), r, r, p)
        return bmp
    }

    /** The name of the prayer before [next] (sunrise skipped), as [PrayerRepo.previousMillis] counts it. */
    private fun previousName(ctx: Context, next: PrayerRepo.Next): String {
        val prev = (next.index - 1 downTo 0).firstOrNull { it != PrayerCalculator.SUNRISE }
        return if (prev != null) PrayerRepo.name(prev, next.date)
        else PrayerRepo.name(PrayerCalculator.ISHA, next.date.minusDays(1))
    }

    /**
     * «شريط التقدم»: the prayer that passed at the bar's start, the next one at its end (in the
     * accent), and the bar under them, filled by [done] from the start — the right in Arabic and
     * Urdu. Returns the picture and its height in dp. [sp] is the names' size; [face] their font;
     * [outline] the line round their letters in dp (0 = none), as [WidgetOutline] draws the other texts'.
     */
    private fun progressBar(
        ctx: Context, wDp: Int, done: Float, fill: Int, ink: Int,
        prevName: String, nextName: String, sp: Float, face: Typeface?,
        outline: Int = 0, outlineColor: Int = 0,
    ): Pair<android.graphics.Bitmap, Float> {
        val d = ctx.resources.displayMetrics.density
        val line = outline * d
        val w = ((wDp - 32) * d).toInt().coerceAtLeast(8)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.typeface = face ?: Typeface.DEFAULT
        p.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, ctx.resources.displayMetrics)
        val fm = p.fontMetrics
        val textH = fm.descent - fm.ascent + 2 * line
        val gap = 3 * d
        val barH = (5 * d).coerceAtLeast(2f)
        val h = (textH + gap + barH).toInt() + 1
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val rtl = L.rtl
        val baseline = line - fm.ascent
        // Each name keeps to its own half, shortened with «…» if the widget is narrow.
        val half = w / 2f - 4 * d - 2 * line
        fun fit(s: String) = android.text.TextUtils.ellipsize(s, android.text.TextPaint(p), half, android.text.TextUtils.TruncateAt.END).toString()
        fun name(s: String, color: Int, atRight: Boolean) {
            val x = if (atRight) w - p.measureText(s) - line else line
            if (line > 0) {
                p.style = android.graphics.Paint.Style.STROKE
                p.strokeJoin = android.graphics.Paint.Join.ROUND
                p.strokeWidth = line * 2
                p.color = outlineColor
                c.drawText(s, x, baseline, p)
                p.style = android.graphics.Paint.Style.FILL
            }
            p.color = color
            c.drawText(s, x, baseline, p)
        }
        p.isFakeBoldText = false
        name(fit(prevName), ink, atRight = rtl)
        p.isFakeBoldText = face == null
        name(fit(nextName), fill, atRight = !rtl)
        val top = textH + gap
        val r = barH / 2f
        p.color = ColorUtils.setAlphaComponent(ink, 0x40)
        c.drawRoundRect(0f, top, w.toFloat(), top + barH, r, r, p)
        p.color = fill
        val filled = (w * done).coerceAtLeast(barH)
        if (rtl) c.drawRoundRect(w - filled, top, w.toFloat(), top + barH, r, r, p)
        else c.drawRoundRect(0f, top, filled, top + barH, r, r, p)
        return bmp to h / d
    }

    /** The smallest height a shown dhikr needs (two short lines), in dp. */
    private const val DHIKR_MIN = DHIKR_LINE - 4

    /**
     * Height the widget's content needs at width [wPx]. The dhikr fills what the rest leaves, so
     * it counts at its smallest height.
     */
    private fun neededHeight(root: View, wPx: Int, density: Float): Int {
        if (root !is android.view.ViewGroup) return 0
        val dhikr = root.findViewById<View>(R.id.dhikr_box)
        val dhikrShown = dhikr != null && dhikr.visibility == View.VISIBLE
        if (dhikrShown) dhikr.visibility = View.GONE
        var most = 0
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is android.widget.ImageView) continue
            child.measure(
                View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            most = maxOf(most, child.measuredHeight + root.paddingTop + root.paddingBottom)
        }
        val dhikrRoom = if (dhikrShown) ((DHIKR_MIN + 6) * density).toInt() else 0
        val seal = root.findViewById<View>(R.id.m_seal)
        if (seal == null || dhikr == null) most += dhikrRoom else {
            // Beside the star: the column of text is as tall as the widget, so its own need is
            // measured by itself (a row leaves a full-height child out of its height).
            val column = dhikr.parent as View
            column.measure(
                View.MeasureSpec.makeMeasureSpec(column.measuredWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            val around = column.parent as View
            most = maxOf(seal.measuredHeight, column.measuredHeight + dhikrRoom) + around.paddingTop + around.paddingBottom
        }
        if (dhikrShown) dhikr!!.visibility = View.VISIBLE
        return most
    }

    /**
     * Shrinks text uniformly until all visible content fits. Returns true if the final drawing
     * still needs proportional scaling in [flatten].
     */
    private fun fitContentToHeight(ctx: Context, rv: RemoteViews, wDp: Int, hDp: Int): Boolean = runCatching {
        val density = ctx.resources.displayMetrics.density
        val wPx = (wDp * density).toInt().coerceAtLeast(1)
        val hPx = (hDp * density).toInt().coerceAtLeast(1)
        // Laid out in the app's language, like the home screen will show it (see [build]).
        val root = rv.apply(ctx.applicationContext, android.widget.FrameLayout(ctx.applicationContext)).also { it.layoutDirection = L.direction }
        applyMithanaFont(ctx, root)
        fun needed() = neededHeight(root, wPx, density)
        // A custom size should never make a different enabled part disappear.
        var tries = 0
        while (needed() > hPx && tries++ < 4) {
            val k = hPx.toFloat() / needed() * 0.97f
            val texts = ArrayList<android.widget.TextView>()
            fun collect(v: View) {
                if (v is android.widget.TextView) texts += v
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
            }
            collect(root)
            for (t in texts) {
                if (t.id == View.NO_ID || t.id == R.id.dhikr) continue
                val px = t.textSize * k
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
                rv.setTextViewTextSize(t.id, TypedValue.COMPLEX_UNIT_PX, px)
            }
        }
        needed() > hPx
    }.getOrDefault(false)

    /** Texts that sit side by side on one line: they shrink together, so they stay in proportion. */
    private val SAME_LINE = intArrayOf(R.id.next_name, R.id.next_time, R.id.next_countdown)

    /**
     * Lays the widget out at its real size and shrinks any text wider than its place: the next
     * prayer's line as one when [sameLine], every other text on its own. The dhikr fits itself.
     */
    private fun fitWidths(
        ctx: Context, rv: RemoteViews, wDp: Int, hDp: Int, sameLine: Boolean,
        /** [text] as this widget writes it (its digits and weight), and the date line's shorter forms. */
        dates: List<CharSequence> = emptyList(),
        /** For the designs whose font is only set where they are laid out ([FONT_PASS]). */
        style: WidgetStyle? = null,
    ) = runCatching {
        val density = ctx.resources.displayMetrics.density
        val wPx = (wDp * density).toInt().coerceAtLeast(1)
        val hPx = (hDp * density).toInt().coerceAtLeast(1)
        // Laid out in the app's language, like the home screen will show it (see [build]).
        val root = rv.apply(ctx.applicationContext, android.widget.FrameLayout(ctx.applicationContext)).also { it.layoutDirection = L.direction }
        applyMithanaFont(ctx, root, style)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, wPx, hPx)
        val inner = wPx - (8 * density).toInt()  // the widget's own edge, at least
        fun shown(v: View): Boolean {
            var p: View? = v
            while (p != null && p !== root) {
                if (p.visibility != View.VISIBLE) return false
                p = p.parent as? View
            }
            return true
        }
        fun need(t: android.widget.TextView) =
            // As it is drawn, bold words included.
            android.text.Layout.getDesiredWidth(t.text, t.paint) + t.totalPaddingLeft + t.totalPaddingRight
        // The next prayer's line (large and strip layouts): name, time and countdown share the width.
        val line = SAME_LINE.toList().mapNotNull { root.findViewById<android.widget.TextView>(it) }.filter(::shown)
        if (sameLine && line.size > 1) {
            val total = line.sumOf { need(it).toDouble() }.toFloat() + 24 * density
            val room = inner - (28 * density)
            if (total > room) {
                val k = room / total
                line.forEach { rv.setTextViewTextSize(it.id, TypedValue.COMPLEX_UNIT_PX, it.textSize * k) }
            }
        }
        // Everything else on its own.
        val all = ArrayList<android.widget.TextView>()
        fun collect(v: View) {
            if (v is android.widget.TextView) all += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
        }
        collect(root)
        for (t in all) {
            if (t.id == R.id.dhikr || t.id in SAME_LINE || t.id == View.NO_ID || !shown(t) || t.width <= 0) continue
            var n = need(t)
            var width = t.width
            // The board writes the date on the countdown's line: only what the others leave is its room.
            val row = t.parent as? android.widget.LinearLayout
            if (t.id == R.id.header_date && row != null && row.orientation == android.widget.LinearLayout.HORIZONTAL &&
                (0 until row.childCount).any { row.getChildAt(it).id == R.id.next_countdown }
            ) {
                val others = (0 until row.childCount).map { row.getChildAt(it) }
                    .filter { it !== t && it is android.widget.TextView && it.visibility == View.VISIBLE }
                    .sumOf { need(it as android.widget.TextView).toDouble() }.toInt()
                width = (row.width - row.paddingLeft - row.paddingRight - others - (18 * density).toInt()).coerceAtLeast(1)
            }
            if (t.id == R.id.header_date && n * READABLE * density > t.textSize * (width + 1) && n > width + 1) {
                // Too long to be read at this width: a shorter date instead of a tiny one.
                for (d in dates) {
                    t.text = d
                    rv.setTextViewText(t.id, d)
                    n = need(t)
                    if (n * READABLE * density <= t.textSize * (width + 1)) break
                }
            }
            // A line a hair too wide for its place wraps, and its last word is lost.
            val lost = t.maxLines == 1 && t.layout?.let { it.lineCount > 1 || it.getLineEnd(it.lineCount - 1) < t.text.length } == true
            if (n > width + 1 || lost) {
                // Only the letters shrink, not the padding: counted in, the last word («PM») still wrapped away.
                val padding = t.totalPaddingLeft + t.totalPaddingRight
                val k = (width - padding) / (n - padding).coerceAtLeast(1f)
                if (k > 0f) rv.setTextViewTextSize(t.id, TypedValue.COMPLEX_UNIT_PX, t.textSize * min(1f, k) * 0.96f)
            }
        }
    }

    /**
     * Home screens build widgets in a restricted context where text ignores the app's own
     * fonts, so a widget with a chosen font is drawn here as one picture. The countdown is laid
     * over it live (in the phone's font) at the same place.
     */
    /** The visible words of a laid-out widget, in reading order, for a screen reader. */
    internal fun spoken(v: View): String {
        if (v.visibility != View.VISIBLE) return ""
        if (v is android.widget.TextView) return v.text?.toString()?.trim().orEmpty()
        if (v !is android.view.ViewGroup) return ""
        return (0 until v.childCount).map { spoken(v.getChildAt(it)) }.filter { it.isNotEmpty() }.joinToString("، ")
    }

    private fun flatten(
        ctx: Context,
        style: WidgetStyle,
        rv: RemoteViews,
        wDp: Int,
        hDp: Int,
        untilNext: Long,
        open: PendingIntent,
        /** The dhikr's "next" tap, kept over its place in the picture (Android 12+). */
        dhikrTap: PendingIntent? = null,
    ): RemoteViews? = runCatching {
        val density = ctx.resources.displayMetrics.density
        val wPx = (wDp * density).toInt().coerceAtLeast(1)
        val hPx = (hDp * density).toInt().coerceAtLeast(1)
        // Laid out in the app's language, like the home screen will show it (see [build]).
        val root = rv.apply(ctx.applicationContext, android.widget.FrameLayout(ctx.applicationContext)).also { it.layoutDirection = L.direction }
        applyMithanaFont(ctx, root)
        applyDhikrSize(root, style)
        // Fonts with tall lines can need more height than the sizes were fitted for: then the
        // widget is drawn on a proportionally bigger canvas, which the home screen shrinks to fit.
        val needed = maxOf(hPx, neededHeight(root, wPx, density))
        val k = (needed.toFloat() / hPx).coerceIn(1f, 1.6f)
        val canvasW = (wPx * k).toInt()
        val canvasH = (hPx * k).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(canvasW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(canvasH, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, canvasW, canvasH)

        val out = RemoteViews(ctx.packageName, R.layout.widget_bitmap)
        val cd = root.findViewById<android.widget.TextView>(R.id.next_countdown)
        // isShown would be false here (the views aren't on screen), so check each parent instead.
        var countdownVisible = cd != null
        var p: View? = cd
        while (countdownVisible && p != null && p !== root) {
            countdownVisible = p.visibility == View.VISIBLE
            p = p.parent as? View
        }
        if (cd != null && countdownVisible) {
            var x = 0
            var y = 0
            var v: View = cd
            while (v !== root) {
                x += v.left
                y += v.top
                v = v.parent as View
            }
            val textLeft = (cd.layout?.getLineLeft(0)?.toInt() ?: 0) + cd.compoundPaddingLeft
            val textRight = (cd.layout?.getLineRight(0)?.toInt() ?: cd.width) + cd.compoundPaddingLeft
            val top = y + ((cd.height - cd.lineHeight) / 2).coerceAtLeast(0)
            cd.visibility = View.INVISIBLE
            out.setViewVisibility(R.id.countdown, View.VISIBLE)
            out.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + untilNext, null, true)
            out.setChronometerCountDown(R.id.countdown, true)
            out.setTextColor(R.id.countdown, cd.currentTextColor)
            out.setTextViewTextSize(R.id.countdown, TypedValue.COMPLEX_UNIT_PX, cd.textSize / k)
            // The home screen draws it in its own font and digits, often wider than here. It is
            // held by the side next to its label («العشاء بعد» before it), so any extra width goes
            // into the free space after it, never over the label: its right edge in Arabic and
            // Urdu, its left edge in left-to-right languages. A countdown with no room on its left
            // (the last thing on a row, at the widget's edge) keeps its left edge, so it isn't cut off.
            val roomLeft = x + textLeft
            if (L.direction == View.LAYOUT_DIRECTION_RTL && roomLeft >= (textRight - textLeft) / 2) {
                out.setInt(R.id.countdownBox, "setGravity", android.view.Gravity.RIGHT or android.view.Gravity.TOP)
                out.setViewPadding(R.id.countdownBox, 0, (top / k).toInt(), ((canvasW - x - textRight) / k).toInt().coerceAtLeast(0), 0)
            } else {
                out.setInt(R.id.countdownBox, "setGravity", android.view.Gravity.LEFT or android.view.Gravity.TOP)
                out.setViewPadding(R.id.countdownBox, ((x + textLeft) / k).toInt(), (top / k).toInt(), 0, 0)
            }
        } else {
            // Said every time: a home screen may reuse the previous drawing's views, and an
            // overlay left on from it would show an old countdown over the picture.
            out.setViewVisibility(R.id.countdown, View.GONE)
        }
        val box = root.findViewById<View>(R.id.dhikr_box)
        if (dhikrTap != null && box != null && box.visibility == View.VISIBLE && Build.VERSION.SDK_INT >= 31) {
            var x = 0
            var y = 0
            var v: View = box
            while (v !== root) {
                x += v.left
                y += v.top
                v = v.parent as View
            }
            // The picture is shrunk by [k] to the widget; the tap area is placed in dp.
            fun dp(px: Int) = px / k / density
            out.setViewVisibility(R.id.dhikrTap, View.VISIBLE)
            out.setViewLayoutWidth(R.id.dhikrTap, dp(box.width), TypedValue.COMPLEX_UNIT_DIP)
            out.setViewLayoutHeight(R.id.dhikrTap, dp(box.height), TypedValue.COMPLEX_UNIT_DIP)
            out.setViewLayoutMargin(R.id.dhikrTap, RemoteViews.MARGIN_LEFT, dp(x), TypedValue.COMPLEX_UNIT_DIP)
            out.setViewLayoutMargin(R.id.dhikrTap, RemoteViews.MARGIN_TOP, dp(y), TypedValue.COMPLEX_UNIT_DIP)
            out.setOnClickPendingIntent(R.id.dhikrTap, dhikrTap)
        } else {
            out.setViewVisibility(R.id.dhikrTap, View.GONE)
        }
        val bmp = android.graphics.Bitmap.createBitmap(canvasW, canvasH, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        root.draw(canvas)
        WidgetOutline.draw(root, canvas, style, density, refill = true)
        // Handed over at the widget's own size: a bigger canvas ([k]) would only be shrunk by the
        // home screen, and could pass the memory it allows a widget's pictures. A very large widget
        // is handed over smaller still ([BackgroundRenderer.pictureScale]); the home screen stretches it.
        val fit = BackgroundRenderer.pictureScale(ctx, wPx, hPx)
        val outW = (wPx * fit).toInt().coerceAtLeast(1)
        val outH = (hPx * fit).toInt().coerceAtLeast(1)
        val picture = if (outW != canvasW || outH != canvasH) {
            android.graphics.Bitmap.createScaledBitmap(bmp, outW, outH, true).also { if (it !== bmp) bmp.recycle() }
        } else bmp
        out.setImageViewBitmap(R.id.image, picture)
        out.setContentDescription(R.id.image, spoken(root).take(400))
        out.setOnClickPendingIntent(android.R.id.background, open)
        out
    }.getOrNull()

    private fun buildRamadan(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildFriday(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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
    private fun contentFits(root: android.view.ViewGroup): Boolean = runCatching {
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

    private fun buildQibla(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildAyah(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildWeek(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildDayProgress(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildSeason(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildParents(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildQuranProgress(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildDhikrCounter(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildPrayerLog(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildSunnah(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildDailySunnah(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildWeekStats(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    /** The world clock's two cities beside the user's own: each one's name and time zone. */
    fun worldCities(ctx: Context, style: WidgetStyle): List<Pair<String, java.time.ZoneId>> {
        // Before Android 13 the app's language reaches its screens only, not a widget's redraw.
        val own = ctx.createConfigurationContext(android.content.res.Configuration().apply { setLocale(L.locale) })
        return listOf(style.worldCity1 to R.string.ui_145, style.worldCity2 to R.string.ui_146).map { (kept, name) ->
            WidgetStyle.cityOf(kept) ?: (own.getString(name) to java.time.ZoneId.of("Asia/Riyadh"))
        }
    }

    private fun buildWorld(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    /** A mosque widget set to one of the two Harams: its photo changes every hour. */
    fun showsHaramPhoto(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): Boolean =
        style.layout == WidgetStyle.LAYOUT_MOSQUE && extraLayoutSuits(style.layout, wDp, hDp) &&
            Imams.haramOf(AppPrefs.mosqueName(ctx)) != null

    /** The season card, whose text follows the hour of the day ([seasonChange]). */
    fun showsSeason(style: WidgetStyle, wDp: Int, hDp: Int): Boolean = drawnLayout(style, wDp, hDp) == WidgetStyle.LAYOUT_SEASON

    /** The rawatib card, which names the sunnah of now ([Sunnah.nextChange]). */
    fun showsSunnah(style: WidgetStyle, wDp: Int, hDp: Int): Boolean = drawnLayout(style, wDp, hDp) == WidgetStyle.LAYOUT_SUNNAH

    /** When the season card next changes between two prayers: the last third of the night, or an hour before Maghrib. */
    fun seasonChange(ctx: Context, now: Long): Long {
        val today = LocalDate.now(AppPrefs.location(ctx).zoneId)
        val times = PrayerRepo.timesFor(ctx, today)
        fun third(maghrib: Long, fajr: Long) = fajr - (fajr - maghrib) / 3
        return listOf(
            third(PrayerRepo.timesFor(ctx, today.minusDays(1))[PrayerCalculator.MAGHRIB], times[PrayerCalculator.FAJR]),
            times[PrayerCalculator.MAGHRIB] - 3_600_000L,
            third(times[PrayerCalculator.MAGHRIB], PrayerRepo.timesFor(ctx, today.plusDays(1))[PrayerCalculator.FAJR]),
        ).filter { it > now }.minOrNull() ?: Long.MAX_VALUE
    }

    fun showsWorldClock(style: WidgetStyle, wDp: Int, hDp: Int): Boolean =
        style.layout == WidgetStyle.LAYOUT_WORLD && extraLayoutSuits(style.layout, wDp, hDp)

    /** Whether the widget shows the weather (so it needs the reading kept fresh). */
    fun showsWeather(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
        val suits = extraLayoutSuits(style.layout, wDp, hDp)
        return when {
            style.layout == WidgetStyle.LAYOUT_WEATHER && suits -> true
            // Naqsh has its own weather in its bottom line (the general switch isn't used there).
            style.layout == WidgetStyle.LAYOUT_NAQSH && suits -> style.showNaqshDetails && style.showNaqshWeather
            else -> style.showWeather && editorCaps(style, wDp, hDp).weather ||
                (style.footer == WidgetStyle.FOOTER_WEATHER && showsBottomLine(style, wDp, hDp))
        }
    }

    /**
     * Naqsh needs a redraw each minute only for what changes each minute: its clock, or the time
     * left to the next prayer; a fixed prayer time changes at the prayer anyway.
     */
    fun showsNaqshClock(style: WidgetStyle, wDp: Int, hDp: Int): Boolean =
        style.layout == WidgetStyle.LAYOUT_NAQSH && extraLayoutSuits(style.layout, wDp, hDp) &&
            (style.naqshClockShow || (style.showNaqshNext && style.naqshNextMode == WidgetStyle.NAQSH_NEXT_LEFT))

    /** The two-cities widget: it changes at the second city's prayers too. */
    fun showsTravel(style: WidgetStyle, wDp: Int, hDp: Int): Boolean =
        style.layout == WidgetStyle.LAYOUT_TRAVEL && extraLayoutSuits(style.layout, wDp, hDp)

    /** The compact weather string shown by the optional weather line/header. */
    private fun weatherText(ctx: Context, style: WidgetStyle): String? {
        val report = WeatherRepo.cached(ctx) ?: return null
        return "${WeatherRepo.emoji(ctx, report.code)} \u2066${convertDigits(report.temp.toString(), style.digits)}°\u2069"
    }

    /** The city's line in the designs that have one ([CITY_LINE]): the city and the weather, as switched on. */
    private fun cityText(ctx: Context, style: WidgetStyle): String = listOfNotNull(
        AppPrefs.location(ctx).name.takeIf { style.showCity },
        if (style.showWeather) weatherText(ctx, style) else null,
    ).joinToString(" · ")

    private fun weatherSuffix(ctx: Context, style: WidgetStyle): String =
        if (style.showWeather) weatherText(ctx, style)?.let { " · $it" }.orEmpty() else ""

    private fun buildTravel(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    /** The accents a widget has before one is picked: a plain style's, and the app's own look by day and night. */
    private val DEFAULT_ACCENTS by lazy { setOf(WidgetStyle().accentColor, Presets.MITHANA_LIGHT.accentColor, Presets.MITHANA_DARK.accentColor) }

    private fun buildWeather(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
        val report = WeatherRepo.cached(ctx)
        // The weather's own colour, until the user picks one (or takes the time of day's).
        val wstyle = if (report != null && style.accentColor in DEFAULT_ACCENTS) style.copy(accentColor = WeatherRepo.accent(report.code, report.temp)) else style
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

    private fun buildMosque(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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

    private fun buildHorizontal(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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
    private fun buildNaqsh(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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
    private fun buildMonthStrip(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, imageFile: File): RemoteViews {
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
     * A reminder of a recommended fast: today's before Maghrib, tomorrow's after it (the night to
     * intend it). Only the special days (Arafah, Tasu'a, Ashura, the white days…), not every
     * Monday and Thursday.
     */
    private fun fastNote(ctx: Context, loc: LocationInfo, today: LocalDate): Pair<Boolean, String>? {
        val maghrib = runCatching { PrayerRepo.timesFor(ctx, today)[PrayerCalculator.MAGHRIB] }.getOrNull() ?: return null
        val evening = System.currentTimeMillis() >= maghrib
        val day = if (evening) today.plusDays(1) else today
        val weekly = setOf(t("الاثنين"), t("الخميس"))
        val names = Fasting.reasons(day, loc.zoneId).filter { it !in weekly }
        if (names.isEmpty()) return null
        return evening to names.joinToString(" · ")
    }

    /** Today as the text taps count it: the app's own city's day. */
    fun textToday(ctx: Context): Long = LocalDate.now(AppPrefs.location(ctx).zoneId).toEpochDay()

    /** How many texts on from the day's own one the widget's taps have moved today (0 on a new day). */
    fun textOffset(ctx: Context, style: WidgetStyle): Int =
        if (style.textDay == textToday(ctx)) style.textIndex.coerceAtLeast(0) else 0

    /**
     * A tap on the text itself ([ids]) shows the next one, whatever the widget-tap setting; the
     * rest of the widget keeps its own tap. Placed widgets only (the editor's preview has no id).
     */
    private fun nextTextTap(ctx: Context, style: WidgetStyle, rv: RemoteViews, vararg ids: Int) {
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
    private fun parentsDua(ctx: Context, offset: Int): String? {
        val all = parentsDuas ?: runCatching {
            ctx.assets.open("widget_parents.txt").bufferedReader().readLines()
                .mapNotNull { line -> line.split('\t').firstOrNull()?.takeIf { it.isNotBlank() }?.let { HafsText.convert(it) } }
        }.getOrDefault(emptyList()).also { parentsDuas = it }
        if (all.isEmpty()) return null
        return all[Math.floorMod(offset, all.size)]
    }

    /**
     * A tap on the widget: the app's home page, this widget's own settings, or nothing, as chosen
     * in the Widgets tab. «لا شيء» is a broadcast the provider ignores, so the widget's own
     * buttons (next dhikr, tasbeeh, logging…) keep working and nothing opens. [page]: the app's
     * page this design is about, opened in the home page's place.
     */
    private fun homeTap(ctx: Context, style: WidgetStyle, page: PendingIntent? = null): PendingIntent {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        if (AppPrefs.widgetTap(ctx) == AppPrefs.TAP_NONE) {
            return PendingIntent.getBroadcast(
                ctx, 41_000,
                Intent(ctx, PrayerWidgetProvider::class.java).setAction(PrayerWidgetProvider.ACTION_NO_TAP),
                flags,
            )
        }
        if (AppPrefs.widgetTap(ctx) == AppPrefs.TAP_WIDGET && style.widgetId > 0) {
            val intent = Intent(ctx, WidgetConfigActivity::class.java)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, style.widgetId)
                // One pending intent per widget.
                .setData(android.net.Uri.parse("mithana://widget/${style.widgetId}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            return PendingIntent.getActivity(ctx, 40_000 + style.widgetId, intent, flags)
        }
        // A code of its own: the notifications' plain «open the app» intents share 0.
        return page ?: PendingIntent.getActivity(
            ctx, -8, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_HOME), flags,
        )
    }

    /** City + "day · Hijri · Gregorian" line used by the bigger layouts. */
    private fun fillHeader(
        rv: RemoteViews,
        style: WidgetStyle,
        loc: LocationInfo,
        today: LocalDate,
        setText: (Int, String, Boolean) -> Unit,
        visible: (Int, Boolean) -> Unit,
        weather: String?,
        fast: String? = null,
        /** false where the city's line isn't shown: the weather goes with the date. */
        cityLine: Boolean = true,
    ) {
        visible(R.id.header_title, style.showCity)
        // The weather beside the city, where there is room; the date line under it stays short
        // enough not to run into the countdown.
        val weatherByCity = cityLine && style.showCity && style.showWeather && weather != null
        if (weatherByCity) setText(R.id.header_title, loc.name + " · " + weather, true)
        val dateParts = buildList {
            if (style.showHijri) add(Hijri.format(today, loc.zoneId))
            if (style.showGregorian) add(PrayerRepo.gregorian(today))
            if (style.showWeather && weather != null && !weatherByCity) add(weather)
            if (fast != null) add(fast)
        }
        visible(R.id.header_date, dateParts.isNotEmpty())
        setText(R.id.header_date, (listOf(PrayerRepo.dayName(today)) + dateParts).joinToString(" · "), false)
    }

    /**
     * Shorter forms of the header's date line, longest first, for a widget too narrow for all of it:
     * the names of the fast go first, then the Hijri year, the weekday, the fast itself, and last
     * the [weather] (when it is on this line).
     */
    private fun shorterDates(style: WidgetStyle, loc: LocationInfo, today: LocalDate, fast: String?, weather: String?): List<String> {
        val day = PrayerRepo.dayName(today)
        val hijri = if (style.showHijri) Hijri.format(today, loc.zoneId, withYear = false) else null
        val greg = if (style.showGregorian) PrayerRepo.gregorian(today) else null
        val short = fast?.substringBefore(":")
        return listOf(
            listOf(day, hijri, greg, short, weather), listOf(hijri, greg, short, weather), listOf(day, hijri, greg, weather),
            listOf(hijri, greg, weather), listOf(hijri ?: greg, weather), listOf(hijri ?: greg),
        ).map { it.filterNotNull().joinToString(" · ") }.distinct().filter { it.isNotEmpty() }
    }

    /** The six prayer cells (same ids in the row, list and large layouts). */
    private fun fillCells(
        ctx: Context,
        rv: RemoteViews,
        style: WidgetStyle,
        today: LocalDate,
        next: PrayerRepo.Next,
        sizes: MutableMap<Int, Float>,
        nameSp: Float,
        timeSp: Float,
        setText: (Int, String, Boolean) -> Unit,
        time: (Long) -> String,
        visualLayout: Int,
    ) {
        val subText = ColorUtils.setAlphaComponent(style.textColor, 0xB3)
        val times = PrayerRepo.timesFor(ctx, today)
        for (i in times.indices) {
            // After Isha, keep tomorrow's Fajr visibly marked and show its actual time.
            val nextCell = i == next.index
            val tomorrow = nextCell && next.date != today
            val isNext = isNextPrayerCell(i, next.index, style.highlight)
            // «غدًا» only for a prayer on tomorrow's date: an Isha after midnight comes from
            // yesterday's table, yet it is still tonight's.
            val laterDay = nextCell && isTomorrow(next.millis, AppPrefs.location(ctx).zoneId, today)
            val prayerName = PrayerRepo.name(i, today) + if (laterDay) t(" غدًا").replaceFirst(' ', '\u2002') else ""
            setText(NAME[i], prayerName, isNext)
            setText(TIME[i], time(if (tomorrow) next.millis else times[i]), true)
            val box = isNext && style.highlight == WidgetStyle.HIGHLIGHT_BOX
            val mark = if (box) style.markedInk() else style.accentColor
            rv.setTextColor(NAME[i], if (isNext) mark else subText)
            rv.setTextColor(TIME[i], if (isNext) mark else style.numbersColor())
            sizes[NAME[i]] = nameSp
            sizes[TIME[i]] = timeSp
            val background = when {
                visualLayout == WidgetStyle.LAYOUT_CARDS -> R.drawable.widget_prayer_card
                visualLayout == WidgetStyle.LAYOUT_TIMELINE -> R.drawable.widget_timeline_row
                // The board and the frieze: each prayer in a faint tile of the widget's corner shape.
                visualLayout == WidgetStyle.LAYOUT_M_BOARD || visualLayout == WidgetStyle.LAYOUT_M_FRIEZE -> style.chipBg()
                else -> 0
            }
            cellTile(rv, CELL[i], style, box, background)
            if (visualLayout == WidgetStyle.LAYOUT_TIMELINE) {
                rv.setTextColor(MARKER[i], if (isNext) style.accentColor else subText)
            }
        }
        // All six: «الشروق والغروب» hides four of them on the same views.
        CELL.forEachIndexed { i, id ->
            rv.setViewVisibility(id, if (i != PrayerCalculator.SUNRISE || style.showSunrise) View.VISIBLE else View.GONE)
        }
    }

    /**
     * Applies the chosen font style; [emphasis] marks text that is bold in the normal style.
     * Light and condensed are variants of the phone's font; a chosen font only goes bold.
     */
    private fun styled(text: String, style: WidgetStyle, emphasis: Boolean, phoneFont: Boolean): CharSequence {
        val family = when {
            !phoneFont -> null
            style.fontStyle == WidgetStyle.FONT_LIGHT -> "sans-serif-light"
            style.fontStyle == WidgetStyle.FONT_CONDENSED -> "sans-serif-condensed"
            else -> null
        }
        val bold = when (style.fontStyle) {
            WidgetStyle.FONT_BOLD -> true
            // Only the phone's font has a light variant.
            WidgetStyle.FONT_LIGHT -> !phoneFont && emphasis
            else -> emphasis
        }
        if (family == null && !bold) return text
        val s = SpannableString(text)
        if (family != null) s.setSpan(TypefaceSpan(family), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (bold) s.setSpan(StyleSpan(Typeface.BOLD), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    /** The widget's own font, or the app's font when it has none of its own. */
    fun fontKey(ctx: Context, style: WidgetStyle): String =
        style.fontKey.ifEmpty { AppFonts.key(ctx) }

    /** Latin 123 ⇄ Arabic-Indic ١٢٣ */
    /**
     * In-app previews: Android writes a countdown in the language's own digits (١٢٣ in Arabic);
     * this makes the ones under [v] follow the widget's «123 / ١٢٣» choice, like the times beside them.
     */
    fun matchCountdownDigits(v: android.view.View, digits: Int) {
        if (v is android.widget.Chronometer) {
            val fix = android.widget.Chronometer.OnChronometerTickListener { c ->
                val s = c.text?.toString() ?: return@OnChronometerTickListener
                val d = convertDigits(s, digits)
                if (d != s) c.text = d
            }
            v.onChronometerTickListener = fix
            fix.onChronometerTick(v)
        } else if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) matchCountdownDigits(v.getChildAt(i), digits)
        }
    }

    fun convertDigits(s: String, digits: Int): String = buildString(s.length) {
        for (c in s) {
            append(
                when {
                    digits == WidgetStyle.DIGITS_ARABIC && c in '0'..'9' -> '٠' + (c - '0')
                    digits == WidgetStyle.DIGITS_LATIN && c in '٠'..'٩' -> '0' + (c - '٠')
                    else -> c
                },
            )
        }
    }
}
