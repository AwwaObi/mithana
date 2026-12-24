package com.adhan.widget

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Live weather on Home and weather-enabled widgets. Prayer times stay offline; the weather asks
 * Open-Meteo for the current temperature and condition, renews it every half hour, and redraws
 * the widgets when it arrives. Network failure simply leaves the card showing «—°».
 */
object WeatherRepo {
    data class Report(val temp: Int, val code: Int, val label: String, val lat: Double, val lng: Double, val at: Long)

    /** Under the half hour between the widgets' redraws, so each of them finds it due (and not only every other one). */
    internal const val TTL = 25 * 60_000L
    private const val RETRY = 10 * 60_000L
    private val inFlight = AtomicBoolean(false)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE)

    /** Older than this, a report is no longer shown as the weather now (e.g. no internet for hours). */
    internal const val MAX_AGE = 3 * 60 * 60_000L

    /**
     * Whether a report made at [at] may still be shown at [now]: not older than [MAX_AGE], and not
     * from the future (made while the clock was ahead, then set back: it would never be renewed).
     */
    internal fun showable(at: Long, now: Long) = at > 0 && at <= now + 5 * 60_000L && now - at <= MAX_AGE

    /** Set by the home screen while it shows: told (off the main thread) when new weather is saved. */
    @Volatile var onUpdate: (() -> Unit)? = null

    fun cached(ctx: Context): Report? {
        val p = sp(ctx)
        val at = p.getLong("at", 0)
        if (!showable(at, System.currentTimeMillis())) return null
        val loc = AppPrefs.location(ctx)
        val lat = p.getString("lat", null)?.toDoubleOrNull() ?: return null
        val lng = p.getString("lng", null)?.toDoubleOrNull() ?: return null
        // Same one-decimal cell as asked for, so another place asks for its own weather at once; or a
        // few hundred metres off (a position wobbling across a cell's edge keeps its weather).
        val sameCell = coord(lat) == coord(loc.lat) && coord(lng) == coord(loc.lng)
        val near = Math.abs(lat - loc.lat) <= 0.02 && Math.abs(lng - loc.lng) <= 0.02
        if (!sameCell && !near) return null
        return Report(
            p.getInt("temp", 0), p.getInt("code", 0),
            label(p.getInt("code", 0)),  // from the code: it follows the app's language
            lat, lng, at,
        )
    }

    /**
     * A coordinate as it leaves the phone: one decimal (about 11 km), an approximate location under
     * Google Play's rules (coarser than 3 km²). The Data Safety form relies on it (WeatherRepoTest).
     */
    internal fun coord(d: Double): String = "%.1f".format(java.util.Locale.ROOT, d)

    /** The place as the weather asks for it (one decimal, about 11 km: approximate location only). */
    private fun placeKey(loc: LocationInfo) =
        "${coord(loc.lat)},${coord(loc.lng)}"

    /**
     * Starts one background request if the card is placed and its cache is stale. The wait
     * between tries is for the same place only: a new city asks for its weather at once.
     */
    fun refreshIfNeeded(ctx: Context) {
        if (due(ctx) == null) return
        val app = ctx.applicationContext
        Thread { fetchIfNeeded(app) }.apply { isDaemon = true }.start()
    }

    /** The same from a widget's redraw, where the app may have no network of its own ([WidgetDataJob]). */
    fun refreshFromWidget(ctx: Context) {
        if (due(ctx) != null) WidgetDataJob.schedule(ctx)
    }

    /** The place whose weather is to be asked for now, or null when what is kept is fresh or was just asked for. */
    private fun due(ctx: Context): LocationInfo? {
        val p = sp(ctx)
        val now = System.currentTimeMillis()
        if (now - p.getLong("at", 0) < TTL && cached(ctx) != null) return null
        val loc = AppPrefs.location(ctx)
        // A try «in the future» was made while the clock was ahead: it holds nothing back.
        if (now - p.getLong("tried", 0) in 0 until RETRY && p.getString("tried_place", null) == placeKey(loc)) return null
        return loc
    }

    /** Blocking (off the main thread): asks for the weather when it is due, and redraws with it. */
    fun fetchIfNeeded(app: Context) {
        val loc = due(app) ?: return
        if (!inFlight.compareAndSet(false, true)) return
        try {
            sp(app).edit().putLong("tried", System.currentTimeMillis()).putString("tried_place", placeKey(loc)).apply()
            fetch(loc)?.let { report ->
                sp(app).edit()
                    .putInt("temp", report.temp)
                    .putInt("code", report.code)
                    .putString("lat", loc.lat.toString())
                    .putString("lng", loc.lng.toString())
                    .putLong("at", report.at)
                    .apply()
                PrayerWidgetProvider.updateAll(app)
                runCatching { onUpdate?.invoke() }
            }
        } finally {
            inFlight.set(false)
        }
        // The city changed while this request ran (it was held back by it): ask for the new one now.
        if (placeKey(AppPrefs.location(app)) != placeKey(loc)) fetchIfNeeded(app)
    }

    /** The request for [loc]'s weather: only [coord]-rounded coordinates go in it (WeatherRepoTest). */
    internal fun url(loc: LocationInfo): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${coord(loc.lat)}&longitude=${coord(loc.lng)}" +
            "&current=temperature_2m,weather_code&timezone=auto"

    private fun fetch(loc: LocationInfo): Report? = runCatching {
        // One decimal (about 11 km, see [url]) is all the weather needs, and keeps what leaves the phone an
        // approximate location (coarser than Google Play's 3 km² line); the exact spot stays here.
        val url = URL(url(loc))
        val c = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (c.responseCode !in 200..299) return null
            val root = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val cur = root.getJSONObject("current")
            val temp = Math.round(cur.getDouble("temperature_2m")).toInt()
            val code = cur.getInt("weather_code")
            Report(temp, code, label(code), loc.lat, loc.lng, System.currentTimeMillis())
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    fun label(code: Int): String = when (code) {
        0 -> t("صحو")
        1, 2 -> t("غائم جزئياً")
        3 -> t("غائم")
        45, 48 -> t("ضباب")
        in 51..57 -> t("رذاذ")
        in 61..67 -> t("مطر")
        in 71..77, 85, 86 -> t("ثلج")
        in 80..82 -> t("زخات مطر")
        in 95..99 -> t("عواصف رعدية")
        else -> t("سماء متغيرة")
    }

    /**
     * The condition's icon (the Google weather set from the Naqsh preset, drawn to PNG): day or
     * night by the sun at this place now. Used where a picture fits; one-line texts keep [emoji].
     */
    fun icon(ctx: Context, code: Int, now: Long = System.currentTimeMillis()): Int {
        val sun = PrayerRepo.sunTimes(ctx, PrayerRepo.today(ctx))
        val night = sun != null && (now < sun.first || now > sun.second)
        return when (code) {
            0 -> if (night) R.drawable.weather_clear_night else R.drawable.weather_clear_day
            1, 2 -> if (night) R.drawable.weather_partly_cloudy_night else R.drawable.weather_partly_cloudy_day
            3 -> R.drawable.weather_cloudy
            45, 48 -> R.drawable.weather_haze_fog_dust_smoke
            in 51..55 -> R.drawable.weather_drizzle
            56, 57, 66, 67 -> R.drawable.weather_mixed_rain_snow
            61, 63 -> R.drawable.weather_showers
            65, 82 -> R.drawable.weather_heavy_showers
            in 71..75, 85, 86 -> R.drawable.weather_snow
            77 -> R.drawable.weather_sleet_hail
            80, 81 -> if (night) R.drawable.weather_scattered_showers_night else R.drawable.weather_scattered_showers_day
            in 95..99 -> R.drawable.weather_thunderstorms
            else -> R.drawable.weather_na
        }
    }

    /** [emoji], with the moon for a clear or partly clear sky at night. */
    fun emoji(ctx: Context, code: Int, now: Long = System.currentTimeMillis()): String {
        val sun = PrayerRepo.sunTimes(ctx, PrayerRepo.today(ctx))
        val night = sun != null && (now < sun.first || now > sun.second)
        return when {
            night && code == 0 -> "🌙"
            night && code in 1..2 -> "☁️"
            else -> emoji(code)
        }
    }

    /** A compact emoji for the condition; shown beside the temperature in every widget. */
    fun emoji(code: Int): String = when (code) {
        0 -> "☀️"
        1, 2 -> "🌤️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..57 -> "🌦️"
        in 61..67 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 80..82 -> "🌦️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }

    /** A calm accent for the condition; heat and rain are the only stronger shifts. */
    fun accent(code: Int, temp: Int): Int = when {
        code in 95..99 -> 0xFF8C6A9A.toInt()
        code in 51..82 -> 0xFF5F7F91.toInt()
        temp >= 40 -> 0xFFB06A3A.toInt()
        code == 0 -> 0xFFB08A3E.toInt()
        else -> 0xFF8A806B.toInt()
    }
}
