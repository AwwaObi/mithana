package com.adhan.widget

import android.content.Context
import org.json.JSONArray
import java.time.LocalDate

/** A small curated set of short ayahs for the daily widget; read from a bundled asset. */
object AyahOfDay {
    data class Entry(val text: String, val sura: String, val suraNo: Int, val ayah: Int)

    @Volatile
    private var cache: List<Entry>? = null

    /** The day's ayah, or the one [offset] after it (taps on the widget's text). */
    fun at(ctx: Context, date: LocalDate, offset: Int = 0): Entry? {
        val list = entries(ctx)
        if (list.isEmpty()) return null
        val i = Math.floorMod(date.toEpochDay() + offset, list.size.toLong()).toInt()
        return list[i]
    }

    private fun entries(ctx: Context): List<Entry> {
        cache?.let { return it }
        return synchronized(this) {
            cache?.let { return it }
            val list = runCatching {
                val a = JSONArray(ctx.assets.open("widget_ayahs.json").bufferedReader().use { it.readText() })
                (0 until a.length()).map {
                    val o = a.getJSONObject(it)
                    // Shown in the Hafs font (widget_ayah), so in its marks.
                    Entry(HafsText.convert(o.getString("text")), o.getString("sura"), o.getInt("suraNo"), o.getInt("ayah"))
                }
            }.getOrDefault(emptyList())
            cache = list
            list
        }
    }
}
