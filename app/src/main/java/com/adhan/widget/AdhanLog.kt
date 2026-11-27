package com.adhan.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The last adhans, kept on the phone only: when each was due, when the phone actually let the app
 * run, and how it was delivered. Shown in «فحص التنبيهات» so a missed or late adhan can be traced.
 */
object AdhanLog {
    const val SOUND = "sound"
    const val NOTIFICATION = "notification"
    const val SILENT_MODE = "silent"
    const val IN_CALL = "call"
    const val FALLBACK = "fallback"
    const val NO_PERMISSION = "no_permission"
    /** «On the watch only»: the watch alerted; the phone showed its notification without sound. */
    const val WATCH_ONLY = "watch"
    /** Reached more than 15 minutes late (phone off or the alarm held back): not sounded. */
    const val TOO_LATE = "late"

    private const val KEY = "adhan_log"
    private const val MAX = 30

    class Entry(val index: Int, val due: Long, val ran: Long, val how: String) {
        val lateMinutes get() = ((ran - due) / 60_000L).coerceAtLeast(0)
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    fun add(ctx: Context, index: Int, due: Long, how: String, ran: Long = System.currentTimeMillis()) {
        val list = JSONArray().put(JSONObject().put("i", index).put("due", due).put("ran", ran).put("how", how))
        val old = runCatching { JSONArray(sp(ctx).getString(KEY, "[]")) }.getOrDefault(JSONArray())
        for (k in 0 until minOf(old.length(), MAX - 1)) list.put(old.get(k))
        sp(ctx).edit().putString(KEY, list.toString()).apply()
    }

    /** Newest first. */
    fun entries(ctx: Context): List<Entry> = runCatching {
        val a = JSONArray(sp(ctx).getString(KEY, "[]"))
        (0 until a.length()).map { k ->
            a.getJSONObject(k).let { Entry(it.getInt("i"), it.getLong("due"), it.getLong("ran"), it.getString("how")) }
        }
    }.getOrDefault(emptyList())

    fun clear(ctx: Context) = sp(ctx).edit().remove(KEY).apply()

    fun describe(how: String) = when (how) {
        SOUND -> t("بصوت الأذان")
        NOTIFICATION -> t("إشعار بلا صوت (لا يوجد صوت مختار)")
        SILENT_MODE -> t("إشعار فقط: الجوال على الصامت")
        IN_CALL -> t("إشعار فقط: كنت في مكالمة")
        FALLBACK -> t("إشعار بصوت الأذان (رفض الجوال تشغيل الخدمة)")
        NO_PERMISSION -> t("لم يظهر: الإشعارات موقوفة")
        WATCH_ONLY -> t("إشعار فقط: التنبيه على الساعة")
        else -> t("لم يؤذّن: وصل متأخراً أكثر من ربع ساعة")
    }
}
