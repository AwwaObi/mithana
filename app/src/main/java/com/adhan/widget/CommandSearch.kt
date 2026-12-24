package com.adhan.widget

import android.content.Context
import com.adhan.widget.Commands.Action
import java.text.Normalizer

/**
 * «بحث الأوامر»: a few words typed in the settings search («صوت الفجر», «إقامة العشاء 15», «داكن»)
 * into the [Commands] they may mean. Words only, no AI: every word has to be understood, else
 * nothing is offered. What is picked goes through [CommandRunner] like a link, with its rules.
 */
object CommandSearch {
    const val LIMIT = 6

    /** One row: a single command, or several values of one setting left for the user to choose from. */
    class Hit(val options: List<Action>)

    /** One value of a setting. [plain]: words of it (on, off) that say nothing without the setting's own. */
    internal class Choice(val action: Action, val words: Set<String>, val plain: Set<String> = emptySet())

    /**
     * A setting or a place: [words] that name it, its [choices], and those made from a typed number.
     * [must]: one of these has to be typed (which prayer, which surah), or it isn't offered.
     */
    internal class Family(
        val words: Set<String>,
        val choices: List<Choice>,
        val must: Set<String> = emptySet(),
        val numbers: ((Int) -> List<Choice>)? = null,
    )

    class Index internal constructor(internal val families: List<Family>)

    // ---- Words ----

    /** Left out of what is typed: they ask politely or join words, and name nothing. */
    private val FILLER = words(
        "ابي ابغي ابغا ابغاه اريد ممكن لو سمحت خل خلي خله حط اختر غير تغيير بدل من في علي الي عن مع كل وقت دقيقه دقايق دقيقتين " +
            "صلاه افتح فتح روح وريني i want to the a an set change make turn switch my please for at in minutes minute min mins open go show",
    )
    private const val ON = "تشغيل شغل اشغل فعل افعل تفعيل on enable"
    private const val OFF = "ايقاف وقف اوقف اوقفه طف طفي اطفي اقفل سكر الغ الغاء بدون off disable stop"
    private val PRAYER_WORDS = listOf("الفجر الصبح fajr", "الشروق الاشراق sunrise", "الظهر الجمعه dhuhr zuhr", "العصر asr", "المغرب maghrib", "العشاء isha")

    /** One spelling for all: no marks, hamza, tatweel or case; Latin digits. */
    internal fun normalize(s: String): String = buildString {
        for (c in Normalizer.normalize(s, Normalizer.Form.NFD)) when {
            Character.getType(c) == Character.NON_SPACING_MARK.toInt() || c == 'ـ' || c == 'ء' -> Unit
            c == 'ٱ' -> append('ا')
            c == 'ة' -> append('ه')
            c == 'ى' -> append('ي')
            Character.isDigit(c) -> append(Character.digit(c, 10))
            Character.isLetter(c) -> append(c.lowercaseChar())
            else -> append(' ')
        }
    }

    private fun bare(w: String) = if (w.length > 3 && w.startsWith("ال")) w.drop(2) else w
    private fun list(s: String) = normalize(s).split(' ').filter { it.isNotEmpty() }.map(::bare)
    internal fun words(s: String): Set<String> = list(s).toSet()

    /** What is typed, as words to look for; «ربع ساعة» and «نص ساعة» as their minutes. */
    private fun terms(query: String): List<String> = list(
        normalize(query).replace(Regex("(?<!\\p{L})ربع ساعه(?!\\p{L})"), "15").replace(Regex("(?<!\\p{L})(نص|نصف) ساعه(?!\\p{L})"), "30"),
    ).filter { it !in FILLER && (it.length > 1 || it[0] !in "وبلفا") }

    /** 2 = the very word, 1 = its beginning, 0 = no; a joined «و», «ب», «ل», «ف» is looked past. */
    private fun match(term: String, words: Set<String>): Int {
        if (term in words) return 2
        if (term[0].isDigit()) return 0
        if (term.length >= 2 && words.any { it.startsWith(term) }) return 1
        // «الانجليزية» for «انجليزي».
        if (term.length >= 5 && term.dropLast(1) in words) return 1
        if (term.length >= 4 && term[0] in "وبلف") {
            val rest = term.drop(1)
            if (bare(rest) in words || rest[0] == 'ل' && rest.drop(1) in words) return 2
        }
        return 0
    }

    // ---- Finding ----

    fun find(index: Index, query: String, limit: Int = LIMIT): List<Hit> {
        if (query.length > 120) return emptyList()
        cityNamed(query)?.let { return listOf(Hit(listOf(it))) }
        val terms = terms(query)
        if (terms.isEmpty()) return emptyList()
        val number = terms.firstNotNullOfOrNull { it.toIntOrNull() }
        return index.families.mapNotNull { f ->
            if (f.must.isNotEmpty() && terms.none { match(it, f.must) > 0 }) return@mapNotNull null
            val choices = if (number != null && f.numbers != null) f.numbers.invoke(number) else f.choices
            val scored = choices.mapNotNull { c ->
                var score = 0
                var named = false
                for (term in terms) {
                    val own = match(term, f.words)
                    val value = match(term, c.words)
                    val plain = match(term, c.plain)
                    if (own == 0 && value == 0 && plain == 0) return@mapNotNull null
                    if (own > 0 || value > 0) named = true
                    score += maxOf(own, value, plain)
                }
                if (named) c.action to score else null
            }
            val best = scored.maxOfOrNull { it.second } ?: return@mapNotNull null
            Hit(scored.filter { it.second == best }.map { it.first }) to best
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    /** «مدينة جدة»: the name as typed; whether it is a known city is said before anything is applied. */
    private fun cityNamed(query: String): Action? {
        val m = Regex("^\\s*(?:(?:غير|غيّر|بدل)\\s+)?(?:مدينة|المدينة|مدينه|المدينه|مدينتي|city)\\s+(?:to\\s+|إلى\\s+|الى\\s+)?(\\S.*)$", RegexOption.IGNORE_CASE)
            .find(query) ?: return null
        val name = m.groupValues[1].trim()
        if (normalize(name).trim() in setOf("السفر", "سفر")) return null
        // «المدينة المنورة» is the city itself, not a city called «المنورة».
        return action("city", if (bare(normalize(name).trim()) == "منوره") "المدينة المنورة" else name)
    }

    // ---- What can be found ----

    /** The command of one pair, read as a link's would be: what a link may not ask isn't offered here. */
    private fun action(key: String, value: String, sura: Int? = null): Action? =
        Commands.parse(fragment(key, value, sura))?.actions?.singleOrNull()

    private fun fragment(key: String, value: String, sura: Int?) =
        "v=${Commands.VERSION}&$key=" + java.net.URLEncoder.encode(value, "UTF-8") + (sura?.let { "&sura=$it" } ?: "")

    /** The link part that does [a]. */
    fun fragment(a: Action): String = fragment(a.key, a.value, (a as? Action.Open)?.sura)

    fun icon(a: Action): Int = when (a) {
        is Action.Open -> when (a.target) {
            "home" -> R.drawable.ic_home
            "quran", "kahf", "wird", "khatma", "hifz" -> R.drawable.ic_nav_quran
            "adhkar", "tasbih" -> R.drawable.ic_nav_adhkar
            "qibla" -> R.drawable.ic_compass
            "hadith" -> R.drawable.ic_hadith_book
            "saved" -> R.drawable.ic_bookmark
            "events", "month" -> R.drawable.ic_event
            "mosques", "sunan", "prayers" -> R.drawable.ic_mosque
            "widgets", "gallery" -> R.drawable.ic_nav_widgets
            "alerts" -> R.drawable.ic_nav_alerts
            "alerts_check" -> R.drawable.ic_list_check
            "settings" -> R.drawable.ic_nav_settings
            "city" -> R.drawable.ic_location
            "time_adjust" -> R.drawable.ic_timer
            else -> R.drawable.ic_help
        }
        is Action.Theme, is Action.LightStyle, is Action.DarkStyle -> R.drawable.ic_theme
        is Action.Cards -> R.drawable.ic_palette
        is Action.Font -> R.drawable.ic_font
        is Action.Digits -> R.drawable.ic_digits
        is Action.Clock -> R.drawable.ic_nav_times
        is Action.Today -> R.drawable.ic_home
        is Action.Language -> R.drawable.ic_language
        is Action.Sound, is Action.Length -> R.drawable.ic_volume
        is Action.Vibrate -> R.drawable.ic_vibrate
        is Action.CityName -> R.drawable.ic_location
        is Action.Method -> R.drawable.ic_compass
        is Action.HijriOffset -> R.drawable.ic_event
        is Action.Adjust, is Action.Reminders, is Action.Reminder, is Action.End, is Action.Check -> R.drawable.ic_timer
        is Action.AdhanAll, is Action.AdhanPrayer, is Action.Iqama, is Action.IqamaMinutes -> R.drawable.ic_nav_alerts
    }

    fun index(ctx: Context): Index = index(suraNames(ctx)) { Commands.titled(ctx, it) }

    /** The surahs' names alone, without loading the whole text for them. */
    private fun suraNames(ctx: Context): List<String> = runCatching {
        val a = org.json.JSONObject(ctx.assets.open("quran/index.json").bufferedReader().use { it.readText() }).getJSONArray("suras")
        (0 until a.length()).map { a.getJSONArray(it).getString(0) }
    }.getOrDefault(emptyList())

    /** [titled]: a command's name and value as the user reads them, so those words find it in every language. */
    internal fun index(suras: List<String>, titled: (Action) -> Pair<String, String>): Index {
        val all = mutableListOf<Family>()

        fun choice(key: String, value: String, more: String = "", plain: String = ""): Choice? {
            val a = action(key, value) ?: return null
            val label = titled(a).second
            return if (plain.isEmpty()) Choice(a, words("$more $label")) else Choice(a, words(more), words("$plain $label"))
        }
        fun family(names: String, choices: List<Choice?>, must: String = "", numbers: ((Int) -> List<Choice>)? = null) {
            val known = choices.filterNotNull()
            val title = (known.firstOrNull() ?: numbers?.invoke(5)?.firstOrNull())?.let { titled(it.action).first }.orEmpty()
            all += Family(words("$names $title").filterNot { it[0].isDigit() }.toSet(), known, words(must), numbers)
        }
        fun onOff(key: String) = listOf(choice(key, "on", plain = ON), choice(key, "off", plain = OFF))
        fun minutes(key: String, vararg usual: Int, off: Boolean = false) =
            usual.map { choice(key, "$it", "$it") } + if (off) listOf(choice(key, "off", plain = OFF)) else emptyList()
        fun typed(key: String): (Int) -> List<Choice> = { n -> listOfNotNull(choice(key, "$n", "$n")) }
        fun place(target: String, names: String, must: String = "") {
            val a = action("open", target) ?: return
            all += Family(words("$names ${titled(a).first}"), listOf(Choice(a, emptySet())), words(must))
        }

        place("quran", "قران مصحف سوره تلاوه quran mushaf")
        place("kahf", "سوره كهف surah kahf", must = "كهف kahf")
        place("wird", "ورد يومي wird")
        place("khatma", "ختمه خطه khatma plan")
        place("hifz", "حفظ مراجعه hifz memorize")
        place("adhkar", "اذكار ذكر صباح مساء ادعيه adhkar dua")
        place("qibla", "قبله اتجاه كعبه بوصله qibla compass")
        place("tasbih", "تسبيح سبحه مسبحه عداد tasbih counter")
        place("sunan", "سنن رواتب sunnah")
        place("hadith", "حديث hadith")
        place("saved", "محفوظات مفضله saved favorites")
        place("events", "مناسبات عيد رمضان عرفه events eid ramadan")
        place("month", "جدول شهر تقويم امساكيه month table calendar")
        place("mosques", "مساجد مسجد قريب mosques nearby")
        place("prayers", "صلواتي سجل احصائيات prayers log")
        place("widgets", "ويدجت ودجت widgets")
        place("gallery", "معرض ويدجت gallery widgets", must = "معرض gallery")
        place("alerts", "تنبيهات اشعارات alerts notifications")
        place("alerts_check", "فحص تاكد مشكله اذان تنبيهات check test alerts", must = "فحص مشكله check test")
        place("guide", "دليل شرح مساعده guide help")
        place("time_adjust", "تعديل تقديم تاخير قدم اخر اوقات adjust times ${PRAYER_WORDS.joinToString(" ")}", must = "تعديل تقديم تاخير قدم اخر adjust")

        family("مظهر وضع ثيم لون theme mode appearance", listOf(
            choice("theme", "light", "فاتح نهاري ابيض light day"),
            choice("theme", "dark", "داكن غامق ليلي اسود dark night"),
            choice("theme", "auto", "تلقائي auto system")))
        family("الوان فاتح نهاري light colors", listOf(choice("light", AppPrefs.LIGHT_CLASSIC), choice("light", AppPrefs.LIGHT_IVORY)), must = "الوان لون colors color ذهبي زيتي كريمي اخضر")
        family("الوان داكن ليلي dark colors", listOf(
            choice("dark", AppPrefs.DARK_PURPLE, "بنفسجي purple"), choice("dark", AppPrefs.DARK_GOLD, "ذهبي gold"),
            choice("dark", AppPrefs.DARK_NAVY, "كحلي ازرق navy blue")), must = "الوان لون colors color بنفسجي ذهبي كحلي ازرق purple gold navy blue")
        family("خط font", FontCatalog.all.map { choice("font", it.key, it.key) })
        family("ارقام digits numbers", listOf(choice("digits", "latin", "انجليزي 123 english"), choice("digits", "arabic", "عربي arabic")))
        family("ساعه نظام clock hour", listOf(choice("clock", "24", "24", plain = ON), choice("clock", "12", "12", plain = OFF)))
        family("اوقات اليوم رئيسيه عرض today layout", listOf("rows", "list", "grid", "strip").map { choice("today", it, it) })
        family("لون بطاقات كروت cards color", (listOf(TodayColors.DEFAULT) + TodayColors.all.map { it.key }).map { choice("cards", it, it) }, must = "بطاقات كروت cards")
        family("لغه language", listOf("ar" to "عربي arabic", "en" to "انجليزي english", "ur" to "اردو urdu", "id" to "اندونيسي indonesian",
            "tr" to "تركي turkish", "fr" to "فرنسي french", "ms" to "ملايو malay", "auto" to "تلقائي auto").map { (k, w) -> choice("lang", k, w) })

        family("اذان تنبيه adhan azan athan", onOff("adhan"))
        val sounds = listOf("makkah" to "مكه مكي حرم makkah mecca", "madina" to "مدينه مدني مسجد نبوي حرم madinah", "aqsa" to "مسجد اقصي قدس aqsa",
            "afasy" to "عفاسي afasy", "abdelbaset" to "عبدالباسط abdelbaset", "minshawi" to "منشاوي minshawi", "maghribi" to "مغربي maghribi",
            "takbir" to "تكبير تكبيره takbir", "chime" to "اشعار نغمه chime", "silent" to "صامت سكوت silent mute")
        family("صوت اذان مؤذن صلوات sound adhan muezzin all prayers", sounds.map { (k, w) -> choice("sound", k, w) },
            must = "صوت مؤذن sound muezzin " + sounds.filter { it.first != "silent" }.joinToString(" ") { it.second })
        family("طول مده اذان صلوات length adhan all prayers", listOf(choice("length", "full", "كامل full"), choice("length", "short", "قصير مختصر short")), must = "طول مده length كامل قصير مختصر full short")
        family("تذكير ذكرني قبل اذان reminders reminder before", onOff("reminders"), must = "تذكير ذكرني reminder reminders")
        family("اقامه تنبيه iqama iqamah", onOff("iqama"))
        family("اهتزاز هزاز vibrate vibration", onOff("vibrate"))
        family("قبل خروج نهايه انتهاء تنبيه end before", minutes("end", 10, 15, 20, 30, off = true), must = "خروج نهايه انتهاء end", numbers = typed("end"))
        family("تذكير تسجيل صلاه سجل log check", minutes("check", 15, 30, 45, 60, off = true), must = "تسجيل سجل log", numbers = typed("check"))
        Commands.PRAYERS.forEachIndexed { i, p ->
            val name = PRAYER_WORDS[i]
            family("اذان تنبيه adhan azan athan $name", onOff("adhan.$p"), must = name)
            if (i != PrayerCalculator.SUNRISE) {
                family("صوت اذان مؤذن sound adhan muezzin $name", sounds.map { (k, w) -> choice("sound.$p", k, w) } +
                    choice("sound.$p", "same", "نفس مثل باقي same"), must = name)
                family("تذكير ذكرني نبهني قبل تنبيه اذان reminder remind before $name", minutes("reminder.$p", 5, 10, 15, 20, 30, off = true),
                    must = name, numbers = typed("reminder.$p"))
                family("اقامه تنبيه iqama iqamah $name", minutes("iqama.$p", 5, 10, 15, 20, 25, 30), must = name, numbers = typed("iqama.$p"))
                family("طول مده اذان length adhan $name", listOf(choice("length.$p", "full", "كامل full"), choice("length.$p", "short", "قصير مختصر short")), must = name)
            }
            family("تعديل adjust $name", emptyList(), must = name, numbers = { n ->
                listOfNotNull(choice("adjust.$p", "$n", "$n اخر تاخير زيد زود later delay"), choice("adjust.$p", "-$n", "$n قدم تقديم بكر نقص earlier"))
            })
        }

        family("طريقه حساب method calculation", listOf(choice("method", "auto", "تلقائي auto")) +
            CalcMethod.entries.map { choice("method", it.name.lowercase(), it.name.replace('_', ' ')) }, must = "طريقه حساب method calculation")
        family("تاريخ هجري تعديل hijri date", (-2..2).map { choice("hijri", "$it") }, must = "هجري hijri")

        suras.forEachIndexed { i, name ->
            // Al-Kahf is a place of its own above.
            if (i != 17) action("open", "quran", i + 1)?.let { all += Family(words("سوره surah sura $name ${i + 1}"), listOf(Choice(it, emptySet())), words(name)) }
        }
        return Index(all)
    }
}
