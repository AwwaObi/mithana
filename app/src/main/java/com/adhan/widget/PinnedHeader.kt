package com.adhan.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

/**
 * A ScrollView whose content fades out only at its top edge, where it passes under a pinned
 * header ([pinHeader]); the bottom edge stays sharp.
 */
class TopFadeScrollView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : ScrollView(ctx, attrs) {
    override fun getBottomFadingEdgeStrength() = 0f

    // The page runs under the header card (its top padding); the fade belongs at the screen's
    // edge, not at the padding's line.
    override fun isPaddingOffsetRequired() = true
    override fun getTopPaddingOffset() = -paddingTop
}

/**
 * The header card (the user's sketch, 2026-12-02): a card with the outline, hanging from
 * the top of the screen a little in from both sides, its lower corners cut ([Shapes.LARGE]), the
 * top edge running off the screen. Holds the title row and the frieze.
 */
fun headerCard(ctx: Context): LinearLayout {
    val d = ctx.resources.displayMetrics.density
    val shape = MaterialShapeDrawable(
        ShapeAppearanceModel.builder()
            .setBottomLeftCorner(CornerFamily.CUT, Shapes.LARGE * d)
            .setBottomRightCorner(CornerFamily.CUT, Shapes.LARGE * d)
            .build(),
    ).apply {
        fillColor = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
        setStroke(d, ctx.getColor(R.color.outline))
    }
    return LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        // No white of its own (the user, 2026-12-03): the screen's own background and lattice,
        // lined up with the lattice around it, so only its outline shows and the page scrolling
        // under it stays hidden. The outline is drawn a little above the view so its top line
        // never shows.
        background = android.graphics.drawable.LayerDrawable(arrayOf(
            ScreenBackdrop(this, Shapes.LARGE * d),
            InsetDrawable(shape, 0, -(2 * d).toInt(), 0, 0),
        ))
        // A shape of its own: resizing the one in the background asks for the outline again, without end.
        val edge = MaterialShapeDrawable(shape.shapeAppearanceModel)
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                edge.setBounds(0, -(2 * d).toInt(), view.width, view.height)
                edge.getOutline(outline)
            }
        }
        // A clear shadow under it, following its cut corners (the user, 2026-12-03).
        elevation = HEADER_SHADOW_DP * d
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            outlineSpotShadowColor = 0xFF000000.toInt()
            outlineAmbientShadowColor = 0xFF000000.toInt()
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = (HEADER_SIDE_DP * d).toInt()
            marginEnd = marginStart
            bottomMargin = (8 * d).toInt()
        }
    }
}

/** How far the header card stands in from the screen's sides. */
const val HEADER_SIDE_DP = 12

/** The header card's lift, for its shadow. */
const val HEADER_SHADOW_DP = 6f

/** The card ends at its frieze (the user, 2026-12-02): no line or gap under it, the card's edge closes it. */
fun endCardAtFrieze(card: ViewGroup) {
    for (i in 0 until card.childCount) {
        val strip = card.getChildAt(i) as? ZelligeStripView ?: continue
        strip.bottomLine = false
        (strip.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin = 0
    }
    card.setPadding(card.paddingLeft, card.paddingTop, card.paddingRight, 0)
}

/**
 * The tab's title row and frieze in the header card on top of its page (the user, 2026-12-02):
 * the first [count] views of [scroll]'s page move into the card. Scrolling down slides the card up
 * out of the way; scrolling up brings it straight back. The page's top edge fades out very lightly.
 * The card casts a clear shadow ([headerCard], the user 2026-12-03).
 */
fun pinHeader(scroll: ScrollView, count: Int): View {
    val ctx = scroll.context
    val d = ctx.resources.displayMetrics.density
    val page = scroll.getChildAt(0) as LinearLayout
    // Inside the card the title and frieze keep 16dp from its sides, like a toolbar's title.
    val side = (16 * d).toInt()

    val header = headerCard(ctx).apply { setPadding(side, 0, side, 0) }
    repeat(count) {
        val v = page.getChildAt(0) ?: return@repeat
        page.removeViewAt(0)
        header.addView(v)
    }
    endCardAtFrieze(header)
    // No room above the title (the user, 2026-12-03).
    (header.getChildAt(0) as? ViewGroup)?.let { row ->
        for (i in 0 until row.childCount) (row.getChildAt(i).layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = 0
    }
    page.setPadding(page.paddingLeft, 0, page.paddingRight, page.paddingBottom)
    val gap = (8 * d).toInt()
    scroll.clipToPadding = false
    scroll.isVerticalFadingEdgeEnabled = true
    scroll.setFadingEdgeLength(gap)
    header.addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
        if (bottom - top != oldBottom - oldTop) {
            scroll.setPadding(scroll.paddingLeft, v.height + gap, scroll.paddingRight, scroll.paddingBottom)
        }
    }
    scroll.setOnScrollChangeListener { _, _, y, _, oldY ->
        val room = (header.height + gap).toFloat()
        header.translationY = if (y <= 0) 0f else (header.translationY - (y - oldY)).coerceIn(-room, 0f)
        header.invalidate()  // its backdrop lines up with the still lattice at its new place
    }
    return android.widget.FrameLayout(ctx).apply {
        layoutDirection = L.direction
        addView(scroll, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(header, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = (HEADER_SIDE_DP * d).toInt()
            marginEnd = marginStart
        })
    }
}

/** Draws the header cards at or below this view again, when the page itself has moved in the window. */
fun View.redrawBackdrops() {
    if (background is ScreenBackdrop) invalidate()
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).redrawBackdrops()
}

/**
 * The header card's background: the screen's own colour and lattice, lined up with the lattice
 * around it, kept to the card's shape (its lower corners cut). Solid for now; the frosted glass the
 * user chose (2026-12-03) is not built yet. Redrawn as the card moves ([pinHeader] invalidates it).
 */
class ScreenBackdrop(private val view: View, private val cut: Float) : android.graphics.drawable.Drawable() {
    private val lattice = ZelligeLatticeDrawable.of(view.context)
    private val fill = android.graphics.Paint().apply { color = view.context.getColor(R.color.bg) }
    private val at = IntArray(2)
    private val origin = IntArray(2)
    /** The card's shape, made again only when its size changes (it is drawn on every scroll step). */
    private val shape = android.graphics.Path()
    /** The view whose background the lattice is, found once: beside the rail it is the whole window's page. */
    private var content: View? = null

    override fun onBoundsChange(b: android.graphics.Rect) {
        shape.rewind()
        shape.moveTo(b.left.toFloat(), b.top.toFloat()); shape.lineTo(b.right.toFloat(), b.top.toFloat())
        shape.lineTo(b.right.toFloat(), b.bottom - cut); shape.lineTo(b.right - cut, b.bottom.toFloat())
        shape.lineTo(b.left + cut, b.bottom.toFloat()); shape.lineTo(b.left.toFloat(), b.bottom - cut); shape.close()
    }

    override fun draw(canvas: android.graphics.Canvas) {
        canvas.save()
        canvas.clipPath(shape)
        drawScreen(canvas)
        canvas.restore()
    }

    /** The screen's own colour and lattice, placed as behind the whole screen. */
    private fun drawScreen(canvas: android.graphics.Canvas) {
        canvas.drawRect(bounds, fill)
        val content = content ?: view.rootView.run {
            findViewById<View>(R.id.root)?.takeIf { it.background is ZelligeLatticeDrawable } ?: findViewById<View>(R.id.content)
        }?.also { content = it } ?: return
        view.getLocationInWindow(at)
        content.getLocationInWindow(origin)
        if (lattice.bounds.width() != content.width || lattice.bounds.height() != content.height) {
            lattice.setBounds(0, 0, content.width, content.height)
        }
        canvas.save()
        canvas.clipRect(bounds)
        canvas.translate((origin[0] - at[0]).toFloat(), (origin[1] - at[1]).toFloat())
        lattice.draw(canvas)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
