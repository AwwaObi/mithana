package com.adhan.widget

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate

/** The reading log over a whole Mushaf, whatever a screen holds: each page read counts, and once. */
@RunWith(RobolectricTestRunner::class)
class ReadingLogReplayTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val day = LocalDate.of(2026, 12, 25)

    /** The log keeps the last screen while the app runs: begin away from every page used here. */
    @Before fun away() = ReadingLog.onPage(app, 5000, 5000, day)

    /** The Mushaf cut into screens of [size] pages, as first..last; pages differ in length (the first two are short). */
    private fun screens(size: Double): List<IntRange> {
        val ends = DoubleArray(Khatma.PAGES)
        var sum = 0.0
        for (p in ends.indices) {
            sum += if (p < 2) 0.4 else 0.8 + (p * 7 % 5) * 0.1
            ends[p] = sum
        }
        val out = ArrayList<IntRange>()
        var from = 0.0
        while (from < sum - 1e-6) {
            val to = from + size
            out += ends.indexOfFirst { it > from + 1e-6 }..ends.indexOfFirst { it >= to - 1e-6 }.let { if (it < 0) ends.lastIndex else it }
            from = to
        }
        return out
    }

    private fun show(pages: IntRange, on: LocalDate = day) = ReadingLog.onPage(app, pages.first, pages.last, on)
    private fun read(on: LocalDate = day) = ReadingLog.pagesOn(app, on)

    @Test fun theWholeMushafIsCountedOnceAtAnyScreenSize() {
        val all = (0 until Khatma.PAGES).toSet()
        for ((i, size) in listOf(0.3, 0.7, 1.0, 1.25, 1.5, 1.8, 2.2, 3.1, 4.5).withIndex()) {
            away()
            // Each screen on the other of two days: a page counted from two neighbouring screens would be in both.
            val even = day.plusDays(i * 2L)
            val odd = even.plusDays(1)
            screens(size).forEachIndexed { n, s ->
                val on = if (n % 2 == 0) even else odd
                show(s, on)
                show(s, on)
            }
            assertEquals("missed at $size", all, read(even) + read(odd))
            assertEquals("twice at $size", emptySet<Int>(), read(even).intersect(read(odd)))
        }
    }

    @Test fun goingBackCountsNothing() {
        for (size in listOf(0.3, 1.0, 1.5, 2.2, 3.1)) {
            away()
            screens(size).reversed().forEach { show(it) }
            assertTrue("at $size", read().isEmpty())
        }
    }

    @Test fun backAndOnAgainAddsNothingNew() {
        listOf(5..7, 7..10, 5..7, 7..10).forEach { show(it) }
        assertEquals(setOf(5, 6, 7), read())
        show(10..12)
        assertEquals((5..10).toSet(), read())
    }

    @Test fun aJumpCountsNothingAndReadingGoesOnFromIt() {
        listOf(5..7, 300..302).forEach { show(it) }
        assertTrue(read().isEmpty())
        // Back to pages before the ones counted: they count as they are read.
        listOf(302..304, 20..22, 22..25).forEach { show(it) }
        assertEquals(setOf(20, 21, 22, 300, 301, 302), read())
    }
}
