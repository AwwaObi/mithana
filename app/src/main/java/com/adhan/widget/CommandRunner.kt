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

    /** The settings files any command may change ([set]). */
    private val COMMAND_FILES = LOOK_FILES + listOf("alerts", "iqama", "time_adjust")

    /**
     * What is left to show once the screen is made again with a new look: the undo ([changed])
     * and the rest of the command ([then]: a dialog or a page shown before that would be lost
     * with the old screen). [from] is that old screen, which must not take it.
     */
    private class Pending(val changed: Map<String, Map<String, Any?>>, val then: (MainActivity) -> Unit, val from: Int, val at: Long)

    @Volatile
    private var pending: Pending? = null

    /** [title]: the confirm's, by where the command came from. */
    fun handle(main: MainActivity, fragment: String, title: String = t("طلب من رابط")) {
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
            parsed.level == Commands.Level.LOOK && parsed.ignored.isEmpty() && !parsed.newer -> {
                pending = Pending(changeLooks(main, changes), { m -> open?.let { run(m, it) } }, System.identityHashCode(main), System.currentTimeMillis())
                refreshLook(main)
            }
            else -> confirm(main, parsed, Commands.plan(main, changes), open, title)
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

    /** Applies [looks]; returns what each setting they changed was before, by its file. */
    private fun changeLooks(main: MainActivity, looks: List<Action>): Map<String, Map<String, Any?>> {
        val before = snapshot(main)
        looks.forEach { set(main, it, null) }
        val after = snapshot(main)
        // Only what the command changed is put back, so nothing else done meanwhile is undone.
        return LOOK_FILES.associateWith { f ->
            val b = before.getValue(f)
            val a = after.getValue(f)
            (b.keys + a.keys).filter { b[it] != a[it] }.associateWith { b[it] }
        }.filterValues { it.isNotEmpty() }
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
        PrayerWidgetProvider.timesChanged(main)  // the khatma page's widget too
        WearLink.push(main)
        AdhanApp.applyTheme(theme)
        // A new light/dark mode makes the screen again by itself; anything else needs it here.
        if (mode == night) main.recreate()
    }

    /** Called when the main screen is ready: the rest of a command that made it again, and the undo of its look. */
    fun afterNewLook(main: MainActivity) {
        val undo = pending ?: return
        if (undo.from == System.identityHashCode(main)) return  // the old screen, about to go
        pending = null
        if (System.currentTimeMillis() - undo.at > 60_000) return
        undo.then(main)
        if (undo.changed.isEmpty()) return
        main.showBar(t("تم تغيير الشكل"), t("تراجع"), 10_000) {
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

    private fun confirm(main: MainActivity, parsed: Commands.Parsed, plan: Commands.Plan, open: Action.Open?, title: String) {
        val ctx = main
        val changes = plan.apply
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
                // By the app's language: a line may start with a name in another script.
                textDirection = View.TEXT_DIRECTION_LOCALE
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) })

        // First, whatever else the link has in it.
        if (plan.silencesAdhan(ctx)) {
            // Error = a thin error-colour line at the start side (DESIGN.md).
            body.addView(TextView(ctx).apply {
                text = t("انتبه: هذا الأمر يوقف أذانًا، فلن يُنبَّه له.")
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(onSurface)
                setPaddingRelative(dp(10), dp(4), 0, dp(4))
                background = StartLine(error, dp(2).toFloat())
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        }
        val nothing = changes.isEmpty() && open == null
        if (!nothing) line(t("سيتم:"), variant, R.style.Text_LabelLarge, 0)
        changes.forEach { line("• " + Commands.describe(ctx, it, plan.city)) }
        open?.let { line("• " + Commands.describe(ctx, it)) }

        plan.unknownCity?.let { name ->
            line(t("«{0}» ليست مدينة واحدة معروفة في قائمة مِئذنة، فلن تتغيّر المدينة ولا المواقيت. اخترها من القائمة.", Commands.shown(name)),
                onSurface, top = 14)
        }
        if (plan.refused.isNotEmpty()) {
            line(t("خارج المسموح اليوم، فلن يُطبَّق:"), variant, R.style.Text_LabelLarge, 14)
            plan.refused.forEach { line("• " + Commands.describe(ctx, it), variant) }
        }

        plan.times?.let { (before, after) -> timesTable(ctx, body, before, after, plan.zone, ::dp) }

        if (parsed.ignored.isNotEmpty()) {
            line(t("لم يُفهم ولن يُطبَّق:"), variant, R.style.Text_LabelLarge, 14)
            line(parsed.ignored.joinToString("  ·  ", transform = Commands::shown), variant, R.style.Text_BodySmall, 2)
            (body.getChildAt(body.childCount - 1) as TextView).textDirection = View.TEXT_DIRECTION_LTR
        }
        if (parsed.newer) line(t("هذا الأمر لإصدار أحدث من مِئذنة؛ حدّث التطبيق ليُفهم كله."), variant, R.style.Text_BodySmall, 10)

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setView(ScrollView(ctx).apply { addView(body) })
        if (nothing) dialog.setPositiveButton(t("حسنًا"), null)
        else dialog.setPositiveButton(t("طبّق")) { _, _ -> applyAll(main, plan, open) }.setNegativeButton(t("إلغاء"), null)
        if (plan.unknownCity != null) dialog.setNeutralButton(t("اختر المدينة")) { _, _ -> CityPicker.show(main) }
        dialog.show()
    }

    /** Today's times before → after; the ones that move are drawn stronger. */
    private fun timesTable(ctx: MainActivity, body: LinearLayout, before: LongArray, after: LongArray, zone: java.time.ZoneId, dp: (Int) -> Int) {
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
            val moved = PrayerRepo.formatTime(ctx, before[i]) != PrayerRepo.formatTime(ctx, after[i], zone)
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
                cell(if (L.rtl) "←" else "→", 0.4f, variant, false)
                cell(PrayerRepo.formatTime(ctx, after[i], zone, withAmPm = true), 1f, if (moved) teal else onSurface, moved)
            })
        }
    }

    private fun applyAll(main: MainActivity, plan: Commands.Plan, open: Action.Open?) {
        val (ons, rest) = plan.apply.filter { it !is Action.Language }.partition { turnsOn(main, it) }
        val (looks, others) = rest.partition { it.level == Commands.Level.LOOK }
        // The place first: the user's minutes and the method are then set for the new city.
        others.sortedBy { when (it) { is Action.CityName -> 0; is Action.Method -> 1; is Action.HijriOffset -> 2; else -> 3 } }
            .forEach { set(main, it, plan.city) }
        if (others.any { it.level == Commands.Level.ALERT }) AlertScheduler.scheduleNext(main)
        // The widgets show the iqama's time too.
        if (others.any { it.level == Commands.Level.TIMES || it is Action.IqamaMinutes }) {
            main.onSettingsChanged()
            WearLink.push(main)
        }
        // Asked for an adhan, its sound or the iqama while «تنبيه الأذان» is off: nothing would be heard.
        val needsAdhan = !AlertPrefs.enabled(main) && plan.apply.none { it is Action.AdhanAll } && plan.apply.any {
            it is Action.AdhanPrayer && it.on || it is Action.Sound && it.type != AlertPrefs.SOUND_SILENT ||
                it is Action.Length || it is Action.Iqama && it.on
        }
        val changed = changeLooks(main, looks)

        val language = plan.apply.filterIsInstance<Action.Language>().lastOrNull()
        if (language != null) {
            // It restarts the app, so it goes last. What needs the user's answer first (the city,
            // a permission) is asked after the restart, as a command of its own.
            val ready = AppPrefs.hasChosenLocation(main) && Notifier.canNotify(main) && UpdateScheduler.canExact(main)
            if (ready) {
                ons.forEach { set(main, it, null) }
                AlertScheduler.scheduleNext(main)
            }
            val left = (if (ready) emptyList() else ons.map { it.key to it.value }) +
                (if (needsAdhan) listOf("adhan" to "on") else emptyList()) +
                listOfNotNull(open?.let { "open" to it.target }, open?.sura?.let { "sura" to it.toString() })
            Backup.flush(main, COMMAND_FILES)  // the restart ends the process at once
            val command = left.takeIf { it.isNotEmpty() }?.joinToString("&", "v=${Commands.VERSION}&") { "${it.first}=${it.second}" }
            main.changeLanguage(language.choice, command) {
                // Not restarted now: what changed still has to show, then the rest.
                val rest = { m: MainActivity ->
                    m.refreshShown()
                    command?.let { handle(m, it) } ?: Unit
                }
                if (changed.isEmpty()) rest(main)
                else {
                    pending = Pending(changed, rest, System.identityHashCode(main), System.currentTimeMillis())
                    refreshLook(main)
                }
            }
            return
        }
        val then = { m: MainActivity -> finishCommand(m, ons, needsAdhan, open) }
        if (looks.isEmpty()) return then(main)
        pending = Pending(changed, then, System.identityHashCode(main), System.currentTimeMillis())
        refreshLook(main)
    }

    /** What may ask the user something, on the screen that stays: the place to open, then the alerts to switch on. */
    private fun finishCommand(main: MainActivity, ons: List<Action>, needsAdhan: Boolean, open: Action.Open?) {
        open?.let { run(main, it) }
        if (ons.isEmpty()) {
            main.refreshShown()
            if (needsAdhan) main.offerAdhan()
            return
        }
        // The same conditions as switching them on in the alerts tab.
        main.turnOnAlert {
            ons.forEach { set(main, it, null) }
            if (needsAdhan) main.offerAdhan()
        }
    }

    /** Switches an alert on, so it needs a city and the permissions (one prayer's adhan only while the adhan is on). */
    private fun turnsOn(ctx: Context, a: Action) = when (a) {
        is Action.AdhanAll -> a.on
        is Action.AdhanPrayer -> a.on && AlertPrefs.enabled(ctx)
        is Action.Reminders -> a.on
        is Action.Reminder -> a.minutes != null
        is Action.Iqama -> a.on
        is Action.End -> a.minutes != null
        is Action.Check -> a.minutes != null
        else -> false
    }

    /** Saves one change; [city] is the place a [Action.CityName] stands for ([Commands.plan] checked everything). */
    private fun set(main: MainActivity, a: Action, city: City?) {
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
                WidgetStyle.followDigits(ctx)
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

            is Action.CityName -> city?.let(main::setCity)
            is Action.Method -> CalcPrefs.setChosen(ctx, a.method)
            is Action.HijriOffset -> Hijri.setOffset(ctx, a.days)
            is Action.Adjust -> TimeAdjust.set(ctx, a.prayer, a.minutes)
        }
    }

    private fun nothingUnderstood(main: MainActivity, parsed: Commands.Parsed) {
        val msg = buildString {
            append(t("ما فيه شيء في هذا الأمر تقدر مِئذنة تطبّقه."))
            if (parsed.ignored.isNotEmpty()) append("\n\n").append(parsed.ignored.joinToString("  ·  ", transform = Commands::shown))
            if (parsed.newer) append("\n\n").append(t("هذا الأمر لإصدار أحدث من مِئذنة؛ حدّث التطبيق ليُفهم كله."))
        }
        MaterialAlertDialogBuilder(main)
            .setTitle(t("طلب من رابط"))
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
