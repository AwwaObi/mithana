package com.adhan.widget

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

/*
 * The rows above the mushaf: joined into one strip on a wide screen, and the phone's own header.
 */

/** On a wide screen, the Mushaf's top strip and bottom bar this tall (half the usual 48 dp + padding). */
private const val COMPACT_BAR_DP = 32

/**
 * A wide screen: the phone's two rows (the place and the tools; where to go and the text's size)
 * in one, so the Quran gets that height back.
 */
internal fun QuranFragment.joinTopRows(view: View) {
    val tools = view.findViewById<LinearLayout>(R.id.infoBar) ?: return
    val below = view.findViewById<LinearLayout>(R.id.readingHeader) ?: return
    val moved = listOf(R.id.lblPos, R.id.btnSuras, R.id.btnJuz, R.id.btnGoto, R.id.btnSimilarPage, R.id.btnResume, R.id.readerFontControls)
        .mapNotNull { view.findViewById<View>(it) }
    for (v in moved) {
        (v.parent as ViewGroup).removeView(v)
        // Each at its own width, on one line; the place («صفحة … · الجزء …») takes the room left.
        val isPlace = v.id == R.id.lblPos
        tools.addView(v, LinearLayout.LayoutParams(
            if (isPlace) 0 else ViewGroup.LayoutParams.WRAP_CONTENT, (48 * d).toInt(), if (isPlace) 1f else 0f))
        (v as? TextView)?.apply {
            maxLines = 1
            if (this !is MaterialButton) {
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
            }
        }
    }
    // One thin strip in all (the user's sketch, 2026-11-25): the surah's name and the row of
    // buttons go; the row that held them is empty now, and only the wird's bar stays under it.
    tools.removeView(view.findViewById(R.id.placeBox))
    below.removeView(view.findViewById(R.id.readerQuickControls))
    view.findViewById<View>(R.id.btnSimilarPage)?.visibility = View.VISIBLE
    view.findViewById<View>(R.id.btnStripMore)?.visibility = View.GONE
    view.findViewById<MaterialButton>(R.id.btnReading)?.let { androidx.appcompat.widget.TooltipCompat.setTooltipText(it, it.contentDescription) }
    // Half as tall (the user, 2026-11-25): every control in the strip at the compact height,
    // without the buttons' own top and bottom insets, and no padding round the strip.
    val h = (COMPACT_BAR_DP * d).toInt()
    // One grid for the strip (the user, 2026-11-25): every control the same height, the same
    // gap between them, no box round any but «خيارات القراءة», the one filled button.
    fun flatten(v: View) {
        (v as? MaterialButton)?.apply {
            insetTop = 0
            insetBottom = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(paddingLeft, 0, paddingRight, 0)
            if (id != R.id.btnReading) strokeWidth = 0
        }
        (v as? com.google.android.material.card.MaterialCardView)?.strokeWidth = 0
        if (v is ViewGroup) for (i in 0 until v.childCount) flatten(v.getChildAt(i))
    }
    var first = true
    for (i in 0 until tools.childCount) {
        val v = tools.getChildAt(i)
        (v.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.height = h
            it.marginStart = if (first) 0 else (8 * d).toInt()
            it.marginEnd = 0
            it.gravity = Gravity.CENTER_VERTICAL
            v.layoutParams = it
        }
        if (v.visibility != View.GONE) first = false
        flatten(v)
        v.minimumHeight = 0
    }
    tools.gravity = Gravity.CENTER_VERTICAL
    // A little room round the size between «A−» and «A+».
    view.findViewById<TextView>(R.id.lblQuickFontSize)?.let { it.setPadding((6 * d).toInt(), 0, (6 * d).toInt(), 0) }
    // In order (the user, 2026-11-25): where you are and how to move, at the start; the room
    // between; the reading tools together at the end, «خيارات القراءة» last.
    val order = listOf(
        R.id.btnBack, R.id.lblPos, R.id.btnSuras, R.id.btnJuz, R.id.btnGoto, 0,
        R.id.btnSearch, R.id.btnSimilarPage, R.id.btnResume, R.id.btnMarks, R.id.readerFontControls,
        R.id.btnFullscreen, R.id.btnStripMore, R.id.btnReading, R.id.btnHeaderToggle,
    )
    val all = (0 until tools.childCount).map { tools.getChildAt(it) }
    tools.removeAllViews()
    var groupStart = true
    for (id in order + all.map { it.id }.filter { it !in order }) {
        if (id == 0) {
            tools.addView(android.widget.Space(view.context), LinearLayout.LayoutParams(0, h, 1f))
            groupStart = true
            continue
        }
        val v = all.firstOrNull { it.id == id } ?: continue
        val width = v.layoutParams?.width?.takeIf { it > 0 } ?: ViewGroup.LayoutParams.WRAP_CONTENT
        tools.addView(v, LinearLayout.LayoutParams(width, h).apply {
            marginStart = if (groupStart) 0 else (8 * d).toInt()
            gravity = Gravity.CENTER_VERTICAL
        })
        if (v.visibility != View.GONE) groupStart = false
    }
    tools.setPadding((12 * d).toInt(), (2 * d).toInt(), (12 * d).toInt(), (2 * d).toInt())
    view.findViewById<LinearLayout>(R.id.readingHeader)?.let { it.setPadding(it.paddingLeft, 0, it.paddingRight, 0) }
    // Not enough room (an open fold held upright, «آخر قراءة» shown): «المتشابهات» and
    // «آخر قراءة» go into «⋯» (the user, 2026-11-27); the tools keep their full size.
    view.findViewById<MaterialButton>(R.id.btnStripMore)?.apply {
        contentDescription = t("المزيد")
        androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
        setOnClickListener { anchor ->
            androidx.appcompat.widget.PopupMenu(anchor.context, anchor, Gravity.START).apply {
                for (id in stripCollapsible) {
                    val b = view.findViewById<MaterialButton>(id) ?: continue
                    if ((b.getTag(R.id.btnStripMore) as? Int ?: b.visibility) != View.VISIBLE) continue
                    menu.add(b.text).setOnMenuItemClickListener { b.performClick(); true }
                }
            }.show()
        }
    }
    tools.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitStrip(tools) }
}

/** The strip's buttons that go into «⋯» when the row runs out of room. */
private val stripCollapsible = listOf(R.id.btnSimilarPage, R.id.btnResume)

/**
 * The phone's two rows (the user, 2026-12-25): the surah's name opens the list of surahs; the first
 * row stays on top while the second goes up behind it; «⋯» holds «المتشابهات اللفظية» and folds the
 * second row (the way to more room with the pages, which don't scroll it away).
 */
internal fun QuranFragment.setupPhoneHeader(view: View) {
    val row = view.findViewById<View>(R.id.infoBar)
    val header = view.findViewById<View>(R.id.quranHeaderContainer)
    view.findViewById<View>(R.id.placeBox).apply {
        setOnClickListener { if (QuranData.loaded) chooseSura() }
        ViewCompat.setAccessibilityDelegate(this, object : androidx.core.view.AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Button::class.java.name
                info.addAction(androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_CLICK, getString(R.string.ui_064)))
            }
        })
    }
    row.translationZ = 1f
    row.outlineProvider = null
    row.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
        if (header.minimumHeight != bottom - top) header.minimumHeight = bottom - top
    }
    view.findViewById<AppBarLayout>(R.id.readingAppBar).addOnOffsetChangedListener(
        AppBarLayout.OnOffsetChangedListener { _, offset -> row.translationY = -offset.toFloat() })
    view.findViewById<MaterialButton>(R.id.btnStripMore).apply {
        contentDescription = t("المزيد")
        androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
        setOnClickListener { anchor ->
            androidx.appcompat.widget.PopupMenu(anchor.context, anchor, Gravity.END).apply {
                val resume = view.findViewById<MaterialButton>(R.id.btnResume)
                if (resumeWanted) menu.add(resume.text).setOnMenuItemClickListener { resume.performClick(); true }
                menu.add(t("المتشابهات اللفظية")).setOnMenuItemClickListener {
                    view.findViewById<View>(R.id.btnSimilarPage).performClick()
                    true
                }
                val fold = view.findViewById<View>(R.id.btnHeaderToggle)
                menu.add(fold.contentDescription).setOnMenuItemClickListener { fold.performClick(); true }
            }.show()
        }
    }
    view.findViewById<View>(R.id.btnReading).let { androidx.appcompat.widget.TooltipCompat.setTooltipText(it, it.contentDescription) }
}

/**
 * Checks whether the whole strip fits at full size; if not, hides [stripCollapsible] (their own
 * visibility kept in a tag, so «⋯» lists only what would show) and shows «⋯» instead.
 */
private fun QuranFragment.fitStrip(tools: LinearLayout) {
    val avail = tools.width - tools.paddingLeft - tools.paddingRight
    if (avail <= 0) return
    val more = tools.findViewById<View>(R.id.btnStripMore) ?: return
    val unspec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    fun natural(v: View): Int {
        val lp = v.layoutParams as LinearLayout.LayoutParams
        if (lp.width > 0) return lp.width
        v.measure(unspec, View.MeasureSpec.makeMeasureSpec(lp.height.coerceAtLeast(0), View.MeasureSpec.EXACTLY))
        val natural = v.measuredWidth
        // Back to the size it is laid out at: no new layout may follow, and a text keeps its «…».
        if (v.width > 0 && v.height > 0) v.measure(
            View.MeasureSpec.makeMeasureSpec(v.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY),
        )
        return natural
    }
    var need = 0
    var foldable = 0  // what «⋯» would free
    for (i in 0 until tools.childCount) {
        val v = tools.getChildAt(i)
        val lp = v.layoutParams as? LinearLayout.LayoutParams ?: continue
        if (v === more || v is android.widget.Space) continue
        if (v.id in stripCollapsible) {
            val wanted = v.getTag(R.id.btnStripMore) as? Int ?: v.visibility
            // Its own margins, as for every other child (not a guessed gap).
            if (wanted != View.GONE) natural(v).let { w -> need += lp.marginStart + lp.marginEnd + w; foldable += lp.marginStart + lp.marginEnd + w }
            continue
        }
        if (v.visibility == View.GONE) continue
        need += lp.marginStart + lp.marginEnd + natural(v)
    }
    // «⋯» takes room too: fold only when that leaves more room than it takes.
    val moreLp = more.layoutParams as LinearLayout.LayoutParams
    val collapse = need > avail && foldable > moreLp.marginStart + moreLp.marginEnd + natural(more)
    var changed = false
    for (id in stripCollapsible) {
        val v = tools.findViewById<View>(id) ?: continue
        val saved = v.getTag(R.id.btnStripMore) as? Int
        if (collapse && saved == null) {
            v.setTag(R.id.btnStripMore, v.visibility)
            v.visibility = View.GONE
            changed = true
        } else if (!collapse && saved != null) {
            v.setTag(R.id.btnStripMore, null)
            v.visibility = saved
            changed = true
        }
    }
    // Still short after that: the place («صفحة … · الجزء …») shortens with «…», never the tools.
    tools.findViewById<View>(R.id.lblPos)?.let { pos ->
        val lp = pos.layoutParams as LinearLayout.LayoutParams
        val w = if (collapse) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
        val weight = if (collapse) 1f else 0f
        if (lp.width != w || lp.weight != weight) {
            lp.width = w
            lp.weight = weight
            pos.layoutParams = lp
            changed = true
        }
    }
    // ...and the empty gap between the two groups leaves all the room left to the place.
    for (i in 0 until tools.childCount) {
        val gapView = tools.getChildAt(i) as? android.widget.Space ?: continue
        val lp = gapView.layoutParams as LinearLayout.LayoutParams
        val weight = if (collapse) 0f else 1f
        if (lp.weight != weight) {
            lp.weight = weight
            gapView.layoutParams = lp
            changed = true
        }
    }
    val moreVis = if (collapse) View.VISIBLE else View.GONE
    if (more.visibility != moreVis) {
        more.visibility = moreVis
        changed = true
    }
    if (changed) tools.post { tools.requestLayout() }
}
