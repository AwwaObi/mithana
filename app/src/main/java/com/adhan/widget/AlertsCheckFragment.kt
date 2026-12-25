package com.adhan.widget

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.time.Instant

/**
 * «فحص التنبيهات»: everything on the phone that can hold an adhan back, each with a button to the
 * setting that fixes it, and the last adhans as they actually happened ([AdhanLog]).
 */
class AlertsCheckFragment : GroupedFragment() {
    override val summariesInInfo get() = false
    override val screenTitle = t("فحص التنبيهات")
    override val dense get() = true

    /** One thing that can stop or delay the adhan. [ok] false is a problem, null only a note. */
    class Check(val icon: Int, val title: String, val ok: Boolean?, val summary: String, val fix: (() -> Unit)?)

    override fun refresh() {
        if (view == null) return
        val ctx = requireContext()
        clearGroups()
        val checks = checks(ctx, this)
        val problems = checks.count { it.ok == false }
        group(if (problems == 0) t("كل شيء جاهز للأذان ✓") else t("يحتاج انتباهك: {0}", L.digits(problems.toString()))) {
            checks.forEach { c ->
                mark(row(c.icon, c.title, c.summary, chevron = c.fix != null) { c.fix?.invoke() }, c.ok)
            }
        }

        val log = AdhanLog.entries(ctx)
        group(t("آخر الأذانات")) {
            if (log.isEmpty()) {
                row(R.drawable.ic_history, t("لا يوجد أذان مسجّل بعد"), t("يُسجَّل هنا كل أذان: موعده، ومتى سمح الجوال بتشغيله، وكيف وصل"), chevron = false) {}
            }
            log.take(12).forEach { e ->
                val day = Instant.ofEpochMilli(e.due).atZone(AppPrefs.location(ctx).zoneId).toLocalDate()
                val today = PrayerRepo.today(ctx)
                val dayText = when (day) {
                    today -> t("اليوم")
                    today.minusDays(1) -> t("أمس")
                    else -> L.digits("${day.dayOfMonth}/${day.monthValue}")
                }
                val late = if (e.how != AdhanLog.TOO_LATE && e.lateMinutes >= 2) {
                    " · " + t("تأخّر {0}", AlertPrefs.minutesText(e.lateMinutes.toInt()))
                } else ""
                val ok = e.how == AdhanLog.SOUND && e.lateMinutes < 2
                mark(row(
                    PRAYER_ICONS[e.index.coerceIn(PRAYER_ICONS.indices)],
                    "${PrayerRepo.name(e.index, day)} · $dayText · ${PrayerRepo.formatTime(ctx, e.due, true)}",
                    AdhanLog.describe(e.how) + late,
                    chevron = false,
                ) {}, if (ok) true else if (e.how == AdhanLog.TOO_LATE) false else null)
            }
            if (log.isNotEmpty()) {
                row(R.drawable.ic_close, t("مسح السجل"), null, chevron = false) {
                    AdhanLog.clear(ctx)
                    refresh()
                }
            }
        }
    }

    /** How the row stands, before its line of text: fine (quiet), a problem (the error colour), or a note. */
    private fun mark(row: View, ok: Boolean?) {
        val ctx = requireContext()
        val icon = when (ok) {
            true -> R.drawable.ic_check
            false -> R.drawable.ic_warning
            null -> R.drawable.ic_info
        }
        row.findViewById<TextView>(R.id.summary).apply {
            val sign = ContextCompat.getDrawable(ctx, icon)!!.mutate()
            sign.setTint(ctx.getColor(if (ok == false) R.color.qibla_warn else R.color.on_surface_variant))
            sign.setBounds(0, 0, dp(16), dp(16))
            setCompoundDrawablesRelative(sign, null, null, null)
            compoundDrawablePadding = dp(6)
            // The sign, for a screen reader.
            contentDescription = t("{0}: {1}", if (ok == null) t("ملاحظة") else if (ok) t("سليم") else t("مشكلة"), text)
        }
    }

    companion object {
        /** By the prayer's index, as on the home page. */
        private val PRAYER_ICONS = intArrayOf(
            R.drawable.ic_p_fajr, R.drawable.ic_p_sunrise, R.drawable.ic_p_dhuhr,
            R.drawable.ic_p_asr, R.drawable.ic_p_maghrib, R.drawable.ic_p_isha,
        )

        /** How many problems the check finds, for the row that opens it. */
        fun problems(ctx: Context): Int = checks(ctx, null).count { it.ok == false }

        /** The one list, for the page and the count; [page] null = only counted, nothing to open. */
        private fun checks(ctx: Context, page: AlertsCheckFragment?): List<Check> = buildList {
            val fix = { action: AlertsCheckFragment.() -> Unit -> page?.let { p -> { p.action() } } }
            val enabled = AlertPrefs.enabled(ctx)
            val offFor = (0..5).filter { it != PrayerCalculator.SUNRISE && !AlertPrefs.prayerOn(ctx, it) }
            add(Check(
                R.drawable.ic_nav_alerts, t("تنبيه الأذان"),
                if (!enabled || offFor.size == 5) false else if (offFor.isEmpty()) true else null,
                when {
                    !enabled || offFor.size == 5 -> t("موقوف، فلن يؤذّن")
                    offFor.isEmpty() -> t("مفعّل لكل الصلوات")
                    else -> t("مفعّل، وموقوف لصلاة: {0}", offFor.joinToString(if (L.rtl) "، " else ", ") { PrayerRepo.name(it, PrayerRepo.today(ctx)) })
                },
                if (!enabled) fix { main.turnOnAdhan() } else if (offFor.isEmpty()) null else fix { main.openTab(R.id.nav_alerts) },
            ))
            val city = AppPrefs.hasChosenLocation(ctx)
            add(Check(
                R.drawable.ic_location, t("المدينة"), city,
                if (city) AppPrefs.location(ctx).name else t("لم تختر مدينتك، فالأوقات الآن لمدينة {0}", AppPrefs.location(ctx).name),
                if (city) null else fix { CityPicker.show(main) },
            ))
            if (enabled && !AlertPrefs.soundReadable(ctx)) add(Check(
                R.drawable.ic_volume, t("صوت الأذان"), false,
                t("تعذّر فتح الصوت الذي اخترته، فسيُسمع أذان الحرم المكي بدله. اختر صوتًا آخر"),
                fix { main.openTab(R.id.nav_alerts) },
            ))
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val notify = Notifier.canNotify(ctx)
            add(Check(
                R.drawable.ic_bell_ring, t("الإشعارات"), notify,
                if (notify) t("مسموحة") else t("موقوفة للتطبيق، فلن يصلك أذان ولا تذكير"),
                if (notify) null else fix { main.openNotificationSettings() },
            ))
            if (Build.VERSION.SDK_INT >= 26 && notify) {
                Notifier.ensureChannels(ctx)
                val channel = nm.getNotificationChannel(Notifier.CH_ADHAN)
                val on = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
                add(Check(
                    R.drawable.ic_nav_alerts, t("قناة الأذان"), on,
                    if (on) t("مفعّلة") else t("قناة «الأذان» موقوفة في إعدادات إشعارات التطبيق"),
                    if (on) null else fix { main.openNotificationSettings() },
                ))
            }
            val exact = UpdateScheduler.canExact(ctx)
            add(Check(
                R.drawable.ic_timer, t("التنبيهات الدقيقة"), exact,
                if (exact) t("مسموحة: يؤذّن في الدقيقة نفسها") else t("غير مسموحة: قد يتأخر الأذان حتى ساعة"),
                if (exact) null else fix { open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) },
            ))
            val battery = !UpdateScheduler.batteryRestricted(ctx)
            add(Check(
                R.drawable.ic_battery, t("تحسين البطارية"), battery,
                if (battery) t("موقوف للتطبيق") else t("مفعّل: قد يؤخّر الجوال الأذان أو يتخطاه"),
                if (battery) null else fix { openBatterySettings() },
            ))
            if (Build.VERSION.SDK_INT >= 28) {
                val restricted = ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted
                if (restricted) add(Check(
                    R.drawable.ic_shield, t("تقييد العمل في الخلفية"), false,
                    t("الجوال يمنع التطبيق من العمل في الخلفية، فلن يؤذّن"), fix { openAppDetails() },
                ))
            }
            val volume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            add(Check(
                R.drawable.ic_volume, t("صوت المنبّه"), volume > 0,
                if (volume > 0) t("الأذان يستخدم صوت المنبّه، ومستواه {0} من {1}", L.digits(volume.toString()), L.digits(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM).toString()))
                else t("صوت المنبّه صفر، فلن يُسمع الأذان. ارفعه من أزرار الصوت"),
                null,
            ))
            if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE) {
                add(Check(
                    R.drawable.ic_moon, t("عدم الإزعاج"), false,
                    t("مفعّل بوضع «صمت تام»، فلا يُسمع حتى المنبّه"),
                    fix { open(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)) },
                ))
            }
            if (AlertPrefs.respectSilent(ctx) && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL &&
                !Silencer.isOwnQuiet(ctx, audio.ringerMode)
            ) {
                add(Check(
                    R.drawable.ic_bell_off, t("الجوال على الصامت"), null,
                    t("اخترت أن يحترم الأذان وضع الصامت، فسيصل إشعاراً بلا صوت"), null,
                ))
            }
            if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
                add(Check(
                    R.drawable.ic_info, t("جوالات سامسونج"), null,
                    t("تأكد أن «مِئذنة» ليست في «التطبيقات النائمة» في العناية بالجهاز ← البطارية ← حدود الاستخدام في الخلفية"),
                    fix { openAppDetails() },
                ))
            }
        }
    }

    private fun openAppDetails() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${requireContext().packageName}")))
    }
}
