package com.adhan.widget

/**
 * What the widget editor's choices do to each other (pure, tested), so that none of them can be
 * without effect or undo another: where the colours come from is one choice, what the background is
 * is another, and picking a colour always shows that colour (the user, 2026-12-24).
 */
object EditorRules {
    /** Where a widget's colours come from: one at a time. */
    enum class Source { PHONE, DAY, OWN }

    fun source(s: WidgetStyle) = when {
        s.showTimeColors -> Source.DAY
        s.followSystem -> Source.PHONE
        else -> Source.OWN
    }

    /** The most transparent a drawn background gets; clearer than this is [NONE], a choice of its own. */
    const val MAX_CLEAR = 95

    /** No background at all, beside the style's own BG_… kinds. */
    const val NONE = -1

    fun background(s: WidgetStyle): Int =
        if (s.opacity <= 0 || s.ornamentMode() == WidgetStyle.ORNAMENT_ONLY) NONE else s.bgType

    /** [s] with the background [kind] on show: its ornament kept, an invisible one made visible again. */
    fun setBackground(s: WidgetStyle, kind: Int) {
        if (kind == NONE) {
            if (hasOrnament(s)) s.ornament = WidgetStyle.ORNAMENT_ONLY
            s.opacity = 0
            return
        }
        if (background(s) == NONE) s.opacity = 100
        s.bgType = kind
        withBackground(s)
    }

    /** An ornament that was alone goes with the background again; [WidgetStyle.ORNAMENT_AUTO] leaves a photo without one. */
    private fun withBackground(s: WidgetStyle) {
        if (s.ornament == WidgetStyle.ORNAMENT_ONLY) s.ornament = WidgetStyle.ORNAMENT_AUTO
    }

    fun hasOrnament(s: WidgetStyle) = s.ornamentMode() != WidgetStyle.ORNAMENT_NONE &&
        (background(s) != NONE || s.ornamentMode() == WidgetStyle.ORNAMENT_ONLY)

    /** The ornament's switch. [shown]: the background on show, not [s]'s own while the time of day's colours stand in for it. */
    fun setOrnament(s: WidgetStyle, on: Boolean, shown: Int = background(s)) {
        s.ornament = when {
            !on -> {
                // Following the phone would bring its background back when the widget is loaded.
                if (shown == NONE) { s.opacity = 0; s.followSystem = false }
                WidgetStyle.ORNAMENT_NONE
            }
            shown == NONE -> WidgetStyle.ORNAMENT_ONLY
            // Over a photo only when asked for there.
            shown == WidgetStyle.BG_IMAGE -> WidgetStyle.ORNAMENT_WITH_BG
            else -> WidgetStyle.ORNAMENT_AUTO
        }
    }

    /** Whether there is an edge to shape: a background, a border or the ornament. */
    fun hasEdge(s: WidgetStyle) = background(s) != NONE || s.borderDp > 0 || hasOrnament(s)

    /**
     * Whether design [drawn] has tiles of the widget's corner shape, which stand there with no background too.
     * [highlights]: the ways it can mark a prayer; [dhikrBox]: its bottom line is on show.
     */
    fun hasTiles(s: WidgetStyle, drawn: Int, highlights: List<Int>, dhikrBox: Boolean, sdk: Int = android.os.Build.VERSION.SDK_INT) = when (drawn) {
        WidgetStyle.LAYOUT_M_BOARD, WidgetStyle.LAYOUT_M_FRIEZE, WidgetStyle.LAYOUT_PRAYER_LOG,
        WidgetStyle.LAYOUT_SUNNAH, WidgetStyle.LAYOUT_FRIDAY -> true
        // Its button takes the shape where it can be coloured.
        WidgetStyle.LAYOUT_DHIKR_COUNTER -> sdk >= 31
        else -> s.highlight == WidgetStyle.HIGHLIGHT_BOX && WidgetStyle.HIGHLIGHT_BOX in highlights ||
            // «ذكر الوقت» has its dhikr on the widget itself, in no box.
            dhikrBox && drawn != WidgetStyle.LAYOUT_M_DHIKR
    }

    /** Whether Naqsh's bottom line has anything in it. */
    fun naqshBottom(s: WidgetStyle) = s.showNaqshDetails && (s.showNaqshWeather || s.showNaqshDate || s.showNaqshHijri || s.showNaqshCity)

    /**
     * Whether letters of [size] are the largest a text fitting itself between [min] and [max] in steps of [step] takes
     * (all in pixels): the last step can fall short of [max].
     */
    fun atLargest(size: Float, min: Float, max: Float, step: Float) =
        size >= min + kotlin.math.floor((max - min) / step) * step - step / 2

    /**
     * What [s]'s words stand on: its background, with the phone's wallpaper ([wall]) seen through
     * it; null where that can't be told (a picture whose average colour, [photo], isn't known).
     */
    fun ground(s: WidgetStyle, wall: Int, photo: Int? = null): Int? = when (background(s)) {
        NONE -> wall
        WidgetStyle.BG_IMAGE -> photo?.let { mix(wall, mix(it, 0xFF000000.toInt(), s.dim), s.opacity) }
        else -> mix(wall, if (s.bgType == WidgetStyle.BG_GRADIENT) mix(s.color1, s.color2, 50) else s.color1, s.opacity)
    }

    /**
     * After a change of background: words it would hide (dark on dark, light on light) take the
     * app's own colours for such a ground. Words that still read are left as chosen.
     */
    fun keepReadable(s: WidgetStyle, wall: Int, photo: Int? = null) {
        val ground = ground(s, wall, photo) ?: return
        // A picture is lighter here and darker there: its words need more.
        val least = if (background(s) == WidgetStyle.BG_IMAGE) 4.0 else 2.0
        val look = if (light(ground) > 0.3) Presets.MITHANA_LIGHT else Presets.MITHANA_DARK
        if (contrast(s.textColor, ground) < least) s.textColor = look.textColor
        if (s.numberColor != 0 && contrast(s.numberColor, ground) < least * 0.9) s.numberColor = look.numberColor
        if (contrast(s.accentColor, ground) < least * 0.9) s.accentColor = look.accentColor
    }

    /**
     * Whether the wallpaper's colour [wall] would vanish as Naqsh's ink on [s]'s background of about the same shade (navy on
     * the night widget), so its text colour is used instead; on a gradient, at either end, where the text colour reads better.
     */
    fun vanishes(s: WidgetStyle, wall: Int): Boolean {
        if (s.opacity < 40) return false
        fun ends(ink: Int) = minOf(contrast(ink, s.color1), contrast(ink, s.color2))
        return when (s.bgType) {
            WidgetStyle.BG_SOLID -> contrast(wall, s.color1) < 2.2
            WidgetStyle.BG_GRADIENT -> ends(wall) < 2.2 && ends(s.textColor) > ends(wall)
            else -> false
        }
    }

    /** The design drawn for [layout] in a room of [wDp]×[hDp]: an arrangement of today's times with no room there gives way to the automatic one. */
    fun drawn(layout: Int, wDp: Int, hDp: Int): Int {
        val kind = WidgetRenderer.LAYOUT_OF.entries.firstOrNull { it.value == layout }?.key ?: return layout
        return if (WidgetRenderer.suits(kind, wDp, hDp)) layout else WidgetStyle.LAYOUT_AUTO
    }

    /** The weight [s]'s text has: light and condensed are variants of the phone's font only. */
    fun weight(s: WidgetStyle, phoneFont: Boolean) = if (phoneFont || s.fontStyle <= WidgetStyle.FONT_BOLD) s.fontStyle else WidgetStyle.FONT_NORMAL

    /** [over] on [under], [percent] opaque. */
    private fun mix(under: Int, over: Int, percent: Int): Int {
        fun part(shift: Int) = ((under shr shift and 0xFF) * (100 - percent) + (over shr shift and 0xFF) * percent) / 100 shl shift
        return (0xFF shl 24) or part(16) or part(8) or part(0)
    }

    /** Relative luminance, 0 black … 1 white (WCAG). */
    private fun light(c: Int): Double {
        fun part(shift: Int) = ((c shr shift and 0xFF) / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    fun contrast(a: Int, b: Int): Double {
        val (x, y) = light(a) to light(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** A ready look on [s]: its background always shows, even where there was none before, and a clear one keeps the ornament. [naqsh]: it is drawn as «نقش». */
    fun applyLook(s: WidgetStyle, look: WidgetStyle, naqsh: Boolean = false) {
        s.showTimeColors = false
        s.followSystem = false
        val ornament = hasOrnament(s)
        s.applyVisual(look)
        withBackground(s)
        if (ornament && background(s) == NONE) s.ornament = WidgetStyle.ORNAMENT_ONLY
        // Else Naqsh would keep the wallpaper's colour, not the look's.
        if (naqsh) s.naqshDynamic = false
    }

    /** [s]'s colours from the phone or the time of day: they bring their own background, so one shows. */
    fun follow(s: WidgetStyle, source: Source) {
        s.showTimeColors = source == Source.DAY
        if (source == Source.PHONE) {
            s.followSystem = true
            s.bgType = WidgetStyle.BG_SOLID
        }
        withBackground(s)
    }

    /** The user's own colours and background [own] back on [s], after the phone's or the time of day's; the rest stays as it is now. */
    fun giveBack(s: WidgetStyle, own: WidgetStyle) {
        val radius = s.radiusDp
        s.showTimeColors = false
        s.followSystem = false
        s.applyVisual(own)
        s.radiusDp = radius
        s.naqshDynamic = own.naqshDynamic
        // With no background of its own, the ornament stands alone again, unless it was turned off meanwhile.
        val alone = own.ornament == WidgetStyle.ORNAMENT_ONLY || own.ornament == WidgetStyle.ORNAMENT_NONE
        if (background(own) == NONE && alone && s.ornament != WidgetStyle.ORNAMENT_NONE) s.ornament = WidgetStyle.ORNAMENT_ONLY
    }

    /** [s] back to the look of a new widget, [fresh]: its design and what that design shows stay. */
    fun restored(s: WidgetStyle, fresh: WidgetStyle) = fresh.copy(
        layout = s.layout, widgetId = s.widgetId, footer = s.footer,
        showCity = s.showCity, showHijri = s.showHijri, showGregorian = s.showGregorian, showFast = s.showFast,
        showSunrise = s.showSunrise, showCountdown = s.showCountdown, showAmPm = s.showAmPm, showDhikr = s.showDhikr,
        showWeather = s.showWeather, showImams = s.showImams, showIqamaBar = s.showIqamaBar,
        worldCity1 = s.worldCity1, worldCity2 = s.worldCity2,
        naqshClockShow = s.naqshClockShow, naqshDayShow = s.naqshDayShow,
        showNaqshNext = s.showNaqshNext, naqshNextMode = s.naqshNextMode, naqshAmPm = s.naqshAmPm,
        showNaqshDetails = s.showNaqshDetails, showNaqshWeather = s.showNaqshWeather, showNaqshDate = s.showNaqshDate,
        showNaqshHijri = s.showNaqshHijri, showNaqshCity = s.showNaqshCity,
        dhikrCount = s.dhikrCount, dhikrIndex = s.dhikrIndex, textIndex = s.textIndex, textDay = s.textDay,
    )
}
