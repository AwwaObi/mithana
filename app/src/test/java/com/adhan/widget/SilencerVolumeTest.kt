package com.adhan.widget

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which volume changes may stop the adhan: every one except those of quieting the phone. */
class SilencerVolumeTest {
    private val t0 = 1_000_000L

    @Test fun firstPressStopsEvenRightAfterTheAdhanStarts() {
        // No ringer change by the app: any stream, at once, is a button.
        assertFalse(Silencer.isOwnVolumeChange(AudioManager.STREAM_MUSIC, t0, changedAt = 0L))
        assertFalse(Silencer.isOwnVolumeChange(AudioManager.STREAM_RING, t0, changedAt = 0L))
    }

    @Test fun quietingThePhoneIsNotAPress() {
        for (s in listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)) {
            assertTrue(Silencer.isOwnVolumeChange(s, t0 + 300, changedAt = t0))
        }
    }

    @Test fun mediaOrAlarmButtonDuringQuietingStillStops() {
        assertFalse(Silencer.isOwnVolumeChange(AudioManager.STREAM_MUSIC, t0 + 300, changedAt = t0))
        assertFalse(Silencer.isOwnVolumeChange(AudioManager.STREAM_ALARM, t0 + 300, changedAt = t0))
    }

    @Test fun ringerStreamAfterTheWindowIsAPress() {
        assertFalse(Silencer.isOwnVolumeChange(AudioManager.STREAM_RING, t0 + Silencer.OWN_CHANGE_MS + 1, changedAt = t0))
        // A change from before the app's own one isn't explained by it.
        assertFalse(Silencer.isOwnVolumeChange(AudioManager.STREAM_RING, t0 - 1, changedAt = t0))
    }
}
