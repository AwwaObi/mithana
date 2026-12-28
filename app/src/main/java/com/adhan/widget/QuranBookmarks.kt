package com.adhan.widget

import android.content.res.ColorStateList
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/*
 * Bookmarks: as many named places as wanted, and the menu of an ayah that adds them.
 */

internal class Mark(var name: String, var ayah: Int, var pos: Int, var offset: Int)

/** Long-press on an ayah: a new bookmark here, or move / remove an existing one. */
internal fun QuranFragment.ayahMenu(a: Int) {
    list.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    val marks = loadMarks()
    val here = marks.filter { it.ayah == a }
    val others = marks.filter { it.ayah != a }
    val options = buildList {
        if (QuranSimilarData.exampleFor(a) != null) {
            add(t("المتشابهات اللفظية") to { showSimilar(a) })
        }
        add(t("فاصل جديد عند هذه الآية") to {
            askName(t("فاصل جديد"), t("فاصل {0}", QuranData.arabicDigits(marks.size + 1))) { name ->
                saveMarks(marks + Mark(name, a, itemOfAyah[a], 0))
                refreshMarks()
            }
        })
        others.forEach { m ->
            add(t("نقل «{0}» إلى هنا", m.name) to {
                m.ayah = a
                m.pos = itemOfAyah[a]
                m.offset = 0
                saveMarks(marks)
                refreshMarks()
            })
        }
        here.forEach { m ->
            add(t("حذف «{0}»", m.name) to {
                marks.remove(m)
                saveMarks(marks)
                refreshMarks()
            })
        }
    }
    MaterialAlertDialogBuilder(requireContext())
        .setTitle(ayahLabel(a))
        .setItems(options.map { it.first }.toTypedArray()) { _, which -> options[which].second() }
        .setNegativeButton(t("إلغاء"), null)
        .show().also(::own)
}

internal fun QuranFragment.loadMarks(): MutableList<Mark> {
    val arr = runCatching { org.json.JSONArray(prefs.getString("marks", "[]")) }.getOrNull() ?: org.json.JSONArray()
    return (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        Mark(o.getString("name"), o.getInt("ayah"), o.getInt("pos"), o.getInt("offset"))
    }.toMutableList()
}

private fun QuranFragment.saveMarks(marks: List<Mark>) {
    val arr = org.json.JSONArray()
    marks.forEach {
        arr.put(org.json.JSONObject().put("name", it.name).put("ayah", it.ayah).put("pos", it.pos).put("offset", it.offset))
    }
    prefs.edit().putString("marks", arr.toString()).apply()
}

/** The reading position now: first item on screen, its offset, and its first ayah. */
private fun QuranFragment.here(): Triple<Int, Int, Int> {
    if (pageMode) {
        val a = currentAyah()
        return Triple(itemOfAyah[a], 0, a)
    }
    val pos = topItem().coerceAtLeast(0)
    return Triple(pos, manager.findViewByPosition(pos)?.top ?: 0, currentAyah())
}

internal fun QuranFragment.where(ayah: Int): String {
    val page = if (pageMode && readerPages.isNotEmpty()) pageFor(QuranReadingPoint(ayah)) else QuranData.pageOf(ayah)
    return t("{0} · صفحة {1}", ayahLabel(ayah), QuranData.arabicDigits(page + 1))
}

internal fun QuranFragment.showBookmarks() {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val marks = loadMarks()
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(4), 0, 0)
    }
    lateinit var dialog: androidx.appcompat.app.AlertDialog
    fun note(text: String) = TextView(ctx).apply {
        this.text = text
        setTextAppearance(R.style.Text_BodySmall)
        setTextColor(ctx.getColor(R.color.on_surface_variant))
        setPadding(dp(24), dp(8), dp(24), dp(8))
    }
    if (marks.isEmpty()) {
        box.addView(note(t("ما عندك فواصل. اضغط «إضافة فاصل هنا» لحفظ مكانك الحالي، وتقدر تضيف أكثر من فاصل.")))
    }
    marks.forEach { m ->
        box.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
            isClickable = true
            foreground = ctx.getDrawable(android.R.drawable.list_selector_background)
            addView(TextView(ctx).apply {
                text = m.name
                setTextAppearance(R.style.Text_TitleMedium)
                setTextColor(ctx.getColor(R.color.on_surface))
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_bookmark, 0, 0, 0)
                compoundDrawablePadding = dp(8)
                compoundDrawableTintList = android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.primary))
            })
            addView(TextView(ctx).apply {
                text = where(m.ayah)
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(ctx.getColor(R.color.on_surface_variant))
            })
            setOnClickListener {
                dialog.dismiss()
                goToAyah(m.ayah)
            }
            setOnLongClickListener {
                dialog.dismiss()
                markOptions(marks, m)
                true
            }
        })
    }
    box.addView(note(t("لوضع فاصل عند آية بالضبط: اضغط على الآية ثم «فاصل»، أو اضغط عليها مطولاً.") +
        if (marks.isNotEmpty()) t("\nواضغط مطولاً على فاصل هنا لنقله أو تسميته أو حذفه.") else ""))
    dialog = MaterialAlertDialogBuilder(ctx)
        .setTitle(t("الفواصل"))
        .setView(android.widget.ScrollView(ctx).apply { addView(box) })
        .setPositiveButton(t("إضافة فاصل هنا")) { _, _ ->
            askName(t("فاصل جديد"), t("فاصل {0}", QuranData.arabicDigits(marks.size + 1))) { name ->
                val (pos, offset, ayah) = here()
                saveMarks(marks + Mark(name, ayah, pos, offset))
                refreshMarks()
                toast(t("تم حفظ «{0}»: {1}", name, where(ayah)))
            }
        }
        .setNegativeButton(t("إغلاق"), null)
        .show().also(::own)
}

private fun QuranFragment.markOptions(marks: MutableList<Mark>, m: Mark) {
    MaterialAlertDialogBuilder(requireContext())
        .setTitle(m.name)
        .setItems(arrayOf(t("انقل الفاصل لمكاني الحالي"), t("إعادة تسمية"), t("حذف"))) { _, which ->
            when (which) {
                0 -> {
                    val (pos, offset, ayah) = here()
                    m.pos = pos
                    m.offset = offset
                    m.ayah = ayah
                    saveMarks(marks)
                    refreshMarks()
                }
                1 -> askName(t("إعادة تسمية"), m.name) {
                    m.name = it
                    saveMarks(marks)
                }
                else -> {
                    marks.remove(m)
                    saveMarks(marks)
                    refreshMarks()
                }
            }
        }
        .setNegativeButton(t("إلغاء"), null)
        .show().also(::own)
}

private fun QuranFragment.askName(title: String, start: String, onDone: (String) -> Unit) {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    val input = android.widget.EditText(ctx).apply {
        setText(start)
        setSingleLine()
        setSelectAllOnFocus(true)
    }
    MaterialAlertDialogBuilder(ctx)
        .setTitle(title)
        .setView(android.widget.FrameLayout(ctx).apply {
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), 0)
            addView(input)
        })
        .setPositiveButton(t("حفظ")) { _, _ -> onDone(input.text.toString().trim().ifEmpty { start }) }
        .setNegativeButton(t("إلغاء"), null)
        .show().also(::own)
}
