package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.DayOfWeek

/** «خط مئذنة الثاني»: the seven names, widening at the joins only, and the drag's fixed edge. */
class Midhana2Test {
    private val catalog = Midhana2.parse(File("src/main/assets/midhana-2.json").readText())

    private fun xs(day: Midhana2.Day, percent: Float): List<Float> {
        val extra = Midhana2.width(day, percent) - day.baseWidth
        return day.parts.flatMap { part ->
            part.commands.flatMap { (_, c) -> c.indices.filter { it % 2 == 0 }.map { Midhana2.stretchX(c[it], extra, part) } }
        }
    }

    @Test fun everyDayIsThere() {
        assertEquals(7, catalog.days.size)
        assertEquals(608f, catalog.height)
        for (d in DayOfWeek.values()) assertTrue(d.name, Midhana2.dayId(d) in catalog.days)
        assertEquals("السبت", catalog.days.getValue("saturday").label)
    }

    @Test fun widthGoesFrom100To165Only() {
        val day = catalog.days.getValue("saturday")
        assertEquals(day.baseWidth, Midhana2.width(day, 80f), 0.001f)
        assertEquals(day.baseWidth * 1.65f, Midhana2.width(day, 200f), 0.001f)
    }

    @Test fun theNameGrowsByItsExtraWidthAtEveryPreset() {
        for (day in catalog.days.values) {
            val start = xs(day, 100f)
            val leftMargin = start.min()
            val rightMargin = day.baseWidth - start.max()
            for (p in floatArrayOf(100f, 130f, 160f, 165f)) {
                val now = xs(day, p)
                val width = Midhana2.width(day, p)
                // The left end stays, the right end moves out by exactly the extra width.
                assertEquals("${day.id} $p left", leftMargin, now.min(), 0.5f)
                assertEquals("${day.id} $p right", width - rightMargin, now.max(), 0.5f)
            }
        }
    }

    @Test fun lettersKeepTheirSizeOnlyJoinsStretch() {
        for (day in catalog.days.values) {
            val extra = Midhana2.width(day, 165f) - day.baseWidth
            for (part in day.parts.filter { it.slope == 0f }) {
                val before = part.commands.flatMap { (_, c) -> c.indices.filter { it % 2 == 0 }.map { c[it] } }
                if (before.isEmpty()) continue
                val after = before.map { Midhana2.stretchX(it, extra, part) }
                // A letter part only moves: its own width is the same.
                assertEquals(day.id, before.max() - before.min(), after.max() - after.min(), 0.01f)
            }
            assertTrue("${day.id} has joins", day.parts.any { it.slope != 0f })
        }
    }

    @Test fun draggingOneEndKeepsTheOtherWhereItWas() {
        val basePx = 200f
        // Right end out by 50 px: left edge stays.
        val (p1, left1) = Midhana2.resize(basePx, 100f, 40f, 50f, rightEnd = true)
        assertEquals(125f, p1, 0.001f)
        assertEquals(40f, left1, 0.001f)
        // Left end out (to the left) by 50 px: the right edge (40 + 200) stays.
        val (p2, left2) = Midhana2.resize(basePx, 100f, 40f, -50f, rightEnd = false)
        assertEquals(125f, p2, 0.001f)
        assertEquals(240f, left2 + basePx * p2 / 100f, 0.001f)
        // Never past 165% or below 100%.
        assertEquals(165f, Midhana2.resize(basePx, 100f, 0f, 1000f, rightEnd = true).first, 0.001f)
        assertEquals(100f, Midhana2.resize(basePx, 130f, 0f, -1000f, rightEnd = true).first, 0.001f)
    }

    /** The package's ready-made pictures (assets/svg-100, -130, -160 and saturday-165): their widths. */
    private val readyWidths = mapOf(
        100 to mapOf("saturday" to 711, "sunday" to 617, "monday" to 733, "tuesday" to 620, "wednesday" to 719, "thursday" to 889, "friday" to 586),
        130 to mapOf("saturday" to 924, "sunday" to 802, "monday" to 953, "tuesday" to 806, "wednesday" to 935, "thursday" to 1156, "friday" to 762),
        160 to mapOf("saturday" to 1138, "sunday" to 987, "monday" to 1173, "tuesday" to 992, "wednesday" to 1150, "thursday" to 1422, "friday" to 938),
        165 to mapOf("saturday" to 1173),
    )

    @Test fun allSevenDaysMatchTheReadyMadeSizes() {
        for ((percent, days) in readyWidths) for ((id, width) in days) {
            assertEquals("$id $percent", width.toFloat(), Math.round(Midhana2.width(catalog.days.getValue(id), percent.toFloat())).toFloat(), 0.01f)
        }
    }

    @Test fun pathMatchesTheReadyMade130Picture() {
        // A point of Saturday's last mark in assets/svg-130/saturday.svg: «M736.74 218.67» (from
        // 523.74 in the JSON). The ready-made picture took the width rounded (924, not 924.3);
        // the app follows the JSON's continuous rule, so the two differ by under half a unit.
        val pts = xs(catalog.days.getValue("saturday"), 130f)
        assertTrue(pts.any { kotlin.math.abs(it - 736.74f) < 0.5f })
    }

    @Test fun inkGrainHasItsTile() {
        assertEquals(179, catalog.texture.width)
        assertEquals(157, catalog.texture.height)
        assertTrue(catalog.texture.flecks.isNotEmpty())
        assertTrue(catalog.texture.flecks.all { it.first in 0..255 })
    }
}
