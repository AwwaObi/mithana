package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Widgets on a home screen that reports another size than the real one. */
class WidgetFitSizesTest {
    /** What Android shows: of the drawings that fit the place, the nearest to it. */
    private fun shown(all: List<Pair<Int, Int>>, w: Int, h: Int) =
        all.filter { it.first <= w + 1 && it.second <= h + 1 }.minByOrNull { (w - it.first) * (w - it.first) + (h - it.second) * (h - it.second) }

    @Test fun theRealSizeIsUsedWhenItIsReported() {
        val all = WidgetFit.candidates(listOf(464 to 460, 300 to 600), 300 to 464, 460 to 600)
        assertEquals(464 to 460, all.first())
        assertEquals(464 to 460, shown(all, 464, 460))
        assertEquals(300 to 600, shown(all, 300, 600))
    }

    @Test fun aWrongWidthOrHeightStillFindsADrawingThatFits() {
        for (real in 40..100 step 3) {
            val byWidth = shown(WidgetFit.candidates(listOf(680 to 460), 680 to 680, 460 to 460), 680 * real / 100, 460)
            val byHeight = shown(WidgetFit.candidates(listOf(464 to 680), 464 to 464, 680 to 680), 464, 680 * real / 100)
            if (real >= 52) {
                // Nothing cut, and little room left empty round it.
                assertTrue("width $real% $byWidth", byWidth != null && byWidth.second == 460 && byWidth.first >= 680 * real / 100 * 0.82)
                assertTrue("height $real% $byHeight", byHeight != null && byHeight.first == 464 && byHeight.second >= 680 * real / 100 * 0.82)
            }
        }
    }

    @Test fun theOtherPairingOfTheRangeIsTried() {
        val all = WidgetFit.candidates(listOf(680 to 300), 464 to 680, 300 to 460)
        assertEquals(464 to 460, shown(all, 464, 460))
    }

    @Test fun neverMoreDrawingsThanAndroidTakes() {
        val all = WidgetFit.candidates(listOf(700 to 500, 500 to 700, 640 to 420, 420 to 640), 300 to 800, 200 to 900)
        assertTrue(all.size <= 15)
        assertEquals(all.size, all.toSet().size)
    }

    /** The ornamented widget on a tablet whose limit was a smaller screen's: its sides were cut (2026-12-24). */
    @Test fun withLittleMemoryASmallPlaceStillHasADrawingThatFits() {
        val reported = listOf(680 to 460)
        val all = WidgetFit.candidates(reported, 680 to 680, 460 to 460)
        for (room in listOf(3_000_000f, 1_100_000f, 810_000f, 600_000f, 400_000f, 200_000f)) {
            val (some, detail) = WidgetFit.plan(all, reported, room)
            assertTrue("room $room", shown(some, 464, 460) != null)
            assertEquals(680 to 460, some.first())
            val used = some.sumOf { it.first * it.second * (if (it in reported) 1.0 else (detail * detail).toDouble()) }
            if (room >= 400_000f) assertTrue("room $room used $used", used <= room * 1.01)
        }
        // Steps in width and in height are both still there after the first thinning.
        val thin = WidgetFit.thinned(all)
        assertTrue(thin.any { it.first < 680 && it.second == 460 } && thin.any { it.first == 680 && it.second < 460 })
    }
}
