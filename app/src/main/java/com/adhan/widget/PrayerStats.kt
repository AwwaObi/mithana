package com.adhan.widget

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import java.time.LocalDate

/** What the prayer log says about the last weeks (pure, tested). */
object PrayerStats {
    /** The five prayers, as [PrayerLog] numbers them. */
    val PRAYERS = intArrayOf(
        PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR, PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA,
    )

    class Summary(
        /** Prayers logged on each of the last 7 days, oldest first. */
        val week: List<Int>,
        /** Of the last [days] days, on how many each prayer was logged (same order as [PRAYERS]). */
        val perPrayer: List<Int>,
        val days: Int,
        /** Days in a row with all five, ending today (or yesterday while today isn't complete). */
        val streak: Int,
        val total: Int,
    )

    /** The longest streak counted (the log keeps that many days of it, see [PrayerLog]). */
    const val MAX_STREAK = 366

    /** «+» after a streak at [MAX_STREAK]: it may be longer than is counted. */
    fun more(streak: Int) = if (streak >= MAX_STREAK) "+" else ""

    fun summarise(today: LocalDate, days: Int = 30, logged: (LocalDate, Int) -> Boolean): Summary {
        fun count(d: LocalDate) = PRAYERS.count { logged(d, it) }
        val week = (6 downTo 0).map { count(today.minusDays(it.toLong())) }
        val perPrayer = PRAYERS.map { p -> (0 until days).count { logged(today.minusDays(it.toLong()), p) } }
        var day = if (count(today) == 5) today else today.minusDays(1)
        var streak = 0
        while (streak < MAX_STREAK && count(day) == 5) {
            streak++
            day = day.minusDays(1)
        }
        val total = (0 until days).sumOf { count(today.minusDays(it.toLong())) }
        return Summary(week, perPrayer, days, streak, total)
    }
}

/** «صلواتي»: today's prayers to log, the last week, the streak and each prayer's month. */
class PrayerStatsFragment : Fragment(), WidePage {
    override val pageDp get() = 1040

    private lateinit var box: LinearLayout

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val toolbar = MaterialToolbar(ctx).apply {
            title = t("صلواتي")
            setTitleTextAppearance(ctx, R.style.Text_PageTitle)
        }
        backOnToolbar(toolbar)
        val d = resources.displayMetrics.density
        box = ColumnsLayout(ctx).apply {
            grid = true
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (4 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }
        bind()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            addView(toolbar)
            addView(zelligeStrip(ctx))
            addView(ScrollView(ctx).apply { addView(box) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    /** Back to it: a prayer may have been logged elsewhere, or the day changed. */
    override fun onResume() {
        super.onResume()
        bind()
    }

    private fun card(): LinearLayout {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
            background = cutShape(ctx.getColor(R.color.surface), 12 * d, d, ctx.getColor(R.color.outline))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (12 * d).toInt()
            }
        }
    }

    private fun label(text: String, style: Int = R.style.Text_Section, color: Int = R.color.primary) =
        TextView(requireContext()).apply {
            this.text = text
            setTextAppearance(style)
            setTextColor(requireContext().getColor(color))
        }

    /** «12/150», the whole smaller and quieter than the count. */
    private fun outOf(n: Int, whole: Int): CharSequence {
        val count = L.digits(n.toString())
        return android.text.SpannableString(count + L.digits("/$whole")).apply {
            setSpan(android.text.style.RelativeSizeSpan(0.6f), count.length, length, 0)
            setSpan(android.text.style.ForegroundColorSpan(requireContext().getColor(R.color.on_surface_variant)), count.length, length, 0)
        }
    }

    private fun fastedText(n: Int): String = when (n) {
        1 -> t("صمت يومًا من رمضان")
        2 -> t("صمت يومين من رمضان")
        in 3..10 -> t("صمت {0} أيام من رمضان", n)
        else -> t("صمت {0} يوم من رمضان", n)
    }

    private fun bind() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        box.removeAllViews()
        // After midnight and before Fajr the prayers are still the evening's, as with the sunan.
        val today = Sunnah.day(ctx)
        val s = PrayerStats.summarise(today) { date, i -> PrayerLog.isChecked(ctx, date, i) }

        // Today: a button per prayer.
        box.addView(card().apply {
            ColumnsLayout.span(this)
            addView(label(t("صلوات اليوم")))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(12), 0, 0)
                for (p in PrayerStats.PRAYERS) {
                    val on = PrayerLog.isChecked(ctx, today, p)
                    addView(MaterialButton(ctx, null, if (on) com.google.android.material.R.attr.materialButtonStyle else com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                        text = PrayerRepo.name(p, today)
                        // Logged: the soft gold of every chosen box. Five solid ones would outweigh the page.
                        if (on) {
                            backgroundTintList = android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.primary_container))
                            setTextColor(ctx.getColor(R.color.on_primary_container))
                        }
                        textSize = 13f
                        maxLines = 1
                        // The tick stands over the name, faint until the prayer is logged.
                        setIconResource(R.drawable.ic_check)
                        iconGravity = MaterialButton.ICON_GRAVITY_TOP
                        iconSize = dp(20)
                        iconPadding = dp(2)
                        iconTint = android.content.res.ColorStateList.valueOf(ctx.getColor(if (on) R.color.on_primary_container else R.color.outline))
                        minWidth = 0
                        minimumWidth = 0
                        setPadding(dp(2), dp(9), dp(2), dp(9))
                        insetTop = 0
                        insetBottom = 0
                        minHeight = dp(64)
                        contentDescription = PrayerRepo.name(p, today) + if (on) t("، مسجّلة") else ""
                        setOnClickListener {
                            // Left open past Fajr: the buttons are another day's now, so they're
                            // drawn again for today first, and this tap does nothing.
                            // The same when it was logged elsewhere since (a notification, a widget).
                            if (Sunnah.day(ctx) != today || PrayerLog.isChecked(ctx, today, p) != on) return@setOnClickListener bind()
                            PrayerLog.toggle(ctx, today, p)
                            if (PrayerLog.isChecked(ctx, today, p)) PrayerCheck.dismiss(ctx, today, p)
                            PrayerWidgetProvider.updateAll(ctx)
                            bind()
                        }
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (p != PrayerStats.PRAYERS.last()) marginEnd = dp(6) })
                }
            })
        })

        // Fasting, in Ramadan only: today and yesterday to mark (a fast is often logged after
        // Maghrib; yesterday only once it was Ramadan too), and the days fasted of the month.
        val zone = AppPrefs.location(ctx).zoneId
        val date = PrayerRepo.today(ctx)
        if (Hijri.isRamadan(date, zone)) box.addView(card().apply {
            addView(label(t("صيامي")))
            val days = listOfNotNull(
                date to t("صمت اليوم"),
                (date.minusDays(1) to t("صمت أمس")).takeIf { Hijri.isRamadan(date.minusDays(1), zone) },
            )
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(10), 0, 0)
                for ((day, name) in days) {
                    val on = FastLog.has(ctx, day)
                    addView(MaterialButton(ctx, null, if (on) com.google.android.material.R.attr.materialButtonStyle else com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                        text = name
                        if (on) setIconResource(R.drawable.ic_check)
                        contentDescription = name + if (on) t("، مسجّل") else ""
                        setOnClickListener {
                            if (PrayerRepo.today(ctx) != date || FastLog.has(ctx, day) != on) return@setOnClickListener bind()
                            FastLog.toggle(ctx, day)
                            bind()
                        }
                    }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) })
                }
            })
            addView(label(
                fastedText(FastLog.countHijriMonth(ctx, date, zone)),
                R.style.Text_BodySmall, R.color.on_surface_variant,
            ).apply { setPadding(0, dp(10), 0, 0) })
        })

        // What was logged, under what there is to log today.
        box.addView(ColumnsLayout.span(thinStrip(ctx, top = 14, bottom = 2)))

        // The streak and the month in two numbers.
        val numbers = card().apply {
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                fun stat(value: CharSequence, caption: String) = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(TextView(ctx).apply {
                        text = value
                        setTextAppearance(R.style.Text_TitleLarge)
                        textSize = 30f
                        gravity = Gravity.CENTER
                        setTextColor(ctx.getColor(R.color.on_surface))
                    })
                    addView(label(caption, R.style.Text_BodySmall, R.color.on_surface_variant).apply { gravity = Gravity.CENTER })
                }
                addView(stat(L.digits(s.streak.toString()) + PrayerStats.more(s.streak), t("أيام متتالية بالصلوات الخمس")), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(stat(outOf(s.total, s.days * 5), t("صلاة مسجّلة في آخر {0} يوماً", s.days)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
        }

        // The last 7 days, a square for each prayer: which ones were missed, not only how many.
        val week = card().apply {
            addView(label(t("آخر سبعة أيام")))
            val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
            fun line(top: Int, start: View, cell: (Int, LocalDate) -> View) = addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(top), 0, 0)
                addView(start, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT))
                dates.forEachIndexed { i, date -> addView(cell(i, date), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
            })
            // Not a Friday: a row is every day's Dhuhr, not «الجمعة».
            val plainDay = today.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY))
            PrayerStats.PRAYERS.forEachIndexed { k, p ->
                line(if (k == 0) 14 else 8, label(PrayerRepo.name(p, plainDay), R.style.Text_BodyMedium, R.color.on_surface).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }) { _, date ->
                    val on = PrayerLog.isChecked(ctx, date, p)
                    android.widget.FrameLayout(ctx).apply {
                        addView(View(ctx).apply {
                            background = if (on) Shapes.cut(ctx, Shapes.SMALL, ctx.getColor(R.color.primary))
                            else Shapes.cut(ctx, Shapes.SMALL, ctx.getColor(R.color.surface_variant), ctx.getColor(R.color.outline))
                        }, android.widget.FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
                    }
                }
            }
            // The days under their columns; a screen reader hears each with its count.
            line(8, View(ctx)) { i, date ->
                androidx.appcompat.widget.AppCompatTextView(ctx).apply {
                    text = java.time.format.DateTimeFormatter.ofPattern("EEE", L.locale).format(date)
                    contentDescription = t("{0}: {1} من 5", PrayerRepo.dayName(date), s.week[i])
                    setTextAppearance(if (i == 6) R.style.Text_LabelMedium else R.style.Text_BodySmall)
                    setTextColor(ctx.getColor(if (i == 6) R.color.zellige else R.color.on_surface_variant))
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(dp(2), 0, dp(2), 0)
                    height = dp(20)
                    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 7, 12, 1, android.util.TypedValue.COMPLEX_UNIT_DIP)
                }
            }
        }

        // In two columns the week keeps the full width (its day names need it), over the two cards.
        if (WideScreen.twoColumns(ctx)) {
            box.addView(ColumnsLayout.span(week))
            box.addView(numbers)
        } else {
            box.addView(numbers)
            box.addView(week)
        }

        // Each prayer over the month.
        box.addView(card().apply {
            addView(label(t("كل صلاة في آخر {0} يوماً", s.days)))
            // Not a Friday: these are the month's Dhuhrs, not «الجمعة».
            val plainDay = today.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY))
            PrayerStats.PRAYERS.forEachIndexed { i, p ->
                val n = s.perPrayer[i]
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(12), 0, 0)
                    addView(label(PrayerRepo.name(p, plainDay), R.style.Text_BodyLarge, R.color.on_surface), LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
                    addView(com.google.android.material.progressindicator.LinearProgressIndicator(ctx).apply {
                        max = s.days
                        progress = n
                        trackThickness = dp(6)
                        // Square ends and one unbroken track: the app has no pills.
                        setTrackCornerRadiusFraction(0f)
                        trackCornerRadius = 0
                        indicatorTrackGapSize = 0
                        trackStopIndicatorSize = 0
                        setIndicatorColor(ctx.getColor(R.color.primary))
                        trackColor = ctx.getColor(R.color.surface_variant)
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(label(L.digits("$n/${s.days}"), R.style.Text_BodySmall, R.color.on_surface_variant).apply {
                        gravity = Gravity.END
                    }, LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))
                })
            }
        })
        box.addView(label(t("السجل محفوظ على جوالك فقط، ويُحفظ لآخر 10 أسابيع."), R.style.Text_BodySmall, R.color.on_surface_variant).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(16), dp(8), 0)
        })
    }
}
