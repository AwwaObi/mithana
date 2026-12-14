package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * An alarm planned again before it arrived (M06), and the quiet time following the plan (M08, M10)
 * and giving the sound back only when it can (M09).
 */
class AlertRecoveryTest {
    private val min = 60_000L
    private val day = LocalDate.of(2026, 10, 29)  // a Thursday: Dhuhr has an iqama (20 min)
    private val base = 1_800_000_000_000L
    /** Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha. */
    private val times = longArrayOf(base, base + 80 * min, base + 400 * min, base + 600 * min, base + 760 * min, base + 850 * min)
    private val days = listOf(day to times)
    private val dhuhr = times[PrayerCalculator.DHUHR]

    private fun adhans() = AlertPlan.events(days, adhan = { true }, iqama = false, reminderMinutes = { 0 })

    // ---- M06: an adhan whose alarm is held back is not lost when the alerts are planned again ----

    @Test fun overdueAlarmKeepsItsOwnTime() {
        // The 12:00 (Dhuhr) alarm hasn't arrived at 12:01 and the app is opened: it still goes off from 12:00.
        assertEquals(dhuhr, AlertPlan.overdueFrom(adhans(), dhuhr, dhuhr + min, emptySet()))
    }

    @Test fun overdueAlarmAlreadyDeliveredPlansOnAsUsual() {
        val done = setOf(AlertPlan.key(adhans().first { it.at == dhuhr }))
        assertNull(AlertPlan.overdueFrom(adhans(), dhuhr, dhuhr + min, done))
    }

    @Test fun alarmStillAheadOrNoneIsNotOverdue() {
        assertNull(AlertPlan.overdueFrom(adhans(), dhuhr, dhuhr - min, emptySet()))
        assertNull(AlertPlan.overdueFrom(adhans(), 0L, dhuhr + min, emptySet()))
    }

    @Test fun prayerTurnedOffAfterItsTimeLeavesNothingOverdue() {
        val withoutDhuhr = AlertPlan.events(days, adhan = { it != PrayerCalculator.DHUHR }, iqama = false, reminderMinutes = { 0 })
        assertNull(AlertPlan.overdueFrom(withoutDhuhr, dhuhr, dhuhr + min, emptySet()))
    }

    @Test fun overdueLongAfterIsSettledAsLateNotSounded() {
        // After a restart 20 minutes on: still settled (logged as too late), never sounded.
        val now = dhuhr + 20 * min
        assertEquals(dhuhr, AlertPlan.overdueFrom(adhans(), dhuhr, now, emptySet()))
        val due = AlertPlan.due(adhans(), dhuhr, now, emptySet())
        assertTrue(due.deliver.isEmpty())
        assertEquals(listOf(dhuhr), due.late.map { it.at })
    }

    // ---- M08 / M10: the quiet time follows the plan ----

    private fun silence(on: (Int) -> Boolean, after: Int = 10) =
        AlertPlan.events(days, adhan = { false }, iqama = false, reminderMinutes = { 0 }, silence = on, silenceAfter = after)

    @Test fun quietTimeEndsWhereThePlanSays() {
        // Dhuhr: from the adhan to 10 minutes after its iqama (20): 30 minutes.
        val plan = silence({ it == PrayerCalculator.DHUHR })
        assertEquals(dhuhr + 30 * min, AlertPlan.silenceUntil(plan, dhuhr + 5 * min))
    }

    @Test fun prayerTakenOffMidwayGivesTheSoundBackNow() {
        val plan = silence({ false })
        assertNull(AlertPlan.silenceUntil(plan, dhuhr + 5 * min))
    }

    @Test fun periodShortenedToATimeGoneGivesTheSoundBackNow() {
        // «after the iqama» 10 → 0 at 12:25: the new end (12:20) has passed.
        val plan = silence({ it == PrayerCalculator.DHUHR }, after = 0)
        assertNull(AlertPlan.silenceUntil(plan, dhuhr + 25 * min))
    }

    @Test fun periodLengthenedMovesTheEnd() {
        val plan = silence({ it == PrayerCalculator.DHUHR }, after = 40)
        assertEquals(dhuhr + 60 * min, AlertPlan.silenceUntil(plan, dhuhr + 25 * min))
    }

    @Test fun overlappingPeriodsKeepTheLaterEnd() {
        // Asr 10 minutes before Dhuhr's period ends: one quiet time to Asr's end.
        val close = longArrayOf(base, base + 80 * min, base + 400 * min, base + 420 * min, base + 760 * min, base + 850 * min)
        val plan = AlertPlan.events(
            listOf(day to close), adhan = { false }, iqama = false, reminderMinutes = { 0 },
            silence = { it == PrayerCalculator.DHUHR || it == PrayerCalculator.ASR }, silenceAfter = 10,
        )
        val asrEnd = close[PrayerCalculator.ASR] + (PrayerRepo.DEFAULT_IQAMA_MINUTES[PrayerCalculator.ASR] + 10) * min
        assertEquals(asrEnd, AlertPlan.silenceUntil(plan, close[PrayerCalculator.ASR] + min))
        // Before Asr's adhan only Dhuhr's period covers now.
        assertEquals(close[2] + 30 * min, AlertPlan.silenceUntil(plan, close[2] + 5 * min))
    }

    @Test fun noPeriodBeforeTheAdhan() {
        assertNull(AlertPlan.silenceUntil(silence({ it == PrayerCalculator.DHUHR }), dhuhr - min))
    }

    // ---- M09: the sound given back only when it really was ----

    @Test fun ringerChangedByTheUserIsLeftAlone() {
        var tried = false
        assertTrue(Silencer.settled(ringer = 2, set = 1) { tried = true; true })
        assertFalse(tried)
    }

    @Test fun failedRestoreKeepsTheQuietTime() {
        assertFalse(Silencer.settled(ringer = 1, set = 1) { false })
        assertTrue(Silencer.settled(ringer = 1, set = 1) { true })
    }

    @Test fun unreadablePhoneKeepsTheQuietTime() {
        assertFalse(Silencer.settled(ringer = null, set = 1) { true })
    }

    // ---- R1: an adhan given before unlock is never sounded again ----

    @Test fun adhanGivenBeforeUnlockCountsAsDelivered() {
        val all = AlertPlan.events(days, adhan = { true }, iqama = true, reminderMinutes = { 5 })
        val done = AlertPlan.withLocked(emptySet(), all, setOf(dhuhr))
        assertNull(AlertPlan.overdueFrom(all.filter { it.at <= dhuhr }, dhuhr, dhuhr + min, done))
        // Only the adhan itself: an iqama or reminder at that time is not «given» by it.
        val given = all.filter { AlertPlan.key(it) in done }
        assertEquals(1, given.size)
        assertTrue(given.single().let { !it.reminder && !it.iqama && it.at == dhuhr })
    }

    @Test fun nothingGivenBeforeUnlockChangesNothing() {
        val done = setOf("x")
        assertEquals(done, AlertPlan.withLocked(done, adhans(), emptySet()))
    }
}
