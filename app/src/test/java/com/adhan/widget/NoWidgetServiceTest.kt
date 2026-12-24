package com.adhan.widget

import android.content.Context
import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** A device without home-screen widgets has no widget service: the app works, with no widget placed. */
@RunWith(RobolectricTestRunner::class)
class NoWidgetServiceTest {
    private val device = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getApplicationContext(): Context = this
        override fun getSystemService(name: String): Any? =
            if (name == Context.APPWIDGET_SERVICE) null else super.getSystemService(name)
    }

    @Test fun nothingIsPlacedAndNothingFails() {
        assertNull(PrayerWidgetProvider.manager(device))
        assertEquals(0, PrayerWidgetProvider.ids(device).size)
        assertEquals(0, KhatmaPageWidget.ids(device).size)
        assertFalse(PrayerWidgetProvider.anyShows(device) { _, _, _ -> true })
        assertFalse(HiddenWidgets.onScreen(device, 1))
        assertFalse(WidgetPin.supported(device))
        // What the app does as it starts.
        PrayerWidgetProvider.timesChanged(device, now = true)
    }

    @Test fun theServiceIsAskedForInOnePlace() {
        val callers = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> f.readLines().filter { "AppWidgetManager.getInstance(" in it }.map { f.name } }.toList()
        assertEquals(listOf("PrayerWidgetProvider.kt"), callers)
    }
}
