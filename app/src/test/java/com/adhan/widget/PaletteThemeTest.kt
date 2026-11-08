package com.adhan.widget

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min

class PaletteThemeTest {
    /** The colour styles chosen in «المظهر» (themes.xml): their text stays legible on their ground. */
    @Test fun colourStylesStayLegible() {
        val xml = File("src/main/res/values/themes.xml").readText()
        for (name in listOf("ThemeOverlay.Adhan.DarkNavy", "ThemeOverlay.Adhan.LightIvory")) {
            val body = Regex("""<style name="${Regex.escape(name)}"[^>]*>(.*?)</style>""", RegexOption.DOT_MATCHES_ALL)
                .find(xml)?.groupValues?.get(1) ?: error("$name missing from themes.xml")
            val c = Regex("""<item name="(\w+)">#([0-9A-Fa-f]{6})</item>""").findAll(body)
                .associate { it.groupValues[1] to it.groupValues[2].toInt(16) }
            for (text in listOf("palOnSurface", "palOnSurfaceVariant")) for (ground in listOf("palBg", "palSurface")) {
                val a = SkyColors.luminance(c.getValue(text))
                val b = SkyColors.luminance(c.getValue(ground))
                assertTrue("$name: $text on $ground", (max(a, b) + 0.05) / (min(a, b) + 0.05) >= 4.5)
            }
        }
    }

    @Test fun textRemainsLegibleInBothModes() {
        for (folder in listOf("values", "values-night")) {
            val xml = File("src/main/res/$folder/app_palette.xml").readText()
            val colors = Regex("""<color name="(\w+)">#([0-9A-F]{6})</color>""").findAll(xml)
                .associate { it.groupValues[1] to it.groupValues[2].toInt(16) }
            val pairs = listOf(
                "app_on_surface" to "app_surface",
                "app_on_surface_variant" to "app_bg",
                "app_on_surface_variant" to "app_surface",
                "app_primary" to "app_bg",
                "app_primary" to "app_surface",
                "app_on_primary" to "app_primary",
                "app_on_primary_container" to "app_primary_container",
            )
            for ((text, background) in pairs) {
                val a = SkyColors.luminance(colors.getValue(text))
                val b = SkyColors.luminance(colors.getValue(background))
                assertTrue("$folder: $text on $background", (max(a, b) + 0.05) / (min(a, b) + 0.05) >= 4.5)
            }
        }
    }
}
