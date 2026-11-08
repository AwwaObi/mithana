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
        // By night the gold palette; by day the plain paper, whatever colour style the app uses.
        val overlay = if (host.isDarkAppearance()) R.style.ThemeOverlay_Adhan_QuranGold else R.style.ThemeOverlay_Adhan_QuranPaper
        return goldContext ?: ContextThemeWrapper(host, overlay)
            .also { goldContext = it }
    }

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        val ctx = requireContext()
        return inflater.cloneInContext(ctx)
    }

    override fun onDetach() {
        super.onDetach()
        goldContext = null
    }
}
