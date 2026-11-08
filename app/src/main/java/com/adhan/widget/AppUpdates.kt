package com.adhan.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Updates through Google Play's own in-app update service: when Play has a newer version, a
 * dialog offers it (once a day at most, never forced); it downloads in the background while the
 * app is used, then asks to restart. After an update, «ما الجديد» shows that version's changes once.
 * Installed from outside Play (an APK), Play reports nothing and none of this appears.
 */
object AppUpdates {
    private const val DAY = 24 * 60 * 60_000L

    private fun sp(ctx: Context) = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private var manager: AppUpdateManager? = null
    private var listener: InstallStateUpdatedListener? = null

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

    /** Called when the main screen opens: an update finished downloading, or a new one on Play. */
    fun check(activity: Activity, force: Boolean = false) {
        val m = manager ?: AppUpdateManagerFactory.create(activity.applicationContext).also { manager = it }
        m.appUpdateInfo.addOnSuccessListener { info ->
            if (activity.isFinishing || activity.isDestroyed) return@addOnSuccessListener
            if (info.installStatus() == InstallStatus.DOWNLOADED) {
                askRestart(activity, m)
                return@addOnSuccessListener
            }
            val available = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
            if (!available) {
                if (force) (activity as? MainActivity)?.toast(t("عندك آخر إصدار"))
                return@addOnSuccessListener
            }
            val p = sp(activity)
            if (!force && System.currentTimeMillis() - p.getLong("asked_at", 0) < DAY) return@addOnSuccessListener
            p.edit().putLong("asked_at", System.currentTimeMillis()).apply()
            MaterialAlertDialogBuilder(activity)
                .setIcon(R.drawable.ic_update)
                .setTitle(t("تحديث جديد متوفر"))
                .setMessage(t("نزل إصدار جديد من «مِئذنة» على Google Play. يتحمّل في الخلفية وتقدر تكمل استخدام التطبيق."))
                .setPositiveButton(t("حدّث الآن")) { _, _ -> start(activity, m, info) }
                .setNegativeButton(t("لاحقاً"), null)
                .show()
        }.addOnFailureListener {
            if (force) openStore(activity)
        }
    }

    private fun start(activity: Activity, m: AppUpdateManager, info: com.google.android.play.core.appupdate.AppUpdateInfo) {
        listener?.let { m.unregisterListener(it) }
        val l = InstallStateUpdatedListener { state ->
            if (state.installStatus() == InstallStatus.DOWNLOADED && !activity.isFinishing) askRestart(activity, m)
        }
        listener = l
        m.registerListener(l)
        runCatching { m.startUpdateFlow(info, activity, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()) }
            .onFailure { openStore(activity) }
    }

    private fun askRestart(activity: Activity, m: AppUpdateManager) {
        MaterialAlertDialogBuilder(activity)
            .setIcon(R.drawable.ic_update)
            .setTitle(t("التحديث جاهز"))
            .setMessage(t("تم تحميل الإصدار الجديد. يعيد التطبيق تشغيل نفسه خلال ثوانٍ، وتبقى إعداداتك والتنبيهات كما هي."))
            .setPositiveButton(t("ثبّت الآن")) { _, _ -> m.completeUpdate() }
            .setNegativeButton(t("لاحقاً"), null)
            .show()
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
