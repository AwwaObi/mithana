package com.adhan.widget

import android.app.Application
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** «صلواتي» opened after midnight, before Fajr: the Isha marked is the night's just prayed. */
@RunWith(RobolectricTestRunner::class)
class PrayerLogNightTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun View.described(text: String): View? = when {
        contentDescription == text -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).described(text) }
        else -> null
    }

    @Test fun ishaAfterMidnightIsTheEveningBefore() {
        // On the equator, in the zone where it is now between one and two at night.
        val hour = Instant.now().atZone(ZoneOffset.UTC).hour
        val offset = Math.floorMod(1 - hour, 24).let { if (it > 12) it - 24 else it }
        val zone = ZoneId.ofOffset("GMT", ZoneOffset.ofHours(offset))
        AppPrefs.setLocation(app, "T", 0.0, offset * 15.0, zone.id)
        GuideFragment.seen(app)

        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        main.push(PrayerStatsFragment())
        main.supportFragmentManager.executePendingTransactions()
        val today = PrayerRepo.today(app)
        val isha = PrayerRepo.name(PrayerCalculator.ISHA, today)
        main.supportFragmentManager.findFragmentById(R.id.content)!!.requireView().described(isha)!!.performClick()

        assertTrue(PrayerLog.isChecked(app, today.minusDays(1), PrayerCalculator.ISHA))
        assertFalse(PrayerLog.isChecked(app, today, PrayerCalculator.ISHA))
    }

    @Test fun aPrayerLoggedElsewhereIsNotTakenOffByATapOnTheOldButton() {
        AppPrefs.setLocation(app, "T", 24.7136, 46.6753, "Asia/Riyadh")
        GuideFragment.seen(app)
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        main.push(PrayerStatsFragment())
        main.supportFragmentManager.executePendingTransactions()
        val day = Sunnah.day(app)
        val fajr = main.supportFragmentManager.findFragmentById(R.id.content)!!.requireView()
            .described(PrayerRepo.name(PrayerCalculator.FAJR, day))!!

        PrayerLog.check(app, day, PrayerCalculator.FAJR)  // «صلّيت ✓» in the shade, the screen still open
        fajr.performClick()

        assertTrue(PrayerLog.isChecked(app, day, PrayerCalculator.FAJR))
    }
}
