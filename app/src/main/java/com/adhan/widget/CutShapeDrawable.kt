package com.adhan.widget

import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.util.AttributeSet
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import org.xmlpull.v1.XmlPullParser

/**
 * A plain background with the app's cut corners, written in a drawable XML as
 * `<drawable class="com.adhan.widget.CutShapeDrawable" app:cutSize app:cutFill app:cutStroke
 * app:cutStrokeWidth />` — what a `<shape>` with `<corners>` gives for rounded ones (the user,
 * 2026-12-02: no rounded corners or pills). App screens only: a home-screen widget can't load it.
 *
 * The app's colours follow the screen's theme (`?attr/pal…`), so they are looked up again once the
 * theme arrives ([applyTheme]), and the drawable is never cached across themes.
 */
class CutShapeDrawable : MaterialShapeDrawable() {
    private var res: Resources? = null
    private var fillId = 0
    private var strokeId = 0
    private var strokeWidthPx = 0f

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        val a = r.obtainAttributes(attrs, R.styleable.CutShape)
        val d = r.displayMetrics.density
        shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCorners(CornerFamily.CUT, a.getDimension(R.styleable.CutShape_cutSize, Shapes.SMALL * d)).build()
        fillId = a.getResourceId(R.styleable.CutShape_cutFill, 0)
        strokeId = a.getResourceId(R.styleable.CutShape_cutStroke, 0)
        strokeWidthPx = a.getDimension(R.styleable.CutShape_cutStrokeWidth, 0f)
        a.recycle()
        res = r
        colours(theme)
    }

    override fun canApplyTheme() = true

    override fun applyTheme(t: Resources.Theme) {
        super.applyTheme(t)
        colours(t)
    }

    private fun colours(theme: Resources.Theme?) {
        val r = res ?: return
        fun colour(id: Int): ColorStateList =
            if (id == 0) ColorStateList.valueOf(Color.TRANSPARENT) else r.getColorStateList(id, theme)
        fillColor = colour(fillId)
        if (strokeWidthPx > 0f) setStroke(strokeWidthPx, colour(strokeId))
    }

    /** Not cached by Resources: a cached copy would keep the colours of the theme it was made in. */
    override fun getConstantState(): ConstantState? = null
}
