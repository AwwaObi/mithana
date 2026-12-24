package com.adhan.widget

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Moving a prayer's time by the user's own minutes ([TimeAdjust]), to match their mosque: from a
 * long press on the time on the home screen, or from «تعديل الأوقات» in the settings. No fixed
 * limit; a time only stops short of the time before it and the one after it.
 */
object TimeAdjustDialog {

    /** All six times, each with its own minutes; tapping one opens [show] for it. */
    fun showAll(ctx: Context, onChanged: () -> Unit) {
        val today = PrayerRepo.today(ctx)
        val labels = (0..5).map { i -> PrayerRepo.name(i, today) + " · " + summary(TimeAdjust.minutes(ctx, i)) }
        val b = MaterialAlertDialogBuilder(ctx)
            .setTitle(t("تعديل الأوقات"))
            .setItems(labels.toTypedArray()) { _, i -> show(ctx, i) { onChanged(); showAll(ctx, onChanged) } }
            .setNegativeButton(t("إغلاق"), null)
        if (TimeAdjust.any(ctx)) b.setNeutralButton(t("إلغاء كل التعديلات")) { _, _ ->
            TimeAdjust.reset(ctx)
            onChanged()
        }
        b.show()
    }

    /** «بدون تعديل», «تأخير ٣ دقائق» or «تقديم ٥ دقائق». */
    fun summary(m: Int): String = when {
        m > 0 -> t("تأخير {0}", AlertPrefs.minutesText(m))
        m < 0 -> t("تقديم {0}", AlertPrefs.minutesText(-m))
        else -> t("بدون تعديل")
    }

    /** One time's minutes: − and + a minute at a time, or the number typed in. */
    fun show(ctx: Context, i: Int, onChanged: () -> Unit) {
        val today = PrayerRepo.today(ctx)
        val place = AppPrefs.location(ctx)
        // The place changed while this was open (a location just found): these minutes were chosen
        // over the other city's times, so it opens again on the new one's instead of saving.
        fun save(minutes: Int) {
            val now = AppPrefs.location(ctx)
            if (now.lat != place.lat || now.lng != place.lng) return show(ctx, i, onChanged)
            TimeAdjust.set(ctx, i, minutes)
            onChanged()
        }
        val raw = PrayerRepo.rawTimesFor(ctx, today)[i]
        val range = TimeAdjust.range(ctx, i)
        var value = TimeAdjust.minutes(ctx, i).coerceIn(range)
        val d = ctx.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()

        val time = TextView(ctx).apply {
            setTextAppearance(R.style.Text_HeadlineSmall)
            setTextColor(ctx.getColor(R.color.on_surface))
            gravity = Gravity.CENTER
            fontFeatureSettings = "tnum"
        }
        val calc = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            gravity = Gravity.CENTER
            text = t("الوقت المحسوب: {0}", PrayerRepo.formatTime(ctx, raw, withAmPm = true))
        }
        val limit = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.primary))
            gravity = Gravity.CENTER
        }
        val input = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            gravity = Gravity.CENTER
            minEms = 4
            setSelectAllOnFocus(true)
            contentDescription = t("الدقائق: موجب للتأخير وسالب للتقديم")
        }
        fun button(label: String, desc: String) = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            textSize = 22f
            contentDescription = desc
            minWidth = px(56)
        }
        val minus = button("−", t("تقديم دقيقة"))
        val plus = button("+", t("تأخير دقيقة"))

        var typing = false
        fun render(fromInput: Boolean = false) {
            time.text = PrayerRepo.formatTime(ctx, raw + value * 60_000L, withAmPm = true)
            // Said once the time has reached the one next to it.
            limit.text = when {
                value == range.last && i < 5 -> t("لا يمكن أن يصل إلى وقت {0}", PrayerRepo.name(i + 1, today))
                value == range.last -> t("لا يمكن أن يصل إلى فجر الغد")
                value == range.first && i > 0 -> t("لا يمكن أن يسبق وقت {0}", PrayerRepo.name(i - 1, today))
                value == range.first -> t("لا يمكن أن يسبق عشاء الأمس")
                else -> ""
            }
            limit.visibility = if (limit.text.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            minus.isEnabled = value > range.first
            plus.isEnabled = value < range.last
            if (!fromInput) {
                typing = true
                input.setText(value.toString())
                input.setSelection(input.text.length)
                typing = false
            }
        }
        input.doAfterTextChanged { e ->
            if (typing) return@doAfterTextChanged
            // Arabic-Indic digits typed on an Arabic keyboard count as well.
            val s = e.toString().map { c -> if (c in '٠'..'٩') '0' + (c - '٠') else if (c in '۰'..'۹') '0' + (c - '۰') else c }
                .joinToString("").replace('−', '-')
            val n = s.toIntOrNull() ?: return@doAfterTextChanged
            value = n.coerceIn(range)
            render(fromInput = n == value)
        }
        minus.setOnClickListener { value = (value - 1).coerceIn(range); render() }
        plus.setOnClickListener { value = (value + 1).coerceIn(range); render() }

        val stepper = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(minus)
            addView(input, LinearLayout.LayoutParams(px(96), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = px(12); marginEnd = px(12)
            })
            addView(plus)
        }
        val hint = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            gravity = Gravity.CENTER
            text = t("بالدقائق: + للتأخير و − للتقديم. يتبعه الأذان والإقامة والويدجت والساعة.")
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(24), px(12), px(24), 0)
            addView(time)
            addView(calc, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4) })
            addView(stepper, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(16) })
            addView(limit, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) })
            addView(hint, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) })
        }
        render()

        val b = MaterialAlertDialogBuilder(ctx)
            .setTitle(t("تعديل وقت {0}", PrayerRepo.name(i, today)))
            .setView(body)
            .setPositiveButton(t("حفظ")) { _, _ ->
                if (value != TimeAdjust.minutes(ctx, i)) save(value)
            }
            .setNegativeButton(t("إلغاء"), null)
        if (TimeAdjust.minutes(ctx, i) != 0) b.setNeutralButton(t("بدون تعديل")) { _, _ -> save(0) }
        b.show()
    }
}
