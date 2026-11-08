package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
}
