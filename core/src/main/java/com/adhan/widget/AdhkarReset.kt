package com.adhan.widget

/**
 * When each section's count starts over by itself: morning and evening at Fajr and at Asr, the
 * after-prayer adhkar at every prayer, the rest at Fajr. [times] are today's six times (Fajr,
 * sunrise, Dhuhr, Asr, Maghrib, Isha), [yesterday] the day before's.
 */
object AdhkarReset {
    private fun marks(chapter: Int): List<Int> = when (chapter) {
        0 -> listOf(PrayerCalculator.FAJR, PrayerCalculator.ASR)
        1 -> listOf(PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR, PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA)
        else -> listOf(PrayerCalculator.FAJR)
    }

    /** The latest start of a new count at or before [now]. */
    fun since(chapter: Int, times: LongArray, yesterday: LongArray, now: Long): Long {
        val m = marks(chapter)
        return (m.map { times[it] } + m.map { yesterday[it] }).filter { it <= now }.maxOrNull() ?: yesterday[m.first()]
    }
}
