package com.adhan.widget

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import kotlin.concurrent.thread

/**
 * The tafsir of the tapped ayah only, in a bottom sheet: the ayah in full, the five books as tabs
 * (the last one chosen opens first), buttons to the previous / next ayah, and back to the mushaf. [onAyah] tells the reader
 * which ayah is shown, so it can follow.
 */
class TafsirSheet(
    private val host: Fragment,
    private var ayah: Int,
    private val quranFont: Typeface?,
    private val onAyah: (Int) -> Unit,
) {
    private val ctx = host.requireContext()
    private val d = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    private val dialog = BottomSheetDialog(ctx)
    private var source = Tafsir.preferred(ctx)
    /** Increases with each request, so a slow answer for an old ayah or book is ignored. */
    private var request = 0

    private lateinit var label: TextView
    private lateinit var ayahText: TextView
    private lateinit var body: TextView
    private lateinit var note: TextView
    private lateinit var credit: TextView
    private lateinit var spinner: ProgressBar
    private lateinit var errorBox: LinearLayout
    private lateinit var errorText: TextView
    private lateinit var scroll: NestedScrollView
    private lateinit var next: MaterialButton
    private lateinit var prev: MaterialButton

    fun show() {
        dialog.setContentView(build())
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.show()
        showAyah()
    }

    private fun build(): View {
        val ink = ctx.getColor(R.color.on_surface)
        val dim = ctx.getColor(R.color.on_surface_variant)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(8), dp(20), dp(12))
            minimumHeight = (ctx.resources.displayMetrics.heightPixels * 0.85f).toInt()
        }
        label = TextView(ctx).apply {
            setTextAppearance(R.style.Text_TitleMedium)
            setTextColor(ink)
            gravity = Gravity.CENTER
        }
        // Title, with a back button that closes the tafsir and returns to the mushaf.
        root.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_arrow_back)
                contentDescription = t("رجوع إلى المصحف")
                setOnClickListener { dialog.dismiss() }
            })
            addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            // Balances the back button so the title stays centred.
            addView(View(ctx), LinearLayout.LayoutParams(dp(48), 1))
        })

        // The ayah in full; it scrolls with its tafsir.
        ayahText = TextView(ctx).apply {
            typeface = quranFont
            textSize = 22f
            setTextColor(ink)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            setLineSpacing(0f, 1.6f)
            setPadding(dp(4), dp(12), dp(4), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 18 * d
                setColor(ctx.getColor(R.color.primary_container))
            }
        }

        val tabs = TabLayout(ctx).apply {
            tabMode = TabLayout.MODE_FIXED
            tabGravity = TabLayout.GRAVITY_FILL
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            Tafsir.SOURCES.forEach { s -> addTab(newTab().setText(s.tab)) }
        }
        root.addView(tabs)
        tabs.getTabAt(Tafsir.SOURCES.indexOf(source))?.select()
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                source = Tafsir.SOURCES[tab.position]
                Tafsir.setPreferred(ctx, source)
                loadText()
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })

        note = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.primary))
            setPadding(0, dp(12), 0, 0)
            visibility = View.GONE
        }
        root.addView(note)

        val area = FrameLayout(ctx)
        body = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodyLarge)
            textSize = 18f
            setTextColor(ink)
            setLineSpacing(0f, 1.35f)
            textDirection = View.TEXT_DIRECTION_RTL
            setTextIsSelectable(true)
            setPadding(0, dp(12), 0, dp(16))
        }
        scroll = NestedScrollView(ctx).apply {
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(ayahText)
                addView(body)
            })
        }
        area.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        spinner = ProgressBar(ctx)
        area.addView(spinner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        errorText = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(dim)
            gravity = Gravity.CENTER
        }
        errorBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(errorText)
            addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = t("إعادة المحاولة")
                setOnClickListener { loadText() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
            visibility = View.GONE
        }
        area.addView(errorBox, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(area, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        credit = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(dim)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(credit)

        // Previous and next ayah, side by side (previous on the right in Arabic).
        prev = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = t("الآية السابقة")
            setIconResource(R.drawable.ic_arrow_back)
            setOnClickListener { move(-1) }
        }
        next = MaterialButton(ctx).apply {
            text = t("الآية التالية")
            setIconResource(R.drawable.ic_arrow_forward)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
            setOnClickListener { move(1) }
        }
        root.addView(LinearLayout(ctx).apply {
            addView(prev, LinearLayout.LayoutParams(0, dp(56), 1f).apply { marginEnd = dp(8) })
            addView(next, LinearLayout.LayoutParams(0, dp(56), 1f).apply { marginStart = dp(8) })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        return root
    }

    private fun move(step: Int) {
        val to = ayah + step
        if (to !in 0..6235) return
        ayah = to
        onAyah(ayah)
        showAyah()
    }

    private fun showAyah() {
        val s = QuranData.suraOf(ayah)
        val aya = ayah - QuranData.suras[s].start + 1
        label.text = t("سورة {0} · الآية {1}", QuranData.suras[s].name, QuranData.arabicDigits(aya))
        ayahText.text = QuranData.display(ayah)
        prev.isEnabled = ayah > 0
        next.isEnabled = ayah < 6235
        loadText()
    }

    /** Loads the current book for the current ayah; a passage covering several ayahs is noted. */
    private fun loadText() {
        val id = ++request
        val s = source
        val a = ayah
        spinner.visibility = View.VISIBLE
        errorBox.visibility = View.GONE
        body.visibility = View.INVISIBLE
        scroll.scrollTo(0, 0)
        note.visibility = View.GONE
        credit.text = t("{0} — {1}\nالمصدر: {2}", s.title, s.author, Tafsir.PROVIDER)
        val app = ctx.applicationContext
        thread {
            val result = runCatching {
                // Some books explain a group of ayahs once, under its first ayah: look back for it.
                var at = a
                var entry = loadAt(app, s, at)
                while (entry.html.isBlank() && at > 0 && a - at < 15 &&
                    QuranData.suraOf(at - 1) == QuranData.suraOf(a)
                ) {
                    at--
                    entry = loadAt(app, s, at)
                }
                at to entry
            }
            host.activity?.runOnUiThread {
                if (id != request || !dialog.isShowing) return@runOnUiThread
                spinner.visibility = View.GONE
                result.onSuccess { (at, entry) ->
                    if (entry.html.isBlank()) {
                        showError(t("لا يوجد في {0} نص لهذه الآية.", s.title), retry = false)
                        return@onSuccess
                    }
                    body.text = Tafsir.toDisplay(entry.html)
                    body.visibility = View.VISIBLE
                    scroll.visibility = View.VISIBLE
                    scroll.scrollTo(0, 0)
                    val covered = entry.ayahKeys.mapNotNull { it.substringAfter(':').toIntOrNull() }.sorted()
                    val sura = QuranData.suraOf(a)
                    val first = QuranData.suras[sura].start
                    when {
                        at != a -> {
                            note.text = t("تفسير هذه الآية جاء مع الآية {0} في هذا الكتاب", QuranData.arabicDigits(at - first + 1))
                            note.visibility = View.VISIBLE
                        }
                        covered.size > 1 -> {
                            note.text = t("يشمل الآيات {0}–{1}", QuranData.arabicDigits(covered.first()), QuranData.arabicDigits(covered.last()))
                            note.visibility = View.VISIBLE
                        }
                    }
                }.onFailure { e ->
                    val offline = (e as? Tafsir.LoadError)?.offline ?: true
                    showError(
                        if (offline) t("تعذّر تحميل التفسير. تأكد من اتصالك بالإنترنت ثم أعد المحاولة.\n(التفاسير اللي فتحتها قبل تبقى محفوظة على جوالك)")
                        else t("الخدمة لم ترجع التفسير الآن. أعد المحاولة بعد قليل."),
                        retry = true,
                    )
                }
            }
        }
    }

    private fun loadAt(ctx: android.content.Context, s: Tafsir.Source, a: Int): Tafsir.Entry {
        val sura = QuranData.suraOf(a)
        return Tafsir.load(ctx, s, sura + 1, a - QuranData.suras[sura].start + 1)
    }

    private fun showError(text: String, retry: Boolean) {
        errorText.text = text
        errorBox.getChildAt(1).visibility = if (retry) View.VISIBLE else View.GONE
        errorBox.visibility = View.VISIBLE
    }
}
