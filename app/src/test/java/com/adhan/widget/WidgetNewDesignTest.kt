package com.adhan.widget

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The gallery shows a design as the widget added from it will look. */
@RunWith(RobolectricTestRunner::class)
class WidgetNewDesignTest {
    private lateinit var app: Application

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
    }

    private fun saveLast(layout: Int, weather: Boolean) =
        WidgetStyle(color1 = 7, opacity = 0, followSystem = false, layout = layout, showWeather = weather, dhikrCount = 5)
            .save(app, 10)

    @Test fun theGalleryAndThePlacedWidgetAreTheSame() {
        saveLast(WidgetStyle.LAYOUT_AUTO, weather = true)
        val shown = WidgetStyle.forNew(app, WidgetStyle.LAYOUT_AYAH)
        assertEquals(WidgetStyle.load(app, 11).startAs(WidgetStyle.LAYOUT_AYAH), shown)
        assertEquals(7, shown.color1)
        assertEquals(WidgetStyle.LAYOUT_AYAH, shown.layout)
        assertEquals(0, shown.dhikrCount)
    }

    @Test fun showingADesignWritesNothing() {
        saveLast(WidgetStyle.LAYOUT_AUTO, weather = true)
        val p = app.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        val before = HashMap(p.all)
        WidgetStyle.forNew(app, WidgetStyle.LAYOUT_AYAH)
        assertEquals(before, HashMap(p.all))
    }

    @Test fun theTemperatureIsForTodaysTimesUnlessTurnedOffThere() {
        assertTrue(WidgetStyle.forNew(app, WidgetStyle.LAYOUT_AUTO).showWeather)
        assertFalse(WidgetStyle.forNew(app, WidgetStyle.LAYOUT_AYAH).showWeather)
        saveLast(WidgetStyle.LAYOUT_AYAH, weather = false)
        assertTrue(WidgetStyle.forNew(app, WidgetStyle.LAYOUT_AUTO).showWeather)
        saveLast(WidgetStyle.LAYOUT_AUTO, weather = false)
        assertFalse(WidgetStyle.forNew(app, WidgetStyle.LAYOUT_AUTO).showWeather)
    }
}
