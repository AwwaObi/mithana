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
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.time.Instant
import kotlin.concurrent.thread

/** Alerts tab: which prayers alert, how they sound, and a reminder before the adhan. */
class AlertsFragment : GroupedFragment() {
    override val screenTitle = t("التنبيهات")
    override val dense = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        parentFragmentManager.setFragmentResultListener(OPEN_IQAMA_SETTINGS, viewLifecycleOwner) { _, _ ->
            chooseIqamaTimes()
        }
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
        val hasScheduledAlerts = on || remOn || Nudges.anyOn(ctx)
        val approximate = allowed && !UpdateScheduler.canExact(ctx)

        // 1. What happens next, and anything that stops alerts from arriving on time.
        group(t("الحالة")) {
            row(
                R.drawable.ic_nav_times, t("التنبيه القادم"),
                if (hasScheduledAlerts) describeNext(approximate) else t("تنبيه الأذان"), chevron = !hasScheduledAlerts,
            ) {
                if (!hasScheduledAlerts) {
                    if (!AppPrefs.hasChosenLocation(ctx)) CityPicker.show(main, t("اختر مدينتك أولاً، ثم فعّل الأذان"))
                    else setEnabled(true) { AlertPrefs.setEnabled(ctx, it) }
                }
            }
            if ((on || remOn) && !allowed) {
                row(R.drawable.ic_bell_off, t("السماح بالإشعارات"), t("الإشعارات موقوفة للتطبيق، فلن يصلك شيء")) {
                    openNotificationSettings()
                }
            }
            if (hasScheduledAlerts && approximate) {
                row(R.drawable.ic_timer, t("السماح بالتنبيهات الدقيقة"), exactAlarmWarning()) { openExactAlarmSettings() }
            }
            if ((on || remOn) && allowed && UpdateScheduler.batteryRestricted(ctx)) {
                row(R.drawable.ic_battery, t("إيقاف تحسين البطارية"), t("قد يؤخّر الجوال الأذان أو يتخطاه لتوفير البطارية")) {
                    openBatterySettings()
                }
            }
        }

        group(t("قبل الأذان")) {
            switchRow(
                R.drawable.ic_bell_ring, t("التذكير قبل الأذان"), remOn && allowed,
                summary = if (remindersOn) t("يعمل حتى لو كان تنبيه الأذان موقوفاً") else t("تنبيه مبكر يذكّرك قبل الأذان"),
            ) { checked -> setEnabled(checked) { AlertPrefs.setRemindersEnabled(ctx, it) } }
            if (remindersOn) {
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

        // 4. Iqama: the delays are used everywhere (home screen, widgets); the alert is optional.
        val iqamaOn = AlertPrefs.iqamaAlert(ctx)
        // 2. The adhan: one switch; the rest shows only once it is on.
        group(t("الأذان")) {
            switchRow(
                R.drawable.ic_nav_alerts, t("تنبيه الأذان"), on && allowed,
                summary = t("يؤذّن عند دخول وقت كل صلاة"),
            ) { checked ->
                if (checked && !AppPrefs.hasChosenLocation(ctx)) {
                    refresh()
                    CityPicker.show(main, t("اختر مدينتك أولاً، ثم فعّل الأذان"))
                } else {
                    setEnabled(checked) { AlertPrefs.setEnabled(ctx, it) }
                }
            }
            if (adhanOn) {
                row(
                    R.drawable.ic_sparkle, t("دعاء بعد الأذان"),
                    t("بعد تنبيه الأذان بدقيقة · بدون صوت أو اهتزاز"), chevron = false,
                ) {}
                row(R.drawable.ic_list_check, t("الصلوات"), namesOf((0..5).filter { AlertPrefs.prayerOn(ctx, it) }, today)) {
                    chooseMany(t("الصلوات التي يؤذّن لها"), (0..5).toList(), { AlertPrefs.prayerOn(ctx, it) }) { i, v ->
                        AlertPrefs.setPrayerOn(ctx, i, v)
                    }
                }
                row(R.drawable.ic_music, t("صوت الأذان"), AlertPrefs.soundLabel(ctx, fajr = false)) { chooseSound(fajr = false) }
                row(R.drawable.ic_p_fajr, t("صوت أذان الفجر"), AlertPrefs.soundLabel(ctx, fajr = true)) { chooseSound(fajr = true) }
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
                    summary = t("المستوى {0}٪ · الاهتزاز · الوضع الصامت · توقف الأذان القصير", AlertPrefs.volume(ctx)),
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
                    for (fajr in listOf(false, true)) {
                        if (!AlertPrefs.hasLengthChoice(ctx, fajr) || AlertPrefs.adhanLength(ctx, fajr) != AlertPrefs.LENGTH_SHORT) continue
                        if (fajr && AlertPrefs.sound(ctx, true) == AlertPrefs.SOUND_SAME) continue
                        val stop = AlertPrefs.shortStopSec(ctx, fajr)
                        row(
                            R.drawable.ic_timer, if (fajr) t("توقف أذان الفجر القصير") else t("توقف الأذان القصير"),
                            if (stop == 0) t("تلقائي: بعد «الله أكبر» الثانية") else t("يدوي: بعد {0} ثانية من البداية", stop),
                        ) { chooseShortStop(fajr) }
                    }
                }
            }
        }

        // 3. Reminder before the adhan.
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
            if (adhanOn && iqamaOn) {
                row(R.drawable.ic_music, t("صوت الإقامة"), AlertPrefs.soundLabel(AlertPrefs.iqamaSound(ctx))) { chooseIqamaSound() }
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
                summary = if (silenceOn) t("من الأذان حتى بعد الإقامة بـ{0}", AlertPrefs.minutesText(after)) else t("يصمت من الأذان حتى بعد الإقامة، ثم يرجع كما كان"),
            ) {
                Silencer.setEnabled(ctx, it)
                reschedule()
            }
            if (silenceOn) {
                row(R.drawable.ic_timer, t("يرجع الصوت"), t("بعد الإقامة بـ{0}", AlertPrefs.minutesText(after))) { chooseSilenceAfter() }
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

        // In the notification shade all the time, for whoever wants it.
        group(t("شريط الإشعارات")) {
            switchRow(
                R.drawable.ic_timer, t("إشعار دائم بالوقت المتبقي"), Ongoing.on(ctx) && allowed,
                summary = t("عدّ تنازلي للصلاة القادمة، وللإقامة بعد الأذان"),
            ) { checked -> setEnabled(checked) { Ongoing.setOn(ctx, it) } }
            switchRow(
                R.drawable.ic_list_check, t("تذكير بتسجيل الصلاة"), PrayerCheck.on(ctx) && allowed,
                summary = t("بعد الأذان بنصف ساعة: هل صلّيت؟ مع زر لتسجيلها"),
            ) { checked -> setEnabled(checked) { PrayerCheck.setOn(ctx, it) } }
        }

        // 6. Adhkar and Friday reminders, each on its own.
        group(t("تذكيرات أخرى")) {
            listOf(Nudges.MORNING to PrayerCalculator.FAJR, Nudges.EVENING to PrayerCalculator.ASR).forEach { (kind, prayer) ->
                switchActionRow(
                    if (kind == Nudges.MORNING) R.drawable.ic_sun else R.drawable.ic_moon,
                    nudgeTitle(kind), Nudges.on(ctx, kind) && allowed,
                    t("بعد أذان {0} بـ{1}", PrayerRepo.name(prayer, today), AlertPrefs.minutesText(Nudges.minutes(ctx, kind))),
                    enabled = allowed,
                    onToggle = { Nudges.setOn(ctx, kind, it); reschedule() },
                    onClick = { chooseNudgeMinutes(kind, prayer) },
                )
            }
            switchActionRow(
                R.drawable.ic_p_sunrise, nudgeTitle(Nudges.WAKE), Nudges.on(ctx, Nudges.WAKE) && allowed,
                t("كل يوم الساعة {0}", wakeTimeText()),
                enabled = allowed,
                onToggle = { Nudges.setOn(ctx, Nudges.WAKE, it); reschedule() },
                onClick = { chooseWakeTime() },
            )
            listOf(
                Triple(Nudges.WIRD, PrayerCalculator.FAJR, R.drawable.ic_nav_quran),
                Triple(Nudges.DUHA, PrayerCalculator.SUNRISE, R.drawable.ic_p_sunrise),
                Triple(Nudges.WITR, PrayerCalculator.ISHA, R.drawable.ic_p_isha),
            ).forEach { (kind, prayer, icon) ->
                switchActionRow(
                    icon, nudgeTitle(kind), Nudges.on(ctx, kind) && allowed,
                    t("بعد {0} بـ{1}", PrayerRepo.name(prayer, today), AlertPrefs.minutesText(Nudges.minutes(ctx, kind))),
                    enabled = allowed,
                    onToggle = { Nudges.setOn(ctx, kind, it); reschedule() },
                    onClick = { chooseNudgeMinutes(kind, prayer) },
                )
            }
            switchRow(
                R.drawable.ic_event, nudgeTitle(Nudges.FAST), Nudges.on(ctx, Nudges.FAST) && allowed,
                t("ليلة عرفة وتاسوعاء وعاشوراء والأيام البيض والعشر وست شوال، بعد العشاء"), enabled = allowed,
            ) { Nudges.setOn(ctx, Nudges.FAST, it); reschedule() }
            switchRow(
                R.drawable.ic_event, nudgeTitle(Nudges.MON_THU), Nudges.on(ctx, Nudges.MON_THU) && allowed,
                t("ليلة كل اثنين وخميس، بعد العشاء"), enabled = allowed,
            ) { Nudges.setOn(ctx, Nudges.MON_THU, it); reschedule() }
            switchActionRow(
                R.drawable.ic_p_fajr, nudgeTitle(Nudges.SUHOOR), Nudges.on(ctx, Nudges.SUHOOR) && allowed,
                t("في رمضان، قبل الفجر بـ{0}", AlertPrefs.minutesText(Nudges.minutes(ctx, Nudges.SUHOOR))),
                enabled = allowed,
                onToggle = { Nudges.setOn(ctx, Nudges.SUHOOR, it); reschedule() },
                onClick = {
                    val presets = listOf(15, 30, 45, 60, 90)
                    choose(nudgeTitle(Nudges.SUHOOR), presets.map { t("قبل الفجر بـ{0}", AlertPrefs.minutesText(it)) },
                        presets.indexOf(Nudges.minutes(ctx, Nudges.SUHOOR)), always = true) {
                        Nudges.setMinutes(ctx, Nudges.SUHOOR, presets[it])
                        reschedule()
                    }
                },
            )
            switchRow(
                R.drawable.ic_p_maghrib, nudgeTitle(Nudges.IFTAR), Nudges.on(ctx, Nudges.IFTAR) && allowed,
                t("في رمضان، عند أذان المغرب"), enabled = allowed,
            ) { Nudges.setOn(ctx, Nudges.IFTAR, it); reschedule() }
            switchRow(
                R.drawable.ic_moon, nudgeTitle(Nudges.LAST_THIRD), Nudges.on(ctx, Nudges.LAST_THIRD) && allowed,
                t("عند بداية الثلث الأخير من الليل، لقيام الليل والدعاء"), enabled = allowed,
            ) { Nudges.setOn(ctx, Nudges.LAST_THIRD, it); reschedule() }
            switchRow(
                R.drawable.ic_nav_quran, nudgeTitle(Nudges.KAHF), Nudges.on(ctx, Nudges.KAHF) && allowed,
                t("صباح الجمعة بعد الشروق بساعة، مع الصلاة على النبي ﷺ"), enabled = allowed,
            ) { Nudges.setOn(ctx, Nudges.KAHF, it); reschedule() }
            switchRow(
                R.drawable.ic_hourglass, nudgeTitle(Nudges.FRIDAY_HOUR), Nudges.on(ctx, Nudges.FRIDAY_HOUR) && allowed,
                t("آخر ساعة قبل مغرب الجمعة، للدعاء"), enabled = allowed,
            ) { Nudges.setOn(ctx, Nudges.FRIDAY_HOUR, it); reschedule() }
        }

        footer(t("صوت الأذان يتبع مستوى صوت المنبّه في جوالك، وتوقفه بالضغط على الإشعار."))
    }

    private fun nudgeTitle(kind: Int) = when (kind) {
        Nudges.MORNING -> t("أذكار الصباح")
        Nudges.EVENING -> t("أذكار المساء")
        Nudges.KAHF -> t("سورة الكهف يوم الجمعة")
        Nudges.DUHA -> t("صلاة الضحى")
        Nudges.WITR -> t("الوتر")
        Nudges.WIRD -> t("ورد الختمة (إذا بدأت خطة ختمة)")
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

    private fun chooseWakeTime() {
        val ctx = requireContext()
        val m = Nudges.minutes(ctx, Nudges.WAKE)
        android.app.TimePickerDialog(ctx, { _, hour, minute ->
            Nudges.setMinutes(ctx, Nudges.WAKE, hour * 60 + minute)
            // Choosing a time means the reminder is wanted.
            if (Notifier.canNotify(ctx)) Nudges.setOn(ctx, Nudges.WAKE, true)
            reschedule()
        }, m / 60, m % 60, AppPrefs.use24h(ctx)).apply {
            setTitle(t("وقت أذكار الاستيقاظ"))
        }.show()
    }

    private fun chooseNudgeMinutes(kind: Int, prayer: Int) {
        val ctx = requireContext()
        val presets = if (kind == Nudges.WITR || kind == Nudges.DUHA) listOf(30, 60, 90, 120, 180) else listOf(10, 20, 30, 45, 60)
        val name = PrayerRepo.name(prayer, PrayerRepo.today(ctx))
        val labels = presets.map {
            if (prayer == PrayerCalculator.SUNRISE || kind == Nudges.WITR) t("بعد {0} بـ{1}", name, AlertPrefs.minutesText(it))
            else t("بعد أذان {0} بـ{1}", name, AlertPrefs.minutesText(it))
        }
        choose(nudgeTitle(kind), labels, presets.indexOf(Nudges.minutes(ctx, kind)), always = true) {
            Nudges.setMinutes(ctx, kind, presets[it])
            reschedule()
        }
    }

    /** "كل الصلوات", "لا شيء", or the names in order. */
    private fun namesOf(indices: List<Int>, day: java.time.LocalDate): String {
        val all = indices.filter { it != PrayerCalculator.SUNRISE }
        return when {
            indices.isEmpty() -> t("لا شيء — اضغط للاختيار")
            all.size == 5 && indices.size == all.size -> t("كل الصلوات")
            all.size == 5 -> t("كل الصلوات والشروق")
            else -> indices.joinToString("، ") { PrayerRepo.name(it, day) }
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

    /** The iqama's sound, each heard first with its play button. */
    private fun chooseIqamaSound() {
        val ctx = requireContext()
        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        fun fill() {
            list.removeAllViews()
            val current = AlertPrefs.iqamaSound(ctx)
            AlertPrefs.IQAMA_CHOICES.forEach { o ->
                val selected = current.key == o.key
                val label = if (o.key == AlertPrefs.REM_TONE && selected) AlertPrefs.soundLabel(current) else o.label
                val row = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, list, false)
                row.findViewById<TextView>(R.id.label).text = label
                row.findViewById<View>(R.id.check).visibility = if (selected) View.VISIBLE else View.INVISIBLE
                val play = row.findViewById<MaterialButton>(R.id.play)
                val uri = if (o.key == AlertPrefs.REM_TONE) {
                    if (selected) AlertPrefs.soundUri(ctx, current) else null
                } else {
                    AlertPrefs.soundUri(ctx, AlertPrefs.Sound(o.key, null, null))
                }
                if (uri == null) play.visibility = View.INVISIBLE
                play.contentDescription = t("استمع إلى {0}", label)
                play.setOnClickListener { uri?.let { togglePreview(it, play) } }
                row.setOnClickListener {
                    stopPreview()
                    if (o.key == AlertPrefs.REM_TONE) {
                        main.pickTone(current.toneUri?.let(Uri::parse)) { picked, name ->
                            if (picked != null) {
                                AlertPrefs.setIqamaSound(ctx, AlertPrefs.REM_TONE, picked.toString(), name)
                                fill()
                            }
                        }
                    } else {
                        AlertPrefs.setIqamaSound(ctx, o.key)
                        fill()
                    }
                }
                list.addView(row)
            }
        }
        fill()
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("صوت الإقامة"))
            .setView(ScrollView(ctx).apply { addView(list) })
            .setPositiveButton(t("تم"), null)
            .setOnDismissListener {
                stopPreview()
                if (isAdded) refresh()
            }
            .show()
    }

    private fun chooseSilenceAfter() {
        val ctx = requireContext()
        val presets = listOf(0, 5, 10, 15, 20, 30, 45)
        val labels = presets.map { if (it == 0) t("عند الإقامة مباشرة") else t("بعد الإقامة بـ{0}", AlertPrefs.minutesText(it)) }
        choose(t("يرجع الصوت"), labels, presets.indexOf(Silencer.afterIqama(ctx)), always = true) {
            Silencer.setAfterIqama(ctx, presets[it])
            reschedule()
        }
    }

    private fun chooseFridayMinutes() {
        val ctx = requireContext()
        val presets = listOf(30, 45, 60, 75, 90)
        val labels = presets.map { t("بعد أذان الجمعة بـ{0}", AlertPrefs.minutesText(it)) }
        choose(t("الجمعة"), labels, presets.indexOf(Silencer.fridayMinutes(ctx)), always = true) {
            Silencer.setFridayMinutes(ctx, presets[it])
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

    /** The iqama delay of prayer [i]: ready choices or any number of minutes. */
    private fun chooseIqama(i: Int, name: String) {
        val ctx = requireContext()
        val current = IqamaPrefs.minutes(ctx, i)
        val presets = listOf(5, 10, 15, 20, 25, 30, 40)
        val labels = presets.map { t("بعد {0}", AlertPrefs.minutesText(it)) + if (it == PrayerRepo.DEFAULT_IQAMA_MINUTES[i]) t(" (افتراضي)") else "" } + t("مدة أخرى…")
        choose(t("إقامة {0}", name), labels, presets.indexOf(current).takeIf { it >= 0 } ?: presets.size, always = true) { picked ->
            fun apply(v: Int) {
                IqamaPrefs.setMinutes(ctx, i, v)
                main.onSettingsChanged()  // home screen, widgets and alerts use it
                reschedule()
            }
            if (picked < presets.size) {
                apply(presets[picked])
            } else {
                val input = android.widget.EditText(ctx).apply {
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    setText(current.toString())
                    setSelectAllOnFocus(true)
                }
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(t("إقامة {0}", name))
                    .setMessage(t("كم دقيقة بعد الأذان؟ (من 1 إلى 90)"))
                    .setView(android.widget.FrameLayout(ctx).apply {
                        setPadding(dp(24), dp(8), dp(24), 0)
                        addView(input)
                    })
                    .setPositiveButton(t("حفظ")) { _, _ ->
                        val v = input.text.toString().trim().toIntOrNull()
                        if (v == null || v !in 1..90) main.toast(t("اكتب رقم من 1 إلى 90")) else apply(v)
                    }
                    .setNegativeButton(t("إلغاء"), null)
                    .show()
            }
        }
    }

    /** Turning a group on asks for the notification permission first. */
    private fun setEnabled(checked: Boolean, save: (Boolean) -> Unit) {
        if (!checked) {
            save(false)
            reschedule()
            return
        }
        main.requestNotifications { granted ->
            if (granted) {
                save(true)
                askExactAlarms()
            } else {
                main.toast(t("لازم تسمح للتطبيق بالإشعارات"))
                openNotificationSettings()
            }
            reschedule()
        }
    }

    /** Alerts on time need «exact alarms», which Android 14+ leaves to the user: asked once here. */
    private fun askExactAlarms() {
        val ctx = requireContext()
        if (UpdateScheduler.canExact(ctx)) return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(t("حتى يجي الأذان في وقته بالضبط"))
            .setMessage(exactAlarmWarning())
            .setPositiveButton(t("السماح")) { _, _ -> openExactAlarmSettings() }
            .setNegativeButton(t("لاحقاً"), null)
            .show()
    }

    private fun exactAlarmWarning() =
        t("قد تتأخر التنبيهات حتى ساعة في الظروف العادية، وقد يزيد التأخير مع توفير البطارية.")

    private fun openExactAlarmSettings() {
        open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${requireContext().packageName}")))
    }

    /** Ready choices plus any number of minutes; [current] -1 when several prayers differ. */
    private fun chooseReminder(title: String, current: Int, onPick: (Int) -> Unit) {
        val presets = listOf(5, 10, 15, 20, 30, 45, 60)
        val labels = presets.map { t("قبل {0}", AlertPrefs.minutesText(it)) } +
            (if (current > 0 && current !in presets) t("قبل {0} (مخصص)…", AlertPrefs.minutesText(current)) else t("وقت آخر…"))
        val selected = when {
            current < 0 -> -1
            current in presets -> presets.indexOf(current)
            else -> presets.size
        }
        choose(title, labels, selected, always = true) { picked ->
            if (picked < presets.size) {
                onPick(presets[picked])
                reschedule()
            } else {
                askMinutes(title, if (current > 0) current else 25) {
                    onPick(it)
                    reschedule()
                }
            }
        }
    }

    private fun askMinutes(title: String, start: Int, onDone: (Int) -> Unit) {
        val ctx = requireContext()
        val input = android.widget.EditText(ctx).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(start.toString())
            setSelectAllOnFocus(true)
            hint = t("عدد الدقائق")
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setMessage(t("كم دقيقة قبل الأذان؟ (من 1 إلى 180)"))
            .setView(android.widget.FrameLayout(ctx).apply {
                setPadding(dp(24), dp(8), dp(24), 0)
                addView(input)
            })
            .setPositiveButton(t("حفظ")) { _, _ ->
                val m = input.text.toString().trim().toIntOrNull()
                if (m == null || m !in 1..180) main.toast(t("اكتب رقم من 1 إلى 180"))
                else onDone(m)
            }
            .setNegativeButton(t("إلغاء"), null)
            .show()
    }

    private fun reschedule() {
        if (!isAdded) return
        AlertScheduler.scheduleNext(requireContext())
        refresh()
    }

    private fun describeNext(approximate: Boolean): String {
        val ctx = requireContext()
        val e = AlertScheduler.nextEvent(ctx) ?: return t("لا يوجد — فعّل صلاة واحدة على الأقل")

        val zone = AppPrefs.location(ctx).zoneId
        val day = Instant.ofEpochMilli(e.at).atZone(zone).toLocalDate()
        val name = if (e.index >= 0) PrayerRepo.name(e.index, day) else ""
        val what = when {
            e.nudge != 0 -> nudgeTitle(e.nudge)
            e.silence == AlertScheduler.SILENCE_ON -> t("تصميت الجوال لصلاة {0}", name)
            e.silence == AlertScheduler.SILENCE_OFF -> t("رجوع الصوت بعد {0}", name)
            e.iqama -> t("إقامة {0}", name)
            e.reminder -> t("تذكير {0}", name)
            e.index == PrayerCalculator.SUNRISE -> t("الشروق")
            else -> t("أذان {0}", name)
        }
        val whenTxt = (if (day != PrayerRepo.today(ctx)) t("غداً ") else "") + PrayerRepo.formatTime(ctx, e.at, true)
        val scheduledTime = if (approximate) t("{0} (وقت تقريبي)", whenTxt) else whenTxt
        return "$what · $scheduledTime"
    }

    // ---- sound picker with previews ----

    private var preview: MediaPlayer? = null
    private var previewButton: MaterialButton? = null

    override fun onPause() {
        super.onPause()
        stopPreview()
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
            val p = AdhanService.create(requireContext(), uri).apply {
                setOnCompletionListener { stopPreview() }
                start()
            }
            preview = p
            previewButton = button
            button.setIconResource(R.drawable.ic_stop)
            if (stopMs != null) {
                val app = requireContext().applicationContext
                thread {
                    val at = stopMs.takeIf { it > 0 } ?: TakbirDetector.cutMs(app, uri) ?: return@thread
                    button.post {
                        if (preview !== p) return@post
                        val left = at - runCatching { p.currentPosition.toLong() }.getOrDefault(0L)
                        button.postDelayed({ if (preview === p) stopPreview() }, left.coerceAtLeast(0))
                    }
                }
            }
        }.onFailure { main.toast(t("تعذّر تشغيل الصوت")) }
    }

    /** Where the short adhan stops: automatic, or a second chosen and tried here. */
    private fun chooseShortStop(fajr: Boolean) {
        val ctx = requireContext()
        val uri = AlertPrefs.soundUriFor(ctx, if (fajr) PrayerCalculator.FAJR else PrayerCalculator.DHUHR) ?: return
        val manual = AlertPrefs.shortStopSec(ctx, fajr)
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
            .setTitle(if (fajr) t("توقف أذان الفجر القصير") else t("توقف الأذان القصير"))
            .setView(box)
            .setPositiveButton(t("حفظ")) { _, _ -> AlertPrefs.setShortStopSec(ctx, fajr, sec); refresh() }
            .setNeutralButton(t("تلقائي")) { _, _ -> AlertPrefs.setShortStopSec(ctx, fajr, 0); refresh() }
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

    private fun chooseSound(fajr: Boolean) {
        val ctx = requireContext()
        val currentType = AlertPrefs.sound(ctx, fajr)
        val currentId = AlertPrefs.toneUri(ctx, fajr)
        val currentBuiltin = AlertPrefs.builtin(ctx, fajr).key
        val currentLength = AlertPrefs.adhanLength(ctx, fajr)
        val adhans = t("الأذان")
        val mine = t("أصواتي")
        val other = t("أصوات أخرى")
        val options = buildList {
            if (fajr) add(SoundOption(AlertPrefs.SOUND_SAME, t("مثل باقي الصلوات"), null, section = ""))
            AlertPrefs.BUILTINS.forEach { b ->
                add(SoundOption(
                    AlertPrefs.SOUND_BUILTIN, b.label, AlertPrefs.builtinUri(ctx, b),
                    builtinKey = b.key, lengthChoice = b.whole, section = adhans,
                ))
            }
            add(SoundOption(AlertPrefs.SOUND_DEFAULT, AlertPrefs.CHIME_LABEL, AlertPrefs.chimeUri(ctx), section = adhans))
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
                        setPadding(dp(24), dp(18), dp(24), dp(2))
                    })
                }
            }
            val row = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_sound, list, false)
            row.findViewById<TextView>(R.id.label).text = o.label
            row.findViewById<View>(R.id.check).visibility = if (isCurrent(o)) View.VISIBLE else View.INVISIBLE
            val play = row.findViewById<MaterialButton>(R.id.play)
            if (o.previewUri == null) play.visibility = View.INVISIBLE
            // A complete adhan previews the way it is set to play: short stops after the takbirs.
            val shortPreview = o.lengthChoice && AlertPrefs.adhanLength(ctx, fajr) == AlertPrefs.LENGTH_SHORT
            // The chosen sound uses its own stop point if one was set; the others the automatic one.
            val manualStop = if (isCurrent(o)) AlertPrefs.shortStopSec(ctx, fajr) * 1000L else 0L
            play.setOnClickListener {
                o.previewUri?.let { togglePreview(it, play, if (shortPreview) manualStop.takeIf { s -> s > 0 } ?: -1L else null) }
            }
            if (o.lengthChoice) {
                val group = row.findViewById<MaterialButtonToggleGroup>(R.id.length)
                group.visibility = View.VISIBLE
                if (isCurrent(o)) {
                    group.check(if (currentLength == AlertPrefs.LENGTH_SHORT) R.id.lengthShort else R.id.lengthFull)
                }
                listOf(R.id.lengthShort to AlertPrefs.LENGTH_SHORT, R.id.lengthFull to AlertPrefs.LENGTH_FULL)
                    .forEach { (id, length) ->
                        row.findViewById<View>(id).setOnClickListener {
                            dialog.dismiss()
                            AlertPrefs.setAdhanLength(ctx, fajr, length)
                            applySound(o, fajr)
                        }
                    }
            }
            row.setOnClickListener {
                dialog.dismiss()
                applySound(o, fajr)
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
                            chooseSound(fajr)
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
            .setTitle(if (fajr) t("صوت أذان الفجر") else t("صوت الأذان"))
            .setView(ScrollView(ctx).apply { addView(list) })
            .setNegativeButton(t("إغلاق"), null)
            .setOnDismissListener { stopPreview() }
            .show()
    }

    private fun applySound(o: SoundOption, fajr: Boolean) {
        if (!isAdded) return
        val ctx = requireContext()
        when (o.type) {
            AlertPrefs.SOUND_TONE -> main.pickTone(AlertPrefs.toneUri(ctx, fajr)?.let(Uri::parse)) { uri, name ->
                if (uri != null) {
                    AlertPrefs.setSound(ctx, fajr, o.type, uri.toString(), name)
                    refresh()
                }
            }
            AlertPrefs.SOUND_FILE -> {
                AlertPrefs.setSound(ctx, fajr, o.type, o.libId, o.label)
                refresh()
            }
            AlertPrefs.SOUND_BUILTIN -> {
                AlertPrefs.setSound(ctx, fajr, o.type, o.builtinKey, o.label)
                refresh()
            }
            ADD -> main.pickAudioFiles { uris -> if (uris.isNotEmpty()) importAudio(uris, fajr) }
            else -> {
                AlertPrefs.setSound(ctx, fajr, o.type)
                refresh()
            }
        }
    }

    /**
     * Copies the picked files into "my sounds" (each checked to play). With one file it is also
     * selected; with several, the picker reopens so the user can choose among them.
     */
    private fun importAudio(uris: List<Uri>, fajr: Boolean) {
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
                    ctx.contentResolver.openInputStream(uri)!!.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    require(target.length() in 1..40L * 1024 * 1024) { "size" }
                    MediaPlayer().apply { setDataSource(target.path); prepare(); release() }  // must be playable
                    name?.substringBeforeLast('.') ?: t("صوت {0}", n + 1)
                }.onSuccess { added += id to it }.onFailure {
                    target.delete()
                    failed++
                }
            }
            activity.runOnUiThread {
                added.forEach { (id, name) -> AlertPrefs.addToLibrary(ctx, id, name) }
                when {
                    added.isEmpty() -> activity.toast(t("الملف ما ينفع كصوت — جرّب ملف mp3"))
                    added.size == 1 -> {
                        val (id, name) = added[0]
                        AlertPrefs.setSound(ctx, fajr, AlertPrefs.SOUND_FILE, id, name)
                        activity.toast(t("تمت إضافة «{0}» واختياره", name))
                    }
                    else -> activity.toast(
                        t("تمت إضافة {0} أصوات", added.size) + if (failed > 0) t(" (تعذّر {0})", failed) else "",
                    )
                }
                if (isAdded) {
                    refresh()
                    if (added.size > 1) chooseSound(fajr)
                }
            }
        }
    }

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
            setPadding(0, dp(18), 0, dp(6))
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
        val presets = listOf(5, 10, 15, 20, 30, 45, 60)
        val chips = com.google.android.material.chip.ChipGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        fun refreshChips() {
            chips.removeAllViews()
            val m = AlertPrefs.reminderMinutes(ctx, i)
            val values = (presets + m).distinct().sorted()
            values.forEach { v ->
                chips.addView((layoutInflater.inflate(R.layout.item_choice_chip, chips, false) as com.google.android.material.chip.Chip).apply {
                    id = View.generateViewId()
                    text = AlertPrefs.minutesText(v)
                    isCheckable = true
                    isChecked = v == m
                    setOnClickListener {
                        AlertPrefs.setReminderMinutes(ctx, i, v)
                        onSwitch.isChecked = true
                    }
                })
            }
            chips.addView(com.google.android.material.chip.Chip(ctx).apply {
                text = t("مدة أخرى…")
                setOnClickListener {
                    askMinutes(t("تذكير قبل {0}", name), AlertPrefs.reminderMinutes(ctx, i)) { v ->
                        AlertPrefs.setReminderMinutes(ctx, i, v)
                        onSwitch.isChecked = true
                        refreshChips()
                    }
                }
            })
        }
        refreshChips()
        root.addView(chips)
        root.addView(com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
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
            stopPreview()
            if (isAdded) reschedule()
        }
        sheet.show()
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
