package com.adhan.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import java.time.LocalDate
import kotlin.math.min

/**
 * Wakes the widget at the next prayer time (to move the highlight and restart the countdown),
 * at midnight (new day's times and Hijri date), when a widget shows adhkar every 3 minutes for
 * the next one, and each minute between an adhan and its iqama for the iqama bar. Uses a non-wakeup alarm: if the screen is off the update simply happens as
 * soon as the phone wakes up, so nothing runs while the phone sleeps.
 */
object UpdateScheduler {
    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 1,
        Intent(ctx, PrayerWidgetProvider::class.java).setAction(PrayerWidgetProvider.ACTION_REFRESH),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Battery optimisation is on for the app: on many phones it holds alarms back or skips them. */
    fun batteryRestricted(ctx: Context): Boolean =
        !ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    fun scheduleNext(ctx: Context) {
        if (PrayerWidgetProvider.ids(ctx).isEmpty()) {
            cancel(ctx)
            return
        }
        val zone = AppPrefs.location(ctx).zoneId
        val now = System.currentTimeMillis()
        // The two-cities widget moves on at the second city's prayers too, whichever comes first.
        val away = AppPrefs.travel(ctx)?.takeIf { PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsTravel) }
        val nextPrayer = min(
            PrayerRepo.next(ctx, now).millis,
            away?.let { PrayerRepo.next(ctx, now, it).millis } ?: Long.MAX_VALUE,
        )
        val midnight = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        // Only for what a placed widget really shows at its size (a strip or 2x2 has no dhikr).
        // «شريط التقدم» moves too: redrawn as often as a dhikr.
        val dhikr = PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsDhikr) ||
            PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsProgress) ||
            PrayerWidgetProvider.anyShows(ctx) { s, w, h -> WidgetRenderer.showsMovingBar(ctx, s, w, h) }
        val waiting = PrayerRepo.currentIqama(ctx, now)
            ?.takeIf { PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsIqamaBar) }
        val world = PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsWorldClock)
        val weather = PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsWeather)
        val naqsh = PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsNaqshClock)
        val haram = PrayerWidgetProvider.anyShows(ctx) { s, w, h -> WidgetRenderer.showsHaramPhoto(ctx, s, w, h) }
        val card = min(
            if (PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsSunnah)) Sunnah.nextChange(ctx, now) else Long.MAX_VALUE,
            if (PrayerWidgetProvider.anyShows(ctx, WidgetRenderer::showsSeason)) WidgetRenderer.seasonChange(ctx, now) else Long.MAX_VALUE,
        )
        val at = nextAt(now, nextPrayer, midnight, dhikr, waiting?.iqama, world, weather, naqsh, haram, card)

        set(ctx, at)
    }

    private fun set(ctx: Context, at: Long, exact: Boolean = true) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        when {
            // Before Android 12 a dozing phone lets an app have one alarm in nine minutes: the adhan's,
            // not a redraw no one sees. It comes when the phone wakes.
            Build.VERSION.SDK_INT < 31 -> am.setExact(AlarmManager.RTC, at, pending(ctx))
            exact && canExact(ctx) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, pending(ctx))
            else -> am.setAndAllowWhileIdle(AlarmManager.RTC, at, pending(ctx))
        }
    }

    /**
     * When the widgets are next redrawn: at the next prayer or midnight; every 3 minutes when a
     * widget shows a dhikr; every minute until [iqamaAt] while a widget shows the wait for an iqama;
     * on the hour while a mosque widget shows a Haram photo (it changes every hour); at [cardAt],
     * when a card that follows the hour of the day (the sunan, the season) says something else.
     */
    fun nextAt(
        now: Long,
        nextPrayer: Long,
        midnight: Long,
        dhikr: Boolean,
        iqamaAt: Long?,
        worldClock: Boolean = false,
        weather: Boolean = false,
        naqshClock: Boolean = false,
        haramPhoto: Boolean = false,
        cardAt: Long = Long.MAX_VALUE,
    ): Long {
        var at = min(nextPrayer, midnight)
        if (cardAt > now) at = min(at, cardAt)
        if (dhikr) at = min(at, WidgetDhikr.nextChange(now))
        if (iqamaAt != null && iqamaAt > now) at = min(at, min((now / 60_000 + 1) * 60_000, iqamaAt))
        if (worldClock) at = min(at, (now / 60_000 + 1) * 60_000)
        if (weather) at = min(at, (now / 1_800_000 + 1) * 1_800_000)
        if (naqshClock) at = min(at, (now / 60_000 + 1) * 60_000)
        if (haramPhoto) {
            at = min(at, (now / 3_600_000 + 1) * 3_600_000)
            // The Presidency names the imam close to the prayer: look again 40 and 10 minutes before it.
            for (before in longArrayOf(40 * 60_000L, 10 * 60_000L)) {
                val check = nextPrayer - before
                if (check > now) at = min(at, check)
            }
        }
        return at + 1_000
    }

    /** Redraws the widgets in a moment, in a new process if this one ends meanwhile. */
    fun soon(ctx: Context) = set(ctx, System.currentTimeMillis() + 1_500, exact = false)

    fun cancel(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx))
    }
}

/** Reboot, clock or time-zone change → recompute everything. */
class SystemEventsReceiver : BroadcastReceiver() {
    private val actions = setOf(
        Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED,
        "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
    )

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action !in actions) return
        if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) AutoLocation.onZoneChanged(ctx)
        // The phone's language, which the app follows, changed: its texts are read once, at the start.
        val newLanguage = intent.action == Intent.ACTION_LOCALE_CHANGED && L.outdated(ctx)
        PrayerWidgetProvider.runInBackground(this) {
            if (newLanguage && AdhanApp.idle) AdhanApp.startAgain(ctx)
            // A widget failing must never leave the adhan unplanned (nor end the process).
            runCatching { PrayerWidgetProvider.timesChanged(ctx, now = true) }
                .onFailure { android.util.Log.w("SystemEvents", "widget update failed", it) }
            AlertScheduler.scheduleNext(ctx)  // alarms are cleared on reboot
        }
    }
}
