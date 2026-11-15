package com.adhan.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor

/** The moon's phase on a given moment (pure, so it is unit-tested). */
object MoonPhase {
    /** Mean length of a lunar month, in days. */
    const val SYNODIC = 29.530588853

    /** A known new moon: 6 January 2000, 18:14 UTC. */
    private const val NEW_MOON_2000 = 947_182_440_000L

    /**
     * [age]: days since the last new moon (0 ≤ age < 29.53); [lit]: the lit share of the disc
     * (0 = new, 1 = full); [waxing]: growing towards full (lit on the right, seen from Arabia).
     */
    data class Phase(val age: Double, val lit: Double, val waxing: Boolean)

    fun of(millis: Long): Phase {
        val days = (millis - NEW_MOON_2000) / 86_400_000.0
        val age = days - SYNODIC * floor(days / SYNODIC)
        val lit = (1 - cos(2 * PI * age / SYNODIC)) / 2
        return Phase(age, lit, age < SYNODIC / 2)
    }

    fun name(p: Phase): String = when {
        p.lit < 0.03 -> t("محاق")
        p.lit > 0.97 -> t("بدر")
        p.lit < 0.4 -> t("هلال")
        p.lit < 0.6 -> if (p.waxing) t("تربيع أول") else t("تربيع أخير")
        else -> t("أحدب")
    }
}

/**
 * The card's sky colours through the whole day, blended smoothly (pure, so it is unit-tested).
 * [at] takes the place in the day: 0 = sunrise, 0.5 = sunset, back to 1 = next sunrise.
 */
object SkyColors {
    /** Place in the day and three gradient colours (top corner to bottom corner). */
    private class Key(val p: Float, val colors: IntArray)

    private fun k(p: Float, a: Long, b: Long, c: Long) = Key(p, intArrayOf(a.toInt(), b.toInt(), c.toInt()))

    // By day soft gold, by night black and mauve, through muted amber and plum at the edges of
    // the day. Kept calm (low saturation), and dark behind the text so it stands out clearly.
    private val KEYS = listOf(
        k(0.00f, 0xFF231E18, 0xFF473826, 0xFF92754C),  // sunrise: muted amber
        k(0.08f, 0xFF2A2215, 0xFF4E3F23, 0xFFA2874B),  // morning: soft gold
        k(0.25f, 0xFF322A17, 0xFF564728, 0xFFB29751),  // midday: warm sand gold
        k(0.40f, 0xFF2A2116, 0xFF4E3C25, 0xFF97744B),  // afternoon
        k(0.50f, 0xFF1C1519, 0xFF392830, 0xFF7B594A),  // sunset: dusty plum
        k(0.58f, 0xFF100E13, 0xFF1F1823, 0xFF45374A),  // dusk: soft mauve
        k(0.75f, 0xFF060607, 0xFF120F15, 0xFF302636),  // midnight: black and mauve
        k(0.92f, 0xFF0A090C, 0xFF1C161F, 0xFF473844),  // before dawn
        k(1.00f, 0xFF231E18, 0xFF473826, 0xFF92754C),
    )

    /** Place in the day from the sun's / moon's progress. */
    fun place(c: SunProgress.Cycle): Float = if (c.day) c.fraction * 0.5f else 0.5f + c.fraction * 0.5f

    fun at(p: Float): IntArray = blendKeys(p) { it.colors.toList() }.toIntArray()

    private fun blendKeys(p0: Float, pick: (Key) -> List<Int>): List<Int> {
        val p = p0 - kotlin.math.floor(p0)
        val i = KEYS.indexOfLast { it.p <= p }.coerceIn(0, KEYS.size - 2)
        val a = KEYS[i]
        val b = KEYS[i + 1]
        // Linear: the colour moves at an even pace from one moment of the day to the next.
        val t = ((p - a.p) / (b.p - a.p)).coerceIn(0f, 1f)
        return pick(a).zip(pick(b)) { x, y -> mix(x, y, t) }
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 255) + (((b shr s) and 255) - ((a shr s) and 255)) * t).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Relative brightness 0..1 (for tests and contrast checks). */
    fun luminance(c: Int): Double {
        fun lin(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(c shr 16 and 255) + 0.7152 * lin(c shr 8 and 255) + 0.0722 * lin(c and 255)
    }
}

/** The prayer card's gradient, joined to the ground at the bottom of the sky banner. */
class HeroSkyView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isDither = true }
    private val topColor = ctx.getColor(R.color.hero_top)
    private val baseColor = ctx.getColor(R.color.hero_base)

    /** The banner above: its colours for this time of day, or the theme's when it isn't there. */
    private fun banner() = (parent as? ViewGroup)?.findViewById<SunTrackView>(R.id.sunTrack)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density
        val start = (parent as? ViewGroup)?.findViewById<View>(R.id.skyBanner)?.height?.toFloat()
            ?.takeIf { it > 0f } ?: 196 * d
        val (top, bottom) = banner()?.lowerColors() ?: (topColor to baseColor)
        paint.shader = LinearGradient(
            0f, start, 0f, h,
            top, bottom, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }
}
