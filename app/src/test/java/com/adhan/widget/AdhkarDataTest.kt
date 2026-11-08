package com.adhan.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Each dhikr has its own counter: entries that held several adhkar were split. */
class AdhkarDataTest {
    private val chapters = JSONObject(File("src/main/assets/adhkar.json").readText()).getJSONArray("chapters")
    private fun items(c: Int) = chapters.getJSONObject(c).getJSONArray("items").let { a ->
        (0 until a.length()).map { plain(a.getJSONObject(it).getString("text")) to a.getJSONObject(it).getInt("repeat") }
    }

    /** Letters only: the data and this file may order diacritics differently. */
    private fun plain(t: String) = t.filter { it !in 'ً'..'ٟ' && it != 'ٰ' && it !in 'ۖ'..'ۭ' && it != 'ـ' }

    @Test fun noEntryHoldsTheThreeQulsTogether() {
        for (c in 0 until 2) for ((t, _) in items(c)) {
            assertTrue(t.take(60), t.split("بسم الله الرحمن الرحيم").size <= 2)
        }
    }

    @Test fun tasbihAfterPrayerIsThreeCountersOf33ThenOne() {
        val after = items(1)
        val i = after.indexOfFirst { it.first == "((سبحان الله))" }
        assertTrue(i >= 0)
        assertEquals(listOf(33, 33, 33, 1), after.subList(i, i + 4).map { it.second })
    }

    @Test fun tasbihBeforeSleepIs33_33_34() {
        val sleep = items(2)
        val i = sleep.indexOfFirst { it.first == "((سبحان الله))" }
        assertTrue(i >= 0)
        assertEquals(listOf(33, 33, 34), sleep.subList(i, i + 3).map { it.second })
    }

    @Test fun istighfarAfterPrayerIsThreeTimes() {
        assertEquals("((أستغفر الله))" to 3, items(1)[0])
    }

    @Test fun hasbiyallahIsSevenTimes() {
        assertEquals(7, items(0).single { it.first.startsWith("((حسبي الله") }.second)
    }

    @Test fun everyCountIsPositive() {
        for (c in 0 until chapters.length()) for ((t, r) in items(c)) assertTrue(t.take(40), r >= 1 && t.isNotBlank())
    }
}
