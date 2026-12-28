package com.adhan.widget

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/*
 * Memorising in the Quran's reading options: repeating ayat, what is memorised, the test and the day's review.
 */

private fun QuranFragment.hifzLabel(text: String) = TextView(requireContext()).apply {
    this.text = text
    setTextAppearance(R.style.Text_BodySmall)
    setTextColor(context.getColor(R.color.on_surface_variant))
    val d = resources.displayMetrics.density
    setPadding(0, (12 * d).toInt(), 0, (4 * d).toInt())
}

private fun QuranFragment.suraDropdown(selected: Int, onPick: (Int) -> Unit): View = suraPicker(selected, onPick)

/**
 * Repeats ayahs [from]..[to] of one surah with the reciter: each ayah some times in a row, the
 * whole range some rounds. It plays as one list, so the player's own repeat is turned off.
 */
internal fun QuranFragment.askHifzRepeat(around: Int) {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val digits = QuranData::arabicDigits
    val at = around.coerceIn(0, QuranData.ayahs.size - 1)
    var sura = QuranData.suraOf(at)
    val first = at - QuranData.suras[sura].start + 1
    val summary = hifzLabel("").apply { gravity = Gravity.CENTER; setTextColor(ctx.getColor(R.color.primary)) }
    lateinit var from: Stepper
    lateinit var to: Stepper
    lateinit var rounds: Stepper
    lateinit var each: Stepper
    val range = hifzLabel("")
    fun describe() {
        val n = to.value - from.value + 1
        range.text = t("الآيات (من {0} إلى {1})", digits(1), digits(QuranData.suras[sura].ayas))
        val times = n * each.value * rounds.value
        summary.text = when {
            countsFew(n) && countsFew(times) -> t("{0} آيات · تُتلى {1} مرات", digits(n), digits(times))
            countsFew(n) -> t("{0} آيات · تُتلى {1} مرة", digits(n), digits(times))
            countsFew(times) -> t("{0} آية · تُتلى {1} مرات", digits(n), digits(times))
            else -> t("{0} آية · تُتلى {1} مرة", digits(n), digits(times))
        }
    }
    // The first ayah asked for: a last one being typed (2, then 25) is before it only for a moment.
    var asked = first
    var following = false
    from = Stepper(ctx, first, 1..QuranData.suras[sura].ayas) { v ->
        if (!following) asked = v
        if (to.value < v) to.set(v) else describe()
    }
    to = Stepper(ctx, minOf(first + 4, QuranData.suras[sura].ayas), 1..QuranData.suras[sura].ayas) { v ->
        val start = minOf(asked, v)
        if (from.value == start) describe()
        else {
            following = true
            from.set(start)
            following = false
        }
    }
    rounds = Stepper(ctx, Hifz.rounds(ctx), 1..Hifz.MAX_ROUNDS) { describe() }
    each = Stepper(ctx, Hifz.each(ctx), 1..Hifz.MAX_EACH) { describe() }
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding(dp(24), dp(8), dp(24), 0)
        addView(suraDropdown(sura) { pos ->
            sura = pos
            val n = QuranData.suras[pos].ayas
            from.range = 1..n
            to.range = 1..n
            from.set(1)
            to.set(minOf(5, n))
        })
        addView(range)
        addView(hifzLabel(t("من آية")).apply { setPadding(0, 0, 0, dp(2)) })
        addView(from.view)
        addView(hifzLabel(t("إلى آية")).apply { setPadding(0, dp(4), 0, dp(2)) })
        addView(to.view)
        addView(hifzLabel(t("كم مرة تتكرر كل آية قبل اللي بعدها")))
        addView(each.view)
        addView(hifzLabel(t("كم مرة يتكرر المقطع كامل")))
        addView(rounds.view)
        addView(summary)
    }
    describe()
    MaterialAlertDialogBuilder(ctx)
        .setTitle(t("تكرار مقطع للحفظ"))
        .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
        .setPositiveButton(t("ابدأ")) { _, _ ->
            Hifz.setRepeat(ctx, rounds.value, each.value)
            val suraStart = QuranData.suras[sura].start
            val r = QuranAudio.reciter(ctx)
            val opens = from.value == 1 && QuranAudio.needsBasmala(sura + 1)
            val first = suraStart + from.value - 1
            val last = suraStart + to.value - 1
            val roundsN = rounds.value
            val eachN = each.value
            goToAyah(first, flash = false)
            playPlan(Hifz.Plan.of(first, last, roundsN, eachN, if (opens) sura + 1 else 0), r)
            toast(t("بدأ التكرار: {0}", summary.text))
        }
        .setNegativeButton(t("إلغاء"), null)
        .show().also(::own)
}

/**
 * What is memorised, by surah or by juz (one or the other: saving by juz leaves the surahs
 * aside). Searchable, with «select all / clear» for what the search shows.
 */
internal fun QuranFragment.askMemorised() {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val suraNames = QuranData.suras.mapIndexed { i, s -> "${QuranData.arabicDigits(i + 1)}. ${s.name}" }
    val juzNames = (1..30).map { t("الجزء {0}", QuranData.arabicDigits(it)) }
    val suraChecked = BooleanArray(suraNames.size) { it in Hifz.suras(ctx) }
    val juzChecked = BooleanArray(juzNames.size) { it in Hifz.juzs(ctx) }
    var byJuz = Hifz.byJuz(ctx)
    fun key(text: String) = Cities.normalize(text)
        .map { c -> if (c in '0'..'9') '٠' + (c - '0') else c }.joinToString("")

    val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    val search = com.google.android.material.textfield.TextInputEditText(ctx).apply {
        isSingleLine = true
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
    }
    val all = MaterialButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle)
    val count = hifzLabel("").apply { setPadding(0, 0, 0, 0) }
    val boxes = ArrayList<com.google.android.material.checkbox.MaterialCheckBox>()

    fun names() = if (byJuz) juzNames else suraNames
    fun checked() = if (byJuz) juzChecked else suraChecked
    fun visible() = boxes.filter { it.visibility == View.VISIBLE }
    fun refresh() {
        val shown = visible()
        all.text = if (shown.isNotEmpty() && shown.all { it.isChecked }) t("إلغاء تحديد الكل") else t("تحديد الكل")
        all.isEnabled = shown.isNotEmpty()
        val n = checked().count { it }
        count.text = when {
            byJuz -> if (countsFew(n)) t("{0} أجزاء", QuranData.arabicDigits(n)) else t("{0} جزء", QuranData.arabicDigits(n))
            else -> if (countsFew(n)) t("{0} سور", QuranData.arabicDigits(n)) else t("{0} سورة", QuranData.arabicDigits(n))
        }
    }
    fun filter() {
        val q = key(search.text?.toString().orEmpty())
        boxes.forEachIndexed { i, b -> b.visibility = if (q.isEmpty() || key(names()[i]).contains(q)) View.VISIBLE else View.GONE }
        refresh()
    }
    fun fill() {
        list.removeAllViews()
        boxes.clear()
        val marks = checked()
        names().forEachIndexed { i, name ->
            val box = com.google.android.material.checkbox.MaterialCheckBox(ctx).apply {
                text = name
                isChecked = marks[i]
                minHeight = dp(48)
                // Beside its box in every language (an Arabic name in a left-to-right list too).
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setOnCheckedChangeListener { _, v -> marks[i] = v; refresh() }
            }
            boxes += box
            list.addView(box)
        }
        (search.parent?.parent as? com.google.android.material.textfield.TextInputLayout)?.hint =
            if (byJuz) t("ابحث عن جزء") else t("ابحث عن سورة")
        filter()
    }
    all.setOnClickListener {
        val shown = visible()
        val on = !shown.all { it.isChecked }
        shown.forEach { it.isChecked = on }
    }
    search.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) = filter()
    })

    val mode = ChoiceBar(ctx).apply {
        isSingleSelection = true
        isSelectionRequired = true
        listOf(t("السور"), t("الأجزاء")).forEachIndexed { i, l ->
            addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                text = l
                tag = i
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        check(getChildAt(if (byJuz) 1 else 0).id)
        addOnButtonCheckedListener { g, id, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            byJuz = g.findViewById<View>(id).tag == 1
            search.setText("")
            fill()
        }
    }
    val listScroll = androidx.core.widget.NestedScrollView(ctx).apply { addView(list) }
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), 0)
        addView(mode)
        addView(hifzLabel(t("بالأجزاء: يُحفظ الجزء كاملاً، ولا تُحسب السور المحددة.")))
        addView(com.google.android.material.textfield.TextInputLayout(ctx).apply {
            endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_CLEAR_TEXT
            addView(search)
        })
        addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(count, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(all)
        })
        addView(listScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.42f).toInt()))
    }
    fill()
    MaterialAlertDialogBuilder(ctx)
        .setTitle(t("السور المحفوظة"))
        .setView(box)
        .setPositiveButton(t("حفظ")) { _, _ ->
            val today = PrayerRepo.today(ctx)
            if (byJuz) {
                val set = juzChecked.indices.filter { juzChecked[it] }.toSet()
                Hifz.setJuzs(ctx, set, today)
                toast(if (countsFew(set.size)) t("محفوظك: {0} أجزاء", QuranData.arabicDigits(set.size)) else t("محفوظك: {0} جزء", QuranData.arabicDigits(set.size)))
            } else {
                val set = suraChecked.indices.filter { suraChecked[it] }.toSet()
                Hifz.setSuras(ctx, set, today)
                toast(if (countsFew(set.size)) t("محفوظك: {0} سور", QuranData.arabicDigits(set.size)) else t("محفوظك: {0} سورة", QuranData.arabicDigits(set.size)))
            }
            // The review reminder is planned only while something is memorised.
            AlertScheduler.scheduleNext(ctx)
        }
        .setNegativeButton(t("إلغاء"), null)
        .show().also(::own)
}

/** «اختبرني»: an ayah from what is memorised; say the next one, then see it and score yourself. */
internal fun QuranFragment.hifzTest() {
    val ctx = requireContext()
    val pool = Hifz.testPool(ctx)
    if (pool.isEmpty()) {
        toast(t("حدّد السور المحفوظة أولاً"))
        askMemorised()
        return
    }
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val font = runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()
    fun verse() = TextView(ctx).apply {
        typeface = font
        textSize = 24f
        setTextColor(ctx.getColor(R.color.on_surface))
        textDirection = View.TEXT_DIRECTION_RTL
        setLineSpacing(0f, 1.2f)
    }
    val where = hifzLabel("").apply { setTextAppearance(R.style.Text_TitleSmall); setTextColor(ctx.getColor(R.color.primary)) }
    val shown = verse()
    val ask = hifzLabel(t("وش الآية اللي بعدها؟ اقرأها من حفظك ثم اضغط «أظهر»."))
    val answer = verse().apply { visibility = View.GONE; setTextColor(ctx.getColor(R.color.similar_diff)) }
    val score = hifzLabel("").apply { gravity = Gravity.CENTER }
    val reveal = MaterialButton(ctx).apply { text = t("أظهر") }
    val right = MaterialButton(ctx).apply { text = t("أصبت ✓") }
    val wrong = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply { text = t("أخطأت") }
    val grade = LinearLayout(ctx).apply {
        visibility = View.GONE
        addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        addView(wrong, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    var current = -1
    fun next() {
        current = pool[kotlin.random.Random.nextInt(pool.size)]
        val s = QuranData.suraOf(current)
        where.text = t("سورة {0} · الآية {1}", QuranData.suras[s].name, QuranData.arabicDigits(current - QuranData.suras[s].start + 1))
        shown.text = QuranData.tied(QuranData.display(current))
        answer.text = QuranData.tied(QuranData.display(current + 1))
        answer.visibility = View.GONE
        grade.visibility = View.GONE
        reveal.visibility = View.VISIBLE
        ask.visibility = View.VISIBLE
        score.text = if (Hifz.tried(ctx) == 0) "" else t("أصبت {0} من {1}", QuranData.arabicDigits(Hifz.right(ctx)), QuranData.arabicDigits(Hifz.tried(ctx)))
    }
    reveal.setOnClickListener {
        answer.visibility = View.VISIBLE
        reveal.visibility = View.GONE
        ask.visibility = View.GONE
        grade.visibility = View.VISIBLE
    }
    right.setOnClickListener { Hifz.record(ctx, true); next() }
    wrong.setOnClickListener { Hifz.record(ctx, false); next() }
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding(dp(24), dp(4), dp(24), 0)
        addView(where)
        addView(shown)
        addView(ask)
        addView(answer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        addView(reveal, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        addView(grade, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        addView(score)
    }
    next()
    MaterialAlertDialogBuilder(ctx)
        .setTitle(t("اختبرني"))
        .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
        .setNegativeButton(t("إغلاق"), null)
        .show().also(::own)
}

/** Today's review share of what is memorised, with the similar verses that fall in it. */
internal fun QuranFragment.hifzReview() {
    val ctx = requireContext()
    val today = PrayerRepo.today(ctx)
    val pages = Hifz.todayReview(ctx, today)
    if (pages.isEmpty()) {
        toast(t("حدّد السور المحفوظة أولاً"))
        askMemorised()
        return
    }
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    lateinit var dialog: androidx.appcompat.app.AlertDialog
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding(dp(24), dp(4), dp(24), 0)
    }
    box.addView(hifzLabel(if (countsFew(pages.size)) t("مراجعة اليوم: {0} صفحات من محفوظك. اضغط على المقطع يفتح في المصحف.", QuranData.arabicDigits(pages.size)) else t("مراجعة اليوم: {0} صفحة من محفوظك. اضغط على المقطع يفتح في المصحف.", QuranData.arabicDigits(pages.size))).apply {
        setPadding(0, 0, 0, dp(8))
    })
    for (run in Hifz.runs(pages)) {
        val ayah = QuranData.pages[run.first]
        val sura = QuranData.suras[QuranData.suraOf(ayah)].name
        // The surah the run ends in: that of the last ayah on its last page.
        val lastAyah = (QuranData.pages.getOrNull(run.last + 1) ?: QuranData.ayahs.size) - 1
        val endSura = QuranData.suras[QuranData.suraOf(lastAyah)].name
        val pagesText = if (run.first == run.last) t("صفحة {0}", QuranData.arabicDigits(run.first + 1))
            else t("صفحة {0} إلى {1}", QuranData.arabicDigits(run.first + 1), QuranData.arabicDigits(run.last + 1))
        val label = if (endSura == sura) t("سورة {0} · {1}", sura, pagesText) else t("من {0} إلى {1} · {2}", sura, endSura, pagesText)
        box.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setOnClickListener {
                dialog.dismiss()
                goToAyah(ayah, flash = false)
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
    }
    // The similar verses whose places fall in today's share.
    val inShare = pages.toSet()
    val similar = QuranSimilarData.examples.mapNotNull { e ->
        e.passages.firstOrNull { QuranData.pageOf(it.indices.first) in inShare }?.let { e to it }
    }
    if (similar.isNotEmpty()) {
        box.addView(MaterialButton(ctx).apply {
            val places = QuranData.arabicDigits(similar.size)
            text = if (countsFew(similar.size)) t("في مراجعتك {0} مواضع متشابهة", places) else t("في مراجعتك {0} موضع متشابه", places)
            setIconResource(R.drawable.ic_lightbulb)
            setOnClickListener {
                val labels = similar.map { (e, p) ->
                    (e.title ?: QuranData.display(p.indices.first).split(' ').take(4).joinToString(" ")) +
                        " · " + QuranData.suras[p.surah - 1].name
                }.toTypedArray()
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("المتشابهات في مراجعتك"))
                    .setItems(labels) { _, i ->
                        dialog.dismiss()
                        (activity as? MainActivity)?.push(QuranSimilarFragment().apply {
                            arguments = Bundle().apply { putInt(QuranSimilarFragment.ARG_AYAH, similar[i].second.indices.first) }
                        })
                    }
                    .setNegativeButton(t("إغلاق"), null)
                    .show().also(::own)
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
    }
    // How much a day.
    val per = Stepper(ctx, Hifz.reviewPerDay(ctx), 1..minOf(Khatma.PAGES, Hifz.pages(ctx).size.coerceAtLeast(1))) {}
    box.addView(hifzLabel(t("صفحات المراجعة كل يوم")).apply { setPadding(0, dp(16), 0, dp(2)) })
    box.addView(per.view)
    dialog = MaterialAlertDialogBuilder(ctx)
        .setTitle(t("مراجعة المحفوظ"))
        .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
        .setPositiveButton(t("حفظ")) { _, _ ->
            if (per.value != Hifz.reviewPerDay(ctx)) {
                Hifz.setReviewPerDay(ctx, per.value, today)
                toast(if (countsFew(per.value)) t("المراجعة: {0} صفحات كل يوم", QuranData.arabicDigits(per.value)) else t("المراجعة: {0} صفحة كل يوم", QuranData.arabicDigits(per.value)))
            }
        }
        .setNegativeButton(t("إغلاق"), null)
        .show().also(::own)
}
