package com.adhan.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.adhan.widget.Commands.Action

/**
 * Carries out a [Commands] link in the app: a place opens at once; looks apply at once with an
 * undo; anything else (alerts, the language, the times) is listed first and waits for «طبّق».
 */
object CommandRunner {
    /** The settings files a look may change; an undo puts back what the command changed in them. */
    private val LOOK_FILES = listOf("global", "app", "widgets")

    /** The undo of the last look applied, shown once the screen is made again with the new look. */
    private class Undo(val changed: Map<String, Map<String, Any?>>, val at: Long)

    @Volatile
    private var pendingUndo: Undo? = null

    fun handle(main: MainActivity, fragment: String) {
        val parsed = Commands.parse(fragment)
        if (parsed == null) {
            main.toast(t("هذا الرابط ليس أمرًا صالحًا لمِئذنة"))
            return
        }
        if (parsed.isEmpty) {
            nothingUnderstood(main, parsed)
            return
        }
        val changes = parsed.actions.filter { it !is Action.Open }
        val open = parsed.actions.filterIsInstance<Action.Open>().lastOrNull()
        when {
            changes.isEmpty() -> {
                open?.let { run(main, it) }
                if (parsed.ignored.isNotEmpty()) main.toast(t("تُرك من الأمر ما لم يُفهم"))
            }
            parsed.level == Commands.Level.LOOK && parsed.ignored.isEmpty() && !parsed.newer -> applyLook(main, changes, open)
            else -> confirm(main, parsed, changes, open)
        }
    }

    // ---- Places ----

    fun run(main: MainActivity, a: Action.Open) {
        when (a.target) {
            "home" -> main.goHome()
            "quran" -> a.sura?.let { main.openSura(it - 1) } ?: main.openQuran()
            "kahf" -> main.openKahf()
            "wird" -> main.openFrom(MainActivity.TAB_WIRD)
            "khatma" -> main.openFrom(MainActivity.TAB_PLAN)
            "hifz" -> main.openFrom(MainActivity.TAB_HIFZ)
            "adhkar" -> main.openAdhkar()
            "qibla" -> main.openQibla()
            "tasbih" -> main.push(TasbihFragment())
            "sunan" -> main.push(DailySunanFragment())
            "hadith" -> main.openHadith()
            "saved" -> main.openHadith(saved = true)
            "events" -> main.push(EventsFragment())
            "month" -> main.push(MonthTableFragment())
            "mosques" -> main.push(MosquesFragment())
            "prayers" -> main.push(PrayerStatsFragment())
            "widgets" -> main.tourOpenTab(R.id.nav_widgets)
            "gallery" -> main.openGallery()
            "alerts" -> main.tourOpenTab(R.id.nav_alerts)
            "alerts_check" -> main.push(AlertsCheckFragment())
            "settings" -> main.openSettings()
            "city" -> CityPicker.show(main)
            "time_adjust" -> TimeAdjustDialog.showAll(main) { main.onSettingsChanged() }
            "guide" -> main.push(GuideFragment())
        }
    }

    // ---- Looks: at once, with an undo ----

    private fun snapshot(ctx: Context) =
        LOOK_FILES.associateWith { HashMap<String, Any?>(ctx.getSharedPreferences(it, Context.MODE_PRIVATE).all) }

    private fun applyLook(main: MainActivity, changes: List<Action>, open: Action.Open?) {
        val before = snapshot(main)
        changes.forEach { set(main, it) }
        val after = snapshot(main)
        // Only what the command changed is put back, so nothing else done meanwhile is undone.
        val changed = LOOK_FILES.associateWith { f ->
            val b = before.getValue(f)
            val a = after.getValue(f)
            (b.keys + a.keys).filter { b[it] != a[it] }.associateWith { b[it] }
        }.filterValues { it.isNotEmpty() }
        if (changed.isNotEmpty()) pendingUndo = Undo(changed, System.currentTimeMillis())
        open?.let { run(main, it) }
        refreshLook(main)
    }

    /** After a look changed: the theme, every widget, the watch, and the screen made again. */
    private fun refreshLook(main: MainActivity) {
        val night = main.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val system = main.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val theme = AppPrefs.theme(main)
        val mode = when (theme) {
            AppPrefs.THEME_LIGHT -> Configuration.UI_MODE_NIGHT_NO
            AppPrefs.THEME_DARK -> Configuration.UI_MODE_NIGHT_YES
            else -> system
        }
        PrayerWidgetProvider.updateAll(main)
        WearLink.push(main)
        AdhanApp.applyTheme(theme)
        // A new light/dark mode makes the screen again by itself; anything else needs it here.
        if (mode == night) main.recreate()
    }

    /** Called when the main screen is ready: offers to undo a look applied just before. */
    fun offerUndo(main: MainActivity) {
        val undo = pendingUndo ?: return
        pendingUndo = null
        if (System.currentTimeMillis() - undo.at > 60_000) return
        main.showBar(t("تم تطبيق الشكل من مساعدك"), t("تراجع"), 10_000) {
            undo.changed.forEach { (file, values) ->
                val e = main.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
                values.forEach { (k, v) -> put(e, k, v) }
                e.apply()
            }
            L.setDigits(main, L.digitsChoice(main))  // the digits are kept in memory too
            refreshLook(main)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(e: android.content.SharedPreferences.Editor, k: String, v: Any?) {
        when (v) {
            null -> e.remove(k)
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v)
            is String -> e.putString(k, v)
            is Set<*> -> e.putStringSet(k, v as Set<String>)
        }
    }

    // ---- Everything else: listed, then «طبّق» ----

    private fun confirm(main: MainActivity, parsed: Commands.Parsed, changes: List<Action>, open: Action.Open?) {
        val ctx = main
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val onSurface = ContextCompat.getColor(ctx, R.color.on_surface)
        val variant = ContextCompat.getColor(ctx, R.color.on_surface_variant)
        val error = com.google.android.material.color.MaterialColors.getColor(
            ctx, androidx.appcompat.R.attr.colorError, android.graphics.Color.RED,
        )
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(4), dp(24), dp(8))
        }
        fun line(text: String, color: Int = onSurface, style: Int = R.style.Text_BodyMedium, top: Int = 6) =
            body.addView(TextView(ctx).apply {
                this.text = text
                setTextAppearance(style)
                setTextColor(color)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) })

        line(t("سيتم:"), variant, R.style.Text_LabelLarge, 0)
        changes.forEach { line("• " + Commands.describe(ctx, it)) }
        open?.let { line("• " + Commands.describe(ctx, it)) }

        if (changes.any(Commands::silencesAdhan)) {
            // Error = a thin error-colour line at the start side (DESIGN.md).
            body.addView(TextView(ctx).apply {
                text = t("انتبه: هذا الأمر يوقف أذانًا، فلن يُنبَّه له.")
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(onSurface)
                setPaddingRelative(dp(10), dp(4), 0, dp(4))
                background = StartLine(error, dp(2).toFloat())
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        }

        Commands.timesBeforeAfter(ctx, changes)?.let { (before, after) -> timesTable(ctx, body, before, after, ::dp) }

        if (parsed.ignored.isNotEmpty()) {
            line(t("لم يُفهم ولن يُطبَّق:"), variant, R.style.Text_LabelLarge, 14)
            line(parsed.ignored.joinToString("  ·  "), variant, R.style.Text_BodySmall, 2).also {
                (body.getChildAt(body.childCount - 1) as TextView).textDirection = View.TEXT_DIRECTION_LTR
            }
        }
        if (parsed.newer) line(t("هذا الأمر لإصدار أحدث من مِئذنة؛ حدّث التطبيق ليُفهم كله."), variant, R.style.Text_BodySmall, 10)

        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("أمر من مساعدك"))
            .setView(ScrollView(ctx).apply { addView(body) })
            .setPositiveButton(t("طبّق")) { _, _ -> applyAll(main, changes, open) }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    /** Today's times before → after; the ones that move are drawn stronger. */
    private fun timesTable(ctx: MainActivity, body: LinearLayout, before: LongArray, after: LongArray, dp: (Int) -> Int) {
        val onSurface = ContextCompat.getColor(ctx, R.color.on_surface)
        val variant = ContextCompat.getColor(ctx, R.color.on_surface_variant)
        val teal = ContextCompat.getColor(ctx, R.color.zellige)
        body.addView(TextView(ctx).apply {
            text = t("مواقيت اليوم قبل التغيير وبعده")
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(variant)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        val today = PrayerRepo.today(ctx)
        for (i in 0..5) {
            val moved = PrayerRepo.formatTime(ctx, before[i]) != PrayerRepo.formatTime(ctx, after[i])
            body.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(3), 0, dp(3))
                fun cell(text: String, weight: Float, color: Int, bold: Boolean) = addView(TextView(ctx).apply {
                    this.text = text
                    setTextAppearance(R.style.Text_BodyMedium)
                    setTextColor(color)
                    if (bold) setTypeface(typeface, Typeface.BOLD)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight))
                cell(PrayerRepo.name(i, today), 1.2f, onSurface, false)
                cell(PrayerRepo.formatTime(ctx, before[i], withAmPm = true), 1f, variant, false)
                cell("←", 0.4f, variant, false)
                cell(PrayerRepo.formatTime(ctx, after[i], withAmPm = true), 1f, if (moved) teal else onSurface, moved)
            })
        }
    }

    private fun applyAll(main: MainActivity, changes: List<Action>, open: Action.Open?) {
        val ctx = main
        // The language restarts the app: it goes last, after everything else is saved.
        val language = changes.filterIsInstance<Action.Language>().lastOrNull()
        val rest = changes.filter { it !is Action.Language }
        // The place first: the user's minutes and the method are then set for the new city.
        val ordered = rest.sortedBy { when (it) { is Action.CityName -> 0; is Action.Method -> 1; is Action.HijriOffset -> 2; else -> 3 } }
        val skipped = mutableListOf<String>()
        ordered.forEach { if (!set(main, it)) skipped += Commands.describe(ctx, it) }

        if (rest.any { it.level == Commands.Level.ALERT }) {
            AlertScheduler.scheduleNext(ctx)
            // Something switched on: Android must let the app notify.
            if (rest.any(::turnsOn)) main.requestNotifications { ok -> if (!ok) main.toast(t("لازم تسمح للتطبيق بالإشعارات")) }
        }
        if (rest.any { it.level == Commands.Level.TIMES }) {
            main.onSettingsChanged()
            WearLink.push(ctx)
        }
        if (skipped.isNotEmpty()) {
            MaterialAlertDialogBuilder(ctx)
                .setTitle(t("لم يُطبَّق كل الأمر"))
                .setMessage(t("هذه خارج المسموح اليوم فتُركت:") + "\n" + skipped.joinToString("\n") { "• $it" })
                .setPositiveButton(t("حسنًا"), null)
                .show()
        }
        open?.let { run(main, it) }
        if (language != null) {
            main.changeLanguage(language.choice)
        } else if (rest.any { it.level == Commands.Level.LOOK }) {
            refreshLook(main)
        } else {
            main.refreshShown()
        }
    }

    private fun turnsOn(a: Action) = when (a) {
        is Action.AdhanAll -> a.on
        is Action.AdhanPrayer -> a.on
        is Action.Reminders -> a.on
        is Action.Reminder -> a.minutes != null
        is Action.Iqama -> a.on
        is Action.End -> a.minutes != null
        is Action.Check -> a.minutes != null
        else -> false
    }

    /** Saves one change. False when it could not be (a city not found, minutes out of today's range). */
    private fun set(main: MainActivity, a: Action): Boolean {
        val ctx: Context = main
        when (a) {
            is Action.Open -> Unit
            is Action.Theme -> AppPrefs.setTheme(ctx, a.mode)
            is Action.LightStyle -> AppPrefs.setLightStyle(ctx, a.value)
            is Action.DarkStyle -> AppPrefs.setDarkStyle(ctx, a.value)
            is Action.Font -> AppFonts.setKey(ctx, a.value)
            is Action.Digits -> {
                L.setDigits(ctx, if (a.arabic) L.DIGITS_ARABIC else L.DIGITS_LATIN)
                // Every widget follows the choice too, as in the settings.
                val w = if (a.arabic) WidgetStyle.DIGITS_ARABIC else WidgetStyle.DIGITS_LATIN
                PrayerWidgetProvider.ids(ctx).forEach { id -> WidgetStyle.load(ctx, id).apply { digits = w }.save(ctx, id) }
            }
            is Action.Clock -> AppPrefs.setUse24h(ctx, a.h24)
            is Action.Today -> AppPrefs.setTodayStyle(ctx, a.style)
            is Action.Cards -> AppPrefs.setTodayColor(ctx, a.value)
            is Action.Language -> Unit  // applied last, by [applyAll]

            is Action.AdhanAll -> AlertPrefs.setEnabled(ctx, a.on)
            is Action.AdhanPrayer -> AlertPrefs.setPrayerOn(ctx, a.prayer, a.on)
            is Action.Sound -> {
                val label = AlertPrefs.BUILTINS.firstOrNull { it.key == a.builtin }?.label
                AlertPrefs.setSound(ctx, a.slot, a.type, a.builtin, label)
            }
            is Action.Length -> AlertPrefs.setAdhanLength(ctx, a.slot, if (a.full) AlertPrefs.LENGTH_FULL else AlertPrefs.LENGTH_SHORT)
            is Action.Reminders -> AlertPrefs.setRemindersEnabled(ctx, a.on)
            is Action.Reminder -> a.minutes?.let { AlertPrefs.setReminderMinutes(ctx, a.prayer, it) }
                ?: AlertPrefs.setReminderOn(ctx, a.prayer, false)
            is Action.Iqama -> AlertPrefs.setIqamaAlert(ctx, a.on)
            is Action.IqamaMinutes -> IqamaPrefs.setMinutes(ctx, a.prayer, a.minutes)
            is Action.Vibrate -> AlertPrefs.setVibrate(ctx, a.on)
            is Action.End -> {
                a.minutes?.let { PrayerCheck.setEndMinutes(ctx, it) }
                PrayerCheck.setEndOn(ctx, a.minutes != null)
            }
            is Action.Check -> {
                a.minutes?.let { PrayerCheck.setMinutes(ctx, it) }
                PrayerCheck.setOn(ctx, a.minutes != null)
            }

            is Action.CityName -> {
                val city = Commands.findCity(a.value) ?: return false
                main.setCity(city)
            }
            is Action.Method -> CalcPrefs.setChosen(ctx, a.method)
            is Action.HijriOffset -> Hijri.setOffset(ctx, a.days)
            is Action.Adjust -> {
                // Each time stays a minute short of its neighbours, as in «تعديل الأوقات».
                if (a.minutes !in TimeAdjust.range(ctx, a.prayer)) return false
                TimeAdjust.set(ctx, a.prayer, a.minutes)
            }
        }
        return true
    }

    private fun nothingUnderstood(main: MainActivity, parsed: Commands.Parsed) {
        val msg = buildString {
            append(t("ما فيه شيء في هذا الأمر تقدر مِئذنة تطبّقه."))
            if (parsed.ignored.isNotEmpty()) append("\n\n").append(parsed.ignored.joinToString("  ·  "))
            if (parsed.newer) append("\n\n").append(t("هذا الأمر لإصدار أحدث من مِئذنة؛ حدّث التطبيق ليُفهم كله."))
        }
        MaterialAlertDialogBuilder(main)
            .setTitle(t("أمر من مساعدك"))
            .setMessage(msg)
            .setPositiveButton(t("حسنًا"), null)
            .show()
    }

    /** A thin line along the start side (right in RTL), the app's error mark. */
    private class StartLine(private val color: Int, private val width: Float) : android.graphics.drawable.Drawable() {
        private val paint = android.graphics.Paint().apply { this.color = this@StartLine.color }
        override fun draw(canvas: android.graphics.Canvas) {
            val b = bounds
            val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
            if (rtl) canvas.drawRect(b.right - width, b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
            else canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.left + width, b.bottom.toFloat(), paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}
