package com.adhan.widget

import android.content.Context
import android.view.View

/**
 * Wide screens (an open fold, a tablet, a phone turned sideways: 600 dp across or more). Pages of
 * cards split into columns ([ColumnsLayout], [WidePage]); the others keep their arrangement, held
 * to [MAX_DP] in the middle instead of stretching. The main destinations sit in a rail on the
 * side there (layout-w600dp/activity_main), [railDp] wide.
 */
object WideScreen {
    const val MIN_DP = 600
    const val MAX_DP = 600
    /** The navigation rail's width (dimen/rail_width): slimmer on an open fold. */
    fun railDp(ctx: Context) = if (ctx.resources.configuration.screenWidthDp >= EXPANDED_DP) 88 else 80

    /**
     * The least screen height for the rail: five 62 dp tabs, the arch ornaments and the two
     * buttons' room (180 dp), and the status and navigation bars (up to ~72 dp), with a margin.
     * Shorter wide screens (a phone turned sideways) keep the bottom bar.
     */
    const val RAIL_MIN_HEIGHT_DP = 600

    fun isWide(ctx: Context) = ctx.resources.configuration.screenWidthDp >= MIN_DP

    /** Google's «expanded» width: a tablet on its side, or a large one upright. */
    const val EXPANDED_DP = 840

    /** The narrowest a column may be: a little under a small phone's page. */
    const val MIN_COLUMN_DP = 270

    /** The gap between columns on the design system's grid. */
    const val GUTTER_DP = 12

    /** The width beside the rail, in dp. */
    fun contentDp(ctx: Context) = ctx.resources.configuration.screenWidthDp - if (railShown) railDp(ctx) else 0

    /** How many columns fit in [room] dp: one on a phone, fewer when the text is large. */
    fun columnsIn(ctx: Context, room: Float, most: Int = 2): Int {
        if (!isWide(ctx)) return 1
        val least = MIN_COLUMN_DP * (ctx.resources.configuration.fontScale / 1.15f).coerceAtLeast(1f)
        return ((room + GUTTER_DP) / (least + GUTTER_DP)).toInt().coerceIn(1, most)
    }

    /** One column's width in dp, on a page [pageDp] wide at most with [margin] dp on each side. */
    fun columnDp(ctx: Context, pageDp: Int, margin: Int = 16, most: Int = 2): Float {
        val room = contentDp(ctx).coerceAtMost(if (isWide(ctx)) pageDp else Int.MAX_VALUE) - 2f * margin
        val n = columnsIn(ctx, room, most)
        return (room - GUTTER_DP * (n - 1)) / n
    }

    /** Room for two columns side by side: an open fold and up. */
    fun twoColumns(ctx: Context) = columnsIn(ctx, contentDp(ctx) - 32f) >= 2

    /** The rail takes room at the side: a wide screen whose user has not moved it to the bottom, nor hidden it. */
    @Volatile var railShown = false

    /** On a wide screen, the main destinations along the bottom instead of the side (the user's choice). */
    fun navAtBottom(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE).getBoolean(NAV_BOTTOM_KEY, false)

    fun setNavAtBottom(ctx: Context, bottom: Boolean) =
        ctx.getSharedPreferences("global", Context.MODE_PRIVATE).edit().putBoolean(NAV_BOTTOM_KEY, bottom).apply()

    /** The side rail is hidden in its edge ([RailTuck]; the user's choice). */
    fun railTucked(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE).getBoolean(RAIL_TUCKED_KEY, false)

    fun setRailTucked(ctx: Context, tucked: Boolean) =
        ctx.getSharedPreferences("global", Context.MODE_PRIVATE).edit().putBoolean(RAIL_TUCKED_KEY, tucked).apply()

    /** What screens decide by the page's width when they are made: a change of it needs them made again. */
    fun arrangement(ctx: Context): List<Boolean> = contentDp(ctx).let { w ->
        listOf(twoColumns(ctx), w >= EXPANDED_DP, w >= MAX_PAGE_DP, columnDp(ctx, MAX_PAGE_DP) < 320)
    }

    /** The widest page of cards. */
    const val MAX_PAGE_DP = 900

    private const val RAIL_TUCKED_KEY = "railTucked"
    private const val NAV_BOTTOM_KEY = "navBottomWide"

    /**
     * The extra side padding, in pixels, that leaves [maxDp] in the middle of what the rail
     * leaves (0 when it already fits). [rail]: false while full-screen reading hides it.
     */
    fun sidePadding(ctx: Context, rail: Boolean = railShown, maxDp: Int = MAX_DP): Int {
        val screen = ctx.resources.configuration.screenWidthDp
        if (screen < MIN_DP) return 0
        val w = screen - if (rail) railDp(ctx) else 0
        if (w <= maxDp) return 0
        return ((w - maxDp) / 2 * ctx.resources.displayMetrics.density).toInt()
    }

    /** Adds [sidePadding] to both sides of [v]; called again, it replaces what it had added. */
    fun center(v: View, maxDp: Int = MAX_DP) {
        val had = v.getTag(R.id.tag_wide_centered) as? Int ?: 0
        val pad = sidePadding(v.context, maxDp = maxDp)
        if (pad == had) return
        v.setTag(R.id.tag_wide_centered, pad)
        v.setPaddingRelative(v.paddingStart + pad - had, v.paddingTop, v.paddingEnd + pad - had, v.paddingBottom)
    }
}
