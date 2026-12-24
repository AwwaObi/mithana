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

    /** Moved again within a day: the first move's copy comes along in the backup, and is not this phone's. */
    @Test fun aSecondMoveTakesTheDesignsOfTheSecondPhone() {
        place(10, 1)
        WidgetStyle.moveRestored(app, intArrayOf(10), intArrayOf(12))
        place(12, 3)
        app.noBackupFilesDir.listFiles().orEmpty().forEach { it.delete() }
        WidgetStyle.moveRestored(app, intArrayOf(12), intArrayOf(10))
        check(10, 3)
    }

    @Test fun theWorldClocksCitiesGoWithTheirWidget() {
        val city = City("طوكيو", 35.6762, 139.6503, "Asia/Tokyo")
        WidgetStyle(followSystem = false, worldCity2 = WidgetStyle.keptCity(city), showFast = false).save(app, 10)
        WidgetStyle.moveRestored(app, intArrayOf(10), intArrayOf(12))
        val moved = WidgetStyle.load(app, 12)
        assertFalse(moved.showFast)
        assertEquals("", moved.worldCity1)
        assertEquals("Asia/Tokyo", WidgetStyle.cityOf(moved.worldCity2)?.second?.id)
        assertEquals(null, WidgetStyle.cityOf(""))
        assertEquals(null, WidgetStyle.cityOf("1|2|nowhere|x"))
    }

    /** The fast's note went with the Hijri date before it had a switch. */
    @Test fun theFastsNoteStaysOffWhereTheHijriDateWasOff() {
        WidgetStyle(followSystem = false, showHijri = false).save(app, 10)
        app.getSharedPreferences("widgets", Context.MODE_PRIVATE).edit().remove("10.showFast").commit()
        assertFalse(WidgetStyle.load(app, 10).showFast)
    }

    @Test fun twoWidgetsOfOneEntryMaySwapIds() {
        place(10, 1)
        place(12, 2)
        WidgetStyle.moveRestored(app, intArrayOf(10, 12), intArrayOf(12, 10))
        check(12, 1)
        check(10, 2)
    }
}
