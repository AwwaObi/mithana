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

    /** With the adhan playing, the dua comes when it ends; this is the latest, should the end be missed. */
    const val DUA_LATEST_MS = 6 * 60_000L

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

    /** The first event still ahead (more than a second away, so a just-fired one isn't repeated). */
    fun next(events: List<AlertScheduler.Event>, now: Long): AlertScheduler.Event? =
        events.filter { it.at > now + 1_000 }.minByOrNull { it.at }
}
