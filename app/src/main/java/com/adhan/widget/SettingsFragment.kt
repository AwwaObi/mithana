package com.adhan.widget

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/** Settings tab. */
class SettingsFragment : GroupedFragment() {
    override val screenTitle = t("الإعدادات")
    private var searchQuery = ""
    private var noResults: TextView? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val search = TextInputEditText(requireContext()).apply {
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setText(searchQuery)
            doAfterTextChanged {
                searchQuery = it?.toString().orEmpty().trim()
                if (searchQuery.isEmpty()) refresh() else filterSettings()
            }
        }
        groups.addView(TextInputLayout(requireContext()).apply {
            hint = t("ابحث في الإعدادات")
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            setStartIconDrawable(R.drawable.ic_search)
            addView(search)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })
        noResults = TextView(requireContext()).apply {
            text = t("ما فيه إعدادات تطابق البحث")
            setTextAppearance(R.style.Text_BodyMedium)
            setPadding(dp(8), dp(20), dp(8), dp(20))
            visibility = View.GONE
        }.also { groups.addView(it) }
        keepHeaderControls()
    }

    private fun filterSettings() {
        if (view == null) return
        val query = searchQuery.lowercase()
        if (query.isEmpty()) {
            noResults?.visibility = View.GONE
            return
        }
        fun matches(view: View): Boolean {
            if (view is TextView && view.text.toString().lowercase().contains(query)) return true
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) if (matches(view.getChildAt(i))) return true
            }
            return false
        }
        var visibleGroups = 0
        for (i in 3 until groups.childCount - 1 step 2) {
            val heading = groups.getChildAt(i) as? TextView ?: continue
            val card = groups.getChildAt(i + 1) as? MaterialCardView ?: continue
            val showGroup = heading.text.toString().lowercase().contains(query)
            val inner = card.getChildAt(0) as? LinearLayout ?: continue
            var hasMatch = false
            for (j in 0 until inner.childCount) {
                val child = inner.getChildAt(j)
                val visible = showGroup || matches(child)
                child.visibility = if (visible) View.VISIBLE else View.GONE
                if (visible) hasMatch = true
                // Expandable rows have a header, divider, then nested options.
                if (visible && j >= 2 && child is LinearLayout && child.childCount > 0 &&
                    child.getChildAt(0) is LinearLayout && child.findViewById<TextView>(R.id.title) != null &&
                    inner.getChildAt(j - 1).findViewById<TextView>(R.id.title) == null) {
                    inner.getChildAt(j - 2).visibility = View.VISIBLE
                }
            }
            val visible = showGroup || hasMatch
            heading.visibility = if (visible) View.VISIBLE else View.GONE
            card.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) visibleGroups++
        }
        noResults?.visibility = if (visibleGroups == 0) View.VISIBLE else View.GONE
    }

    private val saveBackup = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val ctx = context ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(Backup.export(ctx)) }
        }.isSuccess
        (activity as? MainActivity)?.toast(if (ok) t("تم حفظ النسخة الاحتياطية") else t("تعذّر حفظ الملف"))
    }

    private val openBackup = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val ctx = context ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }.getOrNull()
        if (text == null || !Backup.import(ctx, text)) {
            (activity as? MainActivity)?.toast(t("هذا الملف ليس نسخة احتياطية من مِئذنة"))
            return@registerForActivityResult
        }
        AlertScheduler.scheduleNext(ctx)
        PrayerWidgetProvider.updateAll(ctx)
        (activity as? MainActivity)?.restartApp()
    }

    override fun refresh() {
        if (view == null) return
        val ctx = requireContext()
        clearGroups()

        // Ordered by importance: what stops the adhan, then what the times depend on, then looks.
        val exact = UpdateScheduler.canExact(ctx)
        val battery = UpdateScheduler.batteryRestricted(ctx)
        if (!exact || battery) {
            group(t("حتى تصل التنبيهات في وقتها")) {
                if (!exact) {
                    row(R.drawable.ic_timer, t("التنبيهات الدقيقة"), t("غير مسموحة — اضغط للسماح")) {
                        open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
                    }
                }
                if (battery) {
                    row(R.drawable.ic_battery, t("تحسين البطارية"), t("يعمل — اضغط لإيقافه للتطبيق")) { openBatterySettings() }
                }
                row(R.drawable.ic_list_check, t("فحص التنبيهات"), t("تأكد أن لا شيء يمنع الأذان، وشاهد آخر الأذانات")) {
                    main.push(AlertsCheckFragment())
                }
            }
        }

        group(t("الموقع والأوقات")) {
            row(R.drawable.ic_location, t("المدينة"), AppPrefs.location(ctx).name) { CityPicker.show(main) }
            val loc = AppPrefs.location(ctx)
            val chosen = CalcPrefs.chosen(ctx)
            row(
                R.drawable.ic_compass, t("طريقة الحساب"),
                chosen?.label ?: t("تلقائي ({0})", CalcMethod.forZone(loc.zoneId.id).label),
            ) {
                val methods = CalcMethod.entries
                val labels = listOf(t("تلقائي (حسب البلد): {0}", CalcMethod.forZone(loc.zoneId.id).label)) + methods.map { it.label }
                choose(t("طريقة الحساب"), labels, chosen?.let { methods.indexOf(it) + 1 } ?: 0) {
                    CalcPrefs.setChosen(ctx, if (it == 0) null else methods[it - 1])
                    AlertScheduler.scheduleNext(ctx)
                    main.onSettingsChanged()
                }
            }
            row(R.drawable.ic_my_location, t("استخدم موقعي الحالي"), t("تحديد المدينة تلقائياً من الجوال")) {
                main.useCurrentLocation()
            }
            switchRow(
                R.drawable.ic_my_location, t("تحديث الموقع تلقائيًا"), AutoLocation.on(ctx),
                t("يتحدّث موقعك كل ما تفتح التطبيق (كل 3 ساعات على الأكثر)، وينبّهك لما تتغير المنطقة الزمنية في السفر"),
            ) { on ->
                AutoLocation.setOn(ctx, on)
                if (on) {
                    AutoLocation.checked(ctx)
                    main.useCurrentLocation()
                }
            }
            // Where the month starts a day apart from Umm al-Qura (moon sighting).
            val offsets = listOf(-2, -1, 0, 1, 2)
            fun offsetLabel(v: Int) = when {
                v == 0 -> t("بدون تعديل (أم القرى)")
                v > 0 -> t("+{0} يوم", v)
                else -> t("−{0} يوم", -v)
            }
            row(R.drawable.ic_event, t("تعديل التاريخ الهجري"), offsetLabel(Hijri.offset) + " · " + Hijri.format(PrayerRepo.today(ctx), AppPrefs.location(ctx).zoneId)) {
                choose(t("تعديل التاريخ الهجري"), offsets.map(::offsetLabel), offsets.indexOf(Hijri.offset)) {
                    Hijri.setOffset(ctx, offsets[it])
                    PrayerWidgetProvider.updateAll(ctx)
                    AlertScheduler.scheduleNext(ctx)
                    main.recreate()
                }
            }
            val travel = AppPrefs.travel(ctx)
            row(
                R.drawable.ic_flight,
                t("مدينة السفر"),
                travel?.let { t("{0} · اضغط للتغيير أو الإزالة", it.name) } ?: t("اختيارية — تظهر مع مدينتك في بطاقة المدينتين"),
            ) {
                fun pick() = CityPicker.pick(
                    main,
                    title = t("مدينة السفر"),
                    selected = travel?.name,
                    includeCurrent = false,
                ) { city ->
                    if (city != null) {
                        AppPrefs.setTravel(ctx, city)
                        main.onSettingsChanged()
                    }
                }
                if (travel == null) {
                    pick()
                } else {
                    MaterialAlertDialogBuilder(ctx)
                        .setTitle(t("مدينة السفر: {0}", travel.name))
                        .setPositiveButton(t("تغيير")) { _, _ -> if (isAdded) pick() }
                        .setNeutralButton(t("إزالة")) { _, _ ->
                            if (!isAdded) return@setNeutralButton
                            AppPrefs.clearTravel(ctx)
                            main.onSettingsChanged()
                        }
                        .setNegativeButton(t("إلغاء"), null)
                        .show()
                }
            }
            row(
                R.drawable.ic_mosque,
                t("اسم المسجد"),
                AppPrefs.mosqueName(ctx).ifBlank { t("غير محدد — يظهر في ويدجت المسجد") },
            ) {
                val input = TextInputEditText(ctx).apply {
                    setText(AppPrefs.mosqueName(ctx))
                    setSelection(text?.length ?: 0)
                    hint = t("مثال: مسجد الحي")
                }
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("اسم المسجد"))
                    .setView(android.widget.LinearLayout(ctx).apply {
                        orientation = android.widget.LinearLayout.VERTICAL
                        setPadding(dp(24), dp(8), dp(24), 0)
                        addView(input)
                        // Either Haram: its photo and its imams in the mosque widget.
                        addView(com.google.android.material.chip.ChipGroup(ctx).apply {
                            listOf(t("المسجد الحرام"), t("المسجد النبوي")).forEach { n ->
                                addView(com.google.android.material.chip.Chip(ctx).apply {
                                    text = n
                                    setOnClickListener { input.setText(n); input.setSelection(n.length) }
                                })
                            }
                        })
                        addView(android.widget.TextView(ctx).apply {
                            text = t("مع أحد الحرمين يظهر في ويدجت «المسجد» صورة الحرم وإمام الصلاة القادمة.")
                            setTextAppearance(R.style.Text_BodySmall)
                        })
                    })
                    .setPositiveButton(t("حفظ")) { _, _ ->
                        if (!isAdded) return@setPositiveButton
                        AppPrefs.setMosqueName(ctx, input.text?.toString().orEmpty())
                        main.onSettingsChanged()
                    }
                    .setNegativeButton(t("إلغاء"), null)
                    .show()
            }
        }

        group(t("اللغة والشكل")) {
            val langs = listOf(t("تلقائي (حسب لغة الجوال)")) + L.NAMES
            val lang = L.languageChoice(ctx)
            row(R.drawable.ic_language, t("اللغة"), langs[lang]) {
                choose(t("اللغة"), langs, lang) {
                    L.setLanguage(ctx, it)
                    main.restartApp()
                }
            }
            val themes = themeLabels()
            val theme = AppPrefs.theme(ctx)
            // The mode and both colour styles (light and dark) are chosen in one place.
            val styleNow = if (requireContext().isDarkAppearance()) darkStyleLabel(AppPrefs.darkStyle(ctx)) else lightStyleLabel(AppPrefs.lightStyle(ctx))
            row(R.drawable.ic_theme, t("المظهر"), themes[theme] + " · " + styleNow) {
                chooseTheme(themes, theme)
            }
            row(R.drawable.ic_font, t("خط التطبيق"), AppFonts.label(AppFonts.key(ctx))) {
                AppFonts.pick(main, AppFonts.key(ctx), title = t("خط التطبيق")) {
                    AppFonts.setKey(ctx, it)
                    PrayerWidgetProvider.updateAll(ctx)  // widgets follow the app's font unless given their own
                    main.recreate()  // the font is part of the screen's theme
                }
            }
            val digitChoices = listOf(t("إنجليزية (123)"), t("عربية (١٢٣)"))
            val digits = L.digitsChoice(ctx)
            row(R.drawable.ic_digits, t("الأرقام"), digitChoices[digits]) {
                choose(t("الأرقام"), digitChoices, digits) {
                    L.setDigits(ctx, it)
                    // Every widget follows the choice too (each can still be changed in its editor).
                    val w = if (it == L.DIGITS_ARABIC) WidgetStyle.DIGITS_ARABIC else WidgetStyle.DIGITS_LATIN
                    PrayerWidgetProvider.ids(ctx).forEach { id -> WidgetStyle.load(ctx, id).apply { this.digits = w }.save(ctx, id) }
                    PrayerWidgetProvider.updateAll(ctx)
                    main.recreate()
                }
            }
            switchRow(R.drawable.ic_nav_times, t("نظام 24 ساعة"), AppPrefs.use24h(ctx), summary = t("16:30 بدل 4:30 م")) {
                AppPrefs.setUse24h(ctx, it)
                main.onSettingsChanged()
            }
            switchRow(R.drawable.ic_nav_times, t("السنن الرواتب في الرئيسية"), Sunnah.shown(ctx), summary = t("بطاقة تحت أوقات اليوم تسجّل فيها ما صلّيت")) {
                Sunnah.setShown(ctx, it)
            }
        }

        group(t("النسخ الاحتياطي")) {
            row(R.drawable.ic_download, t("حفظ نسخة احتياطية"), t("الإعدادات والتنبيهات والمحفوظات والسجلات وخطة الختمة في ملف")) {
                saveBackup.launch("mithana-backup-${PrayerRepo.today(ctx)}.json")
            }
            row(R.drawable.ic_repeat, t("استرجاع نسخة احتياطية"), t("من ملف حفظته قبل (يستبدل الإعدادات الحالية)")) {
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("استرجاع نسخة احتياطية؟"))
                    .setMessage(t("تُستبدل إعداداتك الحالية بما في الملف، ثم يعاد فتح التطبيق."))
                    .setPositiveButton(t("اختيار الملف")) { _, _ -> if (isAdded) openBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                    .setNegativeButton(t("إلغاء"), null)
                    .show()
            }
            // A copy of its own each week, in Download/مئذنة (Android 10+; Google's backup covers older ones).
            if (AutoBackup.supported()) {
                val last = AutoBackup.lastAt(ctx)
                switchRow(
                    R.drawable.ic_download, t("نسخة تلقائية كل أسبوع"), AutoBackup.on(ctx),
                    summary = if (last == 0L) t("تنحفظ في مجلد التنزيلات ← {0}، وتبقى آخر ٣ نسخ", AutoBackup.FOLDER)
                        else t("آخر نسخة: {0} · في مجلد التنزيلات ← {1}",
                            L.digits(java.time.format.DateTimeFormatter.ofPattern("d MMMM", L.locale)
                                .format(java.time.Instant.ofEpochMilli(last).atZone(AppPrefs.location(ctx).zoneId))),
                            AutoBackup.FOLDER),
                ) {
                    AutoBackup.setOn(ctx, it)
                    if (it) AutoBackup.maybeRun(ctx)
                }
            }
        }

        group(t("المساعدة")) {
            row(R.drawable.ic_sparkle, t("الجولة التفاعلية"), t("يعرّفك على كل ميزة في مكانها")) { main.startTour() }
            row(R.drawable.ic_help, t("الدليل"), t("ملخص سريع لأهم الميزات")) { main.push(GuideFragment()) }
            if (exact && !battery) {
                row(R.drawable.ic_list_check, t("فحص التنبيهات"), t("تأكد أن لا شيء يمنع الأذان، وشاهد آخر الأذانات")) {
                    main.push(AlertsCheckFragment())
                }
            }
        }

        group(t("الويدجت")) {
            switchRow(
                R.drawable.ic_nav_widgets,
                t("التوافق مع اللانشرات القديمة"),
                AppPrefs.legacyWidgetCompatibility(ctx),
                t("فعّله فقط إذا ظهر الويدجت مقصوصاً أو بمقاس غلط"),
            ) { enabled ->
                AppPrefs.setLegacyWidgetCompatibility(ctx, enabled)
                PrayerWidgetProvider.updateAll(ctx)
            }
        }

        group(t("حول التطبيق")) {
            val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            row(R.drawable.ic_info, t("مِئذنة"), t("الإصدار {0} · يحسب الأوقات على جوالك بدون إنترنت", version), chevron = false) {}
            row(R.drawable.ic_update, t("البحث عن تحديث"), t("من Google Play")) { AppUpdates.check(main, force = true) }
            row(R.drawable.ic_history, t("سجل التحديثات"), t("ما الجديد في كل إصدار")) { main.push(ChangelogFragment()) }
            row(R.drawable.ic_shield, t("سياسة الخصوصية"), t("لا حسابات ولا إعلانات ولا تتبّع")) {
                open(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL)))
            }
        }
        filterSettings()
    }

    private fun themeLabels() = listOf(t("تلقائي (حسب الجوال)"), t("فاتح"), t("داكن"))

    private fun lightStyleLabel(key: String) = if (key == AppPrefs.LIGHT_IVORY) t("أخضر زيتي") else t("كريمي ذهبي")

    private fun darkStyleLabel(key: String) = when (key) {
        AppPrefs.DARK_PURPLE -> getString(R.string.dark_accent_purple)
        AppPrefs.DARK_NAVY -> t("كحلي ليلي")
        else -> getString(R.string.dark_accent_gold)
    }

    /** Shows a small light/dark sample before a theme is applied, and the colours of each mode. */
    private fun chooseTheme(labels: List<String>, current: Int) {
        val ctx = requireContext()
        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val mask = Configuration.UI_MODE_NIGHT_MASK
        val systemMode = ctx.applicationContext.resources.configuration.uiMode and mask
        val currentMode = resources.configuration.uiMode and mask
        // A pick only moves the ✓ here; the screen takes the new look once the dialog closes,
        // so the dialog doesn't vanish and come back on every tap.
        var changed = false
        fun fill() {
        list.removeAllViews()
        val current = AppPrefs.theme(ctx)
        labels.forEachIndexed { i, label ->
            // Light and dark have no card of their own: a colour card below picks its mode too.
            if (i == AppPrefs.THEME_LIGHT || i == AppPrefs.THEME_DARK) return@forEachIndexed
            val mode = when (i) {
                AppPrefs.THEME_LIGHT -> Configuration.UI_MODE_NIGHT_NO
                AppPrefs.THEME_DARK -> Configuration.UI_MODE_NIGHT_YES
                else -> systemMode
            }
            val previewContext = ctx.createConfigurationContext(Configuration().apply { uiMode = mode })
            val background = previewContext.getColor(R.color.app_surface)
            val foreground = previewContext.getColor(R.color.app_on_surface)
            list.addView(MaterialCardView(ctx).apply {
                radius = dp(16).toFloat()
                setCardBackgroundColor(background)
                strokeWidth = dp(if (i == current) 2 else 1)
                strokeColor = previewContext.getColor(when {
                    i != current -> R.color.app_outline
                    mode == Configuration.UI_MODE_NIGHT_YES && AppPrefs.darkStyle(ctx) != AppPrefs.DARK_PURPLE -> R.color.quran_gold
                    else -> R.color.app_primary
                })
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(12), dp(16), dp(16))
                    addView(TextView(ctx).apply {
                        text = label + if (i == current) " ✓" else ""
                        setTextAppearance(R.style.Text_TitleMedium)
                        setTextColor(foreground)
                    })
                    addView(TextView(ctx).apply {
                        text = t("الصلاة القادمة · الفجر ٥:١٠")
                        setTextAppearance(R.style.Text_BodyMedium)
                        setTextColor(foreground)
                        setPadding(0, dp(8), 0, 0)
                    })
                })
                setOnClickListener {
                    if (i != current) {
                        AppPrefs.setTheme(ctx, i)
                        changed = true
                        fill()
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }

        // The colours of each mode: a small swatch of the ground, the card and the accent.
        // (The Mushaf keeps its own colours in every style.)
        // [theme]: the mode these colours belong to; a card is ticked when it is the colour in use
        // (in that mode, or with «تلقائي», where both the light and the dark colour are used).
        fun styles(title: String, theme: Int, options: List<Triple<String, String, IntArray>>, saved: String, save: (String) -> Unit) {
            val chosen = if (current == theme || current == AppPrefs.THEME_SYSTEM) saved else ""
            list.addView(TextView(ctx).apply {
                text = title
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(ctx.getColor(R.color.primary))
                setPadding(dp(4), dp(16), dp(4), dp(8))
            })
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            options.forEach { (key, label, c) ->
                row.addView(MaterialCardView(ctx).apply {
                    radius = dp(16).toFloat()
                    setCardBackgroundColor(c[0])
                    strokeWidth = dp(if (key == chosen) 2 else 1)
                    strokeColor = if (key == chosen) c[2] else ctx.getColor(R.color.outline)
                    addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = android.view.Gravity.CENTER_HORIZONTAL
                        setPadding(dp(8), dp(12), dp(8), dp(12))
                        addView(View(ctx).apply {
                            background = android.graphics.drawable.GradientDrawable().apply {
                                cornerRadius = dp(8).toFloat()
                                setColor(c[1])
                                setStroke(dp(2), c[2])
                            }
                        }, LinearLayout.LayoutParams(dp(44), dp(24)))
                        addView(TextView(ctx).apply {
                            text = label + if (key == chosen) " ✓" else ""
                            setTextAppearance(R.style.Text_LabelMedium)
                            setTextColor(c[3])
                            gravity = android.view.Gravity.CENTER
                            setPadding(0, dp(8), 0, 0)
                        })
                    })
                    setOnClickListener {
                        if (key != chosen || current != theme) {
                            save(key)
                            AppPrefs.setTheme(ctx, theme)
                            changed = true
                            fill()
                        }
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                })
            }
            list.addView(row)
        }
        styles(
            t("ألوان الفاتح"),
            AppPrefs.THEME_LIGHT,
            listOf(
                Triple(AppPrefs.LIGHT_CLASSIC, lightStyleLabel(AppPrefs.LIGHT_CLASSIC), intArrayOf(0xFFF6F1E7.toInt(), 0xFFFFFCF7.toInt(), 0xFF81611F.toInt(), 0xFF211D17.toInt())),
                Triple(AppPrefs.LIGHT_IVORY, lightStyleLabel(AppPrefs.LIGHT_IVORY), intArrayOf(0xFFEEF1E8.toInt(), 0xFFFBFCF8.toInt(), 0xFF4E6B3A.toInt(), 0xFF1E241A.toInt())),
            ),
            AppPrefs.lightStyle(ctx),
        ) { AppPrefs.setLightStyle(ctx, it) }
        styles(
            t("ألوان الداكن"),
            AppPrefs.THEME_DARK,
            listOf(
                Triple(AppPrefs.DARK_GOLD, darkStyleLabel(AppPrefs.DARK_GOLD), intArrayOf(0xFF000000.toInt(), 0xFF141414.toInt(), 0xFFE7C475.toInt(), 0xFFF3EDE4.toInt())),
                Triple(AppPrefs.DARK_PURPLE, darkStyleLabel(AppPrefs.DARK_PURPLE), intArrayOf(0xFF000000.toInt(), 0xFF141414.toInt(), 0xFFD4BAF7.toInt(), 0xFFF4EDF9.toInt())),
                Triple(AppPrefs.DARK_NAVY, darkStyleLabel(AppPrefs.DARK_NAVY), intArrayOf(0xFF0A1020.toInt(), 0xFF121A2B.toInt(), 0xFFE7C475.toInt(), 0xFFEEF1F8.toInt())),
            ),
            AppPrefs.darkStyle(ctx),
        ) { AppPrefs.setDarkStyle(ctx, it) }
        list.addView(TextView(ctx).apply {
            text = t("ألوان المصحف تبقى كما هي في كل الأنماط.")
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(dp(4), dp(12), dp(4), 0)
        })
        }
        fill()

        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("المظهر"))
            .setView(ScrollView(ctx).apply { addView(list) })
            .setNegativeButton(t("إغلاق"), null)
            .setOnDismissListener {
                if (!changed || !isAdded) return@setOnDismissListener
                val theme = AppPrefs.theme(ctx)
                val mode = when (theme) {
                    AppPrefs.THEME_LIGHT -> Configuration.UI_MODE_NIGHT_NO
                    AppPrefs.THEME_DARK -> Configuration.UI_MODE_NIGHT_YES
                    else -> systemMode
                }
                AdhanApp.applyTheme(theme)
                // A new light/dark mode restarts the screen by itself; a new colour needs it here.
                if (mode == currentMode) main.recreate()
            }
            .show()
    }
}

/** The public privacy policy (docs/privacy.html of the project, published on GitHub Pages). */
const val PRIVACY_URL = "https://awwaobi.github.io/mithana/privacy.html"
