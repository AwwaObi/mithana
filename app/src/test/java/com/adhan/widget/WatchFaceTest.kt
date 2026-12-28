package com.adhan.widget

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the watch counts down to: the next adhan, and the iqama after each one. */
class WatchFaceTest {
    private val min = 60_000L
    private val h = 60 * min
    private val thursday = LocalDate.of(2026, 12, 24)

    /** Fajr 5, sunrise 6:30, Dhuhr 12, Asr 15, Maghrib 17:30, Isha 19 on following days from [thursday]. */
    private val days = (0L..3L).map { d ->
        thursday.plusDays(d) to longArrayOf(5 * h, 6 * h + 30 * min, 12 * h, 15 * h, 17 * h + 30 * min, 19 * h).map { it + d * 24 * h }.toLongArray()
    }
    private val iqama = { i: Int -> intArrayOf(25, 0, 20, 20, 10, 20)[i] }

    @Test fun afterTheAdhanComesItsIqamaThenTheNextPrayer() {
        val spans = WatchFace.spans(days, 12 * h + 5 * min, iqama)
        assertEquals(WatchFace.Span(12 * h, 12 * h + 20 * min, PrayerCalculator.DHUHR, thursday, iqama = true), spans[0])
        assertEquals(WatchFace.Span(12 * h + 20 * min, 15 * h, PrayerCalculator.ASR, thursday, iqama = false), spans[1])
        assertEquals(PrayerCalculator.ASR, WatchFace.spans(days, 12 * h + 5 * min).first().prayer)
    }

    @Test fun theWaitsFollowOneAnotherWithNoGap() {
        for (withIqama in listOf(iqama, null)) {
            val spans = WatchFace.spans(days, 6 * h, withIqama)
            assertTrue(spans.zipWithNext().all { (a, b) -> a.at == b.from })
            assertTrue(spans.all { it.at > it.from && it.prayer != PrayerCalculator.SUNRISE })
        }
    }

    @Test fun theMomentOfTheAdhanIsAlreadyTheIqamasWait() {
        assertTrue(WatchFace.spans(days, 12 * h, iqama).first().iqama)
        assertEquals(PrayerCalculator.ASR, WatchFace.spans(days, 12 * h + 20 * min, iqama).first().prayer)
    }

    @Test fun fridayDhuhrHasNoIqama() {
        val friday = thursday.plusDays(1)
        val spans = WatchFace.spans(days, 0, iqama).filter { it.iqama }
        assertTrue(spans.none { it.date == friday && it.prayer == PrayerCalculator.DHUHR })
        assertTrue(spans.any { it.date == friday && it.prayer == PrayerCalculator.ASR })
    }

    @Test fun anIqamaThatWouldComeAfterTheNextAdhanIsLeftOut() {
        val spans = WatchFace.spans(days, 0) { if (it == PrayerCalculator.MAGHRIB) 90 else 20 }
        assertTrue(spans.none { it.iqama && it.prayer == PrayerCalculator.MAGHRIB })
    }

    @Test fun theRingFillsFromTheLastPrayerToTheNext() {
        val span = WatchFace.spans(days, 13 * h).first()
        assertEquals(0f, span.gone(12 * h), 0.001f)
        assertEquals(0.5f, span.gone(13 * h + 30 * min), 0.001f)
        assertEquals(1f, span.gone(16 * h), 0.001f)
    }

    @Test fun theLastThirdIsTheOneTheReminderComesAt() {
        val at = WatchFace.lastThird(days[0].second[PrayerCalculator.MAGHRIB], days[1].second[PrayerCalculator.FAJR])
        val reminder = WatchPlan.events(days, WatchPlan.Choices(adhan = { false }, nudge = { it == WatchPlan.LAST_THIRD })).first()
        assertEquals(reminder.at, at)
    }

    @Test fun theTurnToTheQiblaGoesTheShortWay() {
        assertEquals(20f, Qibla.turn(10f, 350f), 0.001f)
        assertEquals(-20f, Qibla.turn(350f, 10f), 0.001f)
        assertEquals(QiblaFragment.bearingTo(24.7, 46.7, QiblaFragment.KAABA_LAT, QiblaFragment.KAABA_LNG), Qibla.from(24.7, 46.7), 0f)
    }
}
