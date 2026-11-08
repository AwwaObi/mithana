package com.adhan.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** Memorising, the reading log and the Quranic supplications, checked against the app's own mushaf data. */
class HifzTest {
    private val index = JSONObject(File("src/main/assets/quran/index.json").readText())
    private val suras = index.getJSONArray("suras")
    private val starts = IntArray(suras.length()) { suras.getJSONArray(it).getInt(2) }
    private val ayas = IntArray(suras.length()) { suras.getJSONArray(it).getInt(1) }
    private val juz = index.getJSONArray("juz").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val text = File("src/main/assets/quran/quran-uthmani.txt").readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .map { it.split('|', limit = 3) }
        .associate { (s, a, t) -> (s.toInt() to a.toInt()) to t }

    @Test fun aRangeIsRepeatedAyahByAyahThenRoundByRound() {
        val ids = Hifz.repeatIds({ "a$it" }, 10, 11, rounds = 2, each = 3, basmala = "b")
        assertEquals(listOf("b", "a10", "a10", "a10", "a11", "a11", "a11", "a10", "a10", "a10", "a11", "a11", "a11"), ids)
        // Once each, once round: just the range.
        assertEquals(listOf("a5", "a6", "a7"), Hifz.repeatIds({ "a$it" }, 5, 7, 1, 1, null))
        // Out-of-range counts are kept to the limits.
        assertEquals(1, Hifz.repeatIds({ "x" }, 0, 0, 0, 0, null).size)
        assertEquals(Hifz.MAX_ROUNDS * Hifz.MAX_EACH, Hifz.repeatIds({ "x" }, 0, 0, 999, 999, null).size)
    }

    @Test fun theReviewGoesRoundTheMemorisedPagesWithoutSkipping() {
        val pages = listOf(581, 582, 583, 584, 585, 600, 601)
        val seen = ArrayList<Int>()
        for (day in 0 until 7) seen += Hifz.review(pages, 3, day)
        // 7 days × 3 pages = 21 = three full rounds, every page three times.
        pages.forEach { p -> assertEquals("page $p", 3, seen.count { it == p }) }
        assertEquals(listOf(581, 582, 583), Hifz.review(pages, 3, 0))
        assertEquals(listOf(584, 585, 600), Hifz.review(pages, 3, 1))
        assertEquals(listOf(601, 581, 582), Hifz.review(pages, 3, 2))
        // Never more than all of it, and nothing when nothing is memorised.
        assertEquals(pages, Hifz.review(pages, 50, 4))
        assertTrue(Hifz.review(emptyList(), 5, 0).isEmpty())
    }

    @Test fun pagesAreGroupedInRuns() {
        assertEquals(listOf(3..5, 9..9, 11..12), Hifz.runs(listOf(3, 4, 5, 9, 11, 12)))
        assertTrue(Hifz.runs(emptyList()).isEmpty())
    }

    @Test fun juzThirtyMarksAnNabaToAnNasAndJuzOneOnlyAlFatiha() {
        assertEquals((77..113).toList(), Hifz.surasOfJuz(29, starts, ayas, juz))
        assertEquals(listOf(0), Hifz.surasOfJuz(0, starts, ayas, juz))
    }

    @Test fun aTestNeverStartsOnASurahsLastAyah() {
        val pool = Hifz.testPool(setOf(0, 111), starts, ayas)  // al-Fatiha (7), al-Ikhlas (4)
        assertEquals(6 + 3, pool.size)
        assertTrue(pool.none { it == starts[0] + 6 || it == starts[111] + 3 })
    }

    @Test fun readingDaysInARow() {
        val today = LocalDate.of(2026, 11, 8)
        val read = setOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(4))
        assertEquals(3, ReadingLog.streak(today) { it in read })
        // Nothing yet today: the run up to yesterday still counts (yesterday and the day before).
        val notToday = read - today
        assertEquals(2, ReadingLog.streak(today) { it in notToday })
        assertEquals(0, ReadingLog.streak(today) { false })
    }

    @Test fun everySupplicationIsARealPassageThatCallsOnTheLord() {
        fun letters(s: String) = s.filter { it !in '\u064B'..'\u065F' && it != '\u0670' && it !in '\u06D6'..'\u06ED' && it != '\u0640' }
            .replace('ٱ', 'ا')
        for (d in QuranDuas.ALL) {
            assertTrue("${d.surah}:${d.first}-${d.last}", d.surah in 1..114 && d.first >= 1 && d.last >= d.first && d.last <= ayas[d.surah - 1])
            val body = letters((d.first..d.last).joinToString(" ") { text.getValue(d.surah to it) })
            if ((d.surah to d.first) in QuranDuas.WITHOUT_RABB) {
                assertTrue("${d.surah}:${d.first}", body.contains("لا اله الا انت") || body.contains("لا إله إلا أنت") || body.contains("لآ إله إلا أنت"))
            } else {
                assertTrue("${d.surah}:${d.first} has no «رب»: $body", body.contains("رب"))
            }
        }
        // No passage twice.
        assertEquals(QuranDuas.ALL.size, QuranDuas.ALL.map { Triple(it.surah, it.first, it.last) }.toSet().size)
    }
}
