package com.adhan.widget

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/*
 * What each tajweed colour means: the guide, and its strip under the mushaf in full screen.
 */

/** What each tajweed colour in the mushaf stands for: the colour, its rule and a short word on it. */
internal fun QuranFragment.tajweedGuideDialog() {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val font = runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding(dp(20), dp(4), dp(20), dp(8))
    }
    box.addView(TextView(ctx).apply {
        text = t("كل لون في المصحف يدلّ على حكم من أحكام التجويد:")
        setTextAppearance(R.style.Text_BodyMedium)
        setTextColor(ctx.getColor(R.color.on_surface_variant))
        setPadding(0, 0, 0, dp(8))
    })
    for (r in Tajweed.rules) {
        box.addView(MaterialCardView(ctx).apply {
            setCardBackgroundColor(ctx.getColor(R.color.surface))
            strokeColor = ctx.getColor(R.color.outline)
            strokeWidth = dp(1)
            radius = dp(16).toFloat()
            cardElevation = 0f
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                // The colour as it shows on the page.
                addView(View(ctx).apply {
                    background = Shapes.cut(ctx, Shapes.SMALL, r.color)
                }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { topMargin = dp(3); marginEnd = dp(12) })
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(ctx).apply {
                        text = r.name
                        setTextAppearance(R.style.Text_TitleMedium)
                        setTextColor(r.color)
                        typeface = Typeface.create(typeface, Typeface.BOLD)
                    })
                    addView(TextView(ctx).apply {
                        text = r.label
                        setTextAppearance(R.style.Text_LabelMedium)
                        setTextColor(ctx.getColor(R.color.on_surface))
                        setPadding(0, dp(2), 0, dp(4))
                    })
                    addView(TextView(ctx).apply {
                        text = r.explain
                        setTextAppearance(R.style.Text_BodySmall)
                        setTextColor(ctx.getColor(R.color.on_surface_variant))
                        setLineSpacing(0f, 1.15f)
                    })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })
    }
    box.addView(TextView(ctx).apply {
        text = t("مواضع الأحكام من مشروع quran-tajweed (رخصة CC BY).")
        setTextAppearance(R.style.Text_BodySmall)
        setTextColor(ctx.getColor(R.color.on_surface_variant))
        setPadding(0, dp(12), 0, 0)
    })
    MaterialAlertDialogBuilder(ctx)
        .setTitle(t("دليل ألوان التجويد"))
        .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
        .setPositiveButton(t("إغلاق"), null)
        .show().also(::own)
}

/**
 * Under the mushaf in full screen, as in a printed tajweed mushaf: a thin bordered strip of two
 * rows, each colour with a few words.
 */
internal fun QuranFragment.tajweedStrip(ctx: Context, d: Float): View {
    val rules = Tajweed.rules
    val strip = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding((10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(ctx.getColor(R.color.surface))
            setStroke((1 * d).toInt().coerceAtLeast(1), ctx.getColor(R.color.outline))
        }
    }
    for (row in rules.chunked(4)) {
        val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 4) {
            val r = row.getOrNull(i)
            line.addView(TextView(ctx).apply {
                if (r != null) {
                    text = r.short
                    setTextAppearance(R.style.Text_LabelSmall)
                    setTextColor(ctx.getColor(R.color.on_surface))
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    compoundDrawablePadding = (4 * d).toInt()
                    val dot = Shapes.cut(ctx, Shapes.SMALL * 0.6f, r.color).apply { setBounds(0, 0, (9 * d).toInt(), (9 * d).toInt()) }
                    setCompoundDrawablesRelative(dot, null, null, null)
                    setPadding(0, (2 * d).toInt(), 0, (2 * d).toInt())
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        strip.addView(line)
    }
    return strip
}
