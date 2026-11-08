package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranAudioTest {
    @Test fun requestedRecitersFirstThenFiveMore() {
        assertEquals(listOf("ياسر الدوسري", "ماهر المعيقلي", "محمد أيوب"), QuranAudio.RECITERS.take(3).map { it.name })
        assertEquals(8, QuranAudio.RECITERS.size)
        assertEquals(8, QuranAudio.RECITERS.map { it.key }.toSet().size)
        assertEquals(8, QuranAudio.RECITERS.map { it.folder }.toSet().size)
    }

    @Test fun ayahFileNames() {
        val r = QuranAudio.reciter("muaiqly")
        assertEquals("https://everyayah.com/data/MaherAlMuaiqly128kbps/002255.mp3", QuranAudio.url(r, 2, 255))
        assertEquals("https://everyayah.com/data/MaherAlMuaiqly128kbps/114006.mp3", QuranAudio.url(r, 114, 6))
    }

    @Test fun basmalaBeforeEverySurahButTwo() {
        assertFalse(QuranAudio.needsBasmala(1))
        assertFalse(QuranAudio.needsBasmala(9))
        assertTrue(QuranAudio.needsBasmala(2))
        assertTrue(QuranAudio.needsBasmala(114))
    }

    @Test fun mediaIdsRoundTrip() {
        val r = QuranAudio.reciter("ayyoub")
        val ref = QuranAudio.parse(QuranAudio.ayahId(r, 261))!!
        assertEquals(r, ref.reciter)
        assertEquals(261, ref.ayah)
        val b = QuranAudio.parse(QuranAudio.basmalaId(r, 36))!!
        assertEquals(-1, b.ayah)
        assertEquals(36, b.basmalaOf)
        assertNull(QuranAudio.parse("unknown/12"))
        assertNull(QuranAudio.parse("nonsense"))
    }

    @Test fun unknownReciterFallsBackToFirst() {
        assertEquals(QuranAudio.RECITERS[0], QuranAudio.reciter("missing"))
    }

    @Test fun validIdsAtTheEdges() {
        val r = QuranAudio.RECITERS[0]
        assertEquals(0, QuranAudio.parse("${r.key}/0")!!.ayah)
        assertEquals(6235, QuranAudio.parse("${r.key}/6235")!!.ayah)
        assertEquals(1, QuranAudio.parse("${r.key}/b1")!!.basmalaOf)
        assertEquals(114, QuranAudio.parse("${r.key}/b114")!!.basmalaOf)
    }

    @Test fun ayahOutOfRangeIsRejected() {
        val k = QuranAudio.RECITERS[0].key
        assertNull(QuranAudio.parse("$k/6236"))
        assertNull(QuranAudio.parse("$k/9999"))
        assertNull(QuranAudio.parse("$k/-1"))
        assertNull(QuranAudio.parse("$k/99999999999"))
        assertNull(QuranAudio.parse("$k/2147483648"))
    }

    @Test fun basmalaOfInvalidSurahIsRejected() {
        val k = QuranAudio.RECITERS[0].key
        assertNull(QuranAudio.parse("$k/b0"))
        assertNull(QuranAudio.parse("$k/b115"))
        assertNull(QuranAudio.parse("$k/b-3"))
        assertNull(QuranAudio.parse("$k/b"))
    }

    @Test fun malformedIdsAreRejected() {
        val k = QuranAudio.RECITERS[0].key
        listOf(
            null, "", "/", "$k/", "$k/abc", "$k/+5", "$k/ 5", "$k/5 ", "$k/1.5", "$k/12/3",
            "$k/b1x", "$k/bb1", "unknown/5", "${k.uppercase()}/5", "$k/٥",
        ).forEach { assertNull("should reject: $it", QuranAudio.parse(it)) }
    }

    @Test fun basmalaStartsTheSurahUnlessRepeatingOrSteppingOn() {
        val r = QuranAudio.RECITERS[0]
        // Surah Al-Baqarah from its first ayah (index 7), basmala first.
        val ids = listOf(QuranAudio.basmalaId(r, 2), QuranAudio.ayahId(r, 7), QuranAudio.ayahId(r, 8))
        val first = QuranAudio.ayahId(r, 7)
        assertEquals(0, QuranAudio.startIndex(ids, first, whole = true, withBasmala = true, repeatAyah = false))
        // Repeat-ayah repeats the ayah, not the basmala.
        assertEquals(1, QuranAudio.startIndex(ids, first, whole = true, withBasmala = true, repeatAyah = true))
        // "Next" from the basmala goes on to the ayah.
        assertEquals(1, QuranAudio.startIndex(ids, first, whole = true, withBasmala = false, repeatAyah = false))
        // A single ayah never starts on a basmala.
        assertEquals(1, QuranAudio.startIndex(ids, first, whole = false, withBasmala = true, repeatAyah = false))
        // A later ayah starts on itself.
        assertEquals(2, QuranAudio.startIndex(ids, QuranAudio.ayahId(r, 8), whole = true, withBasmala = true, repeatAyah = false))
    }

    // ---- the queue for "next" / "previous" (ayah numbers as in the mushaf: Al-Fatiha 0..6, Al-Baqarah 7..292) ----

    private val r = QuranAudio.reciter("dosari")
    private fun q(
        target: Int, start: Int, end: Int, sura: Int, whole: Boolean = false, repeatAyah: Boolean = false,
        withBasmala: Boolean = true, intoNewSura: Boolean = false,
    ) = QuranAudio.queue(r, target, start, end, sura, whole, repeatSurah = false, withBasmala, repeatAyah, intoNewSura)

    @Test fun nextFromLastAyahOfAlFatihaStartsOnAlBaqarahBasmala() {
        for (whole in listOf(false, true)) {
            val queue = q(7, 7, 292, 2, whole = whole, intoNewSura = true)
            assertEquals(QuranAudio.basmalaId(r, 2), queue.ids[0])
            assertEquals(QuranAudio.ayahId(r, 7), queue.ids[1])
            assertEquals("starts on the basmala (whole=$whole)", 0, queue.start)
        }
    }

    @Test fun nextFromAtTawbahIntoYunusHasItsBasmala() {
        // At-Tawbah ends at 1363; Yunus (10) is 1364..1472.
        val queue = q(1364, 1364, 1472, 10, intoNewSura = true)
        assertEquals(listOf(QuranAudio.basmalaId(r, 10), QuranAudio.ayahId(r, 1364)), queue.ids)
        assertEquals(0, queue.start)
    }

    @Test fun nextIntoAtTawbahHasNoBasmala() {
        // Al-Anfal ends at 1234; At-Tawbah (9) is 1235..1363.
        val queue = q(1235, 1235, 1363, 9, whole = true, intoNewSura = true)
        assertEquals(QuranAudio.ayahId(r, 1235), queue.ids[0])
        assertEquals(0, queue.start)
    }

    @Test fun nextWithinASurahHasNoBasmala() {
        val queue = q(9, 7, 292, 2, withBasmala = false)
        assertEquals(listOf(QuranAudio.ayahId(r, 9)), queue.ids)
        assertEquals(0, q(9, 7, 292, 2, whole = true, withBasmala = false).start)
    }

    @Test fun repeatingAFirstAyahStartsOnTheAyah() {
        val whole = q(7, 7, 292, 2, whole = true, repeatAyah = true)
        assertEquals(QuranAudio.ayahId(r, 7), whole.ids[whole.start])
        val alone = q(7, 7, 292, 2, repeatAyah = true, intoNewSura = true)
        assertEquals(listOf(QuranAudio.ayahId(r, 7)), alone.ids)
    }

    @Test fun anAyahAloneOtherwiseHasNoBasmala() {
        // Tapping «استماع» on a first ayah without continuous playing plays just that ayah.
        assertEquals(listOf(QuranAudio.ayahId(r, 7)), q(7, 7, 292, 2).ids)
    }

    @Test fun continuousFromTheBasmalaQueuesTheWholeSurah() {
        val basmala = QuranAudio.parse(QuranAudio.basmalaId(r, 2))!!
        assertEquals(7..292, QuranAudio.rest(basmala, 7, 292))
        assertEquals(11..292, QuranAudio.rest(QuranAudio.parse(QuranAudio.ayahId(r, 10))!!, 7, 292))
        assertTrue(QuranAudio.rest(QuranAudio.parse(QuranAudio.ayahId(r, 292))!!, 7, 292).isEmpty())
    }
}
