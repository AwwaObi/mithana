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
     */
    @SuppressLint("ClickableViewAccessibility")
    fun corners(ctx: Context, target: () -> View, start: () -> Float, min: Float, max: Float,
                inset: Float, cut: Float, color: () -> Int, base: () -> Int,
                anchor: (Int) -> Pair<Float, Float>, bounds: () -> android.graphics.Rect,
                live: (Float, Float, Float) -> Unit, done: (Float) -> Unit): View {
        val d = ctx.resources.displayMetrics.density
        return object : View(ctx) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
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

            private fun corner(c: Int, cut: Float, arm: Float) {
                val l = inset
                val tp = inset
                val r = width - inset
                val b = height - inset
                path.reset()
                when (c) {
                    0 -> { path.moveTo(l, tp + arm); path.lineTo(l, tp + cut); path.lineTo(l + cut, tp); path.lineTo(l + arm, tp) }
                    1 -> { path.moveTo(r - arm, tp); path.lineTo(r - cut, tp); path.lineTo(r, tp + cut); path.lineTo(r, tp + arm) }
                    2 -> { path.moveTo(r, b - arm); path.lineTo(r, b - cut); path.lineTo(r - cut, b); path.lineTo(r - arm, b) }
                    else -> { path.moveTo(l + arm, b); path.lineTo(l + cut, b); path.lineTo(l, b - cut); path.lineTo(l, b - arm) }
                }
            }

            override fun onDraw(c: Canvas) {
                val arm = maxOf(9f * d, cut + 5f * d)
                for (i in 0..3) {
                    corner(i, cut, arm)
                    val w = if (i == held) 4.5f * d else 3f * d
                    // A thin edge in the element's own colour, so the handle reads on any backdrop.
                    p.color = androidx.core.graphics.ColorUtils.setAlphaComponent(base(), 200)
                    p.strokeWidth = w + 2f * d
                    c.drawPath(path, p)
                    p.color = color()
                    p.strokeWidth = w
                    c.drawPath(path, p)
                }
            }

            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        // A finger-sized zone round each corner; elsewhere the touch goes on.
                        val zone = 30 * d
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
                        if (held < 0) return false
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

    /** A light round backing, so the small controls read on any colour under them. */
    private fun chip(ctx: Context) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.OVAL
        setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ctx.getColor(R.color.surface), 230))
        setStroke((ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1), ctx.getColor(R.color.outline))
    }

    /** A small round close button. */
    fun closeButton(ctx: Context, icon: Int = R.drawable.ic_close, onClose: () -> Unit): View = ImageView(ctx).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(ctx.getColor(R.color.on_surface_variant))
        val pad = (5 * ctx.resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        background = chip(ctx)
        contentDescription = if (icon == R.drawable.ic_close) t("إغلاق") else t("إخفاء")
        setOnClickListener { onClose() }
    }

    /**
     * The two buttons side by side, as on a desktop window: «—» tucks the element away and leaves
     * «إرجاع» to bring it back; «×» closes it with nothing left behind.
     */
    fun windowButtons(ctx: Context, size: Int, onMinimize: () -> Unit, onClose: () -> Unit): View =
        android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            layoutDirection = L.direction
            val gap = (4 * ctx.resources.displayMetrics.density).toInt()
            addView(closeButton(ctx, R.drawable.ic_minimize, onMinimize), android.widget.LinearLayout.LayoutParams(size, size))
            addView(closeButton(ctx, R.drawable.ic_close, onClose),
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
