package com.adhan.widget

import android.content.Context
import android.net.Uri

/**
 * «أوامر مِئذنة»: changes and places an AI assistant (or any link) asks for, as
 * `https://awwaobi.github.io/mithana/do#v=1&key=value&…`.
 *
 * The part after `#` never reaches a server. Its keys are a public, versioned format
 * (docs/assistant.html): they are mapped here to the app's own settings, so renaming anything
 * inside the app never breaks a link an assistant wrote. A key or value not understood is left
 * out and listed, never guessed.
 *
 * What a command may do depends on its [Level]: places open at once; looks apply at once with an
 * undo; alerts, the language and anything that moves the times wait for the user's «طبّق».
 */
object Commands {
    const val VERSION = 1
    const val HOST = "awwaobi.github.io"
    const val PATH = "/mithana/do"

    /** Longer than any real command; a bigger link is refused whole. */
    const val MAX_LENGTH = 4000
    const val MAX_PAIRS = 80

    /** How carefully a command is applied, least to most. */
    enum class Level { OPEN, LOOK, ALERT, TIMES }

    /** The public names of the six times, in the calculator's order. */
    val PRAYERS = listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha")

    /** One understood command. [key] and [value] are as written in the link. */
    sealed class Action(val key: String, val value: String, val level: Level) {
        class Open(val target: String, val sura: Int?) : Action("open", target, Level.OPEN)
        class Theme(v: String, val mode: Int) : Action("theme", v, Level.LOOK)
        class LightStyle(v: String) : Action("light", v, Level.LOOK)
        class DarkStyle(v: String) : Action("dark", v, Level.LOOK)
        class Font(v: String) : Action("font", v, Level.LOOK)
        class Digits(v: String, val arabic: Boolean) : Action("digits", v, Level.LOOK)
        class Clock(v: String, val h24: Boolean) : Action("clock", v, Level.LOOK)
        class Today(v: String, val style: Int) : Action("today", v, Level.LOOK)
        class Cards(v: String) : Action("cards", v, Level.LOOK)
        /** [choice] as the settings count it: 0 = the phone's language. Restarts the app. */
        class Language(v: String, val choice: Int) : Action("lang", v, Level.ALERT)

        class AdhanAll(v: String, val on: Boolean) : Action("adhan", v, Level.ALERT)
        class AdhanPrayer(k: String, v: String, val prayer: Int, val on: Boolean) : Action(k, v, Level.ALERT)
        /** [slot] = [AlertPrefs.MAIN] or a time; [type] an AlertPrefs.SOUND_…; [builtin] its key. */
        class Sound(k: String, v: String, val slot: Int, val type: Int, val builtin: String?) : Action(k, v, Level.ALERT)
        class Length(k: String, v: String, val slot: Int, val full: Boolean) : Action(k, v, Level.ALERT)
        class Reminders(v: String, val on: Boolean) : Action("reminders", v, Level.ALERT)
        /** [minutes] null = off. */
        class Reminder(k: String, v: String, val prayer: Int, val minutes: Int?) : Action(k, v, Level.ALERT)
        class Iqama(v: String, val on: Boolean) : Action("iqama", v, Level.ALERT)
        class IqamaMinutes(k: String, v: String, val prayer: Int, val minutes: Int) : Action(k, v, Level.ALERT)
        class Vibrate(v: String, val on: Boolean) : Action("vibrate", v, Level.ALERT)
        /** «قبل خروج وقت الصلاة»; [minutes] null = off. */
        class End(v: String, val minutes: Int?) : Action("end", v, Level.ALERT)
        /** «تذكير بتسجيل الصلاة»; [minutes] null = off. */
        class Check(v: String, val minutes: Int?) : Action("check", v, Level.ALERT)

        class CityName(v: String) : Action("city", v, Level.TIMES)
        /** [method] null = automatic. */
        class Method(v: String, val method: CalcMethod?) : Action("method", v, Level.TIMES)
        class Adjust(k: String, v: String, val prayer: Int, val minutes: Int) : Action(k, v, Level.TIMES)
        class HijriOffset(v: String, val days: Int) : Action("hijri", v, Level.TIMES)
    }

    /** A link read: what it asks for, and what was left out ([ignored], as written). */
    data class Parsed(val actions: List<Action>, val ignored: List<String>, val newer: Boolean) {
        val level: Level? get() = actions.maxOfOrNull { it.level }
        val isEmpty get() = actions.isEmpty()
    }

    /** The command part of a link to the app's page, or null for any other link. */
    fun fragmentOf(uri: Uri?): String? {
        if (uri == null || uri.scheme != "https" || uri.host != HOST) return null
        if (uri.path?.trimEnd('/') != PATH) return null
        // The site's page hands a command on as `?c=` (docs/do/index.html): an intent link has
        // no room for it after the #.
        return uri.encodedFragment ?: uri.getQueryParameter("c")
    }

    /** `a=1&b=2` into its pairs, each part URL-decoded; null when too long or too many. */
    fun pairs(fragment: String): List<Pair<String, String>>? {
        if (fragment.length > MAX_LENGTH) return null
        val parts = fragment.split('&').filter { it.isNotBlank() }
        if (parts.size > MAX_PAIRS) return null
        return parts.map { part ->
            val i = part.indexOf('=')
            fun dec(s: String) = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s).trim()
            if (i < 0) dec(part).lowercase() to "" else dec(part.substring(0, i)).lowercase() to dec(part.substring(i + 1))
        }
    }

    /**
     * Reads [fragment]. Needs `v=1` (or a later version, whose unknown keys are then simply left
     * out: [Parsed.newer] says so). A key given twice counts once, the last one.
     */
    fun parse(fragment: String): Parsed? {
        val all = pairs(fragment) ?: return null
        val version = all.lastOrNull { it.first == "v" }?.second?.toIntOrNull() ?: return null
        if (version < 1) return null
        val byKey = LinkedHashMap<String, Pair<String, String>>()
        all.filter { it.first != "v" }.forEach { byKey.remove(it.first); byKey[it.first] = it }
        val sura = byKey.remove("sura")?.second
        val actions = mutableListOf<Action>()
        val ignored = mutableListOf<String>()
        for ((k, v) in byKey.values) {
            val a = when (k) {
                "open" -> open(v, sura)
                "city" -> readCity(v)  // keeps its own letters (an Arabic or English name)
                else -> read(k, v.lowercase())
            }
            if (a == null) ignored += if (v.isEmpty()) k else "$k=$v" else actions += a
        }
        if (sura != null && actions.none { it is Action.Open && it.sura != null }) ignored += "sura=$sura"
        return Parsed(actions, ignored, version > VERSION)
    }

    /** Places a link may open (see [run]). */
    val TARGETS = setOf(
        "home", "quran", "kahf", "wird", "khatma", "hifz", "adhkar", "qibla", "tasbih", "sunan",
        "hadith", "saved", "events", "month", "mosques", "prayers", "widgets", "gallery", "alerts",
        "alerts_check", "settings", "city", "time_adjust", "guide",
    )

    private fun open(v: String, sura: String?): Action? {
        val target = v.lowercase()
        if (target !in TARGETS) return null
        val n = sura?.toIntOrNull()?.takeIf { target == "quran" && it in 1..114 }
        return Action.Open(target, n)
    }

    private fun onOff(v: String) = when (v) { "on", "true", "1" -> true; "off", "false", "0" -> false; else -> null }
    private fun prayer(k: String, prefix: String) = PRAYERS.indexOf(k.removePrefix("$prefix."))
    private fun minutes(v: String, range: IntRange) = v.toIntOrNull()?.takeIf { it in range }

    private val LIGHT = setOf(AppPrefs.LIGHT_CLASSIC, AppPrefs.LIGHT_IVORY)
    private val DARK = setOf(AppPrefs.DARK_PURPLE, AppPrefs.DARK_GOLD, AppPrefs.DARK_NAVY)
    private val TODAY = listOf("rows", "list", "grid", "strip")
    /** The public language codes, as [L.LANGS] in order («id» is Indonesian, stored as «in»). */
    private val LANGS = listOf("ar", "en", "ur", "id", "tr", "fr", "ms")

    private fun read(k: String, v: String): Action? = when {
        k == "theme" -> when (v) {
            "auto" -> Action.Theme(v, AppPrefs.THEME_SYSTEM)
            "light" -> Action.Theme(v, AppPrefs.THEME_LIGHT)
            "dark" -> Action.Theme(v, AppPrefs.THEME_DARK)
            else -> null
        }
        k == "light" -> if (v in LIGHT) Action.LightStyle(v) else null
        k == "dark" -> if (v in DARK) Action.DarkStyle(v) else null
        k == "font" -> if (v == AppFonts.SYSTEM || FontCatalog.byKey(v) != null) Action.Font(v) else null
        k == "digits" -> when (v) { "latin" -> Action.Digits(v, false); "arabic" -> Action.Digits(v, true); else -> null }
        k == "clock" -> when (v) { "12" -> Action.Clock(v, false); "24" -> Action.Clock(v, true); else -> null }
        k == "today" -> TODAY.indexOf(v).takeIf { it >= 0 }?.let { Action.Today(v, it) }
        k == "cards" -> if (v == TodayColors.DEFAULT || TodayColors.all.any { it.key == v }) Action.Cards(v) else null
        k == "lang" -> when (v) {
            "auto" -> Action.Language(v, L.LANG_AUTO)
            in LANGS -> Action.Language(v, LANGS.indexOf(v) + 1)
            else -> null
        }

        k == "adhan" -> onOff(v)?.let { Action.AdhanAll(v, it) }
        k.startsWith("adhan.") -> prayer(k, "adhan").takeIf { it >= 0 }?.let { p -> onOff(v)?.let { Action.AdhanPrayer(k, v, p, it) } }
        k == "sound" || k.startsWith("sound.") -> sound(k, v)
        k == "length" || k.startsWith("length.") -> {
            val slot = if (k == "length") AlertPrefs.MAIN else prayer(k, "length")
            val full = when (v) { "short" -> false; "full" -> true; else -> null }
            if (slot == -1 && k != "length" || full == null) null else Action.Length(k, v, slot, full)
        }
        k == "reminders" -> onOff(v)?.let { Action.Reminders(v, it) }
        k.startsWith("reminder.") -> prayer(k, "reminder").takeIf { it >= 0 && it != PrayerCalculator.SUNRISE }?.let { p ->
            if (v == "off") Action.Reminder(k, v, p, null) else minutes(v, 1..180)?.let { Action.Reminder(k, v, p, it) }
        }
        k == "iqama" -> onOff(v)?.let { Action.Iqama(v, it) }
        k.startsWith("iqama.") -> prayer(k, "iqama").takeIf { it >= 0 && it != PrayerCalculator.SUNRISE }?.let { p ->
            minutes(v, 1..90)?.let { Action.IqamaMinutes(k, v, p, it) }
        }
        k == "vibrate" -> onOff(v)?.let { Action.Vibrate(v, it) }
        k == "end" -> if (v == "off") Action.End(v, null) else minutes(v, PrayerCheck.END_MINUTES_RANGE)?.let { Action.End(v, it) }
        k == "check" -> if (v == "off") Action.Check(v, null) else minutes(v, PrayerCheck.MINUTES_RANGE)?.let { Action.Check(v, it) }

        k == "method" -> if (v == "auto") Action.Method(v, null)
            else CalcMethod.entries.firstOrNull { it.name.lowercase() == v }?.let { Action.Method(v, it) }
        k.startsWith("adjust.") -> prayer(k, "adjust").takeIf { it >= 0 }?.let { p ->
            v.removePrefix("+").toIntOrNull()?.takeIf { it in -180..180 }?.let { Action.Adjust(k, v, p, it) }
        }
        k == "hijri" -> v.removePrefix("+").toIntOrNull()?.takeIf { it in -2..2 }?.let { Action.HijriOffset(v, it) }
        else -> null
    }

    /** The city keeps its name as written (it is looked up when shown and applied). */
    private fun readCity(v: String) = v.takeIf { it.isNotBlank() && it.length <= 80 }?.let { Action.CityName(it) }

    private fun sound(k: String, v: String): Action? {
        val slot = if (k == "sound") AlertPrefs.MAIN else prayer(k, "sound").takeIf { it >= 0 } ?: return null
        return when {
            v == "same" && slot != AlertPrefs.MAIN -> Action.Sound(k, v, slot, AlertPrefs.SOUND_SAME, null)
            v == "chime" -> Action.Sound(k, v, slot, AlertPrefs.SOUND_DEFAULT, null)
            v == "silent" -> Action.Sound(k, v, slot, AlertPrefs.SOUND_SILENT, null)
            AlertPrefs.BUILTINS.any { it.key == v } -> Action.Sound(k, v, slot, AlertPrefs.SOUND_BUILTIN, v)
            else -> null
        }
    }

    // ---- What the user is shown ----

    private fun prayerName(i: Int) = PrayerRepo.name(i, java.time.LocalDate.of(2026, 1, 1))  // a Thursday: never «الجمعة»
    private fun onOffText(on: Boolean) = if (on) t("تشغيل") else t("إيقاف")

    /** One line for the confirm list: «title: value»; [city] = the listed place a city's name stands for. */
    fun describe(ctx: Context, a: Action, city: City? = null): String =
        if (a is Action.Open) t("فتح: {0}", targetName(a)) else titled(ctx, a, city).let { (title, value) -> t("{0}: {1}", title, value) }

    /** A command's name and its value, apart; a place has its name alone. */
    fun titled(ctx: Context, a: Action, city: City? = null): Pair<String, String> = when (a) {
        is Action.Open -> Pair(targetName(a), "")
        // The same words as the «المظهر» dialog in the settings.
        is Action.Theme -> Pair(t("المظهر"), listOf(t("تلقائي (حسب الجوال)"), t("فاتح"), t("داكن"))[a.mode])
        is Action.LightStyle -> Pair(t("ألوان الفاتح"), if (a.value == AppPrefs.LIGHT_IVORY) t("أخضر زيتي") else t("كريمي ذهبي"))
        is Action.DarkStyle -> Pair(t("ألوان الداكن"), when (a.value) {
            AppPrefs.DARK_PURPLE -> ctx.getString(R.string.dark_accent_purple)
            AppPrefs.DARK_NAVY -> t("كحلي ليلي")
            else -> ctx.getString(R.string.dark_accent_gold)
        })
        is Action.Font -> Pair(t("خط التطبيق"), AppFonts.label(a.value))
        is Action.Digits -> Pair(t("الأرقام"), if (a.arabic) t("عربية (١٢٣)") else t("إنجليزية (123)"))
        is Action.Clock -> Pair(t("نظام 24 ساعة"), onOffText(a.h24))
        is Action.Today -> Pair(t("أوقات اليوم في الرئيسية"), listOf(t("الحالي"), t("قائمة"), t("شبكة"), t("شريط"))[a.style])
        is Action.Cards -> Pair(t("لون البطاقات"),
            TodayColors.all.firstOrNull { it.key == a.value }?.label?.invoke() ?: t("افتراضي"))
        is Action.Language -> Pair(t("اللغة"),
            if (a.choice == L.LANG_AUTO) t("تلقائي (حسب لغة الجوال)") else L.NAMES[a.choice - 1])
        is Action.AdhanAll -> Pair(t("تنبيه الأذان"), onOffText(a.on))
        is Action.AdhanPrayer -> Pair(t("أذان {0}", prayerName(a.prayer)), onOffText(a.on))
        is Action.Sound -> Pair(if (a.slot == AlertPrefs.MAIN) t("صوت الأذان") else t("صوت الأذان ({0})", prayerName(a.slot)), when (a.type) {
            AlertPrefs.SOUND_SAME -> t("مثل باقي الصلوات")
            AlertPrefs.SOUND_DEFAULT -> t(AlertPrefs.CHIME_LABEL)
            AlertPrefs.SOUND_SILENT -> t("بدون صوت (إشعار فقط)")
            else -> AlertPrefs.BUILTINS.first { it.key == a.builtin }.label
        })
        is Action.Length -> Pair(if (a.slot == AlertPrefs.MAIN) t("طول الأذان") else t("طول الأذان ({0})", prayerName(a.slot)), if (a.full) t("كامل") else t("قصير"))
        is Action.Reminders -> Pair(t("التذكير قبل الأذان"), onOffText(a.on))
        is Action.Reminder -> Pair(t("التذكير قبل {0}", prayerName(a.prayer)),
            a.minutes?.let { AlertPrefs.minutesText(it) } ?: t("إيقاف"))
        is Action.Iqama -> Pair(t("تنبيه الإقامة"), onOffText(a.on))
        is Action.IqamaMinutes -> Pair(t("إقامة {0}", prayerName(a.prayer)), AlertPrefs.minutesText(a.minutes))
        is Action.Vibrate -> Pair(t("الاهتزاز"), onOffText(a.on))
        is Action.End -> Pair(t("قبل خروج وقت الصلاة"), a.minutes?.let { AlertPrefs.minutesText(it) } ?: t("إيقاف"))
        is Action.Check -> Pair(t("تذكير بتسجيل الصلاة"), a.minutes?.let { AlertPrefs.minutesText(it) } ?: t("إيقاف"))
        is Action.CityName -> Pair(t("المدينة"), city?.let { listOf(it.name, it.region).filter(String::isNotEmpty).joinToString(if (L.rtl) "، " else ", ") } ?: shown(a.value))
        is Action.Method -> Pair(t("طريقة الحساب"), a.method?.label ?: t("تلقائي"))
        is Action.Adjust -> Pair(t("تعديل {0}", prayerName(a.prayer)), signedMinutes(a.minutes))
        is Action.HijriOffset -> Pair(t("تعديل التاريخ الهجري"),
            if (a.days == 0) t("بدون تعديل") else "\u2066" + (if (a.days > 0) "+" else "−") + L.digits(kotlin.math.abs(a.days).toString()) + "\u2069")
    }

    private fun signedMinutes(m: Int) = when {
        m == 0 -> t("بدون تعديل")
        m > 0 -> t("تأخير {0}", AlertPrefs.minutesText(m))
        else -> t("تقديم {0}", AlertPrefs.minutesText(-m))
    }

    fun targetName(a: Action.Open): String = when (a.target) {
        "home" -> t("الرئيسية")
        "quran" -> a.sura?.let { n ->
            runCatching { t("سورة {0}", QuranData.suras[n - 1].name) }.getOrElse { t("سورة رقم {0}", n) }
        } ?: t("القرآن")
        "kahf" -> t("سورة الكهف")
        "wird" -> t("ورد اليوم")
        "khatma" -> t("خطة الختمة")
        "hifz" -> t("الحفظ")
        "adhkar" -> t("الأذكار")
        "qibla" -> t("القبلة")
        "tasbih" -> t("التسبيح")
        "sunan" -> t("السنن الرواتب")
        "hadith" -> t("حديث اليوم")
        "saved" -> t("محفوظاتي")
        "events" -> t("المناسبات")
        "month" -> t("جدول الشهر")
        "mosques" -> t("أقرب المساجد")
        "prayers" -> t("صلواتي")
        "widgets" -> t("الويدجت")
        "gallery" -> t("معرض الويدجت")
        "alerts" -> t("التنبيهات")
        "alerts_check" -> t("فحص التنبيهات")
        "settings" -> t("الإعدادات")
        "city" -> t("المدينة")
        "time_adjust" -> t("تعديل الأوقات")
        else -> t("الدليل")
    }

    /**
     * What a command comes to on this phone, worked out before anything is shown, so the user is
     * told exactly what «طبّق» will do: [apply] all of it can be done, [refused] can't (minutes
     * past what today allows).
     */
    class Plan(
        val apply: List<Action>,
        val refused: List<Action>,
        /** The place asked for, when the list has exactly one such. */
        val city: City?,
        /**
         * The name asked for when it is no city of the list, or more than one: then nothing of
         * [Level.TIMES] is applied, since the method and the minutes were meant for that place.
         */
        val unknownCity: String?,
        /** Today's times now and after it, in [zone]'s clock for the latter; null: they don't move. */
        val times: Pair<LongArray, LongArray>?,
        val zone: java.time.ZoneId,
    ) {
        /** Whether applying it leaves an adhan unheard that is heard now (the confirm warns of it). */
        fun silencesAdhan(ctx: Context): Boolean {
            val main = apply.filterIsInstance<Action.Sound>().lastOrNull { it.slot == AlertPrefs.MAIN }?.type
                ?: AlertPrefs.sound(ctx, AlertPrefs.MAIN)
            return apply.any { silences(it, main == AlertPrefs.SOUND_SILENT) }
        }
    }

    fun plan(ctx: Context, asked: List<Action>): Plan {
        val home = AppPrefs.location(ctx)
        val cityName = asked.filterIsInstance<Action.CityName>().lastOrNull()?.value
        val city = cityName?.let { Cities.named(ctx, it).singleOrNull() }
        val unknown = cityName != null && city == null
        var apply = if (unknown) asked.filter { it.level != Level.TIMES } else asked
        // One prayer's reminder is heard only with the reminders on: said, not left silent.
        if (apply.any { it is Action.Reminder && it.minutes != null } && apply.none { it is Action.Reminders } && !AlertPrefs.remindersEnabled(ctx)) {
            apply = apply + Action.Reminders("on", true)
        }
        val zone = city?.let { java.time.ZoneId.of(it.zone) } ?: home.zoneId
        if (apply.none { it.level == Level.TIMES }) return Plan(apply, emptyList(), city, cityName.takeIf { unknown }, null, zone)

        val lat = city?.lat ?: home.lat
        val lng = city?.lng ?: home.lng
        val methodAction = apply.filterIsInstance<Action.Method>().lastOrNull()
        val chosen = if (methodAction != null) methodAction.method else CalcPrefs.chosen(ctx)
        val method = chosen ?: CalcMethod.forZone(zone.id)
        val hijri = apply.filterIsInstance<Action.HijriOffset>().lastOrNull()?.days ?: Hijri.offset
        val date = java.time.LocalDate.now(zone)
        fun raw(d: java.time.LocalDate) = PrayerCalculator.compute(
            d, lat, lng, zone, method, hanafi = CalcPrefs.hanafi(chosen, zone.id),
            ramadan = Hijri.isRamadan(d, zone, hijri),
        )
        // The user's minutes belong to their city: another city starts without them.
        val moved = city != null && TimeAdjust.distanceKm(home.lat, home.lng, lat, lng) > TimeAdjust.SAME_CITY_KM
        val minutes = if (moved) IntArray(6) else TimeAdjust.all(ctx).copyOf()
        val refused = mutableListOf<Action>()
        apply.filterIsInstance<Action.Adjust>().forEach {
            // Each time stays a minute short of its neighbours, as in «تعديل الأوقات».
            if (it.minutes in TimeAdjust.rangeOf(it.prayer, minutes, date, ::raw)) minutes[it.prayer] = it.minutes else refused += it
        }
        apply = apply - refused.toSet()
        val after = TimeAdjust.withMinutes(raw(date), minutes) { raw(date.plusDays(1))[PrayerCalculator.FAJR] }
        val times = if (apply.any { it.level == Level.TIMES }) PrayerRepo.timesFor(ctx, PrayerRepo.today(ctx)) to after else null
        return Plan(apply, refused, city, null, times, zone)
    }

    /** Whether [a] turns an adhan off; [mainSilent]: the sound the other prayers share is «بدون صوت». */
    fun silences(a: Action, mainSilent: Boolean = false) = when (a) {
        is Action.AdhanAll -> !a.on
        is Action.AdhanPrayer -> !a.on && a.prayer != PrayerCalculator.SUNRISE
        is Action.Sound -> a.type == AlertPrefs.SOUND_SILENT || a.type == AlertPrefs.SOUND_SAME && mainSilent
        else -> false
    }

    /** What the user is shown of a link's own words: on one line, and never long enough to push the rest away. */
    fun shown(s: String): String = s.replace(Regex("\\s+"), " ").trim().let { if (it.length > 40) it.take(40) + "…" else it }
}
