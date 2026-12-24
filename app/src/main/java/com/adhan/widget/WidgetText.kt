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
        repeat(if (style != null && style.sizeDhikr < 100) 2 else 1) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, wPx, hPx)
        }
        return root
    }

    fun applySizeAndWeight(ctx: Context, rv: RemoteViews, style: WidgetStyle, wDp: Int, hDp: Int) {
        // The sizes in the layouts are for a widget of about 300×150 (or a 165 square): a larger one grows its text.
        val natural = if (wDp >= 250) kotlin.math.sqrt(wDp / 300f * hDp / 150f) else kotlin.math.sqrt(wDp / 165f * hDp / 165f)
        val normal = natural.coerceIn(1f, 1.8f)
        val scale = style.textScale.coerceIn(50, 200) / 100f * normal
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
                    // The Quran's text gets bolder, but never another font.
                    weighted(v.text, style, phoneFont && v.id !in WidgetRenderer.QURAN_TEXT)?.let {
                        v.text = it
                        rv.setTextViewText(v.id, it)
                    }
                }
            }
            // Larger or bolder text never runs out of the widget: the size is lowered to what
            // fits its height (a design already full at the normal size is left as it was).
            val fitted = wholeScale(root, rv, base, scale, normal) ?: fitScale(root, base, scale.coerceAtMost(style.textScale.coerceIn(50, 200) / 100f), full = needsAtNormal(root, base))
            // At 1 too: a home screen may reuse the views of a drawing with larger text.
            texts.forEach { v -> rv.setTextViewTextSize(v.id, TypedValue.COMPLEX_UNIT_PX, base.getValue(v) * fitted) }
        }
    }

    /**
     * The largest scale up to [wanted] at which every text of [root] is whole at the widget's real
     * size: nothing cut, shortened or pushed out. Before the text gets small, the ornament under the
     * title goes, then the hint line. Null when no scale does it (a long hadith in a short widget).
     * Above [normal] (the scale at 100%) the small lines grow only while the long text keeps its size.
     */
    private fun wholeScale(root: View, rv: RemoteViews, base: Map<TextView, Float>, wanted: Float, normal: Float): Float? {
        val w = View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY)
        fun layAt(s: Float) {
            base.forEach { (v, px) -> v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * s) }
            root.measure(w, h)
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val main = if (wanted > normal) base.keys.firstOrNull { it.id in WidgetRenderer.MAIN_TEXT } else null
        val least = main?.let { layAt(normal); it.textSize } ?: 0f
        fun largest(from: Float, to: Float): Float? {
            var s = from
            while (true) {
                layAt(s)
                if (isWhole(root) && (main == null || s <= normal || main.textSize >= least)) return s
                if (s <= to) return null
                val next = maxOf(to, s * 0.93f)
                s = if (main != null && s > normal) maxOf(next, normal) else next
            }
        }
        val good = minOf(wanted, 1f) * 0.95f
        largest(wanted, good)?.let { return it }
        val hidden = ArrayList<View>()
        for (id in SPARE) {
            val v = root.findViewById<View>(id)?.takeIf { it.visibility == View.VISIBLE } ?: continue
            v.visibility = View.GONE
            hidden += v
            val s = largest(wanted, if (id == R.id.orn_strip) good else good * 0.63f) ?: continue
            hidden.forEach { rv.setViewVisibility(it.id, View.GONE) }
            return s
        }
        hidden.forEach { it.visibility = View.VISIBLE }
        val s = largest(good, good * 0.63f)
        if (s == null) base.forEach { (v, px) -> v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px) }
        return s
    }

    /** What a widget too short for all of its content gives up, in order: the ornament, then its hint. */
    private val SPARE = intArrayOf(
        R.id.orn_strip, R.id.ramadan_hint, R.id.travel_hint, R.id.mosque_hint, R.id.counter_hint, R.id.stats_hint, R.id.qibla_next,
    )

    /** Whether every text shown in [v] (laid out) is drawn whole, inside its place. */
    private fun isWhole(v: View, except: View? = null): Boolean {
        if (v === except || v.visibility != View.VISIBLE) return true
        if (v is TextView) {
            if (v.text.isNullOrBlank()) return true
            val l = v.layout ?: return false
            if (v.maxLines in 1 until l.lineCount || breaksWord(v)) return false
            if (l.getLineEnd(l.lineCount - 1) < l.text.length) return false
            for (i in 0 until l.lineCount) if (l.getEllipsisCount(i) > 0) return false
            // The letters themselves: the font's own spare room under the last line may go.
            val last = l.lineCount - 1
            val glyphs = android.graphics.Rect()
            l.paint.getTextBounds(l.text.toString(), l.getLineStart(last), l.getLineEnd(last), glyphs)
            val ink = l.getLineBaseline(last) + glyphs.bottom.toFloat().coerceIn(0f, l.paint.descent())
            if (ink > v.height - v.paddingTop - v.paddingBottom + 1) return false
            var bottom = v.top + v.paddingTop + ink
            var p = v.parent as? View
            while (p != null) {
                if (bottom > p.height + 1) return false
                bottom += p.top
                p = p.parent as? View
            }
            return true
        }
        return v !is ViewGroup || (0 until v.childCount).all { isWhole(v.getChildAt(it), except) }
    }

    /**
     * The last check on a design whose sizes were worked out beforehand: laid out at the widget's
     * real size, and if a text is still cut (a font with tall lines, a big size in fixed cells),
     * all of them come down together until none is. The dhikr fits itself.
     */
    fun keepWhole(ctx: Context, rv: RemoteViews, style: WidgetStyle, wDp: Int, hDp: Int) {
        runCatching {
            val root = layOut(ctx, rv, wDp, hDp, style)
            val dhikr = root.findViewById<View>(R.id.dhikr_box)
            val base = HashMap<TextView, Float>()
            fun walk(v: View) {
                if (v === dhikr) return
                if (v is TextView && v.id != View.NO_ID) base[v] = v.textSize
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(root)
            var scale = 1f
            while (!isWhole(root, except = dhikr) && scale > 0.5f) {
                scale *= 0.94f
                base.forEach { (v, px) -> v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * scale) }
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY),
                )
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            }
            if (scale < 1f) base.forEach { (v, px) -> rv.setTextViewTextSize(v.id, TypedValue.COMPLEX_UNIT_PX, px * scale) }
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
