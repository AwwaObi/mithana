package com.adhan.widget

import com.adhan.widget.WatchPlan.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The watch's alerts: the same moments as the phone's, each given once, and nothing stale. */
class WatchPlanTest {
    private val h = 3_600_000L
    private val min = 60_000L
    private val times = longArrayOf(4 * h, 5 * h + 30 * min, 12 * h, 15 * h + 20 * min, 18 * h, 19 * h + 30 * min)
    private val thursday = LocalDate.of(2026, 11, 5)
    private val friday = LocalDate.of(2026, 11, 6)
    private val zone = ZoneId.of("Asia/Riyadh")

    private fun year() = (0L until 366L).map { LocalDate.of(2026, 1, 1).plusDays(it) }
        .map { it to PrayerCalculator.compute(it, 24.7136, 46.6753, zone, CalcMethod.forZone(zone.id), false, false) }

    @Test fun everyReminderComesWhenThePhoneWouldGiveIt() {
        val days = year()
        for (minutes in listOf(5, 20, 60, 90, 240)) for (kind in WatchPlan.NUDGES) {
            val watch = WatchPlan.events(days, WatchPlan.Choices(adhan = { false }, nudge = { it == kind }, nudgeMinutes = { minutes }))
            val phone = Nudges.plan(days, { it == kind }, { minutes })
            assertEquals("kind $kind, $minutes min", phone.sortedBy { it.at }.map { it.at to it.nudge }, watch.map { it.at to it.id })
        }
    }

    @Test fun adhanReminderAndIqamaComeWhenThePhoneWouldGiveThem() {
        val days = year()
        val before = intArrayOf(10, 0, 5, 0, 15, 30)
        val iqama = intArrayOf(25, 0, 20, 20, 10, 20)
        val on = { i: Int -> i != PrayerCalculator.SUNRISE }
        val watch = WatchPlan.events(days, WatchPlan.Choices(on, { before[it] }, on, { iqama[it] }))
        val phone = AlertPlan.events(days, adhan = on, iqama = true, reminderMinutes = { before[it] }, iqamaMinutes = iqama)
        fun type(e: AlertScheduler.Event) = if (e.reminder) Type.REMINDER else if (e.iqama) Type.IQAMA else Type.ADHAN
        assertEquals(phone.map { Triple(it.at, type(it), it.index) }.toSet(), watch.map { Triple(it.at, it.type, it.id) }.toSet())
        assertEquals(phone.size, watch.size)
    }

    @Test fun theMinutesStartAsOnThePhone() {
        assertEquals(listOf(20, 20, 60, 90, 20, 20, 20), WatchPlan.NUDGES.map { WatchPlan.defaultMinutes(it) })
    }

    @Test fun nothingIsPlannedUntilChosen() {
        assertTrue(WatchPlan.events(listOf(thursday to times), WatchPlan.Choices(adhan = { false })).isEmpty())
    }

    private val all = WatchPlan.Choices(
        adhan = { it != PrayerCalculator.SUNRISE }, reminder = { 10 }, iqama = { true }, iqamaMinutes = { 20 }, nudge = { it == WatchPlan.EVENING },
    )

    @Test fun fridayHasNoIqamaAtDhuhrAndSunriseHasNone() {
        val e = WatchPlan.events(listOf(friday to times), all).filter { it.type == Type.IQAMA }
        assertEquals(listOf(0, 3, 4, 5), e.map { it.id })
        assertTrue(WatchPlan.events(listOf(thursday to times), all).none { it.id == PrayerCalculator.SUNRISE && it.type != Type.NUDGE })
    }

    @Test fun theBackupAlarmNeverRepeatsAnAlert() {
        val events = WatchPlan.events(listOf(thursday to times), all)
        val first = WatchPlan.due(events, 12 * h, 12 * h, emptySet())
        assertEquals(listOf(Type.ADHAN), first.map { it.type })
        assertTrue(WatchPlan.due(events, 12 * h, 12 * h + min, first.map { it.key }.toSet()).isEmpty())
    }

    @Test fun anAdhanGivenIsNotGivenAgainWhenItsMinutesMoveIt() {
        val given = setOf("ADHAN|2|${12 * h}")
        fun moved(by: Long) = listOf(WatchPlan.Event(12 * h + by, Type.ADHAN, 2, 12 * h + by, thursday))
        assertTrue(WatchPlan.due(moved(5 * min), 12 * h + 5 * min, 12 * h + 5 * min, given).isEmpty())
        assertEquals(1, WatchPlan.due(moved(24 * h), 36 * h, 36 * h, given).size)
    }

    @Test fun aMovedAdhanTakesItsReminderAndTheIqamaAlreadyGiven() {
        // Dhuhr at 12:00 with a reminder 5 minutes before and the iqama 20 after, then moved by 8.
        val c = WatchPlan.Choices(adhan = { it == 2 }, reminder = { if (it == 2) 5 else 0 }, iqama = { it == 2 }, iqamaMinutes = { 20 })
        val moved = times.copyOf().also { it[PrayerCalculator.DHUHR] += 8 * min }
        val events = WatchPlan.events(listOf(thursday to moved), c)
        fun due(at: Long, given: Set<String>) = WatchPlan.due(events, at, at, given).map { it.type }
        val adhan = setOf("ADHAN|2|${12 * h}")
        assertEquals("no reminder for an adhan that won't come", emptyList<Type>(), due(12 * h + 3 * min, adhan))
        assertEquals("its iqama is still to come", listOf(Type.IQAMA), due(12 * h + 28 * min, adhan))
        assertEquals("an iqama is given once", emptyList<Type>(), due(12 * h + 28 * min, adhan + "IQAMA|2|${12 * h + 20 * min}"))
        // Moved before its adhan: the reminder stands, also after yesterday's.
        assertEquals(listOf(Type.REMINDER), due(12 * h + 3 * min, setOf("ADHAN|2|${-12 * h}")))
    }

    @Test fun anAdhanGivenUnderAClockAheadIsGivenAgainAtItsTime() {
        val events = WatchPlan.events(listOf(thursday to times), WatchPlan.Choices(adhan = { true }))
        val given = setOf("ADHAN|0|${4 * h}", "ADHAN|2|${12 * h}")
        // Put right at ten: Dhuhr is open again, Fajr stays given.
        val left = WatchPlan.withoutFuture(given, 10 * h)
        assertEquals(setOf("ADHAN|0|${4 * h}"), left)
        assertEquals(listOf(2), WatchPlan.due(events, 12 * h, 12 * h, left).map { it.id })
        // A small correction right after the adhan doesn't repeat it.
        assertEquals(given, WatchPlan.withoutFuture(given, 12 * h - 2 * min))
    }

    @Test fun anotherCitysAdhanIsANewOne() {
        val given = setOf("ADHAN|2|${12 * h}")
        val there = listOf(WatchPlan.Event(12 * h + 20 * min, Type.ADHAN, 2, 12 * h + 20 * min, thursday))
        val at = 12 * h + 20 * min
        assertEquals(1, WatchPlan.due(there, at, at, given, placeChangedAt = 12 * h + 5 * min).size)
        // The place changed before that adhan: it was already this city's.
        assertTrue(WatchPlan.due(there, at, at, given, placeChangedAt = 11 * h).isEmpty())
    }

    @Test fun noTwoComingPrayersShareAMoment() {
        // Tromso, when the sun comes back: Dhuhr and Asr fall on one minute.
        val oslo = ZoneId.of("Europe/Oslo")
        val days = (0L until 60L).map { LocalDate.of(2027, 1, 1).plusDays(it) }
            .map { it to PrayerCalculator.compute(it, 69.6492, 18.9553, oslo, CalcMethod.forZone(oslo.id), false, false) }
        assertTrue(days.any { (_, t) -> t[PrayerCalculator.DHUHR] == t[PrayerCalculator.ASR] })
        val coming = WatchPlan.coming(days, 0L).map { it.second }
        assertTrue(coming.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun anAlarmHeldBackGivesOnlyWhatStillMeansSomething() {
        val events = WatchPlan.events(listOf(thursday to times), all)
        // The reminder's alarm comes 12 minutes late, after the adhan: the adhan alone.
        assertEquals(listOf(Type.ADHAN to 3), WatchPlan.due(events, 15 * h + 10 * min, 15 * h + 22 * min, emptySet()).map { it.type to it.id })
        // Asr's alarm 25 minutes late: the adhan, and the iqama and evening adhkar due meanwhile.
        assertEquals(
            setOf(Type.ADHAN, Type.IQAMA, Type.NUDGE),
            WatchPlan.due(events, 15 * h + 20 * min, 15 * h + 45 * min, emptySet()).map { it.type }.toSet(),
        )
        // Hours late: nothing.
        assertTrue(WatchPlan.due(events, 4 * h, 11 * h, emptySet()).isEmpty())
    }

    @Test fun twoPrayersInOneMinuteGiveOneAdhan() {
        val polar = times.copyOf().also { it[PrayerCalculator.ASR] = it[PrayerCalculator.DHUHR] }
        val events = WatchPlan.events(listOf(thursday to polar), WatchPlan.Choices(adhan = { it != PrayerCalculator.DHUHR }))
        assertEquals(listOf(PrayerCalculator.ASR), WatchPlan.due(events, 12 * h, 12 * h, emptySet()).map { it.id })
        val both = WatchPlan.events(listOf(thursday to polar), WatchPlan.Choices(adhan = { true }))
        assertEquals(listOf(PrayerCalculator.DHUHR), WatchPlan.due(both, 12 * h, 12 * h, emptySet()).map { it.id })
    }
}
