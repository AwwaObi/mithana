package com.adhan.widget

import android.content.Context

/**
 * The short adhkar and duas the widgets show, a new one every [PERIOD] (assets/widget_adhkar.txt,
 * built by art/make_widget_adhkar.py: Hisn al-Muslim and duas from the Quran, word for word).
 * Every widget shows the same one at a time.
 */
object WidgetDhikr {
    const val PERIOD = 3 * 60_000L

    data class Dhikr(val text: String, val source: String)

    @Volatile private var all: List<Dhikr>? = null

    fun list(ctx: Context): List<Dhikr> = all ?: synchronized(this) {
        all ?: runCatching {
            ctx.assets.open("widget_adhkar.txt").bufferedReader().readLines()
                .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { Dhikr(it[0], it[1]) } }
        }.getOrDefault(emptyList()).also { all = it }
    }

    /** Letters (marks not counted) that fit one line of a smaller widget. */
    const val SHORT = 42

    /** The one for [now], among those of at most [maxLetters]: it changes at every [PERIOD] of the clock. */
    fun at(ctx: Context, now: Long, maxLetters: Int = Int.MAX_VALUE, offset: Int = 0): Dhikr? {
        val l = list(ctx).filter { letters(it.text) <= maxLetters }
        if (l.isEmpty()) return null
        return l[Math.floorMod(now / PERIOD + offset, l.size.toLong()).toInt()]
    }

    /** The text's length without its marks. */
    fun letters(text: String) = text.count { it !in 'ً'..'ْ' && it != 'ٰ' }

    /** When the next one is due. */
    fun nextChange(now: Long) = (now / PERIOD + 1) * PERIOD
}
