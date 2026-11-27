package com.adhan.widget

import android.content.Context
import org.json.JSONObject

/**
 * The Quran text (Tanzil Project, Uthmani script, verbatim in assets/quran; held in memory in
 * the King Fahd Complex's marks for its Hafs font, see [HafsText]) and its index of
 * surahs, juz, quarters and the 604 pages of the Madani mushaf. Ayahs are numbered 0..6235.
 */
object QuranData {
    class Sura(val name: String, val ayas: Int, val start: Int, val meccan: Boolean)

    lateinit var ayahs: Array<String>
        private set
    lateinit var suras: List<Sura>
        private set
    lateinit var juz: IntArray
        private set
    lateinit var quarters: IntArray
        private set
    lateinit var pages: IntArray
        private set
    @Volatile
    var loaded = false
        private set

    /** Reads the assets once (a few hundred ms); call off the main thread. */
    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        val list = ArrayList<String>(6236)
        ctx.assets.open("quran/quran-uthmani.txt").bufferedReader().useLines { lines ->
            lines.forEach { line ->
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                list += line.substring(line.indexOf('|', line.indexOf('|') + 1) + 1)
            }
        }
        val json = JSONObject(ctx.assets.open("quran/index.json").bufferedReader().readText())
        val s = json.getJSONArray("suras")
        suras = (0 until s.length()).map {
            val a = s.getJSONArray(it)
            Sura(a.getString(0), a.getInt(1), a.getInt(2), a.getString(3) == "M")
        }
        ayahs = HafsText.convertAll(list, suras.map { it.start }.toHashSet())
        fun ints(name: String) = json.getJSONArray(name).let { a -> IntArray(a.length()) { a.getInt(it) } }
        juz = ints("juz")
        quarters = ints("quarters")
        pages = ints("pages")
        loaded = true
    }

    /** Index of the last start ≤ [ayah] in a sorted list of starts. */
    private fun indexIn(starts: IntArray, ayah: Int): Int {
        var i = java.util.Arrays.binarySearch(starts, ayah)
        if (i < 0) i = -i - 2
        return i.coerceAtLeast(0)
    }

    fun suraOf(ayah: Int) = indexIn(IntArray(suras.size) { suras[it].start }, ayah)
    fun pageOf(ayah: Int) = indexIn(pages, ayah)
    fun juzOf(ayah: Int) = indexIn(juz, ayah)
    fun hizbOf(ayah: Int) = indexIn(quarters, ayah) / 4

    /** The basmala as written in the text (it is Al-Fatiha's first ayah). */
    val basmala: String get() = ayahs[0]

    /** Ayah text for display: the first ayah of a surah carries the basmala, shown in the header instead. */
    fun display(ayah: Int): String {
        val sura = suraOf(ayah)
        val text = ayahs[ayah]
        if (ayah != suras[sura].start || sura == 0 || sura == 8) return text
        return stripBasmala(text, basmala)
    }

    /** Diacritics and Quranic marks, ignored when comparing letters. */
    private fun isMark(c: Char) = c in '\u064B'..'\u065F' || c == '\u0670' || c in '\u06D6'..'\u06ED' || c == '\u0640' || c in '\u08F0'..'\u08F2'

    /**
     * [text] without a leading basmala, compared by letters only: some surahs write it with
     * other marks (At-Tin and Al-Qadr have «بِّسْمِ» with a shadda). The text itself is untouched.
     */
    fun stripBasmala(text: String, basmala: String): String {
        val want = basmala.filterNot(::isMark)
        var matched = 0
        var i = 0
        while (i < text.length && matched < want.length) {
            val c = text[i]
            if (!isMark(c)) {
                if (c != want[matched]) return text
                matched++
            }
            i++
        }
        if (matched < want.length) return text
        while (i < text.length && isMark(text[i])) i++  // marks on the basmala's last letter
        return text.substring(i).trimStart()
    }

    /** A pause mark or the sajdah sign: written as a word of its own after the word it belongs to. */
    private fun followsItsWord(c: Char) = c in '\u06D6'..'\u06DC' || c == '\u06E9'

    /**
     * [text] for laying out in lines: the space before a pause mark or sajdah sign, and the one
     * after the hizb sign (۞), becomes a no-break space, so no line starts with a mark or ends on
     * the hizb sign, away from its word. The length and every other letter stay the same.
     */
    fun tied(text: String): String {
        var out: CharArray? = null
        for (i in text.indices) {
            if (text[i] != ' ') continue
            val markNext = i + 1 < text.length && followsItsWord(text[i + 1]) && (i + 2 == text.length || text[i + 2] == ' ')
            val hizbBefore = i > 0 && text[i - 1] == '\u06DE'
            if (markNext || hizbBefore) (out ?: text.toCharArray().also { out = it })[i] = '\u00A0'
        }
        return out?.let { String(it) } ?: text
    }

    /** 123 → ١٢٣ */
    fun arabicDigits(n: Int) = n.toString().map { '٠' + (it - '0') }.joinToString("")
}
