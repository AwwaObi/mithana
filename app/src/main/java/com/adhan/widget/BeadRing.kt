package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The tasbih's counter: a string of beads, one for each count of the round, round an octagon that
 * holds the words. Counted beads are gold, the last one teal (where the finger is now), and the
 * long bead at the top is where the round starts and ends. They run the way the language reads.
 */
class BeadRing(ctx: Context) : Drawable() {
    private val d = ctx.resources.displayMetrics.density
    private val rtl = L.rtl
    private val counted = ctx.getColor(R.color.primary)
    private val now = ctx.getColor(R.color.zellige)
    private val rest = ctx.getColor(R.color.surface_variant)
    private val edge = ctx.getColor(R.color.outline)
    private val ground = ctx.getColor(R.color.surface)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d
        color = edge
    }
    private val path = Path()

    /** The round's length, and how much of it is counted. */
    private var beads = 33
    private var done = 0

    fun show(beads: Int, done: Int) {
        if (beads == this.beads && done == this.done) return
        this.beads = beads
        this.done = done
        invalidateSelf()
    }

    /** The widest a bead gets, whatever the round: the ring keeps its size when the target changes. */
    private val most = 7.5f * d

    /** The radius of the octagon, which the words stay in, in a ring [size] across: the beads take the same room at any size. */
    fun inside(size: Int): Float = size / 2f - most * 2.3f - 11 * d

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val ring = min(bounds.width(), bounds.height()) / 2f - most * 1.3f
        if (ring <= 0f) return
        // The octagon, flat side up: the plaited line is its edge, the ground ends at that line's outer side.
        val radius = inside(min(bounds.width(), bounds.height()))
        octagon(cx, cy, radius + 2 * d)
        fill.color = ground
        canvas.drawPath(path, fill)
        rim(canvas, cx, cy, radius)

        // The long bead takes the room of two.
        val step = (2 * PI / (beads + 2)).toFloat()
        val r = min(most, ring * step * 0.4f)
        for (i in 0 until beads) {
            val turn = step * (i + 1.5f) * if (rtl) -1 else 1
            val x = cx + ring * sin(turn)
            val y = cy - ring * cos(turn)
            val last = i == done - 1
            fill.color = if (last) now else if (i < done) counted else rest
            canvas.drawCircle(x, y, if (last) r * 1.2f else r, fill)
            if (i >= done) canvas.drawCircle(x, y, r - line.strokeWidth / 2, line)
        }
        fill.color = counted
        val h = most * 1.25f
        val w = min(most * 0.62f, ring * step * 0.7f)
        path.reset()
        path.moveTo(cx, cy - ring - h); path.lineTo(cx + w, cy - ring - h * 0.45f); path.lineTo(cx + w, cy - ring + h * 0.45f)
        path.lineTo(cx, cy - ring + h); path.lineTo(cx - w, cy - ring + h * 0.45f); path.lineTo(cx - w, cy - ring - h * 0.45f)
        path.close()
        canvas.drawPath(path, fill)
    }

    /** The octagon's edge, a plaited line, a small woven star at each of its corners. */
    private fun rim(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        if (radius <= 0f) return
        // In a layer of its own: the art clears what is under each strap.
        val layer = canvas.saveLayer(cx - radius - 10 * d, cy - radius - 10 * d, cx + radius + 10 * d, cy + radius + 10 * d, null)
        ZelligeArt.strap(canvas, ZelligeArt.octagon(cx, cy, radius), counted, 4 * d, 0.9f * d)
        for (k in 0 until 8) {
            val a = PI / 8 + k * PI / 4
            val x = cx + radius * cos(a).toFloat()
            val y = cy + radius * sin(a).toFloat()
            ZelligeArt.clear(canvas, Path().apply { addCircle(x, y, 7.5f * d, Path.Direction.CW) })
            ZelligeArt.wovenStar(canvas, x, y, 4.2f * d, counted, now, 1.7f * d, 0.5f * d)
        }
        canvas.restoreToCount(layer)
    }

    private fun octagon(cx: Float, cy: Float, radius: Float) {
        path.reset()
        for (k in 0 until 8) {
            val a = PI / 8 + k * PI / 4
            val x = cx + radius * sin(a).toFloat()
            val y = cy - radius * cos(a).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha; line.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { fill.colorFilter = filter; line.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
