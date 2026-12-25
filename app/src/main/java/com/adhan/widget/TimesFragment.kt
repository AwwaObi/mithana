package com.adhan.widget

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator

/**
 * Home tab: next prayer with a live countdown, then today's six times with their iqama.
 * Between an adhan and its iqama, the card counts down to the iqama instead.
 */
class TimesFragment : Fragment(R.layout.fragment_times), Refreshable {
    /** The title row and frieze stay on top while the page scrolls (see [pinHeader]). */
    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        pinHeader(super.onCreateView(inflater, container, savedInstanceState) as android.widget.ScrollView, 2)

    private val icons = intArrayOf(
        R.drawable.ic_p_fajr, R.drawable.ic_p_sunrise, R.drawable.ic_p_dhuhr,
        R.drawable.ic_p_asr, R.drawable.ic_p_maghrib, R.drawable.ic_p_isha,
    )

    private lateinit var tvCity: TextView
    private lateinit var tvDate: TextView
    private lateinit var tvHeroLabel: TextView
    private lateinit var tvNextName: TextView
    private lateinit var tvNextTime: TextView
    private lateinit var tvIqama: TextView
    private lateinit var tvCountdown: TextView
    private lateinit var tvMethod: TextView
    private lateinit var progress: LinearProgressIndicator
    private lateinit var prayers: LinearLayout
    private lateinit var sunTrack: SunTrackView
    private var sunrise: Long? = null
    private var sunset: Long? = null
    private var lastSunset: Long? = null
    private var nextSunrise: Long? = null

    /** The prayer waiting for its iqama: its row's bar and line, moved every second. */
    private var iqamaWindow: PrayerRepo.IqamaWindow? = null
    private var iqamaBar: LinearProgressIndicator? = null
    private var iqamaLine: TextView? = null

    private class Window(val line: TextView, val bar: LinearProgressIndicator, val start: Long, val end: Long)
    private val windows = ArrayList<Window>()

    private fun updateWindows(now: Long) {
        for (w in windows) {
            when (val s = PrayerWindow.state(w.start, w.end, now)) {
                is PrayerWindow.State.NotYet -> {
                    w.line.visibility = View.GONE
                    w.bar.visibility = View.GONE
                }
                is PrayerWindow.State.Open -> {
                    w.line.text = t("باقي {0} على خروج وقتها", AlertPrefs.minutesText(s.leftMinutes).replace(' ', '\u00A0'))
                    w.line.visibility = View.VISIBLE
                    w.bar.progress = s.progress
                    w.bar.visibility = View.VISIBLE
                }
                is PrayerWindow.State.Over -> {
                    w.line.text = t("انتهى وقت الصلاة")
                    w.line.visibility = View.VISIBLE
                    w.bar.visibility = View.GONE
                }
            }
        }
    }

    /** What the countdown runs to, and where its progress bar starts. */
    private var targetMillis = 0L
    /** The day the screen was last bound for: a new day (midnight) binds it again. */
    private var boundDay: java.time.LocalDate? = null
    private var startMillis = 0L
    /** When the sunnah of now gives way to another: its card is bound again. */
    private var sunnahChange = Long.MAX_VALUE
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            updateCountdown()
            handler.postDelayed(this, 1000)
        }
    }

    /**
     * The home screen's dress: a very slight fade where the hero meets the page, and the
     * star where the four shortcut cards meet. (The lattice behind is the activity's, on every screen.)
     */
    /**
     * Wide screens (design system, 2026-11-25; an open fold too since 2026-12-23): from
     * [WideScreen.twoColumns] the page splits in two: the day card and «أوقات اليوم» on the start
     * side, the other blocks beside them ([applyHomeLayout] keeps them there). On a tablet they
     * take five and seven of the 12 columns; on an open fold, half each. The day card becomes a
     * panel with the large cut instead of running edge to edge.
     */
    private fun widenHome(view: View) {
        columns = null  // the last view's, when this screen is made again
        val ctx = view.context
        if (!WideScreen.twoColumns(ctx)) return
        val d = resources.displayMetrics.density
        val page = view.findViewById<ViewGroup>(R.id.timesRoot).getChildAt(0) as LinearLayout
        val hero = view.findViewById<FrameLayout>(R.id.hero)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        val start = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val end = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val fold = WideScreen.contentDp(ctx) < WideScreen.EXPANDED_DP
        row.addView(start, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, if (fold) 1f else 5f))
        row.addView(end, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, if (fold) 1f else 7f).apply {
            marginStart = (WideScreen.GUTTER_DP * d).toInt()
        })
        val heroParams = hero.layoutParams as ViewGroup.MarginLayoutParams
        page.addView(row, page.indexOfChild(hero), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = heroParams.topMargin })
        page.removeView(hero)
        start.addView(hero, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heroParams.height))
        // A panel now, not an edge-to-edge band: the fades go, the large cut comes — erased, so
        // nothing in the background colour sits over the lattice.
        (hero as? FadeEdgesFrameLayout)?.apply {
            fadeEdges = false
            cutCorners = Shapes.LARGE * d
        }
        // Half a fold is narrower than a phone: the card's own margins shrink, its sky still edge to edge.
        if (fold) (view.findViewById<View>(R.id.skyBanner).parent as View).let { inner ->
            val side = (20 * d).toInt()
            inner.setPaddingRelative(side, inner.paddingTop, side, inner.paddingBottom)
            (view.findViewById<View>(R.id.skyBanner).layoutParams as ViewGroup.MarginLayoutParams).apply {
                marginStart = -side
                marginEnd = -side
            }
        }
        columns = start to end
    }

    /** The two columns on a wide screen (start: day card and today's times; end: the rest). */
    private var columns: Pair<LinearLayout, LinearLayout>? = null

    private fun dressHome(view: View) {
        val ctx = view.context
        val d = resources.displayMetrics.density
        // The day card's slight fade at its top and bottom is done by the card itself
        // (FadeEdgesFrameLayout), to nothing, so the lattice behind stays still as the page scrolls.
        val row1 = view.findViewById<View>(R.id.shortcuts1)
        val star = view.findViewById<ZelligeDividerView>(R.id.zelligeStar)
        val row2 = view.findViewById<ViewGroup>(R.id.shortcuts2)
        var placed: List<Int>? = null
        row2.addOnLayoutChangeListener { _, left, top, right, _, _, _, _, _ ->
            // Only when the rows or the cards really moved: the listener runs on every layout pass.
            val now = mutableListOf(left, top, right, row1.bottom)
            for (i in 0 until row2.childCount) row2.getChildAt(i).let { now += listOf(it.left, it.width, it.visibility) }
            if (now == placed) return@addOnLayoutChangeListener
            placed = now
            // Midway in the gap between the two rows (the divider is 22dp).
            star.translationY = (row1.bottom + top) / 2f - 11 * d
            star.visibility = View.VISIBLE
            row2.post { notchUnderStar(row2, star, (top - row1.bottom) / 2f) }
        }
    }

    /**
     * The card of [row] under the divider's star gets a notch in its top edge for the star to sit
     * in, [halfGap] being half the gap between the two rows; the other cards keep a plain edge.
     */
    private fun notchUnderStar(row: ViewGroup, star: ZelligeDividerView, halfGap: Float) {
        val at = IntArray(2)
        star.getLocationOnScreen(at)
        val cx = at[0] + star.width / 2f
        val r = star.starRadius
        val margin = 2 * resources.displayMetrics.density
        val depth = r - halfGap + margin
        for (i in 0 until row.childCount) {
            val card = row.getChildAt(i) as? MaterialCardView ?: continue
            card.getLocationOnScreen(at)
            val under = card.visibility == View.VISIBLE && depth > 0 && cx > at[0] && cx < at[0] + card.width
            // The top edge's path starts where the top-left corner's cut ends.
            val corner = card.shapeAppearanceModel.topLeftCornerSize
                .getCornerSize(android.graphics.RectF(0f, 0f, card.width.toFloat(), card.height.toFloat()))
            val edge = if (under) StarNotchEdge(cx - at[0] - corner, r * 0.75f, depth) else com.google.android.material.shape.EdgeTreatment()
            card.shapeAppearanceModel = card.shapeAppearanceModel.toBuilder().setTopEdge(edge).build()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        tvCity = view.findViewById(R.id.tvCity)
        tvDate = view.findViewById(R.id.tvDate)
        tvHeroLabel = view.findViewById(R.id.tvHeroLabel)
        tvNextName = view.findViewById(R.id.tvNextName)
        tvNextTime = view.findViewById(R.id.tvNextTime)
        val config = resources.configuration
        if (config.fontScale >= 1.8f || (config.fontScale >= 1.3f && config.screenWidthDp < 380)) {
            view.findViewById<LinearLayout>(R.id.heroPrayerRow).orientation = LinearLayout.VERTICAL
            (tvNextTime.layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = 0
                topMargin = (4 * resources.displayMetrics.density).toInt()
                tvNextTime.layoutParams = this
            }
        }
        if (config.fontScale >= 1.3f && config.screenWidthDp < 380) {
            val sky = view.findViewById<View>(R.id.skyBanner)
            sky.layoutParams.height = (148 * resources.displayMetrics.density).toInt()
            sky.requestLayout()
        }
        tvIqama = view.findViewById(R.id.tvIqama)
        tvCountdown = view.findViewById(R.id.tvCountdown)
        tvMethod = view.findViewById(R.id.tvMethod)
        progress = view.findViewById(R.id.progress)
        prayers = view.findViewById(R.id.prayers)
        sunTrack = view.findViewById(R.id.sunTrack)
        sunTrack.typeface = tvCity.typeface
        dressHome(view)
        widenHome(view)
        val titleTaps = ArrayDeque<Long>(5)
        view.findViewById<View>(R.id.homeAppTitle).setOnClickListener {
            val now = SystemClock.uptimeMillis()
            while (titleTaps.isNotEmpty() && now - titleTaps.first() > 5_000) titleTaps.removeFirst()
            titleTaps.addLast(now)
            if (titleTaps.size == 5) {
                titleTaps.clear()
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.app_name)
                    .setMessage(R.string.app_dedication)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
        view.findViewById<View>(R.id.btnAppSettings).setOnClickListener { (activity as? MainActivity)?.openSettings() }
        view.findViewById<View>(R.id.btnAssistant).setOnClickListener { (activity as? MainActivity)?.let(AskAssistant::show) }
        view.findViewById<View>(R.id.quranPill).setOnClickListener { (activity as? MainActivity)?.openQuran() }
        view.findViewById<View>(R.id.qiblaPill).setOnClickListener { (activity as? MainActivity)?.push(QiblaFragment()) }
        view.findViewById<View>(R.id.hadithCard).setOnClickListener { (activity as? MainActivity)?.openHadith() }
        view.findViewById<View>(R.id.dailySunnahCard).setOnClickListener { (activity as? MainActivity)?.push(DailySunanFragment()) }
        view.findViewById<View>(R.id.hadithPill).setOnClickListener { (activity as? MainActivity)?.openHadith() }
        view.findViewById<View>(R.id.savedPill).setOnClickListener { (activity as? MainActivity)?.openHadith(saved = true) }
        view.findViewById<View>(R.id.eventsPill).setOnClickListener { (activity as? MainActivity)?.push(EventsFragment()) }
        view.findViewById<MaterialButton>(R.id.prayerLogShortcut).apply {
            text = t("صلواتي")
            contentDescription = t("صلواتي: السجل والإحصائيات")
            setOnClickListener { (activity as? MainActivity)?.push(PrayerStatsFragment()) }
        }
        view.findViewById<MaterialButton>(R.id.monthTableShortcut).apply {
            setOnClickListener { (activity as? MainActivity)?.push(MonthTableFragment()) }
        }
        // The date opens the coming occasions (Ramadan, the Eids, Arafah, Ashura…).
        tvDate.setOnClickListener { (activity as? MainActivity)?.push(EventsFragment()) }
        tvDate.contentDescription = null
        view.findViewById<View>(R.id.cityPill).setOnClickListener {
            CityPicker.show(requireActivity() as MainActivity)
        }
        val editIqama = View.OnClickListener {
            (activity as? MainActivity)?.let { main ->
                parentFragmentManager.setFragmentResult(OPEN_IQAMA_SETTINGS, Bundle())
                main.openTab(R.id.nav_alerts)
            }
        }
        tvIqama.setOnClickListener(editIqama)
        tvNextTime.setOnClickListener(editIqama)
    }

    /** New weather fetched while this screen shows: drawn at once (the request runs off the main thread). */
    private val weatherArrived: () -> Unit = { handler.post { if (view != null && isResumed) bindWeather(retry = false) } }

    override fun onResume() {
        super.onResume()
        WeatherRepo.onUpdate = weatherArrived
        refresh()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        if (WeatherRepo.onUpdate === weatherArrived) WeatherRepo.onUpdate = null
        handler.removeCallbacks(tick)
    }

    /** The weather pill beside the city; fetched when stale, shown once it arrives. */
    private fun bindWeather(retry: Boolean = true) {
        val v = view ?: return
        val ctx = requireContext()
        val pill = v.findViewById<View>(R.id.weatherPill)
        val w = WeatherRepo.cached(ctx)
        WeatherRepo.refreshIfNeeded(ctx)
        Imams.refreshIfNeeded(ctx)  // the Haram widget's imam, fresh whenever the app is opened
        if (w == null) {
            pill.visibility = View.GONE
            if (retry) handler.postDelayed({ bindWeather(retry = false) }, 5_000)
            return
        }
        pill.visibility = View.VISIBLE
        v.findViewById<android.widget.ImageView>(R.id.ivWeather).setImageResource(WeatherRepo.icon(ctx, w.code))
        v.findViewById<TextView>(R.id.tvWeather).text = L.digits("${w.temp}°")
        pill.contentDescription = t("{0}، {1}°", w.label, w.temp)
    }

    /** «ترتيب الصفحة الرئيسية»: the blocks under the day card in the user's order, hidden ones gone. */
    private fun applyHomeLayout() {
        val v = view ?: return
        val ctx = requireContext()
        val parent = v.findViewById<View>(R.id.todayCard).parent as? ViewGroup ?: return
        val blocks = mapOf(
            HomeLayout.TODAY to listOf(R.id.tvTodayTitle, R.id.todayButtons, R.id.todayCard),
            HomeLayout.SHORTCUTS to listOf(R.id.shortcutsBlock),
            HomeLayout.HADITH to listOf(R.id.hadithCard),
            HomeLayout.SUNNAH to listOf(R.id.sunnahCard),
        ).mapValues { (_, ids) -> ids.map { v.findViewById<View>(it) } }
        val all = blocks.values.flatten()
        // Two columns: today's times stay under the day card, the rest go to the other column in
        // the chosen order.
        columns?.let { (start, end) ->
            all.forEach { (it.parent as? ViewGroup)?.removeView(it) }
            for (key in HomeLayout.order(ctx)) for (view in blocks.getValue(key)) {
                (if (key == HomeLayout.TODAY) start else end).addView(view)
                if (key != HomeLayout.SUNNAH) view.visibility = if (HomeLayout.shown(ctx, key)) View.VISIBLE else View.GONE
                // Each block's own gap back (the one first in its column lost it last time).
                (view.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    val own = view.getTag(R.id.tag_home_margin) as? Int ?: lp.topMargin.also { view.setTag(R.id.tag_home_margin, it) }
                    if (lp.topMargin != own) { lp.topMargin = own; view.layoutParams = lp }
                }
            }
            // The other column starts level with the day card.
            (0 until end.childCount).map(end::getChildAt).firstOrNull { it.visibility != View.GONE }?.let { first ->
                (first.layoutParams as? ViewGroup.MarginLayoutParams)?.let { it.topMargin = 0; first.layoutParams = it }
            }
            return
        }
        // They go back where the first of them was (after the day card), in the chosen order.
        val at = all.minOf { parent.indexOfChild(it) }
        all.forEach { parent.removeView(it) }
        var i = at
        for (key in HomeLayout.order(ctx)) for (view in blocks.getValue(key)) {
            parent.addView(view, i++)
            // The rawatib card shows or hides itself (bindSunnah), with this choice in it.
            if (key != HomeLayout.SUNNAH) view.visibility = if (HomeLayout.shown(ctx, key)) View.VISIBLE else View.GONE
        }
    }

    override fun refresh() {
        if (view == null) return
        val ctx = requireContext()
        applyHomeLayout()
        val loc = AppPrefs.location(ctx)
        val today = PrayerRepo.today(ctx)
        boundDay = today
        val times = PrayerRepo.timesFor(ctx, today)
        val n = PrayerRepo.next(ctx)
        val window = PrayerRepo.currentIqama(ctx)
        val now = System.currentTimeMillis()
        val chosen = AppPrefs.hasChosenLocation(ctx)
        tvCity.text = if (chosen) loc.name else t("{0} (افتراضية)", loc.name)
        view?.findViewById<View>(R.id.cityPill)?.contentDescription =
            t("{0} · تغيير المدينة", tvCity.text)
        bindWeather()
        view?.findViewById<MaterialButton>(R.id.monthTableShortcut)?.text =
            if (Hijri.isRamadan(today, loc.zoneId)) t("إمساكية رمضان") else t("جدول الشهر")
        // The day and the Hijri date, then the Gregorian date.
        val hijri = Hijri.parts(today, loc.zoneId)
        val hijriYear = Hijri.year(today, loc.zoneId)
        view?.findViewById<TextView>(R.id.tvHeroDay)?.text = PrayerRepo.dayName(today)
        val date = t("{0}، {1} {2} {3} هـ\n", "", hijri.day, hijri.monthName, hijriYear).trimStart('،', ',', ' ') +
            java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", PrayerRepo.AR).format(today)
        tvDate.text = L.digits(date)
        // "Official" only applies inside Saudi Arabia; elsewhere it is the Umm al-Qura method.
        val inSaudi = SaudiArea.contains(loc.lat, loc.lng)
        val method = CalcPrefs.method(ctx, loc)
        val approx = PrayerCalculator.approximation(today, loc.lat, loc.lng, loc.zoneId, method, Hijri.isRamadan(today, loc.zoneId))
        tvMethod.text = (
            if (inSaudi && method == CalcMethod.UMM_AL_QURA) t("حسب تقويم أم القرى · الوقت الرسمي المعتمد في المملكة\n")
            else t("محسوبة بطريقة {0} · تقدر تغيّرها من الإعدادات\n", method.label)
            ) +
            when (approx) {
                PrayerCalculator.Approximation.NEAREST_LATITUDE -> t("خط عرض مرتفع: بعض الأوقات اليوم تقريبية (حسب أقرب خط عرض 48.5°)\n")
                PrayerCalculator.Approximation.TWILIGHT_FAJR -> t("الفجر اليوم تقريبي: الشمس لا تنزل {0}° تحت الأفق، فحُسب من جزء من الليل\n", angle(method.fajrAngle))
                PrayerCalculator.Approximation.TWILIGHT_ISHA -> t("العشاء اليوم تقريبي: الشمس لا تنزل {0}° تحت الأفق، فحُسب من جزء من الليل\n", angle(method.ishaAngle))
                PrayerCalculator.Approximation.TWILIGHT_BOTH -> t("الفجر والعشاء اليوم تقريبيان: الشمس لا تنزل تحت الأفق {0}° للفجر و{1}° للعشاء، فحُسبا من جزء من الليل\n", angle(method.fajrAngle), angle(method.ishaAngle))
                PrayerCalculator.Approximation.NONE -> ""
            } +
            if (IqamaPrefs.isDefault(ctx)) t("مدة الإقامة افتراضية، وتقدر تعدّلها لمسجدك من التنبيهات") else t("مدة الإقامة حسب ما ضبطته في التنبيهات")
        val iqamaMinutes = PrayerRepo.iqamaMinutes(ctx)

        // Sunrise and sunset for the sun's arc (Maghrib is sunset in Umm al-Qura), and the
        // neighbouring days' for the night.
        val sun = PrayerRepo.sunTimes(ctx, today)
        sunrise = sun?.first
        sunset = sun?.second
        lastSunset = PrayerRepo.sunTimes(ctx, today.minusDays(1))?.second
        nextSunrise = PrayerRepo.sunTimes(ctx, today.plusDays(1))?.first
        updateShortcuts()

        val iqamaTitle = t("الإقامة")
        val upcomingIqama = PrayerRepo.iqamaMillis(n.index, n.millis, n.date, iqamaMinutes)
        if (window != null) {
            // Adhan done, iqama pending: count down to the iqama.
            tvHeroLabel.text = iqamaTitle
            tvNextName.text = PrayerRepo.name(window.index, today)
            tvNextTime.text = PrayerRepo.formatTime(ctx, window.iqama, withAmPm = true)
            tvIqama.text = t("أُذّن الساعة {0}", PrayerRepo.formatTime(ctx, window.adhan, withAmPm = true))
            startMillis = window.adhan
            targetMillis = window.iqama
        } else {
            tvHeroLabel.text = t("الصلاة القادمة")
            tvNextName.text = PrayerRepo.name(n.index, n.date)
            tvNextTime.text = PrayerRepo.formatTime(ctx, n.millis, withAmPm = true)
            tvIqama.text = when {
                upcomingIqama != null -> "${iqamaTitle} ${PrayerRepo.formatTime(ctx, upcomingIqama, withAmPm = true)}"
                n.index == PrayerCalculator.DHUHR -> t("صلاة الجمعة بعد الخطبة")
                else -> ""
            }
            startMillis = PrayerRepo.previousMillis(ctx, n)
            targetMillis = n.millis
        }
        tvIqama.visibility = if (tvIqama.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        val hasUpcomingIqama = window == null && upcomingIqama != null
        listOf(tvIqama to hasUpcomingIqama, tvNextTime to (window != null)).forEach { (label, editable) ->
            label.isClickable = editable
            label.isFocusable = editable
            label.contentDescription = if (editable) t("{0} · تعديل مدة الإقامة", label.text) else null
        }

        windows.clear()
        // Where each prayer's time ends, from the calculated times as its reminder has it
        // (PrayerCheck.realEnd): the user's own minutes move a mosque's adhan, not the sun.
        val realTimes = PrayerRepo.rawTimesFor(ctx, today)
        val realNextFajr = PrayerRepo.rawTimesFor(ctx, today.plusDays(1))[PrayerCalculator.FAJR]
        prayers.removeAllViews()
        iqamaWindow = window
        iqamaBar = null
        iqamaLine = null
        // The style and card colour chosen in «المظهر» (the rows below are the default style).
        val shade = TodayColors.shade(ctx)
        val todayStyle = AppPrefs.todayStyle(ctx)
        dressTodayCard(todayStyle, shade)
        if (todayStyle != AppPrefs.TODAY_ROWS) {
            bindTodayCompact(todayStyle, times, n, window, today, iqamaMinutes, now, shade)
            bindSunnah(Sunnah.day(ctx))
            dressHomeCards(shade)
            updateCountdown()
            return
        }
        times.forEachIndexed { i, todays ->
            // After Isha the next prayer is tomorrow's Fajr: its row shows tomorrow's time, says
            // «غدًا», and is marked as the next one (not faded as a past prayer).
            val tomorrowNext = window == null && i == n.index && n.date.isAfter(today)
            val t = if (tomorrowNext) n.millis else todays
            val row = layoutInflater.inflate(R.layout.item_prayer, prayers, false)
            val card = row.findViewById<View>(R.id.card)
            val d = resources.displayMetrics.density
            // A thin line between prayers, starting after the icon.
            if (i > 0) {
                prayers.addView(View(ctx).apply {
                    setBackgroundColor(shade?.muted ?: ctx.getColor(R.color.outline))
                    alpha = if (shade != null) 0.3f else 0.55f
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, d.toInt().coerceAtLeast(1)).apply {
                    marginStart = (74 * d).toInt()
                    marginEnd = (20 * d).toInt()
                })
            }
            val name = row.findViewById<TextView>(R.id.name)
            val time = row.findViewById<TextView>(R.id.time)
            val iqama = row.findViewById<TextView>(R.id.iqama)
            val icon = row.findViewById<ImageView>(R.id.icon)
            val iconWrap = row.findViewById<View>(R.id.iconWrap)
            name.text = PrayerRepo.name(i, if (tomorrowNext) n.date else today) + if (tomorrowNext) t(" غدًا") else ""
            time.text = clock(t)
            icon.setImageResource(icons[i])
            val badge = row.findViewById<TextView>(R.id.badge)
            // In a column the row is narrow: «القادمة» goes under the name rather than beside the time.
            if (columns != null) {
                (badge.parent as ViewGroup).removeView(badge)
                (name.parent as ViewGroup).addView(badge, 1, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = (4 * d).toInt() })
            }

            val isNext = i == n.index && (n.date == today || tomorrowNext)
            // Today's own prayer only: just after midnight the window can be yesterday's Isha.
            val inIqama = window != null && window.index == i && window.adhan == t
            // Between an adhan and its iqama that prayer is the one marked; the next prayer then
            // gets only an outline, so two rows never look alike.
            val highlight = inIqama || (isNext && window == null)
            val soft = isNext && !highlight
            // On a chosen card colour the text and icons take that colour's own (see [TodayColors]).
            val ink = shade?.text ?: ctx.getColor(R.color.on_surface)
            val quiet = shade?.muted ?: ctx.getColor(R.color.on_surface_variant)
            name.setTextColor(if (highlight) ctx.getColor(R.color.on_zellige_container) else ink)
            time.setTextColor(if (highlight) ctx.getColor(R.color.on_zellige_container) else ink)
            iqama.setTextColor(if (highlight) ctx.getColor(R.color.on_zellige_container) else quiet)
            icon.imageTintList = ColorStateList.valueOf(if (highlight) ctx.getColor(R.color.on_zellige) else shade?.accent ?: ctx.getColor(R.color.primary))
            // The icon sits in the app's small cut, like every icon tile (no circles).
            iconWrap.background = Shapes.cut(ctx, Shapes.SMALL, when {
                highlight -> ctx.getColor(R.color.zellige)
                shade != null -> TodayColors.tile(shade)
                else -> ctx.getColor(R.color.surface_variant)
            })

            PrayerRepo.iqamaMillis(i, t, if (tomorrowNext) n.date else today, iqamaMinutes)?.let { iq ->
                // A time and its ص/م stay on one line with large text (a no-break space).
                val timeLabel = PrayerRepo.formatTime(ctx, iq, withAmPm = true).replace(' ', '\u00A0')
                iqama.text = "${iqamaTitle} $timeLabel"
                iqama.visibility = View.VISIBLE
            }

            // How long this prayer's time lasts (not while the iqama bar counts down).
            if (shade != null && !highlight) {
                row.findViewById<TextView>(R.id.windowLine).setTextColor(quiet)
                row.findViewById<LinearProgressIndicator>(R.id.windowBar).apply {
                    setIndicatorColor(shade.accent)
                    trackColor = androidx.core.graphics.ColorUtils.setAlphaComponent(shade.text, 40)
                }
            }
            val windowEnd = PrayerWindow.end(i, realTimes, realNextFajr)
            if (windowEnd > 0 && !inIqama && !tomorrowNext) {
                windows += Window(row.findViewById(R.id.windowLine), row.findViewById(R.id.windowBar), t, windowEnd)
            }
            if (inIqama) {
                iqamaBar = row.findViewById(R.id.iqamaBar)
                iqamaLine = iqama
                iqamaBar?.visibility = View.VISIBLE
            }
            if (highlight) {
                // «Now» is teal in the design system (gold is kept for buttons).
                card.background = Shapes.cut(ctx, Shapes.MEDIUM, ctx.getColor(R.color.zellige_container))
                badge.apply {
                    text = if (inIqama) t("الإقامة") else t("القادمة")
                    visibility = View.VISIBLE
                    setTextColor(ctx.getColor(R.color.on_zellige))
                    background = Shapes.cut(ctx, Shapes.SMALL, ctx.getColor(R.color.zellige))
                }
            } else if (soft) {
                val mark = shade?.accent ?: ctx.getColor(R.color.zellige)
                card.background = Shapes.cut(ctx, Shapes.MEDIUM, android.graphics.Color.TRANSPARENT, mark, 1.5f)
                badge.apply {
                    text = t("القادمة")
                    visibility = View.VISIBLE
                    setTextColor(mark)
                    background = Shapes.cut(ctx, Shapes.SMALL,
                        if (shade != null) TodayColors.tile(shade) else ctx.getColor(R.color.surface_variant))
                }
            } else if (t < now) {
                // Faded once past (whatever the card colour).
                row.alpha = PAST_ALPHA
            }
            iqamaBar?.let { bar ->
                bar.setIndicatorColor(ctx.getColor(R.color.primary))
                bar.trackColor = ctx.getColor(R.color.outline)
            }
            adjustable(row, i)
            prayers.addView(row)
        }
        bindSunnah(Sunnah.day(ctx))
        dressHomeCards(shade)
        updateCountdown()
    }

    /** «18» or «18.5». */
    private fun angle(a: Double) = if (a % 1.0 == 0.0) a.toInt().toString() else a.toString()

    /** A long press on time [i] moves it by the user's own minutes, to match their mosque. */
    private fun adjustable(v: View, i: Int) {
        v.isLongClickable = true
        v.setOnLongClickListener {
            TimeAdjustDialog.show(requireContext(), i) { refresh() }
            true
        }
        androidx.core.view.ViewCompat.replaceAccessibilityAction(
            v, androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
            t("تعديل الوقت"), null,
        )
    }

    /** The one card that holds «أوقات اليوم», in every style, for the chosen colour. */
    private fun dressTodayCard(style: Int, shade: TodayColors.Shade?) {
        val card = view?.findViewById<MaterialCardView>(R.id.todayCard) ?: return
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        card.setCardBackgroundColor(shade?.card ?: ctx.getColor(R.color.surface))
        card.strokeWidth = (1 * d).toInt().coerceAtLeast(1)
        card.strokeColor = shade?.let { androidx.core.graphics.ColorUtils.setAlphaComponent(it.text, 36) } ?: ctx.getColor(R.color.outline)
        val (h, v) = when (style) {
            AppPrefs.TODAY_LIST -> 8 to 8
            AppPrefs.TODAY_GRID -> 6 to 6
            AppPrefs.TODAY_STRIP -> 6 to 8
            else -> 0 to 8
        }
        prayers.setPadding((h * d).toInt(), (v * d).toInt(), (h * d).toInt(), (v * d).toInt())
    }

    /**
     * «أوقات اليوم» in the shorter styles chosen in «المظهر»: a short list, a grid, or one strip.
     * All three speak the default rows' language: one card, thin lines between the prayers, past
     * ones faded, and the marked prayer (the one waiting for its iqama, else the next) in teal.
     */
    private fun bindTodayCompact(
        style: Int, times: LongArray, n: PrayerRepo.Next, window: PrayerRepo.IqamaWindow?,
        today: java.time.LocalDate, iqamaMinutes: IntArray, now: Long, shade: TodayColors.Shade?,
    ) {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun px(v: Float) = (v * d).toInt()
        // The height of a line of text: grows with the phone's text size, so nothing is cut.
        fun line(v: Float) = (v * d * resources.configuration.fontScale.coerceAtLeast(1f)).toInt()
        val ink = shade?.text ?: ctx.getColor(R.color.on_surface)
        val quiet = shade?.muted ?: ctx.getColor(R.color.on_surface_variant)
        val accent = shade?.accent ?: ctx.getColor(R.color.primary)
        // «Now» is teal on every card colour, as in the default rows.
        val teal = ctx.getColor(R.color.zellige)
        val nowFill = ctx.getColor(R.color.zellige_container)
        val nowInk = ctx.getColor(R.color.on_zellige_container)
        // After Isha the next prayer is tomorrow's Fajr: its cell shows tomorrow's time, says
        // «غدًا», and is marked as the next one (not faded as a past prayer).
        val tomorrowIndex = if (window == null && n.date.isAfter(today)) n.index else -1
        @Suppress("NAME_SHADOWING")
        val times = times.copyOf().also { if (tomorrowIndex >= 0) it[tomorrowIndex] = n.millis }
        fun dayOf(i: Int) = if (i == tomorrowIndex) n.date else today
        fun nameOf(i: Int) = PrayerRepo.name(i, dayOf(i)) + if (i == tomorrowIndex) t(" غدًا") else ""
        // Waiting for the iqama of today's own prayer (after midnight it can be yesterday's Isha).
        fun waiting(i: Int) = window != null && window.index == i && window.adhan == times[i]
        fun marked(i: Int) = waiting(i) || (window == null && i == n.index && (n.date == today || i == tomorrowIndex))
        fun past(i: Int) = !marked(i) && times[i] < now
        fun tag(i: Int) = if (waiting(i)) t("الإقامة") else t("القادمة")
        fun iqamaOf(i: Int) = PrayerRepo.iqamaMillis(i, times[i], dayOf(i), iqamaMinutes)?.let {
            t("الإقامة") + " " + PrayerRepo.formatTime(ctx, it, withAmPm = true).replace(' ', '\u00A0')
        }
        fun spoken(i: Int, vararg more: String?) =
            listOfNotNull(nameOf(i), PrayerRepo.formatTime(ctx, times[i], withAmPm = true), if (marked(i)) tag(i) else null, *more)
                .joinToString(if (L.rtl) "، " else ", ")
        // AppCompat's: a plain one can't shrink its text to fit before Android 8.1.
        fun text(s: CharSequence, appearance: Int, color: Int, sp: Float? = null): TextView = androidx.appcompat.widget.AppCompatTextView(ctx).apply {
            text = s
            setTextAppearance(appearance)
            setTextColor(color)
            sp?.let { textSize = it }
            fontFeatureSettings = "tnum"
        }
        /** One centred line that shrinks from [most] to [least] sp only where it would not fit. */
        fun fitted(s: CharSequence, appearance: Int, color: Int, least: Int, most: Int) = text(s, appearance, color).apply {
            gravity = android.view.Gravity.CENTER
            maxLines = 1
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, least, most, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        fun hairline() = View(ctx).apply {
            setBackgroundColor(shade?.muted ?: ctx.getColor(R.color.outline))
            alpha = if (shade != null) 0.3f else 0.55f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val hair = px(1f).coerceAtLeast(1)

        when (style) {
            AppPrefs.TODAY_LIST -> {
                // The five prayers (no sunrise), one line each; the marked one with its iqama.
                val shown = times.indices.filter { it != PrayerCalculator.SUNRISE }
                shown.forEachIndexed { k, i ->
                    if (k > 0 && !marked(i) && !marked(shown[k - 1])) {
                        prayers.addView(hairline(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, hair).apply {
                            marginStart = px(12f)
                            marginEnd = px(12f)
                        })
                    }
                    val on = marked(i)
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        minimumHeight = px(52f)
                        setPadding(px(12f), px(8f), px(12f), px(8f))
                        if (on) background = Shapes.cut(ctx, Shapes.MEDIUM, nowFill)
                        else if (past(i)) alpha = PAST_ALPHA
                    }
                    val side = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                    side.addView(text(nameOf(i), R.style.Text_BodyLarge, if (on) nowInk else ink, 17f))
                    val iq = if (on) iqamaOf(i) else null
                    iq?.let { side.addView(text(it, R.style.Text_BodySmall, nowInk)) }
                    row.addView(side, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    if (on) row.addView(text(tag(i), R.style.Text_LabelMedium, ctx.getColor(R.color.on_zellige)).apply {
                        setPadding(px(10f), px(4f), px(10f), px(4f))
                        background = Shapes.cut(ctx, Shapes.SMALL, teal)
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = px(16f) })
                    row.addView(text(clock(times[i]), R.style.Text_TitleLarge, if (on) nowInk else ink, 21f))
                    row.contentDescription = spoken(i, iq)
                    adjustable(row, i)
                    prayers.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
            }

            AppPrefs.TODAY_GRID -> {
                // Six equal cells, three by two, in reading order (Fajr, sunrise, Dhuhr; Asr,
                // Maghrib, Isha: right to left in Arabic). Every cell has the same four lines at
                // the same heights (icon, name, time, iqama), so the two rows always sit level,
                // whichever prayer is marked.
                for (r in 0..1) {
                    // The line between the rows, a small woven star where the columns' lines meet it.
                    // Tall enough to hold the stars, so they never reach the marked cell.
                    if (r > 0) prayers.addView(View(ctx).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        background = GridCrossing(
                            d, hair.toFloat(), hair + 2f * px(3f), shade?.muted ?: ctx.getColor(R.color.outline), if (shade != null) 0.3f else 0.55f,
                            accent, if (shade != null) accent else teal,
                        )
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(GridCrossing.HEIGHT_DP)))
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        isBaselineAligned = false
                    }
                    for (c in 0..2) {
                        val i = r * 3 + c
                        val on = marked(i)
                        if (c > 0) row.addView(hairline(), LinearLayout.LayoutParams(hair, LinearLayout.LayoutParams.MATCH_PARENT).apply {
                            setMargins(px(3f), px(12f), px(3f), px(12f))
                        })
                        val cell = LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = android.view.Gravity.CENTER_HORIZONTAL
                            setPadding(px(4f), px(12f), px(4f), px(10f))
                            if (on) background = Shapes.cut(ctx, Shapes.MEDIUM, nowFill, teal, 1.5f)
                            else if (past(i)) alpha = PAST_ALPHA
                        }
                        cell.addView(android.widget.FrameLayout(ctx).apply {
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            if (on) background = Shapes.cut(ctx, Shapes.SMALL, teal)
                            addView(ImageView(ctx).apply {
                                setImageResource(icons[i])
                                imageTintList = ColorStateList.valueOf(if (on) ctx.getColor(R.color.on_zellige) else accent)
                            }, android.widget.FrameLayout.LayoutParams(px(if (on) 22f else 26f), px(if (on) 22f else 26f), android.view.Gravity.CENTER))
                        }, LinearLayout.LayoutParams(px(36f), px(36f)))
                        fun addLine(v: TextView, height: Float, top: Float) = cell.addView(v.apply {
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, line(height)).apply { topMargin = px(top) })
                        addLine(fitted(nameOf(i), R.style.Text_BodyMedium, if (on) nowInk else quiet, 10, 15), 24f, 4f)
                        addLine(fitted(clock(times[i]), R.style.Text_TitleLarge, if (on) nowInk else ink, 13, 25), 36f, 0f)
                        addLine(fitted(iqamaOf(i).orEmpty(), R.style.Text_BodySmall, if (on) nowInk else quiet, 8, 12), 20f, 0f)
                        cell.contentDescription = spoken(i, iqamaOf(i))
                        cell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        adjustable(cell, i)
                        row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    }
                    prayers.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
            }

            else -> {
                // All six in one strip, and the marked one's iqama in a line under it.
                val strip = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    isBaselineAligned = false
                }
                for (i in times.indices) {
                    val on = marked(i)
                    val cell = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = android.view.Gravity.CENTER
                        setPadding(px(2f), px(10f), px(2f), px(10f))
                        if (on) background = Shapes.cut(ctx, Shapes.SMALL, nowFill, teal, 1.5f)
                        else if (past(i)) alpha = PAST_ALPHA
                        contentDescription = spoken(i)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    }
                    cell.addView(fitted(nameOf(i), R.style.Text_BodyMedium, if (on) nowInk else quiet, 8, 14).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, line(22f)))
                    cell.addView(fitted(PrayerRepo.formatTime(ctx, times[i]), R.style.Text_TitleLarge, if (on) nowInk else ink, 10, 19).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, line(28f)))
                    adjustable(cell, i)
                    strip.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                }
                prayers.addView(strip)
                val i = times.indices.firstOrNull { marked(it) }
                val iq = i?.let { iqamaOf(it) }
                if (i != null && iq != null) {
                    prayers.addView(thinStrip(ctx, top = 8, bottom = 0, side = 10).apply { if (shade != null) tint(accent) })
                    prayers.addView(text("${nameOf(i)} · $iq", R.style.Text_BodyMedium, quiet).apply {
                        gravity = android.view.Gravity.CENTER
                        setPadding(0, px(8f), 0, px(4f))
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
            }
        }
    }

    /** A prayer's time with its ص/م small beside the digits: the digits are what is read. */
    private fun clock(millis: Long): CharSequence {
        val whole = PrayerRepo.formatTime(requireContext(), millis, withAmPm = true).replace(' ', '\u00A0')
        val at = whole.indexOf('\u00A0')
        if (at < 0) return whole
        return android.text.SpannableString(whole).apply {
            setSpan(android.text.style.RelativeSizeSpan(0.66f), at + 1, whole.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /** What each text on the home cards was before [dressHomeCards] coloured it: 0 text, 1 quiet, 2 accent. */
    private val homeTextRole = java.util.WeakHashMap<TextView, Int>()

    /**
     * The card colour chosen in «المظهر» on every card of the home page under the day card (the
     * shortcuts, the hadith, the rawatib, and the two buttons over «أوقات اليوم»), whose
     * own colours are dressed by [dressTodayCard]. The day card keeps its sky; chips keep their own
     * colours. Each text keeps its role (plain, quiet or accent) in the chosen colour's shades.
     */
    private fun dressHomeCards(shade: TodayColors.Shade?) {
        if (shade == null) return
        val root = view ?: return
        val ctx = requireContext()
        val primary = ctx.getColor(R.color.primary)
        val variant = ctx.getColor(R.color.on_surface_variant)
        val hero = root.findViewById<View>(R.id.hero)
        val todayCard = root.findViewById<View>(R.id.todayCard)
        val line = androidx.core.graphics.ColorUtils.setAlphaComponent(shade.text, 36)
        val tile = TodayColors.tile(shade)
        fun recolor(v: View) {
            when (v) {
                is com.google.android.material.chip.Chip -> return
                is TextView -> {
                    val role = homeTextRole.getOrPut(v) {
                        when (v.currentTextColor) { primary -> 2; variant -> 1; else -> 0 }
                    }
                    v.setTextColor(when (role) { 2 -> shade.accent; 1 -> shade.muted; else -> shade.text })
                }
                // Every picture on a card (the icons, the ﷺ calligraphy) in the colour's accent.
                is ImageView -> v.imageTintList = ColorStateList.valueOf(shade.accent)
            }
            // The octagon behind an icon (a vector tile) takes a faint tint of the colour's accent.
            if (v.background is android.graphics.drawable.VectorDrawable) v.background = v.background.mutate().apply { setTint(tile) }
            if (v is ViewGroup) for (i in 0 until v.childCount) recolor(v.getChildAt(i))
        }
        fun walk(v: View) {
            if (v === hero || v === todayCard) return
            if (v is MaterialCardView) {
                v.setCardBackgroundColor(shade.card)
                v.strokeColor = line
                recolor(v)
                return
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        for (id in intArrayOf(R.id.prayerLogShortcut, R.id.monthTableShortcut)) {
            root.findViewById<MaterialButton>(id)?.apply {
                backgroundTintList = ColorStateList.valueOf(shade.card)
                strokeColor = ColorStateList.valueOf(line)
                setTextColor(shade.accent)
                iconTint = ColorStateList.valueOf(shade.accent)
            }
        }
    }

    /** Today's rawatib: what is due now (or next), a chip for each, and the rak'ahs prayed. */
    private fun bindSunnah(today: java.time.LocalDate) {
        val v = view ?: return
        val ctx = requireContext()
        val show = Sunnah.shown(ctx)
        sunnahChange = if (show) Sunnah.nextChange(ctx, System.currentTimeMillis()) else Long.MAX_VALUE
        v.findViewById<View>(R.id.tvSunnahTitle).visibility = if (show) View.VISIBLE else View.GONE
        val card = v.findViewById<MaterialCardView>(R.id.sunnahCard)
        card.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        val box = v.findViewById<LinearLayout>(R.id.sunnahBox)
        box.removeAllViews()
        val d = resources.displayMetrics.density
        val current = Sunnah.current(ctx)

        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(ctx).apply {
            text = when {
                current == null -> t("صلّيت رواتب اليوم كلها، تقبّل الله")
                current.now -> t("الآن: {0} · {1}", Sunnah.name(current.item, current.date), Sunnah.detail(current.item))
                else -> t("التالية: {0} · {1}", Sunnah.name(current.item, current.date), PrayerRepo.formatTime(ctx, current.startsAt, withAmPm = true))
            }
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(ctx.getColor(R.color.on_surface))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(TextView(ctx).apply {
            text = Sunnah.progressText(ctx, today)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
            setPaddingRelative((12 * d).toInt(), 0, 0, 0)
        })
        box.addView(head)

        fun chipGroup() = ChoiceChips(ctx)
        val chips = chipGroup()
        val others = chipGroup()
        (Sunnah.items(today) + Sunnah.extras).forEach { item ->
            val done = Sunnah.isDone(ctx, today, item)
            val due = current?.now == true && current.item === item
            val into = if (item.extra != 0) others else chips
            into.addView(ChoiceChips.make(into, (if (done) "✓ " else "") + Sunnah.short(item, today)).apply {
                isCheckable = false
                chipBackgroundColor = ColorStateList.valueOf(if (done) ctx.getColor(R.color.primary_container) else ctx.getColor(R.color.surface_variant))
                setTextColor(if (done) ctx.getColor(R.color.on_primary_container) else ctx.getColor(R.color.on_surface))
                chipStrokeWidth = if (due) 1.5f * d else 0f
                chipStrokeColor = ColorStateList.valueOf(ctx.getColor(R.color.primary))
                contentDescription = Sunnah.name(item, today) + if (done) t("، صلّيتها") else ""
                setOnClickListener {
                    Sunnah.toggle(ctx, today, item.key)
                    PrayerWidgetProvider.updateAll(ctx)
                    bindSunnah(today); dressHomeCards(TodayColors.shade(ctx))
                }
                // A long press: how it is prayed, with its hadith.
                setOnLongClickListener {
                    SunnahGuide.showHow(ctx, item, today)
                    true
                }
            })
        }
        box.addView(chips, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (8 * d).toInt()
        })
        box.addView(TextView(ctx).apply {
            text = t("ومن السنن")
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (6 * d).toInt()
        })
        box.addView(others)
        box.addView(TextView(ctx).apply {
            text = t("اضغط على السنة إذا صلّيتها، واضغط مطولاً لتعرف كيف تُصلّى")
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(ctx.getColor(R.color.primary))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (4 * d).toInt()
        })

        box.addView(TextView(ctx).apply {
            text = t("«ما من عبد مسلم يصلي لله كل يوم ثنتي عشرة ركعة تطوعاً غير فريضة، إلا بنى الله له بيتاً في الجنة» رواه مسلم")
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setLineSpacing(0f, 1.2f)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (6 * d).toInt()
        })

        // Missed prayers to make up.
        box.addView(com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = Qada.label(Qada.total(ctx))
            setTextColor(ctx.getColor(R.color.primary))
            strokeColor = ColorStateList.valueOf(ctx.getColor(R.color.outline))
            setOnClickListener { Qada.show(ctx) { bindSunnah(today); dressHomeCards(TodayColors.shade(ctx)) } }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (8 * d).toInt()
        })
    }

    /** The hadith of the day on its card. */
    private fun updateShortcuts() {
        val v = view ?: return
        val ctx = requireContext()
        runCatching { Hadiths.ofDay(ctx, PrayerRepo.today(ctx)) }.getOrNull()?.let { h ->
            v.findViewById<TextView>(R.id.tvHadithText).text = h.text
            v.findViewById<TextView>(R.id.tvHadithRef).text = Hadiths.narratorLine(h) + " · " + Hadiths.reference(h)
        }
    }

    private fun updateCountdown() {
        val now = System.currentTimeMillis()
        updateWindows(now)
        if (view != null) {
            val cycle = SunProgress.cycle(now, sunrise, sunset, lastSunset, nextSunrise)
            val moon = MoonPhase.of(now)
            // The ends: by day today's sunrise and sunset; after sunset the next sunrise, and
            // before sunrise the last sunset.
            val ctx = requireContext()
            val riseAt = if (sunset != null && now >= sunset!!) nextSunrise else sunrise
            val setAt = if (sunrise != null && now < sunrise!!) lastSunset else sunset
            if (riseAt != null && setAt != null) {
                sunTrack.setTimes(PrayerRepo.formatTime(ctx, riseAt), PrayerRepo.formatTime(ctx, setAt))
            }
            sunTrack.update(cycle, moon)
        }
        if (targetMillis == 0L) return
        if (now >= targetMillis || (view != null && boundDay != null && PrayerRepo.today(requireContext()) != boundDay)) {
            refresh()
            return
        }
        if (now >= sunnahChange && view != null) {
            bindSunnah(Sunnah.day(requireContext()))
            dressHomeCards(TodayColors.shade(requireContext()))
        }
        val left = (targetMillis - now) / 1000
        tvCountdown.text = L.digits(String.format(java.util.Locale.ROOT, "%d:%02d:%02d", left / 3600, left / 60 % 60, left % 60))
        val span = (targetMillis - startMillis).coerceAtLeast(1)
        progress.progress = (((now - startMillis).toDouble() / span) * 1000).toInt().coerceIn(0, 1000)
        iqamaWindow?.let { w ->
            val wait = (w.iqama - w.adhan).coerceAtLeast(1)
            iqamaBar?.progress = (((now - w.adhan).toDouble() / wait) * 1000).toInt().coerceIn(0, 1000)
            val mins = ((w.iqama - now + 59_999) / 60_000).toInt().coerceAtLeast(1)
            val ctx = requireContext()
            val iqamaStatus = t("{0} {1} · باقي {2}", t("الإقامة"),
                PrayerRepo.formatTime(ctx, w.iqama, withAmPm = true), AlertPrefs.minutesText(mins))
            // Keep the localized remaining-time phrase together when this row wraps.
            iqamaLine?.text = iqamaStatus.replaceAfter(" · ", iqamaStatus.substringAfter(" · ").replace(' ', '\u00A0'))
        }
    }
}

/** How faint a prayer already past is, in every style. */
private const val PAST_ALPHA = 0.55f
