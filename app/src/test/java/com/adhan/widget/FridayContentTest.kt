package com.adhan.widget

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FridayContentTest {
    @Test fun fridayPracticesHaveDistinctTitlesAndSources() {
        val items = JSONArray(File("src/main/assets/daily_sunan.json").readText())
        val friday = (0 until items.length()).map { items.getJSONObject(it) }
            .filter { it.getString("group") == SunnahGuide.FRIDAY_GROUP }
        assertEquals(7, friday.size)
        assertEquals(friday.size, friday.map { it.getString("title") }.toSet().size)
        friday.forEach {
            assertTrue(it.getString("text").isNotBlank())
            assertTrue(!it.isNull("bukhari") || !it.isNull("muslim") || it.optString("source").isNotBlank())
        }
    }

    /** One punctuation for every sunnah's hadith: its words between «», and ﷺ as one sign. */
    @Test fun sunanAreWrittenInOneStyle() {
        val items = JSONArray(File("src/main/assets/daily_sunan.json").readText())
        for (i in 0 until items.length()) {
            val text = items.getJSONObject(i).getString("text")
            val title = items.getJSONObject(i).getString("title")
            assertTrue(title, '"' !in text && "صلى الله عليه وسلم" !in text && "  " !in text)
            assertEquals(title, text.count { it == '«' }, text.count { it == '»' })
        }
    }

    @Test fun comprehensiveSupplicationsKeepOneFullerVersionPerRepeatedPair() {
        val chapters = JSONObject(File("src/main/assets/adhkar.json").readText()).getJSONArray("chapters")
        val general = (0 until chapters.length()).map { chapters.getJSONObject(it) }
            .first { it.getString("title") == "أدعية جامعة" }.getJSONArray("items")
        assertEquals(154, general.length())
        val texts = (0 until general.length()).map { general.getJSONObject(it).getString("text") }
        assertEquals(texts.size, texts.toSet().size)
        assertTrue(texts.any { it.contains("فَاجعل عَاقِبتَه رشدا") })
    }
}
