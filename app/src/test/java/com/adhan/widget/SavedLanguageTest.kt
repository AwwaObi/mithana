package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The language AppCompat is told at each start before Android 13, for the texts in the layouts. */
class SavedLanguageTest {
    @Test fun theChosenLanguageIsToldAgain() {
        assertEquals("en", L.layoutTags(24, L.LANGS.indexOf("en") + 1))
        assertEquals("ar", L.layoutTags(32, L.LANGS.indexOf("ar") + 1))
        assertEquals("id", L.layoutTags(32, L.LANGS.indexOf("in") + 1))
        assertEquals("back to the phone's", "", L.layoutTags(32, L.LANG_AUTO))
    }

    @Test fun nothingIsSaidWithoutAChoiceOrFromAndroid13() {
        assertNull(L.layoutTags(32, null))
        assertNull(L.layoutTags(33, L.LANGS.indexOf("en") + 1))
        assertNull(L.layoutTags(36, L.LANG_AUTO))
    }
}
