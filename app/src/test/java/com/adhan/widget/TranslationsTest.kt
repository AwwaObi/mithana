package com.adhan.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every language has every phrase the English has, with the same {0}, {1}… in it. */
class TranslationsTest {
    private fun table(code: String) = JSONObject(File("src/main/assets/i18n/$code.json").readText())
    private fun holes(s: String) = Regex("\\{\\d\\}").findAll(s).map { it.value }.sorted().toList()

    @Test fun everyLanguageIsComplete() {
        val en = table("en")
        for (code in L.LANGS.filter { it != "ar" && it != "en" }) {
            val tr = table(code)
            val missing = en.keys().asSequence().filter { !tr.has(it) }.toList()
            assertTrue("$code is missing ${missing.size}: ${missing.take(3)}", missing.isEmpty())
            for (k in en.keys()) assertEquals("$code: $k", holes(en.getString(k)), holes(tr.getString(k)))
            // Some phrases are joined to what follows: the space at either end counts.
            for (k in en.keys()) assertEquals("$code: $k", en.getString(k).replace(Regex("\\S(.*\\S)?", RegexOption.DOT_MATCHES_ALL), "x"), tr.getString(k).replace(Regex("\\S(.*\\S)?", RegexOption.DOT_MATCHES_ALL), "x"))
        }
    }

    /** Every phrase the code asks for is in the tables, or it would show in Arabic in every language. */
    @Test fun everyPhraseInTheCodeIsTranslated() {
        val en = table("en")
        // Said in Arabic in every language: the season card's adhkar, and the sample a font is shown with.
        val arabicOnly = setOf(
            "اللهم أعني على ذكرك وشكرك وحسن عبادتك",
            "الله أكبر الله أكبر، لا إله إلا الله، والله أكبر الله أكبر، ولله الحمد",
            "اللهم إنك عفو تحب العفو فاعف عنا",
            "اللهم أنت ربي لا إله إلا أنت، خلقتني وأنا عبدك",
            "المغرب ٥:١٩ · بسم الله",
        )
        fun text(literal: String) = Regex("\\\\u([0-9a-fA-F]{4})").replace(literal) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace("\\n", "\n").replace("\\\"", "\"")
        val call = Regex("\\bt\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        val missing = File("src/main/java/com/adhan/widget").walk().filter { it.extension == "kt" }.flatMap { f ->
            call.findAll(f.readText()).map { text(it.groupValues[1]) }
                .filter { p -> p.any { it in 'ء'..'ي' } && !p.contains('$') && !en.has(p) && p !in arabicOnly }
                .map { "${f.name}: $it" }
        }.toList()
        assertTrue("${missing.size} not in en.json: ${missing.take(5)}", missing.isEmpty())
    }

    @Test fun everyLanguageHasItsLayoutStrings() {
        val names = Regex("<string name=\"([^\"]+)\"").findAll(File("src/main/res/values/strings.xml").readText())
            .map { it.groupValues[1] }.toSet()
        for (dir in listOf("ur", "in", "tr", "fr", "ms")) {
            val own = Regex("<string name=\"([^\"]+)\"").findAll(File("src/main/res/values-$dir/strings.xml").readText())
                .map { it.groupValues[1] }.toSet()
            assertEquals(dir, names, own)
        }
    }
}
