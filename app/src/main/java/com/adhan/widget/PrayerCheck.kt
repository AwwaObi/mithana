package com.adhan.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate

/**
 * An optional nudge a while after each adhan: «هل صلّيت الظهر؟» with a «صلّيت» button that ticks it
 * in the prayer log («صلواتي»). Nothing is shown for a prayer already logged.
 */
object PrayerCheck {
    const val ACTION_ASK = "com.adhan.widget.PRAYER_CHECK"
    const val ACTION_DONE = "com.adhan.widget.PRAYER_DONE"
    private const val CHANNEL = "prayer_check"
    private const val ID = 1020
    private const val AFTER = 30 * 60_000L

    private fun sp(ctx: Context) = ctx.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    fun on(ctx: Context) = sp(ctx).getBoolean("prayer_check", false)
    fun setOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("prayer_check", v).apply()

    private fun pending(ctx: Context, action: String, index: Int = -1, date: LocalDate? = null) = PendingIntent.getBroadcast(
        ctx, 1020 + (if (action == ACTION_DONE) 1 else 0),
        Intent(ctx, AlertReceiver::class.java).setAction(action)
            .putExtra("index", index).putExtra("day", date?.toEpochDay() ?: 0L),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The next nudge: [AFTER] the next adhan (not sunrise). Off: nothing planned. */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!on(ctx)) {
            am.cancel(pending(ctx, ACTION_ASK))
            return
        }
        val now = System.currentTimeMillis()
        // The prayer whose nudge is still ahead: the last adhan if under [AFTER] ago, else the next.
        val today = PrayerRepo.today(ctx)
        val times = PrayerRepo.timesFor(ctx, today)
        val due = PrayerStats.PRAYERS.map { it to times[it] + AFTER }.firstOrNull { it.second > now }
        val (index, at, date) = if (due != null) Triple(due.first, due.second, today) else {
            val next = PrayerRepo.next(ctx, now)
            Triple(next.index, next.millis + AFTER, next.date)
        }
        val pi = pending(ctx, ACTION_ASK, index, date)
        // Not to the second: a little late is fine for this one.
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, pi)
    }

    /** From the alarm: ask about [index] unless it is logged already, then plan the next. */
    @android.annotation.SuppressLint("MissingPermission")  // checked by Notifier.canNotify
    fun ask(ctx: Context, index: Int, day: Long) {
        schedule(ctx)
        if (!on(ctx) || index < 0 || !Notifier.canNotify(ctx)) return
        val date = LocalDate.ofEpochDay(day)
        if (PrayerLog.isChecked(ctx, date, index)) return
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(t("تذكير بتسجيل الصلاة"))
                .setDescription(t("بعد الأذان بنصف ساعة: هل صلّيت؟ مع زر لتسجيلها"))
                .build(),
        )
        val name = PrayerRepo.name(index, date)
        val open = PendingIntent.getActivity(
            ctx, 1022, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setContentTitle(t("هل صلّيت {0}؟", name))
            .setContentText(t("سجّلها في «صلواتي» بضغطة"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, t("صلّيت ✓"), pending(ctx, ACTION_DONE, index, date))
            .build()
        runCatching { nm.notify(ID, n) }
    }

    /** «صلّيت»: logged, widgets refreshed, the nudge gone. */
    fun done(ctx: Context, index: Int, day: Long) {
        val date = LocalDate.ofEpochDay(day)
        if (index >= 0 && !PrayerLog.isChecked(ctx, date, index)) PrayerLog.toggle(ctx, date, index)
        NotificationManagerCompat.from(ctx).cancel(ID)
        PrayerWidgetProvider.updateAllNow(ctx)  // the receiver's background work (goAsync)
    }
}
