package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * A slim bar for jumping between pages: along the mushaf's left edge while scrolling, or
 * [horizontal] along the bottom in page mode. Drag the thumb (or touch anywhere on the bar)
 * and a bubble beside it names the page and surah.
 */
class PageScrubber @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    /** Called with the current page index while dragging. */
    var onPage: ((Int) -> Unit)? = null
    /** Called when the bar is let go, on the last page [onPage] gave. */
    var onRelease: (() -> Unit)? = null
    /** The bubble's words for a page. */
    var label: (Int) -> String = { QuranData.arabicDigits(it + 1) }

    /** Along the bottom (page mode) rather than down the left edge. */
    var horizontal = false
        set(v) { field = v; invalidate() }
    /** Horizontal only: the first page at the right, as pages turn right to left. */
    var rtl = true
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private var page = 0
    private var lastPage = 603
    var dragging = false
        private set
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * d; textAlign = Paint.Align.LEFT }
    private val r = RectF()
    private val path = android.graphics.Path()
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val thumbH = 44 * d
    private val pad = 6 * d

    init { arrow.strokeWidth = 2.2f * d }

    init {
        setColors(context.getColor(R.color.primary), context.getColor(R.color.on_surface))
        contentDescription = t("التنقل السريع بين الصفحات")
    }

    fun setColors(accent: Int, onSurface: Int) {
        thumb.color = accent
        track.color = (onSurface and 0x00FFFFFF) or 0x33000000
        bubble.color = accent
        text.color = if (androidx.core.graphics.ColorUtils.calculateLuminance(accent) > 0.5) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
        invalidate()
    }

    fun setPageCount(count: Int) {
        lastPage = (count - 1).coerceAtLeast(0)
        page = page.coerceAtMost(lastPage)
        invalidate()
    }

    /** The page on screen, from the reader. */
    fun setPage(p: Int) {
        if (dragging || p == page) return
        page = p.coerceIn(0, lastPage)
        invalidate()
    }

    /** Vertical: tucked into the edge, only its tab showing (tap the tab to bring it out again). */
    var tucked = false
        set(v) { field = v; invalidate() }
    /** Called when the tab tucks the bar in (true) or brings it out (false). */
    var onTuck: ((Boolean) -> Unit)? = null
    private val tabW = 24 * d
    private val tabH = 34 * d
    /** Tucked in, the tab is only as wide as the text's margin: it never covers an ayah or a surah's title. */
    private val tuckedW = MARGIN_DP * d
    private var tabDown = false
    /** What is seen of it: down the edge, the rest of the view is only the room of the page bubble. */
    val barWidth get() = if (horizontal) width.toFloat() else tabW
    /**
     * Vertical: the tab sits at the top, always on screen (the bar's lower end can be under the
     * bottom navigation while the reader's controls are open); the thumb runs below it.
     */
    private val runTop get() = tabH + 8 * d
    private fun run() = height - pad - runTop - thumbH

    private fun thumbTop() = runTop + run() * page / lastPage.coerceAtLeast(1)

    private fun inTab(e: MotionEvent) = e.x <= tabW + 8 * d && e.y <= tabH + 8 * d

    private val cutPath = android.graphics.Path()

    /** [r] with the app's cut corners, [cut] deep (never a rounded rectangle or a pill). */
    private fun cutRect(c: Canvas, cut: Float, paint: Paint) {
        val k = minOf(cut, r.width() / 2, r.height() / 2)
        cutPath.reset()
        cutPath.moveTo(r.left + k, r.top); cutPath.lineTo(r.right - k, r.top); cutPath.lineTo(r.right, r.top + k)
        cutPath.lineTo(r.right, r.bottom - k); cutPath.lineTo(r.right - k, r.bottom); cutPath.lineTo(r.left + k, r.bottom)
        cutPath.lineTo(r.left, r.bottom - k); cutPath.lineTo(r.left, r.top + k); cutPath.close()
        c.drawPath(cutPath, paint)
    }

    private fun drawTab(c: Canvas) {
        // See-through, so the text behind it still shows. It takes a touch as wide as ever ([inTab]).
        val w = if (tucked) tuckedW else tabW
        r.set(0f, 0f, w, tabH)
        thumb.alpha = 90
        cutRect(c, minOf(Shapes.SMALL * d, w / 3), thumb)
        thumb.alpha = 255
        arrow.color = thumb.color
        arrow.alpha = 230
        // «›» brings it out; «‹» tucks it in.
        val cx = w / 2
        val cy = tabH / 2
        val dir = if (tucked) 1 else -1
        val reach = if (tucked) 1.5f * d else 3 * d
        path.reset()
        path.moveTo(cx - dir * reach, cy - 2 * reach)
        path.lineTo(cx + dir * reach, cy)
        path.lineTo(cx - dir * reach, cy + 2 * reach)
        c.drawPath(path, arrow)
        arrow.alpha = 255
    }

    /** Horizontal: the thumb is a pill carrying the page number, on the row between the arrows. */
    private val pillW get() = (if (compact) 36 else 52) * d
    private val pillH get() = (if (compact) 14 else 26) * d
    /** Horizontal: half as tall (a wide screen's reader, the user 2026-11-25). */
    var compact = false
        set(v) {
            field = v
            pillText.textSize = (if (v) 10 else 13) * d
            invalidate()
        }
    /** Horizontal: the track's height above the view's bottom (the middle of the arrows' row). */
    var trackFromBottom = 32 * d
        set(v) { field = v; invalidate() }
    /** Horizontal: the thumb's own words, the page number. */
    var short: (Int) -> String = { QuranData.arabicDigits(it + 1) }
    private val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * d; textAlign = Paint.Align.CENTER }
    private val pillPath = android.graphics.Path()

    private fun thumbLeft(): Float {
        val f = page.toFloat() / lastPage.coerceAtLeast(1)
        return pad + (width - 2 * pad - pillW) * if (rtl) 1 - f else f
    }

    private fun drawHorizontal(c: Canvas) {
        val y = height - trackFromBottom
        r.set(pad, y - 1.5f * d, width - pad, y + 1.5f * d)
        c.drawRect(r, track)
        val left = thumbLeft()
        val grow = if (dragging) 2 * d else 0f
        r.set(left - grow, y - pillH / 2 - grow, left + pillW + grow, y + pillH / 2 + grow)
        // The app's small cut, not a pill.
        val cut = minOf(Shapes.SMALL * d, r.height() / 2)
        pillPath.reset()
        pillPath.moveTo(r.left + cut, r.top); pillPath.lineTo(r.right - cut, r.top); pillPath.lineTo(r.right, r.top + cut)
        pillPath.lineTo(r.right, r.bottom - cut); pillPath.lineTo(r.right - cut, r.bottom); pillPath.lineTo(r.left + cut, r.bottom)
        pillPath.lineTo(r.left, r.bottom - cut); pillPath.lineTo(r.left, r.top + cut); pillPath.close()
        c.drawPath(pillPath, thumb)
        pillText.color = text.color
        c.drawText(short(page), left + pillW / 2, y - (pillText.descent() + pillText.ascent()) / 2, pillText)
        if (!dragging) return
        // The bubble above the thumb names the surah too.
        val s = label(page)
        val tw = text.measureText(s)
        val bw = tw + 24 * d
        val bx = (left + pillW / 2 - bw / 2).coerceIn(pad, (width - pad - bw).coerceAtLeast(pad))
        val cy = y - 40 * d
        r.set(bx, cy - 18 * d, bx + bw, cy + 18 * d)
        cutRect(c, Shapes.MEDIUM * d, bubble)
        c.drawText(s, bx + 12 * d, cy - (text.descent() + text.ascent()) / 2, text)
    }

    override fun onDraw(c: Canvas) {
        if (horizontal) return drawHorizontal(c)
        drawTab(c)
        if (tucked) return
        val x = 13 * d
        // The track, and the thumb on it.
        r.set(x - 1.5f * d, runTop, x + 1.5f * d, runTop + run() + thumbH)
        c.drawRect(r, track)
        val top = thumbTop()
        // A handle with a clear arrow up and a clear arrow down.
        val w = if (dragging) 11 * d else 10 * d
        r.set(x - w, top, x + w, top + thumbH)
        cutRect(c, Shapes.SMALL * d, thumb)
        arrow.color = text.color
        val mid = top + thumbH / 2
        fun chevron(tipY: Float, baseY: Float) {
            path.reset()
            path.moveTo(x - 5 * d, baseY)
            path.lineTo(x, tipY)
            path.lineTo(x + 5 * d, baseY)
            c.drawPath(path, arrow)
        }
        chevron(mid - 13 * d, mid - 7 * d)
        chevron(mid + 13 * d, mid + 7 * d)
        if (!dragging) return
        // The bubble to the thumb's right: «صفحة ٢٥٠ · آل عمران».
        val s = label(page)
        val tw = text.measureText(s)
        val bx = x + 18 * d
        val cy = (top + thumbH / 2).coerceIn(20 * d, height - 20 * d)
        r.set(bx, cy - 18 * d, bx + tw + 24 * d, cy + 18 * d)
        cutRect(c, Shapes.MEDIUM * d, bubble)
        c.drawText(s, bx + 12 * d, cy - (text.descent() + text.ascent()) / 2, text)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Only the strip by the bar takes the touch; the rest reaches the mushaf below.
                if (!horizontal && inTab(e)) {
                    tabDown = true
                    return true
                }
                if (!horizontal && tucked) return false
                if (horizontal) {
                    if (lastPage == 0 || width <= 2 * pad + pillW || e.y < height - trackFromBottom - 26 * d) return false
                } else if (lastPage == 0 || run() <= 0 || e.x > 28 * d) return false
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                move(e)
            }
            MotionEvent.ACTION_MOVE -> if (dragging) move(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (tabDown) {
                    tabDown = false
                    if (e.actionMasked == MotionEvent.ACTION_UP && inTab(e)) {
                        tucked = !tucked
                        onTuck?.invoke(tucked)
                        performClick()
                    }
                    return true
                }
                dragging = false
                invalidate()
                onRelease?.invoke()
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        return dragging || tabDown
    }

    override fun performClick(): Boolean = super.performClick()

    private fun move(e: MotionEvent) {
        val f = if (horizontal) {
            val along = ((e.x - pad - pillW / 2) / (width - 2 * pad - pillW)).coerceIn(0f, 1f)
            if (rtl) 1 - along else along
        } else ((e.y - runTop - thumbH / 2) / run()).coerceIn(0f, 1f)
        val p = Math.round(f * lastPage)
        if (p != page) {
            page = p
            onPage?.invoke(p)
        }
        invalidate()
    }

    companion object {
        /** The scrolling text's margin at the screen's edge, while the bar isn't beside it. */
        const val MARGIN_DP = 8
    }
}
