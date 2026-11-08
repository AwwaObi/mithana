package com.adhan.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A backup file of the app's own settings and records (alerts, reading, saved items, prayer and
 * sunnah logs, khatma, qada…), every saved preference as it is, to bring back on a new phone.
 */
object Backup {
    private const val VERSION = 1

    /** The app's preference files, without the ones libraries keep for themselves. */
    private fun files(ctx: Context): List<String> =
        File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
            .map { it.name.removeSuffix(".xml") }
            .filter { !it.startsWith("androidx") && !it.startsWith("com.google") && !it.startsWith("WebView") && it != "updates" }
            .sorted()

    fun export(ctx: Context): String {
        val out = JSONObject().put("app", ctx.packageName).put("version", VERSION).put("created", System.currentTimeMillis())
        val all = JSONObject()
        for (name in files(ctx)) {
            val entries = JSONObject()
            for ((k, v) in ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
                val e = when (v) {
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                } ?: continue
                entries.put(k, e)
            }
            all.put(name, entries)
        }
        return out.put("prefs", all).toString()
    }

    /** Replaces the settings with the file's; false when it isn't this app's backup. */
    @android.annotation.SuppressLint("ApplySharedPref")  // written before the app restarts
    fun import(ctx: Context, text: String): Boolean {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return false
        if (json.optString("app") != ctx.packageName) return false
        val all = json.optJSONObject("prefs") ?: return false
        for (name in all.keys()) {
            val entries = all.getJSONObject(name)
            val edit = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            for (k in entries.keys()) {
                val e = entries.getJSONObject(k)
                when (e.getString("t")) {
                    "b" -> edit.putBoolean(k, e.getBoolean("v"))
                    "i" -> edit.putInt(k, e.getInt("v"))
                    "l" -> edit.putLong(k, e.getLong("v"))
                    "f" -> edit.putFloat(k, e.getDouble("v").toFloat())
                    "s" -> edit.putString(k, e.getString("v"))
                    "ss" -> edit.putStringSet(k, e.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
                }
            }
            edit.commit()
        }
        return true
    }
}
