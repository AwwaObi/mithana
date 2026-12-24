package com.adhan.widget

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The adhan still arrives when the usual way fails: an unplayable sound, a phone not unlocked yet, a restart. */
@RunWith(RobolectricTestRunner::class)
class AdhanDeliveryTest {
    private lateinit var app: Application
    private val nm get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val index = PrayerCalculator.MAGHRIB

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AppPrefs.setLocation(app, "T", 24.7136, 46.6753, "Asia/Riyadh")
        AlertPrefs.setEnabled(app, true)
    }

    private fun posted() = nm.getNotification(Notifier.ID_ADHAN)

    // ---- the player ----

    /** A sound file that is gone (deleted from the phone): the adhan comes as a notification with the app's own sound. */
    @Test fun anUnplayableSoundLeavesAnAdhanNotificationWithSound() {
        val at = System.currentTimeMillis()
        val gone = Uri.parse("content://media/external/audio/media/999")
        Robolectric.buildService(AdhanService::class.java, AdhanService.intent(app, index, at, gone, false, 0L, true))
            .create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(1))
        assertFalse(AdhanService.playing)
        assertFalse(AdhanService.playingReal)
        val n = posted()
        assertNotNull(n)
        val channel = app.getSystemService(NotificationManager::class.java).getNotificationChannel(n.channelId)
        assertNotNull("the notification makes the sound itself", channel.sound)
        // Not the file that just failed.
        assertNotEquals(gone, channel.sound)
        assertEquals("android.resource", channel.sound.scheme)
        assertEquals(AdhanLog.FALLBACK, AdhanLog.entries(app).first().how)
    }

    // ---- before unlock ----

    private fun planned(now: Long): List<LockedAlerts.Item> {
        AlertScheduler.scheduleNext(app)
        return LockedAlerts.items(app).filter { it.at > now }
    }

    @Test fun theNextAdhansAreCopiedForBeforeUnlockAndGivenOnce() {
        val now = System.currentTimeMillis()
        val items = planned(now)
        assertTrue("at least a day of adhans", items.size >= 5)
        val item = items.minByOrNull { it.at }!!
        // The phone rings normally: the adhan's own channel, with a sound that can be read before unlock.
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_NORMAL
        LockedAlerts.deliver(app, item.at, now = item.at + 1_000)
        assertEquals(item.channel, posted().channelId)
        val sound = app.getSystemService(NotificationManager::class.java).getNotificationChannel(item.channel).sound
        assertEquals("android.resource", sound.scheme)
    }

    @Test fun beforeUnlockASilentPhoneStaysSilent() {
        val now = System.currentTimeMillis()
        val item = planned(now).minByOrNull { it.at }!!
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_VIBRATE
        LockedAlerts.deliver(app, item.at, now = item.at + 1_000)
        assertEquals(Notifier.CH_ADHAN, posted().channelId)
    }

    @Test fun beforeUnlockAnOldAdhanIsNotGiven() {
        val now = System.currentTimeMillis()
        val item = planned(now).minByOrNull { it.at }!!
        LockedAlerts.deliver(app, item.at, now = item.at + AlertPlan.LATE_MS)
        assertNull(posted())
    }

    @Test fun beforeUnlockTheAppsOwnQuietTimeIsNotTheUsersSilence() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        Silencer.on(app, index, System.currentTimeMillis() + 30 * 60_000L)
        LockedAlerts.save(app, AlertScheduler.events(app))
        val item = LockedAlerts.items(app).minByOrNull { it.at }!!
        LockedAlerts.deliver(app, item.at, now = item.at + 1_000)
        assertEquals(item.channel, posted().channelId)
        assertNotEquals(Notifier.CH_ADHAN, posted().channelId)
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT  // the user's own choice
        LockedAlerts.deliver(app, item.at, now = item.at + 1_000)
        assertEquals(Notifier.CH_ADHAN, posted().channelId)
    }

    @Test fun anAdhanDueWhileThePhoneStartedIsGivenOnceBeforeUnlock() {
        val now = System.currentTimeMillis()
        fun item(at: Long) = """{"at":$at,"title":"a","text":"b","channel":"${Notifier.CH_ADHAN}"}"""
        val store = app.createDeviceProtectedStorageContext().getSharedPreferences("locked_alerts", Context.MODE_PRIVATE)
        store.edit().putString("items", "[${item(now - 20 * 60_000L)}]").commit()
        LockedAlerts.deliverMissed(app, now)
        assertNull("too late", posted())
        store.edit().putString("items", "[${item(now - 60_000L)},${item(now + 3_600_000L)}]").commit()
        LockedAlerts.deliverMissed(app, now)
        assertNotNull(posted())
        assertEquals(setOf(now - 60_000L), LockedAlerts.given(app))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        LockedAlerts.deliverMissed(app, now)
        assertNull("once", posted())
    }

    /** Its time may be moved after the unlock: by then it counts as delivered under the time it was given at. */
    @Test fun anAdhanGivenBeforeUnlockIsKeptAsDelivered() {
        val e = AlertScheduler.events(app).filter { AlertPlan.isAdhan(it) && it.at <= System.currentTimeMillis() }.maxByOrNull { it.at }!!
        app.createDeviceProtectedStorageContext().getSharedPreferences("locked_alerts", Context.MODE_PRIVATE)
            .edit().putStringSet("given", setOf(e.at.toString())).commit()
        AlertScheduler.scheduleNext(app)
        val delivered = AlertPrefs.delivered(app)
        assertTrue(AlertPlan.key(e) in delivered)
        val moved = e.copy(at = e.at + 5 * 60_000L, prayerAt = e.at + 5 * 60_000L)
        assertTrue(AlertPlan.key(moved) in AlertPlan.withMoved(delivered, listOf(moved)))
    }

    /** An iqama long after its adhan: its alert stays a while, not one minute. */
    @Test fun aLateIqamasAlertStays() {
        IqamaPrefs.setMinutes(app, index, 70)
        Notifier.iqama(app, index, System.currentTimeMillis())
        assertTrue(nm.getNotification(Notifier.ID_IQAMA).timeoutAfter >= 15 * 60_000L)
    }

    // ---- a restart ----

    @Test fun aRestartPlansTheAdhanAgain() {
        val am = app.getSystemService(AlarmManager::class.java)
        shadowOf(am).scheduledAlarms.toList().forEach { a -> a.operation?.let(am::cancel) }  // a restart drops every alarm
        fun alerts() = shadowOf(am).scheduledAlarms.count { shadowOf(it.operation).savedIntent.action == AlertScheduler.ACTION_ALERT }
        assertEquals(0, alerts())
        app.sendBroadcast(Intent(app, SystemEventsReceiver::class.java).setAction(Intent.ACTION_BOOT_COMPLETED))
        val end = System.currentTimeMillis() + 10_000
        while (alerts() == 0 && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)  // it works off the main thread
        }
        assertTrue(alerts() > 0)
    }

    /** The receiver is open to the system's own events only. */
    @Test fun anotherAppsEventPlansNothing() {
        val am = app.getSystemService(AlarmManager::class.java)
        shadowOf(am).scheduledAlarms.toList().forEach { a -> a.operation?.let(am::cancel) }
        app.sendBroadcast(Intent(app, SystemEventsReceiver::class.java).setAction("com.example.ANYTHING"))
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(300)
        assertEquals(0, shadowOf(am).scheduledAlarms.size)
    }
}
