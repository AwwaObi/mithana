package com.adhan.widget

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Choices as boxes in even columns: every box of a row is as wide as the next, its name in its
 * middle, and a long name takes two boxes' room or gets a little smaller instead of being cut
 * (the user, 2026-12-24). How many columns is worked out from the names ([arrange]).
 */
class ChoiceChips @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : ChipGroup(ctx, attrs) {
    private val d = resources.displayMetrics.density
    private val gap = (GAP_DP * d).toInt()
    private var cells: List<Cell> = emptyList()
    private var column = 0
    /** What each chip needed, and for which name and room. */
    private val known = java.util.WeakHashMap<Chip, Pair<List<Any>, Int>>()

    /** The most columns, however short the names. */
    var maxColumns = 6

    init { layoutDirection = L.direction }

    fun add(label: CharSequence, checked: Boolean = false, onPick: () -> Unit): Chip = make(this, label).also { chip ->
        chip.isChecked = checked
        chip.setOnClickListener { onPick() }
        addView(chip)
        if (checked && isSingleSelection) check(chip.id)
    }

    private fun shown() = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != View.GONE }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val room = width - paddingLeft - paddingRight
        val views = shown()
        val names = views.map { v ->
            if (v !is Chip) { v.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED); v.measuredWidth } else natural(v, room)
        }
        val columns = arrange(names, room, gap, maxColumns, (MAX_COLUMN_DP * d).toInt())
        column = columns.width
        cells = columns.cells
        val rows = IntArray((cells.maxOfOrNull { it.row } ?: -1) + 1)
        views.forEachIndexed { i, v ->
            val w = wide(cells[i].span)
            if (v is Chip) centre(v, w, names[i])
            v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            rows[cells[i].row] = max(rows[cells[i].row], v.measuredHeight)
        }
        setMeasuredDimension(width, resolveSize(rows.sum() + paddingTop + paddingBottom, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val views = shown()
        if (cells.size != views.size) return super.onLayout(changed, l, t, r, b)
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        var y = paddingTop
        views.indices.groupBy { cells[it].row }.toSortedMap().values.forEach { row ->
            row.forEach { i ->
                val v = views[i]
                val x = cells[i].column * (column + gap)
                val left = if (rtl) r - l - paddingRight - x - v.measuredWidth else paddingLeft + x
                v.layout(left, y, left + v.measuredWidth, y + v.measuredHeight)
            }
            y += row.maxOf { views[it].measuredHeight }
        }
    }

    private fun wide(span: Int) = column * span + gap * (span - 1)

    /** [chip]'s width with its name whole and the usual room at its sides; its letters shrink if even a full row is too narrow. */
    private fun natural(chip: Chip, room: Int): Int {
        val now = listOf(chip.text.toString(), room, chip.isChipIconVisible)
        known[chip]?.let { (at, width) -> if (at == now) return width }
        fun letters(sp: Float) = chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, AppFonts.ownSize(chip, sp))
        letters(TEXT_SP)
        // Measured here: the chip's own sum lags behind a change of its letters' size.
        val icon = if (chip.isChipIconVisible) chip.chipIconSize + chip.iconStartPadding + chip.iconEndPadding else 0f
        fun need() = ceil(android.text.TextPaint(chip.paint).apply { textSize = chip.textSize }.measureText(chip.text.toString()) +
            icon + chip.textStartPadding + chip.textEndPadding).toInt() + 1 + 2 * (SIDE_DP * d).toInt()
        var size = TEXT_SP
        while (need() > room && size > MIN_TEXT_SP) {
            size -= 0.5f
            letters(size)
        }
        return need().also { known[chip] = now to it }
    }

    /** A chip draws its name from its start: equal room on both sides puts it in the middle. */
    private fun centre(chip: Chip, width: Int, natural: Int) {
        val side = SIDE_DP * d + (width - natural).coerceAtLeast(0) / 2f
        if (chip.chipStartPadding != side) chip.chipStartPadding = side
        if (chip.chipEndPadding != side) chip.chipEndPadding = side
    }

    class Cell(val row: Int, val column: Int, val span: Int)
    class Columns(val width: Int, val cells: List<Cell>)

    companion object {
        private const val GAP_DP = 8
        private const val SIDE_DP = 10
        private const val TEXT_SP = 14f
        private const val MIN_TEXT_SP = 11f
        /** Boxes don't stretch wider than this on a wide page. */
        private const val MAX_COLUMN_DP = 200

        /** One choice's box, in the app's look; it goes in a [ChoiceChips]. */
        fun make(parent: ChipGroup, label: CharSequence): Chip =
            (LayoutInflater.from(parent.context).inflate(R.layout.item_choice_chip, parent, false) as Chip).apply {
                id = View.generateViewId()
                text = label
            }

        /**
         * The columns for boxes that need [names] px each, in [room] px (pure, tested): the fewest
         * rows, then the fewest empty places, then no box over two columns if it can be helped.
         */
        fun arrange(names: List<Int>, room: Int, gap: Int, maxColumns: Int, maxWidth: Int): Columns {
            if (names.isEmpty() || room <= 0) return Columns(room.coerceAtLeast(0), names.map { Cell(0, 0, 1) })
            var best: Columns? = null
            var bestCost = Int.MAX_VALUE
            for (n in 1..min(maxColumns, names.size)) {
                val w = min((room - gap * (n - 1)) / n, if (n == 1) 2 * maxWidth else maxWidth)
                if (w <= 0) break
                var row = 0
                var at = 0
                var holes = 0
                val cells = names.map { need ->
                    val span = ((need + gap + w + gap - 1) / (w + gap)).coerceIn(1, n)
                    if (at + span > n) { holes += n - at; row++; at = 0 }
                    Cell(row, at, span).also { at += span }
                }
                holes += n - at
                if (cells.indices.any { names[it] > w * cells[it].span + gap * (cells[it].span - 1) }) continue
                val cost = (row + 1) * 100 + holes * 10 + cells.sumOf { (it.span - 1) * 12 }
                if (cost < bestCost) { bestCost = cost; best = Columns(w, cells) }
            }
            return best ?: Columns(room, names.indices.map { Cell(it, 0, 1) })
        }
    }
}
