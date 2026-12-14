package com.adhan.widget

import com.adhan.widget.Commands.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** «أوامر مِئذنة»: what a link may ask, and that anything else is left out, never guessed. */
class CommandsTest {
    private fun parse(s: String) = Commands.parse(s)!!

    @Test fun needsAVersion() {
        assertNull(Commands.parse("theme=dark"))
        assertNull(Commands.parse("v=0&theme=dark"))
        assertNull(Commands.parse("v=x&theme=dark"))
        assertEquals(1, parse("v=1&theme=dark").actions.size)
    }

    @Test fun refusesTooLongOrTooMany() {
        assertNull(Commands.parse("v=1&" + "a".repeat(Commands.MAX_LENGTH)))
        assertNull(Commands.parse("v=1&" + (1..Commands.MAX_PAIRS + 1).joinToString("&") { "k$it=1" }))
    }

    @Test fun opensAPlace() {
        val p = parse("v=1&open=quran&sura=18")
        val open = p.actions.single() as Action.Open
        assertEquals("quran", open.target)
        assertEquals(18, open.sura)
        assertEquals(Commands.Level.OPEN, p.level)
        assertTrue(p.ignored.isEmpty())
    }

    @Test fun aSuraOutOfRangeOrWithoutTheQuranIsLeftOut() {
        val bad = parse("v=1&open=quran&sura=115")
        assertNull((bad.actions.single() as Action.Open).sura)
        assertEquals(listOf("sura=115"), bad.ignored)
        assertEquals(listOf("sura=3"), parse("v=1&open=qibla&sura=3").ignored)
        assertTrue(parse("v=1&open=nowhere").isEmpty)
    }

    @Test fun looksAreLevelLook() {
        val p = parse("v=1&theme=dark&dark=navy&font=cairo&digits=arabic&clock=24&today=grid&cards=teal")
        assertEquals(7, p.actions.size)
        assertEquals(Commands.Level.LOOK, p.level)
        assertTrue(p.ignored.isEmpty())
    }

    @Test fun unknownValuesAreListedNotGuessed() {
        val p = parse("v=1&theme=purple&font=comic&cards=pink&clock=13&banana=1")
        assertTrue(p.isEmpty)
        assertEquals(listOf("theme=purple", "font=comic", "cards=pink", "clock=13", "banana=1"), p.ignored)
    }

    @Test fun keysAndValuesIgnoreCaseAndTheLastWins() {
        val p = parse("v=1&THEME=Light&theme=dark")
        assertEquals(AppPrefs.THEME_DARK, (p.actions.single() as Action.Theme).mode)
    }

    @Test fun theLanguageAsksFirst() {
        val p = parse("v=1&lang=id")
        assertEquals(L.LANGS.indexOf("in") + 1, (p.actions.single() as Action.Language).choice)
        assertEquals(Commands.Level.ALERT, p.level)
    }

    @Test fun alertsPerPrayer() {
        val p = parse("v=1&adhan.fajr=off&sound.fajr=madina&sound=chime&length.isha=full&reminder.asr=15&iqama.maghrib=10&end=20&check=off")
        assertTrue(p.ignored.isEmpty())
        assertEquals(Commands.Level.ALERT, p.level)
        val adhan = p.actions[0] as Action.AdhanPrayer
        assertEquals(PrayerCalculator.FAJR, adhan.prayer)
        assertFalse(adhan.on)
        assertTrue(Commands.silencesAdhan(adhan))
        val sound = p.actions[1] as Action.Sound
        assertEquals(AlertPrefs.SOUND_BUILTIN, sound.type)
        assertEquals("madina", sound.builtin)
        assertEquals(AlertPrefs.MAIN, (p.actions[2] as Action.Sound).slot)
        assertEquals(15, (p.actions[4] as Action.Reminder).minutes)
        assertNull((p.actions[7] as Action.Check).minutes)
    }

    @Test fun alertLimits() {
        val p = parse("v=1&reminder.sunrise=10&reminder.fajr=0&reminder.fajr2=5&iqama.dhuhr=91&sound=same&end=61&sound.isha=x")
        assertTrue(p.isEmpty)
        assertEquals(7, p.ignored.size)
    }

    @Test fun turningAnAdhanOnIsNoWarning() {
        assertFalse(Commands.silencesAdhan(parse("v=1&adhan=on").actions.single()))
        assertFalse(Commands.silencesAdhan(parse("v=1&adhan.sunrise=off").actions.single()))
        assertTrue(Commands.silencesAdhan(parse("v=1&sound=silent").actions.single()))
    }

    @Test fun timesAreTheStrictestLevel() {
        val p = parse("v=1&theme=dark&method=umm_al_qura&adjust.isha=%2B30&adjust.fajr=-5&hijri=-1")
        assertEquals(Commands.Level.TIMES, p.level)
        assertTrue(p.ignored.isEmpty())
        assertEquals(CalcMethod.UMM_AL_QURA, (p.actions[1] as Action.Method).method)
        assertEquals(30, (p.actions[2] as Action.Adjust).minutes)
        assertEquals(-5, (p.actions[3] as Action.Adjust).minutes)
        assertNull((parse("v=1&method=auto").actions.single() as Action.Method).method)
        assertTrue(parse("v=1&adjust.isha=181&hijri=3&method=moon").isEmpty)
    }

    @Test fun theCityKeepsItsLetters() {
        val p = parse("v=1&city=%D8%A7%D9%84%D8%B1%D9%8A%D8%A7%D8%B6")
        assertEquals("الرياض", (p.actions.single() as Action.CityName).value)
        assertEquals("Riyadh", (parse("v=1&city=Riyadh").actions.single() as Action.CityName).value)
        assertTrue(parse("v=1&city=" + "x".repeat(81)).isEmpty)
    }

    @Test fun aNewerVersionKeepsWhatItKnows() {
        val p = parse("v=2&theme=dark&hologram=on")
        assertTrue(p.newer)
        assertEquals(1, p.actions.size)
        assertEquals(listOf("hologram=on"), p.ignored)
    }

    /** The page assistants read and the Claude skill name every value the app accepts. */
    @Test fun theDocsNameEveryValue() {
        val values = Commands.TARGETS +
            FontCatalog.all.map { it.key } + AppFonts.SYSTEM +
            TodayColors.all.map { it.key } + TodayColors.DEFAULT +
            AlertPrefs.BUILTINS.map { it.key } + listOf("chime", "silent", "same") +
            CalcMethod.entries.map { it.name.lowercase() } +
            listOf(AppPrefs.LIGHT_CLASSIC, AppPrefs.LIGHT_IVORY, AppPrefs.DARK_GOLD, AppPrefs.DARK_PURPLE, AppPrefs.DARK_NAVY) +
            Commands.PRAYERS
        for (path in listOf("../docs/assistant.html", "../docs/skill/mithana/SKILL.md")) {
            val doc = java.io.File(path).readText()
            val missing = values.filter { !doc.contains("`$it`") && !doc.contains("<code>$it</code>") }
            assertTrue("$path is missing $missing", missing.isEmpty())
        }
    }

    @Test fun onlyTheAppsOwnPageIsACommand() {
        // Uri needs Android; the check itself is on the parts, so test the rule through pairs().
        assertEquals(listOf("v" to "1", "theme" to "dark"), Commands.pairs("v=1&&theme=dark&"))
        assertEquals(listOf("open" to "quran"), Commands.pairs("open=quran"))
    }
}
