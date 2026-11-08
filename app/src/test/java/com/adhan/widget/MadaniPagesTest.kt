package com.adhan.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class MadaniPagesTest {
    private val index = JSONObject(File("src/main/assets/quran/index.json").readText())
    private val pages = index.getJSONArray("pages").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val suras = index.getJSONArray("suras").let { a -> IntArray(a.length()) { a.getJSONArray(it).getInt(2) } }
    private val book = madaniReaderPages(pages, suras, 6236)

    @Test fun sixHundredFourPagesCoverEveryAyahOnce() {
        assertEquals(604, book.size)
        val ayahs = book.flatMap { page -> page.slices.flatMap { (it.start.ayah..it.lastAyah).toList() } }
        assertEquals((0 until 6236).toList(), ayahs)
    }

    @Test fun alFatihaAloneThenAlBaqarah() {
        assertEquals(listOf(0), book[0].slices.map { it.surahHeading })
        assertEquals(6, book[0].lastAyah)
        assertEquals(7, book[1].start.ayah)
        assertEquals(1, book[1].slices.first().surahHeading)
    }

    @Test fun headingOnlyWhereASurahStarts() {
        // Page 2 continues Al-Baqarah.
        assertNull(book[2].slices.single().surahHeading)
        // The last page: Al-Ikhlas, Al-Falaq and An-Nas, each with its heading.
        assertEquals(listOf(111, 112, 113), book.last().slices.map { it.surahHeading })
    }
}
