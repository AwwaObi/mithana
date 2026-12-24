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
 * The navigation rail's panel on wide screens: navy with cut corners and a faint grain, only as
 * tall as its tabs, framed by a thin gold line just inside its edge, with a small arch at its head
 * and another hanging at its foot.
 */
class RailBackground(private val density: Float, navy: Int, gold: Int) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy }
    private val grain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(grainTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = gold
        alpha = 0x99
    }
    private val archFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold }
    private val panel = Path()
    private val frame = Path()
    private val ornaments = Path()

    /** [b] with its four corners cut by [c]. */
    private fun cut(into: Path, b: RectF, c: Float) {
        into.rewind()
        into.moveTo(b.left + c, b.top)
        into.lineTo(b.right - c, b.top)
        into.lineTo(b.right, b.top + c)
        into.lineTo(b.right, b.bottom - c)
        into.lineTo(b.right - c, b.bottom)
        into.lineTo(b.left + c, b.bottom)
        into.lineTo(b.left, b.bottom - c)
        into.lineTo(b.left, b.top + c)
        into.close()
    }

    override fun onBoundsChange(b: Rect) {
        val box = RectF(b)
        val c = Shapes.LARGE * density
        cut(panel, box, c)
        // The same distance from the edge all round, the cut corners too.
        val inset = FRAME_DP * density
        cut(frame, RectF(box).apply { inset(inset, inset) }, c - inset * (2 - Math.sqrt(2.0)).toFloat())
        // The arches (the approved atlas, 2026-12-02): a tapered pointed band with upright ends.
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
        canvas.drawPath(frame, line)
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
        /** The gold line's distance from the panel's edge. */
        private const val FRAME_DP = 3
        /** The arches' width, and their distance from the panel's head and foot. */
        private const val ARCH_DP = 26
        private const val ARCH_INSET_DP = 12
        /** The room the arches take at the head and the foot (the tabs keep clear of it). */
        const val ORNAMENT_DP = ARCH_INSET_DP + 18 + 8

        /** The atlas's arch, in its own 100 x 86 units. */
        private val ARCH = ZelligeArt.svg(
            "M13 76V61C13 42 28 34 41 21Q46.8 15.2 49 10.8Q50 8.8 51 10.8Q53.2 15.2 59 21C72 34 87 42 87 61V76" +
                "Q87 78 85.4 78Q83.8 78 83.8 76V62C83.8 45 68.5 37 55.5 24.2Q52.2 21 50 18Q47.8 21 44.5 24.2" +
                "C31.5 37 16.2 45 16.2 62V76Q16.2 78 14.6 78Q13 78 13 76Z",
        )
    }
}
