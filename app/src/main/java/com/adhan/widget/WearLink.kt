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
     * A watch that is paired now said it can alert on time (notifications allowed, exact alarms
     * allowed); until then the phone's notification keeps going to the watch as before. What a
     * watch since replaced, or without Mithana any more, once said doesn't count.
     */
    fun watchReady(ctx: Context) = nodes(ctx, "ready_nodes").any { it in nodes(ctx, "nodes") }

    private fun nodes(ctx: Context, key: String): Set<String> = sp(ctx).getStringSet(key, null).orEmpty()

    /** A watch with Mithana is connected now (last known from [WearListener] / [push]). */
    fun watchReachable(ctx: Context) = sp(ctx).getBoolean("watch_reachable", false)

    /** The watch makes its own alert, so the phone's adhan notification stays on the phone. */
    fun watchAlerts(ctx: Context) = hasWatch(ctx) && watchReady(ctx) && mode(ctx) != MODE_PHONE

    /**
     * The watch also gives the reminders before the adhan, the iqama alert and the [WatchPlan.NUDGES]
     * itself, as chosen on it: the phone's notifications of those stay on the phone.
     */
    fun watchExtras(ctx: Context) = watchAlerts(ctx) && nodes(ctx, "ready_nodes").any { it in nodes(ctx, "nodes") && it in nodes(ctx, "extras_nodes") }

    /** «على الجوال فقط»: the watch stays silent, so the phone's alerts don't go to it either. */
    fun phoneOnly(ctx: Context) = hasWatch(ctx) && mode(ctx) == MODE_PHONE

    /** The phone's adhan notification isn't passed on to the watch. */
    fun adhanStaysHere(ctx: Context) = watchAlerts(ctx) || phoneOnly(ctx)

    /** The same for the reminders, the iqama alert and the [WatchPlan.NUDGES]. */
    fun extrasStayHere(ctx: Context) = watchExtras(ctx) || phoneOnly(ctx)

    /** Only the watch alerts: the phone's adhan is a silent notification — only while the watch can do it. */
    fun phoneSilent(ctx: Context) = watchAlerts(ctx) && watchReachable(ctx) && mode(ctx) == MODE_WATCH

    /** [paired]: every node with Mithana (FILTER_ALL), connected or not. Returns whether having one changed. */
    internal fun savePaired(ctx: Context, paired: Set<String>): Boolean {
        val had = hasWatch(ctx)
        if (anyNew(ctx, paired)) sp(ctx).edit().remove("last_sent").apply()
        sp(ctx).edit().putBoolean("has_watch", paired.isNotEmpty()).putStringSet("nodes", paired).apply()
        return had != paired.isNotEmpty()
    }

    /**
     * One of [ids] has Mithana only now. What was sent before that may not reach an app installed
     * after it, so the settings are sent once more even if nothing in them changed.
     */
    internal fun anyNew(ctx: Context, ids: Set<String>) = ids.any { it !in nodes(ctx, "nodes") }

    /** [reachable]: the nodes with Mithana connected now (FILTER_REACHABLE / the listener). */
    internal fun saveReachable(ctx: Context, reachable: Set<String>) {
        if (anyNew(ctx, reachable)) sp(ctx).edit().remove("last_sent").apply()
        val e = sp(ctx).edit().putBoolean("watch_reachable", reachable.isNotEmpty())
        // Connected implies paired.
        if (reachable.isNotEmpty()) e.putBoolean("has_watch", true).putStringSet("nodes", nodes(ctx, "nodes") + reachable)
        e.apply()
    }

    /**
     * Asks now whether a watch with Mithana is connected and will vibrate for prayer [index] (not
     * on its charger, not in do-not-disturb, its alert still allowed); [done] gets the answer on the main
     * thread (false also when Play services can't tell, so the phone alerts rather than no one),
     * once, and within [REACH_TIMEOUT_MS]: an answer that never comes counts as no watch, so the
     * adhan isn't held back past the time Android lets an alarm start its sound.
     */
    fun checkReachable(ctx: Context, index: Int, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        val answered = java.util.concurrent.atomic.AtomicBoolean(false)
        fun answer(reachable: Boolean) { if (answered.compareAndSet(false, true)) done(reachable) }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ answer(false) }, REACH_TIMEOUT_MS)
        runCatching {
            Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .addOnSuccessListener { info ->
                    val reachable = info.nodes.map { it.id }.toSet()
                    saveReachable(app, reachable)
                    val ready = reachable.filter { it in nodes(app, "ready_nodes") }
                    when {
                        ready.isEmpty() -> answer(false)
                        // An older watch app doesn't answer: connected and ready is all it can say.
                        ready.any { it !in nodes(app, "asks_nodes") } -> answer(true)
                        else -> ready.forEach { node ->
                            Wearable.getMessageClient(app).sendRequest(node, ASK_PATH, byteArrayOf(index.toByte()))
                                .addOnSuccessListener { if (it?.firstOrNull() == 1.toByte()) answer(true) else if (ready.size == 1) answer(false) }
                                .addOnFailureListener { if (ready.size == 1) answer(false) }
                        }
                    }
                }
                .addOnFailureListener { answer(false) }
        }.onFailure { answer(false) }
    }

    /** Well inside the seconds Android gives an alarm's receiver and its background start. */
    private const val REACH_TIMEOUT_MS = 4_000L

    /** What the watch [node] says of itself: [ready] to alert on time, [asks] answers [ASK_PATH], [extras] see [watchExtras]. */
    internal fun saveReady(ctx: Context, node: String, ready: Boolean, asks: Boolean, extras: Boolean = false) {
        fun with(key: String, on: Boolean) = nodes(ctx, key).let { if (on) it + node else it - node }
        sp(ctx).edit().putStringSet("ready_nodes", with("ready_nodes", ready)).putStringSet("asks_nodes", with("asks_nodes", asks))
            .putStringSet("extras_nodes", with("extras_nodes", extras)).apply()
    }

    internal fun saveReady(ctx: Context, item: com.google.android.gms.wearable.DataItem) {
        val map = com.google.android.gms.wearable.DataMapItem.fromDataItem(item).dataMap
        saveReady(ctx, item.uri.host ?: return, map.getBoolean("ready"), map.getBoolean("asks"), map.getBoolean("extras"))
    }

    // ---- The calculation method and minutes, one setting with the watch ([SharedTimes]) ----

    /** The method or the minutes were changed on the phone now. */
    fun timesChanged(ctx: Context) = sp(ctx).edit().putLong("times_changed", System.currentTimeMillis()).apply()

    /** The open app, to show times changed on the watch. */
    var onTimesTaken: (() -> Unit)? = null

    internal fun takeTimes(ctx: Context, item: com.google.android.gms.wearable.DataItem) {
        val m = com.google.android.gms.wearable.DataMapItem.fromDataItem(item).dataMap
        takeTimes(
            ctx,
            SharedTimes.Change(
                m.getLong("at"), m.getString("method") ?: "", m.getIntegerArrayList("adjust").orEmpty(), m.getDouble("lat"), m.getDouble("lng"),
            ),
        )
    }

    /** A change made on the watch: taken once, unless the phone's own is later; the watch hears either way. */
    @Synchronized
    internal fun takeTimes(ctx: Context, c: SharedTimes.Change) {
        val p = sp(ctx)
        if (!SharedTimes.waiting(c.at, p.getLong(SharedTimes.SEEN, 0L))) return
        p.edit().putLong(SharedTimes.SEEN, c.at).apply()
        if (!SharedTimes.watchWins(c.at, p.getLong("times_changed", 0L), System.currentTimeMillis())) return push(ctx)
        val method = CalcMethod.entries.firstOrNull { it.name == c.method }
        // A name this version doesn't know leaves the method as it is.
        if (method != null || c.method.isEmpty()) CalcPrefs.setChosen(ctx, method)
        TimeAdjust.take(ctx, c.minutes, c.lat, c.lng)
        p.edit().putLong("times_changed", c.at).apply()
        PrayerWidgetProvider.timesChanged(ctx)
        AlertScheduler.scheduleNext(ctx)  // tells the watch too
        android.os.Handler(android.os.Looper.getMainLooper()).post { onTimesTaken?.invoke() }
    }

    const val READY_PATH = "/mithana/watch"

    /** Asked of the watch at an adhan that is the watch's alone: one byte, the prayer; it answers 1 if it will vibrate. */
    private const val ASK_PATH = "/mithana/ask"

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
                // No alert at the default city's times, as on the phone ([AlertScheduler.events]).
                val placed = AppPrefs.hasChosenLocation(app)
                putBoolean("placed", placed)
                putBoolean("alerts", placed && AlertPrefs.enabled(app))
                putString("prayers", (0..5).joinToString("") { if (AlertPrefs.prayerOn(app, it)) "1" else "0" })
                putInt("mode", mode(app))
                // The alerts besides the adhan, for a watch to give the same ones ([WatchPlan]).
                val reminders = placed && AlertPrefs.remindersEnabled(app)
                putString("reminders", (0..5).joinToString(",") { "${if (reminders && AlertPrefs.reminderOn(app, it)) AlertPrefs.reminderMinutes(app, it) else 0}" })
                putBoolean("iqama_alert", placed && AlertPrefs.iqamaAlert(app))
                putString("iqama_minutes", PrayerRepo.iqamaMinutes(app).joinToString(","))
                putString("nudges", WatchPlan.NUDGES.filter { placed && Nudges.on(app, it) }.joinToString(","))
                putString("nudge_minutes", WatchPlan.NUDGES.joinToString(",") { "${Nudges.minutes(app, it)}" })
                putBoolean("h24", AppPrefs.use24h(app))
                putBoolean("arabic_digits", L.digits("0") != "0")
                putString("lang", L.lang)
                // The method and minutes can be changed on the watch too: how far its changes were seen.
                putLong(SharedTimes.SEEN, sp(app).getLong(SharedTimes.SEEN, 0L))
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
                .addOnSuccessListener { info ->
                    val paired = info.nodes.map { it.id }.toSet()
                    val new = anyNew(app, paired)
                    if (savePaired(app, paired)) onWatchChange?.invoke()
                    if (new) push(app)
                }
            Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .addOnSuccessListener { info -> saveReachable(app, info.nodes.map { it.id }.toSet()) }
            // What the watch last said about itself (it also arrives through [WearListener]).
            Wearable.getDataClient(app).dataItems.addOnSuccessListener { items ->
                items.filter { it.uri.path == READY_PATH }.forEach { saveReady(app, it) }
                items.filter { it.uri.path == SharedTimes.PATH }.forEach { takeTimes(app, it) }
                items.release()
            }
        }
    }
}

/**
 * Keeps [WearLink]'s view of the watch current: a watch with Mithana appearing, connecting or
 * leaving, the watch saying whether it can alert on time, and times changed on it.
 */
class WearListener : com.google.android.gms.wearable.WearableListenerService() {
    override fun onCapabilityChanged(info: com.google.android.gms.wearable.CapabilityInfo) {
        // Reports the reachable nodes: being out of range is not «no watch» (the row stays).
        val reachable = info.nodes.map { it.id }.toSet()
        val new = WearLink.anyNew(this, reachable)
        WearLink.saveReachable(this, reachable)
        if (new) WearLink.push(this)
    }

    override fun onDataChanged(events: com.google.android.gms.wearable.DataEventBuffer) {
        for (e in events) {
            if (e.dataItem.uri.path == SharedTimes.PATH && e.type == com.google.android.gms.wearable.DataEvent.TYPE_CHANGED) {
                WearLink.takeTimes(this, e.dataItem)
            }
            if (e.dataItem.uri.path != WearLink.READY_PATH) continue
            if (e.type == com.google.android.gms.wearable.DataEvent.TYPE_CHANGED) WearLink.saveReady(this, e.dataItem)
            // Deleted: Mithana was removed from that watch.
            else WearLink.saveReady(this, e.dataItem.uri.host ?: continue, ready = false, asks = false)
        }
    }
}
