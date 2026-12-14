package com.adhan.widget.wear

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService

/** Receives the phone's settings (place, method, alerts, language, digits) through the Data Layer. */
class SyncService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) {
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == PATH) {
                Sync.save(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
        }
    }

    companion object {
        const val PATH = "/mithana/settings"
    }
}

object Sync {
    /** Settings saved in this run of the app ([save]): a pull begun before one of them is stale. */
    private val saves = java.util.concurrent.atomic.AtomicInteger()

    /**
     * On opening the app: picks up settings that arrived while nothing was listening — unless newer
     * ones arrived ([SyncService]) while it was asking: its answer is then older, and dropped. (No
     * clock compared: the phone's may be set back; nothing kept across installs or phones.)
     */
    fun pull(ctx: Context) {
        val seen = saves.get()
        Wearable.getDataClient(ctx).dataItems.addOnSuccessListener { items ->
            synchronized(this) {
                if (saves.get() == seen) {
                    items.firstOrNull { it.uri.path == SyncService.PATH }?.let { save(ctx, DataMapItem.fromDataItem(it).dataMap) }
                }
            }
            items.release()
        }
    }

    @Synchronized
    fun save(ctx: Context, m: DataMap) {
        val stamp = m.getLong("stamp")
        val sp = WearSettings.sp(ctx)
        if (stamp != 0L && stamp == sp.getLong("stamp", -1L)) return  // already have this one
        saves.incrementAndGet()
        sp.edit()
            .putLong("stamp", stamp)
            .putString("lat_s", m.getDouble("lat").toString())
            .putString("lng_s", m.getDouble("lng").toString())
            .putString("zone", m.getString("zone"))
            .putString("city", m.getString("city"))
            .putString("method", m.getString("method")?.takeIf { it.isNotEmpty() })
            .putInt("hijri_offset", m.getInt("hijri_offset"))
            // The user's own minutes per time (none from an older phone app).
            .putString("adjust", m.getIntegerArrayList("adjust")?.joinToString(",") ?: "")
            .putBoolean("alerts", m.getBoolean("alerts"))
            .putString("prayers", m.getString("prayers") ?: "")
            .putInt("mode", m.getInt("mode"))
            .putBoolean("h24", m.getBoolean("h24"))
            .putBoolean("arabic_digits", m.getBoolean("arabic_digits"))
            .apply()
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
