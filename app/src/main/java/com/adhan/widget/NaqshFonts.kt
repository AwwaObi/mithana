package com.adhan.widget

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat

/** The Arabic faces offered for the day's name in «نقش». */
object NaqshFonts {
    class Option(val key: String, val label: String, val font: Int)

    /** The day's names drawn by hand for the app (pictures, not a font): res/drawable-nodpi/naqsh_day_hand_*. */
    const val HAND = "hand"

    val all = listOf(
        Option(HAND, t("خط مِئذنة (مرسوم)"), R.font.arefruqaa),
        // Drawn from paths (assets/midhana-2.json, AMoshref-Thulth, SIL OFL 1.1); the face is only for the list.
        Option(Midhana2.KEY, t("خط مئذنة الثاني"), R.font.arefruqaa),
        Option("arefruqaa", t("رقعة"), R.font.arefruqaa),
        // Layla Thuluth, Mohammed Isam, SIL OFL 1.1 (assets/licenses/LaylaThuluth-OFL.txt).
        Option("laylathuluth", t("ثلث (ليلى)"), R.font.laylathuluth),
        Option("amiri", t("أميري"), R.font.amiri),
        Option("scheherazade", t("شهرزاد"), R.font.scheherazade),
        Option("lateef", t("لطيف"), R.font.lateef),
        Option("reemkufi", t("ريم كوفي"), R.font.reemkufi),
        Option("katibeh", t("كاتبة"), R.font.katibeh),
        Option("alkalami", t("القلمي"), R.font.alkalami),
        Option("lemonada", t("ليمونادة"), R.font.lemonada),
        Option("markazi", t("مركزي"), R.font.markazi),
        Option("rakkas", t("رقّاص"), R.font.rakkas),
        Option("jomhuria", t("جمهورية"), R.font.jomhuria),
        Option("blaka", t("بلاكا"), R.font.blaka),
        Option("notonaskh", t("خط النسخ"), R.font.notonaskh),
    )

    fun byKey(key: String?): Option = all.firstOrNull { it.key == key } ?: all.first()

    /** The hand-drawn name of the day of [day] (Sunday first, as the pictures are numbered). */
    fun handPicture(day: java.time.DayOfWeek): Int = when (day.value % 7) {
        0 -> R.drawable.naqsh_day_hand_0
        1 -> R.drawable.naqsh_day_hand_1
        2 -> R.drawable.naqsh_day_hand_2
        3 -> R.drawable.naqsh_day_hand_3
        4 -> R.drawable.naqsh_day_hand_4
        5 -> R.drawable.naqsh_day_hand_5
        else -> R.drawable.naqsh_day_hand_6
    }

    /** Faces for the big clock: bold display faces whose digits read from across a room. */
    val clock = listOf(
        Option("lalezar", t("لاله‌زار"), R.font.lalezar),
        Option("jomhuria", t("جمهورية"), R.font.jomhuria),
        Option("rakkas", t("رقّاص"), R.font.rakkas),
        Option("blaka", t("بلاكا"), R.font.blaka),
        Option("reemkufi", t("ريم كوفي"), R.font.reemkufi),
        Option("changa", t("تشانغا"), R.font.changa),
        Option("baloo", t("بالو"), R.font.baloo),
        Option("lemonada", t("ليمونادة"), R.font.lemonada),
        Option("marhey", t("مرحي"), R.font.marhey),
        Option("thmanyah", t("ثمانية"), R.font.thmanyah),
    )

    fun clockByKey(key: String?): Option = clock.firstOrNull { it.key == key } ?: clock.first()

    fun clockTypeface(ctx: Context, key: String?): Typeface =
        ResourcesCompat.getFont(ctx, clockByKey(key).font) ?: Typeface.DEFAULT_BOLD

    fun typeface(ctx: Context, key: String?): Typeface =
        ResourcesCompat.getFont(ctx, byKey(key).font) ?: Typeface.DEFAULT_BOLD
}
