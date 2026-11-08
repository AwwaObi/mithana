package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * A slim bar along the mushaf's left edge for jumping between pages: drag the thumb
 * (or touch anywhere on the bar) and a bubble beside it names the page and surah.
 */
class PageScrubber @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    /** Called with the current page index while dragging. */
    var onPage: ((Int) -> Unit)? = null
    /** The bubble's words for a page. */
    var label: (Int) -> String = { QuranData.arabicDigits(it + 1) }

    private val d = resources.displayMetrics.density
    private var page = 0
    private var lastPage = 603
    private var dragging = false
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * d; textAlign = Paint.Align.LEFT }
    private val r = RectF()
    private val thumbH = 44 * d
    private val pad = 6 * d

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

    private fun thumbTop() = pad + (height - 2 * pad - thumbH) * page / lastPage.coerceAtLeast(1)

    override fun onDraw(c: Canvas) {
        val x = 10 * d
        // The track, and the thumb on it.
        r.set(x - 1.5f * d, pad, x + 1.5f * d, height - pad)
        c.drawRoundRect(r, 2 * d, 2 * d, track)
        val top = thumbTop()
        val w = if (dragging) 4 * d else 3 * d
        r.set(x - w, top, x + w, top + thumbH)
        c.drawRoundRect(r, w, w, thumb)
        if (!dragging) return
        // The bubble to the thumb's right: «صفحة ٢٥٠ · آل عمران».
        val s = label(page)
        val tw = text.measureText(s)
        val bx = x + 14 * d
        val cy = (top + thumbH / 2).coerceIn(20 * d, height - 20 * d)
        r.set(bx, cy - 18 * d, bx + tw + 24 * d, cy + 18 * d)
        c.drawRoundRect(r, 18 * d, 18 * d, bubble)
        c.drawText(s, bx + 12 * d, cy - (text.descent() + text.ascent()) / 2, text)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Only the strip by the bar takes the touch; the rest reaches the mushaf below.
                if (lastPage == 0 || height <= 2 * pad + thumbH || e.x > 28 * d) return false
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                move(e.y)
            }
            MotionEvent.ACTION_MOVE -> if (dragging) move(e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                invalidate()
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        return dragging
    }

    override fun performClick(): Boolean = super.performClick()

    private fun move(y: Float) {
        val f = ((y - pad - thumbH / 2) / (height - 2 * pad - thumbH)).coerceIn(0f, 1f)
        val p = Math.round(f * lastPage)
        if (p != page) {
            page = p
            onPage?.invoke(p)
        }
        invalidate()
    }
}
