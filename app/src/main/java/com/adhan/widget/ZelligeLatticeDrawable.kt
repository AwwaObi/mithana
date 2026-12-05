package com.adhan.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import kotlin.math.ceil

/**
 * The zellige lattice behind the screens (the approved atlas, 2026-12-02): woven eight-point stars
 * joined by straps, small woven stars where four tiles meet. Drawn once into a tile and repeated.
 * Meant to be given a colour barely off the background.
 */
class ZelligeLatticeDrawable(private val density: Float, private val color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = android.graphics.Matrix()
    private val tilePx = (TILE_DP * density).toInt().coerceAtLeast(8)
    init {
        paint.shader = android.graphics.BitmapShader(tile(), android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
    }

    companion object {
        /** The size of one tile of the pattern. */
        const val TILE_DP = 56
        // How far the line stands off its ground, in CIE lightness (L*): felt more than seen. A dark
        // ground needs a wider step than a light one to show the same. (Set by the user's eye 2026-12-02: the
        // straps draw two lines where there was one.)
        private const val CONTRAST_LIGHT = 3.2
        private const val CONTRAST_DARK = 4.0

        /**
         * The lattice for a screen of [ctx]'s colours: the background moved towards the outline
         * colour by the same lightness step in every colour style, so it shows alike by day and night.
         */
        fun of(ctx: Context): ZelligeLatticeDrawable {
            val from = DoubleArray(3)
            val to = DoubleArray(3)
            ColorUtils.colorToLAB(ctx.getColor(R.color.bg), from)
            ColorUtils.colorToLAB(ctx.getColor(R.color.outline), to)
            val gap = kotlin.math.abs(to[0] - from[0])
            val step = if (from[0] < 50) CONTRAST_DARK else CONTRAST_LIGHT
            val t = if (gap == 0.0) 0.0 else (step / gap).coerceAtMost(1.0)
            val line = ColorUtils.LABToColor(
                from[0] + (to[0] - from[0]) * t,
                from[1] + (to[1] - from[1]) * t,
                from[2] + (to[2] - from[2]) * t,
            )
            return ZelligeLatticeDrawable(ctx.resources.displayMetrics.density, line)
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        // Whole tiles, centred, so both edges of the screen cut the pattern alike.
        val cols = ceil(bounds.width().toFloat() / tilePx).toInt()
        matrix.setTranslate(bounds.left + (bounds.width() - cols * tilePx) / 2f, bounds.top.toFloat())
        paint.shader.setLocalMatrix(matrix)
    }

    /** One tile of the atlas's lattice (56 units square), in [color] on a clear ground. */
    private fun tile(): Bitmap {
        val size = tilePx.toFloat()
        val bmp = Bitmap.createBitmap(tilePx, tilePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val half = size / 2
        val h = size * 0.19f
        val w = size * 0.05f
        val lw = w * 0.22f
        val s2 = h * 1.4142f
        ZelligeArt.strap(c, Path().apply {
            moveTo(half, 0f); lineTo(half, half - s2); moveTo(half, half + s2); lineTo(half, size)
            moveTo(0f, half); lineTo(half - s2, half); moveTo(half + s2, half); lineTo(size, half)
        }, color, w, lw)
        // At the corners the straps meet in a small woven star (a quarter of it in each tile).
        ZelligeArt.strap(c, Path().apply {
            moveTo(half, 0f); lineTo(0f, 0f); lineTo(0f, half)
            moveTo(half, size); lineTo(0f, size); lineTo(0f, size - half)
            moveTo(size, half); lineTo(size, 0f); lineTo(size - half, 0f)
            moveTo(size, size - half); lineTo(size, size); lineTo(size - half, size)
        }, color, w * 0.6f, lw, alpha = 140)
        for ((x, y) in listOf(0f to 0f, size to 0f, 0f to size, size to size)) ZelligeArt.wovenStar(c, x, y, h * 0.55f, color, color, w * 0.8f, lw)
        ZelligeArt.wovenStar(c, half, half, h, color, color, w, lw)
        return bmp
    }

    override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
