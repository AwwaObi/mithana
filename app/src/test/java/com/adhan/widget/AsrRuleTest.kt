package com.adhan.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Asr follows the method: there is no separate setting for it. */
class AsrRuleTest {
    @Test fun automaticFollowsTheCountry() {
        assertTrue(CalcPrefs.hanafi(null, "Asia/Karachi"))
        assertFalse(CalcPrefs.hanafi(null, "Asia/Riyadh"))
        assertFalse(CalcPrefs.hanafi(null, "Europe/Istanbul"))
    }

    @Test fun aChosenMethodKeepsItsOwnAsr() {
        // A Saudi traveller who keeps Umm al-Qura in Pakistan keeps its Asr.
        assertFalse(CalcPrefs.hanafi(CalcMethod.UMM_AL_QURA, "Asia/Karachi"))
        assertTrue(CalcPrefs.hanafi(CalcMethod.KARACHI, "Asia/Riyadh"))
    }
}
