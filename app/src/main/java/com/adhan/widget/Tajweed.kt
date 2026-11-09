package com.adhan.widget

import android.content.Context
import android.text.Spannable
import android.text.style.ForegroundColorSpan

/**
 * Tajweed colours for the mushaf (riwayat Hafs), in the colours of the common colour-coded
 * masahif. The places come from the quran-tajweed data by Collin Fair (CC BY 4.0,
 * github.com/cpfair/quran-tajweed), lined up letter by letter with this app's Tanzil text:
 * assets/quran/tajweed.txt holds one line per ayah, each place as «rule start.end» in that ayah.
 */
object Tajweed {
    /** [short]: the few words under the mushaf in full screen; [name]/[explain]: the colour guide. */
    class Rule(val code: Char, val color: Int, val label: String, val short: String, val name: String, val explain: String)

    /** Their order is the legend's. */
    val rules: List<Rule> get() = listOf(
        Rule('L', 0xFF9C1C6E.toInt(), t("مدّ ٦ حركات لزوماً"), t("مدّ لازم ٦"), t("المدّ اللازم"),
            t("حرف مدّ بعده سكون أصلي ثابت في الوصل والوقف، مثل «ٱلضَّآلِّينَ» و«الٓمٓ». يُمدّ ست حركات دائماً.")),
        Rule('W', 0xFFE0177A.toInt(), t("مدّ واجب ٤ أو ٥ حركات"), t("مدّ واجب ٤–٥"), t("المدّ الواجب المتصل"),
            t("حرف مدّ بعده همزة في الكلمة نفسها، مثل «جَآءَ» و«ٱلسَّمَآءِ». يُمدّ أربع أو خمس حركات وجوباً.")),
        Rule('J', 0xFFEB7F1C.toInt(), t("مدّ ٢ أو ٤ أو ٦ جوازاً"), t("مدّ جائز ٢–٦"), t("المدّ الجائز"),
            t("يجوز فيه القصر والتوسط والطول: كالمدّ المنفصل (حرف مدّ آخر الكلمة وهمزة أول التي بعدها) مثل «بِمَآ أُنزِلَ»، والمدّ العارض للسكون عند الوقف.")),
        Rule('N', 0xFFD9A100.toInt(), t("مدّ حركتان"), t("مدّ حركتان"), t("المدّ الطبيعي"),
            t("يُمدّ حركتين فقط، كالألف الصغيرة في «ٱلرَّحْمَٰنِ» والواو الصغيرة بعد هاء الضمير في «لَهُۥ».")),
        Rule('G', 0xFF15A04A.toInt(), t("إخفاء، ومواقع الغنّة (حركتان)"), t("إخفاء وغنّة"), t("الإخفاء والغنّة"),
            t("صوت يخرج من الأنف بمقدار حركتين: في إخفاء النون الساكنة والتنوين والميم الساكنة، وفي النون والميم المشدّدتين، مثل «مِن قَبْلِ» و«إِنَّ» و«ثُمَّ».")),
        Rule('S', 0xFF9A9A9A.toInt(), t("إدغام، وما لا يُلفظ"), t("إدغام ولا يُلفظ"), t("الإدغام وما لا يُلفظ"),
            t("حروف تُكتب ولا تُنطق، كهمزة الوصل في الوصل واللام الشمسية، وحروف تُدغم فيما بعدها، مثل «ٱلشَّمْسِ» و«مِن رَّبِّهِمْ».")),
        Rule('Q', 0xFF1E9AD6.toInt(), t("قلقلة"), t("قلقلة"), t("القلقلة"),
            t("اهتزاز الصوت عند نطق أحد حروف «قطب جد» ساكناً، مثل «يَقْطَعُونَ»، وتكون أوضح عند الوقف مثل «أَحَدٌ».")),
    )

    @Volatile private var lines: Array<String>? = null

    fun load(ctx: Context) {
        if (lines != null) return
        lines = ctx.assets.open("quran/tajweed.txt").bufferedReader().readLines().toTypedArray()
    }

    /**
     * Colours ayah [ayah] (0-based, in the whole text) inside [sb], where its displayed text
     * starts at [at]; [cut] letters were left off its start (the basmala shown in the header).
     */
    fun apply(sb: Spannable, ayah: Int, at: Int, cut: Int, length: Int) {
        val line = lines?.getOrNull(ayah) ?: return
        if (line.isEmpty()) return
        val colors = rules.associate { it.code to it.color }
        for (item in line.split(',')) {
            val color = colors[item[0]] ?: continue
            val dot = item.indexOf('.')
            val s = item.substring(1, dot).toInt() - cut
            val e = item.substring(dot + 1).toInt() - cut
            if (s < 0 || e > length || s >= e) continue
            sb.setSpan(ForegroundColorSpan(color), at + s, at + e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
