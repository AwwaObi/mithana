package com.adhan.widget

import android.content.Context
import android.view.View

/**
 * Wide screens (an open fold, a phone turned sideways: 600 dp across or more). The screens keep
 * their arrangement; their content is held to [MAX_DP] in the middle instead of stretching.
 */
object WideScreen {
    const val MIN_DP = 600
    const val MAX_DP = 600

    fun isWide(ctx: Context) = ctx.resources.configuration.screenWidthDp >= MIN_DP

    /** The extra side padding, in pixels, that leaves [MAX_DP] in the middle (0 when it already fits). */
    fun sidePadding(ctx: Context): Int {
        val w = ctx.resources.configuration.screenWidthDp
        if (w < MIN_DP || w <= MAX_DP) return 0
        return ((w - MAX_DP) / 2 * ctx.resources.displayMetrics.density).toInt()
    }

    /** Adds [sidePadding] to both sides of [v], once. */
    fun center(v: View) {
        if (v.getTag(R.id.tag_wide_centered) != null) return
        val pad = sidePadding(v.context)
        if (pad == 0) return
        v.setTag(R.id.tag_wide_centered, true)
        v.setPaddingRelative(v.paddingStart + pad, v.paddingTop, v.paddingEnd + pad, v.paddingBottom)
    }
}
