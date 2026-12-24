package com.adhan.widget

import android.animation.ValueAnimator
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import java.io.File
import java.io.FileOutputStream
import java.util.IdentityHashMap
import kotlin.concurrent.thread

/**
 * The widget's design studio: the real widget on the phone's own wallpaper, always in view, and
 * under it a bar of tools whose controls change it at once. Opened when the widget is placed, from
 * the launcher's long-press «Settings», from the widget, or from the app.
 *
 * What can be changed and when each control applies is in [EditorTools]; here is the screen: the
 * stage, the panel, undo and redo, the picture, and saving.
 */
class WidgetConfigActivity : AppCompatActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    internal lateinit var style: WidgetStyle
        private set
    private lateinit var originalStyle: WidgetStyle
    /** The picture picked in this session, or null for the widget's saved one. */
    private var picture: File? = null
    /** Size (dp) being previewed; starts at the widget's real size when the launcher reports it. */
    private var previewSize = 320 to 150
    private var ownSize = 320 to 150

    // ---- what the widget is now, worked out once after each change ([study]) ----

    /** The widget as it looks: with the time of day's colours, when they are on. */
    internal lateinit var look: WidgetStyle
        private set
    internal lateinit var caps: WidgetRenderer.EditorCaps
        private set
    /** The design drawn at this size (the chosen one, or the automatic one where it has no room). */
    internal var drawn = WidgetStyle.LAYOUT_AUTO
        private set
    internal val naqsh get() = drawn == WidgetStyle.LAYOUT_NAQSH
    /** Drawn over a Haram's photo, which covers any background. */
    internal var haram = false
        private set
    /** The room inside the margin the widget keeps on the home screen. */
    internal var fit = 320 to 150
        private set
    /** Text parts shown now, and those there would be room for with everything switched on. */
    internal var targets: Set<WidgetRenderer.SizeTarget> = emptySet()
        private set
    internal var possible: Set<WidgetRenderer.SizeTarget> = emptySet()
        private set
    /** The parts on show whose outline can have a colour of its own. */
    internal var outlined: Set<String> = emptySet()
        private set
    /** Shows the iqama bar though no iqama is awaited: while its own controls are used. */
    internal var sampleIqama = false
    /** Shows the note of a recommended fast on any day: just after it is turned on. */
    internal var sampleFast = false
    /** «شريط التقدم» is on show, not the iqama bar that takes its place while an iqama is awaited. */
    internal var progress = false
        private set

    private lateinit var kit: EditorKit
    private lateinit var tools: EditorTools

    // ---- views ----

    private lateinit var wall: View
    private lateinit var stage: FrameLayout
    private lateinit var previewArea: FrameLayout
    private lateinit var taps: PreviewTapLayer
    private lateinit var handles: DayWidthHandles
    private lateinit var subtitle: TextView
    private lateinit var undoButton: ImageButton
    private lateinit var redoButton: ImageButton
    private lateinit var sizeButton: MaterialButton
    private lateinit var wallButton: ImageButton
    private lateinit var panel: LinearLayout
    private lateinit var partBar: LinearLayout
    private lateinit var partTitle: TextView
    private lateinit var tabs: TabLayout
    /** The panel between its grip and the tools: its height is what the grip changes. */
    private lateinit var body: LinearLayout
    private lateinit var page: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var column: LinearLayout
    private lateinit var dock: EditorDock
    private var previewView: View? = null
    private var previewFrame: View? = null

    /** The stage beside the panel: a tablet, an open fold, or a phone on its side. */
    private val beside get() = resources.configuration.let { it.screenWidthDp >= SPLIT_DP || (it.screenHeightDp < SHORT_DP && it.screenWidthDp > it.screenHeightDp) }

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importImage(uri)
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
        // The phone's own wallpaper behind the widget, as it will stand on the home screen.
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)

        style = WidgetStyle.load(this, widgetId)
        style.widgetId = widgetId
        originalStyle = style.copy()
        // Android recreated this screen mid-edit (a turned screen, a theme change, the app sent
        // away and back): the unsaved design and its picture carry on. A fresh opening starts clean.
        val draft = if (savedInstanceState?.getBoolean(STATE_DRAFT) == true) WidgetStyle.loadDraft(this, widgetId) else null
        if (draft != null) {
            style = draft
            style.widgetId = widgetId
            picture = savedInstanceState?.getString(STATE_PICTURE)?.let { File(cacheDir, it) }?.takeIf { it.exists() }
        } else {
            clearPictures()
        }
        WidgetStyle.deleteDraft(this, widgetId)
        session.onPicture = ::pictureRead

        val launcherSizes = PrayerWidgetProvider.manager(this)?.let { PrayerWidgetProvider.sizesOf(this, it, widgetId).first }.orEmpty()
        ownSize = WidgetRenderer.previewSizeFor(
            launcherSizes.map { it.width.toInt() to it.height.toInt() },
            resources.configuration.screenWidthDp, resources.configuration.screenHeightDp,
        ) ?: (320 to 150)
        previewSize = ownSize
        savedInstanceState?.getIntArray(STATE_SIZE)?.let { previewSize = it[0] to it[1] }

        kit = EditorKit(this, ::edit)
        study()
        tools = EditorTools(this, kit)
        setContentView(build())
        AppFonts.enlargeTexts(window.decorView)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (part != null) closePart() else requestClose()
            }
        })
        open = savedInstanceState?.getString(STATE_TOOL) ?: "design"
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::style.isInitialized || isFinishing) return
        WidgetStyle.saveDraft(this, widgetId, style)
        outState.putBoolean(STATE_DRAFT, true)
        outState.putString(STATE_PICTURE, picture?.name)
        outState.putString(STATE_TOOL, open)
        // The widget's own size is asked for again: it is another one on a turned screen.
        if (previewSize != ownSize) outState.putIntArray(STATE_SIZE, intArrayOf(previewSize.first, previewSize.second))
    }

    override fun onDestroy() {
        session.onPicture = null
        super.onDestroy()
    }

    // ---- the change, undo and redo ----

    /** [own]: the user's own colours kept at that moment ([Session.own]). */
    internal class Step(val style: WidgetStyle, val picture: File?, val own: WidgetStyle?)

    /** What goes on when a turned screen makes this one again, beside the draft. */
    internal class Session : ViewModel() {
        val past = ArrayDeque<Step>()
        val future = ArrayDeque<Step>()
        /** The user's own colours, as they were left for the phone's or the time of day's. */
        var own: WidgetStyle? = null
        /** The latest picture asked for: one picked before it and finishing later is dropped. */
        var importGen = 0
        var onPicture: ((File?) -> Unit)? = null

        override fun onCleared() {
            importGen++
        }
    }

    private val session: Session by viewModels()
    private val past get() = session.past
    private val future get() = session.future
    private var refreshing = false

    /** The slide under way, whether it has its step yet, and the words' colours it found. */
    private var slide: Any? = null
    private var stepped = false
    private var inks: Triple<Int, Int, Int>? = null

    /**
     * Every change goes through here: it can be undone, and the widget shows it at once. Changes
     * with the same [slide] (one slide of a slider) are one step back.
     */
    fun edit(slide: Any? = null, change: () -> Unit) {
        if (slide == null || slide !== this.slide) {
            stepped = false
            inks = null
        }
        this.slide = slide
        val before = Step(style.copy(), picture, session.own)
        sampleFast = false
        // Its own outline colour is picked on it, one after the other.
        sampleIqama = sampleIqama && if (part != null) partKind == WidgetStyle.OUTLINE_IQAMA else open == "colours" && tools.outlinesIqama
        change()
        if (style != before.style || picture != before.picture) {
            if (!stepped) {
                past.addLast(before)
                if (past.size > MAX_STEPS) past.removeFirst()
            }
            stepped = true
            future.clear()
        }
        // Many changes in one frame (a slider under the finger) are drawn once.
        if (refreshing) return
        refreshing = true
        panel.postOnAnimation {
            refreshing = false
            if (!isDestroyed) refresh()
        }
    }

    private fun step(from: ArrayDeque<Step>, to: ArrayDeque<Step>) {
        val target = from.removeLastOrNull() ?: return
        to.addLast(Step(style.copy(), picture, session.own))
        // The screen may have gone dark or light since.
        style = target.style.resolveAppearance(this)
        picture = target.picture
        session.own = target.own
        slide = null
        refresh()
    }

    /** The colours seen now become the widget's own: the phone or the time of day no longer changes them. */
    internal fun ownColours() {
        if (style.showTimeColors) {
            style.applyTimeColors(this)
            style.showTimeColors = false
            // Else Naqsh would go to the wallpaper's colour, not the one seen now.
            if (drawn == WidgetStyle.LAYOUT_NAQSH) style.naqshDynamic = false
        }
        style.followSystem = false
    }

    internal fun takeColoursFrom(source: EditorRules.Source) {
        val now = EditorRules.source(style)
        if (source == now) return
        // Under the time of day's colours the style still has the user's own, unless it followed the phone.
        if (now == EditorRules.Source.OWN || (now == EditorRules.Source.DAY && !style.followSystem && session.own == null)) session.own = style.copy()
        if (source == EditorRules.Source.OWN) {
            session.own?.let { EditorRules.giveBack(style, it) } ?: ownColours()
        } else {
            EditorRules.follow(style, source)
            style.resolveAppearance(this)
        }
    }

    /** The time of day's colours leave the border's thickness alone, so they stay on; the phone's look has a thickness of its own. */
    internal fun setBorder(dp: Int) {
        style.followSystem = false
        style.borderDp = dp
        session.own = session.own?.copy(borderDp = dp)
    }

    /**
     * Before the background changes: the words' colours as the slide found them, so what its middle
     * hid isn't lost when its end shows it again.
     */
    internal fun startFromInks() {
        val (text, number, accent) = inks ?: Triple(style.textColor, style.numberColor, style.accentColor).also { inks = it }
        style.textColor = text
        style.numberColor = number
        style.accentColor = accent
    }

    private fun study() {
        val (w, h) = previewSize
        look = if (style.showTimeColors) style.copy().also { it.applyTimeColors(this) } else style
        fit = WidgetRenderer.innerSize(this, look, w, h)
        val placed = WidgetRenderer.placed(this, look, w, h)
        drawn = EditorRules.drawn(placed.layout, fit.first, fit.second)
        caps = WidgetRenderer.editorCaps(placed, fit.first, fit.second, WidgetRenderer.sizesMainText(this))
        targets = WidgetRenderer.visibleSizeTargets(placed, fit.first, fit.second)
        // A switch must stay in place after it is turned off, or the part could never come back.
        possible = WidgetRenderer.visibleSizeTargets(
            placed.copy(showCity = true, showHijri = true, showGregorian = true, showCountdown = true, showDhikr = true, showIqamaBar = true, footer = WidgetStyle.FOOTER_NONE),
            fit.first, fit.second,
        )
        haram = WidgetRenderer.showsHaramPhoto(this, placed, fit.first, fit.second)
        progress = WidgetRenderer.showsProgress(placed, fit.first, fit.second) &&
            (!WidgetRenderer.showsIqamaBar(placed, fit.first, fit.second) || !sampleIqama && PrayerRepo.currentIqama(this) == null)
    }

    /** Whether «ص / م» would be written anywhere now: some designs show a time only on some days or with room for it. */
    internal fun writesAmPm(): Boolean {
        if (drawn == WidgetStyle.LAYOUT_QIBLA) return seen(R.id.qibla_next)
        if (drawn != WidgetStyle.LAYOUT_SEASON && drawn != WidgetStyle.LAYOUT_SUNNAH) return true
        fun words(on: Boolean): List<String> {
            val (w, h) = previewSize
            val app = applicationContext
            val v = WidgetRenderer.build(this, look.copy(showAmPm = on), w, h, image(), forHomeScreen = false).apply(app, FrameLayout(app))
            return texts(v).map { it.text.toString() }.toList()
        }
        return words(true) != words(false)
    }

    /** Whether the Hijri date has a place now: the season card's last line is often about something else. */
    internal fun writesHijri(): Boolean {
        if (drawn != WidgetStyle.LAYOUT_SEASON) return true
        val hint = previewView?.findViewById<TextView>(R.id.season_hint) ?: return false
        // Only a date turned off hides it.
        if (hint.visibility != View.VISIBLE) return true
        val zone = AppPrefs.location(this).zoneId
        val today = java.time.LocalDate.now(zone)
        return listOf(today, today.plusDays(1)).any { hint.text.toString() == WidgetRenderer.convertDigits(Hijri.format(it, zone, withYear = false), look.digits) }
    }

    /** Whether the widget shows any digit now, for the choice of their shape. */
    internal fun writesDigits(): Boolean =
        if (naqsh) style.naqshClockShow || style.showNaqshNext || style.showNaqshDetails && (style.showNaqshWeather || style.showNaqshDate || style.showNaqshHijri)
        else previewView?.let { v -> texts(v).any { it.text.any(Char::isDigit) } } ?: true

    /** Whether the preview shows the view [id]: some designs drop a line where it has no room. */
    internal fun seen(id: Int) = previewView?.findViewById<View>(id)?.visibility == View.VISIBLE

    /** The preview's dhikr letters at 100%, in pixels; 0 with none shown. */
    private fun dhikrPx() = previewView?.findViewById<TextView>(R.id.dhikr)
        ?.let { it.textSize * 100f / look.sizeDhikr.coerceAtMost(100) } ?: 0f

    /** As the text itself is sized: with a large system text, big letters grow less than small ones. */
    private fun spPx(sp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)

    /** Not already at its smallest letters. */
    internal fun dhikrCanShrink() = look.sizeDhikr < 100 || dhikrPx() > spPx(8.5f)

    /** At the largest letters it takes at 100%, so there may be room for more. */
    internal fun dhikrCanGrow() = look.sizeDhikr > 100 ||
        EditorRules.atLargest(dhikrPx(), spPx(8f), spPx(WidgetRenderer.dhikrMaxSp(100).toFloat()), spPx(1f))

    private fun refresh() {
        study()
        render()
        showPanel()
        val changed = hasUnsavedChanges()
        subtitle.text = if (changed) t("تغييرات غير محفوظة") else t("اضغط أي جزء من الويدجت لتعديله")
        subtitle.setTextColor(getColor(if (changed) R.color.primary else R.color.on_surface_variant))
        for ((button, on) in listOf(undoButton to past.isNotEmpty(), redoButton to future.isNotEmpty())) {
            button.isEnabled = on
            button.imageAlpha = if (on) 255 else 90
        }
        nameSize()
    }

    private fun nameSize() {
        // A size picked to try differs from the widget's own on the home screen: say so.
        // A wide screen's home grid isn't known, so the widget's own size isn't put in cells there.
        val cells = if (previewSize == ownSize && resources.configuration.smallestScreenWidthDp >= 600) t("مقاس المعاينة")
            else WidgetsFragment.cells(cellsOf(previewSize))
        val other = t("معاينة مقاس آخر · {0}", cells)
        val room = (sizeButton.parent as? View)?.width ?: 0
        val fits = sizeButton.paint.measureText(other) + sizeButton.paddingLeft + sizeButton.paddingRight + dp(32) <= room
        sizeButton.text = if (previewSize != ownSize && fits) other else cells
        sizeButton.contentDescription = t("حجم {0}", cellsOf(previewSize))
    }

    private fun hasUnsavedChanges() = style != originalStyle || picture != null

    private fun image() = picture ?: WidgetStyle.imageFile(this, widgetId)

    // ---- the stage ----

    private fun texts(root: View): Sequence<TextView> = sequence {
        if (root.visibility != View.VISIBLE) return@sequence
        if (root is TextView) yield(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) yieldAll(texts(root.getChildAt(i)))
    }

    private fun nameOf(v: View) = if (v.id == View.NO_ID) "" else runCatching { resources.getResourceEntryName(v.id) }.getOrDefault("")

    private fun render() {
        val (w, h) = previewSize
        val rv = WidgetRenderer.build(this, look, w, h, image(), forHomeScreen = false, margin = true, sampleIqama = sampleIqama, sampleFast = sampleFast)
        // Application context: the activity's AppCompat inflater would swap in views RemoteViews can't drive.
        val view = rv.apply(applicationContext, previewArea)
        WidgetRenderer.matchCountdownDigits(view, style.digits)
        WidgetRenderer.applyMithanaFont(this, view, style)
        // The widget keeps its own text sizes, whatever the app's font asks of the app's screens.
        texts(view).forEach { it.setTag(R.id.tag_font_scaled, true) }
        // In a frame that draws the text outline over the live views (taps still find the views).
        val frame = WidgetOutline.Frame(this).apply {
            style = look
            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        previewArea.removeAllViews()
        previewArea.addView(frame, FrameLayout.LayoutParams(dp(w), dp(h), Gravity.CENTER))
        // Laid out at once: the panel asks how large the dhikr came out ([dhikrPx]).
        frame.measure(View.MeasureSpec.makeMeasureSpec(dp(w), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dp(h), View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, dp(w), dp(h))
        previewView = view
        previewFrame = frame
        fitPreview()
        taps.target = view
        taps.invalidate()
        outlined = if (naqsh) setOfNotNull(
            WidgetStyle.OUTLINE_CLOCK.takeIf { style.naqshClockShow },
            WidgetStyle.OUTLINE_DAY.takeIf { style.naqshDayShow },
            WidgetStyle.OUTLINE_LINES.takeIf { style.showNaqshNext || EditorRules.naqshBottom(style) },
        ) else texts(view).filter { it.text.isNotBlank() }.mapNotNull { WidgetOutline.partOf(nameOf(it)) }.toSet()
        placeDayHandles(view)
    }

    /** At its real size where there is room, smaller where there isn't. */
    private fun fitPreview() {
        val frame = previewFrame ?: return
        val (w, h) = previewSize
        val roomW = previewArea.width - dp(24)
        val roomH = previewArea.height - dp(16)
        if (roomW <= 0 || roomH <= 0) return
        val scale = minOf(1f, roomW / dp(w).toFloat(), roomH / dp(h).toFloat())
        frame.scaleX = scale
        frame.scaleY = scale
        taps.invalidate()
    }

    /** The main colour of the phone's wallpaper; a dark one where the phone doesn't tell. */
    internal val wallColour by lazy {
        if (android.os.Build.VERSION.SDK_INT < 27) DARK_WALL
        else runCatching { android.app.WallpaperManager.getInstance(this).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb() }.getOrNull() ?: DARK_WALL
    }

    private var walls = 0

    /** The preview's wallpaper: the phone's own, then a dark and a light one, to check the widget reads on all. */
    private fun showWall() {
        wall.visibility = if (walls == 0) View.GONE else View.VISIBLE
        if (walls > 0) wall.setBackgroundResource(if (walls == 1) R.drawable.preview_wall_dark else R.drawable.preview_wall_light)
        // The button shows what the next tap brings.
        val (icon, name) = when (walls) {
            0 -> R.drawable.ic_moon to t("معاينة على خلفية داكنة")
            1 -> R.drawable.ic_sun to t("معاينة على خلفية فاتحة")
            else -> R.drawable.ic_phone to t("معاينة على خلفية الجوال")
        }
        wallButton.setImageResource(icon)
        wallButton.contentDescription = name
        TooltipCompat.setTooltipText(wallButton, name)
    }

    /** Where the day's name was when a handle went down: its box (px of the handles' view) and width. */
    private var dragStart: Triple<RectF, Float, Float>? = null

    /**
     * «خط مئذنة الثاني» in «نقش»: the two handles at the ends of the day's name in the preview.
     * Dragging the right one widens or narrows the name with its left edge fixed, and the left one
     * with its right edge fixed (the place setting moves the name's centre to keep it so).
     */
    private fun placeDayHandles(preview: View) {
        val canvasView = preview.findViewById<View>(R.id.naqsh_canvas)
        val (w, h) = fit
        val found = if (canvasView != null && naqsh) runCatching { NaqshRenderer.midhanaDayBox(this, look, w, h) }.getOrNull() else null
        if (found == null) {
            handles.box = null
            return
        }
        handles.post {
            // The picture's place in the window, as the handles' view sees it (the preview is scaled).
            val r = Rect()
            if (!canvasView.getGlobalVisibleRect(r)) return@post
            val at = IntArray(2).also { handles.getLocationInWindow(it) }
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
                edit(dragStart) {
                    style.naqshDayWidth = newWidth
                    style.naqshDayX = newX
                }
            }
            handles.onEnd = { dragStart = null }
        }
    }

    // ---- the panel ----

    /** The open tool, the page each tool was last on, and the tapped part whose controls stand in for a tool. */
    private var open = "design"
    private val pageOf = HashMap<String, Int>()
    private var part: EditorTool? = null
    private var partKind = ""
    /** The rows' views, made as their page first opens. */
    private val built = IdentityHashMap<EditorRow, EditorRow.Built>()
    private var shownRows: List<EditorRow> = emptyList()
    private var shownKey = ""
    private var tabTitles: List<String> = emptyList()

    private fun showPanel() {
        val all = tools.all.filter { it.shown }
        // The open tool may have nothing left to change (another design was picked).
        if (part == null && open != SIZE && all.none { it.key == open }) open = all.first().key
        val tool = part ?: if (open == SIZE) sizeTool else all.first { it.key == open }
        dock.show(all, if (part == null) open else null)
        val pages = tool.pages.filter { it.shown }
        val at = (pageOf[tool.key] ?: 0).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        val now = pages.getOrNull(at)

        kit.syncing = true
        partBar.visibility = if (part != null || tool === sizeTool) View.VISIBLE else View.GONE
        partTitle.text = tool.title
        val titles = if (pages.size > 1) pages.map { it.title } else emptyList()
        if (titles != tabTitles) {
            tabTitles = titles
            tabs.removeAllTabs()
            titles.forEach { tabs.addTab(tabs.newTab().setText(it), false) }
        }
        tabs.visibility = if (titles.isEmpty()) View.GONE else View.VISIBLE
        if (titles.isNotEmpty()) tabs.getTabAt(at)?.takeIf { !it.isSelected }?.select()

        val key = "${tool.key}/${now?.title}"
        val rows = now?.rows.orEmpty()
        val opened = key != shownKey || rows !== shownRows
        val grid = now?.grid?.invoke()
        if (opened) {
            shownKey = key
            shownRows = rows
            column.removeAllViews()
            (column.parent as? ViewGroup)?.removeView(column)
            page.removeAllViews()
            rows.forEach { row -> column.addView(built.getOrPut(row) { row.build() }.view, LinearLayout.LayoutParams(MATCH, WRAP)) }
            if (grid != null) {
                (grid.view.parent as? ViewGroup)?.removeView(grid.view)
                column.setPadding(dp(4), dp(4), dp(4), dp(4))
                grid.head(column)
                page.addView(grid.view, FrameLayout.LayoutParams(MATCH, MATCH))
            } else {
                designGrid.head(null)
                lookGrid.head(null)
                column.setPadding(dp(16), dp(4), dp(16), dp(16))
                scroll.removeAllViews()
                scroll.addView(column)
                scroll.scrollTo(0, 0)
                page.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
            }
        }
        rows.forEach { row ->
            val b = built.getValue(row)
            val on = row.shown()
            b.view.visibility = if (on) View.VISIBLE else View.GONE
            if (on) b.sync()
        }
        if (grid != null) {
            grid.show(if (grid === designGrid) designs() else looks())
            if (opened) grid.showChosen()
        }
        kit.syncing = false
    }

    private fun openTool(key: String) {
        // The open tool again: the panel makes way for the widget, and comes back with it.
        if (part == null && key == open && !beside) return resizePanel(if (body.height < dp(40)) panelHeight else 0)
        part = null
        taps.marked = null
        open = key
        showPanel()
        if (!beside && body.height < dp(40)) resizePanel(panelHeight)
    }

    private fun openPage(tool: EditorTool, at: Int) {
        pageOf[tool.key] = at
        if (part == null && open == tool.key) showPanel() else openTool(tool.key)
        if (!beside && body.height < dp(40)) resizePanel(panelHeight)
    }

    /** A tapped part of the preview: its own controls, together, whichever tools they belong to. */
    private fun openPart(id: Int) {
        val view = previewView?.findViewById<View>(id)
        if (view != null && nameOf(view) == "naqsh_canvas") {
            val (tool, at) = tools.naqshAt(taps.lastFraction)
            return openPage(tool, at)
        }
        val tool = tools.part(id, view)
        if (tool.key != EditorTools.PART) return openPage(tool, 0)
        part = tool
        val kind = partKey(nameOf(view!!))
        partKind = kind
        taps.marked = { v -> partKey(nameOf(v)) == kind }
        showPanel()
        if (!beside && body.height < dp(40)) resizePanel(panelHeight)
    }

    /** Views changed together share a key: the five prayers' times are one part. */
    private fun partKey(name: String) = when {
        name.startsWith("header") || name.startsWith("next_") -> name
        else -> WidgetOutline.partOf(name) ?: name
    }

    private fun closePart() {
        part = null
        taps.marked = null
        showPanel()
    }

    private var panelHeight = 0
    private var panelMove: ValueAnimator? = null

    private fun setPanel(height: Int) {
        body.layoutParams = body.layoutParams.apply { this.height = height.coerceAtLeast(0) }
    }

    private fun resizePanel(to: Int) {
        panelMove?.cancel()
        panelMove = ValueAnimator.ofInt(body.height, to).apply {
            duration = 200
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { setPanel(it.animatedValue as Int) }
            start()
        }
    }

    /** The grip: dragged, the panel takes more or less of the screen; tapped, it folds away or comes back. */
    private fun gripTouch(grip: View) {
        var from = 0f
        var height = 0
        var moved = false
        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
        grip.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { panelMove?.cancel(); from = e.rawY; height = body.height; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val by = (from - e.rawY).toInt()
                    if (!moved && kotlin.math.abs(by) < slop) return@setOnTouchListener true
                    moved = true
                    setPanel((height + by).coerceIn(0, dp((resources.configuration.screenHeightDp * 0.6f).toInt())))
                }
                MotionEvent.ACTION_UP -> when {
                    !moved -> v.performClick()
                    body.height < dp(120) -> resizePanel(0)
                    else -> panelHeight = body.height
                }
            }
            true
        }
        grip.setOnClickListener { resizePanel(if (body.height < dp(40)) panelHeight else 0) }
    }

    // ---- the pictures to choose from ----

    internal val designGrid by lazy { EditorGrid(this, ::image) { previewSize } }
    internal val lookGrid by lazy { EditorGrid(this, ::image) { previewSize } }

    /** Every design with room at this size, none held back; the app's own first. */
    private fun designs(): List<EditorGrid.Tile> {
        val (w, h) = previewSize
        val auto = WidgetRenderer.kindFor(style.copy(layout = WidgetStyle.LAYOUT_AUTO), fit.first, fit.second)
        val own = WidgetStyle.MITHANA + WidgetStyle.LAYOUT_NAQSH
        val extra = WidgetRenderer.EXTRA_LAYOUTS.keys.filter { WidgetRenderer.fitsOnHome(this, look, it, w, h) }
        // The arrangement the automatic design already has at this size is not offered twice.
        val basic = WidgetRenderer.LAYOUT_OF.filter { (kind, layout) ->
            WidgetRenderer.suits(kind, fit.first, fit.second) && (kind != auto || layout == style.layout)
        }.values
        val names = WidgetRenderer.EXTRA_LAYOUTS + WidgetRenderer.LAYOUT_OF.entries.associate { it.value to t("مواقيت اليوم") + " · " + it.key.label } +
            (WidgetStyle.LAYOUT_AUTO to t("مواقيت اليوم"))
        return (listOf(WidgetStyle.LAYOUT_AUTO) + extra.filter { it in own } + basic + extra.filter { it !in own }).map { layout ->
            EditorGrid.Tile(layout, names.getValue(layout), look.copy(layout = layout), layout == drawn) { edit { style.layout = layout } }
        }
    }

    private fun looks(): List<EditorGrid.Tile> = Presets.all.map { (name, preset) ->
        val with = style.copy().also { EditorRules.applyLook(it, preset, naqsh) }
        EditorGrid.Tile(name, name, with, with == style) { edit { EditorRules.applyLook(style, preset, naqsh) } }
    }

    /** The chosen design's name, when it has no room at this size. */
    internal fun unsuitable(): String? {
        val kind = WidgetRenderer.LAYOUT_OF.entries.firstOrNull { it.value == style.layout }?.key
        if (kind != null) return kind.label.takeIf { !WidgetRenderer.suits(kind, fit.first, fit.second) }
        return WidgetRenderer.EXTRA_LAYOUTS[style.layout]?.takeIf { drawn != style.layout }
    }

    // ---- the size tried ----

    private val sizeTool by lazy {
        EditorTool(SIZE, t("مقاس المعاينة"), 0, listOf(EditorPage(t("مقاس المعاينة"), listOf(
            EditorRow { sizeTiles() },
            kit.action(t("ارجع لمقاس الويدجت"), { trySize(ownSize) }) { previewSize != ownSize },
        ))))
    }

    private fun trySize(size: Pair<Int, Int>) {
        previewSize = size
        refresh()
    }

    /** The home-screen size nearest [size], as «4×2». */
    private fun cellsOf(size: Pair<Int, Int>) = SIZES.minBy { kotlin.math.abs(it.w - size.first) + kotlin.math.abs(it.h - size.second) }.cells

    private fun sizeTiles(): EditorRow.Built {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = L.direction }
        val tiles = ArrayList<Pair<SizePreset, LinearLayout>>()
        SIZES.chunked(5).forEach { some ->
            val row = LinearLayout(this).apply { layoutDirection = L.direction }
            some.forEach { size ->
                val (cw, ch) = size.cells.split('×').map { it.trim().toInt() }
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(8), dp(4), dp(6))
                    isClickable = true
                    isFocusable = true
                    foreground = getDrawable(R.drawable.row_ripple)
                    addView(CellsGlyph(this@WidgetConfigActivity, cw, ch), LinearLayout.LayoutParams(dp(26), dp(26)))
                    addView(TextView(this@WidgetConfigActivity).apply {
                        text = WidgetsFragment.cells(size.cells)
                        setTextAppearance(R.style.Text_LabelMedium)
                        maxLines = 1
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                    })
                    setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        trySize(if (size.cells == cellsOf(ownSize)) ownSize else size.w to size.h)
                    }
                }
                row.addView(tile, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                tiles += size to tile
            }
            // The last row keeps the tiles as wide as the others.
            repeat(5 - some.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(dp(3), 0, dp(3), 0) }) }
            box.addView(row)
        }
        return EditorRow.Built(box) {
            val now = cellsOf(previewSize)
            tiles.forEach { (size, tile) ->
                val on = size.cells == now
                tile.isSelected = on
                tile.contentDescription = t("حجم {0}", size.cells) + if (on) t("، المحدد للمعاينة") else ""
                tile.background = Shapes.cut(this, Shapes.MEDIUM, getColor(if (on) R.color.primary_container else R.color.surface), getColor(if (on) R.color.primary else R.color.outline), if (on) 2f else 1f)
                (tile.getChildAt(0) as CellsGlyph).color = getColor(if (on) R.color.primary else R.color.on_surface_variant)
                (tile.getChildAt(1) as TextView).setTextColor(getColor(if (on) R.color.on_primary_container else R.color.on_surface))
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

    fun resetNaqsh() {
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
        style.naqshAmPm = d.naqshAmPm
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

    // ---- choosers ----

    /** A list of fonts, each name written in its own letters. */
    private fun chooseFont(title: String, fonts: List<Pair<String, Typeface?>>, now: Int, onPick: (Int) -> Unit) {
        val list = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice, fonts.map { it.first }) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = super.getView(position, convertView, parent).also {
                (it as TextView).typeface = fonts[position].second ?: Typeface.DEFAULT
                it.textSize = 20f
                it.setTextColor(getColor(R.color.on_surface))
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setSingleChoiceItems(list, now) { dialog, i ->
                onPick(i)
                dialog.dismiss()
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    internal fun pickClockFont() = NaqshFonts.clock.let { fonts ->
        chooseFont(t("خط الساعة"), fonts.map { it.label to NaqshFonts.clockTypeface(this, it.key) }, fonts.indexOf(NaqshFonts.clockByKey(style.naqshClockFont))) { i ->
            edit { style.naqshClockFont = fonts[i].key }
        }
    }

    internal fun pickDayFont() = NaqshFonts.all.let { fonts ->
        chooseFont(t("خط اليوم"), fonts.map { it.label to NaqshFonts.typeface(this, it.key) }, fonts.indexOf(NaqshFonts.byKey(style.naqshDayFont))) { i ->
            edit {
                val second = fonts[i].key == Midhana2.KEY
                // «خط مئذنة الثاني» opens at its own width (100%) with the pen's grain.
                if (second && style.naqshDayFont != Midhana2.KEY) {
                    style.naqshDayWidth = 100
                    style.naqshDayTexture = true
                }
                style.naqshDayFont = fonts[i].key
            }
        }
    }

    internal fun pickTravelCity() = CityPicker.pick(this, t("مدينة السفر"), AppPrefs.travel(this)?.name, includeCurrent = false) { city ->
        if (city != null) AppPrefs.setTravel(this, city)
        appChanged()
    }

    /** One of the world clock's two cities ([i] 0 or 1), this widget's own. */
    internal fun pickWorldCity(i: Int, title: String) =
        CityPicker.pick(this, title, WidgetRenderer.worldCities(this, style)[i].first, includeCurrent = false) { city ->
            if (city != null) edit { if (i == 0) style.worldCity1 = WidgetStyle.keptCity(city) else style.worldCity2 = WidgetStyle.keptCity(city) }
        }

    internal fun pickMosque() = askMosqueName(this) { appChanged() }

    /** A setting of the app's shown by the widget was changed here: kept at once, for every widget that shows it. */
    private fun appChanged() {
        refresh()
        PrayerWidgetProvider.updateAll(this)
    }

    // ---- the picture ----

    internal fun hasImage() = image().exists()

    internal fun launchPicker() = pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    private fun clearPictures(but: File? = null) {
        cacheDir.listFiles { f -> f.name.startsWith("bg_edit_$widgetId.") || f.name.startsWith("bg_edit_${widgetId}_") }
            ?.forEach { if (it != but) it.delete() }
    }

    private var photo: Pair<String, Int?>? = null

    /** The average colour of the picture in use, null with none. */
    internal fun photoColour(): Int? {
        val file = image()
        val key = "${file.path} ${file.lastModified()}"
        photo?.let { if (it.first == key) return it.second }
        val average = runCatching {
            android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 32 })?.let { small ->
                val all = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
                android.graphics.Color.rgb(all.sumOf { it shr 16 and 0xFF } / all.size, all.sumOf { it shr 8 and 0xFF } / all.size, all.sumOf { it and 0xFF } / all.size)
            }
        }.getOrNull()
        photo = key to average
        return average
    }

    private fun importImage(uri: Uri) {
        // The screen may be turned while it is read: what comes after goes through the session.
        val session = session
        val gen = ++session.importGen
        val app = applicationContext
        // Each picture is a file of its own, so undo can go back to the one before.
        val file = File(cacheDir, "bg_edit_${widgetId}_${System.currentTimeMillis()}.jpg")
        val behind = style.color1 or 0xFF000000.toInt()
        thread {
            // A failed write (disk full) is not a crash.
            val ok = runCatching {
                val bmp = opaque(ImageLoader.decodeScaled(app, uri, 1600) ?: return@runCatching false, behind)
                FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.also { bmp.recycle() }
            }.getOrDefault(false)
            if (!ok) file.delete()
            Handler(Looper.getMainLooper()).post {
                if (gen != session.importGen) file.delete() else session.onPicture?.invoke(file.takeIf { ok })
            }
        }
    }

    /** [bmp] on [behind] where it is clear: a JPEG would make those parts black. */
    private fun opaque(bmp: Bitmap, behind: Int): Bitmap {
        if (!bmp.hasAlpha()) return bmp
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(behind)
            drawBitmap(bmp, 0f, 0f, null)
        }
        bmp.recycle()
        return out
    }

    /** The picture picked is ready in [file]; null when it couldn't be read, and the widget stays as it was. */
    private fun pictureRead(file: File?) {
        if (isFinishing) {
            file?.delete()
            return
        }
        if (file == null) {
            toast(t("تعذّر فتح الصورة"))
            return
        }
        edit {
            ownColours()
            picture = file
            EditorRules.setBackground(style, WidgetStyle.BG_IMAGE)
            EditorRules.keepReadable(style, wallColour, photoColour())
        }
    }

    // ---- leaving and saving ----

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
                clearPictures()
                finish()
            }
            .setNeutralButton(t("متابعة التعديل"), null)
            .show()
    }

    private fun askRestore() {
        MaterialAlertDialogBuilder(this)
            .setTitle(t("استعادة الإعدادات الافتراضية؟"))
            .setMessage(t("ترجع الألوان والخط والأحجام والشكل لأصلها (وتتبع الوضع الفاتح والداكن)، ويبقى تصميم الويدجت ومحتواه. ما يتغيّر شيء حتى تضغط «حفظ»."))
            .setPositiveButton(t("استعادة")) { _, _ ->
                edit {
                    style = EditorRules.restored(style, WidgetStyle.default(this))
                    session.own = null
                    picture = null
                }
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun save() {
        val finalImage = WidgetStyle.imageFile(this, widgetId)
        picture?.takeIf { it.exists() && style.bgType == WidgetStyle.BG_IMAGE }?.let { new ->
            // Copied beside the saved picture, then moved over it whole: should the copy fail
            // (storage full), the old picture stays and the editor stays open to try again.
            val part = File(finalImage.parentFile, finalImage.name + ".part")
            val placed = runCatching { new.copyTo(part, overwrite = true); part.renameTo(finalImage) }.getOrDefault(false)
            if (!placed) {
                part.delete()
                toast(t("تعذّر حفظ الملف"))
                return
            }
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
        clearPictures()

        PrayerWidgetProvider.updateOne(this, widgetId)
        UpdateScheduler.scheduleNext(this)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        toast(t("تم حفظ الويدجت"))
        finish()
    }

    // ---- the screen's views ----

    private fun build(): View {
        val wide = beside
        val root = FrameLayout(this).apply { id = R.id.content; layoutDirection = L.direction }
        wall = View(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        root.addView(wall, FrameLayout.LayoutParams(MATCH, MATCH))
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = L.direction }
        root.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
        val header = header()
        page.addView(header)
        val stage = stage()
        val panel = panel(wide)
        if (wide) page.addView(LinearLayout(this).apply {
            layoutDirection = L.direction
            clipChildren = false
            addView(stage, LinearLayout.LayoutParams(0, MATCH, 1f))
            addView(panel, LinearLayout.LayoutParams(dp((resources.configuration.screenWidthDp / 2).coerceAtMost(PANEL_DP)), MATCH))
        }, LinearLayout.LayoutParams(MATCH, 0, 1f))
        else {
            page.addView(stage, LinearLayout.LayoutParams(MATCH, 0, 1f))
            page.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            header.setPadding(header.paddingLeft, bars.top, header.paddingRight, header.paddingBottom)
            panel.setPadding(0, 0, 0, bars.bottom)
            page.setPadding(bars.left, 0, bars.right, 0)
            insets
        }
        showWall()
        return root
    }

    private fun iconButton(icon: Int, name: String, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        imageTintList = tint(this@WidgetConfigActivity, R.color.on_surface)
        contentDescription = name
        TooltipCompat.setTooltipText(this, name)
        setBackgroundResource(R.drawable.row_ripple)
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            onClick()
        }
    }

    private fun header(): LinearLayout = headerCard(this).apply {
        addView(LinearLayout(context).apply {
            layoutDirection = L.direction
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(4), dp(4), dp(8), dp(4))
            addView(iconButton(R.drawable.ic_arrow_back, t("رجوع")) { requestClose() }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(androidx.appcompat.widget.AppCompatTextView(context).apply {
                    setText(R.string.ui_005)
                    setTextAppearance(R.style.Text_TitleLarge)
                    maxLines = 1
                    // A long name (or a narrow phone) gets smaller letters, not a cut title.
                    val most = textSize.toInt()
                    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, most / 2, most, 1, android.util.TypedValue.COMPLEX_UNIT_PX)
                    ViewCompat.setAccessibilityHeading(this, true)
                }, LinearLayout.LayoutParams(MATCH, dp(30)))
                subtitle = TextView(context).apply {
                    setTextAppearance(R.style.Text_BodySmall)
                    setTextColor(getColor(R.color.on_surface_variant))
                    maxLines = 2
                }
                addView(subtitle)
            }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(4) })
            addView(iconButton(R.drawable.ic_restore, t("استعادة الإعدادات الافتراضية؟").trimEnd('؟', '?')) { askRestore() }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(MaterialButton(context).apply {
                text = t("حفظ")
                minWidth = dp(72)
                minimumWidth = dp(72)
                minHeight = dp(48)
                setOnClickListener { save() }
            }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(4) })
        })
        // A short screen keeps its height for the widget.
        if (resources.configuration.screenHeightDp >= 600) {
            addView(zelligeStrip(context))
            endCardAtFrieze(this)
        }
        (layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = 0
    }

    private fun stage(): FrameLayout {
        stage = FrameLayout(this).apply { layoutDirection = L.direction }
        val foot = dp(60)
        previewArea = FrameLayout(this).apply {
            layoutDirection = L.direction
            contentDescription = t("معاينة الويدجت")
            addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                if (r - l != or - ol || b - t != ob - ot) {
                    fitPreview()
                    previewView?.let { placeDayHandles(it) }
                }
            }
        }
        taps = PreviewTapLayer(this).apply { onPart = ::openPart }
        handles = DayWidthHandles(this).apply { box = null }
        for (v in listOf(previewArea, taps, handles)) stage.addView(v, FrameLayout.LayoutParams(MATCH, MATCH).apply { bottomMargin = foot })

        fun tile() = Shapes.cut(this, Shapes.MEDIUM, getColor(R.color.surface), getColor(R.color.outline), 1f)
        undoButton = iconButton(R.drawable.ic_undo, t("تراجع")) { step(past, future) }
        redoButton = iconButton(R.drawable.ic_redo, t("إعادة التعديل")) { step(future, past) }
        wallButton = iconButton(R.drawable.ic_phone, "") { walls = (walls + 1) % 3; showWall() }.apply { background = tile() }
        sizeButton = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            backgroundTintList = tint(this@WidgetConfigActivity, R.color.surface)
            setTextColor(getColor(R.color.on_surface))
            setIconResource(R.drawable.ic_fullscreen)
            iconTint = tint(this@WidgetConfigActivity, R.color.on_surface_variant)
            maxLines = 1
            insetTop = 0
            insetBottom = 0
            setOnClickListener { if (open == SIZE && part == null) closeSize() else { back = open.takeIf { it != SIZE } ?: back; openTool(SIZE) } }
        }
        stage.addView(LinearLayout(this).apply {
            layoutDirection = L.direction
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), dp(8))
            addView(LinearLayout(context).apply {
                layoutDirection = L.direction
                background = tile()
                addView(undoButton, LinearLayout.LayoutParams(dp(48), dp(48)))
                addView(redoButton, LinearLayout.LayoutParams(dp(48), dp(48)))
            })
            addView(FrameLayout(context).apply {
                addView(sizeButton, FrameLayout.LayoutParams(WRAP, dp(48), Gravity.CENTER))
                addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) v.post { nameSize() } }
            }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
            addView(wallButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        }, FrameLayout.LayoutParams(MATCH, foot, Gravity.BOTTOM))
        return stage
    }

    /** The tool that was open before the sizes. */
    private var back = "design"
    private fun closeSize() = openTool(back)

    private fun panel(wide: Boolean): LinearLayout {
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            background = EditorPanelDrawable(context)
            // What is under the panel is not touched through it.
            isClickable = true
        }
        if (!wide) panel.addView(FrameLayout(this).apply {
            contentDescription = t("طيّ اللوحة أو فتحها")
            addView(View(context).apply {
                background = Shapes.cut(context, Shapes.SMALL, getColor(R.color.outline))
            }, FrameLayout.LayoutParams(dp(40), dp(4), Gravity.CENTER))
            gripTouch(this)
        }, LinearLayout.LayoutParams(MATCH, dp(24)))
        else panel.addView(View(this), LinearLayout.LayoutParams(MATCH, dp(10)))

        partTitle = TextView(this).apply {
            setTextAppearance(R.style.Text_TitleMedium)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        partBar = LinearLayout(this).apply {
            layoutDirection = L.direction
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(16), 0, dp(8), 0)
            addView(partTitle, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                text = t("تم")
                setOnClickListener { if (part != null) closePart() else closeSize() }
            }, LinearLayout.LayoutParams(WRAP, dp(48)))
        }
        // One height whatever is in it: the widget above never jumps from tool to tool.
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = L.direction }
        body.addView(partBar)
        tabs = TabLayout(this).apply {
            layoutDirection = L.direction
            setBackgroundColor(Color.TRANSPARENT)
            tabMode = TabLayout.MODE_AUTO
            tabGravity = TabLayout.GRAVITY_CENTER
            setTabTextColors(getColor(R.color.on_surface_variant), getColor(R.color.on_zellige_container))
            setSelectedTabIndicatorColor(getColor(R.color.zellige))
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    if (kit.syncing) return
                    pageOf[part?.key ?: open] = tab.position
                    showPanel()
                }
                override fun onTabUnselected(tab: TabLayout.Tab) = Unit
                override fun onTabReselected(tab: TabLayout.Tab) = Unit
            })
        }
        body.addView(tabs, LinearLayout.LayoutParams(MATCH, dp(48)))
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = L.direction }
        scroll = ScrollView(this).apply { layoutDirection = L.direction; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(12)) }
        page = FrameLayout(this).apply { layoutDirection = L.direction }
        // A share of the screen: the rest is the widget's.
        panelHeight = dp((resources.configuration.screenHeightDp * 0.38f).toInt().coerceIn(190, 420))
        body.addView(page, LinearLayout.LayoutParams(MATCH, 0, 1f))
        panel.addView(body, if (wide) LinearLayout.LayoutParams(MATCH, 0, 1f) else LinearLayout.LayoutParams(MATCH, panelHeight))
        panel.addView(View(this).apply { setBackgroundColor(getColor(R.color.outline)) }, LinearLayout.LayoutParams(MATCH, dp(1)))
        dock = EditorDock(this).apply {
            setPadding(dp(8), dp(4), dp(8), dp(4))
            onPick = ::openTool
        }
        panel.addView(dock, LinearLayout.LayoutParams(MATCH, WRAP))
        return panel
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private class SizePreset(val cells: String, val w: Int, val h: Int)

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        /** From this width (or under this height, on its side) the stage stands beside the panel. */
        private const val SPLIT_DP = 800
        private const val SHORT_DP = 480
        private const val PANEL_DP = 520

        private const val MAX_STEPS = 60

        private const val STATE_DRAFT = "draft"
        private const val STATE_PICTURE = "picture"
        private const val STATE_TOOL = "tool"
        private const val STATE_SIZE = "size"
        private const val SIZE = "size"
        private const val DARK_WALL = 0xFF1B2233.toInt()

        /** The same home-screen sizes as the gallery and «إضافة» ([WidgetPin.groups]), at the room each has on this phone. */
        private val SIZES: List<SizePreset> by lazy {
            WidgetPin.groups().values.flatten().map { SizePreset(it.cells, it.wDp, it.hDp) }
        }
    }
}
