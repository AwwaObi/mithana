package com.adhan.widget

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.view.ContextThemeWrapper
import androidx.fragment.app.Fragment

/** Scope the gold palette to the Quran layout and the dialogs and controls it creates. */
abstract class QuranThemedFragment : Fragment() {
    private var goldContext: Context? = null

    override fun getContext(): Context? {
        val host = super.getContext() ?: return null
        if (!host.isDarkAppearance()) return host
        return goldContext ?: ContextThemeWrapper(host, R.style.ThemeOverlay_Adhan_QuranGold)
            .also { goldContext = it }
    }

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        val ctx = requireContext()
        return if (ctx.isDarkAppearance()) inflater.cloneInContext(ctx) else inflater
    }

    override fun onDetach() {
        super.onDetach()
        goldContext = null
    }
}
