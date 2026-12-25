package com.adhan.widget

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * The line between the two rows of «أوقات اليوم»'s grid, with a small woven star at each place a
 * line between the columns meets it. [gutter] is the room between two of the three equal columns.
 */
class GridCrossing(
    private val d: Float, private val hair: Float, private val gutter: Float,
    private val line: Int, lineAlpha: Float, private val square: Int, private val diamond: Int,
) : Drawable() {
    private val paint = Paint().apply {
        color = line
        alpha = (alpha * lineAlpha).toInt()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val y = b.exactCenterY()
        val inset = 10 * d
        paint.shader = hairlineFade(line, d, b.left + inset, b.right - inset, upright = false)
        // In a layer of its own: the star clears the line under it.
        val layer = canvas.saveLayer(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), null)
        canvas.drawRect(b.left + inset, y - hair / 2, b.right - inset, y + hair / 2, paint)
        val column = (b.width() - 2 * gutter) / 3f
        for (x in floatArrayOf(b.left + column + gutter / 2, b.right - column - gutter / 2)) {
            canvas.drawCircle(x, y, 8 * d, GAP)
            ZelligeArt.wovenStar(canvas, x, y, 4.2f * d, square, diamond, 1.6f * d, 0.5f * d)
        }
        canvas.restoreToCount(layer)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        const val HEIGHT_DP = 16f
        private val GAP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        }
    }
}
