package com.adhan.widget

import java.time.LocalDate

/**
 * Which alerts happen when, from the prayer times alone (no Android calls, so it is unit-tested).
 * A reminder fires at the prayer's own adhan time minus the chosen minutes.
 */
object AlertPlan {
    fun reminderAt(prayerAt: Long, minutes: Int): Long = prayerAt - minutes * 60_000L

    /** [minutes] after the adhan alert was actually delivered, even if that alert was late. */
    fun duaAt(adhanDeliveredAt: Long, minutes: Int = 1): Long = adhanDeliveredAt + minutes * 60_000L

    /** «As soon as the adhan ends» with no sound playing: a few seconds after the notification. */
    const val DUA_SOON_MS = 15_000L

    /**
     * With the adhan playing, the dua comes when it ends; this is the latest, should the end be
     * missed: after the longest an adhan can play ([AdhanService]: 10 minutes), so a long recording
     * still playing never gets the dua in the middle.
     */
    const val DUA_LATEST_MS = 11 * 60_000L

    /**
     * [days]: each day's six times. [adhan]: whether prayer i alerts at its time; [iqama]: iqama
     * alerts for those prayers; [reminderMinutes]: minutes before prayer i, 0 = no reminder.
     * [silence]: quiet the phone for prayer i from its adhan until [silenceAfter] minutes after
     * its iqama (Friday's Dhuhr, which has none: [fridayMinutes] after the adhan).
     * Sunrise never gets a reminder or silence. Identical events are listed once.
     */
    fun events(
        days: List<Pair<LocalDate, LongArray>>,
        adhan: (Int) -> Boolean,
        iqama: Boolean,
        reminderMinutes: (Int) -> Int,
        iqamaMinutes: IntArray = PrayerRepo.DEFAULT_IQAMA_MINUTES,
        silence: (Int) -> Boolean = { false },
        silenceAfter: Int = 10,
        fridayMinutes: Int = 60,
    ): List<AlertScheduler.Event> = days.flatMap { (date, times) ->
        times.indices.flatMap { i ->
            buildList {
                if (adhan(i)) {
                    add(AlertScheduler.Event(times[i], i, times[i], reminder = false))
                    val iq = PrayerRepo.iqamaMillis(i, times[i], date, iqamaMinutes)
                    if (iqama && iq != null) add(AlertScheduler.Event(iq, i, iq, reminder = false, iqama = true))
                }
                val m = reminderMinutes(i)
                if (m > 0 && i != PrayerCalculator.SUNRISE) {
                    add(AlertScheduler.Event(reminderAt(times[i], m), i, times[i], reminder = true))
                }
                if (i != PrayerCalculator.SUNRISE && silence(i)) {
                    val end = silenceEnd(i, times[i], date, iqamaMinutes, silenceAfter, fridayMinutes)
                    add(AlertScheduler.Event(times[i], i, end, reminder = false, silence = AlertScheduler.SILENCE_ON))
                    add(AlertScheduler.Event(end, i, end, reminder = false, silence = AlertScheduler.SILENCE_OFF))
                }
            }
        }
    }.distinct().sortedBy { it.at }

    /** When the sound comes back after prayer [i]'s adhan at [adhan]. */
    fun silenceEnd(i: Int, adhan: Long, date: LocalDate, iqamaMinutes: IntArray, after: Int, fridayMinutes: Int): Long =
        (PrayerRepo.iqamaMillis(i, adhan, date, iqamaMinutes)?.let { it + after * 60_000L })
            ?: (adhan + fridayMinutes * 60_000L)

    /**
     * The first event still ahead. Even one a moment away stays (planned from outside the alarm,
     * skipping it would lose it for good); one that fires twice is delivered once ([due]'s done set).
     */
    fun next(events: List<AlertScheduler.Event>, now: Long): AlertScheduler.Event? =
        events.filter { it.at > now }.minByOrNull { it.at }

    /**
     * Hands the adhan to its player ([start]); only [start] failing means it can't sound, so only
     * then comes the [fallback] notification. Planning the dua afterwards ([scheduleDua], told
     * whether the sound plays) may fail on its own without touching the adhan.
     */
    fun playOrFallback(start: () -> Unit, fallback: () -> Unit, scheduleDua: (soundPlays: Boolean) -> Unit) {
        val started = runCatching { start() }.isSuccess
        if (!started) fallback()
        runCatching { scheduleDua(started) }
    }

    /**
     * The days whose prayer times are needed: always yesterday (its Isha's iqama and sound-back
     * can fall after midnight: adhan 23:58, iqama 00:13, sound back 00:23), or from [from] if
     * earlier (the local date of an alarm being handled), through tomorrow. At most two days
     * back, whatever the clock did.
     */
    fun alertDays(from: LocalDate, today: LocalDate): List<LocalDate> {
        var d = minOf(from, today.minusDays(1)).coerceAtLeast(today.minusDays(2))
        return buildList { while (!d.isAfter(today.plusDays(1))) { add(d); d = d.plusDays(1) } }
    }

    /** An alert reached later than this (phone off, alarm held back) is not sounded. */
    const val LATE_MS = 15 * 60_000L

    /** One event's identity, to deliver it only once. */
    fun key(e: AlertScheduler.Event) = "${e.at}|${e.index}|${e.reminder}|${e.iqama}|${e.silence}|${e.nudge}"

    /** When the event behind [key] was due. */
    fun keyAt(key: String) = key.substringBefore('|').toLongOrNull() ?: 0L

    /**
     * What an alarm planned for [from] has to do when it arrives at [now]: every event from [from]
     * to now (an alarm held back can arrive after later ones were due), in time order, minus those
     * already in [done]. [deliver]: still in time. [late]: adhans past [LATE_MS], only logged.
     * [handled]: everything settled now (delivered, too late, or no longer meaningful — a reminder
     * whose prayer time has come, a silence whose end has passed), to mark done.
     */
    class Due(val deliver: List<AlertScheduler.Event>, val late: List<AlertScheduler.Event>, val handled: List<AlertScheduler.Event>)

    fun due(events: List<AlertScheduler.Event>, from: Long, now: Long, done: Set<String>): Due {
        if (from <= 0) return Due(emptyList(), emptyList(), emptyList())
        val open = events.filter { it.at in from..(now + 1_000) && key(it) !in done }
            // Same moment: the sound back first (an iqama alert then is heard), and quieting the phone
            // last, so the silence can't hush the adhan.
            .sortedWith(compareBy({ it.at }, { it.silence != AlertScheduler.SILENCE_OFF }, { it.silence == AlertScheduler.SILENCE_ON }))
        val deliver = ArrayList<AlertScheduler.Event>()
        val late = ArrayList<AlertScheduler.Event>()
        for (e in open) {
            val tooLate = now - e.at >= LATE_MS
            when {
                // The sound always comes back, however late.
                e.silence == AlertScheduler.SILENCE_OFF -> deliver += e
                // The prayer's time has come: a reminder before it means nothing now.
                e.reminder && e.prayerAt <= now -> Unit
                // Quieted however late, unless the quiet period is already over.
                e.silence == AlertScheduler.SILENCE_ON -> if (e.prayerAt > now) deliver += e
                tooLate -> if (e.nudge == 0 && !e.reminder && !e.iqama) late += e
                else -> deliver += e
            }
        }
        return Due(deliver, late, open)
    }

    /**
     * Where an alarm planned again must start: [pendingAt], the time of the alarm still set, when
     * that time has come and it still has something to settle (Android held it back, or the phone
     * restarted). Replaced by the next one, it would be lost for good. Null: plan as usual.
     */
    fun overdueFrom(events: List<AlertScheduler.Event>, pendingAt: Long, now: Long, done: Set<String>): Long? {
        if (pendingAt <= 0 || pendingAt > now) return null
        return pendingAt.takeIf { due(events, pendingAt, now, done).handled.isNotEmpty() }
    }

    /**
     * When the quiet time the app set should end, by the plan as it is now: the latest end among
     * the planned periods that cover [now] (two can overlap). Null: none does any more (that prayer
     * was taken off, its period shortened to a time gone, the place changed), so the sound comes back.
     */
    fun silenceUntil(events: List<AlertScheduler.Event>, now: Long): Long? =
        events.filter { it.silence == AlertScheduler.SILENCE_ON && it.at <= now && now < it.prayerAt }
            .maxOfOrNull { it.prayerAt }

    /**
     * [done] plus the adhans of [events] already given before the phone was unlocked after a
     * reboot ([LockedAlerts]; [lockedAts]: their times): those are never sounded again.
     */
    fun withLocked(done: Set<String>, events: List<AlertScheduler.Event>, lockedAts: Set<Long>): Set<String> =
        if (lockedAts.isEmpty()) done
        else done + events.filter { it.at in lockedAts && isAdhan(it) }.map(::key)

    /** An adhan itself (not a reminder, iqama, quiet time or nudge). */
    fun isAdhan(e: AlertScheduler.Event) = !e.reminder && !e.iqama && e.silence == 0 && e.nudge == 0

    /** An adhan whose time moves by no more than this after it was given is the same one. */
    const val MOVED_MS = 30 * 60_000L

    /**
     * [done] plus the adhans of [events] already given at a slightly different time: the user's
     * minutes or the calculation changed right after the adhan (12:00, now 12:03), so it isn't
     * given twice. With such an adhan goes its reminder (nothing would follow it), and an iqama
     * already given isn't given again. What was given up to [placeChangedAt] was for another city:
     * it doesn't count.
     */
    fun withMoved(done: Set<String>, events: List<AlertScheduler.Event>, placeChangedAt: Long = 0L): Set<String> {
        fun given(iqama: Boolean) = done.mapNotNull { givenOf(it, iqama) }.filter { it.second > placeChangedAt }
        val adhans = given(iqama = false)
        val iqamas = given(iqama = true)
        fun List<Pair<Int, Long>>.near(index: Int, time: Long) =
            any { (i, at) -> i == index && kotlin.math.abs(time - at) <= MOVED_MS }
        return done + events.filter { e ->
            when {
                isAdhan(e) -> adhans.near(e.index, e.at)
                e.reminder -> adhans.near(e.index, e.prayerAt)
                e.iqama -> iqamas.near(e.index, e.at)
                else -> false
            }
        }.map(::key)
    }

    /** The prayer and time of an adhan's [key], or of an iqama's with [iqama]; null for any other event's. */
    private fun givenOf(key: String, iqama: Boolean): Pair<Int, Long>? {
        val p = key.split('|')
        if (p.size != 6 || p[2] != "false" || p[3] != iqama.toString() || p[4] != "0" || p[5] != "0") return null
        return (p[1].toIntOrNull() ?: return null) to (p[0].toLongOrNull() ?: return null)
    }

    /**
     * [done] without events still ahead of [now]: the clock was set forward and then corrected, so
     * what was settled under the false time still has to be given at its real one. The last
     * [LATE_MS] stay (a small correction right after an adhan must not repeat it).
     */
    fun withoutFuture(done: Set<String>, now: Long): Set<String> =
        done.filterTo(HashSet()) { keyAt(it) <= now + LATE_MS }

    /** [done] without keys older than two days, plus [handled]. */
    fun markDone(done: Set<String>, handled: List<AlertScheduler.Event>, now: Long): Set<String> =
        done.filterTo(HashSet()) { keyAt(it) > now - 2 * 86_400_000L } + handled.map(::key)
}
