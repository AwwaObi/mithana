package com.adhan.widget

import android.content.Context
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** When the Harams' schedules are read again, and what is kept of the one before. */
@RunWith(RobolectricTestRunner::class)
class ImamsRefreshTest {
    private val today = LocalDate.of(2026, 11, 2)
    private val tomorrow = today.plusDays(1)

    private fun day(date: LocalDate, imam: String) =
        JSONObject().put(date.toString(), JSONObject().put("fajr", imam))

    @Test fun oneHaramsTryDoesNotHoldTheOtherBack() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("imams", Context.MODE_PRIVATE).edit()
            .putLong("tried_makkah", System.currentTimeMillis()).commit()
        AppPrefs.setMosqueName(app, "المسجد الحرام")
        assertEquals(null, Imams.due(app))
        AppPrefs.setMosqueName(app, "المسجد النبوي")
        assertEquals(Imams.Haram.MADINAH, Imams.due(app))
    }

    @Test fun todaysNamesStayWhenOnlyTomorrowWasRead() {
        val kept = day(today, "أ").put(today.minusDays(1).toString(), JSONObject().put("fajr", "ب"))
        val out = Imams.merge(kept, listOf(day(tomorrow, "ج")), listOf(today, tomorrow))
        assertEquals("أ", out.getJSONObject(today.toString()).getString("fajr"))
        assertEquals("ج", out.getJSONObject(tomorrow.toString()).getString("fajr"))
        assertFalse(out.has(today.minusDays(1).toString()))
    }

    @Test fun whatWasJustReadReplacesWhatWasKept() {
        val out = Imams.merge(day(today, "أ"), listOf(day(today, "ب")), listOf(today, tomorrow))
        assertEquals("ب", out.getJSONObject(today.toString()).getString("fajr"))
    }
}
