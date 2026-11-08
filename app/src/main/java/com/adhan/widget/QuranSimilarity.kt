package com.adhan.widget

/**
 * Ranks verbal similarities in the bundled Mushaf. Comparisons ignore vocalisation
 * and pause marks. The display uses the untouched text and the offsets of its words.
 */
internal class QuranSimilarity(texts: List<String>) {
    private data class Word(val key: String, val range: IntRange)
    private data class Verse(val words: List<Word>) {
        val keys = words.map { it.key }
    }
    private data class Candidate(val ayah: Int, val score: Double)

    data class Differences(val first: List<IntRange>, val second: List<IntRange>)

    private val verses = texts.map { Verse(words(it)) }

    /** Keep every repetition, followed by up to twelve close wording matches. */
    fun find(ayah: Int): List<Int> {
        val source = verses[ayah].keys
        val pairs = source.zipWithNext().toHashSet()
        val repetitions = mutableListOf<Int>()
        val related = mutableListOf<Candidate>()
        for ((other, verse) in verses.withIndex()) {
            if (other == ayah) continue
            val target = verse.keys
            if (source == target) {
                repetitions += other
                continue
            }
            val shorter = minOf(source.size, target.size)
            if (shorter < 3 || !(1 until target.size).any { (target[it - 1] to target[it]) in pairs }) continue
            val (aligned, longestRun) = measure(source, target)
            val overlap = 2.0 * aligned / (source.size + target.size)
            val sharedPhrase = longestRun.toDouble() / shorter
            if ((aligned >= 3 && overlap >= 0.58) || (longestRun >= 5 && sharedPhrase >= 0.45)) {
                related += Candidate(other, 0.75 * overlap + 0.25 * sharedPhrase)
            }
        }
        return repetitions + related.sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.ayah })
            .take(12).map { it.ayah }
    }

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

    private fun measure(a: List<String>, b: List<String>): Pair<Int, Int> {
        val alignment = IntArray(b.size + 1)
        val runs = IntArray(b.size + 1)
        var longest = 0
        for (word in a) {
            var diagonal = 0
            var previousRun = 0
            for (j in b.indices) {
                val same = word == b[j]
                val above = alignment[j + 1]
                alignment[j + 1] = if (same) diagonal + 1 else maxOf(above, alignment[j])
                diagonal = above
                val run = if (same) previousRun + 1 else 0
                previousRun = runs[j + 1]
                runs[j + 1] = run
                longest = maxOf(longest, run)
            }
        }
        return alignment.last() to longest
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
