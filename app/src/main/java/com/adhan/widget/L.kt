package com.adhan.widget

import android.content.Context
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.json.JSONObject
import java.util.Locale

/**
 * The app's language and digits. The text is written in Arabic in the code; in another language,
 * [t] looks each Arabic phrase up in assets/i18n/<code>.json (falling back to en.json for a phrase
 * not translated yet), where {0}, {1}… stand for the values put into it. The language follows the
 * phone (when the app has it, else English) unless chosen in the settings; the digits (١٢٣ or 123)
 * are the user's choice in any language.
 */
object L {
    const val LANG_AUTO = 0

    /** The app's languages by their settings index (0 is «automatic»), with their own names. */
    val LANGS = listOf("ar", "en", "ur", "in", "tr", "fr", "ms")
    val NAMES = listOf("العربية", "English", "اردو", "Bahasa Indonesia", "Türkçe", "Français", "Bahasa Melayu")

    /** The language in use: one of [LANGS]. */
    @Volatile
    var lang = "ar"
        private set

    const val DIGITS_LATIN = 0
    const val DIGITS_ARABIC = 1

    /** Not Arabic: the text comes from the translations. Read once when the app starts; changing the language restarts it. */
    val english: Boolean get() = lang != "ar"

    /** Written right to left: Arabic and Urdu. */
    val rtl: Boolean get() = lang == "ar" || lang == "ur"

    @Volatile
    private var digits = DIGITS_LATIN
    private var en: Map<String, String> = emptyMap()

    private fun sp(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    /** Called from the Application before anything is shown or drawn. */
    fun init(ctx: Context) {
        lang = resolve(ctx)
        digits = sp(ctx).getInt("digits", DIGITS_LATIN)
        fun table(code: String): Map<String, String> = runCatching {
            val o = JSONObject(ctx.assets.open("i18n/$code.json").bufferedReader().readText())
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
        en = when (lang) {
            "ar" -> emptyMap()
            "en" -> table("en")
            else -> table("en") + table(lang)
        }
    }

    /** The language changed in the phone's settings since the app started: it shows after a new start. */
    fun outdated(ctx: Context) = resolve(ctx) != lang

    /** The language the app should be in now. */
    private fun resolve(ctx: Context): String {
        // The app's own choice, else the phone's language (the system's, not this process's,
        // which older Android versions don't switch for one app).
        val choice = sp(ctx).getInt("lang", LANG_AUTO)
        // Java still calls Indonesian "in" on some phones and "id" on others.
        fun code(l: String) = if (l == "id") "in" else l
        // The app's own language as the phone's settings have it (Android 13+): set there, or
        // from this app's settings, which write it there too. It wins, so the two never disagree.
        val perApp = perAppLanguage(ctx)
        // On Android 13+ «System default» there means following the phone, whatever was chosen here.
        val own = if (android.os.Build.VERSION.SDK_INT >= 33) null else LANGS.getOrNull(choice - 1)
        return perApp ?: own ?: run {
            val phone = code(android.content.res.Resources.getSystem().configuration.locales[0].language)
            if (phone in LANGS) phone else "en"
        }
    }

    /** The phrase in the app's language, with [args] put in place of {0}, {1}… and the chosen digits. */
    fun t(ar: String, vararg args: Any?): String {
        var s = if (english) en[ar] ?: ar else ar
        args.forEachIndexed { i, a -> s = s.replace("{$i}", a.toString()) }
        return digits(s)
    }

    /**
     * [s] with the chosen digits. Converted here, not through the widget code: texts are made
     * while that code is still being set up, and calling back into it then would leave it half-made.
     */
    fun digits(s: String): String {
        if (digits != DIGITS_ARABIC) return s
        // In a left-to-right language each Arabic-Indic number is isolated: two numbers with
        // only a « · » or « to » between them would otherwise read right to left, swapped.
        val isolate = !rtl
        val out = StringBuilder(s.length + 8)
        var inNumber = false
        for (c in s) {
            val digit = c in '0'..'9'
            if (isolate && digit && !inNumber) out.append('⁦')
            if (isolate && !digit && inNumber) out.append('⁩')
            inNumber = digit
            out.append(if (digit) '٠' + (c - '0') else c)
        }
        if (isolate && inNumber) out.append('⁩')
        return out.toString()
    }

    fun digitsChoice(ctx: Context) = sp(ctx).getInt("digits", DIGITS_LATIN)
    fun setDigits(ctx: Context, v: Int) {
        sp(ctx).edit().putInt("digits", v).apply()
        digits = v
    }

    /** The language chosen in the app ([LANG_AUTO] follows the phone). */
    fun languageChoice(ctx: Context): Int =
        if (android.os.Build.VERSION.SDK_INT >= 33) perAppLanguage(ctx)?.let { LANGS.indexOf(it) + 1 } ?: LANG_AUTO
        else sp(ctx).getInt("lang", LANG_AUTO)

    /** The app's language in the phone's settings (Android 13+), when one of [LANGS] is set there. */
    private fun perAppLanguage(ctx: Context): String? {
        if (android.os.Build.VERSION.SDK_INT < 33) return null
        val l = ctx.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales
            ?.takeIf { !it.isEmpty }?.get(0)?.language ?: return null
        return (if (l == "id") "in" else l).takeIf { it in LANGS }
    }

    /** Sets the app's own language; the caller restarts the app so everything is read again in it. */
    fun setLanguage(ctx: Context, choice: Int) {
        sp(ctx).edit().putInt("lang", choice).commit()
        val tag = tagOf(choice)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            // Told directly: AppCompat passes it on only while a screen is open, and a language
            // left for later is applied before there is one.
            ctx.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales =
                tag?.let { android.os.LocaleList.forLanguageTags(it) } ?: android.os.LocaleList.getEmptyLocaleList()
            return
        }
        AppCompatDelegate.setApplicationLocales(tag?.let { LocaleListCompat.forLanguageTags(it) } ?: LocaleListCompat.getEmptyLocaleList())
    }

    /** [choice] as Android writes it; null follows the phone. */
    private fun tagOf(choice: Int): String? = LANGS.getOrNull(choice - 1)?.let { if (it == "in") "id" else it }

    /**
     * Before Android 13 AppCompat keeps its own copy of the language, for the texts in the layouts,
     * and writes it only while a screen is open. A choice applied without one (left for later, then
     * the process started by an alarm) would be lost to it, so each start tells it again.
     */
    fun tellLayouts(ctx: Context) {
        val tags = layoutTags(android.os.Build.VERSION.SDK_INT, if (sp(ctx).contains("lang")) sp(ctx).getInt("lang", LANG_AUTO) else null) ?: return
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags))
    }

    /** What [tellLayouts] says for the saved [choice] (null: none was ever made): "" follows the phone, null says nothing. */
    internal fun layoutTags(sdk: Int, choice: Int?): String? = if (sdk >= 33 || choice == null) null else tagOf(choice).orEmpty()

    /** After a backup was restored: the language saved in it becomes the app's; the caller restarts the app. */
    fun applyRestoredLanguage(ctx: Context) {
        setPendingLanguage(ctx, null)
        // On Android 13+ an older backup may hold none (set only in the phone's settings): this phone's stays.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !sp(ctx).contains("lang")) return
        setLanguage(ctx, sp(ctx).getInt("lang", LANG_AUTO))
    }

    /**
     * A language chosen while a recitation or download ran and the user chose «لاحقًا»: it is
     * applied (with the restart) once nothing runs, or when the app next starts.
     */
    fun pendingLanguage(ctx: Context): Int? = sp(ctx).getInt("lang_pending", -1).takeIf { it >= 0 }

    fun setPendingLanguage(ctx: Context, choice: Int?) {
        sp(ctx).edit().apply { if (choice == null) remove("lang_pending") else putInt("lang_pending", choice) }.commit()
    }

    /** Applies a pending language (before [init] reads it); true when there was one. */
    fun applyPendingLanguage(ctx: Context): Boolean {
        val choice = pendingLanguage(ctx) ?: return false
        setPendingLanguage(ctx, null)
        setLanguage(ctx, choice)
        return true
    }

    /** Right to left in Arabic and Urdu, left to right in the others. */
    val direction: Int get() = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR

    /**
     * Lays [window] out in the app's direction, before it is shown. Its layouts take it from here,
     * never from the device ("locale" in a layout reads the process's own locale, which some
     * tablets leave in English while the app is in Arabic: Arabic words, arranged left to right).
     */
    fun direct(window: android.view.Window) {
        window.decorView.layoutDirection = direction
    }

    /** The locale dates and times are written in (with Latin digits; [digits] converts them). */
    val locale: Locale get() = Locale.forLanguageTag((if (lang == "in") "id" else lang) + "-u-nu-latn")
}

/** Short form of [L.t], used everywhere text is shown. */
fun t(ar: String, vararg args: Any?): String = L.t(ar, *args)
