package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What stays with the phone on a restore (M01, M04, X1), wrong types refused (M03), size limit (M05). */
class BackupDeviceStateTest {
    @Test fun quietTimeInTheBackupNeverReplacesThisPhones() {
        val data = mapOf(
            "silence" to mapOf<String, Any>("on" to true, "after" to 15, "prev" to 2, "set" to 1, "until" to 123L, "index" to 2),
        )
        // This phone has no quiet time going on: none comes from the file; the settings do.
        val out = Backup.keepDevice(data) { emptyMap() }
        assertEquals(mapOf<String, Any>("on" to true, "after" to 15), out["silence"])
    }

    @Test fun thisPhonesQuietTimeStays() {
        val data = mapOf("silence" to mapOf<String, Any>("on" to true))
        val here = mapOf<String, Any?>("on" to false, "prev" to 2, "set" to 0, "until" to 999L)
        val out = Backup.keepDevice(data) { if (it == "silence") here else emptyMap() }.getValue("silence")
        assertEquals(true, out["on"])  // the setting from the file
        assertEquals(0, out["set"])
        assertEquals(999L, out["until"])
    }

    @Test fun watchLinkStateAndDeliveredAlertsStayThisPhones() {
        val data = mapOf(
            "wear" to mapOf<String, Any>("mode" to 1, "last_sent" to "{lat=21.4, lng=39.8}", "watch_ready" to true),
            "alerts" to mapOf<String, Any>("enabled" to true, "delivered" to setOf("x"), "alarm_at" to 5L),
        )
        val out = Backup.keepDevice(data) { emptyMap() }
        assertEquals(mapOf<String, Any>("mode" to 1), out["wear"])
        assertEquals(mapOf<String, Any>("enabled" to true), out["alerts"])
    }

    @Test fun fileWithoutThoseFilesIsUnchanged() {
        val data = mapOf("global" to mapOf<String, Any>("lang" to "ar"))
        assertEquals(data, Backup.keepDevice(data) { mapOf("set" to 1) })
    }

    @Test fun valueOfAnotherTypeThanThePhonesIsRefused() {
        val data = mapOf("alerts" to mapOf<String, Any>("enabled" to "oops"))
        assertFalse(Backup.typesAgree(data) { mapOf("enabled" to true) })
        // Int and Long are not the same to Android's preferences.
        assertFalse(Backup.typesAgree(mapOf("a" to mapOf<String, Any>("n" to 5L))) { mapOf("n" to 5) })
    }

    @Test fun sameTypesOrKeysNewToThePhoneAreAccepted() {
        val data = mapOf("alerts" to mapOf<String, Any>("enabled" to false, "new" to "x"))
        assertTrue(Backup.typesAgree(data) { mapOf("enabled" to true) })
    }

    @Test fun fileOverTheLimitIsRefusedWhileRead() {
        assertNull(Backup.readLimited("0123456789".byteInputStream(), max = 5))
        assertEquals("0123456789", Backup.readLimited("0123456789".byteInputStream(), max = 10))
        assertEquals("مِئذنة", Backup.readLimited("مِئذنة".byteInputStream()))
    }
}
