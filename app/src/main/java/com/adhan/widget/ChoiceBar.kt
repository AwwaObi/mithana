package com.adhan.widget

import android.content.Context
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import kotlin.math.ceil

/**
 * Two to four choices joined in one bar, of equal width. Their names always fit, in every language:
 * on one line where they can, a little smaller or on two lines where they can't, all of one size and
 * one height; and where even that is too tight, one under the other (the user, 2026-12-24).
 */
class ChoiceBar @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : MaterialButtonToggleGroup(ctx, attrs) {
    private val d = resources.displayMetrics.density
    private var fitted: List<Any>? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) fit(MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fit(width: Int) {
        val buttons = (0 until childCount).map { getChildAt(it) }.filterIsInstance<MaterialButton>().filter { it.visibility != View.GONE }
        if (buttons.isEmpty() || width <= 0) return
        val now: List<Any> = listOf(width, resources.configuration.fontScale) + buttons.map { it.text.toString() }
        if (now == fitted) return
        fitted = now
        val side = (SIDE_DP * d).toInt()
        fun icon(b: MaterialButton) = if (b.icon == null) 0 else b.iconSize.coerceAtLeast((18 * d).toInt()) + b.iconPadding
        // As setTextSize converts it: with a large system text Android enlarges small and big letters differently.
        fun px(sp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, AppFonts.ownSize(buttons[0], sp), resources.displayMetrics)
        fun fits(size: Float, lines: Int, room: Int) = buttons.all { b ->
            val left = room - 2 * side - icon(b)
            linesOf(b.text, TextPaint(b.paint).apply { textSize = px(size) }, left) <= lines
        }
        val room = width / buttons.size
        val tried = ONE_LINE_SP.map { it to 1 } + TWO_LINES_SP.map { it to 2 }
        val found = tried.firstOrNull { (size, lines) -> fits(size, lines, room) }
        val stacked = found == null
        val (size, _) = found ?: (tried.firstOrNull { (size, lines) -> fits(size, lines, width) } ?: tried.last())
        if ((orientation == VERTICAL) != stacked) orientation = if (stacked) VERTICAL else HORIZONTAL
        val tall = buttons.maxOf { b ->
            val paint = TextPaint(b.paint).apply { textSize = px(size) }
            val n = linesOf(b.text, paint, (if (stacked) width else room) - 2 * side - icon(b)).coerceIn(1, 2)
            ceil(n * paint.fontSpacing).toInt()
        }
        buttons.forEach { b ->
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, AppFonts.ownSize(b, size))
            b.maxLines = 2
            b.ellipsize = null
            b.gravity = Gravity.CENTER
            b.textAlignment = View.TEXT_ALIGNMENT_GRAVITY
            b.insetTop = 0
            b.insetBottom = 0
            b.minWidth = 0
            b.minimumWidth = 0
            b.setPadding(side, 0, side, 0)
            b.minHeight = maxOf((MIN_HEIGHT_DP * d).toInt(), tall + (12 * d).toInt())
            b.layoutParams = (b.layoutParams as LinearLayout.LayoutParams).apply {
                this.width = if (stacked) LinearLayout.LayoutParams.MATCH_PARENT else 0
                height = LinearLayout.LayoutParams.WRAP_CONTENT
                weight = if (stacked) 0f else 1f
            }
        }
    }

    companion object {
        private const val SIDE_DP = 8
        private const val MIN_HEIGHT_DP = 48
        private val ONE_LINE_SP = listOf(14f, 13.5f, 13f, 12.5f)
        private val TWO_LINES_SP = listOf(14f, 13f, 12f, 11.5f)

        /** How many lines [text] takes in [room]; many when one of its words is wider than that. */
        fun linesOf(text: CharSequence, paint: TextPaint, room: Int): Int {
            if (room <= 0) return Int.MAX_VALUE
            if (text.split(' ', '\n').any { ceil(paint.measureText(it)) > room }) return Int.MAX_VALUE
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, room)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build().lineCount
        }
    }
}
