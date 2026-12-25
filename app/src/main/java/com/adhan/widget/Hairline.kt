package com.adhan.widget

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/** The line's thickness, in dp: a hair, on every screen. */
const val HAIRLINE_DP = 0.75f

/** How strong it is over the outline's colour, and over a card of a colour of its own. */
const val HAIRLINE_ALPHA = 0.6f
const val HAIRLINE_ALPHA_ON_COLOUR = 0.3f

/**
 * The one line that parts two rows of a card, everywhere in the app: a hair of the outline's
 * colour, from where the rows' text starts ([start], dp) to where it ends ([end], dp). Two rows get
 * none where one of them is marked: the mark's own edge parts them.
 */
fun hairline(ctx: Context, start: Int = 0, end: Int = 0, top: Int = 0, bottom: Int = 0, color: Int? = null): View {
    val d = ctx.resources.displayMetrics.density
    return View(ctx).apply {
        setBackgroundColor(color ?: ctx.getColor(R.color.outline))
        alpha = if (color == null) HAIRLINE_ALPHA else HAIRLINE_ALPHA_ON_COLOUR
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, hairlinePx(d)).apply {
            marginStart = (start * d).toInt()
            marginEnd = (end * d).toInt()
            topMargin = (top * d).toInt()
            bottomMargin = (bottom * d).toInt()
        }
    }
}

/** [HAIRLINE_DP] in whole pixels, never less than one. */
fun hairlinePx(density: Float): Int = Math.round(HAIRLINE_DP * density).coerceAtLeast(1)
