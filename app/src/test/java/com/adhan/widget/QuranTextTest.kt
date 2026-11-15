package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The Quran text and its surah index, read from the app's own assets. */
class QuranTextTest {
    private val lines = File("src/main/assets/quran/quran-uthmani.txt").readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .map { it.split('|', limit = 3) }
    private fun ayah(s: Int, a: Int) = lines.first { it[0] == "$s" && it[1] == "$a" }[2]
    private val basmala = ayah(1, 1)
    private fun letters(t: String) = t.filter {
        it !in '\u064B'..'\u065F' && it != '\u0670' && it !in '\u06D6'..'\u06ED' && it != '\u0640'
    }
    private val head = letters(basmala).take(4)

    @Test fun thereAre6236Ayahs() = assertEquals(6236, lines.size)

    @Test fun atTinAndAlQadrLoseTheirBasmala() {
        for (s in listOf(95, 97)) {
            val raw = ayah(s, 1)
            assertTrue("surah $s should start with a basmala", letters(raw).startsWith(letters(basmala)))
            val shown = QuranData.stripBasmala(raw, basmala)
            assertFalse("surah $s still starts with a basmala: $shown", letters(shown).startsWith(head))
            assertTrue(shown.isNotEmpty() && shown.length < raw.length)
        }
    }

    @Test fun everySurahFirstAyahIsShownWithoutBasmala() {
        for (s in 2..114) {
            if (s == 9) continue
            val shown = QuranData.stripBasmala(ayah(s, 1), basmala)
            assertFalse("surah $s: $shown", letters(shown).startsWith(head))
            assertTrue("surah $s is empty", shown.isNotBlank())
        }
    }

    @Test fun otherTextIsUntouched() {
        assertEquals(ayah(2, 255), QuranData.stripBasmala(ayah(2, 255), basmala))
        assertEquals(ayah(9, 1), QuranData.stripBasmala(ayah(9, 1), basmala))
    }

    @Test fun surahNamesInStandardSpelling() {
        val index = File("src/main/assets/quran/index.json").readText()
        for (name in listOf("إبراهيم", "سبأ", "الإنسان", "النبأ", "الانفطار", "الانشقاق")) assertTrue(name, "\"$name\"" in index)
        for (name in listOf("ابراهيم", "سبإ", "الانسان", "النبإ", "الإنفطار", "الإنشقاق")) assertFalse(name, "\"$name\"" in index)
    }

    @Test fun marksAreTiedToTheirWords() {
        val nb = '\u00A0'
        val marks = ('\u06D6'..'\u06DC') + '\u06E9'
        for (line in lines) {
            val raw = line[2]
            val tied = QuranData.tied(raw)
            // Nothing but spaces changes.
            assertEquals(raw, tied.replace(nb, ' '))
            val words = tied.split(' ')
            for (w in words) {
                assertFalse("a mark starts a word in ${line[0]}:${line[1]}", w.first() in marks)
                assertFalse("the hizb sign ends a word in ${line[0]}:${line[1]}", w.last() == '\u06DE')
            }
        }
        // Al-An'am 149: the pause mark stays with the word before it.
        assertTrue(QuranData.tied(ayah(6, 149)).contains("${nb}\u06D6 "))
    }
}
