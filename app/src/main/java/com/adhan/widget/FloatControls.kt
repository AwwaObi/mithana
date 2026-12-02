package com.adhan.widget

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.google.android.material.button.MaterialButton
import kotlin.math.hypot

/**
 * What every floating element in the app shares: a grip that sizes it (kept per element), a
 * button that closes it, and a small «إرجاع» button that brings a closed one back.
 */
object FloatControls {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    fun size(ctx: Context, key: String): Float = sp(ctx).getFloat("float_size_$key", 1f)
    fun setSize(ctx: Context, key: String, v: Float) = sp(ctx).edit().putFloat("float_size_$key", v).apply()
    fun closed(ctx: Context, key: String): Boolean = sp(ctx).getBoolean("float_closed_$key", false)
    fun setClosed(ctx: Context, key: String, v: Boolean) = sp(ctx).edit().putBoolean("float_closed_$key", v).apply()

    /**
     * The element's own colour turned high-contrast: the same hue, very dark on a light colour
     * and very light on a dark one. Used for the corner handles.
     */
    fun contrastOf(base: Int): Int {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(base or 0xFF000000.toInt(), hsl)
        val light = androidx.core.graphics.ColorUtils.calculateLuminance(base or 0xFF000000.toInt()) > 0.4
        hsl[1] = hsl[1].coerceAtMost(0.6f)
        hsl[2] = if (light) 0.2f else 0.86f
        return androidx.core.graphics.ColorUtils.HSLToColor(hsl)
    }

    /**
     * Four small corner handles drawn round the element (no line between them), each following
     * a cut corner. Dragging a corner sizes the element: [anchor] gives, for the corner held
     * (0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left, physical), the point that stays
     * put as a fraction of the element (x, y). The size never lets the element pass [bounds]
     * (screen coordinates). [live] shows the size with that anchor; [done] keeps it.
     * Touches away from the corners pass through to what is under this view.
     * [cut] is the depth of the element's corner and [round] its shape (rounded or chamfered),
     * so the handles follow the element's own corners.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun corners(ctx: Context, target: () -> View, start: () -> Float, min: Float, max: Float,
                inset: Float, cut: () -> Float, color: () -> Int, base: () -> Int,
                anchor: (Int) -> Pair<Float, Float>, bounds: () -> android.graphics.Rect,
                live: (Float, Float, Float) -> Unit, done: (Float) -> Unit,
                round: () -> Boolean = { false }, zone: Float = 30 * ctx.resources.displayMetrics.density,
                only: Set<Int> = setOf(0, 1, 2, 3)): View {
        val d = ctx.resources.displayMetrics.density
        return object : View(ctx) {
            private val p = handlePaint()
            private val path = android.graphics.Path()
            private var held = -1
            private var ax = 0f
            private var ay = 0f
            private var d0 = 1f
            private var s0 = 1f
            private var top = 1f
            private var now = 1f
            private var fx = 0f
            private var fy = 0f

            init {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }

            // Laid over the element at its size, never setting it: on its own a view that fills its
            // parent claims all the height offered, and the panel grew to the whole page.
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(
                if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(widthMeasureSpec) else 0,
                if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec) else 0,
            )

            // The handles sit near the screen's sides: there the drag sizes the element instead of
            // being taken as the system's back gesture (Android 10+).
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                if (android.os.Build.VERSION.SDK_INT < 29) return
                val z = (zone + inset).toInt()
                val w = r - l
                val h = b - t
                systemGestureExclusionRects = only.map { c ->
                    when (c) {
                        0 -> android.graphics.Rect(0, 0, z, z)
                        1 -> android.graphics.Rect(w - z, 0, w, z)
                        2 -> android.graphics.Rect(w - z, h - z, w, h)
                        else -> android.graphics.Rect(0, h - z, z, h)
                    }
                }
            }

            override fun onDraw(c: Canvas) {
                val k = cut().coerceAtLeast(0f).coerceAtMost(minOf(width, height) / 2f - inset)
                val arm = maxOf(9f * d, k + 5f * d)
                for (i in only) {
                    cornerPath(path, i, inset, inset, width - inset, height - inset, k, arm, round())
                    drawHandle(c, p, path, if (i == held) 4.5f * d else 3f * d, d, color(), base())
                }
            }

            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        // A finger-sized zone round each corner; elsewhere the touch goes on.
                        val left = e.x < zone + inset
                        val right = e.x > width - zone - inset
                        val up = e.y < zone + inset
                        val down = e.y > height - zone - inset
                        held = when {
                            up && left -> 0
                            up && right -> 1
                            down && right -> 2
                            down && left -> 3
                            else -> -1
                        }
                        if (held !in only) { held = -1; return false }
                        parent?.requestDisallowInterceptTouchEvent(true)
                        val t = target()
                        val at = IntArray(2).also { t.getLocationOnScreen(it) }
                        val vw = t.width * t.scaleX
                        val vh = t.height * t.scaleY
                        anchor(held).let { fx = it.first; fy = it.second }
                        ax = at[0] + vw * fx
                        ay = at[1] + vh * fy
                        d0 = hypot(e.rawX - ax, e.rawY - ay).coerceAtLeast(1f)
                        s0 = start()
                        now = s0
                        // The biggest size that still fits, growing away from the anchor.
                        val box = bounds()
                        var limit = max
                        fun fit(avail: Float, part: Float) {
                            if (part > 1f) limit = minOf(limit, s0 * avail / part)
                        }
                        fit(ax - box.left, vw * fx)
                        fit(box.right - ax, vw * (1 - fx))
                        fit(ay - box.top, vh * fy)
                        fit(box.bottom - ay, vh * (1 - fy))
                        top = limit.coerceAtLeast(min)
                        invalidate()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> if (held >= 0) {
                        now = (s0 * hypot(e.rawX - ax, e.rawY - ay) / d0).coerceAtMost(top).coerceAtLeast(min)
                        live(now, fx, fy)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (held >= 0) {
                        held = -1
                        invalidate()
                        done(now)
                    }
                }
                return true
            }
        }
    }

    private fun handlePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /**
     * One corner handle (0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left) of the box
     * [l],[t],[r],[b]: two short arms joined by the corner itself, [k] deep, rounded or cut.
     */
    private fun cornerPath(path: android.graphics.Path, c: Int, l: Float, t: Float, r: Float, b: Float,
                           k: Float, arm: Float, round: Boolean) {
        path.reset()
        val o = android.graphics.RectF()
        when (c) {
            0 -> {
                path.moveTo(l, t + arm); path.lineTo(l, t + k)
                if (round && k > 0f) { o.set(l, t, l + 2 * k, t + 2 * k); path.arcTo(o, 180f, 90f) } else path.lineTo(l + k, t)
                path.lineTo(l + arm, t)
            }
            1 -> {
                path.moveTo(r - arm, t); path.lineTo(r - k, t)
                if (round && k > 0f) { o.set(r - 2 * k, t, r, t + 2 * k); path.arcTo(o, 270f, 90f) } else path.lineTo(r, t + k)
                path.lineTo(r, t + arm)
            }
            2 -> {
                path.moveTo(r, b - arm); path.lineTo(r, b - k)
                if (round && k > 0f) { o.set(r - 2 * k, b - 2 * k, r, b); path.arcTo(o, 0f, 90f) } else path.lineTo(r - k, b)
                path.lineTo(r - arm, b)
            }
            else -> {
                path.moveTo(l + arm, b); path.lineTo(l + k, b)
                if (round && k > 0f) { o.set(l, b - 2 * k, l + 2 * k, b); path.arcTo(o, 90f, 90f) } else path.lineTo(l, b - k)
                path.lineTo(l, b - arm)
            }
        }
    }

    private fun drawHandle(c: Canvas, p: Paint, path: android.graphics.Path, w: Float, d: Float, color: Int, base: Int) {
        // A thin edge in the element's own colour, so the handle reads on any backdrop.
        p.color = androidx.core.graphics.ColorUtils.setAlphaComponent(base, 200)
        p.strokeWidth = w + 2f * d
        c.drawPath(path, p)
        p.color = color
        p.strokeWidth = w
        c.drawPath(path, p)
    }


    /** A light round backing, so the small controls read on any colour under them. */
    private fun chip(ctx: Context) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.OVAL
        setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ctx.getColor(R.color.surface), 230))
        setStroke((ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1), ctx.getColor(R.color.outline))
    }

    /** A small round close button. */
    fun closeButton(ctx: Context, icon: Int = R.drawable.ic_close, bare: Boolean = false, onClose: () -> Unit): View = ImageView(ctx).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(ctx.getColor(R.color.on_surface_variant))
        val pad = (5 * ctx.resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        // [bare]: the icon alone, with only the press highlight (the widget editor's float).
        background = if (bare) ctx.getDrawable(R.drawable.row_ripple) else chip(ctx)
        contentDescription = if (icon == R.drawable.ic_close) t("إغلاق") else t("إخفاء")
        setOnClickListener { onClose() }
    }

    /**
     * The two buttons side by side, as on a desktop window: «—» tucks the element away and leaves
     * «إرجاع» to bring it back; «×» closes it with nothing left behind.
     */
    fun windowButtons(ctx: Context, size: Int, bare: Boolean = false, onMinimize: () -> Unit, onClose: () -> Unit): View =
        android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            layoutDirection = L.direction
            val gap = (4 * ctx.resources.displayMetrics.density).toInt()
            addView(closeButton(ctx, R.drawable.ic_minimize, bare, onMinimize), android.widget.LinearLayout.LayoutParams(size, size))
            addView(closeButton(ctx, R.drawable.ic_close, bare, onClose),
                android.widget.LinearLayout.LayoutParams(size, size).apply { marginStart = gap })
        }

    /** The «إرجاع» button, added to [parent] at [gravity] and hidden at first. */
    fun restoreButton(parent: ViewGroup, gravity: Int, margin: Int, onRestore: () -> Unit): View {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        val b = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonStyle).apply {
            text = t("إرجاع")
            setIconResource(R.drawable.ic_restore)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconSize = (18 * d).toInt()
            minHeight = (40 * d).toInt()
            minimumHeight = (40 * d).toInt()
            insetTop = 0
            insetBottom = 0
            elevation = 6 * d
            visibility = View.GONE
            setOnClickListener { onRestore() }
        }
        val lp = when (parent) {
            is FrameLayout -> FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity)
            is androidx.coordinatorlayout.widget.CoordinatorLayout ->
                androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { this.gravity = gravity }
            else -> ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        (lp as? ViewGroup.MarginLayoutParams)?.setMargins(margin, margin, margin, margin)
        parent.addView(b, lp)
        return b
    }

}
