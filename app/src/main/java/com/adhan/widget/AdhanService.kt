package com.adhan.widget

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlin.concurrent.thread

/**
 * Plays the adhan sound to the end (a notification sound may be cut short), with a
 * "stop" button in its notification. Uses the alarm volume, and takes audio focus while it plays
 * so other sound and video stop for it (for good, or until it ends: an option).
 */
class AdhanService : Service() {
    private var player: MediaPlayer? = null
    private var volumeListener: android.content.BroadcastReceiver? = null
    private var index = 0
    private var prayerAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || intent == null) {
            finish(keepNotification = false)  // the user stopped or dismissed it
            return START_NOT_STICKY
        }
        index = intent.getIntExtra("index", 0)
        prayerAt = intent.getLongExtra("prayerAt", System.currentTimeMillis())
        val uri = intent.getStringExtra("uri")?.let(Uri::parse)

        val n = Notifier.adhan(this, index, prayerAt, playing = true)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notifier.ID_ADHAN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(Notifier.ID_ADHAN, n)
        }

        player?.release()
        player = null
        if (uri == null) {
            finish()
            return START_NOT_STICKY
        }
        try {
            val p = create(this, uri).apply {
                setWakeMode(this@AdhanService, PowerManager.PARTIAL_WAKE_LOCK)
                setOnCompletionListener { finish() }
                setOnErrorListener { _, _, _ -> finish(); true }
            }
            requestFocus()
            p.start()
            player = p
            playing = true
            if (AlertPrefs.volumeStops(this)) listenForVolumeKeys()
            handler.removeCallbacksAndMessages(null)
            // A long file picked from the phone never plays on and on.
            handler.postDelayed({ if (player === p) fadeOutAndFinish(p) }, MAX_PLAY_MS)
            if (intent.getBooleanExtra("short", false)) stopAfterTakbir(p, uri, intent.getLongExtra("stopMs", 0L))
            Adhan.vibrate(this)
        } catch (e: Exception) {
            finish()
        }
        return START_NOT_STICKY
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * A volume button stops the adhan, as on an alarm clock, even with the screen off. Android
     * gives the volume keys only to media sessions playing media sound, not to an alarm sound, so
     * this listens (like alarm-clock apps do) for the volume changing while the adhan plays. The
     * first moments are ignored: silencing the phone for the prayer happens right then and also
     * changes a volume.
     */
    private fun listenForVolumeKeys() {
        releaseVolumeListener()
        val since = android.os.SystemClock.elapsedRealtime()
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (android.os.SystemClock.elapsedRealtime() - since < 2_500L) return
                handler.post { finish() }
            }
        }
        volumeListener = r
        androidx.core.content.ContextCompat.registerReceiver(
            this, r, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
    }

    private fun releaseVolumeListener() {
        volumeListener?.let { runCatching { unregisterReceiver(it) } }
        volumeListener = null
    }

    private var focus: AudioFocusRequest? = null

    /**
     * Others stop while the adhan plays: for good (YouTube, music and video players stop and
     * don't carry on by themselves), or, with that option off, only until it ends. Nothing here
     * reacts to losing focus.
     */
    private fun requestFocus() {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val gain = if (AlertPrefs.stopsOthers(this)) AudioManager.AUDIOFOCUS_GAIN else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        if (Build.VERSION.SDK_INT >= 26) {
            val r = AudioFocusRequest.Builder(gain)
                .setAudioAttributes(ALARM_ATTRS)
                .setOnAudioFocusChangeListener { }
                .build()
            focus = r
            am.requestAudioFocus(r)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(null, AudioManager.STREAM_ALARM, gain)
        }
    }

    private fun abandonFocus() {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            focus?.let(am::abandonAudioFocusRequest)
            focus = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(null)
        }
    }

    /**
     * Starts playing right away; finds the takbir pause in the background (or uses the point the
     * user set, [manualMs] > 0), then fades out there.
     */
    private fun stopAfterTakbir(p: MediaPlayer, uri: Uri, manualMs: Long) {
        thread {
            val cut = manualMs.takeIf { it > 0 } ?: TakbirDetector.cutMs(this, uri) ?: return@thread
            handler.post {
                if (player !== p) return@post
                val left = cut - runCatching { p.currentPosition.toLong() }.getOrDefault(0L)
                handler.postDelayed({ fadeOutAndFinish(p) }, left.coerceAtLeast(0))
            }
        }
    }

    private fun fadeOutAndFinish(p: MediaPlayer) {
        if (player !== p) return
        val start = AlertPrefs.volume(this) / 100f
        val steps = 8
        for (i in 1..steps) {
            handler.postDelayed({
                if (player !== p) return@postDelayed
                val v = start * (1 - i / steps.toFloat())
                runCatching { p.setVolume(v, v) }
                if (i == steps) finish()
            }, i * 50L)
        }
    }

    /** Stops the sound; when it simply ended, leaves a normal (dismissable) notification behind. */
    private fun finish(keepNotification: Boolean = true) {
        handler.removeCallbacksAndMessages(null)
        player?.runCatching { stop() }
        player?.release()
        player = null
        playing = false
        releaseVolumeListener()
        abandonFocus()
        @Suppress("DEPRECATION")
        stopForeground(true)
        if (keepNotification && prayerAt > 0) {
            Notifier.post(this, Notifier.ID_ADHAN, Notifier.adhan(this, index, prayerAt, playing = false))
        }
        // «The dua as soon as the adhan ends»: it ends now (played through or stopped).
        AlertScheduler.adhanEnded(this, index)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        playing = false
        releaseVolumeListener()
        abandonFocus()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "stop"

        /** The adhan is sounding now (read by the app, e.g. so a volume key in it stops the adhan). */
        @Volatile
        var playing = false
            private set

        /** The longest any adhan sound plays (a whole adhan is about 4 minutes). */
        private const val MAX_PLAY_MS = 10 * 60_000L

        private val ALARM_ATTRS: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        /** A prepared player on the alarm stream at the user's alert volume (also used for previews). */
        fun create(ctx: Context, uri: Uri): MediaPlayer = MediaPlayer().apply {
            setAudioAttributes(ALARM_ATTRS)
            setDataSource(ctx, uri)
            prepare()
            val v = AlertPrefs.volume(ctx) / 100f
            setVolume(v, v)
        }

        /** [short] = stop after the opening takbirs ([stopMs] when set) instead of playing the whole adhan. */
        fun intent(ctx: Context, index: Int, prayerAt: Long, uri: Uri, short: Boolean, stopMs: Long = 0L): Intent =
            Intent(ctx, AdhanService::class.java)
                .putExtra("index", index)
                .putExtra("prayerAt", prayerAt)
                .putExtra("uri", uri.toString())
                .putExtra("short", short)
                .putExtra("stopMs", stopMs)

        fun stop(ctx: Context) {
            // Only reaches a running service; otherwise there is nothing to stop.
            runCatching {
                ctx.startService(Intent(ctx, AdhanService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
