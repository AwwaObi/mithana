package com.adhan.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek

/** «خط مِئذنة»: the hand-drawn day names widen at their joins, whatever the pen's touch on their edges. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HandKashidaTest {
    private fun picture(day: DayOfWeek): Pair<Int, Bitmap> {
        val id = NaqshFonts.handPicture(day)
        return id to BitmapFactory.decodeResource(RuntimeEnvironment.getApplication().resources, id)
    }

    private fun ink(b: Bitmap, x: Int): Int = (0 until b.height).count { (b.getPixel(x, it) ushr 24) > 110 }

    @Test
    fun widensToTheWidthAskedAtTheSameHeight() {
        for (day in DayOfWeek.values()) {
            val (id, bmp) = picture(day)
            for (factor in listOf(1.08f, 1.5f, 2.5f)) {
                val wide = HandKashida.stretch(bmp, factor, id)
                assertEquals("$day", bmp.width + (bmp.width * (factor - 1f)).toInt(), wide.width)
                assertEquals("$day", bmp.height, wide.height)
            }
        }
    }

    /** Only the joins grow: every column of the drawing is still there, and no gap opens in a join. */
    @Test
    fun lettersKeepTheirInkAndJoinsStayWhole() {
        for (day in DayOfWeek.values()) {
            val (id, bmp) = picture(day)
            val wide = HandKashida.stretch(bmp, 1.5f, id)
            val before = (0 until bmp.width).sumOf { ink(bmp, it) }
            val after = (0 until wide.width).sumOf { ink(wide, it) }
            assertTrue("$day lost ink", after > before)
            val gaps = { b: Bitmap -> (0 until b.width).count { ink(b, it) == 0 } }
            assertTrue("$day has a gap", gaps(wide) <= gaps(bmp))
        }
    }

    @Test
    fun aLongKashidaDipsLikeThePenAndAShortOneDoesNot() {
        val thick = 40f
        val (upper, lower) = HandKashida.dips(1200, thick, 0)
        assertTrue(upper.any { it > thick * 0.1f } && lower.any { it > thick * 0.1f })
        for (k in upper.indices) assertTrue("both edges at $k", upper[k] + lower[k] <= thick * 0.15f)
        assertEquals(0f, upper.first() + lower.first() + upper.last() + lower.last(), 0f)
        val short = HandKashida.dips(80, thick, 0)
        assertTrue(short.first.all { it == 0f } && short.second.all { it == 0f })
    }
}
