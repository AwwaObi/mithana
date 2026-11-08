package com.adhan.widget

import android.content.Context
import java.time.LocalDate
import kotlin.math.ceil

/**
 * A planned khatma: the pages from the chosen start to the end spread evenly over the chosen days,
 * or a set number of pages a day. Reading moves it on by itself: the furthest page reached since
 * the start counts.
 */
object Khatma {
    const val PAGES = 604

    private fun sp(ctx: Context) = ctx.getSharedPreferences("quran", Context.MODE_PRIVATE)

    fun active(ctx: Context) = sp(ctx).getInt("khatma_days", 0) > 0
    fun days(ctx: Context) = sp(ctx).getInt("khatma_days", 0)

    /** The page (0-based) the plan starts from: the first page unless the user picked another. */
    fun from(ctx: Context) = sp(ctx).getInt("khatma_from", 0).coerceIn(0, PAGES - 1)

    /** Pages a day the user typed in (0: the plan is by a number of days). */
    fun perDay(ctx: Context) = sp(ctx).getInt("khatma_per_day", 0)

    /** Days a plan of [perDay] pages a day takes from page [from]. */
    fun daysFor(perDay: Int, from: Int): Int =
        ceil((PAGES - from.coerceIn(0, PAGES - 1)) / perDay.coerceIn(1, PAGES).toDouble()).toInt().coerceAtLeast(1)

    /** Starts a plan of [days] days today, from page [from] (0-based). */
    fun start(ctx: Context, days: Int, today: LocalDate, from: Int = from(ctx)) {
        begin(ctx, days, 0, today, from)
    }

    /** Starts a plan of [perDay] pages a day today, from page [from]. */
    fun startPerDay(ctx: Context, perDay: Int, today: LocalDate, from: Int = from(ctx)) {
        val p = perDay.coerceIn(1, PAGES)
        begin(ctx, daysFor(p, from), p, today, from)
    }

    /**
     * Moves where the wird starts: the plan begins again today from [page], the same way
     * (the same pages a day, or the same days); without a plan it is kept for the next one.
     */
    fun setFrom(ctx: Context, page: Int, today: LocalDate) {
        val from = page.coerceIn(0, PAGES - 1)
        sp(ctx).edit().putInt("khatma_from", from).apply()
        if (!active(ctx)) return
        val per = perDay(ctx)
        if (per > 0) startPerDay(ctx, per, today, from) else start(ctx, days(ctx), today, from)
    }

    private fun begin(ctx: Context, days: Int, perDay: Int, today: LocalDate, from: Int) {
        val f = from.coerceIn(0, PAGES - 1)
        sp(ctx).edit().putInt("khatma_days", days).putInt("khatma_per_day", perDay).putInt("khatma_from", f)
            .putLong("khatma_start", today.toEpochDay()).putInt("khatma_reached", f - 1)
            .putLong("khatma_started_at", System.currentTimeMillis()).apply()
        KhatmaPageWidget.refresh(ctx)
    }

    /** When the plan began (ms): a plan started again is a new one, with new benefits. */
    fun startedAt(ctx: Context) = sp(ctx).getLong("khatma_started_at", 0L)

    fun stop(ctx: Context) {
        sp(ctx).edit().remove("khatma_days").remove("khatma_start").remove("khatma_reached")
            .remove("khatma_per_day").apply()
        KhatmaPageWidget.refresh(ctx)
    }

    /** The day's pages shared over the five prayers (the khatma widget), or one wird for the day. */
    fun byPrayer(ctx: Context) = sp(ctx).getBoolean("khatma_by_prayer", false)
    fun setByPrayer(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("khatma_by_prayer", v).apply()
        KhatmaPageWidget.refresh(ctx)
    }

    /** A page read from the widget: counts even after a long gap (the widget only offers today's pages). */
    fun markRead(ctx: Context, page: Int) {
        if (!active(ctx) || page <= reached(ctx)) return
        sp(ctx).edit().putInt("khatma_reached", page.coerceAtMost(PAGES - 1)).apply()
        if (page >= PAGES - 1) ReadingLog.khatmaDone(ctx, startedAt(ctx))
    }

    /** The furthest page (0-based) read in this plan, the page before the start before any. */
    fun reached(ctx: Context) = sp(ctx).getInt("khatma_reached", -1)

    /** Called as the reader moves: only going further counts. */
    fun onPage(ctx: Context, page: Int) {
        if (!active(ctx) || page <= reached(ctx)) return
        // A jump far ahead (opening another sura to look something up) is not reading.
        if (page > reached(ctx) + 30) return
        sp(ctx).edit().putInt("khatma_reached", page).apply()
        if (page >= PAGES - 1) ReadingLog.khatmaDone(ctx, startedAt(ctx))
        KhatmaPageWidget.refresh(ctx)
    }

    /** Today's share: first and last page (0-based) and which day of the plan (1-based). */
    class Today(val from: Int, val to: Int, val day: Int, val days: Int)

    fun today(ctx: Context, today: LocalDate): Today? {
        val days = days(ctx).takeIf { it > 0 } ?: return null
        val start = sp(ctx).getLong("khatma_start", today.toEpochDay())
        val index = (today.toEpochDay() - start).toInt()
        val per = perDay(ctx)
        return if (per > 0) planPerDay(per, index, from(ctx)) else plan(days, index, from(ctx))
    }

    /** Pure, for the tests: day [index] (0-based) of a [days]-day plan from page [start]. */
    fun plan(days: Int, index: Int, start: Int = 0): Today {
        val i = index.coerceIn(0, days - 1)
        val s = start.coerceIn(0, PAGES - 1)
        val per = (PAGES - s) / days.toDouble()
        val from = (s + ceil(per * i).toInt()).coerceAtMost(PAGES - 1)
        val to = (s + ceil(per * (i + 1)).toInt() - 1).coerceIn(from, PAGES - 1)
        return Today(from, to, i + 1, days)
    }

    /** Pure: day [index] of a plan of [perDay] pages a day from page [start] (the last day may be shorter). */
    fun planPerDay(perDay: Int, index: Int, start: Int = 0): Today {
        val s = start.coerceIn(0, PAGES - 1)
        val p = perDay.coerceIn(1, PAGES)
        val days = daysFor(p, s)
        val i = index.coerceIn(0, days - 1)
        val from = (s + p * i).coerceAtMost(PAGES - 1)
        val to = (from + p - 1).coerceAtMost(PAGES - 1)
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
