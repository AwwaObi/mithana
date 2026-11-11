package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * A zellige lattice in thin lines, filling its bounds: eight-point stars joined by short arms, with
 * a small diamond where four tiles meet. Meant to be given a colour barely off the background.
 */
class ZelligeLatticeDrawable(private val density: Float, color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        this.color = color
    }
    private val path = Path()

    companion object {
        // How far the line stands off its ground, in CIE lightness (L*): felt more than seen. A dark
        // ground needs a wider step than a light one to show the same.
        private const val CONTRAST_LIGHT = 2.5
        private const val CONTRAST_DARK = 7.0

        /**
         * The lattice for a screen of [ctx]'s colours: the background moved towards the outline
         * colour by the same lightness step in every colour style, so it shows alike by day and night.
         */
        fun of(ctx: Context): ZelligeLatticeDrawable {
            val from = DoubleArray(3)
            val to = DoubleArray(3)
            ColorUtils.colorToLAB(ctx.getColor(R.color.bg), from)
            ColorUtils.colorToLAB(ctx.getColor(R.color.outline), to)
            val gap = kotlin.math.abs(to[0] - from[0])
            val step = if (from[0] < 50) CONTRAST_DARK else CONTRAST_LIGHT
            val t = if (gap == 0.0) 0.0 else (step / gap).coerceAtMost(1.0)
            val line = ColorUtils.LABToColor(
                from[0] + (to[0] - from[0]) * t,
                from[1] + (to[1] - from[1]) * t,
                from[2] + (to[2] - from[2]) * t,
            )
            return ZelligeLatticeDrawable(ctx.resources.displayMetrics.density, line)
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        path.rewind()
        val tile = 56 * density
        val half = tile / 2
        val outer = tile * 0.30f     // the star's points
        val inner = outer * 0.7654f  // where its two squares cross
        val diamond = tile * 0.10f
        // Whole tiles, centred, so both edges of the screen cut the pattern alike.
        val cols = ceil(bounds.width() / tile).toInt()
        val rows = ceil(bounds.height() / tile).toInt()
        val startX = bounds.left + (bounds.width() - cols * tile) / 2 + half
        for (row in 0 until rows) {
            val cy = bounds.top + half + row * tile
            for (col in 0 until cols) {
                val cx = startX + col * tile
                for (i in 0 until 16) {
                    val r = if (i % 2 == 0) outer else inner
                    val a = i * PI / 8
                    val x = cx + (r * cos(a)).toFloat()
                    val y = cy + (r * sin(a)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                path.moveTo(cx + outer, cy); path.lineTo(cx + half - diamond, cy)
                path.moveTo(cx - outer, cy); path.lineTo(cx - half + diamond, cy)
                path.moveTo(cx, cy + outer); path.lineTo(cx, cy + half - diamond)
                path.moveTo(cx, cy - outer); path.lineTo(cx, cy - half + diamond)
                // The diamonds on this tile's right and bottom edges (shared with its neighbours).
                diamond(cx + half, cy, diamond)
                diamond(cx, cy + half, diamond)
            }
        }
    }

    private fun diamond(cx: Float, cy: Float, r: Float) {
        path.moveTo(cx, cy - r)
        path.lineTo(cx + r, cy)
        path.lineTo(cx, cy + r)
        path.lineTo(cx - r, cy)
        path.close()
    }

    override fun draw(canvas: Canvas) = canvas.drawPath(path, paint)

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
