package com.adhan.widget

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class PrayerLogTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Test fun lastNightsIshaLoggedAfterFajrKeepsALongStreak() {
        val today = LocalDate.of(2026, 11, 2)
        val yesterday = today.minusDays(1)
        for (back in 101 downTo 2) for (p in PrayerStats.PRAYERS) PrayerLog.check(app, today.minusDays(back.toLong()), p)
        for (p in PrayerStats.PRAYERS) if (p != PrayerCalculator.ISHA) PrayerLog.check(app, yesterday, p)

        PrayerLog.check(app, today, PrayerCalculator.FAJR)
        PrayerLog.check(app, yesterday, PrayerCalculator.ISHA)

        assertEquals(101, PrayerStats.summarise(today) { d, p -> PrayerLog.isChecked(app, d, p) }.streak)
    }
}
