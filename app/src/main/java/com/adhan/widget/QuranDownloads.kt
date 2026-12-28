package com.adhan.widget

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/*
 * Downloading reciters for offline listening.
 */

internal fun QuranFragment.manageDownloads() {
    val ctx = requireContext()
    val d = resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val box = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = L.direction
        setPadding(dp(20), dp(4), dp(20), 0)
    }
    box.addView(TextView(ctx).apply {
        text = t("يُحمَّل المصحف كاملاً بصوت القارئ (٦٢٣٦ آية، حوالي ٥٠٠ ميجا إلى ١٫٢ جيجا) ليعمل بدون إنترنت. يُفضّل التحميل على الواي فاي، ويكمل من حيث توقف.")
        setTextAppearance(R.style.Text_BodySmall)
        setTextColor(ctx.getColor(R.color.on_surface_variant))
        setPadding(0, 0, 0, dp(8))
    })
    val rows = QuranAudio.RECITERS.map { r ->
        val status = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
        }
        val action = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            minWidth = 0
            setPadding(dp(12), 0, dp(12), 0)
        }
        box.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(ctx).apply {
                    text = r.name
                    setTextAppearance(R.style.Text_TitleMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                })
                addView(status)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(action)
        })
        Triple(r, status, action)
    }
    // Each reciter's files are counted once, in the background; the rows read the counts.
    val counting = java.util.concurrent.atomic.AtomicBoolean(false)
    lateinit var renderAll: (ReciterDownloads.State?) -> Unit
    fun countInBackground() {
        if (!counting.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        Thread {
            QuranAudio.RECITERS.forEach { ReciterDownloads.local(app, it) }
            counting.set(false)
            android.os.Handler(android.os.Looper.getMainLooper()).post { renderAll(ReciterDownloads.state) }
        }.start()
    }
    fun render(state: ReciterDownloads.State?) {
        if (!isAdded) return
        rows.forEach { (r, status, action) ->
            val running = state?.running == true && state.reciter == r.key
            val local = if (running) null else ReciterDownloads.cachedLocal(r)
            val busyOther = state?.running == true && state.reciter != r.key
            if (!running && local == null) {
                // Not counted yet: a moment, while the folder is read.
                status.text = "…"
                action.isEnabled = false
                countInBackground()
                return@forEach
            }
            val count = if (running) state!!.done else local!!.count
            // Complete only once a finished download has checked every file.
            val complete = !running && ReciterDownloads.isCompleteCached(ctx, r) == true
            val stopped = if (state?.reciter == r.key && !running) state.error else ReciterDownloads.lastMessage(ctx, r)
            status.text = when {
                running -> t("جارٍ التحميل… {0}٪", count * 100 / ReciterDownloads.TOTAL)
                complete -> t("على الجوال · {0}", ReciterDownloads.sizeText(local!!.bytes))
                stopped != null -> stopped
                count > 0 -> t("محمّل {0}٪", count * 100 / ReciterDownloads.TOTAL)
                else -> t("غير محمّل")
            }
            action.isEnabled = !busyOther
            action.text = when {
                running -> t("إيقاف")
                complete -> t("حذف")
                count > 0 -> t("متابعة التحميل")
                else -> t("تحميل")
            }
            action.setOnClickListener {
                when {
                    running -> ReciterDownloads.stop(ctx)
                    complete -> MaterialAlertDialogBuilder(ctx)
                        .setTitle(t("حذف تلاوة {0} من الجوال؟", r.name))
                        .setMessage(t("تبقى التلاوة متاحة عبر الإنترنت."))
                        .setPositiveButton(t("حذف")) { _, _ ->
                            // Thousands of files: deleted in the background, the row waits.
                            status.text = "…"
                            action.isEnabled = false
                            val app = ctx.applicationContext
                            Thread {
                                ReciterDownloads.delete(app, r)
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    renderAll(ReciterDownloads.state)
                                    updateReciterViews()
                                    // What is queued still points at the files: it goes on online.
                                    if (isAdded) requeue(r, r)
                                }
                            }.start()
                        }
                        .setNegativeButton(t("إلغاء"), null)
                        .show().also(::own)
                    else -> (activity as? MainActivity)?.requestNotifications {
                        ReciterDownloads.start(ctx, r)
                    }
                }
            }
        }
    }
    renderAll = ::render
    val listener: (ReciterDownloads.State?) -> Unit = {
        render(it)
        if (it?.running == false) updateReciterViews()
    }
    ReciterDownloads.listen(listener)
    render(ReciterDownloads.state)
    downloadsDialog = MaterialAlertDialogBuilder(ctx)
        .setTitle(t("تحميل التلاوات"))
        .setView(androidx.core.widget.NestedScrollView(ctx).apply { addView(box) })
        .setNegativeButton(t("إغلاق"), null)
        .setOnDismissListener { ReciterDownloads.unlisten(listener) }
        .show().also(::own)
}
