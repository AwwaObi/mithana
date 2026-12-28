package com.adhan.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils

/*
 * What is drawn on a widget besides its texts: the ornament strips, the seal, the bars and the rule between columns.
 */

/**
 * The zellige strip under a widget's title: shown while the ornament is (see
 * [BackgroundRenderer.drawsOrnament]) and the widget is at least [minH] dp tall.
 */
internal fun WidgetRenderer.ornamentStrip(ctx: Context, rv: RemoteViews, style: WidgetStyle, wDp: Int, hDp: Int, minH: Int = 120) {
    val show = BackgroundRenderer.drawsOrnament(style) && hDp >= minH
    if (show) rv.setImageViewBitmap(R.id.orn_strip, starStrip(ctx, wDp - 32, ColorUtils.setAlphaComponent(style.accentColor, 0x99)))
    rv.setViewVisibility(R.id.orn_strip, if (show) View.VISIBLE else View.GONE)
}

/** A progress bar in the widget's own colours (Android 12+; older home screens keep the app's gold). */
internal fun WidgetRenderer.bar(rv: RemoteViews, id: Int, permille: Int, style: WidgetStyle) {
    rv.setProgressBar(id, 1000, permille, false)
    if (Build.VERSION.SDK_INT < 31) return
    rv.setColorStateList(id, "setProgressTintList", android.content.res.ColorStateList.valueOf(style.numbersColor()))
    rv.setColorStateList(
        id, "setProgressBackgroundTintList",
        android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(style.textColor, 0x33)),
    )
}

/** The thin line between the columns of a wide layout, in the text colour. */
internal fun WidgetRenderer.columnRule(rv: RemoteViews, id: Int, style: WidgetStyle) =
    rv.setInt(id, "setBackgroundColor", ColorUtils.setAlphaComponent(style.textColor, 0x40))

/**
 * The filled eight-point seal of the approved atlas (2026-12-02), [sizeDp] square: a star in
 * [jade] edged darker, a gold petal on each point and an octagon heart. Drawn in the atlas's
 * 128 units.
 */
internal fun WidgetRenderer.sealBitmap(ctx: Context, sizeDp: Int, jade: Int, gold: Int): Bitmap {
    // Capped: it travels in the widget's RemoteViews with the ornament's bitmaps, and a large
    // one can make the launcher drop the update (384 px ≈ 0.6 MB; fitCenter scales it).
    val px = (sizeDp * ctx.resources.displayMetrics.density).toInt().coerceIn(16, 384)
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.scale(px / 128f, px / 128f)
    val metal = ColorUtils.blendARGB(gold, 0xFFFFE3A3.toInt(), 0.45f)
    val edge = ColorUtils.blendARGB(jade, 0xFF0F3F3B.toInt(), 0.3f)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    fun shape(p: android.graphics.Path, inside: Int?, rim: Int, width: Float, alpha: Int = 255) {
        if (inside != null) { fill.color = inside; c.drawPath(p, fill) }
        line.color = rim; line.alpha = alpha; line.strokeWidth = width; c.drawPath(p, line)
    }
    shape(ZelligeArt.star(64f, 64f, 8, 62f, 46f), edge, edge, 1.2f)
    shape(ZelligeArt.star(64f, 64f, 8, 59.8f, 44.4f), jade, metal, 1.35f)
    val petal = ZelligeArt.svg("M64 7Q65 12 68.4 16.4Q66 17.8 64 20.6Q62 17.8 59.6 16.4Q63 12 64 7Z")
    val vein = ZelligeArt.svg("M64 11.9v5.2")
    val curls = ZelligeArt.svg("M46.5 22.2Q50.8 22.8 55.6 20.6M72.4 20.6Q77.2 22.8 81.5 22.2")
    for (i in 0 until 8) {
        c.save()
        c.rotate(45f * i, 64f, 64f)
        fill.color = metal
        c.drawPath(petal, fill)
        shape(vein, null, edge, 0.95f)
        shape(curls, null, metal, 0.9f, 204)
        c.restore()
    }
    val heart = ZelligeArt.octagon(64f, 64f, 39.8f)
    shape(heart, jade, edge, 2f)
    shape(heart, null, android.graphics.Color.WHITE, 0.7f, 122)
    return bmp
}

/** The ornament strip under a widget's title, 10 dp tall (see [waveStrip]). */
private fun WidgetRenderer.starStrip(ctx: Context, wDp: Int, color: Int): Bitmap = waveStrip(ctx, wDp, 10, color)

/** The same strip, 9 dp tall, for «تصاميم مِئذنة». */
internal fun WidgetRenderer.zelligeStrip(ctx: Context, wDp: Int, color: Int): Bitmap = waveStrip(ctx, wDp, 9, color)

/**
 * The widget title strip the user drew (2026-12-02, `art/widget-strip.svg`): two waves crossing
 * each other on each side, a seed then two pearls on their humps, a leaf where they end, and an
 * eight-point star of two rounded squares in the middle. In the drawing's units (7 tall); each
 * side has as many whole humps as fit, so nothing is ever cut at the ends.
 */
private fun WidgetRenderer.waveStrip(ctx: Context, wDp: Int, hDp: Int, color: Int): Bitmap {
    val d = ctx.resources.displayMetrics.density
    val w = (wDp.coerceAtLeast(40) * d).toInt()
    val h = (hDp * d).toInt().coerceAtLeast(4)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val s = h / 7f
    c.scale(s, s)
    val width = w / s
    val cx = width / 2
    c.translate(0f, 3.5f)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    val hump = 7.812f
    val leaf = 4.53f
    // As many whole humps as fit (none on a very narrow strip, where only the star and, if
    // they fit, the leaves show), so nothing runs past the ends.
    val humps = ((cx - 5.1f - leaf - 1f) / hump).toInt().coerceAtLeast(0)
    val leaves = cx >= 5.1f + leaf + 0.5f
    val length = humps * hump
    val leafPath = android.graphics.Path().apply {
        moveTo(0f, 0f)
        cubicTo(1.08f, -0.01f, 1.42f, -0.82f, 2.42f, -0.82f)
        cubicTo(3.32f, -0.82f, 4.02f, -0.23f, 4.39f, -0.08f)
        quadTo(4.53f, 0f, 4.39f, 0.08f)
        cubicTo(4.02f, 0.23f, 3.32f, 0.82f, 2.42f, 0.82f)
        cubicTo(1.42f, 0.82f, 1.08f, 0.01f, 0f, 0f)
        close()
    }
    for (side in intArrayOf(1, -1)) {
        c.save()
        c.translate(cx + side * 5.1f, 0f)
        c.scale(side.toFloat(), 1f)
        line.strokeWidth = 0.74f
        for (first in floatArrayOf(1f, -1f)) {
            val wave = android.graphics.Path().apply { moveTo(0f, 0f) }
            for (i in 0 until humps) {
                val x = i * hump
                val y = if (i % 2 == 0) first else -first
                wave.cubicTo(x + 1.302f, 0.97f * y, x + 2.604f, 1.94f * y, x + 3.906f, 1.94f * y)
                wave.cubicTo(x + 5.208f, 1.94f * y, x + 6.51f, 0.97f * y, x + hump, 0f)
            }
            if (humps > 0) c.drawPath(wave, line)
        }
        for (i in 0 until humps) {
            val x = 3.906f + i * hump
            if (i % 3 == 0) c.drawOval(x - 0.97f, -0.57f, x + 0.97f, 0.57f, fill) else c.drawCircle(x, 0f, 0.51f, fill)
        }
        c.translate(length, 0f)
        if (leaves) c.drawPath(leafPath, fill)
        c.restore()
    }
    // The star: two rounded squares a quarter turn apart, a small turned square at its heart.
    line.strokeWidth = 0.58f
    val square = android.graphics.RectF(-2.04f, -2.04f, 2.04f, 2.04f)
    c.translate(cx, 0f)
    c.drawRoundRect(square, 0.34f, 0.34f, line)
    c.rotate(45f)
    c.drawRoundRect(square, 0.34f, 0.34f, line)
    c.drawRoundRect(android.graphics.RectF(-0.66f, -0.66f, 0.66f, 0.66f), 0.23f, 0.23f, fill)
    return bmp
}

/**
 * The wait from adhan to iqama as a thin rounded bar: [done] (0..1) filled in [fill] from the
 * start side (the right in Arabic and Urdu, [fromRight]), the rest a faint track of [ink].
 */
internal fun WidgetRenderer.iqamaBar(ctx: Context, wDp: Int, done: Float, fill: Int, ink: Int, fromRight: Boolean): android.graphics.Bitmap {
    val d = ctx.resources.displayMetrics.density
    val w = ((wDp - 32) * d).toInt().coerceAtLeast(8)
    val h = (5 * d).toInt().coerceAtLeast(2)
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val r = h / 2f
    p.color = ColorUtils.setAlphaComponent(ink, 0x40)
    c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, p)
    p.color = fill
    val filled = (w * done).coerceAtLeast(h.toFloat())
    if (fromRight) c.drawRoundRect(w - filled, 0f, w.toFloat(), h.toFloat(), r, r, p)
    else c.drawRoundRect(0f, 0f, filled, h.toFloat(), r, r, p)
    return bmp
}

/**
 * «شريط التقدم»: the prayer that passed at the bar's start, the next one at its end (in the
 * accent), and the bar under them, filled by [done] from the start — the right in Arabic and
 * Urdu. Returns the picture and its height in dp. [sp] is the names' size; [face] their font;
 * [outline] the line round their letters in dp (0 = none), as [WidgetOutline] draws the other texts'.
 */
internal fun WidgetRenderer.progressBar(
    ctx: Context, wDp: Int, done: Float, fill: Int, ink: Int,
    prevName: String, nextName: String, sp: Float, face: Typeface?,
    outline: Int = 0, outlineColor: Int = 0,
): Pair<android.graphics.Bitmap, Float> {
    val d = ctx.resources.displayMetrics.density
    val line = outline * d
    val w = ((wDp - 32) * d).toInt().coerceAtLeast(8)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    p.typeface = face ?: Typeface.DEFAULT
    p.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, ctx.resources.displayMetrics)
    val fm = p.fontMetrics
    val textH = fm.descent - fm.ascent + 2 * line
    val gap = 3 * d
    val barH = (5 * d).coerceAtLeast(2f)
    val h = (textH + gap + barH).toInt() + 1
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val rtl = L.rtl
    val baseline = line - fm.ascent
    // Each name keeps to its own half, shortened with «…» if the widget is narrow.
    val half = w / 2f - 4 * d - 2 * line
    fun fit(s: String) = android.text.TextUtils.ellipsize(s, android.text.TextPaint(p), half, android.text.TextUtils.TruncateAt.END).toString()
    fun name(s: String, color: Int, atRight: Boolean) {
        val x = if (atRight) w - p.measureText(s) - line else line
        if (line > 0) {
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeJoin = android.graphics.Paint.Join.ROUND
            p.strokeWidth = line * 2
            p.color = outlineColor
            c.drawText(s, x, baseline, p)
            p.style = android.graphics.Paint.Style.FILL
        }
        p.color = color
        c.drawText(s, x, baseline, p)
    }
    p.isFakeBoldText = false
    name(fit(prevName), ink, atRight = rtl)
    p.isFakeBoldText = face == null
    name(fit(nextName), fill, atRight = !rtl)
    val top = textH + gap
    val r = barH / 2f
    p.color = ColorUtils.setAlphaComponent(ink, 0x40)
    c.drawRoundRect(0f, top, w.toFloat(), top + barH, r, r, p)
    p.color = fill
    val filled = (w * done).coerceAtLeast(barH)
    if (rtl) c.drawRoundRect(w - filled, top, w.toFloat(), top + barH, r, r, p)
    else c.drawRoundRect(0f, top, filled, top + barH, r, r, p)
    return bmp to h / d
}
