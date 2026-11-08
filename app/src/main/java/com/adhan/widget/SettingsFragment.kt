package com.adhan.widget

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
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

        group(t("الموقع")) {
            row(R.drawable.ic_location, t("المدينة"), AppPrefs.location(ctx).name) { CityPicker.show(main) }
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

        group(t("الشكل")) {
            val themes = listOf(t("تلقائي (حسب الجوال)"), t("فاتح"), t("داكن"))
            val theme = AppPrefs.theme(ctx)
            row(R.drawable.ic_theme, t("المظهر"), themes[theme]) {
                chooseTheme(themes, theme)
            }
            val darkAccents = listOf(getString(R.string.dark_accent_purple), getString(R.string.dark_accent_gold))
            val darkAccent = if (AppPrefs.darkGold(ctx)) 1 else 0
            val darkAccentTitle = getString(R.string.dark_accent)
            row(R.drawable.ic_palette, darkAccentTitle, darkAccents[darkAccent]) {
                choose(darkAccentTitle, darkAccents, darkAccent) { selected ->
                    if (selected != darkAccent) {
                        AppPrefs.setDarkGold(ctx, selected == 1)
                        main.recreate()
                    }
                }
            }
            row(R.drawable.ic_font, t("خط التطبيق"), AppFonts.label(AppFonts.key(ctx))) {
                AppFonts.pick(main, AppFonts.key(ctx), title = t("خط التطبيق")) {
                    AppFonts.setKey(ctx, it)
                    PrayerWidgetProvider.updateAll(ctx)  // widgets follow the app's font unless given their own
                    main.recreate()  // the font is part of the screen's theme
                }
            }
            val langs = listOf(t("تلقائي (حسب لغة الجوال)")) + L.NAMES
            val lang = L.languageChoice(ctx)
            row(R.drawable.ic_language, t("اللغة"), langs[lang]) {
                choose(t("اللغة"), langs, lang) {
                    L.setLanguage(ctx, it)
                    main.restartApp()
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
            switchRow(R.drawable.ic_nav_times, t("نظام 24 ساعة"), AppPrefs.use24h(ctx), summary = t("16:30 بدل 4:30 م")) {
                AppPrefs.setUse24h(ctx, it)
                main.onSettingsChanged()
            }
            switchRow(R.drawable.ic_nav_times, t("السنن الرواتب في الرئيسية"), Sunnah.shown(ctx), summary = t("بطاقة تحت أوقات اليوم تسجّل فيها ما صلّيت")) {
                Sunnah.setShown(ctx, it)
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

        // Only what needs attention; when all is well, one calm line.
        val exact = UpdateScheduler.canExact(ctx)
        val battery = UpdateScheduler.batteryRestricted(ctx)
        group(t("حتى تصل التنبيهات في وقتها")) {
            if (!exact) {
                row(R.drawable.ic_timer, t("التنبيهات الدقيقة"), t("غير مسموحة — اضغط للسماح")) {
                    open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
                }
            }
            if (battery) {
                row(R.drawable.ic_battery, t("تحسين البطارية"), t("يعمل — اضغط لإيقافه للتطبيق")) { openBatterySettings() }
            }
            if (exact && !battery) {
                row(R.drawable.ic_shield, t("كل شيء جاهز"), t("في شاومي وهواوي وأوبو فعّل «التشغيل التلقائي» من صفحة التطبيق")) {
                    open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                }
            }
        }

        group(t("المساعدة")) {
            row(R.drawable.ic_sparkle, t("الجولة التفاعلية"), t("يعرّفك على كل ميزة في مكانها")) { main.startTour() }
            row(R.drawable.ic_help, t("الدليل"), t("ملخص سريع لأهم الميزات")) { main.push(GuideFragment()) }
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

    /** Shows a small light/dark sample before a theme is applied. */
    private fun chooseTheme(labels: List<String>, current: Int) {
        val ctx = requireContext()
        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        lateinit var dialog: androidx.appcompat.app.AlertDialog
        val mask = Configuration.UI_MODE_NIGHT_MASK
        val systemMode = ctx.applicationContext.resources.configuration.uiMode and mask
        val currentMode = resources.configuration.uiMode and mask
        labels.forEachIndexed { i, label ->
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
                    mode == Configuration.UI_MODE_NIGHT_YES && AppPrefs.darkGold(ctx) -> R.color.quran_gold
                    else -> R.color.app_primary
                })
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(12), dp(16), dp(14))
                    addView(TextView(ctx).apply {
                        text = label + if (i == current) " ✓" else ""
                        setTextAppearance(R.style.Text_TitleMedium)
                        setTextColor(foreground)
                    })
                    addView(TextView(ctx).apply {
                        text = t("الصلاة القادمة · الفجر ٥:١٠")
                        setTextAppearance(R.style.Text_BodyMedium)
                        setTextColor(foreground)
                        setPadding(0, dp(6), 0, 0)
                    })
                })
                setOnClickListener {
                    dialog.dismiss()
                    if (i != current && isAdded) {
                        AppPrefs.setTheme(ctx, i)
                        AdhanApp.applyTheme(i)
                        if (mode == currentMode) main.recreate()
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }
        dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(t("المظهر"))
            .setView(list)
            .setNegativeButton(t("إغلاق"), null)
            .create()
        dialog.show()
    }
}

/** The public privacy policy (docs/privacy.html of the project, published on GitHub Pages). */
const val PRIVACY_URL = "https://awwaobi.github.io/mithana/privacy.html"
