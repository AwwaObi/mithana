package com.adhan.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPlanTest {
    private val all = DownloadPlan.expected.associateWith { 50_000L }

    @Test fun expectsEveryAyahOnce() {
        assertEquals(114, DownloadPlan.AYAS.size)
        assertEquals(6236, DownloadPlan.AYAS.sum())
        assertEquals(6236, DownloadPlan.expected.size)
        assertEquals(6236, DownloadPlan.expected.toSet().size)
        assertEquals("001001.mp3", DownloadPlan.expected.first())
        assertEquals("114006.mp3", DownloadPlan.expected.last())
        assertTrue("002286.mp3" in DownloadPlan.expected)
    }

    @Test fun nothingDownloaded() {
        assertEquals(6236, DownloadPlan.missing(emptyMap()).size)
        assertEquals(0, DownloadPlan.valid(emptyMap()))
    }

    @Test fun completeOnlyWithEveryFile() {
        assertTrue(DownloadPlan.missing(all).isEmpty())
        assertEquals(6236, DownloadPlan.valid(all))
    }

    @Test fun strayFilesDoNotCount() {
        // 6236 files, but one expected file replaced by something else: not complete.
        val fake = all - "050010.mp3" + ("999999.mp3" to 50_000L)
        assertEquals(listOf("050010.mp3"), DownloadPlan.missing(fake))
        assertEquals(6235, DownloadPlan.valid(fake))
    }

    @Test fun tinyOrEmptyFilesAreMissing() {
        val broken = all + ("001001.mp3" to 0L) + ("002002.mp3" to 300L)
        assertEquals(listOf("001001.mp3", "002002.mp3"), DownloadPlan.missing(broken))
    }

    @Test fun partialDownload() {
        val half = DownloadPlan.expected.take(3000).associateWith { 40_000L }
        assertEquals(3236, DownloadPlan.missing(half).size)
    }

    @Test fun mp3Headers() {
        assertTrue(DownloadPlan.looksLikeMp3(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte())))
        assertTrue(DownloadPlan.looksLikeMp3(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte())))
        assertFalse(DownloadPlan.looksLikeMp3("<ht".toByteArray()))  // an error page
        assertFalse(DownloadPlan.looksLikeMp3(ByteArray(0), 0))
        assertFalse(DownloadPlan.looksLikeMp3(byteArrayOf(0xFF.toByte()), 1))
    }

    @Test fun outcomeIsCompleteOnlyWithNothingMissing() {
        assertEquals(DownloadPlan.Outcome.COMPLETE, DownloadPlan.outcome(0, cancelled = true, timedOut = false, noSpace = false, offline = false))
        assertEquals(DownloadPlan.Outcome.CANCELLED, DownloadPlan.outcome(10, cancelled = true, timedOut = false, noSpace = false, offline = false))
        assertEquals(DownloadPlan.Outcome.TIMED_OUT, DownloadPlan.outcome(10, cancelled = true, timedOut = true, noSpace = false, offline = false))
        assertEquals(DownloadPlan.Outcome.NO_SPACE, DownloadPlan.outcome(10, cancelled = true, timedOut = true, noSpace = true, offline = false))
        // The connection dropped (no stop from the user).
        assertEquals(DownloadPlan.Outcome.OFFLINE, DownloadPlan.outcome(10, cancelled = false, timedOut = false, noSpace = false, offline = true))
        assertEquals(DownloadPlan.Outcome.PARTIAL, DownloadPlan.outcome(3, cancelled = false, timedOut = false, noSpace = false, offline = false))
    }

    @Test fun messages() {
        assertNull(DownloadPlan.message(DownloadPlan.Outcome.COMPLETE, 0))
        DownloadPlan.Outcome.values().filter { it != DownloadPlan.Outcome.COMPLETE }.forEach {
            val m = DownloadPlan.message(it, 42)!!
            assertTrue("$it: $m", "42" in m)
        }
    }
}
