package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * The zellige frieze under an inner screen's title (the approved atlas, 2026-12-02): a strap
 * between two hairlines, with woven stars and small octagons along it and a gold-and-teal star in
 * the middle. Drawn in the atlas's units (26 tall), scaled to the view's height.
 */
class ZelligeStripView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private var teal = ctx.getColor(R.color.zellige)
    private var gold = ctx.getColor(R.color.primary)
    private val outline = ctx.getColor(R.color.outline)

    /** The hairline under the frieze; off in the header card, whose own edge ends it. */
    var bottomLine = true
        set(value) { field = value; drawn = null; invalidate() }

    /** The hairline over it; the thin strip inside a page has neither. */
    var topLine = true
        set(value) { field = value; drawn = null; invalidate() }

    /** One colour for the whole frieze, on a card of a colour of its own. */
    fun tint(color: Int) { teal = color; gold = color; drawn = null; invalidate() }

    /** The frieze drawn once for the view's size; the header redraws it on every scroll step. */
    private var drawn: android.graphics.Bitmap? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        drawn = null
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val bmp = drawn ?: android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            .also { paint(Canvas(it)); drawn = it }
        canvas.drawBitmap(bmp, 0f, 0f, null)
    }

    private fun paint(canvas: Canvas) {
        val w = width.toFloat()
        val hgt = height.toFloat()
        if (w <= 0 || hgt <= 0) return
        val s = hgt / 26f
        val cy = hgt / 2
        val layer = canvas.saveLayer(0f, 0f, w, hgt, null)
        // The frieze reaches nearly to the edges (the user, 2026-12-02): the outermost ornaments sit
        // [EDGE] from them, the spacing (about 30 units) stretched so whole ornaments fill the width.
        val half = w / 2 - EDGE * s
        val mid = maxOf(1, Math.round(half / (30 * s)))
        val step = half / mid
        val off = w / 2 - mid * step
        // Everything ends on a whole ornament: the lines run from the outermost one to the other,
        // which caps them, never cut by the view's edges.
        val start = off
        val end = off + 2 * mid * step
        val rim = 6.5f * s
        ZelligeArt.line(canvas, Path().apply {
            if (topLine) { moveTo(start - rim, s); lineTo(end + rim, s) }
            if (bottomLine) { moveTo(start - rim, hgt - s); lineTo(end + rim, hgt - s) }
        }, outline, s)
        ZelligeArt.strap(canvas, Path().apply { moveTo(start, cy); lineTo(end, cy) }, teal, 3 * s, 0.75f * s)
        for (i in 0 until 2 * mid + 1) {
            if (i == mid) continue
            val x = off + i * step
            if (kotlin.math.abs(i - mid) % 2 == 1) {
                ZelligeArt.clear(canvas, ZelligeArt.octagon(x, cy, 4.6f * s))
                ZelligeArt.strap(canvas, ZelligeArt.octagon(x, cy, 4.2f * s), teal, 2 * s, 0.6f * s)
                ZelligeArt.fill(canvas, ZelligeArt.octagon(x, cy, 1.4f * s), gold)
            } else {
                ZelligeArt.wovenStar(canvas, x, cy, 5.4f * s, teal, teal, 2 * s, 0.6f * s)
            }
        }
        val mx = off + mid * step
        ZelligeArt.clear(canvas, Path().apply { addRect(mx - 14 * s, 2 * s, mx + 14 * s, hgt - 2 * s, Path.Direction.CW) })
        ZelligeArt.wovenStar(canvas, mx, cy, 7 * s, gold, teal, 2.3f * s, 0.65f * s)
        ZelligeArt.fill(canvas, ZelligeArt.star8(mx, cy, 3 * s), gold)
        canvas.restoreToCount(layer)
    }
}

/** The frieze sized for under a screen's toolbar, as a row of a vertical LinearLayout. */
fun zelligeStrip(ctx: Context): View = ZelligeStripView(ctx).apply {
    val d = resources.displayMetrics.density
    layoutParams = android.widget.LinearLayout.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT, (STRIP_HEIGHT_DP * d).toInt(),
    ).apply {
        topMargin = (6 * d).toInt()
        marginStart = (16 * d).toInt()
        marginEnd = (16 * d).toInt()
        bottomMargin = (8 * d).toInt()
    }
}

/** The frieze alone, thinner and without its hairlines: parts two sections of a page or a card. */
fun thinStrip(ctx: Context, top: Int = 10, bottom: Int = 10, side: Int = 0): ZelligeStripView = ZelligeStripView(ctx).apply {
    topLine = false
    bottomLine = false
    val d = resources.displayMetrics.density
    layoutParams = android.widget.LinearLayout.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT, (THIN_STRIP_HEIGHT_DP * d).toInt(),
    ).apply { setMargins((side * d).toInt(), (top * d).toInt(), (side * d).toInt(), (bottom * d).toInt()) }
}

/** How far the outermost ornaments stand from the frieze's ends, in its units (26 = its height). */
private const val EDGE = 9f

/** The frieze's height: tall enough for its straps to read as two lines. */
const val STRIP_HEIGHT_DP = 16

/** The thin strip's height: its ornaments stay clear at the size of a small icon. */
private const val THIN_STRIP_HEIGHT_DP = 14
