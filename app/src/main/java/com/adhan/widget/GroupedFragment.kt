package com.adhan.widget

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * A screen made of grouped rounded cards with rows, like modern Android settings.
 * Subclasses rebuild their groups in [refresh].
 */
abstract class GroupedFragment : Fragment(R.layout.fragment_settings), Refreshable, WidePage {
    override val pageDp get() = 1040

    /** The title row and frieze stay on top while the page scrolls (see [pinHeader]). */
    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        pinHeader(super.onCreateView(inflater, container, savedInstanceState) as android.widget.ScrollView, 2)

    protected lateinit var groups: LinearLayout
    private var firstGroupIndex = 0
    private val expandedGroups = mutableSetOf<String>()
    private val initializedGroups = mutableSetOf<String>()

    /** Denser cards and rows for long operational screens such as alerts. */
    protected open val dense: Boolean get() = false

    /**
     * Row titles and summaries kept on one line: a text a little too long is drawn slightly
     * smaller to fit (down to [MIN_FIT] of its size); one that still would not fit keeps its size
     * and wraps, so nothing is ever cut off.
     */
    protected open val oneLineRows: Boolean get() = dense

    /**
     * What a row has under its title (what is chosen now) shows there as a small line. Only the
     * rows in [infoTitles] — whose text warns of a consequence — put it behind a (!) after the
     * title instead (the user, 2026-12-02). Screens whose rows are results rather than options
     * (the alerts check, the changelog) never use the (!).
     */
    protected open val summariesInInfo: Boolean get() = true

    /** Rows whose summary is an explanation worth a (!) rather than a line under the title. */
    protected open val infoTitles: Set<String> get() = emptySet()

    /** Rows shown with their title alone: no (!) and nothing under it. */
    protected open val bareTitles: Set<String> get() = emptySet()

    /**
     * Summaries that only say what the title already says: never shown, but kept on the row so the
     * settings search still finds their words.
     */
    protected open val quietSummaries: Set<String> get() = emptySet()

    protected val main get() = requireActivity() as MainActivity

    abstract val screenTitle: String

    /** Read here, not with the view: a screen left under another one is saved again without ever having one. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            expandedGroups += it.getStringArrayList(KEY_EXPANDED).orEmpty()
            initializedGroups += it.getStringArrayList(KEY_INITIALIZED).orEmpty()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(KEY_EXPANDED, ArrayList(expandedGroups))
        outState.putStringArrayList(KEY_INITIALIZED, ArrayList(initializedGroups))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextView>(R.id.screenTitle).let {
            it.text = screenTitle
            backOnTitle(it)
        }
        if (this is AlertsFragment) {
            view.findViewById<View>(R.id.btnAppSettings).apply {
                visibility = View.VISIBLE
                setOnClickListener { main.openSettings() }
            }
        }
        // «المساعد» beside the cog: on the alerts tab and in the settings themselves.
        if (this is AlertsFragment || this is SettingsFragment) {
            view.findViewById<View>(R.id.btnAssistant).apply {
                visibility = View.VISIBLE
                setOnClickListener { AskAssistant.show(main) }
            }
        }
        groups = view.findViewById(R.id.groups)
        firstGroupIndex = groups.childCount
    }

    override fun onResume() {
        super.onResume()
        refresh()  // permissions may have changed in system settings
    }

    /** Removes the old groups; call first in [refresh]. */
    protected fun clearGroups() {
        groups.removeViews(firstGroupIndex, groups.childCount - firstGroupIndex)
    }

    /** Keeps a screen-specific control above the cards when [refresh] rebuilds them. */
    protected fun keepHeaderControls() {
        firstGroupIndex = groups.childCount
    }

    /** [into]: the page itself, or a part of it kept above the groups. */
    protected fun group(title: String, into: LinearLayout = groups, rows: LinearLayout.() -> Unit) {
        val ctx = requireContext()
        into.addView(TextView(ctx).apply {
            text = title
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ContextCompat.getColor(ctx, R.color.primary))
            letterSpacing = 0.02f
            setPadding(dp(8), dp(if (dense) 18 else 24), dp(8), dp(if (dense) 6 else 8))
        })
        val card = MaterialCardView(ctx, null, com.google.android.material.R.attr.materialCardViewFilledStyle).apply {
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface))
            cutCorners(dp(12).toFloat())
            cardElevation = 0f
            strokeColor = ContextCompat.getColor(ctx, R.color.outline)
            strokeWidth = dp(1)
        }
        val inner = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        inner.rows()
        card.addView(inner)
        into.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(4) })
    }

    protected fun LinearLayout.row(
        icon: Int,
        title: String,
        summary: String?,
        chevron: Boolean = true,
        onClick: () -> Unit,
    ): View {
        if (childCount > 0) addDivider()
        val row = layoutInflater.inflate(R.layout.item_setting_row, this, false)
        row.findViewById<ImageView>(R.id.icon).setImageResource(icon)
        if (narrowColumns) tighten(row)
        row.findViewById<TextView>(R.id.title).text = title
        val bare = title in bareTitles || summary in quietSummaries
        val hidden = summariesInInfo && !summary.isNullOrEmpty() && title in infoTitles
        row.findViewById<TextView>(R.id.summary).apply {
            text = summary
            visibility = if (summary.isNullOrEmpty() || hidden || bare) View.GONE else View.VISIBLE
        }
        if (hidden && !bare) {
            row.findViewById<ImageView>(R.id.info).apply {
                visibility = View.VISIBLE
                contentDescription = "$title · ${t("معلومات")}"
                setOnClickListener { showInfo(title, summary!!) }
                growTouch(row as ViewGroup, this)
            }
            // A screen reader still says it with the row.
            row.contentDescription = "$title، $summary"
        }
        if (oneLineRows) {
            fitOneLine(row.findViewById(R.id.title))
            if (!hidden) fitOneLine(row.findViewById(R.id.summary))
        }
        row.findViewById<View>(R.id.chevron).visibility = if (chevron) View.VISIBLE else View.GONE
        row.setOnClickListener { onClick() }
        if (dense) {
            row.minimumHeight = dp(62)
            row.setPadding(row.paddingLeft, dp(9), row.paddingRight, dp(9))
        }
        addView(row)
        return row
    }

    /**
     * A row inside a group that folds its own rows open below it (starting folded, or open), and
     * keeps the user's choice while the screen refreshes: part of the same card, not a card apart.
     */
    protected fun LinearLayout.expandableRow(
        key: String,
        icon: Int,
        title: String,
        summary: String,
        initiallyExpanded: Boolean = false,
        rows: LinearLayout.() -> Unit,
    ) {
        if (initializedGroups.add(key) && initiallyExpanded) expandedGroups += key
        var expanded = key in expandedGroups
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        lateinit var chevron: View
        val header = row(icon, title, summary) {
            expanded = !expanded
            if (expanded) expandedGroups += key else expandedGroups -= key
            content.visibility = if (expanded) View.VISIBLE else View.GONE
            chevron.animate().rotation(if (expanded) 90f else 0f).setDuration(160).start()
        }
        chevron = header.findViewById(R.id.chevron)
        chevron.rotation = if (expanded) 90f else 0f
        addDivider()
        content.rows()
        addView(content)
    }

    protected fun LinearLayout.switchRow(
        icon: Int,
        title: String,
        checked: Boolean,
        summary: String? = null,
        enabled: Boolean = true,
        /** Shorter row, for lists of several similar items. */
        compact: Boolean = false,
        onChange: (Boolean) -> Unit,
    ) {
        val row = row(icon, title, summary, chevron = false) {}
        if (compact) compactRow(row)
        val toggle = row.findViewById<MaterialSwitch>(R.id.toggle)
        toggle.visibility = View.VISIBLE
        toggle.isChecked = checked
        spokenAsSwitch(row, toggle)
        row.isEnabled = enabled
        row.alpha = if (enabled) 1f else 0.45f
        row.setOnClickListener {
            if (!enabled) return@setOnClickListener
            toggle.isChecked = !toggle.isChecked
            onChange(toggle.isChecked)
        }
    }

    /**
     * The row and its switch toggle the alert. A separate button opens its timing options.
     */
    protected fun LinearLayout.switchActionRow(
        icon: Int,
        title: String,
        checked: Boolean,
        summary: String?,
        enabled: Boolean = true,
        /** Shorter row, for lists of several similar items. */
        compact: Boolean = false,
        onToggle: (Boolean) -> Unit,
        onClick: () -> Unit,
    ) {
        val row = row(icon, title, summary, chevron = false) {}
        if (compact) compactRow(row)
        val toggle = row.findViewById<MaterialSwitch>(R.id.toggle)
        toggle.visibility = View.VISIBLE
        toggle.isChecked = checked
        toggle.isEnabled = enabled
        toggle.isClickable = enabled
        toggle.isFocusable = enabled
        toggle.contentDescription = title
        spokenAsSwitch(row, toggle)
        toggle.setOnCheckedChangeListener { _, v -> onToggle(v) }
        row.isEnabled = enabled
        row.setOnClickListener { if (enabled) toggle.isChecked = !toggle.isChecked }
        row.findViewById<ImageView>(R.id.chevron).apply {
            visibility = View.VISIBLE
            layoutParams = layoutParams.apply { width = dp(48); height = dp(48) }
            setPadding(dp(13), dp(13), dp(13), dp(13))
            setImageResource(R.drawable.ic_nav_settings)
            setBackgroundResource(R.drawable.row_ripple)
            contentDescription = "$title · ${t("الإعدادات")}"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            isFocusable = enabled
            isEnabled = enabled
            setOnClickListener { if (enabled) onClick() }
        }
        row.alpha = if (enabled) 1f else 0.45f
    }

    /** Two columns on an open fold: each is narrower than a phone's page. */
    private val narrowColumns: Boolean get() {
        val ctx = requireContext()
        return WideScreen.isWide(ctx) && WideScreen.columnDp(ctx, pageDp) < 320
    }

    /** Less room round the icon, so the title keeps its line in a narrow column. */
    private fun tighten(row: View) {
        row.setPaddingRelative(dp(12), row.paddingTop, dp(12), row.paddingBottom)
        ((row.findViewById<View>(R.id.icon).parent as View).layoutParams as ViewGroup.MarginLayoutParams).marginEnd = dp(12)
    }

    /** A screen reader says the row as one switch: its title, what is under it, and on or off. */
    private fun spokenAsSwitch(row: View, toggle: MaterialSwitch) {
        toggle.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        androidx.core.view.ViewCompat.setAccessibilityDelegate(row, object : androidx.core.view.AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: androidx.core.view.accessibility.AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Switch::class.java.name
                info.isCheckable = true
                info.isChecked = toggle.isChecked
            }
        })
    }

    private fun compactRow(row: View) {
        row.minimumHeight = dp(52)
        row.setPadding(row.paddingLeft, dp(8), row.paddingRight, dp(8))
    }

    /** A slider row; [onChange] is called when the user lets go. */
    protected fun LinearLayout.sliderRow(
        icon: Int,
        title: String,
        value: Int,
        range: IntRange,
        label: (Int) -> String,
        onChange: (Int) -> Unit,
    ) {
        if (childCount > 0) addDivider()
        val row = layoutInflater.inflate(R.layout.item_slider_row, this, false)
        row.findViewById<ImageView>(R.id.icon).setImageResource(icon)
        row.findViewById<TextView>(R.id.title).text = title
        val valueText = row.findViewById<TextView>(R.id.value)
        val slider = row.findViewById<com.google.android.material.slider.Slider>(R.id.slider)
        slider.valueFrom = range.first.toFloat()
        slider.valueTo = range.last.toFloat()
        slider.value = value.coerceIn(range).toFloat()
        valueText.text = label(value)
        var touching = false
        slider.addOnChangeListener { _, v, fromUser ->
            valueText.text = label(v.toInt())
            // A screen reader or a keyboard moves it without a touch, so there is no letting go.
            if (fromUser && !touching) onChange(v.toInt())
        }
        slider.addOnSliderTouchListener(object : com.google.android.material.slider.Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(s: com.google.android.material.slider.Slider) { touching = true }
            override fun onStopTrackingTouch(s: com.google.android.material.slider.Slider) {
                touching = false
                onChange(s.value.toInt())
            }
        })
        addView(row)
    }

    /** Commands found for what the user wrote ([CommandSearch]): one runs, several values of one setting are chosen from. */
    protected fun LinearLayout.commandRows(hits: List<CommandSearch.Hit>) = hits.forEach { hit ->
        val first = hit.options.first()
        val (title, value) = Commands.titled(context, first)
        row(CommandSearch.icon(first), title, value.takeIf { hit.options.size == 1 }) {
            if (hit.options.size == 1) runCommand(first)
            else MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setItems(hit.options.map { Commands.titled(requireContext(), it).second }.toTypedArray()) { _, i ->
                    if (isAdded) runCommand(hit.options[i])
                }
                .setNegativeButton(t("إلغاء"), null)
                .show()
        }
    }

    private fun runCommand(a: Commands.Action) {
        hideKeyboard()
        CommandRunner.handle(main, CommandSearch.fragment(a), t("تطبيق الأمر؟"))
    }

    protected fun hideKeyboard() {
        val field = view?.findFocus() ?: return
        context?.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
        field.clearFocus()
    }

    protected fun LinearLayout.addDivider() {
        addView(
            View(context).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.outline))
                alpha = 0.55f
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1)).apply {
                marginStart = dp(72)
                marginEnd = dp(20)
            },
        )
    }

    protected fun footer(text: String) {
        groups.addView(TextView(requireContext()).apply {
            this.text = text
            gravity = android.view.Gravity.CENTER
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ContextCompat.getColor(context, R.color.on_surface_variant))
            setPadding(dp(8), dp(24), dp(8), dp(12))
            ColumnsLayout.span(this)
        })
    }

    /** [always] also reports picking the current item (e.g. to choose a different file). */
    protected fun choose(
        title: String,
        items: List<String>,
        selected: Int,
        always: Boolean = false,
        onPick: (Int) -> Unit,
    ) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), selected) { d, which ->
                d.dismiss()
                // A dialog can outlive its screen (e.g. after switching tabs): then it does nothing.
                if (isAdded && (always || which != selected)) onPick(which)
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    protected fun open(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure { main.toast(t("تعذّر فتح الإعدادات")) }
    }

    /**
     * The phone's list of battery-optimised apps, where the user turns it off for this one (asking
     * directly needs a permission Google Play keeps for few apps). Phones without it: the app's page.
     */
    protected fun openBatterySettings() {
        main.toast(t("اختر «مِئذنة» واجعلها «غير محسّنة» أو «غير مقيّدة»"))
        runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.onFailure {
            open(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:${requireContext().packageName}")))
        }
    }

    protected fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** See [oneLineRows]: measured once the row has its width (it is the same in both directions). */
    /** A row's explanation, from its (!). */
    protected fun showInfo(title: String, text: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(t("فهمت"), null)
            .show()
    }

    private fun fitOneLine(tv: TextView) {
        // The column the text sits in (the title shares its line with the (!)).
        val column = (if (tv.id == R.id.title) tv.parent?.parent else tv.parent) as? View ?: return
        val info = (tv.parent as? View)?.findViewById<View>(R.id.info)?.takeIf { tv.id == R.id.title }
        var base = tv.textSize
        var shown = base
        val lines = tv.maxLines
        // Fitted again when the column's width changes (the side rail hidden or back).
        var fitted = 0
        column.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            val width = (r - l) - column.paddingLeft - column.paddingRight - tv.paddingLeft - tv.paddingRight -
                (if (info?.visibility == View.VISIBLE) dp(34) else 0)
            if (width <= 0 || width == fitted || tv.text.isNullOrEmpty()) return@addOnLayoutChangeListener
            val again = fitted != 0
            fitted = width
            base *= tv.textSize / shown  // enlarged since for the font in use ([AppFonts.enlargeTexts])
            shown = tv.textSize
            val needed = android.text.TextPaint(tv.paint).apply { textSize = base }.measureText(tv.text.toString())
            val fits = needed * MIN_FIT <= width
            if (!fits && !again) return@addOnLayoutChangeListener
            val size = if (fits && needed > width) kotlin.math.floor(base * width / needed * 0.98f) else base
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size)
            shown = tv.textSize
            tv.maxLines = if (fits) 1 else lines
            tv.post { tv.requestLayout() }
        }
    }

    private companion object {
        /** The smallest a row's text is drawn to keep it on one line. */
        const val MIN_FIT = 0.8f
        const val KEY_EXPANDED = "expanded_groups"
        const val KEY_INITIALIZED = "initialized_groups"
    }
}
