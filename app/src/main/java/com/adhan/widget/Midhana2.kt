package com.adhan.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek

/**
 * «خط مئذنة الثاني» (`midhana-2`): the names of the week's days drawn as pen-ink paths
 * (assets/midhana-2.json, from AMoshref-Thulth, SIL OFL 1.1). A name is widened from 100% to
 * 165% by lengthening only its joins (each part of the path is moved by its own rule), so the
 * letters and their marks keep their size; the height never changes. The ink grain is a mask
 * laid over the finished shape, so its grain stays the same size however wide the word.
 */
object Midhana2 {
    const val KEY = "midhana-2"
    const val MIN = 100
    const val MAX = 165

    /** One piece of a name: its commands, and how its x moves when the name is [extra] units wider. */
    class Part(val offset: Float, val origin: Float, val slope: Float, val commands: List<Pair<Char, FloatArray>>)

    class Day(val id: String, val label: String, val baseWidth: Float, val parts: List<Part>)

    class Texture(val width: Int, val height: Int, val flecks: List<Pair<Int, String>>)

    class Catalog(val height: Float, val inkColor: Int, val days: Map<String, Day>, val texture: Texture)

    // ---- pure: the joins' rule and the drag, as in reference/midhana-2.mjs ----

    fun clamp(percent: Float): Float = percent.coerceIn(MIN.toFloat(), MAX.toFloat())

    /** The name's width in path units at [percent]. */
    fun width(day: Day, percent: Float): Float = day.baseWidth * clamp(percent) / 100f

    /** Where [x] of [part] goes when the name is [extra] units wider than its base. */
    fun stretchX(x: Float, extra: Float, part: Part): Float =
        x + extra * (part.offset + part.slope * (x - part.origin))

    /**
     * A drag of one end by [dx] px, the name being [basePx] wide at 100% and at [startPercent] with
     * its left edge at [startLeft]: the new width percent, and the new left edge. The right end
     * moves with the left edge fixed; the left end moves with the right edge fixed.
     */
    fun resize(basePx: Float, startPercent: Float, startLeft: Float, dx: Float, rightEnd: Boolean): Pair<Float, Float> {
        val previous = clamp(startPercent)
        val percent = clamp(previous + (if (rightEnd) dx else -dx) * 100f / basePx)
        val left = if (rightEnd) startLeft else startLeft + basePx * previous / 100f - basePx * percent / 100f
        return percent to left
    }

    fun dayId(day: DayOfWeek): String = when (day) {
        DayOfWeek.SATURDAY -> "saturday"
        DayOfWeek.SUNDAY -> "sunday"
        DayOfWeek.MONDAY -> "monday"
        DayOfWeek.TUESDAY -> "tuesday"
        DayOfWeek.WEDNESDAY -> "wednesday"
        DayOfWeek.THURSDAY -> "thursday"
        DayOfWeek.FRIDAY -> "friday"
    }

    // ---- the catalogue ----

    @Volatile private var cached: Catalog? = null

    fun catalog(ctx: Context): Catalog = cached ?: synchronized(this) {
        cached ?: parse(ctx.assets.open("midhana-2.json").bufferedReader(Charsets.UTF_8).use { it.readText() }).also { cached = it }
    }

    fun parse(json: String): Catalog {
        val o = JSONObject(json)
        val days = o.getJSONObject("days")
        val map = linkedMapOf<String, Day>()
        val order = o.getJSONArray("dayOrder")
        for (i in 0 until order.length()) {
            val id = order.getString(i)
            val d = days.getJSONObject(id)
            val parts = d.getJSONArray("parts")
            map[id] = Day(id, d.getString("label"), d.getDouble("baseWidth").toFloat(), (0 until parts.length()).map { part(parts.getJSONArray(it)) })
        }
        val t = o.getJSONObject("texture")
        val flecks = t.getJSONArray("flecks")
        val texture = Texture(
            t.getInt("width"), t.getInt("height"),
            (0 until flecks.length()).map { flecks.getJSONObject(it) }.map { shade(it.getString("shade")) to it.getString("d") },
        )
        return Catalog(o.getDouble("height").toFloat(), parseColor(o.optString("inkColor", "#291c17")), map, texture)
    }

    private fun part(a: JSONArray): Part {
        val cmds = a.getJSONArray(3)
        return Part(
            a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(),
            (0 until cmds.length()).map { i ->
                val c = cmds.getJSONArray(i)
                c.getString(0)[0] to FloatArray(c.length() - 1) { c.getDouble(it + 1).toFloat() }
            },
        )
    }

    /** «#bcbcbc» → its grey level (0–255): how much ink passes there. */
    private fun shade(hex: String): Int = Integer.parseInt(hex.removePrefix("#").take(2), 16)

    private fun parseColor(hex: String): Int {
        val h = hex.removePrefix("#")
        val full = if (h.length == 3) h.map { "$it$it" }.joinToString("") else h
        return (0xFF000000 or java.lang.Long.parseLong(full, 16)).toInt()
    }

    // ---- drawing ----

    /** The name at [percent] as one path, in its own units (height [Catalog.height]). */
    fun path(day: Day, percent: Float): Path {
        val extra = width(day, percent) - day.baseWidth
        val p = Path()
        p.fillType = Path.FillType.WINDING
        for (part in day.parts) for ((cmd, c) in part.commands) {
            fun x(i: Int) = stretchX(c[i], extra, part)
            when (cmd) {
                'M' -> p.moveTo(x(0), c[1])
                'L' -> p.lineTo(x(0), c[1])
                'Q' -> p.quadTo(x(0), c[1], x(2), c[3])
                'C' -> p.cubicTo(x(0), c[1], x(2), c[3], x(4), c[5])
                'Z', 'z' -> p.close()
            }
        }
        return p
    }

    /** The grain's tile, with the catalogue it was made from (widgets and the editor draw at once). */
    @Volatile private var tile: Pair<Catalog, Bitmap>? = null

    /** The grain's tile as an alpha mask: full ink, and the flecks letting through less. */
    private fun tile(catalog: Catalog): Bitmap = tile?.takeIf { it.first === catalog }?.second ?: synchronized(this) {
        tile?.takeIf { it.first === catalog }?.second ?: makeTile(catalog).also { tile = catalog to it }
    }

    private fun makeTile(catalog: Catalog): Bitmap = Bitmap.createBitmap(catalog.texture.width, catalog.texture.height, Bitmap.Config.ARGB_8888).also { bmp ->
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
        for ((level, d) in catalog.texture.flecks) {
            val path = runCatching { androidx.core.graphics.PathParser.createPathFromPathData(d) }.getOrNull() ?: continue
            p.color = Color.argb(level, 0, 0, 0)
            c.drawPath(path, p)
        }
    }

    /**
     * Draws [day] at [percent] with its box's left edge at [left], top at [top], [heightPx] tall,
     * in [color]; [texture] lays the pen's grain over it. [under], when given, draws first in the
     * same place (outline, weight, glow), with the path already in place.
     */
    fun draw(
        ctx: Context, canvas: Canvas, day: Day, percent: Float, left: Float, top: Float, heightPx: Float,
        paint: Paint, texture: Boolean, under: ((Path) -> Unit)? = null,
    ) {
        val catalog = catalog(ctx)
        val k = heightPx / catalog.height
        val m = Matrix().apply { setScale(k, k); postTranslate(left, top) }
        val shape = path(day, percent).apply { transform(m) }
        under?.invoke(shape)
        if (!texture) {
            canvas.drawPath(shape, paint)
            return
        }
        val bounds = RectF().also { shape.computeBounds(it, true) }
        bounds.inset(-2f, -2f)
        val layer = canvas.saveLayer(bounds, null)
        canvas.drawPath(shape, paint)
        // The grain in the word's own scale (k), never stretched with its width.
        val shader = BitmapShader(tile(catalog), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(left, top) })
        }
        canvas.drawRect(bounds, Paint().apply {
            this.shader = shader
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        canvas.restoreToCount(layer)
    }

    /** «السبت» at 100% with its grain, [heightPx] tall: the font's small sample in the editor. */
    fun sample(ctx: Context, heightPx: Int, color: Int): Bitmap {
        val catalog = catalog(ctx)
        val day = catalog.days.getValue("saturday")
        val w = (heightPx * day.baseWidth / catalog.height).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        draw(ctx, Canvas(bmp), day, 100f, 0f, 0f, heightPx.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }, texture = true)
        return bmp
    }
}
