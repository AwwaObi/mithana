package com.adhan.widget

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Instant
import java.time.ZoneOffset

/**
 * The real paths, end to end on Robolectric (Android's alarms, ringer, preferences and widgets):
 * scheduleNext and the alarm receiver (M06, R1), the quiet time (M08), the backup (M01, M03) and
 * the khatma widget's refresh (M32). The place is chosen so that Dhuhr fell three minutes ago.
 */
@RunWith(RobolectricTestRunner::class)
class AlertPathsIntegrationTest {
    private lateinit var app: Application
    private var dhuhrAt = 0L
    private val min = 60_000L

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        dhuhrAt = placeDhuhrAt(System.currentTimeMillis() - 3 * min)
        AlertPrefs.setEnabled(app, true)
        AlertPrefs.setRemindersEnabled(app, false)
    }

    /** Moves the app's place along the equator (UTC) until that day's Dhuhr falls at [target]; returns Dhuhr. */
    private fun placeDhuhrAt(target: Long): Long {
        var lng = 0.0
        val day = Instant.ofEpochMilli(target).atZone(ZoneOffset.UTC).toLocalDate()
        repeat(5) {
            AppPrefs.setLocation(app, "T", 0.0, lng, "UTC")
            val dhuhr = PrayerRepo.timesFor(app, day)[PrayerCalculator.DHUHR]
            lng = (lng + (dhuhr - target) / 3_600_000.0 * 15).coerceIn(-179.9, 179.9)
        }
        AppPrefs.setLocation(app, "T", 0.0, lng, "UTC")
        return PrayerRepo.timesFor(app, day)[PrayerCalculator.DHUHR]
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** The alert alarm now set: when it goes off, and the «at» it carries. */
    private fun alertAlarm(): Pair<Long, Long> {
        val am = app.getSystemService(AlarmManager::class.java)
        val alarm = shadowOf(am).scheduledAlarms.last { a ->
            shadowOf(a.operation).savedIntent.action == AlertScheduler.ACTION_ALERT
        }
        return alarm.triggerAtTime to shadowOf(alarm.operation).savedIntent.getLongExtra("at", 0L)
    }

    private fun sendAlarm(at: Long) {
        app.sendBroadcast(Intent(app, AlertReceiver::class.java).setAction(AlertScheduler.ACTION_ALERT).putExtra("at", at))
        idle()
    }

    private fun adhanServiceStarts(): Int {
        var n = 0
        while (true) {
            val i = shadowOf(app).nextStartedService ?: return n
            if (i.component?.className == AdhanService::class.java.name) n++
        }
    }

    private fun dhuhrKey() = AlertPlan.key(AlertScheduler.events(app, since = dhuhrAt).first {
        it.at == dhuhrAt && it.index == PrayerCalculator.DHUHR && !it.reminder && !it.iqama && it.silence == 0
    })

    // ---- M06 / X2 ----

    @Test fun planningAgainKeepsAnAdhanWhoseAlarmHasntArrived() {
        assertTrue("Dhuhr placed in the last minutes", System.currentTimeMillis() - dhuhrAt in 0..10 * min)
        AlertPrefs.setAlarmAt(app, dhuhrAt)  // the 12:00 alarm is still set, held back by Android
        AlertScheduler.scheduleNext(app)     // e.g. the app opened at 12:03
        val (trigger, at) = alertAlarm()
        assertEquals(dhuhrAt, at)
        assertTrue("goes off at once", trigger <= System.currentTimeMillis())
    }

    @Test fun theReceiverSoundsItOnceAndMovesOn() {
        AlertPrefs.setAlarmAt(app, dhuhrAt)
        AlertScheduler.scheduleNext(app)
        sendAlarm(dhuhrAt)
        assertEquals(1, adhanServiceStarts())
        assertTrue(dhuhrKey() in AlertPrefs.delivered(app))
        val (trigger, _) = alertAlarm()
        assertTrue("the next alert, ahead", trigger > System.currentTimeMillis())
        // The same alarm again (delivered twice by Android, or planned again): no second adhan.
        sendAlarm(dhuhrAt)
        AlertScheduler.scheduleNext(app)
        assertEquals(0, adhanServiceStarts())
        assertTrue(alertAlarm().first > System.currentTimeMillis())
    }

    // ---- The exact-alarm permission taken away, a clock set back, a sound that fails ----

    private fun planAlarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.filter {
        shadowOf(it.operation).savedIntent.action == AlertScheduler.ACTION_PLAN
    }

    @Test fun anInexactAlarmStandsBehindTheExactOne() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        AlertPrefs.setAlarmAt(app, 0L)
        AlertScheduler.scheduleNext(app)
        val (next, _) = alertAlarm()
        assertEquals(listOf(next + min), planAlarms().map { it.triggerAtTime })
        // The permission goes, and the exact alarm with it: the widgets' own update plans again.
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val am = app.getSystemService(AlarmManager::class.java)
        shadowOf(am).scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == AlertScheduler.ACTION_ALERT }
            .forEach { am.cancel(it.operation!!) }
        AlertScheduler.checkPlanned(app)
        assertEquals(next, alertAlarm().first)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @Test fun planningDropsWhatWasSettledUnderAFalseClock() {
        val tomorrow = AlertScheduler.events(app).filter { it.at > System.currentTimeMillis() + 60 * min }.map(AlertPlan::key).toSet()
        assertTrue(tomorrow.isNotEmpty())
        AlertPrefs.setDelivered(app, tomorrow + dhuhrKey())
        AlertScheduler.scheduleNext(app)
        assertEquals(setOf(dhuhrKey()), AlertPrefs.delivered(app))
    }

    @Test fun aToneThatCantPlayGivesWayToTheAppsOwnAdhan() {
        AlertPrefs.setSound(app, AlertPrefs.MAIN, AlertPrefs.SOUND_TONE, "content://media/gone/1", "gone")
        assertEquals("content", Notifier.fallbackSound(app, PrayerCalculator.DHUHR).scheme)
        assertEquals("android.resource", Notifier.fallbackSound(app, PrayerCalculator.DHUHR, bundled = true).scheme)
    }

    @Test fun aFileTheSystemCantReadGivesWayToTheMakkahAdhan() {
        AlertPrefs.libFile(app, "mine").writeText("x")
        AlertPrefs.setSound(app, AlertPrefs.MAIN, AlertPrefs.SOUND_FILE, "mine", "mine")
        assertEquals("file", AlertPrefs.soundUriFor(app, PrayerCalculator.DHUHR)!!.scheme)
        assertEquals(AlertPrefs.builtinUri(app, AlertPrefs.BUILTINS[0]), Notifier.fallbackSound(app, PrayerCalculator.DHUHR))
    }

    @Test fun anInexactAlarmStandsBehindTheEndOfTimeReminder() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        PrayerCheck.setEndOn(app, true)
        PrayerCheck.schedule(app)
        val at = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .filter { shadowOf(it.operation).savedIntent.action == PrayerCheck.ACTION_END }.map { it.triggerAtTime }.sorted()
        assertEquals(2, at.size)
        assertEquals(min, at[1] - at[0])
    }

    // ---- The app's own quiet time is not the user's silent mode ----

    @Test fun anAdhanInsideAnotherPrayersQuietTimeStillSounds() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        Silencer.on(app, PrayerCalculator.FAJR, System.currentTimeMillis() + 30 * min)
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, audio.ringerMode)
        sendAlarm(dhuhrAt)
        assertEquals(1, adhanServiceStarts())
    }

    @Test fun aPhoneTheUserSilencedStaysSilent() {
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_VIBRATE
        sendAlarm(dhuhrAt)
        assertEquals(0, adhanServiceStarts())
        assertEquals(AdhanLog.SILENT_MODE, AdhanLog.entries(app).first().how)
    }

    // ---- R1: given before unlock, never again after it ----

    @Test fun adhanGivenBeforeUnlockIsNotSoundedAgain() {
        app.createDeviceProtectedStorageContext().getSharedPreferences("locked_alerts", Context.MODE_PRIVATE)
            .edit().putStringSet("given", setOf(dhuhrAt.toString())).commit()
        AlertPrefs.setAlarmAt(app, dhuhrAt)  // the alarm set before the reboot
        AlertScheduler.scheduleNext(app)     // BOOT_COMPLETED after unlock
        assertTrue("not planned again", alertAlarm().first > System.currentTimeMillis())
        sendAlarm(dhuhrAt)  // and should the old alarm still arrive
        assertEquals(0, adhanServiceStarts())
    }

    @Test fun anAdhanMovedAfterItSoundedIsNotKeptForAReboot() {
        AlertPrefs.setPlaceChanged(app, dhuhrAt - min)
        AlertPrefs.setAlarmAt(app, dhuhrAt)
        AlertScheduler.scheduleNext(app)
        sendAlarm(dhuhrAt)
        // The user moves Dhuhr ten minutes later, and the phone restarts before that.
        app.getSharedPreferences("time_adjust", Context.MODE_PRIVATE).edit().putInt("m${PrayerCalculator.DHUHR}", 10).commit()
        val movedTo = dhuhrAt + 10 * min
        assertTrue("moved", AlertScheduler.events(app).any { it.at == movedTo && AlertPlan.isAdhan(it) })
        AlertScheduler.scheduleNext(app)
        val kept = LockedAlerts.items(app).map { it.at }
        assertTrue("the coming adhans are kept", kept.isNotEmpty())
        assertFalse("not the one already given", movedTo in kept)
    }

    // ---- M08: the quiet time follows the plan ----

    /** A copy restored without its place: the default city's times are not the user's. */
    @Test fun withoutAChosenCityOnlyTheWakeUpReminderIsPlanned() {
        AlertPrefs.setRemindersEnabled(app, true)
        Silencer.setEnabled(app, true)
        Nudges.setOn(app, Nudges.MORNING, true)
        app.getSharedPreferences("global", Context.MODE_PRIVATE).edit().remove("lat").remove("lng").commit()
        assertTrue(AlertScheduler.followsPlace(app))
        assertTrue(AlertScheduler.events(app).isEmpty())
        AlertScheduler.scheduleNext(app)
        assertEquals(0L, AlertPrefs.alarmAt(app))
        val shown = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        assertNotNull("says once that a city is needed", shown.getNotification(1031))

        // A time of day, the same in any city.
        Nudges.setOn(app, Nudges.WAKE, true)
        assertEquals(setOf(Nudges.WAKE), AlertScheduler.events(app).map { it.nudge }.toSet())

        placeDhuhrAt(System.currentTimeMillis() + 30 * min)
        AlertScheduler.scheduleNext(app)
        assertTrue(AlertScheduler.events(app).any { AlertPlan.isAdhan(it) })
        assertTrue(AlertPrefs.alarmAt(app) > 0L)
        assertNull("gone once it is chosen", shown.getNotification(1031))
    }

    @Test fun theCountdownWaitsForAChosenCity() {
        val shown = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        AlertPrefs.setEnabled(app, false)
        Ongoing.setOn(app, true)
        Ongoing.update(app)
        assertNotNull(shown.getNotification(1010))
        app.getSharedPreferences("global", Context.MODE_PRIVATE).edit().remove("lat").remove("lng").commit()
        Ongoing.update(app)
        assertNull("never another city's countdown", shown.getNotification(1010))
        assertTrue("the city is asked for", AlertScheduler.followsPlace(app))
    }

    @Test fun quietTimeFollowsThePlanAndEndsWhenItsPrayerIsTakenOff() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        Silencer.setEnabled(app, true)
        (0..5).forEach { Silencer.setPrayerOn(app, it, it == PrayerCalculator.DHUHR) }
        Silencer.on(app, PrayerCalculator.DHUHR, dhuhrAt + 5 * min)  // an end the plan doesn't have
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, audio.ringerMode)

        AlertScheduler.scheduleNext(app)
        val end = AlertPlan.silenceUntil(AlertScheduler.events(app), System.currentTimeMillis())
        assertNotNull(end)
        assertEquals(end, app.getSharedPreferences("silence_state", Context.MODE_PRIVATE).getLong("until", 0L))
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, audio.ringerMode)

        Silencer.setPrayerOn(app, PrayerCalculator.DHUHR, false)  // taken off midway
        AlertScheduler.scheduleNext(app)
        assertEquals(AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
        assertFalse(Silencer.isActive(app))
    }

    @Test fun ringerTheUserChangedIsLeftAlone() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        Silencer.setEnabled(app, true)
        Silencer.on(app, PrayerCalculator.DHUHR, dhuhrAt + 5 * min)
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT  // the user's own choice meanwhile
        Silencer.off(app)
        assertEquals(AudioManager.RINGER_MODE_SILENT, audio.ringerMode)
        assertFalse(Silencer.isActive(app))
    }

    @Test fun aQuietTimeFromBeforeTheUpdateStillEnds() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        val settings = app.getSharedPreferences("silence", Context.MODE_PRIVATE)
        settings.edit().putBoolean("on", true).putInt("prev", AudioManager.RINGER_MODE_NORMAL)
            .putInt("set", AudioManager.RINGER_MODE_VIBRATE).putLong("until", System.currentTimeMillis() - min).commit()
        assertTrue(Silencer.isActive(app))
        assertEquals("only the settings stay there", setOf("on"), settings.all.keys)
        Silencer.restoreIfDue(app)
        assertEquals(AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
        assertFalse(Silencer.isActive(app))
    }

    // ---- The other reminders, and the sounds' settings ----

    @Test fun twoRemindersOfTheSameMinuteBothShow() {
        val nm = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        val before = nm.size()
        Nudges.post(app, Nudges.DUHA)
        Nudges.post(app, Nudges.KAHF)
        assertEquals(before + 2, nm.size())
    }

    @Test fun aNewSoundDropsTheStopPointOfTheOldOne() {
        AlertPrefs.setShortStopSec(app, AlertPrefs.MAIN, 14)
        AlertPrefs.setSound(app, AlertPrefs.MAIN, AlertPrefs.SOUND_BUILTIN, "makkah")  // the one playing already
        assertEquals(14, AlertPrefs.shortStopSec(app, AlertPrefs.MAIN))
        AlertPrefs.setSound(app, AlertPrefs.MAIN, AlertPrefs.SOUND_BUILTIN, "madina")
        assertEquals(0, AlertPrefs.shortStopSec(app, AlertPrefs.MAIN))
    }

    @Test fun theIqamaStartsWithTheTwoBells() {
        AlertPrefs.setIqamaAlert(app, true)
        assertEquals(AlertPrefs.IQ_BELLS, AlertPrefs.iqamaSound(app).key)
        // An install from before the bells keeps the chime it always had.
        app.getSharedPreferences("alerts", Context.MODE_PRIVATE).edit().remove("iq_sound").commit()
        AlertPrefs.setIqamaAlert(app, true)
        assertEquals(AlertPrefs.REM_CHIME, AlertPrefs.iqamaSound(app).key)
    }

    // ---- M01 / M03: the backup ----

    @Test fun copyWithoutThePlaceHoldsNoCoordinates() {
        TimeAdjust.set(app, PrayerCalculator.ASR, 7)
        app.getSharedPreferences("wear", Context.MODE_PRIVATE).edit().putString("last_sent", "lat=12.3456").putInt("mode", 1).commit()
        idle()
        val full = Backup.export(app, withPlace = true)
        assertTrue("positive control: the minutes are in a full copy", full.contains("\"time_adjust\""))
        val weekly = Backup.export(app, withPlace = false)
        assertFalse(weekly.contains("\"time_adjust\""))
        assertFalse(weekly.contains("12.3456"))
        assertTrue(weekly.contains("\"mode\""))  // the watch setting itself stays
    }

    @Test fun ownCopyRestoresOnAFreshInstallAndAChangedOneIsRefused() {
        val copy = Backup.export(app, withPlace = true)
        // A fresh install: none of these settings yet.
        app.getSharedPreferences("alerts", Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(AlertPrefs.enabled(app))

        val changed = copy.replace("\"enabled\":{\"t\":\"b\",\"v\":true}", "\"enabled\":{\"t\":\"s\",\"v\":\"oops\"}")
        assertTrue("the test really changed the file", changed != copy)
        assertEquals(Backup.Result.INVALID, Backup.import(app, changed))
        assertFalse("nothing written", AlertPrefs.enabled(app))

        assertEquals(Backup.Result.OK, Backup.import(app, copy))
        assertTrue(AlertPrefs.enabled(app))
    }

    // ---- M32: the khatma widget follows every change of place or times ----

    private fun khatmaRefreshes(): Int = shadowOf(app).broadcastIntents.count {
        it.action == KhatmaPageWidget.ACTION_REFRESH && it.component?.className == KhatmaPageWidget::class.java.name
    }

    @Test fun khatmaWidgetFollowsPlaceAndTimeChanges() {
        val widgets = shadowOf(AppWidgetManager.getInstance(app))
        widgets.createWidget(KhatmaPageWidget::class.java, R.layout.widget_khatma_page)
        // A prayer widget bound as the system does it (its provider known to getAppWidgetInfo).
        val prayerWidget = 4242
        widgets.addBoundWidget(prayerWidget, android.appwidget.AppWidgetProviderInfo().apply {
            provider = android.content.ComponentName(app, PrayerWidgetProvider::class.java)
        })
        shadowOf(app).clearBroadcastIntents()

        TimeAdjust.set(app, PrayerCalculator.FAJR, 3)  // the user's minutes
        assertEquals(1, khatmaRefreshes())

        // The travel city swapped in from a prayer widget's tap (its work runs off the main thread).
        val home = AppPrefs.location(app)
        AppPrefs.setTravel(app, City("B", 21.4, 39.8, "Asia/Riyadh"))
        app.sendBroadcast(
            Intent(app, PrayerWidgetProvider::class.java).setAction(PrayerWidgetProvider.ACTION_SWAP_TRAVEL)
                .putExtra(PrayerWidgetProvider.EXTRA_ID, prayerWidget),
        )
        val until = System.currentTimeMillis() + 10_000
        while (khatmaRefreshes() < 2 && System.currentTimeMillis() < until) { idle(); Thread.sleep(50) }
        assertEquals("the travel city is the place now", "B", AppPrefs.location(app).name)
        assertTrue("home kept as the travel city", AppPrefs.travel(app)?.name == home.name)
        assertEquals(2, khatmaRefreshes())
    }
}
