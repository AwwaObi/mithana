package com.adhan.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import kotlin.concurrent.thread

/**
 * Fetches the khatma widget's benefit (Tafsir al-Sa'di from Quran.com). A widget's broadcast has
 * a few seconds and, in the background, no network, so the fetch waits here for a moment when the
 * phone lets the app use the network; «فائدة أخرى» asks for it to run at once (expedited).
 */
class KhatmaLessonJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        thread(name = "KhatmaLesson") {
            val done = runCatching { KhatmaPageWidget.fetchLessonNow(app) }.getOrDefault(false)
            jobFinished(params, !done)
        }
        return true
    }

    /** Stopped by the phone (network lost): try again. */
    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val ID = 7301

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            val builder = JobInfo.Builder(ID, ComponentName(ctx, KhatmaLessonJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            if (Build.VERSION.SDK_INT >= 31) builder.setExpedited(true)
            val scheduled = runCatching { js.schedule(builder.build()) == JobScheduler.RESULT_SUCCESS }.getOrDefault(false)
            // Expedited quota used up (refused by its result, not an exception): an ordinary job still runs soon.
            if (!scheduled && Build.VERSION.SDK_INT >= 31) runCatching {
                js.schedule(JobInfo.Builder(ID, ComponentName(ctx, KhatmaLessonJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
            }
        }
    }
}
