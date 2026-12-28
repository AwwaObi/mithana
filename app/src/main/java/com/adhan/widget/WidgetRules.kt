package com.adhan.widget

import android.content.Context
import android.os.Build
import com.adhan.widget.WidgetRenderer.EditorCaps
import com.adhan.widget.WidgetRenderer.Kind
import com.adhan.widget.WidgetRenderer.SizeTarget
import java.time.LocalDate

/*
 * What a widget shows at a size: its arrangement, its bottom line, and what the editor offers for it.
 */

/** Picks the layout from the widget's size, so resizing it on the home screen changes the look. */
fun WidgetRenderer.kindFor(style: WidgetStyle, wDp: Int, hDp: Int): Kind {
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
fun WidgetRenderer.suits(kind: Kind, wDp: Int, hDp: Int) = when (kind) {
    Kind.STRIP -> hDp < 130                          // one row high
    Kind.SMALL -> wDp >= 90 && hDp >= 90
    Kind.ROW -> wDp >= 200 && hDp < 260               // wide, not too tall
    Kind.LIST -> wDp >= 100 && hDp >= 170
    Kind.LARGE -> wDp >= 250 && hDp >= 250
}

/**
 * Height (dp) a dhikr takes in [kind] at this size: a share of a big widget (a few lines), one
 * short line ([DHIKR_LINE]) in a smaller one, 0 where there is no room at all (a one-row widget).
 * Samsung's 2x2 and 4x2 are shorter than other phones', so the one-line form matters there.
 */
fun WidgetRenderer.dhikrHeight(kind: Kind, wDp: Int, hDp: Int): Int = when (kind) {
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
fun WidgetRenderer.dhikrHeight(layout: Int, kind: Kind, wDp: Int, hDp: Int): Int =
    if (layout == WidgetStyle.LAYOUT_M_SEAL && hDp < SEAL_DHIKR_MIN) 0 else dhikrHeight(kind, wDp, hDp)

/** The seal's height (dp) from which a dhikr fits under its times at a readable size. */
private const val SEAL_DHIKR_MIN = 190

/** The design really drawn at this size: a special one that doesn't suit it gives way to the automatic one. */
internal fun WidgetRenderer.drawnLayout(style: WidgetStyle, wDp: Int, hDp: Int): Int =
    style.layout.takeIf { extraLayoutSuits(it, wDp, hDp) } ?: WidgetStyle.LAYOUT_AUTO

/** The arrangement really drawn at this size: some designs are always one of them ([kindFor] only goes by the size). */
fun WidgetRenderer.drawnKind(style: WidgetStyle, wDp: Int, hDp: Int): Kind = when (drawnLayout(style, wDp, hDp)) {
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
fun WidgetRenderer.showsDhikr(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
    // «ذكر الوقت» is a dhikr whatever its other settings.
    if (drawnLayout(style, wDp, hDp) == WidgetStyle.LAYOUT_M_DHIKR) return true
    // A bottom line set to the Hijri date, the next prayer or the weather is no dhikr: it
    // needs no 3-minute redraw.
    val isDhikr = style.footer == WidgetStyle.FOOTER_DHIKR || (style.footer == WidgetStyle.FOOTER_NONE && style.showDhikr)
    return isDhikr && showsBottomLine(style, wDp, hDp)
}

/** Whether the widget has its bottom line (a dhikr or what replaces it) at this size. */
fun WidgetRenderer.showsBottomLine(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
    val layout = drawnLayout(style, wDp, hDp)
    return layout !in NO_EXTRAS && layout != WidgetStyle.LAYOUT_M_DHIKR && layout != WidgetStyle.LAYOUT_M_FRIEZE &&
        (style.showDhikr || style.footer != WidgetStyle.FOOTER_NONE) &&
        dhikrHeight(layout, drawnKind(style, wDp, hDp), wDp, hDp) > 0
}

/**
 * Whether the bottom line is the bar between the prayer that passed and the next one, at
 * this size (it moves, so the widget is redrawn every few minutes, like a dhikr).
 */
fun WidgetRenderer.showsProgress(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
    if (style.footer != WidgetStyle.FOOTER_PROGRESS || !showsBottomLine(style, wDp, hDp)) return false
    val kind = drawnKind(style, wDp, hDp)
    return kind != Kind.STRIP && (kind != Kind.SMALL || hDp >= 150)
}

/**
 * Whether the design is about a bar of the time passed (the day's progress, the horizontal
 * line, Ramadan's fast), redrawn as often as «شريط التقدم» so it doesn't stand still.
 */
fun WidgetRenderer.showsMovingBar(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): Boolean = when (drawnLayout(style, wDp, hDp)) {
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
fun WidgetRenderer.showsIqamaBar(style: WidgetStyle, wDp: Int, hDp: Int): Boolean {
    if (drawnLayout(style, wDp, hDp) in NO_EXTRAS) return false
    if (!style.showIqamaBar) return false
    val kind = drawnKind(style, wDp, hDp)
    return kind != Kind.STRIP && (kind != Kind.SMALL || hDp >= 150)
}

fun WidgetRenderer.extraLayoutSuits(layout: Int, wDp: Int, hDp: Int) = when (layout) {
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
fun WidgetRenderer.visibleSizeTargets(style: WidgetStyle, wDp: Int, hDp: Int): Set<SizeTarget> {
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
internal fun WidgetRenderer.dateOnly(layout: Int) = layout == WidgetStyle.LAYOUT_M_BOARD || layout == WidgetStyle.LAYOUT_M_SEAL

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

/** [mainSized]: whether this phone's widgets can take a chosen size for their [MAIN_TEXT] ([sizesMainText]). */
fun WidgetRenderer.editorCaps(style: WidgetStyle, wDp: Int, hDp: Int, mainSized: Boolean = Build.VERSION.SDK_INT !in 26..30): EditorCaps {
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
internal fun WidgetRenderer.stripPair(style: WidgetStyle) = 16f * 3.6f + 8f + 14f * timeWidth(style)

/** Whether the strip has room for the countdown too; narrower, the name and the time stand alone. */
internal fun WidgetRenderer.stripCounts(style: WidgetStyle, wDp: Int) = (wDp - 28f) / (stripPair(style) + 12f + 14f * 4.4f) >= 0.55f

/** Rough width of a time like "11:38" (or "11:38 م") in dp per sp. */
internal fun WidgetRenderer.timeWidth(style: WidgetStyle) = if (style.showAmPm) 4.4f else 3.1f
