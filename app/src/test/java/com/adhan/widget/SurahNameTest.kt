package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** A surah's name typed in full means that surah, in the surah field and in the search. */
@RunWith(RobolectricTestRunner::class)
class SurahNameTest {
    private val names by lazy { QuranData.suras.map { it.name } }

    @Before fun load() = QuranData.load(RuntimeEnvironment.getApplication())

    @Test fun everyNameTypedInFullGivesItself() {
        assertEquals(114, names.size)
        names.forEachIndexed { i, name ->
            assertEquals(name, i, QuranMatch.named(names, name))
            assertEquals(name, i, QuranMatch.named(names, "سورة $name "))
            assertEquals(name, QuranData.suras[i].start, QuranSearchSheet.reference("$name ١"))
        }
    }

    @Test fun lettersWrittenOtherwiseStillGiveIt() {
        for ((typed, name) in listOf("النسا" to "النساء", "النّاس" to "الناس", "الاسراء" to "الإسراء", "البقره" to "البقرة")) {
            assertEquals(typed, names.indexOf(name), QuranMatch.named(names, typed))
        }
    }

    @Test fun whatMayBeTwoSurahsOrNoneChoosesNothing() {
        // Without its alif it may be either of «النساء» and «الناس».
        assertNull(QuranMatch.named(names, "النس"))
        assertNull(QuranMatch.named(names, "البق"))
        assertNull(QuranMatch.named(names, ""))
    }
}
