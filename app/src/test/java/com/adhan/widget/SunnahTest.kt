package com.adhan.widget

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the sunan card and widget name as due now or next. */
@RunWith(RobolectricTestRunner::class)
class SunnahTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Before fun place() = AppPrefs.setLocation(app, "T", 24.7136, 46.6753, "Asia/Riyadh")

    /** An hour after today's Isha, with the night's own sunan prayed. */
    private fun night(): Long {
        val today = PrayerRepo.today(app)
        val isha = Sunnah.items(today).last()
        (Sunnah.extras.filter { it.prayer == PrayerCalculator.ISHA } + isha).forEach { Sunnah.toggle(app, today, it.key) }
        return PrayerRepo.timesFor(app, today)[PrayerCalculator.ISHA] + 3_600_000L
    }

    @Test fun oneMissedEarlierIsNotAllDone() {
        val tomorrow = PrayerRepo.today(app).plusDays(1)
        val c = Sunnah.current(app, night())
        assertNotNull(c)
        assertEquals(PrayerCalculator.FAJR, c!!.item.prayer)
        assertEquals(tomorrow, c.date)
        assertEquals(false, c.now)
        assertEquals(PrayerRepo.timesFor(app, tomorrow)[PrayerCalculator.FAJR], c.startsAt)
    }

    @Test fun theTwelvePrayedIsAllDoneThoughDuhaWasNot() {
        val now = night()
        val today = PrayerRepo.today(app)
        Sunnah.items(today).filter { !Sunnah.isDone(app, today, it) }.forEach { Sunnah.toggle(app, today, it.key) }
        assertNull(Sunnah.current(app, now))
    }
}
