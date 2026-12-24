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

    @Test fun theHaramsByTheirNamesInEveryLanguage() {
        for (n in listOf("المسجد النبوي", "المسجد النبوي الشريف", "الحرم النبوي", "الحرم المدني", "مسجدِ نبوی", "The Prophet's Mosque",
            "The Prophet’s Mosque", "La Mosquée du Prophète", "Mescid-i Nebevî", "Masjid Nabawi", "Al-Masjid an-Nabawi"))
            assertEquals(n, Imams.Haram.MADINAH, Imams.haramOf(n))
        for (n in listOf("المسجد الحرام", "مسجد الحرام", "الحرم المكي", "Al-Masjid al-Haram", "Masjidil Haram", "Mescid-i Haram",
            "La Mosquée sacrée (al-Masjid al-Haram)"))
            assertEquals(n, Imams.Haram.MAKKAH, Imams.haramOf(n))
    }

    @Test fun anotherMosqueWithAWordOfTheirNamesIsNotOne() {
        for (n in listOf("", "مسجد الهدي النبوي", "مسجد السيرة النبوية", "مسجد السنة النبوية", "جامع الحرمين", "Masjid Al-Haramain", "Muharram Mosque"))
            assertEquals(n, null, Imams.haramOf(n))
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
