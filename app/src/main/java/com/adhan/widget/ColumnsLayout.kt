package com.adhan.widget

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A vertical page that becomes columns where it has the width for them (an open fold, a tablet),
 * so nothing is stretched from one edge to the other. On a phone it is a plain [LinearLayout].
 *
 * Its views are laid out in blocks: a card, or a heading with the card(s) after it. A view tagged
 * with [span] takes the full width, and the blocks after it start level again.
 */
class ColumnsLayout @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : LinearLayout(ctx, attrs) {
    /** The most columns the page takes, however wide. */
    var maxColumns = 2

    /**
     * How the blocks share the columns. False (settings): in order, the first column down, then
     * the next, and a plain [TextView] is the heading of what follows it. True (cards of one
     * kind): each to the shortest column, so they read across, and a plain [TextView] is a
     * heading over all the columns.
     */
    var grid = false

    private class Block(val views: List<View>) { var height = 0; var column = 0 }
    private class Section(val span: View?, val blocks: List<Block>)

    private var sections: List<Section> = emptyList()
    private var shown = 1
    private var columnWidth = 0

    /**
     * Where the blocks of each section were split (not [grid]), by the section's place and number
     * of blocks: kept while the page is refreshed or a group opens, so cards never jump across.
     */
    private val splits = HashMap<Pair<Int, Int>, List<Int>>()

    private val gutter = (WideScreen.GUTTER_DP * resources.displayMetrics.density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val room = width - paddingLeft - paddingRight
        shown = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) 1
        else WideScreen.columnsIn(context, room / resources.displayMetrics.density, maxColumns)
        if (shown == 1) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        columnWidth = (room - gutter * (shown - 1)) / shown
        sections = split()
        var height = paddingTop + paddingBottom
        sections.forEachIndexed { i, s ->
            s.span?.let { height += measure(it, room) }
            s.blocks.forEach { b -> b.height = b.views.sumOf { measure(it, columnWidth) } }
            place(i, s.blocks)
            height += columnHeights(s.blocks).max()
        }
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (shown == 1) return super.onLayout(changed, l, t, r, b)
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val room = r - l - paddingLeft - paddingRight
        var top = paddingTop
        for (s in sections) {
            s.span?.let { top += put(it, paddingLeft, top, room, rtl) }
            val y = IntArray(shown) { top }
            for (block in s.blocks) {
                val at = if (rtl) shown - 1 - block.column else block.column
                val x = paddingLeft + at * (columnWidth + gutter)
                for (v in block.views) y[block.column] += put(v, x, y[block.column], columnWidth, rtl)
            }
            top = y.max()
        }
    }

    /** The page as full-width views, each with the blocks under it. */
    private fun split(): List<Section> {
        val out = mutableListOf<Section>()
        var span: View? = null
        var blocks = mutableListOf<Block>()
        var open: MutableList<View>? = null
        fun closeBlock() { open?.let { blocks.add(Block(it)) }; open = null }
        fun closeSection() {
            closeBlock()
            if (span != null || blocks.isNotEmpty()) out += Section(span, blocks)
            span = null
            blocks = mutableListOf()
        }
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v.visibility == View.GONE) continue
            val heading = v.javaClass.let { TextView::class.java.isAssignableFrom(it) } && v !is android.widget.Button
            when {
                v.getTag(R.id.tag_column_span) == true || (grid && heading) -> { closeSection(); span = v }
                heading -> { closeBlock(); open = mutableListOf(v) }
                !grid && open != null -> open!!.add(v)
                else -> { closeBlock(); blocks.add(Block(listOf(v))) }
            }
        }
        closeSection()
        return out
    }

    private fun place(section: Int, blocks: List<Block>) {
        if (grid) {
            val heights = IntArray(shown)
            for (b in blocks) {
                // The first of the shortest; a few pixels between columns are not a difference.
                val least = heights.min() + gutter
                b.column = heights.indexOfFirst { it <= least }
                heights[b.column] += b.height
            }
            return
        }
        val kept = splits.getOrPut(section to blocks.size) { inOrder(blocks.map { it.height }, shown) }
        blocks.forEachIndexed { i, b -> b.column = kept[i].coerceAtMost(shown - 1) }
    }

    private fun columnHeights(blocks: List<Block>) = IntArray(shown).also { h -> blocks.forEach { h[it.column] += it.height } }

    /** Measures [v] across [room]; its height with its margins. */
    private fun measure(v: View, room: Int): Int {
        val lp = v.layoutParams as LayoutParams
        val w = (room - lp.leftMargin - lp.rightMargin).coerceAtLeast(0)
        v.measure(
            when (lp.width) {
                ViewGroup.LayoutParams.WRAP_CONTENT -> MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST)
                ViewGroup.LayoutParams.MATCH_PARENT -> MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
                else -> MeasureSpec.makeMeasureSpec(lp.width.coerceAtMost(w), MeasureSpec.EXACTLY)
            },
            if (lp.height >= 0) MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY)
            else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        return v.measuredHeight + lp.topMargin + lp.bottomMargin
    }

    /** Lays [v] out in the column at [x], [y]; the height it took. */
    private fun put(v: View, x: Int, y: Int, room: Int, rtl: Boolean): Int {
        val lp = v.layoutParams as LayoutParams
        val gravity = Gravity.getAbsoluteGravity(if (lp.gravity < 0) Gravity.START else lp.gravity, layoutDirection)
        val left = when (gravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.CENTER_HORIZONTAL -> x + (room - v.measuredWidth + lp.leftMargin - lp.rightMargin) / 2
            Gravity.RIGHT -> x + room - v.measuredWidth - lp.rightMargin
            Gravity.LEFT -> x + lp.leftMargin
            else -> if (rtl) x + room - v.measuredWidth - lp.rightMargin else x + lp.leftMargin
        }
        val top = y + lp.topMargin
        v.layout(left, top, left + v.measuredWidth, top + v.measuredHeight)
        return v.measuredHeight + lp.topMargin + lp.bottomMargin
    }

    companion object {
        /** [v] over all the columns. */
        fun <T : View> span(v: T): T = v.apply { setTag(R.id.tag_column_span, true) }

        /**
         * The column of each of [heights], kept in order, so that the tallest of [columns] is as
         * short as it can be.
         */
        fun inOrder(heights: List<Int>, columns: Int): List<Int> {
            fun fill(limit: Int): List<Int>? {
                var column = 0
                var used = 0
                return heights.map { h ->
                    if (used > 0 && used + h > limit) { column++; used = 0 }
                    used += h
                    column
                }.takeIf { column < columns }
            }
            var low = heights.maxOrNull() ?: return emptyList()
            var high = heights.sum()
            while (low < high) {
                val mid = (low + high) / 2
                if (fill(mid) != null) high = mid else low = mid + 1
            }
            return fill(low)!!
        }
    }
}

/** A screen that uses a wide screen's width itself; the others are held to [WideScreen.MAX_DP]. */
interface WidePage {
    /** The widest its content grows, in dp, before it is held to the middle. */
    val pageDp: Int
}
