package com.adhan.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextClock
import android.widget.TextView

/**
 * The line round a widget's letters and digits ([WidgetStyle.textOutline]), in one colour or
 * a colour per part. Live clocks (the countdown) tick in the launcher and are left without one.
 */
object WidgetOutline {

    /** The outline part of a widget view, by its id name (as the tap-to-edit parts are matched). */
    fun partOf(name: String): String? = when {
        name.startsWith("header") -> WidgetStyle.OUTLINE_HEADER
        name.startsWith("next_") -> WidgetStyle.OUTLINE_NEXT
        name.startsWith("iqama") -> WidgetStyle.OUTLINE_IQAMA
        name.startsWith("dhikr") -> WidgetStyle.OUTLINE_DHIKR
        name.endsWith("_name") -> WidgetStyle.OUTLINE_NAMES
        name.endsWith("_time") || name.endsWith("_cell") -> WidgetStyle.OUTLINE_TIMES
        name.startsWith("hijri_") -> WidgetStyle.OUTLINE_HIJRI
        else -> null
    }

    /**
     * Draws the outline of every visible text in [root] onto [canvas] (in [root]'s coordinates);
     * with [refill] the text is drawn again over it, so the line sits round the letters, not on them.
     */
    fun draw(root: View, canvas: Canvas, style: WidgetStyle, density: Float, refill: Boolean) {
        if (style.textOutline <= 0) return
        val width = style.textOutline.coerceIn(1, 5) * density
        walk(root, 0f, 0f, null) { tv, x, y, part ->
            val color = style.outlineColorFor(part ?: "")
            drawText(tv, canvas, x, y, width, color, refill)
        }
    }

    private fun walk(v: View, x: Float, y: Float, part: String?, each: (TextView, Float, Float, String?) -> Unit) {
        if (v.visibility != View.VISIBLE || v.alpha <= 0f) return
        val name = if (v.id != View.NO_ID) runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull() else null
        val here = name?.let(::partOf) ?: part
        if (v is TextView) {
            if (v !is Chronometer && v !is TextClock && !v.text.isNullOrBlank()) each(v, x, y, here)
            return
        }
        if (v !is ViewGroup) return
        for (i in 0 until v.childCount) {
            val c = v.getChildAt(i)
            walk(c, x + c.left + c.translationX - v.scrollX, y + c.top + c.translationY - v.scrollY, here, each)
        }
    }

    /** The text's own layout drawn as a line of [width] in [color] (then filled again with [refill]). */
    private fun drawText(tv: TextView, canvas: Canvas, x: Float, y: Float, width: Float, color: Int, refill: Boolean) {
        val layout = tv.layout ?: return
        val paint = tv.paint
        val left = tv.compoundPaddingLeft
        val top = tv.extendedPaddingTop
        val boxHeight = tv.height - top - tv.extendedPaddingBottom
        // Where TextView itself puts the text up and down (its gravity).
        val dy = when (tv.gravity and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.TOP -> 0
            Gravity.BOTTOM -> (boxHeight - layout.height).coerceAtLeast(0)
            else -> ((boxHeight - layout.height) / 2).coerceAtLeast(0)
        }
        val oldStyle = paint.style
        val oldWidth = paint.strokeWidth
        val oldJoin = paint.strokeJoin
        val oldColor = paint.color
        canvas.save()
        canvas.translate(x, y)
        // Kept to the text's box, as TextView clips it (lines past maxLines stay hidden), with
        // room for the line itself.
        canvas.clipRect(left - width * 2, top - width * 2, tv.width - tv.compoundPaddingRight + width * 2, tv.height - tv.extendedPaddingBottom + width * 2)
        canvas.translate(left.toFloat() - tv.scrollX, (top + dy).toFloat() - tv.scrollY)
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = width * 2
        paint.color = color
        layout.draw(canvas)
        if (refill) {
            paint.style = Paint.Style.FILL
            paint.strokeWidth = oldWidth
            paint.color = tv.currentTextColor
            layout.draw(canvas)
        }
        canvas.restore()
        paint.style = oldStyle
        paint.strokeWidth = oldWidth
        paint.strokeJoin = oldJoin
        paint.color = oldColor
    }

    /**
     * For a widget that stays live views on the home screen: the outlines are drawn into its
     * background picture ([R.id.bg]), under the live text, so its taps and clocks keep working.
     */
    fun addBehind(ctx: Context, rv: RemoteViews, style: WidgetStyle, wDp: Int, hDp: Int) {
        if (style.textOutline <= 0) return
        runCatching {
            val density = ctx.resources.displayMetrics.density
            val wPx = (wDp * density).toInt().coerceAtLeast(1)
            val hPx = (hDp * density).toInt().coerceAtLeast(1)
            // Laid out as the launcher lays it out: the device's own theme, the app's language.
            val themed = android.view.ContextThemeWrapper(ctx.applicationContext, android.R.style.Theme_DeviceDefault)
            val root = rv.apply(themed, FrameLayout(themed)).also { it.layoutDirection = L.direction }
            root.measure(
                View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, wPx, hPx)
            val bg = root.findViewById<ImageView>(R.id.bg) ?: return
            if (bg.width <= 0 || bg.height <= 0) {
                // A hidden background (fully clear widget): it carries just the outlines, full size.
                bg.visibility = View.VISIBLE
                bg.measure(
                    View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY),
                )
                bg.layout(0, 0, wPx, hPx)
            }
            var bx = 0f
            var by = 0f
            var p: View = bg
            while (p !== root) {
                bx += p.left
                by += p.top
                p = p.parent as View
            }
            val bmp = Bitmap.createBitmap(bg.width, bg.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            if (bg.visibility == View.VISIBLE) bg.draw(canvas)
            canvas.translate(-bx, -by)
            draw(root, canvas, style, density, refill = false)
            rv.setViewVisibility(R.id.bg, View.VISIBLE)
            rv.setImageViewBitmap(R.id.bg, bmp)
        }
    }

    /** The in-app preview: its widget views inside, the outlines drawn over them as they change. */
    class Frame(ctx: Context) : FrameLayout(ctx) {
        var style: WidgetStyle? = null

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            val s = style ?: return
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                canvas.save()
                canvas.translate(c.left.toFloat(), c.top.toFloat())
                draw(c, canvas, s, resources.displayMetrics.density, refill = true)
                canvas.restore()
            }
        }
    }
}
