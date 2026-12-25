package com.adhan.widget

import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip

/**
 * «المسبحة»: a free tasbih. Tap the big circle (or a volume button) to count; with a target the
 * phone gives a firmer buzz on reaching it. The phrase, target and count are kept between visits.
 */
class TasbihFragment : Fragment(), KeyHandler, WidePage {
    override val pageDp get() = 900

    private val phrases = listOf("سبحان الله", "الحمد لله", "الله أكبر", "لا إله إلا الله", "أستغفر الله", "اللهم صلِّ على محمد")
    private val targets = listOf(33, 100, 0)
    private lateinit var countView: TextView
    private lateinit var phraseView: TextView
    private lateinit var roundView: TextView
    private lateinit var circle: View
    /** The words' size against the usual one, as the octagon's. */
    private var wordScale = 1f
    private lateinit var beads: BeadRing

    private fun sp() = requireContext().getSharedPreferences("tasbih", android.content.Context.MODE_PRIVATE)
    private var phrase: Int
        get() = sp().getInt("phrase", 0).coerceIn(0, phrases.lastIndex)
        set(v) = sp().edit().putInt("phrase", v).apply()
    private var target: Int
        get() = sp().getInt("target", 33)
        set(v) = sp().edit().putInt("target", v).apply()
    private var count: Int
        get() = sp().getInt("count", 0)
        set(v) = sp().edit().putInt("count", v).apply()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val toolbar = MaterialToolbar(ctx).apply {
            title = t("المسبحة")
            setTitleTextAppearance(ctx, R.style.Text_TitleLarge)
            menu.add(t("إعادة العد")).apply {
                setIcon(R.drawable.ic_restore)
                androidx.core.view.MenuItemCompat.setIconTintList(this, android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.on_surface)))
                setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM)
                setOnMenuItemClickListener { count = 0; show(); true }
            }
        }
        backOnToolbar(toolbar)
        // On a wide screen the circle stands beside the choices, not under them.
        val sideBySide = WideScreen.twoColumns(ctx)
        fun label(value: String) = TextView(ctx).apply {
            text = value
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
        }

        fun choices(labels: List<String>, selected: Int, onPick: (Int) -> Unit) = ChoiceChips(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
            labels.forEachIndexed { i, label -> add(label, checked = i == selected) { onPick(i) } }
        }

        val controls = MaterialCardView(ctx).apply {
            setCardBackgroundColor(ctx.getColor(R.color.surface))
            cutCorners(dp(12).toFloat())
            strokeWidth = dp(1)
            strokeColor = ctx.getColor(R.color.outline)
            cardElevation = 0f
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                addView(label(t("الذكر")))
                addView(choices(phrases, phrase) { index ->
                    phrase = index
                    count = 0
                    show()
                })
                addView(thinStrip(ctx, top = 8, bottom = 6))
                addView(label(t("هدف العد")))
                val labels = targets.map { if (it == 0) t("بلا حد") else L.digits(it.toString()) }
                addView(choices(labels, targets.indexOf(target)) { index ->
                    target = targets[index]
                    count = 0
                    show()
                })
            })
        }
        lateinit var words: LinearLayout
        // The words are sized by the octagon, not the phone's font size: it doesn't grow with
        // that, and is smaller beside the choices or under a tall card, so they'd run over its rim.
        fun fitWords(size: Int) {
            wordScale = (beads.inside(size) / beads.inside(dp(316))).coerceIn(0.1f, 1.1f)
            fun TextView.dip(v: Float) = setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, v)
            fitPhrase()
            countView.dip(64f * wordScale)
            roundView.dip((12f * wordScale).coerceAtLeast(7f))
            // They keep inside its slanted sides.
            (size * 0.19f).toInt().let { words.setPadding(it, 0, it, 0) }
        }
        phraseView = TextView(ctx).apply {
            gravity = Gravity.CENTER
            typeface = runCatching { ResourcesCompat.getFont(ctx, R.font.amiri) }.getOrNull()
            setTextColor(ctx.getColor(R.color.on_surface))
        }
        countView = TextView(ctx).apply {
            gravity = Gravity.CENTER
            fontFeatureSettings = "tnum"
            includeFontPadding = false  // the three lines stand close, clear of the frame
            setTextColor(ctx.getColor(R.color.on_surface))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        roundView = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setTextColor(ctx.getColor(R.color.on_surface_variant))
        }
        circle = FrameLayout(ctx).apply {
            isClickable = true
            isFocusable = true
            contentDescription = t("اضغط للتسبيح")
            beads = BeadRing(ctx)
            background = beads
            words = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(phraseView)
                addView(countView)
                addView(roundView)
            }
            addView(words, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setOnClickListener { tick(it) }
        }
        fitWords(dp(188))
        show()
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(8))
            addView(label(t("اضغط على الدائرة أو زر الصوت للعد")).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(12))
            })
            if (!sideBySide) addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val stage = FrameLayout(ctx).apply {
                minimumHeight = dp(204)
                addView(circle, FrameLayout.LayoutParams(dp(188), dp(188), Gravity.CENTER))
                addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                    val size = minOf(dp(if (sideBySide) 360 else 316), right - left, bottom - top - dp(16))
                    if (size > 0 && circle.layoutParams.width != size) {
                        circle.layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
                        fitWords(size)
                    }
                }
            }
            if (sideBySide) addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(controls, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(stage, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(WideScreen.GUTTER_DP) })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            else addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            addView(toolbar)
            addView(zelligeStrip(ctx))
            addView(NestedScrollView(ctx).apply {
                isFillViewport = true
                addView(body)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    /** The dhikr at its usual size, or smaller where a long one would run over the octagon's slanted frame. */
    private fun fitPhrase() {
        val scale = wordScale * resources.displayMetrics.density
        val usual = 26f * scale
        val paint = android.text.TextPaint(phraseView.paint).apply { textSize = usual }
        val wide = paint.measureText(phraseView.text.toString())
        val room = 126f * scale
        phraseView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, if (wide > room) usual * room / wide else usual)
    }

    private fun tick(v: View) {
        count += 1
        val done = target > 0 && count % target == 0
        v.performHapticFeedback(if (done) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP)
        show()
    }

    private fun show() {
        if (!::countView.isInitialized) return
        phraseView.text = phrases[phrase]
        fitPhrase()
        val n = count
        countView.text = L.digits((if (target > 0) n % target else n).toString())
        // Without a target the beads go round every 33.
        val round = if (target > 0) target else 33
        beads.show(round, n % round)
        roundView.text = when {
            target <= 0 -> t("المجموع {0}", n)
            else -> t("{0} من {1} · الدورات {2}", n % target, target, n / target)
        }
        // The circle's own name hides the texts in it from a screen reader: this says them, at each count.
        androidx.core.view.ViewCompat.setStateDescription(circle, "${phraseView.text}، ${countView.text}، ${roundView.text}")
    }

    override fun onKey(keyCode: Int): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            view?.let { tick(it) }
            return true
        }
        return false
    }

    /** On a keyboard, Space or Enter counts one. */
    override fun onKeyboardKey(keyCode: Int, event: KeyEvent): Boolean {
        if (!event.hasNoModifiers() || keyCode !in COUNT_KEYS) return false
        // A held key counts once, not with every repeat.
        if (event.repeatCount > 0) return true
        view?.let { tick(it) }
        return true
    }

    override fun keyboardShortcuts() = countShortcuts(t("المسبحة"))
}
