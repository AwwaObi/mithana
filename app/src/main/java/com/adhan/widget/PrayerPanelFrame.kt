package com.adhan.widget

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

/**
 * The frame behind the «شبكة» style of «أوقات اليوم»: one panel with its corners cut at 45°, in
 * the chosen colour's accent (shaded like cast metal), that shows through the thin gaps between the
 * six cards (where four cut corners meet it forms a small diamond), and an eight-point star in each
 * outer corner, in the band between the frame's cut and the corner card's deeper cut.
 *
 * [cut] is the frame's own chamfer and [starAt] the stars' centre from each corner along both
 * edges; [star] their radius; all in px.
 */
class PrayerPanelFrame(
    private val cut: Float,
    private val starAt: Float,
    private val star: Float,
    private val line: Float,
    /** The frame's colour: the chosen card colour's accent, or the app's own accent. */
    base: Int,
) : Drawable() {
    // The frame's shades, all from [base]: lighter at the top, deeper in the middle, a dark line.
    private val light = ColorUtils.blendARGB(base, android.graphics.Color.WHITE, 0.22f)
    private val mid = base
    private val deep = ColorUtils.blendARGB(base, android.graphics.Color.BLACK, 0.16f)
    private val dark = ColorUtils.blendARGB(base, android.graphics.Color.BLACK, 0.4f)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = dark
        strokeWidth = line
    }
    private val starInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = dark
        strokeWidth = line
        strokeJoin = Paint.Join.MITER
    }
    private val starFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = light }
    private val path = Path()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        // Antique gold: lighter at the top, deeper in the middle, warm again at the foot.
        fill.shader = LinearGradient(
            0f, bounds.top.toFloat(), 0f, bounds.bottom.toFloat(),
            intArrayOf(light, mid, deep, mid), floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val l = b.left.toFloat()
        val t = b.top.toFloat()
        val r = b.right.toFloat()
        val bt = b.bottom.toFloat()
        path.reset()
        path.moveTo(l + cut, t); path.lineTo(r - cut, t); path.lineTo(r, t + cut)
        path.lineTo(r, bt - cut); path.lineTo(r - cut, bt); path.lineTo(l + cut, bt)
        path.lineTo(l, bt - cut); path.lineTo(l, t + cut); path.close()
        canvas.drawPath(path, fill)
        // A darker line just inside the edge, as on cast metal.
        val k = line / 2
        path.reset()
        path.moveTo(l + cut, t + k); path.lineTo(r - cut, t + k); path.lineTo(r - k, t + cut)
        path.lineTo(r - k, bt - cut); path.lineTo(r - cut, bt - k); path.lineTo(l + cut, bt - k)
        path.lineTo(l + k, bt - cut); path.lineTo(l + k, t + cut); path.close()
        canvas.drawPath(path, edge)
        for ((x, y) in listOf(l + starAt to t + starAt, r - starAt to t + starAt, l + starAt to bt - starAt, r - starAt to bt - starAt)) {
            starPath(x, y)
            canvas.drawPath(path, starFill)
            canvas.drawPath(path, starInk)
        }
    }

    /** An eight-point star: two squares, one turned 45°, as one outline. */
    private fun starPath(cx: Float, cy: Float) {
        path.reset()
        val outer = star
        val inner = star * 0.62f
        for (p in 0 until 16) {
            val a = Math.toRadians(-90.0 + p * 22.5)
            val rad = if (p % 2 == 0) outer else inner
            val x = cx + (rad * Math.cos(a)).toFloat()
            val y = cy + (rad * Math.sin(a)).toFloat()
            if (p == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    // Fading or tinting reaches the whole frame: its fill, edge line and stars.
    override fun setAlpha(alpha: Int) {
        listOf(fill, edge, starInk, starFill).forEach { it.alpha = alpha }
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        listOf(fill, edge, starInk, starFill).forEach { it.colorFilter = colorFilter }
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
