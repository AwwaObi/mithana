package com.adhan.widget

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.util.Random
import kotlin.math.roundToInt

/**
 * The paper page's surface (the user, 2026-12-25): the page's colour with a light grain and soft
 * unevenness, so faint that the ayahs read as on the plain colour. No fibres or specks: beside the
 * ayahs they look like marks of the text. Made here once as a tile whose edges meet, then repeated.
 */
internal object PaperTexture {
    private const val TILE_DP = 180
    private var made: Pair<Pair<Int, Int>, Bitmap>? = null

    /** A new background of [colour]; the tile is shared. */
    fun of(res: Resources, colour: Int): Drawable {
        val size = (TILE_DP * res.displayMetrics.density).roundToInt().coerceIn(180, 720)
        val key = colour to size
        val tile = made?.takeIf { it.first == key }?.second ?: draw(size, colour).also { made = key to it }
        // No size of its own: a background's size is the least its view takes.
        return object : BitmapDrawable(res, tile) {
            override fun getIntrinsicWidth() = -1
            override fun getIntrinsicHeight() = -1
        }.apply {
            setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    private fun draw(size: Int, colour: Int): Bitmap {
        val random = Random(604)
        // Unevenness (wide), pulp (middling) and grain (a dp or so), each −1..1.
        val wide = Noise(random, 8)
        val middle = Noise(random, 40)
        val grain = Noise(random, TILE_DP)
        val r = Color.red(colour)
        val g = Color.green(colour)
        val b = Color.blue(colour)
        val pixels = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) {
            val u = x.toFloat() / size
            val v = y.toFloat() / size
            val light = wide.at(u, v) * 2.5f + middle.at(u, v) * 3f + grain.at(u, v) * 5f
            fun shade(c: Int) = (c + light).roundToInt().coerceIn(0, 255)
            pixels[y * size + x] = Color.rgb(shade(r), shade(g), shade(b))
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    /** Smooth noise over [cells] × [cells] random values that wraps round at its edges. */
    private class Noise(random: Random, private val cells: Int) {
        private val values = FloatArray(cells * cells) { random.nextFloat() * 2 - 1 }

        fun at(u: Float, v: Float): Float {
            val x = u * cells
            val y = v * cells
            val x0 = x.toInt() % cells
            val y0 = y.toInt() % cells
            val x1 = (x0 + 1) % cells
            val y1 = (y0 + 1) % cells
            val fx = (x - x.toInt()).let { it * it * (3 - 2 * it) }
            val fy = (y - y.toInt()).let { it * it * (3 - 2 * it) }
            val top = values[y0 * cells + x0] * (1 - fx) + values[y0 * cells + x1] * fx
            val low = values[y1 * cells + x0] * (1 - fx) + values[y1 * cells + x1] * fx
            return top * (1 - fy) + low * fy
        }
    }
}
