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
    private var startMillis = 0L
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
     * A wide screen: the day card keeps the full width (its sky edge to edge), while the text in it
     * and the rest of the page sit in the middle at [WideScreen.MAX_DP], as on every other screen.
     */
    private fun widenHome(view: View) {
        val pad = WideScreen.sidePadding(view.context)
        if (pad == 0) return
        val page = (view as ViewGroup).getChildAt(0) as ViewGroup
        page.setPaddingRelative(page.paddingStart + pad, page.paddingTop, page.paddingEnd + pad, page.paddingBottom)
        val hero = view.findViewById<View>(R.id.hero)
        (hero.layoutParams as ViewGroup.MarginLayoutParams).apply {
            marginStart -= pad
            marginEnd -= pad
        }
        val inside = (hero as ViewGroup).getChildAt(1) as ViewGroup
        inside.setPaddingRelative(inside.paddingStart + pad, inside.paddingTop, inside.paddingEnd + pad, inside.paddingBottom)
        (view.findViewById<View>(R.id.skyBanner).layoutParams as ViewGroup.MarginLayoutParams).apply {
            marginStart -= pad
            marginEnd -= pad
        }
    }

    private fun dressHome(view: View) {
        val ctx = view.context
        val d = resources.displayMetrics.density
        val bg = ctx.getColor(R.color.bg)
        val clear = bg and 0x00FFFFFF
        view.findViewById<View>(R.id.heroFadeTop).background =
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(bg, clear))
        view.findViewById<View>(R.id.heroFadeBottom).background =
            GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(bg, clear))
        val row1 = view.findViewById<View>(R.id.shortcuts1)
        val star = view.findViewById<View>(R.id.zelligeStar)
        view.findViewById<View>(R.id.shortcuts2).addOnLayoutChangeListener { _, _, top, _, _, _, _, _, _ ->
            // Midway in the gap between the two rows (the star is 22dp).
            star.translationY = (row1.bottom + top) / 2f - 11 * d
            star.visibility = View.VISIBLE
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
        view.findViewById<View>(R.id.quranPill).setOnClickListener { (activity as? MainActivity)?.openQuran() }
        view.findViewById<View>(R.id.adhkarPill).setOnClickListener { (activity as? MainActivity)?.openAdhkar() }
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
            val zone = AppPrefs.location(requireContext()).zoneId
            text = if (Hijri.isRamadan(PrayerRepo.today(requireContext()), zone)) t("إمساكية رمضان") else t("جدول الشهر")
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

    override fun onResume() {
        super.onResume()
        refresh()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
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
        val times = PrayerRepo.timesFor(ctx, today)
        val n = PrayerRepo.next(ctx)
        val window = PrayerRepo.currentIqama(ctx)
        val now = System.currentTimeMillis()
        val chosen = AppPrefs.hasChosenLocation(ctx)
        tvCity.text = if (chosen) loc.name else t("{0} (افتراضية)", loc.name)
        view?.findViewById<View>(R.id.cityPill)?.contentDescription =
            t("{0} · تغيير المدينة", tvCity.text)
        bindWeather()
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
                PrayerCalculator.Approximation.NEAREST_LATITUDE -> t("خط عرض مرتفع: بعض الأوقات اليوم تقريبية (حسب أقرب خط عرض ٤٨٫٥°)\n")
                PrayerCalculator.Approximation.TWILIGHT -> t("الفجر اليوم تقريبي: الشمس لا تنزل ١٨٫٥° تحت الأفق، فحُسب من جزء من الليل\n")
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
        val nextFajr = PrayerRepo.timesFor(ctx, today.plusDays(1))[PrayerCalculator.FAJR]
        prayers.removeAllViews()
        iqamaWindow = window
        iqamaBar = null
        iqamaLine = null
        times.forEachIndexed { i, t ->
            val row = layoutInflater.inflate(R.layout.item_prayer, prayers, false)
            val card = row.findViewById<View>(R.id.card)
            val d = resources.displayMetrics.density
            // A thin line between prayers, starting after the icon.
            if (i > 0) {
                prayers.addView(View(ctx).apply {
                    setBackgroundColor(ctx.getColor(R.color.outline))
                    alpha = 0.55f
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
            name.text = PrayerRepo.name(i, today)
            time.text = PrayerRepo.formatTime(ctx, t, withAmPm = true)
            icon.setImageResource(icons[i])

            val isNext = i == n.index && n.date == today
            val inIqama = window?.index == i
            // Between an adhan and its iqama that prayer is the one marked; the next prayer then
            // gets only an outline, so two rows never look alike.
            val highlight = inIqama || (isNext && window == null)
            val soft = isNext && !highlight
            name.setTextColor(if (highlight) ctx.getColor(R.color.on_primary_container) else ctx.getColor(R.color.on_surface))
            time.setTextColor(if (highlight) ctx.getColor(R.color.on_primary_container) else ctx.getColor(R.color.on_surface))
            iqama.setTextColor(if (highlight) ctx.getColor(R.color.on_primary_container) else ctx.getColor(R.color.on_surface_variant))
            icon.imageTintList = ColorStateList.valueOf(if (highlight) ctx.getColor(R.color.on_primary_container) else ctx.getColor(R.color.primary))
            iconWrap.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (highlight) ctx.getColor(R.color.primary_container) else ctx.getColor(R.color.surface_variant))
            }

            PrayerRepo.iqamaMillis(i, t, today, iqamaMinutes)?.let { iq ->
                // A time and its ص/م stay on one line with large text (a no-break space).
                val timeLabel = PrayerRepo.formatTime(ctx, iq, withAmPm = true).replace(' ', '\u00A0')
                iqama.text = "${iqamaTitle} $timeLabel"
                iqama.visibility = View.VISIBLE
            }

            // How long this prayer's time lasts (not while the iqama bar counts down).
            val windowEnd = PrayerWindow.end(i, times, nextFajr)
            if (windowEnd > 0 && !inIqama) {
                windows += Window(row.findViewById(R.id.windowLine), row.findViewById(R.id.windowBar), t, windowEnd)
            }
            if (inIqama) {
                iqamaBar = row.findViewById(R.id.iqamaBar)
                iqamaLine = iqama
                iqamaBar?.visibility = View.VISIBLE
            }
            if (highlight) {
                card.background = cutShape(ctx.getColor(R.color.primary_container), 10 * d)
                row.findViewById<TextView>(R.id.badge).apply {
                    text = if (inIqama) t("الإقامة") else t("القادمة")
                    visibility = View.VISIBLE
                    setTextColor(ctx.getColor(R.color.on_primary))
                    backgroundTintList = ColorStateList.valueOf(ctx.getColor(R.color.primary))
                }
            } else if (soft) {
                card.background = cutShape(corner = 10 * d, strokeWidth = 1.5f * d, strokeColor = ctx.getColor(R.color.primary))
                row.findViewById<TextView>(R.id.badge).apply {
                    text = t("القادمة")
                    visibility = View.VISIBLE
                    setTextColor(ctx.getColor(R.color.primary))
                    backgroundTintList = ColorStateList.valueOf(ctx.getColor(R.color.surface_variant))
                }
            } else if (t < now) {
                row.alpha = 0.55f
            }
            iqamaBar?.let { bar ->
                bar.setIndicatorColor(ctx.getColor(R.color.primary))
                bar.trackColor = ctx.getColor(R.color.outline)
            }
            prayers.addView(row)
        }
        bindSunnah(Sunnah.day(ctx))
        updateCountdown()
    }

    /** Today's rawatib: what is due now (or next), a chip for each, and the rak'ahs prayed. */
    private fun bindSunnah(today: java.time.LocalDate) {
        val v = view ?: return
        val ctx = requireContext()
        val show = Sunnah.shown(ctx)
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
            setPadding((12 * d).toInt(), 0, 0, 0)
        })
        box.addView(head)

        fun chipGroup() = com.google.android.material.chip.ChipGroup(ctx).apply {
            chipSpacingHorizontal = (6 * d).toInt()
            chipSpacingVertical = 0
        }
        val chips = chipGroup()
        val others = chipGroup()
        (Sunnah.items(today) + Sunnah.extras).forEach { item ->
            val done = Sunnah.isDone(ctx, today, item)
            val due = current?.now == true && current.item === item
            (if (item.extra != 0) others else chips).addView(com.google.android.material.chip.Chip(ctx).apply {
                text = (if (done) "✓ " else "") + Sunnah.short(item, today)
                isCheckable = false
                chipBackgroundColor = ColorStateList.valueOf(if (done) ctx.getColor(R.color.primary_container) else ctx.getColor(R.color.surface_variant))
                setTextColor(if (done) ctx.getColor(R.color.on_primary_container) else ctx.getColor(R.color.on_surface))
                chipStrokeWidth = if (due) 1.5f * d else 0f
                chipStrokeColor = ColorStateList.valueOf(ctx.getColor(R.color.primary))
                contentDescription = Sunnah.name(item, today) + if (done) t("، صلّيتها") else ""
                setOnClickListener {
                    Sunnah.toggle(ctx, today, item.key)
                    PrayerWidgetProvider.updateAll(ctx)
                    bindSunnah(today)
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
        val owed = Qada.total(ctx)
        box.addView(com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = if (owed > 0) t("قضاء الفوائت: {0} صلاة", owed) else t("قضاء الفوائت")
            setTextColor(ctx.getColor(R.color.primary))
            strokeColor = ColorStateList.valueOf(ctx.getColor(R.color.outline))
            setOnClickListener { Qada.show(ctx) { bindSunnah(today) } }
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
        if (now >= targetMillis) {
            refresh()
            return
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
