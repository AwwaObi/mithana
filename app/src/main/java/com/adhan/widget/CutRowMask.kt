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
 * The mask of the rows' press highlight (`res/drawable/row_ripple.xml`): the cards' cut corners
 * ([Shapes.MEDIUM]) instead of a rounded rectangle (the user, 2026-12-02). Only its shape matters,
 * so it needs no theme.
 */
class CutRowMask : MaterialShapeDrawable() {
    init {
        fillColor = ColorStateList.valueOf(Color.WHITE)
    }

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCorners(CornerFamily.CUT, Shapes.MEDIUM * r.displayMetrics.density).build()
    }
}
