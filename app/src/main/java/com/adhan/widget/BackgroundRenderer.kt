package com.adhan.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import java.io.File
import java.lang.ref.SoftReference
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the widget background (color / gradient / image, opacity, rounded corners) into a bitmap
 * sized to the widget. RemoteViews can't round or tint arbitrary views on older Android, so a
 * pre-rendered bitmap is the one approach that looks the same on every Android version and launcher.
 */
object BackgroundRenderer {
    /** Keeps the bitmap well under the RemoteViews memory limit. */
    private const val MAX_SIDE = 900f

    /** Depth of the widget's corners: the chosen radius, or half of it when they are cut (2026-11-29). */
    fun radiusPx(ctx: Context, style: WidgetStyle): Float {
        val density = ctx.resources.displayMetrics.density
        val r = if (style.radiusDp >= 0) {
            style.radiusDp * density
        } else if (Build.VERSION.SDK_INT >= 31) {
            ctx.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
        } else {
            24 * density
        }
        return if (style.cut) r / 2 else r
    }

    /**
     * The clear margin (dp) the widget keeps on each side so the launcher's own corner rounding
     * (Android 12+, Samsung included) falls on empty space instead of cutting into the drawn
     * border and cut corners. 0 when there is nothing drawn at the corners or no rounding.
     */
    fun clipInsetDp(ctx: Context, style: WidgetStyle): Int {
        if (Build.VERSION.SDK_INT < 31) return 0
        if ((style.opacity <= 0 || style.ornamentMode() == WidgetStyle.ORNAMENT_ONLY) && style.borderDp <= 0 &&
            !drawsOrnament(style) &&
            // A Haram's photo fills the widget whatever its own background.
            !(style.layout == WidgetStyle.LAYOUT_MOSQUE && Imams.haramOf(AppPrefs.mosqueName(ctx)) != null)
        ) return 0
        val inset = clipInsetDp(ctx, radiusPx(ctx, style) / ctx.resources.displayMetrics.density, style.cut)
        // Rounded corners as deep as the launcher's (the default) need no margin by the sum above,
        // so the border would sit right on the launcher's clip and lose its corners; keep a small
        // margin of the border's width plus 2dp.
        return if (style.cut) inset else maxOf(inset, style.borderDp + 2)
    }

    /** As above for a widget drawn with corners [ours] dp deep, chamfered when [cut]. */
    fun clipInsetDp(ctx: Context, ours: Float, cut: Boolean): Int {
        if (Build.VERSION.SDK_INT < 31) return 0
        val density = ctx.resources.displayMetrics.density
        val launcher = ctx.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / density
        // Smallest margin that keeps our corner inside the launcher's rounded corner.
        var d = 0f
        while (d < launcher) {
            val fits = if (cut) {
                val a = launcher - d
                val b = launcher - d - ours
                a * a + (if (b > 0) b * b else 0f) <= launcher * launcher
            } else {
                (launcher - d - ours) * Math.sqrt(2.0).toFloat() + ours <= launcher || launcher - d - ours <= 0f
            }
            if (fits) break
            d += 0.5f
        }
        return if (d <= 0f) 0 else kotlin.math.ceil(d + 1f).toInt()
    }

    /** The widget's outline in [rect]: chamfered corners [r] deep when [cut], else rounded. */
    fun outline(rect: RectF, r: Float, cut: Boolean): Path = Path().apply {
        if (!cut) {
            addRoundRect(rect, r, r, Path.Direction.CW)
            return@apply
        }
        val c = min(r, min(rect.width(), rect.height()) / 2f)
        moveTo(rect.left + c, rect.top)
        lineTo(rect.right - c, rect.top)
        lineTo(rect.right, rect.top + c)
        lineTo(rect.right, rect.bottom - c)
        lineTo(rect.right - c, rect.bottom)
        lineTo(rect.left + c, rect.bottom)
        lineTo(rect.left, rect.bottom - c)
        lineTo(rect.left, rect.top + c)
        close()
    }

    /** A background whose ornament still needs the text's places ([WidgetRenderer.build] fills it in). */
    class Pending(val style: WidgetStyle, val imageFile: File, val wDp: Int, val hDp: Int)

    /** While set, an ornamented background is held back as [Pending] (a clear 1×1 picture stands in). */
    internal val deferOrnament = ThreadLocal<Boolean>()

    /**
     * With [deferOrnament], every background is held back, ornamented or not: the widget's text is
     * drawn into its background picture afterwards ([WidgetOutline.addBehind]), so a picture set
     * now would only travel to the launcher unused beside the final one.
     */
    internal val deferAny = ThreadLocal<Boolean>()
    internal val pending = ThreadLocal<Pending?>()

    /**
     * How much a whole-widget picture of [w]×[h] px is shrunk (1 = not at all) so that it stays
     * within a third of the screen's pixels: Android 12+ sends a picture per widget size, and all
     * of them together must stay under the launcher's limit (1.5 screens of pixels). Widgets of
     * ordinary sizes are far below it and are drawn as they are.
     */
    fun pictureScale(ctx: Context, w: Int, h: Int): Float {
        val dm = ctx.resources.displayMetrics
        val most = dm.widthPixels.toLong() * dm.heightPixels / 3
        val pixels = w.toLong() * h
        val less = detail.get() ?: 1f
        if (most <= 0 || pixels <= most) return less
        return minOf(less, Math.sqrt(most.toDouble() / pixels).toFloat())
    }

    /** How finely this thread draws the pictures (1 = fully): less where a widget needs many ([WidgetFit]). */
    internal val detail = ThreadLocal<Float?>()

    fun render(
        ctx: Context,
        style: WidgetStyle,
        imageFile: File,
        wDp: Int,
        hDp: Int,
        /** A picture of the widget's letters: the ornament is wiped out under them and round them. */
        inkMask: Bitmap? = null,
        /** true when the text's places are known (or can't be): drawn now, never held back. */
        masked: Boolean = false,
        /** How far round each letter the ornament is cleared, in dp. */
        maskReachDp: Float = 6f,
    ): Bitmap {
        if (!masked && deferOrnament.get() == true && (drawsOrnament(style) || deferAny.get() == true)) {
            pending.set(Pending(style, imageFile, wDp, hDp))
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        val density = ctx.resources.displayMetrics.density
        val rawW = wDp * density
        val rawH = hDp * density
        val scale = min(1f, MAX_SIDE / max(rawW, rawH))
        val w = max(1, (rawW * scale).roundToInt())
        val h = max(1, (rawH * scale).roundToInt())

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = radiusPx(ctx, style) * scale
        val mode = style.ornamentMode()
        if (style.opacity > 0 && mode != WidgetStyle.ORNAMENT_ONLY) drawFill(canvas, style, imageFile, w, h, r)
        if (drawsOrnament(style)) drawLattice(canvas, style, w, h, r, density * scale, inkMask, maskReachDp)

        if (style.borderDp > 0) {
            val stroke = style.borderDp * density * scale
            val half = stroke / 2f
            val border = Paint(Paint.ANTI_ALIAS_FLAG)
            border.style = Paint.Style.STROKE
            border.strokeWidth = stroke
            border.color = style.borderColor
            canvas.drawPath(outline(RectF(half, half, w - half, h - half), max(0f, r - half), style.cut), border)
        }
        return out
    }

    /** Whether the zellige lattice shows: always with «الزخرفة فقط», with the background while it shows. */
    fun drawsOrnament(style: WidgetStyle): Boolean = when (style.ornamentMode()) {
        WidgetStyle.ORNAMENT_ONLY -> true
        WidgetStyle.ORNAMENT_WITH_BG -> style.opacity > 0
        else -> false
    }

    /**
     * The app's zellige lattice behind the widget, in the text colour: faint on the widget's own
     * background (fading with it), clearer with no background so it reads on the wallpaper. It is
     * wiped out under the letters of [ink] and [reachDp] round them.
     */
    private fun drawLattice(
        canvas: Canvas,
        style: WidgetStyle,
        w: Int,
        h: Int,
        r: Float,
        px: Float,
        ink: Bitmap?,
        reachDp: Float,
    ) {
        val alpha = if (style.ornamentMode() == WidgetStyle.ORNAMENT_ONLY) {
            0x46
        } else {
            // A dark ground needs a wider step than a light one to show the same (as in the app).
            val dark = androidx.core.graphics.ColorUtils.calculateLuminance(style.color1) < 0.4
            (if (dark) 0x24 else 0x1A) * style.opacity / 100
        }
        val line = androidx.core.graphics.ColorUtils.setAlphaComponent(style.textColor, alpha)
        // Smaller tiles than the app's screens, so a widget shows a few whole stars.
        val lattice = ZelligeLatticeDrawable(px * 0.7f, line)
        lattice.setBounds(0, 0, w, h)
        canvas.save()
        canvas.clipPath(outline(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, style.cut))
        if (ink == null) {
            lattice.draw(canvas)
        } else {
            // Drawn on its own layer, then wiped out under the letters and a little round them.
            val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
            lattice.draw(canvas)
            val wipe = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
            }
            val dst = RectF(0f, 0f, w.toFloat(), h.toFloat())
            // Rings 1.5dp apart out to [reachDp] (6dp by default): no line of the ornament runs near a word.
            val rings = (1..kotlin.math.ceil(reachDp / 1.5f).toInt()).map { it * 1.5f }
            for (ring in rings) {
                for (k in 0 until 16) {
                    val a = k * Math.PI / 8
                    val dx = (ring * px * Math.cos(a)).toFloat()
                    val dy = (ring * px * Math.sin(a)).toFloat()
                    canvas.drawBitmap(ink, null, RectF(dst.left + dx, dst.top + dy, dst.right + dx, dst.bottom + dy), wipe)
                }
            }
            canvas.restoreToCount(layer)
        }
        canvas.restore()
    }

    private fun drawFill(canvas: Canvas, style: WidgetStyle, imageFile: File, w: Int, h: Int, r: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (style.bgType) {
            WidgetStyle.BG_GRADIENT -> {
                val (x1, y1) = when (style.gradientDir) {
                    WidgetStyle.GRADIENT_HORIZONTAL -> w.toFloat() to 0f
                    WidgetStyle.GRADIENT_VERTICAL -> 0f to h.toFloat()
                    else -> w.toFloat() to h.toFloat()
                }
                paint.shader = LinearGradient(0f, 0f, x1, y1, style.color1, style.color2, Shader.TileMode.CLAMP)
            }
            WidgetStyle.BG_IMAGE -> {
                val content = imageContent(imageFile, w, h, style.dim)
                if (content != null) {
                    paint.shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                } else {
                    paint.color = style.color1
                }
            }
            else -> paint.color = style.color1
        }
        paint.alpha = style.opacity * 255 / 100
        canvas.drawPath(outline(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, style.cut), paint)
    }

    /**
     * A photo from the app's assets (the Haram of the mosque widget) as the whole background:
     * cropped to the widget, darkened so white text reads on it, with the widget's corners.
     */
    fun photo(ctx: Context, style: WidgetStyle, asset: String, wDp: Int, hDp: Int): Bitmap {
        val density = ctx.resources.displayMetrics.density
        val rawW = wDp * density
        val rawH = hDp * density
        val scale = min(1f, MAX_SIDE / max(rawW, rawH))
        val w = max(1, (rawW * scale).roundToInt())
        val h = max(1, (rawH * scale).roundToInt())
        val src = runCatching { ctx.assets.open(asset).use { BitmapFactory.decodeStream(it) } }.getOrNull()
            ?: return render(ctx, style, File(""), wDp, hDp)
        val content = crop(src, w, h, 45)
        src.recycle()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val r = radiusPx(ctx, style) * scale
        Canvas(out).drawPath(
            outline(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, style.cut),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) },
        )
        return out
    }

    /** Center-crops the image to the widget size and darkens it so text stays readable. */
    private fun imageContent(file: File, w: Int, h: Int, dim: Int): Bitmap? {
        if (!file.exists()) return null
        val key = "${file.path} ${file.lastModified()} ${file.length()}"
        val src = lastPicture?.takeIf { it.first == key }?.second?.get()
            ?: BitmapFactory.decodeFile(file.path)?.also { lastPicture = key to SoftReference(it) }
            ?: return null
        return crop(src, w, h, dim)
    }

    /** The last picture read, for a slider's many redraws of it; let go when memory runs short. */
    @Volatile private var lastPicture: Pair<String, SoftReference<Bitmap>>? = null

    private fun crop(src: Bitmap, w: Int, h: Int, dim: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val s = max(w / src.width.toFloat(), h / src.height.toFloat())
        val m = Matrix().apply {
            setScale(s, s)
            postTranslate((w - src.width * s) / 2f, (h - src.height * s) / 2f)
        }
        canvas.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        if (dim > 0) canvas.drawColor(Color.argb(dim * 255 / 100, 0, 0, 0))
        return out
    }
}
