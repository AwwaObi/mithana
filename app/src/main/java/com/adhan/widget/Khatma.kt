package com.adhan.widget

import android.content.Context
import java.time.LocalDate
import kotlin.math.ceil

/**
 * A planned khatma: the 604 pages spread evenly over the chosen days, from the page the plan
 * started on. Reading moves it on by itself: the furthest page reached since the start counts.
 */
object Khatma {
    const val PAGES = 604

    private fun sp(ctx: Context) = ctx.getSharedPreferences("quran", Context.MODE_PRIVATE)

    fun active(ctx: Context) = sp(ctx).getInt("khatma_days", 0) > 0
    fun days(ctx: Context) = sp(ctx).getInt("khatma_days", 0)

    /** Starts a plan of [days] days today, from the first page. */
    fun start(ctx: Context, days: Int, today: LocalDate) = sp(ctx).edit()
        .putInt("khatma_days", days).putLong("khatma_start", today.toEpochDay()).putInt("khatma_reached", -1).apply()

    fun stop(ctx: Context) = sp(ctx).edit().remove("khatma_days").remove("khatma_start").remove("khatma_reached").apply()

    /** The furthest page (0-based) read in this plan, -1 before any. */
    fun reached(ctx: Context) = sp(ctx).getInt("khatma_reached", -1)

    /** Called as the reader moves: only going further counts. */
    fun onPage(ctx: Context, page: Int) {
        if (!active(ctx) || page <= reached(ctx)) return
        // A jump far ahead (opening another sura to look something up) is not reading.
        if (page > reached(ctx) + 30) return
        sp(ctx).edit().putInt("khatma_reached", page).apply()
    }

    /** Today's share: first and last page (0-based) and which day of the plan (1-based). */
    class Today(val from: Int, val to: Int, val day: Int, val days: Int)

    fun today(ctx: Context, today: LocalDate): Today? {
        val days = days(ctx).takeIf { it > 0 } ?: return null
        val start = sp(ctx).getLong("khatma_start", today.toEpochDay())
        return plan(days, (today.toEpochDay() - start).toInt())
    }

    /** Pure, for the tests: day [index] (0-based) of a [days]-day plan. */
    fun plan(days: Int, index: Int): Today {
        val i = index.coerceIn(0, days - 1)
        val per = PAGES / days.toDouble()
        val from = ceil(per * i).toInt().coerceAtMost(PAGES - 1)
        val to = (ceil(per * (i + 1)).toInt() - 1).coerceIn(from, PAGES - 1)
        return Today(from, to, i + 1, days)
    }

    /** «ورد اليوم: صفحة ٢١ إلى ٤٠ · باقي ٥» or «تم ورد اليوم». */
    fun line(ctx: Context, today: LocalDate): String? {
        val d = today(ctx, today) ?: return null
        val r = reached(ctx)
        val left = (d.to - maxOf(r, d.from - 1)).coerceAtLeast(0)
        return when {
            r >= PAGES - 1 -> t("ختمت القرآن، تقبّل الله منك")
            left == 0 -> t("تم ورد اليوم ({0} من {1}) · تقبّل الله", d.day, d.days)
            else -> t("ورد اليوم ({0} من {1}): صفحة {2} إلى {3} · باقي {4} صفحة", d.day, d.days, d.from + 1, d.to + 1, left)
        }
    }

    /** Where today's reading goes on (0-based page). */
    fun nextPage(ctx: Context, today: LocalDate): Int? {
        val d = today(ctx, today) ?: return null
        return (maxOf(reached(ctx) + 1, d.from)).coerceAtMost(PAGES - 1)
    }
}
