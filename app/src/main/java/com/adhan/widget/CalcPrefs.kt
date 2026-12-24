package com.adhan.widget

import android.content.Context

/** The method's name in the app's language (the calculation itself lives in the shared `core` module). */
val CalcMethod.label: String get() = t(arName)

/** The method chosen in the settings, or found from the place ("auto"); Asr goes with it. */
object CalcPrefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("global", Context.MODE_PRIVATE)

    /** null = automatic. */
    fun chosen(ctx: Context): CalcMethod? =
        sp(ctx).getString("method", null)?.let { n -> CalcMethod.entries.firstOrNull { it.name == n } }

    fun setChosen(ctx: Context, m: CalcMethod?) {
        sp(ctx).edit().apply { if (m == null) remove("method") else putString("method", m.name) }.apply()
        WearLink.timesChanged(ctx)
    }

    fun method(ctx: Context, loc: LocationInfo): CalcMethod = chosen(ctx) ?: CalcMethod.forZone(loc.zoneId.id)

    fun hanafi(ctx: Context, loc: LocationInfo): Boolean = hanafi(chosen(ctx), loc.zoneId.id)

    /** See [CalcMethod.hanafi]. */
    fun hanafi(chosen: CalcMethod?, zone: String): Boolean = CalcMethod.hanafi(chosen, zone)
}
