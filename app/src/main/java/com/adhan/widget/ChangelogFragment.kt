package com.adhan.widget

import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/** Every version from the first to this one, newest first, with what changed in each (assets/changelog.json). */
class ChangelogFragment : GroupedFragment() {
    override val summariesInInfo get() = false
    override val screenTitle = t("سجل التحديثات")

    data class Version(val name: String, val note: String, val items: List<String>)

    override fun refresh() {
        if (view == null) return
        val ctx = requireContext()
        clearGroups()
        val current = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        for (v in load(ctx)) {
            val title = t("الإصدار {0}", v.name) + when {
                v.name == current -> t(" · الحالي")
                v.note.isNotEmpty() -> " · ${v.note}"
                else -> ""
            }
            group(title) {
                addView(TextView(ctx).apply {
                    text = v.items.joinToString("\n") { "•  $it" }
                    setTextAppearance(R.style.Text_BodyMedium)
                    setTextColor(ctx.getColor(R.color.on_surface))
                    setLineSpacing(0f, 1.35f)
                    setPadding(dp(16), dp(12), dp(16), dp(16))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }
    }

    companion object {
        fun load(ctx: android.content.Context): List<Version> = runCatching {
            val arr = JSONObject(ctx.assets.open("changelog.json").bufferedReader().readText()).getJSONArray("versions")
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                // English when there is an English version of the entry.
                val items = when {
                    !L.english -> o.getJSONArray("items")
                    o.has("items_" + L.lang) -> o.getJSONArray("items_" + L.lang)
                    o.has("items_en") -> o.getJSONArray("items_en")
                    else -> o.getJSONArray("items")
                }
                Version(o.getString("version"), o.optString("note"), (0 until items.length()).map { items.getString(it) })
            }
        }.getOrDefault(emptyList())
    }
}
