package com.adhan.widget

import android.view.View
import android.widget.TextView
import com.adhan.widget.EditorRules.Source
import com.adhan.widget.WidgetRenderer.SizeTarget

/**
 * Everything the widget editor can change, as tools and pages of controls. Each control names when
 * it applies ([EditorRow.shown]); nothing is kept behind a «more» button or only in the preview's taps.
 */
internal class EditorTools(private val a: WidgetConfigActivity, private val kit: EditorKit) {
    private val s get() = a.style
    /** The widget as it looks now (with the time of day's colours, when they are on). */
    private val look get() = a.look
    private val caps get() = a.caps
    private val naqsh get() = a.naqsh
    private val haram get() = a.haram

    /** A part of the widget with a size of its own. */
    private class SizePart(val title: String, val target: SizeTarget, val get: (WidgetStyle) -> Int, val set: (WidgetStyle, Int) -> Unit)

    private val sizeParts = listOf(
        SizePart(t("المدينة والتاريخ"), SizeTarget.HEADER, { it.sizeHeader }) { s, v -> s.sizeHeader = v },
        SizePart(t("الصلاة القادمة"), SizeTarget.NEXT, { it.sizeNext }) { s, v -> s.sizeNext = v },
        SizePart(t("العد التنازلي"), SizeTarget.COUNTDOWN, { it.sizeCountdown }) { s, v -> s.sizeCountdown = v },
        SizePart(t("أسماء الصلوات"), SizeTarget.PRAYER_NAMES, { it.sizeNames }) { s, v -> s.sizeNames = v },
        SizePart(t("الأوقات"), SizeTarget.PRAYER_TIMES, { it.sizeTimes }) { s, v -> s.sizeTimes = v },
        SizePart(t("شريط الإقامة"), SizeTarget.IQAMA, { it.sizeIqama }) { s, v -> s.sizeIqama = v; a.sampleIqama = !a.progress },
        SizePart(t("الأذكار والأدعية"), SizeTarget.DHIKR, { it.sizeDhikr }) { s, v -> s.sizeDhikr = v },
        SizePart(t("تقويم الشهر"), SizeTarget.CALENDAR, { it.sizeCalendar }) { s, v -> s.sizeCalendar = v },
    )

    /** The parts whose outline can differ from the rest, by their key. */
    private val outlineParts = listOf(
        WidgetStyle.OUTLINE_HEADER to t("المدينة والتاريخ"), WidgetStyle.OUTLINE_NEXT to t("الصلاة القادمة"),
        WidgetStyle.OUTLINE_NAMES to t("أسماء الصلوات"), WidgetStyle.OUTLINE_TIMES to t("الأوقات"),
        WidgetStyle.OUTLINE_IQAMA to t("شريط الإقامة"), WidgetStyle.OUTLINE_DHIKR to t("الأذكار والأدعية"),
        WidgetStyle.OUTLINE_HIJRI to t("تقويم الشهر"), WidgetStyle.OUTLINE_CLOCK to t("الساعة"),
        WidgetStyle.OUTLINE_DAY to t("اسم اليوم"), WidgetStyle.OUTLINE_LINES to t("نص السطرين"),
    )
    /** The part whose outline is being coloured; "" is all of them. */
    private var outlinePart = ""
    internal val outlinesIqama get() = outlinePart == WidgetStyle.OUTLINE_IQAMA
    /**
     * The parts that can take an outline colour now; the iqama bar too, which is shown as a sample while it is chosen, and
     * «شريط التقدم», whose names are drawn in its picture.
     */
    private fun outlinable(): Set<String> =
        if (!naqsh && SizeTarget.IQAMA in a.targets) a.outlined + WidgetStyle.OUTLINE_IQAMA else a.outlined

    /** The dhikr counter writes in the text's colour (and the weather) in its hint only, where that has room. */
    private fun hinted() = a.drawn != WidgetStyle.LAYOUT_DHIKR_COUNTER || a.seen(R.id.counter_hint)

    private fun signed(v: Int) = if (v > 0) "\u2066+$v\u2069" else "\u2066$v\u2069"
    private fun plain(v: Int) = "$v"
    private fun orNone(v: Int) = if (v == 0) t("بدون") else "$v"

    /** A choice of the widget's own colours: they take over from the phone's or the time of day's as they are now. */
    private fun own(set: (WidgetStyle) -> Unit) {
        a.ownColours()
        set(s)
    }

    /** A choice of what is behind the words: they stay readable on it. */
    private fun ground(set: (WidgetStyle) -> Unit) = own {
        a.startFromInks()
        set(it)
        EditorRules.keepReadable(it, a.wallColour, a.photoColour())
    }

    // ---- the controls that more than one place shows ----

    private val sameAsText = t("مثل لون النص")

    private fun textColour(title: String = t("لون النص"), shown: () -> Boolean) =
        kit.colours(title, { if (naqsh && s.naqshDynamic) NaqshRenderer.mainColor(a, look) else look.textColor }, { c -> own { it.textColor = c; it.naqshDynamic = false } }, shown = shown)

    private fun numbersColour(shown: () -> Boolean) =
        kit.colours(t("لون الأوقات"), { look.numberColor }, { c -> own { it.numberColor = c } }, sameAsText, { look.textColor }, shown = shown)

    private fun accentColour(shown: () -> Boolean) =
        kit.colours(t("لون التمييز"), { look.accentColor }, { c ->
            own { it.accentColor = c }
            // Else the new colour would be nowhere to be seen until the next iqama.
            if (caps.accentOnBar) a.sampleIqama = true
        }, shown = shown)

    private fun size(p: SizePart, title: String = p.title, most: Int = 300, shown: () -> Boolean = { true }) =
        kit.slider(title, 50..most, { p.get(s) }, { p.set(s, it) }, step = 5) { p.target in a.targets && shown() }

    /** The names of a part drawn as another by the bottom line's choice, and when each is right. */
    private fun names(p: SizePart): List<Pair<String, () -> Boolean>> = when (p.target) {
        SizeTarget.DHIKR -> listOf(p.title to { !otherLine() }, t("السطر السفلي") to { otherLine() })
        SizeTarget.IQAMA -> listOf(p.title to { !a.progress }, t("شريط التقدم") to { a.progress })
        else -> listOf(p.title to { true })
    }

    /** The bottom line is a date, the next prayer or the weather, not a dhikr. */
    private fun otherLine() = a.drawn != WidgetStyle.LAYOUT_M_DHIKR && s.footer != WidgetStyle.FOOTER_NONE && s.footer != WidgetStyle.FOOTER_DHIKR

    /** A dhikr mostly fills its place at 100 and can only be made smaller; it grows where there is room left. */
    private fun sizes(p: SizePart, titles: List<Pair<String, () -> Boolean>> = names(p)) = titles.flatMap { (title, on) ->
        if (p.target != SizeTarget.DHIKR) listOf(size(p, title, shown = on))
        else listOf(size(p, title, 100) { on() && dhikrSized() && a.dhikrCanShrink() && !a.dhikrCanGrow() }, size(p, title) { on() && dhikrSized() && a.dhikrCanGrow() })
    }

    /** Before Android 12 the home screen fits a dhikr to its place itself; another bottom line takes its size everywhere. */
    private fun dhikrSized() = android.os.Build.VERSION.SDK_INT >= 31 || otherLine()

    private fun scale() = kit.slider(t("الحجم العام"), 70..160, { s.textScale }, { s.textScale = it }) { caps.scale }

    private fun city() = kit.switch(t("اسم المدينة"), { s.showCity }, { s.showCity = it }) { caps.city }
    private fun hijri() = kit.switch(t("التاريخ الهجري"), { s.showHijri }, { s.showHijri = it }) { caps.hijri && a.writesHijri() }
    private fun gregorian() = kit.switch(t("التاريخ الميلادي"), { s.showGregorian }, { s.showGregorian = it }) { caps.gregorian }
    private fun fast() = kit.switch(t("صيام التطوع"), { s.showFast }, { s.showFast = it; a.sampleFast = it }) { caps.fast }
    private fun weather() = kit.switch(t("الطقس"), { s.showWeather }, { s.showWeather = it }) { caps.weather && hinted() }
    private fun sunrise() = kit.switch(t("وقت الشروق"), { s.showSunrise }, { s.showSunrise = it }) { caps.sunrise }
    private fun countdown() = kit.switch(t("العد التنازلي"), { s.showCountdown }, { s.showCountdown = it }) { caps.countdown }
    // With the app on 24 hours ص/م is never written.
    private fun amPm() = kit.switch(t("ص / م بجانب الأوقات"), { s.showAmPm }, { s.showAmPm = it }) { caps.amPm && !AppPrefs.use24h(a) && a.writesAmPm() }
    private fun iqama() = kit.switch(t("شريط بين الأذان والإقامة"), { s.showIqamaBar }, { s.showIqamaBar = it; a.sampleIqama = it }) { SizeTarget.IQAMA in a.possible }
    private fun highlight() = kit.choices(
        t("تمييز الصلاة القادمة"),
        { listOf(WidgetStyle.HIGHLIGHT_BOX to t("خلفية ولون"), WidgetStyle.HIGHLIGHT_COLOR to t("لون فقط"), WidgetStyle.HIGHLIGHT_NONE to t("بدون")).filter { it.first in caps.highlights } },
        { s.highlight.takeIf { it in caps.highlights } ?: WidgetStyle.HIGHLIGHT_COLOR }, { s.highlight = it },
        // «الشروق والغروب» has one prayer to mark, Maghrib, so only while it is the next.
    ) { caps.highlights.size > 1 && (a.drawn != WidgetStyle.LAYOUT_SUN || PrayerRepo.next(a).index == PrayerCalculator.MAGHRIB) }

    private fun footer() = kit.choices(
        t("السطر السفلي"),
        {
            listOf(
                WidgetStyle.FOOTER_NONE to t("بدون"), WidgetStyle.FOOTER_DHIKR to t("ذكر / دعاء"), WidgetStyle.FOOTER_HIJRI to t("تاريخ هجري"),
                WidgetStyle.FOOTER_NEXT to t("الصلاة القادمة"), WidgetStyle.FOOTER_WEATHER to t("الطقس"), WidgetStyle.FOOTER_PROGRESS to t("شريط التقدم"),
            )
        },
        { if (s.footer == WidgetStyle.FOOTER_NONE && s.showDhikr) WidgetStyle.FOOTER_DHIKR else s.footer },
        // One bottom line: the dhikr is one of its choices, so the two settings move together.
        { s.footer = it; s.showDhikr = it == WidgetStyle.FOOTER_DHIKR },
    ) { caps.footer }

    private fun travelCity() = kit.button(
        { t("مدينة السفر: {0}", AppPrefs.travel(a)?.name ?: t("غير محددة")) }, { a.pickTravelCity() }, icon = R.drawable.ic_flight,
    ) { a.drawn == WidgetStyle.LAYOUT_TRAVEL }

    /** The world clock's two cities beside the user's own. */
    private fun worldCities() = listOf(t("المدينة الأولى"), t("المدينة الثانية")).mapIndexed { i, title ->
        kit.button({ title + ": " + WidgetRenderer.worldCities(a, s)[i].first }, { a.pickWorldCity(i, title) }, icon = R.drawable.ic_location) { a.drawn == WidgetStyle.LAYOUT_WORLD }
    }

    private fun mosque() = kit.button(
        { t("المسجد: {0}", AppPrefs.mosqueName(a).ifBlank { t("غير محدد") }) }, { a.pickMosque() }, icon = R.drawable.ic_mosque,
    ) { a.drawn == WidgetStyle.LAYOUT_MOSQUE }

    private fun imams() = kit.switch(t("جدول أئمة الحرم لليوم كامل"), { s.showImams }, { s.showImams = it }) { haram && a.fit.second >= 170 }

    private fun outlineColour(part: () -> String, then: () -> Unit = {}, shown: () -> Boolean) = kit.colours(
        t("لون الحدّ"), { s.outlineOverride(part()) }, { c -> s.setOutlineOverride(part(), c); then() },
        t("مثل لون الحدّ العام"), { s.textOutlineColor }, shown = shown,
    )

    /** «الكل» is all of them: a part's own colour gives way to it. */
    private fun allOutlines(shown: () -> Boolean) = kit.colours(
        t("لون الحدّ"), { s.textOutlineColor }, { c -> s.textOutlineColor = c; s.textOutlineParts = "" }, shown = shown,
    )

    // ---- the tools ----

    private fun note(text: () -> String?) = kit.note({ text() != null }) { text().orEmpty() }

    private val design = EditorTool("design", t("التصميم"), R.drawable.ic_nav_widgets, listOf(EditorPage(t("التصميم"), listOf(
        // The saved choice doesn't suit this size: say what happens instead of hiding it silently.
        note { a.unsuitable()?.let { t("تخطيط «{0}» ما يناسب هذا الحجم، فيظهر التخطيط التلقائي بداله.", it) } },
    )) { a.designGrid }))

    private val looks = EditorTool("look", t("المظهر"), R.drawable.ic_sparkle, listOf(EditorPage(t("المظهر"), listOf(
        kit.choices(t("الألوان"), { listOf(Source.PHONE to t("مثل الجوال"), Source.DAY to t("حسب وقت اليوم"), Source.OWN to t("مخصص")) },
            { EditorRules.source(s) }, { a.takeColoursFrom(it) }),
    )) { a.lookGrid })) { !haram }

    private val background = EditorTool("background", t("الخلفية"), R.drawable.ic_image, listOf(EditorPage(t("الخلفية"), listOf(
        note { if (haram) t("الخلفية صورة الحرم المختار في الإعدادات، وتتغيّر كل ساعة") else null },
        kit.choices(null, { listOf(WidgetStyle.BG_SOLID to t("لون"), WidgetStyle.BG_GRADIENT to t("تدرّج"), WidgetStyle.BG_IMAGE to t("صورة"), EditorRules.NONE to t("بدون")) },
            { EditorRules.background(look) }, { kind ->
                // With no picture yet nothing changes until one is picked: the picker may be left.
                if (kind == WidgetStyle.BG_IMAGE && !a.hasImage()) a.launchPicker()
                // The one already on show, tapped again, is no choice of the widget's own colours.
                else if (kind != EditorRules.background(look)) ground { EditorRules.setBackground(it, kind) }
            }) { !haram },
        kit.button({ t("اختر صورة من المعرض") }, { a.launchPicker() }, icon = R.drawable.ic_image) { !haram && bg(WidgetStyle.BG_IMAGE) },
        kit.colours(t("لون الخلفية"), { look.color1 }, { c -> ground { it.color1 = c } }) { !haram && (bg(WidgetStyle.BG_SOLID) || bg(WidgetStyle.BG_GRADIENT)) },
        kit.colours(t("اللون الثاني للتدرّج"), { look.color2 }, { c -> ground { it.color2 = c } }) { !haram && bg(WidgetStyle.BG_GRADIENT) },
        kit.choices(t("اتجاه التدرّج"), { listOf(0 to t("قطري"), 1 to t("أفقي"), 2 to t("عمودي")) }, { s.gradientDir }, { s.gradientDir = it }) { !haram && bg(WidgetStyle.BG_GRADIENT) },
        kit.slider(t("تعتيم الصورة"), 0..80, { s.dim }, { v -> ground { it.dim = v } }) { !haram && bg(WidgetStyle.BG_IMAGE) },
        kit.slider(t("الشفافية"), 0..EditorRules.MAX_CLEAR, { 100 - look.opacity }, { v -> ground { it.opacity = 100 - v } }) { !haram && EditorRules.background(look) != EditorRules.NONE },
        kit.switch(t("الزخرفة"), { EditorRules.hasOrnament(look) }, { on ->
            val shown = EditorRules.background(look)
            // The time of day's colours would bring a background of their own once the ornament isn't alone.
            if (!on && shown == EditorRules.NONE && s.showTimeColors) a.ownColours()
            EditorRules.setOrnament(s, on, shown)
        }) { !haram },
        mosque(),
    ))))

    private fun bg(kind: Int) = EditorRules.background(look) == kind

    private val colours = EditorTool("colours", t("الألوان"), R.drawable.ic_palette, listOf(
        EditorPage(t("النص"), listOf(
            // Naqsh follows the wallpaper's colour until a colour of its own is picked, or the time of day's.
            kit.switch(t("لون من خلفية الجوال"), { s.naqshDynamic }, { s.naqshDynamic = it }) { naqsh && !s.showTimeColors && android.os.Build.VERSION.SDK_INT >= 27 && naqshTakesGeneral() && wallpaperShows() },
            // Over the Haram's photo all the text is white.
            textColour { hinted() && !haram && (!naqsh || naqshTakesGeneral() || EditorRules.hasOrnament(look)) },
        )),
        EditorPage(t("الأوقات"), listOf(numbersColour { caps.numbers && !haram })),
        EditorPage(t("التمييز"), listOf(accentColour { caps.accent && !haram && (!naqsh || naqshIcons() && s.naqshIconColor == 0) }, highlight())),
        EditorPage(t("حدّ النص"), listOf(
            kit.slider(t("السماكة"), 0..5, { s.textOutline }, { s.textOutline = it }, ::orNone),
            kit.choices(null, { listOf("" to t("الكل")) + outlineParts.filter { it.first in outlinable() }.map { if (it.first == WidgetStyle.OUTLINE_IQAMA && !s.showIqamaBar) it.first to t("شريط التقدم") else it } }, { outlinePart.takeIf { it in outlinable() }.orEmpty() }, {
                outlinePart = it
                a.sampleIqama = outlinesIqama
            }) { s.textOutline > 0 && outlinable().size > 1 },
            allOutlines { s.textOutline > 0 && outlinePart !in outlinable() },
            outlineColour({ outlinePart }, then = { a.sampleIqama = outlinesIqama }) { s.textOutline > 0 && outlinePart in outlinable() },
        )),
    ))

    private val font = EditorTool("font", t("الخط"), R.drawable.ic_font, listOf(EditorPage(t("الخط"), listOf(
        kit.button({
            val f = FontCatalog.byKey(WidgetRenderer.fontKey(a, s))
            when { s.fontKey.isEmpty() -> t("مثل خط التطبيق ({0})", AppFonts.label(AppFonts.key(a))); else -> f?.label ?: t("خط الجوال") }
        }, {
            AppFonts.pick(a, s.fontKey, title = t("خط الويدجت"), followApp = true) { key -> a.edit { s.fontKey = key; if (!phoneFont() && s.fontStyle > WidgetStyle.FONT_BOLD) s.fontStyle = WidgetStyle.FONT_NORMAL } }
        }, { FontCatalog.byKey(WidgetRenderer.fontKey(a, s))?.let { f -> runCatching { androidx.core.content.res.ResourcesCompat.getFont(a, f.font) }.getOrNull() } }) { !naqsh || naqshLines() },
        // Light and condensed are variants of the phone's font only.
        kit.choices(t("السماكة"), { (listOf(0 to t("عادي"), 1 to t("عريض")) + if (phoneFont()) listOf(2 to t("رفيع"), 3 to t("مكثّف")) else emptyList()) }, { EditorRules.weight(s, phoneFont()) }, { s.fontStyle = it }) { caps.weight },
        kit.choices(t("الأرقام"), { listOf(0 to "123", 1 to "١٢٣") }, { s.digits }, { s.digits = it }) { a.writesDigits() },
    ))))

    /** Naqsh's clock, day or lines take the general colour (the wallpaper's, or the text's). */
    private fun naqshTakesGeneral() = s.naqshClockShow && s.naqshClockColor == 0 || s.naqshDayShow && s.naqshDayColor == 0 ||
        naqshLines() && s.naqshLinesColor == 0

    /** The wallpaper's colour differs from the text's here: one that would vanish on the background isn't used. */
    private fun wallpaperShows() = NaqshRenderer.mainColor(a, look.copy(naqshDynamic = true)) != look.textColor

    private fun naqshLines() = s.showNaqshNext || EditorRules.naqshBottom(s)

    /** Naqsh's lines show an icon in a colour of ours (the weather's picture has its own). */
    private fun naqshIcons() = s.showNaqshNext || s.showNaqshDetails && s.showNaqshCity

    private fun phoneFont() = FontCatalog.byKey(WidgetRenderer.fontKey(a, s)) == null

    private val sizes = EditorTool("sizes", t("الأحجام"), R.drawable.ic_text_size, listOf(EditorPage(t("الأحجام"),
        listOf(scale()) + sizeParts.flatMap { sizes(it) } + kit.action(t("إرجاع الأحجام"), {
            a.edit { s.textScale = 100; sizeParts.forEach { it.set(s, 100) }; a.sampleIqama = false }
        }) { (caps.scale && s.textScale != 100) || sizeParts.any { it.target in a.targets && it.get(s) != 100 && (it.target != SizeTarget.DHIKR || dhikrSized()) } },
    )))

    private val shape = EditorTool("shape", t("الشكل"), R.drawable.ic_corners, listOf(EditorPage(t("الشكل"), listOf(
        kit.choices(t("شكل الزوايا"), { listOf(true to t("مشطوفة"), false to t("دائرية")) }, { s.cut }, { s.cut = it }) { edged() || EditorRules.hasTiles(s, a.drawn, caps.highlights, a.seen(R.id.dhikr_box)) },
        kit.switch(t("زوايا النظام (تطابق جوالك)"), { s.radiusDp < 0 }, { s.radiusDp = if (it) -1 else 24 }) { edged() },
        kit.slider(t("حجم الزوايا"), 0..40, { s.radiusDp }, { s.radiusDp = it }, ::plain) { edged() && s.radiusDp >= 0 },
        kit.slider(t("الإطار"), 0..6, { look.borderDp }, { a.setBorder(it) }, ::orNone) { !haram },
        kit.colours(t("لون الإطار"), { look.borderColor }, { c -> own { it.borderColor = c } }, alpha = true) { !haram && look.borderDp > 0 },
    ))))

    private fun edged() = haram || EditorRules.hasEdge(look)

    private val content = EditorTool("content", t("المحتوى"), R.drawable.ic_list_check, listOf(
        EditorPage(t("معلومات اليوم"), listOf(city(), hijri(), gregorian(), fast(), weather(), travelCity()) + worldCities() + listOf(mosque(), imams())),
        EditorPage(t("المواقيت"), listOf(countdown(), sunrise(), amPm(), iqama())),
        EditorPage(t("السطر السفلي"), listOf(footer())),
    ))

    // ---- Naqsh: its clock, its day and its two lines, each a tool of its own ----

    private val ink = { listOf(WidgetStyle.INK_FILL to t("ممتلئ"), WidgetStyle.INK_STROKE to t("إطار"), WidgetStyle.INK_BOTH to t("ممتلئ + إطار")) }
    private val sameGeneral = t("مثل اللون العام")
    /** What «the same» stands for in Naqsh: the wallpaper's colour, or the text's. */
    private fun general() = NaqshRenderer.mainColor(a, look)

    private val clock = EditorTool("clock", t("الساعة"), R.drawable.ic_timer, run {
        val on = { s.naqshClockShow }
        listOf(
            EditorPage(t("الشكل"), listOf(
                kit.switch(t("إظهار الساعة"), on, { s.naqshClockShow = it }),
                kit.button({ t("خط الساعة: {0}", NaqshFonts.clockByKey(s.naqshClockFont).label) }, { a.pickClockFont() }, { NaqshFonts.clockTypeface(a, s.naqshClockFont) }, shown = on),
                kit.choices(t("شكل الوقت"), { listOf(0 to "04:52", 1 to "4:52", 2 to "16:52") }, { s.naqshTimeFormat }, { s.naqshTimeFormat = it }, on),
                kit.choices(t("التعبئة"), ink, { s.naqshClockInk }, { s.naqshClockInk = it }, on),
                kit.slider(t("سماكة الإطار"), 1..12, { s.naqshClockStroke }, { s.naqshClockStroke = it }) { on() && s.naqshClockInk != WidgetStyle.INK_FILL },
                kit.slider(t("سماكة الخط"), 0..20, { s.naqshClockWeight }, { s.naqshClockWeight = it }, ::plain, shown = { on() && s.naqshClockInk != WidgetStyle.INK_STROKE }),
            )),
            EditorPage(t("اللون"), listOf(
                kit.colours(t("لون الساعة"), { s.naqshClockColor }, { s.naqshClockColor = it }, sameGeneral, ::general, shown = on),
                kit.slider(t("الشفافية"), 0..100, { 100 - s.naqshClockAlpha }, { s.naqshClockAlpha = 100 - it }, shown = on),
                kit.slider(t("التلاشي للأسفل"), 0..100, { s.naqshClockFade }, { s.naqshClockFade = it }, shown = on),
            )),
            EditorPage(t("الحجم والمكان"), listOf(
                kit.slider(t("الحجم"), 30..200, { s.naqshClockSize }, { s.naqshClockSize = it }, shown = on),
                kit.slider(t("عرض الأرقام"), 40..250, { s.naqshClockWidth }, { s.naqshClockWidth = it }, shown = on),
                kit.slider(t("المسافة بين الأرقام"), -30..60, { s.naqshClockSpacing }, { s.naqshClockSpacing = it }, ::signed, shown = on),
                kit.slider(t("المكان (أعلى / أسفل)"), -40..40, { s.naqshClockOffset }, { s.naqshClockOffset = it }, ::signed, shown = on),
                kit.slider(t("المكان (يمين / يسار)"), -40..40, { s.naqshClockX }, { s.naqshClockX = it }, ::signed, sideways = true, shown = on),
            )),
        )
    }) { naqsh }

    private val day = EditorTool("day", t("اسم اليوم"), R.drawable.ic_event, run {
        val on = { s.naqshDayShow }
        val second = { s.naqshDayFont == Midhana2.KEY }
        // Drawn names (by hand, or the paths of «خط مئذنة الثاني») are filled ink only.
        val typed = { !second() && s.naqshDayFont != NaqshFonts.HAND }
        listOf(
            EditorPage(t("الشكل"), listOf(
                kit.switch(t("إظهار اسم اليوم"), on, { s.naqshDayShow = it }),
                kit.button({ t("خط اليوم: {0}", NaqshFonts.byKey(s.naqshDayFont).label) }, { a.pickDayFont() }, { NaqshFonts.typeface(a, s.naqshDayFont) }, shown = on),
                kit.switch(t("ملمس الحبر"), { s.naqshDayTexture }, { s.naqshDayTexture = it }) { on() && second() },
                kit.choices(t("التعبئة"), ink, { s.naqshDayInk }, { s.naqshDayInk = it }) { on() && typed() },
                kit.slider(t("سماكة الإطار"), 1..12, { s.naqshDayStroke }, { s.naqshDayStroke = it }) { on() && typed() && s.naqshDayInk != WidgetStyle.INK_FILL },
                kit.slider(t("سماكة الخط"), 0..20, { s.naqshDayWeight }, { s.naqshDayWeight = it }, ::plain, shown = { on() && (!typed() || s.naqshDayInk != WidgetStyle.INK_STROKE) }),
            )),
            EditorPage(t("اللون"), listOf(
                kit.colours(t("لون اليوم"), { s.naqshDayColor }, { s.naqshDayColor = it }, sameGeneral, ::general, shown = on),
                kit.slider(t("الشفافية"), 0..100, { 100 - s.naqshDayAlpha }, { s.naqshDayAlpha = 100 - it }, shown = on),
            )),
            EditorPage(t("الحجم والمكان"), listOf(
                kit.slider(t("الحجم"), 30..200, { s.naqshDaySize }, { s.naqshDaySize = it }, shown = on),
                kit.slider(t("عرض الكلمة"), 40..250, { s.naqshDayWidth }, { s.naqshDayWidth = it }) { on() && !second() },
                kit.slider(t("عرض الكلمة (مدّ الوصلات)"), Midhana2.MIN..Midhana2.MAX, { s.naqshDayWidth.coerceIn(Midhana2.MIN, Midhana2.MAX) }, { s.naqshDayWidth = it }) { on() && second() },
                kit.slider(t("المكان (أعلى / أسفل)"), -40..40, { s.naqshDayOffset }, { s.naqshDayOffset = it }, ::signed, shown = on),
                kit.slider(t("المكان (يمين / يسار)"), -40..40, { s.naqshDayX }, { s.naqshDayX = it }, ::signed, sideways = true, shown = on),
            )),
        )
    }) { naqsh }

    private val lines = EditorTool("lines", t("السطران"), R.drawable.ic_tune, run {
        val top = { s.showNaqshNext }
        val foot = { s.showNaqshDetails }
        val any = { naqshLines() }
        listOf(
            EditorPage(t("السطر العلوي"), listOf(
                kit.switch(t("إظهار السطر العلوي"), top, { s.showNaqshNext = it }),
                kit.choices(t("يعرض"), { listOf(0 to t("وقت الصلاة القادمة"), 1 to t("الوقت الباقي عليها")) }, { s.naqshNextMode }, { s.naqshNextMode = it }, top),
                kit.switch(t("ص / م بجانب الأوقات"), { s.naqshAmPm }, { s.naqshAmPm = it }) { top() && s.naqshNextMode == WidgetStyle.NAQSH_NEXT_TIME && !AppPrefs.use24h(a) },
                kit.slider(t("المكان (أعلى / أسفل)"), -40..40, { s.naqshTopOffset }, { s.naqshTopOffset = it }, ::signed, shown = top),
            )),
            EditorPage(t("السطر السفلي"), listOf(
                kit.switch(t("إظهار السطر السفلي"), foot, { s.showNaqshDetails = it }),
                kit.switch(t("الطقس"), { s.showNaqshWeather }, { s.showNaqshWeather = it }, foot),
                kit.switch(t("التاريخ الميلادي"), { s.showNaqshDate }, { s.showNaqshDate = it }, foot),
                kit.switch(t("التاريخ الهجري"), { s.showNaqshHijri }, { s.showNaqshHijri = it }, foot),
                kit.switch(t("المدينة"), { s.showNaqshCity }, { s.showNaqshCity = it }, foot),
                kit.slider(t("المكان (أعلى / أسفل)"), -40..40, { s.naqshBottomOffset }, { s.naqshBottomOffset = it }, ::signed) { EditorRules.naqshBottom(s) },
            )),
            EditorPage(t("اللون والحجم"), listOf(
                kit.colours(t("لون النص"), { s.naqshLinesColor }, { s.naqshLinesColor = it }, sameGeneral, ::general, shown = any),
                kit.colours(t("لون الأيقونات"), { s.naqshIconColor }, { s.naqshIconColor = it }, t("مثل لون التمييز"), { look.accentColor }) { naqshIcons() },
                kit.slider(t("الحجم"), 40..250, { s.naqshLinesSize }, { s.naqshLinesSize = it }, shown = any),
                kit.slider(t("الشفافية"), 0..100, { 100 - s.naqshLinesAlpha }, { s.naqshLinesAlpha = 100 - it }, shown = any),
                kit.switch(t("ظل خفيف تحت النص"), { s.naqshShadow }, { s.naqshShadow = it }, any),
            )),
        )
    }) { naqsh }

    private val whole = EditorTool("whole", t("نقش كامل"), R.drawable.ic_fullscreen, run {
        val both = { s.naqshClockShow && s.naqshDayShow }
        listOf(EditorPage(t("عام"), listOf(
            kit.slider(t("الحجم الكلي"), 40..160, { s.naqshScale }, { s.naqshScale = it }),
            kit.choices(t("الترتيب"), { listOf(true to t("اليوم فوق الساعة"), false to t("الساعة فوق اليوم")) }, { s.naqshDayOnTop }, { s.naqshDayOnTop = it }, both),
            kit.switch(t("فصل الكلمة العليا عن اللي تحتها"), { s.naqshKnockout }, { s.naqshKnockout = it }, both),
            kit.slider(t("عرض الفاصل"), 2..20, { s.naqshKnockGap }, { s.naqshKnockGap = it }) { both() && s.naqshKnockout },
            kit.slider(t("ظل الساعة واليوم"), 0..100, { s.naqshGlow }, { s.naqshGlow = it }) { s.naqshClockShow || s.naqshDayShow },
            kit.action(t("رجّع نقش مثل الأصل"), { a.edit { a.resetNaqsh() } }),
        )))
    }) { naqsh }

    val all = listOf(design, looks, clock, day, lines, whole, background, colours, font, sizes, shape, content)

    // ---- a tapped part ----

    /** The Hijri date's own line in the designs with no header. */
    private val hijriLines = setOf("ramadan_hint", "friday_date", "plog_date", "h_title", "season_hint")

    /** The lines that end with the weather in the designs with no header. */
    private val weatherLines = setOf(
        "ramadan_city", "qibla_city", "day_city", "friday_title", "ayah_label", "week_title", "season_sub", "parents_hint",
        "quran_title", "counter_hint", "plog_hint", "sunnah_now", "daily_label", "stats_hint", "world_title", "travel_hint",
        "mosque_hint", "h_title", "hijri_weekday",
    )

    /** The controls of the part [id] of the preview, or the tool that has them. */
    fun part(id: Int, view: View?): EditorTool {
        val name = runCatching { a.resources.getResourceEntryName(id) }.getOrDefault("")
        if (id == View.NO_ID || name == "bg" || name == "root" || view == null) return background
        // The star of the seal and of «ذكر الوقت» is filled with the accent, and what is written on it follows that.
        val star = name.startsWith("m_star") || name == "m_seal" ||
            (a.drawn == WidgetStyle.LAYOUT_M_SEAL || a.drawn == WidgetStyle.LAYOUT_M_DHIKR) && (name == "next_name" || name == "next_time")
        val sized = when {
            star -> sizeParts[1]
            name.startsWith("header") -> sizeParts[0]
            name == "next_countdown" -> sizeParts[2]
            name.startsWith("next_") -> sizeParts[1]
            name.startsWith("iqama") -> sizeParts[5]
            name.startsWith("dhikr") -> sizeParts[6]
            name.endsWith("_name") -> sizeParts[3]
            name.endsWith("_time") || name.endsWith("_cell") -> sizeParts[4]
            name.startsWith("hijri_") -> sizeParts[7]
            else -> null
        }?.takeIf { it.target in a.possible }
        // Bars are drawn in the times' colour (Android 12+, where it can be set), these two icons in the accent.
        val bar = sized == null && view is android.widget.ProgressBar && android.os.Build.VERSION.SDK_INT >= 31
        val icon = name == "qibla_icon" || name == "ramadan_moon"
        if (view !is TextView && sized == null && !bar && !icon) return if (a.drawn == WidgetStyle.LAYOUT_MOSQUE || a.drawn == WidgetStyle.LAYOUT_TRAVEL) content else background
        // The colour this very text is written in, whichever of the three it is.
        val colour = (view as? TextView)?.currentTextColor?.and(0xFFFFFF)
        val l = look
        // The weather card's title is in the accent, though the weather may colour it for now; so is the counter's button.
        val onAccent = star || icon || name == "weather_title" || name == "counter_inc" ||
            // The countdown written on the star takes the star's own ink.
            name == "next_countdown" && (a.drawn == WidgetStyle.LAYOUT_M_SEAL || a.drawn == WidgetStyle.LAYOUT_M_DHIKR)
        // The iqama's bar, or «شريط التقدم», is filled with the accent, and written on in the text's colour.
        val iqamaBar = name.startsWith("iqama")
        // Two of the colours may be the same: each that matches is offered, as either may be this text's.
        val inAccent = onAccent || iqamaBar || colour != null && colour == l.accentColor and 0xFFFFFF
        val inNumbers = bar || colour != null && !onAccent && l.numberColor != 0 && colour == l.numberColor and 0xFFFFFF
        val inText = iqamaBar || colour != null && !onAccent && colour == l.textColor and 0xFFFFFF
        val times = name.endsWith("_time") || name.endsWith("_cell")
        val outline = WidgetOutline.partOf(name)
        val rows = (sized?.let { sizes(it, listOf(t("الحجم") to { true })) } ?: if (bar || icon) emptyList<EditorRow>() else listOf(scale())) + listOfNotNull(
            textColour { !haram && (inText || !inAccent && !inNumbers) && !times },
            numbersColour { !haram && caps.numbers && (inNumbers || times && !star) },
            accentColour { !haram && caps.accent && (inAccent || times) },
            // A live countdown never takes the line.
            outline?.takeIf { name != "next_countdown" }?.let { o -> outlineColour({ o }) { s.textOutline > 0 && o in outlinable() } },
            when {
                name == "header_title" || name.endsWith("_city") || name == "world_local_label" -> city()
                name.startsWith("header") || name in hijriLines || name.startsWith("hijri_") -> hijri()
                name == "next_countdown" -> countdown()
                name.startsWith("iqama") -> if (a.progress) footer() else iqama()
                name.startsWith("dhikr") -> footer()
                name.endsWith("_name") -> sunrise()
                times -> amPm()
                else -> null
            },
            gregorian().takeIf { name.startsWith("header") && name != "header_title" || name.startsWith("hijri_") },
            fast().takeIf { name == "header_date" },
            weather().takeIf { name.startsWith("header") || name in weatherLines },
            imams().takeIf { name == "mosque_imams" || name == "mosque_hint" },
            highlight().takeIf { times || name.endsWith("_name") },
            travelCity(), mosque(),
        ) + worldCities()
        val title = when {
            name == "header_title" -> t("اسم المدينة")
            name.startsWith("header") -> t("التاريخ")
            sized != null -> names(sized).first { it.second() }.first
            bar -> t("شريط التقدم")
            icon -> t("لون التمييز")
            else -> t("النص")
        }
        return EditorTool(PART, title, 0, listOf(EditorPage(title, rows)))
    }

    /** Where a tap on Naqsh's one picture leads: the tool and its page, by the height of the tap. */
    fun naqshAt(y: Float): Pair<EditorTool, Int> = when (NaqshRenderer.partAt(a, look, a.fit.first, a.fit.second, y)) {
        NaqshRenderer.Part.TOP -> lines to 0
        NaqshRenderer.Part.BOTTOM -> lines to 1
        NaqshRenderer.Part.CLOCK -> clock to 0
        NaqshRenderer.Part.DAY -> day to 0
        null -> background to 0
    }

    companion object { const val PART = "part" }
}
