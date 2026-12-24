package com.adhan.widget

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The problems in the user's photos of 2026-12-23, so that none comes back. */
class PhotographedProblemsTest {
    private val res = File("src/main/res").takeIf { it.exists() } ?: File("app/src/main/res")

    private fun layouts() = res.listFiles { f -> f.name.startsWith("layout") }!!.flatMap { it.listFiles()!!.toList() }

    /** "locale" is the process's own locale, English on some tablets while the app is in Arabic. */
    @Test fun noScreenTakesItsDirectionFromTheDevice() {
        val wrong = layouts().filter { "widget_preview" !in it.name && "layoutDirection=\"locale\"" in it.readText() }
        assertEquals("L.direct(window) sets the direction instead", emptyList<String>(), wrong.map { it.name })
    }

    /**
     * Text made clear over its own picture still drops its shadow: only the Haram widget, handed over
     * as one picture, may have one. Another design with a shadow needs the same ([WidgetOutline.Whole]).
     */
    @Test fun onlyTheHaramWidgetHasShadowedText() {
        val shadowed = layouts().filter { it.name.startsWith("widget_") && "android:shadowColor" in it.readText() }
        assertEquals(listOf("widget_mosque_haram.xml"), shadowed.map { it.name })
    }

    @Test fun naqshStandsOutOnlyWhereAPictureShows() {
        assertTrue(NaqshRenderer.onPicture(WidgetStyle(opacity = 0)))
        assertTrue(NaqshRenderer.onPicture(WidgetStyle(bgType = WidgetStyle.BG_IMAGE, opacity = 100)))
        assertTrue(!NaqshRenderer.onPicture(WidgetStyle(opacity = 92)))
    }
}
