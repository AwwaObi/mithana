package com.adhan.widget

import android.content.Context
import android.view.View

/**
 * Wide screens (an open fold, a phone turned sideways: 600 dp across or more). The screens keep
 * their arrangement; their content is held to [MAX_DP] in the middle instead of stretching. The
 * main destinations sit in a rail on the side there (layout-w600dp/activity_main), [RAIL_DP] wide.
 */
object WideScreen {
    const val MIN_DP = 600
    const val MAX_DP = 600
    /** The navigation rail's width (Material's own). */
    const val RAIL_DP = 96

    /**
     * The least screen height for the rail: five 56 dp tabs, the arch ornaments and the switch
     * button's room (208 dp), and the status and navigation bars (up to ~72 dp), with a margin.
     * Shorter wide screens (a phone turned sideways) keep the bottom bar.
     */
    const val RAIL_MIN_HEIGHT_DP = 600

    fun isWide(ctx: Context) = ctx.resources.configuration.screenWidthDp >= MIN_DP

    /** Wide enough for two columns side by side (Google's «expanded» width, 840 dp). */
    const val TWO_COLUMNS_DP = 840

    /** The gap between columns on the design system's grid. */
    const val GUTTER_DP = 12

    fun twoColumns(ctx: Context) = ctx.resources.configuration.screenWidthDp >= TWO_COLUMNS_DP

    /** The rail is on show at the side (a wide screen whose user has not moved it to the bottom). */
    @Volatile var railShown = false

    /** On a wide screen, the main destinations along the bottom instead of the side (the user's choice). */
    fun navAtBottom(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE).getBoolean(NAV_BOTTOM_KEY, false)

    fun setNavAtBottom(ctx: Context, bottom: Boolean) =
        ctx.getSharedPreferences("global", Context.MODE_PRIVATE).edit().putBoolean(NAV_BOTTOM_KEY, bottom).apply()

    private const val NAV_BOTTOM_KEY = "navBottomWide"

    /**
     * The extra side padding, in pixels, that leaves [MAX_DP] in the middle of what the rail
     * leaves (0 when it already fits). [rail]: false while full-screen reading hides it.
     */
    fun sidePadding(ctx: Context, rail: Boolean = railShown): Int {
        val screen = ctx.resources.configuration.screenWidthDp
        if (screen < MIN_DP) return 0
        val w = screen - if (rail) RAIL_DP else 0
        if (w <= MAX_DP) return 0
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
