package com.adhan.widget

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** What the user chose for adhan alerts. */
object AlertPrefs {
    const val SOUND_DEFAULT = 0   // the app's soft single chime ("notification sound")
    const val SOUND_TONE = 1      // a ringtone / notification tone picked on the phone
    const val SOUND_FILE = 2      // an audio file on the phone, copied into the app's private storage
    const val SOUND_SILENT = 3    // notification only
    const val SOUND_SAME = 4      // Fajr only: same as the other prayers
    const val SOUND_BUILTIN = 5   // one of the adhans shipped with the app ([BUILTINS] key in uri_)

    const val CHIME_LABEL = "صوت الإشعار"

    /** An adhan recording bundled in res/raw; [whole] = a complete adhan, so it can be played short or full. */
    data class Builtin(val key: String, val label: String, val res: Int, val whole: Boolean = true)

    // Recordings supplied by the app's owner for personal use; remove before any public release.
    val BUILTINS = listOf(
        Builtin("makkah", t("أذان الحرم المكي"), R.raw.adhan_makkah),
        Builtin("madina", t("أذان المسجد النبوي"), R.raw.adhan_madina),
        Builtin("aqsa", t("أذان المسجد الأقصى"), R.raw.adhan_aqsa),
        Builtin("afasy", t("مشاري العفاسي"), R.raw.adhan_afasy),
        Builtin("abdelbaset", t("عبد الباسط عبد الصمد"), R.raw.adhan_abdelbaset),
        Builtin("minshawi", t("محمد صديق المنشاوي"), R.raw.adhan_minshawi),
        Builtin("maghribi", t("الأذان المغربي"), R.raw.adhan_maghribi),
        Builtin("takbir", t("تكبيرة واحدة"), R.raw.adhan_takbir, whole = false),
    )

    fun builtinUri(ctx: Context, b: Builtin): Uri = Uri.parse("android.resource://${ctx.packageName}/${b.res}")

    /** The bundled adhan chosen for this slot (none stored yet: the Makkah adhan). */
    fun builtin(ctx: Context, slot: Int) = BUILTINS.firstOrNull { it.key == toneUri(ctx, slot) } ?: BUILTINS[0]

    /** One soft bell strike synthesised for the app (see art/make_tones.py). */
    fun chimeUri(ctx: Context): Uri = Uri.parse("android.resource://${ctx.packageName}/${R.raw.chime_soft}")

    private fun sp(ctx: Context) = ctx.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = sp(ctx).getBoolean("enabled", false)
    fun setEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("enabled", v).apply()

    /** Sunrise is off by default: it is not a prayer. */
    fun prayerOn(ctx: Context, i: Int) = sp(ctx).getBoolean("p$i", i != PrayerCalculator.SUNRISE)
    fun setPrayerOn(ctx: Context, i: Int, v: Boolean) = sp(ctx).edit().putBoolean("p$i", v).apply()

    // ---- Reminder before the adhan: its own switch, per prayer, with its own sound ----

    /** Minutes stored before 2.7, where 0 meant "no reminder" (and before 2.4 one value covered all). */
    private fun legacyMinutes(ctx: Context, i: Int) = sp(ctx).getInt("reminder_$i", sp(ctx).getInt("reminder", 0))

    /** All reminders on or off. Before 2.7 reminders only came with the adhan alert switched on. */
    fun remindersEnabled(ctx: Context) = sp(ctx).getBoolean(
        "rem_enabled",
        enabled(ctx) && (0..5).any { it != PrayerCalculator.SUNRISE && legacyMinutes(ctx, it) > 0 },
    )
    fun setRemindersEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("rem_enabled", v).apply()

    /** Reminder for prayer [i] on or off; its minutes are kept while it is off. */
    fun reminderOn(ctx: Context, i: Int) =
        i != PrayerCalculator.SUNRISE && sp(ctx).getBoolean("rem_on_$i", legacyMinutes(ctx, i) > 0)
    fun setReminderOn(ctx: Context, i: Int, v: Boolean) = sp(ctx).edit().putBoolean("rem_on_$i", v).apply()

    const val DEFAULT_REMINDER_MINUTES = 10

    /** Minutes before prayer [i]'s adhan (always > 0). */
    fun reminderMinutes(ctx: Context, i: Int) = legacyMinutes(ctx, i).takeIf { it > 0 } ?: DEFAULT_REMINDER_MINUTES
    fun setReminderMinutes(ctx: Context, i: Int, v: Int) {
        require(v > 0)
        // Choosing a time for a prayer also switches its reminder on.
        sp(ctx).edit().putInt("reminder_$i", v).putBoolean("rem_on_$i", true).apply()
    }

    /** Sounds for the reminder: [key] is stored, [res] is a sound shipped with the app. */
    data class ReminderSound(val key: String, val label: String, val res: Int? = null)

    const val REM_CHIME = "chime"
    const val REM_TAKBIR = "takbir"
    const val REM_SYSTEM = "system"
    const val REM_TONE = "tone"
    const val REM_SILENT = "silent"

    val REMINDER_SOUNDS = listOf(
        ReminderSound(REM_CHIME, t("جرس هادئ (صوت التطبيق)"), R.raw.chime_soft),
        ReminderSound(REM_TAKBIR, t("تكبيرة «الله أكبر»"), R.raw.adhan_takbir),
        ReminderSound(REM_SYSTEM, t("صوت إشعارات الجوال")),
        ReminderSound(REM_TONE, t("نغمة من الجوال…")),
        ReminderSound(REM_SILENT, t("بدون صوت (إشعار فقط)")),
    )

    /** Per prayer: use the general reminder sound. */
    const val REM_SAME = "same"

    /** A reminder sound with its picked phone tone, if any. */
    data class Sound(val key: String, val toneUri: String?, val toneName: String?)

    private fun keyFor(i: Int, name: String) = if (i < 0) name else "${name}_${i}"

    /**
     * The sound set for prayer [i] (-1 = the general one). A prayer left on [REM_SAME] uses the
     * general sound; a phone tone that was never picked falls back to the chime.
     */
    fun reminderSound(ctx: Context, i: Int = -1): Sound {
        val own = sp(ctx).getString(keyFor(i, "rem_sound"), if (i < 0) REM_CHIME else REM_SAME) ?: REM_SAME
        if (i >= 0 && own == REM_SAME) return reminderSound(ctx, -1)
        val tone = sp(ctx).getString(keyFor(i, "rem_tone"), null)
        if (own == REM_TONE && tone == null) return Sound(REM_CHIME, null, null)
        // A file removed from «أصواتي» (or left on the old phone by a restore): the chime.
        if (own == REM_FILE && (tone == null || !libFile(ctx, tone).exists())) return Sound(REM_CHIME, null, null)
        return Sound(own, tone, sp(ctx).getString(keyFor(i, "rem_tone_name"), null))
    }

    /** Whether prayer [i] has a sound of its own (not the general one). */
    fun hasOwnReminderSound(ctx: Context, i: Int) = sp(ctx).getString("rem_sound_$i", REM_SAME) != REM_SAME

    fun setReminderSound(ctx: Context, key: String, toneUri: String? = null, toneName: String? = null, i: Int = -1) {
        val e = sp(ctx).edit().putString(keyFor(i, "rem_sound"), key)
        if (key == REM_TONE || key == REM_FILE) e.putString(keyFor(i, "rem_tone"), toneUri).putString(keyFor(i, "rem_tone_name"), toneName)
        e.apply()
    }

    fun soundLabel(s: Sound): String = when (s.key) {
        REM_TONE -> t("نغمة: ") + (s.toneName ?: t("من الجوال"))
        IQ_FILE -> s.toneName ?: t("صوت من الجوال")
        else -> (IQAMA_SOUNDS + REMINDER_SOUNDS).firstOrNull { it.key == s.key }?.label ?: REMINDER_SOUNDS[0].label
    }

    fun reminderSoundLabel(ctx: Context, i: Int = -1) = soundLabel(reminderSound(ctx, i))

    /** What [s] plays, or null for none. */
    fun soundUri(ctx: Context, s: Sound): Uri? = when (s.key) {
        REM_SILENT -> null
        REM_SYSTEM -> android.provider.Settings.System.DEFAULT_NOTIFICATION_URI
        REM_TONE -> s.toneUri?.let(Uri::parse)
        IQ_FILE -> s.toneUri?.let { fileSoundUri(ctx, it) }
        else -> ((REMINDER_SOUNDS + IQAMA_SOUNDS).firstOrNull { it.key == s.key }?.res ?: R.raw.chime_soft)
            .let { Uri.parse("android.resource://${ctx.packageName}/${it}") }
    }

    fun reminderSoundUri(ctx: Context, i: Int = -1): Uri? = soundUri(ctx, reminderSound(ctx, i))

    /** Vibration with prayer [i]'s reminder. */
    fun reminderVibrate(ctx: Context, i: Int) = sp(ctx).getBoolean("rem_vib_$i", true)
    fun setReminderVibrate(ctx: Context, i: Int, v: Boolean) = sp(ctx).edit().putBoolean("rem_vib_$i", v).apply()

    /** "10 دقائق", "ساعة", "ساعة و15 دقيقة"… */
    fun minutesText(m: Int): String {
        fun mins(n: Int) = when {
            n == 1 -> t("دقيقة")
            n == 2 -> t("دقيقتين")
            n in 3..10 -> t("{0} دقائق", n)
            else -> t("{0} دقيقة", n)
        }
        if (m < 60) return mins(m)
        val h = m / 60
        val hours = when (h) {
            1 -> t("ساعة")
            2 -> t("ساعتين")
            in 3..10 -> t("{0} ساعات", h)
            else -> t("{0} ساعة", h)
        }
        return if (m % 60 == 0) hours else t("{0} و{1}", hours, mins(m % 60))
    }

    /** A short alert at iqama time (official Saudi iqama delays). */
    fun iqamaAlert(ctx: Context) = sp(ctx).getBoolean("iqama", false)
    fun setIqamaAlert(ctx: Context, v: Boolean) {
        val p = sp(ctx)
        val e = p.edit().putBoolean("iqama", v)
        // First use: the two bells, kept now, as «iqama» without a sound means an install from before 1.1 ([iqamaSound]).
        if (!p.contains("iqama") && !p.contains("iq_sound")) e.putString("iq_sound", IQ_BELLS)
        e.apply()
    }

    // ---- The iqama's own sound: tones made for it (art/make_iqama_tones.py) or the reminder ones ----

    const val IQ_BELLS = "iq_bells"
    const val IQ_GONG = "iq_gong"
    const val IQ_RISE = "iq_rise"

    val IQAMA_SOUNDS = listOf(
        ReminderSound(IQ_BELLS, t("جرسان (صوت التطبيق)"), R.raw.iqama_bells),
        ReminderSound(IQ_GONG, t("نغمة عميقة هادئة"), R.raw.iqama_gong),
        ReminderSound(IQ_RISE, t("ثلاث نغمات صاعدة"), R.raw.iqama_rise),
    )

    /** Everything the iqama can sound like, in the order the picker shows. */
    val IQAMA_CHOICES get() = IQAMA_SOUNDS + REMINDER_SOUNDS

    /**
     * A file from «أصواتي» (the same list as the adhan's): its id is kept as the tone, its name as
     * the tone's name. Only files of [IQAMA_MAX_MS] or less, as it sounds as a notification,
     * which plays to its end and no button stops.
     */
    const val IQ_FILE = "iq_file"
    const val IQAMA_MAX_MS = 30_000L

    /**
     * The reminder's file from «أصواتي»: the same kind of sound as [IQ_FILE] (same stored key, so
     * labels and links are shared), with the same 30-second limit for the same reason.
     */
    const val REM_FILE = IQ_FILE

    /**
     * How long a file of «أصواتي» plays, in ms (0 when it can't be read): from its tags, else
     * as the player measures it (some short clips, OGG or AMR, carry no length in their tags).
     */
    fun durationMs(ctx: Context, id: String): Long {
        val path = libFile(ctx, id).path
        val tagged = runCatching {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(path)
                r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                r.release()
            }
        }.getOrDefault(0L)
        if (tagged > 0L) return tagged
        return runCatching {
            val p = android.media.MediaPlayer()
            try {
                p.setDataSource(path)
                p.prepare()
                p.duration.toLong().coerceAtLeast(0L)
            } finally {
                p.release()
            }
        }.getOrDefault(0L)
    }

    /** Whether file [id] of «أصواتي» is short enough for the iqama (half a second of leeway). */
    fun fitsIqama(ctx: Context, id: String): Boolean = durationMs(ctx, id).let { it in 1..IQAMA_MAX_MS + 500 }

    /** Before 1.1 the iqama always used the chime; new installs start with the two bells. */
    /**
     * The iqama sound for prayer [i] (-1 = the general one). A prayer left on [REM_SAME] uses the
     * general sound, as the reminder's do.
     */
    fun iqamaSound(ctx: Context, i: Int = -1): Sound {
        val general = sp(ctx).getString("iq_sound", null) ?: if (sp(ctx).contains("iqama")) REM_CHIME else IQ_BELLS
        val key = if (i < 0) general else sp(ctx).getString("iq_sound_$i", REM_SAME) ?: REM_SAME
        if (i >= 0 && key == REM_SAME) return iqamaSound(ctx, -1)
        val tone = sp(ctx).getString(keyFor(i, "iq_tone"), null)
        if (key == REM_TONE && tone == null) return Sound(IQ_BELLS, null, null)
        // A file removed from «أصواتي» (or left on the old phone by a restore): the two bells.
        if (key == IQ_FILE && (tone == null || !libFile(ctx, tone).exists())) return Sound(IQ_BELLS, null, null)
        return Sound(key, tone, sp(ctx).getString(keyFor(i, "iq_tone_name"), null))
    }

    /** Whether prayer [i] has an iqama sound of its own (not the general one). */
    fun hasOwnIqamaSound(ctx: Context, i: Int) = sp(ctx).getString("iq_sound_$i", REM_SAME) != REM_SAME

    fun setIqamaSound(ctx: Context, key: String, toneUri: String? = null, toneName: String? = null, i: Int = -1) {
        val e = sp(ctx).edit().putString(keyFor(i, "iq_sound"), key)
        if (key == REM_TONE || key == IQ_FILE) e.putString(keyFor(i, "iq_tone"), toneUri).putString(keyFor(i, "iq_tone_name"), toneName)
        e.apply()
    }

    /**
     * A file of «أصواتي» as a link the notification system may read (its channel plays it, not
     * this app): handed out by the app's FileProvider and opened to the system UI.
     */
    fun fileSoundUri(ctx: Context, id: String): Uri? {
        val file = libFile(ctx, id).takeIf { it.exists() } ?: return null
        val uri = runCatching { androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file) }.getOrNull() ?: return null
        for (pkg in listOf("com.android.systemui", "android")) {
            runCatching { ctx.grantUriPermission(pkg, uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        return uri
    }

    fun iqamaSoundUri(ctx: Context, i: Int = -1): Uri? = soundUri(ctx, iqamaSound(ctx, i))

    fun iqamaVibrate(ctx: Context) = sp(ctx).getBoolean("iq_vib", true)
    fun setIqamaVibrate(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("iq_vib", v).apply()

    /** The dua after the adhan: on or off, and when: 0 = as soon as the adhan ends, else minutes after it began. */
    fun duaOn(ctx: Context) = sp(ctx).getBoolean("dua_on", true)
    fun setDuaOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("dua_on", v).apply()
    fun duaMinutes(ctx: Context) = sp(ctx).getInt("dua_minutes", 1).coerceIn(0, 30)
    fun setDuaMinutes(ctx: Context, v: Int) = sp(ctx).edit().putInt("dua_minutes", v.coerceIn(0, 30)).apply()

    /** The prayer whose dua waits for its adhan to end (-1: none), and that adhan's time (its session). */
    fun duaPending(ctx: Context) = sp(ctx).getInt("dua_pending", -1)
    fun duaPendingAt(ctx: Context) = sp(ctx).getLong("dua_pending_at", 0L)
    fun setDuaPending(ctx: Context, index: Int, prayerAt: Long = 0L) =
        sp(ctx).edit().putInt("dua_pending", index).putLong("dua_pending_at", if (index < 0) 0L else prayerAt).apply()

    /** Whether prayer [index]'s dua may show now: checked again on every path, right before it is sent. */
    fun duaAllowed(ctx: Context, index: Int) =
        index in 0..5 && index != PrayerCalculator.SUNRISE && duaOn(ctx) && enabled(ctx) && prayerOn(ctx, index)

    /** Events already delivered ([AlertPlan.key]), so a repeated or re-planned alarm doesn't repeat them. */
    fun delivered(ctx: Context): Set<String> = sp(ctx).getStringSet("delivered", null)?.toSet().orEmpty()
    @SuppressLint("ApplySharedPref")  // on disk before the alerts go out, in case the process dies
    fun setDelivered(ctx: Context, keys: Set<String>) { sp(ctx).edit().putStringSet("delivered", keys).commit() }

    /** When the app's city last really changed (ms): an adhan given before that was another city's. */
    fun placeChangedAt(ctx: Context) = sp(ctx).getLong("place_changed_at", 0L)
    fun setPlaceChanged(ctx: Context, at: Long = System.currentTimeMillis()) =
        sp(ctx).edit().putLong("place_changed_at", at).apply()

    /** Whether exact alarms were allowed when the alarm set now was planned ([AlertScheduler.checkPlanned]). */
    fun plannedExact(ctx: Context) = sp(ctx).getBoolean("planned_exact", true)
    fun setPlannedExact(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("planned_exact", v).apply()

    /** When the alarm set now is due (0: none that delivers anything, or it is being handled). */
    fun alarmAt(ctx: Context) = sp(ctx).getLong("alarm_at", 0L)
    fun setAlarmAt(ctx: Context, at: Long) = sp(ctx).edit().putLong("alarm_at", at).apply()

    fun vibrate(ctx: Context) = sp(ctx).getBoolean("vibrate", true)
    fun setVibrate(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("vibrate", v).apply()

    /** When the phone is on silent or vibrate, don't play a sound. */
    fun respectSilent(ctx: Context) = sp(ctx).getBoolean("respectSilent", true)

    /** A volume button stops the adhan while it plays. */
    fun volumeStops(ctx: Context) = sp(ctx).getBoolean("volumeStops", true)
    fun setVolumeStops(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("volumeStops", v).apply()

    /** The adhan stops other apps' sound and video for good (they don't carry on after it). */
    fun stopsOthers(ctx: Context) = sp(ctx).getBoolean("stopsOthers", true)
    fun setStopsOthers(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("stopsOthers", v).apply()
    fun setRespectSilent(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("respectSilent", v).apply()

    /** The general adhan slot; a prayer's own slot is its index (Fajr keeps its older «fajr» keys). */
    const val MAIN = -1

    /** The general slot and each of the six times, for loops over every sound. */
    val SLOTS = listOf(MAIN) + (0..5)

    private fun key(slot: Int) = when (slot) {
        MAIN -> "main"
        PrayerCalculator.FAJR -> "fajr"
        else -> "p$slot"
    }

    fun sound(ctx: Context, slot: Int): Int {
        val v = sp(ctx).getInt("sound_" + key(slot), if (slot != MAIN) SOUND_SAME else SOUND_BUILTIN)
        // A chosen file that's gone (deleted from "my sounds") falls back to the short adhan.
        return if (v == SOUND_FILE && chosenFile(ctx, slot) == null) SOUND_BUILTIN else v
    }

    // ---- "My sounds": audio files the user added from their phone (kept on this phone only) ----

    data class MySound(val id: String, val name: String)

    fun libFile(ctx: Context, id: String) =
        java.io.File(java.io.File(ctx.filesDir, "sounds").apply { mkdirs() }, "$id.audio")

    /** Single-file location used by version 1.5, moved into the library on first use. */
    private fun legacyFile(ctx: Context, slot: Int) = java.io.File(ctx.filesDir, "adhan_${key(slot)}.audio")

    fun library(ctx: Context): List<MySound> {
        migrateLegacy(ctx)
        return sp(ctx).getString("lib", "").orEmpty().lines()
            .mapNotNull { line -> line.split('\t', limit = 2).takeIf { it.size == 2 } }
            .map { MySound(it[0], it[1]) }
            .filter { libFile(ctx, it.id).exists() }
    }

    /** Registers a file already copied to [libFile] under [id]. */
    fun addToLibrary(ctx: Context, id: String, name: String) {
        val lines = sp(ctx).getString("lib", "").orEmpty().lines().filter { it.isNotBlank() }
        sp(ctx).edit().putString("lib", (lines + "${id}\t${name.replace('\t', ' ')}").joinToString("\n")).apply()
    }

    fun removeFromLibrary(ctx: Context, id: String) {
        // Where it was the adhan, the app's own takes its place (the file's stop point goes with it).
        for (slot in SLOTS) {
            if (sp(ctx).getInt("sound_" + key(slot), -1) == SOUND_FILE && toneUri(ctx, slot) == id) setSound(ctx, slot, SOUND_BUILTIN, BUILTINS[0].key)
        }
        libFile(ctx, id).delete()
        val lines = sp(ctx).getString("lib", "").orEmpty().lines().filter { it.isNotBlank() && !it.startsWith("$id\t") }
        sp(ctx).edit().putString("lib", lines.joinToString("\n")).apply()
    }

    private fun migrateLegacy(ctx: Context) {
        for (slot in listOf(MAIN, PrayerCalculator.FAJR)) {
            val old = legacyFile(ctx, slot)
            if (!old.exists()) continue
            val id = "legacy_" + key(slot)
            val name = soundName(ctx, slot) ?: t("صوت من الجوال")
            if (old.renameTo(libFile(ctx, id))) {
                addToLibrary(ctx, id, name)
                if (sp(ctx).getInt("sound_" + key(slot), -1) == SOUND_FILE) setSound(ctx, slot, SOUND_FILE, id, name)
            }
        }
    }

    /** The library file chosen for this slot, if it still exists. */
    private fun chosenFile(ctx: Context, slot: Int): java.io.File? {
        migrateLegacy(ctx)
        val id = toneUri(ctx, slot) ?: return null
        return libFile(ctx, id).takeIf { it.exists() }
    }

    /**
     * Whether every chosen adhan sound can still be opened: a phone tone or an own file may have
     * been deleted since it was picked. (No sound chosen, and the app's own sounds, always can.)
     */
    fun soundReadable(ctx: Context): Boolean = (0..5).filter { prayerOn(ctx, it) }.map { slotFor(ctx, it) }.distinct().all { s ->
        val slot = if (s != MAIN && sound(ctx, s) == SOUND_SAME) MAIN else s
        when (sound(ctx, slot)) {
            SOUND_FILE -> chosenFile(ctx, slot) != null
            SOUND_TONE -> toneUri(ctx, slot)?.let { uri ->
                runCatching { ctx.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")!!.close() }.isSuccess
            } ?: false
            else -> true
        }
    }

    /** Alert volume in percent of the phone's alarm volume. */
    fun volume(ctx: Context) = sp(ctx).getInt("volume", 100)
    fun setVolume(ctx: Context, v: Int) = sp(ctx).edit().putInt("volume", v).apply()

    const val LENGTH_SHORT = 0  // stop after the opening «الله أكبر، الله أكبر»
    const val LENGTH_FULL = 1

    /** Chosen per slot, next to the sound (version 1.7 had one global setting, used as the fallback). */
    // A prayer's own slot not set yet takes the general one's choice; Fajr keeps its older
    // fallback (the one global setting), so an update never changes how its adhan plays.
    fun adhanLength(ctx: Context, slot: Int): Int {
        val p = sp(ctx)
        val k = "length_" + key(slot)
        return lengthFor(slot, if (p.contains(k)) p.getInt(k, LENGTH_SHORT) else null,
            if (p.contains("length_main")) p.getInt("length_main", LENGTH_SHORT) else null, p.getInt("length", LENGTH_SHORT))
    }

    /** [own] the slot's saved length, [general] the general slot's, [old] the one global setting of 1.7. */
    internal fun lengthFor(slot: Int, own: Int?, general: Int?, old: Int): Int {
        val g = general ?: old
        if (slot == MAIN) return g
        return own ?: if (slot == PrayerCalculator.FAJR) old else g
    }
    fun setAdhanLength(ctx: Context, slot: Int, v: Int) = sp(ctx).edit().putInt("length_" + key(slot), v).apply()

    /**
     * Where the short adhan stops, in seconds from its start, chosen by the user for this slot;
     * 0 = found automatically after the second «الله أكبر» ([TakbirDetector]).
     */
    fun shortStopSec(ctx: Context, slot: Int) = sp(ctx).getInt("short_stop_" + key(slot), 0)
    fun setShortStopSec(ctx: Context, slot: Int, v: Int) = sp(ctx).edit().putInt("short_stop_" + key(slot), v).apply()

    /** The manual stop point for prayer [index]'s slot in ms, or 0 for automatic. */
    fun shortStopMsFor(ctx: Context, index: Int) = shortStopSec(ctx, slotFor(ctx, index)) * 1000L

    /** Whether the slot's sound is a complete adhan that can be cut after the opening takbirs. */
    fun hasLengthChoice(ctx: Context, slot: Int) = when (sound(ctx, slot)) {
        SOUND_BUILTIN -> builtin(ctx, slot).whole
        SOUND_FILE -> true
        else -> false
    }

    /** True when prayer [index] should stop after «الله أكبر، الله أكبر». */
    fun playShort(ctx: Context, index: Int): Boolean {
        val slot = slotFor(ctx, index)
        return hasLengthChoice(ctx, slot) && adhanLength(ctx, slot) == LENGTH_SHORT
    }

    /** [uri] is the picked tone; [name] is shown in settings. */
    fun setSound(ctx: Context, slot: Int, type: Int, uri: String? = null, name: String? = null) {
        val p = sp(ctx)
        fun id(kind: Int, of: String?) = Pair(kind, if (kind == SOUND_BUILTIN) of ?: BUILTINS[0].key else of)
        val before = id(p.getInt("sound_" + key(slot), if (slot != MAIN) SOUND_SAME else SOUND_BUILTIN), p.getString("uri_" + key(slot), null))
        val e = p.edit()
            .putInt("sound_" + key(slot), type)
            .putString("uri_" + key(slot), uri)
            .putString("name_" + key(slot), name)
        // The user's stop point is a place in the sound before: it would cut another one mid-phrase.
        if (before != id(type, uri)) e.remove("short_stop_" + key(slot))
        e.apply()
    }

    /**
     * An adhan of the user's own whose file isn't here is set back to the app's. Still listed in «أصواتي»:
     * the phone's own restore brought the settings without the files, and the user is told. Not listed:
     * the user deleted it in an older version, which left it chosen.
     */
    fun repairOwnSounds(ctx: Context) {
        val gone = SLOTS.filter { sp(ctx).getInt("sound_" + key(it), -1) == SOUND_FILE && chosenFile(ctx, it) == null }
        if (gone.isEmpty()) return
        val listed = sp(ctx).getString("lib", "").orEmpty().lines().map { it.substringBefore('\t') }
        if (gone.any { toneUri(ctx, it) in listed }) repairSoundsAfterRestore(ctx)
        else gone.forEach { setSound(ctx, it, SOUND_BUILTIN, BUILTINS[0].key) }
    }

    /**
     * After a restore from a backup: a sound that came from the old phone (a file from «أصواتي»,
     * or a tone that this phone can't open) is set back to the app's own, and a note is
     * kept so the user is told once to pick their sound again. True when anything changed.
     */
    fun repairSoundsAfterRestore(ctx: Context): Boolean {
        var lost = false
        for (slot in SLOTS) {
            val type = sp(ctx).getInt("sound_" + key(slot), -1)
            val missing = when (type) {
                SOUND_FILE -> chosenFile(ctx, slot) == null
                SOUND_TONE -> toneMissing(ctx, toneUri(ctx, slot))
                else -> false
            }
            if (missing) {
                setSound(ctx, slot, SOUND_BUILTIN, BUILTINS[0].key)
                lost = true
            }
        }
        // The reminder's and the iqama's: the general one (-1) back to its first sound, a prayer's own to the general one.
        for (i in -1..5) {
            if (soundMissing(ctx, keyFor(i, "rem_sound"), keyFor(i, "rem_tone"))) {
                setReminderSound(ctx, if (i < 0) REM_CHIME else REM_SAME, i = i)
                lost = true
            }
            if (soundMissing(ctx, keyFor(i, "iq_sound"), keyFor(i, "iq_tone"))) {
                setIqamaSound(ctx, if (i < 0) IQ_BELLS else REM_SAME, i = i)
                lost = true
            }
        }
        if (lost) sp(ctx).edit().putBoolean("sound_lost_notice", true).commit()
        return lost
    }

    /** Whether the reminder or iqama sound under [kind] is a phone tone or a file (named under [tone]) this phone doesn't have. */
    private fun soundMissing(ctx: Context, kind: String, tone: String): Boolean {
        val id = sp(ctx).getString(tone, null)
        return when (sp(ctx).getString(kind, null)) {
            REM_TONE -> toneMissing(ctx, id)
            IQ_FILE -> id == null || !libFile(ctx, id).exists()
            else -> false
        }
    }

    /**
     * Only a tone that isn't there: one this app may not open itself (no read grant, a
     * SecurityException) can still be played by the phone, so it stays.
     */
    private fun toneMissing(ctx: Context, uri: String?): Boolean {
        if (uri == null) return true
        return try {
            val fd = ctx.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")
            fd?.close()
            fd == null
        } catch (e: java.io.FileNotFoundException) {
            true
        } catch (e: Exception) {
            false
        }
    }

    /** True once after [repairSoundsAfterRestore] changed a sound (then cleared). */
    fun takeSoundLostNotice(ctx: Context): Boolean {
        if (!sp(ctx).getBoolean("sound_lost_notice", false)) return false
        sp(ctx).edit().remove("sound_lost_notice").apply()
        return true
    }

    fun toneUri(ctx: Context, slot: Int) = sp(ctx).getString("uri_" + key(slot), null)
    fun soundName(ctx: Context, slot: Int) = sp(ctx).getString("name_" + key(slot), null)

    /** Which slot's settings apply to prayer [index]: its own, unless it's "same as the others". */
    private fun slotFor(ctx: Context, index: Int) = if (index in 0..5 && sound(ctx, index) != SOUND_SAME) index else MAIN

    /** The sound to play for prayer [index], or null for none. */
    fun soundUriFor(ctx: Context, index: Int): Uri? = slotSoundUri(ctx, slotFor(ctx, index))

    /** What [slot] itself plays (the general one for a slot left «same as the others»). */
    fun slotSoundUri(ctx: Context, slot: Int): Uri? {
        @Suppress("NAME_SHADOWING")
        val slot = if (slot != MAIN && sound(ctx, slot) == SOUND_SAME) MAIN else slot
        return when (sound(ctx, slot)) {
            SOUND_TONE -> toneUri(ctx, slot)?.let(Uri::parse) ?: builtinUri(ctx, BUILTINS[0])
            // Its file gone (never «no sound», which the user didn't choose): the Makkah adhan.
            SOUND_FILE -> chosenFile(ctx, slot)?.let(Uri::fromFile) ?: builtinUri(ctx, BUILTINS[0])
            SOUND_BUILTIN -> builtinUri(ctx, builtin(ctx, slot))
            SOUND_SILENT -> null
            else -> chimeUri(ctx)
        }
    }

    fun soundLabel(ctx: Context, slot: Int): String {
        val name = when (sound(ctx, slot)) {
            SOUND_SAME -> t("مثل باقي الصلوات")
            SOUND_TONE -> t("نغمة: ") + (soundName(ctx, slot) ?: t("من الجوال"))
            SOUND_FILE -> soundName(ctx, slot) ?: t("صوت من الجوال")
            SOUND_SILENT -> t("بدون صوت (إشعار فقط)")
            SOUND_BUILTIN -> builtin(ctx, slot).label
            else -> t(CHIME_LABEL)
        }
        if (!hasLengthChoice(ctx, slot)) return name
        return name + if (adhanLength(ctx, slot) == LENGTH_SHORT) t(" · قصير") else t(" · كامل")
    }
}

/** Plans the next adhan / reminder alarm. Only one alarm is pending at a time. */
object AlertScheduler {
    const val ACTION_ALERT = "com.adhan.widget.ALERT"
    const val ACTION_STOP = "com.adhan.widget.STOP_ADHAN"
    const val ACTION_DUA = "com.adhan.widget.ADHAN_DUA"
    const val ACTION_PLAN = "com.adhan.widget.PLAN_ALERTS"

    /** A separate alarm keeps the dua tied to the delivered adhan, not the recording's length. */
    /**
     * [soundPlays]: the adhan is heard, so «as soon as it ends» waits for [AdhanService] to say so
     * (with a latest time in case it never does); without sound that choice comes in seconds.
     */
    fun scheduleDua(ctx: Context, index: Int, prayerAt: Long, soundPlays: Boolean, deliveredAt: Long = System.currentTimeMillis()) {
        if (!AlertPrefs.duaAllowed(ctx, index)) return
        val minutes = AlertPrefs.duaMinutes(ctx)
        val waitEnd = minutes == 0 && soundPlays
        val at = when {
            minutes > 0 -> AlertPlan.duaAt(deliveredAt, minutes)
            soundPlays -> deliveredAt + AlertPlan.DUA_LATEST_MS
            else -> deliveredAt + AlertPlan.DUA_SOON_MS
        }
        // «As soon as the adhan ends»: tied to this adhan (its prayer time), not just the prayer.
        AlertPrefs.setDuaPending(ctx, if (waitEnd) index else -1, prayerAt)
        val pi = duaPending(ctx, index, prayerAt, waitEnd)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (UpdateScheduler.canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun duaPending(ctx: Context, index: Int, prayerAt: Long = 0L, waitEnd: Boolean = false) = PendingIntent.getBroadcast(
        ctx, 4,
        Intent(ctx, AlertReceiver::class.java).setAction(ACTION_DUA)
            .putExtra("index", index).putExtra("prayerAt", prayerAt).putExtra("waitEnd", waitEnd),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * The adhan of prayer [index] at [prayerAt] just ended (played through, stopped, or failed to
     * play): the dua waiting for that very adhan shows now, once, and its latest-time alarm goes.
     */
    fun adhanEnded(ctx: Context, index: Int, prayerAt: Long) {
        if (AlertPrefs.duaPending(ctx) != index || AlertPrefs.duaPendingAt(ctx) != prayerAt) return
        AlertPrefs.setDuaPending(ctx, -1)
        cancelDua(ctx)
        if (AlertPrefs.duaAllowed(ctx, index)) Notifier.adhanDua(ctx, index)
    }

    /** The latest-time alarm went off. */
    fun duaAlarm(ctx: Context, index: Int, prayerAt: Long, waitEnd: Boolean) {
        if (waitEnd) {
            // Already shown when the adhan ended, or replaced by a newer one.
            if (AlertPrefs.duaPending(ctx) != index || AlertPrefs.duaPendingAt(ctx) != prayerAt) return
            // Still sounding: the service gives the dua when it ends.
            if (AdhanService.playingPrayerAt == prayerAt) return
            AlertPrefs.setDuaPending(ctx, -1)
        }
        if (AlertPrefs.duaAllowed(ctx, index)) Notifier.adhanDua(ctx, index)
    }

    /** The dua was switched off: nothing waiting for it shows. */
    fun cancelPendingDua(ctx: Context) {
        AlertPrefs.setDuaPending(ctx, -1)
        cancelDua(ctx)
    }

    private fun cancelDua(ctx: Context) {
        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(duaPending(ctx, -1))
    }

    data class Event(
        val at: Long,
        val index: Int,
        val prayerAt: Long,
        val reminder: Boolean,
        val iqama: Boolean = false,
        /** [SILENCE_ON]: quiet the phone until [prayerAt]; [SILENCE_OFF]: give the sound back. */
        val silence: Int = 0,
        /** A [Nudges] reminder (adhkar, Friday) instead of a prayer alert; [index] is then -1. */
        val nudge: Int = 0,
    )

    const val SILENCE_ON = 1
    const val SILENCE_OFF = 2

    /** An alert that follows the prayer times is on: it needs a chosen city (the wake-up adhkar are a time of day). */
    fun followsPlace(ctx: Context) = AlertPrefs.enabled(ctx) || AlertPrefs.remindersEnabled(ctx) || Silencer.enabled(ctx) ||
        PrayerCheck.on(ctx) || PrayerCheck.endOn(ctx) || Ongoing.on(ctx) ||
        (Nudges.MORNING..Nudges.HIFZ).any { it != Nudges.WAKE && Nudges.on(ctx, it) }

    /**
     * Yesterday's (an Isha iqama or sound-back after midnight), today's and tomorrow's alerts,
     * earliest first; with [since], also from that moment's own date (an alarm planned before
     * midnight and reaching the phone after it). Reminders work without the adhan alert.
     *
     * Until a city is chosen (a restored copy comes without it) the times are only the default
     * city's, so nothing that follows them is planned.
     */
    fun events(ctx: Context, since: Long = 0L): List<Event> {
        val placed = AppPrefs.hasChosenLocation(ctx)
        val adhan = placed && AlertPrefs.enabled(ctx)
        val reminders = placed && AlertPrefs.remindersEnabled(ctx)
        val silence = placed && Silencer.enabled(ctx)
        val nudges = if (placed) Nudges.anyOn(ctx) else Nudges.on(ctx, Nudges.WAKE)
        if (!adhan && !reminders && !silence && !nudges) return emptyList()
        val today = PrayerRepo.today(ctx)
        val zone = AppPrefs.location(ctx).zoneId
        val from = if (since > 0) java.time.Instant.ofEpochMilli(since).atZone(zone).toLocalDate() else today
        val days = AlertPlan.alertDays(from, today).map { it to PrayerRepo.timesFor(ctx, it) }
        // The wird reminder only while a khatma is planned.
        val extra = if (nudges) Nudges.plan(
            days, {
                Nudges.on(ctx, it) && (placed || it == Nudges.WAKE) && (it != Nudges.WIRD || Khatma.active(ctx)) && (it != Nudges.HIFZ || Hifz.any(ctx))
            }, { Nudges.minutes(ctx, it) },
            fastNext = { Nudges.fastNames(ctx, it.plusDays(1)).isNotEmpty() },
            ramadan = { Hijri.isRamadan(it, zone) },
            zone = zone,
        ) else emptyList()
        return (extra + AlertPlan.events(
            days,
            adhan = { adhan && AlertPrefs.prayerOn(ctx, it) },
            iqama = adhan && AlertPrefs.iqamaAlert(ctx),
            reminderMinutes = { i ->
                if (reminders && AlertPrefs.reminderOn(ctx, i)) AlertPrefs.reminderMinutes(ctx, i) else 0
            },
            iqamaMinutes = PrayerRepo.iqamaMinutes(ctx),
            silence = { silence && Silencer.prayerOn(ctx, it) },
            silenceAfter = Silencer.afterIqama(ctx),
            fridayMinutes = Silencer.fridayMinutes(ctx),
        )).sortedBy { it.at }
    }

    /**
     * What counts as settled among [events]: what was delivered, given before unlock after a
     * reboot, or given a little earlier or later than the time it has now.
     */
    fun settled(ctx: Context, events: List<Event>): Set<String> = AlertPlan.withMoved(
        AlertPlan.withLocked(AlertPrefs.delivered(ctx), events, LockedAlerts.given(ctx)),
        events, AlertPrefs.placeChangedAt(ctx),
    )

    /**
     * The next alert after [at], should its exact alarm vanish: Android drops an app's exact alarms
     * when the user takes that permission away, and tells it nothing. Inexact, so it survives
     * that; planned again (moved on) each time the alarm it stands behind goes off.
     */
    private fun setBackup(ctx: Context, am: AlarmManager, at: Long?) {
        if (Build.VERSION.SDK_INT < 31) return
        val pi = PendingIntent.getBroadcast(
            ctx, 12, Intent(ctx, AlertReceiver::class.java).setAction(ACTION_PLAN),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (at == null) am.cancel(pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + BACKUP_MS, pi)
    }

    private const val BACKUP_MS = 60_000L

    /**
     * Plans again only if the alarm set no longer holds: its time has passed, or the exact-alarm
     * permission changed since. Cheap; called from the widgets' own updates.
     */
    fun checkPlanned(ctx: Context, now: Long = System.currentTimeMillis()) {
        val at = AlertPrefs.alarmAt(ctx)
        if (at <= 0L) return
        if (now - at > BACKUP_MS || AlertPrefs.plannedExact(ctx) != UpdateScheduler.canExact(ctx)) scheduleNext(ctx)
    }

    fun scheduleNext(ctx: Context) {
        WearLink.push(ctx)  // the watch computes the same times from the same settings
        if (!AlertPrefs.enabled(ctx) || !AlertPrefs.duaOn(ctx)) cancelPendingDua(ctx)
        Ongoing.update(ctx)
        PrayerCheck.schedule(ctx)
        AutoLocation.remindCity(ctx)
        Silencer.restoreIfDue(ctx)  // a missed «sound back» (phone off, clock changed, option turned off)
        if (!Silencer.enabled(ctx)) Silencer.off(ctx)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()
        // The clock was ahead and is right again: what was settled under the false time is open again.
        val delivered = AlertPrefs.delivered(ctx)
        AlertPlan.withoutFuture(delivered, now).let { if (it.size != delivered.size) AlertPrefs.setDelivered(ctx, it) }
        val exact = UpdateScheduler.canExact(ctx)
        AlertPrefs.setPlannedExact(ctx, exact)
        val all = events(ctx)
        // An adhan given before unlock is known by its exact time: kept with the delivered ones now,
        // while that time is in the plan, so moving it later doesn't give it again.
        val open = AlertPrefs.delivered(ctx)
        AlertPlan.withLocked(open, all, LockedAlerts.given(ctx)).let { if (it.size != open.size) AlertPrefs.setDelivered(ctx, it) }
        // The quiet time follows the plan as it is now (a prayer taken off, a shorter period…).
        Silencer.follow(ctx, AlertPlan.silenceUntil(all, now))
        val e = AlertPlan.next(all, now)
        // The coming adhans, also for a reboot before the phone is unlocked ([LockedAlerts]).
        // Not one already given, moved a little later since.
        val given = settled(ctx, all)
        runCatching { LockedAlerts.save(ctx, all.filter { AlertPlan.key(it) !in given }) }
        val intent = Intent(ctx, AlertReceiver::class.java).setAction(ACTION_ALERT)
        // The alarm still set, whose time has come but which hasn't arrived (held back by Android, or
        // cleared by a restart): replacing it with the next one would lose what it was set for. It
        // goes off at once instead, from its own time; [AlertPlan.due] then settles it as usual.
        val pendingAt = AlertPrefs.alarmAt(ctx)
        val overdue = if (pendingAt in 1..now) {
            val since = events(ctx, since = pendingAt)
            AlertPlan.overdueFrom(since, pendingAt, now, settled(ctx, since))
        } else null
        if (overdue != null) {
            intent.putExtra("at", overdue)
            val pi = PendingIntent.getBroadcast(ctx, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now, pi)
            setBackup(ctx, am, now)
            return
        }
        AlertPrefs.setAlarmAt(ctx, e?.at ?: 0L)
        if (e != null) {
            intent.putExtra("at", e.at).putExtra("index", e.index)
                .putExtra("prayerAt", e.prayerAt).putExtra("reminder", e.reminder)
                .putExtra("iqama", e.iqama)
                .putExtra("silence", e.silence)
                .putExtra("nudge", e.nudge)
        }
        val pi = PendingIntent.getBroadcast(
            ctx, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (e == null) {
            am.cancel(pi)
            setBackup(ctx, am, null)
            // Only weekly or seasonal alerts on (Kahf, fasting, Suhoor…): nothing in these three
            // days, so look again after midnight. This alarm has no «at»: it delivers nothing itself.
            val anyOn = AlertPrefs.enabled(ctx) || AlertPrefs.remindersEnabled(ctx) || Silencer.enabled(ctx) || Nudges.anyOn(ctx)
            if (anyOn) {
                val zone = AppPrefs.location(ctx).zoneId
                val midnight = java.time.LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, midnight + 60_000L, pi)
            }
            return
        }
        // Exact alarms also allow starting the adhan player from the background on Android 12+.
        when {
            // Android 7–11 let an app wake a dozing phone once in nine minutes: an alert (or the dua
            // after an adhan) would hold back the one after it, the adhan or its iqama. An
            // alarm-clock alarm has no such limit (its clock icon shows only for these last minutes).
            Build.VERSION.SDK_INT < 31 && e.at - now < DOZE_GAP_MS ->
                am.setAlarmClock(AlarmManager.AlarmClockInfo(e.at, Notifier.openApp(ctx)), pi)
            exact -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.at, pi)
            else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.at, pi)
        }
        setBackup(ctx, am, if (exact) e.at else null)
    }

    /** Twice the nine minutes, and a little: the dua may itself have waited them. */
    private const val DOZE_GAP_MS = 20 * 60_000L
}

/** Notification channels and the notifications themselves. */
object Notifier {
    const val CH_ADHAN = "adhan"
    // A channel's sound can't change after creation, so these carry a version.
    const val CH_REMINDER = "reminder_v2"
    private const val CH_FALLBACK = "adhan_sound_v2"
    const val CH_IQAMA = "iqama_v2"
    private val OLD_CHANNELS = listOf("reminder", "adhan_sound", "iqama", "adhan_dua")
    const val ID_ADHAN = 1001
    const val ID_REMINDER = 1002
    const val ID_IQAMA = 1003
    const val ID_DUA = 1004
    private const val CH_DUA = "adhan_dua_silent_v2"

    /** The vibration chosen for a reminder or iqama on Android 7 (no channels; ignored on 8+). */
    val NO_CHANNEL_VIBRATION = longArrayOf(0, 300, 200, 300)

    /** What the fixed channels were last made with in this process: the app and the language. */
    @Volatile private var channelsMade: Pair<java.lang.ref.WeakReference<Context>, String>? = null

    /** The fixed channels, made once per process (and again in another language): every notification asks for them. */
    fun ensureChannels(ctx: Context) {
        val app = ctx.applicationContext ?: ctx
        val nm = NotificationManagerCompat.from(ctx)
        val language = t("تنبيه دخول وقت الصلاة")
        channelsMade?.let { (made, words) -> if (made.get() === app && words == language) return }
        OLD_CHANNELS.forEach { nm.deleteNotificationChannel(it) }
        val chime = AlertPrefs.chimeUri(ctx)
        val chimeAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        // The adhan sound is played by AdhanService, so this channel itself is silent.
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CH_ADHAN, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(t("الأذان"))
                .setDescription(t("تنبيه دخول وقت الصلاة"))
                .setSound(null, null)
                .setVibrationEnabled(false)
                .build(),
        )
        nm.createNotificationChannel(
            // These two are the chime *with* vibration (see reminderChannelId / iqamaChannelId). A
            // channel's vibration can't change once made: this reaches new installs only.
            NotificationChannelCompat.Builder(CH_REMINDER, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(t("التذكير قبل الأذان"))
                .setSound(chime, chimeAttrs)
                .setVibrationEnabled(true)
                .build(),
        )
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CH_IQAMA, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(t("الإقامة"))
                .setDescription(t("تنبيه بوقت إقامة الصلاة"))
                .setSound(chime, chimeAttrs)
                .setVibrationEnabled(true)
                .build(),
        )
        nm.deleteNotificationChannel(CH_FALLBACK)  // replaced by one channel per adhan sound
        channelsMade = java.lang.ref.WeakReference(app) to language
    }

    /**
     * Used only if the adhan player can't start: a channel that plays prayer [index]'s own adhan
     * (or the chime, if that is the choice) where the system can read it. A channel's sound is
     * fixed once made, so there is one per sound; unused ones are removed.
     */
    fun fallbackChannel(ctx: Context, index: Int, bundled: Boolean = false): String {
        ensureChannels(ctx)
        // A file from "my sounds" lives in the app's private storage (file://), which the system's
        // notification service can't read: such a channel would stay silent. For those the Makkah
        // adhan; bundled adhans (android.resource://) and phone tones (content://) are readable and
        // keep their own sound.
        val uri = fallbackSound(ctx, index, bundled)
        val id = "adhan_fb_" + Integer.toHexString(uri.toString().hashCode())
        val nm = NotificationManagerCompat.from(ctx)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.notificationChannels.filter { it.id.startsWith("adhan_fb_") && it.id != id }
                .forEach { nm.deleteNotificationChannel(it.id) }
        }
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(id, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(t("الأذان (إذا تعذّر المشغّل)"))
                .setSound(
                    uri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build(),
        )
        return id
    }

    /**
     * The sound of [fallbackChannel] (also set on the notification itself: Android 7 has no channels).
     * [bundled]: the chosen sound itself couldn't be played (a phone tone deleted since, a broken
     * file), so one of the app's own, which always can: the Makkah adhan. A file from «أصواتي» is
     * replaced by it either way.
     */
    fun fallbackSound(ctx: Context, index: Int, bundled: Boolean = false): Uri {
        val chosen = AlertPrefs.soundUriFor(ctx, index) ?: return AlertPrefs.chimeUri(ctx)
        val readable = chosen.scheme == "android.resource" || (!bundled && chosen.scheme != "file")
        return if (readable) chosen else AlertPrefs.builtinUri(ctx, AlertPrefs.BUILTINS[0])
    }

    fun canNotify(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }

    internal fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun adhanTitle(index: Int, date: java.time.LocalDate) =
        if (index == PrayerCalculator.SUNRISE) t("حان وقت الشروق")
        else t("حان الآن وقت أذان {0}", PrayerRepo.name(index, date))

    /** How long until an hour after the adhan at [adhanAt]: the adhan, dua and iqama alerts go then. */
    fun untilHourAfter(adhanAt: Long, now: Long = System.currentTimeMillis()): Long =
        (adhanAt + 3_600_000L - now).coerceAtLeast(60_000L)

    /** [playing] adds a stop button and keeps it on screen while the adhan sound plays. */
    @SuppressLint("LaunchActivityFromNotification")
    /** [sound]: played by the notification itself on Android 7 (no channels), for the fallback. */
    fun adhan(ctx: Context, index: Int, prayerAt: Long, playing: Boolean, channel: String = CH_ADHAN, sound: Uri? = null): Notification {
        ensureChannels(ctx)
        val date = PrayerRepo.today(ctx)
        var line = "${AppPrefs.location(ctx).name} · ${PrayerRepo.formatTime(ctx, prayerAt, true)}"
        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setColor(ContextCompat.getColor(ctx, R.color.notify_gold))
            .setContentTitle(adhanTitle(index, date))
            .setContentIntent(openApp(ctx))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setTimeoutAfter(untilHourAfter(prayerAt))
            .setWhen(prayerAt)
            .setShowWhen(true)
            .setAutoCancel(true)
            // The watch vibrates its own alert, or none at all: this one stays off it.
            .setLocalOnly(WearLink.adhanStaysHere(ctx))
        if (sound != null && Build.VERSION.SDK_INT < 26) {
            @Suppress("DEPRECATION")
            b.setSound(sound, AudioManager.STREAM_ALARM)
        }
        if (playing) {
            val stop = PendingIntent.getBroadcast(
                ctx, 3, Intent(ctx, AlertReceiver::class.java).setAction(AlertScheduler.ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // Tapping the notification itself stops the sound too (the app stays closed).
            b.addAction(0, t("إيقاف الأذان"), stop)
                .setContentIntent(stop)
                .setDeleteIntent(stop)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
            line = if (AlertPrefs.volumeStops(ctx)) t("اضغط على الإشعار أو زر الصوت لإيقاف الأذان · {0}", PrayerRepo.formatTime(ctx, prayerAt, true))
            else t("اضغط على الإشعار لإيقاف الأذان · {0}", PrayerRepo.formatTime(ctx, prayerAt, true))
        }
        val text = AdhanTexts.forAdhan(ctx, index, prayerAt)
        b.setContentText(line)
        if (text != null) {
            // Android truncates long collapsed titles. Keep the prayer title short, and put the
            // complete hadith or verse in the expanded body where it can wrap across lines.
            b.setContentText(text)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .setBigContentTitle(adhanTitle(index, date))
                        .bigText(text + "\n\n" + line),
                )
        }
        return b.build()
    }

    /** One minute after the adhan alert (not sunrise), silently and without vibration. */
    fun adhanDua(ctx: Context, index: Int) {
        if (index == PrayerCalculator.SUNRISE) return
        NotificationManagerCompat.from(ctx).createNotificationChannel(
            NotificationChannelCompat.Builder(CH_DUA, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(t("دعاء بعد الأذان"))
                .setDescription(t("بعد الأذان · بدون صوت أو اهتزاز"))
                .setSound(null, null)
                .setVibrationEnabled(false)
                .build(),
        )
        val n = NotificationCompat.Builder(ctx, CH_DUA)
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setLocalOnly(WearLink.phoneOnly(ctx))
            .setColor(ContextCompat.getColor(ctx, R.color.notify_gold))
            .setContentTitle(t("دعاء بعد الأذان"))
            .setContentText(AdhanTexts.DUA)
            .setStyle(NotificationCompat.BigTextStyle().bigText(AdhanTexts.DUA))
            .setContentIntent(openApp(ctx))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            // Posted a minute after the adhan: gone an hour after it, with the adhan's own alert.
            .setTimeoutAfter(59 * 60_000L)
            .setAutoCancel(true)
            .build()
        post(ctx, ID_DUA, n)
    }

    @SuppressLint("MissingPermission")  // checked by canNotify()
    fun post(ctx: Context, id: Int, n: Notification) {
        if (canNotify(ctx)) NotificationManagerCompat.from(ctx).notify(id, n)
    }

    private fun reminderChannelId(ctx: Context, i: Int): String {
        val sound = AlertPrefs.reminderSound(ctx, i)
        val vib = AlertPrefs.reminderVibrate(ctx, i)
        val base = when (sound.key) {
            AlertPrefs.REM_TONE -> "reminder_tone_" + Integer.toHexString(sound.toneUri.hashCode())
            AlertPrefs.REM_FILE -> "reminder_file_" + Integer.toHexString(sound.toneUri.hashCode())
            else -> "reminder_" + sound.key
        }
        // The first channel (chime with vibration) keeps its old id so its settings carry over.
        return if (base == "reminder_${AlertPrefs.REM_CHIME}" && vib) CH_REMINDER else base + if (vib) "" else "_quiet"
    }

    /**
     * The channel for prayer [i]'s reminder, made for its sound and vibration (a channel's sound
     * is fixed once made). Channels no prayer uses any more are removed.
     */
    fun reminderChannel(ctx: Context, i: Int): String {
        ensureChannels(ctx)
        val id = reminderChannelId(ctx, i)
        val nm = NotificationManagerCompat.from(ctx)
        if (Build.VERSION.SDK_INT >= 26) {
            val used = (0..5).filter { it != PrayerCalculator.SUNRISE }.map { reminderChannelId(ctx, it) }.toSet() + CH_REMINDER
            nm.notificationChannels.filter { it.id.startsWith("reminder_") && it.id !in used }
                .forEach { nm.deleteNotificationChannel(it.id) }
        }
        if (id != CH_REMINDER) {
            nm.createNotificationChannel(
                NotificationChannelCompat.Builder(id, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(t("التذكير قبل الأذان · ") + AlertPrefs.reminderSoundLabel(ctx, i))
                    .setSound(
                        AlertPrefs.reminderSoundUri(ctx, i),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setVibrationEnabled(AlertPrefs.reminderVibrate(ctx, i))
                    .build(),
            )
        }
        return id
    }

    /** [test]: sent from the settings to try it, and marked as a test. */
    fun reminder(ctx: Context, index: Int, prayerAt: Long, test: Boolean = false) {
        // The minutes really left (an alarm may be a little late when exact alarms are off).
        val minutes = if (test) AlertPrefs.reminderMinutes(ctx, index) else
            ((prayerAt - System.currentTimeMillis() + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
        val name = PrayerRepo.name(index, PrayerRepo.today(ctx))
        val n = NotificationCompat.Builder(ctx, reminderChannel(ctx, index))
            .setSmallIcon(R.drawable.ic_stat_athan)
            .setColor(ContextCompat.getColor(ctx, R.color.notify_gold))
            .setContentTitle((if (test) t("تجربة · ") else "") + t("بقي {0} على أذان {1}", AlertPrefs.minutesText(minutes), name))
            .setContentText(t("الأذان الساعة {0}", PrayerRepo.formatTime(ctx, prayerAt, true)))
            .setContentIntent(openApp(ctx))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(AlertPrefs.reminderSoundUri(ctx, index))  // Android 7 has no channels
            .setVibrate(if (AlertPrefs.reminderVibrate(ctx, index)) NO_CHANNEL_VIBRATION else null)
            .setTimeoutAfter(minutes * 60_000L + 60_000L)
            .setAutoCancel(true)
            .setLocalOnly(WearLink.extrasStayHere(ctx))
            .build()
        post(ctx, ID_REMINDER, n)
    }
}

/**
 * The channel for the iqama alert, made for its chosen sound and vibration (a channel's sound is
 * fixed once made); the chime with vibration keeps the first channel's id so its settings carry over.
 */
private fun iqamaChannelId(ctx: Context, i: Int): String {
    val sound = AlertPrefs.iqamaSound(ctx, i)
    val vib = AlertPrefs.iqamaVibrate(ctx)
    val base = when (sound.key) {
        AlertPrefs.REM_TONE -> "iqama_tone_" + Integer.toHexString(sound.toneUri.hashCode())
        AlertPrefs.IQ_FILE -> "iqama_file_" + Integer.toHexString(sound.toneUri.hashCode())
        else -> "iqama_" + sound.key
    }
    return if (base == "iqama_${AlertPrefs.REM_CHIME}" && vib) Notifier.CH_IQAMA else base + if (vib) "" else "_quiet"
}

/** Prayer [i]'s iqama channel (its own sound, or the general one); channels no prayer uses are removed. */
fun Notifier.iqamaChannel(ctx: Context, i: Int = -1): String {
    ensureChannels(ctx)
    val sound = AlertPrefs.iqamaSound(ctx, i)
    val vib = AlertPrefs.iqamaVibrate(ctx)
    val id = iqamaChannelId(ctx, i)
    val nm = NotificationManagerCompat.from(ctx)
    if (Build.VERSION.SDK_INT >= 26) {
        val used = (listOf(-1) + (0..5).filter { it != PrayerCalculator.SUNRISE }).map { iqamaChannelId(ctx, it) }.toSet() + Notifier.CH_IQAMA
        nm.notificationChannels.filter { it.id.startsWith("iqama_") && it.id !in used }
            .forEach { nm.deleteNotificationChannel(it.id) }
    }
    if (id != Notifier.CH_IQAMA) {
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(id, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(t("الإقامة · ") + AlertPrefs.soundLabel(sound))
                .setDescription(t("تنبيه بوقت إقامة الصلاة"))
                .setSound(
                    AlertPrefs.iqamaSoundUri(ctx, i),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setVibrationEnabled(vib)
                .build(),
        )
    }
    return id
}

/** Short iqama alert, on its own channel with the sound chosen for it. [test]: tried from the settings. */
fun Notifier.iqama(ctx: Context, index: Int, iqamaAt: Long, test: Boolean = false) {
    val name = PrayerRepo.name(index, PrayerRepo.today(ctx))
    val n = NotificationCompat.Builder(ctx, iqamaChannel(ctx, index))
        .setSmallIcon(R.drawable.ic_stat_athan)
        .setColor(ContextCompat.getColor(ctx, R.color.notify_gold))
        .setContentTitle((if (test) t("تجربة · ") else "") + t("حان وقت إقامة صلاة {0}", name))
        .setContentText(t("الإقامة الساعة {0}", PrayerRepo.formatTime(ctx, iqamaAt, true)))
        .setContentIntent(
            PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setSound(AlertPrefs.iqamaSoundUri(ctx, index))  // Android 7 has no channels
        .setVibrate(if (AlertPrefs.iqamaVibrate(ctx)) Notifier.NO_CHANNEL_VIBRATION else null)
        .setLocalOnly(WearLink.extrasStayHere(ctx))
        .setAutoCancel(true)
        // Gone an hour after the adhan (the iqama comes its set minutes after it), but never within
        // a quarter of an hour, for an iqama long after its adhan; a test, then.
        .setTimeoutAfter(
            if (test) 15 * 60_000L
            else Notifier.untilHourAfter(iqamaAt - IqamaPrefs.minutes(ctx, index).coerceAtLeast(0) * 60_000L).coerceAtLeast(15 * 60_000L),
        )
        .build()
    post(ctx, Notifier.ID_IQAMA, n)
}

/** Fires at each planned alert, then plans the next one. Also handles "stop adhan". */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            AlertScheduler.ACTION_STOP -> AdhanService.stop(ctx)
            AlertScheduler.ACTION_DUA -> {
                AlertScheduler.duaAlarm(
                    ctx, intent.getIntExtra("index", -1), intent.getLongExtra("prayerAt", 0L), intent.getBooleanExtra("waitEnd", false),
                )
                if (Build.VERSION.SDK_INT < 31) AlertScheduler.scheduleNext(ctx)  // the iqama soon after it: as below
            }
            AlertScheduler.ACTION_PLAN -> AlertScheduler.scheduleNext(ctx)
            Ongoing.ACTION_TICK -> Ongoing.update(ctx)
            PrayerCheck.ACTION_ASK -> PrayerCheck.ask(ctx, intent.getIntExtra("index", -1), intent.getLongExtra("day", 0L))
            PrayerCheck.ACTION_END -> {
                PrayerCheck.endSoon(ctx, intent.getIntExtra("index", -1), intent.getLongExtra("day", 0L))
                // Android 7–11, dozing: this alarm would hold back the adhan minutes after it, unless
                // that one is planned again as an alarm clock (see scheduleNext).
                if (Build.VERSION.SDK_INT < 31) AlertScheduler.scheduleNext(ctx)
            }
            PrayerCheck.ACTION_DONE -> PrayerWidgetProvider.runInBackground(this) {
                PrayerCheck.done(ctx, intent.getIntExtra("index", -1), intent.getLongExtra("day", 0L))
            }
            Silencer.ACTION_UNSILENCE -> {
                Silencer.off(ctx)
                AlertScheduler.scheduleNext(ctx)  // the copy for a reboot before unlock follows it
            }
            AlertScheduler.ACTION_ALERT -> {
                // Kept open while an adhan still waits for an answer (the watch: is it there?), so
                // Android doesn't end the app before the phone can sound it. Ends when all are done.
                val pending = goAsync()
                val open = java.util.concurrent.atomic.AtomicInteger(1)
                val release = { if (open.decrementAndGet() == 0) pending.finish() }
                val hold = { open.incrementAndGet(); release }
                // The weekly copy, also for whoever rarely opens the app (a cheap check most times).
                AutoBackup.maybeRun(ctx)
                // This alarm is being handled: planning again moves on from it (see scheduleNext).
                AlertPrefs.setAlarmAt(ctx, 0L)
                try {
                    val at = intent.getLongExtra("at", 0)
                    // The sound always comes back, even late (the phone was off at that time) — but not
                    // before the end of a later period that overlapped this one ([Silencer.on]).
                    if (intent.getIntExtra("silence", 0) == AlertScheduler.SILENCE_OFF) Silencer.restoreIfDue(ctx)
                    val now = System.currentTimeMillis()
                    deliverDue(ctx, at, now, hold)
                    // Settled up to here: what comes due before the next planning is overdue then, not lost.
                    AlertPrefs.setAlarmAt(ctx, now)
                } finally {
                    // Whatever happened above, the next alarm is always planned.
                    AlertScheduler.scheduleNext(ctx)
                    release()
                }
            }
        }
    }

    /**
     * Everything due from the alarm's planned time [at] until [now], from the current prayer
     * times and settings, each event once (also when the same alarm arrives twice or is planned
     * again): e.g. a 04:55 reminder reaching the phone at 05:02 gives the 05:00 adhan, not the reminder.
     */
    private fun deliverDue(ctx: Context, at: Long, now: Long, hold: () -> (() -> Unit)) {
        val events = AlertScheduler.events(ctx, since = at)
        // An adhan already given before unlock (after a reboot), or a few minutes from the time it
        // has now, counts as delivered.
        val done = AlertScheduler.settled(ctx, events)
        val due = AlertPlan.due(events, at, now, done)
        if (due.handled.isEmpty()) return
        AlertPrefs.setDelivered(ctx, AlertPlan.markDone(done, due.handled, now))
        for (e in due.late) AdhanLog.add(ctx, e.index, e.prayerAt, AdhanLog.TOO_LATE)
        for (e in due.deliver) {
            // One failing alert must not stop the others (nor the next alarm).
            runCatching {
                when {
                    e.nudge != 0 -> Nudges.post(ctx, e.nudge, at = e.at)
                    e.silence == AlertScheduler.SILENCE_ON -> Silencer.on(ctx, e.index, e.prayerAt)
                    e.silence == AlertScheduler.SILENCE_OFF -> Silencer.restoreIfDue(ctx)
                    e.iqama -> Notifier.iqama(ctx, e.index, e.prayerAt)
                    e.reminder -> Notifier.reminder(ctx, e.index, e.prayerAt)
                    else -> Adhan.start(ctx, e.index, e.prayerAt, scheduleDua = true, log = true, hold = hold)
                }
            }.onFailure { android.util.Log.w("AlertReceiver", "alert failed", it) }
        }
    }
}

/** Decides how the adhan alert is delivered: full sound, notification only, or vibration. */
object Adhan {
    /** [log]: a real adhan (not a try-out), noted in [AdhanLog]. */
    /** [phoneAnyway]: sound here even in «on the watch only» (the watch turned out unreachable). */
    /**
     * [hold]: from an alarm's receiver — called before waiting on the watch's answer, it keeps the
     * receiver alive and returns what to call once that wait is over (sound started or not).
     */
    fun start(
        ctx: Context, index: Int, prayerAt: Long, scheduleDua: Boolean = false,
        log: Boolean = false, phoneAnyway: Boolean = false, hold: (() -> (() -> Unit))? = null,
    ) {
        fun note(how: String) { if (log) AdhanLog.add(ctx, index, prayerAt, how) }
        // A try-out never takes the place (sound or notification) of a real adhan sounding now.
        if (!log && AdhanService.playingReal) return
        if (!Notifier.canNotify(ctx)) return note(AdhanLog.NO_PERMISSION)
        val uri = AlertPrefs.soundUriFor(ctx, index)
        val quiet = quietReason(ctx)
        fun dua(soundPlays: Boolean) { if (scheduleDua) AlertScheduler.scheduleDua(ctx, index, prayerAt, soundPlays) }
        // «On the watch only»: the watch vibrates; here just the notification, no sound or vibration.
        if (log && !phoneAnyway && WearLink.phoneSilent(ctx)) {
            Notifier.post(ctx, Notifier.ID_ADHAN, Notifier.adhan(ctx, index, prayerAt, playing = false))
            runCatching { dua(false) }
            // The cached «connected» may be old (battery gone, app killed): ask now, and if no
            // watch answers, the adhan sounds here after all (it replaces the silent notification).
            val release = hold?.invoke()
            WearLink.checkReachable(ctx, index) { reachable ->
                try {
                    if (reachable) note(AdhanLog.WATCH_ONLY)
                    // The dua planned above (no sound) is planned again for the sound now playing
                    // (same alarm, replaced well before its 15 s).
                    else runCatching { start(ctx, index, prayerAt, scheduleDua = scheduleDua, log = true, phoneAnyway = true) }
                } finally {
                    release?.invoke()
                }
            }
            return
        }
        if (uri == null || quiet != null) {
            notifyOnly(ctx, index, prayerAt, log, quiet ?: AdhanLog.NOTIFICATION)
            runCatching { dua(false) }
            return
        }
        val short = AlertPrefs.playShort(ctx, index)
        AlertPlan.playOrFallback(
            // «SOUND» is logged by the service once the player has really started.
            start = {
                AdhanService.holdCpu(ctx)  // the phone stays awake from here until the sound has begun
                ContextCompat.startForegroundService(
                    ctx, AdhanService.intent(ctx, index, prayerAt, uri, short, AlertPrefs.shortStopMsFor(ctx, index), log),
                )
            },
            // Android may refuse a background start: a notification that plays the same adhan sound.
            fallback = {
                AdhanService.releaseCpu()
                notifyOnly(ctx, index, prayerAt, log)
            },
            scheduleDua = ::dua,
        )
    }

    /** The phone is ringing or on a call (a phone call or an internet one). */
    fun inCall(audio: AudioManager) =
        audio.mode in setOf(AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION, AudioManager.MODE_RINGTONE)

    /**
     * Why the adhan must not sound now ([AdhanLog.IN_CALL], [AdhanLog.SILENT_MODE]), or null.
     * The phone quiet only because the app quieted it ([Silencer.isOwnQuiet]) is not the user's
     * silent mode: a period reaching the next prayer, or an adhan sounding a moment after its own began.
     */
    private fun quietReason(ctx: Context): String? {
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // On a call (or while the phone rings) the adhan would sound over it: only the notification.
        if (inCall(audio)) return AdhanLog.IN_CALL
        if (AlertPrefs.respectSilent(ctx) && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL &&
            !Silencer.isOwnQuiet(ctx, audio.ringerMode)
        ) return AdhanLog.SILENT_MODE
        return null
    }

    /**
     * The adhan as a notification alone, once: silent on a call or in silent mode ([how] = why,
     * or [AdhanLog.NOTIFICATION] when no sound is chosen), else on the fallback channel that plays
     * the adhan's own sound — used when the player couldn't start. Logged when [log].
     * [bundled]: the chosen sound itself failed to play, so one of the app's own ([Notifier.fallbackSound]).
     */
    fun notifyOnly(
        ctx: Context, index: Int, prayerAt: Long, log: Boolean, how: String? = null, bundled: Boolean = false,
    ) {
        val reason = how ?: quietReason(ctx)
        if (reason == null) {
            if (log) AdhanLog.add(ctx, index, prayerAt, AdhanLog.FALLBACK)
            Notifier.post(
                ctx, Notifier.ID_ADHAN,
                Notifier.adhan(
                    ctx, index, prayerAt, playing = false, channel = Notifier.fallbackChannel(ctx, index, bundled),
                    sound = Notifier.fallbackSound(ctx, index, bundled),
                ),
            )
            return
        }
        if (log) AdhanLog.add(ctx, index, prayerAt, reason)
        Notifier.post(ctx, Notifier.ID_ADHAN, Notifier.adhan(ctx, index, prayerAt, playing = false))
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (reason != AdhanLog.IN_CALL && audio.ringerMode != AudioManager.RINGER_MODE_SILENT) vibrate(ctx)
    }

    fun vibrate(ctx: Context) {
        if (!AlertPrefs.vibrate(ctx)) return
        @Suppress("DEPRECATION")
        val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        val pattern = longArrayOf(0, 500, 300, 500, 300, 800)
        // Said to be an alarm: Android ignores a vibration without a use from an app in the
        // background, which is where the adhan's time usually finds it.
        when {
            Build.VERSION.SDK_INT >= 33 -> v.vibrate(
                VibrationEffect.createWaveform(pattern, -1),
                android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM),
            )
            Build.VERSION.SDK_INT >= 26 -> @Suppress("DEPRECATION") v.vibrate(VibrationEffect.createWaveform(pattern, -1), AdhanService.ALARM_ATTRS)
            else -> @Suppress("DEPRECATION") v.vibrate(pattern, -1, AdhanService.ALARM_ATTRS)
        }
    }
}
