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
        Outcome.NO_SPACE -> t("توقف التحميل: المساحة الفارغة في الجوال لا تكفي. بقي {0} ملف.", missing)
        Outcome.TIMED_OUT -> t("أوقف النظام التحميل بعد مدة طويلة. اضغط «متابعة التحميل» لإكماله (بقي {0} ملف).", missing)
        Outcome.CANCELLED -> t("أوقفت التحميل. بقي {0} ملف، واضغط «متابعة التحميل» لإكماله.", missing)
        Outcome.OFFLINE -> t("توقف التحميل: تعذّر الاتصال. اضغط «متابعة التحميل» عندما يتوفر الإنترنت (بقي {0} ملف).", missing)
        Outcome.PARTIAL -> t("تعذّر تحميل {0} ملف. اضغط «متابعة التحميل» لإكمالها.", missing)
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
        main.post { listeners.toList().forEach { it(s) } }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    /** The files of [r] on the phone: name → size. */
    fun present(ctx: Context, r: QuranAudio.Reciter): Map<String, Long> =
        QuranAudio.localDir(ctx, r).listFiles()?.filter { it.isFile }?.associate { it.name to it.length() }.orEmpty()

    /** Expected ayah files of [r] that are on the phone. */
    fun countLocal(ctx: Context, r: QuranAudio.Reciter): Int = DownloadPlan.valid(present(ctx, r))

    /**
     * Complete only after a finished download checked every file (and they are all still there).
     */
    fun isComplete(ctx: Context, r: QuranAudio.Reciter): Boolean =
        prefs(ctx).getBoolean("complete_${r.key}", false) && countLocal(ctx, r) >= TOTAL

    internal fun setComplete(ctx: Context, r: QuranAudio.Reciter, v: Boolean) =
        prefs(ctx).edit().putBoolean("complete_${r.key}", v).apply()

    /** Why the last download of [r] stopped, kept across restarts; null if it didn't. */
    fun lastMessage(ctx: Context, r: QuranAudio.Reciter): String? = prefs(ctx).getString("message_${r.key}", null)
    internal fun setLastMessage(ctx: Context, r: QuranAudio.Reciter, m: String?) =
        prefs(ctx).edit().putString("message_${r.key}", m).apply()

    fun sizeOnPhone(ctx: Context, r: QuranAudio.Reciter): Long = present(ctx, r).values.sum()

    fun start(ctx: Context, r: QuranAudio.Reciter) {
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, ReciterDownloadService::class.java).putExtra("reciter", r.key),
        )
    }

    fun stop(ctx: Context) {
        runCatching {
            ctx.startService(Intent(ctx, ReciterDownloadService::class.java).setAction(ReciterDownloadService.ACTION_STOP))
        }
    }

    fun delete(ctx: Context, r: QuranAudio.Reciter) {
        setComplete(ctx, r, false)
        setLastMessage(ctx, r, null)
        QuranAudio.localDir(ctx, r).deleteRecursively()
    }

    /** "650 ميجا", "1.2 جيجا" */
    fun sizeText(bytes: Long): String = if (bytes >= 1_000_000_000L) {
        String.format(java.util.Locale.ROOT, t("%.1f جيجا"), bytes / 1e9)
    } else {
        t("{0} ميجا", bytes / 1_000_000)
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
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cancelled.set(true)
            stopWork()
            if (worker?.isAlive != true) stopSelf()
            return START_NOT_STICKY
        }
        val r = QuranAudio.reciter(intent?.getStringExtra("reciter"))
        ServiceCompat.startForeground(
            this, ID, notification(r, ReciterDownloads.countLocal(this, r)),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (worker?.isAlive == true) return START_NOT_STICKY  // one download at a time
        cancelled.set(false)
        stopping.set(false)
        timedOut.set(false)
        noSpace.set(false)
        ReciterDownloads.setLastMessage(this, r, null)
        worker = Thread({ run(r) }, "reciter-download").also { it.start() }
        return START_NOT_STICKY
    }

    /** Stops queued and running work; files in progress are left as ".part" and discarded. */
    private fun stopWork() {
        stopping.set(true)
        pool?.shutdownNow()
    }

    /** Android 15: the daily data-sync time is used up. Stop at once; the worker records why. */
    override fun onTimeout(startId: Int, fgsType: Int) {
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
        stopSelf()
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
