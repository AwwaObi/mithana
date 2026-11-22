package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat

/**
 * Two handles at the left and right ends of the day's name in the editor's preview («خط مئذنة
 * الثاني»): dragging one widens or narrows the name at its joins, the other end staying where it
 * is. Touches away from the handles pass through to the preview below (tap a part to edit it).
 */
class DayWidthHandles @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val d = resources.displayMetrics.density
    /** The name's box in this view's pixels, or null to show nothing. */
    var box: RectF? = null
        set(value) {
            field = value
            visibility = if (value == null) GONE else VISIBLE
            invalidate()
        }

    /** Called while dragging: the end ([right] or left) and how far the finger has moved since it went down. */
    var onDrag: ((right: Boolean, dx: Float) -> Unit)? = null
    /** Called when a drag starts (to remember where everything was) and when it ends. */
    var onStart: (() -> Unit)? = null
    var onEnd: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(ctx, R.color.zellige) }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
        color = ContextCompat.getColor(ctx, R.color.surface)
    }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
        color = ContextCompat.getColor(ctx, R.color.zellige)
        alpha = 140
        pathEffect = DashPathEffect(floatArrayOf(4 * d, 3 * d), 0f)
    }
    private var dragging: Boolean? = null
    private var downX = 0f

    init {
        contentDescription = t("عرض اسم اليوم: اسحب الطرف الأيمن أو الأيسر")
    }

    override fun onDraw(canvas: Canvas) {
        val b = box ?: return
        canvas.drawRect(b, frame)
        for (x in floatArrayOf(b.left, b.right)) {
            val r = RectF(x - 4 * d, b.centerY() - 15 * d, x + 4 * d, b.centerY() + 15 * d)
            canvas.drawRoundRect(r, 4 * d, 4 * d, fill)
            canvas.drawRoundRect(r, 4 * d, 4 * d, rim)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val b = box ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val reach = 26 * d
                val nearY = e.y in (b.centerY() - b.height() / 2 - reach)..(b.centerY() + b.height() / 2 + reach)
                dragging = when {
                    !nearY -> null
                    kotlin.math.abs(e.x - b.right) <= reach -> true
                    kotlin.math.abs(e.x - b.left) <= reach -> false
                    else -> null
                }
                if (dragging == null) return false
                downX = e.x
                parent?.requestDisallowInterceptTouchEvent(true)
                onStart?.invoke()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val right = dragging ?: return false
                onDrag?.invoke(right, e.x - downX)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging == null) return false
                dragging = null
                parent?.requestDisallowInterceptTouchEvent(false)
                onEnd?.invoke()
                return true
            }
        }
        return dragging != null
    }
}
