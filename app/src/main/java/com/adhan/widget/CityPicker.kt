package com.adhan.widget

import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText

/** Searchable city list. The first row uses the phone's location instead. */
object CityPicker {
    /** [onChosen] runs just before the choice is applied (or the location asked for); never when cancelled. */
    fun show(activity: MainActivity, title: String = t("اختر المدينة"), onChosen: () -> Unit = {}) {
        pick(
            activity,
            title = title,
            selected = AppPrefs.location(activity).name.takeIf { AppPrefs.hasChosenLocation(activity) },
        ) { city ->
            onChosen()
            if (city == null) activity.useCurrentLocation() else activity.setCity(city)
        }
    }

    /**
     * The same picker for any city field. [selected] marks the current value; pass
     * [includeCurrent] false for a second (travel) city, where "my location" is not a valid value.
     */
    fun pick(
        activity: android.app.Activity,
        title: String,
        selected: String?,
        includeCurrent: Boolean = true,
        onPick: (City?) -> Unit,
    ) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_city_picker, null)
        view.layoutDirection = L.direction
        val search = view.findViewById<TextInputEditText>(R.id.search)
        val list = view.findViewById<ListView>(R.id.list)

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(view)
            .setNegativeButton(t("إلغاء"), null)
            .create()

        val adapter = object : BaseAdapter() {
            var items: List<City?> = if (includeCurrent) listOf(null) + Cities.forPicker() else Cities.forPicker()

            override fun getCount() = items.size
            override fun getItem(position: Int) = items[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView ?: activity.layoutInflater.inflate(R.layout.item_city, parent, false)
                val city = items[position]
                row.findViewById<TextView>(R.id.name).text = when {
                    city == null -> t("استخدم موقعي الحالي")
                    city.region.isEmpty() -> city.name
                    // The region under the name, smaller and quieter.
                    else -> android.text.SpannableStringBuilder(city.name).apply {
                        val start = length
                        append("\n").append(city.region)
                        setSpan(android.text.style.RelativeSizeSpan(0.78f), start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(
                            android.text.style.ForegroundColorSpan(activity.getColor(R.color.on_surface_variant)),
                            start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                }
                row.findViewById<ImageView>(R.id.icon).setImageResource(
                    if (city == null) R.drawable.ic_my_location else R.drawable.ic_location,
                )
                row.findViewById<View>(R.id.check).visibility =
                    if (city != null && city.name == selected) View.VISIBLE else View.INVISIBLE
                return row
            }

            fun filter(q: String) {
                val query = q.trim()
                items = if (query.isEmpty()) {
                    if (includeCurrent) listOf(null) + Cities.forPicker() else Cities.forPicker()
                } else {
                    Cities.search(query)
                }
                notifyDataSetChanged()
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val city = adapter.items[position]
            dialog.dismiss()
            onPick(city)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = adapter.filter(s?.toString().orEmpty())
        })
        dialog.show()
    }
}
