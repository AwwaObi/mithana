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
            .filter { it.name.endsWith(".xml") }  // not "<name>.xml.bak" left by a write in flight
            .map { it.name.removeSuffix(".xml") }
            .filter { !it.startsWith("androidx") && !it.startsWith("com.google") && !it.startsWith("WebView") && it != "updates" }
            .sorted()

    /**
     * The files that hold where the user is: weather and mosques near them, and the user's own
     * minutes per time ([TimeAdjust]), kept with the place they were set in. A copy without the
     * place leaves them out whole: the minutes without their place would count as this phone's.
     */
    private val PLACE_FILES = setOf("weather", "mosques", "time_adjust")

    /** The saved places in the "global" file: the city and the travel city. */
    val PLACE_KEYS = setOf("city", "lat", "lng", "zone", "found_zone", "travel_city", "travel_lat", "travel_lng", "travel_zone")

    /**
     * What belongs to this phone and the moment, not to the settings: a quiet time going on, alerts
     * already given, the alarm set now, what the watch link last sent (the place in it too) and
     * knows, the adhans it gave, its downloads and copies. Never in a backup; restoring keeps this
     * phone's own. A name ending in * stands for every key that starts so.
     */
    val DEVICE_STATE = mapOf(
        "silence_state" to setOf("*"),
        // Where the quiet time was kept before it had a file of its own: still in older backups.
        "silence" to setOf("prev", "set", "until", "index"),
        "alerts" to setOf("delivered", "dua_pending", "dua_pending_at", "alarm_at", "check_shown", "end_shown", "place_changed_at", "planned_exact", "check_waiting", "end_waiting"),
        "wear" to setOf("last_sent", "has_watch", "watch_ready", "watch_reachable", "nodes", "ready_nodes", "asks_nodes", "extras_nodes", "times_at", "times_changed"),
        "global" to setOf("adhan_log", "auto_location_at", "city_asked"),
        "app" to setOf("lang_pending"),
        "auto_backup" to setOf("at", "tried"),
        "widgets_drawn" to setOf("*"),
        "downloads" to setOf("complete_*", "message_*"),
        "khatma_widget" to setOf("part_*"),
    )

    private fun deviceKey(file: String, key: String) = DEVICE_STATE[file].orEmpty().any {
        if (it.endsWith("*")) key.startsWith(it.dropLast(1)) else it == key
    }

    /** The most a backup file may be: far above a real one, so a wrong file is refused before it fills the memory. */
    const val MAX_BYTES = 20 * 1024 * 1024

    /** [input] as text, or null when it is longer than [max] bytes (read no further than that). */
    fun readLimited(input: java.io.InputStream, max: Int = MAX_BYTES): String? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) return null
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /**
     * [withPlace] false (the weekly copy in Download): no location, no weather or mosques; the
     * file says so, and restoring it keeps the place this phone already has.
     */
    fun export(ctx: Context, withPlace: Boolean = true): String {
        val out = JSONObject().put("app", ctx.packageName).put("version", VERSION).put("created", System.currentTimeMillis())
        if (!withPlace) out.put("place", false)
        val all = JSONObject()
        val typed = LinkedHashMap<String, Map<String, Any>>()
        for (name in files(ctx)) {
            if (!withPlace && name in PLACE_FILES) continue
            val entries = JSONObject()
            val values = LinkedHashMap<String, Any>()
            for ((k, v) in ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
                if (!withPlace && name == "global" && k in PLACE_KEYS) continue
                if (deviceKey(name, k)) continue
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
                values[k] = v ?: continue
            }
            if (name == "app") {
                // As it is now: chosen in the phone's settings too, or left for the next start.
                val lang = L.pendingLanguage(ctx) ?: L.languageChoice(ctx)
                entries.put("lang", JSONObject().put("t", "i").put("v", lang))
                values["lang"] = lang
            }
            all.put(name, entries)
            typed[name] = values
        }
        // A file changed by hand or damaged after it was made is refused on restore ([parse]).
        return out.put("prefs", all).put("sum", checksum(typed)).toString()
    }

    /**
     * A fingerprint of [data] (SHA-256 over every file, key, type and value in a fixed order), so a
     * backup changed after it was made — a wrong type included, which would break the app on every
     * read — is refused, on a new install too. The same whatever the JSON's own formatting.
     */
    fun checksum(data: Map<String, Map<String, Any>>): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        fun add(s: String) { md.update(s.toByteArray(Charsets.UTF_8)); md.update(0) }
        for (name in data.keys.sorted()) {
            add(name)
            val values = data.getValue(name)
            for (k in values.keys.sorted()) {
                add(k)
                when (val v = values.getValue(k)) {
                    is Boolean -> { add("b"); add(v.toString()) }
                    is Int -> { add("i"); add(v.toString()) }
                    is Long -> { add("l"); add(v.toString()) }
                    is Float -> { add("f"); add(java.lang.Float.floatToIntBits(v).toString()) }
                    is String -> { add("s"); add(v) }
                    is Set<*> -> { add("ss"); v.map { it.toString() }.sorted().forEach(::add) }
                    else -> { add("?"); add(v.toString()) }
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * [WRITE_FAILED]: a write failed and every file was put back as it was (checked).
     * [PARTLY_WRITTEN]: putting a file back failed too, so some settings may have changed.
     */
    enum class Result { OK, INVALID, WRITE_FAILED, PARTLY_WRITTEN }

    /**
     * The file's settings, every value checked, or null when it isn't a whole, valid backup of
     * [packageName] in a version this app reads. Nothing is written here. Files from before the
     * version field are read as version 1.
     */
    fun parse(text: String, packageName: String): Map<String, Map<String, Any>>? = runCatching {
        val json = JSONObject(text)
        if (json.optString("app") != packageName) return null
        val version = json.opt("version") ?: 1
        if (version !is Int || version !in 1..VERSION) return null
        val all = json.get("prefs") as? JSONObject ?: return null
        val out = LinkedHashMap<String, Map<String, Any>>()
        for (name in all.keys()) {
            // A preference file's name: no folders, nothing empty.
            if (name.isBlank() || name.contains('/') || name.contains('\\') || name.startsWith(".")) return null
            val entries = all.get(name) as? JSONObject ?: return null
            val values = LinkedHashMap<String, Any>()
            for (k in entries.keys()) {
                val e = entries.get(k) as? JSONObject ?: return null
                values[k] = value(e.opt("t") as? String, e.opt("v")) ?: return null
            }
            out[name] = values
        }
        // A file that carries a fingerprint must still match it (older files have none: read as before).
        val sum = json.opt("sum")
        if (sum != null && (sum !is String || sum != checksum(out))) return null
        out
    }.getOrNull()

    /** One stored value with its exact type, or null when it doesn't match its type. */
    private fun value(type: String?, v: Any?): Any? = when (type) {
        "b" -> v as? Boolean
        "i" -> (v as? Number)?.takeIf { whole(it) && it.toLong() in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
        "l" -> (v as? Number)?.takeIf { whole(it) }?.toLong()
        "f" -> (v as? Number)?.toDouble()?.takeIf { it.isFinite() }?.toFloat()
        "s" -> v as? String
        "ss" -> (v as? JSONArray)?.let { a ->
            (0 until a.length()).map { a.get(it) as? String ?: return null }.toSet()
        }
        else -> null
    }

    private fun whole(n: Number) = n is Int || n is Long ||
        (n is Double && n.isFinite() && n == Math.rint(n) && kotlin.math.abs(n) < 9.0e15) ||
        (n is java.math.BigDecimal && runCatching { n.longValueExact() }.isSuccess)

    /**
     * Replaces the settings with the file's: checks the whole file first and changes nothing when
     * it is not valid; should a write fail midway, the files already written get their old values back.
     * Slow (file I/O): call it off the main thread.
     */
    fun import(ctx: Context, text: String): Result {
        var data = parse(text, ctx.packageName) ?: return Result.INVALID
        // A copy made without the place: the place saved on this phone stays as it is.
        if (!hasPlace(text)) {
            val here = ctx.getSharedPreferences("global", Context.MODE_PRIVATE).all
                .filterKeys { it in PLACE_KEYS }.filterValues { it != null }.mapValues { it.value!! }
            data = keepPlace(data, here)
        }
        // Widget ids are given out per phone: each placed widget keeps this phone's own design
        // and the hidden list stays this phone's; the app-wide keys ("last.*") come back.
        val widgetsHere = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE).all
            .filterValues { it != null }.mapValues { it.value!! }
        val hiddenHere = ctx.getSharedPreferences("global", Context.MODE_PRIVATE).all[HIDDEN_KEY]
        data = keepWidgets(data, widgetsHere, hiddenHere)
        // This phone's own state (a quiet time going on, the watch link…) stays as it is.
        data = keepDevice(data) { name -> ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all }
        // A value of another type than this phone keeps under the same name would break every
        // read of it (and the app with it): such a file is refused, nothing written.
        if (!typesAgree(data) { name -> ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all }) return Result.INVALID
        val sounds = AlertPrefs.library(ctx)
        val before = AppPrefs.location(ctx)
        val result = write(data, { name -> PrefsStore(ctx.getSharedPreferences(name, Context.MODE_PRIVATE)) })
        // The user's own sounds added since the backup was made: their files are still here.
        if (result == Result.OK) {
            val restored = AlertPrefs.library(ctx).map { it.id }
            sounds.filter { it.id !in restored }.forEach { AlertPrefs.addToLibrary(ctx, it.id, it.name) }
            // Another city, as in [AppPrefs.setLocation]: an adhan just given here was not that city's.
            val now = AppPrefs.location(ctx)
            if (TimeAdjust.distanceKm(before.lat, before.lng, now.lat, now.lng) > AppPrefs.OTHER_CITY_KM) AlertPrefs.setPlaceChanged(ctx)
        }
        return result
    }

    /** Writes to disk what was changed in [files] a moment ago: ending the process at once would lose it. */
    @android.annotation.SuppressLint("ApplySharedPref")
    fun flush(ctx: Context, files: List<String>) = files.forEach { ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().commit() }

    /** [data] without the backup's [DEVICE_STATE] keys, with this phone's own ([here]) in their place. */
    fun keepDevice(data: Map<String, Map<String, Any>>, here: (String) -> Map<String, Any?>): Map<String, Map<String, Any>> {
        var out = data
        for (name in DEVICE_STATE.keys) {
            val values = data[name] ?: continue
            val mine = here(name).filterKeys { deviceKey(name, it) }.filterValues { it != null }.mapValues { it.value!! }
            out = out + (name to (values.filterKeys { !deviceKey(name, it) } + mine))
        }
        return out
    }

    /** Whether every value of [data] has the type this phone keeps under its name ([here]), where it keeps one. */
    fun typesAgree(data: Map<String, Map<String, Any>>, here: (String) -> Map<String, Any?>): Boolean =
        data.all { (name, values) ->
            val mine = here(name)
            values.all { (k, v) -> mine[k]?.let { kind(it) == kind(v) } ?: true }
        }

    private fun kind(v: Any): String = when (v) {
        is Boolean -> "b"
        is Int -> "i"
        is Long -> "l"
        is Float -> "f"
        is String -> "s"
        is Set<*> -> "ss"
        else -> v.javaClass.name
    }

    /** False for a copy made without the place ([export] withPlace = false). */
    fun hasPlace(text: String): Boolean = runCatching { JSONObject(text).optBoolean("place", true) }.getOrDefault(true)

    /** [data] with this phone's saved place ([here]) put back into its "global" file. */
    fun keepPlace(data: Map<String, Map<String, Any>>, here: Map<String, Any>): Map<String, Map<String, Any>> {
        val global = data["global"] ?: return data
        return data + ("global" to (global.filterKeys { it !in PLACE_KEYS } + here.filterKeys { it in PLACE_KEYS }))
    }

    private const val HIDDEN_KEY = "hidden_widget_ids"

    /** A key of one widget id in the "widgets" file: "<id>.…" or the editor's "draft.<id>.…". */
    private fun perWidget(key: String): Boolean {
        val k = key.removePrefix("draft.")
        val dot = k.indexOf('.')
        return dot > 0 && k.substring(0, dot).all { it.isDigit() || it == '-' }
    }

    /** [data] with this phone's per-widget keys and hidden widget list in place of the backup's. */
    fun keepWidgets(data: Map<String, Map<String, Any>>, widgetsHere: Map<String, Any>, hiddenHere: Any?): Map<String, Map<String, Any>> {
        var out = data
        data["widgets"]?.let { w ->
            out = out + ("widgets" to (w.filterKeys { !perWidget(it) } + widgetsHere.filterKeys { perWidget(it) }))
        }
        data["global"]?.let { g ->
            val kept = g - HIDDEN_KEY
            out = out + ("global" to (if (hiddenHere != null) kept + (HIDDEN_KEY to hiddenHere) else kept))
        }
        return out
    }

    /** One preference file as [write] sees it (an interface, so the rollback is unit-tested). */
    interface Store {
        fun all(): Map<String, Any?>
        /** Replaces everything with [values]; false when it couldn't be saved. */
        fun replace(values: Map<String, Any>): Boolean
    }

    private class PrefsStore(val sp: android.content.SharedPreferences) : Store {
        override fun all(): Map<String, Any?> = sp.all
        @android.annotation.SuppressLint("ApplySharedPref")  // must be on disk before the app restarts
        override fun replace(values: Map<String, Any>): Boolean {
            val edit = sp.edit().clear()
            @Suppress("UNCHECKED_CAST")
            for ((k, v) in values) when (v) {
                is Boolean -> edit.putBoolean(k, v)
                is Int -> edit.putInt(k, v)
                is Long -> edit.putLong(k, v)
                is Float -> edit.putFloat(k, v)
                is String -> edit.putString(k, v)
                is Set<*> -> edit.putStringSet(k, v as Set<String>)
            }
            return edit.commit()
        }
    }

    /** Writes each file of [data]; on the first failure puts back the old values of all of them. */
    fun write(data: Map<String, Map<String, Any>>, store: (String) -> Store): Result {
        val stores = data.keys.associateWith(store)
        // Only the types a backup can hold (a library's odd value would be lost on rollback anyway).
        val before = stores.mapValues { (_, s) -> s.all().filterValues { it != null }.mapValues { it.value!! } }
        val touched = ArrayList<String>()
        for ((name, values) in data) {
            touched += name
            val ok = runCatching { stores.getValue(name).replace(values) }.getOrDefault(false)
            if (!ok) {
                // Every file is tried, even after one fails to go back.
                val restored = touched.map { n ->
                    runCatching { stores.getValue(n).replace(before.getValue(n)) }.getOrDefault(false)
                }
                return if (restored.all { it }) Result.WRITE_FAILED else Result.PARTLY_WRITTEN
            }
        }
        return Result.OK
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

    /** Pure, for the tests: a last time in the future (the clock was once ahead) counts as long ago. */
    fun due(at: Long, tried: Long, now: Long) = now - at !in 0 until WEEK && now - tried !in 0 until RETRY

    /** Saves a copy in the background when a week has passed since the last one. */
    fun maybeRun(ctx: Context) {
        if (!supported() || !on(ctx)) return
        val now = System.currentTimeMillis()
        val p = sp(ctx)
        if (!due(p.getLong("at", 0L), p.getLong("tried", 0L), now)) return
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
            // No location, weather or mosques in this copy: it sits in the shared Download folder.
            resolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(Backup.export(ctx, withPlace = false)) }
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
