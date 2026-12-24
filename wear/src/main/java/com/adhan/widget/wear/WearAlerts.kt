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
import com.adhan.widget.WatchPlan

/**
 * One alarm at the next moment that matters, a prayer or another alert ([WatchPlan]): it gives the
 * alerts due then, refreshes the tile and complication and sets the next one.
 */
object WearAlerts {
    /** A channel's vibration is fixed once made, so each strength has its own (the regular one is the first's). */
    private val ADHAN_CHANNELS = listOf("adhan_vibrate_light", "adhan_vibrate", "adhan_vibrate_strong")
    private val EXTRA_CHANNELS = listOf("extra_vibrate_light", "extra_vibrate", "extra_vibrate_strong")
    private const val ACTION = "com.adhan.widget.wear.PRAYER"
    private val ADHAN_PATTERNS = listOf(
        longArrayOf(0, 200, 200, 200),
        longArrayOf(0, 500, 300, 500, 300, 800),
        longArrayOf(0, 1000, 250, 1000, 250, 1000, 250, 1500),
    )
    private val EXTRA_PATTERNS = listOf(longArrayOf(0, 150), longArrayOf(0, 300, 200, 300), longArrayOf(0, 600, 200, 600, 200, 600))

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
        val ready = canAlert(ctx) && canExact(ctx) && WearSettings.synced(ctx)
        val sp = WearSettings.sp(ctx)
        val told = "$ready,extras"
        if (sp.getString("told", null) == told) return
        runCatching {
            val req = com.google.android.gms.wearable.PutDataMapRequest.create("/mithana/watch")
            req.dataMap.putBoolean("ready", ready)
            req.dataMap.putBoolean("asks", true)  // this version answers the phone's question ([willAlert])
            req.dataMap.putBoolean("extras", true)  // and gives the reminders and iqama alerts itself
            com.google.android.gms.wearable.Wearable.getDataClient(ctx).putDataItem(req.asPutDataRequest().setUrgent())
                .addOnSuccessListener { sp.edit().putString("told", told).apply() }
        }
    }

    /** The phone was last told this watch alerts on time, so it keeps its own notification to itself. */
    fun toldReady(ctx: Context) = WearSettings.sp(ctx).getString("told", null)?.startsWith("true") == true

    /** The alert would show here: notifications allowed and not turned off. */
    fun canAlert(ctx: Context) = canNotify(ctx) && channelOn(ctx)

    /**
     * Whether the adhan of prayer [index] will be felt here now, asked by the phone when the alert
     * is the watch's alone: not while the watch is on its charger or in do-not-disturb.
     */
    fun willAlert(ctx: Context, index: Int): Boolean {
        if (!WearSettings.alertOn(ctx, index) || !canAlert(ctx) || !canExact(ctx)) return false
        val filter = ctx.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        if (filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return false
        return !ctx.getSystemService(android.os.BatteryManager::class.java).isCharging
    }

    /** Notifications not turned off for the app, nor the adhan's channel (not made yet: it starts on). */
    private fun channelOn(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return false
        return (nm.getNotificationChannel(ADHAN_CHANNELS[WearSettings.strength(ctx)])?.importance ?: NotificationManager.IMPORTANCE_HIGH) != NotificationManager.IMPORTANCE_NONE
    }

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || (ctx.getSystemService(AlarmManager::class.java)).canScheduleExactAlarms()

    /** Every alert from yesterday's to tomorrow's, as chosen now. */
    fun events(ctx: Context, now: Long): List<WatchPlan.Event> =
        WatchPlan.events(DayTimes.days(now, WearSettings.place(ctx)), WearSettings.choices(ctx))

    fun scheduleNext(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val events = events(ctx, now)
        // The clock was ahead and is right again: what was given under the false time is open again.
        val given = WearSettings.sp(ctx).getStringSet("given", null).orEmpty()
        WatchPlan.withoutFuture(given, now).let { if (it.size != given.size) WearSettings.sp(ctx).edit().putStringSet("given", it).apply() }
        // The alarm still set, whose time has come but which hasn't arrived (held back, or cleared by
        // a restart): replacing it with the next one would lose its alerts. It goes off at once
        // instead, from its own time.
        val pendingAt = WearSettings.sp(ctx).getLong(ALARM_AT, 0L)
        val overdue = pendingAt in 1..now && due(ctx, events, pendingAt, now).isNotEmpty()
        // Every prayer (the tile and complication move on at it), and the other alerts between them.
        val prayer = DayTimes.upcoming(now, WearSettings.place(ctx)).firstOrNull()?.second
        val alert = events.firstOrNull { it.at > now }?.at
        val next = if (overdue) pendingAt else listOfNotNull(prayer, alert).minOrNull()
        WearSettings.sp(ctx).edit().putLong(ALARM_AT, next ?: 0L).apply()
        val intent = Intent(ctx, PrayerAlarmReceiver::class.java).setAction(ACTION)
        if (next != null) intent.putExtra("at", next)
        fun pending(code: Int) =
            PendingIntent.getBroadcast(ctx, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pi = pending(1)
        val backup = pending(2)
        if (next == null) {
            am.cancel(pi)
            return am.cancel(backup)
        }
        // Taking the exact-alarm permission away also removes its alarms, and tells no one. This
        // inexact one stays: it alerts for the prayer, tells the phone and sets the next. Normally
        // the exact one comes first and moves it on.
        val time = maxOf(next, now)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time + BACKUP_MS, backup)
        when {
            // Wear OS 3 lets an app wake a dozing watch once in nine minutes: an alert would hold back
            // the one just after it. An alarm-clock alarm has no such limit (as on the phone).
            Build.VERSION.SDK_INT < 31 && events.any { it.at == next } && time - now < DOZE_GAP_MS -> am.setAlarmClock(
                AlarmManager.AlarmClockInfo(
                    time, PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
                ),
                pi,
            )
            // Exact only when an alert depends on it; the tile and complication have their own timelines.
            WearSettings.anyAlert(ctx) && canExact(ctx) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
            else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        }
    }

    private const val BACKUP_MS = 60_000L
    private const val DOZE_GAP_MS = 10 * 60_000L

    /** The time the alarm now set is for, until its alerts are taken ([takeDue]). */
    private const val ALARM_AT = "alarm_at"

    private fun due(ctx: Context, events: List<WatchPlan.Event>, from: Long, now: Long): List<WatchPlan.Event> {
        val sp = WearSettings.sp(ctx)
        return WatchPlan.due(events, from, now, sp.getStringSet("given", null).orEmpty(), sp.getLong(WearSettings.PLACE_CHANGED, 0L))
    }

    /**
     * The alerts due now for an alarm set for [at], each given once: the exact alarm and its
     * backup, or one that comes late, never repeat it.
     */
    fun takeDue(ctx: Context, at: Long): List<WatchPlan.Event> {
        val now = System.currentTimeMillis()
        val sp = WearSettings.sp(ctx)
        val done = sp.getStringSet("given", null).orEmpty()
        // An alarm can come a moment before its own time by the clock.
        val due = due(ctx, events(ctx, now), at, maxOf(now, at))
        sp.edit().remove(ALARM_AT).apply()  // settled, what it gives and what it leaves out
        if (due.isNotEmpty()) {
            val kept = done.filter { kotlin.math.abs(now - (it.substringAfterLast('|').toLongOrNull() ?: 0L)) < 2 * 86_400_000L }
            sp.edit().putStringSet("given", kept.toSet() + due.map { it.key }).apply()
        }
        return due
    }

    /** The channel for the strength chosen now; the other strengths' are removed. */
    private fun channel(ctx: Context, extra: Boolean): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val strength = WearSettings.strength(ctx)
        val ids = if (extra) EXTRA_CHANNELS else ADHAN_CHANNELS
        val ch = NotificationChannel(
            ids[strength], ctx.getString(if (extra) R.string.channel_extra else R.string.channel_adhan), NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            if (!extra) description = ctx.getString(R.string.channel_adhan_desc)
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = pattern(strength, extra)
        }
        nm.createNotificationChannel(ch)
        ids.filter { it != ids[strength] && nm.getNotificationChannel(it) != null }.forEach { nm.deleteNotificationChannel(it) }
        return ids[strength]
    }

    private fun pattern(strength: Int, extra: Boolean) = (if (extra) EXTRA_PATTERNS else ADHAN_PATTERNS)[strength]

    /** The adhan's vibration once, to feel a strength being chosen. */
    fun feel(ctx: Context) {
        channel(ctx, extra = false)
        ctx.getSystemService(android.os.Vibrator::class.java)
            ?.vibrate(android.os.VibrationEffect.createWaveform(pattern(WearSettings.strength(ctx), extra = false), -1))
    }

    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** The adhan alert as it will come, marked as a test. */
    fun test(ctx: Context) {
        val day = DayTimes.at(System.currentTimeMillis(), WearSettings.place(ctx))
        notify(ctx, WatchPlan.Event(day.times[day.next], WatchPlan.Type.ADHAN, day.next, day.times[day.next], day.date), test = true)
    }

    fun notify(ctx: Context, e: WatchPlan.Event, test: Boolean = false) {
        if (!canAlert(ctx)) return
        val now = System.currentTimeMillis()
        val zone = WearSettings.place(ctx).zone
        val adhan = e.type == WatchPlan.Type.ADHAN
        val title = WearText.alertTitle(ctx, e, now)
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        // A reminder shows the adhan's time; it goes when the adhan comes.
        val shownAt = if (e.type == WatchPlan.Type.REMINDER) e.prayerAt else e.at
        val n = NotificationCompat.Builder(ctx, channel(ctx, extra = !adhan))
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setColor(0xFFE0B84F.toInt())
            .setContentTitle(if (test) ctx.getString(R.string.test_fmt, title) else title)
            .setContentText(WearText.alertText(ctx, e) ?: WearText.timeLine(ctx, shownAt, zone))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(pattern(WearSettings.strength(ctx), extra = !adhan))
            .setWhen(if (test) now else e.at)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setTimeoutAfter(
                when {
                    test -> 5 * 60_000L
                    e.type == WatchPlan.Type.REMINDER -> (e.prayerAt - now).coerceAtLeast(60_000L)
                    else -> 3_600_000L
                },
            )
            .build()
        // An id for each nudge: two can come together (Duha and al-Kahf on Fridays).
        val id = if (e.type == WatchPlan.Type.NUDGE) 1010 + e.id else 1001 + e.type.ordinal
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }
}

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val at = intent.getLongExtra("at", 0L)
        val due = if (at > 0) WearAlerts.takeDue(ctx, at) else emptyList()
        if (due.isNotEmpty()) {
            // The permission just taken away: the phone hears only now ([WearAlerts.refreshAll]), so
            // this alert is still the watch's alone.
            if (WearAlerts.canExact(ctx) || WearAlerts.toldReady(ctx)) due.forEach { WearAlerts.notify(ctx, it) }
            else {
                // Not on time here (as the phone was told): its own notification comes to the
                // watch while it is near, and one from here would double it. Away from the phone,
                // a late alert is better than none; so is one that only the watch gives.
                val pending = goAsync()
                val app = ctx.applicationContext
                val done = java.util.concurrent.atomic.AtomicBoolean(false)
                fun finish(phoneNear: Boolean) {
                    if (!done.compareAndSet(false, true)) return
                    try {
                        due.filter { !phoneNear || !WearSettings.phoneGives(app, it) }.forEach { WearAlerts.notify(app, it) }
                    } finally { pending.finish() }
                }
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ finish(false) }, 4_000)
                runCatching {
                    com.google.android.gms.wearable.Wearable.getNodeClient(app).connectedNodes
                        .addOnSuccessListener { nodes -> finish(nodes.any { it.isNearby }) }
                        .addOnFailureListener { finish(false) }
                }.onFailure { finish(false) }
            }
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
        // The phone doesn't send again what it sent before the update: what it holds that is new here is read now.
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pending = goAsync()
            runCatching { Sync.pull(ctx.applicationContext) { pending.finish() } }.onFailure { pending.finish() }
        }
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            // As written in the manifest (AlarmManager's constant is API 31; the watch app starts at 30).
            Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
