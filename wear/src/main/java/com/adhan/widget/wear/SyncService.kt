package com.adhan.widget.wear

import android.app.LocaleManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.adhan.widget.SharedTimes

/** Receives the phone's settings (place, method, alerts, language, digits) through the Data Layer. */
class SyncService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) {
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == PATH) {
                Sync.save(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
        }
    }

    /** The phone asks, at an adhan that is the watch's alone, whether it will be felt here. */
    override fun onRequest(nodeId: String, path: String, request: ByteArray): Task<ByteArray>? {
        if (path != ASK_PATH) return null
        val yes = WearAlerts.willAlert(this, request.firstOrNull()?.toInt() ?: -1)
        return Tasks.forResult(byteArrayOf(if (yes) 1 else 0))
    }

    companion object {
        private const val ASK_PATH = "/mithana/ask"
        const val PATH = "/mithana/settings"
    }
}

object Sync {
    /** Settings saved in this run of the app ([save]): a pull begun before one of them is stale. */
    private val saves = java.util.concurrent.atomic.AtomicInteger()

    /**
     * On opening the app: picks up settings that arrived while nothing was listening — unless newer
     * ones arrived ([SyncService]) while it was asking: its answer is then older, and dropped. (No
     * clock compared: the phone's may be set back; nothing kept across installs or phones.) [done]: once it has been read, or couldn't be.
     */
    fun pull(ctx: Context, done: () -> Unit = {}) {
        sendTimes(ctx)  // a change the phone hasn't heard of yet, if there is one
        val seen = saves.get()
        Wearable.getDataClient(ctx).dataItems.addOnSuccessListener { items ->
            synchronized(this) {
                if (saves.get() == seen) {
                    // The latest, should a phone used before have left its own.
                    items.filter { it.uri.path == SyncService.PATH }.map { DataMapItem.fromDataItem(it).dataMap }
                        .maxByOrNull { it.getLong("stamp") }?.let { save(ctx, it) }
                }
            }
            items.release()
        }.addOnCompleteListener { done() }
    }

    /** When this version of the app was installed: an older one kept only the settings it knew of a message. */
    private fun installed(ctx: Context) = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime

    /** Sends a method or minutes changed here to the phone; the Data Layer keeps them until it is near. */
    fun sendTimes(ctx: Context) {
        val c = WearSettings.waitingChange(ctx) ?: return
        runCatching {
            val req = PutDataMapRequest.create(SharedTimes.PATH)
            req.dataMap.apply {
                putLong("at", c.at)
                putString("method", c.method)
                putIntegerArrayList("adjust", ArrayList(c.minutes))
                putDouble("lat", c.lat)
                putDouble("lng", c.lng)
            }
            Wearable.getDataClient(ctx).putDataItem(req.asPutDataRequest().setUrgent())
        }
    }

    @Synchronized
    fun save(ctx: Context, m: DataMap) {
        val stamp = m.getLong("stamp")
        val sp = WearSettings.sp(ctx)
        val installed = installed(ctx)
        if (stamp != 0L && stamp == sp.getLong("stamp", -1L) && installed == sp.getLong("read_by", 0L)) return  // already have this one
        saves.incrementAndGet()
        // A change made here that the phone hasn't seen yet stays; seen, the phone's settings say what came of it.
        val seen = if (m.containsKey(SharedTimes.SEEN)) m.getLong(SharedTimes.SEEN) else null
        val own = sp.getLong(WearSettings.CHANGED, 0L)
        val keep = seen != null && SharedTimes.waiting(own, seen)
        val moved = WearSettings.synced(ctx) && WearSettings.otherCity(WearSettings.place(ctx), m.getDouble("lat"), m.getDouble("lng"))
        sp.edit()
            .putLong("stamp", stamp)
            .putLong("read_by", installed)
            .putString("lat_s", m.getDouble("lat").toString())
            .putString("lng_s", m.getDouble("lng").toString())
            .putString("zone", m.getString("zone"))
            .putString("city", m.getString("city"))
            .putBoolean(WearSettings.PLACED, m.getBoolean("placed", true))  // an older phone app doesn't say
            .putInt("hijri_offset", m.getInt("hijri_offset"))
            .apply { if (moved) putLong(WearSettings.PLACE_CHANGED, System.currentTimeMillis()) }
            .apply {
                if (seen == null) remove(SharedTimes.SEEN) else putLong(SharedTimes.SEEN, seen)
                if (keep) return@apply
                remove(WearSettings.CHANGED)
                putString("method", m.getString("method")?.takeIf { it.isNotEmpty() })
                // The user's own minutes per time (none from an older phone app).
                putString("adjust", m.getIntegerArrayList("adjust")?.joinToString(",") ?: "")
            }
            .putBoolean("alerts", m.getBoolean("alerts"))
            .putString("prayers", m.getString("prayers") ?: "")
            .putInt("mode", m.getInt("mode"))
            // The alerts besides the adhan (none from an older phone app).
            .putString("reminders", m.getString("reminders") ?: "")
            .putBoolean("iqama_alert", m.getBoolean("iqama_alert"))
            .putString("iqama_minutes", m.getString("iqama_minutes") ?: "")
            .putString("nudges", m.getString("nudges") ?: "")
            .putString("nudge_minutes", m.getString("nudge_minutes") ?: "")
            .putBoolean("h24", m.getBoolean("h24"))
            .putBoolean("arabic_digits", m.getBoolean("arabic_digits"))
            .apply()
        // Heard: nothing is left waiting that a phone set up later would take for new.
        if (own != 0L && !keep) runCatching { Wearable.getDataClient(ctx).deleteDataItems(Uri.Builder().scheme("wear").path(SharedTimes.PATH).build()) }
        applyLanguage(ctx, m.getString("lang"))
        WearAlerts.refreshAll(ctx)
    }

    /** The watch app speaks the phone app's language (Wear OS 4+). */
    private fun applyLanguage(ctx: Context, lang: String?) {
        if (lang.isNullOrEmpty() || Build.VERSION.SDK_INT < 33) return
        val lm = ctx.getSystemService(LocaleManager::class.java)
        val tag = if (lang == "in") "id" else lang
        if (lm.applicationLocales.toLanguageTags() != tag) lm.applicationLocales = LocaleList.forLanguageTags(tag)
    }
}
