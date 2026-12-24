package com.adhan.widget

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PageScrubberTest {
    /** The reader counts no page as read while the bar is dragged, only the one it is let go on. */
    @Test fun pagesPassedAreGivenWhileDraggingAndTheEndAfterIt() {
        val bar = PageScrubber(RuntimeEnvironment.getApplication())
        bar.setPageCount(604)
        bar.layout(0, 0, 300, 1000)
        val passed = ArrayList<Boolean>()
        val released = ArrayList<Boolean>()
        bar.onPage = { passed += bar.dragging }
        bar.onRelease = { released += bar.dragging }
        fun touch(action: Int, y: Float) {
            val e = MotionEvent.obtain(0L, 0L, action, 5f, y, 0)
            bar.onTouchEvent(e)
            e.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, 300f)
        for (y in 310..400 step 10) touch(MotionEvent.ACTION_MOVE, y.toFloat())
        assertTrue(passed.size > 1 && passed.all { it })
        assertTrue("nothing let go yet", released.isEmpty())
        touch(MotionEvent.ACTION_UP, 400f)
        assertEquals(listOf(false), released)
    }
}
