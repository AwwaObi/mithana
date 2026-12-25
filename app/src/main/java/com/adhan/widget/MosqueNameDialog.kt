package com.adhan.widget

import android.content.Context
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText

/** Asks for the mosque of the «المسجد» widget: any name, or either Haram (its photo and imams). */
fun askMosqueName(ctx: Context, onSaved: () -> Unit) {
    val d = ctx.resources.displayMetrics.density
    val input = TextInputEditText(ctx.outlinedField()).apply {
        setText(AppPrefs.mosqueName(ctx))
        setSelection(text?.length ?: 0)
        hint = t("مثال: مسجد الحي")
    }
    MaterialAlertDialogBuilder(ctx)
        .setTitle(t("اسم المسجد"))
        .setView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), 0)
            addView(outlinedBox(ctx, input))
            // Either Haram: its photo and its imams in the mosque widget.
            addView(ChoiceChips(ctx).apply {
                listOf(t("المسجد الحرام"), t("المسجد النبوي")).forEach { n ->
                    addView(ChoiceChips.make(this, n).apply {
                        isCheckable = false
                        setOnClickListener { input.setText(n); input.setSelection(n.length) }
                    })
                }
            })
            addView(TextView(ctx).apply {
                text = t("مع أحد الحرمين يظهر في ويدجت «المسجد» صورة الحرم وإمام الصلاة القادمة.")
                setTextAppearance(R.style.Text_BodySmall)
            })
        })
        .setPositiveButton(t("حفظ")) { _, _ ->
            AppPrefs.setMosqueName(ctx, input.text?.toString().orEmpty())
            onSaved()
        }
        .setNegativeButton(t("إلغاء"), null)
        .show()
}
