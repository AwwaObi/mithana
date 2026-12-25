package com.adhan.widget

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import kotlin.concurrent.thread

/** Alerts tab: which prayers alert, how they sound, and a reminder before the adhan. */
class AlertsFragment : GroupedFragment() {
    /** These rows show their title alone. */
    override val bareTitles get() = setOf(
        t("تنبيه الأذان"), t("التذكير قبل الأذان"), t("الصلوات"), t("صوت التذكير"), t("دعاء بعد الأذان"),
        t("صوت الأذان"), t("خيارات صوت الأذان"), t("صيام الاثنين والخميس"), t("أذكار الاستيقاظ"),
        t("السحور"), t("إشعار دائم بالوقت المتبقي"), t("تذكير بتسجيل الصلاة"),
        t("خيارات الأذان"), t("خيارات التذكير"), t("خيارات الإقامة"), t("صوت أذان الفجر"), t("صوت الإقامة"),
        t("جرّب الأذان الآن"), t("تنبيه وقت الإقامة"), t("تصميت الجوال"), t("أذكار الصباح"), t("أذكار المساء"),
        t("صلاة الضحى"), t("الوتر"), t("سورة الكهف يوم الجمعة"), t("الاهتزاز مع الإقامة"), t("احترام الوضع الصامت"),
    )
    /** Explanations of a consequence, behind a (!); every other summary is a value shown under its title. */
    override val infoTitles get() = setOf(
        t("السماح بالإشعارات"), t("السماح بالتنبيهات الدقيقة"), t("إيقاف تحسين البطارية"),
        t("زر الصوت يوقف الأذان"), t("الأذان يوقف الصوت والفيديو"), t("قبل خروج وقت الصلاة"),
        nudgeTitle(Nudges.FAST), nudgeTitle(Nudges.LAST_THIRD), nudgeTitle(Nudges.FRIDAY_HOUR),
    )
    override val quietSummaries get() = setOf(t("تأكد أن لا شيء يمنع الأذان، وشاهد آخر الأذانات"))
    override val screenTitle = t("التنبيهات")
    override val dense = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        parentFragmentManager.setFragmentResultListener(OPEN_IQAMA_SETTINGS, viewLifecycleOwner) { _, _ ->
            chooseIqamaTimes()
        }
        // A watch with Mithana adds «تنبيه الساعة»; look again each time this screen opens.
        WearLink.push(requireContext()) { if (isAdded) refresh() }
    }

    private val icons = intArrayOf(
        R.drawable.ic_p_fajr, R.drawable.ic_p_sunrise, R.drawable.ic_p_dhuhr,
        R.drawable.ic_p_asr, R.drawable.ic_p_maghrib, R.drawable.ic_p_isha,
    )

    override fun refresh() {
        if (view == null) return
        val ctx = requireContext()
        clearGroups()
        val on = AlertPrefs.enabled(ctx)
        val allowed = Notifier.canNotify(ctx)

        val remOn = AlertPrefs.remindersEnabled(ctx)
        val today = PrayerRepo.today(ctx)
        val prayers = (0..5).filter { it != PrayerCalculator.SUNRISE }
        // A switch reads as on only when notifications are allowed too; its options follow it.
        val adhanOn = on && allowed
        val remindersOn = remOn && allowed
        val hasScheduledAlerts = on || remOn || Silencer.enabled(ctx) || Nudges.anyOn(ctx)
        val approximate = allowed && !UpdateScheduler.canExact(ctx)

        // 1. What happens next, and anything that stops alerts from arriving on time.
        group(t("الحالة")) {
            if ((on || remOn) && !allowed) {
                row(R.drawable.ic_bell_off, t("السماح بالإشعارات"), t("الإشعارات موقوفة للتطبيق، فلن يصلك شيء")) {
                    openNotificationSettings()
                }
            }
            if (hasScheduledAlerts && approximate) {
                row(R.drawable.ic_timer, t("السماح بالتنبيهات الدقيقة"), main.exactAlarmWarning()) { openExactAlarmSettings() }
            }
            if ((on || remOn) && allowed && UpdateScheduler.batteryRestricted(ctx)) {
                row(R.drawable.ic_battery, t("إيقاف تحسين البطارية"), t("قد يؤخّر الجوال الأذان أو يتخطاه لتوفير البطارية")) {
                    openBatterySettings()
                }
            }
            val problems = AlertsCheckFragment.problems(ctx)
            row(
                R.drawable.ic_list_check, t("فحص التنبيهات"),
                if (!on) t("تنبيه الأذان موقوف، فلن يؤذّن")
                else if (problems == 0) t("تأكد أن لا شيء يمنع الأذان، وشاهد آخر الأذانات")
                else t("أشياء قد تمنع الأذان أو تؤخّره: {0}", L.digits(problems.toString())),
            ) { main.push(AlertsCheckFragment()) }
        }

        // 4. Iqama: the delays are used everywhere (home screen, widgets); the alert is optional.
        val iqamaOn = AlertPrefs.iqamaAlert(ctx)
        // 2. The adhan: one switch; the rest shows only once it is on.
        group(t("الأذان")) {
            switchRow(
                R.drawable.ic_nav_alerts, t("تنبيه الأذان"), on && allowed,
                summary = t("يؤذّن عند دخول وقت كل صلاة"),
            ) { checked ->
                if (checked) {
                    refresh()  // the switch shows «on» only once it really is
                    main.turnOnAdhan()
                } else {
                    setEnabled(false) { AlertPrefs.setEnabled(ctx, it) }
                }
            }
            // Everything about the adhan folds open under the switch, like the sound options.
            if (adhanOn) expandableRow(
                key = "adhan",
                icon = R.drawable.ic_tune,
                title = t("خيارات الأذان"),
                summary = namesOf((0..5).filter { AlertPrefs.prayerOn(ctx, it) }, today) + " · " + AlertPrefs.soundLabel(ctx, AlertPrefs.MAIN),
            ) {
                switchActionRow(
                    R.drawable.ic_m_adhkar, t("دعاء بعد الأذان"), AlertPrefs.duaOn(ctx),
                    if (AlertPrefs.duaOn(ctx)) duaWhenText(AlertPrefs.duaMinutes(ctx)) + t(" · صامت") else t("موقوف"),
                    onToggle = {
                        AlertPrefs.setDuaOn(ctx, it)
                        if (!it) AlertScheduler.cancelPendingDua(ctx)  // a waiting dua doesn't show any more
                        reschedule()
                    },
                ) { chooseDuaTime() }
                row(R.drawable.ic_list_check, t("الصلوات"), namesOf((0..5).filter { AlertPrefs.prayerOn(ctx, it) }, today)) {
                    chooseMany(t("الصلوات التي يؤذّن لها"), (0..5).toList(), { AlertPrefs.prayerOn(ctx, it) }) { i, v ->
                        AlertPrefs.setPrayerOn(ctx, i, v)
                    }
                }
                if (WearLink.hasWatch(ctx)) {
                    row(R.drawable.ic_vibrate, t("تنبيه الساعة"), WearLink.modeLabel(WearLink.mode(ctx))) {
                        val modes = listOf(WearLink.MODE_BOTH, WearLink.MODE_WATCH, WearLink.MODE_PHONE)
                        choose(t("تنبيه الساعة"), modes.map { WearLink.modeLabel(it) }, modes.indexOf(WearLink.mode(ctx))) {
                            WearLink.setMode(ctx, modes[it])
                            refresh()
                        }
                    }
                }
                row(R.drawable.ic_music, t("صوت الأذان"), AlertPrefs.soundLabel(ctx, AlertPrefs.MAIN)) { chooseSound(AlertPrefs.MAIN) }
                // Each prayer may have its own adhan; the others keep the general one.
                row(R.drawable.ic_list_check, t("صوت لكل صلاة"), ownSoundsSummary(soundPrayers()) { AlertPrefs.sound(ctx, it) != AlertPrefs.SOUND_SAME }) {
                    choosePerPrayer(t("صوت لكل صلاة"), soundPrayers(), { AlertPrefs.soundLabel(ctx, it) }) { chooseSound(it) }
                }
                row(R.drawable.ic_play, t("جرّب الأذان الآن"), t("كما سيصلك وقت الصلاة، وتوقفه من الإشعار")) {
                    main.requestNotifications { granted ->
                        if (granted) {
                            val next = PrayerRepo.next(ctx)
                            Adhan.start(ctx, next.index, System.currentTimeMillis())
                        } else {
                            main.toast(t("لازم تسمح للتطبيق بالإشعارات"))
                        }
                    }
                }
                // The finer sound settings, folded away in the same card.
                expandableRow(
                    key = "sound",
                    icon = R.drawable.ic_tune,
                    title = t("خيارات صوت الأذان"),
                    summary = t("المستوى {0}٪ · الاهتزاز · الوضع الصامت", AlertPrefs.volume(ctx)),
                ) {
                    sliderRow(R.drawable.ic_volume, t("مستوى الصوت"), AlertPrefs.volume(ctx), 10..100, { L.digits("$it٪") }) {
                        AlertPrefs.setVolume(ctx, it)
                    }
                    switchRow(R.drawable.ic_vibrate, t("الاهتزاز"), AlertPrefs.vibrate(ctx), compact = true) {
                        AlertPrefs.setVibrate(ctx, it)
                    }
                    switchRow(
                        R.drawable.ic_moon, t("احترام الوضع الصامت"), AlertPrefs.respectSilent(ctx),
                        summary = t("إذا كان جوالك صامتاً أو هزازاً: إشعار بدون صوت"),
                    ) {
                        AlertPrefs.setRespectSilent(ctx, it)
                        AlertScheduler.scheduleNext(ctx)  // the copy for a reboot before unlock follows it
                    }
                    switchRow(
                        R.drawable.ic_volume, t("زر الصوت يوقف الأذان"), AlertPrefs.volumeStops(ctx),
                        summary = t("اضغط زر رفع أو خفض الصوت ويتوقف الأذان، حتى والشاشة مطفأة"),
                    ) {
                        AlertPrefs.setVolumeStops(ctx, it)
                    }
                    switchRow(
                        R.drawable.ic_pause, t("الأذان يوقف الصوت والفيديو"), AlertPrefs.stopsOthers(ctx),
                        summary = t("يتوقف يوتيوب والموسيقى والفيديو في التطبيقات الثانية ولا يكمل بعد الأذان. لو أطفأته يرجع يكمل بعده"),
                    ) {
                        AlertPrefs.setStopsOthers(ctx, it)
                    }
                    for (slot in AlertPrefs.SLOTS) {
                        if (slot != AlertPrefs.MAIN && AlertPrefs.sound(ctx, slot) == AlertPrefs.SOUND_SAME) continue
                        if (!AlertPrefs.hasLengthChoice(ctx, slot) || AlertPrefs.adhanLength(ctx, slot) != AlertPrefs.LENGTH_SHORT) continue
                        val stop = AlertPrefs.shortStopSec(ctx, slot)
                        row(
                            R.drawable.ic_timer, shortStopTitle(slot),
                            if (stop == 0) t("تلقائي: بعد «الله أكبر» الثانية") else t("يدوي: بعد {0} ثانية من البداية", stop),
                        ) { chooseShortStop(slot) }
                    }
                }
            }
        }

        // 3. Reminder before the adhan (after the adhan itself: less important).
        group(t("قبل الأذان")) {
            switchRow(
                R.drawable.ic_bell_ring, t("التذكير قبل الأذان"), remOn && allowed,
                summary = if (remindersOn) t("يعمل حتى لو كان تنبيه الأذان موقوفاً") else t("تنبيه مبكر يذكّرك قبل الأذان"),
            ) { checked -> setEnabled(checked) { AlertPrefs.setRemindersEnabled(ctx, it) } }
            if (remindersOn) expandableRow(
                key = "reminders",
                icon = R.drawable.ic_tune,
                title = t("خيارات التذكير"),
                summary = namesOf(prayers.filter { AlertPrefs.reminderOn(ctx, it) }, today) + " · " + AlertPrefs.reminderSoundLabel(ctx),
            ) {
                prayers.forEach { i ->
                    val m = AlertPrefs.reminderMinutes(ctx, i)
                    val prayerOn = AlertPrefs.reminderOn(ctx, i)
                    val sound = if (AlertPrefs.hasOwnReminderSound(ctx, i)) " · " + AlertPrefs.reminderSoundLabel(ctx, i) else ""
                    switchActionRow(
                        icons[i], PrayerRepo.name(i, today),
                        prayerOn, if (prayerOn) t("قبل {0}{1}", AlertPrefs.minutesText(m), sound) else t("موقوف"),
                        compact = true,
                        onToggle = { v ->
                            AlertPrefs.setReminderOn(ctx, i, v)
                            reschedule()
                        },
                    ) { prayerReminder(i) }
                }
                row(R.drawable.ic_music, t("صوت التذكير"), AlertPrefs.reminderSoundLabel(ctx)) { chooseReminderSound(-1) }
                row(R.drawable.ic_play, t("جرّب التذكير الآن"), null) {
                    main.requestNotifications { granted ->
                        if (granted) {
                            val next = PrayerRepo.next(ctx)
                            Notifier.reminder(ctx, next.index, next.millis, test = true)
                        } else {
                            main.toast(t("لازم تسمح للتطبيق بالإشعارات"))
                        }
                    }
                }
            }
        }

        group(t("الإقامة")) {
            switchRow(
                R.drawable.ic_mosque, t("تنبيه وقت الإقامة"), iqamaOn && adhanOn,
                summary = if (adhanOn) t("تنبيه قصير عند الإقامة") else t("يعمل مع تنبيه الأذان"),
                enabled = adhanOn,
            ) {
                AlertPrefs.setIqamaAlert(ctx, it)
                reschedule()
            }
            row(R.drawable.ic_hourglass, t("مدة الإقامة بعد الأذان"), iqamaSummary()) { chooseIqamaTimes() }
            if (adhanOn && iqamaOn) expandableRow(
                key = "iqama",
                icon = R.drawable.ic_tune,
                title = t("خيارات الإقامة"),
                summary = AlertPrefs.soundLabel(AlertPrefs.iqamaSound(ctx)) +
                    if (AlertPrefs.iqamaVibrate(ctx)) t(" · مع الاهتزاز") else "",
            ) {
                row(R.drawable.ic_music, t("صوت الإقامة"), AlertPrefs.soundLabel(AlertPrefs.iqamaSound(ctx))) { chooseIqamaSound() }
                val iqamaPrayers = (0..5).filter { it != PrayerCalculator.SUNRISE }
                row(R.drawable.ic_list_check, t("صوت لكل صلاة"), ownSoundsSummary(iqamaPrayers) { AlertPrefs.hasOwnIqamaSound(ctx, it) }) {
                    choosePerPrayer(t("صوت الإقامة لكل صلاة"), iqamaPrayers, {
                        if (AlertPrefs.hasOwnIqamaSound(ctx, it)) AlertPrefs.soundLabel(AlertPrefs.iqamaSound(ctx, it)) else t("مثل صوت الإقامة")
                    }) { chooseIqamaSound(it) }
                }
                switchRow(R.drawable.ic_vibrate, t("الاهتزاز مع الإقامة"), AlertPrefs.iqamaVibrate(ctx), compact = true) {
                    AlertPrefs.setIqamaVibrate(ctx, it)
                }
                row(R.drawable.ic_play, t("جرّب تنبيه الإقامة"), null) {
                    main.requestNotifications { granted ->
                        if (granted) {
                            val next = PrayerRepo.next(ctx)
                            Notifier.iqama(ctx, next.index, System.currentTimeMillis(), test = true)
                        } else {
                            main.toast(t("لازم تسمح للتطبيق بالإشعارات"))
                        }
                    }
                }
            }
        }

        // 5. Quiet phone during the prayer.
        val silenceOn = Silencer.enabled(ctx)
        val after = Silencer.afterIqama(ctx)
        group(t("وقت الصلاة")) {
            switchRow(
                R.drawable.ic_bell_off, t("تصميت الجوال"), silenceOn,
                summary = when {
                    !silenceOn -> t("يصمت من الأذان حتى بعد الإقامة، ثم يرجع كما كان")
                    after == 0 -> t("من الأذان حتى الإقامة")
                    else -> t("من الأذان حتى بعد الإقامة بـ{0}", AlertPrefs.minutesText(after))
                },
            ) { checked ->
                if (checked) turnOnTimed(exact = true) { Silencer.setEnabled(ctx, true) }
                else {
                    Silencer.setEnabled(ctx, false)
                    reschedule()
                }
            }
            if (silenceOn) {
                row(R.drawable.ic_timer, t("يرجع الصوت"), if (after == 0) t("عند الإقامة مباشرة") else t("بعد الإقامة بـ{0}", AlertPrefs.minutesText(after))) { chooseSilenceAfter() }
                val silent = Silencer.mode(ctx) == Silencer.MODE_SILENT
                row(
                    R.drawable.ic_vibrate, t("الوضع"),
                    when {
                        !silent -> t("هزاز")
                        Silencer.canSilence(ctx) -> t("صامت تماماً")
                        else -> t("صامت تماماً — يحتاج إذن «عدم الإزعاج»، اضغط للسماح")
                    },
                ) { chooseSilenceMode() }
                row(R.drawable.ic_list_check, t("الصلوات"), namesOf(prayers.filter { Silencer.prayerOn(ctx, it) }, today)) {
                    chooseMany(t("الصلوات التي يصمت فيها الجوال"), prayers, { Silencer.prayerOn(ctx, it) }) { i, v ->
                        Silencer.setPrayerOn(ctx, i, v)
                    }
                }
                row(
                    R.drawable.ic_event, t("الجمعة"),
                    t("يرجع الصوت بعد الأذان بـ{0}", AlertPrefs.minutesText(Silencer.fridayMinutes(ctx))),
                ) { chooseFridayMinutes() }
            }
        }

        // 6. Adhkar and Friday reminders, each on its own.
        group(t("تذكيرات أخرى")) {
            listOf(Nudges.MORNING to PrayerCalculator.FAJR, Nudges.EVENING to PrayerCalculator.ASR).forEach { (kind, prayer) ->
                switchActionRow(
                    if (kind == Nudges.MORNING) R.drawable.ic_sun else R.drawable.ic_moon,
                    nudgeTitle(kind), Nudges.on(ctx, kind) && allowed,
                    t("بعد أذان {0} بـ{1}", PrayerRepo.name(prayer, today), AlertPrefs.minutesText(Nudges.minutes(ctx, kind))),
                    enabled = allowed,
                    onToggle = { setNudge(kind, it) },
                    onClick = { chooseNudgeMinutes(kind, prayer) },
                )
            }
            switchRow(
                R.drawable.ic_nav_quran, nudgeTitle(Nudges.KAHF), Nudges.on(ctx, Nudges.KAHF) && allowed,
                t("صباح الجمعة بعد الشروق بساعة، مع الصلاة على النبي ﷺ"), enabled = allowed,
            ) { setNudge(Nudges.KAHF, it) }
            listOf(
                Triple(Nudges.WIRD, PrayerCalculator.FAJR, R.drawable.ic_nav_quran),
                Triple(Nudges.HIFZ, PrayerCalculator.ASR, R.drawable.ic_lightbulb),
                Triple(Nudges.DUHA, PrayerCalculator.SUNRISE, R.drawable.ic_p_sunrise),
                Triple(Nudges.WITR, PrayerCalculator.ISHA, R.drawable.ic_p_isha),
            ).forEach { (kind, prayer, icon) ->
                // The khatma and memorising reminders need a plan or memorised surahs: said under them.
                val needs = when {
                    kind == Nudges.WIRD && !Khatma.active(ctx) -> t("يعمل بعد بدء خطة ختمة")
                    kind == Nudges.HIFZ && !Hifz.any(ctx) -> t("يعمل بعد تحديد محفوظك")
                    else -> null
                }
                switchActionRow(
                    icon, nudgeTitle(kind), Nudges.on(ctx, kind) && allowed,
                    needs ?: t("بعد {0} بـ{1}", PrayerRepo.name(prayer, today), AlertPrefs.minutesText(Nudges.minutes(ctx, kind))),
                    enabled = allowed,
                    onToggle = { setNudge(kind, it) },
                    onClick = { chooseNudgeMinutes(kind, prayer) },
                )
            }
            switchActionRow(
                R.drawable.ic_p_sunrise, nudgeTitle(Nudges.WAKE), Nudges.on(ctx, Nudges.WAKE) && allowed,
                t("كل يوم الساعة {0}", wakeTimeText()),
                enabled = allowed,
                onToggle = { setNudge(Nudges.WAKE, it) },
                onClick = { chooseWakeTime() },
            )
            switchRow(
                R.drawable.ic_event, nudgeTitle(Nudges.FAST), Nudges.on(ctx, Nudges.FAST) && allowed,
                t("ليلة عرفة وعاشوراء والأيام البيض وست شوال، بعد العشاء"), enabled = allowed,
            ) { setNudge(Nudges.FAST, it) }
            switchRow(
                R.drawable.ic_event, nudgeTitle(Nudges.MON_THU), Nudges.on(ctx, Nudges.MON_THU) && allowed,
                t("ليلة كل اثنين وخميس، بعد العشاء"), enabled = allowed,
            ) { setNudge(Nudges.MON_THU, it) }
            switchRow(
                R.drawable.ic_moon, nudgeTitle(Nudges.LAST_THIRD), Nudges.on(ctx, Nudges.LAST_THIRD) && allowed,
                t("عند بداية الثلث الأخير من الليل، لقيام الليل والدعاء"), enabled = allowed,
            ) { setNudge(Nudges.LAST_THIRD, it) }
            switchRow(
                R.drawable.ic_hourglass, nudgeTitle(Nudges.FRIDAY_HOUR), Nudges.on(ctx, Nudges.FRIDAY_HOUR) && allowed,
                t("آخر ساعة قبل مغرب الجمعة، للدعاء"), enabled = allowed,
            ) { setNudge(Nudges.FRIDAY_HOUR, it) }
        }

        // 7. Ramadan, in a list of its own: they only alert during the month.
        group(t("تنبيهات رمضان")) {
            switchActionRow(
                R.drawable.ic_p_fajr, nudgeTitle(Nudges.SUHOOR), Nudges.on(ctx, Nudges.SUHOOR) && allowed,
                t("في رمضان، قبل الفجر بـ{0}", AlertPrefs.minutesText(Nudges.minutes(ctx, Nudges.SUHOOR))),
                enabled = allowed,
                onToggle = { setNudge(Nudges.SUHOOR, it) },
                onClick = {
                    pickMinutes(nudgeTitle(Nudges.SUHOOR), Nudges.minutes(ctx, Nudges.SUHOOR), 5..180, {
                        t("قبل الفجر بـ{0}", AlertPrefs.minutesText(it))
                    }) {
                        Nudges.setMinutes(ctx, Nudges.SUHOOR, it)
                        reschedule()
                    }
                },
            )
            // No iftar reminder of its own: it is the Maghrib adhan. One turned on before is turned off.
            if (Nudges.on(ctx, Nudges.IFTAR)) {
                Nudges.setOn(ctx, Nudges.IFTAR, false)
                AlertScheduler.scheduleNext(ctx)  // not reschedule(): the page is being filled here
            }
        }

        // In the notification shade all the time, for whoever wants it.
        group(t("شريط الإشعارات")) {
            switchRow(
                R.drawable.ic_timer, t("إشعار دائم بالوقت المتبقي"), Ongoing.on(ctx) && allowed,
                summary = t("عدّ تنازلي للصلاة القادمة، وللإقامة بعد الأذان"),
            ) { checked -> setEnabled(checked) { Ongoing.setOn(ctx, it) } }
            // Its time after the adhan is the user's (half an hour until changed); the row opens it.
            switchActionRow(
                R.drawable.ic_list_check, t("تذكير بتسجيل الصلاة"), PrayerCheck.on(ctx) && allowed,
                t("بعد الأذان بـ{0}: هل صلّيت؟ مع زر لتسجيلها", AlertPrefs.minutesText(PrayerCheck.minutes(ctx))),
                onToggle = { checked -> setEnabled(checked) { PrayerCheck.setOn(ctx, it) } },
            ) {
                pickMinutes(t("تذكير بتسجيل الصلاة"), PrayerCheck.minutes(ctx), PrayerCheck.MINUTES_RANGE, {
                    t("بعد الأذان بـ{0}", AlertPrefs.minutesText(it))
                }) {
                    PrayerCheck.setMinutes(ctx, it)
                    reschedule()
                }
            }
            // Before the time ends (Isha: the middle of the night), only for a prayer not logged.
            switchActionRow(
                R.drawable.ic_hourglass, t("قبل خروج وقت الصلاة"), PrayerCheck.endOn(ctx) && allowed,
                t("قبل خروج الوقت بـ{0}، إن لم تسجّل الصلاة في «صلواتي»", AlertPrefs.minutesText(PrayerCheck.endMinutes(ctx))),
                onToggle = { checked -> setEnabled(checked) { PrayerCheck.setEndOn(ctx, it) } },
            ) {
                pickMinutes(t("قبل خروج وقت الصلاة"), PrayerCheck.endMinutes(ctx), PrayerCheck.END_MINUTES_RANGE, {
                    t("قبل خروج الوقت بـ{0}. الفجر ينتهي بالشروق، والعشاء بمنتصف الليل", AlertPrefs.minutesText(it))
                }) {
                    PrayerCheck.setEndMinutes(ctx, it)
                    reschedule()
                }
            }
        }

        footer(t("صوت الأذان يتبع مستوى صوت المنبّه في جوالك، وتوقفه بالضغط على الإشعار."))
    }

    private fun nudgeTitle(kind: Int) = when (kind) {
        Nudges.MORNING -> t("أذكار الصباح")
        Nudges.EVENING -> t("أذكار المساء")
        Nudges.KAHF -> t("سورة الكهف يوم الجمعة")
        Nudges.DUHA -> t("صلاة الضحى")
        Nudges.WITR -> t("الوتر")
        Nudges.WIRD -> t("ورد الختمة")
        Nudges.HIFZ -> t("مراجعة الحفظ")
        Nudges.FAST -> t("صيام التطوع")
        Nudges.MON_THU -> t("صيام الاثنين والخميس")
        Nudges.SUHOOR -> t("السحور")
        Nudges.IFTAR -> t("الإفطار")
        Nudges.LAST_THIRD -> t("الثلث الأخير من الليل")
        Nudges.WAKE -> t("أذكار الاستيقاظ")
        else -> t("ساعة الإجابة يوم الجمعة")
    }

    /** The wake-up reminder's time of day, in the app's 12/24-hour style. */
    private fun wakeTimeText(): String {
        val ctx = requireContext()
        val m = Nudges.minutes(ctx, Nudges.WAKE)
        val zone = AppPrefs.location(ctx).zoneId
        val at = PrayerRepo.today(ctx).atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli()
        return PrayerRepo.formatTime(ctx, at, zone, withAmPm = true)
    }

    /** The system's own window, which [MainActivity] doesn't close when a page is asked for from outside: it goes with this screen. */
    private var wakePicker: android.app.Dialog? = null

    override fun onDestroyView() {
        wakePicker?.dismiss()
        wakePicker = null
        super.onDestroyView()
    }

    private fun chooseWakeTime() {
        val ctx = requireContext()
        val m = Nudges.minutes(ctx, Nudges.WAKE)
        wakePicker = android.app.TimePickerDialog(ctx, { _, hour, minute ->
            Nudges.setMinutes(ctx, Nudges.WAKE, hour * 60 + minute)
            // Choosing a time means the reminder is wanted.
            if (Notifier.canNotify(ctx)) Nudges.setOn(ctx, Nudges.WAKE, true)
            reschedule()
        }, m / 60, m % 60, AppPrefs.use24h(ctx)).apply {
            setTitle(t("وقت أذكار الاستيقاظ"))
            show()
        }
    }

    private fun chooseNudgeMinutes(kind: Int, prayer: Int) {
        val ctx = requireContext()
        val range = if (kind == Nudges.WITR || kind == Nudges.DUHA) 10..240 else 5..120
        val name = PrayerRepo.name(prayer, PrayerRepo.today(ctx))
        pickMinutes(nudgeTitle(kind), Nudges.minutes(ctx, kind), range, {
            if (prayer == PrayerCalculator.SUNRISE || kind == Nudges.WITR) t("بعد {0} بـ{1}", name, AlertPrefs.minutesText(it))
            else t("بعد أذان {0} بـ{1}", name, AlertPrefs.minutesText(it))
        }) {
            Nudges.setMinutes(ctx, kind, it)
            reschedule()
        }
    }

    private fun duaWhenText(minutes: Int) =
        if (minutes == 0) t("مباشرة بعد انتهاء الأذان") else t("بعد بداية الأذان بـ{0}", AlertPrefs.minutesText(minutes))

    /** When the dua after the adhan shows: as soon as the adhan ends, or a time picked on a bar. */
    private fun chooseDuaTime() {
        val ctx = requireContext()
        var minutes = AlertPrefs.duaMinutes(ctx)
        var timed = minutes > 0
        if (minutes == 0) minutes = 5
        val label = TextView(ctx).apply {
            setTextAppearance(R.style.Text_TitleMedium)
            setTextColor(ctx.getColor(R.color.on_surface))
            setPadding(0, dp(16), 0, 0)
        }
        val slider = com.google.android.material.slider.Slider(ctx).apply {
            valueFrom = 1f
            valueTo = 30f
            stepSize = 1f
            value = minutes.toFloat()
            setLabelFormatter { L.digits(it.toInt().toString()) }
        }
        fun show() {
            label.text = duaWhenText(if (timed) minutes else 0)
            slider.isEnabled = timed
            slider.alpha = if (timed) 1f else 0.4f
        }
        slider.addOnChangeListener { _, v, fromUser -> if (fromUser) { minutes = v.toInt(); show() } }
        val modes = ChoiceBar(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        listOf(t("مباشرة بعد الأذان"), t("بعد وقت أختاره")).forEachIndexed { i, text ->
            val b = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                this.text = text
                minWidth = 0
                setOnClickListener { timed = i == 1; show() }
            }
            modes.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if ((i == 1) == timed) modes.check(b.id)
        }
        show()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(modes)
            addView(label)
            addView(slider)
            addView(TextView(ctx).apply {
                text = t("مباشرة: يظهر الدعاء حين ينتهي صوت الأذان أو توقفه. بعد وقت: حرّك الشريط من دقيقة إلى ٣٠ دقيقة من بداية الأذان.")
                setTextAppearance(R.style.Text_BodySmall)
                setTextColor(ctx.getColor(R.color.on_surface_variant))
            })
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("دعاء بعد الأذان"))
            .setView(box)
            .setPositiveButton(t("حفظ")) { _, _ ->
                AlertPrefs.setDuaMinutes(ctx, if (timed) minutes else 0)
                AlertPrefs.setDuaOn(ctx, true)
                reschedule()
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    /** "كل الصلوات", "لا شيء", or the names in order. */
    private fun namesOf(indices: List<Int>, day: java.time.LocalDate): String {
        val all = indices.filter { it != PrayerCalculator.SUNRISE }
        return when {
            indices.isEmpty() -> t("لا شيء — اضغط للاختيار")
            all.size == 5 && indices.size == all.size -> t("كل الصلوات")
            all.size == 5 -> t("كل الصلوات والشروق")
            else -> indices.joinToString(if (L.rtl) "، " else ", ") { PrayerRepo.name(it, day) }
        }
    }

    /** Several prayers on or off at once; saved and rescheduled when the dialog closes. */
    private fun chooseMany(title: String, indices: List<Int>, read: (Int) -> Boolean, write: (Int, Boolean) -> Unit) {
        val ctx = requireContext()
        val today = PrayerRepo.today(ctx)
        val labels = indices.map { i ->
            PrayerRepo.name(i, today) + if (i == PrayerCalculator.SUNRISE) t(" (تنبيه فقط، ليس أذاناً)") else ""
        }
        val checked = BooleanArray(indices.size) { read(indices[it]) }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setMultiChoiceItems(labels.toTypedArray(), checked) { _, which, v -> checked[which] = v }
            .setPositiveButton(t("حفظ")) { _, _ ->
                indices.forEachIndexed { n, i -> write(i, checked[n]) }
                reschedule()
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun iqamaSummary(): String {
        val ctx = requireContext()
        if (IqamaPrefs.isDefault(ctx)) return t("الفجر 25، المغرب 10، والباقي 20 دقيقة")
        val today = PrayerRepo.today(ctx)
        return (0..5).filter { it != PrayerCalculator.SUNRISE }
            .joinToString(" · ") { "${PrayerRepo.name(it, today)} ${IqamaPrefs.minutes(ctx, it)}" }
    }

    /** Each prayer's iqama delay in one list; tap one to change it. */
    private fun chooseIqamaTimes() {
        val ctx = requireContext()
        val today = PrayerRepo.today(ctx)
        val prayers = (0..5).filter { it != PrayerCalculator.SUNRISE }
        val labels = prayers.map { i ->
            val m = IqamaPrefs.minutes(ctx, i)
            t("{0} · بعد {1}", PrayerRepo.name(i, today), AlertPrefs.minutesText(m)) + if (m == PrayerRepo.DEFAULT_IQAMA_MINUTES[i]) t(" (افتراضي)") else ""
        }
        val b = MaterialAlertDialogBuilder(ctx)
            .setTitle(t("مدة الإقامة بعد الأذان"))
            .setItems(labels.toTypedArray()) { _, n -> chooseIqama(prayers[n], PrayerRepo.name(prayers[n], today)) }
            .setNegativeButton(t("إغلاق"), null)
        if (!IqamaPrefs.isDefault(ctx)) b.setNeutralButton(t("المدد الافتراضية")) { _, _ ->
            IqamaPrefs.reset(ctx)
            main.onSettingsChanged()
            reschedule()
        }
        b.show()
    }

    /** The times that can have an adhan of their own: the five prayers, and sunrise when it is on. */
    private fun soundPrayers(): List<Int> {
        val ctx = requireContext()
        return (0..5).filter { it != PrayerCalculator.SUNRISE || AlertPrefs.prayerOn(ctx, it) }
    }

    /** «كلها بالصوت العام», or the names of the prayers with a sound of their own. */
    private fun ownSoundsSummary(prayers: List<Int>, own: (Int) -> Boolean): String {
        val withOwn = prayers.filter(own)
        return if (withOwn.isEmpty()) t("كلها بالصوت العام") else t("خاص: {0}", namesOf(withOwn, PrayerRepo.today(requireContext())))
    }

    /** A list of [prayers], each with what it sounds like; tapping one opens its own picker. */
    private fun choosePerPrayer(title: String, prayers: List<Int>, label: (Int) -> String, pick: (Int) -> Unit) {
        val today = PrayerRepo.today(requireContext())
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setItems(prayers.map { PrayerRepo.name(it, today) + " · " + label(it) }.toTypedArray()) { _, n -> pick(prayers[n]) }
            .setNegativeButton(t("إغلاق"), null)
            .show()
    }

    private fun shortStopTitle(slot: Int) =
        if (slot == AlertPrefs.MAIN) t("توقف الأذان القصير")
        else t("توقف أذان {0} القصير", PrayerRepo.name(slot, PrayerRepo.today(requireContext())))

    /** The iqama sound's dialog while open (closed while a file is picked, then opened again). */
    private var iqamaDialog: androidx.appcompat.app.AlertDialog? = null

    /** The iqama's sound for prayer [i] (-1 = the general one), each heard first with its play button. */
    private fun chooseIqamaSound(i: Int = -1) {
        val ctx = requireContext()
        // Whether each file of «أصواتي» is short enough, read once while the dialog is open.
        val fitsIqama = HashMap<String, Boolean>()
        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        fun fill() {
            list.removeAllViews()
            val current = AlertPrefs.iqamaSound(ctx, i)
            val own = i < 0 || AlertPrefs.hasOwnIqamaSound(ctx, i)
            // A prayer's own list starts with «the general sound».
            val choices = (if (i >= 0) listOf(AlertPrefs.ReminderSound(AlertPrefs.REM_SAME,
                t("مثل صوت الإقامة · {0}", AlertPrefs.soundLabel(AlertPrefs.iqamaSound(ctx))))) else emptyList()) + AlertPrefs.IQAMA_CHOICES
            choices.forEach { o ->
                val selected = if (o.key == AlertPrefs.REM_SAME) !own else own && current.key == o.key
                val label = if (o.key == AlertPrefs.REM_TONE && selected) AlertPrefs.soundLabel(current) else o.label
                val row = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, list, false)
                row.findViewById<TextView>(R.id.label).text = label
                row.findViewById<View>(R.id.check).visibility = if (selected) View.VISIBLE else View.INVISIBLE
                val play = row.findViewById<MaterialButton>(R.id.play)
                val uri = when (o.key) {
                    AlertPrefs.REM_SAME -> AlertPrefs.iqamaSoundUri(ctx)
                    AlertPrefs.REM_TONE -> if (selected) AlertPrefs.soundUri(ctx, current) else null
                    else -> AlertPrefs.soundUri(ctx, AlertPrefs.Sound(o.key, null, null))
                }
                if (uri == null) play.visibility = View.INVISIBLE
                play.contentDescription = t("استمع إلى {0}", label)
                play.setOnClickListener { uri?.let { togglePreview(it, play) } }
                row.setOnClickListener {
                    stopPreview()
                    if (o.key == AlertPrefs.REM_TONE) {
                        main.pickTone(current.toneUri?.let(Uri::parse)) { picked, name ->
                            if (picked != null) {
                                AlertPrefs.setIqamaSound(ctx, AlertPrefs.REM_TONE, picked.toString(), name, i)
                                fill()
                            }
                        }
                    } else {
                        AlertPrefs.setIqamaSound(ctx, o.key, i = i)
                        fill()
                    }
                }
                list.addView(row)
            }

            // «أصواتي», the same list as the adhan's: files of 30 seconds or less can be the
            // iqama (a notification sound plays to its end); longer ones say why they can't.
            list.addView(TextView(ctx).apply {
                text = t("أصواتي")
                setTextAppearance(R.style.Text_LabelLarge)
                setTextColor(ctx.getColor(R.color.primary))
                setPadding(dp(24), dp(16), dp(24), dp(4))
            })
            AlertPrefs.library(ctx).forEach { s ->
                // Its length is read in the background; until then the row waits («…»).
                val known = fitsIqama[s.id]
                val fits = known == true
                val selected = own && current.key == AlertPrefs.IQ_FILE && current.toneUri == s.id
                val row = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, list, false)
                row.findViewById<TextView>(R.id.label).text = when (known) {
                    null -> s.name + " …"
                    true -> s.name
                    false -> s.name + "\n" + t("أطول من 30 ثانية: للأذان فقط")
                }
                row.findViewById<View>(R.id.check).visibility = if (selected) View.VISIBLE else View.INVISIBLE
                if (!fits) row.alpha = 0.6f
                val play = row.findViewById<MaterialButton>(R.id.play)
                val uri = Uri.fromFile(AlertPrefs.libFile(ctx, s.id))
                play.contentDescription = t("استمع إلى {0}", s.name)
                play.setOnClickListener { togglePreview(uri, play) }
                row.setOnClickListener {
                    stopPreview()
                    if (known == null) return@setOnClickListener
                    if (!fits) {
                        main.toast(t("صوت الإقامة لازم يكون 30 ثانية أو أقل؛ هذا الملف يبقى للأذان"))
                        return@setOnClickListener
                    }
                    AlertPrefs.setIqamaSound(ctx, AlertPrefs.IQ_FILE, s.id, s.name, i)
                    fill()
                }
                list.addView(row)
            }
            val add = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, list, false)
            add.findViewById<TextView>(R.id.label).text = t("إضافة صوت من الجوال…")
            add.findViewById<View>(R.id.check).visibility = View.INVISIBLE
            add.findViewById<View>(R.id.play).visibility = View.INVISIBLE
            add.setOnClickListener {
                stopPreview()
                iqamaDialog?.dismiss()
                main.pickAudioFiles { uris ->
                    if (uris.isNotEmpty()) importAudio(uris, slot = i, forIqama = true)
                    // Nothing picked: back to the sounds as they were.
                    else if (isAdded) chooseIqamaSound(i)
                }
            }
            list.addView(add)
        }
        fill()
        // The files' lengths, read off the main thread (each file is opened), then shown.
        val app = ctx.applicationContext
        val ids = AlertPrefs.library(ctx).map { it.id }
        if (ids.isNotEmpty()) thread {
            val read = ids.associateWith { AlertPrefs.fitsIqama(app, it) }
            list.post {
                fitsIqama.putAll(read)
                if (isAdded && iqamaDialog?.isShowing == true) fill()
            }
        }
        iqamaDialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(if (i >= 0) t("صوت إقامة {0}", PrayerRepo.name(i, PrayerRepo.today(ctx))) else t("صوت الإقامة"))
            .setView(ScrollView(ctx).apply { addView(list) })
            .setPositiveButton(t("تم"), null)
            .setOnDismissListener {
                iqamaDialog = null
                stopPreview()
                if (isAdded) refresh()
            }
            .show()
    }

    private fun chooseSilenceAfter() {
        val ctx = requireContext()
        pickMinutes(t("يرجع الصوت"), Silencer.afterIqama(ctx), 0..60, {
            if (it == 0) t("عند الإقامة مباشرة") else t("بعد الإقامة بـ{0}", AlertPrefs.minutesText(it))
        }) {
            Silencer.setAfterIqama(ctx, it)
            reschedule()
        }
    }

    private fun chooseFridayMinutes() {
        val ctx = requireContext()
        pickMinutes(t("الجمعة"), Silencer.fridayMinutes(ctx), 15..120, {
            t("بعد أذان الجمعة بـ{0}", AlertPrefs.minutesText(it))
        }) {
            Silencer.setFridayMinutes(ctx, it)
            reschedule()
        }
    }

    /** Vibrate works as is; full silence needs Do Not Disturb access, asked for here. */
    private fun chooseSilenceMode() {
        val ctx = requireContext()
        val current = Silencer.mode(ctx)
        choose(t("الوضع"), listOf(t("هزاز"), t("صامت تماماً")), current, always = true) {
            Silencer.setMode(ctx, it)
            if (it == Silencer.MODE_SILENT && !Silencer.canSilence(ctx)) {
                main.toast(t("اسمح للأذان بـ«عدم الإزعاج» ثم ارجع"))
                open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            reschedule()
        }
    }

    /** The iqama delay of prayer [i]: any number of minutes, on the wheel or typed. */
    private fun chooseIqama(i: Int, name: String) {
        val ctx = requireContext()
        pickMinutes(t("إقامة {0}", name), IqamaPrefs.minutes(ctx, i), 1..90, {
            t("بعد {0}", AlertPrefs.minutesText(it)) + if (it == PrayerRepo.DEFAULT_IQAMA_MINUTES[i]) t(" (افتراضي)") else ""
        }) { v ->
            IqamaPrefs.setMinutes(ctx, i, v)
            main.onSettingsChanged()  // home screen, widgets and alerts use it
            reschedule()
        }
    }

    /** Turning a group on asks for the notification permission first. */
    private fun setEnabled(checked: Boolean, save: (Boolean) -> Unit) {
        if (!checked) {
            save(false)
            reschedule()
            return
        }
        main.turnOnAlert { save(true) }
    }

    /**
     * Switches on something that follows the times but whose switch asks for no notification
     * permission: a city first, as for the adhan, and with [exact] the exact alarms after.
     */
    private fun turnOnTimed(exact: Boolean = false, save: () -> Unit) {
        val activity = main
        if (!AppPrefs.hasChosenLocation(activity)) refresh()  // the switch shows «on» only once it really is
        activity.withCity(t("اختر مدينتك لتأتي التنبيهات في أوقاتها")) {
            save()
            if (exact) activity.askExactAlarms()
            AlertScheduler.scheduleNext(activity)
            activity.refreshShown()
        }
    }

    /** One of the other reminders on or off; the wake-up one is a time of day, so it needs no city. */
    private fun setNudge(kind: Int, on: Boolean) {
        val ctx = requireContext()
        if (on && kind != Nudges.WAKE) return turnOnTimed { Nudges.setOn(ctx, kind, true) }
        Nudges.setOn(ctx, kind, on)
        reschedule()
    }

    private fun openExactAlarmSettings() {
        open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${requireContext().packageName}")))
    }

    /**
     * A wheel of minutes with a box beside it to type the number: both stay in step, and a typed
     * number past the allowed range is brought back to its edge. [onChange] gets every new value.
     */
    private fun minutesPicker(current: Int, range: IntRange, onChange: (Int) -> Unit): LinearLayout {
        val ctx = requireContext()
        var value = current.coerceIn(range)
        val wheel = android.widget.NumberPicker(ctx).apply {
            minValue = range.first
            maxValue = range.last
            this.value = value
            wrapSelectorWheel = false
            descendantFocusability = android.widget.NumberPicker.FOCUS_BLOCK_DESCENDANTS
            setFormatter { L.digits(it.toString()) }
        }
        val field = com.google.android.material.textfield.TextInputEditText(ctx.outlinedField()).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(value.toString())
            setSelectAllOnFocus(true)
            gravity = android.view.Gravity.CENTER
            filters = arrayOf(android.text.InputFilter.LengthFilter(range.last.toString().length))
        }
        val fieldBox = com.google.android.material.textfield.TextInputLayout(
            ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle,
        ).apply {
            hint = t("اكتب الرقم")
            helperText = t("من {0} إلى {1}", range.first, range.last)
            addView(field)
        }
        var syncing = false
        wheel.setOnValueChangedListener { _, _, v ->
            if (syncing) return@setOnValueChangedListener
            value = v
            syncing = true
            field.setText(v.toString())
            syncing = false
            onChange(v)
        }
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (syncing) return
                val typed = s?.toString()?.trim()?.toIntOrNull() ?: return
                val v = typed.coerceIn(range)
                syncing = true
                // Above the limit the box shows the limit; below it the user may still be typing
                // («1» on the way to «15»), so only the wheel moves to the smallest.
                if (typed > range.last) {
                    field.setText(v.toString())
                    field.setSelection(field.text?.length ?: 0)
                }
                wheel.value = v
                syncing = false
                value = v
                onChange(v)
            }
        })
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(wheel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(fieldBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f).apply {
                marginStart = dp(16)
            })
        }
    }

    /** A number of minutes in [range], picked on the wheel or typed; [describe] reads the choice aloud. */
    private fun pickMinutes(
        title: String,
        current: Int,
        range: IntRange,
        describe: (Int) -> String,
        onDone: (Int) -> Unit,
    ) {
        val ctx = requireContext()
        var value = current.coerceIn(range)
        val summary = TextView(ctx).apply {
            setTextAppearance(R.style.Text_BodyMedium)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(dp(24), dp(4), dp(24), 0)
            text = describe(value)
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(minutesPicker(value, range) { v -> value = v; summary.text = describe(v) })
            addView(summary)
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(t("حفظ")) { _, _ -> onDone(value) }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun reschedule() {
        if (!isAdded) return
        AlertScheduler.scheduleNext(requireContext())
        refresh()
    }

    // ---- sound picker with previews ----

    private var preview: MediaPlayer? = null
    private var previewButton: MaterialButton? = null

    override fun onPause() {
        super.onPause()
        stopPreview()
        // Left with a reminder's sheet still open: what was changed in it is planned now.
        if (reminderSheet?.isShowing == true) AlertScheduler.scheduleNext(requireContext())
    }

    private fun stopPreview() {
        preview?.runCatching { stop() }
        preview?.release()
        preview = null
        previewButton?.setIconResource(R.drawable.ic_play)
        previewButton = null
    }

    /** [stopMs]: stop there (a short adhan); -1 finds the point after the second takbir; null plays all. */
    private fun togglePreview(uri: Uri, button: MaterialButton, stopMs: Long? = null) {
        if (!isAdded) return
        val same = previewButton === button
        stopPreview()
        if (same) return
        runCatching {
            lateinit var p: MediaPlayer
            val app = requireContext().applicationContext
            // Prepared off the main thread: the button shows «stop» at once, the sound starts when ready.
            p = AdhanService.createAsync(requireContext(), uri, ready = {
                if (preview === p) {
                    p.setOnCompletionListener { stopPreview() }
                    p.start()
                    // Only once playing: asking a preparing player its position counts as an error.
                    if (stopMs != null) stopShortAt(app, uri, p, button, stopMs)
                }
            }, failed = {
                if (preview === p) {
                    stopPreview()
                    if (isAdded) main.toast(t("تعذّر تشغيل الصوت"))
                }
            })
            preview = p
            previewButton = button
            button.setIconResource(R.drawable.ic_stop)
        }.onFailure { main.toast(t("تعذّر تشغيل الصوت")) }
    }

    /** Stops the playing preview [p] at [stopMs] (-1: after the second takbir, found in the background). */
    private fun stopShortAt(app: android.content.Context, uri: Uri, p: MediaPlayer, button: MaterialButton, stopMs: Long) {
        thread {
            val at = stopMs.takeIf { it > 0 } ?: TakbirDetector.cutMs(app, uri) ?: return@thread
            button.post {
                if (preview !== p) return@post
                val left = at - runCatching { p.currentPosition.toLong() }.getOrDefault(0L)
                button.postDelayed({ if (preview === p) stopPreview() }, left.coerceAtLeast(0))
            }
        }
    }

    /** Where the short adhan stops: automatic, or a second chosen and tried here. */
    private fun chooseShortStop(slot: Int) {
        val ctx = requireContext()
        val uri = AlertPrefs.slotSoundUri(ctx, slot) ?: return
        val manual = AlertPrefs.shortStopSec(ctx, slot)
        var sec = manual.takeIf { it > 0 } ?: 10
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val label = TextView(ctx).apply { setTextAppearance(R.style.Text_TitleMedium) }
        fun show() { label.text = t("يتوقف بعد {0} ثانية من بدايته", sec) }
        show()
        box.addView(TextView(ctx).apply {
            text = t("إذا كمّل الأذان بعد «الله أكبر» الثانية أو وقف قبلها، حرّك المؤشر وجرّب حتى يقف في مكانه.")
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
        })
        box.addView(label)
        val slider = com.google.android.material.slider.Slider(ctx).apply {
            valueFrom = 2f
            valueTo = 45f
            stepSize = 1f
            value = sec.toFloat().coerceIn(2f, 45f)
            addOnChangeListener { _, v, fromUser -> if (fromUser) { sec = v.toInt(); show() } }
        }
        box.addView(slider)
        // Automatic so far: start from the point found in the sound (decoding takes a moment).
        if (manual == 0) thread {
            val found = TakbirDetector.cutMs(ctx.applicationContext, uri) ?: return@thread
            slider.post {
                sec = ((found + 500) / 1000L).toInt().coerceIn(2, 45)
                slider.value = sec.toFloat()
                show()
            }
        }
        val tryIt = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = t("جرّب")
            setIconResource(R.drawable.ic_play)
            setOnClickListener { togglePreview(uri, this, sec * 1000L) }
        }
        box.addView(tryIt)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(shortStopTitle(slot))
            .setView(box)
            .setPositiveButton(t("حفظ")) { _, _ -> AlertPrefs.setShortStopSec(ctx, slot, sec); refresh() }
            .setNeutralButton(t("تلقائي")) { _, _ -> AlertPrefs.setShortStopSec(ctx, slot, 0); refresh() }
            .setNegativeButton(t("إلغاء"), null)
            .setOnDismissListener { stopPreview() }
            .show()
    }

    /**
     * [libId] is set for an item of "my sounds", [builtinKey] for a bundled adhan;
     * [ADD] is the "add from phone" row. [lengthChoice] rows offer short / full.
     */
    private data class SoundOption(
        val type: Int,
        val label: String,
        val previewUri: Uri?,
        val libId: String? = null,
        val builtinKey: String? = null,
        val lengthChoice: Boolean = false,
        val section: String,
    )

    private fun chooseSound(slot: Int) {
        val ctx = requireContext()
        val currentType = AlertPrefs.sound(ctx, slot)
        val currentId = AlertPrefs.toneUri(ctx, slot)
        val currentBuiltin = AlertPrefs.builtin(ctx, slot).key
        val currentLength = AlertPrefs.adhanLength(ctx, slot)
        val adhans = t("الأذان")
        val mine = t("أصواتي")
        val other = t("أصوات أخرى")
        val options = buildList {
            if (slot != AlertPrefs.MAIN) add(SoundOption(AlertPrefs.SOUND_SAME, t("مثل باقي الصلوات"), null, section = ""))
            AlertPrefs.BUILTINS.forEach { b ->
                add(SoundOption(
                    AlertPrefs.SOUND_BUILTIN, b.label, AlertPrefs.builtinUri(ctx, b),
                    builtinKey = b.key, lengthChoice = b.whole, section = adhans,
                ))
            }
            add(SoundOption(AlertPrefs.SOUND_DEFAULT, t(AlertPrefs.CHIME_LABEL), AlertPrefs.chimeUri(ctx), section = adhans))
            AlertPrefs.library(ctx).forEach { s ->
                add(SoundOption(
                    AlertPrefs.SOUND_FILE, s.name, Uri.fromFile(AlertPrefs.libFile(ctx, s.id)),
                    libId = s.id, lengthChoice = true, section = mine,
                ))
            }
            add(SoundOption(ADD, t("إضافة أصوات من الجوال…"), null, section = mine))
            val tone = if (currentType == AlertPrefs.SOUND_TONE) currentId?.let(Uri::parse) else null
            add(SoundOption(AlertPrefs.SOUND_TONE, t("نغمة من الجوال…"), tone, section = other))
            add(SoundOption(AlertPrefs.SOUND_SILENT, t("بدون صوت (إشعار فقط)"), null, section = other))
        }
        fun isCurrent(o: SoundOption) = o.type == currentType && when (o.type) {
            AlertPrefs.SOUND_FILE -> o.libId == currentId
            AlertPrefs.SOUND_BUILTIN -> o.builtinKey == currentBuiltin
            else -> true
        }

        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        fun note(text: String, top: Int) = TextView(ctx).apply {
            this.text = text
            setTextAppearance(R.style.Text_BodySmall)
            setTextColor(ctx.getColor(R.color.on_surface_variant))
            setPadding(dp(24), dp(top), dp(24), 0)
        }
        list.addView(note(t("قصير: يتوقف بعد «الله أكبر» الثانية · كامل: الأذان كله"), 0))
        lateinit var dialog: androidx.appcompat.app.AlertDialog
        var section: String? = null
        options.forEach { o ->
            if (o.section != section) {
                section = o.section
                if (o.section.isNotEmpty()) {
                    list.addView(TextView(ctx).apply {
                        text = o.section
                        setTextAppearance(R.style.Text_LabelLarge)
                        setTextColor(ctx.getColor(R.color.primary))
                        setPadding(dp(24), dp(16), dp(24), dp(4))
                    })
                }
            }
            val row = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, list, false)
            row.findViewById<TextView>(R.id.label).text = o.label
            row.findViewById<View>(R.id.check).visibility = if (isCurrent(o)) View.VISIBLE else View.INVISIBLE
            val play = row.findViewById<MaterialButton>(R.id.play)
            if (o.previewUri == null) play.visibility = View.INVISIBLE
            // A complete adhan previews the way it is set to play: short stops after the takbirs.
            val shortPreview = o.lengthChoice && AlertPrefs.adhanLength(ctx, slot) == AlertPrefs.LENGTH_SHORT
            // The chosen sound uses its own stop point if one was set; the others the automatic one.
            val manualStop = if (isCurrent(o)) AlertPrefs.shortStopSec(ctx, slot) * 1000L else 0L
            play.setOnClickListener {
                o.previewUri?.let { togglePreview(it, play, if (shortPreview) manualStop.takeIf { s -> s > 0 } ?: -1L else null) }
            }
            if (o.lengthChoice) {
                val group = row.findViewById<ChoiceBar>(R.id.length)
                group.visibility = View.VISIBLE
                if (isCurrent(o)) {
                    group.check(if (currentLength == AlertPrefs.LENGTH_SHORT) R.id.lengthShort else R.id.lengthFull)
                }
                listOf(R.id.lengthShort to AlertPrefs.LENGTH_SHORT, R.id.lengthFull to AlertPrefs.LENGTH_FULL)
                    .forEach { (id, length) ->
                        row.findViewById<View>(id).setOnClickListener {
                            dialog.dismiss()
                            AlertPrefs.setAdhanLength(ctx, slot, length)
                            applySound(o, slot)
                        }
                    }
            }
            row.setOnClickListener {
                dialog.dismiss()
                applySound(o, slot)
            }
            // Long-press one of "my sounds" to delete it from the phone.
            o.libId?.let { id ->
                row.setOnLongClickListener {
                    MaterialAlertDialogBuilder(ctx)
                        .setTitle(t("حذف «{0}»؟", o.label))
                        .setMessage(t("يُحذف الصوت من التطبيق فقط."))
                        .setPositiveButton(t("حذف")) { _, _ ->
                            dialog.dismiss()
                            AlertPrefs.removeFromLibrary(ctx, id)
                            refresh()
                            chooseSound(slot)
                        }
                        .setNegativeButton(t("إلغاء"), null)
                        .show()
                    true
                }
            }
            list.addView(row)
        }
        if (AlertPrefs.library(ctx).isNotEmpty()) list.addView(note(t("اضغط مطولاً على صوت من أصواتك لحذفه"), 8))
        dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(if (slot != AlertPrefs.MAIN) t("صوت أذان {0}", PrayerRepo.name(slot, PrayerRepo.today(ctx))) else t("صوت الأذان"))
            .setView(ScrollView(ctx).apply { addView(list) })
            .setNegativeButton(t("إغلاق"), null)
            .setOnDismissListener { stopPreview() }
            .show()
    }

    private fun applySound(o: SoundOption, slot: Int) {
        if (!isAdded) return
        val ctx = requireContext()
        when (o.type) {
            AlertPrefs.SOUND_TONE -> main.pickTone(AlertPrefs.toneUri(ctx, slot)?.let(Uri::parse)) { uri, name ->
                if (uri != null) {
                    AlertPrefs.setSound(ctx, slot, o.type, uri.toString(), name)
                    reschedule()
                }
            }
            AlertPrefs.SOUND_FILE -> {
                AlertPrefs.setSound(ctx, slot, o.type, o.libId, o.label)
                reschedule()
            }
            AlertPrefs.SOUND_BUILTIN -> {
                AlertPrefs.setSound(ctx, slot, o.type, o.builtinKey, o.label)
                reschedule()
            }
            ADD -> main.pickAudioFiles { uris -> if (uris.isNotEmpty()) importAudio(uris, slot) }
            else -> {
                AlertPrefs.setSound(ctx, slot, o.type)
                reschedule()
            }
        }
    }

    /**
     * Copies the picked files into "my sounds" (each checked to play). With one file it is also
     * selected; with several, the picker reopens so the user can choose among them.
     */
    private val MAX_SOUND_BYTES = 40L * 1024 * 1024

    /** Copies [input] to [output]; throws as soon as more than [max] bytes come. */
    private fun copyAtMost(input: java.io.InputStream, output: java.io.OutputStream, max: Long) {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) return
            total += n
            require(total <= max) { "size" }
            output.write(buf, 0, n)
        }
    }

    /**
     * [forIqama]: added from the iqama's sound ([slot] = its prayer, -1 the general one): one file of 30 seconds or less becomes the
     * iqama's sound (a longer one stays in «أصواتي» for the adhan, and the user is told why).
     * [reminder]: added from prayer [reminder]'s reminder sound (-1 = the general one), the same
     * way; [after] then redraws that picker, which stays open.
     */
    private fun importAudio(
        uris: List<Uri>, slot: Int, forIqama: Boolean = false, reminder: Int? = null, after: (() -> Unit)? = null,
    ) {
        val short = forIqama || reminder != null
        val ctx = requireContext().applicationContext
        val activity = main
        activity.toast(if (uris.size == 1) t("جارٍ تجهيز الصوت…") else t("جارٍ إضافة {0} أصوات…", uris.size))
        thread {
            val added = mutableListOf<Pair<String, String>>()
            var failed = 0
            uris.forEachIndexed { n, uri ->
                val id = "${System.currentTimeMillis()}_${n}"
                val target = AlertPrefs.libFile(ctx, id)
                runCatching {
                    val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    // Stops as soon as the file passes 40 MB (the partial copy is deleted below).
                    ctx.contentResolver.openInputStream(uri)!!.use { input ->
                        target.outputStream().use { output -> copyAtMost(input, output, MAX_SOUND_BYTES) }
                    }
                    require(target.length() > 0) { "size" }
                    MediaPlayer().apply { setDataSource(target.path); prepare(); release() }  // must be playable
                    name?.substringBeforeLast('.') ?: t("صوت {0}", n + 1)
                }.onSuccess { added += id to it }.onFailure {
                    target.delete()
                    failed++
                }
            }
            // For the iqama or a reminder: whether each file is short enough (read here, off the main thread).
            val fits = if (short) added.associate { (id, _) -> id to AlertPrefs.fitsIqama(ctx, id) } else emptyMap()
            val iqamaFits = short && added.size == 1 && fits[added[0].first] == true
            activity.runOnUiThread {
                added.forEach { (id, name) -> AlertPrefs.addToLibrary(ctx, id, name) }
                fitsShort.putAll(fits)
                when {
                    added.isEmpty() -> activity.toast(t("الملف ما ينفع كصوت — جرّب ملف mp3"))
                    reminder != null && added.size == 1 && iqamaFits -> {
                        val (id, name) = added[0]
                        AlertPrefs.setReminderSound(ctx, AlertPrefs.REM_FILE, id, name, reminder)
                        activity.toast(t("تمت إضافة «{0}» واختياره", name))
                    }
                    reminder != null && added.size == 1 ->
                        activity.toast(t("أُضيف «{0}» لأصواتي، لكنه أطول من 30 ثانية فيبقى للأذان", added[0].second))
                    forIqama && added.size == 1 && iqamaFits -> {
                        val (id, name) = added[0]
                        AlertPrefs.setIqamaSound(ctx, AlertPrefs.IQ_FILE, id, name, slot)
                        activity.toast(t("تمت إضافة «{0}» واختياره", name))
                    }
                    forIqama && added.size == 1 ->
                        activity.toast(t("أُضيف «{0}» لأصواتي، لكنه أطول من 30 ثانية فيبقى للأذان", added[0].second))
                    added.size == 1 -> {
                        val (id, name) = added[0]
                        AlertPrefs.setSound(ctx, slot, AlertPrefs.SOUND_FILE, id, name)
                        activity.toast(t("تمت إضافة «{0}» واختياره", name))
                    }
                    else -> activity.toast(
                        t("تمت إضافة {0} أصوات", added.size) + if (failed > 0) t(" (تعذّر {0})", failed) else "",
                    )
                }
                if (isAdded) {
                    refresh()
                    when {
                        reminder != null -> after?.invoke()
                        forIqama -> chooseIqamaSound(slot)
                        added.size > 1 -> chooseSound(slot)
                    }
                }
            }
        }
    }

    /** A prayer's reminder sheet while open: its changes are saved at once, and planned when it closes. */
    private var reminderSheet: android.app.Dialog? = null

    /**
     * Everything about prayer [i]'s reminder on one sheet: on/off, how long before, its sound
     * (heard first with the play buttons), vibration, and a test.
     */
    private fun prayerReminder(i: Int) {
        val ctx = requireContext()
        val name = PrayerRepo.name(i, PrayerRepo.today(ctx))
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = L.direction
            setPadding(dp(20), dp(8), dp(20), dp(20))
        }
        fun heading(t: String) = TextView(ctx).apply {
            text = t
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
            setPadding(0, dp(16), 0, dp(8))
        }
        root.addView(TextView(ctx).apply {
            text = t("تذكير قبل {0}", name)
            setTextAppearance(R.style.Text_TitleLarge)
            setTextColor(ctx.getColor(R.color.on_surface))
        })
        val onSwitch = MaterialSwitch(ctx).apply {
            text = t("تفعيل التذكير")
            setTextAppearance(R.style.Text_BodyLarge)
            isChecked = AlertPrefs.reminderOn(ctx, i)
            setOnCheckedChangeListener { _, v -> AlertPrefs.setReminderOn(ctx, i, v) }
        }
        root.addView(onSwitch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)))

        root.addView(heading(t("قبل الأذان بـ")))
        // A wheel and a box to type in: any number of minutes up to three hours.
        root.addView(minutesPicker(AlertPrefs.reminderMinutes(ctx, i), 1..180) { v ->
            AlertPrefs.setReminderMinutes(ctx, i, v)
            if (!onSwitch.isChecked) onSwitch.isChecked = true
        }.apply { setPadding(0, 0, 0, 0) })
        root.addView(com.google.android.material.button.MaterialButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = t("استخدم هذه المدة لكل الصلوات")
            setOnClickListener {
                val m = AlertPrefs.reminderMinutes(ctx, i)
                (0..5).filter { it != PrayerCalculator.SUNRISE }.forEach { AlertPrefs.setReminderMinutes(ctx, it, m) }
                main.toast(t("كل الصلوات: قبل {0}", AlertPrefs.minutesText(m)))
            }
        })

        root.addView(heading(t("الصوت")))
        val soundBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(soundBox)
        fun refreshSounds() {
            soundBox.removeAllViews()
            soundRows(soundBox, i) { refreshSounds() }
        }
        refreshSounds()

        root.addView(MaterialSwitch(ctx).apply {
            text = t("الاهتزاز")
            setTextAppearance(R.style.Text_BodyLarge)
            isChecked = AlertPrefs.reminderVibrate(ctx, i)
            setOnCheckedChangeListener { _, v -> AlertPrefs.setReminderVibrate(ctx, i, v) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(8) })

        root.addView(com.google.android.material.button.MaterialButton(ctx).apply {
            text = t("جرّب تذكير {0}", name)
            setIconResource(R.drawable.ic_play)
            setOnClickListener {
                main.requestNotifications { granted ->
                    if (!granted) {
                        main.toast(t("لازم تسمح للتطبيق بالإشعارات"))
                        return@requestNotifications
                    }
                    val today = PrayerRepo.today(ctx)
                    val times = PrayerRepo.timesFor(ctx, today)
                    Notifier.reminder(ctx, i, times[i], test = true)
                }
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(12) })

        sheet.setContentView(androidx.core.widget.NestedScrollView(ctx).apply { addView(root) })
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        sheet.setOnDismissListener {
            reminderSheet = null
            stopPreview()
            if (isAdded) reschedule()
        }
        sheet.show()
        reminderSheet = sheet
    }

    /**
     * Sound choices for prayer [i] (-1 = the general sound) as rows with a play button; the
     * current one is ticked. [changed] redraws them after a pick.
     */
    private fun soundRows(box: LinearLayout, i: Int, changed: () -> Unit) {
        // The dialog's own context: it can outlive this screen (e.g. after switching tabs).
        val ctx = box.context
        val current = AlertPrefs.reminderSound(ctx, i)
        val own = i < 0 || AlertPrefs.hasOwnReminderSound(ctx, i)
        val options = buildList {
            if (i >= 0) add(AlertPrefs.REM_SAME to t("مثل صوت التذكير · {0}", AlertPrefs.reminderSoundLabel(ctx)))
            AlertPrefs.REMINDER_SOUNDS.forEach { add(it.key to it.label) }
        }
        options.forEach { (key, label0) ->
            val selected = if (key == AlertPrefs.REM_SAME) !own else own && current.key == key
            val label = if (key == AlertPrefs.REM_TONE && selected) AlertPrefs.soundLabel(current) else label0
            val row = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, box, false)
            row.findViewById<TextView>(R.id.label).text = label
            row.findViewById<View>(R.id.check).visibility = if (selected) View.VISIBLE else View.INVISIBLE
            val play = row.findViewById<MaterialButton>(R.id.play)
            val uri = when (key) {
                AlertPrefs.REM_SAME -> AlertPrefs.reminderSoundUri(ctx)
                AlertPrefs.REM_TONE -> if (selected) AlertPrefs.soundUri(ctx, current) else null
                else -> AlertPrefs.soundUri(ctx, AlertPrefs.Sound(key, null, null))
            }
            if (uri == null) play.visibility = View.INVISIBLE
            play.contentDescription = t("استمع إلى {0}", label)
            play.setOnClickListener { uri?.let { togglePreview(it, play) } }
            row.setOnClickListener {
                stopPreview()
                if (key == AlertPrefs.REM_TONE) {
                    main.pickTone(current.toneUri?.let(Uri::parse)) { picked, name ->
                        if (picked != null) {
                            AlertPrefs.setReminderSound(ctx, AlertPrefs.REM_TONE, picked.toString(), name, i)
                            changed()
                        }
                    }
                } else {
                    AlertPrefs.setReminderSound(ctx, key, i = i)
                    changed()
                }
            }
            box.addView(row)
        }
        fileRows(box, i, current, own, changed)
    }

    /** Whether each file of «أصواتي» is 30 seconds or less, once read (each file is opened). */
    private val fitsShort = HashMap<String, Boolean>()

    /**
     * «أصواتي» under prayer [i]'s reminder sounds, as in the iqama's picker: files of 30 seconds or
     * less can be the reminder (a notification sound plays to its end); longer ones say why not.
     */
    private fun fileRows(box: LinearLayout, i: Int, current: AlertPrefs.Sound, own: Boolean, changed: () -> Unit) {
        // The dialog's own context throughout: it can outlive this screen.
        val ctx = box.context
        val density = ctx.resources.displayMetrics.density
        fun px(v: Int) = (v * density).toInt()
        val library = AlertPrefs.library(ctx)
        box.addView(TextView(ctx).apply {
            text = t("أصواتي")
            setTextAppearance(R.style.Text_LabelLarge)
            setTextColor(ctx.getColor(R.color.primary))
            setPadding(px(24), px(16), px(24), px(4))
        })
        library.forEach { s ->
            // Its length is read in the background; until then the row waits («…»).
            val known = fitsShort[s.id]
            val fits = known == true
            val selected = own && current.key == AlertPrefs.REM_FILE && current.toneUri == s.id
            val row = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, box, false)
            row.findViewById<TextView>(R.id.label).text = when (known) {
                null -> s.name + " …"
                true -> s.name
                false -> s.name + "\n" + t("أطول من 30 ثانية: للأذان فقط")
            }
            row.findViewById<View>(R.id.check).visibility = if (selected) View.VISIBLE else View.INVISIBLE
            if (!fits) row.alpha = 0.6f
            val play = row.findViewById<MaterialButton>(R.id.play)
            val uri = Uri.fromFile(AlertPrefs.libFile(ctx, s.id))
            play.contentDescription = t("استمع إلى {0}", s.name)
            play.setOnClickListener { togglePreview(uri, play) }
            row.setOnClickListener {
                stopPreview()
                if (known == null) return@setOnClickListener
                if (!fits) {
                    android.widget.Toast.makeText(
                        ctx, t("صوت التذكير لازم يكون 30 ثانية أو أقل؛ هذا الملف يبقى للأذان"), android.widget.Toast.LENGTH_LONG,
                    ).show()
                    return@setOnClickListener
                }
                AlertPrefs.setReminderSound(ctx, AlertPrefs.REM_FILE, s.id, s.name, i)
                changed()
            }
            box.addView(row)
        }
        val add = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, box, false)
        add.findViewById<TextView>(R.id.label).text = t("إضافة صوت من الجوال…")
        add.findViewById<View>(R.id.check).visibility = View.INVISIBLE
        add.findViewById<View>(R.id.play).visibility = View.INVISIBLE
        add.setOnClickListener {
            stopPreview()
            // Adding needs this screen (its file picker); without it the row does nothing.
            if (!isAdded) return@setOnClickListener
            main.pickAudioFiles { uris ->
                if (uris.isNotEmpty() && isAdded) importAudio(uris, slot = AlertPrefs.MAIN, reminder = i) { if (box.isAttachedToWindow) changed() }
            }
        }
        box.addView(add)
        // Lengths not read yet: read off the main thread, then the rows are drawn again.
        val unknown = library.map { it.id }.filter { it !in fitsShort }
        if (unknown.isNotEmpty()) {
            val app = ctx.applicationContext
            thread {
                val read = unknown.associateWith { AlertPrefs.fitsIqama(app, it) }
                box.post {
                    fitsShort.putAll(read)
                    if (isAdded && box.isAttachedToWindow) changed()
                }
            }
        }
    }

    /** The general reminder sound, used by every prayer without its own. */
    private fun chooseReminderSound(i: Int) {
        val ctx = requireContext()
        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        fun fill() {
            list.removeAllViews()
            soundRows(list, i) { fill() }
        }
        fill()
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("صوت التذكير"))
            .setView(ScrollView(ctx).apply { addView(list) })
            .setPositiveButton(t("تم"), null)
            .setOnDismissListener {
                stopPreview()
                if (isAdded) refresh()
            }
            .show()
    }

    companion object {
        /** Not a sound type: the "add from phone" row in the picker. */
        private const val ADD = -1
    }

    private fun openNotificationSettings() {
        val ctx = requireContext()
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        }
        open(intent)
    }
}

internal const val OPEN_IQAMA_SETTINGS = "open_iqama_settings"
