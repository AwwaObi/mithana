package com.adhan.widget

import android.content.Context
import java.time.LocalDate

/** Local prayer checklist (five bits per day), used by the prayer-log and weekly-stat widgets. */
object PrayerLog {
    private const val FILE = "prayer_log"
    private const val KEEP_DAYS = 70

    fun isChecked(ctx: Context, date: LocalDate, index: Int): Boolean =
        mask(ctx, date) and (1 shl index) != 0

    /** One change at a time: the app, a widget and a notification's button may log at once (two threads). */
    private val LOCK = Any()

    fun toggle(ctx: Context, date: LocalDate, index: Int) {
        if (index !in 0..5) return
        synchronized(LOCK) { save(ctx, date, mask(ctx, date) xor (1 shl index)) }
    }

    /** Marks prayer [index] of [date] as prayed, never unmarks it («صلّيت ✓»); false if it already was. */
    fun check(ctx: Context, date: LocalDate, index: Int): Boolean {
        if (index !in 0..5) return false
        synchronized(LOCK) {
            val m = mask(ctx, date)
            if (m and (1 shl index) != 0) return false
            save(ctx, date, m or (1 shl index))
            return true
        }
    }

    private fun save(ctx: Context, date: LocalDate, next: Int) {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val key = key(date)
        val edit = p.edit().putInt(key, next)
        if (p.getInt("pruned", 0) != date.toEpochDay().toInt()) {
            // Days of the running five-prayer streak stay (PrayerStats counts it up to 366 days).
            val all5 = PrayerStats.PRAYERS.fold(0) { m, i -> m or (1 shl i) }
            fun whole(d: LocalDate) = p.getInt(key(d), 0) and all5 == all5
            // Yesterday may still be completed (its Isha logged this morning): the run before it stays too.
            var streakStart = date.minusDays(1).let { if (whole(it)) it else it.minusDays(1) }
            var n = 0
            while (n < 367 && whole(streakStart)) {
                streakStart = streakStart.minusDays(1)
                n++
            }
            val oldest = minOf(date.minusDays(KEEP_DAYS.toLong()).toEpochDay(), streakStart.toEpochDay())
            p.all.keys.filter { it.startsWith("d") }.forEach { k ->
                val day = k.drop(1).toLongOrNull() ?: return@forEach
                if (day < oldest) edit.remove(k)
            }
            edit.putInt("pruned", date.toEpochDay().toInt())
        }
        edit.apply()
    }

    fun weekCount(ctx: Context, endDate: LocalDate): Int =
        (0..6).sumOf { java.lang.Integer.bitCount(mask(ctx, endDate.minusDays(it.toLong()))) }

    private fun mask(ctx: Context, date: LocalDate): Int =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(key(date), 0)

    private fun key(date: LocalDate) = "d${date.toEpochDay()}"
}
