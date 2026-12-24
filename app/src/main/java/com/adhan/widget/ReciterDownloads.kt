package com.adhan.widget

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.storage.StorageManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * What a full download of a reciter must contain, and what to say about a download that ended
 * (pure, so it is unit-tested). A download is complete only when every one of the 6236 expected
 * ayah files is there and looks like a real recording, never from a count of files.
 */
object DownloadPlan {
    /** Ayahs in each surah (Madani mushaf, as in Tanzil's text): 6236 in all. */
    val AYAS = intArrayOf(
        7, 286, 200, 176, 120, 165, 206, 75, 129, 109, 123, 111, 43, 52, 99, 128, 111, 110, 98, 135,
        112, 78, 118, 64, 77, 227, 93, 88, 69, 60, 34, 30, 73, 54, 45, 83, 182, 88, 75, 85,
        54, 53, 89, 59, 37, 35, 38, 29, 18, 45, 60, 49, 62, 55, 78, 96, 29, 22, 24, 13,
        14, 11, 11, 18, 12, 12, 30, 52, 52, 44, 28, 28, 20, 56, 40, 31, 50, 40, 46, 42,
        29, 19, 36, 25, 22, 17, 19, 26, 30, 20, 15, 21, 11, 8, 8, 19, 5, 8, 8, 11,
        11, 8, 3, 9, 5, 4, 7, 3, 6, 3, 5, 4, 5, 6,
    )

    /** Smaller than this, a file can't be an ayah recording (the shortest are several KB). */
    const val MIN_BYTES = 1024L

    /** Every file a complete download has, e.g. "001001.mp3" … "114006.mp3". */
    val expected: List<String> by lazy {
        AYAS.flatMapIndexed { s, n -> (1..n).map { QuranAudio.fileName(s + 1, it) } }
    }
    private val expectedSet by lazy { expected.toHashSet() }

    /** Expected files that are absent or too small to be a recording. [present]: name → bytes. */
    fun missing(present: Map<String, Long>): List<String> = expected.filter { (present[it] ?: 0L) < MIN_BYTES }

    /** Expected files that are there and big enough (stray files don't count). */
    fun valid(present: Map<String, Long>): Int = present.count { (name, size) -> name in expectedSet && size >= MIN_BYTES }

    /** An MP3 starts with an ID3 tag or an MPEG audio frame sync (11 set bits). */
    fun looksLikeMp3(head: ByteArray, length: Int = head.size): Boolean {
        if (length >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) return true
        return length >= 2 && (head[0].toInt() and 0xFF) == 0xFF && (head[1].toInt() and 0xE0) == 0xE0
    }

    enum class Outcome { COMPLETE, CANCELLED, TIMED_OUT, NO_SPACE, OFFLINE, PARTIAL }

    /** How a download ended. Complete only with nothing missing, whatever else happened. */
    fun outcome(missing: Int, cancelled: Boolean, timedOut: Boolean, noSpace: Boolean, offline: Boolean): Outcome = when {
        missing == 0 -> Outcome.COMPLETE
        noSpace -> Outcome.NO_SPACE
        timedOut -> Outcome.TIMED_OUT
        cancelled -> Outcome.CANCELLED
        offline -> Outcome.OFFLINE
        else -> Outcome.PARTIAL
    }

    /** What the user is told; null when complete. */
    fun message(o: Outcome, missing: Int): String? = when (o) {
        Outcome.COMPLETE -> null
        Outcome.NO_SPACE ->
            if (countsFew(missing)) t("توقف التحميل: المساحة الفارغة في الجوال لا تكفي. بقي {0} ملفات.", missing)
            else t("توقف التحميل: المساحة الفارغة في الجوال لا تكفي. بقي {0} ملف.", missing)
        Outcome.TIMED_OUT ->
            if (countsFew(missing)) t("أوقف النظام التحميل بعد مدة طويلة. اضغط «متابعة التحميل» لإكماله (بقي {0} ملفات).", missing)
            else t("أوقف النظام التحميل بعد مدة طويلة. اضغط «متابعة التحميل» لإكماله (بقي {0} ملف).", missing)
        Outcome.CANCELLED ->
            if (countsFew(missing)) t("أوقفت التحميل. بقي {0} ملفات، واضغط «متابعة التحميل» لإكماله.", missing)
            else t("أوقفت التحميل. بقي {0} ملف، واضغط «متابعة التحميل» لإكماله.", missing)
        Outcome.OFFLINE ->
            if (countsFew(missing)) t("توقف التحميل: تعذّر الاتصال. اضغط «متابعة التحميل» عندما يتوفر الإنترنت (بقي {0} ملفات).", missing)
            else t("توقف التحميل: تعذّر الاتصال. اضغط «متابعة التحميل» عندما يتوفر الإنترنت (بقي {0} ملف).", missing)
        Outcome.PARTIAL ->
            if (countsFew(missing)) t("تعذّر تحميل {0} ملفات. اضغط «متابعة التحميل» لإكمالها.", missing)
            else t("تعذّر تحميل {0} ملف. اضغط «متابعة التحميل» لإكمالها.", missing)
    }
}

/**
 * Downloading a whole reciter (all 6236 ayah files) onto the phone, so recitation works without
 * internet. Files already there are kept, so a stopped download continues where it was; the
 * files themselves are the saved progress.
 */
object ReciterDownloads {
    const val TOTAL = 6236

    /** Progress of the running download, for the screen that shows it. */
    data class State(val reciter: String, val done: Int, val failed: Int, val running: Boolean, val error: String? = null)

    @Volatile var state: State? = null
        private set
    private val listeners = mutableSetOf<(State?) -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun listen(l: (State?) -> Unit) { listeners += l }
    fun unlisten(l: (State?) -> Unit) { listeners -= l }

    internal fun publish(s: State?) {
        state = s
        // That reciter's files are changing: counted again when next asked.
        s?.let { forget(it.reciter) }
        main.post { listeners.toList().forEach { it(s) } }
    }

    /**
     * How many times each reciter's files were changed: a count read from the folder is kept
     * only if no change began while it was read (a delete running beside a count, say).
     */
    private val changes = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** [key]'s files are changing: the kept count is dropped, and a count under way is not kept. */
    private fun forget(key: String) = synchronized(cache) {
        changes.merge(key, 1, Int::plus)
        cache.remove(key)
    }

    /** A reciter's files on the phone, counted once: expected ayah files and their total size. */
    data class Local(val count: Int, val bytes: Long)

    /** Files change only through the download service and [delete], which both clear their entry. */
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Local>()

    /** [r]'s files on the phone (counted from the folder the first time: slow, off the main thread). */
    fun local(ctx: Context, r: QuranAudio.Reciter): Local {
        cache[r.key]?.let { return it }
        val seen = changes[r.key] ?: 0
        val p = present(ctx, r)
        return Local(DownloadPlan.valid(p), p.values.sum()).also {
            synchronized(cache) {
                val unchanged = (changes[r.key] ?: 0) == seen
                if (unchanged && (state?.running != true || state?.reciter != r.key)) cache[r.key] = it
            }
        }
    }

    /** [r]'s files if already counted, without touching the folder. */
    fun cachedLocal(r: QuranAudio.Reciter): Local? = cache[r.key]

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    /** The files of [r] on the phone: name → size. */
    fun present(ctx: Context, r: QuranAudio.Reciter): Map<String, Long> =
        QuranAudio.localDir(ctx, r).listFiles()?.filter { it.isFile }?.associate { it.name to it.length() }.orEmpty()

    /** Expected ayah files of [r] that are on the phone. */
    fun countLocal(ctx: Context, r: QuranAudio.Reciter): Int = DownloadPlan.valid(present(ctx, r))

    /**
     * Complete only after a finished download checked every file (and they are all still there), from
     * what is already counted; null when [r]'s files aren't counted yet.
     */
    fun isCompleteCached(ctx: Context, r: QuranAudio.Reciter): Boolean? {
        val l = cachedLocal(r) ?: return if (prefs(ctx).getBoolean("complete_${r.key}", false)) null else false
        return prefs(ctx).getBoolean("complete_${r.key}", false) && l.count >= TOTAL
    }

    internal fun setComplete(ctx: Context, r: QuranAudio.Reciter, v: Boolean) =
        prefs(ctx).edit().putBoolean("complete_${r.key}", v).apply()

    /** Why the last download of [r] stopped, kept across restarts; null if it didn't. */
    fun lastMessage(ctx: Context, r: QuranAudio.Reciter): String? = prefs(ctx).getString("message_${r.key}", null)
    internal fun setLastMessage(ctx: Context, r: QuranAudio.Reciter, m: String?) =
        prefs(ctx).edit().putString("message_${r.key}", m).apply()

    /**
     * Starts (or resumes) [r]'s download. The screen shows it running at once, before the first
     * file arrives; a second tap while one is running asks nothing more of the service.
     */
    fun start(ctx: Context, r: QuranAudio.Reciter) {
        if (state?.running == true) return
        // The kept count only: the folder (thousands of files) is counted by the service's worker.
        val done = cachedLocal(r)?.count ?: 0
        publish(State(r.key, done, 0, running = true))
        runCatching {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, ReciterDownloadService::class.java).putExtra("reciter", r.key),
            )
        }.onFailure { publish(State(r.key, done, 0, running = false)) }
    }

    fun stop(ctx: Context) {
        runCatching {
            ctx.startService(Intent(ctx, ReciterDownloadService::class.java).setAction(ReciterDownloadService.ACTION_STOP))
        }
    }

    /** Removes [r]'s files: slow (thousands of files), so off the main thread. */
    fun delete(ctx: Context, r: QuranAudio.Reciter) {
        setComplete(ctx, r, false)
        setLastMessage(ctx, r, null)
        // A count read while the files go is never kept: before and after, the change is noted.
        forget(r.key)
        val gone = QuranAudio.localDir(ctx, r).deleteRecursively()
        synchronized(cache) {
            forget(r.key)
            // Some files stayed (couldn't be removed): counted again from the folder, never shown as none.
            if (gone) cache[r.key] = Local(0, 0L)
        }
    }

    /** "650 ميجا", "1.2 جيجا" */
    fun sizeText(bytes: Long): String = if (bytes >= 1_000_000_000L) {
        String.format(java.util.Locale.ROOT, t("%.1f جيجا"), bytes / 1e9)
    } else {
        t("{0} ميجا", bytes / 1_000_000)
    }
}

/**
 * One download at a time, and requests arriving while one ends, decided under a single lock
 * (so a resume tapped just as the old download finishes runs exactly once, and the service only
 * ends when nothing is waiting). Free of Android, so it is unit-tested.
 */
class DownloadQueue<T : Any> {
    enum class Start { RUN, QUEUED, BUSY }

    private var current: T? = null
    private var next: T? = null
    /** The current download still fetches files and was not stopped: it covers a new request. */
    private var fetching = false
    /** Stop was pressed for the current download (also one just taken from the queue, not begun yet). */
    private var stopped = false
    private var lastStartId = 0

    /** A start request (service [startId]): run it now, run it after the current one, or nothing. */
    @Synchronized
    fun request(item: T, startId: Int): Start {
        lastStartId = startId
        return when {
            current == null -> { current = item; fetching = true; stopped = false; Start.RUN }
            !fetching -> { next = item; Start.QUEUED }
            else -> Start.BUSY
        }
    }

    /**
     * Whether stop applies to the current download. Checked after its flags are reset to begin
     * it, so a stop arriving between taking it from the queue and beginning it isn't lost.
     */
    @Synchronized
    fun stopRequested(): Boolean = stopped

    @Synchronized
    fun current(): T? = current

    /** The current download stopped or finished fetching: from now a request waits for it. */
    @Synchronized
    fun windingDown() { fetching = false }

    /** Stop pressed (or no more time today): nothing waits. True when nothing runs either. */
    @Synchronized
    fun stop(startId: Int = 0): Boolean {
        // The stop's own start id counts too: only the latest start may end the service.
        if (startId > lastStartId) lastStartId = startId
        next = null
        fetching = false
        stopped = true
        return current == null
    }

    /**
     * The current download ended: the waiting one becomes current and is returned; with none,
     * [onIdle] runs with the latest start id, still under the lock, and null is returned.
     */
    @Synchronized
    fun finished(onIdle: (lastStartId: Int) -> Unit): T? {
        val n = next
        next = null
        current = n
        fetching = n != null
        stopped = false  // the waiting download starts unstopped; a stop from now on applies to it
        if (n == null) onIdle(lastStartId)
        return n
    }
}

/**
 * Runs the download in the foreground (data sync) with a progress notification and a stop
 * button. A foreground service suits it: it is started by the user, shows its progress, and
 * usually takes minutes; it resumes from the files already saved. On Android 15 the system
 * limits data-sync services to about 6 hours a day and then calls [onTimeout]: the work stops at
 * once and the user can continue later. (A user-initiated data transfer job would avoid that
 * limit but exists only on Android 14+, while this app supports Android 7.)
 */
class ReciterDownloadService : Service() {
    /** The user pressed stop. */
    private val cancelled = AtomicBoolean(false)
    /** The work is ending, for whatever reason (user, system, no space, no connection). */
    private val stopping = AtomicBoolean(false)
    private val timedOut = AtomicBoolean(false)
    private val noSpace = AtomicBoolean(false)
    @Volatile private var pool: ExecutorService? = null

    /** Which reciter runs, which waits, and when the service may end — all under one lock. */
    private val queue = DownloadQueue<QuranAudio.Reciter>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // Recorded in the queue first, then the flags: whichever way it meets [begin], it holds.
            val idle = queue.stop(startId)
            cancelled.set(true)
            stopWork()
            if (idle) stopSelf()
            return START_NOT_STICKY
        }
        val r = QuranAudio.reciter(intent?.getStringExtra("reciter"))
        if (queue.request(r, startId) == DownloadQueue.Start.RUN) {
            // No folder count on the main thread: what the screen was told; the worker counts.
            val done = ReciterDownloads.state?.takeIf { it.reciter == r.key }?.done
                ?: ReciterDownloads.cachedLocal(r)?.count ?: 0
            foreground(r, done)
            begin(r, done)
            Thread({ work(r) }, "reciter-download").start()
            return START_NOT_STICKY
        }
        // Busy, or queued behind a download winding down (it runs right after). Either way the
        // notification keeps showing the one running (every start must still call
        // startForeground), never the reciter of this request.
        val active = queue.current() ?: r
        foreground(active, ReciterDownloads.state?.takeIf { it.reciter == active.key }?.done
            ?: ReciterDownloads.cachedLocal(active)?.count ?: 0)
        return START_NOT_STICKY
    }

    private fun foreground(r: QuranAudio.Reciter, done: Int) {
        ServiceCompat.startForeground(
            this, ID, notification(r, done),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
    }

    /** A download accepted: fresh flags, and the screen told it runs before the first file. */
    private fun begin(r: QuranAudio.Reciter, done: Int) {
        cancelled.set(false)
        stopping.set(false)
        timedOut.set(false)
        noSpace.set(false)
        // A stop that came after this download was chosen but before these flags were reset.
        // (Stop records itself in the queue before setting the flags, so one of the two sees it.)
        if (queue.stopRequested()) {
            cancelled.set(true)
            stopWork()
        }
        ReciterDownloads.setLastMessage(this, r, null)
        ReciterDownloads.publish(ReciterDownloads.State(r.key, done, 0, running = true))
    }

    /** Runs [first], then any download asked for meanwhile; the service ends when none is left. */
    private fun work(first: QuranAudio.Reciter) {
        try {
            var r: QuranAudio.Reciter? = first
            while (r != null) {
                holdCpu()
                run(r)
                r = nextRun()
            }
        } finally {
            runCatching { cpu?.takeIf { it.isHeld }?.release() }
        }
    }

    private val cpu: PowerManager.WakeLock? by lazy {
        runCatching {
            getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mithana:reciter").apply { setReferenceCounted(false) }
        }.getOrNull()
    }

    /** Awake while files arrive, or the phone sleeps between them with its screen off; renewed as they do. */
    private fun holdCpu() {
        runCatching { cpu?.acquire(10 * 60_000L) }
    }

    /** The download asked for meanwhile, started; null when none (the service is then ending). */
    private fun nextRun(): QuranAudio.Reciter? {
        while (true) {
            // Only the latest start may end the service, so a request arriving just now keeps it.
            val n = queue.finished { stopSelf(it) } ?: return null
            val count = ReciterDownloads.countLocal(this, n)  // on the worker thread
            if (runCatching { foreground(n, count) }.isSuccess) {
                begin(n, count)
                return n
            }
            ReciterDownloads.publish(ReciterDownloads.State(n.key, ReciterDownloads.countLocal(this, n), 0, running = false))
        }
    }

    /** Stops queued and running work; files in progress are left as ".part" and discarded. */
    private fun stopWork() {
        stopping.set(true)
        queue.windingDown()
        pool?.shutdownNow()
    }

    /** Android 15: the daily data-sync time is used up. Stop at once; the worker records why. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        queue.stop()  // no resume today: the daily time is used up
        timedOut.set(true)
        stopWork()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 14's form of the same call. */
    @Deprecated("Replaced by onTimeout(Int, Int) on Android 15")
    override fun onTimeout(startId: Int) = onTimeout(startId, 0)

    private fun run(r: QuranAudio.Reciter) {
        val dir = QuranAudio.localDir(this, r).apply { mkdirs() }
        val todo = DownloadPlan.missing(ReciterDownloads.present(this, r))
        // Room for what is left (about 200 KB an ayah on average, with some spare).
        if (todo.isNotEmpty() && freeBytes(dir) < todo.size * 200_000L + 50_000_000L) noSpace.set(true)

        val done = AtomicInteger(ReciterDownloads.TOTAL - todo.size)
        // The real count, read here off the main thread (the start showed the kept one).
        if (!stopping.get()) {
            ReciterDownloads.publish(ReciterDownloads.State(r.key, done.get(), 0, running = true))
            Notifier.post(this, ID, notification(r, done.get()))
        }
        val failed = AtomicInteger(0)
        val failedInARow = AtomicInteger(0)
        val lastNotify = AtomicLong(0L)
        if (!noSpace.get() && todo.isNotEmpty()) {
            val executor = Executors.newFixedThreadPool(4)
            pool = executor
            // The pool may have been cancelled before it existed.
            if (stopping.get()) executor.shutdownNow()
            for (name in todo) {
                if (executor.isShutdown) break
                runCatching {
                    executor.execute {
                        if (stopping.get()) return@execute
                        val file = File(dir, name)
                        when (fetch(QuranAudio.urlOf(r, name), file)) {
                            Fetch.OK -> {
                                done.incrementAndGet()
                                failedInARow.set(0)
                            }
                            Fetch.NO_SPACE -> {
                                noSpace.set(true)
                                stopWork()
                            }
                            Fetch.FAILED -> {
                                failed.incrementAndGet()
                                // Many failures in a row: the connection is gone; stop, resume later.
                                if (failedInARow.incrementAndGet() > 20) stopWork()
                            }
                        }
                        val now = System.currentTimeMillis()
                        val last = lastNotify.get()
                        if (now - last > 700 && lastNotify.compareAndSet(last, now) && !stopping.get()) {
                            holdCpu()
                            ReciterDownloads.publish(ReciterDownloads.State(r.key, done.get(), failed.get(), running = true))
                            Notifier.post(this, ID, notification(r, done.get()))
                        }
                    }
                }
            }
            executor.shutdown()
            runCatching { executor.awaitTermination(12, TimeUnit.HOURS) }
            pool = null
        }
        // Nothing more is fetched: a resume asked for from here on runs after this one.
        queue.windingDown()

        // Check every expected file; a damaged one is removed so the next run fetches it again.
        val present = ReciterDownloads.present(this, r).toMutableMap()
        for ((name, size) in present.entries.toList()) {
            if (size >= DownloadPlan.MIN_BYTES && !isMp3(File(dir, name))) {
                File(dir, name).delete()
                present.remove(name)
            }
        }
        dir.listFiles { _, n -> n.endsWith(".part") }?.forEach { it.delete() }
        val missing = DownloadPlan.missing(present).size
        val offline = failedInARow.get() > 20
        val outcome = DownloadPlan.outcome(missing, cancelled.get(), timedOut.get(), noSpace.get(), offline)
        finish(r, outcome, missing)
    }

    private fun freeBytes(dir: File): Long = if (Build.VERSION.SDK_INT >= 26) {
        runCatching {
            val sm = getSystemService(StorageManager::class.java)
            sm.getAllocatableBytes(sm.getUuidForPath(dir))
        }.getOrDefault(dir.usableSpace)
    } else {
        dir.usableSpace
    }

    private fun isMp3(file: File): Boolean = runCatching {
        val head = ByteArray(3)
        val n = file.inputStream().use { it.read(head) }
        DownloadPlan.looksLikeMp3(head, n)
    }.getOrDefault(false)

    private fun finish(r: QuranAudio.Reciter, outcome: DownloadPlan.Outcome, missing: Int) {
        val complete = outcome == DownloadPlan.Outcome.COMPLETE
        val message = DownloadPlan.message(outcome, missing)
        ReciterDownloads.setComplete(this, r, complete)
        ReciterDownloads.setLastMessage(this, r, message)
        ReciterDownloads.publish(
            ReciterDownloads.State(r.key, ReciterDownloads.TOTAL - missing, 0, running = false, error = message),
        )
        if (!timedOut.get()) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_quran)
            .setContentTitle(if (complete) t("اكتمل تحميل تلاوة {0}", r.name) else t("توقف تحميل تلاوة {0}", r.name))
            .setContentText(message ?: t("تعمل الآن بدون إنترنت"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(message ?: t("تعمل الآن بدون إنترنت")))
            .setAutoCancel(true)
            .build()
        Notifier.post(this, ID + 1, n)
        // The service ends in [work], unless a resume is waiting.
    }

    private enum class Fetch { OK, FAILED, NO_SPACE }

    /** Downloads [url] to [file] through a temporary file, keeping it only if it is an MP3. */
    private fun fetch(url: String, file: File): Fetch {
        repeat(3) {
            if (stopping.get()) return Fetch.FAILED
            val part = File(file.path + ".part")
            try {
                val c = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "Mithana-Android")
                }
                try {
                    if (c.responseCode == 200) {
                        c.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
                        if (part.length() >= DownloadPlan.MIN_BYTES && isMp3(part) && part.renameTo(file)) return Fetch.OK
                    }
                } finally {
                    c.disconnect()
                }
            } catch (e: IOException) {
                part.delete()
                if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space", ignoreCase = true) == true) {
                    return Fetch.NO_SPACE
                }
            }
            part.delete()
        }
        return Fetch.FAILED
    }

    private fun notification(r: QuranAudio.Reciter, done: Int): Notification {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(t("تحميل التلاوات"))
                .build(),
        )
        val stop = PendingIntent.getService(
            this, 9, Intent(this, ReciterDownloadService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_quran)
            .setContentTitle(t("تحميل تلاوة {0}", r.name))
            .setContentText(t("{0}٪ · {1} من {2} آية", done * 100 / ReciterDownloads.TOTAL, done, ReciterDownloads.TOTAL))
            .setProgress(ReciterDownloads.TOTAL, done, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, t("إيقاف"), stop)
            .build()
    }

    override fun onDestroy() {
        stopWork()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.adhan.widget.STOP_DOWNLOAD"
        private const val CHANNEL = "downloads"
        private const val ID = 2001
    }
}
