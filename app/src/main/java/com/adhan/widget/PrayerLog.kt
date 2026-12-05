package com.adhan.widget

import android.content.Context
import java.time.LocalDate

/** Local prayer checklist (five bits per day), used by the prayer-log and weekly-stat widgets. */
object PrayerLog {
    private const val FILE = "prayer_log"
    private const val KEEP_DAYS = 70

    fun isChecked(ctx: Context, date: LocalDate, index: Int): Boolean =
        mask(ctx, date) and (1 shl index) != 0

    fun toggle(ctx: Context, date: LocalDate, index: Int) {
        if (index !in 0..5) return
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val key = key(date)
        val next = mask(ctx, date) xor (1 shl index)
        val edit = p.edit().putInt(key, next)
        if (p.getInt("pruned", 0) != date.toEpochDay().toInt()) {
            // Days of the running five-prayer streak stay (PrayerStats counts it up to 366 days).
            val all5 = PrayerStats.PRAYERS.fold(0) { m, i -> m or (1 shl i) }
            var streakStart = date.minusDays(1)
            var n = 0
            while (n < 367 && p.getInt(key(streakStart), 0) and all5 == all5) {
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

    fun checkedTodayCount(ctx: Context, date: LocalDate): Int =
        java.lang.Integer.bitCount(mask(ctx, date))

    private fun mask(ctx: Context, date: LocalDate): Int =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(key(date), 0)

    private fun key(date: LocalDate) = "d${date.toEpochDay()}"
}
