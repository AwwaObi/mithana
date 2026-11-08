package com.adhan.widget

import android.graphics.drawable.GradientDrawable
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * «المناسبات القادمة»: the year's occasions by the Umm al-Qura calendar, with the days left, and
 * the next voluntary fasts.
 */
class EventsFragment : Fragment() {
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
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val zone = AppPrefs.location(ctx).zoneId
        val today = PrayerRepo.today(ctx)
        val hijri = { day: LocalDate -> Hijri.parts(day, zone).let { it.month to it.day } }

        val toolbar = MaterialToolbar(ctx).apply {
            title = t("المناسبات")
            subtitle = t("المناسبات والأيام الفاضلة في السنة الهجرية")
            setTitleTextAppearance(ctx, R.style.Text_TitleLarge)
        }
        backOnToolbar(toolbar)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(4), dp(14), dp(24))
        }

        /** «عام ١٤٤٨ هجري» between two lines. */
        fun yearHeading(year: String) = box.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(18), dp(24), dp(8))
            fun line() = View(ctx).apply { setBackgroundColor(ctx.getColor(R.color.outline)) }
            addView(line(), LinearLayout.LayoutParams(0, dp(1), 1f))
            addView(TextView(ctx).apply {
                text = t("عام {0} هجري", year)
                setTextAppearance(R.style.Text_TitleMedium)
                setTextColor(ctx.getColor(R.color.on_surface))
                setPadding(dp(14), 0, dp(14), 0)
            })
            addView(line(), LinearLayout.LayoutParams(0, dp(1), 1f))
        })

        /** One occasion: past ones faded, the next one filled, later ones with the days left beside. */
        fun card(title: String, date: LocalDate, note: String?, next: Boolean) {
            val left = (date.toEpochDay() - today.toEpochDay()).toInt()
            val past = left < 0
            val fg = ctx.getColor(if (next) R.color.on_primary else R.color.on_surface)
            val dim = if (next) fg else ctx.getColor(R.color.on_surface_variant)
            box.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(14), dp(16), dp(14))
                alpha = if (past) 0.55f else 1f
                background = GradientDrawable().apply {
                    cornerRadius = 22 * d
                    setColor(ctx.getColor(if (next) R.color.primary else R.color.surface))
                    if (!next) setStroke(d.toInt().coerceAtLeast(1), ctx.getColor(R.color.outline))
                }
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(ctx).apply {
                        text = title
                        setTextAppearance(R.style.Text_TitleMedium)
                        setTextColor(fg)
                    })
                    addView(TextView(ctx).apply {
                        text = t("{0} ({1})", PrayerRepo.dayName(date), L.digits(DateTimeFormatter.ofPattern("d MMMM yyyy", PrayerRepo.AR).format(date)))
                        setTextAppearance(R.style.Text_BodyMedium)
                        setTextColor(dim)
                    })
                    if (note != null && !past) addView(TextView(ctx).apply {
                        text = note
                        setTextAppearance(R.style.Text_BodySmall)
                        setTextColor(if (next) fg else ctx.getColor(R.color.primary))
                    })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (!past) addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumWidth = dp(64)
                    addView(TextView(ctx).apply {
                        text = if (left == 0) t("اليوم") else L.digits(left.toString())
                        gravity = Gravity.CENTER
                        textSize = if (left == 0) 18f else 26f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(if (next) fg else ctx.getColor(R.color.primary))
                    })
                    if (left > 0) addView(TextView(ctx).apply {
                        text = t("يوم متبقي")
                        gravity = Gravity.CENTER
                        setTextAppearance(R.style.Text_LabelSmall)
                        setTextColor(dim)
                    })
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(5), 0, dp(5))
            })
        }

        // From the start of this Hijri year, through the next one's first months.
        var yearStart = today
        repeat(360) { if (hijri(yearStart) != (1 to 1)) yearStart = yearStart.minusDays(1) }
        val events = upcoming(yearStart, hijri) + upcoming(yearStart.plusDays(390), hijri).filter { it.date < today.plusDays(400) }
        val nextDate = events.firstOrNull { it.date >= today }?.date
        var year: String? = null
        for (e in events) {
            val y = Hijri.year(e.date, zone)
            if (y != year) {
                yearHeading(y)
                year = y
            }
            card(e.name, e.date, e.note, next = e.date == nextDate)
        }

        // The next voluntary fasts.
        box.addView(TextView(ctx).apply {
            text = t("صيام التطوع القادم")
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
            setPadding(dp(8), dp(20), dp(8), dp(4))
        })
        nextWhiteDays(today, hijri)?.let { card(t("الأيام البيض"), it, t("الثالث عشر والرابع عشر والخامس عشر"), next = false) }
        var mt = today
        while (mt.dayOfWeek != java.time.DayOfWeek.MONDAY && mt.dayOfWeek != java.time.DayOfWeek.THURSDAY) mt = mt.plusDays(1)
        card(PrayerRepo.dayName(mt), mt, t("صيام الاثنين والخميس"), next = false)

        box.addView(TextView(ctx).apply {
            text = t("بحسب تقويم أم القرى، وقد يختلف يوم أو يوم عن رؤية الهلال.")
            gravity = Gravity.CENTER
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(dp(16), dp(12), dp(16), 0)
        })

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setBackgroundColor(ctx.getColor(R.color.bg))
            addView(toolbar)
            addView(ScrollView(ctx).apply { addView(box) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }
}
