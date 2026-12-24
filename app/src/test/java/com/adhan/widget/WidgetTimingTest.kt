package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The widgets' times: Ramadan's three parts, the last third, «غدًا», the next-prayer mark. */
class WidgetTimingTest {
    private val zone = ZoneId.of("Asia/Riyadh")
    private fun at(day: LocalDate, h: Int, m: Int) = LocalDateTime.of(day, java.time.LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()

    private val day = LocalDate.of(2026, 3, 1)
    private val fajr = at(day, 4, 57)
    private val maghrib = at(day, 17, 55)

    @Test fun ramadanAfterMidnightCountsToTodaysFajr() {
        // 01:00: the report's case — the fast hasn't begun, so the count is to Fajr, not Maghrib.
        assertEquals(WidgetRenderer.RamadanPhase.BEFORE_FAJR, WidgetRenderer.ramadanPhase(at(day, 1, 0), fajr, maghrib))
        assertEquals(WidgetRenderer.RamadanPhase.FASTING, WidgetRenderer.ramadanPhase(at(day, 12, 0), fajr, maghrib))
        assertEquals(WidgetRenderer.RamadanPhase.FASTING, WidgetRenderer.ramadanPhase(fajr, fajr, maghrib))
        assertEquals(WidgetRenderer.RamadanPhase.EVENING, WidgetRenderer.ramadanPhase(maghrib, fajr, maghrib))
        assertEquals(WidgetRenderer.RamadanPhase.EVENING, WidgetRenderer.ramadanPhase(at(day, 23, 30), fajr, maghrib))
    }

    @Test fun lastThirdIsOnlyAtNight() {
        val yesterdayMaghrib = at(day.minusDays(1), 17, 54)
        val tomorrowFajr = at(day.plusDays(1), 4, 56)
        // Night 17:54 → 04:57 (11h03): its last third starts at 01:16.
        assertTrue(WidgetRenderer.inLastThird(at(day, 2, 0), yesterdayMaghrib, fajr))
        assertFalse(WidgetRenderer.inLastThird(at(day, 0, 30), yesterdayMaghrib, fajr))
        assertFalse(WidgetRenderer.inLastThird(fajr, yesterdayMaghrib, fajr))
        // 16:58 is daytime: the widget has no night then (it used to join yesterday's Maghrib
        // to tomorrow's Fajr and call the afternoon the last third).
        assertFalse(WidgetRenderer.inLastThird(at(day, 16, 58), yesterdayMaghrib, tomorrowFajr))
        assertFalse(WidgetRenderer.inLastThird(at(day, 20, 0), maghrib, tomorrowFajr))
        assertTrue(WidgetRenderer.inLastThird(at(day.plusDays(1), 3, 0), maghrib, tomorrowFajr))
    }

    @Test fun ishaAfterMidnightIsNotTomorrow() {
        // 00:30, Isha at 01:08 from yesterday's table: still tonight.
        val today = LocalDate.of(2026, 6, 20)
        assertFalse(WidgetRenderer.isTomorrow(at(today, 1, 8), zone, today))
        // After Isha, tomorrow's Fajr is.
        assertTrue(WidgetRenderer.isTomorrow(at(today.plusDays(1), 3, 40), zone, today))
    }

    @Test fun dayTablesMarkTomorrowsFajrAtItsOwnTime() {
        val times = LongArray(6) { at(day, 5 + it * 2, 0) }
        val tomorrowFajr = at(day.plusDays(1), 4, 50)
        val next = PrayerRepo.Next(PrayerCalculator.FAJR, tomorrowFajr, day.plusDays(1))
        val (millis, marked) = WidgetRenderer.dayCell(PrayerCalculator.FAJR, times, next, day, WidgetStyle.HIGHLIGHT_BOX)
        assertEquals(tomorrowFajr, millis)
        assertTrue(marked)
        assertEquals(times[PrayerCalculator.DHUHR] to false, WidgetRenderer.dayCell(PrayerCalculator.DHUHR, times, next, day, WidgetStyle.HIGHLIGHT_BOX))
        // «بدون»: no mark at all.
        assertFalse(WidgetRenderer.dayCell(PrayerCalculator.FAJR, times, next, day, WidgetStyle.HIGHLIGHT_NONE).second)
    }

    @Test fun onlyAChangingBottomLineIsRedrawnEveryFewMinutes() {
        val big = 300 to 300
        val hijri = WidgetStyle(layout = WidgetStyle.LAYOUT_LARGE, footer = WidgetStyle.FOOTER_HIJRI, showDhikr = true)
        assertTrue(WidgetRenderer.showsBottomLine(hijri, big.first, big.second))
        assertFalse("a Hijri date needs no 3-minute redraw", WidgetRenderer.showsDhikr(hijri, big.first, big.second))
        val dhikr = WidgetStyle(layout = WidgetStyle.LAYOUT_LARGE, footer = WidgetStyle.FOOTER_DHIKR)
        assertTrue(WidgetRenderer.showsDhikr(dhikr, big.first, big.second))
    }

    /** The redraw timing goes by the arrangement that is drawn, at every size, not by the size alone. */
    @Test fun theBottomLineIsDecidedByTheArrangementDrawn() {
        for (layout in listOf(
            WidgetStyle.LAYOUT_M_SEAL, WidgetStyle.LAYOUT_M_BOARD, WidgetStyle.LAYOUT_SUN, WidgetStyle.LAYOUT_MINIMAL,
            WidgetStyle.LAYOUT_TIMELINE, WidgetStyle.LAYOUT_SPLIT, WidgetStyle.LAYOUT_QIBLA,
        )) for (w in 140..420 step 10) for (h in 110..420 step 10) {
            val s = WidgetStyle(layout = layout, footer = WidgetStyle.FOOTER_DHIKR)
            val qibla = layout == WidgetStyle.LAYOUT_QIBLA && WidgetRenderer.extraLayoutSuits(layout, w, h)
            // «المختمة» gives a short widget to its times: a dhikr only where they leave room.
            val own = if (WidgetRenderer.extraLayoutSuits(layout, w, h)) layout else WidgetStyle.LAYOUT_AUTO
            val drawn = !qibla && WidgetRenderer.dhikrHeight(own, WidgetRenderer.drawnKind(s, w, h), w, h) > 0
            assertEquals("$layout ${w}x$h", drawn, WidgetRenderer.showsDhikr(s, w, h))
        }
        // At 4x4 «المختمة» is the wide arrangement, though the size alone says the large one.
        val seal = WidgetStyle(layout = WidgetStyle.LAYOUT_M_SEAL)
        assertEquals(WidgetRenderer.Kind.LARGE, WidgetRenderer.kindFor(seal, 300, 300))
        assertEquals(WidgetRenderer.Kind.ROW, WidgetRenderer.drawnKind(seal, 300, 300))
    }

    @Test fun aCardThatFollowsTheHourIsRedrawnWhenItChanges() {
        val now = at(day, 12, 0)
        val midnight = at(day.plusDays(1), 0, 0)
        val plain = UpdateScheduler.nextAt(now, at(day, 15, 0), midnight, false, null)
        val card = UpdateScheduler.nextAt(now, at(day, 15, 0), midnight, false, null, cardAt = at(day, 14, 0))
        assertEquals(3_600_000L, plain - card)
        // A change that has passed holds nothing.
        assertEquals(plain, UpdateScheduler.nextAt(now, at(day, 15, 0), midnight, false, null, cardAt = now))
    }

    /** The widgets look at the weather every half hour: it must be due each time, not a moment too fresh. */
    @Test fun theWeatherIsDueAtEveryHalfHour() = assertTrue(WeatherRepo.TTL < 30 * 60_000L)

    @Test fun bottomLineWeatherKeepsTheWeatherFresh() {
        val style = WidgetStyle(layout = WidgetStyle.LAYOUT_LARGE, footer = WidgetStyle.FOOTER_WEATHER, showWeather = false)
        assertTrue(WidgetRenderer.showsWeather(style, 300, 300))
        val none = WidgetStyle(layout = WidgetStyle.LAYOUT_LARGE, showWeather = false, showDhikr = false)
        assertFalse(WidgetRenderer.showsWeather(none, 300, 300))
    }

    @Test fun naqshIsRedrawnEachMinuteOnlyForWhatChangesEachMinute() {
        val shown = WidgetStyle(layout = WidgetStyle.LAYOUT_NAQSH)
        assertTrue(WidgetRenderer.showsNaqshClock(shown, 300, 170))
        val fixed = WidgetStyle(layout = WidgetStyle.LAYOUT_NAQSH, naqshClockShow = false, naqshNextMode = WidgetStyle.NAQSH_NEXT_TIME)
        assertFalse(WidgetRenderer.showsNaqshClock(fixed, 300, 170))
        val left = WidgetStyle(layout = WidgetStyle.LAYOUT_NAQSH, naqshClockShow = false, naqshNextMode = WidgetStyle.NAQSH_NEXT_LEFT)
        assertTrue(WidgetRenderer.showsNaqshClock(left, 300, 170))
        // Naqsh's weather is its own bottom-line switch.
        assertFalse(WidgetRenderer.showsWeather(WidgetStyle(layout = WidgetStyle.LAYOUT_NAQSH, showNaqshWeather = false, showWeather = true), 300, 170))
    }

    @Test fun khatmaLeftCountsUnreadPagesOnly() {
        val read = BooleanArray(Khatma.PAGES)
        // Wird of five pages, the 3rd and 5th read: three left (not five).
        read[12] = true
        read[14] = true
        assertEquals(3, Khatma.unread(read, 10, 14))
    }
}
