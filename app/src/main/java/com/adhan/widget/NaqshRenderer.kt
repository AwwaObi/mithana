package com.adhan.widget

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.min

/**
 * Draws the «نقش» widget as one picture: a huge clock that fades towards its foot, the day's name
 * written large over its lower half (cut out of the clock by a thin margin so it always reads),
 * and a small line near the top and the bottom edges. Its own design, in free fonts (Lalezar for
 * the time, the chosen Arabic face for the day). Every part's colour, size, place and visibility
 * comes from [WidgetStyle]; the 936 × 525 frame below is scaled to fit the widget.
 */
object NaqshRenderer {
    private const val FRAME_W = 936f
    private const val FRAME_H = 525f
    private const val CLOCK_SIZE = 360f
    private const val CLOCK_Y = -40f
    private const val DAY_WIDTH = 740f
    private const val DAY_Y = 88f
    // «خط مئذنة الثاني»: the height of its 608-unit box (the letters fill about its middle 60%).
    private const val MIDHANA_H = 300f
    private const val LINE_Y = 239f
    private const val LINE_SIZE = 34f

    /** The two small lines are never smaller than this (dp) at their usual size, however small the widget. */
    private const val LINE_MIN_DP = 11f

    /** What is left of the clock's ink at its foot, over a wallpaper or a photo (on a plain card it fades to a twelfth). */
    private const val FOOT_ON_PICTURE = 0.4f

    /**
     * The colour everything follows unless given its own: the wallpaper's main colour (as the
     * preset's «dynamic» switch), else the widget's text colour. With the colours of the time of day
     * the text's is that colour, and it wins.
     */
    fun mainColor(ctx: Context, style: WidgetStyle): Int {
        if (style.naqshDynamic && !style.showTimeColors && Build.VERSION.SDK_INT >= 27) {
            runCatching {
                WallpaperManager.getInstance(ctx).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
            }.getOrNull()?.let { wall ->
                val c = wall or 0xFF000000.toInt()
                // On a solid background of about the same shade the wallpaper's colour would vanish
                // (navy on the night widget): then the text colour is used instead.
                val solid = style.bgType == WidgetStyle.BG_SOLID && style.opacity >= 40
                val clash = solid && ColorUtils.calculateContrast(c, style.color1 or 0xFF000000.toInt()) < 2.2
                return if (clash) style.textColor else c
            }
        }
        return style.textColor
    }

    /** Whether the wallpaper or a photo shows behind the text: light in one place, dark in the next. */
    internal fun onPicture(style: WidgetStyle) = style.bgType == WidgetStyle.BG_IMAGE || style.opacity < 50

    /** A dark edge for light [ink], a light one for dark: the text stands out wherever the picture is like it. */
    internal fun halo(ink: Int, alpha: Int): Int =
        ColorUtils.setAlphaComponent(if (ColorUtils.calculateLuminance(ink or 0xFF000000.toInt()) > 0.3) Color.BLACK else Color.WHITE, alpha)

    /** Over a picture, with no shadow of the user's own: the clock and the day take a soft edge. */
    private fun edged(style: WidgetStyle) = onPicture(style) && style.naqshGlow <= 0

    /** Paints [halo] round the letters only, never behind them: a part that fades still has its shape. */
    private fun edgePaint(from: Paint, ink: Int, weight: Float, reach: Float) = Paint(from).apply {
        shader = null
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = weight
        color = halo(ink, 0xA0)
        maskFilter = BlurMaskFilter(reach, BlurMaskFilter.Blur.OUTER)
    }

    /**
     * The soft shape in [color] of what [draw] draws inside [box]: a blur does nothing to a picture
     * drawn straight on a canvas, so its shape is taken first.
     */
    private fun softShape(canvas: Canvas, box: RectF, reach: Float, color: Int, draw: (Canvas, RectF) -> Unit) {
        val w = kotlin.math.ceil(box.width()).toInt()
        val h = kotlin.math.ceil(box.height()).toInt()
        if (w <= 0 || h <= 0 || reach <= 0f) return
        val shape = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(shape).let { c -> c.translate(-box.left, -box.top); draw(c, box) }
        val at = IntArray(2)
        val soft = shape.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(reach, BlurMaskFilter.Blur.NORMAL) }, at)
        canvas.drawBitmap(soft, box.left + at[0], box.top + at[1], Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    private fun withAlpha(color: Int, percent: Int) =
        ColorUtils.setAlphaComponent(color, Color.alpha(color) * percent.coerceIn(0, 100) / 100)

    /** The picture's size and the preset frame in it (shared by drawing and the editor's handles). */
    private class Frame(val w: Int, val h: Int, val density: Float, val margin: Float, val unit: Float) {
        val cx get() = w / 2f
        val cy get() = h / 2f
        fun y(frameY: Float, offsetPercent: Int) = cy + (frameY + offsetPercent * FRAME_H / 100f) * unit
        fun x(offsetPercent: Int) = cx + offsetPercent * FRAME_W / 100f * unit
    }

    private fun frame(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): Frame {
        // Drawn at up to twice the dp size: sharp on any screen, and light enough for a widget.
        val density = min(ctx.resources.displayMetrics.density, 2.5f) * (BackgroundRenderer.detail.get() ?: 1f)
        val w = (wDp * density).toInt().coerceAtLeast(1)
        val h = (hDp * density).toInt().coerceAtLeast(1)
        // Everything stays inside the widget's border with a little room, clear of its corners.
        val margin = (style.borderDp.coerceAtLeast(0) + 4) * density
        // The preset's frame, centred and scaled to fit, then the user's overall size.
        val unit = min((w - 2 * margin) / FRAME_W, (h - 2 * margin) / FRAME_H).coerceAtLeast(0.01f) *
            style.naqshScale.coerceIn(40, 160) / 100f
        return Frame(w, h, density, margin, unit)
    }

    enum class Part { TOP, CLOCK, DAY, BOTTOM }

    /** The part shown nearest a tap at [y] (0 top … 1 bottom of the picture), wherever it was moved; null with none shown. */
    fun partAt(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, y: Float): Part? {
        val f = frame(ctx, style, wDp, hDp)
        fun part(p: Part, shown: Boolean, at: Float, offset: Int, half: Float) =
            if (shown) Triple(p, f.y(at, offset), half * f.unit) else null
        return listOfNotNull(
            part(Part.TOP, style.showNaqshNext, -LINE_Y, style.naqshTopOffset, LINE_SIZE),
            part(Part.CLOCK, style.naqshClockShow, CLOCK_Y - 20f, style.naqshClockOffset, CLOCK_SIZE * 0.33f * style.naqshClockSize / 100f),
            part(Part.DAY, style.naqshDayShow, DAY_Y, style.naqshDayOffset, 95f * style.naqshDaySize / 100f),
            part(Part.BOTTOM, style.showNaqshDetails, LINE_Y, style.naqshBottomOffset, LINE_SIZE),
        ).minWithOrNull(compareBy({ (_, at, half) -> (kotlin.math.abs(y * f.h - at) - half).coerceAtLeast(0f) }, { (_, at, half) -> kotlin.math.abs(y * f.h - at) / half }))?.first
    }

    fun render(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, now: Long = System.currentTimeMillis()): Bitmap {
        val f = frame(ctx, style, wDp, hDp)
        val density = f.density
        val w = f.w
        val h = f.h
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val margin = f.margin
        val corner = BackgroundRenderer.radiusPx(ctx, style) / ctx.resources.displayMetrics.density * density
        val unit = f.unit
        val cx = f.cx
        fun y(frameY: Float, offsetPercent: Int) = f.y(frameY, offsetPercent)
        fun x(offsetPercent: Int) = f.x(offsetPercent)

        val loc = AppPrefs.location(ctx)
        val today = LocalDate.now(loc.zoneId)
        val main = mainColor(ctx, style)
        val clockColor = withAlpha(if (style.naqshClockColor != 0) style.naqshClockColor else main, style.naqshClockAlpha)
        val dayColor = withAlpha(if (style.naqshDayColor != 0) style.naqshDayColor else main, style.naqshDayAlpha)
        val lineColor = withAlpha(if (style.naqshLinesColor != 0) style.naqshLinesColor else main, style.naqshLinesAlpha)
        val iconColor = withAlpha(if (style.naqshIconColor != 0) style.naqshIconColor else style.accentColor, style.naqshLinesAlpha)
        // The line round the letters and digits (0 = none), in px of this picture.
        val outline = if (style.textOutline > 0) style.textOutline.coerceIn(1, 5) * density else 0f

        val drawClock = { knock: Boolean -> if (style.naqshClockShow) drawClock(ctx, canvas, style, now, x(style.naqshClockX), y(CLOCK_Y, style.naqshClockOffset), unit, clockColor, knock, margin, outline) }
        val drawDay = { knock: Boolean -> if (style.naqshDayShow) drawDay(ctx, canvas, style, today, x(style.naqshDayX), y(DAY_Y, style.naqshDayOffset), unit, dayColor, knock, margin, outline) }
        // The day lies over the clock (or under it); whichever is on top is cut out of the other.
        if (style.naqshDayOnTop) { drawClock(false); drawDay(style.naqshKnockout) } else { drawDay(false); drawClock(style.naqshKnockout) }

        val lineSize = maxOf(LINE_SIZE * unit, LINE_MIN_DP * density) * style.naqshLinesSize.coerceIn(40, 250) / 100f
        val font = FontCatalog.byKey(WidgetRenderer.fontKey(ctx, style))
            ?.let { runCatching { ResourcesCompat.getFont(ctx, it.font) }.getOrNull() }
        val lineFace = Typeface.create(font ?: Typeface.DEFAULT, Typeface.BOLD)
        if (style.showNaqshNext) {
            drawLine(ctx, canvas, style, topLine(ctx, style, now), cx, y(-LINE_Y, style.naqshTopOffset), lineSize, lineFace, lineColor, iconColor, margin, corner, outline)
        }
        if (style.showNaqshDetails) {
            val parts = bottomLine(ctx, style, today)
            if (parts.isNotEmpty()) {
                drawLine(ctx, canvas, style, parts, cx, y(LINE_Y, style.naqshBottomOffset), lineSize, lineFace, lineColor, iconColor, margin, corner, outline)
            }
        }
        return bmp
    }

    /** The time in the chosen display face (Lalezar at first), narrowed into a tall poster figure, filled and/or outlined, fading towards its foot. */
    private fun drawClock(ctx: Context, canvas: Canvas, style: WidgetStyle, now: Long, cx: Float, cy: Float, unit: Float, color: Int, knockout: Boolean, margin: Float, outline: Float = 0f) {
        val pattern = when (style.naqshTimeFormat) {
            WidgetStyle.NAQSH_TIME_12_SHORT -> "h:mm"
            WidgetStyle.NAQSH_TIME_24 -> "HH:mm"
            else -> "hh:mm"
        }
        val text = WidgetRenderer.convertDigits(
            DateTimeFormatter.ofPattern(pattern, java.util.Locale.ROOT)
                .format(Instant.ofEpochMilli(now).atZone(AppPrefs.location(ctx).zoneId)),
            style.digits,
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = NaqshFonts.clockTypeface(ctx, style.naqshClockFont)
            textAlign = Paint.Align.CENTER
            textSize = CLOCK_SIZE * unit * style.naqshClockSize.coerceIn(30, 250) / 100f
            textScaleX = style.naqshClockWidth.coerceIn(40, 250) / 100f
            letterSpacing = style.naqshClockSpacing.coerceIn(-30, 60) / 100f
        }
        // Never wider than the widget.
        val maxWidth = (canvas.width - 2 * margin)
        val width = paint.measureText(text) + weightPx(paint, style.naqshClockWeight, style.naqshClockInk)
        if (width > maxWidth) paint.textSize *= maxWidth / width
        val fm = paint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        val top = baseline + fm.ascent * 0.72f  // digits sit below the font's full ascent
        val bottom = baseline + fm.descent * 0.2f
        val fade = style.naqshClockFade.coerceIn(0, 100) / 100f
        val foot = if (onPicture(style)) (Color.alpha(color) * FOOT_ON_PICTURE).toInt() else Color.alpha(color) / 12
        paint.shader = if (fade <= 0f) null else LinearGradient(
            0f, top, 0f, bottom,
            intArrayOf(color, color, ColorUtils.setAlphaComponent(color, foot)),
            floatArrayOf(0f, (1f - fade).coerceIn(0f, 0.95f), 1f),
            Shader.TileMode.CLAMP,
        )
        paint.color = color
        val weight = weightPx(paint, style.naqshClockWeight, style.naqshClockInk)
        if (knockout) knockOut(canvas, text, cx, baseline, paint, style.naqshKnockGap, weight)
        glow(canvas, text, cx, baseline, paint, style.naqshGlow, weight)
        if (edged(style)) canvas.drawText(text, cx, baseline, edgePaint(paint, color, weight, paint.textSize * 0.045f))
        outlineText(canvas, text, cx, baseline, paint, weight + inkStroke(paint, style.naqshClockInk, style.naqshClockStroke), outline, style.outlineColorFor(WidgetStyle.OUTLINE_CLOCK), hollow = style.naqshClockInk == WidgetStyle.INK_STROKE)
        ink(canvas, text, cx, baseline, paint, style.naqshClockInk, style.naqshClockStroke, weight)
    }

    /** The day's name, written in the chosen Arabic face (bold), as wide as the clock above it. */
    private fun drawDay(ctx: Context, canvas: Canvas, style: WidgetStyle, today: LocalDate, cx: Float, cy: Float, unit: Float, color: Int, knockout: Boolean, margin: Float, outline: Float = 0f) {
        val scale = style.naqshDaySize.coerceIn(30, 250) / 100f
        if (style.naqshDayFont == NaqshFonts.HAND) {
            drawHandDay(ctx, canvas, style, today, cx, cy, unit, scale, color, knockout, margin, outline)
            return
        }
        if (style.naqshDayFont == Midhana2.KEY) {
            drawMidhanaDay(ctx, canvas, style, today, cx, cy, unit, scale, color, knockout, margin, outline)
            return
        }
        val text = PrayerRepo.dayName(today)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(NaqshFonts.typeface(ctx, style.naqshDayFont), Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            this.color = color
            textSize = 220f * unit * scale
            textScaleX = style.naqshDayWidth.coerceIn(40, 250) / 100f
        }
        val maxWidth = min(DAY_WIDTH * unit * scale * paint.textScaleX, (canvas.width - 2 * margin))
        val width = paint.measureText(text) + weightPx(paint, style.naqshDayWeight, style.naqshDayInk)
        if (width > maxWidth) paint.textSize *= maxWidth / width
        val baseline = cy - (paint.ascent() + paint.descent()) / 2f
        val weight = weightPx(paint, style.naqshDayWeight, style.naqshDayInk)
        if (knockout) knockOut(canvas, text, cx, baseline, paint, style.naqshKnockGap, weight)
        glow(canvas, text, cx, baseline, paint, style.naqshGlow, weight)
        if (edged(style)) canvas.drawText(text, cx, baseline, edgePaint(paint, color, weight, paint.textSize * 0.06f))
        outlineText(canvas, text, cx, baseline, paint, weight + inkStroke(paint, style.naqshDayInk, style.naqshDayStroke), outline, style.outlineColorFor(WidgetStyle.OUTLINE_DAY), hollow = style.naqshDayInk == WidgetStyle.INK_STROKE)
        ink(canvas, text, cx, baseline, paint, style.naqshDayInk, style.naqshDayStroke, weight)
    }

    /**
     * The day's name as drawn by hand for the app: the picture in the day's colour, as tall as the
     * font would be and as wide as the width setting makes it (never wider than the widget). The
     * cut from the clock follows the letters' own outline.
     */
    private fun drawHandDay(
        ctx: Context, canvas: Canvas, style: WidgetStyle, today: LocalDate,
        cx: Float, cy: Float, unit: Float, scale: Float, color: Int, knockout: Boolean, margin: Float, outline: Float,
    ) {
        val pictureId = NaqshFonts.handPicture(today.dayOfWeek)
        val picture = android.graphics.BitmapFactory.decodeResource(ctx.resources, pictureId) ?: return
        val factor = style.naqshDayWidth.coerceIn(40, 250) / 100f
        // Wider: the joins between the letters grow (kashida), the letters keep their drawn shape.
        val bmp = if (factor > 1.01f) HandKashida.stretch(picture, factor, pictureId) else picture
        var h = 190f * unit * scale
        var w = h * bmp.width / bmp.height * (if (bmp === picture) factor else 1f)
        val maxWidth = min(DAY_WIDTH * unit * scale * style.naqshDayWidth.coerceIn(40, 250) / 100f, (canvas.width - 2 * margin))
        if (w > maxWidth) { h *= maxWidth / w; w = maxWidth }
        val dst = android.graphics.RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (knockout) {
            // The letters' shape stamped round in a small circle clears a margin that follows them.
            val gap = h * style.naqshKnockGap.coerceIn(1, 25) / 200f
            val cut = Paint(paint).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
            for (i in 0 until 16) {
                val a = Math.PI * 2 * i / 16
                val r = android.graphics.RectF(dst)
                r.offset((Math.cos(a) * gap).toFloat(), (Math.sin(a) * gap).toFloat())
                canvas.drawBitmap(bmp, null, r, cut)
            }
            canvas.drawBitmap(bmp, null, dst, cut)
        }
        if (style.naqshGlow > 0) {
            val r = RectF(dst).apply { offset(0f, h * 0.025f) }
            softShape(canvas, r, h * 0.05f, Color.argb(style.naqshGlow.coerceIn(0, 100) * 150 / 100, 0, 0, 0)) { c, b -> c.drawBitmap(bmp, null, b, paint) }
        }
        if (edged(style)) {
            softShape(canvas, dst, h * 0.05f, halo(color, 0xA0)) { c, b -> c.drawBitmap(bmp, null, b, paint) }
        }
        // The outline: the picture stamped round its edge in the outline colour, under the letters.
        if (outline > 0f) {
            val reach = h * style.naqshDayWeight.coerceIn(0, 20) / 400f + outline
            val line = Paint(paint).apply { colorFilter = android.graphics.PorterDuffColorFilter(style.outlineColorFor(WidgetStyle.OUTLINE_DAY), PorterDuff.Mode.SRC_IN) }
            for (i in 0 until 16) {
                val a = Math.PI * 2 * i / 16
                val r = android.graphics.RectF(dst)
                r.offset((Math.cos(a) * reach).toFloat(), (Math.sin(a) * reach).toFloat())
                canvas.drawBitmap(bmp, null, r, line)
            }
        }
        paint.colorFilter = android.graphics.PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        // Extra weight: the picture stamped round its own edge, like the fonts' extra stroke.
        val weight = h * style.naqshDayWeight.coerceIn(0, 20) / 400f
        if (weight > 0f) {
            for (i in 0 until 12) {
                val a = Math.PI * 2 * i / 12
                val r = android.graphics.RectF(dst)
                r.offset((Math.cos(a) * weight).toFloat(), (Math.sin(a) * weight).toFloat())
                canvas.drawBitmap(bmp, null, r, paint)
            }
        }
        canvas.drawBitmap(bmp, null, dst, paint)
        // Only the freshly decoded picture is ours to free: a widened one is kept by HandKashida
        // for the next update, and freeing it made the next drawing crash.
        picture.recycle()
    }

    /** The box of «خط مئذنة الثاني» (px of the picture): as wide as its joins make it, never wider than the widget. */
    private fun midhanaBox(ctx: Context, style: WidgetStyle, today: LocalDate, cx: Float, cy: Float, unit: Float, scale: Float, margin: Float, canvasW: Int): RectF {
        val catalog = Midhana2.catalog(ctx)
        val day = catalog.days.getValue(Midhana2.dayId(today.dayOfWeek))
        var h = MIDHANA_H * unit * scale
        var w = h * Midhana2.width(day, style.naqshDayWidth.toFloat()) / catalog.height
        val maxWidth = canvasW - 2 * margin
        if (w > maxWidth) { h *= maxWidth / w; w = maxWidth }
        return RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }

    /**
     * The day in «خط مئذنة الثاني»: its paths widened at the joins only, filled in the day's
     * colour, then the pen's grain over the finished shape. Cut from the clock, outline, glow and
     * extra weight follow the letters' own outline.
     */
    private fun drawMidhanaDay(
        ctx: Context, canvas: Canvas, style: WidgetStyle, today: LocalDate,
        cx: Float, cy: Float, unit: Float, scale: Float, color: Int, knockout: Boolean, margin: Float, outline: Float,
    ) {
        val catalog = Midhana2.catalog(ctx)
        val day = catalog.days.getValue(Midhana2.dayId(today.dayOfWeek))
        val box = midhanaBox(ctx, style, today, cx, cy, unit, scale, margin, canvas.width)
        val h = box.height()
        val weight = h * style.naqshDayWeight.coerceIn(0, 20) / 600f
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        if (weight > 0f) {
            ink.style = Paint.Style.FILL_AND_STROKE
            ink.strokeWidth = weight * 2
            ink.strokeJoin = Paint.Join.ROUND
        }
        Midhana2.draw(ctx, canvas, day, style.naqshDayWidth.toFloat(), box.left, box.top, h, ink, style.naqshDayTexture) { shape ->
            if (knockout) {
                val gap = h * style.naqshKnockGap.coerceIn(1, 25) / 300f
                canvas.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL_AND_STROKE
                    strokeWidth = (gap + weight) * 2
                    strokeJoin = Paint.Join.ROUND
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                })
            }
            if (style.naqshGlow > 0) {
                canvas.drawPath(shape, Paint(ink).apply {
                    shader = null
                    this.color = Color.argb(style.naqshGlow.coerceIn(0, 100) * 150 / 100, 0, 0, 0)
                    maskFilter = android.graphics.BlurMaskFilter(h * 0.03f, android.graphics.BlurMaskFilter.Blur.NORMAL)
                })
            }
            if (edged(style)) canvas.drawPath(shape, edgePaint(ink, color, weight * 2, h * 0.03f))
            if (outline > 0f) {
                canvas.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL_AND_STROKE
                    strokeWidth = (weight + outline) * 2
                    strokeJoin = Paint.Join.ROUND
                    this.color = style.outlineColorFor(WidgetStyle.OUTLINE_DAY)
                })
            }
        }
    }

    /**
     * For the editor's width handles: where the day in «خط مئذنة الثاني» sits, as fractions of the
     * widget's picture, with the name's unwidened width (for 100%) in the same fractions; null
     * when the day isn't drawn in that font.
     */
    fun midhanaDayBox(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int): Pair<RectF, Float>? {
        if (style.naqshDayFont != Midhana2.KEY || !style.naqshDayShow) return null
        val f = frame(ctx, style, wDp, hDp)
        val today = LocalDate.now(AppPrefs.location(ctx).zoneId)
        val scale = style.naqshDaySize.coerceIn(30, 250) / 100f
        val box = midhanaBox(ctx, style, today, f.x(style.naqshDayX), f.y(DAY_Y, style.naqshDayOffset), f.unit, scale, f.margin, f.w)
        val catalog = Midhana2.catalog(ctx)
        val day = catalog.days.getValue(Midhana2.dayId(today.dayOfWeek))
        // From the name's own height, not the box's: a box held to the widget's width is shorter,
        // and the drag would then move faster than the finger.
        val base = MIDHANA_H * f.unit * scale * day.baseWidth / catalog.height
        return RectF(box.left / f.w, box.top / f.h, box.right / f.w, box.bottom / f.h) to base / f.w
    }

    /**
     * The «المكان (يمين / يسار)» value that puts the day's centre at [centerFraction] of the
     * picture's width; null past the setting's range (-40…40), where the name can't go.
     */
    fun dayXFor(ctx: Context, style: WidgetStyle, wDp: Int, hDp: Int, centerFraction: Float): Int? {
        val f = frame(ctx, style, wDp, hDp)
        return Math.round((centerFraction * f.w - f.cx) / (FRAME_W / 100f * f.unit)).takeIf { it in -40..40 }
    }

    /** The width the ink already reaches past the letters' edge: its outline stroke, if drawn. */
    private fun inkStroke(paint: Paint, ink: Int, strokePercent: Int) =
        if (ink == WidgetStyle.INK_FILL) 0f else (strokePercent * paint.textSize / 100f).coerceAtLeast(1f)

    /** The line round [text] in [color], [outline] px past the ink (which already reaches [reach] wide). */
    private fun outlineText(canvas: Canvas, text: String, x: Float, baseline: Float, paint: Paint, reach: Float, outline: Float, color: Int, hollow: Boolean = false) {
        if (outline <= 0f) return
        val p = Paint(paint).apply {
            shader = null
            clearShadowLayer()
            // Hollow (outline-only) ink keeps its inside clear.
            style = if (hollow) Paint.Style.STROKE else Paint.Style.FILL_AND_STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = reach + 2 * outline
            this.color = color
        }
        canvas.drawText(text, x, baseline, p)
    }

    /** The extra stroke that makes a face heavier: [weight] 0–20, in two-hundredths of its size. */
    /** Extra thickness; none for an outline alone ([ink]), whose own thickness decides. */
    private fun weightPx(paint: Paint, weight: Int, ink: Int) =
        if (ink == WidgetStyle.INK_STROKE) 0f else paint.textSize * weight.coerceIn(0, 20) / 200f

    /** A soft shadow under the big text, [percent] 0–100 of its strength; the text itself is drawn next. */
    private fun glow(canvas: Canvas, text: String, x: Float, baseline: Float, paint: Paint, percent: Int, weight: Float) {
        if (percent <= 0) return
        val p = Paint(paint).apply {
            shader = null
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = weight
            // Nearly invisible ink: only its shadow shows.
            color = Color.argb(1, 0, 0, 0)
            setShadowLayer(textSize * 0.06f, 0f, textSize * 0.025f, Color.argb(percent.coerceIn(0, 100) * 200 / 100, 0, 0, 0))
        }
        canvas.drawText(text, x, baseline, p)
    }

    /**
     * Clears a thin margin around [text] from what is already drawn, so a word laid over the other
     * part stands apart from it instead of blending into it.
     */
    private fun knockOut(canvas: Canvas, text: String, x: Float, baseline: Float, paint: Paint, gap: Int, weight: Float) {
        val cut = Paint(paint).apply {
            shader = null
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = paint.textSize * gap.coerceIn(1, 25) / 100f + weight
            strokeJoin = Paint.Join.ROUND
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        canvas.drawText(text, x, baseline, cut)
    }

    private fun ink(canvas: Canvas, text: String, x: Float, baseline: Float, paint: Paint, ink: Int, strokePercent: Int, weight: Float = 0f) {
        val stroke = (strokePercent * paint.textSize / 100f).coerceAtLeast(1f)
        if (ink != WidgetStyle.INK_STROKE) {
            // Extra weight: the fill grows by a stroke of the same ink round its edges.
            paint.style = if (weight > 0f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
            paint.strokeWidth = weight
            paint.strokeJoin = Paint.Join.ROUND
            canvas.drawText(text, x, baseline, paint)
        }
        if (ink != WidgetStyle.INK_FILL) {
            paint.style = Paint.Style.STROKE
            // Outline-only ink is as thick as its own setting says: the weight is the fill's.
            paint.strokeWidth = stroke
            canvas.drawText(text, x, baseline, paint)
        }
    }

    /** One piece of a line: text, an icon drawn in the icon colour, or an emoji in its own colours. */
    private sealed class Piece {
        class Text(val text: String) : Piece()
        class Icon(val res: Int) : Piece()
        /** A picture in its own colours (the weather icon). */
        class Image(val res: Int) : Piece()
        object Bar : Piece()
    }

    /** The line above the clock: the next prayer and its time (or what is left), where the alarm was. */
    private fun topLine(ctx: Context, style: WidgetStyle, now: Long): List<Piece> {
        val next = PrayerRepo.next(ctx, now)
        val name = PrayerRepo.name(next.index, next.date)
        val text = if (style.naqshNextMode == WidgetStyle.NAQSH_NEXT_LEFT) {
            val minutes = ((next.millis - now) / 60_000L).coerceAtLeast(0)
            val left = if (minutes >= 60) "%d:%02d".format(java.util.Locale.ENGLISH, minutes / 60, minutes % 60) else t("{0} د", minutes)
            t("{0} بعد {1}", name, left)
        } else {
            "${name} ${PrayerRepo.formatTime(ctx, next.millis, withAmPm = style.naqshAmPm)}"
        }
        return listOf(Piece.Icon(R.drawable.ic_nav_alerts), Piece.Text(WidgetRenderer.convertDigits(text, style.digits)))
    }

    /** The line under the clock, read from the start side: weather, date | Hijri date, place. */
    private fun bottomLine(ctx: Context, style: WidgetStyle, today: LocalDate): List<Piece> {
        val loc = AppPrefs.location(ctx)
        val out = mutableListOf<Piece>()
        // Nothing until the first report: an empty «—°» says less than leaving it out.
        if (style.showNaqshWeather) WeatherRepo.cached(ctx)?.let { w ->
            out += Piece.Image(WeatherRepo.icon(ctx, w.code))
            out += Piece.Text(WidgetRenderer.convertDigits("${w.temp}°", style.digits))
        }
        val dates = mutableListOf<String>()
        if (style.showNaqshDate) dates += DateTimeFormatter.ofPattern("d MMMM yyyy", PrayerRepo.AR).format(today)
        if (style.showNaqshHijri) {
            val p = Hijri.parts(today, loc.zoneId)
            val year = Hijri.year(today, loc.zoneId)
            dates += "${p.day} ${p.monthName} ${year}"
        }
        dates.forEachIndexed { i, d ->
            if (i > 0) out += Piece.Bar
            out += Piece.Text(WidgetRenderer.convertDigits(d, style.digits))
        }
        if (style.showNaqshCity) {
            out += Piece.Icon(R.drawable.ic_location)
            out += Piece.Text(loc.name)
        }
        return out
    }

    /** Lays [pieces] out from the start side (the right in Arabic and Urdu), centred on [cx], each with a small gap like the preset's margin. */
    private fun drawLine(
        ctx: Context, canvas: Canvas, style: WidgetStyle, pieces: List<Piece>,
        cx: Float, lineY: Float, size: Float, face: Typeface, color: Int, iconColor: Int,
        margin: Float, corner: Float, outline: Float = 0f,
    ) {
        // Kept inside the border: never closer to the top or bottom than [margin], and narrower
        // where it passes a corner (cut or rounded), so nothing crosses the frame.
        val half = size * 1.35f / 2f
        val cy = if (canvas.height - 2 * (margin + half) > 0) lineY.coerceIn(margin + half, canvas.height - margin - half) else canvas.height / 2f
        val edge = min(cy - half, canvas.height - cy - half)  // the line's distance from the nearer edge
        val into = (corner - edge).coerceAtLeast(0f)
        val sideInset = when {
            into <= 0f -> 0f
            style.cut -> into
            else -> corner - kotlin.math.sqrt((corner * corner - (corner - edge).let { it * it }).coerceAtLeast(0f))
        }
        val onPicture = onPicture(style)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = size
            this.color = color
        }
        fun shade() {
            if (!style.naqshShadow) return
            if (onPicture) paint.setShadowLayer(paint.textSize * 0.32f, 0f, 0f, halo(color, 0xE6))
            else paint.setShadowLayer(paint.textSize * 0.45f, 0f, paint.textSize * 0.06f, 0x6B000000)
        }
        shade()
        /** The same edge behind an icon as behind the words. */
        fun edge(d: android.graphics.drawable.Drawable, ink: Int) {
            if (!style.naqshShadow || !onPicture) return
            softShape(canvas, RectF(d.bounds), paint.textSize * 0.3f, halo(ink, 0xB4)) { c, _ -> d.draw(c) }
        }
        val gap = size * 0.28f
        fun widthOf(p: Piece) = when (p) {
            is Piece.Text -> paint.measureText(p.text)
            is Piece.Image -> paint.textSize * 1.35f
            is Piece.Icon -> paint.textSize * 1.05f
            Piece.Bar -> paint.measureText("|")
        }
        var total = pieces.sumOf { widthOf(it).toDouble() }.toFloat() + gap * (pieces.size - 1)
        // Too long for the widget: shrink the whole line (text and icons) rather than cut it.
        val maxWidth = (canvas.width - 2 * (margin + sideInset)).coerceAtLeast(1f)
        if (total > maxWidth) {
            val k = maxWidth / total
            paint.textSize *= k
            shade()
            total = pieces.sumOf { widthOf(it).toDouble() }.toFloat() + gap * k * (pieces.size - 1)
        }
        val k = paint.textSize / size
        val baseline = cy - (paint.ascent() + paint.descent()) / 2f
        var right = cx + total / 2f
        for (p in if (L.rtl) pieces else pieces.reversed()) {
            val pw = widthOf(p)
            when (p) {
                is Piece.Text -> {
                    paint.textAlign = Paint.Align.RIGHT
                    outlineText(canvas, p.text, right, baseline, paint, 0f, outline, style.outlineColorFor(WidgetStyle.OUTLINE_LINES))
                    canvas.drawText(p.text, right, baseline, paint)
                }
                is Piece.Image -> ContextCompat.getDrawable(ctx, p.res)?.mutate()?.let { d ->
                    d.alpha = 255 * style.naqshLinesAlpha.coerceIn(0, 100) / 100
                    d.setBounds((right - pw).toInt(), (cy - pw / 2).toInt(), right.toInt(), (cy + pw / 2).toInt())
                    edge(d, color)
                    d.draw(canvas)
                }
                Piece.Bar -> {
                    paint.textAlign = Paint.Align.RIGHT
                    outlineText(canvas, "|", right, baseline, paint, 0f, outline, style.outlineColorFor(WidgetStyle.OUTLINE_LINES))
                    canvas.drawText("|", right, baseline, paint)
                }
                is Piece.Icon -> ContextCompat.getDrawable(ctx, p.res)?.mutate()?.let { d ->
                    val s = pw
                    d.setBounds((right - s).toInt(), (cy - s / 2).toInt(), right.toInt(), (cy + s / 2).toInt())
                    d.setTint(iconColor)
                    edge(d, iconColor)
                    d.draw(canvas)
                }
            }
            right -= pw + gap * k
        }
    }
}
