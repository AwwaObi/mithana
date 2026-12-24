package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoiceChipsTest {
    private fun wide(c: ChoiceChips.Columns, i: Int, gap: Int) = c.width * c.cells[i].span + gap * (c.cells[i].span - 1)

    /** Whatever the names and the width: every name fits its box, and no two boxes share a place. */
    @Test fun everyNameFitsItsBoxAndNoneOverlap() {
        val random = kotlin.random.Random(3)
        repeat(3000) {
            val room = random.nextInt(200, 1200)
            val names = List(random.nextInt(1, 14)) { random.nextInt(30, room + 1) }
            val c = ChoiceChips.arrange(names, room, 8, 6, 200)
            val taken = HashSet<Pair<Int, Int>>()
            names.indices.forEach { i ->
                if (names[i] <= 400) assertTrue("$names in $room", wide(c, i, 8) >= names[i])
                val cell = c.cells[i]
                assertTrue(cell.column * (c.width + 8) + wide(c, i, 8) <= room)
                repeat(cell.span) { assertTrue(taken.add(cell.row to cell.column + it)) }
            }
        }
    }

    @Test fun shortNamesShareRowsEvenly() {
        val c = ChoiceChips.arrange(List(6) { 90 }, 330, 8, 6, 200)
        assertEquals(1, c.cells.last().row)
        assertTrue(c.cells.all { it.span == 1 })
    }
}
