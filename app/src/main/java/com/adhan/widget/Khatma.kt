package com.adhan.widget

import android.content.Context
import java.time.LocalDate
import kotlin.math.ceil

/**
 * A planned khatma: the pages from the chosen start to the end spread evenly over the chosen days,
 * or a set number of pages a day. Each page read is kept. Reading in the Mushaf counts only after
 * the user starts counting the wird («ابدأ حساب الورد», «أكمل الورد»…), so reading something else
 * (Surat al-Kahf on Friday) never moves it. A day's share left unread does not pass by itself: the
 * plan waits there until the user chooses to go on from where they stopped (the plan moves back)
 * or to move to today's share (the unread pages stay as «ما فاتك»).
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

    /** The most days a plan from page [from] may take: a page a day at least (and a year at most). */
    fun maxDays(from: Int): Int = minOf(365, PAGES - from.coerceIn(0, PAGES - 1))

    /**
     * Starts a plan of [days] days today, from page [from] (0-based). More days than pages left
     * (a late start page, or one moved later) would repeat the last page: the plan takes fewer.
     */
    fun start(ctx: Context, days: Int, today: LocalDate, from: Int = from(ctx)) {
        begin(ctx, days.coerceIn(1, PAGES - from.coerceIn(0, PAGES - 1)), 0, today, from)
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
            .putString(READ, encode(BooleanArray(PAGES))).remove(SETTLED)
            .putLong("khatma_started_at", System.currentTimeMillis()).apply()
        stopCounting()
        KhatmaPageWidget.refresh(ctx)
    }

    /** When the plan began (ms): a plan started again is a new one, with new benefits. */
    fun startedAt(ctx: Context) = sp(ctx).getLong("khatma_started_at", 0L)

    fun stop(ctx: Context) {
        sp(ctx).edit().remove("khatma_days").remove("khatma_start").remove("khatma_reached")
            .remove("khatma_per_day").remove(READ).remove(SETTLED).apply()
        stopCounting()
        KhatmaPageWidget.refresh(ctx)
    }

    /** The day's pages shared over the five prayers (the khatma widget), or one wird for the day. */
    fun byPrayer(ctx: Context) = sp(ctx).getBoolean("khatma_by_prayer", false)
    fun setByPrayer(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("khatma_by_prayer", v).apply()
        KhatmaPageWidget.refresh(ctx)
    }

    // ---- the pages read ----

    private const val READ = "khatma_read"
    /** Pages before this one were dealt with by «انتقل لورد اليوم»: the plan no longer waits for them. */
    private const val SETTLED = "khatma_settled"

    private fun encode(read: BooleanArray) = String(CharArray(PAGES) { if (read[it]) '1' else '0' })

    /** Which pages of the Mushaf are read in this plan. Plans from before this was kept: up to the furthest page. */
    fun readPages(ctx: Context): BooleanArray {
        val s = sp(ctx).getString(READ, null)
        if (s != null && s.length == PAGES) return BooleanArray(PAGES) { s[it] == '1' }
        val from = from(ctx)
        val reached = sp(ctx).getInt("khatma_reached", from - 1)
        return BooleanArray(PAGES) { it in from..reached }
    }

    private fun save(ctx: Context, read: BooleanArray) {
        val from = from(ctx)
        val run = (firstUnread(read, from, PAGES - 1) ?: PAGES) - 1
        // The furthest page read in a row is kept too, for a backup opened by an older version.
        sp(ctx).edit().putString(READ, encode(read)).putInt("khatma_reached", run).apply()
        if (finished(read, from)) ReadingLog.khatmaDone(ctx, startedAt(ctx))
    }

    /** Pure: the first page in [from]..[to] not read yet, or null. */
    fun firstUnread(read: BooleanArray, from: Int, to: Int): Int? =
        (from.coerceAtLeast(0)..to.coerceAtMost(PAGES - 1)).firstOrNull { !read[it] }

    /** Pure: pages in [from]..[to] not read yet. */
    fun unread(read: BooleanArray, from: Int, to: Int): Int =
        (from.coerceAtLeast(0)..to.coerceAtMost(PAGES - 1)).count { !read[it] }

    private fun finished(read: BooleanArray, from: Int) = firstUnread(read, from, PAGES - 1) == null

    /** Every page from the plan's start to the end is read. */
    fun finished(ctx: Context) = active(ctx) && finished(readPages(ctx), from(ctx))

    /** Pages of the plan read so far. */
    fun readCount(ctx: Context): Int {
        val read = readPages(ctx)
        return (from(ctx) until PAGES).count { read[it] }
    }

    /** The furthest page (0-based) read in a row from the plan's start, the page before the start before any. */
    fun reached(ctx: Context): Int = (firstUnread(readPages(ctx), from(ctx), PAGES - 1) ?: PAGES) - 1

    /** A page read from the widget: the widget only offers the wird's pages, so it always counts. */
    fun markRead(ctx: Context, page: Int) {
        if (!active(ctx) || page !in 0 until PAGES) return
        val read = readPages(ctx)
        if (read[page]) return
        read[page] = true
        save(ctx, read)
    }

    // ---- counting while reading in the Mushaf ----

    /** Reading in the Mushaf counts only from when the user starts the wird until they leave the reader. */
    @Volatile var counting = false
        private set
    /** The last page counted in this session (reading goes on from it). */
    private var lastCounted = -1
    /** Where this session began: pages before it are not counted (a page half in view above it). */
    private var anchor = 0

    /** Counting from [page] (0-based), where the reader is or is being taken. */
    fun startCounting(page: Int) {
        counting = true
        anchor = page.coerceIn(0, PAGES - 1)
        lastCounted = anchor - 1
    }

    fun stopCounting() {
        counting = false
        lastCounted = -1
    }

    /** Pure: whether [page] follows on from [last] (reading on, not a jump to another place). */
    fun follows(last: Int, page: Int) = page in (last - 1)..(last + 2)

    /** Called as the reader moves with the pages now shown ([first]..[last]). */
    fun onPages(ctx: Context, first: Int, last: Int = first) {
        if (!counting || !active(ctx) || last < anchor) return
        if (!follows(lastCounted, first) && !follows(lastCounted, last)) return
        val read = readPages(ctx)
        var changed = false
        for (p in maxOf(first, anchor, 0)..last.coerceAtMost(PAGES - 1)) if (!read[p]) {
            read[p] = true
            changed = true
        }
        lastCounted = last
        if (!changed) return
        save(ctx, read)
        KhatmaPageWidget.refresh(ctx)
    }

    // ---- the day's share ----

    /** Today's share: first and last page (0-based) and which day of the plan (1-based). */
    class Today(val from: Int, val to: Int, val day: Int, val days: Int)

    private fun shareAt(ctx: Context, index: Int): Today {
        val per = perDay(ctx)
        return if (per > 0) planPerDay(per, index, from(ctx)) else plan(days(ctx), index, from(ctx))
    }

    /** The day of the plan by the calendar (0-based), past the end on the last day. */
    private fun calendarIndex(ctx: Context, today: LocalDate): Int {
        val start = sp(ctx).getLong("khatma_start", today.toEpochDay())
        return (today.toEpochDay() - start).toInt().coerceIn(0, (days(ctx) - 1).coerceAtLeast(0))
    }

    /**
     * Pure: the earlier day the plan waits on, or null when it is on [cal]. It waits on the day of
     * the first page not read from [settled] on, when that day is before [cal].
     */
    fun waitingOn(cal: Int, days: Int, read: BooleanArray, settled: Int, share: (Int) -> Today): Int? {
        val f = firstUnread(read, settled, PAGES - 1) ?: return null
        val i = (0 until days).firstOrNull { share(it).to >= f } ?: return null
        return i.takeIf { it < cal }
    }

    private fun waiting(ctx: Context, today: LocalDate): Int? {
        if (!active(ctx)) return null
        val settled = sp(ctx).getInt(SETTLED, from(ctx)).coerceAtLeast(from(ctx))
        return waitingOn(calendarIndex(ctx, today), days(ctx), readPages(ctx), settled) { shareAt(ctx, it) }
    }

    /** A day's share was left unread: the user chooses to go on from there or to move to today's share. */
    fun needsChoice(ctx: Context, today: LocalDate) = waiting(ctx, today) != null

    /** «كمّل من حيث وقفت»: the plan moves back so the share left unread is today's. */
    fun continueFromStop(ctx: Context, today: LocalDate) {
        val i = waiting(ctx, today) ?: return
        sp(ctx).edit().putLong("khatma_start", today.toEpochDay() - i).apply()
        KhatmaPageWidget.refresh(ctx)
    }

    /** «انتقل لورد اليوم»: today's share by the calendar; the pages left before it stay as «ما فاتك». */
    fun moveToToday(ctx: Context, today: LocalDate) {
        if (!active(ctx)) return
        sp(ctx).edit().putInt(SETTLED, shareAt(ctx, calendarIndex(ctx, today)).from).apply()
        KhatmaPageWidget.refresh(ctx)
    }

    /** Today's share — or, while the user has not chosen, the earlier share the plan waits on. */
    fun today(ctx: Context, today: LocalDate): Today? {
        if (days(ctx) <= 0) return null
        return shareAt(ctx, waiting(ctx, today) ?: calendarIndex(ctx, today))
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

    /** Pages of [d] not read yet. */
    fun left(ctx: Context, d: Today) = unread(readPages(ctx), d.from, d.to)

    /** Pages before today's share left unread (made up with «اقرأ ما فاتك»). */
    fun behind(ctx: Context, d: Today) = unread(readPages(ctx), from(ctx), d.from - 1)

    /** The first page left unread before today's share, or null. */
    fun missedPage(ctx: Context, d: Today) = firstUnread(readPages(ctx), from(ctx), d.from - 1)

    /** «ورد اليوم: صفحة ٢١ إلى ٤٠ · باقي ٥» or «تم ورد اليوم». */
    fun line(ctx: Context, today: LocalDate): String? {
        val d = today(ctx, today) ?: return null
        val left = left(ctx, d)
        return when {
            finished(ctx) -> t("ختمت القرآن، تقبّل الله منك")
            left == 0 -> t("تم ورد اليوم ({0} من {1}) · تقبّل الله", d.day, d.days)
            else -> t("ورد اليوم ({0} من {1}): صفحة {2} إلى {3} · باقي {4} صفحة", d.day, d.days, d.from + 1, d.to + 1, left)
        }
    }

    /** Where today's reading goes on (0-based page): the first page from today's share not read yet. */
    fun nextPage(ctx: Context, today: LocalDate): Int? {
        val d = today(ctx, today) ?: return null
        return firstUnread(readPages(ctx), d.from, PAGES - 1) ?: d.to
    }
}
