package com.adhan.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.os.UserManagerCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * The adhan after a reboot, before the phone is first unlocked (Samsung's nightly auto restart,
 * say). Until then Android lets the app read none of its settings or files, and the reboot cleared
 * its alarms. So each time the alerts are planned (phone unlocked), the next two days' adhans are
 * copied — time, title, line, sound channel — to device-protected storage. After a reboot
 * [LockedBootReceiver] plans them from there and [LockedAlertReceiver] posts each as a notification
 * that plays the adhan's sound. Once the phone is unlocked the normal alarms take over.
 *
 * Both receivers run in their own process (":locked"), so the app itself never starts before
 * unlock with its settings unreadable. A sound file from «أصواتي» or a phone tone can't be read
 * then either: the slot's bundled adhan (or the Makkah adhan) plays instead.
 */
object LockedAlerts {
    private const val WINDOW_MS = 48 * 3_600_000L
    private const val CHANNEL_PREFIX = "adhan_locked_"

    /** [sound]: the channel's sound, set on the notification itself on Android 7 (no channels). */
    data class Item(val at: Long, val title: String, val text: String, val channel: String, val sound: String? = null)

    private fun store(ctx: Context) =
        ctx.createDeviceProtectedStorageContext().getSharedPreferences("locked_alerts", Context.MODE_PRIVATE)

    fun unlocked(ctx: Context) = UserManagerCompat.isUserUnlocked(ctx)

    /**
     * When each adhan already given here before unlock was due (ms). Once unlocked, the normal
     * alarms count them as given ([AlertPlan.withLocked]): an adhan is never sounded twice.
     */
    fun given(ctx: Context): Set<Long> = runCatching {
        // Not one still ahead: the clock was forward when it was given, and is right again.
        val limit = System.currentTimeMillis() + AlertPlan.LATE_MS
        store(ctx).getStringSet(GIVEN, null)?.mapNotNull { it.toLongOrNull() }?.filter { it <= limit }?.toSet()
    }.getOrNull().orEmpty()

    @android.annotation.SuppressLint("ApplySharedPref")  // on disk at once: this process may end right after
    private fun markGiven(ctx: Context, at: Long, now: Long) {
        // Kept two days, as the normal alarms keep theirs ([AlertPlan.markDone]).
        val keep = given(ctx).filter { it > now - 2 * 86_400_000L } + at
        store(ctx).edit().putStringSet(GIVEN, keep.map { it.toString() }.toSet()).commit()
    }

    private const val GIVEN = "given"
    private const val OWN_QUIET = "own_quiet"

    /**
     * Copies the coming adhans for a reboot before unlock; called whenever the alerts are planned.
     * Also drops the before-unlock alarm, now that the normal one is set.
     */
    fun save(ctx: Context, events: List<AlertScheduler.Event>, now: Long = System.currentTimeMillis()) {
        if (!unlocked(ctx)) return
        runCatching { (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(ctx, 0L)) }
        val zone = AppPrefs.location(ctx).zoneId
        val place = AppPrefs.location(ctx).name
        val used = HashSet<String>()
        val arr = JSONArray()
        // Each prayer's channel once, not once an adhan (every one is several calls to the system).
        // With sound even when only the watch alerts: before unlock it can't be asked whether it will.
        Notifier.ensureChannels(ctx)
        val channels = HashMap<Int, String>()
        events.filter { AlertPlan.isAdhan(it) && it.at > now && it.at < now + WINDOW_MS }
            .forEach { e ->
                val date = java.time.Instant.ofEpochMilli(e.at).atZone(zone).toLocalDate()
                val channel = channels.getOrPut(e.index) { soundChannel(ctx, e.index) }
                used += channel
                val o = JSONObject()
                    .put("at", e.at)
                    .put("title", Notifier.adhanTitle(e.index, date))
                    .put("text", "$place · ${PrayerRepo.formatTime(ctx, e.at, true)}")
                    .put("channel", channel)
                if (channel != Notifier.CH_ADHAN) soundUri(ctx, e.index)?.let { o.put("sound", it.toString()) }
                arr.put(o)
            }
        // Channels made for sounds no adhan uses any more.
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = NotificationManagerCompat.from(ctx)
            nm.notificationChannels.filter { it.id.startsWith(CHANNEL_PREFIX) && it.id !in used }
                .forEach { nm.deleteNotificationChannel(it.id) }
        }
        val ringer = (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode
        store(ctx).edit()
            .putString("items", arr.toString())
            // The ringer the app itself set, going on now: not the user's silent mode after a reboot either.
            .putInt(OWN_QUIET, if (Silencer.isOwnQuiet(ctx, ringer)) ringer else -1)
            .putBoolean("respectSilent", AlertPrefs.respectSilent(ctx))
            .putBoolean("localOnly", WearLink.adhanStaysHere(ctx))
            .apply()
    }

    /**
     * A channel that plays prayer [index]'s adhan, readable before unlock (a bundled recording or
     * the chime), or the silent adhan channel when no sound is chosen.
     */
    private fun soundChannel(ctx: Context, index: Int): String {
        val uri = soundUri(ctx, index) ?: return Notifier.CH_ADHAN
        val id = CHANNEL_PREFIX + Integer.toHexString(uri.toString().hashCode())
        NotificationManagerCompat.from(ctx).createNotificationChannel(
            NotificationChannelCompat.Builder(id, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(t("الأذان بعد إعادة التشغيل"))
                .setSound(
                    uri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build(),
        )
        return id
    }

    /** The sound of [soundChannel], readable before unlock; null = no sound chosen. */
    private fun soundUri(ctx: Context, index: Int): Uri? {
        val chosen = AlertPrefs.soundUriFor(ctx, index) ?: return null
        return chosen.takeIf { it.scheme == "android.resource" } ?: AlertPrefs.builtinUri(ctx, AlertPrefs.BUILTINS[0])
    }

    fun items(ctx: Context): List<Item> = runCatching {
        val arr = JSONArray(store(ctx).getString("items", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Item(o.getLong("at"), o.getString("title"), o.getString("text"), o.getString("channel"), o.optString("sound").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    private fun pending(ctx: Context, at: Long) = PendingIntent.getBroadcast(
        ctx, 11,
        Intent(ctx, LockedAlertReceiver::class.java).putExtra("at", at),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Before unlock: the alarm for the next copied adhan. */
    fun scheduleNext(ctx: Context, now: Long = System.currentTimeMillis()) {
        val next = items(ctx).filter { it.at > now + 1_000 }.minByOrNull { it.at } ?: return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(ctx, next.at)
        if (UpdateScheduler.canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
    }

    /** Before unlock: the adhan whose time came while the phone was starting, if still in time and not given. */
    fun deliverMissed(ctx: Context, now: Long = System.currentTimeMillis()) {
        val given = given(ctx)
        items(ctx).filter { it.at <= now + 1_000 && now - it.at < AlertPlan.LATE_MS && it.at !in given }
            .maxByOrNull { it.at }?.let { deliver(ctx, it.at, now) }
    }

    /** Before unlock: the adhan due at [at] (not if over [AlertPlan.LATE_MS] late). */
    fun deliver(ctx: Context, at: Long, now: Long = System.currentTimeMillis()) {
        val item = items(ctx).firstOrNull { it.at == at } ?: return
        if (now - item.at >= AlertPlan.LATE_MS) return
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val inCall = audio.mode in setOf(AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION, AudioManager.MODE_RINGTONE)
        val silentMode = store(ctx).getBoolean("respectSilent", true) && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL &&
            audio.ringerMode != store(ctx).getInt(OWN_QUIET, -1)
        val channel = if (inCall || silentMode) Notifier.CH_ADHAN else item.channel
        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setColor(ContextCompat.getColor(ctx, R.color.notify_gold))
            .setContentTitle(item.title)
            .setContentText(item.text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(item.at)
            .setShowWhen(true)
            .setLocalOnly(store(ctx).getBoolean("localOnly", false))
            .setAutoCancel(true)
            .setTimeoutAfter(Notifier.untilHourAfter(item.at, now))
        // Android 7 has no channels: the sound goes on the notification itself.
        if (Build.VERSION.SDK_INT < 26 && channel != Notifier.CH_ADHAN && item.sound != null) {
            @Suppress("DEPRECATION")
            b.setSound(Uri.parse(item.sound), AudioManager.STREAM_ALARM)
        }
        Notifier.post(ctx, Notifier.ID_ADHAN, b.build())
        markGiven(ctx, item.at, now)
    }
}

/** The phone started and is still locked: the copied adhans are planned (see [LockedAlerts]). */
class LockedBootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        // Already unlocked: BOOT_COMPLETED plans the normal alarms.
        if (LockedAlerts.unlocked(ctx)) return
        val now = System.currentTimeMillis()
        try {
            LockedAlerts.deliverMissed(ctx, now)
        } finally {
            LockedAlerts.scheduleNext(ctx, now)
        }
    }
}

/** A copied adhan is due, before unlock; once unlocked the normal alarm sounds it instead. */
class LockedAlertReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (LockedAlerts.unlocked(ctx)) return
        try {
            LockedAlerts.deliver(ctx, intent.getLongExtra("at", 0L))
        } finally {
            LockedAlerts.scheduleNext(ctx)
        }
    }
}
