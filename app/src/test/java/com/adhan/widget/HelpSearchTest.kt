package com.adhan.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The in-app assistant: many ways of asking reach the right answer, and what it says is still true of the app. */
class HelpSearchTest {
    private val index = HelpSearch.read(File("src/main/assets/help.json").readText())

    /** The questions in help.json itself: a word added for one answer must not take another's. */
    @Test fun theQuestionsItKnowsReachTheirAnswers() {
        val all = index.topics.flatMap { t -> t.asked.map { t.id to it } }
        val wrong = all.filter { (id, q) -> index.search(q).topics.firstOrNull()?.id != id }
        assertTrue("${wrong.size} of ${all.size}: " + wrong.joinToString { "«${it.second}» → ${index.search(it.second).topics.firstOrNull()?.id}, not ${it.first}" }, wrong.size <= all.size * 0.02)
        for (t in index.topics) assertTrue(t.id, t.asked.size >= 4)
    }

    /**
     * help-unseen.txt was written after the assistant was finished and is never added to it, so it
     * tells how questions it hasn't met fare: it may hesitate and offer a few, but what it answers outright is right.
     */
    @Test fun questionsItHasNotMet() {
        val all = File("src/test/resources/help-unseen.txt").readLines().filter { it.isNotBlank() }
            .flatMap { l -> l.substringAfter(": ").split(" | ").map { l.substringBefore(": ") to it.trim() } }
        val found = all.map { (id, q) -> id to index.search(q) }
        val shown = found.count { (id, f) -> f.topics.any { it.id == id } }
        val sure = found.filter { it.second.sure }
        val right = sure.count { (id, f) -> f.topics.first().id == id }
        println("UNSEEN ${all.size}: first ${found.count { (id, f) -> f.topics.firstOrNull()?.id == id }}, shown $shown, answered outright $right/${sure.size}")
        assertTrue("shown $shown of ${all.size}", shown >= all.size * 0.85)
        assertTrue("right $right of ${sure.size}", right >= sure.size * 0.88)
    }

    @Test fun itsOwnQuestionFindsIt() {
        val wrong = index.topics.flatMap { t -> listOf(t.questionAr, t.questionEn).mapNotNull { q -> index.search(q).topics.firstOrNull()?.id.let { if (it == t.id) null else "OWN «$q» → $it, not ${t.id}" } } }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun oneWrongLetterStillFindsIt() {
        for ((q, id) in listOf("كيف اغير صوت الاذن" to "sound", "الويجدت مقصوص" to "widget_cut", "اتجاه القبلل" to "qibla", "tajwed colors" to "tajweed"))
            assertEquals(q, id, index.search(q).topics.firstOrNull()?.id)
    }

    @Test fun whatIsNotAboutTheAppHasNoAnswer() {
        for (q in listOf("", "كيف", "وش اسوي", "كيف اطبخ كبسة", "من اخترع الكهرباء", "hello", "how to cook rice", "what is the capital of france"))
            assertTrue("$q → ${index.search(q).topics.map { it.id }}", index.search(q).topics.isEmpty())
        for (q in listOf("سعر الذهب اليوم", "طقس بكرا", "اكتب لي قصيدة", "tell me a joke", "احجز لي طيارة")) assertTrue(q, !index.search(q).sure)
    }

    /** religious.txt was written after the rules and the examples in help.json, and isn't added to them. */
    @Test fun religionIsLeftToItsPeople() {
        val asked = File("src/test/resources/religious.txt").readLines().filter { it.isNotBlank() && it[0] != '#' }
        val missed = asked.filterNot(index::religious)
        println("RELIGIOUS ${asked.size}, missed ${missed.size}\n" + missed.joinToString("\n") { "MISSED $it → ${index.search(it).let { f -> f.topics.map { t -> t.id }.toString() + f.sure }}" })
        val app = index.topics.flatMap { it.asked + it.questionAr + it.questionEn } +
            File("src/test/resources/help-unseen.txt").readLines().flatMap { it.substringAfter(": ").split(" | ") }
        val refused = app.filter(index::religious)
        for (q in JSONObject(File("src/main/assets/help.json").readText()).getJSONArray("religion").let { a -> (0 until a.length()).map(a::getString) }) assertTrue(q, index.religious(q))
        println("REFUSED ${refused.size} of ${app.size}\n" + refused.joinToString("\n") { "OVER $it" })
        assertTrue(missed.joinToString("\n"), missed.size <= asked.size * 0.25)
        // One it doesn't recognise gets no answer outright, only places in the app to choose from.
        for (q in missed) assertTrue(q, !index.search(q).sure)
        assertTrue(refused.joinToString("\n"), refused.size <= app.size * 0.02)
    }

    /** Whatever is asked, the answers themselves only say how the app is used. */
    @Test fun noAnswerSpeaksOfRulings() {
        for (t in index.topics) for (s in t.stepsAr + t.stepsEn + t.questionAr + t.questionEn) {
            val named = s.replace(Regex("«[^»]*»"), " ")
            for (w in listOf("يجوز", "حكم", "حلال", "حرام", "واجب", "يجب", "مستحب", "سنّة", "بدعة", "ثواب", "أجر", "فضل", "الفاضلة", "مكروه", "halal", "haram", "obligatory", "permissible", "reward", "virtue", "sinful"))
                assertTrue("${t.id}: $s", !Regex("(?<!\\p{L})(و|ال)?$w(?!\\p{L})").containsMatchIn(named))
        }
    }

    /** A button renamed or removed in the app must not live on in an answer. */
    @Test fun everyNameInTheAnswersIsInTheApp() {
        val phrases = JSONObject(File("src/main/assets/i18n/en.json").readText())
        val code = File("src/main/java/com/adhan/widget").walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        val layout = setOf("@reading", "@listen", "@tafsir", "@bookmark", "@continuous", "@customize", "@gallery")
        for (t in index.topics) {
            val named = (t.stepsAr + t.stepsEn).flatMap { s -> Regex("«([^»]+)»").findAll(s).map { it.groupValues[1] } }
            for (n in named.filter { it[0] != '@' } + listOfNotNull(t.at, t.fold, t.otherwise).filter { it[0] != '#' }) {
                assertTrue("${t.id}: «$n» has no translation", phrases.has(n))
                assertTrue("${t.id}: «$n» is not in the app's code", "\"$n\"" in code)
            }
            for (n in named.filter { it[0] == '@' }) assertTrue("${t.id}: $n", n in layout)
            fun names(steps: List<String>) = steps.flatMap { s -> Regex("«([^»]+)»").findAll(s).map { it.groupValues[1] } }.toSet()
            assertEquals("${t.id}: Arabic and English name the same buttons", names(t.stepsAr), names(t.stepsEn))
            assertEquals(t.id, t.stepsAr.size, t.stepsEn.size)
        }
    }

    @Test fun placesAndRelatedAnswersExist() {
        assertEquals(index.topics.size, index.topics.map { it.id }.toSet().size)
        for (t in index.topics) {
            t.open?.let { assertTrue("${t.id}: $it", it in Commands.TARGETS) }
            for (m in t.more) assertTrue("${t.id}: $m", index[m] != null && m != t.id)
        }
    }
}
