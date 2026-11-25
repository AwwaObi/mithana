package com.adhan.widget

import android.graphics.drawable.GradientDrawable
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
class TasbihFragment : Fragment(), KeyHandler {
    private val phrases = listOf("سبحان الله", "الحمد لله", "الله أكبر", "لا إله إلا الله", "أستغفر الله", "اللهم صلِّ على محمد")
    private val targets = listOf(33, 100, 0)
    private lateinit var countView: TextView
    private lateinit var phraseView: TextView
    private lateinit var roundView: TextView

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
                setIcon(R.drawable.ic_repeat)
                androidx.core.view.MenuItemCompat.setIconTintList(this, android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.on_surface)))
                setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM)
                setOnMenuItemClickListener { count = 0; show(); true }
            }
        }
        backOnToolbar(toolbar)
        fun label(value: String) = TextView(ctx).apply {
            text = value
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
        }

        fun choices(labels: List<String>, selected: Int, columns: Int, onPick: (Int) -> Unit): LinearLayout {
            val group = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val chips = labels.mapIndexed { index, value ->
                (inflater.inflate(R.layout.item_choice_chip, group, false) as Chip).apply {
                    text = value
                    isCheckable = true
                    isChecked = index == selected
                    isCheckedIconVisible = false
                    minHeight = dp(46)
                }
            }
            chips.forEachIndexed { index, chip ->
                chip.setOnClickListener {
                    chips.forEachIndexed { i, choice -> choice.isChecked = i == index }
                    onPick(index)
                }
            }
            chips.chunked(columns).forEach { row ->
                group.addView(LinearLayout(ctx).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    row.forEachIndexed { index, chip ->
                        addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (index < row.lastIndex) marginEnd = dp(8)
                        })
                    }
                })
            }
            return group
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
                addView(choices(phrases, phrase, columns = 2) { index ->
                    phrase = index
                    count = 0
                    show()
                })
                addView(label(t("هدف العد")).apply { setPadding(0, dp(8), 0, 0) })
                val labels = targets.map { if (it == 0) t("بلا حد") else L.digits(it.toString()) }
                addView(choices(labels, targets.indexOf(target), columns = 3) { index ->
                    target = targets[index]
                    count = 0
                    show()
                })
            })
        }
        phraseView = TextView(ctx).apply {
            textSize = 26f
            gravity = Gravity.CENTER
            typeface = runCatching { ResourcesCompat.getFont(ctx, R.font.amiri) }.getOrNull()
            setTextColor(ctx.getColor(R.color.on_surface))
        }
        countView = TextView(ctx).apply {
            textSize = 64f
            gravity = Gravity.CENTER
            setTextColor(ctx.getColor(R.color.primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        roundView = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodySmall)
            gravity = Gravity.CENTER
            setTextColor(ctx.getColor(R.color.on_surface_variant))
        }
        val circle = FrameLayout(ctx).apply {
            isClickable = true
            isFocusable = true
            contentDescription = t("اضغط للتسبيح")
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ctx.getColor(R.color.surface))
                setStroke(dp(3), ctx.getColor(R.color.primary))
            }
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(phraseView)
                addView(countView)
                addView(roundView)
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setOnClickListener { tick(it) }
        }
        show()
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(8))
            addView(label(t("اضغط على الدائرة أو زر الصوت للعد")).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(12))
            })
            addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(FrameLayout(ctx).apply {
                minimumHeight = dp(204)
                addView(circle, FrameLayout.LayoutParams(dp(188), dp(188), Gravity.CENTER))
                addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                    val size = minOf(dp(280), right - left, bottom - top - dp(16))
                    if (size > 0 && circle.layoutParams.width != size) {
                        circle.layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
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

    private fun tick(v: View) {
        count += 1
        val done = target > 0 && count % target == 0
        v.performHapticFeedback(if (done) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP)
        show()
    }

    private fun show() {
        if (!::countView.isInitialized) return
        phraseView.text = phrases[phrase]
        val n = count
        countView.text = L.digits((if (target > 0) n % target else n).toString())
        roundView.text = when {
            target <= 0 -> t("المجموع {0}", n)
            else -> t("{0} من {1} · الدورات {2}", n % target, target, n / target)
        }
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
