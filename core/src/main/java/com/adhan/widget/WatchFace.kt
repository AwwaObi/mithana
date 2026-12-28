package com.adhan.widget

import java.time.DayOfWeek
import java.time.LocalDate

/** What the watch counts down to, and when it moves on (pure, unit-tested like [WatchPlan]). */
object WatchFace {
    /**
     * A wait of [from] until [at]: for the adhan of [prayer] on [date], or, with [iqama], for the
     * iqama after it.
     */
    data class Span(val from: Long, val at: Long, val prayer: Int, val date: LocalDate, val iqama: Boolean) {
        /** How much of it has gone at [now], 0 to 1. */
        fun gone(now: Long): Float = if (at <= from) 1f else ((now - from).toDouble() / (at - from)).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * The waits of [days] still going on at [now], one after the other. [iqamaMinutes] adds the one
     * from each adhan to its iqama; none on Friday's Dhuhr (the prayer follows the khutbah), nor
     * where the next adhan comes first.
     */
    fun spans(days: List<Pair<LocalDate, LongArray>>, now: Long, iqamaMinutes: ((Int) -> Int)? = null): List<Span> {
        val prayers = WatchPlan.coming(days, Long.MIN_VALUE)
        return prayers.zipWithNext().flatMap { (a, b) ->
            val jumuah = a.first == PrayerCalculator.DHUHR && a.third.dayOfWeek == DayOfWeek.FRIDAY
            val iqama = iqamaMinutes?.takeIf { !jumuah }?.let { a.second + it(a.first) * 60_000L }?.takeIf { it > a.second && it < b.second }
            listOfNotNull(
                iqama?.let { Span(a.second, it, a.first, a.third, iqama = true) },
                Span(iqama ?: a.second, b.second, b.first, b.third, iqama = false),
            )
        }.filter { it.at > now }
    }

    /** The start of the night's last third, from [maghrib] to [nextFajr]. */
    fun lastThird(maghrib: Long, nextFajr: Long): Long = nextFajr - (nextFajr - maghrib) / 3
}
