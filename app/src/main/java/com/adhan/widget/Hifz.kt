package com.adhan.widget

import android.content.Context
import java.time.LocalDate

/**
 * Memorising the Quran: the surahs marked as memorised, a range repeated with the reciter, a
 * self-test on what is memorised, and a daily review share that goes round it.
 * Ayahs are the 0-based indices of [QuranData.ayahs]; surahs and pages are 0-based too.
 */
object Hifz {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("hifz", Context.MODE_PRIVATE)

    // ---- the memorised surahs ----

    /** Memorised by juz (the juz' own ayahs, a surah partly in it too) rather than by surah. */
    fun byJuz(ctx: Context) = sp(ctx).getString("mode", "") == "juz"

    private fun numbers(ctx: Context, key: String, range: IntRange): Set<Int> =
        sp(ctx).getString(key, "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.filter { it in range }.toSet()

    /** The memorised surahs; none while what is memorised is marked by juz. */
    fun suras(ctx: Context): Set<Int> = if (byJuz(ctx)) emptySet() else numbers(ctx, "suras", 0..113)

    /** The memorised juz (0-based); none while what is memorised is marked by surah. */
    fun juzs(ctx: Context): Set<Int> = if (byJuz(ctx)) numbers(ctx, "juz", 0..29) else emptySet()

    /** Anything marked as memorised, by surah or by juz. */
    fun any(ctx: Context) = suras(ctx).isNotEmpty() || juzs(ctx).isNotEmpty()

    /** Saves the memorised surahs (marking by surah); the review starts over from its first page. */
    fun setSuras(ctx: Context, suras: Set<Int>, today: LocalDate) {
        sp(ctx).edit().putString("mode", "suras").putString("suras", suras.sorted().joinToString(","))
            .putLong("review_start", today.toEpochDay()).apply()
    }

    /** Saves the memorised juz (marking by juz, the surahs left aside); the review starts over. */
    fun setJuzs(ctx: Context, juzs: Set<Int>, today: LocalDate) {
        sp(ctx).edit().putString("mode", "juz").putString("juz", juzs.sorted().joinToString(","))
            .putLong("review_start", today.toEpochDay()).apply()
    }

    /** The memorised ayahs as runs, each within one surah: by surah, or each juz cut at surah edges. */
    fun ranges(suras: Set<Int>, juzs: Set<Int>, suraStarts: IntArray, suraAyas: IntArray, juzStarts: IntArray, total: Int = 6236): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (s in suras.sorted()) out += suraStarts[s] until suraStarts[s] + suraAyas[s]
        for (j in juzs.sorted()) {
            val from = juzStarts[j]
            val to = (juzStarts.getOrNull(j + 1) ?: total) - 1
            for (s in suraStarts.indices) {
                val a = maxOf(from, suraStarts[s])
                val b = minOf(to, suraStarts[s] + suraAyas[s] - 1)
                if (a <= b) out += a..b
            }
        }
        return out
    }

    fun ranges(ctx: Context): List<IntRange> = ranges(
        suras(ctx), juzs(ctx),
        IntArray(QuranData.suras.size) { QuranData.suras[it].start }, IntArray(QuranData.suras.size) { QuranData.suras[it].ayas },
        QuranData.juz,
    )

    /** The surahs that lie wholly inside juz [juz] (0-based): «juz 30» marks an-Naba' to an-Nas. */
    fun surasOfJuz(juz: Int, suraStarts: IntArray, suraAyas: IntArray, juzStarts: IntArray, total: Int = 6236): List<Int> {
        val from = juzStarts[juz]
        val to = (juzStarts.getOrNull(juz + 1) ?: total) - 1
        return suraStarts.indices.filter { s -> suraStarts[s] >= from && suraStarts[s] + suraAyas[s] - 1 <= to }
    }

    fun surasOfJuz(juz: Int): List<Int> = surasOfJuz(
        juz,
        IntArray(QuranData.suras.size) { QuranData.suras[it].start },
        IntArray(QuranData.suras.size) { QuranData.suras[it].ayas },
        QuranData.juz,
    )

    // ---- repeating a range ----

    /**
     * The ayah ids to play [from]..[to] (one surah), each ayah [each] times in a row and the whole
     * range [rounds] times; [basmala] (an id, or null) is said once before the first round.
     */
    fun repeatIds(ayahId: (Int) -> String, from: Int, to: Int, rounds: Int, each: Int, basmala: String?): List<String> {
        val out = ArrayList<String>()
        if (basmala != null) out += basmala
        repeat(rounds.coerceIn(1, MAX_ROUNDS)) {
            for (a in from..to) repeat(each.coerceIn(1, MAX_EACH)) { out += ayahId(a) }
        }
        return out
    }

    const val MAX_ROUNDS = 50
    const val MAX_EACH = 20

    /**
     * A repeat ([repeatIds]) as a plan read item by item: it can reach 286,001 items, so the player
     * is given them in batches ([HifzQueue]) and never holds them all. Same order as [repeatIds].
     */
    data class Plan(val first: Int, val last: Int, val rounds: Int, val each: Int, val basmalaSura: Int) {
        private val ayahs get() = last - first + 1
        private val opening get() = if (basmalaSura > 0) 1 else 0
        val size: Int get() = opening + rounds * each * ayahs

        /** Item [i]'s ayah (an id in the Quran's numbering), or -1 for the opening basmala. */
        fun ayahAt(i: Int): Int {
            if (i < opening) return -1
            val k = (i - opening) % (each * ayahs)
            return first + k / each
        }

        fun encode() = "$first:$last:$rounds:$each:$basmalaSura"

        companion object {
            fun of(first: Int, last: Int, rounds: Int, each: Int, basmalaSura: Int) =
                Plan(first, last, rounds.coerceIn(1, MAX_ROUNDS), each.coerceIn(1, MAX_EACH), basmalaSura)

            /** A plan written by [encode], or null if it isn't one (never played then). */
            fun decode(s: String?): Plan? {
                val n = s?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
                if (n.size != 5) return null
                val (first, last, rounds, each) = n
                if (first !in 0..6235 || last !in first..6235 || rounds !in 1..MAX_ROUNDS || each !in 1..MAX_EACH || n[4] !in 0..114) return null
                return Plan(first, last, rounds, each, n[4])
            }
        }
    }

    fun rounds(ctx: Context) = sp(ctx).getInt("rounds", 3)
    fun each(ctx: Context) = sp(ctx).getInt("each", 3)
    fun setRepeat(ctx: Context, rounds: Int, each: Int) =
        sp(ctx).edit().putInt("rounds", rounds).putInt("each", each).apply()

    // ---- testing oneself ----

    /** The ayahs a test can start from: every ayah of the memorised surahs that has one after it. */
    fun testPool(suras: Set<Int>, suraStarts: IntArray, suraAyas: IntArray): List<Int> =
        suras.sorted().flatMap { s -> if (suraAyas[s] < 2) emptyList() else (suraStarts[s] until suraStarts[s] + suraAyas[s] - 1).toList() }

    /** Every memorised ayah whose next one (in the same surah) is memorised too. */
    fun testPool(ctx: Context): List<Int> = ranges(ctx).flatMap { (it.first until it.last).toList() }

    fun right(ctx: Context) = sp(ctx).getInt("test_right", 0)
    fun tried(ctx: Context) = sp(ctx).getInt("test_total", 0)
    fun record(ctx: Context, correct: Boolean) {
        sp(ctx).edit().putInt("test_total", tried(ctx) + 1).putInt("test_right", right(ctx) + if (correct) 1 else 0).apply()
    }

    // ---- the daily review ----

    fun reviewPerDay(ctx: Context) = sp(ctx).getInt("review_pages", 5)
    fun setReviewPerDay(ctx: Context, pages: Int, today: LocalDate) =
        sp(ctx).edit().putInt("review_pages", pages).putLong("review_start", today.toEpochDay()).apply()

    /** The mushaf pages (0-based, in order) that hold the memorised surahs. */
    fun pages(suras: Set<Int>, pageOf: (Int) -> Int, suraStarts: IntArray, suraAyas: IntArray): List<Int> =
        suras.flatMap { s -> (pageOf(suraStarts[s])..pageOf(suraStarts[s] + suraAyas[s] - 1)).toList() }.distinct().sorted()

    fun pages(ctx: Context): List<Int> =
        ranges(ctx).flatMap { (QuranData.pageOf(it.first)..QuranData.pageOf(it.last)).toList() }.distinct().sorted()

    /**
     * Day [index] (0-based) of the review: [perDay] pages of [pages], going round them; the
     * share is never more than all the pages. Empty when nothing is memorised.
     */
    fun review(pages: List<Int>, perDay: Int, index: Int): List<Int> {
        if (pages.isEmpty()) return emptyList()
        val per = perDay.coerceIn(1, pages.size)
        val start = Math.floorMod(index.toLong() * per, pages.size.toLong()).toInt()
        return (0 until per).map { pages[(start + it) % pages.size] }
    }

    fun todayReview(ctx: Context, today: LocalDate): List<Int> {
        val start = sp(ctx).getLong("review_start", today.toEpochDay())
        return review(pages(ctx), reviewPerDay(ctx), (today.toEpochDay() - start).toInt().coerceAtLeast(0))
    }

    /** Pages in runs: [3, 4, 5, 9] → [3..5, 9..9]. */
    fun runs(pages: List<Int>): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (p in pages) {
            val last = out.lastOrNull()
            if (last != null && p == last.last + 1) out[out.lastIndex] = last.first..p else out += p..p
        }
        return out
    }
}

/**
 * How much of the Quran is read: the pages read each day (a page counts once it is read through
 * to the next one), days in a row, and the khatmas completed. Kept for the last 60 days.
 */
object ReadingLog {
    private const val KEEP_DAYS = 60
    private fun sp(ctx: Context) = ctx.getSharedPreferences("reading_log", Context.MODE_PRIVATE)

    /** The pages the reader last showed ([lastFirst]..[lastPage]), in this run of the app. */
    private var lastFirst = -1
    private var lastPage = -1

    /**
     * Called as the reader moves, with the pages on screen ([first]..[last]; two side by side on a
     * wide screen): moving on to the next page counts the one left behind, and turning two pages
     * together counts both. A jump (search, a surah from the list) counts nothing.
     */
    fun onPage(ctx: Context, first: Int, last: Int, today: LocalDate) {
        pagesRead(lastFirst, lastPage, first, last).forEach { add(ctx, today, it) }
        lastFirst = first
        lastPage = last
    }

    /** Pure: the pages counted when the screen goes from [prevFirst]..[prevLast] to [first]..[last]. */
    internal fun pagesRead(prevFirst: Int, prevLast: Int, first: Int, last: Int): IntRange = when {
        prevLast < 0 -> IntRange.EMPTY
        first == prevLast + 1 -> prevFirst.coerceIn(0, prevLast)..prevLast  // the next pages, none shared
        last == prevLast + 1 -> prevLast..prevLast  // a page that went on to the next one
        else -> IntRange.EMPTY
    }

    private fun key(day: LocalDate) = "d" + day.toEpochDay()

    fun pagesOn(ctx: Context, day: LocalDate): Set<Int> =
        sp(ctx).getString(key(day), "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet()

    private fun add(ctx: Context, today: LocalDate, page: Int) {
        val pages = pagesOn(ctx, today)
        if (page in pages) return
        val e = sp(ctx).edit().putString(key(today), (pages + page).sorted().joinToString(","))
        // Old days go.
        val oldest = today.toEpochDay() - KEEP_DAYS
        sp(ctx).all.keys.filter { it.startsWith("d") && (it.drop(1).toLongOrNull() ?: Long.MAX_VALUE) < oldest }.forEach { e.remove(it) }
        e.apply()
    }

    /** «+» after a streak that reached the days kept: it may be longer than can be counted. */
    fun more(streak: Int) = if (streak >= KEEP_DAYS) "+" else ""

    /** Days in a row with some reading, ending today (or yesterday while today has none yet). */
    fun streak(today: LocalDate, read: (LocalDate) -> Boolean): Int {
        var day = if (read(today)) today else today.minusDays(1)
        var n = 0
        while (n < KEEP_DAYS && read(day)) {
            n++
            day = day.minusDays(1)
        }
        return n
    }

    class Summary(val today: Int, val week: Int, val streak: Int, val khatmas: Int)

    fun summary(ctx: Context, today: LocalDate): Summary {
        val count = { d: LocalDate -> pagesOn(ctx, d).size }
        return Summary(
            today = count(today),
            week = (0L..6L).sumOf { count(today.minusDays(it)) },
            streak = streak(today) { count(it) > 0 },
            khatmas = khatmas(ctx),
        )
    }

    fun khatmas(ctx: Context) = sp(ctx).getInt("khatmas", 0)

    /** A khatma plan reached its last page: counted once for the plan started at [planStartedAt]. */
    fun khatmaDone(ctx: Context, planStartedAt: Long) {
        val k = "khatma_$planStartedAt"
        if (sp(ctx).getBoolean(k, false)) return
        sp(ctx).edit().putBoolean(k, true).putInt("khatmas", khatmas(ctx) + 1).apply()
    }
}

/** The days of Ramadan fasted, as the user marks them in «صلواتي». */
object FastLog {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("fast_log", Context.MODE_PRIVATE)

    private fun days(ctx: Context): Set<Long> =
        sp(ctx).getString("days", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toSet()

    fun has(ctx: Context, day: LocalDate) = day.toEpochDay() in days(ctx)

    fun toggle(ctx: Context, day: LocalDate) {
        val d = day.toEpochDay()
        val now = days(ctx).let { if (d in it) it - d else it + d }
        // A little over a year is kept.
        val kept = now.filter { it > d - 400 }.sorted()
        sp(ctx).edit().putString("days", kept.joinToString(",")).apply()
    }

    /** Fasted days in the Hijri month of [today], up to it. */
    fun countHijriMonth(ctx: Context, today: LocalDate, zone: java.time.ZoneId): Int {
        val month = Hijri.parts(today, zone).month
        val all = days(ctx)
        var n = 0
        // Back day by day until the month before begins (a month has at most 30 days).
        for (i in 0 until 30) {
            val d = today.minusDays(i.toLong())
            if (Hijri.parts(d, zone).month != month) break
            if (d.toEpochDay() in all) n++
        }
        return n
    }
}

/**
 * Supplications from the Quran: each one a passage of the mushaf (surah 1-based, ayahs 1-based),
 * shown from the app's own text, never retyped.
 */
object QuranDuas {
    class Dua(val surah: Int, val first: Int, val last: Int = first)

    val ALL = listOf(
        Dua(2, 127), Dua(2, 128), Dua(2, 201), Dua(2, 250), Dua(2, 286),
        Dua(3, 8), Dua(3, 9), Dua(3, 16), Dua(3, 38), Dua(3, 53), Dua(3, 147), Dua(3, 191, 194),
        Dua(7, 23), Dua(7, 47), Dua(7, 89), Dua(7, 126),
        Dua(10, 85, 86), Dua(11, 47), Dua(12, 101), Dua(14, 40, 41),
        Dua(17, 24), Dua(17, 80), Dua(18, 10), Dua(20, 25, 28), Dua(20, 114),
        Dua(21, 83), Dua(21, 87), Dua(21, 89),
        Dua(23, 29), Dua(23, 97, 98), Dua(23, 109), Dua(23, 118),
        Dua(25, 65, 66), Dua(25, 74), Dua(26, 83, 85), Dua(27, 19),
        Dua(28, 16), Dua(28, 24), Dua(29, 30), Dua(37, 100),
        Dua(40, 7, 9), Dua(46, 15), Dua(59, 10), Dua(60, 4, 5), Dua(66, 8), Dua(71, 28),
    )

    /** Dhu an-Nun's supplication calls on Allah without the word «رب». */
    val WITHOUT_RABB = setOf(21 to 87)

    /** «﴿…﴾ [البقرة: ٢٠١]»: the text in mushaf brackets, then where it is. */
    fun text(d: Dua): String {
        val offset = QuranData.suras[d.surah - 1].start - 1
        val body = (d.first..d.last).joinToString(" ") { QuranData.display(offset + it) }
        val where = QuranData.arabicDigits(d.first) + if (d.last != d.first) "–" + QuranData.arabicDigits(d.last) else ""
        return "﴿$body﴾\n[${QuranData.suras[d.surah - 1].name}: $where]"
    }
}
