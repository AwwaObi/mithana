package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The widgets are only woken every few minutes for what one of them really shows. */
class WidgetRefreshTest {
    private val style = WidgetStyle()

    @Test fun automaticLayoutMatchesCommonHomeScreenShapes() {
        assertEquals(WidgetRenderer.Kind.STRIP, WidgetRenderer.kindFor(style, 150, 90))
        assertEquals(WidgetRenderer.Kind.SMALL, WidgetRenderer.kindFor(style, 150, 150))
        assertEquals("too narrow for a list", WidgetRenderer.Kind.SMALL, WidgetRenderer.kindFor(style, 120, 300))
        assertEquals(WidgetRenderer.Kind.LIST, WidgetRenderer.kindFor(style, 150, 210))
        assertEquals(WidgetRenderer.Kind.ROW, WidgetRenderer.kindFor(style, 330, 150))
        assertEquals("square 3x3", WidgetRenderer.Kind.LIST, WidgetRenderer.kindFor(style, 210, 210))
        assertEquals("wide 4x3", WidgetRenderer.Kind.ROW, WidgetRenderer.kindFor(style, 330, 210))
        assertEquals(WidgetRenderer.Kind.LIST, WidgetRenderer.kindFor(style, 330, 240))
        assertEquals(WidgetRenderer.Kind.LARGE, WidgetRenderer.kindFor(style, 300, 300))
    }

    @Test fun largeLayoutIsNotOfferedForWidgetsThatWouldSqueezeIt() {
        assertFalse(WidgetRenderer.suits(WidgetRenderer.Kind.LARGE, 220, 220))
        assertTrue(WidgetRenderer.suits(WidgetRenderer.Kind.LARGE, 250, 250))
    }

    @Test fun editorPreviewUsesTheLauncherSizeForCurrentOrientation() {
        val sizes = listOf(300 to 150, 700 to 90)
        assertEquals(300 to 150, WidgetRenderer.previewSizeFor(sizes, 390, 840))
        assertEquals(700 to 90, WidgetRenderer.previewSizeFor(sizes, 840, 390))
        assertEquals(null, WidgetRenderer.previewSizeFor(emptyList(), 390, 840))
    }

    @Test fun legacyWidgetModeUsesClassicSingleSizePath() {
        assertFalse(WidgetRenderer.supportsExactWidgetSizes(legacyCompatibility = true, sdkInt = 35))
        assertFalse(WidgetRenderer.supportsExactWidgetSizes(legacyCompatibility = false, sdkInt = 30))
        assertTrue(WidgetRenderer.supportsExactWidgetSizes(legacyCompatibility = false, sdkInt = 31))
    }

    @Test fun newPickerSizesMapToUsefulLayouts() {
        assertEquals("2x1", WidgetRenderer.Kind.STRIP, WidgetRenderer.kindFor(style, 110, 60))
        assertEquals("5x1", WidgetRenderer.Kind.STRIP, WidgetRenderer.kindFor(style, 320, 60))
        assertEquals("2x4", WidgetRenderer.Kind.LIST, WidgetRenderer.kindFor(style, 150, 250))
        assertEquals("3x3", WidgetRenderer.Kind.LIST, WidgetRenderer.kindFor(style, 180, 180))
        assertEquals("4x3", WidgetRenderer.Kind.LIST, WidgetRenderer.kindFor(style, 250, 170))
        assertEquals("5x2", WidgetRenderer.Kind.ROW, WidgetRenderer.kindFor(style, 400, 110))
    }

    @Test fun seasonalAndQiblaWidgetsHaveTheirOwnSizes() {
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_RAMADAN, 300, 140))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_RAMADAN, 210, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_FRIDAY, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_QIBLA, 160, 160))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_QIBLA, 120, 160))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_AYAH, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_WEEK, 300, 180))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_WEEK, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_DAY_PROGRESS, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_SEASON, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_PARENTS, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_QURAN_PROGRESS, 160, 160))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_WORLD, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_TRAVEL, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_WEATHER, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_MOSQUE, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_HORIZONTAL, 300, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_NAQSH, 300, 170))
    }

    @Test fun specialLayoutsNeverShowDhikrOrIqama() {
        listOf(
            WidgetStyle.LAYOUT_RAMADAN, WidgetStyle.LAYOUT_FRIDAY, WidgetStyle.LAYOUT_QIBLA,
            WidgetStyle.LAYOUT_AYAH, WidgetStyle.LAYOUT_WEEK,
            WidgetStyle.LAYOUT_DAY_PROGRESS, WidgetStyle.LAYOUT_SEASON,
            WidgetStyle.LAYOUT_PARENTS, WidgetStyle.LAYOUT_QURAN_PROGRESS,
            WidgetStyle.LAYOUT_WORLD, WidgetStyle.LAYOUT_TRAVEL, WidgetStyle.LAYOUT_WEATHER,
            WidgetStyle.LAYOUT_MOSQUE, WidgetStyle.LAYOUT_HORIZONTAL,
            WidgetStyle.LAYOUT_NAQSH, WidgetStyle.LAYOUT_HIJRI_CALENDAR, WidgetStyle.LAYOUT_CALENDAR_SUMMARY,
        ).forEach { layout ->
            val s = style.copy(layout = layout, showDhikr = true, showIqamaBar = true)
            // The week and the month with the times need more height; the others are drawn at 300x160 already.
            val h = listOf(160, 180, 260).first { WidgetRenderer.extraLayoutSuits(layout, 300, it) }
            assertTrue("$layout", WidgetRenderer.extraLayoutSuits(layout, 300, h))
            assertFalse("$layout dhikr", WidgetRenderer.showsDhikr(s, 300, h))
            assertFalse("$layout iqama", WidgetRenderer.showsIqamaBar(s, 300, h))
        }
        // Too small for the week, the automatic design is drawn in its place, with its dhikr and iqama bar.
        val small = style.copy(layout = WidgetStyle.LAYOUT_WEEK, showDhikr = true, showIqamaBar = true)
        assertTrue(WidgetRenderer.showsDhikr(small, 300, 160))
        assertTrue(WidgetRenderer.showsIqamaBar(small, 300, 160))
    }

    @Test fun theWeatherIsNotFetchedForDesignsThatNeverShowIt() {
        fun shows(layout: Int, w: Int, h: Int) = WidgetRenderer.showsWeather(style.copy(layout = layout, showWeather = true), w, h)
        assertTrue(shows(WidgetStyle.LAYOUT_AUTO, 330, 330))
        assertTrue(shows(WidgetStyle.LAYOUT_RAMADAN, 300, 160))
        assertTrue(shows(WidgetStyle.LAYOUT_M_BOARD, 300, 160))
        assertFalse("strip", shows(WidgetStyle.LAYOUT_AUTO, 250, 60))
        for (layout in listOf(WidgetStyle.LAYOUT_MINIMAL, WidgetStyle.LAYOUT_M_FRIEZE, WidgetStyle.LAYOUT_M_DHIKR)) {
            assertFalse("$layout", shows(layout, 300, 160))
        }
        val line = style.copy(layout = WidgetStyle.LAYOUT_MINIMAL, footer = WidgetStyle.FOOTER_WEATHER)
        assertTrue("in the bottom line", WidgetRenderer.showsWeather(line, 330, 180))
    }

    @Test fun whatADesignWritesHasItsSwitch() {
        fun caps(layout: Int, h: Int = 160, of: WidgetStyle = style) = WidgetRenderer.editorCaps(of.copy(layout = layout), 300, h)
        for (layout in listOf(
            WidgetStyle.LAYOUT_RAMADAN, WidgetStyle.LAYOUT_QIBLA, WidgetStyle.LAYOUT_DAY_PROGRESS, WidgetStyle.LAYOUT_WEATHER, WidgetStyle.LAYOUT_WORLD,
        )) assertTrue("$layout", caps(layout).city)
        for (layout in listOf(
            WidgetStyle.LAYOUT_RAMADAN, WidgetStyle.LAYOUT_FRIDAY, WidgetStyle.LAYOUT_PRAYER_LOG, WidgetStyle.LAYOUT_HORIZONTAL, WidgetStyle.LAYOUT_SEASON,
        )) {
            assertTrue("$layout", caps(layout).hijri)
            assertFalse("$layout", caps(layout).gregorian)
        }
        assertTrue(caps(WidgetStyle.LAYOUT_HORIZONTAL).sunrise)
        assertTrue(caps(WidgetStyle.LAYOUT_CALENDAR_SUMMARY, 260).sunrise)
        assertFalse("the sunrise itself", caps(WidgetStyle.LAYOUT_SUN).sunrise)
        // The Gregorian date goes under a Hijri month only.
        assertTrue(caps(WidgetStyle.LAYOUT_HIJRI_CALENDAR).gregorian)
        assertFalse(caps(WidgetStyle.LAYOUT_HIJRI_CALENDAR, of = style.copy(showHijri = false)).gregorian)
        // The fast's note goes with the header's date.
        assertTrue(caps(WidgetStyle.LAYOUT_AUTO).fast)
        assertFalse(caps(WidgetStyle.LAYOUT_WORLD).fast)
    }

    @Test fun whateverTheBottomLineSaysHasItsSize() {
        val dhikr = WidgetRenderer.SizeTarget.DHIKR
        for (footer in listOf(WidgetStyle.FOOTER_DHIKR, WidgetStyle.FOOTER_HIJRI, WidgetStyle.FOOTER_NEXT, WidgetStyle.FOOTER_WEATHER)) {
            val line = style.copy(showDhikr = footer == WidgetStyle.FOOTER_DHIKR, footer = footer)
            assertTrue("$footer", dhikr in WidgetRenderer.visibleSizeTargets(line, 300, 160))
        }
        assertFalse(dhikr in WidgetRenderer.visibleSizeTargets(style.copy(showDhikr = false), 300, 160))
        assertFalse(dhikr in WidgetRenderer.visibleSizeTargets(style.copy(footer = WidgetStyle.FOOTER_PROGRESS), 300, 160))
    }

    @Test fun theAthanWordmarkLayoutIsRetired() {
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_ATHAN, 300, 140))
        assertFalse(WidgetStyle.LAYOUT_ATHAN in WidgetRenderer.EXTRA_LAYOUTS)
    }

    @Test fun theFooterOptionFillsSpareRoom() {
        val noDhikr = style.copy(showDhikr = false, footer = WidgetStyle.FOOTER_NONE)
        assertFalse(WidgetRenderer.showsDhikr(noDhikr, 300, 160))
        // The line is there, but a date or the next prayer needs no 3-minute dhikr redraw.
        val hijri = style.copy(showDhikr = false, footer = WidgetStyle.FOOTER_HIJRI)
        assertTrue(WidgetRenderer.showsBottomLine(hijri, 300, 160))
        assertFalse(WidgetRenderer.showsDhikr(hijri, 300, 160))
        val next = style.copy(showDhikr = false, footer = WidgetStyle.FOOTER_NEXT)
        assertTrue(WidgetRenderer.showsBottomLine(next, 300, 160))
        assertFalse(WidgetRenderer.showsDhikr(next, 300, 160))
    }

    @Test fun sunLayoutIsOfferedAtRowSizes() {
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_SUN, 300, 140))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_SUN, 210, 140))
        val sun = style.copy(layout = WidgetStyle.LAYOUT_SUN, showDhikr = false, showIqamaBar = false)
        val targets = WidgetRenderer.visibleSizeTargets(sun, 300, 140)
        assertTrue(WidgetRenderer.SizeTarget.PRAYER_NAMES in targets)
        assertTrue(WidgetRenderer.SizeTarget.PRAYER_TIMES in targets)
    }

    @Test fun newWidgetCompositionsOnlyAppearAtUsableSizes() {
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_TIMELINE, 210, 230))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_TIMELINE, 130, 230))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_FOCUS, 300, 300))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_FOCUS, 220, 220))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_CARDS, 300, 300))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_SPLIT, 320, 260))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_SPLIT, 280, 260))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_DHIKR, 300, 300))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_MINIMAL, 300, 140))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_MINIMAL, 210, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_HIJRI_CALENDAR, 300, 140))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_HIJRI_CALENDAR, 220, 140))
        assertTrue(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_CALENDAR_SUMMARY, 300, 300))
        assertFalse(WidgetRenderer.extraLayoutSuits(WidgetStyle.LAYOUT_CALENDAR_SUMMARY, 240, 300))
        assertEquals(10, WidgetRenderer.monthStripStart(16, 30))
        assertEquals(1, WidgetRenderer.monthStripStart(1, 30))
        assertEquals(17, WidgetRenderer.monthStripStart(30, 30))
    }

    @Test fun sizeControlsOnlyOfferTextPartsPresentInSelectedLayout() {
        val calendar = style.copy(layout = WidgetStyle.LAYOUT_HIJRI_CALENDAR)
        assertEquals(setOf(WidgetRenderer.SizeTarget.CALENDAR), WidgetRenderer.visibleSizeTargets(calendar, 300, 300))

        val combined = style.copy(layout = WidgetStyle.LAYOUT_CALENDAR_SUMMARY)
        assertEquals(
            setOf(WidgetRenderer.SizeTarget.CALENDAR, WidgetRenderer.SizeTarget.PRAYER_NAMES, WidgetRenderer.SizeTarget.PRAYER_TIMES),
            WidgetRenderer.visibleSizeTargets(combined, 300, 300),
        )

        val minimal = style.copy(layout = WidgetStyle.LAYOUT_MINIMAL, showDhikr = false, showIqamaBar = false)
        val minimalTargets = WidgetRenderer.visibleSizeTargets(minimal, 300, 140)
        assertFalse(WidgetRenderer.SizeTarget.HEADER in minimalTargets)
        assertTrue(WidgetRenderer.SizeTarget.PRAYER_NAMES in minimalTargets)
        assertTrue(WidgetRenderer.SizeTarget.PRAYER_TIMES in minimalTargets)
        assertFalse(WidgetRenderer.SizeTarget.DHIKR in minimalTargets)

        val noCountdown = style.copy(showCountdown = false, showIqamaBar = false, showDhikr = false)
        assertFalse(WidgetRenderer.SizeTarget.COUNTDOWN in WidgetRenderer.visibleSizeTargets(noCountdown, 300, 300))
    }

    @Test fun tomorrowFajrCanStillBeDistinguishedAsTheNextPrayer() {
        assertTrue(WidgetRenderer.isNextPrayerCell(0, 0, WidgetStyle.HIGHLIGHT_BOX))
        assertFalse(WidgetRenderer.isNextPrayerCell(0, 0, WidgetStyle.HIGHLIGHT_NONE))
        assertFalse(WidgetRenderer.isNextPrayerCell(1, 0, WidgetStyle.HIGHLIGHT_BOX))
    }

    @Test fun oneRowWidgetsShowNoDhikr() {
        assertFalse("strip", WidgetRenderer.showsDhikr(style, 250, 60))
        assertFalse("4x1", WidgetRenderer.showsDhikr(style, 330, 90))
        assertFalse("very short 2x2", WidgetRenderer.showsDhikr(style, 150, 140))
    }

    @Test fun smallerWidgetsShowOneShortLine() {
        // Samsung's 2x2 and 4x2 are shorter than other phones': one line rather than nothing.
        for ((w, h) in listOf(150 to 150, 340 to 150, 330 to 130)) {
            assertTrue("$w x $h", WidgetRenderer.showsDhikr(style, w, h))
            val kind = WidgetRenderer.kindFor(style, w, h)
            assertEquals("$w x $h", WidgetRenderer.DHIKR_LINE, WidgetRenderer.dhikrHeight(kind, w, h))
        }
    }

    @Test fun aLargeWidgetWithRoomShowsTheDhikr() {
        assertTrue(WidgetRenderer.showsDhikr(style, 330, 330))
        assertTrue("4x2 wide", WidgetRenderer.showsDhikr(style, 330, 200))
        assertTrue("several lines", WidgetRenderer.dhikrHeight(WidgetRenderer.Kind.LARGE, 330, 330) > WidgetRenderer.DHIKR_LINE)
    }

    @Test fun switchedOffMeansNoDhikrAtAnySize() {
        val off = WidgetStyle(showDhikr = false)
        assertFalse(WidgetRenderer.showsDhikr(off, 330, 330))
    }

    @Test fun iqamaBarNotOnTheStrip() {
        assertFalse(WidgetRenderer.showsIqamaBar(style, 250, 60))
        assertTrue(WidgetRenderer.showsIqamaBar(style, 330, 330))
        assertFalse(WidgetRenderer.showsIqamaBar(WidgetStyle(showIqamaBar = false), 330, 330))
    }

    private val min = 60_000L
    private val now = 1_000_000L * min + 30_000      // half a minute past a minute (and a 3-minute mark)
    private val prayer = now + 90 * min
    private val midnight = now + 5 * 60 * min

    @Test fun withoutDhikrOnlyTheNextPrayerOrMidnight() {
        assertEquals(prayer + 1_000, UpdateScheduler.nextAt(now, prayer, midnight, dhikr = false, iqamaAt = null))
        assertEquals(now + 10 * min + 1_000, UpdateScheduler.nextAt(now, prayer, now + 10 * min, dhikr = false, iqamaAt = null))
    }

    @Test fun aShownDhikrWakesAtTheNextThreeMinuteMark() {
        assertEquals(WidgetDhikr.nextChange(now) + 1_000, UpdateScheduler.nextAt(now, prayer, midnight, dhikr = true, iqamaAt = null))
        // A prayer sooner than that still comes first.
        assertEquals(now + 1_000 + 1_000, UpdateScheduler.nextAt(now, now + 1_000, midnight, dhikr = true, iqamaAt = null))
    }

    @Test fun theIqamaBarMovesEachMinuteUntilTheIqama() {
        assertEquals(now + 30_000 + 1_000, UpdateScheduler.nextAt(now, prayer, midnight, dhikr = false, iqamaAt = now + 10 * min))
        assertEquals(now + 10_000 + 1_000, UpdateScheduler.nextAt(now, prayer, midnight, dhikr = false, iqamaAt = now + 10_000))
    }

    @Test fun aWorldClockWakesAtTheNextMinute() {
        assertEquals(now + 30_000 + 1_000, UpdateScheduler.nextAt(now, prayer, midnight, dhikr = false, iqamaAt = null, worldClock = true))
    }

    @Test fun aWeatherCardRefreshesAtTheNextHalfHour() {
        val nextHalf = (now / 1_800_000 + 1) * 1_800_000
        assertEquals(nextHalf + 1_000, UpdateScheduler.nextAt(now, prayer, midnight, dhikr = false, iqamaAt = null, weather = true))
    }

    @Test fun aNaqshClockWakesAtTheNextMinute() {
        assertEquals(now + 30_000 + 1_000, UpdateScheduler.nextAt(now, prayer, midnight, dhikr = false, iqamaAt = null, naqshClock = true))
    }

    @Test fun aHaramPhotoWakesOnTheHourAndChangesEveryHour() {
        val hour = 60 * min
        val nextHour = (now / hour + 1) * hour
        assertEquals(nextHour + 1_000, UpdateScheduler.nextAt(now, now + 5 * hour, now + 6 * hour, dhikr = false, iqamaAt = null, haramPhoto = true))
        assertEquals((Imams.photoIndex(now, 13) + 1) % 13, Imams.photoIndex(now + hour, 13))
        assertEquals(Imams.photoIndex(now, 13), Imams.photoIndex(now + 13 * hour, 13))
    }

    /** Resizing decides whether the dhikr and iqama bar show, so the next redraw follows the size both ways. */
    @Test fun redrawTimeFollowsTheSizeBothWays() {
        val s = WidgetStyle().apply { showDhikr = true; showIqamaBar = true }
        val now = 1_800_000_000_000L
        val nextPrayer = now + 3 * 3_600_000L
        val midnight = now + 10 * 3_600_000L
        val iqamaAt = now + 10 * 60_000L
        fun at(w: Int, h: Int) = UpdateScheduler.nextAt(
            now, nextPrayer, midnight,
            dhikr = WidgetRenderer.showsDhikr(s, w, h),
            iqamaAt = iqamaAt.takeIf { WidgetRenderer.showsIqamaBar(s, w, h) },
        )
        val strip = at(150, 90)
        val large = at(300, 300)
        assertFalse(WidgetRenderer.showsIqamaBar(s, 150, 90))
        assertTrue(WidgetRenderer.showsIqamaBar(s, 300, 300))
        // Small → large: woken within the minute for the iqama bar; large → small: back to the prayer.
        assertTrue(large <= now + 60_000L + 1_000L)
        assertEquals(nextPrayer + 1_000L, strip)
    }
}
