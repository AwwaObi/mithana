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

/** Place in the day: 0 = sunrise, 0.5 = sunset, back to 1 = next sunrise. */
object SkyColors {
    /** Place in the day from the sun's / moon's progress. */
    fun place(c: SunProgress.Cycle): Float = if (c.day) c.fraction * 0.5f else 0.5f + c.fraction * 0.5f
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
