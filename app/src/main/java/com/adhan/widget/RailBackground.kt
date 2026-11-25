package com.adhan.widget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.random.Random

/**
 * The navigation rail's background on wide screens (the user's picture, 2026-11-25): a navy
 * panel with cut corners standing a little in from the screen's edges, a faint grain over it, a
 * gold double line down the edge facing the content, and a small arch ornament near the top and
 * the bottom (rising at the top, hanging at the bottom). The panel starts under the status bar
 * ([top] px). [contentOnRight]: the content is to the rail's right (a left-to-right language).
 */
class RailBackground(
    private val density: Float,
    navy: Int,
    private val gold: Int,
    private val top: Int,
    private val contentOnRight: Boolean,
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy }
    private val grain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(grainTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = gold
    }
    private val panel = Path()
    private val ornaments = Path()
    private val box = RectF()

    override fun onBoundsChange(b: Rect) {
        val inset = MARGIN_DP * density
        box.set(b.left + inset, b.top + top + inset, b.right - inset, b.bottom - inset)
        val c = Shapes.MEDIUM * density
        panel.rewind()
        panel.moveTo(box.left + c, box.top)
        panel.lineTo(box.right - c, box.top)
        panel.lineTo(box.right, box.top + c)
        panel.lineTo(box.right, box.bottom - c)
        panel.lineTo(box.right - c, box.bottom)
        panel.lineTo(box.left + c, box.bottom)
        panel.lineTo(box.left, box.bottom - c)
        panel.lineTo(box.left, box.top + c)
        panel.close()
        // The arches: a short line with a small half circle in its middle.
        ornaments.rewind()
        val half = 18 * density
        val r = 5 * density
        val cx = box.centerX()
        for ((y, up) in listOf(box.top + ORNAMENT_DP * density to true, box.bottom - ORNAMENT_DP * density to false)) {
            ornaments.moveTo(cx - half, y)
            ornaments.lineTo(cx - r, y)
            ornaments.arcTo(RectF(cx - r, y - r, cx + r, y + r), 180f, if (up) 180f else -180f)
            ornaments.lineTo(cx + half, y)
        }
    }

    override fun draw(canvas: Canvas) {
        canvas.drawPath(panel, fill)
        canvas.drawPath(panel, grain)
        // The double line on the side facing the content, between the cut corners.
        val c = Shapes.MEDIUM * density
        val edge = if (contentOnRight) box.right else box.left
        val step = if (contentOnRight) -1 else 1
        line.alpha = 0xD9
        val x1 = edge + step * 3 * density
        canvas.drawLine(x1, box.top + c, x1, box.bottom - c, line)
        line.alpha = 0x66
        val x2 = edge + step * 5.5f * density
        canvas.drawLine(x2, box.top + c, x2, box.bottom - c, line)
        line.alpha = 0xD9
        canvas.drawPath(ornaments, line)
    }

    /** A small tile of faint light specks, repeated over the navy like the grain of cloth. */
    private fun grainTile(): Bitmap {
        val size = 96
        val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val random = Random(7)
        for (y in 0 until size) for (x in 0 until size) {
            val a = random.nextInt(0, 14)
            tile.setPixel(x, y, (a shl 24) or 0xFFFFFF)
        }
        return tile
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** The panel's distance from the rail's edges. */
        const val MARGIN_DP = 6
        /** The arch ornaments' distance from the panel's top and bottom. */
        const val ORNAMENT_DP = 34
    }
}
