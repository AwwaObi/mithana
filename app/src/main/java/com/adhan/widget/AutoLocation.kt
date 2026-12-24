package com.adhan.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * «تحديث الموقع تلقائيًا»: the phone's location is looked up again when the app is opened, at most
 * every [EVERY], and the place changes only when it moved more than [MOVED_KM]. A time-zone change
 * (travelling) brings a notification that does it in one tap. No background location permission:
 * the lookup only happens with the app open.
 */
object AutoLocation {
    const val EXTRA_REFRESH = "refresh_location"
    private const val EVERY = 3 * 3_600_000L
    const val MOVED_KM = 3.0
    private const val CHANNEL = "location_update"
    private const val ID = 1030
    private const val ID_CITY = 1031

    private const val CITY_ASKED = "city_asked"

    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)
    fun on(ctx: Context) = sp(ctx).getBoolean("auto_location", false)
    fun setOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("auto_location", v).apply()

    /** Whether opening the app now should look again. */
    fun due(ctx: Context, now: Long = System.currentTimeMillis()) = on(ctx) && due(sp(ctx).getLong("auto_location_at", 0), now)

    /** Pure, for the tests. */
    fun due(last: Long, now: Long) = now - last >= EVERY || now < last

    fun checked(ctx: Context, now: Long = System.currentTimeMillis()) = sp(ctx).edit().putLong("auto_location_at", now).apply()

    /** Far enough from the saved place to be somewhere else. */
    fun moved(from: LocationInfo, lat: Double, lng: Double) = QiblaFragment.distanceKm(from.lat, from.lng, lat, lng) > MOVED_KM

    /** The phone's time zone changed: offer to update the place. */
    @android.annotation.SuppressLint("MissingPermission")  // checked by Notifier.canNotify
    fun onZoneChanged(ctx: Context) {
        if (!on(ctx) || !Notifier.canNotify(ctx)) return
        notify(
            ctx, ID, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_REFRESH, true),
            t("وصلت منطقة جديدة؟"), t("اضغط لتحديث موقعك وأوقات الصلاة"),
        )
    }

    /**
     * Alerts are on but no city was ever chosen, so none is given ([AlertScheduler.events]): says so
     * once, as someone who only hears the adhan may not open the app. An open app asks by itself.
     */
    @android.annotation.SuppressLint("MissingPermission")  // checked by Notifier.canNotify
    fun remindCity(ctx: Context) {
        val p = sp(ctx)
        if (AppPrefs.hasChosenLocation(ctx) || !AlertScheduler.followsPlace(ctx)) {
            if (p.contains(CITY_ASKED)) {
                p.edit().remove(CITY_ASKED).apply()
                NotificationManagerCompat.from(ctx).cancel(ID_CITY)
            }
            return
        }
        if (ctx is android.app.Activity || p.getBoolean(CITY_ASKED, false) || !Notifier.canNotify(ctx)) return
        p.edit().putBoolean(CITY_ASKED, true).apply()
        notify(ctx, ID_CITY, Intent(ctx, MainActivity::class.java), t("اختر مدينتك"), t("التنبيهات متوقفة حتى تختار مدينتك"))
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notify(ctx: Context, id: Int, open: Intent, title: String, text: String) {
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(t("تحديث الموقع"))
                .setDescription(t("عند تغيّر المنطقة الزمنية في السفر: تحديث موقعك بضغطة"))
                .build(),
        )
        val tap = PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(
            id,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_athan)
                .setLocalOnly(WearLink.phoneOnly(ctx))
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build(),
        )
    }
}
