package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/** The line's thickness, in dp: a hair, on every screen. */
const val HAIRLINE_DP = 0.75f

/** How strong it is over the outline's colour, and over a card of a colour of its own. */
const val HAIRLINE_ALPHA = 0.6f
const val HAIRLINE_ALPHA_ON_COLOUR = 0.3f

/**
 * The one line that parts two rows of a card, everywhere in the app: a hair of the outline's
 * colour, from where the rows' text starts ([start], dp) to where it ends ([end], dp), melting away
 * at both ends. Two rows get none where one of them is marked: the mark's own edge parts them.
 */
fun hairline(ctx: Context, start: Int = 0, end: Int = 0, top: Int = 0, bottom: Int = 0, color: Int? = null): View {
    val d = ctx.resources.displayMetrics.density
    return View(ctx).apply {
        background = HairlineDrawable(color ?: ctx.getColor(R.color.outline), d)
        alpha = if (color == null) HAIRLINE_ALPHA else HAIRLINE_ALPHA_ON_COLOUR
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hairlinePx(d)).apply {
            marginStart = (start * d).toInt()
            marginEnd = (end * d).toInt()
            topMargin = (top * d).toInt()
            bottomMargin = (bottom * d).toInt()
        }
    }
}

/** [HAIRLINE_DP] in whole pixels, never less than one. */
fun hairlinePx(density: Float): Int = Math.round(HAIRLINE_DP * density).coerceAtLeast(1)

/** How far the line takes to melt away at each end, in dp; never more than [FADE_PART] of it. */
private const val FADE_DP = 48f
private const val FADE_PART = 0.3f

/** The shader of a line of [color] from [from] to [to] along one axis, clear at both ends. */
fun hairlineFade(color: Int, density: Float, from: Float, to: Float, upright: Boolean): Shader {
    val clear = color and 0xFFFFFF
    val part = if (to > from) (FADE_DP * density / (to - from)).coerceAtMost(FADE_PART) else FADE_PART
    return LinearGradient(
        if (upright) 0f else from, if (upright) from else 0f, if (upright) 0f else to, if (upright) to else 0f,
        intArrayOf(clear, color, color, clear), floatArrayOf(0f, part, 1 - part, 1f), Shader.TileMode.CLAMP,
    )
}

/** A line along the longer side of its bounds, melting away at both ends. */
class HairlineDrawable(private val color: Int, private val density: Float) : Drawable() {
    private val paint = Paint()

    override fun onBoundsChange(bounds: Rect) {
        val upright = bounds.height() > bounds.width()
        paint.shader = if (upright) hairlineFade(color, density, bounds.top.toFloat(), bounds.bottom.toFloat(), true)
        else hairlineFade(color, density, bounds.left.toFloat(), bounds.right.toFloat(), false)
    }

    override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** The same line for a layout file. */
class HairlineView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    init {
        background = HairlineDrawable(ctx.getColor(R.color.outline), resources.displayMetrics.density)
        alpha = HAIRLINE_ALPHA
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}
