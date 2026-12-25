package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The vowelled names in the surahs' headings are the plain ones of the index, letter for letter. */
class SurahTitlesTest {
    private val plain = Regex("\\[\"([^\"]+)\",\\d+,\\d+,\"[MD]\"]")
        .findAll(File("src/main/assets/quran/index.json").readText()).map { it.groupValues[1] }.toList()

    private fun letters(t: String) = t.filter {
        it !in '\u064B'..'\u065F' && it != '\u0670' && it !in '\u06D6'..'\u06ED' && it != '\u0640'
    }.replace('\u0625', '\u0623')  // «سبإٍ» and «النبإِ»: the hamza moves with the vowel

    @Test fun everySurahHasItsName() {
        assertEquals(114, plain.size)
        assertEquals(plain.map(::letters), SurahTitles.names.map(::letters))
    }
}
