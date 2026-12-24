package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NudgesTest {
    private val h = 3_600_000L
    private val min = 60_000L
    // Fajr 4:00, sunrise 5:30, Dhuhr 12:00, Asr 15:20, Maghrib 18:00, Isha 19:30 (from midnight).
    private val times = longArrayOf(4 * h, 5 * h + 30 * min, 12 * h, 15 * h + 20 * min, 18 * h, 19 * h + 30 * min)
    private val thursday = LocalDate.of(2026, 11, 5)
    private val friday = LocalDate.of(2026, 11, 6)

    @Test fun morningAndEveningFollowTheirPrayer() {
        val e = Nudges.plan(listOf(thursday to times), { it == Nudges.MORNING || it == Nudges.EVENING }, { 20 })
        assertEquals(listOf(4 * h + 20 * min, 15 * h + 40 * min), e.map { it.at })
        assertTrue(e.all { it.index == -1 && it.nudge != 0 })
    }

    @Test fun theMemorisedReviewComesAfterAsrButBeforeMaghrib() {
        val e = Nudges.plan(listOf(thursday to times), { it == Nudges.HIFZ }, { 30 })
        assertEquals(15 * h + 50 * min, e.single().at)
        assertEquals(Nudges.HIFZ, e.single().nudge)
        // Asked for long after Asr: still ten minutes before Maghrib.
        assertEquals(17 * h + 50 * min, Nudges.plan(listOf(thursday to times), { it == Nudges.HIFZ }, { 240 }).single().at)
    }

    @Test fun morningNeverAfterSunrise() {
        val e = Nudges.plan(listOf(thursday to times), { it == Nudges.MORNING }, { 120 })
        assertEquals(5 * h + 20 * min, e.single().at)
    }

    @Test fun fridayRemindersOnlyOnFriday() {
        val on = { k: Int -> k == Nudges.KAHF || k == Nudges.FRIDAY_HOUR }
        assertTrue(Nudges.plan(listOf(thursday to times), on, { 20 }).isEmpty())
        val e = Nudges.plan(listOf(friday to times), on, { 20 })
        assertEquals(listOf(6 * h + 30 * min, 17 * h), e.map { it.at })
    }

    @Test fun aFastingReminderAfterMidnightBelongsToTheNightItFollows() {
        val late = times.copyOf().also { it[PrayerCalculator.ISHA] = 23 * h + 40 * min }
        val next = LongArray(6) { late[it] + 24 * h }
        val at = Nudges.plan(listOf(thursday to late), { it == Nudges.FAST }, { 20 }, fastNext = { true }).single().at
        assertEquals(24 * h + 10 * min, at)  // Friday already
        assertEquals(thursday, Nudges.fastEve(at, listOf(thursday to late, friday to next)))
    }

    @Test fun aNudgeWhoseTimeCameIsKeptUntilItArrives() {
        val asr = PrayerCheck.Due(PrayerCalculator.ASR, thursday, 100L, until = 200L)
        val maghrib = PrayerCheck.Due(PrayerCalculator.MAGHRIB, thursday, 200L, until = 300L)
        val all = listOf(asr, maghrib)
        val waiting = PrayerCheck.tag(thursday, PrayerCalculator.ASR)
        assertEquals(asr, PrayerCheck.nextDue(all, 90L, null))
        assertEquals(asr, PrayerCheck.nextDue(all, 130L, waiting))   // planned again before it arrived
        assertEquals(maghrib, PrayerCheck.nextDue(all, 130L, null))  // it has arrived
        assertEquals(null, PrayerCheck.nextDue(listOf(asr), 250L, waiting))  // too late to matter
    }

    @Test fun lastThirdAndWitrUseTheNight() {
        val next = times.copyOf().also { it[PrayerCalculator.FAJR] = times[PrayerCalculator.FAJR] + 24 * h }
        val e = Nudges.plan(listOf(thursday to times, friday to next), { it == Nudges.LAST_THIRD }, { 90 })
        // Maghrib 18:00 to the next Fajr 4:00 is 10 hours: the last third starts at 0:40.
        assertEquals(28 * h - 200 * min, e.first().at)
        val w = Nudges.plan(listOf(thursday to times), { it == Nudges.WITR }, { 180 })
        assertEquals(19 * h + 30 * min + 180 * min, w.single().at)
    }

    @Test fun wakeUpIsATimeOfDay() {
        val zone = java.time.ZoneId.of("Asia/Riyadh")
        val e = Nudges.plan(listOf(thursday to times), { it == Nudges.WAKE }, { 6 * 60 + 30 }, zone = zone)
        assertEquals(thursday.atTime(6, 30).atZone(zone).toInstant().toEpochMilli(), e.single().at)
        assertEquals(Nudges.WAKE, e.single().nudge)
    }

    @Test fun twelveRakaatAndFridaysTen() {
        assertEquals(12, Sunnah.total(thursday))
        assertEquals(10, Sunnah.total(friday))
    }
}
