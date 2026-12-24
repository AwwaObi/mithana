package com.adhan.widget

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The method and minutes changed on the watch: the phone takes them once, unless its own change is later. */
@RunWith(RobolectricTestRunner::class)
class SharedTimesTest {
    private val ctx: Context = org.robolectric.RuntimeEnvironment.getApplication()
    private val lat = 21.5433
    private val lng = 39.1728

    @Before fun setUp() {
        for (n in listOf("wear", "global", "time_adjust")) ctx.getSharedPreferences(n, Context.MODE_PRIVATE).edit().clear().commit()
        AppPrefs.setLocation(ctx, "Jeddah", lat, lng, "Asia/Riyadh")
    }

    private fun change(at: Long, method: String, vararg minutes: Int, lat: Double = this.lat, lng: Double = this.lng) =
        SharedTimes.Change(at, method, minutes.toList(), lat, lng)

    private val seen get() = ctx.getSharedPreferences("wear", Context.MODE_PRIVATE).getLong(SharedTimes.SEEN, 0L)
    private val now = System.currentTimeMillis()

    @Test fun aChangeOnTheWatchIsTheOneSettingOfBoth() {
        WearLink.takeTimes(ctx, change(now, "MWL", 3, 0, 0, 0, 0, -2))
        assertEquals(CalcMethod.MWL, CalcPrefs.chosen(ctx))
        assertEquals(listOf(3, 0, 0, 0, 0, -2), TimeAdjust.all(ctx).toList())
        assertEquals(now, seen)
        WearLink.takeTimes(ctx, change(now + 1, "", 0, 0, 0, 0, 0, 0))
        assertNull(CalcPrefs.chosen(ctx))
        assertFalse(TimeAdjust.any(ctx))
    }

    @Test fun theSameChangeIsNotTakenAgain() {
        WearLink.takeTimes(ctx, change(now - 1000, "MWL", 0, 0, 0, 0, 0, 0))
        CalcPrefs.setChosen(ctx, CalcMethod.EGYPT)
        WearLink.takeTimes(ctx, change(now - 1000, "MWL", 0, 0, 0, 0, 0, 0))
        assertEquals(CalcMethod.EGYPT, CalcPrefs.chosen(ctx))
    }

    @Test fun aLaterChangeOnThePhoneStaysAndTheWatchHears() {
        TimeAdjust.set(ctx, PrayerCalculator.FAJR, 5)
        WearLink.takeTimes(ctx, change(now - 60_000, "MWL", 1, 1, 1, 1, 1, 1))
        assertNull(CalcPrefs.chosen(ctx))
        assertEquals(5, TimeAdjust.minutes(ctx, PrayerCalculator.FAJR))
        assertEquals("seen, so the watch takes the phone's", now - 60_000, seen)
    }

    @Test fun minutesOfAnotherCityAreNotTaken() {
        TimeAdjust.set(ctx, PrayerCalculator.FAJR, 5)
        WearLink.takeTimes(ctx, change(now + 60_000, "MWL", 9, 0, 0, 0, 0, 0, lat = 24.7136, lng = 46.6753))
        assertEquals(CalcMethod.MWL, CalcPrefs.chosen(ctx))
        assertEquals(5, TimeAdjust.minutes(ctx, PrayerCalculator.FAJR))
    }

    @Test fun minutesRestInAnotherCityAndAreKnownToComeBackWithTheirs() {
        TimeAdjust.set(ctx, PrayerCalculator.ISHA, 10)
        AppPrefs.setLocation(ctx, "Riyadh", 24.7136, 46.6753, "Asia/Riyadh")
        assertFalse(TimeAdjust.any(ctx))
        assertEquals(listOf(0, 0, 0, 0, 0, 10), TimeAdjust.at(ctx, lat, lng).toList())
        AppPrefs.setLocation(ctx, "Jeddah", lat, lng, "Asia/Riyadh")
        assertEquals(10, TimeAdjust.minutes(ctx, PrayerCalculator.ISHA))
    }

    @Test fun aMethodThisVersionDoesNotKnowChangesNothing() {
        CalcPrefs.setChosen(ctx, CalcMethod.EGYPT)
        WearLink.takeTimes(ctx, change(now + 60_000, "NEW_ONE", 2, 0, 0, 0, 0, 0))
        assertEquals(CalcMethod.EGYPT, CalcPrefs.chosen(ctx))
        assertEquals(2, TimeAdjust.minutes(ctx, PrayerCalculator.FAJR))
    }

    @Test fun clocksSetBackNeverBlockAChange() {
        // The phone's last change is from a clock that ran ahead.
        assertTrue(SharedTimes.watchWins(at = 1_000, phoneChanged = 9_000, now = 2_000))
        assertFalse(SharedTimes.watchWins(at = 1_000, phoneChanged = 1_500, now = 2_000))
        // The watch's own clock behind the last change it sent.
        assertTrue(SharedTimes.waiting(SharedTimes.stamp(now = 500, seen = 9_000), seen = 9_000))
    }
}
