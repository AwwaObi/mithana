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
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(t("تحديث الموقع"))
                .setDescription(t("عند تغيّر المنطقة الزمنية في السفر: تحديث موقعك بضغطة"))
                .build(),
        )
        val open = PendingIntent.getActivity(
            ctx, ID, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_REFRESH, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            ID,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_athan)
                .setContentTitle(t("وصلت منطقة جديدة؟"))
                .setContentText(t("اضغط لتحديث موقعك وأوقات الصلاة"))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
