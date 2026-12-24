package com.adhan.widget

/** Optional time-of-day colours for widgets. */
object TimePalette {
    enum class Phase { DAWN, MORNING, MIDDAY, AFTERNOON, DUSK, NIGHT }

    /**
     * One complete palette. [dark] tells the caller whether status/navigation bar icons should be
     * light; the colour values themselves are final.
     */
    data class Colors(
        val phase: Phase,
        val dark: Boolean,
        val bg: Int,
        val surface: Int,
        val primary: Int,
        val onPrimary: Int,
        val text: Int,
        val textDim: Int,
        val outline: Int,
    )

    /** Where [now] sits in today's prayers; times are Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha. */
    fun phase(now: Long, times: LongArray): Phase {
        if (times.size < 6 || times.any { it <= 0 }) return Phase.MORNING
        val fajr = times[PrayerCalculator.FAJR]
        val sunrise = times[PrayerCalculator.SUNRISE]
        val dhuhr = times[PrayerCalculator.DHUHR]
        val asr = times[PrayerCalculator.ASR]
        val maghrib = times[PrayerCalculator.MAGHRIB]
        val isha = times[PrayerCalculator.ISHA]
        return when {
            now < fajr || now >= isha -> Phase.NIGHT
            now < sunrise -> Phase.DAWN
            now < dhuhr -> Phase.MORNING
            now < asr -> Phase.MIDDAY
            now < maghrib -> Phase.AFTERNOON
            else -> Phase.DUSK
        }
    }

    /** The palette for [now], following the phone's dark mode; at night it is always dark. */
    fun current(now: Long, times: LongArray, systemDark: Boolean): Colors {
        val p = phase(now, times)
        return colors(p, systemDark || p == Phase.NIGHT)
    }

    fun colors(phase: Phase, dark: Boolean): Colors {
        val d = dark
        return when (phase) {
            Phase.DAWN -> if (d) dawnDark() else dawnLight()
            Phase.MORNING -> if (d) morningDark() else morningLight()
            Phase.MIDDAY -> if (d) middayDark() else middayLight()
            Phase.AFTERNOON -> if (d) afternoonDark() else afternoonLight()
            Phase.DUSK -> if (d) duskDark() else duskLight()
            Phase.NIGHT -> night()
        }
    }

    // Same warm paper and ink in every light phase; only the accent is tied to the hour.
    private const val LIGHT_BG = 0xFFF6F1E7.toInt()
    private const val LIGHT_SURFACE = 0xFFFFFCF7.toInt()
    private const val LIGHT_TEXT = 0xFF211D17.toInt()
    private const val LIGHT_DIM = 0xFF6F6659.toInt()
    private const val LIGHT_OUTLINE = 0xFFDED3C2.toInt()

    private fun morningLight() = Colors(
        Phase.MORNING, false,
        bg = LIGHT_BG, surface = LIGHT_SURFACE,
        primary = 0xFF81611F.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        text = LIGHT_TEXT, textDim = LIGHT_DIM, outline = LIGHT_OUTLINE,
    )

    private fun dawnLight() = Colors(
        Phase.DAWN, false,
        bg = LIGHT_BG, surface = LIGHT_SURFACE,
        primary = 0xFF855A4B.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        text = LIGHT_TEXT, textDim = LIGHT_DIM, outline = LIGHT_OUTLINE,
    )

    private fun middayLight() = Colors(
        Phase.MIDDAY, false,
        bg = LIGHT_BG, surface = LIGHT_SURFACE,
        primary = 0xFF816124.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        text = LIGHT_TEXT, textDim = LIGHT_DIM, outline = LIGHT_OUTLINE,
    )

    private fun afternoonLight() = Colors(
        Phase.AFTERNOON, false,
        bg = LIGHT_BG, surface = LIGHT_SURFACE,
        primary = 0xFF885B2F.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        text = LIGHT_TEXT, textDim = LIGHT_DIM, outline = LIGHT_OUTLINE,
    )

    private fun duskLight() = Colors(
        Phase.DUSK, false,
        bg = LIGHT_BG, surface = LIGHT_SURFACE,
        primary = 0xFF835A51.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        text = LIGHT_TEXT, textDim = LIGHT_DIM, outline = LIGHT_OUTLINE,
    )

    // Same warm charcoal and paper ink at night; the accent is the only cool-adjacent shift.
    private const val DARK_BG = 0xFF12110E.toInt()
    private const val DARK_SURFACE = 0xFF1B1813.toInt()
    private const val DARK_TEXT = 0xFFF4EFE5.toInt()
    private const val DARK_DIM = 0xFFBAB1A1.toInt()
    private const val DARK_OUTLINE = 0xFF373128.toInt()

    private fun morningDark() = Colors(
        Phase.MORNING, true,
        bg = DARK_BG, surface = DARK_SURFACE,
        primary = 0xFFE0B84F.toInt(), onPrimary = 0xFF241D0C.toInt(),
        text = DARK_TEXT, textDim = DARK_DIM, outline = DARK_OUTLINE,
    )

    private fun dawnDark() = Colors(
        Phase.DAWN, true,
        bg = DARK_BG, surface = DARK_SURFACE,
        primary = 0xFFE0A58B.toInt(), onPrimary = 0xFF2A120C.toInt(),
        text = DARK_TEXT, textDim = DARK_DIM, outline = DARK_OUTLINE,
    )

    private fun middayDark() = Colors(
        Phase.MIDDAY, true,
        bg = DARK_BG, surface = DARK_SURFACE,
        primary = 0xFFE3B95C.toInt(), onPrimary = 0xFF241D0C.toInt(),
        text = DARK_TEXT, textDim = DARK_DIM, outline = DARK_OUTLINE,
    )

    private fun afternoonDark() = Colors(
        Phase.AFTERNOON, true,
        bg = DARK_BG, surface = DARK_SURFACE,
        primary = 0xFFE2A56E.toInt(), onPrimary = 0xFF2A160A.toInt(),
        text = DARK_TEXT, textDim = DARK_DIM, outline = DARK_OUTLINE,
    )

    private fun duskDark() = Colors(
        Phase.DUSK, true,
        bg = DARK_BG, surface = DARK_SURFACE,
        primary = 0xFFDDB0A3.toInt(), onPrimary = 0xFF2A1612.toInt(),
        text = DARK_TEXT, textDim = DARK_DIM, outline = DARK_OUTLINE,
    )

    private fun night() = Colors(
        Phase.NIGHT, true,
        bg = 0xFF0B0D12.toInt(), surface = 0xFF14171E.toInt(),
        primary = 0xFFD8B56A.toInt(), onPrimary = 0xFF201A0D.toInt(),
        text = 0xFFF4F1E9.toInt(), textDim = 0xFFB8B3A7.toInt(), outline = 0xFF2F333D.toInt(),
    )
}
