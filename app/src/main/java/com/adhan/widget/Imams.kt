package com.adhan.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Who leads each prayer in the two Holy Mosques, for the mosque widget: from the Presidency of
 * Religious Affairs' own schedule (the data behind prh.gov.sa's imam pages), today's and
 * tomorrow's, read at most every few hours and kept.
 *
 * Kept as {"makkah": {"2026-11-01": {"fajr": "…", "dhuhr": "…", …}}, "madinah": {…}}.
 */
object Imams {
    /** [api]: the mosque's name in the Presidency's schedule. */
    enum class Haram(val key: String, val api: String) {
        MAKKAH("makkah", "mecca"),
        MADINAH("madinah", "madinah"),
    }

    private const val API = "https://haramainflagsapi.prh.gov.sa/prayers"
    // The schedule's later days repeat today's names until the Presidency sets them, and it often
    // changes the imam shortly before the prayer: so read it often, and more often near a prayer.
    private const val TTL = 30 * 60_000L
    private const val TTL_NEAR = 10 * 60_000L
    private const val NEAR = 60 * 60_000L
    private const val RETRY = 10 * 60_000L
    private val RIYADH: ZoneId = ZoneId.of("Asia/Riyadh")
    private val PRAYERS = setOf("fajr", "dhuhr", "asr", "maghrib", "isha")
    private val inFlight = AtomicBoolean(false)

    private val MADINAH_NAMES = Regex(
        "(المسجد|الحرم|^مسجد) ?النبوي|^النبوي$|الحرم المدني|^مسجد نبوي|" +
            "prophet\\W?s? (holy )?mosque|mosque of the prophet|mosquee du prophete|" +
            "(masjid|mescid)\\W*(an|al|un|i|e)?\\W*(nabawi|nebevi)|^(al\\W|an\\W)*nabawi",
    )
    private val MAKKAH_NAMES = Regex("(مسجد|البيت|بيت الله) ?الحرام|^الحرام$|الحرم المكي|haram(?![a-z])")

    /**
     * The Haram a mosque name means («المسجد الحرام», «الحرم المكي», «المسجد النبوي»…, in the app's
     * languages), if any: the whole name, as other mosques have a word of it («مسجد الهدي النبوي», "Al-Haramain").
     */
    fun haramOf(name: String): Haram? {
        // Without accents and vowel marks: «مسجدِ نبوی», "Mescid-i Nebevî", "Mosquée du Prophète".
        val plain = java.text.Normalizer.normalize(Cities.normalize(name), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}"), "").replace(Regex("\\s+"), " ").replace('ی', 'ي')
        return when {
            MADINAH_NAMES.containsMatchIn(plain) -> Haram.MADINAH
            MAKKAH_NAMES.containsMatchIn(plain) -> Haram.MAKKAH
            else -> null
        }
    }

    private val photoLists = HashMap<Haram, List<String>>()

    /** The photos of [h]: the .jpg files in assets/haram/<key>, in name order. */
    fun photos(ctx: Context, h: Haram): List<String> = synchronized(photoLists) {
        photoLists.getOrPut(h) {
            (ctx.assets.list("haram/${h.key}") ?: emptyArray()).filter { it.endsWith(".jpg") }.sorted()
                .map { "haram/${h.key}/$it" }
        }
    }

    /** This hour's photo of [h]: a different one every hour, going round the set. */
    fun photo(ctx: Context, h: Haram, now: Long = System.currentTimeMillis()): String {
        val list = photos(ctx, h)
        if (list.isEmpty()) return ""
        return list[photoIndex(now, list.size)]
    }

    /** Which of [count] photos shows at [now]: the hours since 1970, around the set. */
    fun photoIndex(now: Long, count: Int): Int = Math.floorMod(now / 3_600_000L, count.toLong()).toInt()

    private fun sp(ctx: Context) = ctx.getSharedPreferences("imams", Context.MODE_PRIVATE)

    /** The imam of prayer [index] on [date], when the schedule has it. */
    fun imam(ctx: Context, h: Haram, date: LocalDate, index: Int): String? {
        val key = when (index) {
            PrayerCalculator.FAJR -> "fajr"
            PrayerCalculator.DHUHR -> "dhuhr"
            PrayerCalculator.ASR -> "asr"
            PrayerCalculator.MAGHRIB -> "maghrib"
            PrayerCalculator.ISHA -> "isha"
            else -> return null
        }
        val json = sp(ctx).getString("json", null) ?: return null
        return runCatching {
            JSONObject(json).optJSONObject(h.key)?.optJSONObject(date.toString())?.optString(key)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** Fetches today's and tomorrow's schedule of the mosque set in the settings, if it is a Haram. */
    fun refreshIfNeeded(ctx: Context) {
        if (due(ctx) == null) return
        val app = ctx.applicationContext
        Thread { fetchIfNeeded(app) }.apply { isDaemon = true }.start()
    }

    /** The same from a widget's redraw, where the app may have no network of its own ([WidgetDataJob]). */
    fun refreshFromWidget(ctx: Context) {
        if (due(ctx) != null) WidgetDataJob.schedule(ctx)
    }

    /** The mosque whose schedule is to be read again now, or null. */
    internal fun due(ctx: Context): Haram? {
        val h = haramOf(AppPrefs.mosqueName(ctx)) ?: return null
        val p = sp(ctx)
        val now = System.currentTimeMillis()
        val today = LocalDate.now(RIYADH)
        // Kept long only while it has today for this Haram.
        val hasToday = runCatching {
            JSONObject(p.getString("json", null) ?: "{}").optJSONObject(h.key)?.has(today.toString()) == true
        }.getOrDefault(false)
        val nearPrayer = runCatching { PrayerRepo.next(ctx).millis - now in 0..NEAR }.getOrDefault(false)
        val fresh = if (nearPrayer) TTL_NEAR else TTL
        if (hasToday && now - p.getLong("at_${h.key}", 0) in 0 until fresh) return null
        if (now - p.getLong("tried_${h.key}", 0) in 0 until minOf(RETRY, fresh)) return null
        return h
    }

    /** Blocking (off the main thread): reads the schedule when it is due, and redraws with it. */
    fun fetchIfNeeded(app: Context) {
        val h = due(app) ?: return
        if (!inFlight.compareAndSet(false, true)) return
        try {
            sp(app).edit().putLong("tried_${h.key}", System.currentTimeMillis()).apply()
            val today = LocalDate.now(RIYADH)
            val tomorrow = today.plusDays(1)
            val days = listOfNotNull(fetchDay(h, today), fetchDay(h, tomorrow)).filter { it.length() > 0 }
            if (days.isNotEmpty()) {
                val all = runCatching { JSONObject(sp(app).getString("json", null) ?: "{}") }.getOrDefault(JSONObject())
                all.put(h.key, merge(all.optJSONObject(h.key), days, listOf(today, tomorrow)))
                val editor = sp(app).edit().putString("json", all.toString())
                // Fresh only with today's names read now, not those kept from before.
                if (days.any { it.has(today.toString()) }) editor.putLong("at_${h.key}", System.currentTimeMillis())
                editor.apply()
                PrayerWidgetProvider.updateAll(app)
            }
        } finally {
            inFlight.set(false)
        }
        // The mosque changed while this request ran (it was held back by it): ask for the new one now.
        if (haramOf(AppPrefs.mosqueName(app)) != h) fetchIfNeeded(app)
    }

    /** The [kept] schedule's days of [dates], with the [fetched] ones over them (pure, tested). */
    internal fun merge(kept: JSONObject?, fetched: List<JSONObject>, dates: List<LocalDate>): JSONObject {
        val out = JSONObject()
        dates.forEach { d -> kept?.optJSONObject(d.toString())?.let { out.put(d.toString(), it) } }
        fetched.forEach { d -> d.keys().forEach { k -> out.put(k, d.getJSONObject(k)) } }
        return out
    }

    /** One Hijri day of the Presidency's schedule, as {date: {prayer: imam}}; null if unreachable. */
    private fun fetchDay(h: Haram, date: LocalDate): JSONObject? = runCatching {
        val (y, m, d) = hijri(date)
        val url = URL("$API?mosque=${h.api}&take=50&hijriYear=$y&hijriMonth=$m&hijriDay=$d")
        val c = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (c.responseCode !in 200..299) return null
            parse(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    /** The schedule's rows as {date: {prayer: imam}}, by the prayer's day in Makkah's time (pure, tested). */
    fun parse(text: String): JSONObject {
        val out = JSONObject()
        val rows = JSONArray(text)
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i)
            val prayer = r.optString("prayer")
            if (prayer !in PRAYERS || r.optBoolean("isExtra")) continue
            val imam = r.optJSONObject("imam") ?: continue
            val name = listOf(imam.optString("firstName"), imam.optString("lastName")).filter { it.isNotBlank() }.joinToString(" ").trim()
            if (name.isEmpty()) continue
            val day = Instant.parse(r.getString("datetimestampz")).atZone(RIYADH).toLocalDate().toString()
            val forDay = out.optJSONObject(day) ?: JSONObject().also { out.put(day, it) }
            forDay.put(prayer, name)
        }
        return out
    }

    /** Year, month and day by the Umm al-Qura calendar, as the schedule counts them. */
    private fun hijri(date: LocalDate): Triple<Int, Int, Int> {
        val cal = android.icu.util.Calendar.getInstance(android.icu.util.ULocale("en@calendar=islamic-umalqura"))
        cal.timeZone = android.icu.util.TimeZone.getTimeZone(RIYADH.id)
        cal.timeInMillis = date.atTime(12, 0).atZone(RIYADH).toInstant().toEpochMilli()
        return Triple(cal.get(android.icu.util.Calendar.YEAR), cal.get(android.icu.util.Calendar.MONTH) + 1, cal.get(android.icu.util.Calendar.DAY_OF_MONTH))
    }
}
