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
     * A grip: dragging it away from the element's middle makes it bigger, towards it smaller.
     * [live] shows the size while dragging; [done] keeps it. Sizes stay within [min]..[max].
     */
    @SuppressLint("ClickableViewAccessibility")
    fun grip(ctx: Context, target: () -> View, start: () -> Float, min: Float, max: Float,
             live: (Float) -> Unit, done: (Float) -> Unit): View {
        val d = ctx.resources.displayMetrics.density
        val v = object : View(ctx) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ctx.getColor(R.color.on_surface_variant)
                strokeWidth = 1.6f * d
                strokeCap = Paint.Cap.ROUND
            }
            override fun onDraw(c: Canvas) {
                // Three short diagonal lines, the usual sign for "drag to size".
                val s = minOf(width, height) * 0.5f
                val x0 = (width - s) / 2f
                val y0 = (height - s) / 2f
                for (i in 1..3) {
                    val k = s * i / 3f
                    c.drawLine(x0 + s - k, y0 + s, x0 + s, y0 + s - k, p)
                }
            }
        }
        v.contentDescription = t("اسحب لتغيير الحجم")
        v.background = chip(ctx)
        var cx = 0f
        var cy = 0f
        var d0 = 1f
        var s0 = 1f
        var now = 1f
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    val t = target()
                    val at = IntArray(2).also { t.getLocationOnScreen(it) }
                    cx = at[0] + t.width * t.scaleX / 2f
                    cy = at[1] + t.height * t.scaleY / 2f
                    d0 = hypot(e.rawX - cx, e.rawY - cy).coerceAtLeast(1f)
                    s0 = start()
                    now = s0
                }
                MotionEvent.ACTION_MOVE -> {
                    now = (s0 * hypot(e.rawX - cx, e.rawY - cy) / d0).coerceIn(min, max)
                    live(now)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> done(now)
            }
            true
        }
        return v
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
