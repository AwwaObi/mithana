package com.adhan.widget

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
        val checks = checks(ctx)
        val problems = checks.count { it.ok == false }
        group(if (problems == 0) t("كل شيء جاهز للأذان ✓") else t("يحتاج انتباهك: {0}", L.digits(problems.toString()))) {
            checks.forEach { c ->
                val mark = when (c.ok) {
                    true -> "✓ "
                    false -> "⚠ "
                    null -> "ⓘ "
                }
                row(c.icon, c.title, mark + c.summary, chevron = c.fix != null) { c.fix?.invoke() }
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
                row(
                    if (ok) R.drawable.ic_list_check else R.drawable.ic_info,
                    "${PrayerRepo.name(e.index, day)} · $dayText · ${PrayerRepo.formatTime(ctx, e.due, true)}",
                    AdhanLog.describe(e.how) + late,
                    chevron = false,
                ) {}
            }
            if (log.isNotEmpty()) {
                row(R.drawable.ic_close, t("مسح السجل"), null, chevron = false) {
                    AdhanLog.clear(ctx)
                    refresh()
                }
            }
        }
    }

    private fun checks(ctx: Context): List<Check> = buildList {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val notify = Notifier.canNotify(ctx)
        add(Check(
            R.drawable.ic_bell_ring, t("الإشعارات"), notify,
            if (notify) t("مسموحة") else t("موقوفة للتطبيق، فلن يصلك أذان ولا تذكير"),
            if (notify) null else ::openNotificationSettings,
        ))
        if (Build.VERSION.SDK_INT >= 26 && notify) {
            Notifier.ensureChannels(ctx)
            val channel = nm.getNotificationChannel(Notifier.CH_ADHAN)
            val on = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
            add(Check(
                R.drawable.ic_nav_alerts, t("قناة الأذان"), on,
                if (on) t("مفعّلة") else t("قناة «الأذان» موقوفة في إعدادات إشعارات التطبيق"),
                if (on) null else ::openNotificationSettings,
            ))
        }
        val exact = UpdateScheduler.canExact(ctx)
        add(Check(
            R.drawable.ic_timer, t("التنبيهات الدقيقة"), exact,
            if (exact) t("مسموحة: يؤذّن في الدقيقة نفسها") else t("غير مسموحة: قد يتأخر الأذان حتى ساعة"),
            if (exact) null else {
                { open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }
            },
        ))
        val battery = !UpdateScheduler.batteryRestricted(ctx)
        add(Check(
            R.drawable.ic_battery, t("تحسين البطارية"), battery,
            if (battery) t("موقوف للتطبيق") else t("مفعّل: قد يؤخّر الجوال الأذان أو يتخطاه"),
            if (battery) null else ::openBatterySettings,
        ))
        if (Build.VERSION.SDK_INT >= 28) {
            val restricted = ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted
            if (restricted) add(Check(
                R.drawable.ic_shield, t("تقييد العمل في الخلفية"), false,
                t("الجوال يمنع التطبيق من العمل في الخلفية، فلن يؤذّن"), ::openAppDetails,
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
            ) { open(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)) })
        }
        if (AlertPrefs.respectSilent(ctx) && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            add(Check(
                R.drawable.ic_bell_off, t("الجوال على الصامت"), null,
                t("اخترت أن يحترم الأذان وضع الصامت، فسيصل إشعاراً بلا صوت"), null,
            ))
        }
        if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
            add(Check(
                R.drawable.ic_info, t("جوالات سامسونج"), null,
                t("تأكد أن «مِئذنة» ليست في «التطبيقات النائمة» في العناية بالجهاز ← البطارية ← حدود الاستخدام في الخلفية"),
                ::openAppDetails,
            ))
        }
    }

    private fun openNotificationSettings() {
        val ctx = requireContext()
        open(
            if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
        )
    }

    private fun openAppDetails() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${requireContext().packageName}")))
    }

    companion object {
        /** How many problems the check finds, for the row that opens it. */
        fun problems(ctx: Context): Int {
            var n = 0
            if (!Notifier.canNotify(ctx)) n++
            if (!UpdateScheduler.canExact(ctx)) n++
            if (UpdateScheduler.batteryRestricted(ctx)) n++
            val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) n++
            if (ctx.getSystemService(NotificationManager::class.java).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE) n++
            if (Build.VERSION.SDK_INT >= 28 && ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted) n++
            return n
        }
    }
}
