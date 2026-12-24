package com.adhan.widget

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import com.adhan.widget.QuranSimilarData.Passage
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.concurrent.thread
import kotlin.math.abs

/** A catalog of curated examples and their verse comparisons. */
open class QuranSimilarFragment : QuranThemedFragment() {
    companion object {
        const val ARG_AYAH = "ayah"
        private const val STATE_EXAMPLE = "example"
        private const val STATE_SECTION = "section"
        private const val STATE_SECTION_SCROLL = "section_scroll"
        const val RESULT_JUMP = "similar_jump"
        const val KEY_TARGET = "target"

        /** Letters as the Quran's search compares them ([QuranMatch]). */
        fun plain(text: String): String = QuranMatch.fold(text).text
    }

    private lateinit var content: LinearLayout
    private lateinit var title: TextView
    private lateinit var back: MaterialButton
    private lateinit var comparisonControls: View
    private var browsing = true
    private val backToCatalog = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = navigateBack()
    }
    private lateinit var positionLabel: TextView
    private lateinit var previous: MaterialButton
    private lateinit var next: MaterialButton
    private lateinit var scroll: NestedScrollView
    private lateinit var cards: CardsOnScroll
    private var font: Typeface? = null
    private var selected = 0
    private var selectedExample = -1
    private var anchorPassage: Passage? = null
    private var matches = emptyList<Passage>()
    private var position = 0
    private var requestId = 0
    private var ready = false
    /** Its place was read from the arguments or the saved state once. */
    private var opened = false
    private var section: QuranSimilarData.Section? = null
    private var sectionOffset = 0
    private var query = ""
    private val density get() = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).toInt()
    private fun digits(n: Int) = QuranData.arabicDigits(n)

    /** «٢٠ مثالاً», «٣ أمثلة», «مثالان». */
    private fun count(n: Int) = when {
        n == 1 -> t("مثال واحد")
        n == 2 -> t("مثالان")
        n in 3..10 -> t("{0} أمثلة", digits(n))
        else -> t("{0} مثالاً", digits(n))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        val ctx = requireContext()
        // A sideways swipe on a comparison moves to the next (or previous) example of the section.
        val swipe = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val start = e1 ?: return false
                val dx = e2.x - start.x
                val dy = e2.y - start.y
                if (browsing || abs(dx) < dp(80) || abs(dx) < abs(dy) * 2 || abs(vx) < 800) return false
                // Pages turn the Mushaf way: a swipe to the right is the next one.
                stepExample(if (dx > 0) 1 else -1)
                return true
            }
        })
        val root = object : LinearLayout(ctx) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (!browsing) swipe.onTouchEvent(ev)
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setBackgroundColor(ctx.getColor(R.color.bg))
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
            title = TextView(ctx).apply {
                text = t("المتشابهات اللفظية")
                setTextAppearance(R.style.Text_TitleLarge)
                setTextColor(ctx.getColor(R.color.on_surface))
            }
            back = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_arrow_back)
                contentDescription = t("الرجوع إلى المصحف")
                setOnClickListener { navigateBack() }
            }
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(back)
        })
        comparisonControls = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = cutShape(ctx.getColor(R.color.surface), dp(12).toFloat(), dp(1).toFloat(), ctx.getColor(R.color.outline))
            fun arrow(desc: String, flip: Boolean, onTap: () -> Unit) =
                MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                    setIconResource(R.drawable.ic_arrow_back)
                    if (flip) rotation = 180f
                    contentDescription = desc
                    setOnClickListener { onTap() }
                }
            previous = arrow(t("المتشابه السابق"), false) { if (position > 0) { position--; render() } }
            next = arrow(t("المتشابه التالي"), true) { if (position < matches.lastIndex) { position++; render() } }
            positionLabel = TextView(ctx).apply {
                gravity = Gravity.CENTER
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(ctx.getColor(R.color.primary))
                setBackgroundResource(R.drawable.row_ripple)
                minHeight = dp(40)
                contentDescription = t("اختر نتيجة من المتشابهات")
                setOnClickListener { chooseMatch() }
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            addView(previous)
            addView(positionLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(next)
        }
        root.addView(comparisonControls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
        })
        content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(28))
        }
        scroll = NestedScrollView(ctx).apply {
            isFillViewport = true
            addView(content)
        }
        cards = CardsOnScroll(scroll)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    override fun onViewCreated(view: View, saved: Bundle?) {
        super.onViewCreated(view, saved)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backToCatalog)
        if (QuranSimilarData.examples.isEmpty()) {
            showCatalog()
            return
        }
        showLoading()
        // Only the view made again (the side rail shown or hidden): the fragment still knows its place.
        if (saved != null || !opened) {
            selected = saved?.getInt(ARG_AYAH, -1) ?: arguments?.getInt(ARG_AYAH, -1) ?: -1
            selectedExample = saved?.getInt(STATE_EXAMPLE, -1) ?: -1
            section = QuranSimilarData.Section.entries.getOrNull(saved?.getInt(STATE_SECTION, -1) ?: -1)
            sectionOffset = saved?.getInt(STATE_SECTION_SCROLL, 0) ?: 0
        }
        opened = true
        val ctx = requireContext().applicationContext
        thread(name = "QuranSimilarLoad", isDaemon = true) {
            QuranData.load(ctx)
            val loadedFont = runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()
            activity?.runOnUiThread {
                if (view == this.view) {
                    font = loadedFont
                    ready = true
                    if (QuranSimilarData.exampleFor(selected) == null) showCatalog() else search()
                }
            }
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putInt(ARG_AYAH, if (browsing) -1 else selected)
        out.putInt(STATE_EXAMPLE, if (browsing) -1 else selectedExample)
        out.putInt(STATE_SECTION, section?.ordinal ?: -1)
        out.putInt(STATE_SECTION_SCROLL, if (browsing && section != null) scroll.scrollY else sectionOffset)
        super.onSaveInstanceState(out)
    }

    private fun navigateBack() {
        if (ready && !browsing) {
            showCatalog()
        } else if (ready && section != null) {
            section = null
            sectionOffset = 0
            query = ""
            showCatalog()
        } else {
            parentFragmentManager.popBackStack()
        }
    }

    // ---- shared pieces ----

    private fun card(build: LinearLayout.() -> Unit) = MaterialCardView(requireContext()).apply {
        val ctx = context
        setCardBackgroundColor(ctx.getColor(R.color.surface))
        radius = dp(22).toFloat()
        strokeColor = ctx.getColor(R.color.outline)
        strokeWidth = dp(1)
        cardElevation = 0f
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            build()
        })
    }

    private fun spaced(top: Int = 10) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    /** A round badge with a number in it. */
    private fun badge(n: Int, size: Int = 40) = TextView(requireContext()).apply {
        text = digits(n)
        gravity = Gravity.CENTER
        setTextAppearance(if (size < 40) R.style.Text_LabelLarge else R.style.Text_TitleMedium)
        setTextColor(context.getColor(R.color.on_primary_container))
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.getColor(R.color.primary_container))
        }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private fun chevron() = ImageView(requireContext()).apply {
        setImageResource(R.drawable.ic_chevron)
        imageTintList = android.content.res.ColorStateList.valueOf(context.getColor(R.color.on_surface_variant))
        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
    }

    private fun small(text: String) = TextView(requireContext()).apply {
        this.text = text
        setTextAppearance(R.style.Text_BodySmall)
        setTextColor(context.getColor(R.color.on_surface_variant))
    }

    /** The first words of the example, or its name when it has one. */
    private fun titleView(example: QuranSimilarData.Example, big: Boolean = false) = TextView(requireContext()).apply {
        val named = example.title
        if (named != null) {
            text = named
            setTextAppearance(if (big) R.style.Text_TitleLarge else R.style.Text_TitleMedium)
        } else {
            text = QuranData.display(example.passages.first().indices.first).split(' ').take(5).joinToString(" ")
            typeface = font
            textSize = if (big) 24f else 20f
        }
        setTextColor(context.getColor(R.color.on_surface))
        textDirection = View.TEXT_DIRECTION_RTL
    }

    private fun placeChips(example: QuranSimilarData.Example) = ChipGroup(requireContext()).apply {
        chipSpacingHorizontal = dp(6)
        chipSpacingVertical = dp(2)
        example.passages.forEach { passage ->
            addView(Chip(context).apply {
                text = QuranData.suras[passage.surah - 1].name + " " + passageNumbers(passage)
                isClickable = false
                isFocusable = false
                setEnsureMinTouchTargetSize(false)
                chipMinHeight = dp(28).toFloat()
                setTextAppearance(R.style.Text_LabelMedium)
                setTextColor(context.getColor(R.color.primary))
                chipBackgroundColor = android.content.res.ColorStateList.valueOf(context.getColor(R.color.surface_variant))
                chipStrokeWidth = 0f
            })
        }
    }

    // ---- the catalog: sections, then the examples of one ----

    private fun showCatalog() {
        browsing = true
        val current = section
        backToCatalog.isEnabled = current != null
        title.text = current?.let { t(it.label) } ?: t("المتشابهات اللفظية")
        back.contentDescription = if (current == null) t("الرجوع إلى المصحف") else t("الرجوع إلى الأقسام")
        requestId++
        comparisonControls.visibility = View.GONE
        cards.clear()
        content.removeAllViews()
        if (QuranSimilarData.examples.isEmpty()) {
            content.addView(message(t("لا توجد متشابهات")))
            return
        }
        if (current == null) showSections() else showExamples(current)
        scroll.scrollTo(0, 0)
        if (current != null && sectionOffset > 0) {
            scroll.post { if (browsing && section == current) scroll.scrollTo(0, sectionOffset) }
        }
    }

    private fun showSections() {
        val ctx = requireContext()
        val examples = QuranSimilarData.examples
        val sections = examples.map { it.section }.distinct()
        // What this is, at a glance.
        content.addView(MaterialCardView(ctx).apply {
            setCardBackgroundColor(ctx.getColor(R.color.primary_container))
            radius = dp(24).toFloat()
            strokeWidth = 0
            cardElevation = 0f
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(18), dp(20), dp(18))
                addView(TextView(ctx).apply {
                    text = t("{0} في {1} أقسام", count(examples.size), digits(sections.size))
                    setTextAppearance(R.style.Text_TitleLarge)
                    setTextColor(ctx.getColor(R.color.on_primary_container))
                })
                addView(TextView(ctx).apply {
                    text = t("آيات تتشابه ألفاظها وتختلف في حرف أو كلمة. اختر قسماً، ثم مثالاً، وقارن الموضعين.")
                    setTextAppearance(R.style.Text_BodyMedium)
                    setTextColor(ctx.getColor(R.color.on_primary_container))
                    alpha = 0.85f
                    setPadding(0, dp(6), 0, 0)
                })
            })
        })
        content.addView(TextView(ctx).apply {
            text = t("الأقسام")
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
            setPadding(dp(4), dp(20), dp(4), dp(2))
        })
        sections.forEachIndexed { i, category ->
            val n = examples.count { it.section == category }
            content.addView(card {
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(badge(i + 1))
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(TextView(context).apply {
                            text = t(category.label)
                            setTextAppearance(R.style.Text_TitleMedium)
                            setTextColor(context.getColor(R.color.on_surface))
                        })
                        addView(small(count(n)).apply { setPadding(0, dp(2), 0, 0) })
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = dp(14)
                        marginEnd = dp(8)
                    })
                    addView(chevron())
                })
            }.apply {
                contentDescription = t(category.label) + " · " + count(n)
                setOnClickListener {
                    section = category
                    sectionOffset = 0
                    query = ""
                    showCatalog()
                }
            }, spaced())
        }
        content.addView(sourceButton(), spaced(16))
    }

    private fun showExamples(current: QuranSimilarData.Section) {
        val ctx = requireContext()
        val all = QuranSimilarData.examples.withIndex().filter { it.value.section == current }
        content.addView(small(count(all.size)).apply { setPadding(dp(4), 0, dp(4), dp(8)) })
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val empty = message(t("ما فيه أمثلة تطابق البحث."))
        fun fill(whole: Boolean = false) {
            list.removeAllViews()
            val q = plain(query.trim())
            val shown = all.filter { (_, e) -> q.isEmpty() || searchText(e).contains(q) }
            empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
            cards.fill(list, shown, if (whole) shown.size else CardsOnScroll.STEP) { (index, example) ->
                val number = all.indexOfFirst { it.index == index } + 1
                list.addView(card {
                    addView(LinearLayout(context).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        addView(badge(number, 32))
                        addView(LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(titleView(example))
                            addView(placeChips(example), spaced(4))
                        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginStart = dp(12)
                            marginEnd = dp(8)
                        })
                        addView(chevron())
                    })
                }.apply {
                    setOnClickListener {
                        sectionOffset = scroll.scrollY
                        selectedExample = index
                        selected = example.passages.first().indices.first
                        search()
                    }
                }, spaced(8))
            }
        }
        // While typing, only once it pauses.
        val typed = Runnable { if (list.isAttachedToWindow) fill() }
        content.addView(TextInputLayout(ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = t("ابحث بسورة أو كلمة")
            setStartIconDrawable(R.drawable.ic_search)
            endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
            setBoxCornerRadii(dp(28).toFloat(), dp(28).toFloat(), dp(28).toFloat(), dp(28).toFloat())
            addView(TextInputEditText(context).apply {
                isSingleLine = true
                setText(query)
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                doAfterTextChanged {
                    query = it?.toString().orEmpty()
                    list.removeCallbacks(typed)
                    list.postDelayed(typed, 220)
                }
            })
        })
        content.addView(empty)
        content.addView(list)
        // Coming back to a place down the list: it must be there to go to.
        fill(whole = sectionOffset > 0)
    }

    private val searchCache = HashMap<QuranSimilarData.Example, String>()

    /** The name, the surahs and the verses of an example, as plain letters. */
    private fun searchText(e: QuranSimilarData.Example) = searchCache.getOrPut(e) {
        plain(buildString {
            append(e.title.orEmpty()).append(' ')
            e.passages.forEach { p ->
                append(QuranData.suras[p.surah - 1].name).append(' ').append(p.text).append(' ')
            }
        })
    }

    // ---- one example: the verse and the ones like it ----

    /** The examples of the section of the one on screen, in order. */
    private fun sectionExamples(): List<Int> {
        val current = QuranSimilarData.examples.getOrNull(selectedExample) ?: return emptyList()
        return QuranSimilarData.examples.indices.filter { QuranSimilarData.examples[it].section == current.section }
    }

    private fun stepExample(step: Int) {
        val list = sectionExamples()
        val at = list.indexOf(selectedExample)
        val to = list.getOrNull(at + step) ?: return
        selectedExample = to
        selected = QuranSimilarData.examples[to].passages.first().indices.first
        content.animate().cancel()
        content.alpha = 0f
        content.translationX = dp(if (step > 0) 40 else -40).toFloat()
        search()
        content.animate().alpha(1f).translationX(0f).setDuration(220).start()
    }

    private fun chooseMatch() {
        if (matches.size < 2) return
        val labels = matches.map { passage ->
            "${passageLabel(passage)}\n${passage.text.take(48)}"
        }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(t("اختر المتشابه"))
            .setSingleChoiceItems(labels, position) { dialog, which ->
                dialog.dismiss()
                position = which
                render()
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun search() {
        val id = ++requestId
        val ayah = selected
        val example = QuranSimilarData.examples.getOrNull(selectedExample)
        val anchor = example?.passages?.firstOrNull { ayah in it.indices } ?: Passage.ofAyah(ayah)
        anchorPassage = anchor
        browsing = false
        title.text = example?.section?.let { t(it.label) } ?: t("المتشابهات اللفظية")
        back.contentDescription = if (section == null) t("الرجوع إلى الأقسام") else t("الرجوع إلى الأمثلة")
        backToCatalog.isEnabled = true
        matches = emptyList()
        position = 0
        showLoading()
        thread(name = "QuranSimilarFind", isDaemon = true) {
            val found = example?.passages?.filterNot { it == anchor } ?: QuranSimilarData.relatedPassages(ayah)
            activity?.runOnUiThread {
                if (view != null && id == requestId) {
                    matches = found
                    render()
                }
            }
        }
    }

    private fun showLoading() {
        if (!::content.isInitialized) return
        comparisonControls.visibility = View.GONE
        cards.clear()
        content.removeAllViews()
        content.addView(ProgressBar(requireContext()).apply {
            contentDescription = t("جارٍ البحث عن المتشابهات…")
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(48)
        })
    }

    private fun render() {
        if (!isAdded || view == null) return
        val ctx = requireContext()
        val anchor = anchorPassage ?: return
        val other = matches.getOrNull(position)
        val differences = other?.let { QuranSimilarData.differences(anchor.text, it.text) }
        // The bar only when there is more than one verse to compare with.
        comparisonControls.visibility = if (matches.size > 1) View.VISIBLE else View.GONE
        positionLabel.text = t("المقارنة {0} من {1}", digits(position + 1), digits(matches.size))
        positionLabel.contentDescription = t("{0} · اختر نتيجة من المتشابهات", positionLabel.text)
        previous.isEnabled = position > 0
        next.isEnabled = position < matches.lastIndex
        content.removeAllViews()

        val example = QuranSimilarData.examples.getOrNull(selectedExample) ?: QuranSimilarData.exampleFor(selected)
        // Which example this is, and that a swipe moves on.
        val siblings = sectionExamples()
        if (example != null) {
            content.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), 0, dp(4), dp(4))
                addView(titleView(example, big = true))
                val at = siblings.indexOf(selectedExample)
                if (at >= 0 && siblings.size > 1) {
                    addView(small(t("مثال {0} من {1} · اسحب للمثال التالي", digits(at + 1), digits(siblings.size))).apply {
                        setPadding(0, dp(4), 0, 0)
                    })
                }
            })
        }

        example?.hint?.let { note -> content.addView(hintCard(note), spaced(10)) }

        content.addView(verseCard(t("الموضع الأول"), anchor, differences?.first.orEmpty()), spaced(12))
        if (other == null || differences == null) {
            content.addView(message(t("ما ظهرت آيات قريبة لفظيًا لهذه الآية. اختر سورة أو آية أخرى للمراجعة.")))
        } else {
            content.addView(verseCard(t("الموضع الثاني"), other, differences.second), spaced(10))
            content.addView(small(if (differences.first.isEmpty() && differences.second.isEmpty())
                t("الكلمات متطابقة عند تجاهل التشكيل وعلامات الوقف.")
            else t("الكلمات الملوّنة هي مواضع الاختلاف بين الآيتين.")).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), 0)
            })
        }
        if (example != null && example.sourcePage > 0) content.addView(sourceButton(example.sourcePage), spaced(12))
        scroll.scrollTo(0, 0)
    }

    /** «ضابط الحفظ»: folded until tapped. */
    private fun hintCard(note: String): View {
        val ctx = requireContext()
        val body = TextView(ctx).apply {
            text = note
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ctx.getColor(R.color.on_surface))
            setPadding(0, dp(10), 0, dp(2))
            visibility = View.GONE
        }
        // ic_chevron is mirrored in RTL, so the turn that points it down depends on the direction.
        val down = if (L.direction == View.LAYOUT_DIRECTION_RTL) -90f else 90f
        val arrow = chevron().apply { rotation = down }
        return MaterialCardView(ctx).apply {
            setCardBackgroundColor(ctx.getColor(R.color.surface_variant))
            radius = dp(20).toFloat()
            strokeWidth = 0
            cardElevation = 0f
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                addView(LinearLayout(ctx).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(ImageView(ctx).apply {
                        setImageResource(R.drawable.ic_lightbulb)
                        imageTintList = android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.primary))
                    }, LinearLayout.LayoutParams(dp(22), dp(22)))
                    addView(TextView(ctx).apply {
                        text = t("ضابط الحفظ")
                        setTextAppearance(R.style.Text_TitleSmall)
                        setTextColor(ctx.getColor(R.color.on_surface))
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
                    addView(arrow)
                })
                addView(body)
            })
            contentDescription = t("ضابط الحفظ")
            setOnClickListener {
                val show = body.visibility != View.VISIBLE
                body.visibility = if (show) View.VISIBLE else View.GONE
                arrow.animate().rotation(if (show) -down else down).setDuration(160).start()
            }
        }
    }

    private fun sourceButton(page: Int? = null) =
        MaterialButton(requireContext(), null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            val source = t("مرجع التقسيم · عبد المحسن العباد البدر")
            text = if (page == null) source else "$source · ${t("صفحة {0}", digits(page))}"
            setTextAppearance(R.style.Text_LabelMedium)
            setTextColor(context.getColor(R.color.on_surface_variant))
            val url = if (page == null) QuranSimilarData.SOURCE_URL
                else QuranSimilarData.SOURCE_URL.substringBeforeLast('/') + "/" + page
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: ActivityNotFoundException) {
                    (activity as? MainActivity)?.toast(url)
                }
            }
        }

    private fun message(value: String) = TextView(requireContext()).apply {
        text = value
        gravity = Gravity.CENTER
        setTextAppearance(R.style.Text_BodyMedium)
        setTextColor(context.getColor(R.color.on_surface_variant))
        setPadding(dp(8), dp(16), dp(8), dp(16))
    }

    private fun passageNumbers(passage: Passage): String {
        val start = digits(passage.first)
        return if (passage.first == passage.last) start else "$start–${digits(passage.last)}"
    }

    private fun passageLabel(passage: Passage): String {
        val template = if (passage.first == passage.last) "سورة {0} · الآية {1}" else "سورة {0} · الآيات {1}"
        return t(template, QuranData.suras[passage.surah - 1].name, passageNumbers(passage))
    }

    private fun verseCard(label: String, passage: Passage, changed: List<IntRange>): MaterialCardView {
        val ctx = requireContext()
        val original = SpannableString(QuranData.tied(passage.text))
        for (range in changed) {
            original.setSpan(ForegroundColorSpan(ctx.getColor(R.color.similar_diff)), range.first,
                range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return card {
            setPadding(dp(16), dp(8), dp(4), dp(18))
            addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(ctx).apply {
                    text = label
                    setTextAppearance(R.style.Text_LabelMedium)
                    setTextColor(ctx.getColor(R.color.on_primary_container))
                    setPadding(dp(10), dp(3), dp(10), dp(3))
                    background = cutShape(ctx.getColor(R.color.primary_container), dp(6).toFloat())
                })
                addView(TextView(ctx).apply {
                    text = passageLabel(passage)
                    setTextAppearance(R.style.Text_TitleSmall)
                    setTextColor(ctx.getColor(R.color.primary))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
                // Opens this verse in the Mushaf.
                addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                    setIconResource(R.drawable.ic_nav_quran)
                    contentDescription = t("افتح في المصحف")
                    androidx.appcompat.widget.TooltipCompat.setTooltipText(this, t("افتح في المصحف"))
                    setOnClickListener {
                        parentFragmentManager.setFragmentResult(RESULT_JUMP, Bundle().apply { putInt(KEY_TARGET, passage.indices.first) })
                        parentFragmentManager.popBackStack()
                    }
                })
            })
            addView(TextView(ctx).apply {
                text = original
                typeface = font
                textSize = 25f
                setTextColor(ctx.getColor(R.color.on_surface))
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                textDirection = View.TEXT_DIRECTION_RTL
                setLineSpacing(0f, 1.25f)
                setTextIsSelectable(true)
                setPadding(0, dp(6), dp(12), 0)
            })
        }
    }

    override fun onDestroyView() {
        // Kept for a view made again, as [onSaveInstanceState] keeps it.
        if (ready && browsing) {
            selected = -1
            selectedExample = -1
            if (section != null) sectionOffset = scroll.scrollY
        }
        ready = false
        browsing = true
        backToCatalog.isEnabled = false
        requestId++
        super.onDestroyView()
    }
}
