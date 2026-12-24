package com.adhan.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Updates from Google Play inside the app ([InAppUpdate]): checked quietly each time the app comes
 * to the front, offered in a small bar, downloaded in the background. After an update, «ما الجديد»
 * shows that version's changes once.
 */
object AppUpdates {
    private const val DAY = 24 * 60 * 60_000L

    private fun sp(ctx: Context) = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)

    /**
     * Asks for a rating on Google Play (Play's own small sheet, which it may choose not to show):
     * only after three days of use and five openings, and not again for two months. With [ask]
     * false (a launch already showing «ما الجديد») the opening is only counted.
     */
    fun maybeAskReview(activity: Activity, ask: Boolean = true) {
        val p = sp(activity)
        val now = System.currentTimeMillis()
        val first = p.getLong("first_open", 0L).takeIf { it > 0 } ?: now.also { p.edit().putLong("first_open", it).apply() }
        val opens = p.getInt("opens", 0) + 1
        p.edit().putInt("opens", opens).apply()
        if (!ask || opens < 5 || now - first < 3 * DAY || now - p.getLong("review_at", 0) < 60 * DAY) return
        p.edit().putLong("review_at", now).apply()
        val m = com.google.android.play.core.review.ReviewManagerFactory.create(activity.applicationContext)
        m.requestReviewFlow().addOnSuccessListener { info ->
            if (!activity.isFinishing && !activity.isDestroyed) m.launchReviewFlow(activity, info)
        }
    }

    /**
     * «قيّم مِئذنة» in Settings: Play's own small rating sheet in the app (the user picks the stars
     * and sends). Play never says whether it showed it and may skip it (asked too often, or not
     * installed from Play): a flow that ends at once showed nothing, so the store page opens instead
     * and the button never does nothing.
     */
    fun rate(activity: Activity) {
        val m = runCatching { com.google.android.play.core.review.ReviewManagerFactory.create(activity.applicationContext) }
            .getOrNull() ?: return openStore(activity)
        m.requestReviewFlow()
            .addOnSuccessListener { info ->
                if (activity.isFinishing || activity.isDestroyed) return@addOnSuccessListener
                val started = android.os.SystemClock.elapsedRealtime()
                m.launchReviewFlow(activity, info).addOnCompleteListener {
                    if (android.os.SystemClock.elapsedRealtime() - started < SHEET_SKIPPED_MS &&
                        !activity.isFinishing && !activity.isDestroyed
                    ) openStore(activity)
                }
            }
            .addOnFailureListener { if (!activity.isFinishing && !activity.isDestroyed) openStore(activity) }
    }

    /**
     * A rating flow that ends sooner than this never showed its sheet: a skipped one ends almost
     * at once, while a shown one takes longer than this just to slide in and be closed.
     */
    private const val SHEET_SKIPPED_MS = 400L

    /** The app's page on Google Play. */
    fun openStore(activity: Activity) {
        val pkg = activity.packageName
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))) }
            .onFailure {
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))) }
            }
    }

    /**
     * Once after each update (not on the first install): what changed in this version. True if it
     * showed; [then] runs once it is closed, unless the user went on to «كل التحديثات».
     */
    fun showWhatsNew(activity: Activity, then: () -> Unit = {}): Boolean {
        val p = sp(activity)
        @Suppress("DEPRECATION")
        val code = activity.packageManager.getPackageInfo(activity.packageName, 0).versionCode
        val seen = p.getInt("seen_version", 0)
        p.edit().putInt("seen_version", code).apply()
        if (seen == 0 || seen >= code) return false
        val latest = ChangelogFragment.load(activity).firstOrNull() ?: return false
        var reading = false
        MaterialAlertDialogBuilder(activity)
            .setIcon(R.drawable.ic_sparkle)
            .setTitle(t("ما الجديد في {0}", latest.name))
            .setMessage(latest.items.joinToString("\n\n") { "•  $it" })
            .setPositiveButton(t("تمام"), null)
            .setNeutralButton(t("كل التحديثات")) { _, _ ->
                reading = true
                (activity as? MainActivity)?.push(ChangelogFragment())
            }
            .setOnDismissListener { if (!reading) then() }
            .show()
        return true
    }
}

/**
 * Google Play's in-app update, the flexible kind: each time the app comes to the front Play is
 * asked quietly whether a newer version exists; if so a small bar offers «حدّث». Play asks the
 * user once, downloads in the background while the app is in use, then the bar offers
 * «أعد التشغيل». A user who turns Play's sheet down is not offered the bar again that day.
 * Works only for installs from Google Play; elsewhere the check fails and nothing shows.
 */
class InAppUpdate(private val activity: MainActivity, private val anchor: () -> android.view.View?) {
    private val manager by lazy {
        com.google.android.play.core.appupdate.AppUpdateManagerFactory.create(activity.applicationContext)
    }
    private val launcher = activity.registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            prefs().edit().putLong("update_declined_at", System.currentTimeMillis()).apply()
        }
    }

    private fun prefs() = activity.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE)

    /** Play's sheet turned down today: the bar waits for tomorrow (Settings still checks at once). */
    private fun declinedToday() = android.text.format.DateUtils.isToday(prefs().getLong("update_declined_at", 0L))
    private var bar: com.google.android.material.snackbar.Snackbar? = null
    private val listener = com.google.android.play.core.install.InstallStateUpdatedListener { state ->
        if (state.installStatus() == com.google.android.play.core.install.model.InstallStatus.DOWNLOADED) offerRestart()
    }

    fun onStart() {
        runCatching { manager.registerListener(listener) }
        check(fromSettings = false)
    }

    fun onStop() {
        runCatching { manager.unregisterListener(listener) }
    }

    /** «البحث عن تحديث» in Settings: the same check, with an answer when there is nothing to do. */
    fun checkNow() = check(fromSettings = true)

    private fun check(fromSettings: Boolean) {
        val task = runCatching { manager.appUpdateInfo }.getOrNull()
        if (task == null) {
            if (fromSettings) AppUpdates.openStore(activity)
            return
        }
        task.addOnSuccessListener { info ->
            if (activity.isFinishing || activity.isDestroyed) return@addOnSuccessListener
            val status = info.installStatus()
            val busy = status == InstallStatusCodes.PENDING || status == InstallStatusCodes.DOWNLOADING ||
                status == InstallStatusCodes.INSTALLING
            val waiting = info.updateAvailability() == com.google.android.play.core.install.model.UpdateAvailability.UPDATE_AVAILABLE
            val available = waiting &&
                info.isUpdateTypeAllowed(com.google.android.play.core.install.model.AppUpdateType.FLEXIBLE)
            when {
                status == InstallStatusCodes.DOWNLOADED -> offerRestart()
                busy -> if (fromSettings) toast(t("التحديث يُنزَّل الآن"))
                available && fromSettings -> start(info)
                // A version Play won't fetch in the background here (e.g. too little space): its store page.
                waiting && fromSettings -> AppUpdates.openStore(activity)
                available && !declinedToday() -> offerUpdate(info)
                !fromSettings -> Unit
                info.updateAvailability() == com.google.android.play.core.install.model.UpdateAvailability.UPDATE_NOT_AVAILABLE ->
                    toast(t("مِئذنة محدّثة"))
                // Play doesn't know yet (still refreshing, or offline): let the store page answer.
                else -> AppUpdates.openStore(activity)
            }
        }.addOnFailureListener { if (fromSettings) AppUpdates.openStore(activity) }
    }

    private fun start(info: com.google.android.play.core.appupdate.AppUpdateInfo) {
        // Play may refuse without an error (the info already used or out of date): its store page then.
        val started = runCatching {
            manager.startUpdateFlowForResult(
                info,
                launcher,
                com.google.android.play.core.appupdate.AppUpdateOptions
                    .defaultOptions(com.google.android.play.core.install.model.AppUpdateType.FLEXIBLE),
            )
        }.getOrDefault(false)
        if (!started) AppUpdates.openStore(activity)
    }

    private fun offerUpdate(info: com.google.android.play.core.appupdate.AppUpdateInfo) {
        if (bar?.isShownOrQueued == true) return
        show(t("تحديث متوفر"), t("حدّث"), 10_000) { start(info) }
    }

    private fun offerRestart() {
        if (activity.isFinishing || activity.isDestroyed) return
        bar?.dismiss()
        // Not indefinite: it can't be swiped away here and would cover the screen's foot; it comes back on the next open.
        show(t("اكتمل تنزيل التحديث"), t("أعد التشغيل"), 15_000) {
            // An install that fails (e.g. the space filled up since): the store page instead of nothing.
            runCatching { manager.completeUpdate().addOnFailureListener { AppUpdates.openStore(activity) } }
                .onFailure { AppUpdates.openStore(activity) }
        }
    }

    /** The bar on the unified system: navy panel with cut corners, gold action, above the bottom bar. */
    private fun show(text: String, action: String, duration: Int, onAction: () -> Unit) {
        val root = activity.findViewById<android.view.View>(R.id.content) ?: return
        val s = com.google.android.material.snackbar.Snackbar.make(root, text, duration)
            .setAction(action) { onAction() }
            .setTextColor(android.graphics.Color.WHITE)
            .setActionTextColor(androidx.core.content.ContextCompat.getColor(activity, R.color.hero_gold))
        s.view.backgroundTintList = null
        s.view.background = Shapes.cut(activity, Shapes.MEDIUM, androidx.core.content.ContextCompat.getColor(activity, R.color.rail_navy))
        anchor()?.let { s.anchorView = it }
        bar = s
        s.show()
    }

    private fun toast(msg: String) = android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show()

    private object InstallStatusCodes {
        const val PENDING = com.google.android.play.core.install.model.InstallStatus.PENDING
        const val DOWNLOADING = com.google.android.play.core.install.model.InstallStatus.DOWNLOADING
        const val INSTALLING = com.google.android.play.core.install.model.InstallStatus.INSTALLING
        const val DOWNLOADED = com.google.android.play.core.install.model.InstallStatus.DOWNLOADED
    }
}
