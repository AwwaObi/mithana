package com.adhan.widget

import android.content.Context
import android.content.res.ColorStateList
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.MenuItemCompat
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import kotlin.math.roundToInt

private fun headerToggleIcon(expanded: Boolean) =
    if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more

private fun headerToggleLabel(expanded: Boolean) =
    if (expanded) R.string.hide_upper_controls else R.string.show_upper_controls

private fun AppBarLayout.bindHeaderToggle(
    render: (expanded: Boolean) -> Unit,
    manualToggle: (() -> Boolean)? = null,
): () -> Unit {
    var offset = 0
    var expanded = true
    render(expanded)
    fun update(show: Boolean) {
        if (expanded != show) {
            expanded = show
            render(expanded)
        }
    }
    addOnOffsetChangedListener(AppBarLayout.OnOffsetChangedListener { _, currentOffset ->
        offset = currentOffset
        if (totalScrollRange > 0) update(offset == 0)
    })
    return {
        if (totalScrollRange > 0) setExpanded(offset != 0, true)
        else if (manualToggle != null) update(manualToggle())
    }
}

internal fun AppBarLayout.addHeaderToggle(toolbar: MaterialToolbar) {
    val item = toolbar.menu.add(R.string.hide_upper_controls).apply {
        setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        MenuItemCompat.setIconTintList(this, ColorStateList.valueOf(context.getColor(R.color.primary)))
    }
    val toggle = bindHeaderToggle(render = { expanded ->
        item.setIcon(headerToggleIcon(expanded))
        item.setTitle(headerToggleLabel(expanded))
    })
    item.setOnMenuItemClickListener {
        toggle()
        true
    }
}

internal fun AppBarLayout.addHeaderToggle(button: MaterialButton, manualToggle: () -> Boolean) {
    val toggle = bindHeaderToggle(render = { expanded ->
        button.setIconResource(headerToggleIcon(expanded))
        button.contentDescription = button.context.getString(headerToggleLabel(expanded))
    }, manualToggle = manualToggle)
    button.setOnClickListener { toggle() }
}

/** Keep the toolbar and its toggle visible while the reading tools scroll out of view. */
internal fun readingLayout(context: Context, toolbar: MaterialToolbar, header: LinearLayout, content: View): View =
    android.widget.FrameLayout(context).apply {
        layoutDirection = L.direction
        val density = resources.displayMetrics.density
        val gap = (8 * density).roundToInt()
        // The title and frieze in the header card, as on the other tabs; the card ends at the frieze.
        val card = headerCard(context)
        card.addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        card.addView(zelligeStrip(context).apply { tag = READING_STRIP })
        endCardAtFrieze(card)
        val coordinator = CoordinatorLayout(context).apply {
            addView(AppBarLayout(context).apply {
                // No colour of its own: the screen's lattice stays still behind it as it slides.
                background = null
                stateListAnimator = null
                elevation = 0f
                isLiftOnScroll = false
                header.addView(View(context).apply {
                    setBackgroundColor(context.getColor(R.color.outline))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(MATCH_PARENT, density.roundToInt()).apply {
                    marginStart = (16 * density).roundToInt()
                    topMargin = (6 * density).roundToInt()
                    marginEnd = marginStart
                    bottomMargin = (4 * density).roundToInt()
                })
                addView(header, AppBarLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
                        AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
                })
                addHeaderToggle(toolbar)
            }, CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(content, CoordinatorLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
                behavior = AppBarLayout.ScrollingViewBehavior()
            })
        }
        addView(coordinator, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(card, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            marginStart = (HEADER_SIDE_DP * density).roundToInt()
            marginEnd = marginStart
        })
        // The view that scrolls: the content itself, or the list inside it (the hadith screen).
        val scroller = firstRecycler(content) ?: content
        val baseBottom = scroller.paddingBottom
        // The list starts under the card and runs as far past the bottom, so it can move up with
        // the card when the card slides away (scrolling down) and back (scrolling up). The part
        // past the bottom is matched by as much padding at the list's end, so its last items can
        // always be scrolled into view while the card shows.
        card.addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) {
                val room = v.height + gap
                (coordinator.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
                    topMargin = room
                    bottomMargin = -room
                }
                coordinator.requestLayout()
                (scroller as? ViewGroup)?.clipToPadding = false
                scroller.setPadding(scroller.paddingLeft, scroller.paddingTop, scroller.paddingRight, baseBottom + room)
            }
        }
        val onScroll = { moved: Int, atTop: Boolean ->
            val room = (card.height + gap).toFloat()
            val t = if (atTop) 0f else (card.translationY - moved).coerceIn(-room, 0f)
            card.translationY = t
            card.invalidate()
            coordinator.translationY = t
        }
        // Listeners on the scrolling view itself (not the window's ViewTreeObserver), so they go
        // with the screen's views and never pile up across visits.
        if (scroller is androidx.recyclerview.widget.RecyclerView) {
            scroller.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
                // The distance itself, not the difference of two offsets: a list's offset is an estimate
                // from the rows on screen, and falls while scrolling down when a tall row leaves.
                override fun onScrolled(rv: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) =
                    onScroll(dy, !rv.canScrollVertically(-1))
            })
        } else {
            scroller.setOnScrollChangeListener { _, _, y, _, oldY -> onScroll(y - oldY, y <= 0) }
        }
    }

/** The first RecyclerView in [v] (itself included), if any. */
private fun firstRecycler(v: View): androidx.recyclerview.widget.RecyclerView? {
    if (v is androidx.recyclerview.widget.RecyclerView) return v
    if (v is ViewGroup) for (i in 0 until v.childCount) firstRecycler(v.getChildAt(i))?.let { return it }
    return null
}

/** The tag of the frieze in [readingLayout]'s header card. */
internal const val READING_STRIP = "readingStrip"
