package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Where the sun (or, at night, the moon) is in the day (pure, so it is unit-tested). */
object SunProgress {
    enum class Phase { BEFORE_SUNRISE, DAYLIGHT, AFTER_SUNSET, UNKNOWN }

    data class State(val phase: Phase, val fraction: Float)

    /**
     * progress = (now − sunrise) / (sunset − sunrise), clamped to 0..1: at the start before
     * sunrise, at the end after sunset. Missing or impossible times give [Phase.UNKNOWN].
     */
    fun of(now: Long, sunrise: Long?, sunset: Long?): State {
        if (sunrise == null || sunset == null || sunset <= sunrise) return State(Phase.UNKNOWN, 0f)
        return when {
            now < sunrise -> State(Phase.BEFORE_SUNRISE, 0f)
            now >= sunset -> State(Phase.AFTER_SUNSET, 1f)
            else -> State(Phase.DAYLIGHT, ((now - sunrise).toDouble() / (sunset - sunrise)).toFloat().coerceIn(0f, 1f))
        }
    }

    /** Whole day: [day] is the sun's way from sunrise to sunset; [night] the night's way to sunrise. */
    data class Cycle(val day: Boolean, val fraction: Float, val known: Boolean)

    /**
     * The full day: by day the sun's share of the daylight; by night how much of the night (from
     * the last sunset to the next sunrise) has passed. Unknown times give known = false.
     */
    fun cycle(now: Long, sunrise: Long?, sunset: Long?, lastSunset: Long?, nextSunrise: Long?): Cycle {
        val s = of(now, sunrise, sunset)
        return when (s.phase) {
            Phase.UNKNOWN -> Cycle(day = true, fraction = 0f, known = false)
            Phase.DAYLIGHT -> Cycle(day = true, fraction = s.fraction, known = true)
            Phase.BEFORE_SUNRISE -> night(now, lastSunset, sunrise)
            Phase.AFTER_SUNSET -> night(now, sunset, nextSunrise)
        }
    }

    private fun night(now: Long, from: Long?, to: Long?): Cycle {
        if (from == null || to == null || to <= from) return Cycle(day = false, fraction = 0f, known = false)
        return Cycle(day = false, fraction = ((now - from).toDouble() / (to - from)).toFloat().coerceIn(0f, 1f), known = true)
    }
}

/**
 * The sky section at the top of the times card. By day the sun climbs a smooth arc from sunrise
 * in the east (left, as when facing south) to its highest point at solar noon and down to sunset
 * in the west (right), while the sky goes from dawn through daylight and golden hour to sunset.
 * By night the moon, in tonight's real phase, crosses the same arc back from sunset towards the
 * next sunrise under a navy sky with stars. Under the two ends: sunrise and sunset with their
 * times; the one already passed is dimmed and the next one is gold. Everything is drawn here
 * from the times it is given (no pictures), and it redraws only when the sun or moon has moved.
 */
class SunTrackView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val d = resources.displayMetrics.density
    private val gold = ctx.getColor(R.color.hero_gold)
    private val text = ctx.getColor(R.color.hero_text)
    private val dim = ctx.getColor(R.color.hero_text_dim)
    // Smooth edges everywhere; dithering keeps the soft glows from showing colour steps.
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val rays = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val ray = Path()
    private val label = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val oval = RectF()
    private val ridge = Path()
    private val lit = Path()
    private val bodyCutout = Path()
    private val disc = RectF()
    private var phase = MoonPhase.of(System.currentTimeMillis())
    private val riseIcon = ctx.getDrawable(R.drawable.ic_p_sunrise)!!.mutate()
    private val setIcon = ctx.getDrawable(R.drawable.ic_p_maghrib)!!.mutate()

    private var cycle = SunProgress.Cycle(day = true, fraction = 0f, known = false)
    private var riseTime = ""
    private var setTime = ""

    /** The app's font, for the labels. */
    var typeface: Typeface? = null
        set(v) {
            field = v
            label.typeface = v
            invalidate()
        }

    /** The ends' times: by day today's sunrise and sunset; by night the last sunset and the next sunrise. */
    fun setTimes(sunriseLabel: String, sunsetLabel: String) {
        if (sunriseLabel == riseTime && sunsetLabel == setTime) return
        riseTime = sunriseLabel
        setTime = sunsetLabel
        invalidate()
    }

    /**
     * The lower part of the card under the banner (day, date, countdown), from top to bottom: the
     * hills' colour for this time of day, darkened so white text always reads clearly on it.
     */
    fun lowerColors(): Pair<Int, Int> {
        val sky = skyAt(if (cycle.known) SkyColors.place(cycle) else 0.75f)
        val hill = mix(sky.bottom, 0xFF05070D.toInt(), 0.72f)
        return mix(hill, 0xFF05070D.toInt(), 0.1f) to mix(hill, 0xFF05070D.toInt(), 0.5f)
    }

    /** Moves the sun or moon ([m]: tonight's phase); redraws only when it has visibly moved. */
    fun update(c: SunProgress.Cycle, m: MoonPhase.Phase) {
        if (c.day == cycle.day && c.known == cycle.known && abs(c.fraction - cycle.fraction) < 0.002f &&
            abs(m.lit - phase.lit) < 0.01
        ) return
        cycle = c
        phase = m
        // The lower part of the card takes the same time of day.
        rootView.findViewById<View>(R.id.heroSky)?.invalidate()
        contentDescription = when {
            !c.known -> t("وقت الشروق والغروب غير متاح")
            c.day -> t("الشمس: مضى {0}٪ من النهار · الشروق {1} · الغروب {2}", (c.fraction * 100).toInt(), riseTime, setTime)
            else -> t("الليل: مضى {0}٪ منه · القمر {1} · الغروب {2} · الشروق {3}", (c.fraction * 100).toInt(), MoonPhase.name(m), setTime, riseTime)
        }
        invalidate()
    }

    private fun alpha(c: Int, a: Float) = (c and 0x00FFFFFF) or ((255 * a.coerceIn(0f, 1f)).toInt() shl 24)

    /** How much the stars show: none by day, fading in after dusk and out before dawn. */
    private fun starsAt(p: Float): Float = when {
        p < 0.52f -> 0f
        p < 0.62f -> (p - 0.52f) / 0.10f
        p < 0.88f -> 1f
        p < 0.98f -> (0.98f - p) / 0.10f
        else -> 0f
    }

    /** Fixed star positions (fractions of the window), the same on every draw. */
    private val stars: List<FloatArray> = run {
        var seed = 0x2F6E2B1
        fun next(): Float {
            seed = seed * 1103515245 + 12345
            return ((seed ushr 8) and 0xFFFF) / 65535f
        }
        List(46) { floatArrayOf(next(), next() * 0.78f, 0.5f + next(), 0.35f + next() * 0.65f) }
    }

    /**
     * The sun as it looks at this time: [h] is its height (0 on the horizon, 1 at midday),
     * [evening] after midday. Low, it is bigger, deep orange to red, with a wide haze and short
     * rays; high, it is smaller, pale gold, with longer rays. A soft halo, a disc that is brighter
     * at its heart, and many fine rays that fade towards their tips.
     */
    private fun drawSun(canvas: Canvas, x: Float, y: Float, h: Float, evening: Boolean) {
        val low = if (evening) 0xFFFF5733.toInt() else 0xFFFF8C5A.toInt()
        val c = mix(low, 0xFFFFD866.toInt(), Math.pow(h.toDouble(), 0.6).toFloat())
        val rgb = c and 0x00FFFFFF
        val r = (8.5f - 2f * h) * d
        val haze = (30f - 8f * h) * d
        glow.shader = RadialGradient(
            x, y, haze,
            intArrayOf(rgb or 0x70000000, rgb or 0x24000000, rgb),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, haze, glow)
        glow.shader = null

        // Many fine rays, long and short in turn, fading out towards their tips.
        val inner = r + 1.8f * d
        val reach = inner + (6f + 5f * h) * d
        rays.shader = RadialGradient(
            x, y, reach,
            intArrayOf(rgb or 0xD9000000.toInt(), rgb or 0x8C000000.toInt(), rgb),
            floatArrayOf(inner / reach, 0.7f, 1f),
            Shader.TileMode.CLAMP,
        )
        val count = 32
        for (i in 0 until count) {
            val long = i % 2 == 0
            val a = 2 * PI / count * i + PI / count * (1 - h)  // turns a little as the sun climbs
            val len = if (long) reach - inner else (reach - inner) * 0.55f
            val half = if (long) 0.55f * d else 0.4f * d
            val c0 = cos(a).toFloat()
            val s0 = sin(a).toFloat()
            ray.reset()
            ray.moveTo(x + c0 * inner - s0 * half, y + s0 * inner + c0 * half)
            ray.lineTo(x + c0 * (inner + len), y + s0 * (inner + len))
            ray.lineTo(x + c0 * inner + s0 * half, y + s0 * inner - c0 * half)
            ray.close()
            canvas.drawPath(ray, rays)
        }
        rays.shader = null

        dot.shader = RadialGradient(
            x - r * 0.3f, y - r * 0.3f, r * 1.3f,
            mix(c, 0xFFFFFFFF.toInt(), 0.6f), c,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, r, dot)
        dot.shader = null
    }

    /**
     * The moon as it is tonight: a faint dark disc, and its lit part bounded by the edge on the
     * lit side (the right while waxing) and the terminator, an ellipse, inside. Low in the sky it
     * is warm amber, high up pale silver, with a cool halo.
     */
    private fun drawMoon(canvas: Canvas, x: Float, y: Float, r: Float, h: Float) {
        val pale = mix(0xFFFFD39A.toInt(), 0xFFEEF2FA.toInt(), Math.pow(h.toDouble(), 0.6).toFloat())
        glow.shader = RadialGradient(
            x, y, 22 * d,
            intArrayOf((pale and 0x00FFFFFF) or 0x48000000, (pale and 0x00FFFFFF) or 0x14000000, pale and 0x00FFFFFF),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, 22 * d, glow)
        glow.shader = null
        dot.color = (pale and 0x00FFFFFF) or 0x2E000000
        canvas.drawCircle(x, y, r, dot)
        if (phase.lit < 0.01) return
        val right = phase.waxing
        val k = 2 * PI * phase.age / MoonPhase.SYNODIC
        val rx = (r * abs(cos(k))).toFloat()
        lit.reset()
        disc.set(x - r, y - r, x + r, y + r)
        lit.arcTo(disc, -90f, if (right) 180f else -180f, true)
        disc.set(x - rx, y - r, x + rx, y + r)
        lit.arcTo(disc, 90f, if (right == (phase.lit < 0.5)) -180f else 180f, false)
        lit.close()
        dot.color = pale
        canvas.drawPath(lit, dot)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val known = cycle.known
        val p = if (known) SkyColors.place(cycle) else 0.75f
        val sky = skyAt(p)

        // The banner fills the card's top; the city and date sit over its right third, the arc
        // with the sunrise and sunset columns on the left two thirds (as when facing south:
        // sunrise on the left, sunset on the right, whatever the text direction).
        val base = h * 0.68f  // the horizon
        val left = w * 0.22f
        val right = w * 0.78f
        val cx = (left + right) / 2
        val rx = (right - left) / 2
        // A wide arc that fills the sky under the city line.
        val ry = (rx * 0.68f).coerceAtMost(base - 48 * d).coerceAtLeast(8 * d)
        oval.set(cx - rx, base - ry, cx + rx, base + ry)
        val night = mix(sky.top, 0xFF070A12.toInt(), 0.55f)

        // Sky down to the horizon.
        fill.shader = LinearGradient(
            0f, 0f, 0f, base,
            intArrayOf(sky.top, mix(sky.top, sky.bottom, 0.45f), sky.bottom),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, base + 1, fill)
        fill.shader = null

        // Stars, by night only.
        val starAlpha = starsAt(p)
        if (starAlpha > 0f) {
            for (s in stars) {
                fill.color = alpha(0xFFEAF0FF.toInt(), starAlpha * s[3] * 0.85f)
                canvas.drawCircle(s[0] * w, s[1] * base, s[2] * 0.75f * d, fill)
            }
        }

        // Where the sun or moon is: by day from sunrise (left), by night from sunset (right).
        val f = if (known) cycle.fraction else 0f
        val angle = (PI * f).toFloat()
        val x = if (cycle.day) cx - rx * cos(angle) else cx + rx * cos(angle)
        val height = sin(angle)
        // Near the ends the body sinks a little below the horizon: it rises out of it and sets behind it.
        val edge = (minOf(f, 1 - f) / 0.03f).coerceIn(0f, 1f)
        val sink = (1 - edge * edge * (3 - 2 * edge)) * 6 * d
        val y = base - ry * height + sink

        // The glow along the horizon, strongest under the sun when it is low.
        val glowX = if (known && cycle.day) x else cx
        val strength = sky.glowStrength * if (known && cycle.day) (1f - 0.5f * height) else 1f
        canvas.save()
        canvas.scale(1f, 0.38f, glowX, base)
        glow.shader = RadialGradient(
            glowX, base, w * 0.42f,
            intArrayOf(alpha(sky.glow, strength), alpha(sky.glow, strength * 0.35f), alpha(sky.glow, 0f)),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(glowX, base, w * 0.42f, glow)
        glow.shader = null
        canvas.restore()

        // The far mountain range, tall and hazy in the sky's colour, behind the arc and the sun.
        val hill = mix(sky.bottom, 0xFF05070D.toInt(), 0.72f)
        mountains(canvas, w, base, 30 * d, 0.6f, 1.7f, alpha(mix(sky.bottom, hill, 0.5f), 0.9f))

        // The arc: a faint smooth track ahead, gold behind the sun (silver behind the moon).
        bodyCutout.rewind()
        if (known) {
            val bodyRadius = if (cycle.day) 8.5f - 2f * height else 8f
            bodyCutout.addCircle(x, y, (bodyRadius + 1.3f) * d, Path.Direction.CW)
        }
        val arcLayer = canvas.save()
        if (known) clipAwayBody(canvas)
        arc.strokeWidth = 1.6f * d
        arc.color = alpha(0xFFFFFFFF.toInt(), 0.4f)
        canvas.drawArc(oval, 180f, 180f, false, arc)
        if (known) {
            arc.strokeWidth = 2.2f * d
            arc.color = if (cycle.day) gold else alpha(0xFFD9E2F2.toInt(), 0.8f)
            val sweep = 180f * f
            if (cycle.day) canvas.drawArc(oval, 180f, sweep, false, arc)
            else canvas.drawArc(oval, 360f - sweep, sweep, false, arc)
        }
        canvas.restoreToCount(arcLayer)

        // The sun or moon; only what is above the horizon shows.
        if (known) {
            canvas.save()
            canvas.clipRect(0f, 0f, w, base - 0.6f * d)
            if (cycle.day) drawSun(canvas, x, y, height, evening = f > 0.5f) else drawMoon(canvas, x, y, 8 * d, height)
            canvas.restore()
        }

        // The nearer mountain range, lower and darker, in front of the sun or moon low in the sky.
        mountains(canvas, w, base, 16 * d, 1.25f, 4.1f, alpha(hill, 0.98f))

        // The ground: from the hills down into the lower part's colour for this time of day.
        val groundTop = lowerColors().first
        fill.shader = LinearGradient(
            0f, base, 0f, h,
            intArrayOf(alpha(hill, 0.98f), mix(hill, groundTop, 0.6f), groundTop),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, base, w, h, fill)
        fill.shader = null

        // Darker towards the right, where the city and date are read, and a touch at the left edge.
        // A soft shade in the top right corner, where the city is read.
        glow.shader = RadialGradient(w, 0f, w * 0.45f, alpha(night, 0.5f), alpha(night, 0f), Shader.TileMode.CLAMP)
        canvas.drawCircle(w, 0f, w * 0.45f, glow)
        glow.shader = null

        // The horizon line between the two ends, a little past them, and the end points.
        val horizonLayer = canvas.save()
        if (known) clipAwayBody(canvas)
        arc.strokeWidth = 1f * d
        arc.color = alpha(0xFFFFFFFF.toInt(), 0.3f)
        canvas.drawLine(left - 14 * d, base, right + 14 * d, base, arc)
        fill.color = alpha(gold, 0.95f)
        canvas.drawCircle(left, base, 3f * d, fill)
        canvas.drawCircle(right, base, 3f * d, fill)
        canvas.restoreToCount(horizonLayer)

        // Sunrise beside the arc's left end, sunset beside its right end. The one passed is
        // dimmed; the next one is gold.
        if (!known) {
            label.textSize = 14 * d
            label.color = dim
            label.textAlign = Paint.Align.CENTER
            canvas.drawText("—", cx, base + 24 * d, label)
        } else {
            val riseNext = !cycle.day
            drawEnd(canvas, riseIcon, t("الشروق"), riseTime, w * 0.1f, base, next = riseNext)
            drawEnd(canvas, setIcon, t("الغروب"), setTime, w * 0.9f, base, next = !riseNext)
        }
    }

    @Suppress("DEPRECATION")
    private fun clipAwayBody(canvas: Canvas) {
        if (android.os.Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(bodyCutout)
        else canvas.clipPath(bodyCutout, android.graphics.Region.Op.DIFFERENCE)
    }

    /**
     * One mountain range along the horizon, up to [peak] high: sharp peaks and valleys from two
     * triangle waves of different lengths ([scale] makes them narrower, [shift] moves them), so the
     * same range is drawn every time.
     */
    private fun mountains(canvas: Canvas, w: Float, base: Float, peak: Float, scale: Float, shift: Float, color: Int) {
        fun tri(x: Float): Float {
            val f = x - kotlin.math.floor(x)
            return 1f - 2f * abs(f - 0.5f)
        }
        ridge.reset()
        ridge.moveTo(0f, base)
        var px = 0f
        val step = 2 * d
        while (px <= w + step) {
            val u = px / d * scale / 100f + shift
            val hgt = 0.62f * tri(u) + 0.28f * tri(u * 2.3f + 0.37f) + 0.1f * tri(u * 5.1f + 0.71f)
            ridge.lineTo(px, base - peak * (0.18f + 0.82f * hgt * hgt))
            px += step
        }
        ridge.lineTo(w, base)
        ridge.close()
        fill.color = color
        canvas.drawPath(ridge, fill)
    }

    /** One end's column, centred on [colX]: its icon over the horizon, then its name and time. */
    private fun drawEnd(
        canvas: Canvas, icon: android.graphics.drawable.Drawable, name: String, time: String,
        colX: Float, base: Float, next: Boolean,
    ) {
        val passed = alpha(dim, 0.5f)
        val iconSize = 22 * d
        icon.setTint(if (next) gold else passed)
        icon.setBounds(
            (colX - iconSize / 2).toInt(), (base - iconSize - 6 * d).toInt(),
            (colX + iconSize / 2).toInt(), (base - 6 * d).toInt(),
        )
        icon.draw(canvas)
        label.textAlign = Paint.Align.CENTER
        label.typeface = typeface
        label.textSize = minOf(12.5f * resources.displayMetrics.scaledDensity, 15 * d)
        // Centred on its column: a longer name (other languages) shrinks to stay inside the card,
        // and one still too long moves in from the card's side.
        val room = 2 * minOf(colX, width - colX) - 8 * d
        while (label.measureText(name) > room && label.textSize > 10 * d) label.textSize -= 0.5f * d
        val half = label.measureText(name) / 2 + 8 * d
        label.color = if (next) gold else passed
        canvas.drawText(name, colX.coerceIn(minOf(half, width / 2f), maxOf(width - half, width / 2f)), base + 16 * d, label)
        label.textSize = minOf(16f * resources.displayMetrics.scaledDensity, 19 * d)
        label.typeface = Typeface.create(typeface, Typeface.BOLD)
        label.color = if (next) text else passed
        canvas.drawText(time, colX, base + 44 * d, label)
        label.typeface = typeface
    }

    companion object {
        /**
         * The banner's sky through the day ([p]: 0 sunrise, 0.5 sunset, 1 the next sunrise): its top
         * and horizon colours, and the glow along the horizon (colour and strength).
         */
        class Sky(val p: Float, val top: Int, val bottom: Int, val glow: Int, val glowStrength: Float)

        private val skies = listOf(
            Sky(0.00f, 0xFF1A2036.toInt(), 0xFF5A3A3A.toInt(), 0xFFFF8A3D.toInt(), 0.85f),  // sunrise
            Sky(0.06f, 0xFF1C3156.toInt(), 0xFF7D6656.toInt(), 0xFFFFB070.toInt(), 0.5f),   // morning
            Sky(0.15f, 0xFF13336A.toInt(), 0xFF4A86C8.toInt(), 0xFFFFE7A8.toInt(), 0.32f),  // daylight
            Sky(0.35f, 0xFF13336A.toInt(), 0xFF4A86C8.toInt(), 0xFFFFE7A8.toInt(), 0.32f),
            Sky(0.44f, 0xFF1E2C50.toInt(), 0xFF946848.toInt(), 0xFFFF9A4A.toInt(), 0.6f),   // golden hour
            Sky(0.50f, 0xFF1C1A30.toInt(), 0xFF7A3328.toInt(), 0xFFFF6A2A.toInt(), 0.9f),   // sunset
            Sky(0.56f, 0xFF0B1024.toInt(), 0xFF2A2340.toInt(), 0xFF8A4A6A.toInt(), 0.3f),   // dusk
            Sky(0.65f, 0xFF050816.toInt(), 0xFF101B38.toInt(), 0xFF3A5A9A.toInt(), 0.12f),  // night
            Sky(0.90f, 0xFF050816.toInt(), 0xFF101B38.toInt(), 0xFF3A5A9A.toInt(), 0.12f),
            Sky(0.96f, 0xFF0B1022.toInt(), 0xFF2E2A44.toInt(), 0xFFC07050.toInt(), 0.35f),  // before dawn
            Sky(1.00f, 0xFF1A2036.toInt(), 0xFF5A3A3A.toInt(), 0xFFFF8A3D.toInt(), 0.85f),
        )

        fun skyAt(p0: Float): Sky {
            val p = p0 - kotlin.math.floor(p0)
            val i = skies.indexOfLast { it.p <= p }.coerceIn(0, skies.size - 2)
            val a = skies[i]
            val b = skies[i + 1]
            val t = ((p - a.p) / (b.p - a.p)).coerceIn(0f, 1f)
            return Sky(p, mix(a.top, b.top, t), mix(a.bottom, b.bottom, t), mix(a.glow, b.glow, t),
                a.glowStrength + (b.glowStrength - a.glowStrength) * t)
        }

        private fun mix(a: Int, b: Int, t: Float): Int {
            val u = t.coerceIn(0f, 1f)
            fun ch(sh: Int) = (((a shr sh) and 255) + (((b shr sh) and 255) - ((a shr sh) and 255)) * u).toInt()
            val al = (((a ushr 24) and 255) + (((b ushr 24) and 255) - ((a ushr 24) and 255)) * u).toInt()
            return (al shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
