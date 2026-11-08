package com.adhan.widget

/**
 * When each prayer's time ends: Fajr at sunrise, Dhuhr at Asr, Asr at Maghrib, Maghrib at Isha,
 * and Isha at the middle of the night (Sahih Muslim, the hadith of Abdullah ibn Amr), the
 * night counted from Maghrib to the next Fajr.
 */
object PrayerWindow {
    /** [times]: the day's six times (milliseconds); [nextFajr]: the following day's Fajr. -1 for sunrise. */
    fun end(index: Int, times: LongArray, nextFajr: Long): Long = when (index) {
        PrayerCalculator.FAJR -> times[PrayerCalculator.SUNRISE]
        PrayerCalculator.DHUHR -> times[PrayerCalculator.ASR]
        PrayerCalculator.ASR -> times[PrayerCalculator.MAGHRIB]
        PrayerCalculator.MAGHRIB -> times[PrayerCalculator.ISHA]
        PrayerCalculator.ISHA -> times[PrayerCalculator.MAGHRIB] + (nextFajr - times[PrayerCalculator.MAGHRIB]) / 2
        else -> -1L
    }

    sealed class State {
        object NotYet : State()
        /** [progress]: 0..1000 of the time gone; [leftMinutes] rounded up. */
        class Open(val progress: Int, val leftMinutes: Int) : State()
        object Over : State()
    }

    fun state(start: Long, end: Long, now: Long): State = when {
        end <= start || now < start -> State.NotYet
        now >= end -> State.Over
        else -> State.Open(
            ((now - start) * 1000 / (end - start)).toInt().coerceIn(0, 1000),
            ((end - now + 59_999) / 60_000).toInt(),
        )
    }
}
