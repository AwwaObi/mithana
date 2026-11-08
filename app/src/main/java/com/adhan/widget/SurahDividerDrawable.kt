package com.adhan.widget

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

/** A slim mushaf frame with mirrored ornaments at the ends. */
internal class SurahDividerDrawable(
    private val density: Float,
    private val dark: Boolean,
    private val paperColor: Int? = null,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vine = Path().apply {
        moveTo(1f, 12f)
        cubicTo(7f, 4f, 15f, 4f, 21f, 12f)
        cubicTo(15f, 20f, 7f, 20f, 1f, 12f)
        moveTo(12f, 12f)
        cubicTo(7f, 12f, 8f, 6f, 12f, 10f)
        cubicTo(16f, 6f, 17f, 12f, 12f, 12f)
        cubicTo(17f, 12f, 16f, 18f, 12f, 14f)
        cubicTo(8f, 18f, 7f, 12f, 12f, 12f)
        moveTo(4f, 3f)
        cubicTo(12f, 3f, 19f, 7f, 26f, 12f)
        cubicTo(19f, 17f, 12f, 21f, 4f, 21f)
        moveTo(1f, 9f)
        cubicTo(4f, 8f, 6f, 5f, 4f, 3f)
        cubicTo(1f, 0f, 0f, 6f, 3f, 5f)
        moveTo(1f, 15f)
        cubicTo(4f, 16f, 6f, 19f, 4f, 21f)
        cubicTo(1f, 24f, 0f, 18f, 3f, 19f)
        moveTo(18f, 3f)
        cubicTo(20f, 7f, 24f, 7f, 24f, 4f)
        cubicTo(24f, 1f, 20f, 2f, 21f, 4f)
        moveTo(18f, 21f)
        cubicTo(20f, 17f, 24f, 17f, 24f, 20f)
        cubicTo(24f, 23f, 20f, 22f, 21f, 20f)
    }

    override fun draw(canvas: Canvas) {
        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        val right = bounds.right.toFloat()
        val bottom = bounds.bottom.toFloat()
        val cap = minOf(32 * density, bounds.width() / 4f)
        val gold = if (dark) 0xFFB99462.toInt() else 0xFFAB7947.toInt()
        paint.style = Paint.Style.FILL
        paint.color = paperColor?.let { ColorUtils.blendARGB(it, gold, .15f) }
            ?: if (dark) 0xFF33281C.toInt() else 0xFFF4E5CA.toInt()
        canvas.drawRect(left, top, right, bottom, paint)
        paint.color = paperColor ?: if (dark) 0xFF262019.toInt() else 0xFFFCF5E4.toInt()
        val inset = 2 * density
        canvas.drawRoundRect(left + cap * .8f, top + inset, right - cap * .8f,
            bottom - inset, 8 * density, 8 * density, paint)

        paint.color = gold
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        val edge = paint.strokeWidth / 2
        canvas.drawRoundRect(left + edge, top + edge, right - edge, bottom - edge,
            2 * density, 2 * density, paint)
        val border = 3 * density
        canvas.drawRect(left + border, top + border, right - border, bottom - border, paint)
        canvas.drawRoundRect(left + cap * .8f, top + inset, right - cap * .8f,
            bottom - inset, 8 * density, 8 * density, paint)

        val ornamentHeight = minOf(bounds.height().toFloat(), 27 * density)
        fun drawEnd(x: Float, direction: Float) {
            canvas.save()
            canvas.translate(x, bounds.exactCenterY() - ornamentHeight / 2)
            canvas.scale(direction * cap / 28f, ornamentHeight / 24f)
            paint.strokeWidth = 0.85f
            canvas.drawPath(vine, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(12f, 12f, 1.15f, paint)
            canvas.drawCircle(9f, 3f, .65f, paint)
            canvas.drawCircle(9f, 21f, .65f, paint)
            paint.style = Paint.Style.STROKE
            canvas.restore()
        }
        drawEnd(left + density, 1f)
        drawEnd(right - density, -1f)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
