package com.adhan.widget

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View.MeasureSpec
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * An in-app, coach-mark tour. It does not show a slide deck: every step dims the screen, lights up
 * the real control, and points an arrow from a short note to it. The spotlight glides from one
 * control to the next, and the tour moves between tabs and sub-screens like the user would.
 */
object CoachTour {

    class Step(
        val title: String,
        val body: String,
        /** Opens the step's screen; only the first step of each section has one. */
        val navigate: (() -> Unit)? = null,
        val target: () -> View? = { null },
    )

    private var active: java.lang.ref.WeakReference<Overlay>? = null

    /** A tour is on screen (the screen isn't redrawn under it). */
    fun isRunning() = active?.get() != null

    /** Ends the tour on screen, as «تخطي» does. */
    fun end() {
        active?.get()?.finish()
    }

    /**
     * [onDone] is called after the last step or after Skip/Back. [single]: one place pointed at, as
     * an answer of the assistant does, not the tour: no step count, no «skip», no «don't show again».
     */
    fun start(activity: Activity, steps: List<Step>, single: Boolean = false, onDone: () -> Unit) {
        if (active?.get() != null || steps.isEmpty()) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val overlay = Overlay(activity, steps, single, onDone)
        active = java.lang.ref.WeakReference(overlay)
        content.addView(
            overlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    private class Overlay(
        private val activity: Activity,
        private val steps: List<Step>,
        private val single: Boolean,
        private val onDone: () -> Unit,
    ) : FrameLayout(activity) {

        private val density = resources.displayMetrics.density
        private val handler = Handler(Looper.getMainLooper())
        private val dim = Paint(Paint.ANTI_ALIAS_FLAG)
        private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpf(2.5f)
        }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpf(3f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val arrowPath = Path()
        private val bubble = MaterialCardView(activity)
        private val stepLabel = TextView(activity)
        private val title = TextView(activity)
        private val body = TextView(activity)
        /** The text scrolls only when the note would be taller than the screen (large text, a small screen). */
        private val bodyScroll = android.widget.ScrollView(activity)
        private val previous = TextView(activity)
        private val skip = TextView(activity)
        private val notAgain = com.google.android.material.checkbox.MaterialCheckBox(activity)
        private val next = MaterialButton(activity)
        /** The lit area as drawn now; it glides to [holeTarget] when the step changes. */
        private var hole = RectF()
        private var holeTarget = RectF()
        private var holeAnimator: android.animation.ValueAnimator? = null
        private var pulse = 0f
        private var index = 0
        private var generation = 0
        private var pulseAnimator: android.animation.ValueAnimator? = null
        private val back = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        }

        init {
            layoutDirection = L.direction
            isClickable = true
            isFocusable = true
            elevation = dpf(30f)
            // A FrameLayout skips onDraw unless told otherwise: without this the dimming,
            // spotlight and arrow are never drawn, only the note.
            setWillNotDraw(false)
            contentDescription = if (single) steps[0].title else t("جولة تفاعلية في التطبيق")
            setOnClickListener { }
            buildBubble()
            (activity as? ComponentActivity)?.let { owner ->
                owner.onBackPressedDispatcher.addCallback(owner, back)
            }
            startPulse()
            addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = bindStep()
                override fun onViewDetachedFromWindow(v: View) {
                    pulseAnimator?.cancel()
                    holeAnimator?.cancel()
                    (activity as? ComponentActivity)?.onBackPressedDispatcher?.let { back.remove() }
                    if (active?.get() === this@Overlay) {
                        active = null
                        // Gone with a recreated activity (rotation, the Qibla step's portrait lock):
                        // count it as seen, so it doesn't start over on the next launch.
                        if (activity.isChangingConfigurations && !single) GuideFragment.seen(activity)
                    }
                }
            })
        }

        private fun buildBubble() {
            bubble.cutCorners(dpf(12f))
            bubble.cardElevation = dpf(14f)
            bubble.strokeWidth = dp(1)
            bubble.strokeColor = color(R.color.outline)
            bubble.setCardBackgroundColor(color(R.color.surface))
            bubble.layoutDirection = L.direction
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = L.direction
                setPadding(dp(18f), dp(15f), dp(18f), dp(12f))
            }
            stepLabel.apply {
                setTextAppearance(R.style.Text_LabelMedium)
                setTextColor(color(R.color.primary))
            }
            title.apply {
                setTextAppearance(R.style.Text_TitleLarge)
                setTextColor(color(R.color.on_surface))
                setPadding(0, dp(3f), 0, dp(5f))
            }
            body.apply {
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(color(R.color.on_surface_variant))
                setLineSpacing(dpf(2f), 1.15f)
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = L.direction
                setPadding(0, dp(8f), 0, 0)
            }
            skip.apply {
                text = t("تخطي")
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(color(R.color.on_surface_variant))
                gravity = Gravity.CENTER
                setPadding(dp(10f), dp(12f), dp(10f), dp(12f))
                setOnClickListener { finish() }
            }
            previous.apply {
                text = t("السابق")
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(color(R.color.primary))
                gravity = Gravity.CENTER
                setPadding(dp(10f), dp(12f), dp(10f), dp(12f))
                setOnClickListener { go(index - 1) }
            }
            next.apply {
                text = t("التالي")
                // The style's own colour is for text on the page: the button keeps the one it is read in.
                val onGold = textColors
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(onGold)
                cornerRadius = (Shapes.SMALL * resources.displayMetrics.density).toInt()
                setOnClickListener { if (index == steps.lastIndex) finish() else go(index + 1) }
            }
            row.addView(skip)
            row.addView(previous)
            row.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
            // At least 112 wide, wider when large text needs it (never cuts «التالي»).
            next.minWidth = dp(112f)
            next.minHeight = dp(48f)
            row.addView(next, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            notAgain.apply {
                text = t("لا تظهر الجولة بعد التحديثات القادمة")
                setTextAppearance(R.style.Text_BodyMedium)
                setTextColor(color(R.color.on_surface_variant))
                isChecked = !GuideFragment.showOnUpdates(activity)
                setOnCheckedChangeListener { _, v -> GuideFragment.setShowOnUpdates(activity, !v) }
            }
            if (single) {
                stepLabel.visibility = View.GONE
                skip.visibility = View.GONE
            }
            box.addView(stepLabel)
            box.addView(title)
            bodyScroll.addView(body)
            box.addView(bodyScroll)
            box.addView(notAgain)
            box.addView(row)
            bubble.addView(box)
            addView(bubble, FrameLayout.LayoutParams(dp(328f), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = dp(16f)
                rightMargin = dp(16f)
            })
        }

        /** [backwards]: reached with «السابق» from a step that had opened another screen. */
        private fun bindStep(backwards: Boolean = false) {
            if (index !in steps.indices) return
            val step = steps[index]
            stepLabel.text = t("الخطوة {0} من {1}", index + 1, steps.size)
            title.text = step.title
            body.text = step.body
            previous.visibility = if (index > 0) View.VISIBLE else View.GONE
            // Only on the first card, where one decides whether to go through it at all.
            notAgain.visibility = if (index == 0 && !single) View.VISIBLE else View.GONE
            next.text = if (index == steps.lastIndex) t("تم") else t("التالي")
            val navigate = step.navigate
                // Back from the first step of a section: reopen the screen of the previous one.
                ?: if (backwards) steps.subList(0, index + 1).lastOrNull { it.navigate != null }?.navigate else null
            navigate?.invoke()
            val token = ++generation
            findTarget(step, token, tries = 0)
        }

        /** Screens opened by the step may still be loading: look again a few times before giving up. */
        private fun findTarget(step: Step, token: Int, tries: Int) {
            handler.postDelayed({
                if (token != generation) return@postDelayed
                val target = step.target()?.takeIf { it.isShown && it.width > 0 && it.height > 0 }
                if (target == null && tries < 6) findTarget(step, token, tries + 1)
                else placeBubble(target)
            }, if (tries == 0) 320L else 200L)
        }

        private fun placeBubble(target: View?) {
            val width = max(dp(260f), min(width - dp(32f), dp(380f)))
            val bubbleParams = bubble.layoutParams as FrameLayout.LayoutParams
            bubbleParams.width = width
            bubble.layoutParams = bubbleParams
            // Clear of the status bar and of the phone's buttons.
            val bars = androidx.core.view.ViewCompat.getRootWindowInsets(this)?.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout(),
            )
            val safeTop = max(dp(28f), bars?.top ?: 0)
            val safeBottom = height - max(dp(20f), bars?.bottom ?: 0)
            fun measured(): Int {
                bubble.measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                )
                return bubble.measuredHeight
            }
            fun textHeight(h: Int) { bodyScroll.layoutParams = bodyScroll.layoutParams.apply { height = h } }
            textHeight(ViewGroup.LayoutParams.WRAP_CONTENT)
            bodyScroll.scrollTo(0, 0)
            var bubbleHeight = measured()
            val over = bubbleHeight - (safeBottom - safeTop)
            if (over > 0) {
                textHeight((bodyScroll.measuredHeight - over).coerceAtLeast(dp(72f)))
                bubbleHeight = measured()
            }
            val targetRect = target?.let {
                // With room above it for the header that stays on top of a scrolled page.
                runCatching { it.requestRectangleOnScreen(Rect(0, -dp(96f), it.width, it.height), true) }
                RectF(rectOf(it)).apply {
                    inset(-dpf(8f), -dpf(8f))
                    // A tall target is lit only where it shows on screen.
                    top = max(top, safeTop.toFloat() - dpf(8f))
                    bottom = min(bottom, safeBottom.toFloat())
                }.takeIf { it.height() > 0 }
            }
            moveHole(targetRect ?: RectF())

            // The note goes on the side with room for it and the arrow, the side away from the
            // target's centre first. A target too tall for either: the note covers its far end.
            val gap = dp(52f)
            val top = if (targetRect == null) {
                (height - bubbleHeight) / 2
            } else {
                val below = targetRect.bottom.toInt() + gap
                val above = targetRect.top.toInt() - gap - bubbleHeight
                val fitsBelow = below + bubbleHeight <= safeBottom
                val fitsAbove = above >= safeTop
                val preferBelow = targetRect.centerY() < height * 0.52f
                when {
                    preferBelow && fitsBelow -> below
                    !preferBelow && fitsAbove -> above
                    fitsBelow -> below
                    fitsAbove -> above
                    preferBelow -> safeBottom - bubbleHeight
                    else -> safeTop
                }
            }
            bubbleParams.topMargin = top.coerceIn(safeTop, max(safeTop, safeBottom - bubbleHeight))
            bubble.layoutParams = bubbleParams
            bubble.requestLayout()
            invalidate()
        }

        /** Glides the spotlight to [to] (or shows it at once the first time). */
        private fun moveHole(to: RectF) {
            holeAnimator?.cancel()
            val from = RectF(hole)
            holeTarget = RectF(to)
            if (from.isEmpty || to.isEmpty) {
                hole = RectF(to)
                invalidate()
                return
            }
            holeAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 280
                interpolator = android.view.animation.DecelerateInterpolator()
                addUpdateListener {
                    val f = it.animatedValue as Float
                    hole = RectF(
                        from.left + (to.left - from.left) * f,
                        from.top + (to.top - from.top) * f,
                        from.right + (to.right - from.right) * f,
                        from.bottom + (to.bottom - from.bottom) * f,
                    )
                    invalidate()
                }
                start()
            }
        }

        private fun rectOf(v: View): Rect {
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            val self = IntArray(2)
            getLocationOnScreen(self)
            return Rect(
                loc[0] - self[0],
                loc[1] - self[1],
                loc[0] - self[0] + v.width,
                loc[1] - self[1] + v.height,
            )
        }

        private fun go(nextIndex: Int) {
            if (nextIndex !in steps.indices) return
            val leftScreen = nextIndex < index && steps[index].navigate != null
            index = nextIndex
            bubble.animate().alpha(0.35f).setDuration(90).withEndAction {
                bindStep(backwards = leftScreen)
                bubble.animate().alpha(1f).setDuration(140).start()
            }.start()
        }

        fun finish() {
            if (!isAttachedToWindow) return
            generation += 1
            handler.removeCallbacksAndMessages(null)
            pulseAnimator?.cancel()
            holeAnimator?.cancel()
            (activity as? ComponentActivity)?.onBackPressedDispatcher?.let { back.remove() }
            (parent as? ViewGroup)?.removeView(this)
            active = null
            onDone()
        }

        private fun startPulse() {
            // Animations turned off on the phone: a still ring and arrow, no endless motion.
            if (android.os.Build.VERSION.SDK_INT >= 26 && !android.animation.ValueAnimator.areAnimatorsEnabled()) return
            pulseAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1300
                repeatCount = android.animation.ValueAnimator.INFINITE
                addUpdateListener {
                    pulse = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (width == 0 || height == 0) return
            val radius = dpf(18f)
            canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            dim.color = 0xDE0B0E12.toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
            if (!hole.isEmpty) canvas.drawRoundRect(hole, radius, radius, clear)
            canvas.restore()
            if (hole.isEmpty) return
            val primary = color(R.color.primary)
            // A faint gold wash over the lit control, so it reads as "this one".
            glow.color = primary
            glow.alpha = (26 + 18 * (1f - pulse)).toInt()
            canvas.drawRoundRect(hole, radius, radius, glow)
            ring.color = primary
            ring.alpha = (170 * (1f - pulse)).toInt().coerceIn(0, 255)
            val grow = dpf(10f) * pulse
            val r = RectF(hole)
            r.inset(-grow, -grow)
            canvas.drawRoundRect(r, radius + grow, radius + grow, ring)
            ring.alpha = 235
            canvas.drawRoundRect(hole, radius, radius, ring)
            drawArrow(canvas, primary)
        }

        /** A curved arrow from the note to the lit control, nudging towards it. */
        private fun drawArrow(canvas: Canvas, color: Int) {
            if (holeAnimator?.isRunning == true || bubble.height == 0) return
            val note = RectF(bubble.left.toFloat(), bubble.top.toFloat(), bubble.right.toFloat(), bubble.bottom.toFloat())
            val lit = holeTarget
            if (lit.isEmpty || RectF.intersects(note, lit)) return
            val below = note.top >= lit.bottom
            if (!below && note.bottom > lit.top) return
            val margin = dpf(36f)
            val fromX = lit.centerX().coerceIn(note.left + margin, note.right - margin)
            val toX = lit.centerX().coerceIn(lit.left + dpf(20f), max(lit.left + dpf(20f), lit.right - dpf(20f)))
            val from = PointF(fromX, if (below) note.top - dpf(6f) else note.bottom + dpf(6f))
            val to = PointF(toX, if (below) lit.bottom + dpf(8f) else lit.top - dpf(8f))
            val len = hypot(to.x - from.x, to.y - from.y)
            if (len < dpf(16f)) return
            // Nudge along the arrow, in and back with the pulse.
            val nudge = dpf(5f) * (1f - cos(pulse * 2f * Math.PI.toFloat())) / 2f
            val ux = (to.x - from.x) / len
            val uy = (to.y - from.y) / len
            from.offset(ux * nudge, uy * nudge)
            to.offset(ux * nudge, uy * nudge)
            // Bend sideways a little (more when the ends are lined up) so it reads as hand-drawn.
            val bend = if (abs(to.x - from.x) < dpf(24f)) dpf(18f) else min(dpf(22f), len * 0.2f)
            val cx = (from.x + to.x) / 2f - uy * bend
            val cy = (from.y + to.y) / 2f + ux * bend
            arrow.color = color
            arrowPath.reset()
            arrowPath.moveTo(from.x, from.y)
            arrowPath.quadTo(cx, cy, to.x, to.y)
            canvas.drawPath(arrowPath, arrow)
            val angle = atan2(to.y - cy, to.x - cx)
            val head = dpf(11f)
            val spread = 0.5f
            arrowPath.reset()
            arrowPath.moveTo(to.x - head * cos(angle - spread), to.y - head * sin(angle - spread))
            arrowPath.lineTo(to.x, to.y)
            arrowPath.lineTo(to.x - head * cos(angle + spread), to.y - head * sin(angle + spread))
            canvas.drawPath(arrowPath, arrow)
            glow.alpha = 255
            canvas.drawCircle(from.x, from.y, dpf(3.5f), glow)
        }

        private fun color(id: Int) = ContextCompat.getColor(activity, id)
        private fun dp(v: Int) = (v * density).toInt()
        private fun dp(v: Float) = (v * density).toInt()
        private fun dpf(v: Float) = v * density
    }
}


