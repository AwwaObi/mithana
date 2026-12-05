package com.adhan.widget

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton

/** A number between − and + that can also be typed in; [onChange] gets each new value in [range]. */
class Stepper(private val ctx: Context, start: Int, range: IntRange, private val onChange: (Int) -> Unit) {
    var range = range
    var value = start.coerceIn(range)
        private set
    private val d = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    private val input = android.widget.EditText(ctx).apply {
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        gravity = Gravity.CENTER
        setTextAppearance(R.style.Text_TitleLarge)
        setTextColor(ctx.getColor(R.color.on_surface))
        setText(value.toString())
        setSelectAllOnFocus(true)
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val n = s.toString().toIntOrNull() ?: return
                if (n in this@Stepper.range && n != value) {
                    value = n
                    onChange(n)
                }
            }
        })
        setOnFocusChangeListener { _, has -> if (!has) setText(value.toString()) }
    }

    private fun button(sign: String, step: Int) =
        MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = sign
            textSize = 22f
            minWidth = 0
            minimumWidth = 0
            insetTop = 0
            insetBottom = 0
            setPadding(0, 0, 0, 0)
            cornerRadius = (Shapes.SMALL * resources.displayMetrics.density).toInt()
            contentDescription = if (step > 0) t("زيادة") else t("إنقاص")
            setOnClickListener { set(value + step) }
            setOnLongClickListener { set(value + step * 10); true }
        }

    /** Kept left to right (− 20 +) in every language, like a number line. */
    val view: View = LinearLayout(ctx).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        addView(button("−", -1), LinearLayout.LayoutParams(dp(48), dp(48)))
        addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        })
        addView(button("+", 1), LinearLayout.LayoutParams(dp(48), dp(48)))
    }

    fun set(v: Int) {
        value = v.coerceIn(range)
        input.setText(value.toString())
        input.setSelection(input.text.length)
        onChange(value)
    }
}
