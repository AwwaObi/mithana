package com.adhan.widget

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.core.graphics.PathParser
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The drawing pieces of the app's ornaments, as in the approved atlas (`ornaments-preview.html`,
 * 2026-12-02): straps drawn as two fine lines, and the eight-point star as two squares woven over
 * and under each other like cut zellige.
 *
 * A strap is a wide stroke in its colour with a narrower one cleared out of its middle, so what
 * is behind shows through. Clearing needs its own layer: draw these into a bitmap, or inside
 * [Canvas.saveLayer].
 */
private const val SQRT2F = 1.4142135f

object ZelligeArt {
    // One set of Paints per thread: the screens draw on the UI thread while widgets build their
    // lattice on a background executor, and the Paints are changed before each draw.
    private class Paints {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val clearStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val clearFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    }
    private val paints = object : ThreadLocal<Paints>() {
        override fun initialValue() = Paints()
    }
    private val stroke: Paint get() = paints.get()!!.stroke
    private val clearStroke: Paint get() = paints.get()!!.clearStroke
    private val fill: Paint get() = paints.get()!!.fill
    private val clearFill: Paint get() = paints.get()!!.clearFill

    fun star(cx: Float, cy: Float, n: Int, outer: Float, inner: Float, rot: Double = 0.0): Path = Path().apply {
        for (i in 0 until 2 * n) {
            val a = rot + PI * i / n - PI / 2
            val r = if (i % 2 == 1) inner else outer
            val x = cx + (r * cos(a)).toFloat()
            val y = cy + (r * sin(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** The eight-point star outline, points [r] from the centre. */
    fun star8(cx: Float, cy: Float, r: Float) = star(cx, cy, 8, r, r * 0.7654f, PI / 8)

    fun octagon(cx: Float, cy: Float, r: Float): Path = Path().apply {
        for (i in 0 until 8) {
            val a = PI / 8 + i * PI / 4
            val x = cx + (r * cos(a)).toFloat()
            val y = cy + (r * sin(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    private fun square(cx: Float, cy: Float, h: Float) = Path().apply { addRect(cx - h, cy - h, cx + h, cy + h, Path.Direction.CW) }

    private fun diamond(cx: Float, cy: Float, h: Float): Path {
        val s = h * SQRT2F
        return Path().apply { moveTo(cx, cy - s); lineTo(cx + s, cy); lineTo(cx, cy + s); lineTo(cx - s, cy); close() }
    }

    /** An SVG path (`d`) from the atlas, in its own units. */
    fun svg(d: String): Path = PathParser.createPathFromPathData(d)

    /** A strap [w] wide along [path] whose two edge lines are [lw] wide, in [color]. */
    fun strap(c: Canvas, path: Path, color: Int, w: Float, lw: Float, alpha: Int = 255) {
        stroke.color = color
        stroke.alpha = alpha * android.graphics.Color.alpha(color) / 255
        stroke.strokeWidth = w
        c.drawPath(path, stroke)
        clearStroke.strokeWidth = (w - 2 * lw).coerceAtLeast(0f)
        c.drawPath(path, clearStroke)
    }

    fun fill(c: Canvas, path: Path, color: Int) {
        fill.color = color
        c.drawPath(path, fill)
    }

    fun line(c: Canvas, path: Path, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        c.drawPath(path, stroke)
    }

    fun clear(c: Canvas, path: Path) = c.drawPath(path, clearFill)

    /**
     * The woven star: square [a] and diamond [b] (each [h] from the centre to a side), each passing
     * over the other at alternate crossings. Clears what is under it first.
     */
    fun wovenStar(c: Canvas, cx: Float, cy: Float, h: Float, a: Int, b: Int, w: Float, lw: Float) {
        clear(c, star8(cx, cy, h * SQRT2F + w / 2))
        val sq = square(cx, cy, h)
        strap(c, sq, a, w, lw)
        strap(c, diamond(cx, cy, h), b, w, lw)
        // Where the square passes over: four of the eight crossings.
        val k = h * (SQRT2F - 1)
        val over = Path()
        for ((x, y) in listOf(k to -h, h to k, -k to h, -h to -k)) over.addCircle(cx + x, cy + y, w * 1.25f, Path.Direction.CW)
        c.save()
        c.clipPath(over)
        strap(c, sq, a, w, lw)
        c.restore()
    }
}
