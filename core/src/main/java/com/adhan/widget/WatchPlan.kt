package com.adhan.widget

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Which alerts the watch gives when, from the times alone (no Android calls, so it is unit-tested).
 * The same moments as the phone's own alerts, which are kept off the watch while it gives them.
 */
object WatchPlan {
    enum class Type { ADHAN, REMINDER, IQAMA, NUDGE }

    // The reminders besides the prayers that the watch knows, numbered as in the phone's Nudges.
    const val MORNING = 1
    const val EVENING = 2
    const val KAHF = 3
    const val FRIDAY_HOUR = 4
    const val DUHA = 5
    const val WITR = 6
    const val LAST_THIRD = 7
    val NUDGES = listOf(MORNING, EVENING, DUHA, WITR, LAST_THIRD, KAHF, FRIDAY_HOUR)

    /** Minutes after Fajr (morning), Asr (evening), sunrise (Duha) or Isha (Witr) until chosen otherwise. */
    fun defaultMinutes(nudge: Int) = when (nudge) {
        DUHA -> 60
        WITR -> 90
        else -> 20
    }

    /** [id]: the prayer, or the nudge for [Type.NUDGE]. [prayerAt]: that prayer's adhan (the nudge's own time). */
    data class Event(val at: Long, val type: Type, val id: Int, val prayerAt: Long, val date: LocalDate) {
        val key get() = "$type|$id|$at"
    }

    /** What is on. [reminder]: minutes before prayer i, 0 = none. */
    class Choices(
        val adhan: (Int) -> Boolean,
        val reminder: (Int) -> Int = { 0 },
        val iqama: (Int) -> Boolean = { false },
        val iqamaMinutes: (Int) -> Int = { 0 },
        val nudge: (Int) -> Boolean = { false },
        val nudgeMinutes: (Int) -> Int = ::defaultMinutes,
    )

    private const val MIN = 60_000L

    /** [days]: following days with each one's six times. */
    fun events(days: List<Pair<LocalDate, LongArray>>, c: Choices): List<Event> = days.flatMapIndexed { d, (date, t) ->
        val nextFajr = days.getOrNull(d + 1)?.second?.get(PrayerCalculator.FAJR) ?: (t[PrayerCalculator.FAJR] + 24 * 60 * MIN)
        buildList {
            for (i in t.indices) {
                if (c.adhan(i)) add(Event(t[i], Type.ADHAN, i, t[i], date))
                if (i == PrayerCalculator.SUNRISE) continue
                val before = c.reminder(i)
                if (before > 0) add(Event(t[i] - before * MIN, Type.REMINDER, i, t[i], date))
                // Friday's Dhuhr has no iqama of its own: the prayer follows the khutbah.
                val jumuah = i == PrayerCalculator.DHUHR && date.dayOfWeek == DayOfWeek.FRIDAY
                if (c.iqama(i) && !jumuah) add(Event(t[i] + c.iqamaMinutes(i) * MIN, Type.IQAMA, i, t[i], date))
            }
            for (k in NUDGES) if (c.nudge(k)) {
                val at = nudgeAt(k, date, t, nextFajr, c.nudgeMinutes(k)) ?: continue
                add(Event(at, Type.NUDGE, k, at, date))
            }
        }
    }.sortedBy { it.at }

    private fun nudgeAt(kind: Int, date: LocalDate, t: LongArray, nextFajr: Long, minutes: Int): Long? {
        val after = minutes * MIN
        val friday = date.dayOfWeek == DayOfWeek.FRIDAY
        return when (kind) {
            MORNING -> minOf(t[PrayerCalculator.FAJR] + after, t[PrayerCalculator.SUNRISE] - 10 * MIN)
            EVENING -> minOf(t[PrayerCalculator.ASR] + after, t[PrayerCalculator.MAGHRIB] - 10 * MIN)
            DUHA -> minOf(t[PrayerCalculator.SUNRISE] + after, t[PrayerCalculator.DHUHR] - 20 * MIN)
            WITR -> minOf(t[PrayerCalculator.ISHA] + after, nextFajr - 30 * MIN)
            LAST_THIRD -> WatchFace.lastThird(t[PrayerCalculator.MAGHRIB], nextFajr)
            KAHF -> if (friday) t[PrayerCalculator.SUNRISE] + 60 * MIN else null
            FRIDAY_HOUR -> if (friday) t[PrayerCalculator.MAGHRIB] - 60 * MIN else null
            else -> null
        }
    }

    /** The prayers of [days] after [now], in order (sunrise isn't one). Of two in one minute, far north, the first alone. */
    fun coming(days: List<Pair<LocalDate, LongArray>>, now: Long): List<Triple<Int, Long, LocalDate>> = days.flatMap { (date, t) ->
        t.indices.filter { it != PrayerCalculator.SUNRISE }.map { Triple(it, t[it], date) }
    }.filter { it.second > now }.sortedBy { it.second }.distinctBy { it.second }

    /**
     * What an alarm set for [from] gives when it comes at [now], perhaps late: every event since,
     * not in [done], that still means something. One adhan at most (far north two can share a
     * minute): the latest, and of two at once the first. Adhans given up to [placeChangedAt] were for
     * another city: the same prayer's here is a new one.
     */
    fun due(events: List<Event>, from: Long, now: Long, done: Set<String>, placeChangedAt: Long = 0L): List<Event> {
        val open = events.filter { it.at in from..now && it.key !in done && !given(it, done, placeChangedAt) && fresh(it, now) }
        val adhan = open.filter { it.type == Type.ADHAN }.maxByOrNull { it.at }
        return open.filter { it.type != Type.ADHAN || it == adhan }
    }

    /**
     * An adhan already given whose time moved a little since (its minutes, the method): not once more,
     * as on the phone. With it goes its reminder (nothing would follow it), and an iqama already
     * given isn't given again.
     */
    private fun given(e: Event, done: Set<String>, placeChangedAt: Long): Boolean {
        val (like, moment) = when (e.type) {
            Type.ADHAN -> Type.ADHAN to e.at
            Type.REMINDER -> Type.ADHAN to e.prayerAt
            Type.IQAMA -> Type.IQAMA to e.at
            Type.NUDGE -> return false
        }
        return done.any { k ->
            val (type, id, time) = k.split('|').takeIf { it.size == 3 } ?: return@any false
            val at = time.toLongOrNull() ?: return@any false
            type == like.name && id == "${e.id}" && at > placeChangedAt && kotlin.math.abs(moment - at) <= 30 * MIN
        }
    }

    /**
     * [done] without alerts still ahead of [now]: the clock was set forward and then corrected, so what
     * was given under the false time still has to be given at its real one. The last 15 minutes
     * stay (a small correction right after an adhan must not repeat it), as on the phone.
     */
    fun withoutFuture(done: Set<String>, now: Long): Set<String> =
        done.filterTo(HashSet()) { (it.substringAfterLast('|').toLongOrNull() ?: 0L) <= now + 15 * MIN }

    private fun fresh(e: Event, now: Long) = when (e.type) {
        // Over half an hour late (watch off, clock changed) it would only confuse.
        Type.ADHAN -> now - e.at < 30 * MIN
        // Its prayer's time has come: nothing is left to remind of.
        Type.REMINDER -> now < e.prayerAt
        Type.IQAMA -> now - e.at < 10 * MIN
        Type.NUDGE -> now - e.at < 30 * MIN
    }
}
