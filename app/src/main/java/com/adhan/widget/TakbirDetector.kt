package com.adhan.widget

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Finds where a "short adhan" should stop: right after the opening «الله أكبر، الله أكبر».
 *
 * The muezzin breathes between phrases, so the recording's loudness shows voiced stretches
 * separated by quiet gaps. We keep stretches until about [TWO_TAKBIRS_S] seconds of voice
 * have passed (some muezzins sing both takbirs in one breath, others split them), then stop
 * at the end of that stretch. Tuned on several well-known adhan recordings.
 */
object TakbirDetector {
    private const val WINDOW_S = 0.05
    private const val ANALYSE_S = 45
    private const val REL_THRESHOLD = 0.18     // of the 90th-percentile loudness
    private const val MIN_GAP_S = 0.30         // shorter quiet bits are inside a phrase
    private const val MIN_SEGMENT_S = 0.5
    private const val TWO_TAKBIRS_S = 7.0
    private const val TAIL_MS = 300L

    private val cache = HashMap<String, Long?>()

    /** Milliseconds to stop at, or null to play the whole sound. */
    fun cutMs(ctx: Context, uri: Uri): Long? = synchronized(cache) {
        cache.getOrPut(uri.toString()) { runCatching { detect(loudness(ctx, uri)) }.getOrNull() }
    }

    private fun detect(env: List<Double>): Long? {
        if (env.isEmpty()) return null
        val ref = env.sorted()[(env.size * 0.9).toInt().coerceAtMost(env.size - 1)].takeIf { it > 0 } ?: return null
        // Voiced stretches (window indices), with short gaps merged.
        val segs = mutableListOf<IntArray>()
        var start = -1
        for (i in 0..env.size) {
            val on = i < env.size && env[i] > REL_THRESHOLD * ref
            if (on && start < 0) start = i
            if (!on && start >= 0) {
                val last = segs.lastOrNull()
                if (last != null && (start - last[1]) * WINDOW_S < MIN_GAP_S) last[1] = i else segs.add(intArrayOf(start, i))
                start = -1
            }
        }
        var voiced = 0.0
        for (s in segs) {
            val len = (s[1] - s[0]) * WINDOW_S
            if (len < MIN_SEGMENT_S) continue
            voiced += len
            if (voiced >= TWO_TAKBIRS_S) {
                val endMs = (s[1] * WINDOW_S * 1000).toLong() + TAIL_MS
                // Reaching the end of what we analysed means we never saw the pause.
                return if (s[1] >= env.size) null else endMs
            }
        }
        return null  // short sound: play it all
    }

    /** RMS loudness per 50 ms of the first [ANALYSE_S] seconds, decoded with MediaCodec. */
    private fun loudness(ctx: Context, uri: Uri): List<Double> {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        val track = (0 until ex.trackCount).first {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0)
        codec.start()

        val env = ArrayList<Double>()
        val window = (rate * WINDOW_S).toInt().coerceAtLeast(1)
        val maxFrames = rate.toLong() * ANALYSE_S
        var frames = 0L
        var acc = 0.0
        var count = 0
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false
        try {
            while (!outDone && frames < maxFrames) {
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (o >= 0) {
                    val out = codec.getOutputBuffer(o)!!
                    out.position(info.offset)
                    out.limit(info.offset + info.size)
                    val pcm = out.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    while (pcm.remaining() >= channels && frames < maxFrames) {
                        var sum = 0
                        repeat(channels) { sum += pcm.get() }
                        val v = sum.toDouble() / channels
                        acc += v * v
                        frames++
                        if (++count == window) {
                            env.add(sqrt(acc / count))
                            acc = 0.0
                            count = 0
                        }
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            ex.release()
        }
        return env
    }
}
