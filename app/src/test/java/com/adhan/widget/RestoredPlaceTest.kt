package com.adhan.widget

import android.app.Application
import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** A restore that brings another city: the adhans given in the one before don't count for it. */
@RunWith(RobolectricTestRunner::class)
class RestoredPlaceTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Before fun inRiyadh() {
        app.getSharedPreferences("global", Context.MODE_PRIVATE).edit()
            .putString("city", "الرياض").putString("lat", "24.7136").putString("lng", "46.6753").putString("zone", "Asia/Riyadh").commit()
        AlertPrefs.setPlaceChanged(app, 5L)
    }

    private fun restore(lat: String, lng: String) {
        fun text(v: String) = JSONObject().put("t", "s").put("v", v)
        val global = JSONObject().put("lat", text(lat)).put("lng", text(lng)).put("zone", text("Asia/Riyadh"))
        val file = JSONObject().put("app", app.packageName).put("version", 1).put("prefs", JSONObject().put("global", global))
        assertEquals(Backup.Result.OK, Backup.import(app, file.toString()))
    }

    @Test fun anotherCityIsAChangeOfPlace() {
        val from = System.currentTimeMillis()
        restore("21.5433", "39.1728")
        assertTrue(AlertPrefs.placeChangedAt(app) >= from)
    }

    @Test fun theSameCityIsNot() {
        restore("24.7136", "46.6753")
        assertEquals(5L, AlertPrefs.placeChangedAt(app))
    }
}
