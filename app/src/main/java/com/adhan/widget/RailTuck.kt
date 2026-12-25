package com.adhan.widget

import android.annotation.SuppressLint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import kotlin.math.abs

/**
 * The side rail slides into the edge it stands at and the page takes its room; a small handle stays
 * on the edge to bring it back as it was (the user, 2026-12-24). The choice is kept ([WideScreen.railTucked]).
 *
 * [holder] stays in the layout, over the page and of no width, so whatever hides or shows it
 * (full-screen reading) takes the handle with it. [onRoom] is told when the page's width changes,
 * then, once the movement has ended, that it has.
 */
class RailTuck(private val holder: View, private val content: View, private val onRoom: (ended: Boolean) -> Unit) {
    private val panel: View = holder.findViewById(R.id.navScroll)
    private val handle: ImageView = holder.findViewById(R.id.navHandle)
    private val ctx = holder.context
    private val d = ctx.resources.displayMetrics.density
    private val rtl get() = holder.layoutDirection == View.LAYOUT_DIRECTION_RTL
    /** Towards the edge the rail stands at: -1 on the left, 1 on the right. */
    private val outward get() = if (rtl) 1f else -1f

    var tucked = false
        private set

    /** Whether hiding or showing it is the choice kept for every screen; not over the Quran, which hides it by itself. */
    var keeps = true

    init {
        // Over the page while it moves and while only the handle is left.
        holder.translationZ = d
        handle.contentDescription = t("أظهر شريط التنقل")
        androidx.appcompat.widget.TooltipCompat.setTooltipText(handle, handle.contentDescription)
        handle.setOnClickListener { set(false, animate = true) }
        pullable()
        // The phone's back gesture starts at the same edge: not on the handle.
        if (android.os.Build.VERSION.SDK_INT >= 29) handle.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            v.systemGestureExclusionRects = listOf(Rect(0, 0, v.width, v.height))
        }
    }

    /**
     * [keep] false: for now only, the user's own choice stays saved as it was (the tour). [tell] false:
     * [onRoom] isn't told, the screen that will use the room is only now being made.
     */
    fun set(tuck: Boolean, animate: Boolean, keep: Boolean = true, tell: Boolean = true) {
        if (tuck == tucked) return
        tucked = tuck
        if (keep && keeps) WideScreen.setRailTucked(ctx, tuck)
        WideScreen.railShown = !tuck
        val width = holder.layoutParams.width
        // Set anew: a margin by reading direction is worked out only then.
        holder.layoutParams = (holder.layoutParams as ViewGroup.MarginLayoutParams).apply { marginEnd = if (tuck) -width else 0 }
        if (tell) onRoom(false)
        listOf(panel, handle, content).forEach { it.animate().cancel() }
        val gone = outward * width
        if (!animate) {
            panel.translationX = if (tuck) gone else 0f
            settle()
            if (tell) onRoom(true)
            return
        }
        // The page is laid out once, at its new width, and slides with the panel to its place.
        panel.visibility = View.VISIBLE
        handle.visibility = View.GONE
        content.translationX = if (tuck) -gone else gone
        val ease = DecelerateInterpolator(1.6f)
        content.animate().translationX(0f).setDuration(MOVE_MS).setInterpolator(ease)
        panel.animate().translationX(if (tuck) gone else 0f).setDuration(MOVE_MS).setInterpolator(ease).withEndAction {
            settle()
            onRoom(true)
            // A screen reader goes on from the button that undoes this.
            (if (tuck) handle else holder.findViewById(R.id.navHide)).sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }

    private fun settle() {
        content.translationX = 0f
        panel.visibility = if (tucked) View.INVISIBLE else View.VISIBLE
        handle.visibility = if (tucked) View.VISIBLE else View.GONE
        if (!tucked) return
        handle.translationX = outward * handle.layoutParams.width
        handle.animate().translationX(0f).setDuration(MOVE_MS / 2)
        showHandle()
    }

    private val fade = Runnable { handle.animate().alpha(FAINT).setDuration(FADE_MS) }

    /** The handle in full, then faint so it doesn't draw the eye from the page (the user, 2026-12-25); it takes a touch all the same. */
    private fun showHandle() {
        handle.removeCallbacks(fade)
        handle.alpha = 1f
        handle.postDelayed(fade, FULL_MS)
    }

    /** The handle can be pulled out as well as tapped. */
    @SuppressLint("ClickableViewAccessibility")
    private fun pullable() {
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var from = 0f
        handle.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    from = e.rawX
                    handle.animate().cancel()
                    handle.translationX = 0f
                    showHandle()
                }
                MotionEvent.ACTION_MOVE -> if (tucked && abs(e.rawX - from) > slop && (e.rawX - from) * outward < 0) {
                    v.isPressed = false
                    v.cancelLongPress()
                    set(false, animate = true)
                    return@setOnTouchListener true
                }
            }
            !tucked  // once pulled out, the rest of the movement is not a tap
        }
    }

    private companion object {
        const val MOVE_MS = 240L

        /** How long the handle shows in full, how long it takes to fade, and what is left of it. */
        const val FULL_MS = 3000L
        const val FADE_MS = 600L
        const val FAINT = 0.25f
    }
}
