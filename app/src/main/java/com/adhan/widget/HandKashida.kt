package com.adhan.widget

import android.graphics.Bitmap

/**
 * Widens a hand-drawn Arabic word the way a calligrapher does: the joins between the letters
 * grow into straight kashidas of the stroke's own thickness, shared evenly between up to three
 * joins; the letters keep their drawn shape, and each mark and dot moves with its letter.
 *
 * The kashida goes where the join's stroke runs level (the bottom of its curve), so it meets the
 * letters without a kink.
 *
 * The pictures carry the pen's touch (edges that dip in or are cut here and there,
 * art/make_hand_pen.py); a long kashida gets the same, so the whole word reads as one hand.
 */
object HandKashida {
    private const val INK = 110
    private const val SOFT = 20

    /**
     * The joins widened in each picture: the level column of each, left to right. Set by hand, as
     * the pictures are fixed; art/make_hand_pen.py keeps the pen's dips clear of the same columns.
     */
    private val joins = mapOf(
        R.drawable.naqsh_day_hand_0 to listOf(368),
        R.drawable.naqsh_day_hand_1 to listOf(111, 1023),
        R.drawable.naqsh_day_hand_2 to listOf(370, 1116, 1403),
        R.drawable.naqsh_day_hand_3 to listOf(391),
        R.drawable.naqsh_day_hand_4 to listOf(117, 368, 608),
        R.drawable.naqsh_day_hand_5 to listOf(70, 329, 1081),
        R.drawable.naqsh_day_hand_6 to listOf(135, 636, 1077),
    )

    /** A picture's pixels, and the lowest stroke of each column. */
    private class Shape(val w: Int, val h: Int, val px: IntArray) {
        private fun ink(x: Int, y: Int) = (px[y * w + x] ushr 24) > INK
        val top = IntArray(w) { -1 }
        val bottom = IntArray(w) { -1 }

        init {
            for (x in 0 until w) {
                var y = h - 1
                while (y >= 0 && !ink(x, y)) y--
                if (y < 0) continue
                bottom[x] = y
                while (y >= 0 && ink(x, y)) y--
                top[x] = y + 1
            }
        }
    }

    /** Connected pieces of ink (soft edges included): a label per pixel and each piece's middle x. */
    private fun pieces(s: Shape): Pair<IntArray, FloatArray> {
        val w = s.w
        val h = s.h
        val label = IntArray(w * h)
        val sums = ArrayList<Float>()
        val stack = IntArray(w * h)
        var n = 0
        for (i in 0 until w * h) {
            if (label[i] != 0 || (s.px[i] ushr 24) <= SOFT) continue
            n++
            label[i] = n
            var sp = 0
            stack[sp++] = i
            var xs = 0L
            var count = 0
            while (sp > 0) {
                val j = stack[--sp]
                val x = j % w
                val y = j / w
                xs += x
                count++
                fun visit(k: Int) {
                    if (label[k] == 0 && (s.px[k] ushr 24) > SOFT) { label[k] = n; stack[sp++] = k }
                }
                if (x + 1 < w) visit(j + 1)
                if (x > 0) visit(j - 1)
                if (y + 1 < h) visit(j + w)
                if (y > 0) visit(j - w)
            }
            sums += xs.toFloat() / count
        }
        val middle = FloatArray(n + 1)
        sums.forEachIndexed { k, v -> middle[k + 1] = v }
        return label to middle
    }

    private val cache = HashMap<Pair<Int, Int>, Bitmap>()

    private class Reading(val id: Int, val shape: Shape, val label: IntArray, val middle: FloatArray, val cuts: List<Int>)

    private var reading: Reading? = null

    /** How thin a kashida's straight middle is, of the stroke it leaves. */
    private const val KASHIDA_THIN = 0.84f

    // The pen's dips along a kashida, in its own thickness: how deep, how long, how far apart.
    private const val DIP_DEPTH = 0.14f
    private const val DIP_LENGTH = 2.2f
    private const val DIP_EVERY = 5.2f

    /**
     * How far the upper (first) and lower edge of a kashida [n] long and [thick] thick dip in at
     * each of its columns. One edge at a time, unevenly spaced, clear of the letters at its ends;
     * a short kashida has none. Two in four are the nib's sharp cut: straight in, then out at
     * once. [seed] keeps the joins of a word from looking alike.
     */
    internal fun dips(n: Int, thick: Float, seed: Int): Pair<FloatArray, FloatArray> {
        val edges = FloatArray(n) to FloatArray(n)
        val half = thick * DIP_LENGTH / 2
        var at = thick * (2.6f + 0.5f * (seed % 3))
        var i = seed
        while (at + half + thick < n) {
            val edge = if (i % 2 == 0) edges.first else edges.second
            for (k in (at - half).toInt().coerceAtLeast(0)..(at + half).toInt().coerceAtMost(n - 1)) {
                val u = ((k - at) / half).coerceIn(-1f, 1f)
                val c = Math.cos(Math.PI / 2 * u).toFloat()
                edge[k] = thick * DIP_DEPTH * if (i / 2 % 2 == 0) minOf((u + 1f) / 1.86f, (1f - u) / 0.14f) else c * c
            }
            at += thick * DIP_EVERY * (0.8f + 0.2f * (i * 2 % 3))
            i++
        }
        return edges
    }

    /** The reading of a picture is the same for every width: done once per picture. */
    private fun read(bmp: Bitmap, id: Int): Reading {
        val w = bmp.width
        val h = bmp.height
        synchronized(cache) { reading?.takeIf { it.id == id && it.shape.w == w && it.shape.h == h } }?.let { return it }
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val shape = Shape(w, h, px)
        val (label, middle) = pieces(shape)
        return Reading(id, shape, label, middle, joins[id].orEmpty())
            .also { synchronized(cache) { reading = it } }
    }

    /** Two ARGB colours blended by [f] (0 = [a]). */
    private fun mix(a: Int, b: Int, f: Float): Int {
        fun ch(s: Int) = ((((a ushr s) and 0xFF) * (1 - f)) + (((b ushr s) and 0xFF) * f)).toInt() and 0xFF
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** [bmp] (picture [id]) made [factor] times as wide; with no join it is stretched evenly. */
    fun stretch(bmp: Bitmap, factor: Float, id: Int): Bitmap {
        val key = id to (factor * 100).toInt()
        synchronized(cache) { cache[key]?.let { return it } }
        val w = bmp.width
        val h = bmp.height
        val extra = (w * (factor - 1f)).toInt()
        val read = read(bmp, id)
        val shape = read.shape
        val px = shape.px
        val label = read.label
        val middle = read.middle
        val at = read.cuts
        val out = if (extra <= 0 || at.isEmpty()) {
            Bitmap.createScaledBitmap(bmp, (w * factor).toInt().coerceAtLeast(1), h, true)
        } else {
            val adds = IntArray(at.size) { extra / at.size }
            adds[adds.lastIndex] = extra - extra / at.size * (at.size - 1)
            // The pieces cut at each place (the stroke there); every other piece moves whole.
            val cutPieces = at.map { c ->
                HashSet<Int>().apply { for (y in shape.top[c]..shape.bottom[c]) label[y * w + c].takeIf { it != 0 }?.let(::add) }
            }
            fun shift(x: Float): Int {
                var s = 0
                for (i in at.indices) if (x >= at[i]) s += adds[i]
                return s
            }
            val ow = w + extra
            val o = IntArray(ow * h)
            for (y in 0 until h) for (x in 0 until w) {
                val l = label[y * w + x]
                if (l == 0) continue
                val split = cutPieces.any { l in it }
                val dx = if (split) shift(x.toFloat()) else shift(middle[l])
                o[y * ow + x + dx] = px[y * w + x]
            }
            // The kashidas, from the stroke's own column: it thins smoothly as it leaves a letter,
            // runs straight, and thickens again into the next one. Its lower edge stays on the
            // line, but for the pen's dips.
            val ramp = h * 0.4f
            at.forEachIndexed { i, c ->
                val from = c + shift(c.toFloat()) - adds[i]
                var t0 = -1
                var b0 = -1
                for (y in 0 until h) {
                    val l = label[y * w + c]
                    if (l != 0 && l in cutPieces[i]) { if (t0 < 0) t0 = y; b0 = y }
                }
                if (t0 < 0) return@forEachIndexed
                t0 = (t0 - 1).coerceAtLeast(0)
                b0 = (b0 + 1).coerceAtMost(h - 1)
                val n = adds[i]
                val r = minOf(0.5f, ramp / n.coerceAtLeast(1))
                val thick = (b0 - t0).toFloat()
                val (upper, lower) = dips(n, thick, i)
                for (k in 0 until n) {
                    val t = (k + 0.5f) / n
                    var u = minOf(t, 1f - t) / r
                    u = if (u >= 1f) 1f else u * u * (3f - 2f * u)
                    val f = 1f - (1f - KASHIDA_THIN) * u
                    val low = b0 - lower[k]
                    val high = b0 - thick * f + upper[k]
                    for (y in high.toInt()..b0) {
                        val sy = b0 - (low - y) * thick / (low - high)
                        val y1 = sy.toInt()
                        if (y1 < 0 || y1 + 1 >= h) continue
                        o[y * ow + from + k] = mix(px[y1 * w + c], px[(y1 + 1) * w + c], sy - y1)
                    }
                }
            }
            Bitmap.createBitmap(o, ow, h, Bitmap.Config.ARGB_8888)
        }
        synchronized(cache) {
            if (cache.size > 4) cache.clear()
            cache[key] = out
        }
        return out
    }
}
