package com.adhan.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * «محفوظاتي»: the hadiths and adhkar the user starred, newest first. Each keeps its own text and
 * reference, so the list reads the same even if a later update reorders the sources.
 */
object Saved {
    class Entry(val key: String, val text: String, val ref: String)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("saved", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Entry> {
        val arr = runCatching { JSONArray(sp(ctx).getString("list", "[]")) }.getOrNull() ?: JSONArray()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { Entry(it.getString("k"), it.getString("t"), it.optString("r")) }
    }

    fun has(ctx: Context, key: String) = all(ctx).any { it.key == key }

    /** Saves it, or takes it out when it is already saved; returns whether it is saved now. */
    fun toggle(ctx: Context, key: String, text: String, ref: String): Boolean {
        val list = all(ctx).toMutableList()
        val was = list.removeAll { it.key == key }
        if (!was) list.add(0, Entry(key, text, ref))
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("k", it.key).put("t", it.text).put("r", it.ref)) }
        sp(ctx).edit().putString("list", arr.toString()).apply()
        return !was
    }

    /** A dhikr's key: its text (the same dhikr in two sections is one saved item). */
    fun dhikrKey(text: String) = "d:" + text.hashCode().toUInt().toString(16)
}

/** The hadiths of assets/hadith.json: only Sahih al-Bukhari and Sahih Muslim. */
object Hadiths {
    class Hadith(val topic: String, val narrator: String, val female: Boolean, val text: String, val bukhari: Int?, val muslim: Int?, val source: String? = null) {
        val key get() = if (source != null) "h:source:${source.hashCode()}" else "h:${bukhari ?: 0}:${muslim ?: 0}"
    }

    @Volatile private var cache: List<Hadith>? = null

    fun all(ctx: Context): List<Hadith> = cache ?: run {
        val arr = JSONObject(ctx.assets.open("hadith.json").bufferedReader().readText()).getJSONArray("items")
        (0 until arr.length()).map { arr.getJSONObject(it) }.map {
            Hadith(
                it.getString("topic"), it.getString("narrator"), it.optBoolean("female"), it.getString("text"),
                if (it.isNull("bukhari")) null else it.getInt("bukhari"),
                if (it.isNull("muslim")) null else it.getInt("muslim"),
            )
        }.also { cache = it }
    }

    /** «أبو هريرة رضي الله عنه» */
    fun narratorLine(h: Hadith) = if (h.female) t("الراوية: {0} رضي الله عنها", h.narrator) else t("الراوي: {0} رضي الله عنه", h.narrator)

    /** «متفق عليه: البخاري (١) ومسلم (١٩٠٧)», «رواه البخاري (٦١١٦)» or «رواه مسلم (٧٢٨)». */
    fun reference(h: Hadith): String = when {
        h.source != null -> h.source
        h.bukhari != null && h.muslim != null -> t("متفق عليه: البخاري ({0}) ومسلم ({1})", h.bukhari, h.muslim)
        h.bukhari != null -> t("رواه البخاري ({0})", h.bukhari)
        else -> t("رواه مسلم ({0})", h.muslim)
    }

    /** One a day, the same all day. */
    fun ofDay(ctx: Context, day: java.time.LocalDate): Hadith {
        val list = all(ctx)
        return list[Math.floorMod(day.toEpochDay(), list.size.toLong()).toInt()]
    }
}
