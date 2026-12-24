package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranMatchTest {
    private fun find(text: String, query: String) = QuranMatch.ranges(QuranMatch.fold(text), text, QuranMatch.terms(query))

    @Test fun uthmaniSpellingMatchesWhatPeopleType() {
        assertNotNull(find("ذَٰلِكَ ٱلْكِتَٰبُ لَا رَيْبَ ۛ فِيهِ ۛ", "الكتاب"))
        assertNotNull(find("ٱلرَّحْمَٰنِ ٱلرَّحِيمِ", "الرحمن"))
        assertNotNull(find("عَلَّمَ ٱلْقُرْءَانَ", "علم القرآن"))
    }

    @Test fun everyWordMustBeThere() {
        assertNull(find("عَلَّمَ ٱلْقُرْءَانَ", "علم الكتاب"))
    }

    @Test fun highlightCoversTheWordWithItsMarks() {
        val text = "عَلَّمَ ٱلْقُرْءَانَ"
        val r = find(text, "علم")!!.single()
        assertEquals("عَلَّمَ", text.substring(r.first, r.last + 1))
    }

    private val ayahs by lazy {
        java.io.File("src/main/assets/quran/quran-uthmani.txt").readLines().filter { it.isNotBlank() }.map(QuranMatch::fold)
    }

    /** What people type, and in how many ayahs of the Mushaf's text it is at least. */
    @Test fun wordsTheMushafSpellsOtherwiseAreFound() {
        val least = mapOf(
            "الصلاة" to 55, "الزكاة" to 26, "الحياة" to 55, "الليل" to 55, "التوراة" to 14, "إسرائيل" to 40, "النبيين" to 12,
            "إبراهيم" to 60, "داود" to 14, "داوود" to 14, "النجاة" to 1, "مشكاة" to 1, "بالغداة" to 2, "إحداهما" to 5,
            "الأميين" to 2, "سواهن" to 1, "هداكم" to 5, "السيئات" to 10, "خاسئين" to 2, "يستوون" to 2, "ننجي" to 2,
            "اللاتي" to 5, "اللذان" to 1, "موسى" to 120, "عيسى" to 20, "الملائكة" to 50, "الربا" to 5, "السماوات" to 170,
            "أقيموا الصلاة وآتوا الزكاة" to 5, "بني إسرائيل" to 35,
        )
        for ((typed, n) in least) {
            val terms = QuranMatch.terms(typed)
            val found = ayahs.count { a -> terms.all { it in a.text } }
            assertTrue("$typed: $found", found >= n)
        }
    }

    @Test fun aSpelledOutWordIsHighlightedWhole() {
        for ((text, typed) in listOf("وَأَقِيمُوا۟ ٱلصَّلَوٰةَ" to "الصلاة", "وَٱلَّيْلِ إِذَا يَغْشَىٰ" to "الليل", "ٱلنَّبِيِّـۧنَ" to "النبيين")) {
            val r = find(text, typed)!!.single()
            val word = text.substring(r.first, r.last + 1)
            assertTrue(word, word.first() == 'ل' && r.last == text.indexOf(' ', r.first).let { if (it < 0) text.lastIndex else it - 1 })
        }
    }
}
