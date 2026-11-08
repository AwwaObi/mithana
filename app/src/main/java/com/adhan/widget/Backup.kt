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

/**
 * A copy of [Backup.export] made by itself once a week into Download/مئذنة, the last few kept,
 * for whoever changes phone without Google's backup. Android 10+ only: saving to Download needs
 * no permission there. Checked when the app opens and when an alert fires.
 */
object AutoBackup {
    private const val WEEK = 7 * 24 * 3_600_000L
    private const val RETRY = 24 * 3_600_000L
    private const val KEEP = 3
    const val FOLDER = "مئذنة"
    private const val PREFIX = "mithana-backup-"
    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)

    fun supported() = android.os.Build.VERSION.SDK_INT >= 29
    fun on(ctx: Context) = sp(ctx).getBoolean("on", true)
    fun setOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("on", v).apply()
    /** When the last copy was saved (ms), 0 before the first. */
    fun lastAt(ctx: Context) = sp(ctx).getLong("at", 0L)

    /** Saves a copy in the background when a week has passed since the last one. */
    fun maybeRun(ctx: Context) {
        if (!supported() || !on(ctx)) return
        val now = System.currentTimeMillis()
        val p = sp(ctx)
        if (now - p.getLong("at", 0L) < WEEK || now - p.getLong("tried", 0L) < RETRY) return
        if (!running.compareAndSet(false, true)) return
        p.edit().putLong("tried", now).apply()
        val app = ctx.applicationContext
        Thread {
            try {
                if (save(app)) sp(app).edit().putLong("at", System.currentTimeMillis()).apply()
            } finally {
                running.set(false)
            }
        }.apply { isDaemon = true }.start()
    }

    @androidx.annotation.RequiresApi(29)
    private fun save(ctx: Context): Boolean = runCatching {
        val resolver = ctx.contentResolver
        val folder = android.os.Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER + "/"
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "$PREFIX${java.time.LocalDate.now()}.json")
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        try {
            resolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(Backup.export(ctx)) }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        resolver.update(uri, android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
        }, null, null)
        prune(ctx, folder)
        true
    }.getOrDefault(false)

    /** Keeps the newest [KEEP] copies; only this app's own files are seen, so nothing else is touched. */
    @androidx.annotation.RequiresApi(29)
    private fun prune(ctx: Context, folder: String) {
        val resolver = ctx.contentResolver
        val ids = ArrayList<Long>()
        resolver.query(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(android.provider.MediaStore.MediaColumns._ID),
            "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf(folder, "$PREFIX%"),
            "${android.provider.MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { c -> while (c.moveToNext()) ids += c.getLong(0) }
        for (id in ids.drop(KEEP)) {
            resolver.delete(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null)
        }
    }
}
