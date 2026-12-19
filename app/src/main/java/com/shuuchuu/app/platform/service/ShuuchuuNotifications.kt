package com.shuuchuu.app.platform.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.shuuchuu.app.MainActivity
import com.shuuchuu.app.R
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.session.NotificationTimerPolicy
import com.shuuchuu.app.domain.session.PhaseAlarmPolicy
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.domain.session.TimerFormat
import com.shuuchuu.app.platform.receiver.PhaseTransitionReceiver

/** Kanal & pembangun notifikasi Shuuchuu (service, tidur, ringkasan). */
object ShuuchuuNotifications {
    const val CHANNEL_SESSION = "shuuchuu_session_v2"
    const val CHANNEL_SLEEP = "shuuchuu_sleep"
    const val CHANNEL_SUMMARY = "shuuchuu_summary"
    const val CHANNEL_ALARM = "shuuchuu_phase_alarm_v3"

    /** Aksi notifikasi alarm transisi (ditangani PhaseTransitionReceiver). */
    const val ACTION_ALARM_CONFIRM = "com.shuuchuu.app.action.ALARM_CONFIRM"
    const val ACTION_ALARM_OVERTIME = "com.shuuchuu.app.action.ALARM_OVERTIME"
    const val ACTION_ALARM_REST = "com.shuuchuu.app.action.ALARM_REST"
    const val ACTION_ALARM_OPEN_FOCUS = "com.shuuchuu.app.action.ALARM_OPEN_FOCUS"

    const val ID_FOREGROUND = 1001
    const val ID_SLEEP_REMINDER = 1002
    const val ID_SLEEP_PROMPT = 1003
    const val ID_SUMMARY = 1004
    const val ID_FOCUS_DONE = 1005
    const val ID_PHASE_ALARM = 1006

    fun ensureChannels(context: Context) {
        runCatching { ensureChannelsUnsafe(context) }
            .onFailure { Log.e("ShuuchuuNotifications", "ensureChannels gagal", it) }
    }

    private fun ensureChannelsUnsafe(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return
        // Bersihkan kanal lama agar pengaturan hanya menyisakan satu
        // "Alarm transisi fase" dan satu kanal sesi yang benar.
        listOf(
            "shuuchuu_phase_alarm",
            "shuuchuu_phase_alarm_v2",
            "shuuchuu_session",
        ).forEach { manager.deleteNotificationChannel(it) }
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SESSION,
                "Sesi fokus berjalan",
                // DEFAULT + bypass DND: kanal lama LOW/senyap tanpa
                // bypass disembunyikan DND alarm-saja yang dipasang
                // Shuuchuu sendiri selama FOCUS (bug POCO 1.0.4:
                // notifikasi timer tidak ada saat minimize). Kanal
                // baru wajib karena importance/bypass kanal lama tidak
                // bisa diubah dari kode.
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Status fase dan sisa waktu sesi Shuuchuu"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SLEEP,
                "Prepare Sleep",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Pengingat dan prompt jadwal Prepare Sleep"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALARM,
                "Alarm transisi fase",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Alarm bunyi + notifikasi ngambang saat fase " +
                    "selesai dan berpindah"
                // Kanal v3: v2 sengaja senyap (setSound null) dan di
                // HyperOS notifikasi senyap tidak melayang walau
                // IMPORTANCE_HIGH + getar. Kanal baru wajib berbunyi
                // agar peek; ringtone loop tetap dimainkan
                // PhaseAlarmController sampai confirm.
                setSound(
                    RingtoneManager.getDefaultUri(
                        RingtoneManager.TYPE_NOTIFICATION,
                    ),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_SONIFICATION,
                        )
                        .build(),
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 250L, 150L, 250L)
                // Lolos DND yang dipasang Shuuchuu sendiri (butuh akses
                // kebijakan notifikasi; tanpa itu sistem mengabaikan).
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SUMMARY,
                "Ringkasan sesi",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Hasil blok fokus yang selesai"
            },
        )
    }

    fun modeLabel(mode: ShuuchuuMode): String = when (mode) {
        ShuuchuuMode.STANDBY -> "Siaga"
        ShuuchuuMode.FOCUS -> "Fokus"
        ShuuchuuMode.OFFLINE_REST -> "Istirahat No HP"
        ShuuchuuMode.REWARD -> "Reward"
        ShuuchuuMode.COOLDOWN -> "Transisi"
        ShuuchuuMode.PREPARE_SLEEP -> "Prepare Sleep"
    }

    /**
     * Notifikasi persisten foreground service: fase + timer hidup.
     * Chronometer sistem menghitung mundur/maju dari anchor fase tanpa
     * update tiap detik dari aplikasi; teks tetap memuat mm:ss untuk
     * OEM yang menyembunyikan chronometer. Saat pause flip / menunggu
     * confirm, chronometer dimatikan agar angka tidak basi/berbohong.
     *
     * Android 16/API 36: notifikasi yang sama diminta dipromosikan
     * menjadi Live Update (status-bar chip/capsule). Timer berjalan
     * memakai chronometer countdown resmi agar chip mm:ss realtime
     * dihitung OS; short critical text hanya untuk keadaan
     * berhenti (Flip/Oke/Focus) karena ia menimpa chronometer.
     * Syarat resmi: BigTextStyle, ongoing, title,
     * izin POST_PROMOTED_NOTIFICATIONS, bukan group summary/custom
     * view/colorized, channel bukan IMPORTANCE_MIN.
     */
    fun foregroundNotification(
        context: Context,
        snapshot: SessionSnapshot?,
        pausedForFlip: Boolean = false,
    ): Notification {
        val title = snapshot?.let {
            "Shuuchuu · ${modeLabel(it.state.mode)}"
        } ?: "Shuuchuu · Sesi berjalan"
        val timerText = snapshot?.let {
            when {
                it.awaitingFocusDecision -> "00:00"
                it.overtimeSec > 0 ->
                    TimerFormat.formatOvertimeSec(it.overtimeSec)
                else -> TimerFormat.formatRemainingMs(it.remainingMs)
            }
        } ?: "--:--"
        val text = snapshot?.let {
            when {
                it.awaitingRewardGate ->
                    "Istirahat selesai · matikan Focus Mode OS, " +
                        "lalu confirm Reward."
                it.awaitingFocusDecision ->
                    "Fokus selesai 00:00 · pilih Overtime atau " +
                        "Istirahat No HP."
                it.awaitingConfirm ->
                    "${modeLabel(it.state.mode)} selesai · menunggu " +
                        "confirm ${it.pendingTransitionTo?.let { to ->
                            PhaseAlarmPolicy.confirmLabel(to)
                        } ?: "pindah sesi"}."
                pausedForFlip ->
                    "Timer pause $timerText · balik HP-nya agar " +
                        "${modeLabel(it.state.mode)} lanjut · ${it.presetName}"
                it.overtimeSec > 0 ->
                    "Overtime $timerText · ${it.presetName}"
                else ->
                    "Sisa ${TimerFormat.formatRemainingMinutes(it.remainingMs)}" +
                        " · ${it.presetName}"
            }
        } ?: "Timer fokus berjalan"
        val builder = NotificationCompat.Builder(context, CHANNEL_SESSION)
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(mainActivityIntent(context))
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        // Live Updates resmi: chip memakai setShortCriticalText ATAU
        // setWhen; chronometer countdown ditampilkan sebagai timer
        // chip. Short text statis "10m" menimpa chronometer (bug
        // capsule tidak realtime), jadi selama timer berjalan short
        // text tidak dipasang dan OS menghitung mm:ss dari anchor
        // akhir fase tanpa notify tiap detik (anti-flicker 1.0.6).
        val display = snapshot?.let {
            NotificationTimerPolicy.decide(
                awaitingConfirm = it.awaitingConfirm,
                awaitingFocusDecision = it.awaitingFocusDecision,
                awaitingRewardGate = it.awaitingRewardGate,
                pausedForFlip = pausedForFlip,
                overtime = it.overtimeSec > 0,
            )
        }
        if (snapshot != null && display?.useChronometer == true) {
            // setWhen = akhir fase (countdown) atau awal overtime
            // (count-up dari akhir FOCUS).
            builder.setWhen(snapshot.state.phaseEndEpochMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(display.countDown)
        } else {
            builder.setShowWhen(false).setUsesChronometer(false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // Promoted Live Updates di ROM OEM bisa berperilaku beda;
            // kegagalan setter tidak boleh menjatuhkan notifikasi sesi.
            runCatching {
                builder.setRequestPromotedOngoing(true)
                // Hanya keadaan berhenti yang memakai short text;
                // timer berjalan membiarkan chronometer chip bicara.
                display?.shortCriticalText?.let {
                    builder.setShortCriticalText(it)
                }
            }.onFailure {
                Log.w("ShuuchuuNotifications", "Promoted notification gagal", it)
            }
        }
        return builder.build()
    }

    /** Live Updates resmi hanya Android 16/API 36+. */
    fun liveUpdatesSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    /**
     * True bila sistem mengizinkan promosi Live Update untuk aplikasi
     * ini (izin manifest + toggle user). Di bawah API 36 selalu false.
     */
    fun canPostLiveUpdates(context: Context): Boolean {
        if (!liveUpdatesSupported()) return false
        return runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.canPostPromotedNotifications() == true
        }.getOrDefault(false)
    }

    fun liveUpdatesStatusLabel(context: Context): String = when {
        !liveUpdatesSupported() ->
            "Tidak didukung di Android ini (butuh Android 16/API 36); " +
                "chip status bar memakai pill Dynamic Island overlay."
        canPostLiveUpdates(context) ->
            "Aktif: timer sesi diminta tampil sebagai Live Update / " +
                "chip status bar Android 16."
        else ->
            "Android 16 terdeteksi, tetapi Live Updates Shuuchuu " +
                "belum diizinkan pengguna/sistem."
    }

    /** Layar toggle Live Updates per aplikasi (API 36+). */
    fun liveUpdatesSettingsIntent(context: Context): Intent =
        if (liveUpdatesSupported()) {
            Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
        } else {
            appNotificationSettingsIntent(context)
        }

    fun sleepReminderNotification(context: Context, lockStartLabel: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_SLEEP)
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle("Prepare Sleep sebentar lagi")
            .setContentText(
                "Kunci tidur mulai pukul $lockStartLabel. " +
                    "Selesaikan urusanmu pelan-pelan.",
            )
            .setAutoCancel(true)
            .setContentIntent(mainActivityIntent(context))
            .build()

    fun summaryNotification(context: Context, title: String, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(mainActivityIntent(context))
            .build()

    /**
     * Notifikasi ngambang alarm transisi. Aksi memakai PendingIntent
     * broadcast EKSPLISIT ke PhaseTransitionReceiver; intent implisit
     * setPackage saja tidak ter-resolve ke receiver tanpa intent-filter
     * (akar bug tap notifikasi tidak berpengaruh).
     */
    fun phaseAlarmNotification(
        context: Context,
        title: String,
        body: String,
        focusDecision: Boolean,
        rewardGate: Boolean = false,
        confirmTo: ShuuchuuMode? = null,
    ): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_shuuchuu)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setVibrate(longArrayOf(0L, 250L, 150L, 250L))
            .setSound(
                RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_NOTIFICATION,
                ),
            )
            .setContentIntent(mainActivityIntent(context))
        when {
            rewardGate -> {
                builder.addAction(
                    0, "Buka Focus Mode OS",
                    alarmActionIntent(context, ACTION_ALARM_OPEN_FOCUS, 24),
                )
                builder.addAction(
                    0, PhaseAlarmPolicy.confirmLabel(ShuuchuuMode.REWARD),
                    alarmActionIntent(context, ACTION_ALARM_CONFIRM, 21),
                )
            }
            focusDecision -> {
                builder.addAction(
                    0, "Oke, Istirahat",
                    alarmActionIntent(context, ACTION_ALARM_REST, 22),
                )
                builder.addAction(
                    0, "Overtime",
                    alarmActionIntent(context, ACTION_ALARM_OVERTIME, 23),
                )
            }
            confirmTo != null -> builder.addAction(
                0, PhaseAlarmPolicy.confirmLabel(confirmTo),
                alarmActionIntent(context, ACTION_ALARM_CONFIRM, 21),
            )
            else -> builder.addAction(
                0, "Oke",
                alarmActionIntent(context, ACTION_ALARM_CONFIRM, 21),
            )
        }
        return builder.build()
    }

    private fun alarmActionIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, PhaseTransitionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun mainActivityIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun sessionChannelImportance(context: Context): Int? {
        ensureChannels(context)
        return context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL_SESSION)?.importance
    }

    /** Importance kanal alarm saat ini untuk diagnostik Status Izin. */
    fun alarmChannelImportance(context: Context): Int? {
        ensureChannels(context)
        return context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL_ALARM)?.importance
    }

    fun importanceLabel(importance: Int?): String = when (importance) {
        NotificationManager.IMPORTANCE_HIGH -> "Tinggi (melayang)"
        NotificationManager.IMPORTANCE_DEFAULT -> "Sedang"
        NotificationManager.IMPORTANCE_LOW -> "Rendah"
        NotificationManager.IMPORTANCE_MIN -> "Minimal"
        NotificationManager.IMPORTANCE_NONE -> "Mati"
        else -> "Belum terbuat"
    }

    /** Layar pengaturan kanal alarm aplikasi ini. */
    fun alarmChannelSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ALARM)
        }

    /** Layar pengaturan notifikasi aplikasi (toggle floating OEM di sini). */
    fun appNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }

    fun notify(context: Context, id: Int, notification: Notification) {
        runCatching {
            ensureChannels(context)
            context.getSystemService(NotificationManager::class.java)
                ?.notify(id, notification)
        }.onFailure { Log.e("ShuuchuuNotifications", "notify gagal", it) }
    }

    fun cancel(context: Context, id: Int) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(id)
        }.onFailure { Log.w("ShuuchuuNotifications", "cancel gagal", it) }
    }
}
