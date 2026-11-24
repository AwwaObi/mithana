package com.adhan.widget

import android.content.Context

/**
 * The colours a user may give the home page's cards (the «المظهر» dialog), each with a light and
 * a dark shade. Each colour brings its own text and icon colours, drawn from the same hue, so the
 * words and pictures on a card match it. The cards are clear, saturated tints (not washed out),
 * and every colour keeps about the same contrast: text near black on the light cards, near white
 * on the dark ones, the quiet text still well readable. [DEFAULT] keeps the theme's own.
 */
object TodayColors {
    const val DEFAULT = "default"

    /**
     * One shade: the card, its text, its quieter text, and its accent (headings, numbers, icons
     * and the mark of the next prayer), all of the card's own hue.
     */
    class Shade(val card: Int, val text: Int, val muted: Int, val accent: Int)

    class Option(val key: String, val label: () -> String, val light: Shade, val dark: Shade)

    private fun c(v: Long) = v.toInt()

    val all = listOf(
        // Cream: warm browns, a deep amber for the accent.
        Option("cream", { t("كريمي") },
            Shade(c(0xFFF3DCA6), c(0xFF2A1E05), c(0xFF54401A), c(0xFF7A4B00)),
            Shade(c(0xFF4A391A), c(0xFFFFF4DA), c(0xFFE6D3A8), c(0xFFF5D27A))),
        // Gold: a clear gold card, dark bronze text.
        Option("gold", { t("ذهبي") },
            Shade(c(0xFFE9C46A), c(0xFF261A00), c(0xFF4A3608), c(0xFF5E3F00)),
            Shade(c(0xFF5E4410), c(0xFFFFF1CC), c(0xFFEDD69C), c(0xFFFFD66E))),
        // Turquoise: a clear teal card, deep teal text and accent.
        Option("teal", { t("فيروزي") },
            Shade(c(0xFFB5E0D8), c(0xFF062A26), c(0xFF1E4D48), c(0xFF0A5C55)),
            Shade(c(0xFF144A44), c(0xFFE8FCF8), c(0xFFB8E6DE), c(0xFF7FDDD0))),
        // Navy: white text, the gold that sits on navy elsewhere in the app.
        Option("navy", { t("كحلي") },
            Shade(c(0xFF1C2A52), c(0xFFFFFFFF), c(0xFFD3DAEC), c(0xFFF5D27A)),
            Shade(c(0xFF16234D), c(0xFFFFFFFF), c(0xFFCCD5EE), c(0xFFF5D27A))),
        // Sand: a warm sand card, near-black text, the app's own gold.
        Option("sand", { t("رملي") },
            Shade(c(0xFFE6D5B5), c(0xFF201A10), c(0xFF4A4030), c(0xFF6E4E10)),
            Shade(c(0xFF3D3426), c(0xFFFBF6EC), c(0xFFDCD0BA), c(0xFFEBCB8A))),
    )

    /** The chosen colour in the screen's light or dark, or null for the theme's own. */
    fun shade(ctx: Context): Shade? {
        val o = all.firstOrNull { it.key == AppPrefs.todayColor(ctx) } ?: return null
        return if (ctx.isDarkAppearance()) o.dark else o.light
    }

    /** The tile behind an icon on a card of [s]: its accent, light enough to keep the icon clear. */
    fun tile(s: Shade): Int = androidx.core.graphics.ColorUtils.setAlphaComponent(s.accent, 46)
}
