package com.adhan.widget

import android.app.Application
import com.adhan.widget.Commands.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.ZoneId

/** What a command comes to on this phone: the city it means, what is refused, and what is warned of. */
@RunWith(RobolectricTestRunner::class)
class CommandPlanTest {
    private lateinit var app: Application

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        AppPrefs.setLocation(app, "الرياض", 24.7136, 46.6753, "Asia/Riyadh")
    }

    private fun plan(s: String) = Commands.plan(app, Commands.parse("v=1&$s")!!.actions)
    private fun zones(name: String) = Cities.named(app, name).map { it.zone }

    @Test fun goingBackToTheMinutesCityShowsThemInTheNewTimes() {
        TimeAdjust.set(app, PrayerCalculator.ISHA, 10)
        val adjusted = PrayerRepo.timesFor(app, PrayerRepo.today(app))
        AppPrefs.setLocation(app, "جدة", 21.5433, 39.1728, "Asia/Riyadh")
        assertEquals(adjusted[PrayerCalculator.ISHA], plan("city=Riyadh").times!!.second[PrayerCalculator.ISHA])
    }

    @Test fun aCityIsFoundByItsWholeNameInArabicOrEnglish() {
        assertEquals(listOf("Asia/Riyadh"), zones("Riyadh"))
        for (n in listOf("مكة", "مكة المكرمة", "Makkah", "mecca")) assertEquals(n, 21.4225, Cities.named(app, n).single().lat, 0.01)
        for (n in listOf("المدينه", "Medina", "Madinah")) assertEquals(n, 24.4672, Cities.named(app, n).single().lat, 0.01)
        assertEquals(listOf("Africa/Cairo"), zones("القاهرة"))
        assertEquals(listOf("Africa/Cairo"), zones(" cairo "))
        assertEquals(listOf("Asia/Tokyo"), zones("Tokyo"))
    }

    @Test fun onlyTheAppsOwnPageIsACommand() {
        fun of(link: String) = Commands.fragmentOf(android.net.Uri.parse(link))
        val page = "https://${Commands.HOST}${Commands.PATH}"
        assertEquals("v=1&theme=dark", of("$page#v=1&theme=dark"))
        assertEquals("v=1&theme=dark", of("$page/#v=1&theme=dark"))
        assertEquals("v=1&theme=dark", of("$page?c=v%3D1%26theme%3Ddark"))
        for (other in listOf(
            "http://${Commands.HOST}${Commands.PATH}#v=1", "https://example.com${Commands.PATH}#v=1",
            "https://${Commands.HOST}.example.com${Commands.PATH}#v=1", "https://${Commands.HOST}/mithana/#v=1",
            "https://${Commands.HOST}${Commands.PATH}/more#v=1",
        )) assertNull(other, of(other))
        assertNull(Commands.fragmentOf(null))
    }

    @Test fun partOfANameIsNotACity() {
        for (n in listOf("ال", "Ri", "York", "Saudi Arabia", "السعودية", "", " , ")) assertTrue(n, Cities.named(app, n).isEmpty())
    }

    @Test fun aNameTwoCountriesShareNeedsItsCountry() {
        assertEquals(2, Cities.named(app, "Hyderabad").size)
        assertEquals(listOf("Asia/Karachi"), zones("Hyderabad, Pakistan"))
        assertEquals(listOf("Asia/Karachi"), zones("حيدر آباد، باكستان"))
        assertEquals(listOf("Asia/Riyadh"), zones("Jeddah, Saudi Arabia"))
        assertTrue(zones("Jeddah, Egypt").isEmpty())
    }

    @Test fun anUnknownCityLeavesEveryTimeAsItIs() {
        for (name in listOf("Atlantis", "Hyderabad")) {
            val p = plan("city=$name&method=egypt&adjust.isha=5&theme=dark")
            assertEquals(name, p.unknownCity)
            assertNull(p.times)
            assertTrue(p.apply.single() is Action.Theme)
        }
    }

    @Test fun theNewTimesAreInTheNewCitysClock() {
        val p = plan("city=Cairo")
        assertEquals(ZoneId.of("Africa/Cairo"), p.zone)
        val hour = java.time.Instant.ofEpochMilli(p.times!!.second[PrayerCalculator.DHUHR]).atZone(p.zone).hour
        assertTrue("$hour", hour in 11..13)
        assertTrue(Commands.describe(app, p.apply.single(), p.city).let { "Egypt" in it || "مصر" in it })
    }

    @Test fun minutesPastTheNextTimeAreRefusedBeforehand() {
        val p = plan("adjust.maghrib=170&adjust.isha=5")
        assertEquals(listOf("adjust.maghrib"), p.refused.map { it.key })
        assertEquals(listOf("adjust.isha"), p.apply.map { it.key })
        assertNotNull(p.times)
        assertNull(plan("adjust.maghrib=170").times)
    }

    @Test fun oneReminderSaysThatRemindersComeOn() {
        AlertPrefs.setRemindersEnabled(app, false)
        assertEquals(listOf("reminder.asr", "reminders"), plan("reminder.asr=15").apply.map { it.key })
        AlertPrefs.setRemindersEnabled(app, true)
        assertEquals(listOf("reminder.asr"), plan("reminder.asr=15").apply.map { it.key })
    }

    @Test fun sameSoundAsASilentOneIsWarnedOf() {
        assertFalse(plan("sound.fajr=same").silencesAdhan(app))
        assertTrue(plan("sound.fajr=same&sound=silent").silencesAdhan(app))
        AlertPrefs.setSound(app, AlertPrefs.MAIN, AlertPrefs.SOUND_SILENT, null, null)
        assertTrue(plan("sound.fajr=same").silencesAdhan(app))
        assertFalse(plan("sound.fajr=same&sound=makkah").silencesAdhan(app))
    }

    @Test fun aLinksOwnWordsStayShort() {
        val long = Commands.shown("a\n\n\nb " + "x".repeat(80))
        assertFalse(long.contains('\n'))
        assertTrue(long.length <= 41)
    }
}
