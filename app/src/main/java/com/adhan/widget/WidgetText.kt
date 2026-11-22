package com.adhan.widget

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextClock
import android.widget.TextView

/**
 * The general text settings (size, weight) for the designs whose builders fix their own text
 * sizes ([WidgetRenderer.FIXED_TEXT]): their views are laid out once in the app, and each
 * text's size and weight is set again from what was laid out.
 */
object WidgetText {

    /** [rv] laid out as the launcher lays it out: the device's theme, the app's language, [wDp]×[hDp]. */
    fun layOut(ctx: Context, rv: RemoteViews, wDp: Int, hDp: Int, style: WidgetStyle? = null): View {
        val density = ctx.resources.displayMetrics.density
        val wPx = (wDp * density).toInt().coerceAtLeast(1)
        val hPx = (hDp * density).toInt().coerceAtLeast(1)
        val themed = android.view.ContextThemeWrapper(ctx.applicationContext, android.R.style.Theme_DeviceDefault)
        val root = rv.apply(themed, FrameLayout(themed)).also { it.layoutDirection = L.direction }
        // The chosen font changes how much room the text takes: set before measuring.
        if (style != null) WidgetRenderer.applyMithanaFont(ctx, root, style)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, wPx, hPx)
        return root
    }

    fun applySizeAndWeight(ctx: Context, rv: RemoteViews, style: WidgetStyle, wDp: Int, hDp: Int) {
        val scale = style.textScale.coerceIn(50, 200) / 100f
        if (scale == 1f && style.fontStyle == WidgetStyle.FONT_NORMAL) return
        runCatching {
            val root = layOut(ctx, rv, wDp, hDp, style)
            val phoneFont = FontCatalog.byKey(WidgetRenderer.fontKey(ctx, style)) == null
            val texts = ArrayList<TextView>()
            fun walk(v: View) {
                if (v is TextView) {
                    if (v.id != View.NO_ID) texts += v
                    return
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(root)
            val base = texts.associateWith { it.textSize }
            // The weight first (bold text is wider and may take another line), then the size.
            texts.forEach { v ->
                // A live clock's text is its own; its size still follows.
                if (v !is Chronometer && v !is TextClock && !v.text.isNullOrEmpty()) {
                    weighted(v.text, style, phoneFont)?.let {
                        v.text = it
                        rv.setTextViewText(v.id, it)
                    }
                }
            }
            // Larger or bolder text never runs out of the widget: the size is lowered to what
            // fits its height (a design already full at the normal size is left as it was).
            val fitted = fitScale(root, base, scale, full = needsAtNormal(root, base))
            if (fitted != 1f) texts.forEach { v -> rv.setTextViewTextSize(v.id, TypedValue.COMPLEX_UNIT_PX, base.getValue(v) * fitted) }
        }
    }

    /** How tall the content of [root] is at the normal size, with its weight already set. */
    private fun needsAtNormal(root: View, base: Map<TextView, Float>): Int = contentHeight(root, base, 1f)

    private fun contentHeight(root: View, base: Map<TextView, Float>, scale: Float): Int {
        val wPx = root.width
        base.forEach { (v, px) -> v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * scale) }
        val group = root as? ViewGroup ?: return 0
        var most = 0
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i)
            // The background picture fills whatever there is; only the content counts.
            if (c is android.widget.ImageView || c.visibility == View.GONE) continue
            c.measure(
                View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            most = maxOf(most, c.measuredHeight)
        }
        return most
    }

    /**
     * The largest scale up to [wanted] at which the content of [root] fits its height, never
     * below 75%. [full]: its height at the normal size (bold may already make it too tall).
     */
    private fun fitScale(root: View, base: Map<TextView, Float>, wanted: Float, full: Int): Float {
        val wPx = root.width
        val hPx = root.height
        if (wPx <= 0 || hPx <= 0) return wanted
        if (wanted <= 1f && full <= hPx && base.keys.none { breaksWord(it) }) return wanted
        fun needed(scale: Float) = contentHeight(root, base, scale)
        // Never taller than the widget, and no word cut in two at a line's end (a narrow tile).
        val room = hPx
        var scale = wanted
        repeat(6) {
            val h = needed(scale)
            val cut = base.keys.any { breaksWord(it) }
            if (h <= room && !cut) return scale
            scale = maxOf(0.75f, if (h > room) scale * room / h * 0.98f else scale * 0.92f)
        }
        return scale
    }

    /** Whether [tv], as last measured, ends a line inside a word. */
    private fun breaksWord(tv: TextView): Boolean {
        val layout = tv.layout ?: return false
        val text = layout.text
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            if (end <= 0 || end >= text.length) continue
            if (Character.isLetterOrDigit(text[end - 1]) && Character.isLetterOrDigit(text[end])) return true
        }
        return false
    }

    /**
     * [text] in the chosen weight, its own spans kept; null for the normal weight. Light and
     * condensed are variants of the phone's font (a chosen font only goes bold), as elsewhere.
     */
    fun weighted(text: CharSequence, style: WidgetStyle, phoneFont: Boolean): CharSequence? {
        val family = when {
            !phoneFont -> null
            style.fontStyle == WidgetStyle.FONT_LIGHT -> "sans-serif-light"
            style.fontStyle == WidgetStyle.FONT_CONDENSED -> "sans-serif-condensed"
            else -> null
        }
        val bold = style.fontStyle == WidgetStyle.FONT_BOLD
        if (family == null && !bold) return null
        val s = SpannableString(text)
        if (family != null) s.setSpan(TypefaceSpan(family), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (bold) s.setSpan(StyleSpan(Typeface.BOLD), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }
}
