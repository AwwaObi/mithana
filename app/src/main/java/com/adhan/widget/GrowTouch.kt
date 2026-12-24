package com.adhan.widget

import android.graphics.Rect
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup

/**
 * A small [target] inside [row] takes touches over at least 48dp each way, drawn as small as it is.
 * For rows with one such target (a view has one touch delegate).
 */
fun growTouch(row: ViewGroup, target: View) {
    val min = (48 * row.resources.displayMetrics.density).toInt()
    fun set() {
        if (target.width == 0 || !target.isShown) return
        val r = Rect(0, 0, target.width, target.height)
        row.offsetDescendantRectToMyCoords(target, r)
        r.inset(-((min - r.width()).coerceAtLeast(0) + 1) / 2, -((min - r.height()).coerceAtLeast(0) + 1) / 2)
        row.touchDelegate = TouchDelegate(r, target)
    }
    row.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> row.post { set() } }
}
