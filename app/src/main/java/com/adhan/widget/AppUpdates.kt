package com.adhan.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Updates come from Google Play itself, like any other app: the app never asks on its own.
 * «البحث عن تحديث» in Settings opens the app's page on Play. After an update, «ما الجديد» shows
 * that version's changes once.
 */
object AppUpdates {
    private const val DAY = 24 * 60 * 60_000L

    private fun sp(ctx: Context) = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)

    /**
     * Asks for a rating on Google Play (Play's own small sheet, which it may choose not to show):
     * only after a week of use and ten openings, and not again for two months.
     */
    fun maybeAskReview(activity: Activity) {
        val p = sp(activity)
        val now = System.currentTimeMillis()
        val first = p.getLong("first_open", 0L).takeIf { it > 0 } ?: now.also { p.edit().putLong("first_open", it).apply() }
        val opens = p.getInt("opens", 0) + 1
        p.edit().putInt("opens", opens).apply()
        if (opens < 10 || now - first < 7 * DAY || now - p.getLong("review_at", 0) < 60 * DAY) return
        p.edit().putLong("review_at", now).apply()
        val m = com.google.android.play.core.review.ReviewManagerFactory.create(activity.applicationContext)
        m.requestReviewFlow().addOnSuccessListener { info ->
            if (!activity.isFinishing && !activity.isDestroyed) m.launchReviewFlow(activity, info)
        }
    }

    /** The app's page on Google Play. */
    fun openStore(activity: Activity) {
        val pkg = activity.packageName
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))) }
            .onFailure {
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))) }
            }
    }

    /** Once after each update (not on the first install): what changed in this version. */
    fun showWhatsNew(activity: Activity) {
        val p = sp(activity)
        @Suppress("DEPRECATION")
        val code = activity.packageManager.getPackageInfo(activity.packageName, 0).versionCode
        val seen = p.getInt("seen_version", 0)
        p.edit().putInt("seen_version", code).apply()
        if (seen == 0 || seen >= code) return
        val latest = ChangelogFragment.load(activity).firstOrNull() ?: return
        MaterialAlertDialogBuilder(activity)
            .setIcon(R.drawable.ic_sparkle)
            .setTitle(t("ما الجديد في {0}", latest.name))
            .setMessage(latest.items.joinToString("\n\n") { "•  $it" })
            .setPositiveButton(t("تمام"), null)
            .setNeutralButton(t("كل التحديثات")) { _, _ -> (activity as? MainActivity)?.push(ChangelogFragment()) }
            .show()
    }
}
