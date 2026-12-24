package com.adhan.widget

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** «بحث الأوامر»: the words people type find the command they mean, and nothing is guessed. */
@RunWith(RobolectricTestRunner::class)
// The same sandbox as AssistantFragmentTest, for the same reason.
@org.robolectric.annotation.Config(qualifiers = "ar", instrumentedPackages = ["com.adhan.widget.arabic"])
class CommandSearchTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val index by lazy { CommandSearch.index(app) }

    private fun find(q: String) = CommandSearch.find(index, q)
    /** The first row, as «key=value» of each of its options. */
    private fun first(q: String) = find(q).firstOrNull()?.options?.map { a ->
        a.key + "=" + a.value + ((a as? Commands.Action.Open)?.sura?.let { "#$it" } ?: "")
    }.orEmpty()

    @Test fun aPrayerAndItsNumber() {
        for (q in listOf("إقامة العشاء 15", "اقامه العشا ١٥", "خل اقامة العشاء بعد 15 دقيقة".replace("بعد ", ""), "iqama isha 15", "إقامة العشاء ربع ساعة"))
            assertEquals(q, listOf("iqama.isha=15"), first(q))
        assertEquals(listOf("reminder.fajr=10"), first("ذكرني قبل الفجر 10"))
        assertEquals(listOf("reminder.fajr=30"), first("تذكير للفجر نص ساعة"))
    }

    /** The general sound doesn't reach a prayer with its own, so its name doesn't promise all of them. */
    @Test fun theGeneralSoundIsNamedAsInTheAlerts() {
        val general = find("صوت كل الصلوات").first().options.first()
        assertEquals("sound", general.key)
        assertEquals("صوت الأذان", Commands.titled(app, general).first)
        assertEquals("صوت الأذان (الفجر)", Commands.titled(app, find("صوت الفجر").first().options.first()).first)
    }

    @Test fun withoutAValueTheChoicesAreOffered() {
        assertTrue(first("إقامة العشاء").containsAll(listOf("iqama.isha=10", "iqama.isha=20")))
        val sounds = first("صوت الفجر")
        assertTrue("$sounds", sounds.size > 5 && sounds.all { it.startsWith("sound.fajr=") })
        assertEquals(listOf("theme=light", "theme=dark", "theme=auto"), first("المظهر"))
    }

    @Test fun aValueAloneIsEnoughWhenItSaysWhatItIs() {
        assertEquals(listOf("theme=dark"), first("داكن"))
        assertEquals(listOf("theme=dark"), first("الوضع الليلي"))
        assertEquals(listOf("theme=dark"), first("dark mode"))
        assertEquals(listOf("sound=afasy"), first("العفاسي"))
        assertEquals(listOf("sound.fajr=madina"), first("صوت الفجر المسجد النبوي"))
        assertEquals(listOf("font=cairo"), first("font cairo"))
        assertEquals(listOf("clock=24"), first("نظام 24"))
        assertEquals(listOf("lang=en"), first("اللغة الانجليزية"))
    }

    @Test fun onAndOff() {
        assertEquals(listOf("adhan=off"), first("طفي الأذان"))
        assertEquals(listOf("adhan.fajr=off"), first("ايقاف أذان الفجر"))
        assertEquals(listOf("adhan.fajr=off"), first("turn off fajr adhan"))
        assertEquals(listOf("vibrate=on"), first("شغل الاهتزاز"))
        // On its own it says nothing.
        assertTrue(find("تشغيل").isEmpty())
        assertTrue(find("off").isEmpty())
    }

    @Test fun placesAndSurahs() {
        assertEquals(listOf("open=qibla"), first("القبلة"))
        assertEquals(listOf("open=qibla"), first("افتح القبلة"))
        assertEquals(listOf("open=kahf"), first("سورة الكهف"))
        assertEquals(listOf("open=quran#36"), first("سورة يس"))
        assertEquals(listOf("open=quran#2"), first("البقرة"))
        assertEquals(listOf("open=quran#50"), first("سورة ق"))
        assertEquals(listOf("open=quran"), first("سورة"))
        assertEquals(1, find("سورة").size)
    }

    @Test fun minutesOfATimeSayTheirDirection() {
        assertEquals(setOf("adjust.fajr=5", "adjust.fajr=-5"), first("تعديل الفجر 5").toSet())
        assertEquals(listOf("adjust.fajr=-5"), first("قدم الفجر 5"))
        assertEquals(listOf("adjust.isha=3"), first("أخر العشاء 3"))
        assertEquals(listOf("open=time_adjust"), first("تعديل الفجر"))
    }

    @Test fun aCityKeepsItsName() {
        assertEquals(listOf("city=جدة"), first("مدينة جدة"))
        assertEquals(listOf("city=New York"), first("city New York"))
        assertEquals(listOf("city=المدينة المنورة"), first("المدينة المنورة"))
        assertTrue(first("مدينة السفر").none { it.startsWith("city=") })
    }

    @Test fun whatIsNotUnderstoodOffersNothing() {
        for (q in listOf("", " ", "بيتزا", "أذان الفجر بيتزا", "حكم صلاة الجماعة", "ابغى", "x".repeat(200))) assertTrue(q, find(q).isEmpty())
        // Out of a setting's range.
        assertTrue(first("إقامة العشاء 500").isEmpty())
    }

    @Test fun neverMoreThanAFewRowsAndEveryOneRuns() {
        for (q in listOf("الفجر", "أذان", "اذكار", "ا", "م", "fajr", "لون")) {
            val hits = find(q)
            assertTrue(q, hits.size <= CommandSearch.LIMIT)
            for (a in hits.flatMap { it.options }) {
                val back = Commands.parse(CommandSearch.fragment(a))!!
                assertEquals(q, a.key to a.value, back.actions.single().let { it.key to it.value })
                assertTrue(back.ignored.isEmpty())
            }
        }
    }

    /** Read with Android's own JSON here, which is stricter than the plain tests' ([HelpSearchTest]). */
    @Test fun theAssistantsAnswersOpenOnAndroid() {
        val index = HelpSearch.index(org.robolectric.RuntimeEnvironment.getApplication())
        assertTrue(index.topics.size > 60)
        for (topic in index.topics) {
            assertTrue(topic.id, index.topics.first { it.id == topic.id } === topic && index.search(topic.questionAr).topics.firstOrNull() === topic)
            // The command offered under an answer is one the search knows.
            topic.command?.let { assertTrue("${topic.id}: $it", find(it).isNotEmpty()) }
        }
    }
}
