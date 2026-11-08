package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TafsirTest {
    @Test fun fiveBooksWithCheckedIds() {
        assertEquals(listOf(16, 14, 91, 15, 90), Tafsir.SOURCES.map { it.id })
        assertEquals(
            listOf("التفسير الميسر", "تفسير ابن كثير", "تفسير السعدي", "تفسير الطبري", "تفسير القرطبي"),
            Tafsir.SOURCES.map { it.title },
        )
    }

    @Test fun ayahAddress() {
        assertEquals("https://api.quran.com/api/v4/tafsirs/91/by_ayah/2:255", Tafsir.url(Tafsir.SOURCES[2], 2, 255))
    }

    @Test fun parsesTheApiAnswer() {
        val json = """{"tafsir":{"verses":{"2:6":{"id":13},"2:7":{"id":14}},"resource_id":91,
            "resource_name":"Arabic Saddi Tafseer","text":"<p>نص</p>"}}"""
        val e = Tafsir.parse(json)!!
        assertEquals("<p>نص</p>", e.html)
        assertEquals(setOf("2:6", "2:7"), e.ayahKeys.toSet())
        assertNull(Tafsir.parse("{}"))
    }
}
