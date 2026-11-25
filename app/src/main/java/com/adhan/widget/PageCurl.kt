package com.adhan.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * A paper page turning over, drawn over the Mushaf's pager while it turns (the user, 2026-11-25:
 * like a printed book, not a slide). It draws from two pictures taken of the pages, the earlier
 * spread ([early]) and the later one ([late]), laid out right to left as in the mushaf:
 *
 * - the leaf is the earlier spread's left page (with one page on screen, that page), hinged at
 *   the spine on its right;
 * - its outer edge is lifted and carried over the spine; the fold is a straight line up and down
 *   at [fold], half way between the left edge and where the edge is now;
 * - left of the fold the later spread shows (its left page uncovered); between the fold and the
 *   spine the leaf still lies flat; over it, from the fold, lies the leaf's back — the later
 *   spread's right page, as it is in a real book — or, with one page, the back of the paper;
 * - shadows run along the fold.
 *
 * [fold] goes from [left] (nothing turned: the earlier spread) to [spine] (all turned: the later).
 * Coordinates are this view's own, the pictures drawn with their left edge at [left] and top at [top].
 */
class PageCurlOverlay(ctx: Context) : View(ctx) {
    var early: Bitmap? = null
    var late: Bitmap? = null
    var left = 0f
    var top = 0f
    /** The spine's x (the right edge with one page on screen). */
    var spine = 0f
    /** Two pages on screen (the open mushaf) or one. */
    var spread = false
    /** The paper's colour, for the back of a single page. */
    var paper = 0xFFF6F2EA.toInt()

    var fold = 0f
        set(v) {
            field = v.coerceIn(left, spine)
            invalidate()
        }

    private val d = ctx.resources.displayMetrics.density
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    /** The crease's shade, made once from x = 0; drawn with the canvas moved to the fold. */
    private val shade = Paint().apply {
        shader = LinearGradient(0f, 0f, 16 * d, 0f, 0x22000000, 0, Shader.TileMode.CLAMP)
    }
    private val back = Paint()
    private val edgeLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1F000000 }
    private val clip = RectF()
    private val mirror = Matrix()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        // Until the other picture is ready, the one there is, whole (no flash of the page under).
        if (early == null || late == null) {
            (early ?: late)?.let { canvas.drawBitmap(it, left, top, bitmapPaint) }
            return
        }
        val a = early ?: return
        val b = late ?: return
        val w = a.width.toFloat()
        val h = a.height.toFloat()
        val right = left + w
        val f = fold
        // Where the leaf's outer edge is now: the left edge mirrored over the fold.
        val edge = (2 * f - left).coerceAtMost(right)

        // 1. Under everything: the later spread.
        canvas.drawBitmap(b, left, top, bitmapPaint)

        // 2. The earlier spread from the fold on: its right page and the leaf's flat part.
        canvas.save()
        clip.set(f, top, right, top + h)
        canvas.clipRect(clip)
        canvas.drawBitmap(a, left, top, bitmapPaint)
        canvas.restore()

        // 3. The leaf's back, folded over from the fold to its edge.
        if (edge > f) {
            canvas.save()
            clip.set(f, top, edge, top + h)
            canvas.clipRect(clip)
            if (spread) {
                // In a book the back of the left page is the next spread's right page: what lies
                // at x on the screen is that page's 2·(spine − fold) further right.
                canvas.drawBitmap(b, left - 2 * (spine - f), top, bitmapPaint)
            } else {
                // One page: the back of the paper, the page faintly through it (mirrored).
                mirror.reset()
                mirror.setScale(-1f, 1f)
                mirror.postTranslate(2 * f - left, top)
                canvas.drawBitmap(a, mirror, bitmapPaint)
                back.color = paper
                back.alpha = 0xE0
                canvas.drawRect(clip, back)
            }
            // Kept light (the user, 2026-11-25): one soft shade at the crease only.
            canvas.translate(f, 0f)
            canvas.drawRect(0f, top, minOf(edge, f + 16 * d) - f, top + h, shade)
            canvas.restore()
            // A hairline at the leaf's edge, so it reads as paper over the page under it.
            if (edge < right) {
                edgeLine.strokeWidth = d
                canvas.drawLine(edge, top, edge, top + h, edgeLine)
            }
        }
    }

    /** Lets the pictures go (they are large). */
    fun clear() {
        early?.recycle()
        late?.recycle()
        early = null
        late = null
    }
}
