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
    private val archFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold }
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
        // The arches (the approved atlas, 2026-12-02): a tapered pointed band with upright ends,
        // rising near the top and hanging near the bottom.
        ornaments.rewind()
        val k = ARCH_DP * density / 100f
        val cx = box.centerX()
        val m = android.graphics.Matrix()
        m.setScale(k, k)
        m.postTranslate(cx - 50 * k, box.top + ARCH_INSET_DP * density - 8 * k)
        ornaments.addPath(ARCH, m)
        m.setScale(k, -k)
        m.postTranslate(cx - 50 * k, box.bottom - ARCH_INSET_DP * density + 8 * k)
        ornaments.addPath(ARCH, m)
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
        canvas.drawPath(ornaments, archFill)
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
        /** The arches' width, and their distance from the panel's top and bottom. */
        const val ARCH_DP = 40
        const val ARCH_INSET_DP = 12
        /** Where the arches end, from the panel's top and bottom (the tabs keep clear of it). */
        const val ORNAMENT_DP = ARCH_INSET_DP + 28

        /** The atlas's arch, in its own 100 x 86 units. */
        private val ARCH = ZelligeArt.svg(
            "M13 76V61C13 42 28 34 41 21Q46.8 15.2 49 10.8Q50 8.8 51 10.8Q53.2 15.2 59 21C72 34 87 42 87 61V76" +
                "Q87 78 85.4 78Q83.8 78 83.8 76V62C83.8 45 68.5 37 55.5 24.2Q52.2 21 50 18Q47.8 21 44.5 24.2" +
                "C31.5 37 16.2 45 16.2 62V76Q16.2 78 14.6 78Q13 78 13 76Z",
        )
    }
}
