package com.adhan.widget

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import kotlin.math.ceil

/**
 * A plain shape with the app's chamfered (cut) corners: what a GradientDrawable gives for rounded
 * ones. [corner] and [strokeWidth] are in pixels; leave [fill] out for an outline alone.
 */
fun cutShape(
    fill: Int = Color.TRANSPARENT,
    corner: Float,
    strokeWidth: Float = 0f,
    strokeColor: Int = Color.TRANSPARENT,
): Drawable {
    val shape = MaterialShapeDrawable(
        ShapeAppearanceModel.builder().setAllCorners(CornerFamily.CUT, corner).build(),
    )
    shape.fillColor = ColorStateList.valueOf(fill)
    if (strokeWidth <= 0f) return shape
    shape.setStroke(strokeWidth, strokeColor)
    // The stroke is drawn astride the edge: inset by half of it so the straight sides aren't clipped.
    // The inset must not count as padding, or setting this as a background would replace the view's own.
    return object : InsetDrawable(shape, ceil(strokeWidth / 2).toInt()) {
        override fun getPadding(padding: Rect) = false
    }
}

/** Gives a card the app's chamfered corners, [corner] pixels deep. */
fun MaterialCardView.cutCorners(corner: Float) {
    shapeAppearanceModel = shapeAppearanceModel.toBuilder().setAllCorners(CornerFamily.CUT, corner).build()
}

/**
 * The design system's three cut sizes, in dp (2026-11-25): [SMALL] for icons, buttons and chips,
 * [MEDIUM] for cards, [LARGE] for panels and the player. No circles, pills or diamonds.
 */
object Shapes {
    const val SMALL = 6f
    const val MEDIUM = 10f
    const val LARGE = 16f

    /** [cutShape] at one of the sizes above ([cutDp]), with an optional [stroke]. */
    fun cut(ctx: android.content.Context, cutDp: Float, color: Int, stroke: Int? = null, strokeDp: Float = 1f): Drawable {
        val d = ctx.resources.displayMetrics.density
        return if (stroke == null) cutShape(color, cutDp * d) else cutShape(color, cutDp * d, strokeDp * d, stroke)
    }
}
