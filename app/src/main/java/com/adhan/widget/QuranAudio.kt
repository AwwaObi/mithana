package com.adhan.widget

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/**
 * Quran recitation: one audio file per ayah from EveryAyah (everyayah.com, 128 kbps MP3 named
 * SSSAAA.mp3), so tapping an ayah plays exactly that ayah. Files have no basmala at a surah's
 * start (checked: x001 is the length of the ayah alone), so it is played from Al-Fatiha's first
 * file before every surah except Al-Fatiha and At-Tawbah.
 */
object QuranAudio {
    /** [folder] is the reciter's directory on EveryAyah. */
    data class Reciter(val key: String, val name: String, val folder: String)

    /** All checked on EveryAyah (files exist; the first ayah of a surah carries no basmala). */
    val RECITERS = listOf(
        Reciter("dosari", t("ياسر الدوسري"), "Yasser_Ad-Dussary_128kbps"),
        Reciter("muaiqly", t("ماهر المعيقلي"), "MaherAlMuaiqly128kbps"),
        Reciter("ayyoub", t("محمد أيوب"), "Muhammad_Ayyoub_128kbps"),
        Reciter("afasy", t("مشاري العفاسي"), "Alafasy_128kbps"),
        Reciter("sudais", t("عبدالرحمن السديس"), "Abdurrahmaan_As-Sudais_192kbps"),
        Reciter("shuraim", t("سعود الشريم"), "Saood_ash-Shuraym_128kbps"),
        Reciter("husary", t("محمود خليل الحصري"), "Husary_128kbps"),
        Reciter("minshawi", t("محمد صديق المنشاوي"), "Minshawy_Murattal_128kbps"),
    )

    const val SOURCE = "everyayah.com"
    private const val BASE = "https://everyayah.com/data/"

    /** Basmala item ids carry this mark instead of an ayah number. */
    private const val BASMALA = "b"

    fun reciter(key: String?) = RECITERS.firstOrNull { it.key == key } ?: RECITERS[0]

    fun fileName(sura: Int, aya: Int) = String.format(java.util.Locale.ROOT, "%03d%03d.mp3", sura, aya)

    /** File of surah [sura] (1-based) ayah [aya] (1-based). */
    fun url(r: Reciter, sura: Int, aya: Int): String = BASE + r.folder + "/" + fileName(sura, aya)

    /** Address of one of the reciter's files by its name ("002255.mp3"). */
    fun urlOf(r: Reciter, fileName: String): String = BASE + r.folder + "/" + fileName

    /** Where a downloaded reciter's files are kept (the app's private storage). */
    fun localDir(ctx: Context, r: Reciter) = java.io.File(ctx.filesDir, "recitations/${r.folder}")

    fun localFile(ctx: Context, r: Reciter, sura: Int, aya: Int) = java.io.File(localDir(ctx, r), fileName(sura, aya))

    /** Surahs that start with a separately recited basmala (not Al-Fatiha, not At-Tawbah). */
    fun needsBasmala(sura: Int) = sura != 1 && sura != 9

    // ---- media ids: "reciter/ayah" for an ayah (0..6235), "reciter/b<sura>" for a basmala ----

    data class Ref(val reciter: Reciter, val ayah: Int, val basmalaOf: Int)

    fun ayahId(r: Reciter, ayah: Int) = "${r.key}/${ayah}"
    fun basmalaId(r: Reciter, sura: Int) = "${r.key}/${BASMALA}${sura}"

    /** Ayahs are numbered 0..6235 across the whole Quran; surahs 1..114. */
    const val AYAH_COUNT = 6236
    const val SURA_COUNT = 114

    /** Digits only: no sign, no spaces, short enough not to overflow. */
    private fun number(s: String): Int? =
        if (s.isEmpty() || s.length > 4 || !s.all { it in '0'..'9' }) null else s.toInt()

    /**
     * Reads a media id; anything malformed or out of range (an ayah outside 0..6235, a basmala
     * of a surah outside 1..114, an unknown reciter) gives null, so it is never played.
     */
    fun parse(id: String?): Ref? {
        val parts = id?.split('/') ?: return null
        if (parts.size != 2) return null
        val r = RECITERS.firstOrNull { it.key == parts[0] } ?: return null
        return if (parts[1].startsWith(BASMALA)) {
            val sura = number(parts[1].substring(BASMALA.length)) ?: return null
            if (sura !in 1..SURA_COUNT) return null
            Ref(r, -1, sura)
        } else {
            val ayah = number(parts[1]) ?: return null
            if (ayah !in 0 until AYAH_COUNT) return null
            Ref(r, ayah, 0)
        }
    }

    /**
     * The address of a media id (rebuilt in the service, which receives ids only): the file on
     * the phone when the reciter was downloaded, else the internet.
     */
    fun uriOf(ctx: Context, id: String): Uri? {
        val ref = parse(id) ?: return null
        val (sura, aya) = if (ref.ayah < 0) 1 to 1 else {
            val s = QuranData.suraOf(ref.ayah)
            (s + 1) to (ref.ayah - QuranData.suras[s].start + 1)
        }
        val local = localFile(ctx, ref.reciter, sura, aya)
        return if (local.exists() && local.length() > 0) Uri.fromFile(local) else Uri.parse(url(ref.reciter, sura, aya))
    }

    /** A playable item with its title for the notification and lock screen. */
    fun item(ctx: Context, id: String): MediaItem {
        val ref = requireNotNull(parse(id)) { "invalid media id" }
        val sura = if (ref.ayah < 0) ref.basmalaOf - 1 else QuranData.suraOf(ref.ayah)
        val s = QuranData.suras[sura]
        val title = if (ref.ayah < 0) t("سورة {0} · البسملة", s.name)
        else t("سورة {0} · الآية {1}", s.name, QuranData.arabicDigits(ref.ayah - s.start + 1))
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(uriOf(ctx, id))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(ref.reciter.name)
                    .setAlbumTitle(t("سورة {0}", s.name))
                    .setExtras(Bundle().apply { putInt("sura", sura) })
                    .build(),
            )
            .build()
    }

    /**
     * Ayahs [from]..[to] (inclusive, same surah), with the basmala first when [from] opens a surah
     * that has one.
     */
    fun items(ctx: Context, r: Reciter, from: Int, to: Int): List<MediaItem> {
        val sura = QuranData.suraOf(from)
        val ids = ArrayList<String>()
        if (from == QuranData.suras[sura].start && needsBasmala(sura + 1)) ids += basmalaId(r, sura + 1)
        for (a in from..to) ids += ayahId(r, a)
        return ids.map { item(ctx, it) }
    }

    /**
     * Where playing starts in [ids] for [target] (an ayah id): on the basmala just before it only
     * when playing on through the surah ([whole]), when [withBasmala], and not when repeating the
     * ayah (that would repeat the basmala instead).
     */
    fun startIndex(ids: List<String>, target: String, whole: Boolean, withBasmala: Boolean, repeatAyah: Boolean): Int {
        val at = ids.indexOf(target).coerceAtLeast(0)
        val basmalaBefore = at >= 1 && parse(ids[at - 1])?.ayah == -1
        return if (basmalaBefore && whole && withBasmala && !repeatAyah) at - 1 else at
    }

    fun lastAyahOf(sura: Int) = QuranData.suras[sura].start + QuranData.suras[sura].ayas - 1

    /**
     * The ayahs to queue after [last] to go on to the end of its surah, whose ayahs are
     * [start]..[end]: after a basmala, the whole surah; after an ayah, the ones that follow it.
     */
    fun rest(last: Ref, start: Int, end: Int): IntRange = (if (last.ayah < 0) start else last.ayah + 1)..end

    /** What is queued to play ayah [target]: the ids, and where playing starts. */
    data class Queue(val ids: List<String>, val start: Int)

    /**
     * The queue for ayah [target] of the surah numbered [suraNumber] (its ayahs [suraStart]..[suraEnd]):
     * on to the surah's end when [whole], the whole surah when [repeatSurah], else the ayah alone.
     * The surah's basmala comes first when the queue starts at its first ayah, except that an ayah
     * played alone gets it only when "next" has just crossed into its surah ([intoNewSura]).
     * Playing starts on the basmala as [startIndex] decides (never when repeating one ayah).
     */
    fun queue(
        r: Reciter, target: Int, suraStart: Int, suraEnd: Int, suraNumber: Int,
        whole: Boolean, repeatSurah: Boolean, withBasmala: Boolean, repeatAyah: Boolean, intoNewSura: Boolean,
    ): Queue {
        val from = if (repeatSurah) suraStart else target
        val to = if (whole || repeatSurah) suraEnd else target
        val ids = ArrayList<String>()
        val opensSura = from == suraStart && needsBasmala(suraNumber)
        if (opensSura && (whole || repeatSurah || (intoNewSura && !repeatAyah))) ids += basmalaId(r, suraNumber)
        for (a in from..to) ids += ayahId(r, a)
        val start = startIndex(ids, ayahId(r, target), whole || repeatSurah || intoNewSura, withBasmala, repeatAyah)
        return Queue(ids, start)
    }

    // ---- choices, kept with the other Quran settings ----

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("quran", Context.MODE_PRIVATE)

    fun reciter(ctx: Context) = reciter(prefs(ctx).getString("reciter", null))
    fun setReciter(ctx: Context, key: String) = prefs(ctx).edit().putString("reciter", key).apply()

    /** On: playing continues ayah after ayah to the surah's end, then stops. Off: only what was chosen. */
    fun continuous(ctx: Context) = prefs(ctx).getBoolean("continuous", true)
    fun setContinuous(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("continuous", v).apply()

    const val REPEAT_OFF = 0
    const val REPEAT_AYAH = 1
    const val REPEAT_SURAH = 2

    fun repeat(ctx: Context) = prefs(ctx).getInt("repeat", REPEAT_OFF)
    fun setRepeat(ctx: Context, v: Int) = prefs(ctx).edit().putInt("repeat", v).apply()
}
