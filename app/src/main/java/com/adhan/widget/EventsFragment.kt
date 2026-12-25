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
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * «المناسبات القادمة»: the year's occasions by the Umm al-Qura calendar, with the days left, and
 * the next voluntary fasts.
 */
class EventsFragment : Fragment(), WidePage, Refreshable {
    override val pageDp get() = 1040

    class Event(val name: String, val date: LocalDate, val note: String?)

    companion object {
        /** The occasions from [from] for about a year (pure but for the calendar, so it is tested). */
        fun upcoming(from: LocalDate, hijri: (LocalDate) -> Pair<Int, Int>): List<Event> {
            val out = ArrayList<Event>()
            var d = from
            repeat(390) {
                val (m, day) = hijri(d)
                val e = when {
                    m == 9 && day == 1 -> Event(t("بداية رمضان"), d, t("أول أيام الصيام"))
                    m == 9 && day == 21 -> Event(t("العشر الأواخر من رمضان"), d, t("تُلتمس فيها ليلة القدر"))
                    m == 10 && day == 1 -> Event(t("عيد الفطر"), d, t("لا يُصام"))
                    m == 10 && day == 2 -> Event(t("صيام ست من شوال"), d, t("تبدأ من ثاني أيام شوال"))
                    m == 12 && day == 1 -> Event(t("العشر الأوائل من ذي الحجة"), d, null)
                    m == 12 && day == 8 -> Event(t("يوم التروية"), d, null)
                    m == 12 && day == 9 -> Event(t("يوم عرفة"), d, t("يُستحب صيامه لغير الحاج"))
                    m == 12 && day == 10 -> Event(t("عيد الأضحى"), d, t("وأيام التشريق بعده: لا تُصام"))
                    m == 1 && day == 1 -> Event(t("رأس السنة الهجرية"), d, null)
                    m == 1 && day == 9 -> Event(t("تاسوعاء"), d, t("يُستحب صيامه مع عاشوراء"))
                    m == 1 && day == 10 -> Event(t("عاشوراء"), d, t("يُستحب صيامه"))
                    else -> null
                }
                if (e != null) out += e
                d = d.plusDays(1)
            }
            return out
        }

        /** The next white days (13th–15th), not in Ramadan and not the 13th of Dhul-Hijjah. */
        fun nextWhiteDays(from: LocalDate, hijri: (LocalDate) -> Pair<Int, Int>): LocalDate? {
            var d = from
            repeat(60) {
                val (m, day) = hijri(d)
                if (day in 13..15 && m != 9 && !(m == 12 && day == 13)) return d
                d = d.plusDays(1)
            }
            return null
        }

        /** The next Monday or Thursday whose fast is a voluntary one (see [Fasting.reasons]). */
        fun nextMondayOrThursday(from: LocalDate, hijri: (LocalDate) -> Pair<Int, Int>): LocalDate? {
            var d = from
            repeat(60) {
                val (m, day) = hijri(d)
                if ((d.dayOfWeek == DayOfWeek.MONDAY || d.dayOfWeek == DayOfWeek.THURSDAY) && Fasting.reasons(d, m, day).isNotEmpty()) return d
                d = d.plusDays(1)
            }
            return null
        }

        /** What stands under the number of days [left]. */
        fun leftText(left: Int): String = when {
            left == 1 -> t("يوم متبقٍ")
            left == 2 -> t("يومان متبقيان")
            left % 100 in 3..10 -> t("أيام متبقية")
            else -> t("يومًا متبقيًا")
        }
    }

    private lateinit var box: LinearLayout
    /** The day [box] was filled on. */
    private var drawn: LocalDate? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val toolbar = MaterialToolbar(ctx).apply {
            title = t("المناسبات")
            subtitle = t("المناسبات والأيام الفاضلة في السنة الهجرية")
            setTitleTextAppearance(ctx, R.style.Text_TitleLarge)
        }
        backOnToolbar(toolbar)
        box = ColumnsLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            grid = true
            setPadding(dp(16), dp(4), dp(16), dp(24))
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

    /** Left open since another day: the days left are counted again. */
    override fun onResume() {
        super.onResume()
        if (PrayerRepo.today(requireContext()) != drawn) bind()
    }

    override fun refresh() {
        if (view != null) bind()
    }

    private fun bind() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val zone = AppPrefs.location(ctx).zoneId
        val today = PrayerRepo.today(ctx)
        val hijri = Hijri.monthDays(zone)
        drawn = today
        box.removeAllViews()

        fun line(value: CharSequence, style: Int, color: Int) = TextView(ctx).apply {
            text = value
            setTextAppearance(style)
            setTextColor(color)
        }

        /**
         * One occasion: its Hijri day on a leaf, its name and date, and the days left. Past ones
         * fade; the next one is the page's «now», in teal like the next prayer at home.
         */
        fun row(title: String, date: LocalDate, note: String?, next: Boolean): View {
            val left = (date.toEpochDay() - today.toEpochDay()).toInt()
            val past = left < 0
            val ink = ctx.getColor(if (next) R.color.on_zellige_container else R.color.on_surface)
            val quiet = ctx.getColor(if (next) R.color.on_zellige_container else R.color.on_surface_variant)
            val h = Hijri.parts(date, zone)
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(10), dp(8), dp(10))
                if (past) alpha = 0.55f
                if (next) background = Shapes.cut(ctx, Shapes.MEDIUM, ctx.getColor(R.color.zellige_container))
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumHeight = dp(52)
                    background = Shapes.cut(ctx, Shapes.SMALL, ctx.getColor(if (next) R.color.zellige else R.color.surface_variant))
                    val onLeaf = ctx.getColor(if (next) R.color.on_zellige else R.color.on_surface)
                    addView(line(L.digits(h.day.toString()), R.style.Text_TitleMedium, onLeaf).apply {
                        textSize = 19f
                        includeFontPadding = false
                        gravity = Gravity.CENTER
                    })
                    addView(androidx.appcompat.widget.AppCompatTextView(ctx).apply {
                        text = h.monthName
                        setTextAppearance(R.style.Text_LabelSmall)
                        setTextColor(if (next) onLeaf else quiet)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 7, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (18 * d * resources.configuration.fontScale.coerceAtLeast(1f)).toInt()))
                }, LinearLayout.LayoutParams(dp(58), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(14) })
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(line(title, R.style.Text_TitleMedium, ink))
                    addView(line(
                        t("{0} ({1})", PrayerRepo.dayName(date), L.digits(DateTimeFormatter.ofPattern("d MMMM yyyy", PrayerRepo.AR).format(date))),
                        R.style.Text_BodySmall, quiet,
                    ))
                    if (note != null && !past) addView(line(note, R.style.Text_BodySmall, quiet))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (!past) addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumWidth = dp(64)
                    addView(line(if (left == 0) t("اليوم") else L.digits(left.toString()), R.style.Text_TitleLarge, ink).apply {
                        gravity = Gravity.CENTER
                        textSize = if (left == 0) 17f else 22f
                    })
                    if (left > 0) addView(line(leftText(left), R.style.Text_LabelSmall, quiet).apply { gravity = Gravity.CENTER })
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
            }
        }

        /** A heading and its occasions in one card, parted by thin lines; in two columns, two cards. */
        fun section(title: String, rows: List<View>) {
            if (rows.isEmpty()) return
            if (box.childCount > 0) box.addView(ColumnsLayout.span(thinStrip(ctx, top = 20, bottom = 0)))
            box.addView(line(title, R.style.Text_LabelLarge, ctx.getColor(R.color.primary)).apply {
                setPadding(dp(8), dp(if (box.childCount > 0) 10 else 20), dp(8), dp(8))
            })
            val each = if (WideScreen.twoColumns(ctx)) (rows.size + 1) / 2 else rows.size
            for (part in rows.chunked(each)) box.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = Shapes.cut(ctx, Shapes.MEDIUM, ctx.getColor(R.color.surface), ctx.getColor(R.color.outline))
                part.forEachIndexed { i, r ->
                    // No line against the marked one: its own edge parts it.
                    if (i > 0 && r.background == null && part[i - 1].background == null) addView(View(ctx).apply {
                        setBackgroundColor(ctx.getColor(R.color.outline))
                        alpha = 0.55f
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1)).apply {
                        marginStart = dp(80)
                        marginEnd = dp(8)
                    })
                    addView(r)
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        // From the start of this Hijri year, through the next one's first months.
        var yearStart = today
        for (i in 0 until 360) if (hijri(yearStart) == (1 to 1)) break else yearStart = yearStart.minusDays(1)
        val events = upcoming(yearStart, hijri) + upcoming(yearStart.plusDays(390), hijri).filter { it.date < today.plusDays(400) }
        val nextDate = events.firstOrNull { it.date >= today }?.date
        for ((year, ofYear) in events.groupBy { Hijri.year(it.date, zone) }) {
            section(t("عام {0} هجري", year), ofYear.map { row(it.name, it.date, it.note, next = it.date == nextDate) })
        }

        // The next voluntary fasts.
        section(t("صيام التطوع القادم"), listOfNotNull(
            nextWhiteDays(today, hijri)?.let { row(t("الأيام البيض"), it, t("الثالث عشر والرابع عشر والخامس عشر"), next = false) },
            nextMondayOrThursday(today, hijri)?.let { row(PrayerRepo.dayName(it), it, t("صيام الاثنين والخميس"), next = false) },
        ))

        box.addView(TextView(ctx).apply {
            text = t("بحسب تقويم أم القرى، وقد يختلف يومًا عن رؤية الهلال.")
            gravity = Gravity.CENTER
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(dp(16), dp(12), dp(16), 0)
        })
    }
}
