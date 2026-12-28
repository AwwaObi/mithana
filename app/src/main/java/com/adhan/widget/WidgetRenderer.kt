package com.adhan.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
    internal val MAIN_TEXT_DESIGNS = QURAN_DESIGNS + setOf(WidgetStyle.LAYOUT_SEASON, WidgetStyle.LAYOUT_DAILY_SUNNAH)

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

    fun monthStripStart(day: Int, monthLength: Int): Int =
        (day - 6).coerceIn(1, (monthLength - 13).coerceAtLeast(1))

    fun isNextPrayerCell(cellIndex: Int, nextIndex: Int, highlight: Int) =
        cellIndex == nextIndex && highlight != WidgetStyle.HIGHLIGHT_NONE

    /** Rough rendered height of one line of text, in dp per sp. */
    private const val LINE = 1.3f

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
    internal fun cellTile(rv: RemoteViews, id: Int, style: WidgetStyle, marked: Boolean, plain: Int) {
        rv.setInt(id, "setBackgroundResource", if (marked) style.highlightBg() else plain)
        if (Build.VERSION.SDK_INT < 31) return
        // Cleared as well as set: the home screen draws a new state over the same views.
        rv.setColorStateList(id, "setBackgroundTintList", if (marked) android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(style.accentColor, 0xFF)) else null)
    }

    /** Words on a marked tile: the accent, drawn towards the text colour so they stay readable on its wash. */
    private fun WidgetStyle.markedInk() = ColorUtils.blendARGB(accentColor, textColor, 0.35f)
    /** Whether the widget is dark by its own colours (its text light), whatever the phone's mode. */
    internal fun WidgetStyle.isDark(): Boolean {
        val text = ColorUtils.calculateLuminance(textColor)
        // A plain colour background says it directly (a gold or teal text on navy is mid-tone).
        // A see-through one shows the wallpaper, so then the text alone decides.
        return if (bgType == WidgetStyle.BG_SOLID && opacity >= 50) text > ColorUtils.calculateLuminance(color1) else text > 0.5
    }

    /**
     * A tile behind a prayer: light or dark with the widget's own colours, not the phone's mode —
     * a dark widget on a light phone had white text on white tiles.
     */
    internal fun WidgetStyle.chipBg(): Int {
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
                WidgetDhikr.Dhikr(weatherText(ctx, style) ?: "—", t("الطقس"))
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

    /** Width (dp) from which a one-line dhikr is kept to one line. */
    private const val WIDE_DP = 250

    /** Height (dp) the wide layout needs to show its header line, with the countdown. */
    internal const val ROW_HEADER_MIN = 105

    /** The smallest size (sp) the small lines are drawn at, where they fit. */
    internal const val READABLE = 9f

    /** The name of the prayer before [next] (sunrise skipped), as [PrayerRepo.previousMillis] counts it. */
    private fun previousName(ctx: Context, next: PrayerRepo.Next): String {
        val prev = (next.index - 1 downTo 0).firstOrNull { it != PrayerCalculator.SUNRISE }
        return if (prev != null) PrayerRepo.name(prev, next.date)
        else PrayerRepo.name(PrayerCalculator.ISHA, next.date.minusDays(1))
    }

    /** The world clock's two cities beside the user's own: each one's name and time zone. */
    fun worldCities(ctx: Context, style: WidgetStyle): List<Pair<String, java.time.ZoneId>> {
        // Before Android 13 the app's language reaches its screens only, not a widget's redraw.
        val own = ctx.createConfigurationContext(android.content.res.Configuration().apply { setLocale(L.locale) })
        return listOf(style.worldCity1 to R.string.ui_145, style.worldCity2 to R.string.ui_146).map { (kept, name) ->
            WidgetStyle.cityOf(kept) ?: (own.getString(name) to java.time.ZoneId.of("Asia/Riyadh"))
        }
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
    internal fun weatherText(ctx: Context, style: WidgetStyle): String? {
        val report = WeatherRepo.cached(ctx) ?: return null
        return "${WeatherRepo.shortLabel(report.code)} \u2066${convertDigits(report.temp.toString(), style.digits)}°\u2069"
    }

    /** The city's line in the designs that have one ([CITY_LINE]): the city and the weather, as switched on. */
    internal fun cityText(ctx: Context, style: WidgetStyle): String = listOfNotNull(
        AppPrefs.location(ctx).name.takeIf { style.showCity },
        if (style.showWeather) weatherText(ctx, style) else null,
    ).joinToString(" · ")

    internal fun weatherSuffix(ctx: Context, style: WidgetStyle): String =
        if (style.showWeather) weatherText(ctx, style)?.let { " · $it" }.orEmpty() else ""

    /**
     * A reminder of a recommended fast: today's before Maghrib, tomorrow's after it (the night to
     * intend it). Only the special days (Arafah, Tasu'a, Ashura, the white days…), not every
     * Monday and Thursday.
     */
    internal fun fastNote(ctx: Context, loc: LocationInfo, today: LocalDate): Pair<Boolean, String>? {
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
     * A tap on the widget: the app's home page, this widget's own settings, or nothing, as chosen
     * in the Widgets tab. «لا شيء» is a broadcast the provider ignores, so the widget's own
     * buttons (next dhikr, tasbeeh, logging…) keep working and nothing opens. [page]: the app's
     * page this design is about, opened in the home page's place.
     */
    internal fun homeTap(ctx: Context, style: WidgetStyle, page: PendingIntent? = null): PendingIntent {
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
    internal fun styled(text: String, style: WidgetStyle, emphasis: Boolean, phoneFont: Boolean): CharSequence {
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
