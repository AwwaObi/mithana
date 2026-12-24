package com.adhan.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.tabs.TabLayout
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread

/**
 * Opened when the widget is placed, from the launcher's long-press "Settings", or from the app.
 * Every change re-renders the real widget views in the preview above the controls.
 */
class WidgetConfigActivity : AppCompatActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var style: WidgetStyle
    private lateinit var originalStyle: WidgetStyle
    private lateinit var editImage: File
    private var previewKind = WidgetRenderer.Kind.ROW
    /** Size (dp) being previewed; starts at the widget's real size when the launcher reports it. */
    private var previewSize = 320 to 150
    private var previewIsReal = false
    /** Cell label for the current preview, e.g. "4×2"; shown in layout hints. */
    private var previewCells = "4×2"
    /** Chip id → WidgetStyle.LAYOUT_* for the layout chips currently shown. */
    private var layoutChipIds = mapOf<Int, Int>()
    /** True while controls are being set from code, so their listeners don't fire back. */
    private var syncing = false

    private lateinit var previewArea: FrameLayout
    private lateinit var compactPreview: FrameLayout
    private var latestPreview: RemoteViews? = null
    private lateinit var groupColors: View
    private lateinit var groupColor2: View
    private lateinit var groupImage: View
    private lateinit var groupBorderColor: View
    private lateinit var lblDim: TextView
    private lateinit var lblTransparency: TextView
    private lateinit var lblRadius: TextView
    private lateinit var lblBorder: TextView
    private lateinit var lblTextSize: TextView
    private lateinit var slDim: Slider
    private lateinit var slTransparency: Slider
    private lateinit var slRadius: Slider
    private lateinit var slBorder: Slider
    private lateinit var slTextSize: Slider
    private lateinit var swSystemRadius: MaterialSwitch
    private lateinit var btnFont: MaterialButton
    /** Naqsh's separate clock/day editor, built only when that composition is selected. */
    /** Naqsh's groups in the tabs, by part ([PART_CLOCK] …); shown only for Naqsh. */
    private val naqshGroups = linkedMapOf<String, View>()
    private var naqshBuilt = false
    private lateinit var naqshClockColors: LinearLayout
    private lateinit var naqshDayColors: LinearLayout
    private lateinit var btnNaqshDayFont: MaterialButton
    private lateinit var btnNaqshClockFont: MaterialButton
    private lateinit var naqshLineColors: LinearLayout
    private lateinit var naqshIconColors: LinearLayout
    private lateinit var naqshClockOutline: LinearLayout
    private lateinit var naqshDayOutline: LinearLayout
    private lateinit var naqshLineOutline: LinearLayout
    private var naqshClockInk: Choices? = null
    private var naqshDayInk: Choices? = null
    private var naqshOrder: Choices? = null
    private var naqshTimeFormat: Choices? = null
    private var naqshNextMode: Choices? = null
    /** Rows shown only when they apply (outline width, the day's font and ink). */
    private var naqshClockStrokeRow: View? = null
    private var naqshKnockGapRow: View? = null
    private var naqshDayInkRow: View? = null
    private var naqshDayStrokeRow: View? = null
    // «خط مئذنة الثاني»: its own width (100–165%, joins only) and ink grain, in place of the general width.
    private var naqshDayWidthRow: View? = null
    private var midhanaWidthRow: View? = null
    private var midhanaTextureRow: View? = null
    private val naqshSliders = mutableListOf<NaqshSlider>()
    private val naqshSwitches = mutableListOf<NaqshSwitch>()
    /** Per-part size sliders with their labels, in [SIZE_PARTS] order. */
    private val sizeSliders = mutableListOf<Pair<TextView, Slider>>()
    private lateinit var switches: List<Pair<MaterialSwitch, (Boolean) -> Unit>>
    private lateinit var switchValues: () -> List<Boolean>
    /** Whether the extra five size presets are expanded. */
    private var showMoreSizes = false
    /** Sizes start folded away; this opens them on request. */
    private var sizeChosen = false
    /** The fixed «الأذان» panel can be opened to choose another layout. */
    private var fixedExpanded = false

    private lateinit var bgType: Choices
    private lateinit var gradientDir: Choices
    private lateinit var ornament: Choices
    private lateinit var font: Choices
    private lateinit var digits: Choices
    private lateinit var highlight: Choices
    private lateinit var footer: Choices
    private lateinit var cgLayout: ChipGroup
    private lateinit var cgExtraLayout: ChipGroup
    private lateinit var btnMoreLayouts: MaterialButton
    private var showExtraLayouts = false
    private lateinit var lblLayoutHint: TextView
    private lateinit var lblLayoutNote: TextView

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importImage(uri)
        } else if (!hasImage()) {
            // Picker cancelled and there is no image to show → fall back to a color.
            style.bgType = WidgetStyle.BG_SOLID
            syncControls()
            updatePreview()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppFonts.applyTo(this)
        super.onCreate(savedInstanceState)
        AdhanApp.applyDarkAccent(this)
        enableEdgeToEdge()
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // If the user backs out while placing the widget, the launcher removes it.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        L.direct(window)
        setContentView(R.layout.activity_widget_config)
        AppFonts.enlargeTexts(window.decorView)
        // «تخصيص نقش» from the app opens straight on Naqsh's settings.
        if (intent.getBooleanExtra(EXTRA_OPEN_NAQSH, false)) window.decorView.post { openNaqshSection() }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        style = WidgetStyle.load(this, widgetId)
        style.widgetId = widgetId
        originalStyle = style.copy()
        editImage = File(cacheDir, "bg_edit_$widgetId.jpg")
        // Android recreated this screen mid-edit (a turned screen, a theme change, the app sent
        // away and back): the unsaved design and its picture carry on. A fresh opening starts clean.
        val draft = if (savedInstanceState?.getBoolean(STATE_DRAFT) == true) WidgetStyle.loadDraft(this, widgetId) else null
        if (draft != null) {
            style = draft
            style.widgetId = widgetId
        } else {
            editImage.delete()
        }
        WidgetStyle.deleteDraft(this, widgetId)

        val (launcherSizes, exactSizes) = PrayerWidgetProvider.sizesOf(
            this, AppWidgetManager.getInstance(this), widgetId,
        )
        val density = resources.displayMetrics.density
        val screenWidth = resources.configuration.screenWidthDp.takeIf { it > 0 }
            ?: (resources.displayMetrics.widthPixels / density).toInt()
        val screenHeight = resources.configuration.screenHeightDp.takeIf { it > 0 }
            ?: (resources.displayMetrics.heightPixels / density).toInt()
        previewSize = WidgetRenderer.previewSizeFor(
            launcherSizes.map { it.width.toInt() to it.height.toInt() }, screenWidth, screenHeight,
        ) ?: PREVIEW_SIZE.getValue(previewKind)
        previewKind = WidgetRenderer.kindFor(style, previewSize.first, previewSize.second)
        previewCells = PREVIEW_CELLS.getValue(previewKind)
        previewIsReal = exactSizes

        bindViews()
        // The fixed design's explanation opens from a (!) after its title; the other hints only
        // restate their option, so they are not shown (the user, 2026-12-02).
        findViewById<TextView>(R.id.lblFixedHint)?.let { InfoHints.fold(it) }
        for (id in intArrayOf(R.id.lblAppearance, R.id.lblColorHint, R.id.lblPartsHint, R.id.lblLayoutHint)) {
            findViewById<View>(id)?.visibility = View.GONE
        }
        setupListeners()
        syncControls()
        updatePreview()
        updateDraftState()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::style.isInitialized || isFinishing) return
        WidgetStyle.saveDraft(this, widgetId, style)
        outState.putBoolean(STATE_DRAFT, true)
    }

    private class PreviewScrollBehavior : AppBarLayout.Behavior() {
        private var lastDragDelta = 0

        override fun onNestedPreScroll(
            parent: CoordinatorLayout,
            child: AppBarLayout,
            target: View,
            dx: Int,
            dy: Int,
            consumed: IntArray,
            type: Int,
        ) {
            if (type == ViewCompat.TYPE_TOUCH && dy != 0) lastDragDelta = dy
            super.onNestedPreScroll(parent, child, target, dx, dy, consumed, type)
        }

        override fun onStopNestedScroll(
            parent: CoordinatorLayout,
            child: AppBarLayout,
            target: View,
            type: Int,
        ) {
            super.onStopNestedScroll(parent, child, target, type)
            if (type == ViewCompat.TYPE_TOUCH) {
                // A short downward drag should finish revealing the tall preview header.
                if (lastDragDelta < 0 && topAndBottomOffset < 0) child.setExpanded(true, true)
                lastDragDelta = 0
            }
        }
    }

    /** A tablet or a wide open fold: the preview stays beside the settings instead of over them. */
    private val sideBySide get() = resources.configuration.screenWidthDp >= SPLIT_DP

    /** The preview, its sizes and wallpaper on the start side; the tabs and their settings beside them. */
    private fun splitEditor(appBar: AppBarLayout) {
        val coordinator = appBar.parent as CoordinatorLayout
        val root = coordinator.parent as LinearLayout
        val header = appBar.getChildAt(0) as LinearLayout
        // Nothing folds away: the preview is always on screen.
        (header.layoutParams as AppBarLayout.LayoutParams).scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_NO_SCROLL
        val pane = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tabs = findViewById<View>(R.id.tabs)
        while (header.getChildAt(0) !== tabs) header.getChildAt(0).let { header.removeView(it); pane.addView(it) }
        val at = root.indexOfChild(coordinator)
        val params = coordinator.layoutParams
        root.removeView(coordinator)
        root.addView(LinearLayout(this).apply {
            layoutDirection = L.direction
            addView(androidx.core.widget.NestedScrollView(this@WidgetConfigActivity).apply { addView(pane) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            addView(coordinator, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }, at, params)
        // The whole editor held to a page's width on a large tablet, its buttons too.
        val side = (resources.configuration.screenWidthDp - PAGE_DP).coerceAtLeast(0) / 2
        for (i in 0 until root.childCount) (root.getChildAt(i).layoutParams as LinearLayout.LayoutParams).apply {
            marginStart = dp(side)
            marginEnd = dp(side)
        }
    }

    private fun bindViews() {
        val appBar = findViewById<AppBarLayout>(R.id.widgetConfigAppBar)
        appBar.setBackgroundColor(getColor(R.color.bg))
        if (sideBySide) splitEditor(appBar) else appBar.addHeaderToggle(findViewById<MaterialToolbar>(R.id.toolbar))
        (appBar.layoutParams as CoordinatorLayout.LayoutParams).behavior = PreviewScrollBehavior()
        previewArea = findViewById(R.id.previewArea)
        val previewWall = findViewById<View>(R.id.previewWall)
        compactPreview = findViewById(R.id.compactPreview)
        compactPreview.clipToOutline = true
        floatCompactPreview(appBar)
        appBar.addOnOffsetChangedListener(AppBarLayout.OnOffsetChangedListener { _, offset ->
            if (previewWall.height == 0) return@OnOffsetChangedListener
            setCompact(previewWall.bottom + offset <= 0)
        })
        // A closed floating preview comes back from here (it stays closed until then).
        compactRestore = FloatControls.restoreButton(appBar.parent as ViewGroup, Gravity.BOTTOM or Gravity.START, dp(16)) {
            FloatControls.setClosed(this, COMPACT_KEY, false)
            setCompact(compactWanted)
        }
        groupColors = findViewById(R.id.groupColors)
        groupColor2 = findViewById(R.id.groupColor2)
        groupImage = findViewById(R.id.groupImage)
        groupBorderColor = findViewById(R.id.groupBorderColor)
        lblDim = findViewById(R.id.lblDim)
        lblTransparency = findViewById(R.id.lblTransparency)
        lblRadius = findViewById(R.id.lblRadius)
        lblBorder = findViewById(R.id.lblBorder)
        lblTextSize = findViewById(R.id.lblTextSize)
        slDim = findViewById(R.id.slDim)
        slTransparency = findViewById(R.id.slTransparency)
        slRadius = findViewById(R.id.slRadius)
        slBorder = findViewById(R.id.slBorder)
        slTextSize = findViewById(R.id.slTextSize)
        swSystemRadius = findViewById(R.id.swSystemRadius)
        (swSystemRadius.parent as ViewGroup).addView(cornerShapeChoice(), 0)
        btnFont = findViewById(R.id.btnFont)
        buildSizeSliders()
        findViewById<MaterialButton>(R.id.btnMoreSizes).setOnClickListener {
            showMoreSizes = !showMoreSizes
            updateEditorVisibility()
        }
        findViewById<MaterialButton>(R.id.btnSizeSummary).setOnClickListener {
            sizeChosen = !sizeChosen
            updateEditorVisibility()
        }
        findViewById<MaterialButton>(R.id.btnFixedChange).setOnClickListener {
            fixedExpanded = true
            updateEditorVisibility()
            findViewById<com.google.android.material.tabs.TabLayout>(R.id.tabs).getTabAt(2)?.select()
        }
    }

    /** One slider for each part of the widget (header, next prayer, countdown, names, times). */
    private fun buildSizeSliders() {
        val group = findViewById<LinearLayout>(R.id.groupSizes)
        SIZE_PARTS.forEach { (_, _, set) ->
            val label = TextView(this).apply {
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(getColor(R.color.on_surface_variant))
            }
            val slider = Slider(this).apply {
                valueFrom = 50f
                valueTo = 300f
                stepSize = 5f
                labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
                isTickVisible = false
            }
            slider.onUser { set(style, it) }
            group.addView(label)
            group.addView(slider)
            sizeSliders += label to slider
        }
        findViewById<MaterialButton>(R.id.btnResetSizes).setOnClickListener {
            SIZE_PARTS.forEach { (_, _, set) -> set(style, 100) }
            syncControls()
            updatePreview()
        }
    }

    private lateinit var appearance: Choices

    /** Any colour or design picked by hand ends "follow the phone". */
    private fun custom() {
        if (!style.followSystem) return
        style.followSystem = false
        syncing = true
        appearance.select(1)
        syncing = false
        updateAppearanceNote()
    }

    /** Rounded or chamfered (the app's own shape) corners; colour presets leave it as is. */
    /** Re-checks every corner-shape toggle after the style changes as a whole (reset, preset). */
    private val shapeSyncs = mutableListOf<() -> Unit>()

    private fun cornerShapeChoice(): View = ChoiceBar(this).apply {
        isSingleSelection = true
        isSelectionRequired = true
        val round = MaterialButton(this@WidgetConfigActivity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            id = View.generateViewId()
            text = t("دائرية")
        }
        val cut = MaterialButton(this@WidgetConfigActivity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            id = View.generateViewId()
            text = t("مشطوفة")
        }
        addView(cut, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(round, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        check(if (style.cut) cut.id else round.id)
        shapeSyncs += { if (checkedButtonId != (if (style.cut) cut.id else round.id)) check(if (style.cut) cut.id else round.id) }
        addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            style.cut = id == cut.id
            updatePreview()
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
    }

    private fun updateAppearanceNote() {
        findViewById<TextView>(R.id.lblAppearance).text = if (style.followSystem) {
            t("بألوان مِئذنة: فاتح في الوضع الفاتح وداكن في الوضع الداكن، ويتبدّل مع جوالك تلقائياً.")
        } else {
            t("ألوانك أنت: اختر قالباً جاهزاً أو لوّن الخلفية والنص كما تحب.")
        }
    }

    private fun setupListeners() {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { requestClose() }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = requestClose()
        })
        findViewById<MaterialButton>(R.id.btnReset).setOnClickListener { askRestore() }
        setupWallpaper()

        appearance = Choices(findViewById(R.id.cgAppearance), listOf(t("حسب الجوال (فاتح / داكن)"), t("مخصص"))) {
            style.followSystem = it == 0
            if (style.followSystem) {
                style.bgType = WidgetStyle.BG_SOLID
                style.resolveAppearance(this)
            }
        }

        buildSizeTiles()

        // Tabs
        val tabs = findViewById<TabLayout>(R.id.tabs)
        val pages = listOf<View>(findViewById(R.id.tabBg), findViewById(R.id.tabText), findViewById(R.id.tabContent))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                pages.forEachIndexed { i, p -> p.visibility = if (i == tab.position) View.VISIBLE else View.GONE }
                resetFootRoom()
                findViewById<androidx.core.widget.NestedScrollView>(R.id.scroll).scrollTo(0, 0)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })

        buildPresetTiles()
        setupTextTab()
        arrangeGroups()

        bgType = Choices(findViewById(R.id.cgBgType), listOf(t("لون"), t("تدرّج"), t("صورة"))) {
            custom()
            style.bgType = it
            if (it == WidgetStyle.BG_IMAGE && !hasImage()) launchPicker()
        }
        // The zellige ornament: with the background, alone (stays at 0% opacity), or none.
        findViewById<TextView>(R.id.lblOrnament).text = t("الزخرفة")
        ornament = Choices(findViewById(R.id.cgOrnament), listOf(t("مع الخلفية"), t("الزخرفة فقط"), t("بدون زخرفة"))) {
            style.ornament = it
        }
        gradientDir = Choices(findViewById(R.id.cgGradientDir), listOf(t("قطري"), t("أفقي"), t("عمودي"))) { style.gradientDir = it }
        font = Choices(findViewById(R.id.cgFont), listOf(t("عادي"), t("عريض"), t("رفيع"), t("مكثّف"))) { style.fontStyle = it }
        btnFont.setOnClickListener {
            AppFonts.pick(this, style.fontKey, title = t("خط الويدجت"), followApp = true) { key ->
                style.fontKey = key
                syncControls()
                updatePreview()
            }
        }
        digits = Choices(findViewById(R.id.cgDigits), listOf("123", "١٢٣")) { style.digits = it }
        highlight = Choices(findViewById(R.id.cgHighlight), listOf(t("خلفية ولون"), t("لون فقط"), t("بدون"))) { style.highlight = it }
        footer = Choices(
            findViewById(R.id.cgFooter),
            listOf(t("بدون"), t("تاريخ هجري"), t("الصلاة القادمة"), t("ذكر / دعاء"), t("الطقس"), t("شريط التقدم")),
        ) {
            // One bottom line: the dhikr here is the same as the «أذكار» switch, so they move together.
            style.footer = it
            style.showDhikr = it == WidgetStyle.FOOTER_DHIKR
        }
        cgLayout = findViewById(R.id.cgLayout)
        cgExtraLayout = findViewById(R.id.cgExtraLayout)
        btnMoreLayouts = findViewById(R.id.btnMoreLayouts)
        lblLayoutHint = findViewById(R.id.lblLayoutHint)
        lblLayoutNote = findViewById(R.id.lblLayoutNote)
        btnMoreLayouts.setOnClickListener {
            showExtraLayouts = !showExtraLayouts
            rebuildLayoutChips()
        }
        val layoutListener = ChipGroup.OnCheckedStateChangeListener { group, checked ->
            if (syncing || checked.isEmpty()) return@OnCheckedStateChangeListener
            val layout = layoutChipIds[checked.first()] ?: return@OnCheckedStateChangeListener
            group.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            syncing = true
            if (group == cgLayout) cgExtraLayout.clearCheck() else cgLayout.clearCheck()
            syncing = false
            style.layout = layout
            fixedExpanded = false
            syncControls()
            updatePreview()
        }
        cgLayout.setOnCheckedStateChangeListener(layoutListener)
        cgExtraLayout.setOnCheckedStateChangeListener(layoutListener)

        findViewById<MaterialButton>(R.id.btnPickImage).setOnClickListener { launchPicker() }

        slDim.onUser { style.dim = it }
        slTransparency.onUser {
            custom()
            style.opacity = 100 - it
        }
        slRadius.onUser { style.radiusDp = it }
        slBorder.onUser {
            custom()
            style.borderDp = it
            groupBorderColor.visibility = if (it > 0) View.VISIBLE else View.GONE
        }
        slTextSize.onUser { style.textScale = it }

        swSystemRadius.setOnCheckedChangeListener { _, checked ->
            if (syncing) return@setOnCheckedChangeListener
            style.radiusDp = if (checked) -1 else slRadius.value.toInt()
            syncControls()
            updatePreview()
        }

        switches = listOf(
            findViewById<MaterialSwitch>(R.id.swCity) to { v: Boolean -> style.showCity = v },
            findViewById<MaterialSwitch>(R.id.swHijri) to { v: Boolean -> style.showHijri = v },
            findViewById<MaterialSwitch>(R.id.swGregorian) to { v: Boolean -> style.showGregorian = v },
            findViewById<MaterialSwitch>(R.id.swSunrise) to { v: Boolean -> style.showSunrise = v },
            findViewById<MaterialSwitch>(R.id.swCountdown) to { v: Boolean -> style.showCountdown = v },
            findViewById<MaterialSwitch>(R.id.swAmPm) to { v: Boolean -> style.showAmPm = v },
            findViewById<MaterialSwitch>(R.id.swDhikr) to { v: Boolean -> style.showDhikr = v },
            findViewById<MaterialSwitch>(R.id.swWeather) to { v: Boolean -> style.showWeather = v },
            findViewById<MaterialSwitch>(R.id.swNaqshDetails) to { v: Boolean -> style.showNaqshDetails = v },
            findViewById<MaterialSwitch>(R.id.swImams) to { v: Boolean -> style.showImams = v },
            findViewById<MaterialSwitch>(R.id.swIqamaBar) to { v: Boolean -> style.showIqamaBar = v },
            findViewById<MaterialSwitch>(R.id.swTimeColors) to { v: Boolean -> style.showTimeColors = v },
        )
        switchValues = {
            listOf(
                style.showCity, style.showHijri, style.showGregorian, style.showSunrise, style.showCountdown,
                style.showAmPm, style.showDhikr, style.showWeather, style.showNaqshDetails, style.showImams,
                style.showIqamaBar, style.showTimeColors,
            )
        }
        switches.forEach { (sw, set) ->
            sw.setOnCheckedChangeListener { _, checked ->
                if (syncing) return@setOnCheckedChangeListener
                set(checked)
                updateSizeSliders()
                updateEditorVisibility()
                updatePreview()
            }
        }

        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener { save() }
    }

    /** Pushes [style] into every control. */
    private fun syncControls() {
        shapeSyncs.forEach { it() }
        syncing = true
        appearance.select(if (style.followSystem) 0 else 1)
        bgType.select(style.bgType)
        gradientDir.select(style.gradientDir)
        ornament.select(style.ornamentMode())
        font.select(style.fontStyle)
        digits.select(style.digits)
        highlight.select(style.highlight)
        footer.select(if (style.footer == WidgetStyle.FOOTER_NONE && style.showDhikr) WidgetStyle.FOOTER_DHIKR else style.footer)


        groupColors.visibility = if (style.bgType == WidgetStyle.BG_IMAGE) View.GONE else View.VISIBLE
        groupColor2.visibility = if (style.bgType == WidgetStyle.BG_GRADIENT) View.VISIBLE else View.GONE
        groupImage.visibility = if (style.bgType == WidgetStyle.BG_IMAGE) View.VISIBLE else View.GONE
        groupBorderColor.visibility = if (style.borderDp > 0) View.VISIBLE else View.GONE

        slDim.setSafe(style.dim)
        slTransparency.setSafe(100 - style.opacity)
        swSystemRadius.isChecked = style.radiusDp < 0
        slRadius.isEnabled = style.radiusDp >= 0
        if (style.radiusDp >= 0) slRadius.setSafe(style.radiusDp)
        slBorder.setSafe(style.borderDp)
        if (::slOutline.isInitialized) {
            slOutline.setSafe(style.textOutline)
            groupOutlineColor.visibility = if (style.textOutline > 0) View.VISIBLE else View.GONE
        }
        slTextSize.setSafe(style.textScale)
        updateSizeSliders()
        switches.zip(switchValues()).forEach { (pair, value) -> pair.first.isChecked = value }
        syncNaqshControls()
        syncing = false

        updateLabels()
        updateAppearanceNote()
        refreshPresetMarks()
        refreshSwatches()
        rebuildLayoutChips()
        updateEditorVisibility()
    }

    /** A size slider only for what the widget shows now (a part switched off has nothing to size). */
    private fun updateSizeSliders() {
        val wasSyncing = syncing
        syncing = true
        val visibleSizes = WidgetRenderer.visibleSizeTargets(style, fitSize().first, fitSize().second)
        SIZE_PARTS.zip(sizeSliders).forEachIndexed { index, (part, views) ->
            val visible = SIZE_PART_TARGETS[index] in visibleSizes
            views.first.visibility = if (visible) View.VISIBLE else View.GONE
            views.second.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) views.second.setSafe(part.second(style))
        }
        syncing = wasSyncing
    }

    /**
     * Hides controls that the chosen composition cannot use. The «الأذان» wordmark is a fixed
     * design, so it gets one compact note instead of the three full option tabs.
     */
    private fun updateEditorVisibility() {
        val (w, h) = fitSize()
        val fixed = false
        findViewById<View>(R.id.fixedPanel).visibility = View.GONE
        findViewById<View>(R.id.tabs).visibility = if (fixed) View.GONE else View.VISIBLE
        findViewById<View>(R.id.scroll).visibility = if (fixed) View.GONE else View.VISIBLE
        val moreSizes = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnMoreSizes)
        val sizeSummary = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnSizeSummary)
        moreSizes.visibility = if (sizeChosen && !fixed) View.VISIBLE else View.GONE
        findViewById<View>(R.id.sizeRow).visibility = if (sizeChosen) View.VISIBLE else View.GONE
        findViewById<View>(R.id.sizeRow2).visibility =
            if (sizeChosen && !fixed && showMoreSizes) View.VISIBLE else View.GONE
        findViewById<View>(R.id.sizeRow3).visibility =
            if (sizeChosen && !fixed && showMoreSizes) View.VISIBLE else View.GONE
        sizeSummary.visibility = View.VISIBLE
        sizeSummary.text =
            if (sizeChosen) t("إخفاء المقاسات")
            // A size picked to try differs from the widget's own on the home screen: say so.
            else if (!previewIsReal && widgetId > 0) t("معاينة مقاس آخر · {0}", WidgetsFragment.cells(previewCells))
            else t("عرض المقاسات · {0}", WidgetsFragment.cells(previewCells))
        moreSizes.text = if (showMoreSizes) t("مقاسات أقل") else t("المزيد من المقاسات")

        // What this layout and size have room for, whatever is switched on now: a switch must stay
        // in place after it is turned off, or the part could never be turned back on.
        val targets = WidgetRenderer.visibleSizeTargets(
            style.copy(
                showCity = true, showHijri = true, showGregorian = true,
                showCountdown = true, showDhikr = true, showIqamaBar = true,
            ),
            w, h,
        )
        fun show(id: Int, visible: Boolean) {
            findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
        }
        // Only the options that change what this design draws at this size (see [WidgetRenderer.editorCaps]).
        val caps = WidgetRenderer.editorCaps(style, w, h)
        val names = WidgetRenderer.SizeTarget.PRAYER_NAMES in targets
        val times = WidgetRenderer.SizeTarget.PRAYER_TIMES in targets
        val iqama = WidgetRenderer.SizeTarget.IQAMA in targets
        val naqsh = style.layout == WidgetStyle.LAYOUT_NAQSH && WidgetRenderer.extraLayoutSuits(style.layout, w, h)

        show(R.id.swCity, caps.city)
        show(R.id.swHijri, caps.dates)
        show(R.id.swGregorian, caps.dates)
        show(R.id.swSunrise, caps.sunrise)
        show(R.id.swCountdown, caps.countdown)
        show(R.id.swAmPm, caps.amPm)
        // With the app on 24 hours, ص/م is never written: say so instead of a switch that does nothing.
        findViewById<MaterialSwitch>(R.id.swAmPm).apply {
            val h24 = AppPrefs.use24h(this@WidgetConfigActivity)
            isEnabled = !h24
            text = getString(R.string.ui_046) + if (h24) "\n" + t("لا يلزم: التطبيق على نظام 24 ساعة") else ""
        }
        // The dhikr is one of the bottom-line choices below, not a switch of its own.
        show(R.id.swDhikr, false)
        show(R.id.swWeather, caps.weather)
        // Naqsh's bottom line has its own group («السطر السفلي») now.
        show(R.id.swNaqshDetails, false)
        show(R.id.swImams, style.layout == WidgetStyle.LAYOUT_MOSQUE && Imams.haramOf(AppPrefs.mosqueName(this)) != null)
        show(R.id.grpFooter, caps.footer)
        show(R.id.cgFooter, caps.footer)
        show(R.id.swIqamaBar, iqama)
        show(R.id.swTimeColors, true)
        show(R.id.cardInfo, caps.city || caps.dates || caps.weather)
        show(R.id.cardTimes, names || times || caps.countdown || caps.amPm)
        show(R.id.lblFontStyle, caps.weight)
        show(R.id.cgFont, caps.weight)
        show(R.id.lblTextSize, caps.scale)
        show(R.id.slTextSize, caps.scale)
        show(R.id.lblHighlight, caps.highlight)
        show(R.id.cgHighlight, caps.highlight)
        // Naqsh's general font is the font of its two lines (its clock and day have their own).
        findViewById<TextView>(R.id.lblWidgetFont).text = if (naqsh) t("خط السطرين") else getString(R.string.ui_027)
        updateBackgroundVisibility()
    }

    /**
     * A mosque widget set to one of the Harams is drawn over the Haram's photo: the colour,
     * gradient, picture, transparency and border it would cover are hidden, with a note. With
     * «ألوان حسب الوقت» on, the colours come from the time of day: a note says where they come from.
     */
    private fun updateBackgroundVisibility() {
        val (w, h) = fitSize()
        val haram = WidgetRenderer.showsHaramPhoto(this, style, w, h)
        fun show(id: Int, visible: Boolean) {
            findViewById<View>(id)?.visibility = if (visible) View.VISIBLE else View.GONE
        }
        listOf(R.id.lblBgType, R.id.cgBgType, R.id.lblOrnament, R.id.cgOrnament, R.id.lblTransparency, R.id.slTransparency, R.id.lblBorder, R.id.slBorder)
            .forEach { show(it, !haram) }
        if (haram) {
            show(R.id.groupColors, false)
            show(R.id.groupColor2, false)
            show(R.id.groupImage, false)
            show(R.id.groupBorderColor, false)
        }
        findViewById<TextView>(R.id.lblBgNote).apply {
            text = when {
                haram -> t("الخلفية صورة الحرم المختار في الإعدادات، وتتغيّر كل ساعة")
                style.showTimeColors -> t("الألوان الآن حسب وقت اليوم؛ أطفئ «ألوان حسب الوقت» لتظهر ألوانك")
                else -> ""
            }
            visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
    }

    /** Keeps common layouts visible and folds the additional compositions into their own section. */
    private fun rebuildLayoutChips() {
        val (w, h) = fitSize()
        val basicOptions = listOf(WidgetStyle.LAYOUT_AUTO to t("مواقيت اليوم (يتغيّر مع المقاس)")) +
            WidgetRenderer.LAYOUT_OF
                .filterKeys { WidgetRenderer.suits(it, w, h) }
                .map { (kind, layout) -> layout to kind.label }
        val extraOptions = WidgetRenderer.EXTRA_LAYOUTS.filter { (layout, _) -> WidgetRenderer.extraLayoutSuits(layout, w, h) }
            .map { (layout, label) -> layout to label }
        // Keep the active extra layout visible when collapsed, so its selection is never hidden.
        val visibleExtras = if (showExtraLayouts) extraOptions else extraOptions.filter { it.first == style.layout }

        val wasSyncing = syncing
        syncing = true
        fun populate(group: ChipGroup, options: List<Pair<Int, String>>): Map<Int, Int> {
            group.removeAllViews()
            val ids = mutableMapOf<Int, Int>()
            options.forEach { (layout, label) ->
                val chip = layoutInflater.inflate(R.layout.item_choice_chip, group, false) as Chip
                chip.id = View.generateViewId()
                chip.text = label
                group.addView(chip)
                ids[chip.id] = layout
            }
            return ids
        }
        val basicIds = populate(cgLayout, basicOptions)
        val extraIds = populate(cgExtraLayout, visibleExtras)
        layoutChipIds = basicIds + extraIds
        cgExtraLayout.visibility = if (visibleExtras.isEmpty()) View.GONE else View.VISIBLE
        btnMoreLayouts.visibility = if (extraOptions.isEmpty()) View.GONE else View.VISIBLE
        btnMoreLayouts.text = if (showExtraLayouts) t("إخفاء التخطيطات الإضافية") else t("عرض تخطيطات إضافية ({0})", extraOptions.size)
        val selectedExtra = extraIds.entries.firstOrNull { it.value == style.layout }?.key
        if (selectedExtra != null) {
            cgLayout.clearCheck()
            cgExtraLayout.check(selectedExtra)
        } else {
            cgExtraLayout.clearCheck()
            val current = basicIds.entries.firstOrNull { it.value == style.layout }?.key ?: basicIds.keys.first()
            cgLayout.check(current)
        }
        syncing = wasSyncing

        lblLayoutHint.text = if (previewIsReal) {
            t("التخطيطات المناسبة لمقاس المعاينة الذي يوفّره المشغّل")
        } else {
            t("التخطيطات المناسبة لحجم {0} {1}", previewKind.label, WidgetsFragment.cells(previewCells))
        } + WidgetRenderer.layoutDescription(style.layout)?.let { "\n$it" }.orEmpty()
        // The saved choice doesn't suit this size: say what happens instead of hiding it silently.
        val chosen = WidgetRenderer.LAYOUT_OF.entries.firstOrNull { it.value == style.layout }?.key
        val extraLabel = WidgetRenderer.EXTRA_LAYOUTS[style.layout]
        val unsuitable = (chosen != null && !WidgetRenderer.suits(chosen, w, h)) ||
            (extraLabel != null && !WidgetRenderer.extraLayoutSuits(style.layout, w, h))
        if (unsuitable) {
            val name = chosen?.label ?: extraLabel.orEmpty()
            lblLayoutNote.text = t("تخطيط «{0}» ما يناسب هذا الحجم، فيظهر التخطيط التلقائي بداله.", name)
            lblLayoutNote.visibility = View.VISIBLE
        } else {
            lblLayoutNote.visibility = View.GONE
        }
    }

    /** "Title   value": the value in the accent colour and bold, so it reads at a glance. */
    private fun valueLabel(title: String, value: String): CharSequence {
        val s = android.text.SpannableStringBuilder(title).append("   ")
        val start = s.length
        s.append(value)
        s.setSpan(android.text.style.ForegroundColorSpan(getColor(R.color.primary)), start, s.length, 0)
        s.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, s.length, 0)
        return s
    }

    private fun updateLabels() {
        lblDim.text = valueLabel(t("تعتيم الصورة"), "${style.dim}٪")
        lblTransparency.text = valueLabel(t("الشفافية"), "${100 - style.opacity}٪")
        lblRadius.text = valueLabel(t("حجم الزوايا"), if (style.radiusDp < 0) t("حسب النظام") else "${style.radiusDp}")
        lblBorder.text = valueLabel(t("الإطار"), if (style.borderDp == 0) t("بدون") else "${style.borderDp}")
        if (::lblOutline.isInitialized) lblOutline.text = valueLabel(t("السماكة"), if (style.textOutline == 0) t("بدون") else "${style.textOutline}")
        lblTextSize.text = valueLabel(t("الحجم العام"), "${style.textScale}٪")
        SIZE_PARTS.zip(sizeSliders).forEach { (part, views) -> views.first.text = valueLabel(part.first, "${part.second(style)}٪") }
        val font = FontCatalog.byKey(WidgetRenderer.fontKey(this, style))
        btnFont.text = when {
            style.fontKey.isEmpty() -> t("مثل خط التطبيق ({0})", AppFonts.label(AppFonts.key(this)))
            else -> font?.label ?: t("خط الجوال")
        }
        btnFont.typeface = font?.let { runCatching { androidx.core.content.res.ResourcesCompat.getFont(this, it.font) }.getOrNull() }
            ?: android.graphics.Typeface.DEFAULT
        // Light and condensed are variants of the phone's font only.
        findViewById<TextView>(R.id.lblFontStyle).text = if (font == null) t("السماكة") else t("السماكة (عادي أو عريض لهذا الخط)")
        // Light and condensed do nothing with a chosen font, so only normal and bold are offered then.
        val styles = findViewById<ChipGroup>(R.id.cgFont)
        for (i in 2 until styles.childCount) styles.getChildAt(i).visibility = if (font == null) View.VISIBLE else View.GONE
        if (font != null && (style.fontStyle == WidgetStyle.FONT_LIGHT || style.fontStyle == WidgetStyle.FONT_CONDENSED)) {
            style.fontStyle = WidgetStyle.FONT_NORMAL
            this.font.select(style.fontStyle)
        }
    }

    private fun refreshSwatches() {
        buildSwatches(findViewById(R.id.rowColor1), style.color1) { style.color1 = it }
        buildSwatches(findViewById(R.id.rowColor2), style.color2) { style.color2 = it }
        buildSwatches(findViewById(R.id.rowText), style.textColor) { style.textColor = it }
        buildSwatches(findViewById(R.id.rowNumbers), style.numberColor, sameAsText = true) { style.numberColor = it }
        buildSwatches(findViewById(R.id.rowAccent), style.accentColor) { style.accentColor = it }
        buildSwatches(findViewById(R.id.rowBorder), style.borderColor, withAlpha = true) { style.borderColor = it }
        if (::rowOutline.isInitialized) buildSwatches(rowOutline, style.textOutlineColor) { style.textOutlineColor = it }
    }

    /** The room the widget has on the home screen at the preview's size (inside its clear margin): what fits is decided on it. */
    private fun fitSize(): Pair<Int, Int> = WidgetRenderer.innerSize(this, style, previewSize.first, previewSize.second)

    /** The big preview's widget views, to tell a tapped text from the background. */
    private var latestPreviewView: View? = null

    /** A copy with the time-of-day colours applied only to the preview. */
    private fun previewStyle(): WidgetStyle =
        if (style.showTimeColors) style.copy().also { it.applyTimeColors(this) } else style

    private fun updatePreview() {
        val (w, h) = previewSize
        val image = if (editImage.exists()) editImage else WidgetStyle.imageFile(this, widgetId)
        val rv = WidgetRenderer.build(this, previewStyle(), w, h, image, forHomeScreen = false)
        latestPreview = rv
        val view = renderPreview(rv, previewArea, 206)
        latestPreviewView = view
        if (compactPreview.visibility == View.VISIBLE) renderCompactPreview(rv)
        findViewById<PreviewTapLayer>(R.id.previewTap).apply {
            target = view
            onPart = { editPart(it) }
        }
        placeDayHandles(view)
        updateDraftState()
    }

    /** Where the day's name was when a handle went down: its box (px of the handles' view) and width. */
    private var dragStart: Triple<RectF, Float, Float>? = null

    /**
     * «خط مئذنة الثاني» in «نقش»: the two handles at the ends of the day's name in the big preview.
     * Dragging the right one widens or narrows the name with its left edge fixed, and the left one
     * with its right edge fixed (the place setting moves the name's centre to keep it so).
     */
    private fun placeDayHandles(preview: View) {
        val handles = findViewById<DayWidthHandles>(R.id.dayHandles) ?: return
        val canvasView = preview.findViewById<View>(R.id.naqsh_canvas)
        val (w, h) = previewSize
        val found = if (canvasView != null && WidgetRenderer.extraLayoutSuits(style.layout, w, h)) {
            runCatching { NaqshRenderer.midhanaDayBox(this, previewStyle(), w, h) }.getOrNull()
        } else null
        if (found == null) {
            handles.box = null
            return
        }
        handles.post {
            // The picture's place on screen, as the handles' view sees it (the preview is scaled).
            val r = android.graphics.Rect()
            if (!canvasView.getGlobalVisibleRect(r)) return@post
            val at = IntArray(2).also { handles.getLocationOnScreen(it) }
            val pic = RectF(r).apply { offset(-at[0].toFloat(), -at[1].toFloat()) }
            val (frac, baseFrac) = found
            val box = RectF(
                pic.left + frac.left * pic.width(), pic.top + frac.top * pic.height(),
                pic.left + frac.right * pic.width(), pic.top + frac.bottom * pic.height(),
            )
            handles.box = box
            handles.onStart = { dragStart = Triple(RectF(box), style.naqshDayWidth.toFloat(), baseFrac * pic.width()) }
            handles.onDrag = drag@{ right, dx ->
                val (startBox, startPercent, basePx) = dragStart ?: return@drag
                // Held to the widget's width, the name drawn is narrower than its width percent
                // says: the drag works from the full width, centred where the name is, so the
                // centre doesn't jump; and it can't widen, so it doesn't move either.
                val fullStart = basePx * startPercent / 100f
                val held = startBox.width() < fullStart - 1f
                val startLeft = if (held) startBox.centerX() - fullStart / 2f else startBox.left
                val (percent, left) = Midhana2.resize(basePx, startPercent, startLeft, dx, right)
                if (held && percent >= startPercent) return@drag
                val width = basePx * percent / 100f
                val center = (left + width / 2f - pic.left) / pic.width()
                val newWidth = Math.round(percent)
                // Past the place setting's range the other edge can't stay put: the drag stops there.
                val newX = NaqshRenderer.dayXFor(this, style, w, h, center) ?: return@drag
                if (newWidth == style.naqshDayWidth && newX == style.naqshDayX) return@drag
                style.naqshDayWidth = newWidth
                style.naqshDayX = newX
                updatePreview()
            }
            handles.onEnd = {
                dragStart = null
                syncControls()
            }
        }
    }

    /** The small floating preview, while the big one is scrolled away (unless closed). */
    private var compactWanted = false
    private var compactRestore: View? = null
    /** Closed by its «×»: gone until this screen opens again. */
    private var compactDismissed = false

    private fun setCompact(wanted: Boolean) {
        compactWanted = wanted
        val minimized = FloatControls.closed(this, COMPACT_KEY)
        val show = wanted && !minimized && !compactDismissed
        compactRestore?.visibility = if (wanted && minimized && !compactDismissed) View.VISIBLE else View.GONE
        if (show == (compactPreview.visibility == View.VISIBLE)) return
        compactPreview.animate().cancel()
        compactPreview.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            latestPreview?.let(::renderCompactPreview)
            compactPreview.alpha = 0f
            compactPreview.animate().alpha(1f).setDuration(150).start()
        } else {
            compactPreview.removeAllViews()
        }
    }

    private fun renderCompactPreview(rv: RemoteViews) {
        // The floating card: at most 220dp on its longer side (times the size set by its grip),
        // sized to the widget's shape.
        val (w, h) = previewSize
        val k = FloatControls.size(this, COMPACT_KEY)
        // Never bigger than the options area it floats over (16dp margins and 8dp to spare).
        val area = compactPreview.parent as View
        val density = resources.displayMetrics.density
        val roomW = if (area.width > 0) area.width / density - 48 - 16 else Float.MAX_VALUE
        val roomH = if (area.height > 0) area.height / density - 48 - 16 else Float.MAX_VALUE
        val s = minOf(220f * k / w, 220f * k / h, k, roomW / w, roomH / h).coerceAtLeast(0.05f)
        compactPreview.layoutParams = compactPreview.layoutParams.apply {
            width = dp((w * s).toInt() + 16)
            height = dp((h * s).toInt() + 16)
        }
        renderPreview(rv, compactPreview, (h * s).toInt(), boxWidth = w * s)
        // A cover over the live widget, which would otherwise take the touches for its own taps.
        compactPreview.addView(View(this).apply { setOnTouchListener(compactDrag) },
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // Its size from the four corners (the opposite corner stays put), and «—» / «×».
        val widgetColour = {
            val st = previewStyle()
            when (st.bgType) {
                WidgetStyle.BG_GRADIENT -> androidx.core.graphics.ColorUtils.blendARGB(st.color1, st.color2, 0.5f)
                WidgetStyle.BG_IMAGE -> getColor(R.color.surface)
                else -> st.color1
            }
        }
        // The handles sit 4dp outside the widget (it lies 8dp in from the card's edge) and follow
        // its corners: rounded or cut, as deep as they look at this size.
        val ring = dp(4).toFloat()
        compactPreview.addView(FloatControls.corners(this, { compactPreview }, { k }, 0.6f, 1.8f,
            inset = ring,
            cut = {
                val st = previewStyle()
                val r = BackgroundRenderer.radiusPx(this, st) * s
                // Parallel to the widget's edge at 4dp: a circle grows by the gap; a chamfer by (2 − √2) of it.
                if (st.cut) r + ring * (2f - kotlin.math.sqrt(2f)) else r + ring
            },
            round = { !previewStyle().cut },
            color = { FloatControls.contrastOf(widgetColour()) },
            base = widgetColour,
            anchor = { c -> when (c) { 0 -> 1f to 1f; 1 -> 0f to 1f; 2 -> 0f to 0f; else -> 1f to 0f } },
            bounds = {
                val at = IntArray(2).also { area.getLocationOnScreen(it) }
                android.graphics.Rect(at[0] + dp(8), at[1] + dp(8), at[0] + area.width - dp(8), at[1] + area.height - dp(8))
            },
            live = { now, fx, fy ->
                compactPreview.pivotX = compactPreview.width * fx
                compactPreview.pivotY = compactPreview.height * fy
                compactPreview.scaleX = now / k
                compactPreview.scaleY = now / k
            },
            done = { now ->
                FloatControls.setSize(this, COMPACT_KEY, now)
                // The corner that stayed put stays put after the redraw at the new size.
                val v = compactPreview
                val fx = v.pivotX / v.width.coerceAtLeast(1)
                val fy = v.pivotY / v.height.coerceAtLeast(1)
                val at = IntArray(2).also { v.getLocationOnScreen(it) }
                val px = at[0] + v.width * v.scaleX * fx
                val py = at[1] + v.height * v.scaleY * fy
                // After the touch is done: the redraw replaces the corners handling it.
                v.post {
                    v.scaleX = 1f
                    v.scaleY = 1f
                    latestPreview?.let(::renderCompactPreview)
                    v.doOnLayout {
                        val now2 = IntArray(2).also { v.getLocationOnScreen(it) }
                        v.translationX += px - (now2[0] + v.width * fx)
                        v.translationY += py - (now2[1] + v.height * fy)
                        keepCompactInside()
                    }
                }
            }),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // Every redraw (a new size, a turned screen): back inside if it no longer fits.
        compactPreview.doOnLayout { keepCompactInside() }
        // «—» tucks it away until «إرجاع»; «×» closes it for this visit, with no «إرجاع».
        // Bare icons (no chip behind them), a little higher and in from the corner handle (the user, 2026-12-02).
        compactPreview.addView(FloatControls.windowButtons(this, dp(28), bare = true,
            onMinimize = {
                FloatControls.setClosed(this, COMPACT_KEY, true)
                compactPreview.post { setCompact(compactWanted) }
            },
            onClose = {
                compactDismissed = true
                compactPreview.post { setCompact(compactWanted) }
            },
        ), FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(28), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(2)
            marginEnd = dp(14)
        })
    }

    /**
     * Once the big preview scrolls away, a small copy floats over the options (not a strip at the
     * bottom): it can be dragged anywhere, and a tap brings the big preview back.
     */
    private var compactDrag: View.OnTouchListener? = null

    /**
     * Keeps the floating preview inside the options area, 8dp short of each edge (either side,
     * RTL or LTR). When it is bigger than the area (it shouldn't be), its start/top edge wins.
     */
    private fun keepCompactInside() {
        val v = compactPreview
        val parent = v.parent as? View ?: return
        if (parent.width == 0 || v.width == 0) return
        val pad = dp(8)
        val minX = (pad - v.left).toFloat()
        val maxX = (parent.width - pad - v.right).toFloat()
        val minY = (pad - v.top).toFloat()
        val maxY = (parent.height - pad - v.bottom).toFloat()
        v.translationX = v.translationX.coerceAtMost(maxX).coerceAtLeast(minX)
        v.translationY = v.translationY.coerceAtMost(maxY).coerceAtLeast(minY)
    }

    private fun floatCompactPreview(appBar: AppBarLayout) {
        val coordinator = appBar.parent as CoordinatorLayout
        (compactPreview.parent as ViewGroup).removeView(compactPreview)
        coordinator.addView(compactPreview, CoordinatorLayout.LayoutParams(dp(236), dp(236)).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            setMargins(dp(16), dp(16), dp(16), dp(16))
        })
        compactPreview.elevation = dp(8).toFloat()
        compactPreview.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        compactPreview.contentDescription = t("معاينة الويدجت")
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        compactPreview.setOnClickListener {
            appBar.setExpanded(true, true)
            findViewById<androidx.core.widget.NestedScrollView>(R.id.scroll).smoothScrollTo(0, 0)
        }
        var moved = false
        compactDrag = View.OnTouchListener { _, e ->
            val v = compactPreview
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = v.translationX; startY = v.translationY; moved = false
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && Math.hypot(dx.toDouble(), dy.toDouble()) > dp(6)) moved = true
                    if (moved) {
                        v.translationX = startX + dx
                        v.translationY = startY + dy
                        keepCompactInside()
                    }
                }
                android.view.MotionEvent.ACTION_UP -> if (!moved) compactPreview.performClick()
            }
            true
        }
    }

    private fun renderPreview(rv: RemoteViews, area: FrameLayout, boxHeight: Int, boxWidth: Float? = null): View {
        val (w, h) = previewSize
        // Application context: the activity's AppCompat inflater would swap in views RemoteViews can't drive.
        val view = rv.apply(applicationContext, area)
        WidgetRenderer.matchCountdownDigits(view, style.digits)
        WidgetRenderer.applyMithanaFont(this, view, style)
        // Render at the real size (so the layout matches the home screen), then shrink to fit the box.
        val density = resources.displayMetrics.density
        val room = resources.displayMetrics.widthPixels / density
        val boxW = boxWidth ?: ((if (sideBySide) room.coerceAtMost(PAGE_DP.toFloat()) / 2 else room) - 32 - 24)
        // The floating copy gives its exact box (which may be bigger than the widget): fill it.
        val scale = if (boxWidth != null) minOf(boxW / w, boxHeight.toFloat() / h) else minOf(1f, boxW / w, boxHeight.toFloat() / h)
        // In a frame that draws the text outline over the live views (taps still find the views).
        val frame = WidgetOutline.Frame(this).apply {
            style = previewStyle()
            scaleX = scale
            scaleY = scale
            addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        area.removeAllViews()
        area.addView(frame, FrameLayout.LayoutParams(dp(w), dp(h), Gravity.CENTER))
        return view
    }

    /** Keep the save state visible and protect edits from an accidental back gesture. */
    private fun hasUnsavedChanges() = style != originalStyle || editImage.exists()

    private fun updateDraftState() {
        if (!::originalStyle.isInitialized) return
        val changed = hasUnsavedChanges()
        findViewById<MaterialToolbar>(R.id.toolbar).subtitle =
            if (changed) t("تغييرات غير محفوظة") else t("المعاينة مباشرة · احفظ لتطبيق التغييرات")
        // Keep this enabled for first-time widget placement: the launcher still needs RESULT_OK
        // even when the user accepts the default appearance without changing anything.
    }

    private fun requestClose() {
        if (!hasUnsavedChanges()) {
            finish()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(t("عندك تغييرات غير محفوظة"))
            .setMessage(t("احفظ التعديلات لتطبيقها على الويدجت، أو تجاهلها للرجوع بدون تغيير."))
            .setPositiveButton(t("حفظ وتطبيق")) { _, _ -> save() }
            .setNegativeButton(t("تجاهل التغييرات")) { _, _ ->
                editImage.delete()
                finish()
            }
            .setNeutralButton(t("متابعة التعديل"), null)
            .show()
    }

    // ---- text tab: one colour row at a time, part sizes on demand ----

    private fun setupTextTab() {
        val rows = mapOf(
            R.id.btnColorText to R.id.rowTextScroll,
            R.id.btnColorNumbers to R.id.rowNumbersScroll,
            R.id.btnColorAccent to R.id.rowAccentScroll,
        )
        val hints = mapOf(
            R.id.btnColorText to t("اسم المدينة والتاريخ وأسماء الصلوات."),
            R.id.btnColorNumbers to t("أوقات الصلوات. «=» يعني مثل لون النص."),
            R.id.btnColorAccent to t("الصلاة القادمة والعد التنازلي."),
        )
        val hint = findViewById<TextView>(R.id.lblColorHint)
        fun show(id: Int) {
            rows.forEach { (button, row) -> findViewById<View>(row).visibility = if (button == id) View.VISIBLE else View.GONE }
            hint.text = hints[id]
        }
        findViewById<ChoiceBar>(R.id.tgColor)
            .addOnButtonCheckedListener { _, id, checked -> if (checked) show(id) }
        show(R.id.btnColorText)

        val box = findViewById<View>(R.id.partSizesBox)
        val toggle = findViewById<MaterialButton>(R.id.btnPartSizes)
        toggle.setOnClickListener {
            val open = box.visibility != View.VISIBLE
            box.visibility = if (open) View.VISIBLE else View.GONE
            toggle.text = if (open) t("إخفاء حجم كل جزء") else t("حجم كل جزء لوحده")
        }
        buildOutlineControls()
        buildNaqshEditor()
    }

    // ---- groups that open and fold, one open at a time in each tab ----

    private class Fold(val tab: View, val body: View, val chevron: ImageView)

    private val folds = mutableListOf<Fold>()
    private val foldOf = mutableMapOf<View, Fold>()

    /** The settings card that holds [id]. */
    private fun cardOf(id: Int): MaterialCardView {
        var v: View = findViewById(id)
        while (v !is MaterialCardView) v = v.parent as View
        return v
    }

    private fun innerOf(card: ViewGroup) = card.getChildAt(0) as LinearLayout

    private fun moveTo(target: LinearLayout, vararg ids: Int, at: Int = -1) {
        var i = at
        ids.forEach { id ->
            val v = findViewById<View>(id)
            val lp = v.layoutParams
            (v.parent as ViewGroup).removeView(v)
            if (i < 0) target.addView(v, lp) else target.addView(v, i++, lp)
        }
    }

    /** A new card like the tab's others, at [index] in [tab]. */
    private fun newCard(tab: LinearLayout, index: Int): MaterialCardView {
        val card = MaterialCardView(this).apply {
            cutCorners(dp(12).toFloat())
            cardElevation = 0f
            setCardBackgroundColor(getColor(R.color.surface))
            strokeColor = getColor(R.color.outline)
            strokeWidth = dp(1)
            addView(LinearLayout(this@WidgetConfigActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = L.direction
                setPadding(dp(16), dp(16), dp(16), dp(16))
            })
        }
        tab.addView(card, index, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(12) })
        return card
    }

    /**
     * Makes [card] a group that opens and folds under a header: [title], or (with [title] null)
     * the card's own first row (Naqsh's title with its (!)).
     */
    private fun fold(tab: View, card: ViewGroup, title: CharSequence?, open: Boolean) {
        val inner = innerOf(card)
        val header = if (title == null) {
            // Naqsh's first row: its title with a (!) (a row already), or its title alone.
            when (val first = inner.getChildAt(0).also { inner.removeViewAt(0) }) {
                is LinearLayout -> first
                else -> LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = L.direction
                    addView(first, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
            }
        } else {
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = L.direction
                addView(TextView(this@WidgetConfigActivity, null, 0, R.style.FieldLabel).apply { text = title },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
        header.gravity = Gravity.CENTER_VERTICAL
        header.minimumHeight = dp(40)
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val chevron = ImageView(this).apply {
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.on_surface_variant))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        header.addView(chevron, LinearLayout.LayoutParams(dp(24), dp(24)))
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(0, dp(4), 0, 0)
        }
        while (inner.childCount > 0) {
            val c = inner.getChildAt(0)
            val lp = c.layoutParams
            inner.removeViewAt(0)
            body.addView(c, lp)
        }
        // The whole header row opens and folds it (the (!) keeps its own tap).
        header.background = getDrawable(R.drawable.row_ripple)
        header.isClickable = true
        inner.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        inner.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val f = Fold(tab, body, chevron)
        folds += f
        foldOf[card] = f
        header.setOnClickListener {
            val opening = f.body.visibility != View.VISIBLE
            setFold(f, opening)
            // Opened: its first row (the header) goes to the top of the screen.
            if (opening) scrollToTop(card)
        }
        setFold(f, open)
    }

    /**
     * Scrolls the settings so [view] starts at the top of the screen (a little room above it). The
     * big preview folds away first; the small floating copy takes its place.
     */
    private fun scrollToTop(view: View) {
        val scroll = findViewById<androidx.core.widget.NestedScrollView>(R.id.scroll) ?: return
        val appBar = findViewById<AppBarLayout>(R.id.widgetConfigAppBar)
        // Still showing the preview: it folds first, and the page is measured once it has.
        val folding = appBar != null && appBar.top > -appBar.totalScrollRange
        appBar?.setExpanded(false, true)
        // After the other groups have folded and the page is laid out again.
        scroll.postDelayed({
            val content = scroll.getChildAt(0) as ViewGroup
            val r = android.graphics.Rect()
            view.getDrawingRect(r)
            content.offsetDescendantRectToMyCoords(view, r)
            val target = (r.top - dp(8)).coerceAtLeast(0)
            // A group near the end can't reach the top with too little below it: room is added
            // at the foot, only as much as needed (the page's own 16dp otherwise).
            val base = dp(16)
            val withoutExtra = content.height - (content.paddingBottom - base)
            val short = target + scroll.height - withoutExtra
            content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, base + short.coerceAtLeast(0))
            content.post { scroll.smoothScrollTo(0, target) }
        }, if (folding) 320L else 0L)
    }

    /** Takes away the room [scrollToTop] added at the foot (back to the page's own 16dp). */
    private fun resetFootRoom() {
        val content = findViewById<androidx.core.widget.NestedScrollView>(R.id.scroll)?.getChildAt(0) ?: return
        if (content.paddingBottom != dp(16)) content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, dp(16))
    }

    private fun setFold(f: Fold, open: Boolean) {
        // A group folding: no more room needed at the foot (an opening one adds what it needs).
        if (!open) resetFootRoom()
        if (open) folds.filter { it.tab === f.tab && it !== f }.forEach { setFold(it, false) }
        f.body.visibility = if (open) View.VISIBLE else View.GONE
        f.chevron.setImageResource(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more)
    }

    /** Opens the group (card) that holds [view], folding the tab's others. */
    private fun openGroupOf(view: View) {
        var v: View? = view
        while (v != null) {
            foldOf[v]?.let { setFold(it, true); return }
            v = v.parent as? View
        }
    }

    /**
     * Each tab as groups that open and fold:
     * Background — appearance, background, shape; Text — font, colours, text outline, sizes
     * (and Naqsh's groups); Layout — design, today's details, prayer times, extra content.
     */
    private fun arrangeGroups() {
        val bgTab = findViewById<LinearLayout>(R.id.tabBg)
        val textTab = findViewById<LinearLayout>(R.id.tabText)
        val contentTab = findViewById<LinearLayout>(R.id.tabContent)

        // Background: the ready-made designs join the appearance; the transparency joins the shape.
        val appearance = cardOf(R.id.cgAppearance)
        val presets = cardOf(R.id.presets)
        val presetsInner = innerOf(presets)
        while (presetsInner.childCount > 0) {
            val c = presetsInner.getChildAt(0)
            val lp = c.layoutParams
            presetsInner.removeViewAt(0)
            innerOf(appearance).addView(c, lp)
        }
        presets.visibility = View.GONE
        innerOf(appearance).getChildAt(0).visibility = View.GONE  // its title is the header now
        val background = cardOf(R.id.cgBgType)
        val shape = cardOf(R.id.swSystemRadius)
        val shapeInner = innerOf(shape)
        moveTo(shapeInner, R.id.lblTransparency, R.id.slTransparency, at = shapeInner.indexOfChild(findViewById(R.id.slRadius)) + 1)
        fold(bgTab, appearance, t("المظهر"), open = true)
        fold(bgTab, background, t("الخلفية"), open = false)
        fold(bgTab, shape, t("الشكل"), open = false)

        // Text: colours by time of day join the colours; the outline gets its own group.
        val font = cardOf(R.id.btnFont)
        innerOf(font).getChildAt(0).visibility = View.GONE
        val colours = cardOf(R.id.tgColor)
        innerOf(colours).getChildAt(0).visibility = View.GONE
        moveTo(innerOf(colours), R.id.swTimeColors)
        val outline = newCard(textTab, textTab.indexOfChild(colours) + 1)
        listOf<View>(lblOutline, slOutline, groupOutlineColor).forEach { v ->
            val lp = v.layoutParams
            (v.parent as ViewGroup).removeView(v)
            innerOf(outline).addView(v, lp)
        }
        lblOutline.visibility = View.VISIBLE
        val sizes = cardOf(R.id.slTextSize)
        naqshGroups.values.forEach { fold(if (it.parent === contentTab) contentTab else textTab, it as ViewGroup, null, open = false) }
        fold(textTab, font, t("الخط"), open = true)
        fold(textTab, colours, t("الألوان"), open = false)
        fold(textTab, outline, t("حدّ النص"), open = false)
        fold(textTab, sizes, t("الأحجام"), open = false)

        // Layout: the iqama bar joins the prayer times; the bottom line joins the extra content.
        val design = cardOf(R.id.cgLayout)
        innerOf(design).getChildAt(0).visibility = View.GONE
        findViewById<View>(R.id.grpInfo).visibility = View.GONE
        findViewById<View>(R.id.grpTimes).visibility = View.GONE
        findViewById<View>(R.id.grpExtra).visibility = View.GONE
        moveTo(innerOf(cardOf(R.id.swSunrise)), R.id.swIqamaBar)
        val footer = findViewById<View>(R.id.cardFooter)
        moveTo(innerOf(cardOf(R.id.swDhikr)), R.id.grpFooter, R.id.cgFooter)
        footer.visibility = View.GONE
        fold(contentTab, design, t("التصميم"), open = true)
        fold(contentTab, findViewById(R.id.cardInfo), t("معلومات اليوم"), open = false)
        fold(contentTab, findViewById(R.id.cardTimes), t("المواقيت"), open = false)
        fold(contentTab, findViewById(R.id.cardExtra), t("محتوى إضافي"), open = false)
    }

    // ---- the line round the letters and digits ----

    private lateinit var lblOutline: TextView
    private lateinit var slOutline: Slider
    private lateinit var groupOutlineColor: View
    private lateinit var rowOutline: LinearLayout

    /** «حدّ النص» under the colours: its width (none … 5) and its colour, for every design. */
    private fun buildOutlineControls() {
        val hint = findViewById<TextView>(R.id.lblColorHint)
        val box = hint.parent as LinearLayout
        var at = box.indexOfChild(hint) + 1
        lblOutline = TextView(this, null, 0, R.style.FieldLabel)
        box.addView(lblOutline, at++)
        slOutline = Slider(this).apply {
            valueFrom = 0f
            valueTo = 5f
            stepSize = 1f
            labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
            onUser {
                custom()
                style.textOutline = it
                groupOutlineColor.visibility = if (it > 0) View.VISIBLE else View.GONE
            }
        }
        box.addView(slOutline, at++)
        rowOutline = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = L.direction
            setPadding(0, dp(4), 0, dp(4))
        }
        groupOutlineColor = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(HorizontalScrollView(this@WidgetConfigActivity).apply {
                isHorizontalScrollBarEnabled = false
                addView(rowOutline)
            })
            addView(TextView(this@WidgetConfigActivity).apply {
                text = t("خط حول الحروف والأرقام يوضّحها فوق أي خلفية. لتغيير لونه لجزء معيّن اضغط الجزء في المعاينة.")
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(getColor(R.color.on_surface_variant))
                setPadding(0, dp(4), 0, 0)
            })
        }
        box.addView(groupOutlineColor, at)
    }

    // ---- Naqsh: independent clock, day, ink and detail controls ----

    private class NaqshSlider(
        val label: TextView,
        val slider: Slider,
        val title: String,
        val suffix: String,
        val read: (WidgetStyle) -> Int,
        val write: (WidgetStyle, Int) -> Unit,
    )

    private class NaqshSwitch(
        val view: MaterialSwitch,
        val read: (WidgetStyle) -> Boolean,
        val write: (WidgetStyle, Boolean) -> Unit,
    )

    private fun buildNaqshEditor() {
        // Naqsh's settings are ordinary groups in the ordinary tabs (no card of its own): the clock,
        // the day and the text in «النص», the two lines in «التخطيط». Shown only for Naqsh.
        val textTab = findViewById<LinearLayout>(R.id.tabText)
        val contentTab = findViewById<LinearLayout>(R.id.tabContent)
        var textAt = 0
        var contentAt = 0
        var box = LinearLayout(this)

        /** A group (title + card) like the tab's others; its rows go in [box]. */
        fun section(key: String, title: String, summary: String, inContent: Boolean = false) {
            // The same card as the tab's other groups: its title inside, at the top.
            val group = MaterialCardView(this).apply {
                cutCorners(dp(12).toFloat())
                cardElevation = 0f
                setCardBackgroundColor(getColor(R.color.surface))
                strokeColor = getColor(R.color.outline)
                strokeWidth = dp(1)
            }
            val rows = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = L.direction
                setPadding(dp(16), dp(16), dp(16), dp(12))
            }
            group.addView(rows)
            val titleView = TextView(this, null, 0, R.style.FieldLabel).apply { text = title }
            rows.addView(titleView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) })
            // Only «عام» explains something its title doesn't (what the wallpaper-colour switch
            // does); the other groups' lists of contents are not shown (the user, 2026-12-02).
            if (key == PART_GENERAL) InfoHints.attach(titleView, InfoHints.button(titleView, { title }, { summary }))
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(12) }
            if (inContent) contentTab.addView(group, contentAt++, params) else textTab.addView(group, textAt++, params)
            naqshGroups[key] = group
            box = rows
        }

        fun label(title: String) {
            box.addView(TextView(this).apply {
                text = title
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(getColor(R.color.on_surface_variant))
                setPadding(0, dp(12), 0, dp(4))
            })
        }

        fun colourRow(title: String): LinearLayout {
            label(title)
            val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = L.direction
                setPadding(0, dp(4), 0, dp(4))
            }
            scroll.addView(row)
            box.addView(scroll)
            return row
        }

        fun addSlider(
            title: String,
            from: Int,
            to: Int,
            read: (WidgetStyle) -> Int,
            write: (WidgetStyle, Int) -> Unit,
            suffix: String = "٪",
        ): View {
            val label = TextView(this).apply {
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(getColor(R.color.on_surface_variant))
                setPadding(0, dp(8), 0, 0)
            }
            val slider = Slider(this).apply {
                valueFrom = from.toFloat()
                valueTo = to.toFloat()
                stepSize = 1f
                labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
                isTickVisible = false
            }
            slider.addOnChangeListener { _, value, fromUser ->
                if (!fromUser) return@addOnChangeListener
                write(style, value.toInt())
                label.text = valueLabel(title, naqshValue(value.toInt(), suffix))
                updatePreview()
            }
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            wrap.addView(label)
            wrap.addView(slider)
            box.addView(wrap)
            naqshSliders += NaqshSlider(label, slider, title, suffix, read, write)
            return wrap
        }

        fun addChoices(title: String, labels: List<String>, onPick: (Int) -> Unit): Pair<View, Choices> {
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            wrap.addView(TextView(this).apply {
                text = title
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(getColor(R.color.on_surface_variant))
                setPadding(0, dp(12), 0, dp(4))
            })
            val group = ChoiceChips(this).apply {
                isSingleSelection = true
                layoutDirection = L.direction
            }
            wrap.addView(group)
            box.addView(wrap)
            return wrap to Choices(group, labels, onPick = onPick)
        }

        fun addSwitch(text: String, read: (WidgetStyle) -> Boolean, write: (WidgetStyle, Boolean) -> Unit): View {
            val view = MaterialSwitch(this).apply {
                this.text = text
                setTextAppearance(R.style.Text_BodyLarge)
                minHeight = dp(48)
                setOnCheckedChangeListener { _, checked ->
                    if (syncing) return@setOnCheckedChangeListener
                    write(style, checked)
                    syncControls()
                    updatePreview()
                }
            }
            box.addView(view)
            naqshSwitches += NaqshSwitch(view, read, write)
            return view
        }

        section(PART_GENERAL, t("عام"), t("لون من خلفية الجوال، الحجم الكلي، وترتيب الطبقات") + "\n\n" +
            t("مثل الأصل: الساعة واليوم والسطران يأخذون لون خلفيتك. أطفئه لتستخدم لون النص أو لون كل جزء."))
        addSwitch(t("لون من خلفية الجوال"), { it.naqshDynamic }, { s, v -> s.naqshDynamic = v })
        addSlider(t("الحجم الكلي"), 40, 160, { it.naqshScale }, { s, v -> s.naqshScale = v })
        naqshOrder = addChoices(t("الترتيب"), listOf(t("اليوم فوق الساعة"), t("الساعة فوق اليوم"))) {
            style.naqshDayOnTop = it == 0
        }.second
        addSwitch(t("فصل الكلمة العليا عن اللي تحتها"), { it.naqshKnockout }, { s, v -> s.naqshKnockout = v })
        naqshKnockGapRow = addSlider(t("عرض الفاصل"), 2, 20, { it.naqshKnockGap }, { s, v -> s.naqshKnockGap = v })
        addSlider(t("ظل الساعة واليوم"), 0, 100, { it.naqshGlow }, { s, v -> s.naqshGlow = v })
        val generalBox = box

        section(PART_CLOCK, t("الساعة"), t("الخط والعرض والسماكة واللون والحجم والمكان"))
        addSwitch(t("إظهار الساعة"), { it.naqshClockShow }, { s, v -> s.naqshClockShow = v })
        naqshTimeFormat = addChoices(t("شكل الوقت"), listOf("04:52", "4:52", "16:52")) { style.naqshTimeFormat = it }.second
        btnNaqshClockFont = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setTextAppearance(R.style.Text_LabelLarge)
            setOnClickListener {
                MaterialAlertDialogBuilder(this@WidgetConfigActivity)
                    .setTitle(t("خط الساعة"))
                    .setItems(NaqshFonts.clock.map { it.label }.toTypedArray()) { _, i ->
                        style.naqshClockFont = NaqshFonts.clock[i].key
                        syncControls()
                        updatePreview()
                    }
                    .show()
            }
        }
        box.addView(btnNaqshClockFont)
        naqshClockColors = colourRow(t("لون الساعة (= اللون العام)"))
        naqshClockOutline = colourRow(t("لون حدّ الساعة (= لون الحدّ العام)"))
        addSlider(t("الحجم"), 30, 200, { it.naqshClockSize }, { s, v -> s.naqshClockSize = v })
        addSlider(t("عرض الأرقام"), 40, 250, { it.naqshClockWidth }, { s, v -> s.naqshClockWidth = v })
        addSlider(t("سماكة الخط"), 0, 20, { it.naqshClockWeight }, { s, v -> s.naqshClockWeight = v }, suffix = "")
        addSlider(t("المسافة بين الأرقام"), -30, 60, { it.naqshClockSpacing }, { s, v -> s.naqshClockSpacing = v }, suffix = "")
        addSlider(t("الشفافية"), 0, 100, { it.naqshClockAlpha }, { s, v -> s.naqshClockAlpha = v })
        addSlider(t("التلاشي للأسفل"), 0, 100, { it.naqshClockFade }, { s, v -> s.naqshClockFade = v })
        addSlider(t("المكان (أعلى / أسفل)"), -40, 40, { it.naqshClockOffset }, { s, v -> s.naqshClockOffset = v }, suffix = "")
        addSlider(t("المكان (يمين / يسار)"), -40, 40, { it.naqshClockX }, { s, v -> s.naqshClockX = v }, suffix = "")
        naqshClockInk = addChoices(t("التعبئة"), listOf(t("ممتلئ"), t("إطار"), t("ممتلئ + إطار"))) { style.naqshClockInk = it }.second
        naqshClockStrokeRow = addSlider(t("سماكة الإطار"), 1, 12, { it.naqshClockStroke }, { s, v -> s.naqshClockStroke = v })

        section(PART_DAY, t("اسم اليوم"), t("الخط والعرض والسماكة واللون والحجم والمكان"))
        addSwitch(t("إظهار اسم اليوم"), { it.naqshDayShow }, { s, v -> s.naqshDayShow = v })
        btnNaqshDayFont = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setTextAppearance(R.style.Text_LabelLarge)
            setOnClickListener {
                val labels = NaqshFonts.all.map { it.label }
                MaterialAlertDialogBuilder(this@WidgetConfigActivity)
                    .setTitle(t("خط اليوم"))
                    .setItems(labels.toTypedArray()) { _, i ->
                        style.naqshDayFont = NaqshFonts.all[i].key
                        // «خط مئذنة الثاني» opens at its own width (100%) with the pen's grain.
                        if (style.naqshDayFont == Midhana2.KEY) {
                            style.naqshDayWidth = 100
                            style.naqshDayTexture = true
                        }
                        syncControls()
                        updatePreview()
                    }
                    .show()
            }
        }
        box.addView(btnNaqshDayFont)
        naqshDayColors = colourRow(t("لون اليوم (= اللون العام)"))
        naqshDayOutline = colourRow(t("لون حدّ اليوم (= لون الحدّ العام)"))
        addSlider(t("الحجم"), 30, 200, { it.naqshDaySize }, { s, v -> s.naqshDaySize = v })
        naqshDayWidthRow = addSlider(t("عرض الكلمة"), 40, 250, { it.naqshDayWidth }, { s, v -> s.naqshDayWidth = v })
        midhanaWidthRow = addSlider(t("عرض الكلمة (مدّ الوصلات)"), Midhana2.MIN, Midhana2.MAX, { it.naqshDayWidth.coerceIn(Midhana2.MIN, Midhana2.MAX) }, { s, v -> s.naqshDayWidth = v })
        midhanaTextureRow = addSwitch(t("ملمس الحبر"), { it.naqshDayTexture }, { s, v -> s.naqshDayTexture = v })
        addSlider(t("سماكة الخط"), 0, 20, { it.naqshDayWeight }, { s, v -> s.naqshDayWeight = v }, suffix = "")
        addSlider(t("الشفافية"), 0, 100, { it.naqshDayAlpha }, { s, v -> s.naqshDayAlpha = v })
        addSlider(t("المكان (أعلى / أسفل)"), -40, 40, { it.naqshDayOffset }, { s, v -> s.naqshDayOffset = v }, suffix = "")
        addSlider(t("المكان (يمين / يسار)"), -40, 40, { it.naqshDayX }, { s, v -> s.naqshDayX = v }, suffix = "")
        val (dayInkRow, dayInk) = addChoices(t("التعبئة"), listOf(t("ممتلئ"), t("إطار"), t("ممتلئ + إطار"))) { style.naqshDayInk = it }
        naqshDayInk = dayInk
        naqshDayInkRow = dayInkRow
        naqshDayStrokeRow = addSlider(t("سماكة الإطار"), 1, 12, { it.naqshDayStroke }, { s, v -> s.naqshDayStroke = v })

        section(PART_TOP, t("السطر العلوي"), t("الصلاة القادمة، مكان المنبّه في الأصل"), inContent = true)
        addSwitch(t("إظهار السطر العلوي"), { it.showNaqshNext }, { s, v -> s.showNaqshNext = v })
        naqshNextMode = addChoices(t("يعرض"), listOf(t("وقت الصلاة القادمة"), t("الوقت الباقي عليها"))) { style.naqshNextMode = it }.second
        addSlider(t("المكان (أعلى / أسفل)"), -40, 40, { it.naqshTopOffset }, { s, v -> s.naqshTopOffset = v }, suffix = "")

        section(PART_BOTTOM, t("السطر السفلي"), t("الطقس، التاريخ، الهجري، المدينة"), inContent = true)
        addSwitch(t("إظهار السطر السفلي"), { it.showNaqshDetails }, { s, v -> s.showNaqshDetails = v })
        addSwitch(t("الطقس"), { it.showNaqshWeather }, { s, v -> s.showNaqshWeather = v; if (v) s.showNaqshDetails = true })
        addSwitch(t("التاريخ الميلادي"), { it.showNaqshDate }, { s, v -> s.showNaqshDate = v; if (v) s.showNaqshDetails = true })
        addSwitch(t("التاريخ الهجري"), { it.showNaqshHijri }, { s, v -> s.showNaqshHijri = v; if (v) s.showNaqshDetails = true })
        addSwitch(t("المدينة"), { it.showNaqshCity }, { s, v -> s.showNaqshCity = v; if (v) s.showNaqshDetails = true })
        addSlider(t("المكان (أعلى / أسفل)"), -40, 40, { it.naqshBottomOffset }, { s, v -> s.naqshBottomOffset = v }, suffix = "")

        section(PART_LINES, t("نص السطرين"), t("اللون والأيقونات والحجم والظل"))
        naqshLineColors = colourRow(t("لون النص (= اللون العام)"))
        naqshLineOutline = colourRow(t("لون حدّ النص (= لون الحدّ العام)"))
        naqshIconColors = colourRow(t("لون الأيقونات (= لون التمييز)"))
        addSlider(t("الحجم"), 40, 250, { it.naqshLinesSize }, { s, v -> s.naqshLinesSize = v })
        addSlider(t("الشفافية"), 0, 100, { it.naqshLinesAlpha }, { s, v -> s.naqshLinesAlpha = v })
        addSwitch(t("ظل خفيف تحت النص"), { it.naqshShadow }, { s, v -> s.naqshShadow = v })

        // Back to the preset, at the end of «عام».
        generalBox.addView(MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = t("رجّع نقش مثل الأصل")
            setOnClickListener {
                resetNaqsh()
                syncControls()
                updatePreview()
            }
        })
        naqshBuilt = true
    }

    /** Positions read as +/−, the rest as percent. */
    private fun naqshValue(v: Int, suffix: String) = if (suffix.isEmpty()) (if (v > 0) "+$v" else "$v") else "$v$suffix"

    /** Every Naqsh setting back to how the preset looks; the widget's colours and font are kept. */
    private fun resetNaqsh() {
        val d = WidgetStyle()
        style.naqshDynamic = d.naqshDynamic
        style.naqshScale = d.naqshScale
        style.naqshDayOnTop = d.naqshDayOnTop
        style.naqshClockShow = d.naqshClockShow
        style.naqshTimeFormat = d.naqshTimeFormat
        style.naqshClockColor = d.naqshClockColor
        style.naqshClockSize = d.naqshClockSize
        style.naqshClockAlpha = d.naqshClockAlpha
        style.naqshClockFade = d.naqshClockFade
        style.naqshClockOffset = d.naqshClockOffset
        style.naqshClockWidth = d.naqshClockWidth
        style.naqshClockInk = d.naqshClockInk
        style.naqshClockStroke = d.naqshClockStroke
        style.naqshDayShow = d.naqshDayShow
        style.naqshKnockout = d.naqshKnockout
        style.naqshDayFont = d.naqshDayFont
        style.naqshDayColor = d.naqshDayColor
        style.naqshDaySize = d.naqshDaySize
        style.naqshDayAlpha = d.naqshDayAlpha
        style.naqshDayOffset = d.naqshDayOffset
        style.naqshDayInk = d.naqshDayInk
        style.naqshDayStroke = d.naqshDayStroke
        style.showNaqshNext = d.showNaqshNext
        style.naqshNextMode = d.naqshNextMode
        style.naqshTopOffset = d.naqshTopOffset
        style.showNaqshDetails = d.showNaqshDetails
        style.showNaqshWeather = d.showNaqshWeather
        style.showNaqshDate = d.showNaqshDate
        style.showNaqshHijri = d.showNaqshHijri
        style.showNaqshCity = d.showNaqshCity
        style.naqshBottomOffset = d.naqshBottomOffset
        style.naqshLinesColor = d.naqshLinesColor
        style.naqshIconColor = d.naqshIconColor
        style.naqshLinesSize = d.naqshLinesSize
        style.naqshLinesAlpha = d.naqshLinesAlpha
        style.naqshShadow = d.naqshShadow
        style.naqshClockFont = d.naqshClockFont
        style.naqshClockWeight = d.naqshClockWeight
        style.naqshClockSpacing = d.naqshClockSpacing
        style.naqshClockX = d.naqshClockX
        style.naqshDayWidth = d.naqshDayWidth
        style.naqshDayTexture = d.naqshDayTexture
        style.naqshDayWeight = d.naqshDayWeight
        style.naqshDayX = d.naqshDayX
        style.naqshKnockGap = d.naqshKnockGap
        style.naqshGlow = d.naqshGlow
    }

    private fun syncNaqshControls() {
        if (!naqshBuilt) return
        val naqsh = style.layout == WidgetStyle.LAYOUT_NAQSH
        naqshGroups.values.forEach { it.visibility = if (naqsh) View.VISIBLE else View.GONE }
        naqshSwitches.forEach { it.view.isChecked = it.read(style) }
        naqshSliders.forEach { item ->
            item.slider.setSafe(item.read(style))
            item.label.text = valueLabel(item.title, naqshValue(item.read(style), item.suffix))
        }
        naqshOrder?.select(if (style.naqshDayOnTop) 0 else 1)
        naqshTimeFormat?.select(style.naqshTimeFormat)
        naqshClockInk?.select(style.naqshClockInk)
        naqshDayInk?.select(style.naqshDayInk)
        naqshNextMode?.select(style.naqshNextMode)
        // Outline width only with an outline.
        naqshClockStrokeRow?.visibility = if (style.naqshClockInk != WidgetStyle.INK_FILL) View.VISIBLE else View.GONE
        val hand = style.naqshDayFont == NaqshFonts.HAND
        val midhana = style.naqshDayFont == Midhana2.KEY
        naqshDayWidthRow?.visibility = if (midhana) View.GONE else View.VISIBLE
        midhanaWidthRow?.visibility = if (midhana) View.VISIBLE else View.GONE
        midhanaTextureRow?.visibility = if (midhana) View.VISIBLE else View.GONE
        // Drawn names (by hand, or the paths of «خط مئذنة الثاني») are filled ink only.
        naqshDayInkRow?.visibility = if (hand || midhana) View.GONE else View.VISIBLE
        naqshDayStrokeRow?.visibility = if (!hand && !midhana && style.naqshDayInk != WidgetStyle.INK_FILL) View.VISIBLE else View.GONE
        naqshKnockGapRow?.visibility = if (style.naqshKnockout) View.VISIBLE else View.GONE
        if (::btnNaqshClockFont.isInitialized) {
            btnNaqshClockFont.text = t("خط الساعة: {0}", NaqshFonts.clockByKey(style.naqshClockFont).label)
            btnNaqshClockFont.typeface = NaqshFonts.clockTypeface(this, style.naqshClockFont)
        }
        if (::btnNaqshDayFont.isInitialized) {
            val font = NaqshFonts.byKey(style.naqshDayFont)
            btnNaqshDayFont.text = t("خط اليوم: {0}", font.label)
            btnNaqshDayFont.typeface = NaqshFonts.typeface(this, style.naqshDayFont)
            // «خط مئذنة الثاني» is paths, not a face: its «السبت» shows beside its name instead.
            btnNaqshDayFont.icon = if (midhana) runCatching {
                android.graphics.drawable.BitmapDrawable(resources, Midhana2.sample(this, dp(40), getColor(R.color.on_surface)))
            }.getOrNull() else null
            btnNaqshDayFont.iconTint = null
            btnNaqshDayFont.iconSize = 0
            btnNaqshDayFont.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
        }
        refreshNaqshSwatches()
    }

    private fun refreshNaqshSwatches() {
        if (!::naqshClockColors.isInitialized) return
        fun row(target: LinearLayout, read: () -> Int, write: (Int) -> Unit) =
            buildSwatches(target, read(), sameAsText = true) {
                write(it)
                refreshNaqshSwatches()
                updatePreview()
            }
        row(naqshClockColors, { style.naqshClockColor }) { style.naqshClockColor = it }
        row(naqshDayColors, { style.naqshDayColor }) { style.naqshDayColor = it }
        row(naqshLineColors, { style.naqshLinesColor }) { style.naqshLinesColor = it }
        row(naqshIconColors, { style.naqshIconColor }) { style.naqshIconColor = it }
        row(naqshClockOutline, { style.outlineOverride(WidgetStyle.OUTLINE_CLOCK) }) { style.setOutlineOverride(WidgetStyle.OUTLINE_CLOCK, it) }
        row(naqshDayOutline, { style.outlineOverride(WidgetStyle.OUTLINE_DAY) }) { style.setOutlineOverride(WidgetStyle.OUTLINE_DAY, it) }
        row(naqshLineOutline, { style.outlineOverride(WidgetStyle.OUTLINE_LINES) }) { style.setOutlineOverride(WidgetStyle.OUTLINE_LINES, it) }
    }

    // ---- tap a part of the preview to edit it ----

    /** What can be changed for one part of the widget. */
    private class Part(
        val title: String,
        val size: Triple<String, (WidgetStyle) -> Int, (WidgetStyle, Int) -> Unit>? = null,
        val colors: List<Triple<String, (WidgetStyle) -> Int, (WidgetStyle, Int) -> Unit>> = emptyList(),
        val toggles: List<Triple<String, (WidgetStyle) -> Boolean, (WidgetStyle, Boolean) -> Unit>> = emptyList(),
        val background: Boolean = false,
        /** The size slider's range (a part's own size is 50–300%; the general size 70–160%). */
        val sizeRange: IntRange = 50..300,
    )

    private fun partFor(id: Int): Part {
        val name = runCatching { resources.getResourceEntryName(id) }.getOrDefault("")
        val text = Triple(t("لون النص"), { s: WidgetStyle -> s.textColor }, { s: WidgetStyle, v: Int -> s.textColor = v })
        val accent = Triple(t("لون التمييز"), { s: WidgetStyle -> s.accentColor }, { s: WidgetStyle, v: Int -> s.accentColor = v })
        val numbers = Triple(t("لون الأوقات"), { s: WidgetStyle -> s.numbersColor() }, { s: WidgetStyle, v: Int -> s.numberColor = v })
        // The designs with fixed text sizes take the general size (and the colours) for all their text.
        val general = Triple(t("الحجم العام"), { s: WidgetStyle -> s.textScale }, { s: WidgetStyle, v: Int -> s.textScale = v })
        val (w, h) = fitSize()
        val fixed = style.layout in WidgetRenderer.FIXED_TEXT && WidgetRenderer.extraLayoutSuits(style.layout, w, h)
        val isText = latestPreviewView?.findViewById<View>(id) is TextView
        if (fixed && isText) return when {
            name.startsWith("counter_") -> Part(t("عدّاد التسبيح"), general, listOf(numbers, accent, text), sizeRange = 70..160)
            name.startsWith("ayah_") -> Part(t("الآية"), general, listOf(text, accent), sizeRange = 70..160)
            name.startsWith("weather_") -> Part(t("الطقس"), general, listOf(text), sizeRange = 70..160)
            else -> Part(t("النص"), general, listOf(text, numbers, accent), sizeRange = 70..160)
        }
        return when {
            name == "header_title" -> Part(
                t("اسم المدينة"), SIZE_PARTS[0], listOf(text),
                listOf(Triple(t("إظهار اسم المدينة"), { s: WidgetStyle -> s.showCity }, { s: WidgetStyle, v: Boolean -> s.showCity = v })),
            )
            name == "header_date" || name == "header" -> Part(
                t("التاريخ"), SIZE_PARTS[0], listOf(text),
                listOf(
                    Triple(t("التاريخ الهجري"), { s: WidgetStyle -> s.showHijri }, { s: WidgetStyle, v: Boolean -> s.showHijri = v }),
                    Triple(t("التاريخ الميلادي"), { s: WidgetStyle -> s.showGregorian }, { s: WidgetStyle, v: Boolean -> s.showGregorian = v }),
                ),
            )
            name == "next_countdown" -> Part(
                t("العد التنازلي"), SIZE_PARTS[2], listOf(accent),
                listOf(Triple(t("إظهار العد التنازلي"), { s: WidgetStyle -> s.showCountdown }, { s: WidgetStyle, v: Boolean -> s.showCountdown = v })),
            )
            name.startsWith("next_") -> Part(t("الصلاة القادمة"), SIZE_PARTS[1], listOf(text, accent))
            name.startsWith("iqama") -> Part(
                t("شريط الإقامة"), SIZE_PARTS[5], listOf(text, accent),
                listOf(Triple(t("شريط بين الأذان والإقامة"), { s: WidgetStyle -> s.showIqamaBar }, { s: WidgetStyle, v: Boolean -> s.showIqamaBar = v })),
            )
            name.startsWith("dhikr") -> Part(
                t("الأذكار والأدعية"), SIZE_PARTS[6], listOf(text),
                listOf(Triple(t("إظهار الأذكار والأدعية"), { s: WidgetStyle -> s.showDhikr || s.footer == WidgetStyle.FOOTER_DHIKR }, { s: WidgetStyle, v: Boolean ->
                    // The same bottom line as «السطر السفلي»: on puts the dhikr there, off empties it.
                    s.showDhikr = v
                    s.footer = if (v) WidgetStyle.FOOTER_DHIKR else WidgetStyle.FOOTER_NONE
                })),
            )
            name.endsWith("_name") -> Part(
                t("أسماء الصلوات"), SIZE_PARTS[3], listOf(text),
                listOf(Triple(t("إظهار الشروق"), { s: WidgetStyle -> s.showSunrise }, { s: WidgetStyle, v: Boolean -> s.showSunrise = v })),
            )
            name.endsWith("_time") || name.endsWith("_cell") -> Part(
                t("الأوقات"), SIZE_PARTS[4], listOf(numbers, accent),
                listOf(Triple(t("ص / م بجانب الأوقات"), { s: WidgetStyle -> s.showAmPm }, { s: WidgetStyle, v: Boolean -> s.showAmPm = v })),
            )
            name.startsWith("hijri_") -> Part(t("تقويم الشهر"), SIZE_PARTS[7], listOf(text, accent))
            else -> Part(t("الخلفية"), background = true)
        }
    }

    /** Naqsh's group for [part]: its tab, scrolled to it, with a short flash. */
    private fun openNaqshSection(part: String = PART_CLOCK) {
        val group = naqshGroups[part] ?: return
        openGroupOf(group)
        val inContent = part == PART_TOP || part == PART_BOTTOM
        findViewById<TabLayout>(R.id.tabs).getTabAt(if (inContent) 2 else 1)?.select()
        val scroll = findViewById<androidx.core.widget.NestedScrollView>(R.id.scroll)
        // The preview folds away so the group shows; the small floating copy takes its place.
        findViewById<AppBarLayout>(R.id.widgetConfigAppBar)?.setExpanded(false, true)
        scroll.post {
            val r = android.graphics.Rect()
            group.getDrawingRect(r)
            (scroll.getChildAt(0) as ViewGroup).offsetDescendantRectToMyCoords(group, r)
            scroll.smoothScrollTo(0, (r.top - dp(8)).coerceAtLeast(0))
            group.animate().alpha(0.4f).setDuration(140).withEndAction {
                group.animate().alpha(1f).setDuration(240).start()
            }.start()
        }
    }

    /** A sheet with just the settings of the tapped part; changes show in the preview at once. */
    private fun editPart(id: Int) {
        // Naqsh is one picture: where it was tapped picks the part (top line, day, clock, bottom line).
        if (runCatching { resources.getResourceEntryName(id) }.getOrNull() == "naqsh_canvas") {
            val y = findViewById<PreviewTapLayer>(R.id.previewTap).lastFraction
            // The clock is always above the day («الترتيب» is which one is drawn over the other).
            openNaqshSection(
                when {
                    y < 0.26f -> PART_TOP
                    y > 0.73f -> PART_BOTTOM
                    y < 0.53f -> PART_CLOCK
                    else -> PART_DAY
                },
            )
            return
        }
        val part = partFor(id)
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(20), dp(8), dp(20), dp(20))
        }
        box.addView(TextView(this).apply {
            text = t("تعديل: {0}", part.title)
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(getColor(R.color.on_surface))
            setPadding(0, dp(8), 0, dp(4))
        })
        fun heading(t: CharSequence) = TextView(this).apply {
            text = t
            setTextAppearance(R.style.Text_TitleSmall)
            setTextColor(getColor(R.color.on_surface))
            setPadding(0, dp(16), 0, dp(8))
        }
        fun changed() {
            custom()
            updatePreview()
        }
        // A size only where this design applies it (a time in Ramadan's card isn't sized as the
        // prayer table's times).
        val sizeIndex = SIZE_PARTS.indexOf(part.size)
        val sizeApplies = sizeIndex < 0 ||
            SIZE_PART_TARGETS[sizeIndex] in WidgetRenderer.visibleSizeTargets(style, fitSize().first, fitSize().second)
        part.size?.takeIf { sizeApplies }?.let { (title, get, set) ->
            val label = heading(valueLabel(t("الحجم"), "${get(style)}٪"))
            box.addView(label)
            box.addView(Slider(this).apply {
                valueFrom = part.sizeRange.first.toFloat()
                valueTo = part.sizeRange.last.toFloat()
                stepSize = if (part.sizeRange.last - part.sizeRange.first <= 90) 1f else 5f
                value = get(style).toFloat().coerceIn(valueFrom, valueTo)
                labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
                isTickVisible = false
                addOnChangeListener { _, v, fromUser ->
                    if (!fromUser) return@addOnChangeListener
                    set(style, v.toInt())
                    label.text = valueLabel(t("الحجم"), "${v.toInt()}٪")
                    updatePreview()
                }
            })
        }
        part.colors.forEach { (title, get, set) ->
            box.addView(heading(title))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            fun fill() {
                buildSwatches(row, get(style)) { c ->
                    set(style, c)
                    changed()
                    row.post { fill() }
                }
            }
            fill()
            box.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            })
        }
        // This part's own outline colour («=» follows the general one), while the text has an outline.
        val outlinePart = runCatching { resources.getResourceEntryName(id) }.getOrNull()?.let(WidgetOutline::partOf)
        if (style.textOutline > 0 && outlinePart != null) {
            box.addView(heading(t("لون الحدّ (= لون الحدّ العام)")))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun fill() {
                buildSwatches(row, style.outlineOverride(outlinePart), sameAsText = true) { c ->
                    style.setOutlineOverride(outlinePart, c)
                    changed()
                    row.post { fill() }
                }
            }
            fill()
            box.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            })
        }
        part.toggles.forEach { (title, get, set) ->
            box.addView(MaterialSwitch(this).apply {
                text = title
                setTextAppearance(R.style.Text_BodyLarge)
                isChecked = get(style)
                setOnCheckedChangeListener { _, v ->
                    set(style, v)
                    updatePreview()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(8) })
        }
        if (part.background) {
            box.addView(heading(t("لون الخلفية")))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun fill() {
                buildSwatches(row, style.color1) { c ->
                    style.color1 = c
                    style.bgType = WidgetStyle.BG_SOLID
                    changed()
                    row.post { fill() }
                }
            }
            fill()
            box.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            })
            val label = heading(valueLabel(t("الشفافية"), "${100 - style.opacity}٪"))
            box.addView(label)
            box.addView(Slider(this).apply {
                valueFrom = 0f
                valueTo = 100f
                stepSize = 1f
                value = (100 - style.opacity).toFloat().coerceIn(0f, 100f)
                labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
                isTickVisible = false
                addOnChangeListener { _, v, fromUser ->
                    if (!fromUser) return@addOnChangeListener
                    style.opacity = 100 - v.toInt()
                    label.text = valueLabel(t("الشفافية"), "${v.toInt()}٪")
                    changed()
                }
            })
            box.addView(heading(t("شكل الزوايا")))
            box.addView(cornerShapeChoice())
            val radius = heading(valueLabel(t("حجم الزوايا"), if (style.radiusDp < 0) t("حسب النظام") else "${style.radiusDp}"))
            box.addView(radius)
            box.addView(Slider(this).apply {
                valueFrom = 0f
                valueTo = 40f
                stepSize = 1f
                value = (if (style.radiusDp < 0) 24 else style.radiusDp).toFloat().coerceIn(0f, 40f)
                labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
                isTickVisible = false
                addOnChangeListener { _, v, fromUser ->
                    if (!fromUser) return@addOnChangeListener
                    style.radiusDp = v.toInt()
                    radius.text = valueLabel(t("حجم الزوايا"), "${v.toInt()}")
                    updatePreview()
                }
            })
        }
        sheet.setContentView(androidx.core.widget.NestedScrollView(this).apply { addView(box) })
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        // Keep the page's controls in step with what was changed here.
        sheet.setOnDismissListener { syncControls() }
        sheet.show()
    }

    // ---- preview: wallpaper, sizes, ready designs ----

    private fun askRestore() {
        MaterialAlertDialogBuilder(this)
            .setTitle(t("استعادة الإعدادات الافتراضية؟"))
            .setMessage(t("يرجع الويدجت لمظهره الأصلي (يتبع الوضع الفاتح والداكن) وتظهر المعاينة. ما يتغيّر شيء حتى تضغط «حفظ»."))
            .setPositiveButton(t("استعادة")) { _, _ ->
                style = WidgetStyle.default(this)
                style.widgetId = widgetId
                editImage.delete()
                syncControls()
                updatePreview()
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    /** The preview's wallpaper: dark or light, to check the widget reads on both. */
    private fun setupWallpaper() {
        val wall = findViewById<View>(R.id.previewWall)
        wall.clipToOutline = true
        val button = findViewById<MaterialButton>(R.id.btnWall)
        var light = false
        fun apply() {
            val wallpaper = if (light) R.drawable.preview_wall_light else R.drawable.preview_wall_dark
            wall.setBackgroundResource(wallpaper)
            // The floating copy shows the widget alone, with no wallpaper behind it (the user, 2026-12-02).
            button.setIconResource(if (light) R.drawable.ic_moon else R.drawable.ic_sun)
            button.contentDescription = if (light) t("معاينة على خلفية داكنة") else t("معاينة على خلفية فاتحة")
        }
        button.setOnClickListener {
            light = !light
            apply()
        }
        apply()
    }

    private val sizeTiles = mutableListOf<View>()

    /** One tile per common home-screen size, five per row; tapping one previews that size. */
    private fun buildSizeTiles() {
        val rows = listOf(
            findViewById<LinearLayout>(R.id.sizeRow),
            findViewById<LinearLayout>(R.id.sizeRow2),
            findViewById<LinearLayout>(R.id.sizeRow3),
        )
        SIZE_PRESETS.forEachIndexed { i, preset ->
            val (cw, ch) = preset.cells.split('×').map { it.trim().toInt() }
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(8), dp(4), dp(5))
                isClickable = true
                isFocusable = true
                foreground = ContextCompat.getDrawable(this@WidgetConfigActivity, R.drawable.row_ripple)
                addView(CellsGlyph(this@WidgetConfigActivity, cw, ch), LinearLayout.LayoutParams(dp(26), dp(26)))
                addView(TextView(this@WidgetConfigActivity).apply {
                    text = WidgetsFragment.cells(preset.cells)
                    setTextAppearance(R.style.Text_LabelMedium)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(0, dp(4), 0, 0)
                })
                addView(TextView(this@WidgetConfigActivity).apply {
                    text = WidgetRenderer.kindFor(style, preset.w, preset.h).label
                    setTextAppearance(R.style.Text_LabelSmall)
                    gravity = Gravity.CENTER
                    maxLines = 1
                })
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    previewKind = WidgetRenderer.kindFor(style, preset.w, preset.h)
                    previewSize = preset.w to preset.h
                    previewCells = preset.cells
                    previewIsReal = false
                    sizeChosen = false
                    showMoreSizes = false
                    refreshSizeTiles()
                    syncControls()
                    updatePreview()
                }
            }
            val row = rows[i / 5]
            row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
            sizeTiles += tile
        }
        // The last row keeps the tiles as wide as the others.
        val last = rows[(SIZE_PRESETS.size - 1) / 5]
        repeat((5 - SIZE_PRESETS.size % 5) % 5) {
            last.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }
        refreshSizeTiles()
    }

    private fun refreshSizeTiles() {
        sizeTiles.forEachIndexed { i, tile ->
            val preset = SIZE_PRESETS[i]
            val on = !previewIsReal && previewSize == (preset.w to preset.h)
            tile.isSelected = on
            tile.contentDescription = t("حجم {0}", preset.cells) + if (on) t("، المحدد للمعاينة") else ""
            tile.background = Shapes.cut(this, Shapes.MEDIUM, getColor(if (on) R.color.primary_container else R.color.surface), getColor(if (on) R.color.primary else R.color.outline), if (on) 2f else 1f)
            tile.animate().cancel()
            tile.animate().scaleX(if (on) 1.025f else 1f).scaleY(if (on) 1.025f else 1f)
                .setDuration(160).start()
            val color = getColor(if (on) R.color.on_primary_container else R.color.on_surface_variant)
            (tile as LinearLayout).apply {
                (getChildAt(0) as CellsGlyph).color = if (on) getColor(R.color.primary) else color
                (getChildAt(1) as TextView).setTextColor(if (on) getColor(R.color.on_primary_container) else getColor(R.color.on_surface))
                (getChildAt(2) as TextView).setTextColor(color)
            }
        }
    }

    /** A small grid of [cw] × [ch] home-screen cells, for the size tiles. */
    private class CellsGlyph(ctx: android.content.Context, val cw: Int, val ch: Int) : View(ctx) {
        var color = 0
            set(v) { field = v; invalidate() }
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val r = android.graphics.RectF()
        override fun onDraw(canvas: android.graphics.Canvas) {
            val d = resources.displayMetrics.density
            val gap = 2 * d
            val span = maxOf(4, cw, ch)
            val unit = minOf((width - gap * (span - 1)) / span, (height - gap * (span - 1)) / span)
            val gridW = span * unit + (span - 1) * gap
            val gridH = span * unit + (span - 1) * gap
            val x0 = (width - gridW) / 2f
            val y0 = (height - gridH) / 2f
            // The home-screen grid faintly, and the widget's own cells filled.
            for (i in 0 until span) for (j in 0 until span) {
                paint.color = (color and 0x00FFFFFF) or 0x2E000000
                r.set(x0 + i * (unit + gap), y0 + j * (unit + gap), x0 + i * (unit + gap) + unit, y0 + j * (unit + gap) + unit)
                canvas.drawRoundRect(r, 1.5f * d, 1.5f * d, paint)
            }
            val w = cw * unit + (cw - 1) * gap
            val h = ch * unit + (ch - 1) * gap
            paint.color = color
            r.set(x0 + gridW - w, y0 + gridH - h, x0 + gridW, y0 + gridH)
            canvas.drawRoundRect(r, 3 * d, 3 * d, paint)
        }
    }

    /** Ready designs as small tiles drawn in their own colours, with the name under each. */
    private fun buildPresetTiles() {
        val row = findViewById<LinearLayout>(R.id.presets)
        row.isBaselineAligned = false
        Presets.all.forEach { (name, preset) ->
            val sample = FrameLayout(this).apply {
                background = if (preset.cut) cutShape(
                    (preset.color1 and 0x00FFFFFF) or ((preset.opacity * 255 / 100).coerceIn(0, 255) shl 24), dp(10).toFloat(),
                    dp(preset.borderDp).toFloat(), preset.borderColor,
                ) else GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    val alpha = (preset.opacity * 255 / 100).coerceIn(0, 255) shl 24
                    if (preset.bgType == WidgetStyle.BG_GRADIENT) {
                        orientation = GradientDrawable.Orientation.TL_BR
                        colors = intArrayOf((preset.color1 and 0x00FFFFFF) or alpha, (preset.color2 and 0x00FFFFFF) or alpha)
                    } else {
                        setColor((preset.color1 and 0x00FFFFFF) or alpha)
                    }
                    if (preset.borderDp > 0) setStroke(dp(preset.borderDp), preset.borderColor)
                }
                addView(TextView(this@WidgetConfigActivity).apply {
                    text = "5:17"
                    textSize = 15f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(preset.numbersColor())
                }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                addView(View(this@WidgetConfigActivity).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(2).toFloat()
                        setColor(preset.accentColor)
                    }
                }, FrameLayout.LayoutParams(dp(22), dp(4), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(9) })
            }
            // One rounded card per design, on a dark ground so clear designs still show.
            val holder = com.google.android.material.card.MaterialCardView(this).apply {
                if (preset.cut) cutCorners(dp(12).toFloat()) else { radius = dp(16).toFloat() }
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(0xFF1C1B22.toInt())
                addView(sample, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            presetCards += preset to holder
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), 0, dp(4), 0)
                isClickable = true
                isFocusable = true
                contentDescription = t("قالب {0}", name)
                addView(holder, LinearLayout.LayoutParams(dp(66), dp(66)))
                addView(TextView(this@WidgetConfigActivity).apply {
                    text = name
                    setTextAppearance(R.style.Text_LabelMedium)
                    setTextColor(getColor(R.color.on_surface))
                    gravity = Gravity.CENTER_HORIZONTAL
                    maxLines = 2
                    setPadding(0, dp(8), 0, 0)
                }, LinearLayout.LayoutParams(dp(66), LinearLayout.LayoutParams.WRAP_CONTENT))
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    custom()
                    style.applyVisual(preset)
                    syncControls()
                    updatePreview()
                }
            })
        }
        refreshPresetMarks()
    }

    private val presetCards = mutableListOf<Pair<WidgetStyle, com.google.android.material.card.MaterialCardView>>()

    /** Outlines the ready design that matches the current colours, if any. */
    private fun refreshPresetMarks() {
        presetCards.forEach { (p, card) ->
            val on = !style.followSystem && p.bgType == style.bgType && p.color1 == style.color1 &&
                p.textColor == style.textColor && p.accentColor == style.accentColor && p.opacity == style.opacity
            card.strokeWidth = dp(if (on) 2 else 1)
            card.strokeColor = getColor(if (on) R.color.primary else R.color.outline)
        }
    }

    // ---- colors ----

    /** [sameAsText] adds a first "=" swatch meaning "use the text colour" (value 0). */
    private fun buildSwatches(
        row: LinearLayout,
        selected: Int,
        sameAsText: Boolean = false,
        withAlpha: Boolean = false,
        onPick: (Int) -> Unit,
    ) {
        row.removeAllViews()
        if (sameAsText) {
            val same = TextView(this).apply {
                gravity = Gravity.CENTER
                textSize = 20f
                text = if (selected == 0) "✓" else "="
                typeface = android.graphics.Typeface.DEFAULT
                contentDescription = t("مثل لون النص")
                setTextColor(getColor(R.color.on_surface))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(getColor(R.color.surface_variant))
                    setStroke(dp(if (selected == 0) 2 else 1), getColor(if (selected == 0) R.color.primary else R.color.outline))
                }
                setOnClickListener {
                    custom()
                    onPick(0)
                    refreshSwatches()
                    updatePreview()
                }
            }
            row.addView(same, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })
        }
        val colors = PALETTE.toMutableList()
        if (selected != 0 && selected !in colors) colors.add(0, selected)
        colors.forEach { c ->
            val swatch = TextView(this).apply {
                gravity = Gravity.CENTER
                textSize = 16f
                text = if (c == selected) "✓" else ""
                typeface = android.graphics.Typeface.DEFAULT  // the app font draws ✓ like a V
                setTextColor(if (ColorUtils.calculateLuminance(c) > 0.5) Color.BLACK else Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    setStroke(dp(1), 0x55888888)
                }
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    custom()
                    onPick(c)
                    refreshSwatches()
                    updatePreview()
                }
            }
            row.addView(swatch, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) })
        }
        // Colour wheel with every shade (and opacity where it applies).
        val custom = View(this).apply {
            background = ColorPicker.wheelIcon(this@WidgetConfigActivity, dp(38))
            contentDescription = t("عجلة الألوان")
            setOnClickListener {
                val start = if (selected == 0) style.textColor else selected
                ColorPicker.show(this@WidgetConfigActivity, start, t("اختر اللون"), withAlpha) {
                    custom()
                    onPick(it)
                    refreshSwatches()
                    updatePreview()
                }
            }
        }
        row.addView(custom, LinearLayout.LayoutParams(dp(38), dp(38)))
    }

    // ---- image ----

    private fun hasImage() = editImage.exists() || WidgetStyle.imageFile(this, widgetId).exists()

    private fun launchPicker() {
        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    /** The latest picture asked for: one picked before it and finishing later is dropped. */
    private var importGen = 0
    private val importLock = Any()

    private fun importImage(uri: Uri) {
        val gen = synchronized(importLock) { ++importGen }
        thread {
            // Written to a side file of its own and moved into place only when whole (and still the
            // latest pick), so a save or discard meanwhile never sees a half-written picture, two
            // quick picks never write one file, and a failed write (disk full) is not a crash.
            val tmp = File(cacheDir, "bg_edit_${widgetId}_$gen.tmp")
            var latest = true
            val ok = runCatching {
                val bmp = ImageLoader.decodeScaled(this, uri, 1600) ?: return@runCatching false
                val written = FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bmp.recycle()
                written && synchronized(importLock) {
                    latest = gen == importGen
                    latest && tmp.renameTo(editImage)
                }
            }.getOrDefault(false)
            if (!ok) tmp.delete()
            if (!latest) return@thread
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!ok) {
                    toast(t("تعذّر فتح الصورة"))
                } else {
                    style.bgType = WidgetStyle.BG_IMAGE
                    syncControls()
                    updatePreview()
                }
            }
        }
    }

    // ---- save ----

    private fun save() {
        val finalImage = WidgetStyle.imageFile(this, widgetId)
        if (editImage.exists()) {
            // Copied beside the saved picture, then moved over it whole: should the copy fail
            // (storage full), the old picture stays and the editor stays open to try again.
            val part = File(finalImage.parentFile, finalImage.name + ".part")
            val placed = runCatching { editImage.copyTo(part, overwrite = true); part.renameTo(finalImage) }.getOrDefault(false)
            if (!placed) {
                part.delete()
                toast(t("تعذّر حفظ الملف"))
                return
            }
            editImage.delete()
        }
        if (style.bgType == WidgetStyle.BG_IMAGE && !finalImage.exists()) style.bgType = WidgetStyle.BG_SOLID
        // The counter and the dhikr shown move with taps on the widget, even while this screen is
        // open; the editor never changes them, so it keeps what the widget has now.
        WidgetStyle.load(this, widgetId).let { now ->
            style.dhikrCount = now.dhikrCount
            style.dhikrIndex = now.dhikrIndex
            style.textIndex = now.textIndex
            style.textDay = now.textDay
        }
        style.save(this, widgetId)
        // The picture offered to new widgets: not having it never undoes this save.
        if (style.bgType == WidgetStyle.BG_IMAGE) runCatching { finalImage.copyTo(WidgetStyle.lastImageFile(this), overwrite = true) }

        PrayerWidgetProvider.updateOne(this, widgetId)
        UpdateScheduler.scheduleNext(this)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        toast(t("تم حفظ الويدجت"))
        finish()
    }

    // ---- helpers ----

    /** A single-choice row of chips; [onPick] gets the index of the tapped chip. */
    private inner class Choices(
        private val group: ChipGroup,
        labels: List<String>,
        /** false for choices that don't change the style (re-syncing isn't needed). */
        private val refresh: Boolean = true,
        private val onPick: (Int) -> Unit,
    ) {
        private val ids = labels.map { label ->
            val chip = layoutInflater.inflate(R.layout.item_choice_chip, group, false) as Chip
            chip.id = View.generateViewId()
            chip.text = label
            group.addView(chip)
            chip.id
        }

        init {
            group.setOnCheckedStateChangeListener { _, checked ->
                if (syncing) return@setOnCheckedStateChangeListener
                val i = ids.indexOf(checked.firstOrNull() ?: return@setOnCheckedStateChangeListener)
                if (i < 0) return@setOnCheckedStateChangeListener
                group.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onPick(i)
                if (refresh) {
                    syncControls()
                    updatePreview()
                }
            }
        }

        fun select(index: Int) = group.check(ids[index.coerceIn(0, ids.lastIndex)])
    }

    private fun Slider.onUser(block: (Int) -> Unit) {
        addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            block(value.toInt())
            updateLabels()
            updatePreview()
        }
    }

    private fun Slider.setSafe(v: Int) {
        value = v.toFloat().coerceIn(valueFrom, valueTo)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        /** From this width the preview stands beside the settings; the page grows to [PAGE_DP]. */
        private const val SPLIT_DP = 800
        private const val PAGE_DP = 1160

        const val EXTRA_OPEN_NAQSH = "open_naqsh"
        private const val COMPACT_KEY = "widget_preview"
        private const val STATE_DRAFT = "draft"
        private const val PART_GENERAL = "general"
        private const val PART_CLOCK = "clock"
        private const val PART_DAY = "day"
        private const val PART_TOP = "top"
        private const val PART_BOTTOM = "bottom"
        private const val PART_LINES = "lines"

        private data class SizePreset(val cells: String, val w: Int, val h: Int)

        /**
         * The same thirteen home-screen sizes as the gallery and «إضافة» ([WidgetPin.groups]), at
         * the same room each has on this phone; shown as rows of tiles above the tabs.
         */
        private val SIZE_PRESETS: List<SizePreset> by lazy {
            WidgetPin.groups().values.flatten().map { SizePreset(it.cells, it.wDp, it.hDp) }
        }

        /** Typical launcher sizes in dp for each preview. */
        private val PREVIEW_SIZE = mapOf(
            WidgetRenderer.Kind.STRIP to (200 to 72),
            WidgetRenderer.Kind.SMALL to (160 to 160),
            WidgetRenderer.Kind.ROW to (320 to 150),
            WidgetRenderer.Kind.LIST to (210 to 230),
            WidgetRenderer.Kind.LARGE to (300 to 300),
        )
        private val PREVIEW_CELLS = mapOf(
            WidgetRenderer.Kind.STRIP to "2×1",
            WidgetRenderer.Kind.SMALL to "2×2",
            WidgetRenderer.Kind.ROW to "4×2",
            WidgetRenderer.Kind.LIST to "3×3",
            WidgetRenderer.Kind.LARGE to "4×4",
        )

        /** Label, getter and setter for each part's size (percent). */
        private val SIZE_PARTS: List<Triple<String, (WidgetStyle) -> Int, (WidgetStyle, Int) -> Unit>> = listOf(
            Triple(t("المدينة والتاريخ"), { s -> s.sizeHeader }, { s, v -> s.sizeHeader = v }),
            Triple(t("الصلاة القادمة"), { s -> s.sizeNext }, { s, v -> s.sizeNext = v }),
            Triple(t("العد التنازلي"), { s -> s.sizeCountdown }, { s, v -> s.sizeCountdown = v }),
            Triple(t("أسماء الصلوات"), { s -> s.sizeNames }, { s, v -> s.sizeNames = v }),
            Triple(t("الأوقات"), { s -> s.sizeTimes }, { s, v -> s.sizeTimes = v }),
            Triple(t("شريط الإقامة"), { s -> s.sizeIqama }, { s, v -> s.sizeIqama = v }),
            Triple(t("الأذكار والأدعية"), { s -> s.sizeDhikr }, { s, v -> s.sizeDhikr = v }),
            Triple(t("تقويم الشهر"), { s -> s.sizeCalendar }, { s, v -> s.sizeCalendar = v }),
        )
        private val SIZE_PART_TARGETS = listOf(
            WidgetRenderer.SizeTarget.HEADER, WidgetRenderer.SizeTarget.NEXT,
            WidgetRenderer.SizeTarget.COUNTDOWN, WidgetRenderer.SizeTarget.PRAYER_NAMES,
            WidgetRenderer.SizeTarget.PRAYER_TIMES, WidgetRenderer.SizeTarget.IQAMA,
            WidgetRenderer.SizeTarget.DHIKR, WidgetRenderer.SizeTarget.CALENDAR,
        )

        private val PALETTE = listOf(
            // The app's own colours first: cream, navy, brown-gold, gold, the zellige teal (day and night).
            0xFFF6F2EA, 0xFF121726, 0xFF83631F, 0xFF2F7F78, 0xFF6FC2B8,
            0xFFFFFFFF, 0xFFF2F2F7, 0xFF8E8E93, 0xFF1F1F21, 0xFF000000,
            0xFFE0B84F, 0xFFC9A44C, 0xFF3E91FF, 0xFF5856D6, 0xFFAF52DE,
            0xFFE91E63, 0xFFFF3B30, 0xFFFF9500, 0xFFFFD54F, 0xFF34C759,
            0xFF00897B, 0xFF0F2027, 0xFF2C5364, 0xFF5D4037, 0xFFD7A86E,
        ).map { it.toInt() }
    }
}
