package com.adhan.widget

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton

internal object QuranSimilarSheet {

    fun show(
        ctx: Context,
        ayah: Int,
        quranFont: Typeface?,
        ayahLabel: (Int) -> String,
        onJump: (Int) -> Unit,
    ): BottomSheetDialog {
        val sheet = BottomSheetDialog(ctx)
        val density = ctx.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        fun column() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun label(value: String, style: Int) = TextView(ctx).apply {
            text = value
            setTextAppearance(style)
            setTextColor(ctx.getColor(R.color.on_surface))
            setPadding(0, dp(8), 0, dp(6))
        }
        fun ayahText(a: Int, changed: List<IntRange>): TextView {
            val original = SpannableString(QuranData.tied(QuranData.display(a)))
            for (range in changed) {
                original.setSpan(BackgroundColorSpan(ctx.getColor(R.color.primary_container)),
                    range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                original.setSpan(ForegroundColorSpan(ctx.getColor(R.color.on_primary_container)),
                    range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return label("", R.style.Text_BodyLarge).apply {
                text = original
                typeface = quranFont
                textSize = 25f
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                textDirection = View.TEXT_DIRECTION_RTL
                gravity = Gravity.START
                setLineSpacing(0f, 1.6f)
                setTextIsSelectable(true)
            }
        }

        val root = column().apply {
            layoutDirection = L.direction
            setPadding(dp(20), dp(14), dp(20), dp(12))
        }
        root.addView(label(t("المتشابهات اللفظية"), R.style.Text_TitleLarge).apply { backClosing(sheet) })
        val navigator = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        val positionLabel = label("", R.style.Text_LabelLarge).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val previous = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_arrow_back)
            contentDescription = t("المتشابه السابق")
        }
        val next = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_arrow_back)
            rotation = 180f
            contentDescription = t("المتشابه التالي")
        }
        navigator.addView(previous)
        navigator.addView(positionLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        navigator.addView(next)
        navigator.visibility = View.GONE
        root.addView(navigator)

        val content = column()
        val scroll = NestedScrollView(ctx).apply { addView(content) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val spinner = ProgressBar(ctx).apply { contentDescription = t("جارٍ البحث عن المتشابهات…") }
        content.addView(spinner, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(16)
        })
        sheet.setContentView(root)
        sheet.behavior.skipCollapsed = true
        sheet.setOnShowListener {
            sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { panel ->
                panel.layoutParams = panel.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
            }
            sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
        sheet.show()

        val main = android.os.Handler(android.os.Looper.getMainLooper())
        kotlin.concurrent.thread(name = "QuranSimilarity", isDaemon = true) {
            val matches = QuranSimilarData.find(ayah)
            main.post {
                if (!sheet.isShowing) return@post
                navigator.visibility = if (matches.isEmpty()) View.GONE else View.VISIBLE
                var position = 0
                fun render() {
                    val other = matches.getOrNull(position)
                    val differences = other?.let { QuranSimilarData.differences(ayah, it) }
                    positionLabel.text = t("المقارنة {0} من {1}", position + 1, matches.size)
                    previous.isEnabled = position > 0
                    next.isEnabled = position < matches.lastIndex
                    content.removeAllViews()
                    content.addView(label(ayahLabel(ayah), R.style.Text_TitleMedium))
                    content.addView(ayahText(ayah, differences?.first.orEmpty()))
                    if (other != null && differences != null) {
                        content.addView(label(ayahLabel(other), R.style.Text_TitleMedium))
                        content.addView(ayahText(other, differences.second))
                        val note = if (differences.first.isEmpty() && differences.second.isEmpty()) {
                            t("الكلمات متطابقة عند تجاهل التشكيل وعلامات الوقف.")
                        } else {
                            t("الكلمات المظللة تبيّن مواضع الاختلاف في المقارنة.")
                        }
                        content.addView(label(note, R.style.Text_BodySmall))
                        content.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                            text = t("انتقل إلى الآية المقارنة")
                            setOnClickListener {
                                sheet.dismiss()
                                onJump(other)
                            }
                        })
                    } else {
                        content.addView(label(t("ما ظهرت آيات قريبة لفظيًا لهذه الآية."), R.style.Text_BodyMedium))
                    }
                    scroll.scrollTo(0, 0)
                }
                previous.setOnClickListener { position--; render() }
                next.setOnClickListener { position++; render() }
                render()
            }
        }
        return sheet
    }
}
