package com.adhan.widget

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Hadiths from Sahih al-Bukhari and Sahih Muslim only, by topic, each with its narrator and
 * number; and «محفوظاتي», the hadiths and adhkar the user starred.
 */
class HadithFragment : Fragment(), WidePage {
    override val pageDp get() = 1040

    /** One row: a hadith, or a saved dhikr (which has no narrator). */
    private class Row(val key: String, val narrator: String?, val text: String, val ref: String)

    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private var rows: List<Row> = emptyList()
    private var tab = 0
    private var query = ""
    private var font: Typeface? = null
    private lateinit var topics: List<String>

    /** 0 the chosen hadiths, 1 the whole of Sahih al-Bukhari, 2 the whole of Sahih Muslim. */
    private var mode = 0
    /** The kitab shown in each whole book. */
    private val kitab = IntArray(3)
    private lateinit var tabs: TabLayout
    private lateinit var bookButton: MaterialButton
    /** The first row on screen and its offset, to come back to once the rows are there. */
    private var place: Pair<Int, Int>? = null
    /** Each search in a whole book; an older one still running is dropped. */
    private var searchRun = 0

    private fun color(id: Int) = requireContext().getColor(id)

    /** Read here, not with the view: a screen left under another one is saved again without ever having one. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        topics = Hadiths.all(requireContext()).map { it.topic }.distinct()
        if (savedInstanceState != null) restore(savedInstanceState)
        else if (arguments?.getBoolean(ARG_SAVED) == true) tab = topics.size + 1
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        font = runCatching { ResourcesCompat.getFont(ctx, R.font.amiri) }.getOrNull()

        val toolbar = MaterialToolbar(ctx).apply {
            title = t("الأحاديث")
            setTitleTextAppearance(ctx, R.style.Text_TitleLarge)
        }
        backOnToolbar(toolbar)
        val search = TextInputLayout(ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = t("ابحث في الأحاديث")
            setStartIconDrawable(R.drawable.ic_search)
            addView(TextInputEditText(context).apply {
                maxLines = 1
                setText(query)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun afterTextChanged(s: Editable?) {
                        query = s?.toString().orEmpty()
                        place = null
                        reload()
                        list.scrollToPosition(0)
                    }
                })
            })
        }
        val modes = ChoiceBar(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
            listOf(t("مختارات"), t("البخاري"), t("مسلم")).forEachIndexed { i, label ->
                addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    id = View.generateViewId()
                    text = label
                    tag = i
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            check(getChildAt(mode).id)
            addOnButtonCheckedListener { g, id, checked ->
                if (!checked) return@addOnButtonCheckedListener
                mode = g.findViewById<View>(id).tag as Int
                tabs.visibility = if (mode == 0) View.VISIBLE else View.GONE
                bookButton.visibility = if (mode == 0) View.GONE else View.VISIBLE
                place = null
                reload()
                list.scrollToPosition(0)
            }
        }
        bookButton = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            visibility = if (mode == 0) View.GONE else View.VISIBLE
            setIconResource(R.drawable.ic_list_check)
            setOnClickListener { chooseKitab() }
        }
        tabs = TabLayout(ctx).apply {
            visibility = if (mode == 0) View.VISIBLE else View.GONE
            tabMode = TabLayout.MODE_SCROLLABLE
            background = null  // the header card's lattice shows behind the tabs
            addTab(newTab().setText(t("الكل")))
            topics.forEach { addTab(newTab().setText(t(it))) }
            addTab(newTab().setText(t("محفوظاتي")))
            getTabAt(this@HadithFragment.tab)?.select()
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    this@HadithFragment.tab = tab.position
                    place = null
                    reload()
                    list.scrollToPosition(0)
                }
                override fun onTabUnselected(tab: TabLayout.Tab) = Unit
                override fun onTabReselected(tab: TabLayout.Tab) = Unit
            })
        }
        list = RecyclerView(ctx).apply {
            // Two columns where a wide screen has the room for them.
            val columns = if (WideScreen.twoColumns(ctx)) 2 else 1
            layoutManager = if (columns == 1) LinearLayoutManager(ctx)
            else androidx.recyclerview.widget.StaggeredGridLayoutManager(columns, RecyclerView.VERTICAL)
            adapter = Adapter()
            clipToPadding = false
            // Two columns: the same 12dp gutter between them as on the other pages.
            if (columns > 1) setPadding(dp(10), dp(4), dp(10), dp(24)) else setPadding(0, dp(4), 0, dp(24))
        }
        empty = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(color(R.color.on_surface_variant))
            setPadding(dp(32), dp(48), dp(32), 0)
            visibility = View.GONE
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(16), 0, dp(16), dp(4))
            })
            addView(modes, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(16), dp(4), dp(16), dp(4))
            })
            addView(tabs)
            addView(bookButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(16), 0, dp(16), dp(4))
            })
        }
        val root = readingLayout(ctx, toolbar, header, LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(empty)
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        // Brought into view once the tabs have their widths.
        tabs.post { tabs.setScrollPosition(tab, 0f, true) }
        reload()
        return root
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("mode", mode)
        outState.putInt("tab", tab)
        outState.putIntArray("kitab", kitab)
        outState.putString("query", query)
        (if (view != null) shownPlace() else place)?.let { outState.putIntArray("place", intArrayOf(it.first, it.second)) }
    }

    override fun onDestroyView() {
        place = shownPlace()
        super.onDestroyView()
    }

    private fun restore(saved: Bundle) {
        mode = saved.getInt("mode").coerceIn(0, 2)
        tab = saved.getInt("tab").coerceIn(0, topics.size + 1)
        saved.getIntArray("kitab")?.copyInto(kitab)
        query = saved.getString("query").orEmpty()
        place = saved.getIntArray("place")?.let { it[0] to it[1] }
    }

    private fun shownPlace(): Pair<Int, Int>? {
        val first = list.getChildAt(0) ?: return place
        val at = list.getChildAdapterPosition(first)
        return if (at < 0) place else at to first.top - list.paddingTop
    }

    private fun showRows(found: List<Row>) {
        rows = found
        list.adapter?.notifyDataSetChanged()
        val (at, offset) = place ?: return
        place = null
        if (at >= list.adapter!!.itemCount) return
        when (val lm = list.layoutManager) {
            is LinearLayoutManager -> lm.scrollToPositionWithOffset(at, offset)
            is androidx.recyclerview.widget.StaggeredGridLayoutManager -> lm.scrollToPositionWithOffset(at, offset)
        }
    }

    private val savedTab get() = mode == 0 && tab == topics.size + 1

    private val collection get() = if (mode == 1) Sahih.Collection.BUKHARI else Sahih.Collection.MUSLIM

    /** The kitabs of the whole book, with how many hadiths each has. */
    private fun chooseKitab() {
        val book = Sahih.loaded(collection) ?: return
        val counts = IntArray(book.kitabs.size).also { c -> book.items.forEach { c[it.kitab]++ } }
        val labels = book.kitabs.mapIndexed { i, k -> t("{0}. كتاب {1} ({2})", i + if (collection == Sahih.Collection.MUSLIM) 0 else 1, t(k), counts[i]) }.toTypedArray()
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(Sahih.name(collection))
            .setSingleChoiceItems(labels, kitab[mode]) { dlg, i ->
                kitab[mode] = i
                place = null
                dlg.dismiss()
                reload()
                list.scrollToPosition(0)
            }
            .show()
    }

    /** A whole book: one kitab, or with a search the whole book (the first 300 found). */
    private fun reloadBook(run: Int) {
        val ctx = context ?: return
        val c = collection
        val book = Sahih.loaded(c)
        if (book == null) {
            rows = emptyList()
            list.adapter?.notifyDataSetChanged()
            empty.visibility = View.VISIBLE
            empty.text = t("جارٍ فتح {0}…", Sahih.name(c))
            bookButton.text = ""
            val app = ctx.applicationContext
            Thread {
                val read = runCatching { Sahih.load(app, c) }.isSuccess
                activity?.runOnUiThread {
                    if (!isAdded || run != searchRun) return@runOnUiThread  // the list moved on meanwhile
                    if (read) reload() else empty.text = t("تعذّر فتح {0}", Sahih.name(c))
                }
            }.apply { isDaemon = true }.start()
            return
        }
        bookButton.text = t("كتاب {0}", t(book.kitabs[kitab[mode]]))
        val q = Cities.normalize(stripMarks(query.trim()))
        fun row(it: Sahih.Item) = Row(Sahih.key(c, it), null, it.text, Sahih.reference(c, book, it))
        if (q.isEmpty()) {
            showRows(book.items.filter { it.kitab == kitab[mode] }.map(::row))
            empty.visibility = View.GONE
            return
        }
        empty.visibility = View.VISIBLE
        empty.text = t("جارٍ البحث…")
        Thread {
            val found = ArrayList<Sahih.Item>()
            var total = 0
            for (it in book.items) {
                val f = it.folded ?: Cities.normalize(stripMarks(it.text)).also { s -> it.folded = s }
                if (f.contains(q)) {
                    total++
                    if (found.size < 300) found += it
                }
                if (run != searchRun) return@Thread
            }
            activity?.runOnUiThread {
                if (!isAdded || run != searchRun) return@runOnUiThread
                showRows(found.map(::row))
                empty.visibility = View.VISIBLE
                empty.text = when {
                    total == 0 -> t("لا نتائج")
                    total == 1 -> t("حديث واحد")
                    total == 2 -> t("حديثان")
                    total > found.size && countsFew(total) -> t("{0} أحاديث، هذه أول {1}", total, found.size)
                    total > found.size -> t("{0} حديثاً، هذه أول {1}", total, found.size)
                    countsFew(total) -> t("{0} أحاديث", total)
                    else -> t("{0} حديثاً", total)
                }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun reload() {
        val ctx = context ?: return
        // Whatever an older search still finds is no longer for this list.
        val run = ++searchRun
        if (mode != 0) {
            reloadBook(run)
            return
        }
        val q = Cities.normalize(stripMarks(query))
        showRows(if (savedTab) {
            Saved.all(ctx).map { Row(it.key, null, it.text, it.ref) }
        } else {
            Hadiths.all(ctx).filter { tab == 0 || it.topic == topics[tab - 1] }.map {
                Row(it.key, Hadiths.narratorLine(it), it.text, Hadiths.reference(it))
            }
        }.filter { q.isEmpty() || Cities.normalize(stripMarks(it.text)).contains(q) || Cities.normalize(it.narrator.orEmpty()).contains(q) })
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            savedTab && query.isEmpty() -> t("ما حفظت شيئاً بعد.\nاضغط النجمة عند أي حديث أو ذكر ليظهر هنا.")
            else -> t("لا نتائج")
        }
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val d = resources.displayMetrics.density
        private fun dp(v: Int) = (v * d).toInt()

        override fun getItemCount() = rows.size + if (rows.isEmpty() || savedTab) 0 else 1  // + the source line

        override fun getItemViewType(position: Int) = if (position < rows.size) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            val view: View = if (type == 1) {
                TextView(ctx).apply {
                    gravity = Gravity.CENTER
                    textSize = 12f
                    setTextColor(color(R.color.on_surface_variant))
                    setPadding(dp(24), dp(12), dp(24), 0)
                    text = t("الأحاديث من صحيح البخاري وصحيح مسلم فقط، والأرقام بحسب ترقيم الكتابين المشهور.")
                }
            } else {
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(16), dp(16), dp(8))
                    background = cutShape(color(R.color.surface), 12 * d, d, color(R.color.outline))
                    addView(TextView(ctx).apply {
                        id = android.R.id.title
                        setTextAppearance(R.style.Text_LabelLarge)
                        setTextColor(color(R.color.primary))
                    })
                    addView(TextView(ctx).apply {
                        id = android.R.id.text1
                        textSize = 20f
                        setLineSpacing(0f, 1.5f)
                        setTextColor(color(R.color.on_surface))
                        typeface = font
                        setPadding(0, dp(8), 0, dp(8))
                    })
                    addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(TextView(ctx).apply {
                            id = android.R.id.text2
                            setTextAppearance(R.style.Text_BodySmall)
                            setTextColor(color(R.color.on_surface_variant))
                        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                            id = android.R.id.button3
                            setIconResource(R.drawable.ic_share)
                            contentDescription = t("مشاركة")
                        })
                        addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                            id = android.R.id.button2
                            setIconResource(R.drawable.ic_copy)
                            contentDescription = t("نسخ")
                        })
                        addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                            id = android.R.id.button1
                        })
                    })
                }
            }
            view.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                val side = if (WideScreen.twoColumns(ctx)) dp(6) else dp(14)
                if (type == 0) setMargins(side, dp(6), side, dp(6))
            }
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (position >= rows.size) return
            val row = rows[position]
            val v = holder.itemView
            val ctx = v.context
            v.findViewById<TextView>(android.R.id.title).apply {
                text = row.narrator.orEmpty()
                visibility = if (row.narrator == null) View.GONE else View.VISIBLE
            }
            v.findViewById<TextView>(android.R.id.text1).text = row.text
            v.findViewById<TextView>(android.R.id.text2).text = row.ref
            // Sent as text with its narrator and reference, so it travels with its source.
            v.findViewById<MaterialButton>(android.R.id.button3).setOnClickListener {
                val text = listOfNotNull(row.narrator, row.text, row.ref).joinToString("\n") + "\n\n— " + t("من تطبيق مئذنة")
                runCatching {
                    startActivity(android.content.Intent.createChooser(
                        android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text),
                        t("مشاركة"),
                    ))
                }
            }
            v.findViewById<MaterialButton>(android.R.id.button2).setOnClickListener {
                val clip = listOfNotNull(row.narrator, row.text, row.ref).joinToString("\n")
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(row.ref, clip))
                (activity as? MainActivity)?.toast(t("تم النسخ"))
            }
            v.findViewById<MaterialButton>(android.R.id.button1).apply {
                val saved = Saved.has(ctx, row.key)
                setIconResource(if (saved) R.drawable.ic_star else R.drawable.ic_star_border)
                contentDescription = if (saved) t("إزالة من محفوظاتي") else t("حفظ في محفوظاتي")
                setOnClickListener {
                    // A saved hadith keeps its narrator with its reference.
                    val ref = row.narrator?.let { "$it · ${row.ref}" } ?: row.ref
                    val nowSaved = Saved.toggle(ctx, row.key, row.text, ref)
                    (activity as? MainActivity)?.toast(if (nowSaved) t("حُفظ في محفوظاتي") else t("أُزيل من محفوظاتي"))
                    if (savedTab) reload() else notifyItemChanged(position)
                }
            }
        }
    }

    companion object {
        /** Opens on «محفوظاتي». */
        const val ARG_SAVED = "saved"

        /** [s] without vowel marks, kashida or the mushaf's own marks (a pause mark stands between two spaces). */
        internal fun stripMarks(s: String) =
            s.replace(Regex("[\\u0610-\\u061A\\u0640\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]"), "").replace(Regex(" {2,}"), " ")
    }
}
