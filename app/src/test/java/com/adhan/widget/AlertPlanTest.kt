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

    private fun fajrWithReminder() = AlertPlan.events(
        days, adhan = { it == PrayerCalculator.FAJR }, iqama = false,
        reminderMinutes = { if (it == PrayerCalculator.FAJR) 5 else 0 },
    )

    @Test fun lateReminderGivesTheDueAdhanInstead() {
        // Reminder 04:55 for a 05:00 adhan; the alarm reaches the phone at 05:02.
        val events = fajrWithReminder()
        val due = AlertPlan.due(events, from = times[0] - 5 * min, now = times[0] + 2 * min, done = emptySet())
        assertEquals(1, due.deliver.size)
        assertEquals(false, due.deliver[0].reminder)
        assertEquals(times[0], due.deliver[0].at)
        // The reminder is settled too (not shown), so it never comes later.
        assertEquals(2, due.handled.size)
        // No alarm is planned again for the adhan just given (only Fajr is on here).
        assertNull(AlertPlan.next(events, times[0] + 2 * min))
    }

    @Test fun reminderInTimeStillShows() {
        val due = AlertPlan.due(fajrWithReminder(), times[0] - 5 * min, times[0] - 4 * min, emptySet())
        assertEquals(listOf(true), due.deliver.map { it.reminder })
    }

    @Test fun sameAlarmTwiceDeliversOnce() {
        val events = fajrWithReminder()
        val now = times[0] + 30_000L
        val first = AlertPlan.due(events, times[0], now, emptySet())
        assertEquals(1, first.deliver.size)
        val done = AlertPlan.markDone(emptySet(), first.handled, now)
        val again = AlertPlan.due(events, times[0], now + 1_000L, done)
        assertTrue(again.deliver.isEmpty())
        assertTrue(again.handled.isEmpty())
    }

    @Test fun simultaneousEventsAllDeliveredAdhanBeforeSilence() {
        val events = AlertPlan.events(
            days, adhan = { true }, iqama = false, reminderMinutes = { 0 },
            silence = { it == PrayerCalculator.DHUHR },
        ) + AlertScheduler.Event(times[2], -1, times[2], reminder = false, nudge = 1)
        val due = AlertPlan.due(events.sortedBy { it.at }, times[2], times[2], emptySet())
        assertEquals(3, due.deliver.size)
        assertEquals(AlertScheduler.SILENCE_ON, due.deliver.last().silence)
    }

    @Test fun theSoundIsBackBeforeAnIqamaAlertOfTheSameMoment() {
        val events = AlertPlan.events(
            days, adhan = { it == PrayerCalculator.DHUHR }, iqama = true, reminderMinutes = { 0 },
            silence = { it == PrayerCalculator.DHUHR }, silenceAfter = 0,
        )
        val at = times[2] + 20 * min
        val due = AlertPlan.due(events, at, at, emptySet()).deliver
        assertEquals(AlertScheduler.SILENCE_OFF, due.first().silence)
        assertTrue(due.last().iqama)
    }

    @Test fun aLateQuietTimeStillStartsWhileItLasts() {
        val events = AlertPlan.events(
            days, adhan = { false }, iqama = false, reminderMinutes = { 0 },
            silence = { it == PrayerCalculator.DHUHR }, silenceAfter = 10,
        )
        // Quiet for 30 minutes from the adhan.
        val late = AlertPlan.due(events, times[2], times[2] + 18 * min, emptySet())
        assertEquals(listOf(AlertScheduler.SILENCE_ON), late.deliver.map { it.silence })
        val over = AlertPlan.due(events, times[2], times[2] + 31 * min, emptySet())
        assertEquals(listOf(AlertScheduler.SILENCE_OFF), over.deliver.map { it.silence })
    }

    @Test fun tooLateAdhanIsLoggedNotSounded() {
        val events = fajrWithReminder()
        val due = AlertPlan.due(events, times[0] - 5 * min, times[0] + 20 * min, emptySet())
        assertTrue(due.deliver.isEmpty())
        assertEquals(listOf(times[0]), due.late.map { it.at })
    }

    @Test fun lateSilenceEndAlwaysRestoresAndOverSilenceIsSkipped() {
        val events = AlertPlan.events(
            days, adhan = { false }, iqama = false, reminderMinutes = { 0 },
            silence = { it == PrayerCalculator.DHUHR }, silenceAfter = 10,
        )
        // The phone was off from the adhan until well after the quiet period ended.
        val due = AlertPlan.due(events, times[2], times[2] + 60 * min, emptySet())
        assertEquals(listOf(AlertScheduler.SILENCE_OFF), due.deliver.map { it.silence })
        assertEquals(2, due.handled.size)
    }

    @Test fun adhanAt2358ReachingThePhoneAt0003IsGivenOnce() {
        val zone = java.time.ZoneId.of("Asia/Riyadh")
        val today = day.plusDays(1)
        val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val isha = midnight - 2 * min  // 23:58 the evening before
        fun timesOf(d: LocalDate): LongArray {
            val shift = (d.toEpochDay() - day.toEpochDay()) * 86_400_000L
            return longArrayOf(isha - 18 * 3_600_000L, isha - 17 * 3_600_000L, isha - 11 * 3_600_000L,
                isha - 8 * 3_600_000L, isha - 3 * 3_600_000L, isha).map { it + shift }.toLongArray()
        }
        // The Isha reminder (23:53) was the alarm planned; it reaches the phone at 00:03.
        val reminderAt = isha - 5 * min
        val now = midnight + 3 * min
        val from = java.time.Instant.ofEpochMilli(reminderAt).atZone(zone).toLocalDate()
        assertEquals(day, from)
        val days = AlertPlan.alertDays(from, today).map { it to timesOf(it) }
        assertEquals(listOf(day, today, today.plusDays(1)), days.map { it.first })
        val events = AlertPlan.events(
            days, adhan = { true }, iqama = false,
            reminderMinutes = { if (it == PrayerCalculator.ISHA) 5 else 0 },
        )
        val first = AlertPlan.due(events, reminderAt, now, emptySet())
        assertEquals(listOf(isha), first.deliver.map { it.at })
        assertEquals(false, first.deliver.single().reminder)
        // The passed reminder stays skipped, and nothing comes again.
        assertTrue(first.handled.any { it.reminder })
        val again = AlertPlan.due(events, reminderAt, now + 1_000L, AlertPlan.markDone(emptySet(), first.handled, now))
        assertTrue(again.deliver.isEmpty())
        // From today's times alone (the old way), the 23:58 adhan was not there at all.
        val todayOnly = AlertPlan.events(listOf(today to timesOf(today)), adhan = { true }, iqama = false, reminderMinutes = { 0 })
        assertTrue(AlertPlan.due(todayOnly, reminderAt, now, emptySet()).deliver.isEmpty())
    }

    @Test fun alertDaysGoAtMostTwoDaysBackAndAlwaysIncludeYesterday() {
        assertEquals(listOf(day.minusDays(2), day.minusDays(1), day, day.plusDays(1)), AlertPlan.alertDays(day.minusDays(9), day))
        assertEquals(listOf(day.minusDays(1), day, day.plusDays(1)), AlertPlan.alertDays(day, day))
    }

    @Test fun ishaIqamaAndSoundBackAfterMidnightAreNotSkipped() {
        val zone = java.time.ZoneId.of("Asia/Riyadh")
        val today = day.plusDays(1)
        val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val isha = midnight - 2 * min  // 23:58 the evening before
        fun timesOf(d: LocalDate): LongArray {
            val shift = (d.toEpochDay() - day.toEpochDay()) * 86_400_000L
            return longArrayOf(isha - 18 * 3_600_000L, isha - 17 * 3_600_000L, isha - 11 * 3_600_000L,
                isha - 8 * 3_600_000L, isha - 3 * 3_600_000L, isha).map { it + shift }.toLongArray()
        }
        val iqamaMinutes = intArrayOf(25, 0, 20, 20, 10, 15)
        // After midnight the planner starts from today, as scheduleNext does.
        val days = AlertPlan.alertDays(today, today).map { it to timesOf(it) }
        val events = AlertPlan.events(
            days, adhan = { true }, iqama = true, reminderMinutes = { 0 }, iqamaMinutes = iqamaMinutes,
            silence = { it == PrayerCalculator.ISHA }, silenceAfter = 10,
        )
        val iqamaAt = midnight + 13 * min   // 00:13
        val soundBack = midnight + 23 * min // 00:23

        // At 00:00:30, after the adhan: the next alarm is yesterday's Isha iqama, not Fajr.
        val next = AlertPlan.next(events, midnight + 30_000L)!!
        assertEquals(iqamaAt, next.at)
        assertTrue(next.iqama)
        val atIqama = AlertPlan.due(events, next.at, iqamaAt, emptySet())
        assertEquals(listOf(iqamaAt), atIqama.deliver.map { it.at })
        assertTrue(atIqama.deliver.single().iqama)

        // Then the sound comes back at 00:23.
        val after = AlertPlan.next(events, iqamaAt)!!
        assertEquals(soundBack, after.at)
        assertEquals(AlertScheduler.SILENCE_OFF, after.silence)
        val atSoundBack = AlertPlan.due(events, after.at, soundBack, AlertPlan.markDone(emptySet(), atIqama.handled, iqamaAt))
        assertEquals(listOf(AlertScheduler.SILENCE_OFF), atSoundBack.deliver.map { it.silence })

        // Without yesterday (the old planning), the next alarm after midnight skipped to Fajr.
        val todayOnly = AlertPlan.events(
            listOf(today to timesOf(today)), adhan = { true }, iqama = true, reminderMinutes = { 0 },
            iqamaMinutes = iqamaMinutes, silence = { it == PrayerCalculator.ISHA },
        )
        assertTrue(AlertPlan.next(todayOnly, midnight + 30_000L)!!.at > soundBack)
    }

    @Test fun duaPlanningErrorAfterTheServiceStartedGivesNoFallbackSound() {
        var fallbacks = 0
        var duaSoundPlays: Boolean? = null
        AlertPlan.playOrFallback(
            start = {},
            fallback = { fallbacks++ },
            scheduleDua = { duaSoundPlays = it; throw SecurityException("exact alarms not allowed") },
        )
        assertEquals(0, fallbacks)
        assertEquals(true, duaSoundPlays)
    }

    @Test fun serviceRefusedGivesOneFallbackAndTheDuaWithoutSound() {
        var fallbacks = 0
        var duaSoundPlays: Boolean? = null
        AlertPlan.playOrFallback(
            start = { throw IllegalStateException("background start not allowed") },
            fallback = { fallbacks++ },
            scheduleDua = { duaSoundPlays = it },
        )
        assertEquals(1, fallbacks)
        assertEquals(false, duaSoundPlays)
    }

    @Test fun duaLatestComesAfterTheLongestAdhan() {
        // A recording longer than 6 minutes plays up to 10: the latest-time dua never cuts in.
        assertTrue(AlertPlan.DUA_LATEST_MS > 10 * min)
    }

    @Test fun oldDoneKeysArePruned() {
        val e = AlertScheduler.Event(times[0], 0, times[0], reminder = false)
        val done = AlertPlan.markDone(setOf(AlertPlan.key(e.copy(at = times[0] - 3 * 86_400_000L))), listOf(e), times[0])
        assertEquals(setOf(AlertPlan.key(e)), done)
    }
}
