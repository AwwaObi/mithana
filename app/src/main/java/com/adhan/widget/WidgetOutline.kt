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
     * For a widget that stays live views on the home screen: each outlined text is drawn whole
     * (its background, its line, its letters) into the widget's background picture ([R.id.bg]),
     * and the live text on top is made clear, keeping its taps and what TalkBack reads.
     *
     * The line used to be drawn alone under the launcher's own letters. The launcher lays those
     * out itself, at its real widget size and with its own fonts, so the two never matched exactly
     * and the line showed as a second, shifted copy of every word (worse after a resize). Drawn
     * in one picture, the line and its letters can't come apart. Live clocks stay as they are.
     *
     * [bake] false (the widget's real size isn't known exactly: before Android 12, or a launcher
     * with no exact sizes): the picture is stretched to whatever size the launcher has, so the
     * letters stay live and only the outline is drawn behind them, as before.
     */
    fun addBehind(
        ctx: Context,
        rv: RemoteViews,
        style: WidgetStyle,
        wDp: Int,
        hDp: Int,
        bake: Boolean = true,
        /** The widget's background, held back from [rv] ([maskOrnament] with apply = false): set here. */
        background: Bitmap? = null,
    ): Whole? {
        var whole: Whole? = null
        val drawn = (bake || style.textOutline > 0) && drawBehind(ctx, rv, style, wDp, hDp, bake, background) { whole = it }
        if (!drawn && background != null) rv.setImageViewBitmap(R.id.bg, background)
        return whole
    }

    /**
     * The widget as one picture, with the words on it. [addBehind] gives it for text with a shadow:
     * made clear, live text still drops its shadow, a second dark copy of every word in the home
     * screen's own font and place. The widget is then this picture alone, with no text over it.
     */
    class Whole(val picture: Bitmap, val spoken: String)

    /** [addBehind]'s picture; false when none was set on [rv]. */
    private fun drawBehind(ctx: Context, rv: RemoteViews, style: WidgetStyle, wDp: Int, hDp: Int, bake: Boolean, background: Bitmap?, onWhole: (Whole) -> Unit): Boolean =
        runCatching {
            val density = ctx.resources.displayMetrics.density
            val wPx = (wDp * density).toInt().coerceAtLeast(1)
            val hPx = (hDp * density).toInt().coerceAtLeast(1)
            // Laid out as the launcher lays it out (the device's theme, the app's language), in the
            // widget's chosen font, which the launcher itself can't load.
            val root = WidgetText.layOut(ctx, rv, wDp, hDp, style)
            val bg = root.findViewById<ImageView>(R.id.bg) ?: return@runCatching false
            // The background held back from [rv] stands in its place for this drawing.
            if (background != null) bg.setImageBitmap(background)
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
            // A very large widget's picture is drawn smaller ([BackgroundRenderer.pictureScale]);
            // the launcher stretches it back to the widget (fitXY).
            val fit = BackgroundRenderer.pictureScale(ctx, bg.width, bg.height)
            val bmp = Bitmap.createBitmap(
                (bg.width * fit).toInt().coerceAtLeast(1),
                (bg.height * fit).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bmp)
            if (fit < 1f) canvas.scale(bmp.width.toFloat() / bg.width, bmp.height.toFloat() / bg.height)
            if (bg.visibility == View.VISIBLE) bg.draw(canvas)
            canvas.translate(-bx, -by)
            val texts = ArrayList<Placed>()
            walk(root, 0f, 0f, null) { tv, x, y, part -> texts += Placed(tv, x, y, part) }
            // Only texts the widget can reach by id are moved into the picture (all of them, as
            // laid out); one without an id keeps its live letters and gets the line alone.
            val owned = if (bake) texts.filter { it.tv.id != View.NO_ID } else emptyList()
            val width = style.textOutline.coerceIn(1, 5) * density
            // Their own backgrounds first (a frame, today's chip), so all of a text moves together.
            owned.forEach { p ->
                val b = p.tv.background ?: return@forEach
                canvas.save()
                canvas.translate(p.x, p.y)
                b.setBounds(0, 0, p.tv.width, p.tv.height)
                b.draw(canvas)
                canvas.restore()
            }
            // Every line before any letters: a neighbour's line never covers a word.
            if (style.textOutline > 0) {
                texts.forEach { p -> drawText(p.tv, canvas, p.x, p.y, width, style.outlineColorFor(p.part ?: ""), refill = false) }
            }
            owned.forEach { p -> fillText(p.tv, canvas, p.x, p.y) }
            if (owned.any { it.tv.shadowRadius > 0f }) onWhole(Whole(bmp, WidgetRenderer.spoken(root).take(400)))
            owned.forEach { p ->
                rv.setTextColor(p.tv.id, android.graphics.Color.TRANSPARENT)
                if (p.tv.background != null) rv.setInt(p.tv.id, "setBackgroundResource", 0)
            }
            rv.setViewVisibility(R.id.bg, View.VISIBLE)
            rv.setImageViewBitmap(R.id.bg, bmp)
            true
        }.getOrDefault(false)

    /**
     * Draws the ornamented background held back while [rv] was built ([BackgroundRenderer.Pending]),
     * now with the ornament wiped out under the letters themselves (in their own shape, with a thin
     * margin): the widget is laid out as the home screen lays it out and every visible text, live
     * clocks included, is drawn into a mask.
     */
    fun maskOrnament(ctx: Context, rv: RemoteViews, style: WidgetStyle, reachDp: Float = 6f, apply: Boolean = true): Bitmap? {
        val p = BackgroundRenderer.pending.get() ?: return null
        BackgroundRenderer.pending.set(null)
        // A background held back only for [addBehind] has no ornament to clear under the letters.
        val ink = if (!BackgroundRenderer.drawsOrnament(p.style)) null else runCatching {
            val root = WidgetText.layOut(ctx, rv, p.wDp, p.hDp, style)
            val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ALPHA_8)
            val canvas = Canvas(bmp)
            inkOf(root, 0f, 0f) { tv, x, y ->
                // Faded text (dates, labels) still clears the ornament fully under it.
                tv.setTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(tv.currentTextColor, 0xFF))
                fillText(tv, canvas, x, y)
            }
            bmp
        }.getOrNull()
        val bg = BackgroundRenderer.render(ctx, p.style, p.imageFile, p.wDp, p.hDp, ink, masked = true, maskReachDp = reachDp)
        // Not applied: handed to [addBehind], which draws it into its own picture (or sets it itself).
        if (apply) rv.setImageViewBitmap(R.id.bg, bg)
        return bg
    }

    /** Every visible text under [v], live clocks too (at [x], [y] in the root). */
    private fun inkOf(v: View, x: Float, y: Float, each: (TextView, Float, Float) -> Unit) {
        if (v.visibility != View.VISIBLE || v.alpha <= 0f) return
        if (v is TextView) {
            if (!v.text.isNullOrBlank()) each(v, x, y)
            return
        }
        if (v !is ViewGroup) return
        for (i in 0 until v.childCount) {
            val c = v.getChildAt(i)
            inkOf(c, x + c.left + c.translationX - v.scrollX, y + c.top + c.translationY - v.scrollY, each)
        }
    }

    private class Placed(val tv: TextView, val x: Float, val y: Float, val part: String?)

    /** The text's letters alone, where TextView itself draws them. */
    private fun fillText(tv: TextView, canvas: Canvas, x: Float, y: Float) {
        val layout = tv.layout ?: return
        val top = tv.extendedPaddingTop
        val boxHeight = tv.height - top - tv.extendedPaddingBottom
        val dy = when (tv.gravity and Gravity.VERTICAL_GRAVITY_MASK) {
            Gravity.TOP -> 0
            Gravity.BOTTOM -> (boxHeight - layout.height).coerceAtLeast(0)
            else -> ((boxHeight - layout.height) / 2).coerceAtLeast(0)
        }
        val paint = tv.paint
        val oldColor = paint.color
        canvas.save()
        canvas.translate(x, y)
        // As TextView clips its letters (sides at the padding, top and bottom at its own edges).
        // A shadow reaches a little past the letters on every side.
        val soft = tv.shadowRadius
        canvas.clipRect(tv.compoundPaddingLeft - soft, -soft, tv.width - tv.compoundPaddingRight + soft, tv.height + soft)
        canvas.translate(tv.compoundPaddingLeft.toFloat() - tv.scrollX, (top + dy).toFloat() - tv.scrollY)
        paint.color = tv.currentTextColor
        layout.draw(canvas)
        canvas.restore()
        paint.color = oldColor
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
