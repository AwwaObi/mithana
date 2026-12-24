package com.adhan.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlin.concurrent.thread

/**
 * Fetches what the widgets show from the internet (the weather, the Harams' imams) while the app
 * is closed: a widget's own redraw has a few seconds and, in the background, often no network, so
 * the fetch waits here until the phone lets the app use one.
 */
class WidgetDataJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        thread(name = "WidgetData") {
            // The job may have been asked for by the imams alone.
            runCatching { if (PrayerWidgetProvider.anyShows(app, WidgetRenderer::showsWeather)) WeatherRepo.fetchIfNeeded(app) }
            runCatching { Imams.fetchIfNeeded(app) }
            // Whatever failed is asked for again by a later redraw, after its own wait.
            // Only after the redraws they asked for: with the job over, the phone may freeze the app.
            PrayerWidgetProvider.afterRedraws { jobFinished(params, false) }
        }
        return true
    }

    /** Stopped by the phone (network lost): try again. */
    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val ID = 7302

        /** Asks for a run as soon as there is a network; one already waiting stays as it is. */
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            runCatching {
                if (js.allPendingJobs.any { it.id == ID }) return
                js.schedule(JobInfo.Builder(ID, ComponentName(ctx, WidgetDataJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
            }
        }
    }
}
