package com.adhan.widget

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider

/**
 * One control of the widget editor. [shown] says whether it changes anything in the widget as it is
 * now: the editor asks again after every change, so a control that would do nothing is never there,
 * and one that has just become useful appears (the user, 2026-12-24).
 */
class EditorRow(val shown: () -> Boolean = { true }, val build: () -> Built) {
    /** The control's view, and how it takes the widget's present values. */
    class Built(val view: View, val sync: () -> Unit = {})
}

/** Rows shown together; a tool with more than one page has their [title]s over it. [grid] is a page of pictures. */
class EditorPage(val title: String, val rows: List<EditorRow>, val grid: (() -> EditorGrid)? = null) {
    val shown get() = grid != null || rows.any { it.shown() }
}

/** One button of the editor's bar of tools. */
class EditorTool(val key: String, val title: String, val icon: Int, val pages: List<EditorPage>, val applies: () -> Boolean = { true }) {
    val shown get() = applies() && pages.any { it.shown }
}

/**
 * Makes the editor's controls, all in one look. [onEdit] applies a change to the widget and shows
 * it; the changes of one slide of a slider come with the same first value, and others with null.
 */
class EditorKit(private val ctx: Activity, private val onEdit: (Any?, () -> Unit) -> Unit) {
    private val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()

    /** True while controls are being set from code, so their listeners don't fire back. */
    var syncing = false

    private fun edit(change: () -> Unit) = onEdit(null, change)

    private fun column() = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
    }

    private fun title(text: CharSequence) = TextView(ctx).apply {
        this.text = text
        setTextAppearance(R.style.Text_LabelLarge)
        setTextColor(ctx.getColor(R.color.on_surface))
    }

    fun note(shown: () -> Boolean, text: () -> String) = EditorRow(shown) {
        val v = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(0, dp(4), 0, dp(4))
        }
        EditorRow.Built(v) { v.text = text() }
    }

    /**
     * The name on one side, the value on the other, the slider under them. [sideways]: it moves
     * something to the left or right, so its own right is the right in every language.
     */
    fun slider(
        title: String, range: IntRange, read: () -> Int, write: (Int) -> Unit,
        value: (Int) -> String = { "$it٪" }, step: Int = 1, sideways: Boolean = false, shown: () -> Boolean = { true },
    ) = EditorRow(shown) {
        val box = column()
        val now = TextView(ctx).apply {
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
        }
        box.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
            addView(title(title), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(now)
        })
        val slider = Slider(ctx).apply {
            valueFrom = range.first.toFloat()
            valueTo = range.last.toFloat()
            stepSize = step.toFloat()
            labelBehavior = LabelFormatter.LABEL_GONE
            tickVisibilityMode = com.google.android.material.slider.TickVisibilityMode.TICK_VISIBILITY_HIDDEN
            contentDescription = title
            if (sideways) layoutDirection = View.LAYOUT_DIRECTION_LTR
            // The panel scrolls up and down: a drag along the slider stays the slider's.
            var slide: Any? = null
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) { slide = Any() }
                override fun onStopTrackingTouch(slider: Slider) { slide = null }
            })
            addOnChangeListener { _, v, fromUser -> if (fromUser) onEdit(slide) { write(v.toInt()) } }
        }
        box.addView(slider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        EditorRow.Built(box) {
            val v = read()
            now.text = L.digits(value(v))
            // Between two steps (a value saved by another control) it stands on the nearest one.
            val at = (range.first + Math.round((v.coerceIn(range) - range.first).toFloat() / step) * step).coerceAtMost(range.last)
            if (slider.value != at.toFloat()) slider.value = at.toFloat()
        }
    }

    fun switch(title: String, read: () -> Boolean, write: (Boolean) -> Unit, shown: () -> Boolean = { true }) = EditorRow(shown) {
        val v = MaterialSwitch(ctx).apply {
            text = title
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.on_surface))
            minHeight = dp(48)
            layoutDirection = L.direction
            setOnCheckedChangeListener { v, on ->
                if (syncing) return@setOnCheckedChangeListener
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                edit { write(on) }
            }
        }
        EditorRow.Built(v) { if (v.isChecked != read()) v.isChecked = read() }
    }

    /** One of a few named choices; [options] is asked again each time, so only those that apply are offered. */
    fun <T> choices(title: String?, options: () -> List<Pair<T, String>>, read: () -> T, write: (T) -> Unit, shown: () -> Boolean = { true }) =
        EditorRow(shown) {
            val box = column()
            if (title != null) box.addView(title(title).apply { setPadding(0, dp(8), 0, dp(2)) })
            val group = ChoiceChips(ctx).apply {
                isSingleSelection = true
                isSelectionRequired = true
            }
            box.addView(group, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            var made: List<Pair<T, String>> = emptyList()
            EditorRow.Built(box) {
                val now = options()
                if (now != made) {
                    made = now
                    group.removeAllViews()
                    now.forEach { (value, name) ->
                        group.add(name) {
                            if (syncing) return@add
                            group.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            edit { write(value) }
                        }
                    }
                }
                val at = now.indexOfFirst { it.first == read() }
                if (at >= 0) group.check((group.getChildAt(at) as Chip).id) else group.clearCheck()
            }
        }

    /** A button that shows a value in its own [face] (a font, a city) and opens its chooser. */
    fun button(label: () -> CharSequence, onClick: () -> Unit, face: () -> Typeface? = { null }, icon: Int = R.drawable.ic_chevron, shown: () -> Boolean = { true }) =
        EditorRow(shown) {
            val v = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                minHeight = dp(52)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setIconResource(icon)
                iconGravity = MaterialButton.ICON_GRAVITY_END
                maxLines = 2
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f)
                setOnClickListener { onClick() }
            }
            val box = column().apply {
                setPadding(0, dp(6), 0, dp(6))
                addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            val own = v.typeface
            EditorRow.Built(box) {
                v.text = label()
                v.typeface = face() ?: own
            }
        }

    fun action(label: String, onClick: () -> Unit, shown: () -> Boolean = { true }) = EditorRow(shown) {
        val v = MaterialButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = label
            setOnClickListener { onClick() }
        }
        val box = LinearLayout(ctx).apply {
            layoutDirection = L.direction
            addView(v)
        }
        EditorRow.Built(box)
    }

    /**
     * The colours in two rows that slide sideways, the wheel with every shade first. [same] adds a
     * colour of «the same as …» (value 0), named by it.
     */
    fun colours(
        title: String, read: () -> Int, write: (Int) -> Unit,
        same: String? = null, sameColour: () -> Int = { Color.TRANSPARENT }, alpha: Boolean = false, shown: () -> Boolean = { true },
    ) = EditorRow(shown) {
        val box = column()
        box.addView(title(title).apply { setPadding(0, dp(8), 0, dp(4)) })
        val grid = LinearLayout(ctx).apply { layoutDirection = L.direction }
        val swatches = ArrayList<Pair<Int?, Swatch>>()
        fun add(column: LinearLayout, colour: Int?, name: String, onClick: () -> Unit): Swatch {
            val s = Swatch(ctx).apply {
                contentDescription = name
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onClick()
                }
            }
            column.addView(s, LinearLayout.LayoutParams(dp(48), dp(46)))
            swatches += colour to s
            return s
        }
        fun pair() = column().also { grid.addView(it) }
        val first = pair()
        // Every shade; it wears the present colour when that is none of the ready ones.
        val wheel = add(first, null, t("عجلة الألوان")) {
            ColorPicker.show(ctx, read().takeIf { it != 0 } ?: sameColour().takeIf { it != 0 } ?: Color.WHITE, t("اختر اللون"), alpha) { c -> edit { write(c) } }
        }
        wheel.wheel = ColorPicker.wheelIcon(ctx, dp(38))
        val palette = PALETTE.toMutableList()
        val sameSwatch = if (same != null) add(first, 0, same) { edit { write(0) } } else {
            val c = palette.removeAt(0)
            add(first, c, colourName(c)) { edit { write(c) } }
            null
        }
        palette.chunked(2).forEach { two ->
            val col = pair()
            two.forEach { c -> add(col, c, colourName(c)) { edit { write(c) } } }
        }
        box.addView(HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(20))
            addView(grid)
        })
        EditorRow.Built(box) {
            val now = read()
            swatches.forEach { (c, s) ->
                if (c != null) s.show(if (c == 0) sameColour() else c, c == now, c == 0)
            }
            val other = now != 0 && now !in PALETTE
            wheel.show(if (other) now else 0, other, false)
            sameSwatch?.stateDescriptionOf(now == 0)
        }
    }

    /** One colour: a tile with the app's small cut, a ring and a check when it is the one in use. */
    class Swatch(ctx: android.content.Context) : View(ctx) {
        private val d = resources.displayMetrics.density
        private var colour = 0
        private var on = false
        private var equals = false
        var wheel: android.graphics.drawable.Drawable? = null
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = android.graphics.Path()

        init {
            isClickable = true
            isFocusable = true
            foreground = ctx.getDrawable(R.drawable.row_ripple)
        }

        fun show(colour: Int, on: Boolean, equals: Boolean) {
            if (this.colour == colour && this.on == on && this.equals == equals) return
            this.colour = colour
            this.on = on
            this.equals = equals
            isSelected = on
            invalidate()
        }

        fun stateDescriptionOf(selected: Boolean) { isSelected = selected }

        private fun tile(inset: Float, cut: Float) = path.apply {
            rewind()
            val l = inset; val t = inset; val r = width - inset; val b = height - inset
            moveTo(l + cut, t); lineTo(r - cut, t); lineTo(r, t + cut); lineTo(r, b - cut)
            lineTo(r - cut, b); lineTo(l + cut, b); lineTo(l, b - cut); lineTo(l, t + cut); close()
        }

        override fun onDraw(c: Canvas) {
            if (width == 0) return
            val inset = 5 * d
            if (on) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2 * d
                paint.color = context.getColor(R.color.primary)
                c.drawPath(tile(2 * d, 6 * d), paint)
            }
            val art = wheel
            if (art != null) {
                c.save()
                c.clipPath(tile(inset, 4 * d))
                // The wheel's round picture fills the whole tile.
                val over = (width * 0.22f).toInt()
                art.setBounds(-over, -over, width + over, height + over)
                art.draw(c)
                c.restore()
                if (!on) return
            }
            paint.style = Paint.Style.FILL
            paint.color = colour
            // A colour of the wheel's own sits inside it, so the wheel is still seen.
            c.drawPath(if (art == null) tile(inset, 4 * d) else tile(10 * d, 3 * d), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d
            paint.color = 0x55888888
            c.drawPath(path, paint)
            val solid = ColorUtils.compositeColors(colour, context.getColor(R.color.surface))
            val ink = if (ColorUtils.calculateLuminance(solid) > 0.4) Color.BLACK else Color.WHITE
            paint.color = ink
            paint.strokeWidth = 2.2f * d
            val x = width / 2f
            val y = height / 2f
            if (on) {
                path.rewind()
                path.moveTo(x - 6 * d, y + 0.5f * d); path.lineTo(x - 1.5f * d, y + 5 * d); path.lineTo(x + 6.5f * d, y - 4.5f * d)
                c.drawPath(path, paint)
            } else if (equals) {
                c.drawLine(x - 6 * d, y - 3 * d, x + 6 * d, y - 3 * d, paint)
                c.drawLine(x - 6 * d, y + 3 * d, x + 6 * d, y + 3 * d, paint)
            }
        }
    }

    companion object {
        /** The app's own colours first: cream, navy, brown-gold, the zellige teal (day and night); then the rest. */
        val PALETTE = listOf(
            0xFFF6F2EA, 0xFF121726, 0xFF83631F, 0xFFE0B84F, 0xFF2F7F78, 0xFF6FC2B8,
            0xFFFFFFFF, 0xFF000000, 0xFFF2F2F7, 0xFF1F1F21, 0xFF8E8E93, 0xFFC9A44C,
            0xFF3E91FF, 0xFF5856D6, 0xFFAF52DE, 0xFFE91E63, 0xFFFF3B30, 0xFFFF9500, 0xFFFFD54F, 0xFF34C759,
            0xFF00897B, 0xFF0F2027, 0xFF2C5364, 0xFF5D4037, 0xFFD7A86E,
        ).map { it.toInt() }

        /** What a screen reader says for [c]: the name of one of [PALETTE]'s, else its code. */
        fun colourName(c: Int): String = when (PALETTE.indexOf(c)) {
            0 -> t("كريمي")
            1 -> t("كحلي")
            2 -> t("بني ذهبي")
            3 -> t("ذهبي")
            4 -> t("تركوازي")
            5 -> t("تركوازي فاتح")
            6 -> t("أبيض")
            7 -> t("أسود")
            8 -> t("رمادي فاتح")
            9 -> t("رمادي غامق")
            10 -> t("رمادي")
            11 -> t("ذهبي غامق")
            12 -> t("أزرق")
            13 -> t("نيلي")
            14 -> t("بنفسجي")
            15 -> t("وردي")
            16 -> t("أحمر")
            17 -> t("برتقالي")
            18 -> t("أصفر")
            19 -> t("أخضر")
            20 -> t("أخضر مزرق")
            21 -> t("كحلي غامق")
            22 -> t("أزرق رمادي")
            23 -> t("بني")
            24 -> t("رملي")
            else -> "#%06X".format(java.util.Locale.ROOT, c and 0xFFFFFF)
        }
    }
}

/** The app's own colour as a tint list. */
internal fun tint(ctx: android.content.Context, color: Int) = ColorStateList.valueOf(ctx.getColor(color))
