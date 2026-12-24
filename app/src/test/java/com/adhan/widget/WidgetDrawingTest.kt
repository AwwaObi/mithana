package com.adhan.widget

import android.app.Application
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What a design draws, also when a home screen applies it onto the last drawing's views: nothing of the last may stay. */
@RunWith(RobolectricTestRunner::class)
class WidgetDrawingTest {
    private lateinit var app: Application

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
    }

    private fun drawn(style: WidgetStyle, w: Int, h: Int) =
        WidgetRenderer.build(app, style, w, h, File(app.filesDir, "none"), forHomeScreen = false, margin = true)

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    /** [then] applied over [first] looks as it does on views of its own; returns those of [first] and of [then]. */
    private fun reused(first: Triple<WidgetStyle, Int, Int>, then: Triple<WidgetStyle, Int, Int>): Pair<View, View> {
        val before = drawn(first.first, first.second, first.third)
        val after = drawn(then.first, then.second, then.third)
        assertEquals("the same layout, or its views are not reused", before.layoutId, after.layoutId)
        val untouched = before.apply(app, FrameLayout(app))
        val kept = before.apply(app, FrameLayout(app))
        after.reapply(app, kept)
        val fresh = after.apply(app, FrameLayout(app))
        all(fresh).zip(all(kept)).forEach { (a, b) ->
            val name = if (a.id == View.NO_ID) a.javaClass.simpleName else app.resources.getResourceEntryName(a.id)
            assertEquals("$name visibility", a.visibility, b.visibility)
            assertEquals("$name top padding", a.paddingTop, b.paddingTop)
            if (a is TextView && a.id != R.id.dhikr) assertEquals("$name size", a.textSize, (b as TextView).textSize, 0.01f)
        }
        return untouched to fresh
    }

    private val stats = WidgetStyle(followSystem = false, layout = WidgetStyle.LAYOUT_WEEK_STATS)

    @Test fun theClearMarginGoesWithTheBackground() {
        val (before, after) = reused(
            Triple(stats.copy(cut = true, borderDp = 2, opacity = 100), 180, 180),
            Triple(stats.copy(cut = true, borderDp = 0, opacity = 0, ornament = WidgetStyle.ORNAMENT_NONE), 180, 180),
        )
        assertNotEquals(0, before.paddingTop)
        assertEquals(0, after.paddingTop)
    }

    @Test fun textReturnsToItsSizeOnASmallerWidget() {
        val (before, after) = reused(Triple(stats, 330, 330), Triple(stats, 170, 170))
        fun size(v: View) = v.findViewById<TextView>(R.id.stats_count).textSize
        assertNotEquals(size(before), size(after), 0.01f)
    }

    @Test fun allThePrayersComeBackAfterTheSunDesign() {
        val sun = WidgetStyle(followSystem = false, layout = WidgetStyle.LAYOUT_SUN, showDhikr = false)
        val (before, after) = reused(Triple(sun, 330, 150), Triple(sun.copy(layout = WidgetStyle.LAYOUT_AUTO), 330, 150))
        assertEquals(View.GONE, before.findViewById<View>(R.id.p0_cell).visibility)
        assertEquals(View.VISIBLE, after.findViewById<View>(R.id.p0_cell).visibility)
    }

    @Test fun whatASmallWidgetHidComesBack() {
        for (layout in listOf(WidgetStyle.LAYOUT_FRIDAY, WidgetStyle.LAYOUT_TRAVEL, WidgetStyle.LAYOUT_MOSQUE)) {
            val style = WidgetStyle(followSystem = false, layout = layout, textScale = 160)
            reused(Triple(style, 290, 125), Triple(style.copy(textScale = 100), 400, 260))
        }
    }

    @Test fun theQuranKeepsItsFont() {
        for ((layout, id) in listOf(WidgetStyle.LAYOUT_AYAH to R.id.ayah_text, WidgetStyle.LAYOUT_PARENTS to R.id.parents_body)) {
            val style = WidgetStyle(followSystem = false, layout = layout, fontKey = "tajawal")
            val root = drawn(style, 330, 170).apply(app, FrameLayout(app))
            val text = root.findViewById<TextView>(id)
            val own = text.typeface
            WidgetRenderer.applyMithanaFont(app, root, style)
            assertSame(own, text.typeface)
        }
    }

    @Test fun theGeneralSizeReachesTheLongText() {
        for ((layout, id) in listOf(
            WidgetStyle.LAYOUT_AYAH to R.id.ayah_text, WidgetStyle.LAYOUT_PARENTS to R.id.parents_body,
            WidgetStyle.LAYOUT_SEASON to R.id.season_body, WidgetStyle.LAYOUT_DAILY_SUNNAH to R.id.daily_text,
        )) {
            fun text(scale: Int): TextView {
                val style = WidgetStyle(followSystem = false, layout = layout, textScale = scale)
                return WidgetText.layOut(app, drawn(style, 400, 400), 400, 400, style).findViewById(id)
            }
            val normal = text(100)
            assertTrue("smaller", text(70).textSize < normal.textSize)
            assertTrue("larger", text(160).autoSizeMaxTextSize > normal.autoSizeMaxTextSize)
            assertTrue("never smaller when enlarged", text(160).textSize >= normal.textSize)
        }
    }

    @Test fun aSmallerDhikrIsLaidOut() {
        // Without its layout the ornament isn't cleared behind its words.
        fun dhikr(size: Int): TextView {
            val style = WidgetStyle(followSystem = false, layout = WidgetStyle.LAYOUT_M_DHIKR, sizeDhikr = size)
            val views = drawn(style, 340, 200).apply { setTextViewText(R.id.dhikr, "سبحان الله وبحمده") }
            return WidgetText.layOut(app, views, 340, 200, style).findViewById(R.id.dhikr)
        }
        val (full, small) = dhikr(100) to dhikr(60)
        assertTrue("shown", small.height > 0 && small.text.isNotEmpty())
        assertNotNull(small.layout)
        assertTrue("smaller", small.textSize < full.textSize)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun android7TakesItsFontsFromTheApp() {
        for ((layout, id) in listOf(WidgetStyle.LAYOUT_AUTO to R.id.next_label, WidgetStyle.LAYOUT_AYAH to R.id.ayah_text, WidgetStyle.LAYOUT_PARENTS to R.id.parents_body)) {
            val style = WidgetStyle(followSystem = false, layout = layout, fontKey = "cairo")
            val root = drawn(style, 330, 170).apply(app, FrameLayout(app))
            val text = root.findViewById<TextView>(id)
            text.typeface = Typeface.DEFAULT  // as Android 7 leaves it
            WidgetRenderer.applyMithanaFont(app, root, style, sdk = 26)
            assertSame("the layout's own from Android 8", Typeface.DEFAULT, text.typeface)
            WidgetRenderer.applyMithanaFont(app, root, style, sdk = 25)
            assertNotSame(Typeface.DEFAULT, text.typeface)
        }
    }

    @Test fun theLastTenOfRamadanGoByTheNight() {
        val zone = java.time.ZoneId.of("Asia/Riyadh")
        fun ramadan(day: Int) = java.time.LocalDate.from(java.time.chrono.HijrahDate.of(1448, 9, day))
        fun shown(day: java.time.LocalDate, hour: Int): Boolean {
            fun at(h: Int) = day.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
            return WidgetRenderer.inLastTen(at(hour), at(18), day, zone)
        }
        assertEquals(false, shown(ramadan(20), 17))
        assertEquals(true, shown(ramadan(20), 19))
        assertEquals(true, shown(ramadan(21), 2))
        assertEquals(true, shown(ramadan(28), 19))
        val last = java.time.LocalDate.from(java.time.chrono.HijrahDate.of(1448, 10, 1)).minusDays(1)
        assertEquals(true, shown(last, 17))
        assertEquals("the eve of Eid", false, shown(last, 19))
    }

    @Test fun theCountdownInTheStarIsNotInTheStarsColour() {
        for (layout in listOf(WidgetStyle.LAYOUT_M_SEAL, WidgetStyle.LAYOUT_M_DHIKR)) {
            val style = WidgetStyle(followSystem = false, layout = layout)
            val root = drawn(style, 340, 150).apply(app, FrameLayout(app))
            fun colour(id: Int) = root.findViewById<TextView>(id).currentTextColor
            assertEquals(colour(R.id.next_time), colour(R.id.next_countdown))
            assertNotEquals(style.accentColor, colour(R.id.next_countdown))
        }
    }
}
