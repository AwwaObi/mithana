package com.adhan.widget.wear

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.adhan.widget.PrayerCalculator

/**
 * One alarm at each coming prayer: it vibrates the adhan alert when the watch alerts for that
 * prayer, then refreshes the tile and complication and sets the next one.
 */
object WearAlerts {
    private const val CHANNEL = "adhan_vibrate"
    private const val ACTION = "com.adhan.widget.wear.PRAYER"
    private val PATTERN = longArrayOf(0, 500, 300, 500, 300, 800)

    /** Everything that follows the times: the next alarm, the tile and the complication. */
    fun refreshAll(ctx: Context) {
        scheduleNext(ctx)
        runCatching { TileService.getUpdater(ctx).requestUpdate(NextPrayerTile::class.java) }
        runCatching {
            ComplicationDataSourceUpdateRequester.create(ctx, ComponentName(ctx, NextPrayerComplication::class.java)).requestUpdateAll()
        }
        reportReady(ctx)
    }

    /**
     * Tells the phone whether this watch can alert on time: it has the phone's settings,
     * notifications are allowed and not turned off (nor the adhan's channel), exact alarms allowed.
     * Until it can, the phone keeps sending its own adhan notification here.
     */
    fun reportReady(ctx: Context) {
        val ready = canNotify(ctx) && canExact(ctx) && WearSettings.synced(ctx) && channelOn(ctx)
        val sp = WearSettings.sp(ctx)
        if (sp.contains("ready_sent") && sp.getBoolean("ready_sent", false) == ready) return
        runCatching {
            val req = com.google.android.gms.wearable.PutDataMapRequest.create("/mithana/watch")
            req.dataMap.putBoolean("ready", ready)
            com.google.android.gms.wearable.Wearable.getDataClient(ctx).putDataItem(req.asPutDataRequest().setUrgent())
                .addOnSuccessListener { sp.edit().putBoolean("ready_sent", ready).apply() }
        }
    }

    /** Notifications not turned off for the app, nor the adhan's channel (not made yet: it starts on). */
    private fun channelOn(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return false
        return (nm.getNotificationChannel(CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_HIGH) != NotificationManager.IMPORTANCE_NONE
    }

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || (ctx.getSystemService(AlarmManager::class.java)).canScheduleExactAlarms()

    fun scheduleNext(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        // Sunrise has an alarm only when its alert is on (it is never «next» on the tile).
        val withSunrise = WearSettings.alertOn(ctx, PrayerCalculator.SUNRISE)
        val upcoming = DayTimes.upcoming(System.currentTimeMillis(), WearSettings.place(ctx), withSunrise)
        val next = upcoming.firstOrNull()
        val intent = Intent(ctx, PrayerAlarmReceiver::class.java).setAction(ACTION)
        if (next != null) {
            intent.putExtra("index", next.first).putExtra("at", next.second).putExtra("date", next.third.toEpochDay())
                // Far north two times can round to the same minute (Dhuhr and Asr): all of them.
                .putExtra("indices", sameMoment(upcoming))
        }
        val pi = PendingIntent.getBroadcast(ctx, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (next == null) return am.cancel(pi)
        // Exact only when an alert depends on it; the tile and complication have their own timelines.
        if (WearSettings.anyAlert(ctx) && canExact(ctx)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.second, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.second, pi)
        }
    }

    /** The prayers due at the first moment of [upcoming] (in time order), each once. */
    internal fun sameMoment(upcoming: List<Triple<Int, Long, java.time.LocalDate>>): IntArray {
        val at = upcoming.firstOrNull()?.second ?: return IntArray(0)
        return upcoming.takeWhile { it.second == at }.map { it.first }.distinct().toIntArray()
    }

    fun ensureChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, ctx.getString(R.string.channel_adhan), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.channel_adhan_desc)
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = PATTERN
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun notify(ctx: Context, index: Int, at: Long, date: java.time.LocalDate) {
        if (!canNotify(ctx)) return
        ensureChannel(ctx)
        val title = if (index == PrayerCalculator.SUNRISE) ctx.getString(R.string.sunrise_title)
        else ctx.getString(R.string.adhan_title, WearText.name(ctx, index, date))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setColor(0xFFE0B84F.toInt())
            .setContentTitle(title)
            .setContentText(WearText.timeLine(ctx, at, WearSettings.place(ctx).zone))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(PATTERN)
            .setWhen(at)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setTimeoutAfter(3_600_000L)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(1001, n)
    }
}

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val at = intent.getLongExtra("at", 0L)
        // Every prayer due at this minute (an alarm set by an older version: its one prayer); the
        // first whose alert is on gives the alert, so one switched off never hides another.
        val due = intent.getIntArrayExtra("indices")?.takeIf { it.isNotEmpty() } ?: intArrayOf(intent.getIntExtra("index", -1))
        val index = due.firstOrNull { it >= 0 && WearSettings.alertOn(ctx, it) } ?: -1
        // An inexact alarm in doze can come minutes late: still alert, unless it is over half an
        // hour late (watch off, clock changed), when the alert would only confuse.
        val fresh = at > 0 && System.currentTimeMillis() - at < 30 * 60_000L
        // Only once the watch can alert on time (as it told the phone): until then the phone's
        // own notification still comes to the watch, and a second one here would double it.
        if (index >= 0 && fresh && WearAlerts.canExact(ctx)) {
            WearAlerts.notify(ctx, index, at, java.time.LocalDate.ofEpochDay(intent.getLongExtra("date", 0L)))
        }
        WearAlerts.refreshAll(ctx)
    }
}

/** After a restart, an update, or a change of clock or time zone. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        // Only the system's own events (the receiver is exported for them): nothing another app sends.
        if (intent.action !in ACTIONS) return
        WearAlerts.refreshAll(ctx)
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            // As written in the manifest (AlarmManager's constant is API 31; the watch app starts at 30).
            Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
