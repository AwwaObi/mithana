package com.adhan.widget

/** Curated comparisons for the mushaf. */
internal object QuranSimilarData {
    enum class Section(val label: String) {
        EARLIER_LETTER("حرف أسبق في الموضع الأول"),
        LATER_LETTER("حرف متأخر في الموضع الأول"),
        LONGER_FIRST("زيادة في الموضع الأول"),
        SHORTER_FIRST("نقص في الموضع الأول"),
        DIFFERENT_ENDINGS("بداية متشابهة ونهاية مختلفة"),
    }

    data class Passage(val surah: Int, val first: Int, val last: Int = first) {
        val indices: IntRange
            get() {
                val offset = QuranData.suras[surah - 1].start - 1
                return offset + first..offset + last
            }
        val text get() = indices.joinToString(" ", transform = QuranData::display)

        companion object {
            fun ofAyah(ayah: Int): Passage {
                val surah = QuranData.suraOf(ayah)
                return Passage(surah + 1, ayah - QuranData.suras[surah].start + 1)
            }
        }
    }

    data class Example(
        val section: Section,
        val title: String?,
        val hint: String?,
        val passages: List<Passage>,
        val sourcePage: Int = 0,
    )

    const val SOURCE_URL = "https://quranpedia.net/book/215/1/11"

    private fun note(section: Section, title: String, hint: String, references: List<Pair<Int, Int>>) =
        Example(section, title, hint, references.map { (surah, ayah) -> Passage(surah, ayah) })

    private val studyNotes = listOf(
        note(Section.EARLIER_LETTER, "صم بكم عمي", "الراء في «يرجعون» تسبق العين في «يعقلون».", listOf(2 to 18, 2 to 171)),
        note(Section.EARLIER_LETTER, "استثناء إبليس", "لاحظ اللفظ الذي يلي «إلا إبليس» في كل سورة.", listOf(2 to 34, 7 to 11, 15 to 31, 38 to 74)),
        note(Section.EARLIER_LETTER, "الشفاعة والعدل", "في الموضع الأول تأتي الشفاعة قبل العدل، وفي الثاني يأتي العدل قبل الشفاعة.", listOf(2 to 48, 2 to 123)),
        note(Section.EARLIER_LETTER, "النجاة من آل فرعون", "اربط كل سورة بصيغة النجاة فيها، ثم راجع الفعل المتعلق بالأبناء.", listOf(2 to 49, 7 to 141, 14 to 6)),

        note(Section.LATER_LETTER, "موضع كلمة رغدًا", "في الآية 35 قبل «حيث»، وفي الآية 58 بعدها.", listOf(2 to 35, 2 to 58)),
        note(Section.LATER_LETTER, "اثنتا عشرة عينًا", "بعد «فانـ» تأتي الفاء في البقرة والباء في الأعراف.", listOf(2 to 60, 7 to 160)),
        note(Section.LATER_LETTER, "ترتيب النصارى والصابئين", "في البقرة تسبق النصارى الصابئين، وفي المائدة والحج ينعكس الترتيب.", listOf(2 to 62, 5 to 69, 22 to 17)),
        note(Section.LATER_LETTER, "تمنّي الموت", "ابدأ موضع البقرة بـ«ولن»، وموضع الجمعة بـ«ولا».", listOf(2 to 95, 62 to 7)),

        note(Section.LONGER_FIRST, "التحدّي بسورة", "احفظ «من مثله» مع البقرة و«مثله» مع يونس.", listOf(2 to 23, 10 to 38)),
        note(Section.LONGER_FIRST, "جريان الأنهار", "انتبه إلى «من» والضمير بعدها. في موضع التوبة يأتي «تحتها» مباشرة.", listOf(2 to 25, 7 to 43, 9 to 100, 10 to 9, 18 to 31)),
        note(Section.LONGER_FIRST, "قتل الأنبياء", "راجع تعريف «الحق» في البقرة، ولفظ «النبيين» و«الأنبياء» في موضعي آل عمران.", listOf(2 to 61, 3 to 21, 3 to 112)),
        note(Section.LONGER_FIRST, "الحق من ربك", "اربط «تكوننّ» بالبقرة و«تكن» بآل عمران.", listOf(2 to 147, 3 to 60)),

        note(Section.SHORTER_FIRST, "الأمر بالهبوط", "تميّز موضع طه بالمثنى «اهبطا» وبعبارة «منها جميعًا».", listOf(2 to 36, 7 to 24, 20 to 123)),
        note(Section.SHORTER_FIRST, "تبديل القول", "انتبه إلى «منهم» في الأعراف، ثم قارن فعل نزول العقوبة وخاتمة الآية.", listOf(2 to 59, 7 to 162)),
        note(Section.SHORTER_FIRST, "أيام معدودة", "البقرة تختم بالمفرد «معدودة»، وآل عمران بالجمع «معدودات».", listOf(2 to 80, 3 to 24)),
        note(Section.SHORTER_FIRST, "دعاء إبراهيم للبلد", "لاحظ التنكير في «بلدًا» بالبقرة والتعريف في «البلد» بإبراهيم.", listOf(2 to 126, 14 to 35)),

        note(Section.DIFFERENT_ENDINGS, "لقاء المؤمنين", "العبارة الأولى مشتركة. تذكّر لمن وقع الخلو في كل موضع.", listOf(2 to 14, 2 to 76)),
        note(Section.DIFFERENT_ENDINGS, "شراء الضلالة", "في الآية 16 يأتي ذكر التجارة، وفي الآية 175 يأتي العذاب والمغفرة.", listOf(2 to 16, 2 to 175)),
        note(Section.DIFFERENT_ENDINGS, "معرفة أهل الكتاب", "بعد «أبناءهم»، راجع كتمان الحق في البقرة وخسارة النفس في الأنعام.", listOf(2 to 146, 6 to 20)),
        note(Section.DIFFERENT_ENDINGS, "أم حسبتم أن تدخلوا الجنة", "اربط البقرة بأحوال من خلوا، وآل عمران بالجهاد والصبر.", listOf(2 to 214, 3 to 142)),
    )

    val examples: List<Example> by lazy {
        val notes = studyNotes.associateBy { it.section to it.passages.toSet() }
        QURAN_SIMILAR_REFERENCE.lineSequence().filter { it.isNotBlank() }.map { row ->
            val (sectionNumber, page, rawPassages) = row.split('|')
            val section = Section.entries[sectionNumber.toInt() - 1]
            val passages = rawPassages.split(',').map { location ->
                val (surah, rawRange) = location.split(':')
                val range = rawRange.split('-')
                Passage(surah.toInt(), range.first().toInt(), range.last().toInt())
            }
            val note = notes[section to passages.toSet()]
            Example(section, note?.title, note?.hint, passages, page.toInt())
        }.toList()
    }

    private val byAyah by lazy {
        buildMap<Int, MutableList<Example>> {
            for (example in examples) {
                for (ayah in example.passages.flatMap { it.indices }.distinct()) {
                    getOrPut(ayah) { mutableListOf() }.add(example)
                }
            }
        }
    }

    fun exampleFor(ayah: Int) = byAyah[ayah]?.firstOrNull()

    fun relatedPassages(ayah: Int): List<Passage> = byAyah[ayah].orEmpty()
        .flatMap { example -> example.passages.filter { ayah !in it.indices } }
        .distinct()

    fun find(ayah: Int): List<Int> = relatedPassages(ayah).flatMap { it.indices }.distinct()

    fun differences(first: Int, second: Int) =
        differences(QuranData.display(first), QuranData.display(second))

    fun differences(first: String, second: String) =
        QuranSimilarity(listOf(first, second)).differences(0, 1)
}
