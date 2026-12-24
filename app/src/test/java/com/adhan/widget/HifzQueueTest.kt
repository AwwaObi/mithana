package com.adhan.widget

import androidx.media3.exoplayer.ExoPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The memorisation repeat as a plan (same order as before) and its queue in a real player (M25). */
@RunWith(RobolectricTestRunner::class)
class HifzQueueTest {
    private val ctx get() = RuntimeEnvironment.getApplication()

    @Test fun planReadsTheSameItemsAsTheWholeList() {
        for ((first, last, rounds, each, basmala) in listOf(
            listOf(0, 6, 3, 2, 1), listOf(10, 10, 1, 1, 0), listOf(7, 293, 2, 3, 2), listOf(100, 104, 4, 20, 0),
        )) {
            val plan = Hifz.Plan.of(first, last, rounds, each, basmala)
            val whole = ArrayList<Int>()
            if (basmala > 0) whole += -1
            repeat(rounds) { for (a in first..last) repeat(each) { whole += a } }
            assertEquals(whole.size, plan.size)
            assertEquals(whole, (0 until plan.size).map(plan::ayahAt))
        }
    }

    @Test fun theLongestRepeatIsCountedNotBuilt() {
        // Al-Baqarah whole, each ayah 20 times, 50 rounds, with the basmala: 286,001 items.
        assertEquals(286_001, Hifz.Plan.of(7, 292, 50, 20, 2).size)
    }

    @Test fun planSurvivesItsWrittenFormAndRefusesAnythingElse() {
        val plan = Hifz.Plan.of(7, 292, 50, 20, 2)
        assertEquals(plan, Hifz.Plan.decode(plan.encode()))
        for (bad in listOf(null, "", "1:2:3", "a:b:c:d:e", "5:4:1:1:0", "0:6236:1:1:0", "0:1:0:1:0", "0:1:1:21:0", "0:1:1:1:115")) {
            assertNull(bad, Hifz.Plan.decode(bad))
        }
    }

    @Test fun queueIsToppedUpWhenLowAndTrimmedBehind() {
        QuranData.load(ctx)
        val reciter = QuranAudio.reciter(ctx)
        val plan = Hifz.Plan.of(7, 292, 50, 20, 2)
        val p = ExoPlayer.Builder(ctx).build()
        try {
            p.setMediaItems(HifzQueue.items(ctx, plan, reciter, 0))
            assertEquals(HifzQueue.BATCH, p.mediaItemCount)
            assertEquals(QuranAudio.basmalaId(reciter, 2), p.getMediaItemAt(0).mediaId)
            assertNull("plenty left", HifzQueue.topUpFrom(p))

            p.seekTo(HifzQueue.BATCH - HifzQueue.LOW + 1, 0)
            assertEquals(HifzQueue.BATCH, HifzQueue.topUpFrom(p))
            p.addMediaItems(HifzQueue.items(ctx, plan, reciter, HifzQueue.BATCH))
            assertNull(HifzQueue.topUpFrom(p))
            assertEquals(QuranAudio.ayahId(reciter, plan.ayahAt(HifzQueue.BATCH)), p.getMediaItemAt(HifzQueue.BATCH).mediaId)

            // Far into the queue: what was heard long ago goes, a few hundred stay for «previous».
            p.seekTo(2 * HifzQueue.BATCH - 1, 0)
            assertEquals(2 * HifzQueue.BATCH - 1 - HifzQueue.BEHIND, HifzQueue.trimBefore(p))

            // Something else queued after the repeat (or the queue replaced): never topped up.
            p.addMediaItem(QuranAudio.item(ctx, QuranAudio.ayahId(reciter, 300)))
            assertNull(HifzQueue.topUpFrom(p))
        } finally {
            p.release()
        }
    }

    @Test fun theLastBatchStopsAtThePlansEnd() {
        QuranData.load(ctx)
        val reciter = QuranAudio.reciter(ctx)
        val plan = Hifz.Plan.of(0, 2, 2, 2, 0)  // 12 items
        val p = ExoPlayer.Builder(ctx).build()
        try {
            p.setMediaItems(HifzQueue.items(ctx, plan, reciter, 0))
            assertEquals(12, p.mediaItemCount)
            p.seekTo(11, 0)
            assertNull("all of it is queued", HifzQueue.topUpFrom(p))
        } finally {
            p.release()
        }
    }
}
