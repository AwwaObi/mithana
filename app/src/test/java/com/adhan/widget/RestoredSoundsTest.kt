package com.adhan.widget

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The reminder's and the iqama's sounds that stayed on the old phone, after a restore. */
@RunWith(RobolectricTestRunner::class)
class RestoredSoundsTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    /** A tone that is there, but that this app has no right to open. */
    class LockedTones : ContentProvider() {
        override fun onCreate() = true
        override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor = throw SecurityException()
        override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    @Test fun aToneOfTheOldPhoneGivesWayAndTheUserIsTold() {
        AlertPrefs.setReminderSound(app, AlertPrefs.REM_TONE, "content://gone/1", "Old")
        AlertPrefs.setIqamaSound(app, AlertPrefs.REM_TONE, "content://gone/2", "Old")
        AlertPrefs.setReminderSound(app, AlertPrefs.REM_TONE, "content://gone/3", "Old", PrayerCalculator.FAJR)
        AlertPrefs.setIqamaSound(app, AlertPrefs.IQ_FILE, "gone.mp3", "Old", PrayerCalculator.ASR)

        assertTrue(AlertPrefs.repairSoundsAfterRestore(app))

        assertEquals(AlertPrefs.REM_CHIME, AlertPrefs.reminderSound(app).key)
        assertEquals(AlertPrefs.IQ_BELLS, AlertPrefs.iqamaSound(app).key)
        assertFalse(AlertPrefs.hasOwnReminderSound(app, PrayerCalculator.FAJR))
        assertFalse(AlertPrefs.hasOwnIqamaSound(app, PrayerCalculator.ASR))
        assertTrue(AlertPrefs.takeSoundLostNotice(app))
    }

    @Test fun soundsThisPhoneHasStay() {
        Robolectric.setupContentProvider(LockedTones::class.java, "tones")
        AlertPrefs.setReminderSound(app, AlertPrefs.REM_TONE, "content://tones/1", "Mine")
        AlertPrefs.setIqamaSound(app, AlertPrefs.REM_SILENT, i = PrayerCalculator.ISHA)

        assertFalse(AlertPrefs.repairSoundsAfterRestore(app))

        assertEquals("content://tones/1", AlertPrefs.reminderSound(app).toneUri)
        assertEquals(AlertPrefs.REM_SILENT, AlertPrefs.iqamaSound(app, PrayerCalculator.ISHA).key)
        assertFalse(AlertPrefs.takeSoundLostNotice(app))
    }
}
