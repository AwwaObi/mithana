package com.adhan.widget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The update history and the widgets' adhkar, read from the app's own assets. */
class ContentFilesTest {
    @Test fun historyHasEveryVersionUpToThisOne() {
        val versions = JSONObject(File("src/main/assets/changelog.json").readText()).getJSONArray("versions")
        val names = (0 until versions.length()).map { versions.getJSONObject(it).getString("version") }
        val current = Regex("versionName = \"([0-9.]+)\"").find(File("build.gradle.kts").readText())!!.groupValues[1]
        assertEquals("the newest entry is this version", current, names.first())
        assertEquals("1.0", names.last())
        // Newest first, each version once.
        val numbers = names.map { n -> n.split('.').let { it[0].toInt() * 100 + it[1].toInt() } }
        assertEquals(numbers.sortedDescending(), numbers)
        assertEquals(numbers.size, numbers.toSet().size)
        for (i in 0 until versions.length()) {
            val items = versions.getJSONObject(i).getJSONArray("items")
            assertTrue(names[i], items.length() > 0)
        }
    }

    @Test fun widgetAdhkarAreShortAndSourced() {
        val lines = File("src/main/assets/widget_adhkar.txt").readLines().filter { it.isNotBlank() }
        assertTrue(lines.size >= 20)
        for (line in lines) {
            val parts = line.split('\t')
            assertEquals(line, 2, parts.size)
            assertTrue(line, parts[0].length in 5..260)
            assertTrue(line, parts[1] == "حصن المسلم" || parts[1] == "من يدعوني؟" || parts[1].startsWith("سورة "))
        }
    }

    @Test fun heroLayoutsDoNotUseAFixedCardBackground() {
        val layouts = File("src/main/res/layout").listFiles().orEmpty()
            .filter { it.name.matches(Regex("widget_(focus|split)(__.+)?\\.xml")) }
        assertTrue("base and font-specific hero layouts exist", layouts.size >= 30)
        for (layout in layouts) {
            assertTrue(layout.name, !layout.readText().contains("@drawable/widget_hero_card"))
        }
    }

    @Test fun dhikrChangesEveryThreeMinutes() {
        assertEquals(180_000L, WidgetDhikr.nextChange(0L))
        assertEquals(360_000L, WidgetDhikr.nextChange(180_000L))
        assertEquals(360_000L, WidgetDhikr.nextChange(359_999L))
    }
}
