package com.adhan.widget

import android.content.Context
import java.time.ZoneId

data class City(val name: String, val lat: Double, val lng: Double, val zone: String, val region: String = "", val pop: Int = 0)

data class LocationInfo(val name: String, val lat: Double, val lng: Double, val zoneId: ZoneId)

object Cities {
    /** The main cities, listed first. */
    private val main = listOf(
        City(t("الرياض"), 24.7136, 46.6753, "Asia/Riyadh"),
        City(t("الخرج"), 24.1556, 47.3120, "Asia/Riyadh"),
        City(t("مكة المكرمة"), 21.4225, 39.8262, "Asia/Riyadh"),
        City(t("المدينة المنورة"), 24.4672, 39.6024, "Asia/Riyadh"),
        City(t("جدة"), 21.5433, 39.1728, "Asia/Riyadh"),
        City(t("الدمام"), 26.4207, 50.0888, "Asia/Riyadh"),
        City(t("الخبر"), 26.2172, 50.1971, "Asia/Riyadh"),
        City(t("الأحساء"), 25.3833, 49.5833, "Asia/Riyadh"),
        City(t("الجبيل"), 27.0046, 49.6460, "Asia/Riyadh"),
        City(t("الجبيل الصناعية"), 27.0300, 49.5800, "Asia/Riyadh"),
        City(t("رأس تنورة"), 26.6436, 50.1594, "Asia/Riyadh"),
        City(t("الطائف"), 21.2703, 40.4158, "Asia/Riyadh"),
        City(t("أبها"), 18.2164, 42.5053, "Asia/Riyadh"),
        City(t("خميس مشيط"), 18.3000, 42.7333, "Asia/Riyadh"),
        City(t("الباحة"), 20.0129, 41.4677, "Asia/Riyadh"),
        City(t("جيزان"), 16.8892, 42.5511, "Asia/Riyadh"),
        City(t("فيفاء"), 17.2500, 43.1000, "Asia/Riyadh"),
        City(t("نجران"), 17.5656, 44.2289, "Asia/Riyadh"),
        City(t("تبوك"), 28.3835, 36.5662, "Asia/Riyadh"),
        City(t("ينبع"), 24.0895, 38.0618, "Asia/Riyadh"),
        City(t("بريدة"), 26.3260, 43.9750, "Asia/Riyadh"),
        City(t("حائل"), 27.5114, 41.7208, "Asia/Riyadh"),
        City(t("عرعر"), 30.9753, 41.0381, "Asia/Riyadh"),
        City(t("سكاكا"), 29.9697, 40.2064, "Asia/Riyadh"),
    )

    /** Region of each main city (some are spelled differently in the governorate list). */
    private val mainRegions = mapOf(
        t("الرياض") to t("منطقة الرياض"), t("الخرج") to t("منطقة الرياض"),
        t("مكة المكرمة") to t("منطقة مكة المكرمة"), t("جدة") to t("منطقة مكة المكرمة"), t("الطائف") to t("منطقة مكة المكرمة"),
        t("المدينة المنورة") to t("منطقة المدينة المنورة"), t("ينبع") to t("منطقة المدينة المنورة"),
        t("الدمام") to t("المنطقة الشرقية"), t("الخبر") to t("المنطقة الشرقية"), t("الأحساء") to t("المنطقة الشرقية"),
        t("الجبيل") to t("المنطقة الشرقية"), t("الجبيل الصناعية") to t("المنطقة الشرقية"), t("رأس تنورة") to t("المنطقة الشرقية"),
        t("أبها") to t("منطقة عسير"), t("خميس مشيط") to t("منطقة عسير"), t("الباحة") to t("منطقة الباحة"),
        t("جيزان") to t("منطقة جازان"), t("فيفاء") to t("منطقة جازان"), t("نجران") to t("منطقة نجران"), t("تبوك") to t("منطقة تبوك"),
        t("بريدة") to t("منطقة القصيم"), t("حائل") to t("منطقة حائل"), t("عرعر") to t("منطقة الحدود الشمالية"), t("سكاكا") to t("منطقة الجوف"),
    )

    /** Governorate names already in the main list under another spelling. */
    private val sameAsMain = setOf(t("جازان"))

    /** Main cities first, then every other governorate by region. Each knows its region. */
    private val saudi: List<City> = run {
        val byName = Governorates.all.associateBy { it.name }
        val mains = main.map { c -> c.copy(region = mainRegions[c.name] ?: byName[c.name]?.region.orEmpty()) }
        mains + Governorates.all.filter { g -> g.name !in sameAsMain && mains.none { it.name == g.name } }
    }

    /** The Saudi list, then the cities of the other countries (read on first use, [loadWorld]). */
    val list: List<City>
        get() = full ?: (saudi + byCountry(world())).also { if (worldCities != null) full = it }

    /** By country, the biggest first: only the picker and the search need the order, so the app's start doesn't wait for it. */
    private fun byCountry(cities: List<City>): List<City> {
        val collator = java.text.Collator.getInstance(L.locale)
        return cities.sortedWith(compareBy<City, String>(collator) { it.region }.thenByDescending { it.pop })
    }

    @Volatile
    private var full: List<City>? = null

    /** The world cities, once read; empty before [loadWorld] (unit tests). */
    @Volatile
    private var worldCities: List<City>? = null

    @Volatile
    private var appCtx: Context? = null

    /**
     * Starts reading the world cities in the background (at app start, so that whatever needs
     * them first, often the main thread, rarely waits). A saved place an older version (or a
     * backup of one) left wrong is put right here too, with the widgets and alarms after it.
     */
    fun loadWorld(ctx: Context) {
        val app = ctx.applicationContext
        appCtx = app
        val moved = AppPrefs.moveCorrected(app)
        kotlin.concurrent.thread(name = "Cities") {
            world()
            if (AppPrefs.fitZones(app) || moved) {
                PrayerWidgetProvider.timesChanged(app, now = true)
                AlertScheduler.scheduleNext(app)
            }
        }
    }

    private class Correction(val lat: Double, val lng: Double, val newLat: Double, val newLng: Double)

    /** Listed places whose coordinates were corrected: the old ones, exactly as listed then, and the new. */
    private val corrections = listOf(
        Correction(21.2539, 41.8675, 21.2572, 42.8502),  // رنية
        Correction(17.6667, 45.25, 17.5499, 44.7411),  // خباش
    )

    private class ZoneCorrection(val lat: Double, val lng: Double, val zone: String, val right: String)

    /** Listed cities that had another city's time zone: where, the zone listed then, and theirs. */
    private val zoneCorrections = listOf(
        ZoneCorrection(-16.6806, -49.2564, "America/Campo_Grande", "America/Sao_Paulo"),  // Goiânia
        ZoneCorrection(51.0475, -114.0625, "America/Creston", "America/Edmonton"),  // Calgary
        ZoneCorrection(-5.8961, 22.4167, "Africa/Kinshasa", "Africa/Lubumbashi"),  // Kananga
        ZoneCorrection(0.5153, 25.1911, "Africa/Kinshasa", "Africa/Lubumbashi"),  // Kisangani
        ZoneCorrection(-6.4167, 20.8, "Africa/Kinshasa", "Africa/Lubumbashi"),  // Tshikapa
        ZoneCorrection(-3.6967, 128.1783, "Asia/Makassar", "Asia/Jayapura"),  // Ambon
        ZoneCorrection(55.7908, 49.1144, "Europe/Ulyanovsk", "Europe/Moscow"),  // Kazan
        ZoneCorrection(56.3269, 44.0075, "Europe/Ulyanovsk", "Europe/Moscow"),  // Nizhny Novgorod
        ZoneCorrection(46.4842, 30.7325, "Europe/Simferopol", "Europe/Kiev"),  // Odesa
        ZoneCorrection(31.7394, -106.4869, "America/Phoenix", "America/Denver"),  // El Paso–Juárez
        ZoneCorrection(32.7792, -96.8089, "America/Denver", "America/Chicago"),  // Dallas
    )

    /** Where the listed place once at exactly [lat], [lng] is now; null for any other place. */
    internal fun corrected(lat: Double, lng: Double): Pair<Double, Double>? =
        corrections.firstOrNull { it.lat == lat && it.lng == lng }?.let { it.newLat to it.newLng }

    /**
     * [zone] for a place at [lat], [lng], or the nearest listed city's where [zone] can't be right:
     * a listed city is right there, its country doesn't use [zone], and every listed city that does
     * is far away. A zone of no listed city can't be judged: it stays.
     */
    internal fun fittingZone(lat: Double, lng: Double, zone: String): String {
        zoneCorrections.firstOrNull { it.lat == lat && it.lng == lng && it.zone == zone }?.let { return it.right }
        val all = saudi + world()
        fun km(c: City) = TimeAdjust.distanceKm(lat, lng, c.lat, c.lng)
        val near = all.filter { km(it) <= 50 }
        val nearest = near.minByOrNull(::km) ?: return zone
        val users = all.filter { it.zone == zone }
        if (users.isEmpty() || users.any { u -> near.any { it.region == u.region } || km(u) <= 500 }) return zone
        return nearest.zone
    }

    /** The world cities: read now if the background reading hasn't finished (it waits for it then). */
    private fun world(): List<City> {
        worldCities?.let { return it }
        val ctx = appCtx ?: return emptyList()
        synchronized(this) {
            worldCities?.let { return it }
            return readWorld(ctx).also { worldCities = it }
        }
    }

    /**
     * Reads the world cities (assets/places/world.json, made by art/make_world_places.py from
     * Wikidata): their names in the app's language, English where Wikidata has none, and the
     * country as the region, by country.
     */
    private fun readWorld(ctx: Context): List<City> {
        return runCatching {
            val arr = org.json.JSONArray(ctx.assets.open("places/world.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
            fun label(o: org.json.JSONObject) = o.optString(L.lang).ifEmpty { o.optString("en") }
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                City(label(o.getJSONObject("name")), o.getDouble("lat"), o.getDouble("lng"), o.getString("zone"),
                    label(o.getJSONObject("country")), o.optInt("pop"))
            }
        }.getOrDefault(emptyList()).filter { c -> runCatching { ZoneId.of(c.zone) }.isSuccess }
    }

    /**
     * Where the app starts before a city is chosen: Riyadh in Saudi Arabia, elsewhere the
     * biggest listed city in the phone's time zone (so the method, Asr and times are that
     * country's from the first launch), or Riyadh when none is.
     */
    /** The list with the cities of the phone's country first (outside Saudi Arabia). */
    fun forPicker(zone: String = java.time.ZoneId.systemDefault().id): List<City> {
        val country = startCity(zone)?.region ?: return list
        val home = list.filter { it.region == country }
        return home + list.filter { it.region != country }
    }

    fun startCity(zone: String): City? =
        if (zone == "Asia/Riyadh") null else world().filter { it.zone == zone }.maxByOrNull { it.pop }

    /** The listed city at [lat], [lng] in the app's language: the Saudi list first, so it needn't wait for the world list. */
    fun nameAt(lat: Double, lng: Double): String? {
        fun at(c: City) = kotlin.math.abs(c.lat - lat) < 1e-4 && kotlin.math.abs(c.lng - lng) < 1e-4
        return (saudi.firstOrNull(::at) ?: world().firstOrNull(::at))?.name
    }

    /** Letters that are often typed either way (أ/ا, ة/ه, ى/ي), for search. */
    fun normalize(t: String) = t.replace(Regex("[أإآٱ]"), "ا").replace('ة', 'ه').replace('ى', 'ي').trim().lowercase()

    /** [t] for comparing whole names: no accents or vowel marks, spaces, hyphens or apostrophes. */
    private fun nameKey(t: String) = normalize(
        java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), ""),
    ).replace(Regex("[\\s\\-'’‘ʻʼ.ـ]"), "")

    /** Names people write that no list has, by [nameKey], with the Arabic name they mean. */
    private val otherNames = mapOf(
        "مكه" to "مكة المكرمة", "mecca" to "مكة المكرمة", "makkahalmukarramah" to "مكة المكرمة",
        "المدينه" to "المدينة المنورة", "medina" to "المدينة المنورة", "almadinah" to "المدينة المنورة",
        "almadinahalmunawwarah" to "المدينة المنورة",
    )

    /**
     * The listed cities whose whole name is [query], in Arabic, English or the app's language,
     * whichever it runs in: never a part of a name. «name, country» keeps to that country. One
     * city listed twice (its centre and its metropolis) is given once, the bigger; several means
     * really different places.
     */
    fun named(ctx: Context, query: String): List<City> {
        val parts = query.split(',', '،', limit = 2)
        val name = nameKey(parts[0])
        val country = parts.getOrNull(1)?.let(::nameKey).orEmpty()
        if (name.isEmpty()) return emptyList()
        fun read(path: String) = ctx.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
        // The Saudi names are written in Arabic in the code; English has every one of them.
        val phrases = runCatching {
            val en = org.json.JSONObject(read("i18n/en.json"))
            en.keys().asSequence().associateWith { en.getString(it) }
        }.getOrDefault(emptyMap())
        fun said(key: String) = phrases.filter { (ar, en) -> nameKey(ar) == key || nameKey(en) == key }.keys.map { nameKey(t(it)) } + key
        val names = said(name) + listOfNotNull(otherNames[name]?.let { nameKey(t(it)) })
        val regions = if (country.isEmpty()) emptyList() else said(country)
        val kingdom = country in listOf("السعوديه", "المملكهالعربيهالسعوديه", "saudiarabia", "ksa", "sa")
        val home = saudi.filter { nameKey(it.name) in names && (country.isEmpty() || kingdom || nameKey(it.region) in regions) }
        val abroad = runCatching {
            val arr = org.json.JSONArray(read("places/world.json"))
            fun has(o: org.json.JSONObject, key: String) = listOf("ar", "en", L.lang).any { nameKey(o.optString(it)) == key }
            fun label(o: org.json.JSONObject) = o.optString(L.lang).ifEmpty { o.optString("en") }
            (0 until arr.length()).map(arr::getJSONObject)
                .filter { has(it.getJSONObject("name"), name) && (country.isEmpty() || has(it.getJSONObject("country"), country)) }
                .map {
                    City(label(it.getJSONObject("name")), it.getDouble("lat"), it.getDouble("lng"), it.getString("zone"),
                        label(it.getJSONObject("country")), it.optInt("pop"))
                }
        }.getOrDefault(emptyList()).filter { c -> runCatching { ZoneId.of(c.zone) }.isSuccess }  // an old phone lacks the newest zones
        val out = mutableListOf<City>()
        for (c in home + abroad.sortedByDescending { it.pop }) {
            if (out.none { TimeAdjust.distanceKm(it.lat, it.lng, c.lat, c.lng) < 100 }) out += c
        }
        return out
    }

    /** Cities whose name or region contains [query]. */
    fun search(query: String): List<City> {
        val q = normalize(query)
        return list.filter { normalize(it.name).contains(q) || normalize(it.region).contains(q) }
    }
}

/** App-wide settings shared by every widget. */
object AppPrefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    fun hasChosenLocation(ctx: Context): Boolean {
        val p = sp(ctx)
        return p.getString("lat", null)?.toDoubleOrNull() != null &&
            p.getString("lng", null)?.toDoubleOrNull() != null
    }

    fun location(ctx: Context): LocationInfo {
        val p = sp(ctx)
        val zone = p.getString("zone", null)
            ?.let { runCatching { ZoneId.of(it) }.getOrNull() }
            ?: ZoneId.systemDefault()
        if (p.getString("lat", null) == null) {
            Cities.startCity(zone.id)?.let { c -> return LocationInfo(c.name, c.lat, c.lng, ZoneId.of(c.zone)) }
            // The phone's zone has no city in the list (e.g. Pacific/Guam): Riyadh, with Riyadh's
            // own time, never its coordinates with another zone's clock. Home marks it «افتراضية».
            return LocationInfo(listedName(24.7136, 46.6753) ?: t("الرياض"), 24.7136, 46.6753, ZoneId.of("Asia/Riyadh"))
        }
        val lat = p.getString("lat", null)?.toDoubleOrNull() ?: 24.7136
        val lng = p.getString("lng", null)?.toDoubleOrNull() ?: 46.6753
        return LocationInfo(
            name = listedName(lat, lng) ?: p.getString("city", null) ?: t("الرياض"),
            lat = lat,
            lng = lng,
            zoneId = zone,
        )
    }

    /**
     * A city from the app's lists is shown in the app's current language (it was saved in the
     * language of the day it was picked); a place found by GPS keeps the name it was given.
     */
    private fun listedName(lat: Double, lng: Double): String? = Cities.nameAt(lat, lng)

    /** [zone] null = follow the phone's time zone (used for GPS locations). */
    fun setLocation(ctx: Context, name: String, lat: Double, lng: Double, zone: String?) {
        // Another city, not the same one moved a little: its adhan is a new one ([AlertPlan.withMoved]).
        val before = location(ctx)
        if (TimeAdjust.distanceKm(before.lat, before.lng, lat, lng) > OTHER_CITY_KM) AlertPrefs.setPlaceChanged(ctx)
        synchronized(PLACE_LOCK) {
            sp(ctx).edit()
                .putString("city", name)
                .putString("lat", lat.toString())
                .putString("lng", lng.toString())
                // Found by GPS: the zone it was found in, for when the phone has left it ([homeCity]).
                .apply { if (zone == null) remove("zone").putString("found_zone", ZoneId.systemDefault().id) else putString("zone", zone).remove("found_zone") }
                .apply()
        }
        WearLink.push(ctx)
    }

    /** One change of the saved places at a time: the app, a widget's tap, the corrections at start. */
    private val PLACE_LOCK = Any()

    /** Home as a city to keep: with the zone of where it is, not of where the phone has gone since. */
    fun homeCity(ctx: Context): City {
        val home = location(ctx)
        val zone = sp(ctx).getString("found_zone", null) ?: home.zoneId.id
        return City(home.name, home.lat, home.lng, Cities.fittingZone(home.lat, home.lng, zone))
    }

    /** The travel city becomes home and home the travel city; false when there is none. */
    fun swapTravel(ctx: Context): Boolean = synchronized(PLACE_LOCK) {
        if (travel(ctx) == null) return false
        fitZones(ctx)
        val away = travel(ctx) ?: return false
        val home = homeCity(ctx)
        setLocation(ctx, away.name, away.lat, away.lng, away.zoneId.id)
        setTravel(ctx, home)
        true
    }

    /** The saved point of home (prefix "") or the travel city ("travel_"). */
    private fun savedPoint(ctx: Context, prefix: String): Pair<Double, Double>? {
        val lat = sp(ctx).getString(prefix + "lat", null)?.toDoubleOrNull() ?: return null
        val lng = sp(ctx).getString(prefix + "lng", null)?.toDoubleOrNull() ?: return null
        return lat to lng
    }

    /**
     * Moves home and the travel city to a listed place's corrected coordinates ([Cities.corrected]);
     * true if either was. The user's own minutes stay behind ([TimeAdjust]): they made up for the wrong ones.
     */
    internal fun moveCorrected(ctx: Context): Boolean = synchronized(PLACE_LOCK) {
        var moved = false
        for (prefix in listOf("", "travel_")) {
            val (lat, lng) = savedPoint(ctx, prefix) ?: continue
            val to = Cities.corrected(lat, lng) ?: continue
            sp(ctx).edit().putString(prefix + "lat", to.first.toString()).putString(prefix + "lng", to.second.toString()).apply()
            moved = true
        }
        moved
    }

    /**
     * Older versions could save a place with the zone the phone was in on a trip: put right where
     * that is certain ([Cities.fittingZone]); true if any was.
     */
    internal fun fitZones(ctx: Context): Boolean = synchronized(PLACE_LOCK) {
        val p = sp(ctx)
        // Found by GPS before its zone was kept.
        if (p.contains("lat") && !p.contains("zone") && !p.contains("found_zone")) {
            p.edit().putString("found_zone", ZoneId.systemDefault().id).apply()
        }
        var fixed = false
        for (prefix in listOf("", "travel_")) {
            val (lat, lng) = savedPoint(ctx, prefix) ?: continue
            val zone = p.getString(prefix + "zone", null) ?: continue
            val right = Cities.fittingZone(lat, lng, zone)
            if (right == zone) continue
            p.edit().putString(prefix + "zone", right).apply()
            fixed = true
        }
        fixed
    }

    internal const val OTHER_CITY_KM = 50.0

    // ---- second, travel city (multi-city and travel-mode widgets) ----

    fun travel(ctx: Context): LocationInfo? {
        val p = sp(ctx)
        val name = p.getString("travel_city", null) ?: return null
        val lat = p.getString("travel_lat", null)?.toDoubleOrNull() ?: return null
        val lng = p.getString("travel_lng", null)?.toDoubleOrNull() ?: return null
        return LocationInfo(
            name = listedName(lat, lng) ?: name,
            lat = lat,
            lng = lng,
            zoneId = p.getString("travel_zone", null)?.let { runCatching { ZoneId.of(it) }.getOrNull() }
                ?: ZoneId.systemDefault(),
        )
    }

    fun setTravel(ctx: Context, city: City) {
        synchronized(PLACE_LOCK) {
            sp(ctx).edit()
                .putString("travel_city", city.name)
                .putString("travel_lat", city.lat.toString())
                .putString("travel_lng", city.lng.toString())
                .putString("travel_zone", city.zone)
                .apply()
        }
    }

    fun clearTravel(ctx: Context) {
        sp(ctx).edit()
            .remove("travel_city").remove("travel_lat").remove("travel_lng").remove("travel_zone")
            .apply()
    }

    fun mosqueName(ctx: Context): String = sp(ctx).getString("mosque_name", "").orEmpty()
    fun setMosqueName(ctx: Context, name: String) =
        sp(ctx).edit().putString("mosque_name", name.trim().take(60)).apply()

    fun use24h(ctx: Context) = sp(ctx).getBoolean("24h", false)
    fun setUse24h(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("24h", v).apply()

    /**
     * What a tap on a widget opens: [TAP_HOME] the app's home page, [TAP_WIDGET] that widget's
     * settings, [TAP_NONE] nothing (its own buttons — next dhikr, tasbeeh, logging — still work).
     */
    fun widgetTap(ctx: Context) = sp(ctx).getInt("widget_tap", TAP_HOME)
    fun setWidgetTap(ctx: Context, v: Int) = sp(ctx).edit().putInt("widget_tap", v).apply()
    const val TAP_HOME = 0
    const val TAP_WIDGET = 1
    const val TAP_NONE = 2

    fun legacyWidgetCompatibility(ctx: Context) = sp(ctx).getBoolean("legacy_widget_compatibility", false)
    fun setLegacyWidgetCompatibility(ctx: Context, enabled: Boolean) =
        sp(ctx).edit().putBoolean("legacy_widget_compatibility", enabled).apply()

    const val THEME_SYSTEM = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    fun theme(ctx: Context) = sp(ctx).getInt("theme", THEME_SYSTEM)
    fun setTheme(ctx: Context, v: Int) = sp(ctx).edit().putInt("theme", v).apply()
    fun darkGold(ctx: Context) = sp(ctx).getBoolean("dark_gold", true)

    /** How the home page's «أوقات اليوم» is laid out (the «المظهر» dialog). */
    const val TODAY_ROWS = 0
    const val TODAY_LIST = 1
    const val TODAY_GRID = 2
    const val TODAY_STRIP = 3
    fun todayStyle(ctx: Context) = sp(ctx).getInt("today_style", TODAY_ROWS).coerceIn(TODAY_ROWS, TODAY_STRIP)
    fun setTodayStyle(ctx: Context, v: Int) = sp(ctx).edit().putInt("today_style", v).apply()

    /** The colour of «أوقات اليوم»'s cards: [TodayColors.DEFAULT] keeps the theme's own. */
    fun todayColor(ctx: Context): String = sp(ctx).getString("today_color", null) ?: TodayColors.DEFAULT
    fun setTodayColor(ctx: Context, v: String) = sp(ctx).edit().putString("today_color", v).apply()

    /** The dark colours: purple, gold (the old «dark_gold» switch) or navy. */
    const val DARK_PURPLE = "purple"
    const val DARK_GOLD = "gold"
    const val DARK_NAVY = "navy"
    fun darkStyle(ctx: Context): String =
        sp(ctx).getString("dark_style", null) ?: if (darkGold(ctx)) DARK_GOLD else DARK_PURPLE
    fun setDarkStyle(ctx: Context, v: String) =
        sp(ctx).edit().putString("dark_style", v).putBoolean("dark_gold", v != DARK_PURPLE).apply()

    /** The light colours: the classic cream, or warm ivory. */
    const val LIGHT_CLASSIC = "classic"
    const val LIGHT_IVORY = "ivory"
    fun lightStyle(ctx: Context): String = sp(ctx).getString("light_style", LIGHT_CLASSIC) ?: LIGHT_CLASSIC
    fun setLightStyle(ctx: Context, v: String) = sp(ctx).edit().putString("light_style", v).apply()
}
