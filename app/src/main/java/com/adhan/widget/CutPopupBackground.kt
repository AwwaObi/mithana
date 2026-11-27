package com.adhan.widget

import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Rect
import android.util.AttributeSet
import android.util.TypedValue
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import org.xmlpull.v1.XmlPullParser

/**
 * The background of every popup menu («⋯», the adhkar sections…): the cards' cut corners
 * ([Shapes.MEDIUM], like the dialogs) instead of Material's rounded one. Named from
 * `res/drawable/popup_cut.xml`; the popup's theme arrives in [applyTheme] (inflation has none),
 * and gives the app's palette (light / dark, the chosen colours) and corner setting.
 */
class CutPopupBackground : MaterialShapeDrawable() {
    private val pad = Rect()
    private var density = 1f

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        density = r.displayMetrics.density
        // Material's own popup background has 8dp above and below the items.
        pad.set(0, (8 * density).toInt(), 0, (8 * density).toInt())
        shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCorners(CornerFamily.CUT, Shapes.MEDIUM * density).build()
        if (theme != null) applyTheme(theme)
    }

    override fun canApplyTheme() = true

    override fun applyTheme(t: Resources.Theme) {
        super.applyTheme(t)
        val tv = TypedValue()
        fun value(attr: Int, fallback: Int) = if (t.resolveAttribute(attr, tv, true)) tv.data else fallback
        val surface = value(com.google.android.material.R.attr.colorSurface, 0xFFFFFFFF.toInt())
        val outline = value(com.google.android.material.R.attr.colorOutline, 0x22000000)
        val family = value(R.attr.adhanCornerFamily, CornerFamily.CUT)
        shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCorners(family, Shapes.MEDIUM * density).build()
        fillColor = ColorStateList.valueOf(value(R.attr.palSurface, surface))
        setStroke(density, value(R.attr.palOutline, outline))
    }

    /**
     * Not cached by Resources: a cached copy would be a plain MaterialShapeDrawable that keeps the
     * colours of the mode it was first made in (light after a switch to dark, the old palette…).
     */
    override fun getConstantState(): ConstantState? = null

    override fun getPadding(padding: Rect): Boolean {
        padding.set(pad)
        return true
    }
}
