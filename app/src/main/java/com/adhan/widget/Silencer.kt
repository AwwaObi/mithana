package com.adhan.widget

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Quiets the phone from the adhan until a few minutes after the iqama, then gives it back as it
 * was. Only a ringer mode the app set itself is ever undone: if the user changes it meanwhile,
 * it is left alone. Vibrate needs no permission; full silence needs Do Not Disturb access.
 */
object Silencer {
    const val MODE_VIBRATE = 0
    const val MODE_SILENT = 1
    const val ACTION_UNSILENCE = "com.adhan.widget.UNSILENCE"
    private const val CHANNEL = "silence"
    private const val ID = 1005 // its own: 1004 is the dua's

    private fun sp(ctx: Context) = ctx.getSharedPreferences("silence", Context.MODE_PRIVATE)

    /**
     * The quiet time going on (prev, set, until, index), apart from the settings: it belongs to this
     * phone and the moment, so no backup takes this file. Versions up to 5.4 kept it with the
     * settings: one going on during the update moves here, so it still ends.
     */
    private fun state(ctx: Context): android.content.SharedPreferences {
        val now = ctx.getSharedPreferences("silence_state", Context.MODE_PRIVATE)
        val old = sp(ctx)
        if (old.contains("set")) moveState(old, now)
        return now
    }

    @Synchronized
    @android.annotation.SuppressLint("ApplySharedPref")  // on disk before the old copy goes
    private fun moveState(old: android.content.SharedPreferences, now: android.content.SharedPreferences) {
        if (!old.contains("set")) return  // another thread just did
        if (!now.contains("set")) {
            val e = now.edit().putInt("set", old.getInt("set", -1))
                .putInt("prev", old.getInt("prev", AudioManager.RINGER_MODE_NORMAL)).putLong("until", old.getLong("until", 0L))
            if (old.contains("index")) e.putInt("index", old.getInt("index", -1))
            e.commit()
        }
        old.edit().remove("prev").remove("set").remove("until").remove("index").apply()
    }

    // ---- settings ----
    fun enabled(ctx: Context) = sp(ctx).getBoolean("on", false)
    fun setEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("on", v).apply()
    fun prayerOn(ctx: Context, i: Int) = i != PrayerCalculator.SUNRISE && sp(ctx).getBoolean("p$i", true)
    fun setPrayerOn(ctx: Context, i: Int, v: Boolean) = sp(ctx).edit().putBoolean("p$i", v).apply()
    /** Minutes after the iqama before the sound comes back. */
    fun afterIqama(ctx: Context) = sp(ctx).getInt("after", 10)
    fun setAfterIqama(ctx: Context, v: Int) = sp(ctx).edit().putInt("after", v).apply()
    /** Friday has no fixed iqama: minutes after its adhan instead (khutbah and prayer). */
    fun fridayMinutes(ctx: Context) = sp(ctx).getInt("friday", 60)
    fun setFridayMinutes(ctx: Context, v: Int) = sp(ctx).edit().putInt("friday", v).apply()
    fun mode(ctx: Context) = sp(ctx).getInt("mode", MODE_VIBRATE)
    fun setMode(ctx: Context, v: Int) = sp(ctx).edit().putInt("mode", v).apply()

    /** Full silence may turn Do Not Disturb on, which Android allows only with this access. */
    fun canSilence(ctx: Context) =
        ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    // ---- telling its own volume changes from the user's ----

    /** When (elapsedRealtime) this app last changed the ringer mode; 0 = never in this run. */
    @Volatile
    var changedAt = 0L
        private set

    /** How long after a ringer change Android may still be reporting its volume changes. */
    const val OWN_CHANGE_MS = 2_000L

    /** The streams a ringer-mode change moves: system, ring, notification, system-enforced, DTMF. */
    private val RINGER_STREAMS = setOf(
        AudioManager.STREAM_SYSTEM, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, 7, AudioManager.STREAM_DTMF,
    )

    /**
     * Whether a volume change on [stream] at [at] came from quieting or restoring the phone here
     * ([changedAt]), not from a volume button. Any other stream (media, alarm, call) is a button.
     */
    fun isOwnVolumeChange(stream: Int, at: Long, changedAt: Long = this.changedAt): Boolean =
        changedAt > 0 && at - changedAt in 0..OWN_CHANGE_MS && stream in RINGER_STREAMS

    private fun setRinger(audio: AudioManager, mode: Int) {
        changedAt = android.os.SystemClock.elapsedRealtime()
        audio.ringerMode = mode
    }

    // ---- doing it ----

    /** Quiets the phone until [until] (ms), unless it is already quiet. */
    fun on(ctx: Context, index: Int, until: Long) {
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        val p = state(ctx)
        // Still quiet from the app's own period for another prayer (the two overlap): one quiet
        // time, to the later end, so the first one's end doesn't give the sound back midway.
        if (isOwnQuiet(ctx, audio.ringerMode)) {
            if (until > p.getLong("until", 0L)) {
                p.edit().putLong("until", until).putInt("index", index).apply()
                notify(ctx, index, until)
            }
            return
        }
        val target = if (mode(ctx) == MODE_SILENT && canSilence(ctx)) AudioManager.RINGER_MODE_SILENT
            else AudioManager.RINGER_MODE_VIBRATE
        // Already quiet (the user's own choice): nothing to do.
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        runCatching { setRinger(audio, target) }.onFailure { return }
        p.edit().putInt("prev", AudioManager.RINGER_MODE_NORMAL).putInt("set", target).putLong("until", until)
            .putInt("index", index).apply()
        notify(ctx, index, until)
    }

    /**
     * The sound back as it was, if the phone is still as the app left it. When it can't be given
     * back (Do Not Disturb access taken away meanwhile…), everything stays: the notification's button
     * and the next planning try again. A ringer the user changed meanwhile is theirs: left alone.
     */
    fun off(ctx: Context) {
        val p = state(ctx)
        if (!isActive(ctx)) return
        val audio = ctx.getSystemService(AudioManager::class.java)
        val settled = settled(audio?.ringerMode, p.getInt("set", -1)) {
            runCatching { setRinger(audio!!, p.getInt("prev", AudioManager.RINGER_MODE_NORMAL)) }.isSuccess
        }
        if (!settled) return
        p.edit().remove("prev").remove("set").remove("until").remove("index").apply()
        NotificationManagerCompat.from(ctx).cancel(ID)
    }

    /**
     * Whether a quiet time is over once [off] has run: the ringer is no longer the one the app set
     * ([ringer] != [set]: the user's own change, left alone), or [restore] gave it back. False when
     * the phone can't be read (null) or giving it back failed.
     */
    internal fun settled(ringer: Int?, set: Int, restore: () -> Boolean): Boolean = when {
        ringer == null -> false
        ringer != set -> true
        else -> restore()
    }

    fun isActive(ctx: Context) = state(ctx).contains("set")

    /** The phone is quiet only because the app made it so (its quiet time, ringer still as it set it). */
    fun isOwnQuiet(ctx: Context, ringer: Int) = isActive(ctx) && ringer == state(ctx).getInt("set", -1)

    /** After a reboot, a clock change or a missed alarm: give the sound back if its time passed. */
    fun restoreIfDue(ctx: Context, now: Long = System.currentTimeMillis()) {
        if (isActive(ctx) && now >= state(ctx).getLong("until", 0)) off(ctx)
    }

    /**
     * Keeps the quiet time in step with the plan ([AlertPlan.silenceUntil]): its end moves with the
     * settings, and with no planned period covering now ([until] null) the sound comes back now.
     */
    fun follow(ctx: Context, until: Long?) {
        if (!isActive(ctx)) return
        if (until == null) return off(ctx)
        val p = state(ctx)
        if (until == p.getLong("until", 0L)) return
        p.edit().putLong("until", until).apply()
        // A quiet time from an older version has no prayer saved: its notification stays as it is.
        p.getInt("index", -1).takeIf { it >= 0 }?.let { notify(ctx, it, until) }
    }

    private fun notify(ctx: Context, index: Int, until: Long) {
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(t("تصميت الجوال وقت الصلاة"))
                .setDescription(t("يظهر ما دام الجوال مصمّتاً، مع زر لإرجاع الصوت"))
                .build(),
        )
        val back = PendingIntent.getBroadcast(
            ctx, 5, Intent(ctx, AlertReceiver::class.java).setAction(ACTION_UNSILENCE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val what = if (state(ctx).getInt("set", -1) == AudioManager.RINGER_MODE_SILENT) t("صامت") else t("على الهزاز")
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setColor(ContextCompat.getColor(ctx, R.color.notify_gold))
            .setContentTitle(t("الجوال {0} لصلاة {1}", what, PrayerRepo.name(index, PrayerRepo.today(ctx))))
            .setContentText(t("يرجع الصوت الساعة {0}", PrayerRepo.formatTime(ctx, until, true)))
            .addAction(0, t("إرجاع الصوت الآن"), back)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        Notifier.post(ctx, ID, n)
    }
}
