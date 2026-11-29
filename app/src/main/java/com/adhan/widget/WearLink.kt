package com.adhan.widget

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/**
 * The link to Mithana on a paired watch: sends the place and settings the watch computes its
 * times from, and holds who alerts at prayer time — the watch, the phone, or both.
 * Without a watch (or without Google Play services) everything here does nothing.
 */
object WearLink {
    private const val PATH = "/mithana/settings"
    private const val CAPABILITY = "mithana_wear"

    const val MODE_BOTH = 0
    /** The watch vibrates; the phone only shows its notification, without sound. */
    const val MODE_WATCH = 1
    const val MODE_PHONE = 2

    private fun sp(ctx: Context) = ctx.getSharedPreferences("wear", Context.MODE_PRIVATE)

    fun mode(ctx: Context) = sp(ctx).getInt("mode", MODE_BOTH)

    fun setMode(ctx: Context, m: Int) {
        sp(ctx).edit().putInt("mode", m).apply()
        push(ctx)
    }

    fun modeLabel(m: Int) = when (m) {
        MODE_WATCH -> t("على الساعة فقط (الجوال بدون صوت)")
        MODE_PHONE -> t("على الجوال فقط")
        else -> t("على الساعة والجوال")
    }

    /** A paired watch has Mithana (last known; see [push]). */
    fun hasWatch(ctx: Context) = sp(ctx).getBoolean("has_watch", false)

    /**
     * The watch said it can alert on time (notifications allowed, exact alarms allowed); until
     * then the phone's notification keeps going to the watch as before.
     */
    fun watchReady(ctx: Context) = sp(ctx).getBoolean("watch_ready", false)

    /** A watch with Mithana is connected now (last known from [WearListener] / [push]). */
    fun watchReachable(ctx: Context) = sp(ctx).getBoolean("watch_reachable", false)

    /** The watch makes its own alert, so the phone's adhan notification stays on the phone. */
    fun watchAlerts(ctx: Context) = hasWatch(ctx) && watchReady(ctx) && mode(ctx) != MODE_PHONE

    /** Only the watch alerts: the phone's adhan is a silent notification — only while the watch can do it. */
    fun phoneSilent(ctx: Context) = watchAlerts(ctx) && watchReachable(ctx) && mode(ctx) == MODE_WATCH

    /** [paired]: every node with Mithana (FILTER_ALL), connected or not. Returns whether it changed. */
    internal fun savePaired(ctx: Context, paired: Boolean): Boolean {
        if (paired == hasWatch(ctx)) return false
        sp(ctx).edit().putBoolean("has_watch", paired).apply()
        return true
    }

    /** [reachable]: a node with Mithana is connected now (FILTER_REACHABLE / the listener). */
    internal fun saveReachable(ctx: Context, reachable: Boolean) {
        val e = sp(ctx).edit().putBoolean("watch_reachable", reachable)
        if (reachable) e.putBoolean("has_watch", true)  // connected implies paired
        e.apply()
    }

    /**
     * Asks now whether a watch with Mithana is connected; [done] gets the answer on the main
     * thread (false also when Play services can't tell, so the phone alerts rather than no one),
     * once, and within [REACH_TIMEOUT_MS]: an answer that never comes counts as no watch, so the
     * adhan isn't held back past the time Android lets an alarm start its sound.
     */
    fun checkReachable(ctx: Context, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        val answered = java.util.concurrent.atomic.AtomicBoolean(false)
        fun answer(reachable: Boolean) { if (answered.compareAndSet(false, true)) done(reachable) }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ answer(false) }, REACH_TIMEOUT_MS)
        runCatching {
            Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .addOnSuccessListener { info ->
                    val reachable = info.nodes.isNotEmpty()
                    saveReachable(app, reachable)
                    answer(reachable)
                }
                .addOnFailureListener { answer(false) }
        }.onFailure { answer(false) }
    }

    /** Well inside the seconds Android gives an alarm's receiver and its background start. */
    private const val REACH_TIMEOUT_MS = 4_000L

    internal fun saveReady(ctx: Context, ready: Boolean) = sp(ctx).edit().putBoolean("watch_ready", ready).apply()

    const val READY_PATH = "/mithana/watch"

    /**
     * Sends the current settings to the watch (the Data Layer keeps them until it connects) and
     * checks again whether a watch with Mithana is paired; [onWatchChange] runs if that changed.
     */
    fun push(ctx: Context, onWatchChange: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        runCatching {
            val loc = AppPrefs.location(app)
            val req = PutDataMapRequest.create(PATH)
            req.dataMap.apply {
                putDouble("lat", loc.lat)
                putDouble("lng", loc.lng)
                putString("zone", loc.zoneId.id)
                putString("city", loc.name)
                putString("method", CalcPrefs.chosen(app)?.name ?: "")
                putInt("hijri_offset", app.getSharedPreferences("app", Context.MODE_PRIVATE).getInt("hijri_offset", 0))
                putIntegerArrayList("adjust", ArrayList(TimeAdjust.all(app).toList()))
                putBoolean("alerts", AlertPrefs.enabled(app))
                putString("prayers", (0..5).joinToString("") { if (AlertPrefs.prayerOn(app, it)) "1" else "0" })
                putInt("mode", mode(app))
                putBoolean("h24", AppPrefs.use24h(app))
                putBoolean("arabic_digits", L.digits("0") != "0")
                putString("lang", L.lang)
            }
            // A stamp only when something changed, so the watch isn't woken for nothing.
            val sig = req.dataMap.toString()
            val p = sp(app)
            if (sig != p.getString("last_sent", null)) {
                req.dataMap.putLong("stamp", System.currentTimeMillis())
                Wearable.getDataClient(app).putDataItem(req.asPutDataRequest().setUrgent())
                    .addOnSuccessListener { p.edit().putString("last_sent", sig).apply() }
            }
            Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_ALL)
                .addOnSuccessListener { info -> if (savePaired(app, info.nodes.isNotEmpty())) onWatchChange?.invoke() }
            Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .addOnSuccessListener { info -> saveReachable(app, info.nodes.isNotEmpty()) }
            // What the watch last said about itself (it also arrives through [WearListener]).
            Wearable.getDataClient(app).dataItems.addOnSuccessListener { items ->
                items.firstOrNull { it.uri.path == READY_PATH }?.let {
                    saveReady(app, com.google.android.gms.wearable.DataMapItem.fromDataItem(it).dataMap.getBoolean("ready"))
                }
                items.release()
            }
        }
    }
}

/**
 * Keeps [WearLink]'s view of the watch current: a watch with Mithana appearing, connecting or
 * leaving, and the watch saying whether it can alert on time.
 */
class WearListener : com.google.android.gms.wearable.WearableListenerService() {
    override fun onCapabilityChanged(info: com.google.android.gms.wearable.CapabilityInfo) {
        // Reports the reachable nodes: being out of range is not «no watch» (the row stays).
        WearLink.saveReachable(this, info.nodes.isNotEmpty())
    }

    override fun onDataChanged(events: com.google.android.gms.wearable.DataEventBuffer) {
        for (e in events) {
            if (e.type == com.google.android.gms.wearable.DataEvent.TYPE_CHANGED && e.dataItem.uri.path == WearLink.READY_PATH) {
                WearLink.saveReady(this, com.google.android.gms.wearable.DataMapItem.fromDataItem(e.dataItem).dataMap.getBoolean("ready"))
            }
        }
    }
}
