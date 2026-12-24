package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

/**
 * A clear layer over the widget preview: a tap finds the part of the widget under the finger (by
 * its view id) and reports it. The part being edited stays outlined ([marked]), through every redraw.
 */
class PreviewTapLayer @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    /** The preview's root view, searched on each tap. */
    var target: View? = null
    /** Called with the id of the tapped part (or View.NO_ID for the background). */
    var onPart: ((Int) -> Unit)? = null
    /** Height fraction of the last tap inside the tapped part. */
    var lastFraction = 0.5f
    /** Which of the preview's views are the part being edited; null for none. */
    var marked: ((View) -> Boolean)? = null
        set(value) {
            field = value
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
        color = ctx.getColor(R.color.primary)
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (ctx.getColor(R.color.primary) and 0x00FFFFFF) or 0x2E000000 }
    private val path = Path()
    private val tmp = Rect()
    private val loc = IntArray(2)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_UP) return true
        val root = target ?: return true
        // In the window's coordinates, as getGlobalVisibleRect gives them: the screen's differ in a split screen.
        getLocationInWindow(loc)
        val y = loc[1] + e.y
        val hit = find(root, (loc[0] + e.x).toInt(), y.toInt())
        // Where in the part the finger was (0 top … 1 bottom), for parts drawn as one picture.
        lastFraction = if ((hit ?: root).getGlobalVisibleRect(tmp) && tmp.height() > 0)
            ((y - tmp.top) / tmp.height()).coerceIn(0f, 1f) else 0.5f
        performClick()
        onPart?.invoke(hit?.id ?: NO_ID)
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    /** The deepest visible view with an id under the point (the window's coordinates). */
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
        val chosen = marked ?: return
        val root = target ?: return
        getLocationInWindow(loc)
        outline(root, chosen, canvas)
    }

    private fun outline(v: View, chosen: (View) -> Boolean, canvas: Canvas) {
        if (v.visibility != VISIBLE) return
        if (v.id != NO_ID && v !is ViewGroup && chosen(v) && v.getGlobalVisibleRect(tmp)) {
            val l = tmp.left - loc[0] - 3 * d; val r = tmp.right - loc[0] + 3 * d
            val t = tmp.top - loc[1] - 2 * d; val b = tmp.bottom - loc[1] + 2 * d
            val c = Shapes.SMALL * d
            path.rewind()
            path.moveTo(l + c, t); path.lineTo(r - c, t); path.lineTo(r, t + c); path.lineTo(r, b - c)
            path.lineTo(r - c, b); path.lineTo(l + c, b); path.lineTo(l, b - c); path.lineTo(l, t + c); path.close()
            canvas.drawPath(path, glow)
            canvas.drawPath(path, stroke)
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) outline(v.getChildAt(i), chosen, canvas)
    }
}
