package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AlertPlanTest {
    private val min = 60_000L
    // A Thursday, so Dhuhr has an iqama (Friday's doesn't).
    private val day = LocalDate.of(2026, 10, 29)
    private val base = 1_800_000_000_000L
    /** Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha. */
    private val times = longArrayOf(base, base + 80 * min, base + 400 * min, base + 600 * min, base + 760 * min, base + 850 * min)
    private val days = listOf(day to times)

    @Test fun silenceFromAdhanToAfterIqama() {
        val events = AlertPlan.events(
            days, adhan = { false }, iqama = false, reminderMinutes = { 0 },
            silence = { it == PrayerCalculator.DHUHR }, silenceAfter = 10,
        )
        assertEquals(2, events.size)
        val (on, off) = events
        assertEquals(AlertScheduler.SILENCE_ON, on.silence)
        assertEquals(times[2], on.at)
        // Dhuhr's iqama is 20 minutes after the adhan, then 10 more.
        assertEquals(times[2] + 30 * min, on.prayerAt)
        assertEquals(AlertScheduler.SILENCE_OFF, off.silence)
        assertEquals(times[2] + 30 * min, off.at)
    }

    @Test fun fridaySilenceUsesItsOwnLength() {
        val friday = listOf(day.plusDays(1) to times)
        val events = AlertPlan.events(
            friday, adhan = { false }, iqama = false, reminderMinutes = { 0 },
            silence = { it == PrayerCalculator.DHUHR }, fridayMinutes = 75,
        )
        assertEquals(times[2] + 75 * min, events.last().at)
    }

    @Test fun sunriseIsNeverSilenced() {
        val events = AlertPlan.events(days, adhan = { false }, iqama = false, reminderMinutes = { 0 }, silence = { true })
        assertTrue(events.none { it.index == PrayerCalculator.SUNRISE })
        assertEquals(10, events.size)  // five prayers, on and off
    }

    @Test fun reminderIsPrayerTimeMinusMinutes() {
        assertEquals(base + 400 * min - 15 * min, AlertPlan.reminderAt(base + 400 * min, 15))
    }

    @Test fun duaIsOneMinuteAfterTheDeliveredAlert() {
        val lateDelivery = times[2] + 17 * min
        assertEquals(lateDelivery + min, AlertPlan.duaAt(lateDelivery))
    }

    @Test fun duaAfterTheChosenMinutes() {
        val delivered = times[2] + 3 * min
        assertEquals(delivered + 12 * min, AlertPlan.duaAt(delivered, 12))
        // «As soon as the adhan ends»: never later than the latest time, and soon without sound.
        assertTrue(AlertPlan.DUA_SOON_MS < min)
        assertTrue(AlertPlan.DUA_LATEST_MS >= 5 * min)
    }

    @Test fun remindersWithoutAdhan() {
        val events = AlertPlan.events(days, adhan = { false }, iqama = false, reminderMinutes = { if (it == 2) 10 else 0 })
        assertEquals(1, events.size)
        val e = events.single()
        assertTrue(e.reminder)
        assertEquals(2, e.index)
        assertEquals(times[2] - 10 * min, e.at)
        assertEquals(times[2], e.prayerAt)
    }

    @Test fun sunriseNeverGetsAReminder() {
        val events = AlertPlan.events(days, adhan = { false }, iqama = false, reminderMinutes = { 20 })
        assertTrue(events.none { it.index == PrayerCalculator.SUNRISE })
        assertEquals(5, events.size)
    }

    @Test fun eventsAreSortedAndUnique() {
        // Asr's reminder lands exactly on Dhuhr's iqama time: both kept, each once.
        val events = AlertPlan.events(
            days + (day to times),  // the same day twice must not double anything
            adhan = { true }, iqama = true, reminderMinutes = { if (it == 3) 180 else 0 },
        )
        assertEquals(events.sortedBy { it.at }, events)
        assertEquals(events.toSet().size, events.size)
        assertEquals(2, events.count { it.at == times[2] + 20 * min })
    }

    @Test fun nextSkipsWhatJustFired() {
        val events = AlertPlan.events(days, adhan = { true }, iqama = false, reminderMinutes = { 0 })
        assertEquals(times[1], AlertPlan.next(events, times[0])!!.at)
        assertEquals(times[0], AlertPlan.next(events, times[0] - 5 * min)!!.at)
        assertNull(AlertPlan.next(events, times[5]))
    }
}
