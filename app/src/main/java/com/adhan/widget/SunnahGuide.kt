package com.adhan.widget

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import org.json.JSONArray
import org.json.JSONObject

/**
 * How each sunnah prayer is prayed (assets/sunnah_info.json) and the Prophet's sunnahs of daily
 * life (assets/daily_sunan.json): a few words each, with a cited hadith.
 */
object SunnahGuide {
    /** The Friday group's name in daily_sunan.json (the Friday widget opens the sunan page at it). */
    const val FRIDAY_GROUP = "يوم الجمعة"

    class Daily(val group: String, val title: String, val hadith: Hadiths.Hadith)

    private fun hadith(o: JSONObject, topic: String) = Hadiths.Hadith(
        topic, o.getString("narrator"), o.optBoolean("female"), o.getString("text"),
        if (o.isNull("bukhari")) null else o.getInt("bukhari"),
        if (o.isNull("muslim")) null else o.getInt("muslim"),
        o.optString("source").takeIf { it.isNotBlank() },
    )

    @Volatile private var daily: List<Daily>? = null

    fun daily(ctx: Context): List<Daily> = daily ?: run {
        val arr = JSONArray(ctx.assets.open("daily_sunan.json").bufferedReader().readText())
        (0 until arr.length()).map { arr.getJSONObject(it) }.map { Daily(it.getString("group"), it.getString("title"), hadith(it, it.getString("group"))) }
            .also { daily = it }
    }

    /** A group's shortcut: «في الصلاة». */
    fun chipLabel(group: String): String = when (group) {
        "آداب يومية" -> t("آداب يومية")
        FRIDAY_GROUP -> t("يوم الجمعة")
        else -> t("في {0}", t(group))
    }

    /** One a day, the same all day; or the one [offset] after it (taps on the widget's text). */
    fun ofDay(ctx: Context, day: java.time.LocalDate, offset: Int = 0): Daily {
        val list = daily(ctx)
        return list[Math.floorMod(day.toEpochDay() + 7 + offset, list.size.toLong()).toInt()]
    }

    /** The sheet for one sunnah prayer: how it is prayed, then its hadiths. */
    fun showHow(ctx: Context, item: Sunnah.Item, date: java.time.LocalDate) {
        val info = runCatching {
            JSONObject(ctx.assets.open("sunnah_info.json").bufferedReader().readText()).optJSONObject(item.key.toString())
        }.getOrNull() ?: return
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val sheet = BottomSheetDialog(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(20), dp(12), dp(20), dp(24))
        }
        box.addView(TextView(ctx).apply {
            text = Sunnah.name(item, date)
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ctx.getColor(R.color.on_surface))
            setPadding(0, dp(8), 0, dp(4))
            backClosing(sheet)
        })
        box.addView(TextView(ctx).apply {
            text = t(info.getString("how"))
            setTextAppearance(R.style.Text_BodyLarge)
            setTextColor(ctx.getColor(R.color.on_surface))
            setLineSpacing(0f, 1.3f)
            setPadding(0, dp(8), 0, dp(12))
        })
        val hs = info.getJSONArray("hadiths")
        for (i in 0 until hs.length()) box.addView(hadithCard(ctx, hadith(hs.getJSONObject(i), "")))
        sheet.setContentView(ScrollView(ctx).apply { addView(box) })
        sheet.show()
    }

    /** A hadith: its narrator, its text, its reference. */
    fun hadithCard(ctx: Context, h: Hadiths.Hadith, title: String? = null): View {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = cutShape(ctx.getColor(R.color.surface), 12 * d, d, ctx.getColor(R.color.outline))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(6), 0, dp(6))
            }
            if (title != null) addView(TextView(ctx).apply {
                text = title
                setTextAppearance(R.style.Text_TitleMedium)
                setTextColor(ctx.getColor(R.color.on_surface))
            })
            addView(TextView(ctx).apply {
                text = h.text
                textSize = 18f
                setLineSpacing(0f, 1.45f)
                setTextColor(ctx.getColor(R.color.on_surface))
                typeface = runCatching { ResourcesCompat.getFont(ctx, R.font.amiri) }.getOrNull()
                setPadding(0, dp(4), 0, dp(4))
            })
            addView(TextView(ctx).apply {
                text = Hadiths.narratorLine(h) + " · " + Hadiths.reference(h)
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(ctx.getColor(R.color.on_surface_variant))
            })
        }
    }
}

/** «من هدي النبي ﷺ»: his sunnahs of daily life, by group, each with its hadith. */
class DailySunanFragment : Fragment(), WidePage {
    override val pageDp get() = 1040

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val toolbar = MaterialToolbar(ctx).apply {
            title = t("من هدي النبي ﷺ")
            setTitleTextAppearance(ctx, R.style.Text_PageTitle)
        }
        backOnToolbar(toolbar)
        val box = ColumnsLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            grid = true
            setPadding(dp(16), dp(4), dp(16), dp(24))
        }
        val scroll = ScrollView(ctx)
        val sectionHeaders = linkedMapOf<String, View>()
        var group: String? = null
        val daily = SunnahGuide.daily(ctx)
        val shown = if (PrayerRepo.today(ctx).dayOfWeek == java.time.DayOfWeek.FRIDAY)
            daily.filter { it.group == SunnahGuide.FRIDAY_GROUP } + daily.filter { it.group != SunnahGuide.FRIDAY_GROUP }
        else daily
        for (s in shown) {
            if (s.group != group) {
                group = s.group
                val header = TextView(ctx).apply {
                    text = t(s.group)
                    setTextAppearance(R.style.Text_Section)
                    setPadding(dp(8), dp(16), dp(8), dp(4))
                }
                box.addView(header)
                sectionHeaders.putIfAbsent(s.group, header)
                if (s.group == SunnahGuide.FRIDAY_GROUP) box.addView(MaterialButton(ctx).apply {
                    ColumnsLayout.span(this)
                    text = t("اقرأ سورة الكهف")
                    setOnClickListener { (activity as? MainActivity)?.openKahf() }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(4)
                    bottomMargin = dp(8)
                })
            }
            val card = SunnahGuide.hadithCard(ctx, s.hadith, title = t(s.title)) as LinearLayout
            card.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                fun paint() {
                    val saved = Saved.has(ctx, s.hadith.key)
                    setIconResource(if (saved) R.drawable.ic_star else R.drawable.ic_star_border)
                    contentDescription = if (saved) t("إزالة من محفوظاتي") else t("حفظ في محفوظاتي")
                }
                paint()
                setOnClickListener {
                    val now = Saved.toggle(ctx, s.hadith.key, s.hadith.text, t(s.title) + " · " + Hadiths.narratorLine(s.hadith) + " · " + Hadiths.reference(s.hadith))
                    (activity as? MainActivity)?.toast(if (now) t("حُفظ في محفوظاتي") else t("أُزيل من محفوظاتي"))
                    paint()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = android.view.Gravity.END
            })
            // Shared with its title, narrator and source.
            (card.getChildAt(card.childCount - 1) as? View)?.let { star ->
                card.removeView(star)
                card.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.END
                    addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                        setIconResource(R.drawable.ic_share)
                        contentDescription = t("مشاركة")
                        setOnClickListener {
                            Share.text(ctx, t(s.title) + "\n" + s.hadith.text + "\n" + Hadiths.narratorLine(s.hadith) + " · " + Hadiths.reference(s.hadith))
                        }
                    })
                    addView(star)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            box.addView(card)
        }
        val sections = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = t("الأقسام")
            setTextAppearance(R.style.Text_LabelLarge)
            minHeight = dp(48)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            iconGravity = MaterialButton.ICON_GRAVITY_END
            setIconResource(R.drawable.ic_expand_more)
            setOnClickListener { anchor ->
                PopupMenu(ctx, anchor, Gravity.START).apply {
                    sectionHeaders.forEach { (name, header) ->
                        menu.add(SunnahGuide.chipLabel(name)).setOnMenuItemClickListener {
                            scroll.smoothScrollTo(0, header.top)
                            true
                        }
                    }
                    show()
                }
            }
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            addView(toolbar)
            addView(zelligeStrip(ctx))
            addView(sections, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(16)
                marginEnd = dp(16)
                bottomMargin = dp(4)
            })
            addView(scroll.apply { addView(box) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            scroll.id = R.id.page_scroll  // so a turned phone keeps its place
            scrollView = scroll
            headers = sectionHeaders
            // Opened for one group (the Friday widget's «سنن الجمعة»): straight to its section,
            // the first time only (a turned phone keeps where the reader was).
            if (savedInstanceState == null) arguments?.getString(ARG_GROUP)?.let { scrollToGroup(it) }
        }
    }

    private var scrollView: ScrollView? = null
    private var headers: Map<String, View> = emptyMap()

    /** Shows [group]'s section (also when the page is open already and the widget asks again). */
    fun scrollToGroup(group: String) {
        val scroll = scrollView ?: return
        val header = headers[group] ?: return
        if (header.height > 0) {
            scroll.smoothScrollTo(0, header.top)
            return
        }
        // Once laid out (its place is known only then).
        scroll.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (header.height == 0) return
                scroll.viewTreeObserver.removeOnGlobalLayoutListener(this)
                scroll.scrollTo(0, header.top)
            }
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        scrollView = null
        headers = emptyMap()
    }

    companion object {
        /** The group to open at, as in daily_sunan.json («يوم الجمعة»). */
        const val ARG_GROUP = "group"
    }
}
