package com.adhan.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate

/**
 * Two optional nudges tied to the prayer log («صلواتي»), each with a «صلّيت» button that ticks it:
 * - a while after each adhan: «هل صلّيت الظهر؟» ([minutes] after it);
 * - before a prayer's time ends: «بقي ٢٠ دقيقة على خروج وقت الظهر» ([endMinutes] before it).
 * The time ends at sunrise for Fajr, at the next adhan for Dhuhr, Asr and Maghrib, and at the
 * middle of the night for Isha ([PrayerWindow.end]; Ibn Baz and Ibn Uthaymeen). Nothing is shown
 * for a prayer already logged.
 */
object PrayerCheck {
    const val ACTION_ASK = "com.adhan.widget.PRAYER_CHECK"
    const val ACTION_DONE = "com.adhan.widget.PRAYER_DONE"
    const val ACTION_END = "com.adhan.widget.PRAYER_END"
    private const val CHANNEL = "prayer_check"
    private const val CHANNEL_END = "prayer_end"
    private const val ID = 1020
    private const val ID_END = 1023

    // Request codes: each notification's «صلّيت» has its own, so one never takes the other's prayer.
    private const val RC_ASK = 1020
    private const val RC_DONE = 1021
    private const val RC_OPEN = 1022
    private const val RC_END = 1024
    private const val RC_END_DONE = 1025
    private const val RC_END_BACKUP = 1026

    const val DEFAULT_MINUTES = 30
    const val DEFAULT_END_MINUTES = 20
    val MINUTES_RANGE = 5..120
    val END_MINUTES_RANGE = 5..60

    private fun sp(ctx: Context) = ctx.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    fun on(ctx: Context) = sp(ctx).getBoolean("prayer_check", false)
    fun setOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("prayer_check", v).apply()

    /** Minutes after the adhan for «هل صلّيت؟» (half an hour until changed). */
    fun minutes(ctx: Context) = sp(ctx).getInt("prayer_check_min", DEFAULT_MINUTES).coerceIn(MINUTES_RANGE)
    fun setMinutes(ctx: Context, v: Int) = sp(ctx).edit().putInt("prayer_check_min", v.coerceIn(MINUTES_RANGE)).apply()

    /** The reminder before a prayer's time ends: on/off and how many minutes before. */
    fun endOn(ctx: Context) = sp(ctx).getBoolean("prayer_end", false)
    fun setEndOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("prayer_end", v).apply()
    fun endMinutes(ctx: Context) = sp(ctx).getInt("prayer_end_min", DEFAULT_END_MINUTES).coerceIn(END_MINUTES_RANGE)
    fun setEndMinutes(ctx: Context, v: Int) = sp(ctx).edit().putInt("prayer_end_min", v.coerceIn(END_MINUTES_RANGE)).apply()

    private fun pending(ctx: Context, code: Int, action: String, index: Int = -1, date: LocalDate? = null) = PendingIntent.getBroadcast(
        ctx, code,
        Intent(ctx, AlertReceiver::class.java).setAction(action)
            .putExtra("index", index).putExtra("day", date?.toEpochDay() ?: 0L),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * When the «before its time ends» reminder for a prayer from [start] to [end] goes out: [before]
     * minutes before the end, but never in the first half of a time shorter than that.
     */
    fun endAlertAt(start: Long, end: Long, before: Int): Long =
        maxOf(end - before * 60_000L, start + (end - start) / 2)

    /** Both nudges' next alarms (each only while it is on). */
    fun schedule(ctx: Context) {
        scheduleAsk(ctx)
        scheduleEnd(ctx)
    }

    /** A nudge about prayer [index] of [date], due [at] and worth showing until [until]. */
    internal class Due(val index: Int, val date: LocalDate, val at: Long, val until: Long)

    /**
     * The nudge to plan: the first still ahead, or the one already planned ([waiting], its [tag])
     * whose time has come but which Android hasn't delivered yet: replaced by the next, it would be lost.
     */
    internal fun nextDue(all: List<Due>, now: Long, waiting: String?): Due? =
        all.filter { it.at > now || (tag(it.date, it.index) == waiting && now < it.until) }.minByOrNull { it.at }

    /** Which nudge each alarm set now is for ([tag]), until it arrives. */
    private const val WAITING_ASK = "check_waiting"
    private const val WAITING_END = "end_waiting"

    /** The nudge for [index] of [date] arrived: whether to show it (not when it already came: another is waited for). */
    private fun arrived(ctx: Context, key: String, date: LocalDate, index: Int): Boolean {
        val waiting = sp(ctx).getString(key, null)
        if (waiting != null && waiting != tag(date, index)) return false
        sp(ctx).edit().remove(key).apply()
        return true
    }

    /** The next «هل صلّيت؟»: [minutes] after the next adhan (not sunrise). Off: nothing planned. */
    private fun scheduleAsk(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!on(ctx) || !AppPrefs.hasChosenLocation(ctx)) {
            am.cancel(pending(ctx, RC_ASK, ACTION_ASK))
            sp(ctx).edit().remove(WAITING_ASK).apply()
            return
        }
        val after = minutes(ctx) * 60_000L
        // Yesterday's too: its Isha's nudge may fall after midnight (as in [scheduleEnd]).
        val today = PrayerRepo.today(ctx)
        val asks = (-1L..1L).flatMap { d ->
            val date = today.plusDays(d)
            val times = PrayerRepo.timesFor(ctx, date)
            PrayerStats.PRAYERS.map { Triple(it, date, times[it] + after) }
        }.sortedBy { it.third }
        val all = asks.mapIndexed { n, (index, date, at) -> Due(index, date, at, until = asks.getOrNull(n + 1)?.third ?: at) }
        val due = nextDue(all, System.currentTimeMillis(), sp(ctx).getString(WAITING_ASK, null)) ?: return
        sp(ctx).edit().putString(WAITING_ASK, tag(due.date, due.index)).apply()
        // Not to the second: a little late is fine for this one.
        am.setWindow(AlarmManager.RTC_WAKEUP, due.at, 5 * 60_000L, pending(ctx, RC_ASK, ACTION_ASK, due.index, due.date))
    }

    /**
     * The next reminder before a prayer's time ends. Yesterday's table too: Isha's time runs past
     * midnight. Exact where the app may, as it is about the time itself.
     */
    private fun scheduleEnd(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!endOn(ctx) || !AppPrefs.hasChosenLocation(ctx)) {
            am.cancel(pending(ctx, RC_END, ACTION_END))
            am.cancel(pending(ctx, RC_END_BACKUP, ACTION_END))
            sp(ctx).edit().remove(WAITING_END).apply()
            return
        }
        val before = endMinutes(ctx)
        val today = PrayerRepo.today(ctx)
        val tables = (-1L..1L).associate { d -> today.plusDays(d).let { it to PrayerRepo.timesFor(ctx, it) } }
        // The real times (for the ends), each day once.
        val real = (-1L..2L).associate { d -> today.plusDays(d).let { it to PrayerRepo.rawTimesFor(ctx, it) } }
        val all = ArrayList<Due>()
        for (d in -1L..1L) {
            val date = today.plusDays(d)
            val times = tables.getValue(date)
            val nextFajr = real.getValue(date.plusDays(1))[PrayerCalculator.FAJR]
            for (i in PrayerStats.PRAYERS) {
                val end = PrayerWindow.end(i, real.getValue(date), nextFajr)
                if (end <= times[i]) continue
                all += Due(i, date, endAlertAt(times[i], end, before), until = end)
            }
        }
        val due = nextDue(all, System.currentTimeMillis(), sp(ctx).getString(WAITING_END, null)) ?: return
        sp(ctx).edit().putString(WAITING_END, tag(due.date, due.index)).apply()
        val at = due.at
        val pi = pending(ctx, RC_END, ACTION_END, due.index, due.date)
        // On time where allowed: Android stretches a window to 10 minutes, which could pass the end itself.
        if (UpdateScheduler.canExact(ctx)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            // Android drops exact alarms with their permission, saying nothing: an inexact one stands
            // behind it. It moves on when the exact one arrives, and [arrived] lets only one of them show.
            if (Build.VERSION.SDK_INT >= 31) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + 60_000L, pending(ctx, RC_END_BACKUP, ACTION_END, due.index, due.date))
            }
        } else am.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, pi)
    }

    /**
     * When prayer [i] of [date] really ends: from the calculated times, not the user's own minutes
     * ([TimeAdjust] moves a mosque's adhan, not the sun), so a later adhan never stretches the time.
     */
    private fun realEnd(ctx: Context, i: Int, date: LocalDate): Long =
        PrayerWindow.end(i, PrayerRepo.rawTimesFor(ctx, date), PrayerRepo.rawTimesFor(ctx, date.plusDays(1))[PrayerCalculator.FAJR])

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, RC_OPEN, Intent(ctx, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** From the alarm: ask about [index] unless it is logged already, then plan the next. */
    @android.annotation.SuppressLint("MissingPermission")  // checked by Notifier.canNotify
    fun ask(ctx: Context, index: Int, day: Long) {
        val date = LocalDate.ofEpochDay(day)
        val due = arrived(ctx, WAITING_ASK, date, index)
        scheduleAsk(ctx)
        if (!due || !on(ctx) || index < 0 || !Notifier.canNotify(ctx)) return
        if (PrayerLog.isChecked(ctx, date, index)) return
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(t("تذكير بتسجيل الصلاة"))
                .setDescription(t("بعد الأذان بوقت تختاره: هل صلّيت؟ مع زر لتسجيلها"))
                .build(),
        )
        val name = PrayerRepo.name(index, date)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setLocalOnly(WearLink.phoneOnly(ctx))
            .setContentTitle(t("هل صلّيت {0}؟", name))
            .setContentText(t("سجّلها في «صلواتي» بضغطة"))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .addAction(0, t("صلّيت ✓"), pending(ctx, RC_DONE, ACTION_DONE, index, date))
            .build()
        runCatching { nm.notify(ID, n) }.onSuccess { sp(ctx).edit().putString(SHOWN_ASK, tag(date, index)).apply() }
    }

    /** From the alarm: [index]'s time is ending; said unless it is logged already, then the next planned. */
    @android.annotation.SuppressLint("MissingPermission")  // checked by Notifier.canNotify
    fun endSoon(ctx: Context, index: Int, day: Long) {
        val date = LocalDate.ofEpochDay(day)
        val due = arrived(ctx, WAITING_END, date, index)
        scheduleEnd(ctx)
        if (!due || !endOn(ctx) || index < 0 || !Notifier.canNotify(ctx)) return
        if (PrayerLog.isChecked(ctx, date, index)) return
        val end = realEnd(ctx, index, date)
        val left = ((end - System.currentTimeMillis() + 30_000L) / 60_000L).toInt()
        if (left <= 0) return  // a late alarm: the time has gone already
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_END, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(t("قبل خروج وقت الصلاة"))
                .setDescription(t("إن لم تسجّل الصلاة في «صلواتي»: تذكير قبل خروج وقتها"))
                .build(),
        )
        val name = PrayerRepo.name(index, date)
        val n = NotificationCompat.Builder(ctx, CHANNEL_END)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setLocalOnly(WearLink.phoneOnly(ctx))
            .setColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.notify_gold))
            .setContentTitle(t("بقي {0} على خروج وقت {1}", AlertPrefs.minutesText(left), name))
            .setContentText(t("إن كنت صلّيت، سجّلها في «صلواتي» بضغطة"))
            .setContentIntent(openApp(ctx))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter((end - System.currentTimeMillis()).coerceAtLeast(60_000L))
            .addAction(0, t("صلّيت ✓"), pending(ctx, RC_END_DONE, ACTION_DONE, index, date))
            .build()
        runCatching { nm.notify(ID_END, n) }.onSuccess { sp(ctx).edit().putString(SHOWN_END, tag(date, index)).apply() }
    }

    /** «صلّيت»: logged, widgets refreshed, this prayer's nudges gone. */
    fun done(ctx: Context, index: Int, day: Long) {
        val date = LocalDate.ofEpochDay(day)
        PrayerLog.check(ctx, date, index)
        dismiss(ctx, date, index)
        PrayerWidgetProvider.updateAllNow(ctx)  // the receiver's background work (goAsync)
    }

    /** Which prayer each nudge on screen is about ("day:index"), so logging one leaves another's. */
    private const val SHOWN_ASK = "check_shown"
    private const val SHOWN_END = "end_shown"
    internal fun tag(date: LocalDate, index: Int) = "${date.toEpochDay()}:$index"

    /**
     * Prayer [index] of [date] is logged (here, in «صلواتي» or a widget): its own nudges go; one
     * about another prayer stays. One shown before this was kept (no prayer saved) goes as before.
     */
    fun dismiss(ctx: Context, date: LocalDate, index: Int) {
        val p = sp(ctx)
        val mine = tag(date, index)
        val nm = NotificationManagerCompat.from(ctx)
        val e = p.edit()
        for ((key, id) in listOf(SHOWN_ASK to ID, SHOWN_END to ID_END)) {
            val shown = p.getString(key, null)
            if (shown == null || shown == mine) {
                nm.cancel(id)
                e.remove(key)
            }
        }
        e.apply()
    }
}
