package com.adhan.widget

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The assistant's page as it is shown. */
@RunWith(RobolectricTestRunner::class)
// Its own sandbox (any instrumented package makes one): the lists named once in the app's language would stay Arabic for the other tests.
@Config(qualifiers = "ar", instrumentedPackages = ["com.adhan.widget.arabic"])
class AssistantFragmentTest {
    private fun wait(until: () -> Boolean) {
        for (i in 0 until 100) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            if (until()) return
            Thread.sleep(50)
        }
        error("never shown")
    }

    private fun page(): Pair<MainActivity, LinearLayout> {
        GuideFragment.seen(RuntimeEnvironment.getApplication())
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        AskAssistant.show(main)
        wait { main.window.decorView.findText(t("أسئلة شائعة")) != null }
        return main to main.findViewById(R.id.groups)
    }

    private fun ask(main: MainActivity, q: String) {
        (main.findViewById<View>(R.id.groups).findFirst(EditText::class.java) as EditText).setText(q)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    private fun texts(v: View): List<String> = when (v) {
        is EditText -> emptyList()
        is TextView -> listOf(v.text.toString()).filter { it.isNotEmpty() && v.visibility == View.VISIBLE }
        is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    /** Only the refusal: no answer, no question to pick, no command, and no way to an AI outside. */
    @Test fun aQuestionOfReligionGetsNothingButTheRefusal() {
        val (main, groups) = page()
        val refusal = t("هذا سؤال شرعي لا يجيب عنه المساعد. اسأل عنه أهل العلم.")
        for (q in listOf("هل يجوز أصلي قبل الأذان", "حكم ترك صلاة الفجر", "كم ركعة الوتر", "صليت بدون وضوء", "is it haram to delay isha")) {
            ask(main, q)
            assertEquals(q, listOf(refusal), texts(groups).filter { it != t("اسأل عن التطبيق أو اكتب أمرًا") && it != main.supportFragmentManager.findFragmentById(R.id.content).let { f -> (f as AssistantFragment).screenTitle } })
        }
    }

    @Test fun anAnswerHasItsStepsAndWhereItIsDone() {
        val (main, groups) = page()
        ask(main, "كيف أغيّر أوقات الأذان")
        val shown = texts(groups)
        assertTrue("$shown", t("أرني المكان") in shown && shown.any { t("تعديل الأوقات") in it })
        assertTrue("$shown", t("المساعد يشرح التطبيق فقط، ولا يجيب عن الأسئلة الشرعية.") in shown)
        // Cleared: the common questions again.
        ask(main, "")
        assertTrue(t("أسئلة شائعة") in texts(groups))
    }
}
