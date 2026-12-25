package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** A small sketch of one style of «أوقات اليوم», for choosing it by its shape: the next prayer in teal, the others in grey. */
class TodayStyleSketch(ctx: Context, private val style: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val now = ctx.getColor(R.color.zellige)
    private val rest = androidx.core.graphics.ColorUtils.setAlphaComponent(ctx.getColor(R.color.on_surface_variant), 0x66)

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = 2.5f * d
        /** [x] from the reading edge. */
        fun bar(x: Float, y: Float, wide: Float, tall: Float, on: Boolean) {
            paint.color = if (on) now else rest
            val left = if (L.rtl) w - x - wide else x
            canvas.drawRect(left, y, left + wide, y + tall, paint)
        }
        when (style) {
            AppPrefs.TODAY_GRID -> for (i in 0 until 6) {
                val cw = (w - 2 * gap) / 3
                val ch = (h - gap) / 2
                bar((i % 3) * (cw + gap), (i / 3) * (ch + gap), cw, ch, i == 0)
            }
            AppPrefs.TODAY_STRIP -> for (i in 0 until 6) {
                val cw = (w - 5 * gap) / 6
                bar(i * (cw + gap), h * 0.28f, cw, h * 0.44f, i == 0)
            }
            else -> {
                // The rows carry a picture at their start; the short list is words alone.
                val pictured = style == AppPrefs.TODAY_ROWS
                val n = if (pictured) 4 else 5
                val rh = (h - (n - 1) * gap) / n
                for (i in 0 until n) {
                    val y = i * (rh + gap)
                    if (pictured) bar(0f, y, rh, rh, i == 0)
                    val x = if (pictured) rh + gap else 0f
                    bar(x, y, w - x, rh, i == 0)
                }
            }
        }
    }
}
