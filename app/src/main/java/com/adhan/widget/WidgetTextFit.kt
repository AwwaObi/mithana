package com.adhan.widget

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The widget's font, and its texts fitted to the room they have.
 */

/** The widget as [whole]'s picture alone, opened by [open]. */
internal fun WidgetRenderer.picture(ctx: Context, whole: WidgetOutline.Whole, open: PendingIntent) =
    RemoteViews(ctx.packageName, R.layout.widget_bitmap).apply {
        setViewVisibility(R.id.countdown, View.GONE)
        setViewVisibility(R.id.dhikrTap, View.GONE)
        setImageViewBitmap(R.id.image, whole.picture)
        setContentDescription(R.id.image, whole.spoken)
        setOnClickPendingIntent(android.R.id.background, open)
    }

/**
 * The dhikr fits itself to its box (between 8 and 30 sp), which used to override the size
 * chosen for it. 100% is as big as fits (up to 30 sp); more lets it grow further where there is
 * room, less makes it that much smaller than what fits. It still
 * shrinks to fit a small box. A home-screen widget whose dhikr size is changed is drawn in
 * the app for this ([build]), as the launcher can't be told.
 */
fun WidgetRenderer.applyDhikrSize(root: View, style: WidgetStyle) {
    val tv = root.findViewById<android.widget.TextView>(R.id.dhikr) ?: return
    if (androidx.core.widget.TextViewCompat.getAutoSizeTextType(tv) == androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE) return
    val pct = style.sizeDhikr
    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(tv, 8, dhikrMaxSp(pct.coerceAtLeast(100)), 1, TypedValue.COMPLEX_UNIT_SP)
    if (pct >= 100) return
    // Smaller than what fills its box, whatever that is for this dhikr: a lower limit alone
    // changed nothing where the text was already under it (2026-12-24). Its box stays as it is.
    tv.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
            if (r <= l || b <= t) return
            tv.removeOnLayoutChangeListener(this)
            val least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8f, tv.resources.displayMetrics)
            // The one size it may have, taken at once: setTextSize here would leave the text with no
            // layout (a second pass skips it), and the ornament would run behind its words.
            val px = maxOf(least, tv.textSize * pct / 100f).roundToInt()
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithPresetSizes(tv, intArrayOf(px), TypedValue.COMPLEX_UNIT_PX)
        }
    })
}

/** Whether the general size can reach [MAIN_TEXT] here: before Android 8 it doesn't fit itself, and later it has to be drawn in the app, at an exact size. */
fun WidgetRenderer.sizesMainText(ctx: Context) = Build.VERSION.SDK_INT < 26 ||
    supportsExactWidgetSizes(AppPrefs.legacyWidgetCompatibility(ctx), Build.VERSION.SDK_INT)

/** The general size on a [MAIN_TEXT], as [applyDhikrSize]: above 100% it may grow further where there is room, below it is that much smaller than what fits. */
private fun WidgetRenderer.applyMainTextSize(ctx: Context, root: View, style: WidgetStyle) {
    val pct = style.textScale.coerceIn(50, 200)
    if (pct == 100 || !sizesMainText(ctx)) return
    val tv = MAIN_TEXT.firstNotNullOfOrNull { root.findViewById<android.widget.TextView>(it) } ?: return
    if (androidx.core.widget.TextViewCompat.getAutoSizeTextType(tv) == androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE) return
    if (pct > 100) {
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            tv,
            androidx.core.widget.TextViewCompat.getAutoSizeMinTextSize(tv),
            androidx.core.widget.TextViewCompat.getAutoSizeMaxTextSize(tv) * pct / 100,
            androidx.core.widget.TextViewCompat.getAutoSizeStepGranularity(tv).coerceAtLeast(1),
            TypedValue.COMPLEX_UNIT_PX,
        )
        return
    }
    tv.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
            if (r <= l || b <= t) return
            tv.removeOnLayoutChangeListener(this)
            val least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8f, tv.resources.displayMetrics)
            // The one size it may have, taken at once: it is laid out again here.
            val px = maxOf(least, tv.textSize * pct / 100f).roundToInt()
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithPresetSizes(tv, intArrayOf(px), TypedValue.COMPLEX_UNIT_PX)
        }
    })
}

/** The largest the dhikr may grow, in sp, for the chosen size (percent). */
fun WidgetRenderer.dhikrMaxSp(sizePercent: Int): Int = (30 * sizePercent / 100).coerceIn(9, 90)

/**
 * Which widget's font [applyMithanaFont] sets next: the widget being built on this thread
 * (redraws run on the main thread and in the background at once, each with its own).
 */
internal val mithanaFace = ThreadLocal<Typeface?>()

/**
 * «تصاميم مِئذنة» have no copy per font: their text takes the widget's font where they are
 * laid out in the app (the fitting passes, the picture for the home screen, the preview).
 */
fun WidgetRenderer.applyMithanaFont(ctx: Context, root: View, style: WidgetStyle? = null, sdk: Int = Build.VERSION.SDK_INT) {
    // Everywhere the widget is laid out in the app, its dhikr also takes the chosen size, and its long text.
    if (style != null) {
        applyDhikrSize(root, style)
        applyMainTextSize(ctx, root, style)
    }
    // Android 7 takes a layout's "@font/…" for the name of a phone font and shows the phone's own
    // (font resources in layouts are of Android 8): there every design's font, and the Quran's, is set here.
    val setsAll = sdk < 26
    if (setsAll) QURAN_TEXT.firstNotNullOfOrNull { root.findViewById<android.widget.TextView>(it) }?.let { tv ->
        runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()?.let { tv.typeface = it }
    }
    val mithanaRoot = root.findViewById<View>(R.id.m_strip) != null || root.findViewById<View>(R.id.m_seal) != null ||
        root.findViewById<View>(R.id.m_joint0) != null
    // The designs with their own fixed layout (Ramadan, the calendars…) take the font the same way.
    if (!setsAll && !mithanaRoot && (style == null || style.layout !in FONT_PASS)) return
    val face = if (style != null) {
        FontCatalog.byKey(fontKey(ctx, style))?.let { runCatching { ResourcesCompat.getFont(ctx, it.font) }.getOrNull() }
    } else {
        mithanaFace.get()
    } ?: return
    fun walk(v: View) {
        if (v is android.widget.TextView) {
            if (v.id !in QURAN_TEXT) v.typeface = Typeface.create(face, v.typeface?.style ?: Typeface.NORMAL)
        } else if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
    }
    walk(root)
}

/** The smallest height a shown dhikr needs (two short lines), in dp. */
private const val DHIKR_MIN = WidgetRenderer.DHIKR_LINE - 4

/**
 * Height the widget's content needs at width [wPx]. The dhikr fills what the rest leaves, so
 * it counts at its smallest height.
 */
private fun WidgetRenderer.neededHeight(root: View, wPx: Int, density: Float): Int {
    if (root !is android.view.ViewGroup) return 0
    val dhikr = root.findViewById<View>(R.id.dhikr_box)
    val dhikrShown = dhikr != null && dhikr.visibility == View.VISIBLE
    if (dhikrShown) dhikr.visibility = View.GONE
    var most = 0
    for (i in 0 until root.childCount) {
        val child = root.getChildAt(i)
        if (child is android.widget.ImageView) continue
        child.measure(
            View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        most = maxOf(most, child.measuredHeight + root.paddingTop + root.paddingBottom)
    }
    val dhikrRoom = if (dhikrShown) ((DHIKR_MIN + 6) * density).toInt() else 0
    val seal = root.findViewById<View>(R.id.m_seal)
    if (seal == null || dhikr == null) most += dhikrRoom else {
        // Beside the star: the column of text is as tall as the widget, so its own need is
        // measured by itself (a row leaves a full-height child out of its height).
        val column = dhikr.parent as View
        column.measure(
            View.MeasureSpec.makeMeasureSpec(column.measuredWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val around = column.parent as View
        most = maxOf(seal.measuredHeight, column.measuredHeight + dhikrRoom) + around.paddingTop + around.paddingBottom
    }
    if (dhikrShown) dhikr!!.visibility = View.VISIBLE
    return most
}

/**
 * Shrinks text uniformly until all visible content fits. Returns true if the final drawing
 * still needs proportional scaling in [flatten].
 */
internal fun WidgetRenderer.fitContentToHeight(ctx: Context, rv: RemoteViews, wDp: Int, hDp: Int): Boolean = runCatching {
    val density = ctx.resources.displayMetrics.density
    val wPx = (wDp * density).toInt().coerceAtLeast(1)
    val hPx = (hDp * density).toInt().coerceAtLeast(1)
    // Laid out in the app's language, like the home screen will show it (see [build]).
    val root = rv.apply(ctx.applicationContext, android.widget.FrameLayout(ctx.applicationContext)).also { it.layoutDirection = L.direction }
    applyMithanaFont(ctx, root)
    fun needed() = neededHeight(root, wPx, density)
    // A custom size should never make a different enabled part disappear.
    var tries = 0
    while (needed() > hPx && tries++ < 4) {
        val k = hPx.toFloat() / needed() * 0.97f
        val texts = ArrayList<android.widget.TextView>()
        fun collect(v: View) {
            if (v is android.widget.TextView) texts += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
        }
        collect(root)
        for (t in texts) {
            if (t.id == View.NO_ID || t.id == R.id.dhikr) continue
            val px = t.textSize * k
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
            rv.setTextViewTextSize(t.id, TypedValue.COMPLEX_UNIT_PX, px)
        }
    }
    needed() > hPx
}.getOrDefault(false)

/** Texts that sit side by side on one line: they shrink together, so they stay in proportion. */
private val SAME_LINE = intArrayOf(R.id.next_name, R.id.next_time, R.id.next_countdown)

/**
 * Lays the widget out at its real size and shrinks any text wider than its place: the next
 * prayer's line as one when [sameLine], every other text on its own. The dhikr fits itself.
 */
internal fun WidgetRenderer.fitWidths(
    ctx: Context, rv: RemoteViews, wDp: Int, hDp: Int, sameLine: Boolean,
    /** [text] as this widget writes it (its digits and weight), and the date line's shorter forms. */
    dates: List<CharSequence> = emptyList(),
    /** For the designs whose font is only set where they are laid out ([FONT_PASS]). */
    style: WidgetStyle? = null,
) = runCatching {
    val density = ctx.resources.displayMetrics.density
    val wPx = (wDp * density).toInt().coerceAtLeast(1)
    val hPx = (hDp * density).toInt().coerceAtLeast(1)
    // Laid out in the app's language, like the home screen will show it (see [build]).
    val root = rv.apply(ctx.applicationContext, android.widget.FrameLayout(ctx.applicationContext)).also { it.layoutDirection = L.direction }
    applyMithanaFont(ctx, root, style)
    root.measure(
        View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY),
    )
    root.layout(0, 0, wPx, hPx)
    val inner = wPx - (8 * density).toInt()  // the widget's own edge, at least
    fun shown(v: View): Boolean {
        var p: View? = v
        while (p != null && p !== root) {
            if (p.visibility != View.VISIBLE) return false
            p = p.parent as? View
        }
        return true
    }
    fun need(t: android.widget.TextView) =
        // As it is drawn, bold words included.
        android.text.Layout.getDesiredWidth(t.text, t.paint) + t.totalPaddingLeft + t.totalPaddingRight
    // The next prayer's line (large and strip layouts): name, time and countdown share the width.
    val line = SAME_LINE.toList().mapNotNull { root.findViewById<android.widget.TextView>(it) }.filter(::shown)
    if (sameLine && line.size > 1) {
        val total = line.sumOf { need(it).toDouble() }.toFloat() + 24 * density
        val room = inner - (28 * density)
        if (total > room) {
            val k = room / total
            line.forEach { rv.setTextViewTextSize(it.id, TypedValue.COMPLEX_UNIT_PX, it.textSize * k) }
        }
    }
    // Everything else on its own.
    val all = ArrayList<android.widget.TextView>()
    fun collect(v: View) {
        if (v is android.widget.TextView) all += v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
    }
    collect(root)
    for (t in all) {
        if (t.id == R.id.dhikr || t.id in SAME_LINE || t.id == View.NO_ID || !shown(t) || t.width <= 0) continue
        var n = need(t)
        var width = t.width
        // The board writes the date on the countdown's line: only what the others leave is its room.
        val row = t.parent as? android.widget.LinearLayout
        if (t.id == R.id.header_date && row != null && row.orientation == android.widget.LinearLayout.HORIZONTAL &&
            (0 until row.childCount).any { row.getChildAt(it).id == R.id.next_countdown }
        ) {
            val others = (0 until row.childCount).map { row.getChildAt(it) }
                .filter { it !== t && it is android.widget.TextView && it.visibility == View.VISIBLE }
                .sumOf { need(it as android.widget.TextView).toDouble() }.toInt()
            width = (row.width - row.paddingLeft - row.paddingRight - others - (18 * density).toInt()).coerceAtLeast(1)
        }
        if (t.id == R.id.header_date && n * READABLE * density > t.textSize * (width + 1) && n > width + 1) {
            // Too long to be read at this width: a shorter date instead of a tiny one.
            for (d in dates) {
                t.text = d
                rv.setTextViewText(t.id, d)
                n = need(t)
                if (n * READABLE * density <= t.textSize * (width + 1)) break
            }
        }
        // A line a hair too wide for its place wraps, and its last word is lost.
        val lost = t.maxLines == 1 && t.layout?.let { it.lineCount > 1 || it.getLineEnd(it.lineCount - 1) < t.text.length } == true
        if (n > width + 1 || lost) {
            // Only the letters shrink, not the padding: counted in, the last word («PM») still wrapped away.
            val padding = t.totalPaddingLeft + t.totalPaddingRight
            val k = (width - padding) / (n - padding).coerceAtLeast(1f)
            if (k > 0f) rv.setTextViewTextSize(t.id, TypedValue.COMPLEX_UNIT_PX, t.textSize * min(1f, k) * 0.96f)
        }
    }
}

/**
 * Home screens build widgets in a restricted context where text ignores the app's own
 * fonts, so a widget with a chosen font is drawn here as one picture. The countdown is laid
 * over it live (in the phone's font) at the same place.
 */
/** The visible words of a laid-out widget, in reading order, for a screen reader. */
internal fun WidgetRenderer.spoken(v: View): String {
    if (v.visibility != View.VISIBLE) return ""
    if (v is android.widget.TextView) return v.text?.toString()?.trim().orEmpty()
    if (v !is android.view.ViewGroup) return ""
    return (0 until v.childCount).map { spoken(v.getChildAt(it)) }.filter { it.isNotEmpty() }.joinToString("، ")
}

internal fun WidgetRenderer.flatten(
    ctx: Context,
    style: WidgetStyle,
    rv: RemoteViews,
    wDp: Int,
    hDp: Int,
    untilNext: Long,
    open: PendingIntent,
    /** The dhikr's "next" tap, kept over its place in the picture (Android 12+). */
    dhikrTap: PendingIntent? = null,
): RemoteViews? = runCatching {
    val density = ctx.resources.displayMetrics.density
    val wPx = (wDp * density).toInt().coerceAtLeast(1)
    val hPx = (hDp * density).toInt().coerceAtLeast(1)
    // Laid out in the app's language, like the home screen will show it (see [build]).
    val root = rv.apply(ctx.applicationContext, android.widget.FrameLayout(ctx.applicationContext)).also { it.layoutDirection = L.direction }
    applyMithanaFont(ctx, root)
    applyDhikrSize(root, style)
    // Fonts with tall lines can need more height than the sizes were fitted for: then the
    // widget is drawn on a proportionally bigger canvas, which the home screen shrinks to fit.
    val needed = maxOf(hPx, neededHeight(root, wPx, density))
    val k = (needed.toFloat() / hPx).coerceIn(1f, 1.6f)
    val canvasW = (wPx * k).toInt()
    val canvasH = (hPx * k).toInt()
    root.measure(
        View.MeasureSpec.makeMeasureSpec(canvasW, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(canvasH, View.MeasureSpec.EXACTLY),
    )
    root.layout(0, 0, canvasW, canvasH)

    val out = RemoteViews(ctx.packageName, R.layout.widget_bitmap)
    val cd = root.findViewById<android.widget.TextView>(R.id.next_countdown)
    // isShown would be false here (the views aren't on screen), so check each parent instead.
    var countdownVisible = cd != null
    var p: View? = cd
    while (countdownVisible && p != null && p !== root) {
        countdownVisible = p.visibility == View.VISIBLE
        p = p.parent as? View
    }
    if (cd != null && countdownVisible) {
        var x = 0
        var y = 0
        var v: View = cd
        while (v !== root) {
            x += v.left
            y += v.top
            v = v.parent as View
        }
        val textLeft = (cd.layout?.getLineLeft(0)?.toInt() ?: 0) + cd.compoundPaddingLeft
        val textRight = (cd.layout?.getLineRight(0)?.toInt() ?: cd.width) + cd.compoundPaddingLeft
        val top = y + ((cd.height - cd.lineHeight) / 2).coerceAtLeast(0)
        cd.visibility = View.INVISIBLE
        out.setViewVisibility(R.id.countdown, View.VISIBLE)
        out.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + untilNext, null, true)
        out.setChronometerCountDown(R.id.countdown, true)
        out.setTextColor(R.id.countdown, cd.currentTextColor)
        out.setTextViewTextSize(R.id.countdown, TypedValue.COMPLEX_UNIT_PX, cd.textSize / k)
        // The home screen draws it in its own font and digits, often wider than here. It is
        // held by the side next to its label («العشاء بعد» before it), so any extra width goes
        // into the free space after it, never over the label: its right edge in Arabic and
        // Urdu, its left edge in left-to-right languages. A countdown with no room on its left
        // (the last thing on a row, at the widget's edge) keeps its left edge, so it isn't cut off.
        val roomLeft = x + textLeft
        if (L.direction == View.LAYOUT_DIRECTION_RTL && roomLeft >= (textRight - textLeft) / 2) {
            out.setInt(R.id.countdownBox, "setGravity", android.view.Gravity.RIGHT or android.view.Gravity.TOP)
            out.setViewPadding(R.id.countdownBox, 0, (top / k).toInt(), ((canvasW - x - textRight) / k).toInt().coerceAtLeast(0), 0)
        } else {
            out.setInt(R.id.countdownBox, "setGravity", android.view.Gravity.LEFT or android.view.Gravity.TOP)
            out.setViewPadding(R.id.countdownBox, ((x + textLeft) / k).toInt(), (top / k).toInt(), 0, 0)
        }
    } else {
        // Said every time: a home screen may reuse the previous drawing's views, and an
        // overlay left on from it would show an old countdown over the picture.
        out.setViewVisibility(R.id.countdown, View.GONE)
    }
    val box = root.findViewById<View>(R.id.dhikr_box)
    if (dhikrTap != null && box != null && box.visibility == View.VISIBLE && Build.VERSION.SDK_INT >= 31) {
        var x = 0
        var y = 0
        var v: View = box
        while (v !== root) {
            x += v.left
            y += v.top
            v = v.parent as View
        }
        // The picture is shrunk by [k] to the widget; the tap area is placed in dp.
        fun dp(px: Int) = px / k / density
        out.setViewVisibility(R.id.dhikrTap, View.VISIBLE)
        out.setViewLayoutWidth(R.id.dhikrTap, dp(box.width), TypedValue.COMPLEX_UNIT_DIP)
        out.setViewLayoutHeight(R.id.dhikrTap, dp(box.height), TypedValue.COMPLEX_UNIT_DIP)
        out.setViewLayoutMargin(R.id.dhikrTap, RemoteViews.MARGIN_LEFT, dp(x), TypedValue.COMPLEX_UNIT_DIP)
        out.setViewLayoutMargin(R.id.dhikrTap, RemoteViews.MARGIN_TOP, dp(y), TypedValue.COMPLEX_UNIT_DIP)
        out.setOnClickPendingIntent(R.id.dhikrTap, dhikrTap)
    } else {
        out.setViewVisibility(R.id.dhikrTap, View.GONE)
    }
    val bmp = android.graphics.Bitmap.createBitmap(canvasW, canvasH, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    root.draw(canvas)
    WidgetOutline.draw(root, canvas, style, density, refill = true)
    // Handed over at the widget's own size: a bigger canvas ([k]) would only be shrunk by the
    // home screen, and could pass the memory it allows a widget's pictures. A very large widget
    // is handed over smaller still ([BackgroundRenderer.pictureScale]); the home screen stretches it.
    val fit = BackgroundRenderer.pictureScale(ctx, wPx, hPx)
    val outW = (wPx * fit).toInt().coerceAtLeast(1)
    val outH = (hPx * fit).toInt().coerceAtLeast(1)
    val picture = if (outW != canvasW || outH != canvasH) {
        android.graphics.Bitmap.createScaledBitmap(bmp, outW, outH, true).also { if (it !== bmp) bmp.recycle() }
    } else bmp
    out.setImageViewBitmap(R.id.image, picture)
    out.setContentDescription(R.id.image, spoken(root).take(400))
    out.setOnClickPendingIntent(android.R.id.background, open)
    out
}.getOrNull()
