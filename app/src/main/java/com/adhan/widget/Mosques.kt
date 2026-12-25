package com.adhan.widget

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * The mosques around the user's city from OpenStreetMap (Overpass API). Only a rounded position
 * (two decimals, about a kilometre) leaves the phone; the distances are worked out here from the
 * exact one.
 */
object Mosques {
    class Mosque(val name: String, val lat: Double, val lng: Double, val km: Double, val bearing: Float)

    /** The main server, then a public mirror when it is busy. */
    private val APIS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    )
    const val RADIUS_M = 3000
    private const val KEEP = 7 * 24 * 3_600_000L

    /**
     * The query: mosques as points or outlines within [RADIUS_M] of the rounded position. All of them:
     * the server's limit cuts by map id, not by distance, so it would drop some of the nearest.
     */
    fun query(lat: Double, lng: Double): String {
        val la = "%.2f".format(java.util.Locale.ROOT, lat)
        val lo = "%.2f".format(java.util.Locale.ROOT, lng)
        val f = "[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"](around:$RADIUS_M,$la,$lo)"
        return "[out:json][timeout:40];(node$f;way$f;);out center;"
    }

    /** Mosques from the service's answer, nearest first, named in the app's language where tagged (pure, tested). */
    fun parse(text: String, lat: Double, lng: Double, lang: String): List<Mosque> {
        val els = JSONObject(text).optJSONArray("elements") ?: return emptyList()
        val out = mutableListOf<Mosque>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val c = e.optJSONObject("center")
            val la = if (e.has("lat")) e.getDouble("lat") else c?.optDouble("lat") ?: continue
            val lo = if (e.has("lon")) e.getDouble("lon") else c?.optDouble("lon") ?: continue
            val tags = e.optJSONObject("tags")
            val name = listOf("name:$lang", "name", "name:ar", "name:en")
                .firstNotNullOfOrNull { k -> tags?.optString(k)?.takeIf { it.isNotBlank() } }.orEmpty()
            out += Mosque(
                name, la, lo,
                QiblaFragment.distanceKm(lat, lng, la, lo),
                QiblaFragment.bearingTo(lat, lng, la, lo),
            )
        }
        return out.sortedBy { it.km }.distinctBy { "%.4f,%.4f".format(java.util.Locale.ROOT, it.lat, it.lng) }
    }

    /**
     * The mosques around (off the main thread): the last answer for this area if under a week old,
     * else the servers in turn. [done] gets null when none can be reached.
     */
    fun fetch(ctx: android.content.Context, lat: Double, lng: Double, lang: String, done: (List<Mosque>?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        val sp = ctx.applicationContext.getSharedPreferences("mosques", android.content.Context.MODE_PRIVATE)
        val area = query(lat, lng)
        Thread {
            val cached = sp.getString("json", null)?.takeIf {
                sp.getString("area", null) == area && System.currentTimeMillis() - sp.getLong("at", 0) < KEEP
            }?.takeIf(::complete)
            val text = cached ?: APIS.firstNotNullOfOrNull { ask(it, area) }?.also {
                sp.edit().putString("json", it).putString("area", area).putLong("at", System.currentTimeMillis()).apply()
            }
            val result = text?.let { runCatching { parse(it, lat, lng, lang) }.getOrNull() }
            main.post { done(result) }
        }.apply { isDaemon = true }.start()
    }

    /**
     * Whether [text] is the server's whole answer. Out of time or memory it still answers 200, with
     * no mosques (or some) and a remark: not to be shown as «none around», nor kept (pure, tested).
     */
    internal fun complete(text: String): Boolean = runCatching {
        val o = JSONObject(text)
        o.has("elements") && !o.optString("remark").contains("runtime error")
    }.getOrDefault(false)

    private fun ask(api: String, q: String): String? = runCatching {
                val c = (URL(api).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 45_000
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("User-Agent", "Mithana (Android)")
                }
                try {
                    c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
                    if (c.responseCode !in 200..299) null
                    else c.inputStream.bufferedReader().use { it.readText() }.takeIf(::complete)
                } finally {
                    c.disconnect()
                }
            }.getOrNull()

    fun countText(n: Int, km: Int) = when {
        n == 1 -> t("مسجد واحد خلال {0} كم", km)
        n == 2 -> t("مسجدان خلال {0} كم", km)
        countsFew(n) -> t("{0} مساجد خلال {1} كم", n, km)
        else -> t("{0} مسجداً خلال {1} كم", n, km)
    }

    /** «شمال شرق» from a bearing. */
    fun direction(deg: Float): String {
        val names = listOf("شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب")
        return t(names[(((deg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)])
    }
}

/** «أقرب المساجد»: a list around the city, each opening in the phone's maps. */
class MosquesFragment : Fragment(), WidePage {
    override val pageDp get() = 1040

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val loc = AppPrefs.location(ctx)
        val toolbar = MaterialToolbar(ctx).apply {
            title = t("أقرب المساجد")
            subtitle = loc.name
            setTitleTextAppearance(ctx, R.style.Text_PageTitle)
        }
        backOnToolbar(toolbar)
        val box = ColumnsLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            grid = true
            setPadding(dp(16), dp(4), dp(16), dp(24))
        }
        val status = TextView(ctx).apply {
            text = t("نبحث عن المساجد القريبة…")
            setTextAppearance(R.style.Text_BodyLarge)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(24), dp(8), dp(8))
        }
        box.addView(status)
        fun note() = TextView(ctx).apply {
            text = t("المصدر: خرائط OpenStreetMap ومساهموها، وقد لا تكون كل المساجد مسجّلة فيها.")
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(16), dp(8), 0)
        }
        fun load() {
            Mosques.fetch(ctx, loc.lat, loc.lng, L.lang) { list ->
            if (view == null) return@fetch
            when {
                list == null -> {
                    status.text = t("تعذّر الاتصال — تأكد من الإنترنت ثم ارجع لهذه الصفحة")
                    box.addView(com.google.android.material.button.MaterialButton(ctx).apply {
                        ColumnsLayout.span(this)
                        text = t("حاول مرة ثانية")
                        setOnClickListener {
                            box.removeAllViews()
                            status.text = t("نبحث عن المساجد القريبة…")
                            box.addView(status)
                            load()
                        }
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    })
                }
                list.isEmpty() -> status.text = t("ما لقينا مساجد مسجّلة على الخريطة حولك")
                else -> {
                    box.removeView(status)
                    box.addView(TextView(ctx).apply {
                        text = Mosques.countText(list.size, Mosques.RADIUS_M / 1000)
                        setTextAppearance(R.style.Text_Section)
                        setPadding(dp(8), dp(12), dp(8), dp(4))
                    })
                    list.take(40).forEach { m -> box.addView(row(m)) }
                }
            }
            box.addView(note())
            }
        }
        load()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            addView(toolbar)
            addView(zelligeStrip(ctx))
            addView(ScrollView(ctx).apply { addView(box) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun row(m: Mosques.Mosque): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val distance = if (m.km < 1) t("{0} م", (m.km * 1000).toInt() / 10 * 10) else t("{0} كم", "%.1f".format(java.util.Locale.ROOT, m.km))
        val name = m.name.ifBlank { t("المسجد") }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isClickable = true
            isFocusable = true
            contentDescription = "$name، $distance، ${Mosques.direction(m.bearing)}"
            background = cutShape(ctx.getColor(R.color.surface), 12 * d, d, ctx.getColor(R.color.outline))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
            addView(TextView(ctx).apply {
                text = name
                // A name in the other script still starts where the page does.
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setTextAppearance(R.style.Text_TitleMedium)
                setTextColor(ctx.getColor(R.color.on_surface))
            })
            addView(TextView(ctx).apply {
                text = L.digits("$distance · ${Mosques.direction(m.bearing)}")
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(ctx.getColor(R.color.on_surface_variant))
                setPadding(0, dp(4), 0, 0)
            })
            setOnClickListener {
                val label = Uri.encode(name)
                val geo = Uri.parse("geo:${m.lat},${m.lng}?q=${m.lat},${m.lng}($label)")
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, geo)) }.onFailure {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?mlat=${m.lat}&mlon=${m.lng}#map=18/${m.lat}/${m.lng}")))
                    }
                }
            }
        }
    }
}
