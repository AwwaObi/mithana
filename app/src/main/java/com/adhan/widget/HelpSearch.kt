package com.adhan.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * What the in-app assistant knows (assets/help.json): how things are done in Mithana, and which
 * of it a question asks about. All on the phone, words only: it picks a written answer, and never
 * makes one up. Questions of religion are not its business ([Index.religious]).
 *
 * In the file, «…» is always the name of a button or a row in the app, given in the app's own
 * language by [text]; HelpSearchTest fails when such a name no longer exists.
 */
object HelpSearch {
    class Topic internal constructor(private val o: JSONObject) {
        private fun list(key: String) = o.optJSONArray(key)?.let { a: JSONArray -> (0 until a.length()).map(a::getString) }.orEmpty()
        private fun textOrNull(key: String) = o.optString(key).ifEmpty { null }

        val id: String = o.getString("id")
        val questionAr: String = o.getString("q")
        val questionEn: String = o.getString("en")
        val stepsAr = list("steps")
        val stepsEn = list("steps_en")
        /** The place it is done in, as a command's `open`; null when there is nothing to open. */
        val open = textOrNull("open")
        /** The row there to point at (its title), or `#name` for a control without one. */
        val at = list("at").firstOrNull()
        /** The row that folds it away, and the one to point at when neither is there. */
        val fold = textOrNull("fold")
        val otherwise = textOrNull("else")
        /** Which of the user's settings to tell beside the answer. */
        val now = textOrNull("now")
        /** Commands to offer with it, as typed in [CommandSearch]. */
        val command = textOrNull("cmd")
        val more = list("more")
        /** Ways people ask it, which a new question is compared with. */
        internal val asked = list("ask")
        internal val words = o.getString("words")
        internal val strong = o.optString("strong")
        internal val needs = o.optString("needs")
        /** Words that speak for another answer when they are asked with this one's. */
        internal val without = o.optString("without")

        val question get() = if (L.english) questionEn else questionAr
        val steps get() = if (L.english) stepsEn else stepsAr
    }

    private class Entry(val topic: Topic, val words: Set<String>, val strong: Set<String>, val needs: Set<String>, val without: Set<String>)

    /** [topics] best first; [sure]: the first is the answer, rather than what may be meant. */
    class Found(val topics: List<Topic>, val sure: Boolean)
    private val NOTHING = Found(emptyList(), false)

    class Index internal constructor(val topics: List<Topic>, religion: List<String> = emptyList(), examples: (Topic) -> List<String> = { it.asked }) {
        private val byId = topics.associateBy { it.id }
        operator fun get(id: String): Topic? = byId[id]

        private val entries = topics.map { topic ->
            // The rows' names too, so they are found in every language of the app.
            val names = listOfNotNull(topic.at, topic.fold).filter { it[0] != '#' }.joinToString(" ") { t(it) }
            Entry(topic, stems("${topic.words} $names"), stems(topic.strong), stems(topic.needs), stems(topic.without))
        }
        private val known: Map<String, Int> = entries.flatMap { it.words + it.strong + it.needs }.groupingBy { it }.eachCount()

        /** Every example as its words and their pieces, and how many examples have each. */
        private val asked: List<Pair<String, Set<String>>> = topics.flatMap { t -> (examples(t) + t.questionAr + t.questionEn).map { t.id to pieces(it) } } +
            religion.map { RELIGION to pieces(it) }
        private val spread: Map<String, Int> = asked.flatMap { it.second }.groupingBy { it }.eachCount()
        private val lengths = asked.map { (_, p) -> length(p) }

        private fun rarity(piece: String): Double =
            ln(1.0 + asked.size.toDouble() / (spread[piece] ?: 1)) * if (piece[0] == '#') PIECE else 1.0
        private fun length(pieces: Set<String>) = sqrt(pieces.sumOf { p -> rarity(p).let { it * it } })

        /** A word many answers share says little; one that few have says much. */
        private fun weight(term: String): Double {
            val w = known[term]?.let { ln(1.0 + entries.size.toDouble() / it) } ?: UNKNOWN
            return if (term in LIGHT || term !in known && term[0].isDigit()) w * 0.4 else w
        }

        /** The answers to [question], best first; empty when none is about it. */
        fun find(question: String, limit: Int = 4): List<Topic> = search(question, limit).topics

        fun search(question: String, limit: Int = 4): Found {
            val scores = scores(question)
            val best = scores.firstOrNull()?.takeIf { it.second >= LEAST } ?: return NOTHING
            // Two that fit alike: both are offered rather than one chosen.
            val ahead = best.second - (scores.getOrNull(1)?.second ?: 0.0)
            return Found(scores.filter { it.second >= LEAST && it.second >= best.second * 0.4 }.take(limit).map { it.first }, best.second >= SURE && ahead >= AHEAD &&
                // Steps are no answer to «is it…?», except where the answer is itself a yes or a no.
                (best.first.id in YES_NO || !ReligiousQuestions.asksWhether(question)))
        }

        /** How well each answer fits, 0 to 1: by its words, and by the questions like it that people ask. */
        internal fun scores(question: String, byWords: Double = BY_WORDS): List<Pair<Topic, Double>> {
            if (question.length > 300 || terms(question).isEmpty()) return emptyList()
            val words = byWords(question)
            val like = byExamples(question)
            return topics.map { it to byWords * (words[it.id] ?: 0.0) + (1 - byWords) * (like[it.id] ?: 0.0) }
                .filter { it.second > 0 }.sortedByDescending { it.second }
        }

        /** A question of religion: by its words ([ReligiousQuestions]), or more like those people ask of religion than like any about the app. */
        fun religious(question: String): Boolean {
            if (ReligiousQuestions.about(question)) return true
            // «Is it / may I …» of the adhan or the Quran: only the few the app itself answers.
            if (ReligiousQuestions.mayBe(question) && scores(question).firstOrNull()?.first?.id !in YES_NO) return true
            val like = byExamples(question)
            val religion = like[RELIGION] ?: return false
            return religion >= DOUBT && religion >= (like.filterKeys { it != RELIGION }.values.maxOrNull() ?: 0.0)
        }

        private fun byExamples(question: String): Map<String, Double> {
            val mine = pieces(question)
            val length = length(mine)
            if (length == 0.0) return emptyMap()
            val near = HashMap<String, MutableList<Double>>()
            asked.forEachIndexed { i, (id, theirs) ->
                val shared = mine.sumOf { p -> if (p in theirs) rarity(p).let { it * it } else 0.0 }
                if (shared > 0) near.getOrPut(id) { mutableListOf() } += shared / (length * lengths[i])
            }
            // The closest example decides; the next two confirm it.
            return near.mapValues { (_, all) -> all.sortDescending(); 0.7 * all[0] + 0.2 * (all.getOrNull(1) ?: 0.0) + 0.1 * (all.getOrNull(2) ?: 0.0) }
        }

        private fun byWords(question: String): Map<String, Double> {
            val terms = terms(question).mapNotNull(::known).distinct()
            val total = terms.sumOf(::weight)
            if (total == 0.0) return emptyMap()
            return entries.mapNotNull { e ->
                if (e.needs.isNotEmpty() && terms.none { it in e.needs }) return@mapNotNull null
                val named = e.strong.isEmpty() || terms.any { it in e.strong }
                val met = terms.filter { it in e.words || it in e.strong || it in e.needs }.sumOf { weight(it) * if (it in e.strong) 1.0 else 0.6 }
                e.topic.id to met / total * (if (named) 1.0 else 0.6) * (if (terms.any { it in e.without }) 0.5 else 1.0)
            }.toMap()
        }

        /** [word] as this index knows it: its stem, without a joined «و», or what it was mistyped for. */
        private fun known(word: String): String? {
            val term = stem(word)
            if (term in known) return term
            if (term.length >= 4 && term[0] == 'و') {
                if (asking(term.drop(1))) return null
                stem(term.drop(1)).let { if (it in known) return it }
            }
            return near(term) ?: near(word.removePrefix("ال")) ?: term
        }

        /** The known word a mistyped one stands for: a letter wrong, missing, extra or swapped. */
        private fun near(term: String): String? {
            if (term.length < 4) return null
            SAME.keys.firstOrNull { it.length >= 4 && oneApart(it, term) }?.let { return stem(it) }
            // Still being typed: the beginning of a known word.
            known.keys.filter { it.startsWith(term) }.minByOrNull { it.length }?.let { return it }
            return known.keys.filter { it.length >= 4 && (it.length != term.length || it.length > 4 || it.toList().sorted() == term.toList().sorted()) && oneApart(it, term) }.maxByOrNull { known.getValue(it) }
        }
    }

    private const val RELIGION = "religion"
    private val YES_NO = setOf("silent", "offline", "privacy", "watch", "update", "adhan_fail", "widget_add", "log_remind")
    private const val DOUBT = 0.15
    private const val UNKNOWN = 1.0
    /** What a piece of a word counts for beside a whole one. */
    private const val PIECE = 0.7
    private const val BY_WORDS = 0.3
    private const val LEAST = 0.15
    private const val SURE = 0.4
    private const val AHEAD = 0.15

    /** The words of [question] by their stems, and each one's runs of three letters (`#…`): they
     * meet «أذانات» and «يأذن», and a word with a letter wrong, without knowing either. */
    private fun pieces(question: String): Set<String> = terms(question).flatMapTo(LinkedHashSet()) { word ->
        val whole = " ${SAME[word] ?: word.removePrefix("ال")} "
        listOf(stem(word)) + (0..whole.length - 3).map { "#" + whole.substring(it, it + 3) }
    }

    private fun oneApart(a: String, b: String): Boolean {
        if (a[0] != b[0]) return false
        val start = a.commonPrefixWith(b).length
        val end = a.drop(start).commonSuffixWith(b.drop(start)).length
        val x = a.length - start - end
        val y = b.length - start - end
        return x <= 1 && y <= 1 || x == 2 && y == 2 && a[start] == b[start + 1] && a[start + 1] == b[start]
    }

    // ---- Words ----

    /** Words of asking and changing that any question may have. */
    private val ASKING = raw(
        "كيف كيفيه شلون وشلون اشلون وين فين اين ليش ليه لماذا ايش وش شنو ماذا هل ما مو مب ليس لا لو اذا ان في من الي على علي عن مع هذا هذي ذا اللي الذي التي " +
            "ابي ابغي ابغا ابا اريد نبي اقدر تقدر يمكن ممكن لازم احتاج اسوي اعمل اخلي خلي احط اغير غير تغير يتغير تغيير ابدل بدل اعدل عدل اختار اضبط اعرف القي احصل " +
            "عندي عند حقي حق حقت تبع لي انا هو هي كان يكون صار يصير فيه شي شيء مره بس كل مش سمحت ولا غيرت غيره عندنا عندهم يحتاج تحتاج عشر خمس ثلاث دقيقتين كذا بدي افتح افتحه توني حاط طلع لقيت كنت عشان علشان راح يا طيب والله نفس احد لاحد لحد شوف اشوف اللحين الحين الان ابيه ابيها ابغاه ابغاها اصلا حتي ودي حاب احب اسال سوال ساعدني ساعدوني اعرف اخليه خليه خله نخلي تخلي يخلي اجيب اجيبها بعد يعني شكرا سلام عليكم اخوي تكفي تكفون بينهم بين ابد ابدا بيصير موجود موجوده تطبيق مئذنه مءذنه برنامج " +
            "how do does i can could to the a an my me is are it its in of for at where what why which with and or change set make get want please app mithana dont if there will be so any would should use from",
    )
    private val SAME = mapOf(
        // The qibla is not «before» (قبل), which it would be without its ه.
        "قبله" to "كعبه",
        "تلفون" to "جوال", "هاتف" to "جوال", "موبايل" to "جوال", "ودجيت" to "ويدجت", "ودجت" to "ويدجت", "ويدجيت" to "ويدجت", "ويدجات" to "ويدجت", "ودجات" to "ويدجت", "widgets" to "widget",
        "بانق" to "اذان", "الاذن" to "اذان", "azan" to "adhan", "athan" to "adhan", "iqamah" to "iqama", "salah" to "prayer", "salat" to "prayer", "prayers" to "prayer",
        "النت" to "نت", "انترنيت" to "انترنت", "colors" to "colours", "color" to "colours", "colour" to "colours", "koran" to "quran", "lang" to "language",
    ) + listOf(
        // What one does, said as a verb or as its noun.
        "تشغيل" to "اشغل شغل نشغل تفعيل افعل فعل enable",
        "ايقاف" to "اوقف وقف اطفي طفي اقفل قفل بطل ابطل الغي الغا اوقفه disable",
        "تذكير" to "ذكرني يذكرني تذكرني اذكرني نبهني ينبهني تنبهني فكرني يفكرني يصحيني",
        "تحميل" to "احمل حمل انزل نزل تنزيل",
        "بحث" to "ابحث ادور دور",
        "تحديث" to "احدث حدث",
        "نقل" to "انقل",
        "تكرار" to "اكرر كرر يكرر",
        "ترتيب" to "ارتب رتب",
        "اخفا" to "اخفي اشيل شيل",
        "عد" to "اعد احسب",
        "تسجيل" to "اسجل سجل",
        "تقديم" to "اقدم قدم",
        "تكبير" to "اكبر كبر اكبره كبره",
        "اضافه" to "اضيف ضيف اضف",
        "سكت" to "اسكت يسكت اسكته",
    ).flatMap { (noun, verbs) -> verbs.split(' ').map { it to noun } }

    /** Said of nearly anything, so they decide little. */
    private val LIGHT by lazy { stems("$AMISS اضافه تشغيل ايقاف تعديل تقديم اخر ثاني جديد add start turn play new on") }

    /** Whole as they are: «تحديث» less its ت would be «حديث». */
    private val NOUNS by lazy { SAME.values.toSet() }

    private fun asking(w: String): Boolean = w in ASKING || w.startsWith("ال") && w.drop(2) in ASKING || w.length > 3 && w[0] == 'و' && w.drop(1) in ASKING

    private fun raw(s: String): Set<String> = CommandSearch.normalize(s).split(' ').filter { it.isNotEmpty() }.toSet()

    /** A word without what Arabic joins to it, so «للأذان», «أذانها» and «أذان» are one. */
    internal fun stem(word: String): String {
        var w = SAME[word] ?: word
        if (w[0] !in 'ء'..'ي') {
            // English: update, updates, updated and updating are one.
            for (s in listOf("ing", "ed", "es", "s")) if (w.length - s.length >= 4 && w.endsWith(s) && !w.endsWith("ss")) { w = w.dropLast(s.length); break }
            return if (w.length >= 5 && w.endsWith("e")) w.dropLast(1) else w
        }
        if (w.length > 6 && w.startsWith("ما") && w[2] in "يت") w = w.drop(2)
        for (p in listOf("وال", "بال", "وبال", "فال", "كال", "لل", "ال")) if (w.startsWith(p) && w.length - p.length >= (if (p == "ال") 2 else 3)) { w = w.drop(p.length); break }
        w = SAME[w] ?: w
        if (w in NOUNS) return w
        for (s in listOf("هم", "ها", "نا", "ني", "ات", "ين", "ون", "تي", "ه", "ي", "ا", "ت")) if (w.endsWith(s) && w.length - s.length >= 3) { w = w.dropLast(s.length); break }
        if (w.length >= 4 && w[0] in "يت" || w.length >= 5 && w[0] in "نا") w = w.drop(1)
        return w
    }

    private fun stems(s: String): Set<String> = raw(s).map(::stem).toSet()

    /** «ما أبي» is to stop something; any other «ما» or «ليش» is that something is amiss ([AMISS]). */
    private fun terms(question: String): List<String> {
        val said = CommandSearch.normalize(question.replace("'", "").replace("’", ""))
            .replace(Regex("(?<!\\p{L})(ما|مابي|مو) ?(ابي|ابيه|ابيها|ابغي|ابغاه|ابغاها|ابغا|اريد|اريده|بغيت)(?!\\p{L})|(?<!\\p{L})مابي(?!\\p{L})|^ ?لا (?=ت)"), " ايقاف ").split(' ')
        val amiss = if (said.any { it in NEGATION || it.length > 5 && it.startsWith("ما") && it[2] in "يت" }) listOf(AMISS) else emptyList()
        return said
            .filter { it.isNotEmpty() && !asking(it) && (it.length > 1 || it[0].isDigit()) } + amiss
    }

    private const val AMISS = "نفي"
    private val NEGATION = setOf("ما", "مو", "مب", "ماهو", "ليش", "ليه", "لماذا", "not", "didnt", "doesnt", "wont", "isnt", "dont", "why")

    /** [question] without its asking words: what is left may be a command ([CommandSearch]). */
    fun bare(question: String): String =
        CommandSearch.normalize(question).split(' ').filter { it.isNotEmpty() && !asking(it) }.joinToString(" ")

    /** Asked how, where or why, rather than told to do something. */
    fun asks(question: String): Boolean = question.any { it in "?؟" } ||
        CommandSearch.normalize(question).trim().substringBefore(' ') in
        setOf("كيف", "شلون", "وشلون", "اشلون", "وين", "فين", "اين", "ليش", "ليه", "لماذا", "هل", "وش", "ايش", "how", "where", "why", "what", "can", "does")

    // ---- Loading and showing ----

    @Volatile
    private var cached: Pair<String, Index>? = null

    /** Read once for each language, as the rows' names in it are searched too. */
    fun index(ctx: Context): Index = cached?.takeIf { it.first == L.lang }?.second
        ?: read(ctx.assets.open("help.json").bufferedReader().use { it.readText() }).also { cached = L.lang to it }

    internal fun read(json: String): Index {
        val o = JSONObject(json)
        val a = o.getJSONArray("topics")
        val r = o.getJSONArray("religion")
        return Index((0 until a.length()).map { Topic(a.getJSONObject(it)) }, (0 until r.length()).map(r::getString))
    }

    /** Names that are layout strings rather than phrases of [t]. */
    private val LAYOUT = mapOf(
        "reading" to R.string.ui_069, "listen" to R.string.ui_073, "tafsir" to R.string.ui_074, "bookmark" to R.string.ui_075,
        "gallery" to R.string.ui_096, "continuous" to R.string.ui_078, "customize" to R.string.ui_108,
    )

    /** [step] with every «name» as the app shows it now. */
    fun text(ctx: Context, step: String): String = Regex("«([^»]+)»").replace(step) { m ->
        val name = m.groupValues[1]
        val shown = if (name[0] == '@') ctx.getString(LAYOUT.getValue(name.drop(1))) else t(name)
        if (L.rtl) "«$shown»" else "“$shown”"
    }
}
