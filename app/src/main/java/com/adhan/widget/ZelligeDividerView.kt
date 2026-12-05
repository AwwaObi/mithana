package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * The line and eight-point star between the home cards (the approved atlas, 2026-12-02): a double
 * hairline to each side ending in a small octagon, a gold bead by the star, and the woven star
 * with a gold heart in the middle. Drawn in the atlas's units (28 tall), scaled to the view.
 */
class ZelligeDividerView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val teal = ctx.getColor(R.color.zellige)
    private val gold = ctx.getColor(R.color.primary)
    private val outline = ctx.getColor(R.color.outline)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val hgt = height.toFloat()
        if (w <= 0 || hgt <= 0) return
        val s = hgt / 28f
        val cx = w / 2
        val cy = hgt / 2
        val layer = canvas.saveLayer(0f, 0f, w, hgt, null)
        for (dir in intArrayOf(1, -1)) {
            val x0 = cx + dir * 18 * s
            val x1 = if (dir > 0) w - 14 * s else 14 * s
            ZelligeArt.line(canvas, Path().apply {
                moveTo(x0, cy - 1.6f * s); lineTo(x1, cy - 1.6f * s)
                moveTo(x0, cy + 1.6f * s); lineTo(x1, cy + 1.6f * s)
            }, outline, s)
            val end = ZelligeArt.octagon(x1, cy, 3.2f * s)
            ZelligeArt.clear(canvas, end)
            ZelligeArt.line(canvas, end, teal, s)
            ZelligeArt.fill(canvas, ZelligeArt.octagon(cx + dir * 15 * s, cy, 1.6f * s), gold)
        }
        ZelligeArt.wovenStar(canvas, cx, cy, 7.2f * s, teal, teal, 2.4f * s, 0.7f * s)
        ZelligeArt.fill(canvas, ZelligeArt.star8(cx, cy, 3.4f * s), gold)
        canvas.restoreToCount(layer)
    }

    /** How far the star reaches from its centre, in px. */
    val starRadius: Float get() = (7.2f * 1.4142f + 1.2f) * height / 28f
}

/**
 * A top edge with a notch the divider's star sits in (the user, 2026-12-02: the star must not
 * stand inside the card under it): a flat floor [depth] deep, its sides cut at 45° like the cards'
 * corners. [centre] is where on the edge the star stands; [halfFloor] half the floor's width.
 */
class StarNotchEdge(private val centre: Float, private val halfFloor: Float, private val depth: Float) :
    com.google.android.material.shape.EdgeTreatment() {
    override fun getEdgePath(length: Float, center: Float, interpolation: Float, shapePath: com.google.android.material.shape.ShapePath) {
        val d = depth * interpolation
        val w = halfFloor * interpolation
        val x = centre.coerceIn(w + d, length - w - d)
        shapePath.lineTo(x - w - d, 0f)
        shapePath.lineTo(x - w, d)
        shapePath.lineTo(x + w, d)
        shapePath.lineTo(x + w + d, 0f)
        shapePath.lineTo(length, 0f)
    }
}
