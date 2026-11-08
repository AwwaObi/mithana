package com.adhan.widget

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The tafsirs, as published on Quran.com and served by its public API (api.quran.com/api/v4, no
 * key needed). Ids checked against /resources/tafsirs?language=ar and by fetching ayahs:
 * 16 Al-Muyassar, 14 Ibn Kathir, 91 Al-Sa'di, 15 Al-Tabari, 90 Al-Qurtubi, all in Arabic. Each
 * ayah is fetched once, then read from the phone. The text is shown as given, under its own
 * book's name; nothing is summarised or merged.
 */
object Tafsir {
    /** [id] is the Quran.com id; [tab] is its short name. */
    data class Source(val id: Int, val key: String, val title: String, val author: String, val tab: String)

    val MUYASSAR = Source(16, "muyassar", t("التفسير الميسر"), t("نخبة من العلماء — مجمع الملك فهد لطباعة المصحف الشريف"), t("الميسر"))

    val SOURCES = listOf(
        MUYASSAR,
        Source(14, "ibnkathir", t("تفسير ابن كثير"), t("الحافظ ابن كثير (ت ٧٧٤هـ)"), t("ابن كثير")),
        Source(91, "saadi", t("تفسير السعدي"), t("عبد الرحمن بن ناصر السعدي (ت ١٣٧٦هـ)"), t("السعدي")),
        Source(15, "tabari", t("تفسير الطبري"), t("محمد بن جرير الطبري (ت ٣١٠هـ)"), t("الطبري")),
        Source(90, "qurtubi", t("تفسير القرطبي"), t("محمد بن أحمد القرطبي (ت ٦٧١هـ)"), t("القرطبي")),
    )

    const val PROVIDER = "Quran.com (api.quran.com)"
    private const val API = "https://api.quran.com/api/v4/tafsirs/"

    /** Address of tafsir [s] for surah [sura] ayah [aya] (both 1-based). */
    fun url(s: Source, sura: Int, aya: Int) = "${API}${s.id}/by_ayah/${sura}:${aya}"

    /** [html] as sent (some books use simple HTML); [ayahKeys] = the ayahs this passage covers. */
    data class Entry(val html: String, val ayahKeys: List<String>, val resourceName: String)

    /** Reads the API's answer; null when it isn't the expected shape. */
    fun parse(json: String): Entry? = runCatching {
        val t = JSONObject(json).getJSONObject("tafsir")
        val verses = t.optJSONObject("verses")
        val keys = verses?.keys()?.asSequence()?.toList().orEmpty()
        Entry(t.optString("text", ""), keys, t.optString("resource_name", ""))
    }.getOrNull()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("quran", Context.MODE_PRIVATE)
    fun preferred(ctx: Context): Source =
        SOURCES.firstOrNull { it.key == prefs(ctx).getString("tafsir", null) } ?: SOURCES[0]
    fun setPreferred(ctx: Context, s: Source) = prefs(ctx).edit().putString("tafsir", s.key).apply()

    private fun cacheFile(ctx: Context, s: Source, sura: Int, aya: Int) =
        File(File(ctx.cacheDir, "tafsir/${s.key}").apply { mkdirs() }, "${sura}_${aya}.json")

    class LoadError(val offline: Boolean) : Exception()

    /**
     * Tafsir [s] of the ayah (blocking: call off the main thread). Read once from the internet,
     * then from the phone's cache. Throws [LoadError].
     */
    fun load(ctx: Context, s: Source, sura: Int, aya: Int): Entry {
        val file = cacheFile(ctx, s, sura, aya)
        if (file.exists()) parse(file.readText())?.let { return it }
        val conn = (URL(url(s, sura, aya)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
        }
        val body = try {
            if (conn.responseCode != 200) throw LoadError(offline = false)
            conn.inputStream.bufferedReader().readText()
        } catch (e: LoadError) {
            throw e
        } catch (e: java.io.IOException) {
            throw LoadError(offline = true)
        } finally {
            conn.disconnect()
        }
        val entry = parse(body) ?: throw LoadError(offline = false)
        runCatching { file.writeText(body) }
        return entry
    }

    /** Light clean-up for display: keeps paragraphs, drops the API's styling classes. */
    fun toDisplay(html: String): CharSequence {
        val looksHtml = html.contains('<')
        val source = if (looksHtml) html else html.replace("\n", "<br>")
        return androidx.core.text.HtmlCompat.fromHtml(source, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT)
            .trim()
    }
}
