package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The Tanzil text in the King Fahd Complex's marks, for its Hafs font. */
class HafsTextTest {
    private val lines = File("src/main/assets/quran/quran-uthmani.txt").readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .map { it.split('|', limit = 3) }
    private val converted = HafsText.convertAll(
        lines.map { it[2] },
        lines.indices.filter { it == 0 || lines[it][0] != lines[it - 1][0] }.toHashSet(),
    )

    @Test fun onlyMarksChangeAndTheLengthStays() {
        for ((i, l) in lines.withIndex()) {
            val raw = l[2]
            val shown = converted[i]
            assertEquals(raw.length, shown.length)
            for (k in raw.indices) if (raw[k] != shown[k]) {
                assert(raw[k] in "ًٌٍْ۟") { "ayah $i changed ${raw[k]} at $k" }
            }
        }
    }

    /** The counts of the Complex's own text (Hafs 3.0, its Word file) for every sukun and tanween. */
    @Test fun marksMatchTheComplexText() {
        val count = HashMap<Char, Int>()
        for (a in converted) for (c in a) count[c] = (count[c] ?: 0) + 1
        assertEquals(3988, count['ْ'])  // the rounded zero over a silent letter
        assertEquals(2901, count['ࣰ'])
        assertEquals(1807, count['ࣱ'])
        assertEquals(1935, count['ࣲ'])
        assertEquals(734, count['ً'])
        assertEquals(578, count['ٌ'])
        assertEquals(null, count['۟'])
    }

    @Test fun tanweenBeforeAThroatLetterStaysAndOthersBecomeSequential() {
        assertEquals("عَلِيمٌ حَكِيمٌ", HafsText.convert("عَلِيمٌ حَكِيمٌ"))
        assertEquals("عَلِيمࣱ قَدِيرٌ", HafsText.convert("عَلِيمٌ قَدِيرٌ"))
        // The last tanween reads into the next ayah.
        assertEquals("قَدِيرࣱ", HafsText.convert("قَدِيرٌ", 'و'))
        // Iqlab: the single vowel with the small meem.
        assertEquals("سَمِيعُۢ بَصِيرٌ", HafsText.convert("سَمِيعٌۢ بَصِيرٌ"))
        assertEquals("مِنۡ", HafsText.convert("مِنْ"))
    }
}
