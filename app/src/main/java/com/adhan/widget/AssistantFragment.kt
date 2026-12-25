package com.adhan.widget

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.concurrent.thread

/**
 * «المساعد»: asked in the user's own words how something is done, it answers from [HelpSearch] with
 * the steps, what is set now, and a button that lights the real control up; told to do something, it
 * offers the command ([CommandSearch]). Everything is on the phone. Only its last row, when the user
 * chooses it, hands the request to an assistant outside ([AskAssistant.send]).
 */
class AssistantFragment : GroupedFragment() {
    override val screenTitle get() = t("المساعد")
    override val summariesInInfo get() = false

    private var query = ""
    /** A question picked from a list: its own answer, whatever its words resemble. */
    private var picked: String? = null
    private var input: TextInputEditText? = null
    private var help: HelpSearch.Index? = null
    private var orders: CommandSearch.Index? = null
    private val search = Runnable { if (view != null) refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            query = it.getString("query").orEmpty()
            picked = it.getString("picked")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", query)
        outState.putString("picked", picked)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        val field = TextInputEditText(ctx.outlinedField()).apply {
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            // The page keeps the question itself ([query]).
            isSaveEnabled = false
            setText(query)
            doAfterTextChanged {
                val typed = it?.toString().orEmpty().trim()
                if (typed == query) return@doAfterTextChanged
                query = typed
                picked = null
                removeCallbacks(search)
                postDelayed(search, TYPING_MS)
            }
            setOnEditorActionListener { _, _, _ ->
                hideKeyboard()
                true
            }
        }
        input = field
        groups.addView(TextInputLayout(ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = t("اسأل عن التطبيق أو اكتب أمرًا")
            setStartIconDrawable(R.drawable.ic_search)
            endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
            addView(field)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        ColumnsLayout.span(groups.getChildAt(groups.childCount - 1))
        keepHeaderControls()
        // Read off the main thread: the page opens at once and fills when they are ready.
        val app = ctx.applicationContext
        thread {
            val h = HelpSearch.index(app)
            val c = CommandSearch.index(app)
            view.post {
                help = h
                orders = c
                if (isAdded && this.view != null) refresh()
            }
        }
    }

    override fun onDestroyView() {
        input?.removeCallbacks(search)
        input = null
        super.onDestroyView()
    }

    override fun refresh() {
        val help = help ?: return
        val orders = orders ?: return
        if (view == null) return
        clearGroups()
        val chosen = picked?.let { help[it] }
        when {
            chosen != null -> {
                answer(chosen)
                orders(chosen.command?.let { CommandSearch.find(orders, it, 1) }.orEmpty())
                near(chosen.more.mapNotNull { help[it] })
            }
            query.isEmpty() -> questions(t("أسئلة شائعة"), COMMON.mapNotNull { help[it] })
            // Nothing else beside it: no answers, no commands, no assistant outside to ask instead.
            help.religious(query) -> return note(t("هذا سؤال شرعي لا يجيب عنه المساعد. اسأل عنه أهل العلم."))
            else -> found(help, orders)
        }
        outside()
        // Said on every page, for a question of religion worded in a way it didn't recognise.
        footer(t("المساعد يشرح التطبيق فقط، ولا يجيب عن الأسئلة الشرعية."))
    }

    private fun found(help: HelpSearch.Index, all: CommandSearch.Index) {
        val asks = HelpSearch.asks(query)
        val found = help.search(query)
        val best = found.topics.firstOrNull()?.takeIf { found.sure }
        val told = CommandSearch.find(all, if (asks) HelpSearch.bare(query) else query, 3)
        // Told to do it: the command comes first. Asked how: the answer does.
        if (!asks) orders(told)
        if (best != null) answer(best) else if (found.topics.isNotEmpty()) questions(t("هل تقصد"), found.topics)
        if (asks) orders(told.ifEmpty { best?.command?.let { CommandSearch.find(all, it, 1) }.orEmpty() })
        if (best != null) near((found.topics.drop(1) + best.more.mapNotNull { help[it] }).distinct().take(3))
        if (found.topics.isEmpty() && told.isEmpty()) {
            note(t("لا جواب لهذا السؤال. جرّب كلمات أخرى."))
            questions(t("أسئلة شائعة"), COMMON.mapNotNull { help[it] })
        }
    }

    private fun orders(hits: List<CommandSearch.Hit>) {
        if (hits.isNotEmpty()) group(t("أوامر")) { commandRows(hits) }
    }

    private fun near(topics: List<HelpSearch.Topic>) = questions(t("أسئلة قريبة"), topics)

    private fun questions(title: String, topics: List<HelpSearch.Topic>) {
        if (topics.isEmpty()) return
        group(title) {
            topics.forEach { topic ->
                row(icon(topic), topic.question, null) {
                    hideKeyboard()
                    query = topic.question
                    picked = topic.id
                    input?.setText(topic.question)
                    refresh()
                    (view as? ViewGroup)?.findFirst(android.widget.ScrollView::class.java)?.scrollTo(0, 0)
                }
            }
        }
    }

    private fun icon(topic: HelpSearch.Topic): Int =
        topic.open?.let { CommandSearch.icon(Commands.Action.Open(it, null)) } ?: R.drawable.ic_help

    /** The steps, over what is set now, and the button that shows where. */
    private fun answer(topic: HelpSearch.Topic) = group(topic.question) {
        val ctx = context
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        fun line(text: String, style: Int, color: Int) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(style)
            setTextColor(ContextCompat.getColor(ctx, color))
        }
        now(topic)?.let {
            box.addView(line(t("الآن: {0}", it), R.style.Text_BodyMedium, R.color.on_surface_variant).apply { setPadding(0, 0, 0, dp(12)) })
        }
        // Its last step and its place are a switch the settings show only from Android 12.
        val noSwitch = topic.id == "widget_cut" && !WidgetRenderer.supportsExactWidgetSizes(false, android.os.Build.VERSION.SDK_INT)
        val steps = topic.steps.dropLast(if (noSwitch) 1 else 0).map { HelpSearch.text(ctx, it) }.toMutableList()
        // The adhan's options show only while it is on.
        if (topic.fold == ADHAN_OPTIONS && !adhanOn()) steps.add(0, t("شغّل «{0}» أولًا.", t("تنبيه الأذان")))
        steps.forEachIndexed { i, step ->
            box.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                if (i > 0) setPadding(0, dp(10), 0, 0)
                // One step needs no number.
                if (steps.size > 1) addView(line(L.digits("${i + 1}"), R.style.Text_LabelLarge, R.color.primary).apply { minWidth = dp(24) })
                addView(line(step, R.style.Text_BodyLarge, R.color.on_surface), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
        }
        if (topic.open != null && !noSwitch) box.addView(MaterialButton(ctx).apply {
            text = t("أرني المكان")
            setOnClickListener {
                hideKeyboard()
                AssistantGuide.show(main, topic, steps)
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        addView(box)
    }

    /** What the user has now of what the answer is about; null when it says nothing. */
    private fun now(topic: HelpSearch.Topic): String? {
        val ctx = requireContext()
        fun on(v: Boolean) = if (v) t("مشغّل") else t("موقوف")
        fun method(): String {
            val loc = AppPrefs.location(ctx)
            return CalcPrefs.chosen(ctx)?.label ?: t("تلقائي ({0})", CalcMethod.forZone(loc.zoneId.id).label)
        }
        return when (topic.now) {
            "adjust" -> if (TimeAdjust.any(ctx)) t("معدّلة يدويًا لتوافق مسجدك") else t("بدون تعديل")
            "place" -> "${AppPrefs.location(ctx).name} · ${method()}"
            "method" -> method()
            "city" -> AppPrefs.location(ctx).name
            "adhan" -> on(adhanOn())
            "problems" -> AlertsCheckFragment.problems(ctx).let { if (it == 0) t("لا مشكلة في الفحص") else t("المشاكل في الفحص: {0}", it) }
            "sound" -> AlertPrefs.soundLabel(ctx, AlertPrefs.MAIN)
            "volume" -> L.digits("${AlertPrefs.volume(ctx)}٪")
            "silent" -> if (AlertPrefs.respectSilent(ctx)) t("إشعار بدون صوت والجوال صامت") else t("يؤذّن والجوال صامت")
            "reminders" -> on(AlertPrefs.remindersEnabled(ctx))
            "iqama" -> on(AlertPrefs.iqamaAlert(ctx) && adhanOn())
            "mute" -> on(Silencer.enabled(ctx))
            "theme" -> when (AppPrefs.theme(ctx)) {
                AppPrefs.THEME_LIGHT -> t("فاتح")
                AppPrefs.THEME_DARK -> t("داكن")
                else -> t("تلقائي (حسب الجوال)")
            }
            "font" -> AppFonts.label(AppFonts.key(ctx))
            "battery" -> if (UpdateScheduler.batteryRestricted(ctx)) t("توفير البطارية يقيّد التطبيق") else t("توفير البطارية لا يقيّد التطبيق")
            else -> null
        }
    }

    private fun note(text: String) {
        groups.addView(TextView(requireContext()).apply {
            this.text = text
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ContextCompat.getColor(context, R.color.on_surface_variant))
            setPadding(dp(8), dp(20), dp(8), dp(4))
            ColumnsLayout.span(this)
        })
    }

    private fun outside() = group(t("لم تجد جوابك؟")) {
        row(R.drawable.ic_share, t("اطلب من مساعدك"), null) {
            hideKeyboard()
            AskAssistant.send(main, if (picked == null) query else "")
        }
    }

    /** The adhan really sounds: on, and the phone lets it notify, as the alerts page counts it. */
    private fun adhanOn(): Boolean = requireContext().let { AlertPrefs.enabled(it) && Notifier.canNotify(it) }

    private companion object {
        const val TYPING_MS = 150L
        const val ADHAN_OPTIONS = "خيارات الأذان"
        val COMMON = listOf("adjust", "adhan_fail", "sound", "iqama", "widget_add", "mute", "khatma")
    }
}

/** Opens where an answer is done and lights the control itself up ([CoachTour]), with the steps beside it. */
object AssistantGuide {
    fun show(main: MainActivity, topic: HelpSearch.Topic, steps: List<String>) {
        val place = topic.open ?: return
        var tries = 0
        fun screen(): View? = main.supportFragmentManager.findFragmentById(R.id.content)?.view
        // The whole row, from its icon to its switch, not only the title's column.
        fun row(name: String): View? = screen()?.findText(t(name))?.let { title ->
            generateSequence(title.parent as? View) { it.parent as? View }.firstOrNull { it.findViewById<View>(R.id.icon) != null }
        }?.takeIf { it.isShown }
        val text = if (steps.size == 1) steps[0] else steps.mapIndexed { i, s -> L.digits("${i + 1}. ") + s }.joinToString("\n")
        CommandRunner.run(main, Commands.Action.Open(place, null))
        CoachTour.start(main, listOf(CoachTour.Step(topic.question, text) {
            val at = topic.at
            val found = if (at?.startsWith("#") == true) control(screen(), at) else at?.let(::row)
            // Folded away: its group is opened once, and the row is there on the next look.
            if (found == null && ++tries == 1) topic.fold?.let(::row)?.performClick()
            found ?: if (tries >= 3) topic.otherwise?.let(::row) else null
        }), single = true) {}
    }

    /** The controls that have no title to be found by. */
    private fun control(screen: View?, name: String): View? {
        fun id(id: Int): View? = screen?.findViewById<View>(id)?.takeIf { it.isShown }
        return when (name) {
            "#addWidget" -> id(R.id.btnAdd)
            "#widgetList" -> (id(R.id.list) as? ViewGroup)?.getChildAt(0) ?: id(R.id.btnAdd)
            "#search" -> id(R.id.btnSearch)
            "#fontSize" -> id(R.id.lblQuickFontSize)?.parent as? View
            "#ayah" -> id(R.id.list)
            "#reading" -> id(R.id.btnReading)
            "#compass" -> id(R.id.compass)
            "#accuracy" -> id(R.id.lblAccuracy)
            "#sunnah" -> id(R.id.sunnahCard)
            else -> null
        }
    }
}
