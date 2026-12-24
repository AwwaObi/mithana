package com.adhan.widget

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pages in columns on an open fold or a tablet, and the plain page on a phone. */
@RunWith(RobolectricTestRunner::class)
class ColumnsLayoutTest {
    private val ctx = org.robolectric.RuntimeEnvironment.getApplication()

    private fun card(h: Int) = object : FrameLayout(ctx) {
        override fun onMeasure(w: Int, hs: Int) = setMeasuredDimension(MeasureSpec.getSize(w), h)
    }

    private fun page(width: Int, build: ColumnsLayout.() -> Unit) = ColumnsLayout(ctx).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        build()
        val d = resources.displayMetrics.density
        measure(View.MeasureSpec.makeMeasureSpec((width * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    @Test @Config(qualifiers = "w400dp-h800dp")
    fun onAPhoneItIsOneColumn() {
        val p = page(400) { repeat(3) { addView(card(100)) } }
        assertEquals(listOf(0, 0, 0), (0..2).map { p.getChildAt(it).left })
        assertEquals(300, p.measuredHeight)
    }

    @Test @Config(qualifiers = "w840dp-h900dp")
    fun twoColumnsShareThePageAndNothingOverlaps() {
        val p = page(840) { repeat(4) { addView(card(100)) } }
        assertEquals(200, p.measuredHeight)
        assertEquals(2, (0..3).map { p.getChildAt(it).left }.distinct().size)
        val r = (0..3).map { i -> p.getChildAt(i).let { android.graphics.Rect(it.left, it.top, it.right, it.bottom) } }
        for (a in r.indices) for (b in 0 until a) assertTrue(!android.graphics.Rect.intersects(r[a], r[b]))
        assertTrue(r.all { it.left >= 0 && it.right <= p.width })
    }

    @Test @Config(qualifiers = "w840dp-h900dp")
    fun aHeadingStaysOverItsCard() {
        val heading = TextView(ctx).apply { text = "x" }
        val under = card(100)
        val p = page(840) { addView(card(100)); addView(heading); addView(under) }
        assertEquals(heading.left, under.left)
        assertEquals(heading.bottom, under.top)
        assertTrue(p.getChildAt(0).left != heading.left)
    }

    @Test @Config(qualifiers = "w840dp-h900dp")
    fun aFullWidthViewStartsTheColumnsLevelAgain() {
        val wide = ColumnsLayout.span(card(50))
        val p = page(840) { addView(card(100)); addView(card(300)); addView(wide); addView(card(40)); addView(card(40)) }
        assertEquals(p.width, wide.width)
        assertEquals(300, wide.top)
        assertEquals(listOf(350, 350), listOf(p.getChildAt(3).top, p.getChildAt(4).top))
    }
}
