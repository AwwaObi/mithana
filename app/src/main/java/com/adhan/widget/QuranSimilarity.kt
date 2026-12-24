package com.adhan.widget

/**
 * The words that differ between verses of the bundled Mushaf. Comparisons ignore vocalisation
 * and pause marks. The display uses the untouched text and the offsets of its words.
 */
internal class QuranSimilarity(texts: List<String>) {
    private data class Word(val key: String, val range: IntRange)
    private data class Verse(val words: List<Word>) {
        val keys = words.map { it.key }
    }

    data class Differences(val first: List<IntRange>, val second: List<IntRange>)

    private val verses = texts.map { Verse(words(it)) }

    /** Align the ordered words, marking only the words that could not be aligned. */
    fun differences(first: Int, second: Int): Differences {
        val a = verses[first]
        val b = verses[second]
        val lcs = Array(a.keys.size + 1) { IntArray(b.keys.size + 1) }
        for (i in a.keys.indices.reversed()) {
            for (j in b.keys.indices.reversed()) {
                lcs[i][j] = if (a.keys[i] == b.keys[j]) 1 + lcs[i + 1][j + 1]
                else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
        var i = 0
        var j = 0
        val aChanged = mutableListOf<IntRange>()
        val bChanged = mutableListOf<IntRange>()
        while (i < a.keys.size && j < b.keys.size) {
            when {
                a.keys[i] == b.keys[j] -> { i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> aChanged += a.words[i++].range
                else -> bChanged += b.words[j++].range
            }
        }
        aChanged += a.words.drop(i).map { it.range }
        bChanged += b.words.drop(j).map { it.range }
        return Differences(aChanged, bChanged)
    }

    private companion object {
        val chunks = Regex("\\S+")

        fun words(text: String): List<Word> = chunks.findAll(text).mapNotNull { word ->
            val key = buildString {
                for (c in word.value) {
                    when (c) {
                        '\u0654', '\u0655' -> append(c) // Hamza is part of the word.
                        in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED', '\u0640' -> Unit
                        'ٱ' -> append('ا')
                        else -> if (c.isLetter()) append(c)
                    }
                }
            }
            key.takeIf { it.isNotEmpty() }?.let { Word(it, word.range) }
        }.toList()
    }
}
