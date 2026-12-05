package com.adhan.widget

import androidx.activity.enableEdgeToEdge
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * The khatma widget's settings with a live preview: background, how a page is shown, text size,
 * and one wird for the day or a share at each prayer. Used before adding the widget (the gallery)
 * and after (the widget's own «Settings» on the home screen). Every choice is saved and the
 * widgets on the home screen redraw at once.
 */
object KhatmaWidgetLook {
    /** Draws the preview off the main thread, one at a time. */
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun build(ctx: Context, onChanged: () -> Unit = {}): LinearLayout {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
        }
        fun heading(text: String) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ContextCompat.getColor(ctx, R.color.primary))
            setPadding(0, dp(16), 0, dp(8))
        }
        fun toggles(choices: List<Pair<Int, String>>, selected: Int, onPick: (Int) -> Unit) =
            MaterialButtonToggleGroup(ctx).apply {
                isSingleSelection = true
                isSelectionRequired = true
                choices.forEach { (v, label) ->
                    val b = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                        id = View.generateViewId()
                        text = label
                        minWidth = 0
                        setPadding(dp(4), 0, dp(4), 0)
                        setOnClickListener { onPick(v) }
                    }
                    addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    if (v == selected) check(b.id)
                }
            }

        val image = ImageView(ctx).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = t("معاينة صفحة الختمة")
        }
        root.addView(image, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(230)).apply {
            topMargin = dp(12)
        })
        // The Quran text and the page's layout are slow: drawn on one worker, the latest kept.
        var generation = 0
        fun redraw() {
            val gen = ++generation
            worker.execute {
                if (gen != generation) return@execute
                val bitmap = runCatching { KhatmaPageWidget.samplePreview(ctx, 320, 300) }.getOrNull() ?: return@execute
                image.post { if (gen == generation) image.setImageBitmap(bitmap) }
            }
            onChanged()
        }

        root.addView(heading(t("الخلفية")))
        val papers = ChipGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        KhatmaPageWidget.PAPERS.forEach { p ->
            papers.addView(Chip(ctx).apply {
                id = View.generateViewId()
                text = p.label
                isCheckable = true
                isChecked = KhatmaPageWidget.paperKey(ctx) == p.key
                if (p.paper != 0) {
                    chipIcon = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(p.paper)
                        setStroke(dp(1), p.accent)
                        setSize(dp(18), dp(18))
                    }
                    isChipIconVisible = true
                }
                setOnClickListener {
                    KhatmaPageWidget.setPaper(ctx, p.key)
                    redraw()
                }
            })
        }
        root.addView(papers)

        // How a page is shown comes first; the text size only matters when the page is cut by it.
        val sizeBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun showSizes() {
            sizeBox.visibility = if (KhatmaPageWidget.split(ctx) == KhatmaPageWidget.SPLIT_BY_SIZE) View.VISIBLE else View.GONE
        }
        root.addView(heading(t("تقسيم الصفحات")))
        root.addView(toggles(listOf(
            KhatmaPageWidget.SPLIT_MUSHAF to t("مصحف الملك فهد"),
            KhatmaPageWidget.SPLIT_BY_SIZE to t("حسب حجم الخط"),
        ), KhatmaPageWidget.split(ctx)) { v ->
            KhatmaPageWidget.setSplit(ctx, v)
            showSizes()
            redraw()
        })

        sizeBox.addView(heading(t("حجم الخط")))
        val chosenSize = KhatmaPageWidget.textSize(ctx).takeIf { it > 0 } ?: 20
        sizeBox.addView(toggles(KhatmaPageWidget.SIZES.filter { it > 0 }.map { it to KhatmaPageWidget.sizeLabel(it) }, chosenSize) { sp ->
            KhatmaPageWidget.setTextSize(ctx, sp)
            redraw()
        })
        root.addView(sizeBox)
        showSizes()

        root.addView(heading(t("الورد في الويدجت")))
        root.addView(toggles(listOf(0 to t("ورد واحد لليوم"), 1 to t("مقسّم على الصلوات")), if (Khatma.byPrayer(ctx)) 1 else 0) { v ->
            Khatma.setByPrayer(ctx, v == 1)
            redraw()
        })

        redraw()
        return root
    }
}

/**
 * «Settings» of a khatma widget already on the home screen (long-press → Settings, or the
 * pencil on One UI): the same choices as before adding it, saved and drawn at once, so the
 * widget never has to be removed and added again to change them.
 */
class KhatmaWidgetConfigActivity : AppCompatActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        AppFonts.applyTo(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()  // like the other screens; the insets are padded below
        AdhanApp.applyDarkAccent(this)
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Choices are saved as they are made, so leaving keeps the widget either way.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        // The Quran text loads with the preview, off the main thread (KhatmaWidgetLook).
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }
        content.addView(TextView(this).apply {
            text = t("تخصيص صفحة الختمة")
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ContextCompat.getColor(context, R.color.on_surface))
        })
        content.addView(KhatmaWidgetLook.build(this))
        content.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = t("خطة الختمة وبداية الورد")
            setIconResource(R.drawable.ic_nav_quran)
            minHeight = dp(48)
            setOnClickListener {
                startActivity(Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_PLAN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                done()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(20)
        })
        content.addView(MaterialButton(this).apply {
            text = t("تم")
            minHeight = dp(56)
            setOnClickListener { done() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })
        val scroll = NestedScrollView(this).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.bg))
            addView(content)
        }
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        AppFonts.enlargeTexts(window.decorView)
    }

    private fun done() {
        KhatmaPageWidget.refresh(this)
        finish()
    }
}
