package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

/**
 * A clear layer over the widget preview: a tap finds the part of the widget under the finger
 * (by its view id), outlines it for a moment, and reports it.
 */
class PreviewTapLayer @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    /** The preview's root view, searched on each tap. */
    var target: View? = null
    /** Called with the id of the tapped part (or View.NO_ID for the background). */
    var onPart: ((Int) -> Unit)? = null
    /** Height fraction of the last tap inside the tapped part. */
    var lastFraction = 0.5f

    private val d = resources.displayMetrics.density
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * d
        color = ctx.getColor(R.color.primary)
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (ctx.getColor(R.color.primary) and 0x00FFFFFF) or 0x33000000 }
    private val mark = RectF()
    private var showing = false
    private val hide = Runnable {
        showing = false
        invalidate()
    }

    private val tmp = Rect()
    private val loc = IntArray(2)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) return true
        if (e.actionMasked != MotionEvent.ACTION_UP) return true
        val root = target ?: return true
        val hit = find(root, e.rawX.toInt(), e.rawY.toInt())
        val part = hit ?: root
        // Outline what was picked, in this layer's coordinates.
        if (part.getGlobalVisibleRect(tmp)) {
            getLocationOnScreen(loc)
            mark.set(tmp)
            mark.offset(-loc[0].toFloat(), -loc[1].toFloat())
            mark.inset(-3 * d, -3 * d)
            showing = true
            removeCallbacks(hide)
            postDelayed(hide, 700)
            invalidate()
        }
        // Where in the part the finger was (0 top … 1 bottom), for parts drawn as one picture.
        lastFraction = if (part.getGlobalVisibleRect(tmp) && tmp.height() > 0)
            ((e.rawY - tmp.top) / tmp.height()).coerceIn(0f, 1f) else 0.5f
        performClick()
        onPart?.invoke(hit?.id ?: NO_ID)
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    /** The deepest visible view with an id under the point (screen coordinates). */
    private fun find(v: View, x: Int, y: Int): View? {
        if (v.visibility != VISIBLE || !v.getGlobalVisibleRect(tmp) || !tmp.contains(x, y)) return null
        if (v is ViewGroup) {
            for (i in v.childCount - 1 downTo 0) {
                find(v.getChildAt(i), x, y)?.let { return it }
            }
        }
        return if (v.id != NO_ID) v else null
    }

    override fun onDraw(canvas: Canvas) {
        if (!showing) return
        canvas.drawRoundRect(mark, 10 * d, 10 * d, glow)
        canvas.drawRoundRect(mark, 10 * d, 10 * d, stroke)
    }
}
