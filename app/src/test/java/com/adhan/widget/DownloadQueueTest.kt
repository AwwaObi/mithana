package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class DownloadQueueTest {
    @Test fun secondTapWhileFetchingAsksNothingMore() {
        val q = DownloadQueue<String>()
        assertEquals(DownloadQueue.Start.RUN, q.request("afasy", 1))
        assertEquals(DownloadQueue.Start.BUSY, q.request("afasy", 2))
        var stoppedWith = -1
        assertNull(q.finished { stoppedWith = it })
        assertEquals(2, stoppedWith)
    }

    @Test fun resumeAfterStopRunsOnceAfterTheOldOneEnds() {
        val q = DownloadQueue<String>()
        q.request("afasy", 1)
        assertTrue(!q.stop())  // still running: the service stays
        q.windingDown()
        assertEquals(DownloadQueue.Start.QUEUED, q.request("afasy", 2))
        assertEquals(DownloadQueue.Start.QUEUED, q.request("afasy", 3))  // the same one, still once
        var idle = false
        assertEquals("afasy", q.finished { idle = true })
        assertTrue(!idle)
        assertEquals("afasy", q.current())
        assertNull(q.finished { idle = true })
        assertTrue(idle)
    }

    @Test fun stopDropsAWaitingResume() {
        val q = DownloadQueue<String>()
        q.request("afasy", 1)
        q.windingDown()
        q.request("afasy", 2)
        q.stop()
        var idle = false
        assertNull(q.finished { idle = true })
        assertTrue(idle)
    }

    @Test fun stopAfterTheResumeIsTakenButBeforeItBeginsApplies() {
        val q = DownloadQueue<String>()
        q.request("afasy", 1)
        q.windingDown()
        q.request("afasy", 2)
        assertEquals("afasy", q.finished {})  // the worker took the resume…
        assertTrue(!q.stop())                  // …stop arrives before begin(): the service stays to end it
        assertTrue(q.stopRequested())          // begin() sees it after resetting its flags
    }

    @Test fun stopBeforeTheResumeIsTakenDropsIt() {
        val q = DownloadQueue<String>()
        q.request("afasy", 1)
        q.windingDown()
        q.request("afasy", 2)
        q.stop()
        var idle = false
        assertNull(q.finished { idle = true })
        assertTrue(idle)
    }

    @Test fun aNewDownloadStartsUnstopped() {
        val q = DownloadQueue<String>()
        q.stop()
        q.request("afasy", 1)
        assertTrue(!q.stopRequested())
    }

    /**
     * The worker beginning a resume (reset its stop flag, then ask the queue) against a stop
     * (record it in the queue, then set the flag), in every order: a stop that came after the
     * resume was taken always leaves the download stopped.
     */
    @Test fun stopRacingBeginAlwaysHolds() {
        repeat(5_000) {
            val q = DownloadQueue<String>()
            q.request("afasy", 1)
            q.windingDown()
            q.request("afasy", 2)
            val taken = q.finished {}
            assertEquals("afasy", taken)
            val stopping = java.util.concurrent.atomic.AtomicBoolean(true)  // left from the old run
            val go = CountDownLatch(1)
            val worker = thread {
                go.await()
                stopping.set(false)                       // begin(): fresh flags
                if (q.stopRequested()) stopping.set(true) // …then the stop check
            }
            val stop = thread {
                go.await()
                q.stop()
                stopping.set(true)
            }
            go.countDown()
            worker.join()
            stop.join()
            assertTrue("stop must hold", stopping.get())
        }
    }

    /**
     * A resume arriving at the very moment the old download ends: whichever goes first, the
     * resume runs exactly once, and the service is told to end only when it doesn't.
     */
    @Test fun resumeRacingTheEndRunsExactlyOnce() {
        repeat(5_000) {
            val q = DownloadQueue<String>()
            q.request("afasy", 1)
            q.windingDown()  // the old download has finished fetching
            val runs = AtomicInteger(0)
            val ended = AtomicInteger(0)
            val go = CountDownLatch(1)
            val worker = thread {
                go.await()
                // The worker's loop: take the next download, if any.
                var n = q.finished { ended.incrementAndGet() }
                while (n != null) { runs.incrementAndGet(); n = q.finished { ended.incrementAndGet() } }
            }
            val tap = thread {
                go.await()
                if (q.request("afasy", 2) == DownloadQueue.Start.RUN) {
                    // A fresh run in the service: it ends through the same loop.
                    runs.incrementAndGet()
                    var n = q.finished { ended.incrementAndGet() }
                    while (n != null) { runs.incrementAndGet(); n = q.finished { ended.incrementAndGet() } }
                }
            }
            go.countDown()
            worker.join()
            tap.join()
            assertEquals("the resume runs once", 1, runs.get())
            assertNull(q.current())
            assertTrue("ended only after the resume", ended.get() >= 1)
        }
    }
}
