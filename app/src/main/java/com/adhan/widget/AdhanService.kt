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
        val log = intent.getBooleanExtra("log", false)
        if (!log && player != null && playingReal) {
            // «Try the adhan now» never replaces a real adhan sounding: it plays on, with its
            // own notification (every start must still call startForeground) and its own dua.
            showForeground()
            return START_NOT_STICKY
        }
        // A new adhan replacing one still sounding (or getting ready): that one has ended (its dua, if waiting, comes now).
        if (player != null) AlertScheduler.adhanEnded(this, index, prayerAt)
        index = intent.getIntExtra("index", 0)
        prayerAt = intent.getLongExtra("prayerAt", System.currentTimeMillis())
        val uri = intent.getStringExtra("uri")?.let(Uri::parse)

        val refused = runCatching { showForeground() }.exceptionOrNull()

        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        if (refused != null) {
            // Android 15+ may refuse this service right after a restart: the notification that
            // plays the adhan's own sound instead, never nothing (nor a crash).
            android.util.Log.w("AdhanService", "foreground refused", refused)
            soundFailed(log, bundled = false)
            return START_NOT_STICKY
        }
        playing = false
        playingPrayerAt = 0L
        playingReal = false
        if (uri == null) {
            finish()
            return START_NOT_STICKY
        }
        val short = intent.getBooleanExtra("short", false)
        val stopMs = intent.getLongExtra("stopMs", 0L)
        val p = MediaPlayer()
        // The session starts now (a try-out can't replace it, its dua waits for it) even though
        // the sound only starts once the file is ready.
        player = p
        playingPrayerAt = prayerAt
        playingReal = log
        try {
            setUp(this, p, uri)
            p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            p.setOnPreparedListener { if (player === p) started(p, uri, log, short, stopMs) }
            p.setOnCompletionListener { if (player === p) finish() }
            p.setOnErrorListener { _, _, _ ->
                // Before the sound began, it is a failure to play; after, the adhan simply ends.
                if (player === p) { if (playing) finish() else failed(p, log) }
                true
            }
            // Read off the main thread: a slow file (a large one picked from the phone) can't
            // hold up the app while the adhan gets ready.
            p.prepareAsync()
            handler.postDelayed({ if (player === p && !playing) failed(p, log) }, PREPARE_TIMEOUT_MS)
        } catch (e: Exception) {
            failed(p, log)
        }
        return START_NOT_STICKY
    }

    /** The file is ready: the sound starts, and only now is it logged as heard. */
    private fun started(p: MediaPlayer, uri: Uri, log: Boolean, short: Boolean, stopMs: Long) {
        handler.removeCallbacksAndMessages(null)  // the preparing time limit
        try {
            requestFocus()
            p.start()
        } catch (e: Exception) {
            failed(p, log)
            return
        }
        releaseCpu()  // the player keeps the phone awake itself from here
        if (log) AdhanLog.add(this, index, prayerAt, AdhanLog.SOUND)
        try {
            playing = true
            if (AlertPrefs.volumeStops(this)) listenForVolumeKeys()
            // A long file picked from the phone never plays on and on.
            handler.postDelayed({ if (player === p) fadeOutAndFinish(p) }, MAX_PLAY_MS)
            if (short) stopAfterTakbir(p, uri, stopMs)
            Adhan.vibrate(this)
        } catch (e: Exception) {
            finish()
        }
    }

    /**
     * The sound couldn't be made ready or started: free the player and send the notification the
     * alert would have had without the service, once.
     */
    private fun failed(p: MediaPlayer, log: Boolean) {
        if (player === p) player = null
        runCatching { p.release() }
        soundFailed(log)
    }

    /** The playing notification of the current adhan, as the foreground service's. */
    private fun showForeground() {
        val n = Notifier.adhan(this, index, prayerAt, playing = true)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notifier.ID_ADHAN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(Notifier.ID_ADHAN, n)
        }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * A volume button stops the adhan, as on an alarm clock, even with the screen off. Android
     * gives the volume keys only to media sessions playing media sound, not to an alarm sound, so
     * this listens (like alarm-clock apps do) for the volume changing while the adhan plays. The
     * first press counts, from the very start; only the volume changes caused by [Silencer]
     * quieting the phone for the prayer at the same moment are left out.
     */
    private fun listenForVolumeKeys() {
        releaseVolumeListener()
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (isInitialStickyBroadcast) return  // an old value, not a press
                val stream = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (Silencer.isOwnVolumeChange(stream, android.os.SystemClock.elapsedRealtime())) return
                handler.post { if (playing) finish() }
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

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0) player?.let { stopForCall(it, CALL_CHECKS) }
    }

    /**
     * The sound was taken by something: the phone ringing or a call stops the adhan (its
     * notification stays), as one that begins during a call never sounds. The phone's mode can
     * change a moment after the sound is taken, so it is looked at a few times.
     */
    private fun stopForCall(p: MediaPlayer, checks: Int) {
        if (player !== p || !playing) return
        if (Adhan.inCall(getSystemService(AUDIO_SERVICE) as AudioManager)) return finish()
        if (checks > 1) handler.postDelayed({ stopForCall(p, checks - 1) }, 400)
    }

    /**
     * Others stop while the adhan plays: for good (YouTube, music and video players stop and
     * don't carry on by themselves), or, with that option off, only until it ends. Losing it to
     * another app changes nothing, except to a call: the adhan stops then ([stopForCall]).
     */
    private fun requestFocus() {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val gain = if (AlertPrefs.stopsOthers(this)) AudioManager.AUDIOFOCUS_GAIN else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        if (Build.VERSION.SDK_INT >= 26) {
            val r = AudioFocusRequest.Builder(gain)
                .setAudioAttributes(ALARM_ATTRS)
                .setOnAudioFocusChangeListener(focusListener, handler)
                .build()
            focus = r
            am.requestAudioFocus(r)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_ALARM, gain)
        }
    }

    private fun abandonFocus() {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            focus?.let(am::abandonAudioFocusRequest)
            focus = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusListener)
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

    /** The player failed before any sound: the service goes and [Adhan.notifyOnly] takes over. */
    private fun soundFailed(log: Boolean, bundled: Boolean = true) {
        handler.removeCallbacksAndMessages(null)
        playing = false
        playingPrayerAt = 0L
        playingReal = false
        abandonFocus()
        @Suppress("DEPRECATION")
        stopForeground(true)
        // The app may have quieted the phone for this very prayer by now: that is not the user's
        // silent mode. [bundled]: the chosen sound is what failed, so the app's own plays instead.
        Adhan.notifyOnly(this, index, prayerAt, log, ignoreOwnQuiet = true, bundled = bundled)
        releaseCpu()
        // No sound to wait for: a dua waiting for its end comes now.
        AlertScheduler.adhanEnded(this, index, prayerAt)
        stopSelf()
    }

    /** Stops the sound; when it simply ended, leaves a normal (dismissable) notification behind. */
    private fun finish(keepNotification: Boolean = true) {
        handler.removeCallbacksAndMessages(null)
        player?.runCatching { stop() }
        player?.release()
        player = null
        playing = false
        playingPrayerAt = 0L
        playingReal = false
        releaseVolumeListener()
        abandonFocus()
        @Suppress("DEPRECATION")
        stopForeground(true)
        if (keepNotification && prayerAt > 0) {
            Notifier.post(this, Notifier.ID_ADHAN, Notifier.adhan(this, index, prayerAt, playing = false))
        }
        releaseCpu()
        // «The dua as soon as the adhan ends»: it ends now (played through or stopped).
        AlertScheduler.adhanEnded(this, index, prayerAt)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        playing = false
        playingPrayerAt = 0L
        playingReal = false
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

        /** The prayer time of the adhan sounding now (its session), 0 when none. */
        @Volatile
        var playingPrayerAt = 0L
            private set

        /** The adhan sounding now is a real one (not «try the adhan now»). */
        @Volatile
        var playingReal = false
            private set

        /** The longest any adhan sound plays (a whole adhan is about 4 minutes). */
        private const val MAX_PLAY_MS = 10 * 60_000L

        /** How many times (400 ms apart) the phone's mode is looked at after the sound is taken. */
        private const val CALL_CHECKS = 6

        private var cpu: PowerManager.WakeLock? = null

        /**
         * Keeps the phone awake from the alarm until the adhan sounds: the alarm's own hold ends
         * with its receiver, and the file is still being made ready then. At most half a minute.
         */
        @Synchronized
        fun holdCpu(ctx: Context) {
            runCatching {
                val lock = cpu ?: ctx.applicationContext.getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mithana:adhan")
                    .apply { setReferenceCounted(false) }.also { cpu = it }
                lock.acquire(30_000L)
            }
        }

        @Synchronized
        fun releaseCpu() {
            runCatching { cpu?.takeIf { it.isHeld }?.release() }
        }

        internal val ALARM_ATTRS: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        /** A prepared player on the alarm stream at the user's alert volume (also used for previews). */
        fun create(ctx: Context, uri: Uri): MediaPlayer {
            val p = MediaPlayer()
            try {
                setUp(ctx, p, uri)
                p.prepare()
            } catch (e: Exception) {
                p.release()  // never leave a half-made player behind
                throw e
            }
            return p
        }

        /**
         * [create] without waiting on the main thread (the previews): [ready] gets the prepared
         * player, [failed] is called when it can't play. Both arrive on the calling (main) thread.
         * The returned player may be released before it is ready.
         */
        fun createAsync(ctx: Context, uri: Uri, ready: (MediaPlayer) -> Unit, failed: () -> Unit): MediaPlayer {
            val p = MediaPlayer()
            try {
                setUp(ctx, p, uri)
                p.setOnPreparedListener { ready(it) }
                p.setOnErrorListener { _, _, _ -> failed(); true }
                p.prepareAsync()
            } catch (e: Exception) {
                p.release()
                throw e
            }
            return p
        }

        /** The alarm stream, the file and the user's alert volume; not yet prepared. */
        private fun setUp(ctx: Context, p: MediaPlayer, uri: Uri) {
            p.setAudioAttributes(ALARM_ATTRS)
            p.setDataSource(ctx, uri)
            val v = AlertPrefs.volume(ctx) / 100f
            p.setVolume(v, v)
        }

        /** A file not ready by then (unreadable, or a storage that hangs) counts as failing to play. */
        private const val PREPARE_TIMEOUT_MS = 20_000L

        /**
         * [short] = stop after the opening takbirs ([stopMs] when set) instead of playing the whole
         * adhan. [log]: a real adhan, noted in [AdhanLog] with how it was actually delivered.
         */
        fun intent(ctx: Context, index: Int, prayerAt: Long, uri: Uri, short: Boolean, stopMs: Long = 0L, log: Boolean = false): Intent =
            Intent(ctx, AdhanService::class.java)
                .putExtra("index", index)
                .putExtra("prayerAt", prayerAt)
                .putExtra("uri", uri.toString())
                .putExtra("short", short)
                .putExtra("stopMs", stopMs)
                .putExtra("log", log)

        fun stop(ctx: Context) {
            // Only reaches a running service; otherwise there is nothing to stop.
            runCatching {
                ctx.startService(Intent(ctx, AdhanService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
