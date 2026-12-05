package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * A frame whose drawing fades out to nothing at its top and bottom edges ([fade] tall), so what
 * is behind it (the screen's lattice) shows through — instead of a band painted in the background
 * colour, which would slide over the still lattice as the page scrolls (the user, 2026-12-03).
 * Used for the home day card's slight fade. On a wide screen the card is a panel instead: no
 * fades ([fadeEdges] off) and its four corners cut [cutCorners] deep, also by erasing.
 */
class FadeEdgesFrameLayout @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : FrameLayout(ctx, attrs) {
    private val fade = 10 * resources.displayMetrics.density
    private val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val cutErase = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private var topFade: Shader? = null
    private var bottomFade: Shader? = null
    private val corners = Path()

    /** The top and bottom fades; off for the wide-screen panel. */
    var fadeEdges = true
        set(value) { field = value; invalidate() }

    /** How deep the four corners are cut, in px (0: none). */
    var cutCorners = 0f
        set(value) { field = value; makeCorners(width.toFloat(), height.toFloat()); invalidate() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Made once per size: the card redraws every second for its countdown.
        topFade = LinearGradient(0f, 0f, 0f, fade, 0xFF000000.toInt(), 0, Shader.TileMode.CLAMP)
        bottomFade = LinearGradient(0f, h.toFloat(), 0f, h - fade, 0xFF000000.toInt(), 0, Shader.TileMode.CLAMP)
        makeCorners(w.toFloat(), h.toFloat())
    }

    private fun makeCorners(w: Float, h: Float) {
        corners.rewind()
        val c = cutCorners
        if (c <= 0f || w <= 0f || h <= 0f) return
        corners.moveTo(0f, 0f); corners.lineTo(c, 0f); corners.lineTo(0f, c); corners.close()
        corners.moveTo(w, 0f); corners.lineTo(w - c, 0f); corners.lineTo(w, c); corners.close()
        corners.moveTo(0f, h); corners.lineTo(c, h); corners.lineTo(0f, h - c); corners.close()
        corners.moveTo(w, h); corners.lineTo(w - c, h); corners.lineTo(w, h - c); corners.close()
    }

    /** The corner cut takes the frame's own background too, so it is done around the whole draw. */
    override fun draw(canvas: Canvas) {
        if (cutCorners <= 0f || width <= 0 || height <= 0) return super.draw(canvas)
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.draw(canvas)
        canvas.drawPath(corners, cutErase)
        canvas.restoreToCount(layer)
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || !fadeEdges || h <= 2 * fade) return super.dispatchDraw(canvas)
        val layer = canvas.saveLayer(0f, 0f, w, h, null)
        super.dispatchDraw(canvas)
        erase.shader = topFade
        canvas.drawRect(0f, 0f, w, fade, erase)
        erase.shader = bottomFade
        canvas.drawRect(0f, h - fade, w, h, erase)
        canvas.restoreToCount(layer)
    }
}
