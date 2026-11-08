package com.adhan.widget

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranSimilarityTest {
    @Test fun findsCloseWordingInTheBundledQuran() {
        val index = QuranSimilarity(verses.values.toList())
        for ((first, second) in listOf("2:58" to "7:161", "2:136" to "3:84", "3:133" to "57:21", "2:35" to "7:19")) {
            val matches = index.find(keys.indexOf(first))
            assertTrue("$first should include $second", keys.indexOf(second) in matches)
            assertFalse(keys.indexOf(first) in matches)
        }
    }

    @Test fun keepsAllRepetitionsOfTheRefrainInArRahman() {
        val index = QuranSimilarity(verses.values.toList())
        val selected = keys.indexOf("55:13")
        val repeated = index.find(selected).filter { index.differences(selected, it).first.isEmpty() }
        assertEquals(30, repeated.size)
        assertTrue(repeated.all { keys[it].startsWith("55:") })
    }

    @Test fun highlightsDifferentWordsWithTheirOriginalMarks() {
        val first = verses.getValue("2:35")
        val second = verses.getValue("7:19")
        val changes = QuranSimilarity(listOf(first, second)).differences(0, 1)
        assertTrue(changes.first.map(first::substring).contains("رَغَدًا"))
        assertTrue(changes.second.map(second::substring).contains("فَكُلَا"))
        assertFalse(changes.first.map(first::substring).contains("ٱلْجَنَّةَ"))
    }

    @Test fun ignoresMarksButDoesNotReturnAnUnrelatedShortVerse() {
        val index = QuranSimilarity(listOf("ٱلرَّحْمَٰنُ", "الرَّحْمَٰنُ ۛ", "ٱلرَّحِيمُ"))
        assertEquals(listOf(1), index.find(0))
        assertTrue(index.differences(0, 1).first.isEmpty())
        assertTrue(index.differences(0, 1).second.isEmpty())
    }

    @Test fun highlightsDifferentHamzaForms() {
        val index = QuranSimilarity(listOf("أَنْ", "إِنْ"))
        assertEquals(listOf(0..3), index.differences(0, 1).first)
        assertEquals(listOf(0..3), index.differences(0, 1).second)
    }

    @Test fun completeReferenceCatalogResolvesToBundledVerses() {
        val examples = QuranSimilarData.examples
        assertEquals(listOf(89, 84, 74, 92, 71), QuranSimilarData.Section.entries.map { section ->
            examples.count { it.section == section }
        })
        for (example in examples) {
            assertTrue(example.passages.size >= 2)
            assertTrue(example.sourcePage in 11..128)
            for (passage in example.passages) {
                assertTrue(passage.first <= passage.last)
                for (ayah in passage.first..passage.last) {
                    val key = "${passage.surah}:$ayah"
                    assertTrue("Missing verse $key on source page ${example.sourcePage}", key in verses)
                }
            }
        }
        assertTrue(examples.any { it.passages == listOf(
            QuranSimilarData.Passage(7, 109, 112), QuranSimilarData.Passage(26, 34, 37),
        ) })
    }

    private companion object {
        val verses = File("src/main/assets/quran/quran-uthmani.txt").useLines { lines ->
            lines.filter { it.firstOrNull()?.isDigit() == true }
                .map { it.split('|', limit = 3) }
                .associate { (sura, ayah, text) ->
                    val display = if (ayah == "1" && sura != "1" && sura != "9") {
                        QuranData.stripBasmala(text, "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ")
                    } else text
                    "$sura:$ayah" to display
                }
        }
        val keys = verses.keys.toList()
    }
}
