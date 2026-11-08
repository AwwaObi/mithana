package com.adhan.widget

import android.content.Context
import org.json.JSONObject

/** Surah names/starts read from the bundled index only (no full Quran text needed in a widget). */
object QuranIndex {
    data class Sura(val name: String, val ayas: Int, val start: Int)

    @Volatile private var cache: List<Sura>? = null

    fun suraOf(ctx: Context, ayah: Int): Sura? {
        val list = list(ctx)
        var found: Sura? = null
        for (s in list) if (s.start <= ayah) found = s else break
        return found
    }

    fun list(ctx: Context): List<Sura> {
        cache?.let { return it }
        return synchronized(this) {
            cache?.let { return it }
            val list = runCatching {
                val root = JSONObject(ctx.assets.open("quran/index.json").bufferedReader().use { it.readText() })
                val a = root.getJSONArray("suras")
                (0 until a.length()).map {
                    val x = a.getJSONArray(it)
                    Sura(x.getString(0), x.getInt(1), x.getInt(2))
                }
            }.getOrDefault(emptyList())
            cache = list
            list
        }
    }
}
