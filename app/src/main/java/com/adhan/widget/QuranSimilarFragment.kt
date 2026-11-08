package com.adhan.widget

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.NestedScrollView
import com.adhan.widget.QuranSimilarData.Passage
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.concurrent.thread

/** A catalog of curated examples and their verse comparisons. */
open class QuranSimilarFragment : QuranThemedFragment() {
    companion object {
        const val ARG_AYAH = "ayah"
        private const val STATE_EXAMPLE = "example"
        private const val STATE_SECTION = "section"
        private const val STATE_SECTION_SCROLL = "section_scroll"
        const val RESULT_JUMP = "similar_jump"
        const val KEY_TARGET = "target"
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
    private var font: Typeface? = null
    private var selected = 0
    private var selectedExample = -1
    private var anchorPassage: Passage? = null
    private var matches = emptyList<Passage>()
    private var position = 0
    private var requestId = 0
    private var ready = false
    private var section: QuranSimilarData.Section? = null
    private var sectionOffset = 0
    private val density get() = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).toInt()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setBackgroundColor(ctx.getColor(R.color.bg))
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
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
            previous = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_arrow_back)
                contentDescription = t("المتشابه السابق")
                setOnClickListener { if (position > 0) { position--; render() } }
            }
            next = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_arrow_back)
                rotation = 180f
                contentDescription = t("المتشابه التالي")
                setOnClickListener { if (position < matches.lastIndex) { position++; render() } }
            }
            positionLabel = TextView(ctx).apply {
                gravity = Gravity.CENTER
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(ctx.getColor(R.color.primary))
                setBackgroundResource(R.drawable.row_ripple)
                minHeight = dp(48)
                contentDescription = t("اختر نتيجة من المتشابهات")
                setOnClickListener { chooseMatch() }
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            addView(previous)
            addView(positionLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(next)
        }
        root.addView(comparisonControls)
        content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(28))
        }
        scroll = NestedScrollView(ctx).apply {
            isFillViewport = true
            addView(content)
        }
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
        selected = saved?.getInt(ARG_AYAH, -1) ?: arguments?.getInt(ARG_AYAH, -1) ?: -1
        selectedExample = saved?.getInt(STATE_EXAMPLE, -1) ?: -1
        section = QuranSimilarData.Section.entries.getOrNull(saved?.getInt(STATE_SECTION, -1) ?: -1)
        sectionOffset = saved?.getInt(STATE_SECTION_SCROLL, 0) ?: 0
        val ctx = requireContext().applicationContext
        thread(name = "QuranSimilarLoad", isDaemon = true) {
            QuranData.load(ctx)
            val loadedFont = runCatching { ResourcesCompat.getFont(ctx, R.font.amiri_quran) }.getOrNull()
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
            showCatalog()
        } else {
            parentFragmentManager.popBackStack()
        }
    }

    private fun showCatalog() {
        browsing = true
        val current = section
        backToCatalog.isEnabled = current != null
        title.text = current?.let { t(it.label) } ?: t("المتشابهات اللفظية")
        back.contentDescription = if (current == null) t("الرجوع إلى المصحف") else t("الرجوع إلى الأقسام")
        requestId++
        comparisonControls.visibility = View.GONE
        content.removeAllViews()
        val examples = QuranSimilarData.examples
        if (examples.isEmpty()) {
            content.addView(message(t("لا توجد متشابهات")))
            return
        }
        val ctx = requireContext()
        if (current == null) {
            examples.map { it.section }.distinct().forEach { category ->
                content.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = t(category.label)
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    minHeight = dp(52)
                    iconGravity = MaterialButton.ICON_GRAVITY_END
                    setIconResource(R.drawable.ic_chevron)
                    setOnClickListener {
                        section = category
                        sectionOffset = 0
                        showCatalog()
                    }
                })
            }
            content.addView(sourceButton())
        } else {
            examples.forEachIndexed { index, example ->
                if (example.section != current) return@forEachIndexed
                val references = example.passages.joinToString(" · ") { passage ->
                    QuranData.suras[passage.surah - 1].name + " " + passageNumbers(passage)
                }
                val exampleTitle = example.title ?: QuranData.display(example.passages.first().indices.first)
                    .split(' ').take(5).joinToString(" ")
                content.addView(MaterialButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                    text = "$exampleTitle\n$references"
                    isSingleLine = false
                    maxLines = Int.MAX_VALUE
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    minHeight = dp(56)
                    setOnClickListener {
                        sectionOffset = scroll.scrollY
                        selectedExample = index
                        selected = example.passages.first().indices.first
                        search()
                    }
                })
            }
        }
        scroll.scrollTo(0, 0)
        if (current != null && sectionOffset > 0) {
            scroll.post { if (browsing && section == current) scroll.scrollTo(0, sectionOffset) }
        }
    }

    private fun chooseMatch() {
        if (matches.isEmpty()) return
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
        title.text = t("المتشابهات اللفظية")
        back.contentDescription = if (section == null) t("الرجوع إلى الأقسام") else t("الرجوع إلى الأمثلة")
        backToCatalog.isEnabled = true
        comparisonControls.visibility = View.VISIBLE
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
        positionLabel.text = t("جارٍ البحث عن المتشابهات…")
        if (browsing) comparisonControls.visibility = View.GONE
        previous.isEnabled = false
        next.isEnabled = false
        content.removeAllViews()
        content.addView(intro())
        content.addView(ProgressBar(requireContext()).apply {
            contentDescription = t("جارٍ البحث عن المتشابهات…")
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(24)
        })
    }

    private fun render() {
        if (!isAdded || view == null) return
        val anchor = anchorPassage ?: return
        val other = matches.getOrNull(position)
        val differences = other?.let { QuranSimilarData.differences(anchor.text, it.text) }
        positionLabel.text = if (other == null) t("لا توجد نتائج")
            else t("المقارنة {0} من {1}", position + 1, matches.size)
        positionLabel.contentDescription = if (other == null) positionLabel.text
            else t("{0} · اختر نتيجة من المتشابهات", positionLabel.text)
        previous.isEnabled = position > 0
        next.isEnabled = position < matches.lastIndex
        content.removeAllViews()
        content.addView(intro())
        val example = QuranSimilarData.examples.getOrNull(selectedExample) ?: QuranSimilarData.exampleFor(selected)
        example?.hint?.let { note ->
            val hint = message(note).apply { visibility = View.GONE }
            content.addView(MaterialButton(requireContext()).apply {
                text = "أظهر ضابط الحفظ"
                setOnClickListener {
                    val show = hint.visibility != View.VISIBLE
                    hint.visibility = if (show) View.VISIBLE else View.GONE
                    text = if (show) "أخفِ ضابط الحفظ" else "أظهر ضابط الحفظ"
                }
            })
            content.addView(hint)
        }
        content.addView(verseCard(anchor, differences?.first.orEmpty()))
        if (other == null || differences == null) {
            content.addView(message(t("ما ظهرت آيات قريبة لفظيًا لهذه الآية. اختر سورة أو آية أخرى للمراجعة.")))
        } else {
            content.addView(message(if (differences.first.isEmpty() && differences.second.isEmpty())
                t("الكلمات متطابقة عند تجاهل التشكيل وعلامات الوقف.")
            else t("الكلمات المظللة تبيّن مواضع الاختلاف.")))
            content.addView(verseCard(other, differences.second))
            content.addView(MaterialButton(requireContext()).apply {
                text = t("انتقل إلى الآية المقارنة في المصحف")
                setOnClickListener {
                    parentFragmentManager.setFragmentResult(RESULT_JUMP, Bundle().apply { putInt(KEY_TARGET, other.indices.first) })
                    parentFragmentManager.popBackStack()
                }
            })
        }
        if (example != null && example.sourcePage > 0) content.addView(sourceButton(example.sourcePage))
        scroll.scrollTo(0, 0)
    }

    private fun sourceButton(page: Int? = null) =
        MaterialButton(requireContext(), null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            val source = t("مرجع التقسيم · عبد المحسن العباد البدر")
            text = if (page == null) source else "$source · ${t("صفحة {0}", QuranData.arabicDigits(page))}"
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

    private fun intro() = TextView(requireContext()).apply {
        text = t("اختر آية للمراجعة، ثم انتقل بين الآيات القريبة منها وقارن الكلمات المظللة.")
        setTextAppearance(R.style.Text_BodyMedium)
        setTextColor(context.getColor(R.color.on_surface_variant))
        setPadding(0, dp(4), 0, dp(12))
    }

    private fun message(value: String) = TextView(requireContext()).apply {
        text = value
        setTextAppearance(R.style.Text_BodyMedium)
        setTextColor(context.getColor(R.color.on_surface_variant))
        setPadding(dp(8), dp(12), dp(8), dp(12))
    }

    private fun passageNumbers(passage: Passage): String {
        val start = QuranData.arabicDigits(passage.first)
        return if (passage.first == passage.last) start else "$start–${QuranData.arabicDigits(passage.last)}"
    }

    private fun passageLabel(passage: Passage): String {
        val template = if (passage.first == passage.last) "سورة {0} · الآية {1}" else "سورة {0} · الآيات {1}"
        return t(template, QuranData.suras[passage.surah - 1].name, passageNumbers(passage))
    }

    private fun verseCard(passage: Passage, changed: List<IntRange>): MaterialCardView {
        val ctx = requireContext()
        val original = SpannableString(passage.text)
        for (range in changed) {
            original.setSpan(BackgroundColorSpan(ctx.getColor(R.color.primary_container)), range.first,
                range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            original.setSpan(ForegroundColorSpan(ctx.getColor(R.color.on_primary_container)), range.first,
                range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return MaterialCardView(ctx).apply {
            setCardBackgroundColor(ctx.getColor(R.color.surface))
            radius = dp(20).toFloat()
            strokeColor = ctx.getColor(R.color.outline)
            strokeWidth = dp(1)
            cardElevation = 0f
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(18))
                addView(TextView(ctx).apply {
                    text = passageLabel(passage)
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.primary))
                })
                addView(TextView(ctx).apply {
                    text = original
                    typeface = font
                    textSize = 25f
                    setTextColor(ctx.getColor(R.color.on_surface))
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    textDirection = View.TEXT_DIRECTION_RTL
                    setLineSpacing(0f, 1.55f)
                    setTextIsSelectable(true)
                    setPadding(0, dp(8), 0, 0)
                })
            })
        }
    }

    override fun onDestroyView() {
        ready = false
        browsing = true
        backToCatalog.isEnabled = false
        requestId++
        super.onDestroyView()
    }
}
