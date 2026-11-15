package com.adhan.widget

import android.content.Context

/**
 * Widgets taken off the Widgets tab's list by the user. Some launchers keep the id of a widget
 * that is no longer on the screen; an app cannot delete it, so it is hidden from the list and no
 * longer updated. A hidden widget that the launcher resizes is real after all and comes back.
 */
object HiddenWidgets {
    private const val KEY = "hidden_widget_ids"

    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    fun all(ctx: Context): Set<Int> =
        sp(ctx).getStringSet(KEY, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    fun hide(ctx: Context, id: Int) = save(ctx, all(ctx) + id)

    fun show(ctx: Context, id: Int) {
        val now = all(ctx)
        if (id in now) save(ctx, now - id)
    }

    fun filter(ctx: Context, ids: IntArray): IntArray {
        val hidden = all(ctx)
        return if (hidden.isEmpty()) ids else ids.filterNot { it in hidden }.toIntArray()
    }

    private fun save(ctx: Context, ids: Set<Int>) {
        sp(ctx).edit().putStringSet(KEY, ids.map { it.toString() }.toSet()).apply()
    }
}
