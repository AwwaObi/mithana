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
    /** The one explanation here worth a (!): when to turn it on. */
    override val infoTitles get() = setOf(t("التوافق مع اللانشرات القديمة"))
    /** Plain restatements of their titles. */
    override val quietSummaries get() = setOf(
        t("تأكد أن لا شيء يمنع الأذان، وشاهد آخر الأذانات"),
        t("رتّب البطاقات تحت بطاقة اليوم، وأظهر أو أخفِ ما تريد"),
        t("تقديم أو تأخير كل وقت بالدقائق"),
        t("على Google Play"),
    )
    /** These rows show their title alone. */
    override val bareTitles get() = setOf(
        t("حفظ نسخة احتياطية"), t("استرجاع نسخة احتياطية"), t("اسم المسجد"), t("مدينة السفر"),
        t("تحديث الموقع تلقائيًا"), t("استخدم موقعي الحالي"),
        t("المدينة"), t("طريقة الحساب"), t("اللغة"), t("المظهر"), t("خط التطبيق"), t("الأرقام"),
        t("نظام 24 ساعة"), t("سجل التحديثات"), t("البحث عن تحديث"), t("سياسة الخصوصية"), t("الدليل"),
        t("الجولة التفاعلية"),
    )
    override val screenTitle = t("الإعدادات")
    private var searchQuery = ""
    private var noResults: TextView? = null
    /** What the search offers to do, above the settings it finds ([CommandSearch]). */
    private var commands: LinearLayout? = null
    private var commandIndex: CommandSearch.Index? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val search = TextInputEditText(requireContext().outlinedField()).apply {
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setText(searchQuery)
            doAfterTextChanged {
                searchQuery = it?.toString().orEmpty().trim()
                if (CommandSearch.normalize(searchQuery).isBlank()) refresh() else filterSettings()
            }
        }
        groups.addView(TextInputLayout(requireContext(), null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = t("ابحث أو اكتب أمرًا")
            setStartIconDrawable(R.drawable.ic_search)
            addView(search)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })
        ColumnsLayout.span(groups.getChildAt(groups.childCount - 1))
        commands = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }.also { groups.addView(ColumnsLayout.span(it)) }
        noResults = TextView(requireContext()).apply {
            text = t("لا نتائج")
            setTextAppearance(R.style.Text_BodyMedium)
            setPadding(dp(8), dp(20), dp(8), dp(20))
            visibility = View.GONE
        }.also { groups.addView(ColumnsLayout.span(it)) }
        keepHeaderControls()
    }

    private fun filterSettings() {
        if (view == null) return
        val query = CommandSearch.normalize(searchQuery).trim()
        if (query.isEmpty()) {
            noResults?.visibility = View.GONE
            commands?.visibility = View.GONE
            return
        }
        fun matches(view: View): Boolean {
            if (view is TextView && query in CommandSearch.normalize(view.text.toString())) return true
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) if (matches(view.getChildAt(i))) return true
            }
            return false
        }
        var visibleGroups = 0
        // Each group is a heading followed by its card; found by type, not position, so views added
        // above the groups (the zellige strip, the search field) never throw the pairs off.
        for (i in 0 until groups.childCount - 1) {
            val heading = groups.getChildAt(i) as? TextView ?: continue
            val card = groups.getChildAt(i + 1) as? MaterialCardView ?: continue
            val showGroup = query in CommandSearch.normalize(heading.text.toString())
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
        val offered = showCommands()
        noResults?.visibility = if (visibleGroups == 0 && !offered) View.VISIBLE else View.GONE
    }

    /** The commands the typed words may mean; false when there are none. */
    private fun showCommands(): Boolean {
        val box = commands ?: return false
        val ctx = requireContext()
        val index = commandIndex ?: CommandSearch.index(ctx).also { commandIndex = it }
        // A setting whose own row is found below isn't offered a second time to be opened.
        val shown = visibleTitles()
        val hits = CommandSearch.find(index, searchQuery).filterNot { hit ->
            val a = hit.options.first()
            (hit.options.size > 1 || a is Commands.Action.Open) && Commands.titled(ctx, a).first in shown
        }
        box.removeAllViews()
        box.visibility = if (hits.isEmpty()) View.GONE else View.VISIBLE
        if (hits.isEmpty()) return false
        group(t("أوامر"), into = box) { commandRows(hits) }
        return true
    }

    /** The titles of the rows the search leaves on the page. */
    private fun visibleTitles(): Set<String> {
        val out = mutableSetOf<String>()
        for (i in 0 until groups.childCount) {
            val card = groups.getChildAt(i) as? MaterialCardView ?: continue
            val inner = card.getChildAt(0) as? LinearLayout ?: continue
            if (card.visibility != View.VISIBLE) continue
            for (j in 0 until inner.childCount) inner.getChildAt(j).takeIf { it.visibility == View.VISIBLE }
                ?.findViewById<TextView>(R.id.title)?.let { out += it.text.toString() }
        }
        return out
    }

    private val saveBackup = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val ctx = context ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val app = ctx.applicationContext
        // Gathering the settings and writing the file happen off the main thread, like the restore.
        Thread {
            val ok = runCatching {
                app.contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(Backup.export(app)) }
            }.isSuccess
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                (activity as? MainActivity)?.toast(if (ok) t("تم حفظ النسخة الاحتياطية") else t("تعذّر حفظ الملف"))
            }
        }.start()
    }

    private val openBackup = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val ctx = context ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val app = ctx.applicationContext
        // Reading, checking and writing happen off the main thread; the app reopens only on success.
        Thread {
            // A file far bigger than any backup (picked by mistake) is refused while it is read.
            val text = runCatching { app.contentResolver.openInputStream(uri)!!.use { Backup.readLimited(it) } }.getOrNull()
            val result = if (text == null) Backup.Result.INVALID else Backup.import(app, text)
            // Sounds that stayed on the old phone: back to the app's adhan, and the user is told.
            if (result == Backup.Result.OK) {
                AlertPrefs.repairSoundsAfterRestore(app)
                Backup.flush(app, listOf("alerts"))
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                // This screen may be gone by now (the phone was turned): the result still counts.
                fun toast(msg: String) = android.widget.Toast.makeText(app, msg, android.widget.Toast.LENGTH_SHORT).show()
                when (result) {
                    Backup.Result.OK -> {
                        // The widgets are drawn before the restart, so what is kept in memory is read again first.
                        L.applyRestoredLanguage(app)
                        L.init(app)
                        Hijri.load(app)
                        // The process ends before the khatma widget is redrawn: the next start does it.
                        app.getSharedPreferences("widgets_drawn", android.content.Context.MODE_PRIVATE).edit().clear().commit()
                        AlertScheduler.scheduleNext(app)
                        PrayerWidgetProvider.timesChanged(app)  // the restored place, plan and times
                        val main = activity as? MainActivity
                        if (main != null) main.restartApp()
                        else {
                            app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                            PrayerWidgetProvider.updateAllNow(app)
                            Runtime.getRuntime().exit(0)
                        }
                    }
                    Backup.Result.INVALID -> toast(t("هذا الملف ليس نسخة احتياطية من مِئذنة"))
                    Backup.Result.WRITE_FAILED -> toast(t("تعذّر استرجاع النسخة، وبقيت إعداداتك كما هي"))
                    Backup.Result.PARTLY_WRITTEN -> toast(t("تعذّر استرجاع النسخة كاملة، وقد تكون بعض الإعدادات تغيّرت"))
                }
            }
        }.start()
    }

    override fun refresh() {
        if (view == null) return
        val ctx = requireContext()
        clearGroups()

        // What stops the adhan (only when something does), then language and looks, then the times.
        val exact = UpdateScheduler.canExact(ctx)
        val battery = UpdateScheduler.batteryRestricted(ctx)
        val alertsOn = AlertPrefs.enabled(ctx) || AlertPrefs.remindersEnabled(ctx) || Nudges.anyOn(ctx)
        val blocked = alertsOn && !Notifier.canNotify(ctx)
        val restricted = android.os.Build.VERSION.SDK_INT >= 28 &&
            ctx.getSystemService(android.app.ActivityManager::class.java).isBackgroundRestricted
        if (!exact || battery || blocked || restricted) {
            group(t("حتى تصل التنبيهات في وقتها")) {
                if (blocked) {
                    row(R.drawable.ic_bell_off, t("السماح بالإشعارات"), t("الإشعارات موقوفة للتطبيق، فلن يصلك شيء")) {
                        main.openNotificationSettings()
                    }
                }
                if (restricted) {
                    row(R.drawable.ic_shield, t("تقييد العمل في الخلفية"), t("الجوال يمنع التطبيق من العمل في الخلفية، فلن يؤذّن")) {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                    }
                }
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

        group(t("اللغة والشكل")) {
            val langs = listOf(t("تلقائي (حسب لغة الجوال)")) + L.NAMES
            val lang = L.languageChoice(ctx)
            row(R.drawable.ic_language, t("اللغة"), langs[lang]) {
                // The language in use picked again takes back another one left for later.
                choose(t("اللغة"), langs, lang, always = true) { if (it == lang) L.setPendingLanguage(ctx, null) else main.changeLanguage(it) }
            }
            val themes = themeLabels()
            val theme = AppPrefs.theme(ctx)
            // The mode and both colour styles (light and dark) are chosen in one place.
            val styleNow = if (requireContext().isDarkAppearance()) darkStyleLabel(AppPrefs.darkStyle(ctx)) else lightStyleLabel(AppPrefs.lightStyle(ctx))
            row(R.drawable.ic_theme, t("المظهر"), themes[theme] + " · " + styleNow) {
                chooseTheme(themes, theme)
            }
            // The rawatib card's show/hide lives here now, with the other home blocks.
            row(R.drawable.ic_home, t("ترتيب الصفحة الرئيسية"), t("رتّب البطاقات تحت بطاقة اليوم، وأظهر أو أخفِ ما تريد")) {
                HomeLayout.edit(ctx)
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
                    WidgetStyle.followDigits(ctx)
                    PrayerWidgetProvider.timesChanged(ctx)  // the khatma page's widget too
                    main.recreate()
                }
            }
            switchRow(R.drawable.ic_nav_times, t("نظام 24 ساعة"), AppPrefs.use24h(ctx), summary = t("16:30 بدل 4:30 م")) {
                AppPrefs.setUse24h(ctx, it)
                main.onSettingsChanged()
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
            // The user's own minutes per time, to match their mosque (also a long press on the home screen).
            row(
                R.drawable.ic_timer, t("تعديل الأوقات"),
                if (TimeAdjust.any(ctx)) t("معدّلة يدويًا لتوافق مسجدك") else t("تقديم أو تأخير كل وقت بالدقائق"),
            ) {
                TimeAdjustDialog.showAll(main) { main.onSettingsChanged() }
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
                val input = TextInputEditText(ctx.outlinedField()).apply {
                    setText(AppPrefs.mosqueName(ctx))
                    setSelection(text?.length ?: 0)
                    hint = t("مثال: مسجد الحي")
                }
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("اسم المسجد"))
                    .setView(android.widget.LinearLayout(ctx).apply {
                        orientation = android.widget.LinearLayout.VERTICAL
                        setPadding(dp(24), dp(8), dp(24), 0)
                        addView(outlinedBox(ctx, input))
                        // Either Haram: its photo and its imams in the mosque widget.
                        addView(ChoiceChips(ctx).apply {
                            listOf(t("المسجد الحرام"), t("المسجد النبوي")).forEach { n ->
                                addView(ChoiceChips.make(this, n).apply {
                                    isCheckable = false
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

        group(t("النسخ الاحتياطي")) {
            row(R.drawable.ic_download, t("حفظ نسخة احتياطية"), t("الإعدادات والتنبيهات والمحفوظات والسجلات وخطة الختمة في ملف")) {
                saveBackup.launch("mithana-backup-${PrayerRepo.today(ctx)}.json")
            }
            row(R.drawable.ic_repeat, t("استرجاع نسخة احتياطية"), t("من ملف حفظته قبل (يستبدل الإعدادات الحالية)")) {
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("استرجاع نسخة احتياطية؟"))
                    .setMessage(t("تُستبدل إعداداتك الحالية بما في الملف، ثم يعاد فتح التطبيق.") +
                        if (main.busyWork()) "\n\n" + t("إعادة الفتح توقف التلاوة أو التحميل الجاري.") else "")
                    .setPositiveButton(t("اختيار الملف")) { _, _ -> if (isAdded) openBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                    .setNegativeButton(t("إلغاء"), null)
                    .show()
            }
            // A copy of its own each week, in Download/مئذنة (Android 10+; Google's backup covers older ones).
            if (AutoBackup.supported()) {
                val last = AutoBackup.lastAt(ctx)
                switchRow(
                    R.drawable.ic_download, t("نسخة تلقائية كل أسبوع"), AutoBackup.on(ctx),
                    // Under it: when the last copy was made, then what it holds and where.
                    summary = (if (last == 0L) t("ما انحفظت نسخة بعد")
                        else t("آخر نسخة: {0}",
                            L.digits(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", L.locale)
                                .format(java.time.Instant.ofEpochMilli(last).atZone(AppPrefs.location(ctx).zoneId))))) +
                        "\n" + t("الإعدادات والسجلات في مجلد التنزيلات/مئذنة، بدون موقعك"),
                ) {
                    AutoBackup.setOn(ctx, it)
                    if (it) AutoBackup.maybeRun(ctx)
                }
            }
        }

        group(t("المساعدة")) {
            row(R.drawable.ic_sparkle, t("الجولة التفاعلية"), t("يعرّفك على كل ميزة في مكانها")) { main.startTour() }
            row(R.drawable.ic_help, t("الدليل"), t("ملخص سريع لأهم الميزات")) { main.push(GuideFragment()) }
            if (exact && !battery && !blocked && !restricted) {
                row(R.drawable.ic_list_check, t("فحص التنبيهات"), t("تأكد أن لا شيء يمنع الأذان، وشاهد آخر الأذانات")) {
                    main.push(AlertsCheckFragment())
                }
            }
        }

        // Before Android 12 the switch changes nothing: one size is always used.
        if (WidgetRenderer.supportsExactWidgetSizes(false, android.os.Build.VERSION.SDK_INT)) group(t("الويدجت")) {
            switchRow(
                R.drawable.ic_nav_widgets,
                t("التوافق مع اللانشرات القديمة"),
                AppPrefs.legacyWidgetCompatibility(ctx),
                t("فعّله فقط إذا ظهر الويدجت مقصوصاً أو بمقاس غلط"),
            ) { enabled ->
                AppPrefs.setLegacyWidgetCompatibility(ctx, enabled)
                PrayerWidgetProvider.timesChanged(ctx)  // the khatma page's widget too
            }
        }

        group(t("حول التطبيق")) {
            val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            row(R.drawable.ic_info, t("مِئذنة"), null, chevron = false) {
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("مِئذنة"))
                    .setMessage(t("بدأ تطويره في أكتوبر ٢٠٢٦.\nالنسخة الحالية: {0}\nيحسب الأوقات على جوالك بدون إنترنت.", L.digits(version ?: "")))
                    .setPositiveButton(t("فهمت"), null)
                    .show()
            }
            row(R.drawable.ic_update, t("البحث عن تحديث"), t("من Google Play")) { main.inAppUpdate.checkNow() }
            row(R.drawable.ic_star, t("قيّم مِئذنة"), t("على Google Play")) { AppUpdates.rate(main) }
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
        // Three separate choices: the mode, then the colours used by day and those used by night.
        fun section(title: String) = list.addView(TextView(ctx).apply {
            text = title
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
            setPadding(dp(4), dp(16), dp(4), dp(8))
        })
        section(t("الوضع"))
        val modes = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        list.addView(modes)
        labels.forEachIndexed { i, label ->
            val mode = when (i) {
                AppPrefs.THEME_LIGHT -> Configuration.UI_MODE_NIGHT_NO
                AppPrefs.THEME_DARK -> Configuration.UI_MODE_NIGHT_YES
                else -> systemMode
            }
            val previewContext = ctx.createConfigurationContext(Configuration().apply { uiMode = mode })
            val background = previewContext.getColor(R.color.app_surface)
            val foreground = previewContext.getColor(R.color.app_on_surface)
            // Each mode's card wears that mode's own ground, as a small sample of it.
            modes.addView(MaterialCardView(ctx).apply {
                cutCorners(dp(10).toFloat())
                setCardBackgroundColor(background)
                strokeWidth = dp(if (i == current) 2 else 1)
                strokeColor = previewContext.getColor(when {
                    i != current -> R.color.app_outline
                    mode == Configuration.UI_MODE_NIGHT_YES && AppPrefs.darkStyle(ctx) != AppPrefs.DARK_PURPLE -> R.color.quran_gold
                    else -> R.color.app_primary
                })
                addView(TextView(ctx).apply {
                    text = label + if (i == current) " ✓" else ""
                    setTextAppearance(R.style.Text_LabelMedium)
                    setTextColor(foreground)
                    gravity = android.view.Gravity.CENTER
                    minHeight = dp(56)
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                })
                setOnClickListener {
                    if (i != current) {
                        AppPrefs.setTheme(ctx, i)
                        changed = true
                        fill()
                    }
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }

        // The colours of each mode: a small swatch of the ground, the card and the accent.
        // (The Mushaf keeps its own colours in every style.)
        // The saved colour of each mode is always ticked, whichever mode is on now; picking a
        // colour saves it for its mode and leaves the mode itself alone.
        fun styles(title: String, options: List<Triple<String, String, IntArray>>, chosen: String, save: (String) -> Unit) {
            section(title)
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            options.forEach { (key, label, c) ->
                row.addView(MaterialCardView(ctx).apply {
                    cutCorners(dp(10).toFloat())
                    setCardBackgroundColor(c[0])
                    strokeWidth = dp(if (key == chosen) 2 else 1)
                    strokeColor = if (key == chosen) c[2] else ctx.getColor(R.color.outline)
                    addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = android.view.Gravity.CENTER_HORIZONTAL
                        setPadding(dp(8), dp(12), dp(8), dp(12))
                        addView(View(ctx).apply {
                            background = Shapes.cut(ctx, Shapes.SMALL, c[1], c[2], 2f)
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
                        if (key != chosen) {
                            save(key)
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
            listOf(
                Triple(AppPrefs.LIGHT_CLASSIC, lightStyleLabel(AppPrefs.LIGHT_CLASSIC), intArrayOf(0xFFF6F1E7.toInt(), 0xFFFFFCF7.toInt(), 0xFF81611F.toInt(), 0xFF211D17.toInt())),
                Triple(AppPrefs.LIGHT_IVORY, lightStyleLabel(AppPrefs.LIGHT_IVORY), intArrayOf(0xFFEEF1E8.toInt(), 0xFFFBFCF8.toInt(), 0xFF4E6B3A.toInt(), 0xFF1E241A.toInt())),
            ),
            AppPrefs.lightStyle(ctx),
        ) { AppPrefs.setLightStyle(ctx, it) }
        styles(
            t("ألوان الداكن"),
            listOf(
                Triple(AppPrefs.DARK_GOLD, darkStyleLabel(AppPrefs.DARK_GOLD), intArrayOf(0xFF000000.toInt(), 0xFF141414.toInt(), 0xFFE7C475.toInt(), 0xFFF3EDE4.toInt())),
                Triple(AppPrefs.DARK_PURPLE, darkStyleLabel(AppPrefs.DARK_PURPLE), intArrayOf(0xFF000000.toInt(), 0xFF141414.toInt(), 0xFFD4BAF7.toInt(), 0xFFF4EDF9.toInt())),
                Triple(AppPrefs.DARK_NAVY, darkStyleLabel(AppPrefs.DARK_NAVY), intArrayOf(0xFF0A1020.toInt(), 0xFF121A2B.toInt(), 0xFFE7C475.toInt(), 0xFFEEF1F8.toInt())),
            ),
            AppPrefs.darkStyle(ctx),
        ) { AppPrefs.setDarkStyle(ctx, it) }

        // «أوقات اليوم» on the home page: how it is laid out, and the colour of its cards.
        section(t("أوقات اليوم في الرئيسية"))
        val todayStyle = AppPrefs.todayStyle(ctx)
        val gold = ctx.getColor(R.color.primary)
        val layouts = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            AppPrefs.TODAY_ROWS to t("الحالي"), AppPrefs.TODAY_LIST to t("قائمة"),
            AppPrefs.TODAY_GRID to t("شبكة"), AppPrefs.TODAY_STRIP to t("شريط"),
        ).forEach { (key, label) ->
            val on = key == todayStyle
            layouts.addView(MaterialCardView(ctx).apply {
                cutCorners(dp(8).toFloat())
                cardElevation = 0f
                // Chosen as every choice box: filled in the soft gold, with its line.
                setCardBackgroundColor(ctx.getColor(if (on) R.color.primary_container else R.color.surface))
                strokeWidth = dp(1)
                strokeColor = ctx.getColor(if (on) R.color.primary else R.color.outline)
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(12), dp(4), dp(8))
                    addView(TodayStyleSketch(ctx, key), LinearLayout.LayoutParams(dp(44), dp(32)))
                    addView(TextView(ctx).apply {
                        text = label
                        setTextAppearance(R.style.Text_LabelMedium)
                        setTextColor(ctx.getColor(if (on) R.color.on_primary_container else R.color.on_surface))
                        gravity = android.view.Gravity.CENTER
                        maxLines = 1
                        setPadding(0, dp(8), 0, 0)
                    })
                })
                contentDescription = label + if (on) " ✓" else ""
                setOnClickListener {
                    if (!on) {
                        AppPrefs.setTodayStyle(ctx, key)
                        changed = true
                        fill()
                    }
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            })
        }
        list.addView(layouts)
        list.addView(TextView(ctx).apply {
            text = t("لون البطاقات")
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ctx.getColor(R.color.on_surface))
            setPadding(dp(4), dp(14), dp(4), dp(8))
        })
        // Each colour as the app's octagon (a square with cut corners), in this mode's shade.
        val night = ctx.isDarkAppearance()
        val chosenColor = AppPrefs.todayColor(ctx)
        val swatches = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        (listOf(Triple(TodayColors.DEFAULT, t("افتراضي"), ctx.getColor(R.color.surface))) +
            TodayColors.all.map { Triple(it.key, it.label(), (if (night) it.dark else it.light).card) }
        ).forEach { (key, label, fill) ->
            val on = key == chosenColor
            swatches.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                addView(View(ctx).apply {
                    background = cutShape(fill, dp(10).toFloat(), dp(if (on) 3 else 1).toFloat(), if (on) gold else ctx.getColor(R.color.outline))
                }, LinearLayout.LayoutParams(dp(36), dp(36)))
                addView(TextView(ctx).apply {
                    // The name alone (a ✓ before it didn't fit «افتراضي»): the chosen one is in gold
                    // under its thicker line.
                    text = label
                    setTextAppearance(R.style.Text_LabelSmall)
                    setTextColor(ctx.getColor(if (on) R.color.primary else R.color.on_surface_variant))
                    gravity = android.view.Gravity.CENTER
                    maxLines = 1
                    setPadding(0, dp(4), 0, 0)
                })
                contentDescription = t("لون البطاقات") + ": " + label + if (on) " ✓" else ""
                setOnClickListener {
                    if (!on) {
                        AppPrefs.setTodayColor(ctx, key)
                        changed = true
                        fill()
                    }
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        list.addView(swatches)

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
