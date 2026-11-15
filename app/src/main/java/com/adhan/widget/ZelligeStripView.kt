package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The thin zellige frieze under an inner screen's title: a row of eight-point stars with a small
 * diamond between each two, as tall as the view and centred across its width.
 */
class ZelligeStripView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.zellige) }
    private val diamond = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.primary) }
    private val stars = Path()
    private val diamonds = Path()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        stars.rewind()
        diamonds.rewind()
        if (w <= 0 || h <= 0) return
        val tile = h * 1.6f
        val outer = h / 2f
        val inner = outer * 0.7654f  // where the star's two squares cross
        val small = h * 0.16f
        val count = (w / tile).toInt()
        val start = (w - count * tile) / 2 + tile / 2
        val cy = h / 2f
        for (n in 0 until count) {
            val cx = start + n * tile
            for (i in 0 until 16) {
                val r = if (i % 2 == 0) outer else inner
                val a = i * PI / 8
                val x = cx + (r * cos(a)).toFloat()
                val y = cy + (r * sin(a)).toFloat()
                if (i == 0) stars.moveTo(x, y) else stars.lineTo(x, y)
            }
            stars.close()
            if (n < count - 1) {
                val mx = cx + tile / 2
                diamonds.moveTo(mx, cy - small)
                diamonds.lineTo(mx + small, cy)
                diamonds.lineTo(mx, cy + small)
                diamonds.lineTo(mx - small, cy)
                diamonds.close()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(stars, star)
        canvas.drawPath(diamonds, diamond)
    }
}

/** The frieze sized for under a screen's toolbar, as a row of a vertical LinearLayout. */
fun zelligeStrip(ctx: Context): View = ZelligeStripView(ctx).apply {
    val d = resources.displayMetrics.density
    layoutParams = android.widget.LinearLayout.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT, (7 * d).toInt(),
    ).apply {
        marginStart = (16 * d).toInt()
        marginEnd = (16 * d).toInt()
        bottomMargin = (8 * d).toInt()
    }
}
