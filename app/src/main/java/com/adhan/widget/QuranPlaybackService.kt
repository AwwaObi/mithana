package com.adhan.widget

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.File
import java.util.concurrent.Executors

/**
 * Plays the recitation in the background with a media notification, lock-screen and headset
 * controls (Media3). Audio focus is handled (a call pauses it) and it pauses when headphones are
 * unplugged. Ayahs already heard are kept in a small cache, so replaying them needs no internet.
 */
@OptIn(UnstableApi::class)
class QuranPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val io = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun onCreate() {
        super.onCreate()
        val upstream = DefaultHttpDataSource.Factory()
            .setUserAgent("Mithana-Android")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)
        val cached = CacheDataSource.Factory()
            .setCache(cache(this))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // Downloaded reciters play from the phone (file://) as they are, the rest from the internet via the cache.
        val data = androidx.media3.datasource.DefaultDataSource.Factory(this, cached)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(data))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        // Repeating one ayah is done here, not with the player's REPEAT_MODE_ONE: looping the same
        // MP3 that way got stuck at the end of the file (the decoder kept being reset there and the
        // ayah never started again). Instead the player pauses at the end of each ayah and is sent
        // back to its start. The basmala is never repeated: from it, playing goes on to the ayah.
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) again(player)
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) again(player)  // the last item has no "next" to pause before
            }
            // A memorisation repeat is queued a batch at a time ([HifzQueue]).
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = topUp(player)
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) topUp(player)
            }
            // Under way while asked to play (sounding, or loading the next ayah); a pause is
            // remembered for a while ([PAUSE_KEPT_MS]), so a recitation paused a moment ago counts
            // too, but one stopped at a surah's end and left there doesn't hold a change back.
            override fun onEvents(p: Player, events: Player.Events) {
                val loaded = p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED
                val now = loaded && p.playWhenReady
                when {
                    now || !loaded -> pausedAt = 0L
                    playing -> pausedAt = android.os.SystemClock.elapsedRealtime()  // just paused
                }
                playing = now
                Companion.loaded = loaded
            }
        })
        followRepeat(player)
        prefs.registerOnSharedPreferenceChangeListener(repeatListener)
        this.player = player
        // A surah stops at its last ayah; the next surah plays only when asked for.
        val open = PendingIntent.getActivity(
            this, 7,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_QURAN)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                // Controllers send ids only; the address is rebuilt here from the id.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = io.submit<MutableList<MediaItem>> {
                    QuranData.load(applicationContext)
                    // Invalid ids (out of range or malformed) are dropped, never played. A repeat's
                    // items keep their place in it (request metadata), and each ayah is made once.
                    val made = HashMap<String, MediaItem?>()
                    mediaItems.mapNotNull { m ->
                        val base = made.getOrPut(m.mediaId) {
                            if (QuranAudio.parse(m.mediaId) == null) null
                            else runCatching { QuranAudio.item(applicationContext, m.mediaId) }.getOrNull()
                        } ?: return@mapNotNull null
                        if (m.requestMetadata.extras == null) base
                        else base.buildUpon().setRequestMetadata(m.requestMetadata).build()
                    }.toMutableList()
                }
            })
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_nav_quran) },
        )
    }

    private var player: ExoPlayer? = null
    private val prefs get() = getSharedPreferences("quran", MODE_PRIVATE)
    private val repeatListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "repeat") player?.let(::followRepeat)
    }

    private fun repeatAyah() = QuranAudio.repeat(this) == QuranAudio.REPEAT_AYAH

    /** Pausing at the end of each item only while one ayah is repeated. */
    private fun followRepeat(p: ExoPlayer) {
        p.pauseAtEndOfMediaItems = repeatAyah()
        if (p.repeatMode == Player.REPEAT_MODE_ONE) p.repeatMode = Player.REPEAT_MODE_OFF
    }

    /** An item ended while one ayah is repeated: that ayah again (after the basmala: its ayah). */
    private fun again(p: Player) {
        if (!repeatAyah() || p.mediaItemCount == 0) return
        val basmala = QuranAudio.parse(p.currentMediaItem?.mediaId)?.ayah == -1
        if (basmala && p.hasNextMediaItem()) p.seekToNextMediaItem() else p.seekTo(p.currentMediaItemIndex, 0)
        p.play()
    }

    /** A batch of the repeat is being made (off the main thread). */
    private var toppingUp = false

    /**
     * A memorisation repeat in the queue: what was heard long ago leaves it, and the next batch is
     * added as it runs low — onto the same queue end only (not one replaced, moved to another
     * voice, or followed by something else meanwhile).
     */
    private fun topUp(p: ExoPlayer) {
        HifzQueue.trimBefore(p).takeIf { it > 0 }?.let { p.removeMediaItems(0, it) }
        if (toppingUp) return
        val from = HifzQueue.topUpFrom(p) ?: return
        val tail = p.getMediaItemAt(p.mediaItemCount - 1)
        val plan = Hifz.Plan.decode(HifzQueue.planOf(tail)) ?: return
        val reciter = QuranAudio.parse(tail.mediaId)?.reciter ?: return
        val app = applicationContext
        val batch = runCatching {
            io.submit<List<MediaItem>> {
                QuranData.load(app)
                HifzQueue.items(app, plan, reciter, from)
            }
        }.getOrNull() ?: return  // the service is ending
        toppingUp = true
        batch.addListener({
            toppingUp = false
            val items = runCatching { batch.get() }.getOrNull() ?: return@addListener
            val now = player ?: return@addListener
            if (now.mediaItemCount == 0) return@addListener
            val end = now.getMediaItemAt(now.mediaItemCount - 1)
            if (end.mediaId != tail.mediaId || HifzQueue.indexOf(end) != from - 1 || HifzQueue.planOf(end) != HifzQueue.planOf(tail)) {
                topUp(now)  // the queue changed meanwhile: look again from what it is now
                return@addListener
            }
            now.addMediaItems(items)
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping the app away while paused stops the service; while playing it keeps going. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        playing = false
        loaded = false
        pausedAt = 0L
        prefs.unregisterOnSharedPreferenceChangeListener(repeatListener)
        player = null
        session?.run {
            player.release()
            release()
        }
        session = null
        io.shutdown()
        super.onDestroy()
    }

    companion object {
        /** A recitation is asked to play now: sounding, or loading the next ayah. */
        @Volatile
        var playing = false
            private set

        /** A recitation is loaded (playing or paused at an ayah, to be taken up again). */
        @Volatile
        var loaded = false
            private set

        /** When the recitation was last paused ([android.os.SystemClock.elapsedRealtime]), 0 if not paused. */
        @Volatile
        private var pausedAt = 0L

        /** How long a paused recitation still counts as under way. */
        private const val PAUSE_KEPT_MS = 10 * 60_000L

        /**
         * A recitation under way — playing, or paused within the last [PAUSE_KEPT_MS] — so a
         * language change asks before restarting over it.
         */
        val busy: Boolean
            get() = playing || (pausedAt > 0L && android.os.SystemClock.elapsedRealtime() - pausedAt < PAUSE_KEPT_MS)

        private var cache: SimpleCache? = null

        /** Up to 150 MB of recently played ayahs, oldest dropped first. */
        @Synchronized
        fun cache(service: MediaSessionService): SimpleCache = cache ?: SimpleCache(
            File(service.cacheDir, "recitation"),
            LeastRecentlyUsedCacheEvictor(150L * 1024 * 1024),
            StandaloneDatabaseProvider(service),
        ).also { cache = it }
    }
}
