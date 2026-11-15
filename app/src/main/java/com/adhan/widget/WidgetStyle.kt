package com.adhan.widget

import android.content.Context
import android.content.res.Configuration
import java.io.File

/** Look of one widget instance. Every widget on the home screen has its own. */
data class WidgetStyle(
    var bgType: Int = BG_SOLID,
    var color1: Int = 0xFFFFFFFF.toInt(),
    var color2: Int = 0xFF3E91FF.toInt(),
    var gradientDir: Int = GRADIENT_DIAGONAL,
    /** 0 = fully transparent, 100 = opaque. */
    var opacity: Int = 92,
    /** -1 = follow the system widget corner radius. */
    var radiusDp: Int = -1,
    /** Darkening applied over a background image, 0..80. */
    var dim: Int = 30,
    /** Outline around the widget, 0 = none. */
    var borderDp: Int = 0,
    var borderColor: Int = 0xFFFFFFFF.toInt(),
    /** Chamfered (cut) corners, the app's Andalusian shape, instead of rounded ones. */
    var cut: Boolean = false,
    var textColor: Int = 0xFF1C1C1E.toInt(),
    /** Colour of the prayer times; 0 = same as [textColor]. */
    var numberColor: Int = 0,
    var accentColor: Int = 0xFF3E91FF.toInt(),
    /** Percent, 70..160. */
    var textScale: Int = 100,
    var fontStyle: Int = FONT_NORMAL,
    var digits: Int = DIGITS_LATIN,
    var highlight: Int = HIGHLIGHT_BOX,
    var layout: Int = LAYOUT_AUTO,
    var showCity: Boolean = true,
    var showHijri: Boolean = true,
    var showGregorian: Boolean = false,
    var showSunrise: Boolean = true,
    var showCountdown: Boolean = true,
    var showAmPm: Boolean = true,
    /** A dhikr or dua (a new one every 3 minutes), wherever the widget has room for it. */
    var showDhikr: Boolean = true,
    /** Show the current temperature and condition (with an emoji) inside this widget. */
    var showWeather: Boolean = true,
    /** The Haram widget: the day's imam for each prayer, where there is room. */
    var showImams: Boolean = true,
    /** Roofa's optional day/weather/date/city row under the big clock. */
    var showRoofaDetails: Boolean = true,
    /** Roofa details can be shown one by one. */
    var showRoofaNext: Boolean = true,
    var showRoofaWeather: Boolean = true,
    var showRoofaDate: Boolean = true,
    var showRoofaHijri: Boolean = true,
    var showRoofaCity: Boolean = true,
    /** Clock and day have separate ink, size, colour and opacity in Roofa. */
    var roofaClockColor: Int = 0,
    var roofaClockSize: Int = 100,
    var roofaClockAlpha: Int = 100,
    var roofaClockInk: Int = INK_FILL,
    var roofaClockStroke: Int = 2,
    var roofaDayColor: Int = 0,
    var roofaDaySize: Int = 100,
    var roofaDayAlpha: Int = 100,
    var roofaDayInk: Int = INK_FILL,
    var roofaDayStroke: Int = 2,
    var roofaDayFont: String = RoofaFonts.HAND,
    /** Follow the wallpaper's main colour (the preset's «dynamic»), else the text colour. */
    var roofaDynamic: Boolean = true,
    /** Whole composition, in percent of the preset's frame fitted to the widget. */
    var roofaScale: Int = 94,
    var roofaClockShow: Boolean = true,
    /** How much of the clock fades out towards its foot (0 = none). */
    var roofaClockFade: Int = 55,
    /** Moves the clock up (−) or down (+), in percent of the frame's height. */
    var roofaClockOffset: Int = 0,
    /** Width of the clock's digits in percent (narrower makes them tall, like a poster). */
    var roofaClockWidth: Int = 78,
    var roofaTimeFormat: Int = ROOFA_TIME_12,
    var roofaDayShow: Boolean = true,
    /** The part on top is cut out of the other by a thin margin, so it reads clearly. */
    var roofaKnockout: Boolean = true,
    var roofaDayOffset: Int = 0,
    /** The day over the clock (as in the preset) or under it. */
    var roofaDayOnTop: Boolean = true,
    /** The two small lines; 0 = the main colour. */
    var roofaLinesColor: Int = 0,
    var roofaLinesAlpha: Int = 100,
    var roofaLinesSize: Int = 100,
    /** Their icons; 0 = the accent colour. */
    var roofaIconColor: Int = 0,
    var roofaTopOffset: Int = 0,
    var roofaBottomOffset: Int = 0,
    var roofaNextMode: Int = ROOFA_NEXT_TIME,
    /** A soft shadow under the lines, as in the preset. */
    var roofaShadow: Boolean = true,
    /** The clock's face (see [RoofaFonts.clock]). */
    var roofaClockFont: String = "lalezar",
    /** Extra weight drawn round the clock's strokes, 0 = the font as is. */
    var roofaClockWeight: Int = 0,
    /** Space between the clock's digits, in hundredths of its size (− tighter). */
    var roofaClockSpacing: Int = 0,
    /** Moves the clock right (+) or left (−), in percent of the frame's width. */
    var roofaClockX: Int = 0,
    /** Width of the day's word in percent (wider or narrower than the font draws it). */
    var roofaDayWidth: Int = 100,
    var roofaDayWeight: Int = 0,
    var roofaDayX: Int = 0,
    /** Width of the cut between the day and the clock, in hundredths of the top part's size. */
    var roofaKnockGap: Int = 7,
    /** A soft shadow behind the clock and the day (0 = none). */
    var roofaGlow: Int = 0,
    /** Optional bottom line for layouts with spare room: none, Hijri date, next prayer, dhikr, or weather. */
    var footer: Int = FOOTER_NONE,
    /** Between an adhan and its iqama: the iqama time and a bar of the wait. */
    var showIqamaBar: Boolean = true,
    /**
     * [FontCatalog] key; "" = same as the app's font (the default), [AppFonts.SYSTEM] = the
     * phone's own font (then [fontStyle] picks its variant).
     */
    var fontKey: String = "",
    /** Extra size per part, in percent of what [textScale] and the widget size give (50..300). */
    var sizeHeader: Int = 100,
    var sizeNext: Int = 100,
    var sizeCountdown: Int = 100,
    var sizeNames: Int = 100,
    var sizeTimes: Int = 100,
    var sizeIqama: Int = 100,
    var sizeDhikr: Int = 100,
    var sizeCalendar: Int = 100,
    /** Let the widget colours follow the time of day (fajr, morning, midday, afternoon, dusk, night). */
    var showTimeColors: Boolean = false,
    /** Local tasbih count for the dhikr-counter widget. */
    var dhikrCount: Int = 0,
    /** User-tapped offset for the rotating dhikr/dua line. */
    var dhikrIndex: Int = 0,
    /** Runtime-only id used by interactive widgets; never persisted. */
    var widgetId: Int = -1,
    /**
     * Colours follow the phone: the light design by day mode, the dark one in dark mode. Picking
     * colours or a ready design turns it off.
     */
    var followSystem: Boolean = false,
) {
    fun applyVisual(o: WidgetStyle) {
        bgType = o.bgType
        color1 = o.color1
        color2 = o.color2
        gradientDir = o.gradientDir
        opacity = o.opacity
        radiusDp = o.radiusDp
        borderDp = o.borderDp
        borderColor = o.borderColor
        // [cut] is the corner shape the user chose, kept when a colour preset is applied.
        textColor = o.textColor
        numberColor = o.numberColor
        accentColor = o.accentColor
    }

    fun numbersColor() = if (numberColor == 0) textColor else numberColor

    /** With [followSystem], takes the light or dark colours for the phone's current mode. */
    fun resolveAppearance(ctx: Context): WidgetStyle {
        if (!followSystem) return this
        val night = systemNight(ctx)
        // The app's own Andalusian look, light or dark with the phone; the corners stay as chosen.
        val keepRadius = radiusDp
        applyVisual(if (night) Presets.MITHANA_DARK else Presets.MITHANA_LIGHT)
        radiusDp = keepRadius
        return this
    }

    /**
     * Overrides the visual colours with [TimePalette] for the current time. Called after loading a
     * widget when [showTimeColors] is on, never written back over the user's saved colours.
     */
    fun applyTimeColors(ctx: Context) {
        val loc = AppPrefs.location(ctx)
        val today = PrayerRepo.today(ctx)
        val times = PrayerRepo.timesFor(ctx, today)
        val now = System.currentTimeMillis()
        val p = TimePalette.current(now, times, systemNight(ctx))
        val next = PrayerRepo.next(ctx)
        val accent = if (today.dayOfWeek.value == 5) {
            0xFFB08A3E.toInt()
        } else {
            when (next.index) {
                PrayerCalculator.FAJR -> 0xFF6C8FAE.toInt()
                PrayerCalculator.DHUHR -> 0xFFB08A3E.toInt()
                PrayerCalculator.ASR -> 0xFFB26B3E.toInt()
                PrayerCalculator.MAGHRIB -> 0xFFA65C6B.toInt()
                PrayerCalculator.ISHA -> 0xFF6B5A8E.toInt()
                else -> p.primary
            }
        }
        bgType = BG_SOLID
        color1 = p.bg
        color2 = p.bg
        opacity = 100
        textColor = p.text
        numberColor = p.primary
        accentColor = if (p.dark) p.primary else accent
        borderColor = p.outline
        followSystem = false
    }

    /** Saves this widget's design, and keeps it as the starting design for new widgets. */
    fun save(ctx: Context, id: Int) {
        write(ctx, "$id.")
        write(ctx, LAST)
    }

    internal fun write(ctx: Context, k: String) {
        prefs(ctx).edit()
            .putInt(k + "bgType", bgType)
            .putInt(k + "color1", color1)
            .putInt(k + "color2", color2)
            .putInt(k + "gradientDir", gradientDir)
            .putInt(k + "opacity", opacity)
            .putInt(k + "radiusDp", radiusDp)
            .putInt(k + "dim", dim)
            .putInt(k + "borderDp", borderDp)
            .putInt(k + "borderColor", borderColor)
            .putBoolean(k + "cut", cut)
            .putInt(k + "textColor", textColor)
            .putInt(k + "numberColor", numberColor)
            .putInt(k + "accentColor", accentColor)
            .putInt(k + "textScale", textScale)
            .putInt(k + "fontStyle", fontStyle)
            .putInt(k + "digits", digits)
            .putInt(k + "highlight", highlight)
            .putInt(k + "layout", layout)
            .putBoolean(k + "showCity", showCity)
            .putBoolean(k + "showHijri", showHijri)
            .putBoolean(k + "showGregorian", showGregorian)
            .putBoolean(k + "showSunrise", showSunrise)
            .putBoolean(k + "showCountdown", showCountdown)
            .putBoolean(k + "showAmPm", showAmPm)
            .putBoolean(k + "showDhikr", showDhikr)
            .putBoolean(k + "showWeather", showWeather)
            .putBoolean(k + "showRoofaDetails", showRoofaDetails)
            .putBoolean(k + "showImams", showImams)
            .putBoolean(k + "showRoofaNext", showRoofaNext)
            .putBoolean(k + "showRoofaWeather", showRoofaWeather)
            .putBoolean(k + "showRoofaDate", showRoofaDate)
            .putBoolean(k + "showRoofaHijri", showRoofaHijri)
            .putBoolean(k + "showRoofaCity", showRoofaCity)
            .putInt(k + "roofaClockColor", roofaClockColor)
            .putInt(k + "roofaClockSize", roofaClockSize)
            .putInt(k + "roofaClockAlpha", roofaClockAlpha)
            .putInt(k + "roofaClockInk", roofaClockInk)
            .putInt(k + "roofaClockStroke", roofaClockStroke)
            .putInt(k + "roofaDayColor", roofaDayColor)
            .putInt(k + "roofaDaySize", roofaDaySize)
            .putInt(k + "roofaDayAlpha", roofaDayAlpha)
            .putInt(k + "roofaDayInk", roofaDayInk)
            .putInt(k + "roofaDayStroke", roofaDayStroke)
            .putString(k + "roofaDayFont", roofaDayFont)
            .putBoolean(k + "roofaDynamic", roofaDynamic)
            .putInt(k + "roofaScale", roofaScale)
            .putBoolean(k + "roofaClockShow", roofaClockShow)
            .putInt(k + "roofaClockFade", roofaClockFade)
            .putInt(k + "roofaClockOffset", roofaClockOffset)
            .putInt(k + "roofaClockWidth", roofaClockWidth)
            .putInt(k + "roofaTimeFormat", roofaTimeFormat)
            .putBoolean(k + "roofaDayShow", roofaDayShow)
            .putBoolean(k + "roofaKnockout", roofaKnockout)
            .putInt(k + "roofaDayOffset", roofaDayOffset)
            .putBoolean(k + "roofaDayOnTop", roofaDayOnTop)
            .putInt(k + "roofaLinesColor", roofaLinesColor)
            .putInt(k + "roofaLinesAlpha", roofaLinesAlpha)
            .putInt(k + "roofaLinesSize", roofaLinesSize)
            .putInt(k + "roofaIconColor", roofaIconColor)
            .putInt(k + "roofaTopOffset", roofaTopOffset)
            .putInt(k + "roofaBottomOffset", roofaBottomOffset)
            .putInt(k + "roofaNextMode", roofaNextMode)
            .putBoolean(k + "roofaShadow", roofaShadow)
            .putString(k + "roofaClockFont", roofaClockFont)
            .putInt(k + "roofaClockWeight", roofaClockWeight)
            .putInt(k + "roofaClockSpacing", roofaClockSpacing)
            .putInt(k + "roofaClockX", roofaClockX)
            .putInt(k + "roofaDayWidth", roofaDayWidth)
            .putInt(k + "roofaDayWeight", roofaDayWeight)
            .putInt(k + "roofaDayX", roofaDayX)
            .putInt(k + "roofaKnockGap", roofaKnockGap)
            .putInt(k + "roofaGlow", roofaGlow)
            .putInt(k + "footer", footer)
            .putBoolean(k + "showIqamaBar", showIqamaBar)
            .putBoolean(k + "showTimeColors", showTimeColors)
            .putInt(k + "dhikrCount", dhikrCount)
            .putInt(k + "dhikrIndex", dhikrIndex)
            .putString(k + "fontKey", fontKey)
            .putInt(k + "sizeHeader", sizeHeader)
            .putInt(k + "sizeNext", sizeNext)
            .putInt(k + "sizeCountdown", sizeCountdown)
            .putInt(k + "sizeNames", sizeNames)
            .putInt(k + "sizeTimes", sizeTimes)
            .putInt(k + "sizeIqama", sizeIqama)
            .putInt(k + "sizeDhikr", sizeDhikr)
            .putInt(k + "sizeCalendar", sizeCalendar)
            .putBoolean(k + "followSystem", followSystem)
            .apply()
    }

    companion object {
        const val BG_SOLID = 0
        const val BG_GRADIENT = 1
        const val BG_IMAGE = 2

        const val GRADIENT_DIAGONAL = 0
        const val GRADIENT_HORIZONTAL = 1
        const val GRADIENT_VERTICAL = 2

        const val LAYOUT_AUTO = 0
        const val LAYOUT_SMALL = 1
        const val LAYOUT_ROW = 2
        const val LAYOUT_LIST = 3
        const val LAYOUT_STRIP = 4
        const val LAYOUT_LARGE = 5
        const val LAYOUT_TIMELINE = 6
        const val LAYOUT_FOCUS = 7
        const val LAYOUT_CARDS = 8
        const val LAYOUT_SPLIT = 9
        const val LAYOUT_DHIKR = 10
        const val LAYOUT_MINIMAL = 11
        const val LAYOUT_HIJRI_CALENDAR = 12
        const val LAYOUT_CALENDAR_SUMMARY = 13
        const val LAYOUT_SUN = 14
        const val LAYOUT_ATHAN = 15
        const val LAYOUT_RAMADAN = 16
        const val LAYOUT_FRIDAY = 17
        const val LAYOUT_QIBLA = 18
        const val LAYOUT_AYAH = 19
        const val LAYOUT_WEEK = 20
        const val LAYOUT_DAY_PROGRESS = 21
        const val LAYOUT_SEASON = 22
        const val LAYOUT_PARENTS = 23
        const val LAYOUT_QURAN_PROGRESS = 24
        const val LAYOUT_DHIKR_COUNTER = 25
        const val LAYOUT_PRAYER_LOG = 26
        const val LAYOUT_WEEK_STATS = 27
        const val LAYOUT_WORLD = 28
        const val LAYOUT_TRAVEL = 29
        const val LAYOUT_WEATHER = 30
        const val LAYOUT_MOSQUE = 31
        const val LAYOUT_HORIZONTAL = 32
        const val LAYOUT_ROOFA = 33
        const val LAYOUT_SUNNAH = 34
        const val LAYOUT_DAILY_SUNNAH = 35

        const val FONT_NORMAL = 0
        const val FONT_BOLD = 1
        const val FONT_LIGHT = 2
        const val FONT_CONDENSED = 3

        const val INK_FILL = 0
        const val INK_STROKE = 1
        const val INK_BOTH = 2

        const val ROOFA_TIME_12 = 0        // 04:52, as in the preset
        const val ROOFA_TIME_12_SHORT = 1  // 4:52
        const val ROOFA_TIME_24 = 2        // 16:52
        const val ROOFA_NEXT_TIME = 0      // «العصر 2:52 م»
        const val ROOFA_NEXT_LEFT = 1      // «العصر بعد 1:20»

        const val FOOTER_NONE = 0
        const val FOOTER_HIJRI = 1
        const val FOOTER_NEXT = 2
        const val FOOTER_DHIKR = 3
        const val FOOTER_WEATHER = 4

        const val DIGITS_LATIN = 0
        const val DIGITS_ARABIC = 1

        const val HIGHLIGHT_BOX = 0
        const val HIGHLIGHT_COLOR = 1
        const val HIGHLIGHT_NONE = 2

        private fun prefs(ctx: Context) = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE)

        /** Prefix of the last saved design (see [save]). */
        private const val LAST = "last."

        fun imageFile(ctx: Context, id: Int) = File(ctx.filesDir, "bg_$id.jpg")

        /** The last saved background picture, for new widgets. */
        fun lastImageFile(ctx: Context) = File(ctx.filesDir, "bg_last.jpg")

        fun load(ctx: Context, id: Int): WidgetStyle {
            val p = prefs(ctx)
            var k = "$id."
            if (!p.contains(k + "color1")) {
                // A new widget starts with the last design saved, so removing a widget and
                // adding it again keeps the look.
                if (!p.contains(LAST + "color1")) return default(ctx)
                k = LAST
                val image = File(ctx.filesDir, "bg_last.jpg")
                if (image.exists() && !imageFile(ctx, id).exists()) image.copyTo(imageFile(ctx, id))
            }
            val d = WidgetStyle()
            val style = WidgetStyle(
                bgType = p.getInt(k + "bgType", d.bgType),
                color1 = p.getInt(k + "color1", d.color1),
                color2 = p.getInt(k + "color2", d.color2),
                gradientDir = p.getInt(k + "gradientDir", d.gradientDir),
                opacity = p.getInt(k + "opacity", d.opacity),
                radiusDp = p.getInt(k + "radiusDp", d.radiusDp),
                dim = p.getInt(k + "dim", d.dim),
                borderDp = p.getInt(k + "borderDp", d.borderDp),
                borderColor = p.getInt(k + "borderColor", d.borderColor),
                // Widgets saved before the choice existed take the app's cut corners too.
                cut = p.getBoolean(k + "cut", true),
                textColor = p.getInt(k + "textColor", d.textColor),
                numberColor = p.getInt(k + "numberColor", d.numberColor),
                accentColor = p.getInt(k + "accentColor", d.accentColor),
                textScale = p.getInt(k + "textScale", d.textScale),
                fontStyle = p.getInt(k + "fontStyle", d.fontStyle),
                digits = p.getInt(k + "digits", d.digits),
                highlight = p.getInt(k + "highlight", d.highlight),
                layout = p.getInt(k + "layout", d.layout),
                showCity = p.getBoolean(k + "showCity", d.showCity),
                showHijri = p.getBoolean(k + "showHijri", d.showHijri),
                showGregorian = p.getBoolean(k + "showGregorian", d.showGregorian),
                showSunrise = p.getBoolean(k + "showSunrise", d.showSunrise),
                showCountdown = p.getBoolean(k + "showCountdown", d.showCountdown),
                showAmPm = p.getBoolean(k + "showAmPm", d.showAmPm),
                showDhikr = p.getBoolean(k + "showDhikr", d.showDhikr),
                showWeather = p.getBoolean(k + "showWeather", d.showWeather),
                showRoofaDetails = p.getBoolean(k + "showRoofaDetails", d.showRoofaDetails),
                showImams = p.getBoolean(k + "showImams", d.showImams),
                showRoofaNext = p.getBoolean(k + "showRoofaNext", d.showRoofaNext),
                showRoofaWeather = p.getBoolean(k + "showRoofaWeather", d.showRoofaWeather),
                showRoofaDate = p.getBoolean(k + "showRoofaDate", d.showRoofaDate),
                showRoofaHijri = p.getBoolean(k + "showRoofaHijri", d.showRoofaHijri),
                showRoofaCity = p.getBoolean(k + "showRoofaCity", d.showRoofaCity),
                roofaClockColor = p.getInt(k + "roofaClockColor", d.roofaClockColor),
                roofaClockSize = p.getInt(k + "roofaClockSize", d.roofaClockSize),
                roofaClockAlpha = p.getInt(k + "roofaClockAlpha", d.roofaClockAlpha),
                roofaClockInk = p.getInt(k + "roofaClockInk", d.roofaClockInk),
                roofaClockStroke = p.getInt(k + "roofaClockStroke", d.roofaClockStroke),
                roofaDayColor = p.getInt(k + "roofaDayColor", d.roofaDayColor),
                roofaDaySize = p.getInt(k + "roofaDaySize", d.roofaDaySize),
                roofaDayAlpha = p.getInt(k + "roofaDayAlpha", d.roofaDayAlpha),
                roofaDayInk = p.getInt(k + "roofaDayInk", d.roofaDayInk),
                roofaDayStroke = p.getInt(k + "roofaDayStroke", d.roofaDayStroke),
                roofaDayFont = p.getString(k + "roofaDayFont", d.roofaDayFont) ?: d.roofaDayFont,
                roofaDynamic = p.getBoolean(k + "roofaDynamic", d.roofaDynamic),
                roofaScale = p.getInt(k + "roofaScale", d.roofaScale),
                roofaClockShow = p.getBoolean(k + "roofaClockShow", d.roofaClockShow),
                roofaClockFade = p.getInt(k + "roofaClockFade", d.roofaClockFade),
                roofaClockOffset = p.getInt(k + "roofaClockOffset", d.roofaClockOffset),
                roofaClockWidth = p.getInt(k + "roofaClockWidth", d.roofaClockWidth),
                roofaTimeFormat = p.getInt(k + "roofaTimeFormat", d.roofaTimeFormat),
                roofaDayShow = p.getBoolean(k + "roofaDayShow", d.roofaDayShow),
                roofaKnockout = p.getBoolean(k + "roofaKnockout", d.roofaKnockout),
                roofaDayOffset = p.getInt(k + "roofaDayOffset", d.roofaDayOffset),
                roofaDayOnTop = p.getBoolean(k + "roofaDayOnTop", d.roofaDayOnTop),
                roofaLinesColor = p.getInt(k + "roofaLinesColor", d.roofaLinesColor),
                roofaLinesAlpha = p.getInt(k + "roofaLinesAlpha", d.roofaLinesAlpha),
                roofaLinesSize = p.getInt(k + "roofaLinesSize", d.roofaLinesSize),
                roofaIconColor = p.getInt(k + "roofaIconColor", d.roofaIconColor),
                roofaTopOffset = p.getInt(k + "roofaTopOffset", d.roofaTopOffset),
                roofaBottomOffset = p.getInt(k + "roofaBottomOffset", d.roofaBottomOffset),
                roofaNextMode = p.getInt(k + "roofaNextMode", d.roofaNextMode),
                roofaShadow = p.getBoolean(k + "roofaShadow", d.roofaShadow),
                roofaClockFont = p.getString(k + "roofaClockFont", d.roofaClockFont) ?: d.roofaClockFont,
                roofaClockWeight = p.getInt(k + "roofaClockWeight", d.roofaClockWeight),
                roofaClockSpacing = p.getInt(k + "roofaClockSpacing", d.roofaClockSpacing),
                roofaClockX = p.getInt(k + "roofaClockX", d.roofaClockX),
                roofaDayWidth = p.getInt(k + "roofaDayWidth", d.roofaDayWidth),
                roofaDayWeight = p.getInt(k + "roofaDayWeight", d.roofaDayWeight),
                roofaDayX = p.getInt(k + "roofaDayX", d.roofaDayX),
                roofaKnockGap = p.getInt(k + "roofaKnockGap", d.roofaKnockGap),
                roofaGlow = p.getInt(k + "roofaGlow", d.roofaGlow),
                footer = p.getInt(k + "footer", d.footer),
                showIqamaBar = p.getBoolean(k + "showIqamaBar", d.showIqamaBar),
                showTimeColors = p.getBoolean(k + "showTimeColors", d.showTimeColors),
                dhikrCount = p.getInt(k + "dhikrCount", d.dhikrCount),
                dhikrIndex = p.getInt(k + "dhikrIndex", d.dhikrIndex),
                fontKey = p.getString(k + "fontKey", d.fontKey) ?: d.fontKey,
                sizeHeader = p.getInt(k + "sizeHeader", d.sizeHeader),
                sizeNext = p.getInt(k + "sizeNext", d.sizeNext),
                sizeCountdown = p.getInt(k + "sizeCountdown", d.sizeCountdown),
                sizeNames = p.getInt(k + "sizeNames", d.sizeNames),
                sizeTimes = p.getInt(k + "sizeTimes", d.sizeTimes),
                sizeIqama = p.getInt(k + "sizeIqama", d.sizeIqama),
                sizeDhikr = p.getInt(k + "sizeDhikr", d.sizeDhikr),
                sizeCalendar = p.getInt(k + "sizeCalendar", d.sizeCalendar),
                followSystem = p.getBoolean(k + "followSystem", d.followSystem),
            )
            // The old «الأذان (شعار)» composition is retired: existing widgets fall back to auto.
            if (style.layout == LAYOUT_ATHAN) style.layout = LAYOUT_AUTO
            // A new widget takes the last design once and then keeps it as its own, so later
            // changes to other widgets don't reach it.
            if (k == LAST) style.write(ctx, "$id.")
            return style.resolveAppearance(ctx)
        }

        fun delete(ctx: Context, id: Int) {
            val p = prefs(ctx)
            val editor = p.edit()
            p.all.keys.filter { it.startsWith("$id.") }.forEach { editor.remove(it) }
            editor.apply()
            imageFile(ctx, id).delete()
        }

        /** The phone's own light/dark mode (not the app's theme choice). */
        fun systemNight(ctx: Context): Boolean =
            (ctx.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        /** New widgets follow the phone's light/dark mode, like the system's own widgets. */
        fun default(ctx: Context): WidgetStyle =
            Presets.MITHANA_LIGHT.copy(followSystem = true).resolveAppearance(ctx)
    }
}

object Presets {
    private fun c(v: Long) = v.toInt()

    /** The app's identity: cream / navy, brown-gold, the zellige teal for the next prayer, cut corners. */
    val MITHANA_LIGHT = WidgetStyle(
        color1 = c(0xFFF6F2EA), opacity = 97, radiusDp = 14, cut = true,
        borderDp = 1, borderColor = c(0x6683631F),
        textColor = c(0xFF1C1B19), numberColor = c(0xFF5C4511), accentColor = c(0xFF2F7F78),
    )
    val MITHANA_DARK = WidgetStyle(
        color1 = c(0xFF121726), opacity = 97, radiusDp = 14, cut = true,
        borderDp = 1, borderColor = c(0x55E0B84F),
        textColor = c(0xFFECE9E2), numberColor = c(0xFFE0B84F), accentColor = c(0xFF6FC2B8),
    )

    val ONE_UI_LIGHT = WidgetStyle(
        color1 = c(0xFFFFFFFF), opacity = 92, radiusDp = -1,
        textColor = c(0xFF1C1C1E), accentColor = c(0xFF3E91FF),
    )
    val ONE_UI_DARK = WidgetStyle(
        color1 = c(0xFF1F1F21), opacity = 92, radiusDp = -1,
        textColor = c(0xFFFFFFFF), accentColor = c(0xFF6FB1FF),
    )

    val all: List<Pair<String, WidgetStyle>> = listOf(
        t("مِئذنة فاتح") to MITHANA_LIGHT,
        t("مِئذنة داكن") to MITHANA_DARK,
        t("فاتح") to ONE_UI_LIGHT,
        t("داكن") to ONE_UI_DARK,
        t("شفاف") to WidgetStyle(
            color1 = c(0xFF000000), opacity = 0,
            textColor = c(0xFFFFFFFF), accentColor = c(0xFFFFD54F),
        ),
        t("زجاجي") to WidgetStyle(
            color1 = c(0xFF000000), opacity = 35, borderDp = 1, borderColor = c(0x66FFFFFF),
            textColor = c(0xFFFFFFFF), accentColor = c(0xFF80DEEA),
        ),
        t("إطار") to WidgetStyle(
            color1 = c(0xFF000000), opacity = 0, borderDp = 2, borderColor = c(0xFFFFFFFF),
            textColor = c(0xFFFFFFFF), accentColor = c(0xFFFFD54F),
        ),
        t("ليلي") to WidgetStyle(
            bgType = WidgetStyle.BG_GRADIENT, color1 = c(0xFF0F2027), color2 = c(0xFF2C5364), opacity = 100,
            textColor = c(0xFFFFFFFF), accentColor = c(0xFFFFD54F),
        ),
        t("غروب") to WidgetStyle(
            bgType = WidgetStyle.BG_GRADIENT, gradientDir = WidgetStyle.GRADIENT_VERTICAL,
            color1 = c(0xFF2D1B4E), color2 = c(0xFFE07A5F), opacity = 100,
            textColor = c(0xFFFFFFFF), accentColor = c(0xFFFFE0A3),
        ),
        t("صحراوي") to WidgetStyle(
            bgType = WidgetStyle.BG_GRADIENT, color1 = c(0xFF5D4037), color2 = c(0xFFD7A86E), opacity = 100,
            textColor = c(0xFFFFFFFF), accentColor = c(0xFFFFF3C4),
        ),
        t("أخضر") to WidgetStyle(
            bgType = WidgetStyle.BG_GRADIENT, color1 = c(0xFF004D40), color2 = c(0xFF26A69A), opacity = 100,
            textColor = c(0xFFFFFFFF), accentColor = c(0xFFFFE082),
        ),
        t("ذهبي") to WidgetStyle(
            color1 = c(0xFF14110B), opacity = 95, borderDp = 1, borderColor = c(0xFFC9A44C),
            textColor = c(0xFFF3E6C4), numberColor = c(0xFFE0B84F), accentColor = c(0xFFFFFFFF),
        ),
    )
}
