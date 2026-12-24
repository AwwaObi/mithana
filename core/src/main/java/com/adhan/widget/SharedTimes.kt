package com.adhan.widget

/**
 * The calculation method and the minutes of each time are one setting on the phone and the watch.
 * A change made on the watch counts there at once and goes to the phone with the moment it was
 * made ([Change.at]); the phone takes it, or keeps a later change of its own, and names that moment
 * back with its settings. Until then the watch keeps what was chosen on it.
 */
object SharedTimes {
    /** Kept by the Data Layer until the phone has seen it. */
    const val PATH = "/mithana/times"

    /** In the phone's settings: the last [Change.at] it has seen. A phone app too old to take changes doesn't send it. */
    const val SEEN = "times_at"

    /** [method]: a [CalcMethod]'s name, empty = automatic. [lat], [lng]: the city the [minutes] were set in. */
    class Change(val at: Long, val method: String, val minutes: List<Int>, val lat: Double, val lng: Double)

    /** The moment of a change made [now]: always after the last one the phone has [seen], whatever the clocks say. */
    fun stamp(now: Long, seen: Long) = maxOf(now, seen + 1)

    /** Of two changes made while apart the later one counts; a phone's from after [now] is a clock set back since. */
    fun watchWins(at: Long, phoneChanged: Long, now: Long) = phoneChanged > now || at >= phoneChanged

    /** The watch's change of [at] still waits for the phone, which has seen changes up to [seen]. */
    fun waiting(at: Long, seen: Long) = at > seen
}
