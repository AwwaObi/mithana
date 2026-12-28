package com.adhan.widget

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/*
 * The khatma in the Quran: where a new one starts, and the review of its days.
 */

/** «سورة البقرة · صفحة ٢» for a 0-based mushaf page. */
internal fun QuranFragment.startLabel(page: Int): String {
    val p = page.coerceIn(0, Khatma.PAGES - 1)
    val sura = QuranData.suraOf(QuranData.pages[p])
    return t("سورة {0} · صفحة {1}", QuranData.suras[sura].name, p + 1)
}

/**
 * The 114 surahs in a field that also filters as one types (a name, part of it, or the
 * number). Every surah is offered whatever was picked before: the list never narrows to the
 * chosen one. [onPick] gets the surah's index.
 */
internal fun QuranFragment.suraPicker(selected: Int, onPick: (Int) -> Unit): com.google.android.material.textfield.TextInputLayout {
    val ctx = requireContext()
    val names = QuranData.suras.mapIndexed { i, s -> "${QuranData.arabicDigits(i + 1)}. ${s.name}" }
    val plain = QuranData.suras.map { it.name }
    val folded = plain.map { QuranMatch.fold(it).text }
    fun number(q: String) = q.trim().map { c -> if (c in '٠'..'٩') '0' + (c - '٠') else c }.joinToString("").toIntOrNull()
    val adapter = object : android.widget.ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, ArrayList(names)) {
        private val filter = object : android.widget.Filter() {
            override fun performFiltering(q: CharSequence?): FilterResults {
                val text = q?.toString().orEmpty().trim()
                val n = number(text)
                val f = QuranMatch.fold(text.replace("سورة", "")).text.trim()
                val out = when {
                    text.isEmpty() || text in names -> names
                    n != null -> names.filterIndexed { i, _ -> (i + 1).toString().startsWith(n.toString()) }
                    else -> names.filterIndexed { i, _ -> folded[i].contains(f) }
                }
                return FilterResults().apply { values = out; count = out.size }
            }

            @Suppress("UNCHECKED_CAST")
            override fun publishResults(q: CharSequence?, r: FilterResults?) {
                clear()
                addAll((r?.values as? List<String>) ?: names)
                notifyDataSetChanged()
            }
        }
        override fun getFilter(): android.widget.Filter = filter
    }
    return com.google.android.material.textfield.TextInputLayout(
        ctx, null, com.google.android.material.R.attr.textInputOutlinedExposedDropdownMenuStyle,
    ).apply {
        hint = t("السورة (اكتب اسمها أو رقمها)")
        val field = com.google.android.material.textfield.MaterialAutoCompleteTextView(context).apply {
            setAdapter(adapter)
            // What is chosen: shown again when something else typed is left there.
            tag = names[selected]
            setText(names[selected], false)
            threshold = 1
            setSingleLine()
            setSelectAllOnFocus(true)
            // Tapping shows the whole list, not only the one picked last.
            setOnClickListener { adapter.filter.filter(null) { showDropDown() } }
            fun choose(i: Int) {
                if (tag == names[i]) return
                tag = names[i]
                onPick(i)
            }
            // Typed in full (its name or number) is chosen too; typed on to something else, it goes back.
            var settled = selected
            doAfterTextChanged { typed ->
                val text = typed?.toString().orEmpty()
                names.indexOf(text).let { if (it >= 0) settled = it }
                choose(number(text)?.minus(1)?.takeIf { it in names.indices } ?: QuranMatch.named(plain, text) ?: settled)
            }
            setOnItemClickListener { parent, _, pos, _ ->
                val i = names.indexOf(parent.getItemAtPosition(pos) as String)
                if (i >= 0) {
                    settled = i
                    choose(i)
                }
                clearFocus()
                (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .hideSoftInputFromWindow(windowToken, 0)
            }
        }
        addView(field)
        // Only now: the layout puts its own listener on a field added to it, and that one still has to run.
        val own = field.onFocusChangeListener
        field.setOnFocusChangeListener { v, has ->
            own?.onFocusChange(v, has)
            if (!has && field.text.toString() != field.tag) field.setText(field.tag as String, false)
        }
    }
}

/** Shows surah [sura] in a [suraPicker] without calling its listener. */
private fun com.google.android.material.textfield.TextInputLayout.showSura(sura: Int) {
    (editText as? android.widget.AutoCompleteTextView)?.apply {
        tag = "${QuranData.arabicDigits(sura + 1)}. ${QuranData.suras[sura].name}"
        setText(tag as String, false)
    }
}

/**
 * Where the wird starts: a search (a surah by name or number, an ayah by its words or as
 * «٢:٢٥٥»), or a surah and ayah, a page or a juz. [onPick] gets the start's 0-based page.
 */
/** Before a plan begins again, which clears the pages read in the one now ([onNo]: it goes on as it was). */
internal fun QuranFragment.confirmNewKhatma(onNo: () -> Unit = {}, onYes: () -> Unit) {
    val ctx = requireContext()
    val read = if (Khatma.active(ctx)) Khatma.readCount(ctx) else 0
    if (read == 0) return onYes()
    MaterialAlertDialogBuilder(ctx)
        .setTitle(t("تبدأ الختمة من جديد؟"))
        .setMessage(t("هذا التغيير يبدأ خطة جديدة من اليوم، ويمسح ما سُجّل من ختمتك الحالية (الصفحات المقروءة: {0}).", QuranData.arabicDigits(read)))
        .setPositiveButton(t("ابدأ من جديد")) { _, _ -> onYes() }
        .setNegativeButton(t("إلغاء")) { _, _ -> onNo() }
        .setOnCancelListener { onNo() }
        .show().also(::own)
}

internal fun QuranFragment.askWirdStart(onPick: (Int) -> Unit) {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val digits = QuranData::arabicDigits
    val current = Khatma.from(ctx)
    val firstAyah = QuranData.pages[current]
    var sura = QuranData.suraOf(firstAyah)
    var juz = QuranData.juzOf(firstAyah)
    var page = current
    val preview = TextView(ctx).apply {
        setTextAppearance(R.style.Text_TitleSmall)
        setTextColor(ctx.getColor(R.color.primary))
        gravity = Gravity.CENTER
        setPadding(0, dp(16), 0, 0)
    }
    /** [ayah]: the exact ayah when one was chosen (the wird starts on its page). */
    fun show(p: Int, ayah: Int = -1) {
        page = p.coerceIn(0, Khatma.PAGES - 1)
        preview.text = if (ayah >= 0) {
            val s = QuranData.suraOf(ayah)
            t("يبدأ من: سورة {0} · الآية {1} · صفحة {2}", QuranData.suras[s].name,
                digits(ayah - QuranData.suras[s].start + 1), digits(page + 1))
        } else t("يبدأ من: {0}", startLabel(page))
    }
    fun label(text: String) = TextView(ctx).apply {
        this.text = text
        setTextAppearance(R.style.Text_BodySmall)
        setTextColor(ctx.getColor(R.color.on_surface_variant))
        setPadding(0, dp(12), 0, dp(4))
    }

    // By surah and ayah.
    lateinit var ayah: Stepper
    fun ayahIndex() = QuranData.suras[sura].start + ayah.value - 1
    val ayahLabel = label("")
    fun ayahRange() = t("رقم الآية (من {0} إلى {1})", digits(1), digits(QuranData.suras[sura].ayas))
    ayah = Stepper(ctx, firstAyah - QuranData.suras[sura].start + 1, 1..QuranData.suras[sura].ayas) {
        show(QuranData.pageOf(ayahIndex()), ayahIndex())
    }
    ayahLabel.text = ayahRange()
    val suraField = suraPicker(sura) { pos ->
        sura = pos
        ayah.range = 1..QuranData.suras[pos].ayas
        ayahLabel.text = ayahRange()
        ayah.set(1)
    }
    val byAyah = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(12), 0, 0)
        addView(suraField)
        addView(ayahLabel)
        addView(ayah.view)
    }
    // By page number.
    val pageStep = Stepper(ctx, current + 1, 1..Khatma.PAGES) { show(it - 1) }
    val byPage = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(t("رقم الصفحة (من {0} إلى {1})", digits(1), digits(Khatma.PAGES))))
        addView(pageStep.view)
    }
    // By juz: where each of the thirty begins.
    val juzNames = QuranData.juz.mapIndexed { j, a ->
        t("الجزء {0} · سورة {1}", digits(j + 1), QuranData.suras[QuranData.suraOf(a)].name)
    }
    val juzField = com.google.android.material.textfield.TextInputLayout(
        ctx, null, com.google.android.material.R.attr.textInputOutlinedExposedDropdownMenuStyle,
    ).apply {
        hint = t("الجزء")
        addView(com.google.android.material.textfield.MaterialAutoCompleteTextView(context).apply {
            // Never filtered: all thirty are always offered.
            val all = object : android.widget.Filter() {
                override fun performFiltering(q: CharSequence?) = FilterResults().apply { values = juzNames; count = juzNames.size }
                override fun publishResults(q: CharSequence?, r: FilterResults?) = Unit
            }
            setAdapter(object : android.widget.ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, juzNames) {
                override fun getFilter(): android.widget.Filter = all
            })
            setText(juzNames[juz], false)
            inputType = android.text.InputType.TYPE_NULL
            setOnItemClickListener { _, _, pos, _ ->
                juz = pos
                show(QuranData.pageOf(QuranData.juz[pos]))
            }
        })
    }
    val byJuz = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(12), 0, 0)
        addView(juzField)
    }

    val panes = listOf(byAyah, byPage, byJuz)
    fun pick(i: Int) {
        panes.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        when (i) {
            0 -> show(QuranData.pageOf(ayahIndex()), ayahIndex())
            1 -> show(pageStep.value - 1)
            else -> show(QuranData.pageOf(QuranData.juz[juz]))
        }
    }
    val tabs = toggleGroup(ctx, listOf(t("سورة وآية"), t("صفحة"), t("جزء")), 0, ::pick)
    /** A place found by the search, shown in the surah-and-ayah pane. */
    fun found(a: Int) {
        sura = QuranData.suraOf(a)
        ayah.range = 1..QuranData.suras[sura].ayas
        ayahLabel.text = ayahRange()
        suraField.showSura(sura)
        ayah.set(a - QuranData.suras[sura].start + 1)
        val first = tabs.getChildAt(0).id
        if (tabs.checkedButtonId != first) tabs.check(first) else pick(0)
    }
    // One button for everything: the search over the surahs and the text of every ayah.
    val search = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = t("ابحث عن سورة أو آية")
        setIconResource(R.drawable.ic_search)
        iconGravity = MaterialButton.ICON_GRAVITY_START
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minHeight = dp(52)
        isAllCaps = false
        setOnClickListener {
            if (!QuranData.loaded) return@setOnClickListener
            own(QuranSearchSheet.show(
                ctx, emptyList(),
                onAyah = { a -> found(a) },
                onSura = { s -> found(QuranData.suras[s].start) },
                title = t("اختر بداية الورد"), withMarks = false,
            ))
        }
    }
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding(dp(24), dp(8), dp(24), 0)
        addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })
        addView(tabs)
        panes.forEach { addView(it) }
        addView(preview)
    }
    pick(0)
    MaterialAlertDialogBuilder(ctx)
        .setTitle(t("من وين يبدأ الورد؟"))
        .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
        .setPositiveButton(t("حفظ")) { _, _ -> onPick(page) }
        .setNegativeButton(t("إلغاء"), null)
        .show().also(::own)
}

/**
 * «مراجعة اليوم»: today's wird and how far it has gone. Which pages are today's (from which
 * surah to which), how many are read and left, any pages left from the days before, the whole
 * khatma's progress, and buttons that open the reader where the reading goes on.
 */
internal fun QuranFragment.wirdReview(over: android.app.Dialog? = null) {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val digits = QuranData::arabicDigits
    val today = PrayerRepo.today(ctx)
    val plan = Khatma.today(ctx, today)
    if (plan == null) {
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("مراجعة اليوم"))
            .setMessage(t("ما عندك خطة ختمة الحين. ابدأ خطة من «خطة الختمة» في خيارات القراءة، ويظهر لك هنا ورد كل يوم وتقدّمك فيه."))
            .setPositiveButton(t("ابدأ خطة")) { _, _ -> if (over?.isShowing != true) readingSettings() }
            .setNegativeButton(t("إغلاق"), null)
            .show().also(::own)
        return
    }
    lateinit var dialog: androidx.appcompat.app.AlertDialog
    val total = plan.to - plan.from + 1
    val left = Khatma.left(ctx, plan)
    val readToday = total - left
    val start = Khatma.from(ctx)
    val khatmaPages = Khatma.PAGES - start
    val khatmaRead = Khatma.readCount(ctx).coerceIn(0, khatmaPages)
    val missed = Khatma.missedPage(ctx, plan)
    // Pages of the days before left unread («انتقل لورد اليوم» leaves them here).
    val behind = Khatma.behind(ctx, plan)

    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding(dp(24), dp(4), dp(24), 0)
    }
    fun text(value: CharSequence, style: Int, color: Int, top: Int = 0) = TextView(ctx).apply {
        text = value
        setTextAppearance(style)
        setTextColor(color)
        setPadding(0, dp(top), 0, 0)
    }
    fun bar(done: Int, of: Int) = com.google.android.material.progressindicator.LinearProgressIndicator(ctx).apply {
        max = of.coerceAtLeast(1)
        progress = done.coerceIn(0, of)
        trackCornerRadius = dp(4)
        trackThickness = dp(8)
        setIndicatorColor(ctx.getColor(R.color.primary))
        trackColor = ColorUtils.setAlphaComponent(ctx.getColor(R.color.primary), 40)
        layoutDirection = L.direction
    }
    val primary = ctx.getColor(R.color.primary)
    val onSurface = ctx.getColor(R.color.on_surface)
    val dim = ctx.getColor(R.color.on_surface_variant)

    // A day's share was left unread: the plan waits there until the user chooses.
    if (Khatma.needsChoice(ctx, today)) {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cutShape(ctx.getColor(R.color.primary_container), dp(8).toFloat())
        }
        card.addView(text(t("ما كمّلت ورد يوم سابق"), R.style.Text_LabelLarge, ctx.getColor(R.color.on_primary_container)))
        card.addView(text(
            t("تكمّل من حيث وقفت وتتأخر الخطة، أو تنتقل لورد اليوم وتبقى الصفحات في «ما فاتك»؟"),
            R.style.Text_BodySmall, ctx.getColor(R.color.on_primary_container), 4,
        ))
        fun choice(label: String, filled: Boolean, act: () -> Unit) = card.addView(
            (if (filled) MaterialButton(ctx) else MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)).apply {
                text = label
                minHeight = dp(48)
                setOnClickListener {
                    act()
                    dialog.dismiss()
                    updateWird()
                    wirdReview(over)
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) },
        )
        choice(t("كمّل من حيث وقفت"), true) { Khatma.continueFromStop(ctx, today) }
        choice(t("انتقل لورد اليوم"), false) { Khatma.moveToToday(ctx, today) }
        box.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4)
            bottomMargin = dp(14)
        })
    }

    box.addView(text(t("اليوم {0} من {1}", digits(plan.day), digits(plan.days)), R.style.Text_LabelLarge, primary))
    // Where today's pages run, by surah.
    val firstSura = QuranData.suras[QuranData.suraOf(QuranData.pages[plan.from])].name
    val lastAyah = (QuranData.pages.getOrNull(plan.to + 1) ?: QuranData.ayahs.size) - 1
    val lastSura = QuranData.suras[QuranData.suraOf(lastAyah)].name
    box.addView(text(
        if (firstSura == lastSura) t("ورد اليوم: سورة {0}، من صفحة {1} إلى {2}", firstSura, digits(plan.from + 1), digits(plan.to + 1))
        else t("ورد اليوم: من سورة {0} (صفحة {1}) إلى سورة {2} (صفحة {3})", firstSura, digits(plan.from + 1), lastSura, digits(plan.to + 1)),
        R.style.Text_TitleMedium, onSurface, 6,
    ))
    box.addView(bar(readToday, total), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(12)
    })
    box.addView(text(
        when {
            left == 0 && countsFew(total) -> t("تم ورد اليوم: قرأت {0} صفحات · تقبّل الله", digits(total))
            left == 0 -> t("تم ورد اليوم: قرأت {0} صفحة · تقبّل الله", digits(total))
            countsFew(total) -> t("قرأت {0} من {1} صفحات · باقي {2}", digits(readToday), digits(total), digits(left))
            else -> t("قرأت {0} من {1} صفحة · باقي {2}", digits(readToday), digits(total), digits(left))
        },
        R.style.Text_BodyMedium, if (left == 0) primary else onSurface, 6,
    ))
    if (behind > 0 && missed != null) box.addView(text(
        if (countsFew(behind)) t("عليك {0} صفحات من الأيام الماضية (من صفحة {1})", digits(behind), digits(missed + 1)) else t("عليك {0} صفحة من الأيام الماضية (من صفحة {1})", digits(behind), digits(missed + 1)),
        R.style.Text_BodySmall, ctx.getColor(R.color.similar_diff), 6,
    ))

    // The whole khatma.
    box.addView(text(t("الختمة كاملة"), R.style.Text_LabelLarge, primary, 18))
    box.addView(bar(khatmaRead, khatmaPages), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(8)
    })
    val percent = if (khatmaPages > 0) khatmaRead * 100 / khatmaPages else 0
    val ends = today.plusDays((plan.days - plan.day).toLong())
    val daysLeft = plan.days - plan.day
    box.addView(text(
        when {
            countsFew(khatmaPages) && countsFew(daysLeft) -> t("{0}٪ · قرأت {1} من {2} صفحات · تنتهي الخطة بعد {3} أيام", digits(percent), digits(khatmaRead), digits(khatmaPages), digits(daysLeft))
            countsFew(khatmaPages) -> t("{0}٪ · قرأت {1} من {2} صفحات · تنتهي الخطة بعد {3} يوم", digits(percent), digits(khatmaRead), digits(khatmaPages), digits(daysLeft))
            countsFew(daysLeft) -> t("{0}٪ · قرأت {1} من {2} صفحة · تنتهي الخطة بعد {3} أيام", digits(percent), digits(khatmaRead), digits(khatmaPages), digits(daysLeft))
            else -> t("{0}٪ · قرأت {1} من {2} صفحة · تنتهي الخطة بعد {3} يوم", digits(percent), digits(khatmaRead), digits(khatmaPages), digits(daysLeft))
        },
        R.style.Text_BodySmall, dim, 6,
    ).apply { contentDescription = "$text · $ends" })
    val log = ReadingLog.summary(ctx, today)
    box.addView(text(
        t("صفحات قرأتها اليوم في المصحف: {0} · أيام متتالية: {1}", digits(log.today), digits(log.streak) + ReadingLog.more(log.streak)),
        R.style.Text_BodySmall, dim, 4,
    ))

    // Every button here starts counting the wird: reading counts until the reader is left.
    fun go(page: Int) {
        dialog.dismiss()
        over?.dismiss()
        if (items.isNotEmpty()) goToAyah(QuranData.pages[page.coerceIn(0, Khatma.PAGES - 1)], flash = false)
        startWirdCounting(page.coerceIn(0, Khatma.PAGES - 1))
    }
    val next = Khatma.nextPage(ctx, today)
    // Counting from the page open now, without moving the reader.
    // Start counting from the page open now, or stop it (pages counted so far stay counted).
    val startShown = true
    val counting = Khatma.counting
    box.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = if (counting) t("أوقف حساب الورد") else t("ابدأ حساب الورد من الصفحة المفتوحة")
        minHeight = dp(48)
        setOnClickListener {
            dialog.dismiss()
            over?.dismiss()
            if (counting) stopWirdCounting() else startWirdCounting()
        }
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
    if (left > 0 && next != null) box.addView(MaterialButton(ctx).apply {
        text = t("أكمل الورد من صفحة {0}", digits(next + 1))
        setIconResource(R.drawable.ic_nav_quran)
        minHeight = dp(48)
        setOnClickListener { go(next) }
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(if (startShown) 8 else 16) })
    if (behind > 0) box.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = t("اقرأ ما فاتك من صفحة {0}", digits(missed!! + 1))
        minHeight = dp(48)
        setOnClickListener { go(missed!!) }
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    box.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = t("راجع ورد اليوم من أوله")
        minHeight = dp(48)
        setOnClickListener { go(plan.from) }
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(if (startShown || left > 0 || behind > 0) 8 else 16)
    })

    dialog = MaterialAlertDialogBuilder(ctx)
        .setTitle(t("مراجعة اليوم"))
        .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
        .setNegativeButton(t("إغلاق"), null)
        .show().also(::own)
}

/** Two or three choices side by side; [onPick] gets the index. */
private fun QuranFragment.toggleGroup(ctx: Context, labels: List<String>, selected: Int, onPick: (Int) -> Unit): ChoiceBar {
    val d = ctx.resources.displayMetrics.density
    val group = ChoiceBar(ctx).apply {
        isSingleSelection = true
        isSelectionRequired = true
    }
    labels.forEachIndexed { i, l ->
        group.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            id = View.generateViewId()
            text = l
            if (ctx.isDarkAppearance()) setTextColor(ctx.getColorStateList(R.color.quran_toggle_text))
            minWidth = 0
            setPadding((8 * d).toInt(), 0, (8 * d).toInt(), 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    group.getChildAt(selected)?.let { group.check(it.id) }
    group.addOnButtonCheckedListener { g, id, checked ->
        if (checked) onPick(g.indexOfChild(g.findViewById(id)))
    }
    return group
}
