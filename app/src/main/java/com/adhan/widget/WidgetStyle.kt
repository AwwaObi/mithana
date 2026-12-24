package com.adhan.widget

import android.content.Context
import android.content.res.Configuration
import java.io.File
import java.time.ZoneId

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
    /** A line round the letters and digits, 0 = none, else its width in dp (1..5). */
    var textOutline: Int = 0,
    var textOutlineColor: Int = 0xFF1C1C1E.toInt(),
    /** Per-part outline colours over [textOutlineColor], as "part=argb;…" (see [outlineColorFor]). */
    var textOutlineParts: String = "",
    /** Chamfered (cut) corners, the app's own shape, instead of rounded ones. */
    var cut: Boolean = false,
    /**
     * The zellige ornament: [ORNAMENT_AUTO] (with the background, but none over a photo),
     * [ORNAMENT_WITH_BG], [ORNAMENT_ONLY] (the ornament with no background at all), [ORNAMENT_NONE].
     */
    var ornament: Int = ORNAMENT_AUTO,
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
    /** Beside the date, the day before a recommended fast and on it: «صيام غدًا: …». */
    var showFast: Boolean = true,
    var showSunrise: Boolean = true,
    var showCountdown: Boolean = true,
    var showAmPm: Boolean = true,
    /** A dhikr or dua (a new one every 3 minutes), wherever the widget has room for it. */
    var showDhikr: Boolean = true,
    /** Show the current temperature and condition (with an emoji) inside this widget. */
    var showWeather: Boolean = true,
    /** The Haram widget: the day's imam for each prayer, where there is room. */
    var showImams: Boolean = true,
    /** Naqsh's optional day/weather/date/city row under the big clock. */
    var showNaqshDetails: Boolean = true,
    /** Naqsh details can be shown one by one. */
    var showNaqshNext: Boolean = true,
    var showNaqshWeather: Boolean = true,
    var showNaqshDate: Boolean = true,
    var showNaqshHijri: Boolean = true,
    var showNaqshCity: Boolean = true,
    /** Clock and day have separate ink, size, colour and opacity in Naqsh. */
    var naqshClockColor: Int = 0,
    var naqshClockSize: Int = 100,
    var naqshClockAlpha: Int = 100,
    var naqshClockInk: Int = INK_FILL,
    var naqshClockStroke: Int = 2,
    var naqshDayColor: Int = 0,
    var naqshDaySize: Int = 100,
    var naqshDayAlpha: Int = 100,
    var naqshDayInk: Int = INK_FILL,
    var naqshDayStroke: Int = 2,
    var naqshDayFont: String = NaqshFonts.HAND,
    /** «خط مئذنة الثاني»: the pen's ink grain over the letters (on when the font is chosen). */
    var naqshDayTexture: Boolean = true,
    /** Follow the wallpaper's main colour (the preset's «dynamic»), else the text colour. */
    var naqshDynamic: Boolean = true,
    /** Whole composition, in percent of the preset's frame fitted to the widget. */
    var naqshScale: Int = 94,
    var naqshClockShow: Boolean = true,
    /** How much of the clock fades out towards its foot (0 = none). */
    var naqshClockFade: Int = 55,
    /** Moves the clock up (−) or down (+), in percent of the frame's height. */
    var naqshClockOffset: Int = 0,
    /** Width of the clock's digits in percent (narrower makes them tall, like a poster). */
    var naqshClockWidth: Int = 78,
    var naqshTimeFormat: Int = NAQSH_TIME_12,
    var naqshDayShow: Boolean = true,
    /** The part on top is cut out of the other by a thin margin, so it reads clearly. */
    var naqshKnockout: Boolean = true,
    var naqshDayOffset: Int = 0,
    /** The day over the clock (as in the preset) or under it. */
    var naqshDayOnTop: Boolean = true,
    /** The two small lines; 0 = the main colour. */
    var naqshLinesColor: Int = 0,
    var naqshLinesAlpha: Int = 100,
    var naqshLinesSize: Int = 100,
    /** Their icons; 0 = the accent colour. */
    var naqshIconColor: Int = 0,
    var naqshTopOffset: Int = 0,
    var naqshBottomOffset: Int = 0,
    var naqshNextMode: Int = NAQSH_NEXT_TIME,
    /** ص/م beside the top line's prayer time (apart from [showAmPm]: on in every Naqsh made before it). */
    var naqshAmPm: Boolean = true,
    /** A soft shadow under the lines, as in the preset. */
    var naqshShadow: Boolean = true,
    /** The clock's face (see [NaqshFonts.clock]). */
    var naqshClockFont: String = "lalezar",
    /** Extra weight drawn round the clock's strokes, 0 = the font as is. */
    var naqshClockWeight: Int = 0,
    /** Space between the clock's digits, in hundredths of its size (− tighter). */
    var naqshClockSpacing: Int = 0,
    /** Moves the clock right (+) or left (−), in percent of the frame's width. */
    var naqshClockX: Int = 0,
    /** Width of the day's word in percent (wider or narrower than the font draws it). */
    var naqshDayWidth: Int = 100,
    var naqshDayWeight: Int = 0,
    var naqshDayX: Int = 0,
    /** Width of the cut between the day and the clock, in hundredths of the top part's size. */
    var naqshKnockGap: Int = 7,
    /** A soft shadow behind the clock and the day (0 = none). */
    var naqshGlow: Int = 0,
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
    /** The world clock's two cities beside the user's own, as [keptCity] writes them; "" = Makkah, and Madinah. */
    var worldCity1: String = "",
    var worldCity2: String = "",
    /** Local tasbih count for the dhikr-counter widget. */
    var dhikrCount: Int = 0,
    /** User-tapped offset for the rotating dhikr/dua line. */
    var dhikrIndex: Int = 0,
    /** Taps on the text (ayah, hadith, dua): how many texts on from the day's own, on [textDay] only. */
    var textIndex: Int = 0,
    /** The day (epoch day) [textIndex] was tapped on; a new day starts from that day's own text again. */
    var textDay: Long = 0L,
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

    /** The outline colour of [part] (an OUTLINE_… key): its own if set, else the general one. */
    fun outlineColorFor(part: String): Int = outlineOverrides()[part] ?: textOutlineColor

    /** [part]'s own outline colour, or 0 to follow the general one. */
    fun outlineOverride(part: String): Int = outlineOverrides()[part] ?: 0

    fun setOutlineOverride(part: String, color: Int) {
        val map = outlineOverrides().toMutableMap()
        if (color == 0) map.remove(part) else map[part] = color
        textOutlineParts = map.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    private fun outlineOverrides(): Map<String, Int> = textOutlineParts.split(';').mapNotNull {
        val i = it.indexOf('=')
        if (i <= 0) null else it.substring(i + 1).toIntOrNull()?.let { c -> it.substring(0, i) to c }
    }.toMap()

    /** With [followSystem], takes the light or dark colours for the phone's current mode. */
    fun resolveAppearance(ctx: Context): WidgetStyle {
        if (!followSystem) return this
        val night = systemNight(ctx)
        // The app's own look, light or dark with the phone; the corners stay as chosen.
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

    /** The ornament as drawn: [ORNAMENT_AUTO] resolved (none over a photo, else with the background). */
    fun ornamentMode(): Int = when {
        ornament != ORNAMENT_AUTO -> ornament
        bgType == BG_IMAGE -> ORNAMENT_NONE
        else -> ORNAMENT_WITH_BG
    }

    /** Saves this widget's design, and keeps it as the starting design for new widgets. */
    fun save(ctx: Context, id: Int) {
        write(ctx, "$id.")
        write(ctx, LAST)
    }

    /**
     * Made into design [new] as adding a widget from the app does, with the temperature only in
     * today's times. Turned off there, it stays off; off in another design, it says nothing.
     */
    fun startAs(new: Int): WidgetStyle {
        showWeather = new == LAYOUT_AUTO && (showWeather || layout != LAYOUT_AUTO)
        layout = new
        return this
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
            .putInt(k + "textOutline", textOutline)
            .putInt(k + "textOutlineColor", textOutlineColor)
            .putString(k + "textOutlineParts", textOutlineParts)
            .putBoolean(k + "cut", cut)
            .putInt(k + "ornament", ornament)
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
            .putBoolean(k + "showFast", showFast)
            .putBoolean(k + "showSunrise", showSunrise)
            .putBoolean(k + "showCountdown", showCountdown)
            .putBoolean(k + "showAmPm", showAmPm)
            .putBoolean(k + "showDhikr", showDhikr)
            .putBoolean(k + "showWeather", showWeather)
            .putBoolean(k + "showRoofaDetails", showNaqshDetails)
            .putBoolean(k + "showImams", showImams)
            .putBoolean(k + "showRoofaNext", showNaqshNext)
            .putBoolean(k + "showRoofaWeather", showNaqshWeather)
            .putBoolean(k + "showRoofaDate", showNaqshDate)
            .putBoolean(k + "showRoofaHijri", showNaqshHijri)
            .putBoolean(k + "showRoofaCity", showNaqshCity)
            .putInt(k + "roofaClockColor", naqshClockColor)
            .putInt(k + "roofaClockSize", naqshClockSize)
            .putInt(k + "roofaClockAlpha", naqshClockAlpha)
            .putInt(k + "roofaClockInk", naqshClockInk)
            .putInt(k + "roofaClockStroke", naqshClockStroke)
            .putInt(k + "roofaDayColor", naqshDayColor)
            .putInt(k + "roofaDaySize", naqshDaySize)
            .putInt(k + "roofaDayAlpha", naqshDayAlpha)
            .putInt(k + "roofaDayInk", naqshDayInk)
            .putInt(k + "roofaDayStroke", naqshDayStroke)
            .putString(k + "roofaDayFont", naqshDayFont)
            .putBoolean(k + "naqshDayTexture", naqshDayTexture)
            .putBoolean(k + "roofaDynamic", naqshDynamic)
            .putInt(k + "roofaScale", naqshScale)
            .putBoolean(k + "roofaClockShow", naqshClockShow)
            .putInt(k + "roofaClockFade", naqshClockFade)
            .putInt(k + "roofaClockOffset", naqshClockOffset)
            .putInt(k + "roofaClockWidth", naqshClockWidth)
            .putInt(k + "roofaTimeFormat", naqshTimeFormat)
            .putBoolean(k + "roofaDayShow", naqshDayShow)
            .putBoolean(k + "roofaKnockout", naqshKnockout)
            .putInt(k + "roofaDayOffset", naqshDayOffset)
            .putBoolean(k + "roofaDayOnTop", naqshDayOnTop)
            .putInt(k + "roofaLinesColor", naqshLinesColor)
            .putInt(k + "roofaLinesAlpha", naqshLinesAlpha)
            .putInt(k + "roofaLinesSize", naqshLinesSize)
            .putInt(k + "roofaIconColor", naqshIconColor)
            .putInt(k + "roofaTopOffset", naqshTopOffset)
            .putInt(k + "roofaBottomOffset", naqshBottomOffset)
            .putInt(k + "roofaNextMode", naqshNextMode)
            .putBoolean(k + "roofaAmPm", naqshAmPm)
            .putBoolean(k + "roofaShadow", naqshShadow)
            .putString(k + "roofaClockFont", naqshClockFont)
            .putInt(k + "roofaClockWeight", naqshClockWeight)
            .putInt(k + "roofaClockSpacing", naqshClockSpacing)
            .putInt(k + "roofaClockX", naqshClockX)
            .putInt(k + "roofaDayWidth", naqshDayWidth)
            .putInt(k + "roofaDayWeight", naqshDayWeight)
            .putInt(k + "roofaDayX", naqshDayX)
            .putInt(k + "roofaKnockGap", naqshKnockGap)
            .putInt(k + "roofaGlow", naqshGlow)
            .putInt(k + "footer", footer)
            .putBoolean(k + "showIqamaBar", showIqamaBar)
            .putBoolean(k + "showTimeColors", showTimeColors)
            .putString(k + "worldCity1", worldCity1)
            .putString(k + "worldCity2", worldCity2)
            .putInt(k + "dhikrCount", dhikrCount)
            .putInt(k + "dhikrIndex", dhikrIndex)
            .putInt(k + "textIndex", textIndex)
            .putLong(k + "textDay", textDay)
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

        const val ORNAMENT_AUTO = -1
        const val ORNAMENT_WITH_BG = 0
        const val ORNAMENT_ONLY = 1
        const val ORNAMENT_NONE = 2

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
        const val LAYOUT_NAQSH = 33
        const val LAYOUT_SUNNAH = 34
        const val LAYOUT_DAILY_SUNNAH = 35

        /** «تصاميم مِئذنة»: the app's own compositions, customised like the others. */
        const val LAYOUT_M_BOARD = 36
        const val LAYOUT_M_SEAL = 37
        const val LAYOUT_M_FRIEZE = 38
        const val LAYOUT_M_DHIKR = 39
        val MITHANA = setOf(LAYOUT_M_BOARD, LAYOUT_M_SEAL, LAYOUT_M_FRIEZE, LAYOUT_M_DHIKR)

        const val FONT_NORMAL = 0
        const val FONT_BOLD = 1
        const val FONT_LIGHT = 2
        const val FONT_CONDENSED = 3

        /** Parts that can have their own text outline colour ([outlineColorFor]). */
        const val OUTLINE_HEADER = "header"
        const val OUTLINE_NEXT = "next"
        const val OUTLINE_NAMES = "names"
        const val OUTLINE_TIMES = "times"
        const val OUTLINE_IQAMA = "iqama"
        const val OUTLINE_DHIKR = "dhikr"
        const val OUTLINE_HIJRI = "hijri"
        const val OUTLINE_CLOCK = "clock"
        const val OUTLINE_DAY = "day"
        const val OUTLINE_LINES = "lines"

        const val INK_FILL = 0
        const val INK_STROKE = 1
        const val INK_BOTH = 2

        const val NAQSH_TIME_12 = 0        // 04:52, as in the preset
        const val NAQSH_TIME_12_SHORT = 1  // 4:52
        const val NAQSH_TIME_24 = 2        // 16:52
        const val NAQSH_NEXT_TIME = 0      // «العصر 2:52 م»
        const val NAQSH_NEXT_LEFT = 1      // «العصر بعد 1:20»

        const val FOOTER_NONE = 0
        const val FOOTER_HIJRI = 1
        const val FOOTER_NEXT = 2
        const val FOOTER_DHIKR = 3
        const val FOOTER_WEATHER = 4
        /** A bar from the prayer that passed to the next one (the iqama's bar while it is awaited). */
        const val FOOTER_PROGRESS = 5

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
            if (!p.contains("$id.color1")) {
                // A new widget starts with the last design saved, so removing a widget and
                // adding it again keeps the look.
                if (!p.contains(LAST + "color1")) return default(ctx)
                val image = lastImageFile(ctx)
                if (image.exists() && !imageFile(ctx, id).exists()) image.copyTo(imageFile(ctx, id))
                // A new widget takes the last design once and then keeps it as its own, so later
                // changes to other widgets don't reach it.
                return readLast(p).also { it.write(ctx, "$id.") }.resolveAppearance(ctx)
            }
            return read(p, "$id.").resolveAppearance(ctx)
        }

        /**
         * What a widget added now from the app as design [layout] will look like (its picture is
         * [lastImageFile]), for the previews and the sizes offered before it exists. Writes nothing.
         */
        fun forNew(ctx: Context, layout: Int): WidgetStyle {
            val p = prefs(ctx)
            val style = if (p.contains(LAST + "color1")) readLast(p).resolveAppearance(ctx) else default(ctx)
            return style.startAs(layout)
        }

        /**
         * The last design saved. Only the look: the tasbeeh count and the dhikr start afresh, not
         * where the last widget saved had reached.
         */
        private fun readLast(p: android.content.SharedPreferences) = read(p, LAST).apply {
            dhikrCount = 0
            dhikrIndex = 0
            textIndex = 0
            textDay = 0L
        }

        private fun draftKey(id: Int) = "draft.$id."

        /** The editor's unsaved design, kept while Android recreates its screen. */
        fun saveDraft(ctx: Context, id: Int, style: WidgetStyle) = style.write(ctx, draftKey(id))

        /** The unsaved design kept by [saveDraft], or null. */
        fun loadDraft(ctx: Context, id: Int): WidgetStyle? {
            val p = prefs(ctx)
            // In the phone's light or dark as it is now (a theme change is one reason the screen was remade).
            return if (p.contains(draftKey(id) + "color1")) read(p, draftKey(id)).resolveAppearance(ctx) else null
        }

        fun deleteDraft(ctx: Context, id: Int) {
            val p = prefs(ctx)
            val editor = p.edit()
            p.all.keys.filter { it.startsWith(draftKey(id)) }.forEach { editor.remove(it) }
            editor.apply()
        }

        private fun read(p: android.content.SharedPreferences, k: String): WidgetStyle {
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
                textOutline = p.getInt(k + "textOutline", d.textOutline),
                textOutlineColor = p.getInt(k + "textOutlineColor", d.textOutlineColor),
                textOutlineParts = p.getString(k + "textOutlineParts", d.textOutlineParts) ?: "",
                // Widgets saved before the choice existed take the app's cut corners too.
                cut = p.getBoolean(k + "cut", true),
                ornament = p.getInt(k + "ornament", d.ornament),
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
                // It went with the Hijri date before it had a switch: turned off with it, it stays off.
                showFast = p.getBoolean(k + "showFast", p.getBoolean(k + "showHijri", d.showFast)),
                showSunrise = p.getBoolean(k + "showSunrise", d.showSunrise),
                showCountdown = p.getBoolean(k + "showCountdown", d.showCountdown),
                showAmPm = p.getBoolean(k + "showAmPm", d.showAmPm),
                showDhikr = p.getBoolean(k + "showDhikr", d.showDhikr),
                showWeather = p.getBoolean(k + "showWeather", d.showWeather),
                showNaqshDetails = p.getBoolean(k + "showRoofaDetails", d.showNaqshDetails),
                showImams = p.getBoolean(k + "showImams", d.showImams),
                showNaqshNext = p.getBoolean(k + "showRoofaNext", d.showNaqshNext),
                showNaqshWeather = p.getBoolean(k + "showRoofaWeather", d.showNaqshWeather),
                showNaqshDate = p.getBoolean(k + "showRoofaDate", d.showNaqshDate),
                showNaqshHijri = p.getBoolean(k + "showRoofaHijri", d.showNaqshHijri),
                showNaqshCity = p.getBoolean(k + "showRoofaCity", d.showNaqshCity),
                naqshClockColor = p.getInt(k + "roofaClockColor", d.naqshClockColor),
                naqshClockSize = p.getInt(k + "roofaClockSize", d.naqshClockSize),
                naqshClockAlpha = p.getInt(k + "roofaClockAlpha", d.naqshClockAlpha),
                naqshClockInk = p.getInt(k + "roofaClockInk", d.naqshClockInk),
                naqshClockStroke = p.getInt(k + "roofaClockStroke", d.naqshClockStroke),
                naqshDayColor = p.getInt(k + "roofaDayColor", d.naqshDayColor),
                naqshDaySize = p.getInt(k + "roofaDaySize", d.naqshDaySize),
                naqshDayAlpha = p.getInt(k + "roofaDayAlpha", d.naqshDayAlpha),
                naqshDayInk = p.getInt(k + "roofaDayInk", d.naqshDayInk),
                naqshDayStroke = p.getInt(k + "roofaDayStroke", d.naqshDayStroke),
                naqshDayFont = p.getString(k + "roofaDayFont", d.naqshDayFont) ?: d.naqshDayFont,
                naqshDayTexture = p.getBoolean(k + "naqshDayTexture", d.naqshDayTexture),
                naqshDynamic = p.getBoolean(k + "roofaDynamic", d.naqshDynamic),
                naqshScale = p.getInt(k + "roofaScale", d.naqshScale),
                naqshClockShow = p.getBoolean(k + "roofaClockShow", d.naqshClockShow),
                naqshClockFade = p.getInt(k + "roofaClockFade", d.naqshClockFade),
                naqshClockOffset = p.getInt(k + "roofaClockOffset", d.naqshClockOffset),
                naqshClockWidth = p.getInt(k + "roofaClockWidth", d.naqshClockWidth),
                naqshTimeFormat = p.getInt(k + "roofaTimeFormat", d.naqshTimeFormat),
                naqshDayShow = p.getBoolean(k + "roofaDayShow", d.naqshDayShow),
                naqshKnockout = p.getBoolean(k + "roofaKnockout", d.naqshKnockout),
                naqshDayOffset = p.getInt(k + "roofaDayOffset", d.naqshDayOffset),
                naqshDayOnTop = p.getBoolean(k + "roofaDayOnTop", d.naqshDayOnTop),
                naqshLinesColor = p.getInt(k + "roofaLinesColor", d.naqshLinesColor),
                naqshLinesAlpha = p.getInt(k + "roofaLinesAlpha", d.naqshLinesAlpha),
                naqshLinesSize = p.getInt(k + "roofaLinesSize", d.naqshLinesSize),
                naqshIconColor = p.getInt(k + "roofaIconColor", d.naqshIconColor),
                naqshTopOffset = p.getInt(k + "roofaTopOffset", d.naqshTopOffset),
                naqshBottomOffset = p.getInt(k + "roofaBottomOffset", d.naqshBottomOffset),
                naqshNextMode = p.getInt(k + "roofaNextMode", d.naqshNextMode),
                naqshAmPm = p.getBoolean(k + "roofaAmPm", d.naqshAmPm),
                naqshShadow = p.getBoolean(k + "roofaShadow", d.naqshShadow),
                naqshClockFont = p.getString(k + "roofaClockFont", d.naqshClockFont) ?: d.naqshClockFont,
                naqshClockWeight = p.getInt(k + "roofaClockWeight", d.naqshClockWeight),
                naqshClockSpacing = p.getInt(k + "roofaClockSpacing", d.naqshClockSpacing),
                naqshClockX = p.getInt(k + "roofaClockX", d.naqshClockX),
                naqshDayWidth = p.getInt(k + "roofaDayWidth", d.naqshDayWidth),
                naqshDayWeight = p.getInt(k + "roofaDayWeight", d.naqshDayWeight),
                naqshDayX = p.getInt(k + "roofaDayX", d.naqshDayX),
                naqshKnockGap = p.getInt(k + "roofaKnockGap", d.naqshKnockGap),
                naqshGlow = p.getInt(k + "roofaGlow", d.naqshGlow),
                footer = p.getInt(k + "footer", d.footer),
                showIqamaBar = p.getBoolean(k + "showIqamaBar", d.showIqamaBar),
                showTimeColors = p.getBoolean(k + "showTimeColors", d.showTimeColors),
                worldCity1 = p.getString(k + "worldCity1", d.worldCity1) ?: d.worldCity1,
                worldCity2 = p.getString(k + "worldCity2", d.worldCity2) ?: d.worldCity2,
                dhikrCount = p.getInt(k + "dhikrCount", d.dhikrCount),
                dhikrIndex = p.getInt(k + "dhikrIndex", d.dhikrIndex),
                textIndex = p.getInt(k + "textIndex", d.textIndex),
                textDay = p.getLong(k + "textDay", d.textDay),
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
            return style
        }

        fun delete(ctx: Context, id: Int) {
            val p = prefs(ctx)
            val editor = p.edit()
            // Its unsaved editor draft too, if one was left behind.
            p.all.keys.filter { it.startsWith("$id.") || it.startsWith(draftKey(id)) }.forEach { editor.remove(it) }
            editor.apply()
            imageFile(ctx, id).delete()
        }

        /**
         * The designs as they came from the old phone, kept for a day under "-<old id>." (never a
         * real id; [Backup] leaves such keys out like any widget's): Android tells of the new ids one
         * picker entry at a time, and an old id may be a widget's new id in an earlier call.
         */
        private const val COPY = "-"
        private const val COPY_AT = "-0.at"
        private const val COPY_DONE = "-0.done"
        private const val COPY_KEPT = 24 * 60 * 60_000L

        /** Says the copy was made on this phone: Android's backup takes the copy to the next one, never this file. */
        private fun copyMark(ctx: Context) = File(ctx.noBackupFilesDir, "widgets_restored")

        private fun copiedImage(ctx: Context, id: Int) = File(ctx.filesDir, "bg_$id.restored")

        private fun android.content.SharedPreferences.Editor.putAny(k: String, value: Any?) {
            when (value) {
                is Int -> putInt(k, value)
                is Long -> putLong(k, value)
                is Float -> putFloat(k, value)
                is Boolean -> putBoolean(k, value)
                is String -> putString(k, value)
                is Set<*> -> putStringSet(k, value.filterIsInstance<String>().toSet())
            }
        }

        private fun copyIsFresh(ctx: Context, p: android.content.SharedPreferences) = copyMark(ctx).exists() &&
            System.currentTimeMillis() - p.getLong(COPY_AT, 0) in 0 until COPY_KEPT

        /**
         * After a backup is restored the launcher binds the widgets again under new ids: each
         * widget's saved design and picture move from [oldIds] to the matching [newIds].
         */
        fun moveRestored(ctx: Context, oldIds: IntArray, newIds: IntArray) {
            if (minOf(oldIds.size, newIds.size) == 0) return
            val p = prefs(ctx)
            if (!copyIsFresh(ctx, p)) {
                deleteCopy(ctx)
                runCatching { copyMark(ctx).createNewFile() }
                val copy = p.edit().putLong(COPY_AT, System.currentTimeMillis())
                for ((key, value) in p.all) if (key.first().isDigit()) copy.putAny(COPY + key, value)
                copy.apply()
                ctx.filesDir.listFiles().orEmpty().forEach { f ->
                    val id = Regex("bg_(\\d+)\\.jpg").matchEntire(f.name)?.groupValues?.get(1)?.toIntOrNull()
                    if (id != null) runCatching { f.copyTo(copiedImage(ctx, id), overwrite = true) }
                }
            }
            val before = p.getStringSet(COPY_DONE, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
            val pairs = oldIds.zip(newIds).filter { (_, new) -> new !in before }
            val done = before + pairs.map { it.second }
            val all = p.all
            val editor = p.edit().putStringSet(COPY_DONE, done.map { it.toString() }.toSet())
            fun clear(id: Int) = all.keys.filter { it.startsWith("$id.") }.forEach { editor.remove(it) }
            for ((old, new) in pairs) {
                if (old !in done) {
                    clear(old)
                    imageFile(ctx, old).delete()
                }
                clear(new)
            }
            for ((old, new) in pairs) {
                val from = "$COPY$old."
                for ((key, value) in all) if (key.startsWith(from)) editor.putAny("$new." + key.substring(from.length), value)
                val image = copiedImage(ctx, old)
                if (image.exists()) runCatching { image.copyTo(imageFile(ctx, new), overwrite = true) } else imageFile(ctx, new).delete()
            }
            editor.apply()
        }

        /** The copy [moveRestored] keeps goes once every widget has long been told its new id. */
        fun dropRestoreCopy(ctx: Context) {
            val p = prefs(ctx)
            if (p.contains(COPY_AT) && !copyIsFresh(ctx, p)) deleteCopy(ctx)
        }

        private fun deleteCopy(ctx: Context) {
            copyMark(ctx).delete()
            val p = prefs(ctx)
            val editor = p.edit()
            p.all.keys.filter { it.startsWith(COPY) }.forEach { editor.remove(it) }
            editor.apply()
            ctx.filesDir.listFiles().orEmpty().filter { it.name.endsWith(".restored") }.forEach { it.delete() }
        }

        /** [city] as [worldCity1] and [worldCity2] keep it. */
        fun keptCity(city: City) = "${city.lat}|${city.lng}|${city.zone}|${city.name}"

        /** The name, in the app's language now, and the time zone of a city written by [keptCity]; null for none. */
        fun cityOf(kept: String): Pair<String, ZoneId>? = runCatching {
            val (lat, lng, zone, name) = kept.split('|', limit = 4)
            (Cities.nameAt(lat.toDouble(), lng.toDouble()) ?: name) to ZoneId.of(zone)
        }.getOrNull()

        /** The phone's own light/dark mode (not the app's theme choice). */
        fun systemNight(ctx: Context): Boolean =
            (ctx.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        /** New widgets follow the phone's light/dark mode, like the system's own widgets. */
        fun default(ctx: Context): WidgetStyle =
            Presets.MITHANA_LIGHT.copy(followSystem = true, digits = appDigits(ctx)).resolveAppearance(ctx)

        /** The app's digits (١٢٣ or 123) as a widget keeps them. */
        private fun appDigits(ctx: Context) = if (L.digitsChoice(ctx) == L.DIGITS_ARABIC) DIGITS_ARABIC else DIGITS_LATIN

        /** The app's digits were changed: every widget follows, and the design new ones start from. */
        fun followDigits(ctx: Context) {
            val digits = appDigits(ctx)
            // Each keeps its own design: only this is written ([save] would make it the next widget's).
            PrayerWidgetProvider.ids(ctx).forEach { id -> load(ctx, id).apply { this.digits = digits }.write(ctx, "$id.") }
            if (prefs(ctx).contains(LAST + "color1")) prefs(ctx).edit().putInt(LAST + "digits", digits).apply()
        }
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
