package com.adhan.widget

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * What stays of the hidden rail at the screen's edge: a slim navy tab, cut on its inner corners and
 * lined in gold like the rail's panel, with an arrow that points into the page. The view round it
 * is larger, for the finger.
 */
class RailHandleDrawable(private val density: Float, navy: Int, gold: Int, private val rtl: Boolean) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = gold
    }
    private val arrow = Paint(line).apply {
        strokeWidth = 1.8f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = WIDTH_DP * density
        val h = HEIGHT_DP * density
        val cut = Shapes.MEDIUM * density
        val half = density / 2
        canvas.save()
        canvas.translate((if (rtl) b.right else b.left).toFloat(), b.exactCenterY() - h / 2)
        if (rtl) canvas.scale(-1f, 1f)
        val tab = Path().apply {
            moveTo(-density, half)
            lineTo(w - cut, half)
            lineTo(w - half, cut)
            lineTo(w - half, h - cut)
            lineTo(w - cut, h - half)
            lineTo(-density, h - half)
            close()
        }
        canvas.drawPath(tab, fill)
        canvas.drawPath(tab, line)
        val s = 3 * density
        val x = w / 2 - s / 2
        canvas.drawPath(Path().apply {
            moveTo(x, h / 2 - 2 * s)
            lineTo(x + 1.4f * s, h / 2)
            lineTo(x, h / 2 + 2 * s)
        }, arrow)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val WIDTH_DP = 16
        const val HEIGHT_DP = 60
    }
}
