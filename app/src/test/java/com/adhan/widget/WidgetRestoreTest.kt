package com.adhan.widget

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The widgets' designs after a move to a new phone, where Android gives every widget a new id. */
@RunWith(RobolectricTestRunner::class)
class WidgetRestoreTest {
    private lateinit var app: Application

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
    }

    private fun place(id: Int, color: Int) {
        WidgetStyle(color1 = color, followSystem = false).save(app, id)
        WidgetStyle.imageFile(app, id).writeText("picture $color")
    }

    private fun check(id: Int, color: Int) {
        assertEquals(color, WidgetStyle.load(app, id).color1)
        assertEquals("picture $color", WidgetStyle.imageFile(app, id).readText())
    }

    /** One call per picker entry: the first one's new id is the old id of a widget in the second. */
    @Test fun anIdUsedTwiceKeepsBothDesigns() {
        place(10, 1)
        place(12, 2)
        WidgetStyle.moveRestored(app, intArrayOf(10), intArrayOf(12))
        WidgetStyle.moveRestored(app, intArrayOf(12), intArrayOf(14))
        check(12, 1)
        check(14, 2)
        val keys = app.getSharedPreferences("widgets", Context.MODE_PRIVATE).all.keys
        assertFalse(keys.any { it.startsWith("10.") })
        assertFalse(WidgetStyle.imageFile(app, 10).exists())
    }

    @Test fun twoWidgetsOfOneEntryMaySwapIds() {
        place(10, 1)
        place(12, 2)
        WidgetStyle.moveRestored(app, intArrayOf(10, 12), intArrayOf(12, 10))
        check(12, 1)
        check(10, 2)
    }
}
