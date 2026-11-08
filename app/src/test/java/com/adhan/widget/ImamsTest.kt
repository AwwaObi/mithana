package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ImamsTest {
    // Rows as the Presidency's schedule gives them (trimmed), for 21 Jumada al-Ula 1448 in Makkah.
    private val rows = """[
      {"prayer":"preFajr","datetimestampz":"2026-11-01T01:06:00.000Z","isExtra":true,"imam":null},
      {"prayer":"fajr","datetimestampz":"2026-11-01T02:06:00.000Z","isExtra":false,"imam":{"firstName":"د. ماهر","lastName":"المعيقلي"}},
      {"prayer":"isha","datetimestampz":"2026-11-01T16:15:00.000Z","isExtra":false,"imam":{"firstName":"د.الوليد","lastName":"الشمسان"}},
      {"prayer":"tarawih1","datetimestampz":"2026-11-01T17:00:00.000Z","isExtra":false,"imam":{"firstName":"x","lastName":"y"}}
    ]"""

    @Test fun eachPrayerOfTheDayWithItsImam() {
        val day = Imams.parse(rows).getJSONObject("2026-11-01")
        assertEquals("د. ماهر المعيقلي", day.getString("fajr"))
        assertEquals("د.الوليد الشمسان", day.getString("isha"))
    }

    @Test fun extrasAndOtherPrayersAreLeftOut() {
        val day = Imams.parse(rows).getJSONObject("2026-11-01")
        assertFalse(day.has("preFajr"))
        assertFalse(day.has("tarawih1"))
    }

    @Test fun theDayIsMakkahsNotUtc() {
        // 21:30 UTC is already the next day in Makkah (00:30).
        val late = """[{"prayer":"isha","datetimestampz":"2026-11-01T21:30:00.000Z","imam":{"firstName":"أ","lastName":"ب"}}]"""
        assertEquals("أ ب", Imams.parse(late).getJSONObject("2026-11-02").getString("isha"))
    }
}
