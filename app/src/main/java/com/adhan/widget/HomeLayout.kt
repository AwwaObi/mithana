package com.adhan.widget

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * «ترتيب الصفحة الرئيسية»: the blocks under the day card, in the user's order, each shown or
 * hidden. The day card stays first and the calculation note last.
 */
object HomeLayout {
    const val TODAY = "today"
    const val SHORTCUTS = "shortcuts"
    const val HADITH = "hadith"
    const val SUNNAH = "sunnah"
    val BLOCKS = listOf(TODAY, SHORTCUTS, HADITH, SUNNAH)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    fun label(key: String) = when (key) {
        TODAY -> t("أوقات اليوم")
        SHORTCUTS -> t("الاختصارات")
        HADITH -> t("حديث اليوم")
        else -> t("السنن الرواتب")
    }

    /** The user's order; blocks missing from it (a newer version) go after it in their place. */
    fun order(ctx: Context): List<String> {
        val saved = sp(ctx).getString("home_order", null)?.split(',').orEmpty().filter { it in BLOCKS }.distinct()
        return saved + BLOCKS.filter { it !in saved }
    }

    /** The rawatib card keeps its own setting (it was a switch of its own before). */
    fun shown(ctx: Context, key: String) =
        if (key == SUNNAH) Sunnah.shown(ctx) else sp(ctx).getBoolean("home_show_$key", true)

    private fun save(ctx: Context, order: List<String>, shown: Map<String, Boolean>) {
        val e = sp(ctx).edit().putString("home_order", order.joinToString(","))
        for ((k, v) in shown) if (k != SUNNAH) e.putBoolean("home_show_$k", v)
        e.apply()
        shown[SUNNAH]?.let { Sunnah.setShown(ctx, it) }
    }

    private fun reset(ctx: Context) {
        val e = sp(ctx).edit().remove("home_order")
        for (k in BLOCKS) e.remove("home_show_$k")
        e.apply()
        Sunnah.setShown(ctx, true)
    }

    /** The dialog: drag a block by its handle, a switch shows or hides it. */
    fun edit(ctx: Context, onDone: () -> Unit = {}) {
        val d = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val order = order(ctx).toMutableList()
        val shown = BLOCKS.associateWith { shown(ctx, it) }.toMutableMap()
        lateinit var touch: ItemTouchHelper
        val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = order.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = L.direction
                    minimumHeight = dp(56)
                    setPaddingRelative(dp(20), 0, dp(8), 0)
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                }
                row.addView(TextView(ctx).apply {
                    setTextAppearance(R.style.Text_BodyLarge)
                    setTextColor(ctx.getColor(R.color.on_surface))
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(MaterialSwitch(ctx))
                row.addView(ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_drag_handle)
                    imageTintList = android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.on_surface_variant))
                    contentDescription = t("اسحب لتغيير الترتيب")
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                }, LinearLayout.LayoutParams(dp(48), dp(48)))
                return object : RecyclerView.ViewHolder(row) {}
            }
            @SuppressLint("ClickableViewAccessibility")
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val row = holder.itemView as LinearLayout
                val key = order[position]
                (row.getChildAt(0) as TextView).text = label(key)
                (row.getChildAt(1) as MaterialSwitch).apply {
                    setOnCheckedChangeListener(null)
                    isChecked = shown[key] != false
                    contentDescription = label(key)
                    setOnCheckedChangeListener { _, v -> shown[key] = v }
                }
                row.getChildAt(2).setOnTouchListener { _, e ->
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) touch.startDrag(holder)
                    false
                }
            }
        }
        touch = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
                val a = from.bindingAdapterPosition
                val b = to.bindingAdapterPosition
                if (a < 0 || b < 0) return false
                order.add(b, order.removeAt(a))
                adapter.notifyItemMoved(a, b)
                return true
            }
            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) = Unit
            override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, state: Int) {
                super.onSelectedChanged(vh, state)
                if (state == ItemTouchHelper.ACTION_STATE_DRAG) {
                    vh?.itemView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    vh?.itemView?.setBackgroundColor(ctx.getColor(R.color.primary_container))
                }
            }
            override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
                super.clearView(rv, vh)
                vh.itemView.background = null
            }
        })
        val rv = RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            this.adapter = adapter
            layoutDirection = L.direction
            setPadding(0, dp(4), 0, dp(4))
        }
        touch.attachToRecyclerView(rv)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("ترتيب الصفحة الرئيسية"))
            .setMessage(t("تحت بطاقة اليوم: اسحب البطاقة من العلامة ليتغير مكانها، والمفتاح يظهرها أو يخفيها"))
            .setView(rv)
            .setPositiveButton(t("حفظ")) { _, _ -> save(ctx, order, shown); onDone() }
            .setNeutralButton(t("الترتيب الأصلي")) { _, _ -> reset(ctx); onDone() }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }
}
