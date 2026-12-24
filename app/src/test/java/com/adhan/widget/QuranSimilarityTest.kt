package com.adhan.widget

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranSimilarityTest {
    @Test fun highlightsDifferentWordsWithTheirOriginalMarks() {
        val first = verses.getValue("2:35")
        val second = verses.getValue("7:19")
        val changes = QuranSimilarity(listOf(first, second)).differences(0, 1)
        assertTrue(changes.first.map(first::substring).contains("رَغَدًا"))
        assertTrue(changes.second.map(second::substring).contains("فَكُلَا"))
        assertFalse(changes.first.map(first::substring).contains("ٱلْجَنَّةَ"))
    }

    @Test fun ignoresMarks() {
        val index = QuranSimilarity(listOf("ٱلرَّحْمَٰنُ", "الرَّحْمَٰنُ ۛ"))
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
    }
}
