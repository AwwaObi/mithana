package com.adhan.widget

/**
 * Tanzil's Uthmani text written with the marks of the King Fahd Complex's text, which its Hafs
 * font (res/font/kfgqpc_hafs.ttf) is made for. Every change is one mark for another, so the
 * length and every letter's place stay the same (tajweed places, search highlights, audio):
 * - sukun (ْ) → the mushaf's sukun (ۡ); the small rounded zero over a silent letter (۟) → ْ,
 *   which this font draws as that circle;
 * - a tanween before a small meem (iqlab) → its single vowel, the meem stays;
 * - any other tanween is the «sequential» one (ࣰ ࣱ ࣲ) unless the next letter, read on into
 *   the next ayah of the surah, is a throat letter or there is none.
 * Checked against the Complex's own text (Hafs 3.0): every sukun and tanween comes out the same.
 */
object HafsText {
    private const val THROAT = "ءأإآؤئٱاهعحغخ"

    private fun isMark(c: Char) =
        c in 'ؐ'..'ؚ' || c in 'ً'..'ٟ' || c == 'ٰ' ||
            c in 'ۖ'..'ۜ' || c in '۟'..'ۤ' || c in 'ۧ'..'ۨ' ||
            c in '۪'..'ۭ' || c in 'ࣰ'..'ࣲ'

    private fun isIqlab(c: Char) = c == 'ۢ' || c == 'ۭ'

    /** The first letter of [ayah], past the hizb sign; null when there is none. */
    fun firstLetter(ayah: String): Char? = ayah.firstOrNull { it != '۞' && it != ' ' && it != ' ' }

    /** Every ayah of [ayahs] (in order, 0..6235), where [suraStarts] holds each surah's first ayah. */
    fun convertAll(ayahs: List<String>, suraStarts: Set<Int>): Array<String> = Array(ayahs.size) { a ->
        val next = if (a + 1 < ayahs.size && (a + 1) !in suraStarts) firstLetter(ayahs[a + 1]) else null
        convert(ayahs[a], next)
    }

    /** [text] in the Complex's marks; [next] is the letter read after its end, if any. */
    fun convert(text: String, next: Char? = null): String {
        var out: CharArray? = null
        fun set(i: Int, c: Char) {
            (out ?: text.toCharArray().also { out = it })[i] = c
        }
        val n = text.length
        for (i in 0 until n) {
            when (val c = text[i]) {
                'ْ' -> set(i, 'ۡ')
                '۟' -> set(i, 'ْ')
                'ً', 'ٌ', 'ٍ' -> {
                    var j = i + 1
                    while (j < n && isMark(text[j]) && !isIqlab(text[j])) j++
                    if (j < n && isIqlab(text[j])) {
                        set(i, if (c == 'ً') 'َ' else if (c == 'ٌ') 'ُ' else 'ِ')
                        continue
                    }
                    // Past the alif (or alif maqsura) that carries a fathatan, then the gap and any pause mark.
                    while (j < n && (isMark(text[j]) || text[j] == 'ا' || text[j] == 'ى' || text[j] == 'ـ')) j++
                    while (j < n && (text[j] == ' ' || text[j] == ' ' || text[j] in 'ۖ'..'ۜ')) j++
                    val after = if (j < n) text[j] else next
                    if (after != null && after !in THROAT) {
                        set(i, if (c == 'ً') 'ࣰ' else if (c == 'ٌ') 'ࣱ' else 'ࣲ')
                    }
                }
            }
        }
        return out?.let { String(it) } ?: text
    }
}
