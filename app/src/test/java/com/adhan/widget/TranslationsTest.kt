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
        }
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
