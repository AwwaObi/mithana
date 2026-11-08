package com.adhan.widget

import android.content.Context
import android.content.res.ColorStateList
import android.view.MenuItem
import android.view.View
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
    LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setBackgroundColor(context.getColor(R.color.bg))
        addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(CoordinatorLayout(context).apply {
            addView(AppBarLayout(context).apply {
                setBackgroundColor(context.getColor(R.color.bg))
                stateListAnimator = null
                elevation = 0f
                isLiftOnScroll = false
                val density = resources.displayMetrics.density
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
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }
