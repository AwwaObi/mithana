package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private val pkg = "io.github.awwaobi.mithana"

    private fun file(prefs: String, version: String? = "1") =
        """{"app":"$pkg",${version?.let { "\"version\":$it," } ?: ""}"prefs":$prefs}"""

    private val valid = """{
        "alerts":{"enabled":{"t":"b","v":true},"volume":{"t":"i","v":80},"at":{"t":"l","v":1800000000000},
                  "scale":{"t":"f","v":1.25},"name":{"t":"s","v":"مكة"},"days":{"t":"ss","v":["a","b"]}},
        "global":{"lang":{"t":"s","v":"ar"}}
    }"""

    @Test fun validFileIsReadWithItsTypes() {
        val data = Backup.parse(file(valid), pkg)!!
        val a = data.getValue("alerts")
        assertEquals(true, a["enabled"])
        assertEquals(80, a["volume"])
        assertEquals(1_800_000_000_000L, a["at"])
        assertEquals(1.25f, a["scale"])
        assertEquals("مكة", a["name"])
        assertEquals(setOf("a", "b"), a["days"])
    }

    @Test fun oldFileWithoutVersionIsAccepted() {
        assertNotNull(Backup.parse(file(valid, version = null), pkg))
    }

    @Test fun rejectsOtherAppNewerVersionAndBrokenFiles() {
        assertNull(Backup.parse(file(valid).replace(pkg, "other.app"), pkg))
        assertNull(Backup.parse(file(valid, version = "2"), pkg))
        assertNull(Backup.parse(file(valid, version = "\"1\""), pkg))
        assertNull(Backup.parse("not json", pkg))
        assertNull(Backup.parse("""{"app":"$pkg","version":1}""", pkg))
    }

    @Test fun errorInALaterGroupRejectsTheWholeFile() {
        val bad = """{"alerts":{"enabled":{"t":"b","v":true}},
                      "zz_last":{"ok":{"t":"i","v":1},"broken":{"t":"i","v":"seven"}}}"""
        assertNull(Backup.parse(file(bad), pkg))
    }

    @Test fun rejectsWrongTypes() {
        fun one(t: String, v: String) = Backup.parse(file("""{"g":{"k":{"t":"$t","v":$v}}}"""), pkg)
        assertNull(one("i", "1.5"))
        assertNull(one("i", "3000000000"))
        assertNull(one("b", "\"true\""))
        assertNull(one("ss", "[\"a\",1]"))
        assertNull(one("x", "1"))
        assertNull(Backup.parse(file("""{"../evil":{}}"""), pkg))
        assertNotNull(one("l", "5"))
        assertNotNull(one("f", "2"))
    }

    /** Fails its first [failures] saves (a save of the backup, then of the rollback…). */
    private class FakeStore(var values: Map<String, Any?>, var failures: Int = 0, val fails: Boolean = false) : Backup.Store {
        override fun all() = values
        override fun replace(values: Map<String, Any>): Boolean {
            if (fails) return false
            if (failures > 0) { failures--; return false }
            this.values = values
            return true
        }
    }

    @Test fun failedRollbackIsReportedAsPartlyWritten() {
        // "a" is written, "b" fails; putting "a" back fails too, so "a" keeps the backup's value.
        var aWrites = 0
        val a = object : Backup.Store {
            var values: Map<String, Any?> = mapOf("enabled" to false)
            override fun all() = values
            override fun replace(values: Map<String, Any>): Boolean {
                aWrites++
                if (aWrites == 2) return false  // the rollback write
                this.values = values
                return true
            }
        }
        val b = FakeStore(mapOf("lang" to "en"), fails = true)
        val c = FakeStore(mapOf("x" to 1))
        val stores = mapOf("a" to a, "b" to b, "c" to c)
        val data = linkedMapOf<String, Map<String, Any>>(
            "a" to mapOf("enabled" to true), "b" to mapOf("lang" to "ar"), "c" to mapOf("x" to 2),
        )
        assertEquals(Backup.Result.PARTLY_WRITTEN, Backup.write(data) { stores.getValue(it) })
        assertEquals(mapOf("enabled" to true), a.values)  // really changed: the message must say so
        assertEquals(2, aWrites)
        assertEquals(mapOf("x" to 1), c.values)  // never reached
    }

    @Test fun rollbackThrowingCountsAsFailed() {
        val a = object : Backup.Store {
            var calls = 0
            override fun all() = mapOf<String, Any?>("k" to 1)
            override fun replace(values: Map<String, Any>): Boolean {
                if (++calls == 2) throw IllegalStateException("disk gone")
                return true
            }
        }
        val b = FakeStore(emptyMap(), fails = true)
        val data = linkedMapOf<String, Map<String, Any>>("a" to mapOf("k" to 2), "b" to mapOf("k" to 3))
        assertEquals(Backup.Result.PARTLY_WRITTEN, Backup.write(data) { if (it == "a") a else b })
    }

    @Test fun failedWriteMidwayPutsEverythingBack() {
        val a = FakeStore(mapOf("enabled" to false))
        val b = FakeStore(mapOf("lang" to "en"))
        // Its save fails; putting it back works (a save that fails can still change memory, so it is put back too).
        val c = FakeStore(mapOf("x" to 1), failures = 1)
        val stores = mapOf("a" to a, "b" to b, "c" to c)
        val data = linkedMapOf<String, Map<String, Any>>(
            "a" to mapOf("enabled" to true), "b" to mapOf("lang" to "ar"), "c" to mapOf("x" to 2),
        )
        assertEquals(Backup.Result.WRITE_FAILED, Backup.write(data) { stores.getValue(it) })
        assertEquals(mapOf("enabled" to false), a.values)
        assertEquals(mapOf("lang" to "en"), b.values)
        assertEquals(mapOf("x" to 1), c.values)
    }

    @Test fun copyWithoutPlaceKeepsThisPhonesPlace() {
        val data = mapOf(
            "global" to mapOf<String, Any>("lang" to "ar", "lat" to "1.0"),
            "alerts" to mapOf<String, Any>("on" to true),
        )
        val here = mapOf<String, Any>("city" to "Here", "lat" to "21.4", "lng" to "39.8")
        val out = Backup.keepPlace(data, here)
        assertEquals(mapOf("lang" to "ar", "city" to "Here", "lat" to "21.4", "lng" to "39.8"), out["global"])
        assertEquals(data["alerts"], out["alerts"])
    }

    @Test fun placeFlagIsRead() {
        assertEquals(false, Backup.hasPlace("""{"app":"$pkg","place":false,"prefs":{}}"""))
        assertEquals(true, Backup.hasPlace(file("{}")))
    }

    @Test fun successfulWriteReplacesValues() {
        val a = FakeStore(mapOf("old" to 1))
        assertEquals(Backup.Result.OK, Backup.write(mapOf("a" to mapOf("new" to 2))) { a })
        assertEquals(mapOf("new" to 2), a.values)
    }
}
