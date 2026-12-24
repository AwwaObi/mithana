package com.adhan.widget

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog
import java.time.Instant
import java.time.ZoneOffset

/** What a widget, a notification or a start opens in the main screen, and what is kept when it is made again. */
@RunWith(RobolectricTestRunner::class)
class OpeningPagesTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        AppPrefs.setLocation(app, "الرياض", 24.7136, 46.6753, "Asia/Riyadh")
        GuideFragment.seen(app)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun start(state: Bundle? = null, intent: Intent? = null): ActivityController<MainActivity> {
        val c = Robolectric.buildActivity(MainActivity::class.java, intent)
        if (state == null) c.setup() else c.setup(state)
        idle()
        return c
    }

    private fun shown(c: ActivityController<MainActivity>): Fragment {
        idle()
        return c.get().supportFragmentManager.findFragmentById(R.id.content)!!
    }

    private fun ask(c: ActivityController<MainActivity>, tab: String?) {
        c.newIntent(Intent(app, MainActivity::class.java).apply { if (tab != null) putExtra(MainActivity.EXTRA_TAB, tab) })
    }

    /** Made again from its saved state with the intent it had last, as after a rotation. */
    private fun again(c: ActivityController<MainActivity>): ActivityController<MainActivity> {
        val state = Bundle()
        val intent = c.get().intent
        c.pause().saveInstanceState(state).stop().destroy()
        return start(state, intent)
    }

    @Test fun aTapWhileTheAppIsOpenReachesTheSameScreen() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, info.launchMode)
    }

    @Test fun thePageAskedForOpensOnceAndNotAgainAfterRotation() {
        var c = start()
        repeat(2) { ask(c, MainActivity.TAB_SUNAN) }
        assertTrue(shown(c) is DailySunanFragment)
        assertEquals(1, c.get().supportFragmentManager.backStackEntryCount)

        c.get().supportFragmentManager.popBackStackImmediate()
        c = again(c)
        assertTrue(shown(c) is TimesFragment)
    }

    @Test fun noPageAskedForLeavesTheOpenScreenAndHomeGoesHome() {
        val c = start()
        c.get().push(DailySunanFragment())
        ask(c, null)
        assertTrue(shown(c) is DailySunanFragment)
        ask(c, MainActivity.TAB_HOME)
        assertTrue(shown(c) is TimesFragment)
        assertEquals(0, c.get().supportFragmentManager.backStackEntryCount)
    }

    @Test fun aScreenUnderAnotherKeepsItsStateThroughTwoRotations() {
        var c = start()
        c.get().openHadith()
        (shown(c).requireView().findFirst(EditText::class.java) as EditText).setText("الصلاة")
        c.get().push(DailySunanFragment())
        idle()
        repeat(2) { c = again(c) }
        c.get().supportFragmentManager.popBackStackImmediate()
        val back = shown(c)
        assertTrue(back is HadithFragment)
        assertEquals("الصلاة", (back.requireView().findFirst(EditText::class.java) as EditText).text.toString())
    }

    /** Moves the place along the equator until a prayer (Dhuhr) was some minutes ago. */
    private fun justAfterAPrayer() {
        val target = System.currentTimeMillis() - 20 * 60_000L
        val day = Instant.now().atZone(ZoneOffset.UTC).toLocalDate()
        var lng = 0.0
        repeat(6) {
            AppPrefs.setLocation(app, "T", 0.0, lng, "UTC")
            val dhuhr = PrayerRepo.timesFor(app, day)[PrayerCalculator.DHUHR]
            lng = (lng + (dhuhr - target) / 3_600_000.0 * 15).coerceIn(-179.9, 179.9)
        }
    }

    private fun section(c: ActivityController<MainActivity>) =
        shown(c).requireView().findViewWithTag<TextView>(AdhkarFragment.SECTIONS_TAG).text.toString()

    @Test fun theMorningAndEveningRemindersOpenTheirOwnSection() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        justAfterAPrayer()
        val shortcut = Intent(Intent.ACTION_VIEW).setClass(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_ADHKAR)
        assertEquals("the shortcut goes by the time", t("أذكار بعد الصلاة"), section(start(intent = shortcut)))

        val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
        val asked = t(AdhkarFragment.DAY_TITLE)
        for (kind in listOf(Nudges.MORNING, Nudges.EVENING)) {
            Nudges.post(app, kind)
            val reminder = shadowOf(manager.getNotification(1100 + kind).contentIntent).savedIntent
            // Shown by the version before, which named no section.
            for (tapped in listOf(reminder, Intent(reminder).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_ADHKAR))) {
                val c = start()
                ask(c, MainActivity.TAB_WAKE)
                assertEquals(t(AdhkarFragment.WAKE_TITLE), section(c))
                c.newIntent(Intent(tapped))
                assertEquals("page already open", asked, section(c))
                assertEquals("app closed", asked, section(start(intent = Intent(tapped))))
            }
        }
    }

    @Test fun aPageAskedForClosesTheDialogLeftOpen() {
        val c = start()
        val dialog = MaterialAlertDialogBuilder(c.get()).setTitle("T").show()
        ask(c, null)
        idle()
        assertTrue("nothing asked for", dialog.isShowing)
        ask(c, MainActivity.TAB_SUNAN)
        assertTrue(shown(c) is DailySunanFragment)
        assertFalse(dialog.isShowing)
    }

    @Test fun afterAnUpdateTheTourWaitsForWhatsNewAndAsksNothingAgain() {
        app.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().putInt("seen_version", 1).commit()
        app.getSharedPreferences("guide", Context.MODE_PRIVATE).edit().putInt("seen_version", 1).putBoolean("on_updates", true).commit()
        start()
        assertFalse("under the dialog", CoachTour.isRunning())
        ShadowDialog.getLatestDialog().dismiss()
        idle()
        assertTrue(CoachTour.isRunning())
        assertFalse(GuideFragment.offerDue(app))
        CoachTour.end()
        assertFalse(CoachTour.isRunning())
    }

    @Test fun theMushafsPauseMarksDoNotStandInTheWayOfASearch() {
        // «الْقَيُّومُ ۚ لَا»
        val text = "\u0627\u0644\u0652\u0642\u064E\u064A\u0651\u064F\u0648\u0645\u064F \u06DA \u0644\u064E\u0627"
        assertEquals("القيوم لا", HadithFragment.stripMarks(text))
    }
}
