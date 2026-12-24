package com.adhan.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * An optional quiet notification that stays in the shade: the time left to the next prayer, or
 * to the iqama once its adhan has gone. The system ticks the countdown itself; an alarm at each
 * adhan and iqama moves it on to the next one.
 */
object Ongoing {
    const val ACTION_TICK = "com.adhan.widget.ONGOING_TICK"
    private const val CHANNEL = "ongoing"
    private const val ID = 1010

    private fun sp(ctx: Context) = ctx.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    fun on(ctx: Context) = sp(ctx).getBoolean("ongoing", false)
    fun setOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("ongoing", v).apply()

    /** Request codes: the tick, and the inexact one behind it. */
    private const val RC_TICK = 1010
    private const val RC_TICK_BACKUP = 1011

    private fun tick(ctx: Context, code: Int = RC_TICK) = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, AlertReceiver::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * Posts (or removes) the notification and sets the alarm for its next change. Without a chosen
     * city there is none: it would count down to another city's prayer.
     */
    @android.annotation.SuppressLint("MissingPermission")  // checked by Notifier.canNotify
    fun update(ctx: Context) {
        val nm = NotificationManagerCompat.from(ctx)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!on(ctx) || !AppPrefs.hasChosenLocation(ctx) || !Notifier.canNotify(ctx)) {
            nm.cancel(ID)
            am.cancel(tick(ctx))
            am.cancel(tick(ctx, RC_TICK_BACKUP))
            return
        }
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(t("الوقت المتبقي للصلاة"))
                .setDescription(t("إشعار دائم بالعدّ التنازلي للصلاة القادمة أو الإقامة"))
                .setSound(null, null)
                .setVibrationEnabled(false)
                .setShowBadge(false)
                .build(),
        )
        val now = System.currentTimeMillis()
        val window = PrayerRepo.currentIqama(ctx, now)
        val next = PrayerRepo.next(ctx, now)
        val today = PrayerRepo.today(ctx)
        fun time(ms: Long) = L.digits(PrayerRepo.formatTime(ctx, ms, withAmPm = true))
        val target: Long
        val title: String
        val text: String
        if (window != null) {
            target = window.iqama
            title = t("إقامة {0}", PrayerRepo.name(window.index, today))
            text = t("الإقامة {0} · ثم {1} {2}", time(window.iqama), PrayerRepo.name(next.index, next.date), time(next.millis))
        } else {
            target = next.millis
            title = t("{0} {1}", PrayerRepo.name(next.index, next.date), time(next.millis))
            val iqama = PrayerRepo.iqamaMillis(next.index, next.millis, next.date, PrayerRepo.iqamaMinutes(ctx))
            text = if (iqama != null) t("الإقامة {0}", time(iqama)) else t("الصلاة القادمة")
        }
        val open = PendingIntent.getActivity(
            ctx, 1010, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(t("متبقٍ"))
            .setWhen(target)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setDeleteIntent(tick(ctx))
            .build()
        runCatching { nm.notify(ID, n) }
        // On to the next count when this one ends (delivered when the phone wakes, if asleep).
        val at = target + 1_000L
        if (UpdateScheduler.canExact(ctx)) {
            am.setExact(AlarmManager.RTC, at, tick(ctx))
            // Android drops exact alarms with their permission, saying nothing; this one stays, and moves on with each tick.
            if (Build.VERSION.SDK_INT >= 31) am.set(AlarmManager.RTC, at + 60_000L, tick(ctx, RC_TICK_BACKUP))
        } else am.set(AlarmManager.RTC, at, tick(ctx))
    }
}
