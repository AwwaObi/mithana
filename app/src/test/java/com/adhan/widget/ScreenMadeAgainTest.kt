package com.adhan.widget

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Screens whose view is made again (the side rail hidden or back), or whose settings change while they show. */
@RunWith(RobolectricTestRunner::class)
class ScreenMadeAgainTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Before fun place() {
        AppPrefs.setLocation(app, "T", 24.7136, 46.6753, "Asia/Riyadh")
        GuideFragment.seen(app)
    }

    @After fun reset() {
        WideScreen.railShown = false
        Hijri.setOffset(app, 0)
    }

    private fun main() = Robolectric.buildActivity(MainActivity::class.java).setup().get()

    private fun MainActivity.shown(): Fragment {
        supportFragmentManager.executePendingTransactions()
        return supportFragmentManager.findFragmentById(R.id.content)!!
    }

    /** As the activity does when the rail's room changes. */
    private fun MainActivity.madeAgain(rail: Boolean) {
        WideScreen.railShown = rail
        val f = shown()
        supportFragmentManager.beginTransaction().detach(f).commitNow()
        supportFragmentManager.beginTransaction().attach(f).commitNow()
    }

    private fun texts(v: View): List<String> = when (v) {
        is TextView -> listOf(v.text.toString())
        is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun View.described(text: String): View? = when {
        contentDescription == text -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).described(text) }
        else -> null
    }

    @Test @Config(qualifiers = "w610dp-h900dp")
    fun homeKeepsItsBlocksFromTwoColumnsBackToOne() {
        val main = main()
        main.madeAgain(rail = false)
        assertTrue(WideScreen.twoColumns(main))
        main.madeAgain(rail = true)
        assertFalse(WideScreen.twoColumns(main))
        val home = main.shown().requireView()
        for (id in listOf(R.id.todayCard, R.id.shortcutsBlock, R.id.hadithCard, R.id.sunnahCard)) assertNotNull(home.findViewById<View>(id))
    }

    @Test @Config(qualifiers = "w700dp-h900dp")
    fun theQuranHidesTheRailAndLeavesItAsItWas() {
        val main = main()
        assertTrue(WideScreen.railShown)
        main.openTab(R.id.nav_quran)
        assertTrue(main.shown() is QuranFragment)
        assertFalse(WideScreen.railShown)
        // Brought back over the Quran, and hidden there again: for that visit only.
        main.findViewById<View>(R.id.navHandle).performClick()
        assertTrue(WideScreen.railShown)
        main.findViewById<View>(R.id.navHide).performClick()
        assertFalse(WideScreen.railShown)
        assertFalse(WideScreen.railTucked(main))
        main.openTab(R.id.nav_times)
        assertTrue(main.shown() is TimesFragment)
        assertTrue(WideScreen.railShown)
    }

    @Test @Config(qualifiers = "w700dp-h900dp")
    fun aRailTheUserHidStaysHiddenAfterTheQuran() {
        WideScreen.setRailTucked(app, true)
        val main = main()
        main.openTab(R.id.nav_quran)
        main.shown()
        main.findViewById<View>(R.id.navHandle).performClick()
        assertTrue(WideScreen.railShown)
        assertTrue(WideScreen.railTucked(main))
        main.openTab(R.id.nav_times)
        main.shown()
        assertFalse(WideScreen.railShown)
    }

    @Test fun theMonthChosenStays() {
        val main = main()
        main.push(MonthTableFragment())
        val thisMonth = texts(main.shown().requireView())
        main.shown().requireView().described(t("الشهر التالي"))!!.performClick()
        val next = texts(main.shown().requireView())
        assertNotEquals(thisMonth, next)
        main.madeAgain(rail = false)
        assertEquals(next, texts(main.shown().requireView()))
    }

    @Test fun theOccasionsFollowTheHijriDate() {
        val main = main()
        main.push(EventsFragment())
        val before = texts(main.shown().requireView())
        Hijri.setOffset(app, 1)
        main.refreshShown()
        assertNotEquals(before, texts(main.shown().requireView()))
    }
}
