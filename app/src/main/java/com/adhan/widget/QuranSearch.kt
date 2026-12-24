package com.adhan.widget

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.concurrent.thread

/**
 * Matching words in the Quran (pure, so it is unit-tested). Letters are compared without
 * diacritics, Quranic marks, hamza forms or alifs, on both sides: the Uthmani spelling (e.g.
 * «ٱلْكِتَٰبُ») then matches what people type («الكتاب»). [Folded.map] leads each folded
 * letter back to its place in the original text, so the matches can be highlighted there.
 *
 * Where the Uthmani spelling writes other letters than people do, it is read as they write it:
 * «ٱلصَّلَوٰة» الصلاة, «ٱلتَّوْرَىٰة» التوراة, «ٱلَّيْل» الليل, «ٱلنَّبِيِّـۧن» النبيين. A و or ي doubled
 * counts once on both sides (داود and داوود, إسرائيل whose hamza sits on a ي or on none).
 */
object QuranMatch {
    class Folded(val text: String, val map: IntArray)

    private fun isMark(c: Char) = c in 'ً'..'ٟ' || c == 'ٰ' || c in 'ۖ'..'ۭ' || c == 'ـ' || c in 'ࣰ'..'ࣲ'

    /** The letter [c] stands for, or null when it is left out of the comparison. */
    private fun letter(c: Char): Char? = when {
        isMark(c) -> null
        c == 'ا' || c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' || c == 'ء' -> null
        c == 'ى' || c == 'ئ' || c == 'ی' -> 'ي'
        c == 'ؤ' -> 'و'
        // The Urdu and Persian keyboards' forms.
        c == 'ک' -> 'ك'
        c == 'ة' || c == 'ہ' || c == 'ھ' || c == 'ۃ' || c == 'ە' -> 'ه'
        c.isWhitespace() -> ' '
        else -> c
    }

    private const val DAGGER = 'ٰ'

    /** «ٱلَّيْل», «ٱلَّذَان», «ٱلَّذَيْن», «ٱلَّٰتى», «ٱلَّٰٓـِٔى»: one ل in the Mushaf, two as people write them (the sukun as Tanzil writes it or as [HafsText] does). */
    private val ONE_LAM = Regex("ل[\u064B-\u0652]*\u0651[\u064B-\u0652]*(?:ي[\u0652\u06E1]ل|ذَان|ذَي[\u0652\u06E1]ن|ٰتِى|ٰٓـ)")

    /** What the letter at [i] of [s] is compared as: usually one letter, none, or two. */
    private fun read(s: String, i: Int): String {
        val c = s[i]
        when {
            c == '\u06E7' -> return "ي"  // the small ي of «ٱلنَّبِيِّـۧن»
            c == '\u06E8' -> return "ن"  // the small ن of «نُـۨجِى»
            c == 'و' && s.getOrNull(i + 1) == DAGGER -> return ""
            c == 'ى' && (s.getOrNull(i + 1) == DAGGER || s.getOrNull(i + 2) == DAGGER) -> {
                // An alif inside a word; at its end people write the ى too («موسى»).
                var j = i + 1
                while (j < s.length && isMark(s[j])) j++
                if (j < s.length && !s[j].isWhitespace()) return ""
            }
            c == 'ل' && s.getOrNull(i - 1) == 'ٱ' && ONE_LAM.matchesAt(s, i) -> return "لل"
        }
        return letter(c)?.lowercaseChar()?.toString().orEmpty()
    }

    fun fold(s: String): Folded {
        val sb = StringBuilder(s.length)
        val map = IntArray(s.length * 2)
        for (i in s.indices) for (l in read(s, i)) {
            if (l == ' ' && (sb.isEmpty() || sb.last() == ' ')) continue
            if ((l == 'و' || l == 'ي') && sb.isNotEmpty() && sb.last() == l) continue
            map[sb.length] = i
            sb.append(l)
        }
        return Folded(sb.toString(), map.copyOf(sb.length))
    }

    /** [s] with its alifs kept (all alike), which [fold] leaves out. */
    private fun spelled(s: String): String =
        s.mapNotNull { c -> if (c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ') 'ا' else if (c == 'ا') c else letter(c) }.joinToString("").trim()

    /**
     * Which of the surahs' [names] is [typed] in full, with «سورة» or without; null when none is, or
     * when it may be two: «النساء» and «الناس» fold alike, and their alifs tell them apart.
     */
    fun named(names: List<String>, typed: String): Int? {
        val text = typed.replace("سورة", "").trim()
        val f = fold(text).text
        val alike = names.indices.filter { fold(names[it]).text == f }
        return alike.singleOrNull() ?: alike.singleOrNull { spelled(names[it]) == spelled(text) }
    }

    /** The query's words, folded. */
    fun terms(query: String): List<String> = fold(query).text.split(' ').filter { it.isNotEmpty() }

    /** Where each term falls in [f] (original-text ranges), or null if a term is missing. */
    fun ranges(f: Folded, original: String, terms: List<String>): List<IntRange>? {
        val out = ArrayList<IntRange>()
        for (t in terms) {
            var from = f.text.indexOf(t)
            if (from < 0) return null
            while (from >= 0) {
                val start = f.map[from]
                var end = f.map[from + t.length - 1] + 1
                // Keep the marks that sit on the last letter inside the highlight.
                while (end < original.length && letter(original[end]) == null && !original[end].isWhitespace()) end++
                out += start until end
                from = f.text.indexOf(t, from + t.length)
            }
        }
        return out
    }

    /** Texts by their place in the list with the matched ranges, and how many matched in all. */
    class Found(val texts: List<Pair<Int, List<IntRange>>>, val total: Int)

    /** The first [max] texts that have every word of [query], those with the words together first. */
    fun search(folded: Array<Folded>, original: (Int) -> String, query: String, max: Int): Found {
        val terms = terms(query)
        val phrase = fold(query).text.trim()
        val together = ArrayList<Pair<Int, List<IntRange>>>()
        val apart = ArrayList<Pair<Int, List<IntRange>>>()
        var total = 0
        for (i in folded.indices) {
            val r = ranges(folded[i], original(i), terms) ?: continue
            total++
            val group = if (folded[i].text.contains(phrase)) together else apart
            if (group.size < max) group += i to r
        }
        return Found((together + apart).take(max), total)
    }

    /** Where the first [n] words of [text] end; signs standing alone (۞, ۩, pause marks) are not counted. */
    fun wordsEnd(text: String, n: Int): Int {
        var left = n
        var i = 0
        while (left > 0 && i < text.length) {
            while (i < text.length && text[i] == ' ') i++
            val from = i
            while (i < text.length && text[i] != ' ') i++
            if ((from until i).any { text[it].isLetter() }) left--
        }
        return i
    }
}

/**
 * A long list of cards in [scroll], a few screens of them at a time: some at once, then more as the
 * user nears the end of those shown.
 */
internal class CardsOnScroll(private val scroll: NestedScrollView) {
    private var box: View? = null
    private var more: (() -> Unit)? = null

    init {
        scroll.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
            val shown = box ?: return@OnScrollChangeListener
            // The cards added last are not laid out yet: where they end isn't known.
            if (!shown.isLayoutRequested && y + scroll.height * 3 > shown.bottom) more?.invoke()
        })
    }

    /** Fills [into] (inside the scrolled view) with [items], the [first] ones at once; it takes the last list's place. */
    fun <T> fill(into: LinearLayout, items: List<T>, first: Int = STEP, add: (T) -> Unit) {
        val left = items.iterator()
        fun step(n: Int) {
            for (k in 0 until n) if (left.hasNext()) add(left.next())
            if (!left.hasNext()) clear()
        }
        box = into
        more = { step(STEP) }
        step(first)
    }

    /** Nothing more is added. */
    fun clear() {
        box = null
        more = null
    }

    companion object {
        const val STEP = 40
    }
}

/**
 * «بحث متقدم» for the Quran: one field searches the surah names, the text of every ayah and the
 * bookmarks, with chips to narrow it. Results come grouped (with how many in each), the matched
 * words highlighted; a tap opens the place.
 */
object QuranSearchSheet {
    class Mark(val name: String, val ayah: Int)

    private const val MAX_AYAHS = 300

    @Volatile
    private var folded: Array<QuranMatch.Folded>? = null

    private fun foldedAyahs(): Array<QuranMatch.Folded> =
        folded ?: Array(QuranData.ayahs.size) { QuranMatch.fold(QuranData.display(it)) }.also { folded = it }

    /** Latin and Arabic-Indic digits read as one number, or null. */
    private fun number(s: String): Int? =
        s.trim().map { c -> if (c in '٠'..'٩') '0' + (c - '٠') else if (c in '۰'..'۹') '0' + (c - '۰') else c }.joinToString("").toIntOrNull()

    /**
     * An ayah written as a reference: «٢:٢٥٥», «2/255», «2 255» or «البقرة ٢٥٥» (surah then ayah
     * number); the 0-based ayah, or null when the query is not one.
     */
    fun reference(query: String): Int? {
        val q = query.trim()
        Regex("""^([0-9٠-٩۰-۹]{1,3})\s*[:/.\-،,\s]\s*([0-9٠-٩۰-۹]{1,3})$""").find(q)?.let { m ->
            val s = number(m.groupValues[1]) ?: return null
            val a = number(m.groupValues[2]) ?: return null
            return at(s - 1, a)
        }
        val m = Regex("""^(.+?)\s*[:\s]\s*([0-9٠-٩۰-۹]{1,3})$""").find(q) ?: return null
        val name = QuranMatch.fold(m.groupValues[1].replace("سورة", "").trim()).text.trim()
        if (name.isEmpty()) return null
        val sura = QuranMatch.named(QuranData.suras.map { it.name }, m.groupValues[1])
            ?: QuranData.suras.indices.firstOrNull { QuranMatch.fold(QuranData.suras[it].name).text.startsWith(name) }
            ?: return null
        return at(sura, number(m.groupValues[2]) ?: return null)
    }

    private fun at(sura: Int, ayah: Int): Int? {
        val s = QuranData.suras.getOrNull(sura) ?: return null
        return if (ayah in 1..s.ayas) s.start + ayah - 1 else null
    }

    /**
     * [title]: the sheet's heading; without [marks] (picking a place, e.g. where the wird starts)
     * the bookmarks chip is left out. Gives the sheet's window back.
     */
    fun show(
        ctx: Context, marks: List<Mark>, onAyah: (Int) -> Unit, onSura: (Int) -> Unit,
        title: String = t("بحث متقدم"), withMarks: Boolean = true,
    ): BottomSheetDialog {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val primary = ctx.getColor(R.color.primary)
        val onSurface = ctx.getColor(R.color.on_surface)
        val dim = ctx.getColor(R.color.on_surface_variant)
        val quranFont = runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()
        val sheet = BottomSheetDialog(ctx)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        root.addView(TextView(ctx).apply {
            text = title
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(onSurface)
            setPadding(dp(4), dp(4), dp(4), dp(12))
            backClosing(sheet)
        })
        val field = TextInputLayout(ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = t("ابحث عن سورة أو آية")
            startIconDrawable = ctx.getDrawable(R.drawable.ic_search)
            endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
            boxStrokeColor = primary
            setBoxCornerRadii(dp(18).toFloat(), dp(18).toFloat(), dp(18).toFloat(), dp(18).toFloat())
        }
        val input = TextInputEditText(field.context).apply {
            setSingleLine()
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        field.addView(input)
        root.addView(field)

        // 0 all, 1 surahs, 2 ayahs, 3 bookmarks.
        var filter = 0
        val chips = ChoiceChips(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
            setPadding(0, dp(12), 0, dp(4))
        }
        root.addView(chips)

        val results = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(24))
        }
        val scroll = NestedScrollView(ctx).apply { addView(results) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        fun card(onClick: () -> Unit, build: LinearLayout.() -> Unit): View = MaterialCardView(ctx).apply {
            radius = dp(24).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ctx.getColor(R.color.surface))
            strokeColor = ctx.getColor(R.color.outline)
            strokeWidth = dp(1)
            isClickable = true
            setOnClickListener {
                sheet.dismiss()
                onClick()
            }
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(16))
                build()
            })
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(12) }
        }

        fun pill(text: String) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(onSurface)
            background = ctx.getDrawable(R.drawable.pill_bg)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }

        fun titleRow(title: String, number: String?) = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(ctx).apply {
                text = title
                setTextAppearance(R.style.Text_TitleSmall)
                setTextColor(onSurface)
                typeface = Typeface.create(typeface, Typeface.BOLD)
            })
            if (number != null) addView(pill(number), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) })
        }

        fun highlighted(text: String, ranges: List<IntRange>) = SpannableString(text).apply {
            for (r in ranges) {
                setSpan(ForegroundColorSpan(primary), r.first, r.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(StyleSpan(Typeface.BOLD), r.first, r.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        fun section(title: String, count: Int) {
            results.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(16), dp(4), dp(8))
                addView(TextView(ctx).apply {
                    text = title
                    setTextAppearance(R.style.Text_LabelLarge)
                    setTextColor(primary)
                })
                addView(pill(L.digits(count.toString())), LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(8) })
            })
        }

        fun note(text: String) {
            results.addView(TextView(ctx).apply {
                this.text = text
                gravity = Gravity.CENTER
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(dim)
                setPadding(dp(8), dp(28), dp(8), dp(8))
            })
        }

        val ayahCards = CardsOnScroll(scroll)
        var generation = 0
        val main = android.os.Handler(android.os.Looper.getMainLooper())

        fun run() {
            val query = input.text?.toString().orEmpty()
            val terms = QuranMatch.terms(query)
            val gen = ++generation
            ayahCards.clear()
            results.removeAllViews()
            if (terms.isEmpty()) {
                note(t("اكتب كلمة من آية، أو اسم سورة أو رقمها، أو رقم السورة والآية مثل ٢:٢٥٥"))
                return
            }
            thread {
                // Surahs by name or number.
                val number = number(query)
                val ref = reference(query)
                val suras = QuranData.suras.indices.filter { i ->
                    number == i + 1 || QuranMatch.ranges(QuranMatch.fold(QuranData.suras[i].name), QuranData.suras[i].name, terms) != null
                }
                val found = QuranMatch.search(foldedAyahs(), QuranData::display, query, MAX_AYAHS)
                val ordered = found.texts
                val total = found.total
                val markHits = marks.filter { QuranMatch.ranges(QuranMatch.fold(it.name), it.name, terms) != null }
                main.post {
                    if (gen != generation || !sheet.isShowing) return@post
                    results.removeAllViews()
                    var shown = 0
                    // «٢:٢٥٥» or «البقرة ٢٥٥»: that ayah first.
                    if (ref != null && filter != 3) {
                        val sura = QuranData.suraOf(ref)
                        section(t("الآية"), 1)
                        results.addView(card({ onAyah(ref) }) {
                            addView(titleRow(t("سورة {0} · الآية {1}", QuranData.suras[sura].name, L.digits((ref - QuranData.suras[sura].start + 1).toString())), null))
                            addView(TextView(ctx).apply {
                                text = QuranData.tied(QuranData.display(ref))
                                typeface = quranFont
                                textSize = 19f
                                setTextColor(onSurface)
                                setLineSpacing(0f, 1.25f)
                                textDirection = View.TEXT_DIRECTION_RTL
                                maxLines = 4
                                ellipsize = android.text.TextUtils.TruncateAt.END
                                setPadding(0, dp(8), 0, 0)
                            })
                        })
                        shown++
                    }
                    if ((filter == 0 || filter == 1) && suras.isNotEmpty()) {
                        section(t("السور"), suras.size)
                        suras.forEach { i ->
                            val s = QuranData.suras[i]
                            results.addView(card({ onSura(i) }) {
                                addView(titleRow(t("سورة {0}", s.name), L.digits((i + 1).toString())))
                                addView(TextView(ctx).apply {
                                    val place = if (s.meccan) t("مكية") else t("مدنية")
                                    val ayahs = L.digits(s.ayas.toString())
                                    text = if (countsFew(s.ayas)) t("{0} · {1} آيات", place, ayahs) else t("{0} · {1} آية", place, ayahs)
                                    setTextAppearance(R.style.Text_BodySmall)
                                    setTextColor(dim)
                                })
                            })
                        }
                        shown++
                    }
                    if ((filter == 0 || filter == 2) && total > 0) {
                        section(t("الآيات"), total)
                        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                        results.addView(box)
                        ayahCards.fill(box, ordered) { (a, ranges) ->
                            val sura = QuranData.suraOf(a)
                            val text = QuranData.display(a)
                            box.addView(card({ onAyah(a) }) {
                                addView(titleRow(QuranData.suras[sura].name, L.digits((a - QuranData.suras[sura].start + 1).toString())))
                                addView(TextView(ctx).apply {
                                    this.text = highlighted(QuranData.tied(text), ranges)
                                    typeface = quranFont
                                    textSize = 19f
                                    setTextColor(onSurface)
                                    setLineSpacing(0f, 1.25f)
                                    textDirection = View.TEXT_DIRECTION_RTL
                                    maxLines = 4
                                    ellipsize = android.text.TextUtils.TruncateAt.END
                                    setPadding(0, dp(8), 0, 0)
                                })
                            })
                        }
                        if (total > ordered.size) {
                            val more = total - ordered.size
                            note(if (countsFew(more)) t("وأكثر من ذلك: {0} آيات. اكتب كلمة أخرى لتضييق البحث.", L.digits(more.toString()))
                            else t("وأكثر من ذلك: {0} آية. اكتب كلمة أخرى لتضييق البحث.", L.digits(more.toString())))
                        }
                        shown++
                    }
                    if ((filter == 0 || filter == 3) && markHits.isNotEmpty()) {
                        section(t("الفواصل"), markHits.size)
                        markHits.forEach { m ->
                            val sura = QuranData.suraOf(m.ayah)
                            results.addView(card({ onAyah(m.ayah) }) {
                                addView(titleRow(m.name, null))
                                addView(TextView(ctx).apply {
                                    text = t("سورة {0} · الآية {1}", QuranData.suras[sura].name, L.digits((m.ayah - QuranData.suras[sura].start + 1).toString()))
                                    setTextAppearance(R.style.Text_BodySmall)
                                    setTextColor(dim)
                                })
                            })
                        }
                        shown++
                    }
                    if (shown == 0) note(t("ما لقينا شيء لـ«{0}»", query.trim()))
                }
            }
        }

        (if (withMarks) listOf(t("الكل"), t("السور"), t("الآيات"), t("الفواصل")) else listOf(t("الكل"), t("السور"), t("الآيات"))).forEachIndexed { i, label ->
            chips.addView(ChoiceChips.make(chips, label).apply {
                isChecked = i == 0
                setOnClickListener {
                    filter = i
                    run()
                }
            })
        }

        var pending: Runnable? = null
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                pending?.let(main::removeCallbacks)
                pending = Runnable { run() }.also { main.postDelayed(it, 220) }
            }
        })

        sheet.setContentView(root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.setOnShowListener {
            // Full height, so the results have room.
            sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.layoutParams?.height =
                ViewGroup.LayoutParams.MATCH_PARENT
            input.requestFocus()
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
        sheet.show()
        run()
        return sheet
    }
}
