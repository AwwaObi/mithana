package com.adhan.widget

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Missed prayers still to make up, counted by the user: one number per prayer, kept on the phone. */
object Qada {
    val PRAYERS = intArrayOf(PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR, PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("qada", Context.MODE_PRIVATE)

    fun count(ctx: Context, prayer: Int) = sp(ctx).getInt("p$prayer", 0)
    fun set(ctx: Context, prayer: Int, n: Int) = sp(ctx).edit().putInt("p$prayer", n.coerceIn(0, 99_999)).apply()
    fun total(ctx: Context) = PRAYERS.sumOf { count(ctx, it) }

    /** «قضاء الفوائت: ٣ صلوات», or the name alone when none is owed. */
    fun label(owed: Int): String = when {
        owed == 0 -> t("قضاء الفوائت")
        owed == 1 -> t("قضاء الفوائت: صلاة واحدة")
        owed == 2 -> t("قضاء الفوائت: صلاتان")
        owed % 100 in 3..10 -> t("قضاء الفوائت: {0} صلوات", owed)
        else -> t("قضاء الفوائت: {0} صلاة", owed)
    }

    /** «−  ١٢  +» for each prayer: add what was missed, take away each one made up. */
    fun show(ctx: Context, onChange: () -> Unit) {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            layoutDirection = L.direction
        }
        box.addView(TextView(ctx).apply {
            text = t("سجّل الصلوات الفائتة، واضغط «−» كلما قضيت واحدة.")
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(0, 0, 0, dp(8))
        })
        val plainDay = java.time.LocalDate.of(2026, 1, 1)  // a Thursday: Dhuhr, never «الجمعة»
        for (p in PRAYERS) {
            val num = TextView(ctx).apply {
                gravity = Gravity.CENTER
                setTextAppearance(R.style.Text_TitleMedium)
                text = L.digits(count(ctx, p).toString())
            }
            fun step(by: Int) = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonOutlinedStyle).apply {
                text = if (by > 0) "+" else "−"
                contentDescription = if (by > 0) t("زيادة {0}", PrayerRepo.name(p, plainDay)) else t("قضيت صلاة {0}", PrayerRepo.name(p, plainDay))
                setOnClickListener {
                    set(ctx, p, count(ctx, p) + by)
                    num.text = L.digits(count(ctx, p).toString())
                    onChange()
                }
            }
            box.addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(ctx).apply {
                    text = PrayerRepo.name(p, plainDay)
                    setTextAppearance(R.style.Text_TitleMedium)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(step(-1))
                addView(num, LinearLayout.LayoutParams(dp(56), LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(step(+1))
            })
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("قضاء الفوائت"))
            .setView(box)
            .setPositiveButton(t("تم"), null)
            .show()
    }
}
