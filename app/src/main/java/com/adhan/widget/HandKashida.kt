package com.adhan.widget

import android.graphics.Bitmap

/**
 * Widens a hand-drawn Arabic word the way a calligrapher does: the joins between the letters
 * grow into straight kashidas of the stroke's own thickness, shared evenly between up to three
 * joins; the letters keep their drawn shape, and each mark and dot moves with its letter.
 *
 * A join is a run of columns whose lowest stroke is thin, with clear space just above it and a
 * letter going on at the same height on both sides. The kashida goes where the stroke runs level
 * (the bottom of its curve), so it meets the letters without a kink.
 */
object HandKashida {
    private const val INK = 110
    private const val SOFT = 20

    /**
     * Strokes that look like joins but are not, by picture (column ranges as drawn): in
     * «الأربعاء» the ra's tail running under the ba, and the base of the lam-alef.
     */
    private val notJoins = mapOf(R.drawable.roofa_day_hand_3 to listOf(1080..1135, 1290..1325))

    private class Shape(val w: Int, val h: Int, val px: IntArray) {
        fun ink(x: Int, y: Int) = (px[y * w + x] ushr 24) > INK
        val top = IntArray(w) { -1 }
        val bottom = IntArray(w) { -1 }
        val join = BooleanArray(w)
        val empty = BooleanArray(w) { true }
        var inkHeight = 0

        init {
            var t = h
            var b = -1
            for (y in 0 until h) {
                var any = false
                var x = 0
                while (x < w) { if (ink(x, y)) { any = true; break }; x += 3 }
                if (any) { if (y < t) t = y; b = y }
            }
            inkHeight = (b - t + 1).coerceAtLeast(1)
            val thin = (inkHeight * 0.16f).toInt().coerceAtLeast(3)
            val gap = (inkHeight * 0.08f).toInt().coerceAtLeast(3)
            if (b >= t) for (x in 0 until w) {
                var y = b
                while (y >= t && !ink(x, y)) y--
                if (y < t) continue
                empty[x] = false
                bottom[x] = y
                while (y >= t && ink(x, y)) y--
                top[x] = y + 1
                var clear = true
                for (yy in (top[x] - gap).coerceAtLeast(t) until top[x]) if (ink(x, yy)) { clear = false; break }
                join[x] = bottom[x] - top[x] + 1 <= thin && clear
            }
        }

        /** The stroke at [edge] goes on into column [col] at its own height. */
        fun meets(col: Int, edge: Int): Boolean {
            if (col < 0 || col >= w || empty[col]) return false
            for (y in (top[edge] - 2).coerceAtLeast(0)..(bottom[edge] + 2).coerceAtMost(h - 1)) if (ink(col, y)) return true
            return false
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

    /** Where kashidas can go in [s]: the level column of each join, longest join first. */
    private fun cuts(s: Shape, label: IntArray, skip: List<IntRange>): List<Int> {
        val w = s.w
        val minRun = (s.inkHeight * 0.06f).toInt().coerceAtLeast(4)
        val found = ArrayList<Pair<Int, Int>>()
        var x = 0
        while (x < w) {
            if (!s.join[x]) { x++; continue }
            val start = x
            while (x < w && s.join[x]) x++
            val end = x - 1
            if (end - start + 1 < minRun || !s.meets(start - 1, start) || !s.meets(end + 1, end)) continue
            if (skip.any { it.first <= end && it.last >= start }) continue
            // The level point: both edges of the stroke run flat there.
            var best = -1
            var bestScore = Int.MAX_VALUE
            for (c in start + 3..end - 3) {
                val score = Math.abs(s.top[c + 3] - s.top[c - 3]) + Math.abs(s.bottom[c + 3] - s.bottom[c - 3])
                if (score < bestScore) { bestScore = score; best = c }
            }
            if (best < 0 || bestScore > 2) continue
            // The letter must not go on above its stroke in this column (a dal's arm, a ligature).
            val own = HashSet<Int>()
            for (y in s.top[best]..s.bottom[best]) label[y * w + best].takeIf { it != 0 }?.let(own::add)
            var clean = true
            for (y in 0 until s.top[best] - 1) if (label[y * w + best] in own) { clean = false; break }
            if (clean) found += (end - start + 1) to best
        }
        return found.sortedByDescending { it.first }.map { it.second }
    }

    private val cache = HashMap<Pair<Int, Int>, Bitmap>()

    private class Reading(val id: Int, val shape: Shape, val label: IntArray, val middle: FloatArray, val cuts: List<Int>)

    private var reading: Reading? = null

    /** How thin a kashida's straight middle is, of the stroke it leaves. */
    private const val KASHIDA_THIN = 0.78f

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
        // The reading of the picture is the same for every width: done once per picture.
        val read = synchronized(cache) { reading?.takeIf { it.id == id && it.shape.w == w && it.shape.h == h } } ?: run {
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            val shape = Shape(w, h, px)
            val (label, middle) = pieces(shape)
            Reading(id, shape, label, middle, cuts(shape, label, notJoins[id].orEmpty()).take(3).sorted())
                .also { synchronized(cache) { reading = it } }
        }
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
            // runs straight and even, and thickens again into the next one. Its lower edge stays
            // on the line.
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
                for (k in 0 until n) {
                    val t = (k + 0.5f) / n
                    var u = minOf(t, 1f - t) / r
                    u = if (u >= 1f) 1f else u * u * (3f - 2f * u)
                    val f = 1f - (1f - KASHIDA_THIN) * u
                    for (y in (b0 - (b0 - t0) * f).toInt()..b0) {
                        val sy = b0 - (b0 - y) / f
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
