package com.adhan.widget

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Explanations out of sight: the text under an option is hidden and a (!) right after the
 * option's title shows it in a small dialog. The text is read when the (!) is tapped, so one
 * that changes with the choices stays up to date.
 */
object InfoHints {
    /** A (!) that shows [text] under [title]. */
    fun button(anchor: View, title: () -> CharSequence, text: () -> CharSequence): ImageView {
        val ctx = anchor.context
        val d = ctx.resources.displayMetrics.density
        val pad = (7 * d).toInt()
        return ImageView(ctx).apply {
            setImageResource(R.drawable.ic_info)
            imageTintList = ColorStateList.valueOf(ctx.getColor(R.color.primary))
            setPadding(pad, pad, pad, pad)
            background = ctx.getDrawable(R.drawable.row_ripple)
            contentDescription = "${title()} · ${t("معلومات")}"
            setOnClickListener {
                val message = text()
                if (message.isBlank()) return@setOnClickListener
                MaterialAlertDialogBuilder(ctx).setTitle(title()).setMessage(message)
                    .setPositiveButton(t("فهمت"), null).show()
            }
        }
    }

    /**
     * Hides [hint] and puts its (!) after [anchor], or after the nearest plain title above it in
     * the same parent; with none, the (!) takes the hint's place.
     */
    fun fold(hint: TextView, anchor: TextView? = null) {
        val parent = hint.parent as? ViewGroup ?: return
        // A hint right under a switch belongs to that switch.
        val switch = if (anchor == null) parent.getChildAt(parent.indexOfChild(hint) - 1) as? CompoundButton else null
        val label = anchor ?: if (switch != null) null else (parent.indexOfChild(hint) - 1 downTo 0).asSequence()
            .map { parent.getChildAt(it) }
            .firstOrNull { it is TextView && it !is Button && it !is CompoundButton && it.visibility == View.VISIBLE } as TextView?
        hint.visibility = View.GONE
        val d = hint.resources.displayMetrics.density
        val size = (32 * d).toInt()
        if (label == null && switch != null) {
            val info = button(switch, { switch.text }, { hint.text })
            val index = parent.indexOfChild(switch)
            val params = switch.layoutParams
            parent.removeView(switch)
            val row = LinearLayout(switch.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = L.direction
            }
            row.addView(info, LinearLayout.LayoutParams(size, size).apply { marginEnd = (4 * d).toInt() })
            row.addView(switch, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            parent.addView(row, index, params)
            return
        }
        if (label == null) {
            val info = button(hint, { t("معلومات") }, { hint.text })
            parent.addView(info, parent.indexOfChild(hint), ViewGroup.MarginLayoutParams(size, size))
            return
        }
        val info = button(label, { label.text }, { hint.text })
        attach(label, info)
    }

    /** Puts [info] on the same line right after [label] (wrapping the label in a row). */
    fun attach(label: TextView, info: View) {
        val parent = label.parent as? ViewGroup ?: return
        val d = label.resources.displayMetrics.density
        val size = (32 * d).toInt()
        val index = parent.indexOfChild(label)
        val params = label.layoutParams
        parent.removeView(label)
        val gap = (2 * d).toInt()
        val row = object : LinearLayout(label.context) {
            // A long label must leave room for the (!) beside it instead of pushing it out of the row.
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                    val room = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight - size - gap
                    if (room > 0 && label.maxWidth != room) label.maxWidth = room
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = L.direction
        }
        row.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(info, LinearLayout.LayoutParams(size, size).apply { marginStart = gap })
        // The row takes the label's place, with its margins.
        val rowParams = when (params) {
            is LinearLayout.LayoutParams -> LinearLayout.LayoutParams(params).apply { width = ViewGroup.LayoutParams.MATCH_PARENT; height = ViewGroup.LayoutParams.WRAP_CONTENT; weight = 0f }
            is ViewGroup.MarginLayoutParams -> ViewGroup.MarginLayoutParams(params).apply { width = ViewGroup.LayoutParams.MATCH_PARENT; height = ViewGroup.LayoutParams.WRAP_CONTENT }
            else -> ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        parent.addView(row, index, rowParams)
    }
}
