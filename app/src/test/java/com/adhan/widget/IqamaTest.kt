package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class IqamaTest {
    private val min = 60_000L
    private val adhan = 1_800_000_000_000L
    private val thursday = LocalDate.of(2026, 10, 29)
    private val friday = LocalDate.of(2026, 10, 30)

    @Test fun datesAreWhatTheTestsAssume() {
        assertEquals(DayOfWeek.THURSDAY, thursday.dayOfWeek)
        assertEquals(DayOfWeek.FRIDAY, friday.dayOfWeek)
    }

    @Test fun defaultsForEachPrayer() {
        assertEquals(adhan + 25 * min, PrayerRepo.iqamaMillis(PrayerCalculator.FAJR, adhan, thursday))
        assertEquals(adhan + 20 * min, PrayerRepo.iqamaMillis(PrayerCalculator.DHUHR, adhan, thursday))
        assertEquals(adhan + 20 * min, PrayerRepo.iqamaMillis(PrayerCalculator.ASR, adhan, thursday))
        assertEquals(adhan + 10 * min, PrayerRepo.iqamaMillis(PrayerCalculator.MAGHRIB, adhan, thursday))
        assertEquals(adhan + 20 * min, PrayerRepo.iqamaMillis(PrayerCalculator.ISHA, adhan, thursday))
    }

    @Test fun sunriseHasNoIqama() {
        assertNull(PrayerRepo.iqamaMillis(PrayerCalculator.SUNRISE, adhan, thursday))
        assertNull(PrayerRepo.iqamaMillis(PrayerCalculator.SUNRISE, adhan, friday))
    }

    @Test fun fridayDhuhrIsJumuahWithoutIqama() {
        assertNull(PrayerRepo.iqamaMillis(PrayerCalculator.DHUHR, adhan, friday))
        // The other prayers of Friday keep theirs.
        assertEquals(adhan + 25 * min, PrayerRepo.iqamaMillis(PrayerCalculator.FAJR, adhan, friday))
        assertEquals(adhan + 20 * min, PrayerRepo.iqamaMillis(PrayerCalculator.ASR, adhan, friday))
        assertEquals("الجمعة", PrayerRepo.name(PrayerCalculator.DHUHR, friday))
        assertEquals("الظهر", PrayerRepo.name(PrayerCalculator.DHUHR, thursday))
    }

    @Test fun indexesOutsideThePrayersHaveNone() {
        assertNull(PrayerRepo.iqamaMillis(-1, adhan, thursday))
        assertNull(PrayerRepo.iqamaMillis(6, adhan, thursday))
    }

    @Test fun chosenMinutesAreUsed() {
        val mine = intArrayOf(30, 0, 15, 15, 7, 15)
        assertEquals(adhan + 30 * min, PrayerRepo.iqamaMillis(PrayerCalculator.FAJR, adhan, thursday, mine))
        assertEquals(adhan + 7 * min, PrayerRepo.iqamaMillis(PrayerCalculator.MAGHRIB, adhan, thursday, mine))
    }

    @Test fun iqamaAlertsUseTheChosenMinutes() {
        val times = longArrayOf(adhan, adhan + 80 * min, adhan + 400 * min, adhan + 600 * min, adhan + 760 * min, adhan + 850 * min)
        val mine = intArrayOf(30, 0, 15, 15, 7, 15)
        val events = AlertPlan.events(listOf(thursday to times), adhan = { true }, iqama = true, reminderMinutes = { 0 }, iqamaMinutes = mine)
        val iqamas = events.filter { it.iqama }.associate { it.index to it.at }
        assertEquals(times[0] + 30 * min, iqamas[PrayerCalculator.FAJR])
        assertEquals(times[4] + 7 * min, iqamas[PrayerCalculator.MAGHRIB])
        assertNull(iqamas[PrayerCalculator.SUNRISE])
    }
}
