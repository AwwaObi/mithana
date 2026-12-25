package com.adhan.widget

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.view.LayoutInflater
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.MenuCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import org.json.JSONObject
import java.time.LocalTime

private const val KEY_FILL_ABOVE = "fill_above"
private const val KEY_VERSE_COLOR = "verse_color"
private val VERSE_COLORS = listOf(0, 2, 4)
private const val KEY_AUTO_RESET = "auto_reset"
private const val KEY_SECTION = "section"
private const val KEY_PLACE = "place"
/** The sections menu in the user's order: the sections' Arabic titles, one per line. */
private const val KEY_SECTION_ORDER = "section_order"

/**
 * When each section's count starts over by itself: morning and evening at Fajr and at Asr, the
 * after-prayer adhkar at every prayer, the rest at Fajr. [times] are today's six times (Fajr,
 * sunrise, Dhuhr, Asr, Maghrib, Isha), [yesterday] the day before's.
 */
object AdhkarReset {
    private fun marks(chapter: Int): List<Int> = when (chapter) {
        0 -> listOf(PrayerCalculator.FAJR, PrayerCalculator.ASR)
        1 -> listOf(PrayerCalculator.FAJR, PrayerCalculator.DHUHR, PrayerCalculator.ASR, PrayerCalculator.MAGHRIB, PrayerCalculator.ISHA)
        else -> listOf(PrayerCalculator.FAJR)
    }

    /** The latest start of a new count at or before [now]. */
    fun since(chapter: Int, times: LongArray, yesterday: LongArray, now: Long): Long {
        val m = marks(chapter)
        return (m.map { times[it] } + m.map { yesterday[it] }).filter { it <= now }.maxOrNull() ?: yesterday[m.first()]
    }
}

/**
 * Adhkar from Hisn al-Muslim (assets/adhkar.json): one tab per occasion, and each dhikr counts
 * down its repetitions as it is tapped (or with the volume buttons). A main tab.
 */
class AdhkarFragment : Fragment(), KeyHandler, WidePage {
    private class Dhikr(val text: String, val repeat: Int, var left: Int)
    /** [source]: where the section's texts come from (Hisn al-Muslim unless it says otherwise). */
    /** [key]: the Arabic title, kept for the user's order of the sections. */
    private class Chapter(val key: String, val title: String, val items: List<Dhikr>, val source: String)

    private lateinit var chapters: List<Chapter>
    private lateinit var list: RecyclerView
    private lateinit var progress: TextView
    private lateinit var completion: TextView
    private var sectionButton: MaterialButton? = null
    /** On a tablet: the sections in a panel of their own beside the adhkar, the open one marked. */
    private var sectionPanel: LinearLayout? = null
    private val panelShown get() = WideScreen.isWide(requireContext()) && WideScreen.contentDp(requireContext()) >= PANEL_PAGE_DP
    override val pageDp get() = if (panelShown) PANEL_PAGE_DP else WideScreen.MAX_DP
    private var current = 0
    /** A view was made before by this instance (so [current] is the user's section). */
    private var viewMade = false
    /** The list's scroll, kept while a pushed screen covers this one. */
    private var listState: android.os.Parcelable? = null
    /** The section to come back to once it is there («أدعية من القرآن», added when the Quran is read). */
    private var awaited = -1
    /** «تراجع» for the adhkar counted by a jump: goes with this view, whose counts it puts back. */
    private var undoBar: com.google.android.material.snackbar.Snackbar? = null
    private var font: Typeface? = null
    private var dhikrTextSize: Int
        get() = options().getInt("text_size", 21).coerceIn(17, 33)
        set(value) = options().edit().putInt("text_size", value).apply()

    private fun getColor(id: Int) = requireContext().getColor(id)

    /** Read here, not with the view: a screen left under another one is saved again without ever having one. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) return
        awaited = savedInstanceState.getInt(KEY_SECTION, -1)
        listState = androidx.core.os.BundleCompat.getParcelable(savedInstanceState, KEY_PLACE, android.os.Parcelable::class.java)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val json = JSONObject(ctx.assets.open("adhkar.json").bufferedReader().readText())
        val arr = json.getJSONArray("chapters")
        chapters = (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            val items = c.getJSONArray("items")
            Chapter(c.getString("title"), t(c.getString("title")), (0 until items.length()).map { j ->
                val it = items.getJSONObject(j)
                Dhikr(it.getString("text"), it.getInt("repeat"), it.getInt("repeat"))
            }, c.optString("source").ifEmpty { t("حصن المسلم (hisnmuslim.com)") })
        }
        restoreCounts()
        val stillAwaited = awaited
        awaited = -1
        // The Quran's own supplications, from the mushaf text (read off the main thread when needed).
        if (QuranData.loaded) addQuranDuas() else {
            val app = ctx.applicationContext
            Thread {
                QuranData.load(app)
                activity?.runOnUiThread { if (view != null) addQuranDuas() }
            }.apply { isDaemon = true }.start()
        }
        font = runCatching { ResourcesCompat.getFont(ctx, R.font.amiri) }.getOrNull()
        quranFont = runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()

        val toolbar = MaterialToolbar(ctx).apply {
            title = t("الأذكار")
            // The title, its size and the frieze under it sit as on the other tabs (the user, 2026-12-02).
            setTitleTextAppearance(ctx, R.style.Text_ScreenTitle)
            // No room above the title (the user, 2026-12-03); with the fixed 54dp height below, its
            // row matches the other tabs' title rows and has room for the letters' tails.
            setPadding(paddingLeft, 0, paddingRight, paddingBottom)
            menu.add(t("المسبحة")).apply {
                setIcon(R.drawable.ic_nav_adhkar)
                androidx.core.view.MenuItemCompat.setIconTintList(this, android.content.res.ColorStateList.valueOf(getColor(R.color.on_surface)))
                setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener { (activity as? MainActivity)?.push(TasbihFragment()); true }
            }
        }
        backOnToolbar(toolbar)
        // A reminder opens its own section.
        val asked = chapters.indexOfFirst { it.key == openAt }
        // Back from a pushed screen (same instance) or recreated: the section the user had stays.
        val kept = if (stillAwaited >= 0) stillAwaited else if (viewMade) current else -1
        val keepSection = asked < 0 && kept in chapters.indices
        current = when {
            asked >= 0 -> asked
            keepSection -> kept
            else -> suggestedChapter()
        }
        awaited = if (asked < 0 && kept == chapters.size) kept else -1
        if (!keepSection && awaited < 0) listState = null
        viewMade = true
        openAt = null
        val sections = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply sectionButton@{
            sectionButton = this
            tag = SECTIONS_TAG
            text = chapters[current].title
            setTextAppearance(R.style.Text_LabelLarge)
            minHeight = dp(48)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            iconGravity = MaterialButton.ICON_GRAVITY_END
            setIconResource(R.drawable.ic_expand_more)
            setOnClickListener { anchor ->
                PopupMenu(ctx, anchor, Gravity.START).apply {
                    sectionOrder().forEach { index ->
                        val chapter = chapters[index]
                        menu.add(1, index + 1, Menu.NONE, chapter.title).apply {
                            isCheckable = true
                            isChecked = index == current
                            setOnMenuItemClickListener {
                                openSection(index)
                                true
                            }
                        }
                    }
                    menu.setGroupCheckable(1, true, true)
                    addAdhkarOptions(menu)
                    MenuCompat.setGroupDividerEnabled(menu, true)
                    show()
                }
            }
        }
        progress = TextView(ctx).apply {
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(getColor(R.color.on_primary_container))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = cutShape(getColor(R.color.primary_container), dp(8).toFloat())
        }
        // The section, the count and the text size in one row (the user, 2026-12-03).
        val sectionRow = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(8), 0)
            addView(sections, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            })
            fun sizeButton(label: String, delta: Int) =
                MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                    text = label
                    contentDescription = if (delta > 0) t("تكبير خط الأذكار") else t("تصغير خط الأذكار")
                    minWidth = dp(48)
                    minHeight = dp(48)
                    setOnClickListener {
                        dhikrTextSize = (dhikrTextSize + delta).coerceIn(17, 33)
                        list.adapter?.notifyDataSetChanged()
                    }
                }
            addView(sizeButton("A−", -2), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4)
            })
            addView(sizeButton("A+", 2))
        }
        // The line shown when the section is finished; hidden until then.
        completion = TextView(ctx).apply {
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(getColor(R.color.on_surface_variant))
            setPadding(dp(16), dp(4), dp(16), 0)
            visibility = View.GONE
        }
        val readingTools = completion
        list = RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            adapter = Adapter()
            clipToPadding = false
            setPadding(0, 0, 0, dp(24))
        }
        if (awaited < 0) {
            listState?.let { list.layoutManager?.onRestoreInstanceState(it) }
            listState = null
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(sectionRow)
            addView(readingTools)
        }
        val root = readingLayout(ctx, toolbar, header, if (panelShown) withPanel(list) else list)
        // The frieze 54dp from the top, as under the other tabs' titles.
        toolbar.layoutParams = toolbar.layoutParams.apply { height = dp(54) }
        // The frieze right under the title, in the header card.
        (root.findViewWithTag<View>(READING_STRIP)?.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = 0

        updateProgress()
        if (!options().getBoolean("count_hint_seen", false)) {
            options().edit().putBoolean("count_hint_seen", true).apply()
            (activity as? MainActivity)?.toast(t("اضغط على الذكر أو زر الصوت للعد"))
        }
        return root
    }

    /** Shows section [index] from its start, or [at] the place the list had. */
    private fun openSection(index: Int, at: android.os.Parcelable? = null) {
        awaited = -1
        listState = null
        current = index
        sectionButton?.text = chapters[index].title
        list.adapter?.notifyDataSetChanged()
        if (at == null) list.scrollToPosition(0) else list.layoutManager?.onRestoreInstanceState(at)
        updateProgress()
        fillPanel()
    }

    /** [reading] (the list) with the panel of sections on its start side. */
    private fun withPanel(reading: View): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val rows = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
        }
        sectionPanel = rows
        fillPanel()
        val panel = androidx.core.widget.NestedScrollView(ctx).apply {
            background = cutShape(getColor(R.color.surface), 12 * d, d, getColor(R.color.outline))
            clipToOutline = true
            addView(rows)
        }
        return LinearLayout(ctx).apply {
            layoutDirection = L.direction
            addView(panel, LinearLayout.LayoutParams((PANEL_DP * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                // Level with the first dhikr, whose card stands 6dp from the list's top.
                topMargin = (6 * d).toInt()
                bottomMargin = topMargin
                marginStart = (16 * d).toInt()
            })
            addView(reading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    private fun fillPanel() {
        val rows = sectionPanel ?: return
        val ctx = rows.context
        val d = resources.displayMetrics.density
        rows.removeAllViews()
        for (index in sectionOrder()) rows.addView(TextView(ctx).apply {
            val open = index == current
            text = chapters[index].title
            setTextAppearance(if (open) R.style.Text_TitleSmall else R.style.Text_BodyLarge)
            setTextColor(getColor(if (open) R.color.zellige else R.color.on_surface))
            gravity = Gravity.CENTER_VERTICAL
            minHeight = (48 * d).toInt()
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
            setBackgroundResource(R.drawable.row_ripple)
            isSelected = open
            isFocusable = true
            setOnClickListener { if (index != current) openSection(index) }
        })
    }

    /** The sections' indexes in the menu's order: the user's order, new sections after it in their place. */
    private fun sectionOrder(): List<Int> {
        val saved = options().getString(KEY_SECTION_ORDER, null)?.split('\n').orEmpty()
        val byKey = chapters.indices.associateBy { chapters[it].key }
        val ordered = saved.mapNotNull { byKey[it] }.distinct()
        return ordered + chapters.indices.filter { it !in ordered }
    }

    /** «ترتيب الأقسام»: the sections dragged into the order the menu shows them in. */
    private fun reorderSections() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val order = sectionOrder().toMutableList()
        lateinit var touch: ItemTouchHelper
        val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = order.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = L.direction
                    minimumHeight = dp(52)
                    setPadding(dp(20), 0, dp(12), 0)
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                }
                row.addView(TextView(ctx).apply {
                    setTextAppearance(R.style.Text_BodyLarge)
                    setTextColor(getColor(R.color.on_surface))
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(android.widget.ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_drag_handle)
                    imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.on_surface_variant))
                    contentDescription = t("اسحب لتغيير الترتيب")
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                }, LinearLayout.LayoutParams(dp(48), dp(48)))
                return object : RecyclerView.ViewHolder(row) {}
            }
            @android.annotation.SuppressLint("ClickableViewAccessibility")
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val row = holder.itemView as LinearLayout
                (row.getChildAt(0) as TextView).text = chapters[order[position]].title
                // The handle drags at once; a long press anywhere on the row drags too.
                row.getChildAt(1).setOnTouchListener { _, e ->
                    if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) touch.startDrag(holder)
                    false
                }
            }
        }
        touch = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
                val a = from.bindingAdapterPosition
                val b = to.bindingAdapterPosition
                if (a < 0 || b < 0) return false
                order.add(b, order.removeAt(a))
                adapter.notifyItemMoved(a, b)
                return true
            }
            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) = Unit
            override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, state: Int) {
                super.onSelectedChanged(vh, state)
                if (state == ItemTouchHelper.ACTION_STATE_DRAG) {
                    vh?.itemView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    vh?.itemView?.setBackgroundColor(getColor(R.color.primary_container))
                }
            }
            override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
                super.clearView(rv, vh)
                vh.itemView.background = null
            }
        })
        val rv = RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            this.adapter = adapter
            layoutDirection = L.direction
            setPadding(0, dp(4), 0, dp(4))
        }
        touch.attachToRecyclerView(rv)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(t("ترتيب الأقسام"))
            .setMessage(t("اسحب القسم من العلامة ليتغير مكانه في القائمة"))
            .setView(rv)
            .setPositiveButton(t("حفظ")) { _, _ ->
                options().edit().putString(KEY_SECTION_ORDER, order.joinToString("\n") { chapters[it].key }).apply()
                fillPanel()
            }
            .setNeutralButton(t("الترتيب الأصلي")) { _, _ -> options().edit().remove(KEY_SECTION_ORDER).apply(); fillPanel() }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun addAdhkarOptions(menu: Menu) {
        val optionsGroup = 2
        menu.add(optionsGroup, Menu.NONE, Menu.NONE, t("الإعدادات")).isEnabled = false
        menu.add(optionsGroup, Menu.NONE, Menu.NONE, t("ترتيب الأقسام"))
            .setOnMenuItemClickListener { reorderSections(); true }
        menu.add(optionsGroup, Menu.NONE, Menu.NONE, t("لون الآيات"))
            .setOnMenuItemClickListener { chooseVerseColor(); true }
        menu.add(optionsGroup, Menu.NONE, Menu.NONE, t("إعادة العد"))
            .setOnMenuItemClickListener { confirmReset(); true }
        menu.add(optionsGroup, Menu.NONE, Menu.NONE, t("تصفير العدّ تلقائياً")).apply {
            isCheckable = true
            isChecked = autoReset()
            setOnMenuItemClickListener {
                options().edit().putBoolean(KEY_AUTO_RESET, !autoReset()).apply()
                saveCounts()
                true
            }
        }
        menu.add(optionsGroup, Menu.NONE, Menu.NONE, t("الضغط على ذكر يُتمّ ما قبله")).apply {
            isCheckable = true
            isChecked = fillAbove()
            setOnMenuItemClickListener {
                val enabled = !fillAbove()
                options().edit().putBoolean(KEY_FILL_ABOVE, enabled).apply()
                (activity as? MainActivity)?.toast(
                    if (enabled) t("الضغط على ذكر يحسب كل ما فوقه كأنك قرأته") else t("كل ذكر يُعدّ وحده"),
                )
                true
            }
        }
    }

    private var quranFont: Typeface? = null

    /** The verses' colour: 0 the app's gold, 2 navy, 4 like the rest. The old green (1) and red (3) read as gold. */
    private fun verseColorChoice() = options().getInt(KEY_VERSE_COLOR, 0).takeIf { it in VERSE_COLORS } ?: 0

    private fun verseColor(): Int? = when (verseColorChoice()) {
        0 -> getColor(R.color.primary)
        2 -> getColor(R.color.verse_navy)
        else -> null
    }

    /**
     * The Quran inside a dhikr (between ﴿ and ﴾, in the mushaf's own spelling with its pause
     * marks) in the mushaf's font and the chosen colour, so it stands apart from the supplication.
     */
    private fun withVerses(text: String): CharSequence {
        if (!text.contains('﴿')) return text
        // The verses are drawn in the Hafs font, so in its marks (one mark for another: the places stay).
        val verses = Regex("﴿[^﴾]*﴾").findAll(text).toList()
        val shown = if (quranFont == null) text else StringBuilder(text).also { b ->
            for (m in verses) b.replace(m.range.first, m.range.last + 1, HafsText.convert(m.value))
        }.toString()
        val sb = android.text.SpannableString(shown)
        val color = verseColor()
        verses.forEach { m ->
            val s = m.range.first
            val e = m.range.last + 1
            quranFont?.let { sb.setSpan(FontSpan(it), s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            if (color != null) sb.setSpan(android.text.style.ForegroundColorSpan(color), s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    private class FontSpan(val tf: Typeface) : android.text.style.MetricAffectingSpan() {
        override fun updateDrawState(tp: android.text.TextPaint) { tp.typeface = tf }
        override fun updateMeasureState(tp: android.text.TextPaint) { tp.typeface = tf }
    }

    private fun chooseVerseColor() {
        val labels = arrayOf(t("ذهبي"), t("كحلي"), t("بدون تمييز (الخط فقط)"))
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(t("لون الآيات في الأذكار"))
            .setSingleChoiceItems(labels, VERSE_COLORS.indexOf(verseColorChoice())) { d, i ->
                options().edit().putInt(KEY_VERSE_COLOR, VERSE_COLORS[i]).apply()
                list.adapter?.notifyDataSetChanged()
                d.dismiss()
            }
            .show()
    }

    /** Opens on what suits the moment: after-prayer adhkar right after an adhan, sleep at night. */
    private fun suggestedChapter(): Int {
        val now = System.currentTimeMillis()
        val times = PrayerRepo.timesFor(requireContext(), PrayerRepo.today(requireContext()))
        val justPrayed = times.indices.any { it != PrayerCalculator.SUNRISE && now - times[it] in 0..(45 * 60_000L) }
        if (justPrayed) return 1
        val hour = LocalTime.now(AppPrefs.location(requireContext()).zoneId).hour
        return if (hour >= 22 || hour < 3) 2 else 0
    }

    private fun updateProgress() {
        val items = chapters[current].items
        val done = items.count { it.left == 0 }
        progress.text = t("{0} من {1}", done, items.size)
        completion.text = if (done == items.size) t("أتممت {0}، تقبّل الله منك", chapters[current].title) else ""
        completion.visibility = if (completion.text.isEmpty()) View.GONE else View.VISIBLE
    }

    /** The first dhikr not finished yet: what the volume buttons count. */
    private fun currentIndex() = chapters[current].items.indexOfFirst { it.left > 0 }

    /** Tapping a dhikr further down also completes every unfinished one above it (on by default). */
    private fun fillAbove() = options().getBoolean(KEY_FILL_ABOVE, true)

    /** Kept apart from the counts, which are cleared every new day. */
    private fun options() = requireContext().getSharedPreferences("adhkar_options", android.content.Context.MODE_PRIVATE)

    /**
     * Jumped ahead: the unfinished adhkar above [pos] count as read, with an undo in case the tap
     * was only meant for this one.
     */
    private fun completeAbove(pos: Int) {
        val items = chapters[current].items
        val skipped = (0 until pos).filter { items[it].left > 0 }
        if (skipped.isEmpty()) return
        val saved = skipped.associateWith { items[it].left }
        skipped.forEach { items[it].left = 0 }
        saveCounts()
        list.adapter?.notifyItemRangeChanged(0, pos)
        updateProgress()
        val chapter = current
        val counted = when (skipped.size) {
            1 -> t("تم احتساب ذكر قبله")
            2 -> t("تم احتساب ذكرين قبله")
            else -> t("تم احتساب {0} {1} قبله", skipped.size, if (countsFew(skipped.size)) t("أذكار") else t("ذكراً"))
        }
        // On the page itself: the list's own layout runs past the bottom of the screen ([readingLayout]).
        undoBar = (activity as? MainActivity)?.showBar(counted, t("تراجع"), 5000) {
            if (view == null) return@showBar
            saved.forEach { (i, left) -> items[i].left = left }
            saveCounts()
            if (chapter != current) return@showBar
            list.adapter?.notifyItemRangeChanged(0, pos)
            updateProgress()
        }
    }

    /** One repetition of dhikr [pos] (a tap on it, or a volume button for the current one). */
    private fun count(pos: Int, tapped: Boolean = false) {
        resetDue()
        val items = chapters[current].items
        val item = items.getOrNull(pos) ?: return
        if (item.left == 0) return
        if (tapped && fillAbove()) completeAbove(pos)
        val before = currentIndex()
        item.left--
        saveCounts()
        list.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        list.adapter?.notifyItemChanged(pos)
        val after = currentIndex()
        if (before != after) {
            if (before >= 0) list.adapter?.notifyItemChanged(before)
            if (after >= 0) list.adapter?.notifyItemChanged(after)
        }
        updateProgress()
        val lm = list.layoutManager as LinearLayoutManager
        val d = resources.displayMetrics.density
        when {
            // Finished this one: bring the next to the top.
            item.left == 0 && after >= 0 -> lm.scrollToPositionWithOffset(after, (8 * d).toInt())
            // Counting with the volume buttons while it's off screen: show it.
            pos < lm.findFirstVisibleItemPosition() || pos > lm.findLastVisibleItemPosition() ->
                lm.scrollToPositionWithOffset(pos, (8 * d).toInt())
        }
    }

    /** Volume up or down counts the current dhikr, so it can be followed without looking. */
    override fun onKey(keyCode: Int): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) {
            resetDue()
            val i = currentIndex()
            if (i >= 0) count(i)
            return true
        }
        return false
    }

    /** On a keyboard, Space or Enter counts it too. */
    override fun onKeyboardKey(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (!event.hasNoModifiers() || keyCode !in COUNT_KEYS) return false
        // A held key counts once, not with every repeat.
        if (event.repeatCount > 0) return true
        resetDue()
        val i = currentIndex()
        if (i >= 0) count(i)
        return true
    }

    override fun keyboardShortcuts() = countShortcuts(t("الأذكار"))

    // ---- counts kept through the day (rotation, leaving the screen, closing the app) ----

    private fun prefs() = requireContext().getSharedPreferences("adhkar", android.content.Context.MODE_PRIVATE)

    /** Counts start over by themselves (on by default); off, they stay until «إعادة العد». */
    private fun autoReset() = options().getBoolean(KEY_AUTO_RESET, true)

    /** When each section's current count began (see [AdhkarReset]). */
    private fun sinceOf(c: Int, now: Long = System.currentTimeMillis()): Long {
        val ctx = requireContext()
        val today = PrayerRepo.today(ctx)
        return AdhkarReset.since(c, PrayerRepo.timesFor(ctx, today), PrayerRepo.timesFor(ctx, today.minusDays(1)), now)
    }

    /** «أدعية من القرآن» after the sections from the file, so their saved counts keep their places. */
    private fun addQuranDuas() {
        if (chapters.any { it.title == t(DUAS_TITLE) }) return
        val items = QuranDuas.ALL.map { Dhikr(QuranDuas.text(it), 1, 1) }
        chapters = chapters + Chapter(DUAS_TITLE, t(DUAS_TITLE), items, t("المصحف الشريف"))
        restoreCounts(only = chapters.lastIndex)
        if (awaited == chapters.lastIndex) openSection(awaited, listState) else fillPanel()
    }

    /** The counts come back, except a section whose time to start over has come. */
    private fun restoreCounts(only: Int? = null) {
        val p = prefs()
        val today = PrayerRepo.today(requireContext()).toString()
        chapters.forEachIndexed { c, ch ->
            if (only != null && c != only) return@forEachIndexed
            val saved = p.getString("c$c", null)?.split(',')?.mapNotNull { it.toIntOrNull() } ?: return@forEachIndexed
            if (saved.size != ch.items.size) return@forEachIndexed  // the list changed in an update
            // Saved by an older version: only the day was kept.
            val stamp = p.getLong("t$c", if (p.getString("day", null) == today) sinceOf(c) else 0L)
            if (autoReset() && stamp < sinceOf(c)) return@forEachIndexed
            ch.items.forEachIndexed { i, d -> d.left = saved[i].coerceIn(0, d.repeat) }
        }
    }

    private fun saveCounts() {
        val now = System.currentTimeMillis()
        val e = prefs().edit().putString("day", PrayerRepo.today(requireContext()).toString())
        chapters.forEachIndexed { c, ch ->
            e.putString("c$c", ch.items.joinToString(",") { it.left.toString() })
            // The moment itself, not the period's start: that one moves with the city, the method and
            // the user's minutes, and the counts would then look older than their own period.
            e.putLong("t$c", now)
        }
        e.apply()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SECTION, if (awaited >= 0) awaited else current)
        val place = if (view == null || awaited >= 0) listState else list.layoutManager?.onSaveInstanceState()
        outState.putParcelable(KEY_PLACE, place)
    }

    override fun onDestroyView() {
        if (::list.isInitialized && awaited < 0) listState = list.layoutManager?.onSaveInstanceState()
        undoBar?.dismiss()
        undoBar = null
        sectionPanel = null
        super.onDestroyView()
    }

    /** Open across a prayer: the section whose time came starts over on its own. */
    override fun onResume() {
        super.onResume()
        resetDue()
    }

    /**
     * Sections whose time to start over came since they were last saved start over now — before
     * a count is saved too, so stale counts of other sections are not stamped as current.
     */
    private fun resetDue() {
        if (!autoReset() || !::chapters.isInitialized || !::list.isInitialized) return
        val p = prefs()
        var changed = false
        chapters.forEachIndexed { c, ch ->
            if (p.getLong("t$c", Long.MAX_VALUE) < sinceOf(c) && ch.items.any { it.left < it.repeat }) {
                ch.items.forEach { it.left = it.repeat }
                changed = true
            }
        }
        if (changed) {
            saveCounts()
            list.adapter?.notifyDataSetChanged()
            updateProgress()
        }
    }

    /** Starting over clears the whole section's progress: asked first, nothing done in passing. */
    private fun confirmReset() {
        val chapter = chapters[current]
        if (chapter.items.none { it.left < it.repeat }) return  // nothing counted yet
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(t("إعادة العد؟"))
            .setMessage(t("يرجع عدّ كل أذكار «{0}» من البداية.", chapter.title))
            .setPositiveButton(t("إعادة")) { _, _ -> reset() }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun reset() {
        // Open across a prayer: other sections whose time came start over first, so saving here
        // doesn't stamp their old counts as current.
        resetDue()
        chapters[current].items.forEach { it.left = it.repeat }
        saveCounts()
        list.adapter?.notifyDataSetChanged()
        updateProgress()
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val d = resources.displayMetrics.density
        private fun dp(v: Int) = (v * d).toInt()

        override fun getItemCount() = chapters[current].items.size + 1  // + the source line

        override fun getItemViewType(position: Int) = if (position < chapters[current].items.size) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
            val view: View = if (type == 1) {
                TextView(parent.context).apply {
                    gravity = Gravity.CENTER
                    textSize = 12f
                    setTextColor(getColor(R.color.on_surface_variant))
                    setPadding(0, dp(12), 0, 0)
                }
            } else {
                val text = TextView(parent.context).apply {
                    id = android.R.id.text1
                    setTag(R.id.tag_font_scaled, true)  // its size is the reader's own (A+/A−)
                    textSize = dhikrTextSize.toFloat()
                    setLineSpacing(0f, 1.5f)
                    setTextColor(getColor(R.color.on_surface))
                    typeface = font
                }
                val count = TextView(parent.context).apply {
                    id = android.R.id.text2
                    gravity = Gravity.CENTER
                    textSize = 16f
                    fontFeatureSettings = "tnum"  // the count changes in place without shifting
                    setTypeface(typeface, Typeface.BOLD)
                }
                // What the number means: how many times this one is said (or how many are left).
                val countLabel = TextView(parent.context).apply {
                    id = android.R.id.summary
                    textSize = 14f
                    setTextColor(getColor(R.color.on_surface_variant))
                    setPadding(dp(12), 0, dp(12), 0)
                }
                LinearLayout(parent.context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    addView(text)
                    addView(LinearLayout(parent.context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(12), 0, 0)
                        addView(count, LinearLayout.LayoutParams(dp(64), dp(40)))
                        addView(countLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        addView(com.google.android.material.button.MaterialButton(parent.context, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                            id = android.R.id.button3
                            setIconResource(R.drawable.ic_share)
                            contentDescription = t("مشاركة")
                        })
                        // Saves it to «محفوظاتي» (its own tap, apart from counting).
                        addView(com.google.android.material.button.MaterialButton(parent.context, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                            id = android.R.id.button1
                        })
                    })
                }
            }
            view.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (type == 0) setMargins(dp(14), dp(6), dp(14), dp(6))
            }
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (getItemViewType(position) == 1) {
                (holder.itemView as TextView).text = t("المصدر: {0}", chapters[current].source)
                return
            }
            val item = chapters[current].items[position]
            val card = holder.itemView
            val done = item.left == 0
            // The gold outline marks the one the volume buttons count, as thin as the other cards' own.
            card.background = cutShape(
                getColor(if (done) R.color.primary_container else R.color.surface), 12 * d,
                d, getColor(if (position == currentIndex()) R.color.primary else R.color.outline),
            )
            card.alpha = if (done) 0.6f else 1f
            card.findViewById<TextView>(android.R.id.text1).text = withVerses(item.text)
            card.findViewById<TextView>(android.R.id.text1).textSize = dhikrTextSize.toFloat()
            card.findViewById<TextView>(android.R.id.summary).apply {
                text = when {
                    done -> ""
                    item.left < item.repeat -> t("متبقي من المرات")
                    item.repeat == 1 -> t("مرة واحدة")
                    else -> t("مرات التكرار")
                }
                visibility = if (done) View.GONE else View.VISIBLE
            }
            card.findViewById<TextView>(android.R.id.text2).apply {
                text = if (done) t("تم") else L.digits("${item.left}")
                setTextColor(getColor(if (done) R.color.primary else R.color.on_primary))
                background = cutShape(getColor(if (done) R.color.surface else R.color.primary), 8 * d)
            }
            card.setOnClickListener {
                @Suppress("DEPRECATION") val pos = holder.adapterPosition
                if (pos >= 0) count(pos, tapped = true)
            }
            card.findViewById<com.google.android.material.button.MaterialButton>(android.R.id.button3).setOnClickListener {
                Share.text(card.context, item.text + "\n" + t("من {0}", chapters[current].title))
            }
            card.findViewById<com.google.android.material.button.MaterialButton>(android.R.id.button1).apply {
                val ctx = card.context
                val key = Saved.dhikrKey(item.text)
                val saved = Saved.has(ctx, key)
                setIconResource(if (saved) R.drawable.ic_star else R.drawable.ic_star_border)
                contentDescription = if (saved) t("إزالة من محفوظاتي") else t("حفظ في محفوظاتي")
                setOnClickListener {
                    val now = Saved.toggle(ctx, key, item.text, t("من {0}", chapters[current].title))
                    (activity as? MainActivity)?.toast(if (now) t("حُفظ في محفوظاتي") else t("أُزيل من محفوظاتي"))
                    @Suppress("DEPRECATION") val pos = holder.adapterPosition
                    if (pos >= 0) notifyItemChanged(pos)
                }
            }
        }
    }

    /** A reminder tapped while this screen is already open: its section ([title], a [Chapter.key]). */
    fun showChapter(title: String) {
        if (view == null) return
        val index = chapters.indexOfFirst { it.key == title }
        if (index >= 0) openSection(index)
    }

    companion object {
        const val WAKE_TITLE = "أذكار الاستيقاظ"
        const val DAY_TITLE = "أذكار الصباح والمساء"
        /** The sections' button, for the tour. */
        const val SECTIONS_TAG = "sections"
        const val DUAS_TITLE = "أدعية من القرآن"
        /** A tablet's page: the panel of sections, and the adhkar at their usual width beside it. */
        private const val PANEL_DP = 280
        private const val PANEL_PAGE_DP = 900
        /** The section a reminder opens (its title in assets/adhkar.json), set by [MainActivity] before opening this screen. */
        var openAt: String? = null
    }
}
