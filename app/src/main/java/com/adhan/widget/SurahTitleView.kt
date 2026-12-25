package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.view.View
import androidx.core.view.ViewCompat

/**
 * A surah's heading as the King Fahd mushaf sets it (the user, 2026-12-25): one line's height across
 * the page, a chain of cusped medallions on a gold ground at each side, and between them a cartouche
 * with the vowelled name in the mushaf's own letter. Drawn here, not copied from the print.
 *
 * All of it is laid out on a height of 100 units and scaled to the frame.
 */
internal class SurahTitleView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val glyphs = Rect()
    private var name = ""
    private var dark = false

    private val medallions = Path()
    private val links = Path()
    private val buds = Path()
    private val petals = Path()
    private val hearts = Path()
    private val cartouche = Path()
    private var room = 0f  // for the name, in pixels

    init {
        ViewCompat.setAccessibilityHeading(this, true)
    }

    fun bind(sura: Int, font: Typeface?, dark: Boolean) {
        name = SurahTitles.heading(sura)
        contentDescription = t("سورة {0}", QuranData.suras[sura].name)
        ink.typeface = font
        this.dark = dark
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthMeasureSpec), (HEIGHT_DP * d).toInt())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        for (p in arrayOf(medallions, links, buds, petals, hearts, cartouche)) p.reset()
        val edge = EDGE_DP * d
        val scale = (h - 2 * edge) / 100f
        if (w <= 2 * edge || scale <= 0) return
        val width = (w - 2 * edge) / scale
        val centre = width / 2
        // A share of the line on a phone; on a wide page no more than the longest name needs.
        var flat = (width * .40f).coerceAtMost(420f)
        val side = centre - flat / 2 - TIP
        // As many medallions as keep nearest their own shape, neither flattened nor squeezed.
        fun stretchOf(n: Int) = side / (n * PERIOD - EYE)
        val few = ((side + EYE) / PERIOD).toInt().coerceAtLeast(1)
        val count = if (stretchOf(few) * stretchOf(few + 1) > 1f) few + 1 else few
        // Where one more has no room, what is left goes to the name rather than to a flat medallion.
        val stretch = stretchOf(count).coerceAtMost(1.1f)
        flat = width - 2 * (TIP + stretch * (count * PERIOD - EYE))
        room = (flat + 24f) * scale
        for (i in 0 until count) {
            val x = i * PERIOD * stretch
            for (upper in booleanArrayOf(true, false)) {
                val at = Matrix().apply {
                    setScale(stretch, if (upper) 1f else -1f)
                    postTranslate(x, if (upper) 0f else 100f)
                }
                for (c in floatArrayOf(17f, 83f)) buds.addPath(bud(c, .8f), at)
                buds.addPath(bud(118f, .72f), at)
                petals.addPath(petal, at)
            }
            val at = Matrix().apply { setScale(stretch, 1f); postTranslate(x, 0f) }
            medallions.addPath(medallion, at)
            if (i < count - 1) links.addPath(link, at)
            hearts.addCircle(x + 50 * stretch, 50f, 6f, Path.Direction.CW)
        }
        // The other side is the mirror of this one.
        val mirror = Matrix().apply { setScale(-1f, 1f); postTranslate(width, 0f) }
        for (p in arrayOf(medallions, links, buds, petals, hearts)) p.addPath(Path(p), mirror)
        cartouche(centre, flat / 2)
        val fit = Matrix().apply { setScale(scale, scale); postTranslate(edge, edge) }
        for (p in arrayOf(medallions, links, buds, petals, hearts, cartouche)) p.transform(fit)
    }

    private fun cartouche(centre: Float, half: Float) = with(cartouche) {
        fun x(m: Int, dx: Float) = centre + m * (half + dx)
        fun end(m: Int, down: Boolean) {
            fun y(v: Float) = if (down) v else 100 - v
            cubicTo(x(m, 5f), y(-2f), x(m, 5f), y(7f), x(m, 11f), y(7f))
            cubicTo(x(m, 24f), y(7f), x(m, 29f), y(16f), x(m, 29f), y(27f))
            cubicTo(x(m, 29f), y(38f), x(m, 38f), y(44f), x(m, TIP), 50f)
            cubicTo(x(m, 38f), y(56f), x(m, 29f), y(62f), x(m, 29f), y(73f))
            cubicTo(x(m, 29f), y(84f), x(m, 24f), y(93f), x(m, 11f), y(93f))
            cubicTo(x(m, 5f), y(93f), x(m, 5f), y(102f), x(m, 0f), y(102f))
        }
        moveTo(x(-1, 0f), -2f)
        lineTo(x(1, 0f), -2f)
        end(1, true)
        lineTo(x(-1, 0f), 102f)
        end(-1, false)
        close()
    }

    override fun onDraw(canvas: Canvas) {
        val c = if (dark) NIGHT else DAY
        val w = width.toFloat()
        val h = height.toFloat()
        val unit = (h - 2 * EDGE_DP * d) / 100f
        fun fill(colour: Int) { paint.style = Paint.Style.FILL; paint.color = colour }
        fun line(colour: Int, units: Float) { paint.style = Paint.Style.STROKE; paint.color = colour; paint.strokeWidth = units * unit }
        // The rule round it: dark, light, dark.
        fill(c.line); canvas.drawRect(0f, 0f, w, h, paint)
        fill(c.light); canvas.drawRect(d, d, w - d, h - d, paint)
        fill(c.line); canvas.drawRect(2 * d, 2 * d, w - 2 * d, h - 2 * d, paint)
        val edge = EDGE_DP * d
        val saved = canvas.save()
        canvas.clipRect(edge, edge, w - edge, h - edge)
        fill(c.ground); canvas.drawRect(0f, 0f, w, h, paint)
        fun shape(p: Path, inside: Int, stroke: Float) {
            fill(inside); canvas.drawPath(p, paint)
            line(c.line, stroke); canvas.drawPath(p, paint)
        }
        /** Its outline a light band between two dark lines. */
        fun banded(p: Path, inside: Int) {
            shape(p, inside, 7f)
            line(c.light, 3.6f); canvas.drawPath(p, paint)
        }
        shape(buds, c.medallion, 1.7f)
        banded(medallions, c.medallion)
        banded(links, c.ground)
        shape(petals, c.light, 1.5f)
        shape(hearts, c.ground, 1.7f)
        shape(cartouche, c.cartouche, 9f)
        line(c.light, 5f); canvas.drawPath(cartouche, paint)
        line(c.line, 1.7f); canvas.drawPath(cartouche, paint)
        canvas.restoreToCount(saved)

        // The name by its frame, not by the text size chosen: always one line, inside the cartouche.
        ink.color = c.ink
        ink.textSize = h * .56f
        ink.getTextBounds(name, 0, name.length, glyphs)
        val fit = minOf(1f, room / glyphs.width().coerceAtLeast(1), h * .80f / glyphs.height().coerceAtLeast(1))
        if (fit < 1f) {
            ink.textSize *= fit
            ink.getTextBounds(name, 0, name.length, glyphs)
        }
        canvas.drawText(name, w / 2, h / 2 - glyphs.exactCenterY(), ink)
    }

    private class Colours(val line: Int, val light: Int, val ground: Int, val medallion: Int, val cartouche: Int, val ink: Int)

    private companion object {
        const val HEIGHT_DP = 48f
        const val EDGE_DP = 3f
        const val EYE = 36f      // the small link between two medallions
        const val PERIOD = 136f  // a medallion and its link
        const val TIP = 48f      // the cartouche's pointed end

        val DAY = Colours(0xFF3B2F24.toInt(), 0xFFFBF3E6.toInt(), 0xFFD3A566.toInt(), 0xFFB9CCC6.toInt(), 0xFFFBF3E6.toInt(), 0xFF2B2119.toInt())
        val NIGHT = Colours(0xFF17150F.toInt(), 0xFFCDAA6E.toInt(), 0xFF5C4527.toInt(), 0xFF2F4A45.toInt(), 0xFF221D16.toInt(), 0xFFF1DFC0.toInt())

        /** From its left tip over the top to the right one, and back below. */
        val medallion = Path().apply {
            moveTo(0f, 50f)
            cubicTo(9f, 46f, 12f, 38f, 17f, 31f)
            cubicTo(21f, 27f, 25f, 31f, 29f, 27f)
            cubicTo(33f, 14f, 42f, 10f, 50f, 10f)
            cubicTo(58f, 10f, 67f, 14f, 71f, 27f)
            cubicTo(75f, 31f, 79f, 27f, 83f, 31f)
            cubicTo(88f, 38f, 91f, 46f, 100f, 50f)
            cubicTo(91f, 54f, 88f, 62f, 83f, 69f)
            cubicTo(79f, 73f, 75f, 69f, 71f, 73f)
            cubicTo(67f, 86f, 58f, 90f, 50f, 90f)
            cubicTo(42f, 90f, 33f, 86f, 29f, 73f)
            cubicTo(25f, 69f, 21f, 73f, 17f, 69f)
            cubicTo(12f, 62f, 9f, 54f, 0f, 50f)
            close()
        }

        val link = Path().apply {
            moveTo(100f, 50f)
            cubicTo(108f, 40f, 128f, 40f, 136f, 50f)
            cubicTo(128f, 60f, 108f, 60f, 100f, 50f)
            close()
        }

        /** The upper half of the flower: one petal up, two aslant, two along the line. */
        val petal = Path().apply {
            moveTo(50f, 44f)
            cubicTo(43f, 38f, 44f, 27f, 50f, 20f)
            cubicTo(56f, 27f, 57f, 38f, 50f, 44f)
            close()
            for (m in intArrayOf(1, -1)) {
                fun x(v: Float) = 50 + m * (v - 50)
                moveTo(x(54f), 46f)
                cubicTo(x(58f), 36f, x(66f), 33f, x(74f), 37f)
                cubicTo(x(70f), 44f, x(63f), 48f, x(54f), 46f)
                close()
                moveTo(x(56f), 50f)
                cubicTo(x(66f), 45f, x(76f), 45f, x(88f), 50f)
                close()
            }
        }

        /** A three-lobed bud hanging from the rim at [c]. */
        fun bud(c: Float, k: Float) = Path().apply {
            fun x(v: Float) = c + v * k
            moveTo(x(0f), 27f)
            cubicTo(x(-3f), 20f, x(-4f), 16f, x(-9f), 16f)
            cubicTo(x(-15f), 16f, x(-18f), 11f, x(-17f), 6f)
            cubicTo(x(-12f), 9f, x(-8f), 9f, x(-5f), 6f)
            cubicTo(x(-3f), 4f, x(-2f), 3f, x(0f), 1f)
            cubicTo(x(2f), 3f, x(3f), 4f, x(5f), 6f)
            cubicTo(x(8f), 9f, x(12f), 9f, x(17f), 6f)
            cubicTo(x(18f), 11f, x(15f), 16f, x(9f), 16f)
            cubicTo(x(4f), 16f, x(3f), 20f, x(0f), 27f)
            close()
        }
    }
}
