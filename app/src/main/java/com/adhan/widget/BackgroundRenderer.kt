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

    fun radiusPx(ctx: Context, style: WidgetStyle): Float {
        val density = ctx.resources.displayMetrics.density
        if (style.radiusDp >= 0) return style.radiusDp * density
        return if (Build.VERSION.SDK_INT >= 31) {
            ctx.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
        } else {
            24 * density
        }
    }

    /**
     * The clear margin (dp) the widget keeps on each side so the launcher's own corner rounding
     * (Android 12+, Samsung included) falls on empty space instead of cutting into the drawn
     * border and cut corners. 0 when there is nothing drawn at the corners or no rounding.
     */
    fun clipInsetDp(ctx: Context, style: WidgetStyle): Int {
        if (Build.VERSION.SDK_INT < 31) return 0
        if (style.opacity <= 0 && style.borderDp <= 0) return 0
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

    fun render(ctx: Context, style: WidgetStyle, imageFile: File, wDp: Int, hDp: Int): Bitmap {
        val density = ctx.resources.displayMetrics.density
        val rawW = wDp * density
        val rawH = hDp * density
        val scale = min(1f, MAX_SIDE / max(rawW, rawH))
        val w = max(1, (rawW * scale).roundToInt())
        val h = max(1, (rawH * scale).roundToInt())

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = radiusPx(ctx, style) * scale
        if (style.opacity > 0) drawFill(canvas, style, imageFile, w, h, r)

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
        val src = BitmapFactory.decodeFile(file.path) ?: return null
        return crop(src, w, h, dim)
    }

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
        src.recycle()
        return out
    }
}
