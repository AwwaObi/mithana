package com.adhan.widget

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnNextLayout
import androidx.core.view.drawToBitmap
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.tabs.TabLayout
import com.google.common.util.concurrent.ListenableFuture
import kotlin.concurrent.thread

/**
 * The whole Quran offline, with the printed page breaks in continuous scroll and pages sized
 * to the reading area in sideways mode. Surahs are tabs along the top, with a search box, and
 * a button returns to where reading stopped. Tapping an ayah selects it: listen to it, read its
 * tafsir, bookmark or copy it. Recitation plays in the background (see [QuranPlaybackService]).
 */
class QuranFragment : QuranThemedFragment(), KeyHandler {
    companion object {
        /** Opens at this sura (0-based) instead of the last reading place. */
        const val ARG_SURA = "sura"
        /** The panel's size (a new key: the sizes kept before start again at the original). */
        private const val PANEL_KEY = "quran_panel_scale"
        private const val PANEL_MIN = 0.6f
        private const val PANEL_MAX = 1f
        /** Opens at today's khatma reading (from the widget). */
        const val ARG_WIRD = "wird"
        /** Opens today's memorised review (from its reminder). */
        const val ARG_HIFZ = "hifz"
        /** Opens the reading options at the khatma plan (from the khatma widget's settings). */
        const val ARG_PLAN = "plan"
        /** The wird-done notice: fully shown, then fading out. */
        private const val NOTICE_SOLID_MS = 5000L
        private const val NOTICE_FADE_MS = 5000L
    }

    private sealed class Item {
        class Header(val sura: Int) : Item()
        class Text(val from: Int, val to: Int, val startChar: Int = 0, val endChar: Int? = null) : Item()
        class PageEnd(val page: Int) : Item()
        object Credit : Item()
    }

    private lateinit var list: RecyclerView
    private lateinit var pager: RecyclerView
    private lateinit var scrubber: PageScrubber

    /** The page bar along the left edge (on unless turned off in the reading settings). */
    /** Two fingers pinch the Quran's text bigger or smaller (off in the reading options). */
    private var pinchOn: Boolean
        get() = prefs.getBoolean("pinch", true)
        set(v) = prefs.edit().putBoolean("pinch", v).apply()

    /** While a reciter plays, the reader goes to the ayah being recited (on unless turned off in the reading options). */
    private var followRecitation: Boolean
        get() = prefs.getBoolean("follow_recitation", true)
        set(v) = prefs.edit().putBoolean("follow_recitation", v).apply()

    /** When the user last moved the reader by hand: following waits a moment after it. */
    private var userMovedAt = 0L

    private var scrubberOn: Boolean
        get() = prefs.getBoolean("scrubber", true)
        set(v) = prefs.edit().putBoolean("scrubber", v).apply()
    private lateinit var tabs: TabLayout
    private lateinit var lblPos: TextView
    private var quickFontSizeLabels: List<TextView> = emptyList()
    private lateinit var progress: ProgressBar
    private val manager by lazy { LinearLayoutManager(requireContext()) }
    private val pageManager by lazy { LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false) }
    private val pageSnap = PagerSnapHelper()

    /**
     * At rest a page lies square in its place. A relayout (new margins, sizes, a restored place)
     * can leave the pager part-way between two pages, which the book turn would show as a leaf
     * stuck half-turned.
     */
    private fun squarePage() {
        if (!pageMode || pager.scrollState != RecyclerView.SCROLL_STATE_IDLE) return
        val snap = pageSnap.findSnapView(pageManager) ?: return
        val (dx, _) = pageSnap.calculateDistanceToFinalSnap(pageManager, snap)?.let { it[0] to it[1] } ?: return
        if (dx != 0) pager.scrollBy(dx, 0)
    }
    private var items: List<Item> = emptyList()
    private var headerPos = IntArray(114)
    private var itemOfAyah = IntArray(6236)
    private data class ReaderLayout(
        val width: Int, val height: Int, val size: Float, val marker: String, val tajweed: Boolean, val spacing: Float,
    )
    private var readerPages: List<QuranReaderPage> = emptyList()
    private var readerLayout: ReaderLayout? = null
    private val recentLayouts = LinkedHashMap<ReaderLayout, List<QuranReaderPage>>()
    /** A King Fahd layout's fitter: each page's size is found the first time the page shows. */
    private class PageFitter(
        val algorithm: QuranPagination, val usual: Float, val style: AyahMarks, val colours: Boolean, val sizes: FloatArray,
        val base: Float = MADANI_BASE, val min: Float = MADANI_MIN, val maxGrowth: Float = 1.6f,
    )
    private val readerFitters = HashMap<ReaderLayout, PageFitter>()

    /**
     * The text size of page [p] in the layout on screen: fitted to fill it, with the King Fahd pages
     * freely, with pages split by size from one step below the chosen size to a little above it.
     */
    private fun pageTextSize(p: Int): Float {
        val l = readerLayout ?: return textSize
        val f = readerFitters[l] ?: return l.size.takeIf { it > 0 } ?: textSize
        val page = readerPages.getOrNull(p) ?: return f.base
        if (!page.whole) return f.base
        if (f.sizes[p].isNaN()) {
            val scale = f.algorithm.pageScale(page, f.usual, { readerParagraph(it, f.style, f.colours) }, QuranData::suraOf, f.min / f.base, f.maxGrowth, even = spread)
            f.sizes[p] = (f.base * scale).coerceIn(f.min, 44f)
        }
        return f.sizes[p]
    }
    private var headerMeasurement: Triple<Int, Float, IntArray>? = null
    private var requestedLayout: ReaderLayout? = null
    private var readerJob: Thread? = null
    private var readerRequest = 0
    private var pendingReaderPoint: QuranReadingPoint? = null
    /** The same for the continuous scroll: the line to come back to. */
    private var pendingScroll: ScrollPoint? = null

    /**
     * A line of the continuous scroll, whatever the text's size, spacing or width: the character
     * [char] of item [pos], and how far its line's top is from the screen's ([char] -1: the item's own top).
     */
    private class ScrollPoint(val pos: Int, val char: Int, val top: Int)
    private var readerFocus: QuranReadingPoint? = null

    /** The pager was sent to [readerFocus]'s page and hasn't laid it out yet: its position is still an old one. */
    private var focusMoving = false
    private var quranFont: Typeface? = null
    private var pendingSimilarJump = -1
    private var syncingTabs = false
    private var marks: AyahMarks? = null

    private val prefs get() = requireContext().getSharedPreferences("quran", Context.MODE_PRIVATE)
    private var textSize: Float
        get() = prefs.getFloat("size", 24f)
        set(v) = prefs.edit().putFloat("size", v).apply()

    /**
     * Continuous scroll (default) or one page at a time. On a wide screen it is a choice of its
     * own, pages by default: the open mushaf of two framed pages (the user, 2026-11-25).
     */
    private var pageMode: Boolean
        get() = if (wideReader) prefs.getBoolean("pagesWide", true) else prefs.getBoolean("pages", false)
        set(v) = prefs.edit().putBoolean(if (wideReader) "pagesWide" else "pages", v).apply()

    private val wideReader get() = context?.let(WideScreen::isWide) == true

    /** Around the open mushaf: its margin from the screen's sides, and each page's frame padding. */
    private val spreadMargin get() = 0
    /** The open mushaf's one frame round both pages: its inset to the pages. */
    private val spreadInset get() = 0
    private val framePad get() = (14 * d).toInt()

    /**
     * Page turning in page mode: right-to-left (the next page comes from the left, as in a
     * printed mushaf) or left-to-right. Only navigation follows it, never the text.
     */
    private var madaniPages: Boolean
        get() = prefs.getBoolean("madaniPages", false)
        set(v) = prefs.edit().putBoolean("madaniPages", v).apply()

    /** Pages as in the King Fahd Complex's mushaf, at a size fitted to them (not adjustable). */
    private val fixedSize get() = pageMode && madaniPages

    /**
     * Two pages side by side on a wide screen (an open fold, a phone turned sideways), as in a
     * printed mushaf: the odd page on the right, the even one on the left, turned together. The
     * pager then holds one spread per item; [posOf] and [pageAt] go between pages and items.
     */
    private val spread get() = pageMode && context?.let(WideScreen::isWide) == true
    private fun posOf(page: Int) = if (spread) page / 2 else page
    private fun pageAt(pos: Int) = if (spread) pos * 2 else pos
    /** Between the two pages: only the spine's line (the user's sketch). */
    private val spreadGap get() = d.toInt().coerceAtLeast(1)
    /** On a wide screen, the scrolling text is one column of limited width in the middle. */
    private val wideSide get() = context?.let {
        WideScreen.sidePadding(it, rail = WideScreen.railShown && activity?.findViewById<View>(R.id.mainNav)?.visibility == View.VISIBLE &&
            activity?.findViewById<View>(R.id.navHolder)?.visibility != View.GONE)
    } ?: 0
    /** The reader's chosen line spacing: 0 close, 1 regular (as it always was), 2 wide. */
    private var lineGap: Int
        get() = prefs.getInt("lineGap", 1)
        set(v) = prefs.edit().putInt("lineGap", v).apply()
    // The King Fahd pages keep their own spacing: a printed page has to fit whole.
    private val readerLineSpacing get() = if (fixedSize) MADANI_LINE_SPACING else QURAN_PAGE_LINE_SPACING * LINE_GAP_SCALE[lineGap.coerceIn(0, 2)]
    private val scrollLineSpacing get() = QURAN_SCROLL_LINE_SPACING * LINE_GAP_SCALE[lineGap.coerceIn(0, 2)]

    /**
     * Takes a new line spacing: the views made with the old one are dropped (rows and pages are
     * recycled) and the page boundaries worked out again, staying on [keep].
     */
    private fun applyLineGap(keep: QuranReadingPoint, line: ScrollPoint?) {
        for (rv in listOf(list, pager)) {
            val adapter = rv.adapter
            rv.adapter = null
            rv.recycledViewPool.clear()
            rv.adapter = adapter
        }
        recentLayouts.clear()
        readerFitters.clear()
        readerLayout = null
        pendingScroll = line
        applyMode(keep)
    }

    private var pagesRtl: Boolean
        get() = prefs.getBoolean("pagesRtl", true)
        set(v) = prefs.edit().putBoolean("pagesRtl", v).apply()

    /** The colour-coded tajweed mushaf. */
    private var tajweed: Boolean
        get() = prefs.getBoolean("tajweed", false)
        set(v) = prefs.edit().putBoolean("tajweed", v).apply()

    /** In full screen with tajweed colours, what each colour means shows under the mushaf. */
    private var tajweedGuide: Boolean
        get() = prefs.getBoolean("tajweedGuide", true)
        set(v) = prefs.edit().putBoolean("tajweedGuide", v).apply()

    private var guideBar: View? = null

    /** Memorising: every ayah hidden, a tap shows one more word of it, a long press all of it. */
    private var memorize: Boolean
        get() = prefs.getBoolean("memorize", false)
        set(v) = prefs.edit().putBoolean("memorize", v).apply()

    /** Words shown so far of each ayah, while memorising (forgotten when it is turned off). */
    private val revealed = HashMap<Int, Int>()

    /** Today's khatma share, above the mushaf; tapping it goes where today's reading goes on. */
    private var wirdBar: TextView? = null

    /** While memorising, says so above the mushaf; tapping it turns memorising off. */
    private var memoBar: TextView? = null

    /** A warm paper page instead of the app's colours: light by day, dark in night mode. */
    private var paper: Boolean
        get() = prefs.getBoolean("fullscreen", false) || prefs.getBoolean("paper", false)
        set(v) = prefs.edit().putBoolean("paper", v).apply()

    private val night get() = if (prefs.getBoolean("fullscreen", false)) prefs.getBoolean("fullscreen_dark", false) else requireContext().isDarkAppearance()

    private val pageColor get() = if (night) 0xFF242822.toInt() else 0xFFF2EADB.toInt()
    private val paperAccent get() = if (night) requireContext().getColor(R.color.quran_gold) else 0xFF765C3D.toInt()
    private val ink get() = when {
        !paper -> requireContext().getColor(R.color.on_surface)
        night -> 0xFFE0DACC.toInt()
        else -> 0xFF302B24.toInt()
    }
    private val inkDim get() = when {
        !paper -> requireContext().getColor(R.color.on_surface_variant)
        night -> 0xFFB0AB9C.toInt()
        else -> 0xFF665A4A.toInt()
    }

    private fun applyPaper() {
        val reader = view ?: return
        val ctx = reader.context
        val paperEnabled = paper
        val bg = if (paperEnabled) pageColor else ctx.getColor(R.color.bg)
        reader.setBackgroundColor(bg)
        // The page goes on round the side rail's panel.
        if (activity?.findViewById<View>(R.id.navScroll) != null) activity?.findViewById<View>(R.id.root)?.setBackgroundColor(bg)
        reader.findViewById<View>(R.id.readingAppBar).setBackgroundColor(bg)
        val accent = if (paperEnabled) paperAccent else ctx.getColor(R.color.primary)
        val divider = if (paperEnabled) ColorUtils.setAlphaComponent(accent, 64) else ctx.getColor(R.color.outline)
        reader.findViewById<View>(R.id.readingDivider).setBackgroundColor(divider)
        scrubber.setColors(accent, ink)
        rebindAll()
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        // Here, not with the view: under another screen there is no view, and the place must be saved again.
        saved?.let {
            val ayah = it.getInt("readerAyah", -1)
            if (ayah >= 0) pendingReaderPoint = QuranReadingPoint(ayah, it.getInt("readerCharacter"))
            val pos = it.getInt("scrollPos", -1)
            if (pos >= 0) pendingScroll = ScrollPoint(pos, it.getInt("scrollChar", -1), it.getInt("scrollTop"))
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_quran, container, false)

    override fun onViewCreated(view: View, saved: Bundle?) {
        list = view.findViewById(R.id.list)
        pager = view.findViewById(R.id.pager)
        scrubber = view.findViewById(R.id.scrubber)
        attachPinch(list)
        attachPinch(pager)
        scrubber.setPageCount(0)
        scrubber.tucked = prefs.getBoolean("scrubberTucked", false)
        scrubber.onTuck = {
            prefs.edit().putBoolean("scrubberTucked", it).apply()
            refitScrollText()
        }
        scrubber.label = { p ->
            val ayah = if (pageMode) readerPages.getOrNull(p)?.start?.ayah ?: 0 else QuranData.pages[p]
            t("صفحة {0} · {1}", QuranData.arabicDigits(p + 1), QuranData.suras[QuranData.suraOf(ayah)].name)
        }
        scrubber.onPage = { p ->
            if (pageMode) readerPages.getOrNull(p)?.let { goToReaderPoint(it.start) }
            else if (items.isNotEmpty()) goToAyah(QuranData.pages[p], flash = false)
            userMovedAt = System.currentTimeMillis()
        }
        // Once the last jump is laid out: the page the bar is let go on is the one being read.
        scrubber.onRelease = { scrubber.post { if (view != null) syncPosition() } }
        tabs = view.findViewById(R.id.tabs)
        lblPos = view.findViewById(R.id.lblPos)
        progress = view.findViewById(R.id.progress)
        list.layoutManager = manager
        if (WideScreen.isWide(view.context)) joinTopRows(view)
        pager.layoutManager = pageManager
        pager.itemAnimator = null
        pageSnap.attachToRecyclerView(pager)
        pager.addOnItemTouchListener(curlTouch())
        // Tabletop: the reading area grown or shrunk (full screen, the header) is measured against
        // the hinge again, so the text still ends at it.
        (list.parent as View).addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (tabletopHinge != null && (top != oldTop || bottom != oldBottom)) view?.post { applyTabletop() }
        }
        pager.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            // Entering or leaving full screen moves the bottom edge.
            if (pageMode) pager.post { if (view != null) placeScrubber() }
            updateReaderPages()
        }
        if (arguments?.getBoolean(MainActivity.ARG_SUB) == true) {
            view.findViewById<MaterialButton>(R.id.btnBack).apply {
                visibility = View.VISIBLE
                setOnClickListener { parentFragmentManager.popBackStack() }
            }
        }
        // The text is still being read for a moment after the screen opens: these need it.
        view.findViewById<MaterialButton>(R.id.btnSuras).setOnClickListener { if (QuranData.loaded) chooseSura() }
        view.findViewById<MaterialButton>(R.id.btnSimilarPage).apply {
            text = t("المتشابهات اللفظية")
        }.setOnClickListener {
            (activity as? MainActivity)?.push(QuranSimilarFragment())
        }
        parentFragmentManager.setFragmentResultListener(QuranSimilarFragment.RESULT_JUMP, viewLifecycleOwner) { _, result ->
            pendingSimilarJump = result.getInt(QuranSimilarFragment.KEY_TARGET, -1)
            if (pendingSimilarJump >= 0 && list.adapter != null && pager.adapter != null) {
                goToAyah(pendingSimilarJump, flash = false)
                pendingSimilarJump = -1
            }
        }
        view.findViewById<MaterialButton>(R.id.btnJuz).setOnClickListener { if (QuranData.loaded) chooseJuz() }
        view.findViewById<MaterialButton>(R.id.btnGoto).setOnClickListener { if (QuranData.loaded) askAyah() }
        view.findViewById<MaterialButton>(R.id.btnReading).setOnClickListener { if (QuranData.loaded) readingSettings() }
        view.findViewById<MaterialButton>(R.id.btnFullscreen).setOnClickListener { setFullscreen(true) }
        view.findViewById<MaterialButton>(R.id.btnExitFullscreen).setOnClickListener { setFullscreen(false) }
        view.findViewById<MaterialButton>(R.id.btnFullscreenColor).setOnClickListener {
            prefs.edit().putBoolean("fullscreen_dark", !night).apply()
            updateFullscreenColor()
            applyPaper()
        }
        guideBar = tajweedStrip(requireContext(), resources.displayMetrics.density).also { bar ->
            bar.visibility = View.GONE
            view.findViewById<LinearLayout>(R.id.quranBody).addView(bar)
        }
        wirdBar = TextView(requireContext()).apply {
            val dd = resources.displayMetrics.density
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(context.getColor(R.color.on_primary_container))
            setBackgroundColor(context.getColor(R.color.primary_container))
            gravity = Gravity.CENTER
            setPadding((16 * dd).toInt(), (8 * dd).toInt(), (16 * dd).toInt(), (8 * dd).toInt())
            visibility = View.GONE
            setOnClickListener {
                // While counting, the bar offers to stop it; otherwise it starts the wird.
                if (Khatma.counting) confirmStopCounting() else openWird()
            }
            view.findViewById<LinearLayout>(R.id.readingHeader).addView(this)
        }
        memoBar = TextView(requireContext()).apply {
            val dd = resources.displayMetrics.density
            text = t("وضع الحفظ: لمسة تكشف كلمة، وضغطة مطوّلة تكشف الآية وتفتح أدواتها · اضغط هنا لإيقافه")
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(context.getColor(R.color.on_surface))
            setBackgroundColor(context.getColor(R.color.surface))
            gravity = Gravity.CENTER
            setPadding((16 * dd).toInt(), (8 * dd).toInt(), (16 * dd).toInt(), (8 * dd).toInt())
            visibility = View.GONE
            setOnClickListener {
                memorize = false
                revealed.clear()
                rebindAll()
                updateWird()
            }
            view.findViewById<LinearLayout>(R.id.readingHeader).addView(this)
        }
        val header = view.findViewById<View>(R.id.quranHeaderContainer)
        view.findViewById<AppBarLayout>(R.id.readingAppBar)
            .addHeaderToggle(view.findViewById(R.id.btnHeaderToggle)) {
                // The sideways reader uses the actual height after the header changes.
                val expanded = header.visibility != View.VISIBLE
                TransitionManager.beginDelayedTransition(view as ViewGroup, ChangeBounds().apply {
                    duration = 180
                    addTarget(R.id.readerQuickControls)
                    addTarget(R.id.quranBody)
                })
                header.visibility = if (expanded) View.VISIBLE else View.GONE
                expanded
            }
        // Back leaves full screen first.
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, exitFullscreenOnBack)
        if (prefs.getBoolean("fullscreen", false)) setFullscreen(true) else applyPaper()
        quickFontSizeLabels = listOf(R.id.readerFontControls, R.id.fullscreenFontControls).map { id ->
            val controls = view.findViewById<View>(id)
            controls.findViewById<View>(R.id.btnQuickFontDown).setOnClickListener { resize(textSize - FONT_STEP) }
            controls.findViewById<View>(R.id.btnQuickFontUp).setOnClickListener { resize(textSize + FONT_STEP) }
            controls.findViewById<TextView>(R.id.lblQuickFontSize)
        }
        updateQuickFontSize()
        setupAyahBar(view)
        setupPlayerBar(view)
        (ayahBar.parent as View).addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateReaderBottomSpace()
        }

        val app = requireContext().applicationContext
        thread {
            QuranData.load(app)
            Tajweed.load(app)
            val font = runCatching { ResourcesCompat.getFont(app, R.font.kfgqpc_hafs) }.getOrNull()
            val built = buildItems()
            activity?.runOnUiThread {
                if (this.view === view) show(built, font)
            }
        }
    }

    private fun buildItems(): List<Item> {
        val out = ArrayList<Item>(1400)
        val starts = QuranData.suras.map { it.start }.toSet()
        val pages = QuranData.pages
        val heads = IntArray(114)
        val ofAyah = IntArray(6236)
        for (p in pages.indices) {
            val end = if (p + 1 < pages.size) pages[p + 1] else 6236
            var from = pages[p]
            for (a in pages[p] until end) {
                if (a in starts) {
                    if (a > from) out += Item.Text(from, a)
                    heads[QuranData.suraOf(a)] = out.size
                    out += Item.Header(QuranData.suraOf(a))
                    from = a
                }
                ofAyah[a] = out.size
            }
            out += Item.Text(from, end)
            out += Item.PageEnd(p)
        }
        out += Item.Credit
        headerPos = heads
        itemOfAyah = ofAyah
        return out
    }

    private fun show(built: List<Item>, font: Typeface?) {
        items = built
        quranFont = font
        marks = AyahMarks.load(requireContext())
        progress.visibility = View.GONE
        QuranData.suras.forEachIndexed { i, s ->
            tabs.addTab(tabs.newTab().setText("${QuranData.arabicDigits(i + 1)}. ${s.name}"), false)
        }
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (!syncingTabs) goToSura(tab.position)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = onTabSelected(tab)
        })
        list.adapter = Adapter()
        pager.adapter = PageAdapter()
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = syncPosition()
            override fun onScrollStateChanged(rv: RecyclerView, state: Int) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) userMovedAt = System.currentTimeMillis()
            }
        })
        pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, state: Int) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) userMovedAt = System.currentTimeMillis()
                if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    squarePage()
                    syncPosition()
                }
            }

            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = turnPages()
        })
        // After every layout too: pages placed without a scroll (opening, a restored place, new
        // margins) must be held square. turnPages touches no layout, so this can't loop.
        // The window's observer: left as the pager goes off the window (in onDestroyView it is off
        // already and has another observer), or it would keep this screen.
        val onLayout = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            if (view == null) return@OnGlobalLayoutListener
            // A page left part-way (opening at a saved place) is set square; once square this does nothing.
            squarePage()
            turnPages()
        }
        if (pager.isAttachedToWindow) pager.viewTreeObserver.addOnGlobalLayoutListener(onLayout)
        pager.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnGlobalLayoutListener(onLayout)
            override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnGlobalLayoutListener(onLayout)
        })
        applyMode()
        setupSearch()
        requireView().findViewById<MaterialButton>(R.id.btnMarks).setOnClickListener { showBookmarks() }
        refreshMarks()
        // Where reading stopped last time; the button goes back there.
        val resume = requireView().findViewById<MaterialButton>(R.id.btnResume)
        val lastAyah = prefs.getInt("lastAyah", -1)
        val saved = prefs.getInt("pos", 0).coerceIn(0, items.lastIndex)
        // Read now, as the place is: leaving the app writes newer ones while the button still shows this place.
        val savedOffset = prefs.getInt("offset", 0)
        val savedCharacter = prefs.getInt("lastAyahCharacter", 0)
        val a = if (lastAyah >= 0) lastAyah else if (saved > 0) firstAyah(saved) else -1
        if (a > 0) {
            resume.text = t("آخر قراءة: {0}", QuranData.suras[QuranData.suraOf(a)].name)
            setResumeVisibility(resume, View.VISIBLE)
            resume.setOnClickListener {
                if (pageMode) {
                    goToReaderPoint(QuranReadingPoint(a, savedCharacter))
                } else if (saved > 0 && lastAyah == firstAyah(saved)) {
                    manager.scrollToPositionWithOffset(saved, savedOffset)
                } else {
                    goToAyah(a, flash = false)
                }
                setResumeVisibility(resume, View.INVISIBLE)
            }
        }
        // Opened for one sura (Surat al-Kahf from the Friday reminder): straight there, once.
        arguments?.getInt(ARG_SURA, -1)?.takeIf { it in QuranData.suras.indices }?.let {
            arguments?.remove(ARG_SURA)
            setResumeVisibility(resume, View.INVISIBLE)
            // Reading outside the wird: it never counts toward it.
            Khatma.stopCounting()
            goToSura(it)
        }
        if (arguments?.getBoolean(ARG_WIRD) == true) {
            arguments?.remove(ARG_WIRD)
            if (Khatma.active(requireContext())) setResumeVisibility(resume, View.INVISIBLE)
            openWird()
        }
        if (arguments?.getBoolean(ARG_PLAN) == true) {
            arguments?.remove(ARG_PLAN)
            view?.post { if (isAdded) readingSettings(atPlan = true) }
        }
        if (arguments?.getBoolean(ARG_HIFZ) == true) {
            arguments?.remove(ARG_HIFZ)
            view?.post { if (isAdded) hifzReview() }
        }
        if (pendingSimilarJump >= 0) {
            goToAyah(pendingSimilarJump, flash = false)
            pendingSimilarJump = -1
        }
        // An ayah chosen before the view was made again: its panel comes back with it.
        if (selectedAyah >= 0) select(selectedAyah)
        controller?.let { onPlayerChanged(it) }
    }

    /**
     * While scrolling the header hides as the text goes up; it stays with the pages, and in
     * tabletop (the hinge must stay where the reader ends).
     */
    private fun updateHeaderScroll() {
        val header = requireView().findViewById<View>(R.id.quranHeaderContainer)
        val headerParams = header.layoutParams as AppBarLayout.LayoutParams
        val scrollFlags = if (pageMode || tabletop) 0 else AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
            AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
        if (headerParams.scrollFlags != scrollFlags) {
            headerParams.scrollFlags = scrollFlags
            header.layoutParams = headerParams
            if (!prefs.getBoolean("fullscreen", false)) header.visibility = View.VISIBLE
            requireView().findViewById<AppBarLayout>(R.id.readingAppBar).setExpanded(true, false)
        }
    }

    /** Shows the scroll or the pages, keeping the place. */
    private fun applyMode(keep: QuranReadingPoint? = null) {
        // Opened again (turned, unfolded, back from another screen): the place it was left at, in either mode.
        val point = keep ?: pendingReaderPoint ?: readingPoint()
        updateHeaderScroll()
        list.visibility = if (pageMode) View.GONE else View.VISIBLE
        pager.visibility = if (pageMode) View.VISIBLE else View.GONE
        // Only the pager's direction changes; every page keeps right-to-left Arabic text.
        pager.layoutDirection = if (pagesRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        pager.adapter?.notifyDataSetChanged()
        list.adapter?.notifyDataSetChanged()
        scrubber.setPageCount(if (pageMode) readerPages.size else QuranData.pages.size)
        placeScrubber()
        if (pageMode) {
            pendingScroll = null
            pendingReaderPoint = point
            if (readerPages.isEmpty()) progress.visibility = View.VISIBLE
            updateReaderPages()
        } else {
            cancelReaderRequest()
            pendingReaderPoint = null
            progress.visibility = View.GONE
            val line = pendingScroll
            if (line != null) goToLine(line)
            else if (point.ayah > 0) goToAyah(point.ayah, flash = false) else syncPosition()
        }
    }

    private fun setupSearch() {
        requireView().findViewById<View>(R.id.btnSearch).setOnClickListener {
            if (!QuranData.loaded) return@setOnClickListener
            own(QuranSearchSheet.show(
                requireContext(),
                loadMarks().map { QuranSearchSheet.Mark(it.name, it.ayah) },
                onAyah = { if (isAdded) goToAyah(it) },
                onSura = { if (isAdded) goToSura(it) },
            ))
        }
    }

    private val exitFullscreenOnBack = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = setFullscreen(false)
    }

    /**
     * Full screen reading: the bars above the mushaf, the app's tabs and the phone's status and
     * navigation bars hide (a swipe from the edge shows the phone's bars for a moment). Kept for
     * the next time the Quran opens.
     */
    private fun updateFullscreenColor() {
        val root = view ?: return
        val dark = night
        val tint = ColorStateList.valueOf(paperAccent)
        root.findViewById<MaterialButton>(R.id.btnFullscreenColor).apply {
            text = if (dark && !L.english) "غامق" else t(if (dark) "داكن" else "فاتح")
            setIconResource(if (dark) R.drawable.ic_moon else R.drawable.ic_sun)
            setTextColor(tint)
            iconTint = tint
        }
        root.findViewById<MaterialButton>(R.id.btnExitFullscreen).iconTint = tint
        root.findViewById<MaterialCardView>(R.id.fullscreenFontControls).apply {
            strokeColor = ColorUtils.setAlphaComponent(paperAccent, 96)
            findViewById<MaterialButton>(R.id.btnQuickFontDown).setTextColor(tint)
            findViewById<MaterialButton>(R.id.btnQuickFontUp).setTextColor(tint)
            findViewById<TextView>(R.id.lblQuickFontSize).setTextColor(inkDim)
        }
    }

    private fun setFullscreen(on: Boolean) {
        val v = view ?: return
        prefs.edit().putBoolean("fullscreen", on).apply()
        exitFullscreenOnBack.isEnabled = on
        v.findViewById<View>(R.id.quranHeaderContainer).visibility = if (on) View.GONE else View.VISIBLE
        v.findViewById<View>(R.id.readerQuickControls).visibility = if (on) View.GONE else View.VISIBLE
        v.findViewById<View>(R.id.fullscreenTools).visibility = if (on) View.VISIBLE else View.GONE
        v.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.readingAppBar).setExpanded(true, false)
        updateWird()
        updateFullscreenColor()
        applyPaper()
        showAppChrome(!on)
        updateGuideBar()
    }

    private fun updateWird() {
        val ctx = context ?: return
        val today = PrayerRepo.today(ctx)
        val line = Khatma.line(ctx, today)
        val plan = Khatma.today(ctx, today)
        val finished = Khatma.finished(ctx)
        // Once today's share is read the bar goes: the floating notice says so instead.
        val done = plan != null && Khatma.left(ctx, plan) == 0
        // While counting the bar says so; otherwise a tap on it starts the wird (and counting).
        wirdBar?.text = when {
            line == null -> ""
            Khatma.counting -> line + t(" · يُحسب الآن · اضغط للإيقاف")
            Khatma.needsChoice(ctx, today) -> line + t(" · اضغط للاختيار")
            else -> line + t(" · اضغط لتبدأ")
        }
        wirdBar?.visibility = if (line != null && !done && !prefs.getBoolean("fullscreen", false)) View.VISIBLE else View.GONE
        memoBar?.visibility = if (memorize && !prefs.getBoolean("fullscreen", false)) View.VISIBLE else View.GONE
        // Finished just now while reading: once per share.
        val key = plan?.let { "${Khatma.startedAt(ctx)}:${today.toEpochDay()}:${it.to}" }
        if (done && wirdWasDone == false && key != null && prefs.getString("wirdDoneNotice", null) != key) {
            prefs.edit().putString("wirdDoneNotice", key).apply()
            val pages = plan!!.to - plan.from + 1
            if (finished) floatingNotice(t("ختمت القرآن"), t("تقبّل الله منك، وجعله حجة لك"))
            else floatingNotice(t("تم ورد اليوم"), if (countsFew(pages)) t("قرأت {0} صفحات · تقبّل الله منك", QuranData.arabicDigits(pages)) else t("قرأت {0} صفحة · تقبّل الله منك", QuranData.arabicDigits(pages)))
        }
        wirdWasDone = done
    }

    /** This screen started counting the wird (another Quran screen may be leaving meanwhile). */
    private var countsWird = false

    /** Reading counts toward the wird from now until the reader is left; the page open now counts. */
    private fun startWirdCounting(page: Int? = null) {
        val ctx = context ?: return
        countsWird = true
        val at = page ?: if (items.isNotEmpty()) currentAyah().takeIf { it >= 0 }?.let { QuranData.pageOf(it) } else null
        Khatma.startCounting(at ?: Khatma.nextPage(ctx, PrayerRepo.today(ctx)) ?: 0)
        // After a jump the reader settles first: the page it lands on counts.
        view?.post { if (isAdded && items.isNotEmpty()) syncPosition() }
        updateWird()
        if (Khatma.active(ctx)) toast(t("بدأ حساب الورد، ويتوقف إذا خرجت من المصحف"))
    }

    /** Reading no longer counts toward the wird; what was counted stays. */
    private fun stopWirdCounting() {
        Khatma.stopCounting()
        updateWird()
        if (isAdded) toast(t("توقف حساب الورد، والصفحات التي حُسبت باقية"))
    }

    private fun confirmStopCounting() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(t("توقف حساب الورد؟"))
            .setMessage(t("ما تقرؤه بعد الإيقاف لا يُحسب من الورد، والصفحات التي حُسبت باقية."))
            .setPositiveButton(t("أوقف حساب الورد")) { _, _ -> stopWirdCounting() }
            .setNegativeButton(t("إلغاء"), null)
            .show().also(::own)
    }

    /** Opens the wird where it goes on, counting; first the choice when a day's share was left unread. */
    private fun openWird() {
        val ctx = context ?: return
        val today = PrayerRepo.today(ctx)
        if (Khatma.needsChoice(ctx, today)) { wirdReview(); return }
        val p = Khatma.nextPage(ctx, today) ?: return
        if (items.isNotEmpty()) goToAyah(QuranData.pages[p], flash = false)
        startWirdCounting(p)
    }

    /** Whether today's wird was read at the last check (null before the first). */
    private var wirdWasDone: Boolean? = null
    private var notice: View? = null

    /**
     * A notice floating over the top of the reader: it pushes nothing down. It shows fully for
     * five seconds, fades out over the next five, and is gone after ten; a tap closes it.
     */
    private fun floatingNotice(title: String, message: String) {
        val root = view as? ViewGroup ?: return
        val ctx = root.context
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        notice?.let { it.animate().cancel(); root.removeView(it) }
        val top = androidx.core.view.ViewCompat.getRootWindowInsets(root)
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val card = MaterialCardView(ctx).apply {
            setCardBackgroundColor(ctx.getColor(R.color.primary_container))
            strokeColor = ColorUtils.setAlphaComponent(ctx.getColor(R.color.primary), 70)
            strokeWidth = dp(1)
            radius = dp(20).toFloat()
            cardElevation = dp(8).toFloat()
            isClickable = true
            contentDescription = "$title. $message"
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = L.direction
                setPadding(dp(16), dp(12), dp(16), dp(12))
                addView(TextView(ctx).apply {
                    text = "✓"
                    textSize = 18f
                    gravity = Gravity.CENTER
                    setTextColor(ctx.getColor(R.color.on_primary))
                    background = Shapes.cut(ctx, Shapes.SMALL, ctx.getColor(R.color.primary))
                }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(12) })
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(ctx).apply {
                        text = title
                        setTextAppearance(R.style.Text_TitleMedium)
                        setTextColor(ctx.getColor(R.color.on_primary_container))
                        typeface = Typeface.create(typeface, Typeface.BOLD)
                    })
                    addView(TextView(ctx).apply {
                        text = message
                        setTextAppearance(R.style.Text_BodySmall)
                        setTextColor(ctx.getColor(R.color.on_primary_container))
                    })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
        }
        val params = androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setMargins(dp(16), top + dp(12), dp(16), 0)
        }
        fun remove() {
            card.animate().cancel()
            if (card.parent === root) root.removeView(card)
            if (notice === card) notice = null
        }
        card.setOnClickListener {
            card.animate().cancel()
            card.animate().alpha(0f).setDuration(200).withEndAction { remove() }.start()
        }
        root.addView(card, params)
        notice = card
        card.announceForAccessibility("$title. $message")
        // Slides in fully opaque, holds, then fades over the last five seconds.
        card.alpha = 1f
        card.translationY = -dp(80).toFloat()
        card.animate().translationY(0f).setDuration(350)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).withEndAction {
                card.animate().alpha(0f).setStartDelay((NOTICE_SOLID_MS - 350).coerceAtLeast(0)).setDuration(NOTICE_FADE_MS)
                    .setInterpolator(android.view.animation.LinearInterpolator()).withEndAction { remove() }.start()
            }.start()
    }

    private fun updateGuideBar() {
        val show = prefs.getBoolean("fullscreen", false) && tajweed && tajweedGuide
        guideBar?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun showAppChrome(show: Boolean) {
        val act = activity ?: return
        // The bar with its side/bottom button where there is one (a wide screen), else the bar.
        (act.findViewById(R.id.navHolder) ?: act.findViewById<View>(R.id.mainNav))?.visibility = if (show) View.VISIBLE else View.GONE
        val c = androidx.core.view.WindowCompat.getInsetsController(act.window, act.window.decorView)
        if (show) {
            c.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        } else {
            c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        // Beside the rail the screen's own side padding changes with it.
        act.findViewById<View>(R.id.content)?.let(ViewCompat::requestApplyInsets)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.getBoolean("fullscreen", false)) showAppChrome(false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Before the text is ready (or with its view gone), what it was to open at.
        val point = if (items.isEmpty()) pendingReaderPoint else readingPoint()
        if (point != null) {
            outState.putInt("readerAyah", point.ayah)
            outState.putInt("readerCharacter", point.character)
        }
        val line = if (items.isEmpty()) pendingScroll else if (pageMode) null else scrollPoint()
        if (line != null) {
            outState.putInt("scrollPos", line.pos)
            outState.putInt("scrollChar", line.char)
            outState.putInt("scrollTop", line.top)
        }
    }

    override fun onDestroyView() {
        // A turn not carried through (falling back, or still under the finger): the reader is
        // on the page it started from, though the pager already stands on the other.
        if (curl?.visibility == View.VISIBLE && !curlCarried && curlFrom >= 0 && pendingReaderPoint == null) {
            // The ayah the reader was on, when it is on that page; else the page's start.
            (readerFocus?.takeIf { posOf(pageFor(it)) == curlFrom } ?: readerPages.getOrNull(pageAt(curlFrom))?.start)
                ?.let { pendingReaderPoint = it }
        }
        curlGen++
        // Without its end: that would move the pager and save a place while the screen goes.
        curlAnim?.removeAllListeners()
        curlAnim?.cancel()
        curlAnim = null
        curl?.clear()
        curl = null
        if (items.isNotEmpty()) {
            if (!pageMode) pendingScroll = scrollPoint()
            pendingReaderPoint = readingPoint()
        }
        cancelReaderRequest()
        readerPages = emptyList()
        readerLayout = null
        recentLayouts.clear()
        readerFitters.clear()
        // Views of the old tree: the new view adds its own; the new list starts with the XML padding.
        panelWindowButtons.clear()
        pageBottomSpace = -1
        headerMeasurement = null
        readerFocus = null
        focusMoving = false
        quickFontSizeLabels = emptyList()
        items = emptyList()
        ownDialogs.toList().forEach { it.dismiss() }
        ownDialogs.clear()
        similarSheet?.dismiss()
        similarSheet = null
        downloadsDialog?.dismiss()
        downloadsDialog = null
        notice?.animate()?.cancel()
        notice = null
        wirdWasDone = null
        // Leaving the reader ends counting the wird; the screen made again (turned, unfolded, a new theme) doesn't.
        // Another Quran screen opened over this one (the wird from the widget) is already up when this view goes,
        // after its exit animation: the counting it started and the bars it hid are its own.
        val next = (parentFragmentManager.findFragmentById(R.id.content) as? QuranFragment)?.takeIf { it !== this }
        if (activity?.isChangingConfigurations != true && next?.countsWird != true) Khatma.stopCounting()
        countsWird = false
        // The same fragment returns from Settings with a new view. RecyclerView layout managers
        // cannot remain attached to the old view when onViewCreated attaches them again.
        list.layoutManager = null
        pager.layoutManager = null
        // Other screens always show the tabs and the phone's bars.
        if (next == null) showAppChrome(true)
        super.onDestroyView()
    }

    override fun onPause() {
        super.onPause()
        if (prefs.getBoolean("fullscreen", false)) showAppChrome(true)
        // The khatma widget shows what is left of today's reading.
        if (Khatma.active(requireContext())) PrayerWidgetProvider.updateAll(requireContext())
        if (items.isEmpty()) return
        if (pageMode) {
            val point = currentReaderPoint()
            if (point.ayah > 0 || point.character > 0) {
                prefs.edit().putInt("lastAyah", point.ayah)
                    .putInt("lastAyahCharacter", point.character).apply()
                // «تقدم المصحف» names the place just saved.
                PrayerWidgetProvider.refreshLayout(requireContext(), WidgetStyle.LAYOUT_QURAN_PROGRESS)
            }
            return
        }
        val pos = topItem().coerceAtLeast(0)
        // The tab opens at the start; leaving it there keeps the last real reading place.
        if (pos == 0) return
        val offset = manager.findViewByPosition(pos)?.top ?: 0
        prefs.edit().putInt("pos", pos).putInt("offset", offset)
            .putInt("lastAyah", firstAyah(pos)).remove("lastAyahCharacter").apply()
        PrayerWidgetProvider.refreshLayout(requireContext(), WidgetStyle.LAYOUT_QURAN_PROGRESS)
    }

    /** First ayah shown by the item at [pos]. */
    private fun firstAyah(pos: Int): Int = when (val it = items[pos]) {
        is Item.Header -> QuranData.suras[it.sura].start
        is Item.Text -> it.from
        is Item.PageEnd -> QuranData.pages[it.page]
        Item.Credit -> 6235
    }

    /** The responsive page on screen in sideways mode. */
    private fun currentPage(): Int {
        val p = pageManager.findFirstCompletelyVisibleItemPosition()
        return pageAt(if (p >= 0) p else pageManager.findFirstVisibleItemPosition().coerceAtLeast(0))
    }

    private fun currentReaderPoint(): QuranReadingPoint {
        pendingReaderPoint?.let { return it }
        // Split again meanwhile (turned, a bar shown): the old position means another ayah in the new pages.
        if (focusMoving) readerFocus?.let { return it }
        val page = currentPage()
        return readerFocus?.takeIf { posOf(pageFor(it)) == posOf(page) } ?: readerPages.getOrNull(page)?.start ?: QuranReadingPoint(0)
    }

    private fun pageFor(point: QuranReadingPoint): Int {
        val index = readerPages.binarySearchBy(point) { it.start }
        return if (index >= 0) index else (-index - 2).coerceAtLeast(0)
    }

    /** The first ayah on screen, or -1 before the text is ready. */
    private fun currentAyah(): Int {
        if (items.isEmpty()) return -1
        if (pageMode) return currentReaderPoint().ayah
        val pos = topItem().coerceIn(0, items.lastIndex)
        val from = firstAyah(pos)
        // Of the item's ayahs (up to a page of them), the one its first whole line begins or goes on with.
        val tv = manager.findViewByPosition(pos) as? TextView ?: return from
        val lay = tv.layout ?: return from
        val starts = tv.getTag(R.id.tag_starts) as? Map<*, *> ?: return from
        val line = firstLine(tv, lay) ?: return from
        val begin = lay.getLineStart(line)
        val end = lay.getLineEnd(line)
        var held = from
        for ((ayah, at) in starts) {
            if (ayah !is Int || at !is Int || at >= end) continue
            if (at >= begin) return maxOf(from, starts.entries.filter { (it.value as? Int ?: -1) >= begin }.minOf { it.key as Int })
            held = maxOf(held, ayah)
        }
        return held
    }

    /** Where the reader is: a page's first character, or the scroll's topmost ayah. */
    private fun readingPoint(): QuranReadingPoint =
        if (pageMode) currentReaderPoint() else QuranReadingPoint(currentAyah().coerceAtLeast(0))

    /**
     * The item being read at the list's top: not the end of a page (its number) nor a text whose
     * last whole line has gone up, though a strip of them still shows. Taken as the place, they
     * sent the reader back a page each time the phone was turned.
     */
    private fun topItem(): Int {
        var pos = manager.findFirstVisibleItemPosition()
        while (pos in 0 until items.lastIndex) {
            val v = manager.findViewByPosition(pos) ?: break
            val past = when (items[pos]) {
                is Item.PageEnd -> true
                is Item.Text -> (v as? TextView)?.layout?.let { firstLine(v, it) == null } == true
                else -> false
            }
            if (!past) break
            pos++
        }
        return pos
    }

    /** The first line of [tv] shown whole at the list's top (a couple of points above it still counts), or null past its end. */
    private fun firstLine(tv: TextView, lay: android.text.Layout): Int? {
        val y = -tv.top - tv.totalPaddingTop
        var line = lay.getLineForVertical(y.coerceAtLeast(0))
        if (lay.getLineTop(line) < y - 4 * resources.displayMetrics.density) line++
        return line.takeIf { it < lay.lineCount }
    }

    private fun scrollPoint(): ScrollPoint? {
        val pos = topItem()
        val v = manager.findViewByPosition(pos) ?: return null
        val lay = (v as? TextView)?.layout ?: return ScrollPoint(pos, -1, v.top)
        val line = firstLine(v, lay) ?: return ScrollPoint(pos, -1, v.top)
        // A character well inside the line, so that going there and back never drifts by a line.
        val char = (lay.getLineStart(line) + lay.getLineEnd(line)) / 2
        return ScrollPoint(pos, char, v.top + v.totalPaddingTop + lay.getLineTop(line))
    }

    private fun goToLine(p: ScrollPoint) {
        // Kept until the list has been laid out there: a second change meanwhile starts from it.
        pendingScroll = p
        manager.scrollToPositionWithOffset(p.pos, if (p.char < 0) p.top else 0)
        list.post {
            if (view == null || pendingScroll !== p) return@post
            pendingScroll = null
            val tv = manager.findViewByPosition(p.pos) as? TextView
            val lay = tv?.layout
            if (p.char >= 0 && tv != null && lay != null) {
                val at = tv.top + tv.totalPaddingTop + lay.getLineTop(lay.getLineForOffset(p.char.coerceAtMost(lay.text.length)))
                list.scrollBy(0, at - p.top)
            }
            syncPosition()
        }
    }

    private fun syncPosition() {
        if (fixedSize) updateQuickFontSize()
        if (items.isEmpty()) return
        val a = currentAyah()
        if (a < 0) return
        // Tabletop opened before the text was ready: its panel takes the first ayah now.
        if (tabletop && selectedAyah < 0) select(a)
        val sura = QuranData.suraOf(a)
        val mushafPage = QuranData.pageOf(a)
        val displayPage = if (pageMode) currentPage() else mushafPage
        if (pageMode && !focusMoving && readerFocus?.let { posOf(pageFor(it)) != posOf(displayPage) } == true) readerFocus = null
        lblPos.text = t("صفحة {0} · الجزء {1}", QuranData.arabicDigits(displayPage + 1), QuranData.arabicDigits(QuranData.juzOf(a) + 1))
        scrubber.setPage(displayPage)
        if (pageMode) updatePageBar()
        // With two pages showing, the reading reaches the end of the left one.
        val lastShown = if (spread) (displayPage + 1).coerceAtMost(readerPages.lastIndex) else displayPage
        // At the end of the scroll nothing goes further up: what is on screen to the last ayah is reached.
        val atEnd = !pageMode && list.childCount > 0 && manager.findLastVisibleItemPosition() == items.lastIndex &&
            !list.canScrollVertically(1)
        val lastVisibleAyah = if (pageMode) readerPages.getOrNull(lastShown)?.lastAyah ?: a else if (atEnd) 6235 else a
        val firstShownPage = QuranData.pageOf(a).coerceAtMost(QuranData.pageOf(lastVisibleAyah))
        // The pages passed while the scrubber is dragged are not read, nor those between the page shown
        // and the place the reader is still on its way to (it comes here again once there).
        val onItsWay = pageMode && (requestedLayout != null || pendingReaderPoint != null || focusMoving)
        if (!scrubber.dragging && !onItsWay) {
            Khatma.onPages(requireContext(), firstShownPage, QuranData.pageOf(lastVisibleAyah))
            ReadingLog.onPage(requireContext(), firstShownPage, QuranData.pageOf(lastVisibleAyah), PrayerRepo.today(requireContext()))
        }
        updateWird()
        if (tabs.selectedTabPosition != sura) {
            syncingTabs = true
            tabs.getTabAt(sura)?.select()
            syncingTabs = false
            // Keep the surah's tab in view (scrollable tabs can lag behind in right-to-left).
            tabs.post { tabs.setScrollPosition(sura, 0f, false) }
        }
    }

    private fun resize(size: Float) {
        if (fixedSize) {
            toast(t("حجم الخط ثابت مع صفحات مصحف الملك فهد"))
            return
        }
        val line = if (pageMode || items.isEmpty()) null else pendingScroll ?: scrollPoint()
        textSize = size.coerceIn(16f, 44f)
        updateQuickFontSize()
        list.adapter?.notifyDataSetChanged()
        if (pageMode) updateReaderPages() else line?.let(::goToLine)
    }

    /**
     * Pinching [rv] changes the text size itself, an A+/A− step at a time as the fingers move; the
     * screen is never zoomed.
     */
    private fun attachPinch(rv: RecyclerView) {
        var scale = 1f
        var base = 0f  // the size when the pinch began
        fun target() = (Math.round(base * scale / FONT_STEP) * FONT_STEP).coerceIn(16f, 44f)
        val detector = android.view.ScaleGestureDetector(rv.context, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(g: android.view.ScaleGestureDetector): Boolean {
                scale = 1f
                base = textSize
                return true
            }
            override fun onScale(g: android.view.ScaleGestureDetector): Boolean {
                scale = (scale * g.scaleFactor).coerceIn(0.35f, 2.8f)
                if (fixedSize) return true
                val size = target()
                if (pageMode) {
                    // Page boundaries are worked out once, when the fingers lift: until then the
                    // size being reached shows in the bar.
                    val shown = QuranData.arabicDigits(Math.round(size))
                    quickFontSizeLabels.forEach { it.text = shown }
                } else if (size != textSize) {
                    resize(size)
                }
                return true
            }
            override fun onScaleEnd(g: android.view.ScaleGestureDetector) {
                val size = target()
                if (size != textSize) resize(size)
            }
        })
        rv.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: android.view.MotionEvent): Boolean {
                if (!pinchOn) return false
                detector.onTouchEvent(e)
                return e.pointerCount > 1 && detector.isInProgress
            }
            override fun onTouchEvent(rv: RecyclerView, e: android.view.MotionEvent) {
                detector.onTouchEvent(e)
            }
        })
    }

    private fun updateQuickFontSize() {
        val fixed = fixedSize
        val shown = if (fixed) pageTextSize(currentPage()) else textSize
        val size = QuranData.arabicDigits(Math.round(shown))
        quickFontSizeLabels.forEach {
            it.text = size
            it.contentDescription = t("حجم خط القرآن {0}", size)
            // Dimmed with the King Fahd pages: the size is fitted to them.
            (it.parent as? View)?.alpha = if (fixed) 0.45f else 1f
        }
    }

    private fun goToSura(sura: Int) {
        if (pageMode) {
            goToReaderPoint(QuranReadingPoint(QuranData.suras[sura].start))
        } else {
            manager.scrollToPositionWithOffset(headerPos[sura], 0)
        }
    }

    private fun chooseSura() {
        val names = QuranData.suras.mapIndexed { i, s ->
            val place = if (s.meccan) t("مكية") else t("مدنية")
            if (countsFew(s.ayas)) t("{0}. {1} — {2} · {3} آيات", QuranData.arabicDigits(i + 1), s.name, place, QuranData.arabicDigits(s.ayas))
            else t("{0}. {1} — {2} · {3} آية", QuranData.arabicDigits(i + 1), s.name, place, QuranData.arabicDigits(s.ayas))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(t("السور"))
            .setItems(names.toTypedArray()) { _, i -> goToSura(i) }
            .setNegativeButton(t("إغلاق"), null)
            .show().also(::own)
    }

    private fun chooseJuz() {
        val names = QuranData.juz.mapIndexed { i, a ->
            val s = QuranData.suraOf(a)
            t("الجزء {0} — {1} {2}", QuranData.arabicDigits(i + 1), QuranData.suras[s].name, QuranData.arabicDigits(a - QuranData.suras[s].start + 1))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(t("الأجزاء"))
            .setItems(names.toTypedArray()) { _, i ->
                val a = QuranData.juz[i]
                val s = QuranData.suraOf(a)
                // A juz that starts a surah opens on the surah's title.
                if (a == QuranData.suras[s].start) goToSura(s) else goToAyah(a, flash = false)
            }
            .setNegativeButton(t("إغلاق"), null)
            .show().also(::own)
    }

    /** «سورة البقرة · صفحة ٢» for a 0-based mushaf page. */
    private fun startLabel(page: Int): String {
        val p = page.coerceIn(0, Khatma.PAGES - 1)
        val sura = QuranData.suraOf(QuranData.pages[p])
        return t("سورة {0} · صفحة {1}", QuranData.suras[sura].name, p + 1)
    }

    /**
     * The 114 surahs in a field that also filters as one types (a name, part of it, or the
     * number). Every surah is offered whatever was picked before: the list never narrows to the
     * chosen one. [onPick] gets the surah's index.
     */
    private fun suraPicker(selected: Int, onPick: (Int) -> Unit): com.google.android.material.textfield.TextInputLayout {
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
    private fun confirmNewKhatma(onNo: () -> Unit = {}, onYes: () -> Unit) {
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

    private fun askWirdStart(onPick: (Int) -> Unit) {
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

    // ---- memorising ----

    private fun hifzLabel(text: String) = TextView(requireContext()).apply {
        this.text = text
        setTextAppearance(R.style.Text_BodySmall)
        setTextColor(context.getColor(R.color.on_surface_variant))
        val d = resources.displayMetrics.density
        setPadding(0, (12 * d).toInt(), 0, (4 * d).toInt())
    }

    private fun suraDropdown(selected: Int, onPick: (Int) -> Unit): View = suraPicker(selected, onPick)

    /**
     * Repeats ayahs [from]..[to] of one surah with the reciter: each ayah some times in a row, the
     * whole range some rounds. It plays as one list, so the player's own repeat is turned off.
     */
    private fun askHifzRepeat(around: Int) {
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
    private fun askMemorised() {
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
    private fun hifzTest() {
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

    /**
     * «مراجعة اليوم»: today's wird and how far it has gone. Which pages are today's (from which
     * surah to which), how many are read and left, any pages left from the days before, the whole
     * khatma's progress, and buttons that open the reader where the reading goes on.
     */
    private fun wirdReview(over: android.app.Dialog? = null) {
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

    /** Today's review share of what is memorised, with the similar verses that fall in it. */
    private fun hifzReview() {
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

    /** Two or three choices side by side; [onPick] gets the index. */
    private fun toggleGroup(ctx: Context, labels: List<String>, selected: Int, onPick: (Int) -> Unit): ChoiceBar {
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

    /** Go to an ayah by surah and number; it is selected on arrival. */
    private fun askAyah() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val names = QuranData.suras.mapIndexed { i, s -> "${QuranData.arabicDigits(i + 1)}. ${s.name}" }
        var sura = QuranData.suraOf(currentAyah().coerceAtLeast(0))
        val suraBox = com.google.android.material.textfield.MaterialAutoCompleteTextView(ctx).apply {
            setAdapter(android.widget.ArrayAdapter(ctx, android.R.layout.simple_list_item_1, names))
            setText(names[sura], false)
            inputType = android.text.InputType.TYPE_NULL
            setOnItemClickListener { _, _, pos, _ -> sura = pos }
        }
        val number = android.widget.EditText(ctx).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = t("رقم الآية")
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(com.google.android.material.textfield.TextInputLayout(
                ctx, null, com.google.android.material.R.attr.textInputOutlinedExposedDropdownMenuStyle,
            ).apply {
                hint = t("السورة")
                addView(suraBox)
            })
            addView(number)
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("الانتقال إلى آية"))
            .setView(box)
            .setPositiveButton(t("انتقال")) { _, _ ->
                val n = number.text.toString().trim().toIntOrNull()
                val count = QuranData.suras[sura].ayas
                if (n == null || n !in 1..count) {
                    toast(t("سورة {0} آياتها {1}", QuranData.suras[sura].name, QuranData.arabicDigits(count)))
                } else {
                    val a = QuranData.suras[sura].start + n - 1
                    goToAyah(a, flash = false)
                    select(a)
                }
            }
            .setNegativeButton(t("إلغاء"), null)
            .show().also(::own)
        number.requestFocus()
    }

    /** A grid of every end-of-ayah design, each shown with a sample number. */
    private fun chooseMarkStyle() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val current = AyahMarks.load(ctx).key
        val grid = android.widget.GridLayout(ctx).apply {
            columnCount = 4
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), 0)
        }
        lateinit var dialog: androidx.appcompat.app.AlertDialog
        AyahMarks.ALL.forEachIndexed { i, key ->
            val sample = "١٢"
            grid.addView(TextView(ctx).apply {
                typeface = quranFont
                textSize = 26f
                gravity = android.view.Gravity.CENTER
                text = android.text.SpannableString(sample).apply {
                    setSpan(AyahMarkSpan(AyahMarks(ctx, key), sample), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                background = if (key == current) cutShape(ctx.getColor(R.color.primary_container), 10 * d, 1.5f * d, ctx.getColor(R.color.primary)) else null
                contentDescription = t("شكل {0}", QuranData.arabicDigits(i + 1))
                isSelected = key == current
                setOnClickListener {
                    AyahMarks.save(ctx, key)
                    marks = AyahMarks.load(ctx)
                    rebindAll()
                    dialog.dismiss()
                }
            }, android.widget.GridLayout.LayoutParams().apply {
                width = (72 * d).toInt()
                height = (72 * d).toInt()
                setMargins((3 * d).toInt(), (3 * d).toInt(), (3 * d).toInt(), (3 * d).toInt())
            })
        }
        dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(t("شكل فواصل الآيات"))
            .setView(android.widget.ScrollView(ctx).apply {
                addView(android.widget.FrameLayout(ctx).apply {
                    addView(grid, android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.view.Gravity.CENTER_HORIZONTAL,
                    ))
                })
            })
            .setNegativeButton(t("إغلاق"), null)
            .show().also(::own)
    }

    // ---- reading and recitation settings ----

    /** [atPlan]: opened scrolled to the khatma plan. */
    private fun readingSettings(atPlan: Boolean = false) {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val sheet = BottomSheetDialog(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(20), dp(4), dp(20), dp(20))
        }
        fun heading(text: String, top: Int = 16) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
            setPadding(0, dp(top), 0, dp(8))
        }
        fun hint(text: String) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(0, dp(4), 0, 0)
        }
        /** Two or three choices side by side; [onPick] gets the index. */
        fun toggles(labels: List<String>, selected: Int, onPick: (Int) -> Unit): ChoiceBar {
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
                    setPadding(dp(8), 0, dp(8), 0)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            group.getChildAt(selected)?.let { group.check(it.id) }
            group.addOnButtonCheckedListener { g, id, checked ->
                if (checked) onPick(g.indexOfChild(g.findViewById(id)))
            }
            return group
        }

        /** The (!) after a title: its explanation (worked out when tapped) in a small dialog. */
        fun infoButton(title: String, text: () -> String) = android.widget.ImageView(ctx).apply {
            setImageResource(R.drawable.ic_info)
            imageTintList = ColorStateList.valueOf(ctx.getColor(R.color.primary))
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = ctx.getDrawable(R.drawable.row_ripple)
            contentDescription = "$title · ${t("معلومات")}"
            setOnClickListener {
                MaterialAlertDialogBuilder(ctx).setTitle(title).setMessage(text())
                    .setPositiveButton(t("فهمت"), null).show().also(::own)
            }
        }
        /** A title with its (!) right after it, on one line. */
        fun titleInfo(title: String, style: Int = R.style.Text_TitleMedium, color: Int = ctx.getColor(R.color.on_surface), text: () -> String) =
            LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(ctx).apply {
                    this.text = title
                    setTextAppearance(style)
                    setTextColor(color)
                })
                addView(infoButton(title, text), LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(2) })
            }
        fun headingInfo(title: String, top: Int = 16, text: () -> String) = titleInfo(title, R.style.Text_LabelLarge, ctx.getColor(R.color.primary), text).apply {
            setPadding(0, dp(top) - dp(6), 0, dp(2))
        }

        var planCard: View? = null
        fun section(title: String, info: (() -> String)? = null, build: LinearLayout.() -> Unit) {
            val body = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                addView(if (info != null) headingInfo(title, 0, info) else heading(title, 0))
                build()
            }
            val card = MaterialCardView(ctx).apply {
                setCardBackgroundColor(ctx.getColor(R.color.surface))
                strokeColor = ctx.getColor(R.color.outline)
                strokeWidth = dp(1)
                radius = dp(24).toFloat()
                cardElevation = 0f
                addView(body)
            }
            root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
            if (title == t("خطة الختمة")) planCard = card
        }

        fun sectionAction(label: String, icon: Int, onClick: () -> Unit) =
            MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = label
                minHeight = dp(48)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                iconGravity = MaterialButton.ICON_GRAVITY_START
                iconPadding = dp(10)
                setIconResource(icon)
                setOnClickListener { onClick() }
            }

        root.addView(TextView(ctx).apply {
            setText(R.string.ui_069)
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ctx.getColor(R.color.on_surface))
            setPadding(0, dp(8), 0, 0)
            backClosing(sheet)
        })

        val sizeSlider = Slider(ctx)
        root.addView(heading(t("حجم الخط")))
        root.addView(sizeSlider)
        sizeSlider.apply {
            contentDescription = t("حجم الخط")
            isEnabled = !fixedSize
            valueFrom = 16f
            valueTo = 44f
            stepSize = 2f
            isTickVisible = false
            value = (Math.round(textSize / 2f) * 2f).coerceIn(16f, 44f)
            setLabelFormatter { QuranData.arabicDigits(it.toInt()) }
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(s: Slider) = Unit
                override fun onStopTrackingTouch(s: Slider) = resize(s.value)
            })
        }

        root.addView(heading(t("طريقة العرض")))
        // Page turning only means something page by page: it opens right below, and hides with the scroll.
        val dirBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (pageMode) View.VISIBLE else View.GONE
        }
        root.addView(toggles(listOf(t("تمرير متصل"), t("صفحة صفحة")), if (pageMode) 1 else 0) { i ->
            val keep = readingPoint()
            pageMode = i == 1
            sizeSlider.isEnabled = !fixedSize
            updateQuickFontSize()
            TransitionManager.beginDelayedTransition(root, android.transition.AutoTransition().apply { duration = 220 })
            dirBox.visibility = if (pageMode) View.VISIBLE else View.GONE
            applyMode(keep)
        })
        dirBox.addView(heading(t("اتجاه تقليب الصفحات")))
        dirBox.addView(toggles(listOf(t("من اليمين إلى اليسار"), t("من اليسار إلى اليمين")), if (pagesRtl) 0 else 1) { i ->
            pagesRtl = i == 0
            applyMode()
        })
        root.addView(dirBox)

        root.addView(heading(t("تقسيم الصفحات")))
        val splitGroup = toggles(listOf(t("مصحف الملك فهد"), t("حسب الشاشة")), if (madaniPages) 0 else 1) { i ->
            val keep = readingPoint()
            val line = if (pageMode) null else scrollPoint()
            madaniPages = i == 0
            sizeSlider.isEnabled = !fixedSize
            updateQuickFontSize()
            pendingScroll = line
            applyMode(keep)
        }
        root.addView(splitGroup)

        root.addView(heading(t("تباعد الأسطر")))
        root.addView(toggles(listOf(t("متقارب"), t("عادي"), t("واسع")), lineGap.coerceIn(0, 2)) { i ->
            val keep = readingPoint()
            val line = if (pageMode) null else scrollPoint()
            lineGap = i
            applyLineGap(keep, line)
        })

        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(16), 0, 0)
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(ctx).apply {
                    text = t("صفحة ورقية")
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(MaterialSwitch(ctx).apply {
                contentDescription = t("صفحة ورقية")
                isChecked = paper
                setOnCheckedChangeListener { _, v ->
                    paper = v
                    applyPaper()
                }
            })
        })
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(16), 0, 0)
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(ctx).apply {
                    text = t("شريط التنقل السريع")
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(MaterialSwitch(ctx).apply {
                contentDescription = t("شريط التنقل السريع")
                isChecked = scrubberOn
                setOnCheckedChangeListener { _, v ->
                    scrubberOn = v
                    placeScrubber()
                    refitScrollText()
                    pager.adapter?.notifyDataSetChanged()
                }
            })
        })
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(16), 0, 0)
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(ctx).apply {
                    text = t("التكبير والتصغير بإصبعين")
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(MaterialSwitch(ctx).apply {
                contentDescription = t("التكبير والتصغير بإصبعين")
                isChecked = pinchOn
                setOnCheckedChangeListener { _, v -> pinchOn = v }
            })
        })
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(16), 0, 0)
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(ctx).apply {
                    text = t("تتبّع القارئ أثناء الاستماع")
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                })
                addView(TextView(ctx).apply {
                    text = t("ينتقل المصحف إلى الآية التي يقرؤها القارئ، ويقلب الصفحة معه")
                    setTextAppearance(R.style.Text_BodySmall)
                    setTextColor(ctx.getColor(R.color.on_surface_variant))
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(MaterialSwitch(ctx).apply {
                contentDescription = t("تتبّع القارئ أثناء الاستماع")
                isChecked = followRecitation
                setOnCheckedChangeListener { _, v -> followRecitation = v }
            })
        })
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(16), 0, 0)
            // The title opens what each colour means.
            addView(TextView(ctx).apply {
                text = t("ألوان التجويد")
                setTextAppearance(R.style.Text_TitleMedium)
                setTextColor(ctx.getColor(R.color.on_surface))
                val info = ctx.getDrawable(R.drawable.ic_info)?.mutate()?.apply {
                    setTint(ctx.getColor(R.color.primary))
                    setBounds(0, 0, dp(18), dp(18))
                }
                setCompoundDrawablesRelative(null, null, info, null)
                compoundDrawablePadding = dp(8)
                minHeight = dp(40)
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                background = ctx.getDrawable(android.R.drawable.list_selector_background)
                contentDescription = t("ألوان التجويد: اضغط لمعرفة معنى كل لون")
                setOnClickListener { tajweedGuideDialog() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(android.widget.Space(ctx), LinearLayout.LayoutParams(0, 1, 1f))
            addView(MaterialSwitch(ctx).apply {
                contentDescription = t("ألوان التجويد")
                isChecked = tajweed
                setOnCheckedChangeListener { _, v ->
                    tajweed = v
                    rebindAll()
                    updateGuideBar()
                }
            })
        })
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(ctx).apply {
                    text = t("دليل الألوان أسفل الصفحة")
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(MaterialSwitch(ctx).apply {
                contentDescription = t("دليل الألوان أسفل الصفحة")
                isChecked = tajweedGuide
                setOnCheckedChangeListener { _, v ->
                    tajweedGuide = v
                    updateGuideBar()
                }
            })
        })

        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(16), 0, 0)
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(ctx).apply {
                    text = t("وضع الحفظ")
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(MaterialSwitch(ctx).apply {
                contentDescription = t("وضع الحفظ")
                isChecked = memorize
                setOnCheckedChangeListener { _, v ->
                    memorize = v
                    revealed.clear()
                    rebindAll()
                    updateWird()
                }
            })
        })

        val today = PrayerRepo.today(ctx)
        section(t("خطة الختمة")) {
            // Today's wird: what it is and how far it has gone.
            addView(sectionAction(t("مراجعة اليوم"), R.drawable.ic_list_check) {
                wirdReview(over = sheet)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
            // Where the wird starts: the first page unless picked; changing it restarts the plan from there.
            lateinit var startButton: MaterialButton
            lateinit var afterChange: () -> Unit
            startButton = sectionAction(
                t("بداية الورد: {0}", startLabel(Khatma.from(ctx))), R.drawable.ic_nav_quran,
            ) {
                // Over the options: saving keeps them open, cancelling leaves everything as it was.
                askWirdStart { page ->
                    confirmNewKhatma {
                        Khatma.setFrom(ctx, page, today)
                        AlertScheduler.scheduleNext(ctx)
                        updateWird()
                        startButton.text = t("بداية الورد: {0}", startLabel(page))
                        afterChange()
                        toast(t("يبدأ الورد من {0}", startLabel(page)))
                    }
                }
            }
            addView(startButton)
            // One choice: a week, a month (one tap each), or a number of one's own.
            addView(hint(t("مدة الختمة:")).apply { setPadding(0, dp(12), 0, dp(4)) })
            val per = Khatma.perDay(ctx)
            val active = Khatma.active(ctx)
            val quick = listOf(7 to t("أسبوع"), 30 to t("شهر"))
            fun quickNow() = if (Khatma.active(ctx) && Khatma.perDay(ctx) == 0) quick.indexOfFirst { it.first == Khatma.days(ctx) } else -1
            val quickIndex = quickNow()
            val custom = active && quickIndex < 0
            // Days or pages a day, the number, and what it comes to: shown only with «مخصص».
            val customBox = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (custom) View.VISIBLE else View.GONE
            }
            lateinit var startPlan: MaterialButton
            fun startQuick(i: Int) {
                val (days, label) = quick[i]
                Khatma.start(ctx, days, today)
                AlertScheduler.scheduleNext(ctx)
                updateWird()
                afterChange()
                val from = startLabel(Khatma.from(ctx))
                val length = Khatma.days(ctx)
                toast(when {
                    length == days -> t("بدأت ختمة في {0}: من {1}", label, from)
                    // Fewer pages left than the days chosen: a page a day.
                    countsFew(length) -> t("بدأت ختمة: صفحة واحدة يومياً من {0}، تنتهي في {1} أيام", from, length)
                    else -> t("بدأت ختمة: صفحة واحدة يومياً من {0}، تنتهي في {1} يوم", from, length)
                })
            }
            lateinit var lengthGroup: ChoiceBar
            var reverting = false
            var justChosen = false
            lengthGroup = toggles(quick.map { it.second } + t("مخصص"), if (custom) 2 else quickIndex) { i ->
                customBox.visibility = if (i == 2) View.VISIBLE else View.GONE
                startPlan.visibility = customBox.visibility
                if (i == quickIndex && !reverting) justChosen = true
                if (i < 2 && !reverting) confirmNewKhatma(onNo = {
                    // Back to the plan as it is.
                    reverting = true
                    lengthGroup.check(lengthGroup.getChildAt(quickNow().takeIf { it >= 0 } ?: 2).id)
                    reverting = false
                }) { startQuick(i) }
            }.apply {
                // Nothing chosen while there is no plan; a chosen length can be tapped again to restart.
                if (quickIndex >= 0) getChildAt(quickIndex)?.setOnClickListener {
                    // The tap that chose it has already asked.
                    if (!justChosen && quickNow() == quickIndex) confirmNewKhatma { startQuick(quickIndex) }
                    justChosen = false
                }
            }
            addView(lengthGroup)
            addView(customBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })

            fun remaining() = Khatma.PAGES - Khatma.from(ctx)
            // At least a page a day: more days than pages left would repeat the last page.
            fun dayRange() = 1..Khatma.maxDays(Khatma.from(ctx))
            var byPages = per > 0
            val result = hint("").apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            }
            lateinit var step: Stepper
            fun describe() {
                val n = step.value
                result.text = if (byPages) {
                    val days = Khatma.daysFor(n, Khatma.from(ctx))
                    if (countsFew(days)) t("تختم بعد {0} أيام", QuranData.arabicDigits(days)) else t("تختم بعد {0} يوم", QuranData.arabicDigits(days))
                } else {
                    val pages = kotlin.math.ceil(remaining() / n.toDouble()).toInt()
                    if (countsFew(pages)) t("حوالي {0} صفحات كل يوم", QuranData.arabicDigits(pages)) else t("حوالي {0} صفحة كل يوم", QuranData.arabicDigits(pages))
                }
            }
            step = Stepper(
                ctx,
                if (byPages) per else if (custom) Khatma.days(ctx) else 20,
                if (byPages) 1..Khatma.PAGES else dayRange(),
            ) { describe() }
            fun showRange() {
                step.range = if (byPages) 1..Khatma.PAGES else dayRange()
            }
            customBox.addView(toggles(listOf(t("عدد الأيام"), t("صفحات كل يوم")), if (byPages) 1 else 0) { i ->
                byPages = i == 1
                showRange()
                step.set(20)
            })
            customBox.addView(step.view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
            customBox.addView(result)
            describe()
            startPlan = MaterialButton(ctx).apply {
                visibility = customBox.visibility
                text = if (custom) t("حفظ التعديل") else t("ابدأ الختمة")
                minHeight = dp(48)
                setOnClickListener {
                    confirmNewKhatma {
                        val n = step.value
                        if (byPages) Khatma.startPerDay(ctx, n, today) else Khatma.start(ctx, n, today)
                        AlertScheduler.scheduleNext(ctx)
                        updateWird()
                        afterChange()
                        text = t("حفظ التعديل")
                        val perDay = Khatma.perDay(ctx).takeIf { it > 0 } ?: kotlin.math.ceil(remaining() / n.toDouble()).toInt()
                        val days = Khatma.days(ctx)
                        val from = startLabel(Khatma.from(ctx))
                        toast(when {
                            perDay == 1 && countsFew(days) -> t("بدأت ختمة: صفحة واحدة يومياً من {0}، تنتهي في {1} أيام", from, days)
                            perDay == 1 -> t("بدأت ختمة: صفحة واحدة يومياً من {0}، تنتهي في {1} يوم", from, days)
                            countsFew(perDay) && countsFew(days) -> t("بدأت ختمة: {0} صفحات يومياً من {1}، تنتهي في {2} أيام", perDay, from, days)
                            countsFew(perDay) -> t("بدأت ختمة: {0} صفحات يومياً من {1}، تنتهي في {2} يوم", perDay, from, days)
                            countsFew(days) -> t("بدأت ختمة: {0} صفحة يومياً من {1}، تنتهي في {2} أيام", perDay, from, days)
                            else -> t("بدأت ختمة: {0} صفحة يومياً من {1}، تنتهي في {2} يوم", perDay, from, days)
                        })
                    }
                }
            }
            addView(startPlan, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
            val stopPlan = sectionAction(t("إيقاف الخطة"), R.drawable.ic_pause) {
                Khatma.stop(ctx)
                AlertScheduler.scheduleNext(ctx)
                updateWird()
                lengthGroup.clearChecked()
                customBox.visibility = View.GONE
                startPlan.visibility = View.GONE
                startPlan.text = t("ابدأ الختمة")
                afterChange()
                toast(t("توقفت خطة الختمة"))
            }
            addView(stopPlan, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
            // After any change here: the numbers follow the new start, «stop» only with a plan.
            afterChange = {
                describe()
                showRange()
                stopPlan.visibility = if (Khatma.active(ctx)) View.VISIBLE else View.GONE
            }
            afterChange()
        }

        // Memorising: repeat a range, mark what is memorised, test it, review it a little each day.
        val memorised = Hifz.suras(ctx)
        val memorisedJuz = Hifz.juzs(ctx)
        val known = Hifz.pages(ctx).size
        section(t("الحفظ"), {
            if (memorisedJuz.isNotEmpty())
                (when {
                countsFew(memorisedJuz.size) && countsFew(known) -> t("محفوظك: {0} أجزاء · {1} صفحات", QuranData.arabicDigits(memorisedJuz.size), QuranData.arabicDigits(known))
                countsFew(memorisedJuz.size) -> t("محفوظك: {0} أجزاء · {1} صفحة", QuranData.arabicDigits(memorisedJuz.size), QuranData.arabicDigits(known))
                countsFew(known) -> t("محفوظك: {0} جزء · {1} صفحات", QuranData.arabicDigits(memorisedJuz.size), QuranData.arabicDigits(known))
                else -> t("محفوظك: {0} جزء · {1} صفحة", QuranData.arabicDigits(memorisedJuz.size), QuranData.arabicDigits(known))
            })
            else if (memorised.isEmpty()) t("حدّد السور اللي تحفظها، وكرّر المقطع اللي تحفظه الحين، واختبر نفسك وراجع كل يوم.")
            else (when {
                countsFew(memorised.size) && countsFew(known) -> t("محفوظك: {0} سور · {1} صفحات", QuranData.arabicDigits(memorised.size), QuranData.arabicDigits(known))
                countsFew(memorised.size) -> t("محفوظك: {0} سور · {1} صفحة", QuranData.arabicDigits(memorised.size), QuranData.arabicDigits(known))
                countsFew(known) -> t("محفوظك: {0} سورة · {1} صفحات", QuranData.arabicDigits(memorised.size), QuranData.arabicDigits(known))
                else -> t("محفوظك: {0} سورة · {1} صفحة", QuranData.arabicDigits(memorised.size), QuranData.arabicDigits(known))
            })
        }) {
            fun action(label: String, icon: Int, top: Int = 8, onClick: () -> Unit) =
                addView(sectionAction(label, icon) { sheet.dismiss(); onClick() },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) })
            action(t("تكرار مقطع للحفظ"), R.drawable.ic_repeat, top = 0) { askHifzRepeat(selectedAyah.takeIf { it >= 0 } ?: currentAyah()) }
            action(t("السور المحفوظة"), R.drawable.ic_list_check) { askMemorised() }
            action(t("اختبرني"), R.drawable.ic_lightbulb) { hifzTest() }
            action(t("مراجعة المحفوظ"), R.drawable.ic_nav_quran) { hifzReview() }
        }

        section(t("فواصل الآيات")) {
            addView(sectionAction(t("اختيار شكل الفاصلة"), R.drawable.ic_palette) {
                sheet.dismiss()
                chooseMarkStyle()
            })
        }

        section(t("القارئ")) {
            addView(sectionAction(QuranAudio.reciter(ctx).name, R.drawable.ic_headphones) {
                sheet.dismiss()
                chooseReciter()
            })
            addView(sectionAction(t("تحميل التلاوة على الجوال (بدون إنترنت)"), R.drawable.ic_download) {
                sheet.dismiss()
                manageDownloads()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            })
            addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(ctx).apply {
                        text = t("تشغيل متواصل")
                        setTextAppearance(R.style.Text_TitleMedium)
                        setTextColor(ctx.getColor(R.color.on_surface))
                    })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(12)
                })
                addView(MaterialSwitch(ctx).apply {
                    contentDescription = t("تشغيل متواصل")
                    isChecked = QuranAudio.continuous(ctx)
                    setOnCheckedChangeListener { _, v -> setContinuous(v) }
                })
            })
        }
        // How much is read: four numbers side by side.
        section(t("قراءتك")) {
            val s = ReadingLog.summary(ctx, today)
            addView(LinearLayout(ctx).apply {
                fun stat(value: Int, caption: String, more: String = "") = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    contentDescription = "$caption: $value$more"
                    addView(TextView(ctx).apply {
                        text = QuranData.arabicDigits(value) + more
                        setTextAppearance(R.style.Text_TitleLarge)
                        setTextColor(ctx.getColor(R.color.primary))
                        gravity = Gravity.CENTER
                    })
                    addView(hint(caption).apply { gravity = Gravity.CENTER })
                }
                for ((v, c, more) in listOf(
                    Triple(s.today, t("صفحة اليوم"), ""),
                    Triple(s.week, t("صفحة هالأسبوع"), ""),
                    Triple(s.streak, t("يوم متتالي"), ReadingLog.more(s.streak)),
                    Triple(s.khatmas, t("ختمة"), ""),
                )) addView(stat(v, c, more), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
        }

        val scroll = androidx.core.widget.NestedScrollView(ctx).apply { addView(root) }
        sheet.setContentView(scroll)
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        sheet.show()
        own(sheet)
        // Straight to the khatma plan, its title at the top.
        if (atPlan) planCard?.let { card ->
            // Once the sheet is fully open and laid out, so the plan's title lands at the very top.
            fun land() = scroll.scrollTo(0, (card.top - dp(4)).coerceAtLeast(0))
            scroll.postDelayed({ land() }, 120)
            scroll.postDelayed({ land() }, 420)
        }
    }

    // ---- downloading reciters for offline listening ----

    private fun manageDownloads() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(20), dp(4), dp(20), 0)
        }
        box.addView(TextView(ctx).apply {
            text = t("يُحمَّل المصحف كاملاً بصوت القارئ (٦٢٣٦ آية، حوالي ٥٠٠ ميجا إلى ١٫٢ جيجا) ليعمل بدون إنترنت. يُفضّل التحميل على الواي فاي، ويكمل من حيث توقف.")
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(0, 0, 0, dp(8))
        })
        val rows = QuranAudio.RECITERS.map { r ->
            val status = TextView(ctx).apply {
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(ctx.getColor(R.color.on_surface_variant))
            }
            val action = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                minWidth = 0
                setPadding(dp(12), 0, dp(12), 0)
            }
            box.addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(ctx).apply {
                        text = r.name
                        setTextAppearance(R.style.Text_TitleMedium)
                        setTextColor(ctx.getColor(R.color.on_surface))
                    })
                    addView(status)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(action)
            })
            Triple(r, status, action)
        }
        // Each reciter's files are counted once, in the background; the rows read the counts.
        val counting = java.util.concurrent.atomic.AtomicBoolean(false)
        lateinit var renderAll: (ReciterDownloads.State?) -> Unit
        fun countInBackground() {
            if (!counting.compareAndSet(false, true)) return
            val app = ctx.applicationContext
            Thread {
                QuranAudio.RECITERS.forEach { ReciterDownloads.local(app, it) }
                counting.set(false)
                android.os.Handler(android.os.Looper.getMainLooper()).post { renderAll(ReciterDownloads.state) }
            }.start()
        }
        fun render(state: ReciterDownloads.State?) {
            if (!isAdded) return
            rows.forEach { (r, status, action) ->
                val running = state?.running == true && state.reciter == r.key
                val local = if (running) null else ReciterDownloads.cachedLocal(r)
                val busyOther = state?.running == true && state.reciter != r.key
                if (!running && local == null) {
                    // Not counted yet: a moment, while the folder is read.
                    status.text = "…"
                    action.isEnabled = false
                    countInBackground()
                    return@forEach
                }
                val count = if (running) state!!.done else local!!.count
                // Complete only once a finished download has checked every file.
                val complete = !running && ReciterDownloads.isCompleteCached(ctx, r) == true
                val stopped = if (state?.reciter == r.key && !running) state.error else ReciterDownloads.lastMessage(ctx, r)
                status.text = when {
                    running -> t("جارٍ التحميل… {0}٪", count * 100 / ReciterDownloads.TOTAL)
                    complete -> t("على الجوال · {0}", ReciterDownloads.sizeText(local!!.bytes))
                    stopped != null -> stopped
                    count > 0 -> t("محمّل {0}٪", count * 100 / ReciterDownloads.TOTAL)
                    else -> t("غير محمّل")
                }
                action.isEnabled = !busyOther
                action.text = when {
                    running -> t("إيقاف")
                    complete -> t("حذف")
                    count > 0 -> t("متابعة التحميل")
                    else -> t("تحميل")
                }
                action.setOnClickListener {
                    when {
                        running -> ReciterDownloads.stop(ctx)
                        complete -> MaterialAlertDialogBuilder(ctx)
                            .setTitle(t("حذف تلاوة {0} من الجوال؟", r.name))
                            .setMessage(t("تبقى التلاوة متاحة عبر الإنترنت."))
                            .setPositiveButton(t("حذف")) { _, _ ->
                                // Thousands of files: deleted in the background, the row waits.
                                status.text = "…"
                                action.isEnabled = false
                                val app = ctx.applicationContext
                                Thread {
                                    ReciterDownloads.delete(app, r)
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        renderAll(ReciterDownloads.state)
                                        updateReciterViews()
                                        // What is queued still points at the files: it goes on online.
                                        if (isAdded) requeue(r, r)
                                    }
                                }.start()
                            }
                            .setNegativeButton(t("إلغاء"), null)
                            .show().also(::own)
                        else -> (activity as? MainActivity)?.requestNotifications {
                            ReciterDownloads.start(ctx, r)
                        }
                    }
                }
            }
        }
        renderAll = ::render
        val listener: (ReciterDownloads.State?) -> Unit = {
            render(it)
            if (it?.running == false) updateReciterViews()
        }
        ReciterDownloads.listen(listener)
        render(ReciterDownloads.state)
        downloadsDialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(t("تحميل التلاوات"))
            .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
            .setNegativeButton(t("إغلاق"), null)
            .setOnDismissListener { ReciterDownloads.unlisten(listener) }
            .show().also(::own)
    }

    /** Closed with the view: going away with its window, it would never stop listening. */
    private var downloadsDialog: android.app.Dialog? = null

    // ---- bookmarks: as many named places as wanted ----

    private class Mark(var name: String, var ayah: Int, var pos: Int, var offset: Int)

    /** Ayahs with a bookmark (a ribbon on their end mark), and one briefly flashed after a jump. */
    private var markedAyahs: Set<Int> = emptySet()
    private var flashAyah = -1
    /** The ayah tapped (its actions show at the bottom), and the one being recited. */
    private var selectedAyah = -1
    private var playingAyah = -1
    private fun tint(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)
    private val flashColor get() = tint(requireContext().getColor(R.color.primary), 0x4D)
    private val selectColor get() = tint(requireContext().getColor(R.color.primary), 0x47)
    /** Teal: the design system keeps it for «now» — the ayah being recited. */
    private val playColor get() = tint(requireContext().getColor(R.color.zellige), 0x38)

    /** What each tajweed colour in the mushaf stands for: the colour, its rule and a short word on it. */
    private fun tajweedGuideDialog() {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val font = runCatching { ResourcesCompat.getFont(ctx, R.font.kfgqpc_hafs) }.getOrNull()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(20), dp(4), dp(20), dp(8))
        }
        box.addView(TextView(ctx).apply {
            text = t("كل لون في المصحف يدلّ على حكم من أحكام التجويد:")
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(0, 0, 0, dp(8))
        })
        for (r in Tajweed.rules) {
            box.addView(MaterialCardView(ctx).apply {
                setCardBackgroundColor(ctx.getColor(R.color.surface))
                strokeColor = ctx.getColor(R.color.outline)
                strokeWidth = dp(1)
                radius = dp(16).toFloat()
                cardElevation = 0f
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    // The colour as it shows on the page.
                    addView(View(ctx).apply {
                        background = Shapes.cut(ctx, Shapes.SMALL, r.color)
                    }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { topMargin = dp(3); marginEnd = dp(12) })
                    addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(TextView(ctx).apply {
                            text = r.name
                            setTextAppearance(R.style.Text_TitleMedium)
                            setTextColor(r.color)
                            typeface = Typeface.create(typeface, Typeface.BOLD)
                        })
                        addView(TextView(ctx).apply {
                            text = r.label
                            setTextAppearance(R.style.Text_LabelMedium)
                            setTextColor(ctx.getColor(R.color.on_surface))
                            setPadding(0, dp(2), 0, dp(4))
                        })
                        addView(TextView(ctx).apply {
                            text = r.explain
                            setTextAppearance(R.style.Text_BodySmall)
                            setTextColor(ctx.getColor(R.color.on_surface_variant))
                            setLineSpacing(0f, 1.15f)
                        })
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            })
        }
        box.addView(TextView(ctx).apply {
            text = t("مواضع الأحكام من مشروع quran-tajweed (رخصة CC BY).")
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(0, dp(12), 0, 0)
        })
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("دليل ألوان التجويد"))
            .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
            .setPositiveButton(t("إغلاق"), null)
            .show().also(::own)
    }

    /**
     * Under the mushaf in full screen, as in a printed tajweed mushaf: a thin bordered strip of two
     * rows, each colour with a few words.
     */
    private fun tajweedStrip(ctx: Context, d: Float): View {
        val rules = Tajweed.rules
        val strip = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding((10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ctx.getColor(R.color.surface))
                setStroke((1 * d).toInt().coerceAtLeast(1), ctx.getColor(R.color.outline))
            }
        }
        for (row in rules.chunked(4)) {
            val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until 4) {
                val r = row.getOrNull(i)
                line.addView(TextView(ctx).apply {
                    if (r != null) {
                        text = r.short
                        setTextAppearance(R.style.Text_LabelSmall)
                        setTextColor(ctx.getColor(R.color.on_surface))
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        compoundDrawablePadding = (4 * d).toInt()
                        val dot = Shapes.cut(ctx, Shapes.SMALL * 0.6f, r.color).apply { setBounds(0, 0, (9 * d).toInt(), (9 * d).toInt()) }
                        setCompoundDrawablesRelative(dot, null, null, null)
                        setPadding(0, (2 * d).toInt(), 0, (2 * d).toInt())
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            strip.addView(line)
        }
        return strip
    }

    private fun refreshMarks() {
        markedAyahs = loadMarks().map { it.ayah }.toSet()
        rebindAll()
    }

    private fun rebindAll() {
        list.adapter?.notifyDataSetChanged()
        if (pageMode) updateReaderPages()
        if (requestedLayout == null) pager.adapter?.notifyDataSetChanged()
    }

    /** Redraws the text holding ayah [a]. */
    private fun refreshAyah(a: Int) {
        if (a !in 0..6235 || items.isEmpty()) return
        if (pageMode) {
            if (readerPages.isEmpty()) return
            val first = pageFor(QuranReadingPoint(a))
            val last = pageFor(QuranReadingPoint(a, Int.MAX_VALUE))
            pager.adapter?.notifyItemRangeChanged(posOf(first), posOf(last) - posOf(first) + 1)
        } else list.adapter?.notifyItemChanged(itemOfAyah[a])
    }

    /** The text view showing ayah [a] if it is on screen. */
    private fun textViewOf(a: Int): TextView? {
        if (pageMode) {
            val holder = pager.findViewHolderForAdapterPosition(posOf(currentPage())) as? ReaderPageHolder ?: return null
            for (box in holder.contents) for (i in 0 until box.childCount) {
                val v = box.getChildAt(i)
                val range = v.getTag(R.id.tag_ayahs) as? IntRange ?: continue
                if (a in range) return v as? TextView
            }
            return null
        }
        return manager.findViewByPosition(itemOfAyah[a]) as? TextView
    }

    /** Whether ayah [a]'s line is on screen. */
    private fun isOnScreen(a: Int): Boolean {
        if (pageMode) return textViewOf(a) != null
        val tv = textViewOf(a) ?: return false
        val lay = tv.layout ?: return false
        val start = (tv.getTag(R.id.tag_starts) as? Map<*, *>)?.get(a) as? Int ?: return false
        val y = lay.getLineTop(lay.getLineForOffset(start)) + tv.totalPaddingTop
        val loc = IntArray(2)
        tv.getLocationOnScreen(loc)
        val box = IntArray(2)
        list.getLocationOnScreen(box)
        val top = loc[1] + y
        return top >= box[1] && top <= box[1] + list.height - (180 * resources.displayMetrics.density)
    }

    /** Scrolls so ayah [a] is near the top, and flashes it. */
    private fun goToAyah(a: Int, flash: Boolean = true) {
        if (items.isEmpty()) return
        pendingScroll = null  // another place now
        if (flash) {
            flashAyah = a
            refreshAyah(a)
        }
        if (pageMode) {
            goToReaderPoint(QuranReadingPoint(a))
        } else {
            val pos = if (a == QuranData.suras[QuranData.suraOf(a)].start) headerPos[QuranData.suraOf(a)] else itemOfAyah[a]
            manager.scrollToPositionWithOffset(pos, 0)
            list.post {
                val tv = manager.findViewByPosition(itemOfAyah[a]) as? TextView
                val lay = tv?.layout
                val start = (tv?.getTag(R.id.tag_starts) as? Map<*, *>)?.get(a) as? Int
                if (tv != null && lay != null && start != null && pos == itemOfAyah[a]) {
                    val y = lay.getLineTop(lay.getLineForOffset(start)) + tv.totalPaddingTop
                    list.scrollBy(0, y - (12 * resources.displayMetrics.density).toInt())
                }
                syncPosition()
            }
        }
        if (flash) {
            list.postDelayed({
                if (flashAyah == a && isAdded) {
                    flashAyah = -1
                    refreshAyah(a)
                }
            }, 2500)
        }
    }

    private fun ayahLabel(a: Int): String {
        val s = QuranData.suraOf(a)
        return t("سورة {0} · الآية {1}", QuranData.suras[s].name, QuranData.arabicDigits(a - QuranData.suras[s].start + 1))
    }

    // ---- the selected ayah ----

    private lateinit var ayahBar: MaterialCardView
    private lateinit var ayahSection: View
    private lateinit var ayahLabelView: TextView
    private var similarSheet: BottomSheetDialog? = null

    /** The windows this screen opened: they close with it, as what they do needs it (another page opened from a widget leaves them up before Android 10). */
    private val ownDialogs = mutableListOf<android.app.Dialog>()

    private fun own(dialog: android.app.Dialog) {
        ownDialogs.removeAll { !it.isShowing }
        ownDialogs += dialog
    }

    private fun setupAyahBar(view: View) {
        ayahBar = view.findViewById(R.id.ayahBar)
        // The panel floats over the page (updateReaderBottomSpace); a handle on top drags it.
        ayahSection = view.findViewById(R.id.ayahSection)
        ayahLabelView = view.findViewById(R.id.ayahLabel)
        val drag = panelDrag()
        val ctx = requireContext()
        val panel = ayahBar.parent as View
        // Its size (kept) from the four corners: width and height together, from 60% up to the
        // original, centred with its bottom where it is.
        panel.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            v.pivotX = v.width / 2f
            v.pivotY = v.height.toFloat()
        }
        applyPanelSize(panelSize())
        val cardColour = { ayahBar.cardBackgroundColor.defaultColor }
        val content = ayahBar.getChildAt(0) as LinearLayout
        // «—» tucks the panel away (the recitation and the selection go on; «إرجاع» brings it
        // back); «×» closes it and ends the selection, until the next ayah is chosen.
        fun windowButtons() = FloatControls.windowButtons(ctx, (30 * d).toInt(),
            onMinimize = {
                panelClosed = true
                updatePanel()
            },
            onClose = {
                panelDismissed = true
                select(-1)
            },
        ).also(panelWindowButtons::add)
        // With an ayah chosen, the buttons sit in its row (one line: arrows, the ayah, «— ×»);
        // with only the player showing, in a short row of their own on top.
        val ayahRow = ayahLabelView.parent as LinearLayout
        ayahRow.addView(windowButtons(), ayahRow.indexOfChild(view.findViewById(R.id.ayahClose)),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (30 * d).toInt()).apply { marginStart = (4 * d).toInt() })
        panelTopRow = FrameLayout(ctx).apply {
            contentDescription = t("اسحب لتحريك اللوحة")
            addView(View(context).apply {
                setBackgroundColor(context.getColor(R.color.outline))
            }, FrameLayout.LayoutParams((36 * d).toInt(), (4 * d).toInt(), Gravity.CENTER))
            addView(windowButtons(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (30 * d).toInt(), Gravity.END or Gravity.CENTER_VERTICAL)
                .apply { marginEnd = (14 * d).toInt() })
            setOnTouchListener(drag)
        }
        content.addView(panelTopRow, 0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (30 * d).toInt()))
        // The reciter and «متواصل» closer under the actions, so the panel is shorter.
        (view.findViewById<View>(R.id.ayahReciter).parent as View).let { row ->
            (row.layoutParams as ViewGroup.MarginLayoutParams).topMargin = 0
        }
        view.findViewById<MaterialButton>(R.id.ayahReciter).apply {
            insetTop = 0
            insetBottom = 0
            minHeight = (36 * d).toInt()
            minimumHeight = (36 * d).toInt()
        }
        view.findViewById<MaterialSwitch>(R.id.ayahContinuous).apply {
            minHeight = 0
            minimumHeight = 0
        }
        // Compact: less padding, shorter rows, each action's name on one line.
        content.setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (2 * d).toInt())
        for (id in intArrayOf(R.id.ayahPrev, R.id.ayahNext)) view.findViewById<MaterialButton>(id).apply {
            insetTop = 0
            insetBottom = 0
            minHeight = (36 * d).toInt()
            minimumHeight = (36 * d).toInt()
        }
        for (id in intArrayOf(R.id.ayahPlay, R.id.ayahTafsir, R.id.ayahCompare, R.id.ayahMark, R.id.ayahCopy)) {
            view.findViewById<MaterialButton>(id).apply {
                insetTop = (2 * d).toInt()
                insetBottom = (2 * d).toInt()
                minHeight = 0
                minimumHeight = 0
                setPadding(paddingLeft, (6 * d).toInt(), paddingRight, (6 * d).toInt())
                maxLines = 1
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, 8, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
        }
        // Over the content, taking only touches right at the corners.
        ayahBar.addView(FloatControls.corners(ctx, { panel }, { panelSize() }, PANEL_MIN, PANEL_MAX,
            inset = 2 * d,
            cut = { (ayahBar.radius - 2 * d).coerceAtLeast(3.5f * d) },
            color = { FloatControls.contrastOf(cardColour()) },
            base = cardColour,
            anchor = { 0.5f to 1f },
            bounds = {
                val area = panel.parent as View
                val at = IntArray(2).also { area.getLocationOnScreen(it) }
                android.graphics.Rect(at[0], at[1], at[0] + area.width, at[1] + area.height)
            },
            live = { now, _, _ -> applyPanelSize(now) },
            done = {
                FloatControls.setSize(ctx, PANEL_KEY, it)
                updateBottomSpace()
            },
            zone = 18 * d,
            // One handle only, at the top right.
            only = setOf(1)),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        panelRestore = FloatControls.restoreButton(panel.parent as ViewGroup, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, (16 * d).toInt()) {
            panelClosed = false
            updatePanel()
        }.also { (it.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = (72 * d).toInt() }
        ayahLabelView.setOnTouchListener(drag)
        // The panel's own «×» (beside «—») does this now.
        view.findViewById<View>(R.id.ayahClose).visibility = View.GONE
        view.findViewById<View>(R.id.ayahPrev).setOnClickListener { stepSelection(-1) }
        view.findViewById<View>(R.id.ayahNext).setOnClickListener { stepSelection(1) }
        view.findViewById<View>(R.id.ayahPlay).setOnClickListener { if (selectedAyah >= 0) playAyah(selectedAyah) }
        view.findViewById<View>(R.id.ayahTafsir).setOnClickListener { if (selectedAyah >= 0) openTafsir(selectedAyah) }
        view.findViewById<MaterialButton>(R.id.ayahCompare).apply {
            setOnClickListener { if (selectedAyah >= 0) showSimilar(selectedAyah) }
        }
        view.findViewById<View>(R.id.ayahMark).setOnClickListener { if (selectedAyah >= 0) ayahMenu(selectedAyah) }
        view.findViewById<View>(R.id.ayahCopy).setOnClickListener { if (selectedAyah >= 0) copyAyah(selectedAyah) }
        ayahReciter = view.findViewById(R.id.ayahReciter)
        ayahReciter.setOnClickListener { chooseReciter() }
        ayahContinuous = view.findViewById(R.id.ayahContinuous)
        ayahContinuous.setOnCheckedChangeListener { _, v -> if (!syncingContinuous) setContinuous(v) }
        updateReciterViews()
    }

    private lateinit var ayahReciter: MaterialButton
    private lateinit var ayahContinuous: MaterialSwitch
    private var syncingContinuous = false

    /** The reciter, and whether playing goes on after the chosen ayah, shown where they're used. */
    private fun updateReciterViews() {
        val ctx = context ?: return
        val r = QuranAudio.reciter(ctx)
        val local = completeCounted(listOf(r)) { updateReciterViews() }.first()
        ayahReciter.text = r.name + if (local) t(" · على الجوال") else ""
        ayahReciter.contentDescription = "${ctx.getString(R.string.ui_077)}: ${ayahReciter.text}"
        syncingContinuous = true
        ayahContinuous.isChecked = QuranAudio.continuous(ctx)
        syncingContinuous = false
        if (::playerContinuous.isInitialized) {
            val on = QuranAudio.continuous(ctx)
            playerContinuous.alpha = if (on) 1f else 0.45f
            playerContinuous.contentDescription = if (on) t("التشغيل المتواصل: يعمل") else t("التشغيل المتواصل: موقوف")
        }
    }

    /** Reciters whose files are being counted off the main thread (each once while this screen lives). */
    private val reciterCounts = HashSet<String>()

    /**
     * Whether each of [reciters] is wholly on the phone, from what is already counted — the folder
     * (thousands of files) is never read on the main thread. Those not counted yet read as not on
     * the phone for now; they are counted in the background, then [recount] runs on the main thread.
     */
    private fun completeCounted(reciters: List<QuranAudio.Reciter>, recount: () -> Unit): List<Boolean> {
        val ctx = context ?: return reciters.map { false }
        val known = reciters.map { ReciterDownloads.isCompleteCached(ctx, it) }
        val toCount = reciters.filterIndexed { i, r -> known[i] == null && reciterCounts.add(r.key) }
        if (toCount.isNotEmpty()) {
            val app = ctx.applicationContext
            Thread {
                toCount.forEach { runCatching { ReciterDownloads.local(app, it) } }
                mainHandler.post { if (isAdded && view != null) recount() }
            }.apply { isDaemon = true }.start()
        }
        return known.map { it == true }
    }

    /** Choose the reciter (from the selected ayah or the player); a playing ayah switches voice. */
    private fun chooseReciter() {
        val ctx = requireContext()
        // A reciter not counted yet: counted first (off the main thread), then the list opens.
        if (QuranAudio.RECITERS.any { ReciterDownloads.isCompleteCached(ctx, it) == null && it.key !in reciterCounts }) {
            completeCounted(QuranAudio.RECITERS) { chooseReciter() }
            return
        }
        val current = QuranAudio.reciter(ctx)
        val names = QuranAudio.RECITERS.map { r ->
            r.name + if (ReciterDownloads.isCompleteCached(ctx, r) == true) t("  ✓ على الجوال") else ""
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("القارئ"))
            .setSingleChoiceItems(names.toTypedArray(), QuranAudio.RECITERS.indexOf(current)) { d, i ->
                d.dismiss()
                QuranAudio.setReciter(ctx, QuranAudio.RECITERS[i].key)
                updateReciterViews()
                switchReciter()
            }
            .setNeutralButton(t("تحميل القرّاء")) { _, _ -> manageDownloads() }
            .setNegativeButton(t("إلغاء"), null)
            .show().also(::own)
    }

    /** Takes what is queued after the current ayah off (after a basmala: after the ayah it opens). */
    private fun stopAfterThisAyah(c: androidx.media3.common.Player) {
        val basmala = c.currentMediaItem?.let { QuranAudio.parse(it.mediaId) }?.let { it.ayah < 0 } == true
        val after = c.currentMediaItemIndex + if (basmala) 2 else 1
        if (after < c.mediaItemCount) c.removeMediaItems(after, c.mediaItemCount)
    }

    /**
     * Continuous on: what follows the current ayah (to the surah's end) is added to the queue.
     * Off: the queue stops after the ayah being read.
     */
    private fun setContinuous(on: Boolean) {
        val ctx = requireContext()
        QuranAudio.setContinuous(ctx, on)
        updateReciterViews()
        toast(if (on) t("تشغيل متواصل") else t("يتوقف بعد الآية الحالية"))
        val c = controller ?: return
        if (c.mediaItemCount == 0 || QuranAudio.repeat(ctx) == QuranAudio.REPEAT_SURAH) return
        // A memorisation repeat is its own queue: «continuous» neither cuts it short nor adds to it.
        if (HifzQueue.planOf(c.currentMediaItem) != null) return
        if (!on) {
            stopAfterThisAyah(c)
        } else {
            // On to the surah's end from the last queued item (from a basmala: from its first ayah).
            val last = QuranAudio.parse(c.getMediaItemAt(c.mediaItemCount - 1).mediaId) ?: return
            val sura = if (last.ayah < 0) last.basmalaOf - 1 else QuranData.suraOf(last.ayah)
            val rest = QuranAudio.rest(last, QuranData.suras[sura].start, QuranAudio.lastAyahOf(sura))
            if (rest.isEmpty()) return
            val lastId = c.getMediaItemAt(c.mediaItemCount - 1).mediaId
            val app = ctx.applicationContext
            buildItems({ rest.map { QuranAudio.item(app, QuranAudio.ayahId(last.reciter, it)) } }) { p, items ->
                // Only onto the same queue end, while continuous is still on.
                if (!QuranAudio.continuous(app) || p.mediaItemCount == 0 ||
                    p.getMediaItemAt(p.mediaItemCount - 1).mediaId != lastId) return@buildItems
                p.addMediaItems(items)
            }
        }
    }

    /** Selects ayah [a] (-1 = none) and shows what can be done with it. */
    private fun select(choice: Int) {
        // In tabletop the panel below the hinge always holds an ayah: the first on screen.
        val a = if (choice < 0 && tabletop) currentAyah() else choice
        // A new choice brings a closed panel back.
        if (a >= 0) panelDismissed = false
        val old = selectedAyah
        selectedAyah = a
        if (old >= 0) refreshAyah(old)
        if (a >= 0) refreshAyah(a)
        ayahSection.visibility = if (a >= 0) View.VISIBLE else View.GONE
        if (a >= 0) {
            ayahLabelView.text = ayahLabel(a)
            view?.findViewById<MaterialButton>(R.id.ayahCompare)?.apply {
                isEnabled = QuranSimilarData.exampleFor(a) != null
                text = if (isEnabled) t("قارن") else t("لا توجد متشابهات")
                contentDescription = if (isEnabled) t("المتشابهات اللفظية") else text
            }
        }
        updatePanel()
        if (a >= 0) (ayahBar.parent as View).post { placePanelAwayFrom(a) }
    }

    private fun stepSelection(step: Int) {
        val to = selectedAyah + step
        if (selectedAyah < 0 || to !in 0..6235) return
        select(to)
        if (!isOnScreen(to)) goToAyah(to, flash = false)
    }

    private fun openTafsir(a: Int) {
        own(TafsirSheet(this, a, quranFont) { shown ->
            if (isAdded) {
                select(shown)
                if (!isOnScreen(shown)) goToAyah(shown, flash = false)
            }
        }.show())
    }

    private fun showSimilar(a: Int) {
        if (QuranSimilarData.exampleFor(a) == null) return
        similarSheet?.dismiss()
        similarSheet = QuranSimilarSheet.show(requireContext(), a, quranFont, ::ayahLabel) { target ->
            if (view != null) {
                select(target)
                goToAyah(target, flash = false)
            }
        }.apply { setOnDismissListener { if (similarSheet === this) similarSheet = null } }
    }

    private fun copyAyah(a: Int) {
        val ctx = requireContext()
        val s = QuranData.suraOf(a)
        // As shown: the first ayah without the basmala that heads its surah.
        val text = "﴿${QuranData.display(a)}﴾ [${QuranData.suras[s].name}: ${QuranData.arabicDigits(a - QuranData.suras[s].start + 1)}]"
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(ayahLabel(a), text))
        toast(t("تم نسخ الآية"))
    }

    /** The bottom panel shows when an ayah is selected or something is recited. */
    private fun updatePanel() {
        if (!::playerBar.isInitialized) return
        val any = ayahSection.visibility == View.VISIBLE || playerBar.visibility == View.VISIBLE
        // The drag bar always shows; with an ayah chosen its row is a thin strip (the «— ×» are
        // in the ayah's row then).
        (panelTopRow as? ViewGroup)?.let { row ->
            val ayah = ayahSection.visibility == View.VISIBLE
            row.getChildAt(1)?.visibility = if (ayah) View.GONE else View.VISIBLE
            val h = ((if (ayah) 14 else 30) * d).toInt()
            if (row.layoutParams.height != h) row.layoutParams = row.layoutParams.apply { height = h }
        }
        ayahBar.visibility = if (any && !panelClosed && !panelDismissed) View.VISIBLE else View.GONE
        panelRestore?.visibility = if (any && panelClosed && !panelDismissed) View.VISIBLE else View.GONE
        updateBottomSpace()
        if (!any) updateReaderBottomSpace()
    }

    /** Keeps the last lines readable above the panel at the bottom. */
    private fun updateBottomSpace() {
        val d = resources.displayMetrics.density
        var space = 16 * d
        // In tabletop the text already ends at the hinge, above the panel.
        if (!panelClosed && !tabletop) {
            val k = panelSize()
            if (ayahSection.visibility == View.VISIBLE) space += 160 * d * k
            if (playerBar.visibility == View.VISIBLE) space += 64 * d * k
        }
        if (space.toInt() == pageBottomSpace) return
        list.setPadding(list.paddingLeft, 0, wideSide, space.toInt())
        pageBottomSpace = space.toInt()
    }

    /**
     * The page scrubber never over the ayahs: in page mode a bar along the bottom with the page
     * kept above it; while scrolling, down the left edge with the text moved clear of it.
     */
    private fun placeScrubber() {
        val d = resources.displayMetrics.density
        val on = scrubberOn
        scrubber.visibility = if (on) View.VISIBLE else View.GONE
        scrubber.horizontal = pageMode
        scrubber.rtl = pagesRtl
        // Full screen: the bar stays above the system's gesture strip, where a sideways swipe
        // would switch apps.
        val frame = scrubber.parent as View
        val gestures = ViewCompat.getRootWindowInsets(frame)?.getInsets(WindowInsetsCompat.Type.systemGestures())?.bottom ?: 0
        val at = IntArray(2).also { frame.getLocationInWindow(it) }
        val lift = if (frame.height == 0) 0 else (at[1] + frame.height - (frame.rootView.height - gestures)).coerceAtLeast(0)
        val lp = scrubber.layoutParams as android.widget.FrameLayout.LayoutParams
        val width = if (pageMode) ViewGroup.LayoutParams.MATCH_PARENT else (220 * d).toInt()
        // In page mode it shares the row of the page arrows, between them (its bubble rises above).
        val height = if (pageMode) (110 * d).toInt() else ViewGroup.LayoutParams.MATCH_PARENT
        val gravity = if (pageMode) Gravity.BOTTOM else Gravity.LEFT
        val top = if (pageMode) 0 else (8 * d).toInt()
        // In tabletop the text, and so the scrubber beside it, ends at the hinge.
        val bottom = if (pageMode) lift else (72 * d).toInt() + (list.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        val side = if (pageMode) (52 * d).toInt() else 0
        if (lp.width != width || lp.height != height || lp.gravity != gravity || lp.topMargin != top || lp.bottomMargin != bottom || lp.leftMargin != side) {
            lp.leftMargin = side
            lp.rightMargin = side
            lp.width = width
            lp.height = height
            lp.gravity = gravity
            lp.topMargin = top
            lp.bottomMargin = bottom
            scrubber.layoutParams = lp
        }
        // The arrows' row: 2dp under a 48dp button, its middle 26dp up.
        scrubber.compact = wideReader
        scrubber.trackFromBottom = if (wideReader) (BOTTOM_BAR_DP / 2f + 2) * d else 26 * d
        val bar = if (pageMode) lift else 0
        // The open mushaf keeps a margin from the screen's sides.
        val sides = if (spread) spreadMargin else 0
        if (pager.paddingBottom != bar || pager.paddingLeft != sides) {
            val at = posOf(currentPage())
            pager.setPadding(sides, 0, sides, bar)
            // New margins move the page off its place: put it back square.
            pager.post { if (view != null) pageManager.scrollToPositionWithOffset(at, 0) }
        }
        if (list.paddingLeft != wideSide) list.setPadding(wideSide, 0, wideSide, list.paddingBottom)
        updatePageBar(lift)
    }

    /** Scroll mode's text takes the new width (scrubber tucked or out), keeping the ayah on screen. */
    private fun refitScrollText() {
        if (pageMode || items.isEmpty()) return
        val line = pendingScroll ?: scrollPoint()
        for (i in 0 until list.childCount) (list.getChildAt(i) as? QuranTextView)?.let(::fitScrollSides)
        list.adapter?.notifyDataSetChanged()
        line?.let(::goToLine)
    }

    /** Scroll mode's text: clear of the scrubber while it shows, edge to edge once tucked in or off. */
    private fun fitScrollSides(v: View) {
        // Lines reach both edges of the text's area: on the scrubber's side that is just past its
        // thumb (24dp wide, at the left edge), on the other side close to the screen's edge.
        val shown = scrubberOn && !scrubber.tucked
        val density = resources.displayMetrics.density
        val left = ((if (shown) 30 else 8) * density).toInt()
        val right = ((if (shown) 12 else 8) * density).toInt()
        if (v.paddingLeft != left || v.paddingRight != right) v.setPadding(left, v.paddingTop, right, v.paddingBottom)
    }

    /** Page mode's arrows (and number), fixed at the bottom over each page's empty footer. */
    private var pageBar: View? = null
    private var pageBarKey = ""

    private fun updatePageBar(lift: Int = (pageBar?.layoutParams as? android.widget.FrameLayout.LayoutParams)?.bottomMargin ?: 0) {
        val frame = scrubber.parent as? android.widget.FrameLayout ?: return
        val show = pageMode && readerPages.isNotEmpty() && pager.visibility == View.VISIBLE
        val p = if (show) currentPage() else -1
        val key = "$p/${readerPages.size}/$scrubberOn/$pagesRtl/$lift"
        if (key == pageBarKey && (pageBar != null) == show) return
        pageBarKey = key
        pageBar?.let(frame::removeView)
        pageBar = null
        if (!show) return
        val bar = pageFooter(p, readerPages.size, step = if (spread) 2 else 1) { turnPageTo(posOf(it)) }
        frame.addView(bar, frame.indexOfChild(scrubber), android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM,
        ).apply { bottomMargin = lift })
        pageBar = bar
    }

    private var pageBottomSpace = 0

    /**
     * The ayah panel floats over the page (the page keeps its whole height and split): at the
     * bottom, or at the top when the selected ayah sits under it. It can be dragged; then it stays
     * where it was put until it closes.
     */
    private fun updateReaderBottomSpace() {
        if (view == null) return
        if (tabletop) return dockPanel()
        val panel = ayahBar.parent as View
        if (ayahBar.visibility != View.VISIBLE) {
            panel.animate().cancel()
            panel.translationY = 0f
            panelMovedByUser = false
            return
        }
        if (selectedAyah >= 0) panel.post { placePanelAwayFrom(selectedAyah) }
    }

    private var panelMovedByUser = false

    /** The panel tucked away by its «—»; until «إرجاع» (or the reader opens again). */
    private var panelClosed = false
    /** The panel closed by its «×»: no «إرجاع»; the next ayah chosen opens it again. */
    private var panelDismissed = false
    private var panelRestore: View? = null

    /** The kept size, never above full width (sizes up to 1.1 were allowed before and passed the edges). */
    private fun panelSize(): Float = FloatControls.size(requireContext(), PANEL_KEY).coerceAtMost(PANEL_MAX).coerceAtLeast(PANEL_MIN)

    /** The short top row (handle and «— ×»), shown only while no ayah is chosen. */
    private var panelTopRow: View? = null

    private fun applyPanelSize(k: Float) {
        val panel = ayahBar.parent as View
        panel.scaleX = k
        panel.scaleY = k
    }

    /** The panel's translation that puts it at the top of the reader. */
    private fun panelTopTranslation(panel: View): Float = -(panel.top - 8 * d).coerceAtLeast(0f)

    /** Keeps ayah [a] uncovered: the panel goes to the top when the ayah is under its place at the bottom. */
    private fun placePanelAwayFrom(a: Int) {
        if (view == null || tabletop || panelMovedByUser || ayahBar.visibility != View.VISIBLE) return
        val panel = ayahBar.parent as View
        val tv = textViewOf(a) ?: return
        val lay = tv.layout ?: return
        val starts = tv.getTag(R.id.tag_starts) as? Map<*, *> ?: return
        val from = (starts[a] as? Int ?: 0).coerceIn(0, tv.text.length)
        val to = ((starts[a + 1] as? Int) ?: tv.text.length).coerceIn(from, tv.text.length)
        val at = IntArray(2).also { tv.getLocationInWindow(it) }[1] + tv.totalPaddingTop
        val ayahBottom = at + lay.getLineBottom(lay.getLineForOffset((to - 1).coerceAtLeast(from)))
        val restTop = IntArray(2).also { panel.getLocationInWindow(it) }[1] - panel.translationY
        val target = if (ayahBottom > restTop) panelTopTranslation(panel) else 0f
        if (panel.translationY != target) panel.animate().translationY(target).setDuration(180).start()
    }

    /** Dragging the panel by its handle (or its title) moves it up and down over the page. */
    private fun panelDrag(): View.OnTouchListener {
        var downY = 0f
        var startY = 0f
        return View.OnTouchListener { v, e ->
            val panel = ayahBar.parent as View
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    // In tabletop it stays put below the hinge.
                    if (tabletop) return@OnTouchListener false
                    // Near the panel's sides the corners take the touch (to size it), not the move.
                    val card = IntArray(2).also { ayahBar.getLocationOnScreen(it) }
                    val zone = 32 * d * panel.scaleX
                    if (e.rawX < card[0] + zone || e.rawX > card[0] + ayahBar.width * panel.scaleX - zone) return@OnTouchListener false
                    // The pages and the screen around must not take the drag over.
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    panel.animate().cancel()
                    downY = e.rawY
                    startY = panel.translationY
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    panelMovedByUser = true
                    panel.translationY = (startY + e.rawY - downY).coerceIn(panelTopTranslation(panel), 0f)
                }
                android.view.MotionEvent.ACTION_UP -> v.performClick()
            }
            true
        }
    }

    /** Long-press on an ayah: a new bookmark here, or move / remove an existing one. */
    private fun ayahMenu(a: Int) {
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

    private fun loadMarks(): MutableList<Mark> {
        val arr = runCatching { org.json.JSONArray(prefs.getString("marks", "[]")) }.getOrNull() ?: org.json.JSONArray()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Mark(o.getString("name"), o.getInt("ayah"), o.getInt("pos"), o.getInt("offset"))
        }.toMutableList()
    }

    private fun saveMarks(marks: List<Mark>) {
        val arr = org.json.JSONArray()
        marks.forEach {
            arr.put(org.json.JSONObject().put("name", it.name).put("ayah", it.ayah).put("pos", it.pos).put("offset", it.offset))
        }
        prefs.edit().putString("marks", arr.toString()).apply()
    }

    /** The reading position now: first item on screen, its offset, and its first ayah. */
    private fun here(): Triple<Int, Int, Int> {
        if (pageMode) {
            val a = currentAyah()
            return Triple(itemOfAyah[a], 0, a)
        }
        val pos = topItem().coerceAtLeast(0)
        return Triple(pos, manager.findViewByPosition(pos)?.top ?: 0, currentAyah())
    }

    private fun where(ayah: Int): String {
        val page = if (pageMode && readerPages.isNotEmpty()) pageFor(QuranReadingPoint(ayah)) else QuranData.pageOf(ayah)
        return t("{0} · صفحة {1}", ayahLabel(ayah), QuranData.arabicDigits(page + 1))
    }

    private fun showBookmarks() {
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

    private fun markOptions(marks: MutableList<Mark>, m: Mark) {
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

    private fun askName(title: String, start: String, onDone: (String) -> Unit) {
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

    private fun toast(msg: String) = android.widget.Toast.makeText(requireContext(), msg, android.widget.Toast.LENGTH_SHORT).show()

    // ---- recitation ----

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    /** Asked for before the player was connected; run once it is. */
    private var pending: ((MediaController) -> Unit)? = null
    private lateinit var playerBar: View
    private lateinit var playerTitle: TextView
    private lateinit var playerSub: TextView
    private lateinit var playerPlay: MaterialButton
    private lateinit var playerRepeat: MaterialButton
    private var playerError: String? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_PLAYER_ERROR) && player.playerError == null) playerError = null
            onPlayerChanged(player)
        }

        override fun onPlayerError(error: PlaybackException) {
            playerError = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                -> t("تعذّر الاتصال — تحقق من الإنترنت ثم اضغط تشغيل")
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                -> t("تسجيل هذه الآية غير متاح الآن عند المصدر")
                else -> t("تعذّر تشغيل التلاوة — اضغط تشغيل للمحاولة")
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            playerError = null
        }
    }

    private fun setupPlayerBar(view: View) {
        playerBar = view.findViewById(R.id.playerBar)
        // A card inside the panel: the medium cut, not a long pill.
        playerBar.background = Shapes.cut(view.context, Shapes.MEDIUM, view.context.getColor(R.color.primary_container))
        playerTitle = view.findViewById(R.id.playerTitle)
        playerSub = view.findViewById(R.id.playerSub)
        playerPlay = view.findViewById(R.id.playerPlay)
        playerRepeat = view.findViewById(R.id.playerRepeat)
        playerPlay.setOnClickListener {
            val c = controller ?: return@setOnClickListener
            if (showsPause(c)) {
                c.pause()
                return@setOnClickListener
            }
            val plan = Hifz.Plan.decode(HifzQueue.planOf(c.currentMediaItem))
            // A different ayah is selected: play it, rather than resume the old one. A memorisation
            // repeat always goes on: playing the ayah would lose its place.
            if (selectedAyah >= 0 && selectedAyah != playingAyah && plan == null) {
                playAyah(selectedAyah)
                return@setOnClickListener
            }
            when {
                c.playerError != null || c.playbackState == Player.STATE_IDLE -> {
                    playerError = null
                    c.prepare()
                    c.play()
                }
                c.playbackState == Player.STATE_ENDED -> {
                    val reciter = QuranAudio.parse(c.currentMediaItem?.mediaId)?.reciter
                    // A long repeat's queue no longer holds its beginning.
                    if (plan != null && reciter != null) playPlan(plan, reciter)
                    else {
                        c.seekToDefaultPosition(0)
                        c.play()
                    }
                }
                else -> c.play()
            }
        }
        view.findViewById<View>(R.id.playerNext).setOnClickListener { stepPlaying(1) }
        view.findViewById<View>(R.id.playerPrev).setOnClickListener { stepPlaying(-1) }
        view.findViewById<View>(R.id.playerClose).setOnClickListener {
            // A list still being built (or an action waiting for the player) doesn't start it again.
            playRequest++
            pending = null
            controller?.run {
                stop()
                clearMediaItems()
            }
        }
        view.findViewById<View>(R.id.playerInfo).setOnClickListener {
            if (playingAyah >= 0) goToAyah(playingAyah, flash = false)
        }
        playerRepeat.setOnClickListener { cycleRepeat() }
        updateRepeatButton()
        playerContinuous = view.findViewById(R.id.playerContinuous)
        playerContinuous.setOnClickListener { setContinuous(!QuranAudio.continuous(requireContext())) }
        playerSub.setOnClickListener { chooseReciter() }
        updateReciterViews()
    }

    private lateinit var playerContinuous: MaterialButton

    /** When the reader went out of sight: back after a long time, the wird is no longer counted. */
    private var stoppedAt = 0L

    // ---- Tabletop: a fold half open with its hinge across, standing on its lower half ----

    /** The hinge, in window pixels, while the phone is in tabletop; null otherwise. */
    private var tabletopHinge: android.graphics.Rect? = null
    /** The reader ends at the hinge and the panel (recitation and the ayah) sits still below it. */
    private var tabletop = false
    private var foldTracker: androidx.window.java.layout.WindowInfoTrackerCallbackAdapter? = null
    private val foldListener = androidx.core.util.Consumer<androidx.window.layout.WindowLayoutInfo> { info ->
        val fold = info.displayFeatures.filterIsInstance<androidx.window.layout.FoldingFeature>().firstOrNull {
            it.state == androidx.window.layout.FoldingFeature.State.HALF_OPENED &&
                it.orientation == androidx.window.layout.FoldingFeature.Orientation.HORIZONTAL
        }
        val hinge = fold?.bounds?.let { android.graphics.Rect(it) }
        if (hinge != tabletopHinge) {
            tabletopHinge = hinge
            view?.post { applyTabletop() }
        }
    }
    /** The panel's «— ×»: hidden in tabletop, where the panel always shows. */
    private val panelWindowButtons = mutableListOf<View>()

    private fun applyTabletop() {
        if (view == null || !::playerBar.isInitialized) return
        val frame = list.parent as View
        if (frame.height == 0) {
            frame.post { applyTabletop() }
            return
        }
        val hinge = tabletopHinge
        val wasOn = tabletop
        // Header fixed first, so the reader's place on screen is final when measured.
        tabletop = hinge != null
        updateHeaderScroll()
        frame.post {
            if (view == null) return@post
            val at = IntArray(2).also { frame.getLocationInWindow(it) }[1]
            // Only when the hinge crosses the reader with room above it for the text.
            val top = hinge?.let { it.top - at } ?: -1
            tabletop = hinge != null && top > frame.height / 4 && top < frame.height
            if (!tabletop) updateHeaderScroll()
            val below = if (tabletop) frame.height - top else 0
            for (r in arrayOf<View>(list, pager)) {
                val lp = r.layoutParams as ViewGroup.MarginLayoutParams
                if (lp.bottomMargin != below) {
                    lp.bottomMargin = below
                    r.layoutParams = lp
                }
            }
            panelWindowButtons.forEach { it.visibility = if (tabletop) View.GONE else View.VISIBLE }
            // Nor is it dragged there: no handle.
            (panelTopRow as? ViewGroup)?.getChildAt(0)?.visibility = if (tabletop) View.INVISIBLE else View.VISIBLE
            placeScrubber()
            if (tabletop) {
                panelClosed = false
                panelDismissed = false
                panelMovedByUser = false
                if (selectedAyah < 0) select(-1)  // the first ayah on screen
            } else if (wasOn) {
                (ayahBar.parent as View).translationY = 0f
            }
            pageBottomSpace = -1  // measured again
            updatePanel()
            (ayahBar.parent as View).post { updateReaderBottomSpace() }
        }
    }

    /** Tabletop: the panel in the middle of the half below the hinge (above the page bar), kept there. */
    private fun dockPanel() {
        val hinge = tabletopHinge ?: return
        val panel = ayahBar.parent as View
        if (ayahBar.visibility != View.VISIBLE) return
        panel.animate().cancel()
        val restTop = IntArray(2).also { panel.getLocationInWindow(it) }[1] - panel.translationY
        // It is scaled from its bottom: its drawn top is lower than its laid-out one.
        val drawnTop = restTop + panel.height * (1 - panel.scaleY)
        val drawnHeight = panel.height * panel.scaleY
        val frame = list.parent as View
        val frameBottom = IntArray(2).also { frame.getLocationInWindow(it) }[1] + frame.height
        val lowerBottom = frameBottom - if (pageMode && scrubberOn) 110 * d else 0f
        val target = hinge.bottom + ((lowerBottom - hinge.bottom - drawnHeight) / 2).coerceAtLeast(12 * d)
        panel.translationY = (target - drawnTop).coerceAtMost(0f)
    }

    // ---- Keyboard: pages, the recitation, search ----

    override fun onKeyboardKey(keyCode: Int, event: KeyEvent): Boolean {
        if (view == null || items.isEmpty()) return false
        if (event.isCtrlPressed && keyCode == KeyEvent.KEYCODE_F) {
            requireView().findViewById<View>(R.id.btnSearch).performClick()
            return true
        }
        if (!event.hasNoModifiers()) return false
        // In a printed mushaf the next page is on the left (pages laid right to left).
        val nextArrow = if (pagesRtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val prevArrow = if (pagesRtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE -> {
                if (playerBar.visibility == View.VISIBLE) playerPlay.performClick()
                else (selectedAyah.takeIf { it >= 0 } ?: currentAyah()).takeIf { it >= 0 }?.let { playAyah(it) }
                return true
            }
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP,
            nextArrow, prevArrow -> {
                val forward = keyCode == KeyEvent.KEYCODE_PAGE_DOWN || keyCode == KeyEvent.KEYCODE_DPAD_DOWN || keyCode == nextArrow
                if (pageMode) {
                    val count = pager.adapter?.itemCount ?: return true
                    val to = posOf(currentPage()) + if (forward) 1 else -1
                    if (to in 0 until count) turnPageTo(to)
                } else {
                    if (keyCode == nextArrow || keyCode == prevArrow) return false  // nothing sideways while scrolling
                    // A screen at a time, or a few lines with the arrows.
                    val whole = keyCode == KeyEvent.KEYCODE_PAGE_DOWN || keyCode == KeyEvent.KEYCODE_PAGE_UP
                    val by = (list.height * if (whole) 0.85f else 0.2f).toInt()
                    userMovedAt = System.currentTimeMillis()
                    list.smoothScrollBy(0, if (forward) by else -by)
                }
                return true
            }
        }
        return false
    }

    override fun keyboardShortcuts() = android.view.KeyboardShortcutGroup(t("القرآن"), listOf(
        android.view.KeyboardShortcutInfo(t("الصفحة التالية"), KeyEvent.KEYCODE_PAGE_DOWN, 0),
        android.view.KeyboardShortcutInfo(t("الصفحة التالية"), if (pagesRtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT, 0),
        android.view.KeyboardShortcutInfo(t("الصفحة السابقة"), KeyEvent.KEYCODE_PAGE_UP, 0),
        android.view.KeyboardShortcutInfo(t("الصفحة السابقة"), if (pagesRtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT, 0),
        android.view.KeyboardShortcutInfo(t("تشغيل التلاوة أو إيقافها"), KeyEvent.KEYCODE_SPACE, 0),
        android.view.KeyboardShortcutInfo(t("البحث في القرآن"), KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON),
    ))

    override fun onStart() {
        super.onStart()
        val ctx = requireContext()
        val act = requireActivity()
        foldTracker = androidx.window.java.layout.WindowInfoTrackerCallbackAdapter(
            androidx.window.layout.WindowInfoTracker.getOrCreate(act),
        ).also { it.addWindowLayoutInfoListener(act, ContextCompat.getMainExecutor(act), foldListener) }
        if (stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > 30 * 60_000L) {
            Khatma.stopCounting()
            updateWird()
        }
        stoppedAt = 0L
        val token = SessionToken(ctx, ComponentName(ctx, QuranPlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture !== future) return@addListener
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            pending?.invoke(c)
            pending = null
            onPlayerChanged(c)
        }, ContextCompat.getMainExecutor(ctx))
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = System.currentTimeMillis()
        foldTracker?.removeWindowLayoutInfoListener(foldListener)
        foldTracker = null
        playRequest++  // a list still being built doesn't start playing after the screen has gone
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        pending = null  // an action waiting for that connection is not run by the next one
    }

    private fun withPlayer(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else pending = action
    }

    /**
     * Plays ayah [a]: on to the surah's end when continuous, else that ayah alone. [withBasmala]: a
     * surah's first ayah is preceded by its basmala (not when stepping onward from it);
     * [intoNewSura]: "next" crossed into this surah, so even an ayah played alone gets its basmala.
     */
    private fun playAyah(a: Int, withBasmala: Boolean = true, intoNewSura: Boolean = false) {
        val ctx = requireContext()
        val sura = QuranData.suraOf(a)
        val repeat = QuranAudio.repeat(ctx)
        val q = QuranAudio.queue(
            QuranAudio.reciter(ctx), a, QuranData.suras[sura].start, QuranAudio.lastAyahOf(sura), sura + 1,
            whole = QuranAudio.continuous(ctx), repeatSurah = repeat == QuranAudio.REPEAT_SURAH,
            withBasmala = withBasmala, repeatAyah = repeat == QuranAudio.REPEAT_AYAH, intoNewSura = intoNewSura,
        )
        // A long surah is hundreds of items, each checking its file on the phone: built off the
        // main thread. Only the latest request plays (a quicker second tap wins).
        playerError = null
        val gen = ++playRequest
        val app = ctx.applicationContext
        Thread {
            val items = runCatching { q.ids.map { QuranAudio.item(app, it) } }.getOrNull() ?: return@Thread
            mainHandler.post { if (gen == playRequest && isAdded) start(items, q.start) }
        }.apply { isDaemon = true }.start()
    }

    /**
     * Plays a memorisation repeat from its beginning. Up to 286,001 items: the player gets the first
     * batch, and the playback service adds the rest as it goes ([HifzQueue]). Built off the main
     * thread; only the latest request plays, and none after the player was closed or the screen left.
     */
    private fun playPlan(plan: Hifz.Plan, reciter: QuranAudio.Reciter) {
        val ctx = requireContext()
        // The player's own repeat would loop one item and never move on.
        if (QuranAudio.repeat(ctx) != QuranAudio.REPEAT_OFF) {
            QuranAudio.setRepeat(ctx, QuranAudio.REPEAT_OFF)
            updateRepeatButton()
        }
        val gen = ++playRequest
        val app = ctx.applicationContext
        Thread {
            val items = runCatching { HifzQueue.items(app, plan, reciter, 0) }.getOrNull() ?: return@Thread
            mainHandler.post { if (gen == playRequest && isAdded) start(items, 0) }
        }.apply { isDaemon = true }.start()
    }

    /** Bumped by every start (and on leaving): a list still being built for an older one is dropped. */
    private var playRequest = 0
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Builds media items off the main thread (each checks its file on the phone), then hands them to
     * [apply] on the main thread with the connected player — unless a newer request came meanwhile.
     */
    private fun buildItems(build: () -> List<MediaItem>, apply: (MediaController, List<MediaItem>) -> Unit) {
        val gen = ++playRequest
        Thread {
            val items = runCatching(build).getOrNull() ?: return@Thread
            mainHandler.post {
                if (gen != playRequest || !isAdded) return@post
                controller?.let { apply(it, items) }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun start(list: List<MediaItem>, index: Int, position: Long = 0L) {
        playRequest++
        playerError = null
        withPlayer { c ->
            c.setMediaItems(list, index, position)
            c.repeatMode = repeatModeFor(QuranAudio.repeat(requireContext()))
            c.prepare()
            c.play()
        }
    }

    /** One ayah is repeated by the playback service itself (see [QuranPlaybackService]). */
    private fun repeatModeFor(r: Int) = when (r) {
        QuranAudio.REPEAT_SURAH -> Player.REPEAT_MODE_ALL
        else -> Player.REPEAT_MODE_OFF
    }

    /** Next / previous ayah: within the list when it's there, else the neighbouring ayah itself. */
    private fun stepPlaying(step: Int) {
        val c = controller ?: return
        val cur = QuranAudio.parse(c.currentMediaItem?.mediaId)
        val canStep = if (step > 0) c.hasNextMediaItem() else c.hasPreviousMediaItem()
        if (canStep && QuranAudio.repeat(requireContext()) != QuranAudio.REPEAT_AYAH) {
            if (step > 0) c.seekToNextMediaItem() else c.seekToPreviousMediaItem()
            c.play()
            return
        }
        if (cur != null && cur.ayah < 0) {
            // From a basmala: on to its surah's first ayah, or back to the ayah before it.
            val first = QuranData.suras[cur.basmalaOf - 1].start
            if (step > 0) playAyah(first, withBasmala = false) else if (first > 0) playAyah(first - 1)
            return
        }
        val at = cur?.ayah ?: return
        val to = at + step
        if (to !in 0..6235) return
        // Into the next surah: its basmala first. Within a surah (or going back): no basmala ahead
        // of the ayah, except before a surah's first ayah when stepping back to it.
        val intoNewSura = step > 0 && QuranData.suraOf(to) != QuranData.suraOf(at)
        playAyah(to, withBasmala = step < 0 || intoNewSura, intoNewSura = intoNewSura)
    }

    private fun cycleRepeat() {
        val ctx = requireContext()
        // A memorisation repeat is its own queue, with its own counts: it is left as it is.
        if (controller?.let { it.playbackState != Player.STATE_ENDED && HifzQueue.planOf(it.currentMediaItem) != null } == true) {
            toast(t("تكرار مقطع الحفظ يعمل الآن"))
            return
        }
        val next = (QuranAudio.repeat(ctx) + 1) % 3
        QuranAudio.setRepeat(ctx, next)
        updateRepeatButton()
        toast(
            when (next) {
                QuranAudio.REPEAT_AYAH -> t("تكرار الآية")
                QuranAudio.REPEAT_SURAH -> t("تكرار السورة")
                else -> t("بدون تكرار")
            },
        )
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val cur = QuranAudio.parse(c.currentMediaItem?.mediaId)
        if (next == QuranAudio.REPEAT_SURAH && cur != null) {
            // Make sure the whole surah is in the list, keeping the current place.
            val sura = if (cur.ayah >= 0) QuranData.suraOf(cur.ayah) else cur.basmalaOf - 1
            val app = ctx.applicationContext
            buildItems({ QuranAudio.items(app, cur.reciter, QuranData.suras[sura].start, QuranAudio.lastAyahOf(sura)) }) { p, items ->
                if (QuranAudio.repeat(app) != QuranAudio.REPEAT_SURAH || p.mediaItemCount == 0) return@buildItems
                // The queue moved to another voice meanwhile: these items no longer belong to it.
                if (QuranAudio.parse(p.currentMediaItem?.mediaId)?.reciter != cur.reciter) return@buildItems
                val index = items.indexOfFirst { it.mediaId == p.currentMediaItem?.mediaId }.coerceAtLeast(0)
                if (items.size != p.mediaItemCount) {
                    val pos = p.currentPosition
                    val playing = wantsSound(p)
                    p.setMediaItems(items, index, pos)
                    p.prepare()
                    p.playWhenReady = playing
                }
            }
        }
        if (next == QuranAudio.REPEAT_OFF && !QuranAudio.continuous(ctx)) {
            stopAfterThisAyah(c)  // repeating the surah had queued all of it
        }
        c.repeatMode = repeatModeFor(next)
    }

    private fun updateRepeatButton() {
        val r = QuranAudio.repeat(requireContext())
        playerRepeat.setIconResource(if (r == QuranAudio.REPEAT_AYAH) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        playerRepeat.alpha = if (r == QuranAudio.REPEAT_OFF) 0.5f else 1f
        playerRepeat.contentDescription = when (r) {
            QuranAudio.REPEAT_AYAH -> t("التكرار: الآية")
            QuranAudio.REPEAT_SURAH -> t("التكرار: السورة")
            else -> t("التكرار: موقوف")
        }
    }

    /** The reciter changed: keep playing the same ayah with the new voice. */
    private fun switchReciter() {
        val cur = QuranAudio.parse(controller?.currentMediaItem?.mediaId) ?: return
        val r = QuranAudio.reciter(requireContext())
        if (cur.reciter != r) requeue(cur.reciter, r)
    }

    /**
     * Makes the queue of reciter [from] again with [to]'s recordings, at the ayah it is on; the same
     * reciter again (where the recordings are has changed) goes on from the same moment.
     */
    private fun requeue(from: QuranAudio.Reciter, to: QuranAudio.Reciter) {
        val c = controller ?: return
        if (QuranAudio.parse(c.currentMediaItem?.mediaId)?.reciter != from) return
        // A memorisation repeat's items keep their place in it, so the service goes on adding its
        // batches in the new voice (the queue holds a few hundred items, never the whole repeat).
        val queued = (0 until c.mediaItemCount).mapNotNull { i ->
            val item = c.getMediaItemAt(i)
            QuranAudio.parse(item.mediaId)?.let { it to item.requestMetadata }
        }
        val app = requireContext().applicationContext
        buildItems({
            queued.map { (it, meta) ->
                val item = QuranAudio.item(app, if (it.ayah >= 0) QuranAudio.ayahId(to, it.ayah) else QuranAudio.basmalaId(to, it.basmalaOf))
                if (meta.extras == null) item else item.buildUpon().setRequestMetadata(meta).build()
            }
        }) { p, items ->
            // Only over the same queue, still in the old voice.
            if (p.mediaItemCount != items.size || QuranAudio.parse(p.currentMediaItem?.mediaId)?.reciter != from) return@buildItems
            val playing = wantsSound(p)
            p.setMediaItems(items, p.currentMediaItemIndex.coerceIn(0, items.size - 1), if (from == to) p.currentPosition else 0L)
            p.prepare()
            p.playWhenReady = playing
        }
    }

    /** The player keeps [Player.getPlayWhenReady] after its end: a queue changed then must not start. */
    private fun wantsSound(p: Player) = p.playWhenReady && p.playbackState != Player.STATE_ENDED

    /** Sounding, or loading to sound: the play button is «pause». */
    private fun showsPause(p: Player) = p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING)

    /** Updates the bar and the highlighted ayah from the player's state. */
    private fun onPlayerChanged(p: Player) {
        if (view == null) return
        val ref = QuranAudio.parse(p.currentMediaItem?.mediaId)
        val visible = p.mediaItemCount > 0 && ref != null
        playerBar.visibility = if (visible) View.VISIBLE else View.GONE
        updatePanel()
        val newAyah = when {
            !visible -> -1
            ref!!.ayah >= 0 -> ref.ayah
            else -> -1
        }
        if (newAyah != playingAyah) {
            val old = playingAyah
            // Follow the recitation (a reading option): wherever the reader is, except right after
            // the user moved it by hand, so it never pulls the page away mid-scroll.
            val follow = followRecitation && newAyah >= 0 && items.isNotEmpty() &&
                System.currentTimeMillis() - userMovedAt > 4_000L
            playingAyah = newAyah
            if (old >= 0) refreshAyah(old)
            if (newAyah >= 0) refreshAyah(newAyah)
            // An ayah's actions follow the recitation, so «استماع» and «التفسير» act on what is heard.
            if (selectedAyah >= 0 && newAyah >= 0 && selectedAyah != newAyah) select(newAyah)
            if (follow && !isOnScreen(newAyah)) goToAyah(newAyah, flash = false)
        }
        if (visible) {
            val r = ref!!
            val sura = if (r.ayah >= 0) QuranData.suraOf(r.ayah) else r.basmalaOf - 1
            val what = if (r.ayah >= 0) t("الآية {0}", QuranData.arabicDigits(r.ayah - QuranData.suras[sura].start + 1)) else t("البسملة")
            playerTitle.text = "${QuranData.suras[sura].name} · ${what}"
            (playerTitle.parent as View).contentDescription = "${playerTitle.text}. ${getString(R.string.ui_079)}"
            playerSub.text = when {
                playerError != null -> playerError
                p.playbackState == Player.STATE_BUFFERING -> t("{0} · جارٍ التحميل…", r.reciter.name)
                else -> r.reciter.name
            }
            playerPlay.setIconResource(if (showsPause(p)) R.drawable.ic_pause else R.drawable.ic_play)
            playerPlay.contentDescription = if (showsPause(p)) t("إيقاف مؤقت") else t("تشغيل")
        }
        updateBottomSpace()
    }

    // ---- views for the mushaf's items, shared by the scroll and the pages ----

    private val d get() = resources.displayMetrics.density

    private inner class SurahHeader(ctx: Context) : LinearLayout(ctx) {
        private fun dp(value: Int) = (value * d).toInt()
        // A plain TextView on purpose: it draws the surah name's glyphs itself, and the surah
        // frame is never changed (AppCompat's text handling could move it).
        @android.annotation.SuppressLint("AppCompatCustomView")
        val title = object : TextView(ctx) {
            private val glyphBounds = android.graphics.Rect()

            override fun onDraw(canvas: android.graphics.Canvas) {
                val lines = layout
                val heading = text.toString()
                if (lines == null || heading.isEmpty()) {
                    super.onDraw(canvas)
                    return
                }
                var inkTop = Int.MAX_VALUE
                var inkBottom = Int.MIN_VALUE
                val firstBaseline = baseline
                val layoutBaseline = lines.getLineBaseline(0)
                for (line in 0 until lines.lineCount) {
                    paint.getTextBounds(heading, lines.getLineStart(line), lines.getLineVisibleEnd(line), glyphBounds)
                    if (glyphBounds.isEmpty) continue
                    val lineBaseline = firstBaseline + lines.getLineBaseline(line) - layoutBaseline
                    inkTop = minOf(inkTop, lineBaseline + glyphBounds.top)
                    inkBottom = maxOf(inkBottom, lineBaseline + glyphBounds.bottom)
                }
                if (inkTop >= inkBottom) {
                    super.onDraw(canvas)
                    return
                }
                // The frame is drawn separately; only move the visible lettering.
                val saved = canvas.save()
                canvas.translate(0f, (height - inkTop - inkBottom) / 2f)
                super.onDraw(canvas)
                canvas.restoreToCount(saved)
            }
        }.apply {
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            // A surah heading has its own scale, independent of the ayah and app fonts.
            setTag(R.id.tag_font_scaled, true)
            textSize = 24f
            includeFontPadding = false
            minHeight = dp(36)
            setPadding(dp(36), dp(1), dp(36), dp(1))
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }
        val basmala = TextView(ctx).apply {
            setTag(R.id.tag_font_scaled, true)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(dp(8), dp(4), dp(8), 0)
        }

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(12), dp(16), dp(4))
            addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(basmala, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    private fun createView(ctx: Context, type: Int): View = when (type) {
        0 -> SurahHeader(ctx)
        1 -> QuranTextView(ctx).apply {
            setTag(R.id.tag_font_scaled, true)
            setTextColor(ctx.getColor(R.color.on_surface))
            setLineSpacing(0f, scrollLineSpacing)
            textDirection = View.TEXT_DIRECTION_RTL
            // Centred, with line lengths evened out, so both margins look alike.
            gravity = Gravity.CENTER_HORIZONTAL
            @android.annotation.SuppressLint("WrongConstant")  // Layout's constant equals LineBreaker's (API 29)
            breakStrategy = android.text.Layout.BREAK_STRATEGY_BALANCED
            // Every line reaches both edges, as in the printed mushaf; the view itself puts an
            // ayah's highlight and a tap where the stretched words are.
            justified = true
            setPadding((18 * d).toInt(), (4 * d).toInt(), (18 * d).toInt(), (4 * d).toInt())
        }
        else -> TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            textSize = 12f
            setPadding(0, (6 * d).toInt(), 0, (14 * d).toInt())
        }
    }

    private fun typeOf(item: Item) = when (item) {
        is Item.Header -> 0
        is Item.Text -> 1
        is Item.PageEnd -> 2
        Item.Credit -> 3
    }

    private fun bind(view: View, item: Item) {
        when (item) {
            is Item.Header -> bindHeader(view as SurahHeader, item.sura)
            is Item.Text -> {
                bindText(view as QuranTextView, item)
                fitScrollSides(view)
            }
            is Item.PageEnd -> (view as TextView).text = "— ${QuranData.arabicDigits(item.page + 1)} —"
            Item.Credit -> (view as TextView).text =
                t("صدق الله العظيم\nنص المصحف بالرسم العثماني من مشروع تنزيل (tanzil.net)")
        }
        if (item is Item.Text) (view as TextView).setTextColor(ink)
        else if (item !is Item.Header) (view as TextView).setTextColor(inkDim)
    }

    // The touch listener only records the tap position; the real click is handled by the
    // TextView's click listener, which is the accessible path.
    @SuppressLint("ClickableViewAccessibility")
    private fun bindText(tv: QuranTextView, item: Item.Text, size: Float = textSize) {
        tv.typeface = quranFont
        tv.textSize = size
        val starts = IntArray(item.to - item.from)
        val shaded = ArrayList<Triple<Int, Int, Int>>()
        val sb = android.text.SpannableStringBuilder()
        val style = marks ?: AyahMarks.load(tv.context).also { marks = it }
        val colours = tajweed
        for (a in item.from until item.to) {
            val start = sb.length
            starts[a - item.from] = start
            val text = QuranData.display(a)
            sb.append(QuranData.tied(text))
            if (colours) Tajweed.apply(sb, a, start, QuranData.ayahs[a].length - text.length, text.length, quranFont)
            if (memorize) {
                // Each word not shown yet is a faint bar of its own width: you see a word is
                // there, not which one, and the lines never move.
                val cut = QuranMatch.wordsEnd(text, revealed[a] ?: 0)
                val bar = (ink and 0x00FFFFFF) or 0x26000000
                Regex("\\S+").findAll(text, cut).forEach { w ->
                    // A sign standing alone (۞, ۩, a pause mark) is no word: it stays in sight.
                    if (w.value.none(Char::isLetter)) return@forEach
                    val from = start + w.range.first
                    val to = start + w.range.last + 1
                    // A word with tajweed colours hides itself, keeping the width it is measured by.
                    val coloured = sb.getSpans(from, to, TajweedWord::class.java)
                    val whole = coloured.singleOrNull()?.takeIf { sb.getSpanStart(it) == from && sb.getSpanEnd(it) == to }
                    if (whole != null) {
                        whole.hidden = if (item.endChar == null) bar else 0
                        if (item.endChar != null) shaded += Triple(from, to, bar)
                        return@forEach
                    }
                    coloured.forEach(sb::removeSpan)
                    if (item.endChar == null) {
                        sb.setSpan(HiddenWord(bar), from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    } else {
                        // Keep the paginated text's line breaks when a word is revealed.
                        sb.setSpan(android.text.style.ForegroundColorSpan(android.graphics.Color.TRANSPARENT),
                            from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        shaded += Triple(from, to, bar)
                    }
                }
            }
            appendAyahMark(sb, a - QuranData.suras[QuranData.suraOf(a)].start + 1, style, a in markedAyahs)
            // Saved places show on their end mark; shading is for the selected / recited ayah.
            val shade = when (a) {
                playingAyah -> playColor
                selectedAyah -> selectColor
                flashAyah -> flashColor
                else -> 0
            }
            if (shade != 0) shaded += Triple(start, sb.length, shade)
            sb.append(' ')
        }
        val start = item.startChar
        val end = item.endChar?.let { starts.last() + it } ?: sb.length
        tv.text = if (start == 0 && end == sb.length) sb else sb.subSequence(start, end)
        tv.highlights = if (start == 0 && end == sb.length) shaded else shaded.mapNotNull { (from, to, color) ->
            if (from < end && to > start) Triple(maxOf(from, start) - start, minOf(to, end) - start, color) else null
        }
        for (i in starts.indices) starts[i] = (starts[i] - start).coerceAtLeast(0)
        tv.setTag(R.id.tag_starts, starts.indices.associate { (item.from + it) to starts[it] })
        tv.setTag(R.id.tag_ayahs, item.from until item.to)
        fun tap(a: Int) {
            if (memorize) {
                revealed[a] = (revealed[a] ?: 0) + 1
                refreshAyah(a)
            } else select(if (a == selectedAyah) -1 else a)
        }
        fun hold(a: Int) {
            if (memorize && (revealed[a] ?: 0) < 10_000) {
                revealed[a] = 10_000
                if (selectedAyah == a) refreshAyah(a) else select(a)
                return
            }
            select(a)
            ayahMenu(a)
        }
        // A screen reader stays on the ayah it acted on, though the text is drawn again (not under a menu).
        fun keepFocus(a: Int) = mainHandler.postDelayed({
            if (view?.hasWindowFocus() == true) (textViewOf(a) as? QuranTextView)?.focusAyah(a)
        }, 300)
        tv.ayahs = QuranTextView.Ayahs(
            item.from, starts, selectedAyah,
            // While memorising only the words shown are read out.
            spoken = { a ->
                if (!memorize) null else {
                    val text = QuranData.display(a)
                    t("الآية {0}", QuranData.arabicDigits(a - QuranData.suras[QuranData.suraOf(a)].start + 1)) + " " +
                        text.substring(0, QuranMatch.wordsEnd(text, revealed[a] ?: 0))
                }
            },
            onTap = { tap(it); keepFocus(it) },
            onHold = { hold(it); keepFocus(it) },
        )
        // Tap an ayah to select it; long-press for its bookmarks.
        var touchX = 0f
        var touchY = 0f
        var downAt = 0L
        var moved = false
        var down = false
        var heldOpen = false
        val slop = android.view.ViewConfiguration.get(tv.context).scaledTouchSlop
        tv.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    touchX = e.x
                    touchY = e.y
                    downAt = e.eventTime
                    moved = false
                    down = true
                    heldOpen = false
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> down = false
                android.view.MotionEvent.ACTION_MOVE ->
                    if (kotlin.math.abs(e.x - touchX) > slop || kotlin.math.abs(e.y - touchY) > slop) moved = true
            }
            false
        }
        tv.setOnClickListener {
            if (heldOpen) return@setOnClickListener
            val a = tv.ayahAt(touchX, touchY)
            if (a >= 0) tap(a)
        }
        tv.setOnLongClickListener {
            // Only a deliberate hold opens the bookmark menu: some phones are set to a very short
            // hold delay, which made an ordinary tap open it.
            val held = android.os.SystemClock.uptimeMillis() - downAt
            if (moved) return@setOnLongClickListener false
            if (held < 550) {
                // Too early: open it only if the finger is still resting there a moment later.
                tv.postDelayed({
                    if (down && !moved && isAdded) {
                        heldOpen = true
                        tv.performLongClick()
                    }
                }, 550 - held)
                return@setOnLongClickListener false
            }
            heldOpen = true
            val a = tv.ayahAt(touchX, touchY)
            if (a < 0) return@setOnLongClickListener false
            hold(a)
            true
        }
        tv.contentDescription = null
    }

    /** A word hidden while memorising: a rounded bar as wide as the word, in place of its letters. */
    private class HiddenWord(val color: Int) : android.text.style.ReplacementSpan() {
        override fun getSize(paint: android.graphics.Paint, text: CharSequence?, start: Int, end: Int, fm: android.graphics.Paint.FontMetricsInt?): Int {
            if (fm != null) paint.getFontMetricsInt(fm)
            return kotlin.math.ceil(paint.measureText(text, start, end)).toInt()
        }

        override fun draw(
            canvas: android.graphics.Canvas, text: CharSequence?, start: Int, end: Int,
            x: Float, top: Int, y: Int, bottom: Int, paint: android.graphics.Paint,
        ) {
            val w = paint.measureText(text, start, end)
            val h = paint.textSize * 0.5f
            val old = paint.color
            paint.color = color
            canvas.drawRoundRect(android.graphics.RectF(x + 2, y - h, x + w - 2, y + h * 0.15f), h / 2, h / 2, paint)
            paint.color = old
        }
    }

    private val surahTitleFont by lazy { context?.let { ResourcesCompat.getFont(it, R.font.laylathuluth) } }

    /** The ayahs' size on screen: the chosen one, or the fitted one with the King Fahd pages. */
    private val quranTextSize: Float
        get() = if (fixedSize && readerPages.isNotEmpty()) pageTextSize(currentPage()) else if (fixedSize) MADANI_BASE else textSize

    private fun bindHeader(box: SurahHeader, sura: Int) = with(box) {
        val s = QuranData.suras[sura]
        title.text = "سورة ${s.name}"
        title.contentDescription = t("سورة {0}", s.name)
        title.typeface = surahTitleFont ?: quranFont
        title.background = SurahDividerDrawable(d, night, if (paper) pageColor else null)
        title.setTextColor(if (paper) ink else if (night) 0xFFF1DFC0.toInt() else 0xFF4E3925.toInt())
        // Al-Fatiha's basmala is its first ayah; At-Tawbah has none.
        basmala.visibility = if (sura == 0 || sura == 8) View.GONE else View.VISIBLE
        basmala.text = QuranData.basmala
        basmala.typeface = quranFont
        // The basmala is the same size as the ayahs (fitted with the King Fahd pages).
        basmala.textSize = quranTextSize
        basmala.setTextColor(ink)
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = items.size
        override fun getItemViewType(position: Int) = typeOf(items[position])

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
            val view = createView(parent.context, type)
            view.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = bind(holder.itemView, items[position])
    }

    private fun appendAyahMark(
        text: android.text.SpannableStringBuilder,
        number: Int,
        style: AyahMarks,
        bookmarked: Boolean = false,
    ) {
        // Keep the end mark on the ayah's last line.
        text.append('\u00A0')
        val digits = QuranData.arabicDigits(number)
        val start = text.length
        text.append(digits)
        text.setSpan(AyahMarkSpan(style, digits, bookmarked), start, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** [colours]: with tajweed colours, whose words are a little wider and so break lines elsewhere. */
    private fun readerParagraph(surah: Int, style: AyahMarks, colours: Boolean): QuranReadingParagraph {
        val sura = QuranData.suras[surah]
        val text = android.text.SpannableStringBuilder()
        val starts = IntArray(sura.ayas + 1)
        for (i in 0 until sura.ayas) {
            starts[i] = text.length
            val shown = QuranData.display(sura.start + i)
            text.append(QuranData.tied(shown))
            if (colours) Tajweed.apply(text, sura.start + i, starts[i], QuranData.ayahs[sura.start + i].length - shown.length, shown.length, quranFont, widthsOnly = true)
            appendAyahMark(text, i + 1, style)
            text.append(' ')
        }
        starts[sura.ayas] = text.length
        return QuranReadingParagraph(sura.start, text, starts)
    }

    @android.annotation.SuppressLint("WrongConstant")  // Layout's constant equals LineBreaker's (API 29)
    private fun newReaderText(ctx: Context) = (createView(ctx, 1) as QuranTextView).apply {
        setLineSpacing(0f, readerLineSpacing)
        // A page uses the screen's width: narrower margins than the scrolling view.
        setPadding((12 * d).toInt(), paddingTop, (12 * d).toInt(), paddingBottom)
        breakStrategy = android.text.Layout.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        if (android.os.Build.VERSION.SDK_INT >= 28) isFallbackLineSpacing = true
    }

    private fun updateReaderPages() {
        if (view == null || !pageMode || items.isEmpty() || pager.adapter == null) return
        // Each page of a spread is measured at its half of the width, less the gutter between them.
        // The open mushaf: inside its side margins, and each page inside its frame.
        val frame = if (spread) framePad * 2 else 0
        val inset = if (spread) spreadInset * 2 else 0
        val width = if (spread) (pager.width - pager.paddingLeft - pager.paddingRight - inset - spreadGap) / 2 - frame else pager.width
        val height = pager.height - pager.paddingBottom - frame - inset
        if (width <= 0 || height <= 0) return
        val ctx = pager.context
        val style = marks ?: return
        val madani = madaniPages
        // With the King Fahd mushaf's pages the size is fitted to them, not chosen.
        val geometry = ReaderLayout(width, height, if (madani) MADANI_SIZE else textSize, style.key, tajweed, readerLineSpacing)
        if (requestedLayout == geometry) return
        if (readerLayout == geometry) {
            if (requestedLayout != null) cancelReaderRequest()
            progress.visibility = View.GONE
            pager.visibility = View.VISIBLE
            pendingReaderPoint?.let(::goToReaderPoint)
            return
        }

        cancelReaderRequest()
        recentLayouts.remove(geometry)?.let {
            showReaderPages(geometry, it)
            return
        }
        pendingReaderPoint = currentReaderPoint()
        val request = readerRequest
        requestedLayout = geometry
        // Old boundaries belong to a different viewport or size. Prevent turning those pages
        // while the new index is built, so a swipe never crosses incompatible boundaries.
        pager.visibility = View.INVISIBLE
        progress.visibility = View.VISIBLE
        val sample = newReaderText(ctx).apply {
            typeface = quranFont
            textSize = if (madani) MADANI_BASE else geometry.size
        }
        val widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        val naturalHeight = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val basmalaSize = quranTextSize
        val headings = headerMeasurement?.takeIf { it.first == width && it.second == basmalaSize }?.third
            ?: SurahHeader(ctx).let { header ->
                IntArray(QuranData.suras.size) { surah ->
                    bindHeader(header, surah)
                    header.measure(widthSpec, naturalHeight)
                    header.measuredHeight
                }.also { headerMeasurement = Triple(width, basmalaSize, it) }
            }
        val footer = pageFooter(0, 1) {}
        footer.measure(widthSpec, naturalHeight)
        val textWidth = (width - sample.totalPaddingLeft - sample.totalPaddingRight).coerceAtLeast(1)
        val contentHeight = (height - footer.measuredHeight - (4 * d).toInt()).coerceAtLeast(1)
        val algorithm = QuranPagination(android.text.TextPaint(sample.paint), textWidth, contentHeight,
            sample.totalPaddingTop + sample.totalPaddingBottom, headings, readerLineSpacing)
        val target = pager
        // Split by size: a page may hold one step smaller text rather than end half empty.
        val chosen = geometry.size
        val smallest = (chosen - FONT_STEP).coerceAtLeast(16f).coerceAtMost(chosen)
        val squeeze = smallest / chosen
        val colours = geometry.tajweed
        readerJob = thread(name = "QuranPagination", isDaemon = true) {
            var usual = 0f
            val pages = if (madani) {
                madaniReaderPages(QuranData.pages, IntArray(QuranData.suras.size) { QuranData.suras[it].start }, QuranData.ayahs.size).also {
                    usual = algorithm.usualScale(it, { s -> readerParagraph(s, style, colours) }, QuranData::suraOf)
                }
            } else algorithm.build({ readerParagraph(it, style, colours) }, squeeze, QuranData::suraOf)
            if (pages.isEmpty() || Thread.currentThread().isInterrupted) return@thread
            target.post {
                if (view == null || request != readerRequest || !pageMode || pager !== target) return@post
                readerFitters[geometry] = if (madani) PageFitter(algorithm, usual, style, colours, FloatArray(pages.size) { Float.NaN })
                    else PageFitter(algorithm, 1f, style, colours, FloatArray(pages.size) { Float.NaN }, chosen, smallest, SPLIT_MAX_GROWTH)
                showReaderPages(geometry, pages)
            }
        }
    }

    private fun showReaderPages(geometry: ReaderLayout, pages: List<QuranReaderPage>) {
        val point = currentReaderPoint()
        readerPages = pages
        readerLayout = geometry
        requestedLayout = null
        readerJob = null
        recentLayouts[geometry] = pages
        updateQuickFontSize()
        if (recentLayouts.size > 4) recentLayouts.keys.first().let { old ->
            recentLayouts.remove(old)
            readerFitters.remove(old)
        }
        progress.visibility = View.GONE
        pager.visibility = View.VISIBLE
        scrubber.setPageCount(pages.size)
        pager.adapter?.notifyDataSetChanged()
        // Showing or hiding the upper controls animates the reader, which holds back its rebinding:
        // bind again once that is over, so no page keeps the size of the previous height.
        pager.postDelayed({ if (view != null && readerLayout == geometry) pager.adapter?.notifyDataSetChanged() }, 260)
        goToReaderPoint(point)
    }

    private fun cancelReaderRequest() {
        readerRequest++
        readerJob?.interrupt()
        readerJob = null
        requestedLayout = null
    }

    private fun goToReaderPoint(point: QuranReadingPoint) {
        if (readerPages.isEmpty() || requestedLayout != null) {
            pendingReaderPoint = point
            return
        }
        readerFocus = point
        focusMoving = true
        pendingReaderPoint = null
        pageManager.scrollToPositionWithOffset(posOf(pageFor(point)), 0)
        pager.doOnNextLayout {
            // The next one, when it was sent on to another place meanwhile.
            if (readerFocus === point) focusMoving = false
            if (view != null && pageMode) {
                syncPosition()
                if (selectedAyah >= 0) pager.post { placePanelAwayFrom(selectedAyah) }
            }
        }
    }

    /**
     * A wide screen: the row of shortcuts (similar wording, last reading, text size) joins the row
     * of tools under the surah tabs, in its empty middle, so the Quran gets that height back.
     */
    private fun joinTopRows(view: View) {
        val top = view.findViewById<LinearLayout>(R.id.topBar) ?: return
        val tools = view.findViewById<LinearLayout>(R.id.infoBar) ?: return
        val gap = (0 until tools.childCount).firstOrNull { tools.getChildAt(it) is android.widget.Space } ?: return
        tools.removeViewAt(gap)
        val moved = (0 until top.childCount).map { top.getChildAt(it) }
        top.removeAllViews()
        moved.forEachIndexed { i, v ->
            // Each at its own width, on one line: the place (below) takes what is left.
            tools.addView(v, gap + i, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (48 * d).toInt()).apply {
                marginStart = (4 * d).toInt()
                marginEnd = (4 * d).toInt()
            })
            (v as? TextView)?.maxLines = 1
        }
        top.visibility = View.GONE
        // One thin strip in all (the user's sketch, 2026-11-25): the surah tabs go (the surahs
        // stay one tap away under «السور»), and the place and its buttons join the tools' row.
        view.findViewById<View>(R.id.tabs)?.visibility = View.GONE
        view.findViewById<View>(R.id.readingDivider)?.visibility = View.GONE
        val place = view.findViewById<LinearLayout>(R.id.readerQuickControls) ?: return
        val parts = (0 until place.childCount).map { place.getChildAt(it) }
        place.removeAllViews()
        place.visibility = View.GONE
        parts.forEach { v ->
            // «^» folds the header away, and in this row would fold itself away with it: the
            // header is one thin strip here anyway. Kept (hidden) for the code that wires it.
            if (v.id == R.id.btnHeaderToggle) v.visibility = View.GONE
            // The place («صفحة … · الجزء …») takes the room left, on one line; the rest their own width.
            val isPlace = v.id == R.id.lblPos
            tools.addView(v, LinearLayout.LayoutParams(
                if (isPlace) 0 else ViewGroup.LayoutParams.WRAP_CONTENT, (48 * d).toInt(), if (isPlace) 1f else 0f,
            ).apply { marginStart = (4 * d).toInt() })
            (v as? TextView)?.apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
            }
        }
        // «خيارات القراءة» as its icon alone here (its name stays for TalkBack and a long press).
        view.findViewById<MaterialButton>(R.id.btnReading)?.apply {
            contentDescription = text
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, text)
            text = ""
            iconPadding = 0
            minWidth = (48 * d).toInt()
            minimumWidth = (48 * d).toInt()
        }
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
        // «آخر قراءة» not shown yet: no blank gap for it in this strip.
        view.findViewById<View>(R.id.btnResume)?.let { if (it.visibility == View.INVISIBLE) it.visibility = View.GONE }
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
     * Shows or hides «آخر قراءة». While it waits in «⋯» only its saved state changes (so the menu
     * lists it or not); the strip is then checked again.
     */
    private fun setResumeVisibility(resume: View, requested: Int) {
        // In the wide strip a hidden button leaves no blank gap (the phone keeps its slot).
        val visibility = if (requested == View.INVISIBLE && WideScreen.isWide(resume.context)) View.GONE else requested
        if (resume.getTag(R.id.btnStripMore) != null) {
            resume.setTag(R.id.btnStripMore, visibility)
            (resume.parent as? View)?.requestLayout()
        } else resume.visibility = visibility
    }

    /**
     * Checks whether the whole strip fits at full size; if not, hides [stripCollapsible] (their own
     * visibility kept in a tag, so «⋯» lists only what would show) and shows «⋯» instead.
     */
    private fun fitStrip(tools: LinearLayout) {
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

    /**
     * Pages turn like a book's (the user, 2026-11-25), not slide. The pager still scrolls (so
     * swipes, snapping and the arrows work as before), but every item is held in place and a leaf
     * turns on the spine instead: the page being left lifts and turns over (to edge-on at half
     * way), then the back of that leaf — the next page — comes down on the other side. With two
     * pages (the open mushaf) the leaf is the outer page and lands on the inner one.
     *
     * For each item p is where it stands: 0 in place, toward +1 on the side already read, toward
     * −1 on the side still to come.
     */
    private fun turnPages() {
        if (view == null || !pageMode) return
        val w = pager.width - pager.paddingLeft - pager.paddingRight
        if (w <= 0) return
        val rtl = pagesRtl
        for (i in 0 until pager.childCount) {
            val item = pager.getChildAt(i)
            val holder = pager.getChildViewHolder(item) as? ReaderPageHolder ?: continue
            // How far the item's middle is from the reading area's middle.
            val shift = (item.left + item.width / 2f) - (pager.paddingLeft + w / 2f)
            // Pages laid right to left: the read ones go to the right.
            val p = ((if (rtl) shift else -shift) / item.width.coerceAtLeast(1)).coerceIn(-1f, 1f)
            item.translationX = -shift
            val f = kotlin.math.abs(p)
            // The leaf on this item: its outer page when leaving (p > 0), its inner one when coming.
            val pages = holder.scrolls
            val outer = if (rtl) pages.last() else pages.first()
            val inner = if (rtl) pages.first() else pages.last()
            pages.forEach {
                it.rotationY = 0f
                it.alpha = 1f
                shadeOf(it).alpha = 0
            }
            val leaf: View
            val angle: Float
            val visible: Boolean
            if (p >= 0f) {
                // Being left: with one page the whole way, with two up to half way (then the
                // next item's leaf takes over).
                leaf = outer
                val share = if (pages.size > 1) (f * 2).coerceAtMost(1f) else f
                angle = 90f * share
                visible = share < 1f
                item.translationZ = if (pages.size > 1 && f > 0.5f) 0f else 1f
            } else {
                leaf = inner
                if (pages.size > 1) {
                    // Coming: its inner page is the back of the turning leaf, down from edge-on
                    // over the second half of the turn (hidden during the first).
                    angle = 90f * (f * 2).coerceAtMost(1f)
                    visible = f < 0.5f
                    item.translationZ = if (f < 0.5f) 2f else 0f
                } else {
                    angle = 0f
                    visible = true
                    item.translationZ = 0f
                }
            }
            if (angle == 0f) continue
            leaf.cameraDistance = 9000 * d
            leaf.pivotY = leaf.height / 2f
            // The spine: the leaf's edge toward the other page (the right one when laid right to left).
            val spineRight = (leaf === outer) == rtl
            leaf.pivotX = if (spineRight) leaf.width.toFloat() else 0f
            leaf.rotationY = if (spineRight) -angle else angle
            leaf.alpha = if (visible) 1f else 0f
            // A little shade as it turns away from the light.
            shadeOf(leaf).alpha = (angle / 90f * 0x40).toInt()
        }
    }

    // ---- The paper turn (the user, 2026-11-25): a page curls over like a printed book's ----

    private var curl: PageCurlOverlay? = null
    private var curlFrom = -1
    private var curlTo = -1
    private var curlAnim: android.animation.ValueAnimator? = null
    /** The turn on show was carried through to [curlTo] (not falling back or still under the finger). */
    private var curlCarried = false
    /** Bumped when a turn is dropped: a late picture or timeout of an older turn does nothing. */
    private var curlGen = 0
    /** Laid right to left, as the mushaf is; the other direction keeps the turn on the spine. */
    private val curlOn get() = pageMode && pagesRtl && view != null

    /** Goes to item [to]: the next or previous turned over like paper, a farther one directly. */
    private fun turnPageTo(to: Int) {
        userMovedAt = System.currentTimeMillis()
        // A turn still going: this press waits for nothing (no slide under the leaf).
        if (curl?.visibility == View.VISIBLE) return
        val from = posOf(currentPage())
        if (curlOn && kotlin.math.abs(to - from) == 1) {
            if (startCurl(forward = to > from) { finishCurl(true, 0f) }) return
        }
        pager.smoothScrollToPosition(to)
    }

    /**
     * Starts a turn toward the next item ([forward]) or the previous: the picture of the item on
     * screen, then the pager moved to the other item and its picture taken once laid out. [ready]
     * runs then. False when there is no page that way.
     */
    private fun startCurl(forward: Boolean, ready: () -> Unit = {}): Boolean {
        val count = pager.adapter?.itemCount ?: return false
        val from = posOf(currentPage())
        val to = from + if (forward) 1 else -1
        if (to !in 0 until count) return false
        val item = pageManager.findViewByPosition(from) ?: return false
        if (item.width == 0 || item.height == 0) return false
        val shot = runCatching { item.drawToBitmap() }.getOrNull() ?: return false
        val frame = pager.parent as FrameLayout
        val overlay = curl ?: PageCurlOverlay(requireContext()).also {
            frame.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            curl = it
        }
        overlay.clear()
        overlay.left = (pager.left + item.left).toFloat()
        overlay.top = (pager.top + item.top).toFloat()
        overlay.spread = spread
        overlay.spine = overlay.left + if (spread) item.width / 2f else item.width.toFloat()
        overlay.paper = if (paper) pageColor else requireContext().getColor(R.color.bg)
        // The earlier picture is the turning leaf; what is under it, the later one.
        if (forward) overlay.early = shot else overlay.late = shot
        overlay.fold = if (forward) overlay.left else overlay.spine
        overlay.visibility = View.VISIBLE
        overlay.bringToFront()
        curlFrom = from
        curlTo = to
        curlCarried = false
        val gen = ++curlGen
        pageManager.scrollToPositionWithOffset(to, 0)
        // No layout comes (the pager hidden, the mode changed): the turn is dropped, not left on
        // screen. Only while this turn still shows waiting for its picture (a finished one has
        // cleared its pictures), and not while a layout is still on its way (a slow page): then
        // it looks again a little later, until the picture comes or the turn is dropped.
        lateinit var check: Runnable
        check = Runnable {
            if (gen != curlGen || view == null || overlay.visibility != View.VISIBLE ||
                (overlay.early != null && overlay.late != null)
            ) return@Runnable
            if (!pager.isShown || !pager.isLayoutRequested) cancelCurlNow() else pager.postDelayed(check, 250)
        }
        pager.postDelayed(check, 500)
        pager.doOnNextLayout {
            if (gen != curlGen) return@doOnNextLayout
            val other = pageManager.findViewByPosition(to)?.let { runCatching { it.drawToBitmap() }.getOrNull() }
            if (other == null || curl !== overlay) {
                cancelCurlNow()
                return@doOnNextLayout
            }
            if (forward) overlay.late = other else overlay.early = other
            overlay.invalidate()
            ready()
        }
        return true
    }

    /** Ends a turn: carried through ([done], to the other item) or let fall back, from [speed]. */
    private fun finishCurl(done: Boolean, speed: Float) {
        val overlay = curl ?: return
        // Dropped meanwhile (cancelCurlNow): nothing left to animate.
        if (overlay.visibility != View.VISIBLE) return
        curlCarried = done
        val forward = curlTo > curlFrom
        // Forward the fold goes to the spine; back, to the left edge (and the reverse if let go).
        val end = if (done == forward) overlay.spine else overlay.left
        curlAnim?.cancel()
        val span = kotlin.math.abs(end - overlay.fold) / (overlay.spine - overlay.left).coerceAtLeast(1f)
        curlAnim = android.animation.ValueAnimator.ofFloat(overlay.fold, end).apply {
            // Quick and light (the user, 2026-11-25): about a quarter of a second for a whole turn.
            duration = (if (speed > 0f) 160L else 260L).times(span.coerceIn(0.3f, 1f)).toLong()
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { overlay.fold = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!done && view != null) pageManager.scrollToPositionWithOffset(curlFrom, 0)
                    overlay.visibility = View.GONE
                    overlay.clear()
                    curlAnim = null
                    if (view == null) return
                    // Let go: the pager still stands on the other page until it is laid out.
                    if (done) syncPosition() else pager.doOnNextLayout { if (view != null) syncPosition() }
                }
            })
            start()
        }
    }

    /** Drops a turn at once (its other picture couldn't be taken): the first item back. */
    private fun cancelCurlNow() {
        curlGen++
        curlAnim?.cancel()
        curl?.apply {
            visibility = View.GONE
            clear()
        }
        if (view != null && curlFrom >= 0) pageManager.scrollToPositionWithOffset(curlFrom, 0)
    }

    /** Takes sideways drags over the pages for the paper turn, before the pager would slide. */
    private fun curlTouch() = object : RecyclerView.SimpleOnItemTouchListener() {
        private var downX = 0f
        private var downY = 0f
        private var fold0 = 0f
        private var active = false
        private var velocity: android.view.VelocityTracker? = null
        private val slop = android.view.ViewConfiguration.get(requireContext()).scaledTouchSlop

        override fun onInterceptTouchEvent(rv: RecyclerView, e: android.view.MotionEvent): Boolean {
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    downY = e.y
                    active = false
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    // Not once the pager slides on its own (a diagonal start).
                    if (!curlOn || curl?.visibility == View.VISIBLE || rv.scrollState != RecyclerView.SCROLL_STATE_IDLE) return false
                    val dx = e.x - downX
                    val dy = e.y - downY
                    if (kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f) {
                        // Laid right to left: a drag to the right lifts the next page.
                        if (startCurl(forward = dx > 0)) {
                            active = true
                            fold0 = curl?.fold ?: 0f
                            downX = e.x
                            velocity = android.view.VelocityTracker.obtain()
                            rv.parent?.requestDisallowInterceptTouchEvent(true)
                            userMovedAt = System.currentTimeMillis()
                            return true
                        }
                    }
                }
            }
            return false
        }

        override fun onTouchEvent(rv: RecyclerView, e: android.view.MotionEvent) {
            if (!active) return
            val overlay = curl ?: return
            velocity?.addMovement(e)
            when (e.actionMasked) {
                // The leaf's edge follows the finger: the fold moves half as far.
                android.view.MotionEvent.ACTION_MOVE -> overlay.fold = fold0 + (e.x - downX) / 2
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    velocity?.computeCurrentVelocity(1000)
                    val vx = velocity?.xVelocity ?: 0f
                    velocity?.recycle()
                    velocity = null
                    active = false
                    val forward = curlTo > curlFrom
                    val range = overlay.spine - overlay.left
                    val turned = if (forward) (overlay.fold - overlay.left) / range else (overlay.spine - overlay.fold) / range
                    val fling = 800 * d
                    val flung = if (forward) vx > fling else vx < -fling
                    val back = if (forward) vx < -fling else vx > fling
                    val done = e.actionMasked == android.view.MotionEvent.ACTION_UP && !back && (flung || turned > 0.3f)
                    finishCurl(done, kotlin.math.abs(vx))
                }
            }
        }
    }

    /**
     * The page's own shade for turning, put on once: setting a new foreground asks for a layout,
     * which would come back here on every frame. Its alpha alone changes after that.
     */
    private fun shadeOf(page: View): android.graphics.drawable.ColorDrawable {
        (page.getTag(R.id.tag_turn_shade) as? android.graphics.drawable.ColorDrawable)?.let { return it }
        val shade = android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK).apply { alpha = 0 }
        page.foreground = shade
        page.setTag(R.id.tag_turn_shade, shade)
        return shade
    }

    /** One item of the pager: a page, or a spread of two pages (the right one first). */
    private class ReaderPageHolder(
        val root: LinearLayout,
        val scrolls: List<NestedScrollView>,
        val contents: List<LinearLayout>,
    ) : RecyclerView.ViewHolder(root)

    private inner class PageAdapter : RecyclerView.Adapter<ReaderPageHolder>() {
        override fun getItemCount() = if (spread) (readerPages.size + 1) / 2 else readerPages.size

        /** How many pages an item holds. */
        override fun getItemViewType(position: Int) = if (spread) 2 else 1

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): ReaderPageHolder {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                // The first page of a spread on the right, as in the printed mushaf.
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                // The open mushaf: one frame round both pages (its colours set when bound).
                if (type == 2) setPadding(spreadInset, spreadInset, spreadInset, spreadInset)
            }
            val scrolls = ArrayList<NestedScrollView>()
            val contents = ArrayList<LinearLayout>()
            repeat(type) { i ->
                if (i > 0) {
                    // The spine between the two pages: one line from top to bottom.
                    row.addView(View(ctx).apply { setBackgroundColor((inkDim and 0x00FFFFFF) or 0x4D000000) },
                        LinearLayout.LayoutParams(spreadGap, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                val content = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(0, (8 * d).toInt(), 0, 0)
                }
                val scroll = NestedScrollView(ctx).apply {
                    isNestedScrollingEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    isVerticalScrollBarEnabled = false
                    // A page of the open mushaf sits inside its frame (measured in updateReaderPages).
                    if (type == 2) setPadding(framePad, framePad, framePad, framePad)
                    addView(content)
                }
                row.addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                scrolls += scroll
                contents += content
            }
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            }
            return ReaderPageHolder(root, scrolls, contents)
        }

        override fun onBindViewHolder(holder: ReaderPageHolder, position: Int) {
            val ctx = holder.root.context
            val first = pageAt(position)
            holder.root.contentDescription = if (holder.contents.size > 1 && first + 1 < readerPages.size)
                t("صفحة {0} وصفحة {1}", QuranData.arabicDigits(first + 1), QuranData.arabicDigits(first + 2))
            else t("صفحة {0}", QuranData.arabicDigits(first + 1))
            holder.root.removeViews(1, holder.root.childCount - 1)
            holder.contents.forEachIndexed { i, content ->
                val scroll = holder.scrolls[i]
                scroll.scrollTo(0, 0)
                // Pages are opaque: the next one lies under the turning leaf (turnPages). No card
                // round them: two pages filling the screen, the spine's line between (the user).
                scroll.background = android.graphics.drawable.ColorDrawable(if (paper) pageColor else ctx.getColor(R.color.bg))
                content.removeAllViews()
                val p = first + i
                // The last spread of an odd count has its left page empty.
                scroll.visibility = if (p < readerPages.size) View.VISIBLE else View.INVISIBLE
                val page = readerPages.getOrNull(p) ?: return@forEachIndexed
                val size = pageTextSize(p)
                for (slice in page.slices) {
                    slice.surahHeading?.let { surah ->
                        content.addView(SurahHeader(ctx).apply {
                            bindHeader(this, surah)
                            // The heading was measured at the chosen size; only the ayahs are fitted.
                            basmala.textSize = if (fixedSize) size else textSize
                        })
                    }
                    content.addView(newReaderText(ctx).apply {
                        val end = slice.endCharacter.takeIf { it != WHOLE_AYAH }
                        val item = Item.Text(slice.start.ayah, slice.lastAyah + 1, slice.start.character, end)
                        bindText(this, item, size)
                        setTextColor(ink)
                    })
                }
            }
            // Room for the fixed row of arrows over it, which stays still while the pages turn.
            holder.root.addView(pageFooter(first, readerPages.size) {}.apply { visibility = View.INVISIBLE })
        }
    }

    /**
     * Page number between previous and next buttons, laid out in the turning direction.
     */
    private fun pageFooter(p: Int, count: Int, step: Int = 1, onPage: (Int) -> Unit): View {
        val ctx = requireContext()
        fun arrow(next: Boolean) = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_arrow_back)
            rotation = if (next) 180f else 0f
            contentDescription = if (next) t("الصفحة التالية") else t("الصفحة السابقة")
            val target = p + if (next) step else -step
            isEnabled = target in 0 until count
            setOnClickListener { onPage(target) }
            // On a wide screen the bar is half as tall (the user, 2026-11-25).
            if (wideReader) {
                insetTop = 0
                insetBottom = 0
                minHeight = (BOTTOM_BAR_DP * d).toInt()
                minimumHeight = minHeight
                iconSize = (14 * d).toInt()
                setPadding(0, 0, 0, 0)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                layoutParams = LinearLayout.LayoutParams((36 * d).toInt(), (BOTTOM_BAR_DP * d).toInt())
            }
        }
        return LinearLayout(ctx).apply {
            layoutDirection = if (pagesRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (2 * d).toInt())
            addView(arrow(next = false))
            // With the scrubber on, its thumb shows the number and it fills the row between the arrows.
            if (scrubberOn) addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
            else addView(TextView(ctx).apply {
                setTag(R.id.tag_font_scaled, true)
                // Both numbers when two pages show.
                text = if (step == 2 && p + 1 < count) "— ${QuranData.arabicDigits(p + 1)} · ${QuranData.arabicDigits(p + 2)} —"
                    else "— ${QuranData.arabicDigits(p + 1)} —"
                textSize = 13f
                setTextColor(inkDim)
                setPadding((20 * d).toInt(), 0, (20 * d).toInt(), 0)
            })
            addView(arrow(next = true))
        }
    }
}

/** On a wide screen, the Mushaf's top strip and bottom bar this tall (half the usual 48 dp + padding). */
private const val COMPACT_BAR_DP = 32

/** On a wide screen, the Mushaf's bottom bar (arrows and page slider) this tall: half again (the user). */
private const val BOTTOM_BAR_DP = 16

/** One tap of A+ / A−; split pages shrink by at most this much to take the next ayah. */
private const val FONT_STEP = 2f
/** How far a split page's text may grow past the chosen size to fill its height. */
private const val SPLIT_MAX_GROWTH = 1.25f
/** The key of a King Fahd layout, whose size is fitted rather than chosen. */
private const val MADANI_SIZE = -1f
/** The size the King Fahd pages are measured at before fitting, and the smallest allowed. */
private const val MADANI_BASE = 24f
private const val MADANI_MIN = 12f
/** Tighter lines with the King Fahd pages, so a whole printed page fits at a readable size. */
private const val MADANI_LINE_SPACING = 1.0f
/** The scrolling view's line spacing at the regular choice. */
private const val QURAN_SCROLL_LINE_SPACING = 1.75f
/** What the close, regular and wide choices do to the line spacing. */
private val LINE_GAP_SCALE = floatArrayOf(0.7f, 1f, 1.14f)
