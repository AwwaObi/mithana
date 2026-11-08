package com.adhan.widget

import android.view.View
import android.widget.AdapterView

/** List listener that only cares about the selected position. */
class OnSelect(private val block: (Int) -> Unit) : AdapterView.OnItemSelectedListener {
    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = block(position)
    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
}
