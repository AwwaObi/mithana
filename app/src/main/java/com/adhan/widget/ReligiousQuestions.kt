package com.adhan.widget

/**
 * Tells a question of religion (a ruling, whether an act of worship is valid, how it is done, a
 * hadith's standing…) from one about the app. The assistant gives such a question no answer, no
 * list to choose from and no command, and doesn't hand it to an outside assistant either: it
 * sends the user to the scholars. When in doubt it refuses: a question about the app can be asked again.
 */
object ReligiousQuestions {
    private fun set(s: String) = CommandSearch.normalize(s).split(' ').filter { it.isNotEmpty() }.toSet()

    /** Words that make it one, whatever else is said. */
    private val WORDS = set(
        "حكم احكام حكمه يجوز تجوز جايز جائز جواز حلال حرام يحرم تحرم محرمه فتوي فتوه فتاوي افتي افتني يفتي مفتي شيخنا بدعه بدع ثواب اجر حسنات سييات سيئات فضل فضايل فضائل " +
            "ركعه ركعات ركعتين ركعتان ركوع سجود سجده تشهد مكروه يكره مستحب واجب يجب وجوب فرض فريضه فرايض شروط اركان يبطل تبطل باطل باطله مبطلات ينقض نواقض يفسد تفسد مفطر مفطرات يفطر تفطر افطرت " +
            "كفاره فديه نيه وضو وضوء وضوئي توضيت تيمم طهاره نجاسه نجس جنابه جنب غسل اغتسل حيض حايض حائض نفاس دورتي استحاضه مذي " +
            "زكاه زكاتي صدقه نذر نذرت حلفت يمين اغاني اغنيه سجاده السجاده طلاق طلقت زواج اتزوج تزوج تزوجت خطبه مناكير التحيات متوفي حامل مرضع نكاح خلع عده ميراث ورث ربا ربوي قرض تامين عقيقه اضحيه عمره اعتمر احرام طواف سعي " +
            "اثم ياثم ذنب ذنوب معصيه توبه اتوب يغفر جنه جهنم عذاب عقوبه عقاب قبر قيامه شرك كفر كافر مرتد ملحد عقيده توحيد صوفيه شيعه سلفي " +
            "سحر حسد رقيه جن مس حلم منام رويا وسواس اوسوس شكيت سهو السهو سهوت خشوع استخاره تراويح تهجد قنوت جنازه عورتي عوره اكل اكلت اكلي اشرب شربت شربي حجاب نقاب لحيه اسبال موسيقي تدخين " +
            "اسلام ربي نبي رسول المذاهب زوجه زوجتي زوجي حسناتي اتصدق ابر الميت ميت اخشع خاشع ربنا مولد مستجاب مستجابه يستجاب يغني تغني راكع ماموم عاصي عبادتي ايماني ايمان ملايكه شيطان ابليس انبيا صحابه اخره عوره صلاتك وتري راجح ارجح اجماع فقه فقهي شرعا شرعي شرعيه الشرع سلف علماء " +
            "ruling rulings halal haram permissible permitted impermissible fatwa fatwas sin sins sinful reward rewards virtue virtues obligatory fard wajib makruh mustahabb bidah bidaa sharia shariah " +
            "islam religion religious muslims punishment mawlid sunnah bidah allah god angels jinn afterlife scholar scholars mufti rakats rakat rakah rakaat rakahs raka wudu wudhu ablution ghusl tayammum impure janabah menstruation period zakat zakah sadaqah expiation kaffarah fidyah vow divorce marriage nikah inheritance riba interest usury " +
            "invalid invalidate invalidates nullify nullifies nullified repent repentance forgive forgiven hell paradise shirk kufr aqeedah hijab istikhara istikharah taraweeh witr tahajjud janazah hajj umrah " +
            "جائزہ فتوی گناہ caiz gunah günah fetva fetvası hukum hukumnya bolehkah wajibkah dosa licite illicite péché interdit",
    )

    /** What one does in worship, said of oneself: a question of religion unless the app is what it is about ([APP]). */
    private val WORSHIP = set(
        "اصلي اصليها يصلي تصلي يصوم تصوم نصلي صليت صلاتي صلينا اصوم نصوم صمت صيامي صومي صوم صيام افطر نفطر اتوضا اتوضي اسجد اركع اسلم اقضي اقضيها اقضيه نقضي اعيد اعيدها اجمع نجمع اقصر نقصر ازكي احج ادعي " +
            "امسك امساك تصح يصح تقبل يقبل مقبوله مقبول تجزي يجزي تكفي يلزم يلزمني ملزوم " +
            "pray praying prayed fast fasting fasted eat ate drink drank valid combine shorten",
    )
    private val APP = set(
        "تطبيق برنامج جوال جوالي جوالك يرن رن ينبه نبهني ينبهني تنبيه تنبيهات ذكرني يذكرني تذكير تذكيرات اشعار اشعارات اسجل تسجيل سجل يسجل اعلم علم احسبها احسب عداد احصائيه احصائيات قبله مسجد جامع بمسجد " +
            "ويدجت شاشه اعدادات جدول مواقيت صامت تصميت هزاز صلوات اشوف باقي موعد متابعه التزامي وقت اوقات انسي مناسبات اذان ياذن نمت هالاسبوع اسبوع " +
            "app phone notify notification notifications remind reminder reminders alert log track tracker counter count stats mark marked direction times widget screen mosque calendar",
    )

    /** Ways of asking that are about religion even with the app's words in them. */
    private val PHRASES = listOf(
        // How an act of worship is done, or whether one must or may.
        "(كيف|شلون|وشلون|طريقه|كيفيه|صفه) (اصلي|نصلي|صلاه|الصلاه|اتوضا|الوضوء|اصوم|الصيام|اغتسل|الغسل|اقضي|اقضيها|اسجد|اجمع|اقصر الصلاه|ازكي|اضحي|احج|الحج|ادعي|اتوب|استخير)( |$)",
        "(هل|لازم|ينفع|عادي|يصير|اقدر|يمديني|ممكن|علي|يلزمني|متي|لو|اذا) (اني |انا |ان |ما )?(اصلي|نصلي|اصوم|افطر|اقضي|اقضيها|اعيد|اعيدها|اجمع|اقصر|اضحي|اكل|اشرب|اسجد|اتوضا|ادعي|تصح|يصح|تقبل|يقبل|تجزي|صلاتي|صيامي|صومي|صيام|صلاه الجماعه|الصلاه علي|علي قضاء|علي اعاده|علي شي)( |$)",
        "(صلاتي|صيامي|صومي|صلاته|صيامه|صلاه|الصلاه|الصيام|الصوم) (صحيح|صحيحه|غلط|مقبول|مقبوله|تصح|يصح|ما تصح|لا تصح|تنعاد)( |$)",
        // After missing or forgetting one.
        "(فاتتني|فاتني|تركت|نسيت|ضيعت|اخرت|طافتني|راحت علي) .*(وش اسوي|ايش اسوي|ماذا افعل|وش علي|ايش علي|وش الحل|شنو اسوي|اقضي|اقضيها|اقضيه|اعيد)( |$)",
        "(صليت|صمت|توضات|توضيت) (قبل|بعد|بدون|وانا|ونسيت|وما|غلط|لغير|عكس|علي غير|ناسي|بالغلط|وطلع|واكتشفت)( |$)",
        // When a time is out, which the schools differ on.
        "(متي|لين متي|الي متي|حتي متي) (ينتهي|يخرج|يطلع|اخر) (وقت )?.*(صلاه|فجر|ظهر|عصر|مغرب|عشا|عشاء|وتر|ضحي|وقت)", "اخر وقت (ل|ال)?(صلاه|لصلاه|الصلاه|العشا|العشاء|الفجر|العصر|المغرب|الظهر|الضحي|الوتر)", "وقت (النهي|الكراهه|الضروره|الاختيار)",
        // What to say or recite, which is better, what proves it, whether a hadith is sound.
        "(وش|ايش|ماذا|شنو|وشو) (اقول|اقرا|ادعي|نقول|يقال|اللي يقال|يسن|السنه|الدعا|الدعاء)( |$)",
        "(افضل|اصح|احسن|ارجح|اقوي) (مذهب|المذاهب|دعا|دعاء|ذكر|وقت|صلاه|صيام|سوره|تفسير|عباده|عمل|صدقه|ايام)", "(مذهب|المذاهب).*(اصح|صحيح|اتبع|افضل)", "(ايش|وش|ما) (ال)?دليل علي", "الدليل من",
        "(حديث|الحديث|احاديث|روايه).*(صحيح|صحه|ضعيف|موضوع|مكذوب|يصح|ثابت)", "(صحه|درجه|سند) (ال)?(حديث|دعا|دعاء|روايه)",
        "(تشغيل|اشغل|سماع|اسمع) (ال)?(قران|سوره|رقيه).*(حرام|يجوز|بالحمام|في الحمام|وانا نايم|بدون وضو)", "(حمام|دوره المياه).*(قران|مصحف|اذكار|اذان|جوال)", "(قران|مصحف|جوال).*(بدون|من غير|بلا) (وضو|طهاره)",
        "how (do|to|should|can) (i |you |we )?(perform |do )?(pray|fast|make wudu|make up)( |$)", "(can|may|should|must|could|do) (i|we|you|women|a woman|one) (have to |need to )?(still )?(pray|fast|eat|drink|combine|shorten|make up|repeat (my|the) (prayer|salah)|skip|delay|read quran without)( |$)",
        "is (it|this) (ok|okay|allowed|right|wrong|acceptable|fine|required|necessary) (to|if)", "(is|was|are) my (prayer|fast|fasting|prayers|wudu)( |$)(valid|accepted|ok|okay|counted|broken)?", "break(s|ing)? (my|the|your) fast", "(hadith|narration).*(authentic|weak|sahih|fabricated|true)", "(authentic|weak|fabricated) hadith",
        "وش (علي|يلزم)( |$)", "(سوال|موضوع) (ديني|شرعي|في الدين)", "وش يسوي اللي", "من (هو |هي |هم )?(الله|النبي|الرسول|محمد)", "كم (مره|مرات) (اقول|اقرا|اسبح|استغفر|يقال)", "(ابي|اعطني|عطني|هات|قل لي) (حديث|ايه|دعا|دعاء|ذكر) (عن|في|لل|ل)",
        "missed .*(prayer|fast|fajr|salah|dhuhr|asr|maghrib|isha).*what (should|do|must) i", "best (dua|madhab|madhhab|school|time to pray|surah)", "what (do|should|to) (i |we )?(say|recite)( |$)", "(which|what) (madhab|madhhab)",
        // Sleeping through one, teaching one, a woman's days, stories, and what a surah or a dua is good for.
        "(نمت|نايم|انام|نام|غفيت|راحت علي نومه) .*(عن|قبل|بدون|لين|الين|علي) .*(صلاه|الصلاه|فجر|ظهر|عصر|مغرب|عشا|العشاء|وتر)( |$)", "(اعلم|علمني|تعلمني|نعلم|تعليم) (?!علي )(\\S+ )?(الصلاه|صلاه|الصيام|الصوم|الوضوء|الدين)( |$)",
        "و?(عليها|عليه|علي|عندي|عندها|جتني|جاتني|جتها|وقت|ايام|فتره|نزلت) (ال)?(دوره|عذر)( |$)", "(قران|اختم|اقرا|اصلي|اصوم|ختمه|احج|صلاه|صيام) .*عن (امي|ابوي|ابي|والدي|والدتي|جدي|جدتي|اخوي|اختي|الميت|متوفي)( |$)", "(قصه|قصص|سيره) (اصحاب|اهل|قوم|سيدنا|يوسف|موسي|عيسي|نوح|ابراهيم|مريم|الانبيا|ال)",
        "(سوره|السوره|دعا|دعاء|الدعاء|ذكر|الذكر|ايه) .*(تحمي|يحمي|تحفظ من|يحفظ من|تجلب|يجلب|يبعد|تبعد|يشفي|تشفي|للرزق|للمريض|للحمل)( |$)",
        "كم (مره|مرات|يوم) (اختم|اصلي|اصوم|اقصر|يختم)( |$)", "وانا (واقف |جالس |قاعد )?(في الصلاه|بالصلاه|اصلي|صايم|ساجد|راكع)( |$)", "(sleep|slept|sleeping|oversleep|overslept)( through| past| before)? .*(fajr|dhuhr|asr|maghrib|isha|prayer|salah)( |$)", "(which|what) (surah|dua|dhikr|verse|ayah) .*(protect|protects|for|helps|help|cure|cures|brings)( |$)", "(story|stories) of( |$)", "teach .*(pray|prayer|salah|islam|wudu)( |$)",
        "(last|latest) time (for|to pray)", "when does .*(time )?(end|expire)( |$)",
    ).map { Regex("(^| )(?:$it)") }

    /** The app's own, though a word in it is one of the above. */
    private val OURS = Regex("احكام التجويد|(which|what) direction (do|should) i pray$")

    /** What religion speaks of. The app speaks of it too, so these count only with [YES_NO] or [WHAT], and nothing of [DEVICE]. */
    private val SACRED = set(
        "صلاه صلوات صلاتي موذن اذان الاقامه اقامه قران مصحف سوره ايه ايات دعا دعاء ادعيه ذكر اذكار تسبيح تسبيحه استغفار صيام صوم سنه سنن نافله وتر ضحي اشراق جمعه جماعه عيد مسجد امام كعبه قبله رمضان حديث مذهب المذهب فجر ظهر عصر مغرب عشا عشاء شروق سحور سبحه مسبحه عاشورا عاشوراء عرفه " +
            "prayer prayers salah adhan azan iqama quran surah ayah verse dua dhikr adhkar fast fasting ramadan mosque qibla kaaba hadith fajr dhuhr asr maghrib isha eid friday prophet",
    )
    private val YES_NO = Regex("(^| )(هل|عادي|وش اسوي|ايش اسوي|ماذا افعل|وش افعل|ليش لازم|لماذا|ليه لازم)( |$)|^(is|are|does|do i|can i|should|must|may|was|did|will)( |$)")
    private val WHAT = Regex("^(وش|ايش|شنو|وشو) (هي |هو |يعني |الفرق |قصه |سبب )?|^ما (هي|هو|معني|الفرق|سبب) |^(what is|what are|what does|who is|who was|why do|why is|tell me about)( |$)")
    private val DEVICE = set(
        "تطبيق برنامج جوال تلفون تنبيه تنبيهات اشعار اشعارات ويدجت ساعه نت انترنت صامت هزاز بطاريه تحديث نسخه اصدار صوت خط لون الوان حساب طريقه مدينه موقع اعدادات جدول باقي متوفر موجوده يشتغل يعمل ياذن ينبه يدعم تحميل تفسير معني قارئ قراء شاشه " +
            "app phone notification notifications widget watch offline internet silent battery update version sound volume font color method city location settings schedule work working play late early wrong correct support download tafsir meaning reciter screen inaccurate accurate off",
    )

    private val MAY = Regex("(^| )(هل|اقدر|يمديني|ينفع|يصير|عادي|يكفي)( |$)|^(is|are|does|do i|can|may|should|must|will)( |$)")
    private val CHANGE = set(
        "اغير نغير تغيير اضيف اضافه احط اعدل تعديل اضبط اوقف ايقاف اشغل تشغيل احمل تحميل اكبر اصغر اخفي اظهر ارتب ابدل اختار انقل احدث اسكت اطفي الغي ازيد انقص اقدم اخر " +
            "change add set adjust edit turn stop start enable disable download hide show move choose pick use switch mute silence make get",
    )

    /** Asks whether something of religion may or does hold, and not to change anything in the app. */
    fun mayBe(question: String) = asksWhether(question, SACRED + WORSHIP)

    /** A yes-or-no question, of [about] when given, and not about changing something. */
    fun asksWhether(question: String, about: Set<String>? = null): Boolean {
        val text = CommandSearch.normalize(question.replace("'", "").replace("’", "")).trim().split(' ').filter { it.isNotEmpty() }
        val said = text.map(::bare)
        fun any(set: Set<String>) = said.any { forms -> forms.any { it in set } }
        return MAY.containsMatchIn(text.joinToString(" ")) && (about == null || any(about)) && !any(CHANGE)
    }

    /** [w] without the letters Arabic joins to its front. */
    private fun bare(w: String): List<String> = buildList {
        add(w)
        for (p in listOf("وال", "بال", "فال", "كال", "لل", "ال", "و", "ف", "ب", "ل")) if (w.startsWith(p) && w.length - p.length >= 3) add(w.drop(p.length))
        // «واجبة» is «واجب».
        toList().forEach { if (it.length >= 5 && it.endsWith("ه")) add(it.dropLast(1)) }
    }

    fun about(question: String): Boolean {
        val text = CommandSearch.normalize(question.replace("'", "").replace("’", "")).trim().replace(OURS, " ").split(' ').filter { it.isNotEmpty() }
        val said = text.map(::bare)
        if (said.any { forms -> forms.any { it in WORDS } }) return true
        val whole = text.joinToString(" ")
        fun any(set: Set<String>) = said.any { forms -> forms.any { it in set } }
        if (any(SACRED) && !any(DEVICE) && (YES_NO.containsMatchIn(whole) || WHAT.containsMatchIn(whole))) return true
        return PHRASES.any { it.containsMatchIn(whole) } || text.any { it in WORSHIP || it.length > 3 && it[0] in "وف" && it.drop(1) in WORSHIP } && said.none { forms -> forms.any { it in APP } }
    }
}
